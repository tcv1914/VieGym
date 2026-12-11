# 47. Đánh dấu "đã ăn" trong thực đơn và màn thực hiện buổi tập (đợt v1.5)

Ngày: 2026-12-10. Yêu cầu người dùng (chủ đồ án), các lựa chọn đã chốt:
- Thực đơn: **tích từng món**, kèm nút "Đã ăn cả bữa"; chỉ tích được hôm nay và ngày đã qua; kcal "đã ăn" chỉ tính món đã tích.
- Buổi tập: **thêm mức tạ vào giáo án** (tùy chọn); màn thực hiện có danh sách bài dạng dòng (ảnh, tên, hiệp × lần, tạ), ô tích **tích nhanh + sửa được**; bấm dòng mở chi tiết động tác có bảng hiệp và nút "Hoàn thành bài".

## A. Thực đơn — món "đã ăn" (migration V21)

### A1. Dữ liệu
`ALTER TABLE meal_entries ADD COLUMN eaten_at TIMESTAMPTZ NULL;` — NULL = chưa ăn. Không thêm bảng.

### A2. API (`/api/v1/meal-plans`)
- `PUT /entries/{id}/eaten` body `{ "eaten": true|false }` → 200 `MealPlanView` cả ngày (như POST/PUT/DELETE hiện tại).
- `PUT /eaten` body `{ "date": "YYYY-MM-DD", "mealType": "LUNCH", "eaten": true }` → đánh dấu mọi món của bữa đó trong ngày; 200 `MealPlanView`. Bữa trống → 200 không đổi gì.
- Ngày (plan_date) > hôm nay theo `users.timezone` → 422 `MEAL_DATE_IN_FUTURE` ("Chỉ đánh dấu đã ăn cho hôm nay hoặc ngày đã qua"). Món của user khác / không có → 404 `NOT_FOUND` như hiện tại. Khóa hàng `users` FOR UPDATE như các thao tác ghi thực đơn khác.
- Đánh dấu lại cùng trạng thái: idempotent, giữ `eaten_at` cũ khi đã true.
- Sửa số khẩu phần (PUT /entries/{id}) không đổi `eaten_at`.

### A3. Response
- `EntryItem` thêm `eaten: boolean`, `eatenAt: Instant|null`.
- `MealPlanView` thêm `eatenTotals: Nutrients` (tổng các món đã ăn) và `eatenRemaining: Nutrients|null` (= targets − eatenTotals; null khi chưa có mục tiêu). `totals`/`remaining` giữ nghĩa cũ = kế hoạch (không phá app cũ, AI insight và test cũ).
- Dashboard `nutrition` thêm `eatenTotals`, `eatenRemaining`. Thẻ dinh dưỡng trên Tổng quan đổi số chính sang "Đã ăn X / Mục tiêu Z kcal", dòng phụ "Kế hoạch Y kcal".

### A4. Mobile (trang Thực đơn)
- Mỗi món có Checkbox bên trái (ngày tương lai: ẩn hoặc disable kèm tooltip). Đầu mỗi bữa có nút chữ "Đã ăn cả bữa" (khi bữa có món chưa tích) / "Bỏ đánh dấu" (khi tất cả đã tích).
- Thẻ tổng của ngày: thanh tiến độ theo **đã ăn**, hiển thị "Đã ăn X / Kế hoạch Y / Mục tiêu Z kcal" + macro đã ăn.
- Cập nhật lạc quan (đổi ngay trên UI, lỗi thì trả lại + snack). Sau khi tích: invalidate dashboard + nutrition insight.

### A5. Test
Backend: tích/bỏ tích, cả bữa, ngày tương lai 422, user khác 404, eatenTotals đúng với servings, sửa servings giữ eaten. Mobile: tích món cập nhật tổng đã ăn, "Đã ăn cả bữa", ngày tương lai không tích được.

## B. Màn thực hiện buổi tập (migration V22)

### B1. Dữ liệu
`ALTER TABLE workout_exercises ADD COLUMN target_weight_kg NUMERIC(5,2) NULL CHECK (target_weight_kg BETWEEN 0 AND 999.99);` NULL = chưa đặt (mẫu cũ giữ NULL). 0 = không dùng tạ ngoài.

### B2. API
- `ProgramDtos.ExerciseRequest` thêm `targetWeightKg` tùy chọn (0–999.99, tối đa 2 chữ số lẻ, cùng thông báo kiểu SetRequest). Bản sao từ mẫu và AI gợi ý giáo án: giữ NULL (AI hiện không trả tạ).
- `ExerciseItem` (chi tiết giáo án và chi tiết lịch) thêm `targetWeightKg` và `lastWeightKg` — mức tạ nặng nhất của **lần gần nhất** user ghi bài này (bất kỳ log nào, kể cả tự do), null nếu chưa từng ghi. Chỉ tính trong chi tiết lịch; chi tiết giáo án có thể trả null để khỏi tốn truy vấn.
- **API ghi buổi tập không đổi** (`POST /workout-logs` với sets reps/weightKg).

### B3. Form giáo án
Mỗi bài thêm ô "Tạ (kg)" tùy chọn cạnh hiệp/lần/nghỉ. Chi tiết giáo án hiện "3 × 10 · 20 kg" (hoặc "3 × 10" khi trống).

### B4. Màn thực hiện (thay phần thân `LogFormPage` ở chế độ theo lịch; tự do và sửa giữ nguyên)
- Đầu màn: tên buổi, ngày, đồng hồ đã tập (nếu là hôm nay), tiến độ "2/5 bài".
- Danh sách dòng: ảnh thu nhỏ (`thumbnailUrl`, lỗi ảnh → icon), tên bài, dòng phụ "3 hiệp × 10 lần · 20 kg". Tạ hiển thị: targetWeightKg → nếu null dùng lastWeightKg kèm chữ "(lần trước)" → nếu null "tự chọn".
- Ô tích bên phải: tích = bài hoàn thành, điền mọi hiệp = targetReps × tạ hiển thị. Nếu không có mức tạ nào (tự chọn) → mở màn chi tiết bài để nhập tạ thay vì tích ngay. Bỏ tích = bài không gửi lên.
- Bấm dòng → `ExerciseRunPage`: ảnh/GIF, nhóm cơ, dụng cụ, hướng dẫn (tái dùng widget của `ExerciseDetailPage`, tách ra nếu cần), bảng hiệp điền sẵn (sửa được reps/kg, thêm/bớt hiệp), thời gian nghỉ gợi ý; nút "Hoàn thành bài" → đánh dấu tích + lưu số đã sửa → quay lại danh sách. Dòng đã sửa khác kế hoạch hiện chú thích "đã chỉnh".
- Nút dưới "Lưu buổi tập (n bài)" → gửi như cũ các bài đã tích; chưa tích bài nào → nút disable. Giữ nguyên xử lý 409 WORKOUT_ALREADY_LOGGED, lỗi theo đường dẫn, giữ nháp khi lỗi mạng, huy hiệu PR sau khi lưu.

### B5. Test
Backend: lưu/đọc targetWeightKg, validate, lastWeightKg lấy đúng log gần nhất của chính user. Mobile: dòng hiện tạ đúng thứ tự ưu tiên, tích nhanh điền đủ hiệp, bài "tự chọn" mở chi tiết, sửa ở chi tiết rồi "Hoàn thành bài", lưu chỉ gửi bài đã tích.

## C. Test tay (2026-12-10: đạt 10/10, người dùng báo)

Kiểm thử tự động sau khi gộp: backend 247/247, mobile 196/196, `flutter analyze` sạch.

| # | Bước | Kỳ vọng | Kết quả |
|---|---|---|---|
| 1 | Thực đơn hôm nay có 3 món, tích 1 món | Tổng "Đã ăn" tăng đúng kcal món đó; kế hoạch không đổi | |
| 2 | "Đã ăn cả bữa" ở bữa trưa | Mọi món bữa trưa được tích | |
| 3 | Bỏ tích 1 món, mở Tổng quan | Thẻ dinh dưỡng hiện đúng "Đã ăn" | |
| 4 | Mở thực đơn ngày mai | Không tích được | |
| 5 | Sửa giáo án: đặt tạ 20 kg cho 1 bài | Chi tiết hiện "3 × 10 · 20 kg" | |
| 6 | Mở buổi tập hôm nay → Bắt đầu | Danh sách dòng có ảnh, tên, hiệp × lần, tạ | |
| 7 | Tích bài có tạ | Tích ngay, tiến độ tăng | |
| 8 | Tích bài "tự chọn" | Mở chi tiết để nhập tạ | |
| 9 | Bấm 1 dòng, sửa hiệp 3 còn 8 lần, "Hoàn thành bài" | Về danh sách, dòng đã tích + "đã chỉnh" | |
| 10 | Lưu buổi tập | Lịch chuyển hoàn thành; chi tiết log đúng số đã nhập; PR nếu có | |
