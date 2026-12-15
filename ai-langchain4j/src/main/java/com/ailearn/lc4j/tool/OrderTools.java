package com.ailearn.lc4j.tool;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import com.ailearn.lc4j.model.Order;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.springframework.stereotype.Component;

/**
 * LangChain4j 的工具写法：@Tool 标注在方法上，参数用 @P 加业务语义描述。
 * 与 Spring AI 的 @Tool/@ToolParam 一一对应，可以对照着看。
 */
@Component
public class OrderTools {

    private final AtomicLong seq = new AtomicLong(2000);

    @Tool("按订单号查询订单详情，返回状态、金额、商品和收货地址")
    public Order queryOrder(@P("订单号，格式如 SO20240101001") String orderNo) {
        // floorMod 而非 abs：Math.abs(Integer.MIN_VALUE) 仍为负数，会让 switch 落空
        int bucket = Math.floorMod(orderNo.hashCode(), 3);
        String status = switch (bucket) {
            case 0 -> "待发货";
            case 1 -> "运输中";
            default -> "已签收";
        };
        return new Order(orderNo, "张伟", new BigDecimal("199.00"), status,
                "浙江省杭州市余杭区文一西路 969 号", List.of("智联智能音箱 Pro x1"));
    }

    @Tool("提交退款申请，属于写操作，必须用户明确确认后才能调用")
    public String applyRefund(@P("订单号") String orderNo,
                              @P("退款金额，单位元") double amount,
                              @P("退款原因") String reason) {
        String refundNo = "RF" + seq.incrementAndGet();
        return "退款申请已提交，退款单号 " + refundNo + "，金额 " + amount + " 元，原因：" + reason;
    }
}
