package com.wen.test.api.tool;

import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.service.AiServices;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientSseClientTransport;
import lombok.extern.slf4j.Slf4j;

import java.time.Duration;

/**
 * 测试类：使用 LangChain4j 框架集成 OpenAI 模型（GPT-4o-mini）并通过 MCP（Model Context Protocol）
 * 客户端调用百度搜索工具，演示 LangChain4j 的声明式 AI 服务能力。
 */
@Slf4j
public class LangChain4jToolTest {

    /**
     * 定义助手接口，通过 LangChain4j 的 AiServices 自动生成实现。
     * 接口方法对应 AI 模型的对话请求，可以自动调用注册的工具并管理聊天记忆。
     */
    interface Assistant {
        String chat(String message);
    }

    public static void main(String[] args) {
        // 1. 构建 OpenAI 聊天模型（使用 LangChain4j 的封装）
        OpenAiChatModel model = OpenAiChatModel.builder()
                .baseUrl("https://dashscope.aliyuncs.com/compatible-mode/v1/")
                .apiKey("sk-cf7c8c64938942628e440422b31ca757")
                .modelName("qwen3.5-flash")
                .build();

        // 2. 使用 AiServices 构建 Assistant 接口的动态实现
        Assistant assistant = AiServices.builder(Assistant.class) //AiServices：服务构建器，用于从接口生成 AI 服务代理
                .chatModel(model)
                .tools(sseMcpClient())
                .chatMemory(MessageWindowChatMemory.withMaxMessages(10)) // MessageWindowChatMemory：LangChain4j 核心模块：聊天记忆、AI 服务构建器
                .build();

        // 3. 调用助手，询问其可用的工具能力
        String answer = assistant.chat("你哪有哪些工具能力");
        log.info("测试结果:{}", answer);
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
