# 49 — Đợt 1 (VieGym v2): Dataset Exercise / Equipment / Muscle / Food

> Ngày: 2026-12-15 · Trạng thái: **ĐÃ DUYỆT 2026-12-15** (nhánh `v2/dataset`) · Căn cứ: `specs.md` (SRS v3.3), `VieGym_Dataset.md` v1.0, `AI_Rules.md`
>
> Đây là đợt đầu trong việc chuyển VieGym sang spec v3.3. Cách làm: **sửa dần trên code hiện tại** (không viết lại từ đầu), đợt đầu làm dataset, **bỏ media bài tập không có license**.

---

## 1. Quyết định đã chốt với người dùng (2026-12-15)

| # | Quyết định |
|---|---|
| D1 | Sửa dần trên code cũ, làm trên nhánh mới `v2/dataset`. Giữ auth, tính chỉ số sức khỏe, AI pipeline đang chạy được. |
| D2 | Bỏ media Gym Visual (ảnh/GIF 180×180): NOTICE chỉ cấp quyền cho repo gốc. Bài tập hiển thị bằng minh họa nhóm cơ của VieGym. |
| D3 | Đợt 1 = dataset. Giao diện và các tính năng mới làm ở các đợt sau. |
| D5 | Nguồn món ăn = **kết hợp** (Q1-c): món đo sẵn của Viện Dinh dưỡng (viendinhduong.vn) là nguồn chính, ghi attribution + “mục đích học thuật”; USDA FDC (CC0) để kiểm chéo/bổ sung. Ảnh món của nguồn không dùng. |
| D6 | Giữ **nền sáng**; giữ quy tắc cấu trúc của `AI_Rules.md` nhưng thay brand red bằng bộ xanh lá hiện tại; sửa `AI_Rules.md` §7/§64 ở đợt giao diện. |
| D4 | Giữ màu chủ đạo **xanh lá hiện tại** (yêu cầu trực tiếp của người dùng, ưu tiên 1). `AI_Rules.md` §7 ghi màu thương hiệu là đỏ `#F2305A` + nền tối → xung đột, xử lý ở đợt giao diện (xem §10). |

## 2. Khác biệt giữa tài liệu mới và repo hiện tại → cách xử lý

`VieGym_Dataset.md` được viết cho một cấu trúc repo khác. Ánh xạ sang repo này:

| Tài liệu mới nói | Repo hiện tại | Xử lý trong đợt 1 |
|---|---|---|
| PK `BIGINT` identity | Mọi bảng dùng `UUID` | **Giữ UUID**. Đổi PK toàn bộ schema = viết lại, trái D1. |
| `V5__equipment_catalog_seed.sql`, bảng `equipment`, `user_equipment_preferences` | Không có; `exercises.equipment` là 1 cột enum (`NONE, DUMBBELL, BARBELL, MACHINE, CABLE, BAND, OTHER`) | Tạo mới bằng migration `V24+`. Giữ cột cũ ở trạng thái deprecated đến khi API/mobile chuyển xong (đợt 2). |
| `muscle_groups`, `exercise_muscle_groups` | 1 cột `muscle_group` (9 giá trị) | Tạo mới như trên. |
| `docs/spec/specs.md`, `DATABASE.md`, `API_SPEC.md`, `Project_Progress.md` | `specs.md` ở gốc repo; `docs/03-database-design.md`, `docs/05-api-contract.md`, `docs/40-api-detailed-design.md` | Dùng file tương ứng của repo này; cập nhật chúng ở cuối đợt. |
| Nguồn `plataformafitness/exercises-dataset-main` (bị loại) | Repo đang dùng `hasaneyldrm/exercises-dataset` (data **MIT**, media Gym Visual) | Text/metadata được dùng (MIT, giữ attribution). Media: tắt (D2). |
| Food: VN FCT 2007 + USDA + công thức món tự tính | `foods` = 928 món đo sẵn theo phần ăn từ viendinhduong.vn (API công cụ “Giá trị dinh dưỡng món ăn”) | Xem câu hỏi mở Q1. |
| Flyway không chứa bulk seed | V5/V10/V16 đang seed bằng `INSERT` dài | Seed cũ giữ nguyên (không sửa migration đã chạy). Dữ liệu mới đi qua **importer**, không qua Flyway. |

## 3. Ma trận nguồn / giấy phép

| Nguồn | Snapshot local | Giấy phép | Dùng text | Dùng media | Ghi chú |
|---|---|---|---|---|---|
| Free Exercise DB (yuhonas) | `data/external/free-exercise-db/exercises.json` (876 bài) + `LICENSE.md` | Unlicense | ✅ | ❌ (đợt sau mới xét ảnh tĩnh) | Chưa ghi commit SHA → phải pin lại, tính checksum |
| hasaneyldrm/exercises-dataset | `exercises-dataset-main/` (1.324 bài, có `instruction_steps` đa ngữ) | MIT (data) | ✅ (giữ attribution MIT) | ❌ Gym Visual | Bản dịch VI đã có ở `data/exercises-vi/out/` (33 batch) → dùng làm bản nháp, vẫn phải review |
| viendinhduong.vn — món ăn | `data/viendinhduong_mon_an.json` (1.024 món, 19 nhóm, 4 vùng) | **Chưa rõ** (trang công khai của Viện Dinh dưỡng) | ⚠ Q1 | ❌ ảnh món (bản quyền nguồn) | Đang là nguồn của 928 food hiện tại |
| viendinhduong.vn — bảng thành phần thực phẩm | `data/external/food-composition-vn/raw.json` | Chưa rõ | ⚠ Q1 | — | Dùng tính công thức món |
| USDA FoodData Central | chưa tải | CC0 | ✅ | — | Chỉ fill-gap, lưu `fdcId` |

Quy tắc chung: thiếu URL / version / checksum / license / cờ redistribution / cờ media thì pipeline dừng (`VieGym_Dataset.md` §10).

## 4. Mã canonical

### 4.1. Equipment (`equipment.code`) — 20 mã

Giữ 10 mã bắt buộc của spec §5.4: `BODYWEIGHT, DUMBBELL, BARBELL, BENCH, CABLE_MACHINE, MACHINE, RESISTANCE_BAND, KETTLEBELL, PULL_UP_BAR, TREADMILL`.
Bổ sung (có trong 2 nguồn): `ADJUSTABLE_BENCH, EZ_BAR, SMITH_MACHINE, LEG_PRESS, DIP_STATION, MEDICINE_BALL, STABILITY_BALL, FOAM_ROLLER, EXERCISE_BIKE, ROWING_MACHINE`.

Ánh xạ raw → code nằm trong `datasets/exercise/mappings/equipment_mapping.json`. Gặp giá trị chưa có trong mapping thì validator báo lỗi (ví dụ `other`, `weighted`, `assisted`, `sled machine`, `tire`, `hammer`). Những giá trị như vậy phải review rồi map tay hoặc loại khỏi bản publish; **không** tự gom vào `MACHINE`.

Ánh xạ từ enum cũ (phục vụ chuyển dữ liệu): `NONE→BODYWEIGHT, CABLE→CABLE_MACHINE, BAND→RESISTANCE_BAND, OTHER→(review)`.

### 4.2. Muscle group (`muscle_groups.code`) — 20 mã

`CHEST, LATS, UPPER_BACK, LOWER_BACK, TRAPS, FRONT_DELTS, SIDE_DELTS, REAR_DELTS, BICEPS, TRICEPS, FOREARMS, ABS, OBLIQUES, QUADRICEPS, HAMSTRINGS, GLUTES, CALVES, ADDUCTORS, ABDUCTORS, CARDIO`

Mỗi mã có `region` (`CHEST, BACK, SHOULDERS, ARMS, CORE, LEGS, CARDIO`) để lọc nhanh và vẽ body map. Free Exercise DB chỉ ghi chung `shoulders`, nên khi chưa review thì map tạm sang `FRONT_DELTS`. Role chỉ có `PRIMARY` và `SECONDARY`.

### 4.3. Movement pattern (whitelist)

`HORIZONTAL_PUSH, VERTICAL_PUSH, HORIZONTAL_PULL, VERTICAL_PULL, SQUAT, HINGE, LUNGE, CARRY, ROTATION, ANTI_ROTATION, ISOLATION_UPPER, ISOLATION_LOWER, CORE_FLEXION, CARDIO, MOBILITY`

## 5. Thay đổi schema (Flyway, version trống tiếp theo = V24)

| Migration | Nội dung |
|---|---|
| `V24__equipment_and_muscle_catalog.sql` | Bảng `equipment(id uuid, code unique, name_vi, name_en, is_active, sort_order)`, `muscle_groups(id, code unique, name_vi, name_en, region, sort_order)` + seed khoảng 40 dòng lookup (spec cho phép seed lookup nhỏ trong Flyway) |
| `V25__exercise_relations_and_provenance.sql` | `exercise_equipment(exercise_id, equipment_id, required bool, PK đôi)`, `exercise_muscle_groups(exercise_id, muscle_group_id, role, PK đôi)`. Thêm vào `exercises`: `slug unique`, `name_vi`, `description`, `safety_notes`, `movement_pattern`, `visibility` (`PUBLIC/HIDDEN`, đồng bộ với `is_active`), `source`, `source_external_id`, `source_version`, `admin_locked` (admin đã sửa thì import không ghi đè). Thêm `UNIQUE(source, source_external_id)`. Nới CHECK của cột cũ `muscle_group`/`equipment` sang nullable (deprecated). |
| `V26__user_equipment_preferences.sql` | `user_equipment_preferences(user_id, equipment_id, created_at, PK đôi)` + bảng mới tối thiểu `user_preferences(user_id PK, equipment_selected_at, created_at, updated_at)` (repo chưa có bảng này; `equipment_selected_at` để phân biệt “chưa chọn” với “chọn rỗng”) |
| `V27__food_dataset_fields.sql` | Thêm vào `foods`: `slug unique`, `grams_per_serving` (null nếu không có cơ sở), `is_estimated`, `data_source`, `source_note`, `visibility`, `source_external_id`, `admin_locked`. Map `data_quality` sang `is_estimated` (`ESTIMATED/DEMO → true`). |
| `V28__dataset_import_batches.sql` | `dataset_import_batches(id, dataset, version, checksum, started_at, finished_at, inserted, updated, skipped, hidden, report jsonb)` |

Media: các cột `thumbnail_url/media_url/media_type/media_license` vẫn giữ trong schema. Importer đặt `NULL` cho mọi bài có media Gym Visual. Bảng `media_objects` thuộc đợt Admin/Media.

## 6. Pipeline ETL (`datasets/`, Python 3.13, chỉ dùng thư viện chuẩn + pytest)

Cấu trúc theo `VieGym_Dataset.md` §9: `datasets/{manifests,exercise/{raw,mappings,review,processed},nutrition/{…},exports,scripts,tests}`. Raw lớn được đưa vào `.gitignore`; chỉ commit manifest, mapping, script và export.

Exercise: E0 pin + checksum → E1 kiểm tra schema raw → E2 chuẩn hóa text, `slug`, `searchName` (bỏ dấu, gồm cả tên EN lẫn VI) → E3/E4 map equipment, muscle và áp override nhiều thiết bị → E5 match chéo 2 nguồn theo tên chuẩn hóa + bộ equipment + nhóm cơ chính; xung đột thì đưa vào `review/` → E6 gán độ khó, movement pattern → E7 nội dung VI → E8 export deterministic (`viegym_exercises_v1.json`, `viegym_equipment_v1.json`, `viegym_muscle_groups_v1.json`).

Food: F0 pin → F1 chuẩn hóa nutrient → F2 alias → F3/F4 (nếu dùng công thức) → F5 review → F6 `viegym_foods_v1.json`.

Quality gate: đúng `VieGym_Dataset.md` §15, kèm 5 golden fixture về thiết bị (Bench Press = Barbell + Bench; Incline DB Press = Dumbbell + Adjustable Bench; Pull-up cần Pull-up Bar; Cable Fly loại khi user chỉ có Dumbbell + Bench; bài Hidden không xuất hiện trong lựa chọn mới).

## 7. Importer (Spring Boot)

- Chạy bằng profile `dataset-import` (`--viegym.import.file=…`), không public endpoint.
- Đọc export đã validate, kiểm tra lại enum/reference, upsert theo `(source, source_external_id)`. Bản ghi có `admin_locked=true` thì bỏ qua. Bản ghi không còn trong nguồn thì **không xóa**.
- Bài tập cũ (seed V5/V16) không khớp với dataset mới → chuyển `HIDDEN`, lịch sử log và chương trình vẫn tham chiếu được.
- Quan hệ equipment/muscle được cập nhật bằng diff; mỗi lô có transaction riêng; ghi `dataset_import_batches`.
- Test: chạy lần 1 thành công; chạy lại cùng version → 0 bản trùng, 0 thay đổi.

## 8. Mục tiêu số lượng

| Cấp | Exercise | Food |
|---|---|---|
| Golden (đạt trước) | 120 bài review tay: tên EN chuẩn, `nameVi`, mô tả/bước/lỗi/an toàn bằng tiếng Việt | 60–100 món Việt review khẩu phần và macro |
| MVP (cuối đợt) | 300–500 bài qua structural validation | 150–300 món |

## 9. Phân công dự kiến

| Việc | Mức | Song song |
|---|---|---|
| Migration V24–V28 + entity JPA | 2 Sonnet | A |
| Python ETL + validator + pytest (khung, mapping, quality gate) | 2 Sonnet | A |
| Review nội dung VI cho 120 golden (an toàn, lỗi thường gặp) | 3a phiên chính kiểm, Sonnet soạn | sau A |
| Importer idempotent + integration test | 3b Opus (đụng dữ liệu lịch sử/chương trình) | sau A |
| Chạy lệnh, đếm, đối chiếu báo cáo | 1 Haiku | — |
| Tích hợp, kiểm tra cuối, commit (sau khi bạn đồng ý) | 3a phiên chính | — |

## 10. Câu hỏi mở (cần trả lời trước khi code)

- **Q1 — Nguồn món ăn.** Chưa xác minh được quyền tái sử dụng dữ liệu viendinhduong.vn. Theo `VieGym_Dataset.md` §22, nguồn chưa rõ quyền thì phải bỏ. Có 3 hướng: (a) giữ làm nguồn chính, ghi rõ attribution và “dùng cho mục đích học thuật”; (b) chỉ dùng VN FCT + USDA để tự tính khoảng 150 món theo công thức (đúng tài liệu nhưng tốn công, số liệu là ước lượng); (c) kết hợp: món đo sẵn của Viện làm nguồn chính, USDA dùng kiểm chéo/bổ sung.
- **Q2 — Màu.** `AI_Rules.md` quy định đỏ `#F2305A` + dark theme, còn bạn yêu cầu giữ xanh lá hiện tại. Đề xuất: giữ toàn bộ quy tắc cấu trúc của AI_Rules (token, 4 cấp thị giác, 1 accent mỗi màn, nutrition color map, nút 3 cấp) nhưng thay brand red bằng bộ xanh lá hiện tại (`#16A34A` / `#157347`…) và sửa `AI_Rules.md` §7 cho khớp. Còn câu hỏi: dùng nền sáng như hiện tại hay chuyển sang dark theme như AI_Rules?

---

## 11. Bổ sung 2026-12-15: khớp `database.md` v1.3 + `API_specs.md` + `UAT.md`

Quyết định người dùng (2026-12-15):

| # | Quyết định |
|---|---|
| D7 | **Giữ PK UUID** (lệch duy nhất có chủ đích so với `database.md` §3.1 và `API_specs.md` §1.2 “ID là số nguyên”); mọi tên bảng/cột/constraint còn lại theo `database.md`. Ghi lệch này vào đầu `database.md`. |
| D8 | Đợt 1 chỉ khớp **master data**: `equipment`, `muscle_groups`, `exercises`, `exercise_muscle_groups`, `exercise_equipment`, `favorite_exercises`, `dataset_import_batches`, `exercise_import_registry`, `foods`, `favorite_foods`, `user_preferences`, `user_equipment_preferences`. Domain khác khớp ở đợt của nó. |
| D9 | Importer **insert-only** theo `(source, source_external_id)` (`database.md` §6.1). Ngoại lệ một lần: lần chạy đầu **nhận (adopt)** bản ghi seed cũ qua `legacyCode` / mã món để giữ UUID (chương trình tập, log, meal entry không gãy) và ghi registry. Từ lần sau: key đã có trong registry → `skipped`, không ghi đè. |
| D10 | `database.md` ≡ `kientruchatang.md` (trùng từng byte). `API_specs.md` (envelope `{success,message,data}`, phân trang `data.content`, endpoint catalog/favorite) làm ở **đợt 2 (API + UI)** cùng mobile, vì đổi contract sẽ làm app hiện tại hỏng. `UAT.md` (21 bước) là tiêu chí nghiệm thu cuối. |

V24–V28 chưa chạy trên DB nào ngoài Testcontainers (DB dev đang ở V23) → **viết lại trực tiếp**, không chồng migration sửa.

### 11.1. Delta schema đích (master data)

- `equipment`, `muscle_groups`: `code VARCHAR(50)`, `name VARCHAR(100) NOT NULL` (tên tiếng Việt), `description TEXT`, `is_active`, `created_at/updated_at`. Cột mở rộng giữ lại: `name_en`, `sort_order`, `muscle_groups.region`.
- `exercises`: `name VARCHAR(180)` (EN), `search_name VARCHAR(180)` (đổi tên từ `name_search`; EN+VI không dấu, cắt ở ranh giới từ), `slug VARCHAR(200) NOT NULL UNIQUE`, `difficulty VARCHAR(20)`, `description TEXT NOT NULL`, `instruction_steps/common_mistakes/safety_notes JSONB NOT NULL DEFAULT '[]'` (chuyển từ TEXT xuống dòng; CHECK `jsonb_typeof = 'array'`), `visibility VARCHAR(20)`, `created_by UUID FK users NULL`, `deleted_at`. Cột mở rộng giữ: `name_vi`, `movement_pattern`. Cột cũ `code`, `muscle_group`, `equipment`, `is_active`, cột media giữ tạm (deprecated) đến đợt 2; **không** đặt provenance trên `exercises` (chuyển sang registry).
- `exercise_muscle_groups`: PK `(exercise_id, muscle_group_id, role)`. `exercise_equipment.is_required`.
- `favorite_exercises(user_id, exercise_id, created_at, PK đôi)`, `favorite_foods(user_id, food_id, created_at, PK đôi)` — không cascade từ `users` (`database.md` §3.3).
- `dataset_import_batches`: `dataset_type, dataset_version, source_checksum, status, total_records, inserted_records, skipped_records, started_at, completed_at, error_summary` (+ mở rộng `adopted_records`, `hidden_records`).
- `exercise_import_registry(source, source_external_id PK, exercise_id, source_version, record_checksum, last_import_batch_id, imported_at, updated_at)`; mở rộng tương tự `food_import_registry` (database.md chưa có — ghi bổ sung vào tài liệu).
- `foods`: `name VARCHAR(180)`, `search_name`, `slug NOT NULL UNIQUE`, `category VARCHAR(100) NOT NULL` (tên nhóm hiển thị), `serving_amount NUMERIC(8,2) NOT NULL >0`, `serving_unit VARCHAR(30) NOT NULL` (vd. `phần`), `grams_per_serving`, `calories_per_serving`, `protein_g_per_serving`, `carbs_g_per_serving`, `fat_g_per_serving`, `data_source VARCHAR(255)`, `source_note TEXT`, `is_estimated DEFAULT true`, `visibility`, `deleted_at`. Giữ tạm `code`, `category_id`, `region`, `revision`, `image_url` (deprecated).
- `user_preferences`: `id` PK, `user_id UNIQUE`, `disliked_foods/allergies/dietary_constraints JSONB '[]'`, `meal_preferences/training_preferences JSONB '{}'` (CHECK jsonb_typeof), `preferred_training_time TIME`, `equipment_onboarding_completed_at`.

API/DTO hiện tại **không đổi** trong đợt 1: service map từ cột mới sang DTO cũ.
