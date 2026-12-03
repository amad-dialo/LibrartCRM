package com.bookstore.crm.web;

import com.bookstore.crm.service.BookstoreCrmService;
import com.bookstore.crm.service.TheBookshelfImporter;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Cổng CRM dành cho NHÂN VIÊN hiệu sách: dashboard, tra cứu độc giả, hồ sơ 360°,
 * xử lý phiếu giữ sách, ghi chú tư vấn và gửi thông báo chăm sóc.
 */
@Controller
@RequestMapping("/staff")
public class StaffController {

    private final BookstoreCrmService crm;
    private final TheBookshelfImporter importer;

    public StaffController(BookstoreCrmService crm, TheBookshelfImporter importer) {
        this.crm = crm;
        this.importer = importer;
    }

    @PostMapping("/sync-bookshelf")
    public String syncBookshelf(@RequestParam(defaultValue = "30") int limit,
                                @RequestParam(defaultValue = "false") boolean replace,
                                RedirectAttributes ra) {
        try {
            var res = importer.syncFromTheBookshelf(limit, replace);
            ra.addFlashAttribute("success", "Đã đồng bộ " + res.imported() + " đầu sách thật từ " + res.source()
                    + (res.skipped() > 0 ? " (bỏ qua " + res.skipped() + " sách đã có)" : "") + "!");
        } catch (Exception e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/staff";
    }

    @GetMapping
    public String dashboard(Model model) {
        model.addAttribute("s", crm.getDashboardStats());
        model.addAttribute("events", crm.getAllEvents());
        return "staff/dashboard";
    }

    @GetMapping("/customers")
    public String customers(@RequestParam(required = false) String q, Model model) {
        model.addAttribute("customers", crm.searchCustomers(q));
        model.addAttribute("q", q);
        model.addAttribute("branches", crm.getAllBranches());
        return "staff/customers";
    }

    @PostMapping("/customers")
    public String register(@RequestParam String lastName,
                           @RequestParam String firstName,
                           @RequestParam String phone,
                           @RequestParam(required = false) String email,
                           @RequestParam(required = false) String city,
                           @RequestParam(defaultValue = "1") int branchId,
                           RedirectAttributes ra) {
        if (crm.findMemberByLookup(phone).isPresent()) {
            ra.addFlashAttribute("error", "Số điện thoại " + phone + " đã có thẻ thành viên.");
            return "redirect:/staff/customers?q=" + phone;
        }
        var c = crm.registerNewCustomer(firstName, lastName, phone, email, null, city, branchId);
        ra.addFlashAttribute("success", "Đã tạo thẻ " + c.cardNumber() + " cho " + c.fullName());
        return "redirect:/staff/customers/" + c.membershipId();
    }

    @GetMapping("/customers/{membershipId}")
    public String profile(@PathVariable int membershipId, Model model) {
        var view = crm.getCustomer360(membershipId);
        if (view.isEmpty()) return "redirect:/staff/customers";
        model.addAttribute("c", view.get());
        model.addAttribute("templates", crm.getNotificationTemplates());
        model.addAttribute("allBooks", crm.getBooksForComparison(
                java.util.stream.IntStream.rangeClosed(1, 500).boxed().toList(), 1));
        return "staff/profile";
    }

    @PostMapping("/customers/{membershipId}/note")
    public String note(@PathVariable int membershipId,
                       @RequestParam String note,
                       @RequestParam(required = false) Integer bookId,
                       RedirectAttributes ra) {
        crm.addConsultationNote(membershipId, note, bookId);
        ra.addFlashAttribute("success", "Đã lưu ghi chú tư vấn.");
        return "redirect:/staff/customers/" + membershipId;
    }

    @PostMapping("/customers/{membershipId}/notify")
    public String notify(@PathVariable int membershipId,
                         @RequestParam int templateId,
                         RedirectAttributes ra) {
        crm.sendCrmNotification(membershipId, templateId);
        ra.addFlashAttribute("success", "Đã gửi thông báo chăm sóc khách hàng.");
        return "redirect:/staff/customers/" + membershipId;
    }

    @GetMapping("/reservations")
    public String reservations(Model model) {
        model.addAttribute("reservations", crm.getAllReservations(null));
        return "staff/reservations";
    }

    @PostMapping("/reservations/{id}/status")
    public String updateStatus(@PathVariable int id,
                               @RequestParam String status,
                               @RequestParam(required = false) String back,
                               RedirectAttributes ra) {
        crm.updateReservationStatus(id, status);
        ra.addFlashAttribute("success", "Đã cập nhật phiếu #" + id + " → " + status);
        return "redirect:" + (back != null && back.startsWith("/staff") ? back : "/staff/reservations");
    }
}
