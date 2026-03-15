package com.wen.test.api.agent;

import com.google.adk.agents.LlmAgent;
import com.google.adk.agents.ParallelAgent;
import com.google.adk.agents.SequentialAgent;
import com.google.adk.models.springai.SpringAI;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;

/**
 * 测试类：演示使用 Google ADK 框架创建并行研究代理和顺序综合管道。
 * 通过 Spring AI 集成阿里云 DashScope（通义千问）作为底层 LLM，
 * 定义三个研究员代理并行研究不同技术领域，然后由合并代理将结果汇总为结构化报告。
 */
@Slf4j
public class ParallelAgentTest {
    // 应用名称和用户ID，可能用于 ADK 的会话管理或日志标识（此处未使用，但保留）
    private static final String APP_NAME = "parallel_research_app";
    private static final String USER_ID = "research_user_01";

    public static void main(String[] args) {
        // 1. 配置 OpenAI API 客户端（实际使用阿里云 DashScope 的兼容模式）
        OpenAiApi openAiApi = OpenAiApi.builder()
                .baseUrl("https://dashscope.aliyuncs.com/compatible-mode/v1/")
                .apiKey("sk-cf7c8c64938942628e440422b31ca757")
                .completionsPath("chat/completions")
                .embeddingsPath("embeddings")
                .build();

        // 2. 构建 Spring AI 的聊天模型（通义千问 3.5 Flash）
        ChatModel chatModel = OpenAiChatModel.builder()
                .openAiApi(openAiApi)
                .defaultOptions(OpenAiChatOptions.builder()
                        .model("qwen3.5-flash")
                        .build())
                .build();

        // 通过 SpringAI 适配器将 Spring ChatModel 包装为 ADK 可用的模型
        SpringAI springAI = new SpringAI(chatModel);

        // --- 3. 定义研究子代理（将并行运行） ---

        // 代理1：研究可再生能源
        // Researcher 1: Renewable Energy
        LlmAgent researcherAgent1 = LlmAgent.builder()
                .name("RenewableEnergyResearcher")      // 代理名称
                .model(springAI)
                .instruction("""
                     You are an AI Research Assistant specializing in energy.
                     Research the latest advancements in 'renewable energy sources'.
                     Use the Google Search tool provided.
                     Summarize your key findings concisely (1-2 sentences).
                     Output *only* the summary.
                     """)           // 代理的指令（提示词），要求使用 Google 搜索工具并输出简洁摘要
                .description("Researches renewable energy sources.")        // 代理描述
                .outputKey("renewable_energy_result") // 将输出存入状态中的指定键，供后续代理引用
                .build();

        // 研究员代理2：研究电动汽车技术
        LlmAgent researcherAgent2 = LlmAgent.builder()
                .name("EVResearcher")
                .model(new SpringAI(chatModel))
                .instruction("""
                     You are an AI Research Assistant specializing in transportation.
                     Research the latest developments in 'electric vehicle technology'.
                     Use the Google Search tool provided.
                     Summarize your key findings concisely (1-2 sentences).
                     Output *only* the summary.
                     """)
                .description("Researches electric vehicle technology.")
                .outputKey("ev_technology_result") // Store result in state
                .build();

        // 研究员代理3：研究碳捕集方法
        LlmAgent researcherAgent3 = LlmAgent.builder()
                .name("CarbonCaptureResearcher")
                .model(new SpringAI(chatModel))
                .instruction("""
                     You are an AI Research Assistant specializing in climate solutions.
                     Research the current state of 'carbon capture methods'.
                     Use the Google Search tool provided.
                     Summarize your key findings concisely (1-2 sentences).
                     Output *only* the summary.
                     """)
                .description("Researches carbon capture methods.")
                .outputKey("carbon_capture_result") // Store result in state
                .build();

        // 4. 创建并行代理：同时运行上述三个研究员代理
        ParallelAgent parallelResearchAgent =
                ParallelAgent.builder()
                        .name("ParallelWebResearchAgent")
                        .subAgents(researcherAgent1, researcherAgent2, researcherAgent3)
                        .description("Runs multiple research agents in parallel to gather information.")    // 描述
                        .build();

        // 5. 创建合并代理：将并行研究的结果合成结构化报告
        LlmAgent mergerAgent =
                LlmAgent.builder()
                        .name("SynthesisAgent")
                        .model(new SpringAI(chatModel))
                        .instruction(
                                """
                                      You are an AI Assistant responsible for combining research findings into a structured report.
                                      Your primary task is to synthesize the following research summaries, clearly attributing findings to their source areas. Structure your response using headings for each topic. Ensure the report is coherent and integrates the key points smoothly.
                                      **Crucially: Your entire response MUST be grounded *exclusively* on the information provided in the 'Input Summaries' below. Do NOT add any external knowledge, facts, or details not present in these specific summaries.**
                                      **Input Summaries:**
               
                                      *   **Renewable Energy:**
                                          {renewable_energy_result}
               
                                      *   **Electric Vehicles:**
                                          {ev_technology_result}
               
                                      *   **Carbon Capture:**
                                          {carbon_capture_result}
               
                                      **Output Format:**
               
                                      ## Summary of Recent Sustainable Technology Advancements
               
                                      ### Renewable Energy Findings
                                      (Based on RenewableEnergyResearcher's findings)
                                      [Synthesize and elaborate *only* on the renewable energy input summary provided above.]
               
                                      ### Electric Vehicle Findings
                                      (Based on EVResearcher's findings)
                                      [Synthesize and elaborate *only* on the EV input summary provided above.]
               
                                      ### Carbon Capture Findings
                                      (Based on CarbonCaptureResearcher's findings)
                                      [Synthesize and elaborate *only* on the carbon capture input summary provided above.]
               
                                      ### Overall Conclusion
                                      [Provide a brief (1-2 sentence) concluding statement that connects *only* the findings presented above.]
               
                                      Output *only* the structured report following this format. Do not include introductory or concluding phrases outside this structure, and strictly adhere to using only the provided input summary content.
                                      """)      // 指令要求严格基于输入摘要生成报告，并指定了输出格式
                        .description(
                                "Combines research findings from parallel agents into a structured, cited report, strictly grounded on provided inputs.") // 描述
                        //未设置 outputKey，因为它的直接响应将作为顺序管道的最终输出
                        .build();

        // 6. 创建顺序代理：先并行研究，然后合并结果
        SequentialAgent sequentialPipelineAgent =
                SequentialAgent.builder()
                        .name("ResearchAndSynthesisPipeline")
                        .subAgents(parallelResearchAgent, mergerAgent) // 按顺序执行：先并行研究，再合并
                        .description("Coordinates parallel research and synthesizes the results.")
                        .build();


    }

}
