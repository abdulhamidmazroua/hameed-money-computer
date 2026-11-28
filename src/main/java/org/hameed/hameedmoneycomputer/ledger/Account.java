package org.hameed.hameedmoneycomputer.ledger;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hameed.hameedmoneycomputer.market.Asset;

import java.time.Instant;

@Entity
@Table(name = "accounts")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "master_type", nullable = false)
    private AccountType masterType;

    @ManyToOne
    @JoinColumn(name = "parent_id")
    private Account parent;

    /**
     * Null for organizational (folder) nodes; non-null only for leaf accounts, whose balances and transactions are
     * denominated in this asset.
     */
    @ManyToOne
    @JoinColumn(name = "asset_id")
    private Asset asset;

    /** Set on the accounts HMC uses automatically (one per asset and role); null for everything else. */
    @Enumerated(EnumType.STRING)
    @Column(name = "system_role", length = 30)
    private SystemRole systemRole;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** ASSET and LIABILITY accounts are internal (what you own and owe); the others are external. */
    public boolean isInternal() {
        return masterType.isInternal();
    }

    public boolean isFolder() {
        return asset == null;
    }
}
