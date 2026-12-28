package com.redliner.common;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/system")
public class SystemController {

    private final AppProperties props;

    public SystemController(AppProperties props) {
        this.props = props;
    }

    public record CapabilitiesResponse(
            String aiProvider,
            String chatModel,
            String embeddingModel,
            int embeddingDim,
            double similarityThreshold,
            long maxUploadBytes,
            boolean demoSeedEnabled
    ) {}

    @GetMapping("/capabilities")
    public CapabilitiesResponse capabilities() {
        return new CapabilitiesResponse(
                props.analysis().provider(),
                props.analysis().chatModel(),
                props.analysis().embeddingModel(),
                props.matching().embeddingDim(),
                props.matching().similarityThreshold(),
                props.storage().maxUploadBytes(),
                props.demo().seedEnabled()
        );
    }
}
