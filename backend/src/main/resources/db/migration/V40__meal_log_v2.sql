-- Đợt 6A (docs/54): nhật ký bữa ăn v2 — snapshot mục tiêu dinh dưỡng, nhập gram, nhiều bữa phụ
-- (sort_order), ghi chú, meal template. Dữ liệu cũ giữ nguyên: servings -> serving_multiplier.

ALTER TABLE meal_plans ADD COLUMN nutrition_target_snapshot JSONB;
-- Thực đơn cũ không có snapshot: ngày đã qua tiếp tục so với mục tiêu hiện tại (targetSource = CURRENT).

ALTER TABLE meal_entries DROP CONSTRAINT meal_entries_servings_check;
ALTER TABLE meal_entries RENAME COLUMN servings TO serving_multiplier;
ALTER TABLE meal_entries ALTER COLUMN serving_multiplier TYPE NUMERIC(7, 3);
ALTER TABLE meal_entries ADD CONSTRAINT meal_entries_serving_multiplier_check
    CHECK (serving_multiplier > 0 AND serving_multiplier <= 20);

-- Cột chỉ-đọc giữ tên cũ để truy vấn thô của module AI (sum(e.servings * ...)) chạy tiếp; bỏ khi module đó
-- chuyển sang serving_multiplier.
ALTER TABLE meal_entries ADD COLUMN servings NUMERIC(7, 3) GENERATED ALWAYS AS (serving_multiplier) STORED;

ALTER TABLE meal_entries
    ADD COLUMN input_amount NUMERIC(8, 2),
    ADD COLUMN input_unit VARCHAR(10),
    ADD COLUMN sort_order SMALLINT NOT NULL DEFAULT 1,
    ADD COLUMN note VARCHAR(200),
    ADD CONSTRAINT meal_entries_input_check CHECK (
        (input_amount IS NULL AND input_unit IS NULL)
        OR (input_amount > 0 AND input_unit = 'GRAM')),
    ADD CONSTRAINT meal_entries_sort_order_check CHECK (sort_order BETWEEN 1 AND 10);

CREATE TABLE meal_templates (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id),
    name VARCHAR(160) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX meal_templates_user_idx ON meal_templates (user_id, created_at);

CREATE TABLE meal_template_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    meal_template_id UUID NOT NULL REFERENCES meal_templates(id) ON DELETE CASCADE,
    food_id UUID NOT NULL REFERENCES foods(id),
    meal_type VARCHAR(10) NOT NULL,
    meal_sort_order SMALLINT NOT NULL DEFAULT 1,
    position INTEGER NOT NULL,
    serving_multiplier NUMERIC(7, 3) NOT NULL,
    input_amount NUMERIC(8, 2),
    input_unit VARCHAR(10),
    note VARCHAR(200),
    CONSTRAINT meal_template_items_meal_type_check CHECK (meal_type IN ('BREAKFAST', 'LUNCH', 'DINNER', 'SNACK')),
    CONSTRAINT meal_template_items_multiplier_check CHECK (serving_multiplier > 0 AND serving_multiplier <= 20),
    CONSTRAINT meal_template_items_sort_order_check CHECK (meal_sort_order BETWEEN 1 AND 10),
    CONSTRAINT meal_template_items_input_check CHECK (
        (input_amount IS NULL AND input_unit IS NULL)
        OR (input_amount > 0 AND input_unit = 'GRAM'))
);
CREATE INDEX meal_template_items_template_idx ON meal_template_items (meal_template_id, position);
CREATE INDEX meal_template_items_food_idx ON meal_template_items (food_id);
