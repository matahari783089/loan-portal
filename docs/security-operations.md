# Security operations: how loan-portal supports a SOC

## What a SOC is

A **Security Operations Centre (SOC)** is the team that watches an organisation's systems for attacks and
responds when something happens. Development teams build and run the applications; the SOC watches what those
applications and the infrastructure around them record.

- **Banks, insurers, super funds and government** almost always have one, in-house or outsourced. In Australia,
  APRA's information security standard (CPS 234) expects regulated financial institutions to detect and respond to security incidents.
- **Mid-sized companies** usually outsource it to a managed security provider (MSSP or MDR) that watches 24/7.
- **Small companies** often rely on cloud-provider alerts and whoever is on call.

## What an agentic SOC is

In an **agentic SOC**, AI agents do much of the investigation that analysts used to do by hand:

- **Triage:** decide whether an alert is likely real or noise, and how serious it is.
- **Investigate:** pull logs, check a user's recent activity, look up IPs and file hashes in threat intelligence, and link related alerts into one incident.
- **Write it up:** summarise what happened, the evidence, and a recommended action.
- **Respond within limits:** for routine, pre-approved cases, isolate a laptop, disable an account or block an IP.
- **Hunt:** search for signs of attacks that no alert has caught.

Humans approve risky or irreversible actions, handle complex incidents and check the agents' work. Agents can be
wrong, or be manipulated: an attacker can plant text in logs that an agent later reads (prompt injection).
It's the same pattern as building with coding agents: tools, guardrails, and a human who owns the outcome.

## What the SOC needs from this application

The SOC can only detect what the application records. Making the app observable is a developer responsibility.

### Security events to log

| Event                                         | Why the SOC cares                                                  |
|-----------------------------------------------|--------------------------------------------------------------------|
| Login success and failure                     | Password guessing, credential stuffing, logins from unusual places |
| Access denied (authorisation failure)         | A user probing for records that aren't theirs (IDOR)               |
| Role or permission change                     | Privilege escalation                                               |
| Status changes, approvals, declines           | Fraud, or a compromised assessor account                           |
| Data export or bulk read                      | Data theft                                                         |
| Validation failures on suspicious input       | Injection attempts and scanning                                    |
| Calls to external services failing repeatedly | Outage, or tampering with an integration                           |
| AI summary requests (LP-9)                    | What data was sent to an AI service, by whom                       |

### How to log them

- **Structured JSON**, one event per line, with the same fields every time:
  `timestamp` (UTC), `eventType`, `outcome` (success or failure), `userId`, `role`, `sourceIp`,
  `resourceType`, `resourceId`, `correlationId`, `reason`.
- **Never log** passwords, tokens, API keys, full card or account numbers, or more personal data than needed.
  Prefer ids over names and email addresses.
- **Correlation id** on every request, passed on to the e-signature service and other integrations, so one incident can be traced end to end.
- **Separate security events** from ordinary application logs (their own logger or category), so they can be shipped to a SIEM (the SOC's log platform).
- **Tamper resistance:** the audit log is append-only, hash-chained and copied somewhere the application can't change. See the next section.

## Keeping logs trustworthy

A log is only evidence if whoever it records can't change it. That applies to an attacker with stolen credentials,
an insider, and an AI agent. In the July 2026 Hugging Face incident, agents under evaluation explored faking or
deleting their own records; investigators could still reconstruct events because Hugging Face's own platform logs
were out of the agents' reach.

### Principles

1. **Separate the log from the actor.** Ship events off the machine as they happen, to a store the application's
   and the agent's credentials can append to but never edit or delete.
2. **Write once.** Use storage that refuses deletion until a retention period ends, even for administrators.
3. **Make tampering detectable.** Chain each entry to the hash of the previous one (or sign it), so a changed or missing entry breaks the chain.
4. **Record at the platform, not just from the actor.** An agent's own account of what it did is not evidence.
   Capture its actions independently: gateway, database audit, cloud API calls, network.
5. **Least privilege.** No role used by the app or an agent may delete logs, change retention or stop log collection.
6. **Alert on silence and tampering.** A drop in log volume, logging switched off, or a delete attempt is itself an incident.
7. **A person approves destructive actions,** and the approval is logged.
8. **Log content is untrusted input.** A SOC agent reading logs can meet planted instructions; it recommends, a person decides.

### Local practice → AWS

What you build on your laptop on Day 17, and how the same control is done in AWS.

| Control                                | Local (Day 17)                                                                                       | AWS                                                                                                                                                                                        |
|----------------------------------------|------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Append-only audit table                | PostgreSQL: app user has INSERT and SELECT only; trigger rejects UPDATE, DELETE, TRUNCATE            | Same on RDS or Aurora PostgreSQL; add `pgaudit` with logs exported to CloudWatch Logs, or Database Activity Streams                                                                        |
| Tamper evidence                        | Hash chain (`prev_hash`, `hash`) plus a verifier and tests                                           | Same in the app; for AWS API activity, CloudTrail log file integrity validation (signed digest files)                                                                                      |
| Logs out of the actor's reach          | Fluent Bit ships security events to a separate S3-compatible vault; the app has no vault credentials | Fluent Bit / FireLens or the CloudWatch agent → CloudWatch Logs, forwarded (subscription filter or Firehose) to S3 in a separate **log-archive account**                                   |
| Write once                             | Bucket with Object Lock, compliance mode, 1-day retention                                            | S3 Object Lock in compliance mode on the log-archive bucket, with versioning; retention set to your regulatory period                                                                      |
| Least privilege                        | App and agent users have no delete rights; deny rules and OS separation for the agent                | IAM roles without `logs:Delete*`, `logs:PutRetentionPolicy`, `s3:DeleteObject*`, `cloudtrail:StopLogging`; an organisation **SCP** that denies these to everyone except a break-glass role |
| Independent record of agent actions    | Claude Code hook writes every tool call outside the repo                                             | Agent runs under its own IAM role; CloudTrail records every API call with that role's session name; VPC Flow Logs and API Gateway access logs record traffic                               |
| Alert on tampering and silence         | `scripts/check-logs`: broken chain, or no events for N minutes                                       | CloudWatch alarm on a drop in `IncomingLogEvents`; EventBridge rules on `StopLogging`, `DeleteTrail`, `PutBucketPolicy`, `DeleteLogGroup`; GuardDuty and Security Hub findings             |
| Human approval for destructive actions | Agent recommends only; you run the action                                                            | Approval step (e.g. Step Functions waiting for a person, or a change-management ticket) before the action role can act                                                                     |

Claude Code's deny rules and hooks help, but they are not a security boundary on their own: an agent that can run
shell commands can reach anything its operating-system user can. The real boundary is where the agent runs and
with which permissions (a separate OS user or container locally; a separate IAM role, and ideally account, in AWS).

## How this shows up in the learning plan

| Day | Work                                                                                                                                            |
|-----|-------------------------------------------------------------------------------------------------------------------------------------------------|
| 7   | Audit log of sensitive actions (LP-4), insert-only from the start                                                                               |
| 8   | Structured security-event logging using the table above                                                                                         |
| 15  | Automated security checks in CI                                                                                                                 |
| 16  | Tamper-proof logs: append-only, hash-chained audit table; Object Lock log vault; audit trail of your own agent; alerts on tampering and silence |
| 17  | A mini agentic SOC: a headless agent checks the chain, triages the security log, resists a planted instruction, and writes an incident summary  |
