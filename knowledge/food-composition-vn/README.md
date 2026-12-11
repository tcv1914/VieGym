---
id: food-composition-vn-readme
title: "Bảng thành phần thực phẩm Việt Nam (nguyên liệu và thực phẩm chế biến đơn giản)"
source_type: FOOD_COMPOSITION
source_name: "Viện Dinh dưỡng Quốc gia - Tra cứu giá trị dinh dưỡng thực phẩm"
source_url: "https://viendinhduong.vn/vi/cong-cu-va-tien-ich/gia-tri-dinh-duong-thuc-pham"
license: "Không công bố giấy phép mở; chân trang ghi 'Bản Quyền Thuộc Viện Dinh Dưỡng Quốc Gia'"
retrieved_at: 2026-11-30
language: vi
evidence: OFFICIAL
review_status: DRAFT
---

# Bảng thành phần thực phẩm Việt Nam

## Nguồn và cách lấy

Dữ liệu lấy từ công cụ công khai "Tra cứu giá trị dinh dưỡng thực phẩm" của Viện Dinh dưỡng Quốc gia (viendinhduong.vn), qua điểm cuối JSON mà chính trang này gọi (`/api/fe/foodNatunal/getPageFoodData`). Script `tools/knowledge/fetch_food_composition.py` tải 853 mục (5 trang, tối đa 1 yêu cầu mỗi giây, User-Agent `VieGymKnowledgeBot/0.1`, có cache), lưu nguyên trạng ở `data/external/food-composition-vn/raw.json`, rồi chuẩn hóa ra `foods_raw.json` trong thư mục này.

Nguồn này khác `data/viendinhduong_mon_an.json` (món ăn đã nấu): đây là nguyên liệu và thực phẩm đơn giản (một số mục có mã đuôi `...002` là dạng đã chế biến, ví dụ "luộc").

## Điều khoản sử dụng

- `robots.txt` của viendinhduong.vn: `User-agent: *` / `Allow: /`; chỉ chặn các thư mục hệ thống (`/bootstrap/`, `/config/`, `/vendor/`, `/storage/cms/`, `/app/`, `/tests/`...). Đường dẫn `/api/` không bị chặn.
- Không tìm thấy trang điều khoản sử dụng riêng cấm thu thập tự động. Chân trang ghi: "Copyright @ 2025 Bản Quyền Thuộc Viện Dinh Dưỡng Quốc Gia". Không có giấy phép mở (CC...) được công bố.
- Cách dùng đề xuất: số liệu dinh dưỡng là dữ kiện, luôn ghi nguồn "Viện Dinh dưỡng Quốc gia"; không công bố lại nguyên bảng dưới dạng sản phẩm độc lập. Nên xin xác nhận từ Viện nếu phát hành rộng rãi.

## Cấu trúc `foods_raw.json`

- `$meta`: nguồn, giấy phép, `retrieved_at`, `evidence: OFFICIAL`, `nutrient_tag_rules`.
- `items[]`: `code`, `name_vi`, `name_en` (null nếu thiếu), `group_vi` (15 nhóm thực phẩm), `per_100g`, `nutrient_tags`.
- `per_100g` luôn có các khóa `energy_kcal`, `protein_g`, `fat_g`, `carbs_g`, `fiber_g`, `sugar_g`, `sodium_mg`, `calcium_mg`, `iron_mg`; thêm các vi chất nguồn có (vitamin, khoáng, axit amin, axit béo) theo dạng `<khóa_nguồn>_<đơn vị>`, ví dụ `vit_c_mg`, `retinol_mcg`. Giá trị không có trong nguồn là `null`, không điền 0 (số 0 là giá trị gốc của nguồn).

## Nhãn dinh dưỡng (`nutrient_tags`)

Tính tự động theo ngưỡng mỗi 100 g của Quy định (EC) 1924/2006 về tuyên bố dinh dưỡng và sức khỏe (https://eur-lex.europa.eu/eli/reg/2006/1924/oj), phần vi chất theo NRV của Quy định (EU) 1169/2011. Ví dụ: `high_protein` khi protein chiếm từ 20% năng lượng, `source_of_protein` từ 12%, `low_fat` khi chất béo không quá 3 g, `high_fiber` từ 6 g, `source_of_fiber` từ 3 g, `low_sugar` không quá 5 g, `low_sodium` không quá 120 mg natri. Danh sách đầy đủ nằm ở `$meta.nutrient_tag_rules`. Thiếu chỉ số thì không gán nhãn tương ứng.

## Giới hạn cần biết

- Số mục: 853. Thiếu năng lượng: 2; thiếu protein: 39; thiếu chất xơ: 402; thiếu natri: 440. Cột thiếu nhiều thì nhãn liên quan (chất xơ, natri) sẽ không đầy đủ.
- Nhãn dùng ngưỡng thể rắn cho mọi mục kể cả đồ uống, và là nhãn tính toán để truy xuất, không phải tuyên bố dinh dưỡng chính thức.
- Dữ liệu là giá trị trung bình trong bảng của Viện, không thay thế tư vấn của chuyên gia dinh dưỡng.

Nguồn: Viện Dinh dưỡng Quốc gia, công cụ Tra cứu giá trị dinh dưỡng thực phẩm.
