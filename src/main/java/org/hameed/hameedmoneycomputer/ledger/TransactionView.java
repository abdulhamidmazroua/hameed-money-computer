package org.hameed.hameedmoneycomputer.ledger;

import org.hameed.hameedmoneycomputer.shared.Money;

import java.time.Instant;
import java.time.LocalDate;

/**
 * A posted transaction as seen by clients.
 *
 * @param feeForId     for a fee: the transaction it was charged on
 * @param reversalOfId for a reversal: the transaction it cancels
 * @param reversedById the reversal that cancels this transaction, if any
 */
public record TransactionView(
        long id,
        LocalDate date,
        String description,
        TransactionKind kind,
        Leg from,
        Leg to,
        Long feeForId,
        Long reversalOfId,
        Long reversedById,
        String source,
        Instant createdAt
) {
    /** One side of the transaction, in that account's asset. */
    public record Leg(long accountId, String accountName, Money amount) {}

    public static TransactionView from(Transaction t, Long reversedById) {
        return new TransactionView(
                t.getId(),
                t.getBookingDate(),
                t.getDescription(),
                t.getKind(),
                leg(t.getFromAccount(), t.getFromAmount()),
                leg(t.getToAccount(), t.getToAmount()),
                t.getFeeForId(),
                t.getReversalOfId(),
                reversedById,
                t.getSourceSystem() == null ? null : t.getSourceSystem().getName(),
                t.getCreatedAt());
    }

    private static Leg leg(Account account, java.math.BigDecimal amount) {
        return new Leg(account.getId(), account.getName(), Money.of(amount, account.getAsset().getSymbol()));
    }
}
