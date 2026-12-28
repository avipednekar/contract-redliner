package com.redliner.diff;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NumericDeltaExtractorTest {

    private final NumericDeltaExtractor extractor = new NumericDeltaExtractor();

    @Test
    void detectsDurationShift() {
        List<DiffModels.NumericDelta> deltas = extractor.extractDeltas(
                "Tenant must provide 15 days notice prior to move-out.",
                "Tenant must provide 60 days notice prior to move-out."
        );
        assertThat(deltas).hasSize(1);
        assertThat(deltas.getFirst().kind()).isEqualTo("DURATION");
        assertThat(deltas.getFirst().from()).isEqualTo(15.0);
        assertThat(deltas.getFirst().to()).isEqualTo(60.0);
    }

    @Test
    void detectsCurrencyAndPercentIncreases() {
        List<DiffModels.NumericDelta> deltas = extractor.extractDeltas(
                "Monthly rent is $2,200 with a 2% late fee after 5 days.",
                "Monthly rent is $2,450 with a 5% late fee after 3 days."
        );
        assertThat(deltas).hasSize(3);
        assertThat(deltas).extracting(DiffModels.NumericDelta::kind)
                .containsExactlyInAnyOrder("CURRENCY", "PERCENT", "DURATION");
    }

    @Test
    void ignoresUnchangedNumbers() {
        List<DiffModels.NumericDelta> deltas = extractor.extractDeltas(
                "Deposit of $2,200 refunded within 30 days.",
                "The refundable security deposit of $2,200 will be returned within 30 days."
        );
        assertThat(deltas).isEmpty();
    }
}
