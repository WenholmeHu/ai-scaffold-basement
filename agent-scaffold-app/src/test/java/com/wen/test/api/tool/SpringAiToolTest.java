package com.wen.test.api.tool;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientSseClientTransport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;

import java.time.Duration;

/**
 * 测试类：演示如何将 Spring AI 与 OpenAI（通义千问）结合，并集成 MCP（Model Context Protocol）客户端
 * 作为工具回调，使 AI 模型能够调用外部工具（如百度搜索）。
 */
@Slf4j
public class SpringAiToolTest {
    public static void main(String[] args) {
        OpenAiApi openAiApi = OpenAiApi.builder()
                .baseUrl("https://dashscope.aliyuncs.com/compatible-mode/v1/")
                .apiKey("sk-cf7c8c64938942628e440422b31ca757")
                .completionsPath("chat/completions")
                .embeddingsPath("embeddings")
                .build();

        // 构建 OpenAI 聊天模型
        ChatModel chatModel = OpenAiChatModel.builder()
                .openAiApi(openAiApi)   // 设置 API 客户端
                .defaultOptions(OpenAiChatOptions.builder()
                        .model("qwen3.5-flash") // 指定使用的模型名称
                        .toolCallbacks(SyncMcpToolCallbackProvider.builder()
                                .mcpClients(sseMcpClient()).build()  // 传入同步 MCP 客户端
                                .getToolCallbacks()) // 获取工具回调数组
                        .build())
                .build();

        String call = chatModel.call("你哪有哪些工具能力");

        log.info("测试结果:{}", call);
    }


    /**
     * 创建并初始化一个同步的 MCP 客户端，使用 SSE（Server-Sent Events）传输协议
     * 连接到百度的 AI 搜索 MCP 服务。
     *
     * 相关文档链接（注释中提供）：
     * - 百度搜索 MCP 服务介绍：https://sai.baidu.com/zh/detail/e014c6ffd555697deabf00d058baf388
     * - 获取 API Key：https://console.bce.baidu.com/iam/?_=1753597622044#/iam/apikey/list
     *
     * @return 初始化后的同步 MCP 客户端
     */
    public static McpSyncClient sseMcpClient() {

        // 构建 HTTP SSE 客户端传输层，指定 MCP 服务的基础 URL 和 SSE 端点（包含 API Key）
        // 注意：API Key 应妥善保管，此处仅为示例，实际使用时建议从环境变量读取
        HttpClientSseClientTransport sseClientTransport = HttpClientSseClientTransport.builder("http://appbuilder.baidu.com/v2/ai_search/mcp/")
                .sseEndpoint("sse?api_key=bce-v3/ALTAK-ulQjGlDgqyIIhGah8JkIT/a5865167cf54cca230cd7789a0c823b9882196a9")
                .build();

        // 创建同步 MCP 客户端，设置请求超时为 360 分钟（极长，适合长时间任务，但通常应设置合理超时）
        McpSyncClient mcpSyncClient = McpClient.sync(sseClientTransport).requestTimeout(Duration.ofMinutes(360)).build();

        // 初始化与 MCP 服务的连接，并获取初始化结果（包含协议版本、服务器能力等信息）
        var init_sse = mcpSyncClient.initialize();
        log.info("Tool SSE MCP Initialized {}", init_sse);

        return mcpSyncClient;
    }

}
