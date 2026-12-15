package com.viegym.backend.auth;

import com.viegym.backend.auth.SessionService.IssuedSession;
import com.viegym.backend.auth.dto.LoginRequest;
import com.viegym.backend.auth.entity.AuthSession;
import com.viegym.backend.auth.entity.SessionAudience;
import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.entity.UserRole;
import com.viegym.backend.auth.repository.RefreshTokenRepository;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.audit.AuditEvent;
import com.viegym.backend.common.audit.AuditLog.Result;
import com.viegym.backend.common.audit.AuditService;
import com.viegym.backend.common.exception.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Phiên Admin web bằng cookie (API_specs §8, docs/51 3B). Token chỉ đi trong cookie HttpOnly; JSON chỉ có
 * metadata + csrfToken. Mỗi lần cấp/xoay refresh token sinh CSRF secret mới (hash lưu trên refresh token).
 */
@Service
public class AdminWebAuthService {
    /** Kết quả cấp phiên; token chỉ dùng để đặt cookie, không serialize. */
    public record AdminWebSession(User user, String accessToken, long accessMaxAge, String refreshToken,
                                  long refreshMaxAge, String csrfToken) {
        @Override
        public String toString() {
            return "AdminWebSession[user=" + user.getId() + "]";
        }
    }

    private final AuthService authService;
    private final SessionService sessionService;
    private final AdminCsrfService csrf;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuditService auditService;
    private final TransactionTemplate tx;
    private final Clock clock;

    public AdminWebAuthService(AuthService authService, SessionService sessionService, AdminCsrfService csrf,
                               UserRepository userRepository, RefreshTokenRepository refreshTokenRepository,
                               AuditService auditService, TransactionTemplate tx, Clock clock) {
        this.authService = authService;
        this.sessionService = sessionService;
        this.csrf = csrf;
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.auditService = auditService;
        this.tx = tx;
        this.clock = clock;
    }

    /** USER, sai mật khẩu, email lạ, ADMIN không ACTIVE → 401 INVALID_CREDENTIALS (xem AuthService). */
    public AdminWebSession login(LoginRequest request, String ip, String userAgent) {
        User verified = authService.authenticateAdminWeb(request, ip);
        String deviceInfo = request.deviceInfo() != null ? request.deviceInfo() : userAgent;
        AdminWebSession session = tx.execute(s -> {
            User user = userRepository.findForUpdate(verified.getId()).orElseThrow();
            user.recordLogin(clock.instant());
            return withCsrf(sessionService.startAdminWeb(user, deviceInfo, ip));
        });
        auditService.recordSecurityEvent(new AuditEvent(verified.getId(), UserRole.ADMIN.name(), "ADMIN_LOGIN", "USER",
            verified.getId(), Result.SUCCEEDED, null));
        return session;
    }

    /**
     * Xoay refresh cookie + CSRF. Reuse → SessionService thu hồi phiên (commit nhờ noRollbackFor) và ghi audit
     * REFRESH_TOKEN_REUSE.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public AdminWebSession refresh(String rawRefreshToken, String ip, String userAgent) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw SessionService.invalidRefreshToken();
        }
        IssuedSession issued = sessionService.refresh(rawRefreshToken, SessionAudience.ADMIN_WEB, userAgent, ip);
        if (issued.user().getRole() != UserRole.ADMIN) {
            // Bị hạ quyền sau khi đăng nhập: không cấp tiếp (token mới không tới tay client).
            throw SessionService.invalidRefreshToken();
        }
        return withCsrf(issued);
    }

    /**
     * Phiên còn hiệu lực → bắt buộc CSRF đúng (403 CSRF_INVALID, không thu hồi), rồi thu hồi + audit. Cookie lạ,
     * thiếu, hoặc phiên đã hết hạn/thu hồi → không có gì để bảo vệ, controller chỉ xóa cookie.
     */
    @Transactional
    public void logout(String rawRefreshToken, String csrfHeader) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        Instant now = clock.instant();
        AuthSession session = refreshTokenRepository.findByTokenHash(TokenService.hashRefreshToken(rawRefreshToken))
            .filter(t -> t.getAudience() == SessionAudience.ADMIN_WEB)
            .map(t -> t.getSession())
            .filter(s -> s.isActive(now))
            .orElse(null);
        if (session == null) {
            return;
        }
        if (!csrf.matches(session.getId(), csrfHeader)) {
            throw AdminCsrfService.invalid();
        }
        // Đọc trước: các UPDATE hàng loạt khi thu hồi có thể xóa persistence context.
        UUID userId = session.getUser().getId();
        String role = session.getUser().getRole().name();
        UUID sessionId = session.getId();
        sessionService.logout(rawRefreshToken, SessionAudience.ADMIN_WEB);
        auditService.recordSecurityEvent(new AuditEvent(userId, role, "ADMIN_LOGOUT", "AUTH_SESSION", sessionId,
            Result.SUCCEEDED, null));
    }

    private AdminWebSession withCsrf(IssuedSession issued) {
        String secret = csrf.newSecret();
        // Bản ghi đang được quản lý trong giao dịch hiện tại: dirty checking ghi hash khi commit.
        issued.refreshTokenRecord().setCsrfSecretHash(AdminCsrfService.hash(secret));
        long refreshMaxAge = Math.max(0,
            Duration.between(clock.instant(), issued.refreshTokenRecord().getExpiresAt()).toSeconds());
        return new AdminWebSession(issued.user(), issued.accessToken(), issued.expiresIn(), issued.refreshToken(),
            refreshMaxAge, secret);
    }
}
