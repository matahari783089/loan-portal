package com.example.loanportal.loan.repository;

import com.example.loanportal.loan.entity.LoanApplication;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LoanApplicationRepository extends JpaRepository<LoanApplication, Long> {

}
