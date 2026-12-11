# Quy ước viết nội dung đồ án VieGym (bắt buộc theo đúng)

Nội dung viết bằng Markdown giản lược; script `do-an/tools/build.js` sẽ chuyển sang Word theo chuẩn đồ án PTIT.
Chỉ dùng đúng các cú pháp dưới đây, KHÔNG dùng cú pháp Markdown khác (không HTML, không link [x](y) trong thân bài, không chữ nghiêng, không trích dẫn `>`).

## Cú pháp

| Cú pháp | Ý nghĩa |
|---|---|
| `# CHƯƠNG II: PHÂN TÍCH VÀ THIẾT KẾ HỆ THỐNG` | Tên chương (Heading 1). Mỗi file chương có đúng 1 dòng `#` ở đầu (file chương 2 phần b thì KHÔNG có `#`). |
| `## 2.1. Khảo sát yêu cầu hệ thống` | Mục cấp 2, tự ghi số. |
| `### 2.1.1. Mục tiêu và phạm vi` | Mục cấp 3, tự ghi số. |
| `#### a. Khái niệm REST` | Mục cấp 4 (a., b., c.). |
| dòng văn bản thường | Một đoạn văn (thụt đầu dòng, căn đều). Mỗi đoạn một dòng, cách nhau 1 dòng trống. |
| `- nội dung` | Gạch đầu dòng cấp 1. |
| `  + nội dung` | Gạch đầu dòng cấp 2 (2 dấu cách + dấu +). |
| `1. nội dung` | Danh sách đánh số. |
| `**đậm**` | In đậm trong dòng (chỉ dùng cho thuật ngữ đầu mục, đừng lạm dụng). |
| `` `ma` `` | Tên kỹ thuật (bảng, endpoint, lớp). Dùng vừa phải. |
| `Bảng: Tên bảng` rồi ngay dòng sau là bảng pipe Markdown | Bảng có chú thích; số bảng (Bảng 2.3) do script tự đánh. |
| `![Hình: Tên hình](diagrams/ten-file.png)` | Hình có chú thích; số hình (Hình 2.5) do script tự đánh. |
| `[[ẢNH: Tên hình \| Mô tả cần chụp: màn hình nào, trạng thái gì]]` | Khung chờ ảnh chụp màn hình (người dùng tự chụp và chèn). Vẫn được đánh số hình. |
| khối ``` ... ``` | Đoạn mã / cấu hình ngắn (tối đa ~15 dòng, chỉ khi thật cần). |

Không tự ghi "Hình 2.1", "Bảng 3" trong chú thích. Trong thân bài khi nhắc tới hình/bảng thì viết "hình dưới đây", "bảng sau" thay vì số.

## Sơ đồ (mermaid)

- Viết file `do-an/diagrams/<ten>.mmd` (mermaid 11), tên file không dấu, gạch nối. Render: `node do-an/tools/render.js <ten>` (chạy từ F:\VieGym, đã có sẵn, dùng Edge headless) → tạo `do-an/diagrams/<ten>.png` và in kích thước. Mở PNG (Read tool) để tự kiểm tra hình đúng, không bị cắt, chữ đọc được; báo "EMPTY" nghĩa là lỗi cú pháp.
- Nhãn tiếng Việt có dấu, để trong dấu ngoặc kép. Không dùng emoji.
- Biểu đồ use case: dùng `flowchart LR`; tác nhân là nút `U["«actor»<br/>Người dùng"]`; use case là nút hình viên thuốc `uc1(["Đăng nhập"])`; ranh giới hệ thống là `subgraph VG["Hệ thống VieGym"] ... end`; liên kết tác nhân–use case `U --- uc1`; include/extend `uc2 -.->|"«include»"| uc3`. Kế thừa tác nhân: `U2 -->|"kế thừa"| U1`.
- Biểu đồ tuần tự: `sequenceDiagram`, có `actor`, các `participant` theo mô hình Boundary (màn hình Flutter) → Controller (Spring) → Service → Repository/CSDL (và AI service nếu có). Dùng tên lớp thật trong code khi có. Có `alt` cho nhánh lỗi chính.
- Biểu đồ lớp: `classDiagram`. ERD: `erDiagram`.
- Sơ đồ không quá rộng: tối đa ~8 participant / ~15 use case một hình; quá thì tách.

## Văn phong

- Tiếng Việt học thuật, ngôi "em" như đồ án mẫu (VD: "em lựa chọn..."). Câu rõ, cụ thể, không sáo rỗng, không quảng cáo.
- Tên đề tài: "Xây dựng ứng dụng di động hỗ trợ luyện tập và dinh dưỡng VieGym tích hợp trợ lý AI".
- CHỈ viết những gì đúng với mã nguồn và tài liệu trong repo F:\VieGym (docs/, backend/, mobile/, admin/, ai-service/, infra/, qa/). Không bịa tính năng, số liệu, kết quả kiểm thử. Tính năng ngoài phạm vi (docs/pham-vi-mvp.md) chỉ được nhắc ở "hướng phát triển".
- Không đưa mật khẩu, khóa bí mật, email tài khoản test, đường dẫn máy cá nhân vào nội dung.
- Không sửa bất kỳ file nào ngoài thư mục `do-an/noi-dung/` và `do-an/diagrams/`.
