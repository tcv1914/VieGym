# KẾT LUẬN

Với đề tài “Xây dựng ứng dụng di động hỗ trợ luyện tập và dinh dưỡng VieGym tích hợp trợ lý AI”, em đã phát triển ứng dụng Android cho phép người tập đối chiếu lịch tập và nhật ký bữa ăn với mục tiêu cá nhân. Khi người tập đồng ý, trợ lý AI sử dụng dữ liệu này để đưa ra gợi ý bằng tiếng Việt.

## Kết quả đạt được

Dựa trên hồ sơ sức khỏe, VieGym ước tính nhu cầu năng lượng và xác định mục tiêu dinh dưỡng hằng ngày. Người tập có thể lập giáo án, ghi kết quả từng hiệp, xem biểu đồ tiến bộ và theo dõi năng lượng của từng bữa ăn. Hệ thống lưu mục tiêu và giá trị dinh dưỡng tại thời điểm ghi nhật ký. Nhờ đó, việc cập nhật hồ sơ hoặc danh mục món ăn không làm thay đổi số liệu của những ngày trước.

Em đã phân loại bài tập theo 20 nhóm cơ và 20 loại thiết bị. Người tập có thể lựa chọn trong số 12 giáo án mẫu, tra cứu 1.257 bài tập và lập thực đơn từ 930 món ăn Việt Nam có ghi nguồn và mức chất lượng dữ liệu.

Về kỹ thuật, em phát triển ứng dụng di động bằng Flutter và trang quản trị bằng React. Máy chủ Spring Boot quản lý dữ liệu trên PostgreSQL, phân quyền truy cập và ghi nhật ký thao tác quản trị. Nếu ứng dụng gửi lại yêu cầu kết thúc buổi tập do kết nối gián đoạn, máy chủ nhận diện yêu cầu đã xử lý để tránh ghi trùng kết quả.

Để trợ lý AI có thể trích dẫn nguồn, em tích hợp cơ chế sinh câu trả lời có hỗ trợ truy xuất thông tin (RAG). Hệ thống kết hợp tìm kiếm theo ngữ nghĩa và tìm kiếm toàn văn trên 166 đoạn tài liệu. Dịch vụ FastAPI chuyển các đoạn phù hợp cho Gemini để tạo câu trả lời. Với giáo án và thực đơn, hệ thống kiểm tra cấu trúc bản nháp, đối chiếu nội dung với danh mục và chỉ áp dụng khi người dùng xác nhận.

Trong bộ 45 câu hỏi dùng để hiệu chỉnh ngưỡng truy xuất, 40 câu có tài liệu tham chiếu. Ở ngưỡng tương đồng 0,68, hệ thống tìm được ít nhất một đoạn phù hợp trong năm kết quả đầu cho cả 40 câu (Hit@5 đạt 40/40). Giá trị trung bình nghịch đảo thứ hạng của đoạn phù hợp đầu tiên (MRR) đạt 0,93. Hệ thống không trả về tài liệu cho ba câu ngoài chủ đề và hai câu nhạy cảm.

Trong đợt kiểm thử tự động ngày 15/12/2026, cả 261 ca kiểm thử phía máy chủ và 230 ca kiểm thử ứng dụng di động đều đạt. Qua kiểm thử tích hợp, em đã xác nhận rằng khi người dùng rút lại sự đồng ý, hệ thống ngừng gửi lịch sử hội thoại và dữ liệu cá nhân cho dịch vụ AI.

## Hạn chế của đề tài

Bộ câu hỏi đánh giá cũng là bộ câu hỏi em dùng để chọn ngưỡng truy xuất. Vì vậy, kết quả trên chưa đủ để kết luận về khả năng xử lý câu hỏi mới hay độ chính xác của câu trả lời do AI tạo ra. Chất lượng thực đơn gợi ý còn hạn chế. Trong một lần thử, trợ lý đề xuất thực đơn bốn bữa với tổng năng lượng 2.335 kcal, cao hơn 270 kcal so với mục tiêu 2.065 kcal. Một số bữa chỉ gồm một món.

Tại thời điểm kiểm thử, cả 930 món ăn công khai đều thiếu thông tin về khối lượng mỗi phần. Người dùng vì thế chỉ có thể ghi các món này theo số phần ăn. Em mới kiểm chứng chức năng quy đổi theo gam với dữ liệu thử có khối lượng xác định.

Phạm vi thử nghiệm hiện giới hạn ở ứng dụng Android và máy chủ cục bộ. Em chưa kiểm thử đầy đủ trên nhiều thiết bị, đặc biệt khi mất kết nối kéo dài trong buổi tập, nhận thông báo hoặc phát video. Hạn mức của Gemini cũng có thể làm gián đoạn việc đánh giá trợ lý AI khi cần thực hiện nhiều lượt hỏi đáp liên tiếp.

## Hướng phát triển

Trước mắt, em đề xuất bổ sung khối lượng mỗi phần ăn từ nguồn có thể kiểm chứng và so sánh kết quả tính theo số phần với kết quả tính theo gam. Trước khi phát hành, cần xác minh quyền sử dụng dữ liệu và hình ảnh, đồng thời phối hợp với chuyên gia để rà soát giáo án mẫu, hướng dẫn bài tập và nội dung kho tri thức.

Đối với trợ lý AI, em đề xuất xây dựng bộ câu hỏi độc lập từ các tình huống sử dụng thực tế. Ba nội dung cần đánh giá riêng gồm khả năng tìm đúng tài liệu, độ chính xác của câu trả lời và mức độ phù hợp của từng trích dẫn. Với thực đơn gợi ý, em sẽ đo độ lệch năng lượng so với mục tiêu và số món khác nhau trong mỗi bữa.

Để chuẩn bị cho việc triển khai, em sẽ kiểm thử khả năng khôi phục buổi tập sau khi mất mạng trên nhiều thiết bị Android, kiểm thử tải và thiết lập sao lưu định kỳ. Sau đó, em đề xuất thử nghiệm VieGym với người tập trong nhiều tuần. Tỷ lệ hoàn thành các buổi tập theo lịch và số ngày ghi nhật ký bữa ăn mỗi tuần sẽ là cơ sở để đánh giá mức độ duy trì kế hoạch của người tập.
