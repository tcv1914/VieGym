package com.viegym.backend.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Nhật ký một lần nhập dataset (V28, database.md §6.1). Importer ghi bằng JDBC; entity chỉ để đọc. */
@Entity
@Table(name = "dataset_import_batches")
public class DatasetImportBatch {
    public static final String RUNNING = "RUNNING";
    public static final String SUCCEEDED = "SUCCEEDED";
    public static final String FAILED = "FAILED";

    @Id
    private UUID id;

    @Column(name = "dataset_type", nullable = false, length = 30)
    private String datasetType;

    @Column(name = "dataset_version", nullable = false, length = 100)
    private String datasetVersion;

    @Column(name = "source_checksum", nullable = false, length = 64)
    private String sourceChecksum;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "total_records", nullable = false)
    private int totalRecords;

    @Column(name = "inserted_records", nullable = false)
    private int insertedRecords;

    @Column(name = "skipped_records", nullable = false)
    private int skippedRecords;

    @Column(name = "adopted_records", nullable = false)
    private int adoptedRecords;

    @Column(name = "hidden_records", nullable = false)
    private int hiddenRecords;

    @Column(name = "rejected_records", nullable = false)
    private int rejectedRecords;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "error_summary", columnDefinition = "text")
    private String errorSummary;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String report;

    protected DatasetImportBatch() {
    }

    public UUID getId() {
        return id;
    }

    public String getDatasetType() {
        return datasetType;
    }

    public String getDatasetVersion() {
        return datasetVersion;
    }

    public String getSourceChecksum() {
        return sourceChecksum;
    }

    public String getStatus() {
        return status;
    }

    public int getTotalRecords() {
        return totalRecords;
    }

    public int getInsertedRecords() {
        return insertedRecords;
    }

    public int getSkippedRecords() {
        return skippedRecords;
    }

    public int getAdoptedRecords() {
        return adoptedRecords;
    }

    public int getHiddenRecords() {
        return hiddenRecords;
    }

    public int getRejectedRecords() {
        return rejectedRecords;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public String getErrorSummary() {
        return errorSummary;
    }

    public String getReport() {
        return report;
    }
}
