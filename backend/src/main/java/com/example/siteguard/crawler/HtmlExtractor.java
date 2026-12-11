package com.example.siteguard.crawler;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HTML 抽取：标题、meta、可见正文、站内链接、图片。
 * <p>正文只用 jsoup 的 {@link Element#text()}，天然跳过 script/style，也不会把标签名当成正文。</p>
 */
public final class HtmlExtractor {

    private static final Pattern CHARSET_PARAM = Pattern.compile("charset\\s*=\\s*[\"']?([a-zA-Z0-9_\\-]+)");

    private static final Pattern META_CHARSET = Pattern.compile("charset\\s*=\\s*[\"']?([a-z0-9_\\-]+)");

    private static final int MAX_LINKS = 500;

    private static final int MAX_IMAGES = 30;

    private static final int MAX_BODY_TEXT = 150_000;

    private static final List<String> IMAGE_ATTRIBUTES = List.of(
            "src", "data-src", "data-original", "data-lazy-src", "data-url", "data-actualsrc");

    public record LinkRef(String url, String anchor) {
    }

    public record ImageRef(String url, String alt, String fileName) {
    }

    public record ExtractedPage(String title, String metaText, String bodyText,
                                List<LinkRef> links, List<ImageRef> images) {
    }

    private HtmlExtractor() {
    }

    public static ExtractedPage extract(String html, String baseUri) {
        Document document = Jsoup.parse(html == null ? "" : html, baseUri);
        String title = document.title() == null ? "" : document.title().trim();
        String metaText = metaText(document);
        String bodyText = document.body() == null ? "" : document.body().text();
        if (bodyText.length() > MAX_BODY_TEXT) {
            bodyText = bodyText.substring(0, MAX_BODY_TEXT);
        }
        return new ExtractedPage(title, metaText, bodyText, links(document), images(document));
    }

    /**
     * 按 HTTP 头声明的 charset 解码；没有声明时嗅探 meta charset，最后回退 UTF-8。
     */
    public static String decode(byte[] bytes, String contentType) {
        Charset charset = detectCharset(bytes, contentType);
        return new String(bytes, charset);
    }

    private static Charset detectCharset(byte[] bytes, String contentType) {
        if (contentType != null) {
            Matcher matcher = CHARSET_PARAM.matcher(contentType.toLowerCase(Locale.ROOT));
            if (matcher.find()) {
                Charset charset = safeCharset(matcher.group(1));
                if (charset != null) {
                    return charset;
                }
            }
        }
        int limit = Math.min(bytes.length, 4096);
        String head = new String(bytes, 0, limit, StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
        Matcher matcher = META_CHARSET.matcher(head);
        while (matcher.find()) {
            Charset charset = safeCharset(matcher.group(1));
            if (charset != null) {
                return charset;
            }
        }
        return StandardCharsets.UTF_8;
    }

    private static Charset safeCharset(String name) {
        try {
            return Charset.forName(name);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String metaText(Document document) {
        List<String> parts = new ArrayList<>(4);
        String keywords = contentOf(document, "meta[name=keywords]");
        String description = contentOf(document, "meta[name=description]");
        String ogTitle = contentOf(document, "meta[property=og:title]");
        String ogDescription = contentOf(document, "meta[property=og:description]");
        addIfPresent(parts, keywords);
        addIfPresent(parts, description);
        addIfPresent(parts, ogTitle);
        addIfPresent(parts, ogDescription);
        return String.join(" ", parts);
    }

    private static String contentOf(Document document, String selector) {
        Element element = document.selectFirst(selector);
        return element == null ? "" : element.attr("content").trim();
    }

    private static void addIfPresent(List<String> parts, String value) {
        if (value != null && !value.isBlank()) {
            parts.add(value);
        }
    }

    private static List<LinkRef> links(Document document) {
        Elements anchors = document.select("a[href]");
        Set<String> seen = new LinkedHashSet<>(anchors.size());
        List<LinkRef> links = new ArrayList<>(Math.min(anchors.size(), MAX_LINKS));
        for (Element anchor : anchors) {
            if (links.size() >= MAX_LINKS) {
                break;
            }
            String absolute = anchor.absUrl("href");
            if (absolute == null || absolute.isBlank()) {
                continue;
            }
            if (!seen.add(absolute)) {
                continue;
            }
            links.add(new LinkRef(absolute, anchor.text().trim()));
        }
        return links;
    }

    private static List<ImageRef> images(Document document) {
        Elements images = document.select("img");
        Set<String> seen = new LinkedHashSet<>(images.size());
        List<ImageRef> result = new ArrayList<>(Math.min(images.size(), MAX_IMAGES));
        for (Element image : images) {
            if (result.size() >= MAX_IMAGES) {
                break;
            }
            String source = firstImageSource(image);
            if (source == null || source.isBlank() || source.startsWith("data:")) {
                continue;
            }
            if (!seen.add(source)) {
                continue;
            }
            String alt = image.attr("alt").trim();
            result.add(new ImageRef(source, alt, fileNameOf(source)));
        }
        return result;
    }

    private static String firstImageSource(Element image) {
        for (String attribute : IMAGE_ATTRIBUTES) {
            String value = image.attr(attribute).trim();
            if (!value.isEmpty()) {
                String absolute = image.absUrl(attribute);
                return absolute == null || absolute.isBlank() ? value : absolute;
            }
        }
        String srcset = image.attr("srcset").trim();
        if (!srcset.isEmpty()) {
            String first = srcset.split(",")[0].trim().split("\\s+")[0];
            try {
                return new java.net.URL(new java.net.URL(image.baseUri()), first).toString();
            } catch (java.net.MalformedURLException ex) {
                return first;
            }
        }
        return null;
    }

    private static String fileNameOf(String url) {
        int query = url.indexOf('?');
        String path = query < 0 ? url : url.substring(0, query);
        int slash = path.lastIndexOf('/');
        return slash < 0 ? path : path.substring(slash + 1);
    }
}
