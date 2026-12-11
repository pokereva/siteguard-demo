package com.example.siteguard.service;

import com.example.siteguard.common.BizException;
import com.example.siteguard.common.ErrorCode;
import com.example.siteguard.common.TimeUtil;
import com.example.siteguard.matcher.BuiltinDictionary;
import com.example.siteguard.matcher.Term;
import com.example.siteguard.matcher.WordMatcher;
import com.example.siteguard.model.Api;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 词库服务：内置分类只读，自定义词存内存（重启即清空）。
 * <p>每次巡检按「选中分类 + 自定义词 + 本次额外词」现场组装一个 {@link WordMatcher}，
 * 避免共享可变状态，也方便将来替换成数据库词库。</p>
 */
public final class DictionaryService {

    /** 自定义词最大长度，与接口契约一致。 */
    private static final int MAX_WORD_LENGTH = 32;

    /** 自定义词分类名。 */
    private static final String CUSTOM_CATEGORY_NAME = "自定义";

    private final List<BuiltinDictionary.CategoryDef> builtin = BuiltinDictionary.all();

    private final Map<String, CustomWord> customWords = new ConcurrentHashMap<>();

    /** 内存中的自定义词。 */
    private record CustomWord(String word, String category, Instant addedAt) {
    }

    public Api.WordCategoriesVo categories() {
        List<Api.CategoryVo> categories = new ArrayList<>(builtin.size());
        for (BuiltinDictionary.CategoryDef def : builtin) {
            List<Api.WordVo> words = new ArrayList<>(def.words().size());
            for (BuiltinDictionary.WordDef word : def.words()) {
                List<String> aliases = List.copyOf(word.aliases());
                words.add(new Api.WordVo(word.word(), aliases.size(), aliases));
            }
            categories.add(new Api.CategoryVo(def.category().name(), def.name(),
                    def.risk().name(), List.copyOf(words)));
        }
        return new Api.WordCategoriesVo(List.copyOf(categories));
    }

    public Api.CustomWordsVo customWords() {
        List<Api.CustomWordVo> words = new ArrayList<>(customWords.size());
        for (CustomWord word : customWords.values()) {
            words.add(toVo(word));
        }
        words.sort((left, right) -> left.addedAt().compareTo(right.addedAt()));
        return new Api.CustomWordsVo(List.copyOf(words));
    }

    public Api.CustomWordVo addCustomWord(String rawWord) {
        String word = normalizeInput(rawWord);
        String key = word.toLowerCase(Locale.ROOT);
        CustomWord existing = customWords.get(key);
        if (existing != null) {
            return toVo(existing);
        }
        CustomWord created = new CustomWord(word, Api.Category.CUSTOM.name(), Instant.now());
        customWords.put(key, created);
        return toVo(created);
    }

    public String removeCustomWord(String rawWord) {
        String word = rawWord == null ? "" : rawWord.trim();
        if (word.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "word 不能为空", "请提供要删除的自定义词");
        }
        CustomWord removed = customWords.remove(word.toLowerCase(Locale.ROOT));
        if (removed == null) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "自定义词不存在：" + word,
                    "该自定义词不存在或已被删除");
        }
        return removed.word();
    }

    public int wordCount() {
        int count = customWords.size();
        for (BuiltinDictionary.CategoryDef def : builtin) {
            count += def.words().size();
        }
        return count;
    }

    public int categoryCount() {
        return builtin.size();
    }

    /**
     * 组装本次巡检使用的词匹配器。
     *
     * @param selectedCategories 选中的分类名，空表示全部内置分类
     * @param extraWords         本次请求额外指定的词
     */
    public WordMatcher matcher(List<String> selectedCategories, List<String> extraWords) {
        Set<String> selected = normalizeCategories(selectedCategories);
        boolean all = selected.isEmpty();
        List<Term> terms = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (BuiltinDictionary.CategoryDef def : builtin) {
            if (!all && !selected.contains(def.category().name())) {
                continue;
            }
            for (BuiltinDictionary.WordDef word : def.words()) {
                addTerm(terms, seen, word.word(), word.aliases(), def.category(), def.name(), def.risk());
            }
        }
        if (all || selected.contains(Api.Category.CUSTOM.name())) {
            for (CustomWord word : customWords.values()) {
                addTerm(terms, seen, word.word(), List.of(), Api.Category.CUSTOM,
                        CUSTOM_CATEGORY_NAME, Api.RiskLevel.MEDIUM);
            }
        }
        for (String extraWord : extraOrEmpty(extraWords)) {
            addTerm(terms, seen, extraWord, List.of(), Api.Category.CUSTOM,
                    CUSTOM_CATEGORY_NAME, Api.RiskLevel.MEDIUM);
        }
        return WordMatcher.of(terms);
    }

    private static void addTerm(List<Term> terms, Set<String> seen, String word, List<String> aliases,
                                Api.Category category, String categoryName, Api.RiskLevel risk) {
        String key = word.toLowerCase(Locale.ROOT);
        if (!seen.add(key)) {
            return;
        }
        terms.add(Term.build(word, aliases, category, categoryName, risk));
    }

    private Set<String> normalizeCategories(List<String> raw) {
        Set<String> selected = new HashSet<>();
        if (raw == null) {
            return selected;
        }
        for (String value : raw) {
            if (value == null || value.isBlank()) {
                continue;
            }
            String name = value.trim().toUpperCase(Locale.ROOT);
            if (Api.Category.CUSTOM.name().equals(name)
                    || builtin.stream().anyMatch(def -> def.category().name().equals(name))) {
                selected.add(name);
            } else {
                throw new BizException(ErrorCode.INVALID_PARAM,
                        "未知的违禁分类：" + value, "违禁分类只能是 GAMBLING/PORN/DRUG/FRAUD/CUSTOM");
            }
        }
        return selected;
    }

    private static List<String> extraOrEmpty(List<String> extraWords) {
        if (extraWords == null) {
            return List.of();
        }
        List<String> result = new ArrayList<>(extraWords.size());
        for (String word : extraWords) {
            String trimmed = word == null ? "" : word.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (trimmed.length() > MAX_WORD_LENGTH) {
                throw new BizException(ErrorCode.INVALID_PARAM,
                        "自定义词长度不能超过 " + MAX_WORD_LENGTH + " 个字符", "自定义词过长：" + trimmed);
            }
            result.add(trimmed);
        }
        return result;
    }

    private static String normalizeInput(String rawWord) {
        if (rawWord == null) {
            throw new BizException(ErrorCode.INVALID_PARAM, "word 不能为空", "请输入要添加的自定义词");
        }
        String word = rawWord.trim();
        if (word.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "word 不能为空", "请输入要添加的自定义词");
        }
        if (word.length() > MAX_WORD_LENGTH) {
            throw new BizException(ErrorCode.INVALID_PARAM,
                    "word 长度不能超过 " + MAX_WORD_LENGTH + " 个字符", "自定义词最长 32 个字符");
        }
        if (word.chars().anyMatch(Character::isWhitespace)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "word 不能包含空白字符", "自定义词不能包含空格");
        }
        return word;
    }

    private static Api.CustomWordVo toVo(CustomWord word) {
        return new Api.CustomWordVo(word.word(), word.category(), TimeUtil.format(word.addedAt()));
    }
}
