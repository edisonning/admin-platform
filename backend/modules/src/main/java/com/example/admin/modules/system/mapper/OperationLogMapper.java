package com.example.admin.modules.system.mapper;

import com.example.admin.framework.audit.OperationLogEntry;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface OperationLogMapper {
    void insert(OperationLogEntry entry);
}
