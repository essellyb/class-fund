package com.example.class_fund.web;

import com.example.class_fund.contribution.service.ContributionService;
import com.example.class_fund.domain.enums.ContributionType;
import com.example.class_fund.domain.enums.Visibility;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * What the new-contribution page posts. Type and visibility are kept as the lowercase
 * strings the page uses ("fixed", "open", "full", "totals") so the form can be shown
 * again with the admin's values when something is wrong.
 */
@Getter
@Setter
public class ContributionForm {

    private String title;
    private String description;
    private String type = "fixed";
    private BigDecimal amountPerPerson;
    private BigDecimal targetAmount;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate deadline;

    private String visibility = "full";
    private List<Long> participantIds = new ArrayList<>();

    public ContributionService.NewContribution toNewContribution() {
        return new ContributionService.NewContribution(title, description, parseType(type),
                amountPerPerson, targetAmount, deadline, parseVisibility(visibility), participantIds);
    }

    public static ContributionType parseType(String value) {
        if ("fixed".equalsIgnoreCase(value)) return ContributionType.FIXED;
        if ("open".equalsIgnoreCase(value)) return ContributionType.OPEN;
        return null;
    }

    public static Visibility parseVisibility(String value) {
        if ("full".equalsIgnoreCase(value)) return Visibility.FULL;
        if ("totals".equalsIgnoreCase(value)) return Visibility.TOTALS_ONLY;
        return null;
    }
}