package com.example.siteguard.common;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * 时间格式化。前后端统一 {@code yyyy-MM-dd HH:mm:ss}（手册前后端规约第 13 条）。
 * <p>展示按服务器本地时区，方便演示时和日志对上；格式与手册一致。</p>
 */
public final class TimeUtil {

    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private static final DateTimeFormatter CLOCK =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private TimeUtil() {
    }

    public static String format(Instant instant) {
        return instant == null ? null : DATE_TIME.format(instant);
    }

    public static String now() {
        return DATE_TIME.format(Instant.now());
    }

    public static String clock(Instant instant) {
        return CLOCK.format(instant == null ? Instant.now() : instant);
    }
}
