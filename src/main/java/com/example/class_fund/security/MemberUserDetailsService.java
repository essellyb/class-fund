package com.example.class_fund.security;

import com.example.class_fund.domain.Member;
import com.example.class_fund.domain.enums.MemberStatus;
import com.example.class_fund.member.repository.MemberRepository;
import com.example.class_fund.member.service.MemberService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class MemberUserDetailsService implements UserDetailsService {

    private static final Logger log = LoggerFactory.getLogger(MemberUserDetailsService.class);

    private final MemberRepository members;
    private final LoginAttemptService attempts;

    public MemberUserDetailsService(MemberRepository members, LoginAttemptService attempts) {
        this.members = members;
        this.attempts = attempts;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        try {
            String key = MemberService.loginKey(username);
            Optional<Member> found = findMember(key);
            Member m = found.filter(x -> x.getPasswordHash() != null)
                    .orElseThrow(() -> new UsernameNotFoundException("Unknown user"));
            return new MemberPrincipal(
                    m.getId(), m.getFullName(), m.getPhone(), m.getEmail(), m.getPasswordHash(),
                    m.getRole(), m.getStatus() == MemberStatus.ACTIVE, !attempts.isLocked(key));
        } catch (UsernameNotFoundException e) {
            throw e;
        } catch (RuntimeException e) {
            log.error("Login lookup failed", e);
            throw e;
        }
    }

    private Optional<Member> findMember(String key) {
        if (key.contains("@")) return members.findByEmail(key);
        if (key.matches("^\\+?\\d+$")) return members.findByPhone(key);

        // Anything else is treated as a full name. If two members share a name,
        // refuse it: they must use their phone or email instead.
        List<Member> sameName = members.findAllByFullNameIgnoreCase(key);
        return sameName.size() == 1 ? Optional.of(sameName.get(0)) : Optional.empty();
    }
}