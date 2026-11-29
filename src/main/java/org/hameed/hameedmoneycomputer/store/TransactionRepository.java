package org.hameed.hameedmoneycomputer.store;

import org.hameed.hameedmoneycomputer.ledger.AccountType;
import org.hameed.hameedmoneycomputer.ledger.Transaction;
import org.hameed.hameedmoneycomputer.ledger.TransactionKind;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, Long>,
        JpaSpecificationExecutor<Transaction> {

    @Query("""
            SELECT t FROM Transaction t
            WHERE ((:outflow = true AND t.fromAccount.id = :account) OR (:outflow = false AND t.toAccount.id = :account))
              AND t.bookingDate BETWEEN :from AND :to
              AND t.reversalOfId IS NULL
              AND NOT EXISTS (SELECT r.id FROM Transaction r WHERE r.reversalOfId = t.id)
            ORDER BY t.bookingDate, t.id
            """)
    List<Transaction> findActiveOnAccount(@Param("account") Long accountId, @Param("outflow") boolean outflow,
                                          @Param("from") LocalDate from, @Param("to") LocalDate to);

    boolean existsByFromAccount_IdOrToAccount_Id(Long fromAccountId, Long toAccountId);

    long countByFromAccount_IdOrToAccount_Id(Long fromAccountId, Long toAccountId);

    Optional<Transaction> findFirstByFromAccount_IdOrToAccount_IdOrderByBookingDateAscIdAsc(Long fromAccountId, Long toAccountId);

    Optional<Transaction> findFirstByFromAccount_IdOrToAccount_IdOrderByBookingDateDescIdDesc(Long fromAccountId, Long toAccountId);

    Optional<Transaction> findFirstByKindNotOrderByBookingDateAscIdAsc(TransactionKind kind);

    Optional<Transaction> findFirstByFromAccount_Asset_IdOrToAccount_Asset_IdOrderByBookingDateAscIdAsc(Long fromAssetId, Long toAssetId);

    List<Transaction> findByKindOrderByBookingDateAscIdAsc(TransactionKind kind);

    List<Transaction> findByFeeForIdOrderByIdAsc(Long transactionId);

    Optional<Transaction> findByReversalOfId(Long transactionId);

    /** Rows are {@code [reversed id, reversal id]}. */
    @Query("SELECT t.reversalOfId, t.id FROM Transaction t WHERE t.reversalOfId IS NOT NULL")
    List<Object[]> findReversalPairs();

    @Query("SELECT COALESCE(SUM(t.fromAmount), 0) FROM Transaction t")
    BigDecimal sumAllFromAmounts();

    @Query(value = "SELECT COUNT(*) FROM transactions t LEFT JOIN accounts a ON t.from_account_id = a.id WHERE a.id IS NULL", nativeQuery = true)
    long countOrphanFromAccounts();

    @Query(value = "SELECT COUNT(*) FROM transactions t LEFT JOIN accounts a ON t.to_account_id = a.id WHERE a.id IS NULL", nativeQuery = true)
    long countOrphanToAccounts();

    /** One row {@code [Σ into the account, Σ out of it]} for transactions booked on or before {@code asOf}. */
    @Query("""
            SELECT COALESCE(SUM(CASE WHEN t.toAccount.id = :accountId THEN t.toAmount ELSE 0 END), 0),
                   COALESCE(SUM(CASE WHEN t.fromAccount.id = :accountId THEN t.fromAmount ELSE 0 END), 0)
            FROM Transaction t
            WHERE (t.fromAccount.id = :accountId OR t.toAccount.id = :accountId)
              AND t.bookingDate <= :asOf
            """)
    List<Object[]> sumFlows(@Param("accountId") Long accountId, @Param("asOf") LocalDate asOf);

    /**
     * Net flow (Σfrom − Σto) per leaf account of the given type for transactions booked in [from, to].
     * Each row is {@code [Account, BigDecimal]}.
     */
    @Query("""
            SELECT a,
                   SUM(CASE WHEN t.fromAccount = a THEN t.fromAmount ELSE 0 END)
                 - SUM(CASE WHEN t.toAccount = a THEN t.toAmount ELSE 0 END)
            FROM Transaction t
            JOIN Account a ON (t.fromAccount = a OR t.toAccount = a)
            WHERE a.masterType = :type
              AND a.asset IS NOT NULL
              AND t.bookingDate >= :from
              AND t.bookingDate <= :to
            GROUP BY a
            """)
    List<Object[]> sumNetOutflowByAccountType(@Param("type") AccountType type,
                                              @Param("from") LocalDate from,
                                              @Param("to") LocalDate to);
}
