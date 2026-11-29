package org.hameed.hameedmoneycomputer.cli;

import lombok.RequiredArgsConstructor;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.hameed.hameedmoneycomputer.ledger.AccountService;
import org.hameed.hameedmoneycomputer.ledger.TransactionCreateDto;
import org.hameed.hameedmoneycomputer.ledger.TransactionFilter;
import org.hameed.hameedmoneycomputer.ledger.TransactionKind;
import org.hameed.hameedmoneycomputer.ledger.TransactionService;
import org.hameed.hameedmoneycomputer.ledger.TransactionView;
import org.hameed.hameedmoneycomputer.shared.DateUtil;
import org.hameed.hameedmoneycomputer.shared.ValidationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.shell.core.command.Command;
import org.springframework.shell.core.command.CommandContext;
import org.springframework.shell.core.command.CommandOption;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import static org.hameed.hameedmoneycomputer.cli.CommandConstants.*;
import static org.hameed.hameedmoneycomputer.cli.CommandsUtil.*;

@Configuration
@RequiredArgsConstructor
public class TransactionCommands {

    private static final String[] CSV_HEADER = {"id", "date", "kind", "description", "from account", "from amount",
            "from asset", "to account", "to amount", "to asset", "fee for", "reversal of", "reversed by",
            "origin", "created at"};
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final TransactionService transactionService;
    private final AccountService accountService;
    private final Clock clock;

    @Value("${hmc.report.output-dir}")
    private String reportOutputDir;

    @Bean
    public Command addTransaction() {
        return Command.builder()
                .name("transaction add")
                .description(TRANSACTION_ADD_COMMAND_DESCRIPTION)
                .help(TRANSACTION_ADD_COMMAND_HELP)
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .options(
                        option('a', AMOUNT_ARG),
                        option('f', FROM_AMOUNT_ARG),
                        option('t', TO_AMOUNT_ARG),
                        option('d', DATE_ARG),
                        option('D', DESCRIPTION_ARG),
                        option('F', FROM_ACCOUNT_ID_ARG),
                        option('T', TO_ACCOUNT_ID_ARG),
                        option('N', FROM_ACCOUNT_NAME_ARG),
                        option('M', TO_ACCOUNT_NAME_ARG),
                        option('e', FEE_ARG),
                        option('E', FEE_ACCOUNT_ARG))
                .execute(ctx -> {
                    String dateArg = getOptionOrDefault(ctx, 'd', DATE_ARG, null);
                    LocalDate date = dateArg == null ? LocalDate.now(clock) : DateUtil.parseUserDate(dateArg);

                    var args = ctx.parsedInput().arguments();

                    // Resolve from-account: positional (auto-detect ID/name), or --from-account-id/--from-account-name
                    String fromAccountId;
                    if (!args.isEmpty()) {
                        fromAccountId = accountId(args.get(0).value());
                    } else {
                        fromAccountId = getOptionOrDefault(ctx, 'F', FROM_ACCOUNT_ID_ARG, null);
                        String fromAccountName = getOptionOrDefault(ctx, 'N', FROM_ACCOUNT_NAME_ARG, null);
                        if (fromAccountId == null && fromAccountName != null) {
                            fromAccountId = String.valueOf(accountService.getAccountByName(fromAccountName).id());
                        }
                    }

                    // Resolve to-account: positional (auto-detect ID/name), or --to-account-id/--to-account-name
                    String toAccountId;
                    if (args.size() > 1) {
                        toAccountId = accountId(args.get(1).value());
                    } else {
                        toAccountId = getOptionOrDefault(ctx, 'T', TO_ACCOUNT_ID_ARG, null);
                        String toAccountName = getOptionOrDefault(ctx, 'M', TO_ACCOUNT_NAME_ARG, null);
                        if (toAccountId == null && toAccountName != null) {
                            toAccountId = String.valueOf(accountService.getAccountByName(toAccountName).id());
                        }
                    }

                    if (fromAccountId == null) {
                        throw new ValidationException(TRANSACTION_ADD_FROM_ACCOUNT_ARG_ERROR);
                    }
                    if (toAccountId == null) {
                        throw new ValidationException(TRANSACTION_ADD_TO_ACCOUNT_ARG_ERROR);
                    }
                    String description = getOptionOrDefault(ctx, 'D', DESCRIPTION_ARG, null);
                    String fee = getOptionOrDefault(ctx, 'e', FEE_ARG, null);
                    String feeAccount = getOptionOrDefault(ctx, 'E', FEE_ACCOUNT_ARG, null);

                    // Resolve amount: positional arg 2, or --amount, or --from-amount/--to-amount
                    String fromAmount;
                    String toAmount;
                    if (args.size() > 2) {
                        fromAmount = args.get(2).value();
                        toAmount = fromAmount;
                    } else {
                        String amount = getOptionOrDefault(ctx, 'a', AMOUNT_ARG, null);
                        if (amount != null) {
                            fromAmount = amount;
                            toAmount = amount;
                        } else {
                            fromAmount = getOptionOrError(ctx, 'f', FROM_AMOUNT_ARG, TRANSACTION_ADD_AMOUNT_ARG_ERROR);
                            toAmount = getOptionOrError(ctx, 't', TO_AMOUNT_ARG, TRANSACTION_ADD_TO_AMOUNT_ARG_ERROR);
                        }
                    }

                    List<TransactionView> posted = transactionService.createTransaction(new TransactionCreateDto(
                            description,
                            parseId(fromAccountId, FROM_ACCOUNT_ID_ARG),
                            parseId(toAccountId, TO_ACCOUNT_ID_ARG),
                            parseAmount(fromAmount, FROM_AMOUNT_ARG),
                            parseAmount(toAmount, TO_AMOUNT_ARG),
                            date,
                            fee == null ? null : parseAmount(fee, FEE_ARG),
                            feeAccount == null ? null : parseId(accountId(feeAccount), FEE_ACCOUNT_ARG)));
                    for (TransactionView t : posted) {
                        ctx.outputWriter().println("Recorded " + summary(t));
                    }
                });
    }

    @Bean
    public Command reverseTransaction() {
        return Command.builder()
                .name("transaction reverse")
                .description(TRANSACTION_REVERSE_COMMAND_DESCRIPTION)
                .help(TRANSACTION_REVERSE_COMMAND_HELP)
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .options(option('i', ID_ARG))
                .execute(ctx -> {
                    String id = argOrOption(ctx, 0, 'i', ID_ARG);
                    if (id == null) throw new ValidationException(TRANSACTION_REVERSE_ID_ARG_ERROR);
                    for (TransactionView t : transactionService.reverse(parseId(id, ID_ARG))) {
                        ctx.outputWriter().println("Recorded " + summary(t));
                    }
                });
    }

    @Bean
    public Command listTransactions() {
        return Command.builder()
                .name("transaction list")
                .description(TRANSACTION_LIST_COMMAND_DESCRIPTION)
                .help(TRANSACTION_LIST_COMMAND_HELP)
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .options(filterOptions().toArray(CommandOption[]::new))
                .execute(ctx -> {
                    printTransactions(ctx.outputWriter(),
                            transactionService.getTransactions(filter(ctx, null, null, null, null)));
                });
    }

    @Bean
    public Command findTransactions() {
        List<CommandOption> options = new ArrayList<>(filterOptions());
        options.add(option('a', ACCOUNT_ID_ARG));
        options.add(option((char) 0, MIN_AMOUNT_ARG));
        options.add(option((char) 0, MAX_AMOUNT_ARG));
        return Command.builder()
                .name("transaction find")
                .description(TRANSACTION_FIND_COMMAND_DESCRIPTION)
                .help(TRANSACTION_FIND_COMMAND_HELP)
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .options(options.toArray(CommandOption[]::new))
                .execute(ctx -> {
                    String keyword = argOrOption(ctx, 0, 'k', KEYWORD_ARG);
                    String accountId = getOptionOrDefault(ctx, 'a', ACCOUNT_ID_ARG, null);
                    String minAmount = getOptionOrDefault(ctx, (char) 0, MIN_AMOUNT_ARG, null);
                    String maxAmount = getOptionOrDefault(ctx, (char) 0, MAX_AMOUNT_ARG, null);
                    printTransactions(ctx.outputWriter(), transactionService.getTransactions(filter(ctx, keyword,
                            minAmount == null ? null : parseAmount(minAmount, MIN_AMOUNT_ARG),
                            maxAmount == null ? null : parseAmount(maxAmount, MAX_AMOUNT_ARG),
                            optionalId(accountId, ACCOUNT_ID_ARG))));
                });
    }

    @Bean
    public Command generateTransactionReport() {
        return Command.builder()
                .name("transaction report")
                .description(TRANSACTION_REPORT_COMMAND_DESCRIPTION)
                .help(TRANSACTION_REPORT_COMMAND_HELP)
                .availabilityProvider(availabilityProvider())
                .exitStatusExceptionMapper(exceptionMapper())
                .options(filterOptions().toArray(CommandOption[]::new))
                .execute(ctx -> {
                    List<TransactionView> transactions = transactionService.getTransactions(filter(ctx, null, null, null, null));
                    Path path = writeCsv(transactions);
                    ctx.outputWriter().println("Wrote " + transactions.size() + " transaction(s) to " + path);
                });
    }

    private static List<CommandOption> filterOptions() {
        return List.of(
                option('K', KIND_ARG),
                option('f', FROM_ACCOUNT_ID_ARG),
                option('t', TO_ACCOUNT_ID_ARG),
                option('s', START_DATE_ARG),
                option('e', END_DATE_ARG));
    }

    private static TransactionFilter filter(CommandContext ctx, String keyword, BigDecimal min, BigDecimal max, Long involved) {
        String kind = getOptionOrDefault(ctx, 'K', KIND_ARG, null);
        return new TransactionFilter(
                kind == null ? null : TransactionKind.fromString(kind),
                optionalId(getOptionOrDefault(ctx, 'f', FROM_ACCOUNT_ID_ARG, null), FROM_ACCOUNT_ID_ARG),
                optionalId(getOptionOrDefault(ctx, 't', TO_ACCOUNT_ID_ARG, null), TO_ACCOUNT_ID_ARG),
                optionalDate(getOptionOrDefault(ctx, 's', START_DATE_ARG, null)),
                optionalDate(getOptionOrDefault(ctx, 'e', END_DATE_ARG, null)),
                keyword, min, max, involved);
    }

    private static void printTransactions(PrintWriter out, List<TransactionView> transactions) {
        if (transactions.isEmpty()) {
            out.println("No transactions found.");
            return;
        }
        String format = "%-5s | %-10s | %-10s | %-46s | %-18s | %-18s | %s%n";
        out.printf(format, "ID", "Date", "Kind", "From Account -> To Account", "From Amount", "To Amount", "Description");
        for (TransactionView t : transactions) {
            String accountPair = t.from().accountName() + " -> " + t.to().accountName();
            out.printf(format,
                    t.id(),
                    DateUtil.formatDate(t.date()),
                    t.kind().name().toLowerCase(),
                    accountPair.length() > 46 ? accountPair.substring(0, 43) + "..." : accountPair,
                    t.from().amount(),
                    t.to().amount(),
                    t.description() + links(t));
        }
    }

    private static String summary(TransactionView t) {
        String amounts = t.from().amount().equals(t.to().amount())
                ? t.from().amount().toString()
                : t.from().amount() + " -> " + t.to().amount();
        return "#" + t.id() + " " + t.kind().name().toLowerCase() + " on " + DateUtil.formatDate(t.date()) + ": "
                + t.from().accountName() + " -> " + t.to().accountName() + ", " + amounts + links(t);
    }

    private static String links(TransactionView t) {
        StringBuilder s = new StringBuilder();
        if (t.feeForId() != null) s.append(" [fee for #").append(t.feeForId()).append(']');
        if (t.reversalOfId() != null) s.append(" [reverses #").append(t.reversalOfId()).append(']');
        if (t.reversedById() != null) s.append(" [reversed by #").append(t.reversedById()).append(']');
        return s.toString();
    }

    /** Writes the transactions as CSV to a new timestamped file under {@code hmc.report.output-dir}. */
    private Path writeCsv(List<TransactionView> transactions) {
        Path path = Path.of(reportOutputDir)
                .resolve("transaction_report-" + LocalDateTime.now(clock).format(FILE_STAMP) + ".csv");
        CSVFormat format = CSVFormat.DEFAULT.builder().setHeader(CSV_HEADER).setRecordSeparator('\n').build();
        try {
            Files.createDirectories(path.getParent());
            try (BufferedWriter writer = Files.newBufferedWriter(path);
                 CSVPrinter csv = new CSVPrinter(writer, format)) {
                for (TransactionView t : transactions) {
                    csv.printRecord(
                            t.id(),
                            t.date().toString(),
                            t.kind().name(),
                            t.description(),
                            t.from().accountName(),
                            t.from().amount().amount().toPlainString(),
                            t.from().amount().asset(),
                            t.to().accountName(),
                            t.to().amount().amount().toPlainString(),
                            t.to().amount().asset(),
                            t.feeForId() == null ? "" : t.feeForId(),
                            t.reversalOfId() == null ? "" : t.reversalOfId(),
                            t.reversedById() == null ? "" : t.reversedById(),
                            t.origin() == null ? "" : t.origin().name().toLowerCase(),
                            t.createdAt() == null ? "" : t.createdAt().toString());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write transaction report to " + path + ": " + e.getMessage(), e);
        }
        return path;
    }

    /** An account given as an ID or a name. */
    private String accountId(String raw) {
        return raw.matches("\\d+") ? raw : String.valueOf(accountService.getAccountByName(raw).id());
    }

    private static Long optionalId(String raw, String label) {
        return raw == null || raw.isBlank() ? null : parseId(raw, label);
    }

    private static CommandOption option(char shortName, String longName) {
        var builder = CommandOption.with().longName(longName).required(false).type(String.class);
        if (shortName != 0) {
            builder = builder.shortName(shortName);
        }
        return builder.build();
    }
}
