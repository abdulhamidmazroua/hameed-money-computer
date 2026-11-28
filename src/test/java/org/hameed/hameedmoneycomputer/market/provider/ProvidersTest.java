package org.hameed.hameedmoneycomputer.market.provider;

import org.hameed.hameedmoneycomputer.market.PriceProvider.DailyClose;
import org.hameed.hameedmoneycomputer.shared.ExternalServiceException;
import org.hameed.hameedmoneycomputer.support.FakeHttpFetcher;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The currency-rate provider parses the real response format (captured from the live API), without touching the network. */
class ProvidersTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final FakeHttpFetcher http = new FakeHttpFetcher();

    private static void assertClose(String date, String close, DailyClose actual) {
        assertEquals(LocalDate.parse(date), actual.date());
        assertEquals(0, new BigDecimal(close).compareTo(actual.close()), () -> close + " vs " + actual.close());
    }

    @Test
    void frankfurterReadsDailyRates() {
        http.route("https://fx.test/rates?base=EUR&quotes=USD&from=2026-11-20&to=2026-11-22", uri -> """
                [{"date":"2026-11-20","base":"EUR","quote":"USD","rate":1.0412},
                 {"date":"2026-11-21","base":"EUR","quote":"USD","rate":1.0398}]""");

        List<DailyClose> closes = new FrankfurterRates(http, JSON, "https://fx.test")
                .history("EUR", "USD", LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 22));

        assertEquals(2, closes.size());
        assertClose("2026-11-20", "1.0412", closes.get(0));
        assertClose("2026-11-21", "1.0398", closes.get(1));
    }

    @Test
    void frankfurterErrorsSurface() {
        http.route("https://fx.test/rates", uri -> {
            throw new ExternalServiceException("api.frankfurter.dev answered HTTP 422: {\"message\":\"invalid currency: VED\"}");
        });
        assertThrows(ExternalServiceException.class, () -> new FrankfurterRates(http, JSON, "https://fx.test")
                .history("VED", "USD", LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 22)));
    }
}
