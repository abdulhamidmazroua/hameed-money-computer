package org.hameed.hameedmoneycomputer.store;

import org.hameed.hameedmoneycomputer.market.Asset;
import org.hameed.hameedmoneycomputer.market.Price;
import org.hameed.hameedmoneycomputer.market.PriceSource;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface PriceRepository extends JpaRepository<Price, Long> {

    List<Price> findByAssetAndCurrencyAndDateBetweenOrderByDateAsc(Asset asset, Asset currency, LocalDate from, LocalDate to);

    Optional<Price> findFirstByAssetAndCurrencyAndDateLessThanEqualOrderByDateDesc(Asset asset, Asset currency, LocalDate date);

    Optional<Price> findFirstByAssetAndCurrencyAndSourceOrderByDateAsc(Asset asset, Asset currency, PriceSource source);

    Optional<Price> findFirstByAssetAndCurrencyAndSourceOrderByDateDesc(Asset asset, Asset currency, PriceSource source);

    /** The newest price of each (asset, currency) pair. */
    @Query("""
            SELECT p FROM Price p
            WHERE p.date = (SELECT MAX(q.date) FROM Price q WHERE q.asset = p.asset AND q.currency = p.currency)
            ORDER BY p.asset.symbol, p.currency.symbol
            """)
    List<Price> findLatestPerPair();
}
