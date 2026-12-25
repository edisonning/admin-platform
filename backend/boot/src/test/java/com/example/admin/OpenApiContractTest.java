package com.example.admin;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.cfg.JsonNodeFeature;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OpenApiContractTest extends IntegrationTest {
    @Autowired MockMvc mvc;

    @Test
    void userManagementDeclaresStringIdsAndProtectedWrites() throws Exception {
        String root = "$.paths['/api/v1/system/users']";
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.CurrentUserVO.properties.roles.items.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.UserDetailVO.properties.roleIds.items.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.CreateUserDTO.properties.roleIds.items.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.UserVO.properties.id.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.PageResultUserVO.properties.total.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.ResultLong.properties.data.type").value("string"))
                .andExpect(jsonPath(root + ".post.parameters[0].name").value("Idempotency-Key"))
                .andExpect(jsonPath(root + ".post.responses['409']").exists())
                .andExpect(jsonPath(root + ".post.responses['429']").exists())
                .andExpect(jsonPath(root + ".get.responses['403']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/system/users/{id}'].get.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/probe/write']").doesNotExist());
    }

    @Test
    void userPathIdsHaveStringConstraints() throws Exception {
        var paths = publicDocument().get("paths");
        for (String method : List.of("get", "put", "delete", "patch")) {
            String path = "/api/v1/system/users/{id}" + (method.equals("patch") ? "/status" : "");
            var parameter = paths.get(path).get(method).get("parameters").get(0);
            assertThat(parameter.get("in").asString()).isEqualTo("path");
            assertThat(parameter.get("name").asString()).isEqualTo("id");
            assertPositiveId(parameter.get("schema"));
        }
    }

    @Test
    void userRoleIdsAreUnique() throws Exception {
        var schemas = publicDocument().at("/components/schemas");
        for (String dto : List.of("CreateUserDTO", "UpdateUserDTO")) {
            var roles = schemas.get(dto).at("/properties/roleIds");
            assertThat(roles.path("uniqueItems").asBoolean(false)).isTrue();
            assertPositiveId(roles.get("items"));
            assertThat(roles.get("description").asString()).contains("admin", "省略", "空数组", "重复")
                    .contains(dto.equals("CreateUserDTO") ? "无角色" : "保留");
        }
    }

    @Test
    void requiredTextDistinguishesNonBlankFromByteLimits() throws Exception {
        var schemas = publicDocument().at("/components/schemas");
        for (String dto : List.of("LoginDTO", "CreateUserDTO", "UpdateUserDTO")) {
            var schema = schemas.get(dto);
            var required = schema.get("required").valueStream().map(JsonNode::asString).toList();
            var fields = switch (dto) {
                case "LoginDTO" -> List.of("username", "password");
                case "CreateUserDTO" -> List.of("username", "nickname", "password");
                default -> List.of("nickname");
            };
            assertThat(required).containsExactlyInAnyOrderElementsOf(fields);
            for (String field : fields) {
                var property = schema.get("properties").get(field);
                assertThat(property.path("type").asString()).isEqualTo("string");
                assertThat(property.path("minLength").asInt(-1)).as(dto + "." + field).isOne();
                String description = property.path("description").asString("");
                assertThat(description).as(dto + "." + field).contains("非空白", "Character.isWhitespace");
                if (field.equals("password")) {
                    assertThat(property.path("writeOnly").asBoolean(false)).isTrue();
                    assertThat(property.path("format").asString()).isEqualTo("password");
                    assertThat(description).contains("原值", "UTF-8", dto.equals("LoginDTO") ? "最多 72 字节" : "12 至 72 字节");
                } else {
                    assertThat(description).contains("UTF-16");
                    assertThat(property.path("maxLength").asInt()).isEqualTo(field.equals("username") ? 64 : 80);
                }
            }
        }
    }

    private JsonNode publicDocument() throws Exception {
        var response = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn().getResponse();
        return JsonMapper.builder().build().readTree(response.getContentAsByteArray());
    }

    private static void assertPositiveId(JsonNode schema) {
        assertThat(schema.get("type").asString()).isEqualTo("string");
        assertThat(schema.has("exclusiveMinimum")).isFalse();
        assertThat(schema.has("minimum")).isFalse();
        String pattern = schema.path("pattern").asString("");
        assertThat(pattern).startsWith("^").endsWith("$");
        for (String id : List.of("1", "9007199254740993", "9223372036854775807")) assertThat(id).matches(pattern);
        for (String id : List.of("", "0", "-1", "bad", "12345678901234567890")) assertThat(id).doesNotMatch(pattern);
        assertThat(schema.get("description").asString()).contains("9223372036854775807");
    }

    @Test
    void publicContractMatchesCheckedInSnapshot() throws Exception {
        var response = mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.servers[0].url").value("/"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.security").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.responses['200'].content['application/json'].schema['$ref']")
                        .value("#/components/schemas/ResultLoginVO"))
                .andExpect(jsonPath("$.paths['/api/v1/auth/me'].get.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/api/v1/auth/me'].get.responses['401']").exists())
                .andExpect(jsonPath("$.components.schemas.LoginDTO.properties.password.writeOnly").value(true))
                .andExpect(jsonPath("$.components.schemas.LoginDTO.properties.password.minLength").value(1))
                .andExpect(jsonPath("$.components.schemas.CurrentUserVO.properties.id.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.LoginVO.properties.expiresIn.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.CurrentUserVO.properties.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/fixture']").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/health'].get.responses['200'].content['application/json'].schema['$ref']")
                        .value("#/components/schemas/ResultHealth"))
                .andExpect(jsonPath("$.components.schemas.ResultHealth.required")
                        .value(containsInAnyOrder("code", "message", "data", "traceId")))
                .andExpect(jsonPath("$.components.schemas.Health.required[0]").value("status"))
                .andReturn().getResponse();

        var mapper = JsonMapper.builder().enable(JsonNodeFeature.WRITE_PROPERTIES_SORTED).build();
        var document = mapper.readTree(response.getContentAsByteArray());
        String snapshot = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(document)
                .replace("\r\n", "\n") + "\n";
        Path generated = Path.of("target", "contract", "openapi.json");
        Files.createDirectories(generated.getParent());
        Files.writeString(generated, snapshot);
        if (!Boolean.getBoolean("contract.export")) {
            Path committed = Path.of("..", "..", "contracts", "openapi.json");
            assertThat(committed).as("缺少契约，运行 ./mvnw verify -Popenapi-export").exists();
            assertThat(Files.readString(committed).replace("\r\n", "\n"))
                    .as("契约已变更，请核对后运行 ./mvnw verify -Popenapi-export")
                    .isEqualTo(snapshot);
        }
    }
}
