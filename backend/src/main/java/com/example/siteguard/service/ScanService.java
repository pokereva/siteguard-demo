package com.example.siteguard.service;

import com.example.siteguard.common.AppLogger;
import com.example.siteguard.common.BizException;
import com.example.siteguard.common.ErrorCode;
import com.example.siteguard.common.Ids;
import com.example.siteguard.config.AppConfig;
import com.example.siteguard.crawler.HtmlExtractor;
import com.example.siteguard.crawler.PageCrawler;
import com.example.siteguard.crawler.PageFetcher;
import com.example.siteguard.crawler.UrlRules;
import com.example.siteguard.llm.DeepSeekClient;
import com.example.siteguard.llm.LlmException;
import com.example.siteguard.matcher.MatchHit;
import com.example.siteguard.matcher.WordMatcher;
import com.example.siteguard.model.Api;
import com.example.siteguard.task.ScanTask;
import com.example.siteguard.task.TaskRegistry;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 巡检编排：创建任务后立刻返回，真正的抓取/匹配/复核在后台线程池里跑，
 * 前端轮询任务快照。抓取与检测在同一条工作线程上串联，避免把整站 HTML 堆在内存里。
 */
public final class ScanService implements AutoCloseable {

    private static final AppLogger LOG = AppLogger.get(ScanService.class);

    private static final String VERSION = "0.1.0";

    private static final int MAX_ACTIVE_TASKS = 3;

    private static final int MIN_DEPTH = 1;

    private static final int MAX_DEPTH = 4;

    private static final int MAX_PAGES = 300;

    private static final int MIN_CONCURRENCY = 1;

    private static final int MAX_CONCURRENCY = 16;

    private static final int MAX_LIST_LIMIT = 20;

    private static final int MAX_TASK_THREADS = 4;

    private static final int THUMBNAIL_MAX_BYTES = 24 * 1024;

    private final AppConfig config;

    private final DictionaryService dictionary;

    private final DeepSeekClient llm;

    private final PageCrawler crawler;

    private final PageFetcher imageFetcher;

    private final TaskRegistry registry = new TaskRegistry();

    private final ExecutorService executor;

    private final AtomicInteger activeTasks = new AtomicInteger();

    private final Instant startedAt = Instant.now();

    public ScanService(AppConfig config, DictionaryService dictionary) {
        this.config = config;
        this.dictionary = dictionary;
        this.llm = new DeepSeekClient(config);
        this.crawler = new PageCrawler(config);
        this.imageFetcher = new PageFetcher(config);
        AtomicInteger threadIndex = new AtomicInteger();
        this.executor = Executors.newFixedThreadPool(MAX_TASK_THREADS, runnable -> {
            Thread thread = new Thread(runnable, "scan-task-" + threadIndex.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    public Api.CreateTaskVo submit(Api.ScanRequest request) {
        if (request == null) {
            throw new BizException(ErrorCode.INVALID_PARAM, "请求体不能为空", "请填写要检测的域名");
        }
        URI start = UrlRules.toStartUri(request.domain());
        int depth = validateDepth(request.depthOrDefault(config.crawlDepth()));
        int maxPages = validateMaxPages(request.maxPagesOrDefault(config.crawlMaxPages()));
        int concurrency = validateConcurrency(request.concurrencyOrDefault(config.crawlConcurrency()));
        WordMatcher matcher = dictionary.matcher(request.categoriesOrEmpty(), request.customWordsOrEmpty());
        if (matcher.terms().isEmpty()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "没有可用的违禁词",
                    "请至少勾选一个分类或添加一个自定义词");
        }
        if (activeTasks.get() >= MAX_ACTIVE_TASKS) {
            throw new BizException(ErrorCode.TOO_MANY_TASKS);
        }
        boolean useLlm = request.useLlmReviewOrDefault(true) && llm.available();
        boolean useVision = request.useVisionOrDefault(true) && llm.visionAvailable();
        boolean respectRobots = request.respectRobotsOrDefault(true);
        ScanTask task = new ScanTask(Ids.taskId(), UrlRules.displayHost(start), start.toString(), maxPages,
                config.llmMaxCallsPerTask(), config.visionMaxPerTask());
        task.log("目标站点解析为 " + start);
        task.log("词库 " + matcher.terms().size() + " 组，大模型复核" + (useLlm ? "已开启" : "未开启")
                + "，图片识别" + (useVision ? "已开启" : "未开启"));
        if (!useLlm || !useVision) {
            task.logWarn("大模型检测能力未完全开启，请检查 deepseek.api-key 配置");
        }
        registry.register(task);
        activeTasks.incrementAndGet();
        Future<?> future = executor.submit(() -> {
            try {
                runTask(task, start, depth, maxPages, concurrency, respectRobots, matcher, useLlm, useVision);
            } finally {
                activeTasks.decrementAndGet();
            }
        });
        registry.bindFuture(task.taskId(), future);
        return new Api.CreateTaskVo(task.taskId(), Api.TaskStatus.RUNNING);
    }

    public Api.ScanTaskVo get(String taskId) {
        return findTask(taskId).snapshot();
    }

    public Api.TaskListVo list(int limit) {
        int capped = Math.max(1, Math.min(limit, MAX_LIST_LIMIT));
        List<Api.TaskBriefVo> tasks = new ArrayList<>(capped);
        for (ScanTask task : registry.recent(capped)) {
            tasks.add(task.brief());
        }
        return new Api.TaskListVo(List.copyOf(tasks));
    }

    public Api.CreateTaskVo cancel(String taskId) {
        ScanTask task = findTask(taskId);
        if (!task.isRunning()) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "任务已结束，无法取消：" + taskId,
                    "该任务已经结束，无需取消");
        }
        registry.cancel(taskId);
        return new Api.CreateTaskVo(taskId, Api.TaskStatus.CANCELLED);
    }

    public Api.ScanTaskVo report(String taskId) {
        return findTask(taskId).snapshot();
    }

    public Api.SystemStatusVo systemStatus() {
        return new Api.SystemStatusVo("UP", VERSION, config.deepSeekEnabled(), config.visionEnabled(),
                config.deepSeekModel(), dictionary.wordCount(), dictionary.categoryCount(),
                Duration.between(startedAt, Instant.now()).getSeconds(),
                new Api.CrawlDefaultsVo(config.crawlDepth(), config.crawlMaxPages(),
                        config.crawlConcurrency(), config.crawlTimeoutMs()));
    }

    private ScanTask findTask(String taskId) {
        ScanTask task = registry.find(taskId);
        if (task == null) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "任务不存在：" + taskId,
                    "任务不存在或已被清理，请确认任务编号");
        }
        return task;
    }

    private void runTask(ScanTask task, URI start, int depth, int maxPages, int concurrency,
                         boolean respectRobots, WordMatcher matcher, boolean useLlm, boolean useVision) {
        task.setPhase(Api.Phase.CRAWLING);
        task.log("开始抓取：深度 " + depth + "，最多 " + maxPages + " 页，并发 " + concurrency);
        try {
            PageCrawler.CrawlOptions options = new PageCrawler.CrawlOptions(depth, maxPages, concurrency, respectRobots);
            PageCrawler.CrawlReport report = crawler.crawl(start.toString(), options,
                    page -> analyze(task, page, matcher, useLlm, useVision), task::isCancelRequested);
            if (report.cancelled() || task.isCancelRequested()) {
                task.finishCancelled();
                return;
            }
            if (report.failedCompletely()) {
                task.finishFailed(report.error() == null ? "没有抓取到任何可访问的页面" : report.error());
                return;
            }
            task.log("抓取结束：请求 " + report.requested() + " 页，成功 " + report.fetched()
                    + " 页，失败 " + report.failed() + " 页");
            task.finishSuccess();
        } catch (BizException ex) {
            task.finishFailed(ex.getMessage());
        } catch (RuntimeException ex) {
            LOG.error("巡检任务执行异常：{}", ex, task.taskId());
            task.finishFailed("任务执行异常：" + ex.getMessage());
        }
    }

    /**
     * 在爬虫工作线程里完成一个页面的全部检测，并把结果写入任务快照。
     */
    private void analyze(ScanTask task, PageCrawler.CrawledPage page, WordMatcher matcher,
                         boolean useLlm, boolean useVision) {
        if (page.extracted() == null) {
            task.markPageFailed(page.finalUrl());
            return;
        }
        try {
            task.onPageStarted(page.finalUrl());
            HtmlExtractor.ExtractedPage extracted = page.extracted();
            List<String> imageAlts = new ArrayList<>(extracted.images().size());
            List<String> imageNames = new ArrayList<>(extracted.images().size());
            for (HtmlExtractor.ImageRef image : extracted.images()) {
                imageAlts.add(image.alt());
                imageNames.add(image.fileName());
            }
            List<MatchHit> rawHits = matcher.scanPage(extracted.title(), extracted.metaText(),
                    extracted.bodyText(), imageAlts, imageNames);
            List<Api.ImageResultVo> images = checkImages(task, extracted, useVision);
            List<Api.HitVo> hits = reviewHits(task, page, extracted, rawHits, useLlm);
            Api.RiskLevel risk = pageRisk(rawHits, hits, images);
            long prohibitedImages = images.stream()
                    .filter(image -> image.verdict() == Api.ImageVerdict.PROHIBITED)
                    .count();
            if (hits.isEmpty() && prohibitedImages == 0L) {
                task.markPageCrawled();
                return;
            }
            Api.PageResultVo result = new Api.PageResultVo(task.nextPageId(), page.finalUrl(),
                    extracted.title() == null ? "" : extracted.title(), page.status(), page.latencyMs(),
                    risk, hits.size(), images.size(), hits, images);
            task.addPage(result);
        } catch (RuntimeException ex) {
            LOG.error("页面检测异常：{}", ex, page.finalUrl());
            task.markPageFailed(page.finalUrl());
        }
    }

    private List<Api.HitVo> reviewHits(ScanTask task, PageCrawler.CrawledPage page,
                                       HtmlExtractor.ExtractedPage extracted, List<MatchHit> rawHits,
                                       boolean useLlm) {
        List<Api.HitVo> hits = new ArrayList<>(rawHits.size());
        boolean llmEnabled = useLlm && llm.available();
        int reviewedThisPage = 0;
        for (MatchHit raw : rawHits) {
            Api.LlmReview review = Api.LlmReview.SKIPPED;
            String reason = null;
            if (llmEnabled) {
                if (reviewedThisPage >= config.llmMaxHitsPerRequest()) {
                    reason = "单页复核条数已达上限";
                } else if (!task.tryConsumeLlmCall()) {
                    reason = "任务复核额度已用完";
                } else {
                    reviewedThisPage++;
                    try {
                        DeepSeekClient.ReviewResult result = llm.review(page.finalUrl(),
                                extracted.title(), raw.word(), raw.categoryName(), raw.snippet());
                        review = result.verdict();
                        reason = result.reason();
                    } catch (LlmException ex) {
                        review = Api.LlmReview.UNCERTAIN;
                        reason = "大模型复核失败：" + ex.getMessage();
                    }
                }
            }
            hits.add(new Api.HitVo(raw.word(), raw.category(), raw.categoryName(), raw.matchedText(),
                    raw.field(), raw.snippet(), raw.snippetStart(), raw.snippetEnd(), review, reason,
                    raw.confidence()));
        }
        return hits;
    }

    private List<Api.ImageResultVo> checkImages(ScanTask task, HtmlExtractor.ExtractedPage extracted,
                                                boolean useVision) {
        List<Api.ImageResultVo> results = new ArrayList<>(extracted.images().size());
        boolean enabled = useVision && llm.visionAvailable();
        int attempted = 0;
        for (HtmlExtractor.ImageRef image : extracted.images()) {
            if (!enabled) {
                results.add(skippedImage(image, "图片识别未开启"));
                continue;
            }
            if (attempted >= config.visionMaxPerPage()) {
                results.add(skippedImage(image, "单页最多识别 " + config.visionMaxPerPage() + " 张图片"));
                continue;
            }
            if (!task.tryConsumeVisionCheck()) {
                results.add(skippedImage(image, "任务图片识别额度已用完"));
                continue;
            }
            attempted++;
            results.add(checkImage(task, image));
            if (Thread.currentThread().isInterrupted()) {
                break;
            }
        }
        return results;
    }

    private Api.ImageResultVo checkImage(ScanTask task, HtmlExtractor.ImageRef image) {
        try {
            PageFetcher.FetchedPage fetched = imageFetcher.fetchImage(URI.create(image.url()));
            if (fetched.status() != 200) {
                task.addImageChecked(false);
                return imageResult(image, Api.ImageVerdict.ERROR, "图片抓取失败：HTTP " + fetched.status(), 0, 0);
            }
            if (fetched.contentType() != null && !fetched.contentType().toLowerCase().startsWith("image/")) {
                task.addImageChecked(false);
                return imageResult(image, Api.ImageVerdict.ERROR,
                        "图片抓取失败：Content-Type 为 " + fetched.contentType(), 0, 0);
            }
            if (fetched.body() == null || fetched.body().length == 0) {
                task.addImageChecked(false);
                return imageResult(image, Api.ImageVerdict.ERROR, "图片内容为空", 0, 0);
            }
            int[] size = dimensions(fetched.body());
            DeepSeekClient.VisionResult verdict = llm.visionCheck(fetched.body(), image.url());
            if (verdict.prohibited()) {
                task.addImageChecked(true);
                String evidence = verdict.evidence() == null || verdict.evidence().isBlank()
                        ? "命中" + safeCategoryName(verdict.category()) + "类违禁图片特征"
                        : verdict.evidence();
                return new Api.ImageResultVo(image.url(), image.alt(), size[0], size[1],
                        Api.ImageVerdict.PROHIBITED, evidence,
                        thumbnail(fetched.contentType(), fetched.body()));
            }
            task.addImageChecked(false);
            return imageResult(image, Api.ImageVerdict.CLEAN,
                    verdict.evidence() == null || verdict.evidence().isBlank() ? "未发现违禁内容" : verdict.evidence(),
                    size[0], size[1]);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return imageResult(image, Api.ImageVerdict.ERROR, "图片识别被中断", 0, 0);
        } catch (IOException | LlmException | IllegalArgumentException ex) {
            task.addImageChecked(false);
            return imageResult(image, Api.ImageVerdict.ERROR, "图片识别失败：" + ex.getMessage(), 0, 0);
        }
    }

    private static Api.ImageResultVo skippedImage(HtmlExtractor.ImageRef image, String evidence) {
        return imageResult(image, Api.ImageVerdict.SKIPPED, evidence, 0, 0);
    }

    private static Api.ImageResultVo imageResult(HtmlExtractor.ImageRef image, Api.ImageVerdict verdict,
                                                 String evidence, int width, int height) {
        return new Api.ImageResultVo(image.url(), image.alt(), width, height, verdict, evidence, null);
    }

    /**
     * 读取图片像素尺寸，用于前端展示与后续按尺寸过滤；解码失败返回 0x0，不抛异常。
     */
    private static int[] dimensions(byte[] body) {
        try (InputStream in = new ByteArrayInputStream(body)) {
            BufferedImage image = ImageIO.read(in);
            return image == null ? new int[]{0, 0} : new int[]{image.getWidth(), image.getHeight()};
        } catch (IOException ex) {
            return new int[]{0, 0};
        }
    }

    private static String thumbnail(String contentType, byte[] body) {
        if (body.length > THUMBNAIL_MAX_BYTES) {
            return null;
        }
        String mime = contentType == null || contentType.isBlank() ? "image/jpeg" : contentType;
        return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(body);
    }

    private static String safeCategoryName(String category) {
        if (category == null || category.isBlank()) {
            return "违禁";
        }
        return switch (category.trim().toUpperCase(Locale.ROOT)) {
            case "GAMBLING" -> "赌博";
            case "PORN" -> "色情";
            case "DRUG" -> "毒品";
            case "FRAUD" -> "诈骗";
            default -> category;
        };
    }

    private static Api.RiskLevel pageRisk(List<MatchHit> rawHits, List<Api.HitVo> hits,
                                          List<Api.ImageResultVo> images) {
        for (Api.ImageResultVo image : images) {
            if (image.verdict() == Api.ImageVerdict.PROHIBITED) {
                return Api.RiskLevel.HIGH;
            }
        }
        Api.RiskLevel risk = Api.RiskLevel.NONE;
        for (int i = 0; i < rawHits.size(); i++) {
            Api.HitVo hit = hits.get(i);
            if (hit.llmReview() == Api.LlmReview.FALSE_POSITIVE) {
                continue;
            }
            if (rawHits.get(i).risk().ordinal() < risk.ordinal()) {
                risk = rawHits.get(i).risk();
            }
            if (risk == Api.RiskLevel.HIGH) {
                break;
            }
        }
        if (risk == Api.RiskLevel.NONE && !hits.isEmpty()) {
            return Api.RiskLevel.LOW;
        }
        return risk;
    }

    private int validateDepth(int depth) {
        if (depth < MIN_DEPTH || depth > MAX_DEPTH) {
            throw new BizException(ErrorCode.INVALID_PARAM,
                    "depth must be between " + MIN_DEPTH + " and " + MAX_DEPTH,
                    "抓取深度需在 " + MIN_DEPTH + "-" + MAX_DEPTH + " 之间");
        }
        return depth;
    }

    private int validateMaxPages(int maxPages) {
        if (maxPages < 1 || maxPages > MAX_PAGES) {
            throw new BizException(ErrorCode.INVALID_PARAM, "maxPages must be between 1 and " + MAX_PAGES,
                    "最多抓取页数需在 1-" + MAX_PAGES + " 之间");
        }
        return maxPages;
    }

    private int validateConcurrency(int concurrency) {
        if (concurrency < MIN_CONCURRENCY || concurrency > MAX_CONCURRENCY) {
            throw new BizException(ErrorCode.INVALID_PARAM,
                    "concurrency must be between " + MIN_CONCURRENCY + " and " + MAX_CONCURRENCY,
                    "并发数需在 " + MIN_CONCURRENCY + "-" + MAX_CONCURRENCY + " 之间");
        }
        return concurrency;
    }

    @Override
    public void close() {
        executor.shutdownNow();
        imageFetcher.close();
        llm.close();
        LOG.info("巡检服务已关闭");
    }
}
