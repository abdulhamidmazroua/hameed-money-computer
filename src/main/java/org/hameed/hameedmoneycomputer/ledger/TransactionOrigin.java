package org.hameed.hameedmoneycomputer.ledger;

/** How a transaction entered the ledger. */
public enum TransactionOrigin {
    /** Entered by hand ({@code transaction add}, {@code transaction reverse}). */
    MANUAL,
    /** Posted from an import; the import's records link to it. */
    IMPORT,
    /** Posted by HMC itself: opening balances and reconciliation adjustments. */
    SYSTEM
}
