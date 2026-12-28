package com.redliner.agreement;

import com.redliner.common.ApiException;
import com.redliner.common.AppProperties;
import com.redliner.ingestion.DocumentExtractor;
import com.redliner.ingestion.IngestionService;
import com.redliner.ingestion.TextNormalizer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class AgreementService {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "docx", "doc", "rtf", "txt", "md");

    private final AgreementRepository agreementRepository;
    private final DocumentVersionRepository versionRepository;
    private final ClauseRepository clauseRepository;
    private final FileStorage fileStorage;
    private final DocumentExtractor documentExtractor;
    private final IngestionService ingestionService;
    private final AppProperties props;

    public AgreementService(
            AgreementRepository agreementRepository,
            DocumentVersionRepository versionRepository,
            ClauseRepository clauseRepository,
            FileStorage fileStorage,
            DocumentExtractor documentExtractor,
            IngestionService ingestionService,
            AppProperties props
    ) {
        this.agreementRepository = agreementRepository;
        this.versionRepository = versionRepository;
        this.clauseRepository = clauseRepository;
        this.fileStorage = fileStorage;
        this.documentExtractor = documentExtractor;
        this.ingestionService = ingestionService;
        this.props = props;
    }

    @Transactional
    public AgreementDtos.AgreementResponse create(UUID ownerId, AgreementDtos.CreateAgreementRequest req) {
        Agreement agreement = new Agreement(
                UUID.randomUUID(),
                ownerId,
                req.title().trim(),
                req.docType() == null ? DocType.OTHER : req.docType(),
                Instant.now()
        );
        agreementRepository.save(agreement);
        return toResponse(agreement);
    }

    @Transactional(readOnly = true)
    public List<AgreementDtos.AgreementResponse> list(UUID ownerId) {
        return agreementRepository.findByOwnerIdOrderByCreatedAtDesc(ownerId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public AgreementDtos.AgreementResponse get(UUID ownerId, UUID agreementId) {
        return toResponse(requireOwned(ownerId, agreementId));
    }

    @Transactional
    public AgreementDtos.AgreementResponse update(UUID ownerId, UUID agreementId, AgreementDtos.UpdateAgreementRequest req) {
        Agreement agreement = requireOwned(ownerId, agreementId);
        agreement.setTitle(req.title().trim());
        if (req.docType() != null) {
            agreement.setDocType(req.docType());
        }
        return toResponse(agreementRepository.save(agreement));
    }

    @Transactional
    public void delete(UUID ownerId, UUID agreementId) {
        Agreement agreement = requireOwned(ownerId, agreementId);
        List<DocumentVersion> versions = versionRepository.findByAgreementIdOrderByVersionNumberAsc(agreementId);
        for (DocumentVersion v : versions) {
            fileStorage.delete(v.getStorageKey());
        }
        agreementRepository.delete(agreement);
    }

    @Transactional
    public AgreementDtos.VersionResponse uploadVersion(UUID ownerId, UUID agreementId, MultipartFile file) {
        Agreement agreement = requireOwned(ownerId, agreementId);
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("EMPTY_FILE", "Please select a non-empty file to upload");
        }
        if (file.getSize() > props.storage().maxUploadBytes()) {
            throw ApiException.badRequest("FILE_TOO_LARGE", "File exceeds maximum allowed size");
        }

        String originalName = sanitizeFilename(file.getOriginalFilename());
        String ext = extractExtension(originalName);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw ApiException.badRequest("UNSUPPORTED_FILE_TYPE",
                    "Unsupported file type. Upload PDF, DOCX, DOC, RTF, or TXT files.");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw ApiException.badRequest("READ_FAILED", "Could not read uploaded file");
        }

        return saveVersionFromBytes(agreement, originalName, ext, bytes);
    }

    @Transactional
    public AgreementDtos.VersionResponse saveVersionFromBytes(Agreement agreement, String originalName, String ext, byte[] bytes) {
        String contentHash = TextNormalizer.sha256Hex(bytes);
        boolean duplicate = versionRepository
                .findFirstByAgreementIdAndContentHash(agreement.getId(), contentHash)
                .isPresent();

        String detectedMime = documentExtractor.detectMimeType(bytes, originalName);
        String storageKey;
        try {
            storageKey = fileStorage.store(ext, new ByteArrayInputStream(bytes));
        } catch (IOException e) {
            throw new IllegalStateException("Failed to persist uploaded file", e);
        }

        int nextVersion = versionRepository.findMaxVersionNumber(agreement.getId()) + 1;
        DocumentVersion version = new DocumentVersion(
                UUID.randomUUID(),
                agreement.getId(),
                nextVersion,
                originalName,
                storageKey,
                detectedMime,
                contentHash,
                bytes.length,
                ExtractionStatus.PENDING,
                Instant.now()
        );
        versionRepository.save(version);
        version = ingestionService.ingestBytes(version, bytes, detectedMime);

        return toVersionResponse(version, duplicate);
    }

    @Transactional(readOnly = true)
    public List<AgreementDtos.VersionResponse> listVersions(UUID ownerId, UUID agreementId) {
        requireOwned(ownerId, agreementId);
        return versionRepository.findByAgreementIdOrderByVersionNumberAsc(agreementId)
                .stream()
                .map(v -> toVersionResponse(v, false))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AgreementDtos.ClauseResponse> listClauses(UUID ownerId, UUID agreementId, UUID versionId) {
        requireOwned(ownerId, agreementId);
        DocumentVersion version = versionRepository.findByIdAndAgreementId(versionId, agreementId)
                .orElseThrow(() -> ApiException.notFound("Document version not found"));
        return clauseRepository.findByVersionIdOrderByOrderIndexAsc(version.getId())
                .stream()
                .map(AgreementDtos.ClauseResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public Agreement requireOwned(UUID ownerId, UUID agreementId) {
        return agreementRepository.findByIdAndOwnerId(agreementId, ownerId)
                .orElseThrow(() -> ApiException.notFound("Agreement not found"));
    }

    private AgreementDtos.AgreementResponse toResponse(Agreement a) {
        long versionCount = versionRepository.findByAgreementIdOrderByVersionNumberAsc(a.getId()).size();
        return new AgreementDtos.AgreementResponse(a.getId(), a.getTitle(), a.getDocType(), versionCount, a.getCreatedAt());
    }

    private AgreementDtos.VersionResponse toVersionResponse(DocumentVersion v, boolean duplicate) {
        long clauseCount = clauseRepository.countByVersionId(v.getId());
        return new AgreementDtos.VersionResponse(
                v.getId(), v.getAgreementId(), v.getVersionNumber(), v.getFilename(),
                v.getMimeType(), v.getContentHash(), v.getFileSizeBytes(), v.getPageCount(),
                v.getExtractionStatus(), v.getErrorMessage(), clauseCount, duplicate, v.getCreatedAt()
        );
    }

    private String sanitizeFilename(String name) {
        if (name == null || name.isBlank()) return "document.txt";
        String base = name.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) base = base.substring(slash + 1);
        return base.length() > 200 ? base.substring(base.length() - 200) : base;
    }

    private String extractExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) return "";
        return filename.substring(dot + 1).toLowerCase();
    }
}
