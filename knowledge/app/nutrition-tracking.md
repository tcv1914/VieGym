---
id: app-nutrition-tracking
title: "Thực đơn trong ngày, dữ liệu món ăn và Tổng quan dinh dưỡng của VieGym"
source_type: APP_RULE
source_name: "VieGym docs/23, docs/20 và docs/25"
source_url: null
license: internal
retrieved_at: 2026-11-30
language: vi
evidence: INTERNAL
review_status: DRAFT
---

## Thực đơn theo ngày và bốn bữa trong VieGym

Mỗi người dùng có tối đa một thực đơn cho mỗi ngày, chia thành bốn bữa: sáng, trưa, tối và ăn vặt. Thực đơn được tạo tự động khi bạn thêm món đầu tiên của ngày; xóa hết món thì thực đơn trống vẫn còn. Bạn có thể ghi cho ngày trong quá khứ và tối đa 7 ngày tới (theo giờ Việt Nam), không ghi xa hơn. Mỗi ngày tối đa 100 mục. Khi thêm món, bạn chọn món từ danh mục, chọn bữa và nhập số khẩu phần. Sau đó bạn có thể sửa số khẩu phần hoặc đổi bữa; muốn đổi sang món khác thì xóa mục và thêm mục mới. Mỗi lần thêm là một mục riêng, nên thêm cùng món hai lần sẽ ra hai mục (có thể xóa bớt). App không cho nhập calories hay macro bằng tay: mọi con số đều do app tính từ dữ liệu món.

Nguồn: VieGym docs/23 §2; docs/04 §5 (BR-N06, BR-N07)

## Cách tính calories và macro của một mục và của cả ngày

Dinh dưỡng của một mục bằng số khẩu phần nhân với số liệu của một khẩu phần món đó tại thời điểm bạn thêm (app chụp lại số liệu lúc thêm, nên sau này danh mục món có sửa cũng không làm đổi thực đơn cũ). Số khẩu phần phải lớn hơn 0, tối đa 20, tối đa hai chữ số thập phân (0,5; 1,5; 0,25). Tổng bữa và tổng ngày là tổng các mục tính chính xác rồi mới làm tròn khi hiển thị, không cộng các số đã làm tròn. Ví dụ món A 200 kcal (đạm 10 g, bột đường 30 g, béo 4 g) và món B 100 kcal (5 g, 15 g, 2 g): ăn 1,5 phần A và 2 phần B ra 500 kcal, đạm 25 g, bột đường 75 g, béo 10 g. Giảm A còn 1 phần thì tổng là 400 kcal; xóa B thì còn 200 kcal. App không suy calories từ macro mà dùng đúng số kcal của món.

Nguồn: VieGym docs/23 §3; docs/04 §5 (BR-N02, BR-N03, BR-N05)

## Còn lại, vượt mục tiêu và chưa có mục tiêu

Trên màn Thực đơn và Tổng quan, app hiển thị "Đã ăn X / mục tiêu Y kcal" cùng thanh tiến độ. Còn lại = mục tiêu trừ tổng đã ghi. Nếu ghi vượt mục tiêu, app vẫn lưu và hiển thị "Vượt X kcal" (số còn lại âm, không bị kẹp về 0). Ví dụ mục tiêu 2.792 kcal, đã ghi 645 kcal thì còn lại 2.147 kcal; đã ghi 3.000 kcal thì vượt 208 kcal. Thanh tiến độ tối đa 100%. Nếu người dùng chưa có hồ sơ sức khỏe thì chưa có mục tiêu: app hiển thị "chưa có mục tiêu" và không hiện mục tiêu 0 kcal. Các ngày cũ luôn được so với mục tiêu hiện tại của bạn, không phải mục tiêu của thời điểm đó, vì app không lưu lịch sử mục tiêu.

Nguồn: VieGym docs/23 §2, §6; docs/25 §2, §4

## "Chưa ghi nhận" khác với "chưa ăn"

Khi một ngày không có món nào trong thực đơn, Tổng quan hiển thị "Chưa ghi nhận bữa ăn nào trong ngày này". Câu chữ này có chủ ý: app chỉ biết những gì bạn đã ghi, không biết bạn có ăn hay không. Thực đơn trống có thể do bạn chưa kịp ghi, quên ghi hoặc không dùng app, chứ không có nghĩa là bạn nhịn ăn. Vì vậy, khi giải thích, AI Coach không nên kết luận "bạn chưa ăn gì" hay "bạn đang thiếu calories" chỉ vì tổng ngày bằng 0; thay vào đó nên nói rằng chưa có dữ liệu ghi nhận và gợi ý ghi lại bữa ăn. Tương tự, tổng calories đã ghi chỉ phản ánh đúng khi người dùng ghi đầy đủ các bữa trong ngày.

Nguồn: VieGym docs/25 §4; docs/27 §3

## Nhãn chất lượng dữ liệu món ăn SOURCED, ESTIMATED và DEMO

Mỗi món ăn có một nhãn mức tin cậy của số liệu dinh dưỡng. SOURCED nghĩa là số liệu lấy nguyên từ một nguồn truy xuất được; toàn bộ món trong danh mục hiện tại đều thuộc loại này. ESTIMATED nghĩa là số liệu được tính hoặc ước lượng (phải ghi rõ cách tính), nên độ chính xác thấp hơn. DEMO là dữ liệu minh họa, không dùng để tư vấn. Khi một mục trong thực đơn mang nhãn ESTIMATED, câu trả lời dựa vào nó cần nói rõ đó là số ước lượng; với nhãn DEMO, AI Coach không được dùng để tư vấn dinh dưỡng và cần nêu rõ lý do. Nhãn được lưu cùng mục thực đơn tại thời điểm thêm món. Hiện chưa có món ESTIMATED hay DEMO trong danh mục, nhưng quy tắc này vẫn áp dụng nếu sau này có.

Nguồn: VieGym docs/20 §1; docs/27 §1, §3

## Danh mục món ăn: nguồn, khẩu phần và vì sao không có gram

Danh mục món ăn lấy từ công cụ "Tra cứu giá trị dinh dưỡng món ăn" của Viện Dinh dưỡng Quốc gia (tải ngày 2026-11-04), gồm 19 nhóm món và 4 bộ số liệu theo vùng: toàn quốc, Hà Nội, Hải Phòng và miền Bắc. Mỗi món có số liệu cho một phần ăn như ảnh minh họa của nguồn (ví dụ phở 314 kcal); nguồn không ghi khối lượng, nên app ghi "1 phần ăn theo nguồn" và không suy đoán gram, không quy đổi sang 100 g. Vì vậy chưa nhập được kiểu "200 g phở" hay so sánh các món theo 100 g. Cùng một tên món có thể có nhiều bản ghi (ví dụ "Xôi xéo" có 5 bản ghi từ 420 đến 724 kcal) vì đo ở vùng hoặc quán khác nhau; app giữ riêng từng bản ghi và hiển thị kèm vùng và mã. App chỉ dùng bốn chỉ số: kcal, đạm, bột đường và béo, không có vitamin hay khoáng chất.

Nguồn: VieGym docs/20 §1, §2, §8

## Món ăn bị ẩn hoặc không có trong danh mục

Không phải mọi bản ghi của nguồn đều xuất hiện trong app. Bản ghi thiếu một trong bốn số kcal, đạm, bột đường, béo (96 bản ghi) không được nhập, vì app không điền 0 thay cho số liệu thiếu. Bản ghi có kcal lệch hơn 15% so với tổng 4 × đạm + 4 × bột đường + 9 × béo (16 bản ghi) bị ẩn và chờ người có chuyên môn rà, vì số liệu khả nghi. Món bị ẩn không xuất hiện khi tìm kiếm và không thêm mới vào thực đơn được, nhưng nếu bạn đã thêm trước đó thì vẫn xem, sửa số khẩu phần và xóa được. Lệch nhỏ hơn 15% vẫn được hiển thị vì có thể do chất xơ hoặc cách làm tròn của nguồn. Số liệu món ăn chỉ là tham khảo theo nguồn công bố; thực tế phụ thuộc cách chế biến và khẩu phần.

Nguồn: VieGym docs/20 §4; docs/04 §1 (BR-G07), §9 (BR-AD05)
