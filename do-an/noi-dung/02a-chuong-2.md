# CHƯƠNG II: PHÂN TÍCH VÀ THIẾT KẾ HỆ THỐNG VIEGYM

## 2.1. Khảo sát yêu cầu hệ thống

### 2.1.1. Mục tiêu và phạm vi

Mục tiêu của hệ thống VieGym là giúp người dùng cá nhân quản lý việc luyện tập và ăn uống trên điện thoại Android theo một chuỗi liền mạch: xác định mục tiêu, lập kế hoạch, ghi nhận kết quả thực tế, xem tổng quan và nhận gợi ý từ trợ lý AI. Hệ thống gồm bốn thành phần: ứng dụng Android viết bằng Flutter dành cho người dùng, máy chủ backend Spring Boot lưu dữ liệu vào PostgreSQL, dịch vụ `ai-service` viết bằng FastAPI để gọi mô hình Gemini, và trang quản trị React dành cho quản trị viên.

Phạm vi của bản MVP được em chốt trong tài liệu phạm vi MVP và đóng băng tính năng ở ngày thứ 15 của quá trình thực hiện; sau đó phạm vi được mở rộng thêm bốn đợt (v1.1 đến v1.4). Các chức năng thuộc phạm vi gồm:

- Chức năng bắt buộc: đăng ký, đăng nhập, đăng xuất; hồ sơ sức khỏe; tính BMI, BMR, TDEE, calories và macro mục tiêu; thư viện bài tập; giáo án cơ bản và lịch tập theo tuần; ghi nhận buổi tập và xem lịch sử; tìm món ăn Việt Nam và lập thực đơn theo ngày; dashboard tổng hợp; chatbot AI tiếng Việt có ngữ cảnh và lưu hội thoại.
- Chức năng hỗ trợ: theo dõi cân nặng và biểu đồ đơn giản; đặt lại mật khẩu; trang quản trị bài tập, món ăn và người dùng.
- Chức năng mở rộng sau MVP: tập tự do, sửa và xóa buổi tập đã ghi, kỷ lục cá nhân và biểu đồ tiến bộ (v1.1); lịch tháng và chuỗi ngày tập (v1.2); nhắc nhở, đánh giá quá trình và gợi ý giáo án, thực đơn bằng AI, kho tri thức RAG cho chatbot, thư viện 1.327 bài tập (v1.3); xóa giáo án và 12 giáo án mẫu (v1.4).

Các nội dung nằm ngoài phạm vi và không được xây dựng gồm: đăng nhập bằng Google, thông báo nhắc lịch (kể cả thông báo đẩy), nhận diện món ăn bằng ảnh, phân tích tư thế bằng camera, đồng bộ thiết bị sức khỏe, thanh toán, tự huấn luyện mô hình AI riêng, AI tự điều chỉnh giáo án định kỳ và gợi ý thực đơn nhiều ngày. Lịch tập cũng chưa có trạng thái bị bỏ lỡ: lịch đã qua mà chưa tập vẫn ở trạng thái đã lên lịch. Những mục này chỉ được nhắc lại ở phần hướng phát triển.

Hệ thống có ba nhóm tác nhân là Khách, Người dùng và Quản trị viên, cùng hai hệ thống bên ngoài là dịch vụ AI (nhà cung cấp mô hình Gemini) và dịch vụ email dùng để gửi mã đặt lại mật khẩu.

### 2.1.2. Quy trình nghiệp vụ

Quy trình nghiệp vụ chính của người dùng bắt đầu từ việc tạo tài khoản. Sau khi đăng ký, người dùng đăng nhập và được chuyển sang màn hình hồ sơ sức khỏe nếu chưa có hồ sơ. Tại đây người dùng nhập giới tính, ngày sinh, chiều cao, cân nặng, mức vận động và mục tiêu (giảm cân, duy trì hoặc tăng cơ). Backend kiểm tra dữ liệu rồi tính BMI, BMR theo công thức Mifflin-St Jeor, TDEE theo hệ số vận động, calories mục tiêu và ba chỉ tiêu macro (protein, carbohydrate, chất béo), sau đó lưu hồ sơ và mục tiêu trong cùng một giao dịch.

Với mục tiêu đã có, người dùng chọn một giáo án mẫu để sao chép thành giáo án riêng hoặc tự tạo giáo án, kích hoạt giáo án đang dùng rồi lập lịch tập theo tuần bằng cách gắn các buổi của giáo án vào từng ngày. Đến ngày tập, người dùng mở lịch, nhập số lần lặp và mức tạ thực tế của từng hiệp rồi hoàn thành buổi tập. Backend lưu nhật ký và chuyển lịch sang trạng thái hoàn thành trong một giao dịch. Người dùng cũng có thể ghi một buổi tập tự do không gắn lịch, sửa hoặc xóa buổi đã ghi; từ các buổi đã ghi, hệ thống tính kỷ lục cá nhân, biểu đồ tiến bộ theo bài, lịch tháng và chuỗi ngày tập ngay lúc đọc. Nếu chưa có giáo án đang dùng, người dùng có thể nhờ AI soạn bản nháp giáo án theo số buổi, dụng cụ và thời lượng rồi chỉnh sửa và lưu như giáo án tự tạo. Song song với việc tập, người dùng tìm món ăn Việt Nam trong danh mục, thêm vào các bữa trong ngày kèm số khẩu phần; backend tự tính tổng dinh dưỡng và so sánh với mục tiêu. Với ngày còn trống bữa, người dùng có thể nhờ AI gợi ý thực đơn và bấm Áp dụng để thêm các món vào thực đơn. Người dùng cũng có thể ghi cân nặng theo ngày để theo dõi biểu đồ.

Màn hình dashboard tổng hợp hồ sơ, dinh dưỡng đã ghi trong ngày và tiến độ tập trong tuần. Từ đó người dùng có thể hỏi chatbot AI; backend tự tổng hợp ngữ cảnh của đúng tài khoản cùng các đoạn tri thức liên quan gửi cho dịch vụ AI, chatbot chỉ tư vấn và không tự thay đổi giáo án hay thực đơn. Ở đầu tab Lịch tập và tab Thực đơn, hệ thống hiển thị nhắc nhở tính bằng quy tắc và đánh giá quá trình do AI viết, lưu lại một lần mỗi ngày. Người dùng tự quyết định điều chỉnh kế hoạch và quay lại các bước lập lịch hoặc lập thực đơn.

Ở phía quản trị, quản trị viên đăng nhập trang quản trị để quản lý danh mục bài tập và món ăn dùng chung, đồng thời khóa hoặc mở khóa tài khoản người dùng. Quản trị viên không có chức năng nào để đọc hồ sơ, nhật ký tập, thực đơn, cân nặng hay hội thoại AI của người dùng.

Sơ đồ dưới đây mô tả quy trình nghiệp vụ tổng quát nêu trên.

![Hình: Sơ đồ quy trình nghiệp vụ của hệ thống VieGym](diagrams/quy-trinh-nghiep-vu.png)

### 2.1.3. Yêu cầu chức năng

Từ phạm vi trên, em tổng hợp các yêu cầu chức năng thành bảng sau. Mã chức năng (CN) được dùng xuyên suốt các phần phân tích và thiết kế tiếp theo.

Bảng: Danh sách yêu cầu chức năng
| Mã | Tên chức năng | Mô tả | Tác nhân |
|---|---|---|---|
| CN01 | Đăng ký | Tạo tài khoản vai trò người dùng bằng họ tên, email và mật khẩu | Khách |
| CN02 | Đăng nhập | Xác thực email và mật khẩu, cấp access token và refresh token; hỗ trợ làm mới phiên tự động | Khách, Quản trị viên |
| CN03 | Đăng xuất | Thu hồi phiên đăng nhập hiện tại | Người dùng, Quản trị viên |
| CN04 | Quên mật khẩu | Gửi mã đặt lại gồm 6 chữ số qua email | Khách, Dịch vụ Email |
| CN05 | Đặt lại mật khẩu | Nhập email, mã và mật khẩu mới; thu hồi mọi phiên cũ | Khách |
| CN06 | Cập nhật hồ sơ sức khỏe | Lưu giới tính, ngày sinh, chiều cao, cân nặng, mức vận động, mục tiêu | Người dùng |
| CN07 | Tính và xem chỉ số | Tính BMI, BMR, TDEE, calories và macro mục tiêu; hiển thị trong hồ sơ | Người dùng |
| CN08 | Tìm kiếm và lọc bài tập | Tìm theo từ khóa, lọc theo nhóm cơ, dụng cụ, độ khó trong thư viện 1.327 bài | Người dùng |
| CN09 | Xem chi tiết bài tập | Xem hướng dẫn, lỗi thường gặp, hình minh họa kèm nguồn | Người dùng |
| CN10 | Xem giáo án | Xem 12 giáo án mẫu và giáo án của mình, chi tiết từng buổi | Người dùng |
| CN11 | Tạo giáo án từ mẫu | Sao chép giáo án mẫu thành giáo án riêng | Người dùng |
| CN12 | Tạo và sửa giáo án riêng | Tạo giáo án gồm các buổi, bài, số hiệp, số lần lặp, thời gian nghỉ; sửa có kiểm tra phiên bản | Người dùng |
| CN13 | Kích hoạt giáo án | Đặt một giáo án làm giáo án đang dùng, tự tắt giáo án trước đó | Người dùng |
| CN14 | Xóa giáo án | Xóa hẳn giáo án chưa có lịch; xóa mềm giáo án đã có lịch và hủy các lịch chưa tập, giữ nguyên lịch sử | Người dùng |
| CN15 | Xem lịch tập tuần | Xem các buổi tập đã lên lịch trong tuần | Người dùng |
| CN16 | Xem lịch tháng và chuỗi ngày tập | Xem số buổi đã ghi, lịch còn chờ theo từng ngày trong tháng; chuỗi ngày tập hiện tại và dài nhất | Người dùng |
| CN17 | Tạo lịch tập | Gắn một buổi của giáo án vào một ngày, giờ tùy chọn | Người dùng |
| CN18 | Dời lịch tập | Đổi ngày, giờ, ghi chú của lịch còn ở trạng thái đã lên lịch | Người dùng |
| CN19 | Hủy lịch tập | Chuyển lịch sang trạng thái đã hủy | Người dùng |
| CN20 | Ghi buổi tập theo lịch | Nhập reps và mức tạ từng hiệp, hoàn thành buổi tập, lưu nhật ký | Người dùng |
| CN21 | Ghi buổi tập tự do | Ghi buổi tập không gắn lịch với tên buổi, ngày tập (tối đa 30 ngày trước) và các bài tự chọn | Người dùng |
| CN22 | Sửa hoặc xóa buổi tập đã ghi | Sửa bài, hiệp, ghi chú, giờ tập có kiểm tra phiên bản; xóa buổi tập, lịch liên quan quay về trạng thái đã lên lịch | Người dùng |
| CN23 | Xem lịch sử tập | Xem danh sách và chi tiết các buổi đã hoàn thành, kèm kỷ lục lập được trong buổi | Người dùng |
| CN24 | Xem kỷ lục cá nhân | Xem mức tạ cao nhất, 1RM ước tính và số lần nhiều nhất của từng bài | Người dùng |
| CN25 | Xem biểu đồ tiến bộ | Xem biểu đồ tạ cao nhất, 1RM ước tính, khối lượng, số lần của một bài theo khoảng ngày | Người dùng |
| CN26 | Tìm kiếm món ăn | Tìm món Việt Nam theo từ khóa, danh mục, vùng; xem dinh dưỡng một khẩu phần | Người dùng |
| CN27 | Xem thực đơn ngày | Xem các bữa, tổng dinh dưỡng, mục tiêu và phần còn lại của một ngày | Người dùng |
| CN28 | Thêm món vào thực đơn | Chọn ngày, bữa, món và số khẩu phần | Người dùng |
| CN29 | Sửa khẩu phần hoặc đổi bữa | Cập nhật số khẩu phần hoặc loại bữa của một mục | Người dùng |
| CN30 | Xóa món khỏi thực đơn | Xóa một mục và tính lại tổng | Người dùng |
| CN31 | Ghi cân nặng | Ghi cân nặng theo ngày, cùng ngày thì thay thế bản ghi cũ | Người dùng |
| CN32 | Xem lịch sử và biểu đồ cân nặng | Xem danh sách số đo và biểu đồ theo thời gian | Người dùng |
| CN33 | Xóa số đo cân nặng | Xóa một bản ghi của mình | Người dùng |
| CN34 | Xem dashboard | Tổng hợp sức khỏe, dinh dưỡng trong ngày, tiến độ tập trong tuần và chuỗi ngày tập | Người dùng |
| CN35 | Hỏi chatbot AI | Gửi câu hỏi tiếng Việt, nhận phản hồi theo ngữ cảnh và kho tri thức (có ghi nguồn), thử lại khi lỗi | Người dùng, Dịch vụ AI |
| CN36 | Xem hội thoại AI | Xem danh sách hội thoại và lịch sử tin nhắn đã lưu | Người dùng |
| CN37 | Xem nhắc nhở và đánh giá quá trình | Xem nhắc nhở tính bằng quy tắc và đánh giá của AI về tập luyện, thực đơn; đánh giá lại tối đa 2 lần mỗi ngày | Người dùng, Dịch vụ AI |
| CN38 | AI gợi ý giáo án | Nhận bản nháp giáo án theo số buổi mỗi tuần, dụng cụ, thời lượng; chỉnh rồi lưu | Người dùng, Dịch vụ AI |
| CN39 | AI gợi ý thực đơn | Nhận bản nháp thực đơn cả ngày hoặc từng bữa, có thể loại món không ăn; áp dụng vào thực đơn | Người dùng, Dịch vụ AI |
| CN40 | Xem tổng quan quản trị | Xem thống kê số lượng người dùng, bài tập, món ăn và tình trạng hệ thống | Quản trị viên |
| CN41 | Quản lý bài tập | Xem danh sách (kể cả bài đã ẩn), thêm, sửa, ẩn hoặc hiện bài tập | Quản trị viên |
| CN42 | Quản lý món ăn | Xem danh sách (kể cả món đã ẩn), thêm, sửa, ẩn hoặc hiện món ăn | Quản trị viên |
| CN43 | Quản lý người dùng | Tìm tài khoản, khóa kèm lý do, mở khóa | Quản trị viên |

Trong bảng trên, việc làm mới phiên (refresh token) là chức năng hỗ trợ kỹ thuật được ứng dụng tự gọi khi access token hết hạn nên em gộp vào CN02 thay vì tách thành chức năng riêng.

### 2.1.4. Yêu cầu phi chức năng

Các yêu cầu phi chức năng dưới đây được em lấy từ quy tắc nghiệp vụ và hợp đồng API đã chốt, đồng thời đối chiếu với mã nguồn backend.

Bảng: Danh sách yêu cầu phi chức năng
| Mã | Nhóm | Yêu cầu |
|---|---|---|
| PCN01 | Bảo mật xác thực | Mật khẩu dài 8 đến 72 ký tự, có ít nhất một chữ cái và một chữ số, được băm bằng BCrypt; access token JWT có hạn 15 phút, refresh token ngẫu nhiên hạn 30 ngày, lưu dạng băm và xoay vòng sau mỗi lần làm mới |
| PCN02 | Bảo mật xác thực | Đăng nhập sai không cho biết sai email hay sai mật khẩu; đăng nhập sai quá 5 lần mỗi email hoặc 20 lần mỗi IP trong 15 phút thì bị chặn tạm thời với mã 429 |
| PCN03 | Bảo mật dữ liệu | Backend lấy định danh người dùng từ access token, không nhận từ request; tài nguyên không thuộc người dùng trả về 404 như không tồn tại |
| PCN04 | Phân quyền | Mọi API quản trị yêu cầu vai trò ADMIN, đọc từ cơ sở dữ liệu ở mỗi request; không có API nâng quyền; quản trị viên không có API đọc dữ liệu cá nhân của người dùng |
| PCN05 | Bảo mật AI | Khóa API của nhà cung cấp AI chỉ nằm ở máy chủ; `ai-service` chỉ nhận yêu cầu có khóa nội bộ riêng và không truy cập cơ sở dữ liệu; ngữ cảnh gửi đi không chứa email, tên đầy đủ hay token; kho tri thức RAG chỉ chứa tài liệu công khai, không chứa dữ liệu cá nhân |
| PCN06 | Chống lạm dụng | Quên mật khẩu giới hạn 3 yêu cầu mỗi email mỗi giờ và 10 yêu cầu mỗi IP trong 15 phút; mã đặt lại hạn 15 phút, dùng một lần, sai tối đa 5 lần; chatbot tối đa 5 câu mỗi phút; mỗi người dùng tối đa 50 lượt gọi AI mỗi ngày tính chung cho chatbot, đánh giá và gợi ý; đánh giá lại tối đa 2 lần và gợi ý tối đa 3 lần mỗi ngày cho mỗi lĩnh vực |
| PCN07 | Hiệu năng | Thời gian chờ một yêu cầu từ ứng dụng là 10 giây; thời gian chờ gọi dịch vụ AI là 30 giây (45 giây với yêu cầu sinh JSON cho chức năng gợi ý); danh sách có phân trang với kích thước trang tối đa 100 (hội thoại 50) |
| PCN08 | Tính đúng của công thức | Tính toán bằng kiểu số thập phân chính xác, chỉ làm tròn ở bước cuối theo HALF_UP; kết quả với bộ dữ liệu chuẩn (nam, 22 tuổi, 170 cm, 65 kg, vận động vừa phải, tăng cơ) phải là BMI 22,49, BMR 1.607,5, TDEE 2.491,6 và calories mục tiêu 2.791,6 |
| PCN09 | Toàn vẹn dữ liệu | Lưu hồ sơ và mục tiêu, hoàn thành buổi tập và đổi trạng thái lịch, thay đổi của quản trị viên và nhật ký kiểm toán đều nằm trong cùng một giao dịch; mỗi lịch có tối đa một nhật ký; mỗi người dùng có tối đa một giáo án đang kích hoạt; xóa buổi tập và đưa lịch về trạng thái đã lên lịch, xóa mềm giáo án và hủy lịch chưa tập, áp dụng thực đơn gợi ý đều nằm trong một giao dịch |
| PCN10 | Bảo toàn lịch sử | Thực đơn lưu bản chụp (snapshot) dinh dưỡng của món lúc thêm; nhật ký tập lưu độc lập với giáo án; danh mục chỉ ẩn, không xóa cứng, nên sửa danh mục không làm đổi dữ liệu đã ghi; giáo án đã có lịch chỉ được xóa mềm để lịch sử, lịch tháng, chuỗi ngày tập và kỷ lục không đổi; kỷ lục cá nhân và chuỗi ngày tập được tính lúc đọc nên luôn khớp sau khi sửa, xóa buổi tập |
| PCN11 | Khả dụng | Mọi màn hình có dữ liệu từ API đều xử lý đủ bốn trạng thái: đang tải, có dữ liệu, chưa có dữ liệu và lỗi kèm nút thử lại; thông báo lỗi bằng tiếng Việt, không hiện mã nội bộ |
| PCN12 | Địa phương hóa | Ngày nghiệp vụ tính theo múi giờ của người dùng (mặc định Asia/Ho_Chi_Minh); thời điểm lưu theo UTC; số hiển thị theo định dạng vi-VN; đơn vị cố định là cm, kg, kcal, gram, giây |
| PCN13 | Độ tin cậy khi gửi lặp | Hoàn thành buổi tập (theo lịch hoặc tự do) gửi lặp trả 409 kèm mã nhật ký hiện có; chatbot và chức năng gợi ý dùng mã yêu cầu của ứng dụng để không tạo trùng; sửa, xóa buổi tập kiểm tra số phiên bản (revision); cân nặng cùng ngày được thay thế thay vì tạo thêm |
| PCN14 | Nền tảng | Ứng dụng người dùng chạy trên Android; trang quản trị chạy trên trình duyệt |
| PCN15 | Kiểm soát đầu ra AI | AI không tự ghi dữ liệu nghiệp vụ; bản nháp gợi ý chỉ được chọn bài, món trong danh sách ứng viên do backend lọc và phải qua kiểm tra ràng buộc; tổng dinh dưỡng của thực đơn gợi ý do backend tính; câu trả lời chatbot chỉ giữ các trích dẫn [n] trỏ đúng đoạn tri thức đã gửi |

## 2.2. Biểu đồ use case

### 2.2.1. Tác nhân và use case

Hệ thống có ba tác nhân người dùng và hai hệ thống bên ngoài. Khách là người chưa đăng nhập, chỉ được đăng ký, đăng nhập và lấy lại mật khẩu. Người dùng là tài khoản vai trò USER đang hoạt động, chỉ đọc và ghi dữ liệu của chính mình. Quản trị viên là tài khoản vai trò ADMIN, quản lý danh mục và trạng thái tài khoản. Em không cho Quản trị viên kế thừa quyền của Người dùng vì quản trị viên không được truy cập dữ liệu cá nhân của người dùng. Dịch vụ AI và dịch vụ email là các hệ thống bên ngoài tham gia vào một số use case.

Bảng: Danh sách tác nhân và use case
| STT | Tên tác nhân | Tên use case |
|---|---|---|
| 1 | Khách | Đăng ký |
| 2 | Khách | Đăng nhập |
| 3 | Khách | Quên mật khẩu |
| 4 | Khách | Đặt lại mật khẩu |
| 5 | Người dùng (Thành viên) | Đăng xuất |
| 6 | Người dùng (Thành viên) | Cập nhật hồ sơ sức khỏe |
| 7 | Người dùng (Thành viên) | Xem hồ sơ và chỉ số sức khỏe |
| 8 | Người dùng (Thành viên) | Tìm kiếm và lọc bài tập |
| 9 | Người dùng (Thành viên) | Xem chi tiết bài tập |
| 10 | Người dùng (Thành viên) | Xem giáo án |
| 11 | Người dùng (Thành viên) | Tạo giáo án từ mẫu |
| 12 | Người dùng (Thành viên) | Tạo và sửa giáo án riêng |
| 13 | Người dùng (Thành viên) | Kích hoạt giáo án |
| 14 | Người dùng (Thành viên) | Xóa giáo án |
| 15 | Người dùng (Thành viên) | Xem lịch tập tuần |
| 16 | Người dùng (Thành viên) | Xem lịch tháng và chuỗi ngày tập |
| 17 | Người dùng (Thành viên) | Tạo lịch tập |
| 18 | Người dùng (Thành viên) | Dời lịch tập |
| 19 | Người dùng (Thành viên) | Hủy lịch tập |
| 20 | Người dùng (Thành viên) | Ghi buổi tập theo lịch |
| 21 | Người dùng (Thành viên) | Ghi buổi tập tự do |
| 22 | Người dùng (Thành viên) | Sửa buổi tập đã ghi |
| 23 | Người dùng (Thành viên) | Xóa buổi tập đã ghi |
| 24 | Người dùng (Thành viên) | Xem lịch sử tập |
| 25 | Người dùng (Thành viên) | Xem kỷ lục cá nhân |
| 26 | Người dùng (Thành viên) | Xem biểu đồ tiến bộ theo bài |
| 27 | Người dùng (Thành viên) | Tìm kiếm món ăn |
| 28 | Người dùng (Thành viên) | Xem thực đơn ngày |
| 29 | Người dùng (Thành viên) | Thêm món vào thực đơn |
| 30 | Người dùng (Thành viên) | Sửa khẩu phần hoặc đổi bữa |
| 31 | Người dùng (Thành viên) | Xóa món khỏi thực đơn |
| 32 | Người dùng (Thành viên) | Ghi cân nặng |
| 33 | Người dùng (Thành viên) | Xem lịch sử và biểu đồ cân nặng |
| 34 | Người dùng (Thành viên) | Xóa số đo cân nặng |
| 35 | Người dùng (Thành viên) | Xem dashboard |
| 36 | Người dùng (Thành viên) | Hỏi chatbot AI |
| 37 | Người dùng (Thành viên) | Xem hội thoại AI |
| 38 | Người dùng (Thành viên) | Xem nhắc nhở và đánh giá quá trình |
| 39 | Người dùng (Thành viên) | AI gợi ý giáo án |
| 40 | Người dùng (Thành viên) | AI gợi ý thực đơn và áp dụng |
| 41 | Quản trị viên | Đăng nhập trang quản trị |
| 42 | Quản trị viên | Đăng xuất |
| 43 | Quản trị viên | Xem tổng quan quản trị |
| 44 | Quản trị viên | Quản lý bài tập (xem, thêm, sửa, ẩn hoặc hiện) |
| 45 | Quản trị viên | Quản lý món ăn (xem, thêm, sửa, ẩn hoặc hiện) |
| 46 | Quản trị viên | Quản lý người dùng (tìm kiếm, khóa, mở khóa) |
| 47 | Dịch vụ AI (Gemini) | Sinh phản hồi cho Hỏi chatbot AI; tạo vector nhúng cho truy xuất kho tri thức; sinh đánh giá và bản nháp gợi ý |
| 48 | Dịch vụ Email | Gửi mã đặt lại mật khẩu cho use case Quên mật khẩu |

### 2.2.2. Biểu đồ use case tổng quát

Do hệ thống có nhiều use case nên biểu đồ tổng quát dưới đây vẽ theo nhóm chức năng; từng nhóm được phân rã chi tiết ở phần 2.2.3. Quản trị viên cũng dùng nhóm xác thực để đăng nhập trang quản trị.

![Hình: Biểu đồ use case tổng quát của hệ thống VieGym](diagrams/uc-tong-quat.png)

### 2.2.3. Biểu đồ use case phân rã

#### a. Xác thực tài khoản

Nhóm này gồm đăng ký, đăng nhập, đăng xuất, quên mật khẩu và đặt mật khẩu mới. Quên mật khẩu bao gồm bước gửi mã qua dịch vụ email. Đăng xuất và đặt mật khẩu mới đều bao gồm bước thu hồi phiên đăng nhập.

![Hình: Biểu đồ use case phân rã xác thực tài khoản](diagrams/uc-xac-thuc.png)

#### b. Hồ sơ sức khỏe và chỉ số

Mỗi lần lưu hồ sơ thành công đều phải tính lại chỉ số và mục tiêu nên em dùng quan hệ include giữa hai use case này.

![Hình: Biểu đồ use case phân rã hồ sơ sức khỏe và chỉ số](diagrams/uc-ho-so-suc-khoe.png)

#### c. Thư viện bài tập

![Hình: Biểu đồ use case phân rã thư viện bài tập](diagrams/uc-thu-vien-bai-tap.png)

#### d. Giáo án và lịch tập

Tạo giáo án từ mẫu hoặc tạo giáo án riêng có thể kèm theo việc kích hoạt giáo án ngay (extend). Xóa giáo án có thể kèm việc hủy các lịch chưa tập của giáo án, chỉ xảy ra khi giáo án đã được xếp lịch (extend). Các use case về lịch gồm xem lịch tuần, xem lịch tháng và chuỗi ngày tập, tạo, dời và hủy lịch.

![Hình: Biểu đồ use case phân rã giáo án và lịch tập](diagrams/uc-giao-an-lich-tap.png)

#### e. Ghi buổi tập và lịch sử

Hoàn thành một buổi tập theo lịch bắt buộc phải lưu nhật ký từng hiệp và cập nhật trạng thái lịch, nên hai bước này là include của use case Ghi buổi tập theo lịch; buổi tập tự do chỉ include bước lưu nhật ký. Sửa và xóa buổi tập được thực hiện từ màn chi tiết buổi tập nên là phần mở rộng của use case xem chi tiết. Kỷ lục cá nhân và biểu đồ tiến bộ là hai use case chỉ đọc, được tính từ các buổi đã ghi.

![Hình: Biểu đồ use case phân rã ghi buổi tập và lịch sử](diagrams/uc-ghi-buoi-tap.png)

#### f. Món ăn và thực đơn

Thêm, sửa, xóa món đều bao gồm bước tính lại tổng dinh dưỡng; thêm món bao gồm việc tìm món.

![Hình: Biểu đồ use case phân rã món ăn và thực đơn](diagrams/uc-thuc-don.png)

#### g. Theo dõi cân nặng

Sau khi ghi cân nặng, người dùng có thể chọn cập nhật hồ sơ và tính lại mục tiêu. Đây là phần mở rộng có điều kiện, chỉ thực hiện khi người dùng xác nhận.

![Hình: Biểu đồ use case phân rã theo dõi cân nặng](diagrams/uc-can-nang.png)

#### h. Dashboard

Từ đợt v1.2, dashboard có thêm chuỗi ngày tập, dùng chung cách tính với lịch tháng.

![Hình: Biểu đồ use case phân rã dashboard](diagrams/uc-dashboard.png)

#### i. Chatbot AI

Hỏi chatbot bao gồm bước tổng hợp ngữ cảnh người dùng và bước truy xuất kho tri thức, đều do backend thực hiện; dịch vụ AI chỉ tham gia tạo vector nhúng và sinh phản hồi. Việc trích nguồn tham khảo chỉ xảy ra khi câu trả lời có dùng đoạn tri thức nên là phần mở rộng. Chatbot không chứa use case nào thay đổi giáo án hay thực đơn.

![Hình: Biểu đồ use case phân rã chatbot AI](diagrams/uc-chatbot.png)

#### j. Nhắc nhở, đánh giá và gợi ý của AI

Ở đầu tab Lịch tập và tab Thực đơn, người dùng xem nhắc nhở và đánh giá quá trình. Nhắc nhở luôn được tính bằng quy tắc trong mã nguồn (include), không gọi AI; đánh giá do AI viết và có thể làm mới (extend). Khi chưa có giáo án đang dùng hoặc ngày còn bữa trống, người dùng nhờ AI gợi ý giáo án hoặc thực đơn; kết quả là bản nháp, chỉ được lưu khi người dùng chọn Chỉnh và lưu hoặc Áp dụng (extend).

![Hình: Biểu đồ use case phân rã nhắc nhở, đánh giá và gợi ý của AI](diagrams/uc-ai-goi-y.png)

#### k. Quản trị

Quản trị viên quản lý bài tập, món ăn và người dùng. Khóa tài khoản bao gồm việc thu hồi mọi phiên đăng nhập của tài khoản đó. Mọi thay đổi của quản trị viên đều được ghi nhật ký kiểm toán trong cùng giao dịch nhưng hiện chưa có màn hình xem nhật ký này nên em không đưa thành use case.

![Hình: Biểu đồ use case phân rã quản trị](diagrams/uc-quan-tri.png)

## 2.3. Xây dựng kịch bản

Phần này đặc tả các use case chính theo mẫu gồm tên, tác nhân, mô tả, điều kiện trước, luồng sự kiện chính, luồng sự kiện phụ hoặc ngoại lệ và điều kiện sau. Các mã lỗi và con số giới hạn trong phần ngoại lệ lấy từ quy tắc nghiệp vụ, hợp đồng API và đã được em đối chiếu với mã nguồn backend.

### 2.3.1. Kịch bản đăng ký

Bảng: Đặc tả use case Đăng ký
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Đăng ký |
| 2 | Tác nhân | Khách |
| 3 | Mô tả | Khách tạo tài khoản mới với vai trò người dùng bằng họ tên, email và mật khẩu |
| 4 | Điều kiện trước | Email chưa được dùng để đăng ký |
| 5 | Luồng sự kiện chính | 1. Khách mở màn hình đăng ký và nhập họ tên, email, mật khẩu.<br>2. Hệ thống kiểm tra các trường bắt buộc và định dạng, chuẩn hóa email (cắt khoảng trắng, đổi sang chữ thường).<br>3. Hệ thống kiểm tra email chưa tồn tại và mật khẩu hợp lệ.<br>4. Hệ thống băm mật khẩu bằng BCrypt và tạo tài khoản vai trò USER.<br>5. Hệ thống trả kết quả thành công (201); ứng dụng chuyển khách sang màn hình đăng nhập |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Họ tên trống hoặc quá 100 ký tự, email sai định dạng hoặc quá 254 ký tự, mật khẩu không đạt 8 đến 72 ký tự hoặc thiếu chữ cái hay chữ số: trả 400 VALIDATION_ERROR kèm lỗi theo từng trường, không tạo tài khoản.<br>2. Email đã tồn tại: trả 409 EMAIL_ALREADY_EXISTS, ứng dụng hiển thị lỗi dưới trường email.<br>3. Mật khẩu vượt 72 byte UTF-8 (giới hạn của BCrypt): bị từ chối.<br>4. Mất kết nối mạng: ứng dụng báo lỗi và cho nhập lại |
| 7 | Điều kiện sau | Tài khoản mới ở trạng thái hoạt động với vai trò USER; đăng ký không tự đăng nhập |

### 2.3.2. Kịch bản đăng nhập

Bảng: Đặc tả use case Đăng nhập
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Đăng nhập |
| 2 | Tác nhân | Khách (người dùng và quản trị viên khi vào hệ thống) |
| 3 | Mô tả | Xác thực email và mật khẩu, cấp phiên làm việc gồm access token và refresh token |
| 4 | Điều kiện trước | Tài khoản đã đăng ký và chưa bị khóa |
| 5 | Luồng sự kiện chính | 1. Khách nhập email và mật khẩu rồi chọn Đăng nhập.<br>2. Hệ thống kiểm tra giới hạn số lần đăng nhập sai theo email và theo địa chỉ IP.<br>3. Hệ thống kiểm tra thông tin xác thực.<br>4. Hệ thống kiểm tra trạng thái tài khoản.<br>5. Hệ thống xóa bộ đếm đăng nhập sai của email, tạo phiên và cấp access token (hạn 15 phút) và refresh token (hạn 30 ngày).<br>6. Ứng dụng lưu phiên; nếu người dùng chưa có hồ sơ sức khỏe thì chuyển sang màn hình hồ sơ, ngược lại chuyển sang dashboard |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Sai email hoặc sai mật khẩu: trả 401 INVALID_CREDENTIALS, không cho biết trường nào sai; lần thử sai được ghi vào bộ đếm, email không tồn tại cũng được đếm như email có thật.<br>2. Đăng nhập sai quá 5 lần mỗi email hoặc 20 lần mỗi IP trong cửa sổ 15 phút: trả 429 RATE_LIMITED kèm Retry-After, kể cả khi nhập đúng mật khẩu, cho đến khi lần sai cũ nhất ra khỏi cửa sổ.<br>3. Tài khoản bị khóa: sau khi mật khẩu đúng, trả 403 ACCOUNT_LOCKED và ứng dụng hiển thị Tài khoản đã bị khóa.<br>4. Access token hết hạn trong lúc dùng: ứng dụng gọi làm mới phiên một lần; refresh token được xoay vòng, nếu token đã thu hồi bị dùng lại thì mọi phiên của người dùng bị thu hồi; làm mới thất bại thì quay về màn hình đăng nhập |
| 7 | Điều kiện sau | Phiên đăng nhập được tạo và lưu ở ứng dụng; bộ đếm đăng nhập sai của email được xóa |

### 2.3.3. Kịch bản đăng xuất

Bảng: Đặc tả use case Đăng xuất
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Đăng xuất |
| 2 | Tác nhân | Người dùng, Quản trị viên |
| 3 | Mô tả | Kết thúc phiên làm việc hiện tại trên thiết bị đang dùng |
| 4 | Điều kiện trước | Đã đăng nhập |
| 5 | Luồng sự kiện chính | 1. Người dùng chọn Đăng xuất ở màn hình Cá nhân (hoặc trong trang quản trị).<br>2. Ứng dụng gửi refresh token hiện tại tới hệ thống.<br>3. Hệ thống thu hồi phiên chứa refresh token đó cùng mọi refresh token của phiên; access token của phiên bị từ chối từ request kế tiếp.<br>4. Hệ thống trả 204.<br>5. Ứng dụng xóa phiên cục bộ và chuyển về màn hình đăng nhập |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Access token đã hết hạn: vẫn đăng xuất được vì API chỉ cần refresh token trong nội dung yêu cầu.<br>2. Refresh token không tồn tại hoặc đã thu hồi: hệ thống vẫn trả 204.<br>3. Mất kết nối mạng: phiên cục bộ vẫn được xóa và ứng dụng thông báo đã đăng xuất trên máy này nhưng chưa xác nhận được với máy chủ; phiên trên máy chủ sẽ tự hết hạn theo hạn của refresh token |
| 7 | Điều kiện sau | Phiên bị thu hồi; phiên trên các thiết bị khác không bị ảnh hưởng |

### 2.3.4. Kịch bản quên mật khẩu và đặt lại mật khẩu

Bảng: Đặc tả use case Quên mật khẩu và Đặt lại mật khẩu
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Quên mật khẩu và đặt lại mật khẩu |
| 2 | Tác nhân | Khách; Dịch vụ Email (tác nhân hỗ trợ) |
| 3 | Mô tả | Khách lấy lại quyền truy cập bằng mã 6 chữ số gửi qua email, sau đó đặt mật khẩu mới |
| 4 | Điều kiện trước | Khách nhớ email đã đăng ký và truy cập được hộp thư đó |
| 5 | Luồng sự kiện chính | 1. Khách chọn Quên mật khẩu và nhập email.<br>2. Hệ thống luôn trả 204 và hiển thị thông báo chung "Nếu email tồn tại, mã đã được gửi".<br>3. Với email hợp lệ và chưa vượt giới hạn, hệ thống tạo mã 6 chữ số hạn 15 phút, vô hiệu mã cũ nếu có.<br>4. Sau khi mã được lưu, hệ thống gửi email chứa mã qua dịch vụ email (thử tối đa 3 lần).<br>5. Khách nhập email, mã và mật khẩu mới.<br>6. Hệ thống kiểm tra mã còn hiệu lực và mật khẩu mới theo quy tắc mật khẩu.<br>7. Hệ thống lưu mật khẩu mới đã băm, vô hiệu mã và thu hồi mọi phiên đăng nhập của tài khoản.<br>8. Ứng dụng chuyển về màn hình đăng nhập |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Email không tồn tại: vẫn trả 204, không gửi email.<br>2. Vượt 3 yêu cầu mỗi email mỗi giờ hoặc 10 yêu cầu mỗi IP trong 15 phút: vẫn trả 204 nhưng không tạo mã và không gửi.<br>3. Khách chọn Gửi lại mã: mã mới được tạo, mã cũ hết hiệu lực.<br>4. Mã sai, hết hạn, đã dùng, đã bị vô hiệu hoặc email không tồn tại: trả 400 INVALID_RESET_CODE, không phân biệt các trường hợp này để tránh lộ thông tin.<br>5. Nhập sai mã 5 lần: mã bị vô hiệu, khách phải xin mã mới.<br>6. Gọi đặt lại quá 10 lần mỗi IP trong 15 phút: trả 429 RATE_LIMITED kèm Retry-After.<br>7. Mật khẩu mới không đạt quy tắc: trả 400 VALIDATION_ERROR, lỗi ở trường mật khẩu mới.<br>8. Gửi email lỗi: phản hồi 204 không bảo đảm thư đã đến, khách có thể yêu cầu gửi lại |
| 7 | Điều kiện sau | Mật khẩu mới có hiệu lực, mã bị vô hiệu, mọi phiên cũ bị thu hồi; hệ thống không tự đăng nhập, khách phải đăng nhập lại |

### 2.3.5. Kịch bản cập nhật hồ sơ sức khỏe và xem chỉ số

Bảng: Đặc tả use case Cập nhật hồ sơ sức khỏe và xem chỉ số
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Cập nhật hồ sơ sức khỏe và xem chỉ số |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng nhập hoặc sửa hồ sơ; hệ thống tính BMI, BMR, TDEE, calories và macro mục tiêu và hiển thị lại |
| 4 | Điều kiện trước | Đã đăng nhập |
| 5 | Luồng sự kiện chính | 1. Người dùng mở màn hình Hồ sơ sức khỏe.<br>2. Người dùng nhập giới tính (dùng cho công thức), ngày sinh, chiều cao, cân nặng, mức vận động, mục tiêu.<br>3. Người dùng chọn Lưu.<br>4. Backend kiểm tra dữ liệu và tính tuổi tại ngày hiện tại theo múi giờ người dùng.<br>5. Backend tính BMI, BMR theo Mifflin-St Jeor, TDEE bằng BMR nhân hệ số vận động, calories mục tiêu (tăng cơ cộng 300, duy trì giữ nguyên, giảm cân trừ 500) và macro.<br>6. Backend lưu hồ sơ và mục tiêu dinh dưỡng trong cùng một giao dịch.<br>7. Ứng dụng hiển thị hồ sơ cùng các chỉ số với đơn vị |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Thiếu trường hoặc giá trị ngoài khoảng (tuổi 18 đến 80, chiều cao 100 đến 250 cm, cân nặng 30 đến 300 kg): trả 400 VALIDATION_ERROR, không tính và không lưu dở dang.<br>2. Calories mục tiêu thấp hơn ngưỡng dưới (không thấp hơn giá trị lớn hơn giữa BMR và 1.200 kcal với nữ, 1.500 kcal với nam): hệ thống dùng ngưỡng và trả cờ kcalFloorApplied để ứng dụng giải thích.<br>3. Người dùng đổi mục tiêu từ duy trì sang tăng cơ: hệ thống tính lại toàn bộ mục tiêu khi lưu.<br>4. Lưu thất bại: giao dịch hoàn tác, hồ sơ mới không đi cùng mục tiêu cũ.<br>5. Người dùng chưa có hồ sơ sau đăng nhập: ứng dụng bắt buộc nhập hồ sơ ở lần đầu |
| 7 | Điều kiện sau | Hồ sơ và mục tiêu hiện hành được cập nhật đồng bộ; mục tiêu chỉ được tính lại khi người dùng lưu hồ sơ, không tự đổi theo thời gian |

### 2.3.6. Kịch bản tra cứu bài tập

Bảng: Đặc tả use case Tra cứu bài tập
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Tra cứu bài tập |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng tìm, lọc và xem hướng dẫn của các bài tập trong thư viện |
| 4 | Điều kiện trước | Đã đăng nhập |
| 5 | Luồng sự kiện chính | 1. Người dùng mở tab Thư viện bài tập.<br>2. Ứng dụng tải bộ lọc (nhóm cơ, dụng cụ, độ khó) và trang đầu danh sách.<br>3. Người dùng nhập từ khóa hoặc chọn các bộ lọc.<br>4. Hệ thống trả danh sách bài đang hoạt động, các điều kiện lọc kết hợp theo AND, sắp xếp theo tên bỏ dấu.<br>5. Người dùng chọn một bài.<br>6. Hệ thống trả chi tiết gồm hướng dẫn, lỗi thường gặp, hình minh họa cùng nguồn và giấy phép của hình |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Không có kết quả: trả 200 với danh sách rỗng, ứng dụng hiển thị trạng thái chưa có dữ liệu và gợi ý đổi điều kiện.<br>2. Từ khóa quá 100 ký tự, mã lọc không hợp lệ hoặc kích thước trang ngoài khoảng 1 đến 100: trả 400 VALIDATION_ERROR.<br>3. Bài không có hình: ứng dụng hiển thị hình mặc định.<br>4. Bài đã bị quản trị viên ẩn: không xuất hiện trong tìm kiếm, mở chi tiết trả 404 NOT_FOUND.<br>5. Mất kết nối mạng: ứng dụng báo lỗi và có nút thử lại |
| 7 | Điều kiện sau | Người dùng xem được thông tin bài tập; không có dữ liệu nào được tạo hay thay đổi |

### 2.3.7. Kịch bản tạo giáo án từ mẫu

Bảng: Đặc tả use case Tạo giáo án từ mẫu
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Tạo giáo án từ mẫu |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng chọn một giáo án mẫu và sao chép thành giáo án riêng, có thể kích hoạt ngay |
| 4 | Điều kiện trước | Đã đăng nhập; người dùng có chưa đến 20 giáo án |
| 5 | Luồng sự kiện chính | 1. Người dùng mở tab Giáo án và chọn danh sách giáo án mẫu.<br>2. Người dùng chọn một mẫu và xem các buổi, bài, số hiệp, số lần lặp, thời gian nghỉ.<br>3. Người dùng chọn Dùng giáo án này và chọn kích hoạt nếu muốn.<br>4. Hệ thống kiểm tra mẫu tồn tại và các bài trong mẫu còn hoạt động.<br>5. Hệ thống sao chép mẫu thành giáo án thuộc người dùng.<br>6. Nếu người dùng chọn kích hoạt, hệ thống tắt giáo án đang kích hoạt trước đó và kích hoạt giáo án mới trong cùng giao dịch.<br>7. Hệ thống trả chi tiết giáo án mới (201) và ứng dụng hiển thị |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Mẫu không tồn tại: trả 404 NOT_FOUND.<br>2. Có bài trong mẫu đã bị ẩn: trả 422 EXERCISE_INACTIVE.<br>3. Người dùng đã có đủ 20 giáo án: trả 409 INVALID_STATE.<br>4. Người dùng chọn tự tạo giáo án thay vì dùng mẫu: nhập tên và 1 đến 7 buổi, mỗi buổi 1 đến 15 bài với số hiệp 1 đến 10, số lần lặp 1 đến 100 và thời gian nghỉ 0 đến 600 giây; vi phạm trả 400 VALIDATION_ERROR.<br>5. Sửa giáo án đã có: ứng dụng gửi kèm version đang xem; version cũ trả 409 VERSION_CONFLICT, người dùng phải tải lại; sửa giáo án mẫu trả 403 FORBIDDEN.<br>6. Giáo án đã kích hoạt: không đổi trạng thái |
| 7 | Điều kiện sau | Có thêm một giáo án thuộc người dùng, mẫu gốc không bị thay đổi; mỗi người dùng có tối đa một giáo án đang kích hoạt |

### 2.3.8. Kịch bản xóa giáo án

Bảng: Đặc tả use case Xóa giáo án
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Xóa giáo án |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng xóa một giáo án riêng không dùng nữa; hệ thống chọn xóa hẳn hoặc xóa mềm tùy giáo án đã được xếp lịch hay chưa |
| 4 | Điều kiện trước | Đã đăng nhập; giáo án thuộc người dùng, không phải giáo án mẫu và chưa bị xóa |
| 5 | Luồng sự kiện chính | 1. Người dùng mở chi tiết giáo án và chọn Xóa giáo án.<br>2. Ứng dụng hiển thị hộp xác nhận: các buổi đã xếp lịch chưa tập sẽ bị hủy, lịch sử tập vẫn được giữ.<br>3. Người dùng xác nhận, ứng dụng gửi yêu cầu xóa.<br>4. Backend khóa hàng người dùng, tìm giáo án theo mã và chủ sở hữu trong số giáo án chưa bị xóa.<br>5. Nếu chưa có lịch nào trỏ vào các buổi của giáo án (kể cả buổi đã gỡ), backend xóa hẳn giáo án cùng các buổi và bài.<br>6. Nếu đã có lịch, backend chuyển mọi lịch SCHEDULED của giáo án sang CANCELLED, đặt thời điểm xóa và tắt trạng thái đang dùng của giáo án trong cùng giao dịch.<br>7. Backend trả 204; ứng dụng quay về danh sách và tải lại giáo án, lịch tuần và thẻ AI của tab Lịch tập |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Giáo án mẫu, giáo án của người khác hoặc đã bị xóa: trả 404 NOT_FOUND; giáo án mẫu không có nút xóa trên ứng dụng.<br>2. Xóa giáo án đang dùng: người dùng không còn giáo án đang dùng, thẻ AI chuyển sang gợi ý giáo án.<br>3. Giáo án đã xóa mềm không còn trong danh sách, mở chi tiết, sửa, kích hoạt hay xếp lịch cho buổi của nó đều trả 404 và không tính vào giới hạn 20 giáo án.<br>4. Người dùng bấm Hủy ở hộp xác nhận: không có thay đổi |
| 7 | Điều kiện sau | Giáo án không còn hiển thị; lịch COMPLETED, CANCELLED và nhật ký tập giữ nguyên nên lịch sử, lịch tháng, chuỗi ngày tập và kỷ lục không đổi; giáo án gốc được sao chép từ mẫu không ảnh hưởng tới mẫu |

### 2.3.9. Kịch bản lập lịch tập tuần

Bảng: Đặc tả use case Lập lịch tập tuần
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Lập lịch tập tuần (tạo, xem, dời, hủy lịch) |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng gắn các buổi của giáo án vào từng ngày trong tuần, xem lịch tuần và có thể dời hoặc hủy lịch |
| 4 | Điều kiện trước | Đã đăng nhập; có giáo án riêng chưa bị xóa với ít nhất một buổi chưa bị gỡ |
| 5 | Luồng sự kiện chính | 1. Người dùng mở màn hình Lịch tuần, hệ thống hiển thị tuần hiện tại từ thứ Hai đến Chủ nhật theo múi giờ người dùng.<br>2. Người dùng chọn một ngày và chọn thêm lịch.<br>3. Người dùng chọn buổi của giáo án và nhập giờ (tùy chọn), ghi chú (tùy chọn).<br>4. Hệ thống kiểm tra buổi thuộc giáo án của người dùng và chưa bị gỡ, các bài của buổi còn hoạt động, ngày không ở quá khứ và ngày đó chưa đủ 5 buổi.<br>5. Hệ thống lưu lịch với trạng thái SCHEDULED.<br>6. Lịch hiển thị trong tuần tương ứng |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Buổi thuộc người khác hoặc thuộc giáo án mẫu: trả 404 NOT_FOUND.<br>2. Buổi đã bị gỡ khỏi giáo án: trả 409 INVALID_STATE.<br>3. Buổi có bài đã bị ẩn: trả 422 EXERCISE_INACTIVE.<br>4. Chọn ngày đã qua hoặc ngày đã đủ 5 lịch chưa hủy: trả 400 VALIDATION_ERROR.<br>5. Dời lịch: chỉ áp dụng cho lịch SCHEDULED; đổi sang ngày khác cũng chịu kiểm tra ngày quá khứ và giới hạn 5 buổi mỗi ngày.<br>6. Hủy lịch: chuyển sang CANCELLED, các thay đổi khác trong yêu cầu bị bỏ qua.<br>7. Dời hoặc hủy lịch đã COMPLETED hoặc CANCELLED: trả 409 INVALID_STATE.<br>8. Cố đánh dấu COMPLETED bằng thao tác sửa lịch: trả 400 VALIDATION_ERROR, buổi tập chỉ hoàn thành qua use case Ghi buổi tập.<br>9. Khoảng ngày xem lịch quá 62 ngày hoặc chỉ gửi một mốc thời gian: trả 400 VALIDATION_ERROR |
| 7 | Điều kiện sau | Lịch được tạo, dời hoặc hủy đúng quyền sở hữu; lịch quá ngày mà chưa tập vẫn giữ trạng thái SCHEDULED vì hệ thống không có trạng thái bỏ lỡ |

### 2.3.10. Kịch bản ghi buổi tập theo lịch

Bảng: Đặc tả use case Ghi buổi tập theo lịch
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Ghi buổi tập theo lịch |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng ghi kết quả thực tế từng hiệp của một buổi đã lên lịch và hoàn thành buổi tập |
| 4 | Điều kiện trước | Đã đăng nhập; lịch thuộc người dùng, đang ở trạng thái SCHEDULED, ngày tập là hôm nay hoặc đã qua và chưa có nhật ký |
| 5 | Luồng sự kiện chính | 1. Người dùng mở một lịch trong màn hình Lịch tuần.<br>2. Hệ thống hiển thị các bài cùng số hiệp và số lần lặp dự kiến.<br>3. Người dùng chọn Bắt đầu tập và nhập reps, mức tạ thực tế của từng hiệp, ghi chú nếu cần.<br>4. Người dùng chọn Hoàn thành buổi tập.<br>5. Backend kiểm tra phiên, quyền sở hữu, trạng thái lịch, ngày tập và tính hợp lệ của dữ liệu.<br>6. Backend khóa dòng lịch để tuần tự hóa các thao tác cạnh tranh.<br>7. Trong một giao dịch, backend tạo nhật ký, lưu từng bài và từng hiệp rồi chuyển lịch sang COMPLETED.<br>8. Ứng dụng hiển thị chi tiết kết quả và tải lại lịch, lịch sử, dashboard |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Thực hiện ít hiệp hơn dự kiến hoặc bỏ một bài: vẫn hợp lệ miễn còn ít nhất một bài có ít nhất một hiệp; hệ thống không tự sinh các hiệp còn thiếu.<br>2. Thêm bài ngoài kế hoạch: bài phải đang hoạt động; bài thuộc buổi của lịch vẫn ghi được dù sau đó bị ẩn.<br>3. Reps ngoài khoảng 1 đến 1000, mức tạ thiếu hoặc ngoài khoảng 0 đến 999,99 kg hoặc quá 2 chữ số thập phân, bài lặp trong cùng nhật ký, thời gian kết thúc trước bắt đầu hoặc dài quá 24 giờ, không có hiệp hợp lệ: trả 400 VALIDATION_ERROR, không lưu gì.<br>4. Lịch ở ngày tương lai: bị từ chối, người dùng cần dời lịch nếu muốn tập sớm.<br>5. Lịch đã hủy: bị từ chối ghi nhật ký.<br>6. Gửi lặp sau khi đã thành công, kể cả khi mất phản hồi do mạng: trả 409 WORKOUT_ALREADY_LOGGED kèm workoutLogId để ứng dụng mở nhật ký hiện có, không tạo nhật ký thứ hai.<br>7. Lịch của người dùng khác: trả 404 NOT_FOUND.<br>8. Hủy lịch và hoàn thành đồng thời: được tuần tự hóa nên chỉ một thao tác thành công.<br>9. Mất kết nối mạng: ứng dụng giữ dữ liệu đang nhập trên màn hình, báo lỗi và cho thử lại |
| 7 | Điều kiện sau | Có đúng một nhật ký gồm các bài và hiệp thực tế; lịch ở trạng thái COMPLETED; nếu lưu thất bại thì không có nhật ký hay thay đổi trạng thái nào; nhật ký có revision bằng 1 và có thể sửa hoặc xóa qua use case Sửa và xóa buổi tập đã ghi |

### 2.3.11. Kịch bản ghi buổi tập tự do

Bảng: Đặc tả use case Ghi buổi tập tự do
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Ghi buổi tập tự do |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng ghi một buổi tập không gắn với lịch nào, tự chọn bài và nhập kết quả |
| 4 | Điều kiện trước | Đã đăng nhập |
| 5 | Luồng sự kiện chính | 1. Người dùng chọn Tập tự do trên tab Lịch tập.<br>2. Ứng dụng mở form ghi buổi tập ở chế độ tự do, sinh mã clientRequestId một lần khi mở form; tên buổi mặc định "Tập tự do", ngày mặc định hôm nay, danh sách bài ban đầu rỗng.<br>3. Người dùng thêm bài từ thư viện, nhập reps và mức tạ từng hiệp, có thể đổi tên buổi và chọn ngày trong 30 ngày gần nhất.<br>4. Người dùng chọn Hoàn thành; ứng dụng gửi yêu cầu không có scheduleId, kèm clientRequestId, tên buổi và ngày tập.<br>5. Backend khóa hàng người dùng, kiểm tra clientRequestId chưa được dùng, kiểm tra dữ liệu và các bài còn hoạt động.<br>6. Backend lưu nhật ký với tên buổi do người dùng nhập, không có tên giáo án và không tạo hay đổi lịch nào.<br>7. Ứng dụng hiển thị chi tiết buổi tập; nếu buổi tập lập kỷ lục mới, ứng dụng hiện hộp chúc mừng |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Thiếu clientRequestId hoặc tên buổi, tên buổi quá 100 ký tự: trả 400 VALIDATION_ERROR.<br>2. Ngày tập ở tương lai hoặc trước hôm nay quá 30 ngày: trả 400 VALIDATION_ERROR (trường workoutDate).<br>3. Gửi lặp cùng clientRequestId: trả 409 WORKOUT_ALREADY_LOGGED kèm workoutLogId, ứng dụng coi như đã lưu và mở buổi tập đó.<br>4. Có bài đã bị ẩn: trả 422 EXERCISE_INACTIVE.<br>5. Giới hạn số bài, số hiệp, reps và mức tạ giống buổi tập theo lịch; vi phạm trả 400 VALIDATION_ERROR, không lưu gì |
| 7 | Điều kiện sau | Có đúng một nhật ký tự do cho mỗi clientRequestId; lịch sử hiển thị nhãn "Tự do" thay cho tên giáo án; ngày tập được tính vào lịch tháng và chuỗi ngày tập |

### 2.3.12. Kịch bản sửa và xóa buổi tập đã ghi

Bảng: Đặc tả use case Sửa và xóa buổi tập đã ghi
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Sửa và xóa buổi tập đã ghi |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng sửa kết quả hoặc xóa một buổi tập đã ghi (theo lịch hoặc tự do) |
| 4 | Điều kiện trước | Đã đăng nhập; buổi tập thuộc người dùng; ứng dụng đang giữ số phiên bản (revision) của buổi tập |
| 5 | Luồng sự kiện chính | 1. Người dùng mở chi tiết buổi tập và chọn Sửa trong menu.<br>2. Ứng dụng mở form với dữ liệu hiện có; người dùng thay đổi bài, hiệp, giờ tập, ghi chú (và tên buổi nếu là buổi tự do).<br>3. Ứng dụng gửi yêu cầu sửa kèm revision.<br>4. Backend khóa hàng người dùng rồi khóa nhật ký, so revision với bản hiện tại.<br>5. Backend xóa toàn bộ bài và hiệp cũ, ghi lại theo thứ tự mới, tăng revision và cập nhật thời điểm sửa.<br>6. Backend trả chi tiết mới kèm danh sách kỷ lục; ứng dụng hiển thị lại.<br>7. Khi người dùng chọn Xóa, ứng dụng hỏi xác nhận (nói rõ lịch sẽ quay về chưa tập nếu là buổi theo lịch) rồi gửi yêu cầu xóa kèm revision.<br>8. Backend khóa người dùng, nhật ký và lịch liên quan; xóa nhật ký cùng các bài và hiệp; nếu là buổi theo lịch thì đưa lịch về SCHEDULED; trả 204 |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. revision khác bản hiện tại: trả 409 VERSION_CONFLICT kèm currentRevision; ứng dụng báo buổi tập đã được sửa ở nơi khác và tải lại.<br>2. Xóa mà thiếu revision: trả 400 VALIDATION_ERROR.<br>3. Buổi tập không tồn tại hoặc của người dùng khác: trả 404 NOT_FOUND.<br>4. Bài đã có trong nhật ký cũ được giữ dù đã bị ẩn; bài mới thêm mà đã bị ẩn: trả 422 EXERCISE_INACTIVE.<br>5. Gửi tên buổi khi sửa buổi theo lịch: bị bỏ qua; tên buổi tự do để trống: trả 400. Ngày tập không đổi được.<br>6. Sửa và xóa cùng lúc một buổi tập: được tuần tự hóa nên một bên nhận 409 hoặc 404, không lỗi 500 |
| 7 | Điều kiện sau | Nhật ký phản ánh đúng lần sửa cuối hoặc không còn tồn tại; lịch của buổi đã xóa có thể ghi lại; kỷ lục, lịch tháng và chuỗi ngày tập tự cập nhật ở lần đọc sau vì được tính lúc đọc |

### 2.3.13. Kịch bản xem lịch sử tập

Bảng: Đặc tả use case Xem lịch sử tập
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Xem lịch sử tập |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng xem danh sách các buổi đã hoàn thành và chi tiết từng hiệp của một buổi |
| 4 | Điều kiện trước | Đã đăng nhập |
| 5 | Luồng sự kiện chính | 1. Người dùng mở màn hình Lịch sử tập.<br>2. Ứng dụng gửi yêu cầu danh sách có phân trang, có thể kèm khoảng ngày.<br>3. Hệ thống trả các nhật ký của người dùng, mới nhất trước.<br>4. Người dùng chọn một buổi.<br>5. Hệ thống trả chi tiết gồm các bài, từng hiệp với reps và mức tạ thực tế, thời gian và ghi chú |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Chưa có nhật ký nào: danh sách rỗng, ứng dụng hiển thị trạng thái chưa có dữ liệu.<br>2. Khoảng ngày quá 366 ngày, kích thước trang ngoài khoảng 1 đến 100 hoặc ngày sai định dạng: trả 400 VALIDATION_ERROR.<br>3. Mã nhật ký không tồn tại hoặc thuộc người dùng khác: trả 404 NOT_FOUND.<br>4. Bài tập trong nhật ký sau đó bị ẩn khỏi thư viện: nhật ký vẫn hiển thị đầy đủ vì lưu bản chụp tên bài và kết quả |
| 7 | Điều kiện sau | Không có dữ liệu nào bị thay đổi; người dùng xem đúng kết quả đã ghi, không bị ảnh hưởng bởi việc sửa giáo án sau này |

### 2.3.14. Kịch bản xem kỷ lục cá nhân và biểu đồ tiến bộ

Bảng: Đặc tả use case Xem kỷ lục cá nhân và biểu đồ tiến bộ
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Xem kỷ lục cá nhân và biểu đồ tiến bộ |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng xem các kỷ lục hiện tại của từng bài và biểu đồ tiến bộ của một bài theo thời gian |
| 4 | Điều kiện trước | Đã đăng nhập |
| 5 | Luồng sự kiện chính | 1. Người dùng mở màn Kỷ lục cá nhân từ lịch sử tập.<br>2. Hệ thống tính lúc đọc từ các buổi đã ghi của người dùng: mức tạ cao nhất (MAX_WEIGHT), 1RM ước tính theo công thức Epley chỉ với hiệp có reps không quá 12 (EST_1RM) và số lần nhiều nhất trong một hiệp với bài không tạ (MAX_REPS); mỗi bài, mỗi loại một dòng kèm ngày đạt.<br>3. Người dùng mở chi tiết một bài tập, mục Tiến bộ của bạn.<br>4. Ứng dụng gửi yêu cầu tiến bộ của bài với khoảng 30, 90 hoặc 365 ngày (mặc định 90 ngày).<br>5. Hệ thống trả mỗi buổi tập một điểm gồm tạ cao nhất, 1RM ước tính, khối lượng, tổng số lần và số hiệp, sắp theo ngày.<br>6. Ứng dụng vẽ biểu đồ theo chỉ số người dùng chọn; chạm một điểm mở buổi tập tương ứng |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Trong chi tiết một buổi tập, bài lập kỷ lục được đánh dấu kèm giá trị cũ; buổi đầu tiên tập một bài không tính là kỷ lục, giá trị bằng kỷ lục cũ cũng không tính.<br>2. Khoảng ngày quá 366 ngày: trả 400 VALIDATION_ERROR.<br>3. Bài tập không tồn tại: trả 404 NOT_FOUND; bài đã bị ẩn vẫn xem được tiến bộ.<br>4. Chưa có dữ liệu: ứng dụng hiện trạng thái trống kèm nút Tập tự do.<br>5. Xóa buổi tập đã lập kỷ lục: danh sách kỷ lục quay về giá trị trước đó |
| 7 | Điều kiện sau | Không có dữ liệu nào bị thay đổi; chỉ dữ liệu của người dùng hiện tại được dùng để tính |

### 2.3.15. Kịch bản xem lịch tháng và chuỗi ngày tập

Bảng: Đặc tả use case Xem lịch tháng và chuỗi ngày tập
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Xem lịch tháng và chuỗi ngày tập |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng xem tổng quan một tháng: ngày nào đã tập, ngày nào còn lịch chờ, và chuỗi ngày tập liên tiếp |
| 4 | Điều kiện trước | Đã đăng nhập |
| 5 | Luồng sự kiện chính | 1. Người dùng chọn nút lịch tháng trên tab Lịch tập.<br>2. Ứng dụng gửi yêu cầu lịch của tháng hiện tại theo múi giờ người dùng.<br>3. Hệ thống đếm theo từng ngày số buổi đã ghi (kể cả buổi tự do), số lịch đã lên lịch, đã hoàn thành, đã hủy; chỉ trả các ngày có ít nhất một số đếm khác 0 cùng tổng của tháng.<br>4. Hệ thống tính chuỗi ngày tập theo hôm nay thực: chuỗi hiện tại, chuỗi dài nhất, ngày tập gần nhất và hôm nay đã tập hay chưa.<br>5. Ứng dụng hiển thị thẻ chuỗi và lưới tháng từ thứ Hai đến Chủ nhật: ngày đã tập tô màu, có từ hai buổi hiện số buổi, ngày còn lịch chờ có chấm nhỏ, hôm nay có viền.<br>6. Người dùng chạm một ngày; ứng dụng hiển thị lịch và buổi tập của ngày đó trong bảng trượt và cho mở chi tiết |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Tháng sai định dạng hoặc ngoài khoảng 2000-01 đến 2099-12: trả 400 VALIDATION_ERROR.<br>2. Hôm nay chưa tập nhưng hôm qua có tập: chuỗi hiện tại vẫn được giữ, ứng dụng nhắc "Tập hôm nay để giữ chuỗi"; chuỗi bằng 0: ứng dụng hiện "Bắt đầu chuỗi mới hôm nay".<br>3. Hai buổi trong cùng một ngày chỉ tính là một ngày tập.<br>4. Ngày chỉ có lịch đã hủy không được đánh dấu.<br>5. Người dùng chuyển tháng trước, tháng sau hoặc về tháng hiện tại: ứng dụng tải lại tháng tương ứng.<br>6. Ghi, sửa, xóa buổi tập ở nơi khác: lịch tháng được làm mới |
| 7 | Điều kiện sau | Không có dữ liệu nào bị thay đổi; chuỗi ngày tập trùng với chuỗi trên dashboard |

### 2.3.16. Kịch bản tìm món ăn

Bảng: Đặc tả use case Tìm món ăn
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Tìm món ăn |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng tìm món ăn Việt Nam và xem dinh dưỡng trên một khẩu phần |
| 4 | Điều kiện trước | Đã đăng nhập |
| 5 | Luồng sự kiện chính | 1. Người dùng mở chức năng tìm món (từ Thêm món trong Meal Planner hoặc từ tab Dinh dưỡng).<br>2. Ứng dụng tải bộ lọc danh mục và vùng miền.<br>3. Người dùng nhập từ khóa và có thể chọn danh mục hoặc vùng.<br>4. Hệ thống trả các món đang hoạt động, không phân biệt dấu và chữ hoa thường, sắp xếp theo tên bỏ dấu.<br>5. Người dùng chọn một món.<br>6. Hệ thống trả chi tiết gồm mô tả khẩu phần chuẩn, kcal, protein, carbohydrate, chất béo trên một khẩu phần, mức độ tin cậy dữ liệu, nguồn và hình ảnh |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Không tìm thấy món: trả 200 với danh sách rỗng, ứng dụng hiển thị trạng thái chưa có dữ liệu và cho đổi từ khóa.<br>2. Từ khóa quá 100 ký tự hoặc mã danh mục hay vùng không hợp lệ: trả 400 VALIDATION_ERROR.<br>3. Món đã bị ẩn: không xuất hiện trong tìm kiếm và mở chi tiết trả 404 NOT_FOUND.<br>4. Món không có khối lượng khẩu phần: ứng dụng chỉ hiển thị mô tả khẩu phần, không quy đổi ra gram |
| 7 | Điều kiện sau | Người dùng chọn được món để thêm vào thực đơn; không có dữ liệu nào bị thay đổi |

### 2.3.17. Kịch bản lập thực đơn ngày

Bảng: Đặc tả use case Lập thực đơn ngày
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Lập thực đơn ngày (thêm, sửa, xóa món) |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng ghi các món đã ăn hoặc dự định ăn vào từng bữa trong ngày; hệ thống tính tổng dinh dưỡng và so với mục tiêu |
| 4 | Điều kiện trước | Đã đăng nhập; không bắt buộc có hồ sơ sức khỏe |
| 5 | Luồng sự kiện chính | 1. Người dùng mở Meal Planner và chọn ngày (mặc định là hôm nay theo múi giờ người dùng).<br>2. Hệ thống hiển thị bốn bữa (BREAKFAST, LUNCH, DINNER, SNACK), các món đã có, tổng dinh dưỡng, mục tiêu và phần còn lại.<br>3. Người dùng chọn bữa và chọn Thêm món, tìm và chọn một món.<br>4. Người dùng nhập số khẩu phần và xác nhận.<br>5. Backend kiểm tra dữ liệu và món còn hoạt động.<br>6. Backend tạo thực đơn của ngày nếu chưa có và lưu mục món cùng bản chụp tên, khẩu phần và dinh dưỡng trên một khẩu phần.<br>7. Backend tính dinh dưỡng của mục bằng số khẩu phần nhân bản chụp, cộng lại thành tổng ngày và trả toàn bộ thực đơn của ngày.<br>8. Ứng dụng cập nhật danh sách và tổng ngay |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Sửa khẩu phần hoặc đổi bữa: hệ thống tính lại từ bản chụp cũ, không đọc lại danh mục; món đã ẩn vẫn sửa được. Đổi món là xóa mục cũ rồi thêm mục mới.<br>2. Xóa món: hệ thống xóa mục, tính lại tổng và trả thực đơn mới; thực đơn vẫn tồn tại khi hết món.<br>3. Số khẩu phần không lớn hơn 0, lớn hơn 20 hoặc quá 2 chữ số thập phân, loại bữa sai, ngày trước năm 2000 hoặc quá 7 ngày kể từ hôm nay: trả 400 VALIDATION_ERROR.<br>4. Món không tồn tại: trả 404 NOT_FOUND; món đã bị ẩn trước khi xác nhận: trả 422 FOOD_INACTIVE.<br>5. Ngày đã có 100 mục: trả 422 MEAL_PLAN_LIMIT.<br>6. Sửa hoặc xóa mục của người dùng khác: trả 404 NOT_FOUND.<br>7. Chưa có hồ sơ sức khỏe: vẫn ghi được món nhưng mục tiêu và phần còn lại là null, ứng dụng nhắc hoàn thiện hồ sơ.<br>8. Tổng vượt mục tiêu: vẫn lưu, phần còn lại hiển thị số âm.<br>9. Backend bỏ qua kcal và macro nếu ứng dụng có gửi lên.<br>10. Mất kết nối mạng: báo lỗi, giữ lựa chọn để thử lại; thao tác thêm không có khóa chống gửi lặp nên giao diện chặn bấm lặp khi đang xử lý |
| 7 | Điều kiện sau | Thực đơn và tổng dinh dưỡng của ngày phản ánh đúng thao tác; sửa danh mục món sau này không làm đổi các mục đã ghi; dashboard của ngày tương ứng cập nhật |

### 2.3.18. Kịch bản ghi cân nặng

Bảng: Đặc tả use case Ghi cân nặng
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Ghi cân nặng |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng ghi cân nặng theo ngày, xem lịch sử và biểu đồ, xóa số đo khi cần |
| 4 | Điều kiện trước | Đã đăng nhập |
| 5 | Luồng sự kiện chính | 1. Người dùng mở màn hình Cân nặng trong mục Cá nhân.<br>2. Người dùng chọn ngày (không ở tương lai), nhập cân nặng và ghi chú tùy chọn.<br>3. Backend kiểm tra dữ liệu.<br>4. Nếu ngày đó chưa có số đo, backend tạo mới (201); nếu đã có, backend thay thế cân nặng và ghi chú của bản ghi đó (200).<br>5. Ứng dụng tải lại lịch sử và biểu đồ.<br>6. Ứng dụng hỏi người dùng có muốn cập nhật hồ sơ và tính lại mục tiêu không |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Người dùng đồng ý cập nhật hồ sơ: ứng dụng gọi use case Cập nhật hồ sơ sức khỏe với cân nặng mới và mục tiêu được tính lại; hai thao tác có thể thành công hoặc thất bại riêng nên ứng dụng phải báo đúng phần đã lưu.<br>2. Người dùng không đồng ý: hồ sơ và mục tiêu giữ nguyên theo cân nặng cũ.<br>3. Ngày ở tương lai hoặc cân nặng ngoài khoảng 30 đến 300 kg hoặc ghi chú quá 500 ký tự: trả 400 VALIDATION_ERROR.<br>4. Xóa số đo của mình: trả 204 và biểu đồ được vẽ lại; xóa bản ghi của người dùng khác: trả 404 NOT_FOUND.<br>5. Khoảng ngày xem lịch sử quá 366 ngày: trả 400 VALIDATION_ERROR |
| 7 | Điều kiện sau | Mỗi ngày có tối đa một số đo; việc ghi, sửa, xóa cân nặng không tự thay đổi hồ sơ hay mục tiêu |

### 2.3.19. Kịch bản xem dashboard

Bảng: Đặc tả use case Xem dashboard
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Xem dashboard |
| 2 | Tác nhân | Người dùng |
| 3 | Mô tả | Người dùng xem tổng quan sức khỏe, dinh dưỡng trong ngày và tiến độ luyện tập trong tuần |
| 4 | Điều kiện trước | Đã đăng nhập |
| 5 | Luồng sự kiện chính | 1. Người dùng mở tab Trang chủ.<br>2. Backend xác định ngày hôm nay theo múi giờ của người dùng.<br>3. Backend tổng hợp hồ sơ, BMI, mục tiêu, cân nặng ghi gần nhất, thực đơn của ngày kèm phần còn lại, các lịch tập hôm nay, số buổi đã lên lịch, hoàn thành và hủy trong tuần (thứ Hai đến Chủ nhật), buổi tập sắp tới trong 30 ngày, cùng chuỗi ngày tập tính theo hôm nay thực.<br>4. Backend trả dữ liệu tổng hợp.<br>5. Ứng dụng hiển thị tiến độ, chip chuỗi ngày tập khi chuỗi lớn hơn 0 và liên kết sang các chức năng chi tiết |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Chưa có hồ sơ: các trường sức khỏe và mục tiêu là null, ứng dụng mời người dùng bổ sung hồ sơ.<br>2. Chưa ghi món hoặc chưa có lịch tập: hiển thị trạng thái rỗng, không bịa số liệu.<br>3. Ngày sai định dạng hoặc ngoài khoảng 2000 đến 2099: trả 400 VALIDATION_ERROR.<br>4. Lỗi tải dữ liệu: ứng dụng báo lỗi và có nút thử lại.<br>5. Sau khi ghi buổi tập hoặc sửa thực đơn: ứng dụng tải lại dashboard; hệ thống không đẩy cập nhật theo thời gian thực |
| 7 | Điều kiện sau | Không có dữ liệu nào bị tạo hay thay đổi; tổng dinh dưỡng trên dashboard khớp với Meal Planner và buổi hoàn thành khớp với nhật ký thực tế |

### 2.3.20. Kịch bản hỏi chatbot AI

Bảng: Đặc tả use case Hỏi chatbot AI
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Hỏi chatbot AI |
| 2 | Tác nhân | Người dùng; Dịch vụ AI (tác nhân hỗ trợ) |
| 3 | Mô tả | Người dùng đặt câu hỏi tiếng Việt về luyện tập và dinh dưỡng; chatbot trả lời dựa trên ngữ cảnh do backend tổng hợp từ dữ liệu của chính người dùng |
| 4 | Điều kiện trước | Đã đăng nhập; chức năng AI đang bật; chưa vượt giới hạn sử dụng; nếu tiếp tục hội thoại cũ thì hội thoại thuộc người dùng |
| 5 | Luồng sự kiện chính | 1. Người dùng mở tab AI, chọn hội thoại cũ hoặc tạo hội thoại mới.<br>2. Người dùng nhập câu hỏi và chọn Gửi.<br>3. Ứng dụng tạo mã yêu cầu clientRequestId và gửi câu hỏi kèm mã hội thoại nếu có.<br>4. Backend kiểm tra quyền hội thoại, độ dài, tần suất và yêu cầu trùng.<br>5. Trong một giao dịch ngắn, backend lưu câu hỏi và yêu cầu ở trạng thái PROCESSING rồi commit.<br>6. Backend tự tổng hợp ngữ cảnh: hồ sơ và mục tiêu, thực đơn hôm nay, tối đa 5 buổi tập gần nhất, lịch 7 ngày tới, tối đa 10 tin nhắn gần nhất của hội thoại.<br>7. Backend truy xuất kho tri thức: nhúng câu hỏi qua `ai-service`, tìm lai theo vector và toàn văn trong bảng kb_chunks, lấy tối đa 5 đoạn đủ ngưỡng tương đồng.<br>8. Backend gọi `ai-service` kèm ngữ cảnh và các đoạn tri thức đã đánh số, dịch vụ này gọi Gemini, ngoài giao dịch cơ sở dữ liệu.<br>9. Khi có phản hồi hợp lệ, backend bỏ các trích dẫn [n] không hợp lệ, thêm mục "Nguồn tham khảo" nếu có trích dẫn, lưu tin nhắn của chatbot cùng danh sách đoạn đã gửi và chuyển yêu cầu sang SUCCEEDED.<br>10. Ứng dụng hiển thị câu trả lời; lần mở lại đọc lịch sử đã lưu |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Câu hỏi rỗng hoặc quá 2.000 ký tự, mã yêu cầu không phải UUID: trả 400 VALIDATION_ERROR, không gọi AI.<br>2. Hội thoại không tồn tại hoặc của người dùng khác: trả 404 NOT_FOUND.<br>3. Quá 5 lần gọi mỗi phút (tính cả lần thử lại) hoặc hết 50 lượt gọi AI mỗi ngày (tính chung với đánh giá và gợi ý): trả 429 RATE_LIMITED kèm thời gian chờ, không gọi AI và không lưu câu hỏi.<br>4. Chức năng AI bị tắt bằng cấu hình: trả 503 AI_DISABLED, không lưu câu hỏi.<br>5. Chưa có hồ sơ hoặc thực đơn: chatbot trả lời trên thông tin hiện có và nêu rõ phần còn thiếu.<br>6. AI quá 30 giây: trả 504 AI_TIMEOUT; dịch vụ AI lỗi hoặc phản hồi rỗng: trả 502 AI_UPSTREAM_ERROR hoặc AI_EMPTY_RESPONSE. Yêu cầu chuyển sang FAILED, câu hỏi vẫn được giữ và ứng dụng hiển thị nút Thử lại.<br>7. Thử lại với cùng clientRequestId: yêu cầu FAILED được chạy lại trên cùng câu hỏi (tăng số lần thử), không tạo câu hỏi mới.<br>8. Gửi lặp cùng mã đã SUCCEEDED: trả kết quả cũ.<br>9. Gửi lặp khi còn PROCESSING hoặc hội thoại đang có câu khác chờ xử lý: trả 409 AI_REQUEST_IN_PROGRESS.<br>10. Cùng mã nhưng khác nội dung hoặc hội thoại: trả 409 CLIENT_REQUEST_ID_REUSED.<br>11. Yêu cầu PROCESSING quá 2 phút (ví dụ máy chủ khởi động lại): được coi là FAILED với AI_TIMEOUT khi có thao tác kiểm tra liên quan.<br>12. Câu hỏi về bệnh lý hoặc chấn thương: chatbot được hướng dẫn không chẩn đoán, khuyên dừng bài gây đau và gặp chuyên gia y tế.<br>13. Bước nhúng hoặc truy vấn kho tri thức lỗi, hoặc không có đoạn nào đủ ngưỡng (ví dụ câu hỏi ngoài chủ đề): vẫn trả lời như khi không có RAG, không có mục nguồn tham khảo |
| 7 | Điều kiện sau | Câu hỏi và trạng thái yêu cầu luôn được lưu; chỉ có tin nhắn của chatbot khi nhận phản hồi hợp lệ; chatbot không thay đổi hồ sơ, giáo án, lịch hay thực đơn |

### 2.3.21. Kịch bản xem nhắc nhở và đánh giá quá trình

Bảng: Đặc tả use case Xem nhắc nhở và đánh giá quá trình
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Xem nhắc nhở và đánh giá quá trình |
| 2 | Tác nhân | Người dùng; Dịch vụ AI (tác nhân hỗ trợ) |
| 3 | Mô tả | Ở đầu tab Lịch tập và tab Thực đơn, người dùng xem nhắc nhở tính bằng quy tắc và nhận xét của AI về quá trình tập luyện hoặc ăn uống |
| 4 | Điều kiện trước | Đã đăng nhập; đã có hồ sơ sức khỏe; với tập luyện cần có giáo án đang dùng, với thực đơn cần đang xem hôm nay và đã có món |
| 5 | Luồng sự kiện chính | 1. Người dùng mở tab Lịch tập hoặc tab Thực đơn; ứng dụng gọi API nhắc nhở và đánh giá của lĩnh vực tương ứng.<br>2. Backend tự lấy dữ liệu của người dùng (hồ sơ, mục tiêu, 28 ngày tập gần nhất, giáo án đang dùng, thực đơn hôm nay và 7 ngày gần nhất), không nhận dữ liệu từ ứng dụng và không gửi email, họ tên.<br>3. Backend tính tối đa 3 nhắc nhở bằng quy tắc: buổi hôm nay chưa tập, số buổi bỏ lỡ trong 7 ngày, chuỗi ngày tập, kỷ lục mới, chưa xếp lịch tuần tới; hoặc với thực đơn: bữa chưa có món theo giờ, thiếu hay vượt kcal quá 10%, protein dưới 80% mục tiêu.<br>4. Nếu hôm nay chưa có đánh giá, backend gọi AI sinh đánh giá ngắn (tóm tắt và tối đa 3 ý) theo khuôn JSON, lưu vào bảng ai_insights.<br>5. Backend trả nhắc nhở, đánh giá, số lượt đánh giá lại và số lượt gợi ý còn lại; ứng dụng hiển thị thẻ Huấn luyện viên AI.<br>6. Người dùng có thể chọn Đánh giá lại để AI viết lại đánh giá |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Chưa có hồ sơ sức khỏe: trả 409 PROFILE_REQUIRED, thẻ mời người dùng điền hồ sơ.<br>2. Chưa có giáo án đang dùng hoặc ngày đang xem chưa có món: không gọi AI, thẻ hiện nút AI gợi ý giáo án hoặc AI gợi ý thực đơn.<br>3. Mở lại tab trong cùng ngày: trả đánh giá đã lưu, không gọi AI và không tốn lượt.<br>4. AI lỗi, hết hạn mức hoặc bị tắt khi tải tự động: vẫn trả 200 với nhắc nhở, phần đánh giá rỗng kèm mã lỗi; ứng dụng vẫn hiện nhắc nhở.<br>5. Đánh giá lại quá 2 lần trong ngày: trả 429 AI_REFRESH_LIMIT; đánh giá lại thực đơn cho ngày khác hôm nay: trả lỗi VALIDATION_ERROR.<br>6. AI trả sai khuôn hai lần trong ngày: không tự gọi lại mỗi lần mở tab, chỉ gọi khi người dùng chọn Đánh giá lại |
| 7 | Điều kiện sau | Mỗi lĩnh vực có tối đa một đánh giá thành công được dùng lại trong ngày; không có dữ liệu giáo án, lịch hay thực đơn nào bị thay đổi |

### 2.3.22. Kịch bản AI gợi ý giáo án

Bảng: Đặc tả use case AI gợi ý giáo án
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | AI gợi ý giáo án |
| 2 | Tác nhân | Người dùng; Dịch vụ AI (tác nhân hỗ trợ) |
| 3 | Mô tả | Người dùng trả lời ba câu hỏi ngắn và nhận bản nháp giáo án do AI soạn từ thư viện bài tập, sau đó chỉnh sửa và lưu |
| 4 | Điều kiện trước | Đã đăng nhập; đã có hồ sơ sức khỏe; ứng dụng chỉ hiện nút khi người dùng chưa có giáo án đang dùng |
| 5 | Luồng sự kiện chính | 1. Người dùng chọn AI gợi ý giáo án ở thẻ Huấn luyện viên AI.<br>2. Người dùng chọn số buổi mỗi tuần (2 đến 6), dụng cụ (phòng tập, tạ đơn tại nhà hoặc không dụng cụ) và thời lượng mỗi buổi (30, 45, 60 hoặc 90 phút), bấm Tạo giáo án; ứng dụng sinh clientRequestId.<br>3. Backend kiểm tra lượt gợi ý trong ngày và hạn mức AI.<br>4. Backend lọc ứng viên: theo dụng cụ, độ khó suy ra từ số buổi đã tập trong 28 ngày, mỗi nhóm cơ tối đa 8 bài, ưu tiên bài có ảnh và bài đã từng tập; mỗi bài gửi kèm mã ngắn.<br>5. Backend gọi AI sinh giáo án dạng JSON theo khuôn, rồi kiểm tra mã bài, số buổi, số bài mỗi buổi theo thời lượng, số hiệp, số lần và thời gian nghỉ.<br>6. Backend lưu bản nháp vào ai_insights và trả về tên, mô tả, lý do chọn và các buổi kèm tên, ảnh bài.<br>7. Người dùng xem trước rồi chọn Chỉnh và lưu; ứng dụng mở form giáo án với bản nháp, người dùng sửa và lưu qua chức năng tạo giáo án có sẵn |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Gửi lặp cùng clientRequestId: trả lại bản nháp đã lưu, không gọi AI.<br>2. Hết 3 lượt gợi ý trong ngày: trả 429 AI_SUGGESTION_LIMIT; hết hạn mức AI chung trong ngày: trả 429 AI_RATE_LIMITED.<br>3. AI trả sai ràng buộc: backend gọi lại một lần kèm lý do; vẫn sai thì trả 422 AI_INVALID_OUTPUT và người dùng có thể thử lại cùng mã.<br>4. Dịch vụ AI lỗi hoặc hết giờ: trả 503 AI_UNAVAILABLE, không tính lượt của người dùng; AI bị tắt: 503 AI_DISABLED.<br>5. Thời lượng hoặc số buổi không hợp lệ: trả 400 VALIDATION_ERROR.<br>6. Người dùng đóng bản nháp mà không lưu: không có giáo án nào được tạo |
| 7 | Điều kiện sau | Chỉ khi người dùng lưu, một giáo án mới mới được tạo qua đúng kiểm tra của chức năng tạo giáo án; AI không tự ghi giáo án |

### 2.3.23. Kịch bản AI gợi ý thực đơn

Bảng: Đặc tả use case AI gợi ý thực đơn và áp dụng
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | AI gợi ý thực đơn và áp dụng |
| 2 | Tác nhân | Người dùng; Dịch vụ AI (tác nhân hỗ trợ) |
| 3 | Mô tả | Người dùng nhận bản nháp thực đơn cả ngày hoặc từng bữa từ danh mục món Việt, xem tổng dinh dưỡng so với mục tiêu rồi áp dụng vào thực đơn |
| 4 | Điều kiện trước | Đã đăng nhập; đã có hồ sơ sức khỏe; ngày đang xem từ hôm nay đến 7 ngày tới và còn ít nhất một bữa chính trống |
| 5 | Luồng sự kiện chính | 1. Người dùng chọn AI gợi ý thực đơn ở thẻ Huấn luyện viên AI của tab Thực đơn.<br>2. Người dùng chọn số bữa (3 hoặc 4), các bữa cần gợi ý (để trống là cả ngày) và nhập món không ăn (tùy chọn, tối đa 200 ký tự).<br>3. Backend lọc khoảng 60 món ứng viên: bỏ món dữ liệu minh họa và món khớp với phần "không ăn", chia nhóm bữa chính và bữa phụ, chọn ngẫu nhiên có trọng số theo độ gần mức kcal của bữa.<br>4. Backend gọi AI sinh thực đơn dạng JSON, kiểm tra mã món và khẩu phần 0,5 đến 3.<br>5. Backend tự tính tổng kcal, protein, carbohydrate, chất béo từ dữ liệu món; lệch mục tiêu quá 15% thì chỉnh khẩu phần món chính theo tỉ lệ; lưu bản nháp.<br>6. Ứng dụng hiển thị món theo bữa, tổng và mục tiêu.<br>7. Người dùng chọn Áp dụng; trong một giao dịch, backend thêm từng món vào thực đơn của ngày qua chức năng thêm món có sẵn và đánh dấu gợi ý đã áp dụng |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Áp dụng lần thứ hai: trả 409 SUGGESTION_ALREADY_APPLIED.<br>2. Gợi ý của người khác hoặc không tồn tại: trả 404 NOT_FOUND.<br>3. Món trong gợi ý đã bị ẩn trước khi áp dụng: trả 422 FOOD_INACTIVE, không thêm món nào.<br>4. Ngày ngoài khoảng hôm nay đến 7 ngày tới, số bữa khác 3 và 4: trả 400 VALIDATION_ERROR.<br>5. Hết lượt gợi ý, hết hạn mức AI, AI lỗi hoặc trả sai: xử lý như use case AI gợi ý giáo án.<br>6. Mất kết nối khi áp dụng: ứng dụng tải lại thực đơn để người dùng kiểm tra trước khi thử lại |
| 7 | Điều kiện sau | Thực đơn chỉ thay đổi khi người dùng bấm Áp dụng; mỗi gợi ý chỉ được áp dụng một lần; các mục thêm vào lưu bản chụp dinh dưỡng như món thêm tay |

### 2.3.24. Kịch bản quản trị bài tập

Bảng: Đặc tả use case Quản trị bài tập
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Quản trị bài tập (xem, thêm, sửa, ẩn hoặc hiện) |
| 2 | Tác nhân | Quản trị viên |
| 3 | Mô tả | Quản trị viên duy trì danh mục bài tập dùng chung cho toàn bộ người dùng |
| 4 | Điều kiện trước | Đã đăng nhập vào trang quản trị bằng tài khoản có vai trò ADMIN |
| 5 | Luồng sự kiện chính | 1. Quản trị viên mở trang Bài tập; hệ thống trả danh sách có phân trang, kể cả bài đã ẩn, có thể lọc theo từ khóa, nhóm cơ, trạng thái.<br>2. Quản trị viên chọn Thêm bài tập hoặc mở form sửa một bài.<br>3. Quản trị viên nhập tên, nhóm cơ, dụng cụ, độ khó, hướng dẫn, lỗi thường gặp, hình hoặc media (nếu có), nguồn, giấy phép; khi sửa, form mang theo revision đang xem.<br>4. Backend kiểm tra vai trò ADMIN từ cơ sở dữ liệu, định dạng dữ liệu, tên bài chưa bị trùng và revision.<br>5. Backend lưu bài và ghi nhật ký kiểm toán trong cùng giao dịch.<br>6. Danh mục phía người dùng phản ánh trạng thái hoạt động mới |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Chưa đăng nhập: trả 401; tài khoản USER gọi API quản trị: trả 403 FORBIDDEN.<br>2. Dữ liệu sai (thiếu trường, media không phải URL http hoặc https, hay không phải tệp tĩnh có sẵn): trả 400 VALIDATION_ERROR kèm lỗi theo trường; thêm mới mà có gửi revision hoặc sửa mà thiếu revision cũng bị từ chối.<br>3. Tên bài đã tồn tại: trả 409 EXERCISE_NAME_TAKEN.<br>4. Revision cũ vì người khác đã sửa: trả 409 VERSION_CONFLICT kèm currentRevision, quản trị viên phải tải lại.<br>5. Không có chức năng xóa: bài không dùng nữa được ẩn bằng cách đặt không hoạt động; bài ẩn biến mất khỏi thư viện nhưng giáo án cũ và nhật ký đã ghi không bị sửa.<br>6. Lưu không đổi gì: không tăng revision |
| 7 | Điều kiện sau | Bài tập được thêm hoặc cập nhật, revision tăng khi có thay đổi, có nhật ký kiểm toán chỉ lưu tên trường đã đổi; dữ liệu nhật ký tập và giáo án cũ giữ nguyên |

### 2.3.25. Kịch bản quản trị món ăn

Bảng: Đặc tả use case Quản trị món ăn
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Quản trị món ăn (xem, thêm, sửa, ẩn hoặc hiện) |
| 2 | Tác nhân | Quản trị viên |
| 3 | Mô tả | Quản trị viên duy trì danh mục món ăn Việt Nam và thông tin dinh dưỡng trên một khẩu phần |
| 4 | Điều kiện trước | Đã đăng nhập vào trang quản trị bằng tài khoản có vai trò ADMIN |
| 5 | Luồng sự kiện chính | 1. Quản trị viên mở trang Món ăn; hệ thống trả danh sách có phân trang, kể cả món đã ẩn, có thể lọc theo từ khóa, danh mục, trạng thái.<br>2. Quản trị viên chọn Thêm món hoặc mở form sửa; form nạp sẵn các lựa chọn danh mục, vùng miền, mức độ tin cậy, đơn vị khẩu phần.<br>3. Quản trị viên nhập tên, danh mục, mô tả khẩu phần, kcal, protein, carbohydrate, chất béo trên một khẩu phần, mức độ tin cậy, nguồn, hình ảnh; khi sửa, form mang theo revision.<br>4. Backend kiểm tra vai trò, dữ liệu, revision và điều kiện công bố.<br>5. Backend lưu món (mã món do máy chủ sinh khi thêm mới) và ghi nhật ký kiểm toán trong cùng giao dịch.<br>6. Món đang hoạt động xuất hiện trong tìm kiếm của người dùng |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Chưa đăng nhập: trả 401; tài khoản USER: trả 403 FORBIDDEN.<br>2. Món đặt hoạt động nhưng thiếu nhãn khẩu phần, nguồn hoặc mức tin cậy, hoặc kcal lệch hơn 15% so với 4 nhân protein cộng 4 nhân carbohydrate cộng 9 nhân chất béo: trả 400 VALIDATION_ERROR (lỗi ở trường kcal), món không được công bố; trường hợp kcal, protein, carbohydrate và chất béo đều bằng 0 vẫn hợp lệ.<br>3. URL ảnh hoặc nguồn không phải http hoặc https, danh mục không hợp lệ: trả 400 VALIDATION_ERROR.<br>4. Revision cũ: trả 409 VERSION_CONFLICT kèm currentRevision.<br>5. Sửa dinh dưỡng hoặc ẩn món: các mục thực đơn người dùng đã ghi giữ nguyên bản chụp và tổng; người dùng không thêm mới được món ẩn (422 FOOD_INACTIVE).<br>6. Không có chức năng xóa món |
| 7 | Điều kiện sau | Món được thêm hoặc cập nhật và có nhật ký kiểm toán; thực đơn đã ghi không thay đổi |

### 2.3.26. Kịch bản quản trị người dùng: khóa và mở khóa

Bảng: Đặc tả use case Khóa và mở khóa người dùng
| TT | Mục | Nội dung |
|---|---|---|
| 1 | Tên UC | Khóa và mở khóa người dùng |
| 2 | Tác nhân | Quản trị viên |
| 3 | Mô tả | Quản trị viên tìm tài khoản người dùng và khóa hoặc mở khóa để kiểm soát quyền truy cập |
| 4 | Điều kiện trước | Đã đăng nhập vào trang quản trị bằng tài khoản có vai trò ADMIN |
| 5 | Luồng sự kiện chính | 1. Quản trị viên mở trang Người dùng; hệ thống trả danh sách (mới nhất trước), có thể lọc theo từ khóa email hoặc họ tên và trạng thái.<br>2. Quản trị viên chọn một tài khoản và chọn Khóa, nhập lý do.<br>3. Backend kiểm tra vai trò ADMIN, tài khoản đích tồn tại, là USER và không phải chính quản trị viên đang thao tác, lý do không rỗng.<br>4. Trong một giao dịch, backend đổi trạng thái sang LOCKED, thu hồi mọi phiên và refresh token của tài khoản, ghi nhật ký kiểm toán.<br>5. Từ request kế tiếp, access token cũ của người dùng bị từ chối (401) và đăng nhập mới bị chặn.<br>6. Khi cần, quản trị viên chọn Mở khóa; trạng thái trở về ACTIVE và người dùng đăng nhập lại được |
| 6 | Luồng sự kiện phụ / ngoại lệ | 1. Khóa mà không nhập lý do: trả 400 VALIDATION_ERROR.<br>2. Tự khóa hoặc tự mở khóa chính mình: trả 422 CANNOT_CHANGE_OWN_STATUS.<br>3. Đích là tài khoản ADMIN: trả 422 ADMIN_ACCOUNT_PROTECTED.<br>4. Tài khoản không tồn tại: trả 404 NOT_FOUND.<br>5. Đặt lại đúng trạng thái đang có: trả 200, không thay đổi và không ghi nhật ký.<br>6. Người dùng bị khóa đăng nhập: trả 403 ACCOUNT_LOCKED sau khi nhập đúng mật khẩu.<br>7. Mở khóa chỉ cho phép đăng nhập mới, không phục hồi các phiên đã thu hồi; mở khóa và đặt lại mật khẩu là hai nghiệp vụ riêng |
| 7 | Điều kiện sau | Trạng thái tài khoản được đổi, mọi phiên cũ của tài khoản bị khóa đã bị thu hồi, có nhật ký kiểm toán không chứa mật khẩu, token hay dữ liệu cá nhân |
