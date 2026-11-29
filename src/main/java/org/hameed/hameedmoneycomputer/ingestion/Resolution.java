package org.hameed.hameedmoneycomputer.ingestion;

/** How a record's other side was decided. */
public enum Resolution {
    /** From the source's {@code counter_account}. */
    COLUMN,
    /** It confirms a transaction already in the ledger; the other side is that transaction's. */
    MATCHED,
    /** The account its type always uses (dividends, interest, taxes, fees). */
    ROLE,
    /** The account your earlier imports used for the same merchant. */
    HISTORY,
    /** An ingestion rule matched its description. */
    RULE,
    /** Chosen in review ({@code ingest assign}). */
    ASSIGNED,
    /** Both sides are the source's own accounts (BUY, SELL, FX). */
    OWN,
    /** A BALANCE: checked, not posted. */
    ASSERTION,
    /** Nothing decided it yet; the import can't be posted until it is assigned. */
    UNRESOLVED
}
