package com.example.admin.modules.system.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginDTO(
        @NotBlank @Size(min = 1, max = 64) String username,
        @NotBlank @Size(min = 1, max = 72) @Schema(format = "password", accessMode = Schema.AccessMode.WRITE_ONLY)
        String password) {
    @Override
    public String toString() {
        return "LoginDTO[credentials redacted]";
    }
}
