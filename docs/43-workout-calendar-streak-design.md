# Lịch tháng và chuỗi ngày tập — thiết kế đợt 2 (v1.2)

Tiếp nối docs/42 (v1.1). Làm mục "Lịch tháng" trong nhóm "chỉ làm nếu còn thời gian" của `pham-vi-mvp.md`
và "chuỗi ngày tập" ở docs/42 §7. Không có migration: dùng `workout_logs` (V8/V15) và `workout_schedules` (V6),
index `workout_logs_user_date_idx`, `workout_schedules_user_date_idx` đã đủ.

## 1. Tóm tắt thay đổi

| # | Tính năng | API |
|---|---|---|
| C1 | Lịch tháng: mỗi ngày trong tháng có bao nhiêu buổi đã ghi / lịch còn chờ / đã hủy | `GET /api/v1/workout-calendar?month=YYYY-MM` (mới) |
| C2 | Chuỗi ngày tập hiện tại và dài nhất | trường `streak` trong C1; thêm `training.streak` vào `GET /dashboard` |

Không đổi: lịch không có MISSED (lịch đã qua mà chưa ghi vẫn là `SCHEDULED`); mọi truy vấn lọc theo user trong token.

## 2. Quy tắc

### BR-W15 — Lịch tháng (C1)

- `month` dạng `YYYY-MM`, tùy chọn; mặc định tháng chứa hôm nay theo `users.timezone`. Sai định dạng hoặc ngoài
  `2000-01`…`2099-12` → `400 VALIDATION_ERROR`, `fieldErrors.month`.
- Khoảng = ngày 1 đến ngày cuối của tháng (`from`, `to` trong response). Không trả các ngày đệm của tuần đầu/cuối.
- Mỗi ngày đếm:
  - `logCount` — số log có `workout_date` = ngày đó (cả log theo lịch lẫn tự do); `freeLogCount` — trong đó số log tự do (`schedule_id IS NULL`).
  - `scheduledCount` / `completedCount` / `cancelledCount` — số lịch có `scheduled_date` = ngày đó theo `status` `SCHEDULED` / `COMPLETED` / `CANCELLED`.
- `days` chỉ chứa ngày có ít nhất một số đếm > 0, sắp tăng dần theo `date`.
- `summary`: tổng các số đếm trên toàn tháng, `workoutDays` = số ngày có `logCount > 0`.
- Sửa/xóa log hay hủy lịch phản ánh ngay ở lần đọc sau (tính lúc đọc, không lưu bảng riêng).

### BR-W16 — Chuỗi ngày tập (C2)

- **Ngày tập** = ngày (`workout_date`) có ít nhất một log của user, log theo lịch hay tự do như nhau. Chỉ xét ngày ≤ hôm nay (múi giờ user).
- `activeToday` = hôm nay là ngày tập.
- `current`: nếu hôm nay là ngày tập → số ngày tập liên tiếp kết thúc ở hôm nay; nếu không nhưng hôm qua là ngày tập →
  số ngày liên tiếp kết thúc ở hôm qua (chuỗi chưa đứt, còn hôm nay để giữ); còn lại → 0.
- `longest`: dãy ngày tập liên tiếp dài nhất trong toàn bộ lịch sử (luôn ≥ `current`); chưa có log → 0.
- `lastWorkoutDate`: ngày tập gần nhất ≤ hôm nay, `null` khi chưa có.
- Không phụ thuộc `month` của C1 và `date` của dashboard: luôn tính theo **hôm nay thực** (như `training.next`).
- Xóa log có thể làm đứt chuỗi; sửa log không đổi ngày tập (BR-W11) nên không ảnh hưởng.

## 3. API

### `GET /api/v1/workout-calendar?month=2026-11` — User

**200**

```json
{
  "month": "2026-11",
  "from": "2026-11-01",
  "to": "2026-11-30",
  "today": "2026-11-29",
  "days": [
    { "date": "2026-11-03", "logCount": 1, "freeLogCount": 0, "scheduledCount": 0, "completedCount": 1, "cancelledCount": 0 },
    { "date": "2026-11-30", "logCount": 0, "freeLogCount": 0, "scheduledCount": 1, "completedCount": 0, "cancelledCount": 0 }
  ],
  "summary": { "workoutDays": 1, "logCount": 1, "freeLogCount": 0, "scheduledCount": 1, "completedCount": 1, "cancelledCount": 0 },
  "streak": { "current": 0, "longest": 1, "lastWorkoutDate": "2026-11-03", "activeToday": false }
}
```

Lỗi: `400` (`month`). Chưa đăng nhập → `401`.

### `GET /dashboard` — thêm `training.streak`

Cùng shape `streak` ở trên, đặt trong `training` cạnh `today`, `week`, `next`. Luôn có mặt (chưa có log → `current = 0`, `longest = 0`, `lastWorkoutDate = null`, `activeToday = false`).

## 4. Backend

- `WorkoutCalendarService` + `WorkoutCalendarController` trong `com.viegym.backend.workout`; DTO thêm vào `dto/ScheduleDtos.java`
  hoặc file `dto/CalendarDtos.java` mới. Đếm bằng hai truy vấn gom nhóm theo ngày (logs, schedules) qua `JdbcTemplate`
  như `WorkoutStatsService`. Chuỗi: truy vấn `DISTINCT workout_date ≤ today` rồi đếm dãy liên tiếp (SQL "gaps and islands"
  hoặc duyệt trong Java — số ngày nhỏ).
- Phương thức `streak(userId)` công khai để `DashboardService` gọi (không chép công thức). `@Transactional(readOnly = true)`.
- Múi giờ: lấy "hôm nay" giống `WorkoutStatsService.today(userId)` / `WorkoutScheduleService.today(user)` (dùng `Clock` để test).

## 5. App (Flutter)

- Tab "Lịch tập" (`schedule_week_page.dart`): thêm nút mở lịch tháng (`Key('open-month')`, icon lịch) trên header, cạnh nút lịch sử.
- Màn `MonthCalendarPage` (thư mục mới `lib/features/workout/calendar/`):
  - Thẻ chuỗi (`Key('streak-card')`): "{current} ngày liên tiếp", "Dài nhất: {longest} ngày"; `current > 0 && !activeToday` →
    thêm dòng "Tập hôm nay để giữ chuỗi"; `current = 0` → "Bắt đầu chuỗi mới hôm nay".
  - Tiêu đề "Tháng M/YYYY", nút `Key('month-prev')`, `Key('month-next')`, `Key('month-today')` (ẩn khi đang ở tháng hiện tại).
  - Lưới 7 cột Thứ Hai → Chủ nhật (nhãn T2…CN), ô ngày `Key('cal-YYYY-MM-DD')`; ô đệm trước ngày 1 và sau ngày cuối để trống.
    Ngày có `logCount > 0`: nền màu nhấn (đã tập), `logCount > 1` hiện số buổi; có `scheduledCount > 0`: chấm nhỏ (còn lịch chờ);
    hôm nay: viền đậm. Ngày chỉ có lịch đã hủy không đánh dấu.
  - Dòng tóm tắt tháng: "{workoutDays} ngày tập · {logCount} buổi".
  - Chạm một ngày → bottom sheet (`Key('day-sheet')`) tải `GET /workout-schedules?from=d&to=d` và `GET /workout-logs?from=d&to=d&size=50`,
    liệt kê lịch (kèm trạng thái) và buổi đã ghi; chạm log → `LogDetailPage`, chạm lịch → `ScheduleDetailPage`; về lại thì tải lại tháng.
- Ghi/sửa/xóa log hoặc đổi lịch ở nơi khác phải làm mới lịch tháng (nối vào cơ chế `log_refresh.dart` hiện có).
- Tổng quan (`dashboard_page.dart`): trong khối tập luyện hiện chip chuỗi (`Key('dashboard-streak')`) "{current} ngày liên tiếp" khi `current > 0`.

## 6. Kiểm thử bắt buộc

Backend (integration, theo mẫu `WorkoutLogV11IntegrationTests`):
- Lịch tháng: mặc định tháng hiện tại; `month` sai (`2026-13`, `2026-1`, `1999-12`) → 400; đếm đúng log theo lịch / tự do / lịch SCHEDULED / COMPLETED / CANCELLED; ngày không có gì không xuất hiện; dữ liệu người khác không lọt vào; xóa log → số đếm giảm và lịch về SCHEDULED.
- Chuỗi: chưa log → 0/0/null/false; tập hôm nay + hôm qua → current 2, activeToday true; chỉ hôm qua và hôm kia → current 2, activeToday false; lần cuối cách 2 ngày → current 0, longest giữ; hai log cùng ngày tính một ngày; xóa log giữa chuỗi → chuỗi đứt; dashboard có `training.streak` trùng với lịch tháng.

Mobile: parse model; lưới tháng 11/2026 (ngày 1 là Chủ nhật → 6 ô đệm), đổi tháng gọi đúng `month`; đánh dấu ô đã tập/còn lịch; văn bản thẻ chuỗi ba trường hợp; bottom sheet liệt kê lịch và log của ngày; chip chuỗi trên Tổng quan.

## 6a. Test tay trên Android (10 bước)

Backend local + `adb reverse tcp:8080 tcp:8080`, APK debug mới. Tài khoản `phonea@viegym.vn` / `Matkhau123`.

| # | Bước | Kỳ vọng |
|---|---|---|
| 1 | Mở tab **Tổng quan** | Nếu đã có buổi tập hôm nay/hôm qua: chip cam "N ngày liên tiếp"; chưa có thì không có chip |
| 2 | Tab **Lịch tập** → nút lịch (cạnh nút lịch sử) | Mở "Tháng 11/2026", lưới T2…CN, ngày 1 nằm ở cột CN; ô 29/11 có viền hôm nay; không có nút "về tháng này" |
| 3 | Xem thẻ chuỗi trên đầu | "N ngày liên tiếp", "Dài nhất: M ngày"; dòng thứ ba đúng tình huống (giữ chuỗi / bắt đầu chuỗi mới) |
| 4 | Xem các ô ngày | Ngày đã có buổi tập: nền xanh, ngày có 2 buổi trở lên hiện "x2"…; ngày có lịch chưa tập: chấm nhỏ; dòng tóm tắt "X ngày tập · Y buổi" khớp |
| 5 | Chạm một ngày đã tập | Bottom sheet liệt kê lịch (kèm trạng thái) và buổi đã ghi của ngày đó |
| 6 | Chạm buổi đã ghi trong sheet → quay lại | Mở chi tiết buổi tập; quay lại vẫn đúng sheet/tháng |
| 7 | Chạm ngày trống | Sheet báo "Ngày này chưa có lịch hay buổi tập nào." |
| 8 | Nút tháng trước → tháng sau → "về tháng này" | Đổi đúng 10/2026 ↔ 12/2026, nút "về tháng này" chỉ hiện khi khác tháng hiện tại; dữ liệu tháng 10 đúng như lịch sử |
| 9 | Ghi một buổi **Tập tự do** hôm nay (nếu hôm nay chưa tập) rồi mở lại lịch tháng và Tổng quan | Ô 29/11 chuyển nền xanh; chuỗi tăng 1, dòng "Tập hôm nay để giữ chuỗi" biến mất; chip Tổng quan cập nhật |
| 10 | Xóa buổi vừa ghi ở bước 9 (chi tiết buổi → Xóa) rồi xem lại lịch tháng | Ô 29/11 về như trước, chuỗi về số cũ |

**Kết quả (2026-11-29):** test tay 10/10 đạt (người dùng báo); test tự động backend 202/202, mobile 157/157, `flutter analyze` sạch.

## 7. Ngoài đợt này

Nhắc lịch bằng thông báo, Google Login, AI tạo giáo án/thực đơn.
