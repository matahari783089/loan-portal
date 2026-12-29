package com.example.loanportal.loan.mapper;

import com.example.loanportal.api.model.Household;
import com.example.loanportal.loan.entity.AssetType;
import com.example.loanportal.loan.entity.Employment;
import com.example.loanportal.loan.entity.ExistingLoanType;
import com.example.loanportal.loan.entity.ExpenseType;
import com.example.loanportal.loan.entity.FinancialDetails;
import com.example.loanportal.loan.entity.IncomeType;
import com.example.loanportal.loan.entity.PaymentFrequency;
import com.example.loanportal.loan.entity.Region;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Maps financial details between the entity and the REST model generated from {@code api.yml} (LP-20). The enums are
 * matched by constant name, so one missing on either side is a compile error.
 */
@Mapper(componentModel = "spring")
public interface FinancialDetailsMapper {

	@Mapping(target = "household", source = "entity")
	com.example.loanportal.api.model.FinancialDetails toResponse(FinancialDetails entity);

	Household toHousehold(FinancialDetails entity);

	/** Adds every declared entry to the entity, which owns its lists and takes them only one by one (D-2). */
	default void addEntries(com.example.loanportal.api.model.FinancialDetails details, FinancialDetails entity) {
		details.getIncomes().forEach(income -> entity.addIncome(toEntity(income.getType()), income.getAmount(),
				toEntity(income.getFrequency())));
		details.getExpenses().forEach(expense -> entity.addExpense(toEntity(expense.getType()), expense.getAmount(),
				toEntity(expense.getFrequency())));
		details.getLoans().forEach(loan -> entity.addLoan(toEntity(loan.getType()), loan.getBalance(),
				loan.getRepayment(), toEntity(loan.getFrequency())));
		details.getCreditCards().forEach(card -> entity.addCreditCard(card.getLimit()));
		details.getAssets().forEach(asset -> entity.addAsset(toEntity(asset.getType()), asset.getValue()));
	}

	Region toEntity(com.example.loanportal.api.model.Region region);

	Employment toEntity(com.example.loanportal.api.model.Employment employment);

	IncomeType toEntity(com.example.loanportal.api.model.IncomeType type);

	ExpenseType toEntity(com.example.loanportal.api.model.ExpenseType type);

	ExistingLoanType toEntity(com.example.loanportal.api.model.ExistingLoanType type);

	AssetType toEntity(com.example.loanportal.api.model.AssetType type);

	PaymentFrequency toEntity(com.example.loanportal.api.model.PaymentFrequency frequency);

}
