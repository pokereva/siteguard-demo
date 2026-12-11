package com.example.siteguard.http;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 静态资源处理：只服务 web 目录下白名单后缀的文件，防目录穿越。
 */
public final class StaticHandler {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            "html", "css", "js", "mjs", "png", "jpg", "jpeg", "gif", "svg", "ico", "json", "txt", "woff2");

    private static final Map<String, String> CONTENT_TYPES = Map.ofEntries(
            Map.entry("html", "text/html; charset=utf-8"),
            Map.entry("css", "text/css; charset=utf-8"),
            Map.entry("js", "application/javascript; charset=utf-8"),
            Map.entry("mjs", "application/javascript; charset=utf-8"),
            Map.entry("png", "image/png"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("gif", "image/gif"),
            Map.entry("svg", "image/svg+xml"),
            Map.entry("ico", "image/x-icon"),
            Map.entry("json", "application/json; charset=utf-8"),
            Map.entry("txt", "text/plain; charset=utf-8"),
            Map.entry("woff2", "font/woff2"));

    private final Path webDir;

    public StaticHandler(Path webDir) {
        this.webDir = webDir.toAbsolutePath().normalize();
    }

    /**
     * @return true 表示已响应；false 表示该路径不是静态资源，交给调用方返回 404。
     */
    public boolean serve(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            return false;
        }
        String path = exchange.getRequestURI().getPath();
        if (path == null || path.indexOf('\0') >= 0 || path.contains("..")) {
            return false;
        }
        String relative = "/".equals(path) ? "/index.html" : path;
        Path target = webDir.resolve(relative.substring(1)).normalize();
        if (!target.startsWith(webDir) || !Files.isRegularFile(target)) {
            return false;
        }
        String name = target.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String extension = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            return false;
        }
        byte[] body = Files.readAllBytes(target);
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", CONTENT_TYPES.getOrDefault(extension, "application/octet-stream"));
        headers.set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(200, body.length == 0 ? -1 : body.length);
        if (!"HEAD".equals(method) && body.length > 0) {
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            }
        } else {
            exchange.getResponseBody().close();
        }
        return true;
    }
}
