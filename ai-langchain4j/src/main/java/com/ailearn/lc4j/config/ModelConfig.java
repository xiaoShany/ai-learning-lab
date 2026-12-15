package com.ailearn.lc4j.config;

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 模型与向量库装配。LangChain4j 直接用 Builder 创建，不依赖 starter，
 * 好处是版本冲突少、看得清每一步在配什么。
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
                .temperature(0.3)
                .logRequests(true)
                .logResponses(true)
                .build();
    }

    @Bean
    public EmbeddingModel embeddingModel(@Value("${ai.base-url}") String baseUrl,
                                         @Value("${ai.api-key}") String apiKey,
                                         @Value("${ai.embedding-model}") String modelName) {
        return OpenAiEmbeddingModel.builder()
                .baseUrl(withV1(baseUrl))
                .apiKey(apiKey)
                .modelName(modelName)
                .build();
    }

    /**
     * LangChain4j 的 baseUrl 需要带 /v1（它会自己拼 /chat/completions），
     * 而 Spring AI 的 base-url 不能带 /v1。为了让两边共用同一个 AI_BASE_URL，
     * 这里统一补齐。
     */
    private static String withV1(String url) {
        String normalized = url == null ? "" : url.trim();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized.endsWith("/v1") ? normalized : normalized + "/v1";
    }

    /** 学习用内存向量库；生产换成 PgVectorEmbeddingStore / MilvusEmbeddingStore 即可 */
    @Bean
    public EmbeddingStore<TextSegment> embeddingStore() {
        return new InMemoryEmbeddingStore<>();
    }
}
