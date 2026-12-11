package com.example.siteguard.config;

import com.example.siteguard.common.AppLogger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * 本地配置。优先级：环境变量 &gt; config/local.properties &gt; config/app.properties &gt; 代码默认值。
 * <p>密钥只允许出现在 local.properties（已被 .gitignore 排除）或环境变量里，禁止硬编码。</p>
 */
public final class AppConfig {

    private static final AppLogger LOGGER = AppLogger.get(AppConfig.class);

    private static final String FILE_APP = "app.properties";

    private static final String FILE_LOCAL = "local.properties";

    /** 云平台（Render/Fly 等）注入的监听端口变量。 */
    private static final String ENV_PAAS_PORT = "PORT";

    private final Properties properties;

    private AppConfig(Properties properties) {
        this.properties = properties;
    }

    public static AppConfig load(Path configDir) {
        Properties merged = new Properties();
        merge(merged, configDir.resolve(FILE_APP));
        merge(merged, configDir.resolve(FILE_LOCAL));
        return new AppConfig(merged);
    }

    private static void merge(Properties target, Path file) {
        if (!Files.isRegularFile(file)) {
            return;
        }
        try (InputStream inputStream = Files.newInputStream(file)) {
            Properties single = new Properties();
            single.load(inputStream);
            target.putAll(single);
            LOGGER.info("已加载配置文件 {}", file.toAbsolutePath());
        } catch (IOException ex) {
            LOGGER.warn("配置文件读取失败，已忽略：{}", file.toAbsolutePath());
        }
    }

    public String get(String key, String defaultValue) {
        String value = raw(key);
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    /**
     * 读取未设置默认值的原始值。优先级：环境变量 &gt; 配置文件。
     *
     * @param key 配置键
     * @return 原始字符串，未配置时为 {@code null}
     */
    private String raw(String key) {
        String envKey = key.toUpperCase().replace('.', '_').replace('-', '_');
        String envValue = System.getenv(envKey);
        if (envValue != null && !envValue.isBlank()) {
            return envValue.trim();
        }
        return properties.getProperty(key);
    }

    public int getInt(String key, int defaultValue) {
        String value = get(key, null);
        if (value == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            LOGGER.warn("配置项 {} 不是整数，使用默认值 {}", key, defaultValue);
            return defaultValue;
        }
    }

    public long getLong(String key, long defaultValue) {
        String value = get(key, null);
        if (value == null) {
            return defaultValue;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            LOGGER.warn("配置项 {} 不是长整数，使用默认值 {}", key, defaultValue);
            return defaultValue;
        }
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        String value = get(key, null);
        return value == null ? defaultValue : Boolean.parseBoolean(value);
    }

    public String host() {
        String envHost = System.getenv("SERVER_HOST");
        if (envHost != null && !envHost.isBlank()) {
            return envHost.trim();
        }
        // 云平台只注入 PORT，此时必须监听全部网卡，否则实例健康检查不通
        if (paasPort() != null) {
            return "0.0.0.0";
        }
        return get("server.host", "127.0.0.1");
    }

    public int port() {
        String paasPort = paasPort();
        if (paasPort != null) {
            try {
                return Integer.parseInt(paasPort);
            } catch (NumberFormatException ex) {
                LOGGER.warn("环境变量 PORT 不是整数，忽略并使用配置端口");
            }
        }
        return getInt("server.port", 8080);
    }

    private String paasPort() {
        String value = System.getenv(ENV_PAAS_PORT);
        return value == null || value.isBlank() ? null : value.trim();
    }

    public Path webDir() {
        return Path.of(get("web.dir", "web"));
    }

    public String deepSeekBaseUrl() {
        return get("deepseek.base-url", "https://api.deepseek.com");
    }

    public String deepSeekModel() {
        return get("deepseek.model", "deepseek-chat");
    }

    public String deepSeekApiKey() {
        return get("deepseek.api-key", "");
    }

    public boolean deepSeekEnabled() {
        return getBoolean("deepseek.enabled", true) && !deepSeekApiKey().isBlank();
    }

    public int deepSeekTimeoutMs() {
        return getInt("deepseek.timeout-ms", 20000);
    }

    public int crawlDepth() {
        return getInt("crawl.depth", 2);
    }

    public int crawlMaxPages() {
        return getInt("crawl.max-pages", 50);
    }

    public int crawlConcurrency() {
        return getInt("crawl.concurrency", 8);
    }

    public int crawlTimeoutMs() {
        return getInt("crawl.timeout-ms", 10000);
    }

    public int crawlMaxResponseBytes() {
        return getInt("crawl.max-response-bytes", 3 * 1024 * 1024);
    }

    public String userAgent() {
        return get("crawl.user-agent", "SiteGuardDemo/0.1 (+local prohibited-word audit)");
    }

    public int llmMaxCallsPerTask() {
        return getInt("llm.max-calls-per-task", 40);
    }

    public int llmMaxHitsPerRequest() {
        return getInt("llm.max-hits-per-request", 8);
    }

    public boolean visionEnabled() {
        return getBoolean("vision.enabled", true) && deepSeekEnabled();
    }

    public int visionMaxPerPage() {
        return getInt("vision.max-per-page", 4);
    }

    public int visionMaxPerTask() {
        return getInt("vision.max-per-task", 24);
    }

    public int visionMaxImageBytes() {
        return getInt("vision.max-image-bytes", 2 * 1024 * 1024);
    }

    public int maxBodyBytes() {
        return getInt("server.max-body-bytes", 64 * 1024);
    }
}
