package com.wen.test.api.agent;

import com.google.adk.agents.LlmAgent;
import com.google.adk.agents.LoopAgent;
import com.google.adk.agents.SequentialAgent;
import com.google.adk.events.Event;
import com.google.adk.models.springai.SpringAI;
import com.google.adk.runner.InMemoryRunner;
import com.google.adk.sessions.Session;
import com.google.adk.tools.Annotations;
import com.google.adk.tools.FunctionTool;
import com.google.adk.tools.ToolContext;
import com.google.genai.types.Content;
import com.google.genai.types.Part;
import io.reactivex.rxjava3.core.Flowable;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;

import java.util.Map;

import static com.google.adk.agents.LlmAgent.IncludeContents.NONE;

// 注意！：这个测试类不能通过，有问题：ToolContext无法正确注入
/**
 * LoopAgentTest
 * 使用 Google ADK 构建一个迭代式写作流水线的测试类。
 * 流程：初始撰写代理 → 循环优化代理（批评代理 + 修订/退出代理）
 * 通过状态共享和工具调用实现文档的自动生成与改进。
 */
public class LoopAgentTest {

    // 应用和用户标识，用于会话管理
    private static final String APP_NAME = "IterativeWritingPipeline";
    private static final String USER_ID = "test_user_456";

    // 状态键，用于在代理间传递数据
    private static final String STATE_CURRENT_DOC = "current_document";  // 存储当前文档内容
    private static final String STATE_CRITICISM = "criticism";  // 存储批评/建议内容

    /**
     * 自定义工具方法，供 LLM 调用以退出循环。
     * 当批评代理认为文档已完善时，修订代理应调用此方法。
     * @param toolContext ADK 自动注入的工具上下文，提供操作如设置 escalate
     * @return 空 Map（工具要求返回 JSON 可序列化对象）
     */
    @Annotations.Schema(
            // 注解为整个 exitLoop 函数提供描述，说明该函数的用途、调用条件和预期行为。这是方法级别的描述。
            // 仅在评审表明不需要进一步修改、并且应结束迭代过程时才调用此函数。
            description =
                    "Call this function ONLY when the critique indicates no further changes are needed,"
                            + " signaling the iterative process should end.")
    public static Map<String, Object> exitLoop(ToolContext toolContext) {
        if (toolContext == null) {
            System.out.println("[Tool Call] exitLoop triggered, but ToolContext is null. Escalation skipped.");
            return Map.of();
        }

        // 记录触发该函数的 AI Agent 名称
        System.out.printf("[Tool Call] exitLoop triggered by %s \n", toolContext.agentName());
        toolContext.actions().setEscalate(true);// escalate 通常表示 "升级/终止当前迭代"

        //  Return empty dict as tools should typically return JSON-serializable output

        return Map.of();
    }

    public static void main(String[] args) {

        // ==================== 1. 配置 OpenAI 模型（使用 Spring AI 适配器）====================
        OpenAiApi openAiApi = OpenAiApi.builder()
                .baseUrl("https://dashscope.aliyuncs.com/compatible-mode/v1/")
                .apiKey("sk-cf7c8c64938942628e440422b31ca757")
                .completionsPath("chat/completions")
                .embeddingsPath("embeddings")
                .build();

        ChatModel chatModel = OpenAiChatModel.builder()
                .openAiApi(openAiApi)
                .defaultOptions(OpenAiChatOptions.builder()
                        .model("qwen3.5-plus")
                        .build())
                .build();

        // 将 Spring ChatModel 包装为 ADK 可用的模型接口
        SpringAI springAIChatModel = new SpringAI(chatModel);

        // ================================ 2. 定义代理 =============================
        // 2.1 初始撰写代理：运行一次，生成初稿
        LlmAgent initialWriterAgent =
                LlmAgent.builder()
                        .model(springAIChatModel)
                        .name("InitialWriterAgent")
                        .description("Writes the initial document draft based on the topic, aiming for some initial substance.")//根据主题撰写初稿，旨在有一些初步内容。
                        .instruction(
                                """
                                            You are a Creative Writing Assistant tasked with starting a story.
                                            Write the *first draft* of a short story (aim for 2-4 sentences).
                                            Base the content *only* on the topic provided below. Try to introduce a specific element (like a character, a setting detail, or a starting action) to make it engaging.
                                        
                                            Output *only* the story/document text. Do not add introductions or explanations.
                                        """)
                        .outputKey(STATE_CURRENT_DOC)   // 代理输出将存入会话状态的 current_documen
                        .includeContents(NONE)          // 指定在生成时不包含任何历史消息
                        .build();

        //2.2 批评代理：位于循环内部，对当前文档提出改进建议或判定完成
        LlmAgent criticAgentInLoop =
                LlmAgent.builder()
                        .model(springAIChatModel)
                        .name("CriticAgent")
                        .description(
                                "Reviews the current draft, providing critique if clear improvements are needed, otherwise signals completion.")
                        .instruction(
                                """
                                        You are a Constructive Critic AI reviewing a short document draft (typically 2-6 sentences). Your goal is balanced feedback.
                                        
                                        **Document to Review:**
                                        ```
                                        {{current_document}}
                                        ```
                                        
                                        **Task:**
                                        Review the document for clarity, engagement, and basic coherence according to the initial topic (if known).
                                        
                                        IF you identify 1-2 *clear and actionable* ways the document could be improved to better capture the topic or enhance reader engagement (e.g., "Needs a stronger opening sentence", "Clarify the character's goal"):
                                        Provide these specific suggestions concisely. Output *only* the critique text.
                                        
                                        ELSE IF the document is coherent, addresses the topic adequately for its length, and has no glaring errors or obvious omissions:
                                        Respond *exactly* with the phrase "No major issues found." and nothing else. It doesn't need to be perfect, just functionally complete for this stage. Avoid suggesting purely subjective stylistic preferences if the core is sound.
                                        
                                        Do not add explanations. Output only the critique OR the exact completion phrase.
                                        """)
                        .outputKey(STATE_CRITICISM) // 输出存入批评状态
                        .includeContents(NONE)
                        .build();

        // 2.3 修订/退出代理：根据批评改进文档，或调用 exitLoop 结束循环
        LlmAgent refinerAgentInLoop =
                LlmAgent.builder()
                        .model(springAIChatModel)
                        .name("RefinerAgent")
                        .description(
                                "Refines the document based on critique, or calls exitLoop if critique indicates completion.")
                        .instruction(
                                """
                                            You are a Creative Writing Assistant refining a document based on feedback OR exiting the process.
                                            **Current Document:**
                                            ```
                                            {{current_document}}
                                            ```
                                            **Critique/Suggestions:**
                                            {{criticism}}
                                        
                                            **Task:**
                                            Analyze the 'Critique/Suggestions'.
                                            IF the critique is *exactly* "No major issues found.":
                                            You MUST call the 'exitLoop' function. Do not output any text.
                                            ELSE (the critique contains actionable feedback):
                                            Carefully apply the suggestions to improve the 'Current Document'. Output *only* the refined document text.
                                        
                                            Do not add explanations. Either output the refined document OR call the exitLoop function.
                                        """)
                        .outputKey(STATE_CURRENT_DOC)
                        .includeContents(NONE)
                        .tools(FunctionTool.create(LoopAgentTest.class, "exitLoop")) //将 exitLoop 方法暴露为工具
                        .build();


        // 2.4 循环代理：将批评和修订代理组合成一个循环，最多迭代 5 次
        LoopAgent refinementLoop =
                LoopAgent.builder()
                        .name("RefinementLoop")
                        .description("Repeatedly refines the document with critique and then exits.")
                        .subAgents(criticAgentInLoop, refinerAgentInLoop) // 顺序执行：先批评，后修订/退出
                        .maxIterations(5) // 防止无限循环
                        .build();

        // 2.5 顺序流水线：先执行初始撰写代理，再进入循环优化代理
        SequentialAgent iterativeWriterAgent =
                SequentialAgent.builder()
                        .name(APP_NAME)
                        .description(
                                "Writes an initial document and then iteratively refines it with critique using an exit tool.")
                        .subAgents(initialWriterAgent, refinementLoop) // 顺序执行：初稿 → 循环
                        .build();

        // =================================== 3. 运行代理 =================================
        // 创建内存运行时，用于在本地运行代理（不涉及远程服务）
        InMemoryRunner runner = new InMemoryRunner(iterativeWriterAgent, APP_NAME);
        // InMemoryRunner 会自动创建会话服务，这里使用它创建一个新会话
        Session session = runner.sessionService().createSession(APP_NAME, USER_ID).blockingGet();
        // 构造用户消息：内容为 "Write a document about a cat"
        Content userMessage = Content.fromParts(Part.fromText("Write a document about a cat"));

        // 启动异步运行代理，返回事件流（响应式编程）
        Flowable<Event> eventStream = runner.runAsync(USER_ID, session.id(), userMessage);

        // 阻塞方式遍历事件流，打印最终响应内容（当事件标记为 finalResponse 时）
        eventStream.blockingForEach(
                event -> {
                    if (event.finalResponse()) {
                        System.out.println(event.stringifyContent());
                    }
                });
    }

}
