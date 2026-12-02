# Phân tích use case, luồng nghiệp vụ và scenario — VieGym

Tài liệu phân tích từ mã nguồn và tài liệu đang có trong repository, phục vụ viết báo cáo, vẽ UML và chuẩn bị bảo vệ. Không phải báo cáo chạy kiểm thử mới. Các scenario bên dưới là tình huống và kết quả cần kiểm tra, không mặc nhiên là đã PASS.

## 1. Bài toán, phạm vi và thuật ngữ

VieGym hỗ trợ người dùng quản lý luyện tập và dinh dưỡng cá nhân trên Android, kết hợp chatbot AI dùng ngữ cảnh do backend tổng hợp. Chuỗi giá trị chính: xác định mục tiêu → lập kế hoạch → ghi nhận thực tế → xem kết quả → nhận gợi ý điều chỉnh.

- **Use case:** mục tiêu actor muốn hoàn thành, ví dụ ghi nhận một buổi tập.
- **Luồng chính:** chuỗi bước thành công thông thường của use case.
- **Luồng thay thế:** cách hoàn thành hợp lệ khác, ví dụ chỉ ghi hai hiệp thay vì ba hiệp theo kế hoạch.
- **Luồng ngoại lệ:** sự kiện ngăn hoàn thành, ví dụ lịch đã hủy hoặc mất kết nối.
- **Scenario:** một lần thực hiện cụ thể với actor, dữ liệu, điều kiện và kết quả xác định.
- **Test case:** cụ thể hóa scenario thành bước chạy và phép đối chiếu expected/actual.

Một use case có nhiều scenario; một màn hình có thể phục vụ nhiều use case. CRUD và endpoint là cách thực hiện, không nhất thiết mỗi endpoint là một use case độc lập.

Trong phạm vi hiện tại: tài khoản, hồ sơ, bài tập, giáo án, lịch tập, nhật ký, món ăn và thực đơn, cân nặng, dashboard, chatbot và quản trị. Ngoài phạm vi: Google Login, nhắc lịch, lịch tháng, nhận diện món ăn bằng ảnh, phân tích tư thế, đồng bộ thiết bị, tập tự do không gắn lịch và sửa/xóa nhật ký tập. Không nên đưa các mục này vào sơ đồ như tính năng đã có.

## 2. Actor và ranh giới hệ thống

| Actor | Mục tiêu | Giới hạn |
|---|---|---|
| Khách | Đăng ký, đăng nhập, lấy lại mật khẩu | Không truy cập dữ liệu cá nhân |
| Người dùng USER đang hoạt động | Quản lý kế hoạch và dữ liệu của mình | Không truy cập dữ liệu người khác hoặc quản trị |
| Quản trị viên ADMIN | Duy trì danh mục, khóa/mở tài khoản USER | Không có API đọc hồ sơ, thực đơn, nhật ký, cân nặng, hội thoại của user khác |
| Dịch vụ AI bên ngoài | Sinh phản hồi theo context | Không truy cập trực tiếp DB; không có quyền ghi dữ liệu nghiệp vụ |
| Dịch vụ email/SMTP | Chuyển mã đặt lại mật khẩu | Actor hỗ trợ của UC11; môi trường dev dùng Mailpit |

Nếu ranh giới là toàn bộ VieGym thì Flutter, Spring Boot, PostgreSQL và FastAPI nội bộ là thành phần trong hệ thống, không phải actor. Nhà cung cấp mô hình AI và SMTP là hệ thống ngoài. Nếu sơ đồ chỉ mô tả backend thì mobile/admin/ai-service có thể là hệ thống tương tác; phải ghi rõ ranh giới.

ADMIN và USER có quyền khác nhau. Không mặc định vẽ ADMIN kế thừa toàn bộ quyền USER, đặc biệt quyền đọc dữ liệu cá nhân của người khác.

## 3. Bản đồ use case

Giữ mã UC01–UC12 của `02-use-cases.md` để truy vết. Trong báo cáo có thể tách thành UC01.1, UC01.2… để mỗi đặc tả tập trung vào một mục tiêu.

| Mã | Mục tiêu | Các chức năng con | Kết quả nghiệp vụ |
|---|---|---|---|
| UC01 | Quản lý truy cập | Đăng ký, đăng nhập, đăng xuất; refresh là hỗ trợ kỹ thuật | Tài khoản/phiên hợp lệ |
| UC02 | Quản lý hồ sơ sức khỏe | Tạo, xem, sửa, tính chỉ số và mục tiêu | Hồ sơ và mục tiêu đồng bộ |
| UC03 | Tra cứu bài tập | Tìm kiếm, lọc, xem hướng dẫn | Có thông tin để chọn bài |
| UC04 | Quản lý giáo án | Dùng mẫu, tạo riêng, sửa, kích hoạt | Kế hoạch tập của người dùng |
| UC05 | Quản lý lịch tập | Tạo, xem tuần, dời/sửa, hủy | Buổi tập có ngày và trạng thái |
| UC06 | Ghi nhận buổi tập | Nhập từng hiệp, hoàn thành, xem lịch sử | Kết quả thực tế được bảo toàn |
| UC07 | Quản lý thực đơn ngày | Tra cứu món, thêm/sửa/xóa khẩu phần | Tổng dinh dưỡng theo ngày/bữa |
| UC08 | Theo dõi cân nặng | Ghi theo ngày, thay thế cùng ngày, xóa, xem biểu đồ | Chuỗi số đo theo thời gian |
| UC09 | Xem dashboard | Xem sức khỏe, mục tiêu, ăn uống, tập luyện | Tổng quan nhất quán |
| UC10 | Trao đổi với AI | Gửi câu hỏi, nhận trả lời, xem lịch sử, thử lại | Hội thoại theo dữ liệu cá nhân |
| UC11 | Lấy lại mật khẩu | Xin mã, gửi lại, xác nhận mã và mật khẩu mới | Khôi phục quyền truy cập |
| UC12 | Quản trị hệ thống | Quản lý bài/món, khóa/mở USER | Danh mục và tài khoản được kiểm soát |

## 4. Luồng nghiệp vụ toàn hệ thống

```mermaid
flowchart TD
    A[Khách] --> B[Đăng ký và đăng nhập]
    B --> C[Hoàn thiện hồ sơ]
    C --> D[Tính chỉ số và mục tiêu]
    D --> E[Chọn hoặc tạo giáo án]
    E --> F[Lên lịch buổi tập]
    F --> G[Ghi kết quả từng hiệp]
    G --> H[Hoàn thành và xem lịch sử]
    D --> I[Ghi món theo bữa và khẩu phần]
    D --> J[Ghi cân nặng theo ngày]
    H --> K[Dashboard]
    I --> K
    J --> K
    K --> L[Hỏi AI theo ngữ cảnh]
    L --> M[Người dùng quyết định điều chỉnh]
    M --> E
    M --> I
```

Đây là hành trình điển hình, không phải thứ tự bắt buộc của mọi chức năng. Người dùng chưa có hồ sơ vẫn có thể ghi thực đơn; phần so sánh mục tiêu phải thể hiện chưa có dữ liệu. AI có thể tiếp nhận câu hỏi khi context thiếu nhưng cần thừa nhận phần thiếu. Mũi tên từ AI tới quyết định của người dùng không có nghĩa AI tự cập nhật kế hoạch.

## 5. Đặc tả chi tiết từng nhóm use case

### UC01 — Đăng ký, đăng nhập và kết thúc phiên

**Actor:** Khách; người dùng có phiên khi đăng xuất. **Kích hoạt:** chọn thao tác tài khoản. **Tiền điều kiện:** đăng ký cần email chưa tồn tại; đăng nhập cần tài khoản hợp lệ, chưa khóa. **Hậu điều kiện:** đăng ký tạo USER; đăng nhập tạo phiên; đăng xuất kết thúc phiên tương ứng. Đăng ký và đăng nhập là hai thao tác riêng.

**Luồng chính đăng ký:** (1) Nhập họ tên, email, mật khẩu. (2) Hệ thống kiểm tra bắt buộc, chuẩn hóa email trim/lowercase. (3) Kiểm tra email trùng và mật khẩu. (4) Băm mật khẩu, tạo tài khoản USER. (5) Hiển thị kết quả để người dùng đăng nhập.

**Luồng chính đăng nhập:** (1) Nhập email/mật khẩu. (2) Kiểm tra giới hạn đăng nhập và thông tin xác thực. (3) Kiểm tra trạng thái tài khoản. (4) Tạo phiên, cấp access/refresh token. (5) Ứng dụng mở khu vực người dùng và hướng dẫn bổ sung hồ sơ khi cần.

**Thay thế/ngoại lệ:** Email trùng → 409; sai email hoặc mật khẩu → cùng lỗi 401, không tiết lộ trường nào sai; tài khoản khóa → từ chối; vượt ngưỡng đăng nhập → 429. Access token hết hạn → ứng dụng thử refresh; refresh bị thu hồi/hết hạn → đăng nhập lại. Lỗi mạng cần phân biệt với phiên không hợp lệ.

**Quy tắc:** Access token 15 phút, refresh token 30 ngày; refresh xoay vòng. Dùng lại refresh token đã thu hồi khiến các phiên của user bị thu hồi. Mật khẩu có chữ và số; cần tuân thủ cả kiểm tra độ dài và giới hạn byte UTF-8 của triển khai BCrypt, không chỉ đếm ký tự hiển thị.

### UC02 — Quản lý hồ sơ sức khỏe

**Actor:** USER. **Tiền điều kiện:** phiên hợp lệ. **Kích hoạt:** mở hồ sơ hoặc chỉnh mục tiêu. **Hậu điều kiện:** hồ sơ và mục tiêu dinh dưỡng được ghi trong cùng giao dịch.

**Luồng chính:** (1) Mở hồ sơ. (2) Nhập ngày sinh, giới tính dùng cho công thức, chiều cao, cân nặng, mức vận động, mục tiêu. (3) Gửi lưu. (4) Backend kiểm tra dữ liệu. (5) Tính BMI, BMR, TDEE, calories và macro mục tiêu. (6) Ghi hồ sơ và mục tiêu. (7) Hiển thị kết quả và đơn vị.

**Thay thế/ngoại lệ:** Sửa mục tiêu từ duy trì sang tăng cơ → tính lại; thiếu trường hoặc ngoài khoảng → không lưu dở dang; mục tiêu calories chạm ngưỡng dưới → dùng ngưỡng và trả cờ giải thích; lưu thất bại → không để hồ sơ mới đi với mục tiêu cũ.

**Ràng buộc:** Tuổi 18–80; chiều cao 100–250 cm; cân nặng 30–300 kg. BMI = kg/(m²); BMR dùng Mifflin–St Jeor; TDEE = BMR × hệ số vận động. Tăng cơ +300, duy trì +0, giảm cân −500 kcal so với TDEE, kèm ngưỡng dưới. Đây là quy tắc tính của phần mềm, không phải đặc tả chẩn đoán y khoa.

**Điểm dễ nhầm:** mục tiêu không tự tính lại vào sinh nhật; chỉ khi lưu hồ sơ. Bản hiện tại chỉ giữ mục tiêu hiện hành, không có lịch sử mục tiêu để so sánh theo từng thời kỳ.

### UC03 — Tra cứu thư viện bài tập

**Actor:** USER. **Tiền điều kiện:** đăng nhập. **Hậu điều kiện:** người dùng xem được nội dung phù hợp; không tạo dữ liệu tập luyện.

**Luồng chính:** (1) Mở thư viện. (2) Nhập từ khóa hoặc chọn bộ lọc nhóm cơ, thiết bị, độ khó. (3) Hệ thống trả danh sách đang hoạt động. (4) Chọn bài. (5) Xem hướng dẫn, lỗi thường gặp và hình ảnh nếu có.

**Thay thế/ngoại lệ:** Không có kết quả → trạng thái rỗng và thay điều kiện; không có ảnh → ảnh mặc định; bài bị ẩn → không dùng để thêm mới từ thư viện. Hành vi xem lịch sử có bài bị ẩn thuộc các use case lịch sử, không suy ra rằng bài đó còn xuất hiện trong tìm kiếm.

### UC04 — Tạo, sửa và kích hoạt giáo án

**Actor:** USER. **Tiền điều kiện:** đăng nhập, bài thêm mới còn hoạt động. **Hậu điều kiện:** có giáo án thuộc user; tối đa một giáo án đang active.

**Luồng chính dùng mẫu:** (1) Xem danh sách mẫu. (2) Chọn và xem buổi/bài/sets/reps/nghỉ. (3) Xác nhận sử dụng. (4) Hệ thống sao chép mẫu thành giáo án của user. (5) Người dùng kích hoạt nếu cần. (6) Hệ thống tắt giáo án active trước đó trong cùng giao dịch.

**Luồng thay thế:** Tạo riêng → đặt tên, thêm buổi, chọn bài và thông số → lưu; sửa giáo án → tải chi tiết và version → sửa → gửi version → kiểm tra xung đột rồi lưu.

**Ngoại lệ:** Bài đã ẩn → chặn thêm mới; phiên bản cũ → 409 VERSION_CONFLICT, tải lại trước khi sửa tiếp; vượt giới hạn số giáo án hoặc số bài → từ chối theo quy tắc thiết kế.

**Điểm quan trọng:** Mẫu là nguồn sao chép, không phải giáo án dùng chung bị người dùng sửa trực tiếp. Lịch chưa hoàn thành tham chiếu buổi của giáo án, không chụp toàn bộ bài tại thời điểm tạo lịch: sửa danh sách bài của buổi có thể làm lịch thấy bài mới. Gỡ buổi còn lịch tham chiếu thì archive, bảo toàn buổi cũ. Nhật ký đã hoàn thành giữ snapshot riêng.

### UC05 — Quản lý lịch tập

**Actor:** USER. **Tiền điều kiện:** có buổi thuộc giáo án của mình, chưa archived để tạo lịch mới. **Hậu điều kiện:** tạo/sửa/hủy được lịch đúng quyền.

**Luồng chính:** (1) Mở lịch tuần. (2) Chọn ngày và buổi của giáo án. (3) Nhập giờ nếu cần. (4) Gửi tạo lịch. (5) Backend kiểm tra sở hữu và buổi nguồn. (6) Lưu trạng thái SCHEDULED. (7) Hiển thị trong tuần tương ứng.

**Thay thế:** Dời ngày/giờ khi còn SCHEDULED; hủy lịch → CANCELLED. Lịch quá ngày chưa tập vẫn có trạng thái SCHEDULED, giao diện có thể ghi “Đã qua”. Không có trạng thái MISSED trong DB.

**Ngoại lệ:** Buổi của người khác → không truy cập; sửa/hủy lịch đã ở trạng thái cuối → từ chối. Không đánh COMPLETED bằng thao tác sửa lịch; phải đi qua UC06.

```mermaid
stateDiagram-v2
    [*] --> SCHEDULED: Tạo lịch
    SCHEDULED --> SCHEDULED: Sửa ngày hoặc giờ
    SCHEDULED --> CANCELLED: Hủy lịch
    SCHEDULED --> COMPLETED: Lưu nhật ký thành công
    CANCELLED --> [*]
    COMPLETED --> [*]
```

### UC06 — Ghi nhận và hoàn thành buổi tập

**Actor:** USER. **Kích hoạt:** mở lịch và bắt đầu ghi. **Tiền điều kiện:** lịch thuộc user, còn SCHEDULED, không ở ngày tương lai; có bài/hiệp hợp lệ. **Hậu điều kiện thành công:** một log được tạo với bài và từng hiệp, lịch COMPLETED. **Thất bại:** không ghi log hoặc đổi trạng thái một phần.

**Luồng chính:**

1. Người dùng mở một lịch hôm nay hoặc quá khứ chưa hoàn thành.
2. Hệ thống hiển thị kế hoạch của buổi.
3. Người dùng nhập reps và mức tạ thực tế cho từng hiệp, ghi chú nếu cần.
4. Người dùng chọn hoàn thành.
5. Backend kiểm tra phiên, quyền sở hữu, log đã tồn tại, trạng thái, ngày và dữ liệu.
6. Khóa dòng để tuần tự hóa thao tác cạnh tranh.
7. Trong một giao dịch: tạo log → lưu bài và hiệp → đổi lịch COMPLETED.
8. Trả chi tiết kết quả; ứng dụng tải lại lịch, lịch sử và số liệu liên quan.

**Luồng thay thế:** Ít hiệp hơn dự kiến hoặc bỏ bài → hợp lệ nếu còn ít nhất một bài có một hiệp; thêm bài ngoài kế hoạch → phải đang active; bài đã trong buổi của lịch vẫn ghi được dù sau đó bị ẩn.

**Ngoại lệ:** Không có hiệp hợp lệ → từ chối; reps 0, tạ âm/thiếu → lỗi trường; lịch tương lai → cần dời lịch nếu muốn tập sớm; lịch hủy → không ghi; gửi lại sau khi đã thành công → 409 WORKOUT_ALREADY_LOGGED kèm workoutLogId; dữ liệu của user khác → 404. Hủy và hoàn thành đồng thời phải được tuần tự hóa, không thể cùng thành công.

**Quy tắc dữ liệu:** reps 1–1000; mức tạ 0–999,99 kg, tối đa hai chữ số thập phân; một bài không lặp trong log, gộp các hiệp vào cùng bài; thứ tự được backend đánh lại. Thời gian kết thúc không trước bắt đầu, khoảng thời gian tối đa 24 giờ; mã hiện tại cho phép lệch đồng hồ tối đa 5 phút so với máy chủ.

**Tình huống mạng quan trọng:** Client thấy timeout không chứng minh server chưa lưu. Khi gửi lại, kiểm tra log có sẵn giúp tránh buổi tập trùng. Cơ chế ở đây là trả xung đột và ID log hiện có, không phải mọi lần gửi lại đều trả 200.

**Dữ liệu liên quan:** workout_schedules, workout_logs, workout_log_exercises, workout_set_logs. Nhật ký lưu kết quả thực tế độc lập với kế hoạch; không sửa/xóa nhật ký trong MVP.

### UC07 — Quản lý thực đơn và tính dinh dưỡng

**Actor:** USER. **Tiền điều kiện:** đăng nhập; món đang hoạt động khi thêm. Hồ sơ không bắt buộc để ghi món. **Hậu điều kiện:** thực đơn, tổng dinh dưỡng và dữ liệu tổng quan nhất quán.

**Luồng chính thêm món:** (1) Chọn ngày. (2) Chọn BREAKFAST/LUNCH/DINNER/SNACK. (3) Tìm món. (4) Xem khẩu phần chuẩn và dinh dưỡng. (5) Nhập servings. (6) Backend kiểm tra dữ liệu và trạng thái món. (7) Tạo thực đơn ngày nếu chưa có. (8) Lưu món với snapshot tên/khẩu phần/dinh dưỡng liên quan. (9) Tính tổng và trả dữ liệu mới.

**Thay thế:** Sửa khẩu phần → nhân trên snapshot cũ; xóa mục → trừ khỏi tổng; đổi món → xóa mục cũ và thêm mới; chưa có hồ sơ → ghi được nhưng chưa có so sánh mục tiêu.

**Ngoại lệ:** servings ≤ 0, > 20 hoặc quá hai số lẻ → không lưu; món vừa bị ẩn → không thêm; sửa/xóa mục người khác → 404; ngày hơn 7 ngày tới → từ chối; mạng lỗi → báo lỗi và cho xử lý lại. Không tự coi POST thêm món là có chống trùng giống UC06/UC10.

**Công thức:** kcal mục = servings × kcal/khẩu phần snapshot; macro tính tương tự; tổng ngày = tổng các mục. Backend tự tính, không tin kcal/macro do client truyền.

**Ví dụ minh họa, không phải dữ liệu món seed:** món X có 400 kcal và 20 g protein/khẩu phần; 1,5 phần → 600 kcal và 30 g protein. Admin sửa món X thành 450 kcal sau đó không làm mục đã ghi đổi thành 675 kcal.

**Điểm cần giải thích:** Meal Planner thể hiện lượng đã ghi nhận trong ứng dụng, không tự xác minh người dùng đã ăn. Thực đơn cũ so với mục tiêu hiện tại vì MVP chưa lưu lịch sử mục tiêu. Khẩu phần không mặc nhiên quy đổi được ra gram.

### UC08 — Theo dõi cân nặng

**Actor:** USER. **Tiền điều kiện:** đăng nhập. **Hậu điều kiện:** có tối đa một số đo/user/ngày; lịch sử và biểu đồ phản ánh thay đổi.

**Luồng chính:** (1) Chọn ngày không ở tương lai. (2) Nhập kg và ghi chú. (3) Backend kiểm tra và lưu. (4) Nếu cùng ngày đã tồn tại thì cập nhật bản ghi đó. (5) Tải lại lịch sử và biểu đồ.

**Thay thế:** Xóa số đo của mình; sau khi ghi số mới, người dùng có thể chọn cập nhật hồ sơ và tính lại mục tiêu qua UC02. Nếu không chọn thì hồ sơ và mục tiêu giữ nguyên.

**Ngoại lệ:** Ngày tương lai, giá trị ngoài phạm vi → từ chối; bản ghi người khác → 404. Cùng ngày không tạo hai điểm biểu đồ; gửi lại thay cả cân nặng và ghi chú.

### UC09 — Xem dashboard

**Actor:** USER. **Tiền điều kiện:** đăng nhập. **Hậu điều kiện:** hiển thị tổng hợp, không tự tạo dữ liệu sức khỏe/tập/ăn mới.

**Luồng chính:** (1) Mở Tổng quan. (2) Backend xác định hôm nay theo múi giờ user. (3) Tổng hợp hồ sơ/mục tiêu, thực đơn và luyện tập theo thiết kế. (4) Trả số liệu. (5) Giao diện hiển thị tiến độ và liên kết tới chức năng chi tiết.

**Thay thế/ngoại lệ:** Chưa có hồ sơ → mời bổ sung; chưa ghi món/tập → thể hiện trạng thái rỗng/giá trị phù hợp, không bịa dữ liệu; lỗi tải → thông báo và thử lại. Sau ghi buổi hoặc sửa món cần tải lại nguồn dữ liệu liên quan. Không giả định có cập nhật thời gian thực qua WebSocket.

**Tiêu chí:** Tổng calories/macro cùng ngày phải khớp Meal Planner sau quy tắc làm tròn; mục tiêu phải khớp hồ sơ; buổi hoàn thành phải phản ánh nhật ký thực tế.

### UC10 — Chatbot AI theo ngữ cảnh

**Actor chính:** USER. **Actor hỗ trợ:** nhà cung cấp AI. **Tiền điều kiện:** đăng nhập, AI được bật, còn giới hạn sử dụng; hội thoại thuộc user nếu có conversationId. **Hậu điều kiện:** giữ câu hỏi và trạng thái xử lý; chỉ có tin ASSISTANT khi nhận phản hồi hợp lệ. Không thay đổi thực đơn/giáo án/hồ sơ.

**Luồng chính:**

1. Người dùng mở hội thoại và nhập câu hỏi.
2. Client tạo clientRequestId và gửi message, kèm conversationId nếu tiếp tục hội thoại.
3. Backend kiểm tra quyền, độ dài, tần suất, request trùng và câu đang chờ.
4. Trong giao dịch ngắn, lưu câu hỏi và request PROCESSING rồi commit.
5. Backend tự tổng hợp context: hồ sơ/mục tiêu, thực đơn hôm nay, tối đa 5 log gần nhất, lịch 7 ngày tới, tối đa 10 tin nhắn gần nhất.
6. Gọi ai-service và provider ngoài giao dịch DB.
7. Có phản hồi hợp lệ → lưu tin ASSISTANT và chuyển SUCCEEDED.
8. Trả kết quả; lần mở lại đọc lịch sử đã lưu.

**Thay thế/ngoại lệ:** Thiếu hồ sơ/thực đơn → trả lời trên thông tin thực có; AI timeout/lỗi/rỗng → FAILED, giữ câu hỏi và cho thử lại; cùng ID đã SUCCEEDED → trả kết quả cũ; cùng ID còn PROCESSING → 409; cùng ID FAILED → tăng attempt và thử trên câu cũ; cùng ID khác nội dung → 409 CLIENT_REQUEST_ID_REUSED. Mỗi hội thoại chỉ một câu đang chờ xử lý.

**Giới hạn:** 2.000 ký tự/câu; 5 lần/phút tính cả retry; 50 câu mới/ngày/user; gọi AI timeout 30 giây. PROCESSING quá hai phút được xử lý là lỗi khi có thao tác kiểm tra liên quan, không có job nền chuyên xử lý. Giới hạn nội bộ này độc lập với quota provider.

**Riêng tư và quyền hạn:** Context không gửi email, tên đầy đủ hoặc token. AI không truy cập DB trực tiếp và không gọi chức năng thay đổi nghiệp vụ. Câu hỏi về chấn thương được hướng dẫn trong prompt để không chẩn đoán và không khuyến khích tiếp tục bài gây đau; chất lượng tuân thủ cần được đánh giá bằng scenario thực tế.

```mermaid
sequenceDiagram
    actor U as Người dùng
    participant M as Mobile
    participant B as Backend
    participant D as Database
    participant A as AI service / Provider
    U->>M: Gửi câu hỏi
    M->>B: message + clientRequestId
    B->>D: Lưu câu hỏi + PROCESSING, commit
    B->>D: Đọc context của đúng user
    B->>A: Câu hỏi + context giới hạn
    alt Có phản hồi hợp lệ
        A-->>B: Phản hồi
        B->>D: Lưu ASSISTANT + SUCCEEDED
        B-->>M: Nội dung trả lời
    else Lỗi hoặc timeout
        B->>D: FAILED + mã lỗi, giữ câu hỏi
        B-->>M: Thông báo và trạng thái thử lại
    end
```

### UC11 — Đặt lại mật khẩu

**Actor:** Khách; SMTP hỗ trợ. **Tiền điều kiện thành công:** có tài khoản nhận được mã còn hiệu lực. **Hậu điều kiện:** mật khẩu mới được băm/lưu, mã bị vô hiệu, mọi phiên cũ bị thu hồi; người dùng phải đăng nhập lại.

**Luồng chính:** (1) Chọn quên mật khẩu và nhập email. (2) Hệ thống luôn trả thông báo chung. (3) Với email hợp lệ và chưa vượt ngưỡng, tạo mã sáu chữ số. (4) Commit rồi gửi email. (5) Người dùng nhập email, mã, mật khẩu mới. (6) Kiểm tra mã và quy tắc mật khẩu. (7) Đổi mật khẩu, vô hiệu mã và thu hồi phiên. (8) Quay lại đăng nhập.

**Thay thế/ngoại lệ:** Email không tồn tại → vẫn 204; gửi lại → mã cũ hết hiệu lực; mã hết hạn/sai/đã dùng → từ chối; sai tối đa 5 lần/mã rồi vô hiệu; gửi email lỗi cần cho người dùng xử lý lại, không coi phản hồi 204 là bằng chứng thư đã đến. Mã hiệu lực 15 phút. Mở khóa tài khoản và đặt lại mật khẩu là hai nghiệp vụ riêng.

### UC12 — Quản trị danh mục và tài khoản

**Actor:** ADMIN. **Tiền điều kiện:** phiên hợp lệ và quyền được backend xác minh. **Hậu điều kiện:** thay đổi hợp lệ có audit trong cùng giao dịch.

**Luồng chính danh mục:** (1) Mở danh sách bài/món, gồm cả mục ẩn. (2) Tạo hoặc mở form sửa. (3) Nhập nội dung và revision khi sửa. (4) Backend kiểm tra định dạng, chất lượng, xung đột. (5) Ghi thay đổi và audit. (6) Danh mục phía USER phản ánh trạng thái hoạt động.

**Luồng khóa USER:** (1) Tìm tài khoản. (2) Chọn khóa và ghi lý do. (3) Kiểm tra đích là USER, không phải chính admin. (4) Đổi trạng thái, thu hồi phiên/refresh token và ghi audit trong cùng giao dịch. (5) Request tiếp theo bằng phiên cũ bị từ chối. Mở khóa cho phép đăng nhập mới, không phục hồi phiên cũ.

**Ngoại lệ:** USER gọi admin API → 403; chưa đăng nhập → 401; revision cũ → 409; khóa ADMIN hoặc tự khóa → từ chối; dữ liệu món chưa đạt điều kiện công bố → không cho active. Ẩn thay vì xóa cứng; snapshot thực đơn và nhật ký cũ không bị sửa theo danh mục.

**Chất lượng dữ liệu:** Món cần nhãn khẩu phần, nguồn, độ tin cậy; khi active phải đạt quy tắc đối chiếu năng lượng với 4P+4C+9F theo thiết kế. Bài cần hướng dẫn và lỗi thường gặp. MVP chưa có upload media và chưa có màn xem audit.

## 6. Quan hệ use case khi vẽ UML

- Có thể dùng `include` từ “Lưu hồ sơ” tới “Tính chỉ số và mục tiêu”, vì mỗi lần lưu thành công đều cần tính.
- Có thể dùng `include` từ “Hoàn thành buổi tập” tới “Lưu nhật ký” và “Cập nhật trạng thái lịch”, vì đây là các bước bắt buộc của mục tiêu đó.
- Có thể dùng `include` từ các thao tác thêm/sửa/xóa món tới “Tính lại tổng dinh dưỡng” nếu muốn thể hiện xử lý dùng chung.
- “Cập nhật hồ sơ từ số đo mới” có thể được mô hình hóa như phần mở rộng có điều kiện sau khi ghi cân nặng; phải ghi điều kiện người dùng xác nhận. Đây là đề xuất mô hình hóa, không phải use case mới đã bổ sung.
- Đăng nhập thường là tiền điều kiện, không cần nối `include Đăng nhập` từ mọi use case.
- “Quên mật khẩu” là mục tiêu khôi phục độc lập; không phải bước luôn chạy của đăng nhập.
- UC09 đọc dữ liệu do UC02/06/07/08 tạo ra; quan hệ phụ thuộc dữ liệu không tự động là `include`.
- UC10 dùng dữ liệu của nhiều chức năng làm context, nhưng không thực thi lại các use case ghi dữ liệu đó. Không vẽ AI `include Lập thực đơn` nếu dễ gây hiểu rằng chatbot tự thêm món.
- `include` hướng từ use case gọi tới use case bắt buộc dùng chung; `extend` hướng từ use case mở rộng tới use case cơ sở. Trình tự trước/sau nên vẽ bằng activity/sequence, không dùng include để thay cho mũi tên thời gian.

## 7. Scenario đầu cuối

### SC01 — Người mới tăng cơ, hành trình thành công

**Given:** Minh chưa có tài khoản; danh mục/mẫu tồn tại; các dịch vụ hoạt động và AI còn quota.

**When:** Đăng ký → đăng nhập → nhập hồ sơ nam 22 tuổi, 170 cm, 65 kg, MODERATE, GAIN_MUSCLE → lưu → dùng giáo án mẫu → tạo lịch hôm nay → ghi 3 hiệp × 10 reps × 10 kg → hoàn thành → thêm món ngày hiện tại → xem dashboard → hỏi AI về bữa tối.

**Then:** BMI 22,49; BMR 1.607,5; TDEE 2.491,6; mục tiêu 2.791,6 kcal theo quy tắc làm tròn; có giáo án riêng, một log và lịch COMPLETED; tổng dinh dưỡng khớp món đã ghi; AI dùng dữ liệu hiện có; thực đơn không tự đổi sau câu trả lời. Tuổi 22 là giả định đầu vào tại ngày tính, cần chọn ngày sinh test tương ứng.

### SC02 — Hoàn thành ít hơn kế hoạch

**Given:** Buổi dự kiến ba bài, mỗi bài ba hiệp. **When:** Chỉ ghi một bài với hai hiệp hợp lệ. **Then:** Vẫn hoàn thành; log chứa đúng một bài/hai hiệp; không tự sinh các hiệp còn thiếu.

### SC03 — Server đã lưu nhưng client mất phản hồi

**Given:** Lịch SCHEDULED. **When:** Nhấn hoàn thành, server commit, kết nối bị ngắt trước khi client nhận kết quả; người dùng gửi lại. **Then:** Chỉ một log; request sau nhận 409 với workoutLogId và có thể mở log đã tồn tại. Kiểm tra cả số log và trạng thái, không chỉ toast trên UI.

### SC04 — Sửa giáo án sau khi đã lên lịch

**Given:** Có lịch SCHEDULED tham chiếu buổi A và một nhật ký cũ. **When:** Sửa bài trong buổi A. **Then:** Lịch chưa hoàn thành có thể thấy kế hoạch mới; nhật ký cũ giữ kết quả đã ghi. **Biến thể:** Gỡ cả buổi A → archive khi còn lịch tham chiếu, không xóa làm mất lịch.

### SC05 — Danh mục món thay đổi sau khi ghi

**Given:** User đã thêm món X 1,5 phần. **When:** Admin sửa dinh dưỡng hoặc ẩn X. **Then:** Mục cũ giữ snapshot và tổng; tìm kiếm mới không có X nếu ẩn; sửa servings trên mục cũ vẫn dùng snapshot. Thử thêm X bằng ID cũ phải bị chặn khi inactive.

### SC06 — Cân nặng mới chưa cập nhật hồ sơ

**Given:** Hồ sơ 65 kg và mục tiêu đã tính. **When:** Ghi số đo 64,6 kg, không chọn cập nhật hồ sơ. **Then:** Lịch sử có 64,6 kg; hồ sơ và mục tiêu vẫn theo 65 kg. **Biến thể:** Xác nhận cập nhật → UC02 lưu cân nặng mới và tính lại. Hai thao tác có thể thành công/thất bại riêng, cần thông báo đúng phần đã lưu.

### SC07 — AI lỗi và thử lại

**Given:** Câu hỏi có clientRequestId X, hội thoại đúng user. **When:** Provider timeout → FAILED → thử lại cùng X. **Then:** Câu hỏi cũ còn nguyên; tăng attempt, không thêm câu USER trùng; thành công mới có phản hồi ASSISTANT. Nếu X đã thành công, gửi lại phải trả kết quả cũ.

### SC08 — Cố truy cập dữ liệu người khác

**Given:** User A và B có lịch, log, mục món, số đo và hội thoại riêng. **When:** A thay ID trong request thành tài nguyên của B. **Then:** Không đọc/ghi được; tài nguyên cá nhân không thuộc mình trả 404 theo quy tắc. Thử tương tự với admin cũng không được suy ra admin có API đọc dữ liệu cá nhân của B.

### SC09 — Khóa tài khoản đang đăng nhập

**Given:** USER có phiên trên hai thiết bị. **When:** ADMIN khóa có lý do. **Then:** Các phiên cũ đều bị thu hồi; request tiếp theo bị từ chối; đăng nhập mới bị chặn. **When:** Mở khóa. **Then:** Đăng nhập mới được, phiên cũ vẫn vô hiệu.

### SC10 — Gửi lại mã quên mật khẩu

**Given:** Đã xin mã A. **When:** Xin mã mới B rồi dùng A. **Then:** A không còn hợp lệ; B hợp lệ trong hạn. Đổi thành công → tất cả phiên cũ không dùng được và không tự đăng nhập. Cần xác nhận việc gửi lại từ UI tới SMTP, không chỉ kiểm tra service.

### SC11 — Hai nơi sửa cùng tài nguyên

**Given:** Hai form cùng đọc giáo án version V hoặc món revision R. **When:** Form đầu lưu thay đổi; form sau gửi bản cũ. **Then:** Form sau nhận VERSION_CONFLICT, không âm thầm ghi đè; tải lại và đối chiếu. Giáo án dùng `version`, admin danh mục dùng `revision`.

### SC12 — Qua nửa đêm và mất mạng

**Given:** Điện thoại và server có thể khác múi giờ; ngày nghiệp vụ theo timezone user. **When:** Mở thực đơn/dashboard gần 00:00 hoặc mất mạng khi đang nhập. **Then:** Ngày không lệch do dùng UTC sai; giao diện báo lỗi mạng rõ ràng. Giữ input trong màn hình không đồng nghĩa có lưu nháp bền vững khi đóng ứng dụng; cần kiểm thử riêng vòng đời app.

## 8. Ma trận kiểm tra và tiêu chí nghiệm thu

| Nhóm | Tình huống tối thiểu | Bằng chứng cần có |
|---|---|---|
| Tài khoản | Email trùng, sai mật khẩu, giới hạn đăng nhập, refresh, đăng xuất | Mã lỗi, phiên DB, điều hướng app |
| Hồ sơ | Đầu vào chuẩn, biên, thiếu trường, lỗi lưu | Giá trị công thức và tính nguyên tử hồ sơ/mục tiêu |
| Danh mục | Từ khóa, lọc, rỗng, mục inactive | Danh sách và nội dung trả về |
| Giáo án | Sao chép, kích hoạt, sửa xung đột, ảnh hưởng lịch | Quyền sở hữu, active, version, dữ liệu lịch |
| Lịch | Tạo/dời/hủy, quá ngày, trạng thái cuối | Ngày và chuyển trạng thái |
| Nhật ký | Ít hiệp, dữ liệu sai, gửi lặp, cạnh tranh hủy/hoàn thành | Một log, đúng hiệp, rollback và trạng thái |
| Thực đơn | Thêm/sửa/xóa, phần lẻ, snapshot, thiếu hồ sơ | Tổng số học chính xác, dữ liệu cũ ổn định |
| Cân nặng | Cùng ngày, ngày tương lai, xóa, có/không cập nhật hồ sơ | Một số đo/ngày, mục tiêu chỉ đổi khi xác nhận |
| Dashboard | Sau ghi/sửa, chưa có dữ liệu, ranh giới ngày | Nhất quán nguồn dữ liệu và làm tròn |
| AI | Thành công, timeout, quota, retry, trùng ID, thiếu context | Trạng thái request, số tin, chất lượng câu trả lời |
| Reset | Mã cũ/mới, hết hạn, sai nhiều lần, gửi email | Mailpit/SMTP, token, phiên bị thu hồi |
| Admin | Sai quyền, xung đột, ẩn, khóa/mở, rollback audit | HTTP, revision, snapshot, phiên và audit |

Mỗi test case nên ghi: ID → UC/scenario liên quan → tiền điều kiện → dữ liệu → bước → expected → actual → PASS/FAIL/NOT_RUN → ảnh/log/build. Không gộp nhiều yêu cầu không liên quan vào một kết quả PASS chung.

## 9. Các điểm cần làm rõ trong báo cáo và khi bảo vệ

1. **Kế hoạch khác thực tế:** Giáo án/lịch là dự định; workout log là kết quả từng hiệp; không ép dữ liệu thực tế bằng kế hoạch.
2. **Lịch không phải snapshot hoàn chỉnh:** Lịch chưa hoàn thành có thể đổi bài theo buổi; nhật ký đã lưu mới là dữ liệu lịch sử cần bất biến trước thay đổi giáo án.
3. **Hai ý nghĩa cân nặng:** Số đo theo ngày dùng theo dõi; cân nặng hồ sơ là đầu vào tính mục tiêu. Người dùng quyết định khi đồng bộ.
4. **Thực đơn dùng snapshot:** Danh mục cập nhật không viết lại năng lượng đã ghi. Tuy nhiên so sánh ngày cũ vẫn dùng mục tiêu hiện tại, phải công bố hạn chế này.
5. **Chống trùng theo từng nghiệp vụ:** Nhật ký có tối đa một log/lịch; AI dùng clientRequestId; cân nặng upsert theo ngày. Không suy rộng rằng mọi POST đều an toàn để tự retry.
6. **AI là tư vấn theo context:** Backend quyết định dữ liệu cung cấp và quyền; AI không có quyền sửa dữ liệu. Trả lời có vẻ hợp lý chưa đủ để chứng minh đã dùng đúng context.
7. **Quyền phải kiểm tra ở server:** Ẩn menu không thay thế kiểm tra role/ownership. userId lấy từ phiên xác thực, không tin dữ liệu do client tự khai.
8. **Tính nguyên tử:** Hoàn thành buổi tập và đổi trạng thái cùng giao dịch; hồ sơ và mục tiêu cùng giao dịch; thay đổi admin và audit cùng giao dịch. Gọi AI tách khỏi giao dịch dài.
9. **Offline và dữ liệu nháp:** Chưa hỗ trợ ghi offline. Yêu cầu giữ input khi lỗi không đảm bảo phục hồi sau khi hệ điều hành đóng app.
10. **Mức hoàn thiện:** Tài liệu release còn gate chưa đạt; mô tả chức năng đã triển khai không thay thế bằng chứng E2E trên bản release.

## 10. Nguồn đối chiếu và trạng thái xác nhận

- `02-use-cases.md`: mã use case, actor, đặc tả trọng tâm.
- `04-business-rules.md`: quy tắc dữ liệu, quyền, công thức, trạng thái, giới hạn và retry.
- `16-workout-program-schedule-design.md`: tham chiếu lịch–buổi, archive và version.
- `18-workout-log-design.md` và `WorkoutLogService.java`: xử lý log, khóa, giao dịch, chống trùng và sai lệch đồng hồ.
- `27-ai-coach-design.md` và `AiCoachService.java`: giao dịch ngắn, trạng thái request và clientRequestId.
- `29-weight-reset-design.md`, `31-admin-design.md`: cân nặng, reset, revision, khóa tài khoản và audit.
- `AuthController.java`, `HealthProfileController.java`: đối chiếu thao tác đăng ký/đăng nhập/reset và lưu hồ sơ.
- `33-feature-freeze.md`, `39-e2e-release-candidate.md`: giới hạn và bằng chứng kiểm thử ghi nhận trong repository.

Theo `39-e2e-release-candidate.md`, các bước E2E chính và một số thử nghiệm mạng/vòng đời trên APK release vẫn NOT_RUN; AI có vấn đề quota provider và chưa tag RC. Không diễn giải test tự động/API đã đạt thành việc toàn bộ hành trình bản release đã được nghiệm thu. Bản phân tích này không gọi dịch vụ hoặc chạy lại các bộ test đó.
