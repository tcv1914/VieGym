package com.viegym.backend.meal.repository;

import com.viegym.backend.meal.entity.MealEntry;
import com.viegym.backend.meal.entity.MealType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MealEntryRepository extends JpaRepository<MealEntry, UUID> {
    /** Thứ tự thêm; id phá hòa khi cùng thời điểm. */
    @Query("select e from MealEntry e where e.mealPlan.id = :planId order by e.createdAt, e.id")
    List<MealEntry> findByPlan(UUID planId);

    /** Mọi món của một bữa trong ngày của user (đánh dấu cả bữa). */
    @Query("select e from MealEntry e join fetch e.mealPlan p where p.userId = :userId and p.planDate = :date "
        + "and e.mealType = :mealType order by e.createdAt, e.id")
    List<MealEntry> findMeal(UUID userId, LocalDate date, MealType mealType);

    long countByMealPlanId(UUID planId);

    /** Luôn kèm user: mục của người khác trả rỗng như không tồn tại (A9). */
    @Query("select e from MealEntry e join fetch e.mealPlan p where e.id = :id and p.userId = :userId")
    Optional<MealEntry> findOwned(UUID id, UUID userId);
}
