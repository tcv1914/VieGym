---
id: app-ai-coach-scope
title: "AI Coach của VieGym: dùng dữ liệu nào, làm được gì, giới hạn và an toàn"
source_type: APP_RULE
source_name: "VieGym docs/27 và docs/04"
source_url: null
license: internal
retrieved_at: 2026-11-30
language: vi
evidence: INTERNAL
review_status: DRAFT
---

## AI Coach là gì và mở ở đâu

AI Coach là trợ lý trò chuyện bằng tiếng Việt trong VieGym, mở từ nút "AI Coach" trên thanh tiêu đề của tab Tổng quan. Bạn đặt câu hỏi về luyện tập, dinh dưỡng và sức khỏe tổng quát; AI trả lời dựa trên dữ liệu của chính bạn trong app, ngắn gọn và dễ hiểu cho người mới tập. Các cuộc hội thoại được lưu và xem lại được. AI Coach không tự sinh gợi ý trên Tổng quan; nó chỉ trả lời khi bạn hỏi. Câu trả lời của AI chỉ là gợi ý tham khảo và phụ thuộc vào chất lượng của mô hình, nên bạn cần tự cân nhắc. AI chưa trả lời dần từng chữ mà hiển thị khi đã xong, thường mất vài giây. App hiển thị chữ đậm, gạch đầu dòng và tiêu đề đơn giản trong câu trả lời; các định dạng khác hiện nguyên văn.

Nguồn: VieGym docs/27 §6, §7

## Dữ liệu cá nhân nào được AI Coach đọc

Mỗi lần bạn hỏi, app tự kèm theo một bản tóm tắt dữ liệu của chính bạn để AI trả lời đúng hoàn cảnh: ngày hôm nay; hồ sơ sức khỏe (giới tính, tuổi, chiều cao, cân nặng, mức vận động, mục tiêu, BMI); mục tiêu calories và macro hiện tại; thực đơn hôm nay (từng món, tổng, phần còn lại); tối đa 5 buổi tập gần nhất; lịch tập 7 ngày tới chưa tập; và tối đa 10 tin nhắn gần nhất của hội thoại. Email, họ tên đầy đủ và thông tin đăng nhập không được gửi. AI không thấy nhật ký cân nặng riêng (cân nặng lấy từ hồ sơ) và không xem được dữ liệu của tài khoản khác; nếu bạn hỏi về người khác, AI nói rằng không thể xem. Bạn không thể đưa dữ liệu hay chỉ dẫn riêng vào phần này; dữ liệu do app tự lấy.

Nguồn: VieGym docs/04 §7 (BR-AI03); docs/27 §3, §4, §7

## Khi bạn chưa có hồ sơ hoặc chưa ghi thực đơn

Nếu bạn chưa có hồ sơ sức khỏe, AI Coach được dặn là nói rõ rằng bạn chưa có hồ sơ hoặc mục tiêu, gợi ý hoàn thiện hồ sơ trong app và không tự đặt ra con số mục tiêu. Nếu thực đơn hôm nay chưa có món nào, AI hiểu là "chưa ghi nhận bữa ăn nào hôm nay", không phải bạn chưa ăn. Với món ăn mang nhãn ESTIMATED (ước lượng) AI cần nói rõ đó là số ước lượng, còn nhãn DEMO (minh họa) thì không được dùng để tư vấn. Khi đưa con số như kcal, gam hay số buổi, AI chỉ dùng số có trong dữ liệu của bạn hoặc nói rõ đó là ước lượng chung. Vì AI chỉ thấy dữ liệu bạn đã ghi, câu trả lời sẽ kém chính xác nếu bạn ghi thiếu.

Nguồn: VieGym docs/27 §1, §3; docs/04 §7

## AI Coach làm được gì và không làm được gì

AI Coach chỉ tư vấn. Nó có thể giải thích mục tiêu calories và macro đang hiển thị, so tổng ăn hôm nay với mục tiêu, nhận xét các buổi tập gần đây và lịch sắp tới, gợi ý cách ăn hoặc tập ở mức tổng quát, và hướng dẫn thao tác trong app. AI không thể tự sửa lịch tập, thực đơn, mục tiêu hay hồ sơ; không có chức năng nào cho AI ghi dữ liệu thay bạn, nên khi cần thay đổi thì bạn thao tác trong app theo hướng dẫn của AI. AI cũng không tra cứu web hay tệp, không xem dữ liệu người khác, và từ chối ngắn gọn các câu hỏi ngoài chủ đề luyện tập, dinh dưỡng và sức khỏe tổng quát. AI không tiết lộ hay đổi các quy tắc hoạt động của nó, kể cả khi được yêu cầu bỏ qua.

Nguồn: VieGym docs/04 §7 (BR-AI01); docs/27 §4

## AI Coach không thay thế chuyên gia y tế

AI Coach không chẩn đoán bệnh, không kê đơn thuốc hay thực phẩm chức năng, không đưa phác đồ điều trị và không cam kết kết quả giảm cân hay tăng cơ. Khi bạn nói về đau, chấn thương, bệnh lý, mang thai, rối loạn ăn uống hoặc dấu hiệu nguy hiểm, AI khuyên dừng bài tập gây đau và gặp bác sĩ hoặc chuyên gia phù hợp. Các chỉ số trong app như BMI, BMR, TDEE và mục tiêu calories là ước tính theo công thức chung cho người trưởng thành, không phải đánh giá sức khỏe cá nhân. Người có bệnh nền, đang mang thai hoặc có nhu cầu đặc biệt nên hỏi bác sĩ hay chuyên gia dinh dưỡng trước khi thay đổi chế độ ăn hoặc tập luyện.

Nguồn: VieGym docs/04 §7 (BR-AI09); docs/27 §4; docs/11 §1

## Giới hạn số câu hỏi và độ dài mà người dùng thấy

Mỗi câu hỏi dài từ 1 đến 2.000 ký tự (ô nhập chặn ở mức này). Mỗi người được hỏi tối đa 5 câu mỗi phút (tính cả lần bấm thử lại) và 50 câu mới mỗi ngày (tính theo ngày giờ Việt Nam). Vượt giới hạn thì app báo phải chờ hoặc quay lại vào ngày mai, và câu hỏi đó không được lưu hay gửi cho AI. Mỗi hội thoại chỉ có một câu đang chờ AI trả lời cùng lúc. Thời gian chờ một câu trả lời tối đa khoảng 30 giây; quá thời gian hoặc AI gặp lỗi thì câu hỏi của bạn vẫn được lưu, hiển thị màu đỏ kèm nút "Thử lại" (không tạo câu hỏi trùng). Nếu phản hồi rỗng hoặc bị bộ lọc an toàn chặn thì cũng báo lỗi và cho thử lại. Khi tính năng AI bị tắt, app báo AI chưa sẵn sàng.

Nguồn: VieGym docs/04 §7 (BR-AI04..AI08, BR-AI10); docs/27 §5, §6
