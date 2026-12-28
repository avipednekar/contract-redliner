package com.redliner.analysis;

import com.redliner.diff.DiffModels;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * Applies deterministic severity floors (so the LLM never downplays a sneaky number or trap)
 * and computes overall run risk from persisted clause diffs.
 */
@Service
public class RiskScorer {

    public AnalysisModels.ClauseAnalysisResult applyDeterministicFloor(
            AnalysisModels.ClauseAnalysisResult llmResult,
            List<DiffModels.NumericDelta> numericDeltas,
            List<DiffModels.KeywordTrap> keywordTraps
    ) {
        AnalysisModels.Severity floor = AnalysisModels.Severity.UNCLASSIFIED;
        boolean forceMaterial = false;

        for (DiffModels.KeywordTrap trap : keywordTraps) {
            forceMaterial = true;
            AnalysisModels.Severity trapSev = parseSeverity(trap.minSeverity());
            floor = AnalysisModels.Severity.max(floor, trapSev);
        }

        if (!numericDeltas.isEmpty()) {
            forceMaterial = true;
            AnalysisModels.Severity numFloor = AnalysisModels.Severity.MEDIUM;
            for (DiffModels.NumericDelta d : numericDeltas) {
                if (d.from() != null && d.to() != null && d.from() > 0) {
                    double ratio = d.to() / d.from();
                    if (ratio >= 1.25 || ratio <= 0.60) {
                        numFloor = AnalysisModels.Severity.HIGH;
                    }
                }
            }
            floor = AnalysisModels.Severity.max(floor, numFloor);
        }

        boolean finalCosmetic = !forceMaterial && llmResult.isCosmetic();
        AnalysisModels.Severity finalSeverity = AnalysisModels.Severity.max(llmResult.severity(), floor);
        if (forceMaterial && finalSeverity == AnalysisModels.Severity.UNCLASSIFIED) {
            finalSeverity = AnalysisModels.Severity.MEDIUM;
        }

        return new AnalysisModels.ClauseAnalysisResult(
                finalCosmetic,
                llmResult.category(),
                finalSeverity,
                llmResult.favors(),
                llmResult.plainSummary(),
                llmResult.riskExplanation(),
                llmResult.pushbackSuggestion()
        );
    }

    public AnalysisModels.Severity computeOverallRisk(Map<String, Integer> bySeverity, int materialCount) {
        if (materialCount == 0) return AnalysisModels.Severity.LOW;
        int critical = bySeverity.getOrDefault("CRITICAL", 0);
        int high = bySeverity.getOrDefault("HIGH", 0);
        int medium = bySeverity.getOrDefault("MEDIUM", 0);

        if (critical > 0) return AnalysisModels.Severity.CRITICAL;
        if (high >= 1) return AnalysisModels.Severity.HIGH;
        if (medium >= 2) return AnalysisModels.Severity.MEDIUM;
        return AnalysisModels.Severity.LOW;
    }

    private AnalysisModels.Severity parseSeverity(String raw) {
        try {
            return AnalysisModels.Severity.valueOf(raw);
        } catch (Exception e) {
            return AnalysisModels.Severity.MEDIUM;
        }
    }
}
