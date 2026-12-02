package com.example.class_fund.web;

import com.example.class_fund.contribution.service.ContributionService;
import com.example.class_fund.contribution.service.ContributionService.MemberOption;
import com.example.class_fund.payment.service.PaymentService;
import com.example.class_fund.security.MemberPrincipal;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.List;

/**
 * Viewing is open to any logged-in member (the service hides what they may not see).
 * Creating, changing settings and closing are admin only, enforced in SecurityConfig and again in the services.
 */
@Controller
@RequestMapping("/contributions")
public class ContributionsController {

    private final ContributionService contributionService;

    private final PaymentService paymentService;

    public ContributionsController(ContributionService contributionService, PaymentService paymentService) {
        this.contributionService = contributionService;
        this.paymentService = paymentService;
    }

    @GetMapping
    public String list(@AuthenticationPrincipal MemberPrincipal me, Model model) {
        model.addAttribute("listing", contributionService.listFor(me.getId()));
        return "contributions";
    }

    @GetMapping("/new")
    public String newForm(Model model) {
        List<MemberOption> options = contributionService.selectableMembers(List.of());
        ContributionForm form = new ContributionForm();
        form.setParticipantIds(options.stream().map(MemberOption::id).toList());
        return renderForm(model, form, options, null);
    }

    @PostMapping
    public String create(@AuthenticationPrincipal MemberPrincipal me,
                         @ModelAttribute("form") ContributionForm form,
                         BindingResult binding,
                         Model model,
                         RedirectAttributes redirect) {
        List<MemberOption> options = contributionService.selectableMembers(List.of());
        if (binding.hasErrors()) {
            return renderForm(model, form, options, "Some of the values you entered are not valid. Check the amounts and the date.");
        }
        try {
            Long id = contributionService.create(me.getId(), form.toNewContribution());
            redirect.addFlashAttribute("notice", "Contribution created.");
            return "redirect:/contributions/" + id;
        } catch (IllegalArgumentException e) {
            return renderForm(model, form, options, e.getMessage());
        }
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id,
                         @AuthenticationPrincipal MemberPrincipal me,
                         Model model) {
        ContributionService.Detail detail = contributionService.getDetail(id, me.getId());
        model.addAttribute("c", detail);
        model.addAttribute("payments", paymentService.historyFor(id, me.getId()));
        model.addAttribute("today", LocalDate.now());
        if (me.isAdmin()) {
            model.addAttribute("memberOptions", contributionService.selectableMembers(detail.participantIds()));
        }
        return "contribution";
    }

    @PostMapping("/{id}/settings")
    public String settings(@PathVariable Long id,
                           @AuthenticationPrincipal MemberPrincipal me,
                           @RequestParam String visibility,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate deadline,
                           @RequestParam(name = "expensesVisible", defaultValue = "false") boolean expensesVisible,
                           @RequestParam(required = false) List<Long> participantIds,
                           RedirectAttributes redirect) {
        try {
            contributionService.updateSettings(me.getId(), id, new ContributionService.Settings(
                    ContributionForm.parseVisibility(visibility), deadline, expensesVisible, participantIds));
            redirect.addFlashAttribute("notice", "Settings saved.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/contributions/" + id;
    }

    @PostMapping("/{id}/close")
    public String close(@PathVariable Long id,
                        @AuthenticationPrincipal MemberPrincipal me,
                        RedirectAttributes redirect) {
        try {
            contributionService.close(me.getId(), id);
            redirect.addFlashAttribute("notice", "Contribution closed.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/contributions/" + id;
    }

    private String renderForm(Model model, ContributionForm form, List<MemberOption> options, String error) {
        model.addAttribute("form", form);
        model.addAttribute("memberOptions", options);
        model.addAttribute("error", error);
        return "new-contribution";
    }
}