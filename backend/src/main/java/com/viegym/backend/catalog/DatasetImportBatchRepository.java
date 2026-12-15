package com.viegym.backend.catalog;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DatasetImportBatchRepository extends JpaRepository<DatasetImportBatch, UUID> {
    Optional<DatasetImportBatch> findFirstByDatasetTypeAndStatusOrderByStartedAtDesc(String datasetType, String status);
}
