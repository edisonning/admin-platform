package com.example.fixture;

import cn.dev33.satoken.annotation.SaCheckPermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ProtectedFixture {
    @SaCheckPermission("system:user:add")
    @PostMapping("/api/v1/probe/write")
    public boolean write() {
        return true;
    }

    @SaCheckPermission("system:user:list")
    @GetMapping("/api/v1/probe/list")
    public boolean list() {
        return true;
    }
}
