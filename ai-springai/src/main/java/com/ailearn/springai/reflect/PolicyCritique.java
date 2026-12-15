package com.ailearn.springai.reflect;

import java.util.List;

/**
 * 批评者（Critic）的结构化输出契约。
 *
 * <p>这个 record 同时承担两个角色：Java 侧的返回容器，以及<b>给模型的 schema</b>。
 * 字段名就是模型要输出的 JSON key，所以命名要直观、不要缩写。</p>
 *
 * @param issues 缺陷列表；完全合格时返回空数组
 */
public record PolicyCritique(List<PolicyIssue> issues) {

    /**
     * 一条缺陷。
     *
     * @param problem  问题描述（一句话，说清哪里不对）
     * @param evidence 政策原文中的依据句，必须逐字抄录；抄不出来说明是幻觉批评
     */
    public record PolicyIssue(String problem, String evidence) {
    }
}
