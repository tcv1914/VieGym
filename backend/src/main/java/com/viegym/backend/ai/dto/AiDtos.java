package com.viegym.backend.ai.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.viegym.backend.ai.AiMode;
import com.viegym.backend.ai.entity.AiChatRequest;
import com.viegym.backend.ai.entity.AiMessage;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/** Request/response của /ai (docs/05 §12, docs/27). */
public final class AiDtos {
    private AiDtos() {
    }

    public record ConversationRef(UUID id, String title) {
    }

    public record MessageItem(UUID id, AiMessage.Role role, String content, Instant createdAt) {
        public static MessageItem of(AiMessage m) {
            return new MessageItem(m.getId(), m.getRole(), m.getContent(), m.getCreatedAt());
        }
    }

    /**
     * {@code mode}: chế độ thực tế của lượt hỏi (docs/54 D9) — khác chế độ lúc tạo hội thoại thì app hiện banner.
     * {@code correlationId}: id của request HTTP này (X-Correlation-Id).
     */
    public record ChatResult(UUID requestId, UUID clientRequestId, AiChatRequest.Status status,
                             ConversationRef conversation, MessageItem userMessage, MessageItem assistantMessage,
                             AiMode mode, String correlationId) {
    }

    /** POST /ai/conversations (API_specs.md §6). requestedMode mặc định PERSONALIZED (consent vẫn là cổng). */
    public record CreateConversationRequest(
        @Size(max = 1000, message = "Tiêu đề tối đa 150 ký tự")
        String title,
        AiMode requestedMode) {
    }

    /** POST /ai/conversations/{id}/messages. clientRequestId tùy chọn (gửi lặp cùng mã → cùng kết quả). */
    public record SendMessageRequest(
        UUID clientRequestId,

        @NotNull(message = "Vui lòng nhập câu hỏi")
        @Size(max = 10_000, message = "Câu hỏi tối đa 2.000 ký tự")
        String content) {
    }

    /** {@code requestedMode}: người dùng yêu cầu; {@code mode}: chế độ thực tế lúc này theo consent. */
    public record ConversationView(UUID id, String title, String status, AiMode requestedMode, AiMode mode,
                                   Instant lastMessageAt, Instant createdAt) {
    }

    public record ConversationItem(UUID id, String title, Instant lastMessageAt, Instant createdAt, AiMode requestedMode) {
    }

    /**
     * Tin nhắn trong lịch sử. {@code requestStatus}/{@code clientRequestId}/{@code errorCode} chỉ có ở
     * tin USER, để app hiện "Thử lại" cho câu hỏi FAILED (docs/05 §12).
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record HistoryItem(UUID id, AiMessage.Role role, String content, Instant createdAt,
                              AiChatRequest.Status requestStatus, UUID clientRequestId, String errorCode) {
    }
}
