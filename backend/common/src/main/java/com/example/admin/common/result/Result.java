package com.example.admin.common.result;

import com.example.admin.common.error.ErrorCode;

public record Result<T>(int code, String message, T data, String traceId) {
    public static Result<Void> failure(ErrorCode error, String traceId) {
        return new Result<>(error.code(), error.message(), null, traceId);
    }

    public static <T> Result<T> success(T data, String traceId) {
        return new Result<>(0, "操作成功", data, traceId);
    }
}
