package com.ailearn.springai.reflect;

/**
 * 政策片段库。
 *
 * <p>与 ai-langgraph4j 的 {@code BusinessTools#searchPolicy} 使用同一份数据，
 * 这样三套框架的反思效果才能直接对比。</p>
 *
 * <p>这里刻意用内置常量而不是 RAG 检索，让反思模式<b>不依赖 embedding 服务</b>，开箱即可运行。
 * 生产环境应替换成「向量召回 + 重排」。</p>
 */
public final class PolicyLibrary {

    private PolicyLibrary() {
    }

    public static String search(String question) {
        String q = question == null ? "" : question;
        if (q.contains("退货") || q.contains("退款") || q.contains("换货")) {
            return "退换货政策：签收 7 天内不影响二次销售可无理由退货；质量问题 15 天内可换货或退货；"
                    + "无理由退货运费由消费者承担，V3 及以上会员由平台承担；退款审核后 1 个工作日发起。";
        }
        if (q.contains("运费") || q.contains("包邮")) {
            return "运费规则：满 99 元包邮，不满收 8 元；新疆西藏内蒙古部分地区加收 15 元。";
        }
        if (q.contains("发货") || q.contains("物流") || q.contains("快递") || q.contains("送达")) {
            return "配送时效：现货 48 小时内发货，大促 72 小时；江浙沪次日达，偏远地区 5-8 天。";
        }
        return "知识库未检索到相关条目";
    }
}
