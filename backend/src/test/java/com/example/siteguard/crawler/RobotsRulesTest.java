package com.example.siteguard.crawler;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("robots.txt 解析")
class RobotsRulesTest {

    @Test
    @DisplayName("Disallow 前缀生效，其余路径放行")
    void disallowsConfiguredPrefix() {
        RobotsRules rules = RobotsRules.parse("""
                User-agent: *
                Disallow: /private/
                Disallow: /tmp.html
                """);

        assertFalse(rules.allowed(URI.create("http://example.com/private/a.html")));
        assertFalse(rules.allowed(URI.create("http://example.com/tmp.html")));
        assertTrue(rules.allowed(URI.create("http://example.com/index.html")));
    }

    @Test
    @DisplayName("Allow 规则优先于更短的 Disallow；空文件全部放行")
    void respectsAllowOverride() {
        RobotsRules rules = RobotsRules.parse("""
                User-agent: *
                Disallow: /
                Allow: /public/
                """);

        assertTrue(rules.allowed(URI.create("http://example.com/public/a.html")));
        assertFalse(rules.allowed(URI.create("http://example.com/other")));
        assertTrue(RobotsRules.allowAll().allowed(URI.create("http://example.com/anything")));
    }
}
