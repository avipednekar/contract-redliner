package com.redliner.matching;

import com.redliner.agreement.Clause;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Pass 2: Maximum-similarity bipartite alignment over clause embeddings.
 * Survives renumbering and clauses moved multiple pages away.
 */
@Component
public class BipartiteAligner {

    public record AlignedPair(Clause base, Clause target, double similarity) {}

    public record AlignmentResult(
            List<AlignedPair> modified,
            List<Clause> removed,
            List<Clause> added
    ) {}

    private record Edge(int baseIdx, int targetIdx, double score) {}

    public AlignmentResult align(
            List<Clause> unmatchedBase,
            List<Clause> unmatchedTarget,
            Map<UUID, float[]> embeddings,
            double similarityThreshold
    ) {
        List<Edge> edges = new ArrayList<>();
        for (int i = 0; i < unmatchedBase.size(); i++) {
            float[] v1 = embeddings.get(unmatchedBase.get(i).getId());
            if (v1 == null) continue;
            for (int j = 0; j < unmatchedTarget.size(); j++) {
                float[] v2 = embeddings.get(unmatchedTarget.get(j).getId());
                if (v2 == null) continue;
                double sim = cosineSimilarity(v1, v2);
                if (sim >= similarityThreshold) {
                    edges.add(new Edge(i, j, sim));
                }
            }
        }

        // Greedy max-weight bipartite matching (deterministic tie-break by proximity)
        edges.sort((a, b) -> {
            int cmp = Double.compare(b.score, a.score);
            if (cmp != 0) return cmp;
            int distA = Math.abs(a.baseIdx - a.targetIdx);
            int distB = Math.abs(b.baseIdx - b.targetIdx);
            return Integer.compare(distA, distB);
        });

        boolean[] baseUsed = new boolean[unmatchedBase.size()];
        boolean[] targetUsed = new boolean[unmatchedTarget.size()];
        List<AlignedPair> modified = new ArrayList<>();

        for (Edge e : edges) {
            if (!baseUsed[e.baseIdx] && !targetUsed[e.targetIdx]) {
                baseUsed[e.baseIdx] = true;
                targetUsed[e.targetIdx] = true;
                modified.add(new AlignedPair(
                        unmatchedBase.get(e.baseIdx),
                        unmatchedTarget.get(e.targetIdx),
                        round4(e.score)
                ));
            }
        }

        List<Clause> removed = new ArrayList<>();
        for (int i = 0; i < unmatchedBase.size(); i++) {
            if (!baseUsed[i]) removed.add(unmatchedBase.get(i));
        }

        List<Clause> added = new ArrayList<>();
        for (int j = 0; j < unmatchedTarget.size(); j++) {
            if (!targetUsed[j]) added.add(unmatchedTarget.get(j));
        }

        return new AlignmentResult(modified, removed, added);
    }

    public static double cosineSimilarity(float[] a, float[] b) {
        int len = Math.min(a.length, b.length);
        double dot = 0.0, normA = 0.0, normB = 0.0;
        for (int i = 0; i < len; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        if (normA == 0.0 || normB == 0.0) return 0.0;
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }
}
