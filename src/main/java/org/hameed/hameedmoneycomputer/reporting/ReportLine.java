package org.hameed.hameedmoneycomputer.reporting;

import org.hameed.hameedmoneycomputer.shared.Money;

import java.time.LocalDate;

/**
 * One account in a report.
 *
 * @param amount    in the account's own asset
 * @param converted in the report currency; null when no price was available (the line is left out of the totals)
 * @param rateDate  date of the oldest price used for the conversion; null when none was needed
 * @param stale     that price is more than a week older than the report date
 */
public record ReportLine(String accountName, Money amount, Money converted, LocalDate rateDate, boolean stale) {

    public boolean hasPrice() {
        return converted != null;
    }

    public boolean foreign() {
        return converted != null && !converted.asset().equals(amount.asset());
    }
}
