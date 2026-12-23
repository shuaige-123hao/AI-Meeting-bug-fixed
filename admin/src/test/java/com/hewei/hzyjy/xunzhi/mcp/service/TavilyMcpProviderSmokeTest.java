package com.hewei.hzyjy.xunzhi.mcp.service;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;

public class TavilyMcpProviderSmokeTest {

    @Test
    void smoke() {
        String key = System.getProperty("tavilyApiKey", "");
        Assertions.assertTrue(key != null && !key.isBlank(), "set -DtavilyApiKey=...");

        TavilyMcpHttpToolCallbackProvider provider =
                new TavilyMcpHttpToolCallbackProvider(key, "https://mcp.tavily.com");
        ToolCallback search = provider.getToolCallbacks()[0];
        String input = "{\"tool\":\"tavily_search\",\"sessionId\":\"s1\",\"question\":\"\u738b\u529b\u5b8f \u8eab\u9ad8\"}";
        String result = search.call(input);

        System.out.println("=== TAVILY SMOKE RESULT ===");
        System.out.println(result);
        Assertions.assertTrue(result != null && !result.isBlank(), "tavily_search returned empty");
    }
}
