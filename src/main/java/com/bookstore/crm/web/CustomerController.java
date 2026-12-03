package com.bookstore.crm.web;

import com.bookstore.crm.model.Models.*;
import com.bookstore.crm.service.BookstoreCrmService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Optional;

/**
 * Giao diện dành cho KHÁCH HÀNG tại hiệu sách (mobile-first):
 * tìm sách theo nhu cầu, quét ISBN/barcode, xem chi tiết, so sánh, giữ sách / wishlist, đánh giá.
 */
@Controller
public class CustomerController {

    private final BookstoreCrmService crm;

    public CustomerController(BookstoreCrmService crm) {
        this.crm = crm;
    }

    @GetMapping("/")
    public String finder(@RequestParam(required = false) String q,
                         @RequestParam(required = false, defaultValue = "1") Integer branch,
                         @RequestParam(required = false) Integer category,
                         @RequestParam(required = false) List<Integer> tags,
                         @RequestParam(required = false, defaultValue = "ANY") String length,
                         @RequestParam(required = false, defaultValue = "false") Boolean inStock,
                         @RequestParam(required = false) String member,
                         Model model) {
        List<Integer> tagIds = tags == null ? List.of() : tags;
        FinderCriteria criteria = new FinderCriteria(q, branch, category, tagIds, length, inStock, member);

        model.addAttribute("books", crm.findAndRecommendBooks(criteria));
        model.addAttribute("branches", crm.getAllBranches());
        model.addAttribute("categories", crm.getAllCategories());
        model.addAttribute("allTags", crm.getAllTags());
        model.addAttribute("q", q);
        model.addAttribute("branch", branch);
        model.addAttribute("category", category);
        model.addAttribute("selectedTags", tagIds);
        model.addAttribute("length", length);
        model.addAttribute("inStock", inStock);
        model.addAttribute("member", member);
        model.addAttribute("memberInfo", member == null || member.isBlank() ? null : crm.findMemberByLookup(member).orElse(null));
        model.addAttribute("memberNotFound", member != null && !member.isBlank() && crm.findMemberByLookup(member).isEmpty());
        return "customer/finder";
    }

    @GetMapping("/quiz")
    public String quiz(@RequestParam(required = false) String purpose,
                       @RequestParam(required = false) String mood,
                       @RequestParam(required = false) String length,
                       @RequestParam(required = false) String lang,
                       @RequestParam(required = false) String budget,
                       @RequestParam(required = false, defaultValue = "true") Boolean inStock,
                       @RequestParam(required = false) String member,
                       Model model) {
        if (purpose != null && !purpose.isBlank()) {
            QuizAnswers ans = new QuizAnswers(purpose, mood, length, lang, budget, inStock, member);
            model.addAttribute("ans", ans);
            model.addAttribute("result", crm.recommendFromQuiz(ans));
        } else {
            model.addAttribute("result", null);
        }
        return "customer/quiz";
    }

    @GetMapping("/scan")
    public String scan(@RequestParam String code, RedirectAttributes ra) {
        Optional<Integer> bookId = crm.findBookIdByCode(code);
        if (bookId.isPresent()) {
            return "redirect:/books/" + bookId.get();
        }
        ra.addAttribute("q", code);
        return "redirect:/";
    }

    @GetMapping("/books/{id}")
    public String detail(@PathVariable int id,
                         @RequestParam(required = false, defaultValue = "1") Integer branch,
                         Model model) {
        Optional<BookDetailView> detail = crm.getBookDetail(id, branch);
        if (detail.isEmpty()) {
            return "redirect:/";
        }
        model.addAttribute("d", detail.get());
        model.addAttribute("branch", branch);
        model.addAttribute("branches", crm.getAllBranches());
        return "customer/detail";
    }

    @GetMapping("/compare")
    public String compare(@RequestParam(required = false) List<Integer> ids,
                          @RequestParam(required = false, defaultValue = "1") Integer branch,
                          Model model, RedirectAttributes ra) {
        if (ids == null || ids.size() < 2) {
            ra.addFlashAttribute("error", "Hãy tích chọn ít nhất 2 cuốn sách để so sánh.");
            return "redirect:/?branch=" + branch;
        }
        model.addAttribute("books", crm.getBooksForComparison(ids, branch));
        model.addAttribute("branch", branch);
        return "customer/compare";
    }

    @PostMapping("/books/{id}/reserve")
    public String reserve(@PathVariable int id,
                          @RequestParam(required = false) String member,
                          @RequestParam(required = false, defaultValue = "HOLD") String type,
                          @RequestParam(required = false) String quickName,
                          @RequestParam(required = false) String quickPhone,
                          @RequestParam(required = false, defaultValue = "1") Integer branch,
                          RedirectAttributes ra) {
        try {
            String card = crm.createBookReservation(id, member, type, quickName, quickPhone, branch);
            ra.addFlashAttribute("success", "WISHLIST".equalsIgnoreCase(type)
                    ? "Đã lưu vào Wishlist cho thẻ " + card + ". Chúng tôi sẽ báo khi có ưu đãi / sách về hàng!"
                    : "Đã giữ sách tại quầy cho thẻ " + card + " trong 48 giờ. Mời bạn ra quầy tư vấn để nhận sách!");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/books/" + id + "?branch=" + branch;
    }

    @PostMapping("/books/{id}/review")
    public String review(@PathVariable int id,
                         @RequestParam String member,
                         @RequestParam int rating,
                         @RequestParam String comment,
                         @RequestParam(required = false, defaultValue = "1") Integer branch,
                         RedirectAttributes ra) {
        try {
            crm.addReview(id, member, rating, comment);
            ra.addFlashAttribute("success", "Cảm ơn bạn đã chia sẻ đánh giá!");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/books/" + id + "?branch=" + branch;
    }
}
