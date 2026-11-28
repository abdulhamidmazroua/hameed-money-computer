package org.hameed.hameedmoneycomputer.reporting;

import org.hameed.hameedmoneycomputer.shared.Money;

import java.time.LocalDate;
import java.util.List;

/**
 * Balance sheet on {@code asOf}: every ASSET and LIABILITY leaf converted to {@code currency} with the prices of that
 * day. Net worth = assets − liabilities. Lines without a price are listed but left out of the totals; {@code notes}
 * says why.
 */
public record NetworthReport(
        String currency,
        LocalDate asOf,
        Money totalAssets,
        Money totalLiabilities,
        Money netWorth,
        List<ReportLine> assetLines,
        List<ReportLine> liabilityLines,
        List<String> notes
) {
}
