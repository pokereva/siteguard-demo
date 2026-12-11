package com.example.siteguard.crawler;

import com.example.siteguard.common.AppLogger;
import com.example.siteguard.config.AppConfig;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;
import java.util.zip.GZIPInputStream;

/**
 * 基于 JDK HttpClient 的抓取器：统一超时、UA、响应体上限，自动跟随重定向。
 */
public final class PageFetcher implements AutoCloseable {

    private static final AppLogger LOG = AppLogger.get(PageFetcher.class);

    private final AppConfig config;

    private final HttpClient client;

    public record FetchedPage(URI finalUri, int status, String contentType, byte[] body) {
    }

    public PageFetcher(AppConfig config) {
        this.config = config;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.min(config.crawlTimeoutMs(), 8_000)))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public FetchedPage fetchPage(URI uri) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(config.crawlTimeoutMs()))
                .header("User-Agent", config.userAgent())
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .GET()
                .build();
        HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        return readResponse(response, config.crawlMaxResponseBytes());
    }

    public FetchedPage fetchImage(URI uri) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(config.crawlTimeoutMs()))
                .header("User-Agent", config.userAgent())
                .header("Accept", "image/*,*/*;q=0.8")
                .GET()
                .build();
        HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        return readResponse(response, config.visionMaxImageBytes());
    }

    private FetchedPage readResponse(HttpResponse<InputStream> response, int limit) throws IOException {
        String contentType = response.headers().firstValue("Content-Type").orElse("");
        String encoding = response.headers().firstValue("Content-Encoding").orElse("");
        try (InputStream raw = response.body()) {
            InputStream input = "gzip".equalsIgnoreCase(encoding) ? new GZIPInputStream(raw) : raw;
            byte[] body = readBounded(input, limit);
            return new FetchedPage(response.uri(), response.statusCode(), contentType, body);
        }
    }

    /**
     * 最多读 limit 字节，超出的部分直接丢弃，避免被超大页面拖垮。
     */
    private static byte[] readBounded(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream(Math.min(limit, 64 * 1024));
        byte[] buffer = new byte[8192];
        int total = 0;
        boolean truncated = false;
        while (true) {
            int read = input.read(buffer);
            if (read == -1) {
                break;
            }
            if (total >= limit) {
                truncated = true;
                break;
            }
            int toWrite = Math.min(read, limit - total);
            output.write(buffer, 0, toWrite);
            total += toWrite;
        }
        if (truncated) {
            LOG.debug("响应体超过上限 {} 字节，已截断", limit);
        }
        return output.toByteArray();
    }

    static Optional<String> contentTypeOf(String header) {
        return header == null || header.isBlank() ? Optional.empty() : Optional.of(header);
    }

    @Override
    public void close() {
        try {
            client.close();
        } catch (RuntimeException ex) {
            LOG.debug("关闭 HttpClient 时出现异常：{}", ex.getMessage());
        }
    }
}
