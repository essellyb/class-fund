package com.example.class_fund.payment.repository;

import com.example.class_fund.domain.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    /** Newest first. Fetches the members up front because open-in-view is off. NOT filtered by viewer. */
    @Query("""
            select p from Payment p
            join fetch p.member
            join fetch p.recordedBy
            where p.contribution.id = :contributionId
            order by p.paidOn desc, p.id desc
            """)
    List<Payment> findAllForContribution(@Param("contributionId") Long contributionId);
}