package com.redliner.diff;

import com.github.difflib.DiffUtils;
import com.github.difflib.patch.AbstractDelta;
import com.github.difflib.patch.Patch;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class WordDiffService {

    // Preserve words, currency/number strings, punctuation, and whitespace separately for crisp inline highlights
    private static final Pattern TOKENIZER = Pattern.compile("\\S+|\\s+");

    public List<DiffModels.WordDiffToken> diff(String baseText, String targetText) {
        if (baseText == null && targetText == null) return List.of();
        if (baseText == null) return List.of(new DiffModels.WordDiffToken(DiffModels.TokenOp.INSERT, targetText));
        if (targetText == null) return List.of(new DiffModels.WordDiffToken(DiffModels.TokenOp.DELETE, baseText));

        List<String> baseTokens = tokenize(baseText);
        List<String> targetTokens = tokenize(targetText);
        Patch<String> patch = DiffUtils.diff(baseTokens, targetTokens);

        List<DiffModels.WordDiffToken> result = new ArrayList<>();
        int basePos = 0;

        for (AbstractDelta<String> delta : patch.getDeltas()) {
            int start = delta.getSource().getPosition();
            if (start > basePos) {
                appendMerged(result, DiffModels.TokenOp.EQUAL, String.join("", baseTokens.subList(basePos, start)));
            }
            List<String> deleted = delta.getSource().getLines();
            if (!deleted.isEmpty()) {
                appendMerged(result, DiffModels.TokenOp.DELETE, String.join("", deleted));
            }
            List<String> inserted = delta.getTarget().getLines();
            if (!inserted.isEmpty()) {
                appendMerged(result, DiffModels.TokenOp.INSERT, String.join("", inserted));
            }
            basePos = start + deleted.size();
        }
        if (basePos < baseTokens.size()) {
            appendMerged(result, DiffModels.TokenOp.EQUAL, String.join("", baseTokens.subList(basePos, baseTokens.size())));
        }
        return result;
    }

    private List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<>();
        Matcher m = TOKENIZER.matcher(text);
        while (m.find()) {
            tokens.add(m.group());
        }
        return tokens;
    }

    private void appendMerged(List<DiffModels.WordDiffToken> list, DiffModels.TokenOp op, String text) {
        if (text.isEmpty()) return;
        if (!list.isEmpty() && list.get(list.size() - 1).op() == op) {
            DiffModels.WordDiffToken prev = list.get(list.size() - 1);
            list.set(list.size() - 1, new DiffModels.WordDiffToken(op, prev.text() + text));
        } else {
            list.add(new DiffModels.WordDiffToken(op, text));
        }
    }
}
