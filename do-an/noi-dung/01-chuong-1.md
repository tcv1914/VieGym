# CHƯƠNG I: GIỚI THIỆU ĐỀ TÀI VÀ LỰA CHỌN CÔNG NGHỆ

## 1.1. Giới thiệu đề tài

### 1.1.1. Lý do chọn đề tài

Cùng với tốc độ đô thị hóa và sự phổ biến của điện thoại thông minh, ngày càng nhiều người Việt Nam quan tâm đến việc rèn luyện thể chất và kiểm soát chế độ ăn. Mục tiêu của họ khá đa dạng: giảm mỡ, tăng cơ, duy trì cân nặng hoặc đơn giản là sống khỏe hơn. Dù mục tiêu nào, hiệu quả luyện tập phụ thuộc đồng thời vào ba yếu tố: một chương trình tập hợp lý, một chế độ dinh dưỡng phù hợp với nhu cầu năng lượng của cơ thể, và sự theo dõi đều đặn để điều chỉnh khi cần.

Trên thị trường đã có nhiều ứng dụng hỗ trợ từng mảng riêng lẻ. Các ứng dụng như MyFitnessPal hay Cronometer tập trung vào ghi nhật ký ăn uống và tính calo; Google Fit hay các ứng dụng đi kèm thiết bị đeo thông minh tập trung vào số bước chân, nhịp tim và hoạt động hằng ngày; các ứng dụng tập luyện như Nike Training Club hay Fitbod cung cấp thư viện bài tập và giáo án. Đây đều là những sản phẩm hoàn thiện, nhưng khi áp dụng cho người dùng Việt Nam, em nhận thấy một số hạn chế sau:

- **Dữ liệu món ăn chưa phù hợp.** Cơ sở dữ liệu món ăn của các ứng dụng quốc tế chủ yếu là thực phẩm đóng gói và món ăn phương Tây. Các món quen thuộc của người Việt như phở, bún, cơm tấm, canh chua thường thiếu, hoặc do người dùng tự đóng góp nên số liệu không nhất quán. Người dùng khó biết một bát phở hay một đĩa cơm sườn chứa bao nhiêu calo và macro.
- **Ngôn ngữ và ngữ cảnh sử dụng.** Giao diện, tên bài tập, tên món ăn và đặc biệt là lời tư vấn thường bằng tiếng Anh, gây khó khăn cho người dùng không quen thuật ngữ chuyên ngành.
- **Thiếu sự gắn kết giữa tập luyện, dinh dưỡng và tư vấn.** Mỗi ứng dụng giải quyết một việc, dữ liệu nằm rải rác. Người dùng không có nơi nào để vừa xem mình đã ăn bao nhiêu so với mục tiêu, vừa xem tuần này đã tập mấy buổi, vừa hỏi một câu như "hôm nay em nên ăn thêm gì sau buổi tập" và nhận câu trả lời dựa trên chính dữ liệu của mình.
- **Chatbot tổng quát không biết dữ liệu cá nhân.** Các trợ lý AI đa dụng có thể trả lời tốt các câu hỏi chung về thể hình, nhưng không biết hồ sơ, mục tiêu calo, thực đơn hôm nay hay lịch tập của người hỏi, nên lời khuyên thiếu cá nhân hóa.

Đề tài VieGym ra đời để giải quyết những hạn chế trên theo hướng tích hợp: một ứng dụng Android bằng tiếng Việt, có dữ liệu món ăn Việt Nam, kết nối hồ sơ sức khỏe, lịch tập, nhật ký tập, thực đơn và một trợ lý AI sử dụng các dữ liệu đó làm ngữ cảnh khi trả lời. Về mặt học thuật, đề tài cho phép em thực hành toàn bộ quy trình xây dựng một hệ thống nhiều thành phần: phân tích thiết kế, xây dựng ứng dụng di động, xây dựng API có xác thực, thiết kế cơ sở dữ liệu quan hệ, tích hợp dịch vụ AI và kiểm thử.

### 1.1.2. Mục tiêu xây dựng ứng dụng

Mục tiêu tổng quát của đề tài là xây dựng ứng dụng Android hỗ trợ luyện tập và dinh dưỡng cho người Việt, tích hợp chatbot AI hoạt động theo ngữ cảnh của người dùng. Mục tiêu cụ thể được chia theo ba nhóm như sau.

#### a. Đối với người dùng

- Đăng ký, đăng nhập, đăng xuất và đặt lại mật khẩu khi quên.
- Lập hồ sơ sức khỏe (giới tính, tuổi, chiều cao, cân nặng, mức vận động, mục tiêu) và nhận các chỉ số BMI, BMR, TDEE cùng mục tiêu calo và macro hằng ngày.
- Tra cứu thư viện bài tập, tạo giáo án (từ mẫu hoặc tự soạn), xóa giáo án không dùng nữa, lập lịch tập theo tuần và xem lịch tập theo tháng.
- Ghi nhận buổi tập theo từng hiệp (số lần lặp, mức tạ), kể cả buổi tập tự do không gắn lịch; sửa hoặc xóa buổi đã ghi và xem lại lịch sử.
- Theo dõi tiến bộ: kỷ lục cá nhân (PR) của từng bài, biểu đồ tiến bộ theo bài và chuỗi ngày tập liên tiếp.
- Tìm kiếm món ăn Việt Nam, lập thực đơn theo ngày và xem tổng dinh dưỡng so với mục tiêu.
- Theo dõi cân nặng theo ngày và xem biểu đồ đơn giản.
- Xem dashboard tổng hợp tình hình sức khỏe, ăn uống và luyện tập.
- Trò chuyện với trợ lý AI bằng tiếng Việt, hội thoại được lưu để xem lại.
- Nhận nhắc nhở, đánh giá quá trình tập luyện và ăn uống, cùng bản nháp giáo án hoặc thực đơn do AI gợi ý; người dùng tự quyết định có lưu hay áp dụng hay không.

#### b. Đối với quản trị viên

- Quản lý danh mục bài tập và danh mục món ăn (xem, thêm, chỉnh sửa, bật hoặc tắt trạng thái hoạt động) thông qua trang quản trị trên trình duyệt.
- Quản lý tài khoản người dùng: xem danh sách, khóa và mở khóa tài khoản.
- Không truy cập nhật ký tập, thực đơn hay nội dung hội thoại AI của người dùng thông qua API nghiệp vụ, nhằm bảo vệ dữ liệu cá nhân.

#### c. Đối với thành phần trợ lý AI

- Trả lời bằng tiếng Việt, dựa trên ngữ cảnh do backend tổng hợp từ dữ liệu của chính người dùng đang hỏi.
- Không chẩn đoán bệnh, không kê đơn, không cam kết kết quả; khi người dùng nhắc đến đau hoặc chấn thương thì khuyên gặp chuyên gia.
- Có giới hạn tần suất sử dụng và xử lý lỗi rõ ràng (hết thời gian chờ, nhà cung cấp lỗi, phản hồi rỗng) để hệ thống không bị treo.
- Tách thành một dịch vụ riêng, không truy cập trực tiếp cơ sở dữ liệu và không có công cụ nào ngoài việc sinh văn bản, sinh dữ liệu JSON theo khuôn mẫu và tạo vector nhúng.
- Khi trả lời các câu hỏi về kiến thức tập luyện và dinh dưỡng, dựa thêm vào một kho tri thức có nguồn gốc rõ ràng (truy xuất tăng cường, RAG) và ghi nguồn tham khảo ở cuối câu trả lời.
- Không tự ghi dữ liệu nghiệp vụ: giáo án và thực đơn do AI gợi ý chỉ là bản nháp, được backend kiểm tra ràng buộc và chỉ được lưu khi người dùng xác nhận.

### 1.1.3. Phạm vi đề tài

Phạm vi đề tài được chốt trong tài liệu phạm vi MVP và được đóng băng tính năng (feature freeze) từ ngày 15 của kế hoạch thực hiện; từ thời điểm đó bản MVP chỉ sửa lỗi và hoàn thiện các cam kết đã nêu. Phạm vi của bản MVP gồm ba nhóm.

Nhóm chức năng **bắt buộc** gồm:

1. Đăng ký, đăng nhập, đăng xuất.
2. Hồ sơ sức khỏe.
3. Tính BMI, BMR, TDEE, calo và macro mục tiêu.
4. Thư viện bài tập.
5. Giáo án cơ bản và lịch tập theo tuần.
6. Ghi nhận buổi tập và xem lịch sử.
7. Tìm món ăn Việt Nam và lập thực đơn theo ngày.
8. Dashboard tổng hợp.
9. Chatbot AI tiếng Việt, sử dụng ngữ cảnh và lưu hội thoại.

Nhóm chức năng **hỗ trợ** gồm theo dõi cân nặng kèm biểu đồ đơn giản, đặt lại mật khẩu và trang quản trị (quản lý bài tập, món ăn, người dùng).

Nhóm **ngoài phạm vi** của đề tài gồm: nhận diện món ăn bằng ảnh, phân tích tư thế tập bằng camera, đồng bộ thiết bị sức khỏe, thanh toán và marketplace, huấn luyện mô hình AI riêng.

Sau khi hoàn thành phiên bản MVP, em mở lại phạm vi theo bốn đợt bổ sung, mỗi đợt có tài liệu thiết kế và kiểm thử riêng:

- Đợt v1.1: tập tự do không gắn lịch, sửa và xóa buổi tập đã ghi, kỷ lục cá nhân và biểu đồ tiến bộ theo bài.
- Đợt v1.2: lịch tập theo tháng và chuỗi ngày tập liên tiếp.
- Đợt v1.3: trợ lý AI nhắc nhở, đánh giá quá trình và gợi ý giáo án, thực đơn; cùng với đó là kho tri thức RAG cho chatbot và thư viện bài tập đầy đủ 1.327 bài.
- Đợt v1.4: xóa giáo án và bổ sung giáo án mẫu (tổng cộng 12 mẫu).

Như vậy, trong nhóm "chỉ làm nếu còn thời gian" của tài liệu phạm vi, lịch tháng, kỷ lục cá nhân và biểu đồ luyện tập đã được thực hiện; đăng nhập bằng Google vẫn chưa làm (cần khóa ứng dụng thật của nhà cung cấp) và được xem là hướng phát triển; thông báo nhắc lịch được đưa vào kế hoạch của phiên bản v2 (đợt 6) dưới dạng thông báo trong ứng dụng.

Sau các đợt v1.x, em tiếp tục xây dựng lại hệ thống theo bản đặc tả SRS v3.3 (VieGym v2) bằng cách sửa dần trên mã nguồn đang chạy được. Phạm vi của v2 gồm bảy đợt như sau:

- Đợt 1: bộ dữ liệu bài tập, thiết bị, nhóm cơ và món ăn theo quy trình ETL có kiểm soát nguồn và giấy phép; nhập vào cơ sở dữ liệu bằng trình nhập chỉ thêm mới (đã làm).
- Đợt 2: hợp đồng API thống nhất (phong bì phản hồi, mã lỗi, phân trang), hệ thống thiết kế giao diện màu xanh lá nền sáng, API và màn hình danh mục bài tập, thiết bị, món ăn (đã làm).
- Đợt 3: tài khoản và bảo mật gồm đăng ký bằng mã OTP, phiên quản trị bằng cookie kèm CSRF, nhật ký kiểm toán (đã làm).
- Đợt 4: onboarding 11 bước, hồ sơ sức khỏe theo công thức của SRS, dashboard, trang cá nhân, theo dõi cân nặng (đã làm, đã kiểm thử tay 16 bước).
- Đợt 5: giáo án và lịch tập có trạng thái bỏ lỡ, buổi tập trực tiếp có đồng hồ nghỉ, tổng kết và kỷ lục cá nhân, phân tích tiến độ và phục hồi nhóm cơ (đang hoàn thiện).
- Đợt 6: nhật ký bữa ăn theo gam hoặc khẩu phần kèm cảnh báo macro, trung tâm thông báo và nhắc lịch trong ứng dụng, đồng ý sử dụng dữ liệu cho AI (kế hoạch).
- Đợt 7: lưu trữ ảnh và video bằng MinIO do quản trị viên tải lên, kiểm thử nghiệm thu 21 bước (kế hoạch).

Hai mục được hoãn có chủ đích là đăng nhập bằng Google hoặc Facebook (cần khóa ứng dụng thật) và GraphRAG cho kho tri thức.

Về nền tảng, ứng dụng di động được xây dựng và demo trên Android. Các giới hạn đã biết của sản phẩm (ví dụ chatbot không thay thế tư vấn y tế, chưa hỗ trợ video bài tập) được nêu rõ ở phần Kết luận.

### 1.1.4. Kết quả dự kiến đạt được

Kết quả dự kiến được trình bày theo từng đối tượng sử dụng hệ thống.

#### a. Đối với người dùng chưa đăng nhập

- Xem màn hình đăng nhập và đăng ký; tạo tài khoản mới bằng email và mật khẩu; từ phiên bản v2, tài khoản chỉ được kích hoạt sau khi nhập đúng mã OTP 6 số gửi qua email.
- Đăng nhập vào hệ thống bằng tài khoản đã có.
- Yêu cầu đặt lại mật khẩu: hệ thống gửi mã OTP qua email và cho phép đặt mật khẩu mới khi mã hợp lệ (v2 dùng chung cơ chế OTP với đăng ký).
- Không truy cập được bất kỳ dữ liệu cá nhân nào.

#### b. Đối với người dùng đã đăng nhập

- Quản lý hồ sơ sức khỏe và xem các chỉ số BMI, BMR, TDEE, mục tiêu calo, macro.
- Tra cứu bài tập, xây dựng giáo án, đặt lịch tập, ghi nhận kết quả từng hiệp và xem lịch sử tập.
- Ghi buổi tập tự do, sửa hoặc xóa buổi đã ghi; xem kỷ lục cá nhân, biểu đồ tiến bộ theo bài, lịch tập theo tháng và chuỗi ngày tập.
- Xóa giáo án: giáo án chưa xếp lịch bị xóa hẳn, giáo án đã có lịch được xóa mềm để lịch sử tập không thay đổi.
- Tìm món ăn Việt Nam, thêm món vào thực đơn theo ngày, xem tổng calo và macro so với mục tiêu.

- Từ phiên bản v2: đi qua onboarding 11 bước khi dùng lần đầu; bắt đầu buổi tập trực tiếp với đồng hồ nghỉ, tạm dừng và khôi phục khi ứng dụng bị tắt; xem tổng kết buổi tập, kỷ lục cá nhân, phân tích tiến độ theo kỳ và mức phục hồi của từng nhóm cơ; chọn thiết bị đang có để lọc bài tập phù hợp; đánh dấu bài tập và món ăn yêu thích.
- Kế hoạch đợt 6: nhập món theo gam hoặc khẩu phần kèm cảnh báo khi vượt mục tiêu, nhận thông báo nhắc lịch trong ứng dụng và chọn cho phép hoặc không cho phép AI dùng dữ liệu cá nhân.
- Ghi cân nặng theo ngày và xem biểu đồ biến động.
- Xem dashboard tổng hợp và trò chuyện với trợ lý AI; các cuộc hội thoại được lưu và có thể mở lại, câu trả lời về kiến thức chung có ghi nguồn tham khảo.
- Nhận nhắc nhở và đánh giá ở đầu tab Lịch tập và tab Thực đơn; nhờ AI soạn bản nháp giáo án hoặc thực đơn rồi chỉnh sửa, lưu hoặc áp dụng.
- Đăng xuất khỏi thiết bị hiện tại mà không ảnh hưởng đến phiên đăng nhập trên thiết bị khác.

#### c. Đối với quản trị viên

- Đăng nhập trang quản trị bằng tài khoản có vai trò quản trị.
- Quản lý danh mục bài tập và món ăn.
- Xem danh sách người dùng, khóa hoặc mở khóa tài khoản; tài khoản bị khóa bị chặn đăng nhập, làm mới phiên và gọi các API riêng tư.
- Từ phiên bản v2: phiên đăng nhập quản trị dùng cookie HttpOnly kèm mã CSRF, xem nhật ký kiểm toán ngay trên trang quản trị; kế hoạch đợt 7: tải ảnh và video minh họa lên kho MinIO.

## 1.2. Lựa chọn công nghệ xây dựng

### 1.2.1. Kiến trúc tổng thể và giao tiếp RESTful API

#### a. Giới thiệu API và REST

API (Application Programming Interface) là tập hợp các quy ước cho phép một phần mềm gọi chức năng hoặc truy xuất dữ liệu của phần mềm khác mà không cần biết cách nó được cài đặt bên trong. Trong các hệ thống ứng dụng di động, API cho phép ứng dụng trên điện thoại giao tiếp với máy chủ để đăng nhập, lấy và lưu dữ liệu.

REST (Representational State Transfer) là một phong cách thiết kế API dựa trên giao thức HTTP. Trong REST, mọi thứ cần thao tác được coi là một **tài nguyên** (resource) và được định danh bằng một đường dẫn URL, ví dụ danh sách món ăn hay hồ sơ sức khỏe của người dùng. Máy khách thao tác với tài nguyên thông qua các phương thức HTTP chuẩn. Máy chủ không lưu trạng thái hội thoại giữa hai yêu cầu (stateless): mỗi yêu cầu tự mang đủ thông tin để xử lý, ví dụ mã xác thực nằm trong tiêu đề `Authorization`.

Các phương thức HTTP thường dùng trong REST và vai trò của chúng được tóm tắt ở bảng sau.

Bảng: Các phương thức HTTP dùng trong RESTful API của VieGym
| Phương thức | Ý nghĩa | Ví dụ trong VieGym |
|---|---|---|
| GET | Đọc dữ liệu, không làm thay đổi trạng thái | Lấy danh sách bài tập, lấy lịch sử hội thoại |
| POST | Tạo mới tài nguyên hoặc thực hiện một hành động | Đăng nhập, gửi câu hỏi cho trợ lý AI |
| PUT | Cập nhật tài nguyên | Cập nhật hồ sơ sức khỏe, đổi trạng thái tài khoản |
| DELETE | Xóa tài nguyên | Xóa một món khỏi thực đơn |

Kết quả của mỗi yêu cầu được biểu thị bằng mã trạng thái HTTP: nhóm 2xx cho thành công (200, 201, 204), nhóm 4xx cho lỗi từ phía máy khách (400 dữ liệu không hợp lệ, 401 chưa xác thực, 403 không đủ quyền, 404 không tìm thấy, 409 xung đột, 429 vượt giới hạn tần suất) và nhóm 5xx cho lỗi phía máy chủ.

Dữ liệu trao đổi giữa các thành phần được định dạng bằng JSON (JavaScript Object Notation): một định dạng văn bản gọn, dễ đọc, gồm các cặp khóa - giá trị, được hỗ trợ sẵn trong hầu hết các ngôn ngữ lập trình. Ví dụ một thông điệp lỗi là một đối tượng JSON gồm mã lỗi và nội dung mô tả.

#### b. Kiến trúc tổng thể hệ thống VieGym

Hệ thống VieGym gồm bốn thành phần chạy độc lập và một cơ sở dữ liệu dùng chung:

- **Ứng dụng di động Flutter** (thư mục `mobile/`): giao diện chính dành cho người dùng cuối trên Android.
- **Backend Spring Boot** (thư mục `backend/`): cung cấp REST API, xử lý nghiệp vụ, xác thực, phân quyền và truy cập cơ sở dữ liệu. Đây là thành phần trung tâm.
- **Dịch vụ AI FastAPI** (thư mục `ai-service/`): nhận ngữ cảnh đã chuẩn hóa từ backend, gọi Google Gemini và trả lại câu trả lời; ngoài ra sinh dữ liệu JSON theo khuôn mẫu cho chức năng gợi ý và tạo vector nhúng cho kho tri thức.
- **Trang quản trị React** (thư mục `admin/`): ứng dụng web cho quản trị viên.
- **Cơ sở dữ liệu PostgreSQL** (cấu hình trong `infra/`): nơi lưu trữ toàn bộ dữ liệu nghiệp vụ và kho tri thức đã nhúng vector (tiện ích pgvector), do backend truy cập.

Hình dưới đây mô tả mối quan hệ giữa các thành phần.

![Hình: Kiến trúc tổng thể hệ thống VieGym](diagrams/kien-truc-tong-the.png)

Một số nguyên tắc thiết kế quan trọng của kiến trúc này như sau:

- Ứng dụng di động và trang quản trị **chỉ giao tiếp với backend** thông qua REST API và JSON. Không thành phần nào trong hai thành phần này truy cập trực tiếp cơ sở dữ liệu hay dịch vụ AI.
- Dịch vụ AI **chỉ do backend gọi**, thông qua một khóa nội bộ gửi trong tiêu đề `X-Internal-Key`, và chạy trong mạng nội bộ. Dịch vụ này không truy cập cơ sở dữ liệu; mọi dữ liệu người dùng mà mô hình được biết đều do backend chọn lọc và gửi sang.
- Quyền truy cập dữ liệu được kiểm tra tại backend trước khi gọi dịch vụ AI, nên người dùng không thể dùng chatbot để đọc dữ liệu của người khác.
- Backend gửi email (mã OTP đăng ký và đặt lại mật khẩu) qua giao thức SMTP; trong môi trường phát triển, email được chuyển tới công cụ Mailpit thay vì gửi ra Internet.

- Từ phiên bản v2, mọi phản hồi JSON của backend theo một hợp đồng thống nhất gồm phong bì kết quả, mã lỗi có cấu trúc, mã tương quan (X-Correlation-Id) và phân trang chuẩn; phiên quản trị trên web dùng cookie thay vì lưu token trong trình duyệt.
- Kế hoạch đợt 7: bổ sung kho đối tượng MinIO để lưu ảnh và video; backend cấp đường dẫn ký sẵn (presigned URL) có thời hạn để ứng dụng tải nội dung, quản trị viên tải lên qua trang quản trị. Hình kiến trúc tổng thể ở dưới đây vẽ theo v1 và chưa có thành phần này.

### 1.2.2. Công nghệ phía client: Flutter và Riverpod

#### a. Giới thiệu

Flutter là bộ công cụ phát triển giao diện (UI toolkit) mã nguồn mở do Google phát triển, dùng ngôn ngữ lập trình Dart, cho phép xây dựng ứng dụng cho Android, iOS, web và máy tính từ một mã nguồn chung. Khác với nhiều framework dùng thành phần giao diện gốc của hệ điều hành, Flutter tự vẽ toàn bộ giao diện bằng engine đồ họa của riêng mình, nhờ đó giao diện nhất quán giữa các thiết bị. Dự án VieGym dùng Dart phiên bản 3.13 trở lên (ràng buộc `sdk: ^3.13.5` trong `mobile/pubspec.yaml`).

Riverpod là thư viện quản lý trạng thái (state management) cho Flutter, do tác giả của thư viện Provider phát triển. Riverpod cho phép khai báo trạng thái dưới dạng các **provider** có thể đọc, theo dõi và kết hợp với nhau, không phụ thuộc vào cây widget. Dự án dùng gói `flutter_riverpod` phiên bản 3.4.3.

#### b. Ưu điểm

- **Một mã nguồn, hiệu năng gần với ứng dụng gốc.** Dart được biên dịch trước (AOT) ra mã máy khi build bản release, giao diện được vẽ trực tiếp nên hoạt động mượt.
- **Phát triển nhanh nhờ Hot Reload.** Lập trình viên thấy thay đổi giao diện gần như tức thì mà không phải khởi động lại ứng dụng, phù hợp với việc tinh chỉnh giao diện nhiều lần.
- **Hệ thống widget phong phú.** Giao diện được xây dựng bằng cách lồng ghép các widget; bộ widget Material có sẵn đủ cho các màn hình dạng danh sách, biểu mẫu, thanh điều hướng.
- **Dart có kiểu tĩnh và an toàn null.** Nhiều lỗi được phát hiện ngay khi biên dịch, hữu ích khi làm việc với dữ liệu JSON từ API.
- **Riverpod giúp tách logic khỏi giao diện.** Trạng thái và logic nằm trong provider, dễ kiểm thử mà không cần dựng giao diện; provider có thể tự hủy khi không còn được dùng (`autoDispose`), giúp tránh rò rỉ bộ nhớ và dữ liệu cũ khi đổi tài khoản.

#### c. Các thành phần chính dùng trong dự án

Mã nguồn ứng dụng nằm trong `mobile/lib/`, chia thành thư mục `app/` (khởi tạo ứng dụng, khung điều hướng), `core/` (cấu hình, định dạng, lớp gọi mạng, thành phần giao diện dùng chung) và `features/` (mỗi chức năng một thư mục như `auth`, `health`, `exercise`, `workout`, `nutrition`, `weight`, `dashboard`, `ai`). Trong mỗi chức năng, mã được chia thành các lớp dữ liệu (`data`), xử lý trạng thái (`application`) và giao diện (`presentation`), ví dụ thư mục `features/ai/` có `ai_api.dart`, `chat_controller.dart` và `chat_page.dart`.

Các thành phần chính gồm:

- **Widget.** Mọi thành phần giao diện đều là widget. Các màn hình đọc trạng thái từ Riverpod thông qua các widget dạng `ConsumerWidget` hoặc `ConsumerStatefulWidget` để tự dựng lại khi trạng thái thay đổi.
- **Provider của Riverpod.** Dự án dùng `NotifierProvider` cho trạng thái có hành vi (ví dụ trạng thái khung chat, tab đang chọn của màn hình chính), `AsyncNotifierProvider` cho trạng thái bất đồng bộ như phiên đăng nhập (`AuthController`), và `FutureProvider` cho dữ liệu chỉ cần tải một lần như danh sách hội thoại. Kiểu `AsyncValue` giúp màn hình xử lý nhất quán ba trạng thái đang tải, có dữ liệu và lỗi.
- **Gọi HTTP.** Dự án dùng gói `http` phiên bản 1.6.0, được bọc trong lớp `ApiClient` (`core/network/api_client.dart`). Địa chỉ backend được truyền khi build thông qua tham số `--dart-define=API_BASE_URL`. Theo thiết kế xác thực, khi gặp mã 401 ứng dụng làm mới phiên một lần rồi gửi lại yêu cầu tối đa một lần, và nhiều yêu cầu cùng gặp 401 chỉ dùng chung một lần làm mới.
- **Lưu token an toàn.** Dự án dùng gói `flutter_secure_storage` phiên bản 11.2.0 để lưu refresh token; theo thiết kế xác thực, access token chỉ nằm trong bộ nhớ và không ghi xuống thiết bị.
- **Gói kiểm thử và kiểm tra mã.** `flutter_test` cho kiểm thử đơn vị và widget; `flutter_lints` để kiểm tra quy tắc viết mã.

#### d. Nhược điểm

- Kích thước ứng dụng lớn hơn ứng dụng gốc viết tối giản vì phải kèm engine của Flutter.
- Cộng đồng và hệ sinh thái gói thư viện nhỏ hơn so với phát triển gốc Android; một số tính năng sâu của hệ điều hành phải viết cầu nối riêng.
- Dart ít phổ biến hơn Java, JavaScript, nên cần thời gian làm quen; đồng thời Riverpod có nhiều khái niệm (các loại provider, vòng đời, `autoDispose`) khiến đường cong học tập khá dốc đối với người mới.
- Phiên bản lớn của Flutter và các gói thay đổi nhanh, đôi khi phải sửa mã khi nâng cấp.

### 1.2.3. Công nghệ phía server: Spring Boot và Spring Security

#### a. Giới thiệu

Spring Boot là framework dựa trên Spring Framework cho ngôn ngữ Java, giúp xây dựng ứng dụng máy chủ nhanh nhờ cơ chế tự cấu hình (auto-configuration) và các gói khởi tạo (starter). Một ứng dụng Spring Boot có thể chạy độc lập vì đã nhúng sẵn máy chủ web (Tomcat). Dự án VieGym dùng Spring Boot phiên bản 4.1.1 và Java 21, quản lý bằng Maven. Máy chủ Tomcat nhúng được nâng lên 11.0.25 và thư viện xử lý JSON Jackson lên 3.1.7 để khắc phục các lỗ hổng đã biết của phiên bản mặc định (cấu hình trong `backend/pom.xml`).

#### b. Cấu trúc phân tầng Controller - Service - Repository

Mã nguồn backend trong `backend/src/main/java/com/viegym/backend/` được chia theo từng nghiệp vụ (`auth`, `health`, `exercise`, `workout`, `food`, `meal`, `weight`, `dashboard`, `ai`, `admin`, `user`, `system`, `common`). Bên trong mỗi nghiệp vụ, mã được tổ chức thành các tầng:

- **Controller:** nhận yêu cầu HTTP, kiểm tra dữ liệu đầu vào, gọi Service và trả kết quả dạng JSON cùng mã trạng thái phù hợp. Controller không chứa quy tắc nghiệp vụ.
- **Service:** nơi chứa quy tắc nghiệp vụ, kiểm tra quyền sở hữu dữ liệu và quản lý giao dịch (transaction). Ví dụ `AuthService`, `MealPlanService`.
- **Repository:** tầng truy cập dữ liệu, làm việc với cơ sở dữ liệu thông qua các thực thể (`entity`).
- **DTO (Data Transfer Object):** các lớp trong thư mục `dto` mô tả dữ liệu vào ra của API, tách biệt với thực thể cơ sở dữ liệu để không lộ cột nội bộ như `password_hash`.

Việc phân tầng giúp mỗi lớp có một trách nhiệm rõ ràng, dễ kiểm thử từng phần và dễ thay thế khi cần. Lỗi nghiệp vụ được chuyển thành phản hồi thống nhất thông qua một bộ xử lý ngoại lệ tập trung (`GlobalExceptionHandler`).

#### c. Spring Data JPA và Bean Validation

Spring Data JPA là một lớp trừu tượng nằm trên JPA (Java Persistence API) và Hibernate, cho phép ánh xạ bảng cơ sở dữ liệu quan hệ thành các lớp Java (ORM - Object Relational Mapping). Lập trình viên khai báo giao diện Repository, Spring tự sinh phần cài đặt cho các thao tác thường dùng như thêm, sửa, xóa, tìm theo điều kiện, đồng thời hỗ trợ giao dịch bằng chú thích `@Transactional`. Ưu điểm là giảm mã lặp và giảm nguy cơ tấn công SQL injection nhờ truy vấn có tham số.

Bean Validation (gói `spring-boot-starter-validation`) cho phép khai báo ràng buộc dữ liệu bằng chú thích ngay trên DTO, ví dụ giá trị không được rỗng, độ dài tối đa, số không âm. Dữ liệu sai bị từ chối ngay ở Controller trước khi vào tầng nghiệp vụ, và ứng dụng nhận về mã lỗi 400 kèm mô tả.

#### d. Spring Security và JWT

Spring Security là framework bảo mật chuẩn của hệ sinh thái Spring, đảm nhiệm xác thực (authentication - xác định người dùng là ai) và phân quyền (authorization - người dùng được làm gì). Dự án dùng thêm mô-đun OAuth2 Resource Server để kiểm tra JWT.

JWT (JSON Web Token) là một chuỗi ký tự gồm ba phần: tiêu đề, phần thân chứa các thông tin xác nhận (claim) và chữ ký số. Máy chủ ký token bằng khóa bí mật; khi nhận lại, máy chủ kiểm tra chữ ký để biết token có hợp lệ và chưa bị sửa đổi hay không. Cách dùng JWT trong VieGym theo tài liệu thiết kế xác thực như sau:

- **Access token** là JWT ký bằng thuật toán RS256 (cặp khóa RSA 2048 bit, khóa nằm ngoài kho mã nguồn), có hạn 15 phút. Token chỉ chứa các claim như `sub` (mã người dùng), `sid` (mã phiên), `iss`, `aud`, `iat`, `exp`; không chứa email, vai trò hay dữ liệu sức khỏe. Vai trò được đọc lại từ cơ sở dữ liệu ở mỗi yêu cầu.
- **Refresh token** là chuỗi ngẫu nhiên 32 byte, có hạn 30 ngày nhưng không vượt hạn phiên. Cơ sở dữ liệu chỉ lưu giá trị băm SHA-256 của token; token gốc chỉ được trả cho ứng dụng một lần. Mỗi lần làm mới, token được xoay vòng: token cũ bị đánh dấu đã dùng và một cặp token mới được cấp trong cùng phiên. Nếu một token đã dùng bị gửi lại, hệ thống coi là có nguy cơ bị lộ và thu hồi mọi phiên của người dùng đó.
- **Kiểm tra trạng thái phiên.** Mỗi yêu cầu riêng tư, ngoài việc kiểm tra chữ ký, còn kiểm tra phiên (`sid`) trong cơ sở dữ liệu có còn hiệu lực và tài khoản có bị khóa hay không. Nhờ vậy đăng xuất và khóa tài khoản có hiệu lực ngay ở yêu cầu kế tiếp thay vì phải chờ access token hết hạn. Đổi lại, mỗi yêu cầu tốn thêm một truy vấn, mức chi phí được chấp nhận ở quy mô của đề tài.
- **Mật khẩu** được băm bằng BCrypt (thông qua `DelegatingPasswordEncoder`), không lưu dạng gốc.

Từ phiên bản v2 (đợt 3), cơ chế xác thực được mở rộng như sau:

- **Đối tượng sử dụng token (audience).** Token và phiên được gắn với một trong hai đối tượng là ứng dụng di động của người dùng (MOBILE_USER) hoặc trang quản trị web (ADMIN_WEB). Các API quản trị chỉ chấp nhận đối tượng ADMIN_WEB; tài khoản quản trị đăng nhập trên ứng dụng di động bị từ chối với mã ADMIN_WEB_ONLY và không được cấp token.
- **Phiên quản trị bằng cookie.** Trang quản trị không lưu token trong trình duyệt mà nhận cookie HttpOnly, Secure, SameSite=Strict; các thao tác thay đổi dữ liệu phải gửi kèm mã CSRF trong tiêu đề X-CSRF-Token (mẫu double-submit, backend lưu giá trị băm của mã).
- **Mã OTP.** Đăng ký và đặt lại mật khẩu dùng mã 6 số, có hạn 10 phút, chỉ được gửi lại sau 60 giây và sai tối đa 5 lần mỗi mã; cơ sở dữ liệu chỉ lưu giá trị băm BCrypt của mã. Tài khoản mới ở trạng thái chờ xác thực (PENDING) cho đến khi nhập đúng mã.
- **Nhật ký kiểm toán.** Các thao tác quản trị và sự kiện bảo mật được ghi vào bảng nhật ký kiểm toán, dữ liệu nhạy cảm được che trước khi lưu.

#### e. Flyway migration

Flyway là công cụ quản lý phiên bản cơ sở dữ liệu. Mỗi thay đổi cấu trúc hoặc dữ liệu được viết thành một tệp SQL đánh số phiên bản (ví dụ `V2__create_auth_tables.sql`) đặt trong `backend/src/main/resources/db/migration/`. Khi backend khởi động, Flyway áp dụng tuần tự các tệp chưa chạy và ghi lại lịch sử. Cách làm này bảo đảm cấu trúc cơ sở dữ liệu trên mọi máy (máy phát triển, môi trường thử nghiệm) giống nhau và có thể tái tạo từ đầu. Trong VieGym, dữ liệu mẫu như bài tập, món ăn và giáo án cũng nằm trong migration nên backend tự nạp ở lần chạy đầu tiên. Từ phiên bản v2, dữ liệu danh mục lớn (bài tập, món ăn) không đi qua Flyway nữa mà do một trình nhập riêng (profile dataset-import) nạp từ các tệp dữ liệu đã kiểm tra; trình nhập chỉ thêm bản ghi mới theo cặp nguồn và mã nguồn, không ghi đè bản ghi đã có.

#### f. Kiểm thử với JUnit và Testcontainers

Backend dùng JUnit (đi kèm các gói kiểm thử của Spring Boot) để viết kiểm thử đơn vị và kiểm thử tích hợp. Testcontainers là thư viện khởi động các container Docker thật ngay trong lúc chạy kiểm thử; dự án dùng nó để dựng một cơ sở dữ liệu PostgreSQL thật cho các bài kiểm thử tích hợp. So với cơ sở dữ liệu giả lập trong bộ nhớ, cách này cho kết quả sát với môi trường thật hơn, đặc biệt với các tính năng riêng của PostgreSQL như khóa hàng (`SELECT ... FOR UPDATE`) mà cơ chế xoay vòng refresh token sử dụng. Lệnh chạy kiểm thử là `mvnw test` và cần Docker đang chạy.

#### g. Nhược điểm

- Cấu hình và các khái niệm của Spring khá nhiều (bean, tự cấu hình, vòng đời, bảo mật), cần thời gian làm quen.
- Ứng dụng Java tiêu tốn bộ nhớ và khởi động chậm hơn so với một số giải pháp nhẹ hơn.
- Spring Security có nhiều lớp và cấu hình, cấu hình sai dễ dẫn đến lỗ hổng hoặc chặn nhầm yêu cầu, nên cần kiểm thử kỹ.
- Hibernate/JPA đôi khi sinh truy vấn không như mong muốn (ví dụ vấn đề N+1), cần theo dõi khi dữ liệu lớn.

### 1.2.4. Hệ quản trị cơ sở dữ liệu PostgreSQL

#### a. Giới thiệu

PostgreSQL là hệ quản trị cơ sở dữ liệu quan hệ - đối tượng mã nguồn mở, có lịch sử phát triển hơn ba mươi năm, nổi tiếng về độ tin cậy, tuân thủ chuẩn SQL và khả năng mở rộng. PostgreSQL hỗ trợ đầy đủ giao dịch theo tính chất ACID (nguyên tử, nhất quán, cô lập, bền vững), nhiều mức cô lập giao dịch, khóa hàng, ràng buộc toàn vẹn (khóa chính, khóa ngoại, UNIQUE, CHECK) và nhiều kiểu dữ liệu như UUID, JSON, mảng, thời gian có múi giờ. Dự án dùng PostgreSQL 17, chạy trong container Docker. Từ đợt bổ sung kho tri thức, ảnh Docker được đổi sang `pgvector/pgvector:pg17-trixie` (PostgreSQL 17 kèm tiện ích `vector`) trong `infra/compose.yaml`; em chọn bản dựng trên Debian trixie vì dùng cùng phiên bản glibc với ảnh `postgres:17` cũ, nhờ vậy giữ được volume dữ liệu cũ mà không lệch quy tắc so sánh chuỗi (collation).

#### b. Lợi ích

- **Toàn vẹn dữ liệu mạnh.** Các ràng buộc ở mức cơ sở dữ liệu giúp bảo vệ dữ liệu ngay cả khi tầng ứng dụng có lỗi. Ví dụ, độ dài tối đa của tin nhắn trong hội thoại AI được khai báo cả bằng ràng buộc CHECK ở cơ sở dữ liệu.
- **Giao dịch và khóa hàng.** Backend dùng giao dịch để lưu đồng thời nhật ký buổi tập, từng hiệp và đổi trạng thái lịch tập; dùng khóa hàng để tránh hai yêu cầu đồng thời làm vượt hạn mức hoặc dùng lại cùng một refresh token.
- **Mã nguồn mở, miễn phí, tài liệu phong phú**, chạy tốt trên Windows, Linux và container.
- **Tích hợp tốt với hệ sinh thái Java**: có trình điều khiển JDBC chính thức, được Hibernate và Flyway hỗ trợ.
- **Mở rộng bằng tiện ích (extension).** Tiện ích pgvector bổ sung kiểu dữ liệu `vector` và phép đo khoảng cách cosine, cho phép lưu vector nhúng ngay cạnh dữ liệu nghiệp vụ; tìm kiếm toàn văn (`tsvector`) có sẵn trong PostgreSQL. Nhờ vậy truy vấn lai kết hợp hai cách tìm chỉ cần một câu SQL, không phải thêm một cơ sở dữ liệu vector riêng.

#### c. Lý do chọn

Dữ liệu của VieGym có tính quan hệ rõ rệt: người dùng có phiên đăng nhập, hồ sơ, lịch tập, nhật ký tập, thực đơn, hội thoại; bài tập, món ăn được tham chiếu từ nhiều bảng. Các yêu cầu về tính nhất quán (không lưu nhật ký dở dang, không trùng yêu cầu gửi lặp) phù hợp với mô hình quan hệ và giao dịch ACID hơn các cơ sở dữ liệu phi quan hệ. Em chọn PostgreSQL vì hệ quản trị này có nhiều loại ràng buộc và kiểu dữ liệu phong phú, đồng thời được Spring Boot và Flyway hỗ trợ tốt.

### 1.2.5. Công cụ AI tích hợp trong ứng dụng: FastAPI và Google Gemini

#### a. FastAPI

FastAPI là framework web hiện đại cho ngôn ngữ Python, dùng để xây dựng API. FastAPI dựa trên thư viện Starlette (xử lý web bất đồng bộ) và Pydantic (kiểm tra dữ liệu theo kiểu khai báo bằng type hint), khi chạy cần máy chủ ASGI như Uvicorn. Nhờ hỗ trợ `async/await`, một dịch vụ FastAPI có thể chờ phản hồi từ nhà cung cấp AI mà không chặn các yêu cầu khác. Dự án dùng FastAPI 0.161.1, Uvicorn 0.54.0 và Pydantic 2.14.1 (khai báo trong `ai-service/requirements.txt`), chạy trên Python 3.13. Dịch vụ có ba endpoint nội bộ, đều yêu cầu khóa `X-Internal-Key`: `/internal/chat` (trả lời hội thoại), `/internal/embed` (tạo vector nhúng) và `/internal/generate` (sinh JSON theo khuôn mẫu).

Lý do em tách dịch vụ AI thành một thành phần riêng bằng Python thay vì gọi thẳng từ backend Spring Boot: hệ sinh thái AI của Python phong phú, SDK chính thức của nhà cung cấp mô hình có sẵn, và việc tách riêng giúp thay đổi nhà cung cấp mô hình chỉ cần sửa một tệp adapter (`providers.py`) mà backend không phải thay đổi.

#### b. Mô hình ngôn ngữ lớn và Google Gemini

Mô hình ngôn ngữ lớn (Large Language Model - LLM) là mô hình học sâu được huấn luyện trên lượng văn bản rất lớn, có khả năng sinh văn bản theo ngữ cảnh, trả lời câu hỏi và hội thoại bằng nhiều ngôn ngữ, trong đó có tiếng Việt. Đầu vào của mô hình gồm chỉ dẫn hệ thống (system prompt) mô tả vai trò và quy tắc ứng xử, lịch sử hội thoại và câu hỏi hiện tại; đầu ra là văn bản trả lời.

Gemini là họ mô hình ngôn ngữ do Google phát triển, được cung cấp qua Gemini API (Google AI Studio). Dự án dùng SDK chính thức `google-genai` phiên bản 2.31.0, cấu hình khóa API và tên mô hình bằng biến môi trường (`GEMINI_API_KEY`, `GEMINI_MODEL`). Tài liệu thiết kế khuyến nghị dùng bản mô hình có phiên bản cụ thể như `gemini-2.5-flash` thay vì bí danh "latest", vì trong lúc thử nghiệm bí danh này nhiều lần trả lỗi quá tải. Nhiệt độ sinh văn bản (`temperature`) được đặt ở mức 0,4 để câu trả lời ổn định hơn. Em chọn Gemini vì có gói miễn phí phù hợp với đồ án; tuy nhiên gói miễn phí chỉ có hạn mức khoảng 20 yêu cầu mỗi ngày, đây là một giới hạn khi chạy thử và demo.

#### c. Cách dự án ghép ngữ cảnh người dùng

Luồng xử lý một câu hỏi, ở mức tổng quan, như sau. Ứng dụng gửi câu hỏi đến backend. Backend kiểm tra quyền và giới hạn tần suất, lưu câu hỏi, rồi một lớp tổng hợp ngữ cảnh (`AiContextBuilder`) lấy dữ liệu của chính người dùng thông qua các Service nghiệp vụ hiện có: ngày và múi giờ, hồ sơ và mục tiêu dinh dưỡng, thực đơn hôm nay kèm tổng và phần còn lại, các buổi tập gần đây, lịch tập sắp tới và tối đa 10 tin nhắn trước đó. Ngữ cảnh này không chứa email, họ tên, token hay mã nội bộ. Backend gửi ngữ cảnh, system prompt và câu hỏi đến dịch vụ FastAPI, dịch vụ gọi Gemini rồi trả về câu trả lời, backend lưu lại và gửi cho ứng dụng.

Một số biện pháp an toàn đáng chú ý:

- System prompt là tệp cố định phía backend; ứng dụng không gửi được prompt hay ngữ cảnh.
- Ngữ cảnh được xem là dữ liệu: dịch vụ AI gói nó trong thẻ `<user_data>`, vô hiệu hóa chuỗi đóng thẻ nằm trong dữ liệu và dặn mô hình bỏ qua các chỉ dẫn nằm trong dữ liệu, nhằm hạn chế tấn công chèn lệnh (prompt injection) qua tên món ăn hay tên buổi tập.
- Mô hình không có công cụ nào như truy vấn SQL, đọc tệp hay truy cập URL.
- Chỉ lưu câu hỏi và câu trả lời mà người dùng nhìn thấy, không lưu ngữ cảnh hay system prompt vào cơ sở dữ liệu.

Về giới hạn tốc độ và thời gian chờ, theo cấu hình mặc định, mỗi người dùng được gọi AI tối đa 5 lần mỗi phút và tối đa 50 lượt gọi AI mỗi ngày (từ đợt v1.3, hạn mức ngày này tính chung cho câu hỏi chatbot và các lần gọi AI của chức năng đánh giá, gợi ý); vượt giới hạn backend trả mã 429 kèm thời gian chờ. Backend chờ dịch vụ AI tối đa 30 giây, trong khi dịch vụ AI tự cắt ở 25 giây để kịp trả lỗi có mã. Mỗi hội thoại chỉ có một câu đang chờ trả lời và mỗi lần gửi mang một mã yêu cầu do ứng dụng sinh ra, cho phép thử lại an toàn mà không sinh câu hỏi trùng. Phiên bản hiện tại chưa hỗ trợ truyền kết quả theo luồng (streaming), người dùng phải chờ có đủ câu trả lời.

#### d. Truy xuất tăng cường từ kho tri thức (RAG)

Mô hình ngôn ngữ chỉ biết những gì có trong dữ liệu huấn luyện và có thể "bịa" số liệu khi được hỏi kiến thức chuyên môn. Kỹ thuật truy xuất tăng cường (Retrieval-Augmented Generation - RAG) khắc phục một phần hạn chế này: trước khi gọi mô hình, hệ thống tìm trong một kho tài liệu những đoạn liên quan nhất tới câu hỏi rồi đưa các đoạn đó vào lời nhắc, yêu cầu mô hình trả lời dựa trên chúng và ghi rõ nguồn.

Ở VieGym, kho tri thức nằm trong thư mục `knowledge/` gồm các tệp Markdown công khai, không chứa dữ liệu cá nhân: khuyến nghị vận động của WHO (2020), các khuyến nghị tập kháng lực, dinh dưỡng thể thao, khuyến nghị dinh dưỡng của Việt Nam, quy tắc an toàn, đánh giá tiến độ, thuật ngữ và quy tắc tính của chính ứng dụng. Mỗi tệp có phần đầu ghi nguồn, giấy phép và trạng thái duyệt. Cách làm cụ thể như sau:

- **Nạp kho (làm ngoại tuyến):** script `ingest_kb.py` tách mỗi tệp thành các đoạn theo tiêu đề mục, gọi `ai-service` để tạo vector nhúng bằng mô hình `gemini-embedding-001` (768 chiều, chuẩn hóa độ dài 1) rồi lưu vào bảng `kb_chunks`; kết quả là 166 đoạn. Đoạn nào nội dung không đổi (so bằng giá trị băm) thì không phải nhúng lại.
- **Truy xuất (lúc hỏi):** lớp `KnowledgeRetriever` của backend nhúng câu hỏi, sau đó chạy một câu SQL lai gồm tìm theo độ tương đồng cosine trên vector và tìm toàn văn trên cột `search_tsv`, rồi gộp hai danh sách xếp hạng bằng phương pháp Reciprocal Rank Fusion (RRF, hằng số k = 60). Chỉ giữ tối đa 5 đoạn có độ tương đồng từ 0,68 trở lên. Câu hỏi ngắn kiểu nối tiếp ("còn bữa tối?") được ghép với câu hỏi trước để tìm đúng ngữ cảnh.
- **Trả lời và trích nguồn:** các đoạn được đánh số [1], [2]... và đặt trong khối `<knowledge>` trước khối dữ liệu người dùng; system prompt dặn mô hình chỉ coi đây là tài liệu tham khảo, ghi số [n] sau câu có dùng thông tin và không bịa nguồn. Backend xóa các số trích dẫn không hợp lệ, thêm mục "Nguồn tham khảo" ở cuối câu trả lời và lưu các đoạn đã gửi vào bảng `ai_message_sources` để phục vụ kiểm tra.
- **Không làm hỏng câu hỏi khi lỗi:** nếu bước nhúng hoặc truy vấn lỗi, backend bỏ qua tài liệu tham khảo và vẫn hỏi mô hình như trước khi có RAG.

Theo tài liệu thiết kế, ngưỡng 0,68 được em chọn sau khi chạy thử bộ 45 câu hỏi đánh giá truy xuất tự soạn; quyết định truy xuất do backend Spring thực hiện để giữ nguyên tắc dịch vụ AI không truy cập cơ sở dữ liệu.

#### e. Sinh dữ liệu có cấu trúc (JSON) cho chức năng gợi ý

Chức năng gợi ý giáo án và thực đơn cần kết quả mà máy đọc được chứ không phải văn bản tự do. Em dùng tính năng đầu ra có cấu trúc của Gemini: endpoint `/internal/generate` nhận system prompt, ngữ cảnh, yêu cầu cụ thể và một lược đồ JSON (`responseSchema`), gọi Gemini với `response_mime_type="application/json"` và trả về đối tượng JSON đã phân tích. Dịch vụ AI chỉ bảo đảm kết quả là một đối tượng JSON; việc kiểm tra nội dung do backend làm:

- Backend lọc sẵn danh sách ứng viên (khoảng 60 đến 70 bài tập hoặc khoảng 60 món ăn) và gửi kèm mã ngắn như `E12`, `F07`; mô hình chỉ được chọn trong danh sách này.
- Lớp `StructuredGenerator` kiểm tra kết quả: mã phải có trong danh sách, số buổi đúng yêu cầu, số bài mỗi buổi theo thời lượng, số hiệp 1 đến 10, số lần 1 đến 50, thời gian nghỉ 30 đến 300 giây, khẩu phần 0,5 đến 3. Sai thì gọi lại một lần kèm lý do; vẫn sai thì trả lỗi `AI_INVALID_OUTPUT`.
- Tổng calo và macro của thực đơn gợi ý do backend tính từ dữ liệu món, không lấy số do mô hình đưa ra.

#### f. Nhược điểm

- Chất lượng câu trả lời phụ thuộc vào mô hình và có thể sai hoặc không nhất quán (ví dụ trong thử nghiệm, chatbot viết số thập phân bằng dấu chấm trong khi ứng dụng hiển thị dấu phẩy); đề tài chưa có bộ đánh giá tự động mà chỉ kiểm tra thủ công một nhóm câu hỏi.
- Phụ thuộc vào dịch vụ bên ngoài: mất mạng, hết hạn mức hoặc nhà cung cấp quá tải làm chatbot không dùng được. RAG thêm một lượt gọi Gemini (tạo vector nhúng) cho mỗi câu hỏi nên tốn thêm hạn mức và thêm khoảng 0,3 đến 1 giây.
- Các đoạn trong kho tri thức hiện ở trạng thái bản nháp (DRAFT), chưa được chuyên gia duyệt; tìm kiếm toàn văn không bỏ dấu nên câu hỏi gõ không dấu chỉ dựa vào tìm theo vector.
- Câu trả lời chỉ mang tính gợi ý, không thay thế tư vấn của chuyên gia y tế hay huấn luyện viên.

### 1.2.6. Trang quản trị: React, TypeScript và Vite

React là thư viện JavaScript do Meta phát triển để xây dựng giao diện người dùng theo mô hình thành phần (component). Mỗi thành phần là một hàm trả về mô tả giao diện, trạng thái thay đổi thì React tự cập nhật phần giao diện liên quan. Dự án dùng React 18.3.1 cùng `react-router-dom` 6.30.6 để điều hướng giữa các trang của ứng dụng một trang (SPA).

TypeScript là ngôn ngữ mở rộng JavaScript bằng hệ thống kiểu tĩnh, được biên dịch về JavaScript. Kiểu dữ liệu giúp phát hiện lỗi sớm và mô tả rõ cấu trúc dữ liệu API trả về. Dự án dùng TypeScript 5.6.3.

Vite là công cụ build và máy chủ phát triển cho ứng dụng web, khởi động nhanh và cập nhật tức thì khi sửa mã. Dự án dùng Vite 5.4.21. Trong chế độ phát triển, Vite được cấu hình chuyển tiếp (proxy) các đường dẫn `/api` và `/media` sang backend, nên trình duyệt chỉ thấy một nguồn (origin) và backend không cần mở CORS. Về kiểm thử, trang quản trị dùng Vitest 2.1.9 cùng Testing Library và jsdom.

Em chọn bộ ba này vì đây là lựa chọn phổ biến, nhiều tài liệu, phù hợp với một trang quản trị gồm các bảng danh sách và biểu mẫu thêm, sửa. Nhược điểm là phải duy trì thêm một bộ công nghệ (JavaScript/TypeScript) bên cạnh Dart và Java, và trang quản trị hiện chỉ được dùng ở môi trường phát triển và thử nghiệm.

### 1.2.7. Công cụ AI hỗ trợ quá trình phát triển

Bên cạnh các công cụ AI được tích hợp vào sản phẩm ở mục 1.2.5, trong quá trình thực hiện đề tài em sử dụng một số công cụ AI để hỗ trợ việc tìm hiểu, lập trình và viết tài liệu. Các công cụ này không phải là thành phần của hệ thống VieGym khi chạy, mà là công cụ làm việc của người phát triển.

#### a. Google AI Studio

Google AI Studio là giao diện web của Google dùng để thử nghiệm các mô hình Gemini và quản lý khóa API. Em dùng công cụ này để tạo khóa Gemini API cho dịch vụ AI, theo dõi hạn mức của gói miễn phí và thử trước các system prompt, cấu hình nhiệt độ cũng như lược đồ JSON đầu ra trước khi đưa vào mã nguồn của `ai-service`. Việc thử trực tiếp trên AI Studio giúp phát hiện sớm những trường hợp mô hình trả lời sai định dạng hoặc quá tải với bí danh mô hình "latest".

#### b. Claude Code

Claude Code là công cụ lập trình có hỗ trợ AI do Anthropic phát triển, chạy trong cửa sổ dòng lệnh hoặc trình soạn thảo mã. Khác với các công cụ chỉ gợi ý từng dòng mã, Claude Code hoạt động theo kiểu tác tử (agent): công cụ có thể đọc cấu trúc dự án, tìm kiếm trong mã nguồn, đề xuất và thực hiện thay đổi trên nhiều tệp, chạy lệnh build và kiểm thử rồi đọc kết quả để sửa tiếp, nhưng mỗi thao tác ghi tệp hay chạy lệnh đều chịu sự cho phép của người dùng.

Trong đề tài, em dùng Claude Code cho các việc sau:

- Tra cứu tài liệu và giải thích mã khi tìm hiểu các công nghệ mới như Riverpod, Spring Security, Flyway hay pgvector.
- Sinh mã theo khuôn mẫu đã có trong dự án (thêm endpoint, màn hình, migration) và viết các ca kiểm thử, sau đó em đọc lại, chạy thử và chỉnh sửa trước khi đưa vào nhánh chính.
- Rà soát mã (code review) để phát hiện lỗi về xử lý đồng thời, phân quyền và trường hợp biên.
- Hỗ trợ soạn tài liệu thiết kế trong thư mục `docs/` và vẽ các sơ đồ UML bằng Mermaid dùng trong báo cáo này.

#### c. Nguyên tắc sử dụng công cụ AI

Để bảo đảm kết quả là của em và đúng với yêu cầu, em đặt ra một số nguyên tắc khi dùng công cụ AI: các quyết định về phạm vi, kiến trúc và thiết kế dữ liệu do em đưa ra; mọi đoạn mã do AI đề xuất đều được đọc hiểu, chạy kiểm thử và chỉnh sửa trước khi lưu vào kho mã nguồn; không đưa khóa bí mật, mật khẩu hay dữ liệu cá nhân của người dùng vào lời nhắc gửi cho công cụ AI. Công cụ AI giúp rút ngắn thời gian cho các phần việc lặp lại, nhưng không thay thế việc hiểu và chịu trách nhiệm về mã nguồn.

### 1.2.8. Công cụ hỗ trợ khác

- **Docker và Docker Compose.** Docker đóng gói ứng dụng và môi trường chạy vào các container; Docker Compose mô tả nhiều container trong một tệp cấu hình để chạy bằng một lệnh. Trong `infra/compose.yaml`, em dùng Compose để chạy PostgreSQL 17 và Mailpit. Môi trường thử nghiệm (staging) chạy toàn bộ các thành phần bằng Docker. Docker cũng là điều kiện để chạy kiểm thử backend với Testcontainers.
- **Git và GitHub.** Git là hệ thống quản lý phiên bản phân tán, dùng để lưu lịch sử thay đổi mã nguồn và tách nhánh phát triển; mã nguồn được lưu trên GitHub. Các khóa bí mật (khóa JWT, mật khẩu cơ sở dữ liệu, khóa Gemini) không đưa vào kho mã nguồn mà được loại trừ bằng `.gitignore`.
- **Mailpit.** Là một máy chủ SMTP giả lập chạy cục bộ (phiên bản v1.27 trong `compose.yaml`), bắt toàn bộ email do backend gửi và hiển thị trên giao diện web ở cổng 8025. Công cụ này giúp thử luồng quên mật khẩu mà không cần gửi email thật ra Internet.

- **MinIO (kế hoạch đợt 7).** Là kho đối tượng tương thích giao thức S3, chạy được bằng Docker. Em dự định dùng MinIO để lưu ảnh và video minh họa do quản trị viên tải lên; ứng dụng chỉ nhận đường dẫn ký sẵn có thời hạn từ backend nên không cần công khai kho lưu trữ.
- **Android Studio và Visual Studio Code.** Android Studio cung cấp Android SDK, trình giả lập (emulator) và công cụ `adb` để cài đặt, kết nối điện thoại thật; Visual Studio Code là trình soạn thảo dùng để viết mã Dart, Java, Python và TypeScript nhờ hệ thống tiện ích mở rộng.
- **Maven, npm, pip.** Lần lượt là công cụ quản lý thư viện và build cho backend (Maven Wrapper `mvnw`), trang quản trị (npm) và dịch vụ AI (pip với môi trường ảo `venv`).

## 1.3. Kết luận chương

Chương này đã trình bày lý do chọn đề tài, mục tiêu, phạm vi và kết quả dự kiến của ứng dụng VieGym, sau đó phân tích các công nghệ được lựa chọn cho từng thành phần của hệ thống: Flutter và Riverpod cho ứng dụng di động, Spring Boot và Spring Security cho backend, PostgreSQL cho lưu trữ, FastAPI và Google Gemini cho trợ lý AI (kèm kho tri thức RAG trên pgvector và sinh JSON có cấu trúc cho chức năng gợi ý), React với TypeScript và Vite cho trang quản trị, các công cụ AI hỗ trợ phát triển như Google AI Studio và Claude Code, cùng các công cụ hỗ trợ khác (phiên bản v2 dự kiến thêm MinIO). Kiến trúc nhiều thành phần giao tiếp với nhau qua REST API và JSON, trong đó backend là đầu mối duy nhất truy cập cơ sở dữ liệu và dịch vụ AI, giúp kiểm soát quyền truy cập và bảo vệ dữ liệu người dùng. Trên cơ sở đó, Chương II sẽ đi vào phân tích yêu cầu và thiết kế chi tiết hệ thống VieGym.
