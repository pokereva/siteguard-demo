package com.example.siteguard.matcher;

import com.example.siteguard.model.Api;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 违禁词匹配器。一次性构建（词表在任务开始时快照），随后只读，可被多个扫描线程共享。
 */
public final class WordMatcher {

    private static final int MAX_HITS_PER_FIELD = 30;

    private static final int MAX_HITS_PER_PAGE = 80;

    private static final int MAX_HITS_PER_IMAGE_ALT = 2;

    private final List<Term> terms;

    private WordMatcher(List<Term> terms) {
        this.terms = List.copyOf(terms);
    }

    public static WordMatcher of(List<Term> terms) {
        return new WordMatcher(terms);
    }

    public List<Term> terms() {
        return terms;
    }

    /**
     * 扫描单个字段。空串直接返回，省掉无意义的正则起步开销。
     */
    public List<MatchHit> scanText(String rawText, Api.HitField field) {
        return scanText(rawText, field, MAX_HITS_PER_FIELD);
    }

    private List<MatchHit> scanText(String rawText, Api.HitField field, int cap) {
        String text = TextNormalizer.normalize(rawText);
        if (text.isEmpty()) {
            return List.of();
        }
        List<MatchHit> collected = new ArrayList<>(16);
        for (Term term : terms) {
            term.collect(text, field, collected, cap);
        }
        return deduplicate(collected, cap);
    }

    public List<MatchHit> scanPage(String title, String meta, String body,
                                   List<String> imageAlts, List<String> imageNames) {
        List<MatchHit> hits = new ArrayList<>(32);
        hits.addAll(scanText(title, Api.HitField.TITLE));
        hits.addAll(scanText(meta, Api.HitField.META));
        hits.addAll(scanText(body, Api.HitField.TEXT));
        if (imageAlts != null) {
            for (String alt : imageAlts) {
                if (hits.size() >= MAX_HITS_PER_PAGE) {
                    break;
                }
                hits.addAll(scanText(alt, Api.HitField.ALT, MAX_HITS_PER_IMAGE_ALT));
            }
        }
        if (imageNames != null) {
            for (String name : imageNames) {
                if (hits.size() >= MAX_HITS_PER_PAGE) {
                    break;
                }
                hits.addAll(scanText(name, Api.HitField.FILENAME, MAX_HITS_PER_IMAGE_ALT));
            }
        }
        hits.sort(PAGE_ORDER);
        if (hits.size() <= MAX_HITS_PER_PAGE) {
            return hits;
        }
        return new ArrayList<>(hits.subList(0, MAX_HITS_PER_PAGE));
    }

    private static final Comparator<MatchHit> PAGE_ORDER = Comparator
            .comparingInt((MatchHit hit) -> hit.field().ordinal())
            .thenComparingInt(MatchHit::start)
            .thenComparing(MatchHit::word);

    /**
     * 同一个词在「赌博，赌博」里可能被字面量与拆字正则各命中一次，保留置信度高的那个。
     */
    private static List<MatchHit> deduplicate(List<MatchHit> hits, int cap) {
        if (hits.isEmpty()) {
            return hits;
        }
        List<MatchHit> sorted = new ArrayList<>(hits);
        sorted.sort(Comparator
                .comparingInt(MatchHit::start)
                .thenComparing(Comparator.comparingDouble(MatchHit::confidence).reversed()));
        List<MatchHit> kept = new ArrayList<>(Math.min(cap, sorted.size()));
        Set<String> keys = new LinkedHashSet<>(sorted.size());
        for (MatchHit candidate : sorted) {
            if (kept.size() >= cap) {
                break;
            }
            String key = candidate.field() + "|" + candidate.start() + "|" + candidate.end();
            if (!keys.add(key)) {
                continue;
            }
            if (overlapsAny(kept, candidate)) {
                continue;
            }
            kept.add(candidate);
        }
        kept.sort(PAGE_ORDER);
        return kept;
    }

    private static boolean overlapsAny(List<MatchHit> kept, MatchHit candidate) {
        for (MatchHit existing : kept) {
            if (existing.field() != candidate.field()) {
                continue;
            }
            if (candidate.start() < existing.end() && existing.start() < candidate.end()) {
                return true;
            }
        }
        return false;
    }
}
