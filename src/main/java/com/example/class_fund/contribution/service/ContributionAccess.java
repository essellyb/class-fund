package com.example.class_fund.contribution.service;

import com.example.class_fund.domain.Contribution;
import com.example.class_fund.domain.Member;
import com.example.class_fund.domain.enums.MemberStatus;
import com.example.class_fund.domain.enums.Role;
import org.springframework.security.access.AccessDeniedException;

/**
 * Who may see and manage a contribution. One place, so contributions and payments follow the same rules.
 * <p>
 * Seeing: only the member who created it, and the participants. Being an admin does not help,
 * which is what lets one admin run a contribution that excludes another (a surprise for the treasurer).
 * Managing (record or void payments, settings, close): an admin who can see it.
 * <p>
 * Callers must have the participants loaded, and must run inside a transaction.
 */
public final class ContributionAccess {

    private ContributionAccess() {
    }

    public static boolean canSee(Contribution contribution, Long memberId) {
        if (memberId == null) return false;
        Member creator = contribution.getCreatedBy();
        if (creator != null && memberId.equals(creator.getId())) return true;
        return contribution.getParticipants().stream().anyMatch(m -> memberId.equals(m.getId()));
    }

    /** A member who cannot see the contribution gets a 404. One who can see it but is not an admin gets a 403. */
    public static void requireManager(Contribution contribution, Member actor) {
        if (!canSee(contribution, actor.getId())) {
            throw new ContributionNotFoundException();
        }
        requireActiveAdmin(actor);
    }

    public static void requireActiveAdmin(Member actor) {
        if (actor.getRole() != Role.ADMIN || actor.getStatus() != MemberStatus.ACTIVE) {
            throw new AccessDeniedException("Only admins can do that.");
        }
    }
}