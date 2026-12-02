package com.example.class_fund.payment.service;

import com.example.class_fund.domain.enums.PaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Recording and voiding payments. Nothing is ever deleted: a wrong payment is voided with a reason
 * and drops out of the totals. Overpaying a FIXED contribution is allowed.
 * Recording and voiding need an admin who can see the contribution (SecurityConfig and a check in the service).
 */
public interface PaymentService {

    /** What a viewer is allowed to see of a payment. */
    record PaymentView(Long id,
                       Long memberId,
                       String memberName,
                       BigDecimal amount,
                       String method,
                       LocalDate paidOn,
                       String momoReference,
                       String note,
                       boolean voided,
                       String voidReason,
                       String recordedBy) {}

    /**
     * Admins who can see the contribution see every payment. Other participants see all of them or only
     * their own, depending on the contribution's visibility. Anyone who cannot see it gets a 404.
     */
    List<PaymentView> historyFor(Long contributionId, Long viewerId);

    Long record(Long actorId, Long contributionId, Long memberId, BigDecimal amount,
                PaymentMethod method, LocalDate paidOn, String momoReference, String note);

    /** All or nothing: if one row is invalid, none are saved. Returns how many were recorded. */
    int recordBulk(Long actorId, Long contributionId, Map<Long, BigDecimal> amounts,
                   PaymentMethod method, LocalDate paidOn);

    void voidPayment(Long actorId, Long contributionId, Long paymentId, String reason);
}