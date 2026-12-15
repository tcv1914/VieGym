# CHƯƠNG I: TỔNG QUAN CÁC THAY ĐỔI CỦA PHIÊN BẢN V2

## 1.1. Mục đích của tài liệu

Tài liệu này trình bày các thay đổi của hệ thống VieGym khi chuyển từ các phiên bản v1.x (bản MVP và bốn đợt mở rộng v1.1 đến v1.4 đã mô tả trong đồ án) sang phiên bản v2. Tài liệu nêu rõ phần nào đã được xây dựng, phần nào đang hoàn thiện và phần nào mới ở mức kế hoạch, kèm lý do của những quyết định khác với đặc tả. Tài liệu được viết để đối chiếu với các chương của đồ án: nội dung đồ án đã được cập nhật theo v2, còn tài liệu này gom toàn bộ thay đổi vào một chỗ để người đọc không phải tự so sánh hai phiên bản.

Mọi thông tin lấy từ các tài liệu kế hoạch từng đợt trong thư mục `docs/` (từ `49` đến `54`), lịch sử commit và mã nguồn của kho dự án. Những nội dung chưa có kết quả đo hoặc kiểm thử thì được ghi là chưa có, không ước lượng.

## 1.2. Bối cảnh và cách tiếp cận

Sau phiên bản v1.4, em được cung cấp bộ tài liệu đặc tả mới gồm yêu cầu phần mềm (SRS v3.3), thiết kế cơ sở dữ liệu, đặc tả API, kịch bản nghiệm thu 21 bước, quy tắc giao diện và đặc tả bộ dữ liệu. Em chọn cách xây dựng lại bằng cách sửa dần trên mã nguồn đang chạy được thay vì viết lại từ đầu, vì ba lý do: giữ được phần xác thực, tính chỉ số sức khỏe và dịch vụ AI đã chạy ổn; mỗi đợt có thể kiểm thử và commit riêng; và dữ liệu của tài khoản cũ được chuyển bằng migration thay vì mất đi.

Phiên bản v2 chia thành bảy đợt. Mỗi đợt có một tài liệu kế hoạch ghi phạm vi, quyết định, phân công và tiến độ, làm trên một nhánh Git riêng tách từ đợt trước. Hình dưới đây là lộ trình bảy đợt.

![Hình: Lộ trình bảy đợt xây dựng lại phiên bản v2](diagrams/lo-trinh-v2.png)

## 1.3. Bảng tổng hợp theo đợt

Bảng sau tóm tắt nội dung, tình trạng và commit của từng đợt tại thời điểm viết tài liệu.

Bảng: Tổng hợp các đợt xây dựng lại phiên bản v2
| Đợt | Nội dung | Trạng thái | Commit |
|---|---|---|---|
| 1 | Bộ dữ liệu bài tập, thiết bị, nhóm cơ, món ăn: quy trình ETL, danh mục chuẩn, trình nhập chỉ thêm mới | Đã làm | `eab0b30` (nhánh `v2/dataset`) |
| 2 | Hợp đồng API thống nhất, hệ thống thiết kế xanh lá nền sáng, API và màn hình danh mục (bài tập, thiết bị, món ăn, yêu thích) | Đã làm | `16a249e` (nhánh `v2/api-ui`) |
| 3 | Tài khoản và bảo mật: đăng ký OTP, phiên quản trị bằng cookie và CSRF, nhật ký kiểm toán | Đã làm | `6e1daa8` (nhánh `v2/identity`) |
| 4 | Onboarding 11 bước, hồ sơ sức khỏe theo SRS, dashboard, trang cá nhân, cân nặng | Đã làm, kiểm thử tay 16 bước đạt | `50f931c` (nhánh `v2/profile`) |
| 5 | Giáo án và lịch có trạng thái, buổi tập trực tiếp, kỷ lục, phân tích và phục hồi nhóm cơ, gỡ ghi tay | Đang hoàn thiện, chưa kiểm thử tay | Chưa commit (nhánh `v2/workout`, mới có commit tài liệu kế hoạch `cee4301`) |
| 6 | Nhật ký bữa ăn theo gam hoặc khẩu phần và cảnh báo macro, thông báo trong ứng dụng, đồng ý sử dụng dữ liệu cho AI | Kế hoạch đã chốt, chưa xây dựng | Chưa có |
| 7 | Lưu trữ media bằng MinIO, kiểm thử nghiệm thu 21 bước | Kế hoạch | Chưa có |

Chưa commit nào trong số trên được đẩy lên kho từ xa tại thời điểm viết tài liệu.

## 1.4. Tác động tới nội dung đồ án

Bảng sau cho biết những phần của đồ án đã được cập nhật theo v2.

Bảng: Các phần của đồ án đã cập nhật theo phiên bản v2
| Phần | Nội dung đã cập nhật |
|---|---|
| Lời mở đầu | Thêm đoạn giới thiệu v2 và tình trạng bảy đợt |
| Chương I | Phạm vi (mục 1.1.3) thêm bảy đợt; kết quả dự kiến; kiến trúc thêm hợp đồng API và MinIO (kế hoạch); mục Spring Security thêm đối tượng token, cookie quản trị, OTP, nhật ký kiểm toán; mục Flyway thêm trình nhập; mục công cụ khác thêm MinIO |
| Chương II, mục 2.1 | Phạm vi, quy trình nghiệp vụ, bảng chức năng (sửa CN01 đến CN34, thêm CN44 đến CN54), bảng phi chức năng (thêm PCN16 đến PCN19) |
| Chương II, mục 2.2 và 2.3 | Bảng use case thêm hai nhóm của đợt 6; ghi chú cập nhật v2 sau các kịch bản giáo án, lịch, buổi tập, kỷ lục, hồ sơ, cân nặng và kế hoạch đợt 6 |
| Chương II, mục 2.4 và 2.5 | Ghi chú cập nhật v2 cho từng nhóm lớp; ghi chú API mới; biểu đồ tuần tự buổi tập trực tiếp (hình mới) |
| Chương II, mục 2.6 | Ghi chú phiên bản trước bảng; mục 2.6.3 mới: tổng hợp thay đổi theo đợt, sáu nhóm bảng mới, ERD buổi tập v2 (hình mới) |
| Chương III | Cập nhật bảng công nghệ; ghi chú v2 ở từng mục 3.2.x; mục 3.3 mới trình bày kết quả v2 và kế hoạch; mục kết luận chương đổi thành 3.4 |
| Kết luận | Thêm kết quả v2, hạn chế riêng của v2, sửa các hạn chế và hướng phát triển đã lỗi thời |

Các hình vẽ của đồ án được vẽ theo v1 và chưa vẽ lại hết. Bảng sau liệt kê các hình còn mô tả hành vi v1 hoặc chưa phản ánh v2.

Bảng: Hình vẽ của đồ án chưa cập nhật theo phiên bản v2
| Hình | Lý do |
|---|---|
| `kien-truc-tong-the` | Chưa có MinIO (đợt 7) và hợp đồng API thống nhất |
| `uc-tong-quat`, `uc-lt-ghi-buoi-tap`, `uc-lt-ket-qua` | Còn use case ghi tự do, sửa, xóa buổi tập; thiếu phân tích tiến độ, phục hồi nhóm cơ, thông báo, đồng ý sử dụng dữ liệu cho AI |
| `lop-tai-khoan-suc-khoe`, `lop-luyen-tap`, `lop-dinh-duong`, `lop-ai-quan-tri` | Thiếu lớp mới (`OtpCode`, `UserProfile`, `WorkoutSession`, `PersonalRecord`, `Equipment`, `MuscleGroup`, thông báo, đồng ý AI) |
| `td-dang-ky`, `td-quen-mat-khau`, `td-dang-nhap`, `td-lam-moi-token` | Chưa có bước OTP, đối tượng token, ADMIN_WEB_ONLY |
| `td-ghi-buoi-tap`, `td-xoa-buoi-tap`, `td-ky-luc-tien-bo` | Mô tả ghi tay, sửa, xóa và kỷ lục tính lúc đọc; đã thay bằng buổi tập trực tiếp (hình mới `td-buoi-tap-truc-tiep`) và bảng kỷ lục |
| `td-ho-so-suc-khoe`, `td-ghi-can-nang`, `td-dashboard` | Đường dẫn và luồng đã đổi ở đợt 4 |
| `td-thuc-don`, `td-chatbot`, `td-nhac-nho-danh-gia` | Chưa có nhập gam, cảnh báo macro, kiểm tra đồng ý sử dụng dữ liệu (đợt 6) |
| `td-admin-khoa-tai-khoan`, `td-admin-danh-muc` | Chưa có cookie, CSRF và nhật ký kiểm toán mới |
| `erd-tong-quan`, `erd-tai-khoan`, `erd-suc-khoe`, `erd-giao-an`, `erd-nhat-ky-tap`, `erd-dinh-duong`, `erd-ai-quan-tri` | Thiếu bảng và cột mới của v2; riêng nhóm buổi tập đã có hình bổ sung `erd-buoi-tap-v2` |

# CHƯƠNG II: CHI TIẾT CÁC ĐỢT ĐÃ LÀM

## 2.1. Đợt 1: bộ dữ liệu bài tập và món ăn

### 2.1.1. Mục tiêu và quyết định

Đợt 1 làm bộ dữ liệu chính của v2. Các quyết định chốt với người dùng gồm: sửa dần trên mã nguồn cũ; bỏ ảnh và GIF của Gym Visual vì tệp thông báo bản quyền chỉ cấp quyền cho kho gốc; chỉ làm dữ liệu trong đợt này, giao diện để các đợt sau; nguồn món ăn kết hợp, lấy món đo sẵn của Viện Dinh dưỡng làm chính (ghi nguồn và mục đích học thuật), dùng USDA FoodData Central (CC0) để kiểm chéo; giữ màu xanh lá hiện tại.

### 2.1.2. Nội dung đã làm

- Quy trình ETL xác định bằng Python ở thư mục `datasets/`, đọc Free Exercise DB (Unlicense) và exercises-dataset (dữ liệu giấy phép MIT, giữ ghi nguồn), kết hợp bản tiếng Việt, ánh xạ về danh mục chuẩn và kiểm tra bằng các cổng chất lượng cùng các ca thử vàng về thiết bị.
- Danh mục chuẩn: 20 mã thiết bị (10 mã bắt buộc của SRS và 10 mã bổ sung) và 20 mã nhóm cơ; giá trị nguồn chưa có trong ánh xạ thì bộ kiểm tra báo lỗi, không tự gom vào nhóm khác.
- Migration V24 đến V28: bảng thiết bị, nhóm cơ, bảng quan hệ với bài tập, bài tập và món ăn theo cấu trúc mới, tùy chọn người dùng và yêu thích, lô nhập và sổ đăng ký nhập.
- Trình nhập (profile `dataset-import`) chỉ thêm bản ghi mới theo cặp nguồn và mã nguồn, dùng khóa tư vấn để không chạy song song, ghi báo cáo từng lô. Lần chạy đầu nhận lại các bản ghi seed cũ để giữ nguyên UUID, nên giáo án, nhật ký và thực đơn đã có không bị gãy.
- Gỡ ảnh và GIF của Gym Visual và ảnh món của nguồn; API và dạng dữ liệu cũ được giữ nguyên trong đợt này.

### 2.1.3. Kết quả kiểm tra

Đợt có bộ kiểm thử Python (pytest) cho quy trình ETL và các ca thử vàng, và các kiểm thử phía backend được sửa theo việc không còn media. Em chưa tổng hợp số bài và số món cuối cùng của bộ dữ liệu v2 nên không nêu số trong tài liệu này.

## 2.2. Đợt 2: hợp đồng API, giao diện xanh lá và danh mục

### 2.2.1. Hợp đồng API thống nhất

Mọi API JSON trả phản hồi theo một dạng chung, nêu trong bảng sau. Các điểm không phải JSON (luồng SSE của chatbot, tệp tĩnh) được giữ nguyên.

Bảng: Hợp đồng API chung của phiên bản v2
| Thành phần | Quy ước |
|---|---|
| Phản hồi thành công | `{success, message, data}` |
| Phản hồi lỗi | `{success:false, code, message, data:null, errors:[{field, code, message}], correlationId, timestamp}` |
| Mã tương quan | Tiêu đề `X-Correlation-Id`, nhận từ máy khách hoặc tự sinh và trả lại |
| Phân trang | `data.{content, page, size, totalElements, totalPages, hasNext}`; `page` tính từ 0, `size` mặc định 20, tối đa 100 |

Ứng dụng di động và trang quản trị tự bóc phong bì, đọc dạng lỗi mới và dạng phân trang mới nên các màn hình cũ chạy tiếp mà không phải sửa từng màn.

### 2.2.2. Hệ thống thiết kế

Giao diện Flutter dùng bộ token màu xanh lá trên nền sáng làm nguồn duy nhất (thư mục `mobile/lib/core/theme/`), giữ nguyên cấu trúc token, tên token, quy tắc bốn cấp thị giác, mỗi màn một màu nhấn và nút ba cấp của tài liệu quy tắc giao diện; chỉ giá trị màu được thay. Màu chính `#15803D` được chọn vì đạt tỷ lệ tương phản 5,0:1 với chữ trắng, trong khi `#16A34A` chỉ đạt 3,3:1 nên không đủ mức AA. Màu hoàn thành dùng chung họ xanh lá nên luôn đi kèm biểu tượng hoặc nhãn để không nhầm với nút hành động chính. Tài liệu quy tắc giao diện được sửa theo bảng màu này và ghi rõ đây là quyết định của người dùng.

### 2.2.3. API và màn hình danh mục

- API: nhóm cơ, thiết bị, bài tập (tham số `q`, `muscleGroupId`, `equipmentId`, `difficulty`, `compatibleWithMyEquipment`, `sort`), chi tiết bài, bài thay thế, yêu thích bài tập và món, tùy chọn và thiết bị của người dùng, món ăn và danh mục món theo dạng mới.
- Mobile: thư viện bài tập kèm minh họa nhóm cơ thay cho ảnh, chi tiết bài, chọn thiết bị (lần đầu tập và trong Cài đặt, ba mẫu Full Gym, Tạ đơn và dây, Tại nhà), tra cứu món có nhãn "giá trị tham khảo" khi số liệu là ước tính, yêu thích.
- Trang quản trị: form bài tập và món ăn theo dạng mới (nhiều nhóm cơ và thiết bị, danh sách bước, lỗi thường gặp, lưu ý an toàn, khẩu phần).

## 2.3. Đợt 3: tài khoản và bảo mật

### 2.3.1. Tài khoản người dùng

Migration V29 mở rộng bảng người dùng (nhà cung cấp đăng nhập, mã định danh nhà cung cấp, thời điểm xác thực email, lần đăng nhập gần nhất, trạng thái PENDING), phiên và refresh token (đối tượng sử dụng, trạng thái, mã băm CSRF), thêm bảng `otp_codes` và `security_rate_limit_events`, và xóa bảng mã đặt lại mật khẩu cũ vì mã cũ có thời hạn và cách băm khác. Tài khoản đã có được đặt ACTIVE và coi như đã xác thực email.

Bảng: Luồng tài khoản của phiên bản v2
| Chức năng | Hành vi |
|---|---|
| Đăng ký | Tạo tài khoản PENDING, gửi mã OTP 6 số, không cấp token |
| Xác thực và gửi lại OTP | Mã hạn 10 phút, gửi lại sau 60 giây (nếu sớm hơn trả 429 `OTP_COOLDOWN` kèm `Retry-After`), sai tối đa 5 lần mỗi mã |
| Đăng nhập | Tài khoản quản trị trên ứng dụng di động bị từ chối 403 `ADMIN_WEB_ONLY`, không tạo token; tài khoản PENDING trả 403 `ACCOUNT_PENDING` kèm thông tin mã mới |
| Quên và đặt lại mật khẩu | Dùng chung cơ chế OTP |
| Đổi mật khẩu | Màn Bảo mật tài khoản; sai mật khẩu hiện tại trả 400 theo trường `currentPassword`; dòng xác thực 2 lớp chỉ hiển thị "chưa hỗ trợ" |
| Đăng xuất | Gọi máy chủ để thu hồi phiên rồi luôn xóa token cục bộ |

Mã OTP chỉ lưu giá trị băm BCrypt và không được ghi vào nhật ký. Khi gửi mã, hệ thống tạo cả yêu cầu mồi cho email không đủ điều kiện để người ngoài không dò được email nào đã đăng ký.

### 2.3.2. Phiên quản trị và nhật ký kiểm toán

- Trang quản trị không còn lưu token trong trình duyệt. Cookie truy cập `vg_admin_at` (đường dẫn `/api/v1/admin`) và cookie làm mới `vg_admin_rt` (đường dẫn `/api/v1/admin/auth`) có thuộc tính HttpOnly, Secure, SameSite=Strict. Mã CSRF kiểu double-submit: máy chủ trả `csrfToken` trong JSON, lưu giá trị băm, máy khách gửi lại trong tiêu đề `X-CSRF-Token` cho mọi thao tác thay đổi.
- Mọi đường dẫn `/admin/**` (trừ `/admin/auth/**`) yêu cầu đối tượng ADMIN_WEB; token của ứng dụng di động bị từ chối 403. Trang quản trị khởi động phiên bằng `GET /admin/auth/session`.
- Bảng `audit_logs` (V30) ghi vai trò người thực hiện, hành động, đối tượng, kết quả (SUCCEEDED, DENIED, FAILED), tóm tắt thay đổi đã che dữ liệu nhạy cảm, mã tương quan, địa chỉ IP và trình duyệt; dữ liệu từ bảng nhật ký cũ được chuyển sang. Nhật ký ghi cả thao tác quản trị và sự kiện bảo mật. Trang Audit Logs của trang quản trị cho phép lọc và xem chi tiết.

### 2.3.3. Kiểm thử

Theo tài liệu kế hoạch đợt 3, bộ kiểm thử backend (`./mvnw -q test`) có 291 kiểm thử đạt; trang quản trị đạt kiểm tra kiểu `tsc` và `vitest`. Mobile có kiểm thử với API giả. Em chưa có bản ghi kiểm thử tay riêng cho đợt này.

## 2.4. Đợt 4: onboarding, hồ sơ sức khỏe, dashboard, cân nặng

### 2.4.1. Hồ sơ sức khỏe theo đặc tả

Công thức theo đúng mục 6 của SRS: Mifflin-St Jeor, hệ số vận động, điều chỉnh theo mục tiêu và chia macro, dùng số thập phân và làm tròn HALF_UP hai chữ số ở bước cuối; phiên bản công thức `health-v1`. Khác v1, code không còn kẹp protein tối đa 35 phần trăm và không tự nâng calories lên ngưỡng sàn. Khi không đủ điều kiện, hệ thống trả trạng thái INCOMPLETE kèm lý do theo thứ tự ưu tiên trong bảng sau.

Bảng: Lý do tính chưa đủ của hồ sơ sức khỏe (INCOMPLETE)
| Thứ tự | Mã lý do | Điều kiện |
|---|---|---|
| 1 | `UNSUPPORTED_AGE` | Tuổi dưới 18 |
| 2 | `CALCULATION_SEX_REQUIRED` | Giới tính dùng để tính là UNSPECIFIED |
| 3 | `CALORIES_BELOW_SAFETY_THRESHOLD` | Calories chưa làm tròn dưới 1.200 (đúng 1.200 vẫn đủ) |
| 4 | `INVALID_MACRO_RESULT` | Carb âm hoặc không hữu hạn |

Khi INCOMPLETE vẫn trả BMI; BMR, TDEE và mục tiêu để trống. Với dữ liệu ví dụ của đặc tả API (tuổi 28), mã cho TDEE 2549,94 và calories 2849,94 trong khi đặc tả ghi 2549,95 và 2849,95; các chỉ số còn lại khớp. Số của đặc tả chỉ đạt được nếu làm tròn BMR trước rồi mới nhân hệ số; em giữ cách làm tròn ở bước cuối theo quy tắc chung và ghi lại độ lệch này.

### 2.4.2. API và dữ liệu

- Người dùng: `GET` và `PUT /users/me` (tên hiển thị, múi giờ, ngôn ngữ; ảnh đại diện để trống tới khi có media), bảng `user_profiles`.
- Hồ sơ: `GET`, `POST`, `PUT /health/profile` và `GET /health/metrics`; `POST` tạo hồ sơ, bản ghi cân nặng đầu tiên và mục tiêu dinh dưỡng trong một giao dịch; `PUT` không nhận cân nặng hiện tại. Có thêm trường cân nặng mục tiêu (mở rộng so với đặc tả, theo kịch bản nghiệm thu).
- Cân nặng: `GET /weight-logs`, `PUT /weight-logs/{loggedDate}` (201 khi tạo, 200 khi đã có, gửi lặp không đổi kết quả), `GET /weight-logs/trend` (7, 14 hoặc 30 ngày). Nếu là ngày mới nhất thì đồng bộ cân nặng hiện tại và tính lại chỉ số; mục tiêu dinh dưỡng không đổi.
- Dashboard đúng dạng của đặc tả; `GET /progress/summary` là phần mở rộng cho màn trang cá nhân (chuỗi ngày, 7 ngày gần nhất, tổng tuần, thân hình).
- Migration V31 và V32: tạo `user_profiles`, đổi cấu trúc hồ sơ, mục tiêu và cân nặng theo thiết kế dữ liệu; V32 viết bằng Java để tính lại chỉ số cho mọi hồ sơ cũ bằng đúng bộ tính của v2. Các đường dẫn cũ (`/health-profile/me`, `POST` và `DELETE /weight-logs`) bị gỡ.

### 2.4.3. Ứng dụng di động

Onboarding 11 bước (tên gọi, mục tiêu, giới tính, giới tính dùng để tính kèm giải thích và lựa chọn không muốn cung cấp, ngày sinh, chiều cao và cân nặng bằng thước chọn, cân nặng mục tiêu có thể bỏ qua, mức vận động, kinh nghiệm tập, xác nhận), lưu nháp cục bộ, màn kết quả hoặc lời giải thích INCOMPLETE; chặn sau đăng nhập khi hồ sơ hoặc thiết bị chưa hoàn tất. Dashboard viết lại, trang cá nhân, cập nhật cân nặng kèm biểu đồ 30 ngày, sửa hồ sơ. Ứng dụng không tự tính BMI, BMR, TDEE.

### 2.4.4. Kiểm thử

Em đã kiểm thử tay 16 bước trên điện thoại OPPO CPH2565 với backend và cơ sở dữ liệu môi trường phát triển (migration đến V32): onboarding 11 bước và lưu nháp, chọn thiết bị, Dashboard, trang cá nhân, cân nặng và biểu đồ, sửa hồ sơ, trường hợp INCOMPLETE dưới 18 tuổi, đăng nhập lại và tài khoản cũ. Kết quả: đạt.

## 2.5. Đợt 5: giáo án, lịch, buổi tập trực tiếp, kỷ lục, phân tích

Đợt này đang hoàn thiện: phần mobile (giáo án, lịch theo thứ, buổi tập trực tiếp, tổng kết, phân tích, kỷ lục) đã xong và có 210 kiểm thử tự động đạt theo tài liệu kế hoạch; phần backend đang được xây dựng nên chưa thể báo kết quả kiểm thử, và đợt chưa được kiểm thử tay hay commit.

### 2.5.1. Quyết định chính

Bảng: Các quyết định chính của đợt 5
| Chủ đề | Quyết định |
|---|---|
| Trạng thái lịch | Đổi SCHEDULED thành PLANNED, thêm MISSED. Hạn là hết ngày tập theo múi giờ người dùng cộng 4 giờ ân hạn; quá hạn mà chưa hoàn thành và không có buổi đang tập thì chuyển MISSED, cập nhật khi đọc nên không cần công việc nền. Hủy chỉ khi chưa quá hạn |
| Giáo án | Trạng thái ACTIVE, INACTIVE, ARCHIVED thay cờ đang dùng; xóa là lưu trữ kèm thời điểm xóa; loại PPL, Upper/Lower, Full Body, tự chọn; giữ số phiên bản (khóa lạc quan, lệch trả 409 `VERSION_CONFLICT`); giữ mẫu giáo án và API sao chép mẫu, tạo lại ba mẫu từ bài của dataset v2 |
| Bài trong giáo án | Số lần lặp từ-đến, thời lượng cho bài cardio và giãn cơ, ghi chú; giữ mỗi bài chỉ xuất hiện một lần trong buổi và mức tạ gợi ý khởi điểm |
| Buổi tập | Một buổi đang tập mỗi người dùng; bắt đầu và kết thúc có `Idempotency-Key`; khóa dòng lịch; lưu bản chụp bài dự kiến để khôi phục dù giáo án đổi; `GET /workout-sessions/active` trả buổi đang tập hoặc rỗng |
| Kết thúc buổi | Kiểm tra hiệp (số lần 0 đến 1000, mức tạ 0 đến 999,99, RPE 0 đến 10); chỉ tính hiệp đã hoàn thành; thời lượng trừ thời gian tạm dừng; năng lượng ước tính bằng MET nhân cân nặng nhân số giờ với MET 5,0 (sức mạnh) hoặc 7,0 (từ nửa thời lượng là cardio) |
| Kỷ lục | Bảng `personal_records` với MAX_WEIGHT, MAX_REPS, MAX_VOLUME; chỉ ghi khi vượt hẳn; lần đầu tập bài vẫn là kỷ lục nhưng huy hiệu chỉ hiện khi có giá trị cũ; thêm bảng lịch sử `personal_record_events` |
| Phân tích | `GET /progress/analytics?range=WEEK|MONTH|QUARTER` trả tổng tải, số buổi, thời lượng, phần trăm quá tải tăng dần so với kỳ trước, phân bổ Đẩy, Kéo, Chân theo kiểu vận động, chuỗi khối lượng, tỷ lệ hoàn thành |
| Phục hồi nhóm cơ | `GET /progress/recovery`: phục hồi bằng giờ từ lần tập gần nhất chia 72 giờ (nhóm lớn) hoặc 48 giờ (nhóm khác), ba trạng thái RECOVERING, PARTIAL, READY |
| Dữ liệu cũ | Mỗi nhật ký cũ thành một buổi tập đã hoàn thành; nhật ký tập tự do được gắn vào một lịch "Tập tự do" đã hoàn thành; kỷ lục tính lại từ toàn bộ nhật ký; lịch quá hạn chuyển MISSED; sao lưu cơ sở dữ liệu trước khi chạy |
| Gỡ bỏ | Gỡ `POST`, `PUT`, `DELETE /workout-logs` (ghi tay) và `/workout-records`; giữ `/workout-calendar` và tiến bộ theo bài, đổi nguồn sang nhật ký mới |

Bốn lựa chọn mặc định của người dùng được giữ nguyên: ân hạn 4 giờ, hiển thị năng lượng ước tính theo MET, phục hồi 72 giờ và 48 giờ, và gỡ hẳn ghi tay.

### 2.5.2. Cơ sở dữ liệu và API

Migration V33 đổi tên và mở rộng các bảng giáo án, buổi, bài, lịch và nhật ký theo thiết kế dữ liệu, thêm `workout_sessions`, `personal_records` và `personal_record_events`; `workout_logs` gắn một-một với buổi tập và có thời lượng, tổng khối lượng; các bảng log bài và hiệp được đổi tên (`workout_exercise_logs`, `set_number`). API buổi tập: `POST /workout-sessions/{scheduleId}/start`, `GET /workout-sessions/active`, `GET /workout-sessions/{id}`, `POST .../pause`, `.../resume`, `.../finish`, `.../discard`. Lỗi chính: 409 `ACTIVE_SESSION_EXISTS` (kèm mã buổi đang tập), 409 `INVALID_STATE_TRANSITION`, 422 `VALIDATION_ERROR` chỉ rõ trường sai.

![Hình: Lược đồ nhóm buổi tập và kỷ lục của phiên bản v2](diagrams/erd-buoi-tap-v2.png)

![Hình: Biểu đồ tuần tự chức năng buổi tập trực tiếp (v2)](diagrams/td-buoi-tap-truc-tiep.png)

### 2.5.3. Ứng dụng di động

Trình soạn giáo án (loại, ngày, bài, số hiệp, số lần từ-đến, thời lượng, nghỉ, ghi chú, cảnh báo bài ẩn hoặc thiếu thiết bị kèm gợi ý thay thế), chọn mẫu, xếp lịch theo thứ trong tuần cho nhiều tuần cùng lịch tháng, buổi tập trực tiếp (nhập từng hiệp, đồng hồ nghỉ, tạm dừng, bỏ buổi, nháp cục bộ), tổng kết, lịch sử, màn Tiến độ và Phân tích kèm ma trận phục hồi, danh sách kỷ lục. Màn ghi tay của v1 bị gỡ.

# CHƯƠNG III: KẾ HOẠCH, QUYẾT ĐỊNH VÀ MỤC HOÃN

## 3.1. Kế hoạch đợt 6

Đợt 6 dự kiến làm trên nhánh `v2/nutrition` sau khi đợt 5 được commit, migration bắt đầu từ V40. Thiết kế đã chốt và người dùng đã giữ cả sáu lựa chọn mặc định.

Bảng: Các gói công việc của đợt 6
| Gói | Nội dung |
|---|---|
| Backend bữa ăn | Giữ loại bữa trên từng mục và thêm thứ tự cho nhiều bữa phụ (không tạo bảng bữa riêng); đổi số khẩu phần thành hệ số khẩu phần kiểu số thập phân, trần 20; nhập gam khi món có khối lượng khẩu phần (0,1 đến 5.000 g), món không có thì trả 422 `GRAM_NOT_SUPPORTED`; lưu bản chụp mục tiêu của ngày; đường dẫn theo ngày `/meal-plans/{date}/entries`; mẫu thực đơn (lưu và áp dụng kiểu gộp) làm cuối và có thể cắt |
| Cảnh báo macro | Không chặn ghi; trả danh sách cảnh báo `CALORIES_OVER` khi calories vượt mục tiêu và `PROTEIN_OVER`, `CARBS_OVER`, `FAT_OVER` khi macro vượt quá 110 phần trăm; phần còn lại có thể âm; giữ cờ đã ăn và tổng tính trên mọi món |
| Backend thông báo | Bảng `notifications` (có dữ liệu điều hướng và khóa chống trùng) và `notification_preferences`; API danh sách, đọc, đọc hết, xóa (xóa mềm, gọi lại vẫn trả 204), cài đặt; sinh nhắc lịch tập trước giờ tập một tiếng (17 giờ nếu lịch không có giờ), nhắc uống nước một lần mỗi ngày lúc 10 giờ, thông báo tiến độ; tôn trọng giờ yên lặng 22 giờ đến 7 giờ; sinh lười khi đọc, không có đẩy từ máy chủ |
| Đồng ý dùng dữ liệu cho AI | Bảng `ai_consent_settings` và `ai_consent_histories`; `GET` và `PUT /ai/consent`; phiên bản đồng ý `v1.0`; mặc định DISABLED kể cả tài khoản cũ; trợ lý, thẻ đánh giá và gợi ý kiểm tra đồng ý trước khi dựng ngữ cảnh; chưa đồng ý thì chỉ dùng kiến thức chung, phản hồi có trường `mode` |
| Mobile | Bảng thêm món có hai tab Phần và Gam, thanh calories và macro, biểu ngữ cảnh báo; chuông thông báo trên Dashboard, danh sách, cài đặt nhắc, thông báo cục bộ nhắc khi ứng dụng tắt; màn đồng ý AI ở onboarding, Cài đặt và tab AI Coach |

Ngoài đợt 6: thông báo đẩy qua FCM hoặc APNs (đặc tả xếp mức P2), tóm tắt tuần bằng AI, bộ nhớ sở thích, áp dụng khuyến nghị AI nhiều loại, nhắc cân nặng nâng cao. Tiến độ: cả bốn gói chưa bắt đầu.

## 3.2. Kế hoạch đợt 7

Đợt 7 dự kiến thêm kho đối tượng MinIO: quản trị viên tải ảnh và video minh họa cho bài tập và món ăn, ứng dụng nhận đường dẫn ký sẵn có thời hạn từ backend (không công khai kho lưu trữ), ảnh đại diện của người dùng chuyển từ giá trị rỗng sang dùng bảng media. Sau đó em chạy toàn bộ bảng kiểm thử nghiệm thu 21 bước, hoàn thiện các bước còn lại và cập nhật tài liệu. Tài liệu kế hoạch chi tiết của đợt 7 chưa được viết.

## 3.3. Các quyết định lệch đặc tả và lý do

Bảng: Các quyết định khác với đặc tả của phiên bản v2
| Nội dung | Đặc tả | Quyết định | Lý do |
|---|---|---|---|
| Khóa chính | `BIGINT` | Giữ `UUID`; mã công khai là chuỗi UUID | Đổi khóa chính toàn bộ lược đồ tương đương viết lại, trái cách làm sửa dần; giữ UUID cũng giữ được liên kết dữ liệu cũ |
| Màu giao diện | Đỏ `#F2305A`, nền tối | Xanh lá, nền sáng | Yêu cầu trực tiếp của người dùng, ưu tiên cao nhất; tài liệu quy tắc giao diện được sửa theo |
| Media bài tập | Ảnh và GIF của Gym Visual | Bỏ, dùng minh họa nhóm cơ; media sẽ do quản trị tải lên ở đợt 7 | Giấy phép chỉ cấp cho kho gốc |
| Nguồn món ăn | Bảng thành phần thực phẩm và công thức tự tính | Món đo sẵn của Viện Dinh dưỡng làm nguồn chính, USDA kiểm chéo | Giữ được dữ liệu món đang dùng; ghi nguồn và mục đích học thuật |
| Nhập dữ liệu lớn | Không đưa dữ liệu lớn vào Flyway | Trình nhập chỉ thêm mới, nhận lại bản ghi seed cũ một lần | Giữ UUID, không ghi đè dữ liệu đã chỉnh |
| Công thức sức khỏe | Ví dụ làm tròn trong đặc tả API | Làm tròn một lần ở bước cuối | Quy tắc chung của đặc tả; lệch 0,01 so với ví dụ và đã ghi lại |
| Cân nặng mục tiêu | Không có trong hồ sơ | Thêm trường tùy chọn | Kịch bản nghiệm thu có bước nhập cân nặng mục tiêu |
| Màn trang cá nhân | Không có API riêng | Thêm `GET /progress/summary` | Cần dữ liệu 7 ngày, chuỗi và cân nặng cho màn |
| Màn phân tích | Không có API cho màn Tiến độ và Phân tích | Thêm `GET /progress/analytics` và `GET /progress/recovery` | Cần dữ liệu cho màn |
| Năng lượng tiêu hao | Không có công thức | Ước tính theo MET | Kịch bản nghiệm thu có hiển thị; người dùng đồng ý giữ |
| Tập tự do | Không có | Gỡ cùng ghi tay | Buổi tập chỉ phát sinh từ lịch và buổi tập trực tiếp |
| Số phiên bản giáo án, mẫu giáo án | Không có | Giữ | Giữ khóa lạc quan và nhu cầu dùng mẫu PPL |
| Thông báo | Local hoặc in-app, đẩy là P2 | Chỉ trong ứng dụng và cục bộ | Đúng mức ưu tiên của đặc tả |
| Mã `challengeId` của OTP | Dạng `otp_...` | UUID dạng chuỗi | Đặc tả không ràng buộc |

## 3.4. Các mục hoãn

- **Đăng nhập Google và Facebook.** Hoãn vì cần khóa ứng dụng thật của người dùng; các cột nhà cung cấp đăng nhập đã tạo sẵn ở đợt 3.
- **Xác thực hai lớp (2FA).** Đặc tả không có API; màn Bảo mật chỉ hiển thị trạng thái "chưa hỗ trợ".
- **GraphRAG.** Hoãn sau khi hoàn thiện v2; kho tri thức RAG dạng văn bản hiện có vẫn dùng như trước.
- **Thông báo đẩy từ máy chủ và các mục ngoài đợt 6.** Xem mục 3.1.
- **Quản lý người dùng mở rộng (mức P1).** Ngoài phạm vi đợt 3.

## 3.5. Các điểm cần lưu ý

- Đợt 5 chưa commit và chưa kiểm thử tay; đợt 6 và 7 chưa xây dựng. Các mô tả của chúng trong đồ án là thiết kế, không phải kết quả.
- Bảng kiểm thử tay của v1, staging và nhiều hình vẽ phân tích thiết kế chưa được cập nhật cho v2 (xem mục 1.4).
- Chưa có số liệu tổng hợp cuối cùng về số bài tập và số món ăn của bộ dữ liệu v2, và chưa có số lượng kiểm thử của đợt 1 và 2.
- Môi trường chạy hiện tại là môi trường phát triển trên máy cá nhân; chưa triển khai lên máy chủ thật.
