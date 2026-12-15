package com.ailearn.lc4j.reflect;

import java.util.List;

/**
 * 批评者（Critic）的结构化输出契约。
 *
 * <p>LangChain4j 的 AiServices 看到接口方法返回非 String 类型时，会自动追加 JSON 格式指令
 * 并用 Jackson 反序列化成这个类型，所以这里不需要手写任何解析代码。</p>
 *
 * @param issues 缺陷列表；完全合格时为空数组
 */
public record PolicyCritique(List<PolicyIssue> issues) {

    /**
     * @param problem  问题描述
     * @param evidence 政策原文中的依据句，必须逐字抄录；抄不出来说明是幻觉批评
     */
    public record PolicyIssue(String problem, String evidence) {
    }
}
