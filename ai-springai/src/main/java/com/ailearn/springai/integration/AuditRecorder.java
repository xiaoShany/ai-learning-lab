package com.ailearn.springai.integration;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedDeque;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 调用审计。企业落地 AI 的第一条硬要求：谁、在什么场景、问了什么、模型答了什么、花了多少钱。
 *
 * <p>这里用内存 Deque 演示，生产替换为：审计表（异步落库）+ 消息队列 + 日志平台，
 * 并对 question/answer 做脱敏后存储，保留 traceId 用于串联全链路。
 */
@Component
public class AuditRecorder {

    private static final Logger log = LoggerFactory.getLogger(AuditRecorder.class);
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int MAX_KEEP = 200;

    private final ConcurrentLinkedDeque<AuditLog> logs = new ConcurrentLinkedDeque<>();
    private final String model;

    public AuditRecorder(@Value("${spring.ai.openai.chat.options.model:unknown}") String model) {
        this.model = model;
    }

    public record AuditLog(String auditId, String tenantId, String userId, String scene,
                           String question, String answer, Integer totalTokens,
                           long costMs, String model, String createdAt) {
    }

    public AuditLog record(String tenantId, String userId, String scene,
                           String question, String answer, Integer totalTokens, long costMs) {
        AuditLog auditLog = new AuditLog(
                UUID.randomUUID().toString().substring(0, 8),
                tenantId, userId, scene,
                truncate(question, 500), truncate(answer, 1000),
                totalTokens, costMs, model,
                LocalDateTime.now().format(FMT));
        if (logs.size() > MAX_KEEP) {
            logs.pollLast();
        }
        logs.addFirst(auditLog);
        log.info("[AUDIT] tenant={} user={} scene={} tokens={} cost={}ms auditId={}",
                tenantId, userId, scene, totalTokens, costMs, auditLog.auditId());
        return auditLog;
    }

    public List<AuditLog> recent(int limit) {
        List<AuditLog> result = new ArrayList<>();
        for (AuditLog auditLog : logs) {
            if (result.size() >= limit) {
                break;
            }
            result.add(auditLog);
        }
        return result;
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
