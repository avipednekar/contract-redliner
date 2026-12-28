package com.redliner.comparison;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.redliner.agreement.*;
import com.redliner.analysis.AnalysisModels;
import com.redliner.analysis.DiffAnalyzer;
import com.redliner.common.ApiException;
import com.redliner.common.AppProperties;
import com.redliner.diff.DiffModels;
import com.redliner.matching.EmbeddingProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.*;

@Service
public class ComparisonService {

    private final ComparisonRunRepository runRepository;
    private final ClauseDiffRepository diffRepository;
    private final AgreementRepository agreementRepository;
    private final DocumentVersionRepository versionRepository;
    private final ClauseRepository clauseRepository;
    private final ComparisonPipelineService pipelineService;
    private final SseBroadcaster sseBroadcaster;
    private final DiffAnalyzer diffAnalyzer;
    private final EmbeddingProvider embeddingProvider;
    private final ObjectMapper objectMapper;
    private final AppProperties props;

    public ComparisonService(
            ComparisonRunRepository runRepository,
            ClauseDiffRepository diffRepository,
            AgreementRepository agreementRepository,
            DocumentVersionRepository versionRepository,
            ClauseRepository clauseRepository,
            ComparisonPipelineService pipelineService,
            SseBroadcaster sseBroadcaster,
            DiffAnalyzer diffAnalyzer,
            EmbeddingProvider embeddingProvider,
            ObjectMapper objectMapper,
            AppProperties props
    ) {
        this.runRepository = runRepository;
        this.diffRepository = diffRepository;
        this.agreementRepository = agreementRepository;
        this.versionRepository = versionRepository;
        this.clauseRepository = clauseRepository;
        this.pipelineService = pipelineService;
        this.sseBroadcaster = sseBroadcaster;
        this.diffAnalyzer = diffAnalyzer;
        this.embeddingProvider = embeddingProvider;
        this.objectMapper = objectMapper;
        this.props = props;
    }

    public ComparisonDtos.ComparisonRunResponse start(UUID userId, ComparisonDtos.StartComparisonRequest req) {
        if (req.baseVersionId().equals(req.targetVersionId())) {
            throw ApiException.badRequest("SAME_VERSION", "Please choose two different versions to compare");
        }
        DocumentVersion base = versionRepository.findById(req.baseVersionId())
                .orElseThrow(() -> ApiException.notFound("Base version not found"));
        DocumentVersion target = versionRepository.findById(req.targetVersionId())
                .orElseThrow(() -> ApiException.notFound("Target version not found"));

        if (!base.getAgreementId().equals(target.getAgreementId())) {
            throw ApiException.badRequest("AGREEMENT_MISMATCH", "Both versions must belong to the same agreement");
        }
        Agreement agreement = agreementRepository.findByIdAndOwnerId(base.getAgreementId(), userId)
                .orElseThrow(() -> ApiException.notFound("Agreement not found"));

        if (base.getExtractionStatus() != ExtractionStatus.EXTRACTED) {
            throw ApiException.badRequest("BASE_NOT_READY", "Base version is not ready for comparison: " + base.getExtractionStatus());
        }
        if (target.getExtractionStatus() != ExtractionStatus.EXTRACTED) {
            throw ApiException.badRequest("TARGET_NOT_READY", "Target version is not ready for comparison: " + target.getExtractionStatus());
        }

        ComparisonRun run = createRunEntity(agreement, userId, base, target);
        pipelineService.executeAsync(run.getId());
        return toRunResponse(run, agreement, base, target);
    }

    @Transactional
    public ComparisonRun createRunEntity(Agreement agreement, UUID userId, DocumentVersion base, DocumentVersion target) {
        ComparisonRun run = new ComparisonRun(
                UUID.randomUUID(),
                agreement.getId(),
                userId,
                base.getId(),
                target.getId(),
                props.analysis().provider(),
                props.analysis().chatModel(),
                embeddingProvider.modelId(),
                Instant.now()
        );
        return runRepository.save(run);
    }

    @Transactional(readOnly = true)
    public List<ComparisonDtos.ComparisonRunResponse> listRuns(UUID userId, UUID agreementId) {
        List<ComparisonRun> runs = agreementId == null
                ? runRepository.findByCreatedByOrderByCreatedAtDesc(userId)
                : runRepository.findByAgreementIdAndCreatedByOrderByCreatedAtDesc(agreementId, userId);

        return runs.stream().map(this::enrichRunResponse).toList();
    }

    @Transactional(readOnly = true)
    public ComparisonDtos.ComparisonRunResponse getRun(UUID userId, UUID runId) {
        return enrichRunResponse(requireOwnedRun(userId, runId));
    }

    public SseEmitter subscribe(UUID userId, UUID runId) {
        ComparisonRun run = requireOwnedRun(userId, runId);
        ComparisonDtos.ProgressEvent snapshot = new ComparisonDtos.ProgressEvent(
                run.getId(), run.getStatus(), run.getProgressPct(),
                run.getErrorMessage() != null ? run.getErrorMessage()
                        : (run.getSummary() != null ? run.getSummary() : "Status: " + run.getStatus()),
                run.getOverallRisk()
        );
        return sseBroadcaster.subscribe(runId, snapshot);
    }

    @Transactional(readOnly = true)
    public List<ComparisonDtos.ClauseDiffResponse> listDiffs(
            UUID userId,
            UUID runId,
            AnalysisModels.Severity minSeverity,
            boolean hideCosmetic,
            AnalysisModels.Category category,
            DiffModels.ChangeType changeType,
            String search
    ) {
        ComparisonRun run = requireOwnedRun(userId, runId);
        Map<UUID, Clause> clauseMap = loadClauseMap(run);
        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);

        return diffRepository.findByRunIdOrderBySortOrderAsc(runId).stream()
                .filter(d -> !hideCosmetic || !d.isCosmetic())
                .filter(d -> category == null || d.getCategory() == category)
                .filter(d -> changeType == null || d.getChangeType() == changeType)
                .filter(d -> minSeverity == null || (d.getSeverity() != null && d.getSeverity().rank() >= minSeverity.rank()))
                .map(d -> toDiffResponse(d, clauseMap))
                .filter(r -> q.isEmpty() || matchesQuery(r, q))
                .sorted((a, b) -> {
                    int sa = a.severity() == null ? 0 : a.severity().rank();
                    int sb = b.severity() == null ? 0 : b.severity().rank();
                    int cmp = Integer.compare(sb, sa);
                    if (cmp != 0) return cmp;
                    return Boolean.compare(a.isCosmetic(), b.isCosmetic());
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public ComparisonDtos.PushbackEmailResponse generatePushbackEmail(
            UUID userId,
            UUID runId,
            ComparisonDtos.PushbackEmailRequest req
    ) {
        ComparisonRun run = requireOwnedRun(userId, runId);
        ComparisonDtos.ComparisonRunResponse runMeta = enrichRunResponse(run);
        Map<UUID, Clause> clauseMap = loadClauseMap(run);
        AnalysisModels.EmailTone tone = req.tone() == null ? AnalysisModels.EmailTone.COLLABORATIVE : req.tone();

        Set<UUID> selectedIds = req.diffIds() == null ? Set.of() : new HashSet<>(req.diffIds());
        List<ClauseDiff> allDiffs = diffRepository.findByRunIdOrderBySortOrderAsc(runId);

        List<ClauseDiff> chosen = allDiffs.stream()
                .filter(d -> {
                    if (!selectedIds.isEmpty()) return selectedIds.contains(d.getId());
                    return !d.isCosmetic() && d.getSeverity() != null && d.getSeverity().rank() >= AnalysisModels.Severity.HIGH.rank();
                })
                .sorted(Comparator.comparingInt((ClauseDiff d) -> d.getSeverity() == null ? 0 : d.getSeverity().rank()).reversed())
                .toList();

        if (chosen.isEmpty()) {
            // Fall back to all non-cosmetic diffs if none were HIGH/CRITICAL
            chosen = allDiffs.stream().filter(d -> !d.isCosmetic()).toList();
        }
        if (chosen.isEmpty()) {
            throw ApiException.badRequest("NO_MATERIAL_DIFFS", "No material changes available to draft a pushback email.");
        }

        List<AnalysisModels.PushbackItem> items = chosen.stream().map(d -> {
            Clause base = d.getBaseClauseId() == null ? null : clauseMap.get(d.getBaseClauseId());
            Clause target = d.getTargetClauseId() == null ? null : clauseMap.get(d.getTargetClauseId());
            String citation = formatCitation(base, target, runMeta.baseVersionNumber(), runMeta.targetVersionNumber());
            String heading = target != null && target.getHeading() != null ? target.getHeading()
                    : (base != null ? base.getHeading() : "Clause");
            return new AnalysisModels.PushbackItem(
                    citation,
                    heading,
                    d.getSeverity() == null ? AnalysisModels.Severity.MEDIUM : d.getSeverity(),
                    d.getCategory() == null ? AnalysisModels.Category.OTHER : d.getCategory(),
                    d.getPlainSummary(),
                    d.getPushbackSuggestion(),
                    fromJson(d.getNumericDeltasJson(), new TypeReference<List<DiffModels.NumericDelta>>() {}, List.of())
            );
        }).toList();

        String email = diffAnalyzer.generatePushbackEmail(
                runMeta.agreementTitle(), runMeta.baseVersionNumber(), runMeta.targetVersionNumber(), tone, items
        );
        return new ComparisonDtos.PushbackEmailResponse(email, items.size(), tone);
    }

    @Transactional(readOnly = true)
    public ComparisonRun requireOwnedRun(UUID userId, UUID runId) {
        return runRepository.findByIdAndCreatedBy(runId, userId)
                .orElseThrow(() -> ApiException.notFound("Comparison run not found"));
    }

    private ComparisonDtos.ComparisonRunResponse enrichRunResponse(ComparisonRun run) {
        Agreement agreement = agreementRepository.findById(run.getAgreementId()).orElse(null);
        DocumentVersion base = versionRepository.findById(run.getBaseVersionId()).orElse(null);
        DocumentVersion target = versionRepository.findById(run.getTargetVersionId()).orElse(null);
        return toRunResponse(run, agreement, base, target);
    }

    private ComparisonDtos.ComparisonRunResponse toRunResponse(
            ComparisonRun run, Agreement agreement, DocumentVersion base, DocumentVersion target
    ) {
        ComparisonDtos.RunStats stats = fromJson(
                run.getStatsJson(), new TypeReference<ComparisonDtos.RunStats>() {}, null
        );
        return new ComparisonDtos.ComparisonRunResponse(
                run.getId(),
                run.getAgreementId(),
                agreement == null ? "Agreement" : agreement.getTitle(),
                run.getBaseVersionId(),
                base == null ? 0 : base.getVersionNumber(),
                run.getTargetVersionId(),
                target == null ? 0 : target.getVersionNumber(),
                run.getStatus(),
                run.getProgressPct(),
                run.getOverallRisk(),
                run.getSummary(),
                run.getErrorMessage(),
                run.getAiProvider(),
                run.getAiModel(),
                run.getEmbeddingModel(),
                stats,
                run.getCreatedAt(),
                run.getCompletedAt()
        );
    }

    private Map<UUID, Clause> loadClauseMap(ComparisonRun run) {
        Map<UUID, Clause> map = new HashMap<>();
        clauseRepository.findByVersionIdOrderByOrderIndexAsc(run.getBaseVersionId()).forEach(c -> map.put(c.getId(), c));
        clauseRepository.findByVersionIdOrderByOrderIndexAsc(run.getTargetVersionId()).forEach(c -> map.put(c.getId(), c));
        return map;
    }

    private ComparisonDtos.ClauseDiffResponse toDiffResponse(ClauseDiff d, Map<UUID, Clause> clauseMap) {
        Clause base = d.getBaseClauseId() == null ? null : clauseMap.get(d.getBaseClauseId());
        Clause target = d.getTargetClauseId() == null ? null : clauseMap.get(d.getTargetClauseId());
        return new ComparisonDtos.ClauseDiffResponse(
                d.getId(),
                d.getChangeType(),
                d.getSimilarityScore(),
                d.isCosmetic(),
                d.getCategory(),
                d.getSeverity(),
                d.getFavors(),
                d.getPlainSummary(),
                d.getRiskExplanation(),
                d.getPushbackSuggestion(),
                base == null ? null : toRefView(base),
                target == null ? null : toRefView(target),
                fromJson(d.getNumericDeltasJson(), new TypeReference<List<DiffModels.NumericDelta>>() {}, List.of()),
                fromJson(d.getKeywordTrapsJson(), new TypeReference<List<DiffModels.KeywordTrap>>() {}, List.of()),
                fromJson(d.getWordDiffJson(), new TypeReference<List<DiffModels.WordDiffToken>>() {}, List.of())
        );
    }

    private ComparisonDtos.ClauseRefView toRefView(Clause c) {
        return new ComparisonDtos.ClauseRefView(
                c.getId(), c.getOrderIndex(), c.getSectionRef(), c.getHeading(),
                c.getPageStart(), c.getPageEnd(), c.citation(), c.getRawText()
        );
    }

    private boolean matchesQuery(ComparisonDtos.ClauseDiffResponse r, String q) {
        return contains(r.plainSummary(), q)
                || contains(r.riskExplanation(), q)
                || (r.baseClause() != null && (contains(r.baseClause().heading(), q) || contains(r.baseClause().rawText(), q)))
                || (r.targetClause() != null && (contains(r.targetClause().heading(), q) || contains(r.targetClause().rawText(), q)));
    }

    private boolean contains(String s, String q) {
        return s != null && s.toLowerCase(Locale.ROOT).contains(q);
    }

    private String formatCitation(Clause base, Clause target, int baseVer, int targetVer) {
        if (base != null && target != null) {
            return "v" + baseVer + " " + base.citation() + " ↔ v" + targetVer + " " + target.citation();
        }
        if (target != null) return "v" + targetVer + " " + target.citation() + " (added)";
        if (base != null) return "v" + baseVer + " " + base.citation() + " (removed)";
        return "Clause";
    }

    private <T> T fromJson(String json, TypeReference<T> ref, T fallback) {
        if (json == null || json.isBlank()) return fallback;
        try {
            return objectMapper.readValue(json, ref);
        } catch (Exception e) {
            return fallback;
        }
    }
}
