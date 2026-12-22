package com.example.admin.modules.system.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

public record LoginVO(@Schema(requiredMode = REQUIRED) String token,
                      @Schema(requiredMode = REQUIRED, description = "有效期（秒）") long expiresIn) {
    @Override
    public String toString() {
        return "LoginVO[token redacted]";
    }
}
