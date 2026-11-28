package org.hameed.hameedmoneycomputer.market;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Persistence port for daily prices. */
public interface PriceStore {

    Price save(Price price);

    List<Price> saveAll(List<Price> prices);

    /** The pair's prices booked in [from, to], oldest first. */
    List<Price> findBetween(Asset asset, Asset currency, LocalDate from, LocalDate to);

    /** The pair's most recent price on or before {@code date}. */
    Optional<Price> latestOnOrBefore(Asset asset, Asset currency, LocalDate date);

    /** Date of the pair's oldest fetched (not manual) price. */
    Optional<LocalDate> firstFetchedDate(Asset asset, Asset currency);

    /** Date of the pair's most recent fetched (not manual) price. */
    Optional<LocalDate> lastFetchedDate(Asset asset, Asset currency);

    /** The latest price of every stored pair. */
    List<Price> latestPerPair();
}
