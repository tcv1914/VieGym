-- Nhật ký nhập dataset và registry import key (database.md §6.1; docs/49 §7, §11).
-- Lệch có chủ đích: PK UUID; cột mở rộng adopted_records, hidden_records, rejected_records, report (lý do
-- từng bản ghi bị loại); bảng food_import_registry (database.md chỉ có registry cho Exercise).

CREATE TABLE dataset_import_batches (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    dataset_type VARCHAR(30) NOT NULL,
    dataset_version VARCHAR(100) NOT NULL,
    source_checksum VARCHAR(64) NOT NULL,
    status VARCHAR(20) NOT NULL,
    total_records INTEGER NOT NULL DEFAULT 0,
    inserted_records INTEGER NOT NULL DEFAULT 0,
    skipped_records INTEGER NOT NULL DEFAULT 0,
    started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at TIMESTAMPTZ,
    error_summary TEXT,
    adopted_records INTEGER NOT NULL DEFAULT 0,
    hidden_records INTEGER NOT NULL DEFAULT 0,
    rejected_records INTEGER NOT NULL DEFAULT 0,
    report JSONB,
    CONSTRAINT dataset_import_batches_type_check CHECK (dataset_type IN
        ('EXERCISE', 'FOOD', 'EQUIPMENT', 'MUSCLE_GROUP')),
    CONSTRAINT dataset_import_batches_status_check CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED'))
);
CREATE INDEX dataset_import_batches_type_idx ON dataset_import_batches (dataset_type, status, started_at DESC);

-- Insert-only theo (source, source_external_id): key đã có → bỏ qua, không ghi đè master data.
CREATE TABLE exercise_import_registry (
    source VARCHAR(40) NOT NULL,
    source_external_id VARCHAR(120) NOT NULL,
    exercise_id UUID NOT NULL REFERENCES exercises(id),
    source_version VARCHAR(100) NOT NULL,
    record_checksum VARCHAR(64) NOT NULL,
    last_import_batch_id UUID NOT NULL REFERENCES dataset_import_batches(id),
    imported_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (source, source_external_id)
);
CREATE INDEX exercise_import_registry_exercise_idx ON exercise_import_registry (exercise_id);

CREATE TABLE food_import_registry (
    source VARCHAR(40) NOT NULL,
    source_external_id VARCHAR(120) NOT NULL,
    food_id UUID NOT NULL REFERENCES foods(id),
    source_version VARCHAR(100) NOT NULL,
    record_checksum VARCHAR(64) NOT NULL,
    last_import_batch_id UUID NOT NULL REFERENCES dataset_import_batches(id),
    imported_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (source, source_external_id)
);
CREATE INDEX food_import_registry_food_idx ON food_import_registry (food_id);
