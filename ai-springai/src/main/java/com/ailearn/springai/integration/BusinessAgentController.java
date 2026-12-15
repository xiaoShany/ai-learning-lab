package com.ailearn.springai.integration;

import java.util.Optional;

import com.ailearn.springai.common.ApiResult;
import com.ailearn.springai.guard.InputGuard;
import com.ailearn.springai.guard.OutputGuard;
import com.ailearn.springai.model.ChatRequest;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 业务系统接入 AI 的"统一网关"示例 —— 这一层是把 AI 能力接进既有系统的关键落点。
 *
 * <p>它统一处理了：租户隔离、用户身份、输入护栏、输出脱敏、审计、成本统计。
 * 老系统（ERP/CRM/OA/工单）只要按这个契约调用，就不用各自实现一遍。
 *
 * <pre>
 * curl -X POST http://localhost:8080/api/business/agent/ask ^
 *   -H "Content-Type: application/json" ^
 *   -H "X-Tenant-Id: t1" -H "X-User-Id: u1001" ^
 *   -d "{\"message\":\"帮我看看订单SO20240101001到哪了\",\"conversationId\":\"c1\"}"
 * </pre>
 */
@RestController
@RequestMapping("/api/business")
public class BusinessAgentController {

    private final ChatClient chatClient;
    private final InputGuard inputGuard;
    private final OutputGuard outputGuard;
    private final AuditRecorder auditRecorder;

    public BusinessAgentController(@Qualifier("chatClient") ChatClient chatClient,
                                   InputGuard inputGuard,
                                   OutputGuard outputGuard,
                                   AuditRecorder auditRecorder) {
        this.chatClient = chatClient;
        this.inputGuard = inputGuard;
        this.outputGuard = outputGuard;
        this.auditRecorder = auditRecorder;
    }

    public record BusinessAnswer(String answer, String auditId, Integer totalTokens, long costMs) {
    }

    @PostMapping("/agent/ask")
    public ApiResult<BusinessAnswer> ask(@RequestHeader("X-Tenant-Id") String tenantId,
                                         @RequestHeader(value = "X-User-Id", defaultValue = "anonymous") String userId,
                                         @RequestBody ChatRequest request) {
        long start = System.currentTimeMillis();

        Optional<String> rejected = inputGuard.check(request.message());
        if (rejected.isPresent()) {
            auditRecorder.record(tenantId, userId, "blocked", request.message(), rejected.get(), 0,
                    System.currentTimeMillis() - start);
            return ApiResult.fail("请求未通过安全检查：" + rejected.get());
        }

        // 会话 ID 里带租户和用户，天然隔离；生产还要按租户做限流和配额
        String memoryId = tenantId + ":" + userId + ":" + request.conversationIdOrDefault();

        ChatResponse response = chatClient.prompt()
                .user(request.message())
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, memoryId))
                .call()
                .chatResponse();

        String rawAnswer = response.getResult().getOutput().getText();
        String safeAnswer = outputGuard.mask(rawAnswer);
        Integer tokens = response.getMetadata().getUsage() == null
                ? 0 : response.getMetadata().getUsage().getTotalTokens();
        long cost = System.currentTimeMillis() - start;

        AuditRecorder.AuditLog auditLog = auditRecorder.record(
                tenantId, userId, "chat", request.message(), safeAnswer, tokens, cost);

        return ApiResult.ok(new BusinessAnswer(safeAnswer, auditLog.auditId(), tokens, cost));
    }

    /** 审计查询：给运营/风控看的"AI 调用黑匣子" */
    @GetMapping("/audit")
    public ApiResult<?> audit(@RequestParam(defaultValue = "20") int limit) {
        return ApiResult.ok(auditRecorder.recent(limit));
    }
}
