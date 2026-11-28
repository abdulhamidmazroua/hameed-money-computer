package org.hameed.hameedmoneycomputer.market;

import java.util.List;

/**
 * The newest price of every pair the ledger needs: each asset in use in the currency it is priced in, and each currency
 * in use in the base currency.
 *
 * @param prices  the newest price of each pair that has one
 * @param missing pairs without any price yet, e.g. {@code FLAT1/EUR}
 */
public record PriceList(List<PriceView> prices, List<String> missing) {
}
