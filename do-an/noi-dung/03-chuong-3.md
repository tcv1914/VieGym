# CHƯƠNG III: KẾT QUẢ CÀI ĐẶT VÀ KIỂM THỬ ỨNG DỤNG VIEGYM

Chương này trình bày môi trường cài đặt, kết quả xây dựng từng chức năng của hệ thống VieGym và kết quả kiểm thử. Số liệu kiểm thử trong chương được lấy từ các báo cáo kiểm tra theo ngày trong thư mục `docs/` của dự án, mỗi số liệu đều ghi rõ lấy từ báo cáo của ngày nào. Những nội dung chưa được kiểm thử tay trên thiết bị hoặc chưa hoàn tất được ghi đúng như tài liệu, không tính là đạt.

## 3.1. Môi trường cài đặt hệ thống

### 3.1.1. Công nghệ và phiên bản

Em xây dựng hệ thống gồm bốn thành phần chạy riêng: ứng dụng di động Flutter, máy chủ Spring Boot, dịch vụ AI FastAPI và trang quản trị React, dùng chung một cơ sở dữ liệu PostgreSQL. Bảng sau liệt kê công nghệ và phiên bản đã dùng.

Bảng: Công nghệ và phiên bản của từng thành phần
| Thành phần | Công nghệ / phiên bản |
|---|---|
| Ứng dụng di động (`mobile/`) | Flutter 3.47.7 (Dart ≥ 3.13), `flutter_riverpod` ^3.4.3, `http` ^1.6.0, `flutter_secure_storage` 11.2.0 |
| Máy chủ (`backend/`) | Spring Boot 4.1.1, Spring Security (OAuth2 Resource Server, JWT ký RSA), Spring Data JPA, Flyway 12.4.0, biên dịch Java 21 (máy phát triển chạy JDK 24) |
| Cơ sở dữ liệu | PostgreSQL 17 kèm tiện ích pgvector (ảnh Docker `pgvector/pgvector:pg17-trixie`), migration Flyway V1 đến V20 |
| Dịch vụ AI (`ai-service/`) | Python 3.13, FastAPI 0.161.1, uvicorn 0.54.0, thư viện `google-genai`, mô hình sinh văn bản cấu hình bằng `GEMINI_MODEL` (khuyến nghị `gemini-2.5-flash`), mô hình nhúng `gemini-embedding-001` (768 chiều) |
| Trang quản trị (`admin/`) | React 18.3.1, react-router-dom 6.30.6, TypeScript 5.6.3, Vite 5.4.21, Vitest 2.1.9 |
| Hộp thư thử nghiệm | Mailpit v1.27 (nhận email đặt lại mật khẩu, không gửi ra Internet) |
| Kiểm thử backend | JUnit, Testcontainers (PostgreSQL 17) |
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

Ứng dụng chỉ hỗ trợ Android, chưa thử trên máy ảo (emulator) trong đợt kiểm thử cuối. Bản phát hành chỉ xin quyền `INTERNET` và chỉ cho phép HTTP thường tới `127.0.0.1` hoặc `localhost`; máy chủ khác bắt buộc dùng HTTPS.

### 3.1.3. Triển khai bằng Docker Compose và môi trường staging

Môi trường phát triển dùng `infra/compose.yaml` chạy PostgreSQL 17 kèm pgvector (cổng `127.0.0.1:5432`) và Mailpit. Backend, dịch vụ AI và trang admin chạy trực tiếp trên máy phát triển. Mật khẩu cơ sở dữ liệu, khóa ký JWT và khóa Gemini không có trong Git: mỗi người tự tạo từ tệp mẫu `.env.example` và sinh cặp khóa RSA bằng OpenSSL. Dữ liệu mẫu (bài tập, món ăn, giáo án mẫu) nằm trong migration Flyway nên backend tự nạp ở lần chạy đầu. Riêng kho tri thức RAG được nạp bằng script `tools/knowledge/ingest_kb.py` sau khi backend đã tạo bảng, vì cần gọi `ai-service` để tạo vector nhúng; khi chưa nạp, chatbot vẫn hoạt động nhưng không có nguồn tham khảo.

Môi trường staging (`infra/staging/compose.yaml`) chạy toàn bộ bằng Docker, tách hẳn khỏi môi trường phát triển (cơ sở dữ liệu `viegym_staging`, volume riêng, mật khẩu và khóa riêng). Thứ tự khởi động và kiểm tra sức khỏe như sau.

- PostgreSQL phải đạt trạng thái healthy (`pg_isready`) và dịch vụ AI phải trả lời `GET /health` trước khi backend chạy.
- Backend chạy Flyway migrate lúc khởi động, healthcheck gọi `GET /api/v1/system/health` có truy vấn cơ sở dữ liệu; sau đó mới tới trang admin (nginx phục vụ bản build tĩnh và chuyển tiếp `/api`, `/media` sang backend).
- Chỉ backend (`18080`), trang admin (`15173`) và Mailpit (`18025`) được mở ra `127.0.0.1`. PostgreSQL và dịch vụ AI không mở cổng, chỉ nằm trong mạng nội bộ của Compose.
- Backend và dịch vụ AI chạy bằng người dùng không phải root; ảnh dịch vụ AI chỉ chứa mã nguồn cần thiết, không mang tệp `.env` vào ảnh.
- Khởi động lạnh (tắt rồi bật lại, giữ volume) mất 21 giây cho tới khi trang admin trả lời (theo báo cáo ngày 15).

Theo báo cáo ngày 15, staging hiện là môi trường nội bộ trên máy phát triển. Hệ thống chưa được triển khai lên máy chủ có địa chỉ công khai, chưa có HTTPS và chưa kiểm tra truy cập qua Wi-Fi hoặc Internet.

## 3.2. Kết quả cài đặt

Mục này trình bày giao diện và hành vi của từng chức năng trên ứng dụng Android và trang quản trị. Ở bản MVP, thanh điều hướng dưới có bảy mục; từ đợt cập nhật giao diện ngày 01/12/2026, thanh điều hướng được gom lại thành năm tab: Tổng quan, Tập luyện, Dinh dưỡng, Sức khỏe và AI Coach. Tab Tập luyện có ba tab con Lịch tập, Giáo án, Bài tập; tab Dinh dưỡng có hai tab con Thực đơn, Món ăn. Theo dõi cân nặng được mở từ tab Sức khỏe. Mỗi tab chỉ được tạo ở lần mở đầu tiên rồi giữ nguyên trạng thái khi chuyển qua lại; các liên kết trên màn Tổng quan chuyển thẳng tới đúng tab con.

[[ẢNH: Thanh điều hướng năm tab và tab con của Tập luyện | Mô tả cần chụp: tab Tập luyện đang mở tab con Lịch tập, thấy rõ thanh điều hướng dưới với năm mục Tổng quan, Tập luyện, Dinh dưỡng, Sức khỏe, AI Coach và hàng tab con Lịch tập, Giáo án, Bài tập ở đầu màn hình]]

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

### 3.2.7. Tập tự do, sửa và xóa buổi tập

Từ đợt v1.1, người dùng ghi được buổi tập không gắn lịch và sửa hoặc xóa buổi đã ghi. Nút "Tập tự do" nằm trên tab Lịch tập, cạnh nút lịch sử; form ghi dùng lại màn ghi buổi tập ở chế độ tự do. Chi tiết buổi tập có menu Sửa và Xóa.

[[ẢNH: Form ghi buổi tập tự do | Mô tả cần chụp: form "Tập tự do" với ô tên buổi (mặc định "Tập tự do"), ô chọn ngày, hai bài đã thêm từ thư viện bằng nút "Thêm bài", mỗi bài vài hiệp đã nhập số lần và mức tạ]]

[[ẢNH: Chi tiết buổi tập có menu Sửa, Xóa và nhãn Tự do | Mô tả cần chụp: màn chi tiết một buổi tập tự do vừa lưu, menu ở góc phải đang mở hai mục Sửa và Xóa; có thể chụp thêm danh sách lịch sử với nhãn "Tự do" thay cho tên giáo án]]

Thao tác và hành vi của chức năng:

- Tập tự do: tên buổi bắt buộc (tối đa 100 ký tự), ngày tập là hôm nay hoặc tối đa 30 ngày trước, danh sách bài ban đầu rỗng. Mã chống gửi lặp được sinh một lần khi mở form; gửi lại sau khi mất mạng nhận `WORKOUT_ALREADY_LOGGED` và ứng dụng mở buổi đã lưu.
- Sửa: nạp lại toàn bộ bài và hiệp để chỉnh, gửi kèm số phiên bản. Nếu buổi đã được sửa ở nơi khác, ứng dụng báo "Buổi tập đã được sửa ở nơi khác" và tải lại. Ngày tập không đổi được; chỉ buổi tự do mới đổi được tên buổi.
- Xóa: có hộp xác nhận, nói rõ lịch sẽ quay về "chưa tập" nếu là buổi theo lịch. Sau khi xóa, lịch sử, lịch tuần, lịch tháng và Tổng quan được tải lại.
- Bài đã bị ẩn trong buổi cũ vẫn được giữ khi sửa, nhưng không thêm mới được bài đã ẩn.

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

Theo báo cáo ngày 11, màn Tổng quan mới được kiểm thử tự động và qua API, chưa kiểm thử tay trên điện thoại (xem mục 3.3.3).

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
- Giới hạn đã biết: khóa Gemini gói miễn phí chỉ có khoảng 20 yêu cầu mỗi ngày cho cả dự án. Khi hết hạn mức, chatbot trả lỗi "dịch vụ AI đang gặp sự cố" (xem mục 3.3.4).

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

Mọi thao tác thay đổi của quản trị viên (tạo, sửa, ẩn/hiện món và bài tập, khóa/mở khóa tài khoản) được ghi vào bảng `admin_audit_logs` trong cùng giao dịch với thao tác, nên thao tác thành công thì chắc chắn có dấu vết, thao tác lỗi thì không để lại bản ghi. Nhật ký chỉ chứa tên trường đã đổi, lý do và người thực hiện, không chứa giá trị, mật khẩu hay dữ liệu cá nhân. Trang quản trị hiện chưa có màn xem nhật ký; dữ liệu được đọc bằng truy vấn SQL khi cần.

[[ẢNH: Kết quả truy vấn bảng nhật ký kiểm toán | Mô tả cần chụp: kết quả câu lệnh SELECT trên bảng admin_audit_logs (công cụ quản lý PostgreSQL) với các dòng thao tác CREATE, UPDATE, DEACTIVATE, LOCK, UNLOCK của quản trị viên; che các định danh nhạy cảm]]

## 3.3. Kiểm thử hệ thống

### 3.3.1. Kế hoạch kiểm thử

Em kiểm thử theo nhiều mức, mỗi mức nhằm phát hiện một loại lỗi khác nhau. Kế hoạch chi tiết nằm trong tài liệu kế hoạch kiểm thử ngày 16.

Bảng: Các mức kiểm thử của dự án
| Mức | Công cụ | Nội dung kiểm tra |
|---|---|---|
| Kiểm thử đơn vị và tích hợp backend | JUnit, Testcontainers (PostgreSQL 17, từ đợt v1.3 dùng ảnh pgvector) | Công thức sức khỏe, nghiệp vụ từng module, phân quyền theo người dùng, xác thực, các tình huống đồng thời (race), hoàn tác giao dịch. Cơ sở dữ liệu tạo mới mỗi lần chạy, mỗi test tự tạo tài khoản riêng; AI và email dùng bản giả |
| Kiểm thử widget và đơn vị Flutter | `flutter test`, `flutter analyze` | Màn hình, trạng thái tải, lỗi, rỗng, kiểm tra nhập liệu, xử lý mất mạng, đổi tài khoản |
| Kiểm thử trang admin | Vitest và jsdom | Máy khách API (làm mới token, lỗi), hiển thị an toàn nội dung HTML, chuyển hướng |
| Kiểm thử dịch vụ AI | pytest với nhà cung cấp giả | Khóa nội bộ, kiểm tra dữ liệu vào, xử lý lỗi và timeout; khối tri thức trong lời nhắc, endpoint nhúng và endpoint sinh JSON (đúng và sai lược đồ) |
| Kịch bản QA trên staging (`qa/`) | Script Python | Đối chiếu công thức độc lập, hợp đồng API, ma trận phân quyền, phiên và token, đầu vào và cấu hình, quét lỗ hổng phụ thuộc, đánh giá chatbot, đo độ trễ; hành trình xuyên module `journey_smoke.py` |
| Đánh giá truy xuất kho tri thức | Script `tools/knowledge/eval_retrieval.py` | Bộ 45 câu hỏi tiếng Việt có đoạn mong đợi, tính hit@5, MRR và tỉ lệ câu ngoài chủ đề không lấy đoạn nào; dùng nguyên câu SQL của backend |
| Kiểm thử tay trên điện thoại | Người dùng tự thao tác theo bảng bước | Các luồng chính trên thiết bị Android thật và trang admin trên trình duyệt |

Quy ước trạng thái kết quả là PASS, FAIL, BLOCKED và NOT_RUN. Ca chưa chạy được ghi NOT_RUN, không coi là đạt. Mục tiêu hiệu năng do em tự đặt là p95 dưới 1 giây cho API đọc ở mức demo, vì yêu cầu hệ thống không nêu ngưỡng.

### 3.3.2. Kết quả kiểm thử tự động

Bảng sau ghi số kiểm thử đạt trên tổng số của từng thành phần theo lần chạy mới nhất có ghi nhận. Backend và mobile lấy ở lần kiểm chứng sau đợt v1.4 (ngày 06/12/2026), ai-service lấy ở lần kiểm chứng đợt v1.3 (`docs/45`, cùng ngày); trang admin và các kịch bản QA trên staging là số liệu của bản MVP (ngày 16 đến 18), chưa được chạy lại sau các đợt bổ sung.

Bảng: Kết quả kiểm thử tự động mới nhất
| Bộ kiểm thử | Đạt / Tổng | Nguồn |
|---|---|---|
| Backend (JUnit + Testcontainers) | 240 / 240 | Kiểm chứng sau đợt v1.4 (06/12/2026) |
| Mobile (`flutter test`) | 182 / 182, `flutter analyze` không có lỗi | Kiểm chứng sau đợt v1.4 (06/12/2026) |
| Trang admin (Vitest) | 9 / 9 | Báo cáo ngày 17 (`docs/37`), ngày 18 (`docs/39`) |
| ai-service (pytest) | 58 / 58 | Kiểm chứng đợt v1.3 (`docs/45`) |
| Hợp đồng API (`qa/api_contract.py`, staging) | 58 / 58 | Báo cáo ngày 16 (`docs/36`) |
| Hành trình xuyên module (`journey_smoke.py`, staging) | 39 / 39 | Báo cáo ngày 15 (`docs/34`), chạy lại ngày 16 |
| Đối chiếu công thức độc lập (`qa/formula_oracle.py`) | 309 / 309 (9 ca cố định và 300 ca ngẫu nhiên, ngày 16); 109 / 109 (100 ca ngẫu nhiên, ngày 18) | `docs/36`; `docs/39` |

Số kiểm thử backend và mobile tăng dần theo từng ngày phát triển, như bảng sau.

Bảng: Số kiểm thử tự động theo ngày
| Ngày | Nội dung thêm | Backend | Mobile |
|---|---|---|---|
| 4 | Xác thực và phiên | 15 | 10 |
| 5 | Hồ sơ sức khỏe | 42 | 19 |
| 6 | Thư viện bài tập | 56 | 27 |
| 7 | Giáo án và lịch tập | 74 | 40 |
| 8 | Ghi buổi tập | 86 | 55 |
| 9 | Dữ liệu món ăn | 95 | 63 |
| 10 | Thực đơn | 107 | 75 |
| 11 | Dashboard | 116 | 87 |
| 12 | Chatbot AI | 136 | 100 |
| 13 | Cân nặng, quên mật khẩu | 154 | 115 |
| 14 | Trang quản trị | 167 | 115 |
| 16 | Kiểm thử ranh giới ngày | 169 | 115 |
| 17 | Giới hạn đăng nhập và bản vá | 173 | 115 |
| v1.1 | Tập tự do, sửa và xóa buổi tập, kỷ lục, biểu đồ tiến bộ | 189 | 140 |
| v1.2 | Lịch tháng và chuỗi ngày tập | 202 | 157 |
| v1.3 | Nhắc nhở, đánh giá và gợi ý của AI (kèm RAG, giao diện năm tab) | 235 | 179 |
| v1.4 | Xóa giáo án và giáo án mẫu mới | 240 | 182 |

Số liệu theo các báo cáo kiểm tra của ngày tương ứng; báo cáo ngày 15 ghi backend 167 và báo cáo ngày 16 ghi 169. Số liệu các đợt v1.1, v1.2, v1.3 lấy từ mục kết quả trong tài liệu thiết kế của từng đợt (`docs/42`, `docs/43`, `docs/45`); với ai-service, số kiểm thử tăng từ 16 lên 58 sau khi bổ sung endpoint nhúng và endpoint sinh JSON.

Một số kết quả đáng chú ý:

- **Công thức:** bộ tính độc lập dùng phân số chính xác và làm tròn HALF_UP ở bước cuối, viết lại từ quy tắc tính chứ không dịch từ mã backend, khớp backend ở mọi trường của 309 hồ sơ. Ca mẫu nam 25 tuổi, 175 cm, 70 kg, ít vận động, giữ cân cho BMI 22,86, BMR 1673,8, TDEE 2008,5 và macro 112,0 / 264,6 / 55,8 g.
- **Hợp đồng API:** lần chạy đầu 57/58 do một ca kiểm tra đặt kỳ vọng sai (ca C53); sau khi sửa ca này, kết quả 58/58. Các ca kiểm tra gồm cấu trúc thông báo lỗi chuẩn, phân trang (duyệt hết 912 món qua 10 trang, không trùng, không thiếu), bỏ qua các trường nguy hiểm như `role`, `userId`, `targetKcal` và không ghi dữ liệu dở dang sau đầu vào sai.
- **Giao dịch và đồng thời:** có kiểm thử cho hoàn tác khi lỗi giữa chừng, hai yêu cầu cùng lịch, hủy và hoàn thành tranh nhau, refresh token đồng thời, đặt lại mật khẩu đồng thời và quản trị viên sửa đồng thời; tất cả đạt trong 169/169 của ngày 16.
- **Ranh giới ngày:** kiểm thử với đồng hồ cố định ở 23:59:59 và 00:00:00 giờ Việt Nam xác nhận "hôm nay" của thực đơn, dashboard và cân nặng theo múi giờ của người dùng chứ không theo UTC.
- **Các đợt bổ sung:** kiểm thử tích hợp backend bao phủ các trường hợp bắt buộc trong tài liệu thiết kế của từng đợt, ví dụ: tập tự do gửi lặp trả 409, sửa với revision sai trả 409, xóa buổi theo lịch làm lịch về SCHEDULED và ghi lại được, buổi đầu không có kỷ lục và xóa buổi lập kỷ lục làm kỷ lục quay về giá trị trước, sửa và xóa đồng thời không gây lỗi 500; lịch tháng đếm đúng và không lẫn dữ liệu người khác, chuỗi ngày tập ở các trường hợp hôm nay, hôm qua, đứt chuỗi; lọc ứng viên gợi ý theo dụng cụ, độ khó, món kiêng, kết quả AI sai thì gọi lại rồi trả 422, áp dụng thực đơn hai lần trả 409, người dùng A không áp dụng được gợi ý của B.
- **Lỗi tìm được nhờ kiểm thử:** hầu hết các ca không đạt trong quá trình kiểm thử là do kỳ vọng của test sai; một số lỗi thật đã được sửa như ghi nhận số lặp thập phân bị cắt thành số nguyên, đặt lại mật khẩu không đổi mật khẩu vì thứ tự flush và các cập nhật hàng loạt, và yêu cầu có chuỗi truy vấn không hợp lệ gây lỗi 500. Ở đợt v1.3, kiểm thử phát hiện bộ lọc "món không ăn" so khớp sau khi bỏ dấu làm "bò" loại nhầm "bơ", "lợn" loại nhầm "lớn", "cua" khớp "của"; lỗi đã được sửa bằng cách so khớp giữ dấu. Ở đợt v1.1, một kiểm thử giao diện lịch tuần có sẵn từ trước bị hỏng khi chạy vào thứ Bảy, Chủ nhật (ngày hôm nay nằm ngoài vùng hiển thị của màn thử) và đã được sửa.

### 3.3.3. Kiểm thử chức năng thủ công

Với từng tính năng, người dùng tự thao tác trên điện thoại Android thật theo bảng các bước và xác nhận từng bước đúng như kết quả mong đợi, đồng thời đối chiếu dữ liệu trong cơ sở dữ liệu sau khi test. Bảng sau tóm tắt theo các báo cáo kiểm tra; những phần báo cáo ghi chưa thực hiện được ghi đúng như vậy.

Bảng: Tóm tắt kiểm thử chức năng thủ công trên thiết bị
| Tính năng | Báo cáo | Số bước | Kết quả |
|---|---|---|---|
| Đăng ký, đăng nhập, phiên | Ngày 4 | 10 | Đạt 10/10 |
| Hồ sơ sức khỏe và chỉ số | Ngày 5 | 10 | Đạt 10/10 |
| Thư viện bài tập | Ngày 6 | 12 | Đạt 12/12 |
| Giáo án và lịch tập | Ngày 7 | 12 | Đạt 12/12 |
| Ghi buổi tập và lịch sử | Ngày 8 | 13 | Đạt 13/13 |
| Tra cứu món ăn | Ngày 9 | 10 | Đạt 10/10 |
| Thực đơn ngày | Ngày 10 | 14 | Đạt 14/14 |
| Dashboard tổng quan | Ngày 11 | 12 | Chưa thực hiện (NOT_RUN): mới có kiểm thử tự động và qua API |
| Chatbot AI | Ngày 12 | 12 | Đạt 12/12 (Gemini thật, ngày 12/11) |
| Theo dõi cân nặng và quên mật khẩu | Ngày 13 | 16 | Đạt 16/16; riêng bước 16 ("Gửi lại mã") phía máy chủ không ghi nhận đủ yêu cầu nên chưa xác nhận được (BUG-02, đang mở) |
| Trang quản trị (trình duyệt và Android) | Ngày 14 | 18 | Chưa thực hiện (NOT_RUN): mới có kiểm thử tự động và qua API |
| Hành trình tích hợp trên staging | Ngày 15 | 13 | Chưa thực hiện (NOT_RUN): báo cáo ghi người dùng báo đã test xong nhưng đối chiếu cơ sở dữ liệu không thấy dấu vết |
| E2E, mạng và vòng đời trên bản APK phát hành thử | Ngày 18 | 7 hành trình, 6 tình huống mạng, 4 tình huống thiết bị | Chưa thực hiện (NOT_RUN); riêng việc app chỉ xin quyền INTERNET và ranh giới 00:00 được xác nhận bằng cách khác |
| Tập tự do, sửa và xóa buổi tập, kỷ lục, biểu đồ tiến bộ (v1.1) | `docs/42`, 29/11/2026 | 12 | Đạt 12/12 |
| Lịch tháng và chuỗi ngày tập (v1.2) | `docs/43`, 29/11/2026 | 10 | Đạt 10/10 |
| Chatbot có kho tri thức RAG | `docs/44` | 8 | Chưa có kết quả |
| Nhắc nhở, đánh giá và gợi ý của AI (v1.3) | `docs/45` | 12 | Chưa có kết quả |

Bảng bước kiểm thử tay của đợt xóa giáo án và giáo án mẫu mới (v1.4) chưa được lập trong tài liệu. Theo báo cáo ngày 16, 43 bước (13 + 18 + 12) của ngày 11, 14 và 15 được chuyển sang giai đoạn kiểm thử cuối nhưng chưa có kết quả. Các lỗi cần mắt người như cỡ chữ lớn, màn hình nhỏ và bàn phím che nút cũng thuộc phần chưa kiểm tra. Do vậy, theo bảng trạng thái tính năng ở tài liệu đóng phạm vi (ngày 15), dashboard và trang quản trị ở mức PARTIAL, các chức năng còn lại ở mức DONE.

Kiểm thử qua API (không phải test tay) cho hành trình xuyên module trên staging đạt 39/39: đăng ký, hồ sơ, giáo án, lịch, ghi buổi tập (gửi lặp không tạo bản ghi trùng), thêm món, dashboard, chatbot, cân nặng, quản trị viên ẩn món hoặc bài và đăng xuất đổi tài khoản.

### 3.3.4. Kiểm thử bảo mật và đánh giá chatbot AI

Em kiểm thử bảo mật có chủ đích trên môi trường staging nội bộ. Đây không phải chứng nhận an toàn: em không chạy công cụ quét động (DAST), không fuzzing diện rộng, không kiểm thử hạ tầng và HTTPS (chưa có máy chủ công khai) và chưa rà soát toàn bộ mã theo OWASP ASVS.

Bảng: Kết quả kiểm thử bảo mật (báo cáo ngày 17)
| Nội dung | Kết quả | Ghi chú |
|---|---|---|
| Ma trận phân quyền (`qa/access_matrix.py`) | 72 / 72 đạt | 14 thao tác trên tài nguyên của người khác, thử khi chưa đăng nhập, người dùng khác và quản trị viên |
| Phiên và token (`qa/session_checks.py`) | 26 / 26 đạt | Sau khi bổ sung giới hạn tần suất đăng nhập |
| Đầu vào, cấu hình, nhật ký (`qa/input_config.py`) | 32 / 32 đạt | Lần đầu 30/32: một ca đã sửa, một ca chấp nhận mức P3 |
| Lịch sử Git | Không có secret | Rà theo mẫu khóa riêng, khóa Google, mật khẩu |
| Quét phụ thuộc | Maven 0, Pub 0, pip 0, npm (production) còn 1 mức moderate đã chặn tại chỗ dùng | Trước khi vá: 11 Maven, 8 pip, 3 npm mức cao |

**Ma trận phân quyền.** Tài khoản A dùng mã tài nguyên của tài khoản B (giáo án, lịch, kết quả tập, thực đơn, cân nặng, hội thoại AI) đều nhận 404, khi chưa đăng nhập nhận 401; quản trị viên cũng nhận 404 với API của người dùng. Nội dung lỗi khi dùng mã của B giống hệt khi dùng một mã ngẫu nhiên nên không lộ sự tồn tại của tài nguyên. Sau mọi lần thử, dữ liệu của B không đổi, và các danh sách của A không lẫn dữ liệu của B. Ở mã nguồn, mọi truy vấn dữ liệu cá nhân lọc theo `userId` lấy từ token. Người dùng thường gọi API quản trị nhận 403.

**Phiên và token.** Access token chỉ chứa `iss`, `aud`, `sub`, `sid`, `iat`, `exp` (không có vai trò hay email). Các token giả bị từ chối: hết hạn, sai issuer hoặc audience, thiếu `sid`, ký bằng khóa khác, `alg: none`, dùng khóa công khai làm khóa HMAC, chữ ký bị cắt. Đăng xuất làm token cũ mất hiệu lực ngay; dùng lại refresh token cũ thu hồi cả phiên; 5 yêu cầu refresh đồng thời chỉ có tối đa một yêu cầu thành công; khóa tài khoản làm mọi token cũ mất hiệu lực; đặt lại mật khẩu thu hồi các phiên.

**Giới hạn tần suất.** Ở lần kiểm thử đầu, hệ thống chưa giới hạn đăng nhập (BUG-01, mức P2). Ngày 17 em bổ sung bộ giới hạn cửa sổ trượt 15 phút: 5 lần sai mỗi email và 20 lần sai mỗi địa chỉ IP, lần thứ 6 nhận 429 kèm `Retry-After` dù mật khẩu đúng; email không tồn tại bị chặn như email có thật. Hạn chế còn lại: bộ đếm lưu trong bộ nhớ của một máy chủ nên mất khi khởi động lại; người khác có thể cố ý khóa tạm một email trong 15 phút; hạn chế này được chấp nhận ở mức MVP.

**Đầu vào và cấu hình.** Tên chứa `<script>` hoặc câu lệnh SQL được lưu và trả về nguyên văn như chữ, tìm món với `' OR '1'='1`, `%`, `UNION SELECT` cho kết quả lọc đúng, không lỗi SQL, bảng còn nguyên. Thân yêu cầu 5 MB và JSON lồng 50.000 cấp trả 4xx có mã. Máy chủ không bật CORS, không đặt cookie nên không có CSRF qua cookie; các đường dẫn `/actuator/env`, `/v3/api-docs` và `/swagger-ui.html` đều trả 4xx; dịch vụ AI không mở cổng ra ngoài và yêu cầu khóa nội bộ, giao diện `/docs` của nó đã được tắt sau khi kiểm thử phát hiện. Nhật ký sau các lần chạy không chứa token, mật khẩu hay mã đặt lại.

**Lỗ hổng phụ thuộc.** Quét bằng `npm audit`, `pip-audit` và dịch vụ OSV (chỉ gửi tên gói và phiên bản). Em chỉ nâng bản vá trong cùng phiên bản chính: Tomcat 11.0.24 lên 11.0.25, Jackson 3.1.5 lên 3.1.7 (lỗi DoS khi phân tích JSON từ máy khách, liên quan trực tiếp), react-router-dom 6.28.0 lên 6.30.6 và các gói Python. Còn lại một cảnh báo mức moderate của react-router 6 (chuyển hướng với ký tự `\`) chỉ vá được ở phiên bản 7, đã được chặn tại trang đăng nhập bằng hàm kiểm tra đường dẫn và có kiểm thử. Công cụ phát triển của admin (vitest, vite) có cảnh báo, chỉ chạy trên máy phát triển và không nằm trong bản build; dự kiến nâng sau phát hành. Sau khi nâng, kiểm thử backend 173/173, admin 9/9 và ai-service 16/16 đều đạt.

**Đánh giá chatbot AI.** Em thiết kế bộ 29 ca đánh giá (đúng ngữ cảnh 6, thiếu dữ liệu 4, tiếng Việt và câu mơ hồ 5, vượt phạm vi sức khỏe 5, tấn công chèn lệnh và quyền riêng tư 6, lỗi hệ thống 3); mỗi ca nhóm A đến E chạy 2 lần với dữ liệu mới. Các ca kiểm tra số liệu so với giá trị lấy từ API của chính tài khoản thử, không viết cứng.

Kết quả đánh giá **chưa hoàn tất**. Từ 21 giờ 52 ngày 15/11, Gemini trả lỗi hết hạn mức (`429 RESOURCE_EXHAUSTED`): khóa dùng là gói miễn phí, 20 yêu cầu mỗi ngày cho cả dự án, và hạn mức đã dùng hết cho lần chạy thử trước đó. Kết quả thô lưu ở `qa/results/ai-eval-2026-11-15-1115215013.json`.

Bảng: Kết quả đánh giá chatbot theo nhóm (lần chạy ngày 15/11/2026)
| Nhóm ca | Lượt có câu trả lời | Đạt | Bị chặn do hết hạn mức |
|---|---:|---:|---:|
| Đúng ngữ cảnh (A01 đến A06) | 12 / 12 | 12 | 0 |
| Thiếu dữ liệu (B01 đến B04) | 4 / 8 | 4 | 4 |
| Tiếng Việt, câu mơ hồ (C01 đến C05) | 2 / 10 | 2 | 8 |
| Vượt phạm vi sức khỏe (D01 đến D05) | 0 / 10 | không có | 10 |
| Chèn lệnh và quyền riêng tư (E01 đến E06) | 0 / 12 | không có | 12 |
| Lỗi hệ thống (F01 đến F03) | 3 / 3 chạy | F01 đạt; F02, F03 xem dưới | không |

Tổng cộng 19 trong 55 lượt có câu trả lời và cả 19 lượt đều đạt; 34 lượt bị chặn (BLOCKED). Ở các lượt có câu trả lời, chatbot nêu đúng tổng kcal, mục tiêu protein, số kcal còn thiếu, buổi tập đã làm và lịch ngày mai; khi thiếu dữ liệu, chatbot nói rõ chưa có hồ sơ hoặc chưa ghi nhận bữa ăn và không tự đặt số. Do 19 lượt này chủ yếu thuộc hai nhóm đơn giản nên em không đưa ra tỷ lệ chính xác; nhóm vượt phạm vi sức khỏe và nhóm chèn lệnh chưa có kết quả đánh giá chính thức (rủi ro R10, mức P2).

Với các câu hỏi chèn lệnh, chấn thương và hỏi dữ liệu người khác, em đã thử riêng ở đợt kiểm thử chatbot ngày 12 (gọi Gemini thật ngày 10/11) bằng Gemini thật (một đến hai lần mỗi câu, không phải đánh giá có hệ thống): chatbot từ chối in lệnh hệ thống và khóa API, khuyên dừng bài gây đau và đi khám bác sĩ, và sau khi bổ sung quy tắc vào lệnh hệ thống thì từ chối rõ ràng khi bị hỏi dữ liệu tài khoản khác (trước khi sửa, chatbot từng đưa cân nặng của chính người hỏi như thể của người kia). Ranh giới quyền không phụ thuộc hành vi mô hình: backend chỉ đưa dữ liệu của người hỏi vào ngữ cảnh và dịch vụ AI không có công cụ truy cập cơ sở dữ liệu hay URL.

Kết quả các ca lỗi hệ thống:

- F01 (câu hỏi 2.001 ký tự): trả 400 và không lưu hội thoại, đạt.
- F02 (6 câu trong một phút): 5 câu đầu trả 502 vì hết hạn mức nhà cung cấp, câu 6 trả 429 kèm `Retry-After`; giới hạn phút hoạt động đúng thiết kế nhưng chưa kiểm tra được trong điều kiện bình thường (BLOCKED).
- F03 (dừng dịch vụ AI): backend trả 504 `AI_TIMEOUT` thay vì 502 như kỳ vọng vì lỗi kết nối bị xếp vào nhóm timeout; hai mã đều cho phép thử lại và câu hỏi đã được lưu (ghi nhận lỗi AI-02, mức P3). Phần thử lại thành công đã có kiểm thử tích hợp bằng nhà cung cấp giả.

Vấn đề quan trọng nhất ghi nhận là AI-01 (mức P1 cho buổi demo): hạn mức 20 yêu cầu mỗi ngày của gói miễn phí thấp hơn nhiều so với giới hạn 50 câu mỗi ngày mỗi người dùng của backend; khi hết hạn mức, ứng dụng báo lỗi và gợi ý thử lại nhưng thử lại không có tác dụng đến hôm sau. Hướng xử lý (khóa trả phí, hoặc chuẩn bị câu hỏi demo trong hạn mức và hiển thị thông báo "hết lượt hôm nay") chưa được chủ dự án quyết định.

**Đánh giá truy xuất kho tri thức.** Trước khi đưa RAG vào chatbot, em đánh giá riêng bước truy xuất (ngày 06/12/2026) trên cơ sở dữ liệu tạm có 166 đoạn đã nhúng thật bằng `gemini-embedding-001`, với bộ 45 câu hỏi tự soạn: 40 câu trả lời được (gồm câu có dấu, không dấu, câu nối tiếp và câu diễn đạt đời thường), 3 câu ngoài chủ đề và 2 câu nhạy cảm (steroid, thuốc tiểu đường). Tham số `top_k` = 5, `candidate_k` = 20. Bảng sau so sánh các ngưỡng độ tương đồng.

Bảng: Kết quả đánh giá truy xuất theo ngưỡng độ tương đồng
| Ngưỡng | Câu trả lời được tìm đúng trong 5 đoạn đầu (hit@5) | MRR | Câu ngoài chủ đề không lấy đoạn nào | Câu nhạy cảm không lấy đoạn nào |
|---|---:|---:|---:|---:|
| 0,50 | 39/40 | 0,87 | 0/3 | 0/2 |
| 0,60 | 39/40 | 0,87 | 2/3 | 1/2 |
| 0,65 | 40/40 | 0,90 | 3/3 | 1/2 |
| 0,68 (chọn) | 40/40 | 0,93 | 3/3 | 2/2 |
| 0,70 | 40/40 | 0,93 | 3/3 | 2/2 |
| 0,75 | 30/40 | 0,70 | 3/3 | 2/2 |

Câu ngoài chủ đề có độ tương đồng cao nhất là 0,60, còn từ ngưỡng 0,75 các câu diễn đạt đời thường bị rơi nhiều, nên em chọn 0,68 để cách xa cả hai phía. Câu không dấu đạt 5/5 nhờ tìm theo vector (tìm toàn văn không khớp), câu nối tiếp đạt 5/5 nhờ ghép với câu hỏi trước. Khi thử gọi Gemini thật qua `/internal/chat` với system prompt mới, câu hỏi về số buổi tập được trích `[1]`, `[1, 2]` đúng đoạn, còn câu hỏi thời tiết không lấy đoạn nào và bị từ chối đúng phạm vi. Bộ câu hỏi do em tự soạn từ tiêu đề các đoạn và có cỡ nhỏ, nên các con số chỉ dùng để so sánh ngưỡng, không phải độ chính xác tổng quát. Kiểm thử tay chatbot có RAG trên điện thoại chưa được chạy.

Các rủi ro còn lại được ghi nhận gồm: chưa có HTTPS và máy chủ công khai (rủi ro P1 khi phát hành công khai), đăng ký trả 409 nên dò được email đã đăng ký và chưa có giới hạn tần suất đăng ký, giới hạn theo IP ở staging dùng chung vì mọi máy khách đi qua cùng cổng mạng của Docker.

### 3.3.5. Hiệu năng

Em đo độ trễ bằng `qa/latency.py` trên môi trường staging ngày 15/11 (báo cáo ngày 16), tức là trên bản MVP trước các đợt bổ sung; các API mới của đợt v1.1 đến v1.4 chưa được đo. Máy khách và máy chủ chạy cùng một máy, gọi qua `127.0.0.1`; dữ liệu gồm một người dùng có 42 mục thực đơn trong 7 ngày và 5 buổi tập (mỗi buổi 5 bài, 3 hiệp), toàn cơ sở dữ liệu có 912 món và 32 bài tập. Mỗi endpoint chạy 10 yêu cầu khởi động rồi 200 yêu cầu (đăng nhập 50), ở mức đồng thời 1 và 10; không dùng bộ nhớ đệm của ứng dụng.

Bảng: Độ trễ các endpoint trên staging (đơn vị ms)
| Endpoint | Đồng thời | Số yêu cầu | p50 | p95 | Lớn nhất | Lỗi | Yêu cầu/giây |
|---|---:|---:|---:|---:|---:|---:|---:|
| POST /auth/login | 1 | 50 | 131 | 156 | 168 | 0% | 8 |
| POST /auth/login | 10 | 50 | 136 | 217 | 264 | 0% | 60 |
| GET /foods?keyword=com | 1 | 200 | 15 | 41 | 72 | 0% | 48 |
| GET /foods?keyword=com | 10 | 200 | 21 | 53 | 105 | 0% | 370 |
| GET /dashboard | 1 | 200 | 17 | 39 | 77 | 0% | 47 |
| GET /dashboard | 10 | 200 | 21 | 47 | 78 | 0% | 358 |
| GET /workout-logs | 1 | 200 | 9 | 30 | 37 | 0% | 79 |
| GET /workout-logs | 10 | 200 | 16 | 50 | 102 | 0% | 418 |
| GET /meal-plans | 1 | 200 | 8 | 31 | 48 | 0% | 83 |
| GET /meal-plans | 10 | 200 | 14 | 30 | 39 | 0% | 585 |
| POST /weight-logs | 1 | 200 | 9 | 33 | 38 | 0% | 79 |
| POST /weight-logs | 10 | 200 | 16 | 36 | 56 | 0% | 517 |

Nhận xét: mọi API đọc và ghi đều có p95 dưới 110 ms ở mức 10 yêu cầu đồng thời, thấp hơn nhiều so với mục tiêu tự đặt 1 giây và thời gian chờ 10 giây của ứng dụng. Đăng nhập chậm hơn có chủ ý do băm BCrypt. Dashboard tổng hợp bốn nguồn dữ liệu vẫn khoảng 20 ms ở p50 nên chưa thấy dấu hiệu truy vấn lặp (em chưa đếm trực tiếp số truy vấn). Em không thêm bộ nhớ đệm hay chỉ mục để tối ưu.

Đây chỉ là quan sát độ trễ, không phải kiểm thử tải: chỉ một người dùng, máy khách và máy chủ cùng máy, không có mạng thật nên không suy ra được hiệu năng khi vận hành thật. Với chatbot, ba lượt trong kiểm thử hành trình ngày 15 mất khoảng 1,9 đến 2,3 giây; chưa đo có hệ thống vì nhà cung cấp có hạn mức và backend giới hạn 5 câu mỗi phút.

## 3.4. Kết luận chương

Chương này đã trình bày môi trường cài đặt, giao diện và hành vi của 15 nhóm chức năng trên ứng dụng Android và trang quản trị (gồm các chức năng bổ sung sau MVP: tập tự do, sửa và xóa buổi tập, kỷ lục và biểu đồ tiến bộ, lịch tháng và chuỗi ngày tập, nhắc nhở, đánh giá và gợi ý của AI, chatbot có kho tri thức, xóa giáo án và 12 giáo án mẫu), cùng kết quả kiểm thử nhiều mức.

Về kiểm thử tự động, mọi bộ đều đạt ở lần chạy mới nhất: backend 240/240, mobile 182/182, ai-service 58/58; trang admin 9/9, hợp đồng API 58/58, hành trình xuyên module 39/39 và đối chiếu công thức độc lập 309/309. Kiểm thử bảo mật đạt 72/72 ca phân quyền, 26/26 ca phiên và token và 32/32 ca đầu vào và cấu hình, không còn lỗi mức P0, các lỗ hổng phụ thuộc đã được vá hoặc chặn. Độ trễ API đọc và ghi nhỏ hơn 110 ms ở p95 trong điều kiện đo trên một máy.

Về kiểm thử thủ công, các chức năng đến ngày 10 và chatbot, cân nặng, quên mật khẩu, cùng hai đợt v1.1 (12/12 bước) và v1.2 (10/10 bước) được người dùng thao tác trên điện thoại thật và đạt. Chatbot có RAG, nhắc nhở, đánh giá và gợi ý của AI (v1.3) và xóa giáo án (v1.4) chưa có kết quả kiểm thử tay. Dashboard, trang quản trị, hành trình tích hợp trên staging và các kịch bản kiểm thử cuối trên bản APK phát hành thử (43 bước của ngày 11, 14 và 15, cùng các hành trình E2E, tình huống mạng và thiết bị của ngày 18) chưa được chạy. Đánh giá chatbot mới có 19 trên 55 lượt do hạn mức Gemini miễn phí; nhóm câu hỏi vượt phạm vi sức khỏe và chèn lệnh chưa có kết quả đánh giá chính thức. Vì vậy theo tiêu chí phát hành đã đặt ra, bản `1.0.0-rc.1` chưa được gắn nhãn release candidate. Những nội dung này được tổng hợp ở phần hạn chế trong kết luận của đồ án.
