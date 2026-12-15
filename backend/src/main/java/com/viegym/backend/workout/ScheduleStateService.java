package com.viegym.backend.workout;

import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cutoff lịch (docs/53 D1): 23:59:59 ngày {@code scheduledDate} theo timezone user + grace 4 giờ. Lịch PLANNED quá
 * cutoff + grace, không có session active → MISSED, materialize lười khi đọc (không cần job nền).
 *
 * <p>Read model chạy trong giao dịch read-only (dashboard, progress, calendar) gọi {@link #materializeMissed}
 * ở controller trước, trong giao dịch riêng.
 */
@Service
public class ScheduleStateService {
    public static final Duration GRACE = Duration.ofHours(4);

    private final JdbcTemplate jdbc;
    private final UserRepository userRepository;
    private final Clock clock;

    public ScheduleStateService(JdbcTemplate jdbc, UserRepository userRepository, Clock clock) {
        this.jdbc = jdbc;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    /** Ngày nghiệp vụ hiệu lực: lịch có ngày trước ngày này là đã quá cutoff + grace. */
    public static LocalDate effectiveToday(Instant now, ZoneId zone) {
        return LocalDate.ofInstant(now.minus(GRACE), zone);
    }

    public LocalDate effectiveToday(User user) {
        return effectiveToday(clock.instant(), ZoneId.of(user.getTimezone()));
    }

    public boolean isOverdue(LocalDate scheduledDate, User user) {
        return scheduledDate.isBefore(effectiveToday(user));
    }

    @Transactional
    public int materializeMissed(UUID userId) {
        User user = userRepository.findById(userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản"));
        return materializeMissed(user);
    }

    /** Chạy trong giao dịch hiện tại (phải ghi được). Gọi trước khi nạp entity lịch để không đọc bản cũ. */
    @Transactional
    public int materializeMissed(User user) {
        return jdbc.update("""
            UPDATE workout_schedules s SET status = 'MISSED', updated_at = ?
            WHERE s.user_id = ? AND s.status = 'PLANNED' AND s.scheduled_date < ?
              AND NOT EXISTS (SELECT 1 FROM workout_sessions w
                              WHERE w.workout_schedule_id = s.id AND w.status IN ('IN_PROGRESS', 'PAUSED'))
            """, java.sql.Timestamp.from(clock.instant().truncatedTo(ChronoUnit.MICROS)), user.getId(),
            effectiveToday(user));
    }
}
