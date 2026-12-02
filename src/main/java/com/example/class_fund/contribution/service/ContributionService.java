package com.example.class_fund.contribution.service;

import com.example.class_fund.audit.service.AuditService;
import com.example.class_fund.contribution.repository.ContributionRepository;
import com.example.class_fund.domain.Contribution;
import com.example.class_fund.domain.Member;
import com.example.class_fund.domain.enums.ContributionStatus;
import com.example.class_fund.domain.enums.ContributionType;
import com.example.class_fund.domain.enums.MemberStatus;
import com.example.class_fund.domain.enums.Role;
import com.example.class_fund.domain.enums.Visibility;
import com.example.class_fund.member.repository.MemberRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Contributions: creating them, listing them, and showing them to a viewer.
 * Creating, changing settings and closing need an admin (SecurityConfig and a check here).
 * Who can see a contribution is decided by ContributionAccess: its creator and its participants.
 * Everything a viewer can see goes through the visibility rules here, because the
 * member_contribution_totals view is not filtered by viewer.
 */
@Service
@Transactional
public class ContributionService {

    public static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000");
    private static final int MAX_TITLE_LENGTH = 120;
    private static final int MAX_DESCRIPTION_LENGTH = 1000;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final Comparator<Member> BY_NAME = Comparator.comparing(Member::getFullName, String.CASE_INSENSITIVE_ORDER);
    private static final Logger log = LoggerFactory.getLogger(ContributionService.class);

    // ---------- input ----------

    public record NewContribution(String title,
                                  String description,
                                  ContributionType type,
                                  BigDecimal amountPerPerson,
                                  BigDecimal targetAmount,
                                  LocalDate deadline,
                                  Visibility visibility,
                                  Collection<Long> participantIds) {}

    public record Settings(Visibility visibility,
                           LocalDate deadline,
                           boolean expensesVisible,
                           Collection<Long> participantIds) {}

    // ---------- output (plain records, because open-in-view is off and templates cannot lazy-load) ----------

    public record MemberOption(Long id, String fullName, boolean disabled) {}

    public record Summary(Long id,
                          String title,
                          ContributionType type,
                          ContributionStatus status,
                          BigDecimal amountPerPerson,
                          BigDecimal targetAmount,
                          LocalDate deadline,
                          BigDecimal collected,
                          int participantCount,
                          int settledCount,
                          int percent) {

        /** fixed, open or closed. Used for the filter chips and the badge colour. */
        public String getKind() {
            if (status == ContributionStatus.CLOSED) return "closed";
            return type == ContributionType.FIXED ? "fixed" : "open";
        }

        public String getKindLabel() {
            if (status == ContributionStatus.CLOSED) return "Closed";
            return type == ContributionType.FIXED ? "Fixed" : "Open";
        }
    }

    public record Listing(List<Summary> items, BigDecimal collected, long openCount) {}

    public record Row(Long memberId,
                      String name,
                      BigDecimal paid,
                      BigDecimal balance,
                      String filter,
                      String label) {}

    public record Detail(Long id,
                         String title,
                         String description,
                         ContributionType type,
                         ContributionStatus status,
                         Visibility visibility,
                         boolean expensesVisible,
                         BigDecimal amountPerPerson,
                         BigDecimal targetAmount,
                         LocalDate deadline,
                         BigDecimal collected,
                         int participantCount,
                         int settledCount,
                         int percent,
                         boolean canSeeEveryone,
                         List<Row> rows,
                         Set<Long> participantIds) {

        public String getKind() {
            if (status == ContributionStatus.CLOSED) return "closed";
            return type == ContributionType.FIXED ? "fixed" : "open";
        }

        public String getKindLabel() {
            if (status == ContributionStatus.CLOSED) return "Closed";
            return type == ContributionType.FIXED ? "Fixed" : "Open";
        }
    }

    private record Totals(BigDecimal collected, int participants, int settled) {
        static final Totals EMPTY = new Totals(BigDecimal.ZERO, 0, 0);
    }

    private record MemberTotals(BigDecimal owed, BigDecimal paid, String status) {}

    // ---------- dependencies ----------

    private final ContributionRepository contributions;
    private final MemberRepository members;
    private final AuditService audit;

    public ContributionService(ContributionRepository contributions, MemberRepository members, AuditService audit) {
        this.contributions = contributions;
        this.members = members;
        this.audit = audit;
    }

    // ---------- queries ----------

    /** Contributions the viewer created or takes part in. An admin who was left out does not see it. */
    @Transactional(readOnly = true)
    public Listing listFor(Long viewerId) {
        List<Contribution> found = contributions.findAllVisibleTo(viewerId);
        if (found.isEmpty()) {
            return new Listing(List.of(), BigDecimal.ZERO, 0);
        }

        List<Long> ids = found.stream().map(Contribution::getId).toList();
        Map<Long, Totals> totals = totalsByContribution(ids);

        List<Summary> items = new ArrayList<>();
        BigDecimal collected = BigDecimal.ZERO;
        long open = 0;
        for (Contribution c : found) {
            Totals t = totals.getOrDefault(c.getId(), Totals.EMPTY);
            collected = collected.add(t.collected());
            if (c.getStatus() == ContributionStatus.OPEN) open++;
            items.add(new Summary(c.getId(), c.getTitle(), c.getType(), c.getStatus(),
                    c.getAmountPerPerson(), c.getTargetAmount(), c.getDeadline(),
                    t.collected(), t.participants(), t.settled(),
                    percent(t.collected(), c.getTargetAmount())));
        }
        return new Listing(items, collected, open);
    }

    @Transactional(readOnly = true)
    public Detail getDetail(Long id, Long viewerId) {
        Member viewer = members.findById(viewerId).orElseThrow(ContributionNotFoundException::new);
        boolean admin = viewer.getRole() == Role.ADMIN;
        Contribution c = findVisible(id, viewerId);

        Map<Long, MemberTotals> totalsByMember = new HashMap<>();
        for (Object[] row : contributions.findTotalsRows(id)) {
            totalsByMember.put(((Number) row[0]).longValue(),
                    new MemberTotals(decimal(row[1]), decimal(row[2]), String.valueOf(row[3])));
        }

        // Totals are visible to every participant. Individual rows depend on the contribution's visibility.
        boolean canSeeEveryone = admin || c.getVisibility() == Visibility.FULL;

        List<Member> participants = c.getParticipants().stream().sorted(BY_NAME).toList();
        BigDecimal collected = BigDecimal.ZERO;
        int settled = 0;
        List<Row> rows = new ArrayList<>();

        for (Member m : participants) {
            MemberTotals t = totalsByMember.get(m.getId());
            BigDecimal owed = t != null ? t.owed() : c.getAmountPerPerson();
            BigDecimal paid = t != null && t.paid() != null ? t.paid() : BigDecimal.ZERO;
            String status = t != null ? t.status() : (c.getType() == ContributionType.FIXED ? "UNPAID" : "NOT_GIVEN");

            collected = collected.add(paid);
            String filter = filterOf(status);
            if ("full".equals(filter)) settled++;

            if (canSeeEveryone || m.getId().equals(viewerId)) {
                BigDecimal balance = owed == null ? BigDecimal.ZERO : owed.subtract(paid).max(BigDecimal.ZERO);
                rows.add(new Row(m.getId(), m.getFullName(), paid, balance, filter, labelOf(status)));
            }
        }

        Set<Long> participantIds = admin
                ? participants.stream().map(Member::getId).collect(Collectors.toSet())
                : Set.of();

        return new Detail(c.getId(), c.getTitle(), c.getDescription(), c.getType(), c.getStatus(),
                c.getVisibility(), c.isExpensesVisible(), c.getAmountPerPerson(), c.getTargetAmount(),
                c.getDeadline(), collected, participants.size(), settled,
                percent(collected, c.getTargetAmount()), canSeeEveryone, rows, participantIds);
    }

    /**
     * Members the admin can pick as participants. Disabled members are left out,
     * unless they already take part (so saving settings does not silently drop them).
     */
    @Transactional(readOnly = true)
    public List<MemberOption> selectableMembers(Collection<Long> alreadyIn) {
        Set<Long> keep = alreadyIn == null ? Set.of() : new HashSet<>(alreadyIn);
        return members.findAllByOrderByFullNameAsc().stream()
                .filter(m -> m.getStatus() != MemberStatus.DISABLED || keep.contains(m.getId()))
                .map(m -> new MemberOption(m.getId(), m.getFullName(), m.getStatus() == MemberStatus.DISABLED))
                .toList();
    }

    // ---------- admin actions ----------

    public Long create(Long actorId, NewContribution in) {
        Member actor = members.findById(actorId)
                .orElseThrow(() -> new IllegalArgumentException("Member not found."));
        ContributionAccess.requireActiveAdmin(actor);

        String title = clean(in.title());
        if (title.isEmpty()) {
            throw new IllegalArgumentException("Give the contribution a title.");
        }
        if (title.length() > MAX_TITLE_LENGTH) {
            throw new IllegalArgumentException("The title can be at most " + MAX_TITLE_LENGTH + " characters.");
        }
        String description = clean(in.description());
        if (description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new IllegalArgumentException("The purpose can be at most " + MAX_DESCRIPTION_LENGTH + " characters.");
        }
        if (in.type() == null) {
            throw new IllegalArgumentException("Choose a type: fixed or open.");
        }
        if (in.visibility() == null) {
            throw new IllegalArgumentException("Choose what members can see.");
        }
        if (in.deadline() != null && in.deadline().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("The deadline cannot be in the past.");
        }

        Set<Member> participants = resolveParticipants(in.participantIds(), Set.of());

        BigDecimal amountPerPerson = null;
        BigDecimal target = null;
        if (in.type() == ContributionType.FIXED) {
            amountPerPerson = money(in.amountPerPerson(), "Amount per person");
            target = amountPerPerson.multiply(BigDecimal.valueOf(participants.size()));
        } else if (in.targetAmount() != null) {
            target = money(in.targetAmount(), "Target");
        }

        Contribution c = new Contribution();
        c.setTitle(title);
        c.setDescription(description.isEmpty() ? null : description);
        c.setType(in.type());
        c.setAmountPerPerson(amountPerPerson);
        c.setTargetAmount(target);
        c.setDeadline(in.deadline());
        c.setVisibility(in.visibility());
        c.setStatus(ContributionStatus.OPEN);
        c.setCreatedBy(actor);
        c.getParticipants().addAll(participants);
        contributions.save(c);

        audit.log(actorId, "CONTRIBUTION_CREATED", "CONTRIBUTION", c.getId(),
                "title", title, "type", in.type().name(), "participants", participants.size(),
                "creatorIncluded", participants.contains(actor));
        log.info("Contribution {} created by member {} with {} participants", c.getId(), actorId, participants.size());
        return c.getId();
    }

    public void updateSettings(Long actorId, Long id, Settings in) {
        Member actor = members.findById(actorId)
                .orElseThrow(() -> new IllegalArgumentException("Member not found."));
        Contribution c = contributions.findWithParticipantsById(id)
                .orElseThrow(ContributionNotFoundException::new);
        ContributionAccess.requireManager(c, actor);
        requireOpen(c);

        if (in.visibility() == null) {
            throw new IllegalArgumentException("Choose what members can see.");
        }
        LocalDate deadline = in.deadline();
        if (deadline != null && !Objects.equals(deadline, c.getDeadline()) && deadline.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("The deadline cannot be in the past.");
        }

        Set<Long> currentIds = c.getParticipants().stream().map(Member::getId).collect(Collectors.toSet());
        Set<Member> next = resolveParticipants(in.participantIds(), currentIds);
        Set<Long> nextIds = next.stream().map(Member::getId).collect(Collectors.toSet());

        // A member with payments on record stays a participant. The database enforces this too.
        for (Member m : c.getParticipants()) {
            if (!nextIds.contains(m.getId()) && contributions.countPaymentsFor(c.getId(), m.getId()) > 0) {
                throw new IllegalArgumentException(m.getFullName() + " has payments on record and cannot be removed.");
            }
        }

        c.setVisibility(in.visibility());
        c.setDeadline(deadline);
        c.setExpensesVisible(in.expensesVisible());
        c.getParticipants().removeIf(m -> !nextIds.contains(m.getId()));
        c.getParticipants().addAll(next);

        // FIXED target always follows the number of participants.
        if (c.getType() == ContributionType.FIXED) {
            c.setTargetAmount(c.getAmountPerPerson().multiply(BigDecimal.valueOf(nextIds.size())));
        }

        audit.log(actorId, "CONTRIBUTION_SETTINGS_CHANGED", "CONTRIBUTION", c.getId(),
                "visibility", in.visibility().name(), "expensesVisible", in.expensesVisible(),
                "participants", nextIds.size());
    }

    public void close(Long actorId, Long id) {
        Member actor = members.findById(actorId)
                .orElseThrow(() -> new IllegalArgumentException("Member not found."));
        Contribution c = contributions.findWithParticipantsById(id)
                .orElseThrow(ContributionNotFoundException::new);
        ContributionAccess.requireManager(c, actor);
        requireOpen(c);
        c.setStatus(ContributionStatus.CLOSED);
        c.setClosedAt(Instant.now());
        audit.log(actorId, "CONTRIBUTION_CLOSED", "CONTRIBUTION", c.getId());
        log.info("Contribution {} closed", id);
    }

    // ---------- internals ----------

    private Contribution findVisible(Long id, Long viewerId) {
        Contribution c = contributions.findWithParticipantsById(id)
                .orElseThrow(ContributionNotFoundException::new);
        if (!ContributionAccess.canSee(c, viewerId)) {
            throw new ContributionNotFoundException();
        }
        return c;
    }

    private static void requireOpen(Contribution c) {
        if (c.getStatus() != ContributionStatus.OPEN) {
            throw new IllegalArgumentException("This contribution is closed and can no longer be changed.");
        }
    }

    /** Loads the picked members. A disabled member can only be kept if they were already a participant. */
    private Set<Member> resolveParticipants(Collection<Long> ids, Set<Long> alreadyIn) {
        if (ids == null || ids.isEmpty()) {
            throw new IllegalArgumentException("Select at least one participant.");
        }
        Set<Long> wanted = new HashSet<>(ids);
        List<Member> found = members.findAllById(wanted);
        if (found.size() != wanted.size()) {
            throw new IllegalArgumentException("One of the selected members no longer exists.");
        }
        for (Member m : found) {
            if (m.getStatus() == MemberStatus.DISABLED && !alreadyIn.contains(m.getId())) {
                throw new IllegalArgumentException(m.getFullName() + " is disabled and cannot be added.");
            }
        }
        return new HashSet<>(found);
    }

    private Map<Long, Totals> totalsByContribution(Collection<Long> ids) {
        Map<Long, Totals> result = new HashMap<>();
        for (Object[] row : contributions.findTotalsSummaryRows(ids)) {
            result.put(((Number) row[0]).longValue(),
                    new Totals(decimal(row[1]), ((Number) row[2]).intValue(), ((Number) row[3]).intValue()));
        }
        return result;
    }

    private static BigDecimal money(BigDecimal value, String label) {
        if (value == null) {
            throw new IllegalArgumentException(label + " is required.");
        }
        if (value.signum() <= 0) {
            throw new IllegalArgumentException(label + " must be more than zero.");
        }
        if (value.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException(label + " can have at most 2 decimal places.");
        }
        if (value.compareTo(MAX_AMOUNT) > 0) {
            throw new IllegalArgumentException(label + " cannot be more than 1,000,000.");
        }
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static int percent(BigDecimal collected, BigDecimal target) {
        if (target == null || target.signum() <= 0) return 0;
        return collected.multiply(HUNDRED).divide(target, 0, RoundingMode.DOWN).min(HUNDRED).intValue();
    }

    private static String clean(String raw) {
        return raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
    }

    private static BigDecimal decimal(Object value) {
        if (value == null) return null;
        return value instanceof BigDecimal b ? b : new BigDecimal(value.toString());
    }

    /** Groups the view's payment_status values into the three chips the page shows. */
    private static String filterOf(String status) {
        return switch (status) {
            case "PARTIAL" -> "partial";
            case "FULL", "OVERPAID", "GIVEN" -> "full";
            default -> "unpaid";
        };
    }

    private static String labelOf(String status) {
        return switch (status) {
            case "UNPAID" -> "Unpaid";
            case "PARTIAL" -> "Partial";
            case "FULL" -> "Paid";
            case "OVERPAID" -> "Overpaid";
            case "GIVEN" -> "Given";
            case "NOT_GIVEN" -> "Not given";
            default -> status;
        };
    }
}