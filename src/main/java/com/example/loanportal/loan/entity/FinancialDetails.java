package com.example.loanportal.loan.entity;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;

/**
 * What an applicant declares on a loan application (LP-20 part 1). An aggregate of its own that names its application
 * by ID: a one-to-one relation from the application can't be lazy, so listing applications would load the details of
 * each (D-2, ADR 0009). It owns its five lists, whose entries are read in ID order, the order they were recorded in.
 */
@Entity
public class FinancialDetails {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false, unique = true)
	private Long loanApplicationId;

	@Column(nullable = false)
	private int adults;

	@Column(nullable = false)
	private int dependants;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Region region;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Employment employment;

	@OneToMany(mappedBy = "financialDetails", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id")
	private List<FinancialIncome> incomes = new ArrayList<>();

	@OneToMany(mappedBy = "financialDetails", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id")
	private List<FinancialExpense> expenses = new ArrayList<>();

	@OneToMany(mappedBy = "financialDetails", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id")
	private List<FinancialLoan> loans = new ArrayList<>();

	@OneToMany(mappedBy = "financialDetails", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id")
	private List<FinancialCreditCard> creditCards = new ArrayList<>();

	@OneToMany(mappedBy = "financialDetails", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id")
	private List<FinancialAsset> assets = new ArrayList<>();

	protected FinancialDetails() {
	}

	/** Details with empty lists; the entries are added one by one. */
	public FinancialDetails(Long loanApplicationId, int adults, int dependants, Region region, Employment employment) {
		this.loanApplicationId = loanApplicationId;
		this.adults = adults;
		this.dependants = dependants;
		this.region = region;
		this.employment = employment;
	}

	/** Starts the details again, as a new recording replaces all of them (AC-2): the entries are removed. */
	public void redeclare(int adults, int dependants, Region region, Employment employment) {
		this.adults = adults;
		this.dependants = dependants;
		this.region = region;
		this.employment = employment;
		this.incomes.clear();
		this.expenses.clear();
		this.loans.clear();
		this.creditCards.clear();
		this.assets.clear();
	}

	/** The same details for another application, as rows of their own (AC-20, D-11). */
	public FinancialDetails copyTo(Long otherApplicationId) {
		FinancialDetails copy = new FinancialDetails(otherApplicationId, this.adults, this.dependants, this.region,
				this.employment);
		this.incomes.forEach(income -> copy.addIncome(income.getType(), income.getAmount(), income.getFrequency()));
		this.expenses.forEach(
				expense -> copy.addExpense(expense.getType(), expense.getAmount(), expense.getFrequency()));
		this.loans.forEach(loan -> copy.addLoan(loan.getType(), loan.getBalance(), loan.getRepayment(),
				loan.getFrequency()));
		this.creditCards.forEach(card -> copy.addCreditCard(card.getLimit()));
		this.assets.forEach(asset -> copy.addAsset(asset.getType(), asset.getValue()));
		return copy;
	}

	public void addIncome(IncomeType type, BigDecimal amount, PaymentFrequency frequency) {
		this.incomes.add(new FinancialIncome(this, type, amount, frequency));
	}

	public void addExpense(ExpenseType type, BigDecimal amount, PaymentFrequency frequency) {
		this.expenses.add(new FinancialExpense(this, type, amount, frequency));
	}

	public void addLoan(ExistingLoanType type, BigDecimal balance, BigDecimal repayment, PaymentFrequency frequency) {
		this.loans.add(new FinancialLoan(this, type, balance, repayment, frequency));
	}

	public void addCreditCard(BigDecimal limit) {
		this.creditCards.add(new FinancialCreditCard(this, limit));
	}

	public void addAsset(AssetType type, BigDecimal value) {
		this.assets.add(new FinancialAsset(this, type, value));
	}

	public Long getId() {
		return this.id;
	}

	public Long getLoanApplicationId() {
		return this.loanApplicationId;
	}

	public int getAdults() {
		return this.adults;
	}

	public int getDependants() {
		return this.dependants;
	}

	public Region getRegion() {
		return this.region;
	}

	public Employment getEmployment() {
		return this.employment;
	}

	public List<FinancialIncome> getIncomes() {
		return Collections.unmodifiableList(this.incomes);
	}

	public List<FinancialExpense> getExpenses() {
		return Collections.unmodifiableList(this.expenses);
	}

	public List<FinancialLoan> getLoans() {
		return Collections.unmodifiableList(this.loans);
	}

	public List<FinancialCreditCard> getCreditCards() {
		return Collections.unmodifiableList(this.creditCards);
	}

	public List<FinancialAsset> getAssets() {
		return Collections.unmodifiableList(this.assets);
	}

}
