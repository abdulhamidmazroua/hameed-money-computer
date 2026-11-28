package org.hameed.hameedmoneycomputer.market;

import org.hameed.hameedmoneycomputer.ledger.AccountType;
import org.hameed.hameedmoneycomputer.ledger.AccountView;
import org.hameed.hameedmoneycomputer.ledger.TransactionService;
import org.hameed.hameedmoneycomputer.reporting.NetworthReport;
import org.hameed.hameedmoneycomputer.reporting.ReportLine;
import org.hameed.hameedmoneycomputer.reporting.ReportService;
import org.hameed.hameedmoneycomputer.shared.BusinessRuleException;
import org.hameed.hameedmoneycomputer.shared.ExternalServiceException;
import org.hameed.hameedmoneycomputer.shared.HmcConfig;
import org.hameed.hameedmoneycomputer.shared.ValidationException;
import org.hameed.hameedmoneycomputer.support.IntegrationTest;
import org.hameed.hameedmoneycomputer.support.LedgerFixture;
import org.hameed.hameedmoneycomputer.support.TestSupportConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

import static org.hameed.hameedmoneycomputer.support.FakeHttpFetcher.param;
import static org.junit.jupiter.api.Assertions.*;

/** Prices end to end: manual and imported prices, as-of lookups, currency-rate sync and report refresh. */
class PriceServiceTest extends IntegrationTest {

    private static final LocalDate TODAY = TestSupportConfig.TODAY;
    private static final LocalDate FIRST_USE = LocalDate.of(2026, 11, 20);

    @Autowired PriceService prices;
    @Autowired AssetService assets;
    @Autowired TransactionService transactions;
    @Autowired ReportService reports;
    @Autowired LedgerFixture ledger;
    @Autowired HmcConfig config;

    @BeforeEach
    void baseCurrency() {
        config.setBaseCurrency("USD");
        prices.forgetRefreshes();
    }

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), () -> "expected " + expected + " but was " + actual);
    }

    /** A fake Frankfurter: every day in the requested range at a constant rate per base currency. */
    private void frankfurter(Map<String, String> ratesInUsd) {
        http.route("https://api.frankfurter.dev/v2/rates", uri -> {
            String base = param(uri, "base");
            String rate = ratesInUsd.get(base);
            if (rate == null || !"USD".equals(param(uri, "quotes"))) {
                throw new ExternalServiceException("api.frankfurter.dev answered HTTP 422: invalid currency: " + base);
            }
            StringJoiner rows = new StringJoiner(",", "[", "]");
            for (LocalDate d = LocalDate.parse(param(uri, "from")); !d.isAfter(LocalDate.parse(param(uri, "to"))); d = d.plusDays(1)) {
                rows.add("{\"date\":\"%s\",\"base\":\"%s\",\"quote\":\"USD\",\"rate\":%s}".formatted(d, base, rate));
            }
            return rows.toString();
        });
    }

    @Test
    void manualPriceKeepsItsDateAndMustBePositive() {
        LocalDate date = LocalDate.of(2025, 11, 3);

        PriceView saved = prices.setPrice("EUR", "USD", new BigDecimal("1.10"), date);

        assertEquals(date, saved.date());
        assertEquals(PriceSource.MANUAL, saved.source());
        assertAmount("1.10", prices.getPrice("EUR", "USD", date).rate());
        assertThrows(ValidationException.class, () -> prices.setPrice("EUR", "USD", BigDecimal.ZERO, null));
    }

    @Test
    void lookupsUseTheLatestPriceOnOrBeforeTheDate() {
        prices.setPrice("EUR", "USD", new BigDecimal("1.10"), LocalDate.of(2025, 11, 3));
        prices.setPrice("EUR", "USD", new BigDecimal("1.20"), LocalDate.of(2025, 11, 10));

        PriceQuote before = prices.getPrice("EUR", "USD", LocalDate.of(2025, 11, 9));
        assertAmount("1.10", before.rate());
        assertEquals(LocalDate.of(2025, 11, 3), before.priceDate());
        assertAmount("1.20", prices.getPrice("EUR", "USD", LocalDate.of(2025, 11, 10)).rate());
        assertFalse(prices.getPrice("EUR", "USD", LocalDate.of(2025, 12, 1)).stale(), "21 days old: within the default 31");
        assertTrue(prices.getPrice("EUR", "USD", LocalDate.of(2025, 12, 12)).stale(), "32 days old");
        assertThrows(BusinessRuleException.class, () -> prices.getPrice("EUR", "USD", LocalDate.of(2025, 11, 2)));
    }

    @Test
    void manuallyPricedAssetsNeedACurrency() {
        assertThrows(ValidationException.class,
                () -> assets.createAsset(new AssetCreateDto("Flat", "FLAT1", AssetCategory.PROPERTY, null)));

        assets.createAsset(new AssetCreateDto("Flat", "FLAT1", AssetCategory.PROPERTY, "EUR"));
        prices.setPrice("FLAT1", "EUR", new BigDecimal("200000"), TODAY);
        prices.setPrice("EUR", "USD", new BigDecimal("1.10"), TODAY);

        assertAmount("220000", prices.getPrice("FLAT1", "USD", null).rate());
    }

    @Test
    void syncFetchesMissingDaysAndIsIdempotent() {
        frankfurter(Map.of("EUR", "1.10"));
        ledger.assetWithOpening("Sync Euro", "EUR", "100", FIRST_USE);

        SyncResult first = prices.sync();

        assertEquals(1, first.pairs().size());
        assertTrue(first.failures().isEmpty(), () -> "failures: " + first.failures());
        SyncResult.PairResult pair = first.pairs().getFirst();
        assertEquals("EUR/USD", pair.pair());
        assertEquals(FIRST_USE.minusDays(PriceService.LOOKBACK_DAYS), pair.from());
        assertEquals(TODAY, pair.to());
        assertEquals(16, first.stored());   // 13..28 November
        assertAmount("1.10", prices.getPrice("EUR", "USD", FIRST_USE).rate());

        SyncResult second = prices.sync();
        assertEquals(TODAY, second.pairs().getFirst().from(), "resumes at the last fetched day");
        assertEquals(0, second.stored());
        assertEquals(2, http.requests().size());
    }

    @Test
    void syncNeverOverwritesManualPrices() {
        frankfurter(Map.of("EUR", "1.10"));
        ledger.assetWithOpening("Sync Euro", "EUR", "100", FIRST_USE);
        LocalDate manualDay = LocalDate.of(2026, 11, 25);
        prices.setPrice("EUR", "USD", new BigDecimal("2.00"), manualDay);

        assertEquals(15, prices.sync().stored());

        assertAmount("2.00", prices.getPrice("EUR", "USD", manualDay).rate());
        assertAmount("1.10", prices.getPrice("EUR", "USD", manualDay.plusDays(1)).rate());
    }

    @Test
    void aFailingPairDoesNotStopTheOthers() {
        frankfurter(Map.of("EUR", "1.10"));
        ledger.assetWithOpening("Sync Euro", "EUR", "100", FIRST_USE);
        ledger.assetWithOpening("Sync Pound", "GBP", "100", FIRST_USE);

        SyncResult result = prices.sync();

        assertEquals(2, result.pairs().size());
        assertEquals(1, result.failures().size());
        assertEquals("GBP/USD", result.failures().getFirst().pair());
        assertTrue(result.failures().getFirst().error().contains("invalid currency"));
        assertEquals(16, result.stored());
    }

    private AccountView apple() {
        assets.createAsset(new AssetCreateDto("Apple Inc.", "AAPL", AssetCategory.STOCK, "USD"));
        return ledger.account("Broker", AccountType.ASSET, "AAPL");
    }

    @Test
    void transactionsNeverImplyPrices() {
        AccountView bank = ledger.assetWithOpening("Bank", "USD", "5000", FIRST_USE);
        AccountView broker = apple();
        AccountView euro = ledger.account("Euro Cash", AccountType.ASSET, "EUR");

        ledger.move(bank, broker, "700", "2", "24-11-2026");    // buy 2 AAPL for 700 USD
        ledger.move(bank, euro, "110", "100", "24-11-2026");    // exchange 110 USD for 100 EUR

        assertThrows(BusinessRuleException.class, () -> prices.getPrice("AAPL", "USD", TODAY));
        assertThrows(BusinessRuleException.class, () -> prices.getPrice("EUR", "USD", TODAY));
    }

    @Test
    void onlyCurrencyRatesAreTracked() {
        assets.createAsset(new AssetCreateDto("Flat", "FLAT1", AssetCategory.PROPERTY, "EUR"));
        ledger.assetWithOpening("Home", "FLAT1", "1", FIRST_USE);
        apple();

        assertEquals(List.of("EUR/USD"), prices.trackedPairs(null).stream().map(PriceService.TrackedPair::label).toList(),
                "FLAT1 and AAPL are never fetched; EUR is, for FLAT1, and USD is the base");
    }

    @Test
    void priceListShowsEachHeldAssetInItsCurrencyAndWhatHasNoPrice() {
        assets.createAsset(new AssetCreateDto("Flat", "FLAT1", AssetCategory.PROPERTY, "EUR"));
        ledger.assetWithOpening("Home", "FLAT1", "1", FIRST_USE);
        assets.createAsset(new AssetCreateDto("Apple Inc.", "AAPL", AssetCategory.STOCK, "USD"));
        ledger.assetWithOpening("Broker", "AAPL", "2", FIRST_USE);
        prices.setPrice("AAPL", "USD", new BigDecimal("350"), LocalDate.of(2026, 11, 24));
        prices.setPrice("EUR", "USD", new BigDecimal("1.10"), TODAY);

        PriceList list = prices.latestPrices();

        assertEquals(List.of("AAPL/USD manual", "EUR/USD manual"), list.prices().stream()
                .map(p -> p.asset() + "/" + p.currency() + " " + p.source().name().toLowerCase()).toList());
        assertEquals(List.of("FLAT1/EUR"), list.missing());
    }

    private Path priceFile(String content) throws IOException {
        Path file = Files.createTempFile("prices-", ".csv");
        file.toFile().deleteOnExit();
        return Files.writeString(file, content);
    }

    @Test
    void priceImportStoresEachRowAsAManualPrice() throws IOException {
        assets.createAsset(new AssetCreateDto("Flat", "FLAT1", AssetCategory.PROPERTY, "EUR"));
        Path file = priceFile("""
                \uFEFFdate,asset,currency,price

                2026-10-31,FLAT1,EUR,200000
                2026-11-30, flat1 ,eur,"210000.50"
                2026-11-27,EUR,USD,1.10
                """);

        PriceImport result = prices.importPrices(file);

        assertEquals(new PriceImport(3, 2, LocalDate.of(2026, 10, 31), LocalDate.of(2026, 11, 30)), result);
        assertAmount("200000", prices.getPrice("FLAT1", "EUR", LocalDate.of(2026, 11, 29)).rate());
        assertAmount("231000.55", prices.getPrice("FLAT1", "USD", LocalDate.of(2026, 11, 30)).rate());
    }

    @Test
    void priceImportChecksTheWholeFileAndStoresNothingWhenARowIsWrong() throws IOException {
        Path file = priceFile("""
                date,asset,currency,price
                2026-11-27,EUR,USD,1.10
                27-11-2026,EUR,USD,1.10
                2026-11-27,NOPE,USD,1
                2026-11-27,EUR,ZZZ,0
                2026-11-27,EUR,USD,1.20
                2026-11-28,EUR,USD
                """);

        ValidationException e = assertThrows(ValidationException.class, () -> prices.importPrices(file));

        String message = e.getMessage();
        assertTrue(message.startsWith("Nothing imported from"), message);
        assertTrue(message.contains("line 3: date '27-11-2026' is not yyyy-MM-dd"), message);
        assertTrue(message.contains("line 4: unknown asset 'NOPE'"), message);
        assertTrue(message.contains("line 5: unknown currency 'ZZZ'; price must be greater than zero"), message);
        assertTrue(message.contains("line 6: EUR/USD on 2026-11-27 is already on line 2"), message);
        assertTrue(message.contains("line 7: expected 4 values"), message);
        assertFalse(message.contains("line 2:"), message);
        assertThrows(BusinessRuleException.class, () -> prices.getPrice("EUR", "USD", TODAY), "nothing was stored");
    }

    @Test
    void priceImportNeedsTheHeader() throws IOException {
        Path file = priceFile("2026-11-27,EUR,USD,1.10\n");

        ValidationException e = assertThrows(ValidationException.class, () -> prices.importPrices(file));
        assertTrue(e.getMessage().contains("must start with the header date,asset,currency,price"), e.getMessage());
    }

    @Test
    void reportsFetchOutOfDatePricesFirstAtMostOnceADay() {
        frankfurter(Map.of("EUR", "1.10"));
        ledger.assetWithOpening("Report Euro", "EUR", "100", FIRST_USE);

        NetworthReport nw = reports.generateNetworthReport("USD", null);

        ReportLine euro = nw.assetLines().stream().filter(l -> l.accountName().equals("EUR:Report Euro")).findFirst().orElseThrow();
        assertAmount("110", euro.converted().amount());
        assertEquals(TODAY, euro.rateDate());
        assertTrue(nw.notes().isEmpty(), () -> "notes: " + nw.notes());

        int requests = http.requests().size();
        reports.generateNetworthReport("USD", null);
        assertEquals(requests, http.requests().size());
    }

    @Test
    void reportsSayWhenPricesCouldNotBeUpdated() {
        ledger.assetWithOpening("Report Euro", "EUR", "100", FIRST_USE);   // no fake route: fetching fails

        NetworthReport nw = reports.generateNetworthReport("USD", null);

        assertTrue(nw.notes().stream().anyMatch(n -> n.contains("EUR/USD")), () -> "notes: " + nw.notes());
        assertTrue(nw.notes().stream().anyMatch(n -> n.startsWith("No price for EUR")), () -> "notes: " + nw.notes());
    }

    @Test
    void zeroBalanceAccountsInUnpricedAssetsStillTrackTheirPair() {
        ledger.account("Idle Pound", AccountType.ASSET, "GBP");
        assertEquals(1, prices.trackedPairs(null).size());
        assertEquals(2, prices.trackedPairs("EUR").size(), "the report currency is tracked too");
    }
}
