package com.redliner.common;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        Jwt jwt,
        Cors cors,
        Storage storage,
        Ingestion ingestion,
        Matching matching,
        Analysis analysis,
        Demo demo
) {
    public record Jwt(String secret, long ttlSeconds, String issuer) {}
    public record Cors(List<String> allowedOrigins) {}
    public record Storage(String root, long maxUploadBytes) {}
    public record Ingestion(int minCharsPerPage, int maxClauseChars) {}
    public record Matching(int embeddingDim, double similarityThreshold, int embeddingBatchSize) {}
    public record Analysis(int maxConcurrency, String provider, String chatModel, String embeddingModel) {}
    public record Demo(boolean seedEnabled, String email, String password, String displayName) {}
}
