package com.viegym.backend.dashboard;

import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.dashboard.DashboardDtos.Body;
import com.viegym.backend.dashboard.DashboardDtos.Completion;
import com.viegym.backend.dashboard.DashboardDtos.DashboardView;
import com.viegym.backend.dashboard.DashboardDtos.Macros;
import com.viegym.backend.dashboard.DashboardDtos.MissingData;
import com.viegym.backend.dashboard.DashboardDtos.Nutrition;
import com.viegym.backend.dashboard.DashboardDtos.ScheduleRef;
import com.viegym.backend.dashboard.DashboardDtos.Workout;
import com.viegym.backend.health.entity.HealthProfile;
import com.viegym.backend.health.entity.NutritionTarget;
import com.viegym.backend.health.repository.HealthProfileRepository;
import com.viegym.backend.health.repository.NutritionTargetRepository;
import com.viegym.backend.meal.MealPlanService;
import com.viegym.backend.meal.dto.MealDtos.MealPlanView;
import com.viegym.backend.meal.dto.MealDtos.Nutrients;
import com.viegym.backend.weight.WeightLogService;
import com.viegym.backend.workout.WorkoutScheduleService;
import com.viegym.backend.workout.dto.ScheduleDtos.ScheduleItem;
import com.viegym.backend.workout.entity.ScheduleStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read model GET /dashboard: chỉ ghép kết quả các module (health, meal, workout schedule, weight log), không
 * mutation, không gọi AI. REPEATABLE READ chỉ đọc: mọi truy vấn trong request thấy cùng một snapshot.
 */
@Service
public class DashboardService {
    static final LocalDate MIN_DATE = LocalDate.of(2000, 1, 1);
    static final LocalDate MAX_DATE = LocalDate.of(2099, 12, 31);
    /** Cửa sổ tìm buổi tiếp theo, tính từ hôm nay (≤ giới hạn 62 ngày của danh sách lịch). */
    static final int NEXT_WINDOW_DAYS = 30;
    /** Cửa sổ tỉ lệ hoàn thành: {@code date} và 2 ngày trước (ví dụ API_specs 17–19/08). */
    static final int COMPLETION_WINDOW_DAYS = 3;

    private final UserRepository userRepository;
    private final HealthProfileRepository profileRepository;
    private final NutritionTargetRepository targetRepository;
    private final MealPlanService mealPlanService;
    private final WorkoutScheduleService scheduleService;
    private final WeightLogService weightLogService;
    private final Clock clock;

    public DashboardService(UserRepository userRepository, HealthProfileRepository profileRepository,
                            NutritionTargetRepository targetRepository, MealPlanService mealPlanService,
                            WorkoutScheduleService scheduleService, WeightLogService weightLogService, Clock clock) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.targetRepository = targetRepository;
        this.mealPlanService = mealPlanService;
        this.scheduleService = scheduleService;
        this.weightLogService = weightLogService;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DashboardView get(UUID userId, LocalDate requestedDate) {
        User user = userRepository.findById(userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản"));
        LocalDate today = LocalDate.now(clock.withZone(ZoneId.of(user.getTimezone())));
        LocalDate date = requestedDate == null ? today : requestedDate;
        if (date.isBefore(MIN_DATE) || date.isAfter(MAX_DATE)) {
            throw ApiException.validation("date", "Ngày không hợp lệ");
        }
        List<MissingData> missing = new ArrayList<>();

        HealthProfile profile = profileRepository.findByUserId(userId).orElse(null);
        if (profile == null) {
            missing.add(MissingData.HEALTH_PROFILE);
        }
        Nutrition nutrition = nutrition(userId, date);
        if (!nutrition.hasMealPlan()) {
            missing.add(MissingData.MEAL_PLAN);
        }
        Workout workout = workout(userId, date, today);
        boolean hasActiveToday = workout.today().stream().anyMatch(s -> s.status() != ScheduleStatus.CANCELLED);
        if (!hasActiveToday && workout.next() == null) {
            missing.add(MissingData.WORKOUT_SCHEDULE);
        }
        Body body = new Body(profile == null ? null : profile.getCurrentWeightKg(),
            profile == null ? null : profile.getBmi(), weightLogService.trend(userId, 30).direction());
        return new DashboardView(date, nutrition, workout, body, List.of(), missing,
            clock.instant().truncatedTo(ChronoUnit.MILLIS));
    }

    private Nutrition nutrition(UUID userId, LocalDate date) {
        NutritionTarget t = targetRepository.findByUserId(userId).orElse(null);
        Macros target = t == null ? null : new Macros(t.getCaloriesKcal(), t.getProteinG(), t.getCarbsG(), t.getFatG());
        MealPlanView plan = mealPlanService.get(userId, date);
        boolean hasMealPlan = plan.entryCount() > 0;
        Macros consumed = hasMealPlan ? macros(plan.eatenTotals()) : null;
        Macros remaining = target == null || consumed == null ? null : new Macros(
            target.caloriesKcal().subtract(consumed.caloriesKcal()), target.proteinG().subtract(consumed.proteinG()),
            target.carbsG().subtract(consumed.carbsG()), target.fatG().subtract(consumed.fatG()));
        return new Nutrition(target, consumed, remaining, hasMealPlan);
    }

    private Workout workout(UUID userId, LocalDate date, LocalDate today) {
        LocalDate windowFrom = date.minusDays(COMPLETION_WINDOW_DAYS - 1L);
        List<ScheduleItem> window = scheduleService.list(userId, windowFrom, date, null).items();
        int eligible = 0;
        int completed = 0;
        for (ScheduleItem s : window) {
            if (s.status() == ScheduleStatus.COMPLETED) {
                eligible++;
                completed++;
            } else if (s.status() == ScheduleStatus.SCHEDULED && s.scheduledDate().isBefore(today)) {
                // Đã qua hết ngày lịch (cutoff = cuối ngày, grace 0) mà chưa hoàn thành.
                eligible++;
            }
        }
        BigDecimal rate = eligible == 0 ? null
            : BigDecimal.valueOf(completed).divide(BigDecimal.valueOf(eligible), 2, RoundingMode.HALF_UP);

        List<ScheduleRef> onDate = window.stream().filter(s -> s.scheduledDate().equals(date))
            .map(DashboardService::ref).toList();
        ScheduleRef next = scheduleService
            .list(userId, today, today.plusDays(NEXT_WINDOW_DAYS - 1), ScheduleStatus.SCHEDULED).items().stream()
            .findFirst().map(DashboardService::ref).orElse(null);
        return new Workout(onDate, next, new Completion(windowFrom, date, eligible, completed, rate));
    }

    private static Macros macros(Nutrients n) {
        return new Macros(n.kcal(), n.proteinG(), n.carbsG(), n.fatG());
    }

    private static ScheduleRef ref(ScheduleItem s) {
        return new ScheduleRef(s.id(), s.scheduledDate(), s.startTime(), s.workoutDay().name(),
            s.workoutDay().programName(), s.status(), s.workoutLogId());
    }
}
