package com.example.loanportal.loan.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.function.Supplier;

import com.example.loanportal.FinancialDetailsExamples;
import com.example.loanportal.api.model.Asset;
import com.example.loanportal.api.model.AssetType;
import com.example.loanportal.api.model.CreditCard;
import com.example.loanportal.api.model.Employment;
import com.example.loanportal.api.model.ExistingLoan;
import com.example.loanportal.api.model.ExistingLoanType;
import com.example.loanportal.api.model.Expense;
import com.example.loanportal.api.model.ExpenseType;
import com.example.loanportal.api.model.FinancialDetails;
import com.example.loanportal.api.model.Household;
import com.example.loanportal.api.model.Income;
import com.example.loanportal.api.model.IncomeType;
import com.example.loanportal.api.model.PaymentFrequency;
import com.example.loanportal.api.model.Region;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.exception.FinancialDetailsNotFoundException;
import com.example.loanportal.loan.exception.LoanApplicationNotEditableException;
import com.example.loanportal.loan.exception.LoanApplicationNotFoundException;
import com.example.loanportal.loan.mapper.FinancialDetailsMapper;
import com.example.loanportal.loan.repository.FinancialDetailsRepository;
import com.example.loanportal.loan.repository.LoanApplicationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

/**
 * LP-20's rules for recording and reading financial details. The repository mock keeps the last details saved, so a
 * test reads back what it recorded; storing them for real is {@code FinancialDetailsRepositoryTest}'s.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FinancialDetailsServiceTest {

	private static final Instant CREATED = Instant.parse("2026-12-01T00:00:00Z");

	private static final Instant NOW = Instant.parse("2026-12-29T00:00:00Z");

	private static final long SEED = 20L;

	private static final int RANDOM_DETAILS = 300;

	@Mock
	private LoanApplicationRepository applications;

	@Mock
	private FinancialDetailsRepository repository;

	private com.example.loanportal.loan.entity.FinancialDetails stored;

	private FinancialDetailsService service;

	@BeforeEach
	void setUp() {
		this.service = new FinancialDetailsService(this.applications, this.repository,
				Mappers.getMapper(FinancialDetailsMapper.class), Clock.fixed(NOW, ZoneOffset.UTC));
		given(this.repository.save(any())).willAnswer(call -> this.stored = call.getArgument(0));
		given(this.repository.findByLoanApplicationId(1L)).willAnswer(call -> Optional.ofNullable(this.stored));
	}

	@Test
	@DisplayName("LP-20 TC-1.1 W-1 The first recording stores the details for the application and says they are new")
	void recordsForTheFirstTime() {
		application(LoanStatus.DRAFT);

		FinancialDetailsResult result = this.service.replace(1L, details(FinancialDetailsExamples.W1_REQUEST));

		assertThat(result.created()).isTrue();
		// Equal details have equal scales too, so 3500 must have become 3500.00.
		assertThat(result.details()).isEqualTo(details(FinancialDetailsExamples.W1_ANSWER));
		assertThat(this.stored.getLoanApplicationId()).isEqualTo(1L);
		assertThat(this.service.get(1L)).isEqualTo(result.details());
	}

	@Test
	@DisplayName("LP-20 TC-1.3 W-12 Nothing to declare is stored as empty lists")
	void recordsEmptyLists() {
		application(LoanStatus.DRAFT);

		assertThat(this.service.replace(1L, details(FinancialDetailsExamples.W12)).details())
			.isEqualTo(details(FinancialDetailsExamples.W12));
	}

	@Test
	@DisplayName("LP-20 TC-2.1 W-2 A second recording replaces every part of the first, and says it isn't new")
	void replacesEverything() {
		application(LoanStatus.DRAFT);
		this.service.replace(1L, details(FinancialDetailsExamples.W1_REQUEST));

		FinancialDetailsResult result = this.service.replace(1L, details(FinancialDetailsExamples.W2));

		assertThat(result.created()).isFalse();
		assertThat(result.details()).isEqualTo(details(FinancialDetailsExamples.W2));
		assertThat(this.service.get(1L)).isEqualTo(details(FinancialDetailsExamples.W2));

		this.service.replace(1L, details(FinancialDetailsExamples.W12));
		assertThat(this.service.get(1L)).as("household and employment too")
			.isEqualTo(details(FinancialDetailsExamples.W12));
	}

	@Test
	@DisplayName("LP-20 TC-3.1 W-3 Recording for a Submitted application is refused, naming its status, and changes nothing")
	void refusesASubmittedApplication() {
		LoanApplication application = application(LoanStatus.DRAFT);
		this.service.replace(1L, details(FinancialDetailsExamples.W1_REQUEST));
		application.changeStatus(LoanStatus.SUBMITTED, NOW);

		assertThatThrownBy(() -> this.service.replace(1L, details(FinancialDetailsExamples.W2)))
			.isInstanceOf(LoanApplicationNotEditableException.class)
			.hasMessageContaining("Loan application 1 is SUBMITTED and can no longer be changed");

		assertThat(this.service.get(1L)).isEqualTo(details(FinancialDetailsExamples.W1_ANSWER));
	}

	@Test
	@DisplayName("LP-20 TC-4.1 Recording for an application that doesn't exist is refused, and stores nothing")
	void refusesAnUnknownApplication() {
		assertThatThrownBy(() -> this.service.replace(999L, details(FinancialDetailsExamples.W1_REQUEST)))
			.isInstanceOf(LoanApplicationNotFoundException.class)
			.hasMessageContaining("No loan application with id 999");

		assertThat(this.stored).isNull();
	}

	@Test
	@DisplayName("LP-20 AC-5 Recording sets the last change to now, even after a clock that ran fast had put it in the future")
	void recordingAfterTheClockWasCorrected() {
		LoanApplication application = application(LoanStatus.DRAFT);
		application.changeStatus(LoanStatus.DRAFT, NOW.plus(1, ChronoUnit.DAYS));

		this.service.replace(1L, details(FinancialDetailsExamples.W1_REQUEST));

		assertThat(application.getLastChangedAt()).isEqualTo(NOW);
	}

	@Test
	@DisplayName("LP-20 TC-14.1 The details of an Expired application are read, the salary before the rent")
	void readsAnExpiredApplication() {
		LoanApplication application = application(LoanStatus.DRAFT);
		this.service.replace(1L, details(FinancialDetailsExamples.W1_REQUEST));
		application.changeStatus(LoanStatus.EXPIRED, NOW);

		assertThat(this.service.get(1L)).isEqualTo(details(FinancialDetailsExamples.W1_ANSWER));
		assertThat(this.service.get(1L).getIncomes()).extracting(Income::getType)
			.containsExactly(IncomeType.SALARY, IncomeType.RENTAL);
	}

	@Test
	@DisplayName("LP-20 TC-16.1 W-11 Reading an application without details says that none are recorded")
	void readingNone() {
		given(this.applications.findById(2L)).willReturn(Optional.of(newApplication(LoanStatus.DRAFT)));

		assertThatThrownBy(() -> this.service.get(2L)).isInstanceOf(FinancialDetailsNotFoundException.class)
			.hasMessageContaining("Loan application 2 has no financial details");
	}

	@Test
	@DisplayName("LP-20 TC-17.1 Reading the details of an application that doesn't exist names the application")
	void readingAnUnknownApplication() {
		assertThatThrownBy(() -> this.service.get(999L)).isInstanceOf(LoanApplicationNotFoundException.class)
			.hasMessageContaining("No loan application with id 999");
	}

	@Test
	@DisplayName("LP-20 P-1 Any valid details are read back entry for entry, each amount equal and with 2 decimal places")
	void anyValidDetailsAreReadBack() {
		application(LoanStatus.DRAFT);
		Random random = new Random(SEED);
		List<FinancialDetails> inputs = new ArrayList<>(List.of(details(FinancialDetailsExamples.W12),
				details(FinancialDetailsExamples.withEveryAmount("0.01")), details(FinancialDetailsExamples.largest()),
				details(FinancialDetailsExamples.W1_REQUEST)));
		for (int i = 0; i < RANDOM_DETAILS; i++) {
			inputs.add(randomDetails(random));
		}

		for (int i = 0; i < inputs.size(); i++) {
			FinancialDetails input = inputs.get(i);
			this.service.replace(1L, input);
			FinancialDetails read = this.service.get(1L);

			assertThat(read).as("seed %d, input %d", SEED, i)
				.usingRecursiveComparison()
				.withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
				.isEqualTo(input);
			assertThat(amounts(read)).as("seed %d, input %d", SEED, i).allMatch(amount -> amount.scale() == 2);
		}
	}

	@ParameterizedTest(name = "LP-20 P-2 {0}: recorded only in Draft, unchanged after a refusal, always read")
	@EnumSource(LoanStatus.class)
	void onlyADraftCanBeChanged(LoanStatus status) {
		LoanApplication application = application(LoanStatus.DRAFT);
		this.service.replace(1L, details(FinancialDetailsExamples.W1_REQUEST));
		application.changeStatus(status, CREATED);

		if (status == LoanStatus.DRAFT) {
			this.service.replace(1L, details(FinancialDetailsExamples.W2));
			assertThat(this.service.get(1L)).isEqualTo(details(FinancialDetailsExamples.W2));
			assertThat(application.getLastChangedAt()).isEqualTo(NOW);
		}
		else {
			assertThatThrownBy(() -> this.service.replace(1L, details(FinancialDetailsExamples.W2)))
				.isInstanceOf(LoanApplicationNotEditableException.class)
				.hasMessageContaining(status.name());
			assertThat(this.service.get(1L)).isEqualTo(details(FinancialDetailsExamples.W1_ANSWER));
			assertThat(application.getLastChangedAt()).isEqualTo(CREATED);
		}
	}

	/** Application 1, in this status. */
	private LoanApplication application(LoanStatus status) {
		LoanApplication application = newApplication(status);
		given(this.applications.findById(1L)).willReturn(Optional.of(application));
		return application;
	}

	private static LoanApplication newApplication(LoanStatus status) {
		return new LoanApplication("Ada King", "ada@example.com", new BigDecimal("15000.00"), 36, status, CREATED);
	}

	private static FinancialDetails details(String json) {
		return FinancialDetailsExamples.details(json);
	}

	private static List<BigDecimal> amounts(FinancialDetails details) {
		List<BigDecimal> amounts = new ArrayList<>();
		details.getIncomes().forEach(income -> amounts.add(income.getAmount()));
		details.getExpenses().forEach(expense -> amounts.add(expense.getAmount()));
		details.getLoans().forEach(loan -> amounts.addAll(List.of(loan.getBalance(), loan.getRepayment())));
		details.getCreditCards().forEach(card -> amounts.add(card.getLimit()));
		details.getAssets().forEach(asset -> amounts.add(asset.getValue()));
		return amounts;
	}

	private static FinancialDetails randomDetails(Random random) {
		return new FinancialDetails(
				new Household(1 + random.nextInt(10), random.nextInt(21), pick(random, Region.values())),
				pick(random, Employment.values()),
				entries(random, () -> new Income(pick(random, IncomeType.values()), amount(random),
						pick(random, PaymentFrequency.values()))),
				entries(random, () -> new Expense(pick(random, ExpenseType.values()), amount(random),
						pick(random, PaymentFrequency.values()))),
				entries(random, () -> new ExistingLoan(pick(random, ExistingLoanType.values()), amount(random),
						amount(random), pick(random, PaymentFrequency.values()))),
				entries(random, () -> new CreditCard(amount(random))),
				entries(random, () -> new Asset(pick(random, AssetType.values()), amount(random))));
	}

	/** 0 to 20 entries. */
	private static <E> List<E> entries(Random random, Supplier<E> entry) {
		List<E> entries = new ArrayList<>();
		for (int i = random.nextInt(21); i > 0; i--) {
			entries.add(entry.get());
		}
		return entries;
	}

	/** From 0.01 to 100,000,000.00, written with 0, 1 or 2 decimal places. */
	private static BigDecimal amount(Random random) {
		return switch (random.nextInt(3)) {
			case 0 -> new BigDecimal(String.valueOf(1 + random.nextInt(100_000_000)));
			case 1 -> BigDecimal.valueOf(1 + random.nextInt(1_000_000_000), 1);
			default -> BigDecimal.valueOf(1 + random.nextLong(10_000_000_000L), 2);
		};
	}

	private static <V> V pick(Random random, V[] values) {
		return values[random.nextInt(values.length)];
	}

}
