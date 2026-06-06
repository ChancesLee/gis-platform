package com.leebylee.gisplatform.controller;

import com.leebylee.gisplatform.model.ApiResult;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理器。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 处理运行时异常。
     *
     * @param exception 异常对象
     * @return 失败响应
     */
    @ExceptionHandler(RuntimeException.class)
    public ApiResult<Void> handleRuntimeException(RuntimeException exception) {
        return ApiResult.failed(exception.getMessage());
    }
}
