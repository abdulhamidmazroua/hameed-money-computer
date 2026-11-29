package org.hameed.hameedmoneycomputer.ingestion;

import org.hameed.hameedmoneycomputer.ledger.SystemRole;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What a canonical event is. Every event moves value into or out of the source's accounts, as signed deltas
 * (positive = in): {@code amount} in {@code currency}, and {@code quantity} of {@code asset}. The type fixes which
 * deltas it has and their signs, and where the other side of the movement comes from:
 * <ul>
 *   <li>{@link Shape#ONE_SIDED}: one delta; the other side is a counter account (from the event, a match, your
 *       history, a rule, or review), or the type's {@link #defaultRole()} account;</li>
 *   <li>{@link Shape#EXCHANGE}: two deltas of opposite signs, both in the source's own accounts;</li>
 *   <li>{@link Shape#ASSERTION}: no movement, a balance the source states, checked against the ledger.</li>
 * </ul>
 */
public enum EventType {
    /** Money in or out, to be classified (spending, income, a transfer). */
    CASH(Shape.ONE_SIDED, Delta.CASH, Sign.NONZERO, null),
    DIVIDEND(Shape.ONE_SIDED, Delta.CASH, Sign.NONZERO, SystemRole.DIVIDENDS),
    INTEREST(Shape.ONE_SIDED, Delta.CASH, Sign.NONZERO, SystemRole.INTEREST),
    /** Withholding and other taxes (positive: a refund). */
    TAX(Shape.ONE_SIDED, Delta.CASH, Sign.NONZERO, SystemRole.TAXES),
    /** A charge that is not on another event (positive: a rebate). */
    FEE(Shape.ONE_SIDED, Delta.CASH, Sign.NONZERO, SystemRole.FEES),
    /** Money or securities arriving from elsewhere. */
    TRANSFER_IN(Shape.ONE_SIDED, Delta.EITHER, Sign.POSITIVE, null),
    /** Money or securities leaving for elsewhere. */
    TRANSFER_OUT(Shape.ONE_SIDED, Delta.EITHER, Sign.NEGATIVE, null),
    /** quantity &gt; 0 of asset in, amount &lt; 0 of currency out. */
    BUY(Shape.EXCHANGE, Delta.BOTH, Sign.POSITIVE, null),
    /** quantity &lt; 0 of asset out, amount &gt; 0 of currency in. */
    SELL(Shape.EXCHANGE, Delta.BOTH, Sign.NEGATIVE, null),
    /** One currency for another: asset is the other currency; quantity and amount have opposite signs. */
    FX(Shape.EXCHANGE, Delta.BOTH, Sign.NONZERO, null),
    /** The balance at the end of the day: amount of currency (no asset), or quantity of asset. */
    BALANCE(Shape.ASSERTION, Delta.EITHER, Sign.ANY, null);

    public enum Shape { ONE_SIDED, EXCHANGE, ASSERTION }

    /** Which deltas the event carries. */
    private enum Delta { CASH, EITHER, BOTH }

    /** The sign of the main delta (the quantity when there are two). */
    private enum Sign {
        POSITIVE, NEGATIVE, NONZERO, ANY;

        boolean accepts(BigDecimal value) {
            return switch (this) {
                case POSITIVE -> value.signum() > 0;
                case NEGATIVE -> value.signum() < 0;
                case NONZERO -> value.signum() != 0;
                case ANY -> true;
            };
        }

        String describe() {
            return switch (this) {
                case POSITIVE -> "positive";
                case NEGATIVE -> "negative";
                case NONZERO, ANY -> "non-zero";
            };
        }
    }

    private final Shape shape;
    private final Delta delta;
    private final Sign sign;
    private final SystemRole defaultRole;

    EventType(Shape shape, Delta delta, Sign sign, SystemRole defaultRole) {
        this.shape = shape;
        this.delta = delta;
        this.sign = sign;
        this.defaultRole = defaultRole;
    }

    public Shape shape() {
        return shape;
    }

    /** The account the other side goes to when the event names none; null when it must be classified. */
    public SystemRole defaultRole() {
        return defaultRole;
    }

    /** What is wrong with the event for this type; empty when it is well formed. */
    List<String> problems(CanonicalEvent e) {
        List<String> problems = new ArrayList<>();
        boolean cash = e.amount() != null;
        boolean held = e.quantity() != null;
        switch (delta) {
            case CASH -> {
                if (!cash) problems.add(this + " needs an amount");
                if (held) problems.add(this + " has no quantity");
            }
            case EITHER -> {
                if (cash == held) problems.add(this + " needs either an amount (money) or a quantity (of asset), not both");
            }
            case BOTH -> {
                if (!cash || !held) problems.add(this + " needs both a quantity of asset and an amount of currency");
            }
        }
        if (held && blank(e.asset())) problems.add("a quantity needs its asset");
        if ((cash || e.fee() != null) && blank(e.currency())) problems.add("an amount or fee needs its currency");
        if (problems.isEmpty()) {
            BigDecimal main = delta == Delta.BOTH || !cash ? e.quantity() : e.amount();
            if (!sign.accepts(main)) {
                problems.add(this + (delta == Delta.BOTH ? " quantity" : "") + " must be " + sign.describe());
            }
            if (delta == Delta.BOTH && e.amount().signum() * e.quantity().signum() >= 0) {
                problems.add(this + " quantity and amount must have opposite signs (one comes in, the other goes out)");
            }
        }
        if (e.fee() != null) {
            if (e.fee().signum() < 0) problems.add("fee must not be negative");
            if (shape == Shape.ASSERTION) problems.add("a BALANCE has no fee");
        }
        if (!blank(e.counterAccount()) && shape != Shape.ONE_SIDED) {
            problems.add(this + " has no counter_account: both sides are the source's own accounts");
        }
        return problems;
    }

    static EventType parse(String text) {
        for (EventType type : values()) {
            if (type.name().equalsIgnoreCase(text.strip())) {
                return type;
            }
        }
        return null;
    }

    static String names() {
        return String.join(", ", java.util.Arrays.stream(values()).map(t -> t.name().toLowerCase(Locale.ROOT)).toList());
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
