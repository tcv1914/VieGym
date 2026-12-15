package com.viegym.backend.user;

import com.viegym.backend.auth.dto.AuthUserResponse.Onboarding;
import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.catalog.UserPreferenceRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.health.repository.HealthProfileRepository;
import com.viegym.backend.user.UserDtos.MeResponse;
import com.viegym.backend.user.UserDtos.UpdateMeRequest;
import java.time.Clock;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * GET/PUT /users/me. {@code user_profiles} là bảng của profile; {@code users.full_name/timezone} giữ bản sao
 * (ghi cùng giao dịch) cho code xác thực và "hôm nay theo timezone" đang đọc từ {@code users}.
 */
@Service
public class UserProfileService {
    static final String DEFAULT_LOCALE = "vi-VN";

    private final UserRepository userRepository;
    private final UserProfileRepository profileRepository;
    private final HealthProfileRepository healthProfileRepository;
    private final UserPreferenceRepository preferenceRepository;
    private final Clock clock;

    public UserProfileService(UserRepository userRepository, UserProfileRepository profileRepository,
                              HealthProfileRepository healthProfileRepository,
                              UserPreferenceRepository preferenceRepository, Clock clock) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.healthProfileRepository = healthProfileRepository;
        this.preferenceRepository = preferenceRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MeResponse me(UUID userId) {
        User user = userRepository.findById(userId).orElseThrow(UserProfileService::notFound);
        return view(user, profileRepository.findByUserId(userId).orElse(null));
    }

    @Transactional
    public MeResponse update(UUID userId, UpdateMeRequest r) {
        User user = userRepository.findForUpdate(userId).orElseThrow(UserProfileService::notFound);
        if (r.displayName() != null && r.displayName().isEmpty()) {
            throw ApiException.validation("displayName", "Tên hiển thị không được để trống");
        }
        if (r.timezone() != null && !ZoneId.getAvailableZoneIds().contains(r.timezone())) {
            throw ApiException.validation("timezone", "Timezone phải là IANA ID, ví dụ Asia/Ho_Chi_Minh");
        }
        UserProfile profile = profileRepository.findByUserId(userId).orElse(null);
        String displayName = r.displayName() != null ? r.displayName() : user.getFullName();
        String timezone = r.timezone() != null ? r.timezone() : user.getTimezone();
        String locale = r.locale() != null ? r.locale() : (profile != null ? profile.getLocale() : DEFAULT_LOCALE);
        var now = clock.instant();
        if (profile == null) {
            profile = new UserProfile(userId, displayName, timezone, locale, now);
        } else {
            profile.update(displayName, timezone, locale, now);
        }
        profileRepository.save(profile);
        user.mirrorProfile(displayName, timezone);
        return view(user, profile);
    }

    private MeResponse view(User user, UserProfile profile) {
        boolean health = healthProfileRepository.existsByUserId(user.getId());
        boolean equipment = preferenceRepository.findByUserId(user.getId())
            .map(p -> p.getEquipmentOnboardingCompletedAt() != null).orElse(false);
        return new MeResponse(user.getId(), user.getEmail(), user.getFullName(), null, user.getTimezone(),
            profile != null ? profile.getLocale() : DEFAULT_LOCALE, user.getRole(), user.getAuthProvider(),
            new Onboarding(health, equipment));
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản");
    }
}
