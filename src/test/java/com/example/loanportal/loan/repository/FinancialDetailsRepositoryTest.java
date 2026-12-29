package com.example.loanportal.loan.repository;

import java.math.BigDecimal;
import java.time.Instant;

import com.example.loanportal.loan.entity.AssetType;
import com.example.loanportal.loan.entity.Employment;
import com.example.loanportal.loan.entity.ExistingLoanType;
import com.example.loanportal.loan.entity.ExpenseType;
import com.example.loanportal.loan.entity.FinancialAsset;
import com.example.loanportal.loan.entity.FinancialCreditCard;
import com.example.loanportal.loan.entity.FinancialDetails;
import com.example.loanportal.loan.entity.FinancialExpense;
import com.example.loanportal.loan.entity.FinancialIncome;
import com.example.loanportal.loan.entity.FinancialLoan;
import com.example.loanportal.loan.entity.IncomeType;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.entity.PaymentFrequency;
import com.example.loanportal.loan.entity.Region;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * Financial details stored on a real PostgreSQL (LP-20 D-2, D-5), on the schema the Flyway migrations make. Docker must
 * be running. Never {@code create-drop}: see {@link LoanApplicationRepositoryTest}.
 */
@DataJpaTest
@Testcontainers
class FinancialDetailsRepositoryTest {

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

	@Autowired
	private FinancialDetailsRepository repository;

	@Autowired
	private TestEntityManager entityManager;

	@Test
	@DisplayName("LP-20 TC-1.2 W-1 is stored and loaded with every field and entry as recorded, in order")
	void storesAndLoadsEveryField() {
		Long applicationId = draft();
		this.repository.save(w1(applicationId));
		flushAndClear();

		FinancialDetails found = this.repository.findByLoanApplicationId(applicationId).orElseThrow();

		assertThat(found.getAdults()).isEqualTo(2);
		assertThat(found.getDependants()).isEqualTo(1);
		assertThat(found.getRegion()).isEqualTo(Region.NSW);
		assertThat(found.getEmployment()).isEqualTo(Employment.FULL_TIME);
		// isEqualTo inside tuple() compares the scale too: 3500 was recorded, 3500.00 is stored.
		assertThat(found.getIncomes())
			.extracting(FinancialIncome::getType, FinancialIncome::getAmount, FinancialIncome::getFrequency)
			.containsExactly(tuple(IncomeType.SALARY, new BigDecimal("3500.00"), PaymentFrequency.FORTNIGHTLY),
					tuple(IncomeType.RENTAL, new BigDecimal("450.50"), PaymentFrequency.WEEKLY));
		assertThat(found.getExpenses())
			.extracting(FinancialExpense::getType, FinancialExpense::getAmount, FinancialExpense::getFrequency)
			.containsExactly(tuple(ExpenseType.GROCERIES, new BigDecimal("280.50"), PaymentFrequency.WEEKLY));
		assertThat(found.getLoans())
			.extracting(FinancialLoan::getType, FinancialLoan::getBalance, FinancialLoan::getRepayment,
					FinancialLoan::getFrequency)
			.containsExactly(tuple(ExistingLoanType.CAR_LOAN, new BigDecimal("12000.00"), new BigDecimal("410.35"),
					PaymentFrequency.MONTHLY));
		assertThat(found.getCreditCards()).extracting(FinancialCreditCard::getLimit)
			.containsExactly(new BigDecimal("5000.00"));
		assertThat(found.getAssets()).extracting(FinancialAsset::getType, FinancialAsset::getValue)
			.containsExactly(tuple(AssetType.SAVINGS, new BigDecimal("18250.75")));
	}

	@Test
	@DisplayName("LP-20 TC-2.2 W-2 replaces W-1's rows: one income row is left and no card rows")
	void replacingDeletesTheOldRows() {
		Long applicationId = draft();
		this.repository.save(w1(applicationId));
		flushAndClear();

		FinancialDetails details = this.repository.findByLoanApplicationId(applicationId).orElseThrow();
		details.redeclare(2, 1, Region.NSW, Employment.FULL_TIME);
		details.addIncome(IncomeType.RENTAL, new BigDecimal("450.50"), PaymentFrequency.WEEKLY);
		details.addExpense(ExpenseType.GROCERIES, new BigDecimal("280.50"), PaymentFrequency.WEEKLY);
		details.addLoan(ExistingLoanType.CAR_LOAN, new BigDecimal("12000.00"), new BigDecimal("410.35"),
				PaymentFrequency.MONTHLY);
		details.addAsset(AssetType.SAVINGS, new BigDecimal("18250.75"));
		flushAndClear();

		assertThat(rows("financial_details")).isEqualTo(1);
		assertThat(rows("financial_income")).isEqualTo(1);
		assertThat(rows("financial_expense")).isEqualTo(1);
		assertThat(rows("financial_loan")).isEqualTo(1);
		assertThat(rows("financial_credit_card")).isZero();
		assertThat(rows("financial_asset")).isEqualTo(1);
		assertThat(this.repository.findByLoanApplicationId(applicationId).orElseThrow().getIncomes())
			.extracting(FinancialIncome::getType)
			.containsExactly(IncomeType.RENTAL);
	}

	/** The worked example W-1, with the amounts as the request writes them. */
	private static FinancialDetails w1(Long applicationId) {
		FinancialDetails details = new FinancialDetails(applicationId, 2, 1, Region.NSW, Employment.FULL_TIME);
		details.addIncome(IncomeType.SALARY, new BigDecimal("3500"), PaymentFrequency.FORTNIGHTLY);
		details.addIncome(IncomeType.RENTAL, new BigDecimal("450.5"), PaymentFrequency.WEEKLY);
		details.addExpense(ExpenseType.GROCERIES, new BigDecimal("280.50"), PaymentFrequency.WEEKLY);
		details.addLoan(ExistingLoanType.CAR_LOAN, new BigDecimal("12000"), new BigDecimal("410.35"),
				PaymentFrequency.MONTHLY);
		details.addCreditCard(new BigDecimal("5000"));
		details.addAsset(AssetType.SAVINGS, new BigDecimal("18250.75"));
		return details;
	}

	private Long draft() {
		return this.entityManager.persistAndFlush(new LoanApplication("Ada King", "ada@example.com",
				new BigDecimal("15000.00"), 36, LoanStatus.DRAFT, Instant.parse("2026-12-29T00:00:00Z"))).getId();
	}

	/** Writes to PostgreSQL and drops the cached entities, so the next read really queries the database. */
	private void flushAndClear() {
		this.entityManager.flush();
		this.entityManager.clear();
	}

	/** Each test rolls back, so a table holds only the rows of the test that is running. */
	private long rows(String table) {
		return ((Number) this.entityManager.getEntityManager()
			.createNativeQuery("SELECT COUNT(*) FROM " + table)
			.getSingleResult()).longValue();
	}

}
