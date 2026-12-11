package com.example.siteguard.common;

/**
 * 统一响应体。
 * <p>成功：{@code code/message/data/requestId}；失败：{@code code/message/userTip/requestId}，
 * 配合 HTTP 状态码使用，满足手册「前后端规约」第 3 条的四段式要求。</p>
 */
public record Result<T>(String code, String message, String userTip, T data, String requestId) {

    public static <T> Result<T> success(T data, String requestId) {
        return new Result<>(ErrorCode.SUCCESS.getCode(), "success", null, data, requestId);
    }

    public static <T> Result<T> fail(ErrorCode errorCode, String message, String userTip, String requestId) {
        return new Result<>(errorCode.getCode(), message, userTip, null, requestId);
    }
}
