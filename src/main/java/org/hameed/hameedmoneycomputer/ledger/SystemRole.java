package org.hameed.hameedmoneycomputer.ledger;

/**
 * Accounts HMC uses automatically, at most one per asset and role. They are found by role, never by name. The SYSTEM
 * ones are created with the first leaf in an asset; the others when they are first needed, as
 * {@code <SYMBOL>:<default name>}.
 */
public enum SystemRole {
    /** SYSTEM counterpart of opening balances. */
    OPENING_BALANCE("Opening Balance", AccountType.SYSTEM),
    /** SYSTEM counterpart of reconciliations that raise a balance. */
    BALANCE_INCREASE("Balance Increase Adjustment", AccountType.SYSTEM),
    /** SYSTEM counterpart of reconciliations that lower a balance. */
    BALANCE_DECREASE("Balance Decrease Adjustment", AccountType.SYSTEM),
    /** Receives fees unless another account is given. */
    FEES("Fees", AccountType.EXPENSE),
    /** Receives withheld and other taxes from imports. */
    TAXES("Taxes", AccountType.EXPENSE),
    /** Pays dividends from imports. */
    DIVIDENDS("Dividends", AccountType.INCOME),
    /** Pays interest from imports. */
    INTEREST("Interest", AccountType.INCOME);

    private final String defaultName;
    private final AccountType accountType;

    SystemRole(String defaultName, AccountType accountType) {
        this.defaultName = defaultName;
        this.accountType = accountType;
    }

    public String defaultName() {
        return defaultName;
    }

    public AccountType accountType() {
        return accountType;
    }

    /** SYSTEM roles exist for every asset held; the others are created on demand. */
    public boolean isSystem() {
        return accountType == AccountType.SYSTEM;
    }
}
