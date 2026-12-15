-- Tùy chọn người dùng, dụng cụ sở hữu, yêu thích (database.md §4.6, §4.7, §6.1, §7.1A; docs/49 §11).
-- Lệch có chủ đích: PK/FK UUID.

CREATE TABLE user_preferences (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    disliked_foods JSONB NOT NULL DEFAULT '[]',
    allergies JSONB NOT NULL DEFAULT '[]',
    dietary_constraints JSONB NOT NULL DEFAULT '[]',
    meal_preferences JSONB NOT NULL DEFAULT '{}',
    training_preferences JSONB NOT NULL DEFAULT '{}',
    preferred_training_time TIME,
    -- NULL = chưa hoàn tất chọn dụng cụ; khác NULL = đã chọn (danh sách có thể rỗng).
    equipment_onboarding_completed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT user_preferences_user_key UNIQUE (user_id),
    CONSTRAINT user_preferences_disliked_foods_check CHECK (jsonb_typeof(disliked_foods) = 'array'),
    CONSTRAINT user_preferences_allergies_check CHECK (jsonb_typeof(allergies) = 'array'),
    CONSTRAINT user_preferences_dietary_constraints_check CHECK (jsonb_typeof(dietary_constraints) = 'array'),
    CONSTRAINT user_preferences_meal_preferences_check CHECK (jsonb_typeof(meal_preferences) = 'object'),
    CONSTRAINT user_preferences_training_preferences_check CHECK (jsonb_typeof(training_preferences) = 'object')
);

CREATE TABLE user_equipment_preferences (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    equipment_id UUID NOT NULL REFERENCES equipment(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, equipment_id)
);

-- Không cascade từ users (database.md §3.3).
CREATE TABLE favorite_exercises (
    user_id UUID NOT NULL REFERENCES users(id),
    exercise_id UUID NOT NULL REFERENCES exercises(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, exercise_id)
);
CREATE INDEX favorite_exercises_exercise_idx ON favorite_exercises (exercise_id);

CREATE TABLE favorite_foods (
    user_id UUID NOT NULL REFERENCES users(id),
    food_id UUID NOT NULL REFERENCES foods(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, food_id)
);
CREATE INDEX favorite_foods_food_idx ON favorite_foods (food_id);
