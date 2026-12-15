package com.ailearn.graph.workflow;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
 * 业务工作流图（分类 → 分支 → 起草 → 审核）：
 *
 * <pre>
 *   START → classify ──(投诉)──→ escalate → END
 *                    └─(其他)──→ draft → review → END
 * </pre>
 *
 * <p>这就是"AI 工作流"最真实的样子：大部分逻辑是业务规则，
 * 模型只在"分类"和"起草"两个点上干活，风险可控、成本可控、可解释。
 */
@Component
public class ReviewWorkflowGraph {

    private final ChatModel chatModel;
    private final BusinessTools tools;
    private final CompiledGraph<ConversationState> graph;

    public ReviewWorkflowGraph(ChatModel chatModel, BusinessTools tools) throws GraphStateException {
        this.chatModel = chatModel;
        this.tools = tools;
        this.graph = new StateGraph<>(ConversationState::new)
                .addNode("classify", node_async(this::classifyNode))
                .addNode("escalate", node_async(this::escalateNode))
                .addNode("draft", node_async(this::draftNode))
                .addNode("review", node_async(this::reviewNode))
                .addEdge(StateGraph.START, "classify")
                .addConditionalEdges("classify", edge_async(this::routeAfterClassify),
                        Map.of("escalate", "escalate", "draft", "draft"))
                .addEdge("escalate", StateGraph.END)
                .addEdge("draft", "review")
                .addEdge("review", StateGraph.END)
                .compile();
    }

    public Map<String, Object> run(String question) {
        Map<String, Object> input = new HashMap<>();
        input.put("question", question);
        input.put("trace", new ArrayList<String>());
        input.put("category", "");
        input.put("status", "");
        input.put("answer", "");
        return graph.invoke(input).map(ConversationState::data).orElse(Map.of("answer", "图执行失败"));
    }

    private Map<String, Object> classifyNode(ConversationState state) {
        String question = state.question().orElse("");
        String raw = chatModel.chat("""
                你是工单分类器。只能从 [退款申请, 物流问题, 投诉, 其他] 中选一个，只输出这个词。
                用户问题：%s
                """.formatted(question));

        String category = normalize(raw, question);
        Map<String, Object> update = new HashMap<>(state.appendTrace("classify -> " + category));
        update.put("category", category);
        return update;
    }

    private Map<String, Object> escalateNode(ConversationState state) {
        Map<String, Object> update = new HashMap<>(state.appendTrace("escalate -> 客诉专员介入"));
        update.put("status", "ESCALATED");
        update.put("answer", "已识别为投诉，已升级至客诉专员，2 小时内电话联系您，工单已留痕。");
        return update;
    }

    private Map<String, Object> draftNode(ConversationState state) {
        String question = state.question().orElse("");
        String policy = tools.searchPolicy(question);
        String draft = chatModel.chat("""
                你是客服工单助手。依据政策片段起草回复草稿：
                1. 先共情一句，再给结论和处理步骤；
                2. 只能引用给定政策，没有依据写"需人工核实"；
                3. 4 行以内。
                政策片段：%s
                用户问题：%s
                """.formatted(policy, question));

        Map<String, Object> update = new HashMap<>(state.appendTrace("draft -> 草稿已生成"));
        update.put("answer", draft);
        update.put("status", "DRAFT");
        return update;
    }

    private Map<String, Object> reviewNode(ConversationState state) {
        Map<String, Object> update = new HashMap<>(state.appendTrace("review -> 等待人工审核（HITL）"));
        update.put("status", "PENDING_REVIEW");
        return update;
    }

    private String routeAfterClassify(ConversationState state) {
        String category = String.valueOf(state.data().getOrDefault("category", ""));
        return "投诉".equals(category) ? "escalate" : "draft";
    }

    private String normalize(String raw, String question) {
        List<String> categories = List.of("退款申请", "物流问题", "投诉", "其他");
        if (raw != null) {
            for (String category : categories) {
                if (raw.contains(category)) {
                    return category;
                }
            }
        }
        if (question.contains("投诉") || question.contains("曝光") || question.contains("垃圾")) {
            return "投诉";
        }
        if (question.contains("退款") || question.contains("退货")) {
            return "退款申请";
        }
        if (question.contains("物流") || question.contains("发货") || question.contains("快递")) {
            return "物流问题";
        }
        return "其他";
    }
}
