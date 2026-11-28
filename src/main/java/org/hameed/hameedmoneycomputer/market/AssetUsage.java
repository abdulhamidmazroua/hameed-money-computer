package org.hameed.hameedmoneycomputer.market;

import java.time.LocalDate;
import java.util.List;

/** Which assets the ledger uses, so prices are tracked only for those. Implemented by the ledger. */
public interface AssetUsage {

    /** Every asset held by a non-system leaf account. */
    List<Use> usedAssets();

    /** @param firstUse date of the first transaction in the asset; null when it has none yet */
    record Use(Asset asset, LocalDate firstUse) {}
}
