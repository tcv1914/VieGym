package com.viegym.backend.ai.insight;

import com.viegym.backend.ai.AiClient;
import com.viegym.backend.ai.AiClient.AiCallException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Gọi /internal/generate rồi kiểm kết quả (docs/45 §5): sai → gọi lại 1 lần kèm lý do, vẫn sai → AI_INVALID_OUTPUT.
 * Gọi <b>ngoài</b> giao dịch DB (BR-AI05). Đếm số lần AI đã phản hồi để tính hạn mức; lỗi kết nối/timeout không tính.
 */
@Component
public class StructuredGenerator {
    static final int MAX_CALLS = 2;
    private static final int MAX_REASONS = 10;

    private final AiClient aiClient;

    public StructuredGenerator(AiClient aiClient) {
        this.aiClient = aiClient;
    }

    /** Kiểm nội dung; ghi lý do sai vào {@code errors} (tiếng Việt, gửi lại cho AI). */
    @FunctionalInterface
    public interface Validator<T> {
        T validate(JsonNode content, List<String> errors);
    }

    public record Result<T>(T value, String model, Integer promptTokens, Integer completionTokens, int calls) {
    }

    /** {@code code}: AI_INVALID_OUTPUT hoặc AI_UNAVAILABLE; {@code calls}: số lần AI đã phản hồi (tính hạn mức). */
    public static class Failed extends RuntimeException {
        private final String code;
        private final int calls;

        Failed(String code, int calls) {
            super(code);
            this.code = code;
            this.calls = calls;
        }

        public String getCode() {
            return code;
        }

        public int getCalls() {
            return calls;
        }
    }

    /** {@code maxCalls}: tối đa số lần gọi (≤ 2, giới hạn thêm bởi lượt AI còn lại trong ngày). */
    public <T> Result<T> generate(String systemPrompt, Object context, String task, Map<String, Object> schema,
                                  Validator<T> validator, int maxCalls) {
        int limit = Math.max(1, Math.min(MAX_CALLS, maxCalls));
        int calls = 0;
        Integer promptTokens = null;
        Integer completionTokens = null;
        String currentTask = task;
        for (int attempt = 1; attempt <= limit; attempt++) {
            List<String> errors = new ArrayList<>();
            AiClient.GenerateReply reply;
            try {
                reply = aiClient.generate(new AiClient.GenerateCall(UUID.randomUUID(), systemPrompt, context,
                    currentTask, schema));
            } catch (AiCallException e) {
                if (!AiCallException.INVALID_JSON.equals(e.getCode())) {
                    throw new Failed(InsightErrors.AI_UNAVAILABLE, calls);
                }
                calls++;
                errors.add("Kết quả không phải một JSON object hợp lệ theo schema");
                currentTask = retryTask(task, errors);
                continue;
            } catch (RuntimeException e) {
                throw new Failed(InsightErrors.AI_UNAVAILABLE, calls);
            }
            calls++;
            promptTokens = add(promptTokens, reply.promptTokens());
            completionTokens = add(completionTokens, reply.completionTokens());
            T value;
            try {
                value = validator.validate(reply.content(), errors);
            } catch (RuntimeException e) {
                value = null;
                errors.add("Kết quả không đúng cấu trúc yêu cầu");
            }
            if (value != null && errors.isEmpty()) {
                return new Result<>(value, reply.model(), promptTokens, completionTokens, calls);
            }
            currentTask = retryTask(task, errors);
        }
        throw new Failed(InsightErrors.AI_INVALID_OUTPUT, calls);
    }

    static String retryTask(String task, List<String> errors) {
        StringBuilder sb = new StringBuilder(task).append("\n\nKết quả lần trước KHÔNG hợp lệ vì:");
        errors.stream().limit(MAX_REASONS).forEach(e -> sb.append("\n- ").append(e));
        if (errors.size() > MAX_REASONS) {
            sb.append("\n- ... và ").append(errors.size() - MAX_REASONS).append(" lỗi khác");
        }
        sb.append("\nHãy tạo lại toàn bộ kết quả, sửa đúng các lỗi trên và tuân thủ mọi ràng buộc.");
        String result = sb.toString();
        return result.length() <= 4000 ? result : result.substring(0, 4000);
    }

    private static Integer add(Integer a, Integer b) {
        if (a == null) {
            return b;
        }
        return b == null ? a : a + b;
    }
}
