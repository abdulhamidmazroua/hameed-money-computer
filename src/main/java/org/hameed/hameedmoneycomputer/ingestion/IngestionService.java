package org.hameed.hameedmoneycomputer.ingestion;

import org.hameed.hameedmoneycomputer.ledger.Account;
import org.hameed.hameedmoneycomputer.ledger.AccountService;
import org.hameed.hameedmoneycomputer.ledger.AccountStore;
import org.hameed.hameedmoneycomputer.ledger.SystemRole;
import org.hameed.hameedmoneycomputer.ledger.Transaction;
import org.hameed.hameedmoneycomputer.ledger.TransactionCreateDto;
import org.hameed.hameedmoneycomputer.ledger.TransactionOrigin;
import org.hameed.hameedmoneycomputer.ledger.TransactionService;
import org.hameed.hameedmoneycomputer.ledger.TransactionStore;
import org.hameed.hameedmoneycomputer.market.Asset;
import org.hameed.hameedmoneycomputer.market.AssetStore;
import org.hameed.hameedmoneycomputer.shared.BusinessRuleException;
import org.hameed.hameedmoneycomputer.shared.DateUtil;
import org.hameed.hameedmoneycomputer.shared.HmcConfig;
import org.hameed.hameedmoneycomputer.shared.Money;
import org.hameed.hameedmoneycomputer.shared.NotFoundException;
import org.hameed.hameedmoneycomputer.shared.ValidationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;

/**
 * Brings canonical events from any source into the ledger, in steps that are the same for every source:
 * <ol>
 *   <li><b>stage</b>: validate every event (one bad event rejects the batch), resolve the source's own accounts, mark
 *       events earlier imports already recorded, and find the other side of each movement: the event's
 *       {@code counter_account}, a transaction already in the ledger that it confirms, the type's role account, your
 *       history, then the rules. The import is stored as pending; nothing is posted;</li>
 *   <li><b>review</b> and <b>assign</b> the records nothing classified;</li>
 *   <li><b>post</b>: only when every record is resolved and every balance the source states agrees with the ledger.
 *       Each record then confirms one transaction, posted new or already there;</li>
 *   <li><b>undo</b>: reverses what only this import confirmed.</li>
 * </ol>
 * One movement is one transaction however many sources report it: a transfer from a bank to a broker is posted by
 * whichever import comes first and confirmed by the other.
 */
@Service
public class IngestionService {

    private final ImportStore imports;
    private final RuleStore rules;
    private final AccountStore accounts;
    private final AssetStore assets;
    private final TransactionStore transactions;
    private final TransactionService transactionService;
    private final AccountService accountService;
    private final CanonicalCsv canonicalCsv;
    private final HmcConfig config;
    private final Clock clock;

    public IngestionService(ImportStore imports, RuleStore rules, AccountStore accounts, AssetStore assets,
                            TransactionStore transactions, TransactionService transactionService,
                            AccountService accountService, CanonicalCsv canonicalCsv, HmcConfig config, Clock clock) {
        this.imports = imports;
        this.rules = rules;
        this.accounts = accounts;
        this.assets = assets;
        this.transactions = transactions;
        this.transactionService = transactionService;
        this.accountService = accountService;
        this.canonicalCsv = canonicalCsv;
        this.config = config;
        this.clock = clock;
    }

    /** Stages a canonical CSV file as a pending import into {@code accountName}. */
    @Transactional
    public ImportReview stageFile(Path file, String accountName) {
        return stage(canonicalCsv.read(file), accountName);
    }

    /** Stages any source's batch as a pending import into {@code accountName} (a leaf, or a folder of the source's accounts). */
    @Transactional
    public ImportReview stage(SourceBatch batch, String accountName) {
        Account institution = accounts.findByName(accountName == null ? "" : accountName.strip())
                .orElseThrow(() -> new NotFoundException("Account '" + accountName + "' not found. `account list` shows your accounts."));
        List<Account> own = ownAccounts(institution);
        if (batch.contentHash() != null) {
            imports.findActiveByHash(batch.contentHash()).ifPresent(existing -> {
                throw new BusinessRuleException(batch.label() + " is already import #" + existing.getId() + " ("
                        + existing.getStatus().name().toLowerCase() + "). Undo or discard that one to import it again.");
            });
        }

        List<String> errors = new ArrayList<>();
        List<ImportRecord> records = new ArrayList<>();
        Map<String, Integer> occurrences = new HashMap<>();
        Map<String, Integer> references = new HashMap<>();
        for (SourceBatch.Row row : batch.rows()) {
            List<String> problems = new ArrayList<>();
            ImportRecord record = record(row, institution, own, problems);
            if (record != null && problems.isEmpty()) {
                String scope = record.getScopeAccount().getId() + ":";
                if (record.getReference() != null) {
                    Integer earlier = references.putIfAbsent(scope + record.getReference(), row.line());
                    if (earlier != null) {
                        problems.add("reference '" + record.getReference() + "' repeats line " + earlier);
                    }
                    record.setRecordKey("ref:" + record.getReference());
                } else {
                    String hash = contentHash(row.event());
                    int occurrence = occurrences.merge(scope + hash, 1, Integer::sum);
                    record.setRecordKey("hash:" + hash + "#" + occurrence);
                }
            }
            if (problems.isEmpty()) {
                records.add(record);
            } else {
                problems.forEach(p -> errors.add("line " + row.line() + ": " + p));
            }
        }
        if (!errors.isEmpty()) {
            throw new ValidationException(Ingestion.rejected(batch.label(), errors));
        }
        if (records.isEmpty()) {
            throw new ValidationException(batch.label() + " has no events.");
        }
        markDuplicates(records);

        Import run = imports.save(Import.builder()
                .source(batch.source())
                .sourceVersion(batch.version())
                .label(batch.label())
                .contentHash(batch.contentHash())
                .account(institution)
                .firstDate(records.stream().map(ImportRecord::getDate).min(Comparator.naturalOrder()).orElseThrow())
                .lastDate(records.stream().map(ImportRecord::getDate).max(Comparator.naturalOrder()).orElseThrow())
                .status(ImportStatus.PENDING)
                .createdAt(clock.instant())
                .build());
        records.forEach(r -> r.setImportRun(run));
        Planner.Plan plan = planner().plan(records);
        imports.saveRecords(records);
        return review(run, records, plan);
    }

    /** Every import, newest first. */
    @Transactional(readOnly = true)
    public List<ImportView> imports() {
        return imports.findAll().stream().map(run -> ImportView.from(run, imports.records(run.getId()))).toList();
    }

    /**
     * The import's records and, while it is pending, what posting will do now: records still without an account are
     * looked up again, so rules and history added since staging apply.
     */
    @Transactional(readOnly = true)
    public ImportReview review(long importId) {
        Import run = require(importId);
        List<ImportRecord> records = imports.records(importId);
        if (run.getStatus() != ImportStatus.PENDING) {
            return review(run, records, null);
        }
        markDuplicates(records);
        return review(run, records, planner().plan(records));
    }

    /**
     * Gives records of a pending import their other side: the record on {@code line}, or every one-sided record whose
     * merchant is {@code merchant}. Once posted, later imports send that merchant to the same account (history).
     *
     * @return how many records were assigned
     */
    @Transactional
    public int assign(long importId, Integer line, String merchant, String accountName) {
        Import run = requirePending(importId);
        if ((line == null) == (merchant == null || merchant.isBlank())) {
            throw new ValidationException("Give either a line or a merchant.");
        }
        Account target = accounts.findByName(accountName == null ? "" : accountName.strip())
                .orElseThrow(() -> new NotFoundException("Account '" + accountName + "' not found."));
        if (target.isFolder()) {
            throw new BusinessRuleException("'" + target.getName() + "' is a folder; assign a leaf account.");
        }
        String key = merchant == null ? null : Merchant.of(merchant);
        List<ImportRecord> chosen = imports.records(run.getId()).stream()
                .filter(r -> line != null ? r.getLine() == line
                        : r.getMerchant().equals(key) && r.getType().shape() == EventType.Shape.ONE_SIDED)
                .toList();
        if (chosen.isEmpty()) {
            throw new NotFoundException(line != null
                    ? "Import #" + importId + " has no record on line " + line + "."
                    : "Import #" + importId + " has no records for merchant '" + key + "'. `ingest review " + importId + "` lists them.");
        }
        List<String> problems = new ArrayList<>();
        for (ImportRecord r : chosen) {
            if (r.getType().shape() != EventType.Shape.ONE_SIDED) {
                problems.add("line " + r.getLine() + " is a " + r.getType().name().toLowerCase()
                        + (r.getType().shape() == EventType.Shape.ASSERTION ? " check; it moves nothing"
                        : "; both of its sides are the source's own accounts"));
            } else if (!Objects.equals(target.getAsset().getId(), Planner.deltaAsset(r).getId())) {
                problems.add("line " + r.getLine() + " moves " + Planner.deltaAsset(r).getSymbol() + ", but '"
                        + target.getName() + "' holds " + target.getAsset().getSymbol());
            } else if (Planner.same(target, r.primaryAccount())) {
                problems.add("line " + r.getLine() + ": '" + target.getName() + "' is the record's own account");
            }
        }
        if (!problems.isEmpty()) {
            throw new BusinessRuleException("Nothing assigned:\n  " + String.join("\n  ", problems));
        }
        for (ImportRecord r : chosen) {
            r.setCounterAccount(target);
            r.setResolution(Resolution.ASSIGNED);
        }
        imports.saveRecords(chosen);
        return chosen.size();
    }

    /**
     * Posts a pending import: every record must be resolved and every balance the source states must agree with the
     * ledger after posting. Each record then confirms one transaction, new or already in the ledger.
     */
    @Transactional
    public PostResult post(long importId) {
        Import run = requirePending(importId);
        List<ImportRecord> records = imports.records(importId);
        markDuplicates(records);
        Planner.Plan plan = planner().plan(records);

        List<String> waiting = plan.steps().stream().filter(s -> s.action() == Planner.Action.WAIT)
                .map(s -> String.valueOf(s.record().getLine())).toList();
        if (!waiting.isEmpty()) {
            throw new BusinessRuleException(waiting.size() + " record(s) still need an account (line "
                    + String.join(", ", waiting) + "). `ingest review " + importId + "` lists them; `ingest assign` sets them.");
        }
        List<String> failed = plan.checks().stream().filter(c -> !c.ok())
                .map(c -> "line " + c.record().getLine() + ": " + c.account().getName() + " on "
                        + DateUtil.formatDate(c.record().getDate()) + ": the source says "
                        + c.stated().stripTrailingZeros().toPlainString() + ", the ledger would have "
                        + c.projected().stripTrailingZeros().toPlainString() + " " + c.account().getAsset().getSymbol())
                .toList();
        if (!failed.isEmpty()) {
            throw new BusinessRuleException("Nothing posted: " + failed.size() + " balance check(s) disagree.\n  "
                    + String.join("\n  ", failed));
        }

        Map<Integer, Long> created = new HashMap<>();
        int posted = 0, confirmed = 0, skipped = 0, fees = 0;
        for (int i = 0; i < plan.steps().size(); i++) {
            Planner.Step step = plan.steps().get(i);
            ImportRecord r = step.record();
            Planner.Movement m = step.movement();
            switch (step.action()) {
                case POST -> {
                    Account role = step.role() != null ? roleAccount(r, step.role()) : null;
                    Account from = m.from() != null ? m.from() : role;
                    Account to = m.to() != null ? m.to() : role;
                    if (role != null) {
                        r.setCounterAccount(role);
                    }
                    long id = transactionService.createTransaction(new TransactionCreateDto(description(r), from.getId(),
                            to.getId(), m.fromAmount(), m.toAmount(), r.getDate(), null, null), TransactionOrigin.IMPORT)
                            .getFirst().id();
                    created.put(i, id);
                    r.setTransactionId(id);
                    posted++;
                }
                case CONFIRM -> {
                    r.setTransactionId(m.transactionId() != null ? m.transactionId() : created.get(m.step()));
                    confirmed++;
                }
                case SKIP -> skipped++;
                case WAIT, CHECK -> {
                }
            }
            if (step.addFee()) {
                r.setFeeTransactionId(transactionService.chargeFee(r.getTransactionId(), r.getCashAccount().getId(),
                        r.getFee(), TransactionOrigin.IMPORT).id());
                fees++;
            }
        }
        imports.saveRecords(records);
        run.setStatus(ImportStatus.POSTED);
        run.setPostedAt(clock.instant());
        imports.save(run);
        return new PostResult(ImportView.from(run, records), posted, confirmed, skipped, fees, plan.checks().size());
    }

    /**
     * Undoes a posted import: transactions only it confirmed (and that it posted) are reversed; transactions entered
     * by hand or confirmed by another import stay. Fees it charged on a transaction that stays are reversed.
     */
    @Transactional
    public UndoResult undo(long importId) {
        Import run = require(importId);
        if (run.getStatus() != ImportStatus.POSTED) {
            throw new BusinessRuleException("Import #" + importId + " is " + run.getStatus().name().toLowerCase()
                    + "; only a posted import can be undone." + (run.getStatus() == ImportStatus.PENDING
                    ? " Discard it with `ingest discard " + importId + "`." : ""));
        }
        List<ImportRecord> records = imports.records(importId);
        run.setStatus(ImportStatus.UNDONE);
        run.setUndoneAt(clock.instant());
        imports.save(run);

        Set<Long> ids = records.stream().map(ImportRecord::getTransactionId).filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<Long> stillConfirmed = imports.postedRecordsFor(ids).stream()
                .filter(r -> !Objects.equals(r.getImportRun().getId(), run.getId()))
                .map(ImportRecord::getTransactionId)
                .collect(Collectors.toSet());
        int reversed = 0, released = 0;
        Set<Long> reversedIds = new HashSet<>();
        for (long id : ids) {
            Transaction t = transactions.findById(id).orElseThrow();
            if (transactions.findReversalOf(id).isPresent()) {
                reversedIds.add(id);
            } else if (!stillConfirmed.contains(id) && t.getOrigin() == TransactionOrigin.IMPORT) {
                transactionService.reverse(id, TransactionOrigin.IMPORT);
                reversedIds.add(id);
                reversed++;
            } else {
                released++;
            }
        }
        for (ImportRecord r : records) {
            Long fee = r.getFeeTransactionId();
            if (fee != null && !reversedIds.contains(r.getTransactionId()) && transactions.findReversalOf(fee).isEmpty()) {
                transactionService.reverse(fee, TransactionOrigin.IMPORT);
            }
        }
        return new UndoResult(ImportView.from(run, records), reversed, released);
    }

    /** Drops a pending import and its records. */
    @Transactional
    public void discard(long importId) {
        imports.delete(requirePending(importId));
    }

    /** Adds a rule: records whose description or merchant contains {@code pattern} (a regex) go to {@code accountName}. */
    @Transactional
    public void addRule(String pattern, String accountName) {
        if (pattern == null || pattern.isBlank()) {
            throw new ValidationException("The rule's pattern must not be empty");
        }
        try {
            Pattern.compile(pattern);
        } catch (PatternSyntaxException e) {
            throw new ValidationException("'" + pattern + "' is not a valid regular expression: " + e.getDescription());
        }
        Account target = accounts.findByName(accountName == null ? "" : accountName.strip())
                .orElseThrow(() -> new NotFoundException("Account '" + accountName + "' not found."));
        if (target.isFolder()) {
            throw new BusinessRuleException("'" + target.getName() + "' is a folder; a rule targets a leaf account.");
        }
        rules.save(IngestionRule.builder()
                .matchPattern(pattern)
                .targetAccount(target)
                .priority(rules.maxPriority() + 1)
                .createdAt(clock.instant())
                .build());
    }

    // ─── staging ────────────────────────────────────────────────────────────────

    /** The record for one event, with its own accounts and first resolution; problems go to {@code problems}. */
    private ImportRecord record(SourceBatch.Row row, Account institution, List<Account> own, List<String> problems) {
        CanonicalEvent e = row.event();
        if (e.type() == null || e.date() == null) {
            problems.add("date and type are required");
            return null;
        }
        problems.addAll(e.type().problems(e));
        if (e.description() != null && e.description().length() > 500) {
            problems.add("description is longer than 500 characters");
        }
        Asset asset = null;
        if (e.asset() != null) {
            asset = assets.findBySymbol(e.asset()).orElse(null);
            if (asset == null) problems.add("unknown asset '" + e.asset() + "' (add it with `asset add`)");
        }
        Asset currency = null;
        if (e.currency() != null) {
            currency = assets.findBySymbol(e.currency()).orElse(null);
            if (currency == null || !currency.isCurrency()) problems.add("'" + e.currency() + "' is not a currency");
        }
        if (e.type() == EventType.FX && asset != null && currency != null
                && (!asset.isCurrency() || asset.getId().equals(currency.getId()))) {
            problems.add("FX exchanges two different currencies: asset is the other currency");
        }
        if (!problems.isEmpty()) {
            return null;
        }
        Account cash = e.amount() != null || e.fee() != null ? own(own, currency, institution, problems) : null;
        Account held = e.quantity() != null ? own(own, asset, institution, problems) : null;
        if (!problems.isEmpty()) {
            return null;
        }
        ImportRecord r = ImportRecord.builder()
                .line(row.line())
                .date(e.date())
                .type(e.type())
                .asset(asset)
                .quantity(e.quantity())
                .amount(e.amount())
                .currency(currency)
                .fee(e.fee())
                .reference(e.reference())
                .description(e.description())
                .merchant(Merchant.of(e.description()))
                .cashAccount(cash)
                .assetAccount(held)
                .build();
        r.setScopeAccount(r.primaryAccount());
        if (e.counterAccount() != null) {
            r.setCounterAccount(counter(e.counterAccount(), r, problems));
        }
        r.setResolution(switch (e.type().shape()) {
            case EXCHANGE -> Resolution.OWN;
            case ASSERTION -> Resolution.ASSERTION;
            case ONE_SIDED -> r.getCounterAccount() != null ? Resolution.COLUMN : Resolution.UNRESOLVED;
        });
        return r;
    }

    /** The source's own accounts: the leaf itself, or the ASSET and LIABILITY leaves under the folder. */
    private List<Account> ownAccounts(Account institution) {
        if (!institution.isFolder()) {
            if (!institution.isInternal()) {
                throw new BusinessRuleException("'" + institution.getName() + "' is an " + institution.getMasterType()
                        + " account. Import into an ASSET or LIABILITY account, or a folder of them.");
            }
            return List.of(institution);
        }
        Map<Long, List<Account>> children = new HashMap<>();
        for (Account a : accounts.findAll()) {
            if (a.getParent() != null) {
                children.computeIfAbsent(a.getParent().getId(), k -> new ArrayList<>()).add(a);
            }
        }
        List<Account> leaves = new ArrayList<>();
        Deque<Account> todo = new ArrayDeque<>(children.getOrDefault(institution.getId(), List.of()));
        while (!todo.isEmpty()) {
            Account a = todo.pop();
            if (a.isFolder()) {
                todo.addAll(children.getOrDefault(a.getId(), List.of()));
            } else if (a.isInternal()) {
                leaves.add(a);
            }
        }
        if (leaves.isEmpty()) {
            throw new BusinessRuleException("'" + institution.getName() + "' has no ASSET or LIABILITY accounts under it. "
                    + "Add one, e.g. `account init --name \"" + institution.getName() + " Cash\" --asset <CUR> --balance 0 "
                    + "--parent-account-id " + institution.getId() + "`.");
        }
        return leaves;
    }

    /** The one own account holding {@code asset}. */
    private static Account own(List<Account> own, Asset asset, Account institution, List<String> problems) {
        List<Account> holding = own.stream().filter(a -> a.getAsset().getId().equals(asset.getId())).toList();
        if (holding.size() == 1) {
            return holding.getFirst();
        }
        if (holding.isEmpty()) {
            problems.add(institution.isFolder()
                    ? "no account in " + asset.getSymbol() + " under '" + institution.getName() + "' (add one: `account init "
                    + "--name \"" + institution.getName() + "\" --asset " + asset.getSymbol() + " --balance 0 --parent-account-id "
                    + institution.getId() + "`)"
                    : "'" + institution.getName() + "' holds " + institution.getAsset().getSymbol() + ", not " + asset.getSymbol());
        } else {
            problems.add("several accounts in " + asset.getSymbol() + " under '" + institution.getName() + "' ("
                    + holding.stream().map(Account::getName).collect(Collectors.joining(", "))
                    + "); import into the one account it belongs to");
        }
        return null;
    }

    private Account counter(String name, ImportRecord r, List<String> problems) {
        Optional<Account> found = accounts.findByName(name);
        if (found.isEmpty()) {
            problems.add("counter_account '" + name + "' not found");
            return null;
        }
        Account a = found.get();
        Asset moved = Planner.deltaAsset(r);
        if (a.isFolder()) {
            problems.add("counter_account '" + name + "' is a folder");
        } else if (!a.getAsset().getId().equals(moved.getId())) {
            problems.add("counter_account '" + name + "' holds " + a.getAsset().getSymbol() + ", not " + moved.getSymbol());
        } else if (Planner.same(a, r.primaryAccount())) {
            problems.add("counter_account '" + name + "' is the record's own account");
        }
        return a;
    }

    /** Marks records whose identity a posted import already holds in the same account. */
    private void markDuplicates(List<ImportRecord> records) {
        Map<Long, List<ImportRecord>> byScope = records.stream()
                .filter(r -> r.getType().shape() != EventType.Shape.ASSERTION)
                .collect(Collectors.groupingBy(r -> r.getScopeAccount().getId()));
        byScope.forEach((scope, list) -> {
            Set<String> known = imports.postedKeys(scope, list.stream().map(ImportRecord::getRecordKey).toList());
            list.forEach(r -> r.setDuplicate(known.contains(r.getRecordKey())));
        });
    }

    private static String contentHash(CanonicalEvent e) {
        String content = String.join("|", String.valueOf(e.date()), String.valueOf(e.type()), String.valueOf(e.asset()),
                plain(e.quantity()), plain(e.amount()), String.valueOf(e.currency()), plain(e.fee()),
                String.valueOf(e.description()));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String plain(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    // ─── review ─────────────────────────────────────────────────────────────────

    private ImportReview review(Import run, List<ImportRecord> records, Planner.Plan plan) {
        Map<ImportRecord, Planner.Step> steps = new IdentityHashMap<>();
        if (plan != null) {
            plan.steps().forEach(s -> steps.put(s.record(), s));
        }
        List<ImportReview.Line> lines = new ArrayList<>();
        for (ImportRecord r : records.stream().sorted(Comparator.comparing(ImportRecord::getLine)).toList()) {
            Planner.Step step = steps.get(r);
            lines.add(new ImportReview.Line(r.getLine(), r.getDate(), r.getType(), r.getDescription(), r.getMerchant(),
                    money(r.primaryDelta(), Planner.deltaAsset(r)),
                    r.getType().shape() == EventType.Shape.EXCHANGE ? money(r.getQuantity(), r.getAsset()) : null,
                    r.getFee() == null ? null : money(r.getFee(), r.getCurrency()),
                    r.primaryAccount().getName(),
                    counterName(r, step),
                    r.getResolution(),
                    step == null ? null : ImportReview.Action.valueOf(step.action().name()),
                    confirms(r, step, plan)));
        }
        List<ImportReview.Check> checks = plan == null ? List.of() : plan.checks().stream()
                .map(c -> new ImportReview.Check(c.record().getLine(), c.account().getName(), c.record().getDate(),
                        money(c.stated(), c.account().getAsset()), money(c.projected(), c.account().getAsset())))
                .toList();
        return new ImportReview(ImportView.from(run, records), lines, checks, totals(records), warnings(run, records));
    }

    /** The other side's account; a role account that posting will create is named with "(new)". */
    private static String counterName(ImportRecord r, Planner.Step step) {
        switch (r.getType().shape()) {
            case ASSERTION -> {
                return null;
            }
            case EXCHANGE -> {
                return (r.hasCashDelta() ? r.getAssetAccount() : r.getCashAccount()).getName();
            }
            case ONE_SIDED -> {
                if (r.getCounterAccount() != null) {
                    return r.getCounterAccount().getName();
                }
                if (step != null && step.role() != null) {
                    return AccountService.roleAccountName(Planner.deltaAsset(r), step.role()) + " (new)";
                }
                return null;
            }
        }
        return null;
    }

    private static String confirms(ImportRecord r, Planner.Step step, Planner.Plan plan) {
        if (step == null) {
            return r.getTransactionId() == null ? null : "#" + r.getTransactionId();
        }
        if (step.action() != Planner.Action.CONFIRM) {
            return null;
        }
        Planner.Movement m = step.movement();
        return m.transactionId() != null ? "#" + m.transactionId()
                : "line " + plan.steps().get(m.step()).record().getLine();
    }

    private static List<ImportReview.Total> totals(List<ImportRecord> records) {
        Map<Long, Account> byId = new LinkedHashMap<>();
        Map<Long, BigDecimal[]> flows = new LinkedHashMap<>();
        for (ImportRecord r : records) {
            if (r.getType().shape() == EventType.Shape.ASSERTION) continue;
            if (r.hasCashDelta()) add(flows, byId, r.getCashAccount(), r.getAmount());
            if (r.hasAssetDelta()) add(flows, byId, r.getAssetAccount(), r.getQuantity());
            if (r.getFee() != null) add(flows, byId, r.getCashAccount(), r.getFee().negate());
        }
        List<ImportReview.Total> totals = new ArrayList<>();
        flows.forEach((id, f) -> {
            Account account = byId.get(id);
            totals.add(new ImportReview.Total(account.getName(), money(f[0], account.getAsset()), money(f[1], account.getAsset())));
        });
        return totals;
    }

    private static void add(Map<Long, BigDecimal[]> flows, Map<Long, Account> byId, Account account, BigDecimal delta) {
        byId.putIfAbsent(account.getId(), account);
        BigDecimal[] f = flows.computeIfAbsent(account.getId(), a -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
        if (delta.signum() > 0) f[0] = f[0].add(delta);
        else f[1] = f[1].add(delta.negate());
    }

    private List<String> warnings(Import run, List<ImportRecord> records) {
        List<String> warnings = new ArrayList<>();
        if (run.getStatus() != ImportStatus.PENDING) {
            return warnings;
        }
        boolean unreferenced = records.stream().anyMatch(r -> r.getReference() == null
                && r.getType().shape() != EventType.Shape.ASSERTION);
        if (unreferenced) {
            for (Import other : imports.findAll()) {
                if (other.getStatus() == ImportStatus.POSTED && other.getAccount().getId().equals(run.getAccount().getId())
                        && !other.getFirstDate().isAfter(run.getLastDate()) && !other.getLastDate().isBefore(run.getFirstDate())) {
                    warnings.add("Its dates overlap import #" + other.getId() + " (" + other.getFirstDate() + " → "
                            + other.getLastDate() + "). Rows without a reference are recognized by their content, so "
                            + "check the duplicates.");
                }
            }
        }
        return warnings;
    }

    // ─── helpers ────────────────────────────────────────────────────────────────

    private Planner planner() {
        return new Planner(transactions, imports, accountService, rules, config.ingestion().matchDays());
    }

    /** The record's role account, created (or adopted by name) when it doesn't exist yet. */
    private Account roleAccount(ImportRecord r, SystemRole role) {
        long id = accountService.roleAccount(Planner.deltaAsset(r).getId(), role).id();
        return accounts.findById(id).orElseThrow();
    }

    private Import require(long id) {
        return imports.findById(id).orElseThrow(() -> new NotFoundException("Import #" + id + " not found. `ingest list` shows them."));
    }

    private Import requirePending(long id) {
        Import run = require(id);
        if (run.getStatus() != ImportStatus.PENDING) {
            throw new BusinessRuleException("Import #" + id + " is " + run.getStatus().name().toLowerCase() + ", not pending.");
        }
        return run;
    }

    private static String description(ImportRecord r) {
        if (r.getDescription() != null) {
            return r.getDescription();
        }
        return r.getType() + (r.getAsset() != null ? " " + r.getAsset().getSymbol() : "");
    }

    private static Money money(BigDecimal amount, Asset asset) {
        return Money.of(amount, asset.getSymbol());
    }
}
