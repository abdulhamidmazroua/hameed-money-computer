package org.hameed.hameedmoneycomputer.ingestion;

/** What posting an import did. */
public record PostResult(ImportView importRun, int posted, int confirmed, int skipped, int fees, int checks) {}
