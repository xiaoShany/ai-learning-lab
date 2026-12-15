package com.ailearn.springai.agent;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.ailearn.springai.rag.RagService;
import com.ailearn.springai.tools.OrderTools;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

/**
 * 工具注册表：把"业务能力"变成"模型可调用的函数"。
 *
 * <p>框架原生 tool calling 由 Spring AI 的 @Tool 自动完成；
 * 这个注册表是为了在"手写 ReAct"里演示同一件事的底层机制：
 * 名字 + 描述 + 参数说明 + 真正的执行函数。
 */
@Component
public class ToolRegistry {

    private final Map<String, Tool> tools = new LinkedHashMap<>();
    private final ObjectMapper objectMapper;

    public ToolRegistry(OrderTools orderTools, RagService ragService, ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;

        register("query_order", "按订单号查询订单详情（状态、金额、商品、收货地址）",
                Map.of("orderNo", "订单号，如 SO20240101001"),
                args -> toJson(orderTools.queryOrder(str(args, "orderNo"))));

        register("list_orders_by_phone", "按手机号查询该用户最近的订单列表",
                Map.of("phone", "11 位手机号"),
                args -> toJson(orderTools.listOrders(str(args, "phone"))));

        register("search_knowledge_base", "检索企业知识库，覆盖退换货、配送时效、会员与优惠券政策",
                Map.of("question", "要检索的问题原文"),
                args -> ragService.searchAsText(str(args, "question"), "t1"));

        register("apply_refund", "提交退款申请（写操作，必须用户确认后才能调用）",
                Map.of("orderNo", "订单号", "amount", "退款金额，单位元", "reason", "退款原因"),
                args -> orderTools.applyRefund(str(args, "orderNo"), num(args, "amount"), str(args, "reason")));
    }

    public void register(String name, String description, Map<String, String> params,
                         Function<Map<String, Object>, String> executor) {
        tools.put(name, new Tool(name, description, params, executor));
    }

    /** 给模型看的工具清单（手写 ReAct 时塞进 system prompt） */
    public String describe() {
        return tools.values().stream()
                .map(t -> "- %s: %s | 参数: %s".formatted(t.name(), t.description(), t.params()))
                .collect(Collectors.joining("\n"));
    }

    public String invoke(String name, Map<String, Object> args) {
        Tool tool = tools.get(name);
        if (tool == null) {
            return "工具不存在: " + name + "，可用工具: " + tools.keySet();
        }
        try {
            return tool.executor().apply(args == null ? Map.of() : args);
        } catch (Exception e) {
            return "工具执行失败: " + e.getMessage();
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return String.valueOf(value);
        }
    }

    private String str(Map<String, Object> args, String key) {
        Object value = args.get(key);
        return value == null ? "" : String.valueOf(value);
    }

    private double num(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (Exception e) {
            return 0d;
        }
    }

    private record Tool(String name, String description, Map<String, String> params,
                        Function<Map<String, Object>, String> executor) {
    }
}
