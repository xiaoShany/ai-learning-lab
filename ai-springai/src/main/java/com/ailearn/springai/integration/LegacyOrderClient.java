package com.ailearn.springai.integration;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import com.ailearn.springai.config.LegacyProperties;
import com.ailearn.springai.model.Order;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 既有业务系统适配层（Anti-Corruption Layer）。
 *
 * <p>这一层存在的意义：
 * <ul>
 *   <li>把老系统的 DTO / 字段名 / 分页协议转换成 Agent 友好的领域对象</li>
 *   <li>统一加超时、重试、熔断、幂等键、审计日志</li>
 *   <li>老系统改造不了，只能由这一层做兼容，模型侧永远看到干净的数据</li>
 * </ul>
 *
 * <p>mock=true 时返回本地模拟数据，方便没有联调环境时先跑通 Agent。
 */
@Component
public class LegacyOrderClient {

    private static final Logger log = LoggerFactory.getLogger(LegacyOrderClient.class);
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final RestClient restClient;
    private final boolean mock;

    public LegacyOrderClient(LegacyProperties properties) {
        this.mock = Boolean.TRUE.equals(properties.mock());
        this.restClient = RestClient.builder()
                .baseUrl(properties.baseUrl())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    public Order findByOrderNo(String orderNo) {
        if (orderNo == null || orderNo.isBlank()) {
            throw new IllegalArgumentException("订单号不能为空");
        }
        if (mock) {
            return mockOrder(orderNo);
        }
        try {
            return restClient.get()
                    .uri("/orders/{orderNo}", orderNo)
                    .retrieve()
                    .body(Order.class);
        } catch (RestClientException e) {
            // 真实项目这里应该是：熔断降级 + 告警，而不是把异常抛给模型
            log.warn("调用老系统查询订单失败: orderNo={}, error={}", orderNo, e.getMessage());
            return null;
        }
    }

    public List<Order> findByPhone(String phone) {
        if (mock) {
            return List.of(mockOrder("SO20240101001"), mockOrder("SO20231215002"));
        }
        try {
            Order[] orders = restClient.get()
                    .uri("/orders?phone={phone}", phone)
                    .retrieve()
                    .body(Order[].class);
            return orders == null ? List.of() : List.of(orders);
        } catch (RestClientException e) {
            log.warn("调用老系统按手机号查询失败: phone=***{}, error={}", safeTail(phone), e.getMessage());
            return List.of();
        }
    }

    /**
     * 写操作。真实项目必须带幂等键（orderNo + 业务流水号），
     * 否则模型重试一次就会重复退款。
     */
    public String applyRefund(String orderNo, double amount, String reason, String idempotencyKey) {
        if (mock) {
            String refundNo = "RF" + Math.abs((orderNo + idempotencyKey).hashCode());
            log.info("模拟提交退款: orderNo={}, amount={}, reason={}, key={}", orderNo, amount, reason, idempotencyKey);
            return refundNo;
        }
        try {
            RefundResult result = restClient.post()
                    .uri("/refunds")
                    .header("Idempotency-Key", idempotencyKey)
                    .body(new RefundPayload(orderNo, amount, reason))
                    .retrieve()
                    .body(RefundResult.class);
            return result == null ? null : result.refundNo();
        } catch (RestClientException e) {
            log.warn("调用老系统提交退款失败: orderNo={}, error={}", orderNo, e.getMessage());
            return null;
        }
    }

    public record RefundPayload(String orderNo, double amount, String reason) {
    }

    public record RefundResult(String refundNo, String status) {
    }

    private Order mockOrder(String orderNo) {
        int bucket = Math.floorMod(orderNo.hashCode() , 3);
        String status = switch (bucket) {
            case 0 -> "待发货";
            case 1 -> "运输中";
            default -> "已签收";
        };
        BigDecimal amount = new BigDecimal(bucket == 1 ? "1299.00" : "199.00");
        return new Order(
                orderNo,
                "张伟",
                "13800001234",
                amount,
                status,
                "浙江省杭州市余杭区文一西路 969 号",
                List.of("智联智能音箱 Pro x1", "Type-C 数据线 x2"),
                LocalDateTime.now().minusDays(3).format(FMT));
    }

    private String safeTail(String phone) {
        if (phone == null || phone.length() < 4) {
            return "****";
        }
        return phone.substring(phone.length() - 4);
    }
}
