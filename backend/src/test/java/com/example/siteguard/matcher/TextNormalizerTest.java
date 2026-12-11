package com.example.siteguard.matcher;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("文本归一化")
class TextNormalizerTest {

    @Test
    @DisplayName("全角转半角并折叠空白")
    void normalizesFullWidthAndWhitespace() {
        assertEquals("GAME 全角", TextNormalizer.normalize("ＧＡＭＥ　全角"));
        assertEquals("a b", TextNormalizer.normalize("a \n\t b"));
        assertEquals("", TextNormalizer.normalize(null));
    }

    @Test
    @DisplayName("去掉零宽字符与软连字符")
    void stripsInvisibleCharacters() {
        assertEquals("赌博", TextNormalizer.normalize("赌\u200B博"));
        assertEquals("赌博", TextNormalizer.normalize("赌\uFEFF博"));
        assertEquals("赌博", TextNormalizer.normalize("赌\u00AD博"));
    }

    @Test
    @DisplayName("长度截断与 ASCII 判断")
    void abbreviatesAndDetectsAscii() {
        assertEquals("abc...", TextNormalizer.abbreviate("abcdef", 3));
        assertTrue(TextNormalizer.isAscii("casino"));
        assertFalse(TextNormalizer.isAscii("赌场"));
    }
}
