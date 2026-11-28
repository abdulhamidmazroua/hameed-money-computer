package org.hameed.hameedmoneycomputer.reporting;

import org.hameed.hameedmoneycomputer.shared.Money;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Cash flow for a period: Net = Income − Expenses, converted with the prices of {@code ratesAsOf} (the period's end,
 * or today for a period not over yet). Burn rate is expenses per elapsed month; runway is liquid cash (today's
 * CASH-category ASSET balances) divided by that burn. Transfers, exchanges and adjustments are not income or expense.
 *
 * @param savingsRate    net / income as a percentage, or null when income ≤ 0
 * @param avgMonthlyBurn expenses / elapsed months, or null when no time has elapsed
 * @param runwayMonths   liquidCash / avgMonthlyBurn, or null when burn ≤ 0 (infinite runway)
 */
public record CashflowReport(
        String currency,
        ReportPeriod period,
        LocalDate ratesAsOf,
        Money totalIncome,
        Money totalExpenses,
        Money netCashFlow,
        BigDecimal savingsRate,
        BigDecimal elapsedMonths,
        Money avgMonthlyBurn,
        Money liquidCash,
        BigDecimal runwayMonths,
        List<ReportLine> incomeLines,
        List<ReportLine> expenseLines,
        List<String> notes
) {
}
