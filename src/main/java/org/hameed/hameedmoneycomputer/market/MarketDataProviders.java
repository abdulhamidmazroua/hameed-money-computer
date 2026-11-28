package org.hameed.hameedmoneycomputer.market;

import org.hameed.hameedmoneycomputer.shared.BusinessRuleException;
import org.hameed.hameedmoneycomputer.shared.HmcConfig;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The available currency-rate providers, by id, and the one selected in config.json ({@code market.fx}). */
@Component
public class MarketDataProviders {

    private final Map<String, PriceProvider> providers;
    private final HmcConfig config;

    public MarketDataProviders(List<PriceProvider> providers, HmcConfig config) {
        this.providers = providers.stream().collect(Collectors.toMap(PriceProvider::id, Function.identity()));
        this.config = config;
    }

    /** The provider of currency rates ({@code market.fx} in config.json). */
    public PriceProvider fx() {
        String id = config.market().fx();
        PriceProvider provider = providers.get(id);
        if (provider == null) {
            throw new BusinessRuleException("Unknown currency-rate provider '" + id + "' in config.json (market.fx). Available: "
                    + providers.keySet().stream().sorted().toList());
        }
        return provider;
    }
}
