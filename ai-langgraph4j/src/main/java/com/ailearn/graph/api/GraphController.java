package com.ailearn.graph.api;

import java.util.List;
import java.util.Map;

import com.ailearn.graph.workflow.ReActGraph;
import com.ailearn.graph.workflow.ReviewWorkflowGraph;
import com.ailearn.graph.workflow.SupervisorGraph;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 图执行入口（端口 8082），返回的 trace 就是"流程图的可视化版本"。
 *
 * <pre>
 * curl "http://localhost:8082/graph/react?q=订单SO20240101001现在到哪了"
 * curl "http://localhost:8082/graph/supervisor?q=七天无理由退货的运费谁出"
 * curl "http://localhost:8082/graph/review?q=你们这什么破服务，我要投诉"
 * </pre>
 */
@RestController
@RequestMapping("/graph")
public class GraphController {

    private final ReActGraph reActGraph;
    private final SupervisorGraph supervisorGraph;
    private final ReviewWorkflowGraph reviewWorkflowGraph;

    public GraphController(ReActGraph reActGraph,
                           SupervisorGraph supervisorGraph,
                           ReviewWorkflowGraph reviewWorkflowGraph) {
        this.reActGraph = reActGraph;
        this.supervisorGraph = supervisorGraph;
        this.reviewWorkflowGraph = reviewWorkflowGraph;
    }

    @GetMapping("/react")
    public Map<String, Object> react(@RequestParam("q") String question) {
        return reActGraph.run(question);
    }

    @GetMapping("/supervisor")
    public Map<String, Object> supervisor(@RequestParam("q") String question) {
        return supervisorGraph.run(question);
    }

    @GetMapping("/review")
    public Map<String, Object> review(@RequestParam("q") String question) {
        return reviewWorkflowGraph.run(question);
    }

    @GetMapping("/list")
    public Map<String, Object> list() {
        return Map.of("graphs", List.of("react", "supervisor", "review"));
    }
}
