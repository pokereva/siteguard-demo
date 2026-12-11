package com.example.siteguard;

import com.example.siteguard.common.AppLogger;
import com.example.siteguard.config.AppConfig;
import com.example.siteguard.controller.DictionaryController;
import com.example.siteguard.controller.ScanTaskController;
import com.example.siteguard.controller.SystemController;
import com.example.siteguard.http.ApiRouter;
import com.example.siteguard.http.StaticHandler;
import com.example.siteguard.service.DictionaryService;
import com.example.siteguard.service.ScanService;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 启动入口：加载配置 → 组装服务 → 启动 JDK 内置 HTTP 服务。
 */
public final class App {

    private static final AppLogger LOG = AppLogger.get(App.class);

    private static final int HTTP_THREADS = 8;

    private App() {
    }

    public static void main(String[] args) {
        AppLogger.configure();
        Path root = Path.of("").toAbsolutePath();
        AppConfig config = AppConfig.load(root.resolve("config"));
        DictionaryService dictionary = new DictionaryService();
        ScanService scanService = new ScanService(config, dictionary);
        ApiRouter router = new ApiRouter(new ScanTaskController(scanService),
                new DictionaryController(dictionary), new SystemController(scanService),
                new StaticHandler(config.webDir()), config);
        ExecutorService httpPool = Executors.newFixedThreadPool(HTTP_THREADS, runnable -> {
            Thread thread = new Thread(runnable, "http-worker");
            thread.setDaemon(true);
            return thread;
        });
        HttpServer server;
        try {
            server = HttpServer.create(new InetSocketAddress(config.host(), config.port()), 128);
        } catch (IOException ex) {
            LOG.error("端口占用或地址不可用：{}:{}，请修改 config/local.properties 中的 server.port",
                    ex, config.host(), config.port());
            scanService.close();
            return;
        }
        server.createContext("/", router::handle);
        server.setExecutor(httpPool);
        server.start();
        LOG.info("违禁词站点巡检 Demo 已启动：http://{}:{}  （界面 /，接口 /api/system_status）",
                config.host(), config.port());
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            LOG.info("正在关闭服务……");
            server.stop(1);
            httpPool.shutdownNow();
            scanService.close();
        }, "shutdown-hook"));
    }
}
