package org.hameed.hameedmoneycomputer.ingestion;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** An import as seen by clients. */
public record ImportView(
        long id,
        String source,
        int sourceVersion,
        String label,
        String account,
        ImportStatus status,
        LocalDate firstDate,
        LocalDate lastDate,
        int records,
        int duplicates,
        int unresolved,
        int balances,
        Instant createdAt,
        Instant postedAt
) {
    static ImportView from(Import run, List<ImportRecord> records) {
        return new ImportView(run.getId(), run.getSource(), run.getSourceVersion(), run.getLabel(),
                run.getAccount().getName(), run.getStatus(), run.getFirstDate(), run.getLastDate(),
                records.size(),
                (int) records.stream().filter(ImportRecord::isDuplicate).count(),
                (int) records.stream().filter(r -> !r.isDuplicate() && r.getResolution() == Resolution.UNRESOLVED).count(),
                (int) records.stream().filter(r -> r.getResolution() == Resolution.ASSERTION).count(),
                run.getCreatedAt(), run.getPostedAt());
    }
}
