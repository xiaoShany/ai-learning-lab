package com.ailearn.graph.tool;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * 图节点可调用的业务工具（与 Spring AI / LangChain4j 模块里的工具等价，只是不带注解）。
 * 真实项目这里就是调用既有系统的适配层。
 */
@Component
public class BusinessTools {

    private static final Pattern ORDER_NO = Pattern.compile("SO\\d{6,}");
    private static final AtomicLong SEQ = new AtomicLong(3000);

    public String queryOrder(String orderNo) {
        if (orderNo == null || orderNo.isBlank()) {
            return "缺少订单号";
        }
        // floorMod 而非 abs：Math.abs(Integer.MIN_VALUE) 仍为负数，会让 switch 落空
        int bucket = Math.floorMod(orderNo.hashCode(), 3);
        String status = switch (bucket) {
            case 0 -> "待发货";
            case 1 -> "运输中";
            default -> "已签收";
        };
        return "订单 %s：状态=%s，金额=%s 元，商品=智联智能音箱 Pro x1".formatted(
                orderNo, status, new BigDecimal("199.00"));
    }

    public String searchPolicy(String question) {
        String q = question == null ? "" : question;
        if (q.contains("退货") || q.contains("退款")) {
            return "退换货政策：签收 7 天内不影响二次销售可无理由退货；质量问题 15 天内可换货或退货；"
                    + "无理由退货运费由消费者承担，V3 及以上会员由平台承担；退款审核后 1 个工作日发起。";
        }
        if (q.contains("运费") || q.contains("包邮")) {
            return "运费规则：满 99 元包邮，不满收 8 元；新疆西藏内蒙古部分地区加收 15 元。";
        }
        if (q.contains("发货") || q.contains("物流") || q.contains("快递")) {
            return "配送时效：现货 48 小时内发货，大促 72 小时；江浙沪次日达，偏远地区 5-8 天。";
        }
        return "知识库未检索到相关条目";
    }

    public String applyRefund(String orderNo, double amount, String reason) {
        return "退款已受理：订单 " + orderNo + "，金额 " + amount + " 元，原因：" + reason
                + "，退款单号 RF" + SEQ.incrementAndGet();
    }

    /** 从自然语言里粗提订单号，供图节点决定是否调工具 */
    public String extractOrderNo(String text) {
        if (text == null) {
            return null;
        }
        Matcher matcher = ORDER_NO.matcher(text);
        return matcher.find() ? matcher.group() : null;
    }

    public List<String> allOrderNos(String text) {
        if (text == null) {
            return List.of();
        }
        Matcher matcher = ORDER_NO.matcher(text);
        List<String> result = new java.util.ArrayList<>();
        while (matcher.find()) {
            result.add(matcher.group());
        }
        return result;
    }
}
