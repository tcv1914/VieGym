# Thiết kế chi tiết toàn bộ API VieGym

Ngày rà soát: 16/11/2026. Tài liệu mô tả mã nguồn hiện có, không phải danh sách tính năng dự kiến. Phạm vi: 50 endpoint Spring Boot trong 14 controller, 2 endpoint FastAPI và một nhóm tài nguyên media tĩnh. Mobile Flutter và admin React là bên gọi API.

## 1. Cách đọc và kiến trúc

Phần 2 ghi thiết kế xử lý của **từng endpoint**; phần 3 chứa hợp đồng HTTP, ví dụ JSON và quy tắc đầu vào; phần 4 chứa khai báo schema DTO trích từ mã nguồn, gồm kiểu dữ liệu và annotation validation. Khi khác nhau, các hiệu chỉnh ở mục 1.3 và thiết kế theo code ở phần 2 được ưu tiên hơn hợp đồng cũ ở phần 3.

```mermaid
flowchart LR
    M[Mobile Flutter] --> S[Spring Security]
    A[Admin React] --> S
    S --> C[REST Controller]
    C --> V[Service nghiệp vụ]
    V --> R[JPA Repository / JDBC]
    R --> D[(PostgreSQL)]
    V --> H[HttpAiClient]
    H -->|X-Internal-Key| P[FastAPI nội bộ]
    P --> G[Gemini provider]
```

### 1.1 Quy ước thực tế

- Backend mặc định `http://127.0.0.1:8080`, prefix `/api/v1`; AI service mặc định `http://127.0.0.1:8000`. Tất cả đường dẫn backend ở phần 2 được viết đầy đủ.
- Request/response nghiệp vụ dùng JSON camelCase, UUID chuỗi, ngày `YYYY-MM-DD`, giờ lịch `HH:mm`, thời điểm ISO-8601 UTC. Media trả nội dung nhị phân.
- Quyền **User** bao gồm USER và ADMIN đã xác thực; **Admin** chỉ ADMIN; **Public** không cần Bearer. API nội bộ AI dùng khóa riêng.
- Với endpoint riêng tư: kiểm tra JWT RS256, issuer, audience, thời hạn, `sub`, `sid`; sau đó đọc phiên DB và trạng thái tài khoản. JWT hợp lệ về chữ ký vẫn có thể bị từ chối khi phiên bị thu hồi. Chủ dữ liệu lấy từ principal, không lấy `userId` client gửi.
- Không dùng cookie/session HTTP; CSRF, form login và HTTP Basic bị tắt. Endpoint công khai bỏ qua Bearer cũ để refresh/login vẫn hoạt động.
- GET danh sách phân trang thường dùng `page=0`, `size=20`, `1≤size≤100`; chat có giới hạn riêng. Không có tham số `sort` trong các controller hiện tại, thứ tự do service quyết định.
- Lỗi riêng tư chung: `401 UNAUTHORIZED`, `403 FORBIDDEN`; sai kiểu query/path/body: `400 VALIDATION_ERROR` hoặc `MALFORMED_JSON`; lỗi bất ngờ: `500 INTERNAL_ERROR`. Phần 2 chỉ lặp lại lỗi nghiệp vụ đặc thù.
- Giao dịch ghi lỗi thì rollback, trừ luồng được chỉ rõ để giữ số lần sai hoặc thu hồi phiên. Nhiều thao tác ghi khóa dòng `users` trước để tuần tự hóa thao tác của cùng tài khoản.
- Ngày “hôm nay” theo `users.timezone`, mặc định tài khoản là `Asia/Ho_Chi_Minh`; không lấy múi giờ thiết bị làm căn cứ xác thực ngày trên server.

### 1.2 Cấu trúc lỗi đúng theo serializer

`ApiError.details` có `@JsonAnyGetter`: các trường phụ được **trải phẳng vào gốc JSON**, không nằm trong object `details`.

```json
{
  "code": "RATE_LIMITED",
  "message": "Bạn hỏi hơi nhanh, vui lòng chờ một chút rồi thử lại",
  "timestamp": "2026-11-16T03:00:00Z",
  "path": "/api/v1/ai/coach/chat",
  "retryAfterSeconds": 30
}
```

`Retry-After: 30` cũng được đặt trong header. Tương tự, `workoutLogId`, `currentRevision`, `requestId`, `conversationId`, `userMessageId`, `retryable` là field cấp gốc. Field null trong `ApiError` bị bỏ. `fieldErrors` còn xuất hiện với một số lỗi `422 EXERCISE_INACTIVE`/`FOOD_INACTIVE` và `409 EXERCISE_NAME_TAKEN`, không chỉ `VALIDATION_ERROR`.

### 1.3 Các điểm cần hiệu chỉnh khi đọc hợp đồng cũ

| Nội dung | Hành vi theo code |
|---|---|
| Register response | `UserResponse` còn có `timezone`, `hasHealthProfile=false` |
| Login email | Chỉ bắt buộc không rỗng và chuẩn hóa; không áp dụng `@Email` như register |
| Forgot/reset email | Không rỗng, tối đa 254 ký tự; DTO không có `@Email`. “Luôn 204” của forgot chỉ đúng sau khi request vượt qua validation |
| Hủy lịch | `UpdateScheduleRequest.scheduledDate` và `status` vẫn bắt buộc. Ngày/giờ/note hợp lệ mới đến service; nhánh CANCELLED sau đó bỏ qua chúng |
| Sửa lịch cũ | Chỉ kiểm tra ngày không quá khứ khi đổi sang **ngày khác**; giữ ngày cũ vẫn có thể đổi giờ/note |
| Gửi lại chat | Với clientRequestId đã tồn tại, conversationId null được chấp nhận; conversationId khác và không null mới gây xung đột. Nội dung so sau strip |
| GET tin nhắn AI | Có thể ghi FAILED/AI_TIMEOUT cho request PROCESSING quá 2 phút; không hoàn toàn chỉ đọc |
| Lỗi có trường bổ sung | Field nằm ở gốc JSON, dù tài liệu cũ có chỗ ghi `details.retryAfterSeconds` |
| PUT hồ sơ | Không tạo thêm hồ sơ, nhưng mỗi lần lưu có thể đổi timestamp và tính lại mục tiêu theo tuổi hiện tại; không bảo đảm response giống hệt từng byte |
| Health check | Backend truy vấn DB thật; AI `/health` chỉ xác nhận tiến trình, không kiểm tra Gemini/khóa/hạn mức |

Nguồn chung: `backend/src/main/java/com/viegym/backend/common/{security,exception}`, `backend/src/main/resources/application.yaml`, `ai-service/main.py`. Các đường dẫn nguồn bên dưới tính từ gốc repository.

## 2. Thiết kế xử lý từng endpoint

### 2.1 Xác thực và tài khoản hiện tại

Nguồn: `auth/AuthController.java`, `auth/AuthService.java`, `auth/SessionService.java`, `auth/reset/PasswordResetService.java`, `user/MeController.java` dưới package `backend/src/main/java/com/viegym/backend/`.

#### API 01 — POST /api/v1/auth/register

- Quyền: Public. Body `RegisterRequest`; thành công `201 UserResponse`.
- Kiểm tra: email trim/lowercase, đúng email, ≤254; fullName trim, 1–100; password 8–72 ký tự, có chữ và số, thêm giới hạn **72 byte UTF-8** của BCrypt; không trim password.
- Luồng: kiểm tra email → hash BCrypt có prefix `{bcrypt}` → tạo `users` với USER/ACTIVE → `saveAndFlush` → trả thông tin an toàn; không cấp token.
- DB: đọc/ghi `users`; kiểm tra trước và UNIQUE email chặn cạnh tranh. Trùng email trả `409 EMAIL_ALREADY_EXISTS`. Gọi lại cùng email không tạo thêm user.

#### API 02 — POST /api/v1/auth/login

- Quyền: Public. Body `LoginRequest {email,password}`; `200 TokenResponse {tokenType,accessToken,accessTokenExpiresIn,refreshToken,user}`.
- Luồng: chuẩn hóa email → kiểm tra limiter trước password → tìm user → so BCrypt (hash giả nếu email không có) → kiểm tra khóa sau khi đúng mật khẩu → tạo phiên và refresh token trong transaction.
- DB: đọc `users`, `health_profiles`; ghi `auth_sessions`, `refresh_tokens`. Access TTL mặc định 900 giây; refresh và phiên có hạn 30 ngày, refresh không vượt hạn tuyệt đối phiên.
- Sai email/password: `401 INVALID_CREDENTIALS`; đúng password nhưng bị khóa: `403 ACCOUNT_LOCKED`. Sau 5 lần sai/email hoặc 20 lần sai/IP trong cửa sổ 15 phút: `429 RATE_LIMITED` kèm thời gian chờ. IP lấy `getRemoteAddr`, không tin `X-Forwarded-For`.
- Mỗi lần login thành công tạo phiên mới; không tự gửi lại nếu không muốn thêm phiên.

#### API 03 — POST /api/v1/auth/refresh

- Quyền: Public. Body `RefreshRequest`, token không rỗng, tối đa 128 ký tự; `200 TokenResponse` như login.
- Luồng transaction: hash token → khóa dòng refresh token → kiểm tra trạng thái token/phiên/user → đánh dấu consumed → tạo token mới, giữ nguyên hạn tuyệt đối phiên.
- DB: `refresh_tokens`, `auth_sessions`, `users`, đọc tình trạng hồ sơ. Refresh token thô không lưu trong DB.
- Sai/hết hạn/thu hồi: `401 INVALID_REFRESH_TOKEN`; tài khoản khóa nhưng phiên còn hợp lệ: `403 ACCOUNT_LOCKED`. Gửi lại token đã consumed khi phiên chưa thu hồi sẽ **thu hồi mọi phiên của user**, vẫn commit thu hồi dù trả lỗi. Client phải gom các lần refresh đồng thời thành một lần.

#### API 04 — POST /api/v1/auth/logout

- Quyền: Public. Body `RefreshRequest`; `204`, không body.
- Transaction: tìm cả token consumed → thu hồi phiên tương ứng và mọi refresh token trong phiên. Token không tồn tại/đã thu hồi vẫn thành công; không ảnh hưởng phiên thiết bị khác.
- DB ghi `auth_sessions`, `refresh_tokens`. Access token thuộc phiên bị chặn ở request tiếp theo. Idempotent ở nghiệp vụ, nhưng body thiếu/rỗng vẫn `400`.

#### API 05 — POST /api/v1/auth/forgot-password

- Quyền: Public. Body `ForgotPasswordRequest {email}`; email chuẩn hóa, không rỗng, ≤254. `204` sau validation, kể cả email không tồn tại hoặc vượt giới hạn.
- Transaction: limiter IP → tìm user → khóa user → đếm yêu cầu/email trong một giờ → vô hiệu mã cũ → sinh mã ngẫu nhiên 6 số, lưu hash SHA-256 gắn userId, TTL 15 phút → phát sự kiện gửi email sau commit.
- DB: đọc `users`, ghi `password_reset_tokens`; email được xử lý bất đồng bộ. Mặc định 3 yêu cầu/email/giờ và 10/IP/15 phút; vượt thì không gửi thư.
- Gọi lại có thể tạo mã mới và vô hiệu mã cũ; không phải thao tác idempotent. `204` không bảo đảm thư đã giao thành công.

#### API 06 — POST /api/v1/auth/reset-password

- Quyền: Public. Body `ResetPasswordRequest {email,code,newPassword}`; code trim và đúng 6 chữ số; password theo quy tắc đăng ký; `204`.
- Luồng: limiter 10 lần/IP/15 phút → kiểm tra 72 byte → khóa user → lấy mã mới nhất còn hiệu lực → so hash constant-time → đánh dấu dùng → hash/lưu mật khẩu mới → vô hiệu mọi mã → thu hồi mọi phiên/refresh token.
- DB: `users`, `password_reset_tokens`, `auth_sessions`, `refresh_tokens` cùng transaction. `noRollbackFor=ApiException` để sai mã vẫn giữ số lần sai; sau 5 lần sai mã bị vô hiệu.
- `400 INVALID_RESET_CODE` chung cho email không tồn tại, mã sai/hết hạn/đã dùng; `429 RATE_LIMITED` có thời gian chờ. Không cấp token; dùng lại mã sau thành công trả lỗi.

#### API 07 — GET /api/v1/users/me

- Quyền: User. Không query/body; `200 UserResponse {id,email,fullName,role,timezone,hasHealthProfile}`.
- Tìm `users` bằng principal và kiểm tra tồn tại `health_profiles`; không trả password hash/status nội bộ/token. User không còn tồn tại: `404 NOT_FOUND` tại controller, nếu chưa bị lớp session chặn trước.

### 2.2 Hồ sơ sức khỏe

Nguồn: `health/HealthProfileController.java`, `HealthProfileService.java`, `HealthCalculator.java`.

#### API 08 — GET /api/v1/health-profile/me

- Quyền: User. Không body; `200 HealthProfileResponse {profile,targets}`; schema chi tiết ở phần 3–4.
- Transaction chỉ đọc: lấy user/timezone → tìm hồ sơ và mục tiêu → tính tuổi hôm nay → ghép response. **Không tính lại** targets khi đọc.
- Đọc `users`, `health_profiles`, `nutrition_targets`; chưa có hồ sơ: `404 HEALTH_PROFILE_REQUIRED`; có hồ sơ mà thiếu target là lỗi bất biến nội bộ → `500`.

#### API 09 — PUT /api/v1/health-profile/me

- Quyền: User. Body `HealthProfileRequest`, tất cả 6 trường bắt buộc; `200 HealthProfileResponse` cả tạo và cập nhật.
- Validation: tuổi tròn 18–80 theo timezone, ngày sinh không tương lai; heightCm 100–250, weightKg 30–300, tối đa 1 số lẻ; enum sex/activityLevel/goal đúng mã.
- Transaction: khóa `users` → tính kết quả → upsert `health_profiles` và `nutrition_targets`; rollback cả hai khi lỗi. Không ghi `weight_logs`.
- Công thức: BMI=W/(H/100)²; BMR=10W+6.25H−5 tuổi+(5 nam/−161 nữ); TDEE=BMR×hệ số vận động 1.2/1.375/1.55/1.725/1.9. Kcal mục tiêu=TDEE+(−500/0/+300 theo giảm cân/duy trì/tăng cơ), sàn=max(BMR,1500 nam/1200 nữ).
- Protein=min(W×2.0/1.6/1.8 theo mục tiêu,35% kcal/4); fat=25% kcal/9; carbs=(kcal−4×protein−25% kcal)/4. HALF_UP: BMI 2 số lẻ, phần còn lại 1; lưu `MSJ-v1`, `kcalFloorApplied`, thời điểm tính.

### 2.3 Nhật ký cân nặng

Nguồn: `weight/WeightLogController.java`, `WeightLogService.java`; truy cập DB bằng JDBC.

#### API 10 — GET /api/v1/weight-logs

- Quyền: User. Query `from?`, `to?`; `200 WeightLogList {items:[WeightLogItem]}`, không phân trang.
- Không gửi ngày: hôm nay và 89 ngày trước. Chỉ gửi to: lùi 89 ngày; chỉ gửi from: tiến 89 ngày. Khoảng đóng ≤366 ngày, from≤to, nếu sai `400`.
- SELECT `weight_logs WHERE user_id=? AND log_date BETWEEN ? AND ? ORDER BY log_date`; transaction chỉ đọc. Chưa có bản ghi trả mảng rỗng.

#### API 11 — POST /api/v1/weight-logs

- Quyền: User. Body `SaveWeightLogRequest {logDate,weightKg,note?}`; ngày không tương lai, cân nặng 30–300/1 số lẻ, note ≤500, rỗng thành null.
- Transaction JDBC `INSERT … ON CONFLICT(user_id,log_date) DO UPDATE` thay weight và note, giữ id; `RETURNING (xmax=0)` phân biệt tạo/cập nhật.
- `201 WeightLogItem` nếu mới, `200` nếu cùng ngày đã có. UNIQUE chặn bản trùng khi đồng thời; kết quả là giá trị lần ghi sau. Không thay hồ sơ hay mục tiêu.

#### API 12 — DELETE /api/v1/weight-logs/{id}

- Quyền: User. Path UUID; `204`, không body.
- Transaction `DELETE weight_logs WHERE id=? AND user_id=?`; số dòng 0 → `404 NOT_FOUND`, kể cả bản ghi của người khác hoặc xóa lần hai. Không thay hồ sơ/mục tiêu.

### 2.4 Thư viện bài tập

Nguồn: `exercise/ExerciseController.java`, `ExerciseService.java`, `ExerciseSpecifications.java`, `SearchText.java`, `MediaUrlResolver.java`.

#### API 13 — GET /api/v1/exercises

- Quyền: User. Query `keyword?,muscleGroup?,equipment?,difficulty?,page=0,size=20`; `200 PageResponse<ExerciseSummary>`.
- Kiểm tra page≥0, size 1–100, keyword sau chuẩn hóa ≤100; enum phân biệt hoa/thường. Lọc AND với `active=true` cố định; tìm tên bỏ dấu/không phân biệt hoa thường, escape `%`/`_`.
- Transaction chỉ đọc `exercises`, sort `nameSearch,id`; ánh xạ thumbnail qua resolver; không có kết quả trả trang rỗng. Sai tham số `400`.

#### API 14 — GET /api/v1/exercises/{id}

- Quyền: User. UUID; `200 ExerciseDetail`: summary + instructions/commonMistakes/mediaType/mediaUrl/contentSource/mediaLicense.
- Đọc `exercises` với id và active=true, ghép URL media. Bài đã ẩn/không có: `404`; UUID sai: `400`. Client hiển thị giấy phép cạnh media.

#### API 15 — GET /api/v1/exercise-filters

- Quyền: User. `200 ExerciseFilters {muscleGroups,equipment,difficulties}`; mỗi option `{code,name}`.
- Sinh từ enum Java, không truy vấn DB, không phân trang. Đây là nguồn mã/nhãn cho cả mobile và form admin bài tập.

### 2.5 Giáo án

Nguồn: `workout/WorkoutProgramController.java`, `WorkoutProgramService.java`. DB chính: `workout_programs`, `workout_days`, `workout_exercises`, tham chiếu `exercises`; thao tác ghi khóa `users` trước. Mỗi user tối đa 20 giáo án; partial UNIQUE bảo đảm chỉ một giáo án active.

#### API 16 — GET /api/v1/workout-programs

- Quyền: User. Query `scope=mine|templates`, mặc định mine; `200 ProgramList {items:[ProgramSummary]}` không phân trang.
- mine: lọc userId, sort createdAt giảm/id tăng; templates: lọc template=true, sort tên. dayCount chỉ tính buổi chưa archive. Scope khác `400`.

#### API 17 — GET /api/v1/workout-programs/{id}

- Quyền: User. `200 ProgramDetail {id,name,description,isTemplate,isActive,sourceTemplateId,version,days}`.
- Cho đọc bản sở hữu hoặc mẫu; bản người khác `404`. Chỉ trả currentDays, bài theo thứ tự, có exerciseActive/thumbnailUrl để phát hiện bài bị ẩn. Transaction chỉ đọc; không tạo bản sao.

#### API 18 — POST /api/v1/workout-programs

- Quyền: User. Body `ProgramRequest`: `{templateId,activate?}` hoặc `{name,description?,days,activate?}`; POST không được gửi version hoặc id buổi mới.
- Tự tạo: tên 1–100, description≤1000; 1–7 buổi, tên buổi≤100, 1–15 bài/buổi không trùng; sets 1–10, reps 1–100, nghỉ 0–600. Bài thiếu/ẩn → `422 EXERCISE_INACTIVE` kèm đường dẫn trường.
- Transaction khóa user → giới hạn 20 → kiểm tra template hoặc nội dung → sao chép/tạo program/day/exercise → gán dayOrder/orderNo theo mảng → nếu activate=true tắt giáo án cũ, flush rồi bật mới.
- `201 ProgramDetail`; template không có `404`, body mâu thuẫn `400`, vượt số lượng `409 INVALID_STATE`. POST lặp tạo thêm giáo án; không có khóa chống gửi lặp.

#### API 19 — PUT /api/v1/workout-programs/{id}

- Quyền: User sở hữu; mẫu `403`, bản người khác/không tồn tại `404`. Body name/days đầy đủ + version bắt buộc; templateId bị từ chối; `activate=null` giữ trạng thái.
- Transaction khóa user → so version → kiểm tra bài và các day.id giữ lại (phải thuộc giáo án, không trùng) → thay nội dung → flush → `200 ProgramDetail` version mới.
- Buổi bị bỏ mà còn lịch tham chiếu: archive; không có lịch: xóa. Buổi giữ lại tạm chuyển thứ tự +100 và flush trước khi đánh lại 1..n, tránh UNIQUE. Bài trong buổi được thay lại.
- Version cũ: `409 VERSION_CONFLICT`; body sai `400`; bài thiếu/ẩn `422`. Retry nguyên body sau thành công có thể xung đột version; client tải lại trước khi sửa tiếp.

#### API 20 — POST /api/v1/workout-programs/{id}/activate

- Quyền: User sở hữu. Không body; `200 ProgramDetail`.
- Transaction khóa user → kiểm tra quyền → nếu chưa active, tắt giáo án cũ và flush, bật giáo án này → flush. Đã active thì no-op. Mẫu `403`, không tồn tại/khác chủ `404`.

### 2.6 Lịch tập

Nguồn: `workout/WorkoutScheduleController.java`, `WorkoutScheduleService.java`; DB: `workout_schedules`, `workout_days`, `workout_programs`, `workout_exercises`, `exercises`, `workout_logs`. Ghi khóa user, sau đó khóa lịch khi cập nhật.

#### API 21 — GET /api/v1/workout-schedules

- Quyền: User. Query `from?,to?,status?`; `200 ScheduleList {from,to,items}` không phân trang.
- Không gửi hai ngày: tuần hiện tại thứ Hai–Chủ nhật; chỉ một đầu `400`; khoảng đóng tối đa 62 ngày, from≤to. status gồm SCHEDULED/COMPLETED/CANCELLED.
- Đọc lịch của user theo khoảng/status, sort ngày/giờ null cuối/id; lấy logId theo batch cho lịch COMPLETED. Mỗi item chứa workoutDay có programId/programName/archived. Không dữ liệu trả items rỗng.

#### API 22 — GET /api/v1/workout-schedules/{id}

- Quyền: User sở hữu. `200 ScheduleDetail` = thông tin lịch + exercises của buổi **hiện tại**, không phải snapshot.
- Đọc lịch theo id/user; nếu COMPLETED tìm workoutLogId; buổi archived vẫn đọc được. Khác chủ/không có `404`; client dùng workoutLogId để xác minh POST log sau mất mạng.

#### API 23 — POST /api/v1/workout-schedules

- Quyền: User. Body `CreateScheduleRequest {workoutDayId,scheduledDate,startTime?,note?}`; giờ HH:mm, note≤500; `201 ScheduleDetail` trạng thái SCHEDULED.
- Transaction: khóa user → tìm buổi thuộc giáo án riêng (buổi mẫu/khác chủ `404`) → chặn archived (`409 INVALID_STATE`) → chặn bài ẩn (`422 EXERCISE_INACTIVE`) → ngày từ hôm nay → đếm tối đa 5 lịch không hủy/ngày → lưu.
- Ngày quá khứ/quá giới hạn `400`; mỗi POST tạo lịch mới, không chống trùng giờ hoặc chống gửi lặp. Giới hạn tính cả lịch đã hoàn thành.

#### API 24 — PUT /api/v1/workout-schedules/{id}

- Quyền: User sở hữu. Body `UpdateScheduleRequest`, bắt buộc scheduledDate và status, startTime/note tùy chọn; `200 ScheduleDetail`.
- Transaction: khóa user → từ chối COMPLETED (`400`) → khóa lịch sở hữu → chỉ cho sửa SCHEDULED; lịch COMPLETED/CANCELLED `409 INVALID_STATE`.
- CANCELLED: chỉ đổi status; các trường khác đã qua DTO validation nhưng không áp dụng. SCHEDULED: thay cả ngày/giờ/note; khi đổi ngày, kiểm tra không quá khứ và giới hạn 5.
- Không đổi workoutDayId. Hủy lần hai trả `409`; không có khôi phục lịch hủy hoặc API đánh dấu hoàn thành riêng.

### 2.7 Nhật ký buổi tập

Nguồn: `workout/WorkoutLogController.java`, `WorkoutLogService.java`; DB: `workout_logs`, `workout_log_exercises`, `workout_set_logs`, `workout_schedules`, đọc ngày/bài/giáo án/user.

#### API 25 — POST /api/v1/workout-logs

- Quyền: User. Body `CreateLogRequest {scheduleId,startedAt?,endedAt?,note?,exercises}`; `201 LogDetail`.
- Validation: 1–20 bài không trùng, mỗi bài 1–20 set; reps nguyên 1–1000; weightKg bắt buộc 0–999.99/2 số lẻ; note≤1000. Thời điểm tùy chọn, không sau now+5 phút; khi đủ hai mốc: endedAt≥startedAt và thời lượng≤24 giờ.
- Transaction: khóa user → khóa lịch sở hữu → tìm log cũ trước → kiểm tra SCHEDULED và ngày lịch≤hôm nay → tải bài → chụp tên buổi/giáo án/bài → tạo log/bài/set theo thứ tự → chuyển lịch COMPLETED → flush; rollback toàn bộ nếu lỗi.
- Bài không tồn tại `400`; bài ngoài kế hoạch phải active (`422` nếu ẩn); bài trong buổi hiện tại đã ẩn vẫn ghi được. Lịch tương lai/hủy `409 INVALID_STATE`; lịch khác chủ `404`.
- UNIQUE scheduleId và khóa dòng chặn ghi đôi. Gửi lại luôn `409 WORKOUT_ALREADY_LOGGED` + workoutLogId cấp gốc, không ghi đè log trước. workoutDate lấy **ngày lịch**, không lấy ngày startedAt.

#### API 26 — GET /api/v1/workout-logs

- Quyền: User. Query `from?,to?,page=0,size=20`; `200 PageResponse<LogSummary>`.
- Mỗi đầu ngày tùy chọn; đủ cả hai phải from≤to và khoảng≤366 ngày. Đầu không gửi dùng biên 2000-01-01/9999-12-31. page≥0, size 1–100.
- Transaction chỉ đọc, lọc user/workoutDate, sort ngày giảm rồi thời điểm ghi; tổng hợp batch theo logId, tránh nhân dòng khi phân trang. Trả exerciseCount/setCount/totalReps/totalVolumeKg. Volume=Σ reps×tạ ngoài; bài không tạ có volume 0.

#### API 27 — GET /api/v1/workout-logs/{id}

- Quyền: User sở hữu. `200 LogDetail` gồm summary, note, createdAt, exercises[{orderNo,exerciseId,exerciseName,sets[{setNo,reps,weightKg}]}].
- Đọc snapshot đã lưu và tính tổng từ các set; không đổi theo tên hiện tại của thư viện. Khác chủ/không có `404`. Không có PUT/DELETE log trong controller hiện tại.

### 2.8 Thư viện món ăn

Nguồn: `food/FoodController.java`, `FoodService.java`; DB: `foods`, `food_categories`.

#### API 28 — GET /api/v1/foods

- Quyền: User. Query `keyword?,category?,region?,page=0,size=20`; `200 PageResponse<FoodSummary>`.
- Kiểm tra page≥0/size 1–100/keyword chuẩn hóa≤100/category phải tồn tại/region VPF,HAN,HAP,SFF. Lọc AND với active=true; keyword chỉ tìm tên chuẩn hóa, không tìm code như admin.
- Transaction chỉ đọc; sort nameSearch/id; category/region là option code/name; dinh dưỡng theo **một khẩu phần nguồn**, không mặc định trên 100g. Khối lượng/đơn vị có thể null. Không kết quả trả mảng rỗng; filter sai `400`.

#### API 29 — GET /api/v1/foods/{id}

- Quyền: User. `200 FoodDetail` = summary + nameEn, source, sourceUrl, revision.
- Tìm món active và danh mục; món ẩn/không tồn tại `404`. revision là phiên bản dữ liệu thư viện, không làm thay đổi snapshot thực đơn cũ.

#### API 30 — GET /api/v1/food-filters

- Quyền: User. `200 FoodFilters {categories,regions}` với option `{code,name}`.
- Đọc danh mục còn món active; regions trả toàn bộ enum vùng. Không phân trang, không ghi DB.

### 2.9 Thực đơn

Nguồn: `meal/MealPlanController.java`, `MealPlanService.java`, `MealNutrition.java`, `meal/entity/MealEntry.java`. DB: `meal_plans`, `meal_entries`, đọc `foods`, `nutrition_targets`, `users`. Ghi khóa user để bảo vệ UNIQUE(user_id,plan_date) và giới hạn mục.

#### API 31 — GET /api/v1/meal-plans

- Quyền: User. Query `date?`, mặc định hôm nay; `200 MealPlanView {date,entryCount,meals,mealTotals,totals,targets,remaining,targetsCalculatedAt}`.
- Transaction chỉ đọc: tìm plan/ngày → lấy entries → nhóm BREAKFAST/LUNCH/DINNER/SNACK → nhân servings×snapshot, cộng trước khi làm tròn HALF_UP 2 số → lấy targets hiện tại và remaining=targets−totals.
- Chưa có plan: trả đủ 4 bữa rỗng, tổng 0; GET không tạo plan. Chưa có target: targets/remaining/calculatedAt null. Xem ngày cũ vẫn dùng targets hiện tại; remaining âm được giữ nguyên.

#### API 32 — POST /api/v1/meal-plans/entries

- Quyền: User. Body `AddEntryRequest {date,mealType,foodId,servings}`; servings>0 và ≤20, tối đa 2 số lẻ; date từ 2000-01-01 đến hôm nay+7 ngày.
- Transaction khóa user → kiểm tra ngày → tìm food (không có `404`, ẩn `422 FOOD_INACTIVE`) → tìm/tạo plan → chặn quá 100 mục/ngày (`422 MEAL_PLAN_LIMIT`) → lưu entry với snapshot tên, khẩu phần, dinh dưỡng, chất lượng và revision nguồn → flush → tính lại toàn bộ view.
- `201 MealPlanView`; không tin kcal/macro client. Mỗi POST tạo mục mới kể cả cùng món/bữa; không tự retry sau timeout vì có thể nhân đôi.

#### API 33 — PUT /api/v1/meal-plans/entries/{id}

- Quyền: User sở hữu. Body `UpdateEntryRequest {mealType?,servings?}`, ít nhất một non-null; servings cùng giới hạn POST; `200 MealPlanView` của ngày chứa mục.
- Transaction khóa user → tìm entry theo user → thay bữa/số phần → touch plan → flush → tính từ snapshot; không tải lại food. Món đã ẩn vẫn sửa được. Không đổi foodId/date. Body rỗng `400`, khác chủ/không có `404`.

#### API 34 — DELETE /api/v1/meal-plans/entries/{id}

- Quyền: User sở hữu. Không body; `200 MealPlanView` sau xóa.
- Transaction khóa user → tìm mục sở hữu → xóa entry → touch plan → flush → tổng hợp lại. Plan vẫn giữ dù hết mục. Xóa lần hai/khác chủ/không tồn tại `404`; không dùng 204 vì client cần tổng mới.

### 2.10 Dashboard

Nguồn: `dashboard/DashboardController.java`, `DashboardService.java`.

#### API 35 — GET /api/v1/dashboard

- Quyền: User. Query `date?`, mặc định hôm nay; ngày trong 2000-01-01…2099-12-31, ngoài khoảng `400`; `200 DashboardView {date,timezone,health,nutrition,training,generatedAt}`.
- Transaction **readOnly + REPEATABLE_READ**: mọi truy vấn thấy cùng snapshot PostgreSQL. Ghép service hồ sơ/mục tiêu/cân nặng/thực đơn/lịch thay vì join chéo nhiều tập con gây nhân tổng.
- health: cân nặng hồ sơ và bản cân mới nhất tách riêng; không hồ sơ thì hasProfile=false, các field còn lại null. nutrition tái dùng MealPlanService, gồm mục tiêu hiện tại.
- training.today là lịch của date, kể cả hủy; week là tuần chứa date, scheduled đếm mọi lịch không hủy, completed đếm hoàn thành; next là lịch SCHEDULED đầu tiên từ **hôm nay thực** đến 29 ngày sau, có thể là giờ đã qua trong hôm nay.
- Không dữ liệu vẫn `200` với null/mảng rỗng; không tạo/sửa dữ liệu.

### 2.11 AI Coach cho client

Nguồn: `ai/AiCoachController.java`, `AiCoachService.java`, `AiContextBuilder.java`, `HttpAiClient.java`. DB điều phối: `ai_conversations`, `ai_messages`, `ai_chat_requests`.

#### API 36 — POST /api/v1/ai/coach/chat

- Quyền: User. Body `ChatRequest {clientRequestId,conversationId?,message}`; clientRequestId UUID bắt buộc, message strip còn 1–2000 Unicode code point. Client không gửi context/systemPrompt.
- Bước 1, transaction ngắn khóa user: kiểm tra khóa chống lặp `(user_id,client_request_id)` → giới hạn 5 lần gọi/phút, 50 câu mới/ngày theo timezone → tìm/tạo hội thoại → lưu USER và PROCESSING → commit. Một hội thoại chỉ có một request PROCESSING.
- Bước 2, ngoài transaction ghi: dựng context trong transaction chỉ đọc REPEATABLE_READ từ hồ sơ/targets/thực đơn hôm nay/tối đa 5 log gần nhất/lịch SCHEDULED 7 ngày; lấy 10 tin trước mặc định → gọi ai-service với prompt server. Context không đưa tên/email/token/id nội bộ của user.
- Bước 3, transaction ngắn khóa user: kiểm tra attempt hiện tại → lưu ASSISTANT + SUCCEEDED hoặc FAILED/errorCode, cập nhật hội thoại. Kết quả đến muộn của attempt cũ không ghi đè attempt mới.
- `200 ChatResult`: requestId/clientRequestId/status/conversation/userMessage/assistantMessage. SUCCEEDED gửi lại cùng khóa/nội dung trả kết quả đã lưu, không gọi model. FAILED gửi lại cùng khóa thử lại, giữ nguyên câu USER; retry tính hạn mức phút, không thêm hạn mức ngày.
- `409 AI_REQUEST_IN_PROGRESS` nếu request/hội thoại đang xử lý; `409 CLIENT_REQUEST_ID_REUSED` khi cùng khóa nhưng message sau strip khác hoặc conversationId non-null khác. ConversationId null được chấp nhận khi gửi lại khóa đã có.
- `404` nếu hội thoại không thuộc user; `429` kèm Retry-After và retryAfterSeconds cấp gốc. `503 AI_DISABLED` trước khi lưu. AI lỗi: `504 AI_TIMEOUT`, `502 AI_UPSTREAM_ERROR`/`AI_EMPTY_RESPONSE`, kèm requestId/conversationId/userMessageId/retryable cấp gốc; câu USER đã lưu.
- Timeout kết nối mặc định 3 giây, đọc AI 30 giây; request PROCESSING quá 2 phút được coi stale khi kiểm tra/đọc. API đồng bộ JSON, không SSE/WebSocket/stream token.

#### API 37 — GET /api/v1/ai/conversations

- Quyền: User. Query page=0,size=20, tối đa 50; `200 PageResponse<ConversationItem {id,title,lastMessageAt,createdAt}>`.
- Lọc hội thoại theo user, sort lastMessageAt giảm. Sai phân trang `400`. Không đọc chéo hội thoại người khác, không tự gọi model.

#### API 38 — GET /api/v1/ai/conversations/{id}/messages

- Quyền: User sở hữu hội thoại. Query page=0,size=50, tối đa 100; `200 PageResponse<HistoryItem>` tăng theo createdAt.
- Transaction: kiểm tra chủ hội thoại → đọc trang tin → tìm request gắn tin USER → chuyển PROCESSING stale thành FAILED/AI_TIMEOUT → ghép response. Có **tác dụng ghi trạng thái** khi đọc.
- Tin trả id/role/content/createdAt; tin USER có requestStatus/clientRequestId/errorCode tương ứng. UI dùng trạng thái FAILED để hiện thử lại bằng cùng khóa. Khác chủ/không có `404`, phân trang sai `400`.

### 2.12 Quản trị món ăn

Nguồn: `admin/AdminController.java`, `AdminFoodService.java`, `AdminDtos.java`, `AdminSupport.java`, `admin/audit/*`. Mọi endpoint trong mục 2.12–2.14 yêu cầu ADMIN qua SecurityConfig, user thường `403`.

#### API 39 — GET /api/v1/admin/foods

- Query keyword?,category?,active?,page=0,size=20; `200 PageResponse<AdminFoodItem>`.
- Đọc `foods`/`food_categories`, gồm món ẩn khi không lọc active. Keyword tên bỏ dấu **hoặc code**, escape LIKE; category phải có; page≥0/size 1–100/keyword≤100. Sort nameSearch/id. Response id/code/name/category/servingDescription/kcalPerServing/dataQuality/active/revision.

#### API 40 — GET /api/v1/admin/food-options

- Không body/query; `200 AdminFoodOptions {categories,regions,dataQualities,servingUnits}`.
- Đọc **mọi** food_categories theo sortOrder, không chỉ danh mục có món active; enum vùng/chất lượng; đơn vị `["g","ml"]`. Không ghi DB.

#### API 41 — GET /api/v1/admin/foods/{id}

- UUID; `200 AdminFoodDetail`, gồm toàn bộ trường hiển thị/sửa và reviewNote/active/revision. Lấy cả món ẩn và danh mục; không có `404`.
- Dùng revision trả về cho PUT. category/region là object option; khi gửi form dùng categoryCode và mã region, không gửi lại object nguyên dạng.

#### API 42 — POST /api/v1/admin/foods

- Body `FoodRequest`, POST không gửi revision; `201 AdminFoodDetail`.
- Bắt buộc name≤150, categoryCode, servingDescription≤100, kcal/protein/carbs/fat, dataQuality, source≤200, active. Tùy chọn nameEn≤200, region, servingSize/servingUnit, sourceUrl/imageUrl≤500, reviewNote≤300.
- servingSize>0, tối đa 99999.99; đơn vị g/ml và phải cùng có hoặc cùng null. Kcal≥0, tối đa 99999.99; macro≥0, tối đa 9999.99; 2 số lẻ. URL chỉ http(s). DTO trim và đổi chuỗi tùy chọn rỗng thành null.
- Nếu active=true: `abs(kcal−(4P+4C+9F))/kcal≤0.15`; kcal=0 chỉ hợp lệ khi macro đều 0. Category lạ/cặp khẩu phần sai/kcal lệch `400`.
- Transaction: validate → sinh code `ADM-`+10 ký tự hex ngẫu nhiên → lưu foods, revision ban đầu 1 → ghi admin_audit_logs CREATE. Không sửa snapshot thực đơn cũ; POST lặp tạo món mới.

#### API 43 — PUT /api/v1/admin/foods/{id}

- Body `FoodRequest` đầy đủ + revision bắt buộc; không phải PATCH. `200 AdminFoodDetail`.
- Transaction khóa dòng foods → so revision → validate như POST → diff các trường → nếu không đổi trả nguyên, không tăng revision/không audit → nếu đổi cập nhật/tăng revision và audit cùng transaction.
- Chỉ đổi active ghi ACTIVATE/DEACTIVATE, đổi trường khác ghi UPDATE. Không xóa món. `404` không tồn tại; `409 VERSION_CONFLICT` + currentRevision cấp gốc nếu cũ; `400` validation. Không cập nhật snapshot meal_entries.

### 2.13 Quản trị bài tập

Nguồn: `admin/AdminExerciseService.java`, `AdminDtos.java`.

#### API 44 — GET /api/v1/admin/exercises

- Query keyword?,muscleGroup?,active?,page=0,size=20; `200 PageResponse<AdminExerciseItem>`.
- Đọc exercises kể cả ẩn; keyword tên chuẩn hóa hoặc code, các filter AND, sort nameSearch/id. Page/size/keyword theo admin foods, enum sai `400`.
- Item gồm id/code/name/muscleGroup/equipment/difficulty/thumbnailPreviewUrl/active/revision. Preview đã resolve host để hiển thị.

#### API 45 — GET /api/v1/admin/exercises/{id}

- UUID; `200 AdminExerciseDetail` gồm nội dung/metadata/revision/active, cả bài ẩn. Không tồn tại `404`.
- thumbnailUrl/mediaUrl là **giá trị lưu** để sửa, thumbnailPreviewUrl/mediaPreviewUrl là URL hiển thị; không gửi nhầm preview thay key nguồn khi không cần đổi dữ liệu.

#### API 46 — POST /api/v1/admin/exercises

- Body `ExerciseRequest`, POST không revision; `201 AdminExerciseDetail`.
- Bắt buộc name≤150, muscleGroup/equipment/difficulty, instructions/commonMistakes mỗi trường≤4000, active. Tùy chọn thumbnailUrl/mediaUrl/contentSource/mediaLicense mỗi trường≤500, mediaType IMAGE/GIF/VIDEO.
- Media URL phải http(s) hoặc key `exercises/<file>` hợp lệ và **tệp thực sự tồn tại** trong static/media; không cho đường dẫn lồng/đi xuyên thư mục. mediaType/mediaUrl cùng có hoặc cùng null. MVP không có endpoint upload.
- Transaction: chặn tên trùng không phân biệt hoa thường → validate media → sinh code `admin-`+10 ký tự hex → lưu exercises revision=1 → audit CREATE. UNIQUE lower(name) bảo vệ khi hai admin tạo đồng thời.
- Tên trùng `409 EXERCISE_NAME_TAKEN` có fieldErrors.name; validation `400`. POST lặp cùng tên trả xung đột.

#### API 47 — PUT /api/v1/admin/exercises/{id}

- Body `ExerciseRequest` đầy đủ + revision bắt buộc; `200 AdminExerciseDetail`.
- Transaction khóa bài → so revision → chặn tên trùng bài khác → validate media → diff → cập nhật/tăng revision và audit UPDATE/ACTIVATE/DEACTIVATE khi có thay đổi. Không đổi thì giữ revision/không audit.
- `404`, `409 VERSION_CONFLICT` + currentRevision, `409 EXERCISE_NAME_TAKEN`, `400`. Ẩn bài không xóa giáo án/lịch/log; hạn chế thêm mới được kiểm tra ở API nghiệp vụ tương ứng.

### 2.14 Quản trị tài khoản

Nguồn: `admin/AdminUserService.java`.

#### API 48 — GET /api/v1/admin/users

- Query keyword?,status?,page=0,size=20; `200 PageResponse<AdminUserItem {id,email,fullName,role,status,createdAt}>`.
- Đọc users; tìm chuỗi con email/họ tên, trim/lowercase, ≤100, **không bỏ dấu** như tìm món/bài tập; status ACTIVE/LOCKED. Sort createdAt giảm/id tăng. Size 1–100/page≥0.
- Không trả password/token, không cung cấp API xem hồ sơ/thực đơn/chat riêng tư của user trong nhóm admin này.

#### API 49 — PUT /api/v1/admin/users/{id}/status

- Body `UserStatusRequest {status,reason?}`; status ACTIVE/LOCKED, reason≤300 và bắt buộc không rỗng khi LOCKED; `200 AdminUserItem`.
- Transaction: chặn actor=id (`422 CANNOT_CHANGE_OWN_STATUS`) → khóa user đích (`404` nếu không có) → bảo vệ mọi tài khoản ADMIN (`422 ADMIN_ACCOUNT_PROTECTED`) → kiểm tra lý do → nếu trạng thái đã như yêu cầu no-op → đổi trạng thái.
- Khi khóa: thu hồi tất cả auth_sessions/refresh_tokens; flush và audit LOCK/UNLOCK trong cùng transaction. Mở khóa không phục hồi phiên cũ. Access/refresh cũ bị `401` vì phiên thu hồi; login bằng mật khẩu đúng khi đang khóa trả `403 ACCOUNT_LOCKED`.

### 2.15 Hạ tầng backend và media

#### API 50 — GET /api/v1/system/health

- Quyền: Public. Nguồn `system/SystemHealthController.java`; không request body/query.
- Dùng JdbcTemplate chạy `SELECT message FROM system_probe WHERE id=1`; `200 {status:"UP",service:"viegym-backend",database:"UP",message:…}`.
- DB lỗi/bản ghi probe thiếu không được đổi thành DOWN có cấu trúc riêng; exception đi qua handler chung → `500 INTERNAL_ERROR`. Không kiểm tra ai-service/SMTP.

#### Tài nguyên bổ sung — GET /media/exercises/{file}

- Quyền: Public cho GET `/media/**`; Spring static resource phục vụ `backend/src/main/resources/static/media`.
- Thành công trả ảnh/GIF theo loại nội dung, không có JSON envelope; tài nguyên thiếu `404`. Lấy URL từ response bài tập thay vì tự ghép. Không truy vấn DB, không cần Bearer.

### 2.16 Dịch vụ AI nội bộ FastAPI

Nguồn: `ai-service/main.py`, `providers.py`. Không có DB riêng, không công cụ SQL/shell/URL cho model; OpenAPI, Swagger và ReDoc đã tắt.

#### API 51 — GET http://127.0.0.1:8000/health

- Public trong phạm vi kết nối được service; `200 {"status":"UP","service":"viegym-ai"}`. Không query/body, không gọi provider, không xác minh cấu hình Gemini hoặc hạn mức.

#### API 52 — POST http://127.0.0.1:8000/internal/chat

- Quyền: header `X-Internal-Key`, so constant-time với AI_INTERNAL_KEY. Thiếu/sai `401 {"detail":{"code":"UNAUTHORIZED"}}`; server chưa có khóa `503 {"detail":{"code":"AI_NOT_CONFIGURED"}}`.
- Body ChatIn: requestId UUID bắt buộc; systemPrompt 1–20000 ký tự; context object bắt buộc; history mặc định [], tối đa 20 tin, mỗi tin role USER/ASSISTANT và content 1–20000; message 1–2000. Sai schema trả `422` định dạng validation mặc định FastAPI.
- Luồng: lấy provider → đổi role USER thành user, ASSISTANT thành model → serialize context vào khối user_data và escape thẻ đóng trong dữ liệu → nối câu hỏi → gọi generate với systemPrompt riêng và deadline mặc định 25 giây → strip nội dung → trả ChatOut.
- `200 {content,model,promptTokens,completionTokens}`; token count có thể null. Rỗng `502 {code:"AI_EMPTY_RESPONSE"}`; provider lỗi `502 {code:"AI_UPSTREAM_ERROR"}`; timeout `504 {code:"AI_TIMEOUT"}`.
- Không lưu requestId/chống gửi lặp tại FastAPI; idempotency do Spring Boot quản lý. Log theo requestId/thời lượng/kết quả, không log toàn payload. Lỗi ngoài các nhánh được bắt có thể thành 500 theo framework.
- Backend chuyển lỗi upstream/khóa nội bộ sang hợp đồng AI công khai; client mobile không gọi endpoint này hoặc giữ khóa nội bộ.

## 3. Hợp đồng HTTP và ví dụ JSON tham chiếu

Phần dưới lấy từ `docs/05-api-contract.md` tại thời điểm rà soát. Các chi tiết đã hiệu chỉnh tại mục 1.3 được ưu tiên. Đường dẫn rút gọn trong phần này có prefix `/api/v1`, trừ `/media/**` và dịch vụ AI nội bộ.

### Hợp đồng API — VieGym MVP

#### 1. Quy ước chung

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

##### 1.1 Lỗi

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

##### 1.2 Phân trang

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

#### 2. Auth

##### `POST /auth/register` — Public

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

##### `POST /auth/login` — Public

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

##### `POST /auth/refresh` — Public

```json
{ "refreshToken": "opaque-random-string" }
```

**200**: cùng cấu trúc với login (token mới, xoay vòng — BR-A04).
Lỗi: `401 INVALID_REFRESH_TOKEN` (sai, hết hạn, đã thu hồi), `403 ACCOUNT_LOCKED`.

##### `POST /auth/logout` — Public

```json
{ "refreshToken": "opaque-random-string" }
```

**204**. Không cần access token (có thể đã hết hạn). Thu hồi phiên chứa refresh token trong body cùng mọi refresh token của phiên đó; access token của phiên bị từ chối ngay. Phiên trên thiết bị khác không ảnh hưởng. Token không tồn tại hoặc đã thu hồi vẫn trả 204.

##### `POST /auth/forgot-password` — Public

```json
{ "email": "minh@example.com" }
```

**204** trong mọi trường hợp (BR-A06). Giới hạn 3 yêu cầu/email/giờ; [ngày 13] thêm 10 yêu cầu/IP/15 phút — vượt giới hạn vẫn 204, chỉ không gửi (BR-A08). Email gửi bất đồng bộ sau khi trả 204.

##### `POST /auth/reset-password` — Public

```json
{ "email": "minh@example.com", "code": "482913", "newPassword": "Matkhau456" }
```

**204**. Lỗi: `400 VALIDATION_ERROR`, `400 INVALID_RESET_CODE` (sai/hết hạn/đã dùng/đã bị vô hiệu sau 5 lần sai — BR-A06), `429 RATE_LIMITED` (vượt giới hạn theo IP, kèm header `Retry-After`).
Không phân biệt "sai mã" với "mã đã bị vô hiệu" để tránh lộ thông tin. [Ngày 13] Email không tồn tại cũng `400 INVALID_RESET_CODE`. Không cấp token; mọi phiên cũ bị thu hồi. `newPassword` theo BR-A02 (lỗi ở `fieldErrors.newPassword`), `code` đúng 6 chữ số (`fieldErrors.code`).

##### `GET /users/me` — User

**200**: `{ "id", "email", "fullName", "role", "timezone", "hasHealthProfile" }`.

---

#### 3. Hồ sơ sức khỏe

##### `GET /health-profile/me` — User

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

##### `PUT /health-profile/me` — User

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

#### 4. Cân nặng

##### `GET /weight-logs?from=YYYY-MM-DD&to=YYYY-MM-DD` — User

Mặc định 90 ngày gần nhất; khoảng tối đa 366 ngày. Sắp xếp `logDate` tăng dần (phục vụ biểu đồ), không phân trang.

**200**

```json
{ "items": [ { "id": "uuid", "logDate": "2026-10-20", "weightKg": 65.0, "note": null } ] }
```

Lỗi: `400` khi `from > to` hoặc khoảng quá dài.

##### `POST /weight-logs` — User

```json
{ "logDate": "2026-10-20", "weightKg": 64.6, "note": "Sau khi ngủ dậy" }
```

**201** (tạo mới) / **200** (cập nhật cùng ngày — BR-WL01): `{ "id", "logDate", "weightKg", "note" }`.
Validation: `logDate` không ở tương lai; `weightKg` 30–300, tối đa 1 chữ số lẻ; `note` ≤ 500 (rỗng → `null`). Gửi lại cùng ngày thay cả `weightKg` và `note`. Field lạ (`userId`) bị bỏ qua.

##### `DELETE /weight-logs/{id}` — User [Thêm ngày 13]

**204**. Lỗi: `404 NOT_FOUND` (không tồn tại hoặc của user khác), `400 VALIDATION_ERROR` (id sai định dạng). Không đổi hồ sơ (BR-H02).

---

#### 5. Bài tập

##### `GET /exercises` — User

Query (đều tùy chọn): `page`, `size`, `keyword` (≤ 100 ký tự sau chuẩn hóa; không phân biệt dấu/hoa thường, `%`/`_` được tìm như chữ thường), `muscleGroup`, `equipment`, `difficulty`. Các bộ lọc kết hợp AND; tham số rỗng = không lọc.
Chỉ trả bài `is_active` (Admin dùng API admin để xem bài ẩn). Sắp xếp theo tên bỏ dấu rồi `id`.

**200**: trang các phần tử

```json
{ "id": "uuid", "name": "Đẩy ngực với tạ đơn (Dumbbell Bench Press)", "muscleGroup": "CHEST", "equipment": "DUMBBELL", "difficulty": "BEGINNER", "thumbnailUrl": "http://…/media/exercises/0289-….jpg" }
```

Lỗi: `400 VALIDATION_ERROR` (`fieldErrors` theo tên tham số) khi enum lọc sai (phân biệt hoa/thường), `page` < 0 hoặc không phải số, `size` ngoài 1–100, `keyword` quá dài. Không có kết quả → `200` với `items` rỗng.

##### `GET /exercises/{id}` — User

**200**: phần tử trên + `"instructions"`, `"commonMistakes"` (mỗi dòng một ý), `"mediaType"` (`IMAGE`/`GIF`/`VIDEO`/null), `"mediaUrl"`, `"contentSource"`, `"mediaLicense"`. App phải hiển thị `mediaLicense` cạnh media.
Lỗi: `400` khi `id` không phải UUID; `404 NOT_FOUND` khi không có hoặc bài đã ẩn.

##### `GET /exercise-filters` — User

**200**: mã dùng trong query kèm nhãn hiển thị, để app không giữ bộ danh mục riêng.

```json
{ "muscleGroups": [ { "code": "CHEST", "name": "Ngực" } ], "equipment": [ { "code": "NONE", "name": "Không dụng cụ" } ], "difficulties": [ { "code": "BEGINNER", "name": "Cơ bản" } ] }
```

##### Media — Public

`GET /media/exercises/{file}`: ảnh/GIF tĩnh, không cần token (Image.network không gửi Bearer). URL lấy từ `thumbnailUrl`/`mediaUrl`, không tự ghép.

---

#### 6. Giáo án

##### `GET /workout-programs?scope=mine|templates` — User

Mặc định `mine`. **200**: `{ "items": [ { "id", "name", "description", "isTemplate", "isActive", "dayCount" } ] }` (số lượng nhỏ, không phân trang).

##### `GET /workout-programs/{id}` — User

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
        { "id": "uuid", "orderNo": 1, "exerciseId": "uuid", "exerciseName": "Squat với tạ đơn", "targetSets": 3, "targetReps": 10, "restSeconds": 90 }
      ]
    }
  ]
}
```

Lỗi: `404`.

##### `POST /workout-programs` — User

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
    { "name": "Buổi A", "exercises": [ { "exerciseId": "uuid", "targetSets": 3, "targetReps": 10, "restSeconds": 90 } ] }
  ]
}
```

**201**: cấu trúc như `GET /workout-programs/{id}`.
Validation: có `templateId` **hoặc** `name` + `days`, không cả hai; 1–7 buổi; mỗi buổi 1–15 bài; `targetSets` 1–10, `targetReps` 1–100, `restSeconds` 0–600. `dayOrder`/`orderNo` do backend gán theo thứ tự mảng.
Lỗi: `400`, `404` (template không tồn tại), `422 EXERCISE_INACTIVE`.

##### `PUT /workout-programs/{id}` — User

Body như tạo tự do (`name`, `description`, `activate`, `days`). Buổi có sẵn gửi kèm `id` để giữ nguyên; buổi không có trong body bị gỡ (archive nếu còn lịch tham chiếu — BR-W07).
[Ngày 7] Thêm `version` **bắt buộc** (lấy từ GET); `activate` null = giữ trạng thái.
**200**, kèm `version` mới. Lỗi: `400`, `403 FORBIDDEN` khi sửa giáo án mẫu, `404`, `409 VERSION_CONFLICT` (version cũ), `422 EXERCISE_INACTIVE`.

##### `POST /workout-programs/{id}/activate` — User [Thêm ngày 7]

Kích hoạt giáo án của mình, tự tắt giáo án đang active (BR-W01); đã active thì không đổi. **200**: như GET. Lỗi: `403` (mẫu), `404`.

Giới hạn MVP: 20 giáo án/user → `409 INVALID_STATE` khi tạo thêm.

---

#### 7. Lịch tập

##### `GET /workout-schedules?from=YYYY-MM-DD&to=YYYY-MM-DD&status=` — User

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

##### `POST /workout-schedules` — User

```json
{ "workoutDayId": "uuid", "scheduledDate": "2026-10-20", "startTime": "18:00", "note": null }
```

**201**: như `GET /workout-schedules/{id}`. Lỗi: `400` (ngày đã qua theo múi giờ user, quá 5 lịch chưa hủy/ngày), `404` (buổi không thuộc user), `409 INVALID_STATE` (buổi đã archived), `422 EXERCISE_INACTIVE` (buổi có bài bị ẩn) [Ngày 7].

##### `GET /workout-schedules/{id}` — User

**200**: phần tử như trên + `"exercises"` của buổi (giống `days[].exercises`) để mở màn ghi nhận. Lỗi: `404`.
[Ngày 8] `workoutLogId` (cả danh sách và chi tiết) là id log khi lịch đã `COMPLETED`, còn lại `null`.

##### `PUT /workout-schedules/{id}` — User

```json
{ "scheduledDate": "2026-10-21", "startTime": "07:00", "note": "Dời sang sáng", "status": "SCHEDULED" }
```

`status` chỉ nhận `SCHEDULED` (giữ) hoặc `CANCELLED`. **Không** nhận `COMPLETED` — hoàn thành chỉ qua `POST /workout-logs` (BR-W04).
Khi `CANCELLED` chỉ đổi trạng thái, ngày/giờ/ghi chú trong body bị bỏ qua. Đổi sang ngày khác phải là hôm nay trở đi.
**200**. Lỗi: `400` (gửi `COMPLETED`, ngày mới đã qua), `404`, `409 INVALID_STATE` (lịch đã COMPLETED/CANCELLED).

---

#### 8. Workout log

##### `POST /workout-logs` — User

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

Sau khi mất mạng, app xác minh bằng `GET /workout-schedules/{id}`: `workoutLogId` khác null nghĩa là đã lưu. [Ngày 8]

##### `GET /workout-logs?from=&to=&page=&size=` — User

`from`/`to`: khoảng đóng theo `workoutDate`, mỗi đầu tùy chọn; gửi cả hai thì tối đa 366 ngày, `from > to` → 400. Phân trang §1.2. Sắp xếp `workoutDate` giảm dần (rồi thời điểm ghi). **200**: trang các phần tử

```json
{ "id": "uuid", "scheduleId": "uuid", "workoutDate": "2026-10-20", "workoutName": "Buổi A", "programName": "Full Body cơ bản",
  "startedAt": "2026-10-20T11:00:00Z", "endedAt": "2026-10-20T11:50:00Z",
  "exerciseCount": 4, "setCount": 12, "totalReps": 120, "totalVolumeKg": 1180.00 }
```

`totalVolumeKg = Σ reps × weightKg` — chỉ tạ ngoài; bài không tạ góp 0 vào volume nhưng vẫn tính trong `totalReps`.

##### `GET /workout-logs/{id}` — User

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
  "createdAt": "2026-10-20T11:51:02Z",
  "exerciseCount": 1, "setCount": 1, "totalReps": 10, "totalVolumeKg": 100.00,
  "exercises": [
    {
      "orderNo": 1,
      "exerciseId": "uuid",
      "exerciseName": "Squat với tạ đơn",
      "sets": [ { "setNo": 1, "reps": 10, "weightKg": 10.0 } ]
    }
  ]
}
```

Lỗi: `404`.

---

#### 9. Món ăn

##### `GET /foods` — User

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

##### `GET /foods/{id}` — User

**200**: phần tử trên + `"nameEn"`, `"source"`, `"sourceUrl"`, `"revision"`. Lỗi: `404` (bao gồm món đã ẩn).

##### `GET /food-filters` — User [Ngày 9]

**200**: `{ "categories": [ { "code", "name" } ], "regions": [ { "code": "VPF", "name": "Toàn quốc" } ] }` — chỉ danh mục còn món hiển thị.

---

#### 10. Thực đơn

##### `GET /meal-plans?date=YYYY-MM-DD` — User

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
        "createdAt": "2026-10-20T00:30:00Z"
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
  "targetsCalculatedAt": "2026-10-19T08:00:00Z"
}
```

`*PerServing*` là snapshot một khẩu phần lúc thêm; `kcal`… của mục = `servings × snapshot`. Tổng cộng ở độ chính xác lưu trữ, làm tròn HALF_UP 2 chữ số khi trả về (NUT-BR07). `servingSize`/`servingUnit` `null` khi nguồn không ghi khối lượng (docs/20 §2).
`targets`/`remaining`/`targetsCalculatedAt` là `null` khi chưa có hồ sơ (UC07‑A8). `targets` là mục tiêu **hiện tại**, kể cả khi xem ngày cũ (NUT-BR09). `remaining` âm = vượt mục tiêu (UC07‑A7).

##### `POST /meal-plans/entries` — User

```json
{ "date": "2026-10-20", "mealType": "BREAKFAST", "foodId": "uuid", "servings": 1.5 }
```

**201**: toàn bộ thực đơn của ngày (cấu trúc `GET /meal-plans`), để app cập nhật tổng ngay. Mỗi lần gọi tạo một mục mới (NUT-BR08), không có khóa chống gửi lặp.
Validation: `mealType` thuộc 4 giá trị; `servings` BR-N02; `date` BR-N07 (≥ 2000-01-01, ≤ hôm nay + 7 theo múi giờ user). Các field `kcal`/macro trong body bị bỏ qua (BR-N04).
Lỗi: `400`, `404` (món không tồn tại), `422 FOOD_INACTIVE`, `422 MEAL_PLAN_LIMIT` (quá 100 mục/ngày).

##### `PUT /meal-plans/entries/{id}` — User

```json
{ "servings": 2, "mealType": "LUNCH" }
```

Cả hai field tùy chọn, ít nhất một. Tính lại từ snapshot, không đọc lại món; món đã ẩn vẫn sửa được. **200**: toàn bộ thực đơn ngày. Lỗi: `400`, `404` (không tồn tại hoặc của user khác).

##### `DELETE /meal-plans/entries/{id}` — User

**200**: toàn bộ thực đơn ngày sau khi xóa (không dùng 204 vì app cần tổng mới). Thực đơn vẫn còn khi hết món (BR-N06). Lỗi: `404`.

---

#### 11. Dashboard

##### `GET /dashboard?date=YYYY-MM-DD` — User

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
    "targetsCalculatedAt": "2026-10-19T03:00:00Z"
  },
  "training": {
    "today": [ { "scheduleId": "uuid", "scheduledDate": "2026-10-20", "startTime": "18:00", "name": "Buổi A", "programName": "Full Body", "status": "COMPLETED", "workoutLogId": "uuid" } ],
    "week": { "from": "2026-10-19", "to": "2026-10-25", "scheduled": 3, "completed": 1, "cancelled": 0 },
    "next": null
  },
  "generatedAt": "2026-10-20T05:00:00.000Z"
}
```

Tuần = thứ Hai–Chủ nhật chứa `date`. Không có dữ liệu → giá trị `null`/mảng rỗng, không lỗi. [Ngày 11, docs/25]:
- `date` mặc định hôm nay theo `users.timezone`; ngoài 2000–2099 hoặc sai định dạng → 400. Không nhận `userId`.
- `nutrition` = kết quả `GET /meal-plans?date=` (mục tiêu **hiện tại**, NUT-BR09); chưa hồ sơ → `targets`/`remaining` = `null`; `remaining` âm = vượt.
- `week.scheduled` = số lịch **không hủy** (mẫu số tiến độ); `cancelled` chỉ để hiển thị.
- `today` gồm cả lịch đã hủy. `next` = lịch SCHEDULED sớm nhất trong 30 ngày tính từ **hôm nay thực**, không theo `date`.
- `health.hasProfile=false` → các trường khác `null`. `latestWeightLog` = `{ "logDate", "weightKg" }` của bản ghi có ngày đo mới nhất, `null` khi chưa ghi; có thể khác `weightKg` (cân nặng hồ sơ, BR-H02).

---

#### 12. AI Coach

##### `POST /ai/coach/chat` — User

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

##### `GET /ai/conversations?page=&size=` — User

Sắp xếp `lastMessageAt` giảm dần. **200**: trang `{ "id", "title", "lastMessageAt", "createdAt" }`.

##### `GET /ai/conversations/{id}/messages?page=&size=` — User

Sắp xếp `createdAt` tăng dần; mặc định `size=50`. **200**: trang các phần tử

```json
{ "id": "uuid", "role": "USER", "content": "...", "createdAt": "...", "requestStatus": "FAILED", "clientRequestId": "6f1c8a1e-..." }
```

`requestStatus`/`clientRequestId` chỉ có ở tin nhắn USER, để app hiện nút "Thử lại" cho câu hỏi FAILED.
Lỗi: `404` (không tồn tại hoặc thuộc user khác — AI-BR03).

[Ngày 12] Tin USER có thêm `errorCode` (khi FAILED). Request PROCESSING quá 2 phút được chuyển `FAILED / AI_TIMEOUT` ngay khi đọc (BR-AI07). `size` tối đa: danh sách hội thoại 50 (mặc định 20), tin nhắn 100 (mặc định 50).

##### Hợp đồng nội bộ backend → `ai-service`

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

#### 13. Admin (UC12 — chức năng hỗ trợ, chi tiết hóa khi làm trang admin)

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

#### 14. Đối chiếu use case ↔ API

| Use case | API |
|---|---|
| UC01 | `/auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout`, `/users/me` |
| UC02 | `/health-profile/me` |
| UC03 | `/exercises`, `/exercise-filters` |
| UC04 | `/workout-programs` |
| UC05 | `/workout-schedules` |
| UC06 | `/workout-logs` |
| UC07 | `/foods`, `/meal-plans`, `/meal-plans/entries` |
| UC08 | `/weight-logs` |
| UC09 | `/dashboard` |
| UC10 | `/ai/coach/chat`, `/ai/conversations` |
| UC11 | `/auth/forgot-password`, `/auth/reset-password` |
| UC12 | `/admin/*` |


## 4. Schema DTO theo mã nguồn

### Danh mục enum trên giao diện API

| Kiểu / field | Giá trị hợp lệ |
|---|---|
| UserRole | USER, ADMIN |
| UserStatus | ACTIVE, LOCKED |
| Sex | MALE, FEMALE |
| ActivityLevel | SEDENTARY, LIGHT, MODERATE, ACTIVE, VERY_ACTIVE |
| Goal | LOSE_WEIGHT, MAINTAIN, GAIN_MUSCLE |
| MuscleGroup | CHEST, BACK, SHOULDERS, ARMS, LEGS, GLUTES, CORE, FULL_BODY, CARDIO |
| Equipment | NONE, DUMBBELL, BARBELL, MACHINE, CABLE, BAND, OTHER |
| Difficulty | BEGINNER, INTERMEDIATE, ADVANCED |
| MediaType | IMAGE, GIF, VIDEO |
| ScheduleStatus | SCHEDULED, COMPLETED, CANCELLED; PUT lịch chỉ nhận SCHEDULED/CANCELLED |
| MealType | BREAKFAST, LUNCH, DINNER, SNACK |
| FoodRegion | VPF (Toàn quốc), HAN (Hà Nội), HAP (Hải Phòng), SFF (Miền Bắc) |
| DataQuality | SOURCED, ESTIMATED, DEMO |
| AiMessage.Role | USER, ASSISTANT |
| AiChatRequest.Status | PROCESSING, SUCCEEDED, FAILED |

Mã enum phân biệt hoa/thường. Nhãn hiển thị của bài tập/món ăn lấy qua API filters/options; categoryCode lấy từ DB qua options, không phải một enum cố định trong Java.

Các khai báo dưới đây trích trực tiếp phần tham số của Java record: tên field chính là JSON camelCase, kiểu boxed/record không có annotation bắt buộc có thể null tùy nghiệp vụ. `@NotNull`/`@NotBlank`/`@NotEmpty` mô tả bắt buộc; `@Size`, `@Digits`, `@Min`/`@Max`, `@DecimalMin`/`@DecimalMax` mô tả giới hạn. Các validation liên trường và phụ thuộc trạng thái/ngày nằm trong phần 2. Những constructor chuẩn hóa chuỗi không xuất hiện trong trích đoạn schema, được giải thích trong thiết kế từng API.

### AdminDtos

Nguồn: `backend/src/main/java/com/viegym/backend/admin/AdminDtos.java`.

```java
public record FoodRequest(
        @NotBlank(message = "Vui lòng nhập tên món")
        @Size(max = 150, message = "Tên món tối đa 150 ký tự")
        String name,

        @Size(max = 200, message = "Tên tiếng Anh tối đa 200 ký tự")
        String nameEn,

        @NotBlank(message = "Vui lòng chọn danh mục")
        String categoryCode,

        FoodRegion region,

        @NotBlank(message = "Vui lòng nhập nhãn khẩu phần")
        @Size(max = 100, message = "Nhãn khẩu phần tối đa 100 ký tự")
        String servingDescription,

        @DecimalMin(value = "0", inclusive = false, message = "Khối lượng phần phải lớn hơn 0")
        @Digits(integer = 5, fraction = 2, message = "Khối lượng phần tối đa 99999,99, 2 chữ số lẻ")
        BigDecimal servingSize,

        @Pattern(regexp = "^(g|ml)$", message = "Đơn vị là g hoặc ml")
        String servingUnit,

        @NotNull(message = "Vui lòng nhập kcal")
        @DecimalMin(value = "0", message = "Không được âm")
        @Digits(integer = 5, fraction = 2, message = "Tối đa 99999,99, 2 chữ số lẻ")
        BigDecimal kcalPerServing,

        @NotNull(message = "Vui lòng nhập đạm")
        @DecimalMin(value = "0", message = "Không được âm")
        @Digits(integer = 4, fraction = 2, message = "Tối đa 9999,99, 2 chữ số lẻ")
        BigDecimal proteinPerServing,

        @NotNull(message = "Vui lòng nhập bột đường")
        @DecimalMin(value = "0", message = "Không được âm")
        @Digits(integer = 4, fraction = 2, message = "Tối đa 9999,99, 2 chữ số lẻ")
        BigDecimal carbsPerServing,

        @NotNull(message = "Vui lòng nhập chất béo")
        @DecimalMin(value = "0", message = "Không được âm")
        @Digits(integer = 4, fraction = 2, message = "Tối đa 9999,99, 2 chữ số lẻ")
        BigDecimal fatPerServing,

        @NotNull(message = "Vui lòng chọn mức tin cậy")
        DataQuality dataQuality,

        @NotBlank(message = "Vui lòng nhập nguồn số liệu")
        @Size(max = 200, message = "Nguồn tối đa 200 ký tự")
        String source,

        @Size(max = 500, message = "URL tối đa 500 ký tự")
        @Pattern(regexp = HTTP_URL, message = "URL phải bắt đầu bằng http:// hoặc https://")
        String sourceUrl,

        @Size(max = 500, message = "URL tối đa 500 ký tự")
        @Pattern(regexp = HTTP_URL, message = "URL phải bắt đầu bằng http:// hoặc https://")
        String imageUrl,

        @Size(max = 300, message = "Ghi chú rà soát tối đa 300 ký tự")
        String reviewNote,

        @NotNull(message = "Vui lòng chọn trạng thái hiển thị")
        Boolean active,

        Integer revision
    );

public record AdminFoodItem(UUID id, String code, String name, Option category, String servingDescription,
                                BigDecimal kcalPerServing, DataQuality dataQuality, boolean active,
                                int revision);

public record AdminFoodDetail(UUID id, String code, String name, String nameEn, Option category,
                                  Option region, String servingDescription, BigDecimal servingSize,
                                  String servingUnit, BigDecimal kcalPerServing, BigDecimal proteinPerServing,
                                  BigDecimal carbsPerServing, BigDecimal fatPerServing, DataQuality dataQuality,
                                  String source, String sourceUrl, String imageUrl, String reviewNote,
                                  boolean active, int revision);

public record AdminFoodOptions(List<Option> categories, List<Option> regions,
                                   List<DataQuality> dataQualities, List<String> servingUnits);

public record ExerciseRequest(
        @NotBlank(message = "Vui lòng nhập tên bài")
        @Size(max = 150, message = "Tên bài tối đa 150 ký tự")
        String name,

        @NotNull(message = "Vui lòng chọn nhóm cơ")
        MuscleGroup muscleGroup,

        @NotNull(message = "Vui lòng chọn thiết bị")
        Equipment equipment,

        @NotNull(message = "Vui lòng chọn độ khó")
        Difficulty difficulty,

        @NotBlank(message = "Vui lòng nhập hướng dẫn")
        @Size(max = 4000, message = "Hướng dẫn tối đa 4000 ký tự")
        String instructions,

        @NotBlank(message = "Vui lòng nhập lỗi thường gặp")
        @Size(max = 4000, message = "Lỗi thường gặp tối đa 4000 ký tự")
        String commonMistakes,

        @Size(max = 500, message = "URL tối đa 500 ký tự")
        String thumbnailUrl,

        MediaType mediaType,

        @Size(max = 500, message = "URL tối đa 500 ký tự")
        String mediaUrl,

        @Size(max = 500, message = "Nguồn nội dung tối đa 500 ký tự")
        String contentSource,

        @Size(max = 500, message = "Giấy phép media tối đa 500 ký tự")
        String mediaLicense,

        @NotNull(message = "Vui lòng chọn trạng thái hiển thị")
        Boolean active,

        Integer revision
    );

public record AdminExerciseItem(UUID id, String code, String name, MuscleGroup muscleGroup,
                                    Equipment equipment, Difficulty difficulty, String thumbnailPreviewUrl,
                                    boolean active, int revision);

public record AdminExerciseDetail(UUID id, String code, String name, MuscleGroup muscleGroup,
                                      Equipment equipment, Difficulty difficulty, String instructions,
                                      String commonMistakes, String thumbnailUrl, String thumbnailPreviewUrl,
                                      MediaType mediaType, String mediaUrl, String mediaPreviewUrl,
                                      String contentSource, String mediaLicense, boolean active, int revision);

public record AdminUserItem(UUID id, String email, String fullName, UserRole role, UserStatus status,
                                Instant createdAt);

public record UserStatusRequest(
        @NotNull(message = "Vui lòng chọn trạng thái")
        UserStatus status,

        @Size(max = 300, message = "Lý do tối đa 300 ký tự")
        String reason
    );
```

### AiDtos

Nguồn: `backend/src/main/java/com/viegym/backend/ai/dto/AiDtos.java`.

```java
public record ChatRequest(
        @NotNull(message = "Thiếu mã yêu cầu")
        UUID clientRequestId,

        UUID conversationId,

        @NotNull(message = "Vui lòng nhập câu hỏi")
        @Size(max = 10_000, message = "Câu hỏi tối đa 2.000 ký tự")
        String message);

public record ConversationRef(UUID id, String title);

public record MessageItem(UUID id, AiMessage.Role role, String content, Instant createdAt);

public record ChatResult(UUID requestId, UUID clientRequestId, AiChatRequest.Status status,
                             ConversationRef conversation, MessageItem userMessage, MessageItem assistantMessage);

public record ConversationItem(UUID id, String title, Instant lastMessageAt, Instant createdAt);

public record HistoryItem(UUID id, AiMessage.Role role, String content, Instant createdAt,
                              AiChatRequest.Status requestStatus, UUID clientRequestId, String errorCode);
```

### LoginRequest

Nguồn: `backend/src/main/java/com/viegym/backend/auth/dto/LoginRequest.java`.

```java
public record LoginRequest(
    @NotBlank(message = "Vui lòng nhập email") String email,
    @NotBlank(message = "Vui lòng nhập mật khẩu") String password
);
```

### RefreshRequest

Nguồn: `backend/src/main/java/com/viegym/backend/auth/dto/RefreshRequest.java`.

```java
public record RefreshRequest(
    @NotBlank(message = "Thiếu refresh token")
    @Size(max = 128, message = "Refresh token không hợp lệ")
    String refreshToken
);
```

### RegisterRequest

Nguồn: `backend/src/main/java/com/viegym/backend/auth/dto/RegisterRequest.java`.

```java
public record RegisterRequest(
    @NotBlank(message = "Vui lòng nhập email")
    @Email(message = "Email không hợp lệ")
    @Size(max = 254, message = "Email tối đa 254 ký tự")
    String email,

    // BR-A02. Giới hạn 72 byte UTF-8 của BCrypt kiểm tra thêm ở AuthService.
    @NotBlank(message = "Vui lòng nhập mật khẩu")
    @Size(min = 8, max = 72, message = "Mật khẩu từ 8 đến 72 ký tự")
    @Pattern(regexp = "^(?=.*\\p{L})(?=.*\\p{Nd}).*$", message = "Mật khẩu cần ít nhất một chữ cái và một chữ số")
    String password,

    @NotBlank(message = "Vui lòng nhập họ tên")
    @Size(max = 100, message = "Họ tên tối đa 100 ký tự")
    String fullName
);
```

### TokenResponse

Nguồn: `backend/src/main/java/com/viegym/backend/auth/dto/TokenResponse.java`.

```java
public record TokenResponse(
    String tokenType,
    String accessToken,
    long accessTokenExpiresIn,
    String refreshToken,
    UserResponse user
);
```

### UserResponse

Nguồn: `backend/src/main/java/com/viegym/backend/auth/dto/UserResponse.java`.

```java
public record UserResponse(
    UUID id,
    String email,
    String fullName,
    UserRole role,
    String timezone,
    boolean hasHealthProfile
);
```

### PasswordResetDtos

Nguồn: `backend/src/main/java/com/viegym/backend/auth/reset/PasswordResetDtos.java`.

```java
public record ForgotPasswordRequest(
        @NotBlank(message = "Vui lòng nhập email")
        @Size(max = 254, message = "Email tối đa 254 ký tự")
        String email
    );

public record ResetPasswordRequest(
        @NotBlank(message = "Vui lòng nhập email")
        @Size(max = 254, message = "Email tối đa 254 ký tự")
        String email,

        @NotBlank(message = "Vui lòng nhập mã")
        @Pattern(regexp = "^\\d{6}$", message = "Mã gồm 6 chữ số")
        String code,

        // BR-A02, như RegisterRequest; giới hạn 72 byte UTF-8 kiểm thêm ở service.
        @NotBlank(message = "Vui lòng nhập mật khẩu mới")
        @Size(min = 8, max = 72, message = "Mật khẩu từ 8 đến 72 ký tự")
        @Pattern(regexp = "^(?=.*\\p{L})(?=.*\\p{Nd}).*$", message = "Mật khẩu cần ít nhất một chữ cái và một chữ số")
        String newPassword
    );
```

### PageResponse

Nguồn: `backend/src/main/java/com/viegym/backend/common/web/PageResponse.java`.

```java
public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages,
                              boolean hasNext);
```

### DashboardDtos

Nguồn: `backend/src/main/java/com/viegym/backend/dashboard/DashboardDtos.java`.

```java
public record DashboardView(LocalDate date, String timezone, Health health, Nutrition nutrition,
                                Training training, Instant generatedAt);

public record Health(boolean hasProfile, BigDecimal weightKg, BigDecimal heightCm, BigDecimal bmi, Goal goal,
                         WeightLogRef latestWeightLog);

public record WeightLogRef(LocalDate logDate, BigDecimal weightKg);

public record Nutrition(int entryCount, Nutrients totals, Nutrients targets, Nutrients remaining,
                            Instant targetsCalculatedAt);

public record Training(List<ScheduleRef> today, WeekStats week, ScheduleRef next);

public record ScheduleRef(UUID scheduleId, LocalDate scheduledDate,
                              @JsonFormat(pattern = "HH:mm") LocalTime startTime, String name, String programName,
                              ScheduleStatus status, UUID workoutLogId);

public record WeekStats(LocalDate from, LocalDate to, int scheduled, int completed, int cancelled);
```

### ExerciseDetail

Nguồn: `backend/src/main/java/com/viegym/backend/exercise/dto/ExerciseDetail.java`.

```java
public record ExerciseDetail(UUID id, String name, MuscleGroup muscleGroup, Equipment equipment,
                             Difficulty difficulty, String thumbnailUrl, String instructions,
                             String commonMistakes, MediaType mediaType, String mediaUrl,
                             String contentSource, String mediaLicense);
```

### ExerciseFilters

Nguồn: `backend/src/main/java/com/viegym/backend/exercise/dto/ExerciseFilters.java`.

```java
public record ExerciseFilters(List<Option> muscleGroups, List<Option> equipment, List<Option> difficulties);

public record Option(String code, String name);
```

### ExerciseSummary

Nguồn: `backend/src/main/java/com/viegym/backend/exercise/dto/ExerciseSummary.java`.

```java
public record ExerciseSummary(UUID id, String name, MuscleGroup muscleGroup, Equipment equipment,
                              Difficulty difficulty, String thumbnailUrl);
```

### FoodDtos

Nguồn: `backend/src/main/java/com/viegym/backend/food/dto/FoodDtos.java`.

```java
public record Option(String code, String name);

public record FoodSummary(UUID id, String code, String name, Option category, Option region,
                              String servingDescription, BigDecimal servingSize, String servingUnit,
                              BigDecimal kcalPerServing, BigDecimal proteinPerServing, BigDecimal carbsPerServing,
                              BigDecimal fatPerServing, DataQuality dataQuality, String imageUrl);

public record FoodDetail(UUID id, String code, String name, String nameEn, Option category, Option region,
                             String servingDescription, BigDecimal servingSize, String servingUnit,
                             BigDecimal kcalPerServing, BigDecimal proteinPerServing, BigDecimal carbsPerServing,
                             BigDecimal fatPerServing, DataQuality dataQuality, String source, String sourceUrl,
                             String imageUrl, int revision);

public record FoodFilters(List<Option> categories, List<Option> regions);
```

### HealthProfileRequest

Nguồn: `backend/src/main/java/com/viegym/backend/health/dto/HealthProfileRequest.java`.

```java
public record HealthProfileRequest(
    @NotNull(message = "Vui lòng chọn giới tính")
    Sex sex,

    @NotNull(message = "Vui lòng nhập ngày sinh")
    LocalDate dateOfBirth,

    @NotNull(message = "Vui lòng nhập chiều cao")
    @DecimalMin(value = "100.0", message = "Chiều cao từ 100 đến 250 cm")
    @DecimalMax(value = "250.0", message = "Chiều cao từ 100 đến 250 cm")
    @Digits(integer = 3, fraction = 1, message = "Chiều cao tối đa 1 chữ số thập phân")
    BigDecimal heightCm,

    @NotNull(message = "Vui lòng nhập cân nặng")
    @DecimalMin(value = "30.0", message = "Cân nặng từ 30 đến 300 kg")
    @DecimalMax(value = "300.0", message = "Cân nặng từ 30 đến 300 kg")
    @Digits(integer = 3, fraction = 1, message = "Cân nặng tối đa 1 chữ số thập phân")
    BigDecimal weightKg,

    @NotNull(message = "Vui lòng chọn mức vận động")
    ActivityLevel activityLevel,

    @NotNull(message = "Vui lòng chọn mục tiêu")
    Goal goal
);
```

### HealthProfileResponse

Nguồn: `backend/src/main/java/com/viegym/backend/health/dto/HealthProfileResponse.java`.

```java
public record HealthProfileResponse(Profile profile, Targets targets);

public record Profile(Sex sex, LocalDate dateOfBirth, int age, BigDecimal heightCm, BigDecimal weightKg,
                          ActivityLevel activityLevel, Goal goal, Instant updatedAt);

public record Targets(BigDecimal bmi, BigDecimal bmrKcal, BigDecimal tdeeKcal, BigDecimal targetKcal,
                          BigDecimal proteinG, BigDecimal carbsG, BigDecimal fatG, boolean kcalFloorApplied,
                          String formulaVersion, Instant calculatedAt);
```

### MealDtos

Nguồn: `backend/src/main/java/com/viegym/backend/meal/dto/MealDtos.java`.

```java
public record AddEntryRequest(
        @NotNull(message = "Vui lòng chọn ngày")
        LocalDate date,

        @NotNull(message = "Vui lòng chọn bữa")
        MealType mealType,

        @NotNull(message = "Vui lòng chọn món")
        UUID foodId,

        @NotNull(message = "Vui lòng nhập số khẩu phần")
        @DecimalMin(value = "0", inclusive = false, message = "Số khẩu phần phải lớn hơn 0")
        @DecimalMax(value = "20", message = "Số khẩu phần tối đa 20")
        @Digits(integer = 2, fraction = 2, message = "Số khẩu phần tối đa 2 chữ số thập phân")
        BigDecimal servings);

public record UpdateEntryRequest(
        MealType mealType,

        @DecimalMin(value = "0", inclusive = false, message = "Số khẩu phần phải lớn hơn 0")
        @DecimalMax(value = "20", message = "Số khẩu phần tối đa 20")
        @Digits(integer = 2, fraction = 2, message = "Số khẩu phần tối đa 2 chữ số thập phân")
        BigDecimal servings);

public record Nutrients(BigDecimal kcal, BigDecimal proteinG, BigDecimal carbsG, BigDecimal fatG);

public record EntryItem(UUID id, UUID foodId, String foodName, MealType mealType, String servingDescription,
                            BigDecimal servingSize, String servingUnit, BigDecimal servings,
                            BigDecimal kcalPerServing, BigDecimal proteinPerServingG,
                            BigDecimal carbsPerServingG, BigDecimal fatPerServingG, BigDecimal kcal,
                            BigDecimal proteinG, BigDecimal carbsG, BigDecimal fatG, DataQuality dataQuality,
                            Instant createdAt);

public record MealPlanView(LocalDate date, int entryCount, Map<MealType, List<EntryItem>> meals,
                               Map<MealType, Nutrients> mealTotals, Nutrients totals, Nutrients targets,
                               Nutrients remaining, Instant targetsCalculatedAt);
```

### WeightLogDtos

Nguồn: `backend/src/main/java/com/viegym/backend/weight/WeightLogDtos.java`.

```java
public record SaveWeightLogRequest(
        @NotNull(message = "Vui lòng chọn ngày đo")
        LocalDate logDate,

        // Cùng khoảng với hồ sơ (docs/04 §3.1): kiểm tra dữ liệu nhập, không phải phân loại sức khỏe.
        @NotNull(message = "Vui lòng nhập cân nặng")
        @DecimalMin(value = "30.0", message = "Cân nặng từ 30 đến 300 kg")
        @DecimalMax(value = "300.0", message = "Cân nặng từ 30 đến 300 kg")
        @Digits(integer = 3, fraction = 1, message = "Cân nặng tối đa 1 chữ số thập phân")
        BigDecimal weightKg,

        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
        String note
    );

public record WeightLogItem(UUID id, LocalDate logDate, BigDecimal weightKg, String note);

public record WeightLogList(List<WeightLogItem> items);

public record SaveResult(WeightLogItem item, boolean created);
```

### LogDtos

Nguồn: `backend/src/main/java/com/viegym/backend/workout/dto/LogDtos.java`.

```java
public record CreateLogRequest(
        @NotNull(message = "Vui lòng chọn buổi tập")
        UUID scheduleId,

        /** Thời điểm thực tế, có offset hoặc Z; tùy chọn. */
        Instant startedAt,

        Instant endedAt,

        @Size(max = 1000, message = "Ghi chú tối đa 1000 ký tự")
        String note,

        @NotEmpty(message = "Cần ghi ít nhất một bài với một hiệp")
        @Size(max = MAX_EXERCISES, message = "Tối đa " + MAX_EXERCISES + " bài mỗi buổi")
        List<@Valid @NotNull(message = "Bài tập không hợp lệ") LogExerciseRequest> exercises
    );

public record LogExerciseRequest(
        @NotNull(message = "Vui lòng chọn bài tập")
        UUID exerciseId,

        @NotEmpty(message = "Cần ít nhất một hiệp")
        @Size(max = MAX_SETS, message = "Tối đa " + MAX_SETS + " hiệp mỗi bài")
        List<@Valid @NotNull(message = "Hiệp không hợp lệ") SetRequest> sets
    );

public record SetRequest(
        @NotNull(message = "Vui lòng nhập số lần")
        @Min(value = 1, message = "Số lần từ 1 đến 1000")
        @Max(value = 1000, message = "Số lần từ 1 đến 1000")
        Integer reps,

        @NotNull(message = "Vui lòng nhập mức tạ (0 nếu không dùng tạ)")
        @DecimalMin(value = "0", message = "Mức tạ từ 0 đến 999,99 kg")
        @DecimalMax(value = "999.99", message = "Mức tạ từ 0 đến 999,99 kg")
        @Digits(integer = 3, fraction = 2, message = "Mức tạ tối đa 2 chữ số thập phân")
        BigDecimal weightKg
    );

public record SetItem(int setNo, int reps, BigDecimal weightKg);

public record LogExerciseItem(int orderNo, UUID exerciseId, String exerciseName, List<SetItem> sets);

public record LogDetail(UUID id, UUID scheduleId, LocalDate workoutDate, String workoutName, String programName,
                            Instant startedAt, Instant endedAt, String note, Instant createdAt, int exerciseCount,
                            int setCount, int totalReps, BigDecimal totalVolumeKg, List<LogExerciseItem> exercises);

public record LogSummary(UUID id, UUID scheduleId, LocalDate workoutDate, String workoutName, String programName,
                             Instant startedAt, Instant endedAt, int exerciseCount, int setCount, int totalReps,
                             BigDecimal totalVolumeKg);
```

### ProgramDtos

Nguồn: `backend/src/main/java/com/viegym/backend/workout/dto/ProgramDtos.java`.

```java
public record ProgramRequest(
        UUID templateId,

        @Size(max = 100, message = "Tên giáo án tối đa 100 ký tự")
        String name,

        @Size(max = 1000, message = "Mô tả tối đa 1000 ký tự")
        String description,

        Boolean activate,

        Integer version,

        @Size(min = 1, max = MAX_DAYS, message = "Giáo án có từ 1 đến " + MAX_DAYS + " buổi")
        List<@Valid @NotNull(message = "Buổi không hợp lệ") DayRequest> days
    );

public record DayRequest(
        UUID id,

        @NotBlank(message = "Vui lòng nhập tên buổi")
        @Size(max = 100, message = "Tên buổi tối đa 100 ký tự")
        String name,

        @NotNull(message = "Buổi cần ít nhất một bài")
        @Size(min = 1, max = MAX_EXERCISES_PER_DAY,
            message = "Mỗi buổi có từ 1 đến " + MAX_EXERCISES_PER_DAY + " bài")
        List<@Valid @NotNull(message = "Bài không hợp lệ") ExerciseRequest> exercises
    );

public record ExerciseRequest(
        @NotNull(message = "Vui lòng chọn bài tập")
        UUID exerciseId,

        @NotNull(message = "Vui lòng nhập số hiệp")
        @Min(value = 1, message = "Số hiệp từ 1 đến 10")
        @Max(value = 10, message = "Số hiệp từ 1 đến 10")
        Integer targetSets,

        @NotNull(message = "Vui lòng nhập số lần")
        @Min(value = 1, message = "Số lần từ 1 đến 100")
        @Max(value = 100, message = "Số lần từ 1 đến 100")
        Integer targetReps,

        @NotNull(message = "Vui lòng nhập thời gian nghỉ")
        @Min(value = 0, message = "Thời gian nghỉ từ 0 đến 600 giây")
        @Max(value = 600, message = "Thời gian nghỉ từ 0 đến 600 giây")
        Integer restSeconds
    );

public record ProgramList(List<ProgramSummary> items);

public record ProgramSummary(UUID id, String name, String description, boolean isTemplate, boolean isActive,
                                 int dayCount);

public record ProgramDetail(UUID id, String name, String description, boolean isTemplate, boolean isActive,
                                UUID sourceTemplateId, int version, List<DayItem> days);

public record DayItem(UUID id, int dayOrder, String name, List<ExerciseItem> exercises);

public record ExerciseItem(UUID id, int orderNo, UUID exerciseId, String exerciseName, boolean exerciseActive,
                               String thumbnailUrl, int targetSets, int targetReps, int restSeconds);
```

### ScheduleDtos

Nguồn: `backend/src/main/java/com/viegym/backend/workout/dto/ScheduleDtos.java`.

```java
public record CreateScheduleRequest(
        @NotNull(message = "Vui lòng chọn buổi tập")
        UUID workoutDayId,

        @NotNull(message = "Vui lòng chọn ngày")
        LocalDate scheduledDate,

        /** Giờ địa phương theo múi giờ user, "HH:mm"; null = cả ngày. */
        @JsonFormat(pattern = "HH:mm")
        LocalTime startTime,

        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
        String note
    );

public record UpdateScheduleRequest(
        @NotNull(message = "Vui lòng chọn ngày")
        LocalDate scheduledDate,

        @JsonFormat(pattern = "HH:mm")
        LocalTime startTime,

        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
        String note,

        @NotNull(message = "Vui lòng gửi trạng thái")
        ScheduleStatus status
    );

public record ScheduleList(LocalDate from, LocalDate to, List<ScheduleItem> items);

public record ScheduleItem(UUID id, LocalDate scheduledDate, @JsonFormat(pattern = "HH:mm") LocalTime startTime,
                               ScheduleStatus status, String note, DayRef workoutDay, UUID workoutLogId);

public record DayRef(UUID id, String name, UUID programId, String programName, boolean archived);

public record ScheduleDetail(UUID id, LocalDate scheduledDate, @JsonFormat(pattern = "HH:mm") LocalTime startTime,
                                 ScheduleStatus status, String note, DayRef workoutDay, UUID workoutLogId,
                                 List<ExerciseItem> exercises);
```

## 5. Kiểm chứng và giới hạn của bản rà soát

- Đã kiểm kê annotation mapping của toàn bộ controller, đối chiếu service, DTO, security, serializer lỗi, cấu hình và migration; tìm điểm gọi trong `mobile/lib` và `admin/src` để xác định client sử dụng.
- Nguồn test hiện có: `backend/src/test/java/com/viegym/backend` gồm integration test cho auth/reset/health/weight/exercise/food/program/schedule/log/meal/dashboard/AI/admin; `ai-service/test_main.py` kiểm tra hợp đồng nội bộ bằng provider giả.
- Đây là phân tích tĩnh và bổ sung tài liệu; không khẳng định đã chạy server, gọi thực tế 52 endpoint hoặc chạy lại bộ integration test. Backend integration test cần Docker/Testcontainers, cấu hình chạy thực tế cần DB/khóa JWT; các giá trị hạn mức/timeout được ghi là mặc định và có thể thay bởi môi trường triển khai.
- Không tìm thấy endpoint upload media, xóa giáo án, sửa/xóa workout log, đổi timezone/họ tên, quản lý mẫu qua admin, stream chat hoặc API đọc audit log trong các controller hiện tại; không coi các chức năng đó là API đã có.
