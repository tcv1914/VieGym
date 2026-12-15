-- Bài tập theo database.md §6.1 (docs/49 §11). Lệch có chủ đích: PK UUID; cột mở rộng name_vi,
-- movement_pattern, revision; cột cũ code, muscle_group, equipment, is_active, media, content_source giữ tạm
-- (deprecated) đến khi API/mobile chuyển sang bảng quan hệ (đợt 2). Nguồn gốc dữ liệu nằm ở
-- exercise_import_registry (V28), không nằm trên exercises.

-- Tên tiếng Anh có thể trùng giữa các nguồn; khóa duy nhất là slug. Admin vẫn kiểm tra trùng tên ở ứng dụng.
DROP INDEX exercises_name_lower_key;

ALTER TABLE exercises RENAME COLUMN name_search TO search_name;
ALTER TABLE exercises
    ALTER COLUMN name TYPE VARCHAR(180),
    ALTER COLUMN search_name TYPE VARCHAR(180),
    ALTER COLUMN difficulty TYPE VARCHAR(20),
    ALTER COLUMN muscle_group DROP NOT NULL,
    ALTER COLUMN equipment DROP NOT NULL;

-- Văn bản "mỗi dòng một ý" → mảng JSON, bỏ dòng trống.
ALTER TABLE exercises RENAME COLUMN instructions TO instruction_steps;
ALTER TABLE exercises
    ALTER COLUMN instruction_steps TYPE JSONB USING to_jsonb(array_remove(
        regexp_split_to_array(btrim(instruction_steps, E' \t\r\n'), E'\\s*\\n\\s*'), '')),
    ALTER COLUMN instruction_steps SET DEFAULT '[]',
    ALTER COLUMN common_mistakes TYPE JSONB USING to_jsonb(array_remove(
        regexp_split_to_array(btrim(common_mistakes, E' \t\r\n'), E'\\s*\\n\\s*'), '')),
    ALTER COLUMN common_mistakes SET DEFAULT '[]';

ALTER TABLE exercises
    ADD COLUMN slug VARCHAR(200),
    ADD COLUMN description TEXT NOT NULL DEFAULT '',
    ADD COLUMN safety_notes JSONB NOT NULL DEFAULT '[]',
    ADD COLUMN visibility VARCHAR(20) NOT NULL DEFAULT 'PUBLIC',
    ADD COLUMN created_by UUID REFERENCES users(id),
    ADD COLUMN deleted_at TIMESTAMPTZ,
    ADD COLUMN name_vi VARCHAR(200),
    ADD COLUMN movement_pattern VARCHAR(20);
ALTER TABLE exercises ALTER COLUMN description DROP DEFAULT;

-- Bài seed cũ: slug tạm "legacy-<code>" để không đụng slug của dataset; importer thay khi nhận lại bài.
UPDATE exercises SET slug = 'legacy-' || code, visibility = CASE WHEN is_active THEN 'PUBLIC' ELSE 'HIDDEN' END;
ALTER TABLE exercises ALTER COLUMN slug SET NOT NULL;

ALTER TABLE exercises
    ADD CONSTRAINT exercises_slug_key UNIQUE (slug),
    ADD CONSTRAINT exercises_visibility_check CHECK (visibility IN ('PUBLIC', 'HIDDEN')),
    ADD CONSTRAINT exercises_instruction_steps_check CHECK (jsonb_typeof(instruction_steps) = 'array'),
    ADD CONSTRAINT exercises_common_mistakes_check CHECK (jsonb_typeof(common_mistakes) = 'array'),
    ADD CONSTRAINT exercises_safety_notes_check CHECK (jsonb_typeof(safety_notes) = 'array'),
    ADD CONSTRAINT exercises_movement_pattern_check CHECK (movement_pattern IN
        ('HORIZONTAL_PUSH', 'VERTICAL_PUSH', 'HORIZONTAL_PULL', 'VERTICAL_PULL', 'SQUAT', 'HINGE', 'LUNGE',
         'CARRY', 'ROTATION', 'ANTI_ROTATION', 'ISOLATION_UPPER', 'ISOLATION_LOWER', 'CORE_FLEXION',
         'CARDIO', 'MOBILITY'));

CREATE TABLE exercise_muscle_groups (
    exercise_id UUID NOT NULL REFERENCES exercises(id) ON DELETE CASCADE,
    muscle_group_id UUID NOT NULL REFERENCES muscle_groups(id),
    role VARCHAR(10) NOT NULL,
    PRIMARY KEY (exercise_id, muscle_group_id, role),
    CONSTRAINT exercise_muscle_groups_role_check CHECK (role IN ('PRIMARY', 'SECONDARY'))
);
CREATE INDEX exercise_muscle_groups_muscle_idx ON exercise_muscle_groups (muscle_group_id);

CREATE TABLE exercise_equipment (
    exercise_id UUID NOT NULL REFERENCES exercises(id) ON DELETE CASCADE,
    equipment_id UUID NOT NULL REFERENCES equipment(id),
    is_required BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (exercise_id, equipment_id)
);
CREATE INDEX exercise_equipment_equipment_idx ON exercise_equipment (equipment_id);

-- Chuyển dữ liệu từ cột enum cũ sang bảng quan hệ.
INSERT INTO exercise_muscle_groups (exercise_id, muscle_group_id, role)
SELECT e.id, m.id, 'PRIMARY'
FROM exercises e
JOIN muscle_groups m ON m.code = CASE e.muscle_group
    WHEN 'CHEST' THEN 'CHEST'
    WHEN 'BACK' THEN 'LATS'
    WHEN 'SHOULDERS' THEN 'FRONT_DELTS'
    WHEN 'ARMS' THEN 'BICEPS'
    WHEN 'LEGS' THEN 'QUADRICEPS'
    WHEN 'GLUTES' THEN 'GLUTES'
    WHEN 'CORE' THEN 'ABS'
    WHEN 'CARDIO' THEN 'CARDIO'
    WHEN 'FULL_BODY' THEN 'QUADRICEPS'
END;

INSERT INTO exercise_equipment (exercise_id, equipment_id, is_required)
SELECT e.id, q.id, TRUE
FROM exercises e
JOIN equipment q ON q.code = CASE e.equipment
    WHEN 'NONE' THEN 'BODYWEIGHT'
    WHEN 'DUMBBELL' THEN 'DUMBBELL'
    WHEN 'BARBELL' THEN 'BARBELL'
    WHEN 'MACHINE' THEN 'MACHINE'
    WHEN 'CABLE' THEN 'CABLE_MACHINE'
    WHEN 'BAND' THEN 'RESISTANCE_BAND'
END;

-- Bỏ toàn bộ media Gym Visual (docs/49 D2): quyền phân phối lại chỉ cấp cho repo gốc.
UPDATE exercises SET thumbnail_url = NULL, media_url = NULL, media_type = NULL, media_license = NULL
WHERE thumbnail_url IS NOT NULL OR media_url IS NOT NULL OR media_type IS NOT NULL OR media_license IS NOT NULL;
