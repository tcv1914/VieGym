-- v1.1 (docs/42): tập tự do, sửa/xóa log, kỷ lục cá nhân và biểu đồ tiến bộ.
-- PR/tiến bộ tính lúc đọc từ bài/hiệp đã ghi, không có bảng riêng (docs/42 §3 F4).

-- Tập tự do không gắn lịch nên không có giáo án.
ALTER TABLE workout_logs ALTER COLUMN program_name_snapshot DROP NOT NULL;
-- Chống gửi lặp cho tập tự do (log theo lịch đã có UNIQUE (schedule_id)).
ALTER TABLE workout_logs ADD COLUMN client_request_id UUID;
-- Khóa lạc quan khi sửa/xóa (409 VERSION_CONFLICT, như admin ngày 14).
ALTER TABLE workout_logs ADD COLUMN revision INTEGER NOT NULL DEFAULT 1;
ALTER TABLE workout_logs ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE workout_logs ADD CONSTRAINT workout_logs_revision_check CHECK (revision >= 1);
ALTER TABLE workout_logs ADD CONSTRAINT workout_logs_client_request_key UNIQUE (user_id, client_request_id);
-- Tập tự do bắt buộc có client_request_id; log theo lịch thì không cần.
ALTER TABLE workout_logs ADD CONSTRAINT workout_logs_free_request_check
    CHECK (schedule_id IS NOT NULL OR client_request_id IS NOT NULL);

-- Log cũ chưa từng sửa: thời điểm cập nhật là lúc tạo.
UPDATE workout_logs SET updated_at = created_at;

-- Truy vấn PR/tiến bộ: theo bài của một user, theo ngày.
CREATE INDEX workout_log_exercises_exercise_log_idx ON workout_log_exercises (exercise_id, workout_log_id);
