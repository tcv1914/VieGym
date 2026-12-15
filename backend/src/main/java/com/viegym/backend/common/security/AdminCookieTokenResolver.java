package com.viegym.backend.common.security;

import com.viegym.backend.auth.AdminWebCookies;
import com.viegym.backend.auth.entity.SessionAudience;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;

/**
 * Lấy access token cho Resource Server:
 * <ul>
 *   <li>Endpoint công khai (đăng nhập/refresh/đăng xuất mobile và admin, health, media): bỏ qua mọi token, để
 *   client còn giữ token cũ/hết hạn vẫn login/refresh/logout được.</li>
 *   <li>Header {@code Authorization: Bearer} ở mọi route (mobile; admin cho test/công cụ — vẫn phải là phiên
 *   ADMIN_WEB).</li>
 *   <li>Cookie {@code vg_admin_at} CHỈ ở {@code /api/v1/admin/**}; API mobile không bao giờ đọc cookie. Request
 *   dùng cookie được đánh dấu để {@link AdminCsrfFilter} đòi CSRF cho method không an toàn.</li>
 * </ul>
 */
class AdminCookieTokenResolver implements BearerTokenResolver {
    static final String COOKIE_AUTH_ATTRIBUTE = AdminCookieTokenResolver.class.getName() + ".COOKIE";

    /** Admin auth tự xử lý credential của mình (cookie refresh), không dùng access token. */
    static final Set<String> PUBLIC_ADMIN_AUTH = Set.of(
        "/api/v1/admin/auth/login", "/api/v1/admin/auth/refresh", "/api/v1/admin/auth/logout");
    private static final String PASSWORD_CHANGE = "/api/v1/auth/password/change";

    private final DefaultBearerTokenResolver header = new DefaultBearerTokenResolver();

    @Override
    public String resolve(HttpServletRequest request) {
        String path = path(request);
        if (isPublic(path)) {
            return null;
        }
        String bearer = header.resolve(request);
        if (bearer != null) {
            return bearer;
        }
        if (SessionAudience.requiredFor(path) != SessionAudience.ADMIN_WEB || request.getCookies() == null) {
            return null;
        }
        for (Cookie cookie : request.getCookies()) {
            if (AdminWebCookies.ACCESS.equals(cookie.getName()) && !cookie.getValue().isBlank()) {
                request.setAttribute(COOKIE_AUTH_ATTRIBUTE, Boolean.TRUE);
                return cookie.getValue();
            }
        }
        return null;
    }

    static String path(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }

    static boolean isPublic(String path) {
        return (path.startsWith("/api/v1/auth/") && !path.equals(PASSWORD_CHANGE))
            || PUBLIC_ADMIN_AUTH.contains(path)
            || path.equals("/api/v1/system/health") || path.startsWith("/media/");
    }
}
