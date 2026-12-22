package com.example.admin.common.error;

public enum CommonErrorCode implements ErrorCode {
    BAD_REQUEST(400, 40001, "请求参数不合法"),
    UNAUTHENTICATED(401, 40101, "登录已失效，请重新登录"),
    INVALID_CREDENTIALS(401, 40102, "账号或密码错误"),
    FORBIDDEN(403, 40301, "操作权限不足"),
    NOT_FOUND(404, 40401, "资源不存在"),
    METHOD_NOT_ALLOWED(405, 40501, "请求方法不支持"),
    CONFLICT(409, 40901, "数据冲突"),
    DUPLICATE_REQUEST(409, 40902, "请勿重复提交"),
    UNSUPPORTED_MEDIA_TYPE(415, 41501, "不支持的媒体类型"),
    RATE_LIMITED(429, 42901, "请求过于频繁，请稍后重试"),
    INTERNAL_ERROR(500, 50001, "系统异常，请稍后重试");

    private final int httpStatus;
    private final int code;
    private final String message;

    CommonErrorCode(int httpStatus, int code, String message) {
        this.httpStatus = httpStatus;
        this.code = code;
        this.message = message;
    }

    /** Framework 4xx responses use the primary code, never a more specific business failure. */
    public static ErrorCode forClientStatus(int status) {
        if (status < 400 || status >= 500) throw new IllegalArgumentException("Expected HTTP 4xx");
        return switch (status) {
            case 400 -> BAD_REQUEST;
            case 401 -> UNAUTHENTICATED;
            case 403 -> FORBIDDEN;
            case 404 -> NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            case 409 -> CONFLICT;
            case 415 -> UNSUPPORTED_MEDIA_TYPE;
            case 429 -> RATE_LIMITED;
            default -> new OtherClientError(status);
        };
    }

    private record OtherClientError(int httpStatus) implements ErrorCode {
        @Override public int code() { return httpStatus * 100 + 1; }
        @Override public String message() { return "请求失败"; }
    }

    @Override public int httpStatus() { return httpStatus; }
    @Override public int code() { return code; }
    @Override public String message() { return message; }
}
