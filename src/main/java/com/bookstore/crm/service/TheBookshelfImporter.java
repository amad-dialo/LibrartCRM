package com.bookstore.crm.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;

/**
 * Kéo dữ liệu sách thật từ https://www.thebookshelf.vn/products.json
 * và nạp thẳng vào đúng cấu trúc 30 bảng MySQL (books, authors, publishers, categories, book_tags, order_items, copies).
 */
@Service
public class TheBookshelfImporter {

    private static final Logger log = LoggerFactory.getLogger(TheBookshelfImporter.class);
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public record SyncResult(int imported, int skipped, String source) {}

    public TheBookshelfImporter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private synchronized int nextId(String tableName) {
        Integer max = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM " + tableName, Integer.class);
        return (max == null ? 0 : max) + 1;
    }

    public SyncResult syncFromTheBookshelf(int limit, boolean replaceExistingCatalog) {
        int safeLimit = Math.max(10, Math.min(limit, 500));
        int perPage = 50;
        int maxPages = (safeLimit + perPage - 1) / perPage;

        try {
            if (replaceExistingCatalog) {
                clearCatalogOnly();
            }

            // Ensure base Purchase Order #1 exists for storing retail prices in order_items
            ensureBasePurchaseOrder();
            // Ensure English language exists (id=2)
            ensureLanguages();

            int imported = 0;
            int skipped = 0;

            for (int page = 1; page <= maxPages; page++) {
                if (imported + skipped >= safeLimit) {
                    break;
                }
                String url = "https://www.thebookshelf.vn/products.json?limit=" + perPage + "&page=" + page;
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .header("User-Agent", "BookstoreCRM/1.0")
                        .timeout(Duration.ofSeconds(15))
                        .GET()
                        .build();

                HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() != 200) {
                    throw new IllegalStateException("thebookshelf.vn trả về mã HTTP " + resp.statusCode());
                }

                JsonNode root = mapper.readTree(resp.body());
                JsonNode products = root.path("products");
                if (!products.isArray() || products.isEmpty()) {
                    break;
                }

                for (JsonNode p : products) {
                    if (imported + skipped >= safeLimit) {
                        break;
                    }
                    String rawName = text(p, "name");
                    if (rawName.isBlank()) {
                        skipped++;
                        continue;
                    }

                    JsonNode firstVariant = p.path("variants").isArray() && !p.path("variants").isEmpty()
                            ? p.path("variants").get(0) : null;

                    String isbn = extractIsbn(p, firstVariant);
                    String coverUrl = extractCoverImage(p, firstVariant);
                    Integer existing = jdbc.queryForObject("SELECT COUNT(*) FROM books WHERE isbn = ?", Integer.class, isbn);
                    if (existing != null && existing > 0) {
                        if (!coverUrl.isBlank()) {
                            jdbc.update("""
                                    UPDATE books
                                    SET description = CONCAT(description, '\n[COVER:', ?, ']')
                                    WHERE isbn = ? AND description NOT LIKE '%[COVER:%'
                                    """, coverUrl, isbn);
                        }
                        skipped++;
                        continue;
                    }

                    // Parse title & author hint from "Title - Author" if applicable
                    String title = rawName.length() > 255 ? rawName.substring(0, 255) : rawName;
                    String vendor = text(p, "vendor");
                    if (vendor.isBlank()) vendor = "The Bookshelf";

                    String productType = text(p, "product_type");
                    if (productType.isBlank()) productType = "General Books";

                    String summary = stripHtml(text(p, "summary"));
                    String content = stripHtml(text(p, "content"));
                    String description = !summary.isBlank() ? summary : (!content.isBlank() ? content : "Sách tuyển chọn từ The Bookshelf Vietnam.");
                    if (description.length() > 1100) description = description.substring(0, 1097) + "...";
                    if (!coverUrl.isBlank()) {
                        description = description + "\n[COVER:" + coverUrl + "]";
                    }

                    BigDecimal price = BigDecimal.valueOf(p.path("price").asDouble(180000));
                    if (price.compareTo(BigDecimal.ZERO) <= 0) {
                        price = BigDecimal.valueOf(180000);
                    }

                    int categoryId = findOrCreateCategory(productType);
                    int publisherId = findOrCreatePublisher(vendor);
                    int languageId = looksVietnamese(title + " " + description) ? 1 : 2;
                    int pages = estimatePages(firstVariant);

                    int bookId = nextId("books");
                    jdbc.update("""
                            INSERT INTO books (id, title, isbn, publication_year, publisher_id, category_id, language_id, pages, description)
                            VALUES (?, ?, ?, 2025, ?, ?, ?, ?, ?)
                            """, bookId, title, isbn, publisherId, categoryId, languageId, pages, description);

                    // Author
                    String authorName = extractAuthor(rawName, vendor);
                    int authorId = findOrCreateAuthor(authorName);
                    jdbc.update("INSERT INTO book_authors (book_id, author_id) VALUES (?, ?)", bookId, authorId);

                    // Tags
                    JsonNode tagsNode = p.path("tags");
                    if (tagsNode.isArray()) {
                        Set<Integer> linked = new HashSet<>();
                        for (JsonNode t : tagsNode) {
                            String tagName = t.asText("").trim();
                            if (!tagName.isBlank() && tagName.length() <= 50) {
                                int tagId = findOrCreateTag(tagName);
                                if (linked.add(tagId)) {
                                    jdbc.update("INSERT INTO book_tag_mappings (book_id, tag_id) VALUES (?, ?)", bookId, tagId);
                                }
                            }
                        }
                    }

                    // Price in order_items
                    int qty = firstVariant != null ? Math.max(1, firstVariant.path("inventory_quantity").asInt(2)) : 2;
                    int oiId = nextId("order_items");
                    jdbc.update("INSERT INTO order_items (id, purchase_order_id, book_id, quantity, unit_price) VALUES (?, 1, ?, ?, ?)",
                            oiId, bookId, qty, price);

                    // Copies in branch 1 (and branch 2 if available)
                    boolean available = p.path("available").asBoolean(true);
                    String shelf = shelfForCategory(productType);
                    String skuPrefix = (firstVariant != null && !text(firstVariant, "sku").isBlank())
                            ? text(firstVariant, "sku") : ("TBS-" + bookId);

                    int copy1 = nextId("copies");
                    String barcode1 = uniqueBarcode(skuPrefix + "-B1-" + copy1);
                    jdbc.update("INSERT INTO copies (id, book_id, library_id, barcode, `condition`, status) VALUES (?, ?, 1, ?, ?, ?)",
                            copy1, bookId, barcode1, shelf, available ? "AVAILABLE" : "LOANED");

                    if (available && qty >= 2) {
                        int copy2 = nextId("copies");
                        String barcode2 = uniqueBarcode(skuPrefix + "-B2-" + copy2);
                        jdbc.update("INSERT INTO copies (id, book_id, library_id, barcode, `condition`, status) VALUES (?, ?, 2, ?, ?, 'AVAILABLE')",
                                copy2, bookId, barcode2, shelf);
                    }

                    imported++;
                }
            }

            // Record audit log
            Integer staffUser = jdbc.queryForObject("SELECT id FROM users ORDER BY id LIMIT 1", Integer.class);
            if (staffUser != null) {
                int logId = nextId("audit_logs");
                jdbc.update("INSERT INTO audit_logs (id, user_id, action, action_date, ip_address) VALUES (?, ?, ?, NOW(), '127.0.0.1')",
                        logId, staffUser, "Đồng bộ " + imported + " đầu sách thật từ thebookshelf.vn (bỏ qua " + skipped + " sách trùng)");
            }

            log.info("Imported {} books from thebookshelf.vn (skipped {})", imported, skipped);
            return new SyncResult(imported, skipped, "thebookshelf.vn");
        } catch (Exception e) {
            log.error("Failed to sync from thebookshelf.vn", e);
            throw new RuntimeException("Không thể đồng bộ từ thebookshelf.vn: " + e.getMessage(), e);
        }
    }

    private void clearCatalogOnly() {
        jdbc.execute("SET FOREIGN_KEY_CHECKS=0");
        try {
            jdbc.update("DELETE FROM reviews");
            jdbc.update("DELETE FROM reservations");
            jdbc.update("DELETE FROM fines");
            jdbc.update("DELETE FROM loans");
            jdbc.update("DELETE FROM copies");
            jdbc.update("DELETE FROM order_items");
            jdbc.update("DELETE FROM book_tag_mappings");
            jdbc.update("DELETE FROM book_authors");
            jdbc.update("DELETE FROM books");
            jdbc.update("DELETE FROM book_tags");
            jdbc.update("DELETE FROM categories");
        } finally {
            jdbc.execute("SET FOREIGN_KEY_CHECKS=1");
        }
    }

    private void ensureLanguages() {
        Integer vi = jdbc.queryForObject("SELECT COUNT(*) FROM languages WHERE id = 1", Integer.class);
        if (vi == null || vi == 0) {
            jdbc.update("INSERT INTO languages (id, code, name) VALUES (1, 'vi', 'Tiếng Việt')");
        }
        Integer en = jdbc.queryForObject("SELECT COUNT(*) FROM languages WHERE id = 2", Integer.class);
        if (en == null || en == 0) {
            jdbc.update("INSERT INTO languages (id, code, name) VALUES (2, 'en', 'Tiếng Anh')");
        }
    }

    private void ensureBasePurchaseOrder() {
        Integer po = jdbc.queryForObject("SELECT COUNT(*) FROM purchase_orders WHERE id = 1", Integer.class);
        if (po == null || po == 0) {
            jdbc.update("INSERT INTO purchase_orders (id, supplier_id, order_date, delivery_date, total_cost, status, staff_id) VALUES (1, 1, NOW(), NOW(), 0.00, 'DELIVERED', 1)");
        }
    }

    private int findOrCreateCategory(String name) {
        String clean = name.length() > 100 ? name.substring(0, 100) : name;
        List<Integer> ids = jdbc.queryForList("SELECT id FROM categories WHERE LOWER(name) = LOWER(?) LIMIT 1", Integer.class, clean);
        if (!ids.isEmpty()) return ids.get(0);
        int id = nextId("categories");
        jdbc.update("INSERT INTO categories (id, name, description) VALUES (?, ?, ?)",
                id, clean, "Tuyển tập sách " + clean + " từ The Bookshelf Vietnam");
        return id;
    }

    private int findOrCreatePublisher(String vendor) {
        String clean = vendor.length() > 255 ? vendor.substring(0, 255) : vendor;
        List<Integer> ids = jdbc.queryForList("SELECT id FROM publishers WHERE LOWER(name) = LOWER(?) LIMIT 1", Integer.class, clean);
        if (!ids.isEmpty()) return ids.get(0);
        int id = nextId("publishers");
        String email = "pub" + id + "@thebookshelf.vn";
        jdbc.update("INSERT INTO publishers (id, name, address_id, phone, email, website) VALUES (?, ?, 1, '02838221111', ?, 'https://www.thebookshelf.vn')",
                id, clean, email);
        return id;
    }

    private int findOrCreateAuthor(String fullName) {
        String trimmed = fullName.trim();
        int sp = trimmed.lastIndexOf(' ');
        String first = sp > 0 ? trimmed.substring(0, sp).trim() : trimmed;
        String last = sp > 0 ? trimmed.substring(sp + 1).trim() : "Author";
        if (first.length() > 100) first = first.substring(0, 100);
        if (last.length() > 100) last = last.substring(0, 100);

        List<Integer> ids = jdbc.queryForList(
                "SELECT id FROM authors WHERE LOWER(first_name) = LOWER(?) AND LOWER(last_name) = LOWER(?) LIMIT 1",
                Integer.class, first, last);
        if (!ids.isEmpty()) return ids.get(0);

        int id = nextId("authors");
        jdbc.update("INSERT INTO authors (id, first_name, last_name, biography, birth_date, death_date) VALUES (?, ?, ?, ?, '1980-01-01', NULL)",
                id, first, last, "Tác giả / đơn vị phát hành có sách tại The Bookshelf Vietnam.");
        return id;
    }

    private int findOrCreateTag(String tagName) {
        List<Integer> ids = jdbc.queryForList("SELECT id FROM book_tags WHERE LOWER(name) = LOWER(?) LIMIT 1", Integer.class, tagName);
        if (!ids.isEmpty()) return ids.get(0);
        int id = nextId("book_tags");
        jdbc.update("INSERT INTO book_tags (id, name) VALUES (?, ?)", id, tagName);
        return id;
    }

    private String extractCoverImage(JsonNode p, JsonNode variant) {
        String img = text(p, "featured_image");
        if (img.isBlank() && p.path("images").isArray() && !p.path("images").isEmpty()) {
            JsonNode first = p.path("images").get(0);
            img = first.isTextual() ? first.asText("") : text(first, "src");
        }
        if (img.isBlank() && variant != null && variant.has("featured_image")) {
            JsonNode vf = variant.get("featured_image");
            img = vf.isTextual() ? vf.asText("") : text(vf, "src");
        }
        if (img.startsWith("//")) img = "https:" + img;
        return img.startsWith("http") ? img : "";
    }

    private String extractIsbn(JsonNode p, JsonNode variant) {
        if (variant != null) {
            String bc = text(variant, "barcode").replaceAll("[^0-9]", "");
            if (bc.length() == 13 || bc.length() == 10) {
                return bc;
            }
        }
        long pid = p.path("id").asLong(System.currentTimeMillis() % 100000000L);
        String digits = String.format("%010d", Math.abs(pid) % 10_000_000_000L);
        return "978" + digits;
    }

    private String extractAuthor(String name, String vendor) {
        int dash = name.lastIndexOf(" - ");
        if (dash > 3 && dash + 3 < name.length()) {
            String candidate = name.substring(dash + 3).trim();
            if (candidate.length() >= 2 && candidate.length() <= 60) {
                return candidate;
            }
        }
        return vendor;
    }

    private int estimatePages(JsonNode variant) {
        if (variant != null) {
            double grams = variant.path("weight").asDouble(0);
            if (grams >= 100 && grams <= 1500) {
                return Math.max(120, Math.min(700, (int) Math.round(grams * 0.9)));
            }
        }
        return 280;
    }

    private String shelfForCategory(String category) {
        String c = category.toLowerCase(Locale.ROOT);
        if (c.contains("art") || c.contains("design")) return "Tầng 1 - Kệ Art & Design";
        if (c.contains("finance") || c.contains("business") || c.contains("econ")) return "Tầng 2 - Kệ Kinh tế & Tài chính";
        if (c.contains("philosophy") || c.contains("psych")) return "Tầng 1 - Kệ Tâm lý & Triết học";
        if (c.contains("romance") || c.contains("fiction") || c.contains("lit")) return "Tầng 1 - Kệ Văn học & Tiểu thuyết";
        if (c.contains("child") || c.contains("young")) return "Tầng 1 - Kệ Thiếu nhi";
        return "Tầng 2 - Kệ The Bookshelf (" + (category.length() > 18 ? category.substring(0, 18) : category) + ")";
    }

    private String uniqueBarcode(String raw) {
        return raw.length() > 50 ? raw.substring(0, 50) : raw;
    }

    private boolean looksVietnamese(String text) {
        return text.matches(".*[àáảãạăằắẳẵặâầấẩẫậđèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵ].*");
    }

    private String stripHtml(String html) {
        if (html == null || html.isBlank()) return "";
        return html.replaceAll("<[^>]+>", " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private String text(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return "";
        return node.get(field).asText("").trim();
    }
}
