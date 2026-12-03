# LibraryCRM / BookCRM — Hệ thống CRM & Tư vấn Chọn Sách tại Hiệu Sách

Repository: https://github.com/amad-dialo/LibrartCRM

Ứng dụng web xây dựng bằng **Java 21 (Spring Boot + Thymeleaf + JDBC)** và **MySQL** giúp khách hàng đến hiệu sách chọn được đúng cuốn sách họ muốn, đồng thời hỗ trợ nhân viên quản lý hồ sơ độc giả 360°.

> **Tự động khởi tạo Database:** Khi chạy ứng dụng lần đầu trên một MySQL database trống, hệ thống sẽ tự động tạo đủ 30 bảng từ `src/main/resources/db/schema.sql` và nạp sẵn dữ liệu mẫu (chi nhánh, đầu sách, tag tâm trạng/mục đích đọc, độc giả, đánh giá, phiếu giữ sách). Không cần import file SQL thủ công.

## Tính năng chính
- **Khách hàng tại hiệu sách (`/`):**
  - Tìm sách theo nhu cầu, tâm trạng/mục đích đọc, độ dài sách, chi nhánh, hỗ trợ tìm kiếm tiếng Việt không dấu.
  - Quét / tra cứu nhanh bằng mã ISBN hoặc mã vạch (`/scan`).
  - So sánh 2–4 cuốn song song (`/compare`).
  - Xem tồn kho & vị trí kệ theo từng chi nhánh, gợi ý sách thay thế khi hết hàng, đặt giữ sách tại quầy 48h hoặc lưu Wishlist (hỗ trợ tạo thẻ nhanh bằng tên + SĐT).
- **Nhân viên CRM (`/staff`):**
  - Dashboard tổng quan (`/staff`), tra cứu & tạo thẻ độc giả (`/staff/customers`).
  - Hồ sơ độc giả 360° (`/staff/customers/{id}`): tự phân tích gu đọc từ lịch sử, gợi ý sách nên tư vấn, ghi chú buổi tư vấn, gửi thông báo chăm sóc.
  - Quản lý phiếu giữ sách tại quầy & Wishlist (`/staff/reservations`).

## Chạy Local
1. Đảm bảo MySQL 8.0 đang chạy (database `library`, có thể trống hoàn toàn).
2. Tạo file `src/main/resources/application-local.properties` (file này đã được `.gitignore` loại trừ khỏi Git):
   ```properties
   spring.datasource.password=YOUR_MYSQL_PASSWORD
   ```
3. Chạy ứng dụng:
   ```bash
   mvn spring-boot:run
   ```
4. Mở trình duyệt:
   - Khách hàng: http://localhost:8080
   - Nhân viên CRM: http://localhost:8080/staff

### Tài khoản / Dữ liệu mẫu để test nhanh
- **Mã thẻ / SĐT độc giả:** `MBR-1001` (`0901234567` — gu chữa lành), `MBR-1002` (`0912345678` — gu tài chính & kỹ năng)
- **Mã ISBN tra cứu:** `9786043075410` (*Thói Quen Nguyên Tử*) hoặc `9786043140019` (*Hiểu Về Trái Tim*)

## Deploy lên Cloud từ GitHub (Railway)
1. Đăng nhập https://railway.app bằng tài khoản GitHub.
2. Tạo **New Project** → **Add MySQL** (để tạo MySQL database trống).
3. Trong cùng project, bấm **+ New** → **GitHub Repo** → chọn `amad-dialo/LibrartCRM` (Railway tự động nhận diện `Dockerfile`).
4. Vào tab **Variables** của service Web App, thêm 3 biến môi trường nối sang MySQL:
   - `DB_URL`: `jdbc:mysql://${{MySQL.MYSQLHOST}}:${{MySQL.MYSQLPORT}}/${{MySQL.MYSQLDATABASE}}?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=UTF-8`
   - `DB_USERNAME`: `${{MySQL.MYSQLUSER}}`
   - `DB_PASSWORD`: `${{MySQL.MYSQLPASSWORD}}`
5. Vào tab **Settings** → **Networking** → bấm **Generate Domain** để nhận link HTTPS công khai.
   *(Schema 30 bảng và dữ liệu mẫu sẽ tự động được tạo ngay khi app khởi động lần đầu.)*
