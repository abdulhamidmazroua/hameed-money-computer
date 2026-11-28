package org.hameed.hameedmoneycomputer.ledger;

import jakarta.persistence.EntityManager;
import org.hameed.hameedmoneycomputer.reporting.ReportService;
import org.hameed.hameedmoneycomputer.shared.BusinessRuleException;
import org.hameed.hameedmoneycomputer.shared.Money;
import org.hameed.hameedmoneycomputer.shared.ValidationException;
import org.hameed.hameedmoneycomputer.support.IntegrationTest;
import org.hameed.hameedmoneycomputer.support.LedgerFixture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.hameed.hameedmoneycomputer.ledger.TransactionKind.*;
import static org.junit.jupiter.api.Assertions.*;

/** Posting rules: kinds from account types, fees as separate postings, corrections as reversal entries. */
class LedgerTest extends IntegrationTest {

    @Autowired LedgerFixture ledger;
    @Autowired TransactionService transactions;
    @Autowired AccountService accounts;
    @Autowired ReportService reports;
    @Autowired EntityManager em;

    AccountView bank;
    AccountView card;
    AccountView salary;
    AccountView food;
    AccountView euro;

    @BeforeEach
    void setUp() {
        bank = ledger.assetWithOpening("L Bank", "USD", "1000");   // 01-10-2025
        card = ledger.account("L Card", AccountType.LIABILITY, "USD");
        salary = ledger.account("L Salary", AccountType.INCOME, "USD");
        food = ledger.account("L Food", AccountType.EXPENSE, "USD");
        euro = ledger.account("L Euro", AccountType.ASSET, "EUR");
    }

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), () -> "expected " + expected + " but was " + actual);
    }

    /** Forgets loaded entities, so the next reads load from the database as the shell does (one transaction per command). */
    private void fromDatabase() {
        em.flush();
        em.clear();
    }

    private List<TransactionView> all() {
        return transactions.getTransactions(TransactionFilter.all());
    }

    @Test
    void theKindFollowsFromTheAccounts() {
        assertEquals(INCOME, ledger.move(salary, bank, "100", "01-11-2025").kind());
        assertEquals(EXPENSE, ledger.move(bank, food, "10", "02-11-2025").kind());
        assertEquals(EXPENSE, ledger.move(food, bank, "5", "03-11-2025").kind(), "a refund is still an expense");
        assertEquals(TRANSFER, ledger.move(bank, card, "20", "04-11-2025").kind());
        assertEquals(EXCHANGE, ledger.move(bank, euro, "110", "100", "05-11-2025").kind());

        List<TransactionView> adjustments = transactions.getTransactions(new TransactionFilter(ADJUSTMENT, null, null, null, null));
        assertEquals(1, adjustments.size());
        assertEquals("USD:Opening Balance", adjustments.getFirst().from().accountName());
        assertEquals(LedgerFixture.OPENING_DATE, adjustments.getFirst().date());
    }

    @Test
    void listingIsChronological() {
        ledger.move(bank, food, "10", "03-11-2025");
        ledger.move(bank, food, "20", "01-11-2025");

        List<LocalDate> dates = all().stream().map(TransactionView::date).toList();
        assertEquals(dates.stream().sorted().toList(), dates);
    }

    @Test
    void bothSidesMustMatchInTheSameAsset() {
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> ledger.move(bank, card, "100", "99", "01-11-2025"));
        assertTrue(e.getMessage().contains("Record fees separately"));
    }

    @Test
    void oneSideMustBeAnAssetOrLiability() {
        assertThrows(BusinessRuleException.class, () -> ledger.move(salary, food, "10", "01-11-2025"));
    }

    @Test
    void foldersAndNonPositiveAmountsAreRejected() {
        AccountView folder = accounts.createAccount(new AccountCreateDto("L Folder", AccountType.ASSET, null, null));
        assertThrows(BusinessRuleException.class, () -> ledger.move(folder, food, "10", "01-11-2025"));
        assertThrows(ValidationException.class, () -> ledger.move(bank, food, "0", "01-11-2025"));
        assertThrows(ValidationException.class, () -> ledger.move(bank, food, "-5", "01-11-2025"));
    }

    @Test
    void aFeeIsItsOwnExpensePaidByTheAssetSide() {
        List<TransactionView> posted = ledger.post(bank, euro, "110", "100", "05-11-2025", "2.50");

        assertEquals(2, posted.size());
        TransactionView main = posted.get(0);
        TransactionView fee = posted.get(1);
        assertEquals(EXCHANGE, main.kind());
        assertEquals(EXPENSE, fee.kind());
        assertEquals(main.id(), fee.feeForId());
        assertEquals(main.date(), fee.date());
        assertEquals("USD:L Bank", fee.from().accountName());
        assertEquals("USD:Fees", fee.to().accountName());
        assertEquals(Money.of("2.50", "USD"), fee.from().amount());

        assertAmount("887.50", ledger.balance(bank));   // 1000 - 110 - 2.50
        assertAmount("100", ledger.balance(euro));
        assertEquals(AccountType.EXPENSE, accounts.getAccountByName("USD:Fees").type());
    }

    @Test
    void aFeeLoadsWithoutItsTransaction() {
        ledger.post(bank, euro, "110", "100", "05-11-2025", "2.50");
        fromDatabase();

        List<TransactionView> expenses = transactions.getTransactions(new TransactionFilter(EXPENSE, null, null, null, null));

        assertEquals(1, expenses.size());
        assertNotNull(expenses.getFirst().feeForId());
    }

    @Test
    void aFeeOnIncomeIsPaidByTheReceivingAccount() {
        List<TransactionView> posted = ledger.post(salary, bank, "100", "100", "01-11-2025", "1");

        assertEquals("USD:L Bank", posted.get(1).from().accountName());
        assertAmount("1099", ledger.balance(bank));
    }

    @Test
    void aFeeAccountMustBeAnExpenseInThePayersAsset() {
        assertThrows(BusinessRuleException.class, () -> transactions.createTransaction(new TransactionCreateDto(
                "x", bank.id(), food.id(), BigDecimal.TEN, BigDecimal.TEN, LocalDate.of(2025, 11, 1), BigDecimal.ONE, salary.id())));
    }

    @Test
    void reversingCancelsATransactionAndItsFees() {
        List<TransactionView> posted = ledger.post(bank, euro, "110", "100", "05-11-2025", "2.50");
        long mainId = posted.get(0).id();
        fromDatabase();

        List<TransactionView> reversals = transactions.reverse(mainId);

        assertEquals(2, reversals.size());
        TransactionView reversal = reversals.get(0);
        assertEquals(mainId, reversal.reversalOfId());
        assertEquals(LocalDate.of(2025, 11, 5), reversal.date(), "booked on the original date");
        assertEquals(EXCHANGE, reversal.kind());
        assertEquals("USD:L Bank", reversal.to().accountName());
        assertEquals(posted.get(1).id(), reversals.get(1).reversalOfId());
        assertEquals(reversal.id(), reversals.get(1).feeForId());

        assertAmount("1000", ledger.balance(bank));
        assertAmount("0", ledger.balance(euro));
        TransactionView original = all().stream().filter(t -> t.id() == mainId).findFirst().orElseThrow();
        assertEquals(reversal.id(), original.reversedById());

        assertThrows(BusinessRuleException.class, () -> transactions.reverse(mainId), "only once");
        assertThrows(BusinessRuleException.class, () -> transactions.reverse(reversal.id()), "a reversal is final");
    }

    @Test
    void aReversedOpeningBalanceLeavesTheIntegrityReport() {
        TransactionView opening = transactions.getTransactions(new TransactionFilter(ADJUSTMENT, null, null, null, null)).getFirst();
        assertEquals(1, reports.generateDataIntegrityReport().openingBalances().count());

        transactions.reverse(opening.id());

        assertEquals(0, reports.generateDataIntegrityReport().openingBalances().count());
        assertAmount("0", ledger.balance(bank));
    }

    @Test
    void reconciliationIsDated() {
        ledger.move(bank, food, "200", "05-11-2025");

        accounts.reconcile(bank.id(), new BigDecimal("750"), LocalDate.of(2025, 11, 10));

        assertAmount("800", ledger.balance(bank, LocalDate.of(2025, 11, 9)));
        assertAmount("750", ledger.balance(bank, LocalDate.of(2025, 11, 10)));
        assertAmount("750", ledger.balance(bank));
        assertEquals(1, reports.generateDataIntegrityReport().decreaseAdjustments().count());

        int before = all().size();
        accounts.reconcile(bank.id(), new BigDecimal("750"), null);
        assertEquals(before, all().size(), "nothing to adjust");
    }

    @Test
    void openingBalancesAreDated() {
        accounts.openBalance(euro.id(), new BigDecimal("50"), LocalDate.of(2026, 1, 15));

        assertAmount("0", ledger.balance(euro, LocalDate.of(2026, 1, 14)));
        assertAmount("50", ledger.balance(euro, LocalDate.of(2026, 1, 15)));
    }
}
