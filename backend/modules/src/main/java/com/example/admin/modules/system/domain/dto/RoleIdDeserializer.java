package com.example.admin.modules.system.domain.dto;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

public final class RoleIdDeserializer extends ValueDeserializer<Long> {
    @Override
    public Long deserialize(JsonParser parser, DeserializationContext context) {
        if (!parser.hasToken(JsonToken.VALUE_NUMBER_FLOAT)) {
            return context.readValue(parser, Long.class);
        }
        // Read the decimal token directly: a double or coerced Long can already have lost digits.
        try {
            return parser.getDecimalValue().longValueExact();
        } catch (ArithmeticException invalid) {
            return context.reportInputMismatch(Long.class, "角色 ID 必须是 Long 范围内的整数");
        }
    }
}
