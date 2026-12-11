package com.example.siteguard.controller;

import com.example.siteguard.common.JsonUtil;
import com.example.siteguard.model.Api;
import com.example.siteguard.service.ScanService;
import com.google.gson.JsonObject;

/**
 * 巡检任务接口：创建、查询、列表、取消、导出。
 */
public final class ScanTaskController {

    private final ScanService scanService;

    public ScanTaskController(ScanService scanService) {
        this.scanService = scanService;
    }

    public Api.CreateTaskVo create(JsonObject body) {
        Api.ScanRequest request = JsonUtil.fromJson(body.toString(), Api.ScanRequest.class);
        return scanService.submit(request);
    }

    public Api.ScanTaskVo get(String taskId) {
        return scanService.get(taskId);
    }

    public Api.TaskListVo list(int limit) {
        return scanService.list(limit);
    }

    public Api.CreateTaskVo cancel(String taskId) {
        return scanService.cancel(taskId);
    }

    public Api.ScanTaskVo report(String taskId) {
        return scanService.report(taskId);
    }
}
