package com.redliner.agreement;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class AgreementDtos {
    private AgreementDtos() {}

    public record CreateAgreementRequest(
            @NotBlank @Size(max = 255) String title,
            DocType docType
    ) {}

    public record UpdateAgreementRequest(
            @NotBlank @Size(max = 255) String title,
            DocType docType
    ) {}

    public record AgreementResponse(
            UUID id,
            String title,
            DocType docType,
            long versionCount,
            Instant createdAt
    ) {}

    public record VersionResponse(
            UUID id,
            UUID agreementId,
            int versionNumber,
            String filename,
            String mimeType,
            String contentHash,
            long fileSizeBytes,
            Integer pageCount,
            ExtractionStatus extractionStatus,
            String errorMessage,
            long clauseCount,
            boolean duplicateOfExisting,
            Instant createdAt
    ) {}

    public record ClauseResponse(
            UUID id,
            int orderIndex,
            String sectionRef,
            String heading,
            Integer pageStart,
            Integer pageEnd,
            String citation,
            String rawText,
            String normalizedHash
    ) {
        public static ClauseResponse from(Clause c) {
            return new ClauseResponse(
                    c.getId(), c.getOrderIndex(), c.getSectionRef(), c.getHeading(),
                    c.getPageStart(), c.getPageEnd(), c.citation(), c.getRawText(), c.getNormalizedHash()
            );
        }
    }
}
