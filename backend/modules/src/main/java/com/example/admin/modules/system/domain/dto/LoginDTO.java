package com.example.admin.modules.system.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginDTO(
        @NotBlank @Size(min = 1, max = 64)
        @Schema(description = "至少包含一个非空白字符（按 Java Character.isWhitespace 判定），最多 64 个 UTF-16 代码单元。") String username,
        @NotBlank @Size(min = 1, max = 72) @Schema(format = "password", accessMode = Schema.AccessMode.WRITE_ONLY,
                description = "至少包含一个非空白字符（按 Java Character.isWhitespace 判定），JSON 解码后原值按 UTF-8 编码最多 72 字节，不适用新增密码的下限。") String password) {
    @Override
    public String toString() {
        return "LoginDTO[credentials redacted]";
    }
}
