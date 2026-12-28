package com.redliner.agreement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ClauseRepository extends JpaRepository<Clause, UUID> {
    List<Clause> findByVersionIdOrderByOrderIndexAsc(UUID versionId);
    long countByVersionId(UUID versionId);
    void deleteByVersionId(UUID versionId);
}
