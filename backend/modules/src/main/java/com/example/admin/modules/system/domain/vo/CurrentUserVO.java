package com.example.admin.modules.system.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

public record CurrentUserVO(@Schema(requiredMode = REQUIRED) long id,
                            @Schema(requiredMode = REQUIRED) String username,
                            @Schema(requiredMode = REQUIRED) String nickname,
                            @Schema(requiredMode = REQUIRED) List<String> roles,
                            @Schema(requiredMode = REQUIRED) List<String> permissions) {}
