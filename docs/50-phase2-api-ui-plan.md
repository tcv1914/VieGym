# 50 — Đợt 2 (VieGym v2): API contract + Design system + Catalog

> Ngày: 2026-12-15 · Nhánh: `v2/api-ui` (tách từ `v2/dataset` @ eab0b30) · Căn cứ: `API_specs.md` §1, §3–§5; `AI_Rules.md`; `database.md`; `UAT.md` bước 8, 10, 17
>
> Quyết định nền đã có: giữ PK UUID (ID public là **chuỗi UUID**, lệch `API_specs.md` §1.2 có chủ đích — docs/49 D7); màu chủ đạo **xanh lá, nền sáng** (docs/49 D4/D6).

## 1. Phạm vi đợt 2

| Gói | Nội dung | Ghi chú |
|---|---|---|
| 2A | **Contract chung toàn API** (`API_specs.md` §1.4–§1.8): envelope `{success, message, data}`; lỗi `{success:false, code, message, data:null, errors:[{field,code,message}], correlationId, timestamp}`; header `X-Correlation-Id` (nhận/sinh + echo); phân trang `data.{content, page, size, totalElements, totalPages, hasNext}`, `page` zero-based, `size` mặc định 20, tối đa 100 | Áp cho mọi endpoint JSON hiện có; endpoint không phải JSON (SSE/stream, file media tĩnh) giữ nguyên |
| 2A-client | Mobile `ApiClient` + admin `client.ts` tự unwrap `data`, đọc lỗi mới, model phân trang mới | Để màn hình cũ chạy tiếp mà không sửa từng màn |
| 2B | **Design system Flutter** theo `AI_Rules.md` §6–§12, §13–§21, §64 với bảng màu xanh lá/nền sáng ở §2 dưới | `mobile/lib/core/theme/` thành nguồn token duy nhất; `gym_ui.dart` chuyển sang dùng token |
| 2C | **API catalog** theo `API_specs.md` §3–§5: `GET /muscle-groups`, `GET /equipment`, `GET /exercises` (q, muscleGroupId, equipmentId, difficulty, compatibleWithMyEquipment, sort), `GET /exercises/{id}` (shape mới), `GET /exercises/{id}/alternatives`, favorite exercise/food, `GET/PUT /preferences`, `GET/PUT /preferences/equipment`, `GET /foods`, `GET /foods/{id}` (shape mới) | Bổ sung field mở rộng `nameVi`, `movementPattern` cho exercise |
| 2D | **Mobile catalog** viết lại: Thư viện bài tập + chi tiết (minh họa nhóm cơ thay media) + yêu thích; chọn thiết bị (onboarding lần đầu tập + Cài đặt, preset Full Gym / Tạ đơn & dây / Tại nhà); Tra cứu món + chi tiết + yêu thích; nhãn “giá trị tham khảo” khi `estimated` | UAT bước 8, 10, 17 |
| 2E | **Admin web** form Exercise/Food theo shape mới (nhiều nhóm cơ/thiết bị, danh sách bước/lỗi/an toàn, serving mới) | Cookie/CSRF admin làm ở đợt Auth |

Ngoài đợt 2 (đợt sau): đổi path các domain khác (`/health/profile`, `/users/me`, `/weight-logs/{loggedDate}`…), OTP đăng ký + Facebook + admin cookie/CSRF, onboarding 11 bước, workout session/PR, meal template, notification, AI consent/recommendation, media/MinIO.

## 2. Token màu (thay brand red của `AI_Rules.md` §7.1/§64.1)

Giữ nguyên cấu trúc token, tên token, quy tắc 4 cấp thị giác, tỉ lệ màu, “1 accent mỗi viewport”, không rainbow UI, button 3 cấp. Chỉ thay giá trị:

| Nhóm | Token → giá trị |
|---|---|
| Brand | `primary #15803D` (5.0:1 với chữ trắng; `#16A34A` chỉ 3.3:1 nên không đạt AA), `primaryHover #16A34A`, `primaryHighlight #22C55E`, `primaryPressed #166534`, `primaryDark #14532D`, `primarySoft #DCFCE7`, `primaryBorder #86EFAC`, `primarySurface #F0FDF4`, `textOnPrimary #FFFFFF` |
| Nền/surface (sáng) | `backgroundPrimary #F3F7F4`, `backgroundSecondary #EAF1EC`, `surfacePrimary #FFFFFF`, `surfaceElevated #FFFFFF` (+shadow nhẹ), `surfaceNested #F4F7F5`, `surfaceInput #F1F5F2` |
| Viền | `borderSubtle #EDF2EE`, `borderDefault #E1E8E3`, `borderStrong #C9D4CD` |
| Chữ | `textPrimary #0F1A14`, `textSecondary #4B5A52`, `textTertiary #6B7A72`, `textDisabled #A3AFA8`, `textInverse #FFFFFF` |
| Semantic | `success #15803D` (dùng chung họ brand; trạng thái hoàn thành luôn kèm icon/nhãn để không nhầm CTA), `warning #D97706`, `info #2563EB`, `error #DC2626` (+ Soft 10–12% / Border 25–30%) |
| Accent | `accentBlue #2563EB`, `accentCyan #0D9488`, `accentGreen #16A34A`, `accentAmber #D97706`, `accentOrange #EA580C` (chuỗi/năng lượng, không làm CTA), `accentViolet #7C3AED` (AI), `accentPink #DB2777` (hiếm) |
| Dinh dưỡng (theo §11.2) | `nutritionCalories = textPrimary`, `nutritionProtein = accentCyan`, `nutritionCarbs = accentAmber`, `nutritionFat = accentBlue`, `nutritionFiber = accentGreen`, `nutritionWater #0EA5E9` |
| Hero (giới hạn §12.1) | gradient `#092C22 → #0F5138 → #157347` chỉ cho 1 khối hero/màn |

`AI_Rules.md` §7.1, §8, §64.1 sẽ được sửa theo bảng này (ghi rõ “quyết định người dùng 2026-12-15”).

## 3. Phân công

| Đợt nhỏ | Việc | Mức | Song song |
|---|---|---|---|
| W1 | 2A backend contract + sửa toàn bộ test backend | Sonnet | ✔ |
| W1 | 2A-client mobile + admin | Sonnet | ✔ |
| W1 | 2B design tokens Flutter (chỉ `core/theme`, `core/ui/gym_ui.dart`, wiring ThemeData) | Sonnet | ✔ |
| W1 | Sửa `AI_Rules.md` §7/§8/§64 | phiên chính | ✔ |
| W2 | 2C API catalog + test | Sonnet | sau 2A |
| W3 | 2D màn hình catalog mobile | Opus (3b) | sau 2B, 2C |
| W3 | 2E admin form | Sonnet | sau 2C |
| cuối | Kiểm tra tích hợp, chạy app, commit (khi người dùng đồng ý) | phiên chính | — |

## 4. Contract catalog chốt cho 2C/2D/2E (2026-12-15)

Mọi response bọc `{success, message, data}` (2A đã xong). ID là **chuỗi UUID**. Phân trang `data.{content,page,size,totalElements,totalPages,hasNext}`, `page` từ 0, `size` ≤ 100.
**Tương thích ngược trong đợt 2:** endpoint cũ giữ field cũ (đánh dấu deprecated) đến khi 2D/2E chuyển xong, rồi gỡ ở cuối đợt. Param cũ (`keyword`, `muscleGroup` enum, `equipment` enum, `region`) vẫn nhận; param mới ưu tiên.

| Endpoint | Auth | Contract |
|---|---|---|
| `GET /muscle-groups` | công khai | `data: [{id, code, name (VI), nameEn, region}]` active, sort `sort_order` |
| `GET /equipment` | công khai | `data: [{id, code, name (VI), nameEn}]` active, sort `sort_order` |
| `GET /exercises` | công khai (JWT tùy chọn) | query `q, muscleGroupId, equipmentId, difficulty, compatibleWithMyEquipment, page, size, sort=name,asc` (allowlist: `name`). Item: `{id, name (EN), nameVi, slug, difficulty, movementPattern, primaryMuscleGroups:[{id,code,name}], equipment:[{id,code,name,required}], favorite (bool, false nếu ẩn danh), media: []}` + field cũ `muscleGroup`, `legacyEquipment`, `thumbnailUrl` (null) — xem ghi chú ① |
| `GET /exercises/{id}` | công khai | `{id, name, nameVi, slug, difficulty, movementPattern, description, instructionSteps[], commonMistakes[], safetyNotes[], muscleGroups:[{id,code,name,role}], equipment:[{id,code,name,required}], favorite, media: []}`; HIDDEN/deleted → 404 `EXERCISE_NOT_FOUND` |
| `GET /exercises/{id}/alternatives` | JWT | query `limit` (mặc định 5, ≤20). PUBLIC, cùng ≥1 primary muscle, loại chính nó; xếp: tương thích thiết bị user trước, cùng movementPattern, rồi tên |
| `GET /favorite-exercises` | JWT | query `q, page, size`; item như list exercise; bỏ item HIDDEN/deleted |
| `PUT/DELETE /favorite-exercises/{exerciseId}` | JWT | idempotent; PUT bài HIDDEN/không tồn tại → 404; trả 204 |
| `GET/PUT /preferences` | JWT | đúng `API_specs.md` §3 (dislikedFoods, allergies, dietaryConstraints, mealPreferences, trainingPreferences, preferredTrainingTime "HH:mm:ss"); PUT thay toàn bộ; GET khi chưa có → giá trị rỗng mặc định |
| `GET /preferences/equipment` | JWT | `{selectedEquipmentIds[], onboardingCompleted (bool), equipment:[{id,code,name,selected}]}` |
| `PUT /preferences/equipment` | JWT | body `{equipmentIds[]}` (rỗng hợp lệ); id không tồn tại/inactive → 400; set `equipment_onboarding_completed_at` lần đầu; trả như GET |
| `GET /foods` | JWT | query `q, category (tên nhóm hoặc code cũ), page, size, sort=name,asc`. Item: `{id, name, category, serving:{amount,unit,gramsPerServing}, nutritionPerServing:{caloriesKcal,proteinG,carbsG,fatG}, estimated, favorite, media: []}` + field cũ |
| `GET /foods/{id}` | JWT | như `API_specs.md` §5 + `nameEn, dataSource, sourceNote, favorite` + field cũ; HIDDEN → 404 `FOOD_NOT_FOUND` |
| `GET /food-categories` | JWT | `data: [{code, name}]` (thay dần `/food-filters`) |
| `GET /favorite-foods`, `PUT/DELETE /favorite-foods/{foodId}` | JWT | như favorite exercise |

① Xung đột key: item exercise cũ có `equipment` là **enum chuỗi**, contract mới `equipment` là **mảng**. Quyết định: key `equipment` = **mảng mới**; giá trị cũ chuyển sang `legacyEquipment` (deprecated); `muscleGroup` cũ giữ nguyên key (không xung đột). Mobile/admin cũ đọc `equipment` dạng chuỗi phải sửa cùng lúc (2C sửa luôn chỗ đọc trong mobile/admin để app không vỡ).

Quy tắc tương thích thiết bị (`compatibleWithMyEquipment=true`): bài hợp lệ khi mọi thiết bị `is_required=true` thuộc (tập đã chọn ∪ {BODYWEIGHT}). User ẩn danh hoặc chưa chọn → chỉ bài chỉ cần BODYWEIGHT. `false`/không gửi → không lọc, nhưng khi có JWT thì sort mặc định đưa bài tương thích lên trước (spec §5.4/§5.5 “ưu tiên”).

### 4.1. Bổ sung khi triển khai 2C (2026-12-15)

- Exercise detail: `commonMistakes` = mảng mới; chuỗi cũ → `commonMistakesText`. `instructionSteps` = mảng, `instructions` = chuỗi cũ.
- Food list/detail: `category` = tên nhóm (chuỗi); object cũ `{code,name}` → `legacyCategory`. Query `category` nhận tên hoặc code cũ; không khớp → 400.
- `muscleGroupId` khớp cả PRIMARY lẫn SECONDARY. `q` rỗng = không lọc; `q` > 100 ký tự → 400; `q` ưu tiên hơn `keyword`.
- Endpoint exercise công khai nhận JWT tùy chọn, nhưng token sai/hết hạn → 401.
- Favorite PUT item ẩn → 404 `EXERCISE_NOT_FOUND`/`FOOD_NOT_FOUND`; DELETE luôn 204.
- Workout/meal từ chối bài/món không `isAvailable()` (active + PUBLIC + chưa xóa) bằng `EXERCISE_INACTIVE`/`FOOD_INACTIVE`.
