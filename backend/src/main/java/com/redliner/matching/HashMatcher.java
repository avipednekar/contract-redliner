package com.redliner.matching;

import com.redliner.agreement.Clause;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Pass 1: Deterministic exact match on normalized SHA-256 hash.
 * Identical clauses (including renumbered or whitespace-tweaked copies) skip embeddings and AI.
 */
@Component
public class HashMatcher {

    public record ClausePair(Clause base, Clause target) {}

    public record HashMatchResult(
            List<ClausePair> unchanged,
            List<Clause> unmatchedBase,
            List<Clause> unmatchedTarget
    ) {}

    public HashMatchResult match(List<Clause> baseClauses, List<Clause> targetClauses) {
        Map<String, Deque<Clause>> targetByHash = new HashMap<>();
        for (Clause tc : targetClauses) {
            targetByHash.computeIfAbsent(tc.getNormalizedHash(), k -> new ArrayDeque<>()).addLast(tc);
        }

        List<ClausePair> unchanged = new ArrayList<>();
        List<Clause> unmatchedBase = new ArrayList<>();
        Set<UUID> matchedTargetIds = new HashSet<>();

        for (Clause bc : baseClauses) {
            Deque<Clause> candidates = targetByHash.get(bc.getNormalizedHash());
            if (candidates != null && !candidates.isEmpty()) {
                Clause match = candidates.removeFirst();
                unchanged.add(new ClausePair(bc, match));
                matchedTargetIds.add(match.getId());
            } else {
                unmatchedBase.add(bc);
            }
        }

        List<Clause> unmatchedTarget = new ArrayList<>();
        for (Clause tc : targetClauses) {
            if (!matchedTargetIds.contains(tc.getId())) {
                unmatchedTarget.add(tc);
            }
        }

        return new HashMatchResult(unchanged, unmatchedBase, unmatchedTarget);
    }
}
