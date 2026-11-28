package org.hameed.hameedmoneycomputer.market;

import org.hameed.hameedmoneycomputer.shared.BusinessRuleException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FinancialOracleTest {

    private static final LocalDate D1 = LocalDate.of(2026, 11, 2);
    private static final LocalDate D2 = LocalDate.of(2026, 11, 9);

    private final Asset usd = currency(1, "USD");
    private final Asset eur = currency(2, "EUR");
    private final Asset gbp = currency(3, "GBP");
    private final Asset stock = Asset.builder().id(4L).symbol("TST").category(AssetCategory.STOCK).currency(eur).build();

    private final List<Price> prices = new ArrayList<>();

    private static Asset currency(long id, String symbol) {
        return Asset.builder().id(id).symbol(symbol).category(AssetCategory.CASH).build();
    }

    private void price(Asset asset, Asset currency, String close, LocalDate date, PriceSource source) {
        prices.add(Price.builder().asset(asset).currency(currency).close(new BigDecimal(close)).date(date).source(source).build());
    }

    private void price(Asset asset, Asset currency, String close, LocalDate date) {
        price(asset, currency, close, date, PriceSource.FETCHED);
    }

    private static final int STALE_AFTER_DAYS = 7;

    /** Like {@link PriceService}: of the pair's prices on or before the date, the one {@link Price#PRECEDENCE} prefers. */
    private FinancialOracle oracle(LocalDate asOf) {
        return new FinancialOracle((asset, currency, date) -> prices.stream()
                .filter(p -> p.getAsset() == asset && p.getCurrency() == currency && !p.getDate().isAfter(date))
                .max(Price.PRECEDENCE), usd, asOf, STALE_AFTER_DAYS);
    }

    private static void assertRate(String expected, FinancialOracle.Rate rate) {
        assertEquals(0, new BigDecimal(expected).compareTo(rate.value().setScale(6, RoundingMode.HALF_UP)),
                () -> "expected " + expected + " but was " + rate.value());
    }

    @Test
    void sameAssetIsOneAndNeedsNoPrice() {
        FinancialOracle.Rate rate = oracle(D1).rate(eur, eur);
        assertEquals(BigDecimal.ONE, rate.value());
        assertNull(rate.date());
    }

    @Test
    void directAndInverseRates() {
        price(eur, usd, "1.25", D1);

        assertRate("1.25", oracle(D1).rate(eur, usd));
        assertRate("0.8", oracle(D1).rate(usd, eur));
    }

    @Test
    void usesTheLatestPriceOnOrBeforeTheDate() {
        price(eur, usd, "1.10", D1);
        price(eur, usd, "1.20", D2);

        assertRate("1.10", oracle(D2.minusDays(1)).rate(eur, usd));
        assertEquals(D1, oracle(D2.minusDays(1)).rate(eur, usd).date());
        assertRate("1.20", oracle(D2).rate(eur, usd));
        assertThrows(BusinessRuleException.class, () -> oracle(D1.minusDays(1)).rate(eur, usd));
    }

    @Test
    void crossRatesPivotThroughTheBaseCurrency() {
        price(eur, usd, "1.10", D1);
        price(gbp, usd, "1.32", D2);

        FinancialOracle.Rate rate = oracle(D2).rate(gbp, eur);
        assertRate("1.2", rate);      // 1.32 / 1.10
        assertEquals(D1, rate.date()); // the oldest price used
    }

    @Test
    void securitiesAreValuedInTheirOwnCurrencyFirst() {
        price(stock, eur, "10", D1);
        price(eur, usd, "1.10", D1);

        assertRate("11", oracle(D1).rate(stock, usd));
        assertRate("10", oracle(D1).rate(stock, eur));
        assertRate("0.090909", oracle(D1).rate(usd, stock));
    }

    @Test
    void theNewerOfDirectAndInverseWinsAndManualWinsOnTheSameDay() {
        price(eur, usd, "1.10", D1);
        price(usd, eur, "0.80", D2, PriceSource.MANUAL);
        assertRate("1.25", oracle(D2).rate(eur, usd));

        price(eur, usd, "1.30", D2);                       // same day, fetched: the manual inverse still wins
        assertRate("1.25", oracle(D2).rate(eur, usd));
    }

    @Test
    void onTheSameDayManualBeatsFetchedAndANewerFetchedBeatsAnOlderManual() {
        price(eur, usd, "1", D1);
        price(stock, eur, "11", D1, PriceSource.FETCHED);
        price(stock, eur, "12", D1, PriceSource.MANUAL);
        assertRate("12", oracle(D1).rate(stock, usd));

        price(stock, eur, "13", D2, PriceSource.FETCHED);
        assertRate("13", oracle(D2).rate(stock, usd));
    }

    @Test
    void aMissingPriceNamesThePairAndTheFix() {
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> oracle(D1).rate(gbp, usd));
        assertTrue(e.getMessage().startsWith("No price for GBP in USD"), e.getMessage());
        assertTrue(e.getMessage().contains("price set GBP USD"), e.getMessage());
        assertTrue(e.getMessage().contains("price import"), e.getMessage());
    }

    @Test
    void pricesOlderThanTheStaleAgeAreStale() {
        price(eur, usd, "1.10", D1);

        FinancialOracle atLimit = oracle(D1.plusDays(STALE_AFTER_DAYS));
        assertFalse(atLimit.isStale(atLimit.rate(eur, usd)));
        FinancialOracle later = oracle(D1.plusDays(STALE_AFTER_DAYS + 1));
        assertTrue(later.isStale(later.rate(eur, usd)));
    }
}
