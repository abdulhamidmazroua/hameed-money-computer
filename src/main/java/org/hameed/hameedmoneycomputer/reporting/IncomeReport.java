package org.hameed.hameedmoneycomputer.reporting;

import org.hameed.hameedmoneycomputer.shared.Money;

import java.time.LocalDate;
import java.util.List;

/**
 * Net income per INCOME account in a period (Σfrom − Σto), converted to {@code currency} with the prices of
 * {@code ratesAsOf}, the period's end (or today, for a period not over yet).
 */
public record IncomeReport(
        String currency,
        ReportPeriod period,
        LocalDate ratesAsOf,
        Money totalIncome,
        List<ReportLine> lines,
        List<String> notes
) {
}
