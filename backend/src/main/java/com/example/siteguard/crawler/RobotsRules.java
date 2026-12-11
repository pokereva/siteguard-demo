package com.example.siteguard.crawler;

import com.example.siteguard.common.AppLogger;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * robots.txt 最小实现：只关心抓取许可，支持 User-agent / Disallow / Allow。
 * <p>匹配规则遵循 RFC 9309：命中最长的规则优先，长度相同时 Allow 优先；
 * 未命中任何规则时允许抓取。不解析 Crawl-delay、Sitemap 等字段。</p>
 */
public final class RobotsRules {

    private static final AppLogger LOG = AppLogger.get(RobotsRules.class);

    private static final String BOT_TOKEN = "siteguard";

    private static final RobotsRules ALLOW_ALL = new RobotsRules(List.of());

    private final List<Rule> rules;

    private RobotsRules(List<Rule> rules) {
        this.rules = List.copyOf(rules);
    }

    public static RobotsRules allowAll() {
        return ALLOW_ALL;
    }

    public static RobotsRules load(PageFetcher fetcher, URI origin) {
        try {
            URI robotsUri = origin.resolve("/robots.txt");
            PageFetcher.FetchedPage page = fetcher.fetchPage(robotsUri);
            if (page.status() >= 200 && page.status() < 300 && page.body().length > 0) {
                return parse(HtmlExtractor.decode(page.body(), page.contentType()));
            }
            LOG.debug("robots.txt 返回 {}，按允许抓取处理", page.status());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            LOG.debug("读取 robots.txt 被中断，按允许抓取处理");
        } catch (Exception ex) {
            LOG.debug("robots.txt 读取失败，按允许抓取处理：{}", ex.getMessage());
        }
        return ALLOW_ALL;
    }

    public boolean allowed(URI uri) {
        if (rules.isEmpty()) {
            return true;
        }
        String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        if (uri.getRawQuery() != null && !uri.getRawQuery().isEmpty()) {
            path = path + "?" + uri.getRawQuery();
        }
        Rule best = null;
        for (Rule rule : rules) {
            if (!rule.pattern().matcher(path).lookingAt()) {
                continue;
            }
            if (best == null || rule.specificity() > best.specificity()
                    || (rule.specificity() == best.specificity() && rule.allow())) {
                best = rule;
            }
        }
        return best == null || best.allow();
    }

    static RobotsRules parse(String text) {
        if (text == null || text.isBlank()) {
            return ALLOW_ALL;
        }
        List<Group> groups = new ArrayList<>(4);
        Group current = null;
        for (String rawLine : text.split("\\r?\\n")) {
            String line = stripComment(rawLine).trim();
            if (line.isEmpty()) {
                continue;
            }
            int colon = line.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String key = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim();
            if ("user-agent".equals(key)) {
                if (current == null || !current.rules.isEmpty()) {
                    current = new Group();
                    groups.add(current);
                }
                current.agents.add(value.toLowerCase(Locale.ROOT));
            } else if ("disallow".equals(key) && current != null && !value.isEmpty()) {
                current.rules.add(new RuleDef(value, false));
            } else if ("allow".equals(key) && current != null && !value.isEmpty()) {
                current.rules.add(new RuleDef(value, true));
            }
        }
        List<Rule> matched = new ArrayList<>(8);
        for (Group group : groups) {
            if (!group.appliesToUs()) {
                continue;
            }
            for (RuleDef def : group.rules) {
                Pattern pattern = toPattern(def.source());
                if (pattern != null) {
                    matched.add(new Rule(pattern, def.allow(), def.source().length()));
                }
            }
        }
        return matched.isEmpty() ? ALLOW_ALL : new RobotsRules(matched);
    }

    private static String stripComment(String line) {
        int hash = line.indexOf('#');
        return hash < 0 ? line : line.substring(0, hash);
    }

    private static Pattern toPattern(String source) {
        boolean anchored = source.endsWith("$");
        String body = anchored ? source.substring(0, source.length() - 1) : source;
        StringBuilder regex = new StringBuilder(body.length() + 8);
        regex.append("^");
        for (int i = 0; i < body.length(); i++) {
            char current = body.charAt(i);
            if (current == '*') {
                regex.append(".*");
            } else {
                regex.append(Pattern.quote(String.valueOf(current)));
            }
        }
        if (anchored) {
            regex.append("$");
        }
        try {
            return Pattern.compile(regex.toString());
        } catch (PatternSyntaxException ex) {
            return null;
        }
    }

    private record Rule(Pattern pattern, boolean allow, int specificity) {
    }

    private record RuleDef(String source, boolean allow) {
    }

    private static final class Group {

        private final List<String> agents = new ArrayList<>(2);

        private final List<RuleDef> rules = new ArrayList<>(4);

        private boolean appliesToUs() {
            for (String agent : agents) {
                if ("*".equals(agent) || agent.startsWith(BOT_TOKEN) || BOT_TOKEN.startsWith(agent)) {
                    return true;
                }
            }
            return false;
        }
    }
}
