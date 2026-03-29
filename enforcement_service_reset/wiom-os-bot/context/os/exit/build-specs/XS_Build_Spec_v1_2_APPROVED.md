# Service Build Spec — Exit Service (XS)
**Version:** v1.2
**Status:** APPROVED
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | Exit Service (XS) |
| OS document + version | Exit OS v1.7 (LOCKED) |
| Backend Architecture version | Backend Architecture v2.0 |
| Scaffold version | Scaffold v2.16 (LOCKED) |
| ESR version | ESR v2.19 (LOCKED) |
| SPR version | SPR v1.17 (LOCKED) |
| Wave | Wave 2 |
| Kubernetes name | `exit-svc` |
| System designer | SD1 (Claude) + Mukul |
| Open issue IDs referenced | OI-XS-01 through OI-XS-08 (OI-XS-06, OI-XS-07, OI-XS-08 RESOLVED) |
| Approved by (architecture gate) | Satyam — pending |

> **BUILD SEQUENCING:** XS is Tier 6 (consumes ES/CIS events). Upstream ESR contracts for consumed events (ALLOC_STATE_ROUTING_FAILURE, ALLOC_STATE_ZONE_SUPPLY, QUAL_STATE_AT_RISK, QUAL_STATE_NON_COMPLIANT, CI_EXIT_RECOMMENDED, CI_TERMINATED_BY_EXIT, DEVICE_WRITE_OFF_CONFIRMED, CUSTODY_CONFIRMED, COVERAGE_STATE_ALTERNATE_AVAILABLE, ZONE_VIABILITY, ZONE_DEFINITION, ZONE_INACTIVE_DECLARED, ZONE_INACTIVE_REVERSED, ENFORCEMENT_POSTURE_UPDATED, SETTLEMENT_EXECUTION_COMPLETE) — 9 locked in ESR v2.19, 6 new events require ESR amendment (FIX-01, FIX-03, FIX-08, FIX-09). XS can start when DAS, QS, CIS, ACS, CCS, ES build specs are approved or ESR contracts are locked.

> **AGENT RULE:** This spec is the sole input to code generation for this service. The agent must not read OS documents, ESR, or architecture documents directly. If this spec is incomplete, the agent must stop and flag — not invent behavior to fill the gap.

---

## §0 — Single Responsibility Statement

**This service is responsible for:**

The canonical exit lifecycle state of every CSP exit in the Wiom platform. XS owns the per-CSP exit state machine (7 states: S0-S6, with B1 abort path), classifies exit type (Voluntary / B1 System Viability / B2 Integrity Termination), tracks risk posture (R0 / R1 / R2) as an orthogonal overlay, manages exit timers with SPR-governed durations, enforces monotonic forward-only state progression (except B1 abort before S4), and emits deterministic cross-OS triggers to 8 downstream services (DAS, CS, ACS, CCS, CLS, PS, ONB, projection layer). XS also manages per-connection SYSTEM_DEACTIVATION emission, re-entry metadata provision at S6 completion (read-only — ONB evaluates re-entry eligibility), and U2 bounded handling coordination. The CSP exit is the bounded closure lifecycle — XS drives it to terminal S6 within P36 absolute cap. [FIX-15]

**This service is NOT responsible for:**

- Computing entitlement or bonus (CS — Compensation Service)
- Moving money or executing wallet mutations (PS — Payment Service)
- Determining custody truth or classifying device condition (ACS — Asset Custody Service)
- Interpreting SLA state or computing quality scores (QS — Quality Service)
- Determining enforcement posture or classifying FPV (ES — Enforcement Service)
- Executing re-routing math or demand allocation (DAS — Demand & Allocation Service)
- Managing capacity or zone definitions (CCS — Capacity & Coverage Service)
- Composing or sending user/partner messages (PCA / CLS)
- Performing customer persuasion, retention, or win-back
- Connection lifecycle state management (CLS)
- Managing capability intervention plans (CIS)
- Onboarding or re-entry evaluation logic (ONB — Onboarding Service)

> **AGENT RULE:** The paragraph above is the bounding box for this service. The agent must not implement behavior outside this description. If a scenario requires behavior outside this description, flag it — do not expand scope.

---

## §1 — Invariant Checklist

> **AGENT RULE:** Every invariant below must be implemented as a named guard function. Invariants are not comments. Each one is a runtime check. Violation handling is not uniform — follow the exact pattern specified per invariant row.

| Invariant ID | Rule | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| INV-EXO-01 | Single Canonical State Machine. One machine for all exits. Risk overlays behavior, not state structure. | `guardSingleStateMachine()` | All exit types use the same S0-S6 state machine. No per-type forks. Validated at exit creation — reject any attempt to create type-specific state machines. | (A) reject locally — return 422 + LOG_STATE_MACHINE_VIOLATION. |
| INV-EXO-02 | Monotonic Forward-Only Progression. No reversals. No discretionary pauses. B1 abort before S4 is the sole exception. | `guardForwardProgression()` | Called before every state write. Validates new_state > current_state per S0<S1<S2<S3<S4<S5<S6, except B1 abort (any pre-S4 state -> S0). | (A) reject locally — return 422 + LOG_FORWARD_PROGRESSION_VIOLATION. |
| INV-EXO-03 | Risk Monotonicity. Risk can only escalate (R0->R1->R2) within exit cycle. Never downgrade. Reset only after S6. | `guardRiskMonotonicity()` | Called before every risk state write. Validates new_risk >= current_risk. | (A) reject locally — return 422 + LOG_RISK_MONOTONICITY_VIOLATION. |
| INV-EXO-04 | No Human Discretion in Transitions. Except voluntary declaration via formal system event — once declared, no human delay, block, or reverse. | `guardNoDiscretion()` | All transition triggers must be system events or formal CSP declarations. No admin override endpoints. No manual state manipulation. | (A) reject locally — return 403 + LOG_DISCRETION_PROHIBITED. |
| INV-EXO-05 | Exit Type Immutability. Once classified (Voluntary/B1/B2), type cannot change for this exit cycle. | `guardExitTypeImmutable()` | Called on any event that might reclassify exit type. If exit_type already set, reject reclassification. | (A) reject locally — return 422 + LOG_EXIT_TYPE_IMMUTABLE. |
| INV-EXO-06 | Partner Obstruction Cannot Block Progression. All timers are system-enforced. No CSP action required for state advance. | `guardNoPartnerBlock()` | Timer-based progression does not depend on partner acknowledgement. All gate checks include timeout fallback. | Structural — timers enforce progression. LOG_PARTNER_OBSTRUCTION_BYPASSED on timeout-driven progression. |
| INV-EXO-07 | Base Earnings Protection through S5. Exit OS does not pause base earnings — only upside. Base continues until S6. | Structural — EXIT_TRIGGER_UPSIDE_PAUSE pauses upside only. No base pause event exists. | Code review gate — no method or event that pauses base earnings. | Flag during review. |
| INV-EXO-08 | User Silence Prohibition during disruption. System must inform users when experience may change. | Structural — EXIT_TRIGGER_USER_STATE_CHANGE emitted at S3/S4. CLS/PCA handle messaging. | Code review gate — every S3/S4 transition emits user state change. | (B) publish LOG_USER_SILENCE_DETECTED + ops alert if S3/S4 reached without USER_STATE_CHANGE emission. |
| INV-EXO-09 | Timer Determinism. All timers are SPR-governed. No hardcoded durations. | `guardTimerDeterminism()` | All timer durations loaded from SPR config. No magic numbers. Startup warning for TBD params. | (A) reject locally — throw ConfigurationException + LOG_TIMER_NOT_SPR_GOVERNED. |
| INV-EXO-10 | S5 Gate Completeness. S5->S6 requires (custody + settlement) OR P36 absolute cap forced closure. | `guardS5GateComplete()` | Called before S5->S6 transition. Validates either (custody_resolved AND settlement_complete) OR (time_in_S5 >= P36). | (A) reject locally — return 422 + LOG_S5_GATE_INCOMPLETE. |
| INV-EXO-11 | No Retroactive Exit Actions. S6 cannot be reopened. Exit is terminal for participation. | `guardS6Terminal()` | Called on any event targeting an exit record where state = S6. Reject all mutations. | (A) reject locally — return 422 + LOG_S6_TERMINAL_VIOLATION. |
| INV-EXO-12 | System-Verifiable Signals Only. All triggers must be system events, not human assertions. | `guardSystemVerifiable()` | Validates trigger_source on every inbound event against known system emitters. | (A) reject locally — return 422 + LOG_UNVERIFIABLE_SIGNAL. |
| INV-EX-12 | S4 Is the Point of No Return. Once reallocation begins, no abort. No reversal. | `guardS4Irreversible()` | Called on any abort request. If exit state >= S4, reject abort. | (A) reject locally — return 422 + LOG_S4_IRREVERSIBLE. |
| INV-EX-13 | S5 Cannot Exceed P36. Forced closure regardless. Residual converts to POST_EXIT_RECOVERABLE_DUE. | `guardS5AbsoluteCap()` | S5 forced closure timer enforces P36. On expiry, forces S6 regardless of gate status. | Structural — timer fires EXIT_COMPLETED with forced_closure = true. |
| INV-EX-14 | Exit Financial Status Is Explicit. Every EXIT_COMPLETED carries exit_financial_status (CLEAN / RESIDUAL_DUE / WRITTEN_OFF). | `guardExitFinancialStatus()` | Validated before EXIT_COMPLETED emission. If exit_financial_status is null, reject emission. | (A) reject locally — throw IllegalStateException + LOG_MISSING_FINANCIAL_STATUS. |
| INV-EXO-13 | Re-Entry Requires Fresh Onboarding. No expedited path. No legacy privilege. | Structural — EXIT_COMPLETED payload includes re-entry metadata for ONB. XS does not fast-track. | Code review gate — no re-entry endpoint in XS. | Flag during review. |

---

## §2 — Boundary Prohibitions

> **AGENT RULE:** Every item below is a hard constraint. If generating code that would violate any prohibition, stop and flag. Do not find a workaround.

| This service must NEVER: | Architectural reason |
|---|---|
| Read directly from another service's database | RDS security group isolation. Each service owns dedicated PostgreSQL. |
| Make direct RestClient / HTTP calls bypassing HttpRoutingPublisher | All cross-service dispatch via HttpRoutingPublisher for routing registry + Permit.io. |
| Emit an event it does not own per ESR Event Authority Registry | Event authority is fixed per ESR v2.19. XS owns 9 events only. |
| Call publishEvent() outside of a @Transactional method | Spring Modulith atomicity guarantee. |
| Write to another service's state store | Domain ownership is absolute. |
| Write to Quality OS or Enforcement OS | Exit OS v1.7 §7.3 Write-Back Prohibition. |
| Mutate compensation, payment, or custody state directly | XS emits trigger events. Downstream services execute. |
| Reverse exit state after S4 has been reached | INV-EX-12. S4 is the point of no return. |
| Perform customer persuasion, retention, or win-back | Exit OS §2.2 — not in scope. |
| Rely on partner cooperation for state progression | INV-EXO-06. All progression is system-enforced. |
| Make discretionary decisions at any exit point | INV-EXO-04. All actions are deterministic. |
| Accept B2 exit type reclassification after initial classification | INV-EXO-05. Exit type is immutable once set. |

---

## §2B — Dependency Declaration

**This service is allowed to depend on:**

| Dependency | Type | Purpose |
|---|---|---|
| Spring ApplicationEventPublisher | Infrastructure | Publish domain events within @Transactional. Spring Modulith intercepts and persists to event_publication in same transaction. |
| HttpRoutingPublisher (shared library) | Infrastructure | Cross-service event dispatch after commit. Reads routing rules from Redis registry. Checks Permit.io authorization. Makes HTTP calls to target services. Business code does not call this directly — triggered by Spring Modulith after commit. |
| ServiceAuthorizationFilter (shared library) | Infrastructure | Inbound request authorization via Permit.io. Every incoming HTTP request verified against Permit.io PDP before controller handles it. |
| Own PostgreSQL instance | Infrastructure | State store (`exit_states` table), `exit_connections` table, `exit_audit_log` table, `event_publication` table, `event_publication_archive` table, `processed_events` table. |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. This service does not write to Redis. |
| AWS Glue Schema Registry | Infrastructure | Payload validation at dispatch. Automatic — business code does not call Glue directly. |
| Permit.io PDP (local sidecar) | Infrastructure | Sub-millisecond authorization checks against local PDP. No external network call on hot path. |
| Spring @Scheduled | Infrastructure | Timer-based events: S2 notice expiry, S3 routing restriction expiry, S3 reallocation timeout, S4 execution timeout, S5 base duration check, S5 forced closure (P36), U2 max duration, R1 grace window expiry, abort cooloff enforcement. |

**Kubernetes service name:** `exit-svc`

**This service must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Other service PostgreSQL instances | RDS security group prohibition. |
| RestClient / WebClient directly | Must go via HttpRoutingPublisher. |
| Kafka / EventBridge / any message bus | Architecture eliminated. Spring Modulith outbox + HTTP. |
| Quality OS or Enforcement OS write access | Exit OS §7.3 Write-Back Prohibition. |
| Partner acknowledgement for state progression | INV-EXO-06. |

> **AGENT RULE:** If the generated code introduces a dependency not in the allowed list above, stop and flag. Do not resolve missing data by reaching outside the allowed dependency boundary.

---

## §2D — Structural Governance Patterns [FIX-16]

> These patterns are adapted from QS and ACS build specs and apply uniformly to XS.

### Pattern 1: OS Reference Column on Transitions

Every transition in §3.2 must carry an `os_reference` annotation tracing to the Exit OS v1.7 section that authorizes it. Format: `Exit OS v1.7 §X.Y`. If no OS section exists for a transition, annotate as `BEYOND OS CONTRACT` (see FIX-13).

| Transition | OS Reference |
|---|---|
| TX-01 | Exit OS v1.7 §3.1 |
| TX-02 | Exit OS v1.7 §3.2 |
| TX-03 | Exit OS v1.7 §3.3 |
| TX-04 | Exit OS v1.7 §3.4 |
| TX-05 through TX-10 | Exit OS v1.7 §4.1-§4.6 |
| TX-11 through TX-13 | Exit OS v1.7 §5.1 (B1 abort) |

### Pattern 2: Emitted-Event Parity Table

Every event emitted by XS (§4) must have a corresponding entry in ESR v2.19 Event Authority Registry. Parity check:

| XS Emitted Event | ESR v2.19 Entry | Parity |
|---|---|---|
| EXIT_INITIATED | Row 38 | MATCH |
| EXIT_STAGE_CHANGED | Row 39 | MATCH |
| EXIT_COMPLETED | Row 40 | MATCH |
| EXIT_ABORTED | Row 41 | MATCH |
| REALLOCATION_TIMEOUT_REACHED | Row 42 | MATCH |
| SYSTEM_DEACTIVATION | Row 43 | MATCH |
| EXIT_TRIGGER_USER_STATE_CHANGE | Row 44 | MATCH |
| EXIT_TRIGGER_UPSIDE_PAUSE | Row 45 | MATCH |
| EXIT_TRIGGER_SETTLEMENT | Row 46 | MATCH |
| EXIT_TRIGGER_OFFBOARD_EXTEND | Row 47 | MATCH [FIX-10] |
| EXIT_STATE_CHANGED | N/A (INTERNAL) | N/A — not ESR-registered |

### Pattern 3: ESR Parity Attestation

> **ATTESTATION:** All CANONICAL events emitted by XS are registered in ESR v2.19. All consumed events have locked ESR contracts. Any event added post-v2.13 (EXIT_TRIGGER_OFFBOARD_EXTEND, ENFORCEMENT_POSTURE_UPDATED, CUSTODY_CONFIRMED, QUAL_STATE_NON_COMPLIANT, ZONE_INACTIVE_DECLARED, ZONE_INACTIVE_REVERSED) requires ESR amendment before production deployment. FIX-11 and FIX-12 ESR amendments are now resolved (ESR v2.19). No PENDING ESR AMENDMENT sections remain.

### Pattern 4: Serialization Convention

All Java enum types use short-form serialization with `@JsonProperty` annotations:
- `exit_type`: VOLUNTARY / B1 / B2 (not B1_SYSTEM_VIABILITY / B2_INTEGRITY) [FIX-07]
- `exit_state`: S0 / S1 / S2 / S3 / S4 / S5 / S6
- `risk_state`: R0 / R1 / R2
- `user_state`: U0 / U1 / U2
- `financial_status`: CLEAN / RESIDUAL_DUE / WRITTEN_OFF
- `settlement_type`: TRANCHE_1 / TRANCHE_2

Wire format (JSON) must use the short-form name. Database stores the same short form. No Jackson `@JsonCreator` aliases for legacy long-form names.

### Pattern 5: PENDING AMENDMENT STOP RULE

> **AGENT RULE:** Any spec element annotated `PENDING ESR AMENDMENT` or `PENDING SPR AMENDMENT` must NOT be deployed to production. Implementation may proceed for dev/staging behind a feature flag (versioned ESR gate). The agent must:
> 1. Implement the behavior with a version-check guard: `if (esrVersion >= "2.14") { /* amended behavior */ } else { /* fallback behavior */ }`
> 2. Log `LOG_PENDING_AMENDMENT_ACTIVE` at startup if any pending amendments exist.
> 3. Block promotion to production via CI gate if pending amendments are unresolved.

### Pattern 6: Pre-Code Translation Validation Checklist

Before code generation begins, the agent must verify:

- [ ] All §4 events have ESR parity (Pattern 2)
- [ ] All §5 consumed events have locked ESR contracts
- [ ] All §3.2 transitions have OS references (Pattern 1)
- [ ] All enum serialization follows Pattern 4
- [ ] All PENDING AMENDMENT items are gated (Pattern 5)
- [ ] No behavior invented beyond spec — flag gaps per AGENT RULE

### No Invention Declaration

> **DECLARATION:** This spec is complete for the behaviors described. The agent must not invent:
> - New events not listed in §4
> - New consumed events not listed in §5
> - New state transitions not listed in §3.2
> - New parameters not listed in §3.4
> - New database tables not listed in §9
> - New endpoints not listed in §6
> - New invariants not listed in §1
>
> If a gap is discovered during code generation, the agent must STOP and flag — not fill the gap with invented behavior. This declaration is the bounding box for this service.

---

## §2C — Approved Inputs

> **AGENT RULE:** This service may ONLY be triggered by inputs listed below. No background jobs, no polling loops, no timers, no internal schedulers unless explicitly listed. If a scenario seems to require an unlisted input type, flag it.

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP command (external) | VOLUNTARY_EXIT_DECLARATION | CSP App via API Gateway -> POST /exit/declare | JWT/OAuth. CSP declares voluntary exit. |
| HTTP command (external) | EXIT_ABORT_REQUEST | CSP App via API Gateway -> POST /exit/{cspId}/abort | JWT/OAuth. B1 abort before S4. |
| HTTP command (external) | REENTRY_METADATA_REQUEST | ONB via API Gateway -> POST /exit/{cspId}/reentry-metadata | **Read-only metadata endpoint.** [FIX-15] Returns exit history and metadata for ONB to evaluate re-entry. XS does NOT evaluate eligibility — ONB does. |
| HTTP event dispatch (internal) | ALLOC_STATE_ROUTING_FAILURE | DAS -> POST /exit/routing-failure | ServiceAuthorizationFilter: caller = allocation-svc. B1 routing viability. |
| HTTP event dispatch (internal) | ALLOC_STATE_ZONE_SUPPLY | DAS -> POST /exit/zone-supply | ServiceAuthorizationFilter: caller = allocation-svc. Zone supply state for B1/U2. |
| HTTP event dispatch (internal) | QUAL_STATE_AT_RISK | QS -> POST /exit/quality-at-risk | ServiceAuthorizationFilter: caller = quality-svc. B1 capability trigger. |
| HTTP event dispatch (internal) | CI_EXIT_RECOMMENDED | CIS -> POST /exit/ci-exit-recommended | ServiceAuthorizationFilter: caller = intervention-svc. B1 forced exit after CI failure. |
| HTTP event dispatch (internal) | CI_TERMINATED_BY_EXIT | CIS -> POST /exit/ci-terminated-by-exit | ServiceAuthorizationFilter: caller = intervention-svc. CI cleared for exit. |
| HTTP event dispatch (internal) | DEVICE_WRITE_OFF_CONFIRMED | ACS -> POST /exit/device-write-off-confirmed | ServiceAuthorizationFilter: caller = custody-svc. S5 custody gate. |
| HTTP event dispatch (internal) | COVERAGE_STATE_ALTERNATE_AVAILABLE | CCS -> POST /exit/coverage-state-alternate-available | ServiceAuthorizationFilter: caller = capacity-svc. S4 gate condition. |
| HTTP event dispatch (internal) | ZONE_VIABILITY | CCS -> POST /exit/zone-viability | ServiceAuthorizationFilter: caller = capacity-svc. B1 viability input. |
| HTTP event dispatch (internal) | ZONE_DEFINITION | CCS -> POST /exit/zone-definition | ServiceAuthorizationFilter: caller = capacity-svc. Zone context update. |
| HTTP event dispatch (internal) | ENFORCEMENT_POSTURE_UPDATED | ES -> POST /exit/enforcement-posture-updated | ServiceAuthorizationFilter: caller = enforcement-svc. B2 trigger (TERMINATED+INTEGRITY) and R1 candidate (SUSPENDED). [FIX-01] |
| HTTP event dispatch (internal) | CUSTODY_CONFIRMED | ACS -> POST /exit/custody-confirmed | ServiceAuthorizationFilter: caller = custody-svc. S5 custody gate — all devices returned. Primary S5 path. [FIX-03] |
| HTTP event dispatch (internal) | QUAL_STATE_NON_COMPLIANT | QS -> POST /exit/quality-non-compliant | ServiceAuthorizationFilter: caller = quality-svc. B1 capability trigger (P38). [FIX-08] |
| HTTP event dispatch (internal) | ZONE_INACTIVE_DECLARED | CCS -> POST /exit/zone-inactive-declared | ServiceAuthorizationFilter: caller = capacity-svc. Triggers U2 deactivation for connections in declared-inactive zone. [FIX-09] |
| HTTP event dispatch (internal) | ZONE_INACTIVE_REVERSED | CCS -> POST /exit/zone-inactive-reversed | ServiceAuthorizationFilter: caller = capacity-svc. Informational — zone reactivated. [FIX-09] |
| HTTP event dispatch (internal) | SETTLEMENT_EXECUTION_COMPLETE | PS -> POST /exit/settlement-execution-complete | ServiceAuthorizationFilter: caller = payment-svc. S5 settlement gate. |
| Timer | s2_notice_expiry_check | Internal scheduler | Fires S2->S3 transition when notice period (P23) expires. |
| Timer | s3_restriction_expiry_check | Internal scheduler | Fires S3->S4 transition when routing restriction (P31) expires. |
| Timer | s3_reallocation_timeout_check | Internal scheduler | Fires REALLOCATION_TIMEOUT_REACHED when P132 expires. Forces S4. |
| Timer | s4_execution_timeout_check | Internal scheduler | Fires S4->S5 transition when execution window (P32) expires. |
| Timer | s5_base_duration_check | Internal scheduler | Checks S5 base duration (P33). Triggers offboarding extension if gates unresolved. |
| Timer | s5_forced_closure_check | Internal scheduler | Fires S5->S6 forced closure when P36 absolute cap reached. |
| Timer | u2_max_duration_check | Internal scheduler | Fires SYSTEM_DEACTIVATION when U2 duration exceeds P134. |
| Timer | r1_grace_expiry_check | Internal scheduler | Fires R0->R1 escalation after grace window (P170/P171) expires. |
| Timer | abort_cooloff_check | Internal scheduler | Prevents new B1 exit within P172 cooloff period after abort. |
| HTTP read (Ops) | EXIT_STATUS_READ | Ops Admin via API Gateway -> GET /exit/csp/{csp_id}/status | Ops-only. Read-only. Returns current exit lifecycle state. No state mutation. |
| HTTP read (Ops) | EXIT_HISTORY_READ | Ops Admin via API Gateway -> GET /exit/csp/{csp_id}/history | Ops-only. Read-only. Returns paginated exit history. No state mutation. |
| Spring Modulith retry | Re-dispatches incomplete events | Modulith automatic | Idempotency via processed_events. |

**Self-consumed events (internal):** The following timer-driven events are emitted and consumed by XS itself to separate timer/scheduler from state machine logic:

| Self-consumed event | Emitted by | Consumed by | Purpose |
|---|---|---|---|
| S2_NOTICE_EXPIRED | XS timer (P23) | XS @EventListener | Triggers S2->S3 transition |
| S3_RESTRICTION_EXPIRED | XS timer (P31) | XS @EventListener | Triggers S3->S4 transition |
| REALLOCATION_TIMEOUT_REACHED | XS timer (P132) | XS @EventListener (+ CANONICAL dispatch to DAS) | Triggers forced S4 progression |
| S4_EXECUTION_EXPIRED | XS timer (P32) | XS @EventListener | Triggers S4->S5 transition |
| S5_FORCED_CLOSURE | XS timer (P36) | XS @EventListener | Triggers forced S5->S6 |
| U2_DURATION_EXCEEDED | XS timer (P134) | XS @EventListener | Triggers SYSTEM_DEACTIVATION per connection |
| R1_GRACE_EXPIRED | XS timer (P170/P171) | XS @EventListener | Triggers R0->R1 escalation |

**Timer / Scheduler Detail:**

> **AGENT RULE:** Timer handlers must be idempotent and safe against both duplicate firing and late firing. Guard conditions must check current entity state before emitting events — if entity has already transitioned, the timer is a no-op.

| Timer name | Trigger condition | Interval | Event emitted | Idempotency key | Guard (skip if) |
|---|---|---|---|---|---|
| s2_notice_expiry_check | Exit in S2, time_in_S2 > P23 | Every 30 min | S2_NOTICE_EXPIRED (self-consumed) | csp_id + S2_NOTICE_EXPIRY + date(P23_deadline) | Skip if not S2 (already transitioned) |
| s3_restriction_expiry_check | Exit in S3, time_in_S3 > P31 | Every 30 min | S3_RESTRICTION_EXPIRED (self-consumed) | csp_id + S3_RESTRICTION_EXPIRY + date(P31_deadline) | Skip if not S3 |
| s3_reallocation_timeout_check | Exit in S3, time_in_S3 > P132 | Every 30 min | REALLOCATION_TIMEOUT_REACHED (canonical) | csp_id + S3_REALLOCATION_TIMEOUT + date(P132_deadline) | Skip if not S3 |
| s4_execution_timeout_check | Exit in S4, time_in_S4 > P32 | Every 30 min | S4_EXECUTION_EXPIRED (self-consumed) | csp_id + S4_EXECUTION_TIMEOUT + date(P32_deadline) | Skip if not S4 |
| s5_base_duration_check | Exit in S5, time_in_S5 > P33 and gates unresolved | Every 30 min | EXIT_TRIGGER_OFFBOARD_EXTEND (downstream trigger) | csp_id + S5_EXTENSION + extension_count | Skip if not S5 or gates resolved or already at P36 cap |
| s5_forced_closure_check | Exit in S5, time_in_S5 >= P36 | Every 30 min | S5_FORCED_CLOSURE (self-consumed) | csp_id + S5_FORCED_CLOSURE + date(P36_deadline) | Skip if not S5 (already closed) |
| u2_max_duration_check | Connection in exit_connections with status=U2, duration > P134 | Every 30 min | SYSTEM_DEACTIVATION (per connection) | connection_id + U2_MAX_DURATION + date(P134_deadline) | Skip if connection already deactivated |
| r1_grace_expiry_check | Risk signal detected, grace window (P170/P171) expired | Every 5 min | R1_GRACE_EXPIRED (self-consumed) | csp_id + R1_GRACE + signal_domain + date(grace_deadline) | Skip if already R1 or R2 |
| abort_cooloff_check | No timer event — guard check only | N/A | N/A — guard on VOLUNTARY_EXIT_DECLARATION | N/A | Reject new B1 if last_abort_at + P172 > now |

---

## §3 — State Model

> **AGENT RULE:** Implement exactly these states with exactly these names. No states may be added, merged, renamed, or implied. If a scenario does not fit these states, flag it.

### 3.1 — States

| State name (exact) | Meaning | Terminal? |
|---|---|---|
| S0_ACTIVE | Normal operation. No exit in progress. Default state. | No |
| S1_EXIT_DECLARED | Exit intent or trigger recorded. Irreversible except B1 abort before S4. | No |
| S2_NOTICE_PERIOD | Advance notice window. Routing/visibility unchanged. Exists only if exit type allows AND risk != R2. | No |
| S3_ROUTING_RESTRICTED | Exit-mode isolation begins. Routing controls, visibility restrictions, upside pause activate. | No |
| S4_EXECUTION | Re-routing and migration executed. Point of no return — no abort past this point. | No |
| S5_OFFBOARDING | Final disengagement. All routing stopped. Settlements and asset reconciliation. P36 absolute cap. | No |
| S6_EXIT_COMPLETE | Terminal. Partner removed from system graph. Risk state reset. | Yes |

### 3.2 — Allowed Transitions

| ID | From | To | Trigger | Guard condition | Guard failure |
|---|---|---|---|---|---|
| TX-01 | S0_ACTIVE | S1_EXIT_DECLARED | VOLUNTARY_EXIT_DECLARATION (command) | csp_id exists; no active exit for this csp_id; if prior abort exists, last_abort_at + P172 <= now | Return 422 + LOG_GUARD_VIOLATION |
| TX-02 | S0_ACTIVE | S1_EXIT_DECLARED | CI_EXIT_RECOMMENDED (B1 forced) | csp_id exists; no active exit for this csp_id; CI exhaustion confirmed (intervention_id valid) | Return 422 + LOG_GUARD_VIOLATION |
| TX-03 | S0_ACTIVE | S1_EXIT_DECLARED | B1 viability threshold breached — routing (P37) or capability (P38) paths only. **v1 INACTIVE: P39 economic path deferred to v2** — no CS contribution margin event exists. SD confirmed Option C (March 23, 2026). XS must not compute or infer contribution margin locally. [FIX-02] | csp_id exists; no active exit; viability threshold met per P37 (routing) or P38 (capability). P39 economic path: hard stop — no system signal available. | Return 422 + LOG_GUARD_VIOLATION |
| TX-04 | S0_ACTIVE | S1_EXIT_DECLARED | B2 integrity trigger — via ENFORCEMENT_POSTURE_UPDATED with posture=TERMINATED and integrity_flag=true [FIX-01] | csp_id exists; no active exit; posture=TERMINATED AND integrity_flag=true | Return 422 + LOG_GUARD_VIOLATION |
| TX-05 | S1_EXIT_DECLARED | S2_NOTICE_PERIOD | exit_type allows notice (Voluntary/B1) AND risk_state != R2 | State is S1; exit_type in {VOLUNTARY, B1}; risk_state in {R0, R1} | Return 422 + LOG_GUARD_VIOLATION |
| TX-06 | S1_EXIT_DECLARED | S3_ROUTING_RESTRICTED | B2 exit (no notice) OR risk_state = R2 at S1 | State is S1; exit_type = B2 OR risk_state = R2 | Return 422 + LOG_GUARD_VIOLATION |
| TX-07 | S2_NOTICE_PERIOD | S3_ROUTING_RESTRICTED | S2_NOTICE_EXPIRED (P23 timer) OR R2 detected during S2 | State is S2; P23 expired OR risk_state escalated to R2 | Return 422 + LOG_GUARD_VIOLATION |
| TX-08 | S3_ROUTING_RESTRICTED | S4_EXECUTION | S3_RESTRICTION_EXPIRED (P31 timer) OR REALLOCATION_TIMEOUT_REACHED (P132 timer) | State is S3; P31 expired OR P132 timeout reached | Return 422 + LOG_GUARD_VIOLATION |
| TX-09 | S4_EXECUTION | S5_OFFBOARDING | All users processed OR S4_EXECUTION_EXPIRED (P32 timer) OR no viable transitions remain (system-signal-only) | State is S4; one of three conditions met | Return 422 + LOG_GUARD_VIOLATION |
| TX-10 | S5_OFFBOARDING | S6_EXIT_COMPLETE | (custody_resolved AND settlement_complete) OR S5_FORCED_CLOSURE (P36 timer) | State is S5; gate conditions met OR P36 absolute cap reached | Return 422 + LOG_GUARD_VIOLATION |
| TX-11 | S1_EXIT_DECLARED | S0_ACTIVE | EXIT_ABORT_REQUEST (B1 abort) | State is S1; exit_type in {VOLUNTARY, B1}; no irreversible actions taken; P172 cooloff applied after abort | Return 422 + LOG_GUARD_VIOLATION |
| TX-12 | S2_NOTICE_PERIOD | S0_ACTIVE | EXIT_ABORT_REQUEST (B1 abort) | State is S2; exit_type in {VOLUNTARY, B1}; no irreversible actions taken | Return 422 + LOG_GUARD_VIOLATION |
| TX-13 | S3_ROUTING_RESTRICTED | S0_ACTIVE | EXIT_ABORT_REQUEST (B1 abort) | State is S3; exit_type in {VOLUNTARY, B1}; no irreversible actions taken; state < S4 | Return 422 + LOG_GUARD_VIOLATION |

**Event precedence rule (same-timestamp tie-breaking):**
1. B2 integrity trigger (FPV_CONFIRMED) — highest priority
2. Risk escalation (R2 detection during S2)
3. Timer expiry (S2/S3/S4/S5 timeout)
4. Abort request (B1 abort — lowest priority among concurrent events)

**Precedence tests:** If a B2 trigger and an abort request arrive concurrently for the same csp_id, B2 wins. If a timer expiry and an abort arrive concurrently, timer wins (state already advancing).

**Trigger Collision Rules [FIX-18]:**

> **AGENT RULE:** When multiple triggers arrive for the same csp_id within the same processing window, apply these deterministic collision rules. Row-level locking on csp_id ensures serialization — the first trigger to acquire the lock wins, and subsequent triggers evaluate against the post-first-trigger state.

| # | Collision Scenario | Resolution Rule | Implementation |
|---|---|---|---|
| TC-01 | B2 integrity trigger + any other trigger | **B2 always wins.** B2 trigger processes first regardless of arrival order. If B2 and B1/Voluntary arrive concurrently, B2 acquires lock, creates exit with exit_type=B2. Second trigger finds active exit, absorbed as risk signal (INV-EXO-05). | Row-level lock on csp_id. B2 handler has highest thread priority. |
| TC-02 | Active exit (any state) + new exit trigger | **Active exit absorbs.** New trigger cannot create a second exit (INV-EXO-01). Signal absorbed as risk overlay or metadata on existing exit. Exit type immutable (INV-EXO-05). | UNIQUE constraint on active csp_id. Guard in all TX-01 through TX-04. |
| TC-03 | Abort request + state progression (timer expiry) | **Progression wins.** If timer has already fired and state is advancing, abort evaluates against new state. If new state >= S4, abort rejected (INV-EX-12). If timer hasn't fired yet, abort may win if it acquires lock first. | Lock serialization. Timer guard checks current state. |
| TC-04 | Custody gate + settlement gate (simultaneous) | **Both accepted.** Each sets its respective flag. If both gates now satisfied, S5->S6 fires on the second one processed (whichever completes the gate pair). | Independent flag writes. S5->S6 check after each gate update. |
| TC-05 | CUSTODY_CONFIRMED + DEVICE_WRITE_OFF_CONFIRMED | **First one wins custody gate.** Both satisfy custody_resolved=true. Second is idempotent (custody already resolved). | custody_resolved is Boolean — once true, stays true. |
| TC-06 | Late settlement after P36 forced closure | **Forced closure wins.** If P36 fires S5->S6 with forced_closure=true before settlement arrives, late settlement hits S6 terminal guard (INV-EXO-11). Return 200, LOG_EVENT_ON_TERMINAL_EXIT. exit_financial_status set by forced closure logic (RESIDUAL_DUE or WRITTEN_OFF). | S6 terminal guard. See also §8 late event rules [FIX-19]. |

**Risk state transitions (orthogonal overlay — not exit state transitions):**

| From | To | Trigger | Guard |
|---|---|---|---|
| R0 | R1 | R1 pattern detected in any domain (responsiveness/task/workflow evasion) after grace window expiry | **v1 INACTIVE — deferred to v2.** [FIX-05] No canonical behavioral-signal source exists in ESR. SD confirmed Option B (March 23, 2026). R1 detection tables (exit_risk_signals) and timers (r1_grace_expiry_check) remain present but inert — no R1 transition may fire until a canonical source exists. |
| R1 | R2 | Single verified integrity artifact | FPV-grade evidence from Enforcement via ENFORCEMENT_POSTURE_UPDATED. Immediate. Any exit state after S1. **Note:** R1 is currently unreachable (FIX-05), so this transition is also inert. |
| R0 | R2 | Single verified integrity artifact (ENFORCEMENT_POSTURE_UPDATED with posture=TERMINATED + integrity_flag=true) | **Executable.** Direct escalation via ENFORCEMENT_POSTURE_UPDATED. Can skip R1. This is the only executable risk escalation path. [FIX-05] |

Risk resets to R0 only after S6 (exit complete).

> **[FIX-05] v1 INACTIVE — R1 deferred to v2:** R0→R1 escalation requires behavioral pattern signals from CSP app telemetry. No canonical behavioral-signal source exists in ESR. SD confirmed Option B (March 23, 2026). R1 schema remains (exit_risk_signals table, r1_grace_expiry_check timer, P25-P30 thresholds, P170/P171 grace windows) but NO R1 transition may fire until a canonical behavioral-signal source exists in ESR. R0→R2 direct escalation via ENFORCEMENT_POSTURE_UPDATED is the sole executable risk path in v1.

### 3.3 — State Store Schema

**Table: `exit_states`** (primary domain table — one row per CSP exit cycle)

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| exit_id | UUID | Yes | No (immutable) | Primary key. Generated at exit declaration. |
| csp_id | UUID | Yes | No | CSP this exit is for. Unique constraint per active exit. |
| exit_type | Enum: VOLUNTARY / B1 / B2 | Yes | No (INV-EXO-05) | Classified at S1 entry. Immutable. **Serialization:** `@JsonProperty("VOLUNTARY")`, `@JsonProperty("B1")`, `@JsonProperty("B2")`. Wire format uses short names. [FIX-07] |
| exit_reason_code | String | Yes | No | Specific trigger: CI_EXIT_RECOMMENDED, ROUTING_VIABILITY_FAILURE, CAPABILITY_VIABILITY_FAILURE, ECONOMIC_VIABILITY_FAILURE, FPV_CONFIRMED, VOLUNTARY_DECLARATION |
| trigger_source | String | Yes | No | Source event/command that initiated exit: intervention-svc, quality-svc, allocation-svc, enforcement-svc, csp-app |
| current_state | Enum: S0/S1/S2/S3/S4/S5/S6 | Yes | Yes | Current exit state. |
| previous_state | Enum: S0/S1/S2/S3/S4/S5/S6 | No | Yes | State before last transition. |
| risk_state | Enum: R0/R1/R2 | Yes (default R0) | Yes (escalate only) | Current risk posture. |
| notice_eligible | Boolean | Yes | No | Whether this exit type + risk allows S2. |
| s1_entered_at | Timestamp | Yes | No | When exit was declared. |
| s2_entered_at | Timestamp | No | Yes | When notice period started. Null if S2 skipped. |
| s2_deadline | Timestamp | No | Yes | P23 expiry. |
| s3_entered_at | Timestamp | No | Yes | When routing restriction started. |
| s3_deadline | Timestamp | No | Yes | P31 expiry. |
| s3_reallocation_deadline | Timestamp | No | Yes | P132 expiry. |
| s4_entered_at | Timestamp | No | Yes | When execution started. |
| s4_deadline | Timestamp | No | Yes | P32 expiry. |
| s5_entered_at | Timestamp | No | Yes | When offboarding started. |
| s5_base_deadline | Timestamp | No | Yes | P33 base duration expiry. |
| s5_absolute_deadline | Timestamp | No | Yes | P36 absolute cap. |
| s5_extension_count | Integer | Yes (default 0) | Yes | Number of S5 extensions granted. |
| s5_escalated | Boolean | Yes (default false) | Yes | True if S5 base duration exceeded. Diagnostic only. |
| s6_entered_at | Timestamp | No | Yes | When exit completed. |
| custody_resolved | Boolean | Yes (default false) | Yes | True when all devices terminal (returned or written off). |
| custody_resolved_at | Timestamp | No | Yes | When custody gate satisfied. |
| settlement_complete | Boolean | Yes (default false) | Yes | True when settlement confirmed. |
| settlement_complete_at | Timestamp | No | Yes | When settlement gate satisfied. |
| exit_financial_status | Enum: CLEAN / RESIDUAL_DUE / WRITTEN_OFF | No | Yes | Set at S6 entry. Required for EXIT_COMPLETED (INV-EX-14). |
| forced_closure | Boolean | Yes (default false) | Yes | True if S6 was reached via P36 forced closure. |
| last_abort_at | Timestamp | No | Yes | Timestamp of last EXIT_ABORTED for this CSP. For P172 cooloff. |
| abort_count | Integer | Yes (default 0) | Yes | Total aborts for this CSP across all exit cycles. |
| connections_total | Integer | No | Yes | Total connections at exit declaration. |
| connections_reassigned | Integer | Yes (default 0) | Yes | Successfully reassigned connections. |
| connections_deactivated | Integer | Yes (default 0) | Yes | Connections deactivated via SYSTEM_DEACTIVATION. |
| connections_remaining | Integer | No | Yes | Connections not yet processed. |
| fpv_types | String[] | No | Yes | FPV violation types if B2 (e.g., VIO-04, VIO-08). For re-entry metadata. |
| integrity_flag | Boolean | Yes (default false) | Yes | True if exit involved any integrity violation. |
| created_at | Timestamp | Yes | No | Record creation. |
| updated_at | Timestamp | Yes | Yes | Last modification. |

**Row-level audit trigger:** Yes — state machine root entity.

**Table: `exit_connections`** (per-connection exit tracking)

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| id | UUID | Yes | No | Primary key. |
| exit_id | UUID (FK) | Yes | No | Reference to exit_states. |
| connection_id | UUID | Yes | No | Connection being processed. |
| csp_id | UUID | Yes | No | Exiting CSP. |
| user_state | Enum: U0/U1/U2 | Yes | Yes | Current user continuity state. |
| reassignment_status | Enum: PENDING / REASSIGNED / DEACTIVATED / U2_BOUNDED | Yes | Yes | Per-connection exit outcome. |
| deactivation_reason | String | No | Yes | If deactivated: EXIT_REALLOCATION_FAILURE or ENFORCEMENT_TERMINAL_ACTION or ZONE_SUPPLY_EXHAUSTED. |
| u2_started_at | Timestamp | No | Yes | When U2 status started. For P134 timer. |
| u2_deadline | Timestamp | No | Yes | P134 expiry. |
| processed_at | Timestamp | No | Yes | When this connection reached terminal state. |
| created_at | Timestamp | Yes | No | Record creation. |
| updated_at | Timestamp | Yes | Yes | Last modification. |

**Row-level audit trigger:** No (tracked by parent + events per Scaffold).

### 3.4 — Parameter Bindings

**Owned parameters (Exit OS):**

| P-number | Name | Type | Default | Owner | Used in | Description |
|---|---|---|---|---|---|---|
| P23 | EX_S2_NOTICE_PERIOD_DAYS | Integer (days) | 14 | Exit OS | TX-05/TX-07, s2_notice_expiry timer | S2 notice period duration |
| P24 | EX_RETRIEVAL_DEADLINE_DAYS | Integer (days) | Symbolic | Exit OS | S5 custody context (passed in EXIT_TRIGGER_SETTLEMENT) | Retrieval deadline for exit-triggered devices. Cannot exceed P20. |
| P25 | EX_R1_RESPONSIVENESS_N | Integer | 3 | Exit OS | R1 pattern detection | R1 responsiveness degradation: N missed events |
| P26 | EX_R1_TASK_NON_COMPLETION_N | Integer | 2 | Exit OS | R1 pattern detection | R1 task non-completion: N failed tasks |
| P27 | EX_R1_WORKFLOW_EVASION_N | Integer | 4 | Exit OS | R1 pattern detection | R1 workflow evasion: N view-without-execute |
| P28 | EX_R1_RESPONSIVENESS_T_DAYS | Integer (days) | 7 | Exit OS | R1 pattern detection | Rolling window for responsiveness pattern |
| P29 | EX_R1_TASK_NON_COMPLETION_T_DAYS | Integer (days) | 5 | Exit OS | R1 pattern detection | Rolling window for task non-completion |
| P30 | EX_R1_WORKFLOW_EVASION_T_DAYS | Integer (days) | 10 | Exit OS | R1 pattern detection | Rolling window for workflow evasion |
| P31 | EX_S3_ROUTING_RESTRICTION_DAYS | Integer (days) | 3 | Exit OS | TX-08, s3_restriction_expiry timer | S3 routing restriction duration |
| P32 | EX_S4_EXECUTION_WINDOW_DAYS | Integer (days) | 21 | Exit OS | TX-09, s4_execution_timeout timer | S4 maximum execution window (hard cutoff) |
| P33 | EX_S5_BASE_DURATION_DAYS | Integer (days) | 7 | Exit OS | s5_base_duration timer | S5 base offboarding duration |
| P34 | EX_POST_EXIT_MONITORING_DAYS | Integer (days) | 90 | Exit OS | EXIT_COMPLETED payload | Post-exit monitoring period from S6. Max 180. |
| P35 | EX_OFFBOARDING_EXTENSION_DAYS | Integer (days) | Symbolic | Exit OS | s5_base_duration timer | Extension unit when S5 gate unresolved |
| P36 | EX_OFFBOARDING_EXTENSION_CAP_DAYS | Integer (days) | Symbolic | Exit OS | TX-10, s5_forced_closure timer | Maximum total S5 duration. Hard ceiling. Tier 1. |
| P37 | EX_B1_ROUTING_VIABILITY_N | Integer | 5 | Exit OS | TX-03 B1 routing viability | N consecutive routing failures |
| P38 | EX_B1_CAPABILITY_VIABILITY_M | Integer | 3 | Exit OS | TX-03 B1 capability viability | M ignored system alerts |
| P39 | EX_B1_ECONOMIC_VIABILITY_T_DAYS | Integer (days) | 60 | Exit OS | TX-03 B1 economic viability | Contribution margin < 0% for T days |
| P132 | EX_S3_TIMEOUT | Integer (days) | TBD | Exit OS | TX-08, s3_reallocation_timeout timer | Max S3 duration before forced S4. Conservative default: 7 days. |
| P133 | EX_COOLOFF_DAYS | Integer (days) | TBD | Exit OS | EXIT_COMPLETED payload (re-entry metadata) | Cooloff from S6 before re-entry. Conservative default: 90 days. |
| P134 | EX_U2_MAX_DAYS | Integer (days) | TBD | Exit OS | u2_max_duration timer | Max U2 duration before auto-deactivation. Conservative default: 30 days. |
| P170 | EX_R1_RESPONSIVENESS_GRACE_HRS | Integer (hours) | 48 | Exit OS | r1_grace_expiry timer | Grace window after R1 responsiveness trigger |
| P171 | EX_R1_TASK_GRACE_HRS | Integer (hours) | 24 | Exit OS | r1_grace_expiry timer | Grace window after R1 task trigger |
| P172 | EX_COOLOFF_ABORT | Integer (days) | TBD | Exit OS | TX-01 guard, abort_cooloff check | Waiting period after abort before new B1. Conservative default: 14 days. |

**External reads (parameters owned by other OSes but consumed by this service):**

| P-number | Name | Owner (OS) | Used in | How consumed |
|---|---|---|---|---|
| P135 | EX_ZONE_INACTIVE_PERSISTENCE | Capacity OS | §5 ZONE_VIABILITY/ZONE_DEFINITION context | Read from event payload (zone viability indicators). Not directly loaded from config. |

> **SD NOTE:** All TBD parameters (P132, P133, P134, P172) use conservative defaults that do not create irreversible consequences. P132 defaults to 7 days (generous reallocation window). P133 defaults to 90 days (long cooloff, conservative). P134 defaults to 30 days (generous U2 window). P172 defaults to 14 days (prevents rapid abort-gaming but not excessively restrictive).

---

## §4 — Event Emission Rules

> **CANONICAL vs INTERNAL:** Events classified below. INTERNAL events use publishEvent() for in-process decoupling but must never route through HttpRoutingPublisher.

> **Exit two-field model (WHY + HOW for deactivation):** When XS emits SYSTEM_DEACTIVATION, the deactivation_reason field captures WHY (EXIT_REALLOCATION_FAILURE or ENFORCEMENT_TERMINAL_ACTION). The downstream CLS completion_type captures HOW. These are separate concerns owned by separate services.

---

### Event: EXIT_INITIATED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | XS (this service) — confirmed against ESR v2.19 |
| Java record name | ExitInitiated |
| Trigger condition | TX-01 through TX-04: S0->S1 transition (any exit type) |
| Idempotency key | cspId + exitId |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (req), CS (req), ACS (req), CCS (req), CIS (req), projection layer (non-required). **ONB removed** — ONB consumes EXIT_COMPLETED, not EXIT_INITIATED. CIS added — must terminate active CI plans on exit initiation. [FIX-06] |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated at publication |
| aggregateType | String | Yes | "ExitState" |
| cspId | UUID | Yes | Exiting CSP |
| exitId | UUID | Yes | Exit record ID |
| exitType | Enum: VOLUNTARY / B1 / B2 | Yes | Must be valid enum. Short-form serialization. [FIX-07] |
| exitReasonCode | String | Yes | Specific trigger code |
| triggerSource | String | Yes | Source service/command |
| initiatedAt | Instant | Yes | S1 entry timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering inbound event |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: EXIT_STAGE_CHANGED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | XS (this service) |
| Java record name | ExitStageChanged |
| Trigger condition | Any state transition TX-05 through TX-10 (S1->S2, S2->S3, S3->S4, S4->S5, S5->S6) |
| Idempotency key | cspId + previousStage + newStage + transitionedAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | CS (req), DAS (req), ACS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "ExitState" |
| cspId | UUID | Yes | Exiting CSP |
| exitId | UUID | Yes | Exit record ID |
| previousStage | Enum: S0/S1/S2/S3/S4/S5 | Yes | State before transition |
| newStage | Enum: S1/S2/S3/S4/S5/S6 | Yes | State after transition |
| stageReason | String | Yes | Why transition occurred (NOTICE_EXPIRED, R2_DETECTED, RESTRICTION_EXPIRED, REALLOCATION_TIMEOUT, EXECUTION_EXPIRED, ALL_USERS_PROCESSED, NO_VIABLE_TRANSITIONS, GATES_SATISFIED, FORCED_CLOSURE_P36) |
| riskState | Enum: R0/R1/R2 | Yes | Current risk state at transition |
| exitType | Enum: VOLUNTARY / B1 / B2 | Yes | Exit type (immutable context). Short-form serialization. [FIX-07] |
| transitionedAt | Instant | Yes | Transition timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering event |
| occurredAt | Instant | Yes | Publication timestamp |

**Governance:** Downstream contracts must declare which stages they consume. Open-ended subscription is not permitted per ESR governance.

---

### Event: EXIT_COMPLETED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | XS (this service) |
| Java record name | ExitCompleted |
| Trigger condition | TX-10: S5->S6 transition (normal gate satisfaction or P36 forced closure) |
| Idempotency key | cspId + exitId |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (req), CS (req), ACS (req), CCS (req), ONB, projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "ExitState" |
| cspId | UUID | Yes | Exiting CSP |
| exitId | UUID | Yes | Exit record ID |
| exitType | Enum: VOLUNTARY / B1 / B2 | Yes | Immutable exit type. Short-form serialization. [FIX-07] |
| exitReasonCode | String | Yes | Original trigger code |
| exclusionFlags | String[] | No | Exclusion flags derived from exit record. Populated if B2 or integrity_flag=true. Maps to Exclusion Policy codes. Empty array if none. [FIX-04] |
| riskStateAtExit | Enum: R0/R1/R2 | Yes | Final risk state |
| integrityFlag | Boolean | Yes | True if any integrity violation during exit |
| fpvTypes | String[] | No | VIO codes if B2. Empty array if none. |
| exitFinancialStatus | Enum: CLEAN / RESIDUAL_DUE / WRITTEN_OFF | Yes | INV-EX-14. Must not be null. |
| forcedClosure | Boolean | Yes | True if P36 forced closure |
| custodyResolved | Boolean | Yes | Whether custody gate was satisfied |
| settlementComplete | Boolean | Yes | Whether settlement gate was satisfied |
| connectionsReassigned | Integer | Yes | Count reassigned |
| connectionsDeactivated | Integer | Yes | Count deactivated |
| postExitMonitoringDays | Integer | Yes | P34 value |
| cooloffDays | Integer | Yes | P133 value for re-entry |
| completedAt | Instant | Yes | S6 entry timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering event |
| occurredAt | Instant | Yes | Publication timestamp |

**Governance:** Terminal event. exit_metadata package consumed by Onboarding Service for re-entry evaluation per BDN-EX-02 and Exclusion Policy v1.0.

---

### Event: EXIT_ABORTED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | XS (this service) |
| Java record name | ExitAborted |
| Trigger condition | TX-11/TX-12/TX-13: B1 abort before S4 |
| Idempotency key | cspId + exitId + abortedAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (req), CCS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "ExitState" |
| cspId | UUID | Yes | CSP whose exit was aborted |
| exitId | UUID | Yes | Exit record being aborted |
| exitStateAtAbort | Enum: S1/S2/S3 | Yes | Must be < S4 |
| abortReason | Enum: CSP_REQUESTED / ENFORCEMENT_CLEARED | Yes | CSP voluntary abort or enforcement recovery. Both values registered in ESR v2.19. |
| enforcementPostureAtAbort | String | No | Posture context if enforcement-triggered |
| abortedAt | Instant | Yes | Abort timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of abort request |
| occurredAt | Instant | Yes | Publication timestamp |

**Governance:** Exit abort permitted only before S4 per INV-EX-12 (BDN-EX-01). T_COOLOFF_ABORT (P172) applied after abort.

---

### Event: REALLOCATION_TIMEOUT_REACHED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | XS (this service) |
| Java record name | ReallocationTimeoutReached |
| Trigger condition | s3_reallocation_timeout_check timer: time_in_S3 >= P132 |
| Idempotency key | cspId + exitId + timedOutAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "ExitState" |
| cspId | UUID | Yes | Exiting CSP |
| exitId | UUID | Yes | Exit record ID |
| connectionsReassigned | Integer | Yes | Successfully reassigned before timeout |
| connectionsRemaining | Integer | Yes | Not reassigned — will receive SYSTEM_DEACTIVATION |
| timeoutDuration | Integer | Yes | P132 value at time of timeout |
| timedOutAt | Instant | Yes | Timeout timestamp |
| actor | String | Yes | "scheduler" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | Null (timer-initiated) |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: SYSTEM_DEACTIVATION

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **SIDE-EFFECT-SENSITIVE** (triggers per-connection deactivation in CLS — irreversible) |
| Authorised emitter | XS (this service) — sole OS-level emitter per Exit OS v1.7 §7.2 |
| Java record name | SystemDeactivation |
| Trigger condition | Scenario A: reallocation failure at/after S4. Scenario B: B2 integrity termination immediate. Scenario C: U2 duration exceeded (P134). One event per connection_id — batch prohibited. |
| Idempotency key | connectionId + exitId |
| Emit timing | TRANSACTIONAL |
| Routing targets | CLS (req) — sole consumer |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Connection" |
| connectionId | UUID | Yes | Target connection for deactivation |
| exitCspId | UUID | Yes | CSP whose exit triggered this |
| triggerReferenceId | UUID | Yes | Exit record ID for traceability |
| exitState | Enum: S0/S1/S2/S3/S4/S5/S6 | Yes | Exit state at deactivation decision |
| deactivationReason | Enum: EXIT_REALLOCATION_FAILURE / ENFORCEMENT_TERMINAL_ACTION / ZONE_SUPPLY_EXHAUSTED | Yes | WHY — Scenario A (reallocation failed), B (B2 integrity termination), or C (U2 zone inactive). All values registered in ESR v2.19. |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering event |
| occurredAt | Instant | Yes | Publication timestamp |

**Emission rules:**
1. One event per connection_id. Batch prohibited.
2. Scenario A: emitted after reroute attempt fails, at/after S4.
3. Scenario B: emitted immediately upon B2 trigger.
4. Scenario C: emitted when U2 duration > P134 (ZONE_SUPPLY_EXHAUSTED). ESR v2.19 registered.
5. Valid for any non-terminal connection state.

---

### Event: EXIT_TRIGGER_USER_STATE_CHANGE

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **SIDE-EFFECT-SENSITIVE** (triggers user state updates via CLS — connection lifecycle impact) |
| Authorised emitter | XS (this service) |
| Java record name | ExitTriggerUserStateChange |
| Trigger condition | S3 entry (TX-06/TX-07) or S4 entry (TX-08) — user continuity state changes |
| Idempotency key | cspId + exitState + userState + triggeredAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | CLS (req), projection layer (non-required) |

> **ROUTING NOTE (XS-F3 — OI-XS-08 RESOLVED):** EXIT_TRIGGER_USER_STATE_CHANGE targets CLS directly. CLS translates CSP-level user state change into connection-level lifecycle events that DAS already consumes. No new event needed — existing CLS→DAS event chain is sufficient (CLS emits CL_CONNECTION_ACTIVATED, CL_CONNECTION_DEACTIVATED, etc. which DAS consumes for allocation impact). OI-XS-08 RESOLVED.
>
> **ROUTING ANNOTATION [FIX-20]:** ESR Routing Registry v1.10 row 44 originally said DAS (req). Scaffold S08 said CLS (req). **Spec follows Scaffold** — CLS is correct consumer. ESR row 44 has been reconciled. If discrepancy resurfaces, Scaffold is authoritative for this event per OI-XS-08 resolution.

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "ExitState" |
| cspId | UUID | Yes | CSP in exit process |
| exitId | UUID | Yes | Exit record ID |
| exitState | Enum: S3 / S4 | Yes | Must be S3 or S4 |
| userState | Enum: U0 / U1 / U2 | Yes | U0=continuing, U1=responsibility changing, U2=temporarily unavailable |
| triggerReferenceId | UUID | Yes | Exit record for traceability |
| triggeredAt | Instant | Yes | Trigger timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering event |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: EXIT_TRIGGER_UPSIDE_PAUSE

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **SIDE-EFFECT-SENSITIVE** (triggers upside pause in CS — compensation impact) |
| Authorised emitter | XS (this service) |
| Java record name | ExitTriggerUpsidePause |
| Trigger condition | R2 detection (immediate) OR S3 entry for non-R2 exits |
| Idempotency key | cspId + triggerReason + triggerReferenceId |
| Emit timing | TRANSACTIONAL |
| Routing targets | CS (req) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "ExitState" |
| cspId | UUID | Yes | CSP whose upside is paused |
| exitId | UUID | Yes | Exit record ID |
| triggerReason | Enum: R2_DETECTION / S3_ENTRY | Yes | WHY upside is paused |
| exitState | Enum: S0/S1/S2/S3/S4/S5/S6 | Yes | Exit state at pause trigger |
| triggerReferenceId | UUID | Yes | Exit record for traceability |
| triggeredAt | Instant | Yes | Trigger timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering event |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: EXIT_TRIGGER_SETTLEMENT

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **SIDE-EFFECT-SENSITIVE** (triggers financial settlement in CS + PS — money movement) |
| Authorised emitter | XS (this service) |
| Java record name | ExitTriggerSettlement |
| Trigger condition | S5 entry (TX-09) for TRANCHE_1. Custody confirmation/write-off received for TRANCHE_2. |
| Idempotency key | cspId + settlementType + triggerReferenceId |
| Emit timing | TRANSACTIONAL |
| Routing targets | CS (req), PS (req) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "ExitState" |
| cspId | UUID | Yes | CSP entering settlement |
| exitId | UUID | Yes | Exit record ID |
| exitState | Enum: S5 | Yes | Fixed: S5 |
| settlementType | Enum: TRANCHE_1 / TRANCHE_2 | Yes | TRANCHE_1 at S5 entry; TRANCHE_2 after custody |
| triggerReferenceId | UUID | Yes | Exit record for traceability |
| triggeredAt | Instant | Yes | Settlement trigger timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering event |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: EXIT_TRIGGER_OFFBOARD_EXTEND [FIX-10]

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **SIDE-EFFECT-SENSITIVE** (triggers offboarding extension actions in downstream services — timeline impact) |
| Authorised emitter | XS (this service) |
| Java record name | ExitTriggerOffboardExtend |
| Trigger condition | s5_base_duration_check timer: S5 base duration (P33) exceeded AND gates unresolved AND not at P36 cap. Emitted per extension cycle. |
| Idempotency key | cspId + extensionCount + triggeredAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | PS (req) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "ExitState" |
| cspId | UUID | Yes | CSP whose offboarding is extended |
| exitId | UUID | Yes | Exit record ID |
| extensionCount | Integer | Yes | Current extension number (1-based) |
| extensionDays | Integer | Yes | P35 value — days added per extension |
| newDeadline | Instant | Yes | Updated s5_base_deadline after extension |
| absoluteDeadline | Instant | Yes | P36 absolute cap (unchanged) |
| custodyResolved | Boolean | Yes | Current custody gate status |
| settlementComplete | Boolean | Yes | Current settlement gate status |
| triggerReferenceId | UUID | Yes | Exit record for traceability |
| triggeredAt | Instant | Yes | Extension trigger timestamp |
| actor | String | Yes | "scheduler" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | Null (timer-initiated) |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: EXIT_STATE_CHANGED (INTERNAL)

| Field | Value |
|---|---|
| Classification | **INTERNAL** (service-only, no HttpRoutingPublisher dispatch) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | XS (this service) |
| Java record name | ExitStateChanged |
| Trigger condition | Any state transition (TX-01 through TX-13) — emitted alongside the specific canonical event |
| Idempotency key | cspId + previousState + newState + occurredAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | **None** — internal only. Persisted to event_publication for Fivetran CDC -> Snowflake analytics. Not dispatched to any service. |

**Purpose:** Audit trail per transition for analytics and Snowflake replay. Does NOT replace specific canonical events. Per CLS pattern (Lesson #3), generic state-changed events are INTERNAL.

**Routing prohibition:** EXIT_STATE_CHANGED must not be registered in the routing registry and must not have any HttpRoutingPublisher dispatch configuration. If routing registry contains an entry for EXIT_STATE_CHANGED, that is a deployment error. §11.5 S-09 must verify this.

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "ExitState" |
| cspId | UUID | Yes | Exiting CSP |
| exitId | UUID | Yes | Exit record ID |
| previousState | Enum | Yes | State before transition |
| newState | Enum | Yes | State after transition |
| transitionId | String | Yes | TX-01 through TX-13 |
| riskState | Enum: R0/R1/R2 | Yes | Risk state at transition |
| exitType | Enum: VOLUNTARY / B1 / B2 | Yes | Exit type (immutable context). Short-form serialization. [FIX-07] |
| stageReason | String | No | Why transition occurred |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of inbound event |
| occurredAt | Instant | Yes | Publication timestamp |

---

## §5 — Event Consumption Rules

> **AGENT RULE:** Implement an HTTP endpoint for every event listed. ServiceAuthorizationFilter handles authorization automatically. For unlisted endpoints: return 404. Log UNLISTED_EVENT_RECEIVED.

### §5.0 — OS Signal → ESR Event → Handler Mapping [FIX-17]

> **Purpose:** Complete mapping of all OS-level signals to their ESR event names and XS handler actions. This table is the single source of truth for what XS listens to and how it responds.

| # | OS Signal (Exit OS v1.7) | ESR Event Name | Source Service | XS Handler Action | Executable? |
|---|---|---|---|---|---|
| 1 | Routing failure accumulation | ALLOC_STATE_ROUTING_FAILURE | DAS | B1 routing viability (P37 threshold) → TX-03 | Yes |
| 2 | Zone supply state | ALLOC_STATE_ZONE_SUPPLY | DAS | Condition input for U2 assessment. **Not a trigger.** [FIX-14] | Yes (condition) |
| 3 | Quality at-risk signal | QUAL_STATE_AT_RISK | QS | **Early warning/monitoring only.** Does NOT trigger B1. [FIX-08] | Yes (monitoring) |
| 4 | Quality non-compliant signal | QUAL_STATE_NON_COMPLIANT | QS | B1 capability trigger (P38 threshold) → TX-03 [FIX-08] | Yes |
| 5 | CI exhaustion / exit recommended | CI_EXIT_RECOMMENDED | CIS | B1 forced exit → TX-02 | Yes |
| 6 | CI terminated by exit | CI_TERMINATED_BY_EXIT | CIS | Metadata recording. **BEYOND OS CONTRACT.** [FIX-13] | Yes (metadata) |
| 7 | Enforcement posture change | ENFORCEMENT_POSTURE_UPDATED | ES | B2 trigger (TERMINATED+INTEGRITY) → TX-04. R1 candidate (SUSPENDED). [FIX-01] | Yes |
| 8 | Device write-off confirmed | DEVICE_WRITE_OFF_CONFIRMED | ACS | S5 custody gate (alternate path — write-off) | Yes |
| 9 | Custody confirmed (all returned) | CUSTODY_CONFIRMED | ACS | S5 custody gate (primary path — returned) [FIX-03] | Yes |
| 10 | Coverage alternate available | COVERAGE_STATE_ALTERNATE_AVAILABLE | CCS | S4 gate condition input | Yes |
| 11 | Zone viability | ZONE_VIABILITY | CCS | Informational/advisory. **BEYOND OS CONTRACT.** [FIX-13] | Yes (advisory) |
| 12 | Zone definition | ZONE_DEFINITION | CCS | Zone context cache update. **BEYOND OS CONTRACT.** [FIX-13] | Yes (cache) |
| 13 | Zone inactive declared | ZONE_INACTIVE_DECLARED | CCS | U2 deactivation trigger for affected connections [FIX-09] | Yes |
| 14 | Zone inactive reversed | ZONE_INACTIVE_REVERSED | CCS | Informational — zone reactivated [FIX-09] | Yes (info) |
| 15 | Settlement execution complete | SETTLEMENT_EXECUTION_COMPLETE | PS | S5 settlement gate satisfaction | Yes |
| 16 | Contribution margin signal (economic) | (none — no CS event exists) | CS | **v1 INACTIVE — P39 deferred to v2.** [FIX-02] | No |
| 17 | Behavioral pattern signals (R1) | (none — no event source exists) | (none) | **v1 INACTIVE — R1 deferred to v2. Schema retained, transitions inert.** [FIX-05] | No |

---

### Consumed event: ALLOC_STATE_ROUTING_FAILURE

| Field | Value |
|---|---|
| Published by | DAS (allocation-svc) |
| HTTP endpoint | POST /exit/routing-failure |
| State derivation | **TRUTH-DERIVED** — XS evaluates B1 routing viability from accumulated failure count, not from event sequence |
| Authorization | ServiceAuthorizationFilter verifies caller is allocation-svc via Permit.io. Unauthorized -> 403 + LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | zone_id must be non-null; connection_id must be non-null; failure_reason must be valid enum (NO_ELIGIBLE_CSP / ALL_CAPS_FULL / ZONE_INELIGIBLE); allocation_cycle must be non-null. If CSP has active connections in the reported zone, validate csp_id linkage. |
| Action on receipt | Increment routing failure counter for the CSP associated with the zone. If failure count >= P37 in rolling window (7 days), evaluate B1 routing viability exit trigger. If threshold met and no active exit exists for this CSP, initiate S0->S1 transition with exit_type = B1, exit_reason_code = ROUTING_VIABILITY_FAILURE. [FIX-07] |
| Guard condition | zone_id maps to a zone where exiting CSP has connections. Failure count evaluated per CSP, not per zone. |
| Guard failure behavior | Return 200 (acknowledge receipt, no action). Log LOG_ROUTING_FAILURE_NO_CSP_MATCH. |
| Idempotency check | processed_events: event_id. Duplicate -> return 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries automatically. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| zone_id | String | Yes | Zone in which routing failed |
| connection_id | UUID | Yes | Connection for which routing failed |
| failure_reason | Enum: NO_ELIGIBLE_CSP / ALL_CAPS_FULL / ZONE_INELIGIBLE | Yes | Structural failure reason |
| allocation_cycle | String | Yes | Allocation cycle identifier |
| failed_at | ISO-8601 UTC | Yes | Timestamp |

---

### Consumed event: ALLOC_STATE_ZONE_SUPPLY

> **CONDITION, NOT TRIGGER** [FIX-14]: ALLOC_STATE_ZONE_SUPPLY is a condition input (zone supply snapshot), not a direct exit trigger. It updates zone context used for U2 assessment during S4+ but does not independently initiate any exit or state transition. Reclassified from potential B1 trigger to condition-only input.

| Field | Value |
|---|---|
| Published by | DAS (allocation-svc) |
| HTTP endpoint | POST /exit/zone-supply |
| State derivation | **TRUTH-DERIVED** — XS uses zone supply state as **condition input** to U2 assessment (not as exit trigger). [FIX-14] |
| Authorization | ServiceAuthorizationFilter verifies caller is allocation-svc. Unauthorized -> 403 + LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | zone_id must be non-null; supply_state must be valid enum (ADEQUATE / CONSTRAINED / CRITICAL / NO_SUPPLY); eligible_csp_count >= 0; active_connection_count >= 0. |
| Action on receipt | Update zone supply snapshot for this zone. If supply_state = NO_SUPPLY, flag connections in this zone served by an exiting CSP as U2 candidates. Update exit_connections records for connections entering U2 status. If exit already in S4+ and zone has NO_SUPPLY, connections may be classified U2 with P134 timer started. |
| Guard condition | Zone exists in XS zone context. |
| Guard failure behavior | Return 200 (acknowledge, no action). Log LOG_ZONE_SUPPLY_UNKNOWN_ZONE. |
| Idempotency check | processed_events: event_id. Duplicate -> return 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| zone_id | String | Yes | Zone being reported |
| supply_state | Enum: ADEQUATE / CONSTRAINED / CRITICAL / NO_SUPPLY | Yes | Current routing supply state |
| eligible_csp_count | Integer | Yes | Eligible CSPs in zone |
| active_connection_count | Integer | Yes | Active connections in zone |
| cycle_id | String | Yes | Allocation cycle |
| assessed_at | ISO-8601 UTC | Yes | Assessment timestamp |

---

### Consumed event: QUAL_STATE_AT_RISK

| Field | Value |
|---|---|
| Published by | QS (quality-svc) |
| HTTP endpoint | POST /exit/quality-at-risk |
| State derivation | **TRUTH-DERIVED** — XS uses quality signals as B1 early warning input, not sequence-dependent |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc. Unauthorized -> 403 + LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must be non-null; sla_domain must be valid enum (INSTALLATION_INTEGRITY / SERVICE_RESOLUTION / SERVICE_STABILITY / COMPLAINT_EXPERIENCE); measurement_cycle must be non-null. |
| Action on receipt | **Early warning/monitoring only — does NOT trigger B1 exits.** [FIX-08] Record quality signal for CSP. Log as early warning input. If active exit exists, record as informational risk context (not R1 escalation trigger). B1 capability trigger is now exclusively via QUAL_STATE_NON_COMPLIANT (sustained non-compliance, not at-risk). |
| Guard condition | csp_id exists in system. |
| Guard failure behavior | Return 200 (no action). Log LOG_QUALITY_AT_RISK_UNKNOWN_CSP. |
| Idempotency check | processed_events: event_id. Duplicate -> return 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| csp_id | String | Yes | CSP at risk |
| zone_id | String | Yes | Zone of assessment |
| sla_domain | Enum: INSTALLATION_INTEGRITY / SERVICE_RESOLUTION / SERVICE_STABILITY / COMPLAINT_EXPERIENCE | Yes | SLA domain |
| measurement_cycle | String | Yes | Cycle reference |
| assessed_at | ISO-8601 UTC | Yes | Assessment timestamp |

---

### Consumed event: CI_EXIT_RECOMMENDED

| Field | Value |
|---|---|
| Published by | CIS (intervention-svc) |
| HTTP endpoint | POST /exit/ci-exit-recommended |
| State derivation | **SEQUENCE-DEPENDENT** — exit cannot be initiated if one already exists for this CSP |
| Authorization | ServiceAuthorizationFilter verifies caller is intervention-svc. Unauthorized -> 403 + LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must be non-null; intervention_id must be non-null; exit_reason must be valid enum (NON_COMPLIANT_PERSISTENT / INTERVENTION_FAILED / REPEATED_RELAPSE); intervention_duration_cycles >= 1; final_quality_state must be valid enum. |
| Action on receipt | Initiate B1 forced exit: S0->S1 with exit_type = B1, exit_reason_code = CI_EXIT_RECOMMENDED. This is the CI exhaustion gate on B1 (BDN-ENF-01). If active exit already exists for this CSP, absorb as risk signal — exit type unchanged (INV-EXO-05). [FIX-07] |
| Guard condition | No active exit for csp_id (state != S0 means exit already in progress). |
| Guard failure behavior | If active exit exists: return 200 (idempotent — exit already underway). Log LOG_CI_EXIT_ALREADY_IN_PROGRESS. |
| Idempotency check | processed_events: event_id. Duplicate -> return 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| intervention_id | UUID | Yes | CI intervention record |
| csp_id | UUID | Yes | CSP recommended for exit |
| exit_reason | Enum: NON_COMPLIANT_PERSISTENT / INTERVENTION_FAILED / REPEATED_RELAPSE | Yes | Why exit recommended |
| intervention_duration_cycles | Integer | Yes | Cycles elapsed during intervention |
| final_quality_state | Enum: AT_RISK / NON_COMPLIANT | Yes | QS state at recommendation |
| recommended_at | ISO-8601 UTC | Yes | Recommendation timestamp |

---

### Consumed event: CI_TERMINATED_BY_EXIT

> **BEYOND OS CONTRACT** [FIX-13]: CI_TERMINATED_BY_EXIT is consumed by XS per ESR v2.19 routing, but Exit OS v1.7 does not define a state transition handler for this event. XS records it as metadata (CI intervention closed, taper lifted) for audit trail and S4 readiness context. No state machine transition is triggered by this event.

| Field | Value |
|---|---|
| Published by | CIS (intervention-svc) |
| HTTP endpoint | POST /exit/ci-terminated-by-exit |
| State derivation | **TRUTH-DERIVED** — acknowledgement signal; XS does not change state based on this. **BEYOND OS CONTRACT.** |
| Authorization | ServiceAuthorizationFilter verifies caller is intervention-svc. Unauthorized -> 403 + LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must be non-null; intervention_id must be non-null; exit_type must be VOLUNTARY; taper_lifted must be Boolean. |
| Action on receipt | Record CI termination confirmation. Update exit record metadata: CI intervention closed. Taper lifted. No state transition triggered. Used for audit trail and S4 readiness assessment. |
| Guard condition | Active exit exists for csp_id. |
| Guard failure behavior | Return 200 (no action if no active exit). Log LOG_CI_TERMINATED_NO_ACTIVE_EXIT. |
| Idempotency check | processed_events: event_id. Duplicate -> return 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| intervention_id | UUID | Yes | CI intervention record |
| csp_id | UUID | Yes | CSP whose CI was terminated |
| exit_type | String | Yes | "VOLUNTARY" |
| support_disbursed_total | Decimal | No | Total support disbursed |
| taper_lifted | Boolean | Yes | True = routing taper lifted |
| terminated_at | ISO-8601 UTC | Yes | Termination timestamp |

---

### Consumed event: DEVICE_WRITE_OFF_CONFIRMED

| Field | Value |
|---|---|
| Published by | ACS (custody-svc) |
| HTTP endpoint | POST /exit/device-write-off-confirmed |
| State derivation | **TRUTH-DERIVED** — XS evaluates custody gate from accumulated device statuses, not event order |
| Authorization | ServiceAuthorizationFilter verifies caller is custody-svc. Unauthorized -> 403 + LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | netbox_id must be non-null; csp_id must be non-null. Active exit must exist for this csp_id in S5. |
| Action on receipt | Record device write-off as custody resolution for the device. Write-off satisfies custody gate (BDN-ACS-01). If ALL devices for this CSP are now terminal (returned or written off), set custody_resolved = true, custody_resolved_at = now. If custody_resolved AND settlement_complete, trigger S5->S6 transition. Also emit EXIT_TRIGGER_SETTLEMENT with settlement_type = TRANCHE_2 (deposit reconciliation post-write-off). |
| Guard condition | Active exit for csp_id in S5. Device belongs to this CSP. |
| Guard failure behavior | If no exit in S5: return 200 (idempotent — exit may have already completed). Log LOG_WRITE_OFF_NO_ACTIVE_S5_EXIT. |
| Idempotency check | processed_events: event_id. Duplicate -> return 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| netbox_id | UUID | Yes | Device written off |
| csp_id | UUID | Yes | CSP owning the device |
| accrued_carry_fee | Decimal | Yes | Total carry fee accrued |
| carry_fee_cap | Decimal | Yes | P160 cap |
| device_value | Decimal | Yes | P161 device value |
| total_liability | Decimal | Yes | Total liability |
| deposit_forfeited | Decimal | Yes | Deposit forfeited |
| residual | Decimal | Yes | Residual amount |
| confirmed_at | ISO-8601 UTC | Yes | Confirmation timestamp |

---

### Consumed event: COVERAGE_STATE_ALTERNATE_AVAILABLE

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /exit/coverage-state-alternate-available |
| State derivation | **TRUTH-DERIVED** — XS uses latest coverage assessment for S4 decisions |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. Unauthorized -> 403 + LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | zone_id must be non-null; exiting_csp_id must be non-null; coverage_state must be Boolean; aggregate_headroom >= 0; eligible_csp_count >= 0. |
| Action on receipt | Update zone coverage snapshot. If coverage_state = false and exit in S4, flag connections in this zone as candidates for U2 or SYSTEM_DEACTIVATION (no alternate supply). Used as input to S4 gate condition (3): no viable transitions = coverage_state false AND all users at terminal status. |
| Guard condition | Active exit exists for exiting_csp_id. |
| Guard failure behavior | Return 200 (no action). Log LOG_COVERAGE_NO_ACTIVE_EXIT. |
| Idempotency check | processed_events: event_id. Duplicate -> return 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| zone_id | String | Yes | Zone assessed |
| exiting_csp_id | UUID | Yes | CSP whose exit triggered assessment |
| coverage_state | Boolean | Yes | True = alternate supply exists |
| aggregate_headroom | Integer | Yes | Headroom across eligible CSPs |
| eligible_csp_count | Integer | Yes | Eligible CSPs excluding exiting |
| assessed_at | ISO-8601 UTC | Yes | Assessment timestamp |

---

### Consumed event: ZONE_VIABILITY

> **BEYOND OS CONTRACT** [FIX-13]: ZONE_VIABILITY is consumed by XS per ESR v2.19 routing, but Exit OS v1.7 does not define a handler for this event. XS implementation treats this as informational/advisory only. No state transitions, no B1 triggers, no risk escalations derive from this event alone. Zone viability data is stored in exit_zone_context for diagnostic context only.

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /exit/zone-viability |
| State derivation | **TRUTH-DERIVED** — advisory input, no state transition dependency. **BEYOND OS CONTRACT.** |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. Unauthorized -> 403 + LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | zone_id must be non-null; viability_indicators object must contain demand_supply_ratio, csp_health, coverage_ratio. |
| Action on receipt | Update zone viability snapshot. Used as input for B1 economic viability assessment (alongside contribution margin data). No direct state transition triggered. Informational for exit decision quality. |
| Guard condition | zone_id recognized. |
| Guard failure behavior | Return 200 (no action). Log LOG_ZONE_VIABILITY_UNKNOWN_ZONE. |
| Idempotency check | processed_events: event_id. Duplicate -> return 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| zone_id | String | Yes | Zone assessed |
| viability_indicators | Object | Yes | Contains demand_supply_ratio, csp_health, coverage_ratio |
| assessed_at | ISO-8601 UTC | Yes | Assessment timestamp |

---

### Consumed event: ZONE_DEFINITION

> **BEYOND OS CONTRACT** [FIX-13]: ZONE_DEFINITION is consumed by XS per ESR v2.19 routing, but Exit OS v1.7 does not define a handler for this event. XS implementation treats this as a zone context cache update only. No state transitions derive from zone definition changes alone.

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /exit/zone-definition |
| State derivation | **TRUTH-DERIVED** — zone context update, latest definition wins. **BEYOND OS CONTRACT.** |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. Unauthorized -> 403 + LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | zone_id must be non-null; zone_version >= 1; zone_status must be valid enum (ACTIVE / RETIRED). |
| Action on receipt | Update zone definition cache. If zone_status = RETIRED, flag any connections in this zone for an exiting CSP as requiring immediate U2 or deactivation handling. Used for exit routing context — not a direct state trigger. |
| Guard condition | None — always accept valid zone definitions. |
| Guard failure behavior | N/A — always accepted. |
| Idempotency check | processed_events: event_id. Duplicate -> return 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| zone_id | String | Yes | Zone being defined |
| zone_version | Integer | Yes | Definition version |
| zone_status | Enum: ACTIVE / RETIRED | Yes | Whether zone is operational |
| effective_cycle | String | Yes | Effective cycle |
| defined_at | ISO-8601 UTC | Yes | Definition timestamp |

---

### Consumed event: SETTLEMENT_EXECUTION_COMPLETE

| Field | Value |
|---|---|
| Published by | PS (payment-svc) |
| HTTP endpoint | POST /exit/settlement-execution-complete |
| State derivation | **SEQUENCE-DEPENDENT** — requires exit in PENDING state S5 |
| Authorization | ServiceAuthorizationFilter verifies caller is payment-svc via Permit.io. Unauthorized -> 403 + LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | cspId must be non-null; settlementId must be non-null and match current exit settlement; exitFinancialStatus must be valid enum (CLEAN / RESIDUAL_DUE / WRITTEN_OFF); settledAmount >= 0; residualAmount >= 0; completedAt must be valid ISO-8601. |
| Action on receipt | S5->S6 gate satisfaction. On receipt, mark settlement_complete = true, record exitFinancialStatus, settledAmount, residualAmount. Check if all gates satisfied (custody_resolved AND settlement_complete). If yes, transition to S6 — emit EXIT_COMPLETED with exit_financial_status derived from exitFinancialStatus. If custody gate not yet satisfied, remain in S5 and await custody resolution. |
| Guard condition | Exit must be in S5. settlementId must match current exit settlement. |
| Guard failure behavior | If no exit in S5: return 200 (idempotent — exit may have already completed). Log LOG_SETTLEMENT_COMPLETE_NO_S5_EXIT. If settlementId mismatch: return 422 + LOG_SETTLEMENT_ID_MISMATCH. |
| Idempotency check | processed_events: settlementId. Duplicate -> return 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR):**

| Field | Type | Required | Description |
|---|---|---|---|
| cspId | UUID | Yes | CSP whose settlement completed |
| settlementId | UUID | Yes | Settlement record identifier |
| exitFinancialStatus | Enum: CLEAN / RESIDUAL_DUE / WRITTEN_OFF | Yes | Financial outcome of settlement |
| settledAmount | Decimal | Yes | Amount settled |
| residualAmount | Decimal | Yes | Residual amount remaining |
| completedAt | ISO-8601 UTC | Yes | Settlement completion timestamp |

---

### Consumed event: ENFORCEMENT_POSTURE_UPDATED [FIX-01]

| Field | Value |
|---|---|
| Published by | ES (enforcement-svc) |
| HTTP endpoint | POST /exit/enforcement-posture-updated |
| State derivation | **TRUTH-DERIVED** — XS evaluates B2 trigger from posture + integrity_flag combination |
| Authorization | ServiceAuthorizationFilter verifies caller is enforcement-svc. Unauthorized -> 403 + LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must be non-null; posture must be valid enum (ACTIVE / SUSPENDED / TERMINATED); integrity_flag must be Boolean. |
| Action on receipt | **Case 1: posture=TERMINATED AND integrity_flag=true** → B2 integrity trigger. If no active exit, initiate S0->S1 with exit_type=B2, exit_reason_code=FPV_CONFIRMED via TX-04. If active exit exists, escalate risk to R2 (INV-EXO-03). **Case 2: posture=SUSPENDED** → R1 candidate signal. Record as behavioral risk signal input. Evaluate R1 escalation per P25-P30 thresholds and grace windows (P170/P171). Does NOT directly trigger exit. **Case 3: posture=TERMINATED AND integrity_flag=false** → Log LOG_ENFORCEMENT_TERMINATED_NO_INTEGRITY, no action (enforcement termination without integrity is not an XS trigger). **Case 4: posture=ACTIVE** → Informational only, no action. |
| Guard condition | csp_id exists in system. |
| Guard failure behavior | Return 200 (no action). Log LOG_ENFORCEMENT_POSTURE_UNKNOWN_CSP. |
| Idempotency check | processed_events: event_id. Duplicate -> return 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| csp_id | UUID | Yes | CSP whose enforcement posture changed |
| posture | Enum: ACTIVE / SUSPENDED / TERMINATED | Yes | New enforcement posture |
| integrity_flag | Boolean | Yes | True if integrity violation confirmed (FPV-grade) |
| fpv_types | String[] | No | VIO codes if integrity_flag=true |
| posture_changed_at | ISO-8601 UTC | Yes | Posture change timestamp |

---

### Consumed event: CUSTODY_CONFIRMED [FIX-03]

| Field | Value |
|---|---|
| Published by | ACS (custody-svc) |
| HTTP endpoint | POST /exit/custody-confirmed |
| State derivation | **TRUTH-DERIVED** — XS evaluates custody gate from accumulated device statuses |
| Authorization | ServiceAuthorizationFilter verifies caller is custody-svc. Unauthorized -> 403 + LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must be non-null. Active exit must exist for this csp_id in S5. all_devices_terminal must be true. |
| Action on receipt | **Primary S5 custody resolution path.** Set custody_resolved = true, custody_resolved_at = now. If custody_resolved AND settlement_complete, trigger S5->S6 transition via TX-10. This is the normal-path custody gate satisfaction (all devices returned). DEVICE_WRITE_OFF_CONFIRMED is the alternate path (devices written off). Both satisfy the same custody gate. |
| Guard condition | Active exit for csp_id in S5. all_devices_terminal = true. |
| Guard failure behavior | If no exit in S5: return 200 (idempotent). Log LOG_CUSTODY_CONFIRMED_NO_ACTIVE_S5_EXIT. If all_devices_terminal = false: return 422 + LOG_CUSTODY_NOT_TERMINAL. |
| Idempotency check | processed_events: event_id. Duplicate -> return 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| csp_id | UUID | Yes | CSP whose custody is confirmed |
| all_devices_terminal | Boolean | Yes | Must be true — all devices returned or accounted for |
| devices_returned_count | Integer | Yes | Number of devices returned |
| devices_total | Integer | Yes | Total devices for this CSP |
| confirmed_at | ISO-8601 UTC | Yes | Confirmation timestamp |

---

### Consumed event: QUAL_STATE_NON_COMPLIANT [FIX-08]

| Field | Value |
|---|---|
| Published by | QS (quality-svc) |
| HTTP endpoint | POST /exit/quality-non-compliant |
| State derivation | **TRUTH-DERIVED** — XS evaluates B1 capability trigger from sustained non-compliance |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc. Unauthorized -> 403 + LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must be non-null; sla_domain must be valid enum (INSTALLATION_INTEGRITY / SERVICE_RESOLUTION / SERVICE_STABILITY / COMPLAINT_EXPERIENCE); non_compliant_cycles >= 1. |
| Action on receipt | **B1 capability trigger.** Record non-compliance signal. If sustained non-compliance across P38 threshold (M ignored alerts), and no active exit, evaluate B1 exit trigger via TX-03 (capability path). If active exit exists, absorb as risk signal. **Note:** This replaces QUAL_STATE_AT_RISK as the B1 capability trigger. QUAL_STATE_AT_RISK is downgraded to early warning/monitoring only — it does NOT trigger B1 exits. |
| Guard condition | csp_id exists in system. |
| Guard failure behavior | Return 200 (no action). Log LOG_QUALITY_NON_COMPLIANT_UNKNOWN_CSP. |
| Idempotency check | processed_events: event_id. Duplicate -> return 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| csp_id | UUID | Yes | CSP in non-compliant state |
| zone_id | String | Yes | Zone of assessment |
| sla_domain | Enum: INSTALLATION_INTEGRITY / SERVICE_RESOLUTION / SERVICE_STABILITY / COMPLAINT_EXPERIENCE | Yes | SLA domain |
| non_compliant_cycles | Integer | Yes | Consecutive non-compliant cycles |
| measurement_cycle | String | Yes | Current cycle reference |
| assessed_at | ISO-8601 UTC | Yes | Assessment timestamp |

---

### Consumed event: ZONE_INACTIVE_DECLARED [FIX-09]

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /exit/zone-inactive-declared |
| State derivation | **TRUTH-DERIVED** — zone declaration is authoritative from CCS |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. Unauthorized -> 403 + LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | zone_id must be non-null; effective_from must be valid ISO-8601. |
| Action on receipt | **U2 deactivation trigger.** For any exiting CSP with connections in this zone: if exit is in S4+, classify affected connections as U2 with P134 timer. If connections already U2, no change (idempotent). If exit is pre-S4, record zone status for future reference. Emit SYSTEM_DEACTIVATION per connection if U2 duration exceeds P134 (handled by u2_max_duration_check timer). |
| Guard condition | zone_id recognized in exit_zone_context. |
| Guard failure behavior | Return 200 (create zone context entry as INACTIVE). Log LOG_ZONE_INACTIVE_NEW_ZONE. |
| Idempotency check | processed_events: event_id. Duplicate -> return 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| zone_id | String | Yes | Zone declared inactive |
| effective_from | ISO-8601 UTC | Yes | When inactivity takes effect |
| reason | String | No | Reason for inactivity |
| declared_at | ISO-8601 UTC | Yes | Declaration timestamp |

---

### Consumed event: ZONE_INACTIVE_REVERSED [FIX-09]

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /exit/zone-inactive-reversed |
| State derivation | **TRUTH-DERIVED** — zone reversal is authoritative from CCS |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. Unauthorized -> 403 + LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | zone_id must be non-null. |
| Action on receipt | **Informational only.** Update zone context: mark zone as re-activated. Does NOT reverse any U2 classifications or SYSTEM_DEACTIVATION events already emitted (those are forward-only per INV-EXO-02). Log LOG_ZONE_INACTIVE_REVERSED for audit. |
| Guard condition | zone_id recognized. |
| Guard failure behavior | Return 200 (no action). Log LOG_ZONE_INACTIVE_REVERSED_UNKNOWN_ZONE. |
| Idempotency check | processed_events: event_id. Duplicate -> return 200 + DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| zone_id | String | Yes | Zone reversed to active |
| reversed_at | ISO-8601 UTC | Yes | Reversal timestamp |

---

## §6 — Command Interface

> **AGENT RULE:** Implement only the commands listed. No additional endpoints. If a caller needs something not listed, flag it.

| Command name | HTTP method + path | Caller | Input fields + types | Validation rules | Output / events published |
|---|---|---|---|---|---|
| Declare Voluntary Exit | POST /exit/declare | CSP App via API Gateway | cspId (UUID, required), reason (String, optional — free-text note, not used for classification) | cspId must exist; no active exit for this csp_id; if prior abort, P172 cooloff must have elapsed | Return 202 (async). Publishes EXIT_INITIATED, EXIT_STAGE_CHANGED (S0->S1), EXIT_STATE_CHANGED (internal). |
| Abort Exit | POST /exit/{cspId}/abort | CSP App via API Gateway | cspId (path, UUID), abortReason (Enum: CSP_REQUESTED) | Active exit must exist for csp_id; current_state < S4; exit_type in {VOLUNTARY, B1}; no irreversible actions taken | Return 202 (async). Publishes EXIT_ABORTED, EXIT_STATE_CHANGED (internal). |
| Get Re-Entry Metadata | POST /exit/{cspId}/reentry-metadata | ONB via API Gateway | cspId (path, UUID) | csp_id must have at least one prior exit record (state = S6) | Return 200. Returns **read-only metadata** for ONB to evaluate re-entry: { exit_count: Integer, last_exit_type: Enum, last_exit_reason_code: String, last_exit_financial_status: Enum, last_risk_state_at_exit: Enum, integrity_flag: Boolean, fpv_types: String[], exclusion_flags: String[], cooloff_remaining_days: Integer, cooloff_eligible_at: Instant, forced_closure_history: Boolean }. **No eligibility evaluation — ONB applies Exclusion Policy.** [FIX-15] |

**Dedup rule for external commands:** VOLUNTARY_EXIT_DECLARATION is deduped by csp_id — if exit already active, return 200 + existing exit_id. Abort is deduped by csp_id + exit_id — if already aborted, return 200.

---

## §6B — Read Interface

> **AGENT RULE:** Read endpoints are query-only. They must NEVER mutate state, publish events, or trigger side effects. They read from the service's own PostgreSQL — no cross-service reads.

| Endpoint | HTTP method + path | Caller | Response payload | Notes |
|---|---|---|---|---|
| CSP Exit Status | GET /exit/csp/{csp_id}/status | Ops Admin via API Gateway | `{ data: { csp_id, exit_stage, exit_reason, initiated_at, current_stage_deadline, settlement_progress }, metadata: { data_freshness: "real-time", last_updated_at: <last exit event timestamp>, service: "exit-svc", version: "1.2" } }` | Current exit lifecycle snapshot. No mutation. |
| CSP Exit History | GET /exit/csp/{csp_id}/history | Ops Admin via API Gateway | `{ data: [ { exit_id, exit_type, exit_reason, initiated_at, completed_at, final_stage, financial_status } ], metadata: { data_freshness: "real-time", last_updated_at: <last exit event timestamp>, service: "exit-svc", version: "1.2" } }` | Paginated (offset + limit, default limit 20). Historical exit records. No mutation. |

**Suppression:** Ops-only. CSP may see simplified status via gateway composition — not via direct XS read endpoints.

**Authorization:** All read endpoints require valid Ops JWT/OAuth token from API Gateway. Unauthorized → 403.

**Error handling:**
- csp_id not found → 404 + LOG_CSP_NOT_FOUND.
- Invalid pagination params → 400 + LOG_INVALID_PAGINATION.

---

## §7 — Idempotency Rules

> **AGENT RULE:** Every endpoint must be idempotent. Duplicate dispatch is normal.

| Operation | Idempotency key | Deduplication mechanism | Behavior on duplicate |
|---|---|---|---|
| Handle ALLOC_STATE_ROUTING_FAILURE | event_id | processed_events | Return 200. DUPLICATE_EVENT_DISCARDED. |
| Handle ALLOC_STATE_ZONE_SUPPLY | event_id | processed_events | Return 200. DUPLICATE_EVENT_DISCARDED. |
| Handle QUAL_STATE_AT_RISK | event_id | processed_events | Return 200. DUPLICATE_EVENT_DISCARDED. |
| Handle CI_EXIT_RECOMMENDED | event_id | processed_events | Return 200. DUPLICATE_EVENT_DISCARDED. |
| Handle CI_TERMINATED_BY_EXIT | event_id | processed_events | Return 200. DUPLICATE_EVENT_DISCARDED. |
| Handle DEVICE_WRITE_OFF_CONFIRMED | event_id | processed_events | Return 200. DUPLICATE_EVENT_DISCARDED. |
| Handle COVERAGE_STATE_ALTERNATE_AVAILABLE | event_id | processed_events | Return 200. DUPLICATE_EVENT_DISCARDED. |
| Handle ZONE_VIABILITY | event_id | processed_events | Return 200. DUPLICATE_EVENT_DISCARDED. |
| Handle ZONE_DEFINITION | event_id | processed_events | Return 200. DUPLICATE_EVENT_DISCARDED. |
| Handle SETTLEMENT_EXECUTION_COMPLETE | settlementId | processed_events | Return 200. DUPLICATE_EVENT_DISCARDED. |
| Declare Voluntary Exit (external) | csp_id (business key) | Check exit_states for active exit with this csp_id | Return 200 + existing exit_id. LOG_DUPLICATE_EXIT_DECLARATION. |
| Abort Exit (external) | csp_id + exit_id (business key) | Check exit_states for already-aborted state | Return 200. LOG_DUPLICATE_ABORT_REQUEST. |
| Get Re-Entry Metadata (external) | csp_id (business key) | No dedup needed — read-only metadata retrieval [FIX-15] | Return 200. Repeat requests produce same result. |
| Publish EXIT_INITIATED | cspId + exitId | processed_events | Suppress duplicate publication. DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish EXIT_STAGE_CHANGED | cspId + previousStage + newStage | processed_events | Suppress duplicate. |
| Publish EXIT_COMPLETED | cspId + exitId | processed_events | Suppress duplicate. |
| Publish EXIT_ABORTED | cspId + exitId + abortedAt | processed_events | Suppress duplicate. |
| Publish REALLOCATION_TIMEOUT_REACHED | cspId + exitId + timedOutAt | processed_events | Suppress duplicate. |
| Publish SYSTEM_DEACTIVATION | connectionId + exitId | processed_events | Suppress duplicate. |
| Publish EXIT_TRIGGER_USER_STATE_CHANGE | cspId + exitState + userState + triggeredAt | processed_events | Suppress duplicate. |
| Publish EXIT_TRIGGER_UPSIDE_PAUSE | cspId + triggerReason + triggerReferenceId | processed_events | Suppress duplicate. |
| Publish EXIT_TRIGGER_SETTLEMENT | cspId + settlementType + triggerReferenceId | processed_events | Suppress duplicate. |
| Publish EXIT_TRIGGER_OFFBOARD_EXTEND | cspId + extensionCount + triggeredAt | processed_events | Suppress duplicate. [FIX-10] |
| Handle ENFORCEMENT_POSTURE_UPDATED | event_id | processed_events | Return 200. DUPLICATE_EVENT_DISCARDED. [FIX-01] |
| Handle CUSTODY_CONFIRMED | event_id | processed_events | Return 200. DUPLICATE_EVENT_DISCARDED. [FIX-03] |
| Handle QUAL_STATE_NON_COMPLIANT | event_id | processed_events | Return 200. DUPLICATE_EVENT_DISCARDED. [FIX-08] |
| Handle ZONE_INACTIVE_DECLARED | event_id | processed_events | Return 200. DUPLICATE_EVENT_DISCARDED. [FIX-09] |
| Handle ZONE_INACTIVE_REVERSED | event_id | processed_events | Return 200. DUPLICATE_EVENT_DISCARDED. [FIX-09] |

**Processed events table schema:**

| Field | Type | Purpose |
|---|---|---|
| event_id | UUID | Primary dedup key — Spring Modulith eventId |
| idempotency_key | String | Business-level dedup key (composite where needed) |
| handler_name | String | Which handler processed this event |
| processed_at | ISO-8601 UTC | Audit trail |

---

## §8 — Failure Handling

> **AGENT RULE:** Every failure path must be implemented explicitly.

| Failure scenario | Failure type | State after failure | Event published | HTTP response | Structured log code | Recovery path |
|---|---|---|---|---|---|---|
| Guard condition fails on state transition (wrong state) | Domain | State unchanged | NONE | 422 | LOG_GUARD_VIOLATION | Caller must correct. |
| Guard condition fails — exit type immutable | Domain | State unchanged | NONE | 422 | LOG_EXIT_TYPE_IMMUTABLE | Cannot reclassify. |
| Guard condition fails — S4 irreversible (abort attempt at S4+) | Domain | State unchanged | NONE | 422 | LOG_S4_IRREVERSIBLE | No recovery — exit is irreversible. |
| Guard condition fails — P172 cooloff not elapsed | Domain | State unchanged | NONE | 422 | LOG_COOLOFF_NOT_ELAPSED | Wait for cooloff. |
| Guard condition fails — forward progression violation | Domain | State unchanged | NONE | 422 | LOG_FORWARD_PROGRESSION_VIOLATION | Cannot reverse state. |
| Guard condition fails — risk monotonicity violation | Domain | State unchanged | NONE | 422 | LOG_RISK_MONOTONICITY_VIOLATION | Risk cannot downgrade. |
| Guard condition fails — S5 gate incomplete | Domain | State unchanged | NONE | 422 | LOG_S5_GATE_INCOMPLETE | Wait for gates or P36 timeout. |
| Guard condition fails — S6 terminal (attempt to modify completed exit) | Domain | State unchanged | NONE | 422 | LOG_S6_TERMINAL_VIOLATION | Exit is terminal. |
| Guard condition fails — missing exit financial status at S6 | Domain | State unchanged | NONE | 500 | LOG_MISSING_FINANCIAL_STATUS | Bug — financial status must be computed before S6. |
| Duplicate inbound event (same event_id) | Validation | State unchanged | NONE | 200 | DUPLICATE_EVENT_DISCARDED | None needed. |
| Invalid payload — required field missing | Validation | State unchanged | NONE | 400 | LOG_PAYLOAD_INVALID | Caller corrects payload. |
| Unauthorized inbound call | Infrastructure | State unchanged | NONE | 403 | LOG_UNAUTHORIZED_INBOUND | Ops alert — routing registry misconfiguration. |
| Exit not found (csp_id has no active exit) for stage progression | Domain | State unchanged | NONE | 404 | LOG_EXIT_NOT_FOUND | Caller checks csp_id. |
| Outbound dispatch to downstream service fails | Infrastructure | State written. Event published. event_publication incomplete. | Published and persisted. | N/A | LOG_DISPATCH_INCOMPLETE | Automatic: Modulith retries. Alert if stuck. |
| State write fails (DB error) | Infrastructure | State unchanged. Transaction rolled back. | NONE | 500 | LOG_STATE_WRITE_FAILED | Caller retries. No orphaned events. |
| Timer fires for already-transitioned entity | Validation | State unchanged | NONE | N/A (internal) | LOG_TIMER_STALE_SKIP | Normal concurrent behavior. No action. |
| Event arrives for already-terminal exit (S6) | Validation | State unchanged | NONE | 200 (idempotent) | LOG_EVENT_ON_TERMINAL_EXIT | Idempotent acknowledgement. |

### §8.1 — Late Event Handling Rules [FIX-19]

> **AGENT RULE:** Late events are events that arrive after the exit state has already progressed past the point where the event would have been actionable. All late events must be acknowledged (HTTP 200) but must NOT mutate state. Each scenario has a specific log code for diagnostics.

| # | Late Event Scenario | Current State When Received | Handler Behavior | Log Code |
|---|---|---|---|---|
| LE-01 | SETTLEMENT_EXECUTION_COMPLETE arrives after P36 forced closure (exit already S6) | S6_EXIT_COMPLETE | Return 200. State unchanged. Settlement was not awaited — forced closure overrode. exit_financial_status already set by forced closure logic. Record in exit_audit_log with action=LATE_SETTLEMENT. | LOG_LATE_SETTLEMENT_POST_S6 |
| LE-02 | CUSTODY_CONFIRMED or DEVICE_WRITE_OFF_CONFIRMED arrives after S6 | S6_EXIT_COMPLETE | Return 200. State unchanged. Custody gate was either already resolved or overridden by P36 forced closure. Record in exit_audit_log. | LOG_LATE_CUSTODY_POST_S6 |
| LE-03 | ALLOC_STATE_ROUTING_FAILURE arrives for CSP whose exit is already past S1 (B1 trigger after exit started) | S2/S3/S4/S5/S6 | Return 200. If exit active and pre-S6: absorb as risk signal on existing exit (risk overlay). If S6: LOG_EVENT_ON_TERMINAL_EXIT. Do NOT create second exit. | LOG_LATE_ROUTING_FAILURE_EXIT_ACTIVE |
| LE-04 | CI_EXIT_RECOMMENDED arrives for CSP whose exit is already active | S1/S2/S3/S4/S5 | Return 200. Exit already underway. CI recommendation is absorbed — exit type unchanged (INV-EXO-05). Log for audit. | LOG_LATE_CI_EXIT_ALREADY_ACTIVE |
| LE-05 | ENFORCEMENT_POSTURE_UPDATED with TERMINATED+integrity arrives for CSP at S4+ (B2 trigger after point of no return) | S4/S5 | Return 200. Risk escalated to R2 (INV-EXO-03). Exit type unchanged (INV-EXO-05 — cannot reclassify to B2 if already Voluntary/B1). R2 affects downstream behavior (upside pause, notice forfeiture if applicable) but does NOT restart exit. | LOG_LATE_B2_TRIGGER_EXIT_ADVANCED |

---

## §9 — Persistence Model

### 9.1 — State Store (mutable — owned by this service)

**Table: `exit_states`** — see §3.3 for full schema.

**Row-level audit trigger:** Yes — state machine root entity.

**Table: `exit_connections`** — see §3.3 for full schema.

**Row-level audit trigger:** No (tracked by parent + events).

**Table: `exit_audit_log`** — append-only audit trail.

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| audit_id | UUID | Yes | No | Primary key |
| exit_id | UUID | Yes | No | Exit record reference |
| csp_id | UUID | Yes | No | CSP reference |
| action | String | Yes | No | What happened (STATE_TRANSITION, RISK_ESCALATION, ABORT, GATE_SATISFIED, etc.) |
| previous_value | String | No | No | Before value (state, risk, etc.) |
| new_value | String | Yes | No | After value |
| trigger_event_id | UUID | No | No | Inbound event that triggered this |
| trigger_source | String | No | No | Source service/command |
| actor | String | Yes | No | From MDC |
| created_at | Timestamp | Yes | No | Audit entry timestamp |

**Table: `exit_zone_context`** — zone supply/coverage snapshots for exit decisions.

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| zone_id | String | Yes | No | Zone identifier (PK) |
| supply_state | String | No | Yes | Latest supply state from DAS |
| coverage_state | Boolean | No | Yes | Latest alternate coverage from CCS |
| zone_status | String | No | Yes | Latest zone status (ACTIVE/RETIRED) |
| viability_indicators | JSON | No | Yes | Latest viability snapshot |
| updated_at | Timestamp | Yes | Yes | Last update |

**Table: `exit_risk_signals`** — R1 pattern detection signals.

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| id | UUID | Yes | No | Primary key |
| csp_id | UUID | Yes | No | CSP |
| signal_domain | Enum: RESPONSIVENESS / TASK_COMPLETION / WORKFLOW_EVASION | Yes | No | R1 domain |
| signal_count | Integer | Yes | No | Count in window |
| window_start | Timestamp | Yes | No | Rolling window start |
| window_end | Timestamp | Yes | No | Rolling window end |
| grace_deadline | Timestamp | No | No | Grace window expiry |
| resolved | Boolean | Yes | Yes | True if grace expired and R1 applied |
| created_at | Timestamp | Yes | No | Signal recorded |

### 9.2 — Event Publication (Spring Modulith managed)

| Table | Purpose | Managed by |
|---|---|---|
| `event_publication` | Active outbox. Rows INSERT on publishEvent(), marked complete after dispatch. Incomplete rows retried on restart. | Spring Modulith — auto-created |
| `event_publication_archive` | Completed events for Fivetran CDC sync to Snowflake. Purged after configurable retention. | Spring Modulith + scheduled cleanup |

**Event payload envelope — DomainEvent interface (6 fields):**

| Field | Type | Required | Description |
|---|---|---|---|
| eventId | String (UUID) | Yes | Unique event identifier. |
| aggregateType | String | Yes | "ExitState" or "Connection" (for SYSTEM_DEACTIVATION). |
| actor | String | Yes | Who/what triggered. Propagation rule: if caused by inbound event, propagate actor from causation event unless XS is primary actor. |
| correlationId | String | Yes | Micrometer traceId. |
| causationId | String | No | eventId of inbound event. Null if root event. |
| occurredAt | Instant | Yes | Publication timestamp. |

### 9.3 — Idempotency Store

`processed_events` table — see §7.

### 9.4 — Flyway Migration Sequence

| Migration | Purpose | SQL file name |
|---|---|---|
| V1 | Audit trigger function (shared) | V1__create_audit_function.sql |
| V2 | Domain tables: exit_states, exit_connections, exit_zone_context, exit_risk_signals | V2__create_domain_tables.sql |
| V3 | Audit tables + triggers for exit_states | V3__create_audit_tables.sql |
| V4 | processed_events table + indexes | V4__create_processed_events.sql |
| V5 | Indexes on domain tables (csp_id, exit_id, connection_id, zone_id, current_state) | V5__create_indexes.sql |
| V6 | exit_audit_log table (append-only) | V6__create_exit_audit_log.sql |
| V7 | Enum types (exit_type, exit_state, risk_state, user_state, settlement_type, financial_status) | V7__create_enum_types.sql |
| V8 | Unique constraint: one active (non-S0, non-S6) exit per csp_id | V8__create_unique_active_exit.sql |

**Modulith-managed tables (no Flyway):**
- `event_publication`
- `event_publication_archive`

---

## §10 — Recovery Behavior

### 10.1 — Automatic Recovery (No Human Intervention)

| Scenario | What happens | Agent action required |
|---|---|---|
| Outbound dispatch fails (downstream unreachable) | Modulith marks event_publication incomplete. Retries on restart. | **None.** `spring.modulith.events.republish-outstanding-events-on-restart: true` |
| Service crashes mid-transaction | PostgreSQL rolls back. State + event_publication atomically undone. | **None.** |
| Service restarts with pending dispatches | Modulith scans event_publication for incomplete rows and retries. | **None.** |
| Duplicate HTTP dispatch (Modulith retry from upstream) | processed_events idempotency check prevents duplicate. Returns 200. | **§7 idempotency implementation required.** |

### 10.2 — State Reconstruction (Ops Runbook)

| Scenario | Recovery path |
|---|---|
| State store corruption or data loss | **Primary:** PostgreSQL PITR. |
| Beyond PITR window | **Secondary:** Re-dispatch from Snowflake. All events in Snowflake via Fivetran CDC. |

### 10.3 — Partition Key

| Field | Value |
|---|---|
| Partition key | csp_id — the entity whose state must never have concurrent conflicting writes. For SYSTEM_DEACTIVATION: connection_id (per-connection scope). |
| Ordering key within partition | occurredAt — events for the same partition key ordered by this field in Snowflake. |

---

## §11 — Conformance Test Specification

### 11.1 — State machine tests

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-01 | Voluntary exit declaration with valid CSP | POST /exit/declare { cspId } | State S0->S1. EXIT_INITIATED + EXIT_STAGE_CHANGED emitted. exit_type = VOLUNTARY. | INV-EXO-01 |
| T-02 | B1 forced exit via CI_EXIT_RECOMMENDED | POST /exit/ci-exit-recommended { csp_id, intervention_id, ... } | State S0->S1. EXIT_INITIATED emitted. exit_type = B1. [FIX-07] | INV-EXO-01 |
| T-03 | B2 integrity exit (FPV trigger) | System trigger: FPV_CONFIRMED for csp | State S0->S1->S3 (skip S2). EXIT_INITIATED + EXIT_STAGE_CHANGED emitted. | INV-EXO-01, INV-EXO-05 |
| T-04 | S1->S2 notice period for Voluntary R0 | After TX-01, automatic progression | State S1->S2. EXIT_STAGE_CHANGED emitted. S2 timer started. | INV-EXO-02 |
| T-05 | S1->S3 for B2 or R2 exit (skip S2) | B2 exit declared | State S1->S3. S2 skipped. EXIT_TRIGGER_UPSIDE_PAUSE emitted. | INV-EXO-02 |
| T-06 | S2->S3 notice expired | P23 timer fires | State S2->S3. EXIT_STAGE_CHANGED + EXIT_TRIGGER_UPSIDE_PAUSE emitted. | INV-EXO-09 |
| T-07 | S2->S3 R2 detected during S2 | R2 signal during S2 | State S2->S3 (notice forfeited). Risk escalated. EXIT_STAGE_CHANGED emitted. | INV-EXO-03, INV-EXO-02 |
| T-08 | S3->S4 restriction expired | P31 timer fires | State S3->S4. EXIT_STAGE_CHANGED + EXIT_TRIGGER_USER_STATE_CHANGE emitted. | INV-EXO-09 |
| T-09 | S3->S4 reallocation timeout | P132 timer fires | State S3->S4. REALLOCATION_TIMEOUT_REACHED emitted. | INV-EXO-06 |
| T-10 | S4->S5 all users processed | All connections reassigned/deactivated | State S4->S5. EXIT_STAGE_CHANGED + EXIT_TRIGGER_SETTLEMENT (TRANCHE_1) emitted. | INV-EXO-02 |
| T-11 | S4->S5 execution timeout | P32 timer fires | State S4->S5. EXIT_STAGE_CHANGED emitted. | INV-EXO-09 |
| T-12 | S5->S6 gates satisfied | custody_resolved=true, settlement_complete=true | State S5->S6. EXIT_COMPLETED emitted with exit_financial_status. | INV-EXO-10, INV-EX-14 |
| T-13 | S5->S6 forced closure P36 | P36 timer fires | State S5->S6. EXIT_COMPLETED with forced_closure=true. | INV-EX-13 |
| T-14 | B1 abort from S1 | POST /exit/{cspId}/abort | State S1->S0. EXIT_ABORTED emitted. last_abort_at updated. | INV-EXO-02 (exception) |
| T-15 | B1 abort from S2 | POST /exit/{cspId}/abort | State S2->S0. EXIT_ABORTED emitted. | INV-EXO-02 (exception) |
| T-16 | B1 abort from S3 | POST /exit/{cspId}/abort | State S3->S0. EXIT_ABORTED emitted. | INV-EXO-02 (exception) |
| T-17 | Abort rejected at S4 | POST /exit/{cspId}/abort with state S4 | 422 returned. State unchanged. LOG_S4_IRREVERSIBLE. | INV-EX-12 |
| T-18 | B2 abort rejected | POST /exit/{cspId}/abort with exit_type B2 | 422 returned. B2 not abortable. LOG_GUARD_VIOLATION. | INV-EXO-05 |
| T-19 | Duplicate exit declaration | POST /exit/declare for CSP with active exit | 200 returned + existing exit_id. No state change. | Idempotency |
| T-20 | R0->R1 risk escalation | R1 pattern threshold met after grace | Risk state updated to R1. Exit state unchanged. | INV-EXO-03 |
| T-21 | R1->R2 risk escalation | Verified integrity artifact during exit | Risk state updated to R2. If in S2, immediate S2->S3. | INV-EXO-03 |
| T-22 | Risk downgrade attempt | Attempt to set R1->R0 | 422 returned. LOG_RISK_MONOTONICITY_VIOLATION. | INV-EXO-03 |
| T-23 | P172 cooloff enforcement | New exit declaration within P172 of last abort | 422 returned. LOG_COOLOFF_NOT_ELAPSED. | P172 guard |
| T-24 | SYSTEM_DEACTIVATION per connection (reallocation failure) | Connection reassignment fails in S4 | SYSTEM_DEACTIVATION emitted for specific connection_id. | INV-EXO-06 |
| T-25 | SYSTEM_DEACTIVATION per connection (B2 immediate) | B2 trigger | SYSTEM_DEACTIVATION emitted immediately for each connection. | INV-EXO-04 |
| T-26 | U2 bounded deactivation | Connection in U2, P134 exceeded | SYSTEM_DEACTIVATION with reason ZONE_SUPPLY_EXHAUSTED. | BDN-EX-04 |
| T-27 | Event on terminal exit (S6) | Any event for S6 exit | 200 returned. No state change. LOG_EVENT_ON_TERMINAL_EXIT. | INV-EXO-11 |
| T-28 | SETTLEMENT_EXECUTION_COMPLETE received in S5 → check gates → S6 if all satisfied | POST /exit/settlement-execution-complete { cspId, settlementId, exitFinancialStatus, settledAmount, residualAmount, completedAt } with custody_resolved=true | settlement_complete=true. All gates satisfied. State S5->S6. EXIT_COMPLETED emitted with exit_financial_status. | INV-EXO-10, INV-EX-14 |
| T-29 | EXIT_TRIGGER_OFFBOARD_EXTEND emitted when S5 base exceeded and gates unresolved [FIX-10] | S5 base duration (P33) exceeded, custody_resolved=false, settlement_complete=false | EXIT_TRIGGER_OFFBOARD_EXTEND emitted with extensionCount=1. s5_extension_count incremented. newDeadline updated. | INV-EX-13 |
| T-30 | ENFORCEMENT_POSTURE_UPDATED with TERMINATED+integrity triggers B2 [FIX-01] | POST /exit/enforcement-posture-updated { csp_id, posture=TERMINATED, integrity_flag=true } | S0->S1 with exit_type=B2. EXIT_INITIATED emitted. Risk R2. | INV-EXO-05, TX-04 |
| T-31 | ENFORCEMENT_POSTURE_UPDATED with SUSPENDED records R1 candidate [FIX-01] | POST /exit/enforcement-posture-updated { csp_id, posture=SUSPENDED } | R1 candidate signal recorded. No state transition. | INV-EXO-03 |
| T-32 | CUSTODY_CONFIRMED satisfies S5 custody gate [FIX-03] | POST /exit/custody-confirmed { csp_id, all_devices_terminal=true } in S5 | custody_resolved=true. If settlement_complete=true, S5->S6. | INV-EXO-10 |
| T-33 | QUAL_STATE_NON_COMPLIANT triggers B1 capability exit [FIX-08] | POST /exit/quality-non-compliant with non_compliant_cycles >= P38 | S0->S1 with exit_type=B1. EXIT_INITIATED emitted. | TX-03 |
| T-34 | ZONE_INACTIVE_DECLARED triggers U2 for affected connections [FIX-09] | POST /exit/zone-inactive-declared during S4+ | Connections in inactive zone classified U2. P134 timer started. | BDN-EX-04 |
| T-35 | ZONE_INACTIVE_REVERSED is informational only [FIX-09] | POST /exit/zone-inactive-reversed | Zone context updated. No U2 reversal. LOG_ZONE_INACTIVE_REVERSED. | INV-EXO-02 |
| T-36 | EXIT_COMPLETED carries exclusionFlags [FIX-04] | S5->S6 for B2 exit with fpv_types | EXIT_COMPLETED payload includes exclusionFlags derived from fpv_types. | §4 emission |
| T-37 | P39 economic path hard-stopped [FIX-02] | Contribution margin signal (hypothetical) | No B1 exit triggered — path v1 inactive. LOG_P39_ECONOMIC_PATH_V1_INACTIVE. | TX-03 |

### 11.2 — Event emission tests

| # | Test description | Input | Expected result | Rule tested |
|---|---|---|---|---|
| E-01 | Duplicate inbound event | Same event twice | Second: 200, no state change, DUPLICATE_EVENT_DISCARDED | §7 idempotency |
| E-02 | Published event matches ESR schema | Trigger S0->S1 | EXIT_INITIATED payload matches §4. No extra fields. | §4 emission |
| E-03 | publishEvent() inside @Transactional | Trigger transition | event_publication and state row same transaction | §4 emit timing |
| E-04 | EXIT_COMPLETED carries exit_financial_status | S5->S6 | Payload has non-null exit_financial_status | INV-EX-14 |
| E-05 | SYSTEM_DEACTIVATION one-per-connection | B2 trigger with 3 connections | 3 separate SYSTEM_DEACTIVATION events. No batch. | ESR v2.19 emission rule |
| E-06 | EXIT_STATE_CHANGED not routed externally | Any transition | EXIT_STATE_CHANGED in event_publication but NOT dispatched via HttpRoutingPublisher | §4 INTERNAL classification |

### 11.3 — Idempotency test

| Field | Value |
|---|---|
| Test | Re-dispatch same inbound event twice to each endpoint in §5 |
| Assertion | Second: HTTP 200. State unchanged. No additional event published. DUPLICATE_EVENT_DISCARDED logged. |
| Why | Modulith retries on restart. Every endpoint will receive duplicates. |

### 11.4 — Boundary violation tests

| # | Test description | Expected result | Prohibition tested (§2) |
|---|---|---|---|
| B-01 | Attempt direct JDBC to another service's database | Connection fails — RDS security groups | §2 no cross-DB |
| B-02 | Attempt RestClient bypassing HttpRoutingPublisher | 403 from receiving service | §2 no direct HTTP |
| B-03 | Attempt to publish event not owned by XS | EVENT_AUTHORITY_VIOLATION | §2 event authority |
| B-04 | Attempt publishEvent() outside @Transactional | ApplicationEventPublicationException | §2 transactional |
| B-05 | Attempt to write to Quality OS or Enforcement OS | Rejected — prohibited dependency | §2 write-back prohibition |
| B-06 | Attempt to reverse exit after S4 | 422 + LOG_S4_IRREVERSIBLE | §2 S4 irreversibility |
| B-07 | Attempt risk downgrade within exit cycle | 422 + LOG_RISK_MONOTONICITY_VIOLATION | §2 risk monotonicity |

### 11.5 — Schema invention tests

| # | Test description | Expected result |
|---|---|---|
| S-01 | State store contains no fields beyond §9.1 | Schema diff = zero unlisted fields |
| S-02 | Service publishes no events beyond §4 | Event registry diff = zero unlisted events |
| S-03 | Service exposes no endpoints beyond §5 and §6 | API surface diff = zero unlisted endpoints |
| S-04 | State machine contains no states beyond §3.1 | State enum diff = zero unlisted states |
| S-05 | Service handles no inbound events beyond §5 and §2C | Endpoint mapping diff = zero unlisted handlers |
| S-06 | Dependency graph has no dependencies beyond §2B | Dependency diff = zero unlisted dependencies |
| S-07 | Event authority: every emitted CANONICAL event is owned by XS per ESR | Emitter match = 100% |
| S-08 | Replay safety: SIDE-EFFECT-SENSITIVE events (SYSTEM_DEACTIVATION, EXIT_TRIGGER_USER_STATE_CHANGE, EXIT_TRIGGER_UPSIDE_PAUSE, EXIT_TRIGGER_SETTLEMENT, EXIT_TRIGGER_OFFBOARD_EXTEND) have idempotency guards [FIX-10] | Classification coverage = 100% |
| S-09 | Internal event isolation: EXIT_STATE_CHANGED not in routing registry | Internal event leak = zero |
| S-10 | Parameter access: service reads no SPR params beyond §3.4 | Config access diff = zero unlisted |
| S-11 | Exit type immutability: no code path modifies exit_type after creation | INV-EXO-05 enforcement = 100% |
| S-12 | Risk monotonicity: no code path decreases risk_state | INV-EXO-03 enforcement = 100% |

### 11.6 — Authorization tests

| # | Test description | Expected result |
|---|---|---|
| A-01 | Inbound HTTP from unauthorized service | 403. LOG_UNAUTHORIZED_INBOUND. |
| A-02 | Inbound HTTP with missing X-Source-Service header | 403. |
| A-03 | Inbound HTTP from authorized service | Handler executes. |
| A-04 | Authorized service sends unmapped event type | 404. LOG_UNLISTED_EVENT_RECEIVED. |

### 11.7 — Cross-Service Chain Integration Tests

| Chain # | Chain Name | Test Cases | This Service's Role |
|---|---|---|---|
| Chain 2 | Exit Lifecycle | 2.1–2.3 | XS drives S0->S6 progression. Emits EXIT_INITIATED, EXIT_STAGE_CHANGED, EXIT_COMPLETED. Consumes CI_EXIT_RECOMMENDED, DEVICE_WRITE_OFF_CONFIRMED. |
| Chain 9 | Exit + Re-Entry | 9.1–9.2 | XS emits EXIT_COMPLETED with re-entry metadata. ONB consumes for re-entry evaluation. |
| Chain 3 | CLS<->DAS<->CCS (partial) | 3.1–3.3 | XS emits EXIT_ABORTED to DAS/CCS for restoration. XS emits SYSTEM_DEACTIVATION to CLS. |

**Precedence tests:**

| # | Test description | Expected result |
|---|---|---|
| P-01 | B2 trigger + abort request concurrent | B2 wins. Exit proceeds. Abort rejected. |
| P-02 | Timer expiry + abort concurrent | Timer wins. State already advancing. |
| P-03 | R2 detection during S2 + S2 notice expiry concurrent | R2 wins. S2->S3 with notice forfeited, not normal expiry. |

**Timer + event race tests:**

| # | Test description | Expected result |
|---|---|---|
| R-01 | S2 notice timer fires but state already S3 (R2 raced ahead) | Timer is no-op. LOG_TIMER_STALE_SKIP. |
| R-02 | S3 reallocation timeout fires but state already S4 (restriction expired first) | Timer is no-op. LOG_TIMER_STALE_SKIP. |
| R-03 | S5 forced closure fires but exit already S6 (gates resolved first) | Timer is no-op. LOG_TIMER_STALE_SKIP. |
| R-04 | U2 max duration timer fires but connection already deactivated | Timer is no-op. LOG_TIMER_STALE_SKIP. |

**Reference document:** Chain Integration Test Spec v2.0 (Comprehensive)

### 11.8 — Adversarial Scenario Tests

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|---|---|---|---|
| ADV-XS-01 | SETTLEMENT_EXECUTION_COMPLETE arrives before EXIT_INITIATED completes S1->S2 transition — settlement before exit fully started | SETTLEMENT_EXECUTION_COMPLETE handler reads current exit state for csp_id. Finds state = S1 (or S0). S5 gate logic requires state = S5 to accept settlement signals. Handler rejects: returns 200 (acknowledged, no-op) + LOG_SETTLEMENT_PREMATURE. settlement_complete flag is NOT set. Event is persisted in processed_events for idempotency but has no state effect. When exit eventually reaches S5, a new SETTLEMENT_EXECUTION_COMPLETE must arrive (the original is already deduplicated, so PS must re-emit or XS must re-request). | INV-EXO-02 (monotonic forward-only progression — settlement is an S5 gate input, not a state transition trigger; cannot skip states), INV-EXO-10 (S5 gate completeness — S5->S6 requires custody + settlement while IN S5, not before) | 1. Create exit for CSP-X, advance to S1. 2. Send SETTLEMENT_EXECUTION_COMPLETE for CSP-X. 3. Verify HTTP 200 returned (event acknowledged). 4. Verify settlement_complete = false. 5. Verify exit state remains S1. 6. Verify LOG_SETTLEMENT_PREMATURE logged. 7. Advance exit to S5. Verify S5->S6 does NOT auto-trigger (settlement gate still unsatisfied). 8. Send new SETTLEMENT_EXECUTION_COMPLETE. Verify settlement_complete = true and S6 transition fires (if custody also resolved). |
| ADV-XS-02 | EXIT_ABORTED signal arrives after S5 (settlement already triggered) — abort during irreversible phase | Abort handler reads current exit state for csp_id. Finds state = S5. Abort guard checks: current_state >= S4. INV-EX-12 fires: S4 is the point of no return, abort rejected. Handler returns 422 + LOG_S4_IRREVERSIBLE. EXIT_ABORTED is NOT emitted. Exit continues in S5 toward settlement completion. No downstream restoration signals sent. | INV-EX-12 (S4 is the point of no return — once reallocation begins, no abort, no reversal), INV-EXO-02 (monotonic forward-only progression — abort exception only valid before S4) | 1. Create exit for CSP-X, advance through S1->S2->S3->S4->S5. 2. Send POST /exit/{cspId}/abort with abortReason = CSP_REQUESTED. 3. Verify HTTP 422 returned. 4. Verify LOG_S4_IRREVERSIBLE logged. 5. Verify no EXIT_ABORTED emitted. 6. Verify exit state remains S5. 7. Verify no restoration signals (EXIT_ABORTED) sent to DAS/CCS. 8. Verify last_abort_at NOT updated. |
| ADV-XS-03 | ALLOC_STATE_ROUTING_FAILURE and ALLOC_STATE_ZONE_SUPPLY arrive simultaneously — routing trigger + condition input for same CSP [FIX-14] | First event (ROUTING_FAILURE) acquires row-level lock on csp_id. If no active exit exists, evaluates B1 viability criteria (P37 routing failure threshold). If threshold met, creates exit: S0->S1 with exit_type = B1. Emits EXIT_INITIATED. Second event (ZONE_SUPPLY) arrives, acquires lock. **ZONE_SUPPLY is a condition input, not a trigger** [FIX-14] — it updates zone supply snapshot but does NOT independently create exits. If active exit exists, zone supply state is recorded for U2 assessment context. No risk escalation from zone supply alone. | INV-EXO-05 (exit type immutability), INV-EXO-01 (single canonical state machine), FIX-14 (ZONE_SUPPLY is condition, not trigger) | 1. Set up CSP-X with no active exit. Configure P37 = 1 (for test). 2. Send ALLOC_STATE_ROUTING_FAILURE and ALLOC_STATE_ZONE_SUPPLY concurrently. 3. Verify exactly one exit record created (from ROUTING_FAILURE only). 4. Verify exit_type = B1. 5. Verify exactly one EXIT_INITIATED emitted. 6. Verify ZONE_SUPPLY recorded as zone context, NOT as risk overlay. 7. Verify no duplicate EXIT_INITIATED. 8. Verify processed_events contains both event_ids. |

### 11.8b — Cross-Verifier Adversarial Scenarios

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|----------|-------------|-------------------------------|-------------------|
| ADV-XS-CV-01 | CSP has active exit at S3 and receives a second EXIT_INITIATED from a different trigger — dual exit attempt | CSP-X has an active exit in S3_ROUTING_RESTRICTED (exit_type = VOLUNTARY). A B1 viability signal arrives (ALLOC_STATE_ROUTING_FAILURE crosses P37 threshold). The B1 trigger evaluation logic finds viability criteria met and attempts to create a new exit record S0->S1 with exit_type = B1. If a second exit record is created, CSP-X has two concurrent exit state machines — one at S3 (voluntary) and one at S1 (B1). Downstream services (DAS, CS, ACS, CCS) receive conflicting signals: EXIT_INITIATED(B1) while EXIT_STAGE_CHANGED(S3) is already in flight. Resource conflicts arise in reallocation (double counting of connections to reassign). | **INV-EXO-01 (Single Canonical State Machine):** `guardSingleStateMachine()` enforces one active exit record per CSP at any time. The UNIQUE constraint on csp_id (for active exits where current_state != S6) prevents a second row. The B1 trigger handler checks for existing active exit before creation — finds S3 record, rejects creation. The viability signal is absorbed as a risk overlay escalation (R0->R1 or R1->R2 per risk transition rules) on the existing exit, not as a new exit. **INV-EXO-05 (Exit Type Immutability):** Even if the B1 signal is absorbed, the existing exit_type = VOLUNTARY cannot change to B1. The signal can only escalate risk posture within the current exit. | (1) Create exit for CSP-X, advance to S3_ROUTING_RESTRICTED with exit_type = VOLUNTARY, risk_state = R0. (2) Send ALLOC_STATE_ROUTING_FAILURE that crosses P37 threshold. (3) Assert: NO new exit record created (UNIQUE constraint on active csp_id). (4) Assert: NO second EXIT_INITIATED emitted. (5) Assert: existing exit_type remains VOLUNTARY (INV-EXO-05). (6) Assert: risk_state escalated to R1 (viability signal absorbed as risk evidence). (7) If risk_state = R1 at S3 and B2 evidence arrives later, verify B2 precedence rules apply within the existing exit lifecycle. (8) Assert: processed_events contains the B1 signal event_id (acknowledged, not rejected). |
| ADV-XS-CV-02 | SETTLEMENT_EXECUTION_COMPLETE arrives but with exitFinancialStatus = RESIDUAL_DUE while XS expected CLEAN — unexpected settlement outcome | CSP-X is at S5_OFFBOARDING. Custody is resolved (custody_resolved = true). SETTLEMENT_EXECUTION_COMPLETE arrives from PS with exitFinancialStatus = RESIDUAL_DUE (CSP owes money that could not be fully recovered during settlement). XS processes the settlement gate: settlement_complete = true, exit_financial_status = RESIDUAL_DUE. S5->S6 transition fires (both gates satisfied). EXIT_COMPLETED is emitted with exit_financial_status = RESIDUAL_DUE. Downstream, ONB receives this and marks re-entry as requiring liability clearance (INV-ONB-03). The concern: does XS attempt to resolve the residual due itself (boundary violation — XS does not own financial actions), or does it faithfully record and propagate the status? | **INV-EXO-02 (Monotonic Forward-Only Progression):** XS does not block S5->S6 based on financial outcome quality. The S5 gate (INV-EXO-10) requires (custody_resolved AND settlement_complete) — it does not require exit_financial_status = CLEAN. Settlement completion means PS has finished its process, regardless of outcome. XS records the result faithfully. **INV-EX-14 (Exit Financial Status Is Explicit):** `guardExitFinancialStatus()` validates that exit_financial_status is non-null before EXIT_COMPLETED emission. Any of the three enum values (CLEAN / RESIDUAL_DUE / WRITTEN_OFF) is valid. XS does not judge the financial outcome — it propagates it. **§2 Boundary Prohibition (No financial mutation):** XS does not attempt to recover residual amounts. That is PS/CS domain. XS emits the fact. | (1) Create exit for CSP-X, advance to S5. Set custody_resolved = true. (2) Send SETTLEMENT_EXECUTION_COMPLETE with exitFinancialStatus = RESIDUAL_DUE. (3) Assert: settlement_complete = true, exit_financial_status = RESIDUAL_DUE. (4) Assert: S5->S6 transition fires (both gates satisfied). (5) Assert: EXIT_COMPLETED emitted with exit_financial_status = RESIDUAL_DUE (faithfully propagated). (6) Assert: XS does NOT emit any financial recovery event or hold S6 for resolution. (7) Verify EXIT_COMPLETED payload includes correct re-entry metadata: exclusion_flags (from fpv_types if any), exit_financial_status = RESIDUAL_DUE, completed_at = S6 timestamp. (8) Verify ONB (downstream) can consume this and apply INV-ONB-03 (liability clearance required). |
| ADV-XS-CV-03 | EXIT_ABORTED fires at S3 but one connection has already started deactivation via CLS — partial abort with in-flight connection actions | CSP-X is at S3_ROUTING_RESTRICTED (exit_type = VOLUNTARY, risk_state = R0). XS has emitted EXIT_TRIGGER_USER_STATE_CHANGE to CLS. CLS has begun processing: one connection (C1) is mid-deactivation (CLS has transitioned it to a deactivation-pending state and emitted CL_DEACTIVATION_INITIATED). CSP submits abort request. XS abort guard checks: current_state = S3, exit_type = VOLUNTARY, state < S4 — abort is permitted per TX-13. XS transitions S3->S0, emits EXIT_ABORTED. But connection C1's deactivation is already in flight at CLS. EXIT_ABORTED is consumed by downstream services, which expect to restore pre-exit state. CLS receives EXIT_ABORTED but C1's deactivation has already been processed — the deactivation cannot be un-done (CLS transitions are forward-only). CSP is back to S0 but with one fewer active connection than before the exit attempt. | **INV-EX-12 (S4 Is the Point of No Return):** S4 is the architectural boundary for irreversibility precisely because S3 may have initiated some connection-level actions. The abort at S3 is permitted (TX-13) because the system accepts that minor in-flight actions may not be fully reversible. **INV-EXO-02 (Monotonic Forward-Only):** CLS connection deactivation is forward-only — no reversal. This is by design: the abort restores the CSP's exit state to S0, but individual connection actions that have already completed are outside XS's reversal authority. **§0 Boundary (XS does not own connection lifecycle):** XS emits EXIT_ABORTED to signal abort to downstream services. CLS processes the abort signal and halts further deactivations, but cannot reverse completed deactivations. The net effect: CSP returns to S0 with N-1 active connections. The single deactivated connection is a known, accepted cost of late abort. P172 cooloff after abort mitigates abuse. | (1) Create exit for CSP-X with 10 connections, advance to S3. (2) XS emits EXIT_TRIGGER_USER_STATE_CHANGE. CLS begins processing. (3) Simulate CLS deactivating connection C1 (CL_DEACTIVATION_INITIATED emitted, connection terminal). (4) Send POST /exit/{cspId}/abort with abortReason = CSP_REQUESTED while C1 deactivation is in flight. (5) Assert: XS transitions S3->S0, EXIT_ABORTED emitted, last_abort_at set, P172 cooloff starts. (6) Assert: EXIT_ABORTED dispatched to DAS, CS, ACS, CCS, CLS. (7) Assert: CLS halts further deactivations for CSP-X (9 remaining connections preserved). (8) Assert: connection C1 remains deactivated (CLS cannot reverse). (9) Assert: CSP-X's active connection count = 9 (not 10) after abort. (10) Verify: XS does not attempt to re-activate C1 (boundary prohibition — connection lifecycle owned by CLS). |

---

## §12 — Open Issues

| Issue ID | Section | Description | Blocking? | Temporary assumption | Resolution |
|---|---|---|---|---|---|
| OI-XS-01 | §3.4 | P132 (EX_S3_TIMEOUT) is TBD. Conservative default 7 days used. Calibration needed before production. | No | 7 days placeholder. Startup WARN logged. | Satyam to confirm value. |
| OI-XS-02 | §3.4 | P133 (EX_COOLOFF_DAYS) is TBD. Conservative default 90 days. | No | 90 days placeholder. | Satyam to confirm value. |
| OI-XS-03 | §3.4 | P134 (EX_U2_MAX_DAYS) is TBD. Conservative default 30 days. | No | 30 days placeholder. | Satyam to confirm value. |
| OI-XS-04 | §3.4 | P172 (EX_COOLOFF_ABORT) is TBD. Conservative default 14 days. | No | 14 days placeholder. | Satyam to confirm value. |
| OI-XS-05 | §5 | B1 viability triggers (P37 routing failures, P38 capability alerts, P39 economic margin) — accumulation logic for these signals needs clarification on rolling window reset behavior. Current assumption: rolling window resets on each new event, sliding. | No | Sliding window. | Confirm with SD. |
| OI-XS-06 | §6 | Re-entry endpoint boundary between XS and ONB. | **RESOLVED** [FIX-15] | N/A | **RESOLVED:** XS provides read-only metadata via POST /exit/{cspId}/reentry-metadata. XS does NOT evaluate eligibility. ONB applies Exclusion Policy using XS metadata. Endpoint renamed and scope narrowed. |
| OI-XS-07 | §5 | Settlement complete signal from Payment OS — how XS receives settlement confirmation for S5 gate. | **RESOLVED** | N/A | SETTLEMENT_EXECUTION_COMPLETE from PS now delivers settlement completion signal. Consumed event added to §5. |
| OI-XS-08 | §4 | EXIT_TRIGGER_USER_STATE_CHANGE routing discrepancy: Scaffold S08 says "CLS (req)" but Routing Registry v1.10 row 44 says "DAS (req)". OS doc §7.2 says target is CL OS. Spec follows Routing Registry (authoritative per RR-01). CLS consumer directory line 200 also lists this event under CLS but with /allocations/ endpoint prefix (DAS endpoint). Needs reconciliation. | **RESOLVED** | N/A | **RESOLVED (XS-F3):** EXIT_TRIGGER_USER_STATE_CHANGE routes to CLS (req). Routing chain: XS emits EXIT_TRIGGER_USER_STATE_CHANGE → CLS receives and processes → CLS emits CL_STATE_CHANGED (internal) which triggers connection-level state updates → DAS consumes the specific typed events (CL_CONNECTION_ACTIVATED, CL_CONNECTION_DEACTIVATED, etc.) for allocation impact. No new event needed — existing CLS→DAS event chain is sufficient. Scaffold S08 was correct; Routing Registry row 44 updated to CLS. |

**Section status:**
- [x] All OI-table blocking issues resolved (OI-XS-06, OI-XS-07, OI-XS-08 RESOLVED)
- [x] 2 OS-trigger paths formally deferred to v2: P39 economic (FIX-02), R1 behavioral (FIX-05). Schema retained, transitions inert.
- [x] 0 PENDING ESR AMENDMENT items remain (FIX-11, FIX-12 resolved in ESR v2.19).
- [x] All non-executable paths have deterministic agent instructions.
- [ ] All temporary assumptions approved by Satyam
- [ ] Section marked CLEAR — approved for build

---

## §13 — Version History

| Version | Date | Changes |
|---|---|---|
| v1.0 | March 21, 2026 | Initial draft. Full Exit Service build spec from Exit OS v1.7, ESR v2.19, SPR v1.17, Scaffold v2.9. 7 states (S0-S6). 13 transitions (TX-01 to TX-13) including B1 abort path. 9 emitted events (8 CANONICAL + 1 INTERNAL). 9 consumed events. 3 external commands. Risk overlay (R0/R1/R2). U2 bounded handling. Re-entry metadata at S6. P36 forced closure. S3 reallocation timeout. Per Lessons Learned: EXIT_STATE_CHANGED is INTERNAL (Lesson #3). WHY+HOW separated for deactivation_reason (Lesson #4). camelCase for Java records (Lesson #5). Timer intervals 30 min for long timers (Lesson #6). Full inbound ESR payload tables (Lesson #8). |
| v1.1 | March 22, 2026 | Part B decision XS-F3: EXIT_TRIGGER_USER_STATE_CHANGE routing corrected from DAS (req) to CLS (req). Routing chain documented: XS → CLS → CLS processes and emits connection-level lifecycle events → DAS consumes typed events for allocation impact. No new event needed. OI-XS-08 RESOLVED. Scaffold S08 was correct; Routing Registry reconciled. |
| v1.2.1 | March 23, 2026 | Sign-off hygiene patch. §12 status updated to reflect v1-INACTIVE deferrals (P39 economic, R1 behavioral) and ESR v2.19 resolution (FIX-11, FIX-12). Zero logic changes. Both consultants aligned on PASS. |
| v1.2 | March 23, 2026 | **20 XS fixes across 4 clusters.** CLUSTER A (Missing OS Inputs): FIX-01 ENFORCEMENT_POSTURE_UPDATED added (B2 trigger + R1 candidate). FIX-02 P39 economic path v1 INACTIVE (deferred to v2, SD Option C). FIX-03 CUSTODY_CONFIRMED added (primary S5 path). FIX-05 R1 behavioral signal v1 INACTIVE (deferred to v2, SD Option B, schema retained). CLUSTER B (ESR Contract): FIX-04 exclusionFlags added to EXIT_COMPLETED. FIX-06 EXIT_INITIATED routing CIS added, ONB removed. FIX-07 exit_type enum VOLUNTARY/B1/B2 everywhere with serialization annotation. FIX-11 SYSTEM_DEACTIVATION ZONE_SUPPLY_EXHAUSTED registered in ESR v2.19. FIX-12 EXIT_ABORTED CSP_REQUESTED registered in ESR v2.19. CLUSTER C (OS Translation): FIX-08 QUAL_STATE_NON_COMPLIANT added as B1 capability trigger, QUAL_STATE_AT_RISK downgraded to monitoring. FIX-09 ZONE_INACTIVE_DECLARED/REVERSED added. FIX-10 EXIT_TRIGGER_OFFBOARD_EXTEND fully defined. FIX-13 BEYOND OS CONTRACT annotations on ZONE_VIABILITY, ZONE_DEFINITION, CI_TERMINATED_BY_EXIT. FIX-14 ALLOC_STATE_ZONE_SUPPLY reclassified as condition. FIX-15 Re-entry endpoint renamed to POST /exit/{cspId}/reentry-metadata (read-only, ONB evaluates). CLUSTER D (Structural): FIX-16 six QS/ACS governance patterns added (§2D). FIX-17 §5.0 OS Signal→ESR Event→Handler mapping table. FIX-18 trigger collision rules (6 scenarios). FIX-19 late event handling rules (5 scenarios). FIX-20 routing annotation on EXIT_TRIGGER_USER_STATE_CHANGE. OI-XS-06 RESOLVED. |

---

## No Invention Declaration (MANDATORY — Hard Gate)

> I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every state, event, transition, guard, and parameter in this spec has direct authority in Exit OS v1.7 (LOCKED). If any behaviour was unclear in the OS, I have flagged it as an open item — I have not filled the gap with spec-layer invention.

**Signed:** Mukul (SD1) | **Date:** 2026-03-24
**Cross-reviewed:** _______________ (Adit, SD2) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

## OS → Spec Trace Table (MANDATORY — Template v2.5)

> Every state, event, transition, and parameter in this spec traces to Exit OS v1.7 (LOCKED).

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| State: S0_ACTIVE | §3.1 | Exit OS v1.7 §3.1 | TRACED |
| State: S1_EXIT_DECLARED | §3.1 | Exit OS v1.7 §3.1 | TRACED |
| State: S2_NOTICE_PERIOD | §3.1 | Exit OS v1.7 §3.1 | TRACED |
| State: S3_ROUTING_RESTRICTED | §3.1 | Exit OS v1.7 §3.1 | TRACED |
| State: S4_EXECUTION | §3.1 | Exit OS v1.7 §3.1 | TRACED |
| State: S5_OFFBOARDING | §3.1 | Exit OS v1.7 §3.1 | TRACED |
| State: S6_EXIT_COMPLETE (terminal) | §3.1 | Exit OS v1.7 §3.1 | TRACED |
| Emitted: EXIT_INITIATED | §4 | Exit OS v1.7 §7.2 | TRACED |
| Emitted: EXIT_STAGE_CHANGED | §4 | Exit OS v1.7 §7.2 | TRACED |
| Emitted: EXIT_COMPLETED | §4 | Exit OS v1.7 §7.2 | TRACED |
| Emitted: EXIT_ABORTED | §4 | Exit OS v1.7 §7.2 | TRACED |
| Emitted: REALLOCATION_TIMEOUT_REACHED | §4 | Exit OS v1.7 §7.2 | TRACED |
| Emitted: SYSTEM_DEACTIVATION | §4 | Exit OS v1.7 §7.2 | TRACED |
| Emitted: EXIT_TRIGGER_USER_STATE_CHANGE | §4 | Exit OS v1.7 §7.2 | TRACED |
| Emitted: EXIT_TRIGGER_UPSIDE_PAUSE | §4 | Exit OS v1.7 §7.2 | TRACED |
| Emitted: EXIT_TRIGGER_SETTLEMENT | §4 | Exit OS v1.7 §7.2 | TRACED |
| Emitted: EXIT_TRIGGER_OFFBOARD_EXTEND | §4 | Exit OS v1.7 §7.2 | TRACED |
| Emitted: EXIT_STATE_CHANGED (INTERNAL) | §4 | Exit OS v1.7 §7 (internal audit) | TRACED |
| Inbound: ALLOC_STATE_ROUTING_FAILURE | §5 | Exit OS v1.7 §7.1 | TRACED |
| Inbound: ALLOC_STATE_ZONE_SUPPLY | §5 | Exit OS v1.7 §7.1 (condition input) | TRACED |
| Inbound: QUAL_STATE_AT_RISK | §5 | Exit OS v1.7 §7.1 (monitoring) | TRACED |
| Inbound: QUAL_STATE_NON_COMPLIANT | §5 | Exit OS v1.7 §7.1 | TRACED |
| Inbound: CI_EXIT_RECOMMENDED | §5 | Exit OS v1.7 §7.1 | TRACED |
| Inbound: CI_TERMINATED_BY_EXIT | §5 | Exit OS v1.7 §7.1 (metadata) | TRACED |
| Inbound: ENFORCEMENT_POSTURE_UPDATED | §5 | Exit OS v1.7 §7.1 | TRACED |
| Inbound: DEVICE_WRITE_OFF_CONFIRMED | §5 | Exit OS v1.7 §7.1 | TRACED |
| Inbound: CUSTODY_CONFIRMED | §5 | Exit OS v1.7 §7.1 | TRACED |
| Inbound: COVERAGE_STATE_ALTERNATE_AVAILABLE | §5 | Exit OS v1.7 §7.1 | TRACED |
| Inbound: ZONE_VIABILITY | §5 | Exit OS v1.7 §7.1 (advisory) | TRACED |
| Inbound: ZONE_DEFINITION | §5 | Exit OS v1.7 §7.1 (advisory) | TRACED |
| Inbound: ZONE_INACTIVE_DECLARED | §5 | Exit OS v1.7 §7.1 | TRACED |
| Inbound: ZONE_INACTIVE_REVERSED | §5 | Exit OS v1.7 §7.1 | TRACED |
| Inbound: SETTLEMENT_EXECUTION_COMPLETE | §5 | Exit OS v1.7 §7.1 | TRACED |
| Monotonic forward-only progression (INV-EXO-02) | §1 / §3.2 | Exit OS v1.7 §3.2 | TRACED |
| Risk monotonicity R0→R1→R2 (INV-EXO-03) | §1 / §3.2 | Exit OS v1.7 §3.3 | TRACED |
| S6 terminal guard (no further mutations, INV-EXO-11) | §1 / §3.2 | Exit OS v1.7 §3.1 | TRACED |
| S4 point of no return (INV-EX-12) | §1 / §3.2 | Exit OS v1.7 §3.2 | TRACED |
| S5 gate completeness — custody + settlement OR P36 (INV-EXO-10) | §3.2 TX-10 | Exit OS v1.7 §3.5 | TRACED |
| Params: P23–P39 (owned, exit timers + viability thresholds) | §3.4 | Exit OS v1.7 §5 | TRACED |
| Params: P132–P135 (owned, timeout + zone persistence) | §3.4 | Exit OS v1.7 §5 | TRACED |
| Params: P170–P172 (owned, grace windows + cooloff) | §3.4 | Exit OS v1.7 §5 | TRACED |

---

## Sign-Off

| Role | Name | Date | Status |
|---|---|---|---|
| System Designer (author) | Mukul (SD1) | 2026-03-24 | SIGNED |
| System Designer (cross-review) | Adit | | Pending |
| Architecture Governor | Satyam | | Pending |

**Gate conditions:**
- [x] No placeholder text remains anywhere in the document
- [x] No bracketed fill markers `[ ]` remain
- [x] Every §8 failure row has a structured log code
- [x] Every §1 invariant has enforcement + violation pattern
- [x] §2C Approved Inputs complete — no unlisted input types
- [x] §2C Timer Detail complete for every timer listed
- [x] §3.4 Parameter Bindings lists every SPR parameter
- [x] Every §4 event has Classification + Replay safety
- [x] Every §5 consumed event has State derivation + Semantic validation
- [x] Every §5 endpoint has authorization check
- [x] Every §5 endpoint has idempotency check
- [x] §9.4 Flyway migrations listed with exact file names
- [x] §11.7 Chain test coverage declared
- [x] §12 blocking issues resolved (OI-XS-06, OI-XS-07, OI-XS-08 RESOLVED)
- [x] No Invention Declaration — signed by SD1, OS→Spec trace table complete, all rows TRACED

**Spec status on sign-off:** DRAFT — 0 OI blockers. 2 OS paths v1-INACTIVE (P39, R1). 0 pending ESR amendments. Codegen-ready. Pending Satyam sign-off.

---
*Wiom Platform — Exit Service Build Spec v1.2 | Template v2.5 | March 2026 | DRAFT*
