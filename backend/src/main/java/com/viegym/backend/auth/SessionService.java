package com.viegym.backend.auth;

import com.viegym.backend.auth.entity.AuthSession;
import com.viegym.backend.auth.entity.RefreshToken;
import com.viegym.backend.auth.entity.SessionAudience;
import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.entity.UserRole;
import com.viegym.backend.auth.repository.AuthSessionRepository;
import com.viegym.backend.auth.repository.RefreshTokenRepository;
import com.viegym.backend.common.audit.AuditEvent;
import com.viegym.backend.common.audit.AuditLog.Result;
import com.viegym.backend.common.audit.AuditService;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.common.security.AuthProperties;
import com.viegym.backend.common.security.AuthenticatedUser;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Vòng đời phiên: tạo, xoay refresh token, thu hồi, kiểm tra ở mỗi request. Mỗi phiên thuộc đúng một kênh
 * ({@link SessionAudience}); token của kênh này không refresh/không gọi được API của kênh kia.
 */
@Service
public class SessionService {
    private static final int DEVICE_INFO_MAX = 255;
    private static final java.time.Duration DEFAULT_REUSE_GRACE = java.time.Duration.ofSeconds(10);

    private final AuthSessionRepository sessionRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final TokenService tokenService;
    private final AuthProperties properties;
    private final AuditService auditService;
    private final Clock clock;

    public SessionService(AuthSessionRepository sessionRepository, RefreshTokenRepository refreshTokenRepository,
                          TokenService tokenService, AuthProperties properties, AuditService auditService,
                          Clock clock) {
        this.auditService = auditService;
        this.sessionRepository = sessionRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.tokenService = tokenService;
        this.properties = properties;
        this.clock = clock;
    }

    /** Token vừa cấp; chỉ trả cho client, không log. */
    public record IssuedSession(UUID sessionId, SessionAudience audience, User user, String accessToken,
                                String refreshToken, long expiresIn, RefreshToken refreshTokenRecord) {
        @Override
        public String toString() {
            return "IssuedSession[sessionId=" + sessionId + ", audience=" + audience + "]";
        }
    }

    /** Phiên Flutter USER App: chỉ role USER + ACTIVE (database.md §4.2). */
    @Transactional
    public IssuedSession startMobile(User user, String deviceInfo, String ip) {
        if (user.getRole() != UserRole.USER || !user.isActive()) {
            throw new IllegalStateException("MOBILE_USER chỉ cấp cho USER đang ACTIVE");
        }
        return start(user, SessionAudience.MOBILE_USER, deviceInfo, ip);
    }

    /**
     * Phiên Admin web: chỉ role ADMIN + ACTIVE. Người gọi (gói 3B: /admin/auth/login) phải tự kiểm mật khẩu
     * trước; test dùng trực tiếp để có token ADMIN_WEB. CSRF secret (3B) gắn qua
     * {@link IssuedSession#refreshTokenRecord()}.
     */
    @Transactional
    public IssuedSession startAdminWeb(User user, String deviceInfo, String ip) {
        if (user.getRole() != UserRole.ADMIN || !user.isActive()) {
            throw new IllegalStateException("ADMIN_WEB chỉ cấp cho ADMIN đang ACTIVE");
        }
        return start(user, SessionAudience.ADMIN_WEB, deviceInfo, ip);
    }

    private IssuedSession start(User user, SessionAudience audience, String deviceInfo, String ip) {
        Instant now = clock.instant();
        AuthSession session = sessionRepository.save(
            new AuthSession(user, audience, now, now.plus(properties.sessionTtl())));
        return issueTokens(session, user, now, deviceInfo, ip);
    }

    /**
     * Xoay vòng refresh token của kênh {@code expected}. Token của kênh khác → 403 SESSION_AUDIENCE_INVALID
     * (không đụng tới token). Token đã xoay mà bị gửi lại sau khoảng ân hạn {@code refresh-reuse-grace}
     * (mặc định 10 giây) → thu hồi token family (phiên này), các phiên khác của user giữ nguyên (BR-A04 v2).
     */
    @Transactional(noRollbackFor = ApiException.class)
    public IssuedSession refresh(String rawToken, SessionAudience expected, String deviceInfo, String ip) {
        Instant now = clock.instant();
        RefreshToken token = refreshTokenRepository.findForUpdate(TokenService.hashRefreshToken(rawToken))
            .orElseThrow(SessionService::invalidRefreshToken);
        if (token.getAudience() != expected) {
            throw audienceInvalid();
        }
        AuthSession session = token.getSession();
        User user = session.getUser();

        // Token vừa xoay trong khoảng ân hạn (2 tab / 2 request refresh cùng lúc; dòng token đã bị khóa nên
        // request sau luôn thấy kết quả của request trước): cấp thêm token mới cho CÙNG phiên, không coi là
        // dùng lại. Token kế nhiệm đã cấp vẫn giữ hiệu lực, vì không biết response nào tới client sau cùng.
        // Chỉ MỘT lượt cấp lại cho mỗi token (đủ cho 2 request song song); lần gửi lại thứ ba trở đi, dù còn
        // trong ân hạn, coi là dùng lại token → thu hồi family như ngoài ân hạn.
        boolean inGrace = token.isConsumed() && token.getRevokedAt() == null && token.getConsumedAt() != null
            && !token.isGraceReissued() && now.isBefore(token.getConsumedAt().plus(reuseGrace()));
        if (token.isConsumed() && !inGrace && session.getRevokedAt() == null) {
            // specs.md / API_specs §2: reuse chỉ thu hồi token family = phiên (thiết bị) này; phiên khác giữ nguyên.
            revokeSession(session.getId(), now);
            // Sự kiện bảo mật: ghi sau khi giao dịch (commit việc thu hồi) kết thúc.
            auditService.recordSecurityEvent(new AuditEvent(user.getId(), user.getRole().name(), "REFRESH_TOKEN_REUSE",
                "AUTH_SESSION", session.getId(), Result.DENIED, Map.of("audience", expected.name())));
            throw new RefreshTokenReusedException();
        }
        if ((!inGrace && !token.isUsable(now)) || !session.isActive(now) || !now.isBefore(token.getExpiresAt())) {
            throw invalidRefreshToken();
        }
        if (user.isLocked()) {
            throw accountLocked();
        }
        if (!user.isActive()) {
            throw invalidRefreshToken();
        }
        IssuedSession issued = issueTokens(session, user, now, deviceInfo, ip);
        if (inGrace) {
            token.markGraceReissued(now);
        } else {
            token.rotate(now, issued.refreshTokenRecord().getId());
        }
        return issued;
    }

    private java.time.Duration reuseGrace() {
        return properties.refreshReuseGrace() != null ? properties.refreshReuseGrace() : DEFAULT_REUSE_GRACE;
    }

    /**
     * Thu hồi đúng phiên của refresh token (kênh {@code expected}). Idempotent: token lạ, đã thu hồi hoặc
     * thuộc kênh khác vẫn coi như thành công nhưng không đụng tới phiên kênh khác.
     */
    @Transactional
    public void logout(String rawToken, SessionAudience expected) {
        Instant now = clock.instant();
        // Nhận cả token đã consumed: app có thể giữ token trước khi kịp lưu token mới.
        refreshTokenRepository.findByTokenHash(TokenService.hashRefreshToken(rawToken))
            .filter(token -> token.getAudience() == expected)
            .ifPresent(token -> revokeSession(token.getSession().getId(), now));
    }

    /** Gọi ở mọi request riêng tư sau khi JWT đã qua kiểm tra chữ ký/exp/iss/aud. */
    @Transactional(readOnly = true)
    public AuthenticatedUser authenticate(UUID userId, UUID sessionId, SessionAudience tokenAudience) {
        Instant now = clock.instant();
        AuthSession session = sessionRepository.findWithUserById(sessionId)
            .filter(s -> s.getUser().getId().equals(userId) && s.isActive(now)
                && s.getAudience() == tokenAudience)
            .orElseThrow(() -> new InvalidBearerTokenException("Phiên đăng nhập không còn hiệu lực"));
        User user = session.getUser();
        if (user.isLocked()) {
            throw new LockedException("Tài khoản đã bị khóa");
        }
        if (!user.isActive()) {
            throw new InvalidBearerTokenException("Phiên đăng nhập không còn hiệu lực");
        }
        return new AuthenticatedUser(user.getId(), session.getId(), user.getRole(), session.getAudience());
    }

    @Transactional
    public void revokeAllOfUser(UUID userId, Instant now) {
        sessionRepository.revokeAllOfUser(userId, now);
        refreshTokenRepository.revokeAllOfUser(userId, now);
    }

    /** Đổi mật khẩu: các thiết bị khác phải đăng nhập lại, phiên hiện tại giữ nguyên. */
    @Transactional
    public void revokeOtherSessions(UUID userId, UUID keepSessionId, Instant now) {
        sessionRepository.revokeAllOfUserExcept(userId, keepSessionId, now);
        refreshTokenRepository.revokeAllOfUserExcept(userId, keepSessionId, now);
    }

    private void revokeSession(UUID sessionId, Instant now) {
        sessionRepository.revoke(sessionId, now);
        refreshTokenRepository.revokeAllOfSession(sessionId, now);
    }

    private IssuedSession issueTokens(AuthSession session, User user, Instant now, String deviceInfo, String ip) {
        String rawRefresh = tokenService.newRefreshToken();
        // Refresh mới không vượt hạn tuyệt đối của phiên.
        Instant refreshExpiresAt = min(now.plus(properties.refreshTokenTtl()), session.getExpiresAt());
        RefreshToken record = refreshTokenRepository.save(new RefreshToken(session,
            TokenService.hashRefreshToken(rawRefresh), now, refreshExpiresAt, truncate(deviceInfo), parseIp(ip)));
        String accessToken = tokenService.issueAccessToken(user.getId(), session.getId(), session.getAudience(), now);
        return new IssuedSession(session.getId(), session.getAudience(), user, accessToken, rawRefresh,
            tokenService.accessTokenTtlSeconds(), record);
    }

    private static String truncate(String deviceInfo) {
        if (deviceInfo == null || deviceInfo.isBlank()) {
            return null;
        }
        String trimmed = deviceInfo.strip();
        return trimmed.length() > DEVICE_INFO_MAX ? trimmed.substring(0, DEVICE_INFO_MAX) : trimmed;
    }

    // Chỉ nhận IP dạng số (servlet remoteAddr), không tra DNS.
    private static InetAddress parseIp(String ip) {
        if (ip == null || !ip.matches("[0-9a-fA-F:.]+")) {
            return null;
        }
        try {
            return InetAddress.getByName(ip);
        } catch (UnknownHostException ex) {
            return null;
        }
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    static ApiException invalidRefreshToken() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN",
            "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại");
    }

    static ApiException audienceInvalid() {
        return new ApiException(HttpStatus.FORBIDDEN, "SESSION_AUDIENCE_INVALID",
            "Phiên này không dùng được trên ứng dụng này");
    }

    static ApiException accountLocked() {
        return new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_LOCKED", "Tài khoản đã bị khóa");
    }
}
