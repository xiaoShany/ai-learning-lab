package com.ailearn.springai.workflow;

import com.ailearn.springai.common.ApiResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工作流接口：演示"AI 起草 + 人工审核"这条最常见的企业落地姿势。
 *
 * <pre>
 * curl -X POST http://localhost:8080/api/workflow/ticket/start -H "Content-Type: application/json" ^
 *      -d "{\"question\":\"我买的耳机七天无理由还能退吗，运费谁出\"}"
 * curl -X POST "http://localhost:8080/api/workflow/ticket/T12345/review?approved=true&reviewer=lisi"
 * </pre>
 */
@RestController
@RequestMapping("/api/workflow")
public class WorkflowController {

    private final WorkflowService workflowService;

    public WorkflowController(WorkflowService workflowService) {
        this.workflowService = workflowService;
    }

    public record StartRequest(String question) {
    }

    @PostMapping("/ticket/start")
    public ApiResult<WorkflowService.Ticket> start(@RequestBody StartRequest request) {
        return ApiResult.ok(workflowService.start(request.question()));
    }

    @PostMapping("/ticket/{ticketId}/review")
    public ApiResult<WorkflowService.Ticket> review(@PathVariable String ticketId,
                                                    @RequestParam boolean approved,
                                                    @RequestParam(defaultValue = "reviewer") String reviewer,
                                                    @RequestParam(required = false) String comment) {
        return ApiResult.ok(workflowService.review(ticketId, approved, reviewer, comment));
    }

    @GetMapping("/ticket/{ticketId}")
    public ApiResult<WorkflowService.Ticket> get(@PathVariable String ticketId) {
        return ApiResult.ok(workflowService.get(ticketId));
    }
}
