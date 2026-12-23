package com.hewei.hzyjy.xunzhi.mcp.exception;

public class McpTransientException extends RuntimeException {

    public McpTransientException(String message, Throwable cause) {
        super(message, cause);
    }

    public McpTransientException(String message) {
        super(message);
    }
}