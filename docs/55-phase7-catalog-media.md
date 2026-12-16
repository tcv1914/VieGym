# Đợt 7 · Ảnh và video danh mục

## Vận hành

Flyway V43 tạo media_objects. V44 từng ghép ảnh theo mã gốc cho 45 bài tập và 45 món ăn khi cột ảnh còn trống; V45 hoàn tác các ánh xạ đó theo chính sách tài liệu `49-dataset-v2-plan.md` D2/D5, không giữ media Gym Visual hoặc ảnh bên viendinhduong.vn. Ảnh bài tập mới có thể upload qua media_objects; ảnh cũ trong static/media/exercises không còn là nguồn minh họa hợp lệ.

Backend lưu tệp ngoài thư mục public, mặc định là .viegym-media trong thư mục làm việc. Dùng VIEGYM_MEDIA_DIRECTORY để chọn đường dẫn cố định, gắn volume tại /app/.viegym-media trên Docker và sao lưu cùng PostgreSQL. VIEGYM_MEDIA_BASE_URL là địa chỉ backend mà điện thoại truy cập được, không kèm /media. Nếu bỏ trống, backend lấy địa chỉ từ request.

Bản này dùng một tiến trình backend và ổ đĩa cục bộ. Chữ ký dùng khóa ngẫu nhiên theo tiến trình, nên cần tải lại trang khi khởi động lại. Triển khai nhiều replica cần kho dùng chung và khóa ổn định. Chưa tích hợp S3 hoặc MinIO.

## Quản trị

1. Tạo món hoặc bài tập ở trạng thái ẩn. Mở lại bản ghi đã lưu.
2. Chọn ảnh đại diện, ảnh bổ sung hoặc video hướng dẫn bài tập. Ảnh JPEG, PNG và WebP tối đa 5 MiB. Video MP4 và WebM tối đa 50 MiB. Khả năng phát phụ thuộc codec của thiết bị.
3. Mỗi tệp được lưu độc lập ngay sau khi xác nhận. Kiểm tra bản xem trước rồi bật công khai và lưu biểu mẫu. API CRUD cũ vẫn cho phép tạo công khai trực tiếp.
4. Gỡ tệp chuyển trạng thái sang ORPHANED và thu hồi truy cập. Bản ghi giữ lại tệp trên đĩa. Ảnh cũ của danh mục được dùng lại nếu không còn ảnh mới.

## API

Dùng /api/v1/admin/media cho phiên cookie quản trị có CSRF. Các thao tác upload-init, upload-complete, access-url và DELETE cũng có dưới /api/v1/media theo API_specs.md §7. ID là UUID. URL tương đối được phân giải theo origin của API.

- POST upload-init cấp PUT có chữ ký trong 5 phút. Gửi nguyên byte với Content-Type đã cấp và đúng độ dài.
- POST {id}/upload-complete đối chiếu kích thước và loại tệp. JPEG và PNG được giải mã, WebP và video được kiểm tra phần đầu container. Không chuyển mã video.
- GET {id}/access-url cấp liên kết 10 phút. Khi đọc, backend kiểm tra lại trạng thái tệp và chủ thể. Giữ kín URL xem trước.
- GET /api/v1/admin/media nhận ownerType và ownerId để liệt kê tệp READY.

## Link video YouTube của bài tập

Bài tập có thể gắn một link YouTube thay cho việc upload video. Flyway V46 thêm cột `exercises.youtube_url` (varchar 64, có ràng buộc CHECK đúng dạng chuẩn).

- Admin nhập ở ô "Video hướng dẫn trên YouTube" trong biểu mẫu bài tập. Nhận link `youtube.com/watch?v=`, `youtu.be/`, `/shorts/`, `/embed/`, `/live/` qua HTTPS; tham số thừa (như `si=`) bị bỏ. Backend chuẩn hóa về `https://www.youtube.com/watch?v=<id 11 ký tự>` và lưu dạng này.
- Link sai host, sai độ dài ID, có hai tham số `v`, không phải HTTPS hoặc có cổng/userinfo → 400 lỗi trường `youtubeUrl`.
- `PUT` không gửi `youtubeUrl` thì giữ link cũ; gửi chuỗi rỗng thì gỡ link. Thay đổi được ghi nhật ký quản trị như các trường khác.
- `GET /api/v1/exercises/{id}` và chi tiết admin trả `youtubeUrl` (null khi chưa gắn). App chỉ hiện nút "Xem hướng dẫn trên YouTube" khi link đúng dạng chuẩn và mở bằng app YouTube hoặc trình duyệt bên ngoài; không nhúng trình phát.

## Nghiệm thu trên thiết bị

Kiểm tra ảnh danh sách và chi tiết, phát và tua video, mất mạng, URL hết hạn, tệp sai MIME và vượt dung lượng. Kiểm tra tài khoản thường không thể quản trị tệp và URL công khai ngừng dùng được sau khi ẩn bản ghi hoặc gỡ tệp.
