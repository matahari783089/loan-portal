package com.example.loanportal.loan.service;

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
import com.example.loanportal.loan.exception.ActionNotPermittedException;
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

	public LoanApplicationService(LoanApplicationRepository repository, LoanStatusChangeRepository history,
			LoanWorkflow workflow, CurrentUser currentUser, LoanApplicationMapper mapper, Clock clock,
			AuditLog auditLog, LoanPortalProperties properties) {
		this.repository = repository;
		this.history = history;
		this.workflow = workflow;
		this.currentUser = currentUser;
		this.mapper = mapper;
		this.clock = clock;
		this.auditLog = auditLog;
		this.approval = properties.approval();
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

	/** Saves a new application as a Draft, with its first history row (AC-1, D-3). */
	@Transactional
	public LoanApplicationResponse create(LoanApplicationRequest request) {
		Instant now = Instant.now(this.clock);
		LoanApplication saved = this.repository.save(new LoanApplication(request.getApplicantName(),
				request.getEmail(), request.getAmount(), request.getTermMonths(), LoanStatus.DRAFT, now));
		this.history.save(LoanStatusChange.of(saved.getId(), null, LoanStatus.DRAFT, StatusChangeAction.CREATE,
				ActorRole.APPLICANT, now));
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
	 * writes its history row; {@code REINSTATE} also makes the new Draft and returns it (D-4, D-8, D-11). A concurrent
	 * change makes the commit fail with an optimistic locking error (D-5).
	 */
	@Transactional
	public ActionResult act(long id, ActionRequest request, Caller caller) {
		LoanApplication application = find(id);
		WorkflowDecision decision = this.workflow.decide(state(application), request);
		if (decision.kind() == WorkflowDecision.Kind.REPEAT) {
			LoanApplication answer = (decision.action() == LoanAction.REINSTATE) ? reinstatedDraft(id) : application;
			return new ActionResult(this.mapper.toResponse(answer), false);
		}
		Instant now = Instant.now(this.clock);
		application.changeStatus(decision.to(), now);
		this.history.save(new LoanStatusChange(id, decision.from(), decision.to(),
				StatusChangeAction.of(decision.action()), decision.role(), request.reasonCode(), request.reasonText(),
				request.signedOn(), request.documentReference(), now));
		// No reason text in the log: it may hold personal information (design, "Security and privacy").
		log.info("Loan application {}: {} from {} to {}", id, decision.action(), decision.from(), decision.to());
		if (decision.action() != LoanAction.REINSTATE) {
			return new ActionResult(this.mapper.toResponse(application), false);
		}
		LoanApplication draft = this.repository.save(application.reinstate(now));
		this.history.save(LoanStatusChange.of(draft.getId(), null, LoanStatus.DRAFT, StatusChangeAction.REINSTATE,
				decision.role(), now));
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
		Set<UserRole> roles = this.currentUser.roles();
		// A missing action is the workflow's to reject (400), as before.
		if (action != null && !permits(roles, this.workflow.role(action))) {
			throw new ActionNotPermittedException(action);
		}
		// Skeleton (LP-4 task 10): the caller's username and act()'s own checks come in task 13.
		return act(id, workflowRequest, new Caller(roles, null));
	}

	/**
	 * Whether the caller's roles cover an action's LP-2 role (LP-4 AC-7 to AC-9, D-6): a lending officer acts for the
	 * applicant, an assessor or a manager as the assessor, and no caller as the system.
	 */
	private static boolean permits(Set<UserRole> callerRoles, ActorRole actionRole) {
		Set<UserRole> allowed = switch (actionRole) {
			case APPLICANT -> EnumSet.of(UserRole.LENDING_OFFICER);
			case ASSESSOR -> EnumSet.of(UserRole.ASSESSOR, UserRole.MANAGER);
			case SYSTEM -> EnumSet.noneOf(UserRole.class);
		};
		return callerRoles.stream().anyMatch(allowed::contains);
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

	/** The actions the application's status allows, with their conditions (AC-22), as the API returns them. */
	@Transactional(readOnly = true)
	public List<com.example.loanportal.api.model.ActionOption> availableActions(long id) {
		return this.mapper.toActionOptions(this.workflow.options(state(find(id))));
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
