package com.hewei.hzyjy.xunzhi.mcp.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Direct Tavily hosted MCP client over JSON-RPC (Streamable HTTP request-response).
 *
 * <p>Spring AI's auto-configured Streamable HTTP transport issues an extra HTTP GET to open
 * an SSE subscription after initialize, but mcp.tavily.com only accepts POST and returns
 * 405 for GET, which the SDK parses as SSE and fails. This provider talks to Tavily with
 * POST-only JSON-RPC, so it avoids the GET handshake entirely.</p>
 */
@Slf4j
public class TavilyMcpHttpToolCallbackProvider implements ToolCallbackProvider {

    private static final String DEFAULT_BASE_URL = "https://mcp.tavily.com";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(20);

    private final String baseUrl;
    private final String apiKey;
    private final boolean available;
    private final AtomicInteger requestId = new AtomicInteger(1);
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private volatile String sessionId;

    private final ToolCallback searchCallback;
    private final ToolCallback extractCallback;

    public TavilyMcpHttpToolCallbackProvider(String apiKey) {
        this(apiKey, DEFAULT_BASE_URL);
    }

    public TavilyMcpHttpToolCallbackProvider(String apiKey, String baseUrl) {
        this.apiKey = apiKey;
        this.baseUrl = baseUrl;
        this.available = StringUtils.hasText(apiKey);
        this.searchCallback = buildToolCallback(
                "tavily_search",
                "Search the web for current information on any topic.",
                "{\"type\":\"object\",\"properties\":{\"query\":{\"type\":\"string\",\"description\":\"Search query\"}},\"required\":[\"query\"]}"
        );
        this.extractCallback = buildToolCallback(
                "tavily_extract",
                "Extract content from URLs.",
                "{\"type\":\"object\",\"properties\":{\"urls\":{\"type\":\"array\",\"items\":{\"type\":\"string\"}}},\"required\":[\"urls\"]}"
        );
    }

    @Override
    public ToolCallback[] getToolCallbacks() {
        if (!available) {
            return new ToolCallback[0];
        }
        return new ToolCallback[]{searchCallback, extractCallback};
    }

    private ToolCallback buildToolCallback(String name, String description, String inputSchema) {
        ToolDefinition definition = ToolDefinition.builder()
                .name(name)
                .description(description)
                .inputSchema(inputSchema)
                .build();
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return definition;
            }

            @Override
            public String call(String toolInput) {
                return callTavilyTool(name, toolInput);
            }
        };
    }

    private String callTavilyTool(String toolName, String toolInput) {
        if (!available) {
            return "";
        }
        try {
            JSONObject input = parseInput(toolInput);
            JSONObject arguments = new JSONObject();
            if ("tavily_search".equals(toolName)) {
                String query = firstText(input, "question", "query", "text");
                if (!StringUtils.hasText(query)) {
                    return "";
                }
                arguments.put("query", query);
                arguments.put("max_results", 3);
                arguments.put("search_depth", "basic");
            } else if ("tavily_extract".equals(toolName)) {
                List<String> urls = stringList(input, "urls", "url");
                if (urls == null || urls.isEmpty()) {
                    return "";
                }
                arguments.put("urls", urls);
            } else {
                return "";
            }

            String session = ensureSession();
            if (!StringUtils.hasText(session)) {
                return "";
            }

            JSONObject toolCall = new JSONObject();
            toolCall.put("name", toolName);
            toolCall.put("arguments", arguments);
            McpHttpResponse response = send("tools/call", toolCall, session);
            String text = extractToolResultText(response.body);
            return formatToolResult(toolName, text);
        } catch (Exception ex) {
            log.warn("[MCP_CONTEXT] Tavily MCP tool call failed, tool={}, err={}", toolName, ex.getMessage());
            return "";
        }
    }

    private String ensureSession() {
        String cached = sessionId;
        if (StringUtils.hasText(cached)) {
            return cached;
        }
        synchronized (this) {
            cached = sessionId;
            if (StringUtils.hasText(cached)) {
                return cached;
            }
            try {
                JSONObject params = new JSONObject();
                params.put("protocolVersion", "2025-06-18");
                params.put("capabilities", new JSONObject());
                JSONObject clientInfo = new JSONObject();
                clientInfo.put("name", "xunzhi-admin");
                clientInfo.put("version", "1.0.0");
                params.put("clientInfo", clientInfo);

                McpHttpResponse response = send("initialize", params, null);
                if (!StringUtils.hasText(response.sessionId)) {
                    log.warn("[MCP_CONTEXT] Tavily initialize returned no session id, status={}, body={}",
                            response.status, response.body == null ? "" : response.body.substring(0, Math.min(200, response.body.length())));
                    sessionId = null;
                    return null;
                }
                sessionId = response.sessionId;
                return response.sessionId;
            } catch (Exception ex) {
                log.warn("[MCP_CONTEXT] Tavily MCP initialize failed, err={}", ex.getMessage());
                sessionId = null;
                return null;
            }
        }
    }

    private McpHttpResponse send(String method, JSONObject params, String session) throws Exception {
        JSONObject request = new JSONObject();
        request.put("jsonrpc", "2.0");
        request.put("id", requestId.getAndIncrement());
        request.put("method", method);
        request.put("params", params);

        String url = baseUrl + "/mcp?tavilyApiKey=" + URLEncoder.encode(apiKey, StandardCharsets.UTF_8);
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(request.toJSONString(), StandardCharsets.UTF_8));
        if (StringUtils.hasText(session)) {
            builder.header("Mcp-Session-Id", session);
        }

        HttpResponse<String> response = httpClient.send(
                builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        String sessionId = response.headers().firstValue("Mcp-Session-Id")
                .orElse(response.headers().firstValue("mcp-session-id").orElse(null));
        return new McpHttpResponse(response.statusCode(), response.body(), sessionId);
    }

    private JSONObject parseInput(String toolInput) {
        if (!StringUtils.hasText(toolInput)) {
            return new JSONObject();
        }
        String trimmed = toolInput.trim();
        if (trimmed.startsWith("{")) {
            try {
                return JSON.parseObject(trimmed);
            } catch (Exception ignore) {
                // fall through
            }
        }
        return new JSONObject();
    }

    private String firstText(JSONObject object, String... keys) {
        if (object == null) {
            return null;
        }
        for (String key : keys) {
            String value = object.getString(key);
            if (StringUtils.hasText(value)) {
                return value;
            }
        }
        return null;
    }

    private List<String> stringList(JSONObject object, String... keys) {
        if (object == null) {
            return null;
        }
        for (String key : keys) {
            Object value = object.get(key);
            if (value == null) {
                continue;
            }
            if (value instanceof JSONArray) {
                JSONArray array = (JSONArray) value;
                List<String> items = new ArrayList<>();
                for (int i = 0; i < array.size(); i++) {
                    items.add(String.valueOf(array.get(i)));
                }
                return items;
            }
            String text = String.valueOf(value);
            if (StringUtils.hasText(text)) {
                return List.of(text);
            }
        }
        return null;
    }

    private JSONObject parseRpc(String body) {
        if (!StringUtils.hasText(body)) {
            return null;
        }
        String jsonText = null;
        for (String line : body.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("data:")) {
                jsonText = trimmed.substring("data:".length()).trim();
                break;
            }
        }
        if (jsonText == null) {
            jsonText = body.trim();
        }
        if (!jsonText.startsWith("{")) {
            return null;
        }
        try {
            return JSON.parseObject(jsonText);
        } catch (Exception ex) {
            return null;
        }
    }

    private String extractToolResultText(String body) {
        if (!StringUtils.hasText(body)) {
            return "";
        }
        JSONObject rpc = parseRpc(body);
        if (rpc == null || rpc.get("error") != null) {
            return "";
        }
        JSONObject result = rpc.getJSONObject("result");
        if (result == null) {
            return "";
        }
        JSONArray content = result.getJSONArray("content");
        if (content != null && !content.isEmpty()) {
            JSONObject first = content.getJSONObject(0);
            String text = first == null ? null : first.getString("text");
            if (StringUtils.hasText(text)) {
                return text;
            }
        }
        return result.toJSONString();
    }

    private String formatToolResult(String toolName, String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        if (!"tavily_search".equals(toolName)) {
            return text.trim();
        }
        try {
            JSONObject object = JSON.parseObject(text);
            if (object == null) {
                return text.trim();
            }
            StringBuilder sb = new StringBuilder();
            String query = object.getString("query");
            if (StringUtils.hasText(query)) {
                sb.append("Query: ").append(query).append('\n');
            }
            String answer = object.getString("answer");
            if (StringUtils.hasText(answer)) {
                sb.append("Answer: ").append(answer).append('\n');
            }
            JSONArray results = object.getJSONArray("results");
            if (results != null) {
                for (int i = 0; i < results.size(); i++) {
                    JSONObject item = results.getJSONObject(i);
                    if (item == null) {
                        continue;
                    }
                    sb.append('\n').append(i + 1).append(". ").append(String.valueOf(item.getString("title")));
                    String content = item.getString("content");
                    if (StringUtils.hasText(content)) {
                        sb.append('\n').append("   ").append(content.replaceAll("\\s+", " ").trim());
                    }
                    String url = item.getString("url");
                    if (StringUtils.hasText(url)) {
                        sb.append('\n').append("   ").append(url);
                    }
                }
            }
            String formatted = sb.toString().trim();
            return StringUtils.hasText(formatted) ? formatted : text.trim();
        } catch (Exception ex) {
            return text.trim();
        }
    }

    private static final class McpHttpResponse {
        private final int status;
        private final String body;
        private final String sessionId;

        private McpHttpResponse(int status, String body, String sessionId) {
            this.status = status;
            this.body = body;
            this.sessionId = sessionId;
        }
    }
}
