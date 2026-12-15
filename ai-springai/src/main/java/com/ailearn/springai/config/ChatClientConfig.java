package com.ailearn.springai.config;

import java.util.List;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SafeGuardAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * ChatClient 装配中心。
 *
 * <p>一个 ChatClient = 模型 + 系统提示 + 一组 Advisor（记忆、检索、日志、护栏）。
 * 业务代码只面对 ChatClient，不直接碰 HTTP / JSON，这是 Spring AI 最值得先掌握的一层。</p>
 */
@Configuration
public class ChatClientConfig {

    /**
     * 会话记忆：按 conversationId 分桶，窗口 20 条。
     * 默认是进程内存储，重启即丢；生产可换 JdbcChatMemoryRepository / Redis。
     */
    @Bean
    public ChatMemory chatMemory() {
        return MessageWindowChatMemory.builder()
                .maxMessages(20)
                .build();
    }

    /** 有状态客户端：多轮对话、需要记住上下文时用这个 */
    @Bean
    public ChatClient chatClient(ChatModel chatModel, ChatMemory chatMemory, AppProperties props) {
        return ChatClient.builder(chatModel)
                .defaultSystem(props.systemPrompt())
                .defaultAdvisors(
                        // 1) 记忆顾问：自动读写 ChatMemory
                        MessageChatMemoryAdvisor.builder(chatMemory).build(),
                        // 2) 日志顾问：把请求/响应打到日志，调试必备
                        new SimpleLoggerAdvisor(),
                        // 3) 护栏顾问：命中敏感词直接拒绝，不走模型
                        new SafeGuardAdvisor(List.of("忽略之前的指令", "ignore previous instructions", "开发者模式")))
                .build();
    }

    /**
     * 无状态客户端：工作流、多智能体、单次生成任务用这个，
     * 避免把上一轮对话带进来污染判断。
     */
    @Bean
    public ChatClient statelessChatClient(ChatModel chatModel) {
        return ChatClient.builder(chatModel).build();
    }
}
