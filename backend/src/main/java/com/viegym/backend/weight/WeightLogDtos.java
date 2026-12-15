package com.viegym.backend.weight;

import com.viegym.backend.health.dto.HealthDtos.Metrics;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** API_specs.md §3 weight-logs. */
public final class WeightLogDtos {
    private WeightLogDtos() {
    }

    /** Body của PUT /weight-logs/{loggedDate}; ngày nằm ở path và không đổi được. */
    public record PutWeightLogRequest(
        // Cùng khoảng với health profile: kiểm tra dữ liệu nhập, không phải phân loại sức khỏe.
        @NotNull(message = "Vui lòng nhập cân nặng")
        @DecimalMin(value = "30.0", message = "Cân nặng từ 30 đến 300 kg")
        @DecimalMax(value = "300.0", message = "Cân nặng từ 30 đến 300 kg")
        @Digits(integer = 3, fraction = 2, message = "Cân nặng tối đa 2 chữ số thập phân")
        BigDecimal weightKg,

        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
        String note
    ) {
        public PutWeightLogRequest {
            note = note == null || note.isBlank() ? null : note.strip();
        }
    }

    public record WeightLogItem(UUID id, LocalDate loggedDate, BigDecimal weightKg, String note, Instant createdAt,
                                Instant updatedAt) {
        static WeightLogItem of(WeightLogStore.Row r) {
            return new WeightLogItem(r.id(), r.loggedDate(), r.weightKg(), r.note(), r.createdAt(), r.updatedAt());
        }
    }

    /**
     * {@code metricsUpdated=true} khi {@code loggedDate} là ngày mới nhất sau mutation và user có health
     * profile: {@code metrics} là BMI/BMR/TDEE vừa tính lại; ngược lại {@code metrics=null}.
     * NutritionTarget không đổi ở luồng này.
     */
    public record PutWeightLogResponse(WeightLogItem weightLog, boolean metricsUpdated, Metrics metrics,
                                       boolean nutritionTargetChanged) {
    }

    public enum Direction {
        UP,
        DOWN,
        STABLE
    }

    public record TrendPoint(LocalDate date, BigDecimal weightKg) {
    }

    /** {@code sufficientData=false} (dưới 2 điểm) → {@code changeKg/direction = null}. */
    public record Trend(int days, LocalDate from, LocalDate to, BigDecimal startWeightKg, BigDecimal currentWeightKg,
                        BigDecimal changeKg, Direction direction, boolean sufficientData, List<TrendPoint> points) {
    }

    /** {@code created} chỉ để controller chọn 201/200, không nằm trong body. */
    record PutResult(PutWeightLogResponse body, boolean created) {
    }
}
