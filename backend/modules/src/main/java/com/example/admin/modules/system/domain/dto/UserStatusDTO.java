package com.example.admin.modules.system.domain.dto;

import jakarta.validation.constraints.NotNull;

public record UserStatusDTO(@NotNull Boolean enabled) {}
