package org.hameed.hameedmoneycomputer.store;

import org.hameed.hameedmoneycomputer.ledger.Account;
import org.hameed.hameedmoneycomputer.ledger.SystemRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AccountRepository extends JpaRepository<Account, Long>, JpaSpecificationExecutor<Account> {

    Optional<Account> findByNameIgnoreCase(String name);

    @Query("select a from Account a where a.asset.id is not null")
    List<Account> getLeafAccounts();

    boolean existsByParent_Id(Long parentId);

    Optional<Account> findByAsset_IdAndSystemRole(Long assetId, SystemRole systemRole);

}
