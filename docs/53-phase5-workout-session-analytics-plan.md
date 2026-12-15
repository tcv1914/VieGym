# 53 — Đợt 5 (VieGym v2): Giáo án/Lịch, Buổi tập trực tiếp, PR, Phân tích & Phục hồi

> Ngày: 2026-12-15 · Nhánh: `v2/workout` (tách từ `v2/profile` @ 10eb071) · Căn cứ: `API_specs.md` §4 (dòng 642–780), `specs.md` §4.1 (dòng 170–175), §4.2 Workout Schedule (199–208), §5.5–§5.7, §6.6 (528–545), UC-05/06/07; `database.md` §6.2–§6.3 (dòng 489–647), công thức Workout (1284–1297); `UAT.md` bước 11, 12, 13, 15
>
> Giữ: PK UUID, envelope/lỗi đợt 2, phiên/audience đợt 3, màu xanh lá nền sáng (Recovery dùng cyan `#2CC7B5` theo AI_Rules).

## 0. Hiện trạng (code cũ)

- Bảng V6/V8/V15/V19/V22: `workout_programs` (`is_template`, `is_active`, `version`, `deleted_at`), `workout_days` (`day_order`, `archived_at`), `workout_exercises` (`order_no`, `target_reps` một số, `target_weight_kg`), `workout_schedules` (`SCHEDULED/COMPLETED/CANCELLED`, `start_time`, `note`, `workout_day_id NOT NULL`), `workout_logs` (ghi tay, `schedule_id` nullable cho tập tự do, `client_request_id`, `revision`), `workout_log_exercises`, `workout_set_logs` (`reps NOT NULL ≥ 1`).
- Endpoint cũ: CRUD `/workout-programs` (+ `/activate`), `/workout-schedules`, `/workout-logs` (POST/PUT/DELETE ghi tay), `/workout-calendar`, `/workout-records` (PR tính động), `/exercises/{id}/progress`, `/progress/summary` (đợt 4).
- Chưa có: workout session, bảng `personal_records`, trạng thái `PLANNED/MISSED`, reps min/max, bài theo thời lượng, phân tích theo kỳ, phục hồi nhóm cơ.
- Mobile: `features/workout/{program,schedule,log,calendar,progress}`; luồng tập hiện tại là ghi log tay (`log_form_page`, `exercise_run_page`).

## 1. Phạm vi

| Gói | Nội dung |
|---|---|
| 5A Backend | Migration V33+ đưa schema workout về `database.md` §6.2–§6.3 (giữ UUID); program CRUD đúng contract (status, programType, days/exercises diff theo ID, reps min/max, duration, note, hidden warning, `409 DAY_HAS_PLANNED_SCHEDULES`); giáo án mẫu (PPL, Upper/Lower, Full Body) lấy theo dataset v2; schedule CRUD + sinh lịch theo thứ trong tuần + MISSED materialize + cancel trước cutoff; session start/pause/resume/finish/discard (một session active/user, idempotency, khóa dòng); finish tính volume, thời lượng, kcal ước tính, PR (bảng `personal_records`); `GET /workout-logs`, `/workout-logs/{id}`, `/personal-records`; analytics + phục hồi (D7, D8); dashboard/progress summary chuyển sang dữ liệu session (giữ shape). Gỡ endpoint ghi log tay. |
| 5B Mobile — giáo án, lịch, buổi tập | MH13 builder (chọn loại, ngày, bài, sets/reps min–max/thời lượng/nghỉ/ghi chú, cảnh báo bài ẩn/thiếu thiết bị + gợi ý thay thế); chọn mẫu; MH14 gán lịch theo thứ (T2/T4/T6…) trong N tuần + lịch tháng; MH15/16 buổi tập trực tiếp (nhập kg/reps từng hiệp, tick hoàn thành, đồng hồ nghỉ tự chạy, pause/resume, bỏ buổi, khôi phục bản nháp khi app bị tắt); MH17/18 tổng kết (volume, thời lượng, kcal, huy hiệu PR); lịch sử buổi tập. |
| 5C Mobile — phân tích | MH28 Tiến độ & Phân tích: bộ lọc Tuần này/Tháng này/3 tháng, tổng tải, % progressive overload, phân bổ Đẩy/Kéo/Chân, ma trận phục hồi nhóm cơ; danh sách PR. |

**Ngoài đợt 5:** AI gợi ý buổi tập/điều chỉnh giáo án (đợt AI), thông báo nhắc lịch (đợt 6), media bài tập (đợt 7), tập tự do không có lịch (spec không có).

## 2. Quyết định (phiên chính chốt — người dùng có thể đổi ở §6)

- D1. **Trạng thái lịch** `PLANNED/COMPLETED/MISSED/CANCELLED` (đổi `SCHEDULED` → `PLANNED`). **Cutoff** = 23:59:59 ngày `scheduledDate` theo timezone user; **grace = 4 giờ** (tới 04:00 sáng hôm sau, cho buổi tập khuya). Quá cutoff+grace mà chưa COMPLETED và không có session active → `MISSED`, materialize lười khi đọc (list/detail/dashboard/analytics) trong cùng transaction, không cần job nền. Session đang active giữ lịch ở PLANNED tới khi finish/discard; discard sau cutoff+grace → MISSED. Cancel chỉ khi chưa quá cutoff+grace, ngược lại `409 INVALID_STATE_TRANSITION`.
- D2. **Program**: `status` ACTIVE/INACTIVE/ARCHIVED thay `is_active`; DELETE = ARCHIVED + `deleted_at`. `programType` PPL/UPPER_LOWER/FULL_BODY/CUSTOM (dữ liệu cũ → CUSTOM, mẫu cũ đoán theo tên). Giữ `version` (khóa lạc quan, mở rộng có chủ đích: PUT gửi `version`, lệch → 409 `VERSION_CONFLICT`). Mẫu giáo án giữ `is_template` + `GET /workout-programs/templates` và `POST /workout-programs/templates/{id}/copy` (mở rộng: UAT 11 “dùng mẫu PPL”); seed lại 3 mẫu bằng bài của dataset v2.
- D3. **workout_exercises**: `target_reps` → `target_reps_min/max`; thêm `target_duration_seconds`, `note`; giữ unique `(day, exercise)` cũ (một bài không lặp trong buổi); giữ `target_weight_kg` (mở rộng, gợi ý tạ khởi điểm). Bài theo reps phải có reps, bài `CARDIO/MOBILITY` hoặc có duration thì phải có duration.
- D4. **Session** đúng `database.md` §6.3, thêm cột `version` (optimistic) + khóa `SELECT … FOR UPDATE` dòng schedule khi start/finish. Snapshot bài dự kiến lưu `planned_snapshot JSONB` trong session (mở rộng: để mobile khôi phục buổi đang tập dù giáo án bị sửa). Idempotency (code chưa có cơ chế chung): header `Idempotency-Key` cho start/finish, lưu cột `start_request_key`/`finish_request_key` trên session, unique theo user; retry cùng key trả resource cũ. `GET /workout-sessions/active` (mở rộng) trả session active hoặc `data:null` — để mobile vào lại buổi đang tập.
- D5. **Finish**: nhận đúng body spec; validate bài thuộc snapshot hoặc exercise PUBLIC (cho phép thêm/bỏ bài trong buổi), `setNumber` liên tục từ 1, reps 0–1000, kg 0–999.99, rpe 0–10. Hiệp `completed=false` lưu lại nhưng **không** tính volume/PR. Thời lượng = `finishedAt − startedAt − totalPausedSeconds` (đang pause thì tính tới `pausedAt`). **Kcal ước tính** (UAT 13; spec không có công thức): `kcal = MET × cânNặngHiệnTại × giờ`, MET = 5.0 cho buổi chỉ có bài sức mạnh, 7.0 nếu ≥ 50% thời lượng bài CARDIO; không có cân nặng → `null`. Không lưu cột, tính khi trả (đánh dấu `estimated: true`).
- D6. **PR**: bảng `personal_records` đúng spec, cập nhật trong transaction finish. `MAX_WEIGHT` = kg lớn nhất của hiệp hoàn thành có reps ≥ 1; `MAX_REPS` = reps lớn nhất (mọi mức tạ); `MAX_VOLUME` = reps × kg của một hiệp. Chỉ ghi khi **lớn hơn hẳn** record cũ; lần đầu tập bài cũng là PR (`previousValue=null`) — nhưng huy hiệu “PR mới” trên tổng kết chỉ hiện khi có `previousValue` (tránh buổi đầu toàn huy hiệu). Bảng lịch sử PR: mỗi lần phá lưu thêm `personal_record_events` (mở rộng nhỏ, cho `previousValue` và trang lịch sử).
- D7. **Analytics** (spec không có endpoint cho MH28 → mở rộng): `GET /progress/analytics?range=WEEK|MONTH|QUARTER` (tuần từ Thứ Hai, tháng từ ngày 1, QUARTER = 90 ngày gần nhất; theo timezone user) trả
  `{range, from, to, totals:{volumeKg, workouts, durationMinutes, completedSets}, previous:{volumeKg}, progressiveOverloadPct, split:{PUSH, PULL, LEGS, OTHER} (volumeKg + pct), volumeSeries:[{date|weekStart, volumeKg}], completion:{completed, eligible, rate}}`.
  `progressiveOverloadPct = (volume kỳ này − kỳ trước cùng độ dài) / kỳ trước × 100`, 1 chữ số; kỳ trước = 0 → `null`. Phân loại Đẩy/Kéo/Chân theo `movement_pattern`: *_PUSH → PUSH; *_PULL → PULL; SQUAT/HINGE/LUNGE/ISOLATION_LOWER → LEGS; ISOLATION_UPPER theo nhóm cơ chính (ngực/vai/tay sau → PUSH, lưng/tay trước → PULL); còn lại OTHER.
- D8. **Phục hồi nhóm cơ** — `GET /progress/recovery`: mỗi nhóm cơ chính `{muscleGroupId, name, lastTrainedAt, hoursSince, recoveryHours, recoveryPct, status}`; `recoveryHours` = 72 cho nhóm lớn (ngực, lưng, đùi trước, đùi sau, mông), 48 cho nhóm còn lại; `recoveryPct = min(100, hoursSince/recoveryHours×100)`; `status` RECOVERING (< 50%), PARTIAL (50–99%), READY (100% hoặc chưa tập trong 14 ngày → `lastTrainedAt` có thể null). Tính từ `completed_at` buổi gần nhất có hiệp hoàn thành của bài nhận nhóm cơ đó là **chính** (nhóm phụ không tính — đơn giản, giải thích được).
- D9. **Dữ liệu cũ**: mỗi `workout_logs` cũ → tạo session `COMPLETED` (started/finished lấy từ log, thiếu thì lấy `created_at`); log tập tự do (`schedule_id NULL`) → tạo schedule `COMPLETED` “Tập tự do” cùng ngày rồi gắn. Đổi tên bảng/cột về `workout_exercise_logs`, `set_number`, `completed`, `exercise_volume_kg`, `total_volume_kg`, `duration_seconds` (tính lại từ dữ liệu cũ). Backfill `personal_records` từ toàn bộ log cũ. Lịch `SCHEDULED` quá hạn → `MISSED`. Sao lưu DB dev trước khi chạy.
- D10. **Gỡ** `POST/PUT/DELETE /workout-logs` (ghi tay) và `/workout-records` (thay bằng `/personal-records`); giữ `/workout-calendar`, `/exercises/{id}/progress` (đổi nguồn sang log mới). Mobile bỏ `log_form_page`.

## 3. Contract session (để 5A và 5B làm song song)

Session (start/pause/resume/active/GET):
```json
{ "id": "uuid", "scheduleId": "uuid", "status": "IN_PROGRESS|PAUSED|COMPLETED|DISCARDED",
  "title": "Push A", "startedAt": "…Z", "pausedAt": null, "totalPausedSeconds": 0, "serverNow": "…Z",
  "exercises": [ { "exerciseId": "uuid", "name": "…", "nameVi": "…", "sortOrder": 1,
      "targetSets": 3, "targetRepsMin": 8, "targetRepsMax": 12, "targetDurationSeconds": null,
      "targetWeightKg": 40, "restSeconds": 90, "note": null, "movementPattern": "HORIZONTAL_PUSH",
      "lastPerformance": { "date": "2026-12-10", "sets": [{ "reps": 10, "weightKg": 37.5 }] } } ] }
```
Finish **201** → workout log detail:
```json
{ "workoutLogId": "uuid", "title": "…", "startedAt": "…", "completedAt": "…", "durationSeconds": 3120,
  "totalVolumeKg": 5400.00, "estimatedCaloriesKcal": 312.0, "completedSets": 15, "plannedSets": 16,
  "exercises": [ { "exerciseId": "uuid", "name": "…", "sortOrder": 1, "exerciseVolumeKg": 1200.00, "completed": true,
      "sets": [ { "setNumber": 1, "reps": 10, "weightKg": 40, "durationSeconds": null, "rpe": 7.5, "completed": true } ] } ],
  "personalRecords": [ { "exerciseId": "uuid", "exerciseName": "…", "type": "MAX_WEIGHT", "value": 42.5, "previousValue": 40, "isNew": true } ] }
```
Lỗi: `409 ACTIVE_SESSION_EXISTS` (`details.activeSessionId`), `409 INVALID_STATE_TRANSITION`, `422 VALIDATION_ERROR` (field path như `exercises[0].sets[1].reps`), `404` khi không sở hữu.
`GET /workout-logs/{id}` trả cùng shape finish. `GET /workout-logs` item: `{id, title, completedAt, durationSeconds, totalVolumeKg, completedSets, plannedSets, prCount}`.

## 4. Phân công

| Việc | Mức | Song song |
|---|---|---|
| 5A backend + migration + test (state machine, đồng thời, PR, analytics, dữ liệu cũ) | Opus (3b) — migration dữ liệu tập cũ + state machine/khóa đồng thời | ✔ |
| 5B mobile giáo án/lịch/buổi tập theo §2–§3 + test (fake API) | Sonnet | ✔ |
| 5C mobile phân tích + PR theo D7/D8 + test (fake API) | Sonnet (file riêng `features/workout/analytics`) | ✔ |
| Đối chiếu contract, sao lưu + chạy migration DB dev, thử API thật, bảng test tay, commit | phiên chính | sau cùng |

## 5. Tiến độ

| Gói | Trạng thái |
|---|---|
| 5A | xong — V33 (schema §6.2–6.3 + chuyển dữ liệu cũ + PR backfill), session/program/schedule/log/PR/analytics/recovery API; gỡ POST/PUT/DELETE /workout-logs, /workout-records; ./mvnw test 255/255 xanh (chưa chạy migration trên DB dev) |
| 5B | xong — mobile giáo án (loại, reps min–max, thời lượng, ghi chú, cảnh báo bài ẩn), xếp lịch theo thứ, buổi tập trực tiếp + nháp cục bộ + khôi phục, tổng kết PR; gỡ ghi log tay; test 210 xanh |
| 5C | xong — AnalyticsPage (MH28) + analytics/recovery API + PR đổi sang /personal-records; test fake API |

## 6. Câu hỏi cho người dùng — 2026-12-15: người dùng giữ cả 4 mặc định

1. Grace period sau nửa đêm: 4 giờ (D1)?
2. Kcal tiêu hao ước tính theo MET (D5) — chấp nhận, hay bỏ khỏi màn tổng kết?
3. Thời gian phục hồi 72 h nhóm lớn / 48 h nhóm nhỏ (D8)?
4. Gỡ hẳn ghi log tay (D10) — buổi tập chỉ tạo qua lịch + session?

## 7. Đối chiếu & kiểm tra (phiên chính, 2026-12-15)

- Lệch kế hoạch có chủ đích: migration là `V33__workout_session_v2.sql` (V32 đã dùng cho `V32__recompute_health_metrics.java`); không seed lại mẫu — giữ 12 mẫu cũ, `program_type` đoán theo tên (PPL ×2, UPPER_LOWER ×1, FULL_BODY ×2, còn lại CUSTOM); đã kiểm 238/238 bài trong mẫu đều `is_active` + `PUBLIC`. Thông tin kèm lỗi nằm ở `data.*` (mobile `ApiException.details` đã đọc `data`). Lỗi kiểu/khoảng giá trị khi finish là 400 `VALIDATION_ERROR`, lỗi nghiệp vụ 422 `SESSION_LOG_INVALID`; thêm 409 `IDEMPOTENCY_KEY_REUSED`.
- DB dev: sao lưu `F:\viegym-backups\viegym_before_v33.dump`, migrate V32 → V33 OK; 7 log cũ → 7 session COMPLETED, 12 PR backfill; lịch: 7 COMPLETED, 5 MISSED, 2 CANCELLED, 1 PLANNED.
- Smoke API thật (cổng 8081, tài khoản phonea): templates → copy 201 → generate 201 → start 201 → start lặp cùng Idempotency-Key trả cùng session → pause/resume 200 → finish 201 (volume 8000, PR 6) → finish lại 409 → logs/detail/personal-records/analytics (WEEK/MONTH/QUARTER)/recovery/summary/dashboard/calendar 200; `/workout-records` cũ 404.
- Test: backend 255/255; mobile analyze sạch, 210 test (trước đối chiếu contract).
