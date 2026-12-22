package com.example.admin.modules.system.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateUserDTO(
        @NotBlank @Size(max = 80) String nickname,
        @Schema(description = "省略时保留原角色，空数组清空角色") List<@NotNull @Positive Long> roleIds) {}
