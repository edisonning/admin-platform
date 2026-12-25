package com.example.admin.framework.openapi;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaIgnore;
import com.example.admin.framework.web.WriteProtectionAspect;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.servers.Server;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.customizers.ParameterCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.math.BigInteger;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {
    public static final String POSITIVE_ID_PATTERN = "^[1-9][0-9]{0,18}$";
    public static final String POSITIVE_ID_DESCRIPTION = "正整数十进制字符串，最大 9223372036854775807；上限由服务端校验";

    @Target(ElementType.PARAMETER)
    @Retention(RetentionPolicy.RUNTIME)
    public @interface PositiveId {}

    @Bean
    ParameterCustomizer positiveIdParameters() {
        return (parameter, methodParameter) -> {
            // Springdoc otherwise applies a numeric @Positive bound to a string schema.
            if (methodParameter.hasParameterAnnotation(PositiveId.class)) {
                parameter.setSchema(new StringSchema().pattern(POSITIVE_ID_PATTERN).description(POSITIVE_ID_DESCRIPTION));
            }
            return parameter;
        };
    }

    @Bean
    OpenApiCustomizer responseEnvelopes() {
        // The shared records stay free of documentation annotations and dependencies.
        return api -> api.getComponents().getSchemas().forEach(OpenApiConfig::requireEnvelopeFields);
    }

    private static void requireEnvelopeFields(String name, Schema<?> schema) {
        List<String> fields;
        if (name.startsWith("Result")) {
            fields = List.of("code", "message", "data", "traceId");
        } else if (name.startsWith("PageResult")) {
            fields = List.of("records", "total", "pageNum", "pageSize");
        } else {
            return;
        }
        if (schema.getProperties() != null && schema.getProperties().keySet().containsAll(fields)) {
            schema.setRequired(fields);
        }
    }

    @Bean
    OperationCustomizer authenticationContract() {
        return (operation, handler) -> {
            if (!handler.hasMethodAnnotation(SaIgnore.class) && !handler.getBeanType().isAnnotationPresent(SaIgnore.class)) {
                operation.addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
                operation.getResponses().addApiResponse("401", errorResponse("登录已失效"));
            }
            if (handler.hasMethodAnnotation(SaCheckPermission.class)) {
                operation.getResponses().addApiResponse("403", errorResponse("操作权限不足"));
                var mapping = handler.getMethodAnnotation(RequestMapping.class);
                boolean write = mapping != null && Arrays.stream(mapping.method())
                        .map(RequestMethod::name).anyMatch(WriteProtectionAspect::protects);
                if (write || operation.getParameters() != null) {
                    operation.getResponses().addApiResponse("400", errorResponse("请求参数不合法"));
                }
                if (operation.getParameters() != null && operation.getParameters().stream()
                        .anyMatch(parameter -> "path".equals(parameter.getIn()))) {
                    operation.getResponses().addApiResponse("404", errorResponse("资源不存在"));
                }
                if (write) describeWriteWindow(operation);
            }
            return operation;
        };
    }

    private static void describeWriteWindow(Operation operation) {
        operation.addParametersItem(new HeaderParameter().name(WriteProtectionAspect.HEADER)
                .required(false).description("每次独立操作生成新键；同一账号、同一操作 30 秒内不可复用")
                .schema(new StringSchema().pattern(WriteProtectionAspect.KEY_PATTERN)));
        operation.getResponses().addApiResponse("409", errorResponse("数据冲突或重复提交"));
        operation.getResponses().addApiResponse("429", errorResponse("请求频率超限"));
    }

    private static ApiResponse errorResponse(String message) {
        return new ApiResponse().description(message).content(new Content().addMediaType("application/json",
                new MediaType().schema(new Schema<>().$ref("#/components/schemas/ResultError"))));
    }

    @Bean
    OpenAPI adminApi() {
        SpringDocUtils.getConfig()
                .replaceWithClass(Long.class, String.class)
                .replaceWithClass(long.class, String.class)
                .replaceWithClass(BigInteger.class, String.class)
                .replaceWithSchema(LocalDateTime.class, new StringSchema().example("2026-01-02 03:04:05"));
        return new OpenAPI().info(new Info().title("Admin Platform API").version("v1"))
                .addServersItem(new Server().url("/"))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer"))
                        .addSchemas("ResultError", new ObjectSchema()
                                .addProperty("code", new IntegerSchema())
                                .addProperty("message", new StringSchema())
                                .addProperty("data", new Schema<>().types(Set.of("null")))
                                .addProperty("traceId", new StringSchema())));
    }
}
