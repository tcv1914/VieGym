# 46 — Xóa giáo án và thêm giáo án mẫu (v1.4)

Trạng thái: đang làm (2026-12-06). Bỏ giới hạn "Không xóa giáo án" ở docs/16 §83.

## 1. Xóa giáo án

`DELETE /api/v1/workout-programs/{id}` → 204.

- Chỉ giáo án của chính user, không phải mẫu (`is_template`) → còn lại 404 `NOT_FOUND` (đã xóa mềm cũng 404).
- Khóa hàng `users` FOR UPDATE trước như mọi thao tác ghi giáo án (docs/16 §2).
- **Không có lịch nào** trỏ vào buổi của giáo án (kể cả buổi archived) → xóa hẳn (cascade days/exercises).
- **Có lịch** → xóa mềm: `workout_programs.deleted_at = now()` (cột mới, migration **V19**), `is_active = false`. Mọi lịch `SCHEDULED` của các buổi thuộc giáo án (mọi ngày, kể cả quá khứ) → `CANCELLED`. Lịch `COMPLETED` / `CANCELLED` và `workout_logs` giữ nguyên → lịch sử, lịch tháng, chuỗi ngày tập, PR không đổi.
- Giáo án đã xóa mềm: không xuất hiện trong `GET /workout-programs`, `GET /{id}` → 404, PUT/activate → 404, không xếp lịch được (404 cho buổi của nó), không tính vào giới hạn 20 giáo án/user. Lịch/log cũ vẫn hiển thị tên buổi/giáo án như trước (dữ liệu dòng vẫn còn).
- Xóa giáo án đang dùng → user không còn giáo án đang dùng (thẻ AI chuyển sang gợi ý, docs/45).
- `source_template_id` của giáo án user trỏ tới mẫu: không ảnh hưởng.

Mobile: trang chi tiết giáo án có nút "Xóa giáo án" (menu hoặc nút đỏ cuối trang) → hộp xác nhận: "Xóa “{tên}”? Các buổi đã xếp lịch chưa tập sẽ bị hủy. Lịch sử tập vẫn được giữ." → gọi DELETE → quay về danh sách, làm mới danh sách giáo án, lịch tuần, insight tập luyện (`trainingInsightProvider`). Không cho xóa mẫu (mẫu không có nút).

## 2. Giáo án mẫu mới (migration **V20**, seed)

Thêm 10 mẫu (ID cố định dạng `7e000000-0000-4000-8000-0000000000NN`, buổi `...0000000NN01..`), cùng quy ước V7 (bài tham chiếu theo `exercises.code`, subquery NOT NULL; ghi chú "dữ liệu minh họa đồ án, chưa được chuyên gia rà" trong mô tả). Chỉ dùng bài đang active, ưu tiên bài có ảnh và tên tiếng Việt rõ.

| # | Tên | Buổi | Dụng cụ | Đối tượng |
|---|---|---|---|---|
| 3 | Người mới — Toàn thân 2 buổi | 2 | Tạ đơn + không dụng cụ | Mới bắt đầu |
| 4 | Tại nhà không dụng cụ — 3 buổi | 3 | Không | Mọi người |
| 5 | Tạ đơn tại nhà — 4 buổi | 4 | Tạ đơn, dây | Trung bình |
| 6 | Đẩy / Kéo / Chân — 3 buổi | 3 | Phòng tập | Trung bình |
| 7 | Đẩy / Kéo / Chân — 6 buổi | 6 | Phòng tập | Nâng cao |
| 8 | Chia nhóm cơ — 5 buổi (Ngực, Lưng, Vai, Chân, Tay) | 5 | Phòng tập | Trung bình–nâng cao |
| 9 | Sức mạnh 5×5 — A/B | 2 (luân phiên, 3 lần/tuần) | Tạ đòn | Trung bình |
| 10 | Giảm mỡ — Circuit 3 buổi | 3 | Tạ đơn + không dụng cụ, nghỉ ngắn | Giảm cân |
| 11 | Mông & chân — 3 buổi | 3 | Phòng tập/tạ đơn | Ưu tiên mông-chân |
| 12 | Bụng & cardio 30 phút — 3 buổi | 3 | Không | Bổ trợ |

Mỗi buổi 4–7 bài; sets/reps/nghỉ hợp lý theo mục tiêu (sức mạnh 5×5 nghỉ 120–180 s; giảm mỡ 12–20 reps nghỉ 30–45 s; cardio tính theo reps/giây như dữ liệu hiện có cho phép, ≤ giới hạn validate của ExerciseRequest).

## 3. Danh sách bài của mẫu

Sinh từ `V20__seed_more_workout_templates.sql` (code theo `exercises.code`; `ds-*` là bài dataset V16). Định dạng: code sets×reps/nghỉ giây.

| # | Mẫu | Buổi | Bài (code sets×reps/nghỉ) |
|---|---|---|---|
| 3 | Người mới — Toàn thân 2 buổi | 1. Buổi A — Toàn thân | goblet-squat 3×10/90, push-up 3×8/60, one-arm-dumbbell-row 3×10/60, glute-bridge 3×12/60, dead-bug 3×10/45 |
|  |  | 2. Buổi B — Toàn thân | ds-0381 3×10/90, dumbbell-bench-press 3×10/90, ds-0293 3×10/60, dumbbell-shoulder-press 3×10/60, ds-0872 3×12/45 |
| 4 | Tại nhà không dụng cụ — 3 buổi | 1. Đẩy — Ngực, vai, tay sau | push-up 3×12/60, ds-0493 3×12/60, ds-1311 3×10/60, ds-0283 3×10/60, ds-0814 3×12/60, ds-0699 3×10/45 |
|  |  | 2. Chân và mông | ds-1685 4×15/60, ds-2368 3×12/60, ds-1460 3×16/60, glute-bridge 4×15/45, ds-3769 3×12/60, calf-raise 4×20/45 |
|  |  | 3. Kéo, bụng và cardio | ds-0499 3×10/60, burpee 3×10/60, mountain-climber 3×30/45, ds-0872 3×15/45, ds-0003 3×30/45, dead-bug 3×12/45, ds-0514 3×15/45 |
| 5 | Tạ đơn tại nhà — 4 buổi | 1. Đẩy — Ngực, vai, tay sau | dumbbell-bench-press 4×8/90, incline-dumbbell-press 3×10/90, dumbbell-shoulder-press 3×10/90, lateral-raise 3×12/60, overhead-dumbbell-extension 3×12/60 |
|  |  | 2. Kéo — Lưng, vai sau, tay trước | ds-0293 4×8/90, one-arm-dumbbell-row 3×10/60, reverse-fly 3×12/60, ds-0406 3×12/60, dumbbell-curl 3×10/60, hammer-curl 3×12/60 |
|  |  | 3. Chân và mông | goblet-squat 4×10/90, ds-1459 3×10/90, dumbbell-lunge 3×10/90, ds-0431 3×10/60, ds-0417 3×15/45, glute-bridge 3×15/45 |
|  |  | 4. Toàn thân với dây kháng lực | ds-1004 3×15/60, ds-3144 3×12/60, ds-0997 3×12/60, ds-1254 3×12/60, ds-0979 3×12/45, ds-1408 3×15/45 |
| 6 | Đẩy / Kéo / Chân — 3 buổi | 1. Đẩy — Ngực, vai, tay sau | barbell-bench-press 4×8/120, ds-1456 3×8/120, incline-dumbbell-press 3×10/90, lateral-raise 3×12/60, cable-pushdown 3×12/60, ds-0194 3×12/60 |
|  |  | 2. Kéo — Lưng, tay trước | barbell-deadlift 3×5/180, lat-pulldown 3×10/90, ds-0027 3×8/90, seated-cable-row 3×10/90, reverse-fly 3×12/60, cable-curl 3×12/60, hammer-curl 3×12/60 |
|  |  | 3. Chân | barbell-back-squat 4×8/150, romanian-deadlift 3×10/120, leg-press 3×12/90, ds-0585 3×12/60, lying-leg-curl 3×12/60, ds-0605 4×15/45 |
| 7 | Đẩy / Kéo / Chân — 6 buổi | 1. Đẩy A — Ngực, vai, tay sau | barbell-bench-press 4×6/150, ds-1456 3×8/120, incline-dumbbell-press 3×10/90, lateral-raise 4×12/60, cable-pushdown 3×10/60, ds-0060 3×10/60 |
|  |  | 2. Kéo A — Lưng, tay trước | barbell-deadlift 3×5/180, pull-up 4×8/120, ds-0027 3×8/90, seated-cable-row 3×10/90, ds-0378 3×12/60, ds-0031 3×10/60 |
|  |  | 3. Chân A | barbell-back-squat 4×6/180, romanian-deadlift 3×8/150, leg-press 3×12/90, lying-leg-curl 3×12/60, ds-0605 4×12/60, ds-0472 3×12/60 |
|  |  | 4. Đẩy B — Ngực, vai, tay sau | dumbbell-bench-press 4×10/90, ds-0047 3×8/120, dumbbell-shoulder-press 3×10/90, ds-0596 3×12/60, ds-0178 3×15/45, ds-0200 3×12/60 |
|  |  | 5. Kéo B — Lưng, tay trước | lat-pulldown 4×10/90, ds-0180 3×10/90, one-arm-dumbbell-row 3×10/60, ds-0238 3×12/60, ds-0203 3×12/60, hammer-curl 3×12/60, cable-curl 3×12/60 |
|  |  | 6. Chân B | ds-0042 3×8/150, ds-1459 3×10/90, dumbbell-lunge 3×10/90, ds-0585 3×12/60, ds-0599 3×12/60, ds-0594 4×15/45 |
| 8 | Chia nhóm cơ — 5 buổi (Ngực, Lưng, Vai, Chân, Tay) | 1. Ngực | barbell-bench-press 4×8/120, incline-dumbbell-press 3×10/90, ds-0577 3×10/90, ds-0171 3×12/60, ds-0188 3×12/60, push-up 3×15/45 |
|  |  | 2. Lưng | pull-up 4×8/120, ds-0027 3×8/90, lat-pulldown 3×10/90, seated-cable-row 3×10/90, ds-0238 3×12/60, ds-0573 3×12/60 |
|  |  | 3. Vai | ds-1456 4×8/120, lateral-raise 4×12/60, ds-0310 3×12/60, reverse-fly 3×12/60, ds-0437 3×10/60, ds-0406 3×12/60 |
|  |  | 4. Chân | barbell-back-squat 4×8/150, romanian-deadlift 3×10/120, leg-press 3×12/90, ds-0585 3×12/60, lying-leg-curl 3×12/60, ds-0605 4×15/45 |
|  |  | 5. Tay | dumbbell-curl 3×10/60, hammer-curl 3×12/60, ds-0070 3×10/60, cable-pushdown 3×12/60, ds-0060 3×10/60, overhead-dumbbell-extension 3×12/60 |
| 9 | Sức mạnh 5×5 — A/B | 1. Buổi A — Squat, đẩy ngực, chèo | barbell-back-squat 5×5/180, barbell-bench-press 5×5/180, ds-0027 5×5/150, ds-0060 3×10/90, ds-0031 3×10/60 |
|  |  | 2. Buổi B — Squat, đẩy vai, deadlift | barbell-back-squat 5×5/180, ds-1456 5×5/180, barbell-deadlift 1×5/180, pull-up 3×8/120, ds-0472 3×12/60 |
| 10 | Giảm mỡ — Circuit 3 buổi | 1. Circuit thân dưới và tim mạch | goblet-squat 3×15/30, dumbbell-lunge 3×12/30, ds-0514 3×15/30, glute-bridge 3×20/30, mountain-climber 3×30/30, burpee 3×12/45 |
|  |  | 2. Circuit thân trên | push-up 3×15/30, ds-0293 3×15/30, dumbbell-shoulder-press 3×15/30, lateral-raise 3×15/30, dumbbell-curl 3×15/30, ds-0814 3×15/30, dead-bug 3×16/30 |
|  |  | 3. Circuit toàn thân | ds-0413 3×15/30, ds-0300 3×15/30, one-arm-dumbbell-row 3×12/30, push-up 3×12/30, ds-0003 3×30/30, ds-3361 3×20/30, burpee 3×10/45 |
| 11 | Mông & chân — 3 buổi | 1. Mông | ds-1409 4×10/90, romanian-deadlift 3×10/120, ds-0410 3×10/60, ds-0228 3×12/60, ds-0597 3×15/45, ds-0431 3×10/60 |
|  |  | 2. Đùi trước và bắp chân | barbell-back-squat 4×8/150, leg-press 3×12/90, dumbbell-lunge 3×10/90, ds-0585 3×12/60, lying-leg-curl 3×12/60, ds-0605 4×15/45 |
|  |  | 3. Mông và đùi sau | ds-1459 4×10/90, ds-0381 3×10/90, ds-3769 3×12/60, ds-0196 3×12/60, ds-0599 3×12/60, ds-0598 3×15/45 |
| 12 | Bụng & cardio 30 phút — 3 buổi | 1. Bụng và cardio A | mountain-climber 3×30/30, ds-0274 3×20/30, ds-0872 3×15/30, dead-bug 3×12/30, ds-0687 3×20/30, burpee 3×10/45 |
|  |  | 2. Bụng và cardio B | ds-0003 3×30/30, ds-3640 3×20/30, ds-0635 3×16/30, ds-0459 3×30/30, ds-3699 3×20/30, ds-0514 3×15/45 |
|  |  | 3. Bụng và cardio C | ds-0685 3×40/30, ds-3361 3×20/30, ds-3224 3×30/30, ds-3360 3×20/30, ds-0870 3×15/30, ds-0687 3×20/30 |

## 4. Test tay (2026-12-10: đạt 7/7, người dùng báo)

| # | Bước (tài khoản phonea) | Kỳ vọng | Kết quả |
|---|---|---|---|
| 1 | Tab Giáo án → danh sách mẫu | Đủ 12 mẫu, tên đúng bảng §2 | |
| 2 | Mở 2–3 mẫu mới (vd "Sức mạnh 5×5", "Bụng & cardio") | Mỗi buổi 4–7 bài, ảnh/tên tiếng Việt hiển thị | |
| 3 | Mở một mẫu | Không có nút "Xóa giáo án" | |
| 4 | Tạo giáo án từ mẫu mới, chưa xếp lịch → Xóa → xác nhận | Hộp xác nhận đúng câu §1; quay về danh sách, giáo án biến mất | |
| 5 | Giáo án đang dùng có buổi đã tập + buổi sắp tới → Xóa | Biến khỏi danh sách; buổi sắp tới biến khỏi lịch tuần/tháng | |
| 6 | Mở Lịch sử tập, lịch tháng, chuỗi ngày, PR | Buổi đã tập trước đó vẫn còn, tên buổi giữ nguyên, chuỗi/PR không đổi | |
| 7 | Mở lại tab Tập luyện | Không còn giáo án đang dùng → thẻ "AI gợi ý giáo án" (nối sang docs/45 §10 bước 1) | |
