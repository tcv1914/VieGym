-- Món ăn theo database.md §7.1 (docs/49 §11). Lệch có chủ đích: PK UUID; cột cũ code, category_id, region,
-- revision, image_url giữ tạm (deprecated) cùng các cột API hiện tại còn dùng (name_en, serving_description,
-- data_quality, source, source_url, review_note, is_active). Nguồn gốc nhập nằm ở food_import_registry (V28).

ALTER TABLE foods RENAME COLUMN name_search TO search_name;
ALTER TABLE foods RENAME COLUMN serving_size TO serving_amount;
ALTER TABLE foods RENAME COLUMN kcal_per_serving TO calories_per_serving;
ALTER TABLE foods RENAME COLUMN protein_per_serving TO protein_g_per_serving;
ALTER TABLE foods RENAME COLUMN carbs_per_serving TO carbs_g_per_serving;
ALTER TABLE foods RENAME COLUMN fat_per_serving TO fat_g_per_serving;
ALTER TABLE foods DROP CONSTRAINT foods_serving_check;

ALTER TABLE foods
    ALTER COLUMN name TYPE VARCHAR(180),
    ALTER COLUMN search_name TYPE VARCHAR(180),
    ALTER COLUMN serving_amount TYPE NUMERIC(8, 2),
    ALTER COLUMN serving_unit TYPE VARCHAR(30),
    ALTER COLUMN calories_per_serving TYPE NUMERIC(8, 2),
    ALTER COLUMN protein_g_per_serving TYPE NUMERIC(7, 2),
    ALTER COLUMN carbs_g_per_serving TYPE NUMERIC(7, 2),
    ALTER COLUMN fat_g_per_serving TYPE NUMERIC(7, 2),
    ADD COLUMN slug VARCHAR(200),
    ADD COLUMN category VARCHAR(100),
    ADD COLUMN grams_per_serving NUMERIC(8, 2),
    ADD COLUMN data_source VARCHAR(255),
    ADD COLUMN source_note TEXT,
    ADD COLUMN is_estimated BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN visibility VARCHAR(20) NOT NULL DEFAULT 'PUBLIC',
    ADD COLUMN deleted_at TIMESTAMPTZ;

-- Nguồn chỉ công bố "1 phần" (serving_size NULL) → 1 'phần', không suy đoán gram.
UPDATE foods f SET
    grams_per_serving = CASE WHEN f.serving_unit = 'g' THEN f.serving_amount END,
    serving_amount = coalesce(f.serving_amount, 1),
    serving_unit = coalesce(f.serving_unit, 'phần'),
    -- Slug tạm theo mã nguồn; importer thay bằng slug dataset khi nhận lại món.
    slug = lower(f.code),
    category = c.name,
    is_estimated = f.data_quality <> 'SOURCED',
    visibility = CASE WHEN f.is_active THEN 'PUBLIC' ELSE 'HIDDEN' END,
    data_source = CASE WHEN f.code NOT LIKE 'ADM-%' THEN 'VIENDINHDUONG' END
FROM food_categories c
WHERE c.id = f.category_id;

ALTER TABLE foods
    ALTER COLUMN serving_amount SET NOT NULL,
    ALTER COLUMN serving_unit SET NOT NULL,
    ALTER COLUMN serving_unit SET DEFAULT 'phần',
    ALTER COLUMN slug SET NOT NULL,
    ALTER COLUMN category SET NOT NULL,
    ADD CONSTRAINT foods_slug_key UNIQUE (slug),
    ADD CONSTRAINT foods_serving_amount_check CHECK (serving_amount > 0),
    ADD CONSTRAINT foods_grams_per_serving_check CHECK (grams_per_serving > 0),
    ADD CONSTRAINT foods_visibility_check CHECK (visibility IN ('PUBLIC', 'HIDDEN'));

-- Ảnh món thuộc bản quyền nguồn (viendinhduong.vn), không dùng (docs/49 D5).
UPDATE foods SET image_url = NULL WHERE image_url IS NOT NULL;
