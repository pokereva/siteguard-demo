package com.example.siteguard.matcher;

import com.example.siteguard.model.Api;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 一个违禁词及它的所有词形。
 * <p>词形分两类：</p>
 * <ul>
 *   <li>中文词形 —— 字与字之间允许 0-3 个空白/标点/符号，覆盖「赌 博」「赌，博」「赌|博」「赌·博」「赌(博」这类拆字绕过；</li>
 *   <li>拉丁词形 —— 要求左右不是字母，避免 dubo 命中 dubois。</li>
 * </ul>
 */
public final class Term {

    private static final String SEPARATOR_EXPRESSION = "[\\s\\p{Z}\\p{P}\\p{S}]{0,3}";

    private static final Pattern SEPARATOR = Pattern.compile(SEPARATOR_EXPRESSION);

    private static final double CONFIDENCE_EXACT = 0.90D;

    private static final double CONFIDENCE_SPLIT = 0.82D;

    private static final double CONFIDENCE_ASCII = 0.60D;

    private static final double CONFIDENCE_SINGLE_CHAR = 0.45D;

    private static final int MAX_MATCH_PER_FORM = 4;

    private record Form(Pattern pattern, double confidence) {
    }

    private final String word;

    private final String category;

    private final String categoryName;

    private final Api.RiskLevel risk;

    private final List<String> aliases;

    private final List<Form> forms;

    private Term(String word, String category, String categoryName, Api.RiskLevel risk,
                 List<String> aliases, List<Form> forms) {
        this.word = word;
        this.category = category;
        this.categoryName = categoryName;
        this.risk = risk;
        this.aliases = aliases;
        this.forms = forms;
    }

    public static Term build(String word, List<String> aliases, Api.Category category,
                             String categoryName, Api.RiskLevel risk) {
        Set<String> candidates = new LinkedHashSet<>(8);
        candidates.add(word);
        if (aliases != null) {
            candidates.addAll(aliases);
        }
        List<String> effectiveAliases = new ArrayList<>(aliases == null ? List.of() : aliases);

        Set<String> expanded = new LinkedHashSet<>(16);
        for (String candidate : candidates) {
            if (candidate == null || candidate.isBlank()) {
                continue;
            }
            String trimmed = candidate.trim();
            expanded.addAll(TraditionalMap.variants(trimmed));
        }

        List<Form> forms = new ArrayList<>(expanded.size());
        Set<String> usedRegex = new LinkedHashSet<>(expanded.size());
        for (String form : expanded) {
            Form compiled = compile(word, form);
            if (compiled == null) {
                continue;
            }
            String regex = compiled.pattern().pattern();
            if (usedRegex.add(regex)) {
                forms.add(compiled);
            }
        }
        forms.sort((left, right) -> Double.compare(right.confidence(), left.confidence()));
        return new Term(word, category.name(), categoryName, risk, List.copyOf(effectiveAliases), List.copyOf(forms));
    }

    private static Form compile(String word, String form) {
        if (TextNormalizer.isAscii(form)) {
            String quoted = Pattern.quote(TextNormalizer.lower(form));
            Pattern pattern = Pattern.compile("(?<![a-z])" + quoted + "(?![a-z])",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            return new Form(pattern, CONFIDENCE_ASCII);
        }
        if (form.equals(word)) {
            return new Form(Pattern.compile(decompose(form), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
                    CONFIDENCE_EXACT);
        }
        if (word.length() == 1) {
            return new Form(Pattern.compile(Pattern.quote(form)), CONFIDENCE_SINGLE_CHAR);
        }
        return new Form(Pattern.compile(decompose(form), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
                CONFIDENCE_SPLIT);
    }

    private static String decompose(String form) {
        StringBuilder builder = new StringBuilder(form.length() * 12);
        int index = 0;
        for (int offset = 0; offset < form.length(); ) {
            int codePoint = form.codePointAt(offset);
            if (index > 0) {
                builder.append(SEPARATOR_EXPRESSION);
            }
            builder.append(Pattern.quote(new String(Character.toChars(codePoint))));
            offset += Character.charCount(codePoint);
            index++;
        }
        return builder.toString();
    }

    void collect(String text, Api.HitField field, List<MatchHit> sink, int maxHits) {
        for (Form form : forms) {
            if (sink.size() >= maxHits) {
                return;
            }
            Matcher matcher = form.pattern().matcher(text);
            int found = 0;
            while (found < MAX_MATCH_PER_FORM && matcher.find()) {
                if (sink.size() >= maxHits) {
                    return;
                }
                int start = matcher.start();
                int end = matcher.end();
                String matchedText = text.substring(start, end);
                MatchHit hit = Snippets.create(word, category, categoryName, risk, matchedText,
                        field, start, end, text, form.confidence());
                sink.add(hit);
                found++;
            }
            if (SEPARATOR.pattern().isEmpty()) {
                return;
            }
        }
    }

    public String word() {
        return word;
    }

    public List<String> aliases() {
        return aliases;
    }
}
