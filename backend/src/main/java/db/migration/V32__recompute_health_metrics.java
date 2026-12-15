package db.migration;

import com.viegym.backend.health.HealthCalculator;
import com.viegym.backend.health.entity.ActivityLevel;
import com.viegym.backend.health.entity.CalculationSex;
import com.viegym.backend.health.entity.FitnessGoal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * Đợt 4A (docs/52 §5): tính lại BMI/BMR/TDEE/trạng thái của mọi health profile hiện có và tạo NutritionTarget
 * (khi COMPLETE) bằng chính {@link HealthCalculator} của ứng dụng — không chép công thức sang SQL. Tuổi tính tại
 * hôm nay theo timezone của user lúc chạy migration. Chạy trong giao dịch của Flyway: lỗi ở bất kỳ dòng nào thì
 * cả V32 rollback. Cuối cùng mới SET NOT NULL các cột metric.
 */
public class V32__recompute_health_metrics extends BaseJavaMigration {
    private record Row(UUID id, UUID userId, String timezone, LocalDate dateOfBirth, CalculationSex sex,
                       java.math.BigDecimal heightCm, java.math.BigDecimal weightKg, ActivityLevel activity,
                       FitnessGoal goal) {
    }

    @Override
    public void migrate(Context context) throws Exception {
        Connection c = context.getConnection();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        List<Row> rows = new ArrayList<>();
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("""
                SELECT p.id, p.user_id, u.timezone, p.date_of_birth, p.calculation_sex, p.height_cm,
                       p.current_weight_kg, p.activity_level, p.fitness_goal
                FROM health_profiles p JOIN users u ON u.id = p.user_id
                """)) {
            while (rs.next()) {
                rows.add(new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                    rs.getObject(4, LocalDate.class), CalculationSex.valueOf(rs.getString(5)), rs.getBigDecimal(6),
                    rs.getBigDecimal(7), ActivityLevel.valueOf(rs.getString(8)), FitnessGoal.valueOf(rs.getString(9))));
            }
        }

        try (PreparedStatement update = c.prepareStatement("""
                UPDATE health_profiles SET bmi = ?, bmr_kcal = ?, tdee_kcal = ?, calculation_status = ?,
                    incomplete_reason = ?, calculation_version = ?, calculated_at = ?
                WHERE id = ?
                """);
             PreparedStatement insert = c.prepareStatement("""
                INSERT INTO nutrition_targets (user_id, health_profile_id, calories_kcal, protein_g, carbs_g, fat_g,
                    calculation_version, effective_from)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            OffsetDateTime ts = now.atOffset(ZoneOffset.UTC);
            for (Row r : rows) {
                LocalDate today = LocalDate.now(ZoneId.of(r.timezone()));
                int age = HealthCalculator.ageOn(r.dateOfBirth(), today);
                HealthCalculator.Result res = HealthCalculator.calculate(new HealthCalculator.Input(r.sex(), age,
                    r.heightCm(), r.weightKg(), r.activity(), r.goal()));
                update.setBigDecimal(1, res.bmi());
                update.setBigDecimal(2, res.bmrKcal());
                update.setBigDecimal(3, res.tdeeKcal());
                update.setString(4, res.status().name());
                update.setString(5, res.incompleteReason() == null ? null : res.incompleteReason().name());
                update.setString(6, HealthCalculator.CALCULATION_VERSION);
                update.setObject(7, ts);
                update.setObject(8, r.id());
                update.executeUpdate();
                if (res.complete()) {
                    insert.setObject(1, r.userId());
                    insert.setObject(2, r.id());
                    insert.setBigDecimal(3, res.target().caloriesKcal());
                    insert.setBigDecimal(4, res.target().proteinG());
                    insert.setBigDecimal(5, res.target().carbsG());
                    insert.setBigDecimal(6, res.target().fatG());
                    insert.setString(7, HealthCalculator.CALCULATION_VERSION);
                    insert.setObject(8, ts);
                    insert.executeUpdate();
                }
            }
        }

        try (Statement st = c.createStatement()) {
            st.execute("""
                ALTER TABLE health_profiles
                    ALTER COLUMN bmi SET NOT NULL,
                    ALTER COLUMN calculation_status SET NOT NULL,
                    ALTER COLUMN calculation_version SET NOT NULL,
                    ALTER COLUMN calculated_at SET NOT NULL
                """);
        }
    }
}
