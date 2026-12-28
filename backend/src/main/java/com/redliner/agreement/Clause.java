package com.redliner.agreement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "clauses")
public class Clause {

    @Id
    private UUID id;

    @Column(name = "version_id", nullable = false)
    private UUID versionId;

    @Column(name = "order_index", nullable = false)
    private int orderIndex;

    @Column(name = "section_ref")
    private String sectionRef;

    @Column(name = "heading")
    private String heading;

    @Column(name = "page_start")
    private Integer pageStart;

    @Column(name = "page_end")
    private Integer pageEnd;

    @Column(name = "raw_text", nullable = false)
    private String rawText;

    @Column(name = "normalized_hash", nullable = false)
    private String normalizedHash;

    protected Clause() {}

    public Clause(
            UUID id,
            UUID versionId,
            int orderIndex,
            String sectionRef,
            String heading,
            Integer pageStart,
            Integer pageEnd,
            String rawText,
            String normalizedHash
    ) {
        this.id = id;
        this.versionId = versionId;
        this.orderIndex = orderIndex;
        this.sectionRef = sectionRef;
        this.heading = heading;
        this.pageStart = pageStart;
        this.pageEnd = pageEnd;
        this.rawText = rawText;
        this.normalizedHash = normalizedHash;
    }

    public UUID getId() { return id; }
    public UUID getVersionId() { return versionId; }
    public int getOrderIndex() { return orderIndex; }
    public String getSectionRef() { return sectionRef; }
    public String getHeading() { return heading; }
    public Integer getPageStart() { return pageStart; }
    public Integer getPageEnd() { return pageEnd; }
    public String getRawText() { return rawText; }
    public String getNormalizedHash() { return normalizedHash; }

    public String citation() {
        StringBuilder sb = new StringBuilder();
        if (pageStart != null) {
            sb.append("p.").append(pageStart);
            if (pageEnd != null && !pageEnd.equals(pageStart)) {
                sb.append("-").append(pageEnd);
            }
        }
        if (sectionRef != null && !sectionRef.isBlank()) {
            if (!sb.isEmpty()) sb.append(" ");
            sb.append("§").append(sectionRef);
        }
        return sb.isEmpty() ? "¶" + (orderIndex + 1) : sb.toString();
    }
}
