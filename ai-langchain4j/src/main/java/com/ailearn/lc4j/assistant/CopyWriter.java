package com.ailearn.lc4j.assistant;

import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

/**
 * 模板化调用：把变量抽出来，便于版本管理和 A/B 测试。
 */
public interface CopyWriter {

    @UserMessage("请用{{tone}}的语气，为产品「{{product}}」写一条 40 字以内的卖点文案，只输出文案。")
    String write(@V("tone") String tone, @V("product") String product);
}
