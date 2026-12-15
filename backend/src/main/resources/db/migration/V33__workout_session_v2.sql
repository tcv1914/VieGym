-- Đợt 5 (docs/53): đưa schema workout về database.md §6.2–§6.3 (giữ PK UUID), thêm workout session, PR
-- read model và chuyển dữ liệu log ghi tay cũ (D9). Lệch có chủ đích so với database.md:
--   * workout_days.archived_at giữ cho buổi cũ đã gỡ nhưng còn lịch PLANNED (chỉ dữ liệu cũ).
--   * workout_exercises.target_weight_kg giữ (D3); UNIQUE (workout_day_id, exercise_id) giữ.
--   * workout_schedules.note giữ; workout_logs.workout_date, program_name_snapshot giữ (lịch tháng, streak).
--   * workout_sessions thêm title, planned_snapshot, discard_reason, start/finish_request_key, version (D4);
--     UNIQUE schedule chỉ trên session chưa DISCARDED (bỏ nhầm buổi trước cutoff thì start lại được).
--   * personal_record_events (D6) lưu từng lần phá kỷ lục.

-- ---------- workout_programs ----------
ALTER TABLE workout_programs
    ALTER COLUMN name TYPE VARCHAR(160),
    ALTER COLUMN description TYPE TEXT,
    ADD COLUMN program_type VARCHAR(30) NOT NULL DEFAULT 'CUSTOM',
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE';

-- Dữ liệu cũ → CUSTOM; mẫu đoán theo tên (D2).
UPDATE workout_programs SET program_type = CASE
        WHEN name ILIKE '%Đẩy / Kéo / Chân%' OR name ILIKE '%Push%Pull%Leg%' THEN 'PPL'
        WHEN name ILIKE '%Thân trên / Thân dưới%' OR name ILIKE '%Upper%Lower%' THEN 'UPPER_LOWER'
        WHEN name ILIKE '%Toàn thân%' OR name ILIKE '%Full Body%' THEN 'FULL_BODY'
        ELSE 'CUSTOM' END
WHERE is_template;

UPDATE workout_programs SET status = CASE
        WHEN deleted_at IS NOT NULL THEN 'ARCHIVED'
        WHEN is_template OR is_active THEN 'ACTIVE'
        ELSE 'INACTIVE' END;

DROP INDEX workout_programs_one_active_key;
ALTER TABLE workout_programs DROP CONSTRAINT workout_programs_template_active_check;
ALTER TABLE workout_programs DROP COLUMN is_active;
ALTER TABLE workout_programs
    ADD CONSTRAINT workout_programs_type_check CHECK (program_type IN ('PPL', 'UPPER_LOWER', 'FULL_BODY', 'CUSTOM')),
    ADD CONSTRAINT workout_programs_status_check CHECK (status IN ('ACTIVE', 'INACTIVE', 'ARCHIVED'));
CREATE UNIQUE INDEX workout_programs_one_active_key ON workout_programs (user_id)
    WHERE status = 'ACTIVE' AND deleted_at IS NULL AND NOT is_template;

-- ---------- workout_days ----------
ALTER TABLE workout_days RENAME COLUMN program_id TO workout_program_id;
ALTER TABLE workout_days RENAME COLUMN day_order TO day_number;
ALTER TABLE workout_days
    ALTER COLUMN name TYPE VARCHAR(120),
    ADD COLUMN note TEXT;

-- ---------- workout_exercises ----------
ALTER TABLE workout_exercises RENAME COLUMN order_no TO sort_order;
ALTER TABLE workout_exercises RENAME COLUMN target_reps TO target_reps_min;
ALTER TABLE workout_exercises
    DROP CONSTRAINT workout_exercises_reps_check,
    DROP CONSTRAINT workout_exercises_rest_check;
ALTER TABLE workout_exercises
    ALTER COLUMN target_reps_min DROP NOT NULL,
    ALTER COLUMN rest_seconds TYPE INTEGER,
    ADD COLUMN target_reps_max SMALLINT,
    ADD COLUMN target_duration_seconds INTEGER,
    ADD COLUMN note TEXT;
UPDATE workout_exercises SET target_reps_max = target_reps_min;
ALTER TABLE workout_exercises
    ADD CONSTRAINT workout_exercises_reps_min_check CHECK (target_reps_min IS NULL OR target_reps_min > 0),
    ADD CONSTRAINT workout_exercises_reps_max_check CHECK (target_reps_max IS NULL OR target_reps_max > 0),
    ADD CONSTRAINT workout_exercises_reps_pair_check CHECK ((target_reps_min IS NULL) = (target_reps_max IS NULL)),
    ADD CONSTRAINT workout_exercises_reps_range_check CHECK (target_reps_min IS NULL OR target_reps_min <= target_reps_max),
    ADD CONSTRAINT workout_exercises_duration_check CHECK (target_duration_seconds IS NULL OR target_duration_seconds > 0),
    ADD CONSTRAINT workout_exercises_target_check CHECK (target_reps_min IS NOT NULL OR target_duration_seconds IS NOT NULL),
    ADD CONSTRAINT workout_exercises_rest_check CHECK (rest_seconds >= 0);

-- ---------- workout_schedules ----------
ALTER TABLE workout_schedules DROP CONSTRAINT workout_schedules_status_check;
ALTER TABLE workout_schedules RENAME COLUMN start_time TO scheduled_time;
ALTER TABLE workout_schedules
    ALTER COLUMN status TYPE VARCHAR(20),
    ALTER COLUMN status SET DEFAULT 'PLANNED',
    ALTER COLUMN workout_day_id DROP NOT NULL,
    ADD COLUMN workout_program_id UUID REFERENCES workout_programs(id),
    ADD COLUMN title VARCHAR(160),
    ADD COLUMN cancel_reason VARCHAR(500),
    ADD COLUMN completed_at TIMESTAMPTZ;
-- Xóa buổi khỏi giáo án: lịch terminal giữ snapshot title, FK về null (API_specs §4).
ALTER TABLE workout_schedules DROP CONSTRAINT workout_schedules_workout_day_id_fkey;
ALTER TABLE workout_schedules ADD CONSTRAINT workout_schedules_workout_day_id_fkey
    FOREIGN KEY (workout_day_id) REFERENCES workout_days(id) ON DELETE SET NULL;

UPDATE workout_schedules s SET workout_program_id = d.workout_program_id, title = d.name
FROM workout_days d WHERE d.id = s.workout_day_id;
UPDATE workout_schedules SET status = 'PLANNED' WHERE status = 'SCHEDULED';

-- Log tập tự do cũ → lịch COMPLETED cùng ngày (D9). Dùng lại id của log làm id lịch (UUID không trùng).
INSERT INTO workout_schedules (id, user_id, workout_program_id, workout_day_id, scheduled_date, scheduled_time, title,
                               status, completed_at, created_at, updated_at)
SELECT l.id, l.user_id, NULL, NULL, l.workout_date, NULL,
       COALESCE(NULLIF(btrim(l.workout_name_snapshot), ''), 'Tập tự do'), 'COMPLETED',
       COALESCE(l.ended_at, l.started_at, l.created_at), l.created_at, l.created_at
FROM workout_logs l WHERE l.schedule_id IS NULL;

-- ---------- workout_sessions ----------
CREATE TABLE workout_sessions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id),
    workout_schedule_id UUID NOT NULL REFERENCES workout_schedules(id),
    status VARCHAR(20) NOT NULL DEFAULT 'IN_PROGRESS',
    title VARCHAR(160) NOT NULL,
    started_at TIMESTAMPTZ NOT NULL,
    paused_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    discarded_at TIMESTAMPTZ,
    discard_reason VARCHAR(500),
    total_paused_seconds INTEGER NOT NULL DEFAULT 0,
    -- Bài dự kiến lúc start (D4): mobile khôi phục buổi đang tập dù giáo án bị sửa sau đó.
    planned_snapshot JSONB NOT NULL DEFAULT '[]',
    start_request_key VARCHAR(100),
    finish_request_key VARCHAR(100),
    version INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT workout_sessions_status_check CHECK (status IN ('IN_PROGRESS', 'PAUSED', 'COMPLETED', 'DISCARDED')),
    CONSTRAINT workout_sessions_paused_check CHECK (total_paused_seconds >= 0),
    CONSTRAINT workout_sessions_snapshot_check CHECK (jsonb_typeof(planned_snapshot) = 'array'),
    CONSTRAINT workout_sessions_start_key UNIQUE (user_id, start_request_key),
    CONSTRAINT workout_sessions_finish_key UNIQUE (user_id, finish_request_key)
);
CREATE UNIQUE INDEX workout_sessions_one_active_key ON workout_sessions (user_id)
    WHERE status IN ('IN_PROGRESS', 'PAUSED');
CREATE UNIQUE INDEX workout_sessions_schedule_key ON workout_sessions (workout_schedule_id)
    WHERE status <> 'DISCARDED';

-- Mỗi log cũ → session COMPLETED (id session = id log).
INSERT INTO workout_sessions (id, user_id, workout_schedule_id, status, title, started_at, finished_at,
                              total_paused_seconds, planned_snapshot, created_at, updated_at)
SELECT l.id, l.user_id, COALESCE(l.schedule_id, l.id), 'COMPLETED',
       COALESCE(NULLIF(btrim(l.workout_name_snapshot), ''), 'Tập tự do'),
       COALESCE(l.started_at, l.created_at), COALESCE(l.ended_at, l.started_at, l.created_at),
       0, '[]', l.created_at, l.updated_at
FROM workout_logs l;

-- ---------- workout_logs ----------
ALTER TABLE workout_logs
    DROP CONSTRAINT workout_logs_free_request_check,
    DROP CONSTRAINT workout_logs_client_request_key,
    DROP CONSTRAINT workout_logs_revision_check,
    DROP CONSTRAINT workout_logs_time_check;
UPDATE workout_logs SET schedule_id = id WHERE schedule_id IS NULL;
ALTER TABLE workout_logs RENAME COLUMN schedule_id TO workout_schedule_id;
ALTER TABLE workout_logs RENAME COLUMN workout_name_snapshot TO title_snapshot;
ALTER TABLE workout_logs RENAME COLUMN ended_at TO completed_at;
ALTER TABLE workout_logs
    ALTER COLUMN title_snapshot TYPE VARCHAR(160),
    ALTER COLUMN note TYPE TEXT,
    ADD COLUMN workout_session_id UUID REFERENCES workout_sessions(id),
    ADD COLUMN duration_seconds INTEGER,
    ADD COLUMN total_volume_kg NUMERIC(12, 2) NOT NULL DEFAULT 0;
UPDATE workout_logs SET workout_session_id = id,
    title_snapshot = COALESCE(NULLIF(btrim(title_snapshot), ''), 'Tập tự do'),
    started_at = COALESCE(started_at, created_at),
    completed_at = COALESCE(completed_at, started_at, created_at);
UPDATE workout_logs SET duration_seconds = GREATEST(0, EXTRACT(EPOCH FROM (completed_at - started_at)))::INTEGER;
ALTER TABLE workout_logs
    DROP COLUMN client_request_id,
    DROP COLUMN revision,
    DROP COLUMN updated_at,
    ALTER COLUMN workout_schedule_id SET NOT NULL,
    ALTER COLUMN workout_session_id SET NOT NULL,
    ALTER COLUMN started_at SET NOT NULL,
    ALTER COLUMN completed_at SET NOT NULL,
    ALTER COLUMN duration_seconds SET NOT NULL,
    ADD CONSTRAINT workout_logs_session_key UNIQUE (workout_session_id),
    ADD CONSTRAINT workout_logs_duration_check CHECK (duration_seconds >= 0),
    ADD CONSTRAINT workout_logs_volume_check CHECK (total_volume_kg >= 0);
CREATE INDEX workout_logs_user_completed_idx ON workout_logs (user_id, completed_at DESC);

-- ---------- workout_exercise_logs (đổi tên từ workout_log_exercises) ----------
ALTER TABLE workout_log_exercises RENAME TO workout_exercise_logs;
ALTER TABLE workout_exercise_logs RENAME COLUMN order_no TO sort_order;
ALTER TABLE workout_exercise_logs
    ALTER COLUMN exercise_name_snapshot TYPE VARCHAR(180),
    ADD COLUMN duration_seconds INTEGER,
    ADD COLUMN exercise_volume_kg NUMERIC(12, 2) NOT NULL DEFAULT 0,
    ADD COLUMN completed BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT workout_exercise_logs_duration_check CHECK (duration_seconds IS NULL OR duration_seconds >= 0),
    ADD CONSTRAINT workout_exercise_logs_volume_check CHECK (exercise_volume_kg >= 0);

-- ---------- workout_set_logs ----------
ALTER TABLE workout_set_logs RENAME COLUMN log_exercise_id TO workout_exercise_log_id;
ALTER TABLE workout_set_logs RENAME COLUMN set_no TO set_number;
ALTER TABLE workout_set_logs
    DROP CONSTRAINT workout_set_logs_reps_check,
    DROP CONSTRAINT workout_set_logs_weight_check;
ALTER TABLE workout_set_logs
    ALTER COLUMN reps DROP NOT NULL,
    ALTER COLUMN weight_kg DROP NOT NULL,
    ALTER COLUMN weight_kg TYPE NUMERIC(7, 2),
    ADD COLUMN duration_seconds INTEGER,
    ADD COLUMN rpe NUMERIC(3, 1),
    ADD COLUMN completed BOOLEAN NOT NULL DEFAULT TRUE,
    ADD CONSTRAINT workout_set_logs_reps_check CHECK (reps IS NULL OR reps BETWEEN 0 AND 1000),
    ADD CONSTRAINT workout_set_logs_weight_check CHECK (weight_kg IS NULL OR weight_kg BETWEEN 0 AND 999.99),
    ADD CONSTRAINT workout_set_logs_duration_check CHECK (duration_seconds IS NULL OR duration_seconds >= 0),
    ADD CONSTRAINT workout_set_logs_rpe_check CHECK (rpe IS NULL OR rpe BETWEEN 0 AND 10);

-- Volume tính lại từ dữ liệu cũ (mọi hiệp cũ là hiệp đã hoàn thành).
UPDATE workout_exercise_logs e SET exercise_volume_kg = v.volume, completed = TRUE
FROM (SELECT workout_exercise_log_id AS id, COALESCE(SUM(reps * weight_kg), 0) AS volume
      FROM workout_set_logs GROUP BY workout_exercise_log_id) v
WHERE v.id = e.id;
UPDATE workout_logs l SET total_volume_kg = COALESCE(
    (SELECT SUM(e.exercise_volume_kg) FROM workout_exercise_logs e WHERE e.workout_log_id = l.id), 0);

-- ---------- hoàn tất workout_schedules ----------
UPDATE workout_schedules s SET completed_at = l.completed_at
FROM workout_logs l WHERE l.workout_schedule_id = s.id AND s.status = 'COMPLETED' AND s.completed_at IS NULL;
-- Lịch cũ quá cutoff (cuối ngày theo timezone user) + grace 4 giờ mà chưa hoàn thành → MISSED (D1, D9).
UPDATE workout_schedules s SET status = 'MISSED', updated_at = now()
FROM users u
WHERE u.id = s.user_id AND s.status = 'PLANNED'
  AND s.scheduled_date < ((now() - INTERVAL '4 hours') AT TIME ZONE u.timezone)::DATE;
-- Buổi cũ đã archive: lịch terminal giữ snapshot, bỏ FK; buổi không còn lịch tham chiếu thì xóa hẳn.
UPDATE workout_schedules s SET workout_day_id = NULL
FROM workout_days d
WHERE d.id = s.workout_day_id AND d.archived_at IS NOT NULL AND s.status <> 'PLANNED';
DELETE FROM workout_days d
WHERE d.archived_at IS NOT NULL AND NOT EXISTS (SELECT 1 FROM workout_schedules s WHERE s.workout_day_id = d.id);

UPDATE workout_schedules SET title = 'Buổi tập' WHERE title IS NULL;
ALTER TABLE workout_schedules
    ALTER COLUMN title SET NOT NULL,
    ADD CONSTRAINT workout_schedules_status_check CHECK (status IN ('PLANNED', 'COMPLETED', 'MISSED', 'CANCELLED'));
DROP INDEX workout_schedules_user_date_idx;
CREATE INDEX workout_schedules_user_date_status_idx ON workout_schedules (user_id, scheduled_date, status);
CREATE INDEX workout_schedules_program_idx ON workout_schedules (workout_program_id);

-- ---------- personal_records (D6) ----------
CREATE TABLE personal_records (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id),
    exercise_id UUID NOT NULL REFERENCES exercises(id),
    record_type VARCHAR(20) NOT NULL,
    value NUMERIC(12, 2) NOT NULL,
    achieved_at TIMESTAMPTZ NOT NULL,
    workout_log_id UUID NOT NULL REFERENCES workout_logs(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT personal_records_key UNIQUE (user_id, exercise_id, record_type),
    CONSTRAINT personal_records_type_check CHECK (record_type IN ('MAX_WEIGHT', 'MAX_REPS', 'MAX_VOLUME')),
    CONSTRAINT personal_records_value_check CHECK (value >= 0)
);

CREATE TABLE personal_record_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id),
    exercise_id UUID NOT NULL REFERENCES exercises(id),
    record_type VARCHAR(20) NOT NULL,
    value NUMERIC(12, 2) NOT NULL,
    previous_value NUMERIC(12, 2),
    achieved_at TIMESTAMPTZ NOT NULL,
    workout_log_id UUID NOT NULL REFERENCES workout_logs(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT personal_record_events_type_check CHECK (record_type IN ('MAX_WEIGHT', 'MAX_REPS', 'MAX_VOLUME')),
    CONSTRAINT personal_record_events_value_check CHECK (value >= 0)
);
CREATE INDEX personal_record_events_log_idx ON personal_record_events (workout_log_id);
CREATE INDEX personal_record_events_user_idx ON personal_record_events (user_id, exercise_id, record_type, achieved_at);

-- Backfill từ toàn bộ log cũ: mỗi lần giá trị lớn hơn hẳn mọi log trước (theo completed_at) là một event;
-- lần đầu là PR với previous_value NULL. MAX_WEIGHT/MAX_VOLUME chỉ xét hiệp có tạ ngoài (> 0 kg).
WITH per_log AS (
    SELECT l.user_id, e.exercise_id, l.id AS log_id, l.completed_at,
           MAX(s.weight_kg) FILTER (WHERE s.completed AND s.reps >= 1 AND s.weight_kg > 0) AS max_weight,
           MAX(s.reps) FILTER (WHERE s.completed AND s.reps >= 1) AS max_reps,
           MAX(s.reps * s.weight_kg) FILTER (WHERE s.completed AND s.reps >= 1 AND s.weight_kg > 0) AS max_volume
    FROM workout_logs l
    JOIN workout_exercise_logs e ON e.workout_log_id = l.id
    JOIN workout_set_logs s ON s.workout_exercise_log_id = e.id
    GROUP BY l.user_id, e.exercise_id, l.id, l.completed_at
), vals AS (
    SELECT user_id, exercise_id, log_id, completed_at, 'MAX_WEIGHT' AS record_type, max_weight AS value
    FROM per_log WHERE max_weight IS NOT NULL
    UNION ALL
    SELECT user_id, exercise_id, log_id, completed_at, 'MAX_REPS', max_reps FROM per_log WHERE max_reps IS NOT NULL
    UNION ALL
    SELECT user_id, exercise_id, log_id, completed_at, 'MAX_VOLUME', max_volume FROM per_log WHERE max_volume IS NOT NULL
), ordered AS (
    SELECT v.*, MAX(value) OVER (PARTITION BY user_id, exercise_id, record_type ORDER BY completed_at, log_id
                                 ROWS BETWEEN UNBOUNDED PRECEDING AND 1 PRECEDING) AS previous
    FROM vals v
)
INSERT INTO personal_record_events (user_id, exercise_id, record_type, value, previous_value, achieved_at, workout_log_id)
SELECT user_id, exercise_id, record_type, value, previous, completed_at, log_id
FROM ordered WHERE previous IS NULL OR value > previous;

INSERT INTO personal_records (user_id, exercise_id, record_type, value, achieved_at, workout_log_id)
SELECT DISTINCT ON (user_id, exercise_id, record_type) user_id, exercise_id, record_type, value, achieved_at,
       workout_log_id
FROM personal_record_events
ORDER BY user_id, exercise_id, record_type, value DESC, achieved_at;
