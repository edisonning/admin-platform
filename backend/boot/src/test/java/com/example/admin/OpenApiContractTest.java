package com.example.admin;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.cfg.JsonNodeFeature;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;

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
