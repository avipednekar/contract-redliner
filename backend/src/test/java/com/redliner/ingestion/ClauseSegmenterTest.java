package com.redliner.ingestion;

import com.redliner.common.AppProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ClauseSegmenterTest {

    private ClauseSegmenter createSegmenter() {
        AppProperties props = new AppProperties(
                null, null, null,
                new AppProperties.Ingestion(30, 2500),
                null, null, null
        );
        return new ClauseSegmenter(props);
    }

    @Test
    void segmentsNumberedSectionsWithPageMetadata() {
        ClauseSegmenter segmenter = createSegmenter();
        List<ExtractedPage> pages = List.of(
                new ExtractedPage(1, "1. Rent: Tenant shall pay $2,000 per month on the first day.\n\n2. Deposit: Refundable within 30 days."),
                new ExtractedPage(2, "3. Termination: Either party may terminate with 30 days written notice.")
        );

        List<ClauseSegmenter.SegmentedClause> clauses = segmenter.segment(pages);
        assertThat(clauses).hasSize(3);
        assertThat(clauses.get(0).sectionRef()).isEqualTo("1");
        assertThat(clauses.get(0).pageStart()).isEqualTo(1);
        assertThat(clauses.get(2).sectionRef()).isEqualTo("3");
        assertThat(clauses.get(2).pageStart()).isEqualTo(2);
    }

    @Test
    void renumberedIdenticalClauseProducesSameNormalizedHash() {
        String h1 = TextNormalizer.sha256Hex(TextNormalizer.normalizeForHash(
                "3.2 Landlord shall maintain all plumbing and heating systems."));
        String h2 = TextNormalizer.sha256Hex(TextNormalizer.normalizeForHash(
                "7.1 Landlord   shall maintain all plumbing and heating systems."));
        assertThat(h1).isEqualTo(h2);
    }
}
