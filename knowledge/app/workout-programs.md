---
id: app-workout-programs
title: "Giáo án và lịch tập tuần trong VieGym"
source_type: APP_RULE
source_name: "VieGym docs/16 và docs/04"
source_url: null
license: internal
retrieved_at: 2026-11-30
language: vi
evidence: INTERNAL
review_status: DRAFT
---

## Giáo án là gì và cấu trúc một giáo án

Giáo án trong VieGym là kế hoạch tập gồm 1 đến 7 buổi (ví dụ buổi A, B, C hoặc Thân trên, Thân dưới). Mỗi buổi có từ 1 đến 15 bài tập chọn từ thư viện bài tập của app; một bài không lặp lại trong cùng một buổi nhưng có thể dùng ở buổi khác. Với mỗi bài, bạn đặt số hiệp (1–10), số lần mỗi hiệp (1–100) và thời gian nghỉ (0–600 giây). Các khoảng này là giới hạn kỹ thuật của app, không phải khuyến nghị luyện tập. Mọi bài đều tính theo số lần; bài giữ tư thế theo giây như plank chưa được hỗ trợ trong giáo án. Mỗi người tối đa 20 giáo án, tên tối đa 100 ký tự. Bài tập đã bị ẩn khỏi thư viện thì không thêm được vào giáo án. Thứ tự buổi và thứ tự bài do app tự đánh theo thứ tự bạn sắp xếp.

Nguồn: VieGym docs/16 §2

## Giáo án mẫu và cách dùng mẫu

VieGym có hai giáo án mẫu. Mẫu "Full Body cơ bản — 3 buổi" gồm buổi A, B, C, mỗi buổi 5 bài, dùng tạ đơn, cáp hoặc không dụng cụ. Mẫu "Thân trên / Thân dưới — 4 buổi" gồm Thân trên A/B và Thân dưới A/B, mỗi buổi 4–5 bài, dùng tạ đòn, cáp và máy. Cấu trúc chia buổi dựa trên cách chia phổ biến (toàn thân 3 buổi một tuần, thân trên/thân dưới 4 buổi một tuần). Số hiệp, số lần và thời gian nghỉ trong mẫu chỉ là dữ liệu minh họa của đồ án, chưa được huấn luyện viên rà soát, nên không nên coi là chương trình tập chuẩn cho mọi người. Khi bạn chọn "Dùng giáo án này", app sao chép mẫu thành giáo án riêng của bạn để bạn tự sửa; bản mẫu gốc chỉ đọc, không sửa được.

Nguồn: VieGym docs/16 §2, §4; docs/04 §4 (BR-W02)

## Giáo án đang dùng và sửa giáo án

Mỗi người chỉ có một giáo án "Đang dùng" tại một thời điểm; kích hoạt giáo án mới thì giáo án cũ tự tắt. Khi bạn sửa giáo án (đổi bài, đổi số hiệp, thêm hoặc bớt buổi), app lưu toàn bộ cấu trúc một lần. Nếu giáo án đã được sửa ở nơi khác (ví dụ thiết bị khác), app báo xung đột và cho tải bản mới, không tự ghi đè. Sửa bài trong một buổi thì các lịch chưa tập của buổi đó sẽ thấy danh sách bài mới, vì đó là kế hoạch chứ chưa phải lịch sử. Nếu bạn gỡ hẳn một buổi mà vẫn còn lịch tham chiếu tới nó, buổi đó được giữ ở dạng lưu trữ và lịch vẫn tập được theo bài cũ. Các buổi tập đã ghi trong quá khứ không bị ảnh hưởng, vì nhật ký lưu sẵn tên bài, số lần và mức tạ thực tế lúc tập. App chưa có chức năng xóa giáo án.

Nguồn: VieGym docs/16 §2, §3, §6; docs/04 §4 (BR-W01, BR-W07)

## Lịch tập theo tuần: tạo, dời và hủy

Lịch tập gắn một buổi của giáo án (của chính bạn) vào một ngày, kèm giờ tùy chọn và ghi chú. Lịch hiển thị theo tuần từ Thứ Hai đến Chủ nhật. Bạn không xếp lịch vào ngày đã qua, và tối đa 5 lịch chưa hủy mỗi ngày. Lịch có ba trạng thái: chưa tập (SCHEDULED), đã hoàn thành (COMPLETED) và đã hủy (CANCELLED). Bạn dời ngày, đổi giờ, sửa ghi chú hoặc hủy lịch; muốn tập buổi khác thì hủy lịch cũ và tạo lịch mới. Lịch đã hủy vẫn hiển thị nhưng bị gạch ngang. Không có nút "đánh dấu hoàn thành": lịch chỉ chuyển sang hoàn thành khi bạn ghi một buổi tập cho lịch đó. App không có trạng thái "bỏ lỡ": lịch đã qua ngày mà chưa tập chỉ hiển thị "Đã qua" và vẫn ghi bù được. Chưa có lịch lặp hằng tuần và chưa có thông báo nhắc lịch.

Nguồn: VieGym docs/16 §1, §2, §5, §6; docs/04 §4 (BR-W03, BR-W04)

## Tiến độ tuần trên Tổng quan: "x/y buổi hoàn thành"

Trên Tổng quan, thẻ lịch tập hiển thị tiến độ tuần theo dạng "x/y buổi hoàn thành". Tuần tính từ Thứ Hai đến Chủ nhật chứa ngày đang xem. Mẫu số y là số lịch không bị hủy trong tuần, tử số x là số lịch đã hoàn thành. Lịch đã hủy không tính vào mẫu số và chỉ hiển thị riêng. Ví dụ tuần có 4 lịch, 1 lịch bị hủy, 2 lịch đã hoàn thành thì hiển thị 2/3 buổi, kèm ghi chú 1 buổi đã hủy. Nếu tuần chưa có lịch nào, app ghi "chưa có lịch" thay vì hiện 0/0. Tiến độ tuần tính theo ngày của lịch chứ không theo ngày bạn ghi bù. Mục "Buổi tiếp theo" là lịch chưa tập sớm nhất trong khoảng từ hôm nay đến 29 ngày tới; lịch của hôm nay đã qua giờ hẹn vẫn tính nếu chưa hoàn thành.

Nguồn: VieGym docs/25 §2, §4
