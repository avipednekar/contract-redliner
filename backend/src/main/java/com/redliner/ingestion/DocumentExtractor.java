package com.redliner.ingestion;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.tika.Tika;
import org.apache.tika.exception.TikaException;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Component
public class DocumentExtractor {

    private final Tika tika = new Tika();

    public record ExtractionResult(
            String detectedMimeType,
            int pageCount,
            List<ExtractedPage> pages,
            double avgCharsPerPage
    ) {}

    public String detectMimeType(byte[] content, String filename) {
        return tika.detect(content, filename);
    }

    public ExtractionResult extract(byte[] content, String filename, String mimeType) throws IOException {
        String lower = filename == null ? "" : filename.toLowerCase();
        boolean isPdf = "application/pdf".equalsIgnoreCase(mimeType) || lower.endsWith(".pdf");
        boolean isText = (mimeType != null && mimeType.startsWith("text/"))
                || lower.endsWith(".txt") || lower.endsWith(".md");

        List<ExtractedPage> pages;
        if (isPdf) {
            pages = extractPdfPages(content);
        } else if (isText) {
            pages = extractTextPages(new String(content, StandardCharsets.UTF_8));
        } else {
            pages = extractWithTika(content);
        }

        int pageCount = Math.max(1, pages.size());
        long totalChars = pages.stream()
                .mapToLong(p -> p.text().replaceAll("\\s+", "").length())
                .sum();
        double avgChars = (double) totalChars / pageCount;

        return new ExtractionResult(mimeType, pageCount, pages, avgChars);
    }

    private List<ExtractedPage> extractPdfPages(byte[] content) throws IOException {
        List<ExtractedPage> pages = new ArrayList<>();
        try (PDDocument doc = Loader.loadPDF(content)) {
            if (doc.isEncrypted()) {
                throw new IOException("PDF is password-protected or encrypted");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            int total = doc.getNumberOfPages();
            for (int page = 1; page <= total; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(doc);
                pages.add(new ExtractedPage(page, normalizeLineEndings(text)));
            }
        }
        return pages;
    }

    private List<ExtractedPage> extractTextPages(String rawText) {
        String normalized = normalizeLineEndings(rawText);
        // Respect explicit form-feed page breaks if present
        String[] rawPages = normalized.split("\f");
        List<ExtractedPage> pages = new ArrayList<>();
        for (int i = 0; i < rawPages.length; i++) {
            pages.add(new ExtractedPage(i + 1, rawPages[i]));
        }
        return pages;
    }

    private List<ExtractedPage> extractWithTika(byte[] content) throws IOException {
        try {
            String text = normalizeLineEndings(tika.parseToString(new ByteArrayInputStream(content)));
            // Estimate pages at ~3000 chars if format doesn't emit form-feeds
            String[] split = text.split("\f");
            if (split.length > 1) {
                List<ExtractedPage> pages = new ArrayList<>();
                for (int i = 0; i < split.length; i++) {
                    pages.add(new ExtractedPage(i + 1, split[i]));
                }
                return pages;
            }
            List<ExtractedPage> pages = new ArrayList<>();
            int chunkSize = 3000;
            int idx = 0;
            int pageNo = 1;
            while (idx < text.length()) {
                int end = Math.min(text.length(), idx + chunkSize);
                if (end < text.length()) {
                    int breakPos = text.lastIndexOf("\n\n", end);
                    if (breakPos > idx + 500) {
                        end = breakPos;
                    }
                }
                pages.add(new ExtractedPage(pageNo++, text.substring(idx, end)));
                idx = end;
            }
            if (pages.isEmpty()) {
                pages.add(new ExtractedPage(1, ""));
            }
            return pages;
        } catch (TikaException e) {
            throw new IOException("Failed to parse document: " + e.getMessage(), e);
        }
    }

    private String normalizeLineEndings(String text) {
        if (text == null) return "";
        return text.replace("\r\n", "\n").replace("\r", "\n");
    }
}
