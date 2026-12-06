---
id: app-health-calculations
title: "Cách VieGym tính BMI, BMR, TDEE, calories và macro mục tiêu"
source_type: APP_RULE
source_name: "VieGym docs/11 và docs/04"
source_url: null
license: internal
retrieved_at: 2026-11-30
language: vi
evidence: INTERNAL
review_status: DRAFT
---

## Thông tin cần có để VieGym tính mục tiêu dinh dưỡng

Để tính chỉ số sức khỏe và mục tiêu dinh dưỡng, VieGym cần đủ sáu thông tin trong hồ sơ: giới tính (nam hoặc nữ), ngày sinh, chiều cao, cân nặng, mức vận động và mục tiêu. Thiếu một trong sáu thì app không tính và không lưu hồ sơ dở dang. Các giới hạn nhập liệu là: tuổi từ 18 đến 80 (công thức dùng cho người trưởng thành), chiều cao từ 100 đến 250 cm, cân nặng từ 30 đến 300 kg, mỗi số tối đa một chữ số lẻ. Đây là giới hạn kỹ thuật để kiểm tra dữ liệu nhập, không phải định nghĩa thế nào là "bình thường". Tuổi là số năm tròn tính đến ngày lưu hồ sơ theo giờ Việt Nam. Ba mục tiêu có thể chọn là giảm cân, duy trì và tăng cơ. Hiện app chỉ có hai lựa chọn giới tính cho công thức; người chưa khai báo giới tính thì chưa dùng được chức năng tự tính. Toàn bộ kết quả là ước tính theo công thức, không phải phép đo và không phải lời khuyên y tế cá nhân.

Nguồn: VieGym docs/04 §3.1; docs/11 §6, §8

## BMI trong VieGym

BMI (chỉ số khối cơ thể) được tính bằng cân nặng (kg) chia cho bình phương chiều cao tính bằng mét: BMI = kg / (cm / 100)². Kết quả hiển thị với hai chữ số thập phân. Ví dụ: nam 170 cm, 65 kg có BMI = 65 / (1,70 × 1,70) = 65 / 2,89 = 22,49. Nữ 160 cm, 55 kg có BMI = 55 / 2,56 = 21,48. App chỉ hiển thị con số BMI trên Tổng quan và hồ sơ; app không diễn giải BMI thành chẩn đoán (không kết luận "thiếu cân", "béo phì" hay bệnh lý nào). BMI cũng không đổi theo thời gian cho đến khi người dùng lưu lại hồ sơ, vì nó được tính cùng lúc với mục tiêu dinh dưỡng và lưu lại; ghi cân nặng mới trong nhật ký cân nặng không tự làm BMI đổi.

Nguồn: VieGym docs/04 §3.2, §3.6; docs/25 §2

## BMR theo công thức Mifflin-St Jeor

BMR là năng lượng ước tính cơ thể tiêu hao khi nghỉ ngơi trong một ngày. VieGym dùng công thức Mifflin-St Jeor: BMR = 10 × cân nặng (kg) + 6,25 × chiều cao (cm) − 5 × tuổi + hằng số giới tính, với hằng số là +5 cho nam và −161 cho nữ. Ví dụ nam 22 tuổi, 170 cm, 65 kg: 650 + 1.062,5 − 110 + 5 = 1.607,5 kcal. Ví dụ nữ 30 tuổi, 160 cm, 55 kg: 550 + 1.000 − 150 − 161 = 1.239 kcal. Mỗi năm tuổi tăng thêm làm BMR giảm 5 kcal. Công thức này được xây dựng cho người trưởng thành khỏe mạnh và chỉ là ước tính, nên người có bệnh lý hoặc nhu cầu đặc biệt cần hỏi chuyên gia y tế hoặc dinh dưỡng.

Nguồn: VieGym docs/11 §1, §3

## Hệ số vận động và TDEE

TDEE là tổng năng lượng ước tính tiêu hao mỗi ngày: TDEE = BMR × hệ số vận động. VieGym có năm mức: Ít vận động (1,2); Nhẹ, khoảng 1–3 buổi mỗi tuần (1,375); Vừa, 3–5 buổi mỗi tuần (1,55); Nhiều, 6–7 buổi mỗi tuần (1,725); Rất nhiều, lao động nặng hoặc tập hai lần mỗi ngày (1,9). Ví dụ nam 22 tuổi có BMR 1.607,5 kcal, chọn mức vừa: TDEE = 1.607,5 × 1,55 = 2.491,6 kcal. Nữ 30 tuổi có BMR 1.239 kcal, chọn mức nhẹ: TDEE = 1.239 × 1,375 = 1.703,6 kcal. Chọn mức vận động cao hơn thực tế sẽ làm mục tiêu calories cao hơn nhu cầu thật; app không tự đo mức vận động mà dựa vào lựa chọn của người dùng.

Nguồn: VieGym docs/04 §3.3; docs/11 §3

## Calories mục tiêu theo từng mục tiêu và ngưỡng tối thiểu

Calories mục tiêu mỗi ngày = TDEE cộng hoặc trừ một mức cố định: giảm cân trừ 500 kcal, duy trì giữ nguyên TDEE, tăng cơ cộng 300 kcal. Ví dụ nam 22 tuổi, 170 cm, 65 kg, mức vừa, tăng cơ: 2.491,6 + 300 = 2.791,6 kcal. Nam 30 tuổi, 170 cm, 70 kg, mức vừa, giảm cân: TDEE 2.507,1, mục tiêu 2.007,1 kcal. Đây là con số cố định của app, không phải khoảng đề xuất và không phải khuyến nghị cá nhân hóa. Để tránh mục tiêu quá thấp, calories mục tiêu không bao giờ thấp hơn mức lớn hơn giữa BMR của bạn và 1.200 kcal (nữ) hoặc 1.500 kcal (nam). Khi chạm ngưỡng, app tăng calories lên đúng ngưỡng và báo rằng ngưỡng tối thiểu đã được áp dụng. Ví dụ nam 30 tuổi, 160 cm, 50 kg, ít vận động, giảm cân: TDEE 1.626, trừ 500 thành 1.126 nhưng ngưỡng nam là 1.500 nên mục tiêu hiển thị 1.500 kcal.

Nguồn: VieGym docs/04 §3.4; docs/11 §3, §5, §8

## Cách chia protein, chất béo và carbs mục tiêu

Macro mục tiêu được chia theo ba quy tắc. Protein tính theo cân nặng: giảm cân 2,0 g/kg, duy trì 1,6 g/kg, tăng cơ 1,8 g/kg, nhưng không vượt 35% calories mục tiêu (chia 4 kcal mỗi gram). Chất béo luôn chiếm 25% calories mục tiêu (chia 9 kcal mỗi gram). Carbs là phần calories còn lại (chia 4 kcal mỗi gram), nên luôn chiếm ít nhất 40%. Ví dụ nam 65 kg, tăng cơ, mục tiêu 2.791,6 kcal: protein = 1,8 × 65 = 117 g (dưới trần 244,3 g); chất béo = 25% × 2.791,6 / 9 = 77,5 g; carbs = (2.791,6 − 117 × 4 − 697,9) / 4 = 406,4 g. Ví dụ nữ 55 kg, duy trì, mục tiêu 1.703,6 kcal: protein 88 g, chất béo 47,3 g, carbs 231,4 g. Tỷ lệ này là cấu hình của ứng dụng, không phải khuyến nghị dinh dưỡng riêng cho từng người.

Nguồn: VieGym docs/04 §3.5, §3.7; docs/11 §3, §5

## Làm tròn số và khi nào mục tiêu được tính lại

BMI hiển thị hai chữ số thập phân; BMR, TDEE, calories mục tiêu và macro hiển thị một chữ số thập phân (trên Tổng quan, calories hiện số nguyên). Mọi phép tính dùng giá trị chưa làm tròn, chỉ làm tròn ở bước cuối, nên tổng macro hiển thị có thể lệch dưới 1 kcal so với mục tiêu. Mục tiêu chỉ được tính lại khi người dùng lưu hồ sơ. Việc ghi cân nặng mới vào nhật ký không tự đổi hồ sơ hay mục tiêu; app sẽ hỏi có muốn cập nhật hồ sơ và tính lại hay không. Tuổi trong công thức cố định tại lần lưu hồ sơ gần nhất, nên sau sinh nhật BMR thật giảm khoảng 5 kcal cho tới khi bạn lưu lại hồ sơ. Thực đơn các ngày cũ cũng được so với mục tiêu hiện tại, không phải mục tiêu lúc đó.

Nguồn: VieGym docs/04 §3.6, §3.8; docs/11 §4, §8
