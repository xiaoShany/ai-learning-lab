package com.ailearn.graph.state;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.bsc.langgraph4j.state.AgentState;

/**
 * 图状态：贯穿所有节点的共享上下文。
 *
 * <p>约定：节点只返回"变更的字段"，框架负责合并。
 * 这样每个节点都是纯函数，可单独测试、可回放、可断点恢复。
 */
public class ConversationState extends AgentState {

    public ConversationState(Map<String, Object> initData) {
        super(initData);
    }

    public Optional<String> question() {
        return value("question");
    }

    public Optional<String> answer() {
        return value("answer");
    }

    @SuppressWarnings("unchecked")
    public List<String> trace() {
        Object value = data().get("trace");
        return value instanceof List<?> list ? (List<String>) list : List.of();
    }

    /** 追加一条轨迹，返回可合并的增量 */
    public Map<String, Object> appendTrace(String line) {
        List<String> newTrace = new ArrayList<>(trace());
        newTrace.add(line);
        return Map.of("trace", newTrace);
    }
}
