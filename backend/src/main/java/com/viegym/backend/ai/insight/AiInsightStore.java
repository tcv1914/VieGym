package com.viegym.backend.ai.insight;

import com.viegym.backend.ai.insight.InsightDtos.Domain;
import com.viegym.backend.ai.insight.InsightDtos.Kind;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Bảng ai_insights (V18, docs/45 §7). JSON lưu dạng jsonb; đọc/ghi qua JDBC cho đơn giản. */
@Repository
public class AiInsightStore {
    public static final String SUCCEEDED = "SUCCEEDED";
    public static final String FAILED = "FAILED";

    private static final String COLUMNS = """
        id, user_id, domain, insight_date, kind, request_json::text AS request_json, result_json::text AS result_json,
        status, error_code, ai_call_count, applied_at, client_request_id, created_at
        """;

    public record Row(UUID id, UUID userId, Domain domain, LocalDate insightDate, Kind kind, String requestJson,
                      String resultJson, String status, String errorCode, int aiCallCount, Instant appliedAt,
                      UUID clientRequestId, Instant createdAt) {
        public boolean succeeded() {
            return SUCCEEDED.equals(status);
        }
    }

    /** Dữ liệu một dòng mới; {@code id} do backend sinh để gợi ý trả về đúng id đã lưu. */
    public record NewRow(UUID id, UUID userId, Domain domain, LocalDate insightDate, Kind kind, String requestJson,
                         String resultJson, String status, String errorCode, int aiCallCount, UUID clientRequestId,
                         String model, Integer promptTokens, Integer completionTokens, Instant createdAt) {
    }

    private final JdbcTemplate jdbc;

    public AiInsightStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(NewRow r) {
        jdbc.update("""
            INSERT INTO ai_insights (id, user_id, domain, insight_date, kind, request_json, result_json, status,
                                     error_code, ai_call_count, client_request_id, model, prompt_tokens,
                                     completion_tokens, created_at)
            VALUES (?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?, ?, ?, ?, ?, ?)
            """, r.id(), r.userId(), r.domain().name(), r.insightDate(), r.kind().name(), r.requestJson(),
            r.resultJson(), r.status(), r.errorCode(), (short) r.aiCallCount(), r.clientRequestId(),
            truncate(r.model(), 100), r.promptTokens(), r.completionTokens(), Timestamp.from(r.createdAt()));
    }

    /** Các dòng của một ngày/domain/loại, cũ trước. */
    public List<Row> forDay(UUID userId, Domain domain, LocalDate date, Kind kind) {
        return jdbc.query("SELECT " + COLUMNS + """
             FROM ai_insights WHERE user_id = ? AND domain = ? AND insight_date = ? AND kind = ?
             ORDER BY created_at, id
            """, AiInsightStore::row, userId, domain.name(), date, kind.name());
    }

    public Optional<Row> byClientRequest(UUID userId, UUID clientRequestId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM ai_insights WHERE user_id = ? AND client_request_id = ?",
            AiInsightStore::row, userId, clientRequestId).stream().findFirst();
    }

    /** Khóa dòng để áp dụng gợi ý đúng một lần; của user khác → rỗng (404). */
    public Optional<Row> findOwnedForUpdate(UUID id, UUID userId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM ai_insights WHERE id = ? AND user_id = ? FOR UPDATE",
            AiInsightStore::row, id, userId).stream().findFirst();
    }

    public void markApplied(UUID id, Instant now) {
        jdbc.update("UPDATE ai_insights SET applied_at = ? WHERE id = ?", Timestamp.from(now), id);
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        Timestamp applied = rs.getTimestamp("applied_at");
        return new Row(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
            Domain.valueOf(rs.getString("domain")), rs.getObject("insight_date", LocalDate.class),
            Kind.valueOf(rs.getString("kind")), rs.getString("request_json"), rs.getString("result_json"),
            rs.getString("status"), rs.getString("error_code"), rs.getInt("ai_call_count"),
            applied == null ? null : applied.toInstant(), rs.getObject("client_request_id", UUID.class),
            rs.getTimestamp("created_at").toInstant());
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
