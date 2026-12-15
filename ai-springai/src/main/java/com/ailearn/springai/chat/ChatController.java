package com.ailearn.springai.chat;

import java.util.Map;

import com.ailearn.springai.common.ApiResult;
import com.ailearn.springai.model.ChatRequest;
import com.ailearn.springai.model.OrderSummary;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

/**
 * 第一课：把模型接进来、会流式输出、会按 JSON 结构输出、会用提示词模板。
 *
 * <p>curl 示例：
 * <pre>
 * curl "http://localhost:8080/api/chat/simple?message=你好&amp;conversationId=u1"
 * curl -N "http://localhost:8080/api/chat/stream?message=讲个笑话"
 * curl "http://localhost:8080/api/chat/template?productName=保温杯&amp;tone=幽默"
 * </pre>
 */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ChatClient chatClient;
    private final ChatClient statelessChatClient;

    public ChatController(@Qualifier("chatClient") ChatClient chatClient,
                          @Qualifier("statelessChatClient") ChatClient statelessChatClient) {
        this.chatClient = chatClient;
        this.statelessChatClient = statelessChatClient;
    }

    /** 最基础的一问一答（带会话记忆） */
    @GetMapping("/simple")
    public ApiResult<String> simple(@RequestParam String message,
                                    @RequestParam(defaultValue = "default") String conversationId) {
        String answer = chatClient.prompt()
                .user(message)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .call()
                .content();
        return ApiResult.ok(answer);
    }

    /** 流式输出：SSE，前端边收边打字 */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> stream(@RequestParam String message,
                               @RequestParam(defaultValue = "default") String conversationId) {
        return chatClient.prompt()
                .user(message)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .stream()
                .content();
    }

    /** 结构化输出：模型直接返回能落库 / 能进业务逻辑的对象 */
    @PostMapping("/structured")
    public ApiResult<OrderSummary> structured(@RequestBody ChatRequest request) {
        OrderSummary summary = statelessChatClient.prompt()
                .user("""
                        用户反馈：我在 3 天前买的订单 SO20240101001 到现在还没发货，客服也不回。
                        请判断当前状态、风险和下一步建议。订单号能识别就填，识别不到填 UNKNOWN。
                        """)
                .call()
                .entity(OrderSummary.class);
        return ApiResult.ok(summary);
    }

    /** 提示词模板：把变的部分抽成参数，提示词可以版本化管理 */
    @GetMapping("/template")
    public ApiResult<String> template(@RequestParam String productName,
                                      @RequestParam(defaultValue = "专业") String tone) {
        PromptTemplate template = new PromptTemplate("""
                请用{tone}的语气，为产品「{product}」写一条不超过 40 字的卖点文案。
                只输出文案本身，不要加引号或解释。
                """);
        Prompt prompt = template.create(Map.of("tone", tone, "product", productName));
        return ApiResult.ok(statelessChatClient.prompt(prompt).call().content());
    }
}
