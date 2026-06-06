package com.leebylee.gisplatform.model;

/**
 * 接口统一返回对象。
 *
 * @param code 业务状态码
 * @param message 业务消息
 * @param data 响应数据
 * @param <T> 响应数据类型
 */
public record ApiResult<T>(int code, String message, T data) {

    /**
     * 创建成功响应。
     *
     * @param data 响应数据
     * @param <T> 响应数据类型
     * @return 成功响应
     */
    public static <T> ApiResult<T> ok(T data) {
        return new ApiResult<>(0, "success", data);
    }

    /**
     * 创建失败响应。
     *
     * @param message 失败消息
     * @return 失败响应
     */
    public static ApiResult<Void> failed(String message) {
        return new ApiResult<>(-1, message, null);
    }
}
