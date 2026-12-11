-- docs/46 §1: xóa mềm giáo án còn lịch/log tham chiếu. Hàng đã xóa luôn is_active = false
-- (service đặt cùng lúc) nên chỉ mục workout_programs_one_active_key không bị ảnh hưởng.
ALTER TABLE workout_programs ADD COLUMN deleted_at TIMESTAMPTZ NULL;
