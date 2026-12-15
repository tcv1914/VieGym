-- Danh mục dụng cụ và nhóm cơ (dataset v2, docs/49 §4, §11; database.md §6.1). Seed lookup nhỏ, chạy lại an toàn.
-- Lệch có chủ đích so với database.md: PK UUID; cột mở rộng name_en, sort_order (và muscle_groups.region).

CREATE TABLE equipment (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(50) NOT NULL,
    -- Tên hiển thị tiếng Việt.
    name VARCHAR(100) NOT NULL,
    description TEXT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    name_en VARCHAR(100) NOT NULL,
    sort_order SMALLINT NOT NULL,
    CONSTRAINT equipment_code_key UNIQUE (code)
);

CREATE TABLE muscle_groups (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(50) NOT NULL,
    name VARCHAR(100) NOT NULL,
    description TEXT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    name_en VARCHAR(100) NOT NULL,
    -- Vùng lớn để lọc nhanh và vẽ body map.
    region VARCHAR(12) NOT NULL,
    sort_order SMALLINT NOT NULL,
    CONSTRAINT muscle_groups_code_key UNIQUE (code),
    CONSTRAINT muscle_groups_region_check CHECK (region IN
        ('CHEST', 'BACK', 'SHOULDERS', 'ARMS', 'CORE', 'LEGS', 'CARDIO'))
);

INSERT INTO equipment (code, name, name_en, sort_order) VALUES
    ('BODYWEIGHT', 'Tự trọng lượng cơ thể', 'Bodyweight', 1),
    ('DUMBBELL', 'Tạ đơn', 'Dumbbell', 2),
    ('BARBELL', 'Tạ đòn', 'Barbell', 3),
    ('BENCH', 'Ghế phẳng', 'Bench', 4),
    ('CABLE_MACHINE', 'Máy cáp', 'Cable machine', 5),
    ('MACHINE', 'Máy tập', 'Machine', 6),
    ('RESISTANCE_BAND', 'Dây kháng lực', 'Resistance band', 7),
    ('KETTLEBELL', 'Tạ ấm', 'Kettlebell', 8),
    ('PULL_UP_BAR', 'Xà đơn', 'Pull-up bar', 9),
    ('TREADMILL', 'Máy chạy bộ', 'Treadmill', 10),
    ('ADJUSTABLE_BENCH', 'Ghế chỉnh độ nghiêng', 'Adjustable bench', 11),
    ('EZ_BAR', 'Thanh tạ EZ', 'EZ bar', 12),
    ('SMITH_MACHINE', 'Máy Smith', 'Smith machine', 13),
    ('LEG_PRESS', 'Máy đạp đùi', 'Leg press machine', 14),
    ('DIP_STATION', 'Xà kép', 'Dip station', 15),
    ('MEDICINE_BALL', 'Bóng tạ', 'Medicine ball', 16),
    ('STABILITY_BALL', 'Bóng thăng bằng', 'Stability ball', 17),
    ('FOAM_ROLLER', 'Con lăn xốp', 'Foam roller', 18),
    ('EXERCISE_BIKE', 'Xe đạp tập', 'Exercise bike', 19),
    ('ROWING_MACHINE', 'Máy chèo thuyền', 'Rowing machine', 20)
ON CONFLICT (code) DO NOTHING;

INSERT INTO muscle_groups (code, name, name_en, region, sort_order) VALUES
    ('CHEST', 'Ngực', 'Chest', 'CHEST', 1),
    ('LATS', 'Xô (lưng xô)', 'Lats', 'BACK', 2),
    ('UPPER_BACK', 'Lưng trên', 'Upper back', 'BACK', 3),
    ('LOWER_BACK', 'Lưng dưới', 'Lower back', 'BACK', 4),
    ('TRAPS', 'Cơ thang', 'Traps', 'BACK', 5),
    ('FRONT_DELTS', 'Vai trước', 'Front delts', 'SHOULDERS', 6),
    ('SIDE_DELTS', 'Vai giữa', 'Side delts', 'SHOULDERS', 7),
    ('REAR_DELTS', 'Vai sau', 'Rear delts', 'SHOULDERS', 8),
    ('BICEPS', 'Tay trước', 'Biceps', 'ARMS', 9),
    ('TRICEPS', 'Tay sau', 'Triceps', 'ARMS', 10),
    ('FOREARMS', 'Cẳng tay', 'Forearms', 'ARMS', 11),
    ('ABS', 'Bụng', 'Abs', 'CORE', 12),
    ('OBLIQUES', 'Cơ liên sườn (bụng xiên)', 'Obliques', 'CORE', 13),
    ('QUADRICEPS', 'Đùi trước', 'Quadriceps', 'LEGS', 14),
    ('HAMSTRINGS', 'Đùi sau', 'Hamstrings', 'LEGS', 15),
    ('GLUTES', 'Mông', 'Glutes', 'LEGS', 16),
    ('CALVES', 'Bắp chân', 'Calves', 'LEGS', 17),
    ('ADDUCTORS', 'Cơ khép đùi', 'Adductors', 'LEGS', 18),
    ('ABDUCTORS', 'Cơ dạng đùi', 'Abductors', 'LEGS', 19),
    ('CARDIO', 'Tim mạch', 'Cardio', 'CARDIO', 20)
ON CONFLICT (code) DO NOTHING;
