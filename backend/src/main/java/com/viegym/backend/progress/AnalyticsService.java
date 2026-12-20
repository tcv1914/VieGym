package com.viegym.backend.progress;

import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.progress.AnalyticsDtos.AnalyticsView;
import com.viegym.backend.progress.AnalyticsDtos.Completion;
import com.viegym.backend.progress.AnalyticsDtos.Previous;
import com.viegym.backend.progress.AnalyticsDtos.Range;
import com.viegym.backend.progress.AnalyticsDtos.RecoveryItem;
import com.viegym.backend.progress.AnalyticsDtos.RecoveryStatus;
import com.viegym.backend.progress.AnalyticsDtos.SeriesPoint;
import com.viegym.backend.progress.AnalyticsDtos.Split;
import com.viegym.backend.progress.AnalyticsDtos.SplitPart;
import com.viegym.backend.progress.AnalyticsDtos.Totals;
import com.viegym.backend.workout.WorkoutScheduleService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phân tích theo kỳ (docs/53 D7) và phục hồi nhóm cơ (D8). Chỉ dữ liệu log từ session COMPLETED, hiệp completed;
 * ngày theo timezone user. Lịch MISSED đã được materialize ở controller trước khi vào giao dịch read-only.
 */
@Service
public class AnalyticsService {
    static final int QUARTER_DAYS = 90;
    static final int RECOVERY_WINDOW_DAYS = 14;
    static final int LARGE_RECOVERY_HOURS = 72;
    static final int SMALL_RECOVERY_HOURS = 48;
    /** Nhóm lớn: ngực, lưng, đùi trước, đùi sau, mông. */
    static final Set<String> LARGE_GROUPS = Set.of("CHEST", "LATS", "UPPER_BACK", "LOWER_BACK", "QUADRICEPS",
        "HAMSTRINGS", "GLUTES");
    private static final Set<String> UPPER_PUSH = Set.of("CHEST", "FRONT_DELTS", "SIDE_DELTS", "TRICEPS");
    private static final Set<String> UPPER_PULL = Set.of("LATS", "UPPER_BACK", "LOWER_BACK", "TRAPS", "REAR_DELTS",
        "BICEPS", "FOREARMS");

    enum Bucket {
        PUSH, PULL, LEGS, OTHER
    }

    private final JdbcTemplate jdbc;
    private final UserRepository userRepository;
    private final Clock clock;

    public AnalyticsService(JdbcTemplate jdbc, UserRepository userRepository, Clock clock) {
        this.jdbc = jdbc;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    /**
     * Kỳ trước cùng độ dài, căn theo kỳ: tuần này Thứ Hai..hôm nay so với tuần trước Thứ Hai..cùng thứ; tháng này
     * từ mùng 1..hôm nay so với tháng trước cùng số ngày (cắt ở cuối tháng); quý (90 ngày trượt) liền kề ngay trước.
     * Trả về {từ, đến}.
     */
    static LocalDate[] previousPeriod(Range range, LocalDate from, LocalDate today) {
        long length = ChronoUnit.DAYS.between(from, today) + 1;
        return switch (range) {
            case WEEK -> {
                LocalDate prevFrom = from.minusWeeks(1);
                yield new LocalDate[] {prevFrom, prevFrom.plusDays(length - 1)};
            }
            case MONTH -> {
                LocalDate prevFrom = from.minusMonths(1);
                LocalDate monthEnd = prevFrom.withDayOfMonth(prevFrom.lengthOfMonth());
                LocalDate prevTo = prevFrom.plusDays(length - 1);
                yield new LocalDate[] {prevFrom, prevTo.isAfter(monthEnd) ? monthEnd : prevTo};
            }
            case QUARTER -> new LocalDate[] {from.minusDays(length), from.minusDays(1)};
        };
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AnalyticsView analytics(UUID userId, Range range) {
        User user = user(userId);
        LocalDate today = LocalDate.now(clock.withZone(ZoneId.of(user.getTimezone())));
        LocalDate from = switch (range) {
            case WEEK -> WorkoutScheduleService.weekStart(today);
            case MONTH -> today.withDayOfMonth(1);
            case QUARTER -> today.minusDays(QUARTER_DAYS - 1L);
        };
        LocalDate[] prev = previousPeriod(range, from, today);
        LocalDate prevFrom = prev[0];
        LocalDate prevTo = prev[1];

        Map<LocalDate, BigDecimal> byDay = new TreeMap<>();
        int[] counts = new int[2]; // [workouts, seconds]
        jdbc.query("""
            SELECT workout_date AS d, COUNT(*) AS workouts, COALESCE(SUM(duration_seconds), 0) AS seconds,
                   COALESCE(SUM(total_volume_kg), 0) AS volume
            FROM workout_logs WHERE user_id = ? AND workout_date BETWEEN ? AND ? GROUP BY workout_date
            """, rs -> {
            byDay.put(rs.getObject("d", LocalDate.class), rs.getBigDecimal("volume"));
            counts[0] += rs.getInt("workouts");
            counts[1] += rs.getInt("seconds");
        }, userId, from, today);
        BigDecimal volume = scaled(byDay.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        Integer completedSets = jdbc.queryForObject("""
            SELECT count(*) FROM workout_logs l
            JOIN workout_exercise_logs e ON e.workout_log_id = l.id
            JOIN workout_set_logs s ON s.workout_exercise_log_id = e.id AND s.completed
            WHERE l.user_id = ? AND l.workout_date BETWEEN ? AND ?
            """, Integer.class, userId, from, today);
        BigDecimal previous = scaled(jdbc.queryForObject("""
            SELECT COALESCE(SUM(total_volume_kg), 0) FROM workout_logs
            WHERE user_id = ? AND workout_date BETWEEN ? AND ?
            """, BigDecimal.class, userId, prevFrom, prevTo));
        BigDecimal overload = previous.signum() == 0 ? null : volume.subtract(previous)
            .multiply(BigDecimal.valueOf(100)).divide(previous, 1, RoundingMode.HALF_UP);

        Map<Bucket, BigDecimal> split = new EnumMap<>(Bucket.class);
        for (Bucket b : Bucket.values()) {
            split.put(b, BigDecimal.ZERO);
        }
        jdbc.query("""
            SELECT x.movement_pattern,
                   (SELECT mg.code FROM exercise_muscle_groups em JOIN muscle_groups mg ON mg.id = em.muscle_group_id
                    WHERE em.exercise_id = x.id AND em.role = 'PRIMARY' ORDER BY mg.sort_order LIMIT 1) AS primary_code,
                   SUM(s.reps * s.weight_kg) AS volume
            FROM workout_logs l
            JOIN workout_exercise_logs e ON e.workout_log_id = l.id
            JOIN workout_set_logs s ON s.workout_exercise_log_id = e.id AND s.completed
            JOIN exercises x ON x.id = e.exercise_id
            WHERE l.user_id = ? AND l.workout_date BETWEEN ? AND ? AND s.reps IS NOT NULL AND s.weight_kg IS NOT NULL
            GROUP BY x.id, x.movement_pattern
            """, rs -> {
            Bucket b = bucket(rs.getString("movement_pattern"), rs.getString("primary_code"));
            split.merge(b, rs.getBigDecimal("volume"), BigDecimal::add);
        }, userId, from, today);

        List<SeriesPoint> series = new ArrayList<>();
        if (range == Range.QUARTER) {
            Map<LocalDate, BigDecimal> weeks = new TreeMap<>();
            for (LocalDate w = WorkoutScheduleService.weekStart(from); !w.isAfter(today); w = w.plusWeeks(1)) {
                weeks.put(w, BigDecimal.ZERO);
            }
            byDay.forEach((d, v) -> weeks.merge(WorkoutScheduleService.weekStart(d), v, BigDecimal::add));
            weeks.forEach((w, v) -> series.add(new SeriesPoint(null, w, scaled(v))));
        } else {
            for (LocalDate d = from; !d.isAfter(today); d = d.plusDays(1)) {
                series.add(new SeriesPoint(d, null, scaled(byDay.getOrDefault(d, BigDecimal.ZERO))));
            }
        }

        int[] completion = new int[2]; // [completed, eligible]
        jdbc.query("""
            SELECT COUNT(*) FILTER (WHERE status = 'COMPLETED') AS completed,
                   COUNT(*) FILTER (WHERE status IN ('COMPLETED', 'MISSED')) AS eligible
            FROM workout_schedules WHERE user_id = ? AND scheduled_date BETWEEN ? AND ?
            """, rs -> {
            completion[0] = rs.getInt("completed");
            completion[1] = rs.getInt("eligible");
        }, userId, from, today);
        BigDecimal rate = completion[1] == 0 ? null : BigDecimal.valueOf(completion[0])
            .divide(BigDecimal.valueOf(completion[1]), 2, RoundingMode.HALF_UP);

        return new AnalyticsView(range, from, today,
            new Totals(volume, counts[0], minutes(counts[1]), completedSets == null ? 0 : completedSets),
            new Previous(previous, prevFrom, prevTo), overload,
            new Split(part(split, Bucket.PUSH, volume), part(split, Bucket.PULL, volume),
                part(split, Bucket.LEGS, volume), part(split, Bucket.OTHER, volume)),
            series, new Completion(completion[0], completion[1], rate));
    }

    /** D8: mỗi nhóm cơ chính (trừ vùng CARDIO), tính từ buổi gần nhất có hiệp completed của bài nhận nhóm đó là chính. */
    @Transactional(readOnly = true)
    public List<RecoveryItem> recovery(UUID userId) {
        user(userId);
        Instant now = clock.instant();
        Map<UUID, Instant> last = new HashMap<>();
        jdbc.query("""
            SELECT em.muscle_group_id, MAX(l.completed_at) AS last
            FROM workout_logs l
            JOIN workout_exercise_logs e ON e.workout_log_id = l.id
            JOIN exercise_muscle_groups em ON em.exercise_id = e.exercise_id AND em.role = 'PRIMARY'
            WHERE l.user_id = ? AND l.completed_at >= ? AND l.completed_at <= ?
              AND EXISTS (SELECT 1 FROM workout_set_logs s WHERE s.workout_exercise_log_id = e.id AND s.completed)
            GROUP BY em.muscle_group_id
            """, rs -> {
            last.put(rs.getObject(1, UUID.class), rs.getTimestamp(2).toInstant());
        }, userId, Timestamp.from(now.minus(Duration.ofDays(RECOVERY_WINDOW_DAYS))), Timestamp.from(now));
        return jdbc.query("""
            SELECT id, code, name FROM muscle_groups WHERE is_active AND region <> 'CARDIO' ORDER BY sort_order
            """, (rs, n) -> {
            UUID id = rs.getObject("id", UUID.class);
            String code = rs.getString("code");
            int recoveryHours = LARGE_GROUPS.contains(code) ? LARGE_RECOVERY_HOURS : SMALL_RECOVERY_HOURS;
            Instant trained = last.get(id);
            if (trained == null) {
                return new RecoveryItem(id, code, rs.getString("name"), null, null, recoveryHours, 100,
                    RecoveryStatus.READY);
            }
            long seconds = Math.max(0, Duration.between(trained, now).getSeconds());
            int pct = (int) Math.min(100, seconds * 100 / (recoveryHours * 3600L));
            RecoveryStatus status = pct >= 100 ? RecoveryStatus.READY
                : pct >= 50 ? RecoveryStatus.PARTIAL : RecoveryStatus.RECOVERING;
            return new RecoveryItem(id, code, rs.getString("name"), trained, (int) (seconds / 3600), recoveryHours,
                pct, status);
        });
    }

    /**
     * D7: *_PUSH → PUSH; *_PULL → PULL; SQUAT/HINGE/LUNGE/ISOLATION_LOWER → LEGS; ISOLATION_UPPER theo nhóm cơ chính
     * (ngực/vai/tay sau → PUSH, lưng/tay trước → PULL); còn lại OTHER.
     */
    static Bucket bucket(String pattern, String primaryMuscle) {
        if (pattern == null) {
            return Bucket.OTHER;
        }
        return switch (pattern) {
            case "HORIZONTAL_PUSH", "VERTICAL_PUSH" -> Bucket.PUSH;
            case "HORIZONTAL_PULL", "VERTICAL_PULL" -> Bucket.PULL;
            case "SQUAT", "HINGE", "LUNGE", "ISOLATION_LOWER" -> Bucket.LEGS;
            case "ISOLATION_UPPER" -> primaryMuscle == null ? Bucket.OTHER
                : UPPER_PUSH.contains(primaryMuscle) ? Bucket.PUSH
                : UPPER_PULL.contains(primaryMuscle) ? Bucket.PULL : Bucket.OTHER;
            default -> Bucket.OTHER;
        };
    }

    private static SplitPart part(Map<Bucket, BigDecimal> split, Bucket b, BigDecimal total) {
        BigDecimal v = scaled(split.get(b));
        BigDecimal pct = total.signum() == 0 ? BigDecimal.ZERO.setScale(1)
            : v.multiply(BigDecimal.valueOf(100)).divide(total, 1, RoundingMode.HALF_UP);
        return new SplitPart(v, pct);
    }

    private User user(UUID userId) {
        return userRepository.findById(userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản"));
    }

    private static int minutes(int seconds) {
        return BigDecimal.valueOf(seconds).divide(BigDecimal.valueOf(60), 0, RoundingMode.HALF_UP).intValue();
    }

    private static BigDecimal scaled(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }
}
