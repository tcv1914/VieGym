package com.viegym.backend.catalog;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExerciseMuscleLinkRepository extends JpaRepository<ExerciseMuscleLink, ExerciseMuscleLink.Key> {
    List<ExerciseMuscleLink> findByIdExerciseId(UUID exerciseId);

    List<ExerciseMuscleLink> findByIdExerciseIdIn(java.util.Collection<UUID> exerciseIds);

    void deleteByIdExerciseId(UUID exerciseId);
}
