package com.viegym.backend.ai.consent;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiConsentHistoryRepository extends JpaRepository<AiConsentHistory, UUID> {
}
