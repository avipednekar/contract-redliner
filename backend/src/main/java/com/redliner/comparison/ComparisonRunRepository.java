package com.redliner.comparison;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ComparisonRunRepository extends JpaRepository<ComparisonRun, UUID> {
    List<ComparisonRun> findByCreatedByOrderByCreatedAtDesc(UUID createdBy);
    List<ComparisonRun> findByAgreementIdAndCreatedByOrderByCreatedAtDesc(UUID agreementId, UUID createdBy);
    Optional<ComparisonRun> findByIdAndCreatedBy(UUID id, UUID createdBy);
}
