package org.hameed.hameedmoneycomputer.market;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The value of one {@code asset} in {@code currency} as of {@code asOf}, possibly derived from several prices.
 *
 * @param priceDate date of the oldest price used; null when none was needed
 * @param stale     that price is more than {@code market.staleAfterDays} days older than {@code asOf}
 */
public record PriceQuote(String asset, String currency, BigDecimal rate, LocalDate asOf, LocalDate priceDate, boolean stale) {
}
