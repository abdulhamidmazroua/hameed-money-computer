package org.hameed.hameedmoneycomputer.cli;

import lombok.RequiredArgsConstructor;
import org.hameed.hameedmoneycomputer.ingestion.EventType;
import org.hameed.hameedmoneycomputer.ingestion.ImportReview;
import org.hameed.hameedmoneycomputer.ingestion.ImportView;
import org.hameed.hameedmoneycomputer.ingestion.IngestionService;
import org.hameed.hameedmoneycomputer.ingestion.PostResult;
import org.hameed.hameedmoneycomputer.ingestion.UndoResult;
import org.hameed.hameedmoneycomputer.shared.DateUtil;
import org.hameed.hameedmoneycomputer.shared.Money;
import org.hameed.hameedmoneycomputer.shared.ValidationException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.shell.core.command.Command;
import org.springframework.shell.core.command.CommandContext;
import org.springframework.shell.core.command.CommandOption;

import java.io.PrintWriter;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hameed.hameedmoneycomputer.cli.CommandConstants.*;
import static org.hameed.hameedmoneycomputer.cli.CommandsUtil.*;

/** Imports: stage a source's events, review and assign them, post, undo; and the rules that classify them. */
@Configuration
@RequiredArgsConstructor
public class IngestCommands {

    private final IngestionService ingestionService;

    @Bean
    public Command ingestFile() {
        return Command.builder()
                .name("ingest file")
                .description(INGEST_FILE_COMMAND_DESCRIPTION)
                .help(INGEST_FILE_COMMAND_HELP)
                .options(option('f', FILE_ARG), option('a', ACCOUNT_ARG))
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .execute(ctx -> {
                    String file = argOrOption(ctx, 0, 'f', FILE_ARG);
                    if (file == null) throw new ValidationException(INGEST_FILE_FILE_ARG_ERROR);
                    String account = argOrOption(ctx, 1, 'a', ACCOUNT_ARG);
                    if (account == null) throw new ValidationException(INGEST_FILE_ACCOUNT_ARG_ERROR);
                    ImportReview review = ingestionService.stageFile(userPath(file), account);
                    PrintWriter out = ctx.outputWriter();
                    printReview(out, review);
                    long id = review.importRun().id();
                    boolean unresolved = review.importRun().unresolved() > 0;
                    boolean failing = review.checks().stream().anyMatch(c -> !c.ok());
                    out.println("Staged as import #" + id + "; nothing is posted yet. " + (unresolved
                            ? "Give the records marked \"waits\" an account (`ingest assign --id " + id + " --merchant <merchant> --to <account>`), then `ingest post " + id + "`."
                            : failing
                            ? "A balance check disagrees: the file may miss rows, or the ledger has transactions the file doesn't. `ingest discard " + id + "` drops it."
                            : "Post it with `ingest post " + id + "`."));
                });
    }

    @Bean
    public Command ingestList() {
        return Command.builder()
                .name("ingest list")
                .description(INGEST_LIST_COMMAND_DESCRIPTION)
                .help(INGEST_LIST_COMMAND_HELP)
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .execute(ctx -> {
                    List<ImportView> imports = ingestionService.imports();
                    PrintWriter out = ctx.outputWriter();
                    if (imports.isEmpty()) {
                        out.println("No imports yet. Stage one with `ingest file <path> --account <name>`.");
                        return;
                    }
                    out.printf("%-4s  %-8s  %-23s  %-24s  %-28s  %s%n", "ID", "Status", "Dates", "Account", "From", "Records");
                    for (ImportView i : imports) {
                        out.printf("%-4d  %-8s  %-23s  %-24s  %-28s  %d%s%n", i.id(), i.status().name().toLowerCase(),
                                DateUtil.formatDate(i.firstDate()) + " → " + DateUtil.formatDate(i.lastDate()),
                                truncate(i.account(), 24), truncate(i.label(), 28), i.records(),
                                i.unresolved() > 0 ? " (" + i.unresolved() + " need an account)" : "");
                    }
                });
    }

    @Bean
    public Command ingestReview() {
        return Command.builder()
                .name("ingest review")
                .description(INGEST_REVIEW_COMMAND_DESCRIPTION)
                .help(INGEST_REVIEW_COMMAND_HELP)
                .options(option('i', ID_ARG))
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .execute(ctx -> {
                    printReview(ctx.outputWriter(), ingestionService.review(importId(ctx)));
                });
    }

    @Bean
    public Command ingestAssign() {
        return Command.builder()
                .name("ingest assign")
                .description(INGEST_ASSIGN_COMMAND_DESCRIPTION)
                .help(INGEST_ASSIGN_COMMAND_HELP)
                .options(option('i', ID_ARG), option('m', MERCHANT_ARG), option('l', LINE_ARG), option('t', TO_ARG))
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .execute(ctx -> {
                    long id = importId(ctx);
                    String to = getOptionOrDefault(ctx, 't', TO_ARG, null);
                    if (to == null) throw new ValidationException(INGEST_ASSIGN_TO_ARG_ERROR);
                    String lineText = getOptionOrDefault(ctx, 'l', LINE_ARG, null);
                    Integer line = lineText == null ? null : (int) parseId(lineText, LINE_ARG);
                    String merchant = getOptionOrDefault(ctx, 'm', MERCHANT_ARG, null);
                    int n = ingestionService.assign(id, line, merchant, to);
                    ctx.outputWriter().println("Assigned " + n + " record(s) to " + to + ". `ingest review " + id
                            + "` shows the import; once posted, later imports send this merchant there too.");
                });
    }

    @Bean
    public Command ingestPost() {
        return Command.builder()
                .name("ingest post")
                .description(INGEST_POST_COMMAND_DESCRIPTION)
                .help(INGEST_POST_COMMAND_HELP)
                .options(option('i', ID_ARG))
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .execute(ctx -> {
                    printPosted(ctx.outputWriter(), ingestionService.post(importId(ctx)));
                });
    }

    @Bean
    public Command ingestUndo() {
        return Command.builder()
                .name("ingest undo")
                .description(INGEST_UNDO_COMMAND_DESCRIPTION)
                .help(INGEST_UNDO_COMMAND_HELP)
                .options(option('i', ID_ARG))
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .execute(ctx -> {
                    UndoResult r = ingestionService.undo(importId(ctx));
                    ctx.outputWriter().println("Undid import #" + r.importRun().id() + ": reversed " + r.reversed()
                            + " transaction(s)" + (r.released() > 0 ? "; " + r.released()
                            + " stay (entered by hand or confirmed by another import)" : "") + ".");
                });
    }

    @Bean
    public Command ingestDiscard() {
        return Command.builder()
                .name("ingest discard")
                .description(INGEST_DISCARD_COMMAND_DESCRIPTION)
                .help(INGEST_DISCARD_COMMAND_HELP)
                .options(option('i', ID_ARG))
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .execute(ctx -> {
                    long id = importId(ctx);
                    ingestionService.discard(id);
                    ctx.outputWriter().println("Discarded import #" + id + ".");
                });
    }

    @Bean
    public Command addRule() {
        return Command.builder()
                .name("rule add")
                .description(RULE_ADD_COMMAND_DESCRIPTION)
                .help(RULE_ADD_COMMAND_HELP)
                .options(option('p', PATTERN_ARG), option('t', TARGET_ARG))
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .execute(ctx -> {
                    String pattern = argOrOption(ctx, 0, 'p', PATTERN_ARG);
                    if (pattern == null) throw new ValidationException(RULE_ADD_PATTERN_ARG_ERROR);
                    String target = argOrOption(ctx, 1, 't', TARGET_ARG);
                    if (target == null) throw new ValidationException(RULE_ADD_TARGET_ARG_ERROR);
                    ingestionService.addRule(pattern, target);
                    ctx.outputWriter().println("Added rule: '" + pattern + "' → " + target + ".");
                });
    }

    // ─── rendering ──────────────────────────────────────────────────────────────

    private record GroupKey(String merchant, String counter, String how, String action) {}

    private static void printReview(PrintWriter out, ImportReview review) {
        ImportView i = review.importRun();
        out.println("Import #" + i.id() + "  " + i.label() + " → " + i.account() + "  (" + i.status().name().toLowerCase()
                + "; " + i.source() + " v" + i.sourceVersion() + ")");
        out.println("  " + DateUtil.formatDate(i.firstDate()) + " → " + DateUtil.formatDate(i.lastDate()) + " · "
                + i.records() + " record(s) · " + i.duplicates() + " already recorded · " + i.unresolved()
                + " need an account · " + i.balances() + " balance check(s)");
        out.println();

        Map<GroupKey, List<ImportReview.Line>> groups = new LinkedHashMap<>();
        for (ImportReview.Line line : review.lines()) {
            if (line.type() == EventType.BALANCE) continue;
            String merchant = line.merchant().isBlank() ? "(" + line.type().name().toLowerCase() + ")" : line.merchant();
            GroupKey key = new GroupKey(merchant, line.counter() == null ? "?" : line.counter(),
                    how(line), action(line));
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(line);
        }
        NumberFormat nf = amounts();
        out.printf("  %-28s %5s  %22s  %-26s %-10s %s%n", "Merchant", "Rows", "Total", "Other side", "How", "Posting");
        groups.forEach((key, lines) -> {
            Money first = lines.getFirst().delta();
            boolean oneAsset = lines.stream().allMatch(l -> l.delta().asset().equals(first.asset()));
            String total = oneAsset
                    ? nf.format(lines.stream().map(l -> l.delta().amount()).reduce(BigDecimal.ZERO, BigDecimal::add)) + " " + first.asset()
                    : "(mixed)";
            out.printf("  %-28s %5d  %22s  %-26s %-10s %s%n", truncate(key.merchant(), 28), lines.size(), total,
                    truncate(key.counter(), 26), key.how(), key.action());
            out.println("      " + lineList(lines));
        });

        if (!review.checks().isEmpty()) {
            out.println();
            out.println("  Balance checks (after posting):");
            for (ImportReview.Check c : review.checks()) {
                out.printf("    %s line %d  %s on %s: source %s, ledger %s%n", c.ok() ? "✓" : "✗", c.line(), c.account(),
                        DateUtil.formatDate(c.date()), format(nf, c.stated()), format(nf, c.projected()));
            }
        }
        if (!review.totals().isEmpty()) {
            out.println();
            out.println("  Totals in the source:");
            for (ImportReview.Total t : review.totals()) {
                out.printf("    %-28s in %s, out %s, net %s%n", truncate(t.account(), 28), format(nf, t.in()), format(nf, t.out()),
                        format(nf, Money.of(t.in().amount().subtract(t.out().amount()), t.in().asset())));
            }
        }
        for (String warning : review.warnings()) {
            out.println("  ! " + warning);
        }
        out.println();
    }

    /** How the other side was found. */
    private static String how(ImportReview.Line line) {
        return switch (line.resolution()) {
            case COLUMN -> "column";
            case MATCHED -> "match";
            case ROLE -> "role";
            case HISTORY -> "history";
            case RULE -> "rule";
            case ASSIGNED -> "assigned";
            case OWN -> "own";
            case ASSERTION -> "check";
            case UNRESOLVED -> "-";
        };
    }

    private static String lineList(List<ImportReview.Line> lines) {
        int shown = 15;
        String list = String.join(", ", lines.stream().limit(shown).map(l -> String.valueOf(l.line())).toList());
        return (lines.size() == 1 ? "line " : "lines ") + list + (lines.size() > shown ? " … (+" + (lines.size() - shown) + ")" : "");
    }

    private static String action(ImportReview.Line line) {
        if (line.action() == null) {
            return "";
        }
        return switch (line.action()) {
            case POST -> "posts new";
            case CONFIRM -> "confirms " + line.confirms();
            case SKIP -> "skipped (already recorded)";
            case WAIT -> "waits: needs an account";
            case CHECK -> "check";
        };
    }

    private static void printPosted(PrintWriter out, PostResult r) {
        out.println("Posted import #" + r.importRun().id() + ": " + r.posted() + " new transaction(s), " + r.confirmed()
                + " already in the ledger, " + r.skipped() + " skipped as already recorded"
                + (r.fees() > 0 ? ", " + r.fees() + " fee(s)" : "")
                + (r.checks() > 0 ? "; " + r.checks() + " balance check(s) agree" : "") + ".");
    }

    private static String format(NumberFormat nf, Money money) {
        return nf.format(money.amount()) + " " + money.asset();
    }

    private static NumberFormat amounts() {
        NumberFormat nf = twoDecimals();
        nf.setMaximumFractionDigits(10);
        return nf;
    }

    private static long importId(CommandContext ctx) {
        String raw = argOrOption(ctx, 0, 'i', ID_ARG);
        if (raw == null) throw new ValidationException(IMPORT_ID_ARG_ERROR);
        return parseId(raw, "import id");
    }

    private static String truncate(String s, int max) {
        return s == null ? "" : s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    private static CommandOption option(char shortName, String longName) {
        var builder = CommandOption.with().longName(longName).required(false).type(String.class);
        if (shortName != 0) {
            builder = builder.shortName(shortName);
        }
        return builder.build();
    }
}
