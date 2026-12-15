package com.ailearn.graph.tool;

import java.util.Map;

/**
 * 图节点里处理 Map 参数的小工具，避免每个图都写一遍类型转换。
 */
public final class Args {

    private Args() {
    }

    public static String str(Map<String, Object> args, String key) {
        if (args == null) {
            return "";
        }
        Object value = args.get(key);
        return value == null ? "" : String.valueOf(value);
    }

    public static double num(Map<String, Object> args, String key) {
        if (args == null) {
            return 0d;
        }
        Object value = args.get(key);
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0d;
        }
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Object value) {
        return value instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    public static String shorten(String value) {
        if (value == null) {
            return "";
        }
        String flat = value.replaceAll("\\s+", " ").trim();
        return flat.length() <= 160 ? flat : flat.substring(0, 160) + "...";
    }
}
