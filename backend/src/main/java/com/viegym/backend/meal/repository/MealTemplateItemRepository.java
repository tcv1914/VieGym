package com.viegym.backend.meal.repository;

import com.viegym.backend.meal.entity.MealTemplateItem;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MealTemplateItemRepository extends JpaRepository<MealTemplateItem, UUID> {
    List<MealTemplateItem> findByTemplateIdOrderByPositionAsc(UUID templateId);

    List<MealTemplateItem> findByTemplateIdInOrderByPositionAsc(Collection<UUID> templateIds);

    void deleteByTemplateId(UUID templateId);
}
