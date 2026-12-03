# BookCRM — Hệ thống CRM & Tư vấn Chọn Sách tại Hiệu Sách

Ứng dụng web xây dựng bằng **Java 21 (Spring Boot + Thymeleaf + JDBC)** và **MySQL** giúp khách hàng đến hiệu sách chọn được đúng cuốn sách họ muốn, đồng thời hỗ trợ nhân viên quản lý hồ sơ độc giả 360°.

## Tính năng chính
- **Khách hàng tại hiệu sách (`/`):** Tìm sách theo nhu cầu/tâm trạng/độ dày, quét ISBN/mã vạch, so sánh 2–4 cuốn, xem tồn kho & vị trí kệ theo chi nhánh, đặt giữ sách tại quầy 48h hoặc lưu Wishlist.
- **Nhân viên CRM (`/staff`):** Dashboard tổng quan, tra cứu độc giả, hồ sơ 360° tự phân tích gu đọc, gợi ý sách để tư vấn, ghi chú tư vấn, quản lý phiếu giữ sách và gửi thông báo chăm sóc.

## Chạy Local
1. Đảm bảo MySQL 8.0 đã có database `library` với 30 bảng.
2. Tạo file `src/main/resources/application-local.properties` (không commit lên Git):
   ```properties
   spring.datasource.password=YOUR_MYSQL_PASSWORD
   ```
3. Chạy:
   ```bash
   mvn spring-boot:run
   ```
4. Mở http://localhost:8080 (Khách) hoặc http://localhost:8080/staff (Nhân viên).

## Deploy lên Cloud từ GitHub (Railway / Render)
1. Push repository này lên GitHub.
2. Trên **Railway.app** (hoặc **Render.com**):
   - Tạo 1 **MySQL Database** và nạp schema 30 bảng vào DB.
   - Tạo 1 **Web Service** chọn repo GitHub này (tự động nhận diện `Dockerfile`).
   - Thêm biến môi trường:
     - `DB_URL`: `jdbc:mysql://<HOST>:<PORT>/<DB_NAME>?useSSL=true&allowPublicKeyRetrieval=true&characterEncoding=UTF-8`
     - `DB_USERNAME`: `<USER>`
     - `DB_PASSWORD`: `<PASSWORD>`
3. Sau khi deploy xong, Railway/Render sẽ cấp link HTTPS công khai để truy cập như một app thật.
