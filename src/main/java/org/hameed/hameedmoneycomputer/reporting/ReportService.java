package org.hameed.hameedmoneycomputer.reporting;

import lombok.RequiredArgsConstructor;
import org.hameed.hameedmoneycomputer.ledger.Account;
import org.hameed.hameedmoneycomputer.ledger.AccountStore;
import org.hameed.hameedmoneycomputer.ledger.AccountType;
import org.hameed.hameedmoneycomputer.ledger.SystemRole;
import org.hameed.hameedmoneycomputer.ledger.Transaction;
import org.hameed.hameedmoneycomputer.ledger.TransactionKind;
import org.hameed.hameedmoneycomputer.ledger.TransactionStore;
import org.hameed.hameedmoneycomputer.market.Asset;
import org.hameed.hameedmoneycomputer.market.AssetCategory;
import org.hameed.hameedmoneycomputer.market.AssetStore;
import org.hameed.hameedmoneycomputer.market.FinancialOracle;
import org.hameed.hameedmoneycomputer.market.PriceService;
import org.hameed.hameedmoneycomputer.shared.BusinessRuleException;
import org.hameed.hameedmoneycomputer.shared.HmcConfig;
import org.hameed.hameedmoneycomputer.shared.Money;
import org.hameed.hameedmoneycomputer.shared.NotFoundException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Financial reports. Each takes a report currency (an ISO code); null or blank means the base currency.
 * Amounts in other assets are converted with the stored daily prices of the report's date; stale prices are refreshed
 * first (unless offline). A line without a price is listed but left out of the totals, with a note saying which
 * price is missing.
 */
@Service
@RequiredArgsConstructor
public class ReportService {

    private final AccountStore accounts;
    private final TransactionStore transactions;
    private final AssetStore assets;
    private final PriceService prices;
    private final HmcConfig config;
    private final Clock clock;

    /** Net worth on {@code asOf} (null: today). */
    public NetworthReport generateNetworthReport(String currency, LocalDate asOf) {
        Asset target = reportCurrency(currency);
        LocalDate day = asOf != null ? asOf : today();
        Notes notes = new Notes();
        prices.refreshIfStale(target.getSymbol()).ifPresent(notes::add);
        Converter converter = new Converter(prices.oracle(day), target, notes);

        List<ReportLine> assetLines = new ArrayList<>();
        List<ReportLine> liabilityLines = new ArrayList<>();
        for (Account account : accounts.findLeaves()) {
            AccountType type = account.getMasterType();
            if (type != AccountType.ASSET && type != AccountType.LIABILITY) {
                continue;
            }
            Money balance = Money.of(transactions.balanceOf(account, day), account.getAsset().getSymbol());
            ReportLine line = converter.line(account, balance);
            (type == AccountType.ASSET ? assetLines : liabilityLines).add(line);
        }
        Money totalAssets = total(assetLines, target);
        Money totalLiabilities = total(liabilityLines, target);
        return new NetworthReport(target.getSymbol(), day, totalAssets, totalLiabilities,
                totalAssets.minus(totalLiabilities), assetLines, liabilityLines, notes.list());
    }

    public IncomeReport generateIncomeReport(String currency, ReportPeriod period) {
        Asset target = reportCurrency(currency);
        LocalDate ratesDate = period.ratesDate(today());
        Notes notes = new Notes();
        prices.refreshIfStale(target.getSymbol()).ifPresent(notes::add);
        Converter converter = new Converter(prices.oracle(ratesDate), target, notes);

        List<ReportLine> lines = flowLines(AccountType.INCOME, false, period, converter);
        return new IncomeReport(target.getSymbol(), period, ratesDate, total(lines, target), lines, notes.list());
    }

    public CashflowReport generateCashflowReport(String currency, ReportPeriod period) {
        Asset target = reportCurrency(currency);
        LocalDate today = today();
        LocalDate ratesDate = period.ratesDate(today);
        Notes notes = new Notes();
        prices.refreshIfStale(target.getSymbol()).ifPresent(notes::add);
        Converter periodRates = new Converter(prices.oracle(ratesDate), target, notes);
        Converter todayRates = ratesDate.equals(today) ? periodRates : new Converter(prices.oracle(today), target, notes);

        List<ReportLine> incomeLines = flowLines(AccountType.INCOME, false, period, periodRates);
        List<ReportLine> expenseLines = flowLines(AccountType.EXPENSE, true, period, periodRates);

        Money income = total(incomeLines, target);
        Money expenses = total(expenseLines, target);
        Money net = income.minus(expenses);
        BigDecimal savingsRate = income.signum() > 0
                ? net.amount().multiply(BigDecimal.valueOf(100)).divide(income.amount(), 4, RoundingMode.HALF_UP)
                : null;

        LocalDate firstActivity = transactions.firstActivityDate().orElse(null);
        BigDecimal months = period.elapsedMonths(firstActivity, today);
        Money burn = months.signum() > 0
                ? Money.of(expenses.amount().divide(months, 4, RoundingMode.HALF_UP), target.getSymbol())
                : null;

        Money liquidCash = Money.zero(target.getSymbol());
        for (Account account : accounts.findLeaves()) {
            if (account.getMasterType() != AccountType.ASSET || account.getAsset().getCategory() != AssetCategory.CASH) {
                continue;
            }
            ReportLine line = todayRates.line(account,
                    Money.of(transactions.balanceOf(account, today), account.getAsset().getSymbol()));
            if (line.hasPrice()) {
                liquidCash = liquidCash.plus(line.converted());
            }
        }
        BigDecimal runway = burn != null && burn.signum() > 0
                ? liquidCash.amount().max(BigDecimal.ZERO).divide(burn.amount(), 4, RoundingMode.HALF_UP)
                : null;

        return new CashflowReport(target.getSymbol(), period, ratesDate, income, expenses, net, savingsRate, months,
                burn, liquidCash, runway, incomeLines, expenseLines, notes.list());
    }

    /**
     * Opening balances and reconciliation adjustments, per asset, against the total volume. A reversed adjustment and
     * its reversal cancel out and are left out.
     */
    public DataIntegrityReport generateDataIntegrityReport() {
        Map<Long, Long> reversedBy = transactions.reversedBy();
        Map<String, BigDecimal> opening = new HashMap<>();
        Map<String, BigDecimal> increase = new HashMap<>();
        Map<String, BigDecimal> decrease = new HashMap<>();

        for (Transaction tx : transactions.findByKind(TransactionKind.ADJUSTMENT)) {
            if (tx.getReversalOfId() != null || reversedBy.containsKey(tx.getId())) {
                continue;
            }
            Account system = tx.getFromAccount().getMasterType() == AccountType.SYSTEM ? tx.getFromAccount() : tx.getToAccount();
            SystemRole role = system.getSystemRole();
            if (role == null) {
                continue;
            }
            String symbol = system.getAsset().getSymbol();
            BigDecimal amount = tx.getFromAmount();
            switch (role) {
                case OPENING_BALANCE -> opening.merge(symbol, amount, BigDecimal::add);
                case BALANCE_INCREASE -> increase.merge(symbol, amount, BigDecimal::add);
                case BALANCE_DECREASE -> decrease.merge(symbol, amount, BigDecimal::add);
                case FEES -> { }
            }
        }

        DataIntegrityReport.Section openingSection = section(opening);
        DataIntegrityReport.Section increaseSection = section(increase);
        DataIntegrityReport.Section decreaseSection = section(decrease);

        BigDecimal totalVolume = transactions.totalVolume();
        BigDecimal adjustments = openingSection.total().add(increaseSection.total()).add(decreaseSection.total());
        BigDecimal health = totalVolume.signum() == 0
                ? BigDecimal.ONE
                : BigDecimal.ONE.subtract(adjustments.divide(totalVolume, 4, RoundingMode.HALF_UP));
        return new DataIntegrityReport(openingSection, increaseSection, decreaseSection, health);
    }

    /** The CASH asset for {@code currency}, or for the base currency when none is given. */
    private Asset reportCurrency(String currency) {
        String symbol = (currency == null || currency.isBlank() ? config.requireBaseCurrency() : currency)
                .trim().toUpperCase(Locale.ROOT);
        return assets.findBySymbolAndCategory(symbol, AssetCategory.CASH)
                .orElseThrow(() -> new NotFoundException("Currency not found: " + symbol));
    }

    /**
     * Net flow per leaf account of {@code type} in the period, converted and sorted largest first.
     * INCOME flows are Σfrom − Σto; with {@code negate} the sign flips to Σto − Σfrom, the EXPENSE balance rule.
     */
    private List<ReportLine> flowLines(AccountType type, boolean negate, ReportPeriod period, Converter converter) {
        List<ReportLine> lines = new ArrayList<>();
        for (TransactionStore.AccountFlow flow : transactions.netOutflowByAccountType(type, period.start(), period.end())) {
            BigDecimal net = negate ? flow.netOutflow().negate() : flow.netOutflow();
            if (net.signum() != 0) {
                lines.add(converter.line(flow.account(), Money.of(net, flow.account().getAsset().getSymbol())));
            }
        }
        lines.sort(Comparator.comparing((ReportLine l) -> l.hasPrice() ? l.converted().amount() : BigDecimal.ZERO).reversed());
        return lines;
    }

    private static Money total(List<ReportLine> lines, Asset target) {
        Money total = Money.zero(target.getSymbol());
        for (ReportLine line : lines) {
            if (line.hasPrice()) {
                total = total.plus(line.converted());
            }
        }
        return total;
    }

    private static DataIntegrityReport.Section section(Map<String, BigDecimal> breakdown) {
        BigDecimal total = breakdown.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        List<DataIntegrityReport.AssetLine> lines = breakdown.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(e -> new DataIntegrityReport.AssetLine(e.getKey(), e.getValue()))
                .toList();
        return new DataIntegrityReport.Section(breakdown.size(), total, lines);
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    /** Converts report lines into the target currency, noting each missing price once, and stale prices. */
    private record Converter(FinancialOracle oracle, Asset target, Notes notes) {

        ReportLine line(Account account, Money amount) {
            if (amount.isZero()) {
                return new ReportLine(account.getName(), amount, Money.zero(target.getSymbol()), null, false);
            }
            try {
                FinancialOracle.Rate rate = oracle.rate(account.getAsset(), target);
                boolean stale = oracle.isStale(rate);
                if (stale) {
                    notes.add("Prices marked * are more than " + oracle.staleAfterDays() + " days older than the report "
                            + "date. Update them with `price set` or `price import`.");
                }
                return new ReportLine(account.getName(), amount, amount.convert(rate.value(), target.getSymbol()),
                        rate.date(), stale);
            } catch (BusinessRuleException e) {
                notes.add(e.getMessage());
                return new ReportLine(account.getName(), amount, null, null, false);
            }
        }
    }

    /** Report notes in order, without duplicates. */
    private static final class Notes {
        private final Set<String> notes = new LinkedHashSet<>();

        void add(String note) {
            notes.add(note);
        }

        List<String> list() {
            return List.copyOf(notes);
        }
    }
}
