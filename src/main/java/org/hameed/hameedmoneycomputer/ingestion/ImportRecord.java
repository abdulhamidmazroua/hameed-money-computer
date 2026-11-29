package org.hameed.hameedmoneycomputer.ingestion;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hameed.hameedmoneycomputer.ledger.Account;
import org.hameed.hameedmoneycomputer.market.Asset;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One canonical event of an import, resolved to accounts. Once posted it confirms the legs of one ledger transaction
 * that are in the source's own accounts ({@link #cashAccount} for the amount, {@link #assetAccount} for the
 * quantity). A movement between two tracked accounts is one transaction, confirmed by a record from each source.
 */
@Entity
@Table(name = "import_records", indexes = {
        @Index(name = "idx_import_record_key", columnList = "scope_account_id, record_key"),
        @Index(name = "idx_import_record_merchant", columnList = "merchant"),
        @Index(name = "idx_import_record_transaction", columnList = "transaction_id")})
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ImportRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "import_id", nullable = false)
    private Import importRun;

    /** Position in the source, e.g. the file line. */
    @Column(nullable = false)
    private int line;

    @Column(name = "event_date", nullable = false)
    private LocalDate date;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EventType type;

    @ManyToOne
    @JoinColumn(name = "asset_id")
    private Asset asset;

    @Column(precision = 24, scale = 10)
    private BigDecimal quantity;

    @Column(precision = 24, scale = 10)
    private BigDecimal amount;

    @ManyToOne
    @JoinColumn(name = "currency_id")
    private Asset currency;

    @Column(precision = 24, scale = 10)
    private BigDecimal fee;

    @Column(length = 255)
    private String reference;

    @Column(length = 500)
    private String description;

    /** The description reduced to what identifies the counterparty, for history and review groups. */
    @Column(length = 500)
    private String merchant;

    /** Identity within the source: {@code ref:<reference>}, or {@code hash:<sha256>#<occurrence>}. */
    @Column(name = "record_key", nullable = false, length = 300)
    private String recordKey;

    /** The own account its identity is unique in. */
    @ManyToOne
    @JoinColumn(name = "scope_account_id", nullable = false)
    private Account scopeAccount;

    /** The own account of {@code amount} (or that pays {@code fee}). */
    @ManyToOne
    @JoinColumn(name = "cash_account_id")
    private Account cashAccount;

    /** The own account of {@code quantity}. */
    @ManyToOne
    @JoinColumn(name = "asset_account_id")
    private Account assetAccount;

    /** The other side of a one-sided event, once known. */
    @ManyToOne
    @JoinColumn(name = "counter_account_id")
    private Account counterAccount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Resolution resolution;

    /** Already recorded by an earlier import: skipped. */
    @Column(nullable = false)
    private boolean duplicate;

    /** The transaction it confirms, once posted. */
    @Column(name = "transaction_id")
    private Long transactionId;

    /** The fee this record charged on its transaction, when posting added one. */
    @Column(name = "fee_transaction_id")
    private Long feeTransactionId;

    public boolean hasCashDelta() {
        return amount != null;
    }

    public boolean hasAssetDelta() {
        return quantity != null;
    }

    /** The movement's main own side: the amount when there is one, otherwise the quantity. */
    public Account primaryAccount() {
        return hasCashDelta() ? cashAccount : assetAccount;
    }

    public BigDecimal primaryDelta() {
        return hasCashDelta() ? amount : quantity;
    }
}
