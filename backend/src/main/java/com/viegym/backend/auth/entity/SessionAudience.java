package com.viegym.backend.auth.entity;

/**
 * Kênh của phiên (API_specs §1.9 SessionAudience). Nằm trong claim {@code aud} của access token và cột
 * {@code audience} của phiên/refresh token; không refresh chéo kênh.
 */
public enum SessionAudience {
    /** Flutter USER App, chỉ role USER, qua /api/v1/auth/**. */
    MOBILE_USER,
    /** Admin web, chỉ role ADMIN, qua /api/v1/admin/auth/** (gói 3B). */
    ADMIN_WEB;

    /** Kênh mà một đường dẫn API yêu cầu. */
    public static SessionAudience requiredFor(String path) {
        return path.startsWith("/api/v1/admin/") || path.equals("/api/v1/admin") ? ADMIN_WEB : MOBILE_USER;
    }

    public String authority() {
        return "AUD_" + name();
    }
}
