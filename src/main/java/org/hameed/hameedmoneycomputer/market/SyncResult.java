package org.hameed.hameedmoneycomputer.market;

import java.time.LocalDate;
import java.util.List;

/** Outcome of a price sync, one entry per tracked pair. */
public record SyncResult(List<PairResult> pairs) {

    /**
     * @param pair   e.g. {@code EUR/USD}
     * @param stored prices added or changed
     * @param error  why the pair could not be updated; null on success
     */
    public record PairResult(String pair, String provider, LocalDate from, LocalDate to, int stored, String error) {

        public boolean failed() {
            return error != null;
        }
    }

    public int stored() {
        return pairs.stream().mapToInt(PairResult::stored).sum();
    }

    public List<PairResult> failures() {
        return pairs.stream().filter(PairResult::failed).toList();
    }
}
