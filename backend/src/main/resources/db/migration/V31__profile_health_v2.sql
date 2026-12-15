-- Đợt 4A (docs/52): user_profiles, health_profiles/nutrition_targets/weight_logs theo database.md §4.5, §5.1–§5.3.
-- Giữ PK UUID (docs/49 D7). Metric và nutrition target được tính lại bằng HealthCalculator ở V32 (Java), vì
-- công thức health-v1 khác MSJ-v1 cũ (bỏ kẹp kcal/protein, offset/protein factor mới).

-- ---------- user_profiles ----------
-- users.full_name/timezone giữ làm bản sao (ghi cùng giao dịch ở PUT /users/me) cho code đang đọc từ users.
ALTER TABLE users
    ALTER COLUMN full_name TYPE VARCHAR(120),
    ALTER COLUMN timezone TYPE VARCHAR(64);

CREATE TABLE user_profiles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users (id),
    display_name VARCHAR(120) NOT NULL,
    -- Media chưa có (đợt media); luôn NULL tới lúc đó.
    avatar_media_id UUID,
    timezone VARCHAR(64) NOT NULL DEFAULT 'Asia/Ho_Chi_Minh',
    locale VARCHAR(10) NOT NULL DEFAULT 'vi-VN',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT user_profiles_user_key UNIQUE (user_id),
    CONSTRAINT user_profiles_display_name_check CHECK (btrim(display_name) <> '')
);

INSERT INTO user_profiles (user_id, display_name, timezone, created_at, updated_at)
SELECT id, full_name, timezone, created_at, updated_at FROM users;

-- ---------- health_profiles ----------
ALTER TABLE health_profiles
    DROP CONSTRAINT health_profiles_sex_check,
    DROP CONSTRAINT health_profiles_goal_check,
    DROP CONSTRAINT health_profiles_height_check,
    DROP CONSTRAINT health_profiles_weight_check,
    DROP CONSTRAINT health_profiles_activity_check;
ALTER TABLE health_profiles RENAME COLUMN weight_kg TO current_weight_kg;
ALTER TABLE health_profiles RENAME COLUMN goal TO fitness_goal;
ALTER TABLE health_profiles
    ALTER COLUMN height_cm TYPE NUMERIC(5, 2),
    ALTER COLUMN current_weight_kg TYPE NUMERIC(6, 2),
    ALTER COLUMN activity_level TYPE VARCHAR(20),
    ALTER COLUMN fitness_goal TYPE VARCHAR(30),
    ADD COLUMN gender VARCHAR(20),
    ADD COLUMN calculation_sex VARCHAR(20) NOT NULL DEFAULT 'UNSPECIFIED',
    ADD COLUMN target_weight_kg NUMERIC(6, 2),
    ADD COLUMN training_experience VARCHAR(30),
    ADD COLUMN bmi NUMERIC(6, 2),
    ADD COLUMN bmr_kcal NUMERIC(8, 2),
    ADD COLUMN tdee_kcal NUMERIC(8, 2),
    ADD COLUMN calculation_status VARCHAR(20),
    ADD COLUMN incomplete_reason VARCHAR(40),
    ADD COLUMN calculation_version VARCHAR(30),
    ADD COLUMN calculated_at TIMESTAMPTZ;

-- docs/52 D2: giới tính cũ (dùng cho BMR, chỉ MALE/FEMALE) → cả gender và calculation_sex;
-- kinh nghiệm tập chưa từng hỏi → BEGINNER; MAINTAIN đổi tên MAINTAIN_WEIGHT.
UPDATE health_profiles SET
    gender = sex,
    calculation_sex = sex,
    training_experience = 'BEGINNER',
    fitness_goal = CASE fitness_goal WHEN 'MAINTAIN' THEN 'MAINTAIN_WEIGHT' ELSE fitness_goal END;

ALTER TABLE health_profiles DROP COLUMN sex;
ALTER TABLE health_profiles
    ALTER COLUMN gender SET NOT NULL,
    ALTER COLUMN training_experience SET NOT NULL,
    ADD CONSTRAINT health_profiles_gender_check CHECK (gender IN ('MALE', 'FEMALE', 'OTHER', 'UNSPECIFIED')),
    ADD CONSTRAINT health_profiles_calculation_sex_check CHECK (calculation_sex IN ('MALE', 'FEMALE', 'UNSPECIFIED')),
    ADD CONSTRAINT health_profiles_height_check CHECK (height_cm BETWEEN 100 AND 250),
    ADD CONSTRAINT health_profiles_current_weight_check CHECK (current_weight_kg BETWEEN 30 AND 300),
    ADD CONSTRAINT health_profiles_target_weight_check
        CHECK (target_weight_kg IS NULL OR target_weight_kg BETWEEN 30 AND 300),
    ADD CONSTRAINT health_profiles_activity_check
        CHECK (activity_level IN ('SEDENTARY', 'LIGHT', 'MODERATE', 'ACTIVE', 'VERY_ACTIVE')),
    ADD CONSTRAINT health_profiles_goal_check
        CHECK (fitness_goal IN ('LOSE_WEIGHT', 'MAINTAIN_WEIGHT', 'GAIN_WEIGHT', 'GAIN_MUSCLE')),
    ADD CONSTRAINT health_profiles_experience_check
        CHECK (training_experience IN ('BEGINNER', 'INTERMEDIATE', 'ADVANCED')),
    ADD CONSTRAINT health_profiles_metrics_check
        CHECK ((bmi IS NULL OR bmi > 0) AND (bmr_kcal IS NULL OR bmr_kcal > 0) AND (tdee_kcal IS NULL OR tdee_kcal > 0)),
    ADD CONSTRAINT health_profiles_status_check
        CHECK (calculation_status IS NULL OR calculation_status IN ('COMPLETE', 'INCOMPLETE')),
    ADD CONSTRAINT health_profiles_reason_check CHECK (incomplete_reason IS NULL OR incomplete_reason IN
        ('CALCULATION_SEX_REQUIRED', 'UNSUPPORTED_AGE', 'CALORIES_BELOW_SAFETY_THRESHOLD', 'INVALID_MACRO_RESULT')),
    ADD CONSTRAINT health_profiles_status_reason_check
        CHECK ((calculation_status = 'INCOMPLETE') = (incomplete_reason IS NOT NULL));
-- bmi/calculation_status/version/calculated_at: SET NOT NULL ở V32 sau khi tính lại.

-- ---------- nutrition_targets ----------
-- Bảng cũ chỉ chứa giá trị suy ra từ health_profiles theo công thức MSJ-v1 (không có input riêng) → tạo lại
-- theo database.md §5.2; V32 tính lại từ profile bằng health-v1. Không mất dữ liệu gốc.
DROP TABLE nutrition_targets;
CREATE TABLE nutrition_targets (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users (id),
    health_profile_id UUID NOT NULL REFERENCES health_profiles (id),
    calories_kcal NUMERIC(8, 2) NOT NULL,
    protein_g NUMERIC(7, 2) NOT NULL,
    carbs_g NUMERIC(7, 2) NOT NULL,
    fat_g NUMERIC(7, 2) NOT NULL,
    calculation_version VARCHAR(30) NOT NULL,
    effective_from TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT nutrition_targets_user_key UNIQUE (user_id),
    CONSTRAINT nutrition_targets_calories_check CHECK (calories_kcal > 0),
    CONSTRAINT nutrition_targets_macro_check CHECK (protein_g >= 0 AND carbs_g >= 0 AND fat_g >= 0)
);

-- ---------- weight_logs ----------
ALTER TABLE weight_logs RENAME COLUMN log_date TO logged_date;
ALTER TABLE weight_logs ALTER COLUMN weight_kg TYPE NUMERIC(6, 2);
-- Không tạo log từ health_profiles.current_weight_kg (không biết ngày đo) và không đồng bộ profile theo log cũ:
-- v1 cố ý tách hai giá trị (BR-H02); từ đây PUT /weight-logs của ngày mới nhất mới đồng bộ profile.
