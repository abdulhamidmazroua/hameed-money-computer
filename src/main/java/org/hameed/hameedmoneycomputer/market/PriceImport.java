package org.hameed.hameedmoneycomputer.market;

import java.time.LocalDate;

/**
 * Outcome of a price file import.
 *
 * @param prices prices stored
 * @param pairs  distinct (asset, currency) pairs among them
 * @param first  date of the oldest price in the file
 * @param last   date of the newest price in the file
 */
public record PriceImport(int prices, int pairs, LocalDate first, LocalDate last) {
}
