package com.example.admin.framework.openapi;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

// The API-only springdoc starter does not provide Swagger UI's discovery endpoint.
@Profile("dev & !prod")
@RestController
public class Knife4jConfigController {
    @GetMapping("/v3/api-docs/swagger-config")
    public Map<String, String> configuration() {
        return Map.of("url", "/v3/api-docs");
    }
}
