package com.viegym.backend.catalog;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExerciseEquipmentLinkRepository extends JpaRepository<ExerciseEquipmentLink, ExerciseEquipmentLink.Key> {
    List<ExerciseEquipmentLink> findByIdExerciseId(UUID exerciseId);

    List<ExerciseEquipmentLink> findByIdExerciseIdIn(java.util.Collection<UUID> exerciseIds);

    void deleteByIdExerciseId(UUID exerciseId);
}
