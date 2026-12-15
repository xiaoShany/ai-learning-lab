package com.ailearn.springai.tools;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import com.ailearn.springai.integration.LegacyOrderClient;
import com.ailearn.springai.model.Order;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * 把业务能力包装成"模型可调用的工具"——这是 Agent 落地最关键的一段代码。
 *
 * <p>三条铁律：
 * <ol>
 *   <li>description 写给模型看：说清楚"什么时候该用我"，而不是"我做了什么"</li>
 *   <li>参数用业务语义命名，模型填错率会低很多</li>
 *   <li>写操作（退款、取消、改地址）必须在描述里写明"需用户确认"，
 *       真正的确认逻辑由上层工作流/人工审核兜住，靠提示不能只词</li>
 * </ol>
 */
@Component
public class OrderTools {

    private final LegacyOrderClient legacyOrderClient;
    private final AtomicLong seq = new AtomicLong(1000);

    public OrderTools(LegacyOrderClient legacyOrderClient) {
        this.legacyOrderClient = legacyOrderClient;
    }

    @Tool(description = "根据订单号查询订单详情，返回状态、金额、商品清单和收货地址。用户提到具体订单号或问某笔订单进度时使用")
    public Order queryOrder(@ToolParam(description = "订单号，格式如 SO20240101001") String orderNo) {
        Order order = legacyOrderClient.findByOrderNo(orderNo);
        if (order == null) {
            throw new IllegalArgumentException("未查询到订单 " + orderNo + "，请确认订单号是否正确");
        }
        return order;
    }

    @Tool(description = "根据手机号查询该用户最近的订单列表。用户没给订单号、只知道手机号时使用")
    public List<Order> listOrders(@ToolParam(description = "11 位手机号") String phone) {
        return legacyOrderClient.findByPhone(phone);
    }

    @Tool(description = """
            提交退款申请（写操作）。只有用户明确说出"确认退款/同意退款"之后才能调用。
            调用前必须先复述订单号、退款金额、退款原因让用户确认。
            """)
    public String applyRefund(@ToolParam(description = "订单号") String orderNo,
                              @ToolParam(description = "退款金额，单位元") double amount,
                              @ToolParam(description = "退款原因") String reason) {
        String idempotencyKey = orderNo + "-" + seq.incrementAndGet();
        String refundNo = legacyOrderClient.applyRefund(orderNo, amount, reason, idempotencyKey);
        if (refundNo == null) {
            return "退款提交失败，请稍后重试或转人工处理";
        }
        return "退款申请已提交，退款单号 " + refundNo + "，预计 1-3 个工作日原路退回";
    }
}
