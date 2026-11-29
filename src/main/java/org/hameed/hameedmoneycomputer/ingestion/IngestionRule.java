package org.hameed.hameedmoneycomputer.ingestion;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hameed.hameedmoneycomputer.ledger.Account;

import java.time.Instant;

/**
 * Classifies a one-sided record: when {@code matchPattern} (a case-insensitive regular expression) is found in its
 * description or merchant, its other side is {@code targetAccount}. Rules are tried by priority, highest first.
 */
@Entity
@Table(name = "ingestion_rules")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class IngestionRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_pattern", nullable = false, length = 255)
    private String matchPattern;

    @ManyToOne
    @JoinColumn(name = "target_account_id", nullable = false)
    private Account targetAccount;

    @Column(nullable = false)
    private int priority;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
