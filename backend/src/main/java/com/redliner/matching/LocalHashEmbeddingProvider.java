package com.redliner.matching;

import com.redliner.common.AppProperties;
import com.redliner.ingestion.TextNormalizer;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic 768-dim lexical+trigram hashed embedding provider for offline dev/mock/CI.
 * Produces real cosine similarity for edited/paraphrased clauses without calling external APIs.
 */
@Component
@Profile({"mock", "test"})
public class LocalHashEmbeddingProvider implements EmbeddingProvider {

    private static final Pattern TOKEN = Pattern.compile("[a-z0-9]+");
    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "that", "this", "with", "from", "are", "was", "were", "will", "have", "has"
    );

    private final int dim;
    private final String modelId;

    public LocalHashEmbeddingProvider(AppProperties props) {
        this.dim = props.matching().embeddingDim();
        this.modelId = props.analysis().provider() + ":" + props.analysis().embeddingModel();
    }

    @Override
    public String modelId() {
        return modelId;
    }

    @Override
    public int dimension() {
        return dim;
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        List<float[]> out = new ArrayList<>(texts.size());
        for (String text : texts) {
            out.add(embedSingle(text));
        }
        return out;
    }

    private float[] embedSingle(String raw) {
        float[] vec = new float[dim];
        String norm = TextNormalizer.normalizeForHash(raw);
        if (norm.isEmpty()) {
            return vec;
        }
        List<String> tokens = new ArrayList<>();
        Matcher m = TOKEN.matcher(norm);
        while (m.find()) {
            String tok = m.group();
            if (!STOP_WORDS.contains(tok)) {
                tokens.add(tok);
                addFeature(vec, "w:" + tok, 2.0f);
                // Character trigrams give robustness to inflections and minor rewrites
                if (tok.length() >= 4) {
                    for (int i = 0; i <= tok.length() - 3; i++) {
                        addFeature(vec, "g:" + tok.substring(i, i + 3), 0.35f);
                    }
                }
            }
        }
        // Word bigrams capture phrase structure
        for (int i = 0; i < tokens.size() - 1; i++) {
            addFeature(vec, "b:" + tokens.get(i) + "_" + tokens.get(i + 1), 1.0f);
        }

        double normSq = 0.0;
        for (float v : vec) normSq += v * v;
        if (normSq > 0.0) {
            float inv = (float) (1.0 / Math.sqrt(normSq));
            for (int i = 0; i < vec.length; i++) vec[i] *= inv;
        }
        return vec;
    }

    private void addFeature(float[] vec, String feature, float weight) {
        int h = feature.hashCode();
        int idx = Math.floorMod(h, dim);
        float sign = ((h >>> 16) & 1) == 0 ? 1.0f : -1.0f;
        vec[idx] += sign * weight;
    }
}
