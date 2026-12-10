package com.viegym.backend.ai.insight;

import com.viegym.backend.common.exception.ApiException;
import java.util.Map;
import org.springframework.http.HttpStatus;

/** Mã lỗi của docs/45 §4, §11.2. */
final class InsightErrors {
    static final String PROFILE_REQUIRED = "PROFILE_REQUIRED";
    static final String AI_RATE_LIMITED = "AI_RATE_LIMITED";
    static final String AI_UNAVAILABLE = "AI_UNAVAILABLE";
    static final String AI_DISABLED = "AI_DISABLED";
    static final String AI_INVALID_OUTPUT = "AI_INVALID_OUTPUT";

    private InsightErrors() {
    }

    static ApiException profileRequired() {
        return new ApiException(HttpStatus.CONFLICT, PROFILE_REQUIRED,
            "Vui lòng nhập hồ sơ sức khỏe trước khi dùng AI");
    }

    static ApiException disabled() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, AI_DISABLED, "AI Coach đang tạm tắt");
    }

    static ApiException rateLimited(int perDay, long retryAfterSeconds) {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, AI_RATE_LIMITED,
            "Bạn đã dùng hết " + perDay + " lượt AI hôm nay, hãy quay lại vào ngày mai", null,
            Map.of("retryAfterSeconds", Math.max(1, retryAfterSeconds)));
    }

    static ApiException refreshLimit() {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "AI_REFRESH_LIMIT",
            "Hôm nay bạn đã hết lượt đánh giá lại");
    }

    static ApiException suggestionLimit() {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "AI_SUGGESTION_LIMIT",
            "Hôm nay bạn đã hết lượt gợi ý");
    }

    static ApiException failure(String code) {
        if (AI_INVALID_OUTPUT.equals(code)) {
            return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, AI_INVALID_OUTPUT,
                "AI chưa tạo được kết quả hợp lệ, vui lòng thử lại sau");
        }
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, AI_UNAVAILABLE,
            "Dịch vụ AI tạm thời không dùng được, vui lòng thử lại sau");
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy gợi ý");
    }

    static ApiException userNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản");
    }

    static ApiException requestIdReused() {
        return new ApiException(HttpStatus.CONFLICT, "CLIENT_REQUEST_ID_REUSED",
            "Mã yêu cầu đã dùng cho một yêu cầu khác");
    }
}
