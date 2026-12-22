package com.example.admin.framework.audit;

import java.time.LocalDateTime;

public record OperationLogEntry(long operatorId, String operationName, String traceId,
                                boolean succeeded, LocalDateTime occurredAt, long durationMs) {
}
