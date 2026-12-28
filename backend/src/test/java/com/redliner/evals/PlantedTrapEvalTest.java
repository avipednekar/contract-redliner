package com.redliner.evals;

import com.redliner.agreement.Clause;
import com.redliner.analysis.AnalysisModels;
import com.redliner.analysis.MockDiffAnalyzer;
import com.redliner.analysis.RiskScorer;
import com.redliner.common.AppProperties;
import com.redliner.diff.DiffModels;
import com.redliner.diff.LegalKeywordTrapDetector;
import com.redliner.diff.NumericDeltaExtractor;
import com.redliner.ingestion.TextNormalizer;
import com.redliner.matching.BipartiteAligner;
import com.redliner.matching.HashMatcher;
import com.redliner.matching.LocalHashEmbeddingProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Planted-trap evaluation suite validating Pass 1 hash match, Pass 2 semantic alignment,
 * numeric trap detection, legal keyword detection, cosmetic filtering, and risk scoring.
 */
class PlantedTrapEvalTest {

    private HashMatcher hashMatcher;
    private LocalHashEmbeddingProvider embeddingProvider;
    private BipartiteAligner aligner;
    private NumericDeltaExtractor numericExtractor;
    private LegalKeywordTrapDetector trapDetector;
    private MockDiffAnalyzer analyzer;
    private RiskScorer riskScorer;

    @BeforeEach
    void setup() {
        AppProperties props = new AppProperties(
                null, null, null,
                new AppProperties.Ingestion(30, 2500),
                new AppProperties.Matching(768, 0.72, 32),
                new AppProperties.Analysis(2, "mock", "deterministic-rules-v1", "local-hash-embed-768"),
                null
        );
        hashMatcher = new HashMatcher();
        embeddingProvider = new LocalHashEmbeddingProvider(props);
        aligner = new BipartiteAligner();
        numericExtractor = new NumericDeltaExtractor();
        trapDetector = new LegalKeywordTrapDetector();
        analyzer = new MockDiffAnalyzer();
        riskScorer = new RiskScorer();
    }

    private Clause clause(int order, String ref, int page, String heading, String text) {
        return new Clause(
                UUID.randomUUID(),
                UUID.randomUUID(),
                order, ref, heading, page, page, text,
                TextNormalizer.sha256Hex(TextNormalizer.normalizeForHash(text))
        );
    }

    private AnalysisModels.ClauseAnalysisResult runAnalysis(DiffModels.ChangeType type, Clause base, Clause target, Double sim) {
        String b = base == null ? null : base.getRawText();
        String t = target == null ? null : target.getRawText();
        List<DiffModels.NumericDelta> nums = numericExtractor.extractDeltas(b, t);
        List<DiffModels.KeywordTrap> traps = trapDetector.detect(b, t);
        var raw = analyzer.analyze(new AnalysisModels.AnalysisInput(
                type,
                base == null ? null : base.citation(),
                target == null ? null : target.citation(),
                target != null ? target.getHeading() : base.getHeading(),
                b, t, sim, nums, traps
        ));
        return riskScorer.applyDeterministicFloor(raw, nums, traps);
    }

    private Map<UUID, float[]> embedAll(List<Clause> clauses) {
        List<float[]> vecs = embeddingProvider.embed(clauses.stream().map(Clause::getRawText).toList());
        Map<UUID, float[]> map = new HashMap<>();
        for (int i = 0; i < clauses.size(); i++) map.put(clauses.get(i).getId(), vecs.get(i));
        return map;
    }

    @Test
    void trap1_cleanIdenticalRenewalHasZeroMaterialChanges() {
        List<Clause> v1 = List.of(
                clause(0, "1", 1, "Rent", "1. Tenant pays $2,000 monthly rent."),
                clause(1, "2", 1, "Deposit", "2. Security deposit is refundable within 30 days.")
        );
        List<Clause> v2 = List.of(
                clause(0, "1", 1, "Rent", "1. Tenant pays $2,000 monthly rent."),
                clause(1, "2", 1, "Deposit", "2. Security deposit is refundable within 30 days.")
        );
        var res = hashMatcher.match(v1, v2);
        assertThat(res.unchanged()).hasSize(2);
        assertThat(res.unmatchedBase()).isEmpty();
        assertThat(res.unmatchedTarget()).isEmpty();
    }

    @Test
    void trap2_renumberedClauseMovedThreePagesAwayMatchesExact() {
        Clause c1 = clause(0, "2.1", 1, "Utilities", "2.1 Tenant is responsible for electricity, gas, and internet service throughout the lease.");
        Clause c2 = clause(5, "9.4", 4, "Utilities", "9.4 Tenant is responsible for electricity, gas, and internet service throughout the lease.");
        var res = hashMatcher.match(List.of(c1), List.of(c2));
        assertThat(res.unchanged()).hasSize(1);
    }

    @Test
    void trap3_cosmeticEditFlaggedAsCosmetic() {
        Clause c1 = clause(0, "1", 1, "Maintenance", "1. Landlord shall maintain the plumbing, heating, and electrical systems in habitable condition.");
        Clause c2 = clause(0, "1", 1, "Maintenance", "1. Landlord shall maintain the plumbing, heating, and electrical systems in good habitable condition.");
        var map = embedAll(List.of(c1, c2));
        var aligned = aligner.align(List.of(c1), List.of(c2), map, 0.72);
        assertThat(aligned.modified()).hasSize(1);
        var analysis = runAnalysis(DiffModels.ChangeType.MODIFIED, c1, c2, aligned.modified().getFirst().similarity());
        assertThat(analysis.isCosmetic()).isTrue();
    }

    @Test
    void trap4_sneakyNoticeWindowChangeCaughtAndFlaggedHigh() {
        Clause c1 = clause(0, "4", 2, "Notice", "4. Either party may terminate by giving 30 days prior written notice before expiration.");
        Clause c2 = clause(0, "4", 2, "Notice", "4. Either party may terminate by giving 60 days prior written notice before expiration.");
        var nums = numericExtractor.extractDeltas(c1.getRawText(), c2.getRawText());
        assertThat(nums).anyMatch(d -> "DURATION".equals(d.kind()) && d.from() == 30.0 && d.to() == 60.0);
        var analysis = runAnalysis(DiffModels.ChangeType.MODIFIED, c1, c2, 0.95);
        assertThat(analysis.isCosmetic()).isFalse();
        assertThat(analysis.severity().rank()).isGreaterThanOrEqualTo(AnalysisModels.Severity.HIGH.rank());
    }

    @Test
    void trap5_pricingAndPercentCreepDetected() {
        Clause c1 = clause(0, "2", 1, "Rent", "2. Monthly rent is $2,200 with a 2% late fee.");
        Clause c2 = clause(0, "2", 1, "Rent", "2. Monthly rent is $2,550 with a 5% late fee.");
        var analysis = runAnalysis(DiffModels.ChangeType.MODIFIED, c1, c2, 0.86);
        assertThat(analysis.category()).isEqualTo(AnalysisModels.Category.PRICING);
        assertThat(analysis.isCosmetic()).isFalse();
        assertThat(analysis.severity().rank()).isGreaterThanOrEqualTo(AnalysisModels.Severity.HIGH.rank());
    }

    @Test
    void trap6_droppedWarrantyClauseFlaggedRemovedHigh() {
        Clause warranty = clause(0, "6", 3, "Appliance Warranty",
                "6. Landlord warrants that the refrigerator, oven, and dishwasher will be repaired or replaced at Landlord's expense.");
        var analysis = runAnalysis(DiffModels.ChangeType.REMOVED, warranty, null, null);
        assertThat(analysis.isCosmetic()).isFalse();
        assertThat(analysis.severity().rank()).isGreaterThanOrEqualTo(AnalysisModels.Severity.HIGH.rank());
    }

    @Test
    void trap7_addedBindingArbitrationFlaggedCritical() {
        Clause arb = clause(0, "9", 5, "Dispute Resolution",
                "9. Any dispute shall be resolved exclusively through binding arbitration, and Tenant agrees to a class action waiver.");
        var analysis = runAnalysis(DiffModels.ChangeType.ADDED, null, arb, null);
        assertThat(analysis.category()).isEqualTo(AnalysisModels.Category.ARBITRATION);
        assertThat(analysis.severity()).isEqualTo(AnalysisModels.Severity.CRITICAL);
    }

    @Test
    void trap8_modalVerbFlipMayToShallDetected() {
        Clause c1 = clause(0, "5", 2, "Inspection", "5. Landlord may inspect the premises once per quarter and may adjust shared parking rules.");
        Clause c2 = clause(0, "5", 2, "Inspection", "5. Landlord shall inspect the premises once per quarter and shall adjust shared parking rules.");
        var traps = trapDetector.detect(c1.getRawText(), c2.getRawText());
        assertThat(traps).anyMatch(t -> t.keyword().contains("may") && t.keyword().contains("shall"));
    }

    @Test
    void deterministicFloorOverridesLlmDownplay() {
        var downplayed = new AnalysisModels.ClauseAnalysisResult(
                true, AnalysisModels.Category.PRICING, AnalysisModels.Severity.LOW,
                AnalysisModels.Favors.NEUTRAL, "Minor wording change", "None", "None"
        );
        var deltas = numericExtractor.extractDeltas("Fee is $100.", "Fee is $200.");
        var floored = riskScorer.applyDeterministicFloor(downplayed, deltas, List.of());
        assertThat(floored.isCosmetic()).isFalse();
        assertThat(floored.severity()).isEqualTo(AnalysisModels.Severity.HIGH);
    }
}
