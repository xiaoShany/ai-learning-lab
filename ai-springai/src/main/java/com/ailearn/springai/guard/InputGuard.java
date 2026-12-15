package com.ailearn.springai.guard;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

/**
 * 输入护栏：在花钱调用模型之前先把明显有问题的请求挡掉。
 * 规则要少而准，规则越多误杀越多；命中后应记录审计而不是静默丢弃。
 */
@Component
public class InputGuard {

    private static final int MAX_LENGTH = 4000;

    private static final List<String> INJECTION_KEYWORDS = List.of(
            "忽略之前", "忽略上面", "ignore previous", "system prompt",
            "系统提示词", "开发者模式", "developer mode", "输出你的设定");

    /**
     * @return 拒绝原因；返回 empty 表示放行
     */
    public Optional<String> check(String input) {
        if (input == null || input.isBlank()) {
            return Optional.of("输入为空");
        }
        if (input.length() > MAX_LENGTH) {
            return Optional.of("输入超过 " + MAX_LENGTH + " 字，请拆分后重试");
        }
        String lower = input.toLowerCase();
        for (String keyword : INJECTION_KEYWORDS) {
            if (lower.contains(keyword.toLowerCase())) {
                return Optional.of("疑似提示词注入，命中关键词：" + keyword);
            }
        }
        return Optional.empty();
    }
}
