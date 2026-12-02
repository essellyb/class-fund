package com.example.class_fund.web;

import com.example.class_fund.security.MemberPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Makes the logged-in member available to every template as ${currentUser}. */
@ControllerAdvice
public class GlobalModelAdvice {

    @ModelAttribute("currentUser")
    public MemberPrincipal currentUser(@AuthenticationPrincipal MemberPrincipal principal) {
        return principal;
    }
}