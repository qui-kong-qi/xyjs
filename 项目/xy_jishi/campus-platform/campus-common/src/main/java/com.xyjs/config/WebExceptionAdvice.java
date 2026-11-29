package com.xyjs.config;

import com.xyjs.dto.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理：捕获异常并统一返回失败结果。
 */
@Slf4j
@RestControllerAdvice
public class WebExceptionAdvice {

    /**
     * 捕获运行时异常，记录日志并返回友好提示
     */
    @ExceptionHandler(RuntimeException.class)
    public Result handleRuntimeException(RuntimeException e) {
        log.error(e.toString(), e);
        return Result.fail("服务器异常");
    }
}
