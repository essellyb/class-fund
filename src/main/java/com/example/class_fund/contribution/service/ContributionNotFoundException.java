package com.example.class_fund.contribution.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Thrown both when a contribution does not exist and when the viewer is not a participant.
 * The two cases look identical on purpose, so a member cannot probe for contributions they are excluded from.
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class ContributionNotFoundException extends RuntimeException {

    public ContributionNotFoundException() {
        super("Contribution not found.");
    }
}