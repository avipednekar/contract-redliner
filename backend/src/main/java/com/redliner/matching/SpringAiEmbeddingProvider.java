package com.redliner.matching;

import com.redliner.common.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@Profile({"gemini", "openai", "ollama"})
public class SpringAiEmbeddingProvider implements EmbeddingProvider {

    private static final Logger log = LoggerFactory.getLogger(SpringAiEmbeddingProvider.class);

    private final EmbeddingModel embeddingModel;
    private final int expectedDim;
    private final int batchSize;
    private final String modelId;

    public SpringAiEmbeddingProvider(EmbeddingModel embeddingModel, AppProperties props) {
        this.embeddingModel = embeddingModel;
        this.expectedDim = props.matching().embeddingDim();
        this.batchSize = Math.max(1, props.matching().embeddingBatchSize());
        this.modelId = props.analysis().provider() + ":" + props.analysis().embeddingModel();
        log.info("Initialized Spring AI EmbeddingProvider {} expecting {} dimensions", this.modelId, this.expectedDim);
    }

    @Override
    public String modelId() {
        return modelId;
    }

    @Override
    public int dimension() {
        return expectedDim;
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        List<float[]> all = new ArrayList<>(texts.size());
        for (int start = 0; start < texts.size(); start += batchSize) {
            int end = Math.min(texts.size(), start + batchSize);
            List<String> batch = texts.subList(start, end);
            EmbeddingResponse response = embeddingModel.embedForResponse(batch);
            response.getResults().forEach(r -> {
                float[] vec = r.getOutput();
                if (vec.length != expectedDim) {
                    throw new IllegalStateException(String.format(
                            "Embedding model %s returned %d dimensions, but schema expects %d. " +
                                    "Adjust model dimensions or APP_EMBEDDING_DIM + Flyway migration.",
                            modelId, vec.length, expectedDim));
                }
                all.add(vec);
            });
        }
        return all;
    }
}
