package com.example.class_fund.member.service;


import com.example.class_fund.audit.service.AuditService;
import com.example.class_fund.domain.Member;
import com.example.class_fund.domain.enums.MemberStatus;
import com.example.class_fund.domain.enums.Role;
import com.example.class_fund.member.repository.MemberRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@Transactional
public class MemberService {

    public static final int MIN_PASSWORD_LENGTH = 8;
    /** Members who are not admins can add this many people per day. Admins have no limit. */
    public static final int MEMBER_INVITES_PER_DAY = 5;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Logger log = LoggerFactory.getLogger(MemberService.class);

    /** The raw token is only available here, right after it is issued. Only its hash is stored. */
    public record Invite(Member member, String token) {}

    /**
     * One line of the members page. Phone and invitedBy are only filled in for admins,
     * because other members get names, roles and status only.
     */
    public record MemberRow(Long id, String fullName, Role role, MemberStatus status, String phone, String invitedBy) {}

    private final MemberRepository members;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final long inviteExpiryDays;

    public MemberService(MemberRepository members,
                         PasswordEncoder encoder,
                         AuditService audit,
                         @Value("${app.invite.expiry-days:7}") long inviteExpiryDays) {
        this.members = members;
        this.encoder = encoder;
        this.audit = audit;
        this.inviteExpiryDays = inviteExpiryDays;
    }

    // ---------- normalisation (also used by login) ----------

    public static String normalizePhone(String raw) {
        return raw == null ? "" : raw.replaceAll("[\\s\\-()]", "");
    }

    public static String normalizeEmail(String raw) {
        if (raw == null || raw.isBlank()) return null;
        return raw.trim().toLowerCase();
    }

    public static String normalizeName(String raw) {
        return raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
    }

    /** Same key whether the person types a phone number, an email or their name. */
    public static String loginKey(String input) {
        if (input == null) return "";
        String trimmed = input.trim();
        if (trimmed.contains("@")) return trimmed.toLowerCase();
        if (trimmed.matches("^\\+?[\\d\\s\\-()]+$")) return normalizePhone(trimmed);
        return normalizeName(trimmed).toLowerCase();
    }

    // ---------- queries ----------

    @Transactional(readOnly = true)
    public List<Member> listAll() {
        return members.findAllByOrderByFullNameAsc();
    }

    /** Every member can see the list. Only admins also get phone numbers and who invited whom. */
    @Transactional(readOnly = true)
    public List<MemberRow> listFor(Long viewerId) {
        boolean admin = members.findById(viewerId).map(m -> m.getRole() == Role.ADMIN).orElse(false);
        List<Member> all = members.findAllByOrderByFullNameAsc();
        Map<Long, String> names = new HashMap<>();
        for (Member m : all) names.put(m.getId(), m.getFullName());

        return all.stream()
                .map(m -> new MemberRow(m.getId(), m.getFullName(), m.getRole(), m.getStatus(),
                        admin ? m.getPhone() : null,
                        admin && m.getInvitedBy() != null ? names.get(m.getInvitedBy().getId()) : null))
                .toList();
    }

    // ---------- adding people (any active member) ----------

    public Invite addMember(Long actorId, String fullName, String phone, String email) {
        Member inviter = requireActive(actorId);
        if (inviter.getRole() != Role.ADMIN) {
            long recent = members.countByInvitedByIdAndCreatedAtAfter(actorId, Instant.now().minus(1, ChronoUnit.DAYS));
            if (recent >= MEMBER_INVITES_PER_DAY) {
                throw new IllegalArgumentException("You can add up to " + MEMBER_INVITES_PER_DAY + " people a day. Ask an admin to add more.");
            }
        }
        if (fullName == null || fullName.isBlank() || phone == null || phone.isBlank()) {
            throw new IllegalArgumentException("Name and phone number are required.");
        }
        String normalizedPhone = normalizePhone(phone);
        if (!normalizedPhone.matches("^\\+?\\d{7,15}$")) {
            throw new IllegalArgumentException("Enter a valid phone number.");
        }
        String normalizedEmail = normalizeEmail(email);
        if (members.existsByPhone(normalizedPhone)) {
            throw new IllegalArgumentException("A member with this phone number already exists.");
        }
        if (normalizedEmail != null && members.existsByEmail(normalizedEmail)) {
            throw new IllegalArgumentException("A member with this email already exists.");
        }
        String normalizedName = normalizeName(fullName);
        if (members.existsByFullNameIgnoreCase(normalizedName)) {
            throw new IllegalArgumentException("A member with this name already exists. Add a middle name or initial so they can be told apart.");
        }

        Member member = new Member();
        member.setFullName(normalizedName);
        member.setPhone(normalizedPhone);
        member.setEmail(normalizedEmail);
        member.setRole(Role.MEMBER);
        member.setStatus(MemberStatus.INVITED);
        member.setInvitedBy(inviter);
        String token = issueInvite(member);
        members.save(member);
        audit.log(actorId, "MEMBER_INVITED", "MEMBER", member.getId(), "name", normalizedName);
        return new Invite(member, token);
    }

    // ---------- admin actions ----------


    /** Replaces any earlier link. Only members who have not activated yet can get one. */
    public Invite reissueInvite(Long actorId, Long memberId) {
        requireAdmin(actorId);
        Member member = members.findById(memberId)
                .orElseThrow(() -> new IllegalArgumentException("Member not found."));
        if (member.getStatus() != MemberStatus.INVITED) {
            throw new IllegalArgumentException("This member has already activated their account.");
        }
        String token = issueInvite(member);
        audit.log(actorId, "MEMBER_INVITE_REISSUED", "MEMBER", memberId);
        return new Invite(member, token);
    }

    /** Only active members can become admins. They have to log in again to get the new role. */
    public void promote(Long actorId, Long memberId) {
        requireAdmin(actorId);
        Member member = find(memberId);
        if (member.getRole() == Role.ADMIN) {
            throw new IllegalArgumentException(member.getFullName() + " is already an admin.");
        }
        if (member.getStatus() != MemberStatus.ACTIVE) {
            throw new IllegalArgumentException("Only members who have activated their account can become admins.");
        }
        member.setRole(Role.ADMIN);
        audit.log(actorId, "MEMBER_PROMOTED", "MEMBER", memberId);
    }

    public void demote(Long actorId, Long memberId) {
        requireAdmin(actorId);
        if (actorId.equals(memberId)) {
            throw new IllegalArgumentException("You cannot remove your own admin role. Ask another admin to do it.");
        }
        Member member = find(memberId);
        if (member.getRole() != Role.ADMIN) {
            throw new IllegalArgumentException(member.getFullName() + " is not an admin.");
        }
        member.setRole(Role.MEMBER);
        audit.log(actorId, "MEMBER_DEMOTED", "MEMBER", memberId);
    }

    /** A disabled member cannot log in and any open session ends on their next request. Their records stay. */
    public void disable(Long actorId, Long memberId) {
        requireAdmin(actorId);
        if (actorId.equals(memberId)) {
            throw new IllegalArgumentException("You cannot disable your own account.");
        }
        Member member = find(memberId);
        if (member.getRole() == Role.ADMIN) {
            throw new IllegalArgumentException("Remove their admin role before disabling them.");
        }
        if (member.getStatus() == MemberStatus.DISABLED) {
            throw new IllegalArgumentException(member.getFullName() + " is already disabled.");
        }
        member.setStatus(MemberStatus.DISABLED);
        audit.log(actorId, "MEMBER_DISABLED", "MEMBER", memberId);
    }

    /** Back to active if they had set a password, otherwise back to invited (they still need a link). */
    public void enable(Long actorId, Long memberId) {
        requireAdmin(actorId);
        Member member = find(memberId);
        if (member.getStatus() != MemberStatus.DISABLED) {
            throw new IllegalArgumentException(member.getFullName() + " is not disabled.");
        }
        member.setStatus(member.getPasswordHash() != null ? MemberStatus.ACTIVE : MemberStatus.INVITED);
        audit.log(actorId, "MEMBER_ENABLED", "MEMBER", memberId);
    }

    public Member createAdmin(String fullName, String phone, String email, String rawPassword) {
        try {
            String normalizedPhone = normalizePhone(phone);
            String normalizedEmail = normalizeEmail(email);

            if (normalizedEmail != null && !normalizedEmail.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
                throw new IllegalArgumentException("Enter a valid email address.");
            }
            if (normalizedEmail != null && members.existsByEmail(normalizedEmail)) {
                throw new IllegalArgumentException("A member with this email already exists.");
            }
            String normalizedName = normalizeName(fullName);
            if (members.existsByFullNameIgnoreCase(normalizedName)) {
                throw new IllegalArgumentException("A member with this name already exists.");
            }

            Member admin = new Member();
            admin.setFullName(normalizedName);
            admin.setPhone(normalizedPhone);
            admin.setEmail(normalizedEmail);
            admin.setRole(Role.ADMIN);
            admin.setStatus(MemberStatus.ACTIVE);
            admin.setPasswordHash(encoder.encode(rawPassword));
            return members.save(admin);
        } catch (RuntimeException e) {
            log.error("Could not create admin: {}", e.getMessage());
            throw e;
        }
    }

    // ---------- invite flow ----------

    @Transactional(readOnly = true)
    public Optional<Member> findValidInvite(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        return members.findByInviteTokenHash(sha256(token))
                .filter(m -> m.getStatus() == MemberStatus.INVITED)
                .filter(m -> m.getInviteExpiresAt() != null && m.getInviteExpiresAt().isAfter(Instant.now()));
    }

    public void acceptInvite(String token, String rawPassword) {
        Member member = findValidInvite(token)
                .orElseThrow(() -> new IllegalArgumentException("This invite link is invalid or has expired."));
        member.setPasswordHash(encoder.encode(rawPassword));
        member.setStatus(MemberStatus.ACTIVE);
        member.setInviteTokenHash(null);
        member.setInviteExpiresAt(null);
    }

    // ---------- internals ----------

    private Member find(Long memberId) {
        return members.findById(memberId).orElseThrow(() -> new IllegalArgumentException("Member not found."));
    }

    private Member requireActive(Long actorId) {
        Member actor = find(actorId);
        if (actor.getStatus() != MemberStatus.ACTIVE) {
            throw new IllegalArgumentException("Your account cannot do that.");
        }
        return actor;
    }

    private Member requireAdmin(Long actorId) {
        Member actor = requireActive(actorId);
        if (actor.getRole() != Role.ADMIN) {
            throw new AccessDeniedException("Only admins can do that.");
        }
        return actor;
    }

    private String issueInvite(Member member) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        member.setInviteTokenHash(sha256(token));
        member.setInviteExpiresAt(Instant.now().plus(inviteExpiryDays, ChronoUnit.DAYS));
        return token;
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}