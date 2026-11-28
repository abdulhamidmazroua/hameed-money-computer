package org.hameed.hameedmoneycomputer.reporting;

import org.hameed.hameedmoneycomputer.ledger.AccountView;
import org.hameed.hameedmoneycomputer.shared.Money;

import java.time.LocalDate;

/** One account's balance and activity. The balance is null for a folder; the dates are null without transactions. */
public record AccountAudit(
        AccountView account,
        Money balance,
        long transactionCount,
        LocalDate firstTransaction,
        LocalDate lastTransaction
) {
}
