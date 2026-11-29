package org.hameed.hameedmoneycomputer.reporting;

import org.hameed.hameedmoneycomputer.ledger.AccountType;
import org.hameed.hameedmoneycomputer.ledger.AccountView;
import org.hameed.hameedmoneycomputer.ledger.TransactionFilter;
import org.hameed.hameedmoneycomputer.ledger.TransactionOrigin;
import org.hameed.hameedmoneycomputer.ledger.TransactionService;
import org.hameed.hameedmoneycomputer.ledger.TransactionView;
import org.hameed.hameedmoneycomputer.support.IntegrationTest;
import org.hameed.hameedmoneycomputer.support.LedgerFixture;
import org.hameed.hameedmoneycomputer.support.TestSupportConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Balances and reports over a small USD ledger (plus EUR/JPY where noted). Dates are fixed in the past; "today" is
 * {@link TestSupportConfig#TODAY}. No test relies on the base currency, which other tests may change.
 */
class LedgerAndReportsTest extends IntegrationTest {

    private static final ReportPeriod NOV_2025 = new ReportPeriod(LocalDate.of(2025, 11, 1), LocalDate.of(2025, 11, 30), "Custom");
    private static final LocalDate TODAY = TestSupportConfig.TODAY;

    @Autowired LedgerFixture ledger;
    @Autowired ReportService reports;
    @Autowired TransactionService transactions;

    AccountView bank;
    AccountView card;
    AccountView salary;
    AccountView food;

    @BeforeEach
    void ledger() {
        bank = ledger.assetWithOpening("Test Bank", "USD", "1000");   // booked on 01-10-2025
        card = ledger.account("Test Card", AccountType.LIABILITY, "USD");
        salary = ledger.account("Test Salary", AccountType.INCOME, "USD");
        food = ledger.account("Test Food", AccountType.EXPENSE, "USD");

        ledger.move(salary, bank, "3000", "01-11-2025");   // income
        ledger.move(bank, food, "200", "05-11-2025");      // spending from bank
        ledger.move(card, food, "100", "10-11-2025");      // spending on card (debt grows)
        ledger.move(bank, card, "50", "20-11-2025");       // partial card payment (transfer)
        ledger.move(food, bank, "20", "21-11-2025");       // refund
        ledger.move(salary, bank, "999", "01-12-2025");    // outside the November period
    }

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), () -> "expected " + expected + " but was " + actual);
    }

    private static ReportLine line(List<ReportLine> lines, String accountName) {
        return lines.stream().filter(l -> l.accountName().equals(accountName)).findFirst().orElseThrow();
    }

    @Test
    void transactionsRecordTheirOrigin() {
        // Opening balances are posted by the system; transactions you enter are manual.
        List<TransactionView> intoBank = transactions.getTransactions(new TransactionFilter(null, null, bank.id(), null, null));
        TransactionView opening = intoBank.stream().filter(t -> t.date().equals(LedgerFixture.OPENING_DATE)).findFirst().orElseThrow();
        TransactionView earned = intoBank.stream().filter(t -> t.date().equals(LocalDate.of(2025, 11, 1))).findFirst().orElseThrow();
        assertEquals(TransactionOrigin.SYSTEM, opening.origin());
        assertEquals(TransactionOrigin.MANUAL, earned.origin());
    }

    @Test
    void balancesFollowTheTypeRules() {
        assertAmount("4769", ledger.balance(bank));   // 1000 + 3000 - 200 - 50 + 20 + 999
        assertAmount("50", ledger.balance(card));     // debt: 100 borrowed - 50 repaid
        assertAmount("3999", ledger.balance(salary)); // earned
        assertAmount("280", ledger.balance(food));    // 200 + 100 - 20 refund
    }

    @Test
    void balancesAsOfADateCountOnlyTransactionsBookedUntilThen() {
        assertAmount("0", ledger.balance(bank, LocalDate.of(2025, 9, 30)));
        assertAmount("1000", ledger.balance(bank, LocalDate.of(2025, 10, 31)));
        assertAmount("3800", ledger.balance(bank, LocalDate.of(2025, 11, 5)));  // the whole day counts
        assertAmount("3770", ledger.balance(bank, LocalDate.of(2025, 11, 30)));
    }

    @Test
    void openingBalanceIsASystemAdjustment() {
        DataIntegrityReport integrity = reports.generateDataIntegrityReport();
        assertTrue(integrity.openingBalances().count() >= 1);
        assertTrue(integrity.openingBalances().breakdown().stream()
                .anyMatch(l -> l.symbol().equals("USD") && l.amount().compareTo(new BigDecimal("1000")) >= 0));
    }

    @Test
    void networthIsAssetsMinusLiabilities() {
        NetworthReport nw = reports.generateNetworthReport("USD", null);

        assertEquals(TODAY, nw.asOf());
        assertAmount("4769", line(nw.assetLines(), "USD:Test Bank").converted().amount());
        assertAmount("50", line(nw.liabilityLines(), "USD:Test Card").converted().amount());
        assertEquals(nw.totalAssets().minus(nw.totalLiabilities()), nw.netWorth());
    }

    @Test
    void networthConvertsWithStoredPrices() {
        ledger.price("EUR", "USD", "1.10", TODAY);
        AccountView euro = ledger.assetWithOpening("Test Euro", "EUR", "100");

        NetworthReport inEur = reports.generateNetworthReport("EUR", null);
        ReportLine bankLine = line(inEur.assetLines(), "USD:Test Bank");

        assertAmount("4769", bankLine.amount().amount());
        assertAmount("4335.45", bankLine.converted().amount().setScale(2, RoundingMode.HALF_UP));
        assertEquals(TODAY, bankLine.rateDate());
        assertFalse(bankLine.stale());
        assertAmount("100", line(inEur.assetLines(), euro.name()).converted().amount());
    }

    @Test
    void networthOnAPastDateUsesThatDaysBalancesAndPrices() {
        ledger.price("EUR", "USD", "1.20", LocalDate.of(2025, 10, 15));
        ledger.price("EUR", "USD", "1.10", TODAY);

        NetworthReport nw = reports.generateNetworthReport("EUR", LocalDate.of(2025, 11, 30));
        ReportLine bankLine = line(nw.assetLines(), "USD:Test Bank");

        assertAmount("3770", bankLine.amount().amount());
        assertAmount("3141.67", bankLine.converted().amount().setScale(2, RoundingMode.HALF_UP));  // 3770 / 1.20
        assertEquals(LocalDate.of(2025, 10, 15), bankLine.rateDate());
        assertTrue(bankLine.stale(), "46 days older than the report date, past the default 31");
        assertTrue(nw.notes().stream().anyMatch(n -> n.startsWith("Prices marked * are more than 31 days older")),
                () -> "notes: " + nw.notes());
    }

    @Test
    void networthNeedsNoPriceForZeroBalances() {
        ledger.account("Test Yen", AccountType.ASSET, "JPY");

        ReportLine yen = line(reports.generateNetworthReport("USD", null).assetLines(), "JPY:Test Yen");

        assertTrue(yen.hasPrice());
        assertAmount("0", yen.converted().amount());
    }

    @Test
    void networthLeavesOutLinesWithoutAPriceAndSaysWhy() {
        ledger.assetWithOpening("Test Yen", "JPY", "5000");

        NetworthReport nw = reports.generateNetworthReport("USD", null);

        assertFalse(line(nw.assetLines(), "JPY:Test Yen").hasPrice());
        assertAmount("4769", nw.totalAssets().amount());
        assertTrue(nw.notes().stream().anyMatch(n -> n.startsWith("No price for JPY")), () -> "notes: " + nw.notes());
    }

    @Test
    void incomeReportSumsIncomeInPeriod() {
        IncomeReport income = reports.generateIncomeReport("USD", NOV_2025);

        assertAmount("3000", line(income.lines(), "USD:Test Salary").amount().amount());
        assertEquals(LocalDate.of(2025, 11, 30), income.ratesAsOf());
    }

    @Test
    void cashflowExcludesTransfersAndOpeningBalances() {
        CashflowReport cf = reports.generateCashflowReport("USD", NOV_2025);

        assertAmount("280", line(cf.expenseLines(), "USD:Test Food").amount().amount());   // card spend counts; card payment and opening don't

        // Only this test's data has transactions (the seed has none), so totals are exact.
        assertAmount("3000", cf.totalIncome().amount());
        assertAmount("280", cf.totalExpenses().amount());
        assertAmount("2720", cf.netCashFlow().amount());
        assertAmount("90.6667", cf.savingsRate().setScale(4, RoundingMode.HALF_UP));
        assertAmount("0.9856", cf.elapsedMonths());   // 30 days / 30.436875
        assertAmount("284.09", cf.avgMonthlyBurn().amount().setScale(2, RoundingMode.HALF_UP));
        assertAmount("4769", cf.liquidCash().amount());
    }
}
