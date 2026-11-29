package org.hameed.hameedmoneycomputer.cli;

public final class CommandConstants {

    private CommandConstants() {
    }

    // ─── Shared ────────────────────────────────────────────────────────────────

    public static final String HYBRID_USAGE_WARNING = """
            Note: Mixing options and positional arguments is not recommended — use one style consistently.""";

    // ─── Argument names ────────────────────────────────────────────────────────

    public static final String NAME_ARG = "name";
    public static final String SYMBOL_ARG = "symbol";
    public static final String CATEGORY_ARG = "category";
    public static final String DESCRIPTION_ARG = "description";
    public static final String DATE_ARG = "date";
    public static final String BALANCE_ARG = "balance";
    public static final String AMOUNT_ARG = "amount";
    public static final String FROM_AMOUNT_ARG = "from-amount";
    public static final String TO_AMOUNT_ARG = "to-amount";
    public static final String FEE_ARG = "fee";
    public static final String FEE_ACCOUNT_ARG = "fee-account";
    public static final String MIN_AMOUNT_ARG = "min-amount";
    public static final String MAX_AMOUNT_ARG = "max-amount";
    public static final String ACCOUNT_ARG = "account";
    public static final String ACCOUNT_ID_ARG = "account-id";
    public static final String FROM_ACCOUNT_ID_ARG = "from-account-id";
    public static final String TO_ACCOUNT_ID_ARG = "to-account-id";
    public static final String FROM_ACCOUNT_NAME_ARG = "from-account-name";
    public static final String TO_ACCOUNT_NAME_ARG = "to-account-name";
    public static final String ASSET_ARG = "asset";
    public static final String PATTERN_ARG = "pattern";
    public static final String TARGET_ARG = "target";
    public static final String PRICE_ARG = "price";
    public static final String CURRENCY_ARG = "currency";
    public static final String KEYWORD_ARG = "keyword";
    public static final String TYPE_ARG = "type";
    public static final String ACTUAL_ARG = "actual";
    public static final String OUTPUT_ARG = "output";
    public static final String KIND_ARG = "kind";
    public static final String START_DATE_ARG = "start-date";
    public static final String END_DATE_ARG = "end-date";
    public static final String PERIOD_ARG = "period";
    public static final String PARENT_ACCOUNT_ID_ARG = "parent-account-id";
    public static final String PARENT_ACCOUNT_NAME_ARG = "parent-account-name";
    public static final String ID_ARG = "id";
    public static final String TRADABLE_ARG = "tradable";
    public static final String NON_TRADABLE_ARG = "non-tradable";
    public static final String FILE_ARG = "file";

    // ─── Asset commands ────────────────────────────────────────────────────────

    // cat-list
    public static final String CAT_LIST_COMMAND_DESCRIPTION = "List all asset categories";
    public static final String CAT_LIST_COMMAND_USAGE = """
            Usage:
              cat-list""";
    public static final String CAT_LIST_COMMAND_HELP = CAT_LIST_COMMAND_DESCRIPTION + "\n" + CAT_LIST_COMMAND_USAGE;

    // asset add
    public static final String ASSET_ADD_COMMAND_DESCRIPTION = "Add an asset: a stock, ETF, fund, crypto, commodity, property or currency";
    public static final String ASSET_ADD_COMMAND_USAGE = """
            Usage:
              Options:
                asset add --name <name> (-n) --symbol <symbol> (-s) --category <category> (-c) --currency <CUR> (-u)
              Positional:
                asset add <name> <symbol> --category <category> --currency <CUR>
            <symbol> is how the asset appears in account names. --currency is the currency it is priced
            in (not used for --category cash). Nothing is looked up: its prices come from `price set`
            and `price import`. Without --category you are asked.
            """ + HYBRID_USAGE_WARNING;
    public static final String ASSET_ADD_COMMAND_HELP = ASSET_ADD_COMMAND_DESCRIPTION + "\n" + ASSET_ADD_COMMAND_USAGE;
    public static final String ASSET_ADD_NAME_ARG_ERROR = "<name> is missing. Use --name <name> (-n) or pass it as the first positional argument.\n" + ASSET_ADD_COMMAND_USAGE;
    public static final String ASSET_ADD_SYMBOL_ARG_ERROR = "<symbol> is missing. Use --symbol <symbol> (-s) or pass it as the second positional argument.\n" + ASSET_ADD_COMMAND_USAGE;
    public static final String ASSET_ADD_CATEGORY_ARG_ERROR = "<category> is missing. Use --category <category> (-c); `cat-list` shows the categories.\n" + ASSET_ADD_COMMAND_USAGE;

    // asset list
    public static final String ASSET_LIST_COMMAND_DESCRIPTION = "List all assets";
    public static final String ASSET_LIST_COMMAND_USAGE = """
            Usage:
              asset list""";
    public static final String ASSET_LIST_COMMAND_HELP = ASSET_LIST_COMMAND_DESCRIPTION + "\n" + ASSET_LIST_COMMAND_USAGE;

    // asset find
    public static final String ASSET_FIND_COMMAND_DESCRIPTION = "Search assets by keyword, category, or tradable status";
    public static final String ASSET_FIND_COMMAND_USAGE = """
            Usage:
              Options:
                asset find [--category <category> (-c)] [--tradable] [--non-tradable]
              Positional:
                asset find [<keyword>]
            """ + HYBRID_USAGE_WARNING;
    public static final String ASSET_FIND_COMMAND_HELP = ASSET_FIND_COMMAND_DESCRIPTION + "\n" + ASSET_FIND_COMMAND_USAGE;

    // ─── Account commands ──────────────────────────────────────────────────────

    // account create
    public static final String ACCOUNT_CREATE_COMMAND_DESCRIPTION = "Create a new account";
    public static final String ACCOUNT_CREATE_COMMAND_USAGE = """
            Usage:
              Options:
                account create --name <name> (-n) [--parent-account-id <id> (-p)] [--parent-account-name <name> (-P)]
              Positional:
                account create <name>
            (Account type and asset are selected interactively when omitted.)
            """ + HYBRID_USAGE_WARNING;
    public static final String ACCOUNT_CREATE_COMMAND_HELP = ACCOUNT_CREATE_COMMAND_DESCRIPTION + "\n" + ACCOUNT_CREATE_COMMAND_USAGE;
    public static final String ACCOUNT_CREATE_NAME_ARG_ERROR = "<name> is missing. Use --name <name> (-n) or pass it as the first positional argument.\n" + ACCOUNT_CREATE_COMMAND_USAGE;

    // account init
    public static final String INIT_ACCOUNT_COMMAND_DESCRIPTION = "Create an account and post its opening balance in one shot";
    public static final String INIT_ACCOUNT_COMMAND_USAGE = """
            Usage:
              Options:
                account init --name <name> (-n) --asset <symbol> (-a) --balance <amount> (-b) [--parent-account-id <id> (-p)]
                             [--date <date> (-d)]
              Positional:
                account init <name> <asset-symbol> <balance> [--parent-account-id <id>] [--date <date>]
            The opening balance is booked on --date (default: today).
            Note: The account name is auto-prefixed with the asset symbol (e.g. <CUR>:Wallet).
            The asset must already exist — add it first with `asset add`.
            """ + HYBRID_USAGE_WARNING;
    public static final String INIT_ACCOUNT_COMMAND_HELP = INIT_ACCOUNT_COMMAND_DESCRIPTION + "\n" + INIT_ACCOUNT_COMMAND_USAGE;
    public static final String INIT_ACCOUNT_NAME_ARG_ERROR = "<name> is missing. Use --name <name> (-n) or pass it as the first positional argument.\n" + INIT_ACCOUNT_COMMAND_USAGE;
    public static final String INIT_ACCOUNT_ASSET_ARG_ERROR = "<asset> is missing. Use --asset <symbol> (-a) or pass it as the second positional argument. The asset must already exist.\n" + INIT_ACCOUNT_COMMAND_USAGE;
    public static final String INIT_ACCOUNT_BALANCE_ARG_ERROR = "<balance> is missing. Use --balance <amount> (-b) or pass it as the third positional argument.\n" + INIT_ACCOUNT_COMMAND_USAGE;

    // account list
    public static final String ACCOUNT_LIST_COMMAND_DESCRIPTION = "List all accounts in a tree view";
    public static final String ACCOUNT_LIST_COMMAND_USAGE = """
            Usage:
              account list""";
    public static final String ACCOUNT_LIST_COMMAND_HELP = ACCOUNT_LIST_COMMAND_DESCRIPTION + "\n" + ACCOUNT_LIST_COMMAND_USAGE;

    // account find
    public static final String ACCOUNT_FIND_COMMAND_DESCRIPTION = "Search accounts by keyword, type, or asset symbol";
    public static final String ACCOUNT_FIND_COMMAND_USAGE = """
            Usage:
              Options:
                account find [--type <type> (-t)] [--asset <symbol> (-a)]
              Positional:
                account find [<keyword>]
            """ + HYBRID_USAGE_WARNING;
    public static final String ACCOUNT_FIND_COMMAND_HELP = ACCOUNT_FIND_COMMAND_DESCRIPTION + "\n" + ACCOUNT_FIND_COMMAND_USAGE;

    // account delete
    public static final String DELETE_ACCOUNT_COMMAND_DESCRIPTION = "Delete an account";
    public static final String DELETE_ACCOUNT_COMMAND_USAGE = """
            Usage:
              Options:
                account delete [--account-id <id> (-a)]
              Positional:
                account delete [<id>]
            """ + HYBRID_USAGE_WARNING;
    public static final String DELETE_ACCOUNT_COMMAND_HELP = DELETE_ACCOUNT_COMMAND_DESCRIPTION + "\n" + DELETE_ACCOUNT_COMMAND_USAGE;

    // ─── Transaction commands ──────────────────────────────────────────────────

    // transaction add
    public static final String TRANSACTION_ADD_COMMAND_DESCRIPTION = "Record a transaction between two accounts";
    public static final String TRANSACTION_ADD_COMMAND_USAGE = """
            Usage:
              Options:
                transaction add [--amount <n> (-a)] | [--from-amount <n> (-f) --to-amount <n> (-t)]
                             [--fee <n> (-e)] [--fee-account <account> (-E)]
                             [--date <date> (-d)] [--description <text> (-D)]
                             --from-account-id <id> (-F) | --from-account-name <name> (-N)
                             --to-account-id <id> (-T) | --to-account-name <name> (-M)
              Positional:
                transaction add <from-account> <to-account> [<amount>]
            (<from-account> and <to-account> auto-detect ID vs name.)
            The kind (income, expense, transfer, exchange) follows from the two accounts.
            Use --from-amount/--to-amount when the accounts hold different assets.
            A fee is recorded as its own expense, paid by the asset/liability side, to --fee-account
            or by default to <CUR>:Fees.
            """ + HYBRID_USAGE_WARNING;
    public static final String TRANSACTION_ADD_COMMAND_HELP = TRANSACTION_ADD_COMMAND_DESCRIPTION + "\n" + TRANSACTION_ADD_COMMAND_USAGE;
    public static final String TRANSACTION_ADD_FROM_ACCOUNT_ARG_ERROR = "Either --from-account-id (-F), --from-account-name (-N), or a positional account is required.\n" + TRANSACTION_ADD_COMMAND_USAGE;
    public static final String TRANSACTION_ADD_TO_ACCOUNT_ARG_ERROR = "Either --to-account-id (-T), --to-account-name (-M), or a positional account is required.\n" + TRANSACTION_ADD_COMMAND_USAGE;
    public static final String TRANSACTION_ADD_AMOUNT_ARG_ERROR = "<amount> or <from-amount> is missing. Use --amount <n> (-a), --from-amount <n> (-f), or pass it as the third positional argument.\n" + TRANSACTION_ADD_COMMAND_USAGE;
    public static final String TRANSACTION_ADD_TO_AMOUNT_ARG_ERROR = "<amount> or <to-amount> is missing. Use --amount <n> (-a), --to-amount <n> (-t), or pass it as the third positional argument.\n" + TRANSACTION_ADD_COMMAND_USAGE;

    // transaction reverse
    public static final String TRANSACTION_REVERSE_COMMAND_DESCRIPTION = "Cancel a transaction (and its fees) with reversal entries";
    public static final String TRANSACTION_REVERSE_COMMAND_USAGE = """
            Usage:
              Options:
                transaction reverse --id <id> (-i)
              Positional:
                transaction reverse <id>
            Posted transactions are never edited or deleted. A reversal is booked on the original date,
            so balances and reports for that day no longer include it. Record the correct one afterwards.
            """ + HYBRID_USAGE_WARNING;
    public static final String TRANSACTION_REVERSE_COMMAND_HELP = TRANSACTION_REVERSE_COMMAND_DESCRIPTION + "\n" + TRANSACTION_REVERSE_COMMAND_USAGE;
    public static final String TRANSACTION_REVERSE_ID_ARG_ERROR = "<id> is missing. Use --id <id> (-i) or pass it as the first positional argument.\n" + TRANSACTION_REVERSE_COMMAND_USAGE;

    // transaction list
    public static final String TRANSACTION_LIST_COMMAND_DESCRIPTION = "List transactions with optional filters";
    public static final String TRANSACTION_LIST_COMMAND_USAGE = """
            Usage:
              Options:
                transaction list [--kind <kind> (-K)] [--from-account-id <id> (-f)]
                                  [--to-account-id <id> (-t)] [--start-date <date> (-s)]
                                  [--end-date <date> (-e)]
              Positional:
                (All arguments are via options — omitting all lists every transaction.)
            Kinds: income, expense, transfer, exchange, adjustment.
            """ + HYBRID_USAGE_WARNING;
    public static final String TRANSACTION_LIST_COMMAND_HELP = TRANSACTION_LIST_COMMAND_DESCRIPTION + "\n" + TRANSACTION_LIST_COMMAND_USAGE;

    // transaction find
    public static final String TRANSACTION_FIND_COMMAND_DESCRIPTION = "Search transactions by keyword, amount range, account, kind, or date";
    public static final String TRANSACTION_FIND_COMMAND_USAGE = """
            Usage:
              Options:
                transaction find [--kind <kind> (-K)] [--from-account-id <id> (-f)]
                                  [--to-account-id <id> (-t)] [--start-date <date> (-s)]
                                  [--end-date <date> (-e)] [--account-id <id> (-a)]
                                  [--min-amount <n>] [--max-amount <n>]
              Positional:
                transaction find [<keyword>]
            """ + HYBRID_USAGE_WARNING;
    public static final String TRANSACTION_FIND_COMMAND_HELP = TRANSACTION_FIND_COMMAND_DESCRIPTION + "\n" + TRANSACTION_FIND_COMMAND_USAGE;

    // transaction report
    public static final String TRANSACTION_REPORT_COMMAND_DESCRIPTION = "Export transactions to a CSV report";
    public static final String TRANSACTION_REPORT_COMMAND_USAGE = """
            Usage:
              Options:
                transaction report [--kind <kind> (-K)] [--from-account-id <id> (-f)]
                                    [--to-account-id <id> (-t)] [--start-date <date> (-s)]
                                    [--end-date <date> (-e)]
              Positional:
                (All arguments are via options — omitting all exports every transaction.)
            """ + HYBRID_USAGE_WARNING;
    public static final String TRANSACTION_REPORT_COMMAND_HELP = TRANSACTION_REPORT_COMMAND_DESCRIPTION + "\n" + TRANSACTION_REPORT_COMMAND_USAGE;

    // ─── Price and market commands ─────────────────────────────────────────────

    // price set
    public static final String PRICE_SET_COMMAND_DESCRIPTION = "Set an asset's price on a day by hand (on that day it wins over a fetched rate)";
    public static final String PRICE_SET_COMMAND_USAGE = """
            Usage:
              Options:
                price set --asset <symbol> (-a) --currency <CUR> (-c) --price <price> (-p) [--date <date> (-d)]
              Positional:
                price set <asset> <CUR> <price> [--date <date>]
            The price is what one unit of <asset> costs in <CUR> on that day (default: today).
            """ + HYBRID_USAGE_WARNING;
    public static final String PRICE_SET_COMMAND_HELP = PRICE_SET_COMMAND_DESCRIPTION + "\n" + PRICE_SET_COMMAND_USAGE;
    public static final String PRICE_SET_ASSET_ARG_ERROR = "<asset> is missing. Use --asset <symbol> (-a) or pass it as the first positional argument.\n" + PRICE_SET_COMMAND_USAGE;
    public static final String PRICE_SET_CURRENCY_ARG_ERROR = "<CUR> is missing. Use --currency <CUR> (-c) or pass it as the second positional argument.\n" + PRICE_SET_COMMAND_USAGE;
    public static final String PRICE_SET_PRICE_ARG_ERROR = "<price> is missing. Use --price <price> (-p) or pass it as the third positional argument.\n" + PRICE_SET_COMMAND_USAGE;

    // price import
    public static final String PRICE_IMPORT_COMMAND_DESCRIPTION = "Import prices from a CSV file (date,asset,currency,price)";
    public static final String PRICE_IMPORT_COMMAND_USAGE = """
            Usage:
              Options:
                price import --file <path> (-f)
              Positional:
                price import <path>
            The file starts with the header date,asset,currency,price; each row is one price:
              2026-11-30,FLAT1,EUR,215000
            Dates are yyyy-MM-dd, prices plain decimals. Each row counts as a manual price. The whole
            file is checked first: if any row is wrong, nothing is imported and every wrong row is listed.
            """ + HYBRID_USAGE_WARNING;
    public static final String PRICE_IMPORT_COMMAND_HELP = PRICE_IMPORT_COMMAND_DESCRIPTION + "\n" + PRICE_IMPORT_COMMAND_USAGE;
    public static final String PRICE_IMPORT_FILE_ARG_ERROR = "<path> is missing. Use --file <path> (-f) or pass it as the first positional argument.\n" + PRICE_IMPORT_COMMAND_USAGE;

    // price get
    public static final String PRICE_GET_COMMAND_DESCRIPTION = "Value of one unit of an asset in a currency on a day";
    public static final String PRICE_GET_COMMAND_USAGE = """
            Usage:
              Options:
                price get --asset <symbol> (-a) --currency <CUR> (-c) [--date <date> (-d)]
              Positional:
                price get <asset> <CUR> [--date <date>]
            Uses the latest price on or before the date (default: today): set, imported or fetched.
            Converts through the asset's own currency and the base currency.
            """ + HYBRID_USAGE_WARNING;
    public static final String PRICE_GET_COMMAND_HELP = PRICE_GET_COMMAND_DESCRIPTION + "\n" + PRICE_GET_COMMAND_USAGE;
    public static final String PRICE_GET_ASSET_ARG_ERROR = "<asset> is missing. Use --asset <symbol> (-a) or pass it as the first positional argument.\n" + PRICE_GET_COMMAND_USAGE;
    public static final String PRICE_GET_CURRENCY_ARG_ERROR = "<CUR> is missing. Use --currency <CUR> (-c) or pass it as the second positional argument.\n" + PRICE_GET_COMMAND_USAGE;

    // price list
    public static final String PRICE_LIST_COMMAND_DESCRIPTION = "List the newest price of everything your accounts hold, and what has none";
    public static final String PRICE_LIST_COMMAND_USAGE = """
            Usage:
              price list
            Each asset in its currency and each currency in the base currency, with the price date
            and where it came from (manual or fetched).""";
    public static final String PRICE_LIST_COMMAND_HELP = PRICE_LIST_COMMAND_DESCRIPTION + "\n" + PRICE_LIST_COMMAND_USAGE;

    // market sync
    public static final String MARKET_SYNC_COMMAND_DESCRIPTION = "Fetch the missing daily rates of every currency you use";
    public static final String MARKET_SYNC_COMMAND_USAGE = """
            Usage:
              market sync
            Fetches each currency in use (held, or pricing an asset you hold) against the base
            currency, from its first transaction to today. Other prices are never fetched. Safe to
            repeat; reports also run it when rates are out of date. Off with "market": {"offline": true}.""";
    public static final String MARKET_SYNC_COMMAND_HELP = MARKET_SYNC_COMMAND_DESCRIPTION + "\n" + MARKET_SYNC_COMMAND_USAGE;

    // ─── Report commands ───────────────────────────────────────────────────────

    // report nw
    public static final String REPORT_NW_COMMAND_DESCRIPTION = "Net worth statement valued in a currency (default: base currency)";
    public static final String REPORT_NW_COMMAND_USAGE = """
            Usage:
              Options:
                report nw [--currency <currency> (-c)] [--date <date> (-d)]
              Positional:
                report nw [<currency>] [--date <date>]
            Balances and prices as of --date (default: today). Foreign lines show the price date;
            * marks prices older than a week.
            """ + HYBRID_USAGE_WARNING;
    public static final String REPORT_NW_COMMAND_HELP = REPORT_NW_COMMAND_DESCRIPTION + "\n" + REPORT_NW_COMMAND_USAGE;

    // report data-integrity
    public static final String REPORT_DATA_INTEGRITY_COMMAND_DESCRIPTION = "Ledger data integrity report";
    public static final String REPORT_DATA_INTEGRITY_COMMAND_USAGE = """
            Usage:
              report data-integrity""";
    public static final String REPORT_DATA_INTEGRITY_COMMAND_HELP = REPORT_DATA_INTEGRITY_COMMAND_DESCRIPTION + "\n" + REPORT_DATA_INTEGRITY_COMMAND_USAGE;

    // report income
    public static final String REPORT_INCOME_COMMAND_DESCRIPTION = "Net income by source for a period (default: this month, in the base currency)";
    public static final String REPORT_INCOME_COMMAND_USAGE = """
            Usage:
              Options:
                report income [--currency <currency> (-c)] [--period <period> (-p)]
                report income [--currency <currency> (-c)] [--start-date <date> (-s)] [--end-date <date> (-e)]
              Positional:
                report income [<currency>] [<period>]

              Periods:  this-month (default), last-month, this-year, last-year, all
              Dates:    dd-MM-yyyy or yyyy-MM-dd; end date is inclusive.
                        Only --start-date → through today. Only --end-date → from the beginning.
                        Dates cannot be combined with --period.

              Examples:
                report income
                report income <CUR> last-year
                report income -s 01-01-2026 -e 31-03-2026
            """ + HYBRID_USAGE_WARNING;
    public static final String REPORT_INCOME_COMMAND_HELP = REPORT_INCOME_COMMAND_DESCRIPTION + "\n" + REPORT_INCOME_COMMAND_USAGE;

    // report cashflow
    public static final String REPORT_CASHFLOW_COMMAND_DESCRIPTION = "Income vs. expenses, savings rate, monthly burn and cash runway for a period (default: this month, in the base currency)";
    public static final String REPORT_CASHFLOW_COMMAND_USAGE = """
            Usage:
              Options:
                report cashflow [--currency <currency> (-c)] [--period <period> (-p)]
                report cashflow [--currency <currency> (-c)] [--start-date <date> (-s)] [--end-date <date> (-e)]
              Positional:
                report cashflow [<currency>] [<period>]

              Periods:  this-month (default), last-month, this-year, last-year, all
              Dates:    dd-MM-yyyy or yyyy-MM-dd; end date is inclusive.

              Net = Income − Expenses. Burn = Expenses / elapsed months.
              Runway = current CASH asset balances / Burn.

              Examples:
                report cashflow
                report cashflow <CUR> this-year
                report cashflow -s 01-01-2026 -e 31-03-2026
            """ + HYBRID_USAGE_WARNING;
    public static final String REPORT_CASHFLOW_COMMAND_HELP = REPORT_CASHFLOW_COMMAND_DESCRIPTION + "\n" + REPORT_CASHFLOW_COMMAND_USAGE;

    // audit account
    public static final String AUDIT_ACCOUNT_COMMAND_DESCRIPTION = "Verify an account's computed balance";
    public static final String AUDIT_ACCOUNT_COMMAND_USAGE = """
            Usage:
              Options:
                audit account [--id <id> (-i)] [--name <name> (-n)]
              Positional:
                audit account [<id>] or audit account [<name>]
            """ + HYBRID_USAGE_WARNING;
    public static final String AUDIT_ACCOUNT_COMMAND_HELP = AUDIT_ACCOUNT_COMMAND_DESCRIPTION + "\n" + AUDIT_ACCOUNT_COMMAND_USAGE;

    // audit trail
    public static final String AUDIT_TRAIL_COMMAND_DESCRIPTION = "Full ledger data integrity check";
    public static final String AUDIT_TRAIL_COMMAND_USAGE = """
            Usage:
              audit trail""";
    public static final String AUDIT_TRAIL_COMMAND_HELP = AUDIT_TRAIL_COMMAND_DESCRIPTION + "\n" + AUDIT_TRAIL_COMMAND_USAGE;

    // ─── System commands ───────────────────────────────────────────────────────

    // rule add
    public static final String RULE_ADD_COMMAND_DESCRIPTION = "Add an ingestion rule: records matching a pattern go to an account";
    public static final String RULE_ADD_COMMAND_USAGE = """
            Usage:
              Options:
                rule add --pattern <regex> (-p) --target <account> (-t)
              Positional:
                rule add <pattern> <account>
            The pattern is a case-insensitive regular expression, looked for in a record's description and
            its merchant. Rules are tried newest first, after the counter_account column, matching
            transactions and your history.
            """ + HYBRID_USAGE_WARNING;
    public static final String RULE_ADD_COMMAND_HELP = RULE_ADD_COMMAND_DESCRIPTION + "\n" + RULE_ADD_COMMAND_USAGE;
    public static final String RULE_ADD_PATTERN_ARG_ERROR = "<pattern> is missing. Use --pattern <regex> (-p) or pass it as the first positional argument.\n" + RULE_ADD_COMMAND_USAGE;
    public static final String RULE_ADD_TARGET_ARG_ERROR = "<account> is missing. Use --target <account> (-t) or pass it as the second positional argument.\n" + RULE_ADD_COMMAND_USAGE;

    // hmc init
    public static final String HMC_INIT_COMMAND_DESCRIPTION = "Post an opening balance to an account";
    public static final String HMC_INIT_COMMAND_USAGE = """
            Usage:
              Options:
                hmc init [--account <name> (-a)] [--account-id <id> (-i)] --balance <amount> (-b) [--date <date> (-d)]
              Positional:
                hmc init [<account-name>] [<balance>] [--date <date>]
            The opening balance is booked on --date (default: today).
            """ + HYBRID_USAGE_WARNING;
    public static final String HMC_INIT_COMMAND_HELP = HMC_INIT_COMMAND_DESCRIPTION + "\n" + HMC_INIT_COMMAND_USAGE;
    public static final String HMC_INIT_BALANCE_ARG_ERROR = "<balance> is missing. Use --balance <amount> (-b) or pass it as the second positional argument.\n" + HMC_INIT_COMMAND_USAGE;
    public static final String HMC_INIT_ACCOUNT_NOT_FOUND = "Either --account <name>, --account-id <id>, or a positional account name is required.";

    // setup
    public static final String SETUP_COMMAND_DESCRIPTION = "Choose the base currency (on an empty ledger, also creates starter accounts)";
    public static final String SETUP_COMMAND_USAGE = """
            Usage:
              Options:
                setup [--currency <code> (-c)]
              Positional:
                setup [<code>]
            <code> is an ISO 4217 currency code; without it you are prompted.
            The base currency is the default for reports and the pivot for currency rates. On an empty
            ledger, setup also creates starter folders (Cash, Securities, Property, Debt) and
            income/expense accounts in it, including <CUR>:Fees.
            """ + HYBRID_USAGE_WARNING;
    public static final String SETUP_COMMAND_HELP = SETUP_COMMAND_DESCRIPTION + "\n" + SETUP_COMMAND_USAGE;

    // hmc reconcile
    public static final String HMC_RECONCILE_COMMAND_DESCRIPTION = "Reconcile an account to its actual balance";
    public static final String HMC_RECONCILE_COMMAND_USAGE = """
            Usage:
              Options:
                hmc reconcile [--account <name> (-a)] [--account-id <id> (-i)] --actual <amount> (-c) [--date <date> (-d)]
              Positional:
                hmc reconcile [<account-name>] [<actual-amount>] [--date <date>]
            Posts one adjustment so the balance on --date (default: today) equals <actual-amount>.
            """ + HYBRID_USAGE_WARNING;
    public static final String HMC_RECONCILE_COMMAND_HELP = HMC_RECONCILE_COMMAND_DESCRIPTION + "\n" + HMC_RECONCILE_COMMAND_USAGE;
    public static final String HMC_RECONCILE_ACTUAL_ARG_ERROR = "<actual> is missing. Use --actual <amount> (-c) or pass it as the second positional argument.\n" + HMC_RECONCILE_COMMAND_USAGE;
    public static final String HMC_RECONCILE_ACCOUNT_NOT_FOUND = "Either --account <name>, --account-id <id>, or a positional account name is required.";

    // hmc db backup
    public static final String HMC_DB_BACKUP_COMMAND_DESCRIPTION = "Backup the SQLite database";
    public static final String HMC_DB_BACKUP_COMMAND_USAGE = """
            Usage:
              Options:
                hmc db backup [--output <dir> (-o)]
              Positional:
                hmc db backup""";
    public static final String HMC_DB_BACKUP_COMMAND_HELP = HMC_DB_BACKUP_COMMAND_DESCRIPTION + "\n" + HMC_DB_BACKUP_COMMAND_USAGE;

    // help
    public static final String BUILT_IN_GROUP = "Built-In Commands";
    public static final String HELP_COMMAND_DESCRIPTION = "Display help about available commands";
    public static final String HELP_COMMAND_HELP = HELP_COMMAND_DESCRIPTION + "\n" + """
            Usage:
              help              list the commands
              help <command>    show how to use one, e.g. help ingest file""";

    // info
    public static final String INFO_COMMAND_DESCRIPTION = "Show the financial data pipeline guide";
    public static final String INFO_COMMAND_USAGE = """
            Usage:
              info""";
    public static final String INFO_COMMAND_HELP = INFO_COMMAND_DESCRIPTION + "\n" + INFO_COMMAND_USAGE;

    // ─── Ingest commands ───────────────────────────────────────────────────────

    // ingest file
    public static final String INGEST_FILE_COMMAND_DESCRIPTION = "Stage a canonical CSV file as a pending import (nothing is posted yet)";
    public static final String INGEST_FILE_COMMAND_USAGE = """
            Usage:
              Options:
                ingest file --file <path> (-f) --account <name> (-a)
              Positional:
                ingest file <path> <account>
            <account> is the account the file reports on: a leaf (e.g. "<CUR>:Bank"), or the folder of an
            institution's accounts (e.g. "Broker"; each row goes to the leaf holding its asset or currency).
            The file's header names these columns, in any order:
              date,type,asset,quantity,amount,currency,fee,reference,description,counter_account
            Types: cash, dividend, interest, tax, fee, transfer_in, transfer_out, buy, sell, fx, balance.
            Amounts and quantities are signed from the account's side (negative = out); fee is extra, never
            inside amount. A balance row states the balance at the end of its day; posting checks it.
            Every row is validated first; one bad row imports nothing. The import is staged as pending:
            review it, assign what needs an account, then `ingest post <id>`.
            """ + HYBRID_USAGE_WARNING;
    public static final String INGEST_FILE_COMMAND_HELP = INGEST_FILE_COMMAND_DESCRIPTION + "\n" + INGEST_FILE_COMMAND_USAGE;
    public static final String INGEST_FILE_FILE_ARG_ERROR = "<path> is missing. Use --file <path> (-f) or pass it as the first positional argument.\n" + INGEST_FILE_COMMAND_USAGE;
    public static final String INGEST_FILE_ACCOUNT_ARG_ERROR = "<account> is missing. Use --account <name> (-a) or pass it as the second positional argument.\n" + INGEST_FILE_COMMAND_USAGE;

    // ingest list
    public static final String INGEST_LIST_COMMAND_DESCRIPTION = "List imports: pending, posted and undone";
    public static final String INGEST_LIST_COMMAND_HELP = INGEST_LIST_COMMAND_DESCRIPTION + "\n" + """
            Usage:
              ingest list""";

    // ingest review
    public static final String INGEST_REVIEW_COMMAND_DESCRIPTION = "Show an import's records by merchant and what posting will do";
    public static final String INGEST_REVIEW_COMMAND_USAGE = """
            Usage:
              ingest review <import-id>
              ingest review --id <import-id> (-i)
            Records are grouped by merchant, with the account each goes to and how it was found:
              column    the counter_account column of the file
              match     a transaction already in the ledger that the record confirms
              role      the type's account (<CUR>:Dividends, <CUR>:Interest, <CUR>:Taxes, <CUR>:Fees)
              history   where you sent this merchant before
              rule      a rule (`rule add`)
              assigned  you chose it (`ingest assign`)
            "confirms #12" means the record is already in the ledger as transaction 12 (e.g. the other
            side of a transfer): nothing new is posted for it. Balance checks compare what the source
            states with what the ledger will hold, counting each record on the source's date.""";
    public static final String INGEST_REVIEW_COMMAND_HELP = INGEST_REVIEW_COMMAND_DESCRIPTION + "\n" + INGEST_REVIEW_COMMAND_USAGE;

    // ingest assign
    public static final String INGEST_ASSIGN_COMMAND_DESCRIPTION = "Choose the account for records of a pending import";
    public static final String INGEST_ASSIGN_COMMAND_USAGE = """
            Usage:
              ingest assign --id <import-id> (-i) --merchant <merchant> (-m) --to <account> (-t)
              ingest assign --id <import-id> (-i) --line <n> (-l) --to <account> (-t)
            --merchant assigns every record of that merchant (as `ingest review` shows it); --line one record.
            Once posted, later imports send the merchant to the same account; `rule add` covers patterns.""";
    public static final String INGEST_ASSIGN_COMMAND_HELP = INGEST_ASSIGN_COMMAND_DESCRIPTION + "\n" + INGEST_ASSIGN_COMMAND_USAGE;
    public static final String INGEST_ASSIGN_TO_ARG_ERROR = "<account> is missing. Use --to <account> (-t).\n" + INGEST_ASSIGN_COMMAND_USAGE;

    // ingest post
    public static final String INGEST_POST_COMMAND_DESCRIPTION = "Post a pending import to the ledger";
    public static final String INGEST_POST_COMMAND_HELP = INGEST_POST_COMMAND_DESCRIPTION + "\n" + """
            Usage:
              ingest post <import-id>
              ingest post --id <import-id> (-i)
            Refused while any record needs an account or any balance check disagrees; then nothing is posted.""";

    // ingest undo
    public static final String INGEST_UNDO_COMMAND_DESCRIPTION = "Undo a posted import";
    public static final String INGEST_UNDO_COMMAND_HELP = INGEST_UNDO_COMMAND_DESCRIPTION + "\n" + """
            Usage:
              ingest undo <import-id>
              ingest undo --id <import-id> (-i)
            Reverses the transactions only this import confirmed. Transactions entered by hand, or confirmed
            by another import too, stay. The file can then be imported again.""";

    // ingest discard
    public static final String INGEST_DISCARD_COMMAND_DESCRIPTION = "Drop a pending import";
    public static final String INGEST_DISCARD_COMMAND_HELP = INGEST_DISCARD_COMMAND_DESCRIPTION + "\n" + """
            Usage:
              ingest discard <import-id>
              ingest discard --id <import-id> (-i)""";

    public static final String IMPORT_ID_ARG_ERROR = "<import-id> is missing. Pass it as the first positional argument or with --id <id> (-i); `ingest list` shows them.";
    public static final String MERCHANT_ARG = "merchant";
    public static final String LINE_ARG = "line";
    public static final String TO_ARG = "to";
}
