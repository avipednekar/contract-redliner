package com.redliner.ingestion;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;

public final class TextNormalizer {

    private static final Pattern LEADING_SECTION = Pattern.compile(
            "^\\s*(?:(?:section|article|clause)\\s+[ivxlcdm\\d]+(?:\\.\\d+)*\\s*[:.\\-–—]?\\s*|\\d+(?:\\.\\d+)*\\.?\\s+|[a-zA-Z]\\)\\s+|\\([ivxlcdm\\d]+\\)\\s+)",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern MULTI_SPACE = Pattern.compile("\\s+");
    private static final Pattern PUNCT_SPACING = Pattern.compile("\\s+([,.;:!?])");

    private TextNormalizer() {}

    /**
     * Normalizes clause text for Pass 1 exact matching so formatting changes,
     * smart quotes, whitespace differences, and section renumbering still hash identically.
     */
    public static String normalizeForHash(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String s = text
                .replace('\u00A0', ' ')
                .replace('\u2018', '\'')
                .replace('\u2019', '\'')
                .replace('\u201C', '"')
                .replace('\u201D', '"')
                .replace('\u2013', '-')
                .replace('\u2014', '-');

        s = LEADING_SECTION.matcher(s).replaceFirst("");
        s = s.toLowerCase(Locale.ROOT);
        s = MULTI_SPACE.matcher(s).replaceAll(" ").trim();
        s = PUNCT_SPACING.matcher(s).replaceAll("$1");
        return s;
    }

    public static String sha256Hex(String input) {
        return sha256Hex(input.getBytes(StandardCharsets.UTF_8));
    }

    public static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }
}
