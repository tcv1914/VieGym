package com.viegym.backend.auth;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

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

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public SecurityRateLimiter(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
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
