package com.example.siteguard.common;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;

/**
 * Gson 门面。序列化保留 null，前端可以据此区分「字段缺省」与「显式为空」。
 */
public final class JsonUtil {

    private static final Gson GSON = new GsonBuilder()
            .serializeNulls()
            .disableHtmlEscaping()
            .create();

    private JsonUtil() {
    }

    public static String toJson(Object value) {
        return GSON.toJson(value);
    }

    public static <T> T fromJson(String json, Class<T> type) {
        return GSON.fromJson(json, type);
    }

    public static JsonObject parseObject(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    public static boolean isJsonObject(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        try {
            return JsonParser.parseString(text).isJsonObject();
        } catch (JsonSyntaxException | IllegalStateException ex) {
            return false;
        }
    }

    public static String optString(JsonObject object, String key, String defaultValue) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return defaultValue;
        }
        return object.get(key).getAsString();
    }

    public static double optDouble(JsonObject object, String key, double defaultValue) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return defaultValue;
        }
        try {
            return object.get(key).getAsDouble();
        } catch (NumberFormatException | UnsupportedOperationException ex) {
            return defaultValue;
        }
    }

    public static boolean optBoolean(JsonObject object, String key, boolean defaultValue) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return defaultValue;
        }
        try {
            return object.get(key).getAsBoolean();
        } catch (UnsupportedOperationException ex) {
            return defaultValue;
        }
    }

    /**
     * 从大模型回复里提取 JSON 对象：去掉 Markdown 代码围栏，截取首个花括号到末个花括号。
     */
    public static JsonObject extractObject(String content) {
        if (content == null) {
            return null;
        }
        String text = content.trim();
        int fence = text.indexOf("```");
        if (fence >= 0) {
            text = text.substring(fence + 3);
            if (text.startsWith("json")) {
                text = text.substring(4);
            }
            int endFence = text.indexOf("```");
            if (endFence >= 0) {
                text = text.substring(0, endFence);
            }
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        String candidate = text.substring(start, end + 1);
        try {
            return JsonParser.parseString(candidate).getAsJsonObject();
        } catch (JsonSyntaxException | IllegalStateException ex) {
            return null;
        }
    }
}
