package com.viegym.backend.auth;

import com.viegym.backend.auth.AdminWebAuthService.AdminWebSession;
import com.viegym.backend.auth.dto.LoginRequest;
import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.entity.UserRole;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.common.security.SessionAuthentication;
import com.viegym.backend.common.web.ApiEnvelope;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * API_specs §8 "Admin web authentication" (docs/51 3B). Token chỉ nằm trong cookie {@code HttpOnly; Secure;
 * SameSite=Strict} ({@link AdminWebCookies}); JSON không bao giờ chứa access/refresh token.
 */
@RestController
@RequestMapping("/api/v1/admin/auth")
public class AdminWebAuthController {
    public record AdminIdentity(UUID id, String email, UserRole role) {
        static AdminIdentity of(User user) {
            return new AdminIdentity(user.getId(), user.getEmail(), user.getRole());
        }
    }

    /** expiresIn = số giây còn lại của access cookie. */
    public record AdminAuthResponse(AdminIdentity admin, long expiresIn, String csrfToken) {
    }

    /** expiresAt = hạn access token hiện tại (gần hết thì gọi refresh). */
    public record AdminSessionResponse(AdminIdentity admin, Instant expiresAt) {
    }

    private final AdminWebAuthService service;
    private final UserRepository userRepository;

    public AdminWebAuthController(AdminWebAuthService service, UserRepository userRepository) {
        this.service = service;
        this.userRepository = userRepository;
    }

    @PostMapping("/login")
    public AdminAuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http,
                                   HttpServletResponse response) {
        return issue(service.login(request, http.getRemoteAddr(), http.getHeader(HttpHeaders.USER_AGENT)), response);
    }

    /** Chỉ đọc refresh token từ cookie (không nhận JSON). 401 → xóa luôn cookie. */
    @PostMapping("/refresh")
    public AdminAuthResponse refresh(@CookieValue(name = AdminWebCookies.REFRESH, required = false) String refresh,
                                     HttpServletRequest http, HttpServletResponse response) {
        try {
            return issue(service.refresh(refresh, http.getRemoteAddr(), http.getHeader(HttpHeaders.USER_AGENT)),
                response);
        } catch (ApiException ex) {
            if (ex.getStatus() == HttpStatus.UNAUTHORIZED || ex.getStatus() == HttpStatus.FORBIDDEN) {
                AdminWebCookies.clear(response);
            }
            throw ex;
        }
    }

    /**
     * Phiên còn hiệu lực: cần header X-CSRF-Token đúng (sai → 403 CSRF_INVALID, giữ cookie). Mọi trường hợp
     * khác (thành công, phiên đã hết hạn/thu hồi, thiếu cookie) → 200 và xóa cookie.
     */
    @PostMapping("/logout")
    public ApiEnvelope<Void> logout(@CookieValue(name = AdminWebCookies.REFRESH, required = false) String refresh,
                                    @RequestHeader(name = AdminWebCookies.CSRF_HEADER, required = false) String csrf,
                                    HttpServletResponse response) {
        service.logout(refresh, csrf);
        AdminWebCookies.clear(response);
        return ApiEnvelope.ok(null);
    }

    /** Bootstrap Admin web; yêu cầu phiên ADMIN_WEB (cookie). Không trả token/csrf. */
    @GetMapping("/session")
    public AdminSessionResponse session(SessionAuthentication authentication) {
        AuthenticatedUser principal = authentication.getPrincipal();
        User user = userRepository.findById(principal.userId())
            .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Phiên không hợp lệ"));
        return new AdminSessionResponse(AdminIdentity.of(user), authentication.getCredentials().getExpiresAt());
    }

    private static AdminAuthResponse issue(AdminWebSession session, HttpServletResponse response) {
        AdminWebCookies.set(response, session.accessToken(), session.accessMaxAge(), session.refreshToken(),
            session.refreshMaxAge());
        return new AdminAuthResponse(AdminIdentity.of(session.user()), session.accessMaxAge(), session.csrfToken());
    }
}
