package org.hameed.hameedmoneycomputer.cli;

import lombok.RequiredArgsConstructor;
import org.hameed.hameedmoneycomputer.market.PriceImport;
import org.hameed.hameedmoneycomputer.market.PriceList;
import org.hameed.hameedmoneycomputer.market.PriceQuote;
import org.hameed.hameedmoneycomputer.market.PriceService;
import org.hameed.hameedmoneycomputer.market.PriceView;
import org.hameed.hameedmoneycomputer.market.SyncResult;
import org.hameed.hameedmoneycomputer.shared.DateUtil;
import org.hameed.hameedmoneycomputer.shared.ValidationException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.shell.core.command.Command;
import org.springframework.shell.core.command.CommandOption;

import java.io.PrintWriter;
import java.nio.file.Path;

import static org.hameed.hameedmoneycomputer.cli.CommandConstants.*;
import static org.hameed.hameedmoneycomputer.cli.CommandsUtil.*;

/** Prices: set by hand or from a file, look up, list, and sync currency rates. */
@Configuration
@RequiredArgsConstructor
public class PriceCommands {

    private final PriceService priceService;

    @Bean
    public Command setPrice() {
        return Command.builder()
                .name("price set")
                .description(PRICE_SET_COMMAND_DESCRIPTION)
                .help(PRICE_SET_COMMAND_HELP)
                .options(
                        option('a', ASSET_ARG),
                        option('c', CURRENCY_ARG),
                        option('p', PRICE_ARG),
                        option('d', DATE_ARG))
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .execute(ctx -> {
                    String asset = argOrOption(ctx, 0, 'a', ASSET_ARG);
                    if (asset == null) throw new ValidationException(PRICE_SET_ASSET_ARG_ERROR);
                    String currency = argOrOption(ctx, 1, 'c', CURRENCY_ARG);
                    if (currency == null) throw new ValidationException(PRICE_SET_CURRENCY_ARG_ERROR);
                    String price = argOrOption(ctx, 2, 'p', PRICE_ARG);
                    if (price == null) throw new ValidationException(PRICE_SET_PRICE_ARG_ERROR);
                    PriceView saved = priceService.setPrice(asset, currency, parseAmount(price, PRICE_ARG),
                            optionalDate(getOptionOrDefault(ctx, 'd', DATE_ARG, null)));
                    ctx.outputWriter().printf("1 %s = %s %s on %s (manual)%n", saved.asset(),
                            saved.close().stripTrailingZeros().toPlainString(), saved.currency(), DateUtil.formatDate(saved.date()));
                });
    }

    @Bean
    public Command importPrices() {
        return Command.builder()
                .name("price import")
                .description(PRICE_IMPORT_COMMAND_DESCRIPTION)
                .help(PRICE_IMPORT_COMMAND_HELP)
                .options(option('f', FILE_ARG))
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .execute(ctx -> {
                    String file = argOrOption(ctx, 0, 'f', FILE_ARG);
                    if (file == null) throw new ValidationException(PRICE_IMPORT_FILE_ARG_ERROR);
                    PriceImport result = priceService.importPrices(Path.of(file.trim()));
                    ctx.outputWriter().printf("Imported %d price(s) for %d pair(s), %s → %s (manual).%n", result.prices(),
                            result.pairs(), DateUtil.formatDate(result.first()), DateUtil.formatDate(result.last()));
                });
    }

    @Bean
    public Command getPrice() {
        return Command.builder()
                .name("price get")
                .description(PRICE_GET_COMMAND_DESCRIPTION)
                .help(PRICE_GET_COMMAND_HELP)
                .options(
                        option('a', ASSET_ARG),
                        option('c', CURRENCY_ARG),
                        option('d', DATE_ARG))
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .execute(ctx -> {
                    String asset = argOrOption(ctx, 0, 'a', ASSET_ARG);
                    if (asset == null) throw new ValidationException(PRICE_GET_ASSET_ARG_ERROR);
                    String currency = argOrOption(ctx, 1, 'c', CURRENCY_ARG);
                    if (currency == null) throw new ValidationException(PRICE_GET_CURRENCY_ARG_ERROR);
                    PriceQuote quote = priceService.getPrice(asset, currency,
                            optionalDate(getOptionOrDefault(ctx, 'd', DATE_ARG, null)));
                    String source = quote.priceDate() == null ? "" : " (price of " + DateUtil.formatDate(quote.priceDate())
                            + (quote.stale() ? ", stale" : "") + ")";
                    ctx.outputWriter().printf("1 %s = %s %s on %s%s%n", quote.asset(),
                            quote.rate().stripTrailingZeros().toPlainString(), quote.currency(),
                            DateUtil.formatDate(quote.asOf()), source);
                });
    }

    @Bean
    public Command listPrices() {
        return Command.builder()
                .name("price list")
                .description(PRICE_LIST_COMMAND_DESCRIPTION)
                .help(PRICE_LIST_COMMAND_HELP)
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .execute(ctx -> {
                    PrintWriter out = ctx.outputWriter();
                    PriceList list = priceService.latestPrices();
                    if (list.prices().isEmpty() && list.missing().isEmpty()) {
                        out.println("Nothing to price yet: prices are needed for the assets your accounts hold.");
                        return;
                    }
                    if (!list.prices().isEmpty()) {
                        String format = "%-12s %-6s %20s  %-10s  %s%n";
                        out.printf(format, "Asset", "In", "Price", "Date", "Source");
                        for (PriceView p : list.prices()) {
                            out.printf(format, p.asset(), p.currency(), p.close().stripTrailingZeros().toPlainString(),
                                    DateUtil.formatDate(p.date()), p.source().name().toLowerCase());
                        }
                    }
                    if (!list.missing().isEmpty()) {
                        out.println("No price yet for " + String.join(", ", list.missing())
                                + ". Add them with `price set` or `price import`; `market sync` fetches currency rates.");
                    }
                });
    }

    @Bean
    public Command syncMarket() {
        return Command.builder()
                .name("market sync")
                .description(MARKET_SYNC_COMMAND_DESCRIPTION)
                .help(MARKET_SYNC_COMMAND_HELP)
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .execute(ctx -> {
                    printSync(ctx.outputWriter(), priceService.sync());
                });
    }

    private static void printSync(PrintWriter out, SyncResult result) {
        if (result.pairs().isEmpty()) {
            out.println("Nothing to track yet: prices are synced for the assets your accounts hold"
                    + " (currencies against the base currency, set with `setup`).");
            return;
        }
        for (SyncResult.PairResult pair : result.pairs()) {
            String range = DateUtil.formatDate(pair.from()) + " → " + DateUtil.formatDate(pair.to());
            if (pair.failed()) {
                out.printf("  ✗ %-14s %-12s %s: %s%n", pair.pair(), pair.provider(), range, pair.error());
            } else {
                out.printf("  ✓ %-14s %-12s %s: %d price(s) stored%n", pair.pair(), pair.provider(), range, pair.stored());
            }
        }
        out.printf("%d price(s) stored; %d of %d pair(s) failed.%n",
                result.stored(), result.failures().size(), result.pairs().size());
    }

    private static CommandOption option(char shortName, String longName) {
        return CommandOption.with().shortName(shortName).longName(longName).required(false).type(String.class).build();
    }
}
