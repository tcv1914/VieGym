package com.viegym.backend.auth.otp;

import com.viegym.backend.auth.SecurityRateLimiter;
import com.viegym.backend.auth.SecurityRateLimiter.Scope;
import com.viegym.backend.auth.TokenService;
import com.viegym.backend.common.exception.ApiException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cơ chế OTP dùng chung cho REGISTER và PASSWORD_RESET (API_specs §2, docs/51 D2): mã 6 số, chỉ lưu BCrypt,
 * TTL, cooldown gửi lại, giới hạn số lần thử. Không log mã/hash. Việc nghiệp vụ sau khi verify (kích hoạt,
 * cấp resetProof) do AuthService làm trong cùng giao dịch.
 *
 * <p>Challenge "mồi" ({@code userId == null}) dùng cho email không đủ điều kiện: lưu và trả về y như thật,
 * đếm vào cùng giới hạn gửi, nhưng không gửi email và verify luôn sai — client không phân biệt được.
 */
@Service
@EnableConfigurationProperties(OtpProperties.class)
public class OtpService {
    private final OtpCodeRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher events;
    private final SecurityRateLimiter limiter;
    private final OtpProperties properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public OtpService(OtpCodeRepository repository, PasswordEncoder passwordEncoder,
                      ApplicationEventPublisher events, SecurityRateLimiter limiter, OtpProperties properties,
                      Clock clock) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.events = events;
        this.limiter = limiter;
        this.properties = properties;
        this.clock = clock;
    }

    /** Challenge trả cho client; {@code challengeId} là id dòng otp_codes. */
    public record Challenge(UUID challengeId, String maskedDestination, OtpPurpose purpose, Instant expiresAt,
                            Instant resendAvailableAt) {
        static Challenge of(OtpCode code) {
            return new Challenge(code.getId(), mask(code.getDestination()), code.getPurpose(), code.getExpiresAt(),
                code.getResendAvailableAt());
        }
    }

    /**
     * 0 = được gửi mã mới tới email này từ IP này; > 0 = số giây phải chờ. Không ghi gì, nhưng khóa
     * (advisory) email + IP tới hết giao dịch: người gọi phải {@link #issue} trong CÙNG giao dịch, để request
     * song song (đăng ký/quên mật khẩu bắn cùng lúc) phải chờ và thấy lần gửi vừa commit — không lách được
     * cooldown và giới hạn số lần gửi.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public long sendRetryAfter(String email, String ip) {
        String key = SecurityRateLimiter.emailKey(email);
        limiter.lock(Scope.OTP_SEND, key, ip);
        long wait = Math.max(
            limiter.retryAfterForSubject(Scope.OTP_SEND, key, properties.maxSendsPerDestination(),
                properties.sendWindow(), false),
            limiter.retryAfterForIp(Scope.OTP_SEND, ip, properties.maxSendsPerIp(), properties.sendWindow(), false));
        // Cooldown giữa hai lần gửi tới cùng một email, kể cả qua challenge khác (đăng ký lại, quên mật khẩu).
        Instant last = limiter.lastEvent(Scope.OTP_SEND, key, properties.resendCooldown());
        if (last != null) {
            wait = Math.max(wait, secondsUntil(last.plus(properties.resendCooldown())));
        }
        return wait;
    }

    /**
     * Tạo challenge mới và (nếu thật) gửi mã sau khi commit. Gọi sau khi đã kiểm {@link #sendRetryAfter}.
     * {@code userId == null} → challenge mồi.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Challenge issue(UUID userId, String email, OtpPurpose purpose, String pendingPasswordHash, String ip) {
        Instant now = clock.instant();
        String code = newCode();
        OtpCode otp = repository.save(new OtpCode(userId, email, purpose, passwordEncoder.encode(code),
            properties.maxAttempts(), pendingPasswordHash, now, now.plus(properties.codeTtl()),
            now.plus(properties.resendCooldown())));
        limiter.record(Scope.OTP_SEND, SecurityRateLimiter.emailKey(email), ip, true);
        if (userId != null) {
            events.publishEvent(new OtpRequested(otp.getId(), email, purpose, code, properties.codeTtl()));
        }
        return Challenge.of(otp);
    }

    /** Challenge đang dùng được để tiếp tục xác minh tài khoản PENDING khi đăng nhập, nếu có. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Challenge reusableLoginChallenge(UUID userId) {
        return repository.findReusableLoginChallenge(userId, clock.instant()).map(Challenge::of).orElse(null);
    }

    /**
     * Gửi lại mã cho challenge còn mở. Challenge lạ/đã dùng/sai purpose → 400 OTP_INVALID; trong cooldown →
     * 429 OTP_COOLDOWN + Retry-After.
     */
    @Transactional
    public Challenge resend(UUID challengeId, OtpPurpose purpose, String ip) {
        OtpCode otp = repository.findForUpdate(challengeId)
            .filter(o -> o.getPurpose() == purpose && o.getConsumedAt() == null)
            .orElseThrow(OtpService::invalid);
        Instant now = clock.instant();
        long wait = Math.max(secondsUntil(otp.getResendAvailableAt()), sendRetryAfter(otp.getDestination(), ip));
        if (wait > 0) {
            throw cooldown(wait);
        }
        String code = newCode();
        otp.reissue(passwordEncoder.encode(code), now.plus(properties.codeTtl()),
            now.plus(properties.resendCooldown()));
        limiter.record(Scope.OTP_SEND, SecurityRateLimiter.emailKey(otp.getDestination()), ip, true);
        if (!otp.isDecoy()) {
            events.publishEvent(new OtpRequested(otp.getId(), otp.getDestination(), purpose, code,
                properties.codeTtl()));
        }
        return Challenge.of(otp);
    }

    /**
     * Kiểm mã và consume challenge. Sai mã tăng attempt_count và vẫn được commit (người gọi đặt
     * {@code noRollbackFor = ApiException.class}). Trả challenge đã khóa dòng để người gọi làm tiếp trong
     * cùng giao dịch.
     */
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = ApiException.class)
    public OtpCode verifyAndConsume(UUID challengeId, OtpPurpose purpose, String code, String ip) {
        long ipWait = limiter.retryAfterForIp(Scope.OTP_VERIFY, ip, properties.maxVerifyFailuresPerIp(),
            properties.sendWindow(), true);
        if (ipWait > 0) {
            throw attemptsExceeded(ipWait);
        }
        OtpCode otp = repository.findForUpdate(challengeId).orElse(null);
        Instant now = clock.instant();
        String subject = TokenService.sha256Hex("otp:" + challengeId);
        // Challenge lạ, sai purpose hoặc đã dùng: cùng một lỗi, không tiết lộ gì thêm.
        if (otp == null || otp.getPurpose() != purpose || otp.getConsumedAt() != null) {
            limiter.record(Scope.OTP_VERIFY, subject, ip, false);
            throw invalid();
        }
        if (otp.attemptsExhausted()) {
            throw attemptsExceeded(secondsUntil(otp.getResendAvailableAt()));
        }
        if (!now.isBefore(otp.getExpiresAt())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OTP_EXPIRED", "Mã đã hết hạn, vui lòng yêu cầu mã mới");
        }
        // BCrypt.matches so sánh hằng thời gian; challenge mồi có hash của mã không ai biết.
        if (otp.isDecoy() || !passwordEncoder.matches(code, otp.getCodeHash())) {
            otp.recordFailedAttempt();
            limiter.record(Scope.OTP_VERIFY, subject, ip, false);
            if (otp.attemptsExhausted()) {
                throw attemptsExceeded(secondsUntil(otp.getResendAvailableAt()));
            }
            throw invalid();
        }
        otp.consume(now);
        limiter.record(Scope.OTP_VERIFY, subject, ip, true);
        repository.consumeOthers(otp.getUserId(), purpose, otp.getId(), now);
        return otp;
    }

    /** Gắn resetProof (một lần, TTL ngắn) vào challenge PASSWORD_RESET vừa verify; trả proof gốc. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String attachResetProof(OtpCode otp, String rawProof) {
        otp.attachResetProof(TokenService.sha256Hex(rawProof), clock.instant().plus(properties.resetProofTtl()));
        repository.save(otp);
        return rawProof;
    }

    /** Consume resetProof; trả userId. Proof lạ/hết hạn/đã dùng → 400 RESET_PROOF_INVALID. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID consumeResetProof(String rawProof) {
        Instant now = clock.instant();
        OtpCode otp = repository.findByResetProofForUpdate(TokenService.sha256Hex(rawProof))
            .filter(o -> o.getPurpose() == OtpPurpose.PASSWORD_RESET && o.resetProofUsable(now))
            .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "RESET_PROOF_INVALID",
                "Phiên đặt lại mật khẩu đã hết hạn, vui lòng yêu cầu mã mới"));
        otp.consumeResetProof(now);
        // Proof khác (nếu có) của cùng user cũng hết hiệu lực.
        repository.saveAndFlush(otp);
        repository.consumeAllResetProofs(otp.getUserId(), now);
        return otp.getUserId();
    }

    public Duration codeTtl() {
        return properties.codeTtl();
    }

    private String newCode() {
        return "%06d".formatted(random.nextInt(1_000_000));
    }

    private long secondsUntil(Instant t) {
        Instant now = clock.instant();
        return t.isAfter(now) ? Math.max(1, Duration.between(now, t).toSeconds() + 1) : 0;
    }

    /** a***@example.com; phần trước @ ngắn thì chỉ giữ ký tự đầu. */
    static String mask(String email) {
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(at);
    }

    public static ApiException cooldown(long seconds) {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "OTP_COOLDOWN",
            "Vui lòng chờ trước khi yêu cầu mã mới", null, Map.of("retryAfterSeconds", Math.max(1, seconds)));
    }

    private static ApiException attemptsExceeded(long seconds) {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "OTP_ATTEMPTS_EXCEEDED",
            "Bạn đã nhập sai quá nhiều lần, vui lòng yêu cầu mã mới", null,
            Map.of("retryAfterSeconds", Math.max(1, seconds)));
    }

    private static ApiException invalid() {
        return new ApiException(HttpStatus.BAD_REQUEST, "OTP_INVALID", "Mã xác minh không đúng");
    }
}
