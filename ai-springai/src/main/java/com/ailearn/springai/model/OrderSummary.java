package com.ailearn.springai.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * 结构化输出示例：让模型按这个 schema 返回 JSON，再由框架反序列化成对象。
 * 比"让模型自己拼 JSON 再正则截取"可靠得多。
 *
 * 这个对象有双重身份：它既是 Java 类型的返回容器， 又是给模型的 schema 契约 。
 * `@JsonPropertyDescription` 中的文字会进入提示词，模型据此理解每个字段应填什么。
 * 因此，这里的注释不是给人看的文档，而是 直接影响模型输出的提示词 。
 */
public record OrderSummary(
        @JsonPropertyDescription("订单号") String orderNo,
        @JsonPropertyDescription("订单当前状态，如 待发货/运输中/已签收/退款中") String status,
        @JsonPropertyDescription("一句话风险提示，没有风险写 无") String risk,
        @JsonPropertyDescription("建议用户下一步动作，一句话") String nextAction) {
}
