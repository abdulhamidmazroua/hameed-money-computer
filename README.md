# Hameed Money Computer (HMC)

A private, double-entry personal finance engine. Ingest bank statements, classify transactions, and generate multi-currency reports — from the command line today, with desktop and mobile clients planned.

Built with **Spring Boot 4 + Spring Shell 4 + GraalVM 25**, powered by **SQLite**.

---

## Table of Contents

- [Overview](#overview)
- [Quick Start](#quick-start)
- [Setup](#setup)
- [Core Concepts](#core-concepts)
- [The Ingestion Pipeline](#the-ingestion-pipeline)
- [Ingestion Rules](#ingestion-rules)
- [Walkthrough](#walkthrough-import-a-bank-statement-end-to-end)
- [Command Reference](#command-reference)
- [Project Structure](#project-structure)

---

## Overview

**Hameed Money Computer (HMC)** is a private personal finance manager. Today it runs in your terminal. It implements **double-entry accounting** — every transaction moves money from one account to another — and computes all balances on demand from the transaction log. This means the ledger is always internally consistent and auditable.

### What it does

| Capability | How it works |
|------------|-------------|
| **Import bank statements** | Convert any format (PDF, image, XLS) to CSV, parse using a configurable layout, then auto-classify every row with regex rules + LLM |
| **Learn from corrections** | Every applied transaction auto-creates a regex rule so future imports from the same source get smarter |
| **Multi-currency, as of any date** | Every asset is priced in a currency: prices you set or import, and fetched currency rates; reports value everything in any currency on any date and flag stale prices |
| **History is never rewritten** | Fees are their own expense entries; mistakes are cancelled with reversal entries instead of edits |
| **Idempotent imports** | SHA-256 hashing prevents duplicate transactions no matter how many times you run the same file |
| **Hierarchical accounts** | Folders organize your accounts (Checking, Groceries, Salary); only leaf accounts hold assets and appear in transactions |

### Architecture

```
┌─────────────┐     ┌────────────────┐     ┌───────────────┐
│  LLM Proxy  │     │  Rules Engine  │     │ As-of Oracle  │
│  (convert,  │◄───►│  (classify +   │◄───►│ (daily prices,│
│   classify) │     │   auto-learn)  │     │ as-of a date) │
└─────────────┘     └────────────────┘     └───────────────┘
                          │                        │
                     ┌────▼────────────────────────▼─────┐
                     │         SQLite Ledger              │
                     │  (assets, accounts, transactions,  │
                     │   source_systems, prices,          │
                     │   ingestion_rules, staging tables) │
                     └───────────────────────────────────┘
```

The system has three pillars:

1. **Ingestion Pipeline** (`convert` → `source add` → `ingest parse` → `ingest apply`) — takes raw bank data and produces classified ledger entries
2. **Rules Engine** — regex patterns match descriptions to accounts; runs before LLM for speed; auto-creates new rules on every apply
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

# 6. Import a bank statement
source add --name "My Bank" --code MY_BANK --file statement.csv   # register source
ingest parse MY_BANK statement.csv                                # parse + auto-classify
ingest review --session 1                                         # view results
ingest apply --session 1                                          # commit to ledger
```

---

## Setup

### Prerequisites

- **GraalVM 25+** with `native-image` — `sdk install java 25.0.2-graalce`
- **Python 3** with OCR packages (for PDF/image conversion):

  ```bash
  pip install pypdf pytesseract pdf2image openpyxl Pillow
  brew install tesseract          # macOS only
  ```

  The `convert` command works without these for `.csv` and `.txt` files.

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
  "llm": {
    "provider": "ollama",
    "model": "llama3",
    "baseUrl": "http://localhost:11434/api/chat",
    "apiKey": "",
    "classifyPrompt": "Your custom prompt for transaction classification"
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
| `llm` | No | Omit to disable LLM features |
| `llm.provider` | Yes* | `"ollama"`, `"openai"`, `"claude"`, or `"gemini"` |
| `llm.model` | No | Defaults per provider (see table) |
| `llm.baseUrl` | Yes | **Full endpoint URL** for the provider |
| `llm.apiKey` | No | Required for `openai`, `claude`, `gemini` |
| `llm.classifyPrompt` | No | Custom prompt override for classification |

| Provider | Default Model | Example `baseUrl` |
|----------|--------------|-------------------|
| `ollama` | `llama3` | `http://localhost:11434/api/chat` |
| `openai` | `gpt-4o-mini` | `https://api.openai.com/v1/chat/completions` |
| `claude` | `claude-3-haiku-20240307` | `https://api.anthropic.com/v1/messages` |
| `gemini` | `gemini-2.0-flash` | `https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent` |

> `baseUrl` is used as-is. You control the model by embedding it in the URL. The `model` field is also sent in the request body for providers that require it.

Currency rates need no API key.

**Without `llm` section:**
- `ingest parse` uses regex rules only (no LLM classification)
- `convert` will not work
- `source add --file` / `source update-format` cannot auto-detect format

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

### Idempotency

Every transaction gets an `external_ref_id` — a SHA-256 hash of `sourceSystemCode|date|description|amount`. Running `ingest parse` multiple times on the same file produces **zero duplicates**.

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

## The Ingestion Pipeline

The core workflow is a four-step pipeline:

```
convert ──► source add ──► ingest parse ──► ingest apply
                    ▲                        │
                    │                        ▼
              source update-format    auto-creates rules
```

### 1. `convert` — Normalise any format to CSV

Converts PDFs, images, XLS files, or raw text into clean CSV via LLM. Skips this step if your data is already CSV.

```bash
convert ~/Downloads/statement.pdf
convert ~/Downloads/statement.xls --output cleaned.csv
```

### 2. `source add` / `source update-format` — Register a source system

Each bank or platform is a **source system** with a format config that tells the parser where to find dates, descriptions, and amounts in the CSV.

```bash
# Register with auto-detection (CSV only)
source add --name "My Bank" --code MY_BANK --file statement.csv

# Or create a bare source and detect format later
source add --name "Credit Card" --code CREDIT_CARD
source update-format CREDIT_CARD --file card.csv
```

### 3. `ingest parse` — Parse + auto-classify (one command)

Parses the CSV using the source's format config, then classifies every row:

1. **Regex rules** run first — if a description matches an existing `IngestionRule`, the account is assigned immediately
2. **LLM bulk classify** (if configured) — all unmatched rows are sent to the LLM in a single call. The LLM sees every description + every candidate account and returns classifications in one shot

```bash
ingest parse MY_BANK statement.csv
# → Staged 50 row(s) from MY_BANK (session 1): 45 classified, 3 pending, 2 errors, 0 duplicates
```

### 4. `ingest review` — Inspect the session

Non-interactive table view. Filter by status or show only unmatched rows.

```bash
ingest review --session 1
ingest review --session 1 --unmatched        # only rows without an account
ingest review --session 1 --status CLASSIFIED
```

### 5. `ingest edit` — Fix individual rows

Correct any field before applying:

```bash
ingest edit --session 1 --row 0 --field account --value "Groceries"
ingest edit --session 1 --row 3 --field description --value "Electricity bill"
ingest edit --session 1 --row 5 --field status --value DISCARDED
```

### 6. `ingest apply` — Commit to the ledger

Creates transactions and **auto-generates regex rules** for future imports:

```bash
ingest apply --session 1
# → Applied 47 row(s) to ledger (session 1). 0 skipped, 3 remaining pending, 0 discarded.
```

Each successfully applied row creates a rule like `(?i).*<keyword>.*` at priority 100. The keyword is the description with variable parts (ref numbers, dates, amounts) stripped — so future statements from the same source match immediately without needing the LLM.

### 7. `ingest discard` — Remove rows or cancel a session

```bash
ingest discard --session 1 --row 3     # discard a single row
ingest discard --session 1              # cancel the entire session
```

---

## Ingestion Rules

Rules are regex patterns that match transaction descriptions to target accounts. They run before the LLM and are the fastest path to classification.

### How auto-rules are created

When `ingest apply` runs, each classified row generates a rule automatically. The description is cleaned — ref numbers, dates, amounts, and standalone numbers are stripped — leaving a stable keyword that matches future statements:

| Raw description | Generated pattern |
|----------------|-------------------|
| `TT REF: LN12345678901234 500 SUPERMARKET ABC DEF LLC ...` | `(?i).*SUPERMARKET ABC DEF LLC.*` |
| `CARD NO.1234********5678 Coffee Shop Downtown 978254...` | `(?i).*Coffee Shop Downtown.*` |
| `MOBILE BANKING TRANSFER TO 0012345678901234 RefNo:- ABC123DEF456` | `(?i).*MOBILE BANKING TRANSFER TO.*` |
| `SALARY TRANSFER FROM EMPLOYER NAME HERE ...` | `(?i).*SALARY TRANSFER FROM EMPLOYER.*` |

### Manual rules

Add custom rules at any time. Higher priority wins — the system uses `priority DESC, id ASC` ordering.

```bash
rule add "(?i).*Supermarket.*" 12        # anything with "Supermarket" → account 12
rule add "(?i).*(Salary|Payroll).*" 7    # salary patterns → account 7
```

Default auto-rules use priority 100. Manual rules should use higher numbers to take precedence.

### Amount direction

The parser correctly handles both amount formats:
- **Signed amounts** — positive = inflow, negative = outflow
- **Debit/credit columns** — debit values are negated (outflow), credit values are positive (inflow)

At apply time, the amount sign determines the direction:
- **Positive amount** → money flows from the classified account **to** your anchored account (inflow)
- **Negative amount** → money flows from your anchored account **to** the classified account (outflow)

---

## Walkthrough: Import a Bank Statement End-to-End

```bash
# 0. Base currency + starter accounts (Groceries, Salary, ...), then the bank account
setup --currency <CUR>
account init --name "Checking" --asset <CUR> --balance 5000

# 1. Convert if needed (PDF → CSV)
convert ~/Downloads/bank-statement.pdf

# 2. Register the source system
source add --name "My Bank" --code MY_BANK --file ~/Downloads/statement.csv

# 3. Parse + auto-classify
ingest parse MY_BANK ~/Downloads/statement.csv

# 4. Review what happened
ingest review --session 1
ingest review --session 1 --unmatched

# 5. Fix anything the LLM got wrong
ingest edit --session 1 --row 4 --field account --value "<CUR>:Groceries"
ingest edit --session 1 --row 7 --field status --value DISCARDED

# 6. Commit to ledger (auto-creates rules for next time)
ingest apply --session 1

# 7. Verify the ledger
transaction list --from-account-id 2
report nw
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

### Ingestion

| Command | Description |
|---------|-------------|
| `convert --input <path> [--output <path>]` | Convert PDF/image/XLS to CSV via LLM |
| `source add --name <n> --code <c> [--file <path>]` | Register a source system |
| `source list` | List all source systems |
| `source show --code <c>` | Show source system details |
| `source remove --code <c>` | Remove a source system |
| `source update-account --code <c> --account <id>` | Set the anchored account |
| `source update-format --code <c> --file <path>` | Re-detect CSV format via LLM |
| `ingest parse --source <code> --file-path <path>` | Parse CSV + auto-classify (rules → LLM bulk) |
| `ingest sessions` | List all staging sessions |
| `ingest review --session <id> [--status <s>] [--unmatched]` | View staged rows |
| `ingest edit --session <id> --row <n> --field <f> --value <v>` | Edit a staged row |
| `ingest apply --session <id>` | Commit to ledger + auto-create rules |
| `ingest discard --session <id> [--row <n>]` | Discard session or row |
| `rule add <pattern> <target-id>` | Add a regex rule |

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

---

## Project Structure

```
src/main/java/org/hameed/hameedmoneycomputer/
├── ledger/          # Accounts, the Ledger (posting rules), transactions, fees & reversals, setup, sources
├── market/          # Assets, prices (set, imported, fetched), currency-rate sync, as-of valuation (FinancialOracle)
│   └── provider/    # Currency-rate provider (Frankfurter)
├── ingestion/       # Statement import: parsing, staging, rules, classifiers
├── reporting/       # Net worth, income, cash flow, data-integrity reports; audits
├── store/           # Persistence adapter: JPA implementations of the feature stores
├── shared/          # Config, Clock, Money, dates, HTTP, typed errors, database migrations, backup
└── cli/             # Spring Shell commands, help text, terminal rendering
```

- **Feature packages** hold their entities, one cohesive service per area (its API), the records that service
  returns (`AccountView`, `TransactionView`, `NetworthReport`, ...) and the store interfaces (ports) it persists through.
- **`store/`** implements the ports with Spring Data JPA; nothing else depends on it. (Ingestion keeps its own
  repositories until its redesign.)
- **Commands** only parse → call a service → render. They never use stores; rendering (tables, reports) lives in the CLI.
- **Errors** are typed: `NotFoundException`, `ValidationException`, `BusinessRuleException`, `ExternalServiceException`.
  The CLI shows their message with exit code 1; anything else is reported as unexpected (exit code 2).
- **Dependencies** flow one way: cli → reporting, ingestion → ledger → market → shared. (Until the ingestion
  redesign, `ledger.SourceSystem` still references `ingestion.SourceFormatConfig`.)

### Database tables

| Table | Role |
|-------|------|
| `assets` | Financial instruments and currencies |
| `accounts` | Hierarchical account tree |
| `source_systems` | Data import sources with format configs |
| `transactions` | Double-entry ledger |
| `ingestion_rules` | Regex patterns for auto-classification |
| `prices` | Daily prices per asset, currency and day: fetched currency rates and manual prices |
| `ingestion_staging_sessions` | Ingest session state |
| `ingested_staged_transactions` | Staged rows awaiting apply |
