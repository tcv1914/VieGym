package com.viegym.backend.health.repository;

import com.viegym.backend.health.entity.NutritionTarget;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface NutritionTargetRepository extends JpaRepository<NutritionTarget, UUID> {
    Optional<NutritionTarget> findByUserId(UUID userId);

    /** Target không được công bố khi tính lại ra INCOMPLETE (specs.md §6.4). */
    @Modifying
    @Query("delete from NutritionTarget t where t.userId = :userId")
    int deleteByUserId(UUID userId);
}
