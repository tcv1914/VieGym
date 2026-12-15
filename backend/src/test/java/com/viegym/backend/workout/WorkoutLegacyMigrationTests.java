package com.viegym.backend.workout;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Chuyển dữ liệu cũ sang đợt 5 (V33, docs/53 D9): database riêng trong cùng container, migrate đến V32, chèn dữ liệu
 * dạng cũ (log theo lịch, log tự do, lịch SCHEDULED quá hạn, buổi đã archive), rồi migrate V33 và kiểm tra.
 */
class WorkoutLegacyMigrationTests extends WorkoutTestSupport {
    @Autowired
    PostgreSQLContainer container;

    @Test
    void legacyRowsAreMigrated() {
        String db = "legacy_" + UUID.randomUUID().toString().substring(0, 8);
        jdbc.execute("create database " + db);
        String url = container.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + db + "$1");
        DriverManagerDataSource ds = new DriverManagerDataSource(url, container.getUsername(), container.getPassword());
        try {
            Flyway.configure().dataSource(ds).target("32").load().migrate();
            JdbcTemplate old = new JdbcTemplate(ds);
            LocalDate today = LocalDate.now(ZONE);

            UUID user = old.queryForObject("""
                insert into users (email, password_hash, full_name, role, status, auth_provider, email_verified_at, timezone)
                values ('legacy@example.com', 'x', 'Cũ', 'USER', 'ACTIVE', 'LOCAL', now(), 'Asia/Ho_Chi_Minh')
                returning id
                """, UUID.class);
            UUID program = old.queryForObject("""
                insert into workout_programs (user_id, name, is_template, is_active) values (?, 'Giáo án cũ', false, true)
                returning id
                """, UUID.class, user);
            UUID day = old.queryForObject("""
                insert into workout_days (program_id, day_order, name) values (?, 1, 'Ngày 1') returning id
                """, UUID.class, program);
            UUID archivedDay = old.queryForObject("""
                insert into workout_days (program_id, day_order, name, archived_at) values (?, 2, 'Ngày cũ', now())
                returning id
                """, UUID.class, program);
            old.update("""
                insert into workout_exercises (workout_day_id, exercise_id, order_no, target_sets, target_reps, rest_seconds)
                values (?, ?::uuid, 1, 3, 10, 90)
                """, day, GOBLET_SQUAT);

            UUID done = schedule(old, user, day, today.minusDays(10), "COMPLETED");
            UUID overdue = schedule(old, user, day, today.minusDays(3), "SCHEDULED");
            UUID future = schedule(old, user, day, today.plusDays(3), "SCHEDULED");
            UUID onArchived = schedule(old, user, archivedDay, today.minusDays(20), "COMPLETED");

            UUID firstLog = log(old, user, onArchived, today.minusDays(20), null, new int[][] {{1, 5, 15}});
            UUID mainLog = log(old, user, done, today.minusDays(10), null, new int[][] {{1, 10, 20}, {2, 8, 30}});
            UUID freeLog = log(old, user, null, today.minusDays(5), UUID.randomUUID(), new int[][] {{1, 12, 20}});

            Flyway.configure().dataSource(ds).load().migrate();
            JdbcTemplate db2 = new JdbcTemplate(ds);

            assertThat(db2.queryForObject("select status from workout_programs where id = ?", String.class, program))
                .isEqualTo("ACTIVE");
            assertThat(status(db2, done)).isEqualTo("COMPLETED");
            assertThat(status(db2, overdue)).isEqualTo("MISSED");
            assertThat(status(db2, future)).isEqualTo("PLANNED");
            assertThat(db2.queryForObject("select title from workout_schedules where id = ?", String.class, future))
                .isEqualTo("Ngày 1");
            // Buổi đã archive: lịch terminal giữ title, FK về null, buổi bị xóa.
            Map<String, Object> archived = db2.queryForMap(
                "select title, workout_day_id from workout_schedules where id = ?", onArchived);
            assertThat(archived.get("title")).isEqualTo("Ngày cũ");
            assertThat(archived.get("workout_day_id")).isNull();
            assertThat(db2.queryForObject("select count(*) from workout_days where id = ?", Integer.class, archivedDay))
                .isZero();

            // Log tự do → lịch COMPLETED cùng id log, không gắn giáo án.
            Map<String, Object> free = db2.queryForMap(
                "select status, workout_program_id, scheduled_date from workout_schedules where id = ?", freeLog);
            assertThat(free.get("status")).isEqualTo("COMPLETED");
            assertThat(free.get("workout_program_id")).isNull();
            assertThat(db2.queryForObject("select workout_schedule_id from workout_logs where id = ?", UUID.class,
                freeLog)).isEqualTo(freeLog);

            // Mỗi log một session COMPLETED cùng id; volume và thời lượng được tính lại.
            for (UUID logId : List.of(firstLog, mainLog, freeLog)) {
                assertThat(db2.queryForObject("""
                    select s.status from workout_sessions s join workout_logs l on l.workout_session_id = s.id
                    where l.id = ? and s.id = l.id
                    """, String.class, logId)).isEqualTo("COMPLETED");
            }
            Map<String, Object> main = db2.queryForMap(
                "select total_volume_kg, duration_seconds from workout_logs where id = ?", mainLog);
            assertThat((BigDecimal) main.get("total_volume_kg")).isEqualByComparingTo("440");
            assertThat(((Number) main.get("duration_seconds")).intValue()).isEqualTo(3600);

            // PR: lớn nhất mọi thời điểm; sự kiện chỉ khi lớn hơn hẳn mức trước.
            Map<String, BigDecimal> records = new java.util.HashMap<>();
            db2.query("select record_type, value from personal_records where user_id = ? and exercise_id = ?::uuid",
                rs -> {
                    records.put(rs.getString(1), rs.getBigDecimal(2));
                }, user, GOBLET_SQUAT);
            assertThat(records.get("MAX_WEIGHT")).isEqualByComparingTo("30");
            assertThat(records.get("MAX_REPS")).isEqualByComparingTo("12");
            assertThat(records.get("MAX_VOLUME")).isEqualByComparingTo("240");
            assertThat(db2.queryForObject("select workout_log_id from personal_records where user_id = ? "
                + "and record_type = 'MAX_VOLUME'", UUID.class, user)).isEqualTo(mainLog);
            assertThat(db2.queryForObject("select count(*) from personal_record_events where user_id = ?",
                Integer.class, user)).isEqualTo(7);
            assertThat(db2.queryForObject("select count(*) from personal_record_events where workout_log_id = ? "
                + "and previous_value is null", Integer.class, firstLog)).isEqualTo(3);
            assertThat(db2.queryForObject("select previous_value from personal_record_events where workout_log_id = ?",
                BigDecimal.class, freeLog)).isEqualByComparingTo("10");
        } finally {
            jdbc.execute("drop database if exists " + db + " with (force)");
        }
    }

    private static String status(JdbcTemplate db, UUID schedule) {
        return db.queryForObject("select status from workout_schedules where id = ?", String.class, schedule);
    }

    private static UUID schedule(JdbcTemplate db, UUID user, UUID day, LocalDate date, String status) {
        return db.queryForObject("""
            insert into workout_schedules (user_id, workout_day_id, scheduled_date, status) values (?, ?, ?, ?)
            returning id
            """, UUID.class, user, day, date, status);
    }

    private static UUID log(JdbcTemplate db, UUID user, UUID schedule, LocalDate date, UUID requestId, int[][] sets) {
        UUID log = db.queryForObject("""
            insert into workout_logs (user_id, schedule_id, workout_date, workout_name_snapshot, program_name_snapshot,
                                      started_at, ended_at, client_request_id)
            values (?, ?, ?, 'Buổi cũ', 'Giáo án cũ', ?::date + time '07:00', ?::date + time '08:00', ?)
            returning id
            """, UUID.class, user, schedule, date, date, date, requestId);
        UUID exercise = db.queryForObject("""
            insert into workout_log_exercises (workout_log_id, exercise_id, exercise_name_snapshot, order_no)
            values (?, ?::uuid, 'Goblet squat', 1) returning id
            """, UUID.class, log, GOBLET_SQUAT);
        for (int[] s : sets) {
            db.update("insert into workout_set_logs (log_exercise_id, set_no, reps, weight_kg) values (?, ?, ?, ?)",
                exercise, s[0], s[1], s[2]);
        }
        return log;
    }
}
