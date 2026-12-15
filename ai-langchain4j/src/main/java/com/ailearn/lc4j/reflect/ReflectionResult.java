package com.ailearn.lc4j.reflect;

import java.util.List;

/**
 * 反思模式的结果。
 *
 * @param question        原始问题
 * @param status          {@code APPROVED} 通过；{@code NEEDS_HUMAN} 改不动了，转人工
 * @param rounds          实际修订轮数
 * @param answer          最终草稿
 * @param trace           执行轨迹
 * @param remainingIssues 未解决的缺陷（仅在 NEEDS_HUMAN 时非空）
 */
public record ReflectionResult(String question,
                               String status,
                               int rounds,
                               String answer,
                               List<String> trace,
                               List<String> remainingIssues) {
}
