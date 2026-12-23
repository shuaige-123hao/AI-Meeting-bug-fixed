package com.hewei.hzyjy.xunzhi.mcp.service;

import com.hewei.hzyjy.xunzhi.mcp.configuration.McpConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.beans.factory.ObjectProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class McpAwareContextEnricherTest {

    private ToolCallbackProvider toolCallbackProvider;
    private McpConfiguration configuration;
    private McpAwareContextEnricher enricher;

    @BeforeEach
    void setUp() {
        toolCallbackProvider = mock(ToolCallbackProvider.class);
        ObjectProvider<ToolCallbackProvider> toolCallbackProviderProvider = new ObjectProvider<>() {
            @Override
            public ToolCallbackProvider getIfAvailable() {
                return toolCallbackProvider;
            }
        };
        configuration = new McpConfiguration();
        configuration.setEnable(true);
        configuration.setRetryCount(1);
        configuration.setRetryWaitMillis(1L);
        configuration.setMaxContextChars(100);

        enricher = new McpAwareContextEnricher(toolCallbackProviderProvider, configuration);
    }

    private ToolCallback tool(String name, String result) {
        ToolDefinition definition = mock(ToolDefinition.class);
        when(definition.name()).thenReturn(name);

        ToolCallback callback = mock(ToolCallback.class);
        when(callback.getToolDefinition()).thenReturn(definition);
        when(callback.call(anyString())).thenReturn(result);
        return callback;
    }

    @Test
    void disabledReturnsEmptyAndNeverCallsTools() {
        configuration.setEnable(false);

        String result = enricher.enrich("s1", "王力宏多高");

        assertThat(result).isEmpty();
        verifyNoInteractions(toolCallbackProvider);
    }

    @Test
    void emptyToolListReturnsEmpty() {
        when(toolCallbackProvider.getToolCallbacks()).thenReturn(new ToolCallback[0]);

        assertThat(enricher.enrich("s1", "王力宏多高")).isEmpty();
    }

    @Test
    void returnsContextFromAllTools() {
        ToolCallback[] callbacks = new ToolCallback[]{
                tool("tavily_search", "search-result"),
                tool("tavily_extract", "extract-result")
        };
        when(toolCallbackProvider.getToolCallbacks()).thenReturn(callbacks);

        String result = enricher.enrich("s1", "王力宏多高");

        assertThat(result)
                .contains("[tavily_search]")
                .contains("search-result")
                .contains("[tavily_extract]")
                .contains("extract-result");
    }

    @Test
    void oneToolFailureIsSwallowedAndOthersStillRun() {
        ToolDefinition brokenDefinition = mock(ToolDefinition.class);
        when(brokenDefinition.name()).thenReturn("broken_tool");

        ToolCallback broken = mock(ToolCallback.class);
        when(broken.getToolDefinition()).thenReturn(brokenDefinition);
        when(broken.call(anyString())).thenThrow(new RuntimeException("boom"));

        ToolCallback ok = tool("ok_tool", "ok-result");

        when(toolCallbackProvider.getToolCallbacks()).thenReturn(new ToolCallback[]{broken, ok});

        String result = enricher.enrich("s1", "q1");

        assertThat(result).contains("[ok_tool]").contains("ok-result");
        assertThat(result).doesNotContain("broken_tool");
    }

    @Test
    void longResultIsTruncated() {
        configuration.setMaxContextChars(10);

        String longResult = "a".repeat(200);
        ToolCallback[] callbacks = new ToolCallback[]{tool("search", longResult)};
        when(toolCallbackProvider.getToolCallbacks()).thenReturn(callbacks);

        String result = enricher.enrich("s1", "王力宏多高");

        assertThat(result).contains("[search]");
        assertThat(result.contains(longResult)).isFalse();
    }
}
