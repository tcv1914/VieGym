package com.viegym.backend.ai.repository;

import com.viegym.backend.ai.entity.AiMessageSource;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiMessageSourceRepository extends JpaRepository<AiMessageSource, AiMessageSource.Key> {
    List<AiMessageSource> findByMessageIdOrderByRank(UUID messageId);
}
