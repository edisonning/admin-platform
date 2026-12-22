package com.example.admin;

import com.example.fixture.ContractFixture;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@Import(ContractFixture.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WebContractTest extends IntegrationTest {
    @Autowired MockMvc mvc;

    @Test
    void unsafeTraceIdsAreReplacedAndRemovedAfterTheRequest() throws Exception {
        var response = mvc.perform(get("/api/v1/health").header("X-Trace-Id", "unsafe id"))
                .andExpect(status().isOk()).andReturn().getResponse();
        String id = response.getHeader("X-Trace-Id");
        assertThat(id).matches("[a-f0-9]{32}");
        assertThat(response.getContentAsString()).contains(id);
        assertThat(MDC.get("traceId")).isNull();
    }

    @Test
    void pageKeepsLargeNumbersExactAndTimeFormatsDistinct() throws Exception {
        mvc.perform(get("/api/v1/fixture"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].id").isString())
                .andExpect(jsonPath("$.data.records[0].id").value("9223372036854775807"))
                .andExpect(jsonPath("$.data.records[0].serial").isString())
                .andExpect(jsonPath("$.data.records[0].serial").value("1234567890123456789012345"))
                .andExpect(jsonPath("$.data.records[0].day").value("2026-01-02"))
                .andExpect(jsonPath("$.data.records[0].createdAt").value("2026-01-02 03:04:05"))
                .andExpect(jsonPath("$.data.records[0].at").value("2026-01-02T03:04:05Z"))
                .andExpect(jsonPath("$.data.total").isString())
                .andExpect(jsonPath("$.data.total").value("120"))
                .andExpect(jsonPath("$.data.pageNum").isNumber())
                .andExpect(jsonPath("$.data.pageSize").value(20));
    }

    @Test
    void schemaMatchesNestedPageAndWireTypes() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.Item.properties.id.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.Item.properties.serial.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.Item.properties.createdAt.format").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.Item.properties.createdAt.example").value("2026-01-02 03:04:05"))
                .andExpect(jsonPath("$.components.schemas.PageResultItem.properties.total.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.PageResultItem.properties.records.items['$ref']")
                        .value("#/components/schemas/Item"))
                .andExpect(jsonPath("$.components.schemas.ResultPageResultItem.properties.data['$ref']")
                        .value("#/components/schemas/PageResultItem"))
                .andExpect(jsonPath("$.components.schemas.Input.required[0]").value("name"));
    }

    @Test
    void localTimeRoundTrips() throws Exception {
        mvc.perform(post("/api/v1/fixture").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"test","createdAt":"2026-01-02 03:04:05"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.createdAt").value("2026-01-02 03:04:05"));
    }

    @Test
    void healthRespondsWithoutExternalInfrastructure() throws Exception {
        mvc.perform(get("/api/v1/health").header("X-Trace-Id", "trace-123"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Trace-Id", "trace-123"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("操作成功"))
                .andExpect(jsonPath("$.data.status").value("UP"))
                .andExpect(jsonPath("$.traceId").value("trace-123"));
    }
}
