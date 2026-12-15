package com.ailearn.lc4j.assistant;

import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

/**
 * AiServices 的核心体验：把"AI 能力"声明成一个 Java 接口。
 * 不用写 Controller 里的拼装逻辑，框架帮你做代理、记忆、工具调用、检索增强。
 */
public interface ShopAssistant {

    @SystemMessage("""
            你是「智联商城」的智能客服。
            1. 只根据工具返回的数据回答，不要编造订单和金额。
            2. 信息不足时主动追问订单号或手机号。
            3. 涉及退款等写操作，必须先复述关键信息并等用户确认。
            4. 中文回答，控制在一屏以内。
            """)
    String chat(@MemoryId String memoryId, @UserMessage String message);
}
