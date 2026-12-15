package com.viegym.backend.ai;

import com.viegym.backend.ai.consent.AiConsentService;
import com.viegym.backend.common.security.AuthenticatedUser;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
public class DailyRecommendationController {
    private final JdbcTemplate jdbc;
    private final AiConsentService consent;
    private final Clock clock;

    public DailyRecommendationController(JdbcTemplate jdbc, AiConsentService consent, Clock clock) {
        this.jdbc = jdbc;
        this.consent = consent;
        this.clock = clock;
    }

    @GetMapping("/api/v1/ai/recommendations/daily")
    public Map<String,Object> daily(@AuthenticationPrincipal AuthenticatedUser user,
                                    @RequestParam(required=false) LocalDate date) {
        var uid = user.userId();
        boolean enabled = consent.personalizationAllowed(uid);
        if (date == null) {
            String zone = jdbc.queryForObject("SELECT timezone FROM users WHERE id=?",String.class,uid);
            date = LocalDate.now(clock.withZone(ZoneId.of(zone)));
        }
        var items = enabled ? jdbc.queryForList("""
            SELECT DISTINCT ON (domain) id,domain AS type,
              CASE domain WHEN 'TRAINING' THEN 'Tập luyện' WHEN 'NUTRITION' THEN 'Dinh dưỡng'
              ELSE 'Sức khỏe' END AS title, result_json->>'summary' AS content,
              'MEDIUM' AS priority,'PENDING' AS status,'NORMAL' AS "safetyLevel"
            FROM ai_insights WHERE user_id=? AND insight_date=? AND status='SUCCEEDED'
              AND kind='EVALUATION' AND result_json->>'summary' IS NOT NULL
            ORDER BY domain,created_at DESC
            """,uid,date) : List.of();
        return Map.of("date",date,"personalizationEnabled",enabled,"recommendations",items);
    }
}
