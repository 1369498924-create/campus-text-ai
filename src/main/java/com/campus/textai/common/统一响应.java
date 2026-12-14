package com.campus.textai.common;

import java.io.Serializable;

/**
 * 统一响应体：所有接口返回 {code, msg, data, traceId}
 */
public class 统一响应<T> implements Serializable {

    private int code;
    private String msg;
    private T data;
    private String traceId;
    private long costMs;

    public 统一响应() {
    }

    public 统一响应(int code, String msg, T data) {
        this.code = code;
        this.msg = msg;
        this.data = data;
    }

    public static <T> 统一响应<T> ok(T data) {
        return new 统一响应<>(0, "success", data);
    }

    public static <T> 统一响应<T> ok(T data, long costMs) {
        统一响应<T> r = new 统一响应<>(0, "success", data);
        r.costMs = costMs;
        return r;
    }

    public static <T> 统一响应<T> fail(int code, String msg) {
        return new 统一响应<>(code, msg, null);
    }

    public int getCode() {
        return code;
    }

    public void setCode(int code) {
        this.code = code;
    }

    public String getMsg() {
        return msg;
    }

    public void setMsg(String msg) {
        this.msg = msg;
    }

    public T getData() {
        return data;
    }

    public void setData(T data) {
        this.data = data;
    }

    public String getTraceId() {
        return traceId;
    }

    public void setTraceId(String traceId) {
        this.traceId = traceId;
    }

    public long getCostMs() {
        return costMs;
    }

    public void setCostMs(long costMs) {
        this.costMs = costMs;
    }
}
