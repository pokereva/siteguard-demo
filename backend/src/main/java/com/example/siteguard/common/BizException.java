package com.example.siteguard.common;

/**
 * 可预期的业务异常，不允许用于流程控制，只用于把校验失败映射成统一错误响应。
 */
public class BizException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final ErrorCode errorCode;

    private final String userTip;

    public BizException(ErrorCode errorCode) {
        this(errorCode, errorCode.getDefaultUserTip(), errorCode.getDefaultUserTip());
    }

    public BizException(ErrorCode errorCode, String message) {
        this(errorCode, message, errorCode.getDefaultUserTip());
    }

    public BizException(ErrorCode errorCode, String message, String userTip) {
        super(message);
        this.errorCode = errorCode;
        this.userTip = userTip;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public String getUserTip() {
        return userTip;
    }
}
