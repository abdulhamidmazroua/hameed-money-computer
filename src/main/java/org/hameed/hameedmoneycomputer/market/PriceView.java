package org.hameed.hameedmoneycomputer.market;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A stored daily price: one {@code asset} costs {@code close} units of {@code currency} on {@code date}. */
public record PriceView(String asset, String currency, LocalDate date, BigDecimal close, PriceSource source) {

    public static PriceView from(Price price) {
        return new PriceView(price.getAsset().getSymbol(), price.getCurrency().getSymbol(), price.getDate(),
                price.getClose(), price.getSource());
    }
}
