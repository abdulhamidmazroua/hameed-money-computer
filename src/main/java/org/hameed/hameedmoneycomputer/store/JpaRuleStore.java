package org.hameed.hameedmoneycomputer.store;

import lombok.RequiredArgsConstructor;
import org.hameed.hameedmoneycomputer.ingestion.IngestionRule;
import org.hameed.hameedmoneycomputer.ingestion.RuleStore;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
class JpaRuleStore implements RuleStore {

    private final IngestionRuleRepository repository;

    @Override
    public IngestionRule save(IngestionRule rule) {
        return repository.save(rule);
    }

    @Override
    public List<IngestionRule> findAllOrdered() {
        return repository.findAllByOrderByPriorityDescIdDesc();
    }

    @Override
    public int maxPriority() {
        return repository.findMaxPriority();
    }

    @Override
    public boolean targets(long accountId) {
        return repository.existsByTargetAccount_Id(accountId);
    }
}
