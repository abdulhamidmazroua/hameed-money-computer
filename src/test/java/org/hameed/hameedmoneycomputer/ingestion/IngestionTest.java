package org.hameed.hameedmoneycomputer.ingestion;

import org.hameed.hameedmoneycomputer.ledger.AccountCreateDto;
import org.hameed.hameedmoneycomputer.ledger.AccountService;
import org.hameed.hameedmoneycomputer.ledger.AccountType;
import org.hameed.hameedmoneycomputer.ledger.AccountView;
import org.hameed.hameedmoneycomputer.ledger.TransactionFilter;
import org.hameed.hameedmoneycomputer.ledger.TransactionOrigin;
import org.hameed.hameedmoneycomputer.ledger.TransactionService;
import org.hameed.hameedmoneycomputer.ledger.TransactionView;
import org.hameed.hameedmoneycomputer.market.AssetCategory;
import org.hameed.hameedmoneycomputer.market.AssetCreateDto;
import org.hameed.hameedmoneycomputer.market.AssetService;
import org.hameed.hameedmoneycomputer.shared.BusinessRuleException;
import org.hameed.hameedmoneycomputer.shared.NotFoundException;
import org.hameed.hameedmoneycomputer.shared.ValidationException;
import org.hameed.hameedmoneycomputer.support.IntegrationTest;
import org.hameed.hameedmoneycomputer.support.LedgerFixture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Imports of canonical CSV files: validation, staging, review, posting, duplicates, records that confirm
 * transactions already in the ledger, balance checks and undo. The bank is "USD:Bank" (1000 USD opening balance);
 * the broker is the folder "Broker" with "USD:Broker Cash" (2000 USD), "EUR:Broker EUR" and "AAPL:Broker".
 */
class IngestionTest extends IntegrationTest {

    private static final String HEADER = "date,type,asset,quantity,amount,currency,fee,reference,description,counter_account\n";

    @Autowired IngestionService ingestion;
    @Autowired LedgerFixture ledger;
    @Autowired AccountService accounts;
    @Autowired AssetService assets;
    @Autowired TransactionService transactions;

    AccountView bank;
    AccountView food;
    AccountView salary;
    AccountView broker;
    AccountView brokerCash;
    AccountView brokerEur;
    AccountView brokerAapl;

    @BeforeEach
    void accounts() {
        long aapl = assets.createAsset(new AssetCreateDto("Apple Inc.", "AAPL", AssetCategory.STOCK, "USD")).id();
        bank = ledger.assetWithOpening("Bank", "USD", "1000");
        food = ledger.account("Food", AccountType.EXPENSE, "USD");
        salary = ledger.account("Salary", AccountType.INCOME, "USD");
        broker = accounts.createAccount(new AccountCreateDto("Broker", AccountType.ASSET, null, null));
        brokerCash = accounts.createAccountWithOpeningBalance("Broker Cash", broker.id(), "USD", new BigDecimal("2000"),
                LedgerFixture.OPENING_DATE);
        brokerEur = accounts.createAccountWithOpeningBalance("Broker EUR", broker.id(), "EUR", BigDecimal.ZERO,
                LedgerFixture.OPENING_DATE);
        brokerAapl = accounts.createAccount(new AccountCreateDto("Broker", AccountType.ASSET, broker.id(), aapl));
    }

    // ─── validation ─────────────────────────────────────────────────────────────

    @Test
    void aMalformedRowRejectsTheWholeFile() throws IOException {
        Path file = csv("""
                2025-11-01,cash,,,-5,USD,,,FINE,USD:Food
                2025-13-01,cash,,,-5,USD,,,BAD DATE,
                2025-11-01,shopping,,,-5,USD,,,BAD TYPE,
                """);

        ValidationException e = assertThrows(ValidationException.class, () -> ingestion.stageFile(file, bank.name()));

        assertTrue(e.getMessage().contains("line 3"), e.getMessage());
        assertTrue(e.getMessage().contains("line 4"), e.getMessage());
        assertFalse(e.getMessage().contains("line 2"), e.getMessage());
        assertTrue(ingestion.imports().isEmpty());
    }

    @Test
    void eventsAreCheckedAgainstTheLedgerBeforeAnythingIsStaged() throws IOException {
        Path file = csv("""
                2025-11-01,cash,,,-5,,,,NO CURRENCY,
                2025-11-01,cash,,,-5,XYZ,,,UNKNOWN CURRENCY,
                2025-11-01,buy,AAPL,10,-100,USD,,,COUNTER ON A BUY,USD:Food
                2025-11-01,cash,,,-5,USD,,,FOLDER,Broker
                2025-11-01,cash,,,-5,USD,,,FINE,USD:Food
                """);

        ValidationException e = assertThrows(ValidationException.class, () -> ingestion.stageFile(file, bank.name()));

        for (int line = 2; line <= 5; line++) {
            assertTrue(e.getMessage().contains("line " + line + ":"), e.getMessage());
        }
        assertFalse(e.getMessage().contains("line 6:"), e.getMessage());
        assertTrue(ingestion.imports().isEmpty());
    }

    @Test
    void columnsMayComeInAnyOrderAfterAByteOrderMark() throws IOException {
        Path file = Files.createTempFile("import-", ".csv");
        file.toFile().deleteOnExit();
        Files.writeString(file, """
                \uFEFFdescription,amount,currency,date,type,asset,quantity,fee,reference,counter_account
                "LUNCH, WITH TEAM",-30,usd,2025-11-05,CASH,,,,,USD:Food
                """);

        ImportReview staged = ingestion.stageFile(file, bank.name());

        assertEquals("LUNCH, WITH TEAM", staged.lines().getFirst().description());
        assertEquals(Resolution.COLUMN, staged.lines().getFirst().resolution());
        assertAmount("-30", staged.lines().getFirst().delta().amount());
    }

    @Test
    void aMissingColumnIsNamed() throws IOException {
        Path file = Files.createTempFile("import-", ".csv");
        file.toFile().deleteOnExit();
        Files.writeString(file, "date,type,amount,currency\n2025-11-05,cash,-30,USD\n");

        ValidationException e = assertThrows(ValidationException.class, () -> ingestion.stageFile(file, bank.name()));

        assertTrue(e.getMessage().contains("counter_account"), e.getMessage());
    }

    @Test
    void aFolderNeedsOneAccountForEachAssetItReports() throws IOException {
        Path file = csv("""
                2025-11-01,cash,,,-5,GBP,,,POUNDS,
                """);

        ValidationException e = assertThrows(ValidationException.class, () -> ingestion.stageFile(file, broker.name()));

        assertTrue(e.getMessage().contains("no account in GBP under 'Broker'"), e.getMessage());
    }

    // ─── staging, review and posting ────────────────────────────────────────────

    @Test
    void anImportIsPendingUntilEveryRecordHasAnAccount() throws IOException {
        ImportReview staged = ingestion.stageFile(csv("""
                2025-11-03,cash,,,-45.10,USD,,,CARREFOUR 4471,
                2025-11-04,cash,,,-12.00,USD,,,CARREFOUR 9120,
                2025-11-05,cash,,,3000,USD,,,ACME PAYROLL,USD:Salary
                """), bank.name());
        long id = staged.importRun().id();

        assertEquals(ImportStatus.PENDING, staged.importRun().status());
        assertEquals(2, staged.importRun().unresolved());
        assertEquals(List.of(ImportReview.Action.WAIT, ImportReview.Action.WAIT, ImportReview.Action.POST),
                staged.lines().stream().map(ImportReview.Line::action).toList());
        assertEquals("CARREFOUR", staged.lines().getFirst().merchant());
        assertAmount("1000", ledger.balance(bank));
        assertThrows(BusinessRuleException.class, () -> ingestion.post(id));

        assertEquals(2, ingestion.assign(id, null, "carrefour", food.name()));
        PostResult result = ingestion.post(id);

        assertEquals(3, result.posted());
        assertEquals(ImportStatus.POSTED, result.importRun().status());
        assertAmount("3942.90", ledger.balance(bank));
        assertAmount("57.10", ledger.balance(food));
        assertTrue(all().stream().filter(t -> t.description().startsWith("CARREFOUR"))
                .allMatch(t -> t.origin() == TransactionOrigin.IMPORT));
    }

    @Test
    void aBuyPostsTheTradeAndItsFeeSeparately() throws IOException {
        ingestion.post(ingestion.stageFile(csv("""
                2025-11-10,buy,AAPL,10,-1500,USD,1.5,T-1,Bought AAPL,
                2025-11-12,fx,EUR,360,-400,USD,,T-2,USD to EUR,
                """), broker.name()).importRun().id());

        assertAmount("10", ledger.balance(brokerAapl));
        assertAmount("360", ledger.balance(brokerEur));
        assertAmount("98.5", ledger.balance(brokerCash));
        AccountView fees = accounts.getAccountByName("USD:Fees");
        assertAmount("1.5", ledger.balance(fees));
    }

    @Test
    void incomeAndTaxesGoToTheirRoleAccounts() throws IOException {
        ImportReview staged = ingestion.stageFile(csv("""
                2025-11-15,dividend,,,12.50,USD,,,AAPL dividend,
                2025-11-15,tax,,,-1.88,USD,,,AAPL withholding,
                """), broker.name());

        assertEquals(List.of("USD:Dividends (new)", "USD:Taxes (new)"),
                staged.lines().stream().map(ImportReview.Line::counter).toList());
        ingestion.post(staged.importRun().id());

        AccountView dividends = accounts.getAccountByName("USD:Dividends");
        assertEquals(AccountType.INCOME, dividends.type());
        assertAmount("12.50", ledger.balance(dividends));
        assertAmount("1.88", ledger.balance(accounts.getAccountByName("USD:Taxes")));
        assertAmount("2010.62", ledger.balance(brokerCash));
    }

    // ─── duplicates ─────────────────────────────────────────────────────────────

    @Test
    void rowsAnEarlierImportRecordedAreSkipped() throws IOException {
        Path november = csv("""
                2025-11-03,cash,,,-45.10,USD,,,CARREFOUR 4471,USD:Food
                2025-11-04,cash,,,-12.00,USD,,,CARREFOUR 9120,USD:Food
                """);
        ingestion.post(ingestion.stageFile(november, bank.name()).importRun().id());

        ImportReview overlap = ingestion.stageFile(csv("""
                2025-11-04,cash,,,-12.00,USD,,,CARREFOUR 9120,USD:Food
                2025-11-06,cash,,,-7.00,USD,,,BAKERY,USD:Food
                """), bank.name());
        PostResult result = ingestion.post(overlap.importRun().id());

        assertEquals(1, overlap.importRun().duplicates());
        assertEquals(1, result.posted());
        assertEquals(1, result.skipped());
        assertAmount("935.90", ledger.balance(bank));
        BusinessRuleException again = assertThrows(BusinessRuleException.class, () -> ingestion.stageFile(november, bank.name()));
        assertTrue(again.getMessage().contains("already import #"), again.getMessage());
    }

    @Test
    void identicalRowsOnTheSameDayAreDifferentEvents() throws IOException {
        ingestion.post(ingestion.stageFile(csv("""
                2025-11-07,cash,,,-3.50,USD,,,COFFEE,USD:Food
                2025-11-07,cash,,,-3.50,USD,,,COFFEE,USD:Food
                """), bank.name()).importRun().id());

        PostResult result = ingestion.post(ingestion.stageFile(csv("""
                2025-11-07,cash,,,-3.50,USD,,,COFFEE,USD:Food
                2025-11-07,cash,,,-3.50,USD,,,COFFEE,USD:Food
                2025-11-07,cash,,,-3.50,USD,,,COFFEE,USD:Food
                """), bank.name()).importRun().id());

        assertEquals(1, result.posted());
        assertEquals(2, result.skipped());
        assertAmount("10.50", ledger.balance(food));
    }

    @Test
    void aReferenceIdentifiesARowWhateverElseChanges() throws IOException {
        ingestion.post(ingestion.stageFile(csv("""
                2025-11-10,buy,AAPL,10,-1500,USD,1.5,T-1,Bought AAPL,
                """), broker.name()).importRun().id());

        PostResult result = ingestion.post(ingestion.stageFile(csv("""
                2025-11-10,buy,AAPL,10,-1500,USD,1.5,T-1,BOT 10 AAPL @ 150,
                """), broker.name()).importRun().id());

        assertEquals(0, result.posted());
        assertEquals(1, result.skipped());
        assertAmount("10", ledger.balance(brokerAapl));
    }

    // ─── one movement, many sources ─────────────────────────────────────────────

    @Test
    void aTransferBothSidesReportIsOneTransaction() throws IOException {
        ingestion.post(ingestion.stageFile(csv("""
                2025-11-30,transfer_out,,,-500,USD,,,Wire to broker,USD:Broker Cash
                """), bank.name()).importRun().id());
        int before = all().size();

        ImportReview brokerSide = ingestion.stageFile(csv("""
                2025-12-01,transfer_in,,,500,USD,,,Deposit,
                """), broker.name());
        PostResult result = ingestion.post(brokerSide.importRun().id());

        ImportReview.Line deposit = brokerSide.lines().getFirst();
        assertEquals(Resolution.MATCHED, deposit.resolution());
        assertEquals(ImportReview.Action.CONFIRM, deposit.action());
        assertEquals(bank.name(), deposit.counter());
        assertEquals(0, result.posted());
        assertEquals(1, result.confirmed());
        assertEquals(before, all().size());
        assertAmount("500", ledger.balance(bank));
        assertAmount("2500", ledger.balance(brokerCash));
    }

    @Test
    void theSideImportedSecondConfirmsWhicheverCameFirst() throws IOException {
        ingestion.post(ingestion.stageFile(csv("""
                2025-12-01,transfer_in,,,500,USD,,,Deposit,USD:Bank
                """), broker.name()).importRun().id());

        PostResult result = ingestion.post(ingestion.stageFile(csv("""
                2025-11-30,transfer_out,,,-500,USD,,,Wire to broker,
                """), bank.name()).importRun().id());

        assertEquals(1, result.confirmed());
        assertEquals(0, result.posted());
        assertAmount("500", ledger.balance(bank));
    }

    @Test
    void aRecordStagedBeforeTheOtherSideWasPostedStillConfirmsIt() throws IOException {
        ingestion.addRule("deposit", salary.name());
        ImportReview staged = ingestion.stageFile(csv("""
                2025-12-01,transfer_in,,,500,USD,,,Deposit,
                """), broker.name());
        assertEquals(Resolution.RULE, staged.lines().getFirst().resolution());

        ingestion.post(ingestion.stageFile(csv("""
                2025-11-30,transfer_out,,,-500,USD,,,Wire to broker,USD:Broker Cash
                """), bank.name()).importRun().id());
        PostResult result = ingestion.post(staged.importRun().id());

        assertEquals(1, result.confirmed());
        assertEquals(0, result.posted());
        assertEquals(Resolution.MATCHED, ingestion.review(staged.importRun().id()).lines().getFirst().resolution());
        assertAmount("2500", ledger.balance(brokerCash));
        assertAmount("0", ledger.balance(salary));
    }

    @Test
    void aRecordConfirmsATransactionEnteredByHand() throws IOException {
        ledger.move(bank, food, "42", "10-11-2025");
        int before = all().size();

        ImportReview staged = ingestion.stageFile(csv("""
                2025-11-11,cash,,,-42,USD,,,SPINNEYS 0042,
                """), bank.name());
        long id = staged.importRun().id();
        ingestion.post(id);

        assertEquals(food.name(), staged.lines().getFirst().counter());
        assertEquals(before, all().size());
        UndoResult undo = ingestion.undo(id);
        assertEquals(0, undo.reversed());
        assertEquals(1, undo.released());
        assertAmount("958", ledger.balance(bank));
    }

    // ─── balance checks ─────────────────────────────────────────────────────────

    @Test
    void aBalanceTheSourceStatesMustAgreeBeforeAnythingIsPosted() throws IOException {
        ImportReview wrong = ingestion.stageFile(csv("""
                2025-11-05,cash,,,-30,USD,,,LUNCH,USD:Food
                2025-11-05,balance,,,900,USD,,,Closing balance,
                """), bank.name());

        assertFalse(wrong.checks().getFirst().ok());
        assertAmount("970", wrong.checks().getFirst().projected().amount());
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> ingestion.post(wrong.importRun().id()));
        assertTrue(e.getMessage().contains("balance check"), e.getMessage());
        assertAmount("1000", ledger.balance(bank));

        ingestion.discard(wrong.importRun().id());
        ImportReview right = ingestion.stageFile(csv("""
                2025-11-05,cash,,,-30,USD,,,LUNCH,USD:Food
                2025-11-05,balance,,,970,USD,,,Closing balance,
                """), bank.name());
        assertTrue(right.checks().getFirst().ok());
        assertEquals(1, ingestion.post(right.importRun().id()).checks());
    }

    @Test
    void aLiabilitysBalanceIsWhatYouOwe() throws IOException {
        AccountView card = ledger.account("Card", AccountType.LIABILITY, "USD");

        ImportReview staged = ingestion.stageFile(csv("""
                2025-11-03,cash,,,-50,USD,,,AMAZON,USD:Food
                2025-11-20,cash,,,20,USD,,,PAYMENT THANK YOU,USD:Bank
                2025-11-30,balance,,,30,USD,,,Statement balance,
                """), card.name());

        assertTrue(staged.checks().getFirst().ok(), staged.checks().toString());
        ingestion.post(staged.importRun().id());
        assertAmount("30", ledger.balance(card));
        assertAmount("980", ledger.balance(bank));
    }

    @Test
    void aBalanceCountsEachRecordOnTheSourcesOwnDate() throws IOException {
        // The broker's import books the transfer on 1 December, when it arrived.
        ingestion.post(ingestion.stageFile(csv("""
                2025-12-01,transfer_in,,,500,USD,,,Deposit,USD:Bank
                """), broker.name()).importRun().id());

        // The bank sent it on 30 November and says so in its closing balance ...
        ImportReview november = ingestion.stageFile(csv("""
                2025-11-30,transfer_out,,,-500,USD,,,Wire to broker,
                2025-11-30,balance,,,500,USD,,,Closing balance,
                """), bank.name());
        assertTrue(november.checks().getFirst().ok(), november.checks().toString());
        ingestion.post(november.importRun().id());

        // ... and in the next statement's opening balance.
        ImportReview december = ingestion.stageFile(csv("""
                2025-11-30,balance,,,500,USD,,,Opening balance,
                2025-12-05,cash,,,-20,USD,,,COFFEE,USD:Food
                2025-12-05,balance,,,480,USD,,,Closing balance,
                """), bank.name());
        assertTrue(december.checks().stream().allMatch(ImportReview.Check::ok), december.checks().toString());
        ingestion.post(december.importRun().id());
        assertAmount("480", ledger.balance(bank));
    }

    // ─── undo and discard ───────────────────────────────────────────────────────

    @Test
    void undoReversesOnlyWhatNoOtherImportConfirms() throws IOException {
        Path bankFile = csv("""
                2025-11-08,cash,,,-25,USD,,,PHARMACY,USD:Food
                2025-11-30,transfer_out,,,-500,USD,,,Wire to broker,USD:Broker Cash
                """);
        long bankImport = ingestion.post(ingestion.stageFile(bankFile, bank.name()).importRun().id()).importRun().id();
        long brokerImport = ingestion.post(ingestion.stageFile(csv("""
                2025-12-01,transfer_in,,,500,USD,,,Deposit,
                """), broker.name()).importRun().id()).importRun().id();

        UndoResult first = ingestion.undo(bankImport);

        assertEquals(1, first.reversed());
        assertEquals(1, first.released());
        assertAmount("500", ledger.balance(bank));
        assertAmount("2500", ledger.balance(brokerCash));

        UndoResult second = ingestion.undo(brokerImport);

        assertEquals(1, second.reversed());
        assertAmount("1000", ledger.balance(bank));
        assertAmount("2000", ledger.balance(brokerCash));
        assertEquals(ImportStatus.UNDONE, ingestion.review(bankImport).importRun().status());
        assertEquals(ImportStatus.PENDING, ingestion.stageFile(bankFile, bank.name()).importRun().status());
    }

    @Test
    void discardDropsAPendingImport() throws IOException {
        long id = ingestion.stageFile(csv("""
                2025-11-08,cash,,,-25,USD,,,PHARMACY,
                """), bank.name()).importRun().id();

        ingestion.discard(id);

        assertTrue(ingestion.imports().isEmpty());
        assertThrows(NotFoundException.class, () -> ingestion.review(id));
    }

    // ─── history and rules ──────────────────────────────────────────────────────

    @Test
    void laterImportsUseYourHistoryThenTheRules() throws IOException {
        AccountView transport = ledger.account("Transport", AccountType.EXPENSE, "USD");
        long first = ingestion.stageFile(csv("""
                2025-11-03,cash,,,-45.10,USD,,,CARREFOUR 4471,
                """), bank.name()).importRun().id();
        ingestion.assign(first, 2, null, food.name());
        ingestion.post(first);
        ingestion.addRule("uber", transport.name());

        ImportReview next = ingestion.stageFile(csv("""
                2025-12-03,cash,,,-20,USD,,,CARREFOUR 5555,
                2025-12-04,cash,,,-15,USD,,,UBER TRIP 8812,
                """), bank.name());

        assertEquals(List.of(Resolution.HISTORY, Resolution.RULE),
                next.lines().stream().map(ImportReview.Line::resolution).toList());
        assertEquals(List.of(food.name(), transport.name()),
                next.lines().stream().map(ImportReview.Line::counter).toList());
    }

    @Test
    void anAccountThatRulesTargetCannotBeDeleted() {
        AccountView transport = ledger.account("Transport", AccountType.EXPENSE, "USD");
        ingestion.addRule("UBER", transport.name());

        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> accounts.deleteAccount(transport.id()));

        assertTrue(e.getMessage().contains("rules"), e.getMessage());
    }

    // ─── helpers ────────────────────────────────────────────────────────────────

    private List<TransactionView> all() {
        return transactions.getTransactions(TransactionFilter.all());
    }

    private static Path csv(String rows) throws IOException {
        Path file = Files.createTempFile("import-", ".csv");
        file.toFile().deleteOnExit();
        return Files.writeString(file, HEADER + rows);
    }

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), () -> "expected " + expected + " but was " + actual);
    }
}
