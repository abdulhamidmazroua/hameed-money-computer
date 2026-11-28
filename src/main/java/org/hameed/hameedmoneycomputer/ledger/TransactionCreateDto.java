package org.hameed.hameedmoneycomputer.ledger;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A manual transaction. {@code fromAmount} is in the from-account's asset and {@code toAmount} in the to-account's, so
 * cross-currency moves carry both sides. An optional {@code fee} is posted as its own EXPENSE transaction, paid by the
 * ASSET/LIABILITY side, to {@code feeAccountId} or by default to that asset's fees account ({@code <SYMBOL>:Fees}).
 */
public record TransactionCreateDto(
        String description,
        Long fromAccountId,
        Long toAccountId,
        BigDecimal fromAmount,
        BigDecimal toAmount,
        LocalDate date,
        BigDecimal fee,
        Long feeAccountId
) {
}
