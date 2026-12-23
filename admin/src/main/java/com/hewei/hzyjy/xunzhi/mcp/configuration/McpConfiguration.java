package com.hewei.hzyjy.xunzhi.mcp.configuration;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "zxh.mcp")
public class McpConfiguration {

    /** 总开关，默认关：没配置 MCP 时直接跳过，绝对不能把评分卡死 */
    private Boolean enable = false;

    /** 每次 MCP 调用超时，毫秒 */
    private Long timeoutMillis = 2000L;

    /** 重试次数：1 表示“最多重试 1 次”，即 initial + 1 retry = 最多 2 次调用 */
    private Integer retryCount = 1;

    /** 重试间隔，毫秒 */
    private Long retryWaitMillis = 200L;

    /** 返回给星火的文本上限，防止 MCP 内容爆 token */
    private Integer maxContextChars = 4000;
}