package org.hameed.hameedmoneycomputer.store;

import lombok.RequiredArgsConstructor;
import org.hameed.hameedmoneycomputer.market.Asset;
import org.hameed.hameedmoneycomputer.market.Price;
import org.hameed.hameedmoneycomputer.market.PriceSource;
import org.hameed.hameedmoneycomputer.market.PriceStore;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
class JpaPriceStore implements PriceStore {

    private final PriceRepository repository;

    @Override
    public Price save(Price price) {
        return repository.save(price);
    }

    @Override
    public List<Price> saveAll(List<Price> prices) {
        return repository.saveAll(prices);
    }

    @Override
    public List<Price> findBetween(Asset asset, Asset currency, LocalDate from, LocalDate to) {
        return repository.findByAssetAndCurrencyAndDateBetweenOrderByDateAsc(asset, currency, from, to);
    }

    @Override
    public Optional<Price> latestOnOrBefore(Asset asset, Asset currency, LocalDate date) {
        return repository.findFirstByAssetAndCurrencyAndDateLessThanEqualOrderByDateDesc(asset, currency, date);
    }

    @Override
    public Optional<LocalDate> firstFetchedDate(Asset asset, Asset currency) {
        return repository.findFirstByAssetAndCurrencyAndSourceOrderByDateAsc(asset, currency, PriceSource.FETCHED)
                .map(Price::getDate);
    }

    @Override
    public Optional<LocalDate> lastFetchedDate(Asset asset, Asset currency) {
        return repository.findFirstByAssetAndCurrencyAndSourceOrderByDateDesc(asset, currency, PriceSource.FETCHED)
                .map(Price::getDate);
    }

    @Override
    public List<Price> latestPerPair() {
        return repository.findLatestPerPair();
    }
}
