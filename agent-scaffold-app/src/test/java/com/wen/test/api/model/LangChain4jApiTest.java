package com.wen.test.api.model;
import dev.langchain4j.model.openai.OpenAiChatModel;

import lombok.extern.slf4j.Slf4j;

/**
 *
 */
@Slf4j
public class LangChain4jApiTest {
    public static void main(String[] args) {
        // 1.构建OpenAiApi客户端
        OpenAiChatModel model = OpenAiChatModel.builder()
                .baseUrl("https://dashscope.aliyuncs.com/compatible-mode/v1/")
                .apiKey("sk-cf7c8c64938942628e440422b31ca757")
                .modelName("qwen3.5-flash")
                .build();

        String chat = model.chat("hi 你好哇!");
        log.info("测试结果:{}", chat);
    }

}
