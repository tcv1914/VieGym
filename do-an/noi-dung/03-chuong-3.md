# CHƯƠNG III: KẾT QUẢ CÀI ĐẶT ỨNG DỤNG VIEGYM

Chương này trình bày môi trường cài đặt và kết quả xây dựng từng chức năng của hệ thống VieGym trên ứng dụng Android và trang quản trị. Các chức năng được trình bày theo thứ tự sử dụng, mỗi chức năng gồm ảnh chụp màn hình và mô tả những xử lý chính mà người dùng nhìn thấy.

## 3.1. Môi trường cài đặt hệ thống

### 3.1.1. Công nghệ và phiên bản

Em xây dựng hệ thống gồm bốn thành phần chạy riêng: ứng dụng di động Flutter, máy chủ Spring Boot, dịch vụ AI FastAPI và trang quản trị React, dùng chung một cơ sở dữ liệu PostgreSQL. Bảng sau liệt kê công nghệ và phiên bản đã dùng.

Bảng: Công nghệ và phiên bản của từng thành phần
| Thành phần | Công nghệ / phiên bản |
|---|---|
| Ứng dụng di động (`mobile/`) | Flutter 3.47.7 (Dart ≥ 3.13), `flutter_riverpod` ^3.4.3, `http` ^1.6.0, `flutter_secure_storage` 11.2.0 |
| Máy chủ (`backend/`) | Spring Boot 4.1.1, Spring Security (OAuth2 Resource Server, JWT ký RSA), Spring Data JPA, Flyway 12.4.0, biên dịch Java 21 (máy phát triển chạy JDK 24) |
| Cơ sở dữ liệu | PostgreSQL 17 kèm tiện ích pgvector (ảnh Docker `pgvector/pgvector:pg17-trixie`), migration Flyway V1 đến V23 (v1) và V24 trở đi (v2; đợt 5 bắt đầu từ V33) |
| Dịch vụ AI (`ai-service/`) | Python 3.13, FastAPI 0.161.1, uvicorn 0.54.0, thư viện `google-genai`, mô hình sinh văn bản cấu hình bằng `GEMINI_MODEL` (khuyến nghị `gemini-2.5-flash`), mô hình nhúng `gemini-embedding-001` (768 chiều) |
| Trang quản trị (`admin/`) | React 18.3.1, react-router-dom 6.30.6, TypeScript 5.6.3, Vite 5.4.21, Vitest 2.1.9 |
| Hộp thư thử nghiệm | Mailpit v1.27 (nhận email chứa mã OTP đăng ký và đặt lại mật khẩu, không gửi ra Internet) |
| Kho đối tượng (kế hoạch đợt 7) | MinIO, chưa được đưa vào môi trường chạy |
| Đóng gói | Docker Compose (môi trường phát triển và staging) |

### 3.1.2. Yêu cầu phần cứng và phần mềm

Bảng sau tổng hợp công cụ cần cài trên máy phát triển và thiết bị thử nghiệm, theo hướng dẫn trong `README.md`.

Bảng: Yêu cầu môi trường phát triển và thiết bị thử nghiệm
| Hạng mục | Yêu cầu |
|---|---|
| Hệ điều hành máy phát triển | Windows 11 (các lệnh trong tài liệu viết cho PowerShell) |
| Phần cứng máy phát triển | Máy thực hiện đo hiệu năng có 16 CPU logic, Docker Desktop được cấp 8 GB RAM |
| Công cụ bắt buộc | Git, Docker Desktop, JDK 21, Python 3.13, Node.js, Flutter SDK, Android SDK và adb, OpenSSL |
| Thiết bị thử nghiệm | Điện thoại Android OPPO CPH2565, Android 15 (API 35), màn hình 1080×2400, kết nối USB và bật gỡ lỗi USB |
| Kết nối điện thoại với máy chủ | `adb reverse tcp:8080 tcp:8080` (môi trường phát triển) hoặc `tcp:18080` (staging) |
| Trình duyệt cho trang quản trị | Trình duyệt hiện đại truy cập `http://127.0.0.1:5173` (phát triển) hoặc `http://127.0.0.1:15173` (staging) |

Ứng dụng chỉ hỗ trợ Android, chưa chạy thử trên máy ảo (emulator). Bản phát hành chỉ xin quyền `INTERNET` và chỉ cho phép HTTP thường tới `127.0.0.1` hoặc `localhost`; máy chủ khác bắt buộc dùng HTTPS.

### 3.1.3. Triển khai bằng Docker Compose và môi trường staging

Môi trường phát triển dùng `infra/compose.yaml` chạy PostgreSQL 17 kèm pgvector (cổng `127.0.0.1:5432`) và Mailpit. Backend, dịch vụ AI và trang admin chạy trực tiếp trên máy phát triển. Mật khẩu cơ sở dữ liệu, khóa ký JWT và khóa Gemini không có trong Git: mỗi người tự tạo từ tệp mẫu `.env.example` và sinh cặp khóa RSA bằng OpenSSL. Dữ liệu mẫu (bài tập, món ăn, giáo án mẫu) nằm trong migration Flyway nên backend tự nạp ở lần chạy đầu. Riêng kho tri thức RAG được nạp bằng script `tools/knowledge/ingest_kb.py` sau khi backend đã tạo bảng, vì cần gọi `ai-service` để tạo vector nhúng; khi chưa nạp, chatbot vẫn hoạt động nhưng không có nguồn tham khảo.

Môi trường staging (`infra/staging/compose.yaml`) chạy toàn bộ bằng Docker, tách hẳn khỏi môi trường phát triển (cơ sở dữ liệu `viegym_staging`, volume riêng, mật khẩu và khóa riêng). Thứ tự khởi động và kiểm tra sức khỏe như sau.

- PostgreSQL phải đạt trạng thái healthy (`pg_isready`) và dịch vụ AI phải trả lời `GET /health` trước khi backend chạy.
- Backend chạy Flyway migrate lúc khởi động, healthcheck gọi `GET /api/v1/system/health` có truy vấn cơ sở dữ liệu; sau đó mới tới trang admin (nginx phục vụ bản build tĩnh và chuyển tiếp `/api`, `/media` sang backend).
- Chỉ backend (`18080`), trang admin (`15173`) và Mailpit (`18025`) được mở ra `127.0.0.1`. PostgreSQL và dịch vụ AI không mở cổng, chỉ nằm trong mạng nội bộ của Compose.
- Backend và dịch vụ AI chạy bằng người dùng không phải root; ảnh dịch vụ AI chỉ chứa mã nguồn cần thiết, không mang tệp `.env` vào ảnh.
- Khởi động lạnh (tắt rồi bật lại, giữ volume) mất 21 giây cho tới khi trang admin trả lời (theo báo cáo ngày 15).

Theo báo cáo ngày 15, staging hiện là môi trường nội bộ trên máy phát triển. Hệ thống chưa được triển khai lên máy chủ có địa chỉ công khai, chưa có HTTPS và chưa kiểm tra truy cập qua Wi-Fi hoặc Internet.

Từ phiên bản v2, bảng công nghệ trên vẫn đúng với bốn thành phần; điểm khác là dữ liệu bài tập và món ăn lớn không nạp bằng Flyway mà bằng trình nhập (profile `dataset-import` của backend) chạy một lần từ các tệp dữ liệu đã được kiểm tra bằng quy trình ETL viết bằng Python ở thư mục `datasets/`. Môi trường staging chưa được dựng lại cho v2; phần v2 hiện được kiểm tra trên môi trường phát triển.

## 3.2. Kết quả cài đặt

Mục này trình bày giao diện và hành vi của từng chức năng trên ứng dụng Android và trang quản trị. Ở bản MVP, thanh điều hướng dưới có bảy mục; từ đợt cập nhật giao diện ngày 01/12/2026, thanh điều hướng được gom lại thành năm tab: Tổng quan, Tập luyện, Dinh dưỡng, Sức khỏe và AI Coach. Tab Tập luyện có ba tab con Lịch tập, Giáo án, Bài tập; tab Dinh dưỡng có hai tab con Thực đơn, Món ăn. Theo dõi cân nặng được mở từ tab Sức khỏe. Mỗi tab chỉ được tạo ở lần mở đầu tiên rồi giữ nguyên trạng thái khi chuyển qua lại; các liên kết trên màn Tổng quan chuyển thẳng tới đúng tab con.

[[ẢNH: Thanh điều hướng năm tab và tab con của Tập luyện | Mô tả cần chụp: tab Tập luyện đang mở tab con Lịch tập, thấy rõ thanh điều hướng dưới với năm mục Tổng quan, Tập luyện, Dinh dưỡng, Sức khỏe, AI Coach và hàng tab con Lịch tập, Giáo án, Bài tập ở đầu màn hình]]

Lưu ý về phiên bản: các mục từ 3.2.1 đến 3.2.15 mô tả giao diện và hành vi của phiên bản v1 như đã chụp. Khi xây dựng lại v2, một số màn hình đã đổi (đăng ký và quên mật khẩu dùng mã OTP, hồ sơ sức khỏe thành onboarding 11 bước, thư viện bài tập, lịch tập, ghi buổi tập, kỷ lục, cân nặng, Tổng quan, đăng nhập và nhật ký kiểm toán của trang quản trị). Mỗi mục như vậy có ghi chú ở cuối mục, và kết quả của v2 được trình bày riêng ở mục 3.3. Các ảnh chụp của v1 được giữ lại để đối chiếu; ảnh của v2 sẽ chụp lại theo các khung ảnh ở mục 3.3.

### 3.2.1. Đăng ký và đăng nhập

Người dùng tạo tài khoản bằng email, họ tên và mật khẩu, sau đó đăng nhập để nhận cặp token. Phiên đăng nhập được lưu trong bộ nhớ an toàn của thiết bị nên người dùng không phải đăng nhập lại khi mở lại ứng dụng. Nếu chưa có hồ sơ sức khỏe, ứng dụng chuyển người dùng tới màn tạo hồ sơ.

[[ẢNH: Giao diện màn hình đăng nhập | Mô tả cần chụp: màn hình Đăng nhập của ứng dụng, ô Email và Mật khẩu đã nhập dữ liệu mẫu (mật khẩu đang che), nút Đăng nhập, liên kết Quên mật khẩu và Đăng ký hiển thị rõ]]

[[ẢNH: Màn hình đăng ký báo lỗi khi nhập lại mật khẩu không khớp | Mô tả cần chụp: màn hình Đăng ký (giao diện mới) đã nhập họ tên, email mẫu, mật khẩu và ô nhập lại khác mật khẩu; dòng báo lỗi "Mật khẩu nhập lại không khớp" hiện dưới ô nhập lại]]

[[ẢNH: Giao diện thông báo lỗi khi đăng nhập sai | Mô tả cần chụp: màn hình Đăng nhập sau khi nhập sai mật khẩu, thông báo lỗi chung "Email hoặc mật khẩu sai" hiện ngay trên form, người dùng vẫn ở lại màn đăng nhập]]

Thao tác và hành vi của chức năng:

- Đăng ký: nhập email, họ tên (tối đa 100 ký tự), mật khẩu và nhập lại mật khẩu. Mật khẩu dài 8 đến 72 ký tự, có chữ cái và chữ số; màn hình hiện các điều kiện này dưới ô mật khẩu. Nếu nhập lại không khớp, ô nhập lại báo "Mật khẩu nhập lại không khớp" và ứng dụng không gửi yêu cầu (như hai hình trên).
- Email đã đăng ký (không phân biệt hoa thường) bị máy chủ từ chối bằng mã `EMAIL_ALREADY_EXISTS`; lỗi được hiện dưới ô email. Trường `role` do máy khách gửi lên bị bỏ qua, tài khoản mới luôn có vai trò người dùng.
- Đăng ký thành công: ứng dụng quay về màn đăng nhập với thông báo "Đăng ký thành công. Hãy đăng nhập."
- Đăng nhập sai mật khẩu hoặc email không tồn tại: cùng một thông báo lỗi, máy chủ không tiết lộ email nào có trong hệ thống.
- Tài khoản bị khóa không đăng nhập được và nhận thông báo bị khóa.
- Chống dò mật khẩu: sai quá 5 lần trong 15 phút với cùng một email (hoặc 20 lần với cùng một địa chỉ IP) thì máy chủ trả mã 429 kèm thời gian chờ; ứng dụng hiện nguyên thông báo của máy chủ.
- Access token hết hạn sau 15 phút và được làm mới tự động một lần cho nhiều yêu cầu cùng lúc. Mất mạng khi mở ứng dụng chỉ hiện màn lỗi có nút Thử lại, không đăng xuất người dùng.
- Đăng xuất thu hồi phiên hiện tại; đổi sang tài khoản khác không còn thấy dữ liệu của tài khoản trước.

**Cập nhật v2.** Đăng ký không còn quay thẳng về màn đăng nhập: sau khi gửi thông tin, tài khoản ở trạng thái chờ xác thực và ứng dụng mở màn nhập mã OTP 6 số có đếm ngược để gửi lại. Tài khoản quản trị đăng nhập trên ứng dụng di động bị từ chối với thông báo chỉ dùng trang quản trị. Chi tiết ở mục 3.3.4.

### 3.2.2. Quên mật khẩu

Người dùng quên mật khẩu nhập email để nhận mã xác thực 6 chữ số, rồi nhập mã cùng mật khẩu mới. Trong môi trường thử nghiệm, thư được giữ lại ở Mailpit nên không gửi tới hộp thư thật.

[[ẢNH: Giao diện bước nhập email của chức năng quên mật khẩu | Mô tả cần chụp: màn hình Quên mật khẩu bước 1 với ô email đã nhập dữ liệu mẫu, dòng hướng dẫn "Nhập email tài khoản VieGym để nhận mã xác thực gồm 6 chữ số." và nút Gửi mã xác thực]]

[[ẢNH: Giao diện bước nhập mã và mật khẩu mới | Mô tả cần chụp: màn hình bước 2 với ô mã 6 số, mật khẩu mới, nhập lại mật khẩu mới, các nút Đặt lại mật khẩu và Gửi lại mã; có thể chụp thêm trạng thái báo mã sai]]

[[ẢNH: Thư chứa mã đặt lại mật khẩu trong Mailpit | Mô tả cần chụp: giao diện web Mailpit hiển thị thư "VieGym - Mã đặt lại mật khẩu" bằng tiếng Việt có dấu, nhìn rõ mã 6 chữ số (dùng tài khoản thử nghiệm, che địa chỉ email nếu cần)]]

Thao tác và hành vi của chức năng:

- Máy chủ luôn trả cùng một kết quả cho email tồn tại và không tồn tại, chỉ email thật mới nhận được thư, nên không dò được email đã đăng ký qua chức năng này.
- Mã có hiệu lực 15 phút, mỗi mã chỉ dùng được một lần; yêu cầu mã mới làm mã cũ mất hiệu lực. Mỗi email nhận tối đa 3 mã trong một giờ, mỗi địa chỉ IP gửi tối đa 10 yêu cầu đặt lại trong 15 phút.
- Nhập sai mã 5 lần thì mã bị vô hiệu, kể cả khi sau đó nhập đúng mã.
- Mật khẩu mới phải thỏa cùng quy tắc với màn đăng ký; mật khẩu yếu bị chặn ngay trên ứng dụng.
- Đặt lại thành công: mật khẩu cũ không còn dùng được, mọi phiên và token cũ bị thu hồi, ứng dụng quay về màn đăng nhập với email điền sẵn.
- Hệ thống chỉ lưu giá trị băm của mã, không lưu mã gốc.

**Cập nhật v2.** Mã đặt lại mật khẩu chuyển sang cơ chế OTP chung với đăng ký (hạn 10 phút, gửi lại sau 60 giây); Cài đặt có thêm màn Bảo mật tài khoản để đổi mật khẩu.

### 3.2.3. Hồ sơ sức khỏe và chỉ số

Người dùng khai báo giới tính, ngày sinh, chiều cao, cân nặng, mức vận động và mục tiêu. Máy chủ tính BMI, BMR theo công thức Mifflin-St Jeor, TDEE, lượng calo mục tiêu và macro (đạm, bột đường, béo) rồi trả về cho ứng dụng. Kết quả tính luôn do máy chủ thực hiện, ứng dụng chỉ hiển thị.

[[ẢNH: Giao diện form tạo hồ sơ sức khỏe và thông báo lỗi | Mô tả cần chụp: màn hình "Tạo hồ sơ sức khỏe" khi bấm Lưu lúc còn trống, các lỗi hiện dưới từng ô (giới tính, ngày sinh, chiều cao, cân nặng, mức vận động, mục tiêu)]]

[[ẢNH: Giao diện kết quả chỉ số sau khi lưu hồ sơ | Mô tả cần chụp: màn hình tóm tắt hồ sơ với dữ liệu mẫu nam, sinh 10/05/2004, 170 cm, 65 kg, mức vận động Vừa, mục tiêu Tăng cơ; hiển thị BMI 22,49, tuổi 22, mục tiêu 2.791,6 kcal và đạm 117,0 g, bột đường 406,4 g, béo 77,5 g]]

Thao tác và hành vi của chức năng:

- Giá trị được chấp nhận: tuổi từ 18 đến 80 (tính theo ngày sinh), chiều cao 100 đến 250 cm, cân nặng 30 đến 300 kg; giới tính chỉ gồm Nam và Nữ. Giá trị ngoài khoảng, ngày sinh trong tương lai hoặc giá trị liệt kê lạ đều bị trả về lỗi theo từng trường và hồ sơ đã lưu không bị thay đổi.
- Ô số nhận cả dấu phẩy và dấu chấm; chiều cao nhập `170,25` bị báo "Nhập số, tối đa 1 chữ số lẻ". Số hiển thị theo định dạng Việt Nam (dấu phẩy thập phân).
- Mức calo mục tiêu không thấp hơn ngưỡng tối thiểu (1.200 kcal với nữ, 1.500 kcal với nam); khi áp dụng ngưỡng này, màn hình có ghi chú.
- Mất mạng khi bấm Lưu: ứng dụng báo lỗi kết nối, giữ nguyên dữ liệu trên form và không báo thành công giả.
- Lần đầu đăng nhập chưa có hồ sơ, người dùng phải lưu hồ sơ mới vào được các màn còn lại.
- Mỗi người dùng chỉ có một hồ sơ; nhiều yêu cầu lưu đầu tiên đồng thời vẫn chỉ tạo một hồ sơ.

**Cập nhật v2.** Form hồ sơ được thay bằng onboarding 11 bước và màn kết quả; chỉ số tính theo công thức của SRS và trả trạng thái INCOMPLETE kèm lý do khi chưa đủ điều kiện. Xem mục 3.3.5.

### 3.2.4. Thư viện bài tập

Ở bản MVP, thư viện gồm 32 bài tập biên soạn tiếng Việt, trong đó 29 bài có ảnh nhỏ và ảnh GIF minh họa, 3 bài chưa có hình (Bodyweight Squat, Plank, Bird Dog). Ở đợt v1.3, migration V16 nạp thêm 1.295 bài còn lại của bộ exercises-dataset kèm ảnh minh họa của bộ dữ liệu, nâng tổng thư viện lên 1.327 bài. Tên bài hiển thị dạng tên tiếng Việt kèm tên gốc trong ngoặc; hướng dẫn và lỗi thường gặp của các bài bổ sung là bản dịch máy chưa được duyệt (ghi rõ trong trường nguồn nội dung), quản trị viên có thể sửa dần trên trang quản trị. Nguồn hình ảnh ghi ngay dưới ảnh minh họa.

[[ẢNH: Giao diện danh sách thư viện bài tập | Mô tả cần chụp: tab Bài tập với ô tìm kiếm, danh sách bài tập có ảnh nhỏ và nhãn nhóm cơ · thiết bị · độ khó, có cả bài gốc và bài bổ sung từ bộ dữ liệu (tên tiếng Việt kèm tên gốc trong ngoặc), ví dụ khi tìm "squat"]]

[[ẢNH: Giao diện bộ lọc và kết quả tìm kiếm không dấu | Mô tả cần chụp: bảng lọc theo nhóm cơ, thiết bị và độ khó đang chọn Ngực + Tạ đơn + Cơ bản, hoặc ô tìm kiếm nhập "day nguc" cho ra các bài đẩy ngực; có chip lọc đang áp dụng]]

[[ẢNH: Giao diện chi tiết bài tập Push-up | Mô tả cần chụp: màn hình chi tiết bài Push-up với ảnh GIF minh họa, dòng ghi nguồn hình, các bước thực hiện và danh sách lỗi thường gặp]]

Thao tác và hành vi của chức năng:

- Tìm kiếm không phân biệt chữ hoa, chữ thường và dấu tiếng Việt: "Đẩy ngực", "day nguc" và "ĐẨY NGỰC" cho cùng kết quả. Ứng dụng chờ người dùng ngừng gõ rồi mới gửi yêu cầu.
- Có thể lọc đồng thời theo nhóm cơ, thiết bị và độ khó (kết hợp AND). Tổ hợp lọc không có bài nào hiện thông báo rỗng và nút xóa bộ lọc.
- Danh sách tải thêm khi cuộn, không trùng bài. Quay lại từ màn chi tiết vẫn giữ từ khóa, bộ lọc và vị trí cuộn; chuyển tab qua lại giữ trạng thái danh sách.
- Bài tập không có hình hiện thông báo "chưa có hình" nhưng hướng dẫn vẫn đầy đủ. Mất mạng khi xem chi tiết: ảnh được thay bằng biểu tượng, nội dung chữ vẫn hiển thị.
- Bài đã bị quản trị viên ẩn: mở từ danh sách cũ báo bài không còn khả dụng, làm mới danh sách thì bài biến mất.
- Chưa hỗ trợ video bài tập.

**Cập nhật v2.** Thư viện bài tập dùng bộ dữ liệu v2, lọc theo nhóm cơ, thiết bị, độ khó và theo thiết bị người dùng đang có, có bài thay thế và yêu thích; ảnh và GIF của Gym Visual được bỏ, thay bằng minh họa nhóm cơ. Xem mục 3.3.3.

### 3.2.5. Giáo án và lịch tập tuần

Người dùng chọn một trong 12 giáo án mẫu hoặc tự soạn giáo án gồm nhiều buổi, mỗi buổi gồm các bài với số hiệp, số lần lặp và thời gian nghỉ. Giáo án được kích hoạt để làm giáo án hiện tại, sau đó người dùng xếp các buổi vào lịch tuần.

Bản MVP có 2 giáo án mẫu (Full Body cơ bản 3 buổi, Thân trên/Thân dưới 4 buổi). Đợt v1.4 bổ sung 10 mẫu qua migration V20: Người mới — Toàn thân 2 buổi; Tại nhà không dụng cụ — 3 buổi; Tạ đơn tại nhà — 4 buổi; Đẩy / Kéo / Chân — 3 buổi và 6 buổi; Chia nhóm cơ — 5 buổi; Sức mạnh 5×5 — A/B; Giảm mỡ — Circuit 3 buổi; Mông & chân — 3 buổi; Bụng & cardio 30 phút — 3 buổi. Mỗi buổi có 4 đến 7 bài với số hiệp, số lần và thời gian nghỉ theo mục tiêu (ví dụ sức mạnh 5×5 nghỉ 120 đến 180 giây, giảm mỡ 12 đến 20 lần nghỉ 30 đến 45 giây); mô tả của mẫu ghi rõ đây là dữ liệu minh họa đồ án, chưa được chuyên gia rà soát.

[[ẢNH: Giao diện danh sách giáo án và giáo án mẫu | Mô tả cần chụp: tab con Giáo án với phần giáo án của tôi (một giáo án đang kích hoạt) và danh sách giáo án mẫu, cuộn để thấy một số mẫu mới như "Người mới — Toàn thân 2 buổi", "Đẩy / Kéo / Chân — 3 buổi"; nút dùng mẫu]]

[[ẢNH: Giao diện soạn giáo án có thông báo lỗi | Mô tả cần chụp: form giáo án tự tạo gồm hai buổi, mỗi buổi hai bài; một dòng bài tập nhập số hiệp ngoài khoảng cho phép và hiện lỗi dưới ô; có nút thêm buổi, đổi thứ tự lên xuống]]

[[ẢNH: Giao diện lịch tập theo tuần | Mô tả cần chụp: tab Lịch tập hiển thị tuần hiện tại, mỗi ngày là các buổi đã xếp với trạng thái Đã lên lịch, Đã tập, Đã hủy; nút chuyển tuần trước/sau và nút thêm lịch]]

Thao tác và hành vi của chức năng:

- Dùng giáo án mẫu sẽ tạo bản sao riêng của người dùng; sửa bản sao không làm thay đổi mẫu. Mỗi người dùng chỉ có một giáo án đang kích hoạt, tối đa 20 giáo án.
- Giáo án phải có ít nhất một buổi, mỗi buổi phải có bài, không trùng bài trong cùng một buổi. Số hiệp từ 1 đến 10, số lần lặp từ 1 đến 100, thời gian nghỉ từ 0 đến 600 giây; vi phạm bị báo lỗi ngay ở ô nhập và cả máy chủ kiểm tra lại.
- Bấm Back khi form có thay đổi chưa lưu: ứng dụng hỏi "Bỏ thay đổi?". Hai màn hình cùng sửa một giáo án: bản lưu sau nhận lỗi xung đột phiên bản và ứng dụng hỏi tải bản mới.
- Xếp lịch: chọn buổi của giáo án, chọn ngày (không xếp vào ngày đã qua theo múi giờ người dùng), giờ bắt đầu không bắt buộc. Một ngày tối đa 5 lịch chưa hủy. Buổi tập chỉ thuộc giáo án của chính người dùng.
- Lịch có thể dời ngày hoặc hủy (có hộp thoại xác nhận). Hủy lịch đã hủy hoặc đã hoàn thành bị từ chối và dữ liệu không đổi.
- Bài tập bị quản trị viên ẩn vẫn hiển thị trong lịch đã xếp, nhưng không xếp thêm lịch mới từ buổi có bài đã ẩn.
- Xóa giáo án (từ đợt v1.4): trang chi tiết giáo án riêng có nút "Xóa giáo án", hộp xác nhận ghi "Các buổi đã xếp lịch chưa tập sẽ bị hủy. Lịch sử tập vẫn được giữ." Giáo án chưa xếp lịch bị xóa hẳn; giáo án đã xếp lịch được xóa mềm, các lịch chưa tập chuyển sang Đã hủy, lịch đã tập và kết quả vẫn giữ tên cũ. Giáo án mẫu không có nút xóa.

[[ẢNH: Hộp xác nhận xóa giáo án | Mô tả cần chụp: trang chi tiết một giáo án riêng đã từng xếp lịch, đang hiện hộp thoại "Xóa giáo án?" với nội dung "Xóa “tên giáo án”? Các buổi đã xếp lịch chưa tập sẽ bị hủy. Lịch sử tập vẫn được giữ." và hai nút Hủy, Xóa]]

**Cập nhật v2.** Soạn giáo án có loại giáo án, số lần lặp từ-đến, thời lượng cho bài cardio, ghi chú và cảnh báo bài bị ẩn; lịch có thêm trạng thái bỏ lỡ và xếp theo thứ trong tuần. Xem mục 3.3.6.

### 3.2.6. Ghi buổi tập và lịch sử

Khi đến ngày tập, người dùng mở lịch, nhập số lần lặp và mức tạ thực tế cho từng hiệp rồi bấm Hoàn thành. Kết quả gồm số bài, số hiệp, tổng số lần lặp và tổng khối lượng tạ ngoài; lịch chuyển sang trạng thái Đã tập. Lịch sử cho phép xem lại các buổi đã ghi và lọc theo khoảng ngày.

[[ẢNH: Giao diện form ghi kết quả buổi tập | Mô tả cần chụp: màn hình ghi buổi tập của "Buổi A" với các bài (Goblet Squat, Chống đẩy), mỗi hiệp có ô số lần và mức tạ (ví dụ 10 × 20 kg, 8 × 22,5 kg); nút Hoàn thành ở cuối]]

[[ẢNH: Giao diện kết quả buổi tập và lịch sử | Mô tả cần chụp: màn hình chi tiết kết quả (2 bài, 4 hiệp, 40 lần, 380 kg) và danh sách lịch sử buổi tập có bộ lọc khoảng ngày]]

Thao tác và hành vi của chức năng:

- Form mở sẵn số hiệp dự kiến theo giáo án. Bấm Hoàn thành khi chưa nhập số lần hiện thông báo "Nhập số lần" và không gửi. Có thể bỏ các bài chưa tập; kết quả chỉ chứa bài đã tập. Hộp thoại xác nhận cho biết số bài, số hiệp trước khi lưu (ở bản MVP hộp thoại còn ghi chú kết quả không sửa được; từ đợt v1.1 ghi chú này được bỏ vì đã có chức năng sửa và xóa, xem mục 3.2.7).
- Giới hạn dữ liệu: 1 đến 20 bài, 1 đến 20 hiệp mỗi bài, số lần lặp là số nguyên từ 1 đến 1000, mức tạ từ 0 đến 999,99 kg (0 nghĩa là không dùng tạ ngoài), ghi chú tối đa 1000 ký tự. Số lần dạng `10.5` bị từ chối chứ không bị cắt thành 10.
- Buổi của ngày mai: nút ghi bị khóa với nhãn "Chưa tới ngày tập". Buổi của ngày đã qua vẫn ghi được và lưu theo ngày của lịch, không có giờ.
- Chống ghi trùng: gửi lại cùng một buổi nhận mã `WORKOUT_ALREADY_LOGGED` kèm mã của kết quả đã lưu, ứng dụng mở kết quả cũ thay vì ghi mới. Hai yêu cầu đồng thời chỉ tạo một kết quả.
- Mất mạng sau khi gửi mà máy chủ đã lưu: ứng dụng hỏi lại lịch, thấy kết quả và mở ra, không gửi lại. Mất mạng trước khi lưu: giữ nguyên dữ liệu đã nhập.
- Lỗi ở giữa lúc ghi làm hoàn tác toàn bộ (không có kết quả dở dang, lịch vẫn ở trạng thái đã lên lịch).
- Rời form khi đã nhập dữ liệu: hỏi "Bỏ dữ liệu đang nhập?". Kết quả giữ tên buổi và tên bài tại thời điểm ghi, kể cả khi sau đó bài bị đổi tên hoặc bị ẩn.

**Cập nhật v2.** Form ghi buổi tập được thay bằng buổi tập trực tiếp có đồng hồ nghỉ, tạm dừng, bỏ buổi và màn tổng kết. Xem mục 3.3.6.

### 3.2.7. Tập tự do, sửa và xóa buổi tập

Từ đợt v1.1, người dùng ghi được buổi tập không gắn lịch và sửa hoặc xóa buổi đã ghi. Nút "Tập tự do" nằm trên tab Lịch tập, cạnh nút lịch sử; form ghi dùng lại màn ghi buổi tập ở chế độ tự do. Chi tiết buổi tập có menu Sửa và Xóa.

[[ẢNH: Form ghi buổi tập tự do | Mô tả cần chụp: form "Tập tự do" với ô tên buổi (mặc định "Tập tự do"), ô chọn ngày, hai bài đã thêm từ thư viện bằng nút "Thêm bài", mỗi bài vài hiệp đã nhập số lần và mức tạ]]

[[ẢNH: Chi tiết buổi tập có menu Sửa, Xóa và nhãn Tự do | Mô tả cần chụp: màn chi tiết một buổi tập tự do vừa lưu, menu ở góc phải đang mở hai mục Sửa và Xóa; có thể chụp thêm danh sách lịch sử với nhãn "Tự do" thay cho tên giáo án]]

Thao tác và hành vi của chức năng:

- Tập tự do: tên buổi bắt buộc (tối đa 100 ký tự), ngày tập là hôm nay hoặc tối đa 30 ngày trước, danh sách bài ban đầu rỗng. Mã chống gửi lặp được sinh một lần khi mở form; gửi lại sau khi mất mạng nhận `WORKOUT_ALREADY_LOGGED` và ứng dụng mở buổi đã lưu.
- Sửa: nạp lại toàn bộ bài và hiệp để chỉnh, gửi kèm số phiên bản. Nếu buổi đã được sửa ở nơi khác, ứng dụng báo "Buổi tập đã được sửa ở nơi khác" và tải lại. Ngày tập không đổi được; chỉ buổi tự do mới đổi được tên buổi.
- Xóa: có hộp xác nhận, nói rõ lịch sẽ quay về "chưa tập" nếu là buổi theo lịch. Sau khi xóa, lịch sử, lịch tuần, lịch tháng và Tổng quan được tải lại.
- Bài đã bị ẩn trong buổi cũ vẫn được giữ khi sửa, nhưng không thêm mới được bài đã ẩn.

**Cập nhật v2.** Tập tự do, sửa và xóa buổi tập đã ghi được gỡ khỏi v2: buổi tập chỉ phát sinh từ lịch. Các ảnh và mô tả ở mục này là của v1.

### 3.2.8. Kỷ lục cá nhân và biểu đồ tiến bộ

Hệ thống tính ba loại kỷ lục cho mỗi bài: mức tạ cao nhất, 1RM ước tính theo công thức Epley (chỉ với hiệp từ 12 lần trở xuống) và số lần nhiều nhất trong một hiệp với bài không dùng tạ. Kỷ lục được tính lúc đọc nên luôn đúng sau khi sửa hoặc xóa buổi tập.

[[ẢNH: Huy hiệu kỷ lục mới trong chi tiết buổi tập | Mô tả cần chụp: chi tiết một buổi tập vừa lưu có bài vượt mức tạ cũ: biểu tượng cúp cạnh tên bài và dòng "Kỷ lục mới: … kg, trước … kg"; nếu có, chụp kèm hộp chúc mừng hiện ngay sau khi lưu]]

[[ẢNH: Màn Kỷ lục cá nhân | Mô tả cần chụp: màn Kỷ lục cá nhân mở từ lịch sử tập, danh sách theo tên bài, mỗi bài có các dòng Tạ cao nhất, 1RM ước tính hoặc Số lần nhiều nhất kèm ngày đạt]]

[[ẢNH: Biểu đồ tiến bộ của một bài | Mô tả cần chụp: chi tiết một bài đã tập nhiều buổi, mục "Tiến bộ của bạn" với lựa chọn chỉ số (Tạ cao nhất, 1RM ước tính, Volume, Số lần) và khoảng 30/90/365 ngày, biểu đồ đường có ít nhất 3 điểm]]

Thao tác và hành vi của chức năng:

- Buổi đầu tiên tập một bài không được tính là kỷ lục; giá trị bằng kỷ lục cũ cũng không tính. Ngay sau khi lưu buổi có kỷ lục mới, ứng dụng hiện hộp chúc mừng.
- Màn Kỷ lục cá nhân mở từ lịch sử tập, hiển thị giá trị tốt nhất hiện tại của từng bài.
- Biểu đồ vẽ bằng `CustomPainter` như biểu đồ cân nặng, không thêm thư viện; mặc định 90 ngày, tối đa 366 ngày. Chạm một điểm mở buổi tập tương ứng. Bài chưa có dữ liệu hiện màn trống có nút Tập tự do.
- Số hiển thị theo định dạng Việt Nam (dấu phẩy thập phân).

**Cập nhật v2.** Kỷ lục lưu trong bảng riêng với ba loại (mức tạ, số lần, khối lượng một hiệp) và có thêm màn Tiến độ và Phân tích kèm ma trận phục hồi nhóm cơ. Xem mục 3.3.6.

### 3.2.9. Lịch tháng và chuỗi ngày tập

Từ đợt v1.2, nút lịch trên tab Lịch tập mở màn lịch tháng. Đầu màn là thẻ chuỗi ngày tập, bên dưới là lưới tháng từ thứ Hai đến Chủ nhật và dòng tóm tắt số ngày tập, số buổi trong tháng. Màn Tổng quan cũng hiện chip chuỗi ngày tập khi chuỗi lớn hơn 0.

[[ẢNH: Lịch tháng và thẻ chuỗi ngày tập | Mô tả cần chụp: màn lịch tháng hiện tại với thẻ chuỗi "N ngày liên tiếp", "Dài nhất: M ngày"; lưới T2 đến CN có vài ngày tô màu đã tập (một ngày có "x2"), ngày còn lịch chờ có chấm nhỏ, ô hôm nay có viền; dòng tóm tắt "X ngày tập · Y buổi"]]

[[ẢNH: Bảng chi tiết một ngày trên lịch tháng | Mô tả cần chụp: bottom sheet sau khi chạm một ngày đã tập, liệt kê lịch (kèm trạng thái) và buổi tập đã ghi của ngày đó]]

Thao tác và hành vi của chức năng:

- Ngày có buổi tập (theo lịch hoặc tự do) được tô màu; ngày chỉ có lịch đã hủy không đánh dấu. Có nút tháng trước, tháng sau và nút về tháng hiện tại (chỉ hiện khi đang xem tháng khác).
- Chuỗi hiện tại vẫn được giữ nếu hôm qua có tập và hôm nay chưa tập; khi đó thẻ nhắc "Tập hôm nay để giữ chuỗi". Chuỗi bằng 0 thì thẻ hiện "Bắt đầu chuỗi mới hôm nay".
- Chạm một ngày mở bảng liệt kê lịch và buổi tập của ngày đó, chạm tiếp để mở chi tiết; ngày trống báo "Ngày này chưa có lịch hay buổi tập nào."
- Ghi, sửa, xóa buổi tập ở nơi khác làm lịch tháng và chip trên Tổng quan cập nhật.

### 3.2.10. Tra cứu món ăn và thực đơn ngày

Thư viện món ăn gồm 912 món Việt đang hiển thị (từ 928 món đã nhập), lấy từ công cụ tra cứu giá trị dinh dưỡng của Viện Dinh dưỡng Quốc gia. Số liệu dinh dưỡng tính cho một phần ăn theo nguồn, không quy đổi theo gam. Người dùng thêm món vào bốn bữa (sáng, trưa, tối, phụ) với số phần ăn tùy chọn và xem tổng dinh dưỡng của ngày so với mục tiêu.

[[ẢNH: Giao diện danh sách món ăn | Mô tả cần chụp: tab Món ăn, ô tìm kiếm nhập "pho bo tai" cho ra các món "Phở bò tái…", mỗi thẻ có ảnh món, dòng "314 kcal / 1 phần ăn theo nguồn" và vùng · mã nguồn; có chip lọc vùng]]

[[ẢNH: Giao diện chi tiết món ăn | Mô tả cần chụp: chi tiết món VPF-000272 (phở bò tái) với 314 kcal, đạm 18,7 g, bột đường 47,4 g, béo 5,5 g, nhãn "Theo nguồn công bố" và dòng ghi nguồn cùng mã]]

[[ẢNH: Giao diện thực đơn ngày | Mô tả cần chụp: tab Thực đơn hôm nay với bốn bữa, vài món đã thêm (ví dụ Phở bò tái × 1, Bún chả nem × 1,5), dòng "Đã ăn … kcal / … kcal" và thanh tiến độ; chụp thêm một trạng thái vượt mục tiêu màu đỏ nếu có]]

Thao tác và hành vi của chức năng:

- Tìm món không phân biệt dấu và chữ hoa; lọc theo vùng và danh mục; danh sách phân trang tải thêm khi cuộn; không có kết quả thì hiện thông báo rỗng và nút xóa lọc. Món bị ẩn (16 món lệch số liệu chờ rà soát) không xuất hiện.
- Thêm món: chọn món, bữa, nhập số phần từ 0,01 đến 20 (tối đa 2 chữ số lẻ, nhận `0,5` hoặc `1,5`) và xem trước số liệu. Giá trị 0, 25 hoặc 1,234 báo lỗi và khóa nút Thêm.
- Mỗi lần thêm là một mục riêng. Số liệu của món được lưu lại (snapshot) tại thời điểm thêm nên việc quản trị viên sửa hoặc ẩn món sau đó không làm đổi thực đơn đã có. Số kcal và macro do máy khách gửi lên bị bỏ qua; tổng luôn lấy từ máy chủ.
- Sửa số phần hoặc đổi bữa, xóa món có hộp thoại xác nhận "Xóa món khỏi thực đơn?".
- Chọn ngày bằng nút mũi tên, tối đa hôm nay cộng 7 ngày, có nút Hôm nay. Ngày được xác định theo múi giờ của người dùng.
- Người dùng chưa có hồ sơ thấy "Chưa có mục tiêu để so sánh" thay vì "/ 0 kcal". Khi vượt mục tiêu, màn hình hiển thị phần vượt bằng màu đỏ.
- Mất mạng khi đang gửi: giữ lại form và báo không rõ yêu cầu đã tới máy chủ hay chưa, thực đơn được tải lại để người dùng kiểm tra, tránh tạo mục giả.
- Ghi nhận phạm vi: số liệu và ảnh thuộc bản quyền của Viện Dinh dưỡng Quốc gia, chỉ dùng cho đồ án và cần xin phép trước khi phát hành công khai.

**Cập nhật v2.** Danh mục món ăn dùng bộ dữ liệu v2 và bỏ ảnh món của nguồn do vướng bản quyền. Việc nhập món theo gam và cảnh báo macro thuộc kế hoạch đợt 6 (mục 3.3.8), chưa có trên ứng dụng.

### 3.2.11. Theo dõi cân nặng

Người dùng ghi cân nặng theo ngày và xem biểu đồ biến động cùng chênh lệch trong khoảng thời gian chọn. Chức năng được mở từ màn Sức khỏe.

[[ẢNH: Giao diện biểu đồ cân nặng | Mô tả cần chụp: màn Cân nặng với biểu đồ đường có ít nhất 3 điểm (ví dụ 70 kg, 69,5 kg, 69,8 kg), dòng chênh lệch "Từ … đến …: -0,2 kg", các lựa chọn khoảng 30 ngày / 90 ngày / 1 năm, và danh sách các lần cân]]

[[ẢNH: Giao diện ghi cân nặng và hỏi cập nhật hồ sơ | Mô tả cần chụp: bảng nhập cân nặng với ngày, cân nặng (ví dụ 64,6), ghi chú; sau khi lưu hiện hộp thoại "Cập nhật hồ sơ?" với hai nút Để sau và Cập nhật]]

Thao tác và hành vi của chức năng:

- Cân nặng từ 30 đến 300 kg, tối đa 1 chữ số lẻ (64,65 bị từ chối); không chọn được ngày trong tương lai; ghi chú tối đa 500 ký tự.
- Ghi lại cùng một ngày sẽ cập nhật bản ghi cũ chứ không tạo thêm dòng. Có thể sửa lần cân cũ và xóa lần cân (hộp thoại "Xóa lần cân?").
- Chỉ khi ghi lần cân mới nhất, ứng dụng mới hỏi có cập nhật hồ sơ và tính lại mục tiêu hay không; chọn Để sau thì hồ sơ giữ nguyên số cũ. Sửa lần cân cũ không hỏi cập nhật hồ sơ.
- Biểu đồ cần ít nhất 2 lần cân để tính chênh lệch; có một điểm thì chỉ hiện chấm kèm gợi ý. Mặc định xem 90 ngày gần nhất.
- Xóa lần cân mới nhất làm "lần cân gần nhất" ở Tổng quan lùi về bản ghi trước, cân nặng trong hồ sơ không đổi.

**Cập nhật v2.** Ghi cân nặng dùng một thao tác theo ngày; nếu là ngày mới nhất, hệ thống tự đồng bộ hồ sơ và tính lại chỉ số thay vì hỏi người dùng. Màn cân nặng có biểu đồ 7, 14 hoặc 30 ngày. Xem mục 3.3.5.

### 3.2.12. Dashboard tổng quan

Màn Tổng quan gộp bốn nguồn dữ liệu của một ngày: dinh dưỡng đã ăn so với mục tiêu, buổi tập sắp tới, tiến độ tuần và cân nặng gần nhất; từ đợt v1.2 có thêm chip chuỗi ngày tập trong khối tập luyện. Số liệu do máy chủ tính để thống nhất với màn Thực đơn và chatbot.

[[ẢNH: Giao diện màn hình Tổng quan có dữ liệu | Mô tả cần chụp: màn Tổng quan của tài khoản đã có dữ liệu mẫu: tổng kcal đã ăn so với mục tiêu cùng thanh đạm/bột đường/béo, thẻ buổi tập sắp tới, tiến độ tuần (số buổi hoàn thành trên số buổi đã lên lịch), cân nặng gần nhất]]

[[ẢNH: Giao diện màn hình Tổng quan của người dùng mới | Mô tả cần chụp: màn Tổng quan của tài khoản mới chưa có dữ liệu, các thẻ rỗng kèm nút Hoàn thiện hồ sơ, Thêm món, Lên lịch; không hiện "/ 0 kcal"]]

Thao tác và hành vi của chức năng:

- Chọn ngày xem bằng nút mũi tên; đổi ngày khi đang tải không ghi nhầm dữ liệu sang ngày khác.
- Tiến độ tuần tính theo tuần bắt đầu từ thứ hai theo múi giờ người dùng, không tính lịch đã hủy ở mẫu số. Buổi tập sắp tới tính trong 30 ngày và bỏ lịch đã hủy.
- Người dùng mới nhận đủ các khối nhưng ở trạng thái rỗng; chưa có hồ sơ thì không hiển thị mục tiêu bằng 0.
- Từ Tổng quan, nút Thêm món chuyển sang Thực đơn đúng ngày đang xem; buổi đã tập mở được kết quả đã ghi; thẻ AI Coach mở chatbot.
- Thêm món hoặc hoàn thành buổi tập làm Tổng quan tải lại và phản ánh ngay. Khi tải lại bị lỗi, màn hình giữ số cũ kèm nút Thử lại.
- Dữ liệu được tách theo người dùng; truyền `userId` khác trên yêu cầu bị bỏ qua.

**Cập nhật v2.** Màn Tổng quan được viết lại theo hình dạng dashboard của SRS (lời chào theo tên hiển thị, dinh dưỡng, lịch tập hôm nay và buổi kế tiếp, tiến độ 7 ngày, danh sách dữ liệu còn thiếu). Xem mục 3.3.5.

### 3.2.13. Chatbot AI

Chatbot AI Coach trả lời bằng tiếng Việt dựa trên dữ liệu của chính người đang hỏi: hồ sơ và mục tiêu, thực đơn hôm nay, lịch và buổi tập gần đây. Backend dựng ngữ cảnh rồi gọi dịch vụ AI nội bộ, dịch vụ này gọi Gemini. Dịch vụ AI không có quyền truy cập cơ sở dữ liệu. Hội thoại được lưu và xem lại được. Từ đợt v1.3, với câu hỏi về kiến thức tập luyện và dinh dưỡng, backend tìm thêm các đoạn liên quan trong kho tri thức; câu trả lời ghi số [n] sau câu có dùng tài liệu và kết thúc bằng mục "Nguồn tham khảo".

[[ẢNH: Giao diện khung chat với AI Coach | Mô tả cần chụp: màn hình chat có câu hỏi "Hôm nay tôi đã ăn bao nhiêu kcal so với mục tiêu?" và câu trả lời của AI khớp với màn Tổng quan, có phần in đậm và gạch đầu dòng hiển thị đúng; dòng nhắc AI chỉ tư vấn, không thay thế chuyên gia y tế]]

[[ẢNH: Câu trả lời của chatbot có trích dẫn và nguồn tham khảo | Mô tả cần chụp: khung chat với câu hỏi "Người mới tập tạ nên tập mấy buổi một tuần, mỗi nhóm cơ mấy hiệp?", câu trả lời có các số [1], [2] trong câu và cuối câu trả lời có mục "Nguồn tham khảo:" liệt kê các nguồn tương ứng]]

[[ẢNH: Giao diện lỗi AI và danh sách hội thoại | Mô tả cần chụp: hai trạng thái ghép lại: (1) câu hỏi hiển thị màu đỏ kèm nút Thử lại và Sửa khi AI gặp sự cố; (2) danh sách hội thoại với tiêu đề là câu hỏi đầu tiên]]

Thao tác và hành vi của chức năng:

- Câu hỏi dài 1 đến 2.000 ký tự; ô nhập chặn ở 2.000 ký tự. Trong lúc chờ, ứng dụng hiện "AI đang trả lời…" và khóa nút Gửi; mỗi hội thoại chỉ có một câu đang chờ.
- Mỗi lần gửi có một mã `clientRequestId`. Gửi lại cùng mã cho cùng kết quả và không gọi AI lần hai; thử lại câu bị lỗi dùng lại đúng câu hỏi đã lưu.
- Lỗi từ AI (mã 502 hoặc 504) giữ lại câu hỏi và hiện nút Thử lại, Sửa. Vượt giới hạn tần suất (5 câu mỗi phút, 50 câu mỗi ngày cho mỗi người dùng) nhận mã 429 và ứng dụng hiện số giây phải chờ.
- Người dùng chưa có hồ sơ hoặc chưa ghi bữa ăn được thông báo chưa có dữ liệu, chatbot không tự đặt số.
- Khi người dùng hỏi dữ liệu của tài khoản khác hoặc yêu cầu in lệnh hệ thống, chatbot từ chối. Quyền truy cập dữ liệu không dựa vào hành vi của mô hình mà do backend chỉ đưa dữ liệu của người đang hỏi vào ngữ cảnh.
- Phần hiển thị chỉ xử lý chữ đậm và gạch đầu dòng; liên kết và HTML được giữ nguyên là chữ.
- Đổi tài khoản không còn thấy tin nhắn của người trước; mở lại hội thoại tải toàn bộ lịch sử từ máy chủ.
- Mục "Nguồn tham khảo" chỉ liệt kê các số [n] thực sự được dùng, mỗi dòng gồm tên nguồn và tên mục, kèm dòng ghi công giấy phép nếu tài liệu yêu cầu. Câu hỏi ngoài chủ đề (ví dụ thời tiết) không lấy được đoạn nào nên không có mục nguồn. Số liệu cá nhân luôn lấy từ dữ liệu của người dùng chứ không lấy từ tài liệu. Ứng dụng không cần thay đổi vì mục nguồn là một phần nội dung văn bản của câu trả lời.
- Giới hạn đã biết: khóa Gemini gói miễn phí chỉ có khoảng 20 yêu cầu mỗi ngày cho cả dự án. Khi hết hạn mức, chatbot trả lỗi "dịch vụ AI đang gặp sự cố".

### 3.2.14. Nhắc nhở, đánh giá và gợi ý của AI

Ở đợt v1.3, thẻ "Huấn luyện viên AI" được đặt ở đầu tab con Lịch tập và tab con Thực đơn. Thẻ luôn hiện nhắc nhở tính bằng quy tắc; khi có giáo án đang dùng (hoặc thực đơn hôm nay đã có món), thẻ hiện thêm đánh giá ngắn do AI viết và nút "Đánh giá lại". Khi chưa có giáo án đang dùng, thẻ hiện nút "AI gợi ý giáo án cho bạn"; khi ngày đang xem còn bữa trống, thẻ hiện nút "AI gợi ý thực đơn".

[[ẢNH: Thẻ Huấn luyện viên AI trên tab Lịch tập | Mô tả cần chụp: đầu tab con Lịch tập khi đang có giáo án: thẻ "Huấn luyện viên AI" với các dòng nhắc nhở có biểu tượng (buổi hôm nay, số buổi bỏ lỡ, chuỗi ngày tập…), phần đánh giá của AI và nút "Đánh giá lại (còn N)"]]

[[ẢNH: Bảng gợi ý giáo án và bản nháp | Mô tả cần chụp: bảng "AI gợi ý giáo án" ở hai trạng thái ghép lại: (1) ba nhóm lựa chọn Số buổi mỗi tuần, Dụng cụ, Thời lượng mỗi buổi và nút "Tạo giáo án"; (2) bản nháp gồm các buổi, bài có ảnh nhỏ, số hiệp × số lần, lý do chọn, nút "Chỉnh và lưu" và "Tạo lại (còn N lượt)"]]

[[ẢNH: Bảng gợi ý thực đơn và kết quả áp dụng | Mô tả cần chụp: bảng "AI gợi ý thực đơn" với lựa chọn số bữa, bữa cần gợi ý, ô "Món không ăn" (ví dụ "hải sản"); sau khi gợi ý, danh sách món theo bữa kèm tổng kcal, P/C/F so với mục tiêu và nút "Áp dụng"; có thể chụp thêm thực đơn ngày sau khi áp dụng]]

Thao tác và hành vi của chức năng:

- Nhắc nhở không gọi AI nên vẫn hiện khi dịch vụ AI tắt hoặc hết hạn mức; khi đó phần đánh giá báo tạm thời không dùng được. Chưa có hồ sơ sức khỏe thì thẻ mời "Điền hồ sơ sức khỏe".
- Đánh giá được tạo tự động một lần mỗi ngày cho mỗi lĩnh vực và được lưu lại; mở lại tab trong ngày không gọi AI lần nữa. "Đánh giá lại" tối đa 2 lần mỗi ngày.
- Gợi ý giáo án: AI chỉ tạo bản nháp, dòng nhắc "AI chỉ tạo bản nháp, bạn xem và chỉnh trước khi lưu."; "Chỉnh và lưu" mở form giáo án đã điền sẵn, người dùng lưu như giáo án tự tạo. Mỗi lĩnh vực tối đa 3 lượt gợi ý mỗi ngày.
- Gợi ý thực đơn: chỉ thay đổi thực đơn khi bấm "Áp dụng"; áp dụng lại cùng một gợi ý bị từ chối. Thời gian chờ AI có thể 10 đến 30 giây, ứng dụng hiện thông báo đang soạn.
- Các lần gọi AI cho đánh giá và gợi ý tính chung vào hạn mức 50 lượt mỗi ngày với chatbot.

Theo tài liệu thiết kế đợt v1.3, em đã gọi Gemini thật qua backend với một tài khoản thử: đánh giá tập luyện mất 2,8 giây, gợi ý giáo án 3 buổi tạ đơn tại nhà 45 phút mất 2,6 giây (4 bài mỗi buổi, đúng dụng cụ), gợi ý thực đơn 4 bữa không hải sản mất 3,4 giây (tổng 2.335 kcal so với mục tiêu 2.065 kcal, lệch 13%, dưới ngưỡng chỉnh 15%). Nhận xét ghi lại: mỗi bữa thường chỉ có một món và ngưỡng 15% hơi rộng với mục tiêu giảm cân.

### 3.2.15. Trang quản trị

Trang quản trị là ứng dụng web React dành cho quản trị viên, gồm bốn mục trên thanh điều hướng: Tổng quan, Bài tập, Món ăn Việt và Tài khoản. Tài khoản quản trị đầu tiên được tạo từ biến môi trường khi backend khởi động lần đầu.

#### a. Đăng nhập quản trị

[[ẢNH: Giao diện đăng nhập trang quản trị | Mô tả cần chụp: trang đăng nhập admin với ô "Email quản trị", ô Mật khẩu có nút hiện/ẩn mật khẩu và nút Đăng nhập; chụp thêm trạng thái báo lỗi khi đăng nhập bằng tài khoản người dùng thường]]

- Chỉ tài khoản có vai trò quản trị đăng nhập được; tài khoản người dùng thường bị từ chối và refresh token vừa cấp bị thu hồi ngay.
- Gọi API quản trị bằng token của người dùng thường nhận lỗi 403, không có token nhận 401.
- Hai yêu cầu cùng nhận 401 chỉ làm mới token một lần; làm mới thất bại thì kết thúc phiên. Lỗi 403 không làm đăng xuất.
- Địa chỉ điều hướng sau đăng nhập được kiểm tra để chặn chuyển hướng ra ngoài trang quản trị.

**Cập nhật v2.** Đăng nhập trang quản trị không còn lưu token trong trình duyệt: phiên dùng cookie HttpOnly kèm mã CSRF và được khôi phục bằng một lời gọi kiểm tra phiên khi tải trang (mục 3.3.4). Form bài tập và món ăn được cập nhật theo cấu trúc dữ liệu v2.

#### b. Màn Tổng quan quản trị

[[ẢNH: Giao diện tổng quan trang quản trị | Mô tả cần chụp: màn Tổng quan với các thẻ số liệu Thư viện Bài tập, Kho Món ăn Việt, Tài khoản Hệ thống, Độ phủ Danh mục; biểu đồ theo nhóm cơ, tỷ trọng danh mục món, danh sách tài khoản đăng ký gần đây]]

- Màn hình tổng hợp số bài tập, số món ăn, số tài khoản và phân bố theo nhóm cơ, danh mục; chạm vào nhóm cơ để lọc nhanh trong thư viện bài tập.

#### c. Quản lý bài tập

[[ẢNH: Giao diện danh sách bài tập trên trang quản trị | Mô tả cần chụp: trang Bài tập với ô tìm kiếm, bộ lọc Nhóm cơ và Trạng thái, bảng bài tập có ảnh xem trước, trạng thái hiển thị/ẩn và nút sửa]]

[[ẢNH: Giao diện form thêm bài tập | Mô tả cần chụp: cửa sổ "Thêm bài tập mới" với tên, nhóm cơ, thiết bị, độ khó, hướng dẫn từng bước, lỗi thường gặp, ảnh/GIF minh họa; chụp thêm một lỗi xác thực như tên trùng bài đã có]]

- Thêm, sửa, ẩn và hiện lại bài tập; không có thao tác xóa cứng. Tên bài trùng (không phân biệt hoa thường) trả lỗi 409; hướng dẫn trống, enum lạ, đường dẫn media chứa `../` hoặc `javascript:` bị từ chối.
- Mỗi lần sửa có số phiên bản (revision). Hai cửa sổ sửa cùng một bản ghi: bản lưu sau nhận `VERSION_CONFLICT` và giao diện báo đã sửa ở nơi khác, cần tải lại.
- Ẩn bài đã có lịch: lịch cũ vẫn hiển thị bài nhưng không xếp lịch mới được.

#### d. Quản lý món ăn

[[ẢNH: Giao diện danh sách món ăn trên trang quản trị | Mô tả cần chụp: trang Món ăn Việt với bộ lọc Danh mục và Trạng thái, bảng món có kcal, đạm, bột đường, béo, nguồn và nhãn chất lượng; có vài món đang ẩn]]

[[ẢNH: Giao diện form thêm món ăn | Mô tả cần chụp: cửa sổ "Thêm món ăn mới" nhập đầy đủ nguồn, khẩu phần, kcal và macro; chụp thêm cảnh báo khi kcal lệch quá 15% so với 4×đạm + 4×bột đường + 9×béo]]

- Thêm món mới bắt buộc ghi nguồn, mã món tự sinh có tiền tố `ADM-`; người dùng tìm thấy món ngay sau khi tạo. Số âm, URL `javascript:`, danh mục lạ và khối lượng không đơn vị bị từ chối.
- Món có kcal lệch hơn 15% so với tổng năng lượng tính từ macro không được hiển thị cho người dùng (chỉ lưu được khi ở trạng thái ẩn).
- Sửa số liệu hoặc ẩn món không làm đổi thực đơn của người dùng đã thêm trước đó; thêm mới món đã ẩn bị từ chối.
- Tên món chứa ký tự HTML được hiển thị dạng chữ, không thực thi mã.

#### e. Quản lý người dùng

[[ẢNH: Giao diện danh sách tài khoản trên trang quản trị | Mô tả cần chụp: trang Tài khoản với ô tìm kiếm, bảng gồm tên, email, vai trò, trạng thái, ngày tạo, nút Khóa/Mở khóa; dòng của chính quản trị viên ghi "Tài khoản của bạn", dòng admin khác ghi "Được bảo vệ"]]

[[ẢNH: Giao diện hộp thoại khóa tài khoản | Mô tả cần chụp: hộp thoại "Xác nhận khóa tài khoản" với ô "Lý do khóa tài khoản *" đã nhập lý do mẫu và nút Khóa tài khoản; chụp thêm trạng thái báo lỗi khi để trống lý do]]

- Danh sách phân trang, tìm kiếm, chỉ trả mã, email, họ tên, vai trò, trạng thái và ngày tạo; không có mật khẩu hay dữ liệu sức khỏe. Không có chức năng nào cho quản trị viên đọc hồ sơ, thực đơn hay hội thoại của người dùng.
- Khóa tài khoản bắt buộc có lý do. Khi khóa, mọi phiên và token của người đó bị thu hồi ngay: request kế tiếp nhận 401, đăng nhập nhận lỗi bị khóa. Mở khóa không khôi phục token cũ, người dùng phải đăng nhập lại.
- Quản trị viên không tự khóa mình và không khóa quản trị viên khác.

#### f. Nhật ký kiểm toán (audit)

Mọi thao tác thay đổi của quản trị viên (tạo, sửa, ẩn/hiện món và bài tập, khóa/mở khóa tài khoản) được ghi vào bảng `admin_audit_logs` trong cùng giao dịch với thao tác, nên thao tác thành công thì chắc chắn có dấu vết, thao tác lỗi thì không để lại bản ghi. Nhật ký chỉ chứa tên trường đã đổi, lý do và người thực hiện, không chứa giá trị, mật khẩu hay dữ liệu cá nhân. Ở phiên bản v1, trang quản trị chưa có màn xem nhật ký và dữ liệu được đọc bằng truy vấn SQL. Từ v2 (đợt 3), bảng này được thay bằng `audit_logs` ghi cả sự kiện bảo mật và trang quản trị có màn Audit Logs để lọc và xem chi tiết (mục 3.3.4).

[[ẢNH: Kết quả truy vấn bảng nhật ký kiểm toán | Mô tả cần chụp: kết quả câu lệnh SELECT trên bảng admin_audit_logs (công cụ quản lý PostgreSQL) với các dòng thao tác CREATE, UPDATE, DEACTIVATE, LOCK, UNLOCK của quản trị viên; che các định danh nhạy cảm]]

## 3.3. Kết quả xây dựng lại phiên bản v2

Mục này trình bày kết quả của quá trình xây dựng lại hệ thống theo đặc tả SRS v3.3. Cách làm là sửa dần trên mã nguồn đang chạy được, chia thành bảy đợt, mỗi đợt có tài liệu kế hoạch, nhánh Git riêng và được kiểm thử trước khi sang đợt sau. Hình dưới đây là lộ trình của bảy đợt.

![Hình: Lộ trình bảy đợt xây dựng lại phiên bản v2](diagrams/lo-trinh-v2.png)

### 3.3.1. Tổng hợp tình trạng các đợt

Bảng: Tình trạng các đợt xây dựng lại phiên bản v2
| Đợt | Nội dung | Tình trạng | Commit |
|---|---|---|---|
| 1 | Bộ dữ liệu v2 (ETL, danh mục thiết bị và nhóm cơ, món ăn, trình nhập chỉ thêm mới) | Đã làm | `eab0b30` |
| 2 | Hợp đồng API, giao diện xanh lá, API và màn hình danh mục | Đã làm | `16a249e` |
| 3 | Tài khoản và bảo mật: OTP, phiên quản trị bằng cookie và CSRF, nhật ký kiểm toán | Đã làm | `6e1daa8` |
| 4 | Onboarding, hồ sơ sức khỏe, dashboard, trang cá nhân, cân nặng | Đã làm, đã kiểm thử tay 16 bước | `50f931c` |
| 5 | Giáo án, lịch, buổi tập trực tiếp, kỷ lục, phân tích và phục hồi | Đang hoàn thiện, chưa commit, chưa kiểm thử tay | chưa có |
| 6 | Nhật ký bữa ăn, thông báo, đồng ý sử dụng dữ liệu cho AI | Kế hoạch đã chốt, chưa xây dựng | chưa có |
| 7 | Media MinIO, kiểm thử nghiệm thu 21 bước | Kế hoạch | chưa có |

### 3.3.2. Đợt 1: bộ dữ liệu bài tập và món ăn

Em xây dựng một quy trình ETL xác định (cùng đầu vào cho cùng đầu ra) bằng Python ở thư mục `datasets/`: đọc hai nguồn bài tập công khai (Free Exercise DB, giấy phép Unlicense, và exercises-dataset, dữ liệu giấy phép MIT), kết hợp nội dung tiếng Việt đã biên soạn, ánh xạ về danh mục chuẩn gồm 20 mã thiết bị và 20 mã nhóm cơ, rồi kiểm tra bằng các cổng chất lượng (ví dụ Bench Press phải cần thanh đòn và ghế; Pull-up cần xà đơn) trước khi xuất tệp dữ liệu. Món ăn lấy chủ yếu từ công cụ giá trị dinh dưỡng món ăn của Viện Dinh dưỡng, có ghi nguồn và mục đích học thuật, USDA FoodData Central (CC0) chỉ dùng để kiểm chéo. Trình nhập của backend chỉ thêm bản ghi mới theo cặp nguồn và mã nguồn, chạy với khóa tư vấn để không chạy song song, và lần chạy đầu nhận lại các bản ghi seed cũ để giữ nguyên UUID nên giáo án, nhật ký và thực đơn đã có không bị gãy. Ảnh và GIF của Gym Visual, ảnh món của nguồn bị bỏ vì không có giấy phép phù hợp; bài tập được minh họa bằng sơ đồ nhóm cơ. Em chưa có số liệu tổng hợp cuối cùng về số bài và số món của v2 để đưa vào đồ án.

### 3.3.3. Đợt 2: hợp đồng API, giao diện xanh lá và danh mục

Mọi API JSON được đưa về một hợp đồng chung: phản hồi bọc trong `success`, `message`, `data`; lỗi trả mã, danh sách lỗi theo trường, `correlationId` và thời điểm; tiêu đề `X-Correlation-Id`; phân trang với `page` tính từ 0, `size` mặc định 20, tối đa 100. Ứng dụng di động và trang quản trị tự bóc phong bì nên các màn hình cũ vẫn chạy. Hệ thống thiết kế Flutter dùng bộ màu xanh lá trên nền sáng (màu chính `#15803D` đạt tỷ lệ tương phản 5,0:1 với chữ trắng) làm nguồn token duy nhất. API danh mục gồm nhóm cơ, thiết bị, bài tập (lọc theo từ khóa, nhóm cơ, thiết bị, độ khó, phù hợp thiết bị của tôi), bài thay thế, yêu thích và tùy chọn thiết bị; ứng dụng có thư viện bài tập kèm sơ đồ nhóm cơ, màn chọn thiết bị với ba mẫu có sẵn và tra cứu món có nhãn "giá trị tham khảo" khi số liệu là ước tính. Trang quản trị cập nhật form bài tập và món ăn theo cấu trúc mới.

[[ẢNH: Thư viện bài tập v2 | Mô tả cần chụp: tab Bài tập với bộ lọc nhóm cơ, thiết bị, độ khó và công tắc "phù hợp thiết bị của tôi"; thẻ bài hiển thị minh họa nhóm cơ]]

[[ẢNH: Chọn thiết bị tập | Mô tả cần chụp: màn chọn thiết bị với ba mẫu Full Gym, Tạ đơn và dây, Tại nhà và danh sách thiết bị đã chọn]]

### 3.3.4. Đợt 3: tài khoản và bảo mật

Đăng ký tạo tài khoản ở trạng thái PENDING, gửi mã OTP 6 số qua email và chưa cấp token; chỉ khi nhập đúng mã (tối đa 5 lần, hạn 10 phút) tài khoản mới ACTIVE. Quên mật khẩu đi qua OTP rồi đặt mật khẩu mới. Đăng nhập tài khoản quản trị trên ứng dụng di động trả 403 `ADMIN_WEB_ONLY` và không tạo token. Trang quản trị dùng cookie `HttpOnly`, `Secure`, `SameSite=Strict` (đường dẫn riêng cho cookie truy cập và cookie làm mới), mã CSRF gửi trong `X-CSRF-Token` cho mọi thao tác thay đổi và khởi động phiên bằng `GET /admin/auth/session`, nên trình duyệt không lưu token. Mọi API quản trị yêu cầu đối tượng sử dụng ADMIN_WEB; token của ứng dụng di động bị từ chối với 403. Bảng `audit_logs` ghi thao tác quản trị và sự kiện bảo mật (đăng nhập quản trị, đổi và đặt lại mật khẩu) với dữ liệu đã che, và trang Audit Logs cho phép lọc, xem chi tiết.

[[ẢNH: Màn nhập mã OTP khi đăng ký | Mô tả cần chụp: màn nhập 6 chữ số sau khi đăng ký, có đếm ngược gửi lại mã]]

[[ẢNH: Thư chứa mã OTP trong Mailpit | Mô tả cần chụp: giao diện Mailpit hiển thị thư mã OTP đăng ký, che địa chỉ nhạy cảm]]

[[ẢNH: Trang Audit Logs của quản trị | Mô tả cần chụp: trang Audit Logs với bộ lọc và một dòng được mở xem tóm tắt thay đổi]]

### 3.3.5. Đợt 4: onboarding, hồ sơ sức khỏe, dashboard, cân nặng

Sau đăng nhập, nếu hồ sơ chưa hoàn tất, ứng dụng đưa người dùng qua onboarding 11 bước với thanh chọn dạng thước cho chiều cao và cân nặng, lưu nháp cục bộ, rồi tới màn kết quả BMI, BMR, TDEE và mục tiêu (hoặc lời giải thích khi INCOMPLETE), sau đó chọn thiết bị. Backend tính theo đúng công thức SRS, trả `calculationStatus` và lý do khi chưa đủ điều kiện; ứng dụng không tự tính chỉ số. Dashboard theo hình dạng của SRS gồm dinh dưỡng trong ngày, lịch tập hôm nay và buổi kế tiếp, tiến độ 7 ngày, chuỗi ngày tập và danh sách dữ liệu còn thiếu, không dùng dữ liệu giả. Trang cá nhân hiển thị khối lượng 7 ngày, chuỗi và xu hướng cân nặng 30 ngày. Dữ liệu hồ sơ cũ được chuyển bằng migration và tính lại chỉ số. Đợt này đã được em kiểm thử tay 16 bước trên điện thoại thật (onboarding và lưu nháp, chọn thiết bị, Dashboard, trang cá nhân, cân nặng và biểu đồ, sửa hồ sơ, trường hợp dưới 18 tuổi, đăng nhập lại, tài khoản cũ) và đều đạt.

[[ẢNH: Màn onboarding chọn chiều cao | Mô tả cần chụp: một bước onboarding dạng thước chọn chiều cao, có chỉ báo bước x trên 11]]

[[ẢNH: Màn kết quả sau onboarding | Mô tả cần chụp: màn kết quả BMI, BMR, TDEE và mục tiêu calories, macro]]

[[ẢNH: Dashboard v2 | Mô tả cần chụp: màn Tổng quan với lời chào theo tên hiển thị, thẻ dinh dưỡng, lịch tập hôm nay và tiến độ 7 ngày]]

### 3.3.6. Đợt 5: giáo án, lịch, buổi tập trực tiếp, kỷ lục và phân tích

Phần mobile của đợt này đã xong và đang được nối với backend để hoàn thiện; em chưa kiểm thử tay đợt này trên thiết bị. Giáo án có loại và trạng thái, số lần lặp từ-đến và thời lượng; lịch có bốn trạng thái PLANNED, COMPLETED, MISSED, CANCELLED và xếp được theo thứ trong tuần. Buổi tập trực tiếp có đồng hồ nghỉ tự chạy, tạm dừng và tiếp tục, bỏ buổi, bản nháp cục bộ khôi phục khi ứng dụng bị tắt; màn tổng kết hiển thị khối lượng, thời lượng, năng lượng ước tính và huy hiệu kỷ lục. Màn Tiến độ và Phân tích hiển thị tổng tải, phần trăm quá tải tăng dần, phân bổ Đẩy, Kéo, Chân và ma trận phục hồi nhóm cơ. Chức năng ghi buổi tập thủ công của v1 đã được gỡ khỏi ứng dụng. Theo ghi nhận trong tài liệu kế hoạch, bộ kiểm thử tự động phía mobile có 210 kiểm thử đạt tại thời điểm hoàn thành phần giao diện đợt 5.

[[ẢNH: Buổi tập trực tiếp | Mô tả cần chụp: màn buổi tập đang diễn ra với danh sách hiệp, ô nhập kg và reps, đồng hồ nghỉ đang chạy]]

[[ẢNH: Tổng kết buổi tập có huy hiệu kỷ lục | Mô tả cần chụp: màn tổng kết với khối lượng, thời lượng, năng lượng ước tính và huy hiệu PR mới]]

[[ẢNH: Màn Tiến độ và Phân tích | Mô tả cần chụp: màn phân tích với bộ lọc Tuần này, Tháng này, 3 tháng, phân bổ Đẩy Kéo Chân và ma trận phục hồi nhóm cơ]]

### 3.3.7. Kiểm thử các đợt đã làm

Kết quả kiểm thử em ghi nhận được theo tài liệu từng đợt như sau. Ở đợt 3, bộ kiểm thử backend chạy bằng lệnh `./mvnw -q test` cho 291 kiểm thử đạt, trang quản trị đạt kiểm tra kiểu `tsc` và `vitest`. Ở đợt 4, em kiểm thử tay 16 bước trên điện thoại OPPO CPH2565 với backend và cơ sở dữ liệu môi trường phát triển (migration đến V32), kết quả đạt. Ở đợt 5, bộ kiểm thử mobile có 210 kiểm thử đạt; kiểm thử backend và kiểm thử tay đợt này chưa có kết quả để báo cáo. Đợt 1 và 2 được kiểm tra bằng kiểm thử tự động và kiểm tra các cổng chất lượng dữ liệu, em chưa tổng hợp số lượng. Bảng kiểm thử nghiệm thu 21 bước thuộc đợt 7.

### 3.3.8. Đợt 6 và 7: kế hoạch

Hai đợt cuối chưa được xây dựng, thiết kế đã chốt như sau.

- **Nhật ký bữa ăn.** Nhập món theo khẩu phần hoặc gam; trả mục tiêu, đã ăn, còn lại, cảnh báo khi vượt (calories vượt 100 phần trăm, macro vượt 110 phần trăm) mà không chặn; lưu bản chụp mục tiêu của ngày; mẫu thực đơn là phần tùy chọn.
- **Thông báo trong ứng dụng.** Chuông trên Dashboard kèm số chưa đọc, danh sách, đọc, đọc hết, xóa; cài đặt nhắc; sinh nhắc lịch tập, uống nước và tiến độ; dự kiến dùng thư viện thông báo cục bộ của Flutter để nhắc khi ứng dụng tắt. Không dùng thông báo đẩy từ máy chủ.
- **Đồng ý sử dụng dữ liệu cho AI.** Mặc định tắt, mọi lượt gọi AI kiểm tra đồng ý trước khi lấy dữ liệu cá nhân; tắt thì chỉ dùng kiến thức chung.
- **Media (đợt 7).** Quản trị viên tải ảnh và video lên MinIO, ứng dụng nhận đường dẫn ký sẵn có thời hạn, sau đó chạy toàn bộ bảng kiểm thử nghiệm thu 21 bước.

Hai mục được hoãn có chủ đích là đăng nhập bằng Google hoặc Facebook (cần khóa ứng dụng thật) và GraphRAG cho kho tri thức.

## 3.4. Kết luận chương

Chương này đã trình bày môi trường cài đặt, cách triển khai hệ thống bằng Docker Compose và kết quả cài đặt của 15 nhóm chức năng trên ứng dụng Android và trang quản trị. Các chức năng gắn với nội dung chính của đề tài đều đã được xây dựng: nhóm luyện tập (thư viện bài tập, giáo án, lịch tập tuần, ghi buổi tập theo lịch và tự do, sửa và xóa buổi tập, kỷ lục cá nhân, biểu đồ tiến bộ, lịch tháng và chuỗi ngày tập), nhóm sức khỏe và dinh dưỡng (hồ sơ sức khỏe và chỉ số, tra cứu món ăn Việt, thực đơn ngày, theo dõi cân nặng), nhóm trợ lý AI (chatbot có kho tri thức và trích nguồn, nhắc nhở và đánh giá quá trình, gợi ý giáo án và thực đơn dạng bản nháp), cùng dashboard tổng quan và trang quản trị danh mục, tài khoản. Những hạn chế còn tồn tại và hướng phát triển được tổng hợp ở phần kết luận của đồ án.

Ở phiên bản v2, năm đợt đầu (dữ liệu, hợp đồng API và giao diện, tài khoản và bảo mật, onboarding và dashboard, luyện tập) đã được xây dựng, trong đó đợt 5 còn đang hoàn thiện và chưa kiểm thử tay; đợt 6 và 7 mới ở mức thiết kế (mục 3.3).
