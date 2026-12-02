package com.example.class_fund.payment.service;

import com.example.class_fund.audit.service.AuditService;
import com.example.class_fund.contribution.repository.ContributionRepository;
import com.example.class_fund.contribution.service.ContributionAccess;
import com.example.class_fund.contribution.service.ContributionNotFoundException;
import com.example.class_fund.contribution.service.ContributionService;
import com.example.class_fund.domain.Contribution;
import com.example.class_fund.domain.Member;
import com.example.class_fund.domain.Payment;
import com.example.class_fund.domain.enums.ContributionStatus;
import com.example.class_fund.domain.enums.PaymentMethod;
import com.example.class_fund.domain.enums.RecordStatus;
import com.example.class_fund.domain.enums.Role;
import com.example.class_fund.domain.enums.Visibility;
import com.example.class_fund.member.repository.MemberRepository;
import com.example.class_fund.payment.repository.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@Transactional
public class PaymentServiceImpl implements PaymentService {

    private static final int MAX_REFERENCE_LENGTH = 60;
    private static final int MAX_NOTE_LENGTH = 200;
    private static final int MAX_REASON_LENGTH = 200;
    private static final Logger log = LoggerFactory.getLogger(PaymentServiceImpl.class);

    private final PaymentRepository payments;
    private final ContributionRepository contributions;
    private final MemberRepository members;
    private final AuditService audit;

    public PaymentServiceImpl(PaymentRepository payments, ContributionRepository contributions,
                              MemberRepository members, AuditService audit) {
        this.payments = payments;
        this.contributions = contributions;
        this.members = members;
        this.audit = audit;
    }

    // ---------- queries ----------

    @Override
    @Transactional(readOnly = true)
    public List<PaymentView> historyFor(Long contributionId, Long viewerId) {
        Contribution c = contributions.findWithParticipantsById(contributionId)
                .orElseThrow(ContributionNotFoundException::new);
        if (!ContributionAccess.canSee(c, viewerId)) {
            throw new ContributionNotFoundException();
        }
        boolean admin = members.findById(viewerId).map(m -> m.getRole() == Role.ADMIN).orElse(false);
        boolean everyone = admin || c.getVisibility() == Visibility.FULL;

        return payments.findAllForContribution(contributionId).stream()
                .filter(p -> everyone || p.getMember().getId().equals(viewerId))
                .map(PaymentServiceImpl::toView)
                .toList();
    }

    // ---------- admin actions ----------

    @Override
    public Long record(Long actorId, Long contributionId, Long memberId, BigDecimal amount,
                       PaymentMethod method, LocalDate paidOn, String momoReference, String note) {
        Member actor = actor(actorId);
        Contribution c = manageableOpenContribution(contributionId, actor, "This contribution is closed. Payments can no longer be recorded.");

        Payment p = newPayment(c, actor, memberId, amount, method, paidOn, momoReference, note);
        payments.save(p);
        audit.log(actorId, "PAYMENT_RECORDED", "PAYMENT", p.getId(),
                "contributionId", contributionId, "memberId", memberId,
                "amount", p.getAmount(), "method", method.name());
        log.info("Payment {} of {} recorded on contribution {} for member {} by member {}",
                p.getId(), p.getAmount(), contributionId, memberId, actorId);
        return p.getId();
    }

    @Override
    public int recordBulk(Long actorId, Long contributionId, Map<Long, BigDecimal> amounts,
                          PaymentMethod method, LocalDate paidOn) {
        if (amounts == null || amounts.isEmpty()) {
            throw new IllegalArgumentException("Enter an amount for at least one person.");
        }
        Member actor = actor(actorId);
        Contribution c = manageableOpenContribution(contributionId, actor, "This contribution is closed. Payments can no longer be recorded.");

        List<Payment> toSave = new ArrayList<>();
        for (Map.Entry<Long, BigDecimal> entry : amounts.entrySet()) {
            try {
                toSave.add(newPayment(c, actor, entry.getKey(), entry.getValue(), method, paidOn, null, null));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(nameOf(c, entry.getKey()) + ": " + e.getMessage());
            }
        }
        for (Payment saved : payments.saveAll(toSave)) {
            audit.log(actorId, "PAYMENT_RECORDED", "PAYMENT", saved.getId(),
                    "contributionId", contributionId, "memberId", saved.getMember().getId(),
                    "amount", saved.getAmount(), "method", method.name(), "bulk", true);
        }
        log.info("{} payments recorded on contribution {} by member {}", toSave.size(), contributionId, actorId);
        return toSave.size();
    }

    @Override
    public void voidPayment(Long actorId, Long contributionId, Long paymentId, String reason) {
        Member actor = actor(actorId);
        Payment p = payments.findById(paymentId).orElseThrow(ContributionNotFoundException::new);
        Contribution c = p.getContribution();
        if (!c.getId().equals(contributionId)) {
            throw new ContributionNotFoundException();
        }
        ContributionAccess.requireManager(c, actor);
        if (c.getStatus() != ContributionStatus.OPEN) {
            throw new IllegalArgumentException("This contribution is closed and can no longer be changed.");
        }
        if (p.getStatus() == RecordStatus.VOIDED) {
            throw new IllegalArgumentException("This payment is already voided.");
        }
        String why = clean(reason);
        if (why.isEmpty()) {
            throw new IllegalArgumentException("Give a reason for voiding this payment.");
        }
        if (why.length() > MAX_REASON_LENGTH) {
            throw new IllegalArgumentException("The reason can be at most " + MAX_REASON_LENGTH + " characters.");
        }

        p.setStatus(RecordStatus.VOIDED);
        p.setVoidReason(why);
        p.setVoidedBy(actor);
        p.setVoidedAt(Instant.now());
        audit.log(actorId, "PAYMENT_VOIDED", "PAYMENT", paymentId,
                "contributionId", contributionId, "amount", p.getAmount(), "reason", why);
        log.info("Payment {} on contribution {} voided by member {}", paymentId, contributionId, actorId);
    }

    // ---------- internals ----------

    private Payment newPayment(Contribution c, Member actor, Long memberId, BigDecimal amount,
                               PaymentMethod method, LocalDate paidOn, String momoReference, String note) {
        Member member = c.getParticipants().stream()
                .filter(m -> m.getId().equals(memberId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("That member is not part of this contribution."));

        BigDecimal value = amount(amount);
        if (method == null) {
            throw new IllegalArgumentException("Choose how it was paid.");
        }
        LocalDate date = paidOn == null ? LocalDate.now() : paidOn;
        if (date.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("The payment date cannot be in the future.");
        }
        String reference = clean(momoReference);
        if (reference.length() > MAX_REFERENCE_LENGTH) {
            throw new IllegalArgumentException("The reference can be at most " + MAX_REFERENCE_LENGTH + " characters.");
        }
        String noteText = clean(note);
        if (noteText.length() > MAX_NOTE_LENGTH) {
            throw new IllegalArgumentException("The note can be at most " + MAX_NOTE_LENGTH + " characters.");
        }

        Payment p = new Payment();
        p.setContribution(c);
        p.setMember(member);
        p.setAmount(value);
        p.setMethod(method);
        // The column is called momo_reference but holds the bank statement reference too. Cash has none.
        p.setMomoReference(method != PaymentMethod.CASH && !reference.isEmpty() ? reference : null);
        p.setPaidOn(date);
        p.setNote(noteText.isEmpty() ? null : noteText);
        p.setStatus(RecordStatus.ACTIVE);
        p.setRecordedBy(actor);
        return p;
    }

    /** Loads the contribution, checks the actor may manage it, and checks it is still open. */
    private Contribution manageableOpenContribution(Long id, Member actor, String closedMessage) {
        Contribution c = contributions.findWithParticipantsById(id)
                .orElseThrow(ContributionNotFoundException::new);
        ContributionAccess.requireManager(c, actor);
        if (c.getStatus() != ContributionStatus.OPEN) {
            throw new IllegalArgumentException(closedMessage);
        }
        return c;
    }

    private Member actor(Long actorId) {
        return members.findById(actorId).orElseThrow(() -> new IllegalArgumentException("Member not found."));
    }

    private static String nameOf(Contribution c, Long memberId) {
        return c.getParticipants().stream()
                .filter(m -> m.getId().equals(memberId))
                .map(Member::getFullName)
                .findFirst()
                .orElse("Someone");
    }

    private static BigDecimal amount(BigDecimal value) {
        if (value == null) {
            throw new IllegalArgumentException("Enter an amount.");
        }
        if (value.signum() <= 0) {
            throw new IllegalArgumentException("The amount must be more than zero.");
        }
        if (value.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("The amount can have at most 2 decimal places.");
        }
        if (value.compareTo(ContributionService.MAX_AMOUNT) > 0) {
            throw new IllegalArgumentException("The amount cannot be more than 1,000,000.");
        }
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String clean(String raw) {
        return raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
    }

    private static PaymentView toView(Payment p) {
        return new PaymentView(p.getId(), p.getMember().getId(), p.getMember().getFullName(), p.getAmount(),
                methodLabel(p.getMethod()), p.getPaidOn(), p.getMomoReference(), p.getNote(),
                p.getStatus() == RecordStatus.VOIDED, p.getVoidReason(), p.getRecordedBy().getFullName());
    }

    private static String methodLabel(PaymentMethod method) {
        return switch (method) {
            case MOMO -> "MoMo";
            case CASH -> "Cash";
            case BANK -> "Bank";
        };
    }
}