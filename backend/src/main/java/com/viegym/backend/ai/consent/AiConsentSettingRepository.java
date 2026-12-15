package com.viegym.backend.ai.consent;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiConsentSettingRepository extends JpaRepository<AiConsentSetting, UUID> {
    Optional<AiConsentSetting> findByUserId(UUID userId);
}
