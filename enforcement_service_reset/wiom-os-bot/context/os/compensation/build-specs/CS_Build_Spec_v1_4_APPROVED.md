# Service Build Spec — Compensation Service (CS)
**Version:** v1.4
**Status:** APPROVED (execution-layer update from v1.3)
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | Compensation Service (CS) |
| OS document + version | Compensation OS v1.9 (LOCKED) |
| Backend Architecture version | Backend Architecture v2.1 |
| Scaffold version | Scaffold v2.16 (LOCKED) |
| ESR version | ESR v2.19 (LOCKED) |
| CEF version | CEF v2.0 |
| SPR version | SPR v1.17 (LOCKED) |
| Wave | Wave 1 |
| Kubernetes name | `compensation-svc` |
| System designer | Adit (Claude) |
| Open issue IDs referenced | None — all issues resolved in Compensation OS v1.9 |
| Approved by (architecture gate) | Satyam — pending |

> **BUILD SEQUENCING:** CS is Tier 2 in the writing dependency order. CS consumes events from CLS (CL_CONNECTION_ACTIVATED, CL_DEACTIVATION_INITIATED, CL_CONNECTION_DEACTIVATED, CL_CSP_CHANGED), QS (EVALUATION_CYCLE_CLOSED), ES (ENFORCEMENT_POSTURE_UPDATED, ES_HEALTHY_CYCLE_CONFIRMED), CIS (CI_SUPPORT_DISBURSEMENT_APPROVED, CI_TERMINATED_BY_EXIT), ACS (CUSTODY_CARRY_FEE_ACCRUED), XS (EXIT_TRIGGER_UPSIDE_PAUSE, EXIT_TRIGGER_SETTLEMENT, EXIT_INITIATED, EXIT_STAGE_CHANGED, EXIT_COMPLETED), and PS (SETTLEMENT_EXECUTION_COMPLETE). All emitter ESR contracts are locked.

> **AGENT RULE:** This spec is the sole behavioral input to code generation for this service. Execution patterns come from CEF v2.0. Codegen discipline comes from CLAUDE.md v2.0. If this spec is incomplete, the agent must stop and flag — not invent behavior to fill the gap.

---

## §0 — Single Responsibility Statement

**This service is responsible for:**

Computing and managing CSP compensation entitlements, bonus eligibility, settlement lifecycle, and posture-driven economic state within the Wiom platform. CS owns the compensation state machine (5 states: FULL, BONUS_SUSPENDED, FINANCIAL_HOLD, PAYOUT_FROZEN, SETTLED), the entitlement ledger (base payout credits, bonus credits, intervention support, carry fee debits), the settlement finality lifecycle (lock, correction), and posture-driven entitlement adjustments. CS consumes connection lifecycle events from CLS, quality evaluation signals from QS, enforcement posture signals from ES, intervention support approvals from CIS, carry fee accruals from ACS, and exit lifecycle signals from XS. CS emits COMP_ENTITLEMENT_UPDATED, COMP_SETTLEMENT_STATUS_UPDATED, COMP_CONNECTION_CREDIT_ISSUED, COMP_INTERVENTION_SUPPORT_CREATED, SETTLEMENT_LOCKED, COMP_POSTURE_CHANGED, and SETTLEMENT_CORRECTION_ISSUED.

**This service is NOT responsible for:**

- Executing wallet mutation, settlement payout, or withdrawal (PS — Payment Service)
- Evaluating service quality or SLA compliance state (QS — Quality Service)
- Determining enforcement posture or freeze triggers (ES — Enforcement Service)
- Managing device custody state or carry fee computation (ACS — Asset Custody Service)
- Deciding routing state or zone allocation (DAS — Demand & Allocation Service)
- Managing connection lifecycle or activation state (CLS — Connection Lifecycle Service)
- Managing exit lifecycle or stage progression (XS — Exit Service)
- Managing customer intervention programs (CIS — Customer Intervention Service)
- Writing back to any upstream OS

> **AGENT RULE:** The paragraph above is the bounding box for this service. The agent must not implement behavior outside this description. If a scenario requires behavior outside this description, flag it — do not expand scope.

> **CEF Implementation:** This service implements the Common Engineering Framework v2.0 for: §1 Ordering (YES), §2 Precedence (YES), §3 Replay (YES), §4 Dup Handling (YES), §5 Ingress (NO — CS has no external commands that create canonical events), §6 Audit (YES — add csp_id), §7 Enum (YES), §8 Naming (YES), §9 Correlation (YES). Per CEF v2.0 §11 applicability matrix.

**Settlement Finality Rule (governing text — from Compensation OS v1.9 §6):**

> Once SETTLEMENT_LOCKED fires, the locked_amount for that cycleId is immutable. No event may cause recomputation. Late arrivals apply to next cycle. Errors discovered BEFORE settlement lock → Path A (reject and re-derive; no SETTLEMENT_CORRECTION_ISSUED because nothing was locked). Errors discovered AFTER settlement lock → Path B (emit SETTLEMENT_CORRECTION_ISSUED as an adjustment; original settlement never mutated).

---

## §1 — Invariant Checklist

> **AGENT RULE:** Every invariant below must be implemented as a named guard function. Invariants are not comments. Each one is a runtime check. Violation handling is not uniform — follow the exact pattern specified per invariant row.

| Invariant ID | Rule (exact from OS doc) | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| INV-COMP-01 | Base payout is unconditional per valid recharge. No posture, freeze, or exit state may reduce base payout to zero. | `guardBasePayoutUnconditional()` | Called on every credit computation. Validates base_payout_amount > 0 when recharge is valid. | (A) reject locally — LOG_BASE_PAYOUT_ZERO_PREVENTED. |
| INV-COMP-02 | Once entitlement is computed, it is immutable. No retroactive change. | `guardEntitlementImmutability()` | Called before any entitlement write. If entitlement already finalized (FINAL), reject modification. | (A) reject locally — LOG_ENTITLEMENT_IMMUTABLE. |
| INV-COMP-03 | All credits via events only. No manual entries. No manual deductions. | `guardEventSourcedCredits()` | Called on every credit write. Validates source_event_id is non-null. | (A) reject locally — throw `MissingSourceSignalException` + LOG_NO_SOURCE_SIGNAL. |
| INV-COMP-04 | Bonus eligibility requires: overall_quality_state = COMPLIANT AND ss_domain_state = COMPLIANT. Both must hold. | `guardBonusEligibility()` | Called at bonus computation (EVALUATION_CYCLE_CLOSED handler). Validates both conditions. | (A) reject locally — bonus = 0, LOG_BONUS_ELIGIBILITY_FAILED. |
| INV-COMP-05 | First-month rule: bonus eligibility begins after first full C02 window following first INITIAL activation. | `guardFirstMonthRule()` | Called at bonus computation. Checks if CSP has completed first full C02 window since first INITIAL activation. | (A) reject locally — bonus = 0 for first incomplete window. |
| INV-COMP-06 | Posture precedence: PAYOUT_FROZEN > FINANCIAL_HOLD > BONUS_SUSPENDED > FULL. When multiple triggers active, resolve to highest severity. | `guardPosturePrecedence()` | Called on every posture evaluation. Uses resolvePostureFromActiveTriggers algorithm. | Structural — always resolves to highest. |
| INV-COMP-07 | Entitlement computation continues during freeze. Settlement locks what exists at lock time. | `guardEntitlementContinuesDuringFreeze()` | Structural — entitlement handlers do not check for PAYOUT_FROZEN before computing. Settlement handler captures snapshot. | Structural — verified by test. |
| INV-COMP-08 | Settlement amount = sum of immutable, event-linked line items. Fully decomposable. | `guardSettlementDecomposability()` | Called at settlement lock. Validates all line items present, sum matches locked_amount. | (A) reject locally — LOG_SETTLEMENT_NOT_DECOMPOSABLE. |
| INV-COMP-09 | SETTLED is terminal and irreversible. Once exit settlement is computed, no further entitlement accrues, ledger is closed. | `guardTerminalState()` | Called as FIRST check in every inbound handler. If comp_posture = SETTLED, reject all mutations. | (A) reject locally — return 200 + LOG_EVENT_AFTER_SETTLEMENT_DISCARDED. |
| INV-COMP-10 | No retroactive clawback of earned base payout. Forward-effective corrections only. | `guardNoRetroactiveClawback()` | Structural — no handler reverses issued credits. Corrections only via SETTLEMENT_CORRECTION_ISSUED (Path B). | Structural — no reversal code path exists. |
| INV-COMP-11 | CS does not invent correction authority. Approving authority is defined outside CS and referenced only by ID. | `guardCorrectionAuthority()` | Called before SETTLEMENT_CORRECTION_ISSUED emission. Validates approval_reference is non-null. | (A) reject locally — CORRECTION_PENDING_APPROVAL + ops alert. |
| INV-COMP-12 | CS does not check PS wallet state. CS computes economic intent only. | Structural — no PS state read in any handler. | Code review gate (§11.5). | Flag during review. |
| INV-COMP-13 | Posture change requires ES_HEALTHY_CYCLE_CONFIRMED for current cycle. Absent → POSTURE_UNVERIFIED, defer posture change, base continues. | `guardPostureVerification()` | Called in ENFORCEMENT_POSTURE_UPDATED handler. Checks es_health_confirmed = true for current cycle. | (A) flag POSTURE_UNVERIFIED, skip posture change, LOG_CS_POSTURE_UNVERIFIED. |
| INV-CS-07 | Every credit applied to a CSP earning record emits COMP_CONNECTION_CREDIT_ISSUED. | `guardCreditEventCompleteness()` | After every credit INSERT, verify corresponding COMP_CONNECTION_CREDIT_ISSUED is scheduled in same transaction. | (B) publish domain failure event + ops alert if credit mutation has no corresponding event. |
| INV-CS-08 | recharge_event_ref is deduplication key for CONNECTION_ENTITLEMENT credits. | Structural — unique index on credits(recharge_event_ref). | Database constraint. | Duplicate rejected by DB constraint. |

---

## §2 — Boundary Prohibitions

> **AGENT RULE:** Every item below is a hard constraint. If generating code that would violate any prohibition, stop and flag. Do not find a workaround.

| This service must NEVER: | Architectural reason |
|---|---|
| Read directly from another service's database | RDS security group isolation. Each service owns dedicated PostgreSQL. |
| Make direct RestClient / HTTP calls bypassing HttpRoutingPublisher | All cross-service dispatch via HttpRoutingPublisher for routing registry + Permit.io. |
| Emit an event it does not own per ESR Event Authority Registry | Event authority is fixed per ESR v2.19. CS owns COMP_ENTITLEMENT_UPDATED, COMP_SETTLEMENT_STATUS_UPDATED, COMP_CONNECTION_CREDIT_ISSUED, COMP_INTERVENTION_SUPPORT_CREATED, SETTLEMENT_LOCKED, COMP_POSTURE_CHANGED, and SETTLEMENT_CORRECTION_ISSUED. |
| Call publishEvent() or outbox.schedule() outside of a @Transactional method | namastack-outbox transactional capture guarantee. All event scheduling must be within @Transactional. Use replayAwareOutbox.schedule() — never raw Outbox or ApplicationEventPublisher. |
| Write to another service's state store | Domain ownership is absolute. |
| Write back to Quality OS, Enforcement OS, Exit OS, or any upstream OS | CS computes entitlement — it does not influence upstream evaluation or enforcement. |
| Compute enforcement posture or quality evaluation | CS consumes upstream signals. It does not decide posture or quality. |
| Apply discretionary corrections, rounding, or adjustments without approval_reference | Every correction must reference an external approving authority (INV-COMP-11). |
| Execute settlement payout or wallet mutation | Settlement execution is PS responsibility. CS locks the amount only. |
| Consume CUSTOMER_RECHARGE_CONFIRMED or CUSTOMER_RECHARGE_VALIDATOR events | CS consumes only CSP recharge events via CLS. Customer recharge is separate domain. |

---

## §2B — Dependency Declaration

**This service is allowed to depend on:**

| Dependency | Type | Purpose |
|---|---|---|
| ReplayAwareOutbox (CEF v2.0 §3) | Infrastructure | Schedule domain events within @Transactional. namastack-outbox persists to outbox_records in same transaction. ReplayAwareOutbox wraps raw Outbox to enforce replay suppression. Business code calls replayAwareOutbox.schedule() — never raw Outbox. |
| HttpRoutingPublisher (shared library) | Infrastructure | Cross-service event dispatch after commit. Triggered by namastack-outbox @OutboxEventHandler. Reads routing rules from Redis registry. Validates payload via Glue Schema Registry. Checks Permit.io authorization. Business code does not call this directly. |
| ServiceAuthorizationFilter (shared library) | Infrastructure | Inbound request authorization via Permit.io. Every incoming HTTP request is verified against Permit.io PDP before the controller handles it. |
| CorrelationFilter (CEF v2.0 §9) | Infrastructure | Populates MDC from inbound HTTP headers: X-Correlation-Id → MDC "correlationId", X-Causation-Event-Id → MDC "causationEventId", X-Source-Service → MDC "actor". Mandatory on every service. |
| WiomOutboxContextProvider (CEF v2.0 §9) | Infrastructure | Bridges MDC across namastack-outbox async boundary. Captures correlationId/causationEventId/actor from MDC at outbox.schedule() time, restores them when @OutboxEventHandler fires on polling thread. Without this, all outbound event headers are null. |
| Own PostgreSQL instance | Infrastructure | State store (`entitlements`, `settlement_records`, `credits`, `correction_records`, `outbox_records` (namastack-managed), `processed_events` tables). |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. This service does not write to Redis. |
| AWS Glue Schema Registry | Infrastructure | Payload validation at dispatch. HttpRoutingPublisher validates event payloads at runtime before dispatch. Validation is automatic — business code does not call Glue directly. |
| Permit.io PDP (local sidecar) | Infrastructure | Authorization checks. Sub-millisecond against local PDP. No external network call on hot path. |
| Spring @Scheduled | Infrastructure | Timer-based jobs: bonus evaluation window close, settlement cycle. |

**This service must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Other service PostgreSQL instances | RDS security group prohibition. |
| RestClient / WebClient directly | Must go via HttpRoutingPublisher. |
| Kafka / EventBridge / any message bus | Architecture eliminated. namastack-outbox + HTTP routing. |
| Spring ApplicationEventPublisher (for canonical events) | Replaced by ReplayAwareOutbox. ApplicationEventPublisher must not be used for canonical event emission. |
| CUSTOMER_RECHARGE_VALIDATOR or CAES | CS consumes only CSP recharge events via CLS. Customer recharge is separate domain. |
| Quality OS, Enforcement OS data stores | CS consumes events from QS and ES. No direct reads. |

> **AGENT RULE:** If the generated code introduces a dependency not in the allowed list above, stop and flag.

---

## §2C — Approved Inputs

> **AGENT RULE:** This service may ONLY be triggered by inputs listed below. No background jobs, no polling loops, no timers, no internal schedulers unless explicitly listed.

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP event dispatch (internal) | CL_CONNECTION_ACTIVATED | CLS -> POST /compensation/connection-activated | ServiceAuthorizationFilter: Permit.io PDP verifies caller = connection-svc. |
| HTTP event dispatch (internal) | CL_DEACTIVATION_INITIATED | CLS -> POST /compensation/deactivation-initiated | ServiceAuthorizationFilter: Permit.io PDP verifies caller = connection-svc. |
| HTTP event dispatch (internal) | CL_CONNECTION_DEACTIVATED | CLS -> POST /compensation/connection-deactivated | ServiceAuthorizationFilter: Permit.io PDP verifies caller = connection-svc. |
| HTTP event dispatch (internal) | CL_CSP_CHANGED | CLS -> POST /compensation/csp-changed | ServiceAuthorizationFilter: Permit.io PDP verifies caller = connection-svc. |
| HTTP event dispatch (internal) | EVALUATION_CYCLE_CLOSED | QS -> POST /compensation/evaluation-cycle-closed | ServiceAuthorizationFilter: Permit.io PDP verifies caller = quality-svc. |
| HTTP event dispatch (internal) | ENFORCEMENT_POSTURE_UPDATED | ES -> POST /compensation/enforcement-posture-updated | ServiceAuthorizationFilter: Permit.io PDP verifies caller = enforcement-svc. |
| HTTP event dispatch (internal) | ES_HEALTHY_CYCLE_CONFIRMED | ES -> POST /compensation/es-healthy-cycle-confirmed | ServiceAuthorizationFilter: Permit.io PDP verifies caller = enforcement-svc. |
| HTTP event dispatch (internal) | CI_SUPPORT_DISBURSEMENT_APPROVED | CIS -> POST /compensation/ci-support-disbursement-approved | ServiceAuthorizationFilter: Permit.io PDP verifies caller = intervention-svc. |
| HTTP event dispatch (internal) | CUSTODY_CARRY_FEE_ACCRUED | ACS -> POST /compensation/custody-carry-fee-accrued | ServiceAuthorizationFilter: Permit.io PDP verifies caller = custody-svc. |
| HTTP event dispatch (internal) | EXIT_TRIGGER_UPSIDE_PAUSE | XS -> POST /compensation/exit-trigger-upside-pause | ServiceAuthorizationFilter: Permit.io PDP verifies caller = exit-svc. |
| HTTP event dispatch (internal) | EXIT_TRIGGER_SETTLEMENT | XS -> POST /compensation/exit-trigger-settlement | ServiceAuthorizationFilter: Permit.io PDP verifies caller = exit-svc. |
| HTTP event dispatch (internal) | EXIT_INITIATED | XS -> POST /compensation/exit-initiated | ServiceAuthorizationFilter: Permit.io PDP verifies caller = exit-svc. |
| HTTP event dispatch (internal) | EXIT_STAGE_CHANGED | XS -> POST /compensation/exit-stage-changed | ServiceAuthorizationFilter: Permit.io PDP verifies caller = exit-svc. |
| HTTP event dispatch (internal) | EXIT_COMPLETED | XS -> POST /compensation/exit-completed | ServiceAuthorizationFilter: Permit.io PDP verifies caller = exit-svc. |
| HTTP event dispatch (internal) | CI_TERMINATED_BY_EXIT | CIS -> POST /compensation/ci-terminated-by-exit | ServiceAuthorizationFilter: Permit.io PDP verifies caller = intervention-svc. |
| HTTP event dispatch (internal) | SETTLEMENT_EXECUTION_COMPLETE | PS -> POST /compensation/settlement-execution-complete | ServiceAuthorizationFilter: Permit.io PDP verifies caller = payment-svc. |
| Timer | bonus_evaluation_close | Internal scheduler | Monthly: evaluates bonus at C02 window close. Emits COMP_ENTITLEMENT_UPDATED. |
| Timer | settlement_cycle | Internal scheduler | Per settlement cadence: locks settlement, emits SETTLEMENT_LOCKED. |
| HTTP read (external) | CSP_ENTITLEMENT_READ | CSP App / Ops via API Gateway -> GET /compensation/csp/{csp_id}/entitlement | JWT/OAuth. Read-only. No state mutation. |
| HTTP read (external) | CSP_EARNINGS_READ | CSP App / Ops via API Gateway -> GET /compensation/csp/{csp_id}/earnings?cycle={cycle_id} | JWT/OAuth. Read-only. No state mutation. |
| HTTP read (external) | CSP_SETTLEMENT_STATUS_READ | Ops via API Gateway -> GET /compensation/csp/{csp_id}/settlement-status | JWT/OAuth. Read-only. No state mutation. Ops-only. |
| namastack-outbox retry | Re-dispatches incomplete events from outbox_records | namastack-outbox automatic polling | Idempotency via processed_events. |

---

## §2D — Execution Semantics (MANDATORY — CEF v2.0 Alignment)

> **This section defines HOW handlers execute under namastack-outbox. Every handler in §5 follows this lifecycle. No exceptions.**

### 2D.1 — Event Lifecycle (Consumer + Producer in One Handler)

Every §5 handler that consumes an event AND emits an event follows this exact sequence:

```
CONSUMER SIDE (inbound — before business logic):

  HTTP request arrives at EventController
    → ServiceAuthorizationFilter (Permit.io PDP verifies caller via mTLS identity)
      X-Source-Service header = logging/MDC metadata ONLY, not authorization
    → CorrelationFilter populates MDC:
      X-Correlation-Id     → MDC "correlationId"
      X-Causation-Event-Id → MDC "causationEventId"
      X-Source-Service      → MDC "actor"
    → OrderedDispatchCoordinator
      → EventOrderingBuffer (partition_key = csp_id for CS)
        - Events held and reordered by event_timestamp ASC
        - Buffer timeout: 30s, max size: 100 per partition_key
        - Late event (event_timestamp < last_processed_timestamp):
          → processed_events = FAILED, LOG_LATE_EVENT_REJECTED
          → return HTTP 200 (NOT 4xx — namastack retries on non-200)
      → PrecedenceResolver (same-timestamp conflicts per §5 precedence table)
      → Idempotency check (processed_events: event_id + partition_key)
        - Duplicate → return HTTP 200, LOG_DUPLICATE_EVENT_DISCARDED
      → Guards (all §5 guard conditions checked)
        - Terminal state (SETTLED) → return HTTP 200 (no-op)
        - Entity not found → return HTTP 404
        - Invalid state → return HTTP 422

HANDLER (business logic — within @Transactional):

  → State mutation (entitlements, credits, settlement_records, correction_records)
  → Audit log write (cs_audit_log — same transaction)
  → processed_events INSERT (status = PROCESSED — same transaction)
  → [IF handler emits canonical event]:
      ReplayAwareOutbox.schedule(event)
        → outbox_records INSERT (same transaction as state mutation)
        → event payload captured NOW with all data needed for dispatch
  → [IF handler emits INTERNAL event]:
      @EventListener (in-process only — NO outbox_records write)
  → COMMIT (all of the above atomic)

PRODUCER SIDE (outbound — after commit, different thread):

  → namastack-outbox polls outbox_records (processed_at = NULL)
  → WiomOutboxContextProvider restores MDC (correlationId, causationEventId, actor)
  → @OutboxEventHandler triggers HttpRoutingPublisher
    → Glue Schema Registry validates payload (pre-dispatch)
    → Permit.io checks outbound authorization (source → target)
    → HTTP dispatch to consumer(s) per Redis routing registry
    → Required target fails → exception → namastack retries per policy
    → Optional target fails → logged, not retried
    → All targets succeed → outbox_records.processed_at = NOW()
```

**Partition key normalization (consumer-side re-keying):** CLS events (CL_CONNECTION_ACTIVATED, CL_DEACTIVATION_INITIATED, CL_CONNECTION_DEACTIVATED, CL_CSP_CHANGED) use connection_id as partition_key at the producer side (ESR defines partition_key = connection_id for CLS). CS re-keys these to csp_id on the consumer side because CS ordering and state mutations are per-CSP. This is a deliberate consumer-side normalization, not a CEF violation. ES_HEALTHY_CYCLE_CONFIRMED uses cycle_id as partition_key at the producer side — CS re-keys to the relevant csp_id(s) affected by that cycle.

### 2D.2 — Consumer Rules (This Service Receiving Events)

| Rule | Detail | CEF Reference |
|---|---|---|
| Idempotency key | `(event_id, partition_key)` — partition_key = csp_id for ALL CS handlers. Even events where ESR defines a different partition_key (e.g., CLS events use connection_id at producer side), CS re-keys to csp_id on the consumer side because CS ordering and state mutations are per-CSP. This is a deliberate consumer-side normalization, not a CEF violation. | CEF v2.0 §4.2 |
| Ordering | EventOrderingBuffer per partition_key. 30s buffer, 100 max. | CEF v2.0 §1 |
| Late event handling | event_timestamp < last_processed_timestamp → FAILED in processed_events, HTTP 200 returned. NOT 4xx. namastack interprets non-200 as failure and retries. | CEF v2.0 §1.3 |
| Duplicate handling | Same (event_id, partition_key) already in processed_events → HTTP 200, LOG_DUPLICATE_EVENT_DISCARDED. No state change. | CEF v2.0 §4.3 |
| Terminal state | If comp_posture = SETTLED → HTTP 200 (no-op). Log specific code per handler. | Per §5 handler guard tables |
| Auth | Permit.io PDP verifies caller identity via mTLS. X-Source-Service is MDC metadata, NOT authorization. | CEF v2.0 §5.1 |

### 2D.3 — Producer Rules (This Service Emitting Events)

| Rule | Detail | CEF Reference |
|---|---|---|
| Emission mechanism | `ReplayAwareOutbox.schedule(event)` — never raw `Outbox` or `ApplicationEventPublisher` | CEF v2.0 §3, CLAUDE.md Rule 9 |
| outbox_records ownership | namastack-outbox owns this table. Business code must NOT read/write it directly. | CEF v2.0 §4.1 |
| Write timing | outbox_records INSERT happens within @Transactional — same commit as state mutation | CEF v2.0 Two-Sided Model |
| Dispatch timing | AFTER commit. namastack-outbox polls, triggers @OutboxEventHandler on different thread. | Architecture v2.1 §5.1 |
| Data capture rule | ALL data needed in dispatched event must be in the payload at schedule() time. No local variables, no ThreadLocal, no request scope available at dispatch time. | CEF v2.0 Two-Sided Model, CLAUDE.md Rule 10 |
| Context propagation | WiomOutboxContextProvider captures MDC (correlationId, causationEventId, actor) at schedule() time, restores at dispatch time. | CEF v2.0 §9 |
| Retry semantics | namastack-outbox retries per configured policy (exponential backoff, max 5, initial 1s, max 300s). Required target failure → event stays incomplete, retried. Optional target failure → logged only. | Architecture v2.1 §5.7 |
| Retry exhaustion | If max retries exhausted for a required target: event remains in outbox_records as permanently incomplete. Alert fires (LOG_OUTBOX_RETRY_EXHAUSTED). Ops investigates. Event is NOT silently dropped — it stays in outbox_records until manually resolved or target recovers and a manual re-trigger is issued. This is a production incident, not a normal flow. | Architecture v2.1 §12.3 |
| INTERNAL events | Emitted via @EventListener (in-process). Do NOT enter outbox_records. Do NOT go through HttpRoutingPublisher. Do NOT register in Glue. | CEF v2.0 §7 |

### 2D.4 — Replay Rules (When ReplayModeContext.isReplay() = true)

| Action | Behavior during replay | CEF Reference |
|---|---|---|
| State mutation | **YES** — replay rebuilds state | CEF v2.0 §3.3 |
| ReplayAwareOutbox.schedule() | **SUPPRESSED** — wrapper checks isReplay(), logs but does not write to outbox_records | CEF v2.0 §3.3 |
| @EventListener (INTERNAL) | **SUPPRESSED** — all side-effect triggers check ReplayModeContext | CEF v2.0 §3.3 |
| COMMAND events (EXIT_TRIGGER_UPSIDE_PAUSE, EXIT_TRIGGER_SETTLEMENT) | **SKIP** — log as REPLAY_SKIPPED in processed_events | CEF v2.0 §3.3 |
| External side-effects (notification, SMS) | **SUPPRESSED** | CEF v2.0 §3.3 |
| Audit log write | **YES** — audit log is part of state, not a side effect | CEF v2.0 §6 |

### 2D.5 — HTTP Response Semantics (Routed Events)

| Scenario | HTTP Code | Why |
|---|---|---|
| Event processed successfully | 200 | Normal |
| Duplicate event (idempotency gate) | 200 | Inform namastack "delivery succeeded" — do not retry |
| Late event (below watermark) | 200 | Inform namastack "delivery succeeded" — intentional rejection, not failure |
| Terminal state (SETTLED comp_posture) | 200 | No-op is a valid outcome — do not retry |
| Entity not found | 404 | Real error — namastack may retry (entity may not exist yet) |
| Guard failure (wrong state) | 422 | Domain error — namastack may retry (state may change) |
| Unauthorized caller (Permit.io deny) | 403 | Security error — do not retry |
| Payload validation failure | 400 | Permanent error — do not retry |
| Internal server error | 500 | Transient — namastack retries per policy |

**Critical rule:** Any scenario where the event was correctly received and intentionally rejected (duplicate, late, terminal) MUST return 200. Only scenarios where the event could not be processed due to a real error return 4xx/5xx.

### 2D.6 — Ingress Lifecycle

**CS has no ingress endpoints.** CS has no external commands that create canonical events. All CS inputs are inbound routed events from upstream services or internal timers. The read endpoints (§6B) are query-only and do not mutate state or emit events. Per CEF v2.0 §11 matrix: Ingress = NO for CS.

### 2D.7 — Async Invariant (BINDING)

> **Execution is asynchronous post-commit. No handler may assume downstream state is updated within the same request cycle.**

---

## §3 — State Model

### 3.1 — States

> **AGENT RULE:** These are the ONLY valid states. The enum must contain exactly these values. No additional states.

| State | Name | Description |
|---|---|---|
| FULL | Full Entitlement | Default. Base payout + bonus eligibility active. No holds, no freezes. |
| BONUS_SUSPENDED | Bonus Suspended | Base continues. Bonus eligibility paused. Performance track: RESTRICTED. |
| FINANCIAL_HOLD | Financial Hold | Base continues. Bonus suspended implicitly. FPV hold applied. Integrity track. |
| PAYOUT_FROZEN | Payout Frozen | Entitlement computation continues but payouts frozen. Most severe pre-terminal. |
| SETTLED | Settled | Terminal. Exit settlement computed. Ledger closed. Irreversible. |

**Transient flag (not a state):** `POSTURE_UNVERIFIED` — processing flag when ES_HEALTHY_CYCLE_CONFIRMED absent for current cycle. Base payout continues unconditionally. Posture-dependent changes deferred.

**State ordering (severity):** FULL < BONUS_SUSPENDED < FINANCIAL_HOLD < PAYOUT_FROZEN < SETTLED. When multiple triggers active, resolve to highest severity.

### 3.2 — Allowed Transitions

| # | From | To | Trigger Event | Action |
|---|---|---|---|---|
| T1 | FULL | BONUS_SUSPENDED | ENFORCEMENT_POSTURE_UPDATED (posture=RESTRICTED) | Pause bonus eligibility. Base continues. Record state change. |
| T2 | FULL | FINANCIAL_HOLD | ENFORCEMENT_POSTURE_UPDATED (posture=FPV_FLAGGED) | Compute hold amount. Apply hold. Bonus suspended implicitly. |
| T3 | FULL | PAYOUT_FROZEN | ENFORCEMENT_POSTURE_UPDATED (posture=SUSPENDED) | Freeze all payouts. Entitlement computation continues. |
| T4 | BONUS_SUSPENDED | FULL | ENFORCEMENT_POSTURE_UPDATED (posture=ACTIVE, no other triggers) | Resume bonus eligibility. Full entitlement restored. |
| T5 | BONUS_SUSPENDED | FINANCIAL_HOLD | ENFORCEMENT_POSTURE_UPDATED (posture=FPV_FLAGGED) | Add hold. Bonus already suspended. |
| T6 | BONUS_SUSPENDED | PAYOUT_FROZEN | ENFORCEMENT_POSTURE_UPDATED (posture=SUSPENDED) | Freeze payouts. Supersedes bonus suspension. |
| T7 | FINANCIAL_HOLD | FULL or BONUS_SUSPENDED | ENFORCEMENT_POSTURE_UPDATED (FPV_CLEARED) | Release hold. Revert to underlying performance state. |
| T8 | FINANCIAL_HOLD | PAYOUT_FROZEN | ENFORCEMENT_POSTURE_UPDATED (posture=SUSPENDED) | Freeze payouts. Hold remains. |
| T9 | PAYOUT_FROZEN | Prior active state | ENFORCEMENT_POSTURE_UPDATED (REINSTATED) | Unfreeze. Revert to highest remaining active trigger state. |
| T10 | ANY | SETTLED | EXIT_TRIGGER_SETTLEMENT or EXIT_COMPLETED | Compute exit settlement snapshot. Close ledger. Irreversible. |

**Revert logic:** When a higher-severity trigger lifts, CS does NOT revert to FULL. It reverts to the highest remaining active trigger state. Example: PAYOUT_FROZEN (suspension) + BONUS_SUSPENDED (restriction). Suspension lifts → revert to BONUS_SUSPENDED, not FULL.

**Posture Revert Algorithm (T7, T9):**

```
FUNCTION resolvePostureFromActiveTriggers(active_triggers: JSONB[]):
    IF active_triggers contains 'FPV_FLAGGED':
        RETURN 'PAYOUT_FROZEN'
    ELSE IF active_triggers contains 'RESTRICTED':
        RETURN 'FINANCIAL_HOLD'
    ELSE IF active_triggers contains 'CAPABILITY_RESET':
        RETURN 'BONUS_SUSPENDED'
    ELSE IF active_triggers is empty:
        RETURN 'FULL'
    ELSE:
        LOG_UNEXPECTED_TRIGGER_STATE(active_triggers)
        RETURN 'FULL'  -- safe fallback, alert ops
```

**Resolution order:** PAYOUT_FROZEN > FINANCIAL_HOLD > BONUS_SUSPENDED > FULL. Highest-severity remaining trigger wins.

**Total coverage:** Every value in active_triggers must be one of: FPV_FLAGGED, RESTRICTED, CAPABILITY_RESET. Any other value triggers the ELSE fallback with ops alert.

### 3.3 — State Store Schema

```sql
CREATE TABLE entitlements (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    csp_id UUID NOT NULL,
    earning_period_id VARCHAR(20) NOT NULL,
    earning_period_start TIMESTAMP WITH TIME ZONE NOT NULL,
    earning_period_end TIMESTAMP WITH TIME ZONE NOT NULL,
    comp_posture VARCHAR(40) NOT NULL DEFAULT 'FULL',
    base_payout_amount BIGINT NOT NULL DEFAULT 0,
    bonus_tier VARCHAR(20) NOT NULL DEFAULT 'NONE',
    bonus_amount BIGINT NOT NULL DEFAULT 0,
    upside_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    entitlement_status VARCHAR(20) NOT NULL DEFAULT 'PROVISIONAL',
    rate_card_version VARCHAR(10) NOT NULL,
    posture_verification_status VARCHAR(20) NOT NULL DEFAULT 'VERIFIED',
    es_health_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    active_triggers JSONB NOT NULL DEFAULT '[]',
    computed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    UNIQUE(csp_id, earning_period_id)
);

CREATE INDEX idx_entitlements_csp_id ON entitlements(csp_id);
CREATE INDEX idx_entitlements_period ON entitlements(earning_period_id);
```

```sql
CREATE TABLE credits (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    csp_id UUID NOT NULL,
    credit_type VARCHAR(40) NOT NULL,
    amount BIGINT NOT NULL CHECK (amount > 0),
    connection_id UUID,
    recharge_event_ref VARCHAR(100),
    program_ref VARCHAR(100),
    earning_period_id VARCHAR(20) NOT NULL,
    credit_sequence BIGINT NOT NULL,
    issued_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_credits_csp_id ON credits(csp_id);
CREATE INDEX idx_credits_csp_period ON credits(csp_id, earning_period_id);
CREATE UNIQUE INDEX idx_credits_sequence ON credits(csp_id, credit_sequence);
CREATE UNIQUE INDEX idx_credits_recharge_ref ON credits(recharge_event_ref) WHERE recharge_event_ref IS NOT NULL;
```

```sql
CREATE TABLE settlement_records (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    csp_id UUID NOT NULL,
    earning_period_id VARCHAR(20) NOT NULL,
    cycle_id VARCHAR(100) NOT NULL,
    settlement_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    locked_amount BIGINT,
    entitlement_breakdown JSONB,
    enforcement_posture_at_lock VARCHAR(40),
    settlement_reference_id VARCHAR(100),
    locked_at TIMESTAMP WITH TIME ZONE,
    status_changed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    failure_reason_code VARCHAR(100),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    UNIQUE(csp_id, cycle_id)
);
```

```sql
CREATE TABLE correction_records (
    correction_event_id UUID PRIMARY KEY,
    csp_id UUID NOT NULL,
    original_settlement_ref UUID NOT NULL,
    correction_amount BIGINT NOT NULL,
    correction_intent VARCHAR(30) NOT NULL,
    correction_source VARCHAR(100) NOT NULL,
    correction_reason_code VARCHAR(100) NOT NULL,
    approval_reference VARCHAR(200) NOT NULL,
    running_correction_total BIGINT NOT NULL DEFAULT 0,
    corrected_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_correction_records_csp_id ON correction_records(csp_id);
CREATE INDEX idx_correction_records_settlement_ref ON correction_records(original_settlement_ref);
```

> **Multiple corrections per settlement:** Multiple corrections per original settlement are allowed and cumulative. `correction_event_id` is the PK — each correction is a distinct record. `running_correction_total` tracks the cumulative correction amount per `original_settlement_ref` (updated atomically on each new correction INSERT). The original settlement record is never mutated.

### 3.4 — Parameter Bindings

> **AGENT RULE:** Every parameter below must be loaded from configuration (application.yml / config service). Never hardcode SPR-governed values. If a parameter has default = TBD, implement as a named constant with a clear name and log a WARN at startup.

| SPR ID | Config name | Type | Default | Source | Used in | Description |
|---|---|---|---|---|---|---|
| P09 | `CO_BASE_PAYOUT_PER_RECHARGE` | Integer (paise) | 30000 | Rate Card v1.0 | Base credit computation | ₹300 per valid recharge. Universal. |
| P10 | `CO_BONUS_EVAL_WINDOW` | String | MONTHLY | Compensation OS §4 | Bonus window close | Calendar month evaluation period. |
| P11 | `CO_BONUS_RATE_GOOD` | Integer (paise) | TBD | Rate Card v1.0 | Bonus computation | Per-recharge bonus — Good tier. |
| P12 | `CO_BONUS_RATE_VERY_GOOD` | Integer (paise) | TBD | Rate Card v1.0 | Bonus computation | Per-recharge bonus — Very Good tier. |
| P13 | `CO_BONUS_RATE_EXCELLENT` | Integer (paise) | TBD | Rate Card v1.0 | Bonus computation | Per-recharge bonus — Excellent tier. |
| P14 | `CO_CARRY_FEE_RATE` | Integer (paise) | TBD | Rate Card v1.0 | Carry fee accrual | Daily carry fee per idle NetBox. |
| P16 | `CO_SBP_BAND_WIDTH` | String | WIDE | Compensation OS §4.1 | Bonus tier thresholds | Stability Band Parameter. Version-controlled. |
| P16b | `CO_CARRY_FEE_IDLE_THRESHOLD` | Integer (days) | 15 | Compensation OS §4 C05 | Carry fee start | Days before carry fee begins. |
| P16c | `CO_RETRIEVAL_WINDOW_CAP` | Integer (days) | TBD | Compensation OS §4 C08 | Carry fee pause cap | Max RETRIEVAL_PENDING pause days. |
| P111 | `CO_RATE_CARD_VERSION` | String | v1.0 | SPR v1.17 | All computations | Active rate card version. |
| RC-01 | `RC_BASE_PAYOUT` | Integer (paise) | 30000 | Rate Card | Base credit | Rate card base payout value. |
| RC-02 | `RC_BONUS_GOOD` | Integer (paise) | TBD | Rate Card | Bonus | Rate card bonus — Good. |
| RC-03 | `RC_BONUS_VERY_GOOD` | Integer (paise) | TBD | Rate Card | Bonus | Rate card bonus — Very Good. |
| RC-04 | `RC_BONUS_EXCELLENT` | Integer (paise) | TBD | Rate Card | Bonus | Rate card bonus — Excellent. |
| RC-05 | `RC_CARRY_FEE` | Integer (paise) | TBD | Rate Card | Carry fee | Rate card carry fee rate. |
| RC-06 | `RC_VERSION` | String | v1.0 | Rate Card | All | Rate card version identifier. |
| RC-07 | `RC_EFFECTIVE_DATE` | ISO-8601 | — | Rate Card | All | Rate card effective date. Forward-effective only. |

---

## §4 — Event Emission Rules

> **All handlers execute under §2D lifecycle. Event emission uses ReplayAwareOutbox.schedule() for all CANONICAL events (FACT/COMMAND). See §2D.3 for producer rules.**

### Event: COMP_ENTITLEMENT_UPDATED

| Field | Value |
|---|---|
| Event name | `COMP_ENTITLEMENT_UPDATED` |
| Event class | FACT |
| Authoritative emitter | CS |
| Entity scope | csp |
| Partition key | csp_id |
| Consumers | projection layer (non-required) |
| Emit mechanism | `ReplayAwareOutbox.schedule()` → outbox_records |

**When emitted:** Whenever CS produces or revises the authoritative earnings outcome for a CSP for a specific earning period. Covers: end of C02 evaluation window (monthly bonus computation), rate card version transition, SLA eligibility state change affecting bonus tier, upside pause or resume via EXIT_TRIGGER_UPSIDE_PAUSE.

**Payload:**

| Field | Type | Required | Description |
|---|---|---|---|
| `eventId` | String (UUID) | Yes | Generated by this service at publication time |
| `aggregateType` | String | Yes | "CSP" |
| `actor` | String | Yes | From MDC — MDC.get("actor") |
| `correlation_id` | String | Yes | From MDC — MDC.get("correlationId") per CEF v2.0 §9. NOT traceId. |
| `causationId` | String | No | eventId of inbound event that caused this |
| `occurredAt` | Instant | Yes | Publication timestamp |
| `csp_id` | UUID | Yes | CSP whose entitlement changed |
| `earning_period_id` | String | Yes | Period identifier (e.g. `2026-02`) |
| `earning_period_start` | ISO-8601 UTC | Yes | Start of earning period |
| `earning_period_end` | ISO-8601 UTC | Yes | End of earning period |
| `base_payout_amount` | Decimal (INR) | Yes | Authoritative earned base payout |
| `bonus_tier` | Enum: NONE / GOOD / VERY_GOOD / EXCELLENT | Yes | Current bonus tier outcome |
| `upside_status` | Enum: ACTIVE / PAUSED / INELIGIBLE / EARNED | Yes | Current upside outcome state |
| `entitlement_status` | Enum: PROVISIONAL / FINAL | Yes | PROVISIONAL = in-period; FINAL = window-close |
| `computed_at` | ISO-8601 UTC | Yes | When CS computed this entitlement |
| `reason_code` | String | No | Machine-readable reason (RESTRICTION_LIFTED, WINDOW_CLOSE, RATE_CARD_UPDATE) |
| `rate_card_version` | String | Yes | Active rate card version at computation |

**Suppression (Visibility OS v1.3):** base_payout_amount formula, rate card logic, tier progression rules SUPPRESSED for R1.

**Replay:** FACT — replay-safe. Latest event per (csp_id, earning_period_id) is authoritative. During replay, ReplayAwareOutbox suppresses outbox_records write (CEF v2.0 §3.3).

---

### Event: COMP_SETTLEMENT_STATUS_UPDATED

| Field | Value |
|---|---|
| Event name | `COMP_SETTLEMENT_STATUS_UPDATED` |
| Event class | FACT |
| Authoritative emitter | CS |
| Entity scope | csp |
| Partition key | csp_id |
| Consumers | projection layer (non-required) |
| Emit mechanism | `ReplayAwareOutbox.schedule()` → outbox_records |

**When emitted:** Whenever settlement state changes for an earning period.

**Payload:**

| Field | Type | Required | Description |
|---|---|---|---|
| `eventId` | String (UUID) | Yes | Generated by this service at publication time |
| `aggregateType` | String | Yes | "CSP" |
| `actor` | String | Yes | From MDC — MDC.get("actor") |
| `correlation_id` | String | Yes | From MDC — MDC.get("correlationId") per CEF v2.0 §9. NOT traceId. |
| `causationId` | String | No | eventId of inbound event that caused this |
| `occurredAt` | Instant | Yes | Publication timestamp |
| `csp_id` | UUID | Yes | CSP whose settlement state changed |
| `earning_period_id` | String | Yes | Links to COMP_ENTITLEMENT_UPDATED |
| `settlement_status` | Enum: PENDING / IN_PROGRESS / SETTLED / FROZEN / FAILED | Yes | Current settlement state |
| `settlement_reference_id` | String | No | Payment obligation reference if available |
| `status_changed_at` | ISO-8601 UTC | Yes | Timestamp of state change |
| `failure_reason_code` | String | No | Present only when settlement_status = FAILED |

**Validation:** failure_reason_code present when settlement_status != FAILED → reject.

**Replay:** FACT — replay-safe. Latest per (csp_id, earning_period_id) is authoritative.

---

### Event: COMP_CONNECTION_CREDIT_ISSUED

| Field | Value |
|---|---|
| Event name | `COMP_CONNECTION_CREDIT_ISSUED` |
| Event class | FACT |
| Authoritative emitter | CS |
| Entity scope | csp |
| Partition key | csp_id |
| Consumers | projection layer (non-required) |
| Emit mechanism | `ReplayAwareOutbox.schedule()` → outbox_records |

**When emitted:** For every credit applied to a CSP earning record (INV-CS-07).

**Payload:**

| Field | Type | Required | Description |
|---|---|---|---|
| `eventId` | String (UUID) | Yes | Generated by this service at publication time |
| `aggregateType` | String | Yes | "CSP" |
| `actor` | String | Yes | From MDC — MDC.get("actor") |
| `correlation_id` | String | Yes | From MDC — MDC.get("correlationId") per CEF v2.0 §9. NOT traceId. |
| `causationId` | String | No | eventId of inbound event that caused this |
| `occurredAt` | Instant | Yes | Publication timestamp |
| `csp_id` | UUID | Yes | CSP receiving the credit |
| `credit_type` | Enum: CONNECTION_ENTITLEMENT / BONUS_CREDIT / PROGRAM_CREDIT / CAPABILITY_RESET_SUPPORT | Yes | Type of credit |
| `amount` | Integer (paise) | Yes | Credit amount. Must be > 0. |
| `connection_id` | UUID | Conditional | Required when credit_type = CONNECTION_ENTITLEMENT |
| `recharge_event_ref` | String | Conditional | Required when credit_type = CONNECTION_ENTITLEMENT |
| `program_ref` | String | Conditional | Required when credit_type = BONUS_CREDIT or PROGRAM_CREDIT |
| `earning_period_id` | String | Yes | Settlement cycle this credit belongs to |
| `credit_sequence` | Integer | Yes | Globally monotonically increasing per csp_id |
| `issued_at` | ISO-8601 UTC | Yes | Timestamp of credit issuance |

**Validation rules:**
- amount <= 0 → reject
- connection_id absent when credit_type = CONNECTION_ENTITLEMENT → reject
- connection_id present when credit_type ≠ CONNECTION_ENTITLEMENT → reject
- program_ref absent when credit_type = BONUS_CREDIT or PROGRAM_CREDIT → reject
- credit_sequence not monotonically increasing per csp_id → reject

**Idempotency:** recharge_event_ref is deduplication key for CONNECTION_ENTITLEMENT credits (INV-CS-08).

**Replay:** FACT — replay-safe. Reconstruct ledger per csp_id ordered by credit_sequence.

---

### Event: COMP_INTERVENTION_SUPPORT_CREATED

| Field | Value |
|---|---|
| Event name | `COMP_INTERVENTION_SUPPORT_CREATED` |
| Event class | FACT |
| Authoritative emitter | CS |
| Entity scope | csp |
| Partition key | csp_id |
| Consumers | PS (req), projection layer (non-required) |
| Emit mechanism | `ReplayAwareOutbox.schedule()` → outbox_records |

**When emitted:** On receiving CI_SUPPORT_DISBURSEMENT_APPROVED from CIS.

**Payload:**

| Field | Type | Required | Description |
|---|---|---|---|
| `eventId` | String (UUID) | Yes | Generated by this service at publication time |
| `aggregateType` | String | Yes | "CSP" |
| `actor` | String | Yes | From MDC — MDC.get("actor") |
| `correlation_id` | String | Yes | From MDC — MDC.get("correlationId") per CEF v2.0 §9. NOT traceId. |
| `causationId` | String | No | eventId of inbound event that caused this |
| `occurredAt` | Instant | Yes | Publication timestamp |
| `intervention_id` | UUID | Yes | CI OS intervention record reference |
| `csp_id` | UUID | Yes | CSP receiving support |
| `amount` | Integer (paise) | Yes | Disbursement amount |
| `type` | String (constant) | Yes | Always "INTERVENTION_SUPPORT" |
| `created_at` | ISO-8601 UTC | Yes | Timestamp |

**Idempotency:** intervention_id is the business dedup key. Duplicate CI_SUPPORT_DISBURSEMENT_APPROVED must not create duplicate disbursement. CEF idempotency: (event_id, partition_key) in processed_events.

---

### Event: SETTLEMENT_LOCKED

| Field | Value |
|---|---|
| Event name | `SETTLEMENT_LOCKED` |
| Event class | FACT |
| Authoritative emitter | CS |
| Entity scope | csp |
| Partition key | csp_id |
| Consumers | PS (req), projection layer (non-required) |
| Emit mechanism | `ReplayAwareOutbox.schedule()` → outbox_records |

**When emitted:** When settlement is finalized for a cycle. After emission, locked_amount is immutable.

**Payload:**

| Field | Type | Required | Description |
|---|---|---|---|
| `eventId` | String (UUID) | Yes | Generated by this service at publication time |
| `aggregateType` | String | Yes | "CSP" |
| `actor` | String | Yes | From MDC — MDC.get("actor") |
| `correlation_id` | String | Yes | From MDC — MDC.get("correlationId") per CEF v2.0 §9. NOT traceId. |
| `causationId` | String | No | eventId of inbound event that caused this |
| `occurredAt` | Instant | Yes | Publication timestamp |
| `csp_id` | UUID | Yes | CSP whose settlement is locked |
| `cycleId` | String | Yes | Canonical cycle identifier: `{cycle_type}:{period_start}:{period_end}` |
| `locked_amount` | Integer (paise) | Yes | Immutable settlement amount |
| `locked_at` | ISO-8601 UTC | Yes | Timestamp of finality |
| `entitlement_breakdown` | Object | Yes | `{ connection_credit, excellence_bonus, intervention_support, carry_fee_debit, net_amount }` |
| `enforcement_posture_at_lock` | String | Yes | Enforcement posture snapshot used |

**Finality rule:** After SETTLEMENT_LOCKED, no event may cause recomputation for this cycleId. Late arrivals applied to next cycle.

**PS dependency:** Payment Service must not execute settlement until SETTLEMENT_LOCKED received.

---

### Event: COMP_POSTURE_CHANGED

| Field | Value |
|---|---|
| Event name | COMP_POSTURE_CHANGED |
| Classification | CANONICAL |
| Replay safety | REPLAY-SAFE |
| Entity scope | csp |
| Partition key | csp_id |
| Trigger | CS receives ENFORCEMENT_POSTURE_UPDATED → evaluates comp posture → if posture changed → emits |
| Consumers | PS (req), projection layer (non-required) |
| Emit mechanism | `ReplayAwareOutbox.schedule()` → outbox_records |

**Payload (from ESR v2.19):**

| Field | Type | Required | Source |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by this service at publication time |
| aggregateType | String | Yes | "CSP" |
| actor | String | Yes | From MDC — MDC.get("actor") |
| `correlation_id` | String | Yes | From MDC — MDC.get("correlationId") per CEF v2.0 §9. NOT traceId. |
| causationId | String | No | eventId of inbound event that caused this |
| occurredAt | Instant | Yes | Publication timestamp |
| csp_id | UUID | Yes | Entity key |
| previous_posture | Enum: FULL / BONUS_SUSPENDED / FINANCIAL_HOLD / PAYOUT_FROZEN | Yes | Posture before change. Per ESR v2.19 COMP_POSTURE_CHANGED contract. |
| new_posture | Enum: FULL / BONUS_SUSPENDED / FINANCIAL_HOLD / PAYOUT_FROZEN | Yes | Posture after change. Precedence: PAYOUT_FROZEN > FINANCIAL_HOLD > BONUS_SUSPENDED > FULL. |
| posture_reason | String | Yes | Machine-readable reason for posture change (e.g. ENFORCEMENT_RESTRICTED, FPV_HOLD, EXIT_FREEZE) |
| effective_at | ISO-8601 UTC | Yes | Timestamp when new posture takes effect |

**Idempotency:** Per (csp_id, new_posture, effective_at). PS dedup key: csp_id + new_posture + effective_at. CEF idempotency: (event_id, partition_key) in processed_events at consumer side.

**Monotonicity:** Posture transitions are ordered. PS must reject out-of-order posture events (effective_at < last processed for this csp_id).

> **Source:** OI-PS-01 resolution. CS owns posture computation. PS owns wallet state. This event is the bridge.

---

### Event: SETTLEMENT_CORRECTION_ISSUED

| Field | Value |
|---|---|
| Event name | `SETTLEMENT_CORRECTION_ISSUED` |
| Event class | CANONICAL |
| Authoritative emitter | CS |
| Entity scope | csp |
| Partition key | csp_id |
| Consumers | PS (req), projection layer (non-required) |
| Emit mechanism | `ReplayAwareOutbox.schedule()` → outbox_records |

**When emitted:** Emitted ONLY in Path B (post-lock) — when an error is discovered AFTER `SETTLEMENT_LOCKED` has already fired and the locked amount is immutable. Never emitted in Path A (pre-lock). See Settlement Finality Rule in §0.

**Payload (per ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| `eventId` | String (UUID) | Yes | Generated by this service at publication time |
| `aggregateType` | String | Yes | "CSP" |
| `actor` | String | Yes | From MDC — MDC.get("actor") |
| `correlation_id` | String | Yes | From MDC — MDC.get("correlationId") per CEF v2.0 §9. NOT traceId. |
| `causationId` | String | No | eventId of inbound event that caused this |
| `occurredAt` | Instant | Yes | Publication timestamp |
| `correction_event_id` | UUID | Yes | Unique identity for this correction. Primary key and idempotency anchor. |
| `csp_id` | UUID | Yes | CSP whose settlement requires correction |
| `original_settlement_ref` | UUID | Yes | Reference to the original settlement record being corrected |
| `correction_amount` | Integer (paise) | Yes | Signed correction amount (positive = additional payout, negative = recovery) |
| `correction_intent` | Enum: PAYABLE / RECOVERY_REQUIRED | Yes | CS economic intent only. PAYABLE = CSP owed money. RECOVERY_REQUIRED = money must be recovered. CS never checks PS wallet state. CS does not guarantee recoverability of RECOVERY_REQUIRED corrections. Recovery feasibility and scheduling are PS responsibilities. |
| `correction_source` | String | Yes | Source system or process that identified the correction need |
| `correction_reason_code` | String | Yes | Machine-readable reason code (e.g. RATE_CARD_VERSION_MISMATCH) |
| `approval_reference` | String | Yes | Reference ID from approving authority. CS does not invent correction authority — approving authority is defined outside CS and referenced only by ID. |
| `corrected_at` | ISO-8601 UTC | Yes | When correction was computed. Metadata only — NOT part of identity or dedup logic. |

**Authority boundary rule:** CS does not invent correction authority. Approving authority is defined outside CS and referenced only by ID.

**Emission guard:** Emission requires `approval_reference` to be non-null. Mismatch detected without approval → log `CORRECTION_PENDING_APPROVAL` + alert ops. No emission until `approval_reference` provided.

**Replay:** CANONICAL — replay-safe. Keyed on `correction_event_id`. During replay, ReplayAwareOutbox suppresses outbox_records write.

**Multiple corrections:** Multiple corrections per `original_settlement_ref` are allowed and cumulative. Each correction has a unique `correction_event_id`. The original settlement is never mutated.

---

## §5 — Event Consumption Rules

> **All handlers execute under §2D lifecycle. This section defines only business logic — guards, state mutations, events emitted. Execution flow (ordering, idempotency, auth, replay, outbox, dispatch) is governed by §2D and CEF v2.0.**

### ~~Consumed event: CL_STATE_CHANGED~~ — REMOVED (CLS-B1)

> **CLS-B1:** CL_STATE_CHANGED reclassified from FACT to INTERNAL in ESR v2.9. No external routing. CS connection tracking logic is fully covered by specific typed events already consumed: CL_CONNECTION_ACTIVATED (stock increment), CL_DEACTIVATION_INITIATED (deactivation flagging), CL_CONNECTION_DEACTIVATED (final decrement), CL_CSP_CHANGED (reassignment). Endpoint POST /compensation/connection-state-changed is retired.

### Consumed event: CL_CONNECTION_ACTIVATED

| Field | Value |
|---|---|
| Published by | CLS (connection-svc) |
| HTTP endpoint | POST /compensation/connection-activated |
| State derivation | TRUTH-DERIVED (stock count recomputed from current connection set; arrival order does not matter) |
| Authorization | ServiceAuthorizationFilter verifies caller via Permit.io PDP (mTLS identity). X-Source-Service = logging/MDC metadata only, NOT authorization. |
| Semantic validation | connection_id must be non-null UUID. csp_id must exist in csp_compensation_states. zone_id must be non-null. activated_at must be valid ISO-8601 timestamp and not in the future. activationSource must be INITIAL or RESUME if present. |
| Action on receipt | (1) Increment active connection count for CSP. (2) First month rule: if this is CSP's first activation (no prior INITIAL activation recorded), bonus eligibility begins after first full C02 window. (3) Record connection_id → csp_id mapping in connection tracking store. |
| Guard condition | csp_id exists in csp_compensation_states. Connection must not already be in ACTIVE state for this CSP. Comp state must not be SETTLED (INV-COMP-09). |
| Guard failure behavior | If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. If connection already ACTIVE for this CSP -> return 200 (idempotent, no-op). If comp state is SETTLED -> return 200 + LOG_EVENT_AFTER_SETTLEMENT_DISCARDED. |
| Idempotency check | `(event_id, partition_key)` where partition_key = csp_id (consumer-side re-keyed from connection_id). Duplicate → return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in CLS retries per configured policy (exponential backoff). CS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("CL_CONNECTION_ACTIVATED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("connection-svc") | Yes |
| entity_scope | String ("connection") | Yes |
| entity_id | UUID (connection_id) | Yes |
| partition_key | String (connection_id) | Yes |
| connection_id | UUID | Yes |
| csp_id | UUID | Yes |
| zone_id | UUID | Yes |
| activated_at | ISO-8601 UTC | Yes |
| activationSource | String (INITIAL / RESUME) | No |

> **activationSource semantics:** INITIAL = first install. RESUME = recharge resume. CS increments activeConnectionCount regardless of activationSource. Bonus eligibility first-month rule only applies to first-ever INITIAL activation.

### Consumed event: CL_DEACTIVATION_INITIATED

| Field | Value |
|---|---|
| Published by | CLS (connection-svc) |
| HTTP endpoint | POST /compensation/deactivation-initiated |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller via Permit.io PDP (mTLS identity). X-Source-Service = logging/MDC metadata only, NOT authorization. |
| Semantic validation | connection_id must be non-null UUID. csp_id must exist in csp_compensation_states. reason must be non-null and non-empty. initiated_at must be valid ISO-8601 timestamp. |
| Action on receipt | (1) Flag connection as deactivating in connection tracking store. (2) Adjust stock count for pro-rata if needed — connection still counted as active for the partial period. |
| Guard condition | csp_id exists in csp_compensation_states. connection_id must be in ACTIVE state for this CSP. Comp state must not be SETTLED (INV-COMP-09). |
| Guard failure behavior | If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. If connection not ACTIVE -> return 200 (idempotent, no-op). If comp state is SETTLED -> return 200 + LOG_EVENT_AFTER_SETTLEMENT_DISCARDED. |
| Idempotency check | `(event_id, partition_key)` where partition_key = csp_id (consumer-side re-keyed from connection_id). Duplicate → return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in CLS retries per configured policy. CS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("CL_DEACTIVATION_INITIATED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("connection-svc") | Yes |
| entity_scope | String ("connection") | Yes |
| entity_id | UUID (connection_id) | Yes |
| partition_key | String (connection_id) | Yes |
| connection_id | UUID | Yes |
| csp_id | UUID | Yes |
| reason | String | Yes |
| initiated_at | ISO-8601 UTC | Yes |

### Consumed event: CL_CONNECTION_DEACTIVATED

| Field | Value |
|---|---|
| Published by | CLS (connection-svc) |
| HTTP endpoint | POST /compensation/connection-deactivated |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller via Permit.io PDP (mTLS identity). X-Source-Service = logging/MDC metadata only, NOT authorization. |
| Semantic validation | connection_id must be non-null UUID. csp_id must exist in csp_compensation_states. deactivated_at must be valid ISO-8601 timestamp. |
| Action on receipt | (1) Decrement active connection count for CSP. (2) Mark connection as DEACTIVATED in connection tracking store. (3) Connection no longer generates entitlement from this point forward. |
| Guard condition | csp_id exists in csp_compensation_states. connection_id must be in ACTIVE or DEACTIVATING state for this CSP. Comp state must not be SETTLED (INV-COMP-09). |
| Guard failure behavior | If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. If connection already DEACTIVATED -> return 200 (idempotent, no-op). If comp state is SETTLED -> return 200 + LOG_EVENT_AFTER_SETTLEMENT_DISCARDED. |
| Idempotency check | `(event_id, partition_key)` where partition_key = csp_id (consumer-side re-keyed from connection_id). Duplicate → return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in CLS retries per configured policy. CS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("CL_CONNECTION_DEACTIVATED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("connection-svc") | Yes |
| entity_scope | String ("connection") | Yes |
| entity_id | UUID (connection_id) | Yes |
| partition_key | String (connection_id) | Yes |
| connection_id | UUID | Yes |
| csp_id | UUID | Yes |
| deactivated_at | ISO-8601 UTC | Yes |

### Consumed event: CL_CSP_CHANGED

| Field | Value |
|---|---|
| Published by | CLS (connection-svc) |
| HTTP endpoint | POST /compensation/csp-changed |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller via Permit.io PDP (mTLS identity). X-Source-Service = logging/MDC metadata only, NOT authorization. |
| Semantic validation | connection_id must be non-null UUID. previous_csp_id must exist in csp_compensation_states. new_csp_id must exist in csp_compensation_states. previous_csp_id must not equal new_csp_id. changed_at must be valid ISO-8601 timestamp. |
| Action on receipt | (1) Decrement active connection count for previous_csp_id. (2) Increment active connection count for new_csp_id. (3) Update connection_id → csp_id mapping to new_csp_id. (4) Future recharges on this connection credit new CSP. |
| Guard condition | Both previous_csp_id and new_csp_id must exist in csp_compensation_states. connection_id must be currently mapped to previous_csp_id. |
| Guard failure behavior | If previous_csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. If new_csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. If connection not mapped to previous_csp_id -> return 422 + LOG_CSP_CHANGED_STALE_MAPPING. |
| Idempotency check | `(event_id, partition_key)` where partition_key = csp_id (consumer-side re-keyed from connection_id). Duplicate → return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in CLS retries per configured policy. CS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("CL_CSP_CHANGED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("connection-svc") | Yes |
| entity_scope | String ("connection") | Yes |
| entity_id | UUID (connection_id) | Yes |
| partition_key | String (connection_id) | Yes |
| connection_id | UUID | Yes |
| previous_csp_id | UUID | Yes |
| new_csp_id | UUID | Yes |
| changed_at | ISO-8601 UTC | Yes |

### Consumed event: EVALUATION_CYCLE_CLOSED

| Field | Value |
|---|---|
| Published by | QS (quality-svc) |
| HTTP endpoint | POST /compensation/evaluation-cycle-closed |
| State derivation | SEQUENCE-DEPENDENT (cycle must not be duplicate; cycleId must not already be processed for this CSP) |
| Authorization | ServiceAuthorizationFilter verifies caller via Permit.io PDP (mTLS identity). X-Source-Service = logging/MDC metadata only, NOT authorization. |
| Semantic validation | csp_id must exist in csp_compensation_states. cycleId must be non-null and non-empty. domain_results must be non-null and contain at minimum SERVICE_STABILITY and INSTALLATION_INTEGRITY domains. overall_quality_state must be non-null (COMPLIANT / NON_COMPLIANT). pull_ratio must be >= 0. closed_at must be valid ISO-8601 timestamp. |
| Action on receipt | **Core bonus computation trigger.** At window close: (1) Derive ss_domain_state from domain_results where domain = SERVICE_STABILITY -> extract state. (2) Check INV-COMP-04: overall_quality_state = COMPLIANT AND ss_domain_state (derived) = COMPLIANT -> eligible. (3) Check posture: if BONUS_SUSPENDED or higher -> no bonus regardless. (4) Derive iq_score from domain_results where domain = INSTALLATION_INTEGRITY -> extract score. Determine tier from iq_score (Good/VG/EXC via SBP thresholds). (5) Compute bonus = recharge_count_in_window x tier_rate. (6) Emit COMP_CONNECTION_CREDIT_ISSUED(BONUS_CREDIT) via ReplayAwareOutbox.schedule(). (7) Emit COMP_ENTITLEMENT_UPDATED(FINAL) via ReplayAwareOutbox.schedule(). |
| Guard condition | csp_id exists in csp_compensation_states. cycleId must not already be processed for this CSP (no duplicate cycle). Comp state must not be SETTLED. |
| Guard failure behavior | If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. If cycleId already processed for this CSP -> return 200 (idempotent, no-op). If comp state is SETTLED -> return 200 + LOG_EVENT_AFTER_SETTLEMENT_DISCARDED. |
| Idempotency check | `(event_id, partition_key)` where partition_key = csp_id. Duplicate → return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in QS retries per configured policy. CS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("EVALUATION_CYCLE_CLOSED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("quality-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| csp_id | UUID | Yes |
| cycleId | String | Yes |
| domain_results | Object (map of domain -> result) | Yes |
| overall_quality_state | String (COMPLIANT / NON_COMPLIANT) | Yes |
| pull_ratio | Decimal | Yes |
| closed_at | ISO-8601 UTC | Yes |

### Consumed event: ENFORCEMENT_POSTURE_UPDATED

| Field | Value |
|---|---|
| Published by | ES (enforcement-svc) |
| HTTP endpoint | POST /compensation/enforcement-posture-updated |
| State derivation | TRUTH-DERIVED (posture is authoritative — ES is the source of truth for enforcement posture; CS adopts it directly) |
| Authorization | ServiceAuthorizationFilter verifies caller via Permit.io PDP (mTLS identity). X-Source-Service = logging/MDC metadata only, NOT authorization. |
| Semantic validation | csp_id must exist in csp_compensation_states. posture_state must be non-null and one of (ACTIVE, RESTRICTED, FPV_FLAGGED, SUSPENDED). dominant_track must be non-null. reason_code must be non-null. posture_changed_at must be valid ISO-8601 timestamp. If prior_posture_state is present, it must be a valid posture value. |
| Action on receipt | **Primary posture state driver.** (1) Check INV-COMP-13: require ES_HEALTHY_CYCLE_CONFIRMED for current cycle. If absent -> flag POSTURE_UNVERIFIED, skip posture change. (2) Map posture_state to comp state per transition table (ACTIVE->FULL, RESTRICTED->BONUS_SUSPENDED, FPV_FLAGGED->FINANCIAL_HOLD, SUSPENDED->PAYOUT_FROZEN). (3) Apply precedence (INV-COMP-06). (4) For FPV: compute hold from recovery_source + estimated_amount. (5) Use prior_posture_state for audit diff if present. (6) Emit COMP_ENTITLEMENT_UPDATED via ReplayAwareOutbox.schedule() if material change. (7) Emit COMP_POSTURE_CHANGED via ReplayAwareOutbox.schedule() if posture changed. |
| Guard condition | csp_id exists in csp_compensation_states. Comp state must not be SETTLED. |
| Guard failure behavior | If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. If comp state is SETTLED -> return 200 + LOG_EVENT_AFTER_SETTLEMENT_DISCARDED. |
| Idempotency check | `(event_id, partition_key)` where partition_key = csp_id. Duplicate → return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in ES retries per configured policy. CS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("ENFORCEMENT_POSTURE_UPDATED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("enforcement-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| csp_id | UUID | Yes |
| posture_state | String (ACTIVE / RESTRICTED / FPV_FLAGGED / SUSPENDED) | Yes |
| dominant_track | String | Yes |
| reason_code | String | Yes |
| posture_changed_at | ISO-8601 UTC | Yes |
| prior_posture_state | String | No |

### Consumed event: ES_HEALTHY_CYCLE_CONFIRMED

| Field | Value |
|---|---|
| Published by | ES (enforcement-svc) |
| HTTP endpoint | POST /compensation/es-healthy-cycle-confirmed |
| State derivation | SEQUENCE-DEPENDENT |
| Authorization | ServiceAuthorizationFilter verifies caller via Permit.io PDP (mTLS identity). X-Source-Service = logging/MDC metadata only, NOT authorization. |
| Semantic validation | cycle_id must be non-null and non-empty. confirmed_at must be valid ISO-8601 timestamp. |
| Action on receipt | (1) Set es_health_confirmed = true for the specified cycle_id. (2) If POSTURE_UNVERIFIED was flagged for this cycle (deferred posture changes pending from ENFORCEMENT_POSTURE_UPDATED), now apply all deferred posture changes in order received. |
| Guard condition | cycle_id must not already be confirmed (no duplicate confirmation). |
| Guard failure behavior | If cycle_id already confirmed -> return 200 (idempotent, no-op). |
| Idempotency check | `(event_id, partition_key)` where partition_key = csp_id (consumer-side re-keyed from cycle_id). Duplicate → return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in ES retries per configured policy. CS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("ES_HEALTHY_CYCLE_CONFIRMED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("enforcement-svc") | Yes |
| entity_scope | String ("system") | Yes |
| entity_id | String (cycle_id) | Yes |
| partition_key | String (cycle_id) | Yes |
| cycle_id | String | Yes |
| confirmed_at | ISO-8601 UTC | Yes |

### Consumed event: CI_SUPPORT_DISBURSEMENT_APPROVED

| Field | Value |
|---|---|
| Published by | CIS (intervention-svc) |
| HTTP endpoint | POST /compensation/ci-support-disbursement-approved |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller via Permit.io PDP (mTLS identity). X-Source-Service = logging/MDC metadata only, NOT authorization. |
| Semantic validation | intervention_id must be non-null UUID. csp_id must exist in csp_compensation_states. amount must be > 0 (integer, paise). support_type must equal "INTERVENTION_SUPPORT". amount must be <= intervention support cap. |
| Action on receipt | (1) Validate support_type = INTERVENTION_SUPPORT. (2) Validate amount <= cap. (3) Create disbursement record in entitlement ledger. (4) Emit COMP_INTERVENTION_SUPPORT_CREATED via ReplayAwareOutbox.schedule() with intervention_id, csp_id, amount, type. |
| Guard condition | csp_id exists in csp_compensation_states. Comp state must not be SETTLED. intervention_id must not already be disbursed (no duplicate disbursement). |
| Guard failure behavior | If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. If comp state is SETTLED -> return 200 + LOG_EVENT_AFTER_SETTLEMENT_DISCARDED. If intervention_id already disbursed -> return 200 (idempotent, no-op). |
| Idempotency check | `(event_id, partition_key)` where partition_key = csp_id. Duplicate → return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in CIS retries per configured policy. CS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("CI_SUPPORT_DISBURSEMENT_APPROVED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("intervention-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| intervention_id | UUID | Yes |
| csp_id | UUID | Yes |
| amount | Integer (paise) | Yes |
| support_type | String ("INTERVENTION_SUPPORT") | Yes |

### Consumed event: CUSTODY_CARRY_FEE_ACCRUED

| Field | Value |
|---|---|
| Published by | ACS (custody-svc) |
| HTTP endpoint | POST /compensation/custody-carry-fee-accrued |
| State derivation | TRUTH-DERIVED (accrued_amount is authoritative from ACS — producer owns semantic truth; CS consumes as-is) |
| Authorization | ServiceAuthorizationFilter verifies caller via Permit.io PDP (mTLS identity). X-Source-Service = logging/MDC metadata only, NOT authorization. |
| Semantic validation | csp_id must exist in csp_compensation_states. asset_id must be non-null UUID. idle_days must be > 0. accrued_amount must be > 0 (integer, paise). accrued_amount must be < reasonable max (10x RC-03 x max idle devices as ceiling — schema/range sanity only, no recomputation). accrued_at must be valid ISO-8601 timestamp. |
| Action on receipt | (1) CS consumes accrued_amount as-is from ACS. No recomputation against rate card. ACS is the producer and owns carry-fee computation truth. (2) Record carry fee debit in entitlement ledger. (3) Apply RETRIEVAL_PENDING cap (P16c). (4) Debit against CSP entitlement for earning period. |
| Guard condition | csp_id exists in csp_compensation_states. Comp state must not be SETTLED. |
| Guard failure behavior | If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. If comp state is SETTLED -> return 200 + LOG_EVENT_AFTER_SETTLEMENT_DISCARDED. |
| Idempotency check | `(event_id, partition_key)` where partition_key = csp_id. Duplicate → return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in ACS retries per configured policy. CS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("CUSTODY_CARRY_FEE_ACCRUED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("custody-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| csp_id | UUID | Yes |
| asset_id | UUID | Yes |
| idle_days | Integer | Yes |
| accrued_amount | Integer (paise) | Yes |
| accrued_at | ISO-8601 UTC | Yes |

### Consumed event: EXIT_TRIGGER_UPSIDE_PAUSE

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /compensation/exit-trigger-upside-pause |
| State derivation | SEQUENCE-DEPENDENT |
| Authorization | ServiceAuthorizationFilter verifies caller via Permit.io PDP (mTLS identity). X-Source-Service = logging/MDC metadata only, NOT authorization. |
| Semantic validation | csp_id must exist in csp_compensation_states. trigger_reason must be non-null and one of (R2_DETECTION, S3_ENTRY). exit_state must be non-null and a valid exit stage enum (S0-S6). trigger_reference_id must be non-null UUID. triggered_at must be valid ISO-8601 timestamp. |
| Action on receipt | (1) Set upside_status = PAUSED on the current entitlement record for this CSP. (2) Bonus computation paused from this point forward — no new bonus credits accrue. (3) Base payout continues unconditionally (INV-COMP-01). (4) Record trigger_reason and trigger_reference_id for audit trail. (5) Emit COMP_ENTITLEMENT_UPDATED with upside_status = PAUSED via ReplayAwareOutbox.schedule(). |
| Guard condition | csp_id exists in csp_compensation_states. Comp state must not be SETTLED. upside_status must not already be PAUSED for this trigger_reference_id. |
| Guard failure behavior | If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. If comp state is SETTLED -> return 200 + LOG_EVENT_AFTER_SETTLEMENT_DISCARDED. If upside already PAUSED for this trigger_reference_id -> return 200 (idempotent, no-op). |
| Idempotency check | `(event_id, partition_key)` where partition_key = csp_id. Duplicate → return 200 + LOG_DUPLICATE_EVENT_DISCARDED. COMMAND class: per CEF v2.0 §3.3, during replay → REPLAY_SKIPPED in processed_events. |
| Retry behavior | namastack-outbox in XS retries per configured policy. CS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("EXIT_TRIGGER_UPSIDE_PAUSE") | Yes |
| event_version | Integer | Yes |
| event_class | String ("COMMAND") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("exit-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| csp_id | UUID | Yes |
| trigger_reason | Enum (R2_DETECTION / S3_ENTRY) | Yes |
| exit_state | Enum (S0-S6) | Yes |
| trigger_reference_id | UUID | Yes |
| triggered_at | ISO-8601 UTC | Yes |

### Consumed event: EXIT_TRIGGER_SETTLEMENT

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /compensation/exit-trigger-settlement |
| State derivation | SEQUENCE-DEPENDENT |
| Authorization | ServiceAuthorizationFilter verifies caller via Permit.io PDP (mTLS identity). X-Source-Service = logging/MDC metadata only, NOT authorization. |
| Semantic validation | csp_id must exist in csp_compensation_states. exit_state must equal S5. settlement_type must be non-null and one of (TRANCHE_1, TRANCHE_2). trigger_reference_id must be non-null UUID. triggered_at must be valid ISO-8601 timestamp. |
| Action on receipt | **Terminal trigger. Handler = COMMAND.** CS computes settlement immediately on receipt and emits SETTLEMENT_LOCKED via ReplayAwareOutbox.schedule(). This is not a signal to defer — it is a command to execute now. Compute exit settlement snapshot: earned unpaid base + bonus (pro-rata), carry fee netting, FPV hold resolution. Close ledger. Set state = SETTLED (T10). Emit SETTLEMENT_LOCKED. |
| Guard condition | csp_id exists in csp_compensation_states. Comp state must not be SETTLED. exit_id must not already have a locked settlement (no duplicate settlement lock). |
| Guard failure behavior | If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. If comp state is SETTLED -> return 200 (idempotent — settlement already locked). If exit_id already has a locked settlement -> return 200 + LOG_SETTLEMENT_ALREADY_LOCKED. |
| Idempotency check | `(event_id, partition_key)` where partition_key = csp_id. Duplicate → return 200 + LOG_SETTLEMENT_ALREADY_LOCKED. COMMAND class: per CEF v2.0 §3.3, during replay → REPLAY_SKIPPED in processed_events. Business guard: exit_id (from trigger_reference_id) as additional dedup — if SETTLEMENT_LOCKED already exists for this csp_id + trigger_reference_id, discard. |
| Retry behavior | namastack-outbox in XS retries per configured policy. CS must be idempotent. |

**Path A — Pre-Settlement Validation (before SETTLEMENT_LOCKED fires):**

Before computing final settlement, validate rate card version matches current locked version. On mismatch:
1. **Reject** the computation — return 422. Do NOT emit `SETTLEMENT_LOCKED`.
2. Log `LOG_CS_RATE_CARD_MISMATCH` with details (expected version, actual version, csp_id, exit_id).
3. Re-derive settlement from the current rate card version.
4. `SETTLEMENT_LOCKED` fires ONLY after a clean computation passes validation.
5. **No `SETTLEMENT_CORRECTION_ISSUED` in Path A** — there is nothing to correct because no settlement was ever locked.

> **Path B (post-lock correction)** applies when an error is discovered AFTER `SETTLEMENT_LOCKED` has already fired. The locked amount is immutable and already consumed by PS. In Path B, CS emits `SETTLEMENT_CORRECTION_ISSUED` as an adjustment alongside the closed settlement. See §4 SETTLEMENT_CORRECTION_ISSUED for Path B emission rules.

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("EXIT_TRIGGER_SETTLEMENT") | Yes |
| event_version | Integer | Yes |
| event_class | String ("COMMAND") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("exit-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| csp_id | UUID | Yes |
| exit_state | Enum (S5) | Yes |
| settlement_type | Enum (TRANCHE_1 / TRANCHE_2) | Yes |
| trigger_reference_id | UUID | Yes |
| triggered_at | ISO-8601 UTC | Yes |

### Consumed event: EXIT_INITIATED

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /compensation/exit-initiated |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller via Permit.io PDP (mTLS identity). X-Source-Service = logging/MDC metadata only, NOT authorization. |
| Semantic validation | csp_id must exist in csp_compensation_states. exit_type must be non-null and one of (VOLUNTARY, B1, B2). exit_reason_code must be non-null and non-empty. trigger_source must be non-null. initiated_at must be valid ISO-8601 timestamp. |
| Action on receipt | (1) Record exit initiation for this CSP. (2) Freeze entitlement snapshot. (3) No immediate posture change. (4) Base payout continues unconditionally (INV-COMP-01). |
| Guard condition | csp_id exists in csp_compensation_states. Comp state must not be SETTLED. |
| Guard failure behavior | If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. If comp state is SETTLED -> return 200 + LOG_EVENT_AFTER_SETTLEMENT_DISCARDED. |
| Idempotency check | `(event_id, partition_key)` where partition_key = csp_id. Duplicate → return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in XS retries per configured policy. CS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("EXIT_INITIATED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("exit-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| csp_id | UUID | Yes |
| exit_type | Enum (VOLUNTARY / B1 / B2) | Yes |
| exit_reason_code | String | Yes |
| trigger_source | String | Yes |
| initiated_at | ISO-8601 UTC | Yes |

### Consumed event: EXIT_STAGE_CHANGED

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /compensation/exit-stage-changed |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller via Permit.io PDP (mTLS identity). X-Source-Service = logging/MDC metadata only, NOT authorization. |
| Semantic validation | csp_id must exist in csp_compensation_states. previous_stage and new_stage must be valid exit stage enums (S0-S6). new_stage must be > previous_stage. stage_reason must be non-null. transitioned_at must be valid ISO-8601 timestamp. |
| Action on receipt | (1) Record exit stage progression. (2) Track exit progress for entitlement preparation. (3) No direct compensation state transition. |
| Guard condition | csp_id exists in csp_compensation_states. Comp state must not be SETTLED. |
| Guard failure behavior | If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. If comp state is SETTLED -> return 200 + LOG_EVENT_AFTER_SETTLEMENT_DISCARDED. |
| Idempotency check | `(event_id, partition_key)` where partition_key = csp_id. Duplicate → return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in XS retries per configured policy. CS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("EXIT_STAGE_CHANGED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("exit-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| csp_id | UUID | Yes |
| previous_stage | Enum (S0-S6) | Yes |
| new_stage | Enum (S0-S6) | Yes |
| stage_reason | String | Yes |
| transitioned_at | ISO-8601 UTC | Yes |

### Consumed event: EXIT_COMPLETED

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /compensation/exit-completed |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller via Permit.io PDP (mTLS identity). X-Source-Service = logging/MDC metadata only, NOT authorization. |
| Semantic validation | csp_id must exist in csp_compensation_states. exit_type must be non-null and one of (VOLUNTARY, B1, B2). exit_reason_code must be non-null. risk_state_at_exit must be non-null. integrity_flag must be non-null boolean. fpv_types must be non-null array. exit_financial_status must be non-null and one of (CLEAN, RESIDUAL_DUE, WRITTEN_OFF). completed_at must be valid ISO-8601 timestamp. |
| Action on receipt | (1) If comp state is NOT SETTLED: trigger settlement now — compute exit settlement snapshot, close ledger, set state = SETTLED (T10), emit SETTLEMENT_LOCKED via ReplayAwareOutbox.schedule(). (2) If comp state is already SETTLED: no-op — record completion metadata only. (3) Record exit completion metadata. (4) Final ledger close (INV-COMP-09). |
| Guard condition | csp_id exists in csp_compensation_states. |
| Guard failure behavior | If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. If comp state is already SETTLED -> return 200 (idempotent — record completion metadata only). |
| Idempotency check | `(event_id, partition_key)` where partition_key = csp_id. Duplicate → return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in XS retries per configured policy. CS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("EXIT_COMPLETED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("exit-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| csp_id | UUID | Yes |
| exit_type | Enum (VOLUNTARY / B1 / B2) | Yes |
| exit_reason_code | String | Yes |
| risk_state_at_exit | String | Yes |
| integrity_flag | Boolean | Yes |
| fpv_types | Array[String] | Yes |
| exit_financial_status | Enum (CLEAN / RESIDUAL_DUE / WRITTEN_OFF) | Yes |
| exclusion_flags | Array[String] | Conditional |
| completed_at | ISO-8601 UTC | Yes |

### Consumed event: CI_TERMINATED_BY_EXIT

| Field | Value |
|---|---|
| Published by | CIS (intervention-svc) |
| HTTP endpoint | POST /compensation/ci-terminated-by-exit |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller via Permit.io PDP (mTLS identity). X-Source-Service = logging/MDC metadata only, NOT authorization. |
| Semantic validation | csp_id must exist in csp_compensation_states. intervention_id must be non-null UUID. exit_type must be non-null and equal VOLUNTARY. support_disbursed_total must be >= 0. taper_lifted must be non-null boolean. terminated_at must be valid ISO-8601 timestamp. |
| Action on receipt | (1) Close any active intervention support tracking for this CSP. (2) Record final support_disbursed_total for reconciliation. (3) No clawback on disbursed support — exit supersedes CI per P10. (4) If entitlement posture includes CI-related adjustments, evaluate whether posture should revert. (5) Taper_lifted = true always — routing taper is lifted by exit, CS records this for audit. |
| Guard condition | csp_id exists in csp_compensation_states. Comp state must not be SETTLED. |
| Guard failure behavior | If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. If comp state is SETTLED -> return 200 + LOG_EVENT_AFTER_SETTLEMENT_DISCARDED. |
| Idempotency check | `(event_id, partition_key)` where partition_key = csp_id. Duplicate → return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in CIS retries per configured policy. CS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("CI_TERMINATED_BY_EXIT") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("intervention-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| intervention_id | UUID | Yes |
| csp_id | UUID | Yes |
| exit_type | Enum (VOLUNTARY) | Yes |
| support_disbursed_total | Integer (paise) | Yes |
| taper_lifted | Boolean | Yes |
| terminated_at | ISO-8601 UTC | Yes |

### Consumed event: SETTLEMENT_EXECUTION_COMPLETE

| Field | Value |
|---|---|
| Published by | PS (payment-svc) |
| HTTP endpoint | POST /compensation/settlement-execution-complete |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller via Permit.io PDP (mTLS identity). X-Source-Service = logging/MDC metadata only, NOT authorization. |
| Semantic validation | cspId must exist in csp_compensation_states. settlementId must be non-null UUID. exitFinancialStatus must be non-null and one of (CLEAN, RESIDUAL_DUE, WRITTEN_OFF). settledAmount must be >= 0. residualAmount must be >= 0. completedAt must be valid ISO-8601 timestamp. |
| Action on receipt | (1) Record settlement execution outcome. (2) Close settlement cycle tracking for this CSP. (3) Transition to SETTLED if not already terminal (T10). |
| Guard condition | cspId exists in csp_compensation_states. |
| Guard failure behavior | If cspId not found -> return 404 + LOG_CSP_NOT_FOUND. If comp state is already SETTLED -> return 200 (idempotent — record completion metadata only). |
| Idempotency check | `(event_id, partition_key)` where partition_key = csp_id. Duplicate → return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in PS retries per configured policy. CS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("SETTLEMENT_EXECUTION_COMPLETE") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("payment-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| cspId | UUID | Yes |
| settlementId | UUID | Yes |
| exitFinancialStatus | Enum (CLEAN / RESIDUAL_DUE / WRITTEN_OFF) | Yes |
| settledAmount | Integer (paise) | Yes |
| residualAmount | Integer (paise) | Yes |
| completedAt | ISO-8601 UTC | Yes |

---

## §6 — Command Interface

> **AGENT RULE:** CS has no external command endpoints. All inputs are inbound events. No admin override for entitlement. No manual deduction endpoint.

| Command | Available? | Notes |
|---|---|---|
| Manual credit | NO | All credits via events only (INV-COMP-03). |
| Manual deduction | NO | Forbidden (INV-COMP-03). |
| Force settlement | NO | Settlement only via EXIT_TRIGGER_SETTLEMENT or EXIT_COMPLETED. |
| Rate card update | CONFIG ONLY | Via application config / config service. Forward-effective. Requires version increment. |

**Query interface (read-only):**

| Endpoint | Purpose | Consumer |
|---|---|---|
| GET /compensation/csp/{cspId}/entitlement | Current entitlement summary | Projection layer, CIS (compliant_bonus_ceiling read) |
| GET /compensation/csp/{cspId}/credits | Credit ledger for earning period | Projection layer |

---

## §6B — Read Interface

> **AGENT RULE:** Read endpoints are query-only. They must NEVER mutate state, publish events, or trigger side effects. They read from the service's own PostgreSQL — no cross-service reads.

| Endpoint | HTTP method + path | Caller | Response payload | Notes |
|---|---|---|---|---|
| CSP Entitlement | GET /compensation/csp/{csp_id}/entitlement | CSP App, Ops (API Gateway, JWT/OAuth) | posture (EARNING / SUSPENDED / EXIT), bonus_tier (current tier label), bonus_ceiling, active_triggers (array: trigger_type, trigger_event, triggered_at), earning_period_start, earning_period_end. | Current compensation posture and bonus state for a CSP. |
| CSP Earnings | GET /compensation/csp/{csp_id}/earnings?cycle={cycle_id} | CSP App, Ops (API Gateway, JWT/OAuth) | Array of credit entries: credit_id, credit_type (RECHARGE / INTERVENTION / BONUS), amount, event_ref, credited_at, cycle_id. Paginated (page + size, default size 20). cycle filter required. | Per-cycle earnings breakdown. |
| CSP Settlement Status | GET /compensation/csp/{csp_id}/settlement-status | Ops (API Gateway, JWT/OAuth) | settlement_id, cycle_id, locked_amount, settlement_state (LOCKED / EXECUTED / PENDING), locked_at, executed_at, entitlement_breakdown. | Current settlement state. Ops-only. |

**Standard response envelope (all endpoints):**
```json
{
  "data": { ... },
  "metadata": {
    "data_freshness": "LIVE",
    "last_updated_at": "ISO-8601",
    "service": "compensation-svc",
    "version": "v1"
  }
}
```

**Authorization:** All read endpoints require valid JWT/OAuth token from API Gateway.

**Entity ownership (MANDATORY — per endpoint):**

| Endpoint | Auth | Ownership rule |
|---|---|---|
| GET /compensation/csp/{csp_id}/entitlement | JWT entity ownership: CSP reads own csp_id only. Ops/Admin reads any entity. 403 ENTITY_OWNERSHIP_VIOLATION. | CSP reads own csp_id only. Ops/Admin reads any. 403 if JWT csp_id claim ≠ path csp_id AND role ≠ OPS/ADMIN. |
| GET /compensation/csp/{csp_id}/earnings?cycle={cycle_id} | JWT entity ownership: CSP reads own csp_id only. Ops/Admin reads any entity. 403 ENTITY_OWNERSHIP_VIOLATION. | CSP reads own csp_id only. Ops/Admin reads any. 403 if JWT csp_id claim ≠ path csp_id AND role ≠ OPS/ADMIN. |
| GET /compensation/csp/{csp_id}/settlement-status | JWT entity ownership: Ops/Admin only. 403 if role ≠ OPS/ADMIN. | Ops-only endpoint. CSP does not have direct access. |

> **AGENT RULE:** Entity ownership is a system-wide invariant. Even if this table were missing, the agent must enforce ownership per CLAUDE.md v2.0 read endpoint rules. This table makes it explicit so the agent cannot miss it.

**Suppression rules:**
- CSP App: active_triggers detail (trigger_event internals) suppressed. CSP sees posture and tier, not raw trigger mechanics. Settlement internals (locked_amount, execution timestamps) suppressed.
- Ops: full visibility.
- Gateway applies suppression per actor role. Service returns all fields it owns.

**Freshness:** `last_updated_at` = max(last event timestamp for this entity). Default staleness threshold: 60s.

**Error handling:**
- csp_id not found → 404 + LOG_CSP_NOT_FOUND.
- Invalid cycle_id or pagination params → 400 + LOG_INVALID_PAGINATION.

---

## §7 — Idempotency Rules

| Key | Scope | Table | Behavior on duplicate |
|---|---|---|---|
| (event_id, partition_key) where partition_key = csp_id | All inbound events | processed_events | Return 200, log, discard. No state change. |
| recharge_event_ref | CONNECTION_ENTITLEMENT credits | credits (unique index) | Reject duplicate credit. Log DUPLICATE_CREDIT_DISCARDED. |
| intervention_id | INTERVENTION_SUPPORT credits | credits | Reject duplicate disbursement. |
| (event_id, partition_key) + business guard on exit_id | EXIT_TRIGGER_SETTLEMENT | processed_events + settlement_records | CEF idempotency via (event_id, partition_key). Business guard: exit_id (from trigger_reference_id). Replay = no-op with LOG_SETTLEMENT_ALREADY_LOCKED. |
| (csp_id, cycle_id) | SETTLEMENT_LOCKED | settlement_records (unique index) | Reject duplicate settlement lock. |
| (event_id, partition_key) + business guard on correction_event_id | SETTLEMENT_CORRECTION_ISSUED | processed_events + correction_records (PK) | CEF idempotency via (event_id, partition_key). Business guard: correction_event_id as PK. Return 200 + LOG_DUPLICATE_CORRECTION_DISCARDED. No state change. |

---

## §8 — Failure Handling

| Failure | Detection | Response | Log Code | Recovery |
|---|---|---|---|---|
| Inbound event payload invalid | Semantic validation per §5 | Return 400. Do not process. | LOG_CS_PAYLOAD_INVALID | Sender retries with valid payload. |
| DB write failure | JPA exception | Transaction rolls back. No event emitted (outbox_records rolled back too). Return 500. | LOG_CS_DB_WRITE_FAILURE | namastack-outbox in upstream retries per configured policy. |
| Event emission failure | namastack-outbox dispatch failure (post-commit) | namastack-outbox keeps outbox_records incomplete, retries per configured policy (exponential backoff). | LOG_CS_EVENT_EMISSION_FAILURE | Automatic retry by namastack-outbox. If max retries exhausted: event remains permanently incomplete, LOG_OUTBOX_RETRY_EXHAUSTED, ops investigates. |
| Credit sequence gap | credit_sequence validation | Process anyway. Flag for ops. | LOG_CS_SEQUENCE_GAP_WARNING | Ops review — likely replay ordering. |
| ES health absent at posture change | es_health_confirmed = false | Flag POSTURE_UNVERIFIED. Continue base only. | LOG_CS_POSTURE_UNVERIFIED | Resolve when ES_HEALTHY_CYCLE_CONFIRMED arrives. |
| Rate card missing | Config load at startup | Use last known rate. | LOG_CS_RATE_CARD_MISSING | Ops deploys correct config. |
| Connection not found | connection_id lookup returns null | Return 404. Do not process. | LOG_CS_CONNECTION_NOT_FOUND | Sender verifies connection_id. |
| Unauthorized caller | ServiceAuthorizationFilter (Permit.io PDP) | Return 403. | LOG_CS_UNAUTHORIZED_CALLER | Caller registers in Permit.io policy. |
| Config load failure | Application startup | Start with defaults. WARN at startup. | LOG_CS_CONFIG_LOAD_FAILURE | Ops deploys correct config. |
| Settlement amount mismatch detected | Pre-settlement validation fails (rate card version mismatch) | Return 422. Do not emit SETTLEMENT_LOCKED. | LOG_CS_SETTLEMENT_MISMATCH | Re-derive from current rate card. Emit SETTLEMENT_CORRECTION_ISSUED if correction approved (Path B only). |
| Correction detected but no approval_reference | Mismatch identified post-lock but approval_reference is null or absent | Do not emit SETTLEMENT_CORRECTION_ISSUED. Log and alert ops. | CORRECTION_PENDING_APPROVAL | Ops or approving authority provides approval_reference. Correction emitted only after approval_reference is non-null. |
| Late event (below watermark) | event_timestamp < last_processed_timestamp | Return 200 (NOT 4xx). Insert FAILED in processed_events. | LOG_LATE_EVENT_REJECTED | Event is stale. No recovery needed — intentional rejection. |
| Outbox retry exhaustion | Max retries exhausted for required target | Event remains permanently incomplete in outbox_records. Alert fires. | LOG_OUTBOX_RETRY_EXHAUSTED | Ops investigates. Manual re-trigger or target recovery. Production incident. |

---

## §9 — Persistence Model

### 9.1 — State Store (mutable — owned by this service)

| Table | Purpose | Primary key | Audit? |
|---|---|---|---|
| entitlements | Per-CSP per-cycle entitlement state | (csp_id, earning_period_id) | Yes |
| settlement_records | Settlement state per cycle | (csp_id, cycle_id) | Yes |

### 9.2 — Append-Only Ledger

| Table | Purpose | Primary key | Mutable? |
|---|---|---|---|
| credits | Per-credit append-only ledger | id (UUID) | NO — INSERT only. No UPDATE, no DELETE. |
| correction_records | Per-correction append-only ledger | correction_event_id (UUID) | NO — INSERT only. running_correction_total updated atomically on INSERT via trigger or application logic. No UPDATE on existing rows, no DELETE. |

### 9.3 — Outbox (namastack-managed)

| Table | Purpose |
|---|---|
| outbox_records | Transactional outbox, namastack-managed via Flyway migration. Do NOT create manually. Do NOT read/write from business code. Archive retention: purge processed rows after 7 days, only after Fivetran sync confirmed. |

### 9.4 — Idempotency Store

```sql
CREATE TABLE processed_events (
    event_id          UUID NOT NULL,
    partition_key     VARCHAR(255) NOT NULL,
    processing_status VARCHAR(20) NOT NULL DEFAULT 'PROCESSED',
    processed_at      TIMESTAMP NOT NULL DEFAULT NOW(),
    superseded_by     UUID,
    failure_context   JSONB,
    PRIMARY KEY (event_id, partition_key)
);
```

5 status values: PROCESSED, DUPLICATE, SUPERSEDED, FAILED, REPLAY_SKIPPED.

### 9.5 — Flyway Migration Sequence

| Version | Migration | Description |
|---|---|---|
| V1__create_entitlements | DDL | Create entitlements table with indexes |
| V2__create_credits | DDL | Create credits table with unique indexes |
| V3__create_settlement_records | DDL | Create settlement_records table |
| V4__create_processed_events | DDL | Create processed_events table (CEF v2.0 §4.2 schema) |
| V5__create_audit_trigger | DDL | Audit trigger on entitlements, settlement_records |
| V6__create_correction_records | DDL | Create correction_records table with indexes |
| V7__namastack_outbox_records | DDL | namastack-managed outbox_records table (managed by namastack Flyway) |

---

## §10 — Recovery Behavior

### 10.1 — Automatic Recovery (No Human Intervention)

| Scenario | Recovery mechanism |
|---|---|
| Service restart mid-transaction | PostgreSQL rolls back uncommitted transaction. outbox_records rolled back too (same transaction). No orphaned events. |
| Failed outbound event dispatch | namastack-outbox keeps outbox_records incomplete, retries per configured policy (exponential backoff, max 5, initial 1s, max 300s). Continuous polling — not just on restart. |
| namastack retry delivers duplicate | Consumer idempotency via processed_events (event_id, partition_key). Duplicate → HTTP 200, no state change. namastack marks event as completed. |
| POSTURE_UNVERIFIED pending | Automatic: when ES_HEALTHY_CYCLE_CONFIRMED arrives, deferred posture changes applied. |
| Retry exhaustion (max retries exceeded) | Event remains permanently incomplete in outbox_records. LOG_OUTBOX_RETRY_EXHAUSTED alert fires. Ops investigates. Event is NOT silently dropped. |

### 10.2 — State Reconstruction (Ops Runbook — Not Automated Code)

| Scenario | Procedure |
|---|---|
| Entitlement ledger corruption | Reconstruct from credits table (append-only, ordered by credit_sequence). Replay all COMP_CONNECTION_CREDIT_ISSUED events. |
| Settlement record mismatch | Reconstruct from SETTLEMENT_LOCKED events on Snowflake. locked_amount is authoritative. |

### 10.3 — Partition Key (for Snowflake ordering and ops replay)

**Partition key:** `csp_id` — all CS events partition by CSP. Guarantees per-CSP ordering.

---

## §11 — Conformance Test Specification

### 11.1 — State machine tests

| Test ID | Description | Input | Expected |
|---|---|---|---|
| SM-CS-01 | FULL → BONUS_SUSPENDED on RESTRICTED | ENFORCEMENT_POSTURE_UPDATED(RESTRICTED) | posture = BONUS_SUSPENDED |
| SM-CS-02 | FULL → FINANCIAL_HOLD on FPV | ENFORCEMENT_POSTURE_UPDATED(FPV_FLAGGED) | posture = FINANCIAL_HOLD, hold applied |
| SM-CS-03 | FULL → PAYOUT_FROZEN on SUSPENDED | ENFORCEMENT_POSTURE_UPDATED(SUSPENDED) | posture = PAYOUT_FROZEN |
| SM-CS-04 | BONUS_SUSPENDED → FULL on lift | ENFORCEMENT_POSTURE_UPDATED(ACTIVE) | posture = FULL |
| SM-CS-05 | Revert to highest remaining trigger | PAYOUT_FROZEN + BONUS_SUSPENDED, suspension lifts | posture = BONUS_SUSPENDED (not FULL) |
| SM-CS-06 | SETTLED is terminal | Any event after SETTLED | Rejected, no state change |
| SM-CS-07 | Precedence: FROZEN supersedes HOLD | Both active | posture = PAYOUT_FROZEN |

### 11.2 — Event emission tests

| Test ID | Description | Expected |
|---|---|---|
| EE-CS-01 | Every credit emits COMP_CONNECTION_CREDIT_ISSUED | outbox_records row after credit write |
| EE-CS-02 | Bonus window close emits COMP_ENTITLEMENT_UPDATED(FINAL) | outbox_records row with entitlement_status = FINAL |
| EE-CS-03 | Settlement emits SETTLEMENT_LOCKED | outbox_records row with locked_amount immutable |
| EE-CS-04 | Intervention support emits COMP_INTERVENTION_SUPPORT_CREATED | outbox_records row with intervention_id |

### 11.3 — Idempotency tests

| Test ID | Description | Expected |
|---|---|---|
| ID-CS-01 | Duplicate (event_id, partition_key) discarded | Return 200, no state change, DUPLICATE in processed_events |
| ID-CS-02 | Duplicate recharge_event_ref rejected | No duplicate credit |
| ID-CS-03 | Duplicate intervention_id rejected | No duplicate disbursement |
| ID-CS-04 | Duplicate cycle_id settlement rejected | No duplicate lock |

### 11.4 — Boundary violation tests

| Test ID | Description | Expected |
|---|---|---|
| BV-CS-01 | CUSTOMER_RECHARGE_CONFIRMED sent to CS | Rejected (403 or no endpoint) |
| BV-CS-02 | Manual deduction attempt | Rejected (no endpoint exists) |
| BV-CS-03 | Credit with amount <= 0 | Rejected at validation |
| BV-CS-04 | Posture change without ES_HEALTHY_CYCLE_CONFIRMED | POSTURE_UNVERIFIED flagged, base continues |

### 11.5 — Schema invention tests

| Test ID | Description | Expected |
|---|---|---|
| SI-CS-01 | No fields in emitted events beyond ESR contract | Schema validation pass |
| SI-CS-02 | No internal events dispatched via HttpRoutingPublisher | Only 7 authorized events dispatched externally |

### 11.6 — Settlement correction tests

| Test ID | Description | Input | Expected |
|---|---|---|---|
| SC-CS-01 | Pre-lock rejection (Path A) | Rate card version mismatch before SETTLEMENT_LOCKED | Return 422. SETTLEMENT_LOCKED NOT emitted. No outbox_records row for SETTLEMENT_LOCKED. LOG_CS_SETTLEMENT_MISMATCH. No SETTLEMENT_CORRECTION_ISSUED. |
| SC-CS-02 | Post-lock correction (Path B) — successful | Error discovered after SETTLEMENT_LOCKED fired. Valid approval_reference. | SETTLEMENT_CORRECTION_ISSUED in outbox_records with all payload fields per ESR v2.19. Original settlement never mutated. |
| SC-CS-03 | Approval guard — correction without approval_reference | Mismatch detected post-lock but approval_reference is null | SETTLEMENT_CORRECTION_ISSUED NOT emitted. No outbox_records row. CORRECTION_PENDING_APPROVAL logged. |
| SC-CS-04 | Intent classification — PAYABLE correction | Post-lock correction where CSP is owed additional money | correction_intent = PAYABLE. correction_amount > 0. |
| SC-CS-05 | Intent classification — RECOVERY_REQUIRED correction | Post-lock correction where money must be recovered | correction_intent = RECOVERY_REQUIRED. correction_amount < 0. |
| SC-CS-06 | Multiple corrections per settlement | Two corrections for same original_settlement_ref | Both have unique correction_event_id. running_correction_total cumulative. Original unchanged. |
| SC-CS-07 | Idempotent replay — duplicate correction_event_id | Same correction sent twice | Second returns 200. LOG_DUPLICATE_CORRECTION_DISCARDED. No duplicate. |
| SC-CS-08 | Correction audit trail complete | SETTLEMENT_CORRECTION_ISSUED emitted | All fields non-null. approval_reference traces to external authority. |

### 11.7 — Authorization tests

| Test ID | Description | Expected |
|---|---|---|
| AU-CS-01 | Only authorized callers per endpoint (Permit.io PDP) | ServiceAuthorizationFilter rejects unauthorized |
| AU-CS-02 | CS emits only its 7 authorized events | Event authority check pass |

### 11.8 — Execution-Layer Tests (CEF v2.0 Alignment)

| Test ID | Description | Expected |
|---|---|---|
| EX-CS-01 | Retry duplication: same event twice | Second event → DUPLICATE in processed_events, HTTP 200, no double processing |
| EX-CS-02 | outbox_records for CANONICAL events | Every CANONICAL emit → exactly one outbox_records row with correct payload |
| EX-CS-03 | outbox_records NOT for INTERNAL events | CS has no INTERNAL events — verify no stray @EventListener emissions enter outbox |
| EX-CS-04 | Replay suppression | ReplayModeContext.isReplay() = true → state mutation YES, outbox_records write NO |
| EX-CS-05 | COMMAND skip during replay | EXIT_TRIGGER_UPSIDE_PAUSE and EXIT_TRIGGER_SETTLEMENT during replay → REPLAY_SKIPPED in processed_events |
| EX-CS-06 | Late event HTTP 200 | event_timestamp < last_processed_timestamp → HTTP 200 returned, FAILED in processed_events |
| EX-CS-07 | CorrelationFilter MDC | X-Correlation-Id, X-Causation-Event-Id, X-Source-Service headers → correct MDC values |
| EX-CS-08 | WiomOutboxContextProvider | MDC survives namastack-outbox async boundary — correlationId present in dispatched event |
| EX-CS-09 | Permit.io deny | Unauthorized caller → 403, no state change, no outbox_records row |
| EX-CS-10 | Data capture at schedule() time | All IDs and amounts in outbox_records payload — no nulls from lost request scope |
| EX-CS-11 | Ordering buffer | Out-of-order events for same csp_id reordered correctly within 30s buffer |
| EX-CS-12 | snake_case config | Global ObjectMapper produces snake_case for all event payloads |
| EX-CS-13 | No direct Outbox injection | Only ReplayAwareOutbox in codebase — no raw Outbox.schedule() calls |
| EX-CS-14 | Consumer-side partition re-keying | CLS events (connection_id partition) correctly re-keyed to csp_id for CS ordering/dedup |

### 11.9 — Cross-Service Chain Integration Tests

| Chain | Tests | CS Role |
|---|---|---|
| Chain 4 (Economic Spine) | 4.1–4.10 | CS consumes from ES, emits to PS |
| Chain 6 (CI) | 6.9 | CS receives CI_SUPPORT_DISBURSEMENT_APPROVED |

### 11.10 — Adversarial Scenarios (Step 1.5 Part G)

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|----------|-------------|-------------------------------|-------------------|
| ADV-CS-01 | ENFORCEMENT_POSTURE_UPDATED arrives with posture_state = RESTRICTED after SETTLED terminal — posture change after exit | Handler checks posture_state for csp_id. guardTerminalState() fires: posture = SETTLED (terminal). All inbound event handlers check posture != SETTLED first. Return 200 + LOG_EVENT_AFTER_SETTLEMENT_DISCARDED. No state change. No posture transition applied. | INV-COMP-09 (SETTLED is terminal and irreversible). guardTerminalState() is the first check in every inbound handler. | Send ENFORCEMENT_POSTURE_UPDATED with posture_state = RESTRICTED for csp_id whose posture = SETTLED. Assert: (1) HTTP 200 returned, (2) LOG_EVENT_AFTER_SETTLEMENT_DISCARDED logged, (3) posture remains SETTLED, (4) no outbox_records row for COMP_POSTURE_CHANGED, (5) no bonus suspension applied, (6) earning_records unchanged. |
| ADV-CS-02 | EVALUATION_CYCLE_CLOSED and EXIT_TRIGGER_SETTLEMENT arrive simultaneously — settlement races bonus computation | Both handlers target the same csp_id concurrently. Per-CSP pessimistic lock (SELECT FOR UPDATE) serializes the two. Case A — bonus handler first: evaluates bonus, writes, commits. Exit handler then computes settlement including bonus, emits SETTLEMENT_LOCKED, transitions to SETTLED. Case B — exit handler first: computes settlement, transitions to SETTLED, commits. Bonus handler then acquires lock, guardTerminalState() fires, return 200. | INV-COMP-09 + INV-COMP-02 + INV-COMP-07. Per-CSP serialization ensures one-at-a-time processing. | Send both concurrently. Assert: (1) no deadlock, (2) exactly one SETTLEMENT_LOCKED outbox_records row, (3) posture = SETTLED, (4) ledger internally consistent. |
| ADV-CS-03 | CL_CONNECTION_DEACTIVATED arrives for connection CS never saw CL_CONNECTION_ACTIVATED for — phantom deactivation | Handler looks up connection_id. Not found. Tolerant processing: return 200 (no-op) + LOG_PHANTOM_DEACTIVATION. No entitlement adjustment. | INV-COMP-01 (base payout unconditional) + INV-COMP-02 (no retroactive change). | Send CL_CONNECTION_DEACTIVATED for unknown connection_id. Assert: (1) 200 returned, (2) LOG_PHANTOM_DEACTIVATION logged, (3) earning_records unchanged, (4) no reversal emitted. |

---

## §12 — Open Issues

| ID | Description | Status |
|---|---|---|
| — | None | All issues resolved in Compensation OS v1.9 |

---

## §13 — Version History

| Version | Date | Summary |
|---|---|---|
| v1.0 | March 21, 2026 | Initial build spec from Compensation OS v1.9. 5 posture states, 6 emitted events, 15 consumed events, 17 parameters + 7 RC params. Full invariant checklist (15 invariants), boundary prohibitions, state model with transition table, event emission/consumption rules, idempotency, failure handling, persistence model, recovery, conformance tests. |
| v1.0.1 | March 22, 2026 | Step 1.5 fixes: COMP_POSTURE_CHANGED enum prefix standardized. ENFORCEMENT_POSTURE_UPDATED and EVALUATION_CYCLE_CLOSED fields aligned to ESR v2.19. CL_CONNECTION_ACTIVATED RESUME handling note added. |
| v1.1 | March 22, 2026 | CS decisions CS-1.3, CS-1.4, CS-4.2: EXIT_TRIGGER_SETTLEMENT COMMAND semantics. CUSTODY_CARRY_FEE_ACCRUED producer-owns-truth. SETTLEMENT_CORRECTION_ISSUED added. |
| v1.2 | March 23, 2026 | 5 CS fixes: Settlement Finality Rule (Path A/B), authority boundary, intent classification, multiple corrections, terminal-state sentence. |
| v1.3 | March 24, 2026 | Completeness uplift — codegen-contract depth. All 16 §5 handlers upgraded to 10-field structure. All 7 §4 events updated with DomainEvent envelope. +CI_TERMINATED_BY_EXIT and +SETTLEMENT_EXECUTION_COMPLETE consumed handlers. No domain logic changes. |
| v1.4 | March 27, 2026 | **Execution-layer migration from Spring Modulith to namastack-outbox v2.1.** Business behavior identical — execution mechanics only. Changes: **(1)** §2D Execution Semantics added (7 subsections: event lifecycle, consumer rules, producer rules, replay rules, HTTP response semantics, ingress lifecycle [N/A for CS], async invariant). **(2)** §2B dependencies updated: +ReplayAwareOutbox, +CorrelationFilter, +WiomOutboxContextProvider; ApplicationEventPublisher moved to prohibited list; event_publication/event_publication_archive replaced with outbox_records. **(3)** All §4 correlationId source fixed: "From MDC" → "MDC.get('correlationId') per CEF v2.0 §9. NOT traceId." All §4 events annotated with emit mechanism (ReplayAwareOutbox.schedule()). **(4)** All §5 handlers: authorization updated to "Permit.io PDP (mTLS identity), X-Source-Service = metadata only"; idempotency keys normalized to (event_id, partition_key) format; retry behavior updated to "namastack-outbox retries per configured policy". Consumer-side partition re-keying documented for CLS events (connection_id → csp_id) and ES_HEALTHY_CYCLE_CONFIRMED (cycle_id → csp_id). **(5)** §7 idempotency table updated to (event_id, partition_key) format with business guards. **(6)** §8 failure handling: +late event row, +outbox retry exhaustion row; all recovery references updated from Modulith to namastack-outbox. **(7)** §9.3 rewritten: event_publication → outbox_records (namastack-managed). §9.4 processed_events schema updated to CEF v2.0 §4.2 (5 status values). §9.5 +V7 namastack outbox migration. **(8)** §10 recovery rewritten for namastack-outbox (continuous polling, not restart-only). **(9)** §11.8 Execution-Layer Tests added (14 test categories: retry, outbox, replay, ordering, correlation, auth, snake_case, partition re-keying). **(10)** Cover page: +CEF v2.0, Backend Architecture v2.1. CEF implementation reference added after §0. §5 linkage note added. Backend Architecture version updated. ESR reference unchanged at v2.19. No domain logic changes — consultant-approved architecture unchanged. |

---

## Sign-Off

| Role | Name | Date | Status |
|---|---|---|---|
| System Designer (SD2) | Adit | 2026-03-27 | APPROVED |
| Cross-review (SD1) | Mukul | — | Pending |
| Architecture gate | Satyam | — | Pending |

---

## No Invention Declaration (MANDATORY — Hard Gate)

> I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every state, event, transition, guard, and parameter in this spec has direct authority in Compensation OS v1.9 (LOCKED). The v1.3 → v1.4 update changes execution mechanics only (Spring Modulith → namastack-outbox per CEF v2.0). No business behavior was added, removed, or modified. If any behaviour was unclear in the OS, I have flagged it as an open item — I have not filled the gap with spec-layer invention.

**Signed:** Adit (SD2) | **Date:** 2026-03-27
**Cross-reviewed:** _______________ (Mukul, SD1) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

## OS → Spec Trace Table (MANDATORY — Template v2.5)

> Every state, event, transition, and parameter in this spec traces to Compensation OS v1.9 (LOCKED).

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| State: FULL | §3.1 | Compensation OS v1.9 §4.1 | TRACED |
| State: BONUS_SUSPENDED | §3.1 | Compensation OS v1.9 §4.1 | TRACED |
| State: FINANCIAL_HOLD | §3.1 | Compensation OS v1.9 §4.1 | TRACED |
| State: PAYOUT_FROZEN | §3.1 | Compensation OS v1.9 §4.1 | TRACED |
| State: SETTLED (terminal) | §3.1 | Compensation OS v1.9 §4.1 | TRACED |
| Emitted: COMP_ENTITLEMENT_UPDATED | §4 | Compensation OS v1.9 §7.2 | TRACED |
| Emitted: COMP_POSTURE_CHANGED | §4 | Compensation OS v1.9 §7.2 | TRACED |
| Emitted: COMP_CONNECTION_CREDIT_ISSUED | §4 | Compensation OS v1.9 §7.2 | TRACED |
| Emitted: COMP_INTERVENTION_SUPPORT_CREATED | §4 | Compensation OS v1.9 §7.2 | TRACED |
| Emitted: SETTLEMENT_LOCKED | §4 | Compensation OS v1.9 §7.2 | TRACED |
| Emitted: SETTLEMENT_CORRECTION_ISSUED | §4 | Compensation OS v1.9 §7.2 (CS-4.2 decision) | TRACED |
| Emitted: COMP_SETTLEMENT_STATUS_UPDATED | §4 | Compensation OS v1.9 §7.2 | TRACED |
| Inbound: ENFORCEMENT_POSTURE_UPDATED | §5 | Compensation OS v1.9 §7.1 | TRACED |
| Inbound: EVALUATION_CYCLE_CLOSED | §5 | Compensation OS v1.9 §7.1 | TRACED |
| Inbound: CL_CONNECTION_ACTIVATED | §5 | Compensation OS v1.9 §7.1 | TRACED |
| Inbound: CL_CONNECTION_DEACTIVATED | §5 | Compensation OS v1.9 §7.1 | TRACED |
| Inbound: CI_SUPPORT_DISBURSEMENT_APPROVED | §5 | Compensation OS v1.9 §7.1 | TRACED |
| Inbound: CUSTODY_CARRY_FEE_ACCRUED | §5 | Compensation OS v1.9 §7.1 | TRACED |
| Inbound: EXIT_TRIGGER_SETTLEMENT | §5 | Compensation OS v1.9 §7.1 (COMMAND) | TRACED |
| Posture precedence ordering | §3 | Compensation OS v1.9 §4.3 | TRACED |
| Settlement Finality Rule (Path A/B) | §0 preamble / §5 | Compensation OS v1.9 §6 | TRACED |
| SETTLED terminal guard | §3 / INV-COMP-09 | Compensation OS v1.9 §4.1 | TRACED |
| Params: P09–P111 + RC params | §3.4 | Compensation OS v1.9 §5 | TRACED |

---

**Gate conditions — all must be true before sign-off is valid:**
- [x] §12 is CLEAR — no blocking open issues remain
- [x] No placeholder text remains anywhere in the document
- [x] No bracketed fill markers remain in any section
- [x] Every §8 failure row has a structured log code specified
- [x] Every §1 invariant has an enforcement mechanism and violation pattern specified
- [x] §2C Approved Inputs is complete — no unlisted input types
- [x] §2D Execution Semantics present with all 7 subsections (CEF v2.0)
- [x] §3.4 Parameter Bindings lists every SPR parameter this service reads
- [x] Every §4 event has Classification (CANONICAL/INTERNAL) and Replay safety specified
- [x] Every §4 event has emit mechanism specified (ReplayAwareOutbox.schedule() or @EventListener)
- [x] Every §4 correlationId source: MDC.get("correlationId"), NOT traceId
- [x] Every §5 consumed event has State derivation and Semantic validation specified
- [x] Every §5 endpoint has Permit.io PDP authorization check specified
- [x] Every §5 endpoint has (event_id, partition_key) idempotency check specified
- [x] Every §5 endpoint has namastack-outbox retry behavior specified
- [x] §9.3 references outbox_records (not event_publication)
- [x] §9.4 processed_events uses CEF v2.0 §4.2 schema (5 status values)
- [x] §9.5 Flyway migrations include namastack outbox_records
- [x] §11.8 Execution-layer tests present (14 categories)
- [x] §11.9 Chain test coverage declared (Chain 4, Chain 6)
- [x] No Invention Declaration — signed by SD2, OS→Spec trace table complete, all rows TRACED
- [x] Cover page shows CEF v2.0, Backend Architecture v2.1
- [x] CEF implementation reference present after §0
- [x] Zero stale references: no "Modulith" outside changelog, no "publishEvent" outside prohibition, no "event_publication" anywhere

**Spec status:** APPROVED FOR BUILD — pending Satyam architecture gate sign-off and Mukul cross-review.
