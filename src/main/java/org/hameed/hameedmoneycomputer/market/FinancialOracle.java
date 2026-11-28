package org.hameed.hameedmoneycomputer.market;

import org.hameed.hameedmoneycomputer.shared.BusinessRuleException;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Converts between assets as of one date: every lookup takes the pair's latest price on or before that date. The route is fixed (no graph search): an asset that is not a
 * currency is first valued in its own currency; between two currencies a direct price is used when one exists (in
 * either direction), otherwise both go through the base currency, the pair every currency is tracked against.
 */
public final class FinancialOracle {

    private static final MathContext MC = MathContext.DECIMAL64;

    /** The price to use for {@code asset} in {@code currency} on or before {@code date}. */
    @FunctionalInterface
    public interface Prices {
        Optional<Price> latest(Asset asset, Asset currency, LocalDate date);
    }

    /**
     * @param value units of the target per unit of the source
     * @param date  date of the oldest price used; null when no price was needed
     */
    public record Rate(BigDecimal value, LocalDate date) {

        static final Rate ONE = new Rate(BigDecimal.ONE, null);

        Rate times(Rate other) {
            return new Rate(value.multiply(other.value, MC), older(date, other.date));
        }

        Rate inverse() {
            return new Rate(BigDecimal.ONE.divide(value, MC), date);
        }

        private static LocalDate older(LocalDate a, LocalDate b) {
            if (a == null) return b;
            if (b == null) return a;
            return a.isBefore(b) ? a : b;
        }
    }

    private final Prices prices;
    private final Asset base;
    private final LocalDate asOf;
    private final int staleAfterDays;
    private final Map<String, Rate> cache = new HashMap<>();

    /**
     * @param base           the base currency; null when none is set (then only direct prices connect two currencies)
     * @param staleAfterDays a price older than this many days before {@code asOf} is stale
     */
    public FinancialOracle(Prices prices, Asset base, LocalDate asOf, int staleAfterDays) {
        this.prices = Objects.requireNonNull(prices);
        this.base = base;
        this.asOf = Objects.requireNonNull(asOf);
        this.staleAfterDays = staleAfterDays;
    }

    public LocalDate asOf() {
        return asOf;
    }

    public int staleAfterDays() {
        return staleAfterDays;
    }

    /**
     * Units of {@code to} for one unit of {@code from}.
     *
     * @throws BusinessRuleException naming the missing price
     */
    public Rate rate(Asset from, Asset to) {
        String key = from.getId() + ">" + to.getId();
        Rate cached = cache.get(key);
        if (cached == null) {
            cached = compute(from, to);
            cache.put(key, cached);
        }
        return cached;
    }

    public boolean isStale(Rate rate) {
        return rate.date() != null && rate.date().isBefore(asOf.minusDays(staleAfterDays));
    }

    private Rate compute(Asset from, Asset to) {
        if (same(from, to)) {
            return Rate.ONE;
        }
        if (!from.isCurrency()) {
            Asset currency = pricingCurrency(from);
            return pair(from, currency).orElseThrow(() -> missing(from, currency)).times(rate(currency, to));
        }
        if (!to.isCurrency()) {
            return rate(to, from).inverse();
        }
        Optional<Rate> direct = pair(from, to);
        if (direct.isPresent()) {
            return direct.get();
        }
        if (base != null && !same(from, base) && !same(to, base)) {
            Rate fromInBase = pair(from, base).orElseThrow(() -> missing(from, base));
            Rate toInBase = pair(to, base).orElseThrow(() -> missing(to, base));
            return fromInBase.times(toInBase.inverse());
        }
        throw missing(from, to);
    }

    /** The price of {@code a} in {@code b}, or the inverse of {@code b} in {@code a}, whichever {@link Price#PRECEDENCE} prefers. */
    private Optional<Rate> pair(Asset a, Asset b) {
        Optional<Price> direct = prices.latest(a, b, asOf);
        Optional<Price> inverse = prices.latest(b, a, asOf);
        if (inverse.isPresent() && (direct.isEmpty() || Price.PRECEDENCE.compare(inverse.get(), direct.get()) > 0)) {
            return Optional.of(rateOf(inverse.get()).inverse());
        }
        return direct.map(FinancialOracle::rateOf);
    }

    private static Rate rateOf(Price price) {
        return new Rate(price.getClose(), price.getDate());
    }

    private static Asset pricingCurrency(Asset asset) {
        Asset currency = asset.getCurrency();
        if (currency == null || !currency.isCurrency()) {
            throw new BusinessRuleException(asset.getSymbol() + " has no pricing currency. Add it again with --currency <CUR>.");
        }
        return currency;
    }

    private BusinessRuleException missing(Asset asset, Asset currency) {
        return new BusinessRuleException("No price for " + asset.getSymbol() + " in " + currency.getSymbol()
                + " on or before " + asOf + ". Add one with `price set " + asset.getSymbol() + " "
                + currency.getSymbol() + " <price>` or `price import <file>`.");
    }

    private static boolean same(Asset a, Asset b) {
        return Objects.equals(a.getId(), b.getId());
    }
}
