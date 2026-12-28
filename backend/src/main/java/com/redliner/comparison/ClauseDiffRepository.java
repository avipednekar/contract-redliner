package com.redliner.comparison;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ClauseDiffRepository extends JpaRepository<ClauseDiff, UUID> {
    List<ClauseDiff> findByRunIdOrderBySortOrderAsc(UUID runId);
    void deleteByRunId(UUID runId);
}
