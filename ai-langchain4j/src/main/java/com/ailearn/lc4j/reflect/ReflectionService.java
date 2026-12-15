package com.ailearn.lc4j.reflect;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 反思模式（Reflection / Reflexion）—— LangChain4j 实现。
 *
 * <pre>
 *   draft → critique ──(无问题)──→ APPROVED
 *              ↑            │
 *              │        (有问题)
 *              └── revise ←─┘        最多 MAX_ROUNDS 轮，超限 NEEDS_HUMAN
 * </pre>
 *
 * <p>三个模块的差异只在"怎么调模型"，控制流是完全一样的：
 * <ul>
 *   <li>本模块：AiServices 接口，{@code assistant.critique(...)} 直接返回 POJO；</li>
 *   <li>ai-springai：ChatClient + {@code .entity(...)}；</li>
 *   <li>ai-langgraph4j：把三个节点画进状态图，条件边决定是否回环。</li>
 * </ul>
 *
 * <p>批评通道同样是"规则 + 模型"双轨，模型批评必须给出政策原文作证据，否则丢弃。</p>
 */
@Service
public class ReflectionService {

    private static final Logger log = LoggerFactory.getLogger(ReflectionService.class);

    /** 最多修订几轮，防止"批评→重写→再批评"无限循环烧 token */
    private static final int MAX_ROUNDS = 2;

    private static final List<String> BANNED_WORDS =
            List.of("保证", "绝对", "百分百", "一定能", "肯定能", "包退");

    private static final Pattern PROMISE_PATTERN = Pattern.compile(
            "(\\d+\\s*元[^。；\\n]{0,6}(赔付|赔偿|补偿|返还|红包))"
                    + "|((赔付|赔偿|补偿|返还)[^。；\\n]{0,6}\\d+\\s*元)");

    /** 否定语境：区分"承诺赔付"与"说明不能赔付" */
    private static final Pattern NEGATION_PATTERN = Pattern.compile(
            "无[^，。；\\n]{0,4}依据|没有[^，。；\\n]{0,4}依据|无相关政策|需人工|转人工|不承担|不予|无法|不能"
                    + "|政策未|未规定|不涉及|驳回|不符合政策");

    private static final List<String> POLICY_HINTS =
            List.of("七天", "7天", "15天", "无理由", "运费", "签收", "工作日", "会员", "政策", "平台承担");

    private final ReflectAssistant assistant;

    public ReflectionService(ReflectAssistant assistant) {
        this.assistant = assistant;
    }

    public ReflectionResult run(String question) {
        String policy = PolicyLibrary.search(question);
        List<String> trace = new ArrayList<>();

        String draft = assistant.draft("【政策片段】" + policy + "\n【用户问题】" + question);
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
            String bullets = String.join("\n", judgement.problems().stream().map(p -> "- " + p).toList());
            draft = assistant.revise("【政策片段】" + policy + "\n【上一版草稿】" + draft
                    + "\n【审核意见】\n" + bullets);
            trace.add("revise#" + round + " -> " + shorten(draft));
        }
    }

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
                    rejected++;   // 政策原文里找不到依据 —— 批评者幻觉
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
            PolicyCritique report = assistant.critique("【政策原文】" + policy + "\n【草稿】" + draft);
            return report == null ? new PolicyCritique(List.of()) : report;
        } catch (Exception e) {
            // 结构化输出解析失败不能让整个流程失败：降级为"仅规则校验"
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

    private record Judgement(List<String> problems, int rejected) {
    }
}
