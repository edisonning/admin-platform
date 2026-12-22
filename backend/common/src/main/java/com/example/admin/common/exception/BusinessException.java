package com.example.admin.common.exception;

import com.example.admin.common.error.ErrorCode;

public final class BusinessException extends RuntimeException {
    private final ErrorCode error;

    public BusinessException(ErrorCode error) {
        super(error.message());
        this.error = error;
    }

    public ErrorCode error() {
        return error;
    }
}
