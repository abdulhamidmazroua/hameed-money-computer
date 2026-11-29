package org.hameed.hameedmoneycomputer.store;

import lombok.RequiredArgsConstructor;
import org.hameed.hameedmoneycomputer.ingestion.Import;
import org.hameed.hameedmoneycomputer.ingestion.ImportRecord;
import org.hameed.hameedmoneycomputer.ingestion.ImportStatus;
import org.hameed.hameedmoneycomputer.ingestion.ImportStore;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Component
@RequiredArgsConstructor
class JpaImportStore implements ImportStore {

    /** SQLite allows a limited number of bound parameters per statement. */
    private static final int CHUNK = 500;

    private final ImportRepository imports;
    private final ImportRecordRepository records;

    @Override
    public Import save(Import run) {
        return imports.save(run);
    }

    @Override
    public Optional<Import> findById(long id) {
        return imports.findById(id);
    }

    @Override
    public List<Import> findAll() {
        return imports.findAllByOrderByIdDesc();
    }

    @Override
    public Optional<Import> findActiveByHash(String contentHash) {
        return imports.findFirstByContentHashAndStatusIn(contentHash, List.of(ImportStatus.PENDING, ImportStatus.POSTED));
    }

    @Override
    public void delete(Import run) {
        records.deleteAll(records.findByImportRun_IdOrderByLineAscIdAsc(run.getId()));
        imports.delete(run);
    }

    @Override
    public List<ImportRecord> saveRecords(List<ImportRecord> list) {
        return records.saveAll(list);
    }

    @Override
    public List<ImportRecord> records(long importId) {
        return records.findByImportRun_IdOrderByLineAscIdAsc(importId);
    }

    @Override
    public Set<String> postedKeys(long scopeAccountId, Collection<String> keys) {
        Set<String> found = new HashSet<>();
        List<String> all = List.copyOf(keys);
        for (int i = 0; i < all.size(); i += CHUNK) {
            found.addAll(records.findKeys(ImportStatus.POSTED, scopeAccountId, all.subList(i, Math.min(all.size(), i + CHUNK))));
        }
        return found;
    }

    @Override
    public List<ImportRecord> postedRecordsFor(Collection<Long> transactionIds) {
        if (transactionIds.isEmpty()) {
            return List.of();
        }
        return records.findByImportRun_StatusAndTransactionIdIn(ImportStatus.POSTED, transactionIds);
    }

    @Override
    public List<ImportRecord> postedWithCounter(String merchant) {
        return records.findByImportRun_StatusAndMerchantAndCounterAccountIsNotNullOrderByIdDesc(ImportStatus.POSTED, merchant);
    }

    @Override
    public List<ImportRecord> postedShiftedOn(long accountId) {
        return records.findShiftedOn(ImportStatus.POSTED, accountId);
    }

    @Override
    public boolean referencesAccount(long accountId) {
        return imports.existsByAccount_Id(accountId) || records.referencesAccount(accountId);
    }
}
