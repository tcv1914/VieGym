package com.viegym.backend.workout;

import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.workout.dto.CalendarDtos.CalendarDay;
import com.viegym.backend.workout.dto.CalendarDtos.CalendarSummary;
import com.viegym.backend.workout.dto.CalendarDtos.CalendarView;
import com.viegym.backend.workout.dto.CalendarDtos.Streak;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lịch tháng và chuỗi ngày tập (docs/43, BR-W15/16). Tính lúc đọc từ {@code workout_logs} và
 * {@code workout_schedules}, không lưu bảng riêng. Hai truy vấn gom nhóm theo ngày cho lịch tháng.
 */
@Service
public class WorkoutCalendarService {
    private static final Pattern MONTH = Pattern.compile("\\d{4}-\\d{2}");
    private static final String MONTH_ERROR = "Tháng không hợp lệ (định dạng YYYY-MM, từ 2000-01 đến 2099-12)";

    private final JdbcTemplate jdbc;
    private final UserRepository userRepository;
    private final Clock clock;

    public WorkoutCalendarService(JdbcTemplate jdbc, UserRepository userRepository, Clock clock) {
        this.jdbc = jdbc;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public CalendarView calendar(UUID userId, String month) {
        LocalDate today = today(userId);
        YearMonth ym = month == null ? YearMonth.from(today) : parse(month);
        LocalDate from = ym.atDay(1);
        LocalDate to = ym.atEndOfMonth();

        // Mỗi ngày: [logCount, freeLogCount, plannedCount, completedCount, cancelledCount, missedCount]
        Map<LocalDate, int[]> byDate = new TreeMap<>();
        jdbc.query("""
            SELECT l.workout_date AS d, COUNT(*) AS logs, COUNT(*) FILTER (WHERE s.workout_program_id IS NULL) AS free
            FROM workout_logs l JOIN workout_schedules s ON s.id = l.workout_schedule_id
            WHERE l.user_id = ? AND l.workout_date BETWEEN ? AND ?
            GROUP BY l.workout_date
            """, rs -> {
            int[] c = byDate.computeIfAbsent(rs.getObject("d", LocalDate.class), k -> new int[6]);
            c[0] = rs.getInt("logs");
            c[1] = rs.getInt("free");
        }, userId, from, to);
        jdbc.query("""
            SELECT scheduled_date AS d,
                   COUNT(*) FILTER (WHERE status = 'PLANNED') AS scheduled,
                   COUNT(*) FILTER (WHERE status = 'MISSED') AS missed,
                   COUNT(*) FILTER (WHERE status = 'COMPLETED') AS completed,
                   COUNT(*) FILTER (WHERE status = 'CANCELLED') AS cancelled
            FROM workout_schedules WHERE user_id = ? AND scheduled_date BETWEEN ? AND ?
            GROUP BY scheduled_date
            """, rs -> {
            int[] c = byDate.computeIfAbsent(rs.getObject("d", LocalDate.class), k -> new int[6]);
            c[2] = rs.getInt("scheduled");
            c[3] = rs.getInt("completed");
            c[4] = rs.getInt("cancelled");
            c[5] = rs.getInt("missed");
        }, userId, from, to);

        int[] total = new int[6];
        int workoutDays = 0;
        List<CalendarDay> days = new ArrayList<>();
        for (Map.Entry<LocalDate, int[]> e : byDate.entrySet()) {
            int[] c = e.getValue();
            if (c[0] + c[2] + c[3] + c[4] + c[5] == 0) {
                continue;
            }
            days.add(new CalendarDay(e.getKey(), c[0], c[1], c[2], c[3], c[4], c[5]));
            for (int i = 0; i < 6; i++) {
                total[i] += c[i];
            }
            if (c[0] > 0) {
                workoutDays++;
            }
        }
        return new CalendarView(ym.toString(), from, to, today, days,
            new CalendarSummary(workoutDays, total[0], total[1], total[2], total[3], total[4], total[5]),
            streak(userId, today));
    }

    /** Chuỗi ngày tập theo hôm nay thực của user (BR-W16). */
    @Transactional(readOnly = true)
    public Streak streak(UUID userId) {
        return streak(userId, today(userId));
    }

    private Streak streak(UUID userId, LocalDate today) {
        List<LocalDate> dates = jdbc.queryForList("""
            SELECT DISTINCT workout_date FROM workout_logs
            WHERE user_id = ? AND workout_date <= ? ORDER BY workout_date
            """, LocalDate.class, userId, today);
        if (dates.isEmpty()) {
            return new Streak(0, 0, null, false);
        }
        int longest = 0;
        int run = 0;
        LocalDate previous = null;
        for (LocalDate d : dates) {
            run = previous != null && previous.plusDays(1).equals(d) ? run + 1 : 1;
            longest = Math.max(longest, run);
            previous = d;
        }
        LocalDate last = dates.get(dates.size() - 1);
        boolean activeToday = last.equals(today);
        // `run` là độ dài dãy kết thúc ở ngày tập cuối; là chuỗi hiện tại nếu ngày cuối là hôm nay/hôm qua.
        int current = activeToday || last.equals(today.minusDays(1)) ? run : 0;
        return new Streak(current, longest, last, activeToday);
    }

    private static YearMonth parse(String month) {
        if (!MONTH.matcher(month).matches()) {
            throw ApiException.validation("month", MONTH_ERROR);
        }
        int year = Integer.parseInt(month.substring(0, 4));
        int m = Integer.parseInt(month.substring(5));
        if (year < 2000 || year > 2099 || m < 1 || m > 12) {
            throw ApiException.validation("month", MONTH_ERROR);
        }
        return YearMonth.of(year, m);
    }

    private LocalDate today(UUID userId) {
        String timezone = userRepository.findById(userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản"))
            .getTimezone();
        return LocalDate.now(clock.withZone(ZoneId.of(timezone)));
    }
}
