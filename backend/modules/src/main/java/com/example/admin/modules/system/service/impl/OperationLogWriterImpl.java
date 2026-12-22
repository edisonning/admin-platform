package com.example.admin.modules.system.service.impl;

import com.example.admin.framework.audit.OperationLogEntry;
import com.example.admin.framework.audit.OperationLogWriter;
import com.example.admin.modules.system.mapper.OperationLogMapper;
import org.springframework.stereotype.Service;

@Service
public class OperationLogWriterImpl implements OperationLogWriter {
    private final OperationLogMapper mapper;

    public OperationLogWriterImpl(OperationLogMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void write(OperationLogEntry entry) {
        mapper.insert(entry);
    }
}
