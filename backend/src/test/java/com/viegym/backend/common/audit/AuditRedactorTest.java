package com.viegym.backend.common.audit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuditRedactorTest {
    private static final String R = AuditRedactor.REDACTED;

    @Test
    void redactsSensitiveKeysCaseInsensitiveAndNested() {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("name", "Cơm tấm");
        input.put("Password", "p1");
        input.put("new_password", "p2");
        input.put("refreshToken", "rt");
        input.put("ACCESS-TOKEN", "at");
        input.put("otp", "123456");
        input.put("code", "654321");
        input.put("clientSecret", "s");
        input.put("apiKey", "k");
        input.put("api_key", "k2");
        input.put("X-CSRF-Token", "c");
        input.put("csrf", "c2");
        input.put("resetProof", "rp");
        input.put("RESET_PROOF", "rp2");
        input.put("nested", Map.of("deep", List.of(Map.of("otpCode", "1", "kcal", 650)), "safe", "ok"));
        input.put("list", List.of("a", Map.of("token", "t")));

        @SuppressWarnings("unchecked")
        Map<String, Object> out = (Map<String, Object>) AuditRedactor.redact(input);

        assertThat(out).containsEntry("name", "Cơm tấm");
        for (String key : List.of("Password", "new_password", "refreshToken", "ACCESS-TOKEN", "otp", "code",
            "clientSecret", "apiKey", "api_key", "X-CSRF-Token", "csrf", "resetProof", "RESET_PROOF")) {
            assertThat(out).as(key).containsEntry(key, R);
        }
        assertThat(out.get("nested")).isEqualTo(Map.of("deep", List.of(Map.of("otpCode", R, "kcal", 650)), "safe", "ok"));
        assertThat(out.get("list")).isEqualTo(List.of("a", Map.of("token", R)));
        assertThat(out.toString()).doesNotContain("p1", "p2", "rt", "123456", "654321", "rp2");
    }

    @Test
    void redactsWholeSubtreeUnderSensitiveKeyAndKeepsInputUntouched() {
        Map<String, Object> input = new HashMap<>();
        input.put("tokens", Map.of("access", "a", "refresh", "r"));
        input.put("visibility", "PUBLIC");
        Object out = AuditRedactor.redact(input);
        assertThat(out).isEqualTo(Map.of("tokens", R, "visibility", "PUBLIC"));
        assertThat(input.get("tokens")).isEqualTo(Map.of("access", "a", "refresh", "r"));
    }

    @Test
    void passesThroughScalarsAndNull() {
        assertThat(AuditRedactor.redact(null)).isNull();
        assertThat(AuditRedactor.redact("password")).isEqualTo("password");
        assertThat(AuditRedactor.redact(42)).isEqualTo(42);
        assertThat(AuditRedactor.isSensitiveKey(null)).isFalse();
        assertThat(AuditRedactor.isSensitiveKey("changedFields")).isFalse();
        assertThat(AuditRedactor.isSensitiveKey("reason")).isFalse();
    }
}
