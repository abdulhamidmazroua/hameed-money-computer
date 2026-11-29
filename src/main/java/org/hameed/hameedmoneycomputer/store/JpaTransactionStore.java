package org.hameed.hameedmoneycomputer.store;

import lombok.RequiredArgsConstructor;
import org.hameed.hameedmoneycomputer.ledger.Account;
import org.hameed.hameedmoneycomputer.ledger.AccountType;
import org.hameed.hameedmoneycomputer.ledger.Transaction;
import org.hameed.hameedmoneycomputer.ledger.TransactionFilter;
import org.hameed.hameedmoneycomputer.ledger.TransactionKind;
import org.hameed.hameedmoneycomputer.ledger.TransactionStore;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
@RequiredArgsConstructor
class JpaTransactionStore implements TransactionStore {

    /** Stand-ins for open date bounds; ISO text of 4-digit years sorts correctly. */
    static final LocalDate MIN_DATE = LocalDate.of(1, 1, 1);
    static final LocalDate MAX_DATE = LocalDate.of(9999, 12, 31);

    private static final Sort CHRONOLOGICAL = Sort.by("bookingDate", "id");

    private final TransactionRepository repository;

    @Override
    public Transaction save(Transaction transaction) {
        return repository.save(transaction);
    }

    @Override
    public Optional<Transaction> findById(long id) {
        return repository.findById(id);
    }

    @Override
    public List<Transaction> find(TransactionFilter filter) {
        return repository.findAll(TransactionSpecification.matching(filter), CHRONOLOGICAL);
    }

    @Override
    public long count() {
        return repository.count();
    }

    @Override
    public List<Transaction> activeOnAccount(long accountId, boolean outflow, LocalDate from, LocalDate to) {
        return repository.findActiveOnAccount(accountId, outflow, from, to);
    }

    @Override
    public boolean involvesAccount(long accountId) {
        return repository.existsByFromAccount_IdOrToAccount_Id(accountId, accountId);
    }

    @Override
    public long countForAccount(long accountId) {
        return repository.countByFromAccount_IdOrToAccount_Id(accountId, accountId);
    }

    @Override
    public Optional<DateRange> dateRangeForAccount(long accountId) {
        Optional<Transaction> first = repository.findFirstByFromAccount_IdOrToAccount_IdOrderByBookingDateAscIdAsc(accountId, accountId);
        Optional<Transaction> last = repository.findFirstByFromAccount_IdOrToAccount_IdOrderByBookingDateDescIdDesc(accountId, accountId);
        if (first.isEmpty() || last.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new DateRange(first.get().getBookingDate(), last.get().getBookingDate()));
    }

    @Override
    public BigDecimal balanceOf(Account account, LocalDate asOf) {
        List<Object[]> rows = repository.sumFlows(account.getId(), asOf != null ? asOf : MAX_DATE);
        Object[] row = rows.isEmpty() ? new Object[]{null, null} : rows.getFirst();
        return account.getMasterType().balance(decimal(row[0]), decimal(row[1]));
    }

    @Override
    public Optional<LocalDate> firstActivityDate() {
        return repository.findFirstByKindNotOrderByBookingDateAscIdAsc(TransactionKind.ADJUSTMENT)
                .map(Transaction::getBookingDate);
    }

    @Override
    public Optional<LocalDate> firstDateForAsset(long assetId) {
        return repository.findFirstByFromAccount_Asset_IdOrToAccount_Asset_IdOrderByBookingDateAscIdAsc(assetId, assetId)
                .map(Transaction::getBookingDate);
    }

    @Override
    public List<Transaction> findByKind(TransactionKind kind) {
        return repository.findByKindOrderByBookingDateAscIdAsc(kind);
    }

    @Override
    public List<Transaction> findFeesFor(long transactionId) {
        return repository.findByFeeForIdOrderByIdAsc(transactionId);
    }

    @Override
    public Optional<Transaction> findReversalOf(long transactionId) {
        return repository.findByReversalOfId(transactionId);
    }

    @Override
    public Map<Long, Long> reversedBy() {
        Map<Long, Long> pairs = new HashMap<>();
        for (Object[] row : repository.findReversalPairs()) {
            pairs.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return pairs;
    }

    @Override
    public BigDecimal totalVolume() {
        return decimal(repository.sumAllFromAmounts());
    }

    @Override
    public long countOrphanedFrom() {
        return repository.countOrphanFromAccounts();
    }

    @Override
    public long countOrphanedTo() {
        return repository.countOrphanToAccounts();
    }

    @Override
    public List<AccountFlow> netOutflowByAccountType(AccountType type, LocalDate from, LocalDate to) {
        return repository.sumNetOutflowByAccountType(type, from != null ? from : MIN_DATE, to != null ? to : MAX_DATE).stream()
                .map(row -> new AccountFlow((Account) row[0], decimal(row[1])))
                .toList();
    }

    private static BigDecimal decimal(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        return value instanceof BigDecimal bd ? bd : new BigDecimal(value.toString());
    }
}
