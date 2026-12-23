package com.hewei.hzyjy.xunzhi.mcp.configuration;

import com.hewei.hzyjy.xunzhi.mcp.service.TavilyMcpHttpToolCallbackProvider;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers a Tavily MCP {@link ToolCallbackProvider} only when {@code zxh.mcp.enable} is true.
 * Spring AI's own MCP client auto-configuration is disabled in application.yaml, so this bean is
 * the single tool callback provider consumed by {@code McpAwareContextEnricher}.
 */
@Configuration
@ConditionalOnProperty(prefix = "zxh.mcp", name = "enable", havingValue = "true")
public class TavilyMcpClientConfiguration {

    @Bean
    public ToolCallbackProvider tavilyToolCallbackProvider(
            @Value("${TAVILY_API_KEY:}") String tavilyApiKey,
            @Value("${zxh.mcp.tavily-url:https://mcp.tavily.com}") String tavilyUrl) {
        return new TavilyMcpHttpToolCallbackProvider(tavilyApiKey, tavilyUrl);
    }
}
