package org.hameed.hameedmoneycomputer.ledger;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * One movement between two leaf accounts. {@code fromAmount} is in the from-account's asset and {@code toAmount} in the
 * to-account's; they are equal unless the assets differ. Posted transactions are never edited: fees are separate
 * transactions ({@link #feeForId}) and corrections are reversal entries ({@link #reversalOfId}).
 */
@Entity
@Table(name = "transactions")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 500)
    private String description;

    /** Derived from the two accounts when posted. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionKind kind;

    /** The day the transaction belongs to: a calendar date, no time or zone. */
    @Column(name = "booking_date", nullable = false)
    private LocalDate bookingDate;

    @ManyToOne
    @JoinColumn(name = "from_account_id", nullable = false)
    private Account fromAccount;

    @Column(name = "from_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal fromAmount;

    @ManyToOne
    @JoinColumn(name = "to_account_id", nullable = false)
    private Account toAccount;

    @Column(name = "to_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal toAmount;

    /**
     * For a fee: id of the transaction it was charged on. Links between transactions are plain ids, not associations,
     * so loading one transaction never pulls in a chain of others.
     */
    @Column(name = "fee_for_id")
    private Long feeForId;

    /** For a reversal entry: id of the transaction it cancels (each transaction can be reversed once). */
    @Column(name = "reversal_of_id", unique = true)
    private Long reversalOfId;

    /** How it entered the ledger. Which import records confirm it is kept by the import, not here. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TransactionOrigin origin;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
