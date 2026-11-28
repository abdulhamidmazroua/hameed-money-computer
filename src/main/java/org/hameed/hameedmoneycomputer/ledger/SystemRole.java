package org.hameed.hameedmoneycomputer.ledger;

/** Accounts HMC uses automatically, at most one per asset. They are found by role, never by name. */
public enum SystemRole {
    /** SYSTEM counterpart of opening balances. */
    OPENING_BALANCE,
    /** SYSTEM counterpart of reconciliations that raise a balance. */
    BALANCE_INCREASE,
    /** SYSTEM counterpart of reconciliations that lower a balance. */
    BALANCE_DECREASE,
    /** EXPENSE account that receives fees unless another one is given. */
    FEES
}
