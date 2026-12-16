# Ảnh bài tập từ Free Exercise DB

Nguồn [yuhonas/free-exercise-db](https://github.com/yuhonas/free-exercise-db/tree/1970b4a8326c2e2f65d289aca7f9b7420fddf48e). Phiên bản cố định có 887 bài. Người dùng đã xác nhận quyền sử dụng ảnh nguồn này. Không dùng ảnh Gym Visual.

Tệp free_db.json lưu theo mã bài VieGym. Mỗi hàng gồm tên, dụng cụ, nhóm cơ, ID nguồn, SHA-256 của ảnh đầu và ảnh thứ hai. Chỉ nhập các cặp được liệt kê, không tự động ghép các tên gần giống. Hình đầu là THUMBNAIL, hình thứ hai là GALLERY. Không tạo GIF hay video.

## Cài đặt trên DB dev

Từ thư mục gốc dự án, với Python 3 và Pillow, Docker PostgreSQL dev đã chạy V45, đúng một ADMIN và thư mục media theo README.md. Sao lưu DB và thư mục media. Tạm ngừng sửa danh mục trong lúc nhập.

```powershell
New-Item -ItemType Directory -Force backend/target
curl.exe -fLsS https://codeload.github.com/yuhonas/free-exercise-db/zip/1970b4a8326c2e2f65d289aca7f9b7420fddf48e -o backend/target/free-db.zip
py tools/catalog-demo/free_db.py
py tools/catalog-demo/free_db.py --apply
```

Công cụ kiểm tra checksum chỉ mục và ảnh, giải mã JPEG, bỏ qua bài ẩn, đã đổi thông tin hoặc đã có media hoạt động. Chế độ --apply ghi tệp vào kho media cục bộ và chèn bản ghi READY trong một giao dịch với uploaded_by là ADMIN dev duy nhất. Nếu giao dịch thất bại, có thể còn tệp không được tham chiếu trên ổ đĩa. Khi chạy lại sau khi gỡ cả hai ảnh, công cụ có thể gắn lại cặp ảnh.
