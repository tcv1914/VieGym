package com.viegym.backend.admin;

import com.viegym.backend.auth.entity.UserRole;
import com.viegym.backend.auth.entity.UserStatus;
import com.viegym.backend.exercise.entity.Difficulty;
import com.viegym.backend.food.dto.FoodDtos.Option;
import com.viegym.backend.food.entity.DataQuality;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** API admin (docs/05 §13, docs/31). Không trả entity, không trả password_hash/token. */
public final class AdminDtos {
    private AdminDtos() {
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String trim(String value) {
        return value == null ? null : value.strip();
    }

    // ---------- Món ăn ----------

    static final String SLUG = "^[a-z0-9]+(-[a-z0-9]+)*$";
    static final String VISIBILITY = "^(PUBLIC|HIDDEN)$";

    /**
     * Đúng JSON của API_specs Admin Food CRUD (+ {@code nameEn} mở rộng). POST không gửi {@code revision};
     * PUT bắt buộc gửi revision đang sửa (409 nếu đã đổi). Số dinh dưỡng là của một khẩu phần (BR-N01).
     */
    public record FoodRequest(
        @NotBlank(message = "Vui lòng nhập tên món")
        @Size(max = 180, message = "Tên món tối đa 180 ký tự")
        String name,

        @Size(max = 200, message = "Tên tiếng Anh tối đa 200 ký tự")
        String nameEn,

        @Size(max = 200, message = "Slug tối đa 200 ký tự")
        @Pattern(regexp = SLUG, message = "Slug chỉ gồm chữ thường, số và dấu gạch ngang")
        String slug,

        @NotBlank(message = "Vui lòng nhập nhóm món")
        @Size(max = 100, message = "Nhóm món tối đa 100 ký tự")
        String category,

        @NotNull(message = "Vui lòng nhập lượng khẩu phần")
        @DecimalMin(value = "0", inclusive = false, message = "Lượng khẩu phần phải lớn hơn 0")
        @Digits(integer = 6, fraction = 2, message = "Tối đa 999999,99, 2 chữ số lẻ")
        BigDecimal servingAmount,

        @NotBlank(message = "Vui lòng nhập đơn vị khẩu phần")
        @Size(max = 30, message = "Đơn vị tối đa 30 ký tự")
        String servingUnit,

        @DecimalMin(value = "0", inclusive = false, message = "Khối lượng (gram) phải lớn hơn 0")
        @Digits(integer = 6, fraction = 2, message = "Tối đa 999999,99, 2 chữ số lẻ")
        BigDecimal gramsPerServing,

        @NotNull(message = "Vui lòng nhập kcal")
        @DecimalMin(value = "0", message = "Không được âm")
        @Digits(integer = 6, fraction = 2, message = "Tối đa 999999,99, 2 chữ số lẻ")
        BigDecimal caloriesPerServing,

        @NotNull(message = "Vui lòng nhập đạm")
        @DecimalMin(value = "0", message = "Không được âm")
        @Digits(integer = 5, fraction = 2, message = "Tối đa 99999,99, 2 chữ số lẻ")
        BigDecimal proteinGPerServing,

        @NotNull(message = "Vui lòng nhập bột đường")
        @DecimalMin(value = "0", message = "Không được âm")
        @Digits(integer = 5, fraction = 2, message = "Tối đa 99999,99, 2 chữ số lẻ")
        BigDecimal carbsGPerServing,

        @NotNull(message = "Vui lòng nhập chất béo")
        @DecimalMin(value = "0", message = "Không được âm")
        @Digits(integer = 5, fraction = 2, message = "Tối đa 99999,99, 2 chữ số lẻ")
        BigDecimal fatGPerServing,

        @Size(max = 255, message = "Nguồn tối đa 255 ký tự")
        String dataSource,

        @Size(max = 2000, message = "Ghi chú nguồn tối đa 2000 ký tự")
        String sourceNote,

        @NotNull(message = "Vui lòng chọn món là ước lượng hay có nguồn")
        Boolean estimated,

        @NotNull(message = "Vui lòng chọn trạng thái hiển thị")
        @Pattern(regexp = VISIBILITY, message = "Trạng thái là PUBLIC hoặc HIDDEN")
        String visibility,

        Integer revision
    ) {
        public FoodRequest {
            name = trim(name);
            nameEn = trimToNull(nameEn);
            slug = trimToNull(slug);
            category = trim(category);
            servingUnit = trim(servingUnit);
            dataSource = trimToNull(dataSource);
            sourceNote = trimToNull(sourceNote);
        }
    }

    public record AdminFoodItem(UUID id, String code, String name, String nameEn, String slug, String category,
                                BigDecimal servingAmount, String servingUnit, BigDecimal gramsPerServing,
                                BigDecimal caloriesPerServing, boolean estimated, String visibility,
                                boolean deleted, int revision) {
    }

    /** {@code warnings}: cảnh báo không chặn lưu (kcal lệch công thức Atwater > 15%). */
    public record AdminFoodDetail(UUID id, String code, String name, String nameEn, String slug, String category,
                                  BigDecimal servingAmount, String servingUnit, BigDecimal gramsPerServing,
                                  BigDecimal caloriesPerServing, BigDecimal proteinGPerServing,
                                  BigDecimal carbsGPerServing, BigDecimal fatGPerServing, String dataSource,
                                  String sourceNote, boolean estimated, String visibility, boolean deleted,
                                  int revision, List<String> warnings) {
    }

    public record AdminFoodOptions(List<Option> categories, List<Option> regions,
                                   List<DataQuality> dataQualities, List<String> servingUnits) {
    }

    // ---------- Bài tập ----------

    public record MuscleGroupRef(
        @NotNull(message = "Vui lòng chọn nhóm cơ")
        UUID muscleGroupId,

        @NotNull(message = "Vui lòng chọn vai trò")
        @Pattern(regexp = "^(PRIMARY|SECONDARY)$", message = "Vai trò là PRIMARY hoặc SECONDARY")
        String role
    ) {
    }

    public record EquipmentRef(
        @NotNull(message = "Vui lòng chọn dụng cụ")
        UUID equipmentId,

        @NotNull(message = "Vui lòng chọn dụng cụ bắt buộc hay không")
        Boolean required
    ) {
    }

    /**
     * Theo API_specs Admin Exercise CRUD (+ {@code nameVi}, {@code movementPattern} mở rộng). Media gắn sau
     * theo owner ID (đợt media), nên request chưa có media; bản ghi cũ giữ nguyên media đang có.
     */
    public record ExerciseRequest(
        @NotBlank(message = "Vui lòng nhập tên bài")
        @Size(max = 180, message = "Tên bài tối đa 180 ký tự")
        String name,

        @Size(max = 200, message = "Tên tiếng Việt tối đa 200 ký tự")
        String nameVi,

        @Size(max = 200, message = "Slug tối đa 200 ký tự")
        @Pattern(regexp = SLUG, message = "Slug chỉ gồm chữ thường, số và dấu gạch ngang")
        String slug,

        @NotNull(message = "Vui lòng chọn độ khó")
        Difficulty difficulty,

        @Size(max = 4000, message = "Mô tả tối đa 4000 ký tự")
        String description,

        @Size(max = 50, message = "Tối đa 50 bước")
        List<String> instructionSteps,

        @Size(max = 50, message = "Tối đa 50 mục")
        List<String> commonMistakes,

        @Size(max = 50, message = "Tối đa 50 mục")
        List<String> safetyNotes,

        @NotNull(message = "Vui lòng chọn trạng thái hiển thị")
        @Pattern(regexp = VISIBILITY, message = "Trạng thái là PUBLIC hoặc HIDDEN")
        String visibility,

        @Size(max = 20, message = "Mẫu vận động tối đa 20 ký tự")
        String movementPattern,

        @Valid
        @Size(max = 30, message = "Tối đa 30 nhóm cơ")
        List<MuscleGroupRef> muscleGroups,

        @Valid
        @Size(max = 30, message = "Tối đa 30 dụng cụ")
        List<EquipmentRef> equipment,

        @Size(max = 2048, message = "Liên kết YouTube quá dài")
        String youtubeUrl,

        Integer revision
    ) {
        public ExerciseRequest {
            name = trim(name);
            nameVi = trimToNull(nameVi);
            slug = trimToNull(slug);
            description = description == null ? "" : description.strip();
            movementPattern = trimToNull(movementPattern);
            instructionSteps = cleanList(instructionSteps);
            commonMistakes = cleanList(commonMistakes);
            safetyNotes = cleanList(safetyNotes);
            muscleGroups = muscleGroups == null ? List.of() : muscleGroups;
            equipment = equipment == null ? List.of() : equipment;
        }
    }

    private static List<String> cleanList(List<String> items) {
        return items == null ? List.of()
            : items.stream().filter(i -> i != null && !i.isBlank()).map(String::strip).toList();
    }

    public record CatalogRef(UUID id, String code, String name) {
    }

    public record AdminExerciseItem(UUID id, String code, String name, String nameVi, String slug,
                                    Difficulty difficulty, String visibility, String movementPattern,
                                    List<CatalogRef> primaryMuscleGroups, boolean deleted, int revision) {
    }

    public record MuscleGroupLine(UUID muscleGroupId, String code, String name, String role) {
    }

    public record EquipmentLine(UUID equipmentId, String code, String name, boolean required) {
    }

    public record AdminExerciseDetail(UUID id, String code, String name, String nameVi, String slug,
                                      Difficulty difficulty, String description, List<String> instructionSteps,
                                      List<String> commonMistakes, List<String> safetyNotes, String visibility,
                                      String movementPattern, List<MuscleGroupLine> muscleGroups,
                                      List<EquipmentLine> equipment, boolean deleted, int revision, String youtubeUrl) {
    }

    // ---------- Người dùng ----------

    public record AdminUserItem(UUID id, String email, String fullName, UserRole role, UserStatus status,
                                Instant createdAt) {
    }

    public record UserStatusRequest(
        @NotNull(message = "Vui lòng chọn trạng thái")
        UserStatus status,

        @Size(max = 300, message = "Lý do tối đa 300 ký tự")
        String reason
    ) {
        public UserStatusRequest {
            reason = trimToNull(reason);
        }
    }
}
