package org.hameed.hameedmoneycomputer.shared;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * An amount of one asset (a currency, a security, ...) identified by its symbol. Arithmetic never mixes assets;
 * converting to another asset needs an explicit rate. Equality ignores scale: {@code 1.0 USD} equals {@code 1.00 USD}.
 */
public record Money(BigDecimal amount, String asset) {

    public Money {
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(asset, "asset");
    }

    public static Money of(BigDecimal amount, String asset) {
        return new Money(amount, asset);
    }

    public static Money of(String amount, String asset) {
        return new Money(new BigDecimal(amount), asset);
    }

    public static Money zero(String asset) {
        return new Money(BigDecimal.ZERO, asset);
    }

    public Money plus(Money other) {
        requireSameAsset(other);
        return new Money(amount.add(other.amount), asset);
    }

    public Money minus(Money other) {
        requireSameAsset(other);
        return new Money(amount.subtract(other.amount), asset);
    }

    public Money negate() {
        return new Money(amount.negate(), asset);
    }

    public int signum() {
        return amount.signum();
    }

    public boolean isZero() {
        return amount.signum() == 0;
    }

    /** This amount in {@code target}, at {@code rate} units of {@code target} per unit of this asset. */
    public Money convert(BigDecimal rate, String target) {
        return new Money(amount.multiply(rate), target);
    }

    private void requireSameAsset(Money other) {
        if (!asset.equals(other.asset)) {
            throw new IllegalArgumentException("Cannot combine " + asset + " with " + other.asset);
        }
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Money m && asset.equals(m.asset) && amount.compareTo(m.amount) == 0;
    }

    @Override
    public int hashCode() {
        return Objects.hash(amount.stripTrailingZeros(), asset);
    }

    @Override
    public String toString() {
        return amount.toPlainString() + " " + asset;
    }
}
