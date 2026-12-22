package com.example.admin.framework.web.exception;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.exception.NotRoleException;
import com.example.admin.common.error.ErrorCode;
import com.example.admin.common.exception.BusinessException;
import com.example.admin.common.result.Result;
import com.example.admin.framework.web.filter.TraceIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import static com.example.admin.common.error.CommonErrorCode.*;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<Result<Void>> invalidInput() {
        return failure(BAD_REQUEST);
    }

    @ExceptionHandler(NotLoginException.class)
    ResponseEntity<Result<Void>> notLoggedIn() {
        return failure(UNAUTHENTICATED);
    }

    @ExceptionHandler({NotPermissionException.class, NotRoleException.class})
    ResponseEntity<Result<Void>> forbidden() {
        return failure(FORBIDDEN);
    }

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<Result<Void>> businessError(BusinessException exception) {
        return failure(exception.error());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Result<Void>> handle(Exception exception) {
        if (exception instanceof ErrorResponse error && error.getStatusCode().is4xxClientError()) {
            ErrorCode code = forClientStatus(error.getStatusCode().value());
            return ResponseEntity.status(code.httpStatus()).headers(error.getHeaders())
                    .body(Result.failure(code, TraceIdFilter.current()));
        }
        Throwable cause = exception.getCause();
        log.error("未处理的请求异常 type={} causeType={}", exception.getClass().getName(),
                cause == null ? "none" : cause.getClass().getName());
        return failure(INTERNAL_ERROR);
    }

    private ResponseEntity<Result<Void>> failure(ErrorCode code) {
        return ResponseEntity.status(code.httpStatus()).body(Result.failure(code, TraceIdFilter.current()));
    }
}
