# Tập tự do, sửa/xóa buổi tập, kỷ lục cá nhân và biểu đồ tiến bộ — thiết kế đợt 1 (v1.1)

Mở lại phạm vi sau feature freeze (docs/33): đợt này làm mục "PR và biểu đồ luyện tập nâng cao" trong nhóm
"chỉ làm nếu còn thời gian" của `pham-vi-mvp.md`, cộng với hai giới hạn đã công khai ở docs/18 §6
(không sửa/xóa log, không tập tự do). Nền: docs/18 (ghi buổi tập), V8. Migration mới: `V15__workout_log_v11.sql`.

## 1. Tóm tắt thay đổi

| # | Tính năng | API |
|---|---|---|
| F1 | Tập tự do: ghi buổi không gắn lịch | `POST /api/v1/workout-logs` với `scheduleId = null` |
| F2 | Sửa buổi đã ghi (thay toàn bộ bài/hiệp, ghi chú, giờ, tên buổi tự do) | `PUT /api/v1/workout-logs/{id}` |
| F3 | Xóa buổi đã ghi | `DELETE /api/v1/workout-logs/{id}` |
| F4 | Kỷ lục cá nhân (PR) đánh dấu trong chi tiết log và danh sách PR | trường `records` trong `LogDetail`; `GET /api/v1/workout-records` |
| F5 | Biểu đồ tiến bộ theo bài | `GET /api/v1/exercises/{id}/progress?from=&to=` |

Không đổi: lịch không có MISSED; snapshot tên bài/buổi; mọi truy vấn lọc theo user trong token, của người khác → 404.

## 2. Migration V15

```sql
ALTER TABLE workout_logs ALTER COLUMN program_name_snapshot DROP NOT NULL;  -- tập tự do không có giáo án
ALTER TABLE workout_logs ADD COLUMN client_request_id UUID;                 -- chống gửi lặp cho tập tự do
ALTER TABLE workout_logs ADD COLUMN revision INTEGER NOT NULL DEFAULT 1;
ALTER TABLE workout_logs ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE workout_logs ADD CONSTRAINT workout_logs_revision_check CHECK (revision >= 1);
ALTER TABLE workout_logs ADD CONSTRAINT workout_logs_client_request_key UNIQUE (user_id, client_request_id);
-- Tập tự do bắt buộc có client_request_id; log theo lịch thì không cần.
ALTER TABLE workout_logs ADD CONSTRAINT workout_logs_free_request_check
    CHECK (schedule_id IS NOT NULL OR client_request_id IS NOT NULL);
-- Truy vấn PR/tiến bộ: theo bài của một user, theo ngày.
CREATE INDEX workout_log_exercises_exercise_log_idx ON workout_log_exercises (exercise_id, workout_log_id);
```

Log cũ: `revision = 1`, `updated_at = created_at` (cập nhật trong migration).

## 3. Quy tắc

### F1 — Tập tự do (`scheduleId = null`)

| Nội dung | Quy tắc |
|---|---|
| Trường mới trong request | `clientRequestId` (UUID, **bắt buộc** khi `scheduleId` null, bị bỏ qua khi có `scheduleId`), `workoutName` (bắt buộc khi tự do, 1–100 ký tự sau khi cắt khoảng trắng; bị bỏ qua khi có lịch), `workoutDate` (tùy chọn, mặc định hôm nay theo múi giờ user; không được sau hôm nay → 400 `workoutDate`; không trước hôm nay − 30 ngày → 400) |
| Gửi lặp | Cùng `(user, clientRequestId)` đã có log → `409 WORKOUT_ALREADY_LOGGED` + `workoutLogId` (giống BR-W06). Khóa `users FOR UPDATE` trước khi kiểm tra; UNIQUE là lớp cuối |
| Bài | Phải còn hoạt động (không có "bài trong kế hoạch") → ẩn: `422 EXERCISE_INACTIVE`. Giới hạn bài/hiệp/reps/tạ như docs/18 §2 |
| Snapshot | `workout_name_snapshot` = `workoutName`; `program_name_snapshot` = null; response `programName = null` |
| Lịch | Không tạo/đổi lịch nào |

Log theo lịch giữ nguyên quy tắc docs/18.

### F2 — Sửa (`PUT /workout-logs/{id}`)

Request: `{ revision, workoutName?, startedAt?, endedAt?, note?, exercises[] }` — cấu trúc `exercises` giống POST.

| Nội dung | Quy tắc |
|---|---|
| Khóa | `users FOR UPDATE` → log `FOR UPDATE` theo id + user (không có → 404) |
| Xung đột | `revision` khác bản hiện tại → `409 VERSION_CONFLICT` + `currentRevision` (cùng mã với admin ngày 14, xem §8). Thành công: `revision + 1`, `updated_at = now` |
| Thay thế | Xóa toàn bộ bài/hiệp cũ, ghi lại theo thứ tự mảng (server đánh `orderNo`/`setNo`). Tên bài snapshot: bài đã có trong log cũ giữ tên snapshot cũ; bài mới lấy tên hiện tại |
| Bài | Bài đã có trong log cũ được giữ kể cả khi đã bị ẩn; bài mới thêm phải còn hoạt động → 422 `EXERCISE_INACTIVE` |
| Tên buổi | Chỉ log tự do được đổi `workoutName` (null = giữ tên cũ; rỗng/quá 100 ký tự → 400); log theo lịch gửi `workoutName` → bị bỏ qua |
| Ngày tập | Không đổi được (`workoutDate` không có trong PUT) |
| Thời gian, ghi chú | Như POST (null = xóa giá trị) |
| Trạng thái lịch | Không đổi (vẫn COMPLETED) |

### F3 — Xóa (`DELETE /workout-logs/{id}?revision=N`)

| Nội dung | Quy tắc |
|---|---|
| Khóa | `users` → log → lịch liên quan (nếu có) `FOR UPDATE`, cùng thứ tự với POST |
| Xung đột | `revision` sai → `409 VERSION_CONFLICT` + `currentRevision`; thiếu `revision` → 400 |
| Lịch | Log theo lịch: lịch quay về `SCHEDULED` (ghi lại được nếu ngày ≤ hôm nay). Log tự do: không có lịch |
| Kết quả | `204`. Xóa cứng log + bài + hiệp (cascade). PR được tính lại tự động (F4 tính lúc đọc) |

### F4 — Kỷ lục cá nhân

Tính **lúc đọc**, không lưu bảng riêng → sửa/xóa log không làm PR lệch.

Ba loại kỷ lục mỗi bài, chỉ xét hiệp có `weightKg > 0` (bài không tạ chỉ có `MAX_REPS`):

| Mã | Ý nghĩa | Công thức |
|---|---|---|
| `MAX_WEIGHT` | Mức tạ cao nhất từng nâng | max(`weightKg`) |
| `EST_1RM` | 1RM ước tính (Epley) | max(`weightKg × (1 + reps/30)`) chỉ với `reps ≤ 12`, làm tròn 2 số lẻ HALF_UP |
| `MAX_REPS` | Nhiều lần nhất trong một hiệp, chỉ cho bài tập không tạ | max(`reps`) trên các hiệp `weightKg = 0`, chỉ xét log mà mọi hiệp của bài đó đều `weightKg = 0` |

- **Log lập kỷ lục** khi giá trị của log đó **lớn hơn hẳn** giá trị tốt nhất của mọi log *trước nó* của cùng user cùng bài. "Trước" = `(workout_date, created_at, id)` nhỏ hơn. Lần đầu tập một bài **không** tính là kỷ lục (tránh mọi bài đều "PR" ở buổi đầu).
- `LogDetail.records`: `[{exerciseId, exerciseName, type, value, previousValue}]`, rỗng nếu không có.
- `GET /api/v1/workout-records`: kỷ lục hiện tại của user, mỗi `(bài, loại)` một dòng: `{exerciseId, exerciseName (tên hiện tại trong thư viện), type, value, achievedOn (workout_date), workoutLogId}`; sắp theo tên bài. Khi hòa, lấy log sớm nhất.
- Tính bằng SQL gom nhóm theo `exercise_id` (một truy vấn cho chi tiết log, một cho danh sách), không lặp N+1.

### F5 — Tiến bộ theo bài

`GET /api/v1/exercises/{exerciseId}/progress?from=&to=`

- Mặc định `to` = hôm nay (múi giờ user), `from` = `to − 89` ngày; tối đa 366 ngày (400 nếu vượt, như lịch sử).
- Bài không tồn tại → 404; bài bị ẩn vẫn xem được (người dùng có thể đã tập).
- Response: `{ exerciseId, exerciseName, weighted (bool: có hiệp nào weightKg > 0 trong khoảng), points: [{ workoutDate, workoutLogId, maxWeightKg, est1RmKg (null nếu không có hiệp reps ≤ 12 có tạ), volumeKg, totalReps, setCount }] }`, sắp ngày tăng dần, mỗi log một điểm.
- Chỉ dữ liệu của user hiện tại.

## 4. Thay đổi response hiện có

- `LogDetail`, `LogSummary`: thêm `revision`, `updatedAt`, `free` (= `scheduleId == null`). `programName` có thể null.
- `LogDetail`: thêm `records` (F4).
- Hợp đồng cập nhật trong docs/05 §8; quy tắc mới thêm vào docs/04 (BR-W10..W14).

## 5. App (Flutter, `lib/features/workout/log/`, thêm `lib/features/workout/progress/`)

- **Tập tự do**: nút "Tập tự do" trên tab Lịch tập (cạnh nút lịch sử). Form ghi dùng lại `log_form_page.dart` ở chế độ tự do: ô tên buổi (mặc định "Tập tự do"), chọn ngày (hôm nay hoặc tối đa 30 ngày trước), danh sách bài ban đầu rỗng, "Thêm bài" dùng lại `exercise_picker_page.dart`. `clientRequestId` sinh **một lần khi mở form**, giữ khi gửi lại. 409 `WORKOUT_ALREADY_LOGGED` → coi là đã lưu, mở log.
- **Sửa**: chi tiết log có menu "Sửa" → cùng form, nạp dữ liệu log, gửi PUT kèm `revision`. 409 `VERSION_CONFLICT` → báo "Buổi tập đã được sửa ở nơi khác", tải lại.
- **Xóa**: menu "Xóa" → hộp xác nhận (nói rõ lịch sẽ quay về "chưa tập" nếu là log theo lịch) → DELETE → quay lại, tải lại lịch sử/lịch tuần/Tổng quan.
- **PR**: chi tiết log hiện huy hiệu 🏆 cạnh bài lập kỷ lục ("Kỷ lục mới: 62,5 kg, trước 60 kg"); ngay sau khi lưu mà có kỷ lục → hộp chúc mừng. Màn "Kỷ lục cá nhân" mở từ lịch sử.
- **Biểu đồ**: chi tiết bài tập có mục "Tiến bộ của bạn": chọn chỉ số (Tạ cao nhất / 1RM ước tính / Volume / Số lần), khoảng 30/90/365 ngày; vẽ bằng `CustomPainter` theo kiểu `weight_chart.dart` (không thêm thư viện). Chạm điểm → mở log. Chưa có dữ liệu → màn trống có nút "Tập tự do".
- Số hiển thị theo vi-VN (dấu phẩy), như hiện tại.
- Lịch sử: log tự do hiện nhãn "Tự do" thay tên giáo án.

## 6. Kiểm thử bắt buộc

Backend (Spring, theo các test hiện có của `WorkoutLogService`/controller):
- Tự do: tạo OK; thiếu `clientRequestId`/`workoutName` → 400; ngày tương lai / quá 30 ngày → 400; gửi lặp → 409 + id; bài ẩn → 422; người khác không thấy.
- Sửa: OK tăng revision; revision sai → 409; giữ bài đã ẩn trong log cũ, thêm bài ẩn mới → 422; log người khác → 404; đổi tên chỉ với log tự do.
- Xóa: log theo lịch → lịch về SCHEDULED và ghi lại được; revision sai → 409; người khác → 404.
- PR: buổi đầu không có PR; buổi sau nặng hơn → MAX_WEIGHT; hòa không phải PR; xóa buổi PR → danh sách PR quay về giá trị trước; 1RM bỏ qua reps > 12; bài không tạ → MAX_REPS.
- Progress: khoảng mặc định; > 366 ngày → 400; bài không tồn tại → 404; chỉ dữ liệu của mình.
- Đồng thời: xóa và sửa cùng lúc một log → một bên 409 hoặc 404, không lỗi 500.

Mobile: test model/parse cho response mới; test draft chế độ tự do và sửa; widget test cho huy hiệu PR và biểu đồ trống.

## 7. Ngoài đợt này

Chuỗi ngày tập, nhắc lịch, AI tạo giáo án/thực đơn, mở rộng thư viện bài tập (đợt riêng).

## 8. Lệch khi cài đặt (backend)

| # | Đặc tả ban đầu | Cài đặt | Lý do |
|---|---|---|---|
| 1 | `409 REVISION_CONFLICT` "cùng mã với admin ngày 14" | `409 VERSION_CONFLICT` + `currentRevision` ở cấp gốc body lỗi (thông điệp "Buổi tập đã được sửa ở nơi khác. Hãy tải lại rồi sửa tiếp.") | Admin ngày 14 (BR-AD03, `AdminSupport.revisionConflict`) và giáo án ngày 7 thực tế dùng `VERSION_CONFLICT`; giữ một mã cho mọi xung đột phiên bản. **App phải bắt `VERSION_CONFLICT`.** §3 F2/F3 và §5 đã sửa theo |
| 2 | PUT `workoutName?` không nói khi null | Null/bỏ trường = giữ tên cũ; chuỗi rỗng → 400 | `note`/giờ null = xóa, nhưng tên buổi tự do bắt buộc nên không xóa được |
| 3 | `GET /workout-records` trả "mỗi (bài, loại) một dòng" | Bọc `{ "items": [...] }` như `/weight-logs`; sắp tên bài rồi `MAX_WEIGHT`, `EST_1RM`, `MAX_REPS`. Giá trị tốt nhất hiện tại có mặt kể cả khi mới có một log (quy tắc "lần đầu không tính" chỉ áp dụng cho `LogDetail.records`) | Dễ mở rộng; danh sách là "kỷ lục hiện tại", không phải "lần phá kỷ lục" |
| 4 | Response progress | Thêm `from`, `to` (khoảng thực tế sau khi áp mặc định). Chỉ gửi `from` → `to = from + 89`. `maxWeightKg = 0` với buổi không tạ | Theo mẫu `/weight-logs`; app vẽ trục ngày không cần tự tính mặc định |
| 5 | Kỷ lục | Mỗi loại xét riêng: "log trước" chỉ tính các log có giá trị của loại đó (vd. buổi đầu đeo tạ chống đẩy không ra `MAX_WEIGHT`). `EST_1RM` so sánh trên giá trị đã làm tròn 2 số lẻ (hòa sau làm tròn không phải kỷ lục). `MAX_REPS` trả số nguyên, hai loại kia 2 số lẻ. `LogDetail.records` sắp theo thứ tự bài trong log rồi loại; `POST`/`PUT` cũng trả `records` | Làm rõ chỗ đặc tả không nói |
| 6 | Index | Giữ index cũ `workout_log_exercises_exercise_idx (exercise_id)` của V8, thêm index mới | Không sửa/xóa đối tượng của migration cũ trong đợt này |

## 9. Kết quả kiểm thử

- Test tay trên Android (2026-11-29, backend local + `adb reverse tcp:8080`, APK debug build 11:05): **12/12 bước đạt** (người dùng báo).
- Test tự động (2026-11-29): backend 189/189, mobile 140/140.
- Sửa kèm: test `workout_test.dart` "Lịch tuần – Tải đúng tuần…" hỏng khi chạy vào Thứ Bảy/Chủ nhật (ngày hôm nay nằm ngoài màn hình test nên ListView chưa dựng) — lỗi có từ trước, không do đợt này; đã thêm `scrollUntilVisible`.

