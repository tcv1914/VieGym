package com.viegym.backend.common.audit;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Redact trung tâm cho {@code audit_logs.change_summary} (database.md §9.3). Khóa (không phân biệt hoa thường,
 * bỏ {@code _}/{@code -}) CHỨA một trong {@link #SENSITIVE} → giá trị thành {@value #REDACTED}, ở mọi độ sâu
 * (map lồng, list). So khớp chuỗi con nên cố ý redact thừa (vd. {@code categoryCode}, {@code accessTokenTtl}):
 * thà mất chi tiết còn hơn lộ bí mật.
 */
public final class AuditRedactor {
    public static final String REDACTED = "[REDACTED]";
    static final List<String> SENSITIVE = List.of(
        "password", "token", "otp", "code", "secret", "apikey", "csrf", "resetproof");

    private AuditRedactor() {
    }

    public static boolean isSensitiveKey(String key) {
        if (key == null) {
            return false;
        }
        String normalized = key.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
        return SENSITIVE.stream().anyMatch(normalized::contains);
    }

    /** Bản sao đã redact; không sửa đầu vào. Nhận Map/Collection/giá trị đơn (kết quả convertValue của Jackson). */
    public static Object redact(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            map.forEach((k, v) -> {
                String key = String.valueOf(k);
                out.put(key, isSensitiveKey(key) ? REDACTED : redact(v));
            });
            return out;
        }
        if (value instanceof Collection<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            list.forEach(v -> out.add(redact(v)));
            return out;
        }
        if (value instanceof Object[] array) {
            return redact(List.of(array));
        }
        return value;
    }
}
