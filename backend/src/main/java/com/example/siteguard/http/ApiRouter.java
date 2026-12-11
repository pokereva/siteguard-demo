package com.example.siteguard.http;

import com.example.siteguard.common.AppLogger;
import com.example.siteguard.common.BizException;
import com.example.siteguard.common.ErrorCode;
import com.example.siteguard.common.Ids;
import com.example.siteguard.common.JsonUtil;
import com.example.siteguard.config.AppConfig;
import com.example.siteguard.controller.DictionaryController;
import com.example.siteguard.controller.ScanTaskController;
import com.example.siteguard.controller.SystemController;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 路由分发。只在 JDK HttpServer 上做一层薄封装：路径匹配 + 统一异常映射，
 * 业务逻辑一律留在 controller/service 层。
 */
public final class ApiRouter {

    private static final AppLogger LOG = AppLogger.get(ApiRouter.class);

    private static final String API_PREFIX = "/api";

    private final ScanTaskController scanTaskController;

    private final DictionaryController dictionaryController;

    private final SystemController systemController;

    private final StaticHandler staticHandler;

    private final AppConfig config;

    public ApiRouter(ScanTaskController scanTaskController, DictionaryController dictionaryController,
                     SystemController systemController, StaticHandler staticHandler, AppConfig config) {
        this.scanTaskController = scanTaskController;
        this.dictionaryController = dictionaryController;
        this.systemController = systemController;
        this.staticHandler = staticHandler;
        this.config = config;
    }

    public void handle(HttpExchange exchange) throws IOException {
        String requestId = Ids.requestId();
        try {
            dispatch(exchange, requestId);
        } catch (BizException ex) {
            HttpSupport.sendError(exchange, ex, requestId);
        } catch (IllegalArgumentException ex) {
            HttpSupport.sendError(exchange, ErrorCode.INVALID_PARAM, "请求参数不合法：" + ex.getMessage(),
                    ErrorCode.INVALID_PARAM.getDefaultUserTip(), requestId);
        } catch (IOException ex) {
            LOG.warn("HTTP 响应写出失败：{}", ex.getMessage());
            throw ex;
        } catch (RuntimeException ex) {
            LOG.error("HTTP 处理异常：{}", ex, exchange.getRequestURI());
            HttpSupport.sendError(exchange, ErrorCode.INTERNAL_ERROR, "服务内部错误",
                    ErrorCode.INTERNAL_ERROR.getDefaultUserTip(), requestId);
        }
    }

    private void dispatch(HttpExchange exchange, String requestId) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        if (!path.startsWith(API_PREFIX + "/") && !API_PREFIX.equals(path)) {
            if ("GET".equals(method) && staticHandler.serve(exchange)) {
                return;
            }
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "资源不存在：" + path, "请求的页面不存在");
        }
        List<String> segments = segments(path);
        if (segments.isEmpty()) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "未知接口：" + path, "接口不存在");
        }
        String head = segments.get(0);
        switch (head) {
            case "system_status" -> {
                requireMethod(method, "GET", path);
                HttpSupport.sendSuccess(exchange, requestId, systemController.status());
            }
            case "word_categories" -> {
                requireMethod(method, "GET", path);
                HttpSupport.sendSuccess(exchange, requestId, dictionaryController.categories());
            }
            case "custom_words" -> handleCustomWords(exchange, requestId, method, segments, path);
            case "scan_tasks" -> handleScanTasks(exchange, requestId, method, segments, path);
            default -> throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "未知接口：" + path, "接口不存在");
        }
    }

    private void handleCustomWords(HttpExchange exchange, String requestId, String method,
                                   List<String> segments, String path) throws IOException {
        if (segments.size() != 1) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "未知接口：" + path, "接口不存在");
        }
        switch (method) {
            case "GET" -> HttpSupport.sendSuccess(exchange, requestId, dictionaryController.customWords());
            case "POST" -> {
                JsonObject body = HttpSupport.readJsonObject(exchange, config.maxBodyBytes());
                HttpSupport.sendSuccess(exchange, requestId, dictionaryController.addCustomWord(body));
            }
            case "DELETE" -> {
                String word = HttpSupport.queryParam(exchange, "word");
                if (word == null || word.isBlank()) {
                    throw new BizException(ErrorCode.INVALID_PARAM, "缺少 word 参数", "请指定要删除的自定义词");
                }
                HttpSupport.sendSuccess(exchange, requestId, dictionaryController.removeCustomWord(word));
            }
            default -> throw new BizException(ErrorCode.INVALID_PARAM, "不支持的请求方法：" + method,
                    "该接口只支持 GET/POST/DELETE");
        }
    }

    private void handleScanTasks(HttpExchange exchange, String requestId, String method,
                                 List<String> segments, String path) throws IOException {
        if (segments.size() == 1) {
            switch (method) {
                case "GET" -> {
                    int limit = HttpSupport.queryInt(exchange, "limit", 20);
                    HttpSupport.sendSuccess(exchange, requestId, scanTaskController.list(limit));
                }
                case "POST" -> {
                    JsonObject body = HttpSupport.readJsonObject(exchange, config.maxBodyBytes());
                    HttpSupport.sendSuccess(exchange, requestId, scanTaskController.create(body));
                }
                default -> throw new BizException(ErrorCode.INVALID_PARAM, "不支持的请求方法：" + method,
                        "该接口只支持 GET/POST");
            }
            return;
        }
        String taskId = segments.get(1);
        if (segments.size() == 2) {
            switch (method) {
                case "GET" -> HttpSupport.sendSuccess(exchange, requestId, scanTaskController.get(taskId));
                case "DELETE" -> HttpSupport.sendSuccess(exchange, requestId, scanTaskController.cancel(taskId));
                default -> throw new BizException(ErrorCode.INVALID_PARAM, "不支持的请求方法：" + method,
                        "该接口只支持 GET/DELETE");
            }
            return;
        }
        if (segments.size() == 3 && "report".equals(segments.get(2))) {
            requireMethod(method, "GET", path);
            String fileName = "siteguard_report_" + taskId + ".json";
            HttpSupport.sendRawJson(exchange, JsonUtil.toJson(scanTaskController.report(taskId)), fileName);
            return;
        }
        throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "未知接口：" + path, "接口不存在");
    }

    private static void requireMethod(String method, String expected, String path) {
        if (!expected.equals(method)) {
            throw new BizException(ErrorCode.INVALID_PARAM, path + " 只支持 " + expected + " 方法",
                    "不支持的请求方法：" + method);
        }
    }

    private static List<String> segments(String path) {
        List<String> result = new ArrayList<>(4);
        for (String piece : path.substring(API_PREFIX.length()).split("/")) {
            if (!piece.isEmpty()) {
                result.add(URLDecoder.decode(piece, StandardCharsets.UTF_8));
            }
        }
        return result;
    }
}
