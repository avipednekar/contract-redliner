package com.redliner.agreement;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentVersionRepository extends JpaRepository<DocumentVersion, UUID> {
    List<DocumentVersion> findByAgreementIdOrderByVersionNumberAsc(UUID agreementId);
    Optional<DocumentVersion> findByIdAndAgreementId(UUID id, UUID agreementId);

    @Query("SELECT COALESCE(MAX(v.versionNumber), 0) FROM DocumentVersion v WHERE v.agreementId = :agreementId")
    int findMaxVersionNumber(UUID agreementId);

    Optional<DocumentVersion> findFirstByAgreementIdAndContentHash(UUID agreementId, String contentHash);
}
