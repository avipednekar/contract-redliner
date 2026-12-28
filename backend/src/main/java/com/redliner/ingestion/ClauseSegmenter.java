package com.redliner.ingestion;

import com.redliner.common.AppProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class ClauseSegmenter {

    private static final Pattern SECTION_HEADER_PATTERN = Pattern.compile(
            "^\\s*(?:(Section|Article|Clause)\\s+([IVXLCDM\\d]+(?:\\.\\d+)*)(?:\\s*[:.\\-–—]\\s*(.*))?|" +
                    "(\\d+(?:\\.\\d+)+|\\d+\\.)\\s+([A-Z][^\\n]{0,140}))$"
    );

    private static final Pattern SENTENCE_SPLIT = Pattern.compile("(?<=[.!?])\\s+(?=[A-Z0-9(\"'\\[])");

    private final int maxClauseChars;

    public ClauseSegmenter(AppProperties props) {
        this.maxClauseChars = props.ingestion().maxClauseChars();
    }

    public record SegmentedClause(
            int orderIndex,
            String sectionRef,
            String heading,
            int pageStart,
            int pageEnd,
            String rawText,
            String normalizedHash
    ) {}

    private static class MutableBlock {
        String sectionRef;
        String heading;
        int pageStart;
        int pageEnd;
        final StringBuilder body = new StringBuilder();

        MutableBlock(String sectionRef, String heading, int pageStart) {
            this.sectionRef = sectionRef;
            this.heading = heading;
            this.pageStart = pageStart;
            this.pageEnd = pageStart;
        }

        void appendLine(String line, int page) {
            if (!body.isEmpty()) body.append("\n");
            body.append(line);
            this.pageEnd = Math.max(this.pageEnd, page);
        }

        boolean hasContent() {
            return !body.toString().isBlank();
        }
    }

    public List<SegmentedClause> segment(List<ExtractedPage> pages) {
        List<MutableBlock> blocks = new ArrayList<>();
        MutableBlock current = null;
        boolean foundStructuredHeaders = false;

        for (ExtractedPage page : pages) {
            String[] lines = page.text().split("\n");
            for (String rawLine : lines) {
                String line = rawLine.trim();
                if (line.isEmpty()) {
                    if (current != null && !foundStructuredHeaders && current.hasContent()) {
                        // Keep paragraph breaks as separate blocks only when no section headers detected yet
                        blocks.add(current);
                        current = null;
                    } else if (current != null && current.hasContent()) {
                        current.appendLine("", page.pageNumber());
                    }
                    continue;
                }

                // Skip trivial standalone page numbers like "Page 2 of 8" or "2"
                if (line.matches("(?i)^(page\\s+\\d+(\\s+of\\s+\\d+)?|\\d{1,3})$")) {
                    continue;
                }

                HeaderMatch header = matchHeader(line);
                if (header != null) {
                    foundStructuredHeaders = true;
                    if (current != null && current.hasContent()) {
                        blocks.add(current);
                    }
                    current = new MutableBlock(header.ref(), header.heading(), page.pageNumber());
                    current.appendLine(line, page.pageNumber());
                } else {
                    if (current == null) {
                        current = new MutableBlock(null, null, page.pageNumber());
                    }
                    current.appendLine(line, page.pageNumber());
                }
            }
        }
        if (current != null && current.hasContent()) {
            blocks.add(current);
        }

        // If the document used structured headers, merge any preamble fragments only if tiny,
        // otherwise keep every real block; also split blocks exceeding maxClauseChars.
        List<SegmentedClause> result = new ArrayList<>();
        int index = 0;
        for (MutableBlock block : blocks) {
            String cleaned = block.body.toString().replaceAll("\n{3,}", "\n\n").trim();
            if (cleaned.length() < 12) {
                continue;
            }
            for (String chunk : splitIfOversized(cleaned)) {
                String trimmed = chunk.trim();
                if (trimmed.isEmpty()) continue;
                String heading = block.heading != null ? truncate(block.heading, 255) : deriveHeading(trimmed);
                String sectionRef = block.sectionRef != null ? truncate(block.sectionRef, 100) : null;
                String hash = TextNormalizer.sha256Hex(TextNormalizer.normalizeForHash(trimmed));
                result.add(new SegmentedClause(
                        index++,
                        sectionRef,
                        heading,
                        block.pageStart,
                        block.pageEnd,
                        trimmed,
                        hash
                ));
            }
        }
        return result;
    }

    private record HeaderMatch(String ref, String heading) {}

    private HeaderMatch matchHeader(String line) {
        if (line.length() > 160) {
            return null;
        }
        // Only treat numbered lines as section headers if they look like a real clause/title
        Matcher m = SECTION_HEADER_PATTERN.matcher(line);
        if (!m.matches()) {
            return null;
        }
        if (m.group(1) != null) {
            String ref = m.group(2);
            String title = m.group(3);
            if (title != null && !title.isBlank()) {
                return new HeaderMatch(ref, title.trim());
            }
            return new HeaderMatch(ref, m.group(1) + " " + ref);
        } else {
            String ref = m.group(4).replaceAll("\\.$", "");
            String rest = m.group(5).trim();
            // Extract heading up to first colon/period if inline body follows
            String heading = rest;
            int colonIdx = rest.indexOf(':');
            if (colonIdx > 0 && colonIdx <= 70) {
                heading = rest.substring(0, colonIdx).trim();
            } else if (rest.length() > 80) {
                int dotIdx = rest.indexOf('.');
                if (dotIdx > 0 && dotIdx <= 80) {
                    heading = rest.substring(0, dotIdx).trim();
                } else {
                    heading = rest.substring(0, 77).trim() + "...";
                }
            }
            return new HeaderMatch(ref, heading);
        }
    }

    private List<String> splitIfOversized(String text) {
        if (text.length() <= maxClauseChars) {
            return List.of(text);
        }
        List<String> chunks = new ArrayList<>();
        String[] paragraphs = text.split("\n\n+");
        StringBuilder buf = new StringBuilder();
        for (String p : paragraphs) {
            if (p.length() > maxClauseChars) {
                if (!buf.isEmpty()) {
                    chunks.add(buf.toString());
                    buf.setLength(0);
                }
                for (String sentence : SENTENCE_SPLIT.split(p)) {
                    if (!buf.isEmpty() && buf.length() + sentence.length() + 1 > maxClauseChars) {
                        chunks.add(buf.toString());
                        buf.setLength(0);
                    }
                    if (!buf.isEmpty()) buf.append(" ");
                    buf.append(sentence);
                }
            } else {
                if (!buf.isEmpty() && buf.length() + p.length() + 2 > maxClauseChars) {
                    chunks.add(buf.toString());
                    buf.setLength(0);
                }
                if (!buf.isEmpty()) buf.append("\n\n");
                buf.append(p);
            }
        }
        if (!buf.isEmpty()) {
            chunks.add(buf.toString());
        }
        return chunks;
    }

    private String deriveHeading(String text) {
        String firstLine = text.split("\n")[0].trim();
        return truncate(firstLine, 80);
    }

    private String truncate(String s, int maxLen) {
        return s.length() <= maxLen ? s : s.substring(0, maxLen - 3) + "...";
    }
}
