package com.redliner.matching;

import java.util.List;

public interface EmbeddingProvider {
    String modelId();
    int dimension();
    List<float[]> embed(List<String> texts);
}
