package com.viegym.backend.workout;

import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.exercise.entity.Exercise;
import com.viegym.backend.exercise.repository.ExerciseRepository;
import com.viegym.backend.workout.WorkoutHistoryQueries.LastPerformance;
import com.viegym.backend.workout.dto.LogDtos.LogDetail;
import com.viegym.backend.workout.dto.SessionDtos.FinishExercise;
import com.viegym.backend.workout.dto.SessionDtos.FinishRequest;
import com.viegym.backend.workout.dto.SessionDtos.FinishSet;
import com.viegym.backend.workout.dto.SessionDtos.PerformedSet;
import com.viegym.backend.workout.dto.SessionDtos.SessionExercise;
import com.viegym.backend.workout.dto.SessionDtos.SessionView;
import com.viegym.backend.workout.entity.PlannedExercise;
import com.viegym.backend.workout.entity.RecordType;
import com.viegym.backend.workout.entity.ScheduleStatus;
import com.viegym.backend.workout.entity.SessionStatus;
import com.viegym.backend.workout.entity.WorkoutDay;
import com.viegym.backend.workout.entity.WorkoutExercise;
import com.viegym.backend.workout.entity.WorkoutSchedule;
import com.viegym.backend.workout.entity.WorkoutSession;
import com.viegym.backend.workout.repository.WorkoutScheduleRepository;
import com.viegym.backend.workout.repository.WorkoutSessionRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Buổi tập trực tiếp (API_specs §4, docs/53 D4–D6). Một session active/user (khóa hàng users khi start + partial
 * UNIQUE), chuyển trạng thái trên dòng session đã khóa ({@code SELECT … FOR UPDATE}, kèm @Version). Finish tạo log,
 * set, PR trong cùng giao dịch và chuyển session/schedule sang COMPLETED.
 */
@Service
public class WorkoutSessionService {
    public static final int MAX_KEY_LENGTH = 100;

    private final UserRepository userRepository;
    private final WorkoutScheduleRepository scheduleRepository;
    private final WorkoutSessionRepository sessionRepository;
    private final ExerciseRepository exerciseRepository;
    private final ScheduleStateService states;
    private final WorkoutHistoryQueries history;
    private final WorkoutLogService logService;
    private final JdbcTemplate jdbc;
    private final com.viegym.backend.media.CatalogMedia media;
    private final EntityManager entityManager;
    private final Clock clock;

    public WorkoutSessionService(UserRepository userRepository, WorkoutScheduleRepository scheduleRepository,
                                 WorkoutSessionRepository sessionRepository, ExerciseRepository exerciseRepository,
                                 ScheduleStateService states, WorkoutHistoryQueries history,
                                 WorkoutLogService logService, JdbcTemplate jdbc, EntityManager entityManager,
                                 Clock clock, com.viegym.backend.media.CatalogMedia media) {
        this.media = media;
        this.userRepository = userRepository;
        this.scheduleRepository = scheduleRepository;
        this.sessionRepository = sessionRepository;
        this.exerciseRepository = exerciseRepository;
        this.states = states;
        this.history = history;
        this.logService = logService;
        this.jdbc = jdbc;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    /**
     * Start session cho lịch PLANNED. Retry cùng Idempotency-Key (hoặc start lại đúng lịch đang tập) trả session cũ.
     * Đã có session active ở lịch khác → 409 ACTIVE_SESSION_EXISTS ({@code data.activeSessionId}).
     */
    @Transactional
    public SessionView start(UUID userId, UUID scheduleId, String idempotencyKey) {
        String key = normalizeKey(idempotencyKey);
        User user = userRepository.findForUpdate(userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản"));
        if (key != null) {
            var previous = sessionRepository.findByUserIdAndStartRequestKey(userId, key);
            if (previous.isPresent()) {
                if (!previous.get().getScheduleId().equals(scheduleId)) {
                    throw keyReused();
                }
                return view(previous.get());
            }
        }
        states.materializeMissed(user);
        WorkoutSchedule schedule = scheduleRepository.findOwnedForUpdate(scheduleId, userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy lịch tập"));
        var active = sessionRepository.findActive(userId);
        if (active.isPresent()) {
            if (active.get().getScheduleId().equals(scheduleId)) {
                return view(active.get());
            }
            throw new ApiException(HttpStatus.CONFLICT, "ACTIVE_SESSION_EXISTS",
                "Bạn đang có một buổi tập dở. Hãy hoàn thành hoặc bỏ buổi đó trước.", null,
                Map.of("activeSessionId", active.get().getId()));
        }
        if (schedule.getStatus() != ScheduleStatus.PLANNED) {
            throw invalidTransition(switch (schedule.getStatus()) {
                case MISSED -> "Lịch đã quá hạn, không bắt đầu được.";
                case COMPLETED -> "Buổi tập này đã hoàn thành.";
                default -> "Lịch đã bị hủy.";
            });
        }
        // Log ghi theo ngày của lịch: lịch ngày sau hôm nay sẽ làm chuỗi/thống kê/PR của hôm nay không được tính.
        LocalDate today = LocalDate.now(clock.withZone(ZoneId.of(user.getTimezone())));
        if (schedule.getScheduledDate().isAfter(today)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SCHEDULE_IN_FUTURE",
                "Lịch tập này ở ngày sau hôm nay, chưa bắt đầu được. Hãy chuyển lịch sang hôm nay hoặc chờ đến ngày tập.");
        }
        WorkoutSession session = new WorkoutSession(userId, schedule.getId(), schedule.getTitle(),
            snapshot(schedule.getWorkoutDay()), key, now());
        sessionRepository.saveAndFlush(session);
        return view(session);
    }

    @Transactional(readOnly = true)
    public SessionView active(UUID userId) {
        return sessionRepository.findActive(userId).map(this::view).orElse(null);
    }

    @Transactional(readOnly = true)
    public SessionView get(UUID userId, UUID id) {
        return view(sessionRepository.findByIdAndUserId(id, userId).orElseThrow(WorkoutSessionService::notFound));
    }

    @Transactional
    public SessionView pause(UUID userId, UUID id) {
        WorkoutSession session = lock(userId, id);
        if (session.getStatus() != SessionStatus.IN_PROGRESS) {
            throw invalidTransition("Chỉ tạm dừng được buổi đang tập.");
        }
        session.pause(now());
        sessionRepository.flush();
        return view(session);
    }

    @Transactional
    public SessionView resume(UUID userId, UUID id) {
        WorkoutSession session = lock(userId, id);
        if (session.getStatus() != SessionStatus.PAUSED) {
            throw invalidTransition("Chỉ tiếp tục được buổi đang tạm dừng.");
        }
        session.resume(now());
        sessionRepository.flush();
        return view(session);
    }

    /** Bỏ buổi: không tạo log/PR. Lịch đã quá cutoff + grace → MISSED; chưa quá thì vẫn PLANNED (start lại được). */
    @Transactional
    public SessionView discard(UUID userId, UUID id, String reason) {
        WorkoutSession session = lock(userId, id);
        if (!session.getStatus().isActive()) {
            throw invalidTransition("Chỉ bỏ được buổi đang tập.");
        }
        session.discard(WorkoutProgramService.blankToNull(reason), now());
        sessionRepository.flush();
        states.materializeMissed(userRepository.findById(userId).orElseThrow());
        return view(session);
    }

    /**
     * Atomically validate log, tính thời lượng/volume/PR, tạo log và chuyển session + schedule sang COMPLETED.
     * Retry cùng Idempotency-Key trả log cũ.
     */
    @Transactional
    public LogDetail finish(UUID userId, UUID id, FinishRequest request, String idempotencyKey) {
        String key = normalizeKey(idempotencyKey);
        if (key != null) {
            var previous = sessionRepository.findByUserIdAndFinishRequestKey(userId, key);
            if (previous.isPresent()) {
                if (!previous.get().getId().equals(id)) {
                    throw keyReused();
                }
                return logOf(userId, id);
            }
        }
        WorkoutSession session = lock(userId, id);
        if (session.getStatus() == SessionStatus.COMPLETED) {
            UUID logId = logIdOf(id);
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION", "Buổi tập đã hoàn thành.", null,
                logId == null ? null : Map.of("workoutLogId", logId));
        }
        if (!session.getStatus().isActive()) {
            throw invalidTransition("Buổi tập đã bị bỏ.");
        }
        WorkoutSchedule schedule = scheduleRepository.findOwnedForUpdate(session.getScheduleId(), userId)
            .orElseThrow(WorkoutSessionService::notFound);
        Map<UUID, Exercise> exercises = validate(session, request);
        // Không tick hiệp nào thì không phải buổi tập hoàn thành (không cộng chuỗi/thống kê); buổi vẫn mở để bỏ hoặc tiếp tục.
        boolean anySetCompleted = request.exercises().stream().flatMap(e -> e.sets().stream())
            .anyMatch(s -> s.completed() == null || s.completed());
        if (!anySetCompleted) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "NO_COMPLETED_SETS",
                "Bạn chưa hoàn thành hiệp nào. Hãy tick ít nhất một hiệp hoặc bỏ buổi tập này.");
        }

        Instant now = now();
        int durationSeconds = session.activeSecondsAt(now);
        session.finish(key, now);
        schedule.complete(now);
        entityManager.flush();

        UUID logId = UUID.randomUUID();
        Map<UUID, PlannedExercise> planned = session.getPlannedSnapshot().stream()
            .collect(Collectors.toMap(PlannedExercise::exerciseId, Function.identity(), (a, b) -> a));
        List<FinishExercise> items = request.exercises();
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        List<Object[]> exerciseRows = new ArrayList<>();
        List<Object[]> setRows = new ArrayList<>();
        Map<UUID, Integer> sortOrders = new HashMap<>();
        for (int i = 0; i < items.size(); i++) {
            FinishExercise e = items.get(i);
            int sortOrder = e.sortOrder() != null ? e.sortOrder() : i + 1;
            sortOrders.put(e.exerciseId(), sortOrder);
            BigDecimal volume = BigDecimal.ZERO.setScale(2);
            boolean anyCompleted = false;
            UUID exerciseLogId = UUID.randomUUID();
            for (FinishSet s : e.sets()) {
                boolean completed = s.completed() == null || s.completed();
                anyCompleted |= completed;
                if (completed && s.reps() != null && s.weightKg() != null) {
                    volume = volume.add(s.weightKg().multiply(BigDecimal.valueOf(s.reps())));
                }
                setRows.add(new Object[] {UUID.randomUUID(), exerciseLogId, s.setNumber(), s.reps(), s.weightKg(),
                    s.durationSeconds(), s.rpe(), completed, Timestamp.from(now)});
            }
            volume = volume.setScale(2, RoundingMode.HALF_UP);
            total = total.add(volume);
            PlannedExercise p = planned.get(e.exerciseId());
            String name = p != null ? p.name() : exercises.get(e.exerciseId()).getName();
            boolean completed = e.completed() != null ? e.completed() : anyCompleted;
            exerciseRows.add(new Object[] {exerciseLogId, logId, e.exerciseId(), truncate(name, 180), sortOrder,
                e.durationSeconds(), volume, completed, Timestamp.from(now)});
        }

        String programName = schedule.getWorkoutDay() != null ? schedule.getWorkoutDay().getProgram().getName() : null;
        jdbc.update("""
            INSERT INTO workout_logs (id, user_id, workout_session_id, workout_schedule_id, workout_date, title_snapshot,
                                      program_name_snapshot, started_at, completed_at, duration_seconds,
                                      total_volume_kg, note, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """, logId, userId, session.getId(), schedule.getId(), schedule.getScheduledDate(),
            truncate(session.getTitle(), 160), programName == null ? null : truncate(programName, 100),
            Timestamp.from(session.getStartedAt()), Timestamp.from(now), durationSeconds, total,
            WorkoutProgramService.blankToNull(request.note()), Timestamp.from(now));
        jdbc.batchUpdate("""
            INSERT INTO workout_exercise_logs (id, workout_log_id, exercise_id, exercise_name_snapshot, sort_order,
                                               duration_seconds, exercise_volume_kg, completed, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """, exerciseRows);
        if (!setRows.isEmpty()) {
            jdbc.batchUpdate("""
                INSERT INTO workout_set_logs (id, workout_exercise_log_id, set_number, reps, weight_kg,
                                              duration_seconds, rpe, completed, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, setRows);
        }
        updateRecords(userId, logId, items, now);
        return logOf(userId, id);
    }

    // ---- PR (D6) ----

    /**
     * Ứng viên mỗi bài từ hiệp completed có reps ≥ 1: MAX_WEIGHT/MAX_VOLUME chỉ xét hiệp có tạ ngoài (&gt; 0 kg).
     * Chỉ ghi khi lớn hơn hẳn record cũ; lần đầu là PR với previousValue null. Mỗi lần phá lưu một event.
     */
    private void updateRecords(UUID userId, UUID logId, List<FinishExercise> items, Instant now) {
        for (FinishExercise e : items) {
            Map<RecordType, BigDecimal> candidates = new LinkedHashMap<>();
            for (FinishSet s : e.sets()) {
                boolean completed = s.completed() == null || s.completed();
                if (!completed || s.reps() == null || s.reps() < 1) {
                    continue;
                }
                candidates.merge(RecordType.MAX_REPS, BigDecimal.valueOf(s.reps()), BigDecimal::max);
                if (s.weightKg() != null && s.weightKg().signum() > 0) {
                    candidates.merge(RecordType.MAX_WEIGHT, s.weightKg(), BigDecimal::max);
                    candidates.merge(RecordType.MAX_VOLUME, s.weightKg().multiply(BigDecimal.valueOf(s.reps())),
                        BigDecimal::max);
                }
            }
            for (RecordType type : RecordType.values()) {
                BigDecimal value = candidates.get(type);
                if (value == null) {
                    continue;
                }
                value = value.setScale(2, RoundingMode.HALF_UP);
                List<BigDecimal> current = jdbc.queryForList("""
                    SELECT value FROM personal_records WHERE user_id = ? AND exercise_id = ? AND record_type = ?
                    FOR UPDATE
                    """, BigDecimal.class, userId, e.exerciseId(), type.name());
                BigDecimal previous = current.isEmpty() ? null : current.get(0);
                if (previous != null && value.compareTo(previous) <= 0) {
                    continue;
                }
                if (previous == null) {
                    jdbc.update("""
                        INSERT INTO personal_records (user_id, exercise_id, record_type, value, achieved_at,
                                                      workout_log_id, created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """, userId, e.exerciseId(), type.name(), value, Timestamp.from(now), logId,
                        Timestamp.from(now), Timestamp.from(now));
                } else {
                    jdbc.update("""
                        UPDATE personal_records SET value = ?, achieved_at = ?, workout_log_id = ?, updated_at = ?
                        WHERE user_id = ? AND exercise_id = ? AND record_type = ?
                        """, value, Timestamp.from(now), logId, Timestamp.from(now), userId, e.exerciseId(),
                        type.name());
                }
                jdbc.update("""
                    INSERT INTO personal_record_events (user_id, exercise_id, record_type, value, previous_value,
                                                        achieved_at, workout_log_id, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, userId, e.exerciseId(), type.name(), value, previous, Timestamp.from(now), logId,
                    Timestamp.from(now));
            }
        }
    }

    // ---- kiểm tra log (D5) ----

    /**
     * Lỗi nghiệp vụ → 422 SESSION_LOG_INVALID với field path như {@code exercises[0].sets[1].setNumber}: bài phải
     * thuộc snapshot hoặc là bài PUBLIC đang dùng được, không trùng bài, sortOrder không trùng, setNumber liên tục
     * từ 1. Lỗi kiểu/khoảng (reps, kg, rpe) đã bị Bean Validation chặn (400 VALIDATION_ERROR).
     */
    private Map<UUID, Exercise> validate(WorkoutSession session, FinishRequest request) {
        Set<UUID> plannedIds = session.getPlannedSnapshot().stream().map(PlannedExercise::exerciseId)
            .collect(Collectors.toSet());
        Map<UUID, Exercise> found = new HashMap<>();
        exerciseRepository.findAllById(request.exercises().stream().map(FinishExercise::exerciseId).toList())
            .forEach(x -> found.put(x.getId(), x));
        Map<String, String> errors = new LinkedHashMap<>();
        Set<UUID> seen = new HashSet<>();
        Set<Integer> sortOrders = new HashSet<>();
        for (int i = 0; i < request.exercises().size(); i++) {
            FinishExercise e = request.exercises().get(i);
            String base = "exercises[" + i + "]";
            Exercise x = found.get(e.exerciseId());
            if (!plannedIds.contains(e.exerciseId()) && (x == null || !x.isAvailable())) {
                errors.put(base + ".exerciseId", "Bài tập không thuộc buổi này hoặc không còn sử dụng được");
            } else if (x == null) {
                errors.put(base + ".exerciseId", "Bài tập không tồn tại");
            }
            if (!seen.add(e.exerciseId())) {
                errors.put(base + ".exerciseId", "Bài tập bị gửi trùng");
            }
            int sortOrder = e.sortOrder() != null ? e.sortOrder() : i + 1;
            if (!sortOrders.add(sortOrder)) {
                errors.put(base + ".sortOrder", "Thứ tự bài bị trùng");
            }
            for (int k = 0; k < e.sets().size(); k++) {
                if (e.sets().get(k).setNumber() != k + 1) {
                    errors.put(base + ".sets[" + k + "].setNumber", "Số thứ tự hiệp phải liên tục từ 1");
                }
            }
        }
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "SESSION_LOG_INVALID",
                "Kết quả buổi tập không hợp lệ", errors);
        }
        return found;
    }

    // ---- chung ----

    private List<PlannedExercise> snapshot(WorkoutDay day) {
        if (day == null) {
            return List.of();
        }
        return day.sortedExercises().stream().map(e -> {
            Exercise x = e.getExercise();
            return new PlannedExercise(x.getId(), x.getName(), x.getNameVi(), e.getSortOrder(), e.getTargetSets(),
                e.getTargetRepsMin(), e.getTargetRepsMax(), e.getTargetDurationSeconds(), e.getTargetWeightKg(),
                e.getRestSeconds(), e.getNote(), x.getMovementPattern());
        }).toList();
    }

    SessionView view(WorkoutSession s) {
        List<PlannedExercise> planned = s.getPlannedSnapshot().stream()
            .sorted(Comparator.comparingInt(PlannedExercise::sortOrder)).toList();
        Map<UUID, LastPerformance> last = history.lastPerformance(s.getUserId(),
            planned.stream().map(PlannedExercise::exerciseId).toList());
        // Ảnh lấy từ thư viện hiện tại (snapshot cũ không lưu ảnh).
        Map<UUID, String> legacy = new HashMap<>();
        exerciseRepository.findAllById(planned.stream().map(PlannedExercise::exerciseId).distinct().toList())
            .forEach(x -> legacy.put(x.getId(), x.getThumbnailUrl()));
        Map<UUID, String> thumbs = media.exerciseImages(legacy);
        List<SessionExercise> exercises = planned.stream().map(p -> {
            LastPerformance l = last.get(p.exerciseId());
            return new SessionExercise(p.exerciseId(), p.name(), p.nameVi(), p.sortOrder(), p.targetSets(),
                p.targetRepsMin(), p.targetRepsMax(), p.targetDurationSeconds(), p.targetWeightKg(), p.restSeconds(),
                p.note(), p.movementPattern(), l == null ? null : new com.viegym.backend.workout.dto.SessionDtos
                .LastPerformance(l.date(), l.sets().stream().map(x -> new PerformedSet(x.reps(), x.weightKg()))
                .toList()), thumbs.get(p.exerciseId()));
        }).toList();
        UUID logId = s.getStatus() == SessionStatus.COMPLETED ? logIdOf(s.getId()) : null;
        return new SessionView(s.getId(), s.getScheduleId(), s.getStatus(), s.getTitle(), s.getStartedAt(),
            s.getPausedAt(), s.getTotalPausedSeconds(), clock.instant(), s.getFinishedAt(), s.getDiscardedAt(), logId,
            s.getVersion(), exercises);
    }

    private LogDetail logOf(UUID userId, UUID sessionId) {
        UUID logId = logIdOf(sessionId);
        return logService.detail(userId, logId).orElseThrow(WorkoutSessionService::notFound);
    }

    private UUID logIdOf(UUID sessionId) {
        List<UUID> ids = jdbc.queryForList("SELECT id FROM workout_logs WHERE workout_session_id = ?", UUID.class,
            sessionId);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private WorkoutSession lock(UUID userId, UUID id) {
        return sessionRepository.findOwnedForUpdate(id, userId).orElseThrow(WorkoutSessionService::notFound);
    }

    private static String normalizeKey(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        String k = key.strip();
        if (k.length() > MAX_KEY_LENGTH) {
            throw ApiException.validation("Idempotency-Key", "Idempotency-Key tối đa " + MAX_KEY_LENGTH + " ký tự");
        }
        return k;
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static ApiException invalidTransition(String message) {
        return new ApiException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION", message);
    }

    private static ApiException keyReused() {
        return new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED",
            "Idempotency-Key đã dùng cho một yêu cầu khác");
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy buổi tập");
    }
}
