package com.example.fixture;

import com.example.admin.common.error.CommonErrorCode;
import com.example.admin.common.exception.BusinessException;
import com.example.admin.framework.audit.annotation.OperationLog;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AuditFixture {
    // The second test-only route deliberately falls outside the /api/** login interceptor.
    @PostMapping({"/api/v1/probe/audit", "/probe/audit"})
    @OperationLog("测试写入")
    public String write(@RequestBody String body, @RequestParam boolean fail) {
        if (fail) throw new BusinessException(CommonErrorCode.CONFLICT);
        return "private-response-" + body;
    }
}
