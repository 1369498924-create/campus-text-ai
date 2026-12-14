package com.campus.textai.公共;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * 全局异常处理：把校验失败与运行异常统一成 统一响应
 */
@RestControllerAdvice
public class 全局异常处理 {

    private static final Logger log = LoggerFactory.getLogger(全局异常处理.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public 统一响应<Void> handleValid(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(FieldError::getDefaultMessage)
                .orElse("参数校验失败");
        return 统一响应.fail(400, msg);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public 统一响应<Void> handleIllegalArgument(IllegalArgumentException e) {
        String msg = e.getMessage();
        if (msg != null) {
            if (msg.contains("Page index must not be less than zero")) {
                msg = "页码不能小于 0";
            } else if (msg.contains("Page size must not be less than one")) {
                msg = "每页条数必须大于 0";
            }
        }
        return 统一响应.fail(400, msg == null ? "参数不合法" : msg);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public 统一响应<Void> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return 统一响应.fail(400, "参数格式错误：参数「" + e.getName() + "」应为数字");
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public 统一响应<Void> handleMissingParam(MissingServletRequestParameterException e) {
        return 统一响应.fail(400, "缺少必要参数：" + e.getParameterName());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public 统一响应<Void> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        return 统一响应.fail(405, "该接口不支持 " + e.getMethod() + " 请求，请检查请求方法");
    }

    @ExceptionHandler(IllegalStateException.class)
    public 统一响应<Void> handleIllegalState(IllegalStateException e) {
        log.warn("服务状态异常：{}", e.getMessage());
        return 统一响应.fail(503, e.getMessage());
    }

    /**
     * 静态资源不存在（最典型的就是浏览器自动请求 /favicon.ico）
     * <p>这不是接口故障，不该按 500 打印整段堆栈，只给 404 并记一行 debug
     */
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public 统一响应<Void> handleNoResource(org.springframework.web.servlet.resource.NoResourceFoundException e) {
        log.debug("静态资源不存在：{}", e.getResourcePath());
        return 统一响应.fail(404, "资源不存在：" + e.getResourcePath());
    }

    @ExceptionHandler(Exception.class)
    public 统一响应<Void> handleException(Exception e) {
        log.error("接口异常", e);
        String msg = e.getMessage();
        if (msg == null || msg.isBlank()) {
            msg = e.getClass().getSimpleName();
        }
        return 统一响应.fail(500, "服务异常：" + msg);
    }
}
