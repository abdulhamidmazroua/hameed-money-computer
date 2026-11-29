package org.hameed.hameedmoneycomputer.ledger;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Persistence port for transactions, including the aggregate queries that balances and reports need. */
public interface TransactionStore {

    Transaction save(Transaction transaction);

    Optional<Transaction> findById(long id);

    List<Transaction> find(TransactionFilter filter);

    long count();

    /** True when the account is on either side of any transaction. */
    boolean involvesAccount(long accountId);

    long countForAccount(long accountId);

    /** Dates of the account's first and last transaction; empty when it has none. */
    Optional<DateRange> dateRangeForAccount(long accountId);

    /** The account's balance from transactions booked on or before {@code asOf} (null: all), by {@link AccountType#balance}. */
    BigDecimal balanceOf(Account account, LocalDate asOf);

    /** Date of the earliest transaction that is not an {@link TransactionKind#ADJUSTMENT}; empty when there is none. */
    Optional<LocalDate> firstActivityDate();

    /** Date of the earliest transaction on any account holding the asset. */
    Optional<LocalDate> firstDateForAsset(long assetId);

    List<Transaction> findByKind(TransactionKind kind);

    /**
     * Transactions that are neither reversals nor reversed, booked in [{@code from}, {@code to}], with {@code accountId}
     * on the from side ({@code outflow}) or the to side. Used to find the transaction an imported record confirms.
     */
    List<Transaction> activeOnAccount(long accountId, boolean outflow, LocalDate from, LocalDate to);

    /** Fees charged on the transaction. */
    List<Transaction> findFeesFor(long transactionId);

    Optional<Transaction> findReversalOf(long transactionId);

    /** Id of every reversed transaction, mapped to the id of its reversal. */
    Map<Long, Long> reversedBy();

    /** Σ fromAmount across all transactions. */
    BigDecimal totalVolume();

    /** Transactions whose from-account no longer exists. */
    long countOrphanedFrom();

    /** Transactions whose to-account no longer exists. */
    long countOrphanedTo();

    /**
     * Net outflow (Σfrom − Σto) per leaf account of {@code type}, for transactions booked in [{@code from}, {@code to}]
     * (null bounds are open). Accounts without transactions in the range are omitted.
     */
    List<AccountFlow> netOutflowByAccountType(AccountType type, LocalDate from, LocalDate to);

    record DateRange(LocalDate first, LocalDate last) {}

    record AccountFlow(Account account, BigDecimal netOutflow) {}
}
