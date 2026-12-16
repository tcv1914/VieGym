# Media mẫu cho VieGym dev

Bộ minh họa gốc gồm một ảnh phở bò dùng chung cho các biến thể phở bò, hai ảnh và hai video hoạt họa 6 giây cho Push-Up và Plank. Đây là hình minh họa, không thể hiện định lượng món ăn.

Từ thư mục gốc, chạy `py tools/catalog-demo/install.py` với Python 3, Docker, PostgreSQL dev `infra-postgres-1` đã chạy Flyway V45 và có đúng một tài khoản ADMIN. Sao lưu DB và thư mục media trước khi cài. Chỉ dùng cho dev cục bộ.

Script thêm trực tiếp bản ghi READY vào media_objects, gán uploaded_by cho quản trị viên dev duy nhất. Chỉ chọn bản ghi công khai đang hoạt động, bỏ qua các vị trí đã có tệp hoặc đang chờ tải lên. Chạy lại sau khi gỡ tệp có thể tạo lại hình minh họa mẫu. Bản ghi mới dùng object_key riêng để từng tệp có thể được gỡ độc lập trong quản trị.

Chạy backend từ thư mục backend hoặc đặt cùng VIEGYM_MEDIA_DIRECTORY cho script và backend. Thư mục mặc định là backend/.viegym-media. Nếu backend chạy trong Docker, cần gắn thư mục này vào /app/.viegym-media. Tệp mẫu trong tools không được phục vụ trực tiếp bằng HTTP.
