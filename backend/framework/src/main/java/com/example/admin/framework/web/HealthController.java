package com.example.admin.framework.web;

import cn.dev33.satoken.annotation.SaIgnore;
import com.example.admin.common.result.Result;
import com.example.admin.framework.web.filter.TraceIdFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {
    public record Health(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String status) {}

    @SaIgnore
    @Operation(operationId = "getHealth", summary = "应用存活检查")
    @GetMapping("/api/v1/health")
    public Result<Health> health() {
        return Result.success(new Health("UP"), TraceIdFilter.current());
    }
}
