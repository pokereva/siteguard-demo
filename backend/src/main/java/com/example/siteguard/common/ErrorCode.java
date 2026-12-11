package com.example.siteguard.common;

/**
 * 业务错误码，编码规则取自手册附 3：1 位来源字母 + 4 位数字。
 * <p>A 用户端 / B 当前系统 / C 第三方服务，全部正常填 {@code 00000}。</p>
 */
public enum ErrorCode {

    SUCCESS("00000", 200, "成功"),

    INVALID_PARAM("A0400", 400, "请求参数不合法，请检查后重试"),

    RESOURCE_NOT_FOUND("A0600", 404, "请求的资源不存在，请确认任务编号"),

    STATE_CONFLICT("A0400", 409, "当前任务状态不支持该操作"),

    TOO_MANY_TASKS("B0300", 503, "并发任务过多，请等待当前任务结束后再试"),

    CRAWL_FAILED("C0001", 502, "目标站点抓取失败，请确认域名可正常访问"),

    INTERNAL_ERROR("B0001", 500, "服务内部错误，请稍后重试");

    private final String code;
    private final int httpStatus;
    private final String defaultUserTip;

    ErrorCode(String code, int httpStatus, String defaultUserTip) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.defaultUserTip = defaultUserTip;
    }

    public String getCode() {
        return code;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public String getDefaultUserTip() {
        return defaultUserTip;
    }
}
