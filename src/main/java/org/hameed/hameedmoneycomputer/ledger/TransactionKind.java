package org.hameed.hameedmoneycomputer.ledger;

import org.hameed.hameedmoneycomputer.shared.BusinessRuleException;
import org.hameed.hameedmoneycomputer.shared.ValidationException;

import java.util.Arrays;
import java.util.Objects;

/**
 * What a transaction is, derived from the types of its two accounts; never chosen by hand. The kind does not depend
 * on direction, so a refund or a reversal has the same kind as the original.
 */
public enum TransactionKind {
    /** Between an INCOME account and an ASSET or LIABILITY. */
    INCOME,
    /** Between an EXPENSE account and an ASSET or LIABILITY (spending, or a refund flowing back). */
    EXPENSE,
    /** Between two ASSET/LIABILITY accounts holding the same asset. */
    TRANSFER,
    /** Between two ASSET/LIABILITY accounts holding different assets: currency exchange, buying or selling securities. */
    EXCHANGE,
    /** Involves a SYSTEM account: opening balances and reconciliation. */
    ADJUSTMENT;

    /** @throws BusinessRuleException when neither account is an ASSET or LIABILITY (and none is SYSTEM) */
    public static TransactionKind of(Account from, Account to) {
        AccountType a = from.getMasterType();
        AccountType b = to.getMasterType();
        if (a == AccountType.SYSTEM || b == AccountType.SYSTEM) {
            return ADJUSTMENT;
        }
        if (a.isInternal() && b.isInternal()) {
            return Objects.equals(from.getAsset().getId(), to.getAsset().getId()) ? TRANSFER : EXCHANGE;
        }
        if (!a.isInternal() && !b.isInternal()) {
            throw new BusinessRuleException("'" + from.getName() + "' (" + a + ") and '" + to.getName() + "' (" + b
                    + ") are both external: one side must be an ASSET or LIABILITY account.");
        }
        return (a.isInternal() ? b : a) == AccountType.INCOME ? INCOME : EXPENSE;
    }

    public static TransactionKind fromString(String kind) {
        for (TransactionKind k : values()) {
            if (k.name().equalsIgnoreCase(kind == null ? "" : kind.trim())) {
                return k;
            }
        }
        throw new ValidationException("Unknown transaction kind '" + kind + "'. Valid: " + Arrays.toString(values()));
    }
}
