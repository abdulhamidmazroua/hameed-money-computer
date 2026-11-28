package org.hameed.hameedmoneycomputer.ledger;

import lombok.RequiredArgsConstructor;
import org.hameed.hameedmoneycomputer.shared.BusinessRuleException;
import org.hameed.hameedmoneycomputer.shared.NotFoundException;
import org.hameed.hameedmoneycomputer.shared.ValidationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Posting, reversing and querying transactions between leaf accounts. */
@Service
@RequiredArgsConstructor
public class TransactionService {

    private final TransactionStore transactions;
    private final AccountStore accounts;
    private final AccountService accountService;
    private final Ledger ledger;

    /** Posts the transaction and, when it carries a fee, the fee as a second transaction. Returns them, main first. */
    @Transactional
    public List<TransactionView> createTransaction(TransactionCreateDto dto) {
        Account from = requireAccount(dto.fromAccountId(), "from");
        Account to = requireAccount(dto.toAccountId(), "to");
        Transaction main = ledger.post(Ledger.Posting.builder()
                .from(from)
                .to(to)
                .fromAmount(dto.fromAmount())
                .toAmount(dto.toAmount())
                .date(dto.date())
                .description(dto.description())
                .build());

        List<TransactionView> posted = new ArrayList<>();
        posted.add(TransactionView.from(main, null));
        BigDecimal fee = dto.fee();
        if (fee != null && fee.signum() != 0) {
            if (fee.signum() < 0) {
                throw new ValidationException("Fee must not be negative");
            }
            Account payer = from.isInternal() ? from : to.isInternal() ? to : null;
            if (payer == null) {
                throw new BusinessRuleException("A fee needs an ASSET or LIABILITY account to pay it.");
            }
            Account feeAccount = dto.feeAccountId() != null
                    ? requireFeeAccount(dto.feeAccountId(), payer)
                    : accountService.feesAccount(payer.getAsset());
            Transaction feeTx = ledger.post(Ledger.Posting.builder()
                    .from(payer)
                    .to(feeAccount)
                    .fromAmount(fee)
                    .toAmount(fee)
                    .date(dto.date())
                    .description(feeDescription(main))
                    .feeForId(main.getId())
                    .build());
            posted.add(TransactionView.from(feeTx, null));
        }
        return posted;
    }

    /** Cancels a transaction, and the fees charged on it, with reversal entries on the same dates. Returns the reversals. */
    @Transactional
    public List<TransactionView> reverse(long transactionId) {
        Transaction original = transactions.findById(transactionId)
                .orElseThrow(() -> new NotFoundException("Transaction #" + transactionId + " not found"));
        Transaction reversal = ledger.reverse(original);

        List<TransactionView> reversals = new ArrayList<>();
        reversals.add(TransactionView.from(reversal, null));
        for (Transaction fee : transactions.findFeesFor(transactionId)) {
            if (transactions.findReversalOf(fee.getId()).isEmpty()) {
                reversals.add(TransactionView.from(ledger.reverse(fee, reversal.getId()), null));
            }
        }
        return reversals;
    }

    /** Matching transactions ordered by booking date, then id. */
    public List<TransactionView> getTransactions(TransactionFilter filter) {
        Map<Long, Long> reversedBy = transactions.reversedBy();
        return transactions.find(filter).stream()
                .map(t -> TransactionView.from(t, reversedBy.get(t.getId())))
                .toList();
    }

    private Account requireAccount(Long id, String side) {
        if (id == null) {
            throw new ValidationException("The " + side + " account is required");
        }
        return accounts.findById(id)
                .orElseThrow(() -> new NotFoundException("Account with ID " + id + " not found"));
    }

    private Account requireFeeAccount(long id, Account payer) {
        Account account = requireAccount(id, "fee");
        if (account.getMasterType() != AccountType.EXPENSE || account.isFolder()
                || !Objects.equals(account.getAsset().getId(), payer.getAsset().getId())) {
            throw new BusinessRuleException("The fee account must be an EXPENSE account in " + payer.getAsset().getSymbol()
                    + "; '" + account.getName() + "' is not.");
        }
        return account;
    }

    private static String feeDescription(Transaction main) {
        String base = main.getDescription() == null || main.getDescription().isBlank()
                ? "#" + main.getId()
                : main.getDescription();
        String description = "Fee: " + base;
        return description.length() > Ledger.MAX_DESCRIPTION ? description.substring(0, Ledger.MAX_DESCRIPTION) : description;
    }
}
