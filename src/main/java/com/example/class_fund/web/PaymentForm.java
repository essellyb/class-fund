package com.example.class_fund.web;

import com.example.class_fund.domain.enums.PaymentMethod;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

/** What the record-payment sheet posts. Validation lives in the service. */
@Getter
@Setter
public class PaymentForm {

    private Long memberId;
    private BigDecimal amount;
    private PaymentMethod method;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate paidOn;

    private String momoReference;
    private String note;
}