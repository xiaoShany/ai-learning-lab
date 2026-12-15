package com.ailearn.graph.workflow;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import com.ailearn.graph.state.ConversationState;
import com.ailearn.graph.tool.Args;
import com.ailearn.graph.tool.BusinessTools;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.model.chat.ChatModel;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;
import org.springframework.stereotype.Component;

import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/**
 * ReAct 图 —— LangGraph 里最经典的一张图：
 *
 * <pre>
 *   START → agent ──(要调工具)──→ tools ──┐
 *             ↑___________________________|
 *             └──(能回答了)──→ END
 * </pre>
 *
 * <p>和"手写 for 循环"版本的区别不是能力，而是形态：
 * 循环被画成了图，每一步都落在状态里，因此可以中断、恢复、重放、加人工审核节点。
 */
@Component
public class ReActGraph {

    private static final int MAX_ITERATIONS = 5;

    private final ChatModel chatModel;
    private final BusinessTools tools;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .configure(JsonParser.Feature.ALLOW_UNQUOTED_CONTROL_CHARS, true)
            .configure(JsonParser.Feature.ALLOW_SINGLE_QUOTES, true)
            .configure(JsonParser.Feature.ALLOW_COMMENTS, true);
    private final CompiledGraph<ConversationState> graph;

    public ReActGraph(ChatModel chatModel, BusinessTools tools) throws GraphStateException {
        this.chatModel = chatModel;
        this.tools = tools;
        this.graph = new StateGraph<>(ConversationState::new)
                .addNode("agent", node_async(this::agentNode))
                .addNode("tools", node_async(this::toolsNode))
                .addEdge(StateGraph.START, "agent")
                .addConditionalEdges("agent",
                        edge_async(this::routeAfterAgent),
                        Map.of("tools", "tools", "end", StateGraph.END))
                .addEdge("tools", "agent")
                .compile();
    }

    public Map<String, Object> run(String question) {
        Map<String, Object> input = new HashMap<>();
        input.put("question", question);
        input.put("trace", new ArrayList<String>());
        input.put("observations", "");
        input.put("iterations", 0);
        input.put("final_answer", "");
        input.put("pending_action", "");
        input.put("answer", "");
        return graph.invoke(input).map(ConversationState::data).orElse(Map.of("answer", "图执行失败"));
    }

    // ---------------- 节点 ----------------

    private Map<String, Object> agentNode(ConversationState state) {
        String question = state.question().orElse("");
        String observations = String.valueOf(state.data().getOrDefault("observations", "（暂无）"));
        int iterations = ((Number) state.data().getOrDefault("iterations", 0)).intValue() + 1;

        String raw = chatModel.chat("""
                你是一个会用工具解决问题的客服 Agent。
                可用工具：
                - query_order(orderNo) 查询订单状态
                - search_policy(question) 检索退换货/运费/配送政策
                - apply_refund(orderNo, amount, reason) 提交退款（写操作，需用户确认）

                已知观察结果：
                %s

                用户问题：%s

                只输出一个 JSON 对象，不要加 ``` 或解释：
                需要工具 -> {"thought":"推理","action":"query_order","action_input":{"orderNo":"SO20240101001"}}
                可以回答 -> {"thought":"推理","final_answer":"给用户的完整回答"}
                """.formatted(observations, question));

        Map<String, Object> update = new HashMap<>(state.appendTrace("agent#" + iterations + " 输出: " + Args.shorten(raw)));
        update.put("iterations", iterations);

        Decision decision = parse(raw);
        if (decision == null) {
            String recovered = recoverFinalAnswer(raw);
            if (recovered != null) {
                update.put("final_answer", recovered);
                update.put("answer", recovered);
                return update;
            }
            update.put("final_answer", "抱歉，我暂时无法处理这个问题，已转人工。");
            update.put("answer", "抱歉，我暂时无法处理这个问题，已转人工。");
            return update;
        }
        if (decision.finalAnswer() != null && !decision.finalAnswer().isBlank()) {
            update.put("final_answer", decision.finalAnswer());
            update.put("answer", decision.finalAnswer());
        } else {
            update.put("pending_action", decision.action() == null ? "" : decision.action());
            update.put("pending_input", decision.actionInput());
        }
        return update;
    }

    private Map<String, Object> toolsNode(ConversationState state) {
        String action = String.valueOf(state.data().getOrDefault("pending_action", ""));
        Map<String, Object> input = Args.map(state.data().get("pending_input"));

        String observation = switch (action) {
            case "query_order" -> tools.queryOrder(Args.str(input, "orderNo"));
            case "search_policy" -> tools.searchPolicy(Args.str(input, "question"));
            case "apply_refund" -> tools.applyRefund(Args.str(input, "orderNo"),
                    Args.num(input, "amount"), Args.str(input, "reason"));
            default -> "未知工具: " + action;
        };

        String history = String.valueOf(state.data().getOrDefault("observations", ""));
        String merged = (history.isBlank() ? "" : history + "\n") + action + " => " + observation;

        Map<String, Object> update = new HashMap<>(state.appendTrace("tool " + action + " => " + Args.shorten(observation)));
        update.put("observations", merged);
        update.put("pending_action", "");
        update.put("pending_input", Map.of());
        return update;
    }

    // ---------------- 条件边 ----------------

    private String routeAfterAgent(ConversationState state) {
        String finalAnswer = String.valueOf(state.data().getOrDefault("final_answer", ""));
        String pendingAction = String.valueOf(state.data().getOrDefault("pending_action", ""));
        int iterations = ((Number) state.data().getOrDefault("iterations", 0)).intValue();

        if (!finalAnswer.isBlank()) {
            return "end";
        }
        if (pendingAction.isBlank() || iterations >= MAX_ITERATIONS) {
            return "end";
        }
        return "tools";
    }

    private Decision parse(String raw) {
        if (raw == null) {
            return null;
        }
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(raw.substring(start, end + 1));
            JsonNode actionNode = node.get("action");
            JsonNode finalNode = node.get("final_answer");
            JsonNode thoughtNode = node.get("thought");
            JsonNode inputNode = node.has("action_input") ? node.get("action_input") : null;
            return new Decision(
                    thoughtNode == null ? "" : thoughtNode.asText(),
                    actionNode == null ? null : actionNode.asText(),
                    inputNode == null ? Map.of() : objectMapper.convertValue(inputNode,
                            new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {
                            }),
                    finalNode == null ? null : finalNode.asText());
        } catch (Exception e) {
            return null;
        }
    }

    private record Decision(String thought, String action, Map<String, Object> actionInput, String finalAnswer) {
    }

    private static final java.util.regex.Pattern FINAL_ANSWER = java.util.regex.Pattern.compile(
            "\"final_answer\"\\s*:\\s*\"([\\s\\S]*?)\"\\s*[,}]");

    /** JSON 解析失败时的兜底：正则抓 final_answer，或直接用纯文本答案 */
    private String recoverFinalAnswer(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        java.util.regex.Matcher matcher = FINAL_ANSWER.matcher(raw);
        if (matcher.find()) {
            return matcher.group(1).replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\");
        }
        String cleaned = raw.replace("```json", "").replace("```", "").trim();
        if (!cleaned.contains("{") && !cleaned.isBlank()) {
            return cleaned;
        }
        return null;
    }
}
