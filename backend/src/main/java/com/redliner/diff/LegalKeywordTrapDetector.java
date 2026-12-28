package com.redliner.diff;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Deterministic detector for high-risk legal keyword insertions, removals, and modal shifts.
 */
@Service
public class LegalKeywordTrapDetector {

    private record TrapRule(String label, Pattern pattern, String severity, String note) {}

    private static final List<TrapRule> RULES = List.of(
            new TrapRule("binding arbitration", Pattern.compile("\\bbinding\\s+arbitration\\b", Pattern.CASE_INSENSITIVE),
                    "CRITICAL", "Introduces mandatory binding arbitration, potentially waiving court access."),
            new TrapRule("class action waiver", Pattern.compile("\\bclass[-\\s]+action\\s+waiver\\b|\\bwaive[s]?\\s+(?:any\\s+)?(?:right\\s+to\\s+)?(?:a\\s+)?class[-\\s]+action\\b", Pattern.CASE_INSENSITIVE),
                    "CRITICAL", "Restricts ability to participate in class-action claims."),
            new TrapRule("non-refundable", Pattern.compile("\\bnon[-\\s]?refundable\\b", Pattern.CASE_INSENSITIVE),
                    "HIGH", "Marks payments or deposits as non-refundable."),
            new TrapRule("auto-renewal", Pattern.compile("\\bauto(?:matic(?:ally)?)?[-\\s]?renew\\w*\\b|\\bevergreen\\b", Pattern.CASE_INSENSITIVE),
                    "HIGH", "Adds or alters automatic renewal obligations."),
            new TrapRule("sole discretion", Pattern.compile("\\bsole\\s+(?:and\\s+absolute\\s+)?discretion\\b", Pattern.CASE_INSENSITIVE),
                    "HIGH", "Grants unilateral decision-making authority to one party."),
            new TrapRule("unilateral amendment", Pattern.compile("\\bmodify\\s+these\\s+terms\\s+at\\s+any\\s+time\\b|\\bunilateral(?:ly)?\\b", Pattern.CASE_INSENSITIVE),
                    "HIGH", "Allows unilateral changes to terms or pricing."),
            new TrapRule("indemnification", Pattern.compile("\\bindemnif\\w+\\b|\\bhold\\s+harmless\\b", Pattern.CASE_INSENSITIVE),
                    "HIGH", "Changes indemnification or hold-harmless exposure."),
            new TrapRule("liquidated damages", Pattern.compile("\\bliquidated\\s+damages\\b|\\bearly\\s+termination\\s+fee\\b", Pattern.CASE_INSENSITIVE),
                    "HIGH", "Adds or modifies penalty/early termination fee exposure."),
            new TrapRule("limitation of liability", Pattern.compile("\\blimitation\\s+of\\s+liability\\b|\\bliability\\s+cap\\b|\\bin\\s+no\\s+event\\s+shall\\b", Pattern.CASE_INSENSITIVE),
                    "HIGH", "Changes liability caps or exclusions."),
            new TrapRule("exclusive", Pattern.compile("\\bexclusiv(?:e|ely|ity)\\b", Pattern.CASE_INSENSITIVE),
                    "MEDIUM", "Changes exclusivity obligations or remedies."),
            new TrapRule("third-party data sharing", Pattern.compile("\\btrain(?:ing)?\\s+(?:ai|machine\\s+learning|models)\\b|\\bsell\\s+(?:or\\s+share\\s+)?personal\\s+data\\b|\\bthird[-\\s]party\\s+brokers?\\b", Pattern.CASE_INSENSITIVE),
                    "CRITICAL", "Expands data sharing or AI model training rights."),
            new TrapRule("warranty disclaimer", Pattern.compile("\\bas[-\\s]?is\\b|\\bwithout\\s+warranty\\b|\\bdisclaims?\\s+all\\s+warrant\\w+\\b", Pattern.CASE_INSENSITIVE),
                    "HIGH", "Weakens or disclaims warranty protections.")
    );

    private static final Pattern MAY_WORD = Pattern.compile("\\bmay\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SHALL_WORD = Pattern.compile("\\bshall\\b", Pattern.CASE_INSENSITIVE);

    public List<DiffModels.KeywordTrap> detect(String baseText, String targetText) {
        String base = baseText == null ? "" : baseText;
        String target = targetText == null ? "" : targetText;
        List<DiffModels.KeywordTrap> traps = new ArrayList<>();

        for (TrapRule rule : RULES) {
            boolean inBase = rule.pattern.matcher(base).find();
            boolean inTarget = rule.pattern.matcher(target).find();
            if (!inBase && inTarget) {
                traps.add(new DiffModels.KeywordTrap(rule.label, "ADDED", rule.severity, rule.note));
            } else if (inBase && !inTarget) {
                traps.add(new DiffModels.KeywordTrap(rule.label, "REMOVED", rule.severity,
                        "Previously present '" + rule.label + "' language was removed."));
            }
        }

        // Detect permissive -> mandatory modal verb shift ("may" -> "shall")
        if (!base.isEmpty() && !target.isEmpty()) {
            long baseMay = countMatches(MAY_WORD, base);
            long targetMay = countMatches(MAY_WORD, target);
            long baseShall = countMatches(SHALL_WORD, base);
            long targetShall = countMatches(SHALL_WORD, target);
            if (targetShall > baseShall && targetMay < baseMay) {
                traps.add(new DiffModels.KeywordTrap(
                        "may → shall", "SHIFTED", "MEDIUM",
                        "Language shifted from permissive ('may') to mandatory ('shall')."
                ));
            }
        }

        return traps;
    }

    private long countMatches(Pattern p, String text) {
        var m = p.matcher(text.toLowerCase(Locale.ROOT));
        long c = 0;
        while (m.find()) c++;
        return c;
    }
}
