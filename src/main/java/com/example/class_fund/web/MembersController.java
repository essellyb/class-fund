package com.example.class_fund.web;

import com.example.class_fund.member.service.MemberService;
import com.example.class_fund.security.MemberPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Any logged-in member can see the list and add someone (GET and POST /members).
 * Everything about one specific member (/members/{id}/...) is admin only, enforced in
 * SecurityConfig and again in MemberService.
 */
@Controller
@RequestMapping("/members")
public class MembersController {

    private final MemberService memberService;

    public MembersController(MemberService memberService) {
        this.memberService = memberService;
    }

    @GetMapping
    public String list(@AuthenticationPrincipal MemberPrincipal me, Model model) {
        model.addAttribute("members", memberService.listFor(me.getId()));
        return "members";
    }

    @PostMapping
    public String add(@AuthenticationPrincipal MemberPrincipal me,
                      @RequestParam String fullName,
                      @RequestParam String phone,
                      @RequestParam(required = false) String email,
                      RedirectAttributes redirect) {
        try {
            MemberService.Invite invite = memberService.addMember(me.getId(), fullName, phone, email);
            redirect.addFlashAttribute("invite", toView(invite));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/members";
    }

    @PostMapping("/{id}/invite")
    public String newInvite(@AuthenticationPrincipal MemberPrincipal me,
                            @PathVariable Long id,
                            RedirectAttributes redirect) {
        try {
            redirect.addFlashAttribute("invite", toView(memberService.reissueInvite(me.getId(), id)));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/members";
    }

    @PostMapping("/{id}/promote")
    public String promote(@AuthenticationPrincipal MemberPrincipal me,
                          @PathVariable Long id,
                          RedirectAttributes redirect) {
        try {
            memberService.promote(me.getId(), id);
            redirect.addFlashAttribute("notice", "Member is now an admin. They need to log in again to see it.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/members";
    }

    @PostMapping("/{id}/demote")
    public String demote(@AuthenticationPrincipal MemberPrincipal me,
                         @PathVariable Long id,
                         RedirectAttributes redirect) {
        try {
            memberService.demote(me.getId(), id);
            redirect.addFlashAttribute("notice", "Admin role removed.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/members";
    }

    @PostMapping("/{id}/disable")
    public String disable(@AuthenticationPrincipal MemberPrincipal me,
                          @PathVariable Long id,
                          RedirectAttributes redirect) {
        try {
            memberService.disable(me.getId(), id);
            redirect.addFlashAttribute("notice", "Member disabled.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/members";
    }

    @PostMapping("/{id}/enable")
    public String enable(@AuthenticationPrincipal MemberPrincipal me,
                         @PathVariable Long id,
                         RedirectAttributes redirect) {
        try {
            memberService.enable(me.getId(), id);
            redirect.addFlashAttribute("notice", "Member enabled.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/members";
    }

    private InviteView toView(MemberService.Invite invite) {
        String link = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/invite/{token}")
                .buildAndExpand(invite.token())
                .toUriString();
        return new InviteView(invite.member().getFullName(), link);
    }
}