package com.example.siteguard.controller;

import com.example.siteguard.common.JsonUtil;
import com.example.siteguard.model.Api;
import com.example.siteguard.service.DictionaryService;
import com.google.gson.JsonObject;

/**
 * 词库接口：内置分类、自定义词增删查。
 */
public final class DictionaryController {

    private final DictionaryService dictionary;

    public DictionaryController(DictionaryService dictionary) {
        this.dictionary = dictionary;
    }

    public Api.WordCategoriesVo categories() {
        return dictionary.categories();
    }

    public Api.CustomWordsVo customWords() {
        return dictionary.customWords();
    }

    public Api.CustomWordVo addCustomWord(JsonObject body) {
        return dictionary.addCustomWord(JsonUtil.optString(body, "word", null));
    }

    public Api.CustomWordVo removeCustomWord(String word) {
        String removed = dictionary.removeCustomWord(word);
        return new Api.CustomWordVo(removed, Api.Category.CUSTOM.name(), null);
    }
}
