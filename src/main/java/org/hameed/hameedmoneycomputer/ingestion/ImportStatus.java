package org.hameed.hameedmoneycomputer.ingestion;

public enum ImportStatus {
    /** Staged: its records wait for review and {@code ingest post}. Nothing is in the ledger yet. */
    PENDING,
    /** Posted: its records confirm ledger transactions. */
    POSTED,
    /** Undone: its records no longer confirm anything; transactions only it confirmed were reversed. */
    UNDONE
}
