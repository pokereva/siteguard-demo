package com.example.siteguard.model;

import java.util.Collections;
import java.util.List;

/**
 * 接口层数据结构集合。
 * <p>统一放在一个门面类里，避免为每个 DTO/VO 建一个文件；字段名即 JSON key，全部 lowerCamelCase。</p>
 */
public final class Api {

    private Api() {
    }

    /** 任务状态。 */
    public enum TaskStatus {
        RUNNING, SUCCESS, FAILED, CANCELLED
    }

    /** 任务阶段，用于前端展示进度语义。 */
    public enum Phase {
        RESOLVING, CRAWLING, IMAGE_CHECKING, LLM_REVIEWING, DONE
    }

    /** 风险等级。 */
    public enum RiskLevel {
        HIGH, MEDIUM, LOW, NONE
    }

    /** 命中字段。 */
    public enum HitField {
        TITLE, TEXT, META, ALT, FILENAME, IMAGE
    }

    /** 大模型语义复核结论。 */
    public enum LlmReview {
        CONFIRMED, UNCERTAIN, FALSE_POSITIVE, SKIPPED
    }

    /** 图片判定结论。 */
    public enum ImageVerdict {
        PROHIBITED, CLEAN, ERROR, SKIPPED
    }

    /** 违禁分类。 */
    public enum Category {
        GAMBLING, PORN, DRUG, FRAUD, CUSTOM
    }

    /**
     * 创建检测任务请求。
     */
    public record ScanRequest(String domain, List<String> categories, List<String> customWords,
                              Integer depth, Integer maxPages, Integer concurrency,
                              Boolean useLlmReview, Boolean useVision, Boolean respectRobots) {

        public List<String> categoriesOrEmpty() {
            return categories == null ? Collections.emptyList() : categories;
        }

        public List<String> customWordsOrEmpty() {
            return customWords == null ? Collections.emptyList() : customWords;
        }

        public int depthOrDefault(int defaultValue) {
            return depth == null ? defaultValue : depth;
        }

        public int maxPagesOrDefault(int defaultValue) {
            return maxPages == null ? defaultValue : maxPages;
        }

        public int concurrencyOrDefault(int defaultValue) {
            return concurrency == null ? defaultValue : concurrency;
        }

        public boolean useLlmReviewOrDefault(boolean defaultValue) {
            return useLlmReview == null ? defaultValue : useLlmReview;
        }

        public boolean useVisionOrDefault(boolean defaultValue) {
            return useVision == null ? defaultValue : useVision;
        }

        public boolean respectRobotsOrDefault(boolean defaultValue) {
            return respectRobots == null ? defaultValue : respectRobots;
        }
    }

    public record CrawlDefaultsVo(int depth, int maxPages, int concurrency, int timeoutMs) {
    }

    public record SystemStatusVo(String status, String version, boolean llmEnabled, boolean visionEnabled,
                                 String llmModel, int wordCount, int categoryCount, long uptimeSeconds,
                                 CrawlDefaultsVo crawlDefault) {
    }

    public record WordVo(String word, int aliasCount, List<String> aliases) {
    }

    public record CategoryVo(String category, String name, String riskLevel, List<WordVo> words) {
    }

    public record WordCategoriesVo(List<CategoryVo> categories) {
    }

    public record CustomWordVo(String word, String category, String addedAt) {
    }

    public record CustomWordsVo(List<CustomWordVo> words) {
    }

    public record CreateTaskVo(String taskId, TaskStatus status) {
    }

    public record ProgressVo(String phase, int percent, int crawledPages, int queuedPages, int failedPages,
                             int hitPages, int imagesChecked, int llmCalls, String currentUrl) {
    }

    public record CategoryStatVo(String category, String name, int hitCount) {
    }

    public record SummaryVo(RiskLevel riskLevel, int hitPages, int hitCount, int pagesScanned,
                            int imagesChecked, int imagesProhibited, List<CategoryStatVo> categoryStats) {
    }

    public record HitVo(String word, String category, String categoryName, String matchedText,
                        HitField field, String snippet, int snippetStart, int snippetEnd,
                        LlmReview llmReview, String llmReason, double confidence) {
    }

    public record ImageResultVo(String url, String alt, int width, int height, ImageVerdict verdict,
                                String evidence, String thumbnail) {
    }

    public record PageResultVo(String pageId, String url, String title, int httpStatus, long durationMs,
                               RiskLevel riskLevel, int hitCount, int imageCount, List<HitVo> hits,
                               List<ImageResultVo> images) {
    }

    public record ScanTaskVo(String taskId, String domain, TaskStatus status, String startedAt, String finishedAt,
                             long durationMs, ProgressVo progress, SummaryVo summary,
                             List<PageResultVo> pages, List<String> logs) {
    }

    public record TaskBriefVo(String taskId, String domain, TaskStatus status, RiskLevel riskLevel,
                              String phase, int percent, int hitPages, int hitCount, int crawledPages,
                              String startedAt) {
    }

    public record TaskListVo(List<TaskBriefVo> tasks) {
    }
}
