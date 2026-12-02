package com.example.class_fund.web;

import com.example.class_fund.domain.enums.PaymentMethod;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** What the bulk sheet posts: one amount box per participant (amounts[memberId]), blank boxes are skipped. */
@Getter
@Setter
public class BulkPaymentForm {

    private Map<Long, BigDecimal> amounts = new LinkedHashMap<>();
    private PaymentMethod method;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate paidOn;

    public Map<Long, BigDecimal> filledAmounts() {
        Map<Long, BigDecimal> filled = new LinkedHashMap<>(amounts);
        filled.values().removeIf(Objects::isNull);
        return filled;
    }
}