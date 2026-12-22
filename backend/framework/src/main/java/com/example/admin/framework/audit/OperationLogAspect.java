package com.example.admin.framework.audit;

import com.example.admin.framework.audit.annotation.OperationLog;
import com.example.admin.framework.security.context.LoginUserContext;
import com.example.admin.framework.web.filter.TraceIdFilter;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

@Aspect
@Component
public class OperationLogAspect {
    private static final Logger log = LoggerFactory.getLogger(OperationLogAspect.class);
    private final LoginUserContext context;
    private final OperationLogWriter writer;
    private final Executor executor;

    public OperationLogAspect(LoginUserContext context, OperationLogWriter writer,
                              @Qualifier("auditExecutor") Executor executor) {
        this.context = context;
        this.writer = writer;
        this.executor = executor;
    }

    @Around("@annotation(operation)")
    public Object record(ProceedingJoinPoint invocation, OperationLog operation) throws Throwable {
        long operatorId = context.current().id();
        String traceId = TraceIdFilter.current();
        var occurredAt = LocalDateTime.now(ZoneOffset.UTC);
        long start = System.nanoTime();
        boolean succeeded = false;
        try {
            Object result = invocation.proceed();
            succeeded = true;
            return result;
        } finally {
            long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            var entry = new OperationLogEntry(operatorId, operation.value(), traceId, succeeded, occurredAt, durationMs);
            try {
                executor.execute(() -> persist(entry));
            } catch (RuntimeException ex) {
                log.warn("Operation log submission failed for {}: {}", entry.operationName(), ex.getClass().getName());
            }
        }
    }

    private void persist(OperationLogEntry entry) {
        try {
            writer.write(entry);
        } catch (RuntimeException ex) {
            log.warn("Operation log write failed for {}: {}", entry.operationName(), ex.getClass().getName());
        }
    }
}
