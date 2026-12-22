package com.example.admin.framework.audit;

public interface OperationLogWriter {
    void write(OperationLogEntry entry);
}
