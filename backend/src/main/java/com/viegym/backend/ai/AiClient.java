package com.viegym.backend.ai;

import java.util.List;
import java.util.UUID;

/** Cổng gọi ai-service (docs/05 §12 "Hợp đồng nội bộ", docs/44 §3). Test thay bằng bản giả. */
public interface AiClient {
    /** Số chiều vector nhúng (docs/44 §1); khớp cột kb_chunks.embedding. */
    int EMBEDDING_DIMENSIONS = 768;

    Reply chat(Call call);

    /** Nhúng một câu truy vấn (RETRIEVAL_QUERY), vector độ dài 1. Lỗi → {@link AiCallException}. */
    float[] embedQuery(String text);

    record HistoryMessage(String role, String content) {
    }

    /** Một đoạn tài liệu tham khảo gửi kèm lượt cuối; {@code ref} trùng số [n] trong câu trả lời. */
    record KnowledgeItem(int ref, String title, String source, String content) {
    }

    record Call(UUID requestId, String systemPrompt, AiContext context, List<HistoryMessage> history,
                String message, List<KnowledgeItem> knowledge) {
        public Call {
            knowledge = knowledge == null ? List.of() : List.copyOf(knowledge);
        }

        public Call(UUID requestId, String systemPrompt, AiContext context, List<HistoryMessage> history,
                    String message) {
            this(requestId, systemPrompt, context, history, message, List.of());
        }
    }

    record Reply(String content, String model, Integer promptTokens, Integer completionTokens) {
    }

    /** Lỗi đã làm sạch: chỉ mã, không kèm nội dung từ nhà cung cấp. */
    class AiCallException extends RuntimeException {
        public static final String TIMEOUT = "AI_TIMEOUT";
        public static final String UPSTREAM = "AI_UPSTREAM_ERROR";
        public static final String EMPTY = "AI_EMPTY_RESPONSE";

        private final String code;

        public AiCallException(String code) {
            super(code);
            this.code = code;
        }

        public String getCode() {
            return code;
        }
    }
}
