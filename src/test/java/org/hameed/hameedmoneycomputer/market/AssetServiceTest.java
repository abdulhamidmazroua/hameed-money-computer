package org.hameed.hameedmoneycomputer.market;

import org.hameed.hameedmoneycomputer.shared.BusinessRuleException;
import org.hameed.hameedmoneycomputer.shared.NotFoundException;
import org.hameed.hameedmoneycomputer.shared.ValidationException;
import org.hameed.hameedmoneycomputer.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.jupiter.api.Assertions.*;

/** Adding assets: every kind the same way, described by the user and priced in a currency; nothing is looked up. */
class AssetServiceTest extends IntegrationTest {

    @Autowired AssetService assets;

    private AssetView add(String name, String symbol, AssetCategory category, String currency) {
        return assets.createAsset(new AssetCreateDto(name, symbol, category, currency));
    }

    @Test
    void anyAssetIsAddedPricedInACurrency() {
        AssetView fund = add(" Global Equity Fund ", "GEF", AssetCategory.MUTUAL_FUND, "eur");

        assertEquals("Global Equity Fund", fund.name());
        assertEquals("GEF", fund.symbol());
        assertEquals(AssetCategory.MUTUAL_FUND, fund.category());
        assertEquals("EUR", fund.currency());
        assertTrue(fund.tradable());
        assertEquals(fund, assets.getAssetBySymbol("GEF"));
    }

    @Test
    void everythingButACurrencyNeedsAKnownCurrency() {
        assertThrows(ValidationException.class, () -> add("Gold", "XAUG", AssetCategory.COMMODITY, null));
        assertThrows(NotFoundException.class, () -> add("Gold", "XAUG", AssetCategory.COMMODITY, "ZZZ"));
        assertThrows(ValidationException.class, () -> add("Coin", "ZZC", AssetCategory.CASH, "USD"),
                "a currency is not priced in another currency");

        AssetView currency = add("Test Coin", "zzc", AssetCategory.CASH, null);
        assertEquals("ZZC", currency.symbol());
        assertNull(currency.currency());
    }

    @Test
    void symbolsAreShortUniquePerCategoryAndFreeOfColons() {
        add("Flat", "FLAT1", AssetCategory.PROPERTY, "EUR");

        assertThrows(BusinessRuleException.class, () -> add("Other flat", "FLAT1", AssetCategory.PROPERTY, "EUR"));
        assertEquals("FLAT1", add("Flat fund", "FLAT1", AssetCategory.MUTUAL_FUND, "EUR").symbol(), "another category may reuse it");
        assertThrows(ValidationException.class, () -> add("Long", "A".repeat(21), AssetCategory.STOCK, "USD"));
        assertThrows(ValidationException.class, () -> add("Colon", "A:B", AssetCategory.STOCK, "USD"));
    }
}
