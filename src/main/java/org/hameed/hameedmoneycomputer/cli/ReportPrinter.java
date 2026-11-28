package org.hameed.hameedmoneycomputer.cli;

import org.hameed.hameedmoneycomputer.ledger.AccountView;
import org.hameed.hameedmoneycomputer.reporting.AccountAudit;
import org.hameed.hameedmoneycomputer.reporting.CashflowReport;
import org.hameed.hameedmoneycomputer.reporting.DataIntegrityReport;
import org.hameed.hameedmoneycomputer.reporting.IncomeReport;
import org.hameed.hameedmoneycomputer.reporting.LedgerAudit;
import org.hameed.hameedmoneycomputer.reporting.NetworthReport;
import org.hameed.hameedmoneycomputer.reporting.ReportLine;
import org.hameed.hameedmoneycomputer.shared.DateUtil;
import org.hameed.hameedmoneycomputer.shared.Money;

import java.io.PrintWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Terminal rendering of reports and audits. Lines in another asset show the native amount and the date of the price
 * used; {@code *} marks a price more than a week older than the report date.
 */
final class ReportPrinter {

    private static final String SEP = "──────────────────────────────────────────────────────────";
    private static final String LINE_FORMAT = "    %-31s %14s %s%s%n";
    private static final String TOTAL_FORMAT = "  %-33s %14s %s%n";
    private static final String RULE = "  %-33s %14s%n".formatted("", "──────────────");

    private ReportPrinter() {
    }

    static void print(PrintWriter out, NetworthReport r) {
        NumberFormat nf = CommandsUtil.twoDecimals();
        out.println(SEP);
        out.printf("  Net Worth Report — %s — %s%n", r.currency(), DateUtil.formatDate(r.asOf()));
        out.println(SEP);

        printSection(out, nf, "ASSETS", r.assetLines(), null);
        out.print(RULE);
        out.printf(TOTAL_FORMAT, "Total Assets", nf.format(r.totalAssets().amount()), r.currency());
        out.println();
        printSection(out, nf, "LIABILITIES", r.liabilityLines(), null);
        out.print(RULE);
        out.printf(TOTAL_FORMAT, "Total Liabilities", nf.format(r.totalLiabilities().amount()), r.currency());
        out.println(SEP);
        out.printf(TOTAL_FORMAT, "NET WORTH", nf.format(r.netWorth().amount()), r.currency());
        out.println(SEP);
        printFooter(out, r.notes());
    }

    static void print(PrintWriter out, IncomeReport r) {
        NumberFormat nf = CommandsUtil.twoDecimals();
        out.println(SEP);
        out.printf("  Income Report — %s%n", r.currency());
        out.printf("  Period: %s%n", r.period().describe());
        out.println(SEP);

        if (r.lines().isEmpty()) {
            out.println("  No income recorded for this period.");
            out.println(SEP);
            printFooter(out, r.notes());
            return;
        }
        printSection(out, nf, "INCOME BY SOURCE", r.lines(), r.totalIncome());
        out.print(RULE);
        out.printf(TOTAL_FORMAT, "Total Income", nf.format(r.totalIncome().amount()), r.currency());
        out.println(SEP);
        printRatesDate(out, r.lines(), r.ratesAsOf());
        printFooter(out, r.notes());
    }

    static void print(PrintWriter out, CashflowReport r) {
        NumberFormat nf = CommandsUtil.twoDecimals();
        String currency = r.currency();
        out.println(SEP);
        out.printf("  Cash Flow Report — %s%n", currency);
        out.printf("  Period: %s%n", r.period().describe());
        out.println(SEP);

        printSection(out, nf, "INFLOWS (Income)", r.incomeLines(), r.totalIncome());
        out.print(RULE);
        out.printf(TOTAL_FORMAT, "Total Income", nf.format(r.totalIncome().amount()), currency);
        out.println();
        printSection(out, nf, "OUTFLOWS (Expenses)", r.expenseLines(), r.totalExpenses());
        out.print(RULE);
        out.printf(TOTAL_FORMAT, "Total Expenses", nf.format(r.totalExpenses().amount()), currency);
        out.println(SEP);

        out.println("  SUMMARY");
        out.printf("    %-31s %14s %s%n", "Net Cash Flow", signed(nf, r.netCashFlow().amount()), currency);
        out.printf("    %-31s %14s%n", "Savings Rate",
                r.savingsRate() == null ? "n/a" : r.savingsRate().setScale(1, RoundingMode.HALF_UP).toPlainString() + "%");
        out.printf("    %-31s %14s%n", "Elapsed Months", r.elapsedMonths().setScale(2, RoundingMode.HALF_UP).toPlainString());
        out.printf("    %-31s %14s %s%n", "Avg Monthly Burn",
                r.avgMonthlyBurn() == null ? "n/a" : nf.format(r.avgMonthlyBurn().amount()), currency);
        out.printf("    %-31s %14s %s%n", "Liquid Cash (today)", nf.format(r.liquidCash().amount()), currency);
        out.printf("    %-31s %14s%n", "Runway",
                r.runwayMonths() == null ? "∞" : r.runwayMonths().setScale(1, RoundingMode.HALF_UP).toPlainString() + " months");
        out.println(SEP);
        printRatesDate(out, concat(r.incomeLines(), r.expenseLines()), r.ratesAsOf());
        out.println("  Transfers, exchanges and adjustments are not income or expenses.");
        printFooter(out, r.notes());
    }

    static void print(PrintWriter out, DataIntegrityReport r) {
        out.println("--- Data Integrity Report ---");

        printIntegritySection(out, "Opening Balances", r.openingBalances());
        printIntegritySection(out, "Balance Increase Adjustments", r.increaseAdjustments());
        printIntegritySection(out, "Balance Decrease Adjustments", r.decreaseAdjustments());

        out.println();
        out.printf("System Health: %.1f%%%n", r.systemHealth().multiply(BigDecimal.valueOf(100)));
    }

    static void print(PrintWriter out, AccountAudit audit) {
        AccountView account = audit.account();
        String assetLabel = account.folder() ? "(none)" : account.assetName() + " (" + account.assetSymbol() + ")";
        String dateRange = audit.firstTransaction() == null
                ? "N/A"
                : DateTimeFormatter.ISO_LOCAL_DATE.format(audit.firstTransaction()) + " to "
                  + DateTimeFormatter.ISO_LOCAL_DATE.format(audit.lastTransaction());

        out.println("--- AUDIT ACCOUNT ---");
        out.printf("Account:   %s (ID: %d)%n", account.name(), account.id());
        out.printf("Asset:     %s%n", assetLabel);
        out.printf("Type:      %s | Internal: %s%n", account.type(), account.internal());
        out.printf("Balance:   %s%n", audit.balance() == null ? "(folder)" : audit.balance());
        out.printf("Transactions: %d (%s)%n", audit.transactionCount(), dateRange);
        out.println();
    }

    static void print(PrintWriter out, LedgerAudit audit) {
        out.println("--- AUDIT TRAIL ---");
        out.printf("Leaf accounts: %d%n", audit.leafAccounts());
        out.printf("Total transactions: %d%n", audit.totalTransactions());
        out.println();
        if (audit.anomalyCount() == 0) {
            out.println("All accounts verified ✓");
        } else {
            out.println("Anomalies found: " + audit.anomalyCount());
            for (LedgerAudit.NegativeBalance negative : audit.negativeBalances()) {
                out.printf("  - NEGATIVE BALANCE: %s (ID: %d) = %s%n",
                        negative.accountName(), negative.accountId(), negative.balance().toPlainString());
            }
            if (audit.orphanedTotal() > 0) {
                out.printf("  - ORPHANED TRANSACTIONS: %d (from: %d, to: %d)%n",
                        audit.orphanedTotal(), audit.orphanedFrom(), audit.orphanedTo());
            }
        }
        out.println();
    }

    /**
     * Prints a titled list of lines; with a {@code total}, each line also shows its share of it.
     */
    private static void printSection(PrintWriter out, NumberFormat nf, String title, List<ReportLine> lines, Money total) {
        out.println("  " + title);
        if (lines.isEmpty()) {
            out.println("    (none)");
            return;
        }
        for (ReportLine line : lines) {
            String value = line.hasPrice() ? nf.format(line.converted().amount()) : "n/a";
            String currency = line.hasPrice() ? line.converted().asset() + (line.stale() ? "*" : " ") : "    ";
            StringBuilder extra = new StringBuilder();
            if (total != null && line.hasPrice()) {
                extra.append(' ').append("%6s".formatted(share(line.converted().amount(), total.amount())));
            }
            if (!line.hasPrice()) {
                extra.append(" (").append(nf.format(line.amount().amount())).append(' ').append(line.amount().asset())
                        .append(": no price)");
            } else if (line.foreign()) {
                extra.append(" (").append(nf.format(line.amount().amount())).append(' ').append(line.amount().asset());
                if (line.rateDate() != null) {
                    extra.append(" @ ").append(DateUtil.formatDate(line.rateDate()));
                }
                extra.append(')');
            }
            out.printf(LINE_FORMAT, truncate(line.accountName(), 31), value, currency, extra);
        }
    }

    private static void printRatesDate(PrintWriter out, List<ReportLine> lines, java.time.LocalDate ratesAsOf) {
        if (lines.stream().anyMatch(ReportLine::foreign)) {
            out.println("  Foreign amounts converted with prices as of " + DateUtil.formatDate(ratesAsOf) + ".");
        }
    }

    private static void printFooter(PrintWriter out, List<String> notes) {
        for (String note : notes) {
            out.println("  ! " + note);
        }
    }

    private static void printIntegritySection(PrintWriter out, String title, DataIntegrityReport.Section section) {
        out.println("  " + title + ":");
        out.println("    Total Count: " + section.count());
        out.println("    Total " + title + ":");
        for (DataIntegrityReport.AssetLine line : section.breakdown()) {
            out.printf("      %s %s%n", line.amount().stripTrailingZeros().toPlainString(), line.symbol());
        }
        out.println();
    }

    private static List<ReportLine> concat(List<ReportLine> a, List<ReportLine> b) {
        return java.util.stream.Stream.concat(a.stream(), b.stream()).toList();
    }

    private static String signed(NumberFormat nf, BigDecimal value) {
        return (value.signum() > 0 ? "+" : "") + nf.format(value);
    }

    private static String share(BigDecimal amount, BigDecimal total) {
        if (total.signum() <= 0) {
            return "";
        }
        return amount.multiply(BigDecimal.valueOf(100)).divide(total, 1, RoundingMode.HALF_UP).toPlainString() + "%";
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
