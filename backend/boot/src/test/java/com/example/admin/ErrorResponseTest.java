package com.example.admin;

import com.example.fixture.ContractFixture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(ContractFixture.class)
@ExtendWith(OutputCaptureExtension.class)
class ErrorResponseTest extends IntegrationTest {
    @Autowired MockMvc mvc;

    @ParameterizedTest
    @ValueSource(strings = {"{", "{\"name\":\" \"}", "{\"name\":\"x\",\"createdAt\":\"2026-02-30 00:00:00\"}"})
    void badInputGetsAStableError(String body) throws Exception {
        mvc.perform(post("/api/v1/fixture").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void conflictKeepsBusinessCodeAndHttpStatus() throws Exception {
        mvc.perform(get("/api/v1/fixture/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901))
                .andExpect(jsonPath("$.message").value("数据冲突"));
    }

    @Test
    void missingResourceKeeps404() throws Exception {
        mvc.perform(get("/api/v1/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
    }

    @ParameterizedTest
    @CsvSource({"401, 40101", "403, 40301", "409, 40901", "429, 42901", "422, 42201"})
    void mvcClientErrorsKeepTheirOwnStatusAndCode(int httpStatus, int code) throws Exception {
        mvc.perform(get("/api/v1/fixture/client-error/{status}", httpStatus))
                .andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void unsupportedMethodKeepsAllowedMethodsAndTrace() throws Exception {
        mvc.perform(put("/api/v1/fixture").header("X-Trace-Id", "trace-405"))
                .andExpectAll(status().isMethodNotAllowed(),
                        jsonPath("$.code").value(40501),
                        header().string("Allow", allOf(containsString("GET"), containsString("POST"))),
                        header().string("X-Trace-Id", "trace-405"),
                        jsonPath("$.traceId").value("trace-405"));
    }

    @Test
    void unsupportedMediaTypeKeepsAcceptedTypesAndTrace() throws Exception {
        mvc.perform(post("/api/v1/fixture").contentType(MediaType.TEXT_PLAIN).content("not json")
                        .header("X-Trace-Id", "trace-415"))
                .andExpectAll(status().isUnsupportedMediaType(),
                        jsonPath("$.code").value(41501),
                        header().string("Accept", containsString("application/json")),
                        header().string("X-Trace-Id", "trace-415"),
                        jsonPath("$.traceId").value("trace-415"));
    }

    @Test
    void unexpectedFailureHasTraceButNoSensitiveDetails(CapturedOutput output) throws Exception {
        mvc.perform(get("/api/v1/fixture/failure").header("X-Trace-Id", "trace-500"))
                .andExpect(status().isInternalServerError())
                .andExpect(header().string("X-Trace-Id", "trace-500"))
                .andExpect(jsonPath("$.code").value(50001))
                .andExpect(jsonPath("$.traceId").value("trace-500"))
                .andExpect(content().string(not(containsString("secret"))))
                .andExpect(content().string(not(containsString("fixture-cause-token"))))
                .andExpect(content().string(not(containsString("IllegalArgumentException"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))));
        assertThat(MDC.get("traceId")).isNull();
        assertThat(output.getAll())
                .doesNotContain("database password", "secret", "fixture-cause-token")
                .containsPattern("ERROR .*trace-500.*GlobalExceptionHandler.*IllegalStateException.*IllegalArgumentException");
    }
}
