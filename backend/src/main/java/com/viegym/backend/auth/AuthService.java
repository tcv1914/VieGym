package com.viegym.backend.auth;

import com.viegym.backend.auth.SecurityRateLimiter.Reservation;
import com.viegym.backend.auth.SecurityRateLimiter.Scope;
import com.viegym.backend.auth.SessionService.IssuedSession;
import com.viegym.backend.auth.dto.AuthSessionResponse;
import com.viegym.backend.auth.dto.AuthUserResponse;
import com.viegym.backend.auth.dto.AuthUserResponse.Onboarding;
import com.viegym.backend.auth.dto.LoginRequest;
import com.viegym.backend.auth.dto.OtpChallengeResponse;
import com.viegym.backend.auth.dto.OtpRequests;
import com.viegym.backend.auth.dto.OtpVerifyResponse;
import com.viegym.backend.auth.dto.PasswordRequests;
import com.viegym.backend.auth.dto.RegisterRequest;
import com.viegym.backend.auth.entity.AuthProvider;
import com.viegym.backend.auth.entity.SessionAudience;
import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.entity.UserRole;
import com.viegym.backend.auth.otp.OtpCode;
import com.viegym.backend.auth.otp.OtpPurpose;
import com.viegym.backend.auth.otp.OtpService;
import com.viegym.backend.auth.otp.OtpService.Challenge;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.catalog.UserPreferenceRepository;
import com.viegym.backend.common.audit.AuditEvent;
import com.viegym.backend.common.audit.AuditLog.Result;
import com.viegym.backend.common.audit.AuditService;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.health.repository.HealthProfileRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Định danh USER của Flutter App (API_specs §2, docs/51 gói 3A). Chỉ cấp phiên {@link SessionAudience#MOBILE_USER}
 * cho role USER đang ACTIVE. Không log mật khẩu, OTP, token.
 *
 * <p>Chống dò email: đăng ký email đã ACTIVE/LOCKED/ADMIN và quên mật khẩu với email không đủ điều kiện đều
 * trả challenge "mồi" có cùng hình dạng (xem {@link OtpService}).
 */
@Service
@EnableConfigurationProperties(LoginLimitProperties.class)
public class AuthService {
    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    // BCrypt chỉ dùng 72 byte đầu; số ký tự tiếng Việt và số byte UTF-8 khác nhau.
    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessionService;
    private final OtpService otpService;
    private final TokenService tokenService;
    private final SecurityRateLimiter limiter;
    private final LoginLimitProperties loginLimit;
    private final HealthProfileRepository healthProfileRepository;
    private final UserPreferenceRepository userPreferenceRepository;
    private final TransactionTemplate tx;
    private final AuditService auditService;
    private final Clock clock;
    // So khớp với hash giả khi email không tồn tại để thời gian phản hồi gần như nhau.
    private final String dummyPasswordHash;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, SessionService sessionService,
                       OtpService otpService, TokenService tokenService, SecurityRateLimiter limiter,
                       LoginLimitProperties loginLimit, HealthProfileRepository healthProfileRepository,
                       UserPreferenceRepository userPreferenceRepository, TransactionTemplate tx,
                       AuditService auditService, Clock clock) {
        this.auditService = auditService;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.sessionService = sessionService;
        this.otpService = otpService;
        this.tokenService = tokenService;
        this.limiter = limiter;
        this.loginLimit = loginLimit;
        this.healthProfileRepository = healthProfileRepository;
        this.userPreferenceRepository = userPreferenceRepository;
        this.tx = tx;
        this.clock = clock;
        this.dummyPasswordHash = passwordEncoder.encode("viegym-dummy-password-1");
    }

    // ---------- Đăng ký + OTP ----------

    /**
     * Email mới → user PENDING + OTP REGISTER. Email đang PENDING (local) → challenge mới gắn mật khẩu của
     * lần đăng ký này. Email đã ACTIVE/LOCKED/ADMIN → challenge mồi, không gửi mail. Ba trường hợp trả cùng
     * hình dạng 201.
     */
    public OtpChallengeResponse register(RegisterRequest request, String ip) {
        checkPasswordBytes("password", request.password());
        // Kiểm sớm cho đỡ tốn BCrypt; kiểm chính thức (có khóa) nằm trong registerInTx.
        long wait = tx.execute(s -> otpService.sendRetryAfter(request.email(), ip));
        if (wait > 0) {
            throw OtpService.cooldown(wait);
        }
        String passwordHash = passwordEncoder.encode(request.password());
        try {
            return tx.execute(s -> registerInTx(request, passwordHash, ip));
        } catch (DataIntegrityViolationException concurrentInsert) {
            // Hai đăng ký đồng thời cùng email: lần sau thấy user đã có và đi nhánh PENDING.
            return tx.execute(s -> registerInTx(request, passwordHash, ip));
        }
    }

    private OtpChallengeResponse registerInTx(RegisterRequest request, String passwordHash, String ip) {
        // Khóa email + IP tới hết giao dịch rồi mới kiểm cooldown/giới hạn gửi: request song song phải chờ và
        // thấy lần gửi vừa commit, nên không gửi thêm email.
        long wait = otpService.sendRetryAfter(request.email(), ip);
        if (wait > 0) {
            throw OtpService.cooldown(wait);
        }
        User user = userRepository.findByEmail(request.email()).orElse(null);
        // Lần đầu: mật khẩu nằm ở dòng users, challenge không cần mang riêng (và dùng lại được khi login PENDING).
        // Đăng ký lại email PENDING: mật khẩu mới chỉ gắn với challenge mới, không ghi đè dòng users.
        String boundPasswordHash = passwordHash;
        if (user == null) {
            user = userRepository.saveAndFlush(
                User.registerLocal(request.email(), passwordHash, request.displayName(), clock.instant()));
            boundPasswordHash = null;
        }
        boolean eligible = user.isPending() && user.getAuthProvider() == AuthProvider.LOCAL
            && user.getRole() == UserRole.USER;
        Challenge challenge = eligible
            ? otpService.issue(user.getId(), request.email(), OtpPurpose.REGISTER, boundPasswordHash, ip)
            : otpService.issue(null, request.email(), OtpPurpose.REGISTER, null, ip);
        return OtpChallengeResponse.from(challenge);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public OtpVerifyResponse verifyOtp(OtpRequests.Verify request, String ip) {
        OtpCode otp = otpService.verifyAndConsume(request.challengeId(), request.purpose(), request.code(), ip);
        Instant now = clock.instant();
        User user = userRepository.findForUpdate(otp.getUserId()).orElseThrow(AuthService::otpInvalid);
        if (request.purpose() == OtpPurpose.REGISTER) {
            // Challenge đã dùng hết hiệu lực dù user không còn PENDING (đã kích hoạt bằng challenge khác).
            if (!user.isPending() || user.getRole() != UserRole.USER) {
                throw otpInvalid();
            }
            if (otp.getPendingPasswordHash() != null) {
                user.changePassword(otp.getPendingPasswordHash());
            }
            user.activate(now);
            user.recordLogin(now);
            log.info("User {} đã xác minh email", user.getId());
            IssuedSession issued = sessionService.startMobile(user, null, ip);
            return new OtpVerifyResponse(true, OtpPurpose.REGISTER, toResponse(issued), null);
        }
        if (!eligibleForPasswordReset(user)) {
            throw otpInvalid();
        }
        String proof = otpService.attachResetProof(otp, tokenService.newRefreshToken());
        return new OtpVerifyResponse(true, OtpPurpose.PASSWORD_RESET, null, proof);
    }

    public OtpChallengeResponse resendOtp(OtpRequests.Resend request, String ip) {
        return OtpChallengeResponse.from(otpService.resend(request.challengeId(), request.purpose(), ip));
    }

    // ---------- Đăng nhập ----------

    /**
     * Không bọc giao dịch: lần sai phải được ghi kể cả khi trả lỗi. Thứ tự: giới hạn → mật khẩu → khóa →
     * ADMIN (403, không tạo phiên) → PENDING (403 kèm challenge) → cấp phiên MOBILE_USER.
     */
    public AuthSessionResponse login(LoginRequest request, String ip) {
        String key = SecurityRateLimiter.emailKey(request.email());
        // BR-A09: chặn trước khi so mật khẩu, nên đoán đúng trong lúc bị chặn cũng không lọt. Giữ chỗ nguyên tử
        // (khóa + ghi sẵn lần sai) để request song song không lách được giới hạn.
        Reservation attempt = reserveLoginAttempt(key, ip);
        User user = userRepository.findByEmail(request.email()).orElse(null);
        if (!passwordMatches(request.password(), user)) {
            // Lần sai đã được ghi lúc giữ chỗ. BR-A05: không nói rõ sai email hay sai mật khẩu.
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Email hoặc mật khẩu không đúng");
        }
        // Chỉ báo trạng thái khi đã đúng mật khẩu, nên không lộ cho người đoán mò.
        if (user.isLocked()) {
            limiter.release(attempt);
            throw SessionService.accountLocked();
        }
        limiter.markSucceeded(attempt);
        if (user.getRole() == UserRole.ADMIN) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ADMIN_WEB_ONLY",
                "Tài khoản quản trị chỉ đăng nhập trên trang quản trị");
        }
        if (user.isPending()) {
            throw accountPending(tx.execute(s -> pendingChallenge(user, ip)));
        }
        return tx.execute(s -> {
            User locked = userRepository.findForUpdate(user.getId()).orElseThrow();
            locked.recordLogin(clock.instant());
            return toResponse(sessionService.startMobile(locked, request.deviceInfo(), ip));
        });
    }

    /**
     * Kiểm thông tin đăng nhập Admin web (docs/51 3B), chung giới hạn LOGIN với mobile. Sai email/mật khẩu,
     * USER, hoặc ADMIN không ACTIVE đều 401 INVALID_CREDENTIALS (không lộ role/trạng thái). Mọi lần từ chối ghi
     * audit {@code ADMIN_LOGIN}/DENIED (actor để trống vì chưa xác thực; target = tài khoản nếu email tồn tại).
     * Không bọc giao dịch: lần sai phải được ghi kể cả khi trả lỗi.
     */
    public User authenticateAdminWeb(LoginRequest request, String ip) {
        String key = SecurityRateLimiter.emailKey(request.email());
        User user = userRepository.findByEmail(request.email()).orElse(null);
        Reservation attempt;
        try {
            attempt = reserveLoginAttempt(key, ip);
        } catch (ApiException rateLimited) {
            auditAdminLoginDenied(user, "RATE_LIMITED");
            throw rateLimited;
        }
        boolean matches = passwordMatches(request.password(), user);
        if (!matches || user.getRole() != UserRole.ADMIN || !user.isActive()) {
            // Lần sai đã được ghi lúc giữ chỗ.
            auditAdminLoginDenied(user, !matches ? "BAD_CREDENTIALS" : "NOT_ACTIVE_ADMIN");
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Email hoặc mật khẩu không đúng");
        }
        limiter.markSucceeded(attempt);
        return user;
    }

    /**
     * Kiểm giới hạn đăng nhập sai (email + IP) và ghi sẵn một lần sai, nguyên tử với request song song
     * (BR-A09). Vượt giới hạn → 429 RATE_LIMITED. Đúng mật khẩu thì người gọi đổi lần này thành thành công.
     */
    private Reservation reserveLoginAttempt(String key, String ip) {
        Reservation attempt = limiter.reserveFailure(Scope.LOGIN, key, ip, loginLimit.maxFailuresPerEmail(),
            loginLimit.maxFailuresPerIp(), loginLimit.window());
        if (!attempt.allowed()) {
            long wait = attempt.retryAfter();
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                "Bạn đăng nhập sai quá nhiều lần, vui lòng chờ khoảng " + Math.max(1, (wait + 59) / 60)
                    + " phút rồi thử lại", null, Map.of("retryAfterSeconds", wait));
        }
        return attempt;
    }

    private void auditAdminLoginDenied(User target, String reason) {
        auditService.recordSecurityEvent(new AuditEvent(null, null, "ADMIN_LOGIN", "USER",
            target == null ? null : target.getId(), Result.DENIED, Map.of("reason", reason)));
    }

    /** Challenge để tiếp tục xác minh: dùng lại challenge còn mở gắn mật khẩu hiện tại, hoặc gửi mã mới. */
    private Map<String, Object> pendingChallenge(User user, String ip) {
        Challenge challenge = otpService.reusableLoginChallenge(user.getId());
        if (challenge == null) {
            long wait = otpService.sendRetryAfter(user.getEmail(), ip);
            if (wait > 0) {
                return Map.of("retryAfterSeconds", wait);
            }
            challenge = otpService.issue(user.getId(), user.getEmail(), OtpPurpose.REGISTER, null, ip);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("challenge", OtpChallengeResponse.from(challenge));
        return data;
    }

    public AuthSessionResponse refresh(String refreshToken, String deviceInfo, String ip) {
        return toResponse(sessionService.refresh(refreshToken, SessionAudience.MOBILE_USER, deviceInfo, ip));
    }

    public void logout(String refreshToken) {
        sessionService.logout(refreshToken, SessionAudience.MOBILE_USER);
    }

    // ---------- Mật khẩu ----------

    /**
     * Luôn trả bình thường (controller 200, thông điệp trung tính). Có challenge (thật hoặc mồi) trừ khi email
     * đang trong cooldown/vượt giới hạn gửi → null. Không phụ thuộc email có tồn tại.
     */
    @Transactional
    public OtpChallengeResponse forgotPassword(String email, String ip) {
        if (otpService.sendRetryAfter(email, ip) > 0) {
            return null;
        }
        User user = userRepository.findByEmail(email).filter(AuthService::eligibleForPasswordReset).orElse(null);
        Challenge challenge = otpService.issue(user == null ? null : user.getId(), email, OtpPurpose.PASSWORD_RESET,
            null, ip);
        return OtpChallengeResponse.from(challenge);
    }

    /** Consume resetProof, đổi mật khẩu, thu hồi mọi phiên của user (mọi thiết bị đăng nhập lại). */
    @Transactional
    public void resetPassword(PasswordRequests.Reset request) {
        checkPasswordBytes("newPassword", request.newPassword());
        UUID userId = otpService.consumeResetProof(request.resetProof());
        User user = userRepository.findForUpdate(userId).filter(AuthService::eligibleForPasswordReset)
            .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "RESET_PROOF_INVALID",
                "Phiên đặt lại mật khẩu đã hết hạn, vui lòng yêu cầu mã mới"));
        Instant now = clock.instant();
        user.changePassword(passwordEncoder.encode(request.newPassword()));
        // Flush trước: các câu UPDATE hàng loạt dưới đây xóa persistence context (clearAutomatically).
        userRepository.flush();
        sessionService.revokeAllOfUser(user.getId(), now);
        auditPassword(user, "PASSWORD_RESET", Result.SUCCEEDED, null);
        log.info("User {} đã đặt lại mật khẩu", user.getId());
    }

    /**
     * Đổi mật khẩu của tài khoản LOCAL đang đăng nhập; các phiên khác bị thu hồi, phiên hiện tại giữ nguyên.
     * Sai mật khẩu hiện tại → 400 VALIDATION_ERROR (field currentPassword), tính vào giới hạn đăng nhập sai.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public void changePassword(AuthenticatedUser current, PasswordRequests.Change request, String ip) {
        User user = userRepository.findForUpdate(current.userId()).orElseThrow();
        if (user.getAuthProvider() != AuthProvider.LOCAL || user.getPasswordHash() == null) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "PASSWORD_CHANGE_NOT_SUPPORTED",
                "Tài khoản đăng nhập bằng Google/Facebook không đổi mật khẩu tại đây");
        }
        String key = SecurityRateLimiter.emailKey(user.getEmail());
        long wait = limiter.retryAfterForSubject(Scope.LOGIN, key, loginLimit.maxFailuresPerEmail(),
            loginLimit.window(), true);
        if (wait > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                "Bạn nhập sai quá nhiều lần, vui lòng chờ rồi thử lại", null, Map.of("retryAfterSeconds", wait));
        }
        if (!passwordMatches(request.currentPassword(), user)) {
            limiter.record(Scope.LOGIN, key, ip, false);
            auditPassword(user, "PASSWORD_CHANGE", Result.DENIED, "WRONG_CURRENT_PASSWORD");
            throw ApiException.validation("currentPassword", "Mật khẩu hiện tại không đúng");
        }
        checkPasswordBytes("newPassword", request.newPassword());
        limiter.record(Scope.LOGIN, key, ip, true);
        user.changePassword(passwordEncoder.encode(request.newPassword()));
        userRepository.flush();
        sessionService.revokeOtherSessions(user.getId(), current.sessionId(), clock.instant());
        auditPassword(user, "PASSWORD_CHANGE", Result.SUCCEEDED, null);
        log.info("User {} đã đổi mật khẩu", user.getId());
    }

    // ---------- Hỗ trợ ----------

    /** Actor = chính user đó; ghi sau khi giao dịch kết thúc, lỗi audit không làm hỏng thao tác. */
    private void auditPassword(User user, String action, Result result, String reason) {
        auditService.recordSecurityEvent(new AuditEvent(user.getId(), user.getRole().name(), action, "USER",
            user.getId(), result, reason == null ? null : Map.of("reason", reason)));
    }

    private AuthSessionResponse toResponse(IssuedSession issued) {
        User user = issued.user();
        boolean health = healthProfileRepository.existsByUserId(user.getId());
        boolean equipment = userPreferenceRepository.findByUserId(user.getId())
            .map(p -> p.getEquipmentOnboardingCompletedAt() != null).orElse(false);
        return new AuthSessionResponse(issued.accessToken(), issued.refreshToken(), "Bearer", issued.audience(),
            issued.expiresIn(), AuthUserResponse.from(user, new Onboarding(health, equipment)));
    }

    private boolean passwordMatches(String raw, User user) {
        boolean usable = user != null && user.getPasswordHash() != null;
        boolean matches = utf8Length(raw) <= BCRYPT_MAX_BYTES
            && passwordEncoder.matches(raw, usable ? user.getPasswordHash() : dummyPasswordHash);
        return usable && matches;
    }

    private static boolean eligibleForPasswordReset(User user) {
        return user.getRole() == UserRole.USER && user.isActive() && user.getAuthProvider() == AuthProvider.LOCAL;
    }

    private static void checkPasswordBytes(String field, String password) {
        if (utf8Length(password) > BCRYPT_MAX_BYTES) {
            throw ApiException.validation(field, "Mật khẩu quá dài (tối đa 72 byte)");
        }
    }

    private static int utf8Length(String value) {
        return value.getBytes(StandardCharsets.UTF_8).length;
    }

    private static ApiException accountPending(Map<String, Object> details) {
        return new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_PENDING",
            "Tài khoản chưa xác minh email. Nhập mã đã gửi tới email để tiếp tục.", null, details);
    }

    private static ApiException otpInvalid() {
        return new ApiException(HttpStatus.BAD_REQUEST, "OTP_INVALID", "Mã xác minh không đúng");
    }
}
