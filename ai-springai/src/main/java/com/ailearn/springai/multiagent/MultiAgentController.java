package com.ailearn.springai.multiagent;

import com.ailearn.springai.common.ApiResult;
import com.ailearn.springai.model.AgentRun;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 多智能体入口。
 *
 * <pre>
 * curl "http://localhost:8080/api/multiagent/handle?q=我的订单SO20240101001迟迟不发货，你们是不是不管小客户"
 * </pre>
 */
@RestController
@RequestMapping("/api/multiagent")
public class MultiAgentController {

    private final MultiAgentTeam multiAgentTeam;

    public MultiAgentController(MultiAgentTeam multiAgentTeam) {
        this.multiAgentTeam = multiAgentTeam;
    }

    @GetMapping("/handle")
    public ApiResult<AgentRun> handle(@RequestParam("q") String question) {
        return ApiResult.ok(multiAgentTeam.handle(question));
    }

    @GetMapping("/roster")
    public ApiResult<String> roster() {
        return ApiResult.ok("order_agent / kb_agent / complain_agent，由 supervisor 动态路由");
    }
}
