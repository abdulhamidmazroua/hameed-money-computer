package org.hameed.hameedmoneycomputer.ingestion;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hameed.hameedmoneycomputer.ledger.Account;

import java.time.Instant;
import java.time.LocalDate;

/** One run of a source into the ledger, and its provenance. Its records hold what it read. */
@Entity
@Table(name = "imports")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Import {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Source id and version, e.g. {@code canonical} v1. */
    @Column(nullable = false, length = 100)
    private String source;

    @Column(name = "source_version", nullable = false)
    private int sourceVersion;

    /** What was read: a file name, or what an API was asked for. */
    @Column(nullable = false, length = 500)
    private String label;

    /** SHA-256 of the file, when the input was one. */
    @Column(name = "content_hash", length = 64)
    private String contentHash;

    /** The account the source reports on: a leaf, or the folder of an institution's accounts. */
    @ManyToOne
    @JoinColumn(name = "account_id", nullable = false)
    private Account account;

    @Column(name = "first_date", nullable = false)
    private LocalDate firstDate;

    @Column(name = "last_date", nullable = false)
    private LocalDate lastDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ImportStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "posted_at")
    private Instant postedAt;

    @Column(name = "undone_at")
    private Instant undoneAt;
}
