# Database Schema — VieGym

> Thiết kế dữ liệu quan hệ cho ứng dụng quản lý sức khỏe, luyện tập, dinh
> dưỡng và AI Coach cá nhân hóa VieGym.
>
> **Phiên bản tài liệu:** 1.3 — 2026-09-14
> **Hệ quản trị:** PostgreSQL 16+
> **Nguồn yêu cầu:** [SRS v3.3](../spec/specs.md),
> [phân rã phân hệ](../spec/phan_ra_phan_he_he_thong.md),
> [luồng nghiệp vụ](../spec/bussiness_mainflow.md),
> [System Architecture](../kientruchethong/sa.md) và
> [Tech Stack](./techstack.md).

> **Lệch có chủ đích trong repo VieGym (docs/49 §11, cập nhật 2026-12-15 — theo yêu cầu §15):**
>
> - **PK/FK dùng `UUID`** (`gen_random_uuid()`) thay cho `BIGINT IDENTITY` ở mọi bảng; tên bảng/cột/constraint
>   còn lại theo tài liệu này. Đợt 1 mới khớp master data (`equipment`, `muscle_groups`, `exercises`,
>   `exercise_muscle_groups`, `exercise_equipment`, `favorite_exercises`, `dataset_import_batches`,
>   `exercise_import_registry`, `foods`, `favorite_foods`, `user_preferences`, `user_equipment_preferences`;
>   migration V24–V28); domain khác khớp ở đợt của nó.
> - **Cột mở rộng:** `equipment`/`muscle_groups` thêm `name_en`, `sort_order` (`muscle_groups` thêm `region`);
>   `exercises` thêm `name_vi`, `movement_pattern`, `revision`; `dataset_import_batches` thêm `adopted_records`,
>   `hidden_records`, `rejected_records`, `report JSONB` (lý do từng bản ghi bị loại).
> - **Cột cũ giữ tạm (deprecated) đến đợt 2 (API + mobile):** `exercises.code`, `muscle_group`, `equipment`,
>   `is_active`, `thumbnail_url`, `media_type`, `media_url`, `media_license`, `content_source`; `foods.code`,
>   `category_id` (→ `food_categories`), `region`, `revision`, `image_url`, `name_en`, `serving_description`,
>   `data_quality`, `source`, `source_url`, `review_note`, `is_active`. `is_active` luôn đồng bộ với `visibility`.
> - **Bảng bổ sung `food_import_registry`** (`source`, `source_external_id` PK ghép, `food_id`, `source_version`,
>   `record_checksum`, `last_import_batch_id`, `imported_at`, `updated_at`) — mirror `exercise_import_registry`
>   cho importer món ăn insert-only.
> - **Importer:** insert-only theo `(source, source_external_id)`; ngoại lệ một lần ở lần nhập thành công đầu
>   tiên: nhận (adopt) bản ghi seed cũ qua `legacyCode`/mã món để giữ UUID, seed không được nhận → `HIDDEN`.

---

## 1. Mục tiêu và phạm vi

PostgreSQL là **source of truth** cho identity, hồ sơ, sức khỏe, luyện tập,
dinh dưỡng, consent, recommendation và audit. Schema này phục vụ Spring Boot
modular monolith; Flutter và FastAPI AI Service không truy cập database trực
tiếp.

Các nguyên tắc bắt buộc:

- Backend là thành phần duy nhất thực thi mutation nghiệp vụ và tính các metric
  authoritative.
- Mọi dữ liệu cá nhân có `user_id` trực tiếp hoặc ownership path rõ ràng.
- Foreign key, unique constraint, check constraint và transaction bảo vệ các
  invariant quan trọng; authorization/ownership vẫn phải kiểm tra ở service.
- `MealEntry`, workout log và AI proposal lưu snapshot cần thiết để lịch sử
  không đổi khi master data thay đổi.
- Binary ảnh/video nằm trong S3-compatible object storage; PostgreSQL chỉ lưu
  metadata và object key.
- Schema được version hóa bằng Flyway. Không dùng Hibernate/JPA
  `ddl-auto=update` ở staging/production.
- Dashboard là read model tổng hợp từ dữ liệu đã commit, không có bảng nguồn sự
  thật riêng trong P0.
- Redis chỉ là cache/rate-limit tùy chọn; mất Redis không được làm mất session
  hoặc business record authoritative.

Ký hiệu phạm vi:

- **P0:** bắt buộc cho MVP/demo.
- **P1:** chỉ triển khai sau khi P0 ổn định.
- Các bảng không ghi chú là P0.

---

## 2. Entity Relationship Diagram

```text
[users] 1──1 [user_profiles]
   │     1──1 [user_preferences]
   │     1──N [user_equipment_preferences] N──1 [equipment]
   │     1──1 [health_profiles] 1──0..1 [nutrition_targets]
   │     1──N [weight_logs]
   │
   ├──1──N [workout_programs] 1──N [workout_days]
   │                                  └──1──N [workout_exercises] N──1 [exercises]
   ├──1──N [workout_schedules] 1──N [workout_sessions]
   │                                  └──0..1 [workout_logs]
   │                                           └──1──N [workout_exercise_logs]
   │                                                    └──1──N [workout_set_logs]
   ├──1──N [favorite_exercises] N──1 [exercises]
   │
   ├──1──N [meal_plans] 1──N [meals] 1──N [meal_entries] N──1 [foods]
   ├──1──N [favorite_foods] N──1 [foods]
   │
   ├──1──1 [ai_consent_settings] 1──N [ai_consent_histories]
   ├──1──N [ai_conversations] 1──N [ai_messages]
   │                               └──0..N [ai_conversation_summaries]
   ├──1──N [ai_recommendations] 1──N [ai_recommendation_logs]
   ├──1──N [notifications]
   └──1──1 [notification_preferences]

[exercises] N──N [muscle_groups] (via exercise_muscle_groups)
[exercises] N──N [equipment]     (via exercise_equipment)
[media_objects] ──polymorphic owner──> [exercises] | [foods]
[ai_requests] 1──N [ai_validation_logs]
[users] 1──N [audit_logs] (actor_id)
```

Quan hệ ownership quan trọng:

| Resource                                    | Ownership path                                    |
| ------------------------------------------- | ------------------------------------------------- |
| Health, Weight, Program, Schedule, Meal, AI | `resource.user_id → users.id`                     |
| Workout Day/Exercise                        | `workout_program_id → workout_programs.user_id`   |
| Workout Session/Log                         | `workout_schedule_id → workout_schedules.user_id` |
| Meal/Entry                                  | `meal_plan_id → meal_plans.user_id`               |
| AI Message/Summary                          | `conversation_id → ai_conversations.user_id`      |
| Recommendation Log                          | `recommendation_id → ai_recommendations.user_id`  |
| Favorite Exercise/Food, Notification        | `resource.user_id → users.id`                     |

---

## 3. Quy ước nền tảng

### 3.1. Naming, key và timestamp

- Tên bảng/cột dùng `snake_case`, danh từ số nhiều cho bảng.
- Primary key mặc định: `BIGINT GENERATED BY DEFAULT AS IDENTITY`.
- Bảng liên kết dùng composite primary key nếu không cần định danh riêng.
- Entity mutable có `created_at TIMESTAMPTZ NOT NULL DEFAULT now()` và
  `updated_at TIMESTAMPTZ NOT NULL DEFAULT now()`.
- Timestamp lưu UTC; API/UI chuyển sang timezone người dùng.
- Ngày nghiệp vụ như ngày ăn, ngày tập, ngày cân dùng `DATE`.
- Khối lượng lưu bằng kilogram, chiều cao bằng centimeter, thời lượng bằng
  second, năng lượng bằng kcal và macro bằng gram.
- Giá trị đo/tính dùng `NUMERIC`, không dùng floating point cho dữ liệu
  authoritative.
- Email được normalize lowercase/trim trước khi lưu. Unique email nên dùng
  index trên `lower(email)` để chống trùng khác hoa/thường.
- JSON linh hoạt dùng `JSONB`, nhưng các field cần join/filter/constraint phải
  là cột quan hệ thông thường.

### 3.2. Enum và controlled value

Ứng dụng có thể ánh xạ các giá trị dưới đây bằng `VARCHAR` + `CHECK` để migration
dễ mở rộng, thay vì PostgreSQL native enum:

| Nhóm                    | Giá trị                                                                                                                                                               |
| ----------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `user_role`             | `USER`, `ADMIN`                                                                                                                                                       |
| `account_status`        | `PENDING`, `ACTIVE`, `LOCKED`, `DISABLED`                                                                                                                             |
| `auth_provider`         | `LOCAL`, `GOOGLE`, `FACEBOOK`                                                                                                                                         |
| `otp_purpose`           | `REGISTER`, `PASSWORD_RESET`; `LOGIN_VERIFY` dành cho P1 nếu bổ sung MFA                                                                                              |
| `token_status`          | `ACTIVE`, `REVOKED`, `EXPIRED`                                                                                                                                        |
| `session_audience`      | `MOBILE_USER`, `ADMIN_WEB`                                                                                                                                            |
| `gender`                | `MALE`, `FEMALE`, `OTHER`, `UNSPECIFIED`                                                                                                                              |
| `calculation_sex`       | `MALE`, `FEMALE`, `UNSPECIFIED`                                                                                                                                       |
| `activity_level`        | `SEDENTARY`, `LIGHT`, `MODERATE`, `ACTIVE`, `VERY_ACTIVE`                                                                                                             |
| `fitness_goal`          | `LOSE_WEIGHT`, `MAINTAIN_WEIGHT`, `GAIN_WEIGHT`, `GAIN_MUSCLE`                                                                                                        |
| `program_status`        | `ACTIVE`, `INACTIVE`, `ARCHIVED`                                                                                                                                      |
| `schedule_status`       | `PLANNED`, `COMPLETED`, `MISSED`, `CANCELLED`                                                                                                                         |
| `session_status`        | `IN_PROGRESS`, `PAUSED`, `COMPLETED`, `DISCARDED`                                                                                                                     |
| `difficulty`            | `BEGINNER`, `INTERMEDIATE`, `ADVANCED`                                                                                                                                |
| `exercise_visibility`   | `PUBLIC`, `HIDDEN`                                                                                                                                                    |
| `meal_type`             | `BREAKFAST`, `LUNCH`, `DINNER`, `SNACK`                                                                                                                               |
| `food_visibility`       | `PUBLIC`, `HIDDEN`                                                                                                                                                    |
| `consent_mode`          | `ENABLED`, `DISABLED`                                                                                                                                                 |
| `ai_context_type`       | `CHAT`, `DAILY_RECOMMENDATION`, `WEEKLY_REVIEW`, `PLAN_ADJUSTMENT`                                                                                                    |
| `recommendation_type`   | `NUTRITION`, `WORKOUT`, `RECOVERY`, `HABIT`, `PLAN`                                                                                                                   |
| `recommendation_status` | `PENDING`, `APPLIED`, `DISMISSED`, `EXPIRED`                                                                                                                          |
| `ai_priority`           | `LOW`, `MEDIUM`, `HIGH`                                                                                                                                               |
| `ai_safety_level`       | Provider validation: `NORMAL`, `CAUTION`, `BLOCKED`; recommendation đã persist: chỉ `NORMAL`, `CAUTION`                                                               |
| `allowed_action`        | P0: `NONE`, `ADD_MEAL_ENTRY_PROPOSAL`, `CREATE_WORKOUT_SCHEDULE_PROPOSAL`, `UPDATE_USER_PREFERENCE_PROPOSAL`, `REVIEW_NUTRITION_TARGET_PROPOSAL`, `LOG_REMINDER_ONLY` |

### 3.3. Soft delete và retention

| Entity                                        | Chính sách                                                                                       |
| --------------------------------------------- | ------------------------------------------------------------------------------------------------ |
| `users`                                       | Dùng `deleted_at`; không cascade xóa lịch sử nghiệp vụ/audit.                                    |
| `exercises`, `foods`                          | Dùng `visibility = HIDDEN` và `deleted_at`; lịch sử vẫn giữ FK/snapshot.                         |
| `workout_programs`                            | Archive/soft delete; không xóa log đã hoàn thành.                                                |
| `media_objects`                               | Chuyển trạng thái/orphan trước khi xóa object vật lý.                                            |
| Token, OTP                                    | Có thể hard-delete sau thời hạn retention bảo mật.                                               |
| Log nghiệp vụ, consent, recommendation, audit | Không soft delete trong runtime demo; purge cùng reset môi trường theo runbook đồ án tốt nghiệp. |

Không đặt `ON DELETE CASCADE` từ `users` vào dữ liệu sức khỏe, workout,
nutrition, AI hoặc audit. Cascade chỉ phù hợp với thành phần cấu hình chưa tạo
lịch sử, ví dụ `workout_day → workout_exercise`, và vẫn phải do use case kiểm
soát.

---

## 4. Identity & Profile Domain

### 4.1. `users`

| Column                     | Type         | Constraints                 | Description                                           |
| -------------------------- | ------------ | --------------------------- | ----------------------------------------------------- |
| `id`                       | BIGINT       | PK, IDENTITY                | Định danh user                                        |
| `email`                    | VARCHAR(255) | NOT NULL                    | Email đã normalize; unique không phân biệt hoa thường |
| `password_hash`            | VARCHAR(255) | NULLABLE                    | BCrypt/Argon2 hash; null với tài khoản social-only    |
| `auth_provider`            | VARCHAR(20)  | NOT NULL                    | `LOCAL`, `GOOGLE`, `FACEBOOK`                         |
| `provider_subject`         | VARCHAR(255) | NULLABLE                    | Subject do Google/Meta xác minh server-side           |
| `role`                     | VARCHAR(20)  | NOT NULL, DEFAULT `USER`    | `USER`, `ADMIN`                                       |
| `status`                   | VARCHAR(20)  | NOT NULL, DEFAULT `PENDING` | Trạng thái account                                    |
| `email_verified_at`        | TIMESTAMPTZ  | NULLABLE                    | Thời điểm verify email                                |
| `last_login_at`            | TIMESTAMPTZ  | NULLABLE                    | Login thành công gần nhất                             |
| `deleted_at`               | TIMESTAMPTZ  | NULLABLE                    | Soft delete/deactivate                                |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL                    | Audit timestamp                                       |

Constraints/index chính:

- `UNIQUE INDEX uq_users_email_ci ON users(lower(email))`.
- Unique partial `(auth_provider, provider_subject)` khi `provider_subject IS NOT NULL`.
- Email trùng với account/provider khác không được tự động liên kết; P0 trả conflict và yêu cầu flow liên kết có xác thực.
- Local account phải có `password_hash`; account `ACTIVE` phải đã verify theo
  flow tương ứng.

### 4.2. `refresh_tokens`

| Column                 | Type         | Constraints                         | Description                                                                        |
| ---------------------- | ------------ | ----------------------------------- | ---------------------------------------------------------------------------------- |
| `id`                   | BIGINT       | PK, IDENTITY                        | Token record                                                                       |
| `user_id`              | BIGINT       | FK → `users(id)`, NOT NULL          | Chủ phiên                                                                          |
| `token_hash`           | VARCHAR(255) | NOT NULL, UNIQUE                    | Chỉ lưu hash, không lưu token plaintext                                            |
| `audience`             | VARCHAR(30)  | NOT NULL                            | `MOBILE_USER` hoặc `ADMIN_WEB`; không cho refresh chéo kênh                        |
| `status`               | VARCHAR(20)  | NOT NULL, DEFAULT `ACTIVE`          | ACTIVE/REVOKED/EXPIRED                                                             |
| `expires_at`           | TIMESTAMPTZ  | NOT NULL                            | Hết hạn                                                                            |
| `revoked_at`           | TIMESTAMPTZ  | NULLABLE                            | Thời điểm revoke                                                                   |
| `replaced_by_token_id` | BIGINT       | FK → `refresh_tokens(id)`, NULLABLE | Chuỗi rotation                                                                     |
| `device_info`          | VARCHAR(255) | NULLABLE                            | Metadata thiết bị tối thiểu                                                        |
| `csrf_secret_hash`     | VARCHAR(255) | NULLABLE                            | Bắt buộc cho `ADMIN_WEB` nếu CSRF secret được lưu server-side; không lưu plaintext |
| `ip_address`           | INET         | NULLABLE                            | IP phát hành phiên                                                                 |
| `created_at`           | TIMESTAMPTZ  | NOT NULL                            | Thời điểm phát hành                                                                |

Constraints/index chính:

- `CHECK (audience IN ('MOBILE_USER', 'ADMIN_WEB'))`.
- `ADMIN_WEB` session chỉ được phát hành cho `users.role='ADMIN'` và account
  `ACTIVE`; invariant liên bảng được enforce trong Identity service/transaction.
- `MOBILE_USER` session chỉ được phát hành cho `users.role='USER'`; ADMIN login
  qua `/auth/**` không tạo row/token.
- Index `(user_id, audience, status, expires_at)` phục vụ revoke/list session.
- Rotation giữ nguyên audience; refresh chéo audience bị từ chối và audit như
  security event phù hợp.

### 4.3. `otp_codes`

| Column                | Type         | Constraints                    | Description                                     |
| --------------------- | ------------ | ------------------------------ | ----------------------------------------------- |
| `id`                  | BIGINT       | PK, IDENTITY                   | OTP challenge                                   |
| `user_id`             | BIGINT       | FK → `users(id)`, NULLABLE     | Có thể null trong một số flow chống enumeration |
| `destination`         | VARCHAR(255) | NOT NULL                       | Email đã normalize                              |
| `purpose`             | VARCHAR(30)  | NOT NULL                       | REGISTER/PASSWORD_RESET trong P0                |
| `code_hash`           | VARCHAR(255) | NOT NULL                       | Hash OTP                                        |
| `attempt_count`       | SMALLINT     | NOT NULL, DEFAULT 0, CHECK ≥ 0 | Số lần thử                                      |
| `max_attempts`        | SMALLINT     | NOT NULL, CHECK > 0            | Ngưỡng khóa challenge                           |
| `expires_at`          | TIMESTAMPTZ  | NOT NULL                       | Hết hạn OTP                                     |
| `resend_available_at` | TIMESTAMPTZ  | NOT NULL                       | Cooldown gửi lại                                |
| `consumed_at`         | TIMESTAMPTZ  | NULLABLE                       | Đã dùng thành công                              |
| `created_at`          | TIMESTAMPTZ  | NOT NULL                       | Thời điểm tạo                                   |

Không log `code_hash`, OTP plaintext hoặc token. Rate-limit phân tán có thể
dùng Redis, nhưng record authoritative của flow vẫn nằm ở PostgreSQL.

### 4.4. `security_rate_limit_events`

| Column             | Type         | Constraints  | Description                       |
| ------------------ | ------------ | ------------ | --------------------------------- |
| `id`               | BIGINT       | PK, IDENTITY | Security event                    |
| `scope`            | VARCHAR(30)  | NOT NULL     | `LOGIN`, `OTP_SEND`, `OTP_VERIFY` |
| `subject_key_hash` | VARCHAR(128) | NOT NULL     | Hash email/user key đã normalize  |
| `ip_address`       | INET         | NULLABLE     | IP nguồn                          |
| `succeeded`        | BOOLEAN      | NOT NULL     | Kết quả attempt                   |
| `created_at`       | TIMESTAMPTZ  | NOT NULL     | Thời điểm attempt                 |

Bảng này hỗ trợ counter/cooldown bền vững khi Redis không sẵn sàng và chỉ giữ
retention ngắn (mặc định 24 giờ). P0 trả `429` trong thời gian cooldown; không
tự động đổi account sang `LOCKED`. `LOCKED` là thao tác quản trị/P1.

### 4.5. `user_profiles`

| Column                     | Type         | Constraints                          | Description                                     |
| -------------------------- | ------------ | ------------------------------------ | ----------------------------------------------- |
| `id`                       | BIGINT       | PK, IDENTITY                         | Profile record                                  |
| `user_id`                  | BIGINT       | FK → `users(id)`, NOT NULL, UNIQUE   | Quan hệ 1:1                                     |
| `display_name`             | VARCHAR(120) | NOT NULL                             | Tên hiển thị                                    |
| `avatar_media_id`          | BIGINT       | NULLABLE                             | Media avatar; policy media kiểm tra tại service |
| `timezone`                 | VARCHAR(64)  | NOT NULL, DEFAULT `Asia/Ho_Chi_Minh` | IANA timezone                                   |
| `locale`                   | VARCHAR(10)  | NOT NULL, DEFAULT `vi-VN`            | Ngôn ngữ/định dạng                              |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL                             | Audit timestamp                                 |

### 4.6. `user_preferences`

| Column                              | Type        | Constraints                        | Description                                        |
| ----------------------------------- | ----------- | ---------------------------------- | -------------------------------------------------- |
| `id`                                | BIGINT      | PK, IDENTITY                       | Preference record                                  |
| `user_id`                           | BIGINT      | FK → `users(id)`, NOT NULL, UNIQUE | Quan hệ 1:1                                        |
| `disliked_foods`                    | JSONB       | NOT NULL, DEFAULT `[]`             | Món user không thích                               |
| `allergies`                         | JSONB       | NOT NULL, DEFAULT `[]`             | Dị ứng user tự khai báo                            |
| `dietary_constraints`               | JSONB       | NOT NULL, DEFAULT `[]`             | Ràng buộc dinh dưỡng                               |
| `meal_preferences`                  | JSONB       | NOT NULL, DEFAULT `{}`             | Cấu trúc/khẩu vị bữa ăn                            |
| `training_preferences`              | JSONB       | NOT NULL, DEFAULT `{}`             | Loại/lịch tập ưu tiên                              |
| `preferred_training_time`           | TIME        | NULLABLE                           | Thời gian tập thường dùng                          |
| `equipment_onboarding_completed_at` | TIMESTAMPTZ | NULLABLE                           | Phân biệt chưa hoàn tất với đã chọn danh sách rỗng |
| `created_at`, `updated_at`          | TIMESTAMPTZ | NOT NULL                           | Audit timestamp                                    |

JSON phải là array/object đúng loại bằng `CHECK (jsonb_typeof(...))`. Dị ứng và
constraints được ưu tiên hơn recommendation tối ưu macro.

### 4.7. `user_equipment_preferences`

| Column         | Type        | Constraints                    | Description          |
| -------------- | ----------- | ------------------------------ | -------------------- |
| `user_id`      | BIGINT      | FK → `users(id)`, NOT NULL     | User sở hữu          |
| `equipment_id` | BIGINT      | FK → `equipment(id)`, NOT NULL | Thiết bị có thể dùng |
| `created_at`   | TIMESTAMPTZ | NOT NULL                       | Thời điểm chọn       |
|                |             | PK (`user_id`, `equipment_id`) | Không chọn trùng     |

---

## 5. Health & Body Domain

### 5.1. `health_profiles`

| Column                     | Type         | Constraints                        | Description                                 |
| -------------------------- | ------------ | ---------------------------------- | ------------------------------------------- |
| `id`                       | BIGINT       | PK, IDENTITY                       | Health profile                              |
| `user_id`                  | BIGINT       | FK → `users(id)`, NOT NULL, UNIQUE | Quan hệ 1:1                                 |
| `date_of_birth`            | DATE         | NOT NULL                           | Backend suy ra age tại thời điểm tính       |
| `gender`                   | VARCHAR(20)  | NOT NULL                           | Gender enum                                 |
| `calculation_sex`          | VARCHAR(20)  | NOT NULL, DEFAULT `UNSPECIFIED`    | Input riêng cho BMR; không suy ra từ gender |
| `height_cm`                | NUMERIC(5,2) | NOT NULL, CHECK > 0                | Chiều cao chuẩn hóa                         |
| `current_weight_kg`        | NUMERIC(6,2) | NOT NULL, CHECK > 0                | Cân nặng authoritative hiện tại             |
| `activity_level`           | VARCHAR(20)  | NOT NULL                           | Activity level                              |
| `fitness_goal`             | VARCHAR(30)  | NOT NULL                           | Mục tiêu                                    |
| `training_experience`      | VARCHAR(30)  | NOT NULL                           | Kinh nghiệm tập luyện                       |
| `bmi`                      | NUMERIC(6,2) | NOT NULL, CHECK > 0                | Backend tính                                |
| `bmr_kcal`                 | NUMERIC(8,2) | NULLABLE, CHECK > 0                | Mifflin-St Jeor khi đủ dữ liệu/rule         |
| `tdee_kcal`                | NUMERIC(8,2) | NULLABLE, CHECK > 0                | BMR × activity factor khi tính được         |
| `calculation_version`      | VARCHAR(30)  | NOT NULL                           | Phiên bản rule tính                         |
| `calculated_at`            | TIMESTAMPTZ  | NOT NULL                           | Thời điểm tính gần nhất                     |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL                           | Audit timestamp                             |

Không cho client ghi trực tiếp `bmi`, `bmr_kcal`, `tdee_kcal`. Cập nhật chiều
cao, cân nặng profile, activity hoặc goal phải recalculation trong cùng
transaction. Khi `calculation_sex=UNSPECIFIED` hoặc age dưới 18, chỉ BMI được
tính khi đủ dữ liệu; BMR/TDEE/target để null và API trả
`calculationStatus=INCOMPLETE` với reason `CALCULATION_SEX_REQUIRED` hoặc
`UNSUPPORTED_AGE`. Backend không được suy ra `calculation_sex` từ `gender`.
Sau onboarding, `current_weight_kg` không có endpoint cập nhật độc lập: chỉ
WeightLog mới nhất theo `(logged_date, updated_at)` được đồng bộ vào profile và
kích hoạt tính lại BMI/BMR/TDEE. WeightLog cũ hơn chỉ sửa lịch sử/trend.

### 5.2. `nutrition_targets`

| Column                     | Type         | Constraints                          | Description               |
| -------------------------- | ------------ | ------------------------------------ | ------------------------- |
| `id`                       | BIGINT       | PK, IDENTITY                         | Target hiện tại           |
| `user_id`                  | BIGINT       | FK → `users(id)`, NOT NULL, UNIQUE   | Một target hiện hành/user |
| `health_profile_id`        | BIGINT       | FK → `health_profiles(id)`, NOT NULL | Profile nguồn             |
| `calories_kcal`            | NUMERIC(8,2) | NOT NULL, CHECK > 0                  | Calories target           |
| `protein_g`                | NUMERIC(7,2) | NOT NULL, CHECK ≥ 0                  | Protein target            |
| `carbs_g`                  | NUMERIC(7,2) | NOT NULL, CHECK ≥ 0                  | Carb target               |
| `fat_g`                    | NUMERIC(7,2) | NOT NULL, CHECK ≥ 0                  | Fat target                |
| `calculation_version`      | VARCHAR(30)  | NOT NULL                             | Phiên bản rule            |
| `effective_from`           | TIMESTAMPTZ  | NOT NULL                             | Hiệu lực                  |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL                             | Audit timestamp           |

Target không tự đổi khi user chỉ thêm `weight_log`; thay đổi do AI chỉ xảy ra
sau APPLY proposal và Backend validation.

### 5.3. `weight_logs`

| Column                     | Type         | Constraints                | Description             |
| -------------------------- | ------------ | -------------------------- | ----------------------- |
| `id`                       | BIGINT       | PK, IDENTITY               | Bản ghi cân nặng        |
| `user_id`                  | BIGINT       | FK → `users(id)`, NOT NULL | Owner                   |
| `logged_date`              | DATE         | NOT NULL                   | Ngày theo timezone user |
| `weight_kg`                | NUMERIC(6,2) | NOT NULL, CHECK > 0        | Cân nặng chuẩn hóa      |
| `note`                     | VARCHAR(500) | NULLABLE                   | Ghi chú                 |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL                   | Audit timestamp         |

`UNIQUE (user_id, logged_date)` bảo đảm một bản ghi chính mỗi ngày; nhập lại là
update. Trend 7–30 ngày được tính từ bảng này, không lưu như nguồn sự thật riêng.

---

## 6. Workout Domain

### 6.1. Master data

#### `muscle_groups`

| Column                     | Type         | Constraints            | Description     |
| -------------------------- | ------------ | ---------------------- | --------------- |
| `id`                       | BIGINT       | PK, IDENTITY           | Nhóm cơ         |
| `code`                     | VARCHAR(50)  | NOT NULL, UNIQUE       | Mã ổn định      |
| `name`                     | VARCHAR(100) | NOT NULL               | Tên hiển thị    |
| `description`              | TEXT         | NULLABLE               | Mô tả           |
| `is_active`                | BOOLEAN      | NOT NULL, DEFAULT true | Trạng thái dùng |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL               | Audit timestamp |

#### `equipment`

| Column                     | Type         | Constraints            | Description                      |
| -------------------------- | ------------ | ---------------------- | -------------------------------- |
| `id`                       | BIGINT       | PK, IDENTITY           | Thiết bị                         |
| `code`                     | VARCHAR(50)  | NOT NULL, UNIQUE       | BODYWEIGHT, DUMBBELL, BARBELL... |
| `name`                     | VARCHAR(100) | NOT NULL               | Tên hiển thị                     |
| `description`              | TEXT         | NULLABLE               | Mô tả                            |
| `is_active`                | BOOLEAN      | NOT NULL, DEFAULT true | Trạng thái dùng                  |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL               | Audit timestamp                  |

#### `exercises`

| Column                     | Type         | Constraints                | Description                                                                      |
| -------------------------- | ------------ | -------------------------- | -------------------------------------------------------------------------------- |
| `id`                       | BIGINT       | PK, IDENTITY               | Exercise                                                                         |
| `name`                     | VARCHAR(180) | NOT NULL                   | Tên bài tập tiếng Anh chuẩn quốc tế (vd: Barbell Bench Press, Romanian Deadlift) |
| `search_name`              | VARCHAR(180) | NOT NULL                   | Tên chuẩn hóa không dấu phục vụ tìm kiếm song ngữ (EN + VI)                      |
| `slug`                     | VARCHAR(200) | NOT NULL, UNIQUE           | Khóa URL/tìm kiếm                                                                |
| `difficulty`               | VARCHAR(20)  | NOT NULL                   | Difficulty enum                                                                  |
| `description`              | TEXT         | NOT NULL                   | Mô tả                                                                            |
| `instruction_steps`        | JSONB        | NOT NULL, DEFAULT `[]`     | Danh sách bước                                                                   |
| `common_mistakes`          | JSONB        | NOT NULL, DEFAULT `[]`     | Lỗi thường gặp                                                                   |
| `safety_notes`             | JSONB        | NOT NULL, DEFAULT `[]`     | Lưu ý an toàn                                                                    |
| `visibility`               | VARCHAR(20)  | NOT NULL, DEFAULT `PUBLIC` | PUBLIC/HIDDEN                                                                    |
| `created_by`               | BIGINT       | FK → `users(id)`, NULLABLE | Admin tạo/sửa gần nhất nếu cần                                                   |
| `deleted_at`               | TIMESTAMPTZ  | NULLABLE                   | Soft delete                                                                      |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL                   | Audit timestamp                                                                  |

#### `exercise_muscle_groups`

| Column            | Type        | Constraints                                   | Description                |
| ----------------- | ----------- | --------------------------------------------- | -------------------------- |
| `exercise_id`     | BIGINT      | FK → `exercises(id)`, NOT NULL                | Exercise                   |
| `muscle_group_id` | BIGINT      | FK → `muscle_groups(id)`, NOT NULL            | Nhóm cơ                    |
| `role`            | VARCHAR(10) | NOT NULL                                      | `PRIMARY` hoặc `SECONDARY` |
|                   |             | PK (`exercise_id`, `muscle_group_id`, `role`) | Mapping duy nhất           |

#### `exercise_equipment`

| Column         | Type    | Constraints                        | Description           |
| -------------- | ------- | ---------------------------------- | --------------------- |
| `exercise_id`  | BIGINT  | FK → `exercises(id)`, NOT NULL     | Exercise              |
| `equipment_id` | BIGINT  | FK → `equipment(id)`, NOT NULL     | Thiết bị yêu cầu      |
| `is_required`  | BOOLEAN | NOT NULL, DEFAULT true             | Bắt buộc hay tùy chọn |
|                |         | PK (`exercise_id`, `equipment_id`) | Mapping duy nhất      |

Exercise `HIDDEN` không được thêm vào program mới nhưng mọi FK/log cũ vẫn hợp
lệ.

#### `favorite_exercises`

| Column        | Type        | Constraints                    | Description                 |
| ------------- | ----------- | ------------------------------ | --------------------------- |
| `user_id`     | BIGINT      | FK → `users(id)`, NOT NULL     | Owner favorite              |
| `exercise_id` | BIGINT      | FK → `exercises(id)`, NOT NULL | Exercise được lưu           |
| `created_at`  | TIMESTAMPTZ | NOT NULL                       | Thời điểm add               |
|               |             | PK (`user_id`, `exercise_id`)  | Add idempotent, không trùng |

List favorite luôn áp visibility policy của Exercise và không làm lộ item hidden.

#### `dataset_import_batches`

| Column                       | Type         | Constraints  | Description                                 |
| ---------------------------- | ------------ | ------------ | ------------------------------------------- |
| `id`                         | BIGINT       | PK, IDENTITY | Một lần chạy importer                       |
| `dataset_type`               | VARCHAR(30)  | NOT NULL     | Loại master dataset, hiện có `EXERCISE`     |
| `dataset_version`            | VARCHAR(100) | NOT NULL     | Version processed export                    |
| `source_checksum`            | VARCHAR(64)  | NOT NULL     | SHA-256 của toàn bộ export                  |
| `status`                     | VARCHAR(20)  | NOT NULL     | `RUNNING`, `SUCCEEDED` hoặc `FAILED`        |
| `total_records`              | INTEGER      | NOT NULL     | Tổng số record đầu vào                      |
| `inserted_records`           | INTEGER      | NOT NULL     | Số record được tạo mới                      |
| `skipped_records`            | INTEGER      | NOT NULL     | Số import key đã tồn tại và không bị ghi đè |
| `started_at`, `completed_at` | TIMESTAMPTZ  |              | Thời gian chạy batch                        |
| `error_summary`              | TEXT         | NULLABLE     | Tóm tắt lỗi đã redaction nếu có             |

#### `exercise_import_registry`

| Column                         | Type         | Constraints                                 | Description                        |
| ------------------------------ | ------------ | ------------------------------------------- | ---------------------------------- |
| `source`, `source_external_id` | VARCHAR      | PK ghép                                     | Import key ổn định từ nguồn đã pin |
| `exercise_id`                  | BIGINT       | FK → `exercises(id)`, NOT NULL              | Master Exercise authoritative      |
| `source_version`               | VARCHAR(100) | NOT NULL                                    | Commit/release nguồn               |
| `record_checksum`              | VARCHAR(64)  | NOT NULL                                    | SHA-256 processed record           |
| `last_import_batch_id`         | BIGINT       | FK → `dataset_import_batches(id)`, NOT NULL | Batch gần nhất tạo registry entry  |
| `imported_at`, `updated_at`    | TIMESTAMPTZ  | NOT NULL                                    | Audit timestamp                    |

Importer M4-02 dùng policy insert-only theo `(source, source_external_id)`: chạy lại
cùng dataset không tạo duplicate và không âm thầm ghi đè master data mà Admin có thể
đã chỉnh sửa. Thay đổi từ source phải đi qua workflow review riêng trước khi update.

### 6.2. Workout plan

#### `workout_programs`

| Column                     | Type         | Constraints                | Description                      |
| -------------------------- | ------------ | -------------------------- | -------------------------------- |
| `id`                       | BIGINT       | PK, IDENTITY               | Chương trình                     |
| `user_id`                  | BIGINT       | FK → `users(id)`, NOT NULL | Owner                            |
| `name`                     | VARCHAR(160) | NOT NULL                   | Tên chương trình                 |
| `program_type`             | VARCHAR(30)  | NOT NULL                   | PPL/UPPER_LOWER/FULL_BODY/CUSTOM |
| `description`              | TEXT         | NULLABLE                   | Mô tả                            |
| `status`                   | VARCHAR(20)  | NOT NULL, DEFAULT `ACTIVE` | ACTIVE/INACTIVE/ARCHIVED         |
| `deleted_at`               | TIMESTAMPTZ  | NULLABLE                   | Soft delete                      |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL                   | Audit timestamp                  |

Unique partial index trên `user_id WHERE status = 'ACTIVE' AND deleted_at IS
NULL` bảo đảm tối đa một active program/user.

#### `workout_days`

| Column                     | Type         | Constraints                           | Description      |
| -------------------------- | ------------ | ------------------------------------- | ---------------- |
| `id`                       | BIGINT       | PK, IDENTITY                          | Ngày/buổi mẫu    |
| `workout_program_id`       | BIGINT       | FK → `workout_programs(id)`, NOT NULL | Program          |
| `day_number`               | SMALLINT     | NOT NULL, CHECK > 0                   | Thứ tự ngày/buổi |
| `name`                     | VARCHAR(120) | NOT NULL                              | Tên buổi         |
| `note`                     | TEXT         | NULLABLE                              | Ghi chú          |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL                              | Audit timestamp  |

`UNIQUE (workout_program_id, day_number)`.

ID của `workout_days` và `workout_exercises` phải ổn định qua update program.
Backend áp dụng diff theo ID thay vì xóa rồi tạo lại. Không được xóa một
`workout_day` đang được schedule `PLANNED`/session active tham chiếu; user phải
hủy hoặc hoàn tất lịch trước. Khi xóa day sau đó, schedule terminal được phép
set FK nullable về null nhưng bắt buộc giữ snapshot.

#### `workout_exercises`

| Column                     | Type        | Constraints                       | Description             |
| -------------------------- | ----------- | --------------------------------- | ----------------------- |
| `id`                       | BIGINT      | PK, IDENTITY                      | Bài trong program day   |
| `workout_day_id`           | BIGINT      | FK → `workout_days(id)`, NOT NULL | Ngày/buổi               |
| `exercise_id`              | BIGINT      | FK → `exercises(id)`, NOT NULL    | Exercise                |
| `sort_order`               | SMALLINT    | NOT NULL, CHECK > 0               | Thứ tự                  |
| `target_sets`              | SMALLINT    | NOT NULL, CHECK > 0               | Sets dự kiến            |
| `target_reps_min`          | SMALLINT    | NULLABLE, CHECK > 0               | Reps thấp               |
| `target_reps_max`          | SMALLINT    | NULLABLE, CHECK > 0               | Reps cao                |
| `target_duration_seconds`  | INTEGER     | NULLABLE, CHECK > 0               | Cho bài theo thời lượng |
| `rest_seconds`             | INTEGER     | NOT NULL, CHECK ≥ 0               | Nghỉ giữa set           |
| `note`                     | TEXT        | NULLABLE                          | Ghi chú                 |
| `created_at`, `updated_at` | TIMESTAMPTZ | NOT NULL                          | Audit timestamp         |

`UNIQUE (workout_day_id, sort_order)`; `target_reps_min <=
target_reps_max` khi cả hai có giá trị.

#### `workout_schedules`

| Column                     | Type         | Constraints                           | Description          |
| -------------------------- | ------------ | ------------------------------------- | -------------------- |
| `id`                       | BIGINT       | PK, IDENTITY                          | Lịch tập             |
| `user_id`                  | BIGINT       | FK → `users(id)`, NOT NULL            | Owner trực tiếp      |
| `workout_program_id`       | BIGINT       | FK → `workout_programs(id)`, NULLABLE | Program nguồn        |
| `workout_day_id`           | BIGINT       | FK → `workout_days(id)`, NULLABLE     | Buổi nguồn           |
| `scheduled_date`           | DATE         | NOT NULL                              | Ngày tập             |
| `scheduled_time`           | TIME         | NULLABLE                              | Giờ dự kiến          |
| `title`                    | VARCHAR(160) | NOT NULL                              | Snapshot tên buổi    |
| `status`                   | VARCHAR(20)  | NOT NULL, DEFAULT `PLANNED`           | Schedule state       |
| `cancel_reason`            | VARCHAR(500) | NULLABLE                              | Lý do hủy            |
| `completed_at`             | TIMESTAMPTZ  | NULLABLE                              | Thời điểm hoàn thành |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL                              | Audit timestamp      |

Không unique tuyệt đối theo ngày vì user có thể có nhiều buổi/ngày. Index theo
`(user_id, scheduled_date, status)` phục vụ lịch/dashboard.

### 6.3. Workout execution và history

#### `workout_sessions`

| Column                     | Type        | Constraints                            | Description                     |
| -------------------------- | ----------- | -------------------------------------- | ------------------------------- |
| `id`                       | BIGINT      | PK, IDENTITY                           | Session lifecycle               |
| `user_id`                  | BIGINT      | FK → `users(id)`, NOT NULL             | Owner trực tiếp                 |
| `workout_schedule_id`      | BIGINT      | FK → `workout_schedules(id)`, NOT NULL | Lịch nguồn                      |
| `status`                   | VARCHAR(20) | NOT NULL, DEFAULT `IN_PROGRESS`        | Session được tạo tại lệnh Start |
| `started_at`               | TIMESTAMPTZ | NOT NULL                               | Start                           |
| `paused_at`                | TIMESTAMPTZ | NULLABLE                               | Pause gần nhất                  |
| `finished_at`              | TIMESTAMPTZ | NULLABLE                               | Finish                          |
| `discarded_at`             | TIMESTAMPTZ | NULLABLE                               | Discard/cancel                  |
| `total_paused_seconds`     | INTEGER     | NOT NULL, DEFAULT 0, CHECK ≥ 0         | Tổng pause                      |
| `created_at`, `updated_at` | TIMESTAMPTZ | NOT NULL                               | Audit timestamp                 |

Unique partial index trên `user_id` với trạng thái `IN_PROGRESS`, `PAUSED` bảo
đảm một user chỉ có một session active trên toàn hệ thống. `workout_schedule_id`
cũng unique để một lịch không bị start lại. Transition phải dùng row
lock/optimistic version để tránh Start/Finish đồng thời.

#### `workout_logs`

| Column                | Type          | Constraints                                   | Description              |
| --------------------- | ------------- | --------------------------------------------- | ------------------------ |
| `id`                  | BIGINT        | PK, IDENTITY                                  | Kết quả buổi tập         |
| `user_id`             | BIGINT        | FK → `users(id)`, NOT NULL                    | Owner                    |
| `workout_session_id`  | BIGINT        | FK → `workout_sessions(id)`, NOT NULL, UNIQUE | Một log/session hoàn tất |
| `workout_schedule_id` | BIGINT        | FK → `workout_schedules(id)`, NOT NULL        | Phục vụ history/query    |
| `title_snapshot`      | VARCHAR(160)  | NOT NULL                                      | Tên buổi tại lúc tập     |
| `started_at`          | TIMESTAMPTZ   | NOT NULL                                      | Bắt đầu                  |
| `completed_at`        | TIMESTAMPTZ   | NOT NULL                                      | Hoàn thành               |
| `duration_seconds`    | INTEGER       | NOT NULL, CHECK ≥ 0                           | Thời lượng thực          |
| `total_volume_kg`     | NUMERIC(12,2) | NOT NULL, DEFAULT 0, CHECK ≥ 0                | Backend tính             |
| `note`                | TEXT          | NULLABLE                                      | Ghi chú                  |
| `created_at`          | TIMESTAMPTZ   | NOT NULL                                      | Audit timestamp          |

#### `workout_exercise_logs`

| Column                   | Type          | Constraints                       | Description            |
| ------------------------ | ------------- | --------------------------------- | ---------------------- |
| `id`                     | BIGINT        | PK, IDENTITY                      | Kết quả theo exercise  |
| `workout_log_id`         | BIGINT        | FK → `workout_logs(id)`, NOT NULL | Log cha                |
| `exercise_id`            | BIGINT        | FK → `exercises(id)`, NOT NULL    | Master data tham chiếu |
| `exercise_name_snapshot` | VARCHAR(180)  | NOT NULL                          | Tên tại thời điểm tập  |
| `sort_order`             | SMALLINT      | NOT NULL, CHECK > 0               | Thứ tự                 |
| `duration_seconds`       | INTEGER       | NULLABLE, CHECK ≥ 0               | Thời lượng nếu có      |
| `exercise_volume_kg`     | NUMERIC(12,2) | NOT NULL, DEFAULT 0, CHECK ≥ 0    | Tổng set volume        |
| `completed`              | BOOLEAN       | NOT NULL, DEFAULT false           | Hoàn thành bài         |
| `created_at`             | TIMESTAMPTZ   | NOT NULL                          | Audit timestamp        |

#### `workout_set_logs`

| Column                    | Type         | Constraints                                | Description         |
| ------------------------- | ------------ | ------------------------------------------ | ------------------- |
| `id`                      | BIGINT       | PK, IDENTITY                               | Set thực tế         |
| `workout_exercise_log_id` | BIGINT       | FK → `workout_exercise_logs(id)`, NOT NULL | Exercise log        |
| `set_number`              | SMALLINT     | NOT NULL, CHECK > 0                        | Số thứ tự set       |
| `reps`                    | SMALLINT     | NULLABLE, CHECK ≥ 0                        | Reps thực tế        |
| `weight_kg`               | NUMERIC(7,2) | NULLABLE, CHECK ≥ 0                        | Khối lượng thực tế  |
| `duration_seconds`        | INTEGER      | NULLABLE, CHECK ≥ 0                        | Set theo thời lượng |
| `rpe`                     | NUMERIC(3,1) | NULLABLE, CHECK BETWEEN 0 AND 10           | RPE nếu user nhập   |
| `completed`               | BOOLEAN      | NOT NULL, DEFAULT true                     | Set hoàn tất        |
| `created_at`              | TIMESTAMPTZ  | NOT NULL                                   | Audit timestamp     |

`UNIQUE (workout_exercise_log_id, set_number)`. `set_volume = reps ×
weight_kg`. Session discarded/cancelled không tạo `workout_logs` và không tạo
PR.

#### `personal_records`

| Column                     | Type          | Constraints                       | Description                            |
| -------------------------- | ------------- | --------------------------------- | -------------------------------------- |
| `id`                       | BIGINT        | PK, IDENTITY                      | PR read model                          |
| `user_id`                  | BIGINT        | FK → `users(id)`, NOT NULL        | Owner                                  |
| `exercise_id`              | BIGINT        | FK → `exercises(id)`, NOT NULL    | Exercise                               |
| `record_type`              | VARCHAR(20)   | NOT NULL                          | `MAX_WEIGHT`, `MAX_REPS`, `MAX_VOLUME` |
| `value`                    | NUMERIC(12,2) | NOT NULL, CHECK ≥ 0               | Giá trị kỷ lục                         |
| `achieved_at`              | TIMESTAMPTZ   | NOT NULL                          | Thời điểm đạt                          |
| `workout_log_id`           | BIGINT        | FK → `workout_logs(id)`, NOT NULL | Log chứng minh                         |
| `created_at`, `updated_at` | TIMESTAMPTZ   | NOT NULL                          | Audit timestamp                        |

`UNIQUE (user_id, exercise_id, record_type)`. Đây là read model được cập nhật
atomically khi Finish Session; nguồn chứng minh vẫn là completed workout log.

Finish session phải atomically: validate set log → tạo `workout_log` và các
log con → tính volume/PR → set session/schedule `COMPLETED`.

---

## 7. Nutrition Domain

### 7.1. `foods`

| Column                     | Type         | Constraints                | Description                                     |
| -------------------------- | ------------ | -------------------------- | ----------------------------------------------- |
| `id`                       | BIGINT       | PK, IDENTITY               | Food                                            |
| `name`                     | VARCHAR(180) | NOT NULL                   | Tên món Việt                                    |
| `search_name`              | VARCHAR(180) | NOT NULL                   | Tên đã normalize cố định để tìm kiếm            |
| `slug`                     | VARCHAR(200) | NOT NULL, UNIQUE           | Khóa URL/tìm kiếm                               |
| `category`                 | VARCHAR(100) | NOT NULL                   | Nhóm món                                        |
| `serving_amount`           | NUMERIC(8,2) | NOT NULL, CHECK > 0        | Lượng của một serving                           |
| `serving_unit`             | VARCHAR(30)  | NOT NULL                   | g, tô, chén, phần, quả, ly, miếng...            |
| `grams_per_serving`        | NUMERIC(8,2) | NULLABLE, CHECK > 0        | Quy đổi gram có kiểm chứng; null nếu không biết |
| `calories_per_serving`     | NUMERIC(8,2) | NOT NULL, CHECK ≥ 0        | kcal                                            |
| `protein_g_per_serving`    | NUMERIC(7,2) | NOT NULL, CHECK ≥ 0        | Protein                                         |
| `carbs_g_per_serving`      | NUMERIC(7,2) | NOT NULL, CHECK ≥ 0        | Carbohydrate                                    |
| `fat_g_per_serving`        | NUMERIC(7,2) | NOT NULL, CHECK ≥ 0        | Fat                                             |
| `data_source`              | VARCHAR(255) | NULLABLE                   | Nguồn dữ liệu                                   |
| `source_note`              | TEXT         | NULLABLE                   | Ghi chú/độ chính xác                            |
| `is_estimated`             | BOOLEAN      | NOT NULL, DEFAULT true     | Hiển thị là tham khảo                           |
| `visibility`               | VARCHAR(20)  | NOT NULL, DEFAULT `PUBLIC` | PUBLIC/HIDDEN                                   |
| `deleted_at`               | TIMESTAMPTZ  | NULLABLE                   | Soft delete                                     |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL                   | Audit timestamp                                 |

Food hidden không xuất hiện trong tìm kiếm/thêm mới nhưng entry lịch sử vẫn giữ
snapshot.

### 7.1A. `favorite_foods`

| Column       | Type        | Constraints                | Description                 |
| ------------ | ----------- | -------------------------- | --------------------------- |
| `user_id`    | BIGINT      | FK → `users(id)`, NOT NULL | Owner favorite              |
| `food_id`    | BIGINT      | FK → `foods(id)`, NOT NULL | Food được lưu               |
| `created_at` | TIMESTAMPTZ | NOT NULL                   | Thời điểm add               |
|              |             | PK (`user_id`, `food_id`)  | Add idempotent, không trùng |

List favorite chỉ trả Food `PUBLIC`/active; hide Food không thay đổi Meal Entry snapshot.

### 7.2. `meal_plans`

| Column                      | Type        | Constraints                | Description                    |
| --------------------------- | ----------- | -------------------------- | ------------------------------ |
| `id`                        | BIGINT      | PK, IDENTITY               | Kế hoạch ăn ngày               |
| `user_id`                   | BIGINT      | FK → `users(id)`, NOT NULL | Owner                          |
| `plan_date`                 | DATE        | NOT NULL                   | Ngày theo timezone user        |
| `nutrition_target_snapshot` | JSONB       | NOT NULL                   | Calories/macro target của ngày |
| `created_at`, `updated_at`  | TIMESTAMPTZ | NOT NULL                   | Audit timestamp                |

`UNIQUE (user_id, plan_date)` bảo đảm một meal plan/user/ngày.
`GET` chỉ dựng response: nếu chưa có plan thì trả target hiện tại với
`targetSource=CURRENT` và không insert. Plan cùng
`nutrition_target_snapshot` chỉ được tạo ở mutation đầu tiên trong ngày; snapshot
sau đó bất biến (`targetSource=SNAPSHOT`).

### 7.3. `meals`

| Column                     | Type         | Constraints                     | Description                  |
| -------------------------- | ------------ | ------------------------------- | ---------------------------- |
| `id`                       | BIGINT       | PK, IDENTITY                    | Bữa ăn                       |
| `meal_plan_id`             | BIGINT       | FK → `meal_plans(id)`, NOT NULL | Plan cha                     |
| `meal_type`                | VARCHAR(20)  | NOT NULL                        | BREAKFAST/LUNCH/DINNER/SNACK |
| `name`                     | VARCHAR(120) | NULLABLE                        | Nhãn tùy chọn                |
| `sort_order`               | SMALLINT     | NOT NULL, DEFAULT 1, CHECK > 0  | Cho phép nhiều snack         |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL                        | Audit timestamp              |

`UNIQUE (meal_plan_id, meal_type, sort_order)`.

### 7.4. `meal_entries`

| Column                     | Type         | Constraints                | Description                        |
| -------------------------- | ------------ | -------------------------- | ---------------------------------- |
| `id`                       | BIGINT       | PK, IDENTITY               | Món trong bữa                      |
| `meal_id`                  | BIGINT       | FK → `meals(id)`, NOT NULL | Bữa cha                            |
| `food_id`                  | BIGINT       | FK → `foods(id)`, NOT NULL | Food nguồn                         |
| `serving_multiplier`       | NUMERIC(7,3) | NOT NULL, CHECK > 0        | 0.5, 1, 1.5, 2...                  |
| `input_amount`             | NUMERIC(8,2) | NULLABLE, CHECK > 0        | Lượng user nhập nếu nhập theo gram |
| `input_unit`               | VARCHAR(10)  | NULLABLE                   | Chỉ `GRAM` trong P0                |
| `food_name_snapshot`       | VARCHAR(180) | NOT NULL                   | Tên lúc thêm                       |
| `serving_amount_snapshot`  | NUMERIC(8,2) | NOT NULL, CHECK > 0        | Serving gốc                        |
| `serving_unit_snapshot`    | VARCHAR(30)  | NOT NULL                   | Đơn vị gốc                         |
| `calories_snapshot`        | NUMERIC(8,2) | NOT NULL, CHECK ≥ 0        | Tổng kcal sau multiplier           |
| `protein_g_snapshot`       | NUMERIC(7,2) | NOT NULL, CHECK ≥ 0        | Tổng protein                       |
| `carbs_g_snapshot`         | NUMERIC(7,2) | NOT NULL, CHECK ≥ 0        | Tổng carbs                         |
| `fat_g_snapshot`           | NUMERIC(7,2) | NOT NULL, CHECK ≥ 0        | Tổng fat                           |
| `note`                     | VARCHAR(500) | NULLABLE                   | Ghi chú                            |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL                   | Audit timestamp                    |

`input_amount` và `input_unit` phải cùng null hoặc cùng có giá trị. Nhập gram chỉ
hợp lệ khi Food có `grams_per_serving`; Backend quy đổi ra multiplier rồi lưu cả
input gốc lẫn snapshot. Các snapshot được Backend tính lại khi đổi multiplier.
Daily total/remaining là
aggregate từ entry snapshot so với target snapshot/current target theo contract
API; không tin giá trị total từ client.

### 7.5. Meal history và template

Meal history đọc trực tiếp `meal_plans` theo ngày. Template là P0 theo
`FT-MP-009`; endpoint/payload canonical nằm tại mục Meal template trong API
Specification.

#### `meal_templates`

| Column                     | Type         | Constraints                     | Description                   |
| -------------------------- | ------------ | ------------------------------- | ----------------------------- |
| `id`                       | BIGINT       | PK, IDENTITY                    | Template của user             |
| `user_id`                  | BIGINT       | FK → `users(id)`, NOT NULL      | Owner                         |
| `name`                     | VARCHAR(160) | NOT NULL                        | Tên template                  |
| `description`              | TEXT         | NULLABLE                        | Mô tả                         |
| `source_meal_plan_id`      | BIGINT       | FK → `meal_plans(id)`, NULLABLE | Plan nguồn nếu lưu từ history |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL                        | Audit timestamp               |

#### `meal_template_items`

| Column                    | Type         | Constraints                         | Description      |
| ------------------------- | ------------ | ----------------------------------- | ---------------- |
| `id`                      | BIGINT       | PK, IDENTITY                        | Item template    |
| `meal_template_id`        | BIGINT       | FK → `meal_templates(id)`, NOT NULL | Template cha     |
| `food_id`                 | BIGINT       | FK → `foods(id)`, NOT NULL          | Food nguồn       |
| `meal_type`               | VARCHAR(20)  | NOT NULL                            | Bữa đích         |
| `serving_multiplier`      | NUMERIC(7,3) | NOT NULL, CHECK > 0                 | Serving lưu lại  |
| `food_name_snapshot`      | VARCHAR(180) | NOT NULL                            | Tên tại lúc lưu  |
| `serving_amount_snapshot` | NUMERIC(8,2) | NOT NULL, CHECK > 0                 | Serving gốc      |
| `serving_unit_snapshot`   | VARCHAR(30)  | NOT NULL                            | Đơn vị gốc       |
| `sort_order`              | SMALLINT     | NOT NULL, CHECK > 0                 | Thứ tự trong bữa |
| `created_at`              | TIMESTAMPTZ  | NOT NULL                            | Audit timestamp  |

Khi copy template, Backend phải preview/validate ownership, ngày đích, Food còn
active và serving hợp lệ. Food hidden phải được báo là item bị chặn/bỏ theo kết
quả validation; không âm thầm thay món và không sửa meal plan nguồn.

---

## 8. AI Coach Domain

### 8.1. Consent và conversation

#### `ai_consent_settings`

| Column            | Type        | Constraints                        | Description              |
| ----------------- | ----------- | ---------------------------------- | ------------------------ |
| `id`              | BIGINT      | PK, IDENTITY                       | Consent hiện tại         |
| `user_id`         | BIGINT      | FK → `users(id)`, NOT NULL, UNIQUE | Một setting/user         |
| `mode`            | VARCHAR(20) | NOT NULL, DEFAULT `DISABLED`       | ENABLED/DISABLED         |
| `consent_version` | VARCHAR(30) | NOT NULL                           | Version nội dung consent |
| `accepted_at`     | TIMESTAMPTZ | NULLABLE                           | Bắt buộc khi ENABLED     |
| `updated_at`      | TIMESTAMPTZ | NOT NULL                           | Lần đổi gần nhất         |
| `created_at`      | TIMESTAMPTZ | NOT NULL                           | Audit timestamp          |

#### `ai_consent_histories`

| Column            | Type        | Constraints                | Description                |
| ----------------- | ----------- | -------------------------- | -------------------------- |
| `id`              | BIGINT      | PK, IDENTITY               | Lịch sử consent            |
| `user_id`         | BIGINT      | FK → `users(id)`, NOT NULL | Owner                      |
| `previous_mode`   | VARCHAR(20) | NULLABLE                   | Mode cũ                    |
| `new_mode`        | VARCHAR(20) | NOT NULL                   | Mode mới                   |
| `consent_version` | VARCHAR(30) | NOT NULL                   | Version đã hiển thị        |
| `source`          | VARCHAR(50) | NOT NULL                   | ONBOARDING/SETTINGS/API... |
| `changed_at`      | TIMESTAMPTZ | NOT NULL                   | Thời điểm đổi              |
| `revoked_at`      | TIMESTAMPTZ | NULLABLE                   | Thời điểm revoke nếu có    |

Setting và history phải ghi cùng transaction. Consent được kiểm tra trước khi
Context Builder đọc dữ liệu cá nhân.

#### `ai_conversations`

| Column                     | Type         | Constraints                | Description                                   |
| -------------------------- | ------------ | -------------------------- | --------------------------------------------- |
| `id`                       | BIGINT       | PK, IDENTITY               | Cuộc hội thoại                                |
| `user_id`                  | BIGINT       | FK → `users(id)`, NOT NULL | Owner                                         |
| `title`                    | VARCHAR(200) | NULLABLE                   | Tên hiển thị                                  |
| `mode`                     | VARCHAR(30)  | NOT NULL                   | GENERAL_KNOWLEDGE/PERSONALIZED                |
| `status`                   | VARCHAR(20)  | NOT NULL, DEFAULT `ACTIVE` | Chỉ `ACTIVE` trong P0; `ARCHIVED` dành cho P1 |
| `last_message_at`          | TIMESTAMPTZ  | NULLABLE                   | Sắp xếp history                               |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL                   | Audit timestamp                               |

#### `ai_messages`

| Column            | Type        | Constraints                           | Description                                          |
| ----------------- | ----------- | ------------------------------------- | ---------------------------------------------------- |
| `id`              | BIGINT      | PK, IDENTITY                          | Message                                              |
| `conversation_id` | BIGINT      | FK → `ai_conversations(id)`, NOT NULL | Conversation                                         |
| `role`            | VARCHAR(20) | NOT NULL                              | USER/ASSISTANT trong P0; không persist system prompt |
| `effective_mode`  | VARCHAR(30) | NOT NULL                              | Mode thực tế của request tại thời điểm message       |
| `content`         | TEXT        | NOT NULL                              | Nội dung đã qua giới hạn kích thước                  |
| `safety_level`    | VARCHAR(20) | NULLABLE                              | Kết quả safety cho response                          |
| `ai_request_id`   | BIGINT      | FK → `ai_requests(id)`, NULLABLE      | Request tạo assistant message                        |
| `created_at`      | TIMESTAMPTZ | NOT NULL                              | Thứ tự hội thoại                                     |

#### `ai_conversation_summaries`

| Column               | Type        | Constraints                           | Description                 |
| -------------------- | ----------- | ------------------------------------- | --------------------------- |
| `id`                 | BIGINT      | PK, IDENTITY                          | Summary version             |
| `conversation_id`    | BIGINT      | FK → `ai_conversations(id)`, NOT NULL | Conversation                |
| `summary`            | TEXT        | NOT NULL                              | Tóm tắt, không chứa secret  |
| `through_message_id` | BIGINT      | FK → `ai_messages(id)`, NOT NULL      | Đã tóm tắt đến message      |
| `summary_version`    | VARCHAR(30) | NOT NULL                              | Phiên bản thuật toán/prompt |
| `created_at`         | TIMESTAMPTZ | NOT NULL                              | Thời điểm tạo               |

Chỉ gửi recent messages + summary theo context budget, không gửi raw history
không cần thiết.

### 8.2. AI request, context và validation

#### `ai_context_snapshots`

| Column            | Type         | Constraints                | Description                                 |
| ----------------- | ------------ | -------------------------- | ------------------------------------------- |
| `id`              | BIGINT       | PK, IDENTITY               | Snapshot metadata                           |
| `user_id`         | BIGINT       | FK → `users(id)`, NOT NULL | Owner                                       |
| `context_type`    | VARCHAR(30)  | NOT NULL                   | CHAT/DAILY/...                              |
| `context_version` | VARCHAR(30)  | NOT NULL                   | Version builder/schema                      |
| `data_hash`       | VARCHAR(128) | NOT NULL                   | Hash để trace/deduplicate                   |
| `context_data`    | JSONB        | NULLABLE                   | Chỉ whitelist/minimized context nếu cần lưu |
| `generated_at`    | TIMESTAMPTZ  | NOT NULL                   | Thời điểm dựng context                      |
| `expires_at`      | TIMESTAMPTZ  | NULLABLE                   | Retention ngắn nếu lưu payload              |

Không lưu password, token, API key, dữ liệu user khác hoặc raw history dư thừa.
Có thể chỉ lưu metadata/hash thay cho `context_data` trong production.

#### `ai_requests`

| Column                          | Type         | Constraints                               | Description                       |
| ------------------------------- | ------------ | ----------------------------------------- | --------------------------------- |
| `id`                            | BIGINT       | PK, IDENTITY                              | Provider call trace               |
| `user_id`                       | BIGINT       | FK → `users(id)`, NULLABLE                | User liên quan                    |
| `conversation_id`               | BIGINT       | FK → `ai_conversations(id)`, NULLABLE     | Chat liên quan                    |
| `context_snapshot_id`           | BIGINT       | FK → `ai_context_snapshots(id)`, NULLABLE | Context dùng                      |
| `request_type`                  | VARCHAR(30)  | NOT NULL                                  | Context type                      |
| `provider`                      | VARCHAR(50)  | NOT NULL                                  | Provider adapter                  |
| `model`                         | VARCHAR(100) | NOT NULL                                  | Model đã gọi                      |
| `prompt_version`                | VARCHAR(30)  | NOT NULL                                  | Prompt version                    |
| `status`                        | VARCHAR(20)  | NOT NULL                                  | STARTED/SUCCEEDED/FAILED/FALLBACK |
| `latency_ms`                    | INTEGER      | NULLABLE, CHECK ≥ 0                       | Provider latency                  |
| `input_tokens`, `output_tokens` | INTEGER      | NULLABLE, CHECK ≥ 0                       | Usage metadata                    |
| `error_code`                    | VARCHAR(80)  | NULLABLE                                  | Mã lỗi đã sanitize                |
| `correlation_id`                | VARCHAR(100) | NOT NULL                                  | Trace xuyên service               |
| `created_at`                    | TIMESTAMPTZ  | NOT NULL                                  | Bắt đầu request                   |
| `completed_at`                  | TIMESTAMPTZ  | NULLABLE                                  | Kết thúc request                  |

Không lưu credential, full prompt hoặc raw personal context vào bảng telemetry.

#### `ai_validation_logs`

| Column            | Type        | Constraints                      | Description            |
| ----------------- | ----------- | -------------------------------- | ---------------------- |
| `id`              | BIGINT      | PK, IDENTITY                     | Validation result      |
| `ai_request_id`   | BIGINT      | FK → `ai_requests(id)`, NOT NULL | Request                |
| `validation_type` | VARCHAR(20) | NOT NULL                         | SCHEMA/BUSINESS/SAFETY |
| `passed`          | BOOLEAN     | NOT NULL                         | Kết quả                |
| `result_code`     | VARCHAR(80) | NOT NULL                         | Mã lý do               |
| `details`         | JSONB       | NULLABLE                         | Chi tiết đã lọc PII    |
| `created_at`      | TIMESTAMPTZ | NOT NULL                         | Thời điểm validate     |

### 8.3. Recommendation

#### `ai_recommendation_generations`

| Column            | Type         | Constraints                      | Description                         |
| ----------------- | ------------ | -------------------------------- | ----------------------------------- |
| `id`              | BIGINT       | PK, IDENTITY                     | Một lần generate theo lệnh explicit |
| `user_id`         | BIGINT       | FK → `users(id)`, NOT NULL       | Owner                               |
| `target_date`     | DATE         | NOT NULL                         | Ngày theo profile timezone          |
| `generation_no`   | SMALLINT     | NOT NULL, CHECK > 0              | Lần generate trong ngày             |
| `status`          | VARCHAR(20)  | NOT NULL                         | STARTED/SUCCEEDED/FAILED            |
| `idempotency_key` | VARCHAR(100) | NOT NULL                         | Chống double-submit                 |
| `ai_request_id`   | BIGINT       | FK → `ai_requests(id)`, NULLABLE | Provider trace                      |
| `created_at`      | TIMESTAMPTZ  | NOT NULL                         | Bắt đầu                             |
| `completed_at`    | TIMESTAMPTZ  | NULLABLE                         | Kết thúc                            |

`UNIQUE (user_id, target_date, generation_no)` và `UNIQUE (user_id,
idempotency_key)`. Backend lock theo user/ngày khi cấp `generation_no`, giới hạn
số lần theo contract và có thể retry một generation FAILED mà không tạo item
trùng.

#### `ai_recommendations`

| Column                       | Type         | Constraints                                        | Description                         |
| ---------------------------- | ------------ | -------------------------------------------------- | ----------------------------------- |
| `id`                         | BIGINT       | PK, IDENTITY                                       | Recommendation                      |
| `user_id`                    | BIGINT       | FK → `users(id)`, NOT NULL                         | Owner                               |
| `generation_id`              | BIGINT       | FK → `ai_recommendation_generations(id)`, NOT NULL | Batch sinh item                     |
| `slot_number`                | SMALLINT     | NOT NULL, CHECK BETWEEN 1 AND 3                    | Vị trí ổn định trong batch          |
| `ai_request_id`              | BIGINT       | FK → `ai_requests(id)`, NULLABLE                   | Request sinh đề xuất                |
| `recommendation_date`        | DATE         | NOT NULL                                           | Ngày recommendation                 |
| `type`                       | VARCHAR(20)  | NOT NULL                                           | NUTRITION/WORKOUT/...               |
| `title`                      | VARCHAR(200) | NOT NULL                                           | Tiêu đề                             |
| `content`                    | TEXT         | NOT NULL                                           | Nội dung diễn giải                  |
| `reason`                     | TEXT         | NOT NULL                                           | Lý do/signal                        |
| `priority`                   | VARCHAR(10)  | NOT NULL                                           | LOW/MEDIUM/HIGH                     |
| `status`                     | VARCHAR(20)  | NOT NULL, DEFAULT `PENDING`                        | State machine                       |
| `source_metrics`             | JSONB        | NOT NULL, DEFAULT `{}`                             | Metric/signal snapshot              |
| `safety_level`               | VARCHAR(20)  | NOT NULL, CHECK IN (`NORMAL`,`CAUTION`)            | Chỉ persist output an toàn          |
| `allowed_action`             | VARCHAR(60)  | NOT NULL, DEFAULT `NONE`                           | Whitelist action                    |
| `action_payload`             | JSONB        | NULLABLE                                           | Proposal payload đã validate schema |
| `expires_at`                 | TIMESTAMPTZ  | NOT NULL                                           | Hết hiệu lực                        |
| `applied_at`, `dismissed_at` | TIMESTAMPTZ  | NULLABLE                                           | Quyết định user                     |
| `version`                    | BIGINT       | NOT NULL, DEFAULT 0                                | Optimistic locking/idempotency      |
| `created_at`, `updated_at`   | TIMESTAMPTZ  | NOT NULL                                           | Audit timestamp                     |

`UNIQUE (generation_id, slot_number)`. Check constraint bảo đảm terminal
timestamp phù hợp trạng thái. Output `BLOCKED` chỉ ghi validation/request log,
không persist thành recommendation. Action payload không được chứa SQL,
endpoint command, token/API key hoặc field ngoài schema whitelist. Với action
tạo lịch/meal, `targetDate` phải nằm trong cửa sổ contract và mọi ID phải thuộc
candidate shortlist Backend đã gửi. Preference chỉ được chứa key/value whitelist.
Toàn bộ 1–3 item trong generation phải validate trước khi ghi atomically.

#### `ai_recommendation_logs`

| Column              | Type         | Constraints                             | Description               |
| ------------------- | ------------ | --------------------------------------- | ------------------------- |
| `id`                | BIGINT       | PK, IDENTITY                            | Quyết định/attempt        |
| `recommendation_id` | BIGINT       | FK → `ai_recommendations(id)`, NOT NULL | Recommendation            |
| `user_id`           | BIGINT       | FK → `users(id)`, NOT NULL              | Actor/owner               |
| `action`            | VARCHAR(20)  | NOT NULL                                | APPLY/DISMISS/EXPIRE      |
| `idempotency_key`   | VARCHAR(100) | NULLABLE                                | Chống apply trùng         |
| `feedback`          | TEXT         | NULLABLE                                | Feedback tùy chọn         |
| `result`            | VARCHAR(20)  | NOT NULL                                | SUCCEEDED/REJECTED/FAILED |
| `result_code`       | VARCHAR(80)  | NULLABLE                                | Lý do                     |
| `target_type`       | VARCHAR(60)  | NULLABLE                                | Domain được mutation      |
| `target_id`         | BIGINT       | NULLABLE                                | ID record tạo/sửa         |
| `created_at`        | TIMESTAMPTZ  | NOT NULL                                | Thời điểm xử lý           |

Unique partial index trên `(recommendation_id, idempotency_key)` khi key không
null. APPLY phải lock recommendation, kiểm tra ownership + `PENDING` + expiry,
validate lại current business data, mutation qua domain owner, ghi log/audit và
chuyển `APPLIED` trong một transaction. DISMISS không mutation domain data.

### 8.4. Rule, prompt và weekly review

| Table             | Cột chính                                                                                                                              | Ghi chú                                                                                                   |
| ----------------- | -------------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------- |
| `ai_rules`        | `id`, `code`, `signal_type`, `condition_json`, `action_hint`, `priority`, `is_active`, `version`, timestamps                           | Runtime rule/signal là P0 và có thể seed bằng Flyway; Admin CRUD rule là P1. Rule Engine quyết định WHAT. |
| `prompt_versions` | `id`, `code`, `version`, `template_hash`, `metadata_json`, `is_active`, `created_by`, timestamps                                       | Không lưu secret; một active version/code.                                                                |
| `weekly_reviews`  | `id`, `user_id`, `week_start`, `week_end`, `aggregated_metrics`, `summary`, `insights`, `recommendations`, `ai_request_id`, timestamps | P1; unique (`user_id`, `week_start`).                                                                     |

---

## 9. Media, Notification và Admin/Audit

### 9.1. `media_objects`

| Column                     | Type         | Constraints                    | Description                                         |
| -------------------------- | ------------ | ------------------------------ | --------------------------------------------------- |
| `id`                       | BIGINT       | PK, IDENTITY                   | Media metadata                                      |
| `owner_type`               | VARCHAR(30)  | NOT NULL                       | EXERCISE/FOOD/USER_PROFILE                          |
| `owner_id`                 | BIGINT       | NOT NULL                       | ID owner polymorphic                                |
| `media_type`               | VARCHAR(20)  | NOT NULL                       | IMAGE/VIDEO/GIF                                     |
| `role`                     | VARCHAR(30)  | NOT NULL                       | P0: THUMBNAIL/PRIMARY_VIDEO/GALLERY; AVATAR dành P1 |
| `sort_order`               | SMALLINT     | NOT NULL, DEFAULT 1, CHECK > 0 | Thứ tự theo owner/role                              |
| `object_key`               | VARCHAR(500) | NOT NULL, UNIQUE               | Generated key, không dùng filename làm quyền        |
| `original_file_name`       | VARCHAR(255) | NOT NULL                       | Tên đã sanitize                                     |
| `mime_type`                | VARCHAR(100) | NOT NULL                       | MIME thực tế đã verify                              |
| `file_size_bytes`          | BIGINT       | NOT NULL, CHECK > 0            | Kích thước                                          |
| `visibility`               | VARCHAR(20)  | NOT NULL                       | PUBLIC/PRIVATE                                      |
| `status`                   | VARCHAR(30)  | NOT NULL                       | PENDING_UPLOAD/READY/FAILED/ORPHANED/DELETED        |
| `upload_expires_at`        | TIMESTAMPTZ  | NULLABLE                       | TTL presigned upload                                |
| `uploaded_by`              | BIGINT       | FK → `users(id)`, NOT NULL     | Actor                                               |
| `verified_at`              | TIMESTAMPTZ  | NULLABLE                       | Object/MIME đã verify                               |
| `deleted_at`               | TIMESTAMPTZ  | NULLABLE                       | Gỡ/xóa có kiểm soát                                 |
| `created_at`, `updated_at` | TIMESTAMPTZ  | NOT NULL                       | Audit timestamp                                     |

Do owner polymorphic không tạo được FK chuẩn, service phải validate owner tồn
tại và đúng loại trong transaction. Index `(owner_type, owner_id, status)`.
`UNIQUE (owner_type, owner_id, role, sort_order)` bảo vệ layout media ổn định.
Presigned access URL chỉ cấp sau access-policy check và có TTL ngắn. Orphan job
không xóa object còn được lịch sử tham chiếu.

### 9.2. Notification — P0 local/in-app

#### `notifications`

`id`, `user_id` FK, `type`, `title`, `content`, `status`
(`SCHEDULED/SENT/READ/FAILED/CANCELLED`), `scheduled_at`, `sent_at`, `read_at`,
`source_type`, `source_id`, `deleted_at`, `created_at`, `updated_at`.

#### `notification_preferences`

`id`, `user_id` FK UNIQUE, `workout_enabled`, `meal_enabled`,
`weight_enabled`, `recommendation_enabled`, `weekly_review_enabled`,
`quiet_hours_start`, `quiet_hours_end`, `timezone`, timestamps.

Notification không phải source of truth và lỗi gửi không rollback transaction
Health/Workout/Nutrition. Không tạo notification AI cá nhân hóa khi consent
không cho phép. Push/automation bên ngoài ứng dụng là P2.

### 9.3. `audit_logs`

| Column           | Type         | Constraints                | Description              |
| ---------------- | ------------ | -------------------------- | ------------------------ |
| `id`             | BIGINT       | PK, IDENTITY               | Audit event              |
| `actor_id`       | BIGINT       | FK → `users(id)`, NULLABLE | Null cho system job      |
| `actor_role`     | VARCHAR(20)  | NULLABLE                   | Role snapshot            |
| `action`         | VARCHAR(80)  | NOT NULL                   | Hành động                |
| `target_type`    | VARCHAR(80)  | NOT NULL                   | Loại resource            |
| `target_id`      | BIGINT       | NULLABLE                   | Resource ID              |
| `result`         | VARCHAR(20)  | NOT NULL                   | SUCCEEDED/DENIED/FAILED  |
| `change_summary` | JSONB        | NULLABLE                   | Field thay đổi đã redact |
| `correlation_id` | VARCHAR(100) | NOT NULL                   | Trace request            |
| `ip_address`     | INET         | NULLABLE                   | IP actor                 |
| `user_agent`     | VARCHAR(255) | NULLABLE                   | Client metadata          |
| `created_at`     | TIMESTAMPTZ  | NOT NULL                   | Event time               |

Audit tối thiểu cho mutation Admin, thay đổi consent, security-sensitive
account action và Apply recommendation. Không lưu password, token, OTP, API
key, raw AI context hoặc dữ liệu cá nhân dư thừa.

### 9.4. `import_jobs` — P1

`id`, `created_by` FK, `import_type`, `source_media_id`, `status`
(`UPLOADED/PREVIEWED/VALIDATED/COMMITTED/FAILED`), `preview_summary JSONB`,
`validation_errors JSONB`, `total_rows`, `valid_rows`, `invalid_rows`,
`committed_at`, `created_at`, `updated_at`. Commit import Exercise/Food phải chạy
trong transaction và rollback khi thất bại.

---

## 10. Constraint và lifecycle bắt buộc

### 10.1. State machines

```text
Account: PENDING --OTP verify--> ACTIVE

WorkoutSchedule:
PLANNED ──► COMPLETED | MISSED | CANCELLED

WorkoutSession:
IN_PROGRESS ──► PAUSED ──► IN_PROGRESS
          └──────────────► COMPLETED
IN_PROGRESS | PAUSED ────► DISCARDED

AiRecommendation:
PENDING ──► APPLIED | DISMISSED | EXPIRED

MediaObject:
PENDING_UPLOAD ──► READY | FAILED
PENDING_UPLOAD quá TTL ──► ORPHANED
READY/FAILED/ORPHANED ──► DELETED
```

Database `CHECK` bảo vệ tập giá trị và hình dạng terminal state; domain service
bảo vệ transition hợp lệ. `MISSED` được materialize idempotent bởi job hoặc lazy
trước read sau khi qua cuối ngày + grace period theo profile timezone. Không
đánh `MISSED` khi schedule có session active. Recommendation expiry cũng có thể
scheduled/lazy nhưng phải cùng một rule authoritative.

### 10.2. Invariant quan trọng

| Invariant                                              | Cơ chế                                                       |
| ------------------------------------------------------ | ------------------------------------------------------------ |
| Email duy nhất không phân biệt hoa thường              | Unique expression index `lower(email)`                       |
| Một HealthProfile/User                                 | `UNIQUE health_profiles(user_id)`                            |
| Một NutritionTarget hiện hành/User                     | `UNIQUE nutrition_targets(user_id)`                          |
| Một WeightLog/User/Ngày                                | `UNIQUE (user_id, logged_date)`                              |
| Tối đa một active WorkoutProgram/User                  | Unique partial index                                         |
| Tối đa một active Session/User và một session/Schedule | Unique indexes                                               |
| Một WorkoutLog/Session                                 | `UNIQUE workout_logs(workout_session_id)`                    |
| Một MealPlan/User/Ngày                                 | `UNIQUE (user_id, plan_date)`                                |
| Một ConsentSetting/User                                | `UNIQUE ai_consent_settings(user_id)`                        |
| Apply idempotent                                       | State/version lock + unique idempotency key                  |
| Một PR/User/Exercise/Loại                              | `UNIQUE personal_records(user_id, exercise_id, record_type)` |
| Một slot/Recommendation generation                     | `UNIQUE (generation_id, slot_number)`                        |
| Giá trị weight/height/serving dương                    | CHECK constraints                                            |

Cross-owner invariant như `schedule.user_id = program.user_id` hoặc
`nutrition_target.user_id = health_profile.user_id` không thể bảo vệ đầy đủ
bằng FK đơn; service phải validate và integration test. Có thể dùng composite FK
khi migration triển khai nếu không làm mô hình JPA phức tạp không cần thiết.

---

## 11. Database indexes

### 11.1. Unique/partial indexes

```sql
CREATE UNIQUE INDEX uq_users_email_ci ON users (lower(email));
CREATE UNIQUE INDEX uq_users_provider_subject
  ON users (auth_provider, provider_subject)
  WHERE provider_subject IS NOT NULL;

CREATE UNIQUE INDEX uq_workout_programs_one_active
  ON workout_programs (user_id)
  WHERE status = 'ACTIVE' AND deleted_at IS NULL;

CREATE UNIQUE INDEX uq_workout_sessions_one_active
  ON workout_sessions (user_id)
  WHERE status IN ('IN_PROGRESS', 'PAUSED');

CREATE UNIQUE INDEX uq_workout_sessions_schedule
  ON workout_sessions (workout_schedule_id);

-- favorite_exercises và favorite_foods dùng composite PK để bảo đảm idempotency.

CREATE UNIQUE INDEX uq_recommendation_idempotency
  ON ai_recommendation_logs (recommendation_id, idempotency_key)
  WHERE idempotency_key IS NOT NULL;
```

Các unique constraint mô tả trong từng bảng (`weight_logs`, `meal_plans`,
`workout_logs`...) được tạo trực tiếp trong Flyway migration.

### 11.2. Ownership, filter và time-range indexes

```sql
CREATE INDEX idx_refresh_tokens_user_status
  ON refresh_tokens (user_id, status, expires_at);
CREATE INDEX idx_otp_destination_purpose
  ON otp_codes (destination, purpose, created_at DESC);
CREATE INDEX idx_security_rate_limit_subject
  ON security_rate_limit_events (scope, subject_key_hash, created_at DESC);

CREATE INDEX idx_weight_logs_user_date
  ON weight_logs (user_id, logged_date DESC);

CREATE INDEX idx_exercises_visibility_difficulty
  ON exercises (visibility, difficulty);
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE INDEX idx_exercises_search_name_trgm
  ON exercises USING gin (search_name gin_trgm_ops);
CREATE INDEX idx_exercise_muscles_group_exercise
  ON exercise_muscle_groups (muscle_group_id, exercise_id);
CREATE INDEX idx_exercise_equipment_equipment_exercise
  ON exercise_equipment (equipment_id, exercise_id);

CREATE INDEX idx_notifications_user_status_created
  ON notifications (user_id, status, created_at DESC)
  WHERE deleted_at IS NULL;
CREATE INDEX idx_notifications_scheduled
  ON notifications (status, scheduled_at)
  WHERE status = 'SCHEDULED' AND deleted_at IS NULL;

CREATE INDEX idx_workout_schedules_user_date_status
  ON workout_schedules (user_id, scheduled_date, status);
CREATE INDEX idx_workout_logs_user_completed
  ON workout_logs (user_id, completed_at DESC);
CREATE INDEX idx_workout_exercise_logs_exercise
  ON workout_exercise_logs (exercise_id, created_at DESC);
CREATE INDEX idx_personal_records_user_exercise
  ON personal_records (user_id, exercise_id, record_type);

CREATE INDEX idx_foods_visibility_category
  ON foods (visibility, category);
CREATE INDEX idx_foods_search_name_trgm
  ON foods USING gin (search_name gin_trgm_ops);
CREATE INDEX idx_meal_plans_user_date
  ON meal_plans (user_id, plan_date DESC);
CREATE INDEX idx_meal_entries_meal
  ON meal_entries (meal_id);

CREATE INDEX idx_ai_conversations_user_recent
  ON ai_conversations (user_id, last_message_at DESC);
CREATE INDEX idx_ai_messages_conversation_time
  ON ai_messages (conversation_id, created_at);
CREATE INDEX idx_ai_recommendations_user_day_status
  ON ai_recommendations (user_id, recommendation_date DESC, status);
CREATE INDEX idx_ai_generations_user_day
  ON ai_recommendation_generations (user_id, target_date DESC, generation_no);
CREATE INDEX idx_ai_recommendations_pending_expiry
  ON ai_recommendations (expires_at)
  WHERE status = 'PENDING';
CREATE INDEX idx_ai_requests_user_time
  ON ai_requests (user_id, created_at DESC);

CREATE INDEX idx_media_owner_status
  ON media_objects (owner_type, owner_id, status);
CREATE INDEX idx_audit_actor_time
  ON audit_logs (actor_id, created_at DESC);
CREATE INDEX idx_audit_target_time
  ON audit_logs (target_type, target_id, created_at DESC);
```

`exercises.search_name` và `foods.search_name` được Backend sinh bằng một thuật
toán normalize cố định
(lowercase, trim, bỏ dấu) và backfill trong migration; không dùng expression
index trực tiếp trên `unaccent()` vì volatility của extension. Chỉ thêm GIN cho
JSONB khi có query thực tế trên nội dung JSON.
Mọi list lớn (Exercise, Food, Workout Log, Weight Log, Conversation, Audit) phải
phân trang.

---

## 12. Transaction boundaries và concurrency

| Use case                      | Transaction boundary                                                                                                                                                                  |
| ----------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Verify register OTP           | Consume OTP → activate account → tạo/cấp session metadata                                                                                                                             |
| Update Health Profile         | Validate input → update profile → tính BMI/BMR/TDEE → upsert NutritionTarget                                                                                                          |
| Add WeightLog                 | Upsert (`user_id`, `logged_date`) → nếu là log mới nhất thì sync current weight và tính lại BMI/BMR/TDEE; không tự đổi NutritionTarget                                                |
| Finish Workout Session        | Lock session/schedule → validate logs → persist snapshots/set logs → calculate volume/PR → mark completed                                                                             |
| Update MealEntry              | Validate owner/Food → calculate nutrition snapshots → save; totals được aggregate lại                                                                                                 |
| Change AI Consent             | Update current setting → append consent history                                                                                                                                       |
| Generate Daily Recommendation | Tạo/lock generation ngắn → gọi provider ngoài transaction → validate batch → expire PENDING batch cũ cùng ngày + persist 1–3 items + mark SUCCEEDED atomically; FAILED không tạo item |
| Apply Recommendation          | Lock/version check → ownership/state/expiry/action validation → domain mutation → recommendation log/audit → APPLIED                                                                  |
| Dismiss Recommendation        | Lock/version check → log feedback → DISMISSED; không mutation domain                                                                                                                  |

Lời gọi AI provider và object storage là external side effect, không nằm trong
distributed transaction với PostgreSQL. Backend phải lưu trạng thái có thể
retry/fallback (`ai_requests`, `media_objects`) và không giữ database transaction
mở trong lúc chờ provider lâu.

---

## 13. Calculation và snapshot rules

### Health

```text
BMI = weightKg / (heightM * heightM)
BMR (male)   = 10*weightKg + 6.25*heightCm - 5*age + 5
BMR (female) = 10*weightKg + 6.25*heightCm - 5*age - 161
TDEE = BMR * activityFactor
```

Backend lưu kết quả cùng `calculation_version`; công thức/rule thay đổi không
được âm thầm viết lại lịch sử. Tuổi là số năm tròn tại ngày tính theo profile
timezone. Mọi kết quả authoritative dùng decimal và round `HALF_UP` tới hai chữ
số sau dấu phẩy; golden tests khóa input/output cho `health-v1`.

Rule `health-v1` dùng offset calories theo goal `-400/0/+400/+300` lần lượt cho
`LOSE_WEIGHT/MAINTAIN_WEIGHT/GAIN_WEIGHT/GAIN_MUSCLE`; protein factor
`2.0/1.4/1.6/2.0 g/kg` theo cùng thứ tự và fat ratio `25%`. Không tạo/upsert
`nutrition_targets` nếu calories dưới `1200`, carb âm hoặc kết quả không hữu
hạn/dương. Lưu tối đa hai chữ số thập phân; rounding hiển thị thuộc Mobile.

### Workout

```text
setVolume      = reps * weightKg
exerciseVolume = sum(setVolume)
workoutVolume  = sum(exerciseVolume)
completionRate = completedEligible / scheduledEligible
```

`scheduledEligible` chỉ gồm schedule có ngày đến hạn trong khoảng báo cáo,
không gồm `CANCELLED` và không gồm ngày hiện tại khi còn session active hoặc
chưa qua cutoff + grace period. `completedEligible` là phần trong mẫu số có
status `COMPLETED`; 0/0 trả `null` kèm counts, không trả 0%. Sau cutoff không
cho cancel để né mẫu số. Metric/PR chỉ dùng log từ session `COMPLETED`.

Seed `rules-v1` phải cố định code, threshold, priority và tie-break theo SRS;
Rule Engine chọn tối đa ba signal khác loại theo `priority DESC, code ASC`.

### Nutrition

```text
entryMetric = foodMetricPerServing * servingMultiplier
dailyMetric = sum(entryMetricSnapshot)
remaining   = target - dailyMetric
```

Snapshot entry gồm tên món, serving và bốn metric calories/protein/carbs/fat.
Không cập nhật lịch sử khi Admin sửa `foods`. Dữ liệu có `is_estimated = true`
phải được API/UI trình bày là tham khảo.

---

## 14. Security, privacy và logging

- Password, refresh token và OTP chỉ lưu hash; không log plaintext.
- Query private resource luôn filter ownership ở Backend, kể cả khi ID hợp lệ.
- AI consent được kiểm tra trước khi đọc/build personal context.
- `ai_context_snapshots.context_data`, `source_metrics`, audit change summary và
  validation details phải qua whitelist/redaction và có retention hữu hạn.
- Không lưu AI provider credential, API key, access token, full system prompt
  hoặc SQL/endpoint command trong action payload.
- Presigned URL không được lưu như durable credential; chỉ lưu `object_key`.
- Audit denial/mutation nhạy cảm bằng `correlation_id`; không biến audit thành
  kho sao chép raw PII.
- Môi trường đồ án tốt nghiệp chỉ dùng dữ liệu synthetic/demo. Runbook phải reset/purge
  database và object storage trước khi bàn giao hoặc trong vòng 30 ngày sau khi
  kết thúc chấm. Legal retention, self-service deletion và backup expiry phải
  được khóa bằng ADR trước khi dùng dữ liệu thật/production.

---

## 15. Flyway migration và seed data

Thứ tự migration đề xuất:

```text
V1__identity_and_profile.sql
V2__health_and_body.sql
V3__workout_master_and_program.sql
V4__workout_execution.sql
V5__nutrition.sql
V6__ai_consent_and_conversation.sql
V7__ai_recommendation_and_audit.sql
V8__media.sql
V9__indexes_and_constraints.sql
V10__seed_reference_data.sql
```

Nguyên tắc:

- Seed P0 gồm ít nhất 40 Exercise bao phủ 6 nhóm cơ và 6 nhóm equipment, cùng ít
  nhất 80 Food Việt Nam bao phủ 4 meal type và 8 category. Mọi record có field
  bắt buộc/source-note; record dùng trong demo có media hợp lệ, tối thiểu 20
  Exercise và 20 Food có media. Seed phải idempotent bằng code/slug ổn định.
- Không seed password/token/OTP/provider secret thật.
- Migration đã chạy không được sửa nội dung; tạo migration mới cho thay đổi.
- CI chạy migration trên PostgreSQL sạch và chạy integration test constraint,
  ownership, state transition, snapshot và transaction rollback.
- DDL cụ thể phải giữ đúng tên/constraint trong tài liệu này; nếu implementation
  cần đổi, cập nhật `DATABASE.md` và migration trong cùng change.

---

## 16. Traceability

| Database domain    | Phân hệ  | Yêu cầu/luồng chính                                                                                                  |
| ------------------ | -------- | -------------------------------------------------------------------------------------------------------------------- |
| Identity & Profile | PH1, PH2 | USER Mobile và ADMIN Web session tách audience; Register + OTP, Login/Refresh/Logout, Profile, Preference, Equipment |
| Health & Body      | PH3      | Health Profile recalculation, Weight Tracking, target review                                                         |
| Workout            | PH4      | Exercise Library, Builder, Schedule, Session lifecycle, Log/PR                                                       |
| Nutrition          | PH5      | Food Database, Meal Plan, serving snapshot, daily summary                                                            |
| Dashboard          | PH6      | Query aggregate; không sở hữu bảng mutation                                                                          |
| AI Coach           | PH7      | Consent, Chat, Context, Daily Recommendation, Apply/Dismiss                                                          |
| Admin & Audit      | PH8      | Exercise/Food P0, audit; import/rule/prompt P1                                                                       |
| Media              | PH9      | Upload init/complete, access policy, orphan cleanup                                                                  |
| Notification       | PH10     | Notification Center/reminder local/in-app P0; push/automation P2                                                     |

Schema này giữ đúng ranh giới kiến trúc cốt lõi của VieGym:

> **Backend calculates. AI interprets and recommends. User decides. Backend executes.**
