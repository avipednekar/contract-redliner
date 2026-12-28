package com.redliner.comparison;

import com.redliner.analysis.AnalysisModels;
import com.redliner.diff.DiffModels;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ComparisonDtos {
    private ComparisonDtos() {}

    public record StartComparisonRequest(
            @NotNull UUID baseVersionId,
            @NotNull UUID targetVersionId
    ) {}

    public record RunStats(
            int totalBaseClauses,
            int totalTargetClauses,
            int unchanged,
            int cosmetic,
            int material,
            int added,
            int removed,
            Map<String, Integer> byCategory,
            Map<String, Integer> bySeverity
    ) {}

    public record ComparisonRunResponse(
            UUID id,
            UUID agreementId,
            String agreementTitle,
            UUID baseVersionId,
            int baseVersionNumber,
            UUID targetVersionId,
            int targetVersionNumber,
            ComparisonStatus status,
            int progressPct,
            AnalysisModels.Severity overallRisk,
            String summary,
            String errorMessage,
            String aiProvider,
            String aiModel,
            String embeddingModel,
            RunStats stats,
            Instant createdAt,
            Instant completedAt
    ) {}

    public record ClauseRefView(
            UUID id,
            int orderIndex,
            String sectionRef,
            String heading,
            Integer pageStart,
            Integer pageEnd,
            String citation,
            String rawText
    ) {}

    public record ClauseDiffResponse(
            UUID id,
            DiffModels.ChangeType changeType,
            Double similarityScore,
            boolean isCosmetic,
            AnalysisModels.Category category,
            AnalysisModels.Severity severity,
            AnalysisModels.Favors favors,
            String plainSummary,
            String riskExplanation,
            String pushbackSuggestion,
            ClauseRefView baseClause,
            ClauseRefView targetClause,
            List<DiffModels.NumericDelta> numericDeltas,
            List<DiffModels.KeywordTrap> keywordTraps,
            List<DiffModels.WordDiffToken> wordDiff
    ) {}

    public record PushbackEmailRequest(
            List<UUID> diffIds,
            AnalysisModels.EmailTone tone
    ) {}

    public record PushbackEmailResponse(
            String email,
            int includedClauseCount,
            AnalysisModels.EmailTone tone
    ) {}

    public record ProgressEvent(
            UUID runId,
            ComparisonStatus status,
            int progressPct,
            String message,
            AnalysisModels.Severity overallRisk
    ) {}
}
