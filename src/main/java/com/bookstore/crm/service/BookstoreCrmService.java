package com.bookstore.crm.service;

import com.bookstore.crm.model.Models.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class BookstoreCrmService {

    private final JdbcTemplate jdbc;

    public BookstoreCrmService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Bỏ dấu tiếng Việt + chữ thường để khách gõ "tai chinh" vẫn tìm ra "Tài chính". */
    static String normalize(String s) {
        if (s == null) return "";
        String n = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace('đ', 'd').replace('Đ', 'D');
        return n.toLowerCase(Locale.ROOT);
    }

    static String extractCoverUrl(String desc) {
        if (desc == null) return null;
        int start = desc.indexOf("[COVER:");
        if (start < 0) return null;
        int end = desc.indexOf(']', start + 7);
        if (end <= start + 7) return null;
        String url = desc.substring(start + 7, end).trim();
        return url.isEmpty() ? null : url;
    }

    static String stripCoverMarker(String desc) {
        if (desc == null) return "";
        return desc.replaceAll("\\r?\\n?\\[COVER:[^\\]]+\\]", "").trim();
    }

    private synchronized int nextId(String tableName) {
        Integer max = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM " + tableName, Integer.class);
        return (max == null ? 0 : max) + 1;
    }

    // =========================================================================
    // 1. REFERENCE DATA (BRANCHES, CATEGORIES, TAGS)
    // =========================================================================

    public List<BranchView> getAllBranches() {
        String sql = """
                SELECT l.id, l.name, a.street, a.city, l.phone, l.email,
                       COALESCE((SELECT CONCAT(TIME_FORMAT(open_time, '%H:%i'), ' - ', TIME_FORMAT(close_time, '%H:%i'))
                                 FROM library_hours lh WHERE lh.library_id = l.id LIMIT 1), '08:30 - 22:00') AS hours
                FROM libraries l
                JOIN addresses a ON l.address_id = a.id
                ORDER BY l.id
                """;
        return jdbc.query(sql, (rs, i) -> new BranchView(
                rs.getInt("id"),
                rs.getString("name"),
                rs.getString("street"),
                rs.getString("city"),
                rs.getString("phone"),
                rs.getString("email"),
                rs.getString("hours")
        ));
    }

    public List<CategoryView> getAllCategories() {
        String sql = """
                SELECT c.id, c.name, c.description, COUNT(b.id) AS book_count
                FROM categories c
                LEFT JOIN books b ON b.category_id = c.id
                GROUP BY c.id, c.name, c.description
                HAVING COUNT(b.id) > 0
                ORDER BY book_count DESC, c.name ASC
                """;
        return jdbc.query(sql, (rs, i) -> new CategoryView(
                rs.getInt("id"),
                rs.getString("name"),
                rs.getString("description"),
                rs.getInt("book_count")
        ));
    }

    public List<TagView> getAllTags() {
        String sql = """
                SELECT t.id, t.name, COUNT(m.book_id) AS book_count
                FROM book_tags t
                LEFT JOIN book_tag_mappings m ON m.tag_id = t.id
                GROUP BY t.id, t.name
                HAVING COUNT(m.book_id) > 0
                ORDER BY book_count DESC, t.name ASC
                """;
        return jdbc.query(sql, (rs, i) -> new TagView(
                rs.getInt("id"),
                rs.getString("name"),
                rs.getInt("book_count")
        ));
    }

    // =========================================================================
    // 2. SMART BOOK FINDER & RECOMMENDATION ENGINE
    // =========================================================================

    public List<BookCardView> findAndRecommendBooks(FinderCriteria criteria) {
        int activeBranch = (criteria.branchId() != null && criteria.branchId() > 0) ? criteria.branchId() : 1;

        // Preload tags per book
        Map<Integer, List<Integer>> bookTagIds = new HashMap<>();
        Map<Integer, List<String>> bookTagNames = new HashMap<>();
        jdbc.query("""
                SELECT m.book_id, t.id AS tag_id, t.name AS tag_name
                FROM book_tag_mappings m
                JOIN book_tags t ON m.tag_id = t.id
                ORDER BY t.id
                """, rs -> {
            int bId = rs.getInt("book_id");
            bookTagIds.computeIfAbsent(bId, k -> new ArrayList<>()).add(rs.getInt("tag_id"));
            bookTagNames.computeIfAbsent(bId, k -> new ArrayList<>()).add(rs.getString("tag_name"));
        });

        // Optional: Load personalized reader profile if memberLookup is provided
        Set<Integer> memberReadBookIds = new HashSet<>();
        Set<Integer> memberFavCategories = new HashSet<>();
        Set<Integer> memberFavTags = new HashSet<>();
        String memberName = null;

        if (criteria.memberLookup() != null && !criteria.memberLookup().isBlank()) {
            Optional<CustomerSummaryView> memberOpt = findMemberByLookup(criteria.memberLookup().trim());
            if (memberOpt.isPresent()) {
                CustomerSummaryView m = memberOpt.get();
                memberName = m.fullName();
                memberReadBookIds.addAll(getReadBookIdsForMember(m.membershipId()));
                memberFavCategories.addAll(getFavoriteCategoryIdsForMember(m.membershipId()));
                memberFavTags.addAll(getFavoriteTagIdsForMember(m.membershipId()));
            }
        }

        String sql = """
                SELECT b.id, b.title, b.isbn, b.publication_year, b.pages, b.description,
                       b.category_id, c.name AS category_name,
                       l.name AS language_name, p.name AS publisher_name,
                       COALESCE((SELECT GROUP_CONCAT(CONCAT(a.last_name, ' ', a.first_name) SEPARATOR ', ')
                                 FROM book_authors ba JOIN authors a ON ba.author_id = a.id
                                 WHERE ba.book_id = b.id), 'Nhiều tác giả') AS authors,
                       COALESCE((SELECT MAX(oi.unit_price) FROM order_items oi WHERE oi.book_id = b.id), 120000) AS price,
                       COALESCE((SELECT ROUND(AVG(r.rating), 1) FROM reviews r WHERE r.book_id = b.id), 0.0) AS avg_rating,
                       (SELECT COUNT(*) FROM reviews r WHERE r.book_id = b.id) AS review_count,
                       (SELECT COUNT(*) FROM copies cp WHERE cp.book_id = b.id AND cp.status = 'AVAILABLE') AS total_avail,
                       (SELECT COUNT(*) FROM copies cp WHERE cp.book_id = b.id AND cp.library_id = ? AND cp.status = 'AVAILABLE') AS branch_avail,
                       COALESCE((SELECT cp.`condition` FROM copies cp WHERE cp.book_id = b.id AND cp.library_id = ? LIMIT 1),
                                (SELECT cp.`condition` FROM copies cp WHERE cp.book_id = b.id LIMIT 1),
                                'Quầy Tư Vấn Trung Tâm') AS primary_shelf
                FROM books b
                JOIN categories c ON b.category_id = c.id
                JOIN languages l ON b.language_id = l.id
                JOIN publishers p ON b.publisher_id = p.id
                ORDER BY b.id
                """;

        List<BookCardView> rawBooks = jdbc.query(sql, (rs, i) -> {
            int id = rs.getInt("id");
            String rawDesc = rs.getString("description");
            return new BookCardView(
                    id,
                    rs.getString("title"),
                    rs.getString("isbn"),
                    rs.getString("authors"),
                    rs.getInt("category_id"),
                    rs.getString("category_name"),
                    rs.getString("language_name"),
                    rs.getString("publisher_name"),
                    rs.getInt("publication_year"),
                    rs.getInt("pages"),
                    stripCoverMarker(rawDesc),
                    rs.getBigDecimal("price"),
                    rs.getDouble("avg_rating"),
                    rs.getInt("review_count"),
                    rs.getInt("total_avail"),
                    rs.getInt("branch_avail"),
                    rs.getString("primary_shelf"),
                    extractCoverUrl(rawDesc),
                    bookTagNames.getOrDefault(id, List.of()),
                    0,
                    List.of()
            );
        }, activeBranch, activeBranch);

        String q = criteria.query() != null ? criteria.query().trim() : "";
        String nq = normalize(q);
        String[] tokens = nq.isEmpty() ? new String[0] : Arrays.stream(nq.split("\\s+")).filter(s -> !s.isEmpty()).toArray(String[]::new);
        List<Integer> selectedTags = criteria.tagIds() != null ? criteria.tagIds() : List.of();
        String lenPref = criteria.lengthPref() != null ? criteria.lengthPref() : "ANY";
        boolean inStockOnly = Boolean.TRUE.equals(criteria.inStockOnly());

        boolean hasActiveFilter = tokens.length > 0
                || (criteria.categoryId() != null && criteria.categoryId() > 0)
                || !selectedTags.isEmpty()
                || (!"ANY".equalsIgnoreCase(lenPref) && !lenPref.isBlank())
                || memberName != null;

        List<BookCardView> scored = new ArrayList<>();
        List<BookCardView> partialFallback = new ArrayList<>();
        for (BookCardView book : rawBooks) {
            // Hard filter: stock only
            if (inStockOnly && book.availableCopies() <= 0) {
                continue;
            }

            // Hard filter: explicit category if chosen
            if (criteria.categoryId() != null && criteria.categoryId() > 0 && book.categoryId() != criteria.categoryId()) {
                continue;
            }

            int score = 50;
            List<String> reasons = new ArrayList<>();
            boolean isPartialOnly = false;

            // Multi-token, accent-insensitive search matching (Title -> Author/Tag/Category/ISBN -> Description)
            if (tokens.length > 0) {
                String nTitle = normalize(book.title());
                String nAuthors = normalize(book.authors());
                String nCat = normalize(book.categoryName());
                String nTags = normalize(String.join(" ", book.tags()));
                String nDesc = normalize(book.description());
                String nIsbn = book.isbn().toLowerCase(Locale.ROOT);
                String haystack = nTitle + " " + nAuthors + " " + nCat + " " + nTags + " " + nIsbn + " " + nDesc;

                int matchedTokens = 0;
                int titleTokenHits = 0;
                for (String tok : tokens) {
                    if (haystack.contains(tok)) {
                        matchedTokens++;
                        if (nTitle.contains(tok)) titleTokenHits++;
                    }
                }

                if (matchedTokens == 0) {
                    continue;
                }

                if (matchedTokens < tokens.length) {
                    isPartialOnly = true;
                    score += matchedTokens * 8;
                    reasons.add("Khớp một phần từ khóa tìm kiếm");
                } else {
                    if (nTitle.contains(nq) || nIsbn.equals(nq)) {
                        score += 32;
                        reasons.add("Khớp trực tiếp tên sách / mã ISBN");
                    } else if (titleTokenHits == tokens.length) {
                        score += 26;
                        reasons.add("Khớp đầy đủ tên sách");
                    } else if (nAuthors.contains(nq) || nTags.contains(nq) || nCat.contains(nq)) {
                        score += 20;
                        reasons.add("Khớp tác giả / chủ đề bạn tìm");
                    } else {
                        score += 14;
                        reasons.add("Khớp nội dung từ khóa \"" + q + "\"");
                    }
                }
            }

            if (criteria.categoryId() != null && criteria.categoryId() > 0 && book.categoryId() == criteria.categoryId()) {
                score += 18;
                reasons.add("Đúng thể loại " + book.categoryName());
            }

            // Tag matching
            List<Integer> bTagIds = bookTagIds.getOrDefault(book.id(), List.of());
            if (!selectedTags.isEmpty()) {
                List<String> matchedTagNames = new ArrayList<>();
                for (int idx = 0; idx < bTagIds.size(); idx++) {
                    if (selectedTags.contains(bTagIds.get(idx))) {
                        matchedTagNames.add(book.tags().get(idx));
                    }
                }
                if (matchedTagNames.isEmpty() && tokens.length == 0) {
                    continue;
                }
                score += matchedTagNames.size() * 14;
                if (!matchedTagNames.isEmpty()) {
                    reasons.add("Khớp nhu cầu: " + String.join(", ", matchedTagNames));
                }
            }

            // Page length preference
            if ("SHORT".equalsIgnoreCase(lenPref)) {
                if (book.pages() <= 260) {
                    score += 12;
                    reasons.add("Sách gọn nhẹ (" + book.pages() + " trang), dễ đọc xong cuối tuần");
                } else if (book.pages() > 380) {
                    score -= 12;
                }
            } else if ("MEDIUM".equalsIgnoreCase(lenPref)) {
                if (book.pages() > 260 && book.pages() <= 420) {
                    score += 12;
                    reasons.add("Độ dài vừa phải (" + book.pages() + " trang)");
                }
            } else if ("LONG".equalsIgnoreCase(lenPref)) {
                if (book.pages() > 420) {
                    score += 12;
                    reasons.add("Nội dung dày dặn, chuyên sâu (" + book.pages() + " trang)");
                }
            }

            // Personalized CRM member boost
            if (memberName != null) {
                if (memberReadBookIds.contains(book.id())) {
                    score -= 25;
                    reasons.add("Lưu ý: Bạn đã từng đọc cuốn này trong lịch sử CRM");
                } else {
                    if (memberFavCategories.contains(book.categoryId())) {
                        score += 15;
                        reasons.add("Hợp gu " + book.categoryName() + " của " + memberName);
                    }
                    long overlap = bTagIds.stream().filter(memberFavTags::contains).count();
                    if (overlap > 0) {
                        score += (int) (overlap * 6);
                        reasons.add("Đồng điệu với phong cách sách bạn từng yêu thích");
                    }
                }
            }

            // Community rating & store availability bonus
            if (book.avgRating() >= 4.8) {
                score += 8;
                reasons.add("Độc giả đánh giá xuất sắc (" + book.avgRating() + "★)");
            }
            if (book.availableCopies() > 0) {
                score += 6;
                reasons.add("Sẵn trên kệ: " + book.primaryShelf());
            } else {
                score -= 8;
                reasons.add("Hiện đang tạm hết trên kệ");
            }

            int clampedScore = hasActiveFilter ? Math.max(45, Math.min(99, score)) : Math.min(96, score + 20);
            if (reasons.isEmpty()) {
                reasons.add("Sách nổi bật tại " + book.primaryShelf());
            }

            BookCardView card = new BookCardView(
                    book.id(), book.title(), book.isbn(), book.authors(),
                    book.categoryId(), book.categoryName(), book.languageName(), book.publisherName(),
                    book.publicationYear(), book.pages(), book.description(), book.price(),
                    book.avgRating(), book.reviewCount(), book.availableCopies(), book.branchAvailableCopies(),
                    book.primaryShelf(), book.coverUrl(), book.tags(), clampedScore, reasons
            );
            if (isPartialOnly) {
                partialFallback.add(card);
            } else {
                scored.add(card);
            }
        }

        if (scored.isEmpty() && !partialFallback.isEmpty()) {
            scored = partialFallback;
        }

        scored.sort(Comparator.comparingInt(BookCardView::matchScore).reversed()
                .thenComparing(Comparator.comparingDouble(BookCardView::avgRating).reversed()));
        return scored;
    }

    public QuizResultView recommendFromQuiz(QuizAnswers ans) {
        String purpose = ans.purpose() != null ? ans.purpose().trim().toUpperCase(Locale.ROOT) : "STORY";
        String mood = ans.mood() != null ? ans.mood().trim().toUpperCase(Locale.ROOT) : "CALM";
        String length = ans.length() != null ? ans.length().trim().toUpperCase(Locale.ROOT) : "ANY";
        String lang = ans.lang() != null ? ans.lang().trim().toUpperCase(Locale.ROOT) : "ANY";
        String budget = ans.budget() != null ? ans.budget().trim().toUpperCase(Locale.ROOT) : "ANY";
        boolean inStockOnly = Boolean.TRUE.equals(ans.inStockOnly());

        String personaTitle = switch (purpose) {
            case "HEALING" -> "Người Tìm Kiếm Bình Yên";
            case "CAREER" -> "Nhà Kiến Tạo Thực Chiến";
            case "KNOWLEDGE" -> "Người Khám Phá Tri Thức";
            case "GIFT" -> "Người Trao Gửi Tinh Tế";
            default -> "Tâm Hồn Đồng Điệu Văn Chương";
        };
        String personaDesc = switch (purpose) {
            case "HEALING" -> "Bạn trân trọng những trang viết giúp tâm trí lắng lại, thấu hiểu cảm xúc và nạp lại năng lượng dịu dàng.";
            case "CAREER" -> "Bạn thích những cuốn sách rõ ràng, thực tế, có tư duy sắc bén để áp dụng ngay vào công việc và tài chính.";
            case "KNOWLEDGE" -> "Bạn bị cuốn hút bởi góc nhìn mới mẻ về thế giới, lịch sử, khoa học và cách con người tư duy.";
            case "GIFT" -> "Bạn tìm những ấn phẩm đẹp về thẩm mỹ, giàu ý nghĩa để lưu giữ hoặc làm món quà tinh tế.";
            default -> "Bạn yêu những câu chuyện giàu cảm xúc, nhân vật có chiều sâu và dư âm lắng đọng sau khi gấp sách lại.";
        };

        List<String> summaryChips = new ArrayList<>();
        summaryChips.add(switch (purpose) {
            case "HEALING" -> "Mục tiêu: Chữa lành & Tâm lý";
            case "CAREER" -> "Mục tiêu: Sự nghiệp & Tài chính";
            case "KNOWLEDGE" -> "Mục tiêu: Tri thức & Khoa học";
            case "GIFT" -> "Mục tiêu: Quà tặng & Nghệ thuật";
            default -> "Mục tiêu: Thư giãn & Văn học";
        });
        summaryChips.add(switch (mood) {
            case "INSPIRED" -> "Cảm xúc: Truyền cảm hứng";
            case "DEEP" -> "Cảm xúc: Suy ngẫm chuyên sâu";
            case "AESTHETIC" -> "Cảm xúc: Thẩm mỹ & Văn hóa";
            default -> "Cảm xúc: Nhẹ nhàng, bình yên";
        });
        summaryChips.add(switch (length) {
            case "SHORT" -> "Độ dài: Gọn nhẹ (≤ 260 trang)";
            case "MEDIUM" -> "Độ dài: Vừa phải (260–420 trang)";
            case "LONG" -> "Độ dài: Dày dặn (> 420 trang)";
            default -> "Độ dài: Linh hoạt";
        });
        summaryChips.add(switch (lang) {
            case "VI" -> "Ngôn ngữ: Tiếng Việt";
            case "EN" -> "Ngôn ngữ: Tiếng Anh";
            default -> "Ngôn ngữ: Việt & Anh";
        });
        if ("UNDER_180".equals(budget)) summaryChips.add("Ngân sách: ≤ 180.000 đ");
        else if ("UNDER_350".equals(budget)) summaryChips.add("Ngân sách: ≤ 350.000 đ");

        CustomerSummaryView memberInfo = null;
        Set<Integer> memberReadIds = new HashSet<>();
        Set<Integer> memberFavCats = new HashSet<>();
        Set<String> memberFavTagNames = new HashSet<>();
        if (ans.memberLookup() != null && !ans.memberLookup().isBlank()) {
            Optional<CustomerSummaryView> mOpt = findMemberByLookup(ans.memberLookup().trim());
            if (mOpt.isPresent()) {
                memberInfo = mOpt.get();
                memberReadIds.addAll(getReadBookIdsForMember(memberInfo.membershipId()));
                memberFavCats.addAll(getFavoriteCategoryIdsForMember(memberInfo.membershipId()));
                memberFavTagNames.addAll(jdbc.queryForList("""
                        SELECT DISTINCT LOWER(t.name)
                        FROM loans ln
                        JOIN copies cp ON ln.copy_id = cp.id
                        JOIN book_tag_mappings m ON cp.book_id = m.book_id
                        JOIN book_tags t ON m.tag_id = t.id
                        WHERE ln.membership_id = ?
                        """, String.class, memberInfo.membershipId()));
                recordAudit(memberInfo.userId(), "Hoàn thành Quiz chọn sách (" + memberInfo.cardNumber() + ") — Gu: " + personaTitle);
            }
        }

        List<String> purposeKeys = switch (purpose) {
            case "HEALING" -> List.of("tam ly", "chua lanh", "healing", "psychology", "mindfulness", "self-care", "meditation", "spirit", "philosophy", "triet");
            case "CAREER" -> List.of("kinh doanh", "tai chinh", "ky nang", "thuc chien", "thoi quen", "finance", "business", "economics", "management", "leadership", "self-help", "productivity", "marketing", "work", "money");
            case "KNOWLEDGE" -> List.of("khoa hoc", "lich su", "tu duy", "history", "science", "philosophy", "math", "politics", "biography", "culture", "sociology", "anthropology", "nature");
            case "GIFT" -> List.of("qua tang", "art", "artbook", "design", "thieu nhi", "tuoi tho", "illustration", "fashion", "photography", "poetry", "classic", "architecture", "craft");
            default -> List.of("van hoc", "tieu thuyet", "cam dong", "hoai niem", "fiction", "romance", "novel", "literature", "drama", "mystery", "thriller", "classic", "folk", "story", "tales");
        };

        List<String> moodKeys = switch (mood) {
            case "INSPIRED" -> List.of("truyen cam hung", "thuc chien", "bestseller", "habit", "biography", "success", "business", "motivation", "adventure");
            case "DEEP" -> List.of("tu duy sau sac", "philosophy", "history", "psychology", "classic", "science", "politics", "economics");
            case "AESTHETIC" -> List.of("art", "design", "vietnam", "culture", "fashion", "photography", "architecture", "illustration", "music", "cinema", "folk");
            default -> List.of("chua lanh", "tuoi tho", "cam dong", "gentle", "calm", "nature", "comfort", "romance", "folk", "memoir", "poetry");
        };

        List<BookCardView> baseBooks = findAndRecommendBooks(
                new FinderCriteria(null, 1, null, List.of(), "ANY", false, null));

        record ScoredItem(int rawScore, BookCardView card) {}
        List<ScoredItem> strictLang = new ArrayList<>();
        List<ScoredItem> allScored = new ArrayList<>();

        for (BookCardView b : baseBooks) {
            if (inStockOnly && b.availableCopies() <= 0) {
                continue;
            }

            String nLang = normalize(b.languageName());
            boolean langMatch = "ANY".equals(lang)
                    || ("VI".equals(lang) && nLang.contains("viet"))
                    || ("EN".equals(lang) && nLang.contains("anh"));

            int score = 48;
            List<String> reasons = new ArrayList<>();

            String nCatTags = normalize(b.categoryName() + " " + String.join(" ", b.tags()));
            String nTitleDesc = normalize(b.title() + " " + b.description());

            int pCatHits = countMatches(nCatTags, purposeKeys);
            int pDescHits = countMatches(nTitleDesc, purposeKeys);
            if (pCatHits > 0) {
                score += 26;
                reasons.add("Đúng chủ đề bạn chọn (" + b.categoryName() + ")");
            } else if (pDescHits > 0) {
                score += 14;
                reasons.add("Nội dung phù hợp mục tiêu đọc của bạn");
            }

            int mHits = countMatches(nCatTags + " " + nTitleDesc, moodKeys);
            if (mHits > 0) {
                score += Math.min(18, 10 + mHits * 4);
                reasons.add("Hợp tâm trạng & cảm xúc hiện tại");
            }

            if ("SHORT".equals(length)) {
                if (b.pages() <= 260) {
                    score += 14;
                    reasons.add("Sách gọn nhẹ (" + b.pages() + " trang), đọc nhanh");
                } else if (b.pages() > 380) {
                    score -= 10;
                }
            } else if ("MEDIUM".equals(length)) {
                if (b.pages() > 260 && b.pages() <= 420) {
                    score += 14;
                    reasons.add("Độ dày vừa phải (" + b.pages() + " trang)");
                }
            } else if ("LONG".equals(length)) {
                if (b.pages() > 420) {
                    score += 14;
                    reasons.add("Ấn phẩm dày dặn, chuyên sâu (" + b.pages() + " trang)");
                } else if (b.pages() < 240) {
                    score -= 10;
                }
            }

            long priceVnd = b.price().longValue();
            if ("UNDER_180".equals(budget)) {
                if (priceVnd <= 180_000) {
                    score += 12;
                    reasons.add("Vừa ngân sách tiết kiệm (≤ 180k)");
                } else if (priceVnd > 220_000) {
                    score -= 22;
                }
            } else if ("UNDER_350".equals(budget)) {
                if (priceVnd <= 350_000) {
                    score += 10;
                    reasons.add("Phù hợp mức ngân sách (≤ 350k)");
                } else if (priceVnd > 400_000) {
                    score -= 18;
                }
            }

            if (memberInfo != null) {
                if (memberReadIds.contains(b.id())) {
                    score -= 30;
                    reasons.add("Lưu ý: Bạn đã đọc cuốn này trước đây");
                } else {
                    if (memberFavCats.contains(b.categoryId())) {
                        score += 14;
                        reasons.add("Hợp gu " + b.categoryName() + " của " + memberInfo.fullName());
                    }
                    boolean tagOverlap = b.tags().stream().anyMatch(t -> memberFavTagNames.contains(t.toLowerCase(Locale.ROOT)));
                    if (tagOverlap) {
                        score += 8;
                    }
                }
            }

            if (b.avgRating() >= 4.7) {
                score += 6;
            }
            if (b.availableCopies() > 0) {
                score += 6;
                if (reasons.size() < 3) {
                    reasons.add("Sẵn kệ: " + b.primaryShelf());
                }
            } else {
                score -= 10;
            }

            int displayScore = Math.max(55, Math.min(99, score));
            if (reasons.isEmpty()) {
                reasons.add("Đề xuất nổi bật tại " + b.primaryShelf());
            }
            List<String> topReasons = reasons.size() > 3 ? reasons.subList(0, 3) : reasons;

            BookCardView card = new BookCardView(
                    b.id(), b.title(), b.isbn(), b.authors(),
                    b.categoryId(), b.categoryName(), b.languageName(), b.publisherName(),
                    b.publicationYear(), b.pages(), b.description(), b.price(),
                    b.avgRating(), b.reviewCount(), b.availableCopies(), b.branchAvailableCopies(),
                    b.primaryShelf(), b.coverUrl(), b.tags(), displayScore, topReasons
            );

            ScoredItem item = new ScoredItem(score, card);
            if (langMatch) {
                strictLang.add(item);
            }
            allScored.add(item);
        }

        List<ScoredItem> pool = !strictLang.isEmpty() ? strictLang : allScored;
        pool.sort(Comparator.comparingInt(ScoredItem::rawScore).reversed()
                .thenComparing(s -> s.card().avgRating(), Comparator.reverseOrder()));

        List<BookCardView> ordered = pool.stream().map(ScoredItem::card).toList();
        BookCardView topPick = ordered.isEmpty() ? null : ordered.get(0);
        List<BookCardView> morePicks = ordered.size() <= 1
                ? List.of()
                : ordered.subList(1, Math.min(9, ordered.size()));

        return new QuizResultView(personaTitle, personaDesc, summaryChips, memberInfo, topPick, morePicks);
    }

    private int countMatches(String haystack, List<String> keywords) {
        int count = 0;
        for (String k : keywords) {
            if (haystack.contains(k)) count++;
        }
        return count;
    }

    public Optional<Integer> findBookIdByCode(String code) {
        if (code == null || code.isBlank()) return Optional.empty();
        String trimmed = code.trim();
        // Check ISBN first
        List<Integer> byIsbn = jdbc.queryForList("SELECT id FROM books WHERE isbn = ?", Integer.class, trimmed);
        if (!byIsbn.isEmpty()) return Optional.of(byIsbn.get(0));

        // Check copy barcode
        List<Integer> byBarcode = jdbc.queryForList("SELECT book_id FROM copies WHERE UPPER(barcode) = UPPER(?)", Integer.class, trimmed);
        if (!byBarcode.isEmpty()) return Optional.of(byBarcode.get(0));

        return Optional.empty();
    }

    public Optional<BookDetailView> getBookDetail(int bookId, Integer branchId) {
        int activeBranch = (branchId != null && branchId > 0) ? branchId : 1;
        List<BookCardView> all = findAndRecommendBooks(new FinderCriteria(null, activeBranch, null, List.of(), "ANY", false, null));
        Optional<BookCardView> targetOpt = all.stream().filter(b -> b.id() == bookId).findFirst();
        if (targetOpt.isEmpty()) return Optional.empty();

        BookCardView target = targetOpt.get();

        List<CopyStockView> stocks = jdbc.query("""
                SELECT cp.id AS copy_id, cp.library_id, l.name AS library_name, cp.barcode, cp.`condition` AS shelf_info, cp.status
                FROM copies cp
                JOIN libraries l ON cp.library_id = l.id
                WHERE cp.book_id = ?
                ORDER BY cp.library_id, cp.id
                """, (rs, i) -> new CopyStockView(
                rs.getInt("copy_id"),
                rs.getInt("library_id"),
                rs.getString("library_name"),
                rs.getString("barcode"),
                rs.getString("shelf_info"),
                rs.getString("status")
        ), bookId);

        List<ReviewView> reviews = jdbc.query("""
                SELECT r.id, CONCAT(u.last_name, ' ', u.first_name) AS reviewer_name, r.rating, r.comment, r.review_date
                FROM reviews r
                JOIN users u ON r.user_id = u.id
                WHERE r.book_id = ?
                ORDER BY r.review_date DESC
                """, (rs, i) -> new ReviewView(
                rs.getInt("id"),
                rs.getString("reviewer_name"),
                rs.getInt("rating"),
                rs.getString("comment"),
                rs.getTimestamp("review_date").toLocalDateTime()
        ), bookId);

        // Similar / Alternative books (same category or overlapping tags, prioritizing in-stock at active branch!)
        Set<String> targetTags = new HashSet<>(target.tags());
        List<BookCardView> similar = all.stream()
                .filter(b -> b.id() != bookId)
                .sorted((a, b) -> {
                    int scoreA = (a.categoryId() == target.categoryId() ? 20 : 0)
                            + (int) (a.tags().stream().filter(targetTags::contains).count() * 10)
                            + (a.branchAvailableCopies() > 0 ? 8 : 0);
                    int scoreB = (b.categoryId() == target.categoryId() ? 20 : 0)
                            + (int) (b.tags().stream().filter(targetTags::contains).count() * 10)
                            + (b.branchAvailableCopies() > 0 ? 8 : 0);
                    return Integer.compare(scoreB, scoreA);
                })
                .limit(4)
                .toList();

        return Optional.of(new BookDetailView(target, stocks, reviews, similar));
    }

    public List<BookCardView> getBooksForComparison(List<Integer> ids, Integer branchId) {
        if (ids == null || ids.isEmpty()) return List.of();
        Set<Integer> idSet = new LinkedHashSet<>(ids);
        return findAndRecommendBooks(new FinderCriteria(null, branchId, null, List.of(), "ANY", false, null))
                .stream()
                .filter(b -> idSet.contains(b.id()))
                .limit(4)
                .toList();
    }

    // =========================================================================
    // 3. CUSTOMER INTERACTIONS (RESERVE / WISHLIST, QUICK ONBOARDING, REVIEW)
    // =========================================================================

    public Optional<CustomerSummaryView> findMemberByLookup(String lookup) {
        if (lookup == null || lookup.isBlank()) return Optional.empty();
        String term = lookup.trim();
        String sql = """
                SELECT u.id AS user_id, m.id AS membership_id, m.card_number,
                       CONCAT(u.last_name, ' ', u.first_name) AS full_name,
                       u.email, u.phone, a.city, l.name AS home_branch,
                       m.status AS membership_status, m.expiration_date,
                       (SELECT COUNT(*) FROM loans ln WHERE ln.membership_id = m.id) AS books_read,
                       (SELECT COUNT(*) FROM reservations rv WHERE rv.membership_id = m.id AND rv.status IN ('HOLD_AT_COUNTER', 'WISHLIST')) AS active_res,
                       COALESCE((SELECT c.name FROM loans ln
                                 JOIN copies cp ON ln.copy_id = cp.id
                                 JOIN books b ON cp.book_id = b.id
                                 JOIN categories c ON b.category_id = c.id
                                 WHERE ln.membership_id = m.id
                                 GROUP BY c.id, c.name ORDER BY COUNT(*) DESC LIMIT 1), 'Chưa có lịch sử') AS top_category
                FROM memberships m
                JOIN users u ON m.user_id = u.id
                JOIN addresses a ON u.address_id = a.id
                JOIN libraries l ON m.library_id = l.id
                WHERE UPPER(m.card_number) = UPPER(?) OR u.phone = ? OR LOWER(u.email) = LOWER(?)
                LIMIT 1
                """;
        List<CustomerSummaryView> list = jdbc.query(sql, (rs, i) -> new CustomerSummaryView(
                rs.getInt("user_id"),
                rs.getInt("membership_id"),
                rs.getString("card_number"),
                rs.getString("full_name"),
                rs.getString("email"),
                rs.getString("phone"),
                rs.getString("city"),
                rs.getString("home_branch"),
                rs.getString("membership_status"),
                rs.getDate("expiration_date").toLocalDate(),
                rs.getInt("books_read"),
                rs.getInt("active_res"),
                rs.getString("top_category")
        ), term, term, term);
        return list.stream().findFirst();
    }

    @Transactional
    public CustomerSummaryView registerNewCustomer(String firstName, String lastName, String phone, String email, String street, String city, int branchId) {
        int addrId = nextId("addresses");
        jdbc.update("INSERT INTO addresses (id, street, city, state, postal_code, country) VALUES (?, ?, ?, ?, '700000', 'Việt Nam')",
                addrId,
                (street == null || street.isBlank()) ? "Khách đăng ký nhanh tại quầy" : street.trim(),
                (city == null || city.isBlank()) ? "TP. Hồ Chí Minh" : city.trim(),
                "VN");

        int userId = nextId("users");
        String safeEmail = (email == null || email.isBlank()) ? ("member" + userId + "@bookcrm.vn") : email.trim();
        jdbc.update("INSERT INTO users (id, first_name, last_name, email, phone, password_hash, role_id, address_id) VALUES (?, ?, ?, ?, ?, 'quick_signup', 1, ?)",
                userId, firstName.trim(), lastName.trim(), safeEmail, phone.trim(), addrId);

        int memId = nextId("memberships");
        String cardNo = String.format("MBR-%04d", 1000 + memId);
        LocalDate today = LocalDate.now();
        jdbc.update("INSERT INTO memberships (id, user_id, library_id, card_number, registration_date, expiration_date, status) VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE')",
                memId, userId, branchId > 0 ? branchId : 1, cardNo, today, today.plusYears(2));

        recordAudit(userId, "Đăng ký thẻ độc giả CRM mới: " + cardNo + " (" + lastName + " " + firstName + ")");
        return findMemberByLookup(cardNo).orElseThrow();
    }

    @Transactional
    public String createBookReservation(int bookId, String memberLookup, String type, String quickName, String quickPhone, Integer branchId) {
        Optional<CustomerSummaryView> memberOpt = findMemberByLookup(memberLookup);
        if (memberOpt.isEmpty() && quickPhone != null && !quickPhone.isBlank()) {
            memberOpt = findMemberByLookup(quickPhone);
            if (memberOpt.isEmpty()) {
                String full = (quickName == null || quickName.isBlank()) ? "Khách Hiệu Sách" : quickName.trim();
                String lastName = full.contains(" ") ? full.substring(0, full.indexOf(' ')) : "Độc Giả";
                String firstName = full.contains(" ") ? full.substring(full.indexOf(' ') + 1) : full;
                CustomerSummaryView created = registerNewCustomer(firstName, lastName, quickPhone.trim(), null, null, null, branchId != null ? branchId : 1);
                memberOpt = Optional.of(created);
            }
        }

        if (memberOpt.isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy mã thẻ/SĐT thành viên. Bạn có thể nhập Tên + SĐT để tạo thẻ nhanh ngay lập tức!");
        }

        CustomerSummaryView member = memberOpt.get();
        String status = "WISHLIST".equalsIgnoreCase(type) ? "WISHLIST" : "HOLD_AT_COUNTER";
        int resId = nextId("reservations");
        LocalDateTime now = LocalDateTime.now();
        jdbc.update("INSERT INTO reservations (id, book_id, membership_id, reservation_date, expiration_date, status) VALUES (?, ?, ?, ?, ?, ?)",
                resId, bookId, member.membershipId(), Timestamp.valueOf(now), Timestamp.valueOf(now.plusDays(2)), status);

        String bookTitle = jdbc.queryForObject("SELECT title FROM books WHERE id = ?", String.class, bookId);
        String actionLabel = "WISHLIST".equals(status)
                ? "Lưu sách \"" + bookTitle + "\" vào Wishlist của " + member.fullName() + " (" + member.cardNumber() + ")"
                : "Đặt giữ sách tại quầy: \"" + bookTitle + "\" cho " + member.fullName() + " (" + member.cardNumber() + ")";
        recordAudit(member.userId(), actionLabel);

        return member.cardNumber();
    }

    @Transactional
    public void addReview(int bookId, String memberLookup, int rating, String comment) {
        CustomerSummaryView member = findMemberByLookup(memberLookup)
                .orElseThrow(() -> new IllegalArgumentException("Vui lòng nhập đúng Mã thẻ (VD: MBR-1001) hoặc SĐT thành viên để gửi đánh giá."));
        int revId = nextId("reviews");
        int clampedRating = Math.max(1, Math.min(5, rating));
        jdbc.update("INSERT INTO reviews (id, book_id, user_id, rating, comment, review_date) VALUES (?, ?, ?, ?, ?, ?)",
                revId, bookId, member.userId(), clampedRating, comment.trim(), Timestamp.valueOf(LocalDateTime.now()));
        recordAudit(member.userId(), "Đánh giá " + clampedRating + "★ cho sách ID #" + bookId);
    }

    // =========================================================================
    // 4. STAFF CRM PORTAL & READER 360° ANALYTICS
    // =========================================================================

    public DashboardStats getDashboardStats() {
        int totalCustomers = Optional.ofNullable(jdbc.queryForObject("SELECT COUNT(*) FROM memberships", Integer.class)).orElse(0);
        int totalBooks = Optional.ofNullable(jdbc.queryForObject("SELECT COUNT(*) FROM books", Integer.class)).orElse(0);
        int availableCopies = Optional.ofNullable(jdbc.queryForObject("SELECT COUNT(*) FROM copies WHERE status = 'AVAILABLE'", Integer.class)).orElse(0);
        int pendingRes = Optional.ofNullable(jdbc.queryForObject("SELECT COUNT(*) FROM reservations WHERE status IN ('HOLD_AT_COUNTER', 'WISHLIST')", Integer.class)).orElse(0);
        int sentNotifs = Optional.ofNullable(jdbc.queryForObject("SELECT COUNT(*) FROM notifications", Integer.class)).orElse(0);
        int upcomingEvents = Optional.ofNullable(jdbc.queryForObject("SELECT COUNT(*) FROM events", Integer.class)).orElse(0);

        return new DashboardStats(
                totalCustomers,
                totalBooks,
                availableCopies,
                pendingRes,
                sentNotifs,
                upcomingEvents,
                getAllCategories(),
                getAllTags(),
                getAllReservations(null).stream().limit(6).toList(),
                getRecentAuditLogs(6)
        );
    }

    public List<CustomerSummaryView> searchCustomers(String query) {
        String q = (query == null || query.isBlank()) ? "%" : "%" + query.trim() + "%";
        String sql = """
                SELECT u.id AS user_id, m.id AS membership_id, m.card_number,
                       CONCAT(u.last_name, ' ', u.first_name) AS full_name,
                       u.email, u.phone, a.city, l.name AS home_branch,
                       m.status AS membership_status, m.expiration_date,
                       (SELECT COUNT(*) FROM loans ln WHERE ln.membership_id = m.id) AS books_read,
                       (SELECT COUNT(*) FROM reservations rv WHERE rv.membership_id = m.id AND rv.status IN ('HOLD_AT_COUNTER', 'WISHLIST')) AS active_res,
                       COALESCE((SELECT c.name FROM loans ln
                                 JOIN copies cp ON ln.copy_id = cp.id
                                 JOIN books b ON cp.book_id = b.id
                                 JOIN categories c ON b.category_id = c.id
                                 WHERE ln.membership_id = m.id
                                 GROUP BY c.id, c.name ORDER BY COUNT(*) DESC LIMIT 1), 'Độc giả mới') AS top_category
                FROM memberships m
                JOIN users u ON m.user_id = u.id
                JOIN addresses a ON u.address_id = a.id
                JOIN libraries l ON m.library_id = l.id
                WHERE CONCAT(u.last_name, ' ', u.first_name) LIKE ?
                   OR u.phone LIKE ?
                   OR u.email LIKE ?
                   OR m.card_number LIKE ?
                ORDER BY m.id DESC
                """;
        return jdbc.query(sql, (rs, i) -> new CustomerSummaryView(
                rs.getInt("user_id"),
                rs.getInt("membership_id"),
                rs.getString("card_number"),
                rs.getString("full_name"),
                rs.getString("email"),
                rs.getString("phone"),
                rs.getString("city"),
                rs.getString("home_branch"),
                rs.getString("membership_status"),
                rs.getDate("expiration_date").toLocalDate(),
                rs.getInt("books_read"),
                rs.getInt("active_res"),
                rs.getString("top_category")
        ), q, q, q, q);
    }

    public Optional<Customer360View> getCustomer360(int membershipId) {
        List<CustomerSummaryView> matches = jdbc.query("""
                SELECT u.id AS user_id, m.id AS membership_id, m.card_number,
                       CONCAT(u.last_name, ' ', u.first_name) AS full_name,
                       u.email, u.phone, a.city, l.name AS home_branch,
                       m.status AS membership_status, m.expiration_date,
                       (SELECT COUNT(*) FROM loans ln WHERE ln.membership_id = m.id) AS books_read,
                       (SELECT COUNT(*) FROM reservations rv WHERE rv.membership_id = m.id AND rv.status IN ('HOLD_AT_COUNTER', 'WISHLIST')) AS active_res,
                       COALESCE((SELECT c.name FROM loans ln
                                 JOIN copies cp ON ln.copy_id = cp.id
                                 JOIN books b ON cp.book_id = b.id
                                 JOIN categories c ON b.category_id = c.id
                                 WHERE ln.membership_id = m.id
                                 GROUP BY c.id, c.name ORDER BY COUNT(*) DESC LIMIT 1), 'Độc giả mới') AS top_category
                FROM memberships m
                JOIN users u ON m.user_id = u.id
                JOIN addresses a ON u.address_id = a.id
                JOIN libraries l ON m.library_id = l.id
                WHERE m.id = ?
                """, (rs, i) -> new CustomerSummaryView(
                rs.getInt("user_id"),
                rs.getInt("membership_id"),
                rs.getString("card_number"),
                rs.getString("full_name"),
                rs.getString("email"),
                rs.getString("phone"),
                rs.getString("city"),
                rs.getString("home_branch"),
                rs.getString("membership_status"),
                rs.getDate("expiration_date").toLocalDate(),
                rs.getInt("books_read"),
                rs.getInt("active_res"),
                rs.getString("top_category")
        ), membershipId);

        if (matches.isEmpty()) return Optional.empty();
        CustomerSummaryView profile = matches.get(0);

        // Favorite categories
        List<String> favCategories = jdbc.queryForList("""
                SELECT c.name
                FROM loans ln
                JOIN copies cp ON ln.copy_id = cp.id
                JOIN books b ON cp.book_id = b.id
                JOIN categories c ON b.category_id = c.id
                WHERE ln.membership_id = ?
                GROUP BY c.id, c.name
                ORDER BY COUNT(*) DESC
                LIMIT 3
                """, String.class, membershipId);

        // Favorite tags
        List<String> favTags = jdbc.queryForList("""
                SELECT t.name
                FROM loans ln
                JOIN copies cp ON ln.copy_id = cp.id
                JOIN book_tag_mappings m ON cp.book_id = m.book_id
                JOIN book_tags t ON m.tag_id = t.id
                WHERE ln.membership_id = ?
                GROUP BY t.id, t.name
                ORDER BY COUNT(*) DESC
                LIMIT 5
                """, String.class, membershipId);

        Integer avgPages = jdbc.queryForObject("""
                SELECT COALESCE(ROUND(AVG(b.pages)), 300)
                FROM loans ln
                JOIN copies cp ON ln.copy_id = cp.id
                JOIN books b ON cp.book_id = b.id
                WHERE ln.membership_id = ?
                """, Integer.class, membershipId);

        List<LoanHistoryView> history = jdbc.query("""
                SELECT ln.id AS loan_id, b.id AS book_id, b.title AS book_title, c.name AS category_name,
                       l.name AS branch_name, ln.loan_date, ln.return_date
                FROM loans ln
                JOIN copies cp ON ln.copy_id = cp.id
                JOIN books b ON cp.book_id = b.id
                JOIN categories c ON b.category_id = c.id
                JOIN libraries l ON cp.library_id = l.id
                WHERE ln.membership_id = ?
                ORDER BY ln.loan_date DESC
                """, (rs, i) -> new LoanHistoryView(
                rs.getInt("loan_id"),
                rs.getInt("book_id"),
                rs.getString("book_title"),
                rs.getString("category_name"),
                rs.getString("branch_name"),
                rs.getTimestamp("loan_date").toLocalDateTime(),
                rs.getTimestamp("return_date") != null ? rs.getTimestamp("return_date").toLocalDateTime() : null
        ), membershipId);

        List<ReservationView> reservations = getAllReservations(membershipId);

        List<ReviewView> customerReviews = jdbc.query("""
                SELECT r.id, b.title AS book_title, r.rating, r.comment, r.review_date
                FROM reviews r
                JOIN books b ON r.book_id = b.id
                WHERE r.user_id = ?
                ORDER BY r.review_date DESC
                """, (rs, i) -> new ReviewView(
                rs.getInt("id"),
                rs.getString("book_title"),
                rs.getInt("rating"),
                rs.getString("comment"),
                rs.getTimestamp("review_date").toLocalDateTime()
        ), profile.userId());

        List<NotificationView> notifications = jdbc.query("""
                SELECT n.id, n.user_id, CONCAT(u.last_name, ' ', u.first_name) AS customer_name,
                       nt.name AS template_name, nt.subject, nt.body, n.sent_date, n.status
                FROM notifications n
                JOIN users u ON n.user_id = u.id
                JOIN notification_templates nt ON n.template_id = nt.id
                WHERE n.user_id = ?
                ORDER BY n.sent_date DESC
                """, (rs, i) -> new NotificationView(
                rs.getInt("id"),
                rs.getInt("user_id"),
                rs.getString("customer_name"),
                rs.getString("template_name"),
                rs.getString("subject"),
                rs.getString("body")
                        .replace("{name}", rs.getString("customer_name"))
                        .replace("{book}", "Sách mới chọn lọc"),
                rs.getTimestamp("sent_date").toLocalDateTime(),
                rs.getString("status")
        ), profile.userId());

        // Personalized unread book recommendations for Staff Consultation
        Set<Integer> readIds = history.stream().map(LoanHistoryView::bookId).collect(Collectors.toSet());
        Integer homeLibId = jdbc.queryForObject("SELECT library_id FROM memberships WHERE id = ?", Integer.class, membershipId);
        List<BookCardView> recs = findAndRecommendBooks(new FinderCriteria(
                null, homeLibId, null, List.of(), "ANY", false, profile.cardNumber()
        )).stream().filter(b -> !readIds.contains(b.id())).limit(4).toList();

        List<AuditLogView> logs = jdbc.query("""
                SELECT al.id, CONCAT(u.last_name, ' ', u.first_name) AS actor_name, al.action, al.action_date, al.ip_address
                FROM audit_logs al
                JOIN users u ON al.user_id = u.id
                WHERE al.user_id = ? OR al.action LIKE ?
                ORDER BY al.action_date DESC
                LIMIT 8
                """, (rs, i) -> new AuditLogView(
                rs.getInt("id"),
                rs.getString("actor_name"),
                rs.getString("action"),
                rs.getTimestamp("action_date").toLocalDateTime(),
                rs.getString("ip_address")
        ), profile.userId(), "%" + profile.cardNumber() + "%");

        return Optional.of(new Customer360View(
                profile,
                favCategories,
                favTags,
                avgPages != null ? avgPages : 300,
                history,
                reservations,
                customerReviews,
                notifications,
                recs,
                logs
        ));
    }

    public List<ReservationView> getAllReservations(Integer membershipIdFilter) {
        String baseSql = """
                SELECT rv.id, rv.book_id, b.title AS book_title, b.isbn,
                       rv.membership_id, CONCAT(u.last_name, ' ', u.first_name) AS customer_name,
                       u.phone AS customer_phone, m.card_number, l.name AS branch_name,
                       COALESCE((SELECT cp.`condition` FROM copies cp WHERE cp.book_id = b.id AND cp.library_id = m.library_id LIMIT 1),
                                (SELECT cp.`condition` FROM copies cp WHERE cp.book_id = b.id LIMIT 1), 'Quầy tư vấn') AS shelf_hint,
                       rv.reservation_date, rv.expiration_date, rv.status
                FROM reservations rv
                JOIN books b ON rv.book_id = b.id
                JOIN memberships m ON rv.membership_id = m.id
                JOIN users u ON m.user_id = u.id
                JOIN libraries l ON m.library_id = l.id
                """;
        if (membershipIdFilter != null) {
            return jdbc.query(baseSql + " WHERE rv.membership_id = ? ORDER BY rv.reservation_date DESC",
                    (rs, i) -> mapReservation(rs), membershipIdFilter);
        }
        return jdbc.query(baseSql + " ORDER BY rv.reservation_date DESC", (rs, i) -> mapReservation(rs));
    }

    private ReservationView mapReservation(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new ReservationView(
                rs.getInt("id"),
                rs.getInt("book_id"),
                rs.getString("book_title"),
                rs.getString("isbn"),
                rs.getInt("membership_id"),
                rs.getString("customer_name"),
                rs.getString("customer_phone"),
                rs.getString("card_number"),
                rs.getString("branch_name"),
                rs.getString("shelf_hint"),
                rs.getTimestamp("reservation_date").toLocalDateTime(),
                rs.getTimestamp("expiration_date").toLocalDateTime(),
                rs.getString("status")
        );
    }

    @Transactional
    public void updateReservationStatus(int reservationId, String newStatus) {
        jdbc.update("UPDATE reservations SET status = ? WHERE id = ?", newStatus, reservationId);
        // Staff user 2 logs the fulfillment
        recordAudit(2, "Cập nhật trạng thái phiếu giữ sách #" + reservationId + " sang " + newStatus);
    }

    @Transactional
    public void addConsultationNote(int membershipId, String note, Integer recommendedBookId) {
        CustomerSummaryView m = getCustomer360(membershipId).orElseThrow().profile();
        String fullAction = "Ghi chú tư vấn cho " + m.fullName() + " (" + m.cardNumber() + "): " + note.trim();
        if (recommendedBookId != null && recommendedBookId > 0) {
            String bookTitle = jdbc.queryForObject("SELECT title FROM books WHERE id = ?", String.class, recommendedBookId);
            fullAction += " | Sách đề xuất: \"" + bookTitle + "\"";
        }
        recordAudit(2, fullAction);
    }

    @Transactional
    public void sendCrmNotification(int membershipId, int templateId) {
        CustomerSummaryView m = getCustomer360(membershipId).orElseThrow().profile();
        int notifId = nextId("notifications");
        jdbc.update("INSERT INTO notifications (id, user_id, template_id, sent_date, status) VALUES (?, ?, ?, ?, 'SENT')",
                notifId, m.userId(), templateId, Timestamp.valueOf(LocalDateTime.now()));
        recordAudit(2, "Gửi thông báo chăm sóc CRM (Template #" + templateId + ") tới " + m.fullName() + " (" + m.cardNumber() + ")");
    }

    public List<Map<String, Object>> getNotificationTemplates() {
        return jdbc.queryForList("SELECT id, name, subject, body FROM notification_templates ORDER BY id");
    }

    public List<EventView> getAllEvents() {
        return jdbc.query("""
                SELECT e.id, e.title, e.description, l.name AS branch_name, e.start_time, e.end_time, e.capacity,
                       (SELECT COUNT(*) FROM event_registrations er WHERE er.event_id = e.id) AS reg_count
                FROM events e
                JOIN libraries l ON e.library_id = l.id
                ORDER BY e.start_time ASC
                """, (rs, i) -> new EventView(
                rs.getInt("id"),
                rs.getString("title"),
                rs.getString("description"),
                rs.getString("branch_name"),
                rs.getTimestamp("start_time").toLocalDateTime(),
                rs.getTimestamp("end_time").toLocalDateTime(),
                rs.getInt("capacity"),
                rs.getInt("reg_count")
        ));
    }

    public List<AuditLogView> getRecentAuditLogs(int limit) {
        return jdbc.query("""
                SELECT al.id, CONCAT(u.last_name, ' ', u.first_name) AS actor_name, al.action, al.action_date, al.ip_address
                FROM audit_logs al
                JOIN users u ON al.user_id = u.id
                ORDER BY al.action_date DESC, al.id DESC
                LIMIT ?
                """, (rs, i) -> new AuditLogView(
                rs.getInt("id"),
                rs.getString("actor_name"),
                rs.getString("action"),
                rs.getTimestamp("action_date").toLocalDateTime(),
                rs.getString("ip_address")
        ), limit);
    }

    private void recordAudit(int userId, String action) {
        int id = nextId("audit_logs");
        if (action.length() > 255) action = action.substring(0, 252) + "...";
        jdbc.update("INSERT INTO audit_logs (id, user_id, action, action_date, ip_address) VALUES (?, ?, ?, ?, '127.0.0.1')",
                id, userId, action, Timestamp.valueOf(LocalDateTime.now()));
    }

    private List<Integer> getReadBookIdsForMember(int membershipId) {
        return jdbc.queryForList("""
                SELECT DISTINCT cp.book_id
                FROM loans ln
                JOIN copies cp ON ln.copy_id = cp.id
                WHERE ln.membership_id = ?
                """, Integer.class, membershipId);
    }

    private List<Integer> getFavoriteCategoryIdsForMember(int membershipId) {
        return jdbc.queryForList("""
                SELECT b.category_id
                FROM loans ln
                JOIN copies cp ON ln.copy_id = cp.id
                JOIN books b ON cp.book_id = b.id
                WHERE ln.membership_id = ?
                GROUP BY b.category_id
                ORDER BY COUNT(*) DESC
                """, Integer.class, membershipId);
    }

    private List<Integer> getFavoriteTagIdsForMember(int membershipId) {
        return jdbc.queryForList("""
                SELECT m.tag_id
                FROM loans ln
                JOIN copies cp ON ln.copy_id = cp.id
                JOIN book_tag_mappings m ON cp.book_id = m.book_id
                WHERE ln.membership_id = ?
                GROUP BY m.tag_id
                ORDER BY COUNT(*) DESC
                """, Integer.class, membershipId);
    }
}
