package com.redliner.analysis;

import com.redliner.diff.DiffModels;

import java.util.List;

public final class AnalysisModels {
    private AnalysisModels() {}

    public enum Category {
        PRICING,
        AUTO_RENEWAL,
        LIABILITY,
        TERMINATION,
        PRIVACY_DATA,
        ARBITRATION,
        SLA_SCOPE,
        OTHER
    }

    public enum Severity {
        LOW(1),
        MEDIUM(2),
        HIGH(3),
        CRITICAL(4),
        UNCLASSIFIED(0);

        private final int rank;

        Severity(int rank) { this.rank = rank; }

        public int rank() { return rank; }

        public static Severity max(Severity a, Severity b) {
            return a.rank >= b.rank ? a : b;
        }
    }

    public enum Favors {
        PROVIDER,
        CUSTOMER,
        NEUTRAL
    }

    public enum EmailTone {
        COLLABORATIVE,
        FIRM,
        CONCISE
    }

    public record ClauseAnalysisResult(
            boolean isCosmetic,
            Category category,
            Severity severity,
            Favors favors,
            String plainSummary,
            String riskExplanation,
            String pushbackSuggestion
    ) {}

    public record AnalysisInput(
            DiffModels.ChangeType changeType,
            String baseCitation,
            String targetCitation,
            String heading,
            String baseText,
            String targetText,
            Double similarity,
            List<DiffModels.NumericDelta> numericDeltas,
            List<DiffModels.KeywordTrap> keywordTraps
    ) {}

    public record PushbackItem(
            String citation,
            String heading,
            Severity severity,
            Category category,
            String plainSummary,
            String pushbackSuggestion,
            List<DiffModels.NumericDelta> numericDeltas
    ) {}
}
