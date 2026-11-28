package org.hameed.hameedmoneycomputer.market;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;

/**
 * The price of one {@code asset} in {@code currency} on a day. At most one is stored per pair and day.
 */
@Entity
@Table(name = "prices", uniqueConstraints = @UniqueConstraint(columnNames = {"asset_id", "currency_id", "price_date"}))
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Price {

    /** Orders prices by date, then by {@link PriceSource} precedence: the greatest is the one to use. */
    public static final Comparator<Price> PRECEDENCE = Comparator.comparing(Price::getDate)
            .thenComparing(Price::getSource, Comparator.reverseOrder());

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "asset_id", nullable = false)
    private Asset asset;

    @ManyToOne
    @JoinColumn(name = "currency_id", nullable = false)
    private Asset currency;

    @Column(name = "price_date", nullable = false)
    private LocalDate date;

    /** Units of {@code currency} for one unit of {@code asset}. */
    @Column(name = "close_price", nullable = false, precision = 24, scale = 10)
    private BigDecimal close;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private PriceSource source;
}
