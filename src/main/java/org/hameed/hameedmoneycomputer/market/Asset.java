package org.hameed.hameedmoneycomputer.market;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Anything an account can hold: a currency, a security, a commodity, property. */
@Entity
@Table(name = "assets", uniqueConstraints = @UniqueConstraint(columnNames = {"symbol", "category"}))
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Asset {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(nullable = false, length = 20)
    private String symbol;

    @Column(nullable = false, length = 50)
    @Enumerated(EnumType.STRING)
    private AssetCategory category;

    /** The currency this asset is priced in (e.g. USD for a NYSE stock); null for currencies themselves. */
    @ManyToOne
    @JoinColumn(name = "currency_id")
    private Asset currency;

    @Column(name = "is_tradable", nullable = false)
    private Boolean isTradable;

    public boolean isCurrency() {
        return category == AssetCategory.CASH;
    }

    /** The currency this asset's prices are in: the asset itself for a currency, {@link #currency} otherwise. */
    public Asset pricingCurrency() {
        return isCurrency() ? this : currency;
    }
}
