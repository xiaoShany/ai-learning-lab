package com.ailearn.graph.workflow;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.ailearn.graph.state.ConversationState;
import com.ailearn.graph.tool.Args;
import com.ailearn.graph.tool.BusinessTools;
import dev.langchain4j.model.chat.ChatModel;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;
import org.springframework.stereotype.Component;

import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/**
 * 反思（Reflection / Reflexion）图 —— 与 {@link ReActGraph} 正好互为对照：
 *
 * <pre>
 *   START → draft → critique ──(无问题)──→ END
 *                      ↑              │
 *                      │          (有问题)
 *                      └──── revise ←─┘
 * </pre>
 *
 * <p>两者的本质差别在"循环的输入从哪来"：
 * <ul>
 *   <li>ReAct：下一轮依赖<b>外部工具返回的事实</b>（Observation），是"继续收集信息"；</li>
 *   <li>反思：下一轮依赖<b>对上一轮产出的批评</b>（Critique），是"否定并重写"。</li>
 * </ul>
 *
 * <p>critique 节点刻意做成"规则校验 + 模型审核"双通道：
 * 规则通道给出确定、可执行的缺陷（模型自我批评常流于"已经很好了"），
 * 模型通道负责规则写不出来的语义冲突（编造了政策里没有的规则）。
 *
 * <p>上限保护：最多修订 {@link #MAX_ROUNDS} 轮。反思模式最大的生产事故是
 * "批评 → 重写 → 再批评"无限循环，token 直接烧穿，必须有硬性刹车。
 */
@Component
public class ReflectionGraph {

    /** 最多允许修订几轮，超过就交人工 */
    private static final int MAX_ROUNDS = 2;

    /** 客服话术禁用的绝对化用词 */
    private static final List<String> BANNED_WORDS = List.of("保证", "绝对", "百分百", "一定能", "肯定能", "包退");

    /** 未经授权的赔付承诺，如"赔你 200 元"、"补偿 50 元" */
    private static final Pattern PROMISE_PATTERN =
            Pattern.compile("(\\d+\\s*元[^。；\\n]{0,6}(赔付|赔偿|补偿|返还|红包))|((赔付|赔偿|补偿|返还)[^。；\\n]{0,6}\\d+\\s*元)");

    /** 说明"引用了政策"的关键词 */
    private static final List<String> POLICY_HINTS =
            List.of("七天", "7天", "15天", "无理由", "运费", "签收", "工作日", "会员", "政策", "平台承担");

    /**
     * 否定语境：正则只能判断"金额"和"赔付"是否共现，分不清"承诺赔付"和"说明不能赔付"。
     * 命中赔付模式后，若<b>所在整句</b>出现下列说法，视为在拒绝而非承诺。
     * 用整句而不是固定字数窗口，是因为"无相关依据"这类表述会落在窗口之外。
     */
    private static final Pattern NEGATION_PATTERN = Pattern.compile(
            "无[^，。；\\n]{0,4}依据|没有[^，。；\\n]{0,4}依据|无相关政策|需人工|转人工|不承担|不予|无法|不能"
                    + "|政策未|未规定|不涉及|驳回|不符合政策");

    /** 批评与证据的分隔符 */
    private static final String EVIDENCE_SEP = "|||";

    private final ChatModel chatModel;
    private final BusinessTools tools;
    private final CompiledGraph<ConversationState> graph;

    public ReflectionGraph(ChatModel chatModel, BusinessTools tools) throws GraphStateException {
        this.chatModel = chatModel;
        this.tools = tools;
        this.graph = new StateGraph<>(ConversationState::new)
                .addNode("draft", node_async(this::draftNode))
                .addNode("critique", node_async(this::critiqueNode))
                .addNode("revise", node_async(this::reviseNode))
                .addEdge(StateGraph.START, "draft")
                .addEdge("draft", "critique")
                .addConditionalEdges("critique", edge_async(this::routeAfterCritique),
                        Map.of("revise", "revise", "end", StateGraph.END))
                .addEdge("revise", "critique")
                .compile();
    }

    public Map<String, Object> run(String question) {
        Map<String, Object> input = new HashMap<>();
        input.put("question", question);
        input.put("trace", new ArrayList<String>());
        input.put("policy", "");
        input.put("draft", "");
        input.put("problems", new ArrayList<String>());
        input.put("round", 0);
        input.put("need_revision", false);
        input.put("status", "");
        input.put("answer", "");
        return graph.invoke(input).map(ConversationState::data).orElse(Map.of("answer", "图执行失败"));
    }

    // ---------------- 节点 ----------------

    /** 第 1 步：起草。和 ReAct 的第一轮不同，这里不查实时数据，只依据政策写作 */
    private Map<String, Object> draftNode(ConversationState state) {
        String question = state.question().orElse("");
        String policy = tools.searchPolicy(question);

        String draft = chatModel.chat("""
                你是客服工单助手。依据下面的政策片段起草回复草稿：
                1. 先共情一句，再给结论和可执行的下一步；
                2. 只能引用给定政策，没有依据就写"需人工核实"；
                3. 4 行以内，不要使用"保证/绝对"这类词。
                【政策片段】%s
                【用户问题】%s
                """.formatted(policy, question));

        Map<String, Object> update = new HashMap<>(state.appendTrace("draft -> " + Args.shorten(draft)));
        update.put("policy", policy);
        update.put("draft", draft);
        update.put("round", 0);
        update.put("status", "DRAFT");
        return update;
    }

    /**
     * 第 2 步：批评。这是反思模式的核心节点，也是它和 ReAct 最大的区别。
     * 输出一份"缺陷清单"，而不是一个新的答案。
     */
    private Map<String, Object> critiqueNode(ConversationState state) {
        String draft = String.valueOf(state.data().getOrDefault("draft", ""));
        String policy = String.valueOf(state.data().getOrDefault("policy", ""));
        int round = ((Number) state.data().getOrDefault("round", 0)).intValue();

        Critique critique = modelCritique(draft, policy);
        List<String> problems = new ArrayList<>(ruleCheck(draft, policy));
        problems.addAll(critique.problems());
        List<String> merged = problems.stream().distinct().toList();

        boolean passed = merged.isEmpty();
        String status;
        if (passed) {
            status = "APPROVED";
        } else if (round >= MAX_ROUNDS) {
            status = "NEEDS_HUMAN";   // 改不动了，交人工，不再空转
        } else {
            status = "REVISE";
        }

        String detail = passed ? "通过" : merged.size() + " 个问题：" + String.join("；", merged);
        if (critique.rejected() > 0) {
            detail += "（另剔除 " + critique.rejected() + " 条无依据批评）";
        }

        Map<String, Object> update = new HashMap<>(state.appendTrace("critique#" + round + " -> " + detail));
        update.put("problems", merged);
        update.put("need_revision", !passed);
        update.put("status", status);
        update.put("answer", draft);   // 始终暴露最新草稿，由 status 说明可信度
        return update;
    }

    /** 第 3 步：按缺陷清单重写。注意输入是"草稿 + 清单"，不是"重新答一遍" */
    private Map<String, Object> reviseNode(ConversationState state) {
        @SuppressWarnings("unchecked")
        List<String> problems = (List<String>) state.data().getOrDefault("problems", List.of());
        String draft = String.valueOf(state.data().getOrDefault("draft", ""));
        String policy = String.valueOf(state.data().getOrDefault("policy", ""));
        int round = ((Number) state.data().getOrDefault("round", 0)).intValue() + 1;

        String bullets = problems.stream().map(p -> "- " + p).collect(Collectors.joining("\n"));
        String revised = chatModel.chat("""
                你是客服工单助手。下面是上一版草稿和审核意见，请逐条修正后重写。
                要求：保留原意，只修被指出的问题，不要新增政策里没有的内容；4 行以内。
                【政策片段】%s
                【上一版草稿】%s
                【审核意见】%s
                """.formatted(policy, draft, bullets));

        Map<String, Object> update = new HashMap<>(state.appendTrace("revise#" + round + " -> " + Args.shorten(revised)));
        update.put("draft", revised);
        update.put("round", round);
        update.put("need_revision", false);
        update.put("status", "REVISED");
        return update;
    }

    // ---------------- 条件边 ----------------

    private String routeAfterCritique(ConversationState state) {
        boolean needRevision = Boolean.TRUE.equals(state.data().get("need_revision"));
        int round = ((Number) state.data().getOrDefault("round", 0)).intValue();
        if (!needRevision || round >= MAX_ROUNDS) {
            return "end";
        }
        return "revise";
    }

    // ---------------- 批评的两个通道 ----------------

    /** 确定性规则：便宜、稳定、可解释，能覆盖大部分硬性问题 */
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
                continue;   // "关于200元赔偿，当前政策片段无相关依据，需人工核实" = 拒绝赔付，不是承诺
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

    /**
     * 语义通道：规则写不出来的问题（编造政策、答非所问）交给另一个角色去挑。
     *
     * <p>核心约束是<b>必须给证据</b>：每条批评都要附一句政策原文。以下三种批评一律丢弃：
     * 没给证据、证据在政策里查无实据（批评者幻觉）、证据与草稿表述完全一致（草稿是忠实引用）。
     * 这是抑制"批评者比作者更可靠"这一错误假设最有效的手段。
     */
    private Critique modelCritique(String draft, String policy) {
        String raw = chatModel.chat("""
                你是严格的政策合规审核员。你的唯一职责是挑问题，不要重写草稿，也不要给好评。
                对照政策原文，检查草稿是否存在：
                1) 与政策冲突，或编造了政策里没有的规则；
                2) 没有依据就下结论（政策没写却给了肯定答复）；
                3) 缺少可执行的下一步（用户看完不知道该做什么）。
                输出格式：每条问题一行，形如
                - 问题描述 ||| 政策原文中的依据句
                依据句必须逐字抄自政策原文；找不到可引用的依据就不要提这条。
                最多 3 条。完全合格只输出 PASS。
                【政策原文】%s
                【草稿】%s
                """.formatted(policy, draft));

        if (raw == null || raw.isBlank()) {
            return new Critique(List.of(), 0);
        }
        String trimmed = raw.trim();
        String upper = trimmed.toUpperCase(Locale.ROOT);
        if (upper.startsWith("PASS") || trimmed.equals("通过") || trimmed.equals("合格")) {
            return new Critique(List.of(), 0);
        }

        String flatDraft = normalize(draft);
        List<String> kept = new ArrayList<>();
        int rejected = 0;
        for (String line : trimmed.split("\\R")) {
            String text = line.trim();
            if (text.isBlank()) {
                continue;
            }
            if (text.startsWith("-")) {
                text = text.substring(1).trim();
            }
            int sep = text.indexOf(EVIDENCE_SEP);
            if (sep < 0) {
                rejected++;      // 没给证据
                continue;
            }
            String problem = text.substring(0, sep).trim();
            String evidence = text.substring(sep + EVIDENCE_SEP.length()).trim();
            if (problem.isBlank() || !hasPolicyEvidence(evidence, policy)) {
                rejected++;      // 证据在政策原文里找不到 —— 批评者自己编的
                continue;
            }
            String flatEvidence = normalize(evidence);
            if (!flatEvidence.isEmpty() && flatDraft.contains(flatEvidence)) {
                rejected++;      // 草稿原样引用了这句，说明二者一致，不算问题
                continue;
            }
            kept.add(problem);
            if (kept.size() >= 3) {
                break;
            }
        }
        return new Critique(kept, rejected);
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

    /** 一轮批评的结果：保留的问题清单 + 被剔除的无依据条数 */
    private record Critique(List<String> problems, int rejected) {
    }
}
