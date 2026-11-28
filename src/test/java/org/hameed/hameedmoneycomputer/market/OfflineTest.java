package org.hameed.hameedmoneycomputer.market;

import org.hameed.hameedmoneycomputer.shared.BusinessRuleException;
import org.hameed.hameedmoneycomputer.shared.HmcConfig;
import org.hameed.hameedmoneycomputer.support.TestSupportConfig;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** With {@code "market": {"offline": true}} nothing is fetched: sync refuses and reports use stored prices only. */
class OfflineTest {

    private final HmcConfig config = mock(HmcConfig.class);
    private final PriceStore store = mock(PriceStore.class);
    private final AssetStore assets = mock(AssetStore.class);
    private final AssetUsage usage = mock(AssetUsage.class);
    private final MarketDataProviders providers = mock(MarketDataProviders.class);
    private final Clock clock = Clock.fixed(TestSupportConfig.TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

    private final PriceService prices;

    OfflineTest() {
        when(config.market()).thenReturn(new HmcConfig.MarketConfig(true, "frankfurter", 31));
        prices = new PriceService(store, assets, usage, providers, config, clock, mock(PlatformTransactionManager.class));
    }

    @Test
    void syncRefuses() {
        BusinessRuleException e = assertThrows(BusinessRuleException.class, prices::sync);
        assertTrue(e.getMessage().contains("offline"), e.getMessage());
        verifyNoInteractions(providers);
    }

    @Test
    void reportsDoNotFetch() {
        assertTrue(prices.refreshIfStale("EUR").isEmpty());
        verifyNoInteractions(providers, usage, store);
    }
}
