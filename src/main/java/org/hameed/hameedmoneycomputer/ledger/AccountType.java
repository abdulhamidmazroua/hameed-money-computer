package org.hameed.hameedmoneycomputer.ledger;

import org.hameed.hameedmoneycomputer.shared.ValidationException;

public enum AccountType {
    ASSET, LIABILITY, INCOME, EXPENSE,
    /** Counterpart accounts for opening balance / reconcile adjustments — excluded from income vs expense reports. */
    SYSTEM;

    public boolean isInternal() {
        return switch (this) {
            case ASSET, LIABILITY -> true;
            case INCOME, EXPENSE, SYSTEM -> false;
        };
    }

    /** Use for cash-flow / P&L style reports (salary, spend). {@link #SYSTEM} is omitted. */
    public boolean isIncomeOrExpense() {
        return this == INCOME || this == EXPENSE;
    }

    /** ASSET and EXPENSE balances grow with money flowing in; the other types grow with money flowing out. */
    public boolean growsWithInflow() {
        return this == ASSET || this == EXPENSE;
    }

    /** The balance rule: ASSET/EXPENSE = Σin − Σout; LIABILITY/INCOME/SYSTEM = Σout − Σin. */
    public java.math.BigDecimal balance(java.math.BigDecimal in, java.math.BigDecimal out) {
        return growsWithInflow() ? in.subtract(out) : out.subtract(in);
    }

    public static AccountType fromString(String type) {
        for (AccountType accountType : AccountType.values()) {
            if (accountType.name().equalsIgnoreCase(type)) {
                return accountType;
            }
        }
        throw new ValidationException("Unknown account type '" + type + "'. Valid: " + java.util.Arrays.toString(values()));
    }
}
