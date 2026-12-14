package com.viegym.backend.ai.insight;

import com.viegym.backend.ai.AiProperties;
import com.viegym.backend.ai.repository.AiChatRequestRepository;
import com.viegym.backend.auth.entity.User;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.stereotype.Component;

/**
 * Hạn mức AI hằng ngày chung với chat (docs/45 §6): câu hỏi chat mới + mọi lần gọi AI của đánh giá/gợi ý
 * (kể cả gọi lại do AI trả sai) trong ngày theo múi giờ user, tối đa {@code viegym.ai.per-day}.
 */
@Component
public class AiQuota {
    private final AiProperties properties;
    private final AiChatRequestRepository chatRequests;

    public AiQuota(AiProperties properties, AiChatRequestRepository chatRequests) {
        this.properties = properties;
        this.chatRequests = chatRequests;
    }

    public int remaining(User user, Instant now) {
        if (!properties.limitsEnabled()) {
            return Integer.MAX_VALUE;
        }
        Instant dayStart = dayStart(user, now);
        long used = chatRequests.countByUserIdAndCreatedAtGreaterThanEqual(user.getId(), dayStart)
            + chatRequests.insightCallsSince(user.getId(), dayStart);
        return (int) Math.max(0, properties.perDay() - used);
    }

    /** Còn ≥ 1 lượt, nếu không → 429 AI_RATE_LIMITED. Trả số lượt còn lại. */
    public int require(User user, Instant now) {
        int left = remaining(user, now);
        if (left <= 0) {
            ZoneId zone = ZoneId.of(user.getTimezone());
            Instant next = LocalDate.ofInstant(now, zone).plusDays(1).atStartOfDay(zone).toInstant();
            throw InsightErrors.rateLimited(properties.perDay(), Duration.between(now, next).toSeconds() + 1);
        }
        return left;
    }

    private static Instant dayStart(User user, Instant now) {
        ZoneId zone = ZoneId.of(user.getTimezone());
        return LocalDate.ofInstant(now, zone).atStartOfDay(zone).toInstant();
    }
}
