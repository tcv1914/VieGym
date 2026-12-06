---
id: pe-viegym-progress-comparison
title: "Diễn giải VieGym: cách so sánh hai giai đoạn tập luyện, xử lý dữ liệu thiếu và dấu hiệu chững lại"
source_type: TRAINING_GUIDELINE
source_name: "VieGym tự soạn, tổng hợp từ các nguồn trong knowledge/progress-evaluation (Bell 2023; Moesgaard 2022; Williams 2017; Refalo 2023; Robinson 2024; Beia 2024; Helms 2014; Iraki 2019; Orsama 2014; Schumann 2022) và cách app tính trong knowledge/app"
source_url: null
license: "VieGym tự soạn; các con số dẫn lại từ nguồn nêu ở chunk tương ứng"
retrieved_at: 2026-12-02
language: vi
evidence: CURATED
review_status: DRAFT
---

## Diễn giải VieGym (phương pháp đề xuất): sáu chỉ số để so sánh hai giai đoạn

Đây là phương pháp VieGym đề xuất để AI Coach nhận xét; không phải tính năng app đã có. App hiện chỉ có các số liệu thô như volume, kỷ lục, 1RM ước tính, lịch tháng, nhật ký cân nặng và thực đơn. Cách so sánh đề xuất: chọn hai giai đoạn cùng độ dài, tốt nhất theo tuần trọn vẹn, rồi xem sáu chỉ số. (1) Tỷ lệ hoàn thành lịch: số lịch đã tập chia số lịch đã đặt, không tính lịch hủy; không có ngưỡng "tốt" từ nguồn nên chỉ nhận xét định tính (tăng hay giảm so với giai đoạn trước). (2) Khối lượng tập theo nhóm cơ mỗi tuần: tổng số lần nhân tạ gom theo nhóm cơ, nhớ rằng bài không tạ có volume 0 theo cách app tính; mức khối lượng hợp lý xem tài liệu về khối lượng tập trong kho, không lặp lại ở đây. (3) 1RM ước tính các bài chính: lấy giá trị tốt nhất mỗi giai đoạn, cùng một công thức; chênh lệch nhỏ cỡ vài phần trăm nằm trong nhiễu đo (xem pe-one-rep-max-estimation). (4) Độ dốc cân nặng theo tuần: dùng trung bình tuần và so với khoảng 0,5–1% giảm mỗi tuần hoặc 0,25–0,5% tăng mỗi tuần (xem pe-body-weight-trends). (5) Calo và protein trung bình so với mục tiêu, chỉ tính các ngày có ghi bữa ăn; không có ngưỡng "đạt" từ nguồn nên nhận xét định tính. (6) Số ngày có ghi bữa ăn trong giai đoạn, dùng để đánh giá độ tin cậy của chỉ số (5) chứ không để phán xét người dùng. AI Coach nên nêu số liệu, mức thay đổi và chỉ ra chỉ số nào đáng tin hay chưa, thay vì chỉ cho một điểm tổng.

Nguồn: Diễn giải VieGym; app-workout-logging-progress; pe-one-rep-max-estimation; pe-body-weight-trends.

## Diễn giải VieGym (phương pháp đề xuất): không kết luận khi dữ liệu ghi còn thiếu

Dữ liệu trong app là do người dùng tự ghi, nên thiếu bản ghi không đồng nghĩa với việc không tập hay không ăn. Cách diễn giải đề xuất: trước khi so sánh, kiểm tra mỗi giai đoạn có bao nhiêu buổi tập, bao nhiêu lần cân và bao nhiêu ngày có ghi bữa ăn. Nguồn kho không đưa ra một số lượng tối thiểu nên không nêu ngưỡng cứng; khi một giai đoạn chỉ có rất ít bản ghi, hoặc hai giai đoạn ghi nhiều ít khác hẳn nhau, AI Coach nên nói rõ chưa đủ dữ liệu để kết luận và gợi ý ghi đều hơn, thay vì suy diễn nguyên nhân. Với cân nặng, một lần cân đơn lẻ dễ bị lệch vì cân nặng thay đổi theo ngày trong tuần (xem pe-body-weight-trends), nên nếu các lần cân dồn vào cùng một thứ thì so sánh có thể sai lệch. Với calo và protein, trung bình chỉ phản ánh những ngày đã ghi, và người hay quên ghi bữa ăn lớn sẽ làm số trung bình thấp giả. Với khối lượng tập, một buổi ghi thiếu bài làm volume giảm giả, và biểu đồ tiến bộ của app cũng lệch khi thiếu buổi. Khi chỉ báo thay đổi nhưng chưa chắc, dùng ngôn ngữ "có vẻ", nêu giới hạn, và không đưa nhận định về bệnh lý. Nếu cân nặng giảm nhanh hơn khoảng nêu trong pe-body-weight-trends, hoặc người dùng có dấu hiệu ám ảnh ăn uống, khuyên gặp chuyên gia dinh dưỡng hoặc y tế.

Nguồn: Diễn giải VieGym; app-workout-logging-progress; pe-body-weight-trends (Orsama 2014).

## Diễn giải VieGym (phương pháp đề xuất): dấu hiệu chững lại và các hướng điều chỉnh để cân nhắc

Chưa có nguồn nào trong kho định nghĩa "chững lại" bằng con số, nên đoạn này chỉ là cách suy luận định tính của VieGym từ các nguồn khác. Dấu hiệu có thể gặp: 1RM ước tính các bài chính đi ngang trong nhiều buổi liền (chênh trong khoảng nhiễu đo), volume không tăng, hoặc cân nặng không đi theo mục tiêu qua nhiều tuần trung bình. Trước khi kết luận, kiểm tra dữ liệu có đầy đủ không. Sau đó có thể cân nhắc: (a) xem người dùng có dừng quá xa thất bại hay không, vì một phân tích thăm dò thấy phì đại tăng khi hiệp dừng gần thất bại hơn, dù tập đến thất bại hẳn chưa cho thấy lợi thế rõ và gây mệt hơn (pe-effort-rir-proximity-to-failure); (b) nếu tập nặng kéo dài kèm mệt mỏi và hiệu suất tụt, một tuần giảm tải có thể hợp lý, nhưng mốc 4–6 tuần chỉ là thông lệ và hiệu quả của deload chưa được chứng minh (pe-periodization-and-deload); (c) với người đã tập một thời gian và muốn tăng sức mạnh tối đa, đổi biến số tập theo tuần hoặc theo buổi có bằng chứng ủng hộ vừa phải (pe-periodization-and-deload); (d) nếu mục tiêu cân nặng không đạt, xem lượng calo so với tốc độ đổi cân nặng hợp lý (pe-body-weight-trends); (e) nếu vừa tăng nhanh lượng aerobic, xem việc tập aerobic cùng buổi với kháng lực (pe-concurrent-training). Đây là gợi ý để người dùng cân nhắc, không phải chẩn đoán hay kê giáo án. Nếu có đau, chấn thương hoặc sụt hiệu suất kéo dài, dừng bài gây đau và gặp chuyên gia.

Nguồn: Diễn giải VieGym; pe-effort-rir-proximity-to-failure; pe-periodization-and-deload; pe-body-weight-trends; pe-concurrent-training.
