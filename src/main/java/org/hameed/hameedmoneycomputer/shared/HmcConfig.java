package org.hameed.hameedmoneycomputer.shared;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Optional;

/**
 * User configuration in {@code config.json}: base currency, timezone, market data and ingestion settings.
 * Nothing here has a regional default: the base currency is chosen at {@code setup} and the timezone
 * falls back to the system timezone.
 */
@Component
public class HmcConfig {

    private static final Logger log = LoggerFactory.getLogger(HmcConfig.class);

    private final Path configPath;
    private final ObjectMapper objectMapper;
    private volatile ConfigData cached;

    public HmcConfig(
            @Value("${hmc.config.path}") String configPath,
            ObjectMapper objectMapper
    ) {
        this.configPath = Path.of(configPath);
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    void init() {
        if (Files.notExists(configPath)) {
            write(ConfigData.DEFAULT);
            log.info("Created default config at {}", configPath);
        }
        timezone(); // fail fast on an invalid zone id
    }

    /** The ledger's base currency (ISO 4217 code), chosen at {@code setup}. Empty until then. */
    public Optional<String> baseCurrency() {
        String c = data().baseCurrency;
        return c == null || c.isBlank() ? Optional.empty() : Optional.of(c.trim().toUpperCase(Locale.ROOT));
    }

    public String requireBaseCurrency() {
        return baseCurrency().orElseThrow(() -> new BusinessRuleException(
                "No base currency set. Run `setup --currency <CUR>` first (e.g. setup --currency USD)."));
    }

    public synchronized void setBaseCurrency(String currency) {
        ConfigData d = data();
        write(new ConfigData(currency, d.timezone, d.market, d.ingestion));
    }

    /** IANA timezone from {@code "timezone"} in config.json; empty means the system timezone. */
    public Optional<ZoneId> timezone() {
        String z = data().timezone;
        if (z == null || z.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(ZoneId.of(z.trim()));
        } catch (DateTimeException e) {
            throw new ValidationException("Invalid \"timezone\" '" + z + "' in " + configPath
                    + ". Use an IANA id such as Europe/Berlin, or remove it to use the system timezone.");
        }
    }

    /** Market data settings; missing values take the defaults of {@link MarketConfig#DEFAULT}. */
    public MarketConfig market() {
        MarketConfig m = data().market;
        if (m == null) {
            return MarketConfig.DEFAULT;
        }
        Integer stale = m.staleAfterDays();
        if (stale != null && stale < 0) {
            throw new ValidationException("Invalid \"market.staleAfterDays\" " + stale + " in " + configPath
                    + ". Use 0 or more days, or remove it for the default (" + MarketConfig.DEFAULT.staleAfterDays() + ").");
        }
        return new MarketConfig(
                Boolean.TRUE.equals(m.offline()),
                blankToDefault(m.fx(), MarketConfig.DEFAULT.fx()),
                stale != null ? stale : MarketConfig.DEFAULT.staleAfterDays());
    }

    private static String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim().toLowerCase(Locale.ROOT);
    }

    /** Ingestion settings; missing values take the defaults of {@link IngestionConfig#DEFAULT}. */
    public IngestionConfig ingestion() {
        IngestionConfig i = data().ingestion;
        if (i == null || i.matchDays() == null) {
            return IngestionConfig.DEFAULT;
        }
        if (i.matchDays() < 0) {
            throw new ValidationException("Invalid \"ingestion.matchDays\" " + i.matchDays() + " in " + configPath
                    + ". Use 0 or more days, or remove it for the default (" + IngestionConfig.DEFAULT.matchDays() + ").");
        }
        return i;
    }

    private ConfigData data() {
        ConfigData local = cached;
        if (local != null) return local;
        synchronized (this) {
            if (cached == null) cached = load();
            return cached;
        }
    }

    private ConfigData load() {
        try {
            return objectMapper.readValue(configPath.toFile(), ConfigData.class);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read " + configPath, e);
        }
    }

    private synchronized void write(ConfigData data) {
        try {
            Files.createDirectories(configPath.getParent());
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(configPath.toFile(), data);
            cached = data;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to write config " + configPath, e);
        }
    }

    /**
     * @param offline        true: never fetch currency rates; use stored prices only
     * @param fx             provider of currency rates
     * @param staleAfterDays reports flag a price older than this many days before the report date
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MarketConfig(
            @JsonProperty("offline") Boolean offline,
            @JsonProperty("fx") String fx,
            @JsonProperty("staleAfterDays") Integer staleAfterDays
    ) {
        /** Prices you record usually come from monthly statements, so a month passes before one counts as stale. */
        public static final MarketConfig DEFAULT = new MarketConfig(false, "frankfurter", 31);

        public boolean isOffline() {
            return Boolean.TRUE.equals(offline);
        }
    }

    /**
     * @param matchDays an imported record confirms an existing transaction booked up to this many days before or after
     *                  its own date (a transfer often settles a day or two later on the receiving side)
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record IngestionConfig(@JsonProperty("matchDays") Integer matchDays) {
        public static final IngestionConfig DEFAULT = new IngestionConfig(3);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ConfigData(
            @JsonProperty("baseCurrency") String baseCurrency,
            @JsonProperty("timezone") String timezone,
            @JsonProperty("market") MarketConfig market,
            @JsonProperty("ingestion") IngestionConfig ingestion
    ) {
        static final ConfigData DEFAULT = new ConfigData(null, null, MarketConfig.DEFAULT, IngestionConfig.DEFAULT);
    }
}
