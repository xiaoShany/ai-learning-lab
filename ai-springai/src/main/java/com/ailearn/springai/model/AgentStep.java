package com.ailearn.springai.model;

/**
 * Agent 轨迹的一步：谁、想了什么、调了什么工具、拿到什么观察结果。
 * 生产环境要把这个结构落库，是排障和审计的核心依据。
 */
public record AgentStep(
        int index,
        String agent,
        String thought,
        String action,
        String observation) {

    public static AgentStep of(int index, String agent, String thought, String action, String observation) {
        return new AgentStep(index, agent, thought, action, observation);
    }
}
