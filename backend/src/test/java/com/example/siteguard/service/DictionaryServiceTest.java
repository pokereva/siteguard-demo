package com.example.siteguard.service;

import com.example.siteguard.common.BizException;
import com.example.siteguard.common.ErrorCode;
import com.example.siteguard.matcher.WordMatcher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("词库服务：自定义词增删与匹配器组装")
class DictionaryServiceTest {

    @Test
    @DisplayName("自定义词可增、可查、可删，重复添加幂等")
    void managesCustomWords() {
        DictionaryService dictionary = new DictionaryService();

        assertEquals("测试词", dictionary.addCustomWord("测试词").word());
        assertEquals("测试词", dictionary.addCustomWord("测试词").word());
        assertEquals(1, dictionary.customWords().words().size());
        assertTrue(dictionary.customWords().words().get(0).addedAt() != null);

        assertEquals("测试词", dictionary.removeCustomWord("测试词"));
        assertTrue(dictionary.customWords().words().isEmpty());
    }

    @Test
    @DisplayName("空词、超长词、含空格词被拒绝")
    void validatesInput() {
        DictionaryService dictionary = new DictionaryService();

        assertThrows(BizException.class, () -> dictionary.addCustomWord(" "));
        assertThrows(BizException.class, () -> dictionary.addCustomWord("超".repeat(33)));
        assertThrows(BizException.class, () -> dictionary.addCustomWord("带 空格"));
    }

    @Test
    @DisplayName("删除不存在的词返回 404 语义")
    void rejectsMissingWord() {
        BizException ex = assertThrows(BizException.class,
                () -> new DictionaryService().removeCustomWord("不存在的词"));
        assertEquals(ErrorCode.RESOURCE_NOT_FOUND, ex.getErrorCode());
    }

    @Test
    @DisplayName("匹配器包含内置词与自定义词；未知分类报错")
    void buildsMatcher() {
        DictionaryService dictionary = new DictionaryService();
        dictionary.addCustomWord("特制违禁词");

        WordMatcher matcher = dictionary.matcher(List.of("CUSTOM"), List.of("临时词"));
        assertFalse(matcher.scanText("特制违禁词", com.example.siteguard.model.Api.HitField.TEXT).isEmpty());
        assertFalse(matcher.scanText("临时词", com.example.siteguard.model.Api.HitField.TEXT).isEmpty());
        assertTrue(matcher.scanText("赌博", com.example.siteguard.model.Api.HitField.TEXT).isEmpty(),
                "只选 CUSTOM 时内置赌博词不参与匹配");

        assertThrows(BizException.class, () -> dictionary.matcher(List.of("NOT_EXIST"), List.of()));
    }
}
