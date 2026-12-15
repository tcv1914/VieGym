package com.viegym.backend.catalog;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CatalogMuscleGroupRepository extends JpaRepository<CatalogMuscleGroup, UUID> {
    Optional<CatalogMuscleGroup> findByCode(String code);

    List<CatalogMuscleGroup> findAllByOrderBySortOrderAsc();

    List<CatalogMuscleGroup> findByActiveTrueOrderBySortOrderAsc();
}
