-- Cột snapshot của mục thực đơn hẹp hơn bảng foods (V27): món admin tạo tên > 150 ký tự làm thêm vào thực đơn lỗi 500.
-- Nới đúng bằng định nghĩa cột tương ứng của foods (name 180, serving_unit 30, serving_amount/calories 8,2, macro 7,2).
ALTER TABLE meal_entries
    ALTER COLUMN food_name_snapshot TYPE VARCHAR(180),
    ALTER COLUMN serving_size_snapshot TYPE NUMERIC(8, 2),
    ALTER COLUMN serving_unit_snapshot TYPE VARCHAR(30),
    ALTER COLUMN kcal_per_serving_snapshot TYPE NUMERIC(8, 2),
    ALTER COLUMN protein_per_serving_snapshot TYPE NUMERIC(7, 2),
    ALTER COLUMN carbs_per_serving_snapshot TYPE NUMERIC(7, 2),
    ALTER COLUMN fat_per_serving_snapshot TYPE NUMERIC(7, 2);
