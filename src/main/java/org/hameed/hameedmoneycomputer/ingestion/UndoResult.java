package org.hameed.hameedmoneycomputer.ingestion;

/**
 * What undoing an import did.
 *
 * @param reversed transactions only this import confirmed, now cancelled by reversal entries
 * @param released transactions that stay, because they were entered by hand or another import confirms them
 */
public record UndoResult(ImportView importRun, int reversed, int released) {}
