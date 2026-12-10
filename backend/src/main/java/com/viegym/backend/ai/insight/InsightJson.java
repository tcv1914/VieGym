package com.viegym.backend.ai.insight;

import java.math.BigDecimal;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Đọc/ghi JSON của ai_insights và đọc an toàn kết quả AI (không ném lỗi khi thiếu/sai kiểu). */
@Component
public class InsightJson {
    private final ObjectMapper mapper;

    public InsightJson(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public String write(Object value) {
        return value == null ? null : mapper.writeValueAsString(value);
    }

    public <T> T read(String json, Class<T> type) {
        return mapper.readValue(json, type);
    }

    public JsonNode tree(Object value) {
        return mapper.valueToTree(value);
    }

    /** Chuỗi đã strip, null nếu thiếu/không phải chuỗi/rỗng. */
    static String text(JsonNode node, String field) {
        JsonNode v = node == null ? null : node.get(field);
        if (v == null || !v.isString()) {
            return null;
        }
        String s = v.asString().strip();
        return s.isEmpty() ? null : s;
    }

    /** Số nguyên; null nếu thiếu hoặc không phải số nguyên. */
    static Integer integer(JsonNode node, String field) {
        JsonNode v = node == null ? null : node.get(field);
        if (v == null || !v.isNumber()) {
            return null;
        }
        if (v.isIntegralNumber()) {
            return v.canConvertToInt() ? v.asInt() : null;
        }
        BigDecimal d = v.decimalValue();
        return d.stripTrailingZeros().scale() <= 0 ? d.intValue() : null;
    }

    static BigDecimal decimal(JsonNode node, String field) {
        JsonNode v = node == null ? null : node.get(field);
        return v == null || !v.isNumber() ? null : v.decimalValue();
    }

    static String truncate(String value, int max) {
        if (value == null || value.codePointCount(0, value.length()) <= max) {
            return value;
        }
        int end = value.offsetByCodePoints(0, max - 1);
        return value.substring(0, end).stripTrailing() + "…";
    }
}
