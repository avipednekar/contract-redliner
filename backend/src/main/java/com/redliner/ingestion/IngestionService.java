package com.redliner.ingestion;

import com.redliner.agreement.Clause;
import com.redliner.agreement.ClauseRepository;
import com.redliner.agreement.DocumentVersion;
import com.redliner.agreement.DocumentVersionRepository;
import com.redliner.agreement.ExtractionStatus;
import com.redliner.common.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class IngestionService {

    private static final Logger log = LoggerFactory.getLogger(IngestionService.class);

    private final DocumentExtractor extractor;
    private final ClauseSegmenter segmenter;
    private final DocumentVersionRepository versionRepository;
    private final ClauseRepository clauseRepository;
    private final AppProperties props;

    public IngestionService(
            DocumentExtractor extractor,
            ClauseSegmenter segmenter,
            DocumentVersionRepository versionRepository,
            ClauseRepository clauseRepository,
            AppProperties props
    ) {
        this.extractor = extractor;
        this.segmenter = segmenter;
        this.versionRepository = versionRepository;
        this.clauseRepository = clauseRepository;
        this.props = props;
    }

    @Transactional
    public DocumentVersion ingestBytes(DocumentVersion version, byte[] content, String detectedMimeType) {
        try {
            DocumentExtractor.ExtractionResult result = extractor.extract(content, version.getFilename(), detectedMimeType);
            version.setPageCount(result.pageCount());

            if (result.avgCharsPerPage() < props.ingestion().minCharsPerPage()) {
                version.setExtractionStatus(ExtractionStatus.NEEDS_OCR);
                version.setErrorMessage(String.format(
                        "Only %.1f characters/page extracted (minimum %d). This document appears to be scanned or image-based and requires OCR before comparison.",
                        result.avgCharsPerPage(), props.ingestion().minCharsPerPage()
                ));
                return versionRepository.save(version);
            }

            List<ClauseSegmenter.SegmentedClause> segmented = segmenter.segment(result.pages());
            if (segmented.isEmpty()) {
                version.setExtractionStatus(ExtractionStatus.FAILED);
                version.setErrorMessage("No readable clauses could be segmented from this document.");
                return versionRepository.save(version);
            }

            clauseRepository.deleteByVersionId(version.getId());
            List<Clause> entities = new ArrayList<>(segmented.size());
            for (ClauseSegmenter.SegmentedClause sc : segmented) {
                entities.add(new Clause(
                        UUID.randomUUID(),
                        version.getId(),
                        sc.orderIndex(),
                        sc.sectionRef(),
                        sc.heading(),
                        sc.pageStart(),
                        sc.pageEnd(),
                        sc.rawText(),
                        sc.normalizedHash()
                ));
            }
            clauseRepository.saveAll(entities);
            version.setExtractionStatus(ExtractionStatus.EXTRACTED);
            version.setErrorMessage(null);
            log.info("Extracted {} clauses across {} pages for version {} ({})",
                    entities.size(), result.pageCount(), version.getId(), version.getFilename());
            return versionRepository.save(version);
        } catch (Exception e) {
            log.warn("Document extraction failed for {}: {}", version.getFilename(), e.getMessage());
            version.setExtractionStatus(ExtractionStatus.FAILED);
            version.setErrorMessage("Extraction failed: " + e.getMessage());
            return versionRepository.save(version);
        }
    }
}
