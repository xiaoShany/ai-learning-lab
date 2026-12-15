package com.ailearn.springai.workflow;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import com.ailearn.springai.rag.RagService;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * 工单处理工作流 —— 用 Java 代码显式编排，不依赖图框架。
 *
 * <p>流程：分类 → 检索 → 生成草稿 → 人工审核（HITL）→ 结案。
 * 这是最容易落地、也最容易排查的一类"AI 工作流"：
 * 每一步都是普通方法，能打断点、能重试、能加超时、能灰度。
 *
 * <p>当分支和循环多到画不清时，再换成 LangGraph4j 的状态图（见 ai-langgraph4j 模块）。
 */
@Service
public class WorkflowService {

    /** 工作流状态机 */
    public enum Status {
        PENDING_REVIEW, APPROVED, REJECTED, ESCALATED
    }

    public record Ticket(String ticketId, String question, String category, String draftAnswer,
                         Status status, List<String> trace) {
    }

    private static final List<String> CATEGORIES = List.of("退款申请", "物流问题", "售后咨询", "投诉", "其他");

    private final ChatClient statelessChatClient;
    private final RagService ragService;
    private final Map<String, Ticket> store = new ConcurrentHashMap<>();
    private final AtomicLong seq = new AtomicLong(1);

    public WorkflowService(@Qualifier("statelessChatClient") ChatClient statelessChatClient, RagService ragService) {
        this.statelessChatClient = statelessChatClient;
        this.ragService = ragService;
    }

    public Ticket start(String question) {
        String ticketId = "T" + System.currentTimeMillis() % 100000 + seq.getAndIncrement();
        List<String> trace = new ArrayList<>();

        // 第 1 步：分类（结构化输出的一种轻量用法：让模型只能在枚举里选）
        String category = classify(question);
        trace.add("step1 分类结果: " + category);

        // 第 2 步：投诉属于高风险，直接升级人工，不生成话术
        if ("投诉".equals(category)) {
            trace.add("step2 命中高风险分支 -> 升级人工");
            Ticket ticket = new Ticket(ticketId, question, category, "已升级至客诉专员，2 小时内联系用户。",
                    Status.ESCALATED, trace);
            store.put(ticketId, ticket);
            return ticket;
        }

        // 第 3 步：检索知识库（退款/物流/售后都需要政策依据）
        String context = ragService.retrieveContext(question, "t1");
        trace.add("step3 检索到知识片段 " + (context.isBlank() ? 0 : context.split("【").length - 1) + " 条");

        // 第 4 步：生成回复草稿（约束只能用检索到的政策）
        String draft = statelessChatClient.prompt()
                .system("""
                        你是客服工单助手。根据【政策资料】起草回复草稿，要求：
                        1. 先共情一句，再给结论和处理步骤；
                        2. 只能引用资料里的政策，没有依据就写"需人工核实"；
                        3. 涉及退款的，必须写清退款金额和到账时效。
                        """)
                .user("【政策资料】\n" + context + "\n\n【用户问题】\n" + question)
                .call()
                .content();
        trace.add("step4 已生成草稿，等待人工审核");

        // 第 5 步：进入人工审核（HITL），不自动发给用户
        Ticket ticket = new Ticket(ticketId, question, category, draft, Status.PENDING_REVIEW, trace);
        store.put(ticketId, ticket);
        return ticket;
    }

    public Ticket review(String ticketId, boolean approved, String reviewer, String comment) {
        Ticket ticket = store.get(ticketId);
        if (ticket == null) {
            throw new IllegalArgumentException("工单不存在: " + ticketId);
        }
        List<String> trace = new ArrayList<>(ticket.trace());
        trace.add("step5 审核人 " + reviewer + (approved ? " 通过" : " 驳回") + (comment == null ? "" : "，意见: " + comment));
        Status status = approved ? Status.APPROVED : Status.REJECTED;
        Ticket updated = new Ticket(ticket.ticketId(), ticket.question(), ticket.category(),
                ticket.draftAnswer(), status, trace);
        store.put(ticketId, updated);
        // 真实项目：这里调用老系统接口回写工单状态、给用户发消息，并写审计表
        return updated;
    }

    public Ticket get(String ticketId) {
        Ticket ticket = store.get(ticketId);
        if (ticket == null) {
            throw new IllegalArgumentException("工单不存在: " + ticketId);
        }
        return ticket;
    }

    private String classify(String question) {
        String raw = statelessChatClient.prompt()
                .system("你是工单分类器。只能从 " + CATEGORIES + " 中选一个，只输出这个词，不要标点和解释。")
                .user(question)
                .call()
                .content();
        if (raw == null) {
            return "其他";
        }
        String cleaned = raw.replaceAll("[\\p{Punct}\\s]", "");
        for (String category : CATEGORIES) {
            if (cleaned.contains(category)) {
                return category;
            }
        }
        // 模型没按格式输出时的兜底：关键词粗判
        String lower = question.toLowerCase(Locale.ROOT);
        if (lower.contains("退款") || lower.contains("退货")) {
            return "退款申请";
        }
        if (lower.contains("物流") || lower.contains("发货") || lower.contains("快递")) {
            return "物流问题";
        }
        return "其他";
    }
}
