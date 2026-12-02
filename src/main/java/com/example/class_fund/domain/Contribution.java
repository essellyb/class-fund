package com.example.class_fund.domain;


import com.example.class_fund.domain.enums.ContributionStatus;
import com.example.class_fund.domain.enums.ContributionType;
import com.example.class_fund.domain.enums.Visibility;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "contributions")
@Getter
@Setter
@NoArgsConstructor
public class Contribution {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String title;

    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ContributionType type;

    /** Only set for FIXED contributions. */
    @Column(precision = 12, scale = 2)
    private BigDecimal amountPerPerson;

    /** Optional for OPEN contributions. For FIXED, derive it from amountPerPerson x participants. */
    @Column(precision = 12, scale = 2)
    private BigDecimal targetAmount;

    private LocalDate deadline;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Visibility visibility;

    @Column(nullable = false)
    private boolean expensesVisible = true;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ContributionStatus status = ContributionStatus.OPEN;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by")
    private Member createdBy;

    /** Members who can see and take part in this contribution. Everyone else gets a 404. */
    @ManyToMany
    @JoinTable(name = "contribution_participants",
            joinColumns = @JoinColumn(name = "contribution_id"),
            inverseJoinColumns = @JoinColumn(name = "member_id"))
    private Set<Member> participants = new HashSet<>();

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    private Instant closedAt;
}