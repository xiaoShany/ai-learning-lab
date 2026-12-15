package com.ailearn.springai.reflect;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * 反思模式（Reflection / Reflexion）—— Spring AI 实现。
 *
 * <pre>
 *   draft → critique ──(无问题)──→ 返回 APPROVED
 *              ↑            │
 *              │        (有问题)
 *              └── revise ←─┘        最多 MAX_ROUNDS 轮，超限返回 NEEDS_HUMAN
 * </pre>
 *
 * <p>与 ReAct 的本质区别：循环的输入不是"工具返回的事实"，而是"对上一轮产出的批评"。</p>
 *
 * <p>和另外两个模块对照着看：
 * <ul>
 *   <li>本模块用 {@code ChatClient#entity(Class)} 让模型直接返回 Java 对象；</li>
 *   <li>ai-langchain4j 用 AiServices 接口方法返回 POJO（声明式）；</li>
 *   <li>ai-langgraph4j 用状态图把这些节点编排起来（可视化、可持久化）。</li>
 * </ul>
 *
 * <p>批评通道是"规则 + 模型"双轨：规则负责确定能查出来的硬伤（篇幅、绝对化用语、
 * 未授权赔付承诺），模型负责规则写不出来的语义冲突（编造政策、答非所问）。
 * 模型批评必须附带政策原文作证据，否则丢弃 —— 这是抑制"批评者幻觉"的关键。</p>
 */
@Service
public class ReflectionService {

    private static final Logger log = LoggerFactory.getLogger(ReflectionService.class);

    /** 最多修订几轮。反思模式最大的事故是"批评→重写→再批评"无限循环，必须有硬刹车 */
    private static final int MAX_ROUNDS = 2;

    private static final List<String> BANNED_WORDS =
            List.of("保证", "绝对", "百分百", "一定能", "肯定能", "包退");

    /** 未经授权的赔付承诺，如"赔你 200 元"、"补偿 50 元" */
    private static final Pattern PROMISE_PATTERN = Pattern.compile(
            "(\\d+\\s*元[^。；\\n]{0,6}(赔付|赔偿|补偿|返还|红包))"
                    + "|((赔付|赔偿|补偿|返还)[^。；\\n]{0,6}\\d+\\s*元)");

    /**
     * 否定语境：正则分不清"承诺赔付"和"说明不能赔付"。
     * 命中赔付模式后，若<b>所在整句</b>出现下列表述，视为在拒绝而非承诺。
     */
    private static final Pattern NEGATION_PATTERN = Pattern.compile(
            "无[^，。；\\n]{0,4}依据|没有[^，。；\\n]{0,4}依据|无相关政策|需人工|转人工|不承担|不予|无法|不能"
                    + "|政策未|未规定|不涉及|驳回|不符合政策");

    /** 说明"引用了政策"的关键词 */
    private static final List<String> POLICY_HINTS =
            List.of("七天", "7天", "15天", "无理由", "运费", "签收", "工作日", "会员", "政策", "平台承担");

    private static final String DRAFT_PROMPT = """
            你是客服工单助手。依据下面的政策片段起草回复草稿：
            1. 先共情一句，再给结论和可执行的下一步；
            2. 只能引用给定政策，没有依据就写"需人工核实"；
            3. 4 行以内，不要使用"保证/绝对"这类词。
            """;

    private static final String CRITIC_PROMPT = """
            你是严格的政策合规审核员。你的唯一职责是挑问题，不要重写草稿，也不要给好评。
            对照政策原文，检查草稿是否存在：
            1) 与政策冲突，或编造了政策里没有的规则；
            2) 没有依据就下结论（政策没写却给了肯定答复）；
            3) 缺少可执行的下一步（用户看完不知道该做什么）。
            每条问题必须附上政策原文中的依据句，逐字抄录；找不到依据就不要提这条。
            完全合格时返回空的 issues 数组。
            """;

    private static final String REVISE_PROMPT = """
            你是客服工单助手。下面是上一版草稿和审核意见，请逐条修正后重写。
            要求：保留原意，只修被指出的问题，不要新增政策里没有的内容；4 行以内。
            """;

    private final ChatClient chatClient;

    public ReflectionService(@Qualifier("statelessChatClient") ChatClient statelessChatClient) {
        this.chatClient = statelessChatClient;
    }

    public ReflectionResult run(String question) {
        String policy = PolicyLibrary.search(question);
        List<String> trace = new ArrayList<>();

        String draft = draft(question, policy);
        trace.add("draft -> " + shorten(draft));

        int round = 0;
        while (true) {
            Judgement judgement = critique(draft, policy);
            String detail = judgement.problems().isEmpty()
                    ? "通过"
                    : judgement.problems().size() + " 个问题：" + String.join("；", judgement.problems());
            if (judgement.rejected() > 0) {
                detail += "（另剔除 " + judgement.rejected() + " 条无依据批评）";
            }
            trace.add("critique#" + round + " -> " + detail);

            if (judgement.problems().isEmpty()) {
                return new ReflectionResult(question, "APPROVED", round, draft, List.copyOf(trace), List.of());
            }
            if (round >= MAX_ROUNDS) {
                trace.add("已达最大修订轮数 " + MAX_ROUNDS + "，转人工");
                return new ReflectionResult(question, "NEEDS_HUMAN", round, draft,
                        List.copyOf(trace), judgement.problems());
            }
            round++;
            draft = revise(draft, policy, judgement.problems());
            trace.add("revise#" + round + " -> " + shorten(draft));
        }
    }

    // ---------------- 三个角色 ----------------

    private String draft(String question, String policy) {
        return chatClient.prompt()
                .system(DRAFT_PROMPT)
                .user(u -> u.text("【政策片段】{policy}\n【用户问题】{question}")
                        .param("policy", policy)
                        .param("question", question))
                .call()
                .content();
    }

    private String revise(String draft, String policy, List<String> problems) {
        String bullets = String.join("\n", problems.stream().map(p -> "- " + p).toList());
        return chatClient.prompt()
                .system(REVISE_PROMPT)
                .user(u -> u.text("【政策片段】{policy}\n【上一版草稿】{draft}\n【审核意见】{issues}")
                        .param("policy", policy)
                        .param("draft", draft)
                        .param("issues", bullets))
                .call()
                .content();
    }

    /**
     * 批评节点：规则通道 + 模型通道。
     * 模型通道用 {@code entity(PolicyCritique.class)} 直接拿到结构化结果，省去手写 JSON 解析。
     */
    private Judgement critique(String draft, String policy) {
        List<String> problems = new ArrayList<>(ruleCheck(draft, policy));
        int rejected = 0;

        PolicyCritique report = modelCritique(draft, policy);
        if (report != null && report.issues() != null) {
            String flatDraft = normalize(draft);
            for (PolicyCritique.PolicyIssue issue : report.issues()) {
                if (issue == null || issue.problem() == null || issue.problem().isBlank()) {
                    continue;
                }
                String evidence = issue.evidence() == null ? "" : issue.evidence();
                if (!hasPolicyEvidence(evidence, policy)) {
                    rejected++;   // 证据在政策原文里找不到 —— 批评者自己编的
                    continue;
                }
                String flatEvidence = normalize(evidence);
                if (!flatEvidence.isEmpty() && flatDraft.contains(flatEvidence)) {
                    rejected++;   // 草稿原样引用了这句，两者一致，不算问题
                    continue;
                }
                problems.add(issue.problem());
            }
        }
        return new Judgement(problems.stream().distinct().toList(), rejected);
    }

    private PolicyCritique modelCritique(String draft, String policy) {
        try {
            return chatClient.prompt()
                    .system(CRITIC_PROMPT)
                    .user(u -> u.text("【政策原文】{policy}\n【草稿】{draft}")
                            .param("policy", policy)
                            .param("draft", draft))
                    .call()
                    .entity(PolicyCritique.class);
        } catch (Exception e) {
            // 批评者掉线不能让整个流程失败：降级为"仅规则校验"
            log.warn("批评通道调用失败，本轮仅使用规则校验：{}", e.getMessage());
            return new PolicyCritique(List.of());
        }
    }

    // ---------------- 规则通道 ----------------

    private List<String> ruleCheck(String draft, String policy) {
        List<String> problems = new ArrayList<>();
        String flat = draft == null ? "" : draft.replaceAll("\\s+", " ").trim();

        if (flat.isEmpty()) {
            problems.add("草稿为空");
            return problems;
        }
        if (flat.length() > 220) {
            problems.add("篇幅 " + flat.length() + " 字，超出 4 行要求，需压缩");
        }
        for (String word : BANNED_WORDS) {
            if (flat.contains(word)) {
                problems.add("出现绝对化用语「" + word + "」，客服话术不允许");
            }
        }
        Matcher matcher = PROMISE_PATTERN.matcher(flat);
        while (matcher.find()) {
            String sentence = sentenceAround(flat, matcher.start());
            if (NEGATION_PATTERN.matcher(sentence).find()) {
                continue;   // "关于200元赔偿，政策未涵盖，需人工核实" = 拒绝赔付，不是承诺
            }
            problems.add("出现未经授权的赔付承诺「" + matcher.group() + "」，应改为按政策表述");
            break;
        }
        boolean citesPolicy = POLICY_HINTS.stream().anyMatch(flat::contains);
        boolean admitsUnknown = flat.contains("人工") || flat.contains("核实");
        if (!citesPolicy && !admitsUnknown) {
            problems.add("未体现政策依据：既没引用具体条款，也没说明需人工核实");
        }
        return problems;
    }

    /** 取出 position 所在的整句（以句号、问号、叹号、分号、换行为边界） */
    private String sentenceAround(String text, int position) {
        int start = Math.min(position, text.length());
        while (start > 0 && "。！？；\n".indexOf(text.charAt(start - 1)) < 0) {
            start--;
        }
        int end = Math.min(position, text.length());
        while (end < text.length() && "。！？；\n".indexOf(text.charAt(end)) < 0) {
            end++;
        }
        return text.substring(start, end);
    }

    /** 证据是否真的出自政策原文：整句命中，或至少有一个长度≥4 的片段能对上 */
    private boolean hasPolicyEvidence(String evidence, String policy) {
        String flatPolicy = normalize(policy);
        String flatEvidence = normalize(evidence);
        if (flatEvidence.isEmpty() || flatPolicy.isEmpty()) {
            return false;
        }
        if (flatPolicy.contains(flatEvidence)) {
            return true;
        }
        for (String part : flatEvidence.split("[，。；、：,.;:]+")) {
            if (part.length() >= 4 && flatPolicy.contains(part)) {
                return true;
            }
        }
        return false;
    }

    /** 去掉空白与引号，避免因排版差异导致子串匹配失败 */
    private String normalize(String text) {
        return text == null ? "" : text.replaceAll("[\\s「」\"']", "");
    }

    private String shorten(String text) {
        if (text == null) {
            return "";
        }
        String flat = text.replaceAll("\\s+", " ").trim();
        return flat.length() <= 100 ? flat : flat.substring(0, 100) + "...";
    }

    /** 一轮批评的结果 */
    private record Judgement(List<String> problems, int rejected) {
    }
}
