package com.example.admin.modules.system.domain.dto;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.util.List;

import static com.example.admin.framework.openapi.OpenApiConfig.POSITIVE_ID_DESCRIPTION;
import static com.example.admin.framework.openapi.OpenApiConfig.POSITIVE_ID_PATTERN;

public record CreateUserDTO(
        @NotBlank @Size(min = 1, max = 64)
        @Schema(description = "至少包含一个非空白字符（按 Java Character.isWhitespace 判定），最多 64 个 UTF-16 代码单元。") String username,
        @NotBlank @Size(min = 1, max = 80)
        @Schema(description = "至少包含一个非空白字符（按 Java Character.isWhitespace 判定），最多 80 个 UTF-16 代码单元。") String nickname,
        @NotBlank @Size(min = 1, max = 72) @Schema(format = "password", accessMode = Schema.AccessMode.WRITE_ONLY,
                description = "至少包含一个非空白字符（按 Java Character.isWhitespace 判定），JSON 解码后原值按 UTF-8 编码 12 至 72 字节。") String password,
        @JsonDeserialize(contentUsing = RoleIdDeserializer.class)
        @ArraySchema(uniqueItems = true, schema = @Schema(pattern = POSITIVE_ID_PATTERN, description = POSITIVE_ID_DESCRIPTION),
                arraySchema = @Schema(description = "省略或空数组创建无角色账号；非空仅限 admin。角色须存在，按 ID 数值判重，重复或无效则整单拒绝。"))
        List<@NotNull @Positive Long> roleIds) {
    @Override
    public String toString() {
        return "CreateUserDTO[credentials redacted]";
    }
}
