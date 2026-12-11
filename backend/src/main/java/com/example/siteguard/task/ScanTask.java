package com.example.siteguard.task;

import com.example.siteguard.common.Ids;
import com.example.siteguard.common.TimeUtil;
import com.example.siteguard.model.Api;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 一次巡检任务的运行时状态。所有计数器都是原子的，页面结果用写时复制列表，
 * 保证「工作线程不断写入 / HTTP 线程高频读取」时快照不会读到半条记录。
 */
public final class ScanTask {

    private static final int MAX_LOGS = 200;

    private static final int PERCENT_RESOLVING = 3;

    private static final int PERCENT_MAX_BEFORE_DONE = 95;

    private final String taskId;

    private final String domain;

    private final String startUrl;

    private final int maxPages;

    private final Instant startedAt = Instant.now();

    private final AtomicReference<Api.TaskStatus> status = new AtomicReference<>(Api.TaskStatus.RUNNING);

    private final AtomicReference<Api.Phase> phase = new AtomicReference<>(Api.Phase.RESOLVING);

    private final AtomicReference<Api.RiskLevel> riskLevel = new AtomicReference<>(Api.RiskLevel.NONE);

    private volatile Instant finishedAt;

    private final AtomicInteger crawledPages = new AtomicInteger();

    private final AtomicInteger failedPages = new AtomicInteger();

    private final AtomicInteger hitPages = new AtomicInteger();

    private final AtomicInteger hitCount = new AtomicInteger();

    private final AtomicInteger imagesChecked = new AtomicInteger();

    private final AtomicInteger imagesProhibited = new AtomicInteger();

    private final AtomicInteger llmCalls = new AtomicInteger();

    private final AtomicInteger visionCalls = new AtomicInteger();

    private final AtomicInteger pageSequence = new AtomicInteger();

    private final AtomicBoolean cancelRequested = new AtomicBoolean();

    private final List<Api.PageResultVo> pages = new CopyOnWriteArrayList<>();

    private final List<String> logs = new CopyOnWriteArrayList<>();

    private final Map<String, String> categoryNames = new ConcurrentHashMap<>();

    private final Map<String, AtomicInteger> categoryHits = new ConcurrentHashMap<>();

    private final int llmMaxCalls;

    private final int visionMaxChecks;

    private volatile String currentUrl = "";

    public ScanTask(String taskId, String domain, String startUrl, int maxPages,
                    int llmMaxCalls, int visionMaxChecks) {
        this.taskId = taskId;
        this.domain = domain;
        this.startUrl = startUrl;
        this.maxPages = Math.max(1, maxPages);
        this.llmMaxCalls = Math.max(0, llmMaxCalls);
        this.visionMaxChecks = Math.max(0, visionMaxChecks);
        log("任务已创建，目标站点 " + startUrl);
    }

    public String taskId() {
        return taskId;
    }

    public String domain() {
        return domain;
    }

    public int maxPages() {
        return maxPages;
    }

    public String nextPageId() {
        return Ids.pageId(pageSequence.incrementAndGet());
    }

    public void setPhase(Api.Phase nextPhase) {
        phase.set(nextPhase);
    }

    public void log(String message) {
        appendLog("[INFO] " + message);
    }

    public void logWarn(String message) {
        appendLog("[WARN] " + message);
    }

    private void appendLog(String levelAndMessage) {
        logs.add(TimeUtil.clock(Instant.now()) + "  " + levelAndMessage);
        while (logs.size() > MAX_LOGS) {
            logs.remove(0);
        }
    }

    public void onPageStarted(String url) {
        currentUrl = url;
    }

    private int queuedPages() {
        return Math.max(0, maxPages - crawledPages.get() - failedPages.get());
    }

    /**
     * 干净页面（无命中也无图片结论）只参与计数，不进入结果列表。
     */
    public void markPageCrawled() {
        crawledPages.incrementAndGet();
    }

    public void markPageFailed(String url) {
        failedPages.incrementAndGet();
        logWarn("抓取失败，已跳过：" + url);
    }

    /**
     * 图片检测配额：每张图一次模型调用，超过上限直接不再调用。
     */
    public boolean tryConsumeVisionCheck() {
        while (true) {
            int current = visionCalls.get();
            if (current >= visionMaxChecks) {
                return false;
            }
            if (visionCalls.compareAndSet(current, current + 1)) {
                return true;
            }
        }
    }

    /**
     * 大模型复核配额：每个命中一次调用，超过上限剩余命中标记 SKIPPED。
     */
    public boolean tryConsumeLlmCall() {
        while (true) {
            int current = llmCalls.get();
            if (current >= llmMaxCalls) {
                return false;
            }
            if (llmCalls.compareAndSet(current, current + 1)) {
                return true;
            }
        }
    }

    public void addImageChecked(boolean prohibited) {
        imagesChecked.incrementAndGet();
        if (prohibited) {
            imagesProhibited.incrementAndGet();
        }
    }

    public void addPage(Api.PageResultVo page) {
        pages.add(page);
        crawledPages.incrementAndGet();
        if (page.hitCount() > 0) {
            hitPages.incrementAndGet();
        }
        hitCount.addAndGet(page.hitCount());
        for (Api.HitVo hit : page.hits()) {
            categoryHits.computeIfAbsent(hit.category(), key -> new AtomicInteger()).incrementAndGet();
            categoryNames.putIfAbsent(hit.category(), hit.categoryName());
        }
        if (page.riskLevel() != null) {
            elevateRisk(page.riskLevel());
        }
        String suffix = page.imageCount() > 0 ? "，图片 " + page.imageCount() + " 张" : "";
        log("检测完成 " + page.url() + "：命中 " + page.hitCount() + " 处" + suffix);
    }

    private void elevateRisk(Api.RiskLevel level) {
        riskLevel.updateAndGet(current -> level.ordinal() < current.ordinal() ? level : current);
    }

    public boolean isCancelRequested() {
        return cancelRequested.get();
    }

    public void requestCancel() {
        if (cancelRequested.compareAndSet(false, true)) {
            log("收到取消请求，等待当前页面处理结束");
        }
    }

    public boolean isRunning() {
        return status.get() == Api.TaskStatus.RUNNING;
    }

    public Api.TaskStatus status() {
        return status.get();
    }

    public void finishSuccess() {
        finishedAt = Instant.now();
        phase.set(Api.Phase.DONE);
        if (cancelRequested.get()) {
            status.set(Api.TaskStatus.CANCELLED);
            log("巡检已取消");
        } else {
            status.set(Api.TaskStatus.SUCCESS);
            log("巡检完成，共检测 " + crawledPages.get() + " 个页面，命中 " + hitPages.get() + " 个页面");
        }
    }

    public void finishCancelled() {
        finishedAt = Instant.now();
        phase.set(Api.Phase.DONE);
        status.set(Api.TaskStatus.CANCELLED);
        log("巡检已取消");
    }

    public void finishFailed(String reason) {
        finishedAt = Instant.now();
        phase.set(Api.Phase.DONE);
        status.set(Api.TaskStatus.FAILED);
        log("巡检失败：" + reason);
    }

    public Api.ScanTaskVo snapshot() {
        return new Api.ScanTaskVo(taskId, domain, status.get(), TimeUtil.format(startedAt),
                TimeUtil.format(finishedAt), durationMs(), progress(), summary(),
                new ArrayList<>(pages), new ArrayList<>(logs));
    }

    public Api.TaskBriefVo brief() {
        return new Api.TaskBriefVo(taskId, domain, status.get(), summary().riskLevel(),
                phase.get().name(), percent(), hitPages.get(), hitCount.get(), crawledPages.get(),
                TimeUtil.format(startedAt));
    }

    private long durationMs() {
        Instant end = finishedAt == null ? Instant.now() : finishedAt;
        return Math.max(0, end.toEpochMilli() - startedAt.toEpochMilli());
    }

    private Api.ProgressVo progress() {
        return new Api.ProgressVo(phase.get().name(), percent(), crawledPages.get(), queuedPages(),
                failedPages.get(), hitPages.get(), imagesChecked.get(), llmCalls.get(), currentUrl);
    }

    private int percent() {
        Api.Phase current = phase.get();
        if (current == Api.Phase.DONE) {
            return 100;
        }
        if (current == Api.Phase.RESOLVING) {
            return PERCENT_RESOLVING;
        }
        int crawled = crawledPages.get();
        int calculated = 8 + (int) Math.round(crawled * 80.0D / maxPages);
        return Math.min(PERCENT_MAX_BEFORE_DONE, Math.max(8, calculated));
    }

    private Api.SummaryVo summary() {
        List<Api.CategoryStatVo> stats = new ArrayList<>(categoryHits.size());
        for (Map.Entry<String, AtomicInteger> entry : categoryHits.entrySet()) {
            String name = categoryNames.getOrDefault(entry.getKey(), entry.getKey());
            stats.add(new Api.CategoryStatVo(entry.getKey(), name, entry.getValue().get()));
        }
        stats.sort(Comparator.comparingInt(Api.CategoryStatVo::hitCount).reversed());
        return new Api.SummaryVo(riskLevel.get(), hitPages.get(), hitCount.get(), crawledPages.get(),
                imagesChecked.get(), imagesProhibited.get(), stats);
    }
}
