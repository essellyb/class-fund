package com.example.class_fund.web;

import com.example.class_fund.domain.Member;
import com.example.class_fund.member.service.MemberService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Optional;

/** Public: a member opens the link they were sent and sets a password. */
@Controller
@RequestMapping("/invite")
public class InviteController {

    private final MemberService memberService;

    public InviteController(MemberService memberService) {
        this.memberService = memberService;
    }

    @GetMapping("/{token}")
    public String show(@PathVariable String token, Model model) {
        return render(token, model, null);
    }

    @PostMapping("/{token}")
    public String accept(@PathVariable String token,
                         @RequestParam String password,
                         @RequestParam String confirm,
                         Model model) {
        if (password.length() < MemberService.MIN_PASSWORD_LENGTH) {
            return render(token, model, "Use at least " + MemberService.MIN_PASSWORD_LENGTH + " characters.");
        }
        if (!password.equals(confirm)) {
            return render(token, model, "The two passwords do not match.");
        }
        try {
            memberService.acceptInvite(token, password);
        } catch (IllegalArgumentException e) {
            return render(token, model, null);
        }
        return "redirect:/login?activated";
    }

    private String render(String token, Model model, String error) {
        Optional<Member> member = memberService.findValidInvite(token);
        model.addAttribute("valid", member.isPresent());
        model.addAttribute("memberName", member.map(Member::getFullName).orElse(null));
        model.addAttribute("token", token);
        model.addAttribute("error", error);
        return "invite";
    }
}