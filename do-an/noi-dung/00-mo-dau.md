# LỜI MỞ ĐẦU

Trong những năm gần đây, nhu cầu chăm sóc sức khỏe thông qua tập luyện thể thao và ăn uống lành mạnh của người Việt Nam ngày càng tăng. Nhiều người trẻ, nhân viên văn phòng và sinh viên bắt đầu tập gym hoặc tập tại nhà với mục tiêu giảm cân, tăng cơ hoặc giữ gìn sức khỏe. Tuy nhiên, để đạt được mục tiêu, người tập không chỉ cần một giáo án phù hợp mà còn phải kiểm soát lượng calo và các chất dinh dưỡng đa lượng (đạm, tinh bột, chất béo) nạp vào mỗi ngày.

Trên thực tế, việc tự tính calo và macro gặp nhiều khó khăn. Người tập phải biết các chỉ số cơ thể như BMI, BMR, TDEE, phải tra cứu giá trị dinh dưỡng của từng món ăn rồi cộng dồn thủ công. Phần lớn các ứng dụng phổ biến hiện nay được xây dựng cho thị trường nước ngoài, cơ sở dữ liệu món ăn chủ yếu là món Âu, Mỹ, các món quen thuộc như phở, bún, cơm tấm hay canh chua thường thiếu hoặc không chính xác, giao diện và lời khuyên cũng chưa dùng tiếng Việt. Bên cạnh đó, việc theo dõi tập luyện, theo dõi ăn uống và nhận tư vấn thường nằm ở những ứng dụng tách rời nhau, khiến người dùng khó có được cái nhìn tổng hợp.

Xuất phát từ thực tế đó, em lựa chọn đề tài "Xây dựng ứng dụng di động hỗ trợ luyện tập và dinh dưỡng VieGym tích hợp trợ lý AI". Đề tài vừa có tính ứng dụng thiết thực, vừa cho phép em vận dụng các kiến thức đã học về phân tích thiết kế hệ thống, lập trình di động, lập trình web phía máy chủ, cơ sở dữ liệu và bảo mật, đồng thời tìm hiểu cách tích hợp mô hình ngôn ngữ lớn vào một hệ thống thực tế.

Mục tiêu của đề tài là xây dựng một ứng dụng Android cho phép người dùng lập hồ sơ sức khỏe và nhận mục tiêu calo, macro; tra cứu bài tập, lập lịch tập và ghi nhận buổi tập; tìm món ăn Việt Nam và lập thực đơn theo ngày; xem tổng quan trên dashboard; và trò chuyện với một trợ lý AI bằng tiếng Việt, có sử dụng dữ liệu của chính người dùng làm ngữ cảnh. Sau phiên bản MVP, ứng dụng được bổ sung tập tự do, sửa và xóa buổi tập, kỷ lục cá nhân, biểu đồ tiến bộ, lịch tháng và chuỗi ngày tập, cùng trợ lý AI có kho tri thức trích nguồn và chức năng gợi ý giáo án, thực đơn dạng bản nháp. Hệ thống có thêm trang quản trị để quản lý danh mục bài tập, món ăn và tài khoản.

Sau khi hoàn thành các đợt v1.x, em quyết định xây dựng lại hệ thống theo bản đặc tả yêu cầu phần mềm mới (SRS v3.3) bằng cách phát triển dần trên mã nguồn hiện có thay vì viết lại từ đầu. Phiên bản này gọi là VieGym v2, chia thành bảy đợt: bộ dữ liệu bài tập và món ăn (đợt 1), hợp đồng API thống nhất và giao diện xanh lá (đợt 2), tài khoản và bảo mật với mã OTP, phiên quản trị bằng cookie và nhật ký kiểm toán (đợt 3), onboarding, hồ sơ sức khỏe, dashboard và cân nặng (đợt 4), giáo án, lịch tập, buổi tập trực tiếp, kỷ lục và phân tích (đợt 5), nhật ký bữa ăn, thông báo và đồng ý sử dụng dữ liệu cho AI (đợt 6), lưu trữ media bằng MinIO và kiểm thử nghiệm thu toàn bộ (đợt 7). Tại thời điểm viết đồ án, năm đợt đầu đã được xây dựng (đợt 5 đang hoàn thiện), hai đợt sau đang ở giai đoạn thiết kế và được trình bày như kế hoạch.

Đề tài này sẽ được thực hiện với các nội dung chính như sau:

**CHƯƠNG I: GIỚI THIỆU ĐỀ TÀI VÀ LỰA CHỌN CÔNG NGHỆ**

Chương này trình bày lý do chọn đề tài, mục tiêu, phạm vi và kết quả dự kiến của ứng dụng VieGym; sau đó giới thiệu kiến trúc tổng thể và các công nghệ được lựa chọn gồm Flutter, Riverpod, Spring Boot, Spring Security, PostgreSQL, FastAPI, Google Gemini, React, TypeScript, Vite, các công cụ AI hỗ trợ phát triển (Google AI Studio, Claude Code) và các công cụ hỗ trợ khác.

**CHƯƠNG II: PHÂN TÍCH VÀ THIẾT KẾ HỆ THỐNG VIEGYM**

Chương này khảo sát yêu cầu, xác định tác nhân và các use case, mô tả kịch bản chi tiết cho các nhóm chức năng chính (luyện tập, sức khỏe và dinh dưỡng, trợ lý AI), sau đó thiết kế biểu đồ lớp, biểu đồ tuần tự có kèm các API REST được gọi và thiết kế cơ sở dữ liệu, kèm phần cập nhật thiết kế cho phiên bản v2.

**CHƯƠNG III: KẾT QUẢ CÀI ĐẶT ỨNG DỤNG VIEGYM**

Chương này trình bày môi trường cài đặt, cách triển khai hệ thống và các giao diện đã hoàn thiện của ứng dụng di động và trang quản trị theo từng nhóm chức năng, cùng kết quả của các đợt xây dựng lại v2 đã làm và tình trạng của các đợt còn lại.
