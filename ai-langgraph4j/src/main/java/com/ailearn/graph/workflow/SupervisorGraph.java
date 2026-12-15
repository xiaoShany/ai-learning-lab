package com.ailearn.graph.workflow;

import java.util.ArrayList;
import java.util.HashMap;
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
 * Supervisor 多智能体图：
 *
 * <pre>
 *   START → supervisor ──→ order_worker ──┐
 *               ↑                          │
 *               ├──────→ kb_worker ────────┤
 *               └──────(已汇总)→ END        │
 * </pre>
 *
 * <p>与 ai-springai 里的 MultiAgentTeam 是同一套设计，区别是这里把它画成了图：
 * 调度逻辑、专家节点、终止条件都成为可观测的节点和边。
 */
@Component
public class SupervisorGraph {

    private final ChatModel chatModel;
    private final BusinessTools tools;
    private final CompiledGraph<ConversationState> graph;

    public SupervisorGraph(ChatModel chatModel, BusinessTools tools) throws GraphStateException {
        this.chatModel = chatModel;
        this.tools = tools;
        this.graph = new StateGraph<>(ConversationState::new)
                .addNode("supervisor", node_async(this::supervisorNode))
                .addNode("order_worker", node_async(this::orderWorkerNode))
                .addNode("kb_worker", node_async(this::kbWorkerNode))
                .addEdge(StateGraph.START, "supervisor")
                .addConditionalEdges("supervisor", edge_async(this::route),
                        Map.of("order_worker", "order_worker",
                                "kb_worker", "kb_worker",
                                "end", StateGraph.END))
                .addEdge("order_worker", "supervisor")
                .addEdge("kb_worker", "supervisor")
                .compile();
    }

    public Map<String, Object> run(String question) {
        Map<String, Object> input = new HashMap<>();
        input.put("question", question);
        input.put("trace", new ArrayList<String>());
        input.put("answer", "");
        input.put("last_worker", "");
        input.put("next_worker", "");
        return graph.invoke(input).map(ConversationState::data).orElse(Map.of("answer", "图执行失败"));
    }

    private Map<String, Object> supervisorNode(ConversationState state) {
        String question = state.question().orElse("");
        String lastWorker = String.valueOf(state.data().getOrDefault("last_worker", ""));
        Map<String, Object> update = new HashMap<>(state.appendTrace("supervisor 收到任务: " + Args.shorten(question)));

        // 已经有一个专家给出答案 -> 汇总收尾（演示用：一轮即收敛，避免无限循环烧钱）
        if (!lastWorker.isBlank()) {
            update.put("next_worker", "end");
            update.put("trace", append(state, "supervisor 汇总自 " + lastWorker + "，结束"));
            return update;
        }

        String raw = chatModel.chat("""
                你是多智能体调度员，只负责选人，不回答问题。
                成员：
                - order_worker：订单状态、物流、退款（有订单工具）
                - kb_worker：退换货政策、运费、配送时效（有知识库）
                只输出一个成员名。
                用户问题：%s
                """.formatted(question));

        String worker = raw != null && raw.toLowerCase().contains("order") ? "order_worker" : "kb_worker";
        update.put("next_worker", worker);
        update.put("trace", append(state, "supervisor 路由到 " + worker));
        return update;
    }

    private Map<String, Object> orderWorkerNode(ConversationState state) {
        String question = state.question().orElse("");
        String orderNo = tools.extractOrderNo(question);
        String observation = orderNo == null
                ? "用户没有提供订单号，需要先索取订单号"
                : tools.queryOrder(orderNo);

        String answer = chatModel.chat("""
                你是订单专家。根据工具结果回答，不要编造。
                工具结果：%s
                用户问题：%s
                回答 3 行以内。
                """.formatted(observation, question));

        Map<String, Object> update = new HashMap<>(state.appendTrace("order_worker 完成，工具结果: " + Args.shorten(observation)));
        update.put("answer", answer);
        update.put("last_worker", "order_worker");
        return update;
    }

    private Map<String, Object> kbWorkerNode(ConversationState state) {
        String question = state.question().orElse("");
        String policy = tools.searchPolicy(question);
        String answer = chatModel.chat("""
                你是政策专家。只能依据政策片段回答，没有依据就说需要人工核实。
                政策片段：%s
                用户问题：%s
                回答 3 行以内。
                """.formatted(policy, question));

        Map<String, Object> update = new HashMap<>(state.appendTrace("kb_worker 完成，检索到: " + Args.shorten(policy)));
        update.put("answer", answer);
        update.put("last_worker", "kb_worker");
        return update;
    }

    private String route(ConversationState state) {
        String next = String.valueOf(state.data().getOrDefault("next_worker", "end"));
        return next.isBlank() ? "end" : next;
    }

    private java.util.List<String> append(ConversationState state, String line) {
        java.util.List<String> trace = new ArrayList<>(state.trace());
        trace.add(line);
        return trace;
    }
}
