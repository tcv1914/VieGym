package com.viegym.backend.ai.insight;

import com.viegym.backend.ai.insight.InsightDataLoader.NutritionSnapshot;
import com.viegym.backend.ai.insight.InsightDataLoader.TrainingSnapshot;
import com.viegym.backend.ai.insight.InsightDtos.Reminder;
import com.viegym.backend.meal.dto.MealDtos.MealPlanView;
import com.viegym.backend.meal.dto.MealDtos.Nutrients;
import com.viegym.backend.meal.entity.MealType;
import com.viegym.backend.workout.dto.LogDtos.RecordItem;
import com.viegym.backend.workout.dto.LogDtos.RecordType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** Nhắc nhở tính bằng code, không gọi AI (docs/45 §3). */
final class InsightReminders {
    static final int MAX_TRAINING = 3;

    private InsightReminders() {
    }

    static List<Reminder> training(TrainingSnapshot s) {
        List<Reminder> out = new ArrayList<>();
        if (!s.todaySessions().isEmpty()) {
            out.add(new Reminder("TODAY_SESSION", "Hôm nay: " + String.join(", ", s.todaySessions())));
        }
        if (s.missedLast7Days() > 0) {
            out.add(new Reminder("MISSED_SESSIONS", "Tuần này bạn đã bỏ " + s.missedLast7Days() + " buổi"));
        }
        if (s.streak().current() >= 3) {
            out.add(new Reminder("STREAK", "Chuỗi " + s.streak().current() + " ngày, giữ vững nhé"));
        }
        RecordItem pr = s.recordsLast7Days().stream().filter(r -> r.type() == RecordType.MAX_WEIGHT).findFirst()
            .orElse(s.recordsLast7Days().stream().filter(r -> r.type() == RecordType.MAX_REPS).findFirst()
                .orElse(null));
        if (pr != null) {
            String value = pr.type() == RecordType.MAX_WEIGHT
                ? pr.value().stripTrailingZeros().toPlainString() + " kg"
                : pr.value().stripTrailingZeros().toPlainString() + " lần";
            out.add(new Reminder("NEW_PR", "PR mới: " + pr.exerciseName() + " " + value));
        }
        if (s.hasActivePlan() && !s.nextWeekScheduled()) {
            out.add(new Reminder("NO_SCHEDULE_NEXT_WEEK", "Chưa xếp lịch tuần tới"));
        }
        return out.size() <= MAX_TRAINING ? out : List.copyOf(out.subList(0, MAX_TRAINING));
    }

    /** Chỉ cho hôm nay; ngày khác không có nhắc nhở. */
    static List<Reminder> nutrition(NutritionSnapshot s) {
        List<Reminder> out = new ArrayList<>();
        if (!s.isToday()) {
            return out;
        }
        MealPlanView plan = s.plan();
        LocalTime now = s.nowTime();
        List<String> missing = new ArrayList<>();
        if (!now.isBefore(LocalTime.of(10, 0)) && plan.meals().get(MealType.BREAKFAST).isEmpty()) {
            missing.add("bữa sáng");
        }
        if (!now.isBefore(LocalTime.of(14, 0)) && plan.meals().get(MealType.LUNCH).isEmpty()) {
            missing.add("bữa trưa");
        }
        if (!now.isBefore(LocalTime.of(20, 0)) && plan.meals().get(MealType.DINNER).isEmpty()) {
            missing.add("bữa tối");
        }
        if (!missing.isEmpty()) {
            out.add(new Reminder("MISSING_MEAL", "Bạn chưa ghi " + String.join(", ", missing)));
        }
        Nutrients target = plan.targets();
        if (target == null || plan.entryCount() == 0) {
            return out;
        }
        BigDecimal kcal = plan.totals().kcal();
        BigDecimal targetKcal = target.kcal();
        if (targetKcal.signum() > 0) {
            BigDecimal diff = kcal.subtract(targetKcal);
            BigDecimal tolerance = targetKcal.multiply(new BigDecimal("0.10"));
            if (diff.abs().compareTo(tolerance) > 0) {
                String amount = diff.abs().setScale(0, RoundingMode.HALF_UP).toPlainString();
                out.add(diff.signum() < 0
                    ? new Reminder("KCAL_LOW", "Còn thiếu " + amount + " kcal so với mục tiêu")
                    : new Reminder("KCAL_HIGH", "Đã vượt " + amount + " kcal so với mục tiêu"));
            }
        }
        BigDecimal targetProtein = target.proteinG();
        if (targetProtein.signum() > 0
            && plan.totals().proteinG().compareTo(targetProtein.multiply(new BigDecimal("0.80"))) < 0) {
            int percent = plan.totals().proteinG().multiply(BigDecimal.valueOf(100))
                .divide(targetProtein, 0, RoundingMode.HALF_UP).intValue();
            out.add(new Reminder("PROTEIN_LOW", "Đạm mới đạt " + percent + "% mục tiêu"));
        }
        return out;
    }
}
