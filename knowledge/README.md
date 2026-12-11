# VieGym knowledge base (nguồn cho RAG / GraphRAG)

Kho tri thức công khai dùng chung cho mọi user. **Không bao giờ chứa dữ liệu cá nhân** — dữ liệu user vẫn đi qua `AiContextBuilder` như docs/27.

## Cấu trúc

| Thư mục | Nguồn | Mục đề xuất |
|---|---|---|
| `glossary/` | Từ điển thuật ngữ Việt–Anh tự soạn | 1 |
| `app/` | Quy tắc, cách tính, hướng dẫn dùng VieGym (rút từ docs/04, 11, 20…) | 2 |
| `nutrition-vn/` | Khuyến nghị dinh dưỡng Viện Dinh dưỡng / Bộ Y tế | 3 |
| `food-composition-vn/` | Bảng thành phần thực phẩm Việt Nam (nguyên liệu thô) | 4 |
| `training/` | WHO Guidelines on Physical Activity 2020 | 5 |
| `sports-nutrition/` | ISSN Position Stands | 6 |
| `exercise-graph/` | Làm giàu bài tập từ free-exercise-db → cạnh đồ thị | 7 |
| `safety/` | Quy tắc an toàn khớp/đau tự soạn | 8 |
| `resistance-training/` | Thiết kế giáo án tập kháng lực (ACSM, meta-analysis): hiệp/lần/nghỉ, tần suất, khối lượng, chia buổi, tăng tải | 9 |
| `progress-evaluation/` | Đánh giá tiến độ và so sánh giai đoạn: RPE/RIR, deload, chu kỳ hóa, ước tính 1RM, tốc độ đổi cân | 10 |

`nutrition-vn/` được bổ sung phân bố năng lượng giữa các bữa và đơn vị ăn theo tháp dinh dưỡng (phục vụ lên thực đơn). `exercise-graph/app_exercise_map.json` nối toàn bộ 1327 bài tập của app (UUID; 32 bài V5 + 1295 bài V16) với id dataset để dùng đồ thị khi lên giáo án.

Script tạo dữ liệu nằm ở `tools/knowledge/`. Dữ liệu tải từ ngoài (thô) nằm ở `data/external/<tên>/`, không sửa tay.

## Quy ước file văn bản (`.md`)

Mỗi file Markdown mở đầu bằng YAML frontmatter:

```yaml
---
id: training-who-adults-aerobic        # duy nhất toàn kho, kebab-case
title: "Hoạt động thể lực cho người trưởng thành 18–64 tuổi"
source_type: TRAINING_GUIDELINE        # GLOSSARY | APP_RULE | NUTRITION_GUIDELINE | FOOD_COMPOSITION | TRAINING_GUIDELINE | SPORTS_NUTRITION | SAFETY_RULE
source_name: "WHO guidelines on physical activity and sedentary behaviour (2020)"
source_url: "https://..."
license: "CC BY-NC-SA 3.0 IGO"
retrieved_at: 2026-11-30
language: vi
evidence: OFFICIAL                     # OFFICIAL (cơ quan nhà nước/WHO) | PEER_REVIEWED | INTERNAL (tài liệu VieGym) | CURATED (tự soạn)
review_status: DRAFT                   # DRAFT → REVIEWED (người duyệt đổi)
attribution_notice: "..."              # tùy chọn; bắt buộc hiển thị kèm trích dẫn khi giấy phép yêu cầu (vd WHO CC BY-NC-SA)
---
```

- Viết **tiếng Việt**, bằng lời của mình (tóm tắt/diễn giải), giữ con số và ghi nguồn. Không chép nguyên văn đoạn dài của tài liệu có bản quyền; trích ngắn thì đặt trong ngoặc kép.
- Mỗi mục `##` là **một đoạn truy xuất (chunk)**: tự đủ nghĩa khi đọc riêng, 80–400 từ, tiêu đề cụ thể (không "Tổng quan"). Mỗi chunk kết thúc bằng dòng `Nguồn: <tên ngắn>, <mục/trang/bảng>`.
- Không lời khuyên y tế cá nhân (chẩn đoán, kê đơn, liều thuốc). Nội dung về đau/bệnh luôn kèm "dừng bài gây đau và gặp chuyên gia" (BR-AI09).
- Con số phải lấy được từ nguồn; không chắc → bỏ, không đoán.

## Quy ước dữ liệu có cấu trúc (`.json`)

UTF-8, mảng/đối tượng có trường `"$meta": {source_name, source_url, license, retrieved_at}` ở đầu file (với mảng: bọc thành `{"$meta":…, "items":[…]}`).

### Từ vựng chung (enum) — mọi file phải dùng đúng các giá trị này

**joint**: `shoulder`, `elbow`, `wrist`, `neck`, `upper_back`, `lower_back`, `hip`, `knee`, `ankle`

**movement_pattern**: `horizontal_push`, `vertical_push`, `horizontal_pull`, `vertical_pull`, `squat`, `hinge`, `lunge`, `carry`, `core_flexion`, `core_anti_extension`, `core_rotation`, `elbow_flexion`, `elbow_extension`, `shoulder_raise` (nâng ngang/trước vai), `shoulder_shrug`, `calf_raise`, `knee_extension`, `knee_flexion`, `hip_abduction`, `hip_adduction`, `hip_extension_isolation`, `wrist_forearm`, `neck`, `cardio`, `mobility`, `other`

**muscle** (khớp với trường `target`/`muscle_group`/`secondary_muscles` của exercises-dataset-main): `abs`, `pectorals`, `biceps`, `glutes`, `delts`, `triceps`, `upper back`, `lats`, `calves`, `quads`, `forearms`, `cardiovascular system`, `hamstrings`, `spine`, `traps`, `adductors`, `serratus anterior`, `abductors`, `levator scapulae` — muscle phụ ngoài danh sách này giữ nguyên chuỗi gốc.

**equipment**: giữ nguyên chuỗi `equipment` của exercises-dataset-main (`body weight`, `dumbbell`, `cable`, `barbell`, …).

Exercise được tham chiếu bằng `id` 4 chữ số của `exercises-dataset-main/data/exercises.json` (vd `"0025"`).
