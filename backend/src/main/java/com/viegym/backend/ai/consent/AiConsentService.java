package com.viegym.backend.ai.consent;

import com.viegym.backend.ai.consent.AiConsentSetting.Mode;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * docs/54 D8–D9, API_specs.md §6. Consent đọc thẳng từ DB mỗi lần (không cache) nên revoke có hiệu lực
 * ngay request kế tiếp. Không có dòng setting (tài khoản cũ/mới) = DISABLED.
 */
@Service
public class AiConsentService {
    /** Version nội dung consent hiện hành; ENABLED với version khác (cũ) coi như chưa đồng ý. */
    public static final String CURRENT_VERSION = "v1.0";
    public static final Set<String> SOURCES = Set.of("ONBOARDING", "SETTINGS", "AI_COACH");

    public record ConsentView(Mode mode, String consentVersion, Instant acceptedAt, Instant updatedAt) {
        static ConsentView of(AiConsentSetting s) {
            return new ConsentView(s.getMode(), s.getConsentVersion(), s.getAcceptedAt(), s.getUpdatedAt());
        }
    }

    public record UpdateRequest(String mode, String consentVersion, String source) {
    }

    private final AiConsentSettingRepository settingRepository;
    private final AiConsentHistoryRepository historyRepository;
    private final UserRepository userRepository;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public AiConsentService(AiConsentSettingRepository settingRepository, AiConsentHistoryRepository historyRepository,
                            UserRepository userRepository, JdbcTemplate jdbc, Clock clock) {
        this.settingRepository = settingRepository;
        this.historyRepository = historyRepository;
        this.userRepository = userRepository;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /**
     * Cổng duy nhất trước mọi lần đọc dữ liệu cá nhân cho AI. Chỉ đọc bảng consent, không đọc gì khác
     * của user. True khi ENABLED với version hiện hành.
     */
    public boolean personalizationAllowed(UUID userId) {
        List<Boolean> rows = jdbc.queryForList(
            "SELECT mode = 'ENABLED' AND consent_version = ? FROM ai_consent_settings WHERE user_id = ?",
            Boolean.class, CURRENT_VERSION, userId);
        return !rows.isEmpty() && Boolean.TRUE.equals(rows.get(0));
    }

    /** Endpoint dữ liệu cá nhân hóa (insight, gợi ý): consent tắt → 403 AI_CONSENT_REQUIRED, không đọc dữ liệu. */
    public void requirePersonalization(UUID userId) {
        if (!personalizationAllowed(userId)) {
            throw consentRequired();
        }
    }

    public static ApiException consentRequired() {
        return new ApiException(HttpStatus.FORBIDDEN, "AI_CONSENT_REQUIRED",
            "Bạn cần bật chia sẻ dữ liệu cho AI Coach để xem nội dung cá nhân hóa", null,
            Map.of("consentVersion", CURRENT_VERSION));
    }

    /** Tạo lười dòng DISABLED (không ghi history: chưa có thay đổi nào của người dùng). */
    @Transactional
    public ConsentView get(UUID userId) {
        return ConsentView.of(ensure(userId));
    }

    @Transactional
    public ConsentView update(UUID userId, UpdateRequest request) {
        Mode mode = parseMode(request.mode());
        if (request.consentVersion() == null || request.consentVersion().isBlank()) {
            throw ApiException.validation("consentVersion", "Thiếu phiên bản nội dung đồng ý");
        }
        String source = request.source() == null ? null : request.source().strip().toUpperCase();
        if (source == null || !SOURCES.contains(source)) {
            throw ApiException.validation("source", "Nguồn chỉ nhận ONBOARDING, SETTINGS hoặc AI_COACH");
        }
        // Bật phải đúng version đang hiển thị; tắt (revoke) luôn được chấp nhận để không bao giờ kẹt ở ENABLED.
        if (mode == Mode.ENABLED && !CURRENT_VERSION.equals(request.consentVersion())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "CONSENT_VERSION_MISMATCH",
                "Nội dung đồng ý đã thay đổi, vui lòng xem lại", null, Map.of("consentVersion", CURRENT_VERSION));
        }
        userRepository.findForUpdate(userId).orElseThrow(
            () -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản"));
        AiConsentSetting setting = ensure(userId);
        Mode previous = setting.getMode();
        if (previous == mode && CURRENT_VERSION.equals(setting.getConsentVersion())) {
            return ConsentView.of(setting);
        }
        Instant now = now();
        setting.change(mode, CURRENT_VERSION, now);
        historyRepository.save(new AiConsentHistory(userId, previous, mode, request.consentVersion(), source, now));
        settingRepository.flush();
        return ConsentView.of(setting);
    }

    private AiConsentSetting ensure(UUID userId) {
        jdbc.update("""
            INSERT INTO ai_consent_settings (user_id, mode, consent_version, created_at, updated_at)
            SELECT id, 'DISABLED', ?, ?, ? FROM users WHERE id = ?
            ON CONFLICT (user_id) DO NOTHING
            """, CURRENT_VERSION, java.sql.Timestamp.from(now()), java.sql.Timestamp.from(now()), userId);
        return settingRepository.findByUserId(userId).orElseThrow(
            () -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản"));
    }

    private static Mode parseMode(String raw) {
        if (raw != null) {
            for (Mode m : Mode.values()) {
                if (m.name().equals(raw.strip().toUpperCase())) {
                    return m;
                }
            }
        }
        throw ApiException.validation("mode", "Chế độ chỉ nhận ENABLED hoặc DISABLED");
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
