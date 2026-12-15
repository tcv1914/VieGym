# VieGym datasets (ETL đợt 1, v1)

Pipeline xác định (deterministic), Python 3.13, chỉ dùng thư viện chuẩn + pytest. Biến nguồn raw cục bộ thành export đã kiểm tra cho bài tập, thiết bị, nhóm cơ và món ăn. Căn cứ: `docs/49-dataset-v2-plan.md`, `VieGym_Dataset.md`.

## Chạy

Chạy từ gốc repo:

```
python -I datasets/scripts/build_all.py     # build exercise + food + exports/build_info.json
python -I datasets/scripts/validate.py      # quality gate §15.1/§15.2 + golden fixtures trên exports
python -m pytest datasets/tests -q          # test
```

- Build thất bại (exit 1) khi có giá trị equipment/muscle raw chưa nằm trong mapping, khi checksum raw không khớp manifest, hoặc thiếu danh mục món. Danh sách giá trị lạ được ghi vào `exercise/review/unmapped_values.json`.
- Raw không nằm trong `datasets/` (đã bị `.gitignore` ở gốc): `data/external/free-exercise-db/`, `exercises-dataset-main/`, `data/exercises-vi/out/`, `data/viendinhduong_mon_an.json`. Chỉ commit manifest, mapping, script, review, export.
- Raw đổi có chủ đích: chạy `python -I datasets/scripts/pin_sources.py` để ghi lại checksum vào `manifests/`.
- Export giống hệt từng byte giữa các lần build. Timestamp chỉ nằm ở `exports/build_info.json`.

## Cấu trúc

| Đường dẫn | Nội dung |
|---|---|
| `manifests/` | URL, sourceVersion, checksum, license, cờ `redistributionAllowed` / `mediaAllowed` |
| `exercise/mappings/` | `legacy_vi.json` (VI viết tay từ V5, sinh bằng `extract_legacy_vi.py`), `vi_safety_notes.json` (safetyNotes cho 120 golden), `equipment_mapping.json`, `muscle_mapping.json`, `multi_equipment_overrides.json`, `exercise_aliases.json`, `movement_pattern_rules.json` |
| `exercise/review/` | báo cáo sinh tự động: `unmapped_values`, `merge_conflicts`, `merged_pairs`, `excluded_records`, `raw_stats`, `golden_candidates` |
| `nutrition/mappings/` | `nutrient_mapping.json`, `food_category_mapping.json`, `region_mapping.json` |
| `nutrition/review/` | `macro_outliers`, `excluded_foods`, `duplicate_names` |
| `exports/` | `viegym_{equipment,muscle_groups,exercises,foods}_v1.json` (dạng `{dataset, version, count, items}`) và `build_info.json` |
| `scripts/` | `common.py`, `build_exercises.py`, `build_foods.py`, `build_all.py`, `validate.py`, `pin_sources.py` |

## Quy tắc chính

- **Equipment/muscle**: mọi giá trị raw phải nằm trong `map`, `name_rules` hoặc `__exclude__` (equipment: loại bản ghi) / `__ignore__` (muscle: bỏ khỏi quan hệ cơ; bản ghi không còn PRIMARY thì bị loại). Không bao giờ tự gom vào `MACHINE`. Mỗi quyết định có `_notes` trong file mapping.
- **Multi-equipment**: rule theo tên trong `multi_equipment_overrides.json` (bench press -> BENCH, incline/decline -> ADJUSTABLE_BENCH, pull-up -> PULL_UP_BAR, dip -> DIP_STATION, leg press, smith, EZ).
- **Merge**: hasaneyldrm là base (có bản nháp tiếng Việt). Bản ghi Free Exercise DB chỉ gộp khi tên chuẩn hóa + bộ equipment + cơ chính đều trùng. Gần giống thì không gộp, ghi `merge_conflicts.json`. Bài chỉ có ở FEDB (không có tiếng Việt) là `HIDDEN`.
- **Visibility**: `PUBLIC` chỉ khi có `nameVi` và `instructionSteps` tiếng Việt, ngược lại `HIDDEN`. `verified` luôn `false` cho đến khi review tay (golden 120 bài: `exercise/review/golden_candidates.json` là danh sách gợi ý). Ưu tiên nội dung: `legacy_vi.json` (VieGym biên soạn, V5) > bản nháp dịch máy. Export có `legacyCode` (code V5 hoặc `ds-NNNN` của V16) để importer nhận lại hàng DB cũ; `goldenCandidate=true` + `safetyNotes` cho 120 bài golden (chưa review tay nên `verified=false`).
- **Media**: `mediaAllowed=false` cho mọi nguồn bài tập (ảnh/GIF Gym Visual không dùng); mọi bài có `"media": []`.
- **movementPattern / difficulty**: suy từ `movement_pattern_rules.json` (từ khóa tên + mechanic + cơ chính). Không chắc thì `null`. hasaneyldrm không có level nên difficulty dùng heuristic, bài khớp FEDB lấy level FEDB.
- **Món ăn**: số liệu là 1 phần ăn theo nguồn; nguồn không ghi gram nên `gramsPerServing = null`, `estimated = true`. Lệch năng lượng `|kcal - (4P+4C+9F)| / kcal > 15%` thì `HIDDEN` và ghi `macro_outliers.json`. Thiếu macro, giá trị âm hoặc kcal <= 0 thì loại, lý do ở `excluded_foods.json`. `dataSource = "VIENDINHDUONG"` (cột DB varchar(60)), attribution dài ở `sourceNote` (<=300); ảnh món không dùng. Giấy phép nguồn chưa rõ (quyết định D5 trong docs/49).

## TODO

- Kiểm chéo / bổ sung bằng USDA FoodData Central (CC0), lưu `fdcId`: chưa làm ở đợt này.
- Review tay golden 120 bài (tên, mô tả, lỗi thường gặp, safetyNotes) rồi mới đặt `verified=true`.
- Dịch bổ sung các bài hasaneyldrm còn `HIDDEN` (lọc `source = HASANEYLDRM` và `nameVi = null` trong export).
- Pin lại commit SHA của Free Exercise DB khi tải mới.
