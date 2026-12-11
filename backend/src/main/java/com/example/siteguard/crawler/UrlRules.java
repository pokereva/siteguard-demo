package com.example.siteguard.crawler;

import com.example.siteguard.common.BizException;
import com.example.siteguard.common.ErrorCode;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;

/**
 * URL 处理规则：归一化、去重键、同站判断、静态资源过滤、跟踪参数清理。
 * <p>同站判断按「www/m/wap 前缀互换」处理，足以覆盖绝大多数中小站点；不做 eTLD+1 解析。</p>
 */
public final class UrlRules {

    private static final Set<String> SUPPORTED_SCHEMES = Set.of("http", "https");

    private static final Set<String> ASSET_EXTENSIONS = Set.of(
            "png", "jpg", "jpeg", "gif", "webp", "bmp", "ico", "svg", "tif", "tiff", "avif",
            "css", "js", "map", "json", "xml", "rss",
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv",
            "zip", "rar", "7z", "gz", "tar", "bz2",
            "exe", "msi", "apk", "dmg", "pkg", "bin",
            "mp3", "wav", "mp4", "avi", "mov", "mkv", "flv", "wmv", "webm", "m4a",
            "woff", "woff2", "ttf", "otf", "eot");

    private static final Set<String> IMAGE_EXTENSIONS = Set.of(
            "png", "jpg", "jpeg", "gif", "webp", "bmp", "svg", "avif", "ico");

    private static final Set<String> TRACKING_PARAMS = Set.of(
            "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "spm",
            "from", "share_token", "sharefrom", "timestamp", "_t", "_ts", "isappinstalled");

    private static final Set<String> SITE_PREFIXES = Set.of("www", "m", "wap", "mobile", "touch");

    private static final int MAX_URL_LENGTH = 2000;

    private UrlRules() {
    }

    /**
     * 用户输入的域名 → 起始 URL。允许只写域名，也允许带路径；协议缺省补 https。
     */
    public static URI toStartUri(String rawDomain) {
        if (rawDomain == null || rawDomain.isBlank()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "请输入要巡检的域名");
        }
        String candidate = rawDomain.trim();
        if (candidate.length() > MAX_URL_LENGTH) {
            throw new BizException(ErrorCode.INVALID_PARAM, "域名长度超出限制");
        }
        if (candidate.contains(" ") || candidate.contains("\t")) {
            throw new BizException(ErrorCode.INVALID_PARAM, "域名中不能包含空格");
        }
        if (!candidate.contains("://")) {
            String host = candidate.split("[:/?#]", 2)[0];
            boolean local = "localhost".equalsIgnoreCase(host) || host.matches("\\d{1,3}(\\.\\d{1,3}){3}");
            candidate = (local ? "http://" : "https://") + candidate;
        }
        try {
            URI uri = new URI(candidate);
            URI normalized = normalize(uri);
            if (normalized == null || normalized.getHost() == null || !isSupportedScheme(normalized)) {
                throw new BizException(ErrorCode.INVALID_PARAM, "域名格式不正确，例如 example.com");
            }
            return normalized;
        } catch (URISyntaxException ex) {
            throw new BizException(ErrorCode.INVALID_PARAM, "域名格式不正确，例如 example.com");
        }
    }

    /**
     * 解析页面里的相对链接；返回 null 表示不可抓取（空链接、锚点、非 http(s)、超过长度）。
     */
    public static URI resolve(URI base, String href) {
        if (href == null) {
            return null;
        }
        String trimmed = href.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("javascript:")
                || trimmed.startsWith("mailto:") || trimmed.startsWith("tel:") || trimmed.startsWith("data:")) {
            return null;
        }
        if (trimmed.length() > MAX_URL_LENGTH) {
            return null;
        }
        try {
            URI candidate = new URI(trimmed);
            if (candidate.getScheme() != null && !isSupportedScheme(candidate)) {
                return null;
            }
            URI resolved = base.resolve(candidate);
            return normalize(resolved);
        } catch (URISyntaxException | IllegalArgumentException ex) {
            return null;
        }
    }

    private static boolean isSupportedScheme(URI uri) {
        return uri.getScheme() != null && SUPPORTED_SCHEMES.contains(uri.getScheme().toLowerCase(Locale.ROOT));
    }

    /**
     * 归一化：小写 scheme/host、去 fragment、去默认端口、去跟踪参数、去末尾斜杠（根路径除外）。
     */
    public static URI normalize(URI uri) {
        if (uri == null || uri.getHost() == null || !isSupportedScheme(uri)) {
            return null;
        }
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        int port = uri.getPort();
        if (("http".equals(scheme) && port == 80) || ("https".equals(scheme) && port == 443)) {
            port = -1;
        }
        String query = cleanQuery(uri.getRawQuery());
        try {
            return new URI(scheme, uri.getRawUserInfo(), host, port, path, query, null);
        } catch (URISyntaxException ex) {
            return null;
        }
    }

    private static String cleanQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.isEmpty()) {
            return null;
        }
        StringBuilder builder = new StringBuilder(rawQuery.length());
        for (String pair : rawQuery.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int equals = pair.indexOf('=');
            String name = equals < 0 ? pair : pair.substring(0, equals);
            if (TRACKING_PARAMS.contains(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('&');
            }
            builder.append(pair);
        }
        return builder.length() == 0 ? null : builder.toString();
    }

    /**
     * 去重键：scheme + host + 端口 + 路径 + 参数，用作同一页面的唯一标识。
     */
    public static String siteKey(URI uri) {
        URI normalized = normalize(uri);
        if (normalized == null) {
            return String.valueOf(uri);
        }
        StringJoiner joiner = new StringJoiner("|");
        joiner.add(normalized.getScheme());
        joiner.add(normalized.getHost());
        joiner.add(String.valueOf(normalized.getPort()));
        joiner.add(normalized.getPath());
        joiner.add(String.valueOf(normalized.getQuery()));
        return joiner.toString();
    }

    /**
     * 判断是否与站点同域：忽略 www/m/wap 这类前缀。
     */
    public static boolean isSameSite(URI a, URI b) {
        String hostA = canonicalHost(a);
        String hostB = canonicalHost(b);
        return hostA != null && hostA.equals(hostB);
    }

    private static String canonicalHost(URI uri) {
        if (uri == null || uri.getHost() == null) {
            return null;
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String[] parts = host.split("\\.");
        if (parts.length > 2 && SITE_PREFIXES.contains(parts[0])) {
            StringBuilder builder = new StringBuilder();
            for (int i = 1; i < parts.length; i++) {
                if (i > 1) {
                    builder.append('.');
                }
                builder.append(parts[i]);
            }
            return builder.toString();
        }
        return host;
    }

    /**
     * 静态资源、下载文件等不应进入抓取队列。
     */
    public static boolean hasCrawlableExtension(URI uri) {
        String path = uri.getPath();
        if (path == null || path.isEmpty()) {
            return true;
        }
        int dot = path.lastIndexOf('.');
        int slash = path.lastIndexOf('/');
        if (dot <= slash) {
            return true;
        }
        String extension = path.substring(dot + 1).toLowerCase(Locale.ROOT);
        return !ASSET_EXTENSIONS.contains(extension);
    }

    public static boolean isImage(URI uri) {
        String path = uri.getPath();
        if (path == null) {
            return false;
        }
        int dot = path.lastIndexOf('.');
        if (dot < 0 || dot < path.lastIndexOf('/')) {
            return false;
        }
        return IMAGE_EXTENSIONS.contains(path.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    public static String fileName(URI uri) {
        String path = uri.getPath();
        if (path == null || path.isEmpty() || "/".equals(path)) {
            return "";
        }
        int slash = path.lastIndexOf('/');
        return slash < 0 ? path : path.substring(slash + 1);
    }

    /**
     * 仅用于展示：去掉协议与结尾斜杠。
     */
    public static String displayHost(URI uri) {
        if (uri == null || uri.getHost() == null) {
            return "";
        }
        return uri.getPort() > 0 ? uri.getHost() + ":" + uri.getPort() : uri.getHost();
    }

    /**
     * 排序后的查询参数串，调试日志用。
     */
    static String debugQuery(URI uri) {
        if (uri.getRawQuery() == null) {
            return "";
        }
        Map<String, String> pairs = new LinkedHashMap<>();
        for (String pair : uri.getRawQuery().split("&")) {
            int equals = pair.indexOf('=');
            pairs.put(equals < 0 ? pair : pair.substring(0, equals), equals < 0 ? "" : pair.substring(equals + 1));
        }
        Iterator<Map.Entry<String, String>> iterator = pairs.entrySet().iterator();
        StringJoiner joiner = new StringJoiner("&");
        while (iterator.hasNext()) {
            Map.Entry<String, String> entry = iterator.next();
            joiner.add(entry.getKey() + "=" + entry.getValue());
        }
        return joiner.toString();
    }
}
