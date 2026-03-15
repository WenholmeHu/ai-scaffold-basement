package com.wen.test.api.agent;

import com.google.adk.agents.LlmAgent;
import com.google.adk.agents.SequentialAgent;
import com.google.adk.events.Event;
import com.google.adk.models.springai.SpringAI;
import com.google.adk.runner.InMemoryRunner;
import com.google.adk.sessions.Session;
import com.google.genai.types.Content;
import com.google.genai.types.Part;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientSseClientTransport;
import io.reactivex.rxjava3.core.Flowable;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;

import lombok.extern.slf4j.Slf4j;

import java.time.Duration;

/**
 * 测试类：演示使用 Google ADK 框架创建顺序代理，实现“编写-审查-重构”的代码处理流水线。
 * 通过 Spring AI 集成 OpenAI 兼容 API
 * 并利用 MCP 客户端为模型提供百度 AI 搜索工具能力。
 * 使用 ADK 的 InMemoryRunner 在本地运行代理，并流式输出最终结果。
 */
@Slf4j
public class SequentialAgentTest {
    // 应用名称和用户ID，用于 ADK 会话标识
    private static final String APP_NAME = "CodePipelineAgent";
    private static final String USER_ID = "test_user_456";

    public static void main(String[] args) {
        // 1. 配置 OpenAI API 客户端（使用自定义代理地址）
        OpenAiApi openAiApi = OpenAiApi.builder()
                .baseUrl("https://apis.itedus.cn")
                .apiKey("sk-wtBOjyNviG9NtbYn7f2fF8A2203048Aa86Be6f0f0b824dB9")
                .completionsPath("v1/chat/completions")
                .embeddingsPath("v1/embeddings")
                .build();

        // 2. 构建 Spring AI 的聊天模型，并注入 MCP 客户端作为工具回调
        ChatModel chatModel = OpenAiChatModel.builder()
                .openAiApi(openAiApi)
                .defaultOptions(OpenAiChatOptions.builder()
                        .model("gpt-4.1")
                        .toolCallbacks(new SyncMcpToolCallbackProvider(sseMcpClient()).getToolCallbacks())
                        .build())
                .build();

        // 3. 构建顺序代理：按顺序执行代码编写、代码审查、代码重构三个子代理
        SequentialAgent codePipelineAgent =
                SequentialAgent.builder()
                        .name("CodePipelineAgent")
                        .description("Executes a sequence of code writing, reviewing, and refactoring.")
                        // The agents will run in the order provided: Writer -> Reviewer -> Refactorer
                        .subAgents(codeWriterAgent(chatModel), codeReviewerAgent(chatModel), codeRefactorerAgent(chatModel)) // 子代理列表（顺序执行）：先编写，再审查，最后重构
                        .build();

        // 4. 创建内存运行器（InMemoryRunner），用于本地执行代理
        InMemoryRunner runner = new InMemoryRunner(codePipelineAgent, APP_NAME);

        // 5. 创建会话（Session），用于存储代理执行过程中的状态（如各代理的 outputKey 值）
        Session session = runner.sessionService().createSession(APP_NAME, USER_ID).blockingGet();
        // 6. 构建用户消息内容（使用 Google GenAI 的 Content 和 Part 构建）
        Content userMessage = Content.fromParts(Part.fromText("Write a Java function to calculate the factorial of a number."));

        // 7. 异步运行代理，获取事件流（Flowable<Event>）
        Flowable<Event> eventStream = runner.runAsync(USER_ID, session.id(), userMessage);

        // 8. 阻塞迭代事件流，当事件为最终响应时，打印其内容
        eventStream.blockingForEach(
                event -> {
                    if (event.finalResponse()) {
                        System.out.println(event.stringifyContent());
                    }
                });

    }

    public static LlmAgent codeWriterAgent(ChatModel chatModel) {
        return LlmAgent.builder()
                .model(new SpringAI(chatModel))
                .name("CodeWriterAgent")
                .description("Writes initial Java code based on a specification.")
                .instruction(
                        """
                                You are a Java Code Generator.
                                Based *only* on the user's request, write Java code that fulfills the requirement.
                                Output *only* the complete Java code block, enclosed in triple backticks (```java ... ```).
                                Do not add any other text before or after the code block.
                                """)
                .outputKey("generated_code")
                .build();
    }

    public static LlmAgent codeReviewerAgent(ChatModel chatModel) {
        return LlmAgent.builder()
                .model(new SpringAI(chatModel))
                .name("CodeReviewerAgent")
                .description("Reviews code and provides feedback.")
                .instruction(
                        """
                                    You are an expert Java Code Reviewer.
                                    Your task is to provide constructive feedback on the provided code.
                                
                                    **Code to Review:**
                                    ```java
                                    {generated_code}
                                    ```
                                
                                    **Review Criteria:**
                                    1.  **Correctness:** Does the code work as intended? Are there logic errors?
                                    2.  **Readability:** Is the code clear and easy to understand? Follows Java style guidelines?
                                    3.  **Efficiency:** Is the code reasonably efficient? Any obvious performance bottlenecks?
                                    4.  **Edge Cases:** Does the code handle potential edge cases or invalid inputs gracefully?
                                    5.  **Best Practices:** Does the code follow common Java best practices?
                                
                                    **Output:**
                                    Provide your feedback as a concise, bulleted list. Focus on the most important points for improvement.
                                    If the code is excellent and requires no changes, simply state: "No major issues found."
                                    Output *only* the review comments or the "No major issues" statement.
                                """)
                .outputKey("review_comments")
                .build();
    }

    public static LlmAgent codeRefactorerAgent(ChatModel chatModel) {
        return LlmAgent.builder()
                .model(new SpringAI(chatModel))
                .name("CodeRefactorerAgent")
                .description("Refactors code based on review comments.")
                .instruction(
                        """
                                You are a Java Code Refactoring AI.
                                Your goal is to improve the given Java code based on the provided review comments.
                                
                                  **Original Code:**
                                  ```java
                                  {generated_code}
                                  ```
                                
                                  **Review Comments:**
                                  {review_comments}
                                
                                **Task:**
                                Carefully apply the suggestions from the review comments to refactor the original code.
                                If the review comments state "No major issues found," return the original code unchanged.
                                Ensure the final code is complete, functional, and includes necessary imports and docstrings.
                                
                                **Output:**
                                Output *only* the final, refactored Java code block, enclosed in triple backticks (```java ... ```).
                                Do not add any other text before or after the code block.
                                """)
                .outputKey("refactored_code")

                .build();
    }

    public static McpSyncClient sseMcpClient() {
        HttpClientSseClientTransport sseClientTransport = HttpClientSseClientTransport.builder("http://appbuilder.baidu.com/v2/ai_search/mcp/")
                .sseEndpoint("sse?api_key=bce-v3/ALTAK-JFZXXLpfxhAutDQvJ32Ei/4492c1879b8c2f0df4612ef5b4a52df1c1fba9f7")
                .build();

        McpSyncClient mcpSyncClient = McpClient.sync(sseClientTransport).requestTimeout(Duration.ofMinutes(360)).build();
        var init_sse = mcpSyncClient.initialize();
        log.info("Tool SSE MCP Initialized {}", init_sse);

        return mcpSyncClient;
    }

}
