package com.redliner.agreement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgreementRepository extends JpaRepository<Agreement, UUID> {
    List<Agreement> findByOwnerIdOrderByCreatedAtDesc(UUID ownerId);
    Optional<Agreement> findByIdAndOwnerId(UUID id, UUID ownerId);
}
