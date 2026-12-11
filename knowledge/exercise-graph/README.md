# exercise-graph: làm giàu 1324 bài tập và cạnh đồ thị (nguồn #7)

Dữ liệu có cấu trúc cho GraphRAG, tạo từ `exercises-dataset-main/data/exercises.json` và free-exercise-db (yuhonas, Unlicense, công khai). Không chứa dữ liệu cá nhân. Quy ước chung ở `../README.md`.

## File

| File | Nội dung |
|---|---|
| `exercise_enrichment.json` | 1324 item: `id, name, movement_pattern, pattern_method("rule"), pattern_confidence, mechanic, force, level, category, primary_muscles, secondary_muscles, match{free_db_id, method, score}` |
| `alternatives.json` | Cạnh `{from, to, type, reason}`, type: `ALTERNATIVE_OF`, `EASIER_VARIANT`, `HARDER_VARIANT` |

Nguồn thô: `data/external/free-exercise-db/` (`exercises.json` 876 bài, `LICENSE.md` là Unlicense; không tải ảnh).

## Cách tạo lại

```
python -I tools/knowledge/build_exercise_graph.py [--download] [--threshold 0.82] [--samples]
```

Chỉ dùng thư viện chuẩn. `--download` tải lại dữ liệu nguồn; `--samples` in mẫu kiểm tra (seed 20261130) và 10 cạnh ví dụ. Script assert: enum movement_pattern, method, force, mechanic, level; id duy nhất; cạnh không tự trỏ, không trùng cặp (from,to), tối đa 6 `ALTERNATIVE_OF` mỗi bài.

### Ghép với free-exercise-db
1. Chuẩn hóa tên: lowercase, bỏ dấu câu, bỏ hậu tố `v. N`, `(male)/(female)`, số nhiều, đồng nghĩa (`db`->dumbbell, `bicep`->biceps, `pushup`->push up, `calves`->calf...), bỏ các từ chỉ dụng cụ khỏi phần "lõi" tên.
2. `exact`: lõi tên trùng (đúng thứ tự hoặc cùng tập token) và nhóm dụng cụ tương thích (body, dumbbell, barbell, cable, machine, band, kettlebell, ball, roller, other).
3. `fuzzy`: difflib ratio của lõi tên >= 0.82, cùng nhóm dụng cụ, và các token khác nhau phải ghép được (sai chính tả, ngưỡng token 0.75) hoặc chỉ dư tối đa 1 token vô hại (floor, two, flat, rope, box, strap...). Từ phân biệt (incline, reverse, one/single, wrist, calf...) khác nhau là loại.
4. `rule`: không khớp; `mechanic`, `force`, `level`, `category` = null; `primary_muscles` = `target` của dataset, `secondary_muscles` = của dataset.
5. Với bài khớp, cơ của free-db được đổi sang enum VieGym (abdominals->abs, chest->pectorals, shoulders->delts, quadriceps->quads, middle back->upper back, lower back->spine).

### movement_pattern
Luật theo thứ tự ưu tiên: mobility (stretch/pose...) -> cardio -> neck -> carry -> calf_raise -> shoulder_shrug -> wrist_forearm -> hip/knee isolation -> hinge -> lunge -> squat -> nhóm core (rotation, anti_extension, flexion) -> kéo (row, pulldown, pull-up) -> đẩy (bench/push-up, overhead) -> tay (extension/pushdown, curl) -> shoulder_raise -> fallback theo `target` + `force`/`mechanic` của bản khớp. `pattern_method` luôn là `rule`. Độ tin cậy: `high` = từ khóa tên rõ ràng; `medium` = từ khóa gián tiếp hoặc fallback có force khớp; `low` = chỉ fallback theo target (bài lạ, thể dục dụng cụ, cử tạ olympic).

### Cạnh
- `EASIER_VARIANT` / `HARDER_VARIANT`: cùng pattern + target, level (chỉ có ở bài khớp) khác nhau, tên tương tự >= 0.6; mỗi bài tối đa 2 cạnh mỗi loại. Hướng: `from` -> bài dễ/khó hơn so với `from`.
- `ALTERNATIVE_OF`: cùng pattern + target, tên tương tự >= 0.3, loại bài trùng tên cùng dụng cụ và bài `pattern_confidence = low`; chọn tối đa 6 bài/bài, mỗi nhóm dụng cụ một đại diện theo thứ tự body, dumbbell, band, kettlebell, cable, barbell, machine, ball, roller, other; thiếu thì lấy thêm theo độ giống tên. Bài pattern `other` hoặc độ tin cậy `low` không có cạnh này. Cạnh có hướng (A->B không kéo theo B->A).

## Thống kê (ngưỡng fuzzy 0.82)

| Mục | Số lượng |
|---|---|
| Ghép exact | 374 (28.2%) |
| Ghép fuzzy | 16 (1.2%) |
| Rule (không khớp) | 934 (70.5%) |
| Độ tin cậy pattern high / medium / low | 969 / 296 / 59 |
| Cạnh tổng | 7368 |
| ALTERNATIVE_OF | 7028 (1224/1324 bài có ít nhất 1 cạnh) |
| HARDER_VARIANT / EASIER_VARIANT | 203 / 137 |

Phân bố movement_pattern: horizontal_push 188, elbow_flexion 132, horizontal_pull 112, core_flexion 111, elbow_extension 98, vertical_pull 92, squat 80, mobility 78, hinge 68, vertical_push 57, calf_raise 49, shoulder_raise 37, wrist_forearm 36, lunge 32, core_rotation 30, cardio 29, core_anti_extension 18, knee_flexion 17, other 16, shoulder_shrug 14, hip_extension_isolation 12, hip_abduction 6, neck 4, hip_adduction 4, carry 2, knee_extension 2.

## Kiểm tra chất lượng (tự đọc, seed 20261130)

- Fuzzy: chỉ có 16 bài nên đọc cả 16 (không đủ 40). Đúng 15/16, sai 1 (`exercise ball seated hamstring stretch` khớp `Seated Floor Hamstring Stretch`, dụng cụ khác) -> khoảng 94% chính xác, sai < 10% nên giữ ngưỡng 0.82. Phiên bản thử trước đó (ngưỡng 0.80, chưa có guard token) có nhiều khớp sai như `cable reverse wrist curl` với `Reverse Cable Curl`, `roller back stretch` với `Groin and Back Stretch`, nên đã thêm guard và nâng ngưỡng.
- 40 bài ngẫu nhiên, đánh giá movement_pattern: đúng 37/40 (khoảng 92%). Ba bài sai hoặc không chắc: `sledge hammer` (core_flexion), `full maltese` (core_flexion), `side hip (on parallel bars)` (core_flexion; tên mơ hồ). Cả ba là bài thuộc nhóm bụng có tên lạ, đều được gắn `medium`.
- Chưa kiểm tra chặt chất lượng cạnh ALTERNATIVE_OF; xem mục giới hạn.

## Giới hạn

- 70% bài không ghép được (tên dataset nhiều biến thể "lever/sled/smith", free-db chỉ 876 bài) nên `mechanic`, `force`, `level` là null cho các bài này; do đó EASIER/HARDER chỉ phủ phần nhỏ.
- movement_pattern là suy luận theo luật, không phải nhãn chuyên gia; bài thể dục dụng cụ, cử tạ olympic, bài lạ có độ tin cậy thấp (59 bài `low`). Có 16 bài `other` (side bend, xoay vai trong/ngoài, cuban press...) vì enum không có nhóm tương ứng.
- Một số tên trong dataset có ký tự hỏng (vd `45в°`); giữ nguyên, không sửa nguồn.
- ALTERNATIVE_OF dựa trên pattern + target, không xét chấn thương, kỹ thuật hay không gian tập; cạnh "khác dụng cụ" đôi khi giữa hai bài khác độ khó rõ rệt. Nên dùng kèm lọc level và quy tắc an toàn (`../safety/`) khi gợi ý cho người dùng.
- Cạnh có hướng và không đối xứng; `reason` là chuỗi mô tả, không phải bằng chứng.

## app_exercise_map.json: nối toàn bộ 1327 bài của app với đồ thị

Bảng nối `{"$meta", "items"}` (license `internal`) giữa bài trong app và id 4 chữ số của dataset, để AI dùng đồ thị chọn/thay bài mà vẫn lưu được vào app (khóa `app_exercise_id` UUID + `app_code`). Nguồn: `V5__seed_exercises.sql` (32 bài tự soạn) và `V15__seed_dataset_exercises.sql` (1295 bài nạp từ dataset, `app_code = ds-<id dataset>`). Mỗi item: `app_exercise_id, app_code, app_name, app_muscle_group, app_equipment, app_difficulty, dataset_id, dataset_name, match_method (exact|normalized|manual|none|seed), confidence (high|medium|low), movement_pattern (lấy từ enrichment), note, app_alternatives`.

- `app_alternatives`: danh sách `{app_code, type}` các bài thay thế nằm trong app, lấy từ `alternatives.json` (giữ `ALTERNATIVE_OF/EASIER_VARIANT/HARDER_VARIANT`). Sau V16 gần như mọi bài dataset đều có trong app nên 1224/1327 bài có ít nhất 1 bài thay thế.
- `match_method: seed`: bài V16, ghép chắc chắn theo code. Tên/hướng dẫn tiếng Việt của các bài này là bản dịch máy chưa duyệt (xem `docs/14-exercise-seed-catalog.md`).
- Bài `dataset_id: null` (`match_method: none`, `confidence: low`) là bài V5 không có tương ứng đúng động tác trong dataset; ưu tiên null hơn ghép sai.
- Cách tạo lại: `python -I -X utf8 tools/knowledge/build_app_exercise_map.py [--table]`. Ghép tay cho bài V5 nằm trong `MANUAL` của script, mỗi dòng có lý do. Sửa seed hoặc thêm migration bài tập mới thì chạy lại.
- Thống kê (2026-12-06): 1327 bài; 1324 có `dataset_id` (seed 1295, manual 16, exact 11, normalized 2), 3 null (`plank`, `bird-dog`, `bodyweight-squat`); confidence high 1319, medium 5, low 3.
