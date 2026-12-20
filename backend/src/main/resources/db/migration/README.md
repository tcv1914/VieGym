# Ghi chú migration (Flyway)

- Số phiên bản nhảy từ V33 lên V40 (V34-V39 không tồn tại). Không đánh số lại và không bao giờ
  điền vào V34-V39: Flyway chạy với `outOfOrder=false` nên sẽ từ chối DB đã ở phiên bản cao hơn.
- Migration mới phải có số lớn hơn số lớn nhất hiện có (hiện là V47; kiểm tra lại bằng `ls` trước khi đặt số,
  vì nhánh khác có thể đã lấy V48).
- Không sửa file migration đã áp dụng (checksum sẽ lệch).
- V32 là migration Java (`backend/src/main/java/db/migration/V32__recompute_health_metrics.java`) dùng trực tiếp
  `HealthCalculator`. Sửa công thức sau này sẽ làm DB dựng mới và DB cũ cho kết quả khác nhau. Quy tắc: nếu công thức
  `HealthCalculator` đổi, thêm một migration mới để tính lại, không dựa vào V32 (và không sửa V32).
