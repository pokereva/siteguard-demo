package com.example.siteguard.common;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * 标识生成器。任务号、请求号都用字符串，避免 Long 传到前端丢精度（手册前后端规约第 6 条）。
 */
public final class Ids {

    private static final DateTimeFormatter DAY_FORMATTER =
            DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneId.systemDefault());

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private static final SecureRandom RANDOM = new SecureRandom();

    private Ids() {
    }

    public static String taskId() {
        return "st_" + DAY_FORMATTER.format(Instant.now()) + "_" + randomHex(6);
    }

    public static String requestId() {
        return "req_" + randomHex(8);
    }

    public static String pageId(int sequence) {
        return String.format(Locale.ROOT, "p_%04d", sequence);
    }

    private static String randomHex(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        StringBuilder builder = new StringBuilder(length);
        for (byte value : bytes) {
            builder.append(HEX[(value & 0xF0) >> 4]);
            builder.append(HEX[value & 0x0F]);
        }
        return builder.substring(0, length);
    }
}
