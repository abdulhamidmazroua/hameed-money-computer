# Hameed Money Computer (HMC)

A private, double-entry personal finance engine. Import what your banks and brokers report, classify it, and generate multi-currency reports — from the command line today, with desktop and mobile clients planned.

Built with **Spring Boot 4 + Spring Shell 4 + GraalVM 25**, powered by **SQLite**.

---

## Table of Contents

- [Overview](#overview)
- [Quick Start](#quick-start)
- [Setup](#setup)
- [Core Concepts](#core-concepts)
- [Imports](#imports)
- [Classification and Rules](#classification-and-rules)
- [Walkthrough](#walkthrough-a-bank-and-a-broker-end-to-end)
- [Command Reference](#command-reference)
- [Project Structure](#project-structure)

---

## Overview

**Hameed Money Computer (HMC)** is a private personal finance manager. Today it runs in your terminal. It implements **double-entry accounting** — every transaction moves money from one account to another — and computes all balances on demand from the transaction log. This means the ledger is always internally consistent and auditable.

### What it does

| Capability | How it works |
|------------|-------------|
| **Import banks and brokers** | Every source becomes the same canonical events (the canonical CSV today; per-bank profiles and broker adapters next). Each row is validated, matched against the ledger and classified before anything is posted |
| **Learn from your decisions** | The account you give a merchant is used for it in later imports; `rule add` covers patterns. No AI |
| **Multi-currency, as of any date** | Every asset is priced in a currency: prices you set or import, and fetched currency rates; reports value everything in any currency on any date and flag stale prices |
| **History is never rewritten** | Fees are their own expense entries; mistakes are cancelled with reversal entries instead of edits |
| **Imports never duplicate** | Each record confirms the transaction it reports: a re-import skips it, and a transfer your bank and your broker both report is one transaction |
| **Balances checked on import** | Balances the source states must agree with the ledger before anything is posted |
| **Hierarchical accounts** | Folders organize your accounts (Checking, Groceries, Salary); only leaf accounts hold assets and appear in transactions |

### Architecture

```
┌────────────────┐     ┌───────────────────┐     ┌────────────────┐
│    Sources     │     │    Import core    │     │  As-of Oracle  │
│ (canonical CSV;│────►│ (validate, match, │     │ (daily prices, │
│ profiles next) │     │ classify, check)  │     │  as of a date) │
└────────────────┘     └─────────┬─────────┘     └───────┬────────┘
                                 │                       │
                       ┌─────────▼───────────────────────▼──┐
                       │           SQLite Ledger            │
                       │  (assets, accounts, transactions,  │
                       │   prices, imports, import_records, │
                       │   ingestion_rules)                 │
                       └────────────────────────────────────┘
```

The system has three pillars:

1. **Imports** (`ingest file` → `ingest review` → `ingest assign` → `ingest post`) — turn what a source reports into validated, classified ledger entries, confirming what the ledger already holds
2. **Classification** — the file's `counter_account`, a transaction the record confirms, the type's role account, your history, then regex rules
3. **As-of Oracle** — daily prices (set or imported by you, and fetched currency rates) convert any asset to any currency on a given date: asset → its currency → base currency → target

### Account model

Accounts are divided into **internal** (ASSET, LIABILITY — things you own/owe) and **external** (INCOME, EXPENSE, SYSTEM — where money comes from, goes, or plumbing). Transactions flow between internal and external accounts. Balances are derived, never stored.

---

## Quick Start

Examples use `<CUR>` for your base currency and `<OTHER>` for any other currency (ISO 4217 codes, e.g. USD).

```bash
# 1. First run: choose your base currency. Every active ISO 4217 currency is preloaded;
#    on an empty ledger this also creates starter accounts (Cash, Debt, <CUR>:Salary, <CUR>:Groceries, ...)
setup --currency <CUR>

# 2. Create an account with an opening balance (booked today unless --date is given)
account init --name "My Wallet" --asset <CUR> --balance 5000 --date 01-01-2026

# 3. Hold other currencies or securities? Currency rates are fetched; other prices come from your records
account init --name "Travel Cash" --asset <OTHER> --balance 300
asset add "Apple Inc." AAPL --category stock --currency USD   # you describe it; nothing is looked up
account init --name "Broker" --asset AAPL --balance 10
price set AAPL USD 350            # or price import prices.csv
market sync                       # optional: reports also fetch missing currency rates

# 4. Record and correct transactions (the kind follows from the accounts)
transaction add "<CUR>:My Wallet" "<CUR>:Groceries" 42.50 -D "Groceries"
transaction reverse <id>          # cancel a mistake with a reversal entry, then record it again

# 5. See your net worth and this month's income (default: base currency)
report nw
report nw <OTHER> --date 31-12-2025
report income
report cashflow this-year

# 6. Import what your bank reports (a canonical CSV: `help ingest file` shows the columns)
account init --name "Bank" --asset <CUR> --balance 1000 --date 31-10-2026
ingest file nov.csv "<CUR>:Bank"       # validated and staged as pending import 1
ingest review 1                        # where each record goes, and the balance checks
ingest assign --id 1 --merchant carrefour --to "<CUR>:Groceries"
ingest post 1                          # `ingest undo 1` takes it back
```

---

## Setup

### Prerequisites

- **GraalVM 25+** with `native-image` — `sdk install java 25.0.2-graalce`

### Installation

```bash
./scripts/install.sh     # builds native binary, installs to ~/.local/bin
```

Or manually:

```bash
cp target/hameed-money-computer ~/.local/bin/hmc
help                  # creates ~/.hmc/ on first launch
setup --currency <CUR> # choose your base currency (prompted if omitted)
```

### Configuration (`~/.hmc/config.json`)

Full example with all options:

```json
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
```

| Field | Required | Description |
|-------|----------|-------------|
| `baseCurrency` | Set by `setup` | ISO 4217 code; the default currency for reports |
| `timezone` | No | IANA zone id used for dates; defaults to the system timezone |
| `market.offline` | No | `true`: never fetch currency rates; use stored prices (default: `false`) |
| `market.fx` | No | Currency-rate provider, the only market data HMC fetches (default: `"frankfurter"`) |
| `market.staleAfterDays` | No | Reports mark prices more than this many days older than the report date with `*` (default: `31`) |
| `ingestion.matchDays` | No | How many days apart an imported record and the transaction it confirms may be, e.g. a transfer your bank and your broker book on different days (default: `3`) |

No API keys are needed: currency rates come from a free public source.

### Database backup

```bash
db backup                           # saves to ~/hmc/backups/
db backup --output /custom/path     # custom output directory
```

---

## Core Concepts

### Account Classification

| Category | Type | Examples |
|----------|------|----------|
| **Internal (what you own/owe)** | ASSET | Cash, bank accounts, stocks, apartment |
| | LIABILITY | Loans, credit card balances |
| **External (where money comes from/goes)** | INCOME | Salary, bonuses, dividends |
| | EXPENSE | Groceries, subscriptions, food |
| **Plumbing** | SYSTEM | Opening balances, reconciliation adjustments |

External accounts cannot receive a transfer from another External account — money always flows between Internal and External (or between two Internal accounts).

### Balance Derivation

Balances are **never stored** — computed from the transaction log on demand.

| Type | Formula |
|------|---------|
| ASSET | `∑to − ∑from` |
| EXPENSE | `∑to − ∑from` |
| LIABILITY | `∑from − ∑to` |
| INCOME | `∑from − ∑to` |
| SYSTEM | `∑from − ∑to` |

A balance on a date counts the transactions booked on or before it.

### Transactions, Fees and Corrections

The kind of a transaction follows from its two accounts; you never choose it:

| Accounts | Kind |
|----------|------|
| Two internal accounts, same asset | `transfer` |
| Two internal accounts, different assets | `exchange` (give `--from-amount` and `--to-amount`) |
| Income and an internal account | `income` |
| Expense and an internal account | `expense` (a refund flows the other way) |
| A system account | `adjustment` (opening balances, reconciliation) |
| Two external accounts | rejected |

- Within one asset both amounts are equal. A fee is never folded into them: `--fee <n>` records it as its own expense, paid by the asset/liability side, to `<CUR>:Fees` (or `--fee-account`).
- Posted transactions are never edited or deleted. `transaction reverse <id>` books a mirror entry on the original date (and reverses its fees), so balances and reports for that day no longer include it; then record the correct one. A transaction can be reversed once.

### Imports Never Duplicate

Every imported record has an identity in its account: the source's `reference` when it gives one, otherwise a hash of the row plus its occurrence that day, so two identical coffees on the same day stay two. A record that an earlier import posted is skipped, and the same file is refused while an import of it is pending or posted. A movement that two sources report (your bank's transfer out, your broker's deposit) is one transaction: the second import confirms it instead of posting it again.

### Prices and Multi-Currency Valuation

Every asset other than a currency is priced in a currency of its own (`asset add <name> <symbol> --category <cat> --currency <CUR>`; currencies are preloaded), and every currency in the base currency. All assets are added and priced the same way; nothing is looked up. A price comes from one of two places:

| Source | What it is | Kept as |
|--------|-----------|---------|
| **Your records** | `price set` for one price, `price import <file>` for many (e.g. from a broker or fund statement) | `prices` table, source `manual` |
| **Currency rates** | Each currency in use against the base currency, fetched from Frankfurter (no key) by `market sync` and by reports | `prices` table, source `fetched` |

- **Which price counts:** the newest on or before the date. On the same day a price you set or import beats a fetched one. Transactions never set or imply prices.
- **Valuation on a date** follows a fixed route: asset → its currency → base currency → target currency.
- **`market sync`** fetches the missing days of each currency pair, from a week before its first transaction to today. It is safe to repeat, and one failing pair doesn't stop the others. Reports run it automatically when rates are out of date (at most once a day per pair); `"market": {"offline": true}` turns fetching off.
- Reports show each foreign line's price date and mark prices more than `market.staleAfterDays` (default 31) older than the report date with `*`. A line without any price is listed as `n/a`, left out of the totals, and explained in a note; zero balances need no price. `price list` shows the newest price of everything you hold, and what has none.

#### Price files

`price import` reads a CSV with this header and one price per row:

```csv
date,asset,currency,price
2026-11-30,FLAT1,EUR,215000
2026-11-27,AAPL,USD,358.54
```

Dates are ISO (`yyyy-MM-dd`) and prices plain decimals. The file is checked as a whole: if any row is wrong (unknown asset or currency, bad date or price, the same pair and day twice), nothing is imported and each bad row is listed by line number. Importing a day again replaces that day's price.

> **Automatic security prices can come back later, separately.** HMC's core fetches only currency rates. A feed for stocks, funds or crypto would be a separate tool or adapter outside the core that writes a price file for `price import`; the ledger, the price model and the reports stay as they are.

---

## Imports

Every source — a bank file, a broker report, later an API — becomes **canonical events**, and one core validates, matches, classifies and checks them the same way for every source. Today HMC reads the **canonical CSV**; per-bank profiles (CSV, XLSX) and a broker adapter come next and produce the same events. HMC never guesses: no AI runs at import time.

```
ingest file ──► ingest review ──► ingest assign ──► ingest post ──► (ingest undo)
 validate,       where each         an account        only when every record has
 dedupe,         record goes,       for what          an account and every
 match           balance checks     waits             balance check holds
```

### The canonical CSV

```csv
date,type,asset,quantity,amount,currency,fee,reference,description,counter_account
2026-11-02,cash,,,-1250.50,<CUR>,,TRX88123,CARREFOUR 1234,
2026-11-03,cash,,,60000.00,<CUR>,,,SALARY NOV,<CUR>:Salary
2026-11-30,balance,,,48210.75,<CUR>,,,Closing balance,
```

| Column | Rule |
|--------|------|
| `date` | ISO `yyyy-MM-dd` |
| `type` | `cash`, `dividend`, `interest`, `tax`, `fee`, `transfer_in`, `transfer_out`, `buy`, `sell`, `fx`, `balance` |
| `asset`, `quantity` | A quantity of an asset (shares, units); on a dividend or tax, `asset` names the holding that paid |
| `amount`, `currency` | Money. Amounts and quantities are **signed from the account's side**: negative = out |
| `fee` | Charged on top of `amount`, never inside it; posted as its own expense |
| `reference` | The source's id for the row, when it has one; the most reliable identity |
| `description` | The source's text; its letters are the **merchant** used for review and history |
| `counter_account` | Optional: the other side, by account name |

The header names the columns in any order. Every row is validated before anything is stored; one bad row imports nothing, and every problem is listed by line.

| Type | Posts as |
|------|----------|
| `cash`, `transfer_in`, `transfer_out` | To the other side found by classification: expense, income or transfer |
| `dividend`, `interest` | Income from `<CUR>:Dividends` / `<CUR>:Interest` |
| `tax`, `fee` | Expense to `<CUR>:Taxes` / `<CUR>:Fees` |
| `buy`, `sell` | Exchange between the cash and the asset, both in the source's accounts, plus the fee |
| `fx` | Exchange between two currencies of the source, plus the fee |
| `balance` | Nothing: the balance at the end of that day, checked before posting |

Role accounts (`<CUR>:Dividends`, `<CUR>:Interest`, `<CUR>:Taxes`, `<CUR>:Fees`) are created on first use in the movement's currency; an existing account of that name is used. `counter_account` overrides them.

### The account it reports on

`ingest file <path> <account>` takes a leaf (`"<CUR>:Bank"`) or the folder of an institution's accounts (`Broker`). Under a folder, each row goes to the one leaf holding its asset or currency, so a broker folder holds a cash leaf per currency and a leaf per security. An unknown asset, or an asset with no leaf (or several), stops the import with a hint.

### Review, assign, post

- `ingest review <id>` groups the records by merchant and shows where each goes and why (`column`, `match`, `role`, `history`, `rule`, `assigned`), what posting does (posts new, confirms `#12`, skipped as already recorded, waits for an account), the balance checks and the totals per account.
- `ingest assign --id <id> --merchant <merchant> --to <account>` decides every record of a merchant; `--line <n>` one record.
- `ingest post <id>` is refused while a record waits or a balance check disagrees; then nothing is posted. Imported transactions have origin `import`.

### Balance checks

A `balance` row states what the account held at the end of its day. HMC compares it with the ledger as it will be after posting, counting every record on the **source's own date**: a transfer your broker books a day after your bank still counts on the bank's day, while a missing or doubled row fails the check. A liability's balance is what you owe. Review always shows totals in and out per account, to compare by eye when the source states no balance.

### Transfers between your own accounts

A record **confirms** a transaction already in the ledger that moves the same amount in the same direction on the same account, at most `ingestion.matchDays` (default 3) apart; a unique match on the same day wins. Import your bank, then your broker: the bank's transfer is posted, and the broker's deposit confirms it (`confirms #12`), so the movement is one transaction. The same holds for a transaction you entered by hand. Matching is redone at every review and post, so the order of the imports doesn't matter.

### Undo and discard

- `ingest undo <id>` reverses the transactions only that import posted and confirmed; transactions you entered, or that another import confirms, stay. The import is kept as undone and the file can be imported again.
- `ingest discard <id>` drops a pending import.

---

## Classification and Rules

Trades, FX and balances need no classification: both sides are the source's accounts. For the other records, the other side is, in order:

| | Source | Shown as |
|---|--------|----------|
| 1 | The file's `counter_account` | `column` |
| 2 | A transaction already in the ledger that the record confirms | `match` |
| 3 | The type's role account (dividends, interest, taxes, fees) | `role` |
| 4 | Your history: where you last sent this merchant | `history` |
| 5 | A regex rule | `rule` |
| 6 | You: `ingest assign` | `assigned` |

History learns from what you post: assign a merchant once and later imports send it to the same account. Rules cover what history can't, such as many merchants to one account:

```bash
rule add "uber|careem" "<CUR>:Transport"     # case-insensitive, matched in the description and the merchant
```

Rules are tried newest first. An account that rules target cannot be deleted.

---

## Walkthrough: A Bank and a Broker End-to-End

```bash
# 0. Base currency + starter accounts (Groceries, Salary, ...), then the accounts the sources report on
setup --currency <CUR>
account init --name "Bank" --asset <CUR> --balance 5000 --date 31-10-2026
account create --name "Broker"                 # the broker's folder: pick ASSET, then the folder option
account init --name "Broker Cash" --asset <CUR> --balance 0 --parent-account-id <broker-id>
account init --name "Broker USD" --asset USD --balance 0 --parent-account-id <broker-id>
asset add "Apple Inc." AAPL --category stock --currency USD
account init --name "Broker" --asset AAPL --balance 0 --parent-account-id <broker-id>

# 1. The bank: stage, see what waits, decide, post
ingest file bank-nov.csv "<CUR>:Bank"
ingest review 1
ingest assign --id 1 --merchant carrefour --to "<CUR>:Groceries"
ingest assign --id 1 --merchant "transfer to broker" --to "<CUR>:Broker Cash"
ingest post 1

# 2. The broker: its deposit confirms the bank's transfer; dividends and taxes find their accounts
ingest file broker-nov.csv Broker
ingest review 2
ingest post 2

# 3. Verify
ingest list
report nw
```

`bank-nov.csv` (the salary names its account; the other two rows wait for `ingest assign`):

```csv
date,type,asset,quantity,amount,currency,fee,reference,description,counter_account
2026-11-02,cash,,,-1250.50,<CUR>,,TRX88123,CARREFOUR 1234,
2026-11-03,cash,,,60000.00,<CUR>,,,SALARY NOV,<CUR>:Salary
2026-11-05,transfer_out,,,-2000.00,<CUR>,,,TRANSFER TO BROKER,
2026-11-30,balance,,,61749.50,<CUR>,,,Closing balance,
```

`broker-nov.csv`, with a check per account at the end:

```csv
date,type,asset,quantity,amount,currency,fee,reference,description,counter_account
2026-11-06,transfer_in,,,2000.00,<CUR>,,D-1,DEPOSIT,
2026-11-07,fx,USD,40.00,-2000.00,<CUR>,,F-1,<CUR>.USD,
2026-11-10,buy,AAPL,0.1,-35.00,USD,1.00,T-1,BUY AAPL,
2026-11-20,dividend,AAPL,,0.03,USD,,,AAPL DIV,
2026-11-20,tax,AAPL,,-0.01,USD,,,US WHT,
2026-11-30,balance,,,0.00,<CUR>,,,Cash <CUR>,
2026-11-30,balance,,,4.02,USD,,,Cash USD,
2026-11-30,balance,AAPL,0.1,,,,,Positions,
```

---

## Command Reference

### Assets

| Command | Description |
|---------|-------------|
| `cat-list` | List all asset categories |
| `asset add <name> <symbol> --category <cat> --currency <CUR>` | Add an asset of any kind, priced in a currency (`--currency` not used for cash); asks for the category when it is left out |
| `asset list` | List all assets |
| `asset find [<keyword>] [--category <cat>]` | Search your assets |

### Accounts

| Command | Description |
|---------|-------------|
| `account list` | Display the colour-coded account tree |
| `account create --name <n> [--parent-account-id <id>]` | Create an account (interactive) |
| `account init --name <n> --asset <symbol> --balance <amt> [--date <d>]` | One-shot: account + opening balance |
| `account delete <id>` | Delete an account |
| `account find [<keyword>]` | Search accounts |

### Transactions

| Command | Description |
|---------|-------------|
| `transaction add <from> <to> <amount> [-D <text>] [--date <d>] [--fee <n>] [--fee-account <acct>]` | Record a transaction; use `-f <n> -t <n>` instead of `<amount>` across assets |
| `transaction reverse <id>` | Cancel a transaction and its fees with reversal entries |
| `transaction list [-K <kind>] [-f <from-id>] [-t <to-id>] [-s <date>] [-e <date>]` | List/filter transactions (kinds: income, expense, transfer, exchange, adjustment) |
| `transaction find [<keyword>] [-K <kind>] [--min-amount <n>] [--max-amount <n>]` | Search transactions |
| `transaction report [-K <kind>]` | Export to CSV |

### Imports

| Command | Description |
|---------|-------------|
| `ingest file <path> <account>` | Validate a canonical CSV and stage it as a pending import (`--file`/`-f`, `--account`/`-a`) |
| `ingest list` | Imports: pending, posted, undone |
| `ingest review <id>` | Records by merchant, where each goes and why, balance checks, totals |
| `ingest assign --id <id> (--merchant <m> \| --line <n>) --to <account>` | Give records an account |
| `ingest post <id>` | Post; refused while a record waits or a balance check disagrees |
| `ingest undo <id>` | Reverse what only that import posted |
| `ingest discard <id>` | Drop a pending import |
| `rule add <regex> <account>` | Records matching the regex go to the account |

### Prices & Market Data

| Command | Description |
|---------|-------------|
| `price set <asset> <CUR> <price> [--date <d>]` | Set a day's price by hand (default: today); on that day it wins over a fetched rate |
| `price import <file>` | Import prices from a CSV (`date,asset,currency,price`): every row or none |
| `price get <asset> <CUR> [--date <d>]` | Value of one unit on a day, converting through the asset's currency and the base currency |
| `price list` | Newest price of everything you hold (manual or fetched), and what has none |
| `market sync` | Fetch the missing daily rates of every currency you use |

### System & Reports

| Command | Description |
|---------|-------------|
| `setup [--currency <code>]` | Choose the base currency; on an empty ledger also creates starter accounts |
| `hmc init --account <name> --balance <amt> [--date <d>]` | Post an opening balance |
| `hmc reconcile --account <name> --actual <amt> [--date <d>]` | Post one adjustment so the balance on that date equals the actual amount |
| `hmc db backup [--output <dir>]` | Backup the database |
| `report nw [<currency>] [--date <d>]` | Net worth as of a date (default: today, in the base currency) |
| `report income [<currency>] [<period>]` | Net income by source. Periods: `this-month` (default), `last-month`, `this-year`, `last-year`, `all`; or `-s`/`-e` dates (`dd-MM-yyyy`, end inclusive) |
| `report cashflow [<currency>] [<period>]` | Income vs. expenses, savings rate, avg monthly burn and cash runway. Same period/date options as `report income` |
| `report data-integrity` | Ledger health check |
| `audit account [<id-or-name>]` | Audit a single account |
| `audit trail` | Full ledger audit |
| `info` | Show the financial data pipeline guide |
| `help [<command>]` | List the commands, or show how to use one (e.g. `help ingest file`) |

---

## Project Structure

```
src/main/java/org/hameed/hameedmoneycomputer/
├── ledger/          # Accounts, the Ledger (posting rules), transactions, fees & reversals, setup, role accounts
├── market/          # Assets, prices (set, imported, fetched), currency-rate sync, as-of valuation (FinancialOracle)
│   └── provider/    # Currency-rate provider (Frankfurter)
├── ingestion/       # Imports: canonical events and CSV, staging, matching, classification, posting, undo
├── reporting/       # Net worth, income, cash flow, data-integrity reports; audits
├── store/           # Persistence adapter: JPA implementations of the feature stores
├── shared/          # Config, Clock, Money, dates, HTTP, typed errors, database migrations, backup
└── cli/             # Spring Shell commands, help text, terminal rendering
```

- **Feature packages** hold their entities, one cohesive service per area (its API), the records that service
  returns (`AccountView`, `TransactionView`, `NetworthReport`, ...) and the store interfaces (ports) it persists through.
- **`store/`** implements the ports with Spring Data JPA; nothing else depends on it.
- **Commands** only parse → call a service → render. They never use stores; rendering (tables, reports) lives in the CLI.
- **Errors** are typed: `NotFoundException`, `ValidationException`, `BusinessRuleException`, `ExternalServiceException`.
  The CLI shows their message with exit code 1; anything else is reported as unexpected (exit code 2).
- **Dependencies** flow one way: cli → reporting, ingestion → ledger → market → shared.

### Database tables

| Table | Role |
|-------|------|
| `assets` | Financial instruments and currencies |
| `accounts` | Hierarchical account tree |
| `transactions` | Double-entry ledger |
| `prices` | Daily prices per asset, currency and day: fetched currency rates and manual prices |
| `imports` | One row per import: source, file hash, account, date range, status (pending, posted, undone) |
| `import_records` | The records of each import, with their identity, accounts and the transaction each confirms |
| `ingestion_rules` | Regex patterns that send records to an account |
