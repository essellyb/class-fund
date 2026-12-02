package com.example.class_fund.web;

import com.example.class_fund.payment.service.PaymentService;
import com.example.class_fund.security.MemberPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Admin only, enforced in SecurityConfig. Every action redirects back to the contribution page. */
@Controller
@RequestMapping("/contributions/{contributionId}/payments")
public class PaymentsController {

    private static final String INVALID_INPUT = "Some of the values you entered are not valid. Check the amounts and the date.";

    private final PaymentService paymentService;

    public PaymentsController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    public String record(@PathVariable Long contributionId,
                         @AuthenticationPrincipal MemberPrincipal me,
                         @ModelAttribute("paymentForm") PaymentForm form,
                         BindingResult binding,
                         RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", INVALID_INPUT);
            return back(contributionId);
        }
        try {
            paymentService.record(me.getId(), contributionId, form.getMemberId(), form.getAmount(),
                    form.getMethod(), form.getPaidOn(), form.getMomoReference(), form.getNote());
            redirect.addFlashAttribute("notice", "Payment recorded.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return back(contributionId);
    }

    @PostMapping("/bulk")
    public String recordBulk(@PathVariable Long contributionId,
                             @AuthenticationPrincipal MemberPrincipal me,
                             @ModelAttribute("bulkForm") BulkPaymentForm form,
                             BindingResult binding,
                             RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", INVALID_INPUT);
            return back(contributionId);
        }
        try {
            int count = paymentService.recordBulk(me.getId(), contributionId, form.filledAmounts(),
                    form.getMethod(), form.getPaidOn());
            redirect.addFlashAttribute("notice", count + (count == 1 ? " payment recorded." : " payments recorded."));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return back(contributionId);
    }

    @PostMapping("/{paymentId}/void")
    public String voidPayment(@PathVariable Long contributionId,
                              @PathVariable Long paymentId,
                              @AuthenticationPrincipal MemberPrincipal me,
                              @RequestParam(required = false) String reason,
                              RedirectAttributes redirect) {
        try {
            paymentService.voidPayment(me.getId(), contributionId, paymentId, reason);
            redirect.addFlashAttribute("notice", "Payment voided.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        redirect.addFlashAttribute("tab", "payments");
        return back(contributionId);
    }

    private String back(Long contributionId) {
        return "redirect:/contributions/" + contributionId;
    }
}