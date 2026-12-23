package com.example.loanportal.loan.service;

import java.math.BigDecimal;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The approval limit, {@code loanportal.approval.manager-limit}: approving an application whose amount is above it
 * needs the Manager role (LP-4 AC-14, D-11).
 *
 * <p>Skeleton (LP-4 task 10): validated at startup from task 13.
 *
 * @param managerLimit the limit in dollars, at most two decimal places
 */
@ConfigurationProperties("loanportal.approval")
public record ApprovalProperties(BigDecimal managerLimit) {
}
