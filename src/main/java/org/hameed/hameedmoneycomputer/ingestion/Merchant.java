package org.hameed.hameedmoneycomputer.ingestion;

import java.util.Locale;

/**
 * The counterparty part of a description: letters only, upper case, single spaces. Card numbers, dates and references
 * drop out, so {@code "POS 12/11 CARREFOUR 4471"} and {@code "POS 03/12 CARREFOUR 9120"} share one merchant.
 */
final class Merchant {

    private Merchant() {
    }

    static String of(String description) {
        if (description == null) {
            return "";
        }
        return description.toUpperCase(Locale.ROOT).replaceAll("[^\\p{L}]+", " ").strip();
    }
}
