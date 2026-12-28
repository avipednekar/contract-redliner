package com.redliner.analysis;

import com.redliner.diff.DiffModels;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * Deterministic rule-based analyzer used in mock/test profiles when no external LLM key is configured.
 */
@Component
@Profile({"mock", "test"})
public class MockDiffAnalyzer implements DiffAnalyzer {

    @Override
    public AnalysisModels.ClauseAnalysisResult analyze(AnalysisModels.AnalysisInput input) {
        String combined = ((input.heading() == null ? "" : input.heading()) + " "
                + (input.baseText() == null ? "" : input.baseText()) + " "
                + (input.targetText() == null ? "" : input.targetText())).toLowerCase(Locale.ROOT);

        AnalysisModels.Category category = classifyCategory(combined);
        boolean hasNumeric = !input.numericDeltas().isEmpty();
        boolean hasTraps = !input.keywordTraps().isEmpty();

        boolean cosmetic = input.changeType() == DiffModels.ChangeType.MODIFIED
                && !hasNumeric
                && !hasTraps
                && isLikelyCosmetic(input.baseText(), input.targetText(), input.similarity());

        AnalysisModels.Severity severity;
        if (cosmetic) {
            severity = AnalysisModels.Severity.LOW;
        } else if (input.changeType() == DiffModels.ChangeType.ADDED && hasCriticalTrap(input.keywordTraps())) {
            severity = AnalysisModels.Severity.CRITICAL;
        } else if (input.changeType() == DiffModels.ChangeType.REMOVED
                && (category == AnalysisModels.Category.LIABILITY
                || category == AnalysisModels.Category.SLA_SCOPE
                || combined.contains("warranty")
                || combined.contains("refund")
                || combined.contains("exemption"))) {
            severity = AnalysisModels.Severity.HIGH;
        } else if (hasCriticalTrap(input.keywordTraps())) {
            severity = AnalysisModels.Severity.CRITICAL;
        } else if (hasHighTrap(input.keywordTraps()) || hasLargeNumericJump(input.numericDeltas())) {
            severity = AnalysisModels.Severity.HIGH;
        } else if (hasNumeric || hasTraps || input.changeType() != DiffModels.ChangeType.MODIFIED) {
            severity = AnalysisModels.Severity.MEDIUM;
        } else {
            severity = AnalysisModels.Severity.LOW;
        }

        AnalysisModels.Favors favors = inferFavors(input, severity, cosmetic);
        String summary = buildSummary(input, category, cosmetic);
        String risk = buildRiskExplanation(input, cosmetic, severity);
        String pushback = buildPushback(input, category, cosmetic);

        return new AnalysisModels.ClauseAnalysisResult(cosmetic, category, severity, favors, summary, risk, pushback);
    }

    @Override
    public String generatePushbackEmail(
            String agreementTitle,
            int baseVersion,
            int targetVersion,
            AnalysisModels.EmailTone tone,
            List<AnalysisModels.PushbackItem> items
    ) {
        String greeting = switch (tone) {
            case FIRM -> "Hello,\n\nWe reviewed the proposed renewal terms for \"" + agreementTitle
                    + "\" (comparing v" + baseVersion + " against v" + targetVersion
                    + "). Before we can execute, the following material changes require revision or clarification:\n\n";
            case CONCISE -> "Hi,\n\nQuick notes on \"" + agreementTitle + "\" (v" + baseVersion + " → v" + targetVersion + "):\n\n";
            case COLLABORATIVE -> "Hi,\n\nThank you for sending over the updated version of \"" + agreementTitle
                    + "\". We appreciate the partnership and compared v" + baseVersion + " with v" + targetVersion
                    + ". We noticed a few substantive changes we'd love to clarify before signing:\n\n";
        };

        StringBuilder sb = new StringBuilder();
        sb.append("Subject: Clarification Request — ").append(agreementTitle)
                .append(" (v").append(baseVersion).append(" → v").append(targetVersion).append(")\n\n")
                .append(greeting);

        int idx = 1;
        for (AnalysisModels.PushbackItem item : items) {
            sb.append(idx++).append(". [").append(item.severity()).append(" · ").append(item.category()).append("] ")
                    .append(item.heading() == null ? "Clause" : item.heading())
                    .append(" (").append(item.citation()).append(")\n");
            sb.append("   Change: ").append(item.plainSummary()).append("\n");
            if (!item.numericDeltas().isEmpty()) {
                sb.append("   Numbers: ");
                sb.append(String.join("; ", item.numericDeltas().stream().map(DiffModels.NumericDelta::description).toList()));
                sb.append("\n");
            }
            sb.append("   Request: ").append(item.pushbackSuggestion()).append("\n\n");
        }

        String closing = switch (tone) {
            case FIRM -> "Please send a revised draft addressing these items, or confirm written retention of the v"
                    + baseVersion + " wording.\n\nRegards,\n[Your Name]";
            case CONCISE -> "Happy to jump on a quick call to align and close this out.\n\nBest,\n[Your Name]";
            case COLLABORATIVE -> "Could we discuss these items or receive a redlined update retaining the v"
                    + baseVersion + " baseline where possible? Happy to hop on a brief call this week.\n\nBest regards,\n[Your Name]";
        };
        sb.append(closing);
        return sb.toString();
    }

    private AnalysisModels.Category classifyCategory(String text) {
        if (containsAny(text, "arbitration", "class action", "class-action", "dispute resolution", "jury trial", "venue")) {
            return AnalysisModels.Category.ARBITRATION;
        }
        if (containsAny(text, "auto-renew", "automatic renewal", "automatically renew", "evergreen", "renewal term", "opt-out")) {
            return AnalysisModels.Category.AUTO_RENEWAL;
        }
        if (containsAny(text, "personal data", "privacy", "gdpr", "data retention", "subprocessor", "train ai", "machine learning", "third-party")) {
            return AnalysisModels.Category.PRIVACY_DATA;
        }
        if (containsAny(text, "rent", "fee", "price", "pricing", "payment", "late fee", "deposit", "invoice", "subscription", "deductible", "premium")) {
            return AnalysisModels.Category.PRICING;
        }
        if (containsAny(text, "terminat", "notice period", "cancel", "early termination")) {
            return AnalysisModels.Category.TERMINATION;
        }
        if (containsAny(text, "liability", "indemnif", "damages", "warranty", "hold harmless")) {
            return AnalysisModels.Category.LIABILITY;
        }
        if (containsAny(text, "sla", "uptime", "service level", "support", "scope", "availability", "remedy", "exemption")) {
            return AnalysisModels.Category.SLA_SCOPE;
        }
        return AnalysisModels.Category.OTHER;
    }

    private boolean isLikelyCosmetic(String base, String target, Double similarity) {
        if (base == null || target == null) return false;
        String b = base.replaceAll("[^a-zA-Z0-9 ]", "").replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
        String t = target.replaceAll("[^a-zA-Z0-9 ]", "").replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
        if (b.equals(t)) return true;
        // High lexical similarity with no numeric/keyword shifts -> minor wording cleanup
        return similarity != null && similarity >= 0.88 && Math.abs(b.length() - t.length()) <= 45;
    }

    private boolean hasCriticalTrap(List<DiffModels.KeywordTrap> traps) {
        return traps.stream().anyMatch(t -> "CRITICAL".equals(t.minSeverity()));
    }

    private boolean hasHighTrap(List<DiffModels.KeywordTrap> traps) {
        return traps.stream().anyMatch(t -> "HIGH".equals(t.minSeverity()));
    }

    private boolean hasLargeNumericJump(List<DiffModels.NumericDelta> deltas) {
        for (DiffModels.NumericDelta d : deltas) {
            if (d.from() != null && d.to() != null && d.from() > 0) {
                double ratio = d.to() / d.from();
                if (ratio >= 1.15 || ratio <= 0.65) {
                    return true;
                }
            } else if (d.from() == null && d.to() != null && "CURRENCY".equals(d.kind())) {
                return true;
            }
        }
        return false;
    }

    private AnalysisModels.Favors inferFavors(AnalysisModels.AnalysisInput input, AnalysisModels.Severity severity, boolean cosmetic) {
        if (cosmetic || severity == AnalysisModels.Severity.LOW) return AnalysisModels.Favors.NEUTRAL;
        if (input.changeType() == DiffModels.ChangeType.REMOVED) return AnalysisModels.Favors.PROVIDER;
        if (!input.keywordTraps().isEmpty()) return AnalysisModels.Favors.PROVIDER;
        for (DiffModels.NumericDelta d : input.numericDeltas()) {
            if (d.from() != null && d.to() != null && d.to() > d.from()) return AnalysisModels.Favors.PROVIDER;
        }
        return AnalysisModels.Favors.NEUTRAL;
    }

    private String buildSummary(AnalysisModels.AnalysisInput input, AnalysisModels.Category category, boolean cosmetic) {
        if (cosmetic) {
            return "Minor wording or formatting adjustment with no material change in rights, prices, or deadlines.";
        }
        return switch (input.changeType()) {
            case ADDED -> "New " + category.name().toLowerCase(Locale.ROOT).replace('_', ' ') + " clause added in v2.";
            case REMOVED -> "Previously agreed " + category.name().toLowerCase(Locale.ROOT).replace('_', ' ') + " clause was removed in v2.";
            case MODIFIED -> {
                if (!input.numericDeltas().isEmpty()) {
                    yield "Numeric terms changed: " + String.join(", ",
                            input.numericDeltas().stream().map(DiffModels.NumericDelta::description).toList()) + ".";
                }
                if (!input.keywordTraps().isEmpty()) {
                    yield "Key legal wording shifted: " + String.join(", ",
                            input.keywordTraps().stream().map(DiffModels.KeywordTrap::keyword).toList()) + ".";
                }
                yield "Substantive wording edit in " + category.name().toLowerCase(Locale.ROOT).replace('_', ' ') + " terms.";
            }
        };
    }

    private String buildRiskExplanation(AnalysisModels.AnalysisInput input, boolean cosmetic, AnalysisModels.Severity severity) {
        if (cosmetic) {
            return "No numeric or high-risk legal keyword changes detected (cosmetic edit).";
        }
        StringBuilder sb = new StringBuilder();
        if (!input.keywordTraps().isEmpty()) {
            sb.append(String.join(" ", input.keywordTraps().stream().map(DiffModels.KeywordTrap::note).toList()));
        }
        if (!input.numericDeltas().isEmpty()) {
            if (!sb.isEmpty()) sb.append(" ");
            sb.append("Deterministic number check flagged ")
                    .append(input.numericDeltas().size()).append(" numeric change(s): ")
                    .append(String.join("; ", input.numericDeltas().stream().map(DiffModels.NumericDelta::description).toList()))
                    .append(".");
        }
        if (sb.isEmpty()) {
            sb.append(severity == AnalysisModels.Severity.HIGH || severity == AnalysisModels.Severity.CRITICAL
                    ? "Removing or altering protective terms shifts risk away from the customer."
                    : "Review this clause against your v1 baseline to confirm operational impact.");
        }
        return sb.toString();
    }

    private String buildPushback(AnalysisModels.AnalysisInput input, AnalysisModels.Category category, boolean cosmetic) {
        if (cosmetic) return "No pushback required.";
        return switch (input.changeType()) {
            case REMOVED -> "Please restore the original v1 wording or explain why this protection was removed.";
            case ADDED -> "Please confirm the commercial rationale for adding this new "
                    + category.name().toLowerCase(Locale.ROOT).replace('_', ' ') + " requirement, or remove it.";
            case MODIFIED -> !input.numericDeltas().isEmpty()
                    ? "Please keep the v1 figure(s) or provide written justification for the proposed adjustment."
                    : "Please clarify the intent behind this revision and confirm whether the prior v1 language can be retained.";
        };
    }

    private boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }
}
