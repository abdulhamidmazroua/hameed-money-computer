package org.hameed.hameedmoneycomputer.market;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.hameed.hameedmoneycomputer.shared.BusinessRuleException;
import org.hameed.hameedmoneycomputer.shared.ExternalServiceException;
import org.hameed.hameedmoneycomputer.shared.HmcConfig;
import org.hameed.hameedmoneycomputer.shared.NotFoundException;
import org.hameed.hameedmoneycomputer.shared.ValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Prices and conversions. Every asset is priced in a currency; a price is either manual ({@link #setPrice},
 * {@link #importPrices}) or a currency rate fetched by {@link #sync()} for each currency in use against the base
 * currency. The ledger never implies prices. Reports call {@link #refreshIfStale} first, so currency rates update on their own.
 */
@Service
public class PriceService {

    /** Fetching starts this many days before a currency's first use, so a weekend or holiday still finds a rate. */
    static final int LOOKBACK_DAYS = 7;

    /** Header of a price file, in this order. */
    public static final List<String> PRICE_FILE_COLUMNS = List.of("date", "asset", "currency", "price");

    private static final int MAX_LISTED_ERRORS = 20;
    private static final String UNREACHABLE = "unreachable: ";
    private static final Logger log = LoggerFactory.getLogger(PriceService.class);

    private final PriceStore prices;
    private final AssetStore assets;
    private final AssetUsage usage;
    private final MarketDataProviders providers;
    private final HmcConfig config;
    private final Clock clock;
    private final TransactionTemplate tx;

    /** Pair key → the day it was last refreshed automatically. */
    private final Map<String, LocalDate> refreshed = new ConcurrentHashMap<>();

    public PriceService(PriceStore prices, AssetStore assets, AssetUsage usage,
                        MarketDataProviders providers, HmcConfig config, Clock clock,
                        PlatformTransactionManager transactionManager) {
        this.prices = prices;
        this.assets = assets;
        this.usage = usage;
        this.providers = providers;
        this.config = config;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    /** Records a manual price on {@code date} (null: today). It replaces any stored price of the pair on that day. */
    @Transactional
    public PriceView setPrice(String assetSymbol, String currencySymbol, BigDecimal close, LocalDate date) {
        if (close == null || close.signum() <= 0) {
            throw new ValidationException("Price must be greater than zero");
        }
        Asset asset = requireAsset(assetSymbol);
        Asset currency = requireCurrency(currencySymbol);
        if (same(asset, currency)) {
            throw new ValidationException("An asset has no price in itself");
        }
        return PriceView.from(storeManual(asset, currency, date != null ? date : today(), close));
    }

    /**
     * Stores the prices in a CSV file whose header is {@link #PRICE_FILE_COLUMNS}: an ISO date ({@code yyyy-MM-dd}),
     * the asset and currency symbols, and the price as a plain decimal. Each row is a manual price, as with
     * {@link #setPrice}. The whole file is checked first: when any row is wrong nothing is stored, and the error lists
     * each wrong row by line number.
     */
    @Transactional
    public PriceImport importPrices(Path file) {
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ValidationException("Cannot read " + file + ": " + e.getMessage());
        }
        int header = 0;
        while (header < lines.size() && lines.get(header).isBlank()) {
            header++;
        }
        if (header == lines.size() || !PRICE_FILE_COLUMNS.equals(fields(lines.get(header).replace("﻿", "")).stream()
                .map(f -> f.toLowerCase(Locale.ROOT)).toList())) {
            throw new ValidationException(file + " must start with the header " + String.join(",", PRICE_FILE_COLUMNS));
        }

        List<Price> parsed = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Map<String, Integer> lineOf = new HashMap<>();
        Map<String, Optional<Asset>> known = new HashMap<>();
        for (int i = header + 1; i < lines.size(); i++) {
            if (lines.get(i).isBlank()) {
                continue;
            }
            int line = i + 1;
            List<String> row = fields(lines.get(i));
            if (row.size() != PRICE_FILE_COLUMNS.size()) {
                errors.add("line " + line + ": expected 4 values (" + String.join(",", PRICE_FILE_COLUMNS) + "), found " + row.size());
                continue;
            }
            List<String> problems = new ArrayList<>();
            LocalDate date = null;
            try {
                date = LocalDate.parse(row.get(0));
            } catch (DateTimeParseException e) {
                problems.add("date '" + row.get(0) + "' is not yyyy-MM-dd");
            }
            Optional<Asset> asset = known.computeIfAbsent("asset:" + row.get(1), k -> findAsset(row.get(1)));
            if (asset.isEmpty()) {
                problems.add("unknown asset '" + row.get(1) + "'");
            }
            Optional<Asset> currency = known.computeIfAbsent("currency:" + row.get(2), k -> findCurrency(row.get(2)));
            if (currency.isEmpty()) {
                problems.add("unknown currency '" + row.get(2) + "'");
            }
            BigDecimal close = null;
            try {
                close = new BigDecimal(row.get(3));
                if (close.signum() <= 0) {
                    problems.add("price must be greater than zero");
                }
            } catch (NumberFormatException e) {
                problems.add("price '" + row.get(3) + "' is not a number such as 1250.50");
            }
            if (asset.isPresent() && currency.isPresent() && same(asset.get(), currency.get())) {
                problems.add("an asset has no price in itself");
            }
            if (problems.isEmpty()) {
                String key = label(asset.get(), currency.get()) + " on " + date;
                Integer earlier = lineOf.putIfAbsent(key, line);
                if (earlier != null) {
                    problems.add(key + " is already on line " + earlier);
                }
            }
            if (!problems.isEmpty()) {
                errors.add("line " + line + ": " + String.join("; ", problems));
                continue;
            }
            parsed.add(Price.builder().asset(asset.get()).currency(currency.get()).date(date).close(close).build());
        }
        if (!errors.isEmpty()) {
            List<String> listed = errors.subList(0, Math.min(errors.size(), MAX_LISTED_ERRORS));
            String more = errors.size() > listed.size() ? "\n  … and " + (errors.size() - listed.size()) + " more" : "";
            throw new ValidationException("Nothing imported from " + file + ". Fix these rows:\n  "
                    + String.join("\n  ", listed) + more);
        }
        if (parsed.isEmpty()) {
            throw new ValidationException(file + " has no prices below its header");
        }
        for (Price price : parsed) {
            storeManual(price.getAsset(), price.getCurrency(), price.getDate(), price.getClose());
        }
        LocalDate first = parsed.stream().map(Price::getDate).min(Comparator.naturalOrder()).orElseThrow();
        LocalDate last = parsed.stream().map(Price::getDate).max(Comparator.naturalOrder()).orElseThrow();
        long pairs = parsed.stream().map(p -> label(p.getAsset(), p.getCurrency())).distinct().count();
        return new PriceImport(parsed.size(), (int) pairs, first, last);
    }

    /** The value of one {@code asset} in {@code currency} as of {@code asOf} (null: today). */
    public PriceQuote getPrice(String assetSymbol, String currencySymbol, LocalDate asOf) {
        Asset asset = requireAsset(assetSymbol);
        Asset currency = requireCurrency(currencySymbol);
        FinancialOracle oracle = oracle(asOf != null ? asOf : today());
        FinancialOracle.Rate rate = oracle.rate(asset, currency);
        return new PriceQuote(asset.getSymbol(), currency.getSymbol(), rate.value(), oracle.asOf(), rate.date(),
                oracle.isStale(rate));
    }

    /**
     * The newest price of every pair the ledger needs: each asset in use in the currency it is priced in, and each
     * currency in use in the base currency. A pair priced only the other way round shows that price.
     */
    public PriceList latestPrices() {
        LocalDate today = today();
        List<PriceView> latest = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (TrackedPair pair : neededPairs()) {
            Stream.of(prices.latestOnOrBefore(pair.asset(), pair.currency(), today), prices.latestOnOrBefore(pair.currency(), pair.asset(), today))
                    .flatMap(Optional::stream)
                    .max(Price.PRECEDENCE)
                    .map(PriceView::from)
                    .ifPresentOrElse(latest::add, () -> missing.add(pair.label()));
        }
        return new PriceList(latest, missing);
    }

    /** Converts with the prices known on or before {@code asOf}, pivoting through the base currency. */
    public FinancialOracle oracle(LocalDate asOf) {
        return new FinancialOracle(prices::latestOnOrBefore, baseCurrency().orElse(null), asOf,
                config.market().staleAfterDays());
    }

    /**
     * Fetches the missing daily rates of every tracked pair, from its last fetched day (or the first use of the
     * currency) up to today. Idempotent; a failing pair does not stop the others.
     */
    public SyncResult sync() {
        if (config.market().isOffline()) {
            throw new BusinessRuleException("Market data is offline (\"market\": {\"offline\": true} in config.json), so no "
                    + "currency rates are fetched. Set them with `price set` or `price import`.");
        }
        LocalDate today = today();
        List<SyncResult.PairResult> results = new ArrayList<>();
        for (TrackedPair pair : trackedPairs(null)) {
            results.add(syncPair(pair, today));
            refreshed.put(pair.key(), today);
        }
        return new SyncResult(results);
    }

    /**
     * Updates the tracked pairs (including {@code extraCurrency} against the base currency) whose newest fetched rate is
     * older than today, each at most once a day. Never throws; returns a note when some rates could not be updated.
     */
    public Optional<String> refreshIfStale(String extraCurrency) {
        if (config.market().isOffline()) {
            return Optional.empty();
        }
        LocalDate today = today();
        List<String> failed = new ArrayList<>();
        boolean unreachable = false;
        try {
            for (TrackedPair pair : trackedPairs(extraCurrency)) {
                if (today.equals(refreshed.get(pair.key()))) {
                    continue;
                }
                refreshed.put(pair.key(), today);
                if (unreachable
                        || prices.lastFetchedDate(pair.asset(), pair.currency()).filter(d -> !d.isBefore(today)).isPresent()) {
                    continue;
                }
                SyncResult.PairResult result = syncPair(pair, today);
                if (result.failed()) {
                    failed.add(pair.label());
                    if (result.error().startsWith(UNREACHABLE)) {
                        unreachable = true;   // the provider is down: don't try the remaining pairs today
                    }
                }
            }
        } catch (RuntimeException e) {
            log.warn("Automatic price update failed", e);
            return Optional.of("Prices could not be updated (" + e.getMessage() + "). Run `market sync` for details.");
        }
        return failed.isEmpty()
                ? Optional.empty()
                : Optional.of("Prices could not be updated for " + String.join(", ", failed) + ". Run `market sync` for details.");
    }

    /** Forgets today's automatic refreshes, so the next report checks every pair again. */
    void forgetRefreshes() {
        refreshed.clear();
    }

    private SyncResult.PairResult syncPair(TrackedPair pair, LocalDate today) {
        LocalDate start = (pair.firstUse() == null || pair.firstUse().isAfter(today) ? today : pair.firstUse())
                .minusDays(LOOKBACK_DAYS);
        Optional<LocalDate> firstFetched = prices.firstFetchedDate(pair.asset(), pair.currency());
        LocalDate from = firstFetched.isEmpty() || start.isBefore(firstFetched.get())
                ? start
                : prices.lastFetchedDate(pair.asset(), pair.currency()).orElse(start);
        String provider = config.market().fx();
        try {
            List<PriceProvider.DailyClose> closes = providers.fx()
                    .history(pair.asset().getSymbol(), pair.currency().getSymbol(), from, today);
            Integer stored = tx.execute(status -> upsert(pair, closes, from, today));
            return new SyncResult.PairResult(pair.label(), provider, from, today, stored == null ? 0 : stored, null);
        } catch (RuntimeException e) {
            log.debug("Price sync failed for {}", pair.label(), e);
            String reason = e instanceof ExternalServiceException && e.getCause() instanceof IOException
                    ? UNREACHABLE + e.getMessage()
                    : Objects.requireNonNullElse(e.getMessage(), e.getClass().getSimpleName());
            return new SyncResult.PairResult(pair.label(), provider, from, today, 0, reason);
        }
    }

    /** Stores new rates and corrects changed fetched ones; manual prices are left alone. Returns the rows written. */
    private int upsert(TrackedPair pair, List<PriceProvider.DailyClose> closes, LocalDate from, LocalDate to) {
        Map<LocalDate, Price> byDate = new LinkedHashMap<>();
        for (Price existing : prices.findBetween(pair.asset(), pair.currency(), from, to)) {
            byDate.put(existing.getDate(), existing);
        }
        Map<LocalDate, Price> changed = new LinkedHashMap<>();
        for (PriceProvider.DailyClose close : closes) {
            if (close.date().isBefore(from) || close.date().isAfter(to) || close.close().signum() <= 0) {
                continue;
            }
            Price price = byDate.get(close.date());
            if (price == null) {
                price = Price.builder().asset(pair.asset()).currency(pair.currency()).date(close.date())
                        .close(close.close()).source(PriceSource.FETCHED).build();
                byDate.put(close.date(), price);
                changed.put(close.date(), price);
            } else if (price.getSource() == PriceSource.FETCHED && price.getClose().compareTo(close.close()) != 0) {
                price.setClose(close.close());
                changed.put(close.date(), price);
            }
        }
        prices.saveAll(List.copyOf(changed.values()));
        return changed.size();
    }

    private Price storeManual(Asset asset, Asset currency, LocalDate day, BigDecimal close) {
        Price price = prices.findBetween(asset, currency, day, day).stream().findFirst()
                .orElseGet(() -> Price.builder().asset(asset).currency(currency).date(day).build());
        price.setClose(close);
        price.setSource(PriceSource.MANUAL);
        return prices.save(price);
    }

    /**
     * The currency of every asset in use (its own for a currency, the one it is priced in otherwise) against the base
     * currency: the pairs {@link #sync()} fetches. {@code extraCurrency}, a report currency, is tracked as well. A
     * pair's first use is the earliest among the assets that need it.
     */
    List<TrackedPair> trackedPairs(String extraCurrency) {
        Optional<Asset> base = baseCurrency();
        if (base.isEmpty()) {
            return List.of();
        }
        Map<String, TrackedPair> pairs = new LinkedHashMap<>();
        LocalDate ledgerStart = null;
        for (AssetUsage.Use use : usage.usedAssets()) {
            ledgerStart = earlier(ledgerStart, use.firstUse());
            Asset currency = use.asset().pricingCurrency();
            if (currency != null) {
                add(pairs, currency, base.get(), use.firstUse());
            }
        }
        if (extraCurrency != null && !extraCurrency.isBlank()) {
            Optional<Asset> extra = findCurrency(extraCurrency);
            if (extra.isPresent()) {
                add(pairs, extra.get(), base.get(), ledgerStart);
            }
        }
        return List.copyOf(pairs.values());
    }

    /** Each asset in use in the currency it is priced in, and the {@linkplain #trackedPairs tracked pairs}, by label. */
    private List<TrackedPair> neededPairs() {
        Map<String, TrackedPair> pairs = new LinkedHashMap<>();
        for (AssetUsage.Use use : usage.usedAssets()) {
            Asset currency = use.asset().pricingCurrency();
            if (currency != null) {
                add(pairs, use.asset(), currency, use.firstUse());
            }
        }
        for (TrackedPair pair : trackedPairs(null)) {
            add(pairs, pair.asset(), pair.currency(), pair.firstUse());
        }
        return pairs.values().stream().sorted(Comparator.comparing(TrackedPair::label)).toList();
    }

    /** Adds the pair unless it is an asset in itself; a pair added twice keeps the earlier first use. */
    private static void add(Map<String, TrackedPair> pairs, Asset asset, Asset currency, LocalDate firstUse) {
        if (!same(asset, currency)) {
            TrackedPair pair = new TrackedPair(asset, currency, firstUse);
            pairs.merge(pair.key(), pair, (a, b) -> a.withFirstUse(earlier(a.firstUse(), b.firstUse())));
        }
    }

    private static LocalDate earlier(LocalDate a, LocalDate b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.isBefore(b) ? a : b;
    }

    /** @param firstUse date the pair is first needed; null when the assets have no transactions yet */
    record TrackedPair(Asset asset, Asset currency, LocalDate firstUse) {

        String key() {
            return asset.getId() + ">" + currency.getId();
        }

        String label() {
            return PriceService.label(asset, currency);
        }

        TrackedPair withFirstUse(LocalDate date) {
            return new TrackedPair(asset, currency, date);
        }
    }

    private static String label(Asset asset, Asset currency) {
        return asset.getSymbol() + "/" + currency.getSymbol();
    }

    /** The values of one CSV line, trimmed. */
    private static List<String> fields(String line) {
        try (CSVParser parser = CSVFormat.DEFAULT.builder().setTrim(true).build().parse(new StringReader(line))) {
            List<CSVRecord> records = parser.getRecords();
            return records.isEmpty() ? List.of() : records.getFirst().toList();
        } catch (IOException | RuntimeException e) {
            return List.of(line);
        }
    }

    private Optional<Asset> baseCurrency() {
        return config.baseCurrency().flatMap(this::findCurrency);
    }

    /** A currency by its code, or else any asset by its symbol (symbols are unique per category, not globally). */
    private Optional<Asset> findAsset(String symbol) {
        String s = symbol.trim();
        return findCurrency(s).or(() -> assets.findBySymbol(s));
    }

    private Optional<Asset> findCurrency(String symbol) {
        return assets.findBySymbolAndCategory(symbol.trim().toUpperCase(Locale.ROOT), AssetCategory.CASH);
    }

    private Asset requireAsset(String symbol) {
        if (symbol == null || symbol.isBlank()) {
            throw new ValidationException("Asset symbol is required");
        }
        return findAsset(symbol).orElseThrow(() -> new NotFoundException("Asset with symbol " + symbol.trim() + " not found"));
    }

    private Asset requireCurrency(String symbol) {
        if (symbol == null || symbol.isBlank()) {
            throw new ValidationException("Currency is required");
        }
        return findCurrency(symbol).orElseThrow(() -> new NotFoundException("Unknown currency '"
                + symbol.trim().toUpperCase(Locale.ROOT) + "'"));
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private static boolean same(Asset a, Asset b) {
        return Objects.equals(a.getId(), b.getId());
    }
}
