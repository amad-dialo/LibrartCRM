package com.bookstore.crm.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;

@Component
public class DatabaseSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DatabaseSeeder.class);
    private final JdbcTemplate jdbc;
    private final DataSource dataSource;
    private final String datasourceUrl;

    public DatabaseSeeder(JdbcTemplate jdbc, DataSource dataSource,
                          @Value("${spring.datasource.url}") String datasourceUrl) {
        this.jdbc = jdbc;
        this.dataSource = dataSource;
        this.datasourceUrl = datasourceUrl;
    }

    @Override
    public void run(String... args) {
        log.info("Connecting to database URL: {}", datasourceUrl);
        Integer tableExists = null;
        for (int attempt = 1; attempt <= 10; attempt++) {
            try {
                tableExists = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'books'",
                        Integer.class);
                break;
            } catch (Exception ex) {
                log.warn("Database connection attempt {}/10 failed: {}", attempt, ex.getMessage());
                if (attempt == 10) {
                    throw ex;
                }
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(ie);
                }
            }
        }
        if (tableExists == null || tableExists == 0) {
            log.info("Creating schema on empty database from classpath:db/schema.sql...");
            ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
            populator.setSqlScriptEncoding(StandardCharsets.UTF_8.name());
            populator.addScript(new ClassPathResource("db/schema.sql"));
            populator.execute(dataSource);
        }

        Integer bookCount = jdbc.queryForObject("SELECT COUNT(*) FROM books", Integer.class);
        if (bookCount != null && bookCount > 0) {
            log.info("Database 'library' already contains {} books. Skipping initial seed.", bookCount);
            return;
        }

        log.info("Seeding 'library' database with Bookstore CRM & Smart Book Advisor sample data...");

        // 1. Roles
        jdbc.update("INSERT INTO roles (id, name, description) VALUES (1, 'CUSTOMER', 'Độc giả / Khách hàng thành viên tại hiệu sách')");
        jdbc.update("INSERT INTO roles (id, name, description) VALUES (2, 'STAFF', 'Chuyên viên tư vấn sách & chăm sóc khách hàng tại quầy')");
        jdbc.update("INSERT INTO roles (id, name, description) VALUES (3, 'ADMIN', 'Quản lý hệ thống CRM & vận hành chuỗi hiệu sách')");

        // 2. Languages
        jdbc.update("INSERT INTO languages (id, code, name) VALUES (1, 'vi', 'Tiếng Việt')");
        jdbc.update("INSERT INTO languages (id, code, name) VALUES (2, 'en', 'Tiếng Anh')");

        // 3. Addresses
        jdbc.update("INSERT INTO addresses (id, street, city, state, postal_code, country) VALUES " +
                "(1, 'Đường Nguyễn Văn Bình, Phường Bến Nghé, Quận 1', 'TP. Hồ Chí Minh', 'HCMC', '700000', 'Việt Nam')," +
                "(2, '60 Nguyễn Huệ, Phường Bến Nghé, Quận 1', 'TP. Hồ Chí Minh', 'HCMC', '700000', 'Việt Nam')," +
                "(3, '128 Xuân Thủy, Quận Cầu Giấy', 'Hà Nội', 'HN', '100000', 'Việt Nam')," +
                "(4, '161B Lý Chính Thắng, Quận 3', 'TP. Hồ Chí Minh', 'HCMC', '700000', 'Việt Nam')," +
                "(5, '59 Đỗ Quang, Trung Hòa, Cầu Giấy', 'Hà Nội', 'HN', '100000', 'Việt Nam')," +
                "(6, '176 Thái Hà, Quận Đống Đa', 'Hà Nội', 'HN', '100000', 'Việt Nam')," +
                "(7, '55 Quang Trung, Quận Hai Bà Trưng', 'Hà Nội', 'HN', '100000', 'Việt Nam')," +
                "(8, '24 Lê Thánh Tôn, Quận 1', 'TP. Hồ Chí Minh', 'HCMC', '700000', 'Việt Nam')," +
                "(9, '88 Nguyễn Thị Minh Khai, Quận 3', 'TP. Hồ Chí Minh', 'HCMC', '700000', 'Việt Nam')," +
                "(10, '15 Trần Phú, Quận Ba Đình', 'Hà Nội', 'HN', '100000', 'Việt Nam')," +
                "(11, '102 Võ Văn Tần, Quận 3', 'TP. Hồ Chí Minh', 'HCMC', '700000', 'Việt Nam')," +
                "(12, '45 Phan Xích Long, Quận Phú Nhuận', 'TP. Hồ Chí Minh', 'HCMC', '700000', 'Việt Nam')");

        // 4. Libraries (Bookstore Branches)
        jdbc.update("INSERT INTO libraries (id, name, address_id, phone, email) VALUES " +
                "(1, 'Chi nhánh Đường Sách Nguyễn Văn Bình (Q.1)', 1, '02838221111', 'duongsach@bookcrm.vn')," +
                "(2, 'Chi nhánh Phố Đi Bộ Nguyễn Huệ (Q.1)', 2, '02838223333', 'nguyenhue@bookcrm.vn')," +
                "(3, 'Chi nhánh Cầu Giấy BookSpace (Hà Nội)', 3, '02437995555', 'caugiay@bookcrm.vn')");

        for (int libId = 1; libId <= 3; libId++) {
            for (int day = 1; day <= 7; day++) {
                int hourId = (libId - 1) * 7 + day;
                jdbc.update("INSERT INTO library_hours (id, library_id, day_of_week, open_time, close_time) VALUES (?, ?, ?, '08:30:00', '22:00:00')",
                        hourId, libId, day);
            }
        }

        // 5. Publishers & Suppliers
        jdbc.update("INSERT INTO publishers (id, name, address_id, phone, email, website) VALUES " +
                "(1, 'NXB Trẻ', 4, '02839316289', 'hopthubandoc@nxbtre.com.vn', 'https://nxbtre.com.vn')," +
                "(2, 'Nhã Nam', 5, '02435146876', 'info@nhanam.vn', 'https://nhanam.vn')," +
                "(3, 'Alpha Books', 6, '02437226234', 'info@alphabooks.vn', 'https://alphabooks.vn')," +
                "(4, 'NXB Kim Đồng', 7, '02439434730', 'info@nxbkimdong.com.vn', 'https://nxbkimdong.com.vn')");

        jdbc.update("INSERT INTO suppliers (id, name, address_id, phone, email) VALUES " +
                "(1, 'Công ty Phát hành Sách Miền Nam', 8, '02838299999', 'supply.south@fahasa-partner.vn')," +
                "(2, 'Nhà phân phối Tri Thức Việt', 10, '02438255555', 'supply.north@trithucviet.vn')");

        // 6. Categories
        jdbc.update("INSERT INTO categories (id, name, description) VALUES " +
                "(1, 'Văn học & Tiểu thuyết', 'Tiểu thuyết, truyện dài giàu cảm xúc trong nước và thế giới')," +
                "(2, 'Tâm lý & Chữa lành', 'Thấu hiểu nội tâm, giải tỏa căng thẳng và nuôi dưỡng bình an')," +
                "(3, 'Kinh doanh & Tài chính', 'Quản lý tài chính cá nhân, đầu tư thông minh và tư duy kinh doanh')," +
                "(4, 'Kỹ năng & Phát triển bản thân', 'Xây dựng thói quen tốt, giao tiếp và nâng cao hiệu suất sống')," +
                "(5, 'Khoa học & Lịch sử', 'Khám phá tiến trình nhân loại, tư duy phản biện và thế giới quan')," +
                "(6, 'Thiếu nhi & Gia đình', 'Sách trong trẻo cho tuổi thơ, gia đình và người đọc mọi lứa tuổi')");

        // 7. Book Tags (Mood, Purpose, Reading Effort)
        jdbc.update("INSERT INTO book_tags (id, name) VALUES " +
                "(1, 'Chữa lành')," +
                "(2, 'Truyền cảm hứng')," +
                "(3, 'Dễ đọc cho người mới')," +
                "(4, 'Đọc nhanh cuối tuần')," +
                "(5, 'Quà tặng ý nghĩa')," +
                "(6, 'Tư duy sâu sắc')," +
                "(7, 'Thực chiến áp dụng ngay')," +
                "(8, 'Bestseller tại quầy')," +
                "(9, 'Cảm động lắng đọng')," +
                "(10, 'Hoài niệm tuổi thơ')");

        // 8. Authors
        jdbc.update("INSERT INTO authors (id, first_name, last_name, biography, birth_date, death_date) VALUES " +
                "(1, 'Nhật Ánh', 'Nguyễn', 'Nhà văn được yêu mến hàng đầu Việt Nam với những tác phẩm trong trẻo về tuổi thơ và tuổi mới lớn.', '1955-05-07', NULL)," +
                "(2, 'Minh Niệm', 'Thích', 'Thiền sư, tác giả các cuốn sách tâm lý chữa lành gần gũi với độc giả Việt.', '1975-01-01', NULL)," +
                "(3, 'James', 'Clear', 'Chuyên gia nghiên cứu về hình thành thói quen và cải thiện hiệu suất cá nhân.', '1986-01-22', NULL)," +
                "(4, 'Morgan', 'Housel', 'Chuyên gia tài chính hành vi, cựu cây bút của The Wall Street Journal.', '1983-04-10', NULL)," +
                "(5, 'Paulo', 'Coelho', 'Tiểu thuyết gia người Brazil nổi tiếng toàn cầu với thông điệp theo đuổi ước mơ.', '1947-08-24', NULL)," +
                "(6, 'Yuval Noah', 'Harari', 'Giáo sư sử học tại Đại học Hebrew Jerusalem, tác giả bộ sách Sapiens.', '1976-02-24', NULL)," +
                "(7, 'José Mauro', 'de Vasconcelos', 'Nhà văn Brazil nổi tiếng với lối kể chuyện giàu lòng trắc ẩn về tuổi thơ.', '1920-02-26', '1984-07-24')," +
                "(8, 'Daniel', 'Kahneman', 'Nhà tâm lý học đạt giải Nobel Kinh tế với nghiên cứu về hai hệ thống tư duy.', '1934-03-05', '2024-03-27')," +
                "(9, 'Ichiro', 'Kishimi', 'Nhà triết học và tâm lý học Adler hàng đầu tại Nhật Bản.', '1956-05-01', NULL)," +
                "(10, 'Khaled', 'Hosseini', 'Nhà văn người Mỹ gốc Afghanistan với những tiểu thuyết lay động về tình bạn và sự chuộc lỗi.', '1965-03-04', NULL)," +
                "(11, 'Minh Chánh', 'Lâm', 'Chuyên gia tài chính và quản trị doanh nghiệp với văn phong thực tế cho người Việt.', '1970-08-15', NULL)," +
                "(12, 'Cal', 'Newport', 'Giáo sư khoa học máy tính tại Georgetown, tác giả phương pháp Deep Work.', '1982-06-23', NULL)");

        // 9. Books (12 rich titles)
        jdbc.update("INSERT INTO books (id, title, isbn, publication_year, publisher_id, category_id, language_id, pages, description) VALUES " +
                "(1, 'Cho Tôi Xin Một Vé Đi Tuổi Thơ', '9786041142817', 2023, 1, 6, 1, 208, 'Cuốn sách đưa người đọc trở về thế giới hồn nhiên của cu Mùi ở tuổi lên tám — hài hước, dịu dàng nhưng đầy triết lý dành cho cả người lớn đang mệt mỏi.')," +
                "(2, 'Mắt Biếc', '9786041189218', 2022, 1, 1, 1, 300, 'Chuyện tình đơn phương da diết của Ngạn dành cho Hà Lan gắn liền với làng Đo Đo bình yên và những tiếc nuối tuổi trẻ.')," +
                "(3, 'Hiểu Về Trái Tim', '9786043140019', 2023, 1, 2, 1, 480, '50 bài viết ngắn gọn soi chiếu những cảm xúc quen thuộc: khổ đau, giận dữ, cô đơn, lắng nghe và buông xả. Dễ mở bất kỳ chương nào để đọc ngay tại quầy.')," +
                "(4, 'Thói Quen Nguyên Tử (Atomic Habits)', '9786043075410', 2024, 3, 4, 1, 388, 'Phương pháp thay đổi cuộc sống từ những cải thiện 1% mỗi ngày. Cực kỳ rõ ràng, có bảng tổng kết cuối mỗi chương để áp dụng ngay.')," +
                "(5, 'Tâm Lý Học Về Tiền', '9786043249125', 2024, 3, 3, 1, 384, '19 câu chuyện ngắn cho thấy quản lý tiền bạc không nằm ở công thức toán học phức tạp mà nằm ở hành vi, sự biết đủ và tầm nhìn dài hạn.')," +
                "(6, 'Nhà Giả Kim', '9786049921018', 2023, 2, 1, 1, 228, 'Hành trình chàng chăn cừu Santiago đi tìm kho báu ở Kim Tự Tháp Ai Cập — cuốn sách mỏng, truyền cảm hứng mạnh mẽ cho người đang đứng trước ngã rẽ cuộc đời.')," +
                "(7, 'Sapiens: Lược Sử Loài Người', '9786049581120', 2023, 2, 5, 1, 560, 'Bức tranh toàn cảnh đầy cuốn hút giải thích vì sao loài Homo sapiens vươn lên làm chủ Trái Đất thông qua ngôn ngữ, tiền tệ, tôn giáo và khoa học.')," +
                "(8, 'Cây Cam Ngọt Của Tôi', '9786043198713', 2023, 2, 1, 1, 244, 'Câu chuyện về cậu bé Zezé năm tuổi tinh nghịch nhưng giàu tình yêu thương bên cây cam ngọt sau vườn — cuốn sách chạm tới phần dịu dàng nhất trong mỗi người.')," +
                "(9, 'Tư Duy Nhanh Và Chậm', '9786048891237', 2022, 3, 5, 1, 612, 'Công trình kinh điển bóc tách hai hệ thống tư duy con người và những thiên kiến nhận thức khiến chúng ta ra quyết định sai lầm trong công việc lẫn đầu tư.')," +
                "(10, 'Dám Bị Ghét', '9786049684210', 2023, 2, 2, 1, 336, 'Viết dưới dạng đối thoại lôi cuốn giữa Chàng thanh niên và Triết gia, giúp bạn tháo gỡ áp lực phải làm hài lòng tất cả mọi người.')," +
                "(11, 'Tài Chính Cá Nhân Dành Cho Người Việt Nam', '9786043451092', 2024, 3, 3, 1, 276, 'Hướng dẫn thực tế từ lập ngân sách, quỹ dự phòng, bảo hiểm đến đầu tư chứng khoán và bất động sản sát với bối cảnh tại Việt Nam.')," +
                "(12, 'Làm Ra Làm, Chơi Ra Chơi (Deep Work)', '9786043079999', 2023, 3, 4, 1, 312, 'Bí quyết rèn luyện năng lực tập trung sâu giữa thời đại xao nhãng bởi mạng xã hội và thông báo liên tục.')");

        // Book-Author mappings
        for (int i = 1; i <= 12; i++) {
            int authorId = switch (i) {
                case 1, 2 -> 1;
                case 3 -> 2;
                case 4 -> 3;
                case 5 -> 4;
                case 6 -> 5;
                case 7 -> 6;
                case 8 -> 7;
                case 9 -> 8;
                case 10 -> 9;
                case 11 -> 11;
                case 12 -> 12;
                default -> 1;
            };
            jdbc.update("INSERT INTO book_authors (book_id, author_id) VALUES (?, ?)", i, authorId);
        }

        // Book-Tag mappings
        int[][] tagMappings = {
                {1, 1}, {1, 4}, {1, 5}, {1, 10},
                {2, 8}, {2, 9}, {2, 10},
                {3, 1}, {3, 3}, {3, 5}, {3, 8},
                {4, 2}, {4, 3}, {4, 7}, {4, 8},
                {5, 3}, {5, 6}, {5, 7}, {5, 8},
                {6, 2}, {6, 3}, {6, 4}, {6, 5}, {6, 8},
                {7, 6}, {7, 8},
                {8, 1}, {8, 4}, {8, 5}, {8, 8}, {8, 9},
                {9, 6}, {9, 7},
                {10, 1}, {10, 2}, {10, 6}, {10, 8},
                {11, 3}, {11, 7},
                {12, 2}, {12, 7}
        };
        for (int[] m : tagMappings) {
            jdbc.update("INSERT INTO book_tag_mappings (book_id, tag_id) VALUES (?, ?)", m[0], m[1]);
        }

        // 10. Users (2 Staff + 1 Admin + 5 Customers)
        jdbc.update("INSERT INTO users (id, first_name, last_name, email, phone, password_hash, role_id, address_id) VALUES " +
                "(1, 'Quản Trị', 'Hệ Thống', 'admin@bookcrm.vn', '0909000001', 'hashed_pw', 3, 1)," +
                "(2, 'Minh Anh', 'Trần', 'minhanh.staff@bookcrm.vn', '0909000002', 'hashed_pw', 2, 1)," +
                "(3, 'Hoàng Nam', 'Lê', 'hoangnam.staff@bookcrm.vn', '0909000003', 'hashed_pw', 2, 3)," +
                "(4, 'Thu Hà', 'Nguyễn', 'thuha@gmail.com', '0901234567', 'hashed_pw', 1, 9)," +
                "(5, 'Quốc Bảo', 'Phạm', 'quocbao@gmail.com', '0912345678', 'hashed_pw', 1, 11)," +
                "(6, 'Lan Hương', 'Vũ', 'lanhuong@gmail.com', '0987654321', 'hashed_pw', 1, 10)," +
                "(7, 'Đức Duy', 'Đặng', 'ducduy@gmail.com', '0933445566', 'hashed_pw', 1, 12)," +
                "(8, 'Khánh Linh', 'Bùi', 'khanhlinh@gmail.com', '0977889900', 'hashed_pw', 1, 8)");

        jdbc.update("INSERT INTO staff_profiles (id, user_id, library_id, salary, hire_date) VALUES " +
                "(1, 2, 1, 14500000.00, '2024-03-01')," +
                "(2, 3, 3, 14000000.00, '2024-06-15')");

        jdbc.update("INSERT INTO memberships (id, user_id, library_id, card_number, registration_date, expiration_date, status) VALUES " +
                "(1, 4, 1, 'MBR-1001', '2025-01-10', '2027-01-10', 'ACTIVE')," +
                "(2, 5, 1, 'MBR-1002', '2025-03-15', '2027-03-15', 'ACTIVE')," +
                "(3, 6, 3, 'MBR-1003', '2025-05-20', '2027-05-20', 'ACTIVE')," +
                "(4, 7, 2, 'MBR-1004', '2025-08-01', '2027-08-01', 'ACTIVE')," +
                "(5, 8, 1, 'MBR-1005', '2026-01-12', '2028-01-12', 'ACTIVE')");

        // 11. Purchase Orders & Order Items (stores reference retail prices per book!)
        jdbc.update("INSERT INTO purchase_orders (id, supplier_id, order_date, delivery_date, total_cost, status, staff_id) VALUES " +
                "(1, 1, '2026-10-01 09:00:00', '2026-10-05 14:00:00', 15200000.00, 'DELIVERED', 1)");

        double[] prices = {0, 95000, 115000, 158000, 189000, 179000, 89000, 255000, 108000, 279000, 136000, 165000, 169000};
        for (int bookId = 1; bookId <= 12; bookId++) {
            jdbc.update("INSERT INTO order_items (id, purchase_order_id, book_id, quantity, unit_price) VALUES (?, 1, ?, 15, ?)",
                    bookId, bookId, prices[bookId]);
        }

        // 12. Copies across branches with Shelf Location in `condition`
        String[] shelves = {
                "",
                "Tầng 1 - Kệ A1 (Có bản đọc thử)",
                "Tầng 1 - Kệ A2 (Văn học Việt)",
                "Tầng 1 - Kệ B1 (Góc Chữa lành - Có bản đọc thử)",
                "Tầng 2 - Kệ C1 (Kỹ năng Bestseller)",
                "Tầng 2 - Kệ C3 (Tài chính & Đầu tư)",
                "Tầng 1 - Kệ A3 (Bàn Sách Truyền cảm hứng)",
                "Tầng 2 - Kệ D1 (Lịch sử & Khoa học)",
                "Tầng 1 - Kệ A1 (Bàn Quà tặng - Có bản đọc thử)",
                "Tầng 2 - Kệ D2 (Tư duy chuyên sâu)",
                "Tầng 1 - Kệ B2 (Tâm lý ứng dụng)",
                "Tầng 2 - Kệ C3 (Tài chính thực chiến)",
                "Tầng 2 - Kệ C2 (Hiệu suất công việc)"
        };

        int copyId = 1;
        for (int bookId = 1; bookId <= 12; bookId++) {
            // Branch 1 stock (2 copies for most books, book 9 temporarily out of stock at branch 1 to test alternative/branch transfer!)
            if (bookId != 9) {
                jdbc.update("INSERT INTO copies (id, book_id, library_id, barcode, `condition`, status) VALUES (?, ?, 1, ?, ?, 'AVAILABLE')",
                        copyId, bookId, String.format("CN1-%02d-A", bookId), shelves[bookId]);
                copyId++;
                if (bookId <= 6) {
                    jdbc.update("INSERT INTO copies (id, book_id, library_id, barcode, `condition`, status) VALUES (?, ?, 1, ?, ?, 'AVAILABLE')",
                            copyId, bookId, String.format("CN1-%02d-B", bookId), shelves[bookId]);
                    copyId++;
                }
            } else {
                jdbc.update("INSERT INTO copies (id, book_id, library_id, barcode, `condition`, status) VALUES (?, ?, 1, ?, ?, 'LOANED')",
                        copyId, bookId, "CN1-09-A", shelves[bookId]);
                copyId++;
            }

            // Branch 2 stock
            if (bookId % 3 != 0 || bookId == 9) {
                jdbc.update("INSERT INTO copies (id, book_id, library_id, barcode, `condition`, status) VALUES (?, ?, 2, ?, ?, 'AVAILABLE')",
                        copyId, bookId, String.format("CN2-%02d-A", bookId), shelves[bookId]);
                copyId++;
            }

            // Branch 3 stock
            if (bookId != 2) {
                jdbc.update("INSERT INTO copies (id, book_id, library_id, barcode, `condition`, status) VALUES (?, ?, 3, ?, ?, 'AVAILABLE')",
                        copyId, bookId, String.format("CN3-%02d-A", bookId), shelves[bookId]);
                copyId++;
            }
        }

        // 13. Loans (Past reading/purchase history driving personalized CRM taste!)
        // Member 1 (Thu Hà - loves Healing & Emotional Literature: read books 3, 8, 1)
        jdbc.update("INSERT INTO loans (id, copy_id, membership_id, loan_date, due_date, return_date, staff_id) VALUES " +
                // copy ids: book3=8, book8=25, book1=1, book5=15, book4=11, book7=24, book6=19
                "(1, 8, 1, '2026-09-10 10:00:00', '2026-09-24 10:00:00', '2026-09-20 16:00:00', 1)," +
                "(2, 25, 1, '2026-10-05 15:30:00', '2026-10-19 15:30:00', '2026-10-17 18:00:00', 1)," +
                "(3, 1, 1, '2026-11-02 11:00:00', '2026-11-16 11:00:00', '2026-11-12 14:00:00', 1)," +
                // Member 2 (Quốc Bảo - loves Finance & Practical Self-help: read books 5, 4)
                "(4, 15, 2, '2026-10-12 09:30:00', '2026-10-26 09:30:00', '2026-10-24 17:00:00', 1)," +
                "(5, 11, 2, '2026-11-10 14:00:00', '2026-11-24 14:00:00', '2026-11-22 19:00:00', 1)," +
                // Member 3 (Lan Hương - loves Deep Thinking & History: read book 7)
                "(6, 24, 3, '2026-10-20 10:15:00', '2026-11-03 10:15:00', '2026-11-01 16:45:00', 2)," +
                // Member 4 (Đức Duy - loves Inspirational Fiction: read book 6)
                "(7, 19, 4, '2026-11-15 18:00:00', '2026-11-29 18:00:00', '2026-11-27 20:00:00', 1)");

        // 14. Reviews (Authentic bookstore community feedback)
        jdbc.update("INSERT INTO reviews (id, book_id, user_id, rating, comment, review_date) VALUES " +
                "(1, 1, 4, 5, 'Vừa hài hước vừa rưng rưng. Rất hợp mua đọc cuối tuần hoặc làm quà tặng cho bạn bè.', '2026-11-13 09:00:00')," +
                "(2, 3, 4, 5, 'Mỗi chương chỉ khoảng 6-8 trang nên cực dễ đọc, lúc đang rối bời mở đại một trang cũng thấy nhẹ lòng.', '2026-09-21 20:30:00')," +
                "(3, 4, 5, 5, 'Sách viết cực mạch lạc, không sáo rỗng. Mình áp dụng quy tắc 2 phút trong sách thấy hiệu quả ngay tuần đầu.', '2026-11-23 10:15:00')," +
                "(4, 5, 5, 5, 'Ai mới tìm hiểu tài chính cá nhân nên đọc cuốn này đầu tiên trước khi đọc sách kỹ thuật đầu tư.', '2026-10-25 21:00:00')," +
                "(5, 6, 7, 5, 'Sách mỏng, đọc một buổi chiều là xong nhưng dư âm truyền động lực rất lớn.', '2026-11-28 11:20:00')," +
                "(6, 7, 6, 5, 'Sách hơi dày (hơn 500 trang) nhưng lối kể cuốn hút bất ngờ, mở rộng góc nhìn cực kỳ nhiều.', '2026-11-02 15:00:00')," +
                "(7, 8, 8, 5, 'Một trong những cuốn tiểu thuyết cảm động nhất mình từng cầm trên tay ở hiệu sách, nhớ mang theo khăn giấy!', '2026-11-18 19:45:00')," +
                "(8, 10, 4, 4, 'Góc nhìn tâm lý học Adler khá mới mẻ, dạng hội thoại nên không bị khô khan.', '2026-11-25 14:10:00')," +
                "(9, 9, 6, 5, 'Rất sâu sắc và nhiều nghiên cứu thực nghiệm, hợp đọc chậm để ngẫm hơn là đọc lướt.', '2026-11-29 08:40:00')," +
                "(10, 11, 5, 4, 'Ví dụ sát với thu nhập và kênh đầu tư ở Việt Nam, người mới đi làm đọc rất dễ hiểu.', '2026-11-30 17:00:00')");

        // 15. Reservations (Customer In-store Hold / Shortlist)
        jdbc.update("INSERT INTO reservations (id, book_id, membership_id, reservation_date, expiration_date, status) VALUES " +
                "(1, 10, 1, '2026-12-03 09:30:00', '2026-12-05 21:00:00', 'HOLD_AT_COUNTER')," +
                "(2, 11, 2, '2026-12-03 10:15:00', '2026-12-05 21:00:00', 'WISHLIST')");

        // 16. Notification Templates & Notifications
        jdbc.update("INSERT INTO notification_templates (id, name, subject, body) VALUES " +
                "(1, 'BOOK_RECOMMENDATION', 'Gợi ý sách hợp gu đọc của bạn tại hiệu sách', 'Chào {name}, dựa trên gu đọc của bạn, chúng tôi vừa chọn riêng cuốn \"{book}\" đang có sẵn tại quầy.')," +
                "(2, 'HOLD_READY', 'Sách bạn chọn đã được giữ sẵn tại quầy tư vấn', 'Chào {name}, cuốn sách bạn chọn trên hệ thống đã được nhân viên chuẩn bị sẵn tại quầy. Mời bạn ghé nhận!')," +
                "(3, 'RESTOCK_ALERT', 'Sách trong Wishlist của bạn đã về hàng!', 'Tin vui cho {name}! Cuốn sách bạn quan tâm vừa cập bến chi nhánh gần bạn nhất.')");

        jdbc.update("INSERT INTO notifications (id, user_id, template_id, sent_date, status) VALUES " +
                "(1, 4, 2, '2026-12-03 09:35:00', 'SENT')," +
                "(2, 5, 1, '2026-12-02 16:00:00', 'SENT')");

        // 17. Bookstore Events
        jdbc.update("INSERT INTO events (id, title, description, start_time, end_time, capacity, library_id) VALUES " +
                "(1, 'Workshop: Chọn Sách Chữa Lành Cho Ngày Cuối Năm', 'Buổi trò chuyện ấm cúng giúp độc giả tìm cuốn sách đồng hành phù hợp với trạng thái cảm xúc hiện tại.', '2026-12-12 09:30:00', '2026-12-12 11:30:00', 45, 1)," +
                "(2, 'Book Talk: Quản Lý Tài Chính Cá Nhân Tuổi 20-30', 'Giao lưu thực tế về thói quen tài chính thông minh và ký tặng sách cùng diễn giả.', '2026-12-19 18:30:00', '2026-12-19 20:30:00', 60, 3)");

        jdbc.update("INSERT INTO event_registrations (id, event_id, user_id, registration_date) VALUES " +
                "(1, 1, 4, '2026-12-01 12:00:00')," +
                "(2, 1, 8, '2026-12-02 09:20:00')," +
                "(3, 2, 5, '2026-12-02 15:40:00')");

        // 18. Fine Policies (kept clean for full schema integrity) & Audit Logs
        jdbc.update("INSERT INTO fine_policies (id, name, daily_rate, max_fine) VALUES " +
                "(1, 'Chính sách đọc mượn tiêu chuẩn', 5.00, 100.00)");

        jdbc.update("INSERT INTO audit_logs (id, user_id, action, action_date, ip_address) VALUES " +
                "(1, 2, 'Tư vấn tại quầy cho Nguyễn Thu Hà (MBR-1001): Gợi ý sách Dám Bị Ghét - Khách chốt giữ sách tại Kệ B2', '2026-12-03 09:30:00', '127.0.0.1')," +
                "(2, 2, 'Tra cứu hồ sơ CRM Phạm Quốc Bảo (MBR-1002): Đề xuất combo sách Tài chính thực chiến', '2026-12-02 16:00:00', '127.0.0.1')");

        log.info("Successfully seeded all sample data into 'library' database!");
    }
}
