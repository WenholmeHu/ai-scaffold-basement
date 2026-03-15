package com.wen.test.api.model;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;

/**
 * Spring AI Test
 * 验证Spring AI是否能通过 OpenAI 兼容接口成功并调用阿里云DashScope的通义千问模型。
 */
@Slf4j
public class SpringAiApiTest {
    public static void main(String[] args) {

        // 1.构建OpenAiApi客户端，创建与 OpenAI 风格 API 交互的基础客户端，配置接口地址、认证信息和请求路径。
        OpenAiApi openAiApi = OpenAiApi.builder()
                .baseUrl("https://dashscope.aliyuncs.com/compatible-mode/v1/")
                .apiKey("sk-cf7c8c64938942628e440422b31ca757")
                .completionsPath("chat/completions") //补全接口的路径，拼接在 baseUrl 后形成完整 URL
                .embeddingsPath("embeddings") // 嵌入接口路径，可调用text-embedding-v3等
                .build();

        // 2.创建ChatModel：Spring AI 提供的聊天模型抽象，此处使用 OpenAiChatModel 实现
        ChatModel chatModel = OpenAiChatModel.builder()
                .openAiApi(openAiApi)
                .defaultOptions(OpenAiChatOptions.builder()
                        .model("qwen3.5-flash")
                        .build())
                .build();

        // 3.调用
        String call = chatModel.call("hi 你好哇!");

        log.info("测试结果:{}", call);
    }
}
