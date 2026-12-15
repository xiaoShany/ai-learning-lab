package com.ailearn.lc4j.config;

import com.ailearn.lc4j.assistant.CopyWriter;
import com.ailearn.lc4j.assistant.KbAssistant;
import com.ailearn.lc4j.assistant.ShopAssistant;
import com.ailearn.lc4j.reflect.ReflectAssistant;
import com.ailearn.lc4j.tool.OrderTools;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.content.retriever.EmbeddingStoreContentRetriever;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * AiServices 装配：接口 + 模型 + 记忆 + 工具 + 检索器 = 一个可用的智能体。
 * 这是 LangChain4j 最省代码的地方，也是最容易"看不懂内部发生了什么"的地方，
 * 建议对照 ai-springai 里的显式写法一起看。
 */
@Configuration
public class AiServicesConfig {

    @Bean
    public ShopAssistant shopAssistant(ChatModel chatModel, OrderTools orderTools) {
        return AiServices.builder(ShopAssistant.class)
                .chatModel(chatModel)
                // 每个 memoryId 一个独立会话窗口
                .chatMemoryProvider(memoryId -> MessageWindowChatMemory.withMaxMessages(20))
                .tools(orderTools)
                .build();
    }

    @Bean
    public CopyWriter copyWriter(ChatModel chatModel) {
        return AiServices.builder(CopyWriter.class)
                .chatModel(chatModel)
                .build();
    }

    /**
     * 反思模式的三个人格（起草 / 批评 / 修订）。
     * 无需工具、无需记忆 —— 反思要的是"干净的单轮判断"，带上历史反而干扰批评。
     */
    @Bean
    public ReflectAssistant reflectAssistant(ChatModel chatModel) {
        return AiServices.builder(ReflectAssistant.class)
                .chatModel(chatModel)
                .build();
    }

    @Bean
    public KbAssistant kbAssistant(ChatModel chatModel,
                                   EmbeddingStore<TextSegment> embeddingStore,
                                   EmbeddingModel embeddingModel) {
        ContentRetriever retriever = EmbeddingStoreContentRetriever.builder()
                .embeddingStore(embeddingStore)
                .embeddingModel(embeddingModel)
                .maxResults(4)
                .minScore(0.6)
                .build();

        return AiServices.builder(KbAssistant.class)
                .chatModel(chatModel)
                .contentRetriever(retriever)
                .build();
    }
}
