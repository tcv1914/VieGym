---
id: app-workout-logging-progress
title: "Ghi buổi tập, kỷ lục cá nhân, biểu đồ tiến bộ, lịch tháng và chuỗi ngày tập"
source_type: APP_RULE
source_name: "VieGym docs/18, docs/42 và docs/43"
source_url: null
license: internal
retrieved_at: 2026-11-30
language: vi
evidence: INTERNAL
review_status: DRAFT
---

## Ghi một buổi tập theo lịch

Khi đến ngày tập, bạn mở lịch và chọn "Bắt đầu tập" để ghi kết quả. Một buổi ghi cần ít nhất một bài và mỗi bài ít nhất một hiệp; bạn không cần tập đủ kế hoạch, bài không tập thì bỏ chọn và app không tạo hiệp giả. Mỗi hiệp nhập số lần (nguyên, 1–1000) và mức tạ (0–999,99 kg, tối đa hai số lẻ). Mức tạ phải nhập rõ, để trống không được hiểu là 0; bài không dùng tạ thì nhập 0. Mức tạ là tạ ngoài đúng số đang cầm hoặc đeo; app không quy đổi tạ đôi, từng bên hay cân nặng cơ thể. Mỗi bài tối đa 20 hiệp, mỗi buổi tối đa 20 bài. Bạn không ghi được cho lịch ở ngày tương lai; muốn tập sớm thì dời lịch về hôm nay trước. Lịch ở ngày đã qua vẫn ghi bù được và buổi tập được tính vào ngày của lịch. Mỗi lịch chỉ có một buổi tập; gửi lại sẽ báo đã ghi trước đó và mở buổi đã lưu.

Nguồn: VieGym docs/18 §2; docs/04 §4 (BR-W05, BR-W06, BR-W08, BR-W09)

## Tập tự do, sửa và xóa buổi đã ghi

Ngoài buổi theo lịch, bạn có thể ghi "Tập tự do" không gắn lịch: đặt tên buổi (1–100 ký tự), chọn ngày là hôm nay hoặc tối đa 30 ngày trước, rồi thêm bài từ thư viện (chỉ bài còn hoạt động). Tập tự do không tạo hay đổi lịch nào. Bạn có thể sửa buổi đã ghi: thay toàn bộ bài và hiệp, giờ, ghi chú, và đổi tên buổi nếu là buổi tự do; không đổi được ngày tập. Nếu buổi đã được sửa ở nơi khác, app báo "Buổi tập đã được sửa ở nơi khác" và tải lại. Bạn cũng có thể xóa buổi đã ghi: buổi bị xóa hẳn, và nếu đó là buổi theo lịch thì lịch quay về trạng thái chưa tập để ghi lại được. Tên bài, tên buổi lưu sẵn lúc ghi nên đổi tên hay ẩn bài trong thư viện sau này không làm đổi lịch sử.

Nguồn: VieGym docs/42 §3 (F1–F3); docs/04 §4 (BR-W10, BR-W11, BR-W12)

## Volume và tổng số lần trong lịch sử tập

Lịch sử tập hiển thị mỗi buổi với số bài, số hiệp, tổng số lần và volume. Volume (khối lượng tập) là tổng của số lần nhân với mức tạ của từng hiệp, tính bằng kg: totalVolume = Σ (reps × kg). Ví dụ 3 hiệp, mỗi hiệp 10 lần với tạ 40 kg có volume = 3 × 10 × 40 = 1.200 kg. Volume chỉ tính tạ ngoài: bài không tạ (như hít đất bằng cân nặng cơ thể) có volume 0 nhưng vẫn được cộng vào tổng số lần. Vì vậy volume không đo được toàn bộ công sức ở các bài tập với cân nặng cơ thể. Lịch sử sắp từ mới đến cũ, lọc theo khoảng ngày tối đa 366 ngày, và chỉ hiển thị dữ liệu của chính bạn.

Nguồn: VieGym docs/18 §4

## Kỷ lục cá nhân (PR): ba loại và cách app tính

Kỷ lục cá nhân (PR) được app tính mỗi lần xem từ các buổi bạn đã ghi, theo từng bài, với ba loại. Tạ cao nhất (MAX_WEIGHT) là mức tạ lớn nhất bạn từng ghi ở một hiệp có tạ. 1RM ước tính (EST_1RM) là mức tạ nâng được một lần ước tính theo công thức Epley: tạ × (1 + số lần / 30), chỉ xét các hiệp có tạ và không quá 12 lần, làm tròn hai số lẻ. Ví dụ hiệp 60 kg × 8 lần cho 60 × (1 + 8/30) = 76,00 kg; hiệp 50 kg × 10 lần cho 50 × (1 + 10/30) = 66,67 kg. Số lần nhiều nhất (MAX_REPS) chỉ áp dụng cho bài không tạ, khi mọi hiệp của bài đó trong buổi đều 0 kg. 1RM chỉ là ước tính, không phải kết quả thử tối đa thật. Vì kỷ lục tính lúc đọc nên sửa hoặc xóa buổi tập sẽ làm kỷ lục cập nhật theo.

Nguồn: VieGym docs/42 §3 (F4); docs/04 §4 (BR-W13)

## Khi nào một buổi tập được báo "Kỷ lục mới"

Một buổi tập lập kỷ lục khi giá trị của buổi đó lớn hơn hẳn giá trị tốt nhất của mọi buổi trước nó, cùng bài, cùng loại kỷ lục. Lần đầu tập một bài không tính là kỷ lục, và bằng đúng kỷ lục cũ (hòa) cũng không tính. Mỗi loại được xét riêng. Ví dụ bạn từng nâng tối đa 60 kg ở bài đẩy ngực; buổi sau nâng 62,5 kg thì thấy "Kỷ lục mới: 62,5 kg, trước đó 60 kg" kèm huy hiệu cúp, và app hiện hộp chúc mừng ngay sau khi lưu. Nếu buổi sau nâng đúng 60 kg thì không có kỷ lục. Trong màn "Kỷ lục cá nhân", mỗi bài và mỗi loại một dòng với giá trị tốt nhất hiện tại, ngày đạt và buổi đạt được (nếu hòa thì lấy buổi sớm nhất); danh sách này có cả khi bạn mới tập một lần. Nếu xóa buổi lập kỷ lục thì kỷ lục quay về giá trị trước đó.

Nguồn: VieGym docs/42 §3 (F4), §8; docs/04 §4 (BR-W13)

## Biểu đồ tiến bộ theo bài tập

Trong chi tiết một bài tập có mục "Tiến bộ của bạn": biểu đồ qua các buổi bạn đã tập bài đó, mỗi buổi là một điểm. Bạn chọn chỉ số: Tạ cao nhất, 1RM ước tính, Volume hoặc Số lần, và khoảng thời gian 30, 90 hoặc 365 ngày (mặc định 90 ngày tính đến hôm nay, tối đa 366 ngày). Chạm vào một điểm để mở buổi tập tương ứng. Bài đã bị ẩn khỏi thư viện vẫn xem được tiến bộ. 1RM ước tính để trống ở buổi không có hiệp nào có tạ và không quá 12 lần. Buổi không dùng tạ có tạ cao nhất bằng 0, nên với bài không tạ hãy xem chỉ số Số lần. Nếu chưa có dữ liệu, app hiện màn trống với nút "Tập tự do". Biểu đồ chỉ dùng dữ liệu của chính bạn và phản ánh đúng những gì bạn đã ghi, nên ghi thiếu buổi sẽ làm đường biểu diễn lệch.

Nguồn: VieGym docs/42 §3 (F5), §5; docs/04 §4 (BR-W14)

## Lịch tháng: ý nghĩa các ô ngày

Màn lịch tháng mở từ tab Lịch tập, hiển thị lưới Thứ Hai đến Chủ nhật của một tháng (mặc định tháng hiện tại, chọn từ 01/2000 đến 12/2099). Ngày có ít nhất một buổi tập đã ghi được tô nền màu (đã tập); ngày có từ 2 buổi trở lên hiện số buổi (ví dụ x2). Ngày còn lịch chưa tập có chấm nhỏ; hôm nay có viền đậm; ngày chỉ có lịch đã hủy không được đánh dấu. Dòng tóm tắt hiển thị "X ngày tập · Y buổi", trong đó số ngày tập là số ngày có ít nhất một buổi đã ghi (buổi theo lịch hay tự do đều tính). Chạm một ngày để xem danh sách lịch (kèm trạng thái) và buổi đã ghi của ngày đó. Lịch tháng được tính lại mỗi lần mở, nên sửa, xóa buổi hoặc hủy lịch sẽ phản ánh ngay.

Nguồn: VieGym docs/43 §2, §5; docs/04 §4 (BR-W15)

## Chuỗi ngày tập liên tiếp (streak) tính như thế nào

Chuỗi ngày tập đếm số ngày liên tiếp bạn có ít nhất một buổi tập đã ghi (theo lịch hay tự do như nhau); chỉ xét các ngày không sau hôm nay, và nhiều buổi trong một ngày chỉ tính một ngày. Chuỗi hiện tại là số ngày tập liên tiếp kết thúc hôm nay; nếu hôm nay chưa tập nhưng hôm qua có tập thì chuỗi vẫn chưa đứt và được tính kết thúc ở hôm qua (app nhắc "Tập hôm nay để giữ chuỗi"); nếu lần tập cuối cách hôm nay từ 2 ngày trở lên thì chuỗi hiện tại bằng 0. Chuỗi dài nhất là dãy liên tiếp dài nhất trong toàn bộ lịch sử. Ví dụ tập các ngày 3, 4, 5 và 8 của tháng, hôm nay là 9: chuỗi hiện tại 1, dài nhất 3. Chuỗi luôn tính theo hôm nay thực, bất kể tháng hay ngày bạn đang xem trên app. Xóa một buổi có thể làm đứt chuỗi; sửa buổi không ảnh hưởng vì ngày tập không đổi. Chuỗi hiện chip "N ngày liên tiếp" trên Tổng quan khi lớn hơn 0.

Nguồn: VieGym docs/43 §2, §5; docs/04 §4 (BR-W16)
