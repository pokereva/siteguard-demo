package com.example.siteguard.crawler;

import com.example.siteguard.common.AppLogger;
import com.example.siteguard.common.BizException;
import com.example.siteguard.config.AppConfig;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/**
 * 同域 BFS 爬虫。
 * <p>按层推进：一层内的 URL 交给固定线程池并发抓取，抓取完成后由工作线程直接回调 {@link PageVisitor}
 * 做内容分析，因此「抓取」和「检测」是重叠进行的；主线程只负责收链接、扩展下一层。
 * 这样既不会无限扩散，也能在 50 页的量级内压住总耗时。</p>
 */
public final class PageCrawler {

    private static final AppLogger LOG = AppLogger.get(PageCrawler.class);

    private static final int MAX_DEPTH = 4;

    private static final int MAX_PAGES = 300;

    private static final int MAX_CONCURRENCY = 16;

    private static final int FRONTIER_FACTOR = 4;

    private final AppConfig config;

    public PageCrawler(AppConfig config) {
        this.config = config;
    }

    public record CrawlOptions(int depth, int maxPages, int concurrency, boolean respectRobots) {

        public CrawlOptions {
            depth = Math.max(1, Math.min(depth, MAX_DEPTH));
            maxPages = Math.max(1, Math.min(maxPages, MAX_PAGES));
            concurrency = Math.max(1, Math.min(concurrency, MAX_CONCURRENCY));
        }
    }

    /**
     * 页面抓取并提取后的回调。回调里抛出的异常会被吞掉并记日志，不影响整体爬取。
     */
    @FunctionalInterface
    public interface PageVisitor {
        void visit(CrawledPage page);
    }

    public record CrawledPage(URI uri, String finalUrl, int status, long latencyMs,
                              HtmlExtractor.ExtractedPage extracted) {
    }

    public record CrawlReport(int requested, int fetched, int failed, boolean cancelled, String error) {

        public boolean failedCompletely() {
            return fetched == 0;
        }
    }

    public CrawlReport crawl(String rawDomain, CrawlOptions options, PageVisitor visitor,
                             BooleanSupplier cancelled) {
        URI start = UrlRules.toStartUri(rawDomain);
        AtomicInteger threadIndex = new AtomicInteger();
        ThreadPoolExecutor pool = new ThreadPoolExecutor(
                options.concurrency(), options.concurrency(), 30L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(),
                runnable -> {
                    Thread thread = new Thread(runnable, "crawl-worker-" + threadIndex.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                });
        PageFetcher fetcher = new PageFetcher(config);
        int requested = 0;
        int fetched = 0;
        int failed = 0;
        boolean wasCancelled = false;
        String error = null;
        try {
            RobotsRules robots = options.respectRobots() ? RobotsRules.load(fetcher, start) : RobotsRules.allowAll();
            if (!robots.allowed(start)) {
                return new CrawlReport(1, 0, 1, false, "robots.txt 禁止抓取该站点根路径");
            }
            Map<String, URI> frontier = new LinkedHashMap<>();
            frontier.put(UrlRules.siteKey(start), start);
            Set<String> visited = new HashSet<>(128);
            for (int level = 1; level <= options.depth(); level++) {
                if (frontier.isEmpty()) {
                    break;
                }
                Map<String, URI> nextFrontier = new LinkedHashMap<>();
                List<Future<CrawledPage>> futures = new ArrayList<>(frontier.size());
                for (Map.Entry<String, URI> entry : frontier.entrySet()) {
                    if (cancelled.getAsBoolean()) {
                        wasCancelled = true;
                        break;
                    }
                    if (requested >= options.maxPages()) {
                        break;
                    }
                    requested++;
                    URI target = entry.getValue();
                    futures.add(pool.submit(() -> fetchOne(fetcher, target, visitor, cancelled)));
                }
                if (wasCancelled) {
                    break;
                }
                for (Future<CrawledPage> future : futures) {
                    CrawledPage page;
                    try {
                        page = future.get();
                    } catch (ExecutionException ex) {
                        failed++;
                        LOG.debug("抓取线程执行异常：{}", ex.getCause() == null ? ex.getMessage() : ex.getCause().getMessage());
                        continue;
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        wasCancelled = true;
                        break;
                    }
                    if (page == null) {
                        failed++;
                        continue;
                    }
                    if (page.extracted() != null && page.status() >= 200 && page.status() < 300) {
                        fetched++;
                        collectLinks(page, start, nextFrontier, visited, options, robots);
                    }
                }
                if (wasCancelled) {
                    break;
                }
                visited.addAll(frontier.keySet());
                frontier = nextFrontier;
            }
            if (fetched == 0) {
                error = "没有抓取到可访问的页面，请确认域名是否正确、站点是否允许本机访问";
            }
            return new CrawlReport(requested, fetched, failed, wasCancelled, error);
        } catch (IllegalStateException ex) {
            throw new BizException(com.example.siteguard.common.ErrorCode.CRAWL_FAILED,
                    "目标站点抓取失败：" + ex.getMessage());
        } finally {
            pool.shutdownNow();
            fetcher.close();
        }
    }

    private CrawledPage fetchOne(PageFetcher fetcher, URI uri, PageVisitor visitor, BooleanSupplier cancelled) {
        long begin = System.nanoTime();
        try {
            PageFetcher.FetchedPage fetched = fetcher.fetchPage(uri);
            long latency = (System.nanoTime() - begin) / 1_000_000;
            if (fetched.status() < 200 || fetched.status() >= 300) {
                LOG.debug("跳过非 2xx 页面 {}，状态码 {}", uri, fetched.status());
                return new CrawledPage(uri, fetched.finalUri().toString(), fetched.status(), latency, null);
            }
            String html = HtmlExtractor.decode(fetched.body(), fetched.contentType());
            HtmlExtractor.ExtractedPage extracted = HtmlExtractor.extract(html, fetched.finalUri().toString());
            CrawledPage page = new CrawledPage(uri, fetched.finalUri().toString(), fetched.status(), latency, extracted);
            if (!cancelled.getAsBoolean()) {
                try {
                    visitor.visit(page);
                } catch (RuntimeException ex) {
                    LOG.error("页面分析失败 {}：{}", uri, ex.getMessage());
                }
            }
            return page;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return null;
        } catch (IOException ex) {
            LOG.debug("抓取失败 {}：{}", uri, ex.getMessage());
            return null;
        } catch (RuntimeException ex) {
            LOG.debug("抓取异常 {}：{}", uri, ex.toString());
            return null;
        }
    }

    private void collectLinks(CrawledPage page, URI start, Map<String, URI> nextFrontier,
                              Set<String> visited, CrawlOptions options, RobotsRules robots) {
        URI base = parseUri(page.finalUrl());
        if (base == null) {
            base = page.uri();
        }
        int limit = Math.max(options.maxPages() * FRONTIER_FACTOR, 60);
        for (HtmlExtractor.LinkRef link : page.extracted().links()) {
            if (nextFrontier.size() >= limit) {
                break;
            }
            URI resolved = UrlRules.resolve(base, link.url());
            if (resolved == null || !UrlRules.isSameSite(start, resolved) || !UrlRules.hasCrawlableExtension(resolved)) {
                continue;
            }
            if (options.respectRobots() && !robots.allowed(resolved)) {
                continue;
            }
            String key = UrlRules.siteKey(resolved);
            if (visited.contains(key) || nextFrontier.containsKey(key)) {
                continue;
            }
            nextFrontier.put(key, resolved);
        }
    }

    private static URI parseUri(String value) {
        try {
            return new URI(value);
        } catch (Exception ex) {
            return null;
        }
    }

    /**
     * 仅供单测使用：校验 URL 归一化行为。
     */
    static Map<String, String> debugKeys(List<String> urls) {
        Map<String, String> result = new HashMap<>();
        for (String url : urls) {
            URI uri = parseUri(url);
            if (uri != null) {
                result.put(url, UrlRules.siteKey(uri));
            }
        }
        return result;
    }
}
