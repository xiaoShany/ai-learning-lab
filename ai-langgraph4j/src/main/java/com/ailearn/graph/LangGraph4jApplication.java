package com.ailearn.graph;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * LangGraph4j 对照工程（端口 8082）。
 *
 * <p>核心概念只有一个：把 Agent 写成"状态图"。
 * <ul>
 *   <li>节点(Node)：一个纯函数，读状态、返回状态增量</li>
 *   <li>边(Edge)：固定跳转；条件边(ConditionalEdge)：按状态决定下一站</li>
 *   <li>状态(State)：贯穿全流程的共享上下文，可持久化、可回放、可人工干预</li>
 * </ul>
 * 好处是流程可视化、可中断恢复、可单测每个节点；代价是比"一个方法跑到底"多写了图定义。
 *
 * <p>注意：LangGraph4j 目前仍是 beta，若升级版本后编译报 API 变化，
 * 主要是 StateGraph 泛型参数与 addConditionalEdges 签名，按官方 README 调整即可，图的设计思路不变。
 */
@SpringBootApplication
public class LangGraph4jApplication {

    public static void main(String[] args) {
        SpringApplication.run(LangGraph4jApplication.class, args);
    }
}
