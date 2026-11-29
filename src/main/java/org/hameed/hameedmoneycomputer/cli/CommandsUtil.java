package org.hameed.hameedmoneycomputer.cli;

import org.hameed.hameedmoneycomputer.ledger.AccountView;
import org.hameed.hameedmoneycomputer.shared.HmcException;
import org.hameed.hameedmoneycomputer.shared.ValidationException;
import org.springframework.shell.core.command.CommandContext;
import org.springframework.shell.core.command.CommandOption;
import org.springframework.shell.core.command.ExitStatus;
import org.springframework.shell.core.command.availability.Availability;
import org.springframework.shell.core.command.availability.AvailabilityProvider;
import org.springframework.shell.core.command.exit.ExitStatusExceptionMapper;

import java.io.OutputStream;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

public final class CommandsUtil {

    private CommandsUtil() {
    }

    public static String guidelines() {
        return """
                
                  \033[33mThe financial data pipeline:\033[0m
                
                  \033[32m0.\033[0m \033[37mSetup\033[0m  \u2014  run once: choose your base currency
                     \033[2m\u2022\033[0m \033[37msetup --currency <CUR>\033[0m   \u2014  any ISO 4217 code; creates starter accounts in it
                     Every ISO 4217 currency is preloaded. Run  \033[37maccount list\033[0m  to see the tree.
                
                  \033[32m1.\033[0m \033[37mAssets\033[0m  \u2014  what you can hold (currencies are preloaded)
                     \033[2m\u2022\033[0m \033[37masset add "Apple Inc." AAPL --category stock --currency USD\033[0m
                     \033[90m        a stock, ETF, fund, crypto, commodity or property, priced in a currency\033[0m
                     \033[2m\u2022\033[0m \033[37masset find --category stock\033[0m  \u2014  list your assets
                
                  \033[32m2.\033[0m \033[37mPrices\033[0m  \u2014  you set or import them; only currency rates are fetched
                     \033[2m\u2022\033[0m \033[37mprice set <ASSET> <CUR> 1.25 [--date <d>]\033[0m  \u2014  a price by hand
                     \033[2m\u2022\033[0m \033[37mprice import prices.csv\033[0m  \u2014  many at once (date,asset,currency,price)
                     \033[2m\u2022\033[0m \033[37mprice list\033[0m  \u2014  newest price of everything you hold, and what has none
                     \033[2m\u2022\033[0m \033[37mmarket sync\033[0m  \u2014  fetch missing currency rates (reports do it too)
                
                  \033[32m3.\033[0m \033[37mAccounts\033[0m  \u2014  build the tree (folders \u2192 leaf accounts with assets)
                     \033[2m\u2022\033[0m \033[37maccount create\033[0m           \u2014  interactive: pick type, asset, parent
                     \033[2m\u2022\033[0m \033[37maccount init --name "Wallet" --asset <CUR> --balance 1000\033[0m
                     \033[90m        one-shot: create account + post opening balance\033[0m
                     \033[2m\u2022\033[0m \033[37maccount list\033[0m             \u2014  view the tree
                     \033[2m\u2022\033[0m \033[37maccount delete <id>\033[0m      \u2014  remove an account
                
                  \033[32m4.\033[0m \033[37mTransactions\033[0m  \u2014  record money movement between accounts
                     \033[2m\u2022\033[0m \033[37mtransaction add <from> <to> 50 -D "Lunch" [--fee 1.5]\033[0m
                     \033[90m        the kind (income, expense, transfer, exchange) follows from the accounts\033[0m
                     \033[2m\u2022\033[0m \033[37mtransaction reverse <id>\033[0m  \u2014  cancel a transaction (posted ones are never edited)
                     \033[2m\u2022\033[0m \033[37mtransaction list\033[0m         \u2014  view all transactions
                
                  \033[32m5.\033[0m \033[37mImports\033[0m  \u2014  a bank's or broker's events: staged, checked, then posted
                     \033[2m\u2022\033[0m \033[37mingest file nov.csv --account "<CUR>:Bank"\033[0m  \u2014  stage a canonical CSV (nothing posted yet)
                     \033[2m\u2022\033[0m \033[37mingest review <id>\033[0m       \u2014  what posting will do, by merchant
                     \033[2m\u2022\033[0m \033[37mingest assign <id> --merchant <m> --to <account>\033[0m  \u2014  give records an account
                     \033[2m\u2022\033[0m \033[37mingest post <id>\033[0m         \u2014  post it;  \033[37mingest undo <id>\033[0m,  \033[37mingest discard <id>\033[0m
                     \033[2m\u2022\033[0m \033[37mrule add <regex> <account>\033[0m  \u2014  send matching records to an account
                
                  \033[32m6.\033[0m \033[37mReports & Audit\033[0m  \u2014  understand your financial picture
                     \033[2m\u2022\033[0m \033[37mreport nw [<CUR>] [--date <d>]\033[0m  \u2014  net worth on a day (default: today, base currency)
                     \033[2m\u2022\033[0m \033[37mreport income last-month\033[0m \u2014  net income by source (default: this month)
                     \033[2m\u2022\033[0m \033[37mreport data-integrity\033[0m   \u2014  check ledger integrity (debits vs credits)
                     \033[2m\u2022\033[0m \033[37maudit account <id>\033[0m      \u2014  verify a specific account's balance
                     \033[2m\u2022\033[0m \033[37maudit trail\033[0m             \u2014  full ledger audit
                
                  \033[32m7.\033[0m \033[37mAdjustments\033[0m  \u2014  correct opening balances & reconcile
                     \033[2m\u2022\033[0m \033[37mhmc init --account "<CUR>:Wallet" --balance 5000 [--date <d>]\033[0m
                     \033[2m\u2022\033[0m \033[37mhmc reconcile --account "<CUR>:Wallet" --actual 4990 [--date <d>]\033[0m
                
                  \033[33mTip:\033[0m account names are auto-prefixed with their asset symbol.
                       Type  \033[37mhelp\033[0m  for all commands,  \033[37mhelp <command>\033[0m  for details.
                       Imports read the canonical CSV:  \033[37mhelp ingest file\033[0m  shows its columns.
                """;
    }

    public static String manual() {
        return """
            \033[36m\u2554\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2555
            \033[36m\u2551              Hameed Money Computer \u2014 System Manual            \u2551
            \033[36m\u255A\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u255D\033[0m

            \033[33mOVERVIEW\033[0m
            \033[37mHameed Money Computer (HMC)\033[0m is a private, double-entry personal finance engine.
            It uses \033[37mdouble-entry accounting\033[0m: every transaction moves money from one account
            to another. Balances are \033[37mnever stored\033[0m \u2014 they are computed from the transaction log
            on demand. This guarantees that the ledger is always internally consistent.

            Architecture:
              \033[2m\u2022\033[0m \033[37mSpring Boot 4 + Spring Shell 4\033[0m \u2014 CLI framework
              \033[2m\u2022\033[0m \033[37mSQLite\033[0m via JDBC \u2014 single-file database at \033[2m~/.hmc/hmc.db\033[0m
              \033[2m\u2022\033[0m \033[37mGraalVM 25\033[0m native binary \u2014 fast startup, no JVM overhead


            \033[33mCONFIGURATION\033[0m
            The config file lives at \033[2m~/.hmc/config.json\033[0m and is created automatically on
            first launch. Full example:

              {
                "baseCurrency": "<CUR>",
                "timezone": "<Area>/<City>",
                "market": {
                  "offline": false,
                  "fx": "frankfurter",
                  "staleAfterDays": 31
                },
                "ingestion": {
                  "matchDays": 3
                }
              }
              }

            \033[37mbaseCurrency\033[0m is written by \033[37msetup\033[0m; it is the default for reports and the pivot
            for currency rates. \033[37mtimezone\033[0m is optional (an IANA zone id); without it HMC uses the
            system timezone. \033[37mmarket.fx\033[0m picks the source of currency rates (public, no API key),
            the only data HMC fetches. \033[37mstaleAfterDays\033[0m: reports flag older prices.
            \033[37m"offline": true\033[0m stops fetching, leaving stored prices.

            \033[37mingestion.matchDays\033[0m: an imported record confirms a transaction already in the
            ledger when they are at most this many days apart (default 3).


            \033[33mASSETS\033[0m
            An \033[37mAsset\033[0m is anything you can hold a balance in: a currency, a stock, a crypto token,
            a commodity, or a metal. Assets belong to categories:

              Category    Purpose
              \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500    \u2500\u2500\u2500\u2500\u2500\u2500\u2500
              CASH        Fiat currencies (ISO 4217 codes)
              STOCK       Equities
              ETF         Exchange-traded funds
              FUND        Mutual funds
              CRYPTO      Cryptocurrencies
              COMMODITY   Commodities and precious metals
              PROPERTY    Real estate and other physical holdings

            Every asset other than a currency is priced in a currency of its own (a NYSE stock
            in USD, for example). Nothing is looked up: an asset is what you describe.

            Commands:
              \033[37mcat-list\033[0m              \u2014  list all available categories
              \033[37masset add\033[0m             \u2014  add an asset (--category, --currency)
              \033[37masset list\033[0m            \u2014  list all your assets

            On first launch, the system seeds every active ISO 4217 currency automatically
            (list them with \033[37masset find --category cash\033[0m). Then run \033[37msetup --currency <CUR>\033[0m
            to pick your base currency and create a starter account tree in it.


            \033[33mACCOUNTS\033[0m
            Accounts form a \033[37mhierarchical tree\033[0m. Folders group leaf accounts; only leaf
            accounts hold an asset and appear in transactions.

            Account types:

              Type        Use case                               Example
              \u2500\u2500\u2500\u2500        \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500                               \u2500\u2500\u2500\u2500\u2500\u2500\u2500
              ASSET       What you own (internal)                Wallet, Bank, Stocks
              LIABILITY   What you owe (internal)                Credit Card, Loan
              INCOME      Where money comes from                  Salary, Dividends
              EXPENSE     Where money goes                        Groceries, Rent
              SYSTEM      Plumbing (opening balances, fixes)     \u2014

            Rules:
              \033[2m\u2022\033[0m ASSET and LIABILITY are \033[37minternal\033[0m accounts \u2014 they represent things you own or owe
              \033[2m\u2022\033[0m INCOME and EXPENSE are \033[37mexternal\033[0m accounts \u2014 money flows between internal and external
              \033[2m\u2022\033[0m Transfers between two external accounts are not allowed

            Naming convention: account names are auto-prefixed with their asset symbol
            (e.g., \033[2m<CUR>:Wallet\033[0m, \033[2m<CUR>:Groceries\033[0m).

            Commands:
              \033[37maccount create\033[0m         \u2014  interactive account creation (type, asset, parent)
              \033[37maccount init\033[0m           \u2014  one-shot: create + opening balance
              \033[37maccount list\033[0m           \u2014  view the tree
              \033[37maccount find\033[0m           \u2014  search accounts by name
              \033[37maccount delete\033[0m         \u2014  remove an account


            \033[33mBALANCE DERIVATION\033[0m
            Balances are computed from the transaction log:

              ASSET       \u2211to \u2212 \u2211from
              LIABILITY   \u2211from \u2212 \u2211to
              INCOME      \u2211from \u2212 \u2211to
              EXPENSE     \u2211to \u2212 \u2211from
              SYSTEM      \u2211from \u2212 \u2211to

            A positive balance on an ASSET means you have money; on a LIABILITY it means
            you owe money. An expense with a positive balance means you have spent money.


            \033[33mPRICES & MULTI-CURRENCY\033[0m
            Every asset is priced in a currency, and every currency in the base currency.
            A price comes from:

              \033[2m\u2022\033[0m you: \033[37mprice set\033[0m, or \033[37mprice import\033[0m for a file (e.g. from a statement)
              \033[2m\u2022\033[0m currency rates: the only data HMC fetches (Frankfurter)

            The newest price wins; on the same day a price you set or import beats a fetched
            one. Transactions never set prices. \033[37mmarket sync\033[0m fetches the missing days of each currency
            in use; it is safe to repeat, and reports run it on their own.

            Conversions use the latest price \033[37mon or before\033[0m the report date, along a fixed route:
            asset \u2192 its currency \u2192 base currency \u2192 target. Reports show the price date of
            foreign lines and mark prices older than \033[37mmarket.staleAfterDays\033[0m with \033[37m*\033[0m. A line without
            any price is shown as n/a and left out of the totals, with a note saying which is missing.

            Commands:
              \033[37mprice set <ASSET> <CUR> <price>\033[0m     \u2014  a price by hand (--date, default today)
              \033[37mprice import <file>\033[0m                 \u2014  prices from a CSV: date,asset,currency,price
              \033[37mprice get <ASSET> <CUR>\033[0m             \u2014  value on a day (--date)
              \033[37mprice list\033[0m                          \u2014  newest price of everything you hold
              \033[37mmarket sync\033[0m                         \u2014  fetch missing currency rates


            \033[33mIMPORTS\033[0m
            Imports bring what a source reports \u2014 a bank file, a broker statement \u2014 into the ledger.
            Every source becomes the same canonical events, and every import goes the same way:

              ingest file \u2192 ingest review \u2192 ingest assign \u2192 ingest post      (ingest undo, ingest discard)

            The canonical CSV has one event per row; the columns may come in any order:

              date,type,asset,quantity,amount,currency,fee,reference,description,counter_account
              2025-11-03,cash,,,-45.10,USD,,,CARREFOUR 4471,
              2025-11-05,cash,,,3000,USD,,,ACME PAYROLL,USD:Salary
              2025-12-02,buy,AAPL,10,-1500,USD,1.00,T-1,BOT 10 AAPL,
              2025-11-30,balance,,,3442.90,USD,,,Closing balance,

              \033[2m\u2022\033[0m \033[37mamount\033[0m and \033[37mquantity\033[0m are signed from the source's side: negative = out
              \033[2m\u2022\033[0m \033[37mfee\033[0m is extra, never inside amount; it is posted as its own expense (<CUR>:Fees)
              \033[2m\u2022\033[0m types: cash, dividend, interest, tax, fee, transfer_in, transfer_out (one side is
                the source's account); buy, sell, fx (both sides are); balance (a check: posts nothing)
              \033[2m\u2022\033[0m \033[37mreference\033[0m identifies a row; without one, the row's content does
              \033[2m\u2022\033[0m \033[37mcounter_account\033[0m names the other side, when the source knows it

            \033[37m--account\033[0m is the account the source reports on: a leaf, or the folder of an
            institution's accounts (each row then goes to the leaf holding its asset or currency).

              \033[2m$\033[0m hmc ingest file ~/Downloads/nov.csv --account "<CUR>:Bank"

            Every row is validated first: one bad row imports nothing, and every bad row is listed
            by line. The import is then pending; nothing is in the ledger yet.

            The other side of each movement is found in this order:
              1. the file's \033[37mcounter_account\033[0m
              2. a \033[37mtransaction already in the ledger\033[0m that the record confirms: same account,
                 direction and amount, at most \033[37mingestion.matchDays\033[0m days apart. A transfer from
                 your bank to your broker is one transaction: the first import posts it, the
                 other confirms it
              3. the type's account: <CUR>:Dividends, <CUR>:Interest, <CUR>:Taxes, <CUR>:Fees
              4. your \033[37mhistory\033[0m: where you sent the same merchant before
              5. the \033[37mrules\033[0m (\033[37mrule add\033[0m)
            What is still unknown waits for you:

              \033[2m$\033[0m hmc ingest review 1
              \033[2m$\033[0m hmc ingest assign 1 --merchant carrefour --to "<CUR>:Groceries"
              \033[2m$\033[0m hmc ingest assign 1 --line 3 --to "<CUR>:Dining"
              \033[2m$\033[0m hmc ingest post 1

            Posting is refused while a record waits or a balance check disagrees. A balance row
            states what the account held at the end of its day (for a liability, what you owe).
            Each record counts on the source's own date, so a check finds missing or doubled rows,
            not a transfer the other side received a day later.

            Rows an earlier import recorded are skipped, so overlapping files are safe; the same
            file twice is refused. \033[37mingest undo\033[0m reverses what only that import posted:
            transactions you entered, or that another import confirms, stay. \033[37mingest discard\033[0m
            drops a pending import.

            \033[37mRules\033[0m send records whose description or merchant matches a regular expression
            (case-insensitive) to an account, after the counter_account, matches, roles and history:

              \033[2m$\033[0m hmc rule add "uber|careem" "<CUR>:Transport"


            \033[33mDIRECT TRANSACTIONS\033[0m
            For one-off entries that are not from an import:

              \033[2m$\033[0m hmc transaction add -F 2 -T 5 -a 50.00 -D "Lunch"
              \033[2m$\033[0m hmc transaction add <CUR>:Bank USD:Broker -f 5000 -t 100 -D "Exchange" --fee 25
              \033[2m$\033[0m hmc transaction list --kind expense
              \033[2m$\033[0m hmc transaction reverse 42
              \033[2m$\033[0m hmc transaction report

            Each transaction has a \033[37mkind\033[0m derived from its accounts: income, expense, transfer
            (same asset), exchange (different assets) or adjustment (system). Both sides must be
            equal when the asset is the same. A \033[37mfee\033[0m is its own expense transaction, linked to
            the main one and paid by the asset/liability side (default account: <CUR>:Fees).
            Posted transactions are never edited: \033[37mtransaction reverse\033[0m books the mirror image on
            the original date (fees included), then you record the correct one.


            \033[33mREPORTS & AUDIT\033[0m
              \033[37mreport nw [<CUR>] [--date <d>]\033[0m
                                      \u2014  net worth on a day (default: today, base currency)
              \033[37mreport income [<cur>] [<period>]\033[0m
                                      \u2014  net income by source; periods: this-month (default),
                                         last-month, this-year, last-year, all; or -s/-e dates
              \033[37mreport data-integrity\033[0m   \u2014  verify debits = credits across the ledger
              \033[37maudit account Cash\033[0m      \u2014  verify a single account's computed balance
              \033[37maudit trail\033[0m             \u2014  full transaction trail with running totals


            \033[33mADJUSTMENTS\033[0m
              \033[37mhmc init\033[0m               \u2014  post an opening balance (--date, default today)
              \033[37mhmc reconcile\033[0m          \u2014  bring the balance on a day to the actual amount (--date)

            Both post adjustments against the asset's SYSTEM accounts. They count in net worth,
            but never as income or expenses.


            \033[33mBACKUP\033[0m
              \033[2m$\033[0m hmc db backup                    \u2014  saves to ~/hmc/backups/
              \033[2m$\033[0m hmc db backup --output /path     \u2014  custom output directory

            The database is a single file at \033[2m~/.hmc/hmc.db\033[0m. `hmc db backup` creates
            it to a timestamped SQL file you can restore with sqlite3.


            \033[33mGETTING HELP\033[0m
              \033[37mhelp\033[0m                   \u2014  list every command
              \033[37mhelp <command>\033[0m         \u2014  detailed help for a specific command
              \033[37minfo\033[0m                   \u2014  this manual

            \033[33mTip:\033[0m account names are auto-prefixed with their asset symbol.
                 Type  \033[37mhelp\033[0m  for all commands,  \033[37mhelp <command>\033[0m  for details.
                 Imports read the canonical CSV:  \033[37mhelp ingest file\033[0m  shows its columns.
            """;
    }

    /** Prints the subtree under {@code parentId} (null = roots) of {@code accounts}. */
    public static void printAccountTree(PrintWriter out, List<AccountView> accounts, Long parentId, int level) {
        String indent = "  ".repeat(level);
        String treeConnector = level == 0 ? "" : "\u2514\u2500 ";
        accounts.stream()
                .filter(account -> Objects.equals(account.parentId(), parentId))
                .forEach(account -> {
                    String assetLabel = account.folder()
                            ? "(folder)"
                            : account.assetName() + " (" + account.assetSymbol() + ")";
                    String line = indent + treeConnector +
                            "\u001B[1m\u001B[37m" + account.name() + "\u001B[0m " +
                            "\u001B[2m\u001B[33m(ID: " + account.id() + ")\u001B[0m " +
                            "\u001B[95mAsset: " + assetLabel + "\u001B[0m";
                    out.println(line);
                    printAccountTree(out, accounts, account.id(), level + 1);
                });
    }

    public static CommandOption getOption(CommandContext ctx, char shortName, String longName) {
        CommandOption option = ctx.getOptionByLongName(longName);
        return option != null ? option : ctx.getOptionByShortName(shortName);
    }

    public static String getOptionOrDefault(CommandContext ctx, char shortName, String longName, String defaultVal) {
        CommandOption option = getOption(ctx, shortName, longName);
        return isOptionValid(option) ? option.value() : defaultVal;
    }

    public static String getOptionOrError(CommandContext ctx, char shortName, String longName, String errorMessage) {
        CommandOption option = getOption(ctx, shortName, longName);
        if (isOptionValid(option)) {
            return option.value();
        }
        throw new ValidationException(errorMessage);
    }

    public static boolean isOptionValid(CommandOption option) {
        return option != null && option.value() != null && !option.value().isBlank();
    }

    public static String argOrOption(CommandContext ctx, int argIndex, char shortName, String longName) {
        var args = ctx.parsedInput().arguments();
        if (argIndex < args.size()) {
            return args.get(argIndex).value();
        }
        return getOptionOrDefault(ctx, shortName, longName, null);
    }

    public static String argOrOption(CommandContext ctx, int argIndex, char shortName, String longName, String defaultVal) {
        var args = ctx.parsedInput().arguments();
        if (argIndex < args.size()) {
            return args.get(argIndex).value();
        }
        return getOptionOrDefault(ctx, shortName, longName, defaultVal);
    }

    /** Parses an amount typed by the user. Only plain decimals are accepted (no grouping separators). */
    public static BigDecimal parseAmount(String raw, String label) {
        if (raw == null || raw.isBlank()) {
            throw new ValidationException("Missing " + label + ". Expected a number such as 1250.50");
        }
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException e) {
            throw new ValidationException("Invalid " + label + " '" + raw.trim() + "'. Expected a number such as 1250.50");
        }
    }

    /** A file path typed by the user; a leading {@code ~} is the home directory. */
    public static java.nio.file.Path userPath(String raw) {
        String path = raw.strip();
        if (path.equals("~") || path.startsWith("~/")) {
            path = System.getProperty("user.home") + path.substring(1);
        }
        return java.nio.file.Path.of(path);
    }

    /** A date typed by the user, or null when none was given. */
    public static java.time.LocalDate optionalDate(String raw) {
        return raw == null || raw.isBlank() ? null : org.hameed.hameedmoneycomputer.shared.DateUtil.parseUserDate(raw);
    }

    /** Two decimals with grouping, for report-style output. */
    public static java.text.NumberFormat twoDecimals() {
        java.text.NumberFormat nf = java.text.NumberFormat.getNumberInstance();
        nf.setMinimumFractionDigits(2);
        nf.setMaximumFractionDigits(2);
        return nf;
    }

    public static long parseId(String raw, String label) {
        if (raw == null || raw.isBlank()) {
            throw new ValidationException("Missing " + label);
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            throw new ValidationException("Invalid " + label + " '" + raw.trim() + "'. Expected a numeric ID");
        }
    }

    public static void pagedOutput(String content) {
        String pager = System.getenv("PAGER");
        if (pager == null || pager.isBlank()) {
            if (available("less")) pager = "less -R";
            else if (available("more")) pager = "more";
        }
        if (pager != null) {
            try {
                ProcessBuilder pb = new ProcessBuilder(pager.split(" "));
                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                Process process = pb.start();
                try (OutputStream os = process.getOutputStream()) {
                    os.write(content.getBytes());
                    os.flush();
                }
                process.waitFor();
                return;
            } catch (Exception ignored) {
            }
        }
        System.out.print(content);
    }

    private static boolean available(String cmd) {
        try {
            new ProcessBuilder("which", cmd).start().waitFor();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static ExitStatusExceptionMapper exceptionMapper() {
        return exception -> {
            if (exception instanceof HmcException
                    || exception instanceof IllegalArgumentException
                    || exception instanceof IllegalStateException) {
                return new ExitStatus(1, exception.getMessage());
            }
            return new ExitStatus(2, "An unexpected error occurred: " + exception.getMessage());
        };
    }

    public static AvailabilityProvider availabilityProvider() {
        return Availability::available;
    }
}
