-- Ân hạn dùng lại refresh token (viegym.auth.refresh-reuse-grace): mỗi token đã xoay chỉ được cấp lại
-- tối đa MỘT lần trong khoảng ân hạn (đủ cho 2 request refresh song song). Lần sau coi là dùng lại
-- token → thu hồi token family (phiên). Cột ghi thời điểm đã dùng lượt cấp lại đó.
ALTER TABLE refresh_tokens ADD COLUMN grace_reissued_at TIMESTAMPTZ;
