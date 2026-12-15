package com.viegym.backend.common.security;

import com.viegym.backend.auth.AdminCsrfService;
import com.viegym.backend.auth.AdminWebCookies;
import com.viegym.backend.auth.entity.SessionAudience;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Chạy ngay sau xác thực Bearer/cookie. Request admin xác thực bằng COOKIE {@code vg_admin_at} với method
 * không an toàn phải có header {@code X-CSRF-Token} khớp secret hiện hành của phiên, nếu không → 403
 * CSRF_INVALID. Header Authorization: Bearer không phải credential tự động gửi kèm nên không cần CSRF.
 * Không đăng ký làm bean để Spring Boot không gắn thêm vào servlet filter chain.
 */
class AdminCsrfFilter extends OncePerRequestFilter {
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    private final AdminCsrfService csrf;
    private final JsonSecurityErrorHandler errors;

    AdminCsrfFilter(AdminCsrfService csrf, JsonSecurityErrorHandler errors) {
        this.csrf = csrf;
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        if (requiresCheck(request) && !csrf.matches(sessionId(), request.getHeader(AdminWebCookies.CSRF_HEADER))) {
            errors.write(request, response, HttpServletResponse.SC_FORBIDDEN, "CSRF_INVALID",
                "Yêu cầu không hợp lệ, vui lòng tải lại trang");
            return;
        }
        chain.doFilter(request, response);
    }

    private static boolean requiresCheck(HttpServletRequest request) {
        return Boolean.TRUE.equals(request.getAttribute(AdminCookieTokenResolver.COOKIE_AUTH_ATTRIBUTE))
            && !SAFE_METHODS.contains(request.getMethod())
            && SecurityContextHolder.getContext().getAuthentication() instanceof SessionAuthentication auth
            && auth.getPrincipal().audience() == SessionAudience.ADMIN_WEB;
    }

    private static java.util.UUID sessionId() {
        return ((SessionAuthentication) SecurityContextHolder.getContext().getAuthentication())
            .getPrincipal().sessionId();
    }
}
