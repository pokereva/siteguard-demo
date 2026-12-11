package com.example.siteguard.matcher;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 简繁对照表，只覆盖违禁词与常见站点用语里出现的字。
 * <p>作用是：站点用繁体写「賭場」「線上娛樂」，词库是简体「赌场」「在线娱乐」，
 * 也能命中；用户自建词表同样受益。</p>
 */
public final class TraditionalMap {

    private static final String SIMPLIFIED =
            "赌场乐机时飞运扑尔码网钱单猪传销资盘现证吗摇头药黄约凤楼贩杀统团银娱视频台们这说会来对开关与为买卖东车进过还么样种间点电话见实际计选页浏务业专题图书馆报导闻录册户转帐发财赢兑换储员诈编线游戏联请载费贸";

    private static final String TRADITIONAL =
            "賭場樂機時飛運撲爾碼網錢單豬傳銷資盤現證嗎搖頭藥黃約鳳樓販殺統團銀娛視頻臺們這說會來對開關與為買賣東車進過還麼樣種間點電話見實際計選頁瀏務業專題圖書館報導聞錄冊戶轉帳發財贏兌換儲員詐編線遊戲聯請載費貿";

    private static final Map<Character, Character> TO_TRADITIONAL = new ConcurrentHashMap<>(128);

    private static final Map<Character, Character> TO_SIMPLIFIED = new ConcurrentHashMap<>(128);

    static {
        int length = Math.min(SIMPLIFIED.length(), TRADITIONAL.length());
        for (int i = 0; i < length; i++) {
            char simplified = SIMPLIFIED.charAt(i);
            char traditional = TRADITIONAL.charAt(i);
            if (simplified == traditional) {
                continue;
            }
            TO_TRADITIONAL.put(simplified, traditional);
            TO_SIMPLIFIED.put(traditional, simplified);
        }
    }

    private TraditionalMap() {
    }

    /**
     * 生成一个词的所有简繁写法（含原词），用于构造匹配词形。
     */
    public static Set<String> variants(String word) {
        Set<String> variants = new LinkedHashSet<>(4);
        if (word == null || word.isBlank()) {
            return variants;
        }
        variants.add(word);
        String toTraditional = convert(word, TO_TRADITIONAL);
        String toSimplified = convert(word, TO_SIMPLIFIED);
        variants.add(toTraditional);
        variants.add(toSimplified);
        return variants;
    }

    private static String convert(String word, Map<Character, Character> mapping) {
        StringBuilder builder = new StringBuilder(word.length());
        for (int i = 0; i < word.length(); i++) {
            char current = word.charAt(i);
            Character mapped = mapping.get(current);
            builder.append(mapped == null ? current : mapped);
        }
        return builder.toString();
    }

    /**
     * 仅用于单元测试与排障：判断表里是否收录某个简体字。
     */
    static boolean containsSimplified(char value) {
        return TO_TRADITIONAL.containsKey(value);
    }
}
