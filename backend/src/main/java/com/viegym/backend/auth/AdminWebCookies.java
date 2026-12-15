package com.viegym.backend.auth;

import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

/**
 * Cookie phiên Admin web (docs/51 D5). Cả hai {@code HttpOnly; Secure; SameSite=Strict}; JS không đọc được
 * token, chỉ giữ {@code csrfToken} trong bộ nhớ và gửi lại qua header {@value #CSRF_HEADER}.
 */
public final class AdminWebCookies {
    public static final String ACCESS = "vg_admin_at";
    public static final String REFRESH = "vg_admin_rt";
    public static final String ACCESS_PATH = "/api/v1/admin";
    public static final String REFRESH_PATH = "/api/v1/admin/auth";
    public static final String CSRF_HEADER = "X-CSRF-Token";

    private AdminWebCookies() {
    }

    static void set(HttpServletResponse response, String accessToken, long accessMaxAgeSeconds,
                    String refreshToken, long refreshMaxAgeSeconds) {
        add(response, ACCESS, accessToken, ACCESS_PATH, accessMaxAgeSeconds);
        add(response, REFRESH, refreshToken, REFRESH_PATH, refreshMaxAgeSeconds);
    }

    /** Max-Age=0 cùng path/thuộc tính để trình duyệt xóa. */
    static void clear(HttpServletResponse response) {
        add(response, ACCESS, "", ACCESS_PATH, 0);
        add(response, REFRESH, "", REFRESH_PATH, 0);
    }

    private static void add(HttpServletResponse response, String name, String value, String path, long maxAge) {
        ResponseCookie cookie = ResponseCookie.from(name, value)
            .httpOnly(true)
            .secure(true)
            .sameSite("Strict")
            .path(path)
            .maxAge(Duration.ofSeconds(Math.max(0, maxAge)))
            .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
