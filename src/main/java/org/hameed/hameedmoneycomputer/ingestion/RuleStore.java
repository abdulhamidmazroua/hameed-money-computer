package org.hameed.hameedmoneycomputer.ingestion;

import java.util.List;

/** Persistence port for ingestion rules. */
public interface RuleStore {

    IngestionRule save(IngestionRule rule);

    /** In the order they are tried: highest priority first. */
    List<IngestionRule> findAllOrdered();

    int maxPriority();

    boolean targets(long accountId);
}
