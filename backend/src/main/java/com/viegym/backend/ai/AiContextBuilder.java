package com.viegym.backend.ai;

import com.viegym.backend.ai.consent.AiConsentService;
import com.viegym.backend.auth.entity.User;
import com.viegym.backend.health.HealthCalculator;
import com.viegym.backend.health.entity.HealthProfile;
import com.viegym.backend.health.repository.HealthProfileRepository;
import com.viegym.backend.meal.MealPlanService;
import com.viegym.backend.meal.dto.MealDtos;
import com.viegym.backend.meal.dto.MealDtos.MealPlanView;
import com.viegym.backend.workout.WorkoutLogService;
import com.viegym.backend.workout.WorkoutScheduleService;
import com.viegym.backend.workout.entity.ScheduleStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dựng context từ các service nghiệp vụ (BR-AI03, AI-BR06): hồ sơ + mục tiêu, thực đơn hôm nay +
 * tổng, tối đa 5 buổi tập gần nhất, lịch 7 ngày tới. Không đọc dữ liệu theo id app gửi.
 */
@Component
public class AiContextBuilder {
    static final int RECENT_WORKOUTS = 5;
    static final int UPCOMING_DAYS = 7;

    private final HealthProfileRepository profileRepository;
    private final MealPlanService mealPlanService;
    private final WorkoutLogService logService;
    private final WorkoutScheduleService scheduleService;
    private final Clock clock;
    private final AiConsentService consentService;

    public AiContextBuilder(HealthProfileRepository profileRepository, MealPlanService mealPlanService,
                            WorkoutLogService logService, WorkoutScheduleService scheduleService, Clock clock,
                            AiConsentService consentService) {
        this.consentService = consentService;
        this.profileRepository = profileRepository;
        this.mealPlanService = mealPlanService;
        this.logService = logService;
        this.scheduleService = scheduleService;
        this.clock = clock;
    }

    /**
     * docs/54 D9: {@code requested} = chế độ lượt hỏi; consent được đọc lại tại đây <b>trước</b> mọi truy vấn
     * dữ liệu cá nhân. Chỉ khi PERSONALIZED và consent ENABLED mới đọc hồ sơ/thực đơn/buổi tập; ngược lại
     * trả context General Knowledge (chỉ ngày, múi giờ, thứ — không health/meal/workout/weight).
     * Kiểm tra {@link AiContext#isPersonalized()} để biết chế độ thực tế.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AiContext build(User user, AiMode requested) {
        ZoneId zone = ZoneId.of(user.getTimezone());
        LocalDate today = LocalDate.now(clock.withZone(zone));
        String weekday = today.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.forLanguageTag("vi"));
        if (requested != AiMode.PERSONALIZED || !consentService.personalizationAllowed(user.getId())) {
            return AiContext.general(today, user.getTimezone(), weekday);
        }

        HealthProfile profile = profileRepository.findByUserId(user.getId()).orElse(null);
        AiContext.Profile profileCtx = profile == null ? AiContext.Profile.MISSING
            : new AiContext.Profile("READY", profile.getCalculationSex().name(),
                HealthCalculator.ageOn(profile.getDateOfBirth(), today), profile.getHeightCm(),
                profile.getCurrentWeightKg(), profile.getActivityLevel().name(), profile.getFitnessGoal().name(),
                profile.getBmi());

        MealPlanView plan = mealPlanService.get(user.getId(), today);
        AiContext.Targets targets = plan.targets() == null ? null
            : new AiContext.Targets(plan.targets().kcal(), plan.targets().proteinG(), plan.targets().carbsG(),
                plan.targets().fatG(), plan.targetsCalculatedAt());
        List<AiContext.MealEntry> entries = plan.meals().values().stream().flatMap(List::stream)
            .map(e -> new AiContext.MealEntry(e.mealType().name(), e.foodName(), e.servings(),
                e.servingDescription(), e.kcal(), e.proteinG(), e.carbsG(), e.fatG(), e.dataQuality().name()))
            .toList();
        AiContext.MealPlan mealPlan = new AiContext.MealPlan(plan.entryCount(), entries, nutrients(plan.totals()),
            plan.remaining() == null ? null : nutrients(plan.remaining()));

        List<AiContext.Workout> workouts = logService.recent(user.getId(), today, RECENT_WORKOUTS)
            .stream()
            .map(l -> new AiContext.Workout(l.workoutDate(), l.title(), l.programName(), l.exerciseCount(),
                l.setCount(), l.totalReps(), l.totalVolumeKg()))
            .toList();

        List<AiContext.Schedule> upcoming = scheduleService
            .query(user.getId(), today, today.plusDays(UPCOMING_DAYS - 1), ScheduleStatus.PLANNED).items().stream()
            .map(s -> new AiContext.Schedule(s.scheduledDate(), s.startTime(), s.title(),
                s.workoutDay() == null ? null : s.workoutDay().programName()))
            .toList();

        return new AiContext(today, user.getTimezone(), weekday, profileCtx, targets, mealPlan, workouts, upcoming);
    }

    private static AiContext.Nutrients nutrients(MealDtos.Nutrients n) {
        return new AiContext.Nutrients(n.kcal(), n.proteinG(), n.carbsG(), n.fatG());
    }
}
