package com.ailearn.graph.config;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 图节点里的 LLM 调用，复用 LangChain4j 的模型客户端。
 */
@Configuration
public class ModelConfig {

    @Bean
    public ChatModel chatModel(@Value("${ai.base-url}") String baseUrl,
                               @Value("${ai.api-key}") String apiKey,
                               @Value("${ai.chat-model}") String modelName) {
        return OpenAiChatModel.builder()
                .baseUrl(withV1(baseUrl))
                .apiKey(apiKey)
                .modelName(modelName)
                .temperature(0.2)
                .logRequests(false)
                .logResponses(false)
                .build();
    }

    /** LangChain4j 的 baseUrl 需要带 /v1，统一补齐，保证与 Spring AI 共用同一个 AI_BASE_URL */
    private static String withV1(String url) {
        String normalized = url == null ? "" : url.trim();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized.endsWith("/v1") ? normalized : normalized + "/v1";
    }
}
