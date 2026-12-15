package com.viegym.backend.health;

import static org.assertj.core.api.Assertions.assertThat;

import com.viegym.backend.TestcontainersConfiguration;
import com.zaxxer.hikari.HikariDataSource;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * V31 + V32 (docs/52 D2, §5) trên dữ liệu kiểu cũ: migrate một database riêng tới V30, chèn hồ sơ/target/cân
 * nặng theo schema cũ, rồi migrate tiếp và kiểm dữ liệu sau chuyển đổi.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class HealthMigrationIntegrationTests {
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    @Autowired
    DataSource dataSource;

    @Test
    void oldHealthDataIsMappedAndRecalculated() {
        HikariDataSource hikari = (HikariDataSource) dataSource;
        String db = "mig_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        new JdbcTemplate(dataSource).execute("CREATE DATABASE " + db);
        String url = hikari.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + db + "$1");
        DriverManagerDataSource target = new DriverManagerDataSource(url, hikari.getUsername(), hikari.getPassword());
        JdbcTemplate jdbc = new JdbcTemplate(target);

        Flyway.configure().dataSource(target).locations("classpath:db/migration").target("30").load().migrate();

        LocalDate today = LocalDate.now(VN);
        UUID male = user(jdbc, "m@example.com", "Anh Nam");
        UUID female = user(jdbc, "f@example.com", "Chị Nữ");
        jdbc.update("""
            insert into health_profiles (user_id, sex, date_of_birth, height_cm, weight_kg, activity_level, goal)
            values (?, 'MALE', ?, 170, 65, 'MODERATE', 'MAINTAIN')
            """, male, today.minusYears(30));
        jdbc.update("""
            insert into health_profiles (user_id, sex, date_of_birth, height_cm, weight_kg, activity_level, goal)
            values (?, 'FEMALE', ?, 160, 45, 'SEDENTARY', 'LOSE_WEIGHT')
            """, female, today.minusYears(25));
        for (UUID u : new UUID[] {male, female}) {
            jdbc.update("""
                insert into nutrition_targets (user_id, bmi, bmr_kcal, tdee_kcal, target_kcal, protein_g, carbs_g, fat_g,
                    kcal_floor_applied, formula_version, calculated_at)
                values (?, 22.5, 1500, 2300, 2300, 100, 250, 60, false, 'MSJ-v1', now())
                """, u);
        }
        jdbc.update("insert into weight_logs (user_id, log_date, weight_kg) values (?, ?, 66.5)", male,
            today.minusDays(3));

        Flyway.configure().dataSource(target).locations("classpath:db/migration").load().migrate();

        Map<String, Object> m = jdbc.queryForMap("select * from health_profiles where user_id = ?", male);
        assertThat(m.get("gender")).isEqualTo("MALE");
        assertThat(m.get("calculation_sex")).isEqualTo("MALE");
        assertThat(m.get("training_experience")).isEqualTo("BEGINNER");
        assertThat(m.get("fitness_goal")).isEqualTo("MAINTAIN_WEIGHT");
        assertThat(m.get("target_weight_kg")).isNull();
        // Profile giữ cân nặng của hồ sơ (65), không tự lấy weight log cũ (66.5).
        assertThat((BigDecimal) m.get("current_weight_kg")).isEqualByComparingTo("65");
        // 30 tuổi: BMI 65 / 2.89 = 22.49; BMR 650 + 1062.5 − 150 + 5 = 1567.5; TDEE × 1.55 = 2429.625.
        assertThat((BigDecimal) m.get("bmi")).isEqualByComparingTo("22.49");
        assertThat((BigDecimal) m.get("bmr_kcal")).isEqualByComparingTo("1567.50");
        assertThat((BigDecimal) m.get("tdee_kcal")).isEqualByComparingTo("2429.63");
        assertThat(m.get("calculation_status")).isEqualTo("COMPLETE");
        assertThat(m.get("incomplete_reason")).isNull();
        assertThat(m.get("calculation_version")).isEqualTo("health-v1");
        assertThat(m.get("calculated_at")).isNotNull();

        // MAINTAIN: protein 65 × 1.4 = 91; fat 607.40625 / 9 = 67.49; carbs (2429.625 − 364 − 607.40625) / 4 = 364.55.
        Map<String, Object> t = jdbc.queryForMap("select * from nutrition_targets where user_id = ?", male);
        assertThat(t.get("health_profile_id")).isEqualTo(m.get("id"));
        assertThat((BigDecimal) t.get("calories_kcal")).isEqualByComparingTo("2429.63");
        assertThat((BigDecimal) t.get("protein_g")).isEqualByComparingTo("91.00");
        assertThat((BigDecimal) t.get("fat_g")).isEqualByComparingTo("67.49");
        assertThat((BigDecimal) t.get("carbs_g")).isEqualByComparingTo("364.55");
        assertThat(t.get("calculation_version")).isEqualTo("health-v1");

        // Nữ 25 tuổi, SEDENTARY, LOSE_WEIGHT: 1164 × 1.2 − 400 = 996.8 < 1200 → INCOMPLETE, không còn target.
        Map<String, Object> f = jdbc.queryForMap("select * from health_profiles where user_id = ?", female);
        assertThat(f.get("calculation_status")).isEqualTo("INCOMPLETE");
        assertThat(f.get("incomplete_reason")).isEqualTo("CALORIES_BELOW_SAFETY_THRESHOLD");
        assertThat((BigDecimal) f.get("bmr_kcal")).isEqualByComparingTo("1164");
        assertThat(jdbc.queryForObject("select count(*) from nutrition_targets where user_id = ?", Integer.class,
            female)).isZero();

        assertThat(jdbc.queryForObject("select weight_kg from weight_logs where user_id = ? and logged_date = ?",
            BigDecimal.class, male, today.minusDays(3))).isEqualByComparingTo("66.5");
        assertThat(jdbc.queryForMap("select display_name, timezone, locale from user_profiles where user_id = ?", male))
            .containsEntry("display_name", "Anh Nam").containsEntry("timezone", "Asia/Ho_Chi_Minh")
            .containsEntry("locale", "vi-VN");
    }

    private static UUID user(JdbcTemplate jdbc, String email, String name) {
        return jdbc.queryForObject("""
            insert into users (email, password_hash, full_name, role, status, auth_provider, email_verified_at)
            values (?, 'x', ?, 'USER', 'ACTIVE', 'LOCAL', now()) returning id
            """, UUID.class, email, name);
    }
}
