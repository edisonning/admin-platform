package com.example.admin.common.error;

public interface ErrorCode {
    int httpStatus();
    int code();
    String message();
}
