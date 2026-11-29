package org.hameed.hameedmoneycomputer.store;

import org.hameed.hameedmoneycomputer.ingestion.IngestionRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

interface IngestionRuleRepository extends JpaRepository<IngestionRule, Long> {

    List<IngestionRule> findAllByOrderByPriorityDescIdDesc();

    @Query("SELECT COALESCE(MAX(r.priority), 0) FROM IngestionRule r")
    int findMaxPriority();

    boolean existsByTargetAccount_Id(Long accountId);
}
