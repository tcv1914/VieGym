package com.viegym.backend.ai.insight;

import com.viegym.backend.ai.consent.AiConsentService;
import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.health.HealthCalculator;
import com.viegym.backend.health.entity.HealthProfile;
import com.viegym.backend.health.entity.NutritionTarget;
import com.viegym.backend.health.repository.HealthProfileRepository;
import com.viegym.backend.health.repository.NutritionTargetRepository;
import com.viegym.backend.meal.MealPlanService;
import com.viegym.backend.meal.dto.MealDtos;
import com.viegym.backend.meal.dto.MealDtos.MealPlanView;
import com.viegym.backend.meal.entity.MealType;
import com.viegym.backend.workout.WorkoutCalendarService;
import com.viegym.backend.workout.WorkoutScheduleService;
import com.viegym.backend.workout.WorkoutLogService;
import com.viegym.backend.workout.dto.CalendarDtos.Streak;
import com.viegym.backend.workout.WorkoutLogService.AiRecord;
import com.viegym.backend.workout.entity.WorkoutProgram;
import com.viegym.backend.workout.repository.WorkoutProgramRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lấy dữ liệu đầu vào của docs/45 §2 (backend tự lấy, app không gửi). Không email, họ tên, token, id nội bộ
 * trong phần gửi AI (BR-AI03). "Hôm nay" theo múi giờ của user (mặc định Asia/Ho_Chi_Minh), như các service khác.
 */
@Component
public class InsightDataLoader {
    static final int TRAINING_WINDOW_DAYS = 28;
    static final int NUTRITION_TREND_DAYS = 7;
    static final int WEIGHT_WINDOW_DAYS = 30;

    private final UserRepository userRepository;
    private final HealthProfileRepository profileRepository;
    private final NutritionTargetRepository targetRepository;
    private final WorkoutProgramRepository programRepository;
    private final WorkoutCalendarService calendarService;
    private final WorkoutLogService statsService;
    private final MealPlanService mealPlanService;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final AiConsentService consentService;

    public InsightDataLoader(UserRepository userRepository, HealthProfileRepository profileRepository,
                             NutritionTargetRepository targetRepository, WorkoutProgramRepository programRepository,
                             WorkoutCalendarService calendarService, WorkoutLogService statsService,
                             MealPlanService mealPlanService, JdbcTemplate jdbc, Clock clock,
                             AiConsentService consentService) {
        this.consentService = consentService;
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.targetRepository = targetRepository;
        this.programRepository = programRepository;
        this.calendarService = calendarService;
        this.statsService = statsService;
        this.mealPlanService = mealPlanService;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    // ---------- dữ liệu gửi AI ----------

    public record ProfileCtx(String sex, Integer age, BigDecimal heightCm, BigDecimal weightKg, String activityLevel,
                             String goal) {
    }

    public record TargetsCtx(BigDecimal kcal, BigDecimal proteinG, BigDecimal carbsG, BigDecimal fatG) {
    }

    public record WeekCtx(LocalDate weekStart, int sessions, BigDecimal volumeKg) {
    }

    public record RecordCtx(String exercise, String type, BigDecimal value, LocalDate date) {
    }

    public record ProgramExerciseCtx(String name, String muscleGroup, int sets, int reps, int restSeconds) {
    }

    public record ProgramDayCtx(String name, List<ProgramExerciseCtx> exercises) {
    }

    public record ProgramCtx(String name, String description, List<ProgramDayCtx> days) {
    }

    public record TrainingStatsCtx(int windowDays, int sessions, int scheduledCompleted, int scheduledMissed,
                                   int currentStreak, int longestStreak, List<RecordCtx> newRecords,
                                   List<WeekCtx> weeklyVolume, Map<String, Integer> setsByMuscleGroup) {
    }

    public record TrainingContext(LocalDate today, String weekday, ProfileCtx profile, TrainingStatsCtx training,
                                  ProgramCtx activeProgram) {
    }

    public record MealItemCtx(String mealType, String food, BigDecimal servings, BigDecimal kcal, BigDecimal proteinG,
                              BigDecimal carbsG, BigDecimal fatG) {
    }

    public record TrendCtx(int days, int daysLogged, BigDecimal avgKcal, BigDecimal avgProteinG, BigDecimal avgCarbsG,
                           BigDecimal avgFatG) {
    }

    public record NutritionContext(LocalDate today, String weekday, ProfileCtx profile, TargetsCtx targets,
                                   List<MealItemCtx> todayMeals, TargetsCtx todayTotals, TrendCtx last7Days) {
    }

    public record WeightPointCtx(LocalDate date, BigDecimal kg) {
    }

    public record WeightCtx(int windowDays, List<WeightPointCtx> logs, BigDecimal latestKg, BigDecimal changeKg) {
    }

    public record HealthTrainingCtx(TrainingStatsCtx stats, String activeProgramName) {
    }

    public record HealthNutritionCtx(TrendCtx last7Days, int daysWithPlan, int plannedEntries, int eatenEntries,
                                     TargetsCtx todayTotals) {
    }

    public record HealthContext(LocalDate today, String weekday, ProfileCtx profile, TargetsCtx targets,
                                HealthTrainingCtx training, HealthNutritionCtx nutrition, WeightCtx weight) {
    }

    // ---------- ảnh chụp dữ liệu cho service ----------

    public record Basics(User user, LocalDate today, ProfileCtx profile, NutritionTarget target) {
    }

    public record TrainingSnapshot(LocalDate today, boolean hasActivePlan, List<String> todaySessions,
                                   int missedLast7Days, Streak streak, List<AiRecord> recordsLast7Days,
                                   boolean nextWeekScheduled, TrainingContext context) {
    }

    public record NutritionSnapshot(LocalDate date, LocalDate today, LocalTime nowTime, MealPlanView plan,
                                    NutritionContext context) {
        public boolean isToday() {
            return date.equals(today);
        }
    }

    public record HealthSnapshot(LocalDate today, boolean hasData, HealthContext context) {
    }

    /** Hồ sơ bắt buộc (409 PROFILE_REQUIRED). */
    @Transactional(readOnly = true)
    public Basics basics(UUID userId) {
        // docs/54 D9: consent kiểm tra TRƯỚC mọi lần đọc dữ liệu cá nhân (mọi luồng insight/gợi ý đi qua đây).
        consentService.requirePersonalization(userId);
        User user = userRepository.findById(userId).orElseThrow(InsightErrors::userNotFound);
        LocalDate today = today(user);
        HealthProfile profile = profileRepository.findByUserId(userId).orElseThrow(InsightErrors::profileRequired);
        NutritionTarget target = targetRepository.findByUserId(userId).orElse(null);
        ProfileCtx ctx = new ProfileCtx(profile.getCalculationSex().name(),
            HealthCalculator.ageOn(profile.getDateOfBirth(), today), profile.getHeightCm(), profile.getCurrentWeightKg(),
            profile.getActivityLevel().name(), profile.getFitnessGoal().name());
        return new Basics(user, today, ctx, target);
    }

    private static boolean isMissed(String status, LocalDate date, LocalDate today) {
        return "MISSED".equals(status) || ("PLANNED".equals(status) && date.isBefore(today));
    }

    public LocalDate today(User user) {
        return LocalDate.now(clock.withZone(ZoneId.of(user.getTimezone())));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public TrainingSnapshot training(UUID userId) {
        Basics b = basics(userId);
        LocalDate today = b.today();
        LocalDate from = today.minusDays(TRAINING_WINDOW_DAYS - 1);

        WorkoutProgram program = programRepository.findActive(userId).orElse(null);
        ProgramCtx programCtx = program == null ? null : new ProgramCtx(program.getName(), program.getDescription(),
            program.currentDays().stream().map(d -> new ProgramDayCtx(d.getName(), d.getExercises().stream()
                .map(e -> new ProgramExerciseCtx(e.getExercise().getName(), e.getExercise().getMuscleGroup() == null ? "" : e.getExercise().getMuscleGroup().name(),
                    e.getTargetSets(), e.getTargetRepsMin() == null ? 0 : e.getTargetRepsMin(), e.getRestSeconds()))
                .toList())).toList());

        // Lịch từ 28 ngày trước đến hết tuần sau.
        LocalDate nextWeekStart = WorkoutScheduleService.weekStart(today).plusWeeks(1);
        LocalDate nextWeekEnd = nextWeekStart.plusDays(6);
        record ScheduleRow(LocalDate date, String status, String dayName) {
        }
        List<ScheduleRow> schedules = jdbc.query("""
            SELECT s.scheduled_date, s.status, s.title FROM workout_schedules s
            WHERE s.user_id = ? AND s.scheduled_date BETWEEN ? AND ?
            ORDER BY s.scheduled_date, s.scheduled_time NULLS LAST, s.created_at
            """, (rs, n) -> new ScheduleRow(rs.getObject(1, LocalDate.class), rs.getString(2), rs.getString(3)),
            userId, from, nextWeekEnd);
        List<String> todaySessions = schedules.stream()
            .filter(s -> s.date().equals(today) && "PLANNED".equals(s.status())).map(ScheduleRow::dayName).toList();
        // Read-only: MISSED đã materialize hoặc PLANNED đã qua ngày (đánh giá hiệu lực, docs/53 D1).
        int missed7 = (int) schedules.stream().filter(s -> isMissed(s.status(), s.date(), today)
            && !s.date().isBefore(today.minusDays(7))).count();
        int completed = (int) schedules.stream().filter(s -> "COMPLETED".equals(s.status())
            && !s.date().isAfter(today)).count();
        int missed = (int) schedules.stream().filter(s -> isMissed(s.status(), s.date(), today)).count();
        boolean nextWeekScheduled = schedules.stream().anyMatch(s -> !s.date().isBefore(nextWeekStart)
            && !"CANCELLED".equals(s.status()));

        Streak streak = calendarService.streak(userId);
        List<AiRecord> records = statsService.recordsForAi(userId, ZoneId.of(b.user().getTimezone())).stream()
            .filter(r -> r.achievedOn() != null && !r.achievedOn().isBefore(from)).toList();
        List<AiRecord> records7 = records.stream()
            .filter(r -> !r.achievedOn().isBefore(today.minusDays(6))).toList();

        Integer sessions = jdbc.queryForObject("""
            SELECT count(*) FROM workout_logs WHERE user_id = ? AND workout_date BETWEEN ? AND ?
            """, Integer.class, userId, from, today);
        List<WeekCtx> weeks = jdbc.query("""
            SELECT date_trunc('week', l.workout_date)::date AS wk, count(DISTINCT l.id) AS sessions,
                   coalesce(sum(s.reps * s.weight_kg), 0) AS volume
            FROM workout_logs l
            LEFT JOIN workout_exercise_logs e ON e.workout_log_id = l.id
            LEFT JOIN workout_set_logs s ON s.workout_exercise_log_id = e.id AND s.completed
            WHERE l.user_id = ? AND l.workout_date BETWEEN ? AND ?
            GROUP BY wk ORDER BY wk
            """, (rs, n) -> new WeekCtx(rs.getObject("wk", LocalDate.class), rs.getInt("sessions"),
            rs.getBigDecimal("volume").setScale(1, RoundingMode.HALF_UP)), userId, from, today);
        Map<String, Integer> byMuscle = new LinkedHashMap<>();
        jdbc.query("""
            SELECT x.muscle_group, count(s.id) AS sets
            FROM workout_logs l
            JOIN workout_exercise_logs e ON e.workout_log_id = l.id
            JOIN exercises x ON x.id = e.exercise_id
            JOIN workout_set_logs s ON s.workout_exercise_log_id = e.id AND s.completed
            WHERE l.user_id = ? AND l.workout_date BETWEEN ? AND ? AND x.muscle_group IS NOT NULL
            GROUP BY x.muscle_group ORDER BY sets DESC
            """, rs -> {
            byMuscle.put(rs.getString(1), rs.getInt(2));
        }, userId, from, today);

        TrainingStatsCtx stats = new TrainingStatsCtx(TRAINING_WINDOW_DAYS, sessions == null ? 0 : sessions,
            completed, missed, streak.current(), streak.longest(),
            records.stream().limit(10).map(r -> new RecordCtx(r.exerciseName(), r.type().name(), r.value(),
                r.achievedOn())).toList(), weeks, byMuscle);
        TrainingContext ctx = new TrainingContext(today, weekday(today), b.profile(), stats, programCtx);
        return new TrainingSnapshot(today, program != null, todaySessions, missed7, streak, records7,
            nextWeekScheduled, ctx);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public NutritionSnapshot nutrition(UUID userId, LocalDate date) {
        Basics b = basics(userId);
        LocalDate today = b.today();
        LocalDate day = date == null ? today : date;
        MealPlanView plan = mealPlanService.get(userId, day);
        MealPlanView todayPlan = day.equals(today) ? plan : mealPlanService.get(userId, today);

        List<MealItemCtx> items = new ArrayList<>();
        todayPlan.meals().forEach((type, entries) -> entries.forEach(e -> items.add(new MealItemCtx(type.name(),
            e.foodName(), e.servings(), e.kcal(), e.proteinG(), e.carbsG(), e.fatG()))));
        LocalDate trendFrom = today.minusDays(NUTRITION_TREND_DAYS - 1);
        TrendCtx trend = trend(userId, trendFrom, today);
        NutritionContext ctx = new NutritionContext(today, weekday(today), b.profile(), targets(b.target()), items,
            nutrients(todayPlan.totals()), trend);
        LocalTime nowTime = LocalTime.now(clock.withZone(ZoneId.of(b.user().getTimezone())));
        return new NutritionSnapshot(day, today, nowTime, plan, ctx);
    }

    private TrendCtx trend(UUID userId, LocalDate from, LocalDate to) {
        List<BigDecimal[]> days = jdbc.query("""
            SELECT sum(e.servings * e.kcal_per_serving_snapshot), sum(e.servings * e.protein_per_serving_snapshot),
                   sum(e.servings * e.carbs_per_serving_snapshot), sum(e.servings * e.fat_per_serving_snapshot)
            FROM meal_plans p JOIN meal_entries e ON e.meal_plan_id = p.id
            WHERE p.user_id = ? AND p.plan_date BETWEEN ? AND ?
            GROUP BY p.plan_date
            """, (rs, n) -> new BigDecimal[] {rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3),
            rs.getBigDecimal(4)}, userId, from, to);
        return new TrendCtx(NUTRITION_TREND_DAYS, days.size(), avg(days, 0), avg(days, 1), avg(days, 2),
            avg(days, 3));
    }

    /** Đánh giá sức khỏe tổng hợp: tập 28 ngày + ăn 7 ngày + cân nặng 30 ngày (docs/48). */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public HealthSnapshot health(UUID userId) {
        TrainingSnapshot t = training(userId);
        Basics b = basics(userId);
        LocalDate today = b.today();
        LocalDate trendFrom = today.minusDays(NUTRITION_TREND_DAYS - 1);
        TrendCtx trend = trend(userId, trendFrom, today);
        int[] counts = jdbc.queryForObject("""
            SELECT count(DISTINCT p.id), count(e.id), count(e.id) FILTER (WHERE e.eaten_at IS NOT NULL)
            FROM meal_plans p JOIN meal_entries e ON e.meal_plan_id = p.id
            WHERE p.user_id = ? AND p.plan_date BETWEEN ? AND ?
            """, (rs, n) -> new int[] {rs.getInt(1), rs.getInt(2), rs.getInt(3)}, userId, trendFrom, today);
        HealthNutritionCtx nutrition = new HealthNutritionCtx(trend, counts[0], counts[1], counts[2],
            nutrients(mealPlanService.get(userId, today).totals()));

        LocalDate weightFrom = today.minusDays(WEIGHT_WINDOW_DAYS - 1);
        List<WeightPointCtx> points = jdbc.query("""
            SELECT logged_date, weight_kg FROM weight_logs WHERE user_id = ? AND logged_date BETWEEN ? AND ?
            ORDER BY logged_date
            """, (rs, n) -> new WeightPointCtx(rs.getObject(1, LocalDate.class), rs.getBigDecimal(2)), userId,
            weightFrom, today);
        BigDecimal latest = points.isEmpty() ? null : points.get(points.size() - 1).kg();
        BigDecimal change = points.isEmpty() ? null : latest.subtract(points.get(0).kg());
        WeightCtx weight = new WeightCtx(WEIGHT_WINDOW_DAYS, points, latest, change);

        TrainingStatsCtx stats = t.context().training();
        ProgramCtx program = t.context().activeProgram();
        HealthContext ctx = new HealthContext(today, weekday(today), b.profile(), targets(b.target()), 
            new HealthTrainingCtx(stats, program == null ? null : program.name()), nutrition, weight);
        boolean hasData = stats.sessions() > 0 || counts[1] > 0 || !points.isEmpty();
        return new HealthSnapshot(today, hasData, ctx);
    }

    /** Bài người dùng đã từng tập (ưu tiên khi lọc ứng viên, §5). */
    @Transactional(readOnly = true)
    public Set<UUID> exercisesDone(UUID userId) {
        consentService.requirePersonalization(userId);
        return new HashSet<>(jdbc.queryForList("""
            SELECT DISTINCT e.exercise_id FROM workout_exercise_logs e
            JOIN workout_logs l ON l.id = e.workout_log_id WHERE l.user_id = ?
            """, UUID.class, userId));
    }

    /** Số buổi đã ghi trong {@code days} ngày đến hôm nay. */
    @Transactional(readOnly = true)
    public int sessionsSince(UUID userId, LocalDate from) {
        consentService.requirePersonalization(userId);
        Integer n = jdbc.queryForObject("SELECT count(*) FROM workout_logs WHERE user_id = ? AND workout_date >= ?",
            Integer.class, userId, from);
        return n == null ? 0 : n;
    }

    /** Bữa đã có món trong ngày. */
    @Transactional(readOnly = true)
    public Set<MealType> filledMeals(UUID userId, LocalDate date) {
        Set<MealType> filled = new HashSet<>();
        mealPlanService.get(userId, date).meals().forEach((type, entries) -> {
            if (!entries.isEmpty()) {
                filled.add(type);
            }
        });
        return filled;
    }

    static TargetsCtx targets(NutritionTarget t) {
        return t == null ? null : new TargetsCtx(t.getCaloriesKcal(), t.getProteinG(), t.getCarbsG(), t.getFatG());
    }

    private static TargetsCtx nutrients(MealDtos.Nutrients n) {
        return new TargetsCtx(n.kcal(), n.proteinG(), n.carbsG(), n.fatG());
    }

    private static BigDecimal avg(List<BigDecimal[]> days, int i) {
        if (days.isEmpty()) {
            return null;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (BigDecimal[] d : days) {
            sum = sum.add(d[i] == null ? BigDecimal.ZERO : d[i]);
        }
        return sum.divide(BigDecimal.valueOf(days.size()), 1, RoundingMode.HALF_UP);
    }

    private static String weekday(LocalDate date) {
        return date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.forLanguageTag("vi"));
    }
}
