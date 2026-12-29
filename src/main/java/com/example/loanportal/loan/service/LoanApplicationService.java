package com.example.loanportal.loan.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import com.example.loanportal.Caller;
import com.example.loanportal.CurrentUser;
import com.example.loanportal.LoanPortalProperties;
import com.example.loanportal.UserRole;
import com.example.loanportal.api.model.LoanApplicationRequest;
import com.example.loanportal.api.model.LoanApplicationResponse;
import com.example.loanportal.audit.service.AuditLog;
import com.example.loanportal.loan.entity.ActorRole;
import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.entity.LoanStatusChange;
import com.example.loanportal.loan.entity.StatusChangeAction;
import com.example.loanportal.loan.exception.ActionNotAllowedException;
import com.example.loanportal.loan.exception.ActionNotPermittedException;
import com.example.loanportal.loan.exception.ApprovalLimitException;
import com.example.loanportal.loan.exception.LoanApplicationNotEditableException;
import com.example.loanportal.loan.exception.LoanApplicationNotFoundException;
import com.example.loanportal.loan.mapper.LoanApplicationMapper;
import com.example.loanportal.loan.repository.LoanApplicationRepository;
import com.example.loanportal.loan.repository.LoanStatusChangeRepository;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loan applications and their workflow (LP-2). {@link LoanWorkflow} decides each action; this service applies the
 * change, writes its history row in the same transaction, and for {@code REINSTATE} makes the new Draft.
 */
@Service
public class LoanApplicationService {

	private static final Logger log = LoggerFactory.getLogger(LoanApplicationService.class);

	/** Statuses an application reaches only after it was submitted; Draft, Withdrawn and Expired aren't among them. */
	private static final Set<LoanStatus> STATUSES_AFTER_SUBMITTING = EnumSet.complementOf(
			EnumSet.of(LoanStatus.DRAFT, LoanStatus.WITHDRAWN, LoanStatus.EXPIRED));

	/** Statuses the list of loan applications shows: every one but Expired, so a status added later is listed (D-19). */
	private static final Set<LoanStatus> NON_EXPIRED_STATUSES = EnumSet.complementOf(EnumSet.of(LoanStatus.EXPIRED));

	/** Statuses an application expires from when nobody changes it (D-16). */
	static final Set<LoanStatus> STATUSES_THAT_EXPIRE = EnumSet.of(LoanStatus.DRAFT, LoanStatus.WITHDRAWN);

	private final LoanApplicationRepository repository;

	private final LoanStatusChangeRepository history;

	private final LoanWorkflow workflow;

	private final CurrentUser currentUser;

	private final LoanApplicationMapper mapper;

	private final Clock clock;

	private final AuditLog auditLog;

	private final LoanPortalProperties.Approval approval;

	private final FinancialDetailsService financialDetails;

	public LoanApplicationService(LoanApplicationRepository repository, LoanStatusChangeRepository history,
			LoanWorkflow workflow, CurrentUser currentUser, LoanApplicationMapper mapper, Clock clock,
			AuditLog auditLog, LoanPortalProperties properties, FinancialDetailsService financialDetails) {
		this.repository = repository;
		this.history = history;
		this.workflow = workflow;
		this.currentUser = currentUser;
		this.mapper = mapper;
		this.clock = clock;
		this.auditLog = auditLog;
		this.approval = properties.approval();
		this.financialDetails = financialDetails;
	}

	/**
	 * The list of loan applications, newest first (AC-37): without a status, every application except Expired ones
	 * (D-17); with one, only the applications in that status (AC-34). Expired ones are never listed, so asking for
	 * them gives an empty list without a query (AC-36, D-19).
	 */
	@Transactional(readOnly = true)
	public List<LoanApplicationResponse> listLoanApplications(
			com.example.loanportal.api.model.@Nullable LoanStatus status) {
		if (status == com.example.loanportal.api.model.LoanStatus.EXPIRED) {
			return List.of();
		}
		Set<LoanStatus> statuses = (status != null) ? EnumSet.of(this.mapper.toEntityStatus(status))
				: NON_EXPIRED_STATUSES;
		return this.repository.findInStatuses(statuses)
			.stream()
			.map(this.mapper::toResponse)
			.toList();
	}

	/**
	 * Saves a new application as a Draft, with its first history row (AC-1, D-3), naming the signed-in caller, and its
	 * status change event in the same transaction (LP-4 AC-16, AC-19, D-13, D-16).
	 */
	@Transactional
	public LoanApplicationResponse create(LoanApplicationRequest request) {
		Instant now = Instant.now(this.clock);
		String username = this.currentUser.username();
		LoanApplication saved = this.repository.save(new LoanApplication(request.getApplicantName(),
				request.getEmail(), request.getAmount(), request.getTermMonths(), LoanStatus.DRAFT, now));
		record(saved.getId(), null, LoanStatus.DRAFT, StatusChangeAction.CREATE, ActorRole.APPLICANT, null, now,
				username);
		log.info("Loan application {} created as DRAFT", saved.getId());
		return this.mapper.toResponse(saved);
	}

	@Transactional(readOnly = true)
	public LoanApplicationResponse get(long id) {
		return this.mapper.toResponse(find(id));
	}

	/** Changes the details of a Draft; any other status is a 409 (AC-2, AC-3). */
	@Transactional
	public LoanApplicationResponse update(long id, LoanApplicationRequest request) {
		LoanApplication entity = find(id);
		if (entity.getStatus() != LoanStatus.DRAFT) {
			throw new LoanApplicationNotEditableException(id, entity.getStatus());
		}
		entity.updateDetails(request.getApplicantName(), request.getEmail(), request.getAmount(),
				request.getTermMonths(), Instant.now(this.clock));
		// The entity is managed, so the change is flushed when the transaction commits.
		return this.mapper.toResponse(entity);
	}

	/**
	 * Performs an action decided by {@link LoanWorkflow}: a repeat changes nothing; a change updates the status and
	 * writes its history row; {@code REINSTATE} also makes the new Draft, with a copy of the financial details (LP-20
	 * D-11), and returns it (D-4, D-8, D-11). A concurrent change makes the commit fail with an optimistic locking error
	 * (D-5). The caller's role and the approval limit are checked first, here, so no path reaches a transition
	 * without them; a 409's available actions leave out those the caller may not perform; each change names the caller
	 * and writes its status change event (LP-4 D-12 to D-14, D-16).
	 * @throws ActionNotPermittedException if the caller's roles don't cover the action's role (403)
	 * @throws ApprovalLimitException if approving the amount needs the Manager role (403)
	 */
	@Transactional
	public ActionResult act(long id, ActionRequest request, Caller caller) {
		LoanApplication application = find(id);
		LoanAction asked = request.action();
		// A missing action is the workflow's to reject (400), as before.
		if (asked != null) {
			checkCaller(caller, asked, application.getAmount());
		}
		WorkflowDecision decision;
		try {
			decision = this.workflow.decide(state(application), request);
		}
		catch (ActionNotAllowedException ex) {
			throw ex.onlyAllowing(action -> mayPerform(caller, action, application.getAmount()));
		}
		if (decision.kind() == WorkflowDecision.Kind.REPEAT) {
			LoanApplication answer = (decision.action() == LoanAction.REINSTATE) ? reinstatedDraft(id) : application;
			return new ActionResult(this.mapper.toResponse(answer), false);
		}
		Instant now = Instant.now(this.clock);
		application.changeStatus(decision.to(), now);
		record(id, decision.from(), decision.to(), StatusChangeAction.of(decision.action()), decision.role(), request,
				now, caller.username());
		// No reason text in the log: it may hold personal information (design, "Security and privacy").
		log.info("Loan application {}: {} from {} to {}", id, decision.action(), decision.from(), decision.to());
		if (decision.action() != LoanAction.REINSTATE) {
			return new ActionResult(this.mapper.toResponse(application), false);
		}
		LoanApplication draft = this.repository.save(application.reinstate(now));
		this.financialDetails.copy(id, draft.getId());
		record(draft.getId(), null, LoanStatus.DRAFT, StatusChangeAction.REINSTATE, decision.role(), null, now,
				caller.username());
		log.info("Loan application {} reinstated as DRAFT {}", id, draft.getId());
		return new ActionResult(this.mapper.toResponse(draft), true);
	}

	/**
	 * Performs an action asked for through the API, after mapping its request to the workflow's (D-9). The caller's
	 * roles must cover the action's LP-2 role, checked before the application is looked up so a refusal says nothing
	 * about whether it exists (LP-4 AC-8, D-6).
	 * @throws ActionNotPermittedException if they don't (403)
	 */
	@Transactional
	public ActionResult perform(long id, com.example.loanportal.api.model.ActionRequest request) {
		ActionRequest workflowRequest = this.mapper.toActionRequest(request);
		LoanAction action = workflowRequest.action();
		Caller caller = new Caller(this.currentUser.roles(), this.currentUser.username());
		// A missing action is the workflow's to reject (400), as before.
		if (action != null && !permitsRole(caller, this.workflow.role(action))) {
			throw new ActionNotPermittedException(action);
		}
		return act(id, workflowRequest, caller);
	}

	/**
	 * Whether the caller's roles cover an action's LP-2 role (LP-4 AC-7 to AC-9, D-6): a lending officer acts for the
	 * applicant, an assessor or a manager as the assessor, and only {@link Caller#SYSTEM}, the expiry job, as the
	 * system (D-12).
	 */
	private static boolean permitsRole(Caller caller, ActorRole actionRole) {
		Set<UserRole> allowed = switch (actionRole) {
			case APPLICANT -> EnumSet.of(UserRole.LENDING_OFFICER);
			case ASSESSOR -> EnumSet.of(UserRole.ASSESSOR, UserRole.MANAGER);
			case SYSTEM -> EnumSet.noneOf(UserRole.class);
		};
		// The one Caller.SYSTEM object, not any caller equal to it: a token with no roles and no name is never the system.
		return (actionRole == ActorRole.SYSTEM) ? caller == Caller.SYSTEM
				: caller.roles().stream().anyMatch(allowed::contains);
	}

	/**
	 * Whether {@code APPROVE} of this amount needs the Manager role the caller doesn't have: the amount is above the
	 * limit, compared by value (LP-4 AC-14, AC-15, D-11). Exactly the limit is not above it.
	 */
	private boolean needsManager(Caller caller, LoanAction action, BigDecimal amount) {
		return action == LoanAction.APPROVE && amount.compareTo(this.approval.managerLimit()) > 0
				&& !caller.roles().contains(UserRole.MANAGER);
	}

	/** Whether the caller may perform the action on an application of this amount (D-12, D-14). */
	private boolean mayPerform(Caller caller, LoanAction action, BigDecimal amount) {
		return permitsRole(caller, this.workflow.role(action)) && !needsManager(caller, action, amount);
	}

	/**
	 * The role check and the limit check, before the transition (D-12).
	 * @throws ActionNotPermittedException if the caller's roles don't cover the action's role (403)
	 * @throws ApprovalLimitException if approving the amount needs the Manager role (403)
	 */
	private void checkCaller(Caller caller, LoanAction action, BigDecimal amount) {
		if (!permitsRole(caller, this.workflow.role(action))) {
			throw new ActionNotPermittedException(action);
		}
		if (needsManager(caller, action, amount)) {
			throw new ApprovalLimitException(this.approval.managerLimit());
		}
	}

	/**
	 * Writes a history row naming who made the change, and its status change event in the same transaction, so both
	 * are stored or neither (LP-4 AC-16, AC-19, D-13, D-16).
	 * @param request the action's reason and evidence, or null for none
	 * @param username the signed-in caller's, or null for the expiry job
	 */
	private void record(long id, @Nullable LoanStatus from, LoanStatus to, StatusChangeAction action, ActorRole role,
			@Nullable ActionRequest request, Instant now, @Nullable String username) {
		this.history.save(new LoanStatusChange(id, from, to, action, role,
				(request != null) ? request.reasonCode() : null, (request != null) ? request.reasonText() : null,
				(request != null) ? request.signedOn() : null, (request != null) ? request.documentReference() : null,
				now, username));
		this.auditLog.recordStatusChange(id, action.name(), (from != null) ? from.name() : null, to.name(), username);
	}

	/**
	 * Expires a Draft or Withdrawn application last changed at or before the cutoff, as the System (AC-28, D-16).
	 * Returns false, changing nothing, when it was changed since the expiry job's search.
	 */
	@Transactional
	public boolean expire(long id, Instant cutoff) {
		LoanApplication application = find(id);
		if (!STATUSES_THAT_EXPIRE.contains(application.getStatus()) || application.getLastChangedAt().isAfter(cutoff)) {
			log.info("Loan application {} changed since the expiry search; left as {}", id, application.getStatus());
			return false;
		}
		act(id, new ActionRequest(LoanAction.EXPIRE, null, null, null, null), Caller.SYSTEM);
		return true;
	}

	/**
	 * The actions the application's status allows, with their conditions (AC-22), as the API returns them, leaving
	 * out those the caller may not perform (LP-4 AC-18, D-14).
	 */
	@Transactional(readOnly = true)
	public List<com.example.loanportal.api.model.ActionOption> availableActions(long id) {
		LoanApplication application = find(id);
		Caller caller = new Caller(this.currentUser.roles(), null);
		return this.mapper.toActionOptions(this.workflow.options(state(application))
			.stream()
			.filter(option -> mayPerform(caller, option.action(), application.getAmount()))
			.toList());
	}

	/**
	 * The application's status history, newest first, ordered by id: one application's changes are written one at a
	 * time, so ids follow the order they happened, and two can share a time (AC-32, AC-33, D-18).
	 */
	@Transactional(readOnly = true)
	public List<com.example.loanportal.api.model.StatusChange> history(long id) {
		find(id);
		return this.mapper.toStatusChanges(this.history.findByLoanApplicationIdOrderByIdDesc(id));
	}

	/** What the workflow needs to know, worked out from the application's history (D-4, D-7, D-8, D-13). */
	private WorkflowState state(LoanApplication application) {
		LoanAction lastAction = null;
		LoanStatus beforeHold = null;
		LocalDate contractSentOn = null;
		boolean submitted = false;
		for (LoanStatusChange change : this.history.findByLoanApplicationIdOrderByIdAsc(application.getId())) {
			// An entry from no status made the application (CREATE, MIGRATED, a reinstated Draft): not a change.
			lastAction = (change.getFromStatus() != null) ? change.getAction().toLoanAction() : null;
			if (change.getAction() == StatusChangeAction.PUT_ON_HOLD) {
				beforeHold = change.getFromStatus();
			}
			if (change.getAction() == StatusChangeAction.SEND_CONTRACT) {
				contractSentOn = LocalDate.ofInstant(change.getChangedAt(), this.clock.getZone());
			}
			submitted |= STATUSES_AFTER_SUBMITTING.contains(change.getToStatus());
		}
		if (application.getStatus() != LoanStatus.ON_HOLD) {
			beforeHold = null;
		}
		return new WorkflowState(application, lastAction, beforeHold, contractSentOn, submitted);
	}

	private LoanApplication reinstatedDraft(long id) {
		return this.repository.findByReinstatedFromId(id)
			.orElseThrow(() -> new IllegalStateException(
					"Application " + id + " was reinstated, but no application points back at it"));
	}

	private LoanApplication find(long id) {
		return this.repository.findById(id).orElseThrow(() -> new LoanApplicationNotFoundException(id));
	}

}
