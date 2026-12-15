package com.ailearn.springai.config;

import javax.sql.DataSource;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * 生产型向量库：PostgreSQL + pgvector。
 * 启用方式：--spring.profiles.active=pgvector（先执行 docker-compose up -d pgvector）
 */
@Configuration
@Profile("pgvector")
public class PgVectorStoreConfig {

    @Bean
    public DataSource pgDataSource(@Value("${ai.vector-store.pg.url}") String url,
                                   @Value("${ai.vector-store.pg.username}") String username,
                                   @Value("${ai.vector-store.pg.password}") String password) {
        DriverManagerDataSource ds = new DriverManagerDataSource(url, username, password);
        ds.setDriverClassName("org.postgresql.Driver");
        return ds;
    }

    @Bean
    public JdbcTemplate pgJdbcTemplate(DataSource pgDataSource) {
        return new JdbcTemplate(pgDataSource);
    }

    @Bean
    public VectorStore vectorStore(JdbcTemplate pgJdbcTemplate, EmbeddingModel embeddingModel) {
        return PgVectorStore.builder(pgJdbcTemplate, embeddingModel)
                // 第一次启动自动建表 + 扩展，生产建议改为手工迁移脚本
                .initializeSchema(true)
                .vectorTableName("ai_vector_store")
                .build();
    }
}
