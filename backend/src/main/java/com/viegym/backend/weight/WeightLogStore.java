package com.viegym.backend.weight;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Truy cập bảng {@code weight_logs} (database.md §5.3). Dùng chung cho WeightLogService và HealthProfileService
 * (log đầu tiên khi onboarding) để hai service không phụ thuộc vòng. Gọi trong giao dịch của service.
 */
@Component
public class WeightLogStore {
    private final JdbcTemplate jdbc;

    public WeightLogStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Row(UUID id, LocalDate loggedDate, BigDecimal weightKg, String note, Instant createdAt,
                      Instant updatedAt) {
    }

    public record Upserted(Row row, boolean created) {
    }

    /**
     * Natural-key upsert theo (user, loggedDate). Cùng payload thì không đổi gì (kể cả updated_at) để retry
     * là idempotent; {@code xmax = 0} chỉ đúng với dòng vừa INSERT.
     */
    public Upserted upsert(UUID userId, LocalDate loggedDate, BigDecimal weightKg, String note) {
        Map<String, Object> inserted = jdbc.queryForList("""
            INSERT INTO weight_logs (user_id, logged_date, weight_kg, note) VALUES (?, ?, ?, ?)
            ON CONFLICT (user_id, logged_date) DO UPDATE
                SET weight_kg = EXCLUDED.weight_kg, note = EXCLUDED.note, updated_at = now()
                WHERE weight_logs.weight_kg IS DISTINCT FROM EXCLUDED.weight_kg
                   OR weight_logs.note IS DISTINCT FROM EXCLUDED.note
            RETURNING (xmax = 0) AS inserted
            """, userId, loggedDate, weightKg, note).stream().findFirst().orElse(Map.of("inserted", false));
        Row row = find(userId, loggedDate).orElseThrow();
        return new Upserted(row, Boolean.TRUE.equals(inserted.get("inserted")));
    }

    public Optional<Row> find(UUID userId, LocalDate loggedDate) {
        return jdbc.query(SELECT + " WHERE user_id = ? AND logged_date = ?", WeightLogStore::row, userId, loggedDate)
            .stream().findFirst();
    }

    /** Bản ghi mới nhất theo (logged_date, updated_at) — nguồn của HealthProfile.currentWeightKg. */
    public Optional<Row> latest(UUID userId) {
        return jdbc.query(SELECT + " WHERE user_id = ? ORDER BY logged_date DESC, updated_at DESC LIMIT 1",
            WeightLogStore::row, userId).stream().findFirst();
    }

    /** Tăng dần theo ngày. */
    public List<Row> range(UUID userId, LocalDate from, LocalDate to) {
        return jdbc.query(SELECT + " WHERE user_id = ? AND logged_date BETWEEN ? AND ? ORDER BY logged_date",
            WeightLogStore::row, userId, from, to);
    }

    public long count(UUID userId, LocalDate from, LocalDate to) {
        return jdbc.queryForObject("""
            SELECT count(*) FROM weight_logs WHERE user_id = ?
              AND (?::date IS NULL OR logged_date >= ?::date) AND (?::date IS NULL OR logged_date <= ?::date)
            """, Long.class, userId, from, from, to, to);
    }

    public List<Row> page(UUID userId, LocalDate from, LocalDate to, boolean ascending, int limit, long offset) {
        return jdbc.query(SELECT + """
             WHERE user_id = ?
              AND (?::date IS NULL OR logged_date >= ?::date) AND (?::date IS NULL OR logged_date <= ?::date)
            ORDER BY logged_date %s LIMIT ? OFFSET ?
            """.formatted(ascending ? "ASC" : "DESC"), WeightLogStore::row, userId, from, from, to, to, limit, offset);
    }

    public boolean delete(UUID userId, LocalDate loggedDate) {
        return jdbc.update("DELETE FROM weight_logs WHERE user_id = ? AND logged_date = ?", userId, loggedDate) > 0;
    }

    private static final String SELECT =
        "SELECT id, logged_date, weight_kg, note, created_at, updated_at FROM weight_logs";

    private static Row row(ResultSet rs, int rowNum) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getObject("logged_date", LocalDate.class),
            rs.getBigDecimal("weight_kg"), rs.getString("note"), rs.getTimestamp("created_at").toInstant(),
            rs.getTimestamp("updated_at").toInstant());
    }
}
