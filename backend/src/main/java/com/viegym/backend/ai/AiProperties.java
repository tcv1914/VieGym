package com.viegym.backend.ai;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * viegym.ai.* (docs/27 §5). {@code internalKey} chỉ đặt qua biến môi trường AI_INTERNAL_KEY,
 * khác hoàn toàn khóa JWT; trống → mọi câu hỏi FAILED / AI_UPSTREAM_ERROR (không gọi ai-service).
 */
@Validated
@ConfigurationProperties("viegym.ai")
public record AiProperties(
    /** false → 503 AI_DISABLED, không lưu câu hỏi, không gọi AI. */
    boolean enabled,
    @NotNull URI serviceUrl,
    String internalKey,
    @NotNull Duration connectTimeout,
    /** BR-AI04: timeout gọi AI 30 giây (tổng thời gian chờ ai-service). */
    @NotNull Duration timeout,
    /** false → bỏ mọi hạn mức lượt AI (phút/ngày, đánh giá lại, gợi ý). Env AI_LIMITS_ENABLED. */
    boolean limitsEnabled,
    @Min(1) int perMinute,
    @Min(1) int perDay,
    /** BR-AI03: tối đa 10 tin nhắn gần nhất của hội thoại. */
    @Min(0) int historySize,
    /** viegym.ai.rag.* (docs/44 §3.3). */
    @Valid @NotNull @DefaultValue Rag rag
) {
    /** Truy xuất tài liệu tham khảo; {@code topK} ≤ 8 theo hợp đồng /internal/chat (docs/44 §3.2). */
    public record Rag(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("5") @Min(1) @Max(8) int topK,
        @DefaultValue("20") @Min(1) @Max(200) int candidateK,
        /** Cosine similarity tối thiểu; hiệu chỉnh bằng tools/knowledge/eval_retrieval.py. */
        @DefaultValue("0.68") @DecimalMin("-1.0") @DecimalMax("1.0") double minSimilarity,
        /** true: dùng cả chunk DRAFT; false: chỉ REVIEWED. */
        @DefaultValue("true") boolean allowDraft,
        @DefaultValue("5s") @NotNull Duration embedTimeout
    ) {
        public static Rag defaults() {
            return new Rag(true, 5, 20, 0.68, true, Duration.ofSeconds(5));
        }
    }
}
