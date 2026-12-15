package com.ailearn.springai.reflect;

import java.util.List;

/**
 * 反思模式的结果。
 *
 * @param question        原始问题
 * @param status          {@code APPROVED} 通过；{@code NEEDS_HUMAN} 改不动了，转人工
 * @param rounds          实际修订轮数
 * @param answer          最终草稿（即使未通过也返回，由 status 说明可信度）
 * @param trace           执行轨迹，用于观察"批评 → 修订"的每一跳
 * @param remainingIssues 未解决的缺陷（仅在 NEEDS_HUMAN 时非空）
 */
public record ReflectionResult(String question,
                               String status,
                               int rounds,
                               String answer,
                               List<String> trace,
                               List<String> remainingIssues) {
}
