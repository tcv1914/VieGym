# 51 — Đợt 3 (VieGym v2): Tài khoản & Bảo mật

> Ngày: 2026-12-15 · Nhánh: `v2/identity` (tách từ `v2/api-ui` @ 16a249e) · Căn cứ: `API_specs.md` §2, §8 (admin auth, audit-logs); `database.md` §4.1–§4.4, §9.3; `UAT.md` bước 1, 4, 5, 6, 21
>
> Giữ: PK UUID (docs/49 D7), envelope/lỗi của đợt 2 (docs/50 §1 2A), màu xanh lá.

## 0. Lộ trình các đợt còn lại (theo UAT.md)

| Đợt | Nội dung | UAT |
|---|---|---|
| **3 (tài liệu này)** | Tài khoản USER (OTP đăng ký, đăng nhập/refresh/đăng xuất, quên/đổi mật khẩu, chặn ADMIN trên mobile) + phiên Admin web bằng cookie/CSRF + audit log có redact | 1, 4, 5, 6, 21 |
| 4 | Onboarding 11 bước, `/health/profile`, `/users/me`, nutrition target, dashboard, trang cá nhân, cân nặng | 7, 9, 14, 16 |
| 5 | Giáo án/lịch, buổi tập trực tiếp + nghỉ giữa hiệp, tổng kết + PR, phân tích + phục hồi nhóm cơ | 11, 12, 13, 15 |
| 6 | Nhật ký bữa ăn theo gram/phần + cảnh báo macro, thông báo in-app, AI consent | 18, 19, 20 |
| 7 | Media/MinIO (upload ảnh/video admin, presigned URL), hoàn thiện UAT end-to-end | 2 (media) |

## 1. Phạm vi đợt 3

| Gói | Nội dung |
|---|---|
| 3A Backend identity USER | Migration: `users` thêm `auth_provider` (LOCAL), `provider_subject`, `email_verified_at`, `last_login_at`, status `PENDING`; `refresh_tokens` thêm `audience` (`MOBILE_USER`/`ADMIN_WEB`), `status`, `csrf_secret_hash`; bảng `otp_codes` (gộp luôn mã đặt lại mật khẩu cũ); `security_rate_limit_events`. User hiện có → `ACTIVE`, `email_verified_at = created_at`. Endpoint đúng `API_specs.md` §2: `POST /auth/register` (PENDING + OTP REGISTER, không cấp token), `/auth/otp/verify`, `/auth/otp/resend` (429 `OTP_COOLDOWN` + `Retry-After`), `/auth/login` (ADMIN → 403 `ADMIN_WEB_ONLY`, không tạo token; PENDING → kèm challenge, không token), `/auth/refresh` (giữ audience, reuse → revoke family), `/auth/logout`, `/auth/password/forgot` (luôn 200 trung tính), `/auth/password/reset` (`resetProof` một lần), `/auth/password/change`. `AuthSession.user` có `authProvider`, `status`, `onboarding{healthProfileCompleted, equipmentCompleted}`. Gỡ path cũ (`/forgot-password`, `/reset-password`) sau khi mobile chuyển. |
| 3B Backend admin web | `/admin/auth/login|refresh|logout|session`: cookie `HttpOnly; Secure; SameSite=Strict`, không trả token trong JSON, CSRF token (header) cho mọi mutation cookie; USER/sai mật khẩu → 401 `INVALID_CREDENTIALS`. Mọi `/admin/**` (trừ `/admin/auth/**`) yêu cầu audience `ADMIN_WEB`; token `MOBILE_USER` → 403. `audit_logs` theo `database.md` §9.3 (`actor_role`, `action`, `target_type`, `target_id`, `result`, `change_summary` JSONB đã redact, `correlation_id`, `ip_address`, `user_agent`) + chuyển dữ liệu từ `admin_audit_logs`; ghi audit cho mutation admin + sự kiện bảo mật (đăng nhập admin, đổi/đặt lại mật khẩu, refresh reuse). `GET /admin/audit-logs` (lọc `actorId, action, targetType, targetId, result, from, to, correlationId`, phân trang). |
| 3C Mobile | Đăng ký → màn nhập OTP 6 số (đếm ngược gửi lại), quên mật khẩu → OTP → mật khẩu mới, Cài đặt → **Bảo mật tài khoản** (đổi mật khẩu; dòng "Xác thực 2 lớp: chưa hỗ trợ" chỉ đọc), thông báo `ADMIN_WEB_ONLY` ở đăng nhập, đăng xuất gọi server rồi luôn xóa token local. |
| 3D Admin web | Bỏ lưu token phía trình duyệt; đăng nhập/refresh/đăng xuất qua cookie (`credentials: 'include'`), gửi CSRF header, bootstrap bằng `GET /admin/auth/session`; trang **Audit Logs** (lọc + xem chi tiết `change_summary`). |

**Ngoài đợt 3:** đăng nhập Google/Facebook (cần app ID/secret thật của người dùng — để đợt sau), 2FA (spec không có API; chỉ hiện trạng thái), quản lý user P1 mở rộng.

## 2. Quyết định mặc định (phiên chính tự chốt, đổi được)

- D1. Social login hoãn; cột `auth_provider`/`provider_subject` vẫn tạo sẵn.
- D2. OTP 6 số, TTL 10 phút, cooldown gửi lại 60 giây, tối đa 5 lần thử/challenge; gửi qua mailer SMTP hiện có (dev: Mailpit `http://127.0.0.1:8025`). Không log OTP/hash.
- D3. `challengeId` = UUID chuỗi (lệch ví dụ `otp_…` nhưng không ràng buộc).
- D4. Access token TTL giữ nguyên; audience nằm trong claim JWT (`aud`) và cột `refresh_tokens.audience`.
- D5. Cookie admin: `vg_admin_at` (access, path `/api/v1/admin`), `vg_admin_rt` (refresh, path `/api/v1/admin/auth`); CSRF double-submit: server trả `csrfToken` trong JSON, lưu hash trong `refresh_tokens.csrf_secret_hash`, client gửi header `X-CSRF-Token`. Dev qua Vite proxy để cùng origin.

## 3. Phân công

| Đợt nhỏ | Việc | Mức | Ghi chú |
|---|---|---|---|
| W1 | 3A backend identity + test | Opus (3b) | phần nhạy cảm: đăng nhập/phân quyền |
| W1 | 3C mobile theo contract §2 | Sonnet | song song, dùng fake API trong test |
| W2 | 3B admin auth cookie/CSRF + audit | Opus (3b) | sau 3A (chung TokenService/SecurityConfig) |
| W3 | 3D admin web | Sonnet | sau 3B |
| cuối | Review bảo mật toàn đợt | phiên chính (cân nhắc Fable nếu thấy rủi ro) | — |
| cuối | Chạy tích hợp, commit khi người dùng đồng ý | phiên chính | — |

## 4. Tiến độ

| Gói | Trạng thái |
|---|---|
| 3A | xong (chưa commit) |
| 3B | xong (chưa commit) — `./mvnw -q test` xanh (291 test) |
| 3C | xong (chưa commit); đã khớp với 3A: login PENDING = 403 `ACCOUNT_PENDING` + `data.challenge`, sai mật khẩu hiện tại = 400 `VALIDATION_ERROR` field `currentPassword` |
| 3D | xong (chưa commit) — admin: `tsc` sạch, `vitest` xanh |

## 5. Ghi chú

### 3A notes

**Migration:** `V29__identity_v2.sql` — `users` (+`auth_provider`, `provider_subject` unique partial, `email_verified_at`, `last_login_at`, status `PENDING`, `password_hash` nullable + CHECK LOCAL phải có); user cũ giữ ACTIVE/LOCKED, `email_verified_at = created_at`. `auth_sessions` + `audience` (họ token = một phiên). `refresh_tokens` + `audience`, `status`, `replaced_by_token_id`, `device_info`, `csrf_secret_hash`, `ip_address`. Bảng mới `otp_codes`, `security_rate_limit_events` (PK UUID). `password_reset_tokens` bị DROP (mã cũ TTL 15 phút, hash không tương thích).

**Lệch so với API_specs / database.md (có chủ ý):**
- `otp_codes` thêm `pending_password_hash` (mật khẩu gắn với đúng lần đăng ký lại một email PENDING — người khác đăng ký lại không chiếm được tài khoản) và `reset_proof_hash/expires_at/consumed_at` (resetProof một lần, TTL 10 phút, chỉ lưu SHA-256).
- Chống dò email: đăng ký email đã ACTIVE/LOCKED/ADMIN và quên mật khẩu với email không đủ điều kiện (không tồn tại, PENDING, ADMIN, social) trả challenge "mồi" (`otp_codes.user_id = NULL`) cùng hình dạng; không gửi mail, verify luôn `OTP_INVALID`. Vì vậy `409 EMAIL_ALREADY_EXISTS` không còn dùng ở `/auth/register`.
- Đăng ký lại email PENDING không đổi `full_name`; mật khẩu chỉ áp dụng khi challenge của lần đó được verify.
- `/auth/password/forgot`: trong cooldown/vượt giới hạn gửi → 200 với `data: null` (không phụ thuộc email tồn tại). Admin không dùng luồng quên mật khẩu mobile.
- `/auth/logout` không bắt buộc access token (refresh token trong body là credential) để app luôn đăng xuất được; trả 200 `data: null`. Token kênh khác bị bỏ qua (vẫn 200).
- Sai `currentPassword` ở `/auth/password/change` → `400 VALIDATION_ERROR` (field `currentPassword`), không dùng 401 để app không hiểu nhầm là hết phiên; tính vào giới hạn đăng nhập sai. Thành công thu hồi mọi phiên khác, giữ phiên hiện tại.
- Refresh token bị dùng lại → thu hồi mọi phiên của user (giữ BR-A04, mạnh hơn "family").
- `PENDING` đăng nhập đúng mật khẩu → `403 ACCOUNT_PENDING`, `data.challenge` (dùng lại challenge còn mở hoặc gửi mã mới; nếu đang cooldown thì `data.retryAfterSeconds`).
- Giới hạn đăng nhập (5/email, 20/IP/15 phút) chuyển từ bộ nhớ sang `security_rate_limit_events` (xóa >24h mỗi giờ). OTP: 5 mã/email, 30 mã/IP mỗi giờ, cooldown 60 giây/email, 50 lần verify sai/IP/giờ (`viegym.otp.*`).

**Mã lỗi cuối:** `INVALID_CREDENTIALS` 401, `ACCOUNT_LOCKED` 403, `ACCOUNT_PENDING` 403, `ADMIN_WEB_ONLY` 403, `SESSION_AUDIENCE_INVALID` 403 (refresh token ADMIN_WEB ở `/auth/refresh`; token ADMIN_WEB gọi API mobile; ADMIN cầm token MOBILE_USER gọi `/admin/**` — USER gọi `/admin/**` vẫn `FORBIDDEN`), `INVALID_REFRESH_TOKEN` 401, `OTP_INVALID` 400, `OTP_EXPIRED` 400, `OTP_ATTEMPTS_EXCEEDED` 429, `OTP_COOLDOWN` 429, `RATE_LIMITED` 429 (đều có `Retry-After`), `RESET_PROOF_INVALID` 400, `PASSWORD_CHANGE_NOT_SUPPORTED` 422, `VALIDATION_ERROR` 400.

**Cho 3B:** access token mang `aud` = `MOBILE_USER`/`ADMIN_WEB` (bỏ `viegym.auth.audience`); `/api/v1/admin/**` yêu cầu ROLE_ADMIN + authority `AUD_ADMIN_WEB`, mọi route khác `AUD_MOBILE_USER`. Tạo phiên admin: `SessionService.startAdminWeb(user, deviceInfo, ip)` (tự kiểm ADMIN + ACTIVE; người gọi phải kiểm mật khẩu), refresh/logout admin: `SessionService.refresh(raw, SessionAudience.ADMIN_WEB, …)` / `logout(raw, ADMIN_WEB)`. CSRF: `IssuedSession.refreshTokenRecord().setCsrfSecretHash(...)` (cột `refresh_tokens.csrf_secret_hash` đã có). Test admin hiện tạo phiên qua `TestAccounts.adminWebSession(...)` (backend/src/test/.../TestAccounts.java). Admin web client hiện không đăng nhập được (403 `ADMIN_WEB_ONLY`) cho tới 3B/3D.

## 6. Ghi chú 3B (cho 3D admin web)

**Cookie** (đặt bởi server, JS không đọc được): `vg_admin_at` = access token, `Path=/api/v1/admin`, `Max-Age=900`; `vg_admin_rt` = refresh token, `Path=/api/v1/admin/auth`, `Max-Age` = hạn refresh còn lại (≤ 30 ngày). Cả hai `HttpOnly; Secure; SameSite=Strict`. Xóa cookie = cùng path, `Max-Age=0`. Dev: Vite proxy `/api` → backend (cùng origin), gọi `fetch(..., {credentials: 'include'})`; CORS không đổi. `Secure` vẫn chạy trên `http://localhost` (trình duyệt coi localhost là secure context).

**CSRF:** `csrfToken` trả trong JSON của login/refresh; client giữ trong bộ nhớ (không localStorage) và gửi header `X-CSRF-Token` cho mọi POST/PUT/PATCH/DELETE dưới `/api/v1/admin/**` khi xác thực bằng cookie. Sai/thiếu → `403 CSRF_INVALID`. Server chỉ lưu SHA-256 (trên refresh token hiện hành của phiên, so thời gian hằng); refresh sinh token mới, token cũ hết hiệu lực. Sau khi tải lại trang client không còn csrfToken → gọi `POST /admin/auth/refresh` để lấy lại.

**Endpoint** (đều bọc envelope `{success, message, data}`):
- `POST /api/v1/admin/auth/login` `{email, password}` → `data: {admin: {id, email, role}, expiresIn, csrfToken}` + đặt 2 cookie. USER / sai mật khẩu / email lạ / ADMIN không ACTIVE → `401 INVALID_CREDENTIALS`; quá giới hạn (chung bộ đếm LOGIN với mobile, 5/email, 20/IP/15 phút) → `429 RATE_LIMITED` + `Retry-After`.
- `POST /api/v1/admin/auth/refresh` (không body; chỉ đọc cookie `vg_admin_rt`) → cùng shape login, đặt lại 2 cookie. Lỗi `401 INVALID_REFRESH_TOKEN` (thiếu/hết hạn/đã thu hồi/dùng lại — dùng lại thì thu hồi mọi phiên của user) hoặc `403 SESSION_AUDIENCE_INVALID` → server xóa cookie, client về màn đăng nhập.
- `POST /api/v1/admin/auth/logout` + header `X-CSRF-Token` → `200 data:null`, thu hồi phiên, xóa cookie. Phiên còn hiệu lực mà CSRF sai → `403 CSRF_INVALID` (không thu hồi, giữ cookie). Phiên đã hết hạn/thu hồi hoặc không có cookie → vẫn 200 + xóa cookie (không cần CSRF).
- `GET /api/v1/admin/auth/session` → `data: {admin: {id, email, role}, expiresAt}` (`expiresAt` = hạn access cookie hiện tại; không trả token/csrf). Chưa đăng nhập/hết hạn → `401 UNAUTHORIZED` → thử refresh một lần rồi về login.
- `GET /api/v1/admin/audit-logs?actorId&action&targetType&targetId&result&from&to&correlationId&page=0&size=20` (`size` 1–100, `from/to` ISO instant, `result` = `SUCCEEDED|DENIED|FAILED`), mới nhất trước → `data: {content[], page, size, totalElements, totalPages, hasNext}`; item `{id, actorId, actorEmail, actorRole, action, targetType, targetId, result, changeSummary (JSON object|null), correlationId, ipAddress, userAgent, createdAt}`.

**Xác thực `/api/v1/admin/**`:** nhận cookie `vg_admin_at` hoặc header `Authorization: Bearer` (giữ cho test/công cụ; vẫn phải là phiên `ADMIN_WEB`, Bearer không cần CSRF vì không tự gửi kèm). API mobile KHÔNG đọc cookie admin (như chưa đăng nhập → 401). Token `MOBILE_USER` ở `/admin/**`: USER → `403 FORBIDDEN`, ADMIN → `403 SESSION_AUDIENCE_INVALID`. Mã lỗi khác giữ như 3A.

**Audit (`audit_logs`, V30):** bảng theo database.md §9.3 (PK/target_id UUID); dữ liệu `admin_audit_logs` chuyển sang (`correlation_id='legacy'`, `reason`/`changed_fields` → `change_summary`), bảng cũ bị DROP. `action`/`target_type` đang dùng: `CREATE|UPDATE|ACTIVATE|DEACTIVATE` × `FOOD|EXERCISE` (CREATE có `changeSummary.after` = request), `LOCK|UNLOCK` × `USER` (`reason`), `ADMIN_LOGIN` × `USER` (SUCCEEDED; DENIED có `reason` = `BAD_CREDENTIALS|NOT_ACTIVE_ADMIN|RATE_LIMITED`, actor rỗng, target = tài khoản nếu email tồn tại), `ADMIN_LOGOUT` × `AUTH_SESSION`, `REFRESH_TOKEN_REUSE` × `AUTH_SESSION` (DENIED, `audience`), `PASSWORD_CHANGE` (SUCCEEDED / DENIED `WRONG_CURRENT_PASSWORD`) và `PASSWORD_RESET` × `USER` (actor = chính user). Mutation admin ghi cùng giao dịch; sự kiện bảo mật ghi giao dịch riêng sau khi giao dịch chính kết thúc, lỗi ghi chỉ log. `change_summary` qua `AuditRedactor`: khóa chứa (không phân biệt hoa thường, bỏ `_`/`-`) `password, token, otp, code, secret, apikey, csrf, resetproof` → `"[REDACTED]"` ở mọi độ sâu (cố ý redact thừa, vd. `categoryCode`). `correlation_id` = `X-Correlation-Id` của request.

**Thay đổi phụ trên code 3A:** `SessionService.refresh` đổi `noRollbackFor` sang `ApiException` (để gọi lồng trong giao dịch admin refresh không bị rollback-only; trước lỗi không có ghi gì ngoài thu hồi khi reuse).
