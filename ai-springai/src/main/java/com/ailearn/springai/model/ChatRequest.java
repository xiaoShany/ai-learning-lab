package com.ailearn.springai.model;

import java.util.Map;

/**
 * 对话入参。
 */
public record ChatRequest(String message, String conversationId, Map<String, Object> extra) {

    public String conversationIdOrDefault() {
        return (conversationId == null || conversationId.isBlank()) ? "default" : conversationId;
    }
}
