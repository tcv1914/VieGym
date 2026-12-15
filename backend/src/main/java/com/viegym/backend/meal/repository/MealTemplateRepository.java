package com.viegym.backend.meal.repository;

import com.viegym.backend.meal.entity.MealTemplate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MealTemplateRepository extends JpaRepository<MealTemplate, UUID> {
    List<MealTemplate> findByUserIdOrderByCreatedAtDescIdDesc(UUID userId);

    /** Luôn kèm user: mẫu của người khác trả rỗng như không tồn tại. */
    Optional<MealTemplate> findByIdAndUserId(UUID id, UUID userId);

    long countByUserId(UUID userId);
}
