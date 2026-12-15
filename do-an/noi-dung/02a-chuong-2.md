# CHƯƠNG II: PHÂN TÍCH VÀ THIẾT KẾ HỆ THỐNG VIEGYM

## 2.1. Khảo sát yêu cầu hệ thống

### 2.1.1. Mục tiêu và phạm vi

Mục tiêu của hệ thống VieGym là giúp người dùng cá nhân quản lý việc luyện tập và ăn uống trên điện thoại Android theo một chuỗi liền mạch: xác định mục tiêu, lập kế hoạch, ghi nhận kết quả thực tế, xem tổng quan và nhận gợi ý từ trợ lý AI. Hệ thống gồm bốn thành phần: ứng dụng Android viết bằng Flutter dành cho người dùng, máy chủ backend Spring Boot lưu dữ liệu vào PostgreSQL, dịch vụ `ai-service` viết bằng FastAPI để gọi mô hình Gemini, và trang quản trị React dành cho quản trị viên.

Phạm vi của bản MVP được em chốt trong tài liệu phạm vi MVP và đóng băng tính năng ở ngày thứ 15 của quá trình thực hiện; sau đó phạm vi được mở rộng thêm bốn đợt (v1.1 đến v1.4). Các chức năng thuộc phạm vi gồm:

- Chức năng bắt buộc: đăng ký, đăng nhập, đăng xuất; hồ sơ sức khỏe; tính BMI, BMR, TDEE, calories và macro mục tiêu; thư viện bài tập; giáo án cơ bản và lịch tập theo tuần; ghi nhận buổi tập và xem lịch sử; tìm món ăn Việt Nam và lập thực đơn theo ngày; dashboard tổng hợp; chatbot AI tiếng Việt có ngữ cảnh và lưu hội thoại.
- Chức năng hỗ trợ: theo dõi cân nặng và biểu đồ đơn giản; đặt lại mật khẩu; trang quản trị bài tập, món ăn và người dùng.
- Chức năng mở rộng sau MVP: tập tự do, sửa và xóa buổi tập đã ghi, kỷ lục cá nhân và biểu đồ tiến bộ (v1.1); lịch tháng và chuỗi ngày tập (v1.2); nhắc nhở, đánh giá quá trình và gợi ý giáo án, thực đơn bằng AI, kho tri thức RAG cho chatbot, thư viện 1.327 bài tập (v1.3); xóa giáo án và 12 giáo án mẫu (v1.4).

Các nội dung nằm ngoài phạm vi và không được xây dựng gồm: đăng nhập bằng Google hoặc Facebook (hoãn vì cần khóa ứng dụng thật), thông báo đẩy từ máy chủ (FCM, APNs; thông báo trong ứng dụng được đưa vào v2 đợt 6), nhận diện món ăn bằng ảnh, phân tích tư thế bằng camera, đồng bộ thiết bị sức khỏe, thanh toán, tự huấn luyện mô hình AI riêng, AI tự điều chỉnh giáo án định kỳ và gợi ý thực đơn nhiều ngày. Ở phiên bản v1 lịch tập chưa có trạng thái bị bỏ lỡ; trạng thái này được bổ sung ở v2 (đợt 5). Những mục còn lại này chỉ được nhắc lại ở phần hướng phát triển.

Từ sau v1.4, em xây dựng lại hệ thống theo đặc tả SRS v3.3 (phiên bản v2) bằng cách sửa dần trên mã nguồn hiện có. Phạm vi v2 được chia thành bảy đợt, mỗi đợt có tài liệu kế hoạch riêng trong thư mục `docs/`. Bảng sau tóm tắt phạm vi chức năng của từng đợt và tình trạng tại thời điểm viết đồ án.

Bảng: Phạm vi các đợt xây dựng lại phiên bản v2
| Đợt | Phạm vi chức năng | Tình trạng |
|---|---|---|
| 1 | Bộ dữ liệu bài tập, thiết bị, nhóm cơ, món ăn; trình nhập chỉ thêm mới | Đã làm |
| 2 | Hợp đồng API thống nhất, giao diện xanh lá nền sáng, API và màn hình danh mục (bài tập, thiết bị, món ăn, yêu thích) | Đã làm |
| 3 | Đăng ký OTP, đăng nhập và đổi mật khẩu, phiên quản trị bằng cookie và CSRF, nhật ký kiểm toán | Đã làm |
| 4 | Onboarding 11 bước, hồ sơ sức khỏe, dashboard, trang cá nhân, cân nặng | Đã làm, đã kiểm thử tay |
| 5 | Giáo án, lịch tập có trạng thái, buổi tập trực tiếp, tổng kết và kỷ lục, phân tích tiến độ và phục hồi nhóm cơ | Đang hoàn thiện |
| 6 | Nhật ký bữa ăn theo gam hoặc khẩu phần, cảnh báo macro, thông báo trong ứng dụng, đồng ý sử dụng dữ liệu cho AI | Kế hoạch (đã thiết kế) |
| 7 | Lưu trữ ảnh và video bằng MinIO, kiểm thử nghiệm thu 21 bước | Kế hoạch |

Ba quyết định lệch so với đặc tả được em chủ động giữ: khóa chính vẫn là UUID thay vì BIGINT (đổi toàn bộ lược đồ tương đương viết lại), màu chủ đạo giữ xanh lá trên nền sáng thay vì màu đỏ nền tối như tài liệu giao diện gợi ý, và bỏ ảnh minh họa bài tập của Gym Visual vì giấy phép chỉ cấp cho kho gốc. Các phần mô tả ở những mục sau được cập nhật theo v2; chỗ nào còn trình bày hành vi của v1 thì được ghi chú rõ.

Hệ thống có ba nhóm tác nhân là Khách, Người dùng và Quản trị viên, cùng hai hệ thống bên ngoài là dịch vụ AI (nhà cung cấp mô hình Gemini) và dịch vụ email dùng để gửi mã đặt lại mật khẩu.

### 2.1.2. Quy trình nghiệp vụ

Quy trình nghiệp vụ chính của người dùng bắt đầu từ việc tạo tài khoản. Sau khi đăng ký, người dùng nhập mã OTP 6 số gửi qua email để kích hoạt tài khoản (v2), rồi đăng nhập. Nếu chưa có hồ sơ, người dùng đi qua onboarding 11 bước: tên gọi, mục tiêu, giới tính, giới tính dùng để tính chỉ số, ngày sinh, chiều cao, cân nặng hiện tại, cân nặng mục tiêu (có thể bỏ qua), mức vận động, kinh nghiệm tập và bước xác nhận; sau đó chọn thiết bị đang có. Các thông tin này gồm giới tính, ngày sinh, chiều cao, cân nặng, mức vận động và mục tiêu (giảm cân, duy trì hoặc tăng cơ). Backend kiểm tra dữ liệu rồi tính BMI, BMR theo công thức Mifflin-St Jeor, TDEE theo hệ số vận động, calories mục tiêu và ba chỉ tiêu macro (protein, carbohydrate, chất béo), sau đó lưu hồ sơ và mục tiêu trong cùng một giao dịch.

Với mục tiêu đã có, người dùng chọn một giáo án mẫu để sao chép thành giáo án riêng hoặc tự tạo giáo án, kích hoạt giáo án đang dùng rồi lập lịch tập theo tuần bằng cách gắn các buổi của giáo án vào từng ngày. Đến ngày tập, người dùng mở lịch và chọn bắt đầu buổi tập trực tiếp (v2): ứng dụng nhập từng hiệp, tự chạy đồng hồ nghỉ, cho tạm dừng hoặc bỏ buổi và giữ bản nháp khi ứng dụng bị tắt. Khi hoàn thành, backend tính khối lượng, thời lượng, năng lượng ước tính và kỷ lục cá nhân, lưu nhật ký và chuyển lịch sang trạng thái hoàn thành trong một giao dịch. Lịch đã quá hạn mà chưa tập được chuyển sang trạng thái bỏ lỡ. Ở v1, người dùng còn có thể ghi buổi tập tự do, sửa hoặc xóa buổi đã ghi; các chức năng ghi tay này được gỡ ở v2 để buổi tập chỉ phát sinh từ lịch. Từ các buổi đã ghi, hệ thống tính kỷ lục cá nhân, phân tích tiến độ theo kỳ, mức phục hồi nhóm cơ, lịch tháng và chuỗi ngày tập. Nếu chưa có giáo án đang dùng, người dùng có thể nhờ AI soạn bản nháp giáo án theo số buổi, dụng cụ và thời lượng rồi chỉnh sửa và lưu như giáo án tự tạo. Song song với việc tập, người dùng tìm món ăn Việt Nam trong danh mục, thêm vào các bữa trong ngày kèm số khẩu phần; backend tự tính tổng dinh dưỡng và so sánh với mục tiêu. Với ngày còn trống bữa, người dùng có thể nhờ AI gợi ý thực đơn và bấm Áp dụng để thêm các món vào thực đơn. Người dùng cũng có thể ghi cân nặng theo ngày để theo dõi biểu đồ.

Ở các đợt còn lại của v2 (đợt 6, kế hoạch), người dùng nhập món theo gam hoặc khẩu phần và được cảnh báo, không bị chặn, khi vượt mục tiêu; nhận nhắc lịch tập và nhắc khác trong trung tâm thông báo của ứng dụng; và phải đồng ý trước khi trợ lý AI được dùng dữ liệu cá nhân, nếu không AI chỉ trả lời bằng kiến thức chung. Ở đợt 7, quản trị viên tải ảnh và video minh họa lên kho MinIO.

Màn hình dashboard tổng hợp hồ sơ, dinh dưỡng đã ghi trong ngày và tiến độ tập trong tuần. Từ đó người dùng có thể hỏi chatbot AI; backend tự tổng hợp ngữ cảnh của đúng tài khoản cùng các đoạn tri thức liên quan gửi cho dịch vụ AI, chatbot chỉ tư vấn và không tự thay đổi giáo án hay thực đơn. Ở đầu tab Lịch tập và tab Thực đơn, hệ thống hiển thị nhắc nhở tính bằng quy tắc và đánh giá quá trình do AI viết, lưu lại một lần mỗi ngày. Người dùng tự quyết định điều chỉnh kế hoạch và quay lại các bước lập lịch hoặc lập thực đơn.

Ở phía quản trị, quản trị viên đăng nhập trang quản trị để quản lý danh mục bài tập và món ăn dùng chung, đồng thời khóa hoặc mở khóa tài khoản người dùng. Quản trị viên không có chức năng nào để đọc hồ sơ, nhật ký tập, thực đơn, cân nặng hay hội thoại AI của người dùng.

Sơ đồ dưới đây mô tả quy trình nghiệp vụ tổng quát nêu trên.

![Hình: Sơ đồ quy trình nghiệp vụ của hệ thống VieGym](diagrams/quy-trinh-nghiep-vu.png)

### 2.1.3. Yêu cầu chức năng

Từ phạm vi trên, em tổng hợp các yêu cầu chức năng thành bảng sau. Mã chức năng (CN) được dùng xuyên suốt các phần phân tích và thiết kế tiếp theo.

Bảng: Danh sách yêu cầu chức năng
| Mã | Tên chức năng | Mô tả | Tác nhân |
|---|---|---|---|
| CN01 | Đăng ký | Tạo tài khoản vai trò người dùng bằng họ tên, email và mật khẩu; tài khoản ở trạng thái chờ xác thực (PENDING) và chưa có token cho tới khi xác thực OTP (v2) | Khách |
| CN02 | Đăng nhập | Xác thực email và mật khẩu, cấp access token và refresh token; hỗ trợ làm mới phiên tự động; tài khoản quản trị bị từ chối trên ứng dụng di động (ADMIN_WEB_ONLY), trang quản trị dùng phiên cookie (v2) | Khách, Quản trị viên |
| CN03 | Đăng xuất | Thu hồi phiên đăng nhập hiện tại | Người dùng, Quản trị viên |
| CN04 | Quên mật khẩu | Gửi mã OTP 6 chữ số qua email (hạn 10 phút, gửi lại sau 60 giây) | Khách, Dịch vụ Email |
| CN05 | Đặt lại mật khẩu | Nhập email, mã và mật khẩu mới; thu hồi mọi phiên cũ | Khách |
| CN06 | Cập nhật hồ sơ sức khỏe | Lưu giới tính, giới tính dùng để tính, ngày sinh, chiều cao, cân nặng, cân nặng mục tiêu, mức vận động, mục tiêu, kinh nghiệm tập; lần đầu qua onboarding 11 bước (v2) | Người dùng |
| CN07 | Tính và xem chỉ số | Tính BMI, BMR, TDEE, calories và macro mục tiêu đúng công thức của SRS; không đủ điều kiện (dưới 18 tuổi, calories dưới 1.200, thiếu giới tính dùng để tính) thì trả trạng thái INCOMPLETE kèm lý do thay vì tự nâng ngưỡng (v2) | Người dùng |
| CN08 | Tìm kiếm và lọc bài tập | Tìm theo từ khóa, lọc theo nhóm cơ, dụng cụ, độ khó trong thư viện bài tập của dataset v2; có thêm bộ lọc chỉ lấy bài phù hợp với thiết bị người dùng đang có | Người dùng |
| CN09 | Xem chi tiết bài tập | Xem hướng dẫn, lỗi thường gặp, lưu ý an toàn và hình minh họa nhóm cơ (v2 bỏ ảnh và GIF của Gym Visual); xem bài thay thế | Người dùng |
| CN10 | Xem giáo án | Xem giáo án mẫu (v2 làm lại ba mẫu PPL, Upper/Lower, Full Body từ bài của dataset v2) và giáo án của mình, chi tiết từng buổi | Người dùng |
| CN11 | Tạo giáo án từ mẫu | Sao chép giáo án mẫu thành giáo án riêng | Người dùng |
| CN12 | Tạo và sửa giáo án riêng | Tạo giáo án có loại (PPL, Upper/Lower, Full Body, tự chọn), gồm các buổi, bài, số hiệp, số lần lặp từ-đến, thời lượng cho bài cardio, ghi chú, thời gian nghỉ; cảnh báo bài bị ẩn hoặc thiếu thiết bị; sửa có kiểm tra phiên bản | Người dùng |
| CN13 | Kích hoạt giáo án | Đặt một giáo án làm giáo án đang dùng, tự tắt giáo án trước đó | Người dùng |
| CN14 | Xóa giáo án | Xóa hẳn giáo án chưa có lịch; xóa mềm giáo án đã có lịch và hủy các lịch chưa tập, giữ nguyên lịch sử | Người dùng |
| CN15 | Xem lịch tập tuần | Xem các buổi tập đã lên lịch trong tuần | Người dùng |
| CN16 | Xem lịch tháng và chuỗi ngày tập | Xem số buổi đã ghi, lịch còn chờ theo từng ngày trong tháng; chuỗi ngày tập hiện tại và dài nhất | Người dùng |
| CN17 | Tạo lịch tập | Gắn một buổi của giáo án vào một ngày, giờ tùy chọn; v2 cho xếp theo thứ trong tuần (ví dụ thứ Hai, Tư, Sáu) trong nhiều tuần liên tiếp | Người dùng |
| CN18 | Dời lịch tập | Đổi ngày, giờ, ghi chú của lịch còn ở trạng thái đã lên lịch | Người dùng |
| CN19 | Hủy lịch tập | Chuyển lịch sang trạng thái đã hủy, chỉ khi chưa quá hạn của ngày tập (v2: PLANNED sang CANCELLED; lịch quá hạn không tập được chuyển MISSED) | Người dùng |
| CN20 | Ghi buổi tập theo lịch | Ở v2: bắt đầu buổi tập trực tiếp, nhập reps và mức tạ từng hiệp, đồng hồ nghỉ, tạm dừng và tiếp tục, bỏ buổi, hoàn thành để lưu nhật ký và nhận tổng kết | Người dùng |
| CN21 | Ghi buổi tập tự do (v1, đã gỡ ở v2) | Ghi buổi tập không gắn lịch với tên buổi, ngày tập (tối đa 30 ngày trước) và các bài tự chọn | Người dùng |
| CN22 | Sửa hoặc xóa buổi tập đã ghi (v1, đã gỡ ở v2) | Sửa bài, hiệp, ghi chú, giờ tập có kiểm tra phiên bản; xóa buổi tập, lịch liên quan quay về trạng thái đã lên lịch | Người dùng |
| CN23 | Xem lịch sử tập | Xem danh sách và chi tiết các buổi đã hoàn thành, kèm kỷ lục lập được trong buổi | Người dùng |
| CN24 | Xem kỷ lục cá nhân | Xem mức tạ cao nhất, số lần nhiều nhất và khối lượng lớn nhất một hiệp của từng bài; v2 lưu kỷ lục trong bảng riêng và cập nhật khi kết thúc buổi tập (v1 tính lúc đọc, có thêm 1RM ước tính) | Người dùng |
| CN25 | Xem biểu đồ tiến bộ | Xem biểu đồ tạ cao nhất, 1RM ước tính, khối lượng, số lần của một bài theo khoảng ngày | Người dùng |
| CN26 | Tìm kiếm món ăn | Tìm món Việt Nam theo từ khóa, danh mục, vùng; xem dinh dưỡng một khẩu phần | Người dùng |
| CN27 | Xem thực đơn ngày | Xem các bữa, tổng dinh dưỡng, mục tiêu và phần còn lại của một ngày | Người dùng |
| CN28 | Thêm món vào thực đơn | Chọn ngày, bữa, món và số khẩu phần; kế hoạch đợt 6: nhập theo gam, cảnh báo khi vượt mục tiêu | Người dùng |
| CN29 | Sửa khẩu phần hoặc đổi bữa | Cập nhật số khẩu phần hoặc loại bữa của một mục | Người dùng |
| CN30 | Xóa món khỏi thực đơn | Xóa một mục và tính lại tổng | Người dùng |
| CN31 | Ghi cân nặng | Ghi cân nặng theo ngày (v2: PUT theo ngày, gửi lặp không đổi kết quả); ngày mới nhất thì đồng bộ hồ sơ và tính lại chỉ số | Người dùng |
| CN32 | Xem lịch sử và biểu đồ cân nặng | Xem danh sách số đo và biểu đồ theo thời gian | Người dùng |
| CN33 | Xóa số đo cân nặng | Xóa một bản ghi của mình | Người dùng |
| CN34 | Xem dashboard | Tổng hợp sức khỏe, dinh dưỡng trong ngày, lịch tập hôm nay và buổi kế tiếp, tiến độ 7 ngày, chuỗi ngày tập và danh sách dữ liệu còn thiếu (v2) | Người dùng |
| CN35 | Hỏi chatbot AI | Gửi câu hỏi tiếng Việt, nhận phản hồi theo ngữ cảnh và kho tri thức (có ghi nguồn), thử lại khi lỗi | Người dùng, Dịch vụ AI |
| CN36 | Xem hội thoại AI | Xem danh sách hội thoại và lịch sử tin nhắn đã lưu | Người dùng |
| CN37 | Xem nhắc nhở và đánh giá quá trình | Xem nhắc nhở tính bằng quy tắc và đánh giá của AI về tập luyện, thực đơn; đánh giá lại tối đa 2 lần mỗi ngày | Người dùng, Dịch vụ AI |
| CN38 | AI gợi ý giáo án | Nhận bản nháp giáo án theo số buổi mỗi tuần, dụng cụ, thời lượng; chỉnh rồi lưu | Người dùng, Dịch vụ AI |
| CN39 | AI gợi ý thực đơn | Nhận bản nháp thực đơn cả ngày hoặc từng bữa, có thể loại món không ăn; áp dụng vào thực đơn | Người dùng, Dịch vụ AI |
| CN40 | Xem tổng quan quản trị | Xem thống kê số lượng người dùng, bài tập, món ăn và tình trạng hệ thống | Quản trị viên |
| CN41 | Quản lý bài tập | Xem danh sách (kể cả bài đã ẩn), thêm, sửa, ẩn hoặc hiện bài tập | Quản trị viên |
| CN42 | Quản lý món ăn | Xem danh sách (kể cả món đã ẩn), thêm, sửa, ẩn hoặc hiện món ăn | Quản trị viên |
| CN43 | Quản lý người dùng | Tìm tài khoản, khóa kèm lý do, mở khóa | Quản trị viên |
| CN44 | Xác thực OTP đăng ký | Nhập mã OTP 6 số để kích hoạt tài khoản, gửi lại mã khi hết thời gian chờ (v2, đợt 3) | Khách, Dịch vụ Email |
| CN45 | Đổi mật khẩu | Đổi mật khẩu trong màn Bảo mật tài khoản, nhập đúng mật khẩu hiện tại (v2, đợt 3) | Người dùng |
| CN46 | Onboarding | Nhập hồ sơ qua 11 bước, lưu nháp cục bộ, xem kết quả BMI, BMR, TDEE và mục tiêu (v2, đợt 4) | Người dùng |
| CN47 | Chọn thiết bị tập | Chọn thiết bị đang có hoặc mẫu có sẵn (Full Gym, Tạ đơn và dây, Tại nhà) để lọc bài (v2, đợt 2) | Người dùng |
| CN48 | Bài tập và món ăn yêu thích | Đánh dấu và xem danh sách yêu thích (v2, đợt 2) | Người dùng |
| CN49 | Xem phân tích tiến độ và phục hồi cơ | Xem tổng tải, phần trăm quá tải tăng dần, phân bổ Đẩy/Kéo/Chân theo tuần, tháng, 90 ngày và mức phục hồi từng nhóm cơ (v2, đợt 5) | Người dùng |
| CN50 | Xem nhật ký kiểm toán | Lọc và xem chi tiết nhật ký thao tác quản trị và sự kiện bảo mật (v2, đợt 3) | Quản trị viên |
| CN51 | Nhật ký bữa ăn theo gam và cảnh báo macro | Thêm món theo khẩu phần hoặc gam, xem phần còn lại, cảnh báo khi vượt mục tiêu mà không chặn (kế hoạch đợt 6) | Người dùng |
| CN52 | Trung tâm thông báo | Xem, đánh dấu đã đọc, xóa thông báo; cài đặt nhắc lịch tập và các nhắc khác trong ứng dụng (kế hoạch đợt 6) | Người dùng |
| CN53 | Đồng ý sử dụng dữ liệu cho AI | Bật hoặc tắt việc AI dùng dữ liệu cá nhân; tắt thì AI chỉ dùng kiến thức chung (kế hoạch đợt 6) | Người dùng |
| CN54 | Quản lý media | Tải ảnh và video minh họa lên MinIO, gắn vào bài tập và món ăn; ứng dụng nhận đường dẫn ký sẵn (kế hoạch đợt 7) | Quản trị viên |

Trong bảng trên, việc làm mới phiên (refresh token) là chức năng hỗ trợ kỹ thuật được ứng dụng tự gọi khi access token hết hạn nên em gộp vào CN02 thay vì tách thành chức năng riêng.

Các chức năng CN01 đến CN43 là danh sách của phiên bản v1, được chỉnh lại theo v2 ở những chỗ hành vi đã đổi; CN44 đến CN50 là chức năng mới đã làm ở các đợt 2 đến 5; CN51 đến CN54 là chức năng của đợt 6 và 7, hiện mới ở mức thiết kế.

### 2.1.4. Yêu cầu phi chức năng

Các yêu cầu phi chức năng dưới đây được em lấy từ quy tắc nghiệp vụ và hợp đồng API đã chốt, đồng thời đối chiếu với mã nguồn backend.

Bảng: Danh sách yêu cầu phi chức năng
| Mã | Nhóm | Yêu cầu |
|---|---|---|
| PCN01 | Bảo mật xác thực | Mật khẩu dài 8 đến 72 ký tự, có ít nhất một chữ cái và một chữ số, được băm bằng BCrypt; token và phiên gắn với đối tượng sử dụng (MOBILE_USER hoặc ADMIN_WEB), trang quản trị dùng cookie HttpOnly, Secure, SameSite=Strict kèm CSRF (v2); access token JWT có hạn 15 phút, refresh token ngẫu nhiên hạn 30 ngày, lưu dạng băm và xoay vòng sau mỗi lần làm mới |
| PCN02 | Bảo mật xác thực | Đăng nhập sai không cho biết sai email hay sai mật khẩu; đăng nhập sai quá 5 lần mỗi email hoặc 20 lần mỗi IP trong 15 phút thì bị chặn tạm thời với mã 429 |
| PCN03 | Bảo mật dữ liệu | Backend lấy định danh người dùng từ access token, không nhận từ request; tài nguyên không thuộc người dùng trả về 404 như không tồn tại |
| PCN04 | Phân quyền | Mọi API quản trị yêu cầu vai trò ADMIN, đọc từ cơ sở dữ liệu ở mỗi request; không có API nâng quyền; quản trị viên không có API đọc dữ liệu cá nhân của người dùng |
| PCN05 | Bảo mật AI | Khóa API của nhà cung cấp AI chỉ nằm ở máy chủ; `ai-service` chỉ nhận yêu cầu có khóa nội bộ riêng và không truy cập cơ sở dữ liệu; ngữ cảnh gửi đi không chứa email, tên đầy đủ hay token; kho tri thức RAG chỉ chứa tài liệu công khai, không chứa dữ liệu cá nhân |
| PCN06 | Chống lạm dụng | Quên mật khẩu giới hạn 3 yêu cầu mỗi email mỗi giờ và 10 yêu cầu mỗi IP trong 15 phút; mã OTP 6 số (v2) hạn 10 phút, gửi lại cách nhau 60 giây, dùng một lần, sai tối đa 5 lần mỗi mã (v1: mã đặt lại hạn 15 phút); chatbot tối đa 5 câu mỗi phút; mỗi người dùng tối đa 50 lượt gọi AI mỗi ngày tính chung cho chatbot, đánh giá và gợi ý; đánh giá lại tối đa 2 lần và gợi ý tối đa 3 lần mỗi ngày cho mỗi lĩnh vực |
| PCN07 | Hiệu năng | Thời gian chờ một yêu cầu từ ứng dụng là 10 giây; thời gian chờ gọi dịch vụ AI là 30 giây (45 giây với yêu cầu sinh JSON cho chức năng gợi ý); danh sách có phân trang với kích thước trang tối đa 100 (hội thoại 50) |
| PCN08 | Tính đúng của công thức | (Bộ dữ liệu chuẩn dưới đây là của v1; v2 kiểm thử theo ví dụ trong SRS, không còn kẹp ngưỡng calories mà trả INCOMPLETE.) Tính toán bằng kiểu số thập phân chính xác, chỉ làm tròn ở bước cuối theo HALF_UP; kết quả với bộ dữ liệu chuẩn (nam, 22 tuổi, 170 cm, 65 kg, vận động vừa phải, tăng cơ) phải là BMI 22,49, BMR 1.607,5, TDEE 2.491,6 và calories mục tiêu 2.791,6 |
| PCN09 | Toàn vẹn dữ liệu | Lưu hồ sơ và mục tiêu, hoàn thành buổi tập và đổi trạng thái lịch, thay đổi của quản trị viên và nhật ký kiểm toán đều nằm trong cùng một giao dịch; mỗi lịch có tối đa một nhật ký; mỗi người dùng có tối đa một giáo án đang kích hoạt; xóa buổi tập và đưa lịch về trạng thái đã lên lịch, xóa mềm giáo án và hủy lịch chưa tập, áp dụng thực đơn gợi ý đều nằm trong một giao dịch |
| PCN10 | Bảo toàn lịch sử | Thực đơn lưu bản chụp (snapshot) dinh dưỡng của món lúc thêm; nhật ký tập lưu độc lập với giáo án; danh mục chỉ ẩn, không xóa cứng, nên sửa danh mục không làm đổi dữ liệu đã ghi; giáo án đã có lịch chỉ được xóa mềm để lịch sử, lịch tháng, chuỗi ngày tập và kỷ lục không đổi; kỷ lục cá nhân và chuỗi ngày tập được tính lúc đọc nên luôn khớp sau khi sửa, xóa buổi tập |
| PCN11 | Khả dụng | Mọi màn hình có dữ liệu từ API đều xử lý đủ bốn trạng thái: đang tải, có dữ liệu, chưa có dữ liệu và lỗi kèm nút thử lại; thông báo lỗi bằng tiếng Việt, không hiện mã nội bộ |
| PCN12 | Địa phương hóa | Ngày nghiệp vụ tính theo múi giờ của người dùng (mặc định Asia/Ho_Chi_Minh); thời điểm lưu theo UTC; số hiển thị theo định dạng vi-VN; đơn vị cố định là cm, kg, kcal, gram, giây |
| PCN13 | Độ tin cậy khi gửi lặp | Hoàn thành buổi tập (theo lịch hoặc tự do) gửi lặp trả 409 kèm mã nhật ký hiện có; chatbot và chức năng gợi ý dùng mã yêu cầu của ứng dụng để không tạo trùng; sửa, xóa buổi tập kiểm tra số phiên bản (revision); cân nặng cùng ngày được thay thế thay vì tạo thêm |
| PCN14 | Nền tảng | Ứng dụng người dùng chạy trên Android; trang quản trị chạy trên trình duyệt |
| PCN15 | Kiểm soát đầu ra AI | AI không tự ghi dữ liệu nghiệp vụ; bản nháp gợi ý chỉ được chọn bài, món trong danh sách ứng viên do backend lọc và phải qua kiểm tra ràng buộc; tổng dinh dưỡng của thực đơn gợi ý do backend tính; câu trả lời chatbot chỉ giữ các trích dẫn [n] trỏ đúng đoạn tri thức đã gửi |
| PCN16 | Hợp đồng API (v2) | Mọi phản hồi JSON có phong bì success, message, data; lỗi có mã, danh sách lỗi theo trường, correlationId và thời điểm; tiêu đề X-Correlation-Id được nhận hoặc sinh và trả lại; phân trang có page tính từ 0, size mặc định 20 và tối đa 100 |
| PCN17 | Chống gửi lặp buổi tập (v2) | Bắt đầu và kết thúc buổi tập nhận tiêu đề Idempotency-Key, gửi lại cùng khóa trả lại kết quả cũ; mỗi người dùng chỉ có một buổi đang tập; khóa dòng lịch khi bắt đầu và kết thúc |
| PCN18 | Trạng thái lịch tập (v2) | Hết ngày tập theo múi giờ người dùng cộng 4 giờ ân hạn mà chưa hoàn thành và không có buổi đang tập thì lịch chuyển MISSED, cập nhật khi đọc nên không cần công việc nền |
| PCN19 | Riêng tư dữ liệu AI (kế hoạch đợt 6) | Việc đọc ngữ cảnh cá nhân của AI phải kiểm tra trạng thái đồng ý trước; mặc định chưa đồng ý; thu hồi có hiệu lực ở yêu cầu kế tiếp |

## 2.2. Biểu đồ use case

### 2.2.1. Tác nhân và use case

Phần phân tích tập trung vào các chức năng gắn với nội dung chính của đề tài, nên có hai tác nhân. Người dùng là tài khoản đã đăng nhập vào ứng dụng, chỉ đọc và ghi dữ liệu của chính mình; việc đăng nhập là điều kiện trước của mọi use case dưới đây nên không được tách thành use case riêng. Dịch vụ AI (Google Gemini, thông qua dịch vụ `ai-service`) là tác nhân hỗ trợ, tham gia sinh câu trả lời, sinh đánh giá và bản nháp gợi ý.

Mỗi use case mức tổng quát ứng với một công việc trọn vẹn của người dùng và cũng là một kịch bản ở mục 2.3; các use case thành phần là những thao tác tạo nên công việc đó và được mô tả luồng xử lý bằng biểu đồ tuần tự ở mục 2.5.

Bảng: Danh sách use case theo nhóm chức năng
| STT | Nhóm chức năng | Use case (kịch bản) | Use case thành phần | Tác nhân |
|---|---|---|---|---|
| 1 | Luyện tập | Xây dựng giáo án tập luyện | Xem giáo án mẫu; Tạo giáo án từ mẫu; Tự soạn giáo án; Tra cứu bài tập; AI gợi ý giáo án; Sửa giáo án; Kích hoạt giáo án; Xóa giáo án | Người dùng, Dịch vụ AI |
| 2 | Luyện tập | Lập lịch tập tuần | Xem lịch tập theo tuần; Tạo lịch tập; Dời lịch tập; Hủy lịch tập | Người dùng |
| 3 | Luyện tập | Thực hiện và ghi buổi tập | Bắt đầu buổi tập trực tiếp; Nhập hiệp và đồng hồ nghỉ; Tạm dừng, tiếp tục hoặc bỏ buổi; Hoàn thành và xem tổng kết; Thông báo kỷ lục mới (v1 còn có Ghi buổi tập tự do, đã gỡ ở v2) | Người dùng |
| 4 | Luyện tập | Theo dõi kết quả tập luyện | Xem lịch sử và chi tiết buổi tập; Sửa, xóa buổi tập đã ghi (v1, đã gỡ ở v2); Xem phân tích tiến độ và phục hồi nhóm cơ (v2); Xem kỷ lục cá nhân; Xem biểu đồ tiến bộ theo bài; Xem lịch tháng và chuỗi ngày tập | Người dùng |
| 5 | Sức khỏe và dinh dưỡng | Thiết lập hồ sơ sức khỏe và mục tiêu dinh dưỡng | Cập nhật hồ sơ sức khỏe; Tính chỉ số và mục tiêu dinh dưỡng; Xem hồ sơ và chỉ số | Người dùng |
| 6 | Sức khỏe và dinh dưỡng | Lập thực đơn ngày | Xem thực đơn theo ngày; Tìm món ăn; Thêm món vào bữa; Sửa khẩu phần hoặc đổi bữa; Xóa món; AI gợi ý thực đơn; Áp dụng thực đơn gợi ý | Người dùng, Dịch vụ AI |
| 7 | Sức khỏe và dinh dưỡng | Theo dõi cân nặng | Ghi cân nặng; Xem lịch sử và biểu đồ cân nặng; Xóa số đo; Cập nhật hồ sơ theo cân nặng mới | Người dùng |
| 8 | Trợ lý AI | Hỏi đáp với chatbot AI | Hỏi chatbot AI; Tổng hợp ngữ cảnh; Truy xuất kho tri thức; Trích nguồn tham khảo; Xem hội thoại cũ | Người dùng, Dịch vụ AI |
| 9 | Trợ lý AI | Nhận nhắc nhở và đánh giá quá trình | Xem nhắc nhở và đánh giá tập luyện; Xem nhắc nhở và đánh giá thực đơn; Tính nhắc nhở bằng quy tắc; AI đánh giá quá trình; Đánh giá lại | Người dùng, Dịch vụ AI |
| 10 | Thông báo (kế hoạch đợt 6) | Quản lý thông báo và nhắc lịch | Xem trung tâm thông báo; Đọc, đọc hết, xóa thông báo; Cài đặt nhắc lịch tập; Nhận nhắc lịch tập | Người dùng |
| 11 | Trợ lý AI (kế hoạch đợt 6) | Đồng ý sử dụng dữ liệu cho AI | Bật hoặc tắt đồng ý; Xem lịch sử đồng ý; Chat chế độ kiến thức chung | Người dùng |

### 2.2.2. Biểu đồ use case tổng quát

Biểu đồ tổng quát gồm chín use case ứng với chín công việc chính, chia thành ba nhóm: luyện tập, sức khỏe và dinh dưỡng, trợ lý AI. Dịch vụ AI tham gia vào hai công việc có chức năng gợi ý (xây dựng giáo án, lập thực đơn) và hai công việc của nhóm trợ lý AI.

Các hình use case ở mục này được vẽ theo phiên bản v1. Từ v2, công việc thứ ba không còn use case ghi buổi tập tự do, sửa và xóa buổi đã ghi; công việc thứ tư có thêm phân tích tiến độ và phục hồi nhóm cơ; và bảng use case có thêm hai công việc (thông báo, đồng ý sử dụng dữ liệu cho AI) thuộc đợt 6, chưa vẽ thành hình.

![Hình: Biểu đồ use case tổng quát của hệ thống VieGym](diagrams/uc-tong-quat.png)

### 2.2.3. Biểu đồ use case phân rã nhóm luyện tập

#### a. Xây dựng giáo án tập luyện

Người dùng có giáo án theo ba cách: tạo từ mẫu, tự soạn hoặc nhờ AI gợi ý. Tự soạn và sửa giáo án đều bao gồm việc tra cứu bài tập trong thư viện (include). AI gợi ý giáo án là phần mở rộng của tự soạn: bản nháp do AI soạn được mở trong form tự soạn để người dùng sửa và lưu. Kích hoạt có thể đi kèm khi tạo giáo án (extend); xóa giáo án đã được xếp lịch kèm theo việc hủy các lịch chưa tập (extend).

![Hình: Biểu đồ use case phân rã Xây dựng giáo án tập luyện](diagrams/uc-lt-giao-an.png)

#### b. Lập lịch tập tuần

Tạo lịch tập bao gồm việc chọn một buổi trong giáo án của người dùng; lịch đã tạo có thể được dời hoặc hủy.

![Hình: Biểu đồ use case phân rã Lập lịch tập tuần](diagrams/uc-lt-lich-tap.png)

#### c. Thực hiện và ghi buổi tập

Hoàn thành một buổi tập theo lịch bắt buộc phải lưu nhật ký từng hiệp và chuyển lịch sang COMPLETED nên hai bước này là include; buổi tập tự do bao gồm việc tự thêm bài từ thư viện. Thông báo kỷ lục mới chỉ xảy ra khi buổi tập lập kỷ lục nên là phần mở rộng.

![Hình: Biểu đồ use case phân rã Thực hiện và ghi buổi tập](diagrams/uc-lt-ghi-buoi-tap.png)

#### d. Theo dõi kết quả tập luyện

Người dùng xem lịch sử, kỷ lục, biểu đồ tiến bộ và lịch tháng; chi tiết một buổi được mở từ lịch sử hoặc từ lịch tháng, và từ chi tiết buổi tập người dùng có thể sửa hoặc xóa buổi đã ghi.

![Hình: Biểu đồ use case phân rã Theo dõi kết quả tập luyện](diagrams/uc-lt-ket-qua.png)

### 2.2.4. Biểu đồ use case phân rã nhóm sức khỏe và dinh dưỡng

#### a. Thiết lập hồ sơ sức khỏe và mục tiêu dinh dưỡng

Mỗi lần lưu hồ sơ thành công đều phải tính lại chỉ số và mục tiêu nên hai use case có quan hệ include.

![Hình: Biểu đồ use case phân rã Thiết lập hồ sơ sức khỏe và mục tiêu dinh dưỡng](diagrams/uc-dd-ho-so.png)

#### b. Lập thực đơn ngày

Thêm món bao gồm việc tìm món; thêm, sửa, xóa món đều bao gồm bước tính lại tổng dinh dưỡng. Khi nhờ AI gợi ý thực đơn, người dùng có thể áp dụng bản nháp (extend); việc áp dụng thêm từng món qua đúng use case Thêm món vào bữa (include).

![Hình: Biểu đồ use case phân rã Lập thực đơn ngày](diagrams/uc-dd-thuc-don.png)

#### c. Theo dõi cân nặng

Sau khi ghi cân nặng, người dùng có thể chọn cập nhật hồ sơ và tính lại mục tiêu; đây là phần mở rộng có điều kiện, chỉ thực hiện khi người dùng xác nhận.

![Hình: Biểu đồ use case phân rã Theo dõi cân nặng](diagrams/uc-dd-can-nang.png)

### 2.2.5. Biểu đồ use case phân rã nhóm trợ lý AI

#### a. Hỏi đáp với chatbot AI

Hỏi chatbot bao gồm bước tổng hợp ngữ cảnh người dùng và bước truy xuất kho tri thức, đều do backend thực hiện; dịch vụ AI chỉ tham gia tạo vector nhúng và sinh phản hồi. Trích nguồn tham khảo chỉ xảy ra khi câu trả lời có dùng đoạn tri thức, thử lại chỉ xảy ra khi câu hỏi bị lỗi, nên cả hai là phần mở rộng.

![Hình: Biểu đồ use case phân rã Hỏi đáp với chatbot AI](diagrams/uc-ai-chatbot.png)

#### b. Nhận nhắc nhở và đánh giá quá trình

Nhắc nhở luôn được tính bằng quy tắc trong mã nguồn (include), không gọi AI. Đánh giá do AI viết chỉ chạy khi đủ điều kiện (có giáo án đang dùng hoặc đã có món trong ngày) nên là phần mở rộng, và người dùng có thể yêu cầu đánh giá lại.

![Hình: Biểu đồ use case phân rã Nhận nhắc nhở và đánh giá quá trình](diagrams/uc-ai-nhac-nho.png)

## 2.3. Xây dựng kịch bản

Kịch bản là một dãy các hoạt động nối tiếp nhau giữa người dùng và hệ thống để hoàn thành trọn vẹn một công việc; khi các bước kết thúc, công việc đó đã có kết quả và không còn phụ thuộc vào công việc khác. Vì vậy, các thao tác đơn lẻ (đăng nhập, đăng xuất, xóa một bản ghi, mở một màn hình xem) không được đặc tả thành kịch bản riêng, mà xuất hiện như một bước hoặc một luồng phụ trong công việc mà chúng phục vụ. Phần này chỉ đặc tả các công việc gắn với nội dung chính của đề tài, chia theo ba nhóm: luyện tập, sức khỏe và dinh dưỡng, trợ lý AI; các chức năng gợi ý của AI được đặt ngay trong công việc mà chúng hỗ trợ (gợi ý giáo án trong công việc xây dựng giáo án, gợi ý thực đơn trong công việc lập thực đơn).

Mỗi kịch bản theo mẫu gồm tên, tác nhân, mô tả, điều kiện trước, luồng sự kiện chính, luồng sự kiện phụ hoặc ngoại lệ và điều kiện sau. Các mã lỗi và con số giới hạn lấy từ quy tắc nghiệp vụ, hợp đồng API và đã được em đối chiếu với mã nguồn backend.

### 2.3.1. Nhóm chức năng luyện tập

Công việc luyện tập của người dùng diễn ra theo chu trình: xây dựng giáo án, xếp lịch tập trong tuần, thực hiện và ghi lại từng buổi tập, rồi theo dõi kết quả để điều chỉnh. Mỗi khâu là một kịch bản dưới đây.

#### a. Kịch bản xây dựng giáo án tập luyện

Bảng: Đặc tả kịch bản Xây dựng giáo án tập luyện
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên kịch bản | Xây dựng giáo án tập luyện |
| 2 | Tác nhân | Người dùng; Dịch vụ AI (tác nhân hỗ trợ, khi chọn gợi ý bằng AI) |
| 3 | Mô tả | Người dùng có được một giáo án riêng đang dùng, bằng một trong ba cách: sao chép giáo án mẫu, tự soạn từ thư viện bài tập, hoặc nhận bản nháp do AI soạn rồi chỉnh sửa |
| 4 | Điều kiện trước | Đã đăng nhập; người dùng có chưa đến 20 giáo án; với cách dùng AI cần đã có hồ sơ sức khỏe |
| 5 | Luồng sự kiện chính | 1. Người dùng mở tab Tập luyện, mục Giáo án, và chọn danh sách giáo án mẫu.<br>2. Người dùng chọn một mẫu, xem các buổi, bài, số hiệp, số lần lặp và thời gian nghỉ.<br>3. Muốn thay bài, người dùng mở thư viện bài tập, tìm theo từ khóa hoặc lọc theo nhóm cơ, dụng cụ, độ khó (các điều kiện kết hợp theo AND), xem hướng dẫn và hình minh họa của bài rồi chọn bài.<br>4. Người dùng chọn Dùng giáo án này.<br>5. Hệ thống kiểm tra mẫu tồn tại, các bài còn hoạt động và số giáo án của người dùng, rồi sao chép mẫu thành giáo án thuộc người dùng (201).<br>6. Người dùng chọn Kích hoạt; hệ thống tắt giáo án đang dùng trước đó và bật giáo án mới.<br>7. Ứng dụng hiển thị giáo án đang dùng; người dùng có thể chuyển sang xếp lịch tập |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Tự soạn giáo án: ở bước 1 người dùng chọn Tạo giáo án, nhập tên và 1 đến 7 buổi, mỗi buổi 1 đến 15 bài chọn từ thư viện với số hiệp 1 đến 10, số lần lặp 1 đến 100, thời gian nghỉ 0 đến 600 giây; vi phạm trả 400 VALIDATION_ERROR.<br>2. Nhờ AI gợi ý: ở bước 1 người dùng chọn AI gợi ý giáo án ở thẻ Huấn luyện viên AI, chọn số buổi mỗi tuần (2 đến 6), dụng cụ và thời lượng mỗi buổi (30, 45, 60 hoặc 90 phút). Backend lọc bài ứng viên từ thư viện theo dụng cụ và trình độ, gọi AI sinh giáo án dạng JSON, kiểm tra mã bài, số buổi, số bài, số hiệp, số lần, thời gian nghỉ rồi trả bản nháp kèm lý do chọn. Người dùng chọn Chỉnh và lưu, sửa trên form và lưu như cách tự soạn; đóng bản nháp thì không có giáo án nào được tạo.<br>3. Gợi ý bằng AI: hết 3 lượt trong ngày trả 429 AI_SUGGESTION_LIMIT, hết hạn mức AI chung trả 429 AI_RATE_LIMITED; AI trả sai ràng buộc thì backend gọi lại một lần, vẫn sai trả 422 AI_INVALID_OUTPUT; dịch vụ AI lỗi trả 503 AI_UNAVAILABLE; gửi lặp cùng clientRequestId trả lại bản nháp cũ.<br>4. Mẫu không tồn tại: 404 NOT_FOUND; có bài đã bị ẩn: 422 EXERCISE_INACTIVE; đã đủ 20 giáo án: 409 INVALID_STATE.<br>5. Tìm bài không có kết quả: danh sách rỗng, ứng dụng gợi ý đổi điều kiện; bài đã bị ẩn không xuất hiện.<br>6. Sửa giáo án đã có: gửi kèm version đang xem, version cũ trả 409 VERSION_CONFLICT; sửa hoặc kích hoạt giáo án mẫu trả 403 FORBIDDEN.<br>7. Bỏ giáo án không dùng nữa: người dùng chọn Xóa giáo án và xác nhận; nếu giáo án chưa từng được xếp lịch thì bị xóa hẳn, nếu đã có lịch thì bị xóa mềm, các lịch chưa tập bị hủy còn lịch sử tập được giữ nguyên |
| 7 | Điều kiện sau | Người dùng có một giáo án riêng đang dùng (mỗi người tối đa một giáo án đang dùng); giáo án mẫu không bị thay đổi; AI không tự ghi giáo án, giáo án chỉ được tạo khi người dùng lưu |

**Cập nhật ở phiên bản v2 (đợt 5).** Giáo án có thêm loại (PPL, Upper/Lower, Full Body hoặc tự chọn) và trạng thái ACTIVE, INACTIVE, ARCHIVED thay cho cờ đang dùng; xóa giáo án chuyển sang ARCHIVED kèm thời điểm xóa để giữ lịch sử. Mỗi bài có số lần lặp từ-đến (`target_reps_min`, `target_reps_max`), bài cardio hoặc giãn cơ có thời lượng thay cho số lần lặp, và có ghi chú. Khi sửa giáo án, ứng dụng gửi kèm số phiên bản; lệch thì nhận 409 `VERSION_CONFLICT`. Bỏ một buổi vẫn còn lịch PLANNED bị từ chối bằng 409 `DAY_HAS_PLANNED_SCHEDULES`. Form soạn giáo án cảnh báo bài đã bị ẩn hoặc thiếu thiết bị của người dùng và gợi ý bài thay thế. Ba giáo án mẫu (PPL, Upper/Lower, Full Body) được tạo lại từ bài của dataset v2 và sao chép thành giáo án riêng bằng API sao chép mẫu. Các giới hạn số lượng ở bảng trên là của v1.

#### b. Kịch bản lập lịch tập tuần

Bảng: Đặc tả kịch bản Lập lịch tập tuần
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên kịch bản | Lập lịch tập tuần |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng gắn các buổi của giáo án vào các ngày trong tuần để có kế hoạch tập cụ thể, có thể dời hoặc hủy khi kế hoạch thay đổi |
| 4 | Điều kiện trước | Đã đăng nhập; có giáo án riêng chưa bị xóa với ít nhất một buổi |
| 5 | Luồng sự kiện chính | 1. Người dùng mở tab Lịch tập; hệ thống hiển thị tuần hiện tại từ thứ Hai đến Chủ nhật theo múi giờ người dùng.<br>2. Người dùng chọn một ngày và chọn Thêm lịch.<br>3. Người dùng chọn buổi của giáo án, nhập giờ và ghi chú (tùy chọn).<br>4. Hệ thống kiểm tra buổi thuộc giáo án của người dùng, các bài còn hoạt động, ngày không ở quá khứ và ngày đó chưa đủ 5 buổi.<br>5. Hệ thống lưu lịch ở trạng thái SCHEDULED.<br>6. Người dùng lặp lại các bước 2 đến 5 cho các ngày tập khác cho đến khi đủ kế hoạch tuần; lịch tuần hiển thị đầy đủ các buổi đã xếp |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Buổi thuộc người khác hoặc thuộc giáo án mẫu: 404 NOT_FOUND; buổi đã bị gỡ khỏi giáo án: 409 INVALID_STATE; buổi có bài đã bị ẩn: 422 EXERCISE_INACTIVE.<br>2. Chọn ngày đã qua hoặc ngày đã đủ 5 lịch: 400 VALIDATION_ERROR.<br>3. Dời lịch: chỉ áp dụng cho lịch SCHEDULED, ngày mới cũng chịu kiểm tra ngày quá khứ và giới hạn 5 buổi.<br>4. Hủy lịch: lịch chuyển sang CANCELLED.<br>5. Dời hoặc hủy lịch đã COMPLETED hoặc CANCELLED: 409 INVALID_STATE; buổi tập chỉ được hoàn thành qua kịch bản ghi buổi tập |
| 7 | Điều kiện sau | Tuần có kế hoạch tập gồm các lịch SCHEDULED thuộc người dùng; lịch quá ngày mà chưa tập vẫn giữ trạng thái SCHEDULED vì hệ thống không có trạng thái bỏ lỡ |

**Cập nhật ở phiên bản v2 (đợt 5).** Trạng thái lịch đổi từ SCHEDULED, COMPLETED, CANCELLED thành PLANNED, COMPLETED, MISSED, CANCELLED. Hạn của lịch là hết ngày `scheduledDate` theo múi giờ người dùng, cộng 4 giờ ân hạn cho buổi tập khuya; quá hạn mà chưa hoàn thành và không có buổi đang tập thì lịch chuyển MISSED. Việc chuyển được thực hiện khi đọc dữ liệu (danh sách, chi tiết, dashboard, phân tích) trong cùng giao dịch nên không cần công việc nền. Lịch chỉ được hủy khi chưa quá hạn. Người dùng có thể xếp lịch theo thứ trong tuần (ví dụ thứ Hai, Tư, Sáu) cho nhiều tuần liên tiếp thay vì từng ngày. Điều kiện sau và trạng thái nói về SCHEDULED trong bảng trên áp dụng cho v1.

#### c. Kịch bản thực hiện và ghi buổi tập

Bảng: Đặc tả kịch bản Thực hiện và ghi buổi tập
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên kịch bản | Thực hiện và ghi buổi tập |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng tập theo một buổi đã lên lịch (hoặc một buổi tự do), ghi kết quả thực tế từng hiệp và hoàn thành buổi tập |
| 4 | Điều kiện trước | Đã đăng nhập; với buổi theo lịch: lịch thuộc người dùng, ở trạng thái SCHEDULED, ngày tập là hôm nay hoặc đã qua và chưa được ghi |
| 5 | Luồng sự kiện chính | 1. Người dùng mở buổi tập của hôm nay trên lịch tuần.<br>2. Hệ thống hiển thị các bài cùng số hiệp và số lần lặp dự kiến.<br>3. Người dùng chọn Bắt đầu tập; với mỗi hiệp, người dùng nhập số lần lặp và mức tạ thực tế, ứng dụng đếm giờ nghỉ giữa các hiệp.<br>4. Người dùng chọn Hoàn thành buổi tập.<br>5. Backend kiểm tra quyền sở hữu, trạng thái lịch, ngày tập và dữ liệu, khóa dòng lịch để tuần tự hóa các thao tác cạnh tranh.<br>6. Trong một giao dịch, backend tạo nhật ký, lưu từng bài và từng hiệp rồi chuyển lịch sang COMPLETED.<br>7. Ứng dụng hiển thị kết quả buổi tập; nếu buổi tập lập kỷ lục mới, ứng dụng hiện hộp chúc mừng kèm giá trị cũ |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Tập tự do: ở bước 1 người dùng chọn Tập tự do, tự thêm bài từ thư viện, đặt tên buổi (mặc định "Tập tự do") và chọn ngày trong 30 ngày gần nhất; ứng dụng gửi kèm clientRequestId, không tạo hay đổi lịch nào.<br>2. Tập ít hiệp hơn dự kiến hoặc bỏ một bài: vẫn hợp lệ nếu còn ít nhất một bài có một hiệp; thêm bài ngoài kế hoạch thì bài phải đang hoạt động.<br>3. Số lần lặp ngoài 1 đến 1000, mức tạ ngoài 0 đến 999,99 kg, bài lặp trong cùng nhật ký, thời gian kết thúc trước bắt đầu: 400 VALIDATION_ERROR, không lưu gì.<br>4. Lịch ở ngày tương lai hoặc đã hủy: bị từ chối (409 INVALID_STATE).<br>5. Gửi lặp sau khi đã lưu thành công (bấm hai lần, mất phản hồi do mạng): 409 WORKOUT_ALREADY_LOGGED kèm workoutLogId để ứng dụng mở nhật ký đã có, không tạo bản ghi thứ hai.<br>6. Mất kết nối mạng: ứng dụng giữ dữ liệu đang nhập, báo lỗi và cho thử lại |
| 7 | Điều kiện sau | Có đúng một nhật ký gồm các bài và hiệp thực tế; lịch của buổi ở trạng thái COMPLETED; nếu lưu thất bại thì không có nhật ký hay thay đổi trạng thái nào |

**Cập nhật ở phiên bản v2 (đợt 5).** Việc ghi buổi tập được làm lại thành buổi tập trực tiếp gồm các bước sau.

1. Từ lịch ở trạng thái PLANNED của hôm nay, người dùng chọn Bắt đầu tập. Backend khóa dòng lịch, kiểm tra người dùng chưa có buổi đang tập, tạo buổi tập (`workout_sessions`) ở trạng thái IN_PROGRESS và lưu bản chụp các bài dự kiến để khôi phục được dù giáo án bị sửa sau đó. Phản hồi kèm kết quả buổi tập gần nhất của từng bài.
2. Với mỗi hiệp, người dùng nhập mức tạ và số lần lặp rồi đánh dấu hoàn thành; ứng dụng tự chạy đồng hồ nghỉ theo thời gian nghỉ của bài và lưu bản nháp cục bộ để khôi phục khi ứng dụng bị tắt.
3. Người dùng có thể tạm dừng (PAUSED), tiếp tục hoặc bỏ buổi tập (DISCARDED); thời gian tạm dừng được cộng dồn vào `total_paused_seconds`.
4. Khi chọn Hoàn thành, backend kiểm tra dữ liệu (số hiệp liên tục từ 1, số lần lặp 0 đến 1000, mức tạ 0 đến 999,99 kg, RPE 0 đến 10), chỉ tính các hiệp đã đánh dấu hoàn thành, tính thời lượng bằng thời điểm kết thúc trừ thời điểm bắt đầu và trừ thời gian tạm dừng, khối lượng bằng tổng mức tạ nhân số lần lặp, năng lượng ước tính theo MET (5,0 cho buổi sức mạnh, 7,0 khi từ một nửa thời lượng trở lên là bài cardio) nhân cân nặng và số giờ.
5. Trong một giao dịch, backend tạo nhật ký, chuyển lịch sang COMPLETED và cập nhật bảng kỷ lục cá nhân; ứng dụng hiển thị tổng kết kèm huy hiệu kỷ lục mới.

Các ngoại lệ chính là 409 `ACTIVE_SESSION_EXISTS` (kèm mã buổi đang tập), 409 `INVALID_STATE_TRANSITION`, 422 `VALIDATION_ERROR` chỉ rõ trường sai và 404 khi buổi tập không thuộc người dùng. Bắt đầu và kết thúc buổi tập gửi kèm tiêu đề `Idempotency-Key` nên gửi lặp trả lại kết quả cũ. Buổi tập tự do, sửa và xóa buổi đã ghi của v1 được gỡ: buổi tập chỉ phát sinh từ lịch. Phần "Luồng sự kiện chính" của bảng trên mô tả cách ghi của v1.

#### d. Kịch bản theo dõi kết quả tập luyện

Bảng: Đặc tả kịch bản Theo dõi kết quả tập luyện
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên kịch bản | Theo dõi kết quả tập luyện |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng rà soát quá trình tập: xem lịch sử, chỉnh lại buổi ghi sai, xem kỷ lục cá nhân, biểu đồ tiến bộ của từng bài, lịch tháng và chuỗi ngày tập |
| 4 | Điều kiện trước | Đã đăng nhập; đã ghi ít nhất một buổi tập |
| 5 | Luồng sự kiện chính | 1. Người dùng mở Lịch sử tập; hệ thống trả danh sách buổi đã ghi (phân trang), mới nhất trước, buổi tự do có nhãn "Tự do".<br>2. Người dùng chọn một buổi; hệ thống trả chi tiết các bài và từng hiệp, đánh dấu bài lập kỷ lục.<br>3. Người dùng mở màn Kỷ lục cá nhân; hệ thống tính lúc đọc mức tạ cao nhất, 1RM ước tính theo công thức Epley (hiệp không quá 12 lần) và số lần nhiều nhất với bài không tạ, mỗi bài kèm ngày đạt.<br>4. Người dùng mở một bài, mục Tiến bộ của bạn, chọn khoảng 30, 90 hoặc 365 ngày; hệ thống trả mỗi buổi một điểm (tạ cao nhất, 1RM ước tính, khối lượng, số lần, số hiệp) và ứng dụng vẽ biểu đồ.<br>5. Người dùng mở lịch tháng; hệ thống đếm theo ngày số buổi đã ghi và số lịch theo trạng thái, tính chuỗi ngày tập hiện tại và dài nhất.<br>6. Ứng dụng tô màu ngày đã tập, đánh dấu ngày còn lịch chờ và hiển thị thẻ chuỗi; người dùng chạm một ngày để xem các buổi của ngày đó |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Sửa buổi đã ghi sai: người dùng chọn Sửa ở chi tiết buổi, đổi bài, hiệp, ghi chú rồi lưu kèm revision; backend thay toàn bộ bài và hiệp, tăng revision và trả danh sách kỷ lục mới.<br>2. Xóa buổi ghi nhầm: người dùng chọn Xóa và xác nhận; backend xóa nhật ký, nếu là buổi theo lịch thì đưa lịch về SCHEDULED để có thể ghi lại.<br>3. revision lệch với bản hiện tại: 409 VERSION_CONFLICT kèm currentRevision, ứng dụng tải lại.<br>4. Khoảng ngày quá 366 ngày, tháng ngoài 2000-01 đến 2099-12: 400 VALIDATION_ERROR; buổi tập hoặc bài không tồn tại, của người khác: 404 NOT_FOUND.<br>5. Hôm nay chưa tập nhưng hôm qua có tập: chuỗi vẫn được giữ, ứng dụng nhắc "Tập hôm nay để giữ chuỗi"; hai buổi cùng ngày chỉ tính một ngày tập.<br>6. Chưa có dữ liệu: ứng dụng hiện trạng thái trống kèm nút Tập tự do |
| 7 | Điều kiện sau | Người dùng nắm được tiến bộ của mình; dữ liệu chỉ thay đổi khi người dùng sửa hoặc xóa buổi tập, khi đó kỷ lục, biểu đồ, lịch tháng và chuỗi ngày tập tự cập nhật ở lần xem sau vì được tính lúc đọc |

**Cập nhật ở phiên bản v2 (đợt 4 và 5).** Kỷ lục cá nhân được lưu trong bảng `personal_records` với ba loại: mức tạ lớn nhất (MAX_WEIGHT), số lần lặp nhiều nhất (MAX_REPS) và khối lượng lớn nhất của một hiệp (MAX_VOLUME); chỉ ghi khi vượt hẳn giá trị cũ, mỗi lần phá được thêm một bản ghi lịch sử (`personal_record_events`). Huy hiệu kỷ lục mới chỉ hiện khi đã có giá trị cũ để so sánh, tránh buổi đầu tiên toàn huy hiệu. Màn Tiến độ và Phân tích có bộ lọc Tuần này, Tháng này, 3 tháng; hiển thị tổng khối lượng, số buổi, thời lượng, phần trăm quá tải tăng dần so với kỳ trước (bỏ trống nếu kỳ trước bằng 0), phân bổ khối lượng theo Đẩy, Kéo, Chân dựa trên kiểu vận động của bài, và ma trận phục hồi nhóm cơ. Mức phục hồi bằng số giờ từ lần tập gần nhất chia cho 72 giờ với nhóm lớn (ngực, lưng, đùi trước, đùi sau, mông) hoặc 48 giờ với nhóm còn lại, chia ba trạng thái đang hồi phục, hồi phục một phần và sẵn sàng. Lịch tháng và chuỗi ngày tập được giữ như v1.

### 2.3.2. Nhóm chức năng sức khỏe và dinh dưỡng

Công việc dinh dưỡng bắt đầu từ việc thiết lập hồ sơ sức khỏe để có mục tiêu năng lượng, sau đó người dùng lập thực đơn hằng ngày theo mục tiêu đó và theo dõi cân nặng để đánh giá hiệu quả.

#### a. Kịch bản thiết lập hồ sơ sức khỏe và mục tiêu dinh dưỡng

Bảng: Đặc tả kịch bản Thiết lập hồ sơ sức khỏe và mục tiêu dinh dưỡng
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên kịch bản | Thiết lập hồ sơ sức khỏe và mục tiêu dinh dưỡng |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng nhập hoặc cập nhật thông tin cơ thể và mục tiêu; hệ thống tính BMI, BMR, TDEE, lượng kcal và macro mục tiêu mỗi ngày |
| 4 | Điều kiện trước | Đã đăng nhập |
| 5 | Luồng sự kiện chính | 1. Người dùng mở màn Hồ sơ sức khỏe (người dùng chưa có hồ sơ được ứng dụng tự chuyển tới màn này ở lần đăng nhập đầu tiên).<br>2. Người dùng nhập giới tính, ngày sinh, chiều cao, cân nặng, mức vận động và mục tiêu (giảm cân, duy trì, tăng cơ), chọn Lưu.<br>3. Backend kiểm tra dữ liệu và tính tuổi theo múi giờ người dùng.<br>4. Backend tính BMI, BMR theo công thức Mifflin-St Jeor, TDEE bằng BMR nhân hệ số vận động, kcal mục tiêu (giảm cân trừ 500, tăng cơ cộng 300) và lượng protein, carbohydrate, chất béo.<br>5. Backend lưu hồ sơ và mục tiêu dinh dưỡng trong cùng một giao dịch.<br>6. Ứng dụng hiển thị các chỉ số kèm đơn vị; mục tiêu này được dùng cho thực đơn, dashboard và trợ lý AI |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Thiếu trường hoặc giá trị ngoài khoảng (tuổi 18 đến 80, chiều cao 100 đến 250 cm, cân nặng 30 đến 300 kg): 400 VALIDATION_ERROR, không lưu gì.<br>2. kcal mục tiêu thấp hơn ngưỡng an toàn (giá trị lớn hơn giữa BMR và 1.200 kcal với nữ, 1.500 kcal với nam): hệ thống dùng ngưỡng và trả cờ kcalFloorApplied để ứng dụng giải thích.<br>3. Người dùng đổi mục tiêu: toàn bộ mục tiêu được tính lại khi lưu.<br>4. Lưu thất bại: giao dịch hoàn tác, hồ sơ mới không đi cùng mục tiêu cũ |
| 7 | Điều kiện sau | Hồ sơ và mục tiêu dinh dưỡng được cập nhật đồng bộ; mục tiêu chỉ thay đổi khi người dùng lưu lại hồ sơ |

**Cập nhật ở phiên bản v2 (đợt 4).** Hồ sơ được nhập qua onboarding 11 bước (tên gọi, mục tiêu, giới tính, giới tính dùng để tính, ngày sinh, chiều cao, cân nặng hiện tại, cân nặng mục tiêu, mức vận động, kinh nghiệm tập, xác nhận) và lưu nháp cục bộ để thoát giữa chừng không mất dữ liệu. Công thức tính theo đúng SRS: Mifflin-St Jeor, hệ số vận động, điều chỉnh theo mục tiêu và chia macro, dùng số thập phân và chỉ làm tròn HALF_UP ở bước cuối. Khác v1, hệ thống không tự nâng calories lên ngưỡng tối thiểu: tuổi dưới 18 trả INCOMPLETE với lý do `UNSUPPORTED_AGE`, thiếu giới tính dùng để tính trả `CALCULATION_SEX_REQUIRED`, calories dưới 1.200 trả `CALORIES_BELOW_SAFETY_THRESHOLD` và carb âm trả `INVALID_MACRO_RESULT`; khi đó vẫn trả BMI, còn BMR, TDEE và mục tiêu để trống và ứng dụng giải thích lý do. Việc tạo hồ sơ, bản ghi cân nặng đầu tiên và mục tiêu dinh dưỡng nằm trong một giao dịch. Ứng dụng không tự tính chỉ số, mọi giá trị lấy từ backend.

#### b. Kịch bản lập thực đơn ngày

Bảng: Đặc tả kịch bản Lập thực đơn ngày
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên kịch bản | Lập thực đơn ngày |
| 2 | Tác nhân | Người dùng; Dịch vụ AI (tác nhân hỗ trợ, khi chọn gợi ý bằng AI) |
| 3 | Mô tả | Người dùng xây dựng thực đơn các bữa của một ngày từ danh mục món Việt, tự chọn món hoặc áp dụng bản nháp do AI gợi ý, sao cho tổng dinh dưỡng sát với mục tiêu |
| 4 | Điều kiện trước | Đã đăng nhập; nên có hồ sơ sức khỏe để có mục tiêu (bắt buộc với cách dùng AI) |
| 5 | Luồng sự kiện chính | 1. Người dùng mở tab Dinh dưỡng, mục Thực đơn, chọn ngày (mặc định hôm nay).<br>2. Hệ thống hiển thị bốn bữa (sáng, trưa, tối, phụ), các món đã có, tổng dinh dưỡng, mục tiêu và phần còn lại.<br>3. Người dùng chọn một bữa và chọn Thêm món.<br>4. Người dùng tìm món theo từ khóa (không phân biệt dấu), lọc theo danh mục hoặc vùng miền, xem kcal, protein, carbohydrate, chất béo trên một khẩu phần và chọn món.<br>5. Người dùng nhập số khẩu phần và xác nhận.<br>6. Backend kiểm tra món còn hoạt động, tạo thực đơn của ngày nếu chưa có, lưu mục món cùng bản chụp tên và dinh dưỡng của món, tính lại tổng ngày.<br>7. Ứng dụng cập nhật tổng và phần còn lại; người dùng lặp lại các bước 3 đến 6 cho các bữa khác cho đến khi thực đơn đủ |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Nhờ AI gợi ý: ở bước 3 người dùng chọn AI gợi ý thực đơn ở thẻ Huấn luyện viên AI, chọn số bữa (3 hoặc 4), các bữa cần gợi ý và món không ăn (tùy chọn). Backend lọc khoảng 60 món ứng viên, gọi AI sinh thực đơn dạng JSON, kiểm tra mã món và khẩu phần 0,5 đến 3, tự tính tổng dinh dưỡng từ dữ liệu món và chỉnh khẩu phần nếu lệch mục tiêu quá 15%. Người dùng xem bản nháp rồi chọn Áp dụng; trong một giao dịch, backend thêm từng món qua đúng chức năng thêm món và đánh dấu gợi ý đã áp dụng.<br>2. Gợi ý bằng AI: áp dụng lần thứ hai trả 409 SUGGESTION_ALREADY_APPLIED; có món bị ẩn trước khi áp dụng trả 422 FOOD_INACTIVE và không thêm món nào; hết lượt hoặc AI lỗi xử lý như khi gợi ý giáo án.<br>3. Sửa khẩu phần hoặc đổi bữa: hệ thống tính lại từ bản chụp cũ; xóa món: hệ thống xóa mục và tính lại tổng.<br>4. Số khẩu phần không lớn hơn 0 hoặc lớn hơn 20, ngày quá 7 ngày tới: 400 VALIDATION_ERROR; món đã bị ẩn: 422 FOOD_INACTIVE; ngày đã có 100 mục: 422 MEAL_PLAN_LIMIT.<br>5. Không tìm thấy món: danh sách rỗng, ứng dụng cho đổi từ khóa.<br>6. Chưa có hồ sơ: vẫn thêm món được nhưng không có mục tiêu và phần còn lại, ứng dụng nhắc hoàn thiện hồ sơ.<br>7. Tổng vượt mục tiêu: vẫn lưu, phần còn lại hiển thị số âm |
| 7 | Điều kiện sau | Thực đơn và tổng dinh dưỡng của ngày phản ánh đúng các món đã chọn; sửa danh mục món sau này không làm đổi các mục đã ghi; AI không tự ghi thực đơn, thực đơn chỉ đổi khi người dùng áp dụng |

**Kế hoạch đợt 6 (đã thiết kế, chưa xây dựng).** Thực đơn được làm lại thành nhật ký bữa ăn: người dùng thêm món theo số khẩu phần hoặc theo gam (`inputUnit` là GRAM, khối lượng 0,1 đến 5.000 g, quy ra số khẩu phần làm tròn ba chữ số thập phân và không quá 20); món không có khối lượng khẩu phần trả 422 `GRAM_NOT_SUPPORTED` và ứng dụng ẩn lựa chọn gam. Phản hồi thực đơn trả mục tiêu, phần đã ăn, phần còn lại (có thể âm) và danh sách cảnh báo (`CALORIES_OVER` khi vượt mục tiêu calories, `PROTEIN_OVER`, `CARBS_OVER`, `FAT_OVER` khi vượt quá 110 phần trăm mục tiêu macro); cảnh báo không chặn việc ghi. Bản chụp mục tiêu của ngày được lưu để ngày cũ không đổi theo mục tiêu mới. Mẫu thực đơn (lưu và áp dụng theo kiểu gộp) là phần tùy chọn, có thể cắt nếu thiếu thời gian.

#### c. Kịch bản theo dõi cân nặng

Bảng: Đặc tả kịch bản Theo dõi cân nặng
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên kịch bản | Theo dõi cân nặng |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng ghi số đo cân nặng theo ngày, xem biểu đồ thay đổi và cập nhật lại mục tiêu dinh dưỡng khi cân nặng thay đổi |
| 4 | Điều kiện trước | Đã đăng nhập |
| 5 | Luồng sự kiện chính | 1. Người dùng mở màn Cân nặng trong tab Sức khỏe; hệ thống trả các số đo 90 ngày gần nhất và ứng dụng vẽ biểu đồ.<br>2. Người dùng chọn ngày (không ở tương lai), nhập cân nặng và ghi chú tùy chọn.<br>3. Backend kiểm tra dữ liệu; nếu ngày đó chưa có số đo thì tạo mới (201), nếu đã có thì ghi đè (200).<br>4. Ứng dụng vẽ lại biểu đồ.<br>5. Ứng dụng hỏi người dùng có muốn cập nhật hồ sơ và tính lại mục tiêu theo cân nặng mới không.<br>6. Người dùng đồng ý; ứng dụng cập nhật hồ sơ sức khỏe với cân nặng mới và hiển thị mục tiêu mới |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Người dùng không đồng ý cập nhật hồ sơ: hồ sơ và mục tiêu giữ nguyên.<br>2. Ghi số đo và cập nhật hồ sơ là hai thao tác có thể thành công hoặc thất bại riêng, ứng dụng báo đúng phần đã lưu.<br>3. Ngày ở tương lai, cân nặng ngoài 30 đến 300 kg hoặc ghi chú quá 500 ký tự: 400 VALIDATION_ERROR.<br>4. Xóa số đo nhập nhầm: trả 204 và biểu đồ được vẽ lại.<br>5. Khoảng ngày xem quá 366 ngày: 400 VALIDATION_ERROR |
| 7 | Điều kiện sau | Mỗi ngày có tối đa một số đo; mục tiêu dinh dưỡng chỉ thay đổi khi người dùng đồng ý cập nhật hồ sơ |

**Cập nhật ở phiên bản v2 (đợt 4).** Ghi cân nặng dùng PUT theo ngày (`PUT /weight-logs/{loggedDate}`): trả 201 khi tạo mới, 200 khi đã có, gửi lặp cùng nội dung không làm đổi thời điểm cập nhật. Nếu ngày ghi là ngày mới nhất và đã có hồ sơ, backend tự đồng bộ cân nặng hiện tại và tính lại BMI, BMR, TDEE; mục tiêu dinh dưỡng không đổi. Vì vậy bước hỏi người dùng có muốn cập nhật hồ sơ ở bảng trên không còn trong v2. Biểu đồ xu hướng lấy 7, 14 hoặc 30 ngày.

### 2.3.3. Nhóm chức năng trợ lý AI

Ngoài vai trò gợi ý trong các công việc ở hai nhóm trên, trợ lý AI có hai công việc riêng: trả lời câu hỏi của người dùng và chủ động nhắc nhở, đánh giá quá trình.

#### a. Kịch bản hỏi đáp với chatbot AI

Bảng: Đặc tả kịch bản Hỏi đáp với chatbot AI
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên kịch bản | Hỏi đáp với chatbot AI |
| 2 | Tác nhân | Người dùng; Dịch vụ AI (tác nhân hỗ trợ) |
| 3 | Mô tả | Người dùng hỏi bằng tiếng Việt về luyện tập và dinh dưỡng và nhận câu trả lời dựa trên dữ liệu của chính mình và kho tri thức có trích nguồn |
| 4 | Điều kiện trước | Đã đăng nhập; chức năng AI đang bật; chưa vượt giới hạn sử dụng |
| 5 | Luồng sự kiện chính | 1. Người dùng mở tab AI Coach, chọn hội thoại cũ hoặc tạo hội thoại mới.<br>2. Người dùng nhập câu hỏi và chọn Gửi; ứng dụng gửi câu hỏi kèm mã yêu cầu clientRequestId.<br>3. Backend kiểm tra quyền với hội thoại, độ dài câu hỏi, tần suất và yêu cầu trùng, rồi lưu câu hỏi ở trạng thái PROCESSING.<br>4. Backend tổng hợp ngữ cảnh: hồ sơ và mục tiêu, thực đơn hôm nay, các buổi tập gần đây, lịch 7 ngày tới và tối đa 10 tin nhắn trước đó.<br>5. Backend truy xuất kho tri thức, lấy tối đa 5 đoạn liên quan đủ ngưỡng tương đồng.<br>6. Backend gửi ngữ cảnh và các đoạn tri thức tới dịch vụ AI; dịch vụ AI gọi Gemini và trả câu trả lời.<br>7. Backend giữ lại các trích dẫn hợp lệ, thêm mục "Nguồn tham khảo", lưu câu trả lời và chuyển yêu cầu sang SUCCEEDED.<br>8. Ứng dụng hiển thị câu trả lời; người dùng có thể hỏi tiếp trong cùng hội thoại |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Câu hỏi rỗng hoặc quá 2.000 ký tự: 400 VALIDATION_ERROR, không gọi AI.<br>2. Quá 5 lần gọi mỗi phút hoặc hết 50 lượt gọi AI mỗi ngày: 429 RATE_LIMITED kèm thời gian chờ; AI bị tắt: 503 AI_DISABLED.<br>3. AI quá 30 giây: 504 AI_TIMEOUT; dịch vụ AI lỗi: 502 AI_UPSTREAM_ERROR. Câu hỏi vẫn được giữ, ứng dụng hiển thị nút Thử lại; thử lại với cùng clientRequestId không tạo câu hỏi mới.<br>4. Hội thoại đang có câu khác chờ trả lời: 409 AI_REQUEST_IN_PROGRESS.<br>5. Truy xuất kho tri thức lỗi hoặc không có đoạn nào đủ ngưỡng: vẫn trả lời như khi không có RAG, không có mục nguồn tham khảo.<br>6. Câu hỏi về bệnh lý hoặc chấn thương: chatbot không chẩn đoán, khuyên dừng bài gây đau và gặp chuyên gia y tế |
| 7 | Điều kiện sau | Câu hỏi và câu trả lời được lưu trong hội thoại để xem lại; chatbot không thay đổi hồ sơ, giáo án, lịch hay thực đơn |

**Kế hoạch đợt 6 (đã thiết kế, chưa xây dựng).** Trước khi đọc dữ liệu cá nhân, backend kiểm tra trạng thái đồng ý (`ai_consent_settings`, mặc định DISABLED kể cả tài khoản cũ, phiên bản đồng ý v1.0). Khi chưa đồng ý, trợ lý chỉ dùng kiến thức chung: lời nhắc không chứa hồ sơ, thực đơn, lịch tập hay cân nặng; cuộc hội thoại yêu cầu chế độ cá nhân hóa bị hạ về chế độ kiến thức chung; mỗi tin nhắn được xử lý theo trạng thái đồng ý tại thời điểm gửi và phản hồi có trường `mode` để ứng dụng hiện biểu ngữ khi chế độ thay đổi. Thu hồi đồng ý có hiệu lực ở yêu cầu kế tiếp và mọi thay đổi đều được ghi lịch sử.

#### b. Kịch bản nhận nhắc nhở và đánh giá quá trình

Bảng: Đặc tả kịch bản Nhận nhắc nhở và đánh giá quá trình
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên kịch bản | Nhận nhắc nhở và đánh giá quá trình |
| 2 | Tác nhân | Người dùng; Dịch vụ AI (tác nhân hỗ trợ) |
| 3 | Mô tả | Ở đầu tab Lịch tập và tab Thực đơn, người dùng nhận nhắc nhở tính bằng quy tắc và nhận xét của AI về quá trình tập luyện hoặc ăn uống |
| 4 | Điều kiện trước | Đã đăng nhập; đã có hồ sơ sức khỏe; với tập luyện cần có giáo án đang dùng, với thực đơn cần đang xem hôm nay và đã có món |
| 5 | Luồng sự kiện chính | 1. Người dùng mở tab Lịch tập hoặc tab Thực đơn; ứng dụng gọi API nhắc nhở và đánh giá của lĩnh vực tương ứng.<br>2. Backend tự lấy dữ liệu của người dùng (hồ sơ, mục tiêu, 28 ngày tập gần nhất, giáo án đang dùng, thực đơn hôm nay và 7 ngày gần nhất).<br>3. Backend tính tối đa 3 nhắc nhở bằng quy tắc: buổi hôm nay chưa tập, số buổi bỏ lỡ trong 7 ngày, chuỗi ngày tập, kỷ lục mới, chưa xếp lịch tuần tới; với thực đơn: bữa chưa có món theo giờ, thiếu hay vượt kcal quá 10%, protein dưới 80% mục tiêu.<br>4. Nếu hôm nay chưa có đánh giá, backend gọi AI sinh đánh giá ngắn (tóm tắt và tối đa 3 ý) theo khuôn JSON và lưu lại.<br>5. Ứng dụng hiển thị thẻ Huấn luyện viên AI gồm nhắc nhở và đánh giá.<br>6. Người dùng làm theo nhắc nhở (ví dụ mở buổi tập hôm nay, thêm món cho bữa còn trống) hoặc chọn Đánh giá lại để AI viết lại đánh giá |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Chưa có hồ sơ sức khỏe: 409 PROFILE_REQUIRED, thẻ mời người dùng điền hồ sơ.<br>2. Chưa có giáo án đang dùng hoặc ngày đang xem chưa có món: không gọi AI, thẻ hiện nút AI gợi ý giáo án hoặc AI gợi ý thực đơn (dẫn sang kịch bản xây dựng giáo án hoặc lập thực đơn).<br>3. Mở lại tab trong cùng ngày: trả đánh giá đã lưu, không gọi AI và không tốn lượt.<br>4. AI lỗi, hết hạn mức hoặc bị tắt: vẫn hiện nhắc nhở, phần đánh giá rỗng kèm mã lỗi.<br>5. Đánh giá lại quá 2 lần trong ngày: 429 AI_REFRESH_LIMIT |
| 7 | Điều kiện sau | Mỗi lĩnh vực có tối đa một đánh giá thành công được dùng lại trong ngày; không có dữ liệu giáo án, lịch hay thực đơn nào bị thay đổi |

**Kế hoạch đợt 6 (đã thiết kế, chưa xây dựng).** Khi chưa đồng ý dùng dữ liệu, danh sách khuyến nghị hằng ngày trả rỗng với cờ cá nhân hóa tắt và hệ thống không sinh thông báo AI cá nhân. Nhắc nhở dựa trên quy tắc được gắn với trung tâm thông báo: nhắc lịch tập trước giờ tập một tiếng (17 giờ nếu lịch không có giờ) nếu thông báo lịch tập được bật và ngoài khoảng giờ yên lặng 22 giờ đến 7 giờ, nhắc uống nước tối đa một lần mỗi ngày lúc 10 giờ, thông báo tiến độ khi buổi tập có kỷ lục. Thông báo chỉ nằm trong ứng dụng, có khóa chống trùng và không dùng đẩy từ máy chủ.
