package com.example.siteguard.matcher;

import com.example.siteguard.model.Api;

/**
 * 命中片段构造。片段前后各取 {@value #RADIUS} 个字符，便于人工复核到底说了什么。
 */
final class Snippets {

    private static final int RADIUS = 40;

    private static final String ELLIPSIS = "...";

    private Snippets() {
    }

    static MatchHit create(String word, String category, String categoryName, Api.RiskLevel risk,
                           String matchedText, Api.HitField field, int start, int end,
                           String text, double confidence) {
        int from = Math.max(0, start - RADIUS);
        int to = Math.min(text.length(), end + RADIUS);
        StringBuilder builder = new StringBuilder(to - from + 8);
        if (from > 0) {
            builder.append(ELLIPSIS);
        }
        builder.append(text, from, to);
        if (to < text.length()) {
            builder.append(ELLIPSIS);
        }
        String snippet = builder.toString();
        int prefix = from > 0 ? ELLIPSIS.length() : 0;
        int snippetStart = prefix + (start - from);
        int snippetEnd = snippetStart + (end - start);
        return new MatchHit(word, category, categoryName, risk, matchedText, field, start, end,
                snippet, snippetStart, snippetEnd, confidence);
    }
}
