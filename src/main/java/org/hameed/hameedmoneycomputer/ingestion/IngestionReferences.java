package org.hameed.hameedmoneycomputer.ingestion;

import org.hameed.hameedmoneycomputer.ledger.Account;
import org.hameed.hameedmoneycomputer.ledger.AccountReferences;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** Accounts that rules target or imports refer to can't be deleted. */
@Component
class IngestionReferences implements AccountReferences {

    private final ImportStore imports;
    private final RuleStore rules;

    IngestionReferences(ImportStore imports, RuleStore rules) {
        this.imports = imports;
        this.rules = rules;
    }

    @Override
    public Optional<String> blockingReason(Account account) {
        if (rules.targets(account.getId())) {
            return Optional.of("ingestion rules target it.");
        }
        if (imports.referencesAccount(account.getId())) {
            return Optional.of("imports refer to it.");
        }
        return Optional.empty();
    }
}
