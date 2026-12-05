package com.xyjs.config;

import com.xyjs.dto.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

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

    /**
     * 捕获请求参数/路径变量类型转换失败（如把 /user/login 中的 login 当成 Long id），返回 400 而非 500
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        log.warn("参数类型不匹配，name={}, value={}", e.getName(), e.getValue());
        return Result.fail("请求参数类型错误：" + e.getName());
    }

    /**
     * 上传内容超过 Spring Multipart 限制时返回 413，而不是笼统的 500。
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.PAYLOAD_TOO_LARGE)
    public Result handleMaxUploadSize(MaxUploadSizeExceededException e) {
        log.warn("上传文件超过大小限制：{}", e.getMessage());
        return Result.fail("上传文件过大");
    }
}
