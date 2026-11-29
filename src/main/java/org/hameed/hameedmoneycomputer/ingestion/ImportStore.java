package org.hameed.hameedmoneycomputer.ingestion;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Persistence port for imports and their records. */
public interface ImportStore {

    Import save(Import run);

    Optional<Import> findById(long id);

    /** Newest first. */
    List<Import> findAll();

    /** A pending or posted import of the same content. */
    Optional<Import> findActiveByHash(String contentHash);

    void delete(Import run);

    List<ImportRecord> saveRecords(List<ImportRecord> records);

    /** In source order. */
    List<ImportRecord> records(long importId);

    /** Which of {@code keys} records of posted imports already hold in {@code scopeAccountId}. */
    Set<String> postedKeys(long scopeAccountId, Collection<String> keys);

    /** Records of posted imports that confirm any of these transactions. */
    List<ImportRecord> postedRecordsFor(Collection<Long> transactionIds);

    /** Records of posted imports for this merchant that have a counter account, newest first. */
    List<ImportRecord> postedWithCounter(String merchant);

    /**
     * Records of posted imports with a leg, or a fee, in the account, whose transaction the ledger books on another
     * day than the record (e.g. a transfer posted from the receiving side, which got it a day later).
     */
    List<ImportRecord> postedShiftedOn(long accountId);

    /** True when any import or record refers to the account. */
    boolean referencesAccount(long accountId);
}
