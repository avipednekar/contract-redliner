package com.redliner.agreement;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "agreements")
public class Agreement {

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(nullable = false)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "doc_type", nullable = false)
    private DocType docType;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Agreement() {}

    public Agreement(UUID id, UUID ownerId, String title, DocType docType, Instant createdAt) {
        this.id = id;
        this.ownerId = ownerId;
        this.title = title;
        this.docType = docType;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getOwnerId() { return ownerId; }
    public String getTitle() { return title; }
    public DocType getDocType() { return docType; }
    public Instant getCreatedAt() { return createdAt; }

    public void setTitle(String title) { this.title = title; }
    public void setDocType(DocType docType) { this.docType = docType; }
}
