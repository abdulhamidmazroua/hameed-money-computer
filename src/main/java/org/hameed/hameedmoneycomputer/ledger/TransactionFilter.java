package org.hameed.hameedmoneycomputer.ledger;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Transaction search criteria; null fields are ignored. Dates are inclusive booking dates.
 * The amount range matches when either side's amount falls inside it.
 */
public record TransactionFilter(
        TransactionKind kind,
        Long fromAccountId,
        Long toAccountId,
        LocalDate dateFrom,
        LocalDate dateTo,
        String description,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        Long involvedAccountId
) {
    public TransactionFilter(TransactionKind kind, Long fromAccountId, Long toAccountId,
                             LocalDate dateFrom, LocalDate dateTo) {
        this(kind, fromAccountId, toAccountId, dateFrom, dateTo, null, null, null, null);
    }

    public static TransactionFilter all() {
        return new TransactionFilter(null, null, null, null, null);
    }
}
