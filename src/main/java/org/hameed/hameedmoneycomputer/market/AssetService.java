package org.hameed.hameedmoneycomputer.market;

import lombok.RequiredArgsConstructor;
import org.hameed.hameedmoneycomputer.shared.BusinessRuleException;
import org.hameed.hameedmoneycomputer.shared.NotFoundException;
import org.hameed.hameedmoneycomputer.shared.ValidationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

/**
 * The asset catalog: currencies (seeded), and stocks, funds, crypto, commodities and property, added one at a time.
 * Nothing is looked up anywhere: an asset is what you describe, priced in the currency you give. Its prices then come
 * from {@code price set} and {@code price import} (see {@link PriceService}).
 */
@Service
@RequiredArgsConstructor
public class AssetService {

    private static final int MAX_SYMBOL = 20;

    private final AssetStore assets;

    /** Adds an asset. Anything but a currency needs the currency it is priced in; a currency must not have one. */
    @Transactional
    public AssetView createAsset(AssetCreateDto newAsset) {
        if (newAsset.name() == null || newAsset.name().isBlank() || newAsset.symbol() == null || newAsset.symbol().isBlank()) {
            throw new ValidationException("Asset name and symbol are required");
        }
        if (newAsset.category() == null) {
            throw new ValidationException("Asset category is required");
        }
        boolean isCurrency = newAsset.category() == AssetCategory.CASH;
        String symbol = isCurrency ? newAsset.symbol().trim().toUpperCase(Locale.ROOT) : newAsset.symbol().trim();
        boolean hasCurrency = newAsset.currencySymbol() != null && !newAsset.currencySymbol().isBlank();
        if (!isCurrency && !hasCurrency) {
            throw new ValidationException("Give the currency " + symbol + " is priced in (--currency <CUR>)");
        }
        if (isCurrency && hasCurrency) {
            throw new ValidationException("A currency is not priced in another currency; leave out --currency");
        }
        Asset currency = isCurrency ? null : requireCurrency(newAsset.currencySymbol());
        if (symbol.length() > MAX_SYMBOL) {
            throw new ValidationException("Symbol '" + symbol + "' is longer than " + MAX_SYMBOL + " characters");
        }
        if (symbol.contains(":")) {
            throw new ValidationException("Symbol '" + symbol + "' must not contain ':' (it separates the symbol in account names)");
        }
        if (assets.findBySymbolAndCategory(symbol, newAsset.category()).isPresent()) {
            throw new BusinessRuleException("Asset " + symbol + " (" + newAsset.category().getCategory() + ") already exists");
        }
        String name = newAsset.name().trim();
        return AssetView.from(assets.save(Asset.builder()
                .name(name.length() > 255 ? name.substring(0, 255) : name)
                .symbol(symbol)
                .category(newAsset.category())
                .currency(currency)
                .isTradable(newAsset.category().isTradable())
                .build()));
    }

    /** The asset with this symbol, preferring a currency when the symbol is ambiguous. */
    public AssetView getAssetBySymbol(String symbol) {
        return assets.findBySymbolAndCategory(symbol.trim().toUpperCase(Locale.ROOT), AssetCategory.CASH)
                .or(() -> assets.findBySymbol(symbol.trim()))
                .map(AssetView::from)
                .orElseThrow(() -> new NotFoundException("Asset with symbol " + symbol + " not found"));
    }

    public List<AssetView> getAllAssets() {
        return assets.findAll().stream().map(AssetView::from).toList();
    }

    public List<AssetView> findAssets(AssetFilter filter) {
        return assets.find(filter).stream().map(AssetView::from).toList();
    }

    private Asset requireCurrency(String symbol) {
        String s = symbol.trim().toUpperCase(Locale.ROOT);
        return assets.findBySymbolAndCategory(s, AssetCategory.CASH)
                .orElseThrow(() -> new NotFoundException("Unknown currency '" + s + "'"));
    }
}
