package com.example.admin.modules.system.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

public record UserDetailVO(@Schema(requiredMode = REQUIRED) Long id,
                           @Schema(requiredMode = REQUIRED) String username,
                           @Schema(requiredMode = REQUIRED) String nickname,
                           @Schema(requiredMode = REQUIRED) boolean enabled,
                           @Schema(requiredMode = REQUIRED) List<Long> roleIds) {}
