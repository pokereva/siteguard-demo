package com.example.siteguard.common;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.logging.ConsoleHandler;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * 统一日志入口。
 * <p>手册「异常日志」要求日志使用占位符而不是字符串拼接，这里用 {@code {}} 占位，
 * 未给参数时原样输出，避免日志语句本身抛异常。</p>
 */
public final class AppLogger {

    private static final String PLACEHOLDER = "{}";

    private final Logger delegate;

    private AppLogger(Logger delegate) {
        this.delegate = delegate;
    }

    public static AppLogger get(Class<?> clazz) {
        return new AppLogger(Logger.getLogger(clazz.getName()));
    }

    /**
     * 初始化控制台日志格式，只允许在进程启动时调用一次。
     */
    public static void configure() {
        Logger root = Logger.getLogger("");
        Handler[] handlers = root.getHandlers();
        for (Handler handler : handlers) {
            root.removeHandler(handler);
        }
        ConsoleHandler consoleHandler = new ConsoleHandler();
        consoleHandler.setLevel(Level.INFO);
        consoleHandler.setFormatter(new PlainFormatter());
        root.addHandler(consoleHandler);
        root.setLevel(Level.INFO);
        root.setUseParentHandlers(false);
    }

    public void info(String pattern, Object... args) {
        log(Level.INFO, pattern, args);
    }

    public void warn(String pattern, Object... args) {
        log(Level.WARNING, pattern, args);
    }

    public void error(String pattern, Object... args) {
        log(Level.SEVERE, pattern, args);
    }

    public void error(String pattern, Throwable throwable, Object... args) {
        delegate.log(Level.SEVERE, format(pattern, args), throwable);
    }

    public void debug(String pattern, Object... args) {
        if (delegate.isLoggable(Level.FINE)) {
            log(Level.FINE, pattern, args);
        }
    }

    private void log(Level level, String pattern, Object... args) {
        if (delegate.isLoggable(level)) {
            delegate.log(level, format(pattern, args));
        }
    }

    static String format(String pattern, Object... args) {
        if (pattern == null) {
            return "";
        }
        if (args == null || args.length == 0) {
            return pattern;
        }
        StringBuilder builder = new StringBuilder(pattern.length() + args.length * 8);
        int cursor = 0;
        int argIndex = 0;
        while (argIndex < args.length) {
            int index = pattern.indexOf(PLACEHOLDER, cursor);
            if (index < 0) {
                break;
            }
            builder.append(pattern, cursor, index).append(args[argIndex]);
            cursor = index + PLACEHOLDER.length();
            argIndex++;
        }
        builder.append(pattern, cursor, pattern.length());
        return builder.toString();
    }

    private static final class PlainFormatter extends Formatter {

        @Override
        public String format(LogRecord record) {
            StringBuilder builder = new StringBuilder(128);
            builder.append(TimeUtil.clock(record.getInstant()))
                    .append(" [")
                    .append(toShortLevel(record.getLevel()))
                    .append("] ")
                    .append(formatMessage(record))
                    .append(System.lineSeparator());
            if (record.getThrown() != null) {
                StringWriter writer = new StringWriter();
                record.getThrown().printStackTrace(new PrintWriter(writer));
                builder.append(writer);
            }
            return builder.toString();
        }

        private String toShortLevel(Level level) {
            int value = level.intValue();
            if (value >= Level.SEVERE.intValue()) {
                return "ERROR";
            }
            if (value >= Level.WARNING.intValue()) {
                return "WARN";
            }
            if (value >= Level.INFO.intValue()) {
                return "INFO";
            }
            return "DEBUG";
        }
    }
}
