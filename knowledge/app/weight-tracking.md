---
id: app-weight-tracking
title: "Theo dõi cân nặng trong VieGym và mối liên hệ với mục tiêu dinh dưỡng"
source_type: APP_RULE
source_name: "VieGym docs/29 và docs/04"
source_url: null
license: internal
retrieved_at: 2026-11-30
language: vi
evidence: INTERNAL
review_status: DRAFT
---

## Ghi cân nặng: mỗi ngày một bản ghi

Màn "Cân nặng" mở từ mục Sức khỏe, chọn "Theo dõi cân nặng". Mỗi người có tối đa một bản ghi cân nặng cho mỗi ngày (theo giờ Việt Nam). Nếu ghi lại vào ngày đã có bản ghi, app báo trước kiểu "Ngày này đã có 65,0 kg, lưu sẽ ghi đè" và khi lưu thì thay cả cân nặng lẫn ghi chú của bản ghi cũ, nên nếu không nhập ghi chú thì ghi chú cũ bị xóa. Cân nặng nhập từ 30,0 đến 300,0 kg, tối đa một chữ số lẻ; ghi chú tối đa 500 ký tự (không bắt buộc). Không ghi được cho ngày trong tương lai. Bạn có thể sửa bản ghi bằng cách chạm vào nó (ngày được khóa) hoặc xóa có xác nhận. Khoảng 30–300 kg là giới hạn kiểm tra dữ liệu nhập, không phải phân loại sức khỏe. App không tự tạo bản ghi từ cân nặng trong hồ sơ, vì hồ sơ không lưu ngày đo.

Nguồn: VieGym docs/29 §1; docs/04 §6 (BR-WL01, BR-WL02, BR-WL03)

## Biểu đồ cân nặng và dòng chênh lệch

Biểu đồ cân nặng cho chọn khoảng 30 ngày, 90 ngày hoặc 1 năm, luôn kết thúc ở hôm nay. Trục ngang theo khoảng cách ngày thật; ngày không cân thì không có điểm, và chỉ có một bản ghi vẫn hiển thị một chấm. Danh sách bên dưới sắp từ mới đến cũ. App hiển thị một dòng chênh lệch dạng "Từ dd/mm/yyyy đến dd/mm/yyyy: ±x kg", là hiệu giữa lần cân đầu và lần cân cuối trong khoảng đang xem. Ví dụ lần cân đầu 66,0 kg, lần cân cuối 64,5 kg thì dòng này hiển thị −1,5 kg. App không suy ra tốc độ tăng giảm mỗi tuần và không đánh giá tốt hay xấu. Cân nặng dao động trong ngày và giữa các ngày vì nhiều lý do (lượng nước, bữa ăn gần nhất), nên nên nhìn xu hướng qua nhiều lần cân thay vì một con số đơn lẻ.

Nguồn: VieGym docs/29 §1

## Ghi cân nặng không tự đổi hồ sơ hay mục tiêu calories

Nhật ký cân nặng và cân nặng trong hồ sơ sức khỏe là hai nơi lưu khác nhau. Ghi, sửa hay xóa một lần cân không làm thay đổi cân nặng trong hồ sơ, BMI hay mục tiêu calories và macro. Mục tiêu chỉ được tính lại khi bạn lưu hồ sơ. Vì vậy sau một thời gian giảm hoặc tăng cân, mục tiêu hiển thị trên app vẫn dựa vào cân nặng cũ cho đến khi bạn cập nhật hồ sơ. Nếu bạn muốn mục tiêu phản ánh cân nặng mới, hãy cập nhật hồ sơ và tính lại. Thẻ cơ thể trên Tổng quan hiển thị cân nặng theo hồ sơ, ví dụ "Cân nặng 65 kg (theo hồ sơ)", cùng BMI và mục tiêu, không phải lần cân gần nhất. Dữ liệu thực đơn các ngày cũ không bị đổi khi hồ sơ thay đổi.

Nguồn: VieGym docs/04 §3.8 (BR-H02); docs/29 §0, §1; docs/25 §2, §4

## Khi nào app hỏi "Cập nhật hồ sơ?" sau khi cân

Sau khi bạn lưu một lần cân, app hỏi có muốn cập nhật hồ sơ và tính lại mục tiêu hay không nếu cả ba điều kiện cùng đúng: bạn đã có hồ sơ sức khỏe; lần cân vừa lưu có ngày không sớm hơn bất kỳ lần cân nào trong khoảng đang xem (tức là đây là lần cân mới nhất); và cân nặng đó khác với cân nặng trong hồ sơ. Nếu bạn đồng ý, app lưu lại hồ sơ với các thông tin hiện có và cân nặng mới, rồi tính lại BMI, BMR, TDEE, calories và macro mục tiêu theo cách đã mô tả ở phần tính chỉ số sức khỏe. Nếu bạn từ chối, hồ sơ và mục tiêu giữ nguyên. Sau mọi thao tác ghi cân nặng, danh sách và Tổng quan được làm mới. Việc đổi mục tiêu do thay đổi cân nặng luôn do bạn quyết định, app không tự làm.

Nguồn: VieGym docs/29 §0, §1 (mục App); docs/04 §3.8 (BR-H02)
