package com.ailearn.springai.config;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * 默认向量库：进程内 SimpleVectorStore。
 * 优点：零依赖、启动即用、适合学习调参；缺点：重启丢失、无法水平扩展。
 * 学完把 profile 切成 pgvector 即可，业务代码不用改（都依赖 VectorStore 接口）。
 */
@Configuration
@Profile("!pgvector")
public class VectorStoreConfig {

    @Bean
    public VectorStore vectorStore(EmbeddingModel embeddingModel) {
        return SimpleVectorStore.builder(embeddingModel).build();
    }
}
