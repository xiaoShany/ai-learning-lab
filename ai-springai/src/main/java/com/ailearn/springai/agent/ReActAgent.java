package com.ailearn.springai.agent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.ailearn.springai.config.AppProperties;
import com.ailearn.springai.model.AgentRun;
import com.ailearn.springai.model.AgentStep;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

/**
 * 手写 ReAct Agent —— 不依赖任何框架的 tool calling，把 Agent 的本质暴露出来：
 *
 * <pre>
 *   Thought（模型输出 JSON 计划） → Action（Java 执行工具） → Observation（结果回灌） → 循环
 * </pre>
 *
 * <p>看懂了这 60 行，就知道 Spring AI / LangChain 的 tool calling 内部在干什么：
 * 它们只是把"解析 JSON、执行工具、拼消息"这三件事自动化了。
 *
 * <p>手写版的好处是可完全掌控：能加步数上限、能记录轨迹、能在危险动作前插人工审核。
 */
@Service
public class ReActAgent {

    private final ChatModel chatModel;
    private final ToolRegistry toolRegistry;
    private final AppProperties props;
    private final ObjectMapper objectMapper;

    public ReActAgent(ChatModel chatModel, ToolRegistry toolRegistry,
                      AppProperties props, ObjectMapper objectMapper) {
        this.chatModel = chatModel;
        this.toolRegistry = toolRegistry;
        this.props = props;
        // 模型输出的 JSON 经常带未转义换行、单引号、注释，解析器要宽容
        this.objectMapper = objectMapper.copy()
                .configure(JsonParser.Feature.ALLOW_UNQUOTED_CONTROL_CHARS, true)
                .configure(JsonParser.Feature.ALLOW_SINGLE_QUOTES, true)
                .configure(JsonParser.Feature.ALLOW_COMMENTS, true);
    }

    public AgentRun run(String question) {
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage("""
                你是一个会用工具解决问题的客服 Agent。你可以使用下面这些工具：
                %s

                你必须严格只输出一个 JSON 对象，不要输出任何解释文字、不要加 ```。
                需要调用工具时输出：
                {"thought": "我的推理", "action": "工具名", "action_input": {"参数名": "参数值"}}
                已经可以回答时输出：
                {"thought": "我的推理", "final_answer": "给用户的完整回答"}

                规则：
                1. 一次只调用一个工具；没有拿到 Observation 之前不要假设工具结果。
                2. 最多 %d 步，超出会被强制终止。
                3. 涉及退款等写操作，只能在用户明确同意后调用，并在回答里说明单号。
                """.formatted(toolRegistry.describe(), props.maxAgentSteps())));
        messages.add(new UserMessage(question));

        List<AgentStep> steps = new ArrayList<>();

        for (int i = 1; i <= props.maxAgentSteps(); i++) {
            String raw = chatModel.call(new Prompt(messages)).getResult().getOutput().getText();
            Decision decision = parse(raw);
            if (decision == null) {
                // 解析失败时不要直接放弃：模型通常已经把答案写出来了，做一次"文本抢救"
                String recovered = recoverFinalAnswer(raw);
                if (recovered != null) {
                    steps.add(AgentStep.of(i, "react-agent", "JSON 解析失败，已从文本中恢复答案", "recovered_answer", ""));
                    return new AgentRun(question, steps, recovered);
                }
                steps.add(AgentStep.of(i, "react-agent", "模型输出无法解析", "parse_error", truncate(raw, 200)));
                return new AgentRun(question, steps, "抱歉，我这边处理出了点问题，请重新描述一次或转人工。");
            }
            if (isNotBlank(decision.finalAnswer())) {
                steps.add(AgentStep.of(i, "react-agent", decision.thought(), "final_answer", ""));
                return new AgentRun(question, steps, decision.finalAnswer());
            }

            String observation = toolRegistry.invoke(decision.action(), decision.actionInput());
            steps.add(AgentStep.of(i, "react-agent", decision.thought(),
                    decision.action() + " " + decision.actionInput(), truncate(observation, 300)));

            messages.add(new AssistantMessage(raw));
            messages.add(new UserMessage("Observation: " + observation));
        }

        return new AgentRun(question, steps, "这个问题超出了我的处理步数上限，已为你转接人工客服。");
    }

    private Decision parse(String raw) {
        if (raw == null) {
            return null;
        }
        // 模型偶尔会带 ```json 包裹或前后废话，这里做一次宽容截取
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(raw.substring(start, end + 1));
            String thought = text(node, "thought");
            String action = text(node, "action");
            String finalAnswer = text(node, "final_answer");
            if (finalAnswer == null) {
                finalAnswer = text(node, "finalAnswer");
            }
            Map<String, Object> actionInput = Map.of();
            JsonNode inputNode = node.has("action_input") ? node.get("action_input") : node.get("actionInput");
            if (inputNode != null && inputNode.isObject()) {
                actionInput = objectMapper.convertValue(inputNode, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {
                });
            }
            return new Decision(thought, action, actionInput, finalAnswer);
        } catch (Exception e) {
            return null;
        }
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return (value == null || value.isNull()) ? null : value.asText();
    }

    private static final java.util.regex.Pattern FINAL_ANSWER = java.util.regex.Pattern.compile(
            "\"final_answer\"\\s*:\\s*\"([\\s\\S]*?)\"\\s*[,}]");

    /** JSON 解析失败时的兜底：正则抓 final_answer，或把纯文本答案直接用 */
    private String recoverFinalAnswer(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        java.util.regex.Matcher matcher = FINAL_ANSWER.matcher(raw);
        if (matcher.find()) {
            return matcher.group(1).replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\");
        }
        String cleaned = raw.replace("```json", "").replace("```", "").trim();
        if (!cleaned.contains("{") && !cleaned.isBlank()) {
            return cleaned;
        }
        return null;
    }

    private boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }

    private record Decision(String thought, String action, Map<String, Object> actionInput, String finalAnswer) {
    }
}
