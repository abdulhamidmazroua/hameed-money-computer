package org.hameed.hameedmoneycomputer.market;

/**
 * An asset as seen by clients.
 *
 * @param currency symbol of the currency it is priced in; null for currencies
 */
public record AssetView(long id, String name, String symbol, AssetCategory category, boolean tradable, String currency) {

    public static AssetView from(Asset asset) {
        return new AssetView(asset.getId(), asset.getName(), asset.getSymbol(), asset.getCategory(),
                Boolean.TRUE.equals(asset.getIsTradable()),
                asset.getCurrency() == null ? null : asset.getCurrency().getSymbol());
    }
}
