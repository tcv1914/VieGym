# KẾT LUẬN

Đề tài "Xây dựng ứng dụng di động hỗ trợ luyện tập và dinh dưỡng VieGym tích hợp trợ lý AI" hướng tới việc đưa quản lý lịch tập, theo dõi dinh dưỡng từ món ăn Việt và tư vấn của chatbot vào cùng một ứng dụng Android, trong đó chatbot trả lời dựa trên dữ liệu của chính người dùng. Em đã xây dựng hệ thống gồm ứng dụng Flutter, máy chủ Spring Boot với cơ sở dữ liệu PostgreSQL, dịch vụ AI FastAPI gọi Gemini và trang quản trị React. Sau các đợt v1.x, em xây dựng lại hệ thống theo đặc tả SRS v3.3 (phiên bản v2) bằng cách sửa dần trên mã nguồn hiện có; năm trong bảy đợt đã được làm (đợt 5 đang hoàn thiện) và hai đợt còn lại đã được thiết kế. Phần này tổng hợp kết quả đạt được, các hạn chế còn tồn tại và hướng phát triển.

**Kết quả đạt được**

- Hoàn thành các chức năng bắt buộc trong phạm vi đề ra: đăng ký, đăng nhập, đăng xuất; hồ sơ sức khỏe và tính BMI, BMR, TDEE, calo và macro mục tiêu; thư viện bài tập; giáo án và lịch tập tuần; ghi buổi tập và lịch sử; tra cứu món ăn Việt và thực đơn ngày; dashboard tổng hợp; chatbot AI tiếng Việt có lưu hội thoại.
- Hoàn thành các chức năng hỗ trợ: theo dõi cân nặng có biểu đồ, đặt lại mật khẩu bằng mã gửi qua email và trang quản trị quản lý bài tập, món ăn, người dùng kèm nhật ký kiểm toán ghi ở phía máy chủ.
- Sau MVP, hoàn thành thêm bốn đợt mở rộng: tập tự do, sửa và xóa buổi tập, kỷ lục cá nhân và biểu đồ tiến bộ (v1.1); lịch tháng và chuỗi ngày tập (v1.2); nhắc nhở, đánh giá quá trình và gợi ý giáo án, thực đơn bằng AI theo nguyên tắc AI chỉ tạo bản nháp, cùng giao diện năm tab có tab con (v1.3); xóa giáo án có xóa mềm để giữ lịch sử và bổ sung giáo án mẫu (v1.4).
- Tích hợp kho tri thức RAG cho chatbot: 166 đoạn tài liệu công khai được nhúng vector và lưu trong PostgreSQL với pgvector, truy xuất lai vector và toàn văn, câu trả lời có trích dẫn và mục nguồn tham khảo; ngưỡng truy xuất được chọn dựa trên bộ 45 câu đánh giá (hit@5 40/40, MRR 0,93 ở ngưỡng 0,68).
- Xây dựng cơ sở dữ liệu có sẵn 1.327 bài tập (32 bài biên soạn ở bản MVP và 1.295 bài bổ sung từ exercises-dataset), 12 giáo án mẫu và 912 món Việt hiển thị (nhập từ 1.024 bản ghi nguồn của Viện Dinh dưỡng Quốc gia, trong đó 928 món được nhập và 16 món lệch số liệu được ẩn chờ rà soát), có ghi nguồn và mã bản ghi ở từng món.
- Thiết kế bảo mật nhiều lớp: JWT ký RSA kèm kiểm tra phiên ở mỗi yêu cầu, refresh token xoay vòng và thu hồi khi bị dùng lại, mọi truy vấn dữ liệu cá nhân lọc theo người dùng trong token, giới hạn tần suất đăng nhập, đặt lại mật khẩu và chatbot, tách quyền quản trị.
- Bảo đảm tính nhất quán của dữ liệu: số liệu dinh dưỡng được lưu lại tại thời điểm thêm món, ghi buổi tập an toàn khi gửi lặp và khi mất mạng, chống ghi trùng và hoàn tác giao dịch khi lỗi giữa chừng.
- Đóng gói được môi trường staging chạy toàn bộ bằng Docker Compose và bản APK `1.0.0-rc.1` trỏ đúng môi trường thử nghiệm.
- Xây dựng lại theo đặc tả SRS v3.3 (phiên bản v2), đã làm năm đợt: bộ dữ liệu bài tập và món ăn có kiểm soát nguồn và giấy phép với trình nhập chỉ thêm mới (đợt 1); hợp đồng API thống nhất, giao diện xanh lá và danh mục (đợt 2); đăng ký bằng OTP, phiên quản trị bằng cookie và CSRF, nhật ký kiểm toán (đợt 3); onboarding 11 bước, hồ sơ sức khỏe theo công thức của đặc tả, dashboard và cân nặng, đã kiểm thử tay 16 bước đạt (đợt 4); giáo án, lịch có trạng thái bỏ lỡ, buổi tập trực tiếp có đồng hồ nghỉ, kỷ lục, phân tích và phục hồi nhóm cơ (đợt 5, đang hoàn thiện).
- Thiết kế đã chốt cho hai đợt còn lại: nhật ký bữa ăn theo gam kèm cảnh báo macro, thông báo trong ứng dụng và đồng ý sử dụng dữ liệu cho AI (đợt 6); lưu media bằng MinIO và kiểm thử nghiệm thu 21 bước (đợt 7).

**Hạn chế còn tồn tại**

- Một số phần chưa được kiểm thử tay trên thiết bị: màn Tổng quan (12 bước), trang quản trị trên trình duyệt (18 bước), hành trình tích hợp 13 bước trên staging, cùng các kịch bản kiểm thử cuối trên bản APK phát hành thử (hành trình E2E, mất mạng và vòng đời ứng dụng, cỡ chữ lớn, bàn phím che nút). Các phần này chỉ có kiểm thử tự động và qua API. Chatbot có RAG, nhắc nhở, đánh giá và gợi ý của AI (v1.3) và xóa giáo án, giáo án mẫu mới (v1.4) cũng chưa có kết quả kiểm thử tay; trang admin và các kịch bản QA trên staging chưa được chạy lại sau các đợt bổ sung. Do đó bản `1.0.0-rc.1` chưa được gắn nhãn release candidate.
- Ở v1 (luồng này được làm lại bằng OTP ở v2 và cần kiểm thử tay lại), chức năng "Gửi lại mã" ở màn quên mật khẩu chưa xác nhận được trên điện thoại: lần kiểm thử ngày 13 phía máy chủ không ghi nhận đủ yêu cầu (BUG-02 còn mở). Trường hợp access token hết hạn thật sau 15 phút trên thiết bị cũng chưa kiểm tra tay (BUG-06), dù đã có kiểm thử tự động. Em chưa thử gửi email đặt lại mật khẩu qua máy chủ thư thật, chỉ kiểm thử qua hộp thư thử nghiệm.
- Chatbot dùng khóa Gemini gói miễn phí, chỉ khoảng 20 yêu cầu mỗi ngày cho cả dự án, thấp hơn giới hạn 50 câu mỗi ngày mỗi người dùng của backend; khi hết hạn mức ứng dụng báo lỗi chung và việc thử lại không có tác dụng đến hôm sau. Vì vậy việc đánh giá chatbot mới có 19 trên 55 lượt có câu trả lời (đều đạt), nhóm câu hỏi vượt phạm vi sức khỏe và nhóm chèn lệnh chưa có kết quả chính thức và chưa đủ cơ sở để đưa ra tỷ lệ chính xác. Chatbot đôi khi viết số thập phân bằng dấu chấm và chưa có tóm tắt tuần trong ngữ cảnh nên có lần nói sai về số buổi trong tuần. Từ đợt v1.3, đánh giá và gợi ý AI dùng chung hạn mức này, RAG còn thêm một lượt gọi nhúng cho mỗi câu hỏi, nên một buổi demo dễ chạm giới hạn 20 yêu cầu của gói miễn phí.
- Hệ thống chỉ hỗ trợ Android, chưa thử trên máy ảo; bản APK hiện ký bằng khóa gỡ lỗi nên chưa phải sản phẩm phát hành cuối.
- Hệ thống chưa triển khai lên máy chủ thật: staging chỉ chạy nội bộ trên máy phát triển, kết nối qua cáp USB, chưa có HTTPS, chưa kiểm tra truy cập qua Wi-Fi hoặc Internet, chưa kiểm thử xâm nhập hạ tầng và chưa quét lỗ hổng động.
- Dữ liệu và nội dung: ảnh và số liệu món ăn thuộc bản quyền của Viện Dinh dưỡng Quốc gia, cần xin phép trước khi phát hành công khai; ảnh minh họa bài tập của Gym Visual đã được bỏ ở v2 vì giấy phép chỉ cấp cho kho gốc, bài tập hiện được minh họa bằng sơ đồ nhóm cơ. Nội dung hướng dẫn bài tập và các giáo án mẫu chưa được huấn luyện viên có chuyên môn rà soát; hướng dẫn của 1.295 bài bổ sung là bản dịch máy chưa duyệt. Các đoạn trong kho tri thức đều ở trạng thái bản nháp (DRAFT), tài liệu của ACSM và WHO có giấy phép không thương mại nên chỉ dùng trong đồ án và có ghi nguồn. 96 bản ghi món thiếu số liệu không được nhập và 16 món chờ rà soát bị ẩn. Số liệu món tính theo phần ăn của nguồn; việc nhập theo gam nằm trong kế hoạch đợt 6 của v2.
- Một số giới hạn chức năng: lịch tập chưa có trạng thái bỏ lỡ ở v1 (đã bổ sung ở v2), chưa hỗ trợ video bài tập (kế hoạch đợt 7), thực đơn gợi ý thường chỉ một món mỗi bữa và ngưỡng chỉnh 15% so với mục tiêu còn rộng với mục tiêu giảm cân, tìm toàn văn trong kho tri thức chưa bỏ dấu, thực đơn ngày cũ so với mục tiêu hiện tại, không hỗ trợ dùng khi không có mạng.
- Một số điểm bảo mật chấp nhận ở mức MVP: bộ đếm giới hạn đăng nhập lưu trong bộ nhớ một máy chủ, đăng ký chưa giới hạn tần suất và cho phép dò email đã đăng ký, react-router 6 còn một cảnh báo chỉ vá ở phiên bản 7 (đã chặn tại chỗ dùng), chưa có công việc dọn phiên và mã hết hạn.
- Hạn chế riêng của v2: đợt 5 chưa commit và chưa kiểm thử tay trên thiết bị; đợt 6 và 7 mới ở mức thiết kế; các bảng kiểm thử tay, staging và hình vẽ phân tích thiết kế (một phần use case, lớp, tuần tự, ERD) của v1 chưa được cập nhật hết cho v2; công thức năng lượng tiêu hao ước tính (MET) là quy ước của em vì đặc tả không có công thức; thông báo chỉ nằm trong ứng dụng, không có thông báo đẩy từ máy chủ; chưa có số liệu tổng hợp cuối cùng về số bài và số món của bộ dữ liệu v2.

**Hướng phát triển**

- Hoàn thiện v2: kiểm thử tay đợt 5, xây dựng đợt 6 (nhật ký bữa ăn theo gam, thông báo trong ứng dụng, đồng ý sử dụng dữ liệu cho AI) và đợt 7 (media MinIO, kiểm thử nghiệm thu 21 bước), dựng lại staging cho v2.
- Hoàn tất các phần kiểm thử còn thiếu: chạy hết các bảng kiểm thử tay ở trên thiết bị, chạy lại ma trận phân quyền sau khi nâng phụ thuộc và hoàn thành đánh giá chatbot khi có hạn mức mới hoặc khóa trả phí; sau đó mới gắn nhãn phát hành.
- Chuyển sang khóa Gemini trả phí hoặc có hạn mức phù hợp, hiển thị thông báo "hết lượt hôm nay" khi nhà cung cấp trả lỗi hạn mức, tách lỗi kết nối với lỗi quá thời gian chờ, thêm tóm tắt tuần vào ngữ cảnh chatbot và hướng dẫn định dạng số theo kiểu Việt Nam.
- Triển khai lên máy chủ có HTTPS, đặt máy chủ trung gian tin cậy để lấy địa chỉ IP thật của máy khách, dùng kho lưu bộ đếm dùng chung (Redis hoặc cơ sở dữ liệu) cho giới hạn tần suất, ký APK bằng khóa phát hành và thiết lập sao lưu cơ sở dữ liệu.
- Xin phép Viện Dinh dưỡng Quốc gia về dữ liệu món ăn trước khi phát hành công khai (ảnh bài tập của Gym Visual đã bỏ ở v2); nhờ chuyên gia rà soát giáo án mẫu và nội dung bài tập.
- Bổ sung công việc dọn phiên, token và mã OTP hết hạn; rà soát giới hạn tần suất đăng ký sau khi có OTP (màn xem nhật ký kiểm toán đã có ở v2).
- Các chức năng trong nhóm "chỉ làm nếu còn thời gian" của phạm vi MVP còn chưa thực hiện: đăng nhập bằng Google hoặc Facebook (hoãn vì cần khóa ứng dụng thật) và thông báo đẩy từ máy chủ; thông báo nhắc lịch trong ứng dụng đã nằm trong kế hoạch đợt 6 của v2.
- Mở rộng phần AI: GraphRAG trên đồ thị bài tập (thư mục `knowledge/exercise-graph/` đã nối 1.327 bài với bộ dữ liệu gốc) và bảng thành phần thực phẩm dạng dữ liệu có cấu trúc; nhờ chuyên gia duyệt các đoạn tri thức rồi chỉ dùng đoạn đã duyệt; gợi ý thực đơn nhiều ngày và tự điều chỉnh giáo án định kỳ dựa trên tiến bộ.
- Các hướng ngoài phạm vi của đề tài này có thể nghiên cứu về sau: nhận diện món ăn bằng ảnh, phân tích tư thế tập bằng camera, đồng bộ với thiết bị theo dõi sức khỏe và hỗ trợ nền tảng iOS.

# TÀI LIỆU THAM KHẢO

1. Google. Flutter documentation. https://docs.flutter.dev
2. Remi Rousselet. Riverpod documentation. https://riverpod.dev
3. VMware (Broadcom). Spring Boot Reference Documentation. https://docs.spring.io/spring-boot/reference/
4. VMware (Broadcom). Spring Security Reference. https://docs.spring.io/spring-security/reference/
5. PostgreSQL Global Development Group. PostgreSQL Documentation. https://www.postgresql.org/docs/
6. Redgate. Flyway Documentation. https://documentation.red-gate.com/flyway
7. Sebastián Ramírez. FastAPI documentation. https://fastapi.tiangolo.com
8. Google. Gemini API documentation. https://ai.google.dev/gemini-api/docs
9. Meta Open Source. React documentation. https://react.dev
10. Vite. Vite Guide. https://vite.dev/guide/
11. Docker Inc. Docker Documentation (bao gồm Docker Compose). https://docs.docker.com
12. Testcontainers. Testcontainers for Java. https://java.testcontainers.org
13. M. Jones, J. Bradley, N. Sakimura. RFC 7519: JSON Web Token (JWT). IETF, tháng 5 năm 2015. https://datatracker.ietf.org/doc/html/rfc7519
14. OWASP Foundation. OWASP API Security Top 10. https://owasp.org/API-Security/
15. Viện Dinh dưỡng Quốc gia. Tra cứu giá trị dinh dưỡng món ăn (nguồn dữ liệu và ảnh món ăn, tải ngày 04/11/2026). https://viendinhduong.vn/vi/cong-cu-va-tien-ich/gia-tri-dinh-duong-mon-an
16. M. D. Mifflin, S. T. St Jeor, L. A. Hill, B. J. Scott, S. A. Daugherty, Y. O. Koh. A new predictive equation for resting energy expenditure in healthy individuals. The American Journal of Clinical Nutrition, 51(2), 241-247, 1990. https://pubmed.ncbi.nlm.nih.gov/2305711/
17. hasaneyldrm. exercises-dataset (nguồn phân loại và hướng dẫn gốc của thư viện bài tập, giấy phép MIT). https://github.com/hasaneyldrm/exercises-dataset
18. Gym visual. Ảnh và ảnh động minh họa bài tập (bản quyền thuộc Gym visual, có trong exercises-dataset). https://gymvisual.com/
19. P. Lewis và cộng sự. Retrieval-Augmented Generation for Knowledge-Intensive NLP Tasks. Advances in Neural Information Processing Systems 33 (NeurIPS 2020). https://arxiv.org/abs/2005.11401
20. G. V. Cormack, C. L. A. Clarke, S. Büttcher. Reciprocal Rank Fusion outperforms Condorcet and individual Rank Learning Methods. SIGIR 2009. https://doi.org/10.1145/1571941.1572114
21. pgvector. Open-source vector similarity search for Postgres. https://github.com/pgvector/pgvector
22. World Health Organization. WHO guidelines on physical activity and sedentary behaviour, 2020. https://www.who.int/publications/i/item/9789240015128
