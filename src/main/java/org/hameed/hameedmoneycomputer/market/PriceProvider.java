package org.hameed.hameedmoneycomputer.market;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * A source of daily currency rates. Implementations live in {@code market.provider}; config.json picks one
 * ({@code market.fx}). Prices of other assets are not fetched: they come from {@code price set} and
 * {@code price import}.
 */
public interface PriceProvider {

    /** The id used in config.json, e.g. {@code frankfurter}. */
    String id();

    /**
     * Daily rates of one unit of {@code symbol} in {@code currency} (both ISO 4217 codes) in [{@code from}, {@code to}],
     * oldest first.
     *
     * @throws org.hameed.hameedmoneycomputer.shared.ExternalServiceException when the source fails or rejects the request
     */
    List<DailyClose> history(String symbol, String currency, LocalDate from, LocalDate to);

    record DailyClose(LocalDate date, BigDecimal close) {}
}
