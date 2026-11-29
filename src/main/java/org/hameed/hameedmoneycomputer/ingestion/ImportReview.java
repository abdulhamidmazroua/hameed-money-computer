package org.hameed.hameedmoneycomputer.ingestion;

import org.hameed.hameedmoneycomputer.shared.Money;

import java.time.LocalDate;
import java.util.List;

/**
 * What an import holds and, while pending, what posting it will do.
 *
 * @param lines    every record, in source order
 * @param checks   the balances the source states, against the ledger after posting (pending imports only)
 * @param totals   money and quantities in and out per own account, to compare with the source by eye
 * @param warnings things worth knowing before posting
 */
public record ImportReview(ImportView importRun, List<Line> lines, List<Check> checks, List<Total> totals,
                           List<String> warnings) {

    public enum Action {
        /** Posts a new transaction. */
        POST,
        /** Confirms a transaction already in the ledger, or one an earlier line posts. */
        CONFIRM,
        /** Already recorded by an earlier import. */
        SKIP,
        /** Needs an account ({@code ingest assign}). */
        WAIT,
        /** A balance check. */
        CHECK
    }

    /**
     * @param delta    the main movement, signed from the source's side (positive = in)
     * @param second   for BUY, SELL and FX: the other movement
     * @param counter  the other side's account (for a role account not created yet, its future name)
     * @param confirms the transaction it confirms ({@code #12}) or the line whose posting it confirms
     * @param action   null once the import is posted or undone
     */
    public record Line(int line, LocalDate date, EventType type, String description, String merchant, Money delta,
                       Money second, Money fee, String account, String counter, Resolution resolution, Action action,
                       String confirms) {}

    public record Check(int line, String account, LocalDate date, Money stated, Money projected) {
        public boolean ok() {
            return stated.amount().compareTo(projected.amount()) == 0;
        }
    }

    public record Total(String account, Money in, Money out) {}
}
