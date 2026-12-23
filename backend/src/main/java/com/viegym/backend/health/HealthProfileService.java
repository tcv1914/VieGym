package com.viegym.backend.health;

import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.health.dto.HealthDtos.CreateHealthProfileRequest;
import com.viegym.backend.health.dto.HealthDtos.HealthProfileResult;
import com.viegym.backend.health.dto.HealthDtos.MetricsView;
import com.viegym.backend.health.dto.HealthDtos.UpdateHealthProfileRequest;
import com.viegym.backend.health.entity.FitnessGoal;
import com.viegym.backend.health.entity.HealthProfile;
import com.viegym.backend.health.entity.NutritionTarget;
import com.viegym.backend.health.repository.HealthProfileRepository;
import com.viegym.backend.health.repository.NutritionTargetRepository;
import com.viegym.backend.weight.WeightLogStore;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * API_specs.md §3 health. Profile, metric và NutritionTarget luôn ghi trong một giao dịch; giao dịch ghi khóa
 * dòng {@code users} trước để các request đồng thời của cùng user chạy tuần tự (POST đôi không vấp UNIQUE,
 * PUT profile và PUT weight-log không ghi đè metric của nhau).
 */
@Service
public class HealthProfileService {
    /** Chặn ngày sinh vô lý; dưới 18 vẫn lưu được và trả INCOMPLETE/UNSUPPORTED_AGE (docs/52 D1). */
    static final int MAX_AGE = 100;

    private final UserRepository userRepository;
    private final HealthProfileRepository profileRepository;
    private final NutritionTargetRepository targetRepository;
    private final WeightLogStore weightLogs;
    private final Clock clock;

    public HealthProfileService(UserRepository userRepository, HealthProfileRepository profileRepository,
                                NutritionTargetRepository targetRepository, WeightLogStore weightLogs, Clock clock) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.targetRepository = targetRepository;
        this.weightLogs = weightLogs;
        this.clock = clock;
    }

    /** Trả metric đã lưu (authoritative), không tính lại lúc đọc. */
    @Transactional(readOnly = true)
    public HealthProfileResult get(UUID userId) {
        HealthProfile profile = profileRepository.findByUserId(userId).orElseThrow(HealthProfileService::required);
        return HealthProfileResult.of(profile, targetRepository.findByUserId(userId).orElse(null));
    }

    @Transactional(readOnly = true)
    public MetricsView metrics(UUID userId) {
        HealthProfile profile = profileRepository.findByUserId(userId).orElseThrow(HealthProfileService::required);
        return MetricsView.of(profile, targetRepository.findByUserId(userId).orElse(null));
    }

    /** Onboarding: profile + WeightLog hôm nay (timezone user) + target (khi COMPLETE). 409 nếu đã có profile. */
    @Transactional
    public HealthProfileResult create(UUID userId, CreateHealthProfileRequest r) {
        User user = lockUser(userId);
        if (profileRepository.existsByUserId(userId)) {
            throw new ApiException(HttpStatus.CONFLICT, "HEALTH_PROFILE_ALREADY_EXISTS",
                "Bạn đã có hồ sơ sức khỏe; dùng PUT /health/profile để cập nhật");
        }
        LocalDate today = today(user);
        Instant now = now();
        int age = validAge(r.dateOfBirth(), today);
        validTarget(r.fitnessGoal(), r.currentWeightKg(), r.targetWeightKg());

        HealthProfile profile = new HealthProfile(userId, r.currentWeightKg(), now);
        profile.replaceInputs(r.dateOfBirth(), r.gender(), r.calculationSex(), r.heightCm(), r.targetWeightKg(),
            r.activityLevel(), r.fitnessGoal(), r.trainingExperience(), now);
        HealthCalculator.Result result = HealthCalculator.calculate(profile.calculationInput(age));
        profile.applyMetrics(result, now);
        profileRepository.saveAndFlush(profile);

        weightLogs.upsert(userId, today, r.currentWeightKg(), null);
        return HealthProfileResult.of(profile, writeTarget(profile, result, now));
    }

    /** Thay field chỉnh sửa được, tính lại metric + target atomically; cân nặng giữ nguyên. */
    @Transactional
    public HealthProfileResult update(UUID userId, UpdateHealthProfileRequest r) {
        User user = lockUser(userId);
        HealthProfile profile = profileRepository.findByUserId(userId).orElseThrow(HealthProfileService::required);
        Instant now = now();
        int age = validAge(r.dateOfBirth(), today(user));
        validTarget(r.fitnessGoal(), profile.getCurrentWeightKg(), r.targetWeightKg());

        profile.replaceInputs(r.dateOfBirth(), r.gender(), r.calculationSex(), r.heightCm(), r.targetWeightKg(),
            r.activityLevel(), r.fitnessGoal(), r.trainingExperience(), now);
        HealthCalculator.Result result = HealthCalculator.calculate(profile.calculationInput(age));
        profile.applyMetrics(result, now);
        profileRepository.saveAndFlush(profile);
        return HealthProfileResult.of(profile, writeTarget(profile, result, now));
    }

    /**
     * Luồng WeightLog mới nhất (API_specs §3 PUT /weight-logs): đồng bộ {@code currentWeightKg} và tính lại
     * BMI/BMR/TDEE/trạng thái và NutritionTarget (spec §6.4: INCOMPLETE → xóa target, COMPLETE → tính lại). Phải chạy trong giao dịch đã khóa dòng user.
     *
     * @return profile đã cập nhật, hoặc null nếu user chưa có health profile.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public HealthProfile syncLatestWeight(User lockedUser, BigDecimal weightKg) {
        HealthProfile profile = profileRepository.findByUserId(lockedUser.getId()).orElse(null);
        if (profile == null) {
            return null;
        }
        Instant now = now();
        profile.syncCurrentWeight(weightKg, now);
        int age = HealthCalculator.ageOn(profile.getDateOfBirth(), today(lockedUser));
        HealthCalculator.Result result = HealthCalculator.calculate(profile.calculationInput(age));
        profile.applyMetrics(result, now);
        profileRepository.saveAndFlush(profile);
        writeTarget(profile, result, now);
        return profile;
    }

    /** Một target hiện hành/user: COMPLETE → ghi đè; INCOMPLETE → xóa (không công bố target). */
    private NutritionTarget writeTarget(HealthProfile profile, HealthCalculator.Result result, Instant now) {
        if (!result.complete()) {
            targetRepository.deleteByUserId(profile.getUserId());
            return null;
        }
        NutritionTarget target = targetRepository.findByUserId(profile.getUserId())
            .orElseGet(() -> new NutritionTarget(profile.getUserId(), now));
        target.apply(profile.getId(), result.target(), now);
        return targetRepository.save(target);
    }

    private User lockUser(UUID userId) {
        return userRepository.findForUpdate(userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản"));
    }

    /** Cột TIMESTAMPTZ giữ tới micro giây; cắt trước để response ghi và GET sau đó khớp nhau. */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private LocalDate today(User user) {
        return LocalDate.now(clock.withZone(ZoneId.of(user.getTimezone())));
    }

    /** Giảm cân: mục tiêu phải nhẹ hơn hiện tại; tăng cân: phải nặng hơn. Mục tiêu khác không ràng buộc. */
    static void validTarget(FitnessGoal goal, BigDecimal current, BigDecimal target) {
        if (goal == null || current == null || target == null) return;
        int cmp = target.compareTo(current);
        if (goal == FitnessGoal.LOSE_WEIGHT && cmp >= 0) {
            throw ApiException.validation("targetWeightKg",
                "Mục tiêu giảm cân: cân nặng mục tiêu phải nhỏ hơn cân nặng hiện tại");
        }
        if (goal == FitnessGoal.GAIN_WEIGHT && cmp <= 0) {
            throw ApiException.validation("targetWeightKg",
                "Mục tiêu tăng cân: cân nặng mục tiêu phải lớn hơn cân nặng hiện tại");
        }
    }

    private static int validAge(LocalDate dateOfBirth, LocalDate today) {
        if (dateOfBirth.isAfter(today)) {
            throw ApiException.validation("dateOfBirth", "Ngày sinh không được ở tương lai");
        }
        int age = HealthCalculator.ageOn(dateOfBirth, today);
        if (age > MAX_AGE) {
            throw ApiException.validation("dateOfBirth", "Ngày sinh không hợp lệ (tối đa " + MAX_AGE + " tuổi)");
        }
        return age;
    }

    public static ApiException required() {
        return new ApiException(HttpStatus.NOT_FOUND, "HEALTH_PROFILE_REQUIRED", "Bạn chưa có hồ sơ sức khỏe");
    }
}
