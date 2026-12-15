# Hợp đồng API — VieGym MVP

## 1. Quy ước chung

> **Hợp đồng response toàn cục (v2) theo `API_specs.md` §1.4–§1.8, thay thế mô tả body ở §1.1–§1.2 và các ví dụ response bên dưới (ví dụ cũ chưa bọc envelope):**
> - Thành công: `{"success": true, "message": "OK", "data": <payload>}` (bọc tập trung bằng `ApiResponseAdvice`). 201 giữ status; 204 và body rỗng không có envelope. Phân trang: `data = {content, page, size, totalElements, totalPages, hasNext}` (đổi tên từ `items`/`totalItems`); `page` zero-based, `size` mặc định 20, tối đa 100 (vượt thì 400 `VALIDATION_ERROR`). Danh sách không phân trang vẫn là `data.items`.
> - Lỗi: `{"success": false, "code", "message", "data": null, "errors": [{"field","code","message"}], "correlationId", "timestamp"}`. `fieldErrors` cũ thành `errors` (`code` theo constraint, ví dụ `NOT_BLANK`, `POSITIVE`; lỗi nghiệp vụ theo trường dùng `INVALID`). Trường bổ sung từng nằm top-level (`workoutLogId`, `retryAfterSeconds`…) nay nằm trong `data` của lỗi. Không còn `path`. 401/403 từ Security cùng dạng.
> - Header `X-Correlation-Id`: client gửi (tối đa 100 ký tự, `[A-Za-z0-9._:-]`) hoặc server sinh UUID; luôn echo ở response và lặp lại trong body lỗi.

| Nội dung | Quy ước |
|---|---|
| Base URL | `/api/v1` |
| Định dạng | JSON UTF‑8, field `camelCase` |
| Xác thực | `Authorization: Bearer <accessToken>` cho mọi API trừ nhóm Auth công khai |
| ID | UUID dạng chuỗi |
| Ngày | `YYYY-MM-DD` (ngày theo múi giờ user) |
| Thời điểm | ISO‑8601 UTC, ví dụ `2026-10-20T03:15:00Z` |
| Số thập phân | JSON number, dấu chấm (`1.5`) |
| Quyền | **Public** — không cần token; **User** — USER hoặc ADMIN đã đăng nhập; **Admin** — chỉ ADMIN |
| Chủ sở hữu | Luôn lấy từ token; request không có `userId` (BR-G01) |

### 1.1 Lỗi

```json
{
  "code": "VALIDATION_ERROR",
  "message": "Dữ liệu không hợp lệ",
  "fieldErrors": {
    "servings": "Số khẩu phần phải lớn hơn 0"
  },
  "timestamp": "2026-10-20T03:15:00Z",
  "path": "/api/v1/meal-plans/entries"
}
```

`fieldErrors` chỉ có khi `code = VALIDATION_ERROR`. Một số lỗi có thêm field riêng (ghi ở từng API).

| HTTP | Sử dụng | `code` thường gặp |
|---|---|---|
| `200` | Đọc/cập nhật thành công | |
| `201` | Tạo thành công | |
| `204` | Xóa/đăng xuất thành công, không body | |
| `400` | Dữ liệu sai | `VALIDATION_ERROR`, `MALFORMED_JSON` |
| `401` | Chưa xác thực/token sai/hết hạn | `UNAUTHORIZED` (thiếu/sai/hết hạn access token, phiên đã thu hồi), `INVALID_CREDENTIALS`, `INVALID_REFRESH_TOKEN` |
| `403` | Thiếu quyền chức năng / tài khoản khóa | `FORBIDDEN`, `ACCOUNT_LOCKED` |
| `404` | Không tìm thấy hoặc không thuộc user | `NOT_FOUND`, `HEALTH_PROFILE_REQUIRED` |
| `409` | Xung đột dữ liệu/trạng thái | `EMAIL_ALREADY_EXISTS`, `WORKOUT_ALREADY_LOGGED`, `INVALID_STATE`, `AI_REQUEST_IN_PROGRESS` |
| `422` | Tham chiếu hợp lệ về cú pháp nhưng không dùng được | `FOOD_INACTIVE`, `EXERCISE_INACTIVE`, `MEAL_PLAN_LIMIT` (vượt giới hạn số lượng) |
| `429` | Vượt giới hạn tần suất | `RATE_LIMITED` |
| `500` | Lỗi hệ thống | `INTERNAL_ERROR` |
| `502`/`504` | AI service lỗi/timeout | `AI_UPSTREAM_ERROR`, `AI_TIMEOUT` |
| `503` | [Ngày 12] AI Coach bị tắt bằng cấu hình | `AI_DISABLED` |

### 1.2 Phân trang

Query: `page` (từ 0, mặc định 0), `size` (1–100, mặc định 20), `sort` (nếu API hỗ trợ).

```json
{
  "items": [],
  "page": 0,
  "size": 20,
  "totalItems": 57,
  "totalPages": 3,
  "hasNext": true
}
```

---

## 2. Auth

### `POST /auth/register` — Public

```json
{ "email": "minh@example.com", "password": "Matkhau123", "fullName": "Minh" }
```

**201**

```json
{ "id": "uuid", "email": "minh@example.com", "fullName": "Minh", "role": "USER" }
```

Validation: email hợp lệ ≤ 254; password BR-A02; `fullName` 1–100 sau trim.
Lỗi: `400 VALIDATION_ERROR`, `409 EMAIL_ALREADY_EXISTS`.
Đăng ký không tự đăng nhập; app gọi tiếp `/auth/login`.

### `POST /auth/login` — Public

```json
{ "email": "minh@example.com", "password": "Matkhau123" }
```

**200**

```json
{
  "accessToken": "eyJ...",
  "accessTokenExpiresIn": 900,
  "refreshToken": "opaque-random-string",
  "tokenType": "Bearer",
  "user": { "id": "uuid", "email": "minh@example.com", "fullName": "Minh", "role": "USER", "hasHealthProfile": false }
}
```

Lỗi: `400`, `401 INVALID_CREDENTIALS`, `403 ACCOUNT_LOCKED`, [ngày 17] `429 RATE_LIMITED` (BR-A09). Khi 429, response có header `Retry-After` và `details.retryAfterSeconds`; lần thử bị chặn trước khi kiểm tra mật khẩu.
`hasHealthProfile = false` → app chuyển sang màn hồ sơ sức khỏe.

### `POST /auth/refresh` — Public

```json
{ "refreshToken": "opaque-random-string" }
```

**200**: cùng cấu trúc với login (token mới, xoay vòng — BR-A04).
Lỗi: `401 INVALID_REFRESH_TOKEN` (sai, hết hạn, đã thu hồi), `403 ACCOUNT_LOCKED`.

### `POST /auth/logout` — Public

```json
{ "refreshToken": "opaque-random-string" }
```

**204**. Không cần access token (có thể đã hết hạn). Thu hồi phiên chứa refresh token trong body cùng mọi refresh token của phiên đó; access token của phiên bị từ chối ngay. Phiên trên thiết bị khác không ảnh hưởng. Token không tồn tại hoặc đã thu hồi vẫn trả 204.

### `POST /auth/forgot-password` — Public

```json
{ "email": "minh@example.com" }
```

**204** trong mọi trường hợp (BR-A06). Giới hạn 3 yêu cầu/email/giờ; [ngày 13] thêm 10 yêu cầu/IP/15 phút — vượt giới hạn vẫn 204, chỉ không gửi (BR-A08). Email gửi bất đồng bộ sau khi trả 204.

### `POST /auth/reset-password` — Public

```json
{ "email": "minh@example.com", "code": "482913", "newPassword": "Matkhau456" }
```

**204**. Lỗi: `400 VALIDATION_ERROR`, `400 INVALID_RESET_CODE` (sai/hết hạn/đã dùng/đã bị vô hiệu sau 5 lần sai — BR-A06), `429 RATE_LIMITED` (vượt giới hạn theo IP, kèm header `Retry-After`).
Không phân biệt "sai mã" với "mã đã bị vô hiệu" để tránh lộ thông tin. [Ngày 13] Email không tồn tại cũng `400 INVALID_RESET_CODE`. Không cấp token; mọi phiên cũ bị thu hồi. `newPassword` theo BR-A02 (lỗi ở `fieldErrors.newPassword`), `code` đúng 6 chữ số (`fieldErrors.code`).

### `GET /users/me` — User

**200**: `{ "id", "email", "fullName", "role", "timezone", "hasHealthProfile" }`.

---

## 3. Hồ sơ sức khỏe

### `GET /health-profile/me` — User

**200**

```json
{
  "profile": {
    "sex": "MALE",
    "dateOfBirth": "2004-05-10",
    "age": 22,
    "heightCm": 170.0,
    "weightKg": 65.0,
    "activityLevel": "MODERATE",
    "goal": "GAIN_MUSCLE",
    "updatedAt": "2026-10-20T03:15:00Z"
  },
  "targets": {
    "bmi": 22.49,
    "bmrKcal": 1607.5,
    "tdeeKcal": 2491.6,
    "targetKcal": 2791.6,
    "proteinG": 117.0,
    "carbsG": 406.4,
    "fatG": 77.5,
    "kcalFloorApplied": false,
    "formulaVersion": "MSJ-v1",
    "calculatedAt": "2026-10-20T03:15:00Z"
  }
}
```

Lỗi: `404 HEALTH_PROFILE_REQUIRED` khi chưa có hồ sơ.

### `PUT /health-profile/me` — User

Tạo mới hoặc cập nhật (idempotent).

```json
{
  "sex": "MALE",
  "dateOfBirth": "2004-05-10",
  "heightCm": 170,
  "weightKg": 65,
  "activityLevel": "MODERATE",
  "goal": "GAIN_MUSCLE"
}
```

**200**: cùng cấu trúc `GET`. Validation theo `04-business-rules.md` §3.1. Lỗi: `400 VALIDATION_ERROR` có `fieldErrors` theo trường, kể cả khi enum lạ hoặc ngày sai định dạng. Field lạ (`userId`, `bmi`, `targetKcal`…) bị bỏ qua. Cách tính: `11-health-calculation-rules.md`.

`profile.age` là tuổi hôm nay theo múi giờ user; `targets` là kết quả lúc lưu gần nhất, GET không tính lại (BR-H04).

---

## 4. Cân nặng

### `GET /weight-logs?from=YYYY-MM-DD&to=YYYY-MM-DD` — User

Mặc định 90 ngày gần nhất; khoảng tối đa 366 ngày. Sắp xếp `logDate` tăng dần (phục vụ biểu đồ), không phân trang.

**200**

```json
{ "items": [ { "id": "uuid", "logDate": "2026-10-20", "weightKg": 65.0, "note": null } ] }
```

Lỗi: `400` khi `from > to` hoặc khoảng quá dài.

### `POST /weight-logs` — User

```json
{ "logDate": "2026-10-20", "weightKg": 64.6, "note": "Sau khi ngủ dậy" }
```

**201** (tạo mới) / **200** (cập nhật cùng ngày — BR-WL01): `{ "id", "logDate", "weightKg", "note" }`.
Validation: `logDate` không ở tương lai; `weightKg` 30–300, tối đa 1 chữ số lẻ; `note` ≤ 500 (rỗng → `null`). Gửi lại cùng ngày thay cả `weightKg` và `note`. Field lạ (`userId`) bị bỏ qua.

### `DELETE /weight-logs/{id}` — User [Thêm ngày 13]

**204**. Lỗi: `404 NOT_FOUND` (không tồn tại hoặc của user khác), `400 VALIDATION_ERROR` (id sai định dạng). Không đổi hồ sơ (BR-H02).

---

## 5. Bài tập

### `GET /exercises` — User

Query (đều tùy chọn): `page`, `size`, `keyword` (≤ 100 ký tự sau chuẩn hóa; không phân biệt dấu/hoa thường, `%`/`_` được tìm như chữ thường), `muscleGroup`, `equipment`, `difficulty`. Các bộ lọc kết hợp AND; tham số rỗng = không lọc.
Chỉ trả bài `is_active` (Admin dùng API admin để xem bài ẩn). Sắp xếp theo tên bỏ dấu rồi `id`.

**200**: trang các phần tử

```json
{ "id": "uuid", "name": "Đẩy ngực với tạ đơn (Dumbbell Bench Press)", "muscleGroup": "CHEST", "equipment": "DUMBBELL", "difficulty": "BEGINNER", "thumbnailUrl": "http://…/media/exercises/0289-….jpg" }
```

Lỗi: `400 VALIDATION_ERROR` (`fieldErrors` theo tên tham số) khi enum lọc sai (phân biệt hoa/thường), `page` < 0 hoặc không phải số, `size` ngoài 1–100, `keyword` quá dài. Không có kết quả → `200` với `items` rỗng.

### `GET /exercises/{id}` — User

**200**: phần tử trên + `"instructions"`, `"commonMistakes"` (mỗi dòng một ý), `"mediaType"` (`IMAGE`/`GIF`/`VIDEO`/null), `"mediaUrl"`, `"contentSource"`, `"mediaLicense"`. App phải hiển thị `mediaLicense` cạnh media.
Lỗi: `400` khi `id` không phải UUID; `404 NOT_FOUND` khi không có hoặc bài đã ẩn.

### `GET /exercise-filters` — User

**200**: mã dùng trong query kèm nhãn hiển thị, để app không giữ bộ danh mục riêng.

```json
{ "muscleGroups": [ { "code": "CHEST", "name": "Ngực" } ], "equipment": [ { "code": "NONE", "name": "Không dụng cụ" } ], "difficulties": [ { "code": "BEGINNER", "name": "Cơ bản" } ] }
```

### Media — Public

`GET /media/exercises/{file}`: ảnh/GIF tĩnh, không cần token (Image.network không gửi Bearer). URL lấy từ `thumbnailUrl`/`mediaUrl`, không tự ghép.

---

## 6. Giáo án

### `GET /workout-programs?scope=mine|templates` — User

Mặc định `mine`. **200**: `{ "items": [ { "id", "name", "description", "isTemplate", "isActive", "dayCount" } ] }` (số lượng nhỏ, không phân trang).

### `GET /workout-programs/{id}` — User

[Ngày 7] Response có thêm `sourceTemplateId`, `version`; mỗi bài có thêm `exerciseActive` (false = bài đã bị ẩn, cần thay) và `thumbnailUrl`. Chỉ trả buổi chưa archived.

Đọc được giáo án của mình hoặc giáo án mẫu.

**200**

```json
{
  "id": "uuid",
  "name": "Full Body cơ bản",
  "description": "3 buổi/tuần cho người mới",
  "isTemplate": false,
  "isActive": true,
  "days": [
    {
      "id": "uuid",
      "dayOrder": 1,
      "name": "Buổi A",
      "exercises": [
        { "id": "uuid", "orderNo": 1, "exerciseId": "uuid", "exerciseName": "Squat với tạ đơn", "targetSets": 3, "targetReps": 10, "restSeconds": 90, "targetWeightKg": 20.00, "lastWeightKg": null }
      ]
    }
  ]
}
```

[v1.5, docs/47 B2] `targetWeightKg`: mức tạ dự kiến (kg), `null` = chưa đặt, `0` = không dùng tạ ngoài. `lastWeightKg`: luôn `null` ở chi tiết giáo án (chỉ tính ở `GET /workout-schedules/{id}`).
Lỗi: `404`.

### `POST /workout-programs` — User

Hai cách:

```json
{ "templateId": "uuid", "activate": true }
```

hoặc tự tạo:

```json
{
  "name": "Giáo án của Minh",
  "description": null,
  "activate": true,
  "days": [
    { "name": "Buổi A", "exercises": [ { "exerciseId": "uuid", "targetSets": 3, "targetReps": 10, "restSeconds": 90, "targetWeightKg": 20 } ] }
  ]
}
```

**201**: cấu trúc như `GET /workout-programs/{id}`.
Validation: có `templateId` **hoặc** `name` + `days`, không cả hai; 1–7 buổi; mỗi buổi 1–15 bài; `targetSets` 1–10, `targetReps` 1–100, `restSeconds` 0–600; `targetWeightKg` tùy chọn 0–999,99, tối đa 2 chữ số lẻ (bỏ trống/`null` = chưa đặt) [v1.5]. `dayOrder`/`orderNo` do backend gán theo thứ tự mảng.
Sao chép từ mẫu (`templateId`) và bản nháp AI gợi ý: `targetWeightKg` = `null`.
Lỗi: `400`, `404` (template không tồn tại), `422 EXERCISE_INACTIVE`.

### `PUT /workout-programs/{id}` — User

Body như tạo tự do (`name`, `description`, `activate`, `days`). Buổi có sẵn gửi kèm `id` để giữ nguyên; buổi không có trong body bị gỡ (archive nếu còn lịch tham chiếu — BR-W07).
[Ngày 7] Thêm `version` **bắt buộc** (lấy từ GET); `activate` null = giữ trạng thái.
**200**, kèm `version` mới. Lỗi: `400`, `403 FORBIDDEN` khi sửa giáo án mẫu, `404`, `409 VERSION_CONFLICT` (version cũ), `422 EXERCISE_INACTIVE`.

### `POST /workout-programs/{id}/activate` — User [Thêm ngày 7]

Kích hoạt giáo án của mình, tự tắt giáo án đang active (BR-W01); đã active thì không đổi. **200**: như GET. Lỗi: `403` (mẫu), `404`.

### `DELETE /workout-programs/{id}` — User [Thêm v1.4, docs/46 §1]

Xóa giáo án của mình. Không có lịch nào trỏ vào buổi của nó (kể cả buổi archived) → xóa hẳn; có lịch → xóa mềm (`deleted_at`, `is_active=false`), mọi lịch `SCHEDULED` của giáo án chuyển `CANCELLED`, lịch `COMPLETED` và log giữ nguyên. **204**. Lỗi: `404` (không tồn tại, của người khác, giáo án mẫu, hoặc đã xóa). Giáo án đã xóa không còn trong danh sách, GET/PUT/activate trả 404, không xếp lịch được và không tính vào giới hạn dưới.

Giới hạn MVP: 20 giáo án/user → `409 INVALID_STATE` khi tạo thêm.

---

## 7. Lịch tập

### `GET /workout-schedules?from=YYYY-MM-DD&to=YYYY-MM-DD&status=` — User

Khoảng đóng [from, to], tối đa 62 ngày; không gửi cả hai = tuần hiện tại (thứ Hai–Chủ nhật) theo múi giờ user; chỉ gửi một → 400. Sắp xếp theo ngày, giờ (null cuối), id. [Ngày 7] Response có thêm `from`, `to`; `workoutDay` có thêm `programId`, `archived`.

**200**

```json
{
  "items": [
    {
      "id": "uuid",
      "scheduledDate": "2026-10-20",
      "startTime": "18:00",
      "status": "SCHEDULED",
      "note": null,
      "workoutDay": { "id": "uuid", "name": "Buổi A", "programName": "Full Body cơ bản" },
      "workoutLogId": null
    }
  ]
}
```

### `POST /workout-schedules` — User

```json
{ "workoutDayId": "uuid", "scheduledDate": "2026-10-20", "startTime": "18:00", "note": null }
```

**201**: như `GET /workout-schedules/{id}`. Lỗi: `400` (ngày đã qua theo múi giờ user, quá 5 lịch chưa hủy/ngày), `404` (buổi không thuộc user), `409 INVALID_STATE` (buổi đã archived), `422 EXERCISE_INACTIVE` (buổi có bài bị ẩn) [Ngày 7].

### `GET /workout-schedules/{id}` — User

**200**: phần tử như trên + `"exercises"` của buổi (giống `days[].exercises`) để mở màn ghi nhận. Lỗi: `404`.
[Ngày 8] `workoutLogId` (cả danh sách và chi tiết) là id log khi lịch đã `COMPLETED`, còn lại `null`.
[v1.5, docs/47 B2] Mỗi bài có `targetWeightKg` (như giáo án) và `lastWeightKg`: mức tạ nặng nhất trong **lần gần nhất** chính user ghi bài này (mọi log, kể cả tập tự do; "gần nhất" theo `workoutDate` rồi thời điểm tạo), `null` nếu chưa từng ghi. App dùng `targetWeightKg` → `lastWeightKg` → "tự chọn" để điền sẵn màn thực hiện; API ghi buổi tập không đổi.

### `PUT /workout-schedules/{id}` — User

```json
{ "scheduledDate": "2026-10-21", "startTime": "07:00", "note": "Dời sang sáng", "status": "SCHEDULED" }
```

`status` chỉ nhận `SCHEDULED` (giữ) hoặc `CANCELLED`. **Không** nhận `COMPLETED` — hoàn thành chỉ qua `POST /workout-logs` (BR-W04).
Khi `CANCELLED` chỉ đổi trạng thái, ngày/giờ/ghi chú trong body bị bỏ qua. Đổi sang ngày khác phải là hôm nay trở đi.
**200**. Lỗi: `400` (gửi `COMPLETED`, ngày mới đã qua), `404`, `409 INVALID_STATE` (lịch đã COMPLETED/CANCELLED).

---

## 8. Workout log

[v1.1, docs/42] Thêm tập tự do, sửa/xóa log, kỷ lục cá nhân (PR) và tiến bộ theo bài. Mọi API chỉ thấy dữ liệu của user trong token; của người khác → `404`.

### `POST /workout-logs` — User

```json
{
  "scheduleId": "uuid",
  "startedAt": "2026-10-20T11:00:00Z",
  "endedAt": "2026-10-20T11:50:00Z",
  "note": "Hoàn thành buổi tập đầu tiên",
  "exercises": [
    {
      "exerciseId": "uuid",
      "sets": [
        { "reps": 10, "weightKg": 10 },
        { "reps": 10, "weightKg": 10 },
        { "reps": 8, "weightKg": 10 }
      ]
    }
  ]
}
```

**201**: cấu trúc như `GET /workout-logs/{id}`. Lịch chuyển `COMPLETED` cùng giao dịch.
Validation: 1–20 bài (không trùng `exerciseId`), mỗi bài 1–20 set; `reps` nguyên 1–1000; `weightKg` bắt buộc 0–999,99, tối đa 2 số lẻ; `startedAt`/`endedAt` tùy chọn, không ở tương lai (dung sai 5 phút), `endedAt ≥ startedAt`, ≤ 24 giờ; `note` ≤ 1000. Client không gửi `setNo`/`orderNo` (server đánh theo thứ tự mảng).
Lỗi:
- `400 VALIDATION_ERROR` — `fieldErrors` theo đường dẫn, vd. `exercises[0].sets[1].reps`
- `404` — lịch không tồn tại/không thuộc user
- `409 INVALID_STATE` — lịch đã hủy, hoặc chưa tới ngày của lịch (BR-W09)
- `409 WORKOUT_ALREADY_LOGGED` — kèm `"workoutLogId": "uuid"` ở cấp gốc body lỗi để app mở log hiện có. Áp dụng cho **mọi** lần gửi lặp, dù nội dung giống hay khác; log đã lưu không bị đổi
- `422 EXERCISE_INACTIVE` — bài ngoài buổi đã bị ẩn (bài trong buổi đã ẩn vẫn ghi được)

**Tập tự do** [v1.1, BR-W10]: gửi `scheduleId = null` (hoặc bỏ trường) kèm

```json
{ "clientRequestId": "uuid", "workoutName": "Tập tự do", "workoutDate": "2026-11-28",
  "startedAt": null, "endedAt": null, "note": null, "exercises": [ … như trên … ] }
```

- `clientRequestId` bắt buộc (sinh một lần khi mở form, giữ khi gửi lại); `workoutName` bắt buộc, 1–100 ký tự sau khi cắt khoảng trắng; `workoutDate` tùy chọn, mặc định hôm nay theo múi giờ user, từ hôm nay − 30 ngày đến hôm nay. Ba trường này bị bỏ qua khi có `scheduleId`.
- **201**: `scheduleId = null`, `free = true`, `programName = null`. Không tạo/đổi lịch nào.
- Lỗi: `400` (`fieldErrors.clientRequestId` / `workoutName` / `workoutDate`); `409 WORKOUT_ALREADY_LOGGED` + `workoutLogId` khi cùng user đã có log với `clientRequestId` đó (mọi lần gửi lặp, nội dung giống hay khác); `422 EXERCISE_INACTIVE` khi có bài đã ẩn (tập tự do không có "bài trong buổi").

Sau khi mất mạng, app xác minh bằng `GET /workout-schedules/{id}`: `workoutLogId` khác null nghĩa là đã lưu. [Ngày 8]

### `GET /workout-logs?from=&to=&page=&size=` — User

`from`/`to`: khoảng đóng theo `workoutDate`, mỗi đầu tùy chọn; gửi cả hai thì tối đa 366 ngày, `from > to` → 400. Phân trang §1.2. Sắp xếp `workoutDate` giảm dần (rồi thời điểm ghi). **200**: trang các phần tử

```json
{ "id": "uuid", "scheduleId": "uuid", "free": false, "workoutDate": "2026-10-20", "workoutName": "Buổi A", "programName": "Full Body cơ bản",
  "startedAt": "2026-10-20T11:00:00Z", "endedAt": "2026-10-20T11:50:00Z", "revision": 1, "updatedAt": "2026-10-20T11:51:02Z",
  "exerciseCount": 4, "setCount": 12, "totalReps": 120, "totalVolumeKg": 1180.00 }
```

[v1.1] `free`, `revision`, `updatedAt` mới; log tự do có `scheduleId = null`, `programName = null`.

`totalVolumeKg = Σ reps × weightKg` — chỉ tạ ngoài; bài không tạ góp 0 vào volume nhưng vẫn tính trong `totalReps`.

### `GET /workout-logs/{id}` — User

**200**

```json
{
  "id": "uuid",
  "scheduleId": "uuid",
  "workoutDate": "2026-10-20",
  "workoutName": "Buổi A",
  "programName": "Full Body cơ bản",
  "startedAt": "2026-10-20T11:00:00Z",
  "endedAt": "2026-10-20T11:50:00Z",
  "note": "Hoàn thành buổi tập đầu tiên",
  "free": false,
  "revision": 1,
  "createdAt": "2026-10-20T11:51:02Z",
  "updatedAt": "2026-10-20T11:51:02Z",
  "exerciseCount": 1, "setCount": 1, "totalReps": 10, "totalVolumeKg": 100.00,
  "exercises": [
    {
      "orderNo": 1,
      "exerciseId": "uuid",
      "exerciseName": "Squat với tạ đơn",
      "sets": [ { "setNo": 1, "reps": 10, "weightKg": 10.0 } ]
    }
  ],
  "records": [
    { "exerciseId": "uuid", "exerciseName": "Squat với tạ đơn", "type": "MAX_WEIGHT", "value": 22.50, "previousValue": 20.00 }
  ]
}
```

[v1.1] `records`: kỷ lục mà **log này** lập được (BR-W13), rỗng nếu không có; sắp theo thứ tự bài trong log rồi `MAX_WEIGHT`, `EST_1RM`, `MAX_REPS`. `value`/`previousValue` là kg (2 số lẻ) với `MAX_WEIGHT`/`EST_1RM`, số lần (số nguyên) với `MAX_REPS`. `POST`/`PUT` cũng trả `records` nên app chúc mừng ngay sau khi lưu.

Lỗi: `404`.

### `PUT /workout-logs/{id}` — User [v1.1, BR-W11]

```json
{ "revision": 1, "workoutName": "Tay ngực", "startedAt": null, "endedAt": null, "note": "Đã sửa",
  "exercises": [ { "exerciseId": "uuid", "sets": [ { "reps": 10, "weightKg": 20 } ] } ] }
```

Thay **toàn bộ** bài/hiệp theo thứ tự mảng (validation `exercises`, thời gian, ghi chú như `POST`). `startedAt`/`endedAt`/`note` null = xóa giá trị. `workoutName` chỉ áp dụng cho log tự do (null/bỏ trường = giữ tên cũ; rỗng hoặc > 100 ký tự → 400); log theo lịch bỏ qua trường này. Không đổi được `workoutDate`; lịch vẫn `COMPLETED`. Bài đã có trong log cũ giữ tên snapshot cũ và ghi được kể cả khi đã bị ẩn; bài mới thêm phải còn hoạt động.
**200**: như `GET /workout-logs/{id}`, `revision` tăng 1, `updatedAt` mới.
Lỗi: `400` (thiếu `revision` → `fieldErrors.revision`), `404`, `409 VERSION_CONFLICT` + `"currentRevision"` ở cấp gốc (revision cũ; app báo "Buổi tập đã được sửa ở nơi khác", tải lại), `422 EXERCISE_INACTIVE`.

### `DELETE /workout-logs/{id}?revision=N` — User [v1.1, BR-W12]

**204**. Xóa cứng log + bài + hiệp. Log theo lịch: lịch quay về `SCHEDULED` (`workoutLogId` của lịch thành null) và ghi lại được nếu ngày ≤ hôm nay. Kỷ lục tự tính lại.
Lỗi: `400` (thiếu `revision`), `404` (không có/không thuộc user/đã xóa), `409 VERSION_CONFLICT` + `currentRevision`.
Sửa và xóa cùng lúc một log chạy tuần tự (khóa users → log → lịch): bên sau nhận `409` hoặc `404`.

### `GET /workout-records` — User [v1.1, BR-W13]

**200**: kỷ lục hiện tại, mỗi (bài, loại) một dòng; `exerciseName` là tên hiện tại trong thư viện; sắp theo tên bài rồi loại. Hòa → log sớm nhất. Chưa có log → `items` rỗng.

```json
{ "items": [
  { "exerciseId": "uuid", "exerciseName": "Squat ôm tạ đơn (Goblet Squat)", "type": "MAX_WEIGHT", "value": 22.50,
    "achievedOn": "2026-11-28", "workoutLogId": "uuid" }
] }
```

### `GET /exercises/{exerciseId}/progress?from=&to=` — User [v1.1, BR-W14]

Mặc định `to` = hôm nay (múi giờ user), `from` = `to − 89` ngày (chỉ gửi `from` → `to = from + 89`); tối đa 366 ngày. Bài đã ẩn vẫn xem được. **200**: mỗi log có bài này một điểm, ngày tăng dần.

```json
{ "exerciseId": "uuid", "exerciseName": "Squat ôm tạ đơn (Goblet Squat)", "from": "2026-09-01", "to": "2026-11-29",
  "weighted": true,
  "points": [
    { "workoutDate": "2026-11-26", "workoutLogId": "uuid", "maxWeightKg": 20.00, "est1RmKg": 26.67,
      "volumeKg": 200.00, "totalReps": 10, "setCount": 1 }
  ] }
```

`weighted`: có hiệp nào `weightKg > 0` trong khoảng. `est1RmKg` null nếu log không có hiệp có tạ với reps ≤ 12. `maxWeightKg` = 0 với buổi không tạ.
Lỗi: `400` (`from > to`, quá 366 ngày, ngày sai định dạng), `404` bài không tồn tại.

### `GET /workout-calendar?month=` — User [v1.2, BR-W15/16]

`month` dạng `YYYY-MM`, tùy chọn (mặc định tháng chứa hôm nay theo `users.timezone`); ngoài `2000-01`…`2099-12` hoặc sai định dạng → `400 VALIDATION_ERROR`, `fieldErrors.month`. **200**:

```json
{
  "month": "2026-11", "from": "2026-11-01", "to": "2026-11-30", "today": "2026-11-29",
  "days": [
    { "date": "2026-11-03", "logCount": 1, "freeLogCount": 0, "scheduledCount": 0, "completedCount": 1, "cancelledCount": 0 },
    { "date": "2026-11-30", "logCount": 0, "freeLogCount": 0, "scheduledCount": 1, "completedCount": 0, "cancelledCount": 0 }
  ],
  "summary": { "workoutDays": 1, "logCount": 1, "freeLogCount": 0, "scheduledCount": 1, "completedCount": 1, "cancelledCount": 0 },
  "streak": { "current": 0, "longest": 1, "lastWorkoutDate": "2026-11-03", "activeToday": false }
}
```

`days` chỉ gồm ngày có ít nhất một số đếm > 0, tăng dần. `logCount` đếm theo `workout_date` (cả log theo lịch và tự do; `freeLogCount` là số log tự do); `scheduledCount`/`completedCount`/`cancelledCount` đếm lịch theo `scheduled_date` và `status`. `streak` (BR-W16) luôn tính theo hôm nay thực, không phụ thuộc `month`; `lastWorkoutDate` null khi chưa có log. Lỗi: `400` (`month`), `401`.

---

## 8b. Catalog đợt 2 (bổ sung 2026-12-15)

Contract chi tiết và quyết định nằm ở `docs/50-phase2-api-ui-plan.md` §4; mục này chỉ liệt kê điểm khác với §5 và §9 phía trên (phần cũ giữ để tương thích, sẽ gỡ cuối đợt 2).

| Endpoint | Auth | Ghi chú |
|---|---|---|
| `GET /muscle-groups`, `GET /equipment` | công khai | danh mục active theo `sort_order` |
| `GET /exercises`, `GET /exercises/{id}` | công khai, JWT tùy chọn | `q` (alias `keyword`), `muscleGroupId`, `equipmentId`, `difficulty`, `compatibleWithMyEquipment`, `sort=name,asc\|desc`; JWT không kèm `sort` → bài hợp thiết bị xếp trước. Có gửi token thì token phải hợp lệ (sai → 401) |
| `GET /exercises/{id}/alternatives` | JWT | `limit` mặc định 5, tối đa 20; trả mảng |
| `GET /favorite-exercises`, `PUT/DELETE /favorite-exercises/{id}` | JWT | PUT/DELETE idempotent, 204; PUT bài ẩn → 404 `EXERCISE_NOT_FOUND` |
| `GET/PUT /preferences`, `GET/PUT /preferences/equipment` | JWT | PUT thay toàn bộ; lỗi kiểm tra → 400 `VALIDATION_ERROR` theo từng field |
| `GET /foods`, `GET /foods/{id}`, `GET /food-categories` | JWT | shape mới `serving`, `nutritionPerServing`, `estimated`, `favorite`; ẩn → 404 `FOOD_NOT_FOUND`; `sort=name,asc\|desc` |
| `GET /favorite-foods`, `PUT/DELETE /favorite-foods/{id}` | JWT | như favorite exercise |

Đổi key có chủ đích (deprecated, gỡ cuối đợt 2): exercise `equipment` là **mảng** (enum cũ ở `legacyEquipment`); exercise detail `commonMistakes` là **mảng** (chuỗi cũ ở `commonMistakesText`); food `category` là **chuỗi tên nhóm** (`{code,name}` cũ ở `legacyCategory`). Bài/món chỉ hiển thị khi `is_active` và `visibility = PUBLIC` và `deleted_at IS NULL`; tạo giáo án/lịch/nhật ký/thực đơn mới với bài hoặc món không còn hiển thị → 422 `EXERCISE_INACTIVE` / `FOOD_INACTIVE`.

## 9. Món ăn

### `GET /foods` — User

Query: `page`, `size`, `keyword` (không phân biệt dấu, ≤ 100 ký tự), [Ngày 9] `category` (mã danh mục), `region` (`VPF`|`HAN`|`HAP`|`SFF`). Chỉ món `is_active`. Sắp theo tên bỏ dấu rồi id. Mã lọc lạ → `400 VALIDATION_ERROR`; không có kết quả → `200` `items` rỗng.

**200**: trang các phần tử

```json
{
  "id": "uuid",
  "code": "VPF-000272",
  "name": "Phở bò tái 24h",
  "category": { "code": "BANH_DA_BUN_PHO", "name": "Bánh đa, bún, phở" },
  "region": { "code": "VPF", "name": "Toàn quốc" },
  "servingDescription": "1 phần ăn theo nguồn",
  "servingSize": null,
  "servingUnit": null,
  "kcalPerServing": 314.00,
  "proteinPerServing": 18.70,
  "carbsPerServing": 47.40,
  "fatPerServing": 5.50,
  "dataQuality": "SOURCED",
  "imageUrl": "https://viendinhduong.vn/storage/app/uploads/…webp"
}
```

Mọi số dinh dưỡng là của **một khẩu phần** `servingDescription`; `servingSize`/`servingUnit` null khi nguồn không ghi khối lượng (docs/20 §2).

### `GET /foods/{id}` — User

**200**: phần tử trên + `"nameEn"`, `"source"`, `"sourceUrl"`, `"revision"`. Lỗi: `404` (bao gồm món đã ẩn).

### `GET /food-filters` — User [Ngày 9]

**200**: `{ "categories": [ { "code", "name" } ], "regions": [ { "code": "VPF", "name": "Toàn quốc" } ] }` — chỉ danh mục còn món hiển thị.

---

## 10. Thực đơn

### `GET /meal-plans?date=YYYY-MM-DD` — User

Mặc định hôm nay theo múi giờ user. Chưa có thực đơn vẫn trả **200** với bữa rỗng, tổng 0 (UC07‑A1); GET không tạo dữ liệu. Thiết kế ngày 10: `23-meal-planner-design.md`.

**200**

```json
{
  "date": "2026-10-20",
  "entryCount": 1,
  "meals": {
    "BREAKFAST": [
      {
        "id": "uuid",
        "foodId": "uuid",
        "foodName": "Phở bò",
        "mealType": "BREAKFAST",
        "servingDescription": "1 bát",
        "servingSize": 500,
        "servingUnit": "g",
        "servings": 1.5,
        "kcalPerServing": 430.0,
        "proteinPerServingG": 25.0,
        "carbsPerServingG": 55.0,
        "fatPerServingG": 12.0,
        "kcal": 645.0,
        "proteinG": 37.5,
        "carbsG": 82.5,
        "fatG": 18.0,
        "dataQuality": "SOURCED",
        "createdAt": "2026-10-20T00:30:00Z",
        "eaten": false,
        "eatenAt": null
      }
    ],
    "LUNCH": [],
    "DINNER": [],
    "SNACK": []
  },
  "mealTotals": {
    "BREAKFAST": { "kcal": 645.0, "proteinG": 37.5, "carbsG": 82.5, "fatG": 18.0 },
    "LUNCH": { "kcal": 0.0, "proteinG": 0.0, "carbsG": 0.0, "fatG": 0.0 },
    "DINNER": { "kcal": 0.0, "proteinG": 0.0, "carbsG": 0.0, "fatG": 0.0 },
    "SNACK": { "kcal": 0.0, "proteinG": 0.0, "carbsG": 0.0, "fatG": 0.0 }
  },
  "totals": { "kcal": 645.0, "proteinG": 37.5, "carbsG": 82.5, "fatG": 18.0 },
  "targets": { "kcal": 2791.6, "proteinG": 117.0, "carbsG": 406.4, "fatG": 77.5 },
  "remaining": { "kcal": 2146.6, "proteinG": 79.5, "carbsG": 323.9, "fatG": 59.5 },
  "targetsCalculatedAt": "2026-10-19T08:00:00Z",
  "eatenTotals": { "kcal": 0.0, "proteinG": 0.0, "carbsG": 0.0, "fatG": 0.0 },
  "eatenRemaining": { "kcal": 2791.6, "proteinG": 117.0, "carbsG": 406.4, "fatG": 77.5 }
}
```

`*PerServing* là snapshot một khẩu phần lúc thêm; `kcal`… của mục = `servings × snapshot`. Tổng cộng ở độ chính xác lưu trữ, làm tròn HALF_UP 2 chữ số khi trả về (NUT-BR07). `servingSize`/`servingUnit` `null` khi nguồn không ghi khối lượng (docs/20 §2).
`targets`/`remaining`/`targetsCalculatedAt` là `null` khi chưa có hồ sơ (UC07‑A8). `targets` là mục tiêu **hiện tại**, kể cả khi xem ngày cũ (NUT-BR09). `remaining` âm = vượt mục tiêu (UC07‑A7).
[v1.5, docs/47 §A] `totals`/`remaining` là theo **kế hoạch** (mọi món). `eatenTotals` chỉ cộng các món `eaten = true`; `eatenRemaining` = `targets − eatenTotals`, `null` khi chưa có mục tiêu. Mục có `eaten`/`eatenAt` (`null` khi chưa ăn).

### `POST /meal-plans/entries` — User

```json
{ "date": "2026-10-20", "mealType": "BREAKFAST", "foodId": "uuid", "servings": 1.5 }
```

**201**: toàn bộ thực đơn của ngày (cấu trúc `GET /meal-plans`), để app cập nhật tổng ngay. Mỗi lần gọi tạo một mục mới (NUT-BR08), không có khóa chống gửi lặp.
Validation: `mealType` thuộc 4 giá trị; `servings` BR-N02; `date` BR-N07 (≥ 2000-01-01, ≤ hôm nay + 7 theo múi giờ user). Các field `kcal`/macro trong body bị bỏ qua (BR-N04).
Lỗi: `400`, `404` (món không tồn tại), `422 FOOD_INACTIVE`, `422 MEAL_PLAN_LIMIT` (quá 100 mục/ngày).

### `PUT /meal-plans/entries/{id}` — User

```json
{ "servings": 2, "mealType": "LUNCH" }
```

Cả hai field tùy chọn, ít nhất một. Tính lại từ snapshot, không đọc lại món; món đã ẩn vẫn sửa được. **200**: toàn bộ thực đơn ngày. Lỗi: `400`, `404` (không tồn tại hoặc của user khác).

### `PUT /meal-plans/entries/{id}/eaten` — User

```json
{ "eaten": true }
```

Đánh dấu một món đã ăn / chưa ăn. **200**: toàn bộ thực đơn ngày. Idempotent (đã `true` thì giữ `eatenAt` cũ). Sửa `servings` không đổi trạng thái ăn. Lỗi: `400` (thiếu `eaten`), `404` (không tồn tại hoặc của user khác), `422 MEAL_DATE_IN_FUTURE` (ngày thực đơn > hôm nay theo múi giờ user).

### `PUT /meal-plans/eaten` — User

```json
{ "date": "2026-10-20", "mealType": "LUNCH", "eaten": true }
```

Đánh dấu mọi món của một bữa trong ngày. **200**: toàn bộ thực đơn ngày; bữa/ngày trống → 200, không đổi gì, không tạo dữ liệu. Lỗi: `400`, `422 MEAL_DATE_IN_FUTURE`.

### `DELETE /meal-plans/entries/{id}` — User

**200**: toàn bộ thực đơn ngày sau khi xóa (không dùng 204 vì app cần tổng mới). Thực đơn vẫn còn khi hết món (BR-N06). Lỗi: `404`.

---

## 11. Dashboard

### `GET /dashboard?date=YYYY-MM-DD` — User

**200**

```json
{
  "date": "2026-10-20",
  "timezone": "Asia/Ho_Chi_Minh",
  "health": { "hasProfile": true, "weightKg": 65.0, "heightCm": 170.0, "bmi": 22.49, "goal": "GAIN_MUSCLE", "latestWeightLog": null },
  "nutrition": {
    "entryCount": 3,
    "totals": { "kcal": 645.0, "proteinG": 37.5, "carbsG": 82.5, "fatG": 18.0 },
    "targets": { "kcal": 2791.6, "proteinG": 117.0, "carbsG": 406.4, "fatG": 77.5 },
    "remaining": { "kcal": 2146.6, "proteinG": 79.5, "carbsG": 323.9, "fatG": 59.5 },
    "targetsCalculatedAt": "2026-10-19T03:00:00Z",
    "eatenTotals": { "kcal": 300.0, "proteinG": 15.0, "carbsG": 45.0, "fatG": 6.0 },
    "eatenRemaining": { "kcal": 2491.6, "proteinG": 102.0, "carbsG": 361.4, "fatG": 71.5 }
  },
  "training": {
    "today": [ { "scheduleId": "uuid", "scheduledDate": "2026-10-20", "startTime": "18:00", "name": "Buổi A", "programName": "Full Body", "status": "COMPLETED", "workoutLogId": "uuid" } ],
    "week": { "from": "2026-10-19", "to": "2026-10-25", "scheduled": 3, "completed": 1, "cancelled": 0 },
    "next": null,
    "streak": { "current": 2, "longest": 5, "lastWorkoutDate": "2026-10-20", "activeToday": true }
  },
  "generatedAt": "2026-10-20T05:00:00.000Z"
}
```

Tuần = thứ Hai–Chủ nhật chứa `date`. Không có dữ liệu → giá trị `null`/mảng rỗng, không lỗi. [Ngày 11, docs/25]:
- `date` mặc định hôm nay theo `users.timezone`; ngoài 2000–2099 hoặc sai định dạng → 400. Không nhận `userId`.
- `nutrition` = kết quả `GET /meal-plans?date=` (mục tiêu **hiện tại**, NUT-BR09); chưa hồ sơ → `targets`/`remaining` = `null`; `remaining` âm = vượt. [v1.5] thêm `eatenTotals`/`eatenRemaining` (chỉ món đã tích; `eatenRemaining` = `null` khi chưa có mục tiêu); thẻ Tổng quan hiển thị số "đã ăn", `totals` là kế hoạch.
- `week.scheduled` = số lịch **không hủy** (mẫu số tiến độ); `cancelled` chỉ để hiển thị.
- `today` gồm cả lịch đã hủy. `next` = lịch SCHEDULED sớm nhất trong 30 ngày tính từ **hôm nay thực**, không theo `date`.
- [v1.2, BR-W16] `training.streak` luôn có mặt, cùng shape với `streak` của `GET /workout-calendar`; luôn tính theo hôm nay thực, không theo `date`. Chưa có log → `current = 0`, `longest = 0`, `lastWorkoutDate = null`, `activeToday = false`.
- `health.hasProfile=false` → các trường khác `null`. `latestWeightLog` = `{ "logDate", "weightKg" }` của bản ghi có ngày đo mới nhất, `null` khi chưa ghi; có thể khác `weightKg` (cân nặng hồ sơ, BR-H02).

---

## 12. AI Coach

### `POST /ai/coach/chat` — User

```json
{
  "clientRequestId": "6f1c8a1e-6f0d-4c41-9d0e-2b1f6f0f9a10",
  "conversationId": null,
  "message": "Dựa trên mục tiêu tăng cơ và thực đơn hôm nay của tôi, hãy gợi ý bữa tối."
}
```

Chỉ nhận câu hỏi và định danh; **không** nhận hồ sơ, thực đơn hay `userId` — context do backend lấy (BR-AI03).

**200** (thành công, hoặc gửi lặp một request đã SUCCEEDED):

```json
{
  "requestId": "uuid",
  "clientRequestId": "6f1c8a1e-...",
  "status": "SUCCEEDED",
  "conversation": { "id": "uuid", "title": "Dựa trên mục tiêu tăng cơ và thực đơn hôm nay..." },
  "userMessage": { "id": "uuid", "role": "USER", "content": "...", "createdAt": "2026-10-20T12:00:00Z" },
  "assistantMessage": { "id": "uuid", "role": "ASSISTANT", "content": "...", "createdAt": "2026-10-20T12:00:08Z" }
}
```

**Thất bại AI** — `504 AI_TIMEOUT` hoặc `502 AI_UPSTREAM_ERROR`/`AI_EMPTY_RESPONSE`, body lỗi chuẩn kèm:

```json
{ "requestId": "uuid", "conversationId": "uuid", "userMessageId": "uuid", "retryable": true }
```

Câu hỏi đã lưu; app thử lại bằng **cùng** `clientRequestId` (BR-AI06).

Validation: `clientRequestId` UUID bắt buộc; `message` 1–2.000 ký tự sau trim; `conversationId` nếu có phải thuộc user.
Lỗi khác: `400`, `404` (hội thoại không thuộc user), `409 AI_REQUEST_IN_PROGRESS`, `429 RATE_LIMITED` (kèm header `Retry-After`).

[Ngày 12, docs/27]:
- `409 AI_REQUEST_IN_PROGRESS` cả khi hội thoại đang có **một câu khác** chờ AI (mỗi hội thoại một câu chờ).
- `409 CLIENT_REQUEST_ID_REUSED`: cùng `clientRequestId` nhưng nội dung câu hỏi (sau trim) hoặc `conversationId` khác.
- `429` có thêm `details.retryAfterSeconds` (cùng giá trị header). Giới hạn phút tính mọi lần gọi AI kể cả thử lại; giới hạn ngày chỉ tính câu hỏi mới, theo múi giờ user.
- `503 AI_DISABLED` khi `AI_ENABLED=false`: không lưu câu hỏi.
- `502 AI_EMPTY_RESPONSE` khi model trả rỗng hoặc bị bộ lọc an toàn chặn.

### `GET /ai/conversations?page=&size=` — User

Sắp xếp `lastMessageAt` giảm dần. **200**: trang `{ "id", "title", "lastMessageAt", "createdAt" }`.

### `GET /ai/conversations/{id}/messages?page=&size=` — User

Sắp xếp `createdAt` tăng dần; mặc định `size=50`. **200**: trang các phần tử

```json
{ "id": "uuid", "role": "USER", "content": "...", "createdAt": "...", "requestStatus": "FAILED", "clientRequestId": "6f1c8a1e-..." }
```

`requestStatus`/`clientRequestId` chỉ có ở tin nhắn USER, để app hiện nút "Thử lại" cho câu hỏi FAILED.
Lỗi: `404` (không tồn tại hoặc thuộc user khác — AI-BR03).

[Ngày 12] Tin USER có thêm `errorCode` (khi FAILED). Request PROCESSING quá 2 phút được chuyển `FAILED / AI_TIMEOUT` ngay khi đọc (BR-AI07). `size` tối đa: danh sách hội thoại 50 (mặc định 20), tin nhắn 100 (mặc định 50).

### Hợp đồng nội bộ backend → `ai-service`

`POST {AI_SERVICE_URL}/internal/chat`, header `X-Internal-Key` (chỉ trong mạng nội bộ, không public).

```json
{
  "requestId": "uuid",
  "systemPrompt": "...",
  "context": { "profile": {}, "targets": {}, "todayMealPlan": {}, "recentWorkouts": [], "upcomingSchedules": [] },
  "history": [ { "role": "USER", "content": "..." }, { "role": "ASSISTANT", "content": "..." } ],
  "message": "..."
}
```

**200**: `{ "content": "...", "model": "...", "promptTokens": 1200, "completionTokens": 350 }`. Lỗi: `502`/`504`.

[Ngày 12] `context` thực tế có thêm `today`, `timezone`, `weekday`; `profile.status` (`READY`/`MISSING`); mỗi món trong `todayMealPlan.entries` có `dataQuality`. Lỗi trả `{ "code": "AI_TIMEOUT" | "AI_UPSTREAM_ERROR" | "AI_EMPTY_RESPONSE" }`; sai/thiếu `X-Internal-Key` → `401`, ai-service chưa cấu hình khóa → `503`; payload sai → `422` trước khi gọi provider. `GET /health` công khai. Chi tiết: docs/27 §3–5.

---

## 13. Admin (UC12 — chức năng hỗ trợ, chi tiết hóa khi làm trang admin)

| Endpoint | Ghi chú |
|---|---|
| `GET/POST /admin/foods`, `PUT /admin/foods/{id}` | Có `isActive`; GET trả cả món ẩn |
| `GET/POST /admin/exercises`, `PUT /admin/exercises/{id}` | Tương tự |
| `GET /admin/users`, `PUT /admin/users/{id}/status` | `ACTIVE`/`LOCKED`; không tự khóa chính mình |

Tất cả yêu cầu role ADMIN; User gọi → `403 FORBIDDEN`. Không có `DELETE` (ẩn thay vì xóa).

[Ngày 14, docs/31] Chi tiết khi cài đặt:

| Endpoint | Ghi chú |
|---|---|
| `GET /admin/foods?keyword=&category=&active=&page=&size=` | Cả món ẩn; `keyword` khớp tên bỏ dấu hoặc mã; `size` 1–100 |
| `GET /admin/foods/{id}` | Đủ trường cho form, gồm `reviewNote`, `active`, `revision` |
| `GET /admin/food-options` | `categories` (mọi danh mục), `regions`, `dataQualities`, `servingUnits` |
| `POST /admin/foods` → `201` | Không gửi `revision`; `code` do server sinh (`ADM-…`) |
| `PUT /admin/foods/{id}` → `200` | Ghi đè toàn bộ trường sửa được + `revision` bắt buộc; `active` để ẩn/hiện |
| `GET /admin/exercises?keyword=&muscleGroup=&active=&page=&size=` | Cả bài ẩn; `thumbnailPreviewUrl` đã ghép host |
| `GET /admin/exercises/{id}` | `thumbnailUrl`/`mediaUrl` là giá trị lưu (để sửa), `*PreviewUrl` để hiển thị |
| `POST /admin/exercises` → `201`, `PUT /admin/exercises/{id}` → `200` | Như món; `code` = `admin-…` |
| `GET /admin/users?keyword=&status=&page=&size=` | `id, email, fullName, role, status, createdAt`; sắp mới nhất trước |
| `PUT /admin/users/{id}/status` → `200` | Body `{ "status": "LOCKED" \| "ACTIVE", "reason": "…" }`; `reason` bắt buộc khi khóa |

Body món: `name, nameEn?, categoryCode, region?, servingDescription, servingSize?, servingUnit?, kcalPerServing, proteinPerServing, carbsPerServing, fatPerServing, dataQuality, source, sourceUrl?, imageUrl?, reviewNote?, active, revision?`. Body bài: `name, muscleGroup, equipment, difficulty, instructions, commonMistakes, thumbnailUrl?, mediaType?, mediaUrl?, contentSource?, mediaLicense?, active, revision?`.

Lỗi: `400 VALIDATION_ERROR` (gồm kcal lệch > 15% khi `active = true` → `fieldErrors.kcalPerServing`; media không phải URL `http(s)`/tệp tĩnh có sẵn; thiếu/thừa `revision`), `404 NOT_FOUND`, `409 VERSION_CONFLICT` + `currentRevision`, `409 EXERCISE_NAME_TAKEN`, `422 CANNOT_CHANGE_OWN_STATUS`, `422 ADMIN_ACCOUNT_PROTECTED`. Khóa → access token cũ của user `401`, refresh `401`, đăng nhập `403 ACCOUNT_LOCKED`.

---

## 14. Đối chiếu use case ↔ API

| Use case | API |
|---|---|
| UC01 | `/auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout`, `/users/me` |
| UC02 | `/health-profile/me` |
| UC03 | `/exercises`, `/exercise-filters` |
| UC04 | `/workout-programs` |
| UC05 | `/workout-schedules` |
| UC06 | `/workout-logs`, `/workout-records`, `/exercises/{id}/progress`, `/workout-calendar` |
| UC07 | `/foods`, `/meal-plans`, `/meal-plans/entries` |
| UC08 | `/weight-logs` |
| UC09 | `/dashboard` |
| UC10 | `/ai/coach/chat`, `/ai/conversations` |
| UC11 | `/auth/forgot-password`, `/auth/reset-password` |
| UC12 | `/admin/*` |
