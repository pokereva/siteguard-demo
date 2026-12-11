package com.example.siteguard.matcher;

import java.text.Normalizer;
import java.util.Locale;

/**
 * 文本归一化。
 * <p>处理顺序：NFKC 全角转半角 → 去零宽与格式字符 → 空白折叠。
 * 归一化在匹配之前完成，因此命中偏移量始终是归一化文本的下标，片段截取不会错位。</p>
 */
public final class TextNormalizer {

    private static final int MAX_LENGTH = 300_000;

    private TextNormalizer() {
    }

    public static String normalize(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String source = raw.length() > MAX_LENGTH ? raw.substring(0, MAX_LENGTH) : raw;
        String normalized = Normalizer.normalize(source, Normalizer.Form.NFKC);
        StringBuilder builder = new StringBuilder(normalized.length());
        boolean lastWasSpace = false;
        for (int i = 0; i < normalized.length(); i++) {
            char current = normalized.charAt(i);
            if (isInvisible(current)) {
                continue;
            }
            boolean space = current == '\n' || current == '\r' || current == '\t' || current == ' '
                    || current == '\u00A0' || current == '\u3000';
            if (space) {
                if (!lastWasSpace && builder.length() > 0) {
                    builder.append(' ');
                    lastWasSpace = true;
                }
                continue;
            }
            builder.append(current);
            lastWasSpace = false;
        }
        int length = builder.length();
        while (length > 0 && builder.charAt(length - 1) == ' ') {
            length--;
        }
        return builder.substring(0, length);
    }

    /**
     * 去掉零宽字符、BOM、软连字符等视觉上不可见的字符，避免「赌\u200B博」绕过检测。
     */
    private static boolean isInvisible(char value) {
        if (value == '\u200B' || value == '\u200C' || value == '\u200D' || value == '\u2060'
                || value == '\uFEFF' || value == '\u00AD' || value == '\u180E') {
            return true;
        }
        return value >= '\u2000' && value <= '\u200F';
    }

    /**
     * 关键词片段化，用于把长文本切成可读片段（日志与界面展示）。
     */
    public static String abbreviate(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        if (text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength) + "...";
    }

    /**
     * 判断是否纯 ASCII，用于决定是否走拉丁词边界匹配。
     */
    public static boolean isAscii(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) > 0x7F) {
                return false;
            }
        }
        return true;
    }

    public static String lower(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT);
    }
}
