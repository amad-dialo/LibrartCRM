package com.bookstore.crm.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class Models {

    public record BranchView(
            int id,
            String name,
            String address,
            String city,
            String phone,
            String email,
            String openHours
    ) {}

    public record CategoryView(
            int id,
            String name,
            String description,
            int bookCount
    ) {}

    public record TagView(
            int id,
            String name,
            int bookCount
    ) {}

    public record CopyStockView(
            int copyId,
            int libraryId,
            String libraryName,
            String barcode,
            String shelfInfo,
            String status
    ) {}

    public record ReviewView(
            int id,
            String reviewerName,
            int rating,
            String comment,
            LocalDateTime reviewDate
    ) {}

    public record BookCardView(
            int id,
            String title,
            String isbn,
            String authors,
            int categoryId,
            String categoryName,
            String languageName,
            String publisherName,
            int publicationYear,
            int pages,
            String description,
            BigDecimal price,
            double avgRating,
            int reviewCount,
            int availableCopies,
            int branchAvailableCopies,
            String primaryShelf,
            String coverUrl,
            List<String> tags,
            int matchScore,
            List<String> matchReasons
    ) {}

    public record BookDetailView(
            BookCardView book,
            List<CopyStockView> stocks,
            List<ReviewView> reviews,
            List<BookCardView> similarBooks
    ) {}

    public record CustomerSummaryView(
            int userId,
            int membershipId,
            String cardNumber,
            String fullName,
            String email,
            String phone,
            String city,
            String homeBranch,
            String membershipStatus,
            LocalDate expirationDate,
            int booksReadCount,
            int activeReservationsCount,
            String topCategory
    ) {}

    public record LoanHistoryView(
            int loanId,
            int bookId,
            String bookTitle,
            String categoryName,
            String branchName,
            LocalDateTime loanDate,
            LocalDateTime returnDate
    ) {}

    public record ReservationView(
            int id,
            int bookId,
            String bookTitle,
            String isbn,
            int membershipId,
            String customerName,
            String customerPhone,
            String cardNumber,
            String branchName,
            String shelfHint,
            LocalDateTime reservationDate,
            LocalDateTime expirationDate,
            String status
    ) {}

    public record NotificationView(
            int id,
            int userId,
            String customerName,
            String templateName,
            String subject,
            String body,
            LocalDateTime sentDate,
            String status
    ) {}

    public record EventView(
            int id,
            String title,
            String description,
            String branchName,
            LocalDateTime startTime,
            LocalDateTime endTime,
            int capacity,
            int registeredCount
    ) {}

    public record AuditLogView(
            int id,
            String actorName,
            String action,
            LocalDateTime actionDate,
            String ipAddress
    ) {}

    public record Customer360View(
            CustomerSummaryView profile,
            List<String> favoriteCategories,
            List<String> favoriteTags,
            int avgPreferredPages,
            List<LoanHistoryView> readingHistory,
            List<ReservationView> reservations,
            List<ReviewView> customerReviews,
            List<NotificationView> notifications,
            List<BookCardView> personalizedRecommendations,
            List<AuditLogView> consultationLogs
    ) {}

    public record DashboardStats(
            int totalCustomers,
            int totalBooks,
            int availableCopies,
            int pendingReservations,
            int notificationsSent,
            int upcomingEvents,
            List<CategoryView> popularCategories,
            List<TagView> popularTags,
            List<ReservationView> recentReservations,
            List<AuditLogView> recentLogs
    ) {}

    public record FinderCriteria(
            String query,
            Integer branchId,
            Integer categoryId,
            List<Integer> tagIds,
            String lengthPref,   // SHORT (<260), MEDIUM (260-420), LONG (>420), ANY
            Boolean inStockOnly,
            String memberLookup  // optional phone or card number for personalized boost
    ) {}

    public record QuizAnswers(
            String purpose,   // HEALING, CAREER, KNOWLEDGE, STORY, GIFT
            String mood,      // CALM, INSPIRED, DEEP, AESTHETIC
            String length,    // SHORT, MEDIUM, LONG, ANY
            String lang,      // VI, EN, ANY
            String budget,    // UNDER_180, UNDER_350, ANY
            Boolean inStockOnly,
            String memberLookup
    ) {}

    public record QuizResultView(
            String personaTitle,
            String personaDescription,
            List<String> summaryChips,
            CustomerSummaryView memberInfo,
            BookCardView topPick,
            List<BookCardView> morePicks
    ) {}
}
