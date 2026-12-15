package com.ailearn.springai.multiagent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.ailearn.springai.model.AgentRun;
import com.ailearn.springai.model.AgentStep;
import com.ailearn.springai.rag.RagService;
import com.ailearn.springai.tools.OrderTools;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * 多智能体（Supervisor 模式）。
 *
 * <p>结构：一个调度员 + 若干个"领域专家"，调度员只做路由和汇总，
 * 专家各自带自己的提示词 / 工具 / 知识，互不干扰。
 *
 * <p>为什么这样拆：一个巨型提示词要同时管订单、政策、情绪安抚，
 * 结果是谁都做不好；拆成专家后每个提示词都短、可独立迭代、可独立评测。
 *
 * <p>生产上要注意：路由要能兜底（模型给出不存在的名字时不崩），
 * 循环要有轮数上限，专家之间的交接信息要落库，否则用户会看到"失忆"。
 */
@Service
public class MultiAgentTeam {

    private static final int MAX_ROUNDS = 3;

    private final ChatClient chatClient;
    private final OrderTools orderTools;
    private final RagService ragService;
    private final Map<String, String> roster = new LinkedHashMap<>();

    public MultiAgentTeam(@Qualifier("statelessChatClient") ChatClient chatClient,
                          OrderTools orderTools,
                          RagService ragService) {
        this.chatClient = chatClient;
        this.orderTools = orderTools;
        this.ragService = ragService;

        roster.put("order_agent", "订单专家：查订单状态、物流进度、发起退款（可调用订单工具）");
        roster.put("kb_agent", "政策专家：退换货政策、运费规则、会员与优惠券（有知识库）");
        roster.put("complain_agent", "客诉专家：情绪安抚、补偿建议、升级人工");
    }

    public AgentRun handle(String question) {
        List<AgentStep> steps = new ArrayList<>();
        StringBuilder transcript = new StringBuilder("用户问题：").append(question);
        String lastAnswer = null;
        String previousWorker = null;

        for (int round = 1; round <= MAX_ROUNDS; round++) {
            String route = route(transcript.toString());
            String worker = normalizeWorker(route);

            if (worker == null) {
                // 调度员说 FINISH：已有答案，结束
                steps.add(AgentStep.of(round, "supervisor", "判定信息已足够", "FINISH", ""));
                break;
            }
            if (worker.equals(previousWorker)) {
                // 同一专家连续两次被选中，说明路由抖动，强制收敛，避免死循环烧钱
                steps.add(AgentStep.of(round, "supervisor", "路由重复，提前收敛", "FINISH", ""));
                break;
            }

            String answer = runWorker(worker, question, transcript.toString());
            lastAnswer = answer;
            previousWorker = worker;
            steps.add(AgentStep.of(round, "supervisor", "路由到 " + worker, worker, truncate(answer, 200)));
            transcript.append("\n[").append(worker).append("] ").append(answer);

            if ("complain_agent".equals(worker)) {
                break;
            }
        }

        return new AgentRun(question, steps, lastAnswer == null ? "暂时无法处理该问题，已转人工。" : lastAnswer);
    }

    private String route(String transcript) {
        String system = """
                你是多智能体系统的调度员(supervisor)，只负责决定"下一步该谁处理"，不直接回答用户。
                团队成员：
                %s
                只输出一个成员名（order_agent / kb_agent / complain_agent）。
                如果用户问题已经被回答完整、不需要再交给别人，输出 FINISH。
                不要输出任何其他内容。
                """.formatted(roster.entrySet().stream()
                .map(e -> "- " + e.getKey() + "：" + e.getValue())
                .reduce((a, b) -> a + "\n" + b).orElse(""));

        String raw = chatClient.prompt().system(system).user(transcript).call().content();
        return raw == null ? "FINISH" : raw.trim();
    }

    private String normalizeWorker(String route) {
        String lower = route.toLowerCase(Locale.ROOT);
        if (lower.contains("finish") || lower.contains("结束")) {
            return null;
        }
        for (String name : roster.keySet()) {
            if (lower.contains(name)) {
                return name;
            }
        }
        return null;
    }

    private String runWorker(String worker, String question, String transcript) {
        return switch (worker) {
            case "order_agent" -> chatClient.prompt()
                    .system("""
                            你是订单专家。可以调用订单工具查询真实数据，绝对不要编造订单信息。
                            缺关键信息（如订单号）时先向用户索取。
                            回答 3 行以内。
                            """)
                    .user("对话历史：\n" + transcript + "\n\n请处理用户问题。")
                    .tools(orderTools)
                    .call()
                    .content();
            case "kb_agent" -> {
                String context = ragService.searchAsText(question, "t1");
                yield chatClient.prompt()
                        .system("""
                                你是政策专家。只能依据给定的【知识片段】回答，没有依据就说需要人工核实。
                                回答 3 行以内，分点说明。
                                """)
                        .user("【知识片段】\n" + context + "\n\n【用户问题】" + question)
                        .call()
                        .content();
            }
            case "complain_agent" -> chatClient.prompt()
                    .system("""
                            你是客诉专家。用户情绪激动，先共情安抚（不要套话），
                            再给 1-2 条可执行的补偿方案，最后说明已为其升级人工、多久联系。
                            不要推诿，不要重复政策原文。回答 4 行以内。
                            """)
                    .user(transcript)
                    .call()
                    .content();
            default -> "未识别的专家角色：" + worker;
        };
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
