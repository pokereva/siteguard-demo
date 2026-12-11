package com.example.siteguard.crawler;

import com.example.siteguard.common.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("URL 规则")
class UrlRulesTest {

    @Test
    @DisplayName("缺省协议补 https，保留路径")
    void buildsStartUri() {
        assertEquals("https://example.com/", UrlRules.toStartUri("example.com").toString());
        assertEquals("http://example.com/news/1", UrlRules.toStartUri("http://example.com/news/1").toString());
    }

    @Test
    @DisplayName("本机地址缺省协议补 http")
    void defaultsToHttpForLocalHosts() {
        assertEquals("http://127.0.0.1:8099/", UrlRules.toStartUri("127.0.0.1:8099").toString());
        assertEquals("http://localhost:8080/", UrlRules.toStartUri("localhost:8080").toString());
    }

    @Test
    @DisplayName("非法域名按要求抛业务异常")
    void rejectsInvalidDomain() {
        assertThrows(BizException.class, () -> UrlRules.toStartUri(""));
        assertThrows(BizException.class, () -> UrlRules.toStartUri("ftp://example.com"));
        assertThrows(BizException.class, () -> UrlRules.toStartUri("bad domain.com"));
    }

    @Test
    @DisplayName("相对链接解析与不可抓取链接过滤")
    void resolvesLinks() {
        URI base = URI.create("http://example.com/dir/page.html");

        assertEquals("http://example.com/x.html", UrlRules.resolve(base, "../x.html").toString());
        assertNull(UrlRules.resolve(base, "#section"));
        assertNull(UrlRules.resolve(base, "javascript:void(0)"));
        assertNull(UrlRules.resolve(base, "mailto:a@b.com"));
    }

    @Test
    @DisplayName("归一化去掉 fragment、默认端口与结尾斜杠")
    void normalizesUri() {
        URI normalized = UrlRules.normalize(URI.create("HTTP://Example.COM:80/a/#frag"));
        assertNotNull(normalized);
        assertEquals("http://example.com/a", normalized.toString());
    }

    @Test
    @DisplayName("同域判断忽略 www/m/wap 前缀")
    void comparesSites() {
        assertTrue(UrlRules.isSameSite(URI.create("http://www.example.com/a"), URI.create("https://example.com/b")));
        assertTrue(UrlRules.isSameSite(URI.create("http://m.example.com/a"), URI.create("http://example.com")));
        assertFalse(UrlRules.isSameSite(URI.create("http://example.com"), URI.create("http://other.com")));
    }

    @Test
    @DisplayName("静态资源与图片不进入抓取队列")
    void filtersAssetExtensions() {
        assertTrue(UrlRules.hasCrawlableExtension(URI.create("http://example.com/a.html")));
        assertFalse(UrlRules.hasCrawlableExtension(URI.create("http://example.com/a.pdf")));
        assertFalse(UrlRules.hasCrawlableExtension(URI.create("http://example.com/style.css")));
        assertTrue(UrlRules.isImage(URI.create("http://example.com/x.JPG")));
        assertFalse(UrlRules.isImage(URI.create("http://example.com/x.html")));
    }
}
