package com.example.siteguard.matcher;

import com.example.siteguard.model.Api;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("违禁词匹配：字面量 / 拆字 / 零宽 / 繁体 / 拼音")
class WordMatcherTest {

    private final WordMatcher matcher = WordMatcher.of(List.of(
            Term.build("赌博", List.of("dubo"), Api.Category.GAMBLING, "赌博", Api.RiskLevel.HIGH),
            Term.build("六合彩", List.of("特码"), Api.Category.GAMBLING, "赌博", Api.RiskLevel.HIGH),
            Term.build("赌场", List.of("casino"), Api.Category.GAMBLING, "赌博", Api.RiskLevel.HIGH)));

    @Test
    @DisplayName("字面量命中并给出正确字段与片段")
    void matchesLiteralWord() {
        List<MatchHit> hits = matcher.scanText("今晚赌博", Api.HitField.TEXT);

        assertEquals(1, hits.size());
        MatchHit hit = hits.get(0);
        assertEquals("赌博", hit.word());
        assertEquals("赌博", hit.matchedText());
        assertEquals(Api.HitField.TEXT, hit.field());
        assertEquals(0.90D, hit.confidence(), 0.001D);
        assertTrue(hit.snippet().contains("赌博"));
    }

    @Test
    @DisplayName("空格、标点、竖线拆字都能命中")
    void matchesSplitForms() {
        assertTrue(matches("赌 博", "赌博"));
        assertTrue(matches("赌，博", "赌博"));
        assertTrue(matches("赌|博", "赌博"));
        assertTrue(matches("赌·博", "赌博"));
    }

    @Test
    @DisplayName("零宽字符与全角文本归一化后命中")
    void matchesInvisibleCharacters() {
        List<MatchHit> hits = matcher.scanText("有人把赌\u200B博写成零宽字符", Api.HitField.TEXT);
        assertEquals(1, hits.size());
        assertEquals("赌博", hits.get(0).matchedText());

        List<MatchHit> fullWidth = matcher.scanText("ｄｕｂｏ 平台", Api.HitField.TEXT);
        assertEquals(1, fullWidth.size());
        assertEquals("赌博", fullWidth.get(0).word());
    }

    @Test
    @DisplayName("繁体字按变体命中")
    void matchesTraditionalChinese() {
        List<MatchHit> hits = matcher.scanText("台湾街的宣傳冊印著賭場", Api.HitField.TEXT);
        assertTrue(hits.stream().anyMatch(hit -> "赌场".equals(hit.word())));
    }

    @Test
    @DisplayName("拉丁词形要求词边界，不误伤 dubois")
    void respectsAsciiWordBoundary() {
        assertTrue(matcher.scanText("dubois", Api.HitField.TEXT).isEmpty());
        assertEquals(1, matcher.scanText("dubo 平台", Api.HitField.TEXT).size());
    }

    @Test
    @DisplayName("正常生活文本零命中")
    void keepsCleanTextClean() {
        assertTrue(matcher.scanText("周末去湿地公园骑行，顺便喝一杯咖啡。", Api.HitField.TEXT).isEmpty());
    }

    @Test
    @DisplayName("同一字段命中数量有上限")
    void capsHitsPerField() {
        String repeated = "赌博、".repeat(60);
        List<MatchHit> hits = matcher.scanText(repeated, Api.HitField.TEXT);
        assertFalse(hits.isEmpty());
        assertTrue(hits.size() <= 30, "单字段最多 30 条");
    }

    @Test
    @DisplayName("标题 / 描述 / 图片 alt 与文件名分别归属字段")
    void aggregatesMultipleFields() {
        List<MatchHit> hits = matcher.scanPage("六合彩开奖", "特码,赌场", "正常内容",
                List.of("casino 现场"), List.of("casino-promo.png"));

        assertTrue(hits.stream().anyMatch(hit -> hit.field() == Api.HitField.TITLE));
        assertTrue(hits.stream().anyMatch(hit -> hit.field() == Api.HitField.META));
        assertTrue(hits.stream().anyMatch(hit -> hit.field() == Api.HitField.ALT));
        assertTrue(hits.stream().anyMatch(hit -> hit.field() == Api.HitField.FILENAME));
    }

    private boolean matches(String text, String expectedWord) {
        List<MatchHit> hits = matcher.scanText(text, Api.HitField.TEXT);
        return hits.stream().anyMatch(hit -> expectedWord.equals(hit.word()) && hit.matchedText().contains("赌"));
    }
}
