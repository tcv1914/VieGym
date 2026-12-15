package com.viegym.backend.workout;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Truy vấn đọc dùng chung trên log đã hoàn thành (chỉ hiệp completed). */
@Component
public class WorkoutHistoryQueries {
    private final NamedParameterJdbcTemplate jdbc;

    public WorkoutHistoryQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record SetPerformance(Integer reps, BigDecimal weightKg) {
    }

    public record LastPerformance(LocalDate date, List<SetPerformance> sets) {
        public BigDecimal maxWeightKg() {
            return sets.stream().map(SetPerformance::weightKg).filter(w -> w != null)
                .max(BigDecimal::compareTo).orElse(null);
        }
    }

    /** Lần gần nhất (theo completed_at) user có hiệp hoàn thành của từng bài; bài chưa tập không có khóa. */
    public Map<UUID, LastPerformance> lastPerformance(UUID userId, Collection<UUID> exerciseIds) {
        if (exerciseIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, LocalDate> dates = new HashMap<>();
        Map<UUID, List<SetPerformance>> sets = new LinkedHashMap<>();
        jdbc.query("""
            WITH last AS (
                SELECT DISTINCT ON (e.exercise_id) e.exercise_id, e.id AS log_exercise_id, l.workout_date
                FROM workout_exercise_logs e
                JOIN workout_logs l ON l.id = e.workout_log_id
                WHERE l.user_id = :userId AND e.exercise_id IN (:ids)
                  AND EXISTS (SELECT 1 FROM workout_set_logs s WHERE s.workout_exercise_log_id = e.id AND s.completed)
                ORDER BY e.exercise_id, l.completed_at DESC, l.id DESC
            )
            SELECT last.exercise_id, last.workout_date, s.reps, s.weight_kg
            FROM last JOIN workout_set_logs s ON s.workout_exercise_log_id = last.log_exercise_id AND s.completed
            ORDER BY last.exercise_id, s.set_number
            """, new MapSqlParameterSource("userId", userId).addValue("ids", exerciseIds), rs -> {
            UUID id = rs.getObject("exercise_id", UUID.class);
            dates.put(id, rs.getObject("workout_date", LocalDate.class));
            int reps = rs.getInt("reps");
            sets.computeIfAbsent(id, k -> new ArrayList<>()).add(new SetPerformance(rs.wasNull() ? null : reps,
                rs.getBigDecimal("weight_kg")));
        });
        Map<UUID, LastPerformance> result = new HashMap<>();
        sets.forEach((id, list) -> result.put(id, new LastPerformance(dates.get(id), list)));
        return result;
    }

    /** [scheduleId → logId]. */
    public Map<UUID, UUID> logIdsBySchedule(Collection<UUID> scheduleIds) {
        if (scheduleIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, UUID> result = new HashMap<>();
        jdbc.query("SELECT workout_schedule_id, id FROM workout_logs WHERE workout_schedule_id IN (:ids)",
            new MapSqlParameterSource("ids", scheduleIds), rs -> {
                result.put(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class));
            });
        return result;
    }
}
