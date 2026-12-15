package com.ailearn.springai.model;

import java.util.List;

/**
 * 一次 Agent 运行的完整结果：问题 + 轨迹 + 最终答案。
 */
public record AgentRun(String question, List<AgentStep> steps, String answer) {
}
