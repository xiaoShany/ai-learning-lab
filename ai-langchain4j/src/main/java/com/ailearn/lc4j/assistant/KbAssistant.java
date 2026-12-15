package com.ailearn.lc4j.assistant;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

/**
 * 带检索增强的助手：答案来自知识库，不靠模型记忆。
 */
public interface KbAssistant {

    @SystemMessage("""
            你是企业知识库问答助手。
            1. 只能依据检索到的资料回答，资料没有就说"资料中没有相关说明"。
            2. 不要编造政策、金额和时效。
            3. 回答不超过 5 行，必要时分点。
            """)
    String answer(@UserMessage String question);
}
