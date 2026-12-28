package com.redliner.diff;

public final class DiffModels {
    private DiffModels() {}

    public enum ChangeType {
        MODIFIED,
        ADDED,
        REMOVED
    }

    public enum TokenOp {
        EQUAL,
        INSERT,
        DELETE
    }

    public record WordDiffToken(TokenOp op, String text) {}

    public record NumericDelta(
            String kind,      // CURRENCY, PERCENT, DURATION
            String unit,      // USD, INR, %, days, months, years...
            Double from,
            Double to,
            String fromRaw,
            String toRaw,
            String description
    ) {}

    public record KeywordTrap(
            String keyword,
            String change,    // ADDED, REMOVED, SHIFTED
            String minSeverity, // MEDIUM, HIGH, CRITICAL
            String note
    ) {}
}
