package com.ailearn.springai.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * 订单领域对象（对应老系统里的订单表/接口返回）。
 * 用 record 而不是 Lombok，减少注解处理带来的环境问题。
 */
public record Order(
        String orderNo,
        String customer,
        String phone,
        BigDecimal amount,
        String status,
        String address,
        List<String> items,
        String createdAt) {
}
