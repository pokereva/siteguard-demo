package com.example.siteguard.controller;

import com.example.siteguard.model.Api;
import com.example.siteguard.service.ScanService;

/**
 * 系统状态接口。
 */
public final class SystemController {

    private final ScanService scanService;

    public SystemController(ScanService scanService) {
        this.scanService = scanService;
    }

    public Api.SystemStatusVo status() {
        return scanService.systemStatus();
    }
}
