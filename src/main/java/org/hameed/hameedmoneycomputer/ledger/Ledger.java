package org.hameed.hameedmoneycomputer.ledger;

import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.hameed.hameedmoneycomputer.shared.BusinessRuleException;
import org.hameed.hameedmoneycomputer.shared.ValidationException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;

/**
 * The only writer of transactions. Every posting, whether manual, system or imported, is validated here, gets its
 * kind from the account types, and is stamped with the creation time.
 */
@Component
@RequiredArgsConstructor
public class Ledger {

    static final String MANUAL_SOURCE = "MANUAL_ENTRY";
    static final int MAX_DESCRIPTION = 500;

    private final TransactionStore transactions;
    private final SourceSystemStore sources;
    private final Clock clock;

    /**
     * A transaction to post. {@code fromAmount} is in the from-account's asset and {@code toAmount} in the
     * to-account's. {@code source} defaults to manual entry.
     */
    @Builder
    public record Posting(Account from, Account to, BigDecimal fromAmount, BigDecimal toAmount, LocalDate date,
                          String description, SourceSystem source, String externalRef, Map<String, String> metadata,
                          Long feeForId, Long reversalOfId) {
    }

    public Transaction post(Posting p) {
        requireLeaf(p.from(), "from");
        requireLeaf(p.to(), "to");
        if (Objects.equals(p.from().getId(), p.to().getId())) {
            throw new BusinessRuleException("From and to are the same account: '" + p.from().getName() + "'");
        }
        if (p.date() == null) {
            throw new ValidationException("Transaction date is required");
        }
        if (p.date().getYear() < 1 || p.date().getYear() > 9999) {
            throw new ValidationException("Transaction date " + p.date() + " is out of range");
        }
        requirePositive(p.fromAmount(), "From amount");
        requirePositive(p.toAmount(), "To amount");
        boolean sameAsset = Objects.equals(p.from().getAsset().getId(), p.to().getAsset().getId());
        if (sameAsset && p.fromAmount().compareTo(p.toAmount()) != 0) {
            throw new BusinessRuleException("Both sides are in " + p.from().getAsset().getSymbol()
                    + ", so the amounts must match (" + p.fromAmount().toPlainString() + " vs " + p.toAmount().toPlainString()
                    + "). Record fees separately.");
        }
        String description = p.description() == null ? "" : p.description().strip();
        if (description.length() > MAX_DESCRIPTION) {
            throw new ValidationException("Description is longer than " + MAX_DESCRIPTION + " characters");
        }

        return transactions.save(Transaction.builder()
                .description(description)
                .kind(TransactionKind.of(p.from(), p.to()))
                .bookingDate(p.date())
                .fromAccount(p.from())
                .toAccount(p.to())
                .fromAmount(p.fromAmount())
                .toAmount(p.toAmount())
                .feeForId(p.feeForId())
                .reversalOfId(p.reversalOfId())
                .externalRefId(p.externalRef())
                .sourceSystem(p.source() != null ? p.source() : manualSource())
                .metadata(p.metadata())
                .createdAt(clock.instant())
                .build());
    }

    /**
     * Posts the mirror image of {@code original} on the same date, so balances and reports for that day exclude both.
     * Fees charged on the original are not included; reverse them separately.
     */
    public Transaction reverse(Transaction original) {
        return reverse(original, null);
    }

    /** As {@link #reverse(Transaction)}; {@code feeForId} links a reversed fee to the reversal of its transaction. */
    public Transaction reverse(Transaction original, Long feeForId) {
        if (original.getReversalOfId() != null) {
            throw new BusinessRuleException("Transaction #" + original.getId() + " is itself a reversal (of #"
                    + original.getReversalOfId() + ") and cannot be reversed.");
        }
        transactions.findReversalOf(original.getId()).ifPresent(r -> {
            throw new BusinessRuleException("Transaction #" + original.getId() + " was already reversed by #" + r.getId() + ".");
        });
        String description = "Reversal of #" + original.getId() + ": " + original.getDescription();
        return post(Posting.builder()
                .from(original.getToAccount())
                .to(original.getFromAccount())
                .fromAmount(original.getToAmount())
                .toAmount(original.getFromAmount())
                .date(original.getBookingDate())
                .description(description.length() > MAX_DESCRIPTION ? description.substring(0, MAX_DESCRIPTION) : description)
                .feeForId(feeForId)
                .reversalOfId(original.getId())
                .build());
    }

    SourceSystem manualSource() {
        return sources.findByCode(MANUAL_SOURCE)
                .orElseThrow(() -> new BusinessRuleException(MANUAL_SOURCE + " source system not found in seed data."));
    }

    private static void requireLeaf(Account account, String side) {
        if (account == null) {
            throw new ValidationException("The " + side + " account is required");
        }
        if (account.isFolder()) {
            throw new BusinessRuleException("'" + account.getName() + "' is a folder; only leaf accounts (with an asset) can post transactions.");
        }
    }

    private static void requirePositive(BigDecimal amount, String label) {
        if (amount == null || amount.signum() <= 0) {
            throw new ValidationException(label + " must be greater than zero");
        }
    }
}
