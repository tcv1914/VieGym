-- docs/47 B1: mức tạ dự kiến (tùy chọn) của bài trong giáo án. NULL = chưa đặt (mẫu cũ giữ NULL),
-- 0 = không dùng tạ ngoài. Cùng khoảng với workout_set_logs.weight_kg.
ALTER TABLE workout_exercises ADD COLUMN target_weight_kg NUMERIC(5,2) NULL
    CONSTRAINT workout_exercises_weight_check CHECK (target_weight_kg BETWEEN 0 AND 999.99);
