package com.redliner.export;

import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.redliner.analysis.AnalysisModels;
import com.redliner.comparison.ComparisonDtos;
import com.redliner.diff.DiffModels;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class PdfReportService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'")
            .withZone(ZoneOffset.UTC);

    public byte[] generateReport(
            ComparisonDtos.ComparisonRunResponse run,
            List<ComparisonDtos.ClauseDiffResponse> diffs
    ) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 36, 36, 40, 40);
        PdfWriter.getInstance(doc, out);
        doc.open();

        Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, new Color(15, 23, 42));
        Font subFont = FontFactory.getFont(FontFactory.HELVETICA, 10, new Color(71, 85, 105));
        Font h2Font = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, new Color(15, 23, 42));
        Font bodyFont = FontFactory.getFont(FontFactory.HELVETICA, 9.5f, new Color(30, 41, 59));
        Font boldFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, new Color(15, 23, 42));
        Font smallMuted = FontFactory.getFont(FontFactory.HELVETICA, 8f, new Color(100, 116, 139));

        doc.add(new Paragraph("Contract & Policy Renewal Redline Report", titleFont));
        doc.add(new Paragraph(run.agreementTitle() + "  |  v" + run.baseVersionNumber() + " → v" + run.targetVersionNumber(), subFont));
        doc.add(new Paragraph("Generated: " + DATE_FMT.format(run.completedAt() != null ? run.completedAt() : run.createdAt())
                + "  |  AI Engine: " + run.aiProvider() + " (" + run.aiModel() + ")", smallMuted));
        doc.add(Chunk.NEWLINE);

        // Overall risk banner
        PdfPTable banner = new PdfPTable(1);
        banner.setWidthPercentage(100);
        Color riskColor = riskColor(run.overallRisk());
        PdfPCell cell = new PdfPCell(new Phrase(
                "Overall Renewal Risk: " + (run.overallRisk() == null ? "PENDING" : run.overallRisk().name())
                        + "\n" + (run.summary() == null ? "" : run.summary()),
                FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11, Color.WHITE)
        ));
        cell.setBackgroundColor(riskColor);
        cell.setPadding(10);
        cell.setBorder(Rectangle.NO_BORDER);
        banner.addCell(cell);
        doc.add(banner);
        doc.add(Chunk.NEWLINE);

        // Summary stats table
        if (run.stats() != null) {
            PdfPTable statsTable = new PdfPTable(5);
            statsTable.setWidthPercentage(100);
            addStatCell(statsTable, "Material", String.valueOf(run.stats().material()));
            addStatCell(statsTable, "Added", String.valueOf(run.stats().added()));
            addStatCell(statsTable, "Removed", String.valueOf(run.stats().removed()));
            addStatCell(statsTable, "Cosmetic Hidden", String.valueOf(run.stats().cosmetic()));
            addStatCell(statsTable, "Unchanged", String.valueOf(run.stats().unchanged()));
            doc.add(statsTable);
            doc.add(Chunk.NEWLINE);
        }

        doc.add(new Paragraph("Material Changes (" + diffs.size() + ")", h2Font));
        doc.add(Chunk.NEWLINE);

        if (diffs.isEmpty()) {
            doc.add(new Paragraph("No material changes were found between these versions.", bodyFont));
        } else {
            for (ComparisonDtos.ClauseDiffResponse d : diffs) {
                PdfPTable card = new PdfPTable(1);
                card.setWidthPercentage(100);
                card.setSpacingAfter(8);

                String heading = d.targetClause() != null && d.targetClause().heading() != null
                        ? d.targetClause().heading()
                        : (d.baseClause() != null && d.baseClause().heading() != null ? d.baseClause().heading() : "Clause");
                String citation = formatCitation(d, run.baseVersionNumber(), run.targetVersionNumber());

                PdfPCell header = new PdfPCell(new Phrase(
                        "[" + d.severity() + "]  " + heading + "   (" + d.changeType() + " · " + d.category() + ")",
                        FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.WHITE)
                ));
                header.setBackgroundColor(riskColor(d.severity()));
                header.setPadding(6);
                header.setBorder(Rectangle.NO_BORDER);
                card.addCell(header);

                PdfPCell body = new PdfPCell();
                body.setPadding(8);
                body.setBackgroundColor(new Color(248, 250, 252));
                body.setBorderColor(new Color(226, 232, 240));

                body.addElement(new Paragraph("Citation: " + citation + "   |   Favors: " + d.favors(), smallMuted));
                body.addElement(new Paragraph("Summary: " + nullSafe(d.plainSummary()), boldFont));
                if (d.numericDeltas() != null && !d.numericDeltas().isEmpty()) {
                    String nums = d.numericDeltas().stream().map(DiffModels.NumericDelta::description).collect(Collectors.joining("; "));
                    body.addElement(new Paragraph("Numeric Trap(s): " + nums,
                            FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, new Color(180, 83, 9))));
                }
                if (d.keywordTraps() != null && !d.keywordTraps().isEmpty()) {
                    String traps = d.keywordTraps().stream().map(t -> t.keyword() + " (" + t.change() + ")").collect(Collectors.joining("; "));
                    body.addElement(new Paragraph("Legal Keyword(s): " + traps,
                            FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, new Color(153, 27, 27))));
                }
                body.addElement(new Paragraph("Risk: " + nullSafe(d.riskExplanation()), bodyFont));
                body.addElement(new Paragraph("Suggested Pushback: " + nullSafe(d.pushbackSuggestion()), bodyFont));
                card.addCell(body);

                doc.add(card);
            }
        }

        doc.add(Chunk.NEWLINE);
        doc.add(new Paragraph(
                "Disclaimer: This report is generated by automated semantic and rule-based analysis for informational review only. It does not constitute legal advice.",
                smallMuted
        ));

        doc.close();
        return out.toByteArray();
    }

    private void addStatCell(PdfPTable table, String label, String value) {
        PdfPCell c = new PdfPCell();
        c.setPadding(6);
        c.setHorizontalAlignment(Element.ALIGN_CENTER);
        c.setBorderColor(new Color(226, 232, 240));
        Paragraph pVal = new Paragraph(value, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13, new Color(15, 23, 42)));
        pVal.setAlignment(Element.ALIGN_CENTER);
        Paragraph pLbl = new Paragraph(label, FontFactory.getFont(FontFactory.HELVETICA, 8, new Color(100, 116, 139)));
        pLbl.setAlignment(Element.ALIGN_CENTER);
        c.addElement(pVal);
        c.addElement(pLbl);
        table.addCell(c);
    }

    private Color riskColor(AnalysisModels.Severity severity) {
        if (severity == null) return new Color(71, 85, 105);
        return switch (severity) {
            case CRITICAL -> new Color(153, 27, 27);
            case HIGH -> new Color(194, 65, 12);
            case MEDIUM -> new Color(180, 83, 9);
            case LOW -> new Color(21, 128, 61);
            case UNCLASSIFIED -> new Color(71, 85, 105);
        };
    }

    private String formatCitation(ComparisonDtos.ClauseDiffResponse d, int v1, int v2) {
        if (d.baseClause() != null && d.targetClause() != null) {
            return "v" + v1 + " " + d.baseClause().citation() + " <-> v" + v2 + " " + d.targetClause().citation();
        }
        if (d.targetClause() != null) return "v" + v2 + " " + d.targetClause().citation() + " (added)";
        if (d.baseClause() != null) return "v" + v1 + " " + d.baseClause().citation() + " (removed)";
        return "Clause";
    }

    private String nullSafe(String s) {
        return s == null ? "" : s;
    }
}
