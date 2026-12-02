package com.example.class_fund.security;


import com.example.class_fund.member.service.MemberService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Component;

@Component
public class LoginAttemptListener {

    private static final Logger log = LoggerFactory.getLogger(LoginAttemptListener.class);

    private final LoginAttemptService attempts;

    public LoginAttemptListener(LoginAttemptService attempts) {
        this.attempts = attempts;
    }

    @EventListener
    public void onFailure(AuthenticationFailureBadCredentialsEvent event) {
        try {
            attempts.failed(MemberService.loginKey(event.getAuthentication().getName()));
        } catch (RuntimeException e) {
            // Never let attempt tracking break the login flow itself.
            log.error("Could not record failed login attempt", e);
        }
    }

    @EventListener
    public void onSuccess(AuthenticationSuccessEvent event) {
        try {
            if (event.getAuthentication().getPrincipal() instanceof MemberPrincipal p) {
                // A member can log in with phone, email or full name, so clear all three.
                attempts.succeeded(MemberService.loginKey(p.getUsername()));
                if (p.getEmail() != null) attempts.succeeded(MemberService.loginKey(p.getEmail()));
                if (p.getFullName() != null) attempts.succeeded(MemberService.loginKey(p.getFullName()));
            }
        } catch (RuntimeException e) {
            log.error("Could not clear login attempts after success", e);
        }
    }
}