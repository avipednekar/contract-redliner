package com.redliner.diff;

import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic safety net that extracts currency amounts, percentages, and durations
 * so sneaky numeric changes (e.g., 15 days -> 60 days, $1,200 -> $1,350, 2% -> 5%) are never missed.
 */
@Service
public class NumericDeltaExtractor {

    private static final Pattern CURRENCY_PATTERN = Pattern.compile(
            "(?:(?<sym>[$₹€£])|(?<code>USD|INR|EUR|GBP)\\s?)\\s*(?<num>\\d{1,3}(?:,\\d{3})*(?:\\.\\d+)?|\\d+(?:\\.\\d+)?)(?<mult>\\s*(?:k|thousand|m|million|lakh|crore))?",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern PERCENT_PATTERN = Pattern.compile(
            "(?<num>\\d+(?:\\.\\d+)?)\\s*(?:%|percent\\b)",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern DURATION_PATTERN = Pattern.compile(
            "(?<num>\\d+(?:\\.\\d+)?)\\s*(?:\\([\\w\\s-]+\\)\\s*)?(?<unit>business\\s+days?|calendar\\s+days?|days?|weeks?|months?|years?|hours?)\\b",
            Pattern.CASE_INSENSITIVE
    );

    private record ExtractedValue(String kind, String unit, double value, String raw) {}

    public List<DiffModels.NumericDelta> extractDeltas(String baseText, String targetText) {
        String safeBase = baseText == null ? "" : baseText;
        String safeTarget = targetText == null ? "" : targetText;

        List<DiffModels.NumericDelta> deltas = new ArrayList<>();
        compareGroup(extractCurrencies(safeBase), extractCurrencies(safeTarget), deltas);
        compareGroup(extractPercents(safeBase), extractPercents(safeTarget), deltas);
        compareGroup(extractDurations(safeBase), extractDurations(safeTarget), deltas);
        return deltas;
    }

    private List<ExtractedValue> extractCurrencies(String text) {
        List<ExtractedValue> out = new ArrayList<>();
        Matcher m = CURRENCY_PATTERN.matcher(text);
        while (m.find()) {
            double val = parseNumber(m.group("num"));
            String mult = m.group("mult");
            if (mult != null) {
                String ml = mult.trim().toLowerCase(Locale.ROOT);
                if (ml.equals("k") || ml.equals("thousand")) val *= 1_000;
                else if (ml.equals("m") || ml.equals("million")) val *= 1_000_000;
                else if (ml.equals("lakh")) val *= 100_000;
                else if (ml.equals("crore")) val *= 10_000_000;
            }
            String unit = m.group("sym") != null ? m.group("sym") : m.group("code").toUpperCase(Locale.ROOT);
            out.add(new ExtractedValue("CURRENCY", normalizeCurrency(unit), val, m.group().trim()));
        }
        return out;
    }

    private List<ExtractedValue> extractPercents(String text) {
        List<ExtractedValue> out = new ArrayList<>();
        Matcher m = PERCENT_PATTERN.matcher(text);
        while (m.find()) {
            out.add(new ExtractedValue("PERCENT", "%", parseNumber(m.group("num")), m.group().trim()));
        }
        return out;
    }

    private List<ExtractedValue> extractDurations(String text) {
        List<ExtractedValue> out = new ArrayList<>();
        Matcher m = DURATION_PATTERN.matcher(text);
        while (m.find()) {
            String unit = m.group("unit").toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            if (unit.endsWith("s")) unit = unit.substring(0, unit.length() - 1);
            out.add(new ExtractedValue("DURATION", unit + "s", parseNumber(m.group("num")), m.group().trim()));
        }
        return out;
    }

    private void compareGroup(
            List<ExtractedValue> baseVals,
            List<ExtractedValue> targetVals,
            List<DiffModels.NumericDelta> deltas
    ) {
        Map<String, List<ExtractedValue>> baseByUnit = new LinkedHashMap<>();
        Map<String, List<ExtractedValue>> targetByUnit = new LinkedHashMap<>();
        for (ExtractedValue v : baseVals) baseByUnit.computeIfAbsent(v.unit, k -> new ArrayList<>()).add(v);
        for (ExtractedValue v : targetVals) targetByUnit.computeIfAbsent(v.unit, k -> new ArrayList<>()).add(v);

        Set<String> allUnits = new LinkedHashSet<>();
        allUnits.addAll(baseByUnit.keySet());
        allUnits.addAll(targetByUnit.keySet());

        for (String unit : allUnits) {
            List<ExtractedValue> bl = new ArrayList<>(baseByUnit.getOrDefault(unit, List.of()));
            List<ExtractedValue> tl = new ArrayList<>(targetByUnit.getOrDefault(unit, List.of()));

            // Remove identical values first so unchanged figures don't create noise
            Iterator<ExtractedValue> bi = bl.iterator();
            while (bi.hasNext()) {
                ExtractedValue bv = bi.next();
                int matchIdx = -1;
                for (int i = 0; i < tl.size(); i++) {
                    if (Double.compare(tl.get(i).value, bv.value) == 0) {
                        matchIdx = i;
                        break;
                    }
                }
                if (matchIdx >= 0) {
                    bi.remove();
                    tl.remove(matchIdx);
                }
            }

            int paired = Math.min(bl.size(), tl.size());
            for (int i = 0; i < paired; i++) {
                ExtractedValue bv = bl.get(i);
                ExtractedValue tv = tl.get(i);
                deltas.add(new DiffModels.NumericDelta(
                        bv.kind, unit, bv.value, tv.value, bv.raw, tv.raw,
                        bv.raw + " → " + tv.raw
                ));
            }
            for (int i = paired; i < bl.size(); i++) {
                ExtractedValue bv = bl.get(i);
                deltas.add(new DiffModels.NumericDelta(
                        bv.kind, unit, bv.value, null, bv.raw, null,
                        "Removed " + bv.raw
                ));
            }
            for (int i = paired; i < tl.size(); i++) {
                ExtractedValue tv = tl.get(i);
                deltas.add(new DiffModels.NumericDelta(
                        tv.kind, unit, null, tv.value, null, tv.raw,
                        "Added " + tv.raw
                ));
            }
        }
    }

    private double parseNumber(String num) {
        return Double.parseDouble(num.replace(",", ""));
    }

    private String normalizeCurrency(String raw) {
        return switch (raw) {
            case "$", "USD" -> "USD";
            case "₹", "INR" -> "INR";
            case "€", "EUR" -> "EUR";
            case "£", "GBP" -> "GBP";
            default -> raw;
        };
    }
}
