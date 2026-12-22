package com.example.admin.common.result;

import java.util.List;

public record PageResult<T>(List<T> records, long total, int pageNum, int pageSize) {
    public PageResult {
        records = List.copyOf(records);
    }
}
