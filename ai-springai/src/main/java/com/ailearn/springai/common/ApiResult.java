package com.ailearn.springai.common;

/**
 * 统一返回体：让前端/业务系统对接时不用猜结构。
 */
public record ApiResult<T>(boolean success, T data, String message) {

    public static <T> ApiResult<T> ok(T data) {
        return new ApiResult<>(true, data, "ok");
    }

    public static <T> ApiResult<T> fail(String message) {
        return new ApiResult<>(false, null, message);
    }
}
