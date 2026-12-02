package com.example.class_fund.security;

import com.example.class_fund.domain.Member;
import com.example.class_fund.domain.enums.MemberStatus;
import com.example.class_fund.member.repository.MemberRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * Spring Security trusts the member it loaded at login for the whole session. This filter checks the
 * database on every page request instead, so disabling someone or changing their role takes effect
 * straight away: the session ends and they log in again with whatever they are now allowed to do.
 * Not a Spring bean on purpose. SecurityConfig adds it to the security chain only.
 */
public class MemberStateFilter extends OncePerRequestFilter {

    private final MemberRepository members;

    public MemberStateFilter(MemberRepository members) {
        this.members = members;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        return path.startsWith("/css/") || path.startsWith("/js/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof MemberPrincipal principal) {
            Optional<Member> current = members.findById(principal.getId());
            boolean stillValid = current.isPresent()
                    && current.get().getStatus() == MemberStatus.ACTIVE
                    && current.get().getRole() == principal.getRole();
            if (!stillValid) {
                SecurityContextHolder.clearContext();
                HttpSession session = request.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
                response.sendRedirect(request.getContextPath() + "/login");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}