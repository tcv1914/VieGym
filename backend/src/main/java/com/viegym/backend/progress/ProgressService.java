package com.viegym.backend.progress;

import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.health.entity.HealthProfile;
import com.viegym.backend.health.repository.HealthProfileRepository;
import com.viegym.backend.progress.ProgressDtos.Body;
import com.viegym.backend.progress.ProgressDtos.DayStats;
import com.viegym.backend.progress.ProgressDtos.ProgressSummary;
import com.viegym.backend.progress.ProgressDtos.Streak;
import com.viegym.backend.progress.ProgressDtos.Totals;
import com.viegym.backend.workout.WorkoutCalendarService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read model cho MH26 trên workout log sinh từ session COMPLETED (đợt 5, giữ shape đợt 4). Một truy vấn gom
 * nhóm theo ngày trên cột thời lượng/volume đã tính lúc finish.
 */
@Service
public class ProgressService {
    static final int DAYS = 7;

    private final JdbcTemplate jdbc;
    private final UserRepository userRepository;
    private final HealthProfileRepository profileRepository;
    private final WorkoutCalendarService calendarService;
    private final Clock clock;

    public ProgressService(JdbcTemplate jdbc, UserRepository userRepository, HealthProfileRepository profileRepository,
                           WorkoutCalendarService calendarService, Clock clock) {
        this.jdbc = jdbc;
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.calendarService = calendarService;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ProgressSummary summary(UUID userId) {
        User user = userRepository.findById(userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản"));
        LocalDate today = LocalDate.now(clock.withZone(ZoneId.of(user.getTimezone())));
        LocalDate from = today.minusDays(DAYS - 1L);

        Map<LocalDate, int[]> logs = new HashMap<>(); // [workouts, seconds]
        Map<LocalDate, BigDecimal> volume = new HashMap<>();
        // Đợt 5: log chỉ sinh từ session COMPLETED; thời lượng và volume (hiệp completed) do backend tính lúc finish.
        jdbc.query("""
            SELECT workout_date AS d, COUNT(*) AS workouts, COALESCE(SUM(duration_seconds), 0) AS seconds,
                   COALESCE(SUM(total_volume_kg), 0) AS volume
            FROM workout_logs WHERE user_id = ? AND workout_date BETWEEN ? AND ?
            GROUP BY workout_date
            """, rs -> {
            LocalDate d = rs.getObject("d", LocalDate.class);
            logs.put(d, new int[] {rs.getInt("workouts"), rs.getInt("seconds")});
            volume.put(d, rs.getBigDecimal("volume"));
        }, userId, from, today);

        List<DayStats> days = new ArrayList<>(DAYS);
        BigDecimal totalVolume = scaled(BigDecimal.ZERO);
        int totalSeconds = 0;
        int totalWorkouts = 0;
        for (LocalDate d = from; !d.isAfter(today); d = d.plusDays(1)) {
            int[] l = logs.getOrDefault(d, new int[2]);
            BigDecimal v = scaled(volume.getOrDefault(d, BigDecimal.ZERO));
            days.add(new DayStats(d, v, minutes(l[1]), l[0], d.equals(today)));
            totalVolume = totalVolume.add(v);
            totalSeconds += l[1];
            totalWorkouts += l[0];
        }

        var streak = calendarService.streak(userId);
        HealthProfile p = profileRepository.findByUserId(userId).orElse(null);
        Body body = p == null ? new Body(null, null, null)
            : new Body(p.getCurrentWeightKg(), p.getTargetWeightKg(), p.getBmi());
        return new ProgressSummary(new Streak(streak.current(), streak.longest()), days,
            new Totals(totalVolume, minutes(totalSeconds), totalWorkouts), body);
    }

    private static int minutes(int seconds) {
        return BigDecimal.valueOf(seconds).divide(BigDecimal.valueOf(60), 0, RoundingMode.HALF_UP).intValue();
    }

    private static BigDecimal scaled(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
