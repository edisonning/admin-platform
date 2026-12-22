package com.example.admin.modules.system.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CreateUserDTO(
        @NotBlank @Size(max = 64) String username,
        @NotBlank @Size(max = 80) String nickname,
        @NotBlank @Size(max = 72) @Schema(format = "password", accessMode = Schema.AccessMode.WRITE_ONLY,
                description = "UTF-8 编码 12 至 72 字节") String password,
        List<@NotNull @Positive Long> roleIds) {
    @Override
    public String toString() {
        return "CreateUserDTO[credentials redacted]";
    }
}
