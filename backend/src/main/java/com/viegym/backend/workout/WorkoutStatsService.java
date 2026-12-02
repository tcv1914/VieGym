package com.viegym.backend.workout;

import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.exercise.entity.Exercise;
import com.viegym.backend.exercise.repository.ExerciseRepository;
import com.viegym.backend.workout.dto.LogDtos.ExerciseProgress;
import com.viegym.backend.workout.dto.LogDtos.LogRecord;
import com.viegym.backend.workout.dto.LogDtos.ProgressPoint;
import com.viegym.backend.workout.dto.LogDtos.RecordItem;
import com.viegym.backend.workout.dto.LogDtos.RecordList;
import com.viegym.backend.workout.dto.LogDtos.RecordType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kỷ lục cá nhân và tiến bộ theo bài (docs/42 F4, F5). Tính lúc đọc từ bài/hiệp đã ghi, không lưu
 * bảng riêng, nên sửa/xóa log không làm PR lệch. Mỗi chức năng một truy vấn gom nhóm theo bài.
 *
 * <p>Giá trị của một (log, bài), chỉ xét hiệp có tạ ngoài cho hai loại đầu:
 * {@code MAX_WEIGHT} = max(weightKg); {@code EST_1RM} = max(round(weightKg × (1 + reps/30), 2)) với
 * reps ≤ 12 (Epley); {@code MAX_REPS} = max(reps), chỉ khi mọi hiệp của bài trong log đó đều 0 kg.
 */
@Service
public class WorkoutStatsService {
    static final int DEFAULT_RANGE_DAYS = 90;
    static final int MAX_RANGE_DAYS = 366;

    /** Cột giá trị của một (log, bài); dùng chung cho chi tiết log và danh sách kỷ lục. */
    private static final String PER_LOG_VALUES = """
        MAX(s.weight_kg) FILTER (WHERE s.weight_kg > 0) AS max_weight,
        MAX(ROUND(s.weight_kg * (1 + s.reps / 30.0), 2)) FILTER (WHERE s.weight_kg > 0 AND s.reps <= 12) AS est_1rm,
        CASE WHEN MAX(s.weight_kg) = 0 THEN MAX(s.reps) END AS max_reps
        """;

    private final JdbcTemplate jdbc;
    private final UserRepository userRepository;
    private final ExerciseRepository exerciseRepository;
    private final Clock clock;

    public WorkoutStatsService(JdbcTemplate jdbc, UserRepository userRepository,
                               ExerciseRepository exerciseRepository, Clock clock) {
        this.jdbc = jdbc;
        this.userRepository = userRepository;
        this.exerciseRepository = exerciseRepository;
        this.clock = clock;
    }

    /**
     * Kỷ lục mà log lập được: giá trị của log lớn hơn hẳn giá trị tốt nhất của mọi log trước nó
     * (theo {@code (workout_date, created_at, id)}) của cùng user, cùng bài. Không có log trước có
     * giá trị cùng loại → không phải kỷ lục (lần đầu tập không tính). Thứ tự theo bài trong log.
     */
    @Transactional(readOnly = true)
    public List<LogRecord> recordsForLog(UUID userId, UUID logId, List<UUID> exerciseOrder,
                                         Map<UUID, String> exerciseNames) {
        if (exerciseOrder.isEmpty()) {
            return List.of();
        }
        List<LogRecord> records = new ArrayList<>();
        jdbc.query("""
            WITH target AS (
                SELECT id, user_id, workout_date, created_at FROM workout_logs WHERE id = ? AND user_id = ?
            ), per_log AS (
                SELECT e.exercise_id, e.workout_log_id AS log_id,
            """ + PER_LOG_VALUES + """
                FROM target t
                JOIN workout_logs l ON l.user_id = t.user_id
                    AND (l.workout_date, l.created_at, l.id) <= (t.workout_date, t.created_at, t.id)
                JOIN workout_log_exercises e ON e.workout_log_id = l.id
                JOIN workout_set_logs s ON s.log_exercise_id = e.id
                WHERE e.exercise_id IN (SELECT exercise_id FROM workout_log_exercises WHERE workout_log_id = t.id)
                GROUP BY e.exercise_id, e.workout_log_id
            ), previous AS (
                SELECT exercise_id, MAX(max_weight) AS max_weight, MAX(est_1rm) AS est_1rm, MAX(max_reps) AS max_reps
                FROM per_log WHERE log_id <> ? GROUP BY exercise_id
            )
            SELECT c.exercise_id, c.max_weight, p.max_weight AS prev_weight, c.est_1rm, p.est_1rm AS prev_1rm,
                   c.max_reps, p.max_reps AS prev_reps
            FROM per_log c JOIN previous p ON p.exercise_id = c.exercise_id
            WHERE c.log_id = ?
            """, rs -> {
            UUID exerciseId = rs.getObject("exercise_id", UUID.class);
            String name = exerciseNames.get(exerciseId);
            addIfBeaten(records, exerciseId, name, RecordType.MAX_WEIGHT, rs.getBigDecimal("max_weight"),
                rs.getBigDecimal("prev_weight"));
            addIfBeaten(records, exerciseId, name, RecordType.EST_1RM, rs.getBigDecimal("est_1rm"),
                rs.getBigDecimal("prev_1rm"));
            addIfBeaten(records, exerciseId, name, RecordType.MAX_REPS, rs.getBigDecimal("max_reps"),
                rs.getBigDecimal("prev_reps"));
        }, logId, userId, logId, logId);
        records.sort(Comparator.<LogRecord>comparingInt(r -> exerciseOrder.indexOf(r.exerciseId()))
            .thenComparing(LogRecord::type));
        return records;
    }

    /** Kỷ lục hiện tại, mỗi (bài, loại) một dòng; hòa thì lấy log sớm nhất. Sắp theo tên bài. */
    @Transactional(readOnly = true)
    public RecordList records(UUID userId) {
        return new RecordList(jdbc.query("""
            WITH per_log AS (
                SELECT e.exercise_id, l.id AS log_id, l.workout_date, l.created_at,
            """ + PER_LOG_VALUES + """
                FROM workout_logs l
                JOIN workout_log_exercises e ON e.workout_log_id = l.id
                JOIN workout_set_logs s ON s.log_exercise_id = e.id
                WHERE l.user_id = ?
                GROUP BY e.exercise_id, l.id, l.workout_date, l.created_at
            ), vals AS (
                SELECT exercise_id, log_id, workout_date, created_at, 'MAX_WEIGHT' AS type, 1 AS type_order,
                       max_weight AS value FROM per_log WHERE max_weight IS NOT NULL
                UNION ALL
                SELECT exercise_id, log_id, workout_date, created_at, 'EST_1RM', 2, est_1rm
                FROM per_log WHERE est_1rm IS NOT NULL
                UNION ALL
                SELECT exercise_id, log_id, workout_date, created_at, 'MAX_REPS', 3, max_reps
                FROM per_log WHERE max_reps IS NOT NULL
            ), ranked AS (
                SELECT v.*, ROW_NUMBER() OVER (PARTITION BY exercise_id, type
                    ORDER BY value DESC, workout_date, created_at, log_id) AS rn
                FROM vals v
            )
            SELECT r.exercise_id, x.name, r.type, r.value, r.workout_date, r.log_id
            FROM ranked r JOIN exercises x ON x.id = r.exercise_id
            WHERE r.rn = 1
            ORDER BY x.name, r.type_order
            """, WorkoutStatsService::recordItem, userId));
    }

    /**
     * Mặc định 90 ngày đến hôm nay (múi giờ user), tối đa 366 ngày. Bài đã ẩn vẫn xem được; chỉ
     * dữ liệu của user hiện tại. Mỗi log một điểm, tăng dần theo ngày.
     */
    @Transactional(readOnly = true)
    public ExerciseProgress progress(UUID userId, UUID exerciseId, LocalDate from, LocalDate to) {
        LocalDate end = to != null ? to : (from != null ? from.plusDays(DEFAULT_RANGE_DAYS - 1) : today(userId));
        LocalDate start = from != null ? from : end.minusDays(DEFAULT_RANGE_DAYS - 1);
        if (start.isAfter(end)) {
            throw ApiException.validation("from", "Ngày bắt đầu phải trước hoặc bằng ngày kết thúc");
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_RANGE_DAYS) {
            throw ApiException.validation("to", "Khoảng ngày tối đa " + MAX_RANGE_DAYS + " ngày");
        }
        Exercise exercise = exerciseRepository.findById(exerciseId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy bài tập"));
        List<ProgressPoint> points = jdbc.query("""
            SELECT l.id, l.workout_date, MAX(s.weight_kg) AS max_weight,
                   MAX(ROUND(s.weight_kg * (1 + s.reps / 30.0), 2))
                       FILTER (WHERE s.weight_kg > 0 AND s.reps <= 12) AS est_1rm,
                   SUM(s.reps * s.weight_kg) AS volume, SUM(s.reps) AS total_reps, COUNT(*) AS set_count
            FROM workout_logs l
            JOIN workout_log_exercises e ON e.workout_log_id = l.id AND e.exercise_id = ?
            JOIN workout_set_logs s ON s.log_exercise_id = e.id
            WHERE l.user_id = ? AND l.workout_date BETWEEN ? AND ?
            GROUP BY l.id, l.workout_date, l.created_at
            ORDER BY l.workout_date, l.created_at, l.id
            """, WorkoutStatsService::point, exerciseId, userId, start, end);
        boolean weighted = points.stream().anyMatch(p -> p.maxWeightKg().signum() > 0);
        return new ExerciseProgress(exercise.getId(), exercise.getName(), start, end, weighted, points);
    }

    private static void addIfBeaten(List<LogRecord> records, UUID exerciseId, String name, RecordType type,
                                    BigDecimal value, BigDecimal previous) {
        if (value != null && previous != null && value.compareTo(previous) > 0) {
            records.add(new LogRecord(exerciseId, name, type, scaled(type, value), scaled(type, previous)));
        }
    }

    private static BigDecimal scaled(RecordType type, BigDecimal value) {
        return type == RecordType.MAX_REPS ? value.setScale(0, RoundingMode.UNNECESSARY)
            : value.setScale(2, RoundingMode.HALF_UP);
    }

    private static RecordItem recordItem(ResultSet rs, int rowNum) throws SQLException {
        RecordType type = RecordType.valueOf(rs.getString("type"));
        return new RecordItem(rs.getObject("exercise_id", UUID.class), rs.getString("name"), type,
            scaled(type, rs.getBigDecimal("value")), rs.getObject("workout_date", LocalDate.class),
            rs.getObject("log_id", UUID.class));
    }

    private static ProgressPoint point(ResultSet rs, int rowNum) throws SQLException {
        BigDecimal est = rs.getBigDecimal("est_1rm");
        return new ProgressPoint(rs.getObject("workout_date", LocalDate.class), rs.getObject("id", UUID.class),
            rs.getBigDecimal("max_weight").setScale(2, RoundingMode.HALF_UP),
            est == null ? null : est.setScale(2, RoundingMode.HALF_UP),
            rs.getBigDecimal("volume").setScale(2, RoundingMode.HALF_UP), rs.getInt("total_reps"),
            rs.getInt("set_count"));
    }

    private LocalDate today(UUID userId) {
        String timezone = userRepository.findById(userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản"))
            .getTimezone();
        return LocalDate.now(clock.withZone(ZoneId.of(timezone)));
    }
}
