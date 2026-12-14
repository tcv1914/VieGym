# 48. Đánh giá sức khỏe tổng hợp (AI)

## 1. Lý do

Trước đây tab Tập luyện và tab Thực đơn mỗi tab có một đánh giá AI riêng (docs/45). Hai đánh giá nhìn từng mảng, dễ lặp ý và tốn hạn mức AI. Nay gộp thành MỘT đánh giá sức khỏe dựa trên lịch sử tập, việc ăn uống hằng ngày và dữ liệu người dùng (hồ sơ, cân nặng). Tab Tập luyện và Thực đơn chỉ còn nhắc nhở (tính bằng luật, không gọi AI) và nút gợi ý giáo án / thực đơn.

## 2. API

Cần JWT. Chưa có hồ sơ sức khỏe: 409 `PROFILE_REQUIRED` (giống training).

- `GET /api/v1/ai/insights/health`: trả đánh giá của hôm nay; chưa có thì tự gọi AI 1 lần (nếu đủ điều kiện).
- `POST /api/v1/ai/insights/health/refresh`: đánh giá lại (không body).
- `GET /api/v1/ai/insights/training`, `GET /api/v1/ai/insights/nutrition?date=`: giữ nguyên, nhưng KHÔNG bao giờ gọi AI.
- Đã bỏ `POST /insights/training/refresh`, `POST /insights/nutrition/refresh` và `NutritionRefreshRequest`.

Response (`InsightView`, mọi domain cùng dạng):

```json
{
  "domain": "HEALTH",
  "hasActivePlan": true,
  "reminders": [],
  "evaluation": {"summary": "...", "points": ["...", "..."], "generatedAt": "2026-12-13T03:00:00Z"},
  "evaluationError": null,
  "refreshesLeft": 2,
  "suggestionsLeft": 0,
  "canSuggest": false
}
```

Với HEALTH: `hasActivePlan` = có dữ liệu để đánh giá (`hasData`), `reminders` luôn rỗng, `canSuggest` = false, `suggestionsLeft` = 0. `evaluationError` (chỉ ở GET): `AI_RATE_LIMITED`, `AI_UNAVAILABLE`, `AI_DISABLED`, `AI_INVALID_OUTPUT`. Với TRAINING/NUTRITION: `evaluation` = null, `evaluationError` = null, `refreshesLeft` = 0; `reminders`, `canSuggest`, `suggestionsLeft` như cũ.

## 3. Context gửi AI

`InsightDataLoader.health(userId)` (read-only, REPEATABLE_READ), "hôm nay" theo múi giờ user. Không gửi email, họ tên, id.

- `today`, `weekday`, `profile` (giới tính, tuổi, chiều cao, cân nặng hồ sơ, mức vận động, mục tiêu), `targets` (kcal, đạm, bột đường, béo).
- `training`: `stats` (28 ngày: số buổi, lịch hoàn thành / bỏ lỡ, chuỗi, kỷ lục mới, khối lượng theo tuần, set theo nhóm cơ) và `activeProgramName` (null nếu không có giáo án).
- `nutrition`: `last7Days` (số ngày có ghi, trung bình kcal/đạm/bột đường/béo), `daysWithPlan`, `plannedEntries`, `eatenEntries` (món có `eaten_at`) trong 7 ngày, `todayTotals`.
- `weight`: `logs` (ngày + kg, 30 ngày, tăng dần; rỗng nếu không có), `latestKg`, `changeKg` (mới nhất trừ đầu tiên; null nếu không có log).

`hasData` = có buổi tập trong 28 ngày HOẶC có món trong thực đơn 7 ngày HOẶC có cân nặng trong 30 ngày. Không có dữ liệu: `evaluation` = null và không gọi AI. Prompt `EVALUATION_HEALTH`: summary tối đa 400 ký tự, tối đa 3 ý (mỗi ý tối đa 150 ký tự), phải nói rõ phần nào thiếu dữ liệu.

## 4. Cache và hạn mức

Giữ nguyên quy tắc docs/45: 1 lần tự động mỗi ngày (kết quả lưu `ai_insights`, domain `HEALTH`, kind `EVALUATION`), tối đa 2 lần làm mới mỗi ngày (vượt: 429 `AI_REFRESH_LIMIT`), mỗi lần gọi tính vào hạn mức AI chung (`AiQuota`), lỗi AI không tốn lượt; AI trả sai định dạng 2 lần trong ngày thì GET không tự gọi lại. Gọi AI nằm ngoài giao dịch DB.

## 5. Migration V23

`V23__ai_insights_health_domain.sql`: xóa và tạo lại `ck_ai_insights_domain` để cho phép `'HEALTH'` cùng `'TRAINING'`, `'NUTRITION'`. Các dòng EVALUATION cũ của TRAINING/NUTRITION vẫn nằm trong bảng, không còn dùng.

## 6. Thay đổi so với docs/45

- §3, §4, §6 (đánh giá theo domain, làm mới theo domain): chuyển sang domain HEALTH; training/nutrition không còn đánh giá.
- Bỏ hai endpoint refresh cũ và các prompt `EVALUATION_TRAINING` / `EVALUATION_NUTRITION`.
- Gợi ý giáo án, gợi ý thực đơn và nhắc nhở không đổi.

## 6a. Tắt hạn mức lượt AI (2026-12-13)

`viegym.ai.limits-enabled` (env `AI_LIMITS_ENABLED`, mặc định **false**). Khi tắt: bỏ giới hạn chat theo phút/ngày,
hạn mức ngày chung (AiQuota), 2 lần đánh giá lại và 3 gợi ý/ngày; API trả `refreshesLeft`/`suggestionsLeft` = **-1**
(app hiện "Đánh giá lại" / "Tạo lại" không kèm số lượt). Bật lại: `AI_LIMITS_ENABLED=true`. Test chạy với hạn mức bật
(`src/test/resources/config/application.yaml`). Giới hạn của Gemini free tier (phía Google) vẫn còn: khi hết, API báo
AI_UNAVAILABLE / AI_RATE_LIMITED từ ai-service.

## 7. Test tay (Android, tài khoản phonea)

| # | Bước | Mong đợi | Kết quả |
|---|---|---|---|
| 1 | Mở tab Sức khỏe | Thẻ "Đánh giá sức khỏe AI" nằm dưới thẻ năng lượng & BMI, hiện khung chờ rồi ra nhận xét | |
| 2 | Đọc nhận xét | Có nói về tập luyện, ăn uống (món đã ăn) và cân nặng; tối đa 3 gợi ý | |
| 3 | Thoát tab rồi mở lại | Nhận xét giữ nguyên, giờ "cập nhật" không đổi (không gọi AI lại) | |
| 4 | Bấm "Đánh giá lại (còn 2)" | Có nhận xét mới, nút còn 1 | |
| 5 | Kéo xuống để làm mới tab Sức khỏe | Thẻ tải lại, vẫn là nhận xét mới nhất | |
| 6 | Mở tab Lịch tập | Thẻ "Huấn luyện viên AI" chỉ còn nhắc nhở (bỏ buổi, PR, lịch tuần tới), không còn khung đánh giá và nút "Đánh giá lại" | |
| 7 | Mở tab Thực đơn (hôm nay) | Chỉ còn nhắc nhở và nút "AI gợi ý thực đơn" nếu còn bữa trống; không còn đánh giá | |
| 8 | Tài khoản chưa có buổi tập, thực đơn hay cân nặng nào (đăng ký mới + điền hồ sơ) | Thẻ sức khỏe báo "Chưa đủ dữ liệu để đánh giá…" | |
| 9 | Ghi 1 cân nặng rồi quay lại tab Sức khỏe, kéo làm mới | Thẻ ra nhận xét (chỉ có cân nặng vẫn đủ điều kiện) | |
| 10 | Bấm "Đánh giá lại" 3 lần liền | Nút không ghi số lượt, cả 3 lần đều ra nhận xét mới (không còn "Hết lượt") | |
