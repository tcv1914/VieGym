package com.viegym.backend.workout;

import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.common.web.PageResponse;
import com.viegym.backend.exercise.entity.Exercise;
import com.viegym.backend.exercise.repository.ExerciseRepository;
import com.viegym.backend.health.repository.HealthProfileRepository;
import com.viegym.backend.workout.dto.LogDtos.ExerciseProgress;
import com.viegym.backend.workout.dto.LogDtos.LogDetail;
import com.viegym.backend.workout.dto.LogDtos.LogExercise;
import com.viegym.backend.workout.dto.LogDtos.LogRecord;
import com.viegym.backend.workout.dto.LogDtos.LogSet;
import com.viegym.backend.workout.dto.LogDtos.LogSummary;
import com.viegym.backend.workout.dto.LogDtos.PersonalRecordItem;
import com.viegym.backend.workout.dto.LogDtos.ProgressPoint;
import com.viegym.backend.workout.entity.RecordType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Đọc lịch sử buổi tập, kỷ lục và tiến bộ theo bài (API_specs §4, docs/53 §3, D5–D6). Log chỉ sinh ra từ finish
 * session; mọi truy vấn kèm user hiện tại (log người khác → 404).
 */
@Service
public class WorkoutLogService {
    static final int MAX_PAGE_SIZE = 100;
    static final int DEFAULT_RANGE_DAYS = 90;
    static final int MAX_RANGE_DAYS = 366;
    static final BigDecimal MET_STRENGTH = new BigDecimal("5.0");
    static final BigDecimal MET_CARDIO = new BigDecimal("7.0");

    /** Tổng hiệp dự kiến lấy từ snapshot session; log cũ (snapshot rỗng) dùng số hiệp đã ghi. */
    private static final String PLANNED_SETS = """
        (SELECT COALESCE(SUM((x->>'targetSets')::int), 0) FROM jsonb_array_elements(w.planned_snapshot) x)
        """;
    private static final String COMPLETED_SETS = """
        (SELECT count(*) FROM workout_set_logs s JOIN workout_exercise_logs e ON e.id = s.workout_exercise_log_id
         WHERE e.workout_log_id = l.id AND s.completed)
        """;
    private static final String ALL_SETS = """
        (SELECT count(*) FROM workout_set_logs s JOIN workout_exercise_logs e ON e.id = s.workout_exercise_log_id
         WHERE e.workout_log_id = l.id)
        """;

    private final NamedParameterJdbcTemplate jdbc;
    private final UserRepository userRepository;
    private final ExerciseRepository exerciseRepository;
    private final HealthProfileRepository profileRepository;
    private final Clock clock;
    private final com.viegym.backend.media.CatalogMedia media;

    public WorkoutLogService(NamedParameterJdbcTemplate jdbc, UserRepository userRepository,
                             ExerciseRepository exerciseRepository, HealthProfileRepository profileRepository,
                             Clock clock, com.viegym.backend.media.CatalogMedia media) {
        this.media = media;
        this.jdbc = jdbc;
        this.userRepository = userRepository;
        this.exerciseRepository = exerciseRepository;
        this.profileRepository = profileRepository;
        this.clock = clock;
    }

    /** {@code from}/{@code to} theo ngày tập (timezone user); sort chỉ {@code completedAt,asc|desc}. */
    @Transactional(readOnly = true)
    public PageResponse<LogSummary> list(UUID userId, LocalDate from, LocalDate to, UUID exerciseId, int page,
                                         int size, String sort) {
        if (page < 0) {
            throw ApiException.validation("page", "page phải ≥ 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw ApiException.validation("size", "size từ 1 đến " + MAX_PAGE_SIZE);
        }
        String direction = switch (sort == null ? "completedAt,desc" : sort) {
            case "completedAt,desc", "completedAt" -> "DESC";
            case "completedAt,asc" -> "ASC";
            default -> throw ApiException.validation("sort", "Chỉ hỗ trợ completedAt,asc hoặc completedAt,desc");
        };
        if (from != null && to != null && to.isBefore(from)) {
            throw ApiException.validation("to", "Ngày kết thúc phải từ ngày bắt đầu trở đi");
        }
        StringBuilder where = new StringBuilder(" WHERE l.user_id = :userId");
        MapSqlParameterSource params = new MapSqlParameterSource("userId", userId);
        if (from != null) {
            where.append(" AND l.workout_date >= :from");
            params.addValue("from", from);
        }
        if (to != null) {
            where.append(" AND l.workout_date <= :to");
            params.addValue("to", to);
        }
        if (exerciseId != null) {
            where.append(" AND EXISTS (SELECT 1 FROM workout_exercise_logs x WHERE x.workout_log_id = l.id"
                + " AND x.exercise_id = :exerciseId)");
            params.addValue("exerciseId", exerciseId);
        }
        Long total = jdbc.queryForObject("SELECT count(*) FROM workout_logs l" + where, params, Long.class);
        params.addValue("limit", size).addValue("offset", (long) page * size);
        List<LogSummary> content = jdbc.query("""
            SELECT l.id, l.title_snapshot, l.workout_date, l.started_at, l.completed_at, l.duration_seconds,
                   l.total_volume_kg, l.workout_schedule_id,
            """ + COMPLETED_SETS + " AS completed_sets, " + ALL_SETS + " AS all_sets, " + PLANNED_SETS
            + """
             AS planned_sets,
                   (SELECT count(*) FROM personal_record_events p WHERE p.workout_log_id = l.id) AS pr_count
            FROM workout_logs l JOIN workout_sessions w ON w.id = l.workout_session_id
            """ + where + " ORDER BY l.completed_at " + direction + ", l.id " + direction
            + " LIMIT :limit OFFSET :offset", params, (rs, n) -> {
                int planned = rs.getInt("planned_sets");
                return new LogSummary(rs.getObject("id", UUID.class), rs.getString("title_snapshot"),
                    rs.getObject("workout_date", LocalDate.class), instant(rs, "started_at"),
                    instant(rs, "completed_at"), rs.getInt("duration_seconds"),
                    rs.getBigDecimal("total_volume_kg").setScale(2, RoundingMode.HALF_UP), rs.getInt("completed_sets"),
                    planned > 0 ? planned : rs.getInt("all_sets"), rs.getInt("pr_count"),
                    rs.getObject("workout_schedule_id", UUID.class));
            });
        long totalElements = total == null ? 0 : total;
        int totalPages = (int) ((totalElements + size - 1) / size);
        return new PageResponse<>(content, page, size, totalElements, totalPages, page + 1 < totalPages);
    }

    @Transactional(readOnly = true)
    public LogDetail get(UUID userId, UUID logId) {
        return detail(userId, logId).orElseThrow(() ->
            new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy buổi tập"));
    }

    /** Chi tiết một log; kcal ước tính theo cân nặng hiện tại (D5), không lưu cột. */
    java.util.Optional<LogDetail> detail(UUID userId, UUID logId) {
        MapSqlParameterSource params = new MapSqlParameterSource("userId", userId).addValue("id", logId);
        List<Object[]> headers = jdbc.query("""
            SELECT l.id, l.workout_schedule_id, l.workout_session_id, l.title_snapshot, l.workout_date, l.started_at,
                   l.completed_at, l.duration_seconds, l.total_volume_kg, l.note,
            """ + PLANNED_SETS + " AS planned_sets FROM workout_logs l JOIN workout_sessions w ON w.id = "
            + "l.workout_session_id WHERE l.id = :id AND l.user_id = :userId", params, (rs, n) -> new Object[] {
                rs.getObject("workout_schedule_id", UUID.class), rs.getObject("workout_session_id", UUID.class),
                rs.getString("title_snapshot"), rs.getObject("workout_date", LocalDate.class),
                instant(rs, "started_at"), instant(rs, "completed_at"), rs.getInt("duration_seconds"),
                rs.getBigDecimal("total_volume_kg"), rs.getString("note"), rs.getInt("planned_sets")});
        if (headers.isEmpty()) {
            return java.util.Optional.empty();
        }
        Object[] h = headers.get(0);

        record ExerciseRow(UUID id, UUID exerciseId, String name, String nameVi, int sortOrder, Integer duration,
                           BigDecimal volume, boolean completed, String pattern, String thumbnailUrl) {
        }
        List<ExerciseRow> rows = jdbc.query("""
            SELECT e.id, e.exercise_id, e.exercise_name_snapshot, x.name_vi, e.sort_order, e.duration_seconds,
                   e.exercise_volume_kg, e.completed, x.movement_pattern, x.thumbnail_url
            FROM workout_exercise_logs e JOIN exercises x ON x.id = e.exercise_id
            WHERE e.workout_log_id = :id ORDER BY e.sort_order
            """, params, (rs, n) -> new ExerciseRow(rs.getObject("id", UUID.class),
            rs.getObject("exercise_id", UUID.class), rs.getString("exercise_name_snapshot"), rs.getString("name_vi"),
            rs.getInt("sort_order"), (Integer) rs.getObject("duration_seconds"), rs.getBigDecimal("exercise_volume_kg"),
            rs.getBoolean("completed"), rs.getString("movement_pattern"), rs.getString("thumbnail_url")));
        Map<UUID, List<LogSet>> sets = new HashMap<>();
        jdbc.query("""
            SELECT s.workout_exercise_log_id, s.set_number, s.reps, s.weight_kg, s.duration_seconds, s.rpe, s.completed
            FROM workout_set_logs s JOIN workout_exercise_logs e ON e.id = s.workout_exercise_log_id
            WHERE e.workout_log_id = :id ORDER BY s.set_number
            """, params, rs -> {
            sets.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new LogSet(rs.getInt(2),
                (Integer) intOrNull(rs, 3), rs.getBigDecimal(4), (Integer) intOrNull(rs, 5), rs.getBigDecimal(6),
                rs.getBoolean(7)));
        });

        int completedSets = 0;
        int allSets = 0;
        int cardioSeconds = 0;
        Map<UUID, String> legacy = new HashMap<>();
        rows.forEach(r -> legacy.put(r.exerciseId(), r.thumbnailUrl()));
        Map<UUID, String> images = media.exerciseImages(legacy);
        List<LogExercise> exercises = new ArrayList<>();
        for (ExerciseRow r : rows) {
            List<LogSet> s = sets.getOrDefault(r.id(), List.of());
            completedSets += (int) s.stream().filter(LogSet::completed).count();
            allSets += s.size();
            if ("CARDIO".equals(r.pattern())) {
                cardioSeconds += r.duration() != null ? r.duration()
                    : s.stream().filter(LogSet::completed).mapToInt(x -> x.durationSeconds() == null ? 0
                        : x.durationSeconds()).sum();
            }
            exercises.add(new LogExercise(r.exerciseId(), r.name(), r.nameVi(), r.sortOrder(), r.duration(),
                r.volume().setScale(2, RoundingMode.HALF_UP), r.completed(), s, images.get(r.exerciseId())));
        }
        List<LogRecord> records = jdbc.query("""
            SELECT p.exercise_id, x.name, p.record_type, p.value, p.previous_value
            FROM personal_record_events p JOIN exercises x ON x.id = p.exercise_id
            LEFT JOIN workout_exercise_logs e ON e.workout_log_id = p.workout_log_id AND e.exercise_id = p.exercise_id
            WHERE p.workout_log_id = :id
            ORDER BY e.sort_order NULLS LAST, CASE p.record_type WHEN 'MAX_WEIGHT' THEN 1 WHEN 'MAX_REPS' THEN 2 ELSE 3 END
            """, params, (rs, n) -> {
            RecordType type = RecordType.valueOf(rs.getString("record_type"));
            return new LogRecord(rs.getObject("exercise_id", UUID.class), rs.getString("name"), type,
                scaled(type, rs.getBigDecimal("value")), scaled(type, rs.getBigDecimal("previous_value")), true);
        });
        int duration = (int) h[6];
        int planned = (int) h[9];
        return java.util.Optional.of(new LogDetail(logId, logId, (UUID) h[0], (UUID) h[1], (String) h[2],
            (LocalDate) h[3], (Instant) h[4], (Instant) h[5], duration,
            ((BigDecimal) h[7]).setScale(2, RoundingMode.HALF_UP), kcal(userId, duration, cardioSeconds), true,
            completedSets, planned > 0 ? planned : allSets, (String) h[8], exercises, records));
    }

    /**
     * D5: kcal = MET × cân nặng hiện tại × giờ; MET 7.0 nếu ≥ 50% thời lượng là bài CARDIO, ngược lại 5.0.
     * Không có cân nặng → null.
     */
    BigDecimal kcal(UUID userId, int durationSeconds, int cardioSeconds) {
        BigDecimal weight = profileRepository.findByUserId(userId).map(p -> p.getCurrentWeightKg()).orElse(null);
        if (weight == null) {
            return null;
        }
        BigDecimal met = durationSeconds > 0 && cardioSeconds * 2L >= durationSeconds ? MET_CARDIO : MET_STRENGTH;
        return met.multiply(weight).multiply(BigDecimal.valueOf(durationSeconds))
            .divide(BigDecimal.valueOf(3600), 1, RoundingMode.HALF_UP);
    }

    /** GET /personal-records: kỷ lục hiện tại, mới nhất trước. */
    @Transactional(readOnly = true)
    public PageResponse<PersonalRecordItem> records(UUID userId, UUID exerciseId, RecordType type, int page,
                                                    int size) {
        if (page < 0) {
            throw ApiException.validation("page", "page phải ≥ 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw ApiException.validation("size", "size từ 1 đến " + MAX_PAGE_SIZE);
        }
        StringBuilder where = new StringBuilder(" WHERE r.user_id = :userId");
        MapSqlParameterSource params = new MapSqlParameterSource("userId", userId);
        if (exerciseId != null) {
            where.append(" AND r.exercise_id = :exerciseId");
            params.addValue("exerciseId", exerciseId);
        }
        if (type != null) {
            where.append(" AND r.record_type = :type");
            params.addValue("type", type.name());
        }
        Long total = jdbc.queryForObject("SELECT count(*) FROM personal_records r" + where, params, Long.class);
        params.addValue("limit", size).addValue("offset", (long) page * size);
        List<PersonalRecordItem> content = jdbc.query("""
            SELECT r.id, r.exercise_id, x.name, x.name_vi, r.record_type, r.value, r.achieved_at, r.workout_log_id,
                   (SELECT ev.previous_value FROM personal_record_events ev
                    WHERE ev.user_id = r.user_id AND ev.exercise_id = r.exercise_id AND ev.record_type = r.record_type
                      AND ev.workout_log_id = r.workout_log_id
                    ORDER BY ev.created_at DESC LIMIT 1) AS previous_value
            FROM personal_records r JOIN exercises x ON x.id = r.exercise_id
            """ + where + " ORDER BY r.achieved_at DESC, x.name, r.record_type LIMIT :limit OFFSET :offset",
            params, (rs, n) -> {
                RecordType t = RecordType.valueOf(rs.getString("record_type"));
                return new PersonalRecordItem(rs.getObject("id", UUID.class), rs.getObject("exercise_id", UUID.class),
                    rs.getString("name"), rs.getString("name_vi"), t, scaled(t, rs.getBigDecimal("value")),
                    scaled(t, rs.getBigDecimal("previous_value")), instant(rs, "achieved_at"),
                    rs.getObject("workout_log_id", UUID.class));
            });
        long totalElements = total == null ? 0 : total;
        int totalPages = (int) ((totalElements + size - 1) / size);
        return new PageResponse<>(content, page, size, totalElements, totalPages, page + 1 < totalPages);
    }

    /** Kỷ lục cho ngữ cảnh AI: [tên bài, loại, giá trị, ngày đạt theo timezone user]. */
    @Transactional(readOnly = true)
    public List<AiRecord> recordsForAi(UUID userId, ZoneId zone) {
        return jdbc.query("""
            SELECT x.name, r.record_type, r.value, r.achieved_at FROM personal_records r
            JOIN exercises x ON x.id = r.exercise_id WHERE r.user_id = :userId ORDER BY r.achieved_at DESC, x.name
            """, new MapSqlParameterSource("userId", userId), (rs, n) -> {
            RecordType t = RecordType.valueOf(rs.getString("record_type"));
            return new AiRecord(rs.getString("name"), t, scaled(t, rs.getBigDecimal("value")),
                LocalDate.ofInstant(instant(rs, "achieved_at"), zone));
        });
    }

    public record AiRecord(String exerciseName, RecordType type, BigDecimal value, LocalDate achievedOn) {
    }

    /** Buổi gần nhất cho ngữ cảnh AI. */
    public record RecentWorkout(LocalDate workoutDate, String title, String programName, int exerciseCount,
                                int setCount, int totalReps, BigDecimal totalVolumeKg) {
    }

    @Transactional(readOnly = true)
    public List<RecentWorkout> recent(UUID userId, LocalDate to, int limit) {
        return jdbc.query("""
            SELECT l.workout_date, l.title_snapshot, l.program_name_snapshot, l.total_volume_kg,
                   (SELECT count(*) FROM workout_exercise_logs e WHERE e.workout_log_id = l.id) AS exercises,
                   (SELECT count(*) FROM workout_set_logs s JOIN workout_exercise_logs e
                        ON e.id = s.workout_exercise_log_id WHERE e.workout_log_id = l.id AND s.completed) AS sets,
                   (SELECT COALESCE(SUM(s.reps), 0) FROM workout_set_logs s JOIN workout_exercise_logs e
                        ON e.id = s.workout_exercise_log_id WHERE e.workout_log_id = l.id AND s.completed) AS reps
            FROM workout_logs l WHERE l.user_id = :userId AND l.workout_date <= :to
            ORDER BY l.workout_date DESC, l.completed_at DESC LIMIT :limit
            """, new MapSqlParameterSource("userId", userId).addValue("to", to).addValue("limit", limit),
            (rs, n) -> new RecentWorkout(rs.getObject("workout_date", LocalDate.class), rs.getString("title_snapshot"),
                rs.getString("program_name_snapshot"), rs.getInt("exercises"), rs.getInt("sets"), rs.getInt("reps"),
                rs.getBigDecimal("total_volume_kg").setScale(2, RoundingMode.HALF_UP)));
    }

    /**
     * Tiến bộ theo bài: mặc định 90 ngày đến hôm nay (timezone user), tối đa 366 ngày; chỉ hiệp completed.
     * Mỗi log một điểm, tăng dần theo ngày.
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
            SELECT l.id, l.workout_date, COALESCE(MAX(s.weight_kg), 0) AS max_weight,
                   MAX(ROUND(CASE WHEN s.reps = 1 THEN s.weight_kg ELSE s.weight_kg * (1 + s.reps / 30.0) END, 2))
                       FILTER (WHERE s.weight_kg > 0 AND s.reps BETWEEN 1 AND 12) AS est_1rm,
                   COALESCE(SUM(s.reps * s.weight_kg), 0) AS volume, COALESCE(SUM(s.reps), 0) AS total_reps,
                   COUNT(*) AS set_count
            FROM workout_logs l
            JOIN workout_exercise_logs e ON e.workout_log_id = l.id AND e.exercise_id = :exerciseId
            JOIN workout_set_logs s ON s.workout_exercise_log_id = e.id AND s.completed
            WHERE l.user_id = :userId AND l.workout_date BETWEEN :from AND :to
            GROUP BY l.id, l.workout_date, l.completed_at
            ORDER BY l.workout_date, l.completed_at, l.id
            """, new MapSqlParameterSource("exerciseId", exerciseId).addValue("userId", userId)
            .addValue("from", start).addValue("to", end), WorkoutLogService::point);
        boolean weighted = points.stream().anyMatch(p -> p.maxWeightKg().signum() > 0);
        return new ExerciseProgress(exercise.getId(), exercise.getName(), start, end, weighted, points);
    }

    private static ProgressPoint point(ResultSet rs, int rowNum) throws SQLException {
        BigDecimal est = rs.getBigDecimal("est_1rm");
        return new ProgressPoint(rs.getObject("workout_date", LocalDate.class), rs.getObject("id", UUID.class),
            rs.getBigDecimal("max_weight").setScale(2, RoundingMode.HALF_UP),
            est == null ? null : est.setScale(2, RoundingMode.HALF_UP),
            rs.getBigDecimal("volume").setScale(2, RoundingMode.HALF_UP), rs.getInt("total_reps"),
            rs.getInt("set_count"));
    }

    static BigDecimal scaled(RecordType type, BigDecimal value) {
        if (value == null) {
            return null;
        }
        return type == RecordType.MAX_REPS ? value.setScale(0, RoundingMode.HALF_UP)
            : value.setScale(2, RoundingMode.HALF_UP);
    }

    static Instant instant(ResultSet rs, String column) throws SQLException {
        java.sql.Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    private static Object intOrNull(ResultSet rs, int column) throws SQLException {
        int v = rs.getInt(column);
        return rs.wasNull() ? null : v;
    }

    private LocalDate today(UUID userId) {
        String timezone = userRepository.findById(userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản"))
            .getTimezone();
        return LocalDate.now(clock.withZone(ZoneId.of(timezone)));
    }
}
