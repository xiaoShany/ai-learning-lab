package com.ailearn.springai.guard;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * 输出护栏：模型可能把手机号、身份证、银行卡吐出来，出门前必须脱敏。
 */
@Component
public class OutputGuard {

    private static final Pattern PHONE = Pattern.compile("(1[3-9]\\d)\\d{4}(\\d{4})");
    private static final Pattern ID_CARD = Pattern.compile("(\\d{6})\\d{8}(\\d{4})");
    private static final Pattern BANK_CARD = Pattern.compile("(\\d{4})\\d{8,11}(\\d{4})");

    /** 手机号 / 身份证 / 银行卡打码 */
    public String mask(String output) {
        if (output == null || output.isBlank()) {
            return output;
        }
        String result = replace(PHONE, output, "$1****$2");
        result = replace(ID_CARD, result, "$1********$2");
        return replace(BANK_CARD, result, "$1 **** **** $2");
    }

    private String replace(Pattern pattern, String text, String replacement) {
        Matcher matcher = pattern.matcher(text);
        StringBuffer sb = new StringBuffer();
        while (matcher.find()) {
            String masked = replacement.replace("$1", matcher.group(1)).replace("$2", matcher.group(2));
            matcher.appendReplacement(sb, Matcher.quoteReplacement(masked));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }
}
