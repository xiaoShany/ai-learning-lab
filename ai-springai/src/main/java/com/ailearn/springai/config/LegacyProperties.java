package com.ailearn.springai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 既有业务系统（老系统）接入参数。
 */
@ConfigurationProperties(prefix = "ai.legacy")
public record LegacyProperties(String baseUrl, Boolean mock, Integer timeoutSeconds) {

    public LegacyProperties {
        baseUrl = (baseUrl == null || baseUrl.isBlank()) ? "http://localhost:8090/legacy" : baseUrl;
        mock = (mock == null) ? Boolean.TRUE : mock;
        timeoutSeconds = (timeoutSeconds == null) ? 3 : timeoutSeconds;
    }
}
