package org.hameed.hameedmoneycomputer.market;

/**
 * A new asset. Anything but a currency needs {@code currencySymbol}, the currency it is priced in; its prices then come
 * from {@code price set} and {@code price import}.
 */
public record AssetCreateDto(
        String name,
        String symbol,
        AssetCategory category,
        String currencySymbol
) {
}
