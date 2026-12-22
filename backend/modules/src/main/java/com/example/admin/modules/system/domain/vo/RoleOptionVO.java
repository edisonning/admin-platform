package com.example.admin.modules.system.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

public record RoleOptionVO(@Schema(requiredMode = REQUIRED) Long id,
                           @Schema(requiredMode = REQUIRED) String code,
                           @Schema(requiredMode = REQUIRED) String name) {}
