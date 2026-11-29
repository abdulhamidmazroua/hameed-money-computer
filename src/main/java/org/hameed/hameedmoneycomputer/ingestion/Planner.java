package org.hameed.hameedmoneycomputer.ingestion;

import org.hameed.hameedmoneycomputer.ledger.Account;
import org.hameed.hameedmoneycomputer.ledger.AccountService;
import org.hameed.hameedmoneycomputer.ledger.SystemRole;
import org.hameed.hameedmoneycomputer.ledger.Transaction;
import org.hameed.hameedmoneycomputer.ledger.TransactionStore;
import org.hameed.hameedmoneycomputer.market.Asset;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Works out what each record of an import does, without writing to the ledger: post a new transaction, confirm one
 * that is already there (or that an earlier record of the import posts), be skipped as already recorded, wait for an
 * account, or be checked as a balance. Balance checks are projected, so a review shows exactly what posting will do.
 * <p>
 * The other side of a one-sided record is the source's {@code counter_account} or your {@code ingest assign}; else it
 * is found again on every plan, so it follows the ledger as it is now: a transaction the record confirms, the type's
 * role account, your history for the merchant, then the rules.
 */
final class Planner {

    enum Action { POST, CONFIRM, SKIP, WAIT, CHECK }

    /**
     * A transaction, already in the ledger ({@code transactionId}) or planned by step {@code step}. A null account is
     * the type's role account, created when the import is posted.
     */
    record Movement(Long transactionId, Integer step, LocalDate date, Account from, Account to,
                    BigDecimal fromAmount, BigDecimal toAmount, boolean hasFee) {

        String key() {
            return transactionId != null ? "t" + transactionId : "p" + step;
        }

        Movement withFee(boolean fee) {
            return new Movement(transactionId, step, date, from, to, fromAmount, toAmount, fee);
        }
    }

    record Step(ImportRecord record, Action action, Movement movement, SystemRole role, boolean addFee) {}

    record Check(ImportRecord record, Account account, BigDecimal stated, BigDecimal projected) {
        boolean ok() {
            return stated.compareTo(projected) == 0;
        }
    }

    record Plan(List<Step> steps, List<Check> checks) {}

    /** A movement on one account that the ledger books on {@code ledgerDate} and the source on {@code sourceDate}. */
    private record Shift(LocalDate sourceDate, LocalDate ledgerDate, BigDecimal in, BigDecimal out) {}

    private record CompiledRule(Account target, Pattern pattern) {}

    private final TransactionStore transactions;
    private final ImportStore imports;
    private final AccountService accountService;
    private final RuleStore rules;
    private final int matchDays;

    Planner(TransactionStore transactions, ImportStore imports, AccountService accountService, RuleStore rules, int matchDays) {
        this.transactions = transactions;
        this.imports = imports;
        this.accountService = accountService;
        this.rules = rules;
        this.matchDays = matchDays;
    }

    /** The plan for {@code records}; records without another side are given one when it can be found. */
    Plan plan(List<ImportRecord> records) {
        List<ImportRecord> ordered = records.stream()
                .sorted(Comparator.comparing(ImportRecord::getDate).thenComparing(ImportRecord::getLine))
                .toList();
        List<Step> steps = new ArrayList<>();
        List<Movement> planned = new ArrayList<>();
        Set<String> confirmed = new HashSet<>();
        List<CompiledRule> ruleList = compiledRules();

        for (ImportRecord r : ordered) {
            if (r.isDuplicate()) {
                steps.add(new Step(r, Action.SKIP, null, null, false));
                continue;
            }
            if (r.getType().shape() == EventType.Shape.ASSERTION) {
                steps.add(new Step(r, Action.CHECK, null, null, false));
                continue;
            }
            Optional<Movement> match = r.getType().shape() == EventType.Shape.EXCHANGE
                    ? match(r, null, planned, confirmed)
                    : otherSide(r, planned, confirmed, ruleList);
            if (r.getResolution() == Resolution.UNRESOLVED) {
                steps.add(new Step(r, Action.WAIT, null, null, false));
                continue;
            }
            SystemRole role = r.getResolution() == Resolution.ROLE ? r.getType().defaultRole() : null;
            Account counter = r.getCounterAccount();
            if (match.isPresent()) {
                Movement m = match.get();
                confirm(confirmed, m, r);
                steps.add(new Step(r, Action.CONFIRM, m, role, hasFee(r) && !m.hasFee()));
            } else {
                Movement m = movement(r, counter, steps.size());
                planned.add(m);
                confirm(confirmed, m, r);
                steps.add(new Step(r, Action.POST, m, role, hasFee(r)));
            }
        }
        return new Plan(steps, checks(steps));
    }

    /**
     * Sets the other side of a one-sided record and returns the transaction it confirms, if any. The source's
     * counter_account and your assignments are kept; otherwise, in order: a transaction already in the ledger (or
     * planned) that the record confirms, the type's role account, your history, the rules.
     */
    private Optional<Movement> otherSide(ImportRecord r, List<Movement> planned, Set<String> confirmed,
                                         List<CompiledRule> ruleList) {
        if (r.getResolution() == Resolution.COLUMN || r.getResolution() == Resolution.ASSIGNED) {
            return match(r, r.getCounterAccount(), planned, confirmed);
        }
        Optional<Movement> any = match(r, null, planned, confirmed);
        Account matched = any.map(m -> otherSide(m, r)).orElse(null);
        if (matched != null) {
            r.setCounterAccount(matched);
            r.setResolution(Resolution.MATCHED);
            return any;
        }
        classify(r, ruleList);
        // Several transactions may fit the record; with its other side known, one of them may be it.
        return r.getCounterAccount() == null ? Optional.empty() : match(r, r.getCounterAccount(), planned, confirmed);
    }

    /** The role account of the type (created at posting when it doesn't exist yet), else your history, else the rules. */
    private void classify(ImportRecord r, List<CompiledRule> ruleList) {
        Asset asset = deltaAsset(r);
        SystemRole role = r.getType().defaultRole();
        if (role != null) {
            r.setCounterAccount(accountService.findRoleAccount(asset, role).orElse(null));
            r.setResolution(Resolution.ROLE);
            return;
        }
        if (!r.getMerchant().isBlank()) {
            for (ImportRecord earlier : imports.postedWithCounter(r.getMerchant())) {
                if (fits(earlier.getCounterAccount(), asset, r)) {
                    r.setCounterAccount(earlier.getCounterAccount());
                    r.setResolution(Resolution.HISTORY);
                    return;
                }
            }
        }
        for (CompiledRule rule : ruleList) {
            if (fits(rule.target(), asset, r) && matches(rule.pattern(), r)) {
                r.setCounterAccount(rule.target());
                r.setResolution(Resolution.RULE);
                return;
            }
        }
        r.setCounterAccount(null);
        r.setResolution(Resolution.UNRESOLVED);
    }

    /**
     * The transaction this record confirms: same own account, direction and amount, booked within the match window,
     * with the expected other side ({@code counter}; any for null), and not yet confirmed on this record's legs.
     * A unique same-day candidate wins; otherwise there must be exactly one.
     */
    private Optional<Movement> match(ImportRecord r, Account counter, List<Movement> planned, Set<String> confirmed) {
        Account own = r.primaryAccount();
        BigDecimal delta = r.primaryDelta();
        boolean outflow = delta.signum() < 0;
        BigDecimal amount = delta.abs();
        LocalDate from = r.getDate().minusDays(matchDays);
        LocalDate to = r.getDate().plusDays(matchDays);

        List<Transaction> existing = transactions.activeOnAccount(own.getId(), outflow, from, to);
        Set<String> taken = new HashSet<>(confirmed);
        for (ImportRecord earlier : imports.postedRecordsFor(existing.stream().map(Transaction::getId).toList())) {
            legs(earlier).forEach(a -> taken.add("t" + earlier.getTransactionId() + ":" + a.getId()));
        }
        List<Movement> candidates = new ArrayList<>();
        existing.forEach(t -> candidates.add(movement(t)));
        for (Movement m : planned) {
            if (!m.date().isBefore(from) && !m.date().isAfter(to) && same(outflow ? m.from() : m.to(), own)) {
                candidates.add(m);
            }
        }
        List<Movement> fitting = candidates.stream()
                .filter(m -> (outflow ? m.fromAmount() : m.toAmount()).compareTo(amount) == 0)
                .filter(m -> otherFits(m, r, outflow, counter))
                .filter(m -> legs(r).stream().noneMatch(a -> taken.contains(m.key() + ":" + a.getId())))
                .toList();
        List<Movement> sameDay = fitting.stream().filter(m -> m.date().equals(r.getDate())).toList();
        Movement chosen = sameDay.size() == 1 ? sameDay.getFirst() : fitting.size() == 1 ? fitting.getFirst() : null;
        if (chosen == null) {
            return Optional.empty();
        }
        return Optional.of(chosen.transactionId() == null ? chosen : chosen.withFee(hasActiveFee(chosen.transactionId())));
    }

    private static boolean otherFits(Movement m, ImportRecord r, boolean outflow, Account counter) {
        Account other = outflow ? m.to() : m.from();
        if (r.getType().shape() == EventType.Shape.EXCHANGE) {
            BigDecimal otherAmount = outflow ? m.toAmount() : m.fromAmount();
            Account second = r.hasCashDelta() ? r.getAssetAccount() : r.getCashAccount();
            BigDecimal secondDelta = r.hasCashDelta() ? r.getQuantity() : r.getAmount();
            return same(other, second) && otherAmount.compareTo(secondDelta.abs()) == 0;
        }
        return counter == null ? other != null : same(other, counter);
    }

    private static Account otherSide(Movement m, ImportRecord r) {
        return r.primaryDelta().signum() < 0 ? m.to() : m.from();
    }

    private static Movement movement(Transaction t) {
        return new Movement(t.getId(), null, t.getBookingDate(), t.getFromAccount(), t.getToAccount(),
                t.getFromAmount(), t.getToAmount(), false);
    }

    /** The transaction posting will create: from the side the value leaves. {@code counter} null = the role account. */
    private static Movement movement(ImportRecord r, Account counter, int step) {
        if (r.getType().shape() == EventType.Shape.EXCHANGE) {
            boolean cashOut = r.getAmount().signum() < 0;
            Account out = cashOut ? r.getCashAccount() : r.getAssetAccount();
            Account in = cashOut ? r.getAssetAccount() : r.getCashAccount();
            BigDecimal outAmount = (cashOut ? r.getAmount() : r.getQuantity()).abs();
            BigDecimal inAmount = (cashOut ? r.getQuantity() : r.getAmount()).abs();
            return new Movement(null, step, r.getDate(), out, in, outAmount, inAmount, hasFee(r));
        }
        BigDecimal amount = r.primaryDelta().abs();
        Account own = r.primaryAccount();
        boolean outflow = r.primaryDelta().signum() < 0;
        return new Movement(null, step, r.getDate(), outflow ? own : counter, outflow ? counter : own,
                amount, amount, hasFee(r));
    }

    /** The own accounts whose legs a record confirms: the amount's and the quantity's. */
    static List<Account> legs(ImportRecord r) {
        List<Account> legs = new ArrayList<>(2);
        if (r.hasCashDelta()) legs.add(r.getCashAccount());
        if (r.hasAssetDelta()) legs.add(r.getAssetAccount());
        return legs;
    }

    private static void confirm(Set<String> confirmed, Movement m, ImportRecord r) {
        legs(r).forEach(a -> confirmed.add(m.key() + ":" + a.getId()));
    }

    // ─── balance checks ─────────────────────────────────────────────────────────

    /**
     * Each balance the source states, against the ledger as posting leaves it, with every movement a record confirms
     * counted on the record's date: a transfer booked when the other side received it still counts on the day this
     * source sent it, so checks find missing and doubled records, not settlement delays.
     */
    private List<Check> checks(List<Step> steps) {
        List<Check> checks = new ArrayList<>();
        Map<Long, List<Shift>> shifts = new HashMap<>();
        for (Step s : steps) {
            if (s.action() != Action.CHECK) continue;
            ImportRecord r = s.record();
            Account account = r.primaryAccount();
            List<Shift> moves = shifts.computeIfAbsent(account.getId(), id -> shifts(steps, account));
            BigDecimal in = BigDecimal.ZERO;
            BigDecimal out = BigDecimal.ZERO;
            for (Shift m : moves) {
                int factor = (m.sourceDate() == null || m.sourceDate().isAfter(r.getDate()) ? 0 : 1)
                        - (m.ledgerDate() == null || m.ledgerDate().isAfter(r.getDate()) ? 0 : 1);
                if (factor != 0) {
                    in = in.add(m.in().multiply(BigDecimal.valueOf(factor)));
                    out = out.add(m.out().multiply(BigDecimal.valueOf(factor)));
                }
            }
            BigDecimal projected = transactions.balanceOf(account, r.getDate())
                    .add(account.getMasterType().balance(in, out));
            checks.add(new Check(r, account, r.primaryDelta(), projected));
        }
        return checks;
    }

    /**
     * What moves the account's balance away from the ledger as it stands: transactions and fees this import adds
     * (no ledger date yet), records still waiting for an account (counted as if posted), and movements the ledger
     * books on another day than the source that confirms them — in this import or a posted one.
     */
    private List<Shift> shifts(List<Step> steps, Account account) {
        List<Shift> shifts = new ArrayList<>();
        for (Step p : steps) {
            ImportRecord r = p.record();
            Movement m = p.movement();
            switch (p.action()) {
                case POST -> add(shifts, r.getDate(), null, m, account);
                case CONFIRM -> {
                    if (legs(r).stream().anyMatch(a -> same(a, account))) {
                        add(shifts, r.getDate(), m.date(), m, account);
                    }
                }
                case WAIT -> {
                    BigDecimal delta = r.primaryDelta();
                    if (same(r.primaryAccount(), account)) {
                        shifts.add(new Shift(r.getDate(), null, delta.max(BigDecimal.ZERO), delta.min(BigDecimal.ZERO).negate()));
                    }
                }
                default -> {
                }
            }
            if ((p.addFee() || p.action() == Action.WAIT && hasFee(r)) && same(r.getCashAccount(), account)) {
                shifts.add(new Shift(r.getDate(), null, BigDecimal.ZERO, r.getFee()));
            }
        }
        for (ImportRecord earlier : imports.postedShiftedOn(account.getId())) {
            transactions.findById(earlier.getTransactionId()).ifPresent(t -> {
                if (legs(earlier).stream().anyMatch(a -> same(a, account))) {
                    add(shifts, earlier.getDate(), t.getBookingDate(), movement(t), account);
                }
            });
            if (earlier.getFeeTransactionId() != null && same(earlier.getCashAccount(), account)) {
                transactions.findById(earlier.getFeeTransactionId())
                        .filter(fee -> transactions.findReversalOf(fee.getId()).isEmpty())
                        .ifPresent(fee -> add(shifts, earlier.getDate(), fee.getBookingDate(), movement(fee), account));
            }
        }
        return shifts;
    }

    /** The movement's effect on the account, counted from {@code sourceDate} instead of {@code ledgerDate}. */
    private static void add(List<Shift> shifts, LocalDate sourceDate, LocalDate ledgerDate, Movement m, Account account) {
        BigDecimal in = same(m.to(), account) ? m.toAmount() : BigDecimal.ZERO;
        BigDecimal out = same(m.from(), account) ? m.fromAmount() : BigDecimal.ZERO;
        if (in.signum() != 0 || out.signum() != 0) {
            shifts.add(new Shift(sourceDate, ledgerDate, in, out));
        }
    }

    // ─── helpers ────────────────────────────────────────────────────────────────

    /** The asset of a one-sided record's movement: its currency for an amount, its asset for a quantity. */
    static Asset deltaAsset(ImportRecord r) {
        return r.hasCashDelta() ? r.getCurrency() : r.getAsset();
    }

    private List<CompiledRule> compiledRules() {
        List<CompiledRule> compiled = new ArrayList<>();
        for (IngestionRule rule : rules.findAllOrdered()) {
            try {
                compiled.add(new CompiledRule(rule.getTargetAccount(),
                        Pattern.compile(rule.getMatchPattern(), Pattern.CASE_INSENSITIVE | Pattern.DOTALL)));
            } catch (PatternSyntaxException ignored) {
                // rules are validated when added
            }
        }
        return compiled;
    }

    private static boolean fits(Account counter, Asset asset, ImportRecord r) {
        return counter != null && !counter.isFolder() && Objects.equals(counter.getAsset().getId(), asset.getId())
                && !same(counter, r.primaryAccount());
    }

    private static boolean matches(Pattern pattern, ImportRecord r) {
        return (r.getDescription() != null && pattern.matcher(r.getDescription()).find())
                || pattern.matcher(r.getMerchant()).find();
    }

    private boolean hasActiveFee(long transactionId) {
        return transactions.findFeesFor(transactionId).stream()
                .anyMatch(fee -> transactions.findReversalOf(fee.getId()).isEmpty());
    }

    static boolean hasFee(ImportRecord r) {
        return r.getFee() != null && r.getFee().signum() > 0;
    }

    static boolean same(Account a, Account b) {
        return a != null && b != null && Objects.equals(a.getId(), b.getId());
    }
}
