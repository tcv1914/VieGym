# 45 — AI gợi ý giáo án / thực đơn và đánh giá quá trình (v1.3)

Trạng thái: **đã duyệt** (2026-12-06), đang làm. Hợp đồng JSON chính xác ở §11.

## 1. Mục tiêu và quy trình

Người dùng mở tab **Tập luyện** hoặc **Dinh dưỡng → Thực đơn** và thấy một thẻ "Huấn luyện viên AI" ở đầu tab:

| Tab | Trạng thái | Thẻ hiển thị |
|---|---|---|
| Tập luyện | Có giáo án đang dùng (`is_active`) | **Nhắc nhở** (tính bằng code) + **Đánh giá quá trình** (AI, cache 1 lần/ngày) |
| Tập luyện | Chưa có giáo án đang dùng | **AI gợi ý giáo án** → hỏi 3 câu (số buổi/tuần, dụng cụ, thời lượng) → bản nháp → người dùng sửa/lưu |
| Thực đơn (ngày đang xem = hôm nay) | Hôm nay đã có món | **Nhắc nhở** (code) + **Đánh giá** thực đơn hôm nay và xu hướng 7 ngày (AI, cache 1 lần/ngày) |
| Thực đơn | Ngày đang xem chưa có món, hoặc còn bữa trống | **AI gợi ý thực đơn** cả ngày hoặc một bữa → xem trước → "Áp dụng" |

Giữ nguyên use case A10 / BR-AI: **AI không tự ghi dữ liệu nghiệp vụ**. Gợi ý chỉ là bản nháp; ghi vào giáo án hay thực đơn chỉ khi người dùng bấm Lưu/Áp dụng, đi qua đúng service và validation sẵn có.

Ngoài phạm vi: thông báo đẩy, tự điều chỉnh giáo án định kỳ, gợi ý nhiều ngày thực đơn, AI sửa giáo án đang dùng.

## 2. Dữ liệu đầu vào (backend tự lấy, app không gửi)

- Hồ sơ: giới tính, tuổi (từ ngày sinh), chiều cao, cân nặng, mức vận động, mục tiêu; mục tiêu kcal/macro tính như dashboard (tái dùng code hiện có).
- Lịch sử tập 28 ngày: số buổi, số buổi theo lịch đã hoàn thành / bỏ lỡ, chuỗi ngày tập, PR mới, khối lượng (volume) theo tuần, nhóm cơ đã tập.
- Giáo án đang dùng: tên, các buổi, bài + số hiệp/số lần.
- Thực đơn hôm nay + tổng 7 ngày gần nhất (kcal, P/C/F trung bình, số ngày có ghi).
- Không gửi email, họ tên, token (BR-AI03).

## 3. Nhắc nhở bằng code (không gọi AI)

Tập luyện (tối đa 3 dòng, theo thứ tự ưu tiên):
1. Hôm nay có buổi theo lịch chưa tập → "Hôm nay: {tên buổi}".
2. Có buổi trong 7 ngày qua bị bỏ lỡ → "Tuần này bạn đã bỏ {n} buổi".
3. Chuỗi ngày tập ≥ 3 → "Chuỗi {n} ngày, giữ vững nhé"; có PR trong 7 ngày → "PR mới: {bài} {kg}".
4. Giáo án đang dùng chưa xếp lịch tuần tới → "Chưa xếp lịch tuần tới".

Thực đơn (hôm nay):
1. Bữa chưa có món theo giờ hiện tại (sau 10h chưa sáng, sau 14h chưa trưa, sau 20h chưa tối).
2. Còn thiếu / vượt kcal so với mục tiêu (±10 %).
3. Protein < 80 % mục tiêu.

## 4. API (backend, `/api/v1/ai`)

| Method | Path | Mô tả |
|---|---|---|
| GET | `/insights/training` | Nhắc nhở + đánh giá AI. Nếu có giáo án và chưa có đánh giá hôm nay → gọi AI rồi lưu; nếu không có giáo án → `evaluation: null`, `canSuggest: true`. |
| POST | `/insights/training/refresh` | Đánh giá lại (tối đa 2 lần/ngày/domain). |
| GET | `/insights/nutrition?date=` | Tương tự cho thực đơn; chỉ tự đánh giá khi `date` = hôm nay và đã có món. |
| POST | `/insights/nutrition/refresh` | Đánh giá lại. |
| POST | `/program-suggestions` | Body: `{daysPerWeek: 2–6, equipment: GYM\|DUMBBELL_HOME\|BODYWEIGHT, sessionMinutes: 30\|45\|60\|90, clientRequestId}` → bản nháp giáo án. |
| POST | `/meal-suggestions` | Body: `{date, mealTypes?: [..], mealsPerDay?: 3\|4, avoid?: string ≤200, clientRequestId}` → bản nháp thực đơn. Bỏ trống thì dùng hồ sơ (3 bữa, không kiêng). |
| POST | `/meal-suggestions/{id}/apply` | Thêm các món của gợi ý vào thực đơn ngày đó (một transaction, qua `MealPlanService.addEntry`). Gợi ý chỉ áp dụng được 1 lần. |

Bản nháp giáo án trả về đúng shape `ProgramRequest` (name, description, days[name, exercises[exerciseId, targetSets, targetReps, restSeconds]]) kèm tên/ảnh bài để app hiển thị. Lưu giáo án vẫn qua `POST /api/v1/workout-programs` có sẵn (người dùng có thể sửa trên form trước khi lưu). Gợi ý giáo án **không** có endpoint apply riêng.

Đánh giá trả `{summary, points: [≤3 chuỗi], generatedAt, refreshesLeft}`; nội dung là văn bản ngắn (≤ 600 ký tự), app hiển thị Markdown như CoachText.

Lỗi: 409 `PROFILE_REQUIRED` (chưa có hồ sơ), 429 `AI_RATE_LIMITED`, 503 `AI_UNAVAILABLE` / `AI_DISABLED`, 422 `AI_INVALID_OUTPUT` (AI trả sai 2 lần), 409 `SUGGESTION_ALREADY_APPLIED`.

## 5. Gọi AI có cấu trúc

- ai-service thêm `POST /internal/generate`: `{systemPrompt, context, task, responseSchema}` → JSON đúng schema (Gemini `response_mime_type=application/json` + `response_schema`). Không công cụ, không URL.
- **Lọc ứng viên trước** (backend), AI chỉ được chọn trong danh sách này, mỗi mục gửi mã ngắn (`E12`, `F07`) thay cho UUID để tiết kiệm token:
  - Bài tập (1 327 bài): lọc theo dụng cụ (GYM = tất cả; DUMBBELL_HOME = NONE/DUMBBELL/BAND; BODYWEIGHT = NONE); độ khó ≤ mức suy ra từ lịch sử (chưa tập/ít → BEGINNER+INTERMEDIATE); mỗi nhóm cơ lấy ≤ 8 bài, ưu tiên bài có ảnh và bài người dùng đã từng tập → ~60–70 ứng viên.
  - Món ăn (912 món): bỏ món người dùng ghi "không ăn" (so khớp `name_search`), chia nhóm bữa chính (cơm/bún/phở/xôi/món khác) và bữa phụ (bánh, trái cây, sữa, chè); trong mỗi nhóm lấy ngẫu nhiên có trọng số theo độ gần kcal mục tiêu của bữa → ~60 ứng viên.
- **Backend kiểm kết quả**: mã phải nằm trong danh sách ứng viên; số buổi = `daysPerWeek`; số bài mỗi buổi theo thời lượng (30 phút: 3–4, 45: 4–5, 60: 5–6, 90: 6–8); sets 1–10, reps 1–50, nghỉ 30–300 s; khẩu phần 0,5–3. Sai → gọi lại 1 lần kèm lý do; vẫn sai → 422.
- Backend tính kcal, đạm, tinh bột và chất béo từ dữ liệu món. Mục tiêu cá nhân lấy từ hồ sơ hiện tại. Khi chọn hết các bữa còn lại, phần cần đạt bằng mục tiêu ngày trừ các món đã ghi. Nếu chỉ chọn một số bữa, mục tiêu còn được giới hạn theo tỷ lệ của các bữa đó.
- Backend xét khẩu phần từ 0,5 đến 3 theo bước 0,5 và giữ tối đa 64 phương án sau mỗi bữa. Các bữa có thể bù trừ cho nhau. Quy tắc áp dụng cho tổng các bữa được yêu cầu.
  - Giảm cân và giữ cân không vượt kcal. Khi xếp hạng, kcal có trọng số bằng ba chất cộng lại.
  - Tăng cân ưu tiên độ lệch kcal nhỏ nhất. Nếu hai phương án lệch bằng nhau thì chọn mức đủ hoặc cao hơn. Độ cân đối các chất phân định các phương án cùng kcal.
  - Tăng cơ ưu tiên giảm sai lệch tương đối của đạm và kcal. Cùng tỷ lệ lệch, thiếu được tính điểm phạt gấp đôi vượt. Các chất còn lại phân định các phương án bằng điểm.
- Nếu mục tiêu của các bữa đã thay đổi khi mở lại hoặc áp dụng, backend trả 409 `MEAL_TARGET_CHANGED` và yêu cầu tạo lại. Gợi ý đã áp dụng vẫn giữ kết quả cũ.

## 6. Hạn mức (Gemini free tier: 20 request/ngày/project)

- Đánh giá: tự động 1 lần/ngày/domain + làm mới tối đa 2 lần/ngày/domain.
- Gợi ý: tối đa 3 lần/ngày/domain.
- Tính chung vào hạn mức AI hằng ngày của người dùng (`ai.per-day`) cùng chat; mỗi lần gọi lại do AI trả sai cũng tính 1.
- Thất bại do AI (503) không tốn lượt của người dùng.
- Cảnh báo cho demo: một máy demo dùng ~4–6 request cho cả luồng; chat thêm thì dễ chạm 20.

## 7. Dữ liệu (migration V18)

Bảng `ai_insights`: `id, user_id, domain (TRAINING|NUTRITION), insight_date, kind (EVALUATION|PROGRAM_SUGGESTION|MEAL_SUGGESTION), request_json, result_json, status (SUCCEEDED|FAILED), applied_at, client_request_id, model, prompt_tokens, completion_tokens, created_at`.
- Index `(user_id, domain, insight_date, kind)` để lấy cache và đếm lượt.
- UNIQUE `(user_id, client_request_id)` chống gửi lặp (giống chat).
- Admin không có API đọc bảng này (BR-AD02).

## 8. Mobile

- `lib/features/ai/insight/`: data (api, models), application (controllers Riverpod), presentation:
  - `TrainingCoachCard` đặt đầu `TrainingTab` (cả 3 tab con hay chỉ Lịch tập — **mặc định: đầu tab Lịch tập**).
  - `NutritionCoachCard` đặt đầu tab Thực đơn.
  - `ProgramSuggestionSheet`: 3 câu hỏi dạng chip → loading → xem trước (buổi, bài, ảnh) → "Chỉnh và lưu" mở `program_form_page` với bản nháp (tái dùng `program_draft.dart`).
  - `MealSuggestionSheet`: số bữa, bữa cần gợi ý, ô "không ăn" (đều tùy chọn) → xem trước theo bữa + tổng kcal/P/C/F → "Áp dụng".
- Trạng thái: đang tải (skeleton), lỗi hạn mức (hiện nhắc nhở code, ẩn phần AI), AI tắt (ẩn thẻ AI, vẫn hiện nhắc nhở).

## 9. Kiểm thử

- Backend: lọc ứng viên (dụng cụ, độ khó, món kiêng), kiểm kết quả AI (mã lạ, số buổi sai, reps ngoài khoảng → gọi lại → 422), cache 1 lần/ngày, giới hạn làm mới/gợi ý, chạy lặp `clientRequestId`, apply 2 lần → 409, quyền (user A không apply gợi ý của B), chỉnh khẩu phần theo mục tiêu.
- ai-service: `/internal/generate` với provider giả (JSON đúng/sai schema).
- Mobile: widget test các trạng thái thẻ, sheet gợi ý, map bản nháp → form giáo án.
- Gọi Gemini thật: 3 hồ sơ (nam tăng cơ gym, nữ giảm cân tại nhà, người mới không dụng cụ) × giáo án + thực đơn, ghi kết quả vào §10.

## 10. Test tay (2026-12-10: đạt 12/12 sau khi sửa bước 1, người dùng báo)

| # | Bước | Kỳ vọng | Kết quả |
|---|---|---|---|
| 1 | phonea không có giáo án đang dùng, mở Tập luyện → tab con Giáo án (và Lịch tập) | Thẻ "Huấn luyện viên AI" với nút "AI gợi ý giáo án cho bạn" ở cả hai tab con | Lần 1 (2026-12-10) không đạt: thẻ chỉ đặt ở Lịch tập, tab Giáo án không có → đã thêm banner + làm mới thẻ khi kích hoạt giáo án |
| 2 | Bấm gợi ý: 3 buổi, tạ đơn tại nhà, 45 phút | Bản nháp 3 buổi, 4–5 bài/buổi, chỉ bài không dụng cụ/tạ đơn/dây | |
| 3 | "Chỉnh và lưu", đổi 1 bài, lưu + kích hoạt | Giáo án mới đang dùng | |
| 4 | Mở lại Tập luyện | Nhắc nhở + đánh giá AI hiện ra | |
| 5 | Thoát, mở lại tab | Đánh giá giống hệt (cache), không tốn lượt | |
| 6 | "Đánh giá lại" 3 lần | Lần 3 báo hết lượt làm mới | |
| 7 | Mở Thực đơn ngày trống | Thẻ "AI gợi ý thực đơn" | |
| 8 | Gợi ý 4 bữa, không ăn "hải sản" | Không món hải sản, tổng kcal gần mục tiêu | |
| 9 | Áp dụng | Thực đơn ngày có đủ món; bấm áp dụng lại báo đã áp dụng | |
| 10 | Mở lại Thực đơn hôm nay | Nhắc nhở + đánh giá AI | |
| 11 | Gợi ý riêng bữa tối cho ngày còn trống bữa tối | Chỉ thêm món bữa tối | |
| 12 | Tắt ai-service, mở 2 tab | Nhắc nhở vẫn hiện, phần AI báo tạm thời không dùng được | |

## 11. Hợp đồng JSON (bắt buộc khớp giữa ai-service, backend, mobile)

### 11.1 ai-service `POST /internal/generate` (header `X-Internal-Key`)

Request:
```json
{
  "requestId": "uuid",
  "systemPrompt": "string 1..20000",
  "context": { "...": "object tùy ý, gửi cho model dưới dạng dữ liệu" },
  "task": "string 1..4000 — yêu cầu cụ thể, VD: 'Tạo giáo án 3 buổi...'",
  "responseSchema": { "type": "OBJECT", "...": "OpenAPI-subset schema kiểu Gemini" }
}
```
Response 200: `{"content": {…JSON object đã parse…}, "model": "gemini-2.5-flash", "promptTokens": 123, "completionTokens": 456}`.
Lỗi (cùng kiểu `/internal/chat`, body `{"code": "..."}`): 401 sai key, 504 `AI_TIMEOUT`, 502 `AI_UPSTREAM_ERROR`, 502 `AI_EMPTY_RESPONSE`, 502 `AI_INVALID_JSON` (model trả không parse được thành object). ai-service KHÔNG kiểm nội dung nghiệp vụ, chỉ đảm bảo là JSON object.
Gemini: `response_mime_type="application/json"`, `response_schema=responseSchema`, cùng model/timeout như chat (deadline có thể dài hơn: 40 s).

### 11.2 Backend → mobile

Chung: mọi endpoint cần JWT; lỗi theo format lỗi chuẩn hiện có (`code`, `message`).

`GET /api/v1/ai/insights/training` và `POST /api/v1/ai/insights/training/refresh` → 200:
```json
{
  "domain": "TRAINING",
  "hasActivePlan": true,
  "reminders": [ { "type": "TODAY_SESSION|MISSED_SESSIONS|STREAK|NEW_PR|NO_SCHEDULE_NEXT_WEEK", "message": "Hôm nay: Ngực – Tay sau" } ],
  "evaluation": { "summary": "string", "points": ["string", "string"], "generatedAt": "2026-12-06T08:00:00Z" },
  "evaluationError": null,
  "refreshesLeft": 2,
  "suggestionsLeft": 3,
  "canSuggest": false
}
```
- `hasActivePlan=false` → `evaluation=null`, `canSuggest=true`.
- Nếu gọi AI lỗi (hết quota/AI tắt/upstream) ở GET: vẫn 200, `evaluation=null`, `evaluationError` = `"AI_RATE_LIMITED"|"AI_UNAVAILABLE"|"AI_DISABLED"|"AI_INVALID_OUTPUT"`. Ở POST refresh: lỗi trả HTTP (429/503/422), hết lượt làm mới → 429 `AI_REFRESH_LIMIT`.
- Chưa có hồ sơ sức khỏe → 409 `PROFILE_REQUIRED` (cả GET).

`GET /api/v1/ai/insights/nutrition?date=YYYY-MM-DD` (mặc định hôm nay theo giờ VN) và `POST /api/v1/ai/insights/nutrition/refresh` (body `{"date": "..."}`, chỉ chấp nhận hôm nay, khác → 422 `VALIDATION_ERROR`) → cùng shape, `domain: "NUTRITION"`, `hasActivePlan` = ngày đó đã có ≥1 món; reminder type: `MISSING_MEAL|KCAL_LOW|KCAL_HIGH|PROTEIN_LOW`. Chỉ tự đánh giá khi date = hôm nay và có món; ngày khác → `evaluation=null`, `evaluationError=null`. `canSuggest` = ngày đó còn ít nhất một bữa (BREAKFAST/LUNCH/DINNER) trống.

`POST /api/v1/ai/program-suggestions`:
```json
{ "daysPerWeek": 3, "equipment": "GYM|DUMBBELL_HOME|BODYWEIGHT", "sessionMinutes": 45, "clientRequestId": "uuid" }
```
→ 200:
```json
{
  "id": "uuid",
  "name": "Toàn thân 3 buổi – tạ đơn",
  "description": "string",
  "rationale": "string ≤600 — vì sao chọn như vậy",
  "days": [
    { "name": "Buổi A – Thân trên", "exercises": [
      { "exerciseId": "uuid", "exerciseName": "Đẩy tạ đơn", "thumbnailUrl": "/media/..." , "muscleGroup": "CHEST", "targetSets": 3, "targetReps": 10, "restSeconds": 90 }
    ] }
  ],
  "suggestionsLeft": 2
}
```
Gửi lặp cùng `clientRequestId` → trả lại đúng kết quả đã lưu (200), không gọi AI. Có giáo án đang dùng vẫn cho gợi ý (app chỉ hiện nút khi chưa có). Hết lượt → 429 `AI_SUGGESTION_LIMIT`.

`POST /api/v1/ai/meal-suggestions`:
```json
{ "date": "2026-12-06", "mealTypes": ["DINNER"], "mealsPerDay": 4, "avoid": "hải sản", "clientRequestId": "uuid" }
```
`mealTypes` bỏ trống = cả ngày theo `mealsPerDay` (3 → BREAKFAST/LUNCH/DINNER; 4 → thêm SNACK; mặc định 3). `date` từ hôm nay đến +7 ngày.
→ 200:
```json
{
  "id": "uuid",
  "date": "2026-12-06",
  "rationale": "string",
  "meals": [
    { "mealType": "BREAKFAST", "items": [
      { "foodId": "uuid", "foodName": "Phở bò", "imageUrl": "https://...", "servings": 1.0, "kcal": 450.0, "protein": 25.0, "carbs": 55.0, "fat": 12.0 }
    ] }
  ],
  "totals": { "kcal": 2100.0, "protein": 120.0, "carbs": 250.0, "fat": 60.0 },
  "target": { "kcal": 2200.0, "protein": 130.0, "carbs": 260.0, "fat": 65.0 },
  "applied": false,
  "suggestionsLeft": 2
}
```
`POST /api/v1/ai/meal-suggestions/{id}/apply` (body rỗng) → 200 `MealPlanView` (shape giống `GET /api/v1/meal-plans?date=`). Đã áp dụng → 409 `SUGGESTION_ALREADY_APPLIED`; của user khác / không tồn tại → 404 `NOT_FOUND`; món đã bị ẩn → 422 `FOOD_INACTIVE`.

Lỗi chung của gợi ý: 409 `PROFILE_REQUIRED`, 429 `AI_RATE_LIMITED` (hạn mức AI hằng ngày chung với chat), 503 `AI_UNAVAILABLE`, 503 `AI_DISABLED`, 422 `AI_INVALID_OUTPUT`, 400/422 `VALIDATION_ERROR` cho input sai.

## 12. Ghi chú triển khai backend

- Hợp đồng §11.2: **không lệch**. Code: `backend/.../ai/insight/` (controller, `InsightService`, `ProgramSuggestionService`, `MealSuggestionService`, `StructuredGenerator`, `AiQuota`, `AiInsightStore`), `AiClient.generate` + `HttpAiClient` (timeout 45 s), migration `V18__create_ai_insights.sql`.
- V18 thêm 2 cột so với §7: `error_code` (mã lỗi khi FAILED) và `ai_call_count` (số lần AI đã phản hồi, kể cả lần gọi lại) để đếm hạn mức ngày chung với chat. Chat (`/coach/chat`) nay cũng tính các lần gọi này vào `ai.per-day` (vẫn trả mã cũ `RATE_LIMITED`).
- Lỗi ai-service `AI_INVALID_JSON` được coi như AI trả sai (tính 1 lượt, gọi lại kèm lý do). Timeout/upstream → `AI_UNAVAILABLE`, không tính lượt. Lần gọi lại chỉ chạy nếu còn lượt AI trong ngày.
- Gợi ý lỗi (422/503) không lưu `clientRequestId` nên app gửi lại cùng mã được; `clientRequestId` đã dùng cho loại gợi ý khác → 409 `CLIENT_REQUEST_ID_REUSED`. `sessionMinutes` sai, `mealsPerDay` khác 3/4, `date` ngoài [hôm nay, +7] → 400 `VALIDATION_ERROR`.
- GET đánh giá: nếu hôm nay AI đã trả sai 2 lần (`AI_INVALID_OUTPUT`) thì không tự gọi lại mỗi lần mở tab, chỉ "Đánh giá lại" mới gọi. POST refresh khi không đủ điều kiện (chưa có giáo án / ngày chưa có món) trả như GET, không gọi AI. Nhắc nhở thực đơn chỉ có khi `date` = hôm nay.
- Ứng viên món: bỏ món `DEMO`; bữa phụ = danh mục chè/kem, bánh kẹo, trứng-sữa, trái cây, giải khát, các loại bánh. "Không ăn" so khớp theo từ không dấu trên `name_search`, có mở rộng "hải sản" (tôm, cua, mực, ốc…, cả danh mục ngao ốc), "thịt heo/lợn", "thịt bò" (có thể loại nhầm món có chữ "bơ").
- Tỉ lệ kcal theo bữa: 3 bữa 25/37,5/37,5 %; 4 bữa 25/32,5/32,5/10 %. `target` trong response = mục tiêu ngày × tổng tỉ lệ các bữa được gợi ý.
- Hạn chế: hai GET đồng thời lần đầu trong ngày có thể cùng gọi AI (cả hai đều tính lượt); kiểm hạn mức không khóa nên request song song có thể vượt 1–2 lượt.

## 13. Kiểm chứng (2026-12-06, phiên chính)

- Test: backend 235/235 (gồm sửa bộ lọc "không ăn" giữ dấu: "bò" không loại "bơ", "lợn" không loại "lớn", "cua" không khớp "của"), ai-service 58/58, mobile 179/179, `flutter analyze` sạch.
- Gemini thật (`gemini-3.5-flash-lite`, tài khoản phonea, qua backend): đánh giá tập luyện 2,8 s (nhắc nhở bỏ 1 buổi + chưa xếp lịch tuần tới; nhận xét đúng 3 buổi/28 ngày, PR hít đất); gợi ý giáo án 3 buổi tạ đơn tại nhà 45 phút 2,6 s (4 bài/buổi, đúng dụng cụ); gợi ý thực đơn 4 bữa, không hải sản 3,4 s (tổng 2 335 kcal / mục tiêu 2 065, lệch +13 % < ngưỡng chỉnh 15 %).
- Nhận xét: mỗi bữa thường chỉ 1 món; ngưỡng ±15 % hơi rộng với mục tiêu giảm cân — cân nhắc hạ còn 10 % nếu demo thấy lệch nhiều. Một điểm đánh giá khuyên "trao đổi với huấn luyện viên" (prompt có thể chỉnh).
- APK debug mới đã cài lên điện thoại; test tay §10 chưa chạy.
