package com.example.class_fund.contribution.repository;

import com.example.class_fund.domain.Contribution;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ContributionRepository extends JpaRepository<Contribution, Long> {

    /** Everything this member may see: contributions they created or take part in. Being an admin adds nothing. */
    @Query("""
            select c from Contribution c
            where c.createdBy.id = :memberId
               or exists (select 1 from c.participants p where p.id = :memberId)
            order by c.createdAt desc
            """)
    List<Contribution> findAllVisibleTo(@Param("memberId") Long memberId);

    @EntityGraph(attributePaths = "participants")
    Optional<Contribution> findWithParticipantsById(Long id);

    /** Counts every payment row (even voided ones) for this member on this contribution. The database blocks removing a participant who has any. */
    @Query("select count(p) from Payment p where p.contribution.id = :contributionId and p.member.id = :memberId")
    long countPaymentsFor(@Param("contributionId") Long contributionId, @Param("memberId") Long memberId);

    /**
     * One row per participant from the member_contribution_totals view, NOT filtered by viewer.
     * Columns: member_id, owed, paid, payment_status. The service applies the visibility rules.
     */
    @Query(value = """
            select member_id, owed, paid, payment_status
            from member_contribution_totals
            where contribution_id = :contributionId
            """, nativeQuery = true)
    List<Object[]> findTotalsRows(@Param("contributionId") Long contributionId);

    /**
     * One row per contribution: contribution_id, total paid, participant count, settled count.
     * Settled means paid in full (FIXED) or has given (OPEN).
     */
    @Query(value = """
            select contribution_id,
                   coalesce(sum(paid), 0),
                   count(*),
                   count(*) filter (where payment_status in ('FULL', 'OVERPAID', 'GIVEN'))
            from member_contribution_totals
            where contribution_id in (:contributionIds)
            group by contribution_id
            """, nativeQuery = true)
    List<Object[]> findTotalsSummaryRows(@Param("contributionIds") Collection<Long> contributionIds);
}