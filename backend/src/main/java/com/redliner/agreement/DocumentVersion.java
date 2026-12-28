package com.redliner.agreement;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "document_versions")
public class DocumentVersion {

    @Id
    private UUID id;

    @Column(name = "agreement_id", nullable = false)
    private UUID agreementId;

    @Column(name = "version_number", nullable = false)
    private int versionNumber;

    @Column(nullable = false)
    private String filename;

    @Column(name = "storage_key", nullable = false)
    private String storageKey;

    @Column(name = "mime_type")
    private String mimeType;

    @Column(name = "content_hash", nullable = false)
    private String contentHash;

    @Column(name = "file_size_bytes", nullable = false)
    private long fileSizeBytes;

    @Column(name = "page_count")
    private Integer pageCount;

    @Enumerated(EnumType.STRING)
    @Column(name = "extraction_status", nullable = false)
    private ExtractionStatus extractionStatus;

    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected DocumentVersion() {}

    public DocumentVersion(
            UUID id,
            UUID agreementId,
            int versionNumber,
            String filename,
            String storageKey,
            String mimeType,
            String contentHash,
            long fileSizeBytes,
            ExtractionStatus extractionStatus,
            Instant createdAt
    ) {
        this.id = id;
        this.agreementId = agreementId;
        this.versionNumber = versionNumber;
        this.filename = filename;
        this.storageKey = storageKey;
        this.mimeType = mimeType;
        this.contentHash = contentHash;
        this.fileSizeBytes = fileSizeBytes;
        this.extractionStatus = extractionStatus;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getAgreementId() { return agreementId; }
    public int getVersionNumber() { return versionNumber; }
    public String getFilename() { return filename; }
    public String getStorageKey() { return storageKey; }
    public String getMimeType() { return mimeType; }
    public String getContentHash() { return contentHash; }
    public long getFileSizeBytes() { return fileSizeBytes; }
    public Integer getPageCount() { return pageCount; }
    public ExtractionStatus getExtractionStatus() { return extractionStatus; }
    public String getErrorMessage() { return errorMessage; }
    public Instant getCreatedAt() { return createdAt; }

    public void setPageCount(Integer pageCount) { this.pageCount = pageCount; }
    public void setExtractionStatus(ExtractionStatus extractionStatus) { this.extractionStatus = extractionStatus; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
}
