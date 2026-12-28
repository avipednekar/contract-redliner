package com.redliner.comparison;

import com.redliner.analysis.AnalysisModels;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "comparison_runs")
public class ComparisonRun {

    @Id
    private UUID id;

    @Column(name = "agreement_id", nullable = false)
    private UUID agreementId;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "base_version_id", nullable = false)
    private UUID baseVersionId;

    @Column(name = "target_version_id", nullable = false)
    private UUID targetVersionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ComparisonStatus status;

    @Column(name = "progress_pct", nullable = false)
    private int progressPct;

    @Enumerated(EnumType.STRING)
    @Column(name = "overall_risk")
    private AnalysisModels.Severity overallRisk;

    @Column
    private String summary;

    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "ai_provider")
    private String aiProvider;

    @Column(name = "ai_model")
    private String aiModel;

    @Column(name = "embedding_model")
    private String embeddingModel;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "stats_json", columnDefinition = "jsonb")
    private String statsJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected ComparisonRun() {}

    public ComparisonRun(
            UUID id,
            UUID agreementId,
            UUID createdBy,
            UUID baseVersionId,
            UUID targetVersionId,
            String aiProvider,
            String aiModel,
            String embeddingModel,
            Instant createdAt
    ) {
        this.id = id;
        this.agreementId = agreementId;
        this.createdBy = createdBy;
        this.baseVersionId = baseVersionId;
        this.targetVersionId = targetVersionId;
        this.status = ComparisonStatus.QUEUED;
        this.progressPct = 0;
        this.aiProvider = aiProvider;
        this.aiModel = aiModel;
        this.embeddingModel = embeddingModel;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getAgreementId() { return agreementId; }
    public UUID getCreatedBy() { return createdBy; }
    public UUID getBaseVersionId() { return baseVersionId; }
    public UUID getTargetVersionId() { return targetVersionId; }
    public ComparisonStatus getStatus() { return status; }
    public int getProgressPct() { return progressPct; }
    public AnalysisModels.Severity getOverallRisk() { return overallRisk; }
    public String getSummary() { return summary; }
    public String getErrorMessage() { return errorMessage; }
    public String getAiProvider() { return aiProvider; }
    public String getAiModel() { return aiModel; }
    public String getEmbeddingModel() { return embeddingModel; }
    public String getStatsJson() { return statsJson; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCompletedAt() { return completedAt; }

    public void setStatus(ComparisonStatus status) { this.status = status; }
    public void setProgressPct(int progressPct) { this.progressPct = progressPct; }
    public void setOverallRisk(AnalysisModels.Severity overallRisk) { this.overallRisk = overallRisk; }
    public void setSummary(String summary) { this.summary = summary; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public void setStatsJson(String statsJson) { this.statsJson = statsJson; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
}
