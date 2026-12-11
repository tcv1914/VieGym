## 2.4. Kiến trúc phần mềm

### 2.4.1. Kiến trúc phân tầng của backend

Backend VieGym được xây dựng bằng Spring Boot theo kiến trúc phân tầng Controller–Service–Repository. Mỗi nghiệp vụ (xác thực, hồ sơ sức khỏe, luyện tập, dinh dưỡng, AI Coach, quản trị) là một gói riêng trong `com.viegym.backend`, bên trong lại tách thành controller, service, repository, entity và dto. Cách chia theo nghiệp vụ giúp em sửa một chức năng mà không phải đụng tới các chức năng khác.

Hình dưới đây mô tả các tầng và hướng phụ thuộc giữa chúng. Yêu cầu từ ứng dụng Flutter hoặc trang quản trị React luôn đi qua lớp bảo mật trước khi tới Controller.

![Hình: Kiến trúc phân tầng của hệ thống VieGym](diagrams/kien-truc-phan-tang.png)

Trách nhiệm của từng tầng như sau.

- **Lớp bảo mật** (`SecurityConfig`, `SessionJwtConverter`): kiểm tra chữ ký, thời hạn và các claim của access token JWT; đối chiếu phiên đăng nhập trong cơ sở dữ liệu; chặn `/api/v1/admin/**` với người không có vai trò ADMIN. Các endpoint công khai chỉ gồm nhóm `/auth` (đăng ký, đăng nhập, làm mới token, đăng xuất, quên và đặt lại mật khẩu), `/system/health` và `/media/**`.
- **Controller** (`AuthController`, `WorkoutLogController`, `WorkoutStatsController`, `WorkoutCalendarController`, `MealPlanController`, `AiCoachController`, `AiInsightController`, `AdminController`...): nhận yêu cầu HTTP, kiểm tra dữ liệu đầu vào bằng Bean Validation, lấy định danh người dùng từ token (không nhận `userId` từ body) rồi gọi Service.
- **Service** (`AuthService`, `SessionService`, `HealthProfileService`, `WorkoutLogService`, `WorkoutStatsService`, `WorkoutCalendarService`, `MealPlanService`, `AiCoachService`, `InsightService`, `ProgramSuggestionService`, `MealSuggestionService`, `AdminFoodService`...): chứa quy tắc nghiệp vụ và ranh giới giao dịch. Các thao tác ghi dữ liệu của một người dùng khóa hàng `users` (`SELECT ... FOR UPDATE`) để hai yêu cầu đồng thời không làm sai số liệu.
- **Repository** (Spring Data JPA, ví dụ `UserRepository`, `FoodRepository`, `WorkoutLogRepository`): truy cập PostgreSQL. Cấu trúc bảng do Flyway quản lý qua các migration từ V1 đến V20. Một số truy vấn thống kê (kỷ lục, tiến bộ, lịch tháng, chuỗi ngày tập), truy xuất kho tri thức và bảng `ai_insights` dùng `JdbcTemplate` với câu SQL gom nhóm thay vì thực thể JPA, để tính trong một truy vấn mà không lặp N+1.
- **Xử lý lỗi** (`GlobalExceptionHandler`, `ApiException`, `ApiError`): mọi lỗi nghiệp vụ được ném dưới dạng `ApiException` và chuyển thành phản hồi JSON có định dạng thống nhất.

Ngoài ra, `AiCoachService` và các service gợi ý (qua `StructuredGenerator`) gọi dịch vụ `ai-service` (FastAPI) qua `HttpAiClient` bằng khóa nội bộ `X-Internal-Key`; `ai-service` mới gọi Gemini. `KnowledgeRetriever` cũng dùng `HttpAiClient` để nhúng câu hỏi trước khi truy vấn kho tri thức. Ứng dụng di động không bao giờ gọi trực tiếp `ai-service` hay Gemini.

### 2.4.2. Cấu trúc ứng dụng Flutter

Ứng dụng Android được viết bằng Flutter, dùng `flutter_riverpod` để quản lý trạng thái, gói `http` để gọi API và `flutter_secure_storage` để lưu refresh token. Mã nguồn trong `mobile/lib` chia thành ba phần: `app` (khung ứng dụng, thanh điều hướng `home_shell.dart` và các tab con `section_tabs.dart`), `core` (ApiClient, định dạng ngày và số, thành phần giao diện chung) và `features`.

Mỗi tính năng trong `features` (`auth`, `health`, `exercise`, `workout`, `nutrition`, `weight`, `dashboard`, `ai`) được chia theo ba lớp nhỏ:

- `data`: lớp gọi API (`*_api.dart`) và mô hình dữ liệu (`*_models.dart`);
- `application`: controller hoặc provider của Riverpod giữ trạng thái màn hình;
- `presentation`: các màn hình và widget, ví dụ `LoginPage`, `RegisterPage`, `ForgotPasswordPage`, `HealthProfileFormPage`, `ScheduleWeekPage`, `LogFormPage`, `MealPlanPage`, `DashboardPage`, `ChatPage`.

Riêng `workout` và `nutrition` có thêm thư mục con (`program`, `schedule`, `log`, `progress`, `calendar`; `food`, `meal`) vì mỗi phần có nhiều màn hình; `ai` có thư mục con `insight` cho thẻ Huấn luyện viên AI và các bảng gợi ý.

Từ đợt cập nhật giao diện ngày 01/12/2026, thanh điều hướng dưới gom lại thành năm tab: Tổng quan, Tập luyện, Dinh dưỡng, Sức khỏe và AI Coach. Tab Tập luyện có ba tab con (Lịch tập, Giáo án, Bài tập), tab Dinh dưỡng có hai tab con (Thực đơn, Món ăn). Lựa chọn tab và tab con được giữ trong các provider Riverpod (`homeTabProvider`, `trainingTabProvider`, `nutritionTabProvider`), nên màn Tổng quan có thể chuyển thẳng tới đúng tab con; mỗi tab chỉ được dựng ở lần mở đầu tiên rồi giữ nguyên trạng thái. Luồng dữ liệu một chiều: màn hình gọi controller, controller gọi lớp API, lớp API gọi `ApiClient`; kết quả quay ngược lại theo trạng thái Riverpod để màn hình tự dựng lại.

### 2.4.3. Luồng xác thực bằng JWT access token và refresh token

Hệ thống dùng JWT có kiểm tra trạng thái phiên ở cơ sở dữ liệu. Khi đăng nhập thành công, backend tạo một phiên (`auth_sessions`, hạn tuyệt đối 30 ngày) và cấp hai loại token:

- **Access token**: JWT ký RS256, hạn 15 phút, chứa các claim `sub` (mã người dùng) và `sid` (mã phiên). Vai trò và trạng thái tài khoản không nằm trong token mà được đọc từ cơ sở dữ liệu ở mỗi yêu cầu.
- **Refresh token**: chuỗi ngẫu nhiên 32 byte; cơ sở dữ liệu chỉ lưu giá trị băm SHA-256. Mỗi lần làm mới, token cũ được đánh dấu đã dùng (`consumed_at`) và cấp token mới trong cùng phiên (xoay vòng).

Ở mỗi yêu cầu riêng tư, `SessionService.authenticate` kiểm tra phiên còn hiệu lực và tài khoản không bị khóa. Nhờ vậy, đăng xuất hoặc khóa tài khoản có hiệu lực ngay ở yêu cầu kế tiếp thay vì phải chờ access token hết hạn. Nếu một refresh token đã dùng bị gửi lại, hệ thống coi token có thể đã bị lộ và thu hồi mọi phiên của người dùng đó. Trên ứng dụng, access token chỉ nằm trong bộ nhớ, refresh token nằm trong bộ lưu trữ bảo mật; khi gặp mã 401, `ApiClient` làm mới token một lần rồi gửi lại yêu cầu tối đa một lần. Các sơ đồ tuần tự đăng nhập và làm mới token ở mục 2.6 trình bày chi tiết luồng này.

## 2.5. Biểu đồ lớp thực thể

Các lớp thực thể nằm trong các gói `entity` của backend và ánh xạ một-một với bảng trong cơ sở dữ liệu. Để biểu đồ dễ đọc, em chia thành bốn nhóm: tài khoản và sức khỏe, luyện tập, dinh dưỡng, AI và quản trị; riêng phần AI gợi ý và kho tri thức không có lớp thực thể JPA nên được trình bày bằng biểu đồ lớp thiết kế ở mục cuối. Mọi lớp đều có thuộc tính khóa chính `id` kiểu UUID; các thuộc tính thời gian `createdAt`, `updatedAt` được lược bớt ở một số lớp để hình gọn hơn.

### 2.5.1. Nhóm tài khoản và sức khỏe

Lớp `User` là trung tâm: một người dùng có nhiều phiên đăng nhập `AuthSession`, mỗi phiên có nhiều `RefreshToken`, và có thể có nhiều mã đặt lại mật khẩu `PasswordResetToken`. Mỗi người dùng có tối đa một `HealthProfile` và một `NutritionTarget` (kết quả tính của `HealthCalculator` từ hồ sơ), đồng thời có nhiều bản ghi cân nặng `WeightLog`.

![Hình: Biểu đồ lớp nhóm tài khoản và sức khỏe](diagrams/lop-tai-khoan-suc-khoe.png)

### 2.5.2. Nhóm luyện tập

Thư viện `Exercise` được dùng chung. `WorkoutProgram` là giáo án, có thể là giáo án mẫu (`template`, không thuộc người dùng nào) hoặc giáo án của người dùng sao chép từ mẫu. Một giáo án gồm các buổi `WorkoutDay`, mỗi buổi gồm các bài `WorkoutExercise` với số hiệp, số lần lặp và thời gian nghỉ mục tiêu. Người dùng xếp `WorkoutSchedule` cho từng buổi theo ngày; khi tập xong, `WorkoutLog` ghi lại kết quả gồm các bài `WorkoutLogExercise` và từng hiệp `WorkoutSetLog`. Các thuộc tính có hậu tố `Snapshot` lưu lại tên buổi, tên giáo án và tên bài tại thời điểm ghi để lịch sử không đổi khi danh mục bị sửa. Từ đợt v1.1, `WorkoutLog` có thể không gắn lịch (buổi tập tự do, khi đó bắt buộc có `clientRequestId` để chống gửi lặp) và có `revision` để kiểm tra xung đột khi sửa, xóa. Từ đợt v1.4, `WorkoutProgram` có `deletedAt` để xóa mềm. Kỷ lục cá nhân không có lớp riêng mà được `WorkoutStatsService` tính lúc đọc từ `WorkoutSetLog`.

![Hình: Biểu đồ lớp nhóm luyện tập](diagrams/lop-luyen-tap.png)

### 2.5.3. Nhóm dinh dưỡng

`FoodCategory` phân loại `Food`. Mỗi món có giá trị dinh dưỡng trên một khẩu phần, nhãn chất lượng dữ liệu `dataQuality` (SOURCED, ESTIMATED, DEMO) và số hiệu chỉnh `revision`. Người dùng có một `MealPlan` cho mỗi ngày, gồm các `MealEntry`. Mỗi `MealEntry` vừa tham chiếu món ăn vừa sao chụp giá trị dinh dưỡng tại thời điểm thêm, nên thực đơn đã lập không bị thay đổi khi quản trị viên sửa số liệu món ăn.

![Hình: Biểu đồ lớp nhóm dinh dưỡng](diagrams/lop-dinh-duong.png)

### 2.5.4. Nhóm AI và quản trị

`AiConversation` là một cuộc hội thoại gồm nhiều `AiMessage` (vai trò USER hoặc ASSISTANT). `AiChatRequest` theo dõi từng lượt hỏi: trạng thái xử lý, mã lỗi, số lần thử, model và số token; mỗi yêu cầu trỏ tới đúng một câu hỏi và có thể trỏ tới một câu trả lời. `AiMessageSource` ghi các đoạn tri thức đã đưa vào lời nhắc của một câu trả lời (thứ hạng, độ tương đồng, có được trích dẫn hay không). `AuditLog` ghi lại các thao tác của quản trị viên trên món ăn, bài tập và tài khoản.

![Hình: Biểu đồ lớp nhóm AI và quản trị](diagrams/lop-ai-quan-tri.png)

### 2.5.5. Nhóm lớp xử lý AI gợi ý và kho tri thức

Bảng `ai_insights` và `kb_chunks` được đọc ghi trực tiếp bằng `JdbcTemplate` (qua `AiInsightStore` và `KnowledgeRetriever`) nên không có lớp thực thể. Hình dưới đây là biểu đồ lớp thiết kế của gói `ai.insight` cùng hai lớp dùng chung. `AiInsightController` nhận yêu cầu và chuyển cho ba service: `InsightService` (nhắc nhở và đánh giá, nhắc nhở do `InsightReminders` tính bằng quy tắc), `ProgramSuggestionService` và `MealSuggestionService` (gợi ý và áp dụng). Cả ba dùng `StructuredGenerator` để gọi AI sinh JSON, kiểm tra và gọi lại khi sai; `AiQuota` đếm hạn mức AI hằng ngày chung với chatbot; `AiInsightStore` lưu đánh giá và bản nháp. `AiClient` là giao diện gọi `ai-service`, có ba phương thức tương ứng ba endpoint nội bộ; khi kiểm thử được thay bằng bản giả.

![Hình: Biểu đồ lớp thiết kế phần AI gợi ý và kho tri thức](diagrams/lop-ai-goi-y.png)

## 2.6. Biểu đồ tuần tự

Các biểu đồ dưới đây mô tả luồng xử lý của những chức năng chính, theo mô hình màn hình (Flutter hoặc React) gọi Controller, Controller gọi Service, Service gọi Repository. Tên lớp lấy từ mã nguồn thực tế; các nhánh `alt` thể hiện những trường hợp lỗi chính cùng mã lỗi trả về.

### 2.6.1. Đăng nhập

Người dùng nhập email và mật khẩu trên `LoginPage`. `AuthService.login` trước hết hỏi `LoginAttemptLimiter` xem email hoặc địa chỉ IP có đang bị chặn do đăng nhập sai nhiều lần hay không; việc kiểm tra này diễn ra trước khi so mật khẩu nên đoán đúng trong lúc bị chặn cũng không thành công. Sau đó dịch vụ tìm người dùng và so mật khẩu bằng BCrypt. Khi email không tồn tại, hệ thống vẫn so với một giá trị băm giả để thời gian phản hồi gần như nhau, và chỉ trả chung thông báo `INVALID_CREDENTIALS`.

![Hình: Biểu đồ tuần tự chức năng đăng nhập](diagrams/td-dang-nhap.png)

Chỉ khi mật khẩu đúng, hệ thống mới kiểm tra tài khoản bị khóa (`ACCOUNT_LOCKED`) để không lộ trạng thái cho người đoán mò. Trường hợp hợp lệ, `SessionService.start` tạo phiên mới, `TokenService` cấp access token JWT và refresh token; ứng dụng ghi refresh token vào bộ lưu trữ bảo mật rồi mới chuyển vào màn hình chính.

### 2.6.2. Đăng ký

Ứng dụng kiểm tra quy tắc mật khẩu ngay trên `RegisterPage`, sau đó gửi yêu cầu tới `AuthController`. Backend kiểm tra lại dữ liệu bằng Bean Validation, kiểm tra độ dài mật khẩu không quá 72 byte do giới hạn của BCrypt, rồi kiểm tra email đã tồn tại chưa.

![Hình: Biểu đồ tuần tự chức năng đăng ký](diagrams/td-dang-ky.png)

Kiểm tra sớm giúp báo lỗi rõ ràng, nhưng chốt chặn thực sự là ràng buộc UNIQUE trên `users.email`: nếu hai yêu cầu đăng ký đồng thời vượt qua bước kiểm tra, yêu cầu sau vẫn nhận `409 EMAIL_ALREADY_EXISTS`. Đăng ký không tự đăng nhập; ứng dụng chuyển người dùng về màn hình đăng nhập.

### 2.6.3. Làm mới token

Khi access token hết hạn, `ApiClient` nhận mã 401 và gọi `POST /auth/refresh` với refresh token đang lưu. `SessionService.refresh` khóa hàng token theo giá trị băm để các yêu cầu đồng thời được xử lý tuần tự.

![Hình: Biểu đồ tuần tự chức năng làm mới token](diagrams/td-lam-moi-token.png)

Có bốn kết quả lỗi: token không tồn tại hoặc hết hạn hoặc phiên đã thu hồi (`INVALID_REFRESH_TOKEN`); tài khoản bị khóa (`ACCOUNT_LOCKED`); và trường hợp quan trọng nhất là token đã được dùng rồi mà bị gửi lại. Khi đó hệ thống thu hồi mọi phiên của người dùng vì không thể phân biệt lỗi của client với việc token bị đánh cắp. Trường hợp hợp lệ, token cũ được đánh dấu đã dùng và cặp token mới được cấp trong cùng phiên.

### 2.6.4. Quên và đặt lại mật khẩu

Chức năng gồm hai bước. Ở bước một, người dùng nhập email trên `ForgotPasswordPage`; `PasswordResetService.requestCode` tạo mã 6 chữ số, lưu giá trị băm SHA-256 kèm mã người dùng, vô hiệu mã cũ và phát sự kiện để gửi email bất đồng bộ. Endpoint luôn trả 204 dù email có tồn tại hay không để không lộ thông tin tài khoản; yêu cầu vượt giới hạn theo email hoặc theo IP thì chỉ không gửi mã.

![Hình: Biểu đồ tuần tự chức năng quên và đặt lại mật khẩu](diagrams/td-quen-mat-khau.png)

Ở bước hai, người dùng nhập mã và mật khẩu mới. Mã sai làm tăng `attempt_count`, tối đa 5 lần thì mã bị vô hiệu; mọi trường hợp sai, hết hạn, đã dùng hay email không tồn tại đều trả cùng `400 INVALID_RESET_CODE`. Khi thành công, mật khẩu được đổi và toàn bộ phiên đăng nhập cũ bị thu hồi nên người dùng phải đăng nhập lại.

### 2.6.5. Cập nhật hồ sơ sức khỏe và tính chỉ số

Người dùng nhập giới tính, ngày sinh, chiều cao, cân nặng, mức vận động và mục tiêu trên `HealthProfileFormPage`. `HealthProfileService.put` khóa hàng `users`, kiểm tra tuổi hợp lệ theo múi giờ của người dùng rồi nhờ `HealthCalculator` tính BMI, BMR (công thức Mifflin–St Jeor), TDEE, lượng kcal mục tiêu và các chỉ tiêu protein, carbs, fat.

![Hình: Biểu đồ tuần tự chức năng cập nhật hồ sơ sức khỏe](diagrams/td-ho-so-suc-khoe.png)

Hồ sơ và mục tiêu dinh dưỡng được ghi trong cùng một giao dịch; nếu một bước lỗi thì không lưu gì cả. Việc đọc hồ sơ (`GET /health-profile/me`) không tính lại mục tiêu, nên số liệu chỉ thay đổi khi người dùng chủ động cập nhật hồ sơ.

### 2.6.6. Lập lịch tập tuần

Từ `ScheduleFormPage`, người dùng chọn một buổi trong giáo án của mình, ngày và giờ tập. `WorkoutScheduleService.create` chỉ chấp nhận buổi thuộc giáo án của chính người dùng; buổi của người khác hoặc của giáo án mẫu bị trả `404 NOT_FOUND`, buổi đã bị gỡ khỏi giáo án trả `409 INVALID_STATE`.

![Hình: Biểu đồ tuần tự chức năng lập lịch tập](diagrams/td-lich-tap.png)

Dịch vụ cũng không cho xếp lịch vào ngày đã qua, không cho quá 5 buổi một ngày và từ chối nếu buổi chứa bài tập đã bị ẩn. Lịch mới có trạng thái `SCHEDULED` và hiển thị trên `ScheduleWeekPage`.

### 2.6.7. Xóa giáo án

Trên `ProgramDetailPage`, người dùng chọn xóa và xác nhận. `WorkoutProgramService.delete` khóa hàng `users` như mọi thao tác ghi giáo án, rồi chỉ tìm giáo án của chính người dùng chưa bị xóa; giáo án mẫu hoặc của người khác trả `404 NOT_FOUND`.

![Hình: Biểu đồ tuần tự chức năng xóa giáo án](diagrams/td-xoa-giao-an.png)

Nếu chưa có lịch nào trỏ vào các buổi của giáo án, dịch vụ xóa hẳn và nhờ khóa ngoại `ON DELETE CASCADE` xóa luôn buổi và bài. Nếu đã có lịch, xóa hẳn sẽ làm mất dấu vết lịch sử nên dịch vụ chọn xóa mềm: hủy các lịch `SCHEDULED`, đặt `deleted_at` và tắt `is_active`. Mọi truy vấn giáo án của người dùng đều lọc `deleted_at IS NULL`, nên giáo án đã xóa biến mất khỏi ứng dụng nhưng lịch đã tập và nhật ký vẫn hiển thị đúng tên cũ.

### 2.6.8. Ghi buổi tập

Sau khi tập, người dùng nhập số hiệp, số lần lặp và mức tạ trên `LogFormPage`. `WorkoutLogService.create` khóa người dùng và khóa dòng lịch tập, rồi lưu `WorkoutLog` cùng các bài và hiệp, đồng thời chuyển trạng thái lịch sang `COMPLETED` trong cùng giao dịch.

![Hình: Biểu đồ tuần tự chức năng ghi buổi tập](diagrams/td-ghi-buoi-tap.png)

Trường hợp lịch đã có kết quả ghi (người dùng bấm hai lần hoặc gửi lại sau khi mất mạng), dịch vụ không tạo bản ghi thứ hai mà trả `409 WORKOUT_ALREADY_LOGGED` kèm `workoutLogId` của bản ghi hiện có để ứng dụng mở ra. Việc chống ghi lặp còn được bảo vệ ở mức cơ sở dữ liệu bằng ràng buộc UNIQUE trên `workout_logs.schedule_id`. Lịch đã hủy hoặc chưa tới ngày tập trả `409 INVALID_STATE`.

### 2.6.9. Xóa buổi tập đã ghi

Sửa và xóa buổi tập dùng khóa lạc quan bằng cột `revision`. Khi xóa, `LogDetailPage` gửi `DELETE /workout-logs/{id}?revision=N`; `WorkoutLogService.delete` khóa người dùng, nhật ký và lịch liên quan theo cùng thứ tự với thao tác ghi để tránh khóa chéo.

![Hình: Biểu đồ tuần tự chức năng xóa buổi tập đã ghi](diagrams/td-xoa-buoi-tap.png)

Nếu `revision` không khớp, người dùng nhận `409 VERSION_CONFLICT` kèm `currentRevision` (cùng mã với xung đột phiên bản của giáo án và trang quản trị). Xóa thành công làm lịch của buổi theo lịch quay về `SCHEDULED` để có thể ghi lại. Luồng sửa (`PUT`) tương tự: thay toàn bộ bài và hiệp, tăng `revision`, và trả lại danh sách kỷ lục mới của buổi tập. Vì kỷ lục và chuỗi ngày tập được tính lúc đọc nên không cần cập nhật bảng phụ nào.

### 2.6.10. Xem lịch tháng và chuỗi ngày tập

`MonthCalendarPage` gọi `GET /workout-calendar?month=YYYY-MM`. `WorkoutCalendarService` đếm số buổi đã ghi và số lịch theo trạng thái bằng hai truy vấn gom nhóm theo ngày, sau đó tính chuỗi ngày tập bằng cách duyệt các ngày tập riêng biệt tới hôm nay.

![Hình: Biểu đồ tuần tự chức năng xem lịch tháng và chuỗi ngày tập](diagrams/td-lich-thang.png)

Phương thức `streak(userId)` được `DashboardService` gọi lại để hiển thị chuỗi trên màn Tổng quan, nhờ đó hai màn luôn cùng một con số. "Hôm nay" được xác định theo múi giờ của người dùng và lấy từ `Clock` để kiểm thử được các trường hợp ranh giới ngày.

### 2.6.11. Lập thực đơn ngày

Người dùng chọn món, bữa ăn và số khẩu phần trên `MealPlanPage`. `MealPlanService.add` khóa người dùng, kiểm tra món tồn tại và còn hiển thị (`FOOD_INACTIVE` nếu đã bị ẩn), tìm hoặc tạo `MealPlan` của ngày đó và kiểm tra giới hạn số món trong ngày (`MEAL_PLAN_LIMIT`).

![Hình: Biểu đồ tuần tự chức năng lập thực đơn ngày](diagrams/td-thuc-don.png)

`MealEntry` được lưu cùng bản sao giá trị dinh dưỡng của món tại thời điểm thêm. Sau đó dịch vụ tính tổng kcal và macro của ngày, so với mục tiêu trong `nutrition_targets` để trả về phần còn lại.

### 2.6.12. Xem dashboard

Khi mở tab Tổng quan, `DashboardPage` gọi `GET /dashboard`. `DashboardService` không chứa công thức riêng mà ghép kết quả của các dịch vụ đã có: chỉ số sức khỏe và cân nặng gần nhất, thực đơn trong ngày (`MealPlanService`), lịch tập của tuần và buổi tập sắp tới (`WorkoutScheduleService`), chuỗi ngày tập (`WorkoutCalendarService.streak`).

![Hình: Biểu đồ tuần tự chức năng xem dashboard](diagrams/td-dashboard.png)

Toàn bộ chạy trong một giao dịch chỉ đọc ở mức REPEATABLE READ, nên mọi truy vấn của một yêu cầu thấy cùng một ảnh chụp dữ liệu; yêu cầu GET này không tạo hay sửa dữ liệu.

### 2.6.13. Hỏi chatbot AI

`AiCoachService.chat` chia việc thành hai giao dịch ngắn và một chuỗi cuộc gọi ra ngoài giao dịch. Giao dịch đầu khóa người dùng, tìm yêu cầu theo cặp (`userId`, `clientRequestId`) để xử lý gửi lặp, kiểm tra giới hạn tần suất (5 lần mỗi phút, 50 lượt gọi AI mỗi ngày tính chung với chức năng gợi ý) và kiểm tra hội thoại không có câu hỏi nào đang chờ, rồi lưu câu hỏi cùng yêu cầu ở trạng thái `PROCESSING`.

![Hình: Biểu đồ tuần tự chức năng hỏi chatbot AI](diagrams/td-chatbot.png)

Ngoài giao dịch, `AiContextBuilder` dựng ngữ cảnh từ hồ sơ, thực đơn, lịch tập và lịch sử hội thoại; `KnowledgeRetriever` nhúng câu hỏi qua `/internal/embed` rồi chạy câu SQL lai trên `kb_chunks` (cosine trên vector và tìm toàn văn, gộp bằng RRF) để lấy tối đa 5 đoạn tri thức; `HttpAiClient` gửi tất cả tới `/internal/chat`, dịch vụ này đặt khối `<knowledge>` trước khối `<user_data>` rồi gọi Gemini. Nếu truy xuất lỗi, danh sách đoạn tri thức rỗng và câu hỏi vẫn được xử lý như trước khi có RAG. Sau khi nhận câu trả lời, `KnowledgeCitations` chỉ giữ các trích dẫn [n] trỏ tới đoạn đã gửi và thêm mục "Nguồn tham khảo". Giao dịch thứ hai lưu câu trả lời, các dòng `ai_message_sources` và đặt `SUCCEEDED`, hoặc đặt `FAILED` cùng mã lỗi (`AI_UPSTREAM_ERROR`, `AI_TIMEOUT`...). Do câu hỏi đã được lưu, ứng dụng cho phép thử lại với cùng `clientRequestId` mà không sinh câu hỏi trùng.

### 2.6.14. AI gợi ý giáo án

Người dùng chọn số buổi, dụng cụ và thời lượng trên `ProgramSuggestionSheet`. `ProgramSuggestionService.suggest` trước hết tìm kết quả cũ theo `clientRequestId` để gửi lặp không tốn lượt, sau đó kiểm tra lượt gợi ý trong ngày (3 lần) và hạn mức AI chung, rồi lọc ứng viên từ thư viện bài tập.

![Hình: Biểu đồ tuần tự chức năng AI gợi ý giáo án](diagrams/td-goi-y-giao-an.png)

`StructuredGenerator` gọi `/internal/generate` với lược đồ JSON và một hàm kiểm tra; nếu kết quả vi phạm ràng buộc thì gọi lại một lần kèm danh sách lỗi. Mỗi lần AI phản hồi được ghi vào cột `ai_call_count` để tính hạn mức. Bản nháp trả về có cùng cấu trúc với yêu cầu tạo giáo án nên ứng dụng chỉ cần mở `ProgramFormPage` với dữ liệu nháp; việc lưu đi qua đúng `POST /workout-programs` và các kiểm tra sẵn có, không có endpoint áp dụng riêng.

### 2.6.15. AI gợi ý thực đơn và áp dụng

Luồng gợi ý thực đơn tương tự gợi ý giáo án, khác ở chỗ backend tự tính tổng dinh dưỡng và chỉnh khẩu phần khi lệch mục tiêu quá 15%. Gợi ý thực đơn có thêm bước áp dụng ghi vào cơ sở dữ liệu.

![Hình: Biểu đồ tuần tự chức năng AI gợi ý thực đơn và áp dụng](diagrams/td-goi-y-thuc-don.png)

`MealSuggestionService.apply` chạy trong một giao dịch: khóa người dùng, khóa dòng gợi ý của chính người dùng, từ chối nếu đã áp dụng, rồi gọi `MealPlanService.add` cho từng món (nên mỗi mục được kiểm tra và lưu bản chụp dinh dưỡng như khi thêm tay) và đánh dấu `applied_at`. Một món bị ẩn làm cả giao dịch hoàn tác.

### 2.6.16. Quản trị viên cập nhật danh mục

Trang quản trị gửi `PUT /admin/foods/{id}` kèm `revision` của bản đang xem. `AdminFoodService.update` khóa dòng món ăn và so `revision` với giá trị hiện tại; nếu lệch, trả `409 VERSION_CONFLICT` để quản trị viên tải lại dữ liệu thay vì ghi đè lên thay đổi của người khác (khóa lạc quan).

![Hình: Biểu đồ tuần tự chức năng cập nhật danh mục của quản trị viên](diagrams/td-admin-danh-muc.png)

Khi khớp, `AdminAudit.diff` so sánh giá trị trước và sau; nếu không có trường nào đổi thì không ghi gì. Nếu có thay đổi, món được cập nhật (tăng `revision`) và `AdminAudit.record` ghi một dòng `admin_audit_logs` chỉ chứa tên các trường đã đổi, trong cùng giao dịch nên không có thay đổi nào thiếu dấu vết. Cập nhật bài tập có luồng tương tự ở `AdminExerciseService`.

### 2.6.17. Quản trị viên khóa tài khoản

Quản trị viên chọn tài khoản trên `UsersPage`, nhập lý do và gửi `PUT /admin/users/{id}/status`. `AdminUserService.setStatus` từ chối việc tự khóa chính mình (`CANNOT_CHANGE_OWN_STATUS`), từ chối khóa tài khoản có vai trò ADMIN (`ADMIN_ACCOUNT_PROTECTED`) và yêu cầu có lý do khi khóa.

![Hình: Biểu đồ tuần tự chức năng khóa tài khoản](diagrams/td-admin-khoa-tai-khoan.png)

Việc đổi trạng thái, thu hồi mọi phiên và refresh token (`SessionService.revokeAllOfUser`) và ghi nhật ký kiểm toán đều nằm trong một giao dịch. Vì mỗi yêu cầu riêng tư đều kiểm tra phiên trong cơ sở dữ liệu, người bị khóa bị từ chối ngay ở yêu cầu kế tiếp mà không cần chờ access token hết hạn.

## 2.7. Thiết kế cơ sở dữ liệu

### 2.7.1. Mô tả các bảng

Cơ sở dữ liệu PostgreSQL được tạo và thay đổi hoàn toàn bằng các migration Flyway `V1` đến `V20`. Có 26 bảng nghiệp vụ được mô tả dưới đây; bảng `system_probe` (V1) chỉ là bảng kỹ thuật dùng để kiểm tra kết nối và không có ý nghĩa nghiệp vụ nên không liệt kê. Các migration `V5`, `V7`, `V10` chỉ nạp dữ liệu mẫu (bài tập, giáo án mẫu, món ăn) vào các bảng đã có; sau MVP, `V16` nạp thêm 1.295 bài từ exercises-dataset (tổng thư viện 1.327 bài, hướng dẫn tiếng Việt là bản dịch máy chưa duyệt) và `V20` nạp thêm 10 giáo án mẫu (tổng 12 mẫu). Các migration thay đổi cấu trúc sau MVP gồm `V15` (nhật ký tập tự do, sửa và xóa), `V17` (kho tri thức), `V18` (đánh giá và gợi ý AI) và `V19` (xóa mềm giáo án). Kỷ lục cá nhân, biểu đồ tiến bộ, lịch tháng và chuỗi ngày tập không có bảng riêng mà được tính lúc đọc từ các bảng nhật ký và lịch tập. Khóa chính của mọi bảng là UUID sinh bởi `gen_random_uuid()`; các cột thời gian dùng `TIMESTAMPTZ`.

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

### 2.7.2. Lược đồ cơ sở dữ liệu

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

## 2.8. Thiết kế API

Backend cung cấp API REST với tiền tố `/api/v1`, dữ liệu JSON mã hóa UTF-8, tên trường theo kiểu camelCase. Các bảng dưới đây tóm tắt endpoint theo nhóm, lấy từ các lớp Controller. Cột Quyền có ba giá trị: Công khai (không cần token), Người dùng (đã đăng nhập, gồm cả quản trị viên) và Quản trị (chỉ vai trò ADMIN).

Bảng: Nhóm xác thực và người dùng

| Phương thức | Đường dẫn | Chức năng | Quyền |
|---|---|---|---|
| POST | /auth/register | Đăng ký tài khoản | Công khai |
| POST | /auth/login | Đăng nhập, cấp access token và refresh token | Công khai |
| POST | /auth/refresh | Làm mới token (xoay vòng refresh token) | Công khai |
| POST | /auth/logout | Đăng xuất, thu hồi phiên hiện tại | Công khai |
| POST | /auth/forgot-password | Yêu cầu mã đặt lại mật khẩu qua email | Công khai |
| POST | /auth/reset-password | Đặt lại mật khẩu bằng mã 6 chữ số | Công khai |
| GET | /users/me | Xem thông tin tài khoản hiện tại | Người dùng |
| GET | /system/health | Kiểm tra kết nối hệ thống | Công khai |

Bảng: Nhóm hồ sơ sức khỏe, cân nặng và tổng quan

| Phương thức | Đường dẫn | Chức năng | Quyền |
|---|---|---|---|
| GET | /health-profile/me | Xem hồ sơ sức khỏe và mục tiêu dinh dưỡng | Người dùng |
| PUT | /health-profile/me | Tạo hoặc cập nhật hồ sơ, tính lại chỉ số | Người dùng |
| GET | /weight-logs | Danh sách nhật ký cân nặng theo khoảng ngày | Người dùng |
| POST | /weight-logs | Ghi cân nặng của một ngày (tạo mới hoặc ghi đè) | Người dùng |
| DELETE | /weight-logs/{id} | Xóa một bản ghi cân nặng | Người dùng |
| GET | /dashboard | Dữ liệu tổng quan theo ngày | Người dùng |

Bảng: Nhóm thư viện bài tập, giáo án, lịch tập và nhật ký buổi tập

| Phương thức | Đường dẫn | Chức năng | Quyền |
|---|---|---|---|
| GET | /exercises | Tìm bài tập (từ khóa, nhóm cơ, dụng cụ, độ khó, phân trang) | Người dùng |
| GET | /exercises/{id} | Chi tiết một bài tập | Người dùng |
| GET | /exercise-filters | Danh sách giá trị bộ lọc bài tập | Người dùng |
| GET | /workout-programs | Danh sách giáo án (của người dùng hoặc mẫu) | Người dùng |
| GET | /workout-programs/{id} | Chi tiết giáo án | Người dùng |
| POST | /workout-programs | Tạo giáo án | Người dùng |
| PUT | /workout-programs/{id} | Sửa giáo án (kiểm tra version) | Người dùng |
| DELETE | /workout-programs/{id} | Xóa giáo án (xóa hẳn hoặc xóa mềm) | Người dùng |
| POST | /workout-programs/{id}/activate | Kích hoạt giáo án | Người dùng |
| GET | /workout-schedules | Danh sách lịch tập theo khoảng ngày | Người dùng |
| GET | /workout-schedules/{id} | Chi tiết lịch tập | Người dùng |
| POST | /workout-schedules | Xếp lịch tập | Người dùng |
| PUT | /workout-schedules/{id} | Dời lịch hoặc hủy lịch | Người dùng |
| GET | /workout-calendar | Lịch tháng và chuỗi ngày tập (tham số month) | Người dùng |
| POST | /workout-logs | Ghi kết quả buổi tập theo lịch hoặc tự do | Người dùng |
| GET | /workout-logs | Lịch sử buổi tập (phân trang) | Người dùng |
| GET | /workout-logs/{id} | Chi tiết buổi tập đã ghi, kèm kỷ lục lập được | Người dùng |
| PUT | /workout-logs/{id} | Sửa buổi tập đã ghi (kiểm tra revision) | Người dùng |
| DELETE | /workout-logs/{id} | Xóa buổi tập đã ghi (tham số revision) | Người dùng |
| GET | /workout-records | Kỷ lục cá nhân hiện tại theo từng bài | Người dùng |
| GET | /exercises/{exerciseId}/progress | Tiến bộ của một bài theo khoảng ngày | Người dùng |

Bảng: Nhóm dinh dưỡng và AI Coach

| Phương thức | Đường dẫn | Chức năng | Quyền |
|---|---|---|---|
| GET | /foods | Tìm món ăn (từ khóa, nhóm, phân trang) | Người dùng |
| GET | /foods/{id} | Chi tiết món ăn | Người dùng |
| GET | /food-filters | Danh sách giá trị bộ lọc món ăn | Người dùng |
| GET | /meal-plans | Xem thực đơn của một ngày | Người dùng |
| POST | /meal-plans/entries | Thêm món vào thực đơn | Người dùng |
| PUT | /meal-plans/entries/{id} | Sửa số khẩu phần hoặc bữa ăn | Người dùng |
| DELETE | /meal-plans/entries/{id} | Xóa món khỏi thực đơn | Người dùng |
| POST | /ai/coach/chat | Gửi câu hỏi cho AI Coach | Người dùng |
| GET | /ai/conversations | Danh sách hội thoại (phân trang) | Người dùng |
| GET | /ai/conversations/{id}/messages | Tin nhắn của một hội thoại (phân trang) | Người dùng |

Bảng: Nhóm nhắc nhở, đánh giá và gợi ý của AI

| Phương thức | Đường dẫn | Chức năng | Quyền |
|---|---|---|---|
| GET | /ai/insights/training | Nhắc nhở và đánh giá tập luyện (tự đánh giá một lần mỗi ngày) | Người dùng |
| POST | /ai/insights/training/refresh | Đánh giá lại tập luyện | Người dùng |
| GET | /ai/insights/nutrition | Nhắc nhở và đánh giá thực đơn của một ngày | Người dùng |
| POST | /ai/insights/nutrition/refresh | Đánh giá lại thực đơn hôm nay | Người dùng |
| POST | /ai/program-suggestions | AI gợi ý bản nháp giáo án | Người dùng |
| POST | /ai/meal-suggestions | AI gợi ý bản nháp thực đơn | Người dùng |
| POST | /ai/meal-suggestions/{id}/apply | Áp dụng thực đơn gợi ý vào ngày tương ứng | Người dùng |

Bảng: Nhóm quản trị

| Phương thức | Đường dẫn | Chức năng | Quyền |
|---|---|---|---|
| GET | /admin/foods | Tìm món ăn, gồm cả món đã ẩn | Quản trị |
| GET | /admin/food-options | Danh sách lựa chọn cho biểu mẫu món ăn | Quản trị |
| GET | /admin/foods/{id} | Chi tiết món ăn | Quản trị |
| POST | /admin/foods | Tạo món ăn | Quản trị |
| PUT | /admin/foods/{id} | Sửa hoặc ẩn/hiện món ăn (kiểm tra revision) | Quản trị |
| GET | /admin/exercises | Tìm bài tập, gồm cả bài đã ẩn | Quản trị |
| GET | /admin/exercises/{id} | Chi tiết bài tập | Quản trị |
| POST | /admin/exercises | Tạo bài tập | Quản trị |
| PUT | /admin/exercises/{id} | Sửa hoặc ẩn/hiện bài tập (kiểm tra revision) | Quản trị |
| GET | /admin/users | Tìm tài khoản người dùng | Quản trị |
| PUT | /admin/users/{id}/status | Khóa hoặc mở khóa tài khoản | Quản trị |

Ngoài API công khai cho ứng dụng, dịch vụ `ai-service` có các endpoint nội bộ chỉ backend gọi được, yêu cầu khóa `X-Internal-Key` và không mở cổng ra ngoài mạng nội bộ.

Bảng: Endpoint nội bộ của dịch vụ AI

| Phương thức | Đường dẫn | Chức năng | Quyền |
|---|---|---|---|
| POST | /internal/chat | Sinh câu trả lời hội thoại từ system prompt, ngữ cảnh, lịch sử và đoạn tri thức | Khóa nội bộ |
| POST | /internal/embed | Tạo vector nhúng 768 chiều cho 1 đến 100 chuỗi | Khóa nội bộ |
| POST | /internal/generate | Sinh đối tượng JSON theo lược đồ cho trước | Khóa nội bộ |
| GET | /health | Kiểm tra dịch vụ còn hoạt động | Mạng nội bộ |

Mọi lỗi đều được trả về cùng một định dạng JSON gồm `code` (mã lỗi máy đọc được, ví dụ `VALIDATION_ERROR`, `NOT_FOUND`, `WORKOUT_ALREADY_LOGGED`), `message` (thông báo tiếng Việt), `timestamp` và `path`; riêng lỗi dữ liệu đầu vào có thêm `fieldErrors` cho biết trường nào sai. Một số lỗi có thêm trường riêng, chẳng hạn `workoutLogId` khi ghi lặp buổi tập, `currentRevision` khi xung đột phiên bản hoặc `retryAfterSeconds` khi vượt giới hạn tần suất. Mã HTTP được dùng thống nhất: 400 cho dữ liệu sai, 401 khi chưa xác thực hoặc token hết hạn, 403 khi thiếu quyền hoặc tài khoản bị khóa, 404 khi không tìm thấy hoặc không thuộc người dùng, 409 khi xung đột trạng thái, 422 khi tham chiếu không dùng được, 429 khi vượt giới hạn tần suất, 502 và 504 khi dịch vụ AI lỗi hoặc quá thời gian.

Các API trả danh sách lớn dùng phân trang với tham số `page` (bắt đầu từ 0, mặc định 0) và `size` (từ 1 đến 100, mặc định 20). Kết quả là đối tượng gồm `items`, `page`, `size`, `totalItems`, `totalPages` và `hasNext`, do lớp `PageResponse` tạo ra. Các API lấy danh sách theo khoảng ngày như lịch tập, cân nặng và tiến bộ theo bài thì dùng tham số `from` và `to` thay cho phân trang; lịch tháng dùng tham số `month` dạng `YYYY-MM`.

## 2.9. Kết luận chương

Chương II đã trình bày quá trình phân tích và thiết kế hệ thống VieGym từ yêu cầu tới các mô hình kỹ thuật. Về kiến trúc, em chọn backend Spring Boot phân tầng Controller–Service–Repository, ứng dụng Flutter chia theo tính năng với ba lớp data, application, presentation, và cơ chế xác thực JWT có kiểm tra phiên để đăng xuất và khóa tài khoản có hiệu lực ngay. Các biểu đồ lớp và biểu đồ tuần tự mô tả thống nhất các nghiệp vụ chính, trong đó nhấn mạnh những điểm xử lý dễ sai: gửi lặp, đồng thời, xung đột phiên bản, xóa mà vẫn giữ lịch sử và lỗi dịch vụ AI. Các chức năng AI bổ sung được thiết kế theo nguyên tắc AI chỉ đề xuất: truy xuất tri thức và kiểm tra kết quả do backend làm, dữ liệu chỉ được ghi khi người dùng xác nhận.

Về dữ liệu, cơ sở dữ liệu gồm 26 bảng nghiệp vụ trên PostgreSQL (trong đó kho tri thức dùng tiện ích pgvector) với các ràng buộc khóa, kiểm tra giá trị và chỉ mục được kiểm soát bằng migration Flyway; dữ liệu lịch sử như buổi tập đã ghi và thực đơn đã lập được sao chụp để không đổi khi danh mục thay đổi. Phần thiết kế API tóm tắt các nhóm endpoint cùng quy ước lỗi và phân trang chung. Đây là cơ sở để chương III trình bày việc cài đặt và kiểm thử hệ thống.
