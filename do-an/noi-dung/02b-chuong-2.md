## 2.4. Biểu đồ lớp thực thể

Các lớp thực thể nằm trong các gói `entity` của backend và ánh xạ một-một với bảng trong cơ sở dữ liệu. Để biểu đồ dễ đọc, em chia thành bốn nhóm: tài khoản và sức khỏe, luyện tập, dinh dưỡng, AI và quản trị; riêng phần AI gợi ý và kho tri thức không có lớp thực thể JPA nên được trình bày bằng biểu đồ lớp thiết kế ở mục cuối. Mọi lớp đều có thuộc tính khóa chính `id` kiểu UUID; các thuộc tính thời gian `createdAt`, `updatedAt` được lược bớt ở một số lớp để hình gọn hơn.

### 2.4.1. Nhóm tài khoản và sức khỏe

Lớp `User` là trung tâm: một người dùng có nhiều phiên đăng nhập `AuthSession`, mỗi phiên có nhiều `RefreshToken`, và có thể có nhiều mã đặt lại mật khẩu `PasswordResetToken`. Mỗi người dùng có tối đa một `HealthProfile` và một `NutritionTarget` (kết quả tính của `HealthCalculator` từ hồ sơ), đồng thời có nhiều bản ghi cân nặng `WeightLog`.

![Hình: Biểu đồ lớp nhóm tài khoản và sức khỏe](diagrams/lop-tai-khoan-suc-khoe.png)

**Cập nhật ở phiên bản v2.** Hình trên vẽ theo v1. Ở v2 (đợt 3 và 4), `User` có thêm nhà cung cấp đăng nhập (`authProvider`, `providerSubject`), thời điểm xác thực email, lần đăng nhập gần nhất và trạng thái PENDING cho tài khoản chưa xác thực OTP; `RefreshToken` và `AuthSession` có thêm đối tượng sử dụng (`audience`: MOBILE_USER hoặc ADMIN_WEB), trạng thái và mã băm CSRF; lớp `OtpCode` thay `PasswordResetToken` và dùng chung cho đăng ký và đặt lại mật khẩu. Lớp `UserProfile` lưu tên hiển thị, múi giờ và ngôn ngữ. `HealthProfile` đổi thành giới tính, giới tính dùng để tính, cân nặng mục tiêu, kinh nghiệm tập, trạng thái và lý do tính chưa đủ (`calculationStatus`, `incompleteReason`); `NutritionTarget` được tạo lại theo đặc tả; `WeightLog` dùng ngày ghi `loggedDate`.

### 2.4.2. Nhóm luyện tập

Thư viện `Exercise` được dùng chung. `WorkoutProgram` là giáo án, có thể là giáo án mẫu (`template`, không thuộc người dùng nào) hoặc giáo án của người dùng sao chép từ mẫu. Một giáo án gồm các buổi `WorkoutDay`, mỗi buổi gồm các bài `WorkoutExercise` với số hiệp, số lần lặp và thời gian nghỉ mục tiêu. Người dùng xếp `WorkoutSchedule` cho từng buổi theo ngày; khi tập xong, `WorkoutLog` ghi lại kết quả gồm các bài `WorkoutLogExercise` và từng hiệp `WorkoutSetLog`. Các thuộc tính có hậu tố `Snapshot` lưu lại tên buổi, tên giáo án và tên bài tại thời điểm ghi để lịch sử không đổi khi danh mục bị sửa. Từ đợt v1.1, `WorkoutLog` có thể không gắn lịch (buổi tập tự do, khi đó bắt buộc có `clientRequestId` để chống gửi lặp) và có `revision` để kiểm tra xung đột khi sửa, xóa. Từ đợt v1.4, `WorkoutProgram` có `deletedAt` để xóa mềm. Kỷ lục cá nhân không có lớp riêng mà được `WorkoutStatsService` tính lúc đọc từ `WorkoutSetLog`.

![Hình: Biểu đồ lớp nhóm luyện tập](diagrams/lop-luyen-tap.png)

**Cập nhật ở phiên bản v2.** Hình trên vẽ theo v1. Ở v2 (đợt 1 và 2), thư viện bài tập có thêm `Equipment` và `MuscleGroup` nối với `Exercise` qua bảng quan hệ (một bài có nhiều nhóm cơ chính hoặc phụ và nhiều thiết bị); `Exercise` có thêm mã định danh dạng chuỗi, tên tiếng Việt, kiểu vận động và độ hiển thị. Ở đợt 5, `WorkoutSchedule` có trạng thái PLANNED, COMPLETED, MISSED, CANCELLED; lớp `WorkoutSession` biểu diễn buổi tập đang diễn ra và nối một-một với `WorkoutLog` khi kết thúc; `PersonalRecord` và `PersonalRecordEvent` lưu kỷ lục hiện tại và lịch sử phá kỷ lục. `WorkoutLog` không còn mã yêu cầu của máy khách và số hiệu chỉnh vì không còn sửa tay. ERD của phần này ở v2 xem tại mục 2.6.3.

### 2.4.3. Nhóm dinh dưỡng

`FoodCategory` phân loại `Food`. Mỗi món có giá trị dinh dưỡng trên một khẩu phần, nhãn chất lượng dữ liệu `dataQuality` (SOURCED, ESTIMATED, DEMO) và số hiệu chỉnh `revision`. Người dùng có một `MealPlan` cho mỗi ngày, gồm các `MealEntry`. Mỗi `MealEntry` vừa tham chiếu món ăn vừa sao chụp giá trị dinh dưỡng tại thời điểm thêm, nên thực đơn đã lập không bị thay đổi khi quản trị viên sửa số liệu món ăn.

![Hình: Biểu đồ lớp nhóm dinh dưỡng](diagrams/lop-dinh-duong.png)

**Kế hoạch đợt 6.** `MealEntry` đổi số khẩu phần thành hệ số khẩu phần (`servingMultiplier`), thêm khối lượng nhập (`inputAmount`, `inputUnit`) và thứ tự bữa phụ; `MealPlan` thêm bản chụp mục tiêu dinh dưỡng của ngày; có thêm `MealTemplate` cho mẫu thực đơn. Chưa có hình lớp riêng cho các thay đổi này.

### 2.4.4. Nhóm AI và quản trị

`AiConversation` là một cuộc hội thoại gồm nhiều `AiMessage` (vai trò USER hoặc ASSISTANT). `AiChatRequest` theo dõi từng lượt hỏi: trạng thái xử lý, mã lỗi, số lần thử, model và số token; mỗi yêu cầu trỏ tới đúng một câu hỏi và có thể trỏ tới một câu trả lời. `AiMessageSource` ghi các đoạn tri thức đã đưa vào lời nhắc của một câu trả lời (thứ hạng, độ tương đồng, có được trích dẫn hay không). `AuditLog` ghi lại các thao tác của quản trị viên trên món ăn, bài tập và tài khoản.

![Hình: Biểu đồ lớp nhóm AI và quản trị](diagrams/lop-ai-quan-tri.png)

**Cập nhật ở phiên bản v2.** Lớp `AuditLog` ở đợt 3 được thay bằng bảng nhật ký kiểm toán mới (`audit_logs`) ghi cả sự kiện bảo mật, có vai trò người thực hiện, kết quả, tóm tắt thay đổi đã che dữ liệu nhạy cảm, mã tương quan và địa chỉ IP. Kế hoạch đợt 6 thêm `Notification`, `NotificationPreference`, `AiConsentSetting` và `AiConsentHistory`.

### 2.4.5. Nhóm lớp xử lý AI gợi ý và kho tri thức

Bảng `ai_insights` và `kb_chunks` được đọc ghi trực tiếp bằng `JdbcTemplate` (qua `AiInsightStore` và `KnowledgeRetriever`) nên không có lớp thực thể. Hình dưới đây là biểu đồ lớp thiết kế của gói `ai.insight` cùng hai lớp dùng chung. `AiInsightController` nhận yêu cầu và chuyển cho ba service: `InsightService` (nhắc nhở và đánh giá, nhắc nhở do `InsightReminders` tính bằng quy tắc), `ProgramSuggestionService` và `MealSuggestionService` (gợi ý và áp dụng). Cả ba dùng `StructuredGenerator` để gọi AI sinh JSON, kiểm tra và gọi lại khi sai; `AiQuota` đếm hạn mức AI hằng ngày chung với chatbot; `AiInsightStore` lưu đánh giá và bản nháp. `AiClient` là giao diện gọi `ai-service`, có ba phương thức tương ứng ba endpoint nội bộ; khi kiểm thử được thay bằng bản giả.

![Hình: Biểu đồ lớp thiết kế phần AI gợi ý và kho tri thức](diagrams/lop-ai-goi-y.png)

## 2.5. Biểu đồ tuần tự

Các biểu đồ dưới đây mô tả luồng xử lý của những chức năng chính và được tổ chức theo đúng các use case ở mục 2.2 và kịch bản ở mục 2.3: mỗi mục ứng với một kịch bản; kịch bản gồm nhiều use case thành phần thì có nhiều biểu đồ. Mỗi biểu đồ theo mô hình màn hình (Flutter hoặc React) gọi Controller, Controller gọi Service, Service gọi Repository; tên lớp lấy từ mã nguồn thực tế. Thông điệp từ màn hình tới Controller ghi rõ API REST được gọi (phương thức HTTP và đường dẫn), nhờ vậy mỗi API được đặt trong đúng ngữ cảnh sử dụng của nó; các nhánh `alt` thể hiện những trường hợp lỗi chính cùng mã lỗi trả về.

Các API của backend có chung một số quy ước. Đường dẫn có tiền tố `/api/v1`, dữ liệu là JSON mã hóa UTF-8 với tên trường kiểu camelCase; các API trong phần này đều yêu cầu access token của người dùng đã đăng nhập. Mọi lỗi được trả về cùng một định dạng gồm `code` (mã lỗi máy đọc được, ví dụ `VALIDATION_ERROR`, `NOT_FOUND`), `message` (thông báo tiếng Việt), `timestamp` và `path`, lỗi dữ liệu đầu vào có thêm `fieldErrors`. Mã HTTP được dùng thống nhất: 400 cho dữ liệu sai, 401 khi chưa xác thực, 403 khi thiếu quyền hoặc tài khoản bị khóa, 404 khi không tìm thấy hoặc không thuộc người dùng, 409 khi xung đột trạng thái, 422 khi tham chiếu không dùng được, 429 khi vượt giới hạn tần suất, 502 và 504 khi dịch vụ AI lỗi hoặc quá thời gian. Các API trả danh sách lớn phân trang bằng tham số `page` và `size`; các API theo khoảng ngày dùng `from` và `to`.

### 2.5.1. Nhóm chức năng luyện tập

#### a. Xây dựng giáo án tập luyện

Kịch bản này gồm 4 use case thành phần, mỗi use case được mô tả bằng một biểu đồ tuần tự dưới đây.

**Tra cứu bài tập**

API sử dụng: `GET /api/v1/exercise-filters`, `GET /api/v1/exercises` và `GET /api/v1/exercises/{id}`.

Khi mở thư viện, `ExerciseListPage` gọi `GET /api/v1/exercise-filters` để lấy danh mục nhóm cơ, dụng cụ và độ khó cho bảng lọc, sau đó gọi `GET /api/v1/exercises` với các tham số `keyword`, `muscleGroup`, `equipment`, `difficulty`, `page`, `size`. `ExerciseService.search` kiểm tra `page` không âm, `size` từ 1 đến 100 và từ khóa tối đa 100 ký tự sau khi chuẩn hóa; sai thì trả `400 VALIDATION_ERROR`.

![Hình: Biểu đồ tuần tự chức năng tra cứu bài tập](diagrams/td-tra-cuu-bai-tap.png)

Kết quả chỉ gồm các bài đang hoạt động, sắp theo tên đã chuẩn hóa. Khi người dùng chọn một bài, `ExerciseDetailPage` gọi `GET /api/v1/exercises/{id}`; `ExerciseService.get` trả `404 NOT_FOUND` nếu bài không tồn tại hoặc đã bị ẩn.

**Tạo giáo án từ mẫu hoặc tự soạn và kích hoạt**

API sử dụng: `GET /api/v1/workout-programs?scope=templates`, `POST /api/v1/workout-programs` và `POST /api/v1/workout-programs/{id}/activate`.

`TemplateListPage` gọi `GET /api/v1/workout-programs?scope=templates` để lấy danh sách giáo án mẫu. Người dùng có hai cách tạo giáo án, đều qua `POST /api/v1/workout-programs`: `ProgramDetailPage` gửi `templateId` để sao chép một mẫu, hoặc `ProgramFormPage` gửi tên và các buổi tập để tự tạo. `WorkoutProgramService.create` khóa hàng người dùng rồi từ chối bằng `409 INVALID_STATE` nếu người dùng đã có đủ 20 giáo án.

![Hình: Biểu đồ tuần tự chức năng tạo giáo án và kích hoạt](diagrams/td-tao-giao-an.png)

Nhánh sao chép trả `404 NOT_FOUND` nếu mẫu không tồn tại và `422 EXERCISE_INACTIVE` nếu mẫu chứa bài đã bị ẩn; nhánh tự tạo kiểm tra nội dung và trả `400 VALIDATION_ERROR` hoặc `422 EXERCISE_INACTIVE`. Việc kích hoạt đi qua `POST /api/v1/workout-programs/{id}/activate`: giáo án mẫu bị từ chối bằng `403 FORBIDDEN`, giáo án không thuộc người dùng hoặc đã xóa trả `404 NOT_FOUND`; trường hợp hợp lệ, giáo án đang dùng cũ được tắt và giáo án mới được bật.

**AI gợi ý giáo án**

API sử dụng: `POST /api/v1/ai/program-suggestions` để nhận bản nháp; bản nháp được lưu qua `POST /api/v1/workout-programs` có sẵn. Backend gọi endpoint nội bộ `POST /internal/generate`.

Người dùng chọn số buổi, dụng cụ và thời lượng trên `ProgramSuggestionSheet`. `ProgramSuggestionService.suggest` trước hết tìm kết quả cũ theo `clientRequestId` để gửi lặp không tốn lượt, sau đó kiểm tra lượt gợi ý trong ngày (3 lần) và hạn mức AI chung, rồi lọc ứng viên từ thư viện bài tập.

![Hình: Biểu đồ tuần tự chức năng AI gợi ý giáo án](diagrams/td-goi-y-giao-an.png)

`StructuredGenerator` gọi `/internal/generate` với lược đồ JSON và một hàm kiểm tra; nếu kết quả vi phạm ràng buộc thì gọi lại một lần kèm danh sách lỗi. Mỗi lần AI phản hồi được ghi vào cột `ai_call_count` để tính hạn mức. Bản nháp trả về có cùng cấu trúc với yêu cầu tạo giáo án nên ứng dụng chỉ cần mở `ProgramFormPage` với dữ liệu nháp; việc lưu đi qua đúng `POST /workout-programs` và các kiểm tra sẵn có, không có endpoint áp dụng riêng.

**Xóa giáo án**

API sử dụng: `DELETE /api/v1/workout-programs/{id}`.

Trên `ProgramDetailPage`, người dùng chọn xóa và xác nhận. `WorkoutProgramService.delete` khóa hàng `users` như mọi thao tác ghi giáo án, rồi chỉ tìm giáo án của chính người dùng chưa bị xóa; giáo án mẫu hoặc của người khác trả `404 NOT_FOUND`.

![Hình: Biểu đồ tuần tự chức năng xóa giáo án](diagrams/td-xoa-giao-an.png)

Nếu chưa có lịch nào trỏ vào các buổi của giáo án, dịch vụ xóa hẳn và nhờ khóa ngoại `ON DELETE CASCADE` xóa luôn buổi và bài. Nếu đã có lịch, xóa hẳn sẽ làm mất dấu vết lịch sử nên dịch vụ chọn xóa mềm: hủy các lịch `SCHEDULED`, đặt `deleted_at` và tắt `is_active`. Mọi truy vấn giáo án của người dùng đều lọc `deleted_at IS NULL`, nên giáo án đã xóa biến mất khỏi ứng dụng nhưng lịch đã tập và nhật ký vẫn hiển thị đúng tên cũ.

**Cập nhật ở phiên bản v2.** Tra cứu bài tập dùng `GET /api/v1/exercises` với các tham số `q`, `muscleGroupId`, `equipmentId`, `difficulty`, `compatibleWithMyEquipment` và `sort`; `GET /api/v1/exercises/{id}/alternatives` trả bài thay thế. Giáo án có thêm `GET /api/v1/workout-programs/templates` và `POST /api/v1/workout-programs/templates/{id}/copy` để dùng mẫu, và mọi phản hồi theo phong bì thống nhất. Các biểu đồ tuần tự dưới đây vẽ theo v1.

#### b. Lập lịch tập tuần

API sử dụng: `POST /api/v1/workout-schedules` để xếp lịch; `GET /api/v1/workout-schedules` (tham số `from`, `to`) để hiển thị lịch tuần; `PUT /api/v1/workout-schedules/{id}` để dời hoặc hủy lịch.

Từ `ScheduleFormPage`, người dùng chọn một buổi trong giáo án của mình, ngày và giờ tập. `WorkoutScheduleService.create` chỉ chấp nhận buổi thuộc giáo án của chính người dùng; buổi của người khác hoặc của giáo án mẫu bị trả `404 NOT_FOUND`, buổi đã bị gỡ khỏi giáo án trả `409 INVALID_STATE`.

![Hình: Biểu đồ tuần tự chức năng lập lịch tập](diagrams/td-lich-tap.png)

Dịch vụ cũng không cho xếp lịch vào ngày đã qua, không cho quá 5 buổi một ngày và từ chối nếu buổi chứa bài tập đã bị ẩn. Lịch mới có trạng thái `SCHEDULED` và hiển thị trên `ScheduleWeekPage`.

**Cập nhật ở phiên bản v2.** Lịch có thêm trạng thái PLANNED và MISSED như đã nêu ở mục 2.3; xếp lịch theo thứ trong tuần và hủy lịch trước hạn dùng cùng nhóm API `/workout-schedules`.

#### c. Thực hiện và ghi buổi tập

API sử dụng: `POST /api/v1/workout-logs` để ghi buổi tập (theo lịch hoặc tự do); `GET /api/v1/workout-logs` và `GET /api/v1/workout-logs/{id}` để xem lịch sử và chi tiết.

Sau khi tập, người dùng nhập số hiệp, số lần lặp và mức tạ trên `LogFormPage`. `WorkoutLogService.create` khóa người dùng và khóa dòng lịch tập, rồi lưu `WorkoutLog` cùng các bài và hiệp, đồng thời chuyển trạng thái lịch sang `COMPLETED` trong cùng giao dịch.

![Hình: Biểu đồ tuần tự chức năng ghi buổi tập](diagrams/td-ghi-buoi-tap.png)

Trường hợp lịch đã có kết quả ghi (người dùng bấm hai lần hoặc gửi lại sau khi mất mạng), dịch vụ không tạo bản ghi thứ hai mà trả `409 WORKOUT_ALREADY_LOGGED` kèm `workoutLogId` của bản ghi hiện có để ứng dụng mở ra. Việc chống ghi lặp còn được bảo vệ ở mức cơ sở dữ liệu bằng ràng buộc UNIQUE trên `workout_logs.schedule_id`. Lịch đã hủy hoặc chưa tới ngày tập trả `409 INVALID_STATE`.

**Buổi tập trực tiếp (phiên bản v2).** API sử dụng: `POST /api/v1/workout-sessions/{scheduleId}/start`, `GET /api/v1/workout-sessions/active`, `GET /api/v1/workout-sessions/{id}`, `POST /api/v1/workout-sessions/{id}/pause`, `/resume`, `/finish` và `/discard`. Hai mục ghi tay ở trên (`POST /workout-logs` và biểu đồ tuần tự ghi buổi tập) là của v1 và đã được gỡ ở v2.

`WorkoutSessionService.start` khóa dòng lịch và kiểm tra người dùng chưa có buổi đang tập, nếu có trả 409 `ACTIVE_SESSION_EXISTS` kèm mã buổi đang tập. `finish` nhận danh sách hiệp, tính thời lượng, khối lượng, năng lượng ước tính và kỷ lục rồi tạo nhật ký, chuyển lịch sang COMPLETED trong cùng giao dịch; gửi lặp cùng `Idempotency-Key` trả lại kết quả cũ. Hình dưới đây là biểu đồ tuần tự của luồng này.

![Hình: Biểu đồ tuần tự chức năng buổi tập trực tiếp (v2)](diagrams/td-buoi-tap-truc-tiep.png)

#### d. Theo dõi kết quả tập luyện

Kịch bản này gồm 3 use case thành phần, mỗi use case được mô tả bằng một biểu đồ tuần tự dưới đây.

**Xem kỷ lục cá nhân và biểu đồ tiến bộ**

API sử dụng: `GET /api/v1/workout-records` và `GET /api/v1/exercises/{exerciseId}/progress`.

`RecordsPage` gọi `GET /api/v1/workout-records`; `WorkoutStatsService.records` tính kỷ lục ngay lúc đọc bằng một truy vấn gom nhóm theo từng bài và loại kỷ lục: tạ nặng nhất (`MAX_WEIGHT`), 1RM ước tính (`EST_1RM`) và số lần nhiều nhất (`MAX_REPS`). Vì không có bảng kỷ lục riêng nên sửa hay xóa buổi tập không cần cập nhật thêm dữ liệu nào.

![Hình: Biểu đồ tuần tự chức năng xem kỷ lục cá nhân và biểu đồ tiến bộ](diagrams/td-ky-luc-tien-bo.png)

Phần tiến bộ trong `ExerciseDetailPage` gọi `GET /api/v1/exercises/{exerciseId}/progress` với `from`, `to` (mặc định 90 ngày). Dịch vụ trả `400 VALIDATION_ERROR` nếu `from` sau `to` hoặc khoảng ngày vượt 366 ngày, `404 NOT_FOUND` nếu không có bài tập; trường hợp hợp lệ, mỗi buổi tập cho một điểm gồm tạ lớn nhất, 1RM ước tính, khối lượng, số lần và số hiệp, xếp tăng dần theo ngày.

**Xem lịch tháng và chuỗi ngày tập**

API sử dụng: `GET /api/v1/workout-calendar?month=YYYY-MM`; khi chọn một ngày, ứng dụng gọi thêm `GET /api/v1/workout-schedules` và `GET /api/v1/workout-logs` với `from = to =` ngày đó.

`MonthCalendarPage` gọi `GET /workout-calendar?month=YYYY-MM`. `WorkoutCalendarService` đếm số buổi đã ghi và số lịch theo trạng thái bằng hai truy vấn gom nhóm theo ngày, sau đó tính chuỗi ngày tập bằng cách duyệt các ngày tập riêng biệt tới hôm nay.

![Hình: Biểu đồ tuần tự chức năng xem lịch tháng và chuỗi ngày tập](diagrams/td-lich-thang.png)

Phương thức `streak(userId)` được `DashboardService` gọi lại để hiển thị chuỗi trên màn Tổng quan, nhờ đó hai màn luôn cùng một con số. "Hôm nay" được xác định theo múi giờ của người dùng và lấy từ `Clock` để kiểm thử được các trường hợp ranh giới ngày.

**Sửa và xóa buổi tập đã ghi**

API sử dụng: `DELETE /api/v1/workout-logs/{id}?revision=N` để xóa; `PUT /api/v1/workout-logs/{id}` để sửa.

Sửa và xóa buổi tập dùng khóa lạc quan bằng cột `revision`. Khi xóa, `LogDetailPage` gửi `DELETE /workout-logs/{id}?revision=N`; `WorkoutLogService.delete` khóa người dùng, nhật ký và lịch liên quan theo cùng thứ tự với thao tác ghi để tránh khóa chéo.

![Hình: Biểu đồ tuần tự chức năng xóa buổi tập đã ghi](diagrams/td-xoa-buoi-tap.png)

Nếu `revision` không khớp, người dùng nhận `409 VERSION_CONFLICT` kèm `currentRevision` (cùng mã với xung đột phiên bản của giáo án và trang quản trị). Xóa thành công làm lịch của buổi theo lịch quay về `SCHEDULED` để có thể ghi lại. Luồng sửa (`PUT`) tương tự: thay toàn bộ bài và hiệp, tăng `revision`, và trả lại danh sách kỷ lục mới của buổi tập. Vì kỷ lục và chuỗi ngày tập được tính lúc đọc nên không cần cập nhật bảng phụ nào.

**Cập nhật ở phiên bản v2.** Kỷ lục cá nhân đọc từ bảng `personal_records` qua `/api/v1/personal-records` thay cho `GET /workout-records` (đã gỡ). `GET /api/v1/exercises/{id}/progress` và `GET /api/v1/workout-calendar` được giữ, đổi nguồn sang nhật ký mới. Màn Tiến độ và Phân tích dùng `GET /api/v1/progress/summary` (chuỗi ngày, 7 ngày gần nhất), `GET /api/v1/progress/analytics?range=WEEK|MONTH|QUARTER` và `GET /api/v1/progress/recovery`. Biểu đồ xóa buổi tập ở trên là của v1: v2 gỡ `PUT` và `DELETE` của `/workout-logs`.

### 2.5.2. Nhóm chức năng sức khỏe và dinh dưỡng

#### a. Thiết lập hồ sơ sức khỏe và mục tiêu dinh dưỡng

API sử dụng: `PUT /api/v1/health-profile/me` để tạo hoặc cập nhật hồ sơ; `GET /api/v1/health-profile/me` để xem lại hồ sơ và mục tiêu.

Người dùng nhập giới tính, ngày sinh, chiều cao, cân nặng, mức vận động và mục tiêu trên `HealthProfileFormPage`. `HealthProfileService.put` khóa hàng `users`, kiểm tra tuổi hợp lệ theo múi giờ của người dùng rồi nhờ `HealthCalculator` tính BMI, BMR (công thức Mifflin–St Jeor), TDEE, lượng kcal mục tiêu và các chỉ tiêu protein, carbs, fat.

![Hình: Biểu đồ tuần tự chức năng cập nhật hồ sơ sức khỏe](diagrams/td-ho-so-suc-khoe.png)

Hồ sơ và mục tiêu dinh dưỡng được ghi trong cùng một giao dịch; nếu một bước lỗi thì không lưu gì cả. Việc đọc hồ sơ (`GET /health-profile/me`) không tính lại mục tiêu, nên số liệu chỉ thay đổi khi người dùng chủ động cập nhật hồ sơ.

#### b. Lập thực đơn ngày

Kịch bản này gồm 3 use case thành phần, mỗi use case được mô tả bằng một biểu đồ tuần tự dưới đây.

**Tìm món ăn**

API sử dụng: `GET /api/v1/food-filters`, `GET /api/v1/foods` và `GET /api/v1/foods/{id}`.

`FoodListPage` gọi `GET /api/v1/food-filters` để lấy danh mục và vùng miền, rồi gọi `GET /api/v1/foods` với `keyword`, `category`, `region`, `page`, `size`. `FoodService.search` trả `400 VALIDATION_ERROR` khi tham số phân trang hoặc độ dài từ khóa sai (cùng giới hạn như tra cứu bài tập) hoặc khi mã danh mục không tồn tại.

![Hình: Biểu đồ tuần tự chức năng tìm món ăn](diagrams/td-tim-mon-an.png)

Kết quả chỉ gồm các món đang hiển thị, sắp theo tên đã chuẩn hóa. `FoodDetailPage` gọi `GET /api/v1/foods/{id}` để xem giá trị dinh dưỡng theo khẩu phần; món không tồn tại hoặc đã bị ẩn trả `404 NOT_FOUND`.

**Thêm món vào thực đơn**

API sử dụng: `GET /api/v1/meal-plans` để xem thực đơn của một ngày; `POST /api/v1/meal-plans/entries` để thêm món; `PUT` và `DELETE /api/v1/meal-plans/entries/{id}` để sửa khẩu phần hoặc xóa món.

Người dùng chọn món, bữa ăn và số khẩu phần trên `MealPlanPage`. `MealPlanService.add` khóa người dùng, kiểm tra món tồn tại và còn hiển thị (`FOOD_INACTIVE` nếu đã bị ẩn), tìm hoặc tạo `MealPlan` của ngày đó và kiểm tra giới hạn số món trong ngày (`MEAL_PLAN_LIMIT`).

![Hình: Biểu đồ tuần tự chức năng lập thực đơn ngày](diagrams/td-thuc-don.png)

`MealEntry` được lưu cùng bản sao giá trị dinh dưỡng của món tại thời điểm thêm. Sau đó dịch vụ tính tổng kcal và macro của ngày, so với mục tiêu trong `nutrition_targets` để trả về phần còn lại.

**AI gợi ý thực đơn và áp dụng**

API sử dụng: `POST /api/v1/ai/meal-suggestions` để nhận bản nháp và `POST /api/v1/ai/meal-suggestions/{id}/apply` để áp dụng vào thực đơn.

Luồng gợi ý thực đơn tương tự gợi ý giáo án, khác ở chỗ backend tự tính tổng dinh dưỡng và chỉnh khẩu phần khi lệch mục tiêu quá 15%. Gợi ý thực đơn có thêm bước áp dụng ghi vào cơ sở dữ liệu.

![Hình: Biểu đồ tuần tự chức năng AI gợi ý thực đơn và áp dụng](diagrams/td-goi-y-thuc-don.png)

`MealSuggestionService.apply` chạy trong một giao dịch: khóa người dùng, khóa dòng gợi ý của chính người dùng, từ chối nếu đã áp dụng, rồi gọi `MealPlanService.add` cho từng món (nên mỗi mục được kiểm tra và lưu bản chụp dinh dưỡng như khi thêm tay) và đánh dấu `applied_at`. Một món bị ẩn làm cả giao dịch hoàn tác.

#### c. Theo dõi cân nặng

API sử dụng: `GET /api/v1/weight-logs` và `POST /api/v1/weight-logs`.

`WeightPage` gọi `GET /api/v1/weight-logs` với `from`, `to` (mặc định 90 ngày, tối đa 366 ngày) để vẽ biểu đồ cân nặng. Khi người dùng nhập số đo trên `WeightFormSheet`, ứng dụng gửi `POST /api/v1/weight-logs` gồm ngày đo, cân nặng và ghi chú; Bean Validation chặn cân nặng ngoài khoảng 30 đến 300 kg, quá một chữ số thập phân hoặc ghi chú dài hơn 500 ký tự, còn `WeightLogService` từ chối ngày đo ở tương lai theo múi giờ người dùng.

![Hình: Biểu đồ tuần tự chức năng ghi cân nặng](diagrams/td-ghi-can-nang.png)

Mỗi người dùng có tối đa một bản ghi mỗi ngày. Dịch vụ ghi bằng câu lệnh `INSERT ... ON CONFLICT (user_id, log_date) DO UPDATE` nên hai yêu cầu cùng ngày không vi phạm ràng buộc UNIQUE: ngày chưa có bản ghi trả `201 Created`, ngày đã có thì ghi đè và trả `200 OK`.

**Cập nhật ở phiên bản v2.** Các đường dẫn hồ sơ và cân nặng đổi theo đặc tả: `GET, POST, PUT /api/v1/health/profile` và `GET /api/v1/health/metrics` thay `/health-profile/me`; `GET /api/v1/users/me` và `PUT /api/v1/users/me` cho tên hiển thị, múi giờ, ngôn ngữ; `GET /api/v1/weight-logs`, `PUT /api/v1/weight-logs/{loggedDate}` và `GET /api/v1/weight-logs/trend` thay `POST /weight-logs`; `GET /api/v1/dashboard` theo hình dạng mới. Kế hoạch đợt 6: đường dẫn thực đơn đổi sang `/api/v1/meal-plans/{date}/entries` (ngày nằm trên đường dẫn), thêm `/api/v1/notifications` và `/api/v1/ai/consent`.

### 2.5.3. Nhóm chức năng trợ lý AI

#### a. Hỏi đáp với chatbot AI

API sử dụng: `POST /api/v1/ai/coach/chat` để gửi câu hỏi; `GET /api/v1/ai/conversations` và `GET /api/v1/ai/conversations/{id}/messages` để mở lại hội thoại cũ. Backend gọi tiếp hai endpoint nội bộ của `ai-service` là `POST /internal/embed` và `POST /internal/chat`.

`AiCoachService.chat` chia việc thành hai giao dịch ngắn và một chuỗi cuộc gọi ra ngoài giao dịch. Giao dịch đầu khóa người dùng, tìm yêu cầu theo cặp (`userId`, `clientRequestId`) để xử lý gửi lặp, kiểm tra giới hạn tần suất (5 lần mỗi phút, 50 lượt gọi AI mỗi ngày tính chung với chức năng gợi ý) và kiểm tra hội thoại không có câu hỏi nào đang chờ, rồi lưu câu hỏi cùng yêu cầu ở trạng thái `PROCESSING`.

![Hình: Biểu đồ tuần tự chức năng hỏi chatbot AI](diagrams/td-chatbot.png)

Ngoài giao dịch, `AiContextBuilder` dựng ngữ cảnh từ hồ sơ, thực đơn, lịch tập và lịch sử hội thoại; `KnowledgeRetriever` nhúng câu hỏi qua `/internal/embed` rồi chạy câu SQL lai trên `kb_chunks` (cosine trên vector và tìm toàn văn, gộp bằng RRF) để lấy tối đa 5 đoạn tri thức; `HttpAiClient` gửi tất cả tới `/internal/chat`, dịch vụ này đặt khối `<knowledge>` trước khối `<user_data>` rồi gọi Gemini. Nếu truy xuất lỗi, danh sách đoạn tri thức rỗng và câu hỏi vẫn được xử lý như trước khi có RAG. Sau khi nhận câu trả lời, `KnowledgeCitations` chỉ giữ các trích dẫn [n] trỏ tới đoạn đã gửi và thêm mục "Nguồn tham khảo". Giao dịch thứ hai lưu câu trả lời, các dòng `ai_message_sources` và đặt `SUCCEEDED`, hoặc đặt `FAILED` cùng mã lỗi (`AI_UPSTREAM_ERROR`, `AI_TIMEOUT`...). Do câu hỏi đã được lưu, ứng dụng cho phép thử lại với cùng `clientRequestId` mà không sinh câu hỏi trùng.

#### b. Nhận nhắc nhở và đánh giá quá trình

API sử dụng: `GET /api/v1/ai/insights/training`, `POST /api/v1/ai/insights/training/refresh`; phần dinh dưỡng dùng `GET /api/v1/ai/insights/nutrition` và `POST /api/v1/ai/insights/nutrition/refresh`. Backend gọi endpoint nội bộ `POST /internal/generate`.

Thẻ Huấn luyện viên AI (`TrainingCoachCard`) trên `ScheduleWeekPage` gọi `GET /api/v1/ai/insights/training`. `InsightService` nạp dữ liệu qua `InsightDataLoader` và trả `409 PROFILE_REQUIRED` nếu người dùng chưa có hồ sơ sức khỏe. Phần nhắc nhở do `InsightReminders` tính trực tiếp từ dữ liệu, không gọi AI; phần đánh giá chỉ chạy khi có giáo án đang dùng và nếu hôm nay đã có đánh giá thành công thì dùng lại, không tốn lượt.

![Hình: Biểu đồ tuần tự chức năng xem nhắc nhở và đánh giá của AI](diagrams/td-nhac-nho-danh-gia.png)

Nếu chưa có, dịch vụ tự đánh giá một lần: kiểm tra hạn mức AI chung 50 lượt mỗi ngày, rồi `StructuredGenerator` gọi `POST /internal/generate` qua `HttpAiClient`, tối đa hai lần (lần hai kèm lý do sai của lần một). Ở yêu cầu GET, lỗi AI không làm yêu cầu thất bại mà trả 200 kèm trường `error`. `POST /api/v1/ai/insights/training/refresh` cho đánh giá lại tối đa 2 lần mỗi ngày, hết lượt trả `429 AI_REFRESH_LIMIT`. Luồng dinh dưỡng tương tự, chỉ tự đánh giá khi xem ngày hôm nay và đã có món trong thực đơn.

**Kế hoạch đợt 6.** Mỗi lượt gọi chatbot kiểm tra `GET/PUT /api/v1/ai/consent` trước khi `AiContextBuilder` đọc dữ liệu cá nhân; hai biểu đồ tuần tự ở trên được vẽ theo v1, chưa có bước kiểm tra đồng ý.

## 2.6. Thiết kế cơ sở dữ liệu

### 2.6.1. Mô tả các bảng

Cơ sở dữ liệu PostgreSQL được tạo và thay đổi hoàn toàn bằng các migration Flyway `V1` đến `V20`. Có 26 bảng nghiệp vụ được mô tả dưới đây; bảng `system_probe` (V1) chỉ là bảng kỹ thuật dùng để kiểm tra kết nối và không có ý nghĩa nghiệp vụ nên không liệt kê. Các migration `V5`, `V7`, `V10` chỉ nạp dữ liệu mẫu (bài tập, giáo án mẫu, món ăn) vào các bảng đã có; sau MVP, `V16` nạp thêm 1.295 bài từ exercises-dataset (tổng thư viện 1.327 bài, hướng dẫn tiếng Việt là bản dịch máy chưa duyệt) và `V20` nạp thêm 10 giáo án mẫu (tổng 12 mẫu). Các migration thay đổi cấu trúc sau MVP gồm `V15` (nhật ký tập tự do, sửa và xóa), `V17` (kho tri thức), `V18` (đánh giá và gợi ý AI) và `V19` (xóa mềm giáo án). Kỷ lục cá nhân, biểu đồ tiến bộ, lịch tháng và chuỗi ngày tập không có bảng riêng mà được tính lúc đọc từ các bảng nhật ký và lịch tập. Khóa chính của mọi bảng là UUID sinh bởi `gen_random_uuid()`; các cột thời gian dùng `TIMESTAMPTZ`.

Lưu ý về phiên bản: các bảng 1 đến 26 dưới đây mô tả cấu trúc của phiên bản v1 (đến migration V23). Phiên bản v2 sửa nhiều bảng trong số này (users, refresh_tokens, health_profiles, nutrition_targets, weight_logs, exercises, foods và toàn bộ nhóm bảng luyện tập) và thêm bảng mới; bảng password_reset_tokens bị xóa và được thay bằng otp_codes, bảng admin_audit_logs được thay bằng audit_logs. Mục 2.6.3 tổng hợp các thay đổi đó, mô tả các bảng mới và nêu phần dự kiến của đợt 6 và 7. Khóa chính của v2 vẫn là UUID.

**1. Bảng users**

Bảng: Bảng users

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã người dùng |
| 2 | email | VARCHAR(254) | NOT NULL, UNIQUE | Email đăng nhập (đã chuẩn hóa) |
| 3 | password_hash | VARCHAR(255) | NOT NULL | Mật khẩu đã băm BCrypt |
| 4 | full_name | VARCHAR(100) | NOT NULL, CHECK khác rỗng | Họ tên |
| 5 | role | VARCHAR(10) | NOT NULL, mặc định USER, CHECK IN (USER, ADMIN) | Vai trò |
| 6 | status | VARCHAR(10) | NOT NULL, mặc định ACTIVE, CHECK IN (ACTIVE, LOCKED) | Trạng thái tài khoản |
| 7 | timezone | VARCHAR(50) | NOT NULL, mặc định Asia/Ho_Chi_Minh | Múi giờ để xác định "hôm nay" |
| 8 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |
| 9 | updated_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm cập nhật |

**2. Bảng auth_sessions**

Bảng: Bảng auth_sessions

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã phiên đăng nhập |
| 2 | user_id | UUID | NOT NULL, FK users(id) | Chủ phiên |
| 3 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo phiên |
| 4 | expires_at | TIMESTAMPTZ | NOT NULL | Hạn tuyệt đối của phiên |
| 5 | revoked_at | TIMESTAMPTZ | NULL | Thời điểm thu hồi; NULL là còn hiệu lực |

**3. Bảng refresh_tokens**

Bảng: Bảng refresh_tokens

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã token |
| 2 | session_id | UUID | NOT NULL, FK auth_sessions(id) | Phiên chứa token |
| 3 | token_hash | CHAR(64) | NOT NULL, UNIQUE | Giá trị băm SHA-256 của token |
| 4 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm cấp |
| 5 | expires_at | TIMESTAMPTZ | NOT NULL | Hạn của token |
| 6 | consumed_at | TIMESTAMPTZ | NULL | Thời điểm đã đổi lấy token mới |
| 7 | revoked_at | TIMESTAMPTZ | NULL | Thời điểm bị thu hồi |

**4. Bảng password_reset_tokens**

Bảng: Bảng password_reset_tokens

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã bản ghi |
| 2 | user_id | UUID | NOT NULL, FK users(id) | Người yêu cầu đặt lại |
| 3 | token_hash | CHAR(64) | NOT NULL | Băm SHA-256 của mã 6 chữ số kèm mã người dùng |
| 4 | expires_at | TIMESTAMPTZ | NOT NULL | Hạn của mã |
| 5 | used_at | TIMESTAMPTZ | NULL | Thời điểm đã dùng |
| 6 | attempt_count | SMALLINT | NOT NULL, mặc định 0, CHECK 0 đến 5 | Số lần nhập sai |
| 7 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |

**5. Bảng health_profiles**

Bảng: Bảng health_profiles

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã hồ sơ |
| 2 | user_id | UUID | NOT NULL, UNIQUE, FK users(id) | Chủ hồ sơ (mỗi người một hồ sơ) |
| 3 | sex | VARCHAR(6) | NOT NULL, CHECK IN (MALE, FEMALE) | Giới tính |
| 4 | date_of_birth | DATE | NOT NULL | Ngày sinh |
| 5 | height_cm | NUMERIC(4,1) | NOT NULL, CHECK 100 đến 250 | Chiều cao (cm) |
| 6 | weight_kg | NUMERIC(4,1) | NOT NULL, CHECK 30 đến 300 | Cân nặng (kg) |
| 7 | activity_level | VARCHAR(12) | NOT NULL, CHECK IN (SEDENTARY, LIGHT, MODERATE, ACTIVE, VERY_ACTIVE) | Mức vận động |
| 8 | goal | VARCHAR(12) | NOT NULL, CHECK IN (LOSE_WEIGHT, MAINTAIN, GAIN_MUSCLE) | Mục tiêu |
| 9 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |
| 10 | updated_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm cập nhật |

**6. Bảng nutrition_targets**

Bảng: Bảng nutrition_targets

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã bản ghi |
| 2 | user_id | UUID | NOT NULL, UNIQUE, FK users(id) | Chủ mục tiêu |
| 3 | bmi | NUMERIC(5,2) | NOT NULL, CHECK lớn hơn 0 | Chỉ số BMI |
| 4 | bmr_kcal | NUMERIC(6,1) | NOT NULL, CHECK lớn hơn 0 | Năng lượng chuyển hóa cơ bản |
| 5 | tdee_kcal | NUMERIC(6,1) | NOT NULL, CHECK lớn hơn 0 | Tổng năng lượng tiêu hao mỗi ngày |
| 6 | target_kcal | NUMERIC(6,1) | NOT NULL, CHECK lớn hơn 0 | Năng lượng mục tiêu mỗi ngày |
| 7 | protein_g | NUMERIC(5,1) | NOT NULL, CHECK từ 0 | Protein mục tiêu (g) |
| 8 | carbs_g | NUMERIC(5,1) | NOT NULL, CHECK từ 0 | Carbs mục tiêu (g) |
| 9 | fat_g | NUMERIC(5,1) | NOT NULL, CHECK từ 0 | Fat mục tiêu (g) |
| 10 | kcal_floor_applied | BOOLEAN | NOT NULL | Mục tiêu đã bị nâng lên ngưỡng tối thiểu |
| 11 | formula_version | VARCHAR(20) | NOT NULL | Phiên bản công thức tính |
| 12 | calculated_at | TIMESTAMPTZ | NOT NULL | Thời điểm tính |
| 13 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |
| 14 | updated_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm cập nhật |

**7. Bảng weight_logs**

Bảng: Bảng weight_logs

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã bản ghi |
| 2 | user_id | UUID | NOT NULL, FK users(id) | Người ghi |
| 3 | log_date | DATE | NOT NULL | Ngày ghi |
| 4 | weight_kg | NUMERIC(4,1) | NOT NULL, CHECK 30 đến 300 | Cân nặng (kg) |
| 5 | note | VARCHAR(500) | NULL | Ghi chú |
| 6 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |
| 7 | updated_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm cập nhật |

Ngoài ra bảng có ràng buộc UNIQUE (`user_id`, `log_date`): mỗi ngày một cân nặng.

**8. Bảng exercises**

Bảng: Bảng exercises

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã bài tập |
| 2 | code | VARCHAR(100) | NOT NULL, UNIQUE | Mã ổn định của bài tập |
| 3 | name | VARCHAR(150) | NOT NULL, UNIQUE theo lower(name) | Tên bài tập |
| 4 | name_search | VARCHAR(150) | NOT NULL | Tên không dấu phục vụ tìm kiếm |
| 5 | muscle_group | VARCHAR(20) | NOT NULL, CHECK IN (CHEST, BACK, SHOULDERS, ARMS, LEGS, GLUTES, CORE, FULL_BODY, CARDIO) | Nhóm cơ |
| 6 | equipment | VARCHAR(20) | NOT NULL, CHECK IN (NONE, DUMBBELL, BARBELL, MACHINE, CABLE, BAND, OTHER) | Dụng cụ |
| 7 | difficulty | VARCHAR(12) | NOT NULL, CHECK IN (BEGINNER, INTERMEDIATE, ADVANCED) | Độ khó |
| 8 | instructions | TEXT | NOT NULL | Các bước thực hiện |
| 9 | common_mistakes | TEXT | NOT NULL | Lỗi thường gặp |
| 10 | thumbnail_url | VARCHAR(500) | NULL | Ảnh thu nhỏ |
| 11 | media_type | VARCHAR(10) | NULL, CHECK IN (IMAGE, GIF, VIDEO) | Loại phương tiện minh họa |
| 12 | media_url | VARCHAR(500) | NULL | Đường dẫn phương tiện; cùng NULL với media_type |
| 13 | is_active | BOOLEAN | NOT NULL, mặc định TRUE | Còn hiển thị hay đã ẩn |
| 14 | content_source | VARCHAR(500) | NULL | Nguồn nội dung |
| 15 | media_license | VARCHAR(500) | NULL | Giấy phép sử dụng phương tiện |
| 16 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |
| 17 | updated_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm cập nhật |
| 18 | revision | INTEGER | NOT NULL, mặc định 1, CHECK từ 1 | Số hiệu chỉnh, dùng làm khóa lạc quan (thêm ở V14) |

**9. Bảng workout_programs**

Bảng: Bảng workout_programs

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã giáo án |
| 2 | user_id | UUID | NULL, FK users(id) | Chủ giáo án; NULL là giáo án mẫu |
| 3 | name | VARCHAR(100) | NOT NULL | Tên giáo án |
| 4 | description | VARCHAR(1000) | NULL | Mô tả |
| 5 | is_template | BOOLEAN | NOT NULL, CHECK bằng (user_id IS NULL) | Là giáo án mẫu |
| 6 | is_active | BOOLEAN | NOT NULL, mặc định FALSE, giáo án mẫu không được active | Đang được sử dụng |
| 7 | source_template_id | UUID | NULL, FK workout_programs(id) | Giáo án mẫu được sao chép |
| 8 | version | INTEGER | NOT NULL, mặc định 0 | Số phiên bản cho khóa lạc quan |
| 9 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |
| 10 | updated_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm cập nhật |
| 11 | deleted_at | TIMESTAMPTZ | NULL (thêm ở V19) | Thời điểm xóa mềm; NULL là chưa xóa |

Mỗi người dùng chỉ có tối đa một giáo án đang hoạt động, được bảo đảm bằng chỉ mục UNIQUE một phần trên `user_id` với điều kiện `is_active`. Giáo án bị xóa mềm luôn có `is_active` bằng FALSE nên không ảnh hưởng chỉ mục này.

**10. Bảng workout_days**

Bảng: Bảng workout_days

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã buổi tập |
| 2 | program_id | UUID | NOT NULL, FK workout_programs(id) ON DELETE CASCADE | Giáo án chứa buổi |
| 3 | day_order | SMALLINT | NOT NULL, CHECK từ 1 | Thứ tự buổi trong giáo án |
| 4 | name | VARCHAR(100) | NOT NULL | Tên buổi tập |
| 5 | archived_at | TIMESTAMPTZ | NULL | Thời điểm gỡ khỏi giáo án |
| 6 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |
| 7 | updated_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm cập nhật |

Thứ tự `day_order` là duy nhất trong một giáo án đối với các buổi chưa bị gỡ (chỉ mục UNIQUE một phần trên `program_id`, `day_order` khi `archived_at` rỗng).

**11. Bảng workout_exercises**

Bảng: Bảng workout_exercises

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã dòng |
| 2 | workout_day_id | UUID | NOT NULL, FK workout_days(id) ON DELETE CASCADE | Buổi chứa bài |
| 3 | exercise_id | UUID | NOT NULL, FK exercises(id) | Bài tập |
| 4 | order_no | SMALLINT | NOT NULL, CHECK từ 1 | Thứ tự trong buổi |
| 5 | target_sets | SMALLINT | NOT NULL, CHECK 1 đến 10 | Số hiệp mục tiêu |
| 6 | target_reps | SMALLINT | NOT NULL, CHECK 1 đến 100 | Số lần lặp mục tiêu |
| 7 | rest_seconds | SMALLINT | NOT NULL, CHECK 0 đến 600 | Thời gian nghỉ (giây) |
| 8 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |
| 9 | updated_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm cập nhật |

Bảng có hai ràng buộc UNIQUE: (`workout_day_id`, `order_no`) và (`workout_day_id`, `exercise_id`), nghĩa là một bài không lặp lại trong cùng buổi.

**12. Bảng workout_schedules**

Bảng: Bảng workout_schedules

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã lịch tập |
| 2 | user_id | UUID | NOT NULL, FK users(id) | Chủ lịch |
| 3 | workout_day_id | UUID | NOT NULL, FK workout_days(id) | Buổi tập được xếp lịch |
| 4 | scheduled_date | DATE | NOT NULL | Ngày tập |
| 5 | start_time | TIME | NULL | Giờ bắt đầu dự kiến |
| 6 | status | VARCHAR(10) | NOT NULL, mặc định SCHEDULED, CHECK IN (SCHEDULED, COMPLETED, CANCELLED) | Trạng thái |
| 7 | note | VARCHAR(500) | NULL | Ghi chú |
| 8 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |
| 9 | updated_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm cập nhật |

**13. Bảng workout_logs**

Bảng: Bảng workout_logs

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã buổi tập đã ghi |
| 2 | user_id | UUID | NOT NULL, FK users(id) | Người tập |
| 3 | schedule_id | UUID | NULL, UNIQUE, FK workout_schedules(id) | Lịch tập được hoàn thành (mỗi lịch một kết quả); NULL là buổi tập tự do |
| 4 | workout_date | DATE | NOT NULL | Ngày tập |
| 5 | workout_name_snapshot | VARCHAR(100) | NOT NULL | Tên buổi tại thời điểm ghi |
| 6 | program_name_snapshot | VARCHAR(100) | NULL (từ V15) | Tên giáo án tại thời điểm ghi; NULL với buổi tập tự do |
| 7 | started_at | TIMESTAMPTZ | NULL | Giờ bắt đầu thực tế |
| 8 | ended_at | TIMESTAMPTZ | NULL, CHECK không sớm hơn started_at | Giờ kết thúc thực tế |
| 9 | note | VARCHAR(1000) | NULL | Ghi chú |
| 10 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |
| 11 | client_request_id | UUID | NULL, UNIQUE cùng user_id | Mã do ứng dụng sinh để chống gửi lặp buổi tập tự do |
| 12 | revision | INTEGER | NOT NULL, mặc định 1, CHECK từ 1 | Số phiên bản, tăng sau mỗi lần sửa |
| 13 | updated_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm sửa gần nhất |

Các cột 11 đến 13 được thêm ở V15. Ràng buộc CHECK (`schedule_id IS NOT NULL OR client_request_id IS NOT NULL`) bắt buộc buổi tập tự do phải có mã yêu cầu. Chỉ mục (`exercise_id`, `workout_log_id`) trên `workout_log_exercises` phục vụ truy vấn kỷ lục và tiến bộ theo bài.

**14. Bảng workout_log_exercises**

Bảng: Bảng workout_log_exercises

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã dòng |
| 2 | workout_log_id | UUID | NOT NULL, FK workout_logs(id) ON DELETE CASCADE | Buổi tập đã ghi |
| 3 | exercise_id | UUID | NOT NULL, FK exercises(id) | Bài tập |
| 4 | exercise_name_snapshot | VARCHAR(150) | NOT NULL | Tên bài tại thời điểm ghi |
| 5 | order_no | SMALLINT | NOT NULL, CHECK từ 1 | Thứ tự trong buổi |
| 6 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |

Bảng có hai ràng buộc UNIQUE: (`workout_log_id`, `order_no`) và (`workout_log_id`, `exercise_id`).

**15. Bảng workout_set_logs**

Bảng: Bảng workout_set_logs

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã hiệp |
| 2 | log_exercise_id | UUID | NOT NULL, FK workout_log_exercises(id) ON DELETE CASCADE | Bài tập chứa hiệp |
| 3 | set_no | SMALLINT | NOT NULL, CHECK từ 1 | Số thứ tự hiệp |
| 4 | reps | SMALLINT | NOT NULL, CHECK 1 đến 1000 | Số lần lặp |
| 5 | weight_kg | NUMERIC(5,2) | NOT NULL, CHECK 0 đến 999,99 | Mức tạ (kg), 0 là không dùng tạ |
| 6 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |

Bảng có ràng buộc UNIQUE (`log_exercise_id`, `set_no`).

**16. Bảng food_categories**

Bảng: Bảng food_categories

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã nhóm món |
| 2 | code | VARCHAR(80) | NOT NULL, UNIQUE | Mã nhóm |
| 3 | name | VARCHAR(150) | NOT NULL | Tên nhóm |
| 4 | sort_order | SMALLINT | NOT NULL | Thứ tự hiển thị |

**17. Bảng foods**

Bảng: Bảng foods

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã món ăn |
| 2 | code | VARCHAR(30) | NOT NULL, UNIQUE | Mã món theo nguồn dữ liệu |
| 3 | name | VARCHAR(150) | NOT NULL | Tên món |
| 4 | name_en | VARCHAR(200) | NULL | Tên tiếng Anh |
| 5 | name_search | VARCHAR(150) | NOT NULL | Tên không dấu phục vụ tìm kiếm |
| 6 | category_id | UUID | NOT NULL, FK food_categories(id) | Nhóm món |
| 7 | region | VARCHAR(3) | NULL, CHECK IN (VPF, HAN, HAP, SFF) | Vùng đo của nguồn dữ liệu |
| 8 | serving_size | NUMERIC(7,2) | NULL, CHECK lớn hơn 0 | Khối lượng một khẩu phần |
| 9 | serving_unit | VARCHAR(20) | NULL, CHECK IN (g, ml); cùng NULL với serving_size | Đơn vị khẩu phần |
| 10 | serving_description | VARCHAR(100) | NOT NULL | Mô tả khẩu phần |
| 11 | kcal_per_serving | NUMERIC(7,2) | NOT NULL, CHECK từ 0 | Năng lượng mỗi khẩu phần |
| 12 | protein_per_serving | NUMERIC(6,2) | NOT NULL, CHECK từ 0 | Protein mỗi khẩu phần (g) |
| 13 | carbs_per_serving | NUMERIC(6,2) | NOT NULL, CHECK từ 0 | Carbs mỗi khẩu phần (g) |
| 14 | fat_per_serving | NUMERIC(6,2) | NOT NULL, CHECK từ 0 | Fat mỗi khẩu phần (g) |
| 15 | data_quality | VARCHAR(10) | NOT NULL, CHECK IN (SOURCED, ESTIMATED, DEMO) | Chất lượng dữ liệu |
| 16 | source | VARCHAR(200) | NOT NULL | Nguồn số liệu |
| 17 | source_url | VARCHAR(500) | NULL | Đường dẫn nguồn |
| 18 | image_url | VARCHAR(500) | NULL | Đường dẫn ảnh |
| 19 | review_note | VARCHAR(300) | NULL | Ghi chú rà soát |
| 20 | is_active | BOOLEAN | NOT NULL, mặc định TRUE | Còn hiển thị hay đã ẩn |
| 21 | revision | INTEGER | NOT NULL, mặc định 1, CHECK từ 1 | Số hiệu chỉnh, dùng làm khóa lạc quan |
| 22 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |
| 23 | updated_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm cập nhật |

**18. Bảng meal_plans**

Bảng: Bảng meal_plans

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã thực đơn |
| 2 | user_id | UUID | NOT NULL, FK users(id) | Chủ thực đơn |
| 3 | plan_date | DATE | NOT NULL | Ngày của thực đơn |
| 4 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |
| 5 | updated_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm cập nhật |

Bảng có ràng buộc UNIQUE (`user_id`, `plan_date`): mỗi người một thực đơn cho mỗi ngày.

**19. Bảng meal_entries**

Bảng: Bảng meal_entries

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã món trong thực đơn |
| 2 | meal_plan_id | UUID | NOT NULL, FK meal_plans(id) ON DELETE CASCADE | Thực đơn chứa món |
| 3 | food_id | UUID | NOT NULL, FK foods(id) | Món ăn gốc |
| 4 | food_revision | INTEGER | NOT NULL | Số hiệu chỉnh của món lúc thêm |
| 5 | meal_type | VARCHAR(10) | NOT NULL, CHECK IN (BREAKFAST, LUNCH, DINNER, SNACK) | Bữa ăn |
| 6 | servings | NUMERIC(5,2) | NOT NULL, CHECK lớn hơn 0 và không quá 20 | Số khẩu phần |
| 7 | food_name_snapshot | VARCHAR(150) | NOT NULL | Tên món lúc thêm |
| 8 | serving_size_snapshot | NUMERIC(7,2) | NULL | Khối lượng khẩu phần lúc thêm |
| 9 | serving_unit_snapshot | VARCHAR(20) | NULL | Đơn vị khẩu phần lúc thêm |
| 10 | serving_description_snapshot | VARCHAR(100) | NOT NULL | Mô tả khẩu phần lúc thêm |
| 11 | kcal_per_serving_snapshot | NUMERIC(7,2) | NOT NULL, CHECK từ 0 | Năng lượng mỗi khẩu phần lúc thêm |
| 12 | protein_per_serving_snapshot | NUMERIC(6,2) | NOT NULL, CHECK từ 0 | Protein lúc thêm |
| 13 | carbs_per_serving_snapshot | NUMERIC(6,2) | NOT NULL, CHECK từ 0 | Carbs lúc thêm |
| 14 | fat_per_serving_snapshot | NUMERIC(6,2) | NOT NULL, CHECK từ 0 | Fat lúc thêm |
| 15 | data_quality_snapshot | VARCHAR(10) | NOT NULL, CHECK IN (SOURCED, ESTIMATED, DEMO) | Chất lượng dữ liệu lúc thêm |
| 16 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |
| 17 | updated_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm cập nhật |

**20. Bảng ai_conversations**

Bảng: Bảng ai_conversations

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã hội thoại |
| 2 | user_id | UUID | NOT NULL, FK users(id) ON DELETE CASCADE | Chủ hội thoại |
| 3 | title | VARCHAR(150) | NOT NULL | Tiêu đề hội thoại |
| 4 | last_message_at | TIMESTAMPTZ | NOT NULL | Thời điểm tin nhắn gần nhất |
| 5 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |
| 6 | updated_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm cập nhật |

**21. Bảng ai_messages**

Bảng: Bảng ai_messages

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã tin nhắn |
| 2 | conversation_id | UUID | NOT NULL, FK ai_conversations(id) ON DELETE CASCADE | Hội thoại chứa tin nhắn |
| 3 | role | VARCHAR(10) | NOT NULL, CHECK IN (USER, ASSISTANT) | Người gửi |
| 4 | content | TEXT | NOT NULL, CHECK độ dài 1 đến 2000 (USER) hoặc 1 đến 20000 (ASSISTANT) | Nội dung |
| 5 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |

**22. Bảng ai_chat_requests**

Bảng: Bảng ai_chat_requests

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã yêu cầu |
| 2 | user_id | UUID | NOT NULL, FK users(id) ON DELETE CASCADE | Người hỏi |
| 3 | client_request_id | UUID | NOT NULL | Mã do ứng dụng sinh cho mỗi lần gửi |
| 4 | conversation_id | UUID | NOT NULL, FK ai_conversations(id) ON DELETE CASCADE | Hội thoại |
| 5 | user_message_id | UUID | NOT NULL, UNIQUE, FK ai_messages(id) ON DELETE CASCADE | Câu hỏi |
| 6 | assistant_message_id | UUID | NULL, FK ai_messages(id) ON DELETE SET NULL | Câu trả lời |
| 7 | status | VARCHAR(10) | NOT NULL, CHECK IN (PROCESSING, SUCCEEDED, FAILED) | Trạng thái xử lý |
| 8 | error_code | VARCHAR(50) | NULL | Mã lỗi khi thất bại |
| 9 | attempt_count | SMALLINT | NOT NULL, mặc định 1, CHECK từ 1 | Số lần thử |
| 10 | model | VARCHAR(100) | NULL | Model đã dùng |
| 11 | prompt_tokens | INTEGER | NULL | Số token đầu vào |
| 12 | completion_tokens | INTEGER | NULL | Số token đầu ra |
| 13 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |
| 14 | updated_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm cập nhật |
| 15 | completed_at | TIMESTAMPTZ | NULL | Thời điểm hoàn tất |

Bảng có ràng buộc UNIQUE (`user_id`, `client_request_id`) để một lần bấm Gửi chỉ tạo một yêu cầu dù ứng dụng gửi lặp.

**23. Bảng ai_message_sources**

Bảng: Bảng ai_message_sources

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | message_id | UUID | PK, FK ai_messages(id) ON DELETE CASCADE | Câu trả lời của chatbot |
| 2 | chunk_id | VARCHAR(200) | PK | Mã đoạn tri thức đã đưa vào lời nhắc |
| 3 | rank | SMALLINT | NOT NULL, CHECK từ 1 | Thứ hạng, trùng số [n] trong lời nhắc |
| 4 | similarity | REAL | NULL | Độ tương đồng cosine với câu truy vấn |
| 5 | cited | BOOLEAN | NOT NULL, mặc định FALSE | Câu trả lời có trích dẫn đoạn này hay không |

Bảng được tạo ở V17, dùng để kiểm tra và đánh giá, không hiển thị cho người dùng. `chunk_id` không có khóa ngoại tới `kb_chunks` vì việc nạp lại kho có thể xóa đoạn cũ mà lịch sử vẫn cần giữ.

**24. Bảng ai_insights**

Bảng: Bảng ai_insights

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã bản ghi |
| 2 | user_id | UUID | NOT NULL, FK users(id) ON DELETE CASCADE | Người dùng |
| 3 | domain | VARCHAR(10) | NOT NULL, CHECK IN (TRAINING, NUTRITION) | Lĩnh vực |
| 4 | insight_date | DATE | NOT NULL | Ngày (theo múi giờ người dùng) để dùng lại và đếm lượt |
| 5 | kind | VARCHAR(20) | NOT NULL, CHECK IN (EVALUATION, PROGRAM_SUGGESTION, MEAL_SUGGESTION) | Loại: đánh giá, gợi ý giáo án, gợi ý thực đơn |
| 6 | request_json | JSONB | NULL | Lựa chọn của người dùng khi yêu cầu |
| 7 | result_json | JSONB | NULL | Kết quả đã kiểm tra (đánh giá hoặc bản nháp) |
| 8 | status | VARCHAR(10) | NOT NULL, CHECK IN (SUCCEEDED, FAILED) | Trạng thái |
| 9 | error_code | VARCHAR(50) | NULL | Mã lỗi khi thất bại |
| 10 | ai_call_count | SMALLINT | NOT NULL, mặc định 0, CHECK 0 đến 10 | Số lần AI đã phản hồi, kể cả lần gọi lại, để tính hạn mức ngày |
| 11 | applied_at | TIMESTAMPTZ | NULL | Thời điểm áp dụng gợi ý thực đơn |
| 12 | client_request_id | UUID | NULL | Mã do ứng dụng sinh để chống gửi lặp |
| 13 | model | VARCHAR(100) | NULL | Model đã dùng |
| 14 | prompt_tokens | INTEGER | NULL | Số token đầu vào |
| 15 | completion_tokens | INTEGER | NULL | Số token đầu ra |
| 16 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm tạo |

Bảng được tạo ở V18, có chỉ mục (`user_id`, `domain`, `insight_date`, `kind`) để lấy đánh giá đã lưu trong ngày và đếm lượt, cùng chỉ mục UNIQUE một phần trên (`user_id`, `client_request_id`) khi mã yêu cầu khác NULL. Quản trị viên không có API đọc bảng này.

**25. Bảng kb_chunks**

Bảng: Bảng kb_chunks

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | VARCHAR(200) | PK | Mã đoạn dạng mã tài liệu kèm số thứ tự mục |
| 2 | doc_id | VARCHAR(120) | NOT NULL | Mã tài liệu nguồn trong thư mục knowledge |
| 3 | doc_title | TEXT | NOT NULL | Tiêu đề tài liệu |
| 4 | heading | TEXT | NOT NULL | Tiêu đề mục |
| 5 | content | TEXT | NOT NULL | Nội dung mục, gồm cả dòng ghi nguồn |
| 6 | source_type | VARCHAR(40) | NOT NULL | Loại nguồn |
| 7 | source_name | TEXT | NOT NULL | Tên nguồn, hiển thị ở mục Nguồn tham khảo |
| 8 | source_url | TEXT | NULL | Đường dẫn nguồn |
| 9 | license | TEXT | NULL | Giấy phép |
| 10 | evidence | VARCHAR(20) | NOT NULL | Mức bằng chứng |
| 11 | review_status | VARCHAR(20) | NOT NULL, CHECK IN (DRAFT, REVIEWED) | Trạng thái duyệt |
| 12 | attribution_notice | TEXT | NULL | Dòng ghi công theo giấy phép |
| 13 | content_hash | CHAR(64) | NOT NULL | Giá trị băm SHA-256 của chuỗi đem nhúng |
| 14 | embedding | VECTOR(768) | NULL | Vector nhúng đã chuẩn hóa độ dài 1 |
| 15 | embedding_model | VARCHAR(80) | NULL, CHECK cùng NULL với embedding | Mô hình nhúng |
| 16 | search_tsv | TSVECTOR | Cột sinh tự động từ heading và content | Dữ liệu tìm toàn văn (cấu hình simple) |
| 17 | updated_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm cập nhật |

Bảng được tạo ở V17 (kèm `CREATE EXTENSION vector`), chỉ chứa tài liệu công khai và không liên kết với người dùng. Cột `search_tsv` có chỉ mục GIN. Với vài trăm dòng, tìm theo vector bằng quét tuần tự đã đủ nhanh và chính xác nên em chưa tạo chỉ mục HNSW.

**26. Bảng admin_audit_logs**

Bảng: Bảng admin_audit_logs

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã nhật ký |
| 2 | actor_id | UUID | NOT NULL, FK users(id) | Quản trị viên thực hiện |
| 3 | action | VARCHAR(30) | NOT NULL, CHECK IN (CREATE, UPDATE, ACTIVATE, DEACTIVATE, LOCK, UNLOCK) | Hành động |
| 4 | entity_type | VARCHAR(20) | NOT NULL, CHECK IN (FOOD, EXERCISE, USER) | Loại đối tượng bị tác động |
| 5 | entity_id | UUID | NOT NULL | Mã đối tượng (không có khóa ngoại vì dùng chung cho nhiều bảng) |
| 6 | reason | VARCHAR(300) | NULL | Lý do (bắt buộc khi khóa tài khoản) |
| 7 | changed_fields | VARCHAR(500) | NULL | Tên các trường đã đổi, không chứa giá trị |
| 8 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm ghi |

### 2.6.2. Lược đồ cơ sở dữ liệu

Do số bảng nhiều, em trình bày lược đồ bằng một hình tổng quan chỉ có tên bảng và quan hệ, sau đó là các hình chi tiết theo nhóm chức năng có kèm cột. Ký hiệu cuối đường nối thể hiện bội số: một và chỉ một, không hoặc một, không hoặc nhiều.

Hình dưới đây là lược đồ tổng quan. Bảng `users` là trung tâm; hầu hết dữ liệu cá nhân đều tham chiếu tới nó. Bảng `kb_chunks` không có quan hệ với bảng nào nên không vẽ trong hình tổng quan.

![Hình: Lược đồ tổng quan cơ sở dữ liệu](diagrams/erd-tong-quan.png)

Nhóm tài khoản gồm `users`, `auth_sessions`, `refresh_tokens` và `password_reset_tokens`, phục vụ đăng nhập theo phiên và đặt lại mật khẩu.

![Hình: Lược đồ nhóm tài khoản](diagrams/erd-tai-khoan.png)

Nhóm sức khỏe gồm hồ sơ, mục tiêu dinh dưỡng và nhật ký cân nặng của người dùng.

![Hình: Lược đồ nhóm sức khỏe](diagrams/erd-suc-khoe.png)

Nhóm giáo án và lịch tập gồm thư viện bài tập, giáo án (có cột xóa mềm `deleted_at`), buổi tập, bài trong buổi và lịch tập.

![Hình: Lược đồ nhóm giáo án và lịch tập](diagrams/erd-giao-an.png)

Nhóm nhật ký buổi tập lưu kết quả thực tế theo từng bài và từng hiệp; mỗi lịch tập có tối đa một nhật ký, buổi tập tự do không gắn lịch.

![Hình: Lược đồ nhóm nhật ký buổi tập](diagrams/erd-nhat-ky-tap.png)

Nhóm dinh dưỡng gồm danh mục món ăn và thực đơn theo ngày.

![Hình: Lược đồ nhóm dinh dưỡng](diagrams/erd-dinh-duong.png)

Nhóm AI và quản trị gồm hội thoại, tin nhắn, yêu cầu gọi AI, nguồn tri thức của từng câu trả lời, đánh giá và gợi ý AI, kho tri thức `kb_chunks` (bảng độc lập, không có quan hệ) và nhật ký thao tác của quản trị viên.

![Hình: Lược đồ nhóm AI và quản trị](diagrams/erd-ai-quan-tri.png)

### 2.6.3. Thay đổi cơ sở dữ liệu của phiên bản v2

Phiên bản v2 giữ khóa chính UUID (tài liệu thiết kế dữ liệu của đặc tả ghi BIGINT, em chủ động không đổi vì đổi khóa chính toàn bộ lược đồ tương đương viết lại), không sửa các migration đã chạy mà thêm migration mới, và nạp dữ liệu danh mục lớn bằng trình nhập thay vì Flyway. Bảng sau tổng hợp thay đổi theo từng đợt.

Bảng: Tổng hợp thay đổi cơ sở dữ liệu của phiên bản v2
| Đợt | Migration | Thay đổi chính |
|---|---|---|
| 1 | V24 đến V28 | Thêm `equipment`, `muscle_groups`, `exercise_muscle_groups`, `exercise_equipment`; làm lại bảng bài tập (mã định danh dạng chuỗi, bước thực hiện, lỗi thường gặp và lưu ý an toàn dạng JSONB, độ hiển thị, xóa mềm); thêm `user_preferences`, `user_equipment_preferences`, `favorite_exercises`, `favorite_foods`; làm lại bảng món ăn; thêm `dataset_import_batches` và hai bảng sổ đăng ký nhập; bỏ trường media của Gym Visual |
| 3 | V29, V30 | `users` thêm nhà cung cấp đăng nhập, thời điểm xác thực email, trạng thái PENDING; `refresh_tokens` và `auth_sessions` thêm đối tượng sử dụng; thêm `otp_codes` và `security_rate_limit_events`; xóa `password_reset_tokens`; thêm `audit_logs` và chuyển dữ liệu từ `admin_audit_logs` |
| 4 | V31, V32 | Thêm `user_profiles`; `health_profiles`, `nutrition_targets`, `weight_logs` đổi theo đặc tả (giới tính dùng để tính, cân nặng mục tiêu, trạng thái tính, ngày ghi); V32 viết bằng Java để tính lại chỉ số cho mọi hồ sơ cũ bằng đúng bộ tính của v2 |
| 5 | V33 trở đi | `workout_programs` có loại và trạng thái; `workout_exercises` có số lần lặp từ-đến, thời lượng, ghi chú; `workout_schedules` có trạng thái mới; thêm `workout_sessions`, `personal_records`, `personal_record_events`; `workout_logs` gắn với buổi tập, đổi tên các bảng log bài và hiệp; dữ liệu buổi tập cũ được chuyển thành buổi tập đã hoàn thành |
| 6 | từ V40 (dự kiến) | Thêm `notifications`, `notification_preferences`, `ai_consent_settings`, `ai_consent_histories`; `meal_plans` thêm bản chụp mục tiêu; `meal_entries` thêm khối lượng nhập; có thể thêm `meal_templates` |
| 7 | (dự kiến) | Thêm bảng quản lý media (`media_objects`) và liên kết ảnh đại diện, ảnh bài tập |

Các bảng mới quan trọng nhất đã xây dựng được mô tả dưới đây.

**27. Bảng otp_codes**

Bảng: Bảng otp_codes

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã bản ghi |
| 2 | user_id | UUID | NULL, FK users(id) | Người nhận mã; NULL với yêu cầu mồi chống dò email chưa đăng ký |
| 3 | destination | VARCHAR(254) | NOT NULL | Email nhận mã |
| 4 | purpose | VARCHAR(30) | NOT NULL | Mục đích: đăng ký hoặc đặt lại mật khẩu |
| 5 | code_hash | VARCHAR(255) | NOT NULL | Giá trị băm BCrypt của mã 6 số, không lưu mã gốc |
| 6 | attempt_count, max_attempts | SMALLINT | NOT NULL | Số lần nhập sai và số lần tối đa |
| 7 | expires_at | TIMESTAMPTZ | NOT NULL | Hạn của mã (10 phút) |
| 8 | resend_available_at | TIMESTAMPTZ | NOT NULL | Thời điểm được gửi lại mã (sau 60 giây) |
| 9 | consumed_at | TIMESTAMPTZ | NULL | Thời điểm đã dùng |
| 10 | pending_password_hash | VARCHAR(255) | NULL | Mật khẩu đã băm gắn với đúng lần đăng ký này |

**28. Bảng audit_logs**

Bảng: Bảng audit_logs

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã bản ghi |
| 2 | actor_id | UUID | NULL, FK users(id) | Người thực hiện |
| 3 | actor_role | VARCHAR(20) | NULL | Vai trò người thực hiện |
| 4 | action | VARCHAR(80) | NOT NULL | Hành động |
| 5 | target_type, target_id | VARCHAR(80), UUID | target_type NOT NULL | Đối tượng bị tác động |
| 6 | result | VARCHAR(20) | NOT NULL, CHECK IN (SUCCEEDED, DENIED, FAILED) | Kết quả |
| 7 | change_summary | JSONB | NULL | Tóm tắt thay đổi đã che dữ liệu nhạy cảm |
| 8 | correlation_id | VARCHAR(100) | NOT NULL | Mã tương quan của yêu cầu |
| 9 | ip_address, user_agent | INET, VARCHAR(255) | NULL | Nguồn yêu cầu |
| 10 | created_at | TIMESTAMPTZ | NOT NULL, mặc định now() | Thời điểm ghi |

**29. Bảng user_profiles**

Bảng: Bảng user_profiles

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã bản ghi |
| 2 | user_id | UUID | NOT NULL, UNIQUE, FK users(id) | Chủ hồ sơ |
| 3 | display_name | VARCHAR(120) | NOT NULL, CHECK khác rỗng | Tên hiển thị |
| 4 | avatar_media_id | UUID | NULL | Ảnh đại diện, luôn rỗng cho tới khi có đợt media |
| 5 | timezone | VARCHAR(64) | NOT NULL, mặc định Asia/Ho_Chi_Minh | Múi giờ |
| 6 | locale | VARCHAR(10) | NOT NULL, mặc định vi-VN | Ngôn ngữ |

**30. Bảng equipment và muscle_groups**

Bảng: Bảng equipment và muscle_groups

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã bản ghi |
| 2 | code | VARCHAR(50) | NOT NULL, UNIQUE | Mã chuẩn (ví dụ DUMBBELL, CHEST); có 20 mã thiết bị và 20 mã nhóm cơ theo kế hoạch đợt 1 |
| 3 | name, name_en | VARCHAR(100) | NOT NULL | Tên tiếng Việt và tiếng Anh |
| 4 | description | TEXT | NULL | Mô tả |
| 5 | is_active | BOOLEAN | NOT NULL, mặc định TRUE | Còn sử dụng |
| 6 | sort_order, region | SMALLINT, VARCHAR(12) | sort_order của thiết bị; region của nhóm cơ | Thứ tự hiển thị; vùng cơ thể để lọc và vẽ sơ đồ cơ |

**31. Bảng workout_sessions**

Bảng: Bảng workout_sessions

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã buổi tập |
| 2 | user_id | UUID | NOT NULL, FK users(id) | Người tập |
| 3 | workout_schedule_id | UUID | NOT NULL, FK workout_schedules(id) | Lịch được thực hiện |
| 4 | status | VARCHAR(20) | NOT NULL, mặc định IN_PROGRESS | IN_PROGRESS, PAUSED, COMPLETED, DISCARDED |
| 5 | title | VARCHAR(160) | NOT NULL | Tên buổi |
| 6 | started_at, paused_at, finished_at, discarded_at | TIMESTAMPTZ | started_at NOT NULL | Các mốc thời gian |
| 7 | total_paused_seconds | INTEGER | NOT NULL, mặc định 0 | Tổng thời gian tạm dừng |
| 8 | planned_snapshot | JSONB | NOT NULL | Bản chụp các bài dự kiến lúc bắt đầu |
| 9 | start_request_key, finish_request_key | VARCHAR(100) | NULL | Khóa chống gửi lặp |
| 10 | version | INTEGER | NOT NULL, mặc định 0 | Số phiên bản (khóa lạc quan) |

**32. Bảng personal_records và personal_record_events**

Bảng: Bảng personal_records và personal_record_events

| STT | Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|---|
| 1 | id | UUID | PK | Mã bản ghi |
| 2 | user_id, exercise_id | UUID | NOT NULL, FK | Người dùng và bài tập; `personal_records` UNIQUE theo (user_id, exercise_id, record_type) |
| 3 | record_type | VARCHAR(20) | NOT NULL, CHECK IN (MAX_WEIGHT, MAX_REPS, MAX_VOLUME) | Loại kỷ lục |
| 4 | value | NUMERIC(12,2) | NOT NULL, CHECK từ 0 | Giá trị kỷ lục |
| 5 | previous_value | NUMERIC(12,2) | NULL | Chỉ có ở `personal_record_events`: giá trị trước khi bị phá |
| 6 | achieved_at | TIMESTAMPTZ | NOT NULL | Thời điểm đạt |
| 7 | workout_log_id | UUID | NOT NULL, FK workout_logs(id) | Nhật ký buổi tập tạo ra kỷ lục |

Hình dưới đây là lược đồ nhóm buổi tập của phiên bản v2, thay cho lược đồ nhật ký buổi tập của v1 ở mục 2.6.2.

![Hình: Lược đồ nhóm buổi tập và kỷ lục của phiên bản v2](diagrams/erd-buoi-tap-v2.png)

Các bảng của đợt 6 chưa được xây dựng, thiết kế đã chốt như sau. Bảng `notifications` gồm loại (nhắc lịch tập, uống nước, tiến độ, hệ thống), tiêu đề, nội dung, trạng thái (SCHEDULED, SENT, READ, CANCELLED, FAILED), thời điểm hẹn, gửi và đọc, dữ liệu điều hướng dạng JSONB, khóa chống trùng duy nhất theo người dùng và thời điểm xóa mềm. Bảng `notification_preferences` lưu cờ bật tắt từng loại nhắc, khoảng giờ yên lặng 22 giờ đến 7 giờ và múi giờ, tạo khi người dùng mở lần đầu. Bảng `ai_consent_settings` (duy nhất theo người dùng, trạng thái ENABLED hoặc DISABLED, mặc định DISABLED) và `ai_consent_histories` (ghi mỗi lần đổi trong cùng giao dịch) quản lý việc đồng ý sử dụng dữ liệu cho AI.

## 2.7. Kết luận chương

Chương II đã trình bày quá trình phân tích và thiết kế hệ thống VieGym từ yêu cầu tới các mô hình kỹ thuật. Các kịch bản được xây dựng theo từng công việc trọn vẹn của người dùng, chia thành ba nhóm gắn với đề tài: luyện tập, sức khỏe và dinh dưỡng, trợ lý AI; các chức năng gợi ý của AI được đặt ngay trong công việc mà chúng hỗ trợ. Các biểu đồ lớp và biểu đồ tuần tự mô tả thống nhất các nghiệp vụ chính; mỗi biểu đồ tuần tự thể hiện luôn API REST được gọi, trong đó nhấn mạnh những điểm xử lý dễ sai: gửi lặp, đồng thời, xung đột phiên bản, xóa mà vẫn giữ lịch sử và lỗi dịch vụ AI. Các chức năng AI được thiết kế theo nguyên tắc AI chỉ đề xuất: truy xuất tri thức và kiểm tra kết quả do backend làm, dữ liệu chỉ được ghi khi người dùng xác nhận.

Về dữ liệu, cơ sở dữ liệu gồm 26 bảng nghiệp vụ trên PostgreSQL (trong đó kho tri thức dùng tiện ích pgvector) với các ràng buộc khóa, kiểm tra giá trị và chỉ mục được kiểm soát bằng migration Flyway; dữ liệu lịch sử như buổi tập đã ghi và thực đơn đã lập được sao chụp để không đổi khi danh mục thay đổi. Đây là cơ sở để chương III trình bày kết quả cài đặt hệ thống.

Ở v2, cơ sở dữ liệu có thêm các bảng của đợt 1 đến 5 (mục 2.6.3) và vẫn dùng khóa chính UUID. Các thay đổi của đợt 6 và 7 hiện mới ở mức thiết kế; các hình ở chương này được vẽ theo v1 trừ những hình có ghi rõ v2.
