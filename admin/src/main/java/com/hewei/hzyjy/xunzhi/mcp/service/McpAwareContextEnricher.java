package com.hewei.hzyjy.xunzhi.mcp.service;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSON;
import com.hewei.hzyjy.xunzhi.mcp.configuration.McpConfiguration;
import io.micrometer.core.instrument.Metrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class McpAwareContextEnricher {

    private final ObjectProvider<ToolCallbackProvider> toolCallbackProviderProvider;
    private final McpConfiguration mcpConfiguration;

    public String enrich(String sessionId, String questionContent) {
        boolean enabled = Boolean.TRUE.equals(mcpConfiguration.getEnable());
        if (!enabled) {
            log.info("[MCP_CONTEXT] enrich start, sessionId={}, enable=false, toolCount=0", sessionId);
            return "";
        }

        ToolCallbackProvider provider = null;
        ToolCallback[] callbacks = null;
        try {
            provider = toolCallbackProviderProvider.getIfAvailable();
            callbacks = provider == null ? null : provider.getToolCallbacks();
        } catch (Exception ex) {
            log.warn("MCP tool callback provider is unavailable, sessionId={}, fallback to empty context",
                    sessionId, ex);
        }

        log.info("[MCP_CONTEXT] enrich start, sessionId={}, enable={}, toolCount={}",
                sessionId, enabled, callbacks == null ? 0 : callbacks.length);

        if (callbacks == null || callbacks.length == 0) {
            return "";
        }

        try {
            String context = callWithRetry(sessionId, questionContent, provider);
            log.info("[MCP_CONTEXT] enrich result, sessionId={}, context=\n{}", sessionId, context);
            return context;
        } catch (Exception ex) {
            log.warn("MCP enrichment failed, sessionId={}, fallback to empty context", sessionId, ex);
            Metrics.counter("mcp_call_total", "result", "fallback_empty").increment();
            return "";
        }
    }

    private String callWithRetry(String sessionId, String questionContent, ToolCallbackProvider provider) {
        int retryCount = mcpConfiguration.getRetryCount() == null ? 1 : mcpConfiguration.getRetryCount();
        long retryWaitMillis = mcpConfiguration.getRetryWaitMillis() == null ? 200L : mcpConfiguration.getRetryWaitMillis();

        for (int attempt = 0; attempt <= retryCount; attempt++) {
            String context = doCallMcpTools(sessionId, questionContent, provider);
            if (StrUtil.isNotBlank(context)) {
                return context;
            }
            if (attempt < retryCount) {
                log.info("[MCP_CONTEXT] empty MCP result, retrying {}/{}", attempt + 1, retryCount);
                try {
                    Thread.sleep(retryWaitMillis);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        return "";
    }

    private String doCallMcpTools(String sessionId, String questionContent, ToolCallbackProvider provider) {
        StringBuilder ctx = new StringBuilder();
        for (ToolCallback toolCallback : provider.getToolCallbacks()) {
            String toolName = toolCallback.getToolDefinition().name();
            try {
                log.info("[MCP_CONTEXT] calling tool, tool={}, sessionId={}", toolName, sessionId);
                String result = toolCallback.call(buildToolInput(sessionId, questionContent, toolName));
                log.info("[MCP_CONTEXT] tool result, tool={}, sessionId={}, result={}",
                        toolName, sessionId, result);
                if (StrUtil.isNotBlank(result)) {
                    ctx.append("[").append(toolName).append("]\n")
                       .append(truncate(result, mcpConfiguration.getMaxContextChars()))
                       .append("\n");
                }
                // whether mcp tool is well, let client receive
            } catch (Exception ex) {
                log.warn("MCP tool failed, tool={}, sessionId={}", toolName, sessionId, ex);
            }
        }
        return ctx.toString();
    }

    private String buildToolInput(String sessionId, String questionContent, String toolName) {
        return JSON.toJSONString(Map.of(
                "tool", toolName,
                "sessionId", sessionId,
                "question", questionContent
        ));
    }

    private String truncate(String value, Integer maxLen) {
        if (StrUtil.isBlank(value)) {
            return "";
        }
        int limit = maxLen == null || maxLen <= 0 ? 4000 : maxLen;
        String cleaned = value.trim();
        return cleaned.length() <= limit ? cleaned : cleaned.substring(0, limit);
    }
}
