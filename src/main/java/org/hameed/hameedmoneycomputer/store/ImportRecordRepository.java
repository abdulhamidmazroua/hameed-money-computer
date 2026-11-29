package org.hameed.hameedmoneycomputer.store;

import org.hameed.hameedmoneycomputer.ingestion.ImportRecord;
import org.hameed.hameedmoneycomputer.ingestion.ImportStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

interface ImportRecordRepository extends JpaRepository<ImportRecord, Long> {

    List<ImportRecord> findByImportRun_IdOrderByLineAscIdAsc(Long importId);

    @Query("""
            SELECT r.recordKey FROM ImportRecord r
            WHERE r.importRun.status = :status AND r.scopeAccount.id = :scope AND r.recordKey IN :keys
              AND r.duplicate = false
            """)
    List<String> findKeys(@Param("status") ImportStatus status, @Param("scope") Long scopeAccountId,
                          @Param("keys") Collection<String> keys);

    List<ImportRecord> findByImportRun_StatusAndTransactionIdIn(ImportStatus status, Collection<Long> transactionIds);

    List<ImportRecord> findByImportRun_StatusAndMerchantAndCounterAccountIsNotNullOrderByIdDesc(ImportStatus status,
                                                                                                String merchant);

    @Query("""
            SELECT CASE WHEN COUNT(r) > 0 THEN true ELSE false END FROM ImportRecord r
            WHERE r.scopeAccount.id = :a OR r.cashAccount.id = :a OR r.assetAccount.id = :a OR r.counterAccount.id = :a
            """)
    boolean referencesAccount(@Param("a") Long accountId);

    @Query("""
            SELECT r FROM ImportRecord r, Transaction t
            WHERE t.id = r.transactionId AND r.importRun.status = :status AND t.bookingDate <> r.date
              AND ((r.cashAccount.id = :account AND (r.amount IS NOT NULL OR r.feeTransactionId IS NOT NULL))
                   OR (r.assetAccount.id = :account AND r.quantity IS NOT NULL))
              AND NOT EXISTS (SELECT x.id FROM Transaction x WHERE x.reversalOfId = t.id)
            """)
    List<ImportRecord> findShiftedOn(@Param("status") ImportStatus status, @Param("account") Long accountId);
}
