package org.hameed.hameedmoneycomputer.ingestion;

import java.util.List;

/**
 * What one run of a source produced: its events, and where they came from. Every source (the canonical file, a
 * profile, a coded adapter, an API) hands the core one of these; nothing after it knows which source it was.
 *
 * @param source      the source's id, e.g. {@code canonical}
 * @param version     the source's version, so a changed profile or adapter is visible in an import's provenance
 * @param label       what was read: a file name, or the account and dates an API was asked for
 * @param contentHash SHA-256 of the input when it is a file (the same file is refused twice); null otherwise
 */
public record SourceBatch(String source, int version, String label, String contentHash, List<Row> rows) {

    /** An event and its position in the source (a file line), for errors and review. */
    public record Row(int line, CanonicalEvent event) {}
}
