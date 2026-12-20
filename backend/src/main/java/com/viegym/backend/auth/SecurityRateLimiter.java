package com.viegym.backend.auth;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Bộ đếm/cooldown bền vững trên bảng {@code security_rate_limit_events} (database.md §4.4): đúng cả khi
 * restart hay chạy nhiều instance. Khóa chủ thể (email, challengeId) chỉ lưu dạng SHA-256. Trả 429 trong thời
 * gian chờ, không tự đổi tài khoản sang LOCKED.
 */
@Component
@EnableScheduling
public class SecurityRateLimiter {
    public enum Scope {
        LOGIN,
        OTP_SEND,
        OTP_VERIFY
    }

    private static final Duration RETENTION = Duration.ofHours(24);

    /** Kết quả {@link #reserveFailure}: được phép thì {@code eventId} là dòng "thất bại" đã giữ chỗ. */
    public record Reservation(UUID eventId, long retryAfter) {
        public boolean allowed() {
            return eventId != null;
        }
    }

    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final TransactionTemplate requiresNew;

    public SecurityRateLimiter(JdbcTemplate jdbc, Clock clock, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Khóa giao dịch ({@code pg_advisory_xact_lock}) theo chủ thể rồi theo IP — luôn cùng thứ tự nên không
     * deadlock giữa các request. Khóa giữ tới khi commit/rollback, nên "kiểm giới hạn rồi ghi" trong cùng giao
     * dịch là nguyên tử với các request song song. Bắt buộc gọi trong giao dịch.
     */
    public void lock(Scope scope, String subjectKeyHash, String ip) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("SecurityRateLimiter.lock cần giao dịch đang mở");
        }
        if (subjectKeyHash != null) {
            jdbc.queryForObject("select pg_advisory_xact_lock(hashtext(?), hashtext(?))::text", String.class,
                "rl:" + scope.name() + ":subject", subjectKeyHash);
        }
        String normalized = normalizeIp(ip);
        if (normalized != null) {
            jdbc.queryForObject("select pg_advisory_xact_lock(hashtext(?), hashtext(?))::text", String.class,
                "rl:" + scope.name() + ":ip", normalized);
        }
    }

    /**
     * Giữ chỗ một lần thử TRƯỚC khi so mật khẩu: trong giao dịch riêng (commit ngay), khóa chủ thể + IP, kiểm
     * số lần sai rồi ghi sẵn một dòng thất bại. N request song song chỉ có tối đa {@code max} request được so
     * mật khẩu. Đúng mật khẩu → {@link #markSucceeded}; không muốn tính lần này → {@link #release}.
     */
    public Reservation reserveFailure(Scope scope, String subjectKeyHash, String ip, int maxPerSubject,
                                      int maxPerIp, Duration window) {
        return requiresNew.execute(status -> {
            lock(scope, subjectKeyHash, ip);
            long wait = Math.max(retryAfterForSubject(scope, subjectKeyHash, maxPerSubject, window, true),
                retryAfterForIp(scope, ip, maxPerIp, window, true));
            if (wait > 0) {
                return new Reservation(null, wait);
            }
            UUID id = jdbc.queryForObject("""
                insert into security_rate_limit_events (scope, subject_key_hash, ip_address, succeeded, created_at)
                values (?, ?, ?::inet, false, ?) returning id
                """, UUID.class, scope.name(), subjectKeyHash, normalizeIp(ip), Timestamp.from(clock.instant()));
            return new Reservation(id, 0);
        });
    }

    /** Lần thử đã giữ chỗ là đúng: đổi thành dòng thành công (xóa bộ đếm sai của chủ thể, BR-A09). */
    public void markSucceeded(Reservation reservation) {
        jdbc.update("update security_rate_limit_events set succeeded = true where id = ?", reservation.eventId());
    }

    /** Bỏ lần thử đã giữ chỗ (không tính sai cũng không tính đúng). */
    public void release(Reservation reservation) {
        jdbc.update("delete from security_rate_limit_events where id = ?", reservation.eventId());
    }

    public static String emailKey(String email) {
        return TokenService.sha256Hex("email:" + email.trim().toLowerCase(Locale.ROOT));
    }

    public void record(Scope scope, String subjectKeyHash, String ip, boolean succeeded) {
        jdbc.update("""
            insert into security_rate_limit_events (scope, subject_key_hash, ip_address, succeeded, created_at)
            values (?, ?, ?::inet, ?, ?)
            """, scope.name(), subjectKeyHash, normalizeIp(ip), succeeded, Timestamp.from(clock.instant()));
    }

    /**
     * Số giây phải chờ theo chủ thể; 0 = được phép. {@code failuresOnly}: chỉ đếm lần thất bại, và một lần
     * thành công của chủ thể xóa các lần sai trước đó (đăng nhập đúng xóa bộ đếm email, BR-A09).
     */
    public long retryAfterForSubject(Scope scope, String subjectKeyHash, int max, Duration window,
                                     boolean failuresOnly) {
        Instant now = clock.instant();
        Instant since = now.minus(window);
        if (failuresOnly) {
            Timestamp lastSuccess = jdbc.queryForObject("""
                select max(created_at) from security_rate_limit_events
                where scope = ? and subject_key_hash = ? and succeeded and created_at > ?
                """, Timestamp.class, scope.name(), subjectKeyHash, Timestamp.from(since));
            if (lastSuccess != null) {
                since = lastSuccess.toInstant();
            }
        }
        List<Instant> recent = jdbc.queryForList("""
                select created_at from security_rate_limit_events
                where scope = ? and subject_key_hash = ? and created_at > ?
                """ + (failuresOnly ? " and not succeeded" : "") + " order by created_at desc limit ?",
                Timestamp.class, scope.name(), subjectKeyHash, Timestamp.from(since), max)
            .stream().map(Timestamp::toInstant).toList();
        return retryAfter(recent, max, window, now);
    }

    /** Như {@link #retryAfterForSubject} nhưng theo IP nguồn (không bị xóa bởi lần thành công). */
    public long retryAfterForIp(Scope scope, String ip, int max, Duration window, boolean failuresOnly) {
        String normalized = normalizeIp(ip);
        if (normalized == null) {
            return 0;
        }
        Instant now = clock.instant();
        List<Instant> recent = jdbc.queryForList("""
                select created_at from security_rate_limit_events
                where scope = ? and ip_address = ?::inet and created_at > ?
                """ + (failuresOnly ? " and not succeeded" : "") + " order by created_at desc limit ?",
                Timestamp.class, scope.name(), normalized, Timestamp.from(now.minus(window)), max)
            .stream().map(Timestamp::toInstant).toList();
        return retryAfter(recent, max, window, now);
    }

    /** Lần gần nhất của chủ thể trong scope (vd. lần gửi OTP cuối tới một email), hoặc null. */
    public Instant lastEvent(Scope scope, String subjectKeyHash, Duration lookback) {
        Timestamp last = jdbc.queryForObject("""
            select max(created_at) from security_rate_limit_events
            where scope = ? and subject_key_hash = ? and created_at > ?
            """, Timestamp.class, scope.name(), subjectKeyHash, Timestamp.from(clock.instant().minus(lookback)));
        return last == null ? null : last.toInstant();
    }

    /**
     * {@code recentDesc}: tối đa {@code max} sự kiện mới nhất trong cửa sổ, mới trước. Đủ {@code max} thì chờ
     * tới khi sự kiện thứ {@code max} (tính từ mới nhất) rời cửa sổ.
     */
    static long retryAfter(List<Instant> recentDesc, int max, Duration window, Instant now) {
        if (recentDesc.size() < max) {
            return 0;
        }
        Instant releaseAt = recentDesc.get(max - 1).plus(window);
        return Math.max(1, Duration.between(now, releaseAt).toSeconds() + 1);
    }

    /** Retention ngắn (database.md §4.4). */
    @Scheduled(fixedDelay = 3_600_000, initialDelay = 600_000)
    public void purgeOld() {
        jdbc.update("delete from security_rate_limit_events where created_at < ?",
            Timestamp.from(clock.instant().minus(RETENTION)));
    }

    // MockMvc/servlet trả IP dạng chữ; giá trị lạ (không phải IP) thì bỏ để cast ::inet không lỗi.
    private static String normalizeIp(String ip) {
        if (ip == null || ip.isBlank() || !ip.matches("[0-9a-fA-F:.]+")) {
            return null;
        }
        return ip;
    }
}
