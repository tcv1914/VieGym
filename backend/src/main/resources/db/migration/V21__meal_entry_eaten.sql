-- Đánh dấu món "đã ăn" trong thực đơn (v1.5, docs/47 §A1). NULL = chưa ăn.
ALTER TABLE meal_entries ADD COLUMN eaten_at TIMESTAMPTZ NULL;
