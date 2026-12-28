package com.redliner.analysis;

import java.util.List;

public interface DiffAnalyzer {
    AnalysisModels.ClauseAnalysisResult analyze(AnalysisModels.AnalysisInput input);

    String generatePushbackEmail(
            String agreementTitle,
            int baseVersion,
            int targetVersion,
            AnalysisModels.EmailTone tone,
            List<AnalysisModels.PushbackItem> items
    );
}
