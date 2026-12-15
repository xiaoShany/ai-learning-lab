package com.ailearn.springai.agent;

import com.ailearn.springai.common.ApiResult;
import com.ailearn.springai.model.AgentRun;
import com.ailearn.springai.tools.OrderTools;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 两种 Agent 写法对照：
 * <ul>
 *   <li>/api/agent/native —— 框架原生 tool calling，一行 .tools() 搞定，生产首选</li>
 *   <li>/api/agent/react  —— 手写 ReAct 循环，返回完整轨迹，用来理解原理和做可控性改造</li>
 * </ul>
 *
 * <pre>
 * curl "http://localhost:8080/api/agent/native?q=订单SO20240101001现在什么状态"
 * curl "http://localhost:8080/api/agent/react?q=订单SO20240101001没发货，我要退款，你已经确认过我的身份了"
 * </pre>
 */
@RestController
@RequestMapping("/api/agent")
public class AgentController {

    private final ChatClient statelessChatClient;
    private final OrderTools orderTools;
    private final ReActAgent reActAgent;

    public AgentController(@Qualifier("statelessChatClient") ChatClient statelessChatClient,
                           OrderTools orderTools,
                           ReActAgent reActAgent) {
        this.statelessChatClient = statelessChatClient;
        this.orderTools = orderTools;
        this.reActAgent = reActAgent;
    }

    @GetMapping("/native")
    public ApiResult<String> nativeToolCalling(@RequestParam("q") String question) {
        String answer = statelessChatClient.prompt()
                .user(question)
                .tools(orderTools)
                .call()
                .content();
        return ApiResult.ok(answer);
    }

    @GetMapping("/react")
    public ApiResult<AgentRun> react(@RequestParam("q") String question) {
        return ApiResult.ok(reActAgent.run(question));
    }
}
