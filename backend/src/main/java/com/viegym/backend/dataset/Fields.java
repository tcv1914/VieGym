package com.viegym.backend.dataset;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import tools.jackson.databind.JsonNode;

/** Đọc trường của một item export; thiếu/sai kiểu → {@link Rejected} (chỉ loại bản ghi đó). */
final class Fields {
    private Fields() {
    }

    /** Bản ghi không hợp lệ: ghi lý do vào report, các bản ghi khác vẫn nhập. */
    static final class Rejected extends RuntimeException {
        Rejected(String reason) {
            super(reason, null, false, false);
        }
    }

    static String optStr(JsonNode item, String name, int maxLength) {
        JsonNode node = item.get(name);
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isString()) {
            throw new Rejected(name + " không phải chuỗi");
        }
        String value = node.asString().strip();
        if (value.isEmpty()) {
            return null;
        }
        if (value.length() > maxLength) {
            throw new Rejected(name + " dài quá " + maxLength + " ký tự");
        }
        return value;
    }

    static String reqStr(JsonNode item, String name, int maxLength) {
        String value = optStr(item, name, maxLength);
        if (value == null) {
            throw new Rejected("thiếu " + name);
        }
        return value;
    }

    static String reqEnum(JsonNode item, String name, List<String> allowed) {
        String value = reqStr(item, name, 40);
        if (!allowed.contains(value)) {
            throw new Rejected(name + " không hợp lệ: " + value);
        }
        return value;
    }

    static BigDecimal optDecimal(JsonNode item, String name) {
        JsonNode node = item.get(name);
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isNumber()) {
            throw new Rejected(name + " không phải số");
        }
        return node.decimalValue();
    }

    /** Số không âm, vừa NUMERIC(precision, 2). */
    static BigDecimal reqAmount(JsonNode item, String name, int precision) {
        BigDecimal value = optDecimal(item, name);
        if (value == null) {
            throw new Rejected("thiếu " + name);
        }
        value = value.setScale(2, java.math.RoundingMode.HALF_UP);
        checkAmount(name, value, precision);
        return value;
    }

    static void checkAmount(String name, BigDecimal value, int precision) {
        if (value.signum() < 0) {
            throw new Rejected(name + " âm");
        }
        if (value.compareTo(BigDecimal.TEN.pow(precision - 2)) >= 0) {
            throw new Rejected(name + " quá lớn");
        }
    }

    static boolean optBool(JsonNode item, String name, boolean fallback) {
        JsonNode node = item.get(name);
        if (node == null || node.isNull()) {
            return fallback;
        }
        if (!node.isBoolean()) {
            throw new Rejected(name + " không phải boolean");
        }
        return node.booleanValue();
    }

    /** Mảng chuỗi; null/thiếu → rỗng. Bỏ phần tử rỗng. */
    static List<String> strList(JsonNode item, String name) {
        JsonNode node = item.get(name);
        List<String> out = new ArrayList<>();
        if (node == null || node.isNull()) {
            return out;
        }
        if (!node.isArray()) {
            throw new Rejected(name + " không phải mảng");
        }
        for (JsonNode element : node) {
            if (!element.isString()) {
                throw new Rejected(name + " chứa phần tử không phải chuỗi");
            }
            String value = element.asString().strip();
            if (!value.isEmpty()) {
                out.add(value);
            }
        }
        return out;
    }

    static List<JsonNode> objList(JsonNode item, String name) {
        JsonNode node = item.get(name);
        if (node == null || node.isNull() || !node.isArray()) {
            throw new Rejected("thiếu mảng " + name);
        }
        List<JsonNode> out = new ArrayList<>();
        for (JsonNode element : node) {
            if (!element.isObject()) {
                throw new Rejected(name + " chứa phần tử không phải object");
            }
            out.add(element);
        }
        return out;
    }

    /** Cắt theo code point để không làm vỡ cặp surrogate. */
    static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        int end = value.offsetByCodePoints(0, value.codePointCount(0, maxLength));
        if (end > maxLength) {
            end = value.offsetByCodePoints(0, value.codePointCount(0, maxLength) - 1);
        }
        return value.substring(0, end).strip();
    }

    /** So sánh giá trị cột DB với giá trị mới; số so theo giá trị (120 == 120.00). */
    static boolean same(Object current, Object next) {
        if (current instanceof Number a && next instanceof Number b) {
            return new BigDecimal(a.toString()).compareTo(new BigDecimal(b.toString())) == 0;
        }
        return Objects.equals(current, next);
    }
}
