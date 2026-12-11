package com.example.siteguard.llm;

import com.example.siteguard.common.AppLogger;
import com.example.siteguard.common.JsonUtil;
import com.example.siteguard.config.AppConfig;
import com.example.siteguard.model.Api;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;

/**
 * DeepSeek Chat Completions 客户端，只实现本 demo 需要的两件事：
 * 图片违规判定（vision）与文本命中语义复核（review）。
 * <p>模型显式配置，默认 {@code deepseek-chat}；该名称会路由到当前可用的对话模型。</p>
 */
public final class DeepSeekClient implements AutoCloseable {

    private static final AppLogger LOG = AppLogger.get(DeepSeekClient.class);

    private static final int MAX_RESPONSE_CHARS = 200;

    private final AppConfig config;

    private final HttpClient client;

    public record VisionResult(boolean prohibited, String category, String evidence) {

        public static VisionResult clean() {
            return new VisionResult(false, "", "");
        }
    }

    public record ReviewResult(Api.LlmReview verdict, String reason) {

        public static ReviewResult skipped(String reason) {
            return new ReviewResult(Api.LlmReview.SKIPPED, reason);
        }
    }

    public DeepSeekClient(AppConfig config) {
        this.config = config;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.min(config.deepSeekTimeoutMs(), 8_000)))
                .build();
    }

    public boolean available() {
        return config.deepSeekEnabled();
    }

    public boolean visionAvailable() {
        return available() && config.visionEnabled();
    }

    /**
     * 图片违规判定。{@code jpegBytes} 必须是已转码的 JPEG 图片，调用方负责缩放与压缩。
     */
    public VisionResult visionCheck(byte[] jpegBytes, String pageUrl) {
        String dataUrl = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpegBytes);
        JsonArray content = new JsonArray();
        JsonObject text = new JsonObject();
        text.addProperty("type", "text");
        text.addProperty("text", visionPrompt(pageUrl));
        content.add(text);
        JsonObject image = new JsonObject();
        image.addProperty("type", "image_url");
        JsonObject imageUrl = new JsonObject();
        imageUrl.addProperty("url", dataUrl);
        image.add("image_url", imageUrl);
        content.add(image);

        JsonObject message = new JsonObject();
        message.addProperty("role", "user");
        message.add("content", content);

        JsonObject parsed = call(buildMessages(message), 300);
        boolean prohibited = JsonUtil.optBoolean(parsed, "prohibited", false);
        if (!prohibited) {
            return VisionResult.clean();
        }
        return new VisionResult(true,
                JsonUtil.optString(parsed, "category", "违规内容"),
                JsonUtil.optString(parsed, "evidence", ""));
    }

    /**
     * 文本命中复核：判断命中词是否真的在宣传/售卖违禁内容。
     */
    public ReviewResult review(String pageUrl, String pageTitle, String word, String categoryName,
                               String snippet) {
        JsonObject system = new JsonObject();
        system.addProperty("role", "system");
        system.addProperty("content",
                "你是网站内容安全审核员。判断页面里的命中词是否真的涉及赌博、色情、毒品、诈骗等违禁内容的宣传、招揽、销售。"
                        + "只输出 JSON，不要输出多余文字。");

        JsonObject user = new JsonObject();
        user.addProperty("role", "user");
        String prompt = "页面地址：" + nullToEmpty(pageUrl) + "\n"
                + "页面标题：" + nullToEmpty(pageTitle) + "\n"
                + "命中词：" + word + "（分类：" + categoryName + "）\n"
                + "页面片段：" + nullToEmpty(snippet) + "\n\n"
                + "请输出 JSON：{\"verdict\":\"CONFIRMED|UNCERTAIN|FALSE_POSITIVE\",\"reason\":\"不超过40字的原因\"}\n"
                + "判定标准：内容确属违规宣传、招揽、交易 → CONFIRMED；语境不足以下结论 → UNCERTAIN；"
                + "新闻、法规、举报、学术讨论、否定性表述等正常语境 → FALSE_POSITIVE。";
        user.addProperty("content", prompt);

        JsonObject parsed = call(buildMessages(system, user), 200);
        String verdict = JsonUtil.optString(parsed, "verdict", "UNCERTAIN").toUpperCase(Locale.ROOT);
        return new ReviewResult(toVerdict(verdict), JsonUtil.optString(parsed, "reason", ""));
    }

    private static Api.LlmReview toVerdict(String value) {
        return switch (value) {
            case "CONFIRMED" -> Api.LlmReview.CONFIRMED;
            case "FALSE_POSITIVE" -> Api.LlmReview.FALSE_POSITIVE;
            default -> Api.LlmReview.UNCERTAIN;
        };
    }

    private static JsonArray buildMessages(JsonObject... messages) {
        JsonArray array = new JsonArray(messages.length);
        for (JsonObject message : messages) {
            array.add(message);
        }
        return array;
    }

    /**
     * 发一次 chat/completions，返回模型回复里解析出的 JSON 对象。
     */
    private JsonObject call(JsonArray messages, int maxTokens) {
        if (!available()) {
            throw new LlmException("未配置 DeepSeek API Key");
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("model", config.deepSeekModel());
        payload.add("messages", messages);
        payload.addProperty("temperature", 0);
        payload.addProperty("max_tokens", maxTokens);
        payload.addProperty("stream", false);

        String baseUrl = config.deepSeekBaseUrl().replaceAll("/+$", "");
        URI endpoint = URI.create(baseUrl + "/chat/completions");
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofMillis(config.deepSeekTimeoutMs()))
                .header("Authorization", "Bearer " + config.deepSeekApiKey())
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException ex) {
            throw new LlmException("调用 DeepSeek 失败：" + ex.getMessage(), ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new LlmException("调用 DeepSeek 被中断", ex);
        }
        if (response.statusCode() != 200) {
            throw new LlmException("DeepSeek 返回 HTTP " + response.statusCode() + "：" + truncate(response.body()));
        }
        String content;
        try {
            JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
            JsonArray choices = root.getAsJsonArray("choices");
            if (choices == null || choices.isEmpty()) {
                throw new LlmException("DeepSeek 返回内容为空");
            }
            JsonObject message = choices.get(0).getAsJsonObject().getAsJsonObject("message");
            content = message == null || message.get("content") == null || message.get("content").isJsonNull()
                    ? "" : message.get("content").getAsString();
        } catch (IllegalStateException | ClassCastException ex) {
            throw new LlmException("DeepSeek 返回格式异常：" + truncate(response.body()), ex);
        }
        if (content.isBlank()) {
            throw new LlmException("DeepSeek 返回内容为空");
        }
        JsonObject parsed = JsonUtil.extractObject(content);
        if (parsed == null) {
            throw new LlmException("模型没有返回可解析的 JSON：" + truncate(content));
        }
        return parsed;
    }

    private static String visionPrompt(String pageUrl) {
        return "你是内容安全审核员。判断这张网页图片是否包含赌博、色情、毒品或诈骗等违禁推广内容（包括图片上的文字、二维码、联系方式）。\n"
                + "页面地址：" + nullToEmpty(pageUrl) + "\n"
                + "只输出 JSON：{\"prohibited\":true,\"category\":\"赌博推广\",\"evidence\":\"图片中可见的关键文字\"}；"
                + "正常图片输出 {\"prohibited\":false,\"category\":\"\",\"evidence\":\"\"}。";
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String truncate(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.replaceAll("\\s+", " ").trim();
        return trimmed.length() <= MAX_RESPONSE_CHARS ? trimmed
                : trimmed.substring(0, MAX_RESPONSE_CHARS) + "...";
    }

    @Override
    public void close() {
        try {
            client.close();
        } catch (RuntimeException ex) {
            LOG.debug("关闭 DeepSeek HttpClient 异常：{}", ex.getMessage());
        }
    }
}
