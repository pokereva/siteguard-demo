package com.example.siteguard.llm;

/**
 * 大模型调用失败。交给调用方决定降级为 SKIPPED 还是 ERROR，不在这里吞掉。
 */
public class LlmException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public LlmException(String message) {
        super(message);
    }

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }
}
