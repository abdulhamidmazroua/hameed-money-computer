package org.hameed.hameedmoneycomputer.market;

/** Where a price came from, in order of precedence: on the same day a manual price (set or imported) beats a fetched one. */
public enum PriceSource {
    MANUAL, FETCHED
}
