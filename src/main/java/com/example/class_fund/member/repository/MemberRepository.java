package com.example.class_fund.member.repository;

import com.example.class_fund.domain.Member;
import com.example.class_fund.domain.enums.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByPhone(String phone);

    Optional<Member> findByEmail(String email);

    Optional<Member> findByInviteTokenHash(String inviteTokenHash);

    boolean existsByPhone(String phone);

    boolean existsByEmail(String email);

    boolean existsByRole(Role role);

    List<Member> findAllByOrderByFullNameAsc();

    boolean existsByFullNameIgnoreCase(String fullName);

    List<Member> findAllByFullNameIgnoreCase(String fullName);

    /** How many people this member has added since the given time. Used to limit invites by non-admins. */
    long countByInvitedByIdAndCreatedAtAfter(Long invitedById, Instant after);

}