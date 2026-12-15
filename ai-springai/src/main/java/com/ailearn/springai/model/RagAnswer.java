package com.ailearn.springai.model;

import java.util.List;

/**
 * RAG 回答 + 引用来源。业务上必须能回答"这句话是哪份文档说的"。
 */
public record RagAnswer(String answer, List<Source> sources) {

    public record Source(String title, String snippet, Double score, String tenantId) {
    }
}
