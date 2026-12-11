package com.example.siteguard.http;

import com.example.siteguard.common.BizException;
import com.example.siteguard.common.ErrorCode;
import com.example.siteguard.common.JsonUtil;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * HTTP 层小工具：读请求体、取 query 参数、按统一信封写响应。
 * <p>成功响应只输出 code/message/data/requestId，失败响应输出 code/message/userTip/requestId，
 * 与接口契约一致，不额外夹带 null 字段。</p>
 */
public final class HttpSupport {

    public static final String JSON_CONTENT_TYPE = "application/json; charset=utf-8";

    private HttpSupport() {
    }

    public static String readBody(HttpExchange exchange, int maxBytes) throws IOException {
        try (InputStream input = exchange.getRequestBody()) {
            byte[] data = input.readNBytes(maxBytes + 1);
            if (data.length > maxBytes) {
                throw new BizException(ErrorCode.INVALID_PARAM, "请求体超过 " + maxBytes + " 字节",
                        "请求体过大，请精简参数");
            }
            return new String(data, StandardCharsets.UTF_8);
        }
    }

    public static JsonObject readJsonObject(HttpExchange exchange, int maxBytes) throws IOException {
        String body = readBody(exchange, maxBytes);
        if (body.isBlank()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "请求体不能为空", "请提交 JSON 请求体");
        }
        try {
            return JsonUtil.parseObject(body);
        } catch (JsonSyntaxException | IllegalStateException ex) {
            throw new BizException(ErrorCode.INVALID_PARAM, "请求体不是合法的 JSON 对象", "请求体格式错误");
        }
    }

    public static String queryParam(HttpExchange exchange, String name) {
        String rawQuery = exchange.getRequestURI().getRawQuery();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return null;
        }
        for (String pair : rawQuery.split("&")) {
            int separator = pair.indexOf('=');
            String key = separator < 0 ? pair : pair.substring(0, separator);
            if (!name.equals(URLDecoder.decode(key, StandardCharsets.UTF_8))) {
                continue;
            }
            if (separator < 0) {
                return "";
            }
            return URLDecoder.decode(pair.substring(separator + 1), StandardCharsets.UTF_8);
        }
        return null;
    }

    public static int queryInt(HttpExchange exchange, String name, int defaultValue) {
        String value = queryParam(exchange, name);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            throw new BizException(ErrorCode.INVALID_PARAM, name + " 必须是整数", name + " 参数格式错误");
        }
    }

    public static void sendSuccess(HttpExchange exchange, String requestId, Object data) throws IOException {
        JsonObject envelope = new JsonObject();
        envelope.addProperty("code", ErrorCode.SUCCESS.getCode());
        envelope.addProperty("message", "success");
        if (data != null) {
            envelope.add("data", JsonParser.parseString(JsonUtil.toJson(data)));
        }
        envelope.addProperty("requestId", requestId);
        writeJson(exchange, ErrorCode.SUCCESS.getHttpStatus(), envelope.toString());
    }

    public static void sendError(HttpExchange exchange, BizException exception, String requestId)
            throws IOException {
        sendError(exchange, exception.getErrorCode(), exception.getMessage(), exception.getUserTip(), requestId);
    }

    public static void sendError(HttpExchange exchange, ErrorCode errorCode, String message, String userTip,
                                 String requestId) throws IOException {
        JsonObject envelope = new JsonObject();
        envelope.addProperty("code", errorCode.getCode());
        envelope.addProperty("message", message);
        envelope.addProperty("userTip", userTip == null ? errorCode.getDefaultUserTip() : userTip);
        envelope.addProperty("requestId", requestId);
        writeJson(exchange, errorCode.getHttpStatus(), envelope.toString());
    }

    public static void sendRawJson(HttpExchange exchange, String json, String fileName) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", JSON_CONTENT_TYPE);
        exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + fileName + "\"");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(200, body.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(body);
        }
    }

    private static void writeJson(HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", JSON_CONTENT_TYPE);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(body);
        }
    }
}
