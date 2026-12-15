# 54 — Đợt 6 (VieGym v2): Nhật ký bữa ăn + cảnh báo macro, Trung tâm thông báo, AI Consent (đã chốt)

> Ngày: 2026-12-15 · Nhánh dự kiến: `v2/nutrition` (tách từ `v2/workout` sau khi đợt 5 commit) · Căn cứ: `API_specs.md` §5 (dòng 782–965: foods, favorite, meal-plans, meal-templates, dashboard), §6 (969–1145: AI consent/conversation/recommendation), §9 Notification (1347–1384); `specs.md` §5.9 Meal Planner (357–420), §6.7 công thức (547–569), §7–§8 AI (570–604); `database.md` §7.2–§7.5 (694–784), §8.1 (788–818), §9.2 Notification (1026–1042); `UAT.md` bước 18, 19, 20 (dòng 126–142)
>
> Giữ: PK UUID (spec ghi BIGINT — lệch có chủ đích, như đợt 1–5), envelope/lỗi đợt 2, phiên/audience đợt 3, màu xanh lá nền sáng. Thông báo **chỉ in-app/local**, không push server (spec: push là P2). Migration đợt 6 bắt đầu từ **V40** (đợt 5 dùng V33–V39).

## 0. Hiện trạng (code cũ)

- Meal: V11/V21 `meal_plans` (UNIQUE user+ngày, **không** có `nutrition_target_snapshot`), `meal_entries` (`servings` ≤ 20, snapshot dinh dưỡng **một khẩu phần**, `eaten`, `serving_size_snapshot` nullable). Endpoint cũ: `GET /meal-plans?date`, `POST /meal-plans/entries` (ngày trong body), `PUT/DELETE /entries/{id}`, `PUT /entries/{id}/eaten`, `PUT /eaten`. Chưa có: nhập gram (`inputAmount/inputUnit`), `targetSource`, `consumed/remaining` trong response, `meal_templates`, `mealSortOrder`.
- Food: V9/V10/V27 đã v2 (đợt 1–2); `GET /foods`, favorite có từ đợt 2. Dashboard (đợt 4) đã có khối `nutrition`.
- AI: `/ai/coach/chat`, `/ai/conversations`, insight (`ai/insight`), `AiContextBuilder` đọc hồ sơ + thực đơn + workout **không kiểm tra consent**. Chưa có bảng/endpoint consent, `requestedMode`, `mode` trong response, recommendation apply theo spec.
- Notification: **chưa có** gì (backend lẫn mobile; chỉ có `ruler_picker`/`coach_card` khớp từ khóa). Dashboard chưa có chuông.
- Mobile: `features/nutrition/{food,meal}` (`meal_plan_page`, `meal_entry_sheet`), `features/ai/{presentation,insight}` (chat + coach card); chưa có `features/notification`.

## 1. Phạm vi

| Gói | Nội dung |
|---|---|
| 6A Backend — bữa ăn | Migration V40: `meal_plans.nutrition_target_snapshot JSONB`, `meal_entries.input_amount/input_unit`, `meals` (bữa + `sort_order`) hoặc giữ `meal_type` trên entry (D1); API đúng spec: `GET /meal-plans?date` (target/consumed/remaining/`targetSource`), `POST /meal-plans/{date}/entries` (servingMultiplier **hoặc** gram), PUT/DELETE theo `{date}/entries/{id}`; cờ cảnh báo macro (D3); meal template CRUD + apply MERGE (D7). |
| 6B Backend — thông báo + AI consent | V41 `notifications`, `notification_preferences`; API §9 (list/read/read-all/delete/preferences) + sinh nhắc workout/uống nước/tiến độ (D4–D5); V42 `ai_consent_settings` + `ai_consent_histories`; `GET/PUT /ai/consent`; `AiContextBuilder`/insight/daily recommendation kiểm consent trước khi đọc dữ liệu (D8–D9). |
| 6C Mobile — dinh dưỡng | MH22–24: sheet thêm món (tab Phần / Gram), thanh calo + macro (còn lại, vượt), banner cảnh báo không chặn, sửa/xóa món, sao chép từ template (nếu D7 chọn làm). |
| 6D Mobile — thông báo + AI | MH41 chuông trên Header dashboard + badge chưa đọc, danh sách, đọc/đọc hết/xóa, cài đặt nhắc; lên lịch nhắc cục bộ (D5); MH30/31 màn đồng ý AI Consent (onboarding/Settings/tab AI Coach), banner đổi mode, chat theo `mode`. |

**Ngoài đợt 6:** push FCM/APNs (P2), weekly review AI (P1), preference memory, apply recommendation đa loại (đợt AI riêng), nhắc cân nặng nâng cao, media (đợt 7).

## 2. Quyết định (phiên chính chốt — người dùng có thể đổi ở §6)

- D1. **Meal schema**: giữ `meal_entries.meal_type` + thêm `sort_order` (cho nhiều snack), **không** tạo bảng `meals` riêng (bảng cũ chưa có, entry đã gom theo `meal_type`; tạo `meals` chỉ tốn migration mà UI không cần). `servings` đổi tên `serving_multiplier` NUMERIC(7,3), giữ trần ≤ 20. Snapshot dinh dưỡng giữ dạng “một khẩu phần × multiplier” (kết quả giống spec); API trả thêm các trường tổng sau multiplier.
- D2. **Nhập gram**: `inputUnit=GRAM` + `inputAmount` (0.1–5000) khi Food có `serving_size_snapshot` hợp lệ; `servingMultiplier = inputAmount / gramsPerServing` làm tròn 3 số lẻ, kiểm ≤ 20, lưu cả input gốc. Food không có gram → `422 GRAM_NOT_SUPPORTED`; mobile ẩn tab Gram (không tự ước lượng).
- D3. **Cảnh báo macro** (UAT 18: “vượt thì cảnh báo, không chặn”): server không chặn ghi; response `GET/POST` trả `warnings:[{code:"CALORIES_OVER|PROTEIN_OVER|CARBS_OVER|FAT_OVER", overBy, targetValue}]` khi `consumed > target` (calo) hoặc `> 110%` target (macro). `remaining` có thể âm. Mobile hiển thị thanh đỏ-cam + banner.
- D4. **Notification schema** đúng `database.md` §9.2 (UUID), thêm `payload JSONB` (deep link: `{route:"/workout/schedule/{id}"}`) và `dedupe_key` UNIQUE(user, dedupe_key) để idempotent. `status`: SCHEDULED/SENT/READ/CANCELLED/FAILED giữ nguyên; `read` trên bản ghi SENT, `delete` = `deleted_at` (idempotent, trả 204 cả lần hai). Mọi endpoint chỉ thao tác trên bản ghi của user, không lộ tồn tại của người khác (404).
- D5. **Sinh nhắc không có push server**: lazy + job nhẹ. (a) **Nhắc workout**: khi `GET /notifications` hoặc dashboard, nếu hôm nay có schedule `PLANNED` và chưa tạo → chèn notification `WORKOUT_REMINDER` (`dedupe_key = schedule:{id}:{date}`), `scheduled_at` = 1 giờ trước giờ tập (mặc định 17:00 nếu lịch không có giờ), tôn trọng quiet hours và `workoutEnabled`; (b) **uống nước** `HYDRATION` tối đa 1/ngày 10:00 (nếu `mealEnabled`… xem câu 3); (c) **tiến độ** `PROGRESS` khi hoàn thành buổi tập có PR hoặc hết tuần (Chủ nhật 20:00). Không cần `@Scheduled`; mobile đồng thời đặt **local notification** hệ thống (gói `flutter_local_notifications`) cho các nhắc đã `SCHEDULED` để nhắc kể cả khi app tắt — nếu người dùng đồng ý thêm gói (câu 2).
- D6. **Preferences**: `GET/PUT /notifications/preferences` đúng spec, mặc định `workoutEnabled=true, mealEnabled=true, weightEnabled=false, recommendationEnabled=true, weeklyReviewEnabled=false`, quiet 22:00–07:00, timezone lấy từ user. Tạo lười khi GET đầu tiên.
- D7. **Meal template** (spec P0 FT-MP-009 nhưng UAT 18 không đòi): làm **sau cùng trong 6A**, tách thành bước có thể cắt nếu trễ — CRUD + apply MERGE; item food ẩn trả trong `blockedItems`. Mobile 6C chỉ làm nút “Lưu thành template/Dùng template” nếu 6A xong sớm.
- D8. **AI consent**: `ai_consent_settings` UNIQUE(user) + `ai_consent_histories` (ghi cùng transaction), `consentVersion` hiện hành `v1.0` (hằng số server; gửi version khác → `422 CONSENT_VERSION_MISMATCH`), mặc định `DISABLED`, tài khoản cũ → DISABLED (không tự bật). Revoke có hiệu lực ngay với request kế tiếp.
- D9. **AI dùng consent**: `AiCoachService`, insight (`ai/insight`) và recommendation đọc consent **trước** `AiContextBuilder`. `DISABLED` → chỉ General Knowledge: prompt không có health/meal/workout/weight/preference; conversation tạo với `requestedMode=PERSONALIZED` bị server hạ về `GENERAL_KNOWLEDGE`; message gửi theo consent **tại thời điểm gửi**, response có `mode` (mobile hiện banner khi mode khác lúc tạo). Daily recommendation: consent OFF → `personalizationEnabled=false`, danh sách rỗng, không sinh thông báo AI cá nhân. Endpoint chat cũ `/ai/coach/chat` giữ làm alias cho đến khi mobile đổi sang `/ai/conversations/{id}/messages` (gỡ cuối đợt).
- D10. **API cũ meal**: chuyển sang path spec (ngày nằm trên path). Giữ `PUT /entries/{id}/eaten` và `PUT /eaten` (mở rộng, không trái spec). `consumed` tính **mọi** entry đúng spec §6.7; `eaten` chỉ là cờ hiển thị.

## 3. Contract chung (để 6A–6D làm song song)

Meal plan (GET / sau mỗi mutation):
```json
{ "id": "uuid|null", "planDate": "2026-12-16", "targetSource": "CURRENT|SNAPSHOT",
  "target": {"caloriesKcal":2200,"proteinG":130,"carbsG":270,"fatG":65},
  "consumed": {…}, "remaining": {…},
  "warnings": [ {"code":"CALORIES_OVER","overBy":120.5,"targetValue":2200} ],
  "meals": [ {"mealType":"BREAKFAST","sortOrder":1,"entries":[ {"id":"uuid","foodId":"uuid","foodName":"Phở bò","servingMultiplier":1.5,
     "inputAmount":null,"inputUnit":null,"servingSize":350,"servingUnit":"g","eaten":false,"note":null,
     "nutrition":{"caloriesKcal":675,"proteinG":37.5,"carbsG":82.5,"fatG":21},"estimated":true} ]} ] }
```
POST entry body `{mealType, mealSortOrder, foodId, servingMultiplier | (inputAmount+inputUnit:"GRAM"), note}` → **201** meal plan trên. Lỗi: `422 VALIDATION_ERROR`, `422 GRAM_NOT_SUPPORTED`, `404` food ẩn/không tồn tại.

Notification: `{id,type:"WORKOUT_REMINDER|HYDRATION|PROGRESS|SYSTEM",title,content,status,scheduledAt,sentAt,readAt,payload,createdAt}`; `GET /notifications?status&type&page&size` → `{items, page, unreadCount}`; `POST /{id}/read` → item; `POST /read-all` → `{updatedCount, unreadCount}`; `DELETE /{id}` → 204.
AI consent: `{mode:"ENABLED|DISABLED", consentVersion:"v1.0", acceptedAt, updatedAt}`; `PUT` body `{mode, consentVersion, source:"ONBOARDING|SETTINGS"}`. Message response thêm `mode` và `correlationId`.

## 4. Phân công

| Việc | Mức | Song song |
|---|---|---|
| 6A backend bữa ăn + cảnh báo + template + test (gram, làm tròn, snapshot target, tổng/âm) | Sonnet (migration đổi tên cột nhỏ, có dữ liệu cũ — dặn rõ backup) | ✔ |
| 6B backend notification + consent + test (idempotent read/delete, cô lập user, consent chặn context) | Opus (3b) — chạm bảo mật/riêng tư dữ liệu AI, consent phải chặn trước Context Builder | ✔ |
| 6C mobile dinh dưỡng theo §3 + test (fake API) | Sonnet | ✔ |
| 6D mobile thông báo + consent AI theo §3 + test (fake API) | Sonnet | ✔ |
| Đối chiếu contract, backup + chạy migration DB dev, thử API thật, bảng test tay, commit | phiên chính | sau cùng |

## 5. Tiến độ

| Gói | Trạng thái |
|---|---|
| 6A | Đã áp dụng V40 trên dev và sửa ánh xạ SMALLINT của entry và template. |
| 6B | Đã áp dụng V41–42. API thông báo sinh nhắc khi tải danh sách hoặc lưu tùy chọn. Gợi ý ngày đọc các đánh giá đã lưu khi có consent. |
| 6C | Đã thêm lưu thực đơn theo ngày thành mẫu và áp dụng MERGE, báo số món bị bỏ qua. |
| 6D | Đã nối consent vào onboarding, chuyển chat sang API hội thoại, tách lịch nhắc khỏi hộp thư đã gửi. |

### Kết quả kiểm thử ngày 15/12/2026

- Backend chạy `mvnw.cmd -o -q test` với PostgreSQL Testcontainers. Cả 261 ca trong 34 nhóm đều đạt, không bỏ qua ca nào. Chỉ tính các báo cáo Surefire của lần chạy này.
- Flutter chạy `flutter test --no-pub`, đạt 230/230. `dart analyze lib test` không phát hiện vấn đề.
- API dev V42 chạy trên localhost. Tài khoản QA đăng ký qua OTP trên Mailpit. Đã xóa các món và mẫu do kịch bản kiểm tra tạo.

| Luồng | Kết quả và phạm vi kiểm tra |
|---|---|
| Bữa ăn | API dev thêm, sửa, xóa theo phần và đối chiếu tổng với dashboard. Cả 930 món công khai trên dev đều thiếu khối lượng nên đầu vào gram trả 422 GRAM_NOT_SUPPORTED. Testcontainers dùng món có khối lượng xác định để kiểm tra quy đổi, làm tròn, sửa theo khẩu phần cũ, cảnh báo vượt mức và mục tiêu ngày cũ. |
| Mẫu | API dev lưu mẫu và áp dụng MERGE vào ngày đã có món. Kiểm thử tích hợp xác nhận bỏ qua món ẩn, tính lại lượng theo gram nếu khẩu phần thay đổi và chặn truy cập chéo tài khoản. |
| Thông báo | Kiểm thử tích hợp kiểm tra chuyển trạng thái theo giờ địa phương, giờ yên lặng, đọc và xóa lặp, 404 với tài khoản khác. Flutter kiểm tra đọc hết vẫn giữ lịch tương lai và đường dẫn buổi tập. |
| Nhắc cục bộ | Trên CPH2565 Android 15, ADB ghi nhận ID 601 trên kênh viegym_reminders khi bản thử riêng chạy nền và đã cấp quyền. Đã gỡ bản thử. Chưa thử từ chối quyền trên máy hoặc iOS. |
| AI | API dev kiểm tra chế độ khi tạo hội thoại trước và sau thay đổi quyền. Kiểm thử tích hợp dùng AI giả để quan sát dữ liệu gửi đi, xác nhận rút quyền chặn lịch sử và dữ liệu cá nhân, kiểm tra gửi lại cùng Idempotency-Key và áp dụng gợi ý theo cấu trúc thực đơn v2. |

## 6. Câu hỏi cho người dùng — 2026-12-15: người dùng giữ cả 6 mặc định

1. Cảnh báo macro (D3): calo vượt >100% target, macro vượt >110%, không chặn ghi — ổn không?
2. Nhắc ngoài app (D5): thêm gói `flutter_local_notifications` để nhắc khi app tắt, hay chỉ trung tâm thông báo trong app? Mặc định: **thêm gói** (spec nói local/in-app).
3. Nhắc uống nước: thuộc cờ nào (spec không có `hydrationEnabled`)? Mặc định: dùng `mealEnabled`, 1 lần/ngày 10:00.
4. Meal template (D7): làm luôn trong đợt 6 hay để sau? Mặc định: **làm backend, mobile tùy tiến độ**.
5. Consent AI (D8–D9): tài khoản cũ mặc định DISABLED và hỏi lại ở tab AI Coach — đồng ý? Khi DISABLED, các thẻ insight cá nhân hóa (coach card) ẩn hẳn hay hiện lời mời bật? → chốt: **hiện lời mời bật**.
6. Giữ `eaten` (D10) và `consumed` tính mọi món, đúng spec?
