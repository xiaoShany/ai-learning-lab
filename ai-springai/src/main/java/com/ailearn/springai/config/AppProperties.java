package com.ailearn.springai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 应用级参数：人设、检索参数、Agent 步数上限。
 */
@ConfigurationProperties(prefix = "ai.app")
public record AppProperties(
        String systemPrompt,
        Integer topK,
        Double similarityThreshold,
        Integer maxAgentSteps,
        Integer chunkSize,
        Integer minChunkSizeChars) {

    public AppProperties {
        systemPrompt = (systemPrompt == null || systemPrompt.isBlank())
                ? "你是一个乐于助人的中文助理。" : systemPrompt;
        topK = (topK == null || topK <= 0) ? 5 : topK;
        similarityThreshold = (similarityThreshold == null) ? 0.5 : similarityThreshold;
        maxAgentSteps = (maxAgentSteps == null || maxAgentSteps <= 0) ? 5 : maxAgentSteps;
        // 中文知识库切块：400 token 约等于 300~450 个汉字，比整篇入库的召回准确率高很多
        chunkSize = (chunkSize == null || chunkSize <= 0) ? 400 : chunkSize;
        minChunkSizeChars = (minChunkSizeChars == null || minChunkSizeChars <= 0) ? 80 : minChunkSizeChars;
    }
}
