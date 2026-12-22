package com.example.admin.modules.system.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

public record MenuVO(@Schema(requiredMode = REQUIRED) long id,
                     @Schema(requiredMode = REQUIRED) String title,
                     @Schema(requiredMode = REQUIRED) String routeName) {}
