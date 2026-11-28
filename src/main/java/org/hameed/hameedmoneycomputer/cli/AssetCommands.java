package org.hameed.hameedmoneycomputer.cli;

import lombok.RequiredArgsConstructor;
import org.hameed.hameedmoneycomputer.market.AssetCategory;
import org.hameed.hameedmoneycomputer.market.AssetCreateDto;
import org.hameed.hameedmoneycomputer.market.AssetFilter;
import org.hameed.hameedmoneycomputer.market.AssetService;
import org.hameed.hameedmoneycomputer.market.AssetView;
import org.hameed.hameedmoneycomputer.shared.ValidationException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.shell.core.command.Command;
import org.springframework.shell.core.command.CommandOption;
import org.springframework.shell.jline.tui.component.flow.ComponentFlow;
import org.springframework.shell.jline.tui.component.flow.SelectItem;

import java.util.List;

import static org.hameed.hameedmoneycomputer.cli.CommandConstants.*;
import static org.hameed.hameedmoneycomputer.cli.CommandsUtil.*;

@Configuration
@RequiredArgsConstructor
public class AssetCommands {

    private final AssetService assetService;
    private final ComponentFlow.Builder componentFlowBuilder;

    @Bean
    public Command getCategories() {
        return Command.builder()
                .name("cat-list")
                .description(CAT_LIST_COMMAND_DESCRIPTION)
                .help(CAT_LIST_COMMAND_HELP)
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .execute(ctx -> {
                    for (AssetCategory category : AssetCategory.values()) {
                        ctx.outputWriter().println(category.getCategory());
                    }
                });
    }

    @Bean
    public Command addAsset() {
        return Command.builder()
                .name("asset add")
                .description(ASSET_ADD_COMMAND_DESCRIPTION)
                .help(ASSET_ADD_COMMAND_HELP)
                .options(option('n', NAME_ARG), option('s', SYMBOL_ARG), option('c', CATEGORY_ARG), option('u', CURRENCY_ARG))
                .exitStatusExceptionMapper(exceptionMapper())
                .availabilityProvider(availabilityProvider())
                .execute(ctx -> {
                    String assetName = argOrOption(ctx, 0, 'n', NAME_ARG);
                    if (assetName == null) throw new ValidationException(ASSET_ADD_NAME_ARG_ERROR);
                    String symbol = argOrOption(ctx, 1, 's', SYMBOL_ARG);
                    if (symbol == null) throw new ValidationException(ASSET_ADD_SYMBOL_ARG_ERROR);
                    String categoryArg = getOptionOrDefault(ctx, 'c', CATEGORY_ARG, null);
                    String currency = getOptionOrDefault(ctx, 'u', CURRENCY_ARG, null);

                    String assetCategory;
                    if (categoryArg != null) {
                        assetCategory = categoryArg;
                    } else {
                        var context = componentFlowBuilder.clone().reset()
                                .withSingleItemSelector("assetCategory")
                                .name("Asset Category: ")
                                .selectItems(List.of(AssetCategory.values()).stream()
                                        .map(cat -> SelectItem.of(cat.getCategory(), cat.getCategory()))
                                        .toList()).and().build().run().getContext();
                        if (!context.containsKey("assetCategory")) {   // no terminal to ask on
                            throw new ValidationException(ASSET_ADD_CATEGORY_ARG_ERROR);
                        }
                        assetCategory = context.get("assetCategory", String.class);
                    }
                    AssetView asset = assetService.createAsset(
                            new AssetCreateDto(assetName, symbol, AssetCategory.fromString(assetCategory), currency));
                    ctx.outputWriter().println("Added " + describe(asset) + ".");
                    if (asset.currency() != null) {
                        ctx.outputWriter().println("Give it prices with `price set " + asset.symbol() + " "
                                + asset.currency() + " <price>` or `price import <file>`.");
                    }
                });
    }

    @Bean
    public Command listAssets() {
        return Command.builder()
                .name("asset list")
                .description(ASSET_LIST_COMMAND_DESCRIPTION)
                .help(ASSET_LIST_COMMAND_HELP)
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .execute(ctx -> {
                    assetService.getAllAssets().forEach(asset ->
                            ctx.outputWriter().println(asset.name() + " (ID: " + asset.id() + ") - Symbol: " + asset.symbol()
                                    + " - Category: " + asset.category() + pricing(asset)));
                });
    }

    @Bean
    public Command findAssets() {
        return Command.builder()
                .name("asset find")
                .description(ASSET_FIND_COMMAND_DESCRIPTION)
                .help(ASSET_FIND_COMMAND_HELP)
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .options(
                        option('c', CATEGORY_ARG),
                        CommandOption.with()
                                .longName(TRADABLE_ARG)
                                .required(false)
                                .type(Boolean.class)
                                .build(),
                        CommandOption.with()
                                .longName(NON_TRADABLE_ARG)
                                .required(false)
                                .type(Boolean.class)
                                .build()
                )
                .execute(ctx -> {
                    String keyword = argOrOption(ctx, 0, 'k', KEYWORD_ARG);
                    String category = getOptionOrDefault(ctx, 'c', CATEGORY_ARG, null);
                    Boolean tradable = null;
                    if (getOptionOrDefault(ctx, (char) 0, TRADABLE_ARG, null) != null) {
                        tradable = true;
                    } else if (getOptionOrDefault(ctx, (char) 0, NON_TRADABLE_ARG, null) != null) {
                        tradable = false;
                    }

                    List<AssetView> results = assetService.findAssets(new AssetFilter(
                            keyword, category == null ? null : AssetCategory.fromString(category), tradable));

                    if (results.isEmpty()) {
                        ctx.outputWriter().println("No assets found matching the given filters.");
                        return;
                    }

                    ctx.outputWriter().printf("%-4s | %-35s | %-10s | %-12s | %s%n", "ID", "Name", "Symbol", "Category", "Priced in");
                    ctx.outputWriter().printf("%-4s-|-%35s-|-%10s-|-%12s-|-%s%n",
                            "----", "-----------------------------------", "----------", "------------", "---------");
                    for (AssetView asset : results) {
                        ctx.outputWriter().printf("%-4d | %-35s | %-10s | %-12s | %s%n",
                                asset.id(),
                                truncate(asset.name(), 35),
                                asset.symbol(),
                                asset.category().getCategory(),
                                asset.currency() == null ? "—" : asset.currency());
                    }
                });
    }

    private static String describe(AssetView asset) {
        return asset.name() + " as " + asset.symbol() + " (" + asset.category().getCategory() + pricing(asset) + ")";
    }

    private static String pricing(AssetView asset) {
        return asset.currency() == null ? "" : ", priced in " + asset.currency();
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }

    private static CommandOption option(char shortName, String longName) {
        var builder = CommandOption.with().longName(longName).required(false).type(String.class);
        if (shortName != 0) {
            builder = builder.shortName(shortName);
        }
        return builder.build();
    }
}
