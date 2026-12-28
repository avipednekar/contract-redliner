package com.redliner.comparison;

import com.redliner.analysis.AnalysisModels;
import com.redliner.diff.DiffModels;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.UUID;

@Entity
@Table(name = "clause_diffs")
public class ClauseDiff {

    @Id
    private UUID id;

    @Column(name = "run_id", nullable = false)
    private UUID runId;

    @Column(name = "base_clause_id")
    private UUID baseClauseId;

    @Column(name = "target_clause_id")
    private UUID targetClauseId;

    @Enumerated(EnumType.STRING)
    @Column(name = "change_type", nullable = false)
    private DiffModels.ChangeType changeType;

    @Column(name = "similarity_score")
    private Double similarityScore;

    @Column(name = "is_cosmetic", nullable = false)
    private boolean cosmetic;

    @Enumerated(EnumType.STRING)
    @Column
    private AnalysisModels.Category category;

    @Enumerated(EnumType.STRING)
    @Column
    private AnalysisModels.Severity severity;

    @Enumerated(EnumType.STRING)
    @Column
    private AnalysisModels.Favors favors;

    @Column(name = "plain_summary")
    private String plainSummary;

    @Column(name = "risk_explanation")
    private String riskExplanation;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "numeric_deltas_json", columnDefinition = "jsonb")
    private String numericDeltasJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "keyword_traps_json", columnDefinition = "jsonb")
    private String keywordTrapsJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "word_diff_json", columnDefinition = "jsonb")
    private String wordDiffJson;

    @Column(name = "pushback_suggestion")
    private String pushbackSuggestion;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected ClauseDiff() {}

    public ClauseDiff(
            UUID id,
            UUID runId,
            UUID baseClauseId,
            UUID targetClauseId,
            DiffModels.ChangeType changeType,
            Double similarityScore,
            boolean cosmetic,
            AnalysisModels.Category category,
            AnalysisModels.Severity severity,
            AnalysisModels.Favors favors,
            String plainSummary,
            String riskExplanation,
            String numericDeltasJson,
            String keywordTrapsJson,
            String wordDiffJson,
            String pushbackSuggestion,
            int sortOrder
    ) {
        this.id = id;
        this.runId = runId;
        this.baseClauseId = baseClauseId;
        this.targetClauseId = targetClauseId;
        this.changeType = changeType;
        this.similarityScore = similarityScore;
        this.cosmetic = cosmetic;
        this.category = category;
        this.severity = severity;
        this.favors = favors;
        this.plainSummary = plainSummary;
        this.riskExplanation = riskExplanation;
        this.numericDeltasJson = numericDeltasJson;
        this.keywordTrapsJson = keywordTrapsJson;
        this.wordDiffJson = wordDiffJson;
        this.pushbackSuggestion = pushbackSuggestion;
        this.sortOrder = sortOrder;
    }

    public UUID getId() { return id; }
    public UUID getRunId() { return runId; }
    public UUID getBaseClauseId() { return baseClauseId; }
    public UUID getTargetClauseId() { return targetClauseId; }
    public DiffModels.ChangeType getChangeType() { return changeType; }
    public Double getSimilarityScore() { return similarityScore; }
    public boolean isCosmetic() { return cosmetic; }
    public AnalysisModels.Category getCategory() { return category; }
    public AnalysisModels.Severity getSeverity() { return severity; }
    public AnalysisModels.Favors getFavors() { return favors; }
    public String getPlainSummary() { return plainSummary; }
    public String getRiskExplanation() { return riskExplanation; }
    public String getNumericDeltasJson() { return numericDeltasJson; }
    public String getKeywordTrapsJson() { return keywordTrapsJson; }
    public String getWordDiffJson() { return wordDiffJson; }
    public String getPushbackSuggestion() { return pushbackSuggestion; }
    public int getSortOrder() { return sortOrder; }
}
