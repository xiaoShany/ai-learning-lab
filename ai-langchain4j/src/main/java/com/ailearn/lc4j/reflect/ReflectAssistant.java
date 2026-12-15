package com.ailearn.lc4j.reflect;

import dev.langchain4j.service.SystemMessage;

/**
 * 反思模式的三种人格，用 AiServices 声明式定义 —— 这是 LangChain4j 最省代码的地方：
 * 每个方法 = 一段系统提示 + 一次调用，不需要手写 ChatClient 拼装。
 *
 * <p>注意 {@link #critique(String)} 返回的是 {@link PolicyCritique} 而不是 String，
 * LangChain4j 会自动切换到"结构化输出"模式（拼接 JSON 指令 + Jackson 反序列化）。</p>
 *
 * <p>与 ai-springai 的写法对照：那边是 {@code chatClient.prompt().system(...).call().entity(...)}，
 * 控制流显式但代码更长；这边把提示词搬进注解，代码极短但"发生了什么"需要靠约定去理解。</p>
 */
public interface ReflectAssistant {

    String DRAFT_SYSTEM = """
            你是客服工单助手。依据下面的政策片段起草回复草稿：
            1. 先共情一句，再给结论和可执行的下一步；
            2. 只能引用给定政策，没有依据就写"需人工核实"；
            3. 4 行以内，不要使用"保证/绝对"这类词。
            """;

    String CRITIC_SYSTEM = """
            你是严格的政策合规审核员。你的唯一职责是挑问题，不要重写草稿，也不要给好评。
            对照政策原文，检查草稿是否存在：
            1) 与政策冲突，或编造了政策里没有的规则；
            2) 没有依据就下结论（政策没写却给了肯定答复）；
            3) 缺少可执行的下一步（用户看完不知道该做什么）。
            每条问题必须附上政策原文中的依据句，逐字抄录；找不到依据就不要提这条。
            完全合格时返回空的 issues 数组。
            """;

    String REVISE_SYSTEM = """
            你是客服工单助手。下面是上一版草稿和审核意见，请逐条修正后重写。
            要求：保留原意，只修被指出的问题，不要新增政策里没有的内容；4 行以内。
            """;

    @SystemMessage(DRAFT_SYSTEM)
    String draft(String prompt);

    @SystemMessage(CRITIC_SYSTEM)
    PolicyCritique critique(String prompt);

    @SystemMessage(REVISE_SYSTEM)
    String revise(String prompt);
}
