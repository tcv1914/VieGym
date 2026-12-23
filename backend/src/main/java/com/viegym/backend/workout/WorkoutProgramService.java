package com.viegym.backend.workout;

import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.common.web.PageResponse;
import com.viegym.backend.exercise.MediaUrlResolver;
import com.viegym.backend.exercise.entity.Exercise;
import com.viegym.backend.exercise.repository.ExerciseRepository;
import com.viegym.backend.workout.dto.ProgramDtos;
import com.viegym.backend.workout.dto.ProgramDtos.CopyTemplateRequest;
import com.viegym.backend.workout.dto.ProgramDtos.DayItem;
import com.viegym.backend.workout.dto.ProgramDtos.DayRequest;
import com.viegym.backend.workout.dto.ProgramDtos.ExerciseItem;
import com.viegym.backend.workout.dto.ProgramDtos.ExerciseRequest;
import com.viegym.backend.workout.dto.ProgramDtos.ProgramDetail;
import com.viegym.backend.workout.dto.ProgramDtos.ProgramRequest;
import com.viegym.backend.workout.dto.ProgramDtos.ProgramSummary;
import com.viegym.backend.workout.dto.ProgramDtos.Warning;
import com.viegym.backend.workout.entity.ExerciseTarget;
import com.viegym.backend.workout.entity.ProgramStatus;
import com.viegym.backend.workout.entity.ProgramType;
import com.viegym.backend.workout.entity.ScheduleStatus;
import com.viegym.backend.workout.entity.WorkoutDay;
import com.viegym.backend.workout.entity.WorkoutExercise;
import com.viegym.backend.workout.entity.WorkoutProgram;
import com.viegym.backend.workout.entity.WorkoutSchedule;
import com.viegym.backend.workout.repository.WorkoutProgramRepository;
import com.viegym.backend.workout.repository.WorkoutScheduleRepository;
import com.viegym.backend.workout.repository.WorkoutSessionRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Giáo án (API_specs §4, docs/53 D2–D3). Mọi thao tác ghi khóa hàng {@code users} trước (điểm khóa chung với lịch
 * và session), nên request của cùng user chạy tuần tự. PUT diff-update theo ID buổi/bài để ID ổn định.
 */
@Service
public class WorkoutProgramService {
    public static final int MAX_PROGRAMS_PER_USER = 20;
    static final int MAX_PAGE_SIZE = 50;
    // Lớn hơn mọi thứ tự thật: thứ tự tạm không đụng UNIQUE khi đánh lại.
    private static final int ORDER_OFFSET = 100;

    private final UserRepository userRepository;
    private final WorkoutProgramRepository programRepository;
    private final WorkoutScheduleRepository scheduleRepository;
    private final WorkoutSessionRepository sessionRepository;
    private final ExerciseRepository exerciseRepository;
    private final ScheduleStateService scheduleStates;
    private final MediaUrlResolver mediaUrls;
    private final com.viegym.backend.media.CatalogMedia media;
    private final EntityManager entityManager;
    private final Clock clock;

    public WorkoutProgramService(UserRepository userRepository, WorkoutProgramRepository programRepository,
                                 WorkoutScheduleRepository scheduleRepository,
                                 WorkoutSessionRepository sessionRepository, ExerciseRepository exerciseRepository,
                                 ScheduleStateService scheduleStates, MediaUrlResolver mediaUrls,
                                 com.viegym.backend.media.CatalogMedia media, EntityManager entityManager, Clock clock) {
        this.media = media;
        this.userRepository = userRepository;
        this.programRepository = programRepository;
        this.scheduleRepository = scheduleRepository;
        this.sessionRepository = sessionRepository;
        this.exerciseRepository = exerciseRepository;
        this.scheduleStates = scheduleStates;
        this.mediaUrls = mediaUrls;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    /** {@code scope=templates} (cũ) = {@link #templates}. Không gửi status: mọi giáo án chưa xóa. */
    @Transactional(readOnly = true)
    public PageResponse<ProgramSummary> list(UUID userId, ProgramStatus status, String scope, int page, int size) {
        PageRequest pageable = pageable(page, size);
        if ("templates".equals(scope)) {
            return templates(page, size);
        }
        if (scope != null && !"mine".equals(scope)) {
            throw ApiException.validation("scope", "Chỉ nhận mine hoặc templates");
        }
        var result = status == null ? programRepository.findMine(userId, pageable)
            : programRepository.findMine(userId, status, pageable);
        return PageResponse.of(result, WorkoutProgramService::summary);
    }

    @Transactional(readOnly = true)
    public PageResponse<ProgramSummary> templates(int page, int size) {
        return PageResponse.of(programRepository.findByTemplateTrueOrderByNameAsc(pageable(page, size)),
            WorkoutProgramService::summary);
    }

    /** Giáo án của mình (kể cả đã archive) hoặc giáo án mẫu; của người khác → 404 như không tồn tại. */
    @Transactional(readOnly = true)
    public ProgramDetail get(UUID userId, UUID id) {
        WorkoutProgram program = programRepository.findById(id)
            .filter(p -> p.isTemplate() || p.isOwnedBy(userId))
            .orElseThrow(WorkoutProgramService::notFound);
        return toDetail(program);
    }

    @Transactional
    public ProgramDetail create(UUID userId, ProgramRequest request) {
        lockUser(userId);
        if (request.version() != null) {
            throw ApiException.validation("version", "Chỉ gửi version khi sửa giáo án");
        }
        if (request.templateId() != null) {
            if (request.name() != null || request.days() != null) {
                throw ApiException.validation("templateId", "Gửi templateId hoặc name + days, không cả hai");
            }
            return copy(userId, request.templateId(), null, requestedStatus(request, ProgramStatus.ACTIVE));
        }
        checkLimit(userId);
        Content content = validateContent(request, Map.of());
        Instant now = now();
        WorkoutProgram program = new WorkoutProgram(userId, content.name(), content.type(), content.description(),
            null, now);
        for (int i = 0; i < request.days().size(); i++) {
            DayRequest d = request.days().get(i);
            if (d.dayId() != null) {
                throw ApiException.validation("days[" + i + "].dayId", "Buổi mới không có id");
            }
            WorkoutDay day = program.addDay(d.name().strip(), content.dayNumbers().get(i), blankToNull(d.note()), now);
            addExercises(day, i, d, content, now);
        }
        programRepository.saveAndFlush(program);
        applyStatus(userId, program, requestedStatus(request, ProgramStatus.ACTIVE), now);
        entityManager.flush();
        return toDetail(program);
    }

    /** UAT 11 "dùng mẫu": sao chép mẫu thành giáo án của user (mặc định ACTIVE như POST). */
    @Transactional
    public ProgramDetail copyTemplate(UUID userId, UUID templateId, CopyTemplateRequest request) {
        lockUser(userId);
        if (request != null && request.status() == ProgramStatus.ARCHIVED) {
            throw ApiException.validation("status", "Chỉ nhận ACTIVE hoặc INACTIVE");
        }
        String name = request == null || request.name() == null || request.name().isBlank() ? null
            : request.name().strip();
        ProgramStatus status = request == null || request.status() == null ? ProgramStatus.ACTIVE : request.status();
        return copy(userId, templateId, name, status);
    }

    @Transactional
    public ProgramDetail update(UUID userId, UUID id, ProgramRequest request) {
        lockUser(userId);
        WorkoutProgram program = findOwnedForWrite(userId, id);
        if (request.templateId() != null) {
            throw ApiException.validation("templateId", "Không đổi giáo án mẫu khi sửa");
        }
        if (request.version() == null) {
            throw ApiException.validation("version", "Thiếu version của giáo án đang sửa");
        }
        // Hàng users đã khóa nên version đọc ở đây không đổi tới cuối giao dịch.
        if (request.version() != program.getVersion()) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                "Giáo án đã được sửa ở nơi khác. Hãy tải lại bản mới rồi sửa tiếp.");
        }
        Map<UUID, WorkoutDay> current = program.currentDays().stream()
            .collect(Collectors.toMap(WorkoutDay::getId, Function.identity()));
        Map<UUID, WorkoutExercise> currentExercises = new HashMap<>();
        current.values().forEach(d -> d.getExercises().forEach(e -> currentExercises.put(e.getId(), e)));
        checkKeptIds(request.days(), current);
        Content content = validateContent(request, currentExercises);

        Instant now = now();
        replaceDays(userId, program, request.days(), current, content, now);
        program.update(content.name(), content.type(), content.description(), now);
        ProgramStatus status = requestedStatus(request, null);
        if (status != null) {
            applyStatus(userId, program, status, now);
        }
        entityManager.flush();
        return toDetail(program);
    }

    /** Bổ sung cũ: kích hoạt mà không gửi lại cả giáo án; idempotent. */
    @Transactional
    public ProgramDetail activate(UUID userId, UUID id) {
        lockUser(userId);
        WorkoutProgram program = findOwnedForWrite(userId, id);
        applyStatus(userId, program, ProgramStatus.ACTIVE, now());
        entityManager.flush();
        return toDetail(program);
    }

    /**
     * DELETE = ARCHIVED + deleted_at, bảo toàn lịch sử. Lịch PLANNED (chưa quá hạn) của giáo án bị hủy; đang có
     * session active của giáo án → 409. Mẫu, giáo án người khác, giáo án đã xóa: 404.
     */
    @Transactional
    public void delete(UUID userId, UUID id) {
        var user = lockUser(userId);
        WorkoutProgram program = programRepository.findByIdAndUserIdAndDeletedAtIsNull(id, userId)
            .orElseThrow(WorkoutProgramService::notFound);
        scheduleStates.materializeMissed(user);
        List<WorkoutSchedule> planned = scheduleRepository.findByProgramAndStatus(id, ScheduleStatus.PLANNED);
        if (!planned.isEmpty() && !sessionRepository.findActiveBySchedules(
            planned.stream().map(WorkoutSchedule::getId).toList()).isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION",
                "Đang có buổi tập dở của giáo án này. Hãy hoàn thành hoặc bỏ buổi trước khi xóa.");
        }
        Instant now = now();
        planned.forEach(s -> s.cancel("Giáo án đã bị xóa", now));
        program.archive(now);
        entityManager.flush();
    }

    // ---- sao chép mẫu ----

    private ProgramDetail copy(UUID userId, UUID templateId, String name, ProgramStatus status) {
        checkLimit(userId);
        WorkoutProgram template = programRepository.findByIdAndTemplateTrue(templateId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Giáo án mẫu không tồn tại"));
        // Bài trong mẫu bị ẩn: từ chối cả lần sao chép, không âm thầm bỏ bài.
        Map<String, String> inactive = new LinkedHashMap<>();
        List<WorkoutDay> days = template.currentDays();
        for (int i = 0; i < days.size(); i++) {
            List<WorkoutExercise> exercises = days.get(i).sortedExercises();
            for (int j = 0; j < exercises.size(); j++) {
                if (!exercises.get(j).getExercise().isAvailable()) {
                    inactive.put(exercisePath(i, j), "Bài tập trong mẫu đã ngừng sử dụng");
                }
            }
        }
        if (!inactive.isEmpty()) {
            throw exerciseInactive(inactive);
        }
        Instant now = now();
        WorkoutProgram copy = new WorkoutProgram(userId, name != null ? name : template.getName(),
            template.getProgramType(), template.getDescription(), template.getId(), now);
        for (WorkoutDay source : days) {
            WorkoutDay day = copy.addDay(source.getName(), source.getDayNumber(), source.getNote(), now);
            for (WorkoutExercise e : source.sortedExercises()) {
                ExerciseTarget t = e.target();
                // docs/47 B2: bản sao từ mẫu giữ mức tạ NULL (user tự đặt theo sức mình).
                day.addExercise(e.getExercise(), e.getSortOrder(), new ExerciseTarget(t.sets(), t.repsMin(),
                    t.repsMax(), t.durationSeconds(), t.restSeconds(), null, t.note()), now);
            }
        }
        programRepository.saveAndFlush(copy);
        applyStatus(userId, copy, status, now);
        entityManager.flush();
        return toDetail(copy);
    }

    // ---- sửa: diff theo ID ----

    /**
     * Thứ tự flush của Hibernate là INSERT → UPDATE → DELETE, nên chia hai pha để không vấp UNIQUE
     * (program, day_number), (day, sort_order), (day, exercise):
     * 1. dời buổi/bài giữ lại sang thứ tự + 100, gỡ buổi/bài bị bỏ → flush;
     * 2. đặt thứ tự thật và nội dung mới, thêm buổi/bài mới.
     */
    private void replaceDays(UUID userId, WorkoutProgram program, List<DayRequest> requests,
                             Map<UUID, WorkoutDay> current, Content content, Instant now) {
        Set<UUID> keptDays = new HashSet<>();
        Set<UUID> keptExercises = new HashSet<>();
        for (DayRequest d : requests) {
            if (d.dayId() != null) {
                keptDays.add(d.dayId());
                d.exercises().forEach(e -> {
                    if (e.workoutExerciseId() != null) {
                        keptExercises.add(e.workoutExerciseId());
                    }
                });
            }
        }
        List<WorkoutDay> removed = current.values().stream().filter(d -> !keptDays.contains(d.getId())).toList();
        if (!removed.isEmpty()) {
            List<UUID> removedIds = removed.stream().map(WorkoutDay::getId).toList();
            scheduleStates.materializeMissed(userRepository.findById(userId).orElseThrow());
            if (scheduleRepository.existsByDaysAndStatus(removedIds, ScheduleStatus.PLANNED)) {
                throw new ApiException(HttpStatus.CONFLICT, "DAY_HAS_PLANNED_SCHEDULES",
                    "Buổi còn lịch chưa tập. Hãy hủy hoặc hoàn thành lịch trước khi xóa buổi.", null,
                    Map.of("dayIds", removedIds));
            }
            scheduleRepository.detachDays(removedIds, now);
        }
        for (WorkoutDay day : current.values()) {
            if (keptDays.contains(day.getId())) {
                day.moveAside(ORDER_OFFSET);
                for (WorkoutExercise e : new ArrayList<>(day.getExercises())) {
                    if (keptExercises.contains(e.getId())) {
                        e.moveAside(ORDER_OFFSET);
                    } else {
                        day.removeExercise(e);
                    }
                }
            } else {
                program.removeDay(day);
            }
        }
        entityManager.flush();

        for (int i = 0; i < requests.size(); i++) {
            DayRequest d = requests.get(i);
            String name = d.name().strip();
            int dayNumber = content.dayNumbers().get(i);
            WorkoutDay day;
            if (d.dayId() != null) {
                day = current.get(d.dayId());
                day.update(name, dayNumber, blankToNull(d.note()), now);
            } else {
                day = program.addDay(name, dayNumber, blankToNull(d.note()), now);
            }
            Map<UUID, WorkoutExercise> existing = day.getExercises().stream()
                .collect(Collectors.toMap(WorkoutExercise::getId, Function.identity()));
            for (int j = 0; j < d.exercises().size(); j++) {
                ExerciseRequest e = d.exercises().get(j);
                Exercise exercise = content.exercises().get(e.exerciseId());
                ExerciseTarget target = content.targets().get("days[" + i + "].exercises[" + j + "]");
                int sortOrder = content.sortOrders().get("days[" + i + "].exercises[" + j + "]");
                if (e.workoutExerciseId() != null) {
                    existing.get(e.workoutExerciseId()).update(exercise, sortOrder, target, now);
                } else {
                    day.addExercise(exercise, sortOrder, target, now);
                }
            }
        }
        program.touch(now);
    }

    private static void checkKeptIds(List<DayRequest> days, Map<UUID, WorkoutDay> current) {
        if (days == null) {
            return;
        }
        Set<UUID> seenDays = new HashSet<>();
        Set<UUID> seenExercises = new HashSet<>();
        for (int i = 0; i < days.size(); i++) {
            DayRequest d = days.get(i);
            if (d.dayId() != null) {
                if (!current.containsKey(d.dayId())) {
                    throw ApiException.validation("days[" + i + "].dayId", "Buổi không thuộc giáo án này");
                }
                if (!seenDays.add(d.dayId())) {
                    throw ApiException.validation("days[" + i + "].dayId", "Buổi bị gửi trùng");
                }
            }
            Set<UUID> ownIds = d.dayId() == null ? Set.of() : current.get(d.dayId()).getExercises().stream()
                .map(WorkoutExercise::getId).collect(Collectors.toSet());
            List<ExerciseRequest> exercises = d.exercises() == null ? List.of() : d.exercises();
            for (int j = 0; j < exercises.size(); j++) {
                UUID weId = exercises.get(j).workoutExerciseId();
                if (weId == null) {
                    continue;
                }
                String path = "days[" + i + "].exercises[" + j + "].workoutExerciseId";
                if (!ownIds.contains(weId)) {
                    throw ApiException.validation(path, "Bài không thuộc buổi này");
                }
                if (!seenExercises.add(weId)) {
                    throw ApiException.validation(path, "Bài bị gửi trùng");
                }
            }
        }
    }

    // ---- kiểm tra nội dung ----

    /** Kết quả kiểm tra: khóa map theo path {@code days[i].exercises[j]}. */
    private record Content(String name, ProgramType type, String description, List<Integer> dayNumbers,
                           Map<String, Integer> sortOrders, Map<String, ExerciseTarget> targets,
                           Map<UUID, Exercise> exercises) {
    }

    /**
     * Phần Bean Validation không làm được. Bài mới thêm phải còn dùng được (422 EXERCISE_INACTIVE); bài đã có sẵn
     * (cùng workoutExerciseId, cùng exerciseId) mà nay bị ẩn thì giữ kèm warning.
     */
    private Content validateContent(ProgramRequest request, Map<UUID, WorkoutExercise> currentExercises) {
        if (request.name() == null || request.name().isBlank()) {
            throw ApiException.validation("name", "Vui lòng nhập tên giáo án");
        }
        if (request.days() == null) {
            throw ApiException.validation("days", "Giáo án có từ 1 đến " + ProgramDtos.MAX_DAYS + " buổi");
        }
        if (request.status() == ProgramStatus.ARCHIVED) {
            throw ApiException.validation("status", "Chỉ nhận ACTIVE hoặc INACTIVE; xóa giáo án để lưu trữ");
        }
        Set<UUID> ids = new HashSet<>();
        request.days().forEach(d -> d.exercises().forEach(e -> ids.add(e.exerciseId())));
        Map<UUID, Exercise> found = new HashMap<>();
        exerciseRepository.findAllById(ids).forEach(e -> found.put(e.getId(), e));

        List<Integer> dayNumbers = new ArrayList<>();
        Set<Integer> usedDayNumbers = new HashSet<>();
        Map<String, Integer> sortOrders = new HashMap<>();
        Map<String, ExerciseTarget> targets = new HashMap<>();
        Map<String, String> unusable = new LinkedHashMap<>();
        for (int i = 0; i < request.days().size(); i++) {
            DayRequest d = request.days().get(i);
            int dayNumber = d.dayNumber() != null ? d.dayNumber() : i + 1;
            if (!usedDayNumbers.add(dayNumber)) {
                throw ApiException.validation("days[" + i + "].dayNumber", "Thứ tự buổi bị trùng");
            }
            dayNumbers.add(dayNumber);
            Set<Integer> usedSort = new HashSet<>();
            Set<UUID> inDay = new HashSet<>();
            for (int j = 0; j < d.exercises().size(); j++) {
                ExerciseRequest e = d.exercises().get(j);
                String base = "days[" + i + "].exercises[" + j + "]";
                if (!inDay.add(e.exerciseId())) {
                    throw ApiException.validation(base + ".exerciseId", "Bài tập đã có trong buổi này");
                }
                int sortOrder = e.sortOrder() != null ? e.sortOrder() : j + 1;
                if (!usedSort.add(sortOrder)) {
                    throw ApiException.validation(base + ".sortOrder", "Thứ tự bài bị trùng");
                }
                sortOrders.put(base, sortOrder);
                Exercise exercise = found.get(e.exerciseId());
                WorkoutExercise kept = e.workoutExerciseId() == null ? null : currentExercises.get(e.workoutExerciseId());
                boolean existingReference = kept != null && kept.getExercise().getId().equals(e.exerciseId());
                if (exercise == null || (!exercise.isAvailable() && !existingReference)) {
                    unusable.put(base + ".exerciseId", "Bài tập không tồn tại hoặc đã ngừng sử dụng");
                    continue;
                }
                targets.put(base, target(base, e));
            }
        }
        if (!unusable.isEmpty()) {
            throw exerciseInactive(unusable);
        }
        String description = blankToNull(request.description());
        ProgramType type = request.programType() != null ? request.programType() : ProgramType.CUSTOM;
        return new Content(request.name().strip(), type, description, dayNumbers, sortOrders, targets, found);
    }


    /**
     * D3: mỗi bài phải có số lần (min ≤ max) hoặc thời lượng. Bài CARDIO/MOBILITY được tính theo cả hai cách
     * (Burpee, leo núi tại chỗ đếm theo lần): trước đây bắt buộc thời lượng làm giáo án cũ không sửa được tên.
     */
    private static ExerciseTarget target(String base, ExerciseRequest e) {
        Integer min = e.targetRepsMin();
        Integer max = e.targetRepsMax();
        if (min == null && max == null && e.targetReps() != null) {
            min = e.targetReps();
            max = e.targetReps();
        } else if (min == null && max != null) {
            min = max;
        } else if (max == null && min != null) {
            max = min;
        }
        if (min != null && min > max) {
            throw ApiException.validation(base + ".targetRepsMax", "Số lần tối đa phải lớn hơn hoặc bằng tối thiểu");
        }
        if (min == null && e.targetDurationSeconds() == null) {
            throw ApiException.validation(base + ".targetRepsMin", "Vui lòng nhập số lần hoặc thời lượng");
        }
        return new ExerciseTarget(e.targetSets(), min, max, e.targetDurationSeconds(), e.restSeconds(),
            e.targetWeightKg(), blankToNull(e.note()));
    }

    private static void addExercises(WorkoutDay day, int dayIndex, DayRequest request, Content content, Instant now) {
        for (int j = 0; j < request.exercises().size(); j++) {
            ExerciseRequest e = request.exercises().get(j);
            if (e.workoutExerciseId() != null) {
                throw ApiException.validation("days[" + dayIndex + "].exercises[" + j + "]"
                    + ".workoutExerciseId", "Bài mới không có id");
            }
            String key = "days[" + dayIndex + "].exercises[" + j + "]";
            day.addExercise(content.exercises().get(e.exerciseId()), content.sortOrders().get(key),
                content.targets().get(key), now);
        }
    }

    // ---- chung ----

    private static ProgramStatus requestedStatus(ProgramRequest request, ProgramStatus fallback) {
        if (request.status() != null) {
            if (request.status() == ProgramStatus.ARCHIVED) {
                throw ApiException.validation("status", "Chỉ nhận ACTIVE hoặc INACTIVE; xóa giáo án để lưu trữ");
            }
            return request.status();
        }
        if (request.activate() != null) {
            return request.activate() ? ProgramStatus.ACTIVE : ProgramStatus.INACTIVE;
        }
        return fallback;
    }

    /** Tối đa một ACTIVE/user: tắt bản đang active và flush trước khi bật bản mới (partial UNIQUE). */
    private void applyStatus(UUID userId, WorkoutProgram program, ProgramStatus status, Instant now) {
        if (status == ProgramStatus.ACTIVE && program.getStatus() != ProgramStatus.ACTIVE) {
            programRepository.findActive(userId).ifPresent(old -> {
                old.setStatus(ProgramStatus.INACTIVE, now);
                entityManager.flush();
            });
        }
        program.setStatus(status, now);
    }

    private void checkLimit(UUID userId) {
        if (programRepository.countByUserIdAndDeletedAtIsNull(userId) >= MAX_PROGRAMS_PER_USER) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE",
                "Bạn đã có tối đa " + MAX_PROGRAMS_PER_USER + " giáo án");
        }
    }

    private WorkoutProgram findOwnedForWrite(UUID userId, UUID id) {
        return programRepository.findByIdAndUserIdAndDeletedAtIsNull(id, userId).orElseThrow(() ->
            programRepository.findByIdAndTemplateTrue(id).isPresent()
                ? new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                    "Không sửa được giáo án mẫu; hãy dùng mẫu để tạo bản của bạn")
                : notFound());
    }

    private com.viegym.backend.auth.entity.User lockUser(UUID userId) {
        return userRepository.findForUpdate(userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản"));
    }

    private static ProgramSummary summary(WorkoutProgram p) {
        List<WorkoutDay> days = p.currentDays();
        return new ProgramSummary(p.getId(), p.getName(), p.getProgramType(), p.getDescription(), p.getStatus(),
            p.isTemplate(), p.isActive(), days.size(), days.stream().mapToInt(d -> d.getExercises().size()).sum(),
            p.getSourceTemplateId(), p.getUpdatedAt());
    }

    ProgramDetail toDetail(WorkoutProgram p) {
        List<Warning> warnings = new ArrayList<>();
        List<WorkoutDay> current = p.currentDays();
        List<DayItem> days = new ArrayList<>();
        for (int i = 0; i < current.size(); i++) {
            WorkoutDay d = current.get(i);
            List<ExerciseItem> items = toExerciseItems(d, Map.of());
            for (int j = 0; j < items.size(); j++) {
                if (items.get(j).hidden()) {
                    warnings.add(new Warning(exercisePath(i, j), "EXERCISE_HIDDEN",
                        "Bài \"" + items.get(j).exerciseName() + "\" đã bị ẩn, hãy thay bài khác"));
                }
            }
            days.add(new DayItem(d.getId(), d.getId(), d.getDayNumber(), d.getDayNumber(), d.getName(), d.getNote(),
                items));
        }
        return new ProgramDetail(p.getId(), p.getName(), p.getProgramType(), p.getDescription(), p.getStatus(),
            p.isTemplate(), p.isActive(), p.getSourceTemplateId(), p.getVersion(), p.getUpdatedAt(), days, warnings);
    }

    /** {@code lastWeights}: exerciseId → tạ nặng nhất lần gần nhất (docs/47 B2); thiếu khóa = null. */
    List<ExerciseItem> toExerciseItems(WorkoutDay day, Map<UUID, BigDecimal> lastWeights) {
        Map<UUID, String> legacy = new HashMap<>();
        day.sortedExercises().forEach(e -> legacy.put(e.getExercise().getId(), e.getExercise().getThumbnailUrl()));
        Map<UUID, String> images = media.exerciseImages(legacy);
        return day.sortedExercises().stream().map(e -> {
            Exercise ex = e.getExercise();
            boolean hidden = !ex.isAvailable();
            return new ExerciseItem(e.getId(), e.getId(), e.getSortOrder(), e.getSortOrder(), ex.getId(), ex.getName(),
                ex.getNameVi(), ex.getMovementPattern(), hidden, !hidden, images.get(ex.getId()),
                e.getTargetSets(), e.getTargetRepsMin(), e.getTargetRepsMax(), e.getTargetRepsMin(),
                e.getTargetDurationSeconds(), e.getRestSeconds(), e.getTargetWeightKg(), e.getNote(),
                lastWeights.get(ex.getId()));
        }).toList();
    }

    private static PageRequest pageable(int page, int size) {
        if (page < 0) {
            throw ApiException.validation("page", "page phải ≥ 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw ApiException.validation("size", "size từ 1 đến " + MAX_PAGE_SIZE);
        }
        return PageRequest.of(page, size);
    }

    private Instant now() {
        // Cột TIMESTAMPTZ giữ tới micro giây; cắt trước để response và lần đọc sau khớp nhau.
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static String exercisePath(int day, int exercise) {
        return "days[" + day + "].exercises[" + exercise + "].exerciseId";
    }

    static ApiException exerciseInactive(Map<String, String> fields) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "EXERCISE_INACTIVE",
            "Có bài tập không còn sử dụng được, vui lòng thay bài khác", fields);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy giáo án");
    }
}
