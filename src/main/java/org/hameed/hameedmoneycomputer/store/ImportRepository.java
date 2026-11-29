package org.hameed.hameedmoneycomputer.store;

import org.hameed.hameedmoneycomputer.ingestion.Import;
import org.hameed.hameedmoneycomputer.ingestion.ImportStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

interface ImportRepository extends JpaRepository<Import, Long> {

    List<Import> findAllByOrderByIdDesc();

    Optional<Import> findFirstByContentHashAndStatusIn(String contentHash, Collection<ImportStatus> statuses);

    boolean existsByAccount_Id(Long accountId);
}
