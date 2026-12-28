package com.redliner.comparison;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.redliner.agreement.Clause;
import com.redliner.agreement.ClauseRepository;
import com.redliner.analysis.AnalysisModels;
import com.redliner.analysis.DiffAnalyzer;
import com.redliner.analysis.RiskScorer;
import com.redliner.common.AppProperties;
import com.redliner.diff.DiffModels;
import com.redliner.diff.LegalKeywordTrapDetector;
import com.redliner.diff.NumericDeltaExtractor;
import com.redliner.diff.WordDiffService;
import com.redliner.matching.BipartiteAligner;
import com.redliner.matching.ClauseEmbeddingRepository;
import com.redliner.matching.EmbeddingProvider;
import com.redliner.matching.HashMatcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Stream;

@Service
public class ComparisonPipelineService {

    private static final Logger log = LoggerFactory.getLogger(ComparisonPipelineService.class);

    private final ComparisonRunRepository runRepository;
    private final ClauseDiffRepository diffRepository;
    private final ClauseRepository clauseRepository;
    private final HashMatcher hashMatcher;
    private final EmbeddingProvider embeddingProvider;
    private final ClauseEmbeddingRepository embeddingRepository;
    private final BipartiteAligner bipartiteAligner;
    private final WordDiffService wordDiffService;
    private final NumericDeltaExtractor numericDeltaExtractor;
    private final LegalKeywordTrapDetector keywordTrapDetector;
    private final DiffAnalyzer diffAnalyzer;
    private final RiskScorer riskScorer;
    private final SseBroadcaster sseBroadcaster;
    private final ObjectMapper objectMapper;
    private final AppProperties props;

    public ComparisonPipelineService(
            ComparisonRunRepository runRepository,
            ClauseDiffRepository diffRepository,
            ClauseRepository clauseRepository,
            HashMatcher hashMatcher,
            EmbeddingProvider embeddingProvider,
            ClauseEmbeddingRepository embeddingRepository,
            BipartiteAligner bipartiteAligner,
            WordDiffService wordDiffService,
            NumericDeltaExtractor numericDeltaExtractor,
            LegalKeywordTrapDetector keywordTrapDetector,
            DiffAnalyzer diffAnalyzer,
            RiskScorer riskScorer,
            SseBroadcaster sseBroadcaster,
            ObjectMapper objectMapper,
            AppProperties props
    ) {
        this.runRepository = runRepository;
        this.diffRepository = diffRepository;
        this.clauseRepository = clauseRepository;
        this.hashMatcher = hashMatcher;
        this.embeddingProvider = embeddingProvider;
        this.embeddingRepository = embeddingRepository;
        this.bipartiteAligner = bipartiteAligner;
        this.wordDiffService = wordDiffService;
        this.numericDeltaExtractor = numericDeltaExtractor;
        this.keywordTrapDetector = keywordTrapDetector;
        this.diffAnalyzer = diffAnalyzer;
        this.riskScorer = riskScorer;
        this.sseBroadcaster = sseBroadcaster;
        this.objectMapper = objectMapper;
        this.props = props;
    }

    @Async
    public void executeAsync(UUID runId) {
        executeSync(runId);
    }

    public ComparisonRun executeSync(UUID runId) {
        ComparisonRun run = runRepository.findById(runId)
                .orElseThrow(() -> new IllegalArgumentException("Run not found: " + runId));
        try {
            List<Clause> baseClauses = clauseRepository.findByVersionIdOrderByOrderIndexAsc(run.getBaseVersionId());
            List<Clause> targetClauses = clauseRepository.findByVersionIdOrderByOrderIndexAsc(run.getTargetVersionId());

            // Pass 1: Normalized hash match (free & exact)
            updateProgress(run, ComparisonStatus.EMBEDDING, 15,
                    "Running exact hash matching across " + baseClauses.size() + " vs " + targetClauses.size() + " clauses...");
            HashMatcher.HashMatchResult pass1 = hashMatcher.match(baseClauses, targetClauses);

            List<Clause> needEmbeddings = Stream.concat(
                    pass1.unmatchedBase().stream(),
                    pass1.unmatchedTarget().stream()
            ).toList();

            Map<UUID, float[]> embeddings = ensureEmbeddings(needEmbeddings);

            // Pass 2: Semantic cosine bipartite alignment
            updateProgress(run, ComparisonStatus.MATCHING, 40,
                    "Aligning " + pass1.unmatchedBase().size() + " / " + pass1.unmatchedTarget().size() + " unmatched clauses semantically...");
            BipartiteAligner.AlignmentResult pass2 = bipartiteAligner.align(
                    pass1.unmatchedBase(),
                    pass1.unmatchedTarget(),
                    embeddings,
                    props.matching().similarityThreshold()
            );

            // Build candidate items for Pass 3 + Pass 4
            record DiffCandidate(
                    DiffModels.ChangeType type,
                    Clause base,
                    Clause target,
                    Double similarity,
                    int sortOrder
            ) {}

            List<DiffCandidate> candidates = new ArrayList<>();
            int sort = 0;
            for (BipartiteAligner.AlignedPair p : pass2.modified()) {
                candidates.add(new DiffCandidate(DiffModels.ChangeType.MODIFIED, p.base(), p.target(), p.similarity(), p.target().getOrderIndex()));
            }
            for (Clause r : pass2.removed()) {
                candidates.add(new DiffCandidate(DiffModels.ChangeType.REMOVED, r, null, null, r.getOrderIndex()));
            }
            for (Clause a : pass2.added()) {
                candidates.add(new DiffCandidate(DiffModels.ChangeType.ADDED, null, a, null, a.getOrderIndex()));
            }
            candidates.sort(Comparator.comparingInt(DiffCandidate::sortOrder));

            updateProgress(run, ComparisonStatus.ANALYZING, 55,
                    "Analyzing " + candidates.size() + " changed clauses with " + props.analysis().provider() + "...");

            // Bounded virtual-thread fan-out for Pass 3 (deterministic) + Pass 4 (LLM classifier)
            int maxConcurrency = Math.max(1, props.analysis().maxConcurrency());
            Semaphore gate = new Semaphore(maxConcurrency);
            List<ClauseDiff> diffs = new ArrayList<>(candidates.size());

            try (ExecutorService exec = Executors.newVirtualThreadPerTaskExecutor()) {
                List<CompletableFuture<ClauseDiff>> futures = new ArrayList<>();
                for (int i = 0; i < candidates.size(); i++) {
                    final DiffCandidate c = candidates.get(i);
                    final int idx = i;
                    futures.add(CompletableFuture.supplyAsync(() -> {
                        boolean acquired = false;
                        try {
                            gate.acquire();
                            acquired = true;
                            return analyzeCandidate(runId, c.type, c.base, c.target, c.similarity, idx);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            throw new RuntimeException(ie);
                        } finally {
                            if (acquired) gate.release();
                        }
                    }, exec));
                }

                int completed = 0;
                for (CompletableFuture<ClauseDiff> f : futures) {
                    diffs.add(f.join());
                    completed++;
                    if (!candidates.isEmpty() && (completed == candidates.size() || completed % 3 == 0)) {
                        int pct = 55 + (int) Math.round(40.0 * completed / candidates.size());
                        updateProgress(run, ComparisonStatus.ANALYZING, pct,
                                "Analyzed " + completed + " of " + candidates.size() + " changed clauses...");
                    }
                }
            }

            diffRepository.deleteByRunId(runId);
            diffRepository.saveAll(diffs);

            // Compute aggregate stats and overall risk
            int cosmetic = 0, material = 0, added = 0, removed = 0;
            Map<String, Integer> byCategory = new TreeMap<>();
            Map<String, Integer> bySeverity = new TreeMap<>();

            for (ClauseDiff d : diffs) {
                if (d.getChangeType() == DiffModels.ChangeType.ADDED) added++;
                if (d.getChangeType() == DiffModels.ChangeType.REMOVED) removed++;
                if (d.isCosmetic()) {
                    cosmetic++;
                } else {
                    material++;
                    if (d.getCategory() != null) {
                        byCategory.merge(d.getCategory().name(), 1, Integer::sum);
                    }
                    if (d.getSeverity() != null) {
                        bySeverity.merge(d.getSeverity().name(), 1, Integer::sum);
                    }
                }
            }

            AnalysisModels.Severity overall = riskScorer.computeOverallRisk(bySeverity, material);
            ComparisonDtos.RunStats stats = new ComparisonDtos.RunStats(
                    baseClauses.size(),
                    targetClauses.size(),
                    pass1.unchanged().size(),
                    cosmetic,
                    material,
                    added,
                    removed,
                    byCategory,
                    bySeverity
            );

            run.setStatus(ComparisonStatus.COMPLETED);
            run.setProgressPct(100);
            run.setOverallRisk(overall);
            run.setStatsJson(toJson(stats));
            run.setSummary(buildRunSummary(stats, overall));
            run.setCompletedAt(Instant.now());
            runRepository.save(run);

            sseBroadcaster.publish(runId, new ComparisonDtos.ProgressEvent(
                    runId, ComparisonStatus.COMPLETED, 100, run.getSummary(), overall
            ));
            log.info("Comparison run {} completed: {} ({} material, {} cosmetic, {} unchanged)",
                    runId, overall, material, cosmetic, stats.unchanged());
            return run;
        } catch (Exception ex) {
            log.error("Comparison run {} failed", runId, ex);
            run.setStatus(ComparisonStatus.FAILED);
            run.setErrorMessage("Comparison failed: " + ex.getMessage());
            run.setCompletedAt(Instant.now());
            runRepository.save(run);
            sseBroadcaster.publish(runId, new ComparisonDtos.ProgressEvent(
                    runId, ComparisonStatus.FAILED, run.getProgressPct(), run.getErrorMessage(), null
            ));
            return run;
        }
    }

    private ClauseDiff analyzeCandidate(
            UUID runId,
            DiffModels.ChangeType type,
            Clause base,
            Clause target,
            Double similarity,
            int order
    ) {
        String baseText = base == null ? null : base.getRawText();
        String targetText = target == null ? null : target.getRawText();
        String heading = target != null && target.getHeading() != null ? target.getHeading()
                : (base != null ? base.getHeading() : "Clause");

        List<DiffModels.WordDiffToken> wordDiff = wordDiffService.diff(baseText, targetText);
        List<DiffModels.NumericDelta> numericDeltas = numericDeltaExtractor.extractDeltas(baseText, targetText);
        List<DiffModels.KeywordTrap> keywordTraps = keywordTrapDetector.detect(baseText, targetText);

        AnalysisModels.AnalysisInput input = new AnalysisModels.AnalysisInput(
                type,
                base == null ? null : base.citation(),
                target == null ? null : target.citation(),
                heading,
                baseText,
                targetText,
                similarity,
                numericDeltas,
                keywordTraps
        );

        AnalysisModels.ClauseAnalysisResult rawResult = diffAnalyzer.analyze(input);
        AnalysisModels.ClauseAnalysisResult finalResult = riskScorer.applyDeterministicFloor(
                rawResult, numericDeltas, keywordTraps
        );

        return new ClauseDiff(
                UUID.randomUUID(),
                runId,
                base == null ? null : base.getId(),
                target == null ? null : target.getId(),
                type,
                similarity,
                finalResult.isCosmetic(),
                finalResult.category(),
                finalResult.severity(),
                finalResult.favors(),
                finalResult.plainSummary(),
                finalResult.riskExplanation(),
                toJson(numericDeltas),
                toJson(keywordTraps),
                toJson(wordDiff),
                finalResult.pushbackSuggestion(),
                order
        );
    }

    private Map<UUID, float[]> ensureEmbeddings(List<Clause> clauses) {
        if (clauses.isEmpty()) return Map.of();
        String modelId = embeddingProvider.modelId();
        List<UUID> allIds = clauses.stream().map(Clause::getId).toList();
        Set<UUID> existing = embeddingRepository.findExistingClauseIds(allIds, modelId);

        List<Clause> missing = clauses.stream().filter(c -> !existing.contains(c.getId())).toList();
        if (!missing.isEmpty()) {
            List<String> texts = missing.stream().map(Clause::getRawText).toList();
            List<float[]> vectors = embeddingProvider.embed(texts);
            for (int i = 0; i < missing.size(); i++) {
                embeddingRepository.upsert(missing.get(i).getId(), modelId, embeddingProvider.dimension(), vectors.get(i));
            }
        }
        return embeddingRepository.loadEmbeddings(allIds, modelId);
    }

    private void updateProgress(ComparisonRun run, ComparisonStatus status, int pct, String message) {
        run.setStatus(status);
        run.setProgressPct(pct);
        runRepository.save(run);
        sseBroadcaster.publish(run.getId(), new ComparisonDtos.ProgressEvent(run.getId(), status, pct, message, null));
    }

    private String buildRunSummary(ComparisonDtos.RunStats stats, AnalysisModels.Severity overall) {
        if (stats.material() == 0) {
            return String.format("Low renewal risk: %d unchanged and %d cosmetic edit(s); no material changes detected.",
                    stats.unchanged(), stats.cosmetic());
        }
        return String.format("%s overall risk: %d material change(s) (%d added, %d removed), %d cosmetic hidden, %d unchanged.",
                overall.name(), stats.material(), stats.added(), stats.removed(), stats.cosmetic(), stats.unchanged());
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize JSON field", e);
        }
    }
}
