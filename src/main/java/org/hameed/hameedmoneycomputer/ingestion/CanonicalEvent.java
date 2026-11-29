package org.hameed.hameedmoneycomputer.ingestion;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One fact from a source, in the one shape every source produces (the contract between sources and the core).
 * Amounts and quantities are signed from the source's side: positive comes in, negative goes out. {@code fee} is
 * charged on top, in {@code currency}, and is never part of {@code amount}.
 *
 * @param asset          the asset of {@code quantity}; on a DIVIDEND, TAX or INTEREST without a quantity, the asset
 *                       it concerns (informational)
 * @param reference      the source's own id for the event, when it has one (used to recognize it again)
 * @param counterAccount the ledger account on the other side, when the source knows it
 */
public record CanonicalEvent(
        LocalDate date,
        EventType type,
        String asset,
        BigDecimal quantity,
        BigDecimal amount,
        String currency,
        BigDecimal fee,
        String reference,
        String description,
        String counterAccount
) {
}
