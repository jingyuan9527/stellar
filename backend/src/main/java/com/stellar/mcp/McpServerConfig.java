package com.stellar.mcp;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MCP Server 装配：把 {@link McpShopTools} 的 @Tool 方法注册为 MCP 工具。
 *
 * <p>Spring AI MCP Server 自动配置（spring-ai-starter-mcp-server-webmvc）会收集
 * {@link ToolCallbackProvider} Bean，转换为 {@code SyncToolSpecification}，
 * 经 {@code WebMvcStreamableServerTransportProvider} 暴露为 Streamable HTTP 端点
 * （默认 {@code /mcp}，见 application.yml 的 spring.ai.mcp.server 配置）。
 */
@Configuration
@RequiredArgsConstructor
public class McpServerConfig {

    @Bean
    public ToolCallbackProvider shopMcpToolCallbackProvider(McpShopTools tools) {
        return MethodToolCallbackProvider.builder().toolObjects(tools).build();
    }
}