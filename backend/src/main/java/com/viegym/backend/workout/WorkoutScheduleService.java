package com.viegym.backend.workout;

import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.workout.dto.ScheduleDtos.ActiveSessionRef;
import com.viegym.backend.workout.dto.ScheduleDtos.CreateScheduleRequest;
import com.viegym.backend.workout.dto.ScheduleDtos.DayRef;
import com.viegym.backend.workout.dto.ScheduleDtos.GenerateResult;
import com.viegym.backend.workout.dto.ScheduleDtos.GenerateSchedulesRequest;
import com.viegym.backend.workout.dto.ScheduleDtos.ScheduleDetail;
import com.viegym.backend.workout.dto.ScheduleDtos.ScheduleItem;
import com.viegym.backend.workout.dto.ScheduleDtos.ScheduleList;
import com.viegym.backend.workout.dto.ScheduleDtos.UpdateScheduleRequest;
import com.viegym.backend.workout.entity.ScheduleStatus;
import com.viegym.backend.workout.entity.WorkoutDay;
import com.viegym.backend.workout.entity.WorkoutExercise;
import com.viegym.backend.workout.entity.WorkoutProgram;
import com.viegym.backend.workout.entity.WorkoutSchedule;
import com.viegym.backend.workout.entity.WorkoutSession;
import com.viegym.backend.workout.repository.WorkoutDayRepository;
import com.viegym.backend.workout.repository.WorkoutProgramRepository;
import com.viegym.backend.workout.repository.WorkoutScheduleRepository;
import com.viegym.backend.workout.repository.WorkoutSessionRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lịch tập (API_specs §4, docs/53 D1). Ngày theo timezone user; trạng thái PLANNED → COMPLETED (finish session) |
 * MISSED (materialize lười) | CANCELLED (trước cutoff + grace). Ghi lịch khóa hàng users như giáo án/session.
 */
@Service
public class WorkoutScheduleService {
    public static final int MAX_RANGE_DAYS = 62;
    public static final int MAX_PER_DAY = 5;

    private final UserRepository userRepository;
    private final WorkoutDayRepository dayRepository;
    private final WorkoutProgramRepository programRepository;
    private final WorkoutScheduleRepository scheduleRepository;
    private final WorkoutSessionRepository sessionRepository;
    private final WorkoutProgramService programService;
    private final ScheduleStateService states;
    private final WorkoutHistoryQueries history;
    private final Clock clock;

    public WorkoutScheduleService(UserRepository userRepository, WorkoutDayRepository dayRepository,
                                  WorkoutProgramRepository programRepository,
                                  WorkoutScheduleRepository scheduleRepository,
                                  WorkoutSessionRepository sessionRepository, WorkoutProgramService programService,
                                  ScheduleStateService states, WorkoutHistoryQueries history, Clock clock) {
        this.userRepository = userRepository;
        this.dayRepository = dayRepository;
        this.programRepository = programRepository;
        this.scheduleRepository = scheduleRepository;
        this.sessionRepository = sessionRepository;
        this.programService = programService;
        this.states = states;
        this.history = history;
        this.clock = clock;
    }

    /** Khoảng đóng [from, to]; không gửi gì = tuần hiện tại (Thứ Hai–Chủ nhật). Materialize MISSED trước. */
    @Transactional
    public ScheduleList list(UUID userId, LocalDate from, LocalDate to, ScheduleStatus status) {
        states.materializeMissed(findUser(userId));
        return query(userId, from, to, status);
    }

    /** Không ghi: dùng trong read model read-only (dashboard, AI) sau khi đã materialize ở controller. */
    @Transactional(readOnly = true)
    public ScheduleList query(UUID userId, LocalDate from, LocalDate to, ScheduleStatus status) {
        if (from == null && to == null) {
            from = weekStart(today(findUser(userId)));
            to = from.plusDays(6);
        } else if (from == null || to == null) {
            throw ApiException.validation(from == null ? "from" : "to", "Cần gửi cả from và to");
        }
        if (to.isBefore(from)) {
            throw ApiException.validation("to", "Ngày kết thúc phải từ ngày bắt đầu trở đi");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_RANGE_DAYS) {
            throw ApiException.validation("to", "Khoảng ngày tối đa " + MAX_RANGE_DAYS + " ngày");
        }
        List<WorkoutSchedule> schedules = status == null
            ? scheduleRepository.findInRange(userId, from, to)
            : scheduleRepository.findInRange(userId, from, to, status);
        return new ScheduleList(from, to, toItems(schedules));
    }

    @Transactional
    public ScheduleDetail get(UUID userId, UUID id) {
        states.materializeMissed(findUser(userId));
        return toDetail(scheduleRepository.findOwned(id, userId).orElseThrow(WorkoutScheduleService::notFound));
    }

    @Transactional
    public ScheduleDetail create(UUID userId, CreateScheduleRequest request) {
        User user = lockUser(userId);
        WorkoutDay day = null;
        UUID programId = request.workoutProgramId();
        if (request.workoutDayId() != null) {
            day = dayRepository.findOwned(request.workoutDayId(), userId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy buổi tập trong giáo án của bạn"));
            if (day.isArchived()) {
                throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE",
                    "Buổi này đã bị gỡ khỏi giáo án, hãy chọn buổi khác");
            }
            if (programId != null && !programId.equals(day.getProgram().getId())) {
                throw ApiException.validation("workoutDayId", "Buổi không thuộc giáo án đã chọn");
            }
            programId = day.getProgram().getId();
            checkExercisesUsable(day);
        } else {
            if (programId != null) {
                programRepository.findByIdAndUserIdAndDeletedAtIsNull(programId, userId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy giáo án"));
            }
            if (WorkoutProgramService.blankToNull(request.title()) == null) {
                throw ApiException.validation("title", "Vui lòng nhập tên buổi hoặc chọn buổi trong giáo án");
            }
        }
        checkNotPast(request.scheduledDate(), today(user), "scheduledDate");
        checkDailyLimit(userId, request.scheduledDate(), 1, "scheduledDate");
        String title = WorkoutProgramService.blankToNull(request.title());
        WorkoutSchedule schedule = new WorkoutSchedule(userId, programId, day, request.scheduledDate(),
            request.scheduledTime(), title != null ? title : day.getName(),
            WorkoutProgramService.blankToNull(request.note()), now());
        scheduleRepository.saveAndFlush(schedule);
        return toDetail(schedule);
    }

    /** Sinh lịch theo thứ trong tuần cho N tuần (mở rộng cho MH14). Mọi lịch tạo trong một giao dịch. */
    @Transactional
    public GenerateResult generate(UUID userId, GenerateSchedulesRequest request) {
        User user = lockUser(userId);
        WorkoutProgram program = programRepository.findByIdAndUserIdAndDeletedAtIsNull(request.workoutProgramId(),
            userId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy giáo án"));
        List<WorkoutDay> days = program.currentDays();
        if (request.dayIds() != null && !request.dayIds().isEmpty()) {
            Map<UUID, WorkoutDay> byId = days.stream().collect(Collectors.toMap(WorkoutDay::getId, Function.identity()));
            List<WorkoutDay> chosen = new ArrayList<>();
            for (int i = 0; i < request.dayIds().size(); i++) {
                WorkoutDay d = byId.get(request.dayIds().get(i));
                if (d == null) {
                    throw ApiException.validation("dayIds[" + i + "]", "Buổi không thuộc giáo án này");
                }
                chosen.add(d);
            }
            days = chosen;
        }
        if (days.isEmpty()) {
            throw ApiException.validation("workoutProgramId", "Giáo án chưa có buổi nào");
        }
        days.forEach(this::checkExercisesUsable);
        checkNotPast(request.startDate(), today(user), "startDate");
        Set<DayOfWeek> weekdays = new HashSet<>();
        request.weekdays().forEach(w -> weekdays.add(DayOfWeek.of(w)));

        List<LocalDate> dates = new ArrayList<>();
        LocalDate end = request.startDate().plusWeeks(request.weeks()).minusDays(1);
        for (LocalDate d = request.startDate(); !d.isAfter(end); d = d.plusDays(1)) {
            if (weekdays.contains(d.getDayOfWeek())) {
                dates.add(d);
            }
        }
        Instant now = now();
        List<WorkoutSchedule> created = new ArrayList<>();
        for (int i = 0; i < dates.size(); i++) {
            LocalDate date = dates.get(i);
            checkDailyLimit(userId, date, 1, "weekdays");
            WorkoutDay day = days.get(i % days.size());
            WorkoutSchedule s = new WorkoutSchedule(userId, program.getId(), day, date, request.scheduledTime(),
                day.getName(), null, now);
            scheduleRepository.saveAndFlush(s);
            created.add(s);
        }
        return new GenerateResult(created.size(), toItems(created));
    }

    /** Sửa ngày/giờ/tên/ghi chú của lịch PLANNED chưa quá hạn, chưa bắt đầu tập. {@code status=CANCELLED} = hủy. */
    @Transactional
    public ScheduleDetail update(UUID userId, UUID id, UpdateScheduleRequest request) {
        if (request.status() != null && request.status() != ScheduleStatus.PLANNED
            && request.status() != ScheduleStatus.CANCELLED) {
            throw ApiException.validation("status", "Chỉ nhận PLANNED hoặc CANCELLED; hoàn thành bằng buổi tập");
        }
        if (request.status() == ScheduleStatus.CANCELLED) {
            return cancel(userId, id, request.cancelReason());
        }
        User user = lockUser(userId);
        states.materializeMissed(user);
        WorkoutSchedule schedule = lockOwned(userId, id);
        requirePlannedWithoutSession(schedule, "sửa");
        LocalDate date = request.scheduledDate();
        if (!date.equals(schedule.getScheduledDate())) {
            checkNotPast(date, today(user), "scheduledDate");
            checkDailyLimit(userId, date, 1, "scheduledDate");
        }
        String title = WorkoutProgramService.blankToNull(request.title());
        schedule.reschedule(date, request.scheduledTime(), title != null ? title : schedule.getTitle(),
            WorkoutProgramService.blankToNull(request.note()), now());
        scheduleRepository.flush();
        return toDetail(schedule);
    }

    /** DELETE: PLANNED chưa quá cutoff + grace → CANCELLED; quá hạn (MISSED)/đang tập/đã kết thúc → 409. */
    @Transactional
    public ScheduleDetail cancel(UUID userId, UUID id, String reason) {
        if (reason != null && reason.length() > 500) {
            throw ApiException.validation("cancelReason", "Lý do tối đa 500 ký tự");
        }
        User user = lockUser(userId);
        states.materializeMissed(user);
        WorkoutSchedule schedule = lockOwned(userId, id);
        requirePlannedWithoutSession(schedule, "hủy");
        schedule.cancel(WorkoutProgramService.blankToNull(reason), now());
        scheduleRepository.flush();
        return toDetail(schedule);
    }

    /** Thứ Hai của tuần chứa {@code date}. */
    public static LocalDate weekStart(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private void requirePlannedWithoutSession(WorkoutSchedule schedule, String action) {
        if (schedule.getStatus() != ScheduleStatus.PLANNED) {
            String why = switch (schedule.getStatus()) {
                case MISSED -> "Lịch đã quá hạn (bỏ lỡ)";
                case COMPLETED -> "Buổi tập này đã hoàn thành";
                case CANCELLED -> "Lịch này đã bị hủy";
                default -> "Lịch không ở trạng thái hợp lệ";
            };
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION", why + ", không " + action
                + " được.");
        }
        if (!sessionRepository.findActiveBySchedules(List.of(schedule.getId())).isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION",
                "Buổi này đang được tập, không " + action + " được.");
        }
    }

    void checkExercisesUsable(WorkoutDay day) {
        Map<String, String> inactive = new LinkedHashMap<>();
        List<WorkoutExercise> exercises = day.sortedExercises();
        for (int j = 0; j < exercises.size(); j++) {
            if (!exercises.get(j).getExercise().isAvailable()) {
                inactive.put("exercises[" + j + "].exerciseId", exercises.get(j).getExercise().getName());
            }
        }
        if (!inactive.isEmpty()) {
            throw WorkoutProgramService.exerciseInactive(inactive);
        }
    }

    private static void checkNotPast(LocalDate date, LocalDate today, String field) {
        if (date.isBefore(today)) {
            throw ApiException.validation(field, "Không xếp lịch vào ngày đã qua");
        }
    }

    private void checkDailyLimit(UUID userId, LocalDate date, int adding, String field) {
        long count = scheduleRepository.countByUserIdAndScheduledDateAndStatusNot(userId, date,
            ScheduleStatus.CANCELLED);
        if (count + adding > MAX_PER_DAY) {
            throw ApiException.validation(field, "Mỗi ngày tối đa " + MAX_PER_DAY + " buổi tập (" + date + ")");
        }
    }

    private WorkoutSchedule lockOwned(UUID userId, UUID id) {
        return scheduleRepository.findOwnedForUpdate(id, userId).orElseThrow(WorkoutScheduleService::notFound);
    }

    private User lockUser(UUID userId) {
        return userRepository.findForUpdate(userId).orElseThrow(WorkoutScheduleService::userNotFound);
    }

    private User findUser(UUID userId) {
        return userRepository.findById(userId).orElseThrow(WorkoutScheduleService::userNotFound);
    }

    private LocalDate today(User user) {
        return LocalDate.now(clock.withZone(ZoneId.of(user.getTimezone())));
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private List<ScheduleItem> toItems(List<WorkoutSchedule> schedules) {
        List<UUID> ids = schedules.stream().map(WorkoutSchedule::getId).toList();
        Map<UUID, UUID> logIds = history.logIdsBySchedule(schedules.stream()
            .filter(s -> s.getStatus() == ScheduleStatus.COMPLETED).map(WorkoutSchedule::getId).toList());
        Map<UUID, UUID> active = new HashMap<>();
        if (!ids.isEmpty()) {
            sessionRepository.findActiveBySchedules(ids).forEach(w -> active.put(w.getScheduleId(), w.getId()));
        }
        return schedules.stream().map(s -> new ScheduleItem(s.getId(), s.getScheduledDate(), s.getScheduledTime(),
            s.getScheduledTime(), s.getTitle(), s.getStatus(), s.getNote(), s.getCancelReason(), s.getCompletedAt(),
            s.getWorkoutProgramId(), s.getWorkoutDay() == null ? null : s.getWorkoutDay().getId(),
            dayRef(s.getWorkoutDay()), logIds.get(s.getId()), active.get(s.getId()))).toList();
    }

    ScheduleDetail toDetail(WorkoutSchedule s) {
        WorkoutDay day = s.getWorkoutDay();
        UUID logId = s.getStatus() == ScheduleStatus.COMPLETED
            ? history.logIdsBySchedule(List.of(s.getId())).get(s.getId()) : null;
        WorkoutSession active = sessionRepository.findActiveBySchedules(List.of(s.getId())).stream().findFirst()
            .orElse(null);
        List<com.viegym.backend.workout.dto.ProgramDtos.ExerciseItem> exercises = List.of();
        if (day != null) {
            Map<UUID, BigDecimal> lastWeights = new HashMap<>();
            history.lastPerformance(s.getUserId(), day.getExercises().stream().map(e -> e.getExercise().getId())
                .toList()).forEach((id, p) -> {
                    if (p.maxWeightKg() != null) {
                        lastWeights.put(id, p.maxWeightKg());
                    }
                });
            exercises = programService.toExerciseItems(day, lastWeights);
        }
        return new ScheduleDetail(s.getId(), s.getScheduledDate(), s.getScheduledTime(), s.getScheduledTime(),
            s.getTitle(), s.getStatus(), s.getNote(), s.getCancelReason(), s.getCompletedAt(), s.getWorkoutProgramId(),
            day == null ? null : day.getId(), dayRef(day), logId,
            active == null ? null : new ActiveSessionRef(active.getId(), active.getStatus(), active.getStartedAt()),
            exercises);
    }

    private static DayRef dayRef(WorkoutDay day) {
        return day == null ? null : new DayRef(day.getId(), day.getName(), day.getProgram().getId(),
            day.getProgram().getName(), day.isArchived());
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy lịch tập");
    }

    private static ApiException userNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản");
    }
}
