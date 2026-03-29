# Service Build Spec — Payment Service (PS)
**Version:** v1.5
**Status:** APPROVED (execution-layer update from v1.4)
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | Payment Service (PS) |
| OS document + version | Payment & Settlement OS v1.8 (LOCKED) |
| Backend Architecture version | Backend Architecture v2.1 |
| Scaffold version | Scaffold v2.16 (LOCKED) |
| ESR version | ESR v2.19 (LOCKED) |
| CEF version | CEF v2.0 |
| SPR version | SPR v1.17 (LOCKED) |
| Wave | Wave 1 |
| Kubernetes name | `payment-svc` |
| System designer | Adit (Claude) |
| Open issue IDs referenced | ~~OI-PS-01~~ (RESOLVED), ~~OI-PS-02~~ (RESOLVED), OI-PS-03, OI-PS-04, ~~OI-PS-05~~ (RESOLVED) |
| Approved by (architecture gate) | Satyam — pending |

> **BUILD SEQUENCING:** PS is Tier 4 in the writing dependency order. PS consumes events from CS (SETTLEMENT_LOCKED, COMP_INTERVENTION_SUPPORT_CREATED, COMP_POSTURE_CHANGED), XS (EXIT_TRIGGER_SETTLEMENT), and ACS (DEVICE_WRITE_OFF_CONFIRMED). All emitter ESR contracts are locked. PS can begin build once CS and XS build specs are reviewed.

> **AGENT RULE:** This spec is the sole behavioral input to code generation for this service. Execution patterns come from CEF v2.0. Codegen discipline comes from CLAUDE.md v2.0. If this spec is incomplete, the agent must stop and flag — not invent behavior to fill the gap.

---

## §0 — Single Responsibility Statement

**This service is responsible for:**

Executing wallet mutation, settlement, and withdrawal for CSP wallets in the Wiom platform. PS owns the wallet state machine (5 states), the three-balance model (WALLET_BALANCE, RESERVED_FOR_SETTLEMENT, AVAILABLE_BALANCE), the deposit ledger (device issuance, return credits, damage/loss claims, settlement releases), the liability ledger (carry fee overflow, asset recovery excess), and the withdrawal gate (fixed-day enforcement, per-day cap, balance sufficiency). PS consumes settlement lock signals from Compensation Service, exit settlement triggers from Exit Service, and device write-off confirmations from Asset Custody Service. PS emits DEPOSIT_BALANCE_UPDATED for every deposit ledger mutation. PS enforces settlement reservation atomicity, withdrawal window rules, and non-negative wallet invariants.

**This service is NOT responsible for:**

- Computing entitlement, earnings, or bonus eligibility (CS — Compensation Service)
- Evaluating service quality or SLA state (QS — Quality Service)
- Determining enforcement posture or freeze triggers (ES — Enforcement Service)
- Managing device custody state or carry fee calculation (ACS — Asset Custody Service)
- Deciding routing state or zone allocation (DAS — Demand & Allocation Service)
- Executing collections against CSP (not a collections engine)
- Applying discretionary corrections, rounding, or adjustments
- Writing back to Compensation OS or any upstream OS

> **AGENT RULE:** The paragraph above is the bounding box for this service. The agent must not implement behavior outside this description. If a scenario requires behavior outside this description, flag it — do not expand scope.

> **CEF Implementation:** This service implements the Common Engineering Framework v2.0 for: §1 Ordering (YES), §2 Precedence (YES), §3 Replay (YES), §4 Dup Handling (YES), §5 Ingress (YES — commands: WITHDRAW_REQUEST, REGISTER_BANK_ACCOUNT, CROSS_LEDGER_TRANSFER via IngressController), §6 Audit (YES — add csp_id), §7 Enum (YES), §8 Naming (YES), §9 Correlation (YES). Per CEF v2.0 §11 applicability matrix.

---

## §1 — Invariant Checklist

> **AGENT RULE:** Every invariant below must be implemented as a named guard function. Invariants are not comments. Each one is a runtime check. Violation handling is not uniform — follow the exact pattern specified per invariant row.

| Invariant ID | Rule (exact from OS doc) | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| INV-PAY-01 | Entitlement total - wallet total - liability total = zero at every checkpoint. | `guardLedgerReconciliation()` | Called after every wallet mutation. Computes entitlement_total - wallet_total - liability_total. Throws typed error if non-zero. | (B) publish domain failure event LEDGER_RECONCILIATION_FAILURE + reject + ops alert. |
| INV-PAY-02 | Wallet balance >= 0 at all times. | `guardNonNegativeWallet()` | Called before every wallet debit. If debit would reduce wallet_balance below zero, overflow amount goes to liability ledger instead. | (A) reject locally — return 422 + LOG_NEGATIVE_WALLET_PREVENTED. Debit amount exceeding balance routes to liability. |
| INV-PAY-03 | Freeze blocks withdrawal only. Does not block credit accrual or liability auto-adjustment. | `guardFreezeScope()` | Called on every withdrawal request. If wallet_state in (HOLD, FROZEN), reject withdrawal. Credit and liability operations skip this guard. | (A) reject locally — return 422 + LOG_WITHDRAWAL_BLOCKED_BY_FREEZE. |
| INV-PAY-04 | Completed settlements cannot be reversed, modified, or clawed back. | `guardSettlementImmutability()` | Called before any settlement write. If settlement_status = COMPLETED, reject modification. | (A) reject locally — return 422 + LOG_SETTLEMENT_IMMUTABLE. |
| INV-PAY-05 | Every mutation references a source signal. No manual entries. | `guardSourceSignal()` | Called on every ledger write. Validates source_event_id and source_event_type are non-null. | (A) reject locally — throw `MissingSourceSignalException` + LOG_NO_SOURCE_SIGNAL. |
| INV-PAY-06 | CSP sees liability balance, type breakdown, and auto-adjustment in real time. | Structural — projection layer exposes liability breakdown. | Verified by schema invention test S-01: liability fields present in state store. | Structural — projection layer responsibility. |
| INV-PAY-07 | Liability at face value only. No interest or penalty multiplier. | `guardNoInterest()` | Called on every liability write. Validates no multiplier applied. Amount = face value from source event. | (A) reject locally — throw `InterestProhibitedException` + LOG_INTEREST_MULTIPLIER_REJECTED. |
| INV-PAY-08 | Wallet state, settlement, withdrawal have zero routing dependency. | Structural — no DAS/QS/CCS dependency in dependency declaration. | Code review gate (§11.5 S-06). | Flag during review. |
| INV-PAY-09 | All parameter changes apply to future periods only. Forward-effective only. | `guardForwardEffective()` | Parameter changes loaded at service start. Applied only to settlement cycles starting after load time. Never retroactively applied. | (A) reject locally — LOG_RETROACTIVE_PARAM_REJECTED. |
| INV-PAY-10 | Per-CSP atomicity. Each CSP independent. | `guardPerCspAtomicity()` | All operations scoped to single csp_id. No cross-CSP batch operations. | (A) reject locally — return 400 + LOG_CROSS_CSP_BATCH_REJECTED. |
| INV-PAY-11 | Wallet state follows Compensation posture. Never independently overridden. | `guardPostureAuthority()` | Wallet state transitions only on receipt of upstream posture/exit signals. No independent state changes. | (A) reject locally — LOG_INDEPENDENT_STATE_CHANGE_REJECTED. |
| INV-PS-08 | PS must emit DEPOSIT_BALANCE_UPDATED for every deposit ledger entry within one processing cycle. No deposit mutation without canonical event. | `guardDepositEventCompleteness()` | After every deposit_ledger INSERT, verify corresponding DEPOSIT_BALANCE_UPDATED is published in same transaction. | (B) publish domain failure event + ops alert if deposit mutation has no corresponding event. |
| INV-PS-09 | cash_status = PENDING_SETTLEMENT on DEVICE_RETURN_CREDIT during active tenure. SETTLED only when payout executed. PS must not release deposit cash outside settlement cycle. | `guardDepositCashStatus()` | On every deposit ledger write: validate cash_status per entry_type. DEVICE_RETURN_CREDIT during active tenure = PENDING_SETTLEMENT only. | (A) reject locally — LOG_INVALID_CASH_STATUS. |
| INV-PS-10 | Initial deposit (Rs.20,000) recorded as INITIAL_DEPOSIT. Subsequent devices as DEVICE_ISSUED. These establish the pool — no cash movement triggered. | `guardDepositEntryType()` | On deposit recording: validate entry_type matches context. First deposit = INITIAL_DEPOSIT. Subsequent = DEVICE_ISSUED. | (A) reject locally — LOG_INVALID_DEPOSIT_ENTRY_TYPE. |
| INV-PS-11 | CS earnings ledger and PS deposit ledger are two distinct ledgers. No aggregated store merging them. | Structural — separate tables in schema. | Code review gate (§11.5 S-01). | Flag during review. |
| INV-PS-12 | Reservation of settlement amount must be atomic with SETTLEMENT_LOCKED consumption. No window between lock and reservation where withdrawal could drain reserved funds. | `guardReservationAtomicity()` | SETTLEMENT_LOCKED handler reserves amount in same @Transactional as state write. No intermediate commit. | (A) reject locally — LOG_RESERVATION_ATOMICITY_VIOLATED. Transaction rolls back. |
| INV-PS-13 | Payment OS never recovers previously withdrawn funds. Adjustments apply as forward-effective liability. | `guardNoRetroactiveClawback()` | No endpoint or handler that reverses a completed withdrawal. Forward-effective corrections only via new liability entries. | Structural — no reversal code path exists. Flag during review. |
| INV-PS-14 | Every settlement amount must be fully explainable as sum of immutable, event-linked line items. SETTLEMENT_LOCKED must carry structured line-item array. Post-lock changes produce new adjustment line items. Settlement is reconstructible from Event Log. | `guardSettlementDecomposability()` | On settlement execution: verify all line items are present, sum matches locked_amount, each item references source event. | (A) reject locally — LOG_SETTLEMENT_NOT_DECOMPOSABLE. |
| INV-PS-15 | S6 fires at P36 regardless of settlement completion. Unresolved amounts become POST_EXIT_RECOVERABLE_DUE. | `guardExitDoesNotBlockOnAccounting()` | On EXIT_TRIGGER_SETTLEMENT for forced S6: record any unresolved remainder as POST_EXIT_RECOVERABLE_DUE. Do not block S6. | Structural — POST_EXIT_RECOVERABLE_DUE is always recorded. No blocking gate. |
| INV-PS-16 | Withdrawals are allowed only on system-defined fixed days per week (P175). Outside these days, withdrawal requests are rejected. No exceptions. No override path. | `guardWithdrawalDay()` | Called on every withdrawal command. Check current day of week against P175 (PA_WITHDRAWAL_DAYS). If today not in list, reject. | (A) reject locally — return 422 + LOG_WITHDRAWAL_WINDOW_CLOSED. |
| INV-PS-17 | Withdrawal execution lifecycle must follow 3-state progression: INITIATED → COMPLETED or INITIATED → FAILED. No other transitions. No skip from INITIATED to any other terminal state. Applies to withdrawal_executions only — withdrawal_requests has no state machine. | `guardWithdrawalLifecycle()` | Called on every withdrawal_executions execution_status transition. Validates current execution_status = INITIATED before transition to COMPLETED or FAILED. | (A) reject locally — return 422 + LOG_INVALID_WITHDRAWAL_TRANSITION. |
| INV-PS-18 | WITHDRAWAL_INITIATED must be emitted within the same transaction as the bank transfer initiation and wallet debit. No event without side effect; no side effect without event. | `guardWithdrawalInitiatedAtomicity()` | WITHDRAWAL_INITIATED replayAwareOutbox.schedule() called inside @Transactional, atomic with withdrawal_executions creation (execution_status = INITIATED), wallet debit, and bank transfer dispatch. | (B) publish domain failure event + ops alert if bank transfer, wallet debit, and event are not atomic. |
| INV-PS-19 | Every withdrawal execution that reaches INITIATED must resolve to either COMPLETED or FAILED within P192 (PA_WITHDRAWAL_TIMEOUT). No execution may remain INITIATED indefinitely. P192 timeout applies to execution INITIATED only — request rejections are separate. | `guardWithdrawalTimeout()` | Bank callback or timeout mechanism resolves INITIATED executions. If no callback within P192, transition to FAILED with failure_reason = TIMEOUT. | (A) transition to FAILED + emit WITHDRAWAL_FAILED + LOG_WITHDRAWAL_TIMEOUT. |
| INV-PS-20 | Cross-ledger transfer (wallet → security deposit) is permitted only when wallet_state = ACTIVE. Transfer must be atomic — both ledger entries in the same transaction. | `guardCrossLedgerTransferState()` | Called before cross-ledger transfer. Validates wallet_state = ACTIVE. Both wallet debit and deposit credit in same @Transactional. | (A) reject locally — return 422 + LOG_CROSS_LEDGER_TRANSFER_STATE_INVALID. |
| INV-PS-21 | WITHDRAWAL_COMPLETED and WITHDRAWAL_FAILED are terminal. Once an execution reaches either state, no further mutation is permitted on that withdrawal_id. | `guardWithdrawalTerminalImmutability()` | Called before any withdrawal_executions UPDATE. If current execution_status in (COMPLETED, FAILED), reject mutation. | (A) reject locally — return 422 + LOG_WITHDRAWAL_TERMINAL_IMMUTABLE. |

---

## §2 — Boundary Prohibitions

> **AGENT RULE:** Every item below is a hard constraint. If generating code that would violate any prohibition, stop and flag. Do not find a workaround.

| This service must NEVER: | Architectural reason |
|---|---|
| Read directly from another service's database | RDS security group isolation. Each service owns dedicated PostgreSQL. |
| Make direct RestClient / HTTP calls bypassing HttpRoutingPublisher | All cross-service dispatch via HttpRoutingPublisher for routing registry + Permit.io. |
| Emit an event it does not own per ESR Event Authority Registry | Event authority is fixed per ESR v2.19. PS owns DEPOSIT_BALANCE_UPDATED, SETTLEMENT_EXECUTION_COMPLETE, WITHDRAWAL_INITIATED, WITHDRAWAL_COMPLETED, and WITHDRAWAL_FAILED. |
| Call publishEvent() or outbox.schedule() outside of a @Transactional method | namastack-outbox transactional capture guarantee. All event scheduling must be within @Transactional. Use replayAwareOutbox.schedule() — never raw Outbox or ApplicationEventPublisher. |
| Write to another service's state store | Domain ownership is absolute. |
| Write back to Compensation OS, Quality OS, Enforcement OS, or Demand & Allocation OS | Payment OS §7.3 Write-Back Prohibition. PS moves money — it does not influence upstream. |
| Compute entitlement, interpret SLA state, or determine eligibility | PS executes from upstream signals. It does not decide money (Payment OS §1 one-line lock). |
| Apply discretionary corrections, rounding, or adjustments | Every mutation must reference a source signal (INV-PAY-05). |
| Execute collections against CSP | PS is not a collections engine. |
| Charge interest or penalty multipliers on liability | INV-PAY-07. Liability at face value only. |
| Reverse a completed settlement or clawback withdrawn funds | INV-PAY-04, INV-PS-13. Forward-effective corrections only. |
| Merge wallet ledger and deposit ledger into a single combined store | INV-PS-11. Two distinct ledgers. |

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
| Own PostgreSQL instance | Infrastructure | State store (`wallet_states` table), `deposit_ledger` table, `liability_ledger` table, `settlement_records` table, `withdrawal_requests` table, `withdrawal_executions` table, `outbox_records` table (namastack-managed), `processed_events` table. |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. This service does not write to Redis. |
| AWS Glue Schema Registry | Infrastructure | Payload validation at dispatch. HttpRoutingPublisher validates event payloads at runtime before dispatch. Validation is automatic — business code does not call Glue directly. |
| Permit.io PDP (local sidecar) | Infrastructure | Authorization checks. Sub-millisecond against local PDP. No external network call on hot path. |

**This service must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Other service PostgreSQL instances | RDS security group prohibition. |
| RestClient / WebClient directly | Must go via HttpRoutingPublisher. |
| Kafka / EventBridge / any message bus | Architecture eliminated. namastack-outbox + HTTP routing. |
| Quality OS, Demand & Allocation OS, or Enforcement OS data | PS consumes only CS (SETTLEMENT_LOCKED, COMP_INTERVENTION_SUPPORT_CREATED, COMP_POSTURE_CHANGED), XS, and ACS events. No reverse reads. |
| Clock / Scheduler (external) | PS has no external scheduler dependency. All PS operations are event-driven or command-driven. Internal periodic timer for withdrawal execution timeout sweep (P192) is an internal scheduled job, not an external scheduler dependency — see §2C. |

> **AGENT RULE:** If the generated code introduces a dependency not in the allowed list above, stop and flag. Do not resolve missing data by reaching outside the allowed dependency boundary.

---

## §2C — Approved Inputs

> **AGENT RULE:** This service may ONLY be triggered by inputs listed below. No background jobs, no polling loops, no timers, no internal schedulers unless explicitly listed. If a scenario seems to require an unlisted input type, flag it.

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP command (external) | WITHDRAW_REQUEST | CSP App via API Gateway -> POST /payment/withdraw | JWT/OAuth. CSP requests withdrawal. Subject to withdrawal day, per-day cap, available balance, and wallet state guards. |
| HTTP event dispatch (internal) | SETTLEMENT_LOCKED | CS -> POST /payment/settlement-locked | ServiceAuthorizationFilter: caller = compensation-svc. Settlement finality boundary. Atomic reservation. |
| HTTP event dispatch (internal) | COMP_INTERVENTION_SUPPORT_CREATED | CS -> POST /payment/intervention-support-created | ServiceAuthorizationFilter: caller = compensation-svc. Intervention support disbursement credit. |
| HTTP event dispatch (internal) | EXIT_TRIGGER_SETTLEMENT | XS -> POST /payment/exit-trigger-settlement | ServiceAuthorizationFilter: caller = exit-svc. Exit settlement trigger (Tranche 1 or Tranche 2). |
| HTTP event dispatch (internal) | DEVICE_WRITE_OFF_CONFIRMED | ACS -> POST /payment/device-write-off-confirmed | ServiceAuthorizationFilter: caller = custody-svc. Write-off satisfies custody gate for Tranche 2. Deposit forfeiture. |
| HTTP event dispatch (internal) | COMP_POSTURE_CHANGED | CS -> POST /payment/comp-posture-changed | ServiceAuthorizationFilter: caller = compensation-svc. Posture-to-wallet state mapping. Resolves OI-PS-01. |
| HTTP event dispatch (internal) | SETTLEMENT_CORRECTION_ISSUED | CS -> POST /payment/settlement-correction-issued | ServiceAuthorizationFilter: caller = compensation-svc. Settlement correction from CS. |
| HTTP command (external) | CROSS_LEDGER_TRANSFER | CSP App via API Gateway -> POST /payment/cross-ledger-transfer | JWT/OAuth. CSP transfers funds from wallet to security deposit. Subject to ACTIVE state, available balance. |
| HTTP read (external) | WALLET_SUMMARY_READ | CSP App via API Gateway -> GET /payment/{csp_id}/wallet-summary | JWT/OAuth. Read-only. Returns wallet balance, state, reserved amount, liability, deposit summary. No state mutation. |
| HTTP read (external) | EARNINGS_READ | CSP App via API Gateway -> GET /payment/{csp_id}/earnings | JWT/OAuth. Read-only. Returns settlement records and earnings history. No state mutation. |
| HTTP read (external) | DEPOSITS_READ | CSP App via API Gateway -> GET /payment/{csp_id}/deposits | JWT/OAuth. Read-only. Returns deposit ledger entries. No state mutation. |
| HTTP command (internal) | REGISTER_BANK_ACCOUNT | onboarding-svc -> POST /payment/{csp_id}/register-bank-account | ServiceAuthorizationFilter: caller = onboarding-svc. Registers CSP bank account for withdrawal. Creates csp_bank_accounts record. |
| namastack-outbox retry | Re-dispatches incomplete events from outbox_records | namastack-outbox automatic polling | Idempotency via processed_events. |

**Timers / Schedulers:** P192 (PA_WITHDRAWAL_TIMEOUT) — not a scheduler in the traditional sense. PS checks withdrawal age on bank callback processing or via a lightweight periodic sweep (configurable, default every 15 minutes) that transitions INITIATED withdrawals past P192 threshold to FAILED. This is the only time-based check in PS. All other PS state changes are triggered by inbound events or external commands. Settlement batching is driven by upstream SETTLEMENT_LOCKED events from CS. Withdrawal windows are enforced by day-of-week check at command time, not by a scheduler.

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
      → EventOrderingBuffer (partition_key = csp_id for PS)
        - Events held and reordered by event_timestamp ASC
        - Buffer timeout: 30s, max size: 100 per partition_key
        - Late event (event_timestamp < last_processed_timestamp): 
          → processed_events = FAILED, LOG_LATE_EVENT_REJECTED
          → return HTTP 200 (NOT 4xx — namastack retries on non-200)
      → PrecedenceResolver (same-timestamp conflicts per §5 precedence table)
      → Idempotency check (processed_events: event_id + partition_key)
        - Duplicate → return HTTP 200, LOG_DUPLICATE_EVENT_DISCARDED
      → Guards (all §5 guard conditions checked)
        - Terminal state → return HTTP 200 (no-op)
        - Entity not found → return HTTP 404
        - Invalid state → return HTTP 422

HANDLER (business logic — within @Transactional):

  → State mutation (wallet_states, ledger tables)
  → Audit log write (wallet_audit_log — same transaction)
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

### 2D.2 — Consumer Rules (This Service Receiving Events)

| Rule | Detail | CEF Reference |
|---|---|---|
| Idempotency key | `(event_id, partition_key)` — partition_key = csp_id for ALL PS handlers. Even events where ESR defines a different partition_key (e.g., DEVICE_WRITE_OFF_CONFIRMED uses netbox_id at producer side), PS re-keys to csp_id on the consumer side because PS ordering and state mutations are per-CSP. This is a deliberate consumer-side normalization, not a CEF violation. | CEF v2.0 §4.2 |
| Ordering | EventOrderingBuffer per partition_key. 30s buffer, 100 max. | CEF v2.0 §1 |
| Late event handling | event_timestamp < last_processed_timestamp → FAILED in processed_events, HTTP 200 returned. NOT 4xx. namastack interprets non-200 as failure and retries. | CEF v2.0 §1.3 |
| Duplicate handling | Same (event_id, partition_key) already in processed_events → HTTP 200, LOG_DUPLICATE_EVENT_DISCARDED. No state change. | CEF v2.0 §4.3 |
| Terminal state | If wallet_state = CLOSED → HTTP 200 (no-op). Log specific code per handler. | Per §5 handler guard tables |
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
| COMMAND events (e.g., EXIT_TRIGGER_SETTLEMENT) | **SKIP** — log as REPLAY_SKIPPED in processed_events | CEF v2.0 §3.3 |
| SYSTEM_DEACTIVATION | **SKIP + flag** — log REPLAY_REQUIRES_MANUAL_REVIEW, flag entity for ops | CEF v2.0 §3.4 |
| External side-effects (notification, SMS) | **SUPPRESSED** | CEF v2.0 §3.3 |
| Audit log write | **YES** — audit log is part of state, not a side effect | CEF v2.0 §6 |

### 2D.5 — HTTP Response Semantics (Routed Events)

| Scenario | HTTP Code | Why |
|---|---|---|
| Event processed successfully | 200 | Normal |
| Duplicate event (idempotency gate) | 200 | Inform namastack "delivery succeeded" — do not retry |
| Late event (below watermark) | 200 | Inform namastack "delivery succeeded" — intentional rejection, not failure |
| Terminal state (CLOSED wallet) | 200 | No-op is a valid outcome — do not retry |
| Entity not found | 404 | Real error — namastack may retry (entity may not exist yet) |
| Guard failure (wrong state) | 422 | Domain error — namastack may retry (state may change) |
| Unauthorized caller (Permit.io deny) | 403 | Security error — do not retry |
| Payload validation failure | 400 | Permanent error — do not retry |
| Internal server error | 500 | Transient — namastack retries per policy |

**Critical rule:** Any scenario where the event was correctly received and intentionally rejected (duplicate, late, terminal) MUST return 200. Only scenarios where the event could not be processed due to a real error return 4xx/5xx.

### 2D.6 — Ingress Execution Lifecycle (Commands from CSP App)

```
HTTP request arrives at IngressController
  → API Gateway JWT auth (CSP identity — NOT Permit.io)
  → X-Idempotency-Token validation (UUID v4 format — 400 if missing/invalid)
  → Rate limit check (per-CSP — 429 if exceeded)
  → Strict input validation (untrusted — 400 on any violation)
  → Idempotency check (processed_events: idempotency_token as event_id + csp_id as partition_key)
    - Ingress idempotency maps INTO the same processed_events table using:
      event_id = idempotency_token (client-supplied UUID)
      partition_key = csp_id
    - This reuses the CEF (event_id, partition_key) model for ingress.
      No separate idempotency table needed.
    - Duplicate → return 200 + reconstructed response from current state
  → Convert to domain command → enter OrderedDispatchCoordinator
  → [Same handler pipeline as routed events from here]
  → On success: ReplayAwareOutbox.schedule(canonical_event) — mandatory
    → CANONICAL EMISSION RULE: if state changed but no outbox row = BUG
```

### 2D.7 — Async Invariant (BINDING)

> **Execution is asynchronous post-commit. No handler may assume downstream state is updated within the same request cycle.**

When a PS handler calls `replayAwareOutbox.schedule(event)` and the transaction commits, the event is NOT yet dispatched. It is in `outbox_records` awaiting namastack polling. Downstream consumers have NOT received it. Therefore:

- Do NOT read downstream service state after emitting an event and expect it to reflect the event.
- Do NOT assume a sequence like "emit SETTLEMENT_EXECUTION_COMPLETE → XS receives it → XS updates exit state → PS reads updated exit state" within the same handler invocation.
- All cross-service coordination is eventual. Each service reacts independently to events it receives.
- Within PS's own transaction, state IS consistent (outbox row + state mutation commit together). But the dispatch is async.

---

## §3 — State Model

> **AGENT RULE:** Implement exactly these states with exactly these names. No states may be added, merged, renamed, or implied. If a scenario does not fit these states, flag it.

### 3.1 — States

| State name (exact) | Meaning | Terminal? |
|---|---|---|
| ACTIVE | Credits flow. Withdrawals open (on withdrawal days). Liability auto-adjusts. Normal operating state. | No |
| HOLD | Credits flow. Withdrawals blocked. Liability auto-adjusts. Triggered by FINANCIAL_HOLD posture from Compensation OS. | No |
| FROZEN | Credits flow (accrual continues). Withdrawals blocked. Triggered by PAYOUT_FROZEN posture from Enforcement/Compensation OS. | No |
| SETTLING | Final settlement sequence. Tranche logic applies. Exit has been triggered. | No |
| CLOSED | All balances resolved. Ledger archived. Terminal. Also represents EXIT_FNF (final and full). | Yes |

### 3.2 — Allowed Transitions

| ID | From | To | Trigger event / command | Guard condition | Guard failure behavior |
|---|---|---|---|---|---|
| WT-1 | ACTIVE | HOLD | COMP_POSTURE_CHANGED with newPosture = FINANCIAL_HOLD | Wallet is ACTIVE. newPosture = FINANCIAL_HOLD. | Return 422 + LOG_GUARD_VIOLATION. |
| WT-2 | HOLD | ACTIVE | COMP_POSTURE_CHANGED with newPosture = FULL or BONUS_SUSPENDED | Wallet is HOLD. newPosture = FULL or BONUS_SUSPENDED. | Return 422 + LOG_GUARD_VIOLATION. |
| WT-3 | ACTIVE | FROZEN | COMP_POSTURE_CHANGED with newPosture = PAYOUT_FROZEN | Wallet is ACTIVE. newPosture = PAYOUT_FROZEN. | Return 422 + LOG_GUARD_VIOLATION. |
| WT-4 | HOLD | FROZEN | COMP_POSTURE_CHANGED with newPosture = PAYOUT_FROZEN | Wallet is HOLD. newPosture = PAYOUT_FROZEN. | Return 422 + LOG_GUARD_VIOLATION. |
| WT-5 | FROZEN | ACTIVE | COMP_POSTURE_CHANGED with newPosture = FULL | Wallet is FROZEN. newPosture = FULL. | Return 422 + LOG_GUARD_VIOLATION. |
| WT-6 | ACTIVE | SETTLING | EXIT_TRIGGER_SETTLEMENT received | Wallet is ACTIVE, HOLD, or FROZEN. Exit triggered. | Return 422 + LOG_GUARD_VIOLATION. |
| WT-7 | HOLD | SETTLING | EXIT_TRIGGER_SETTLEMENT received | Wallet is HOLD. Exit triggered. | Return 422 + LOG_GUARD_VIOLATION. |
| WT-8 | FROZEN | SETTLING | EXIT_TRIGGER_SETTLEMENT received | Wallet is FROZEN. Exit triggered. | Return 422 + LOG_GUARD_VIOLATION. |
| WT-9 | SETTLING | CLOSED | Final tranche completion + reconciliation verification, OR P36 forced closure | Wallet is SETTLING. All tranches completed OR P36 cap reached. | Return 422 + LOG_GUARD_VIOLATION. |

**Event precedence rule (same-timestamp tie-breaking):**
1. EXIT_TRIGGER_SETTLEMENT (exit always wins)
2. Freeze/Hold signals (PAYOUT_FROZEN, FINANCIAL_HOLD)
3. Unfreeze/Unhold signals (return to FULL)
4. SETTLEMENT_LOCKED (settlement processing)
5. WITHDRAW_REQUEST (command — lowest priority)

### 3.3 — State Store Schema

Table: `wallet_states`

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| csp_id | UUID | Yes | No (immutable) | Primary key. CSP whose wallet this represents. |
| wallet_state | VARCHAR (ENUM) | Yes | Yes | One of 5 states: ACTIVE, HOLD, FROZEN, SETTLING, CLOSED. NOT NULL. |
| previous_state | VARCHAR (ENUM) | No | Yes | State before current transition. |
| wallet_balance | BIGINT (paise) | Yes | Yes | Total ledger balance (all credits minus all debits historically). Default 0. |
| reserved_for_settlement | BIGINT (paise) | Yes | Yes | Amount earmarked for current settlement cycle. Default 0. |
| liability_balance | BIGINT (paise) | Yes | Yes | Outstanding liability amount. Default 0. |
| current_cycle_id | VARCHAR | No | Yes | Active settlement cycle identifier. Format: `{cycle_type}:{period_start}:{period_end}`. |
| posture_state | VARCHAR | No | Yes | Last known Compensation posture state. Drives wallet state. |
| exit_reference_id | UUID | No | Yes | Set on EXIT_TRIGGER_SETTLEMENT. Exit OS state machine record. |
| exit_settlement_type | VARCHAR | No | Yes | TRANCHE_1 or TRANCHE_2. Set during exit settlement. |
| tranche_1_completed | BOOLEAN | Yes | Yes | Default false. Set true when Tranche 1 executes. |
| tranche_2_completed | BOOLEAN | Yes | Yes | Default false. Set true when Tranche 2 executes (custody confirmed or write-off). |
| tranche_2_gate_satisfied | BOOLEAN | Yes | Yes | Default false. Set true when DEVICE_WRITE_OFF_CONFIRMED arrives with satisfies_custody_gate == true (PS-B3). Must be true before TRANCHE_2 can execute (PS-B10). |
| post_exit_recoverable_due | BIGINT (paise) | No | Yes | Residual amount after forced S6 closure. Null unless P36 forced. |
| withdrawal_count_today | INTEGER | Yes | Yes | Number of withdrawals executed today. Reset daily. Default 0. |
| last_withdrawal_date | DATE | No | Yes | Date of last withdrawal. Used for daily count reset. |
| state_timestamp | TIMESTAMP WITH TIME ZONE | Yes | Yes | When current wallet_state was entered. |
| created_at | TIMESTAMP WITH TIME ZONE | Yes | No | Wallet creation time. |
| updated_at | TIMESTAMP WITH TIME ZONE | Yes | Yes | Last mutation time. |
| version | INTEGER | Yes | Yes | Optimistic lock version. Default 0. Incremented on every UPDATE. See PS-B9 optimistic locking protocol. |

Table: `deposit_ledger` (append-only)

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| ledger_entry_id | UUID | Yes | No | Primary key. System-generated. |
| csp_id | UUID | Yes | No | FK to wallet_states.csp_id. |
| entry_type | VARCHAR (ENUM) | Yes | No | INITIAL_DEPOSIT / DEVICE_ISSUED / DEVICE_RETURN_CREDIT / DAMAGE_CLAIM / LOSS_RECOVERY / SETTLEMENT_RELEASE / SECURITY_FROM_WALLET / SECURITY_PAID. |
| amount | BIGINT (paise) | Yes | No | Always positive. Direction determined by entry_type. |
| netbox_id | UUID | Conditional | No | Required for device-level entries (DEVICE_ISSUED, DEVICE_RETURN_CREDIT, DAMAGE_CLAIM, LOSS_RECOVERY). |
| condition_ref | VARCHAR | Conditional | No | Required for DAMAGE_CLAIM and LOSS_RECOVERY. References CUSTODY_CONDITION_CLASSIFIED event_id. |
| current_ledger_balance | BIGINT (paise) | Yes | No | Running deposit pool balance after this entry. |
| credited_balance | BIGINT (paise) | Yes | No | Total DEVICE_RETURN_CREDIT entries accrued. |
| claimed_balance | BIGINT (paise) | Yes | No | Total DAMAGE_CLAIM + LOSS_RECOVERY entries. |
| cash_status | VARCHAR (ENUM) | Yes | No | PENDING_SETTLEMENT / SETTLED. |
| devices_issued | INTEGER | Yes | No | Cumulative devices issued after this entry. |
| devices_returned | INTEGER | Yes | No | Cumulative devices returned after this entry. |
| devices_pending | INTEGER | Yes | No | Devices not yet returned after this entry. |
| entry_sequence | INTEGER | Yes | No | Monotonically increasing per csp_id. |
| correction_ref | INTEGER | Conditional | No | References entry_sequence of original entry being corrected. |
| source_event_id | UUID | Yes | No | Event that triggered this entry (INV-PAY-05). |
| source_event_type | VARCHAR | Yes | No | Type of source event. |
| created_at | TIMESTAMP WITH TIME ZONE | Yes | No | Entry creation timestamp. |

Table: `liability_ledger` (append-only)

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| liability_entry_id | UUID | Yes | No | Primary key. |
| csp_id | UUID | Yes | No | FK to wallet_states.csp_id. |
| liability_type | VARCHAR (ENUM) | Yes | No | CARRY_FEE_OVERFLOW / NETBOX_DAMAGE_EXCESS / NETBOX_LOSS_EXCESS / ASSET_WRITE_OFF_RESIDUAL. |
| amount | BIGINT (paise) | Yes | No | Liability amount in paise. Always positive. |
| source_event_id | UUID | Yes | No | Event that caused this liability. |
| source_event_type | VARCHAR | Yes | No | Type of source event. |
| auto_adjusted | BOOLEAN | Yes | No | Default false. True when drained by incoming credit. |
| auto_adjusted_at | TIMESTAMP WITH TIME ZONE | No | No | When auto-adjustment occurred. |
| created_at | TIMESTAMP WITH TIME ZONE | Yes | No | Entry timestamp. |

Table: `settlement_records`

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| settlement_id | UUID | Yes | No | Primary key. |
| csp_id | UUID | Yes | No | FK to wallet_states.csp_id. |
| cycle_id | VARCHAR | Yes | No | Settlement cycle identifier. |
| locked_amount | BIGINT (paise) | Yes | No | Immutable locked amount from SETTLEMENT_LOCKED. |
| entitlement_breakdown | JSONB | Yes | No | Line-item decomposition: connection_credit, excellence_bonus, intervention_support, carry_fee_debit, net_amount. |
| enforcement_posture_at_lock | VARCHAR | Yes | No | Enforcement posture snapshot at lock time. |
| settlement_status | VARCHAR (ENUM) | Yes | Yes | LOCKED / EXECUTING / COMPLETED / FAILED. |
| locked_at | TIMESTAMP WITH TIME ZONE | Yes | No | When CS locked the settlement. |
| executed_at | TIMESTAMP WITH TIME ZONE | No | Yes | When PS credited wallet. |
| created_at | TIMESTAMP WITH TIME ZONE | Yes | No | Record creation. |
| updated_at | TIMESTAMP WITH TIME ZONE | Yes | Yes | Last update. |

Table: `withdrawal_requests` (internal orchestration — request lifecycle)

> **Two-entity withdrawal model:** Withdrawal is split into request (internal orchestration) and execution (OS-governed money state). The request entity tracks CSP intent and batch queuing. The execution entity tracks actual money movement. Request entity has NO canonical events, NO wallet mutations, NO state machine. Execution entity is created ONLY when the batch processor picks up a request. Wallet debit occurs at execution INITIATED only.

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| withdrawal_request_id | UUID | Yes | No | Primary key. System-generated. |
| withdrawal_id | UUID | Yes | No | Shared link to withdrawal_executions. Set when execution is created by batch processor. Null until batch processes this request. |
| csp_id | UUID | Yes | No | FK to wallet_states.csp_id. |
| amount | BIGINT (paise) | Yes | No | Requested withdrawal amount. |
| request_status | VARCHAR (ENUM) | Yes | Yes | REQUESTED / QUEUED / REJECTED / DELAYED. These are internal orchestration states — no canonical events emitted, no wallet mutations triggered. |
| requested_at | TIMESTAMP WITH TIME ZONE | Yes | No | When CSP clicked withdraw. |
| batch_id | UUID | No | Yes | Set when request is queued for batch execution. Null until queued. |
| rejection_reason | VARCHAR | No | No | Present when request_status = REJECTED (pre-initiation rejection, e.g., insufficient balance at batch time). |
| idempotency_token | VARCHAR | Yes | No | Client-supplied unique token for request deduplication. UNIQUE constraint. |
| created_at | TIMESTAMP WITH TIME ZONE | Yes | No | Record creation. |
| updated_at | TIMESTAMP WITH TIME ZONE | Yes | Yes | Last update. |

Table: `withdrawal_executions` (OS-governed money state — execution lifecycle)

> **Rules:** Created ONLY when batch processor picks up a request from withdrawal_requests. Wallet debit occurs atomically at INITIATED. Execution follows exactly 3 states: INITIATED → COMPLETED or INITIATED → FAILED (INV-PS-17). All canonical withdrawal events (WITHDRAWAL_INITIATED, WITHDRAWAL_COMPLETED, WITHDRAWAL_FAILED) emit from this entity only.

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| withdrawal_id | UUID | Yes | No | Primary key. Shared with withdrawal_requests.withdrawal_id. |
| csp_id | UUID | Yes | No | FK to wallet_states.csp_id. |
| amount | BIGINT (paise) | Yes | No | Execution amount (copied from request at batch time). |
| execution_status | VARCHAR (ENUM) | Yes | Yes | INITIATED / COMPLETED / FAILED. Exactly 3 states (INV-PS-17). |
| reserved_amount | BIGINT (paise) | Yes | No | Amount debited from wallet at INITIATED. Equal to amount. |
| initiated_at | TIMESTAMP WITH TIME ZONE | Yes | No | When bank transfer was initiated and wallet was debited (WITHDRAWAL_INITIATED emitted). |
| completed_at | TIMESTAMP WITH TIME ZONE | No | Yes | When bank confirmed transfer complete (WITHDRAWAL_COMPLETED emitted). |
| failed_at | TIMESTAMP WITH TIME ZONE | No | Yes | When withdrawal failed (WITHDRAWAL_FAILED emitted). Wallet balance restored. |
| failure_reason | VARCHAR | No | Yes | Present when execution_status = FAILED. Enum: TIMEOUT / BANK_REJECTED / INSUFFICIENT_FUNDS_AT_RAIL / NETWORK_ERROR. |
| bank_reference | VARCHAR | No | Yes | Bank transaction reference ID. Set at INITIATED (from banking rail). |
| version | INTEGER | Yes | Yes | Optimistic lock version. Default 0. Incremented on every UPDATE. Prevents concurrent mutation of same execution record. |
| created_at | TIMESTAMP WITH TIME ZONE | Yes | No | Record creation (= initiated_at). |
| updated_at | TIMESTAMP WITH TIME ZONE | Yes | Yes | Last update. |

Table: `csp_bank_accounts`

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| bank_account_id | UUID | Yes | No | Primary key. System-generated. |
| csp_id | UUID | Yes | No | FK to wallet_states.csp_id. |
| account_holder_name | VARCHAR | Yes | No | Account holder name as registered with bank. |
| bank_name | VARCHAR | Yes | No | Bank name. |
| account_number_masked | VARCHAR | Yes | No | Masked account number (last 4 digits visible). |
| ifsc_code | VARCHAR | Yes | No | IFSC code for bank branch. |
| is_primary | BOOLEAN | Yes | Yes | Whether this is the primary withdrawal account. Default false. Only one primary per csp_id. |
| registered_by | VARCHAR | Yes | No | Service that registered this account (e.g., onboarding-svc). |
| status | VARCHAR (ENUM) | Yes | Yes | ACTIVE / DEACTIVATED. |
| created_at | TIMESTAMP WITH TIME ZONE | Yes | No | Registration timestamp. |
| updated_at | TIMESTAMP WITH TIME ZONE | Yes | Yes | Last update timestamp. |

Table: `recovery_queue` (tracks deferred recovery obligations from settlement corrections)

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| recovery_id | UUID | Yes | No | Primary key. System-generated. |
| csp_id | UUID | Yes | No | FK to wallet_states.csp_id. |
| correction_event_id | UUID | Yes | No | FK to correction event that created this recovery. Unique — one recovery per correction. |
| original_settlement_ref | UUID | Yes | No | Settlement being corrected. |
| recovery_amount | BIGINT (paise) | Yes | No | Amount to recover. Always positive. |
| recovery_status | VARCHAR (ENUM) | Yes | Yes | PENDING / RECOVERED / CANCELLED. Default PENDING. |
| recovered_at | TIMESTAMP WITH TIME ZONE | No | Yes | When recovery was executed. Null while PENDING. |
| created_at | TIMESTAMP WITH TIME ZONE | Yes | No | When recovery was queued. |
| updated_at | TIMESTAMP WITH TIME ZONE | Yes | Yes | Last update. |

> **Recovery execution:** When future credits arrive for this csp_id (via SETTLEMENT_LOCKED or COMP_INTERVENTION_SUPPORT_CREATED) and wallet_balance becomes sufficient, the liability auto-adjustment step checks recovery_queue for PENDING entries. If wallet_balance >= recovery_amount, debit wallet and transition recovery_status to RECOVERED. Recovery is automatic — no manual intervention. CANCELLED status is used only if the correction itself is reversed (not currently supported in v1).

**Row-level audit trigger:** Yes — `wallet_states` is the state machine root entity. All mutations logged to `wallet_audit_log`.

### 3.4 — Parameter Bindings

| P-number | Name | Type | Default | Owner (OS) | Used in (spec section) | Description |
|---|---|---|---|---|---|---|
| P158 | PA_SETTLEMENT_RESERVE_MODE | Enum (PROVISIONAL / STRICT) | PROVISIONAL | Payment OS | §3.2 WT-6, §5 SETTLEMENT_LOCKED handler | Settlement reserve mode. v1 implements PROVISIONAL only. PROVISIONAL = reserve on SETTLEMENT_LOCKED. STRICT = continuous reservation (v2). |
| P175 | PA_WITHDRAWAL_DAYS | List of DayOfWeek | [TUESDAY, FRIDAY] | Payment OS | §6 WITHDRAW_REQUEST guard, INV-PS-16 | Fixed days of week when withdrawals are permitted. |
| P176 | PA_MAX_WITHDRAWALS_PER_DAY | Integer | 1 | Payment OS | §6 WITHDRAW_REQUEST guard | Maximum withdrawal transactions per CSP per withdrawal day. Minimum value: 1. |
| P192 | PA_WITHDRAWAL_TIMEOUT | Duration (ISO-8601) | PT48H | Payment OS | §6 withdrawal lifecycle, INV-PS-19 | Maximum duration a withdrawal may remain in INITIATED state before auto-transitioning to FAILED. Default 48 hours. |

**External reads:** None — PS does not consume parameters owned by other OSes. P36 (exit max settlement window) is consumed via EXIT_TRIGGER_SETTLEMENT event payload from XS, not read from config.

---

## §4 — Event Emission Rules

> **CANONICAL vs INTERNAL:** Events classified below. CANONICAL events use replayAwareOutbox.schedule() and route through HttpRoutingPublisher after commit. INTERNAL events use @EventListener for in-process decoupling — they must never enter outbox_records or route through HttpRoutingPublisher.

### Event: DEPOSIT_BALANCE_UPDATED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** (re-processing reconstructs deposit ledger, no external side effects) |
| Authorised emitter | PS (this service) — confirmed against ESR Event Authority Registry |
| Java record name | DepositBalanceUpdated |
| Trigger condition | Any deposit ledger entry is created: INITIAL_DEPOSIT, DEVICE_ISSUED, DEVICE_RETURN_CREDIT, DAMAGE_CLAIM, LOSS_RECOVERY, SETTLEMENT_RELEASE, SECURITY_FROM_WALLET. One event per entry per INV-PS-08. |
| Idempotency key | cspId + entrySequence |
| Emit timing | TRANSACTIONAL — replayAwareOutbox.schedule() called inside @Transactional, atomic with deposit_ledger INSERT. |
| Routing targets (assertion) | projection layer (non-required). Per Routing Registry v1.10: no required downstream consumers. |

**Payload fields (Java record fields — camelCase):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by this service at publication time |
| aggregateType | String | Yes | "CSP" |
| cspId | UUID | Yes | CSP whose deposit ledger is updated |
| entryType | Enum: INITIAL_DEPOSIT / DEVICE_ISSUED / DEVICE_RETURN_CREDIT / DAMAGE_CLAIM / LOSS_RECOVERY / SETTLEMENT_RELEASE / SECURITY_FROM_WALLET / SECURITY_PAID | Yes | Must be in enum |
| amount | Integer (paise) | Yes | Always positive. Direction determined by entryType. Must be > 0. |
| netboxId | UUID | Conditional | Required for DEVICE_ISSUED, DEVICE_RETURN_CREDIT, DAMAGE_CLAIM, LOSS_RECOVERY. Absent for INITIAL_DEPOSIT, SETTLEMENT_RELEASE. |
| conditionRef | String | Conditional | Required for DAMAGE_CLAIM and LOSS_RECOVERY. References CUSTODY_CONDITION_CLASSIFIED event_id. |
| currentLedgerBalance | Integer (paise) | Yes | Running deposit pool balance after this entry. Must be >= 0. |
| creditedBalance | Integer (paise) | Yes | Total DEVICE_RETURN_CREDIT entries accrued — locked until F&F. |
| claimedBalance | Integer (paise) | Yes | Total DAMAGE_CLAIM + LOSS_RECOVERY entries. |
| cashStatus | Enum: PENDING_SETTLEMENT / SETTLED | Yes | PENDING_SETTLEMENT for credits during active tenure. SETTLED only when payout executed. |
| devicesIssued | Integer | Yes | Cumulative devices issued. Must be >= 0. |
| devicesReturned | Integer | Yes | Cumulative devices returned in good condition. Must be >= 0. |
| devicesPending | Integer | Yes | Devices not yet returned. Must be >= 0. |
| entrySequence | Integer | Yes | Monotonically increasing per cspId. Must be > previous entry_sequence. |
| correctionRef | Integer | Conditional | Required when correcting a prior entry. References entrySequence of original. |
| actor | String | Yes | From MDC — who/what triggered this |
| correlationId | String | Yes | From MDC — MDC.get("correlationId") per CEF v2.0 §9. NOT traceId. |
| causationId | String | No | eventId of inbound event that caused this publication |
| occurredAt | Instant | Yes | Publication timestamp |

**Routing prohibition:** DEPOSIT_BALANCE_UPDATED has only projection layer (non-required) as consumer per Routing Registry v1.10. No required downstream service depends on it.

**Validation failures — publication must be rejected if:**
- amount <= 0 -> reject with ERR_INVALID_PAYLOAD
- currentLedgerBalance < 0 after debit -> reject
- netboxId absent for DEVICE_ISSUED/DEVICE_RETURN_CREDIT/DAMAGE_CLAIM/LOSS_RECOVERY -> reject
- conditionRef absent for DAMAGE_CLAIM/LOSS_RECOVERY -> reject
- cashStatus = SETTLED on non-SETTLEMENT_RELEASE entry -> reject
- entrySequence not monotonically increasing per cspId -> reject

---

### Event: SETTLEMENT_EXECUTION_COMPLETE

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **SIDE-EFFECT-SENSITIVE** (downstream XS/CS may trigger irreversible exit finalization or compensation closure) |
| Authorised emitter | PS (this service) — confirmed against ESR Event Authority Registry |
| Java record name | SettlementExecutionComplete |
| Trigger condition | All settlement tranches complete (Tranche 1 + Tranche 2 both done) OR P36 forced closure fires. Emitted once per settlementId — exactly once. |
| Idempotency key | cspId + settlementId |
| Emit timing | TRANSACTIONAL — replayAwareOutbox.schedule() called inside @Transactional, atomic with wallet_states SETTLING -> CLOSED transition (WT-9). |
| Routing targets (assertion) | XS (required), CS (required), projection layer (non-required). Per Routing Registry: XS needs settlement outcome for exit finalization; CS needs it for compensation closure. |

**Payload fields (Java record fields — camelCase):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by this service at publication time |
| aggregateType | String | Yes | "CSP" |
| cspId | UUID | Yes | CSP whose settlement completed |
| settlementId | UUID | Yes | Settlement record identifier. Must exist in settlement_records. |
| exitFinancialStatus | Enum: CLEAN / RESIDUAL_DUE / WRITTEN_OFF | Yes | CLEAN = all balances resolved to zero. RESIDUAL_DUE = post_exit_recoverable_due > 0. WRITTEN_OFF = residual explicitly written off. |
| settledAmount | Integer (paise) | Yes | Total amount settled across all tranches. Must be >= 0. |
| residualAmount | Integer (paise) | Yes | Unresolved amount after settlement. 0 if CLEAN. > 0 if RESIDUAL_DUE. |
| completedAt | Instant | Yes | Timestamp when settlement execution completed |
| actor | String | Yes | From MDC — who/what triggered this |
| correlationId | String | Yes | From MDC — MDC.get("correlationId") per CEF v2.0 §9. NOT traceId. |
| causationId | String | No | eventId of inbound event that caused this publication (EXIT_TRIGGER_SETTLEMENT) |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures — publication must be rejected if:**
- settlementId does not exist in settlement_records -> reject with ERR_INVALID_PAYLOAD
- exitFinancialStatus not in (CLEAN, RESIDUAL_DUE, WRITTEN_OFF) -> reject
- settledAmount < 0 -> reject
- residualAmount < 0 -> reject
- residualAmount > 0 but exitFinancialStatus = CLEAN -> reject (inconsistent)
- Duplicate: cspId + settlementId already emitted -> silently skip, LOG_DUPLICATE_PUBLICATION_SUPPRESSED

---

### Event: LIABILITY_AUTO_ADJUSTED (PS-B11)

| Field | Value |
|---|---|
| Classification | **INTERNAL** (in-process decoupling only — must NOT route through HttpRoutingPublisher) |
| Replay safety | **REPLAY-SAFE** (audit trail only, no downstream side effects) |
| Authorised emitter | PS (this service) — internal event, not ESR-registered |
| Java record name | LiabilityAutoAdjusted |
| Trigger condition | Emitted after every liability auto-adjustment in §5 handlers (SETTLEMENT_LOCKED, COMP_INTERVENTION_SUPPORT_CREATED, EXIT_TRIGGER_SETTLEMENT). One event per auto-adjustment execution where liability_balance is reduced by incoming credit. |
| Idempotency key | cspId + sourceCreditEventId |
| Emit timing | TRANSACTIONAL — emitted via @EventListener (Spring in-process) inside @Transactional, atomic with liability_ledger and wallet_states mutation. Must NOT use replayAwareOutbox.schedule() — INTERNAL events do not enter outbox_records (CEF v2.0 §7). |
| Routing targets (assertion) | NONE. Internal audit event only. No HttpRoutingPublisher dispatch. |

**Payload fields (Java record fields — camelCase):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by this service at publication time |
| aggregateType | String | Yes | "CSP" |
| cspId | UUID | Yes | CSP whose liability was auto-adjusted |
| sourceCreditEventId | UUID | Yes | event_id of the inbound credit event that triggered this auto-adjustment |
| adjustedAmount | Integer (paise) | Yes | Amount drained from liability. Must be > 0. |
| liabilityBefore | Integer (paise) | Yes | liability_balance before this adjustment. Must be >= adjustedAmount. |
| liabilityAfter | Integer (paise) | Yes | liability_balance after this adjustment. Must be >= 0. Must equal liabilityBefore - adjustedAmount. |
| adjustedAt | Instant | Yes | Timestamp of adjustment |
| actor | String | Yes | From MDC — who/what triggered this |
| correlationId | String | Yes | From MDC — MDC.get("correlationId") per CEF v2.0 §9. NOT traceId. |
| causationId | String | No | eventId of inbound event that caused this publication |
| occurredAt | Instant | Yes | Publication timestamp |

**Routing prohibition:** LIABILITY_AUTO_ADJUSTED is INTERNAL. Must NOT be dispatched via HttpRoutingPublisher. Must NOT appear in Routing Registry. Used for in-process audit trail and wallet_audit_log enrichment only.

---

### Event: WITHDRAWAL_INITIATED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **SIDE-EFFECT-SENSITIVE** (bank transfer has been initiated — replaying could trigger duplicate bank transfers if downstream does not dedup) |
| Authorised emitter | PS (this service) — confirmed against ESR Event Authority Registry |
| Java record name | WithdrawalInitiated |
| Trigger condition | Batch processor creates withdrawal_executions record and initiates bank transfer. Emitted at execution INITIATED — NOT at request REQUESTED. Emitted atomically with bank transfer initiation and wallet debit. One event per withdrawal_id per INV-PS-18. |
| Idempotency key | cspId + withdrawalId |
| Emit timing | TRANSACTIONAL — replayAwareOutbox.schedule() called inside @Transactional, atomic with withdrawal_executions creation (execution_status = INITIATED), wallet debit, and bank transfer dispatch (INV-PS-18). |
| Routing targets (assertion) | projection layer (non-required). Per Routing Registry v1.10: no required downstream consumers. |

**Payload fields (Java record fields — camelCase):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by this service at publication time |
| aggregateType | String | Yes | "CSP" |
| cspId | UUID | Yes | CSP whose withdrawal was initiated |
| withdrawalId | UUID | Yes | References withdrawal_executions.withdrawal_id |
| requestId | UUID | Yes | References withdrawal_requests.withdrawal_request_id that originated this execution |
| amount | Integer (paise) | Yes | Withdrawal amount. Must be > 0. |
| bankReference | String | Yes | Bank transaction reference ID |
| initiatedAt | Instant | Yes | When bank transfer was initiated and wallet was debited |
| actor | String | Yes | From MDC — who/what triggered this |
| correlationId | String | Yes | From MDC — MDC.get("correlationId") per CEF v2.0 §9. NOT traceId. |
| causationId | String | No | eventId of WITHDRAW_REQUEST command that caused this |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures — publication must be rejected if:**
- amount <= 0 -> reject with ERR_INVALID_PAYLOAD
- withdrawalId does not exist in withdrawal_executions -> reject
- bankReference is null or empty -> reject
- Duplicate: cspId + withdrawalId already emitted -> silently skip, LOG_DUPLICATE_PUBLICATION_SUPPRESSED

---

### Event: WITHDRAWAL_COMPLETED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** (bank transfer already complete — event is notification of completed state, no further side effects) |
| Authorised emitter | PS (this service) — confirmed against ESR Event Authority Registry |
| Java record name | WithdrawalCompleted |
| Trigger condition | Bank callback confirms successful transfer for an INITIATED execution. Emitted atomically with withdrawal_executions execution_status = COMPLETED transition (INV-PS-17). |
| Idempotency key | cspId + withdrawalId |
| Emit timing | TRANSACTIONAL — replayAwareOutbox.schedule() called inside @Transactional, atomic with withdrawal_executions execution_status = COMPLETED. |
| Routing targets (assertion) | Notification Service (required), projection layer (non-required). Per Routing Registry v1.10: Notification Service sends CSP confirmation. |

**Payload fields (Java record fields — camelCase):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by this service at publication time |
| aggregateType | String | Yes | "CSP" |
| cspId | UUID | Yes | CSP whose withdrawal completed |
| withdrawalId | UUID | Yes | References withdrawal_executions.withdrawal_id |
| amount | Integer (paise) | Yes | Withdrawal amount. Must be > 0. |
| bankReference | String | Yes | Bank transaction reference ID |
| completedAt | Instant | Yes | When bank confirmed transfer complete |
| actor | String | Yes | From MDC — who/what triggered this |
| correlationId | String | Yes | From MDC — MDC.get("correlationId") per CEF v2.0 §9. NOT traceId. |
| causationId | String | No | eventId of WITHDRAWAL_INITIATED that preceded this |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures — publication must be rejected if:**
- amount <= 0 -> reject with ERR_INVALID_PAYLOAD
- withdrawalId does not exist in withdrawal_executions -> reject
- withdrawal_executions execution_status is not INITIATED -> reject (INV-PS-17)
- Duplicate: cspId + withdrawalId already emitted as COMPLETED -> silently skip, LOG_DUPLICATE_PUBLICATION_SUPPRESSED

---

### Event: WITHDRAWAL_FAILED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** (failure is terminal — no further side effects, wallet balance already restored) |
| Authorised emitter | PS (this service) — confirmed against ESR Event Authority Registry |
| Java record name | WithdrawalFailed |
| Trigger condition | Bank callback reports failure, OR P192 timeout expires for an INITIATED execution. Emitted atomically with withdrawal_executions execution_status = FAILED transition and wallet balance restoration (INV-PS-17). On FAILED: wallet_balance += reserved_amount (funds returned to available balance). |
| Idempotency key | cspId + withdrawalId |
| Emit timing | TRANSACTIONAL — replayAwareOutbox.schedule() called inside @Transactional, atomic with withdrawal_executions execution_status = FAILED and wallet_balance restoration. |
| Routing targets (assertion) | Notification Service (required), projection layer (non-required). Per Routing Registry v1.10: Notification Service sends CSP failure notification. |

**Payload fields (Java record fields — camelCase):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by this service at publication time |
| aggregateType | String | Yes | "CSP" |
| cspId | UUID | Yes | CSP whose withdrawal failed |
| withdrawalId | UUID | Yes | References withdrawal_executions.withdrawal_id |
| amount | Integer (paise) | Yes | Withdrawal amount that was attempted. Must be > 0. |
| failureReason | Enum: TIMEOUT / BANK_REJECTED / INSUFFICIENT_FUNDS_AT_RAIL / NETWORK_ERROR | Yes | Must be valid enum |
| bankAccountMasked | String | Yes | Masked bank account (last 4 digits) |
| bankReference | String | Conditional | Bank transaction reference ID. Present if bank issued a reference before failure. |
| failedAt | Instant | Yes | When failure was confirmed |
| walletBalanceRestored | Boolean | Yes | True if wallet_balance was restored (funds returned). Always true for FAILED. |
| actor | String | Yes | From MDC — who/what triggered this |
| correlationId | String | Yes | From MDC — MDC.get("correlationId") per CEF v2.0 §9. NOT traceId. |
| causationId | String | No | eventId of WITHDRAWAL_INITIATED that preceded this |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures — publication must be rejected if:**
- amount <= 0 -> reject with ERR_INVALID_PAYLOAD
- withdrawalId does not exist in withdrawal_executions -> reject
- withdrawal_executions execution_status is not INITIATED -> reject (INV-PS-17)
- failureReason not in valid enum -> reject
- Duplicate: cspId + withdrawalId already emitted as FAILED -> silently skip, LOG_DUPLICATE_PUBLICATION_SUPPRESSED

---

### Event: ASSET_LIABILITY_SETTLED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** (settlement is terminal — re-processing reconstructs state, no external side effects) |
| Authorised emitter | PS (this service) — confirmed against ESR Event Authority Registry |
| Java record name | AssetLiabilitySettled |
| Trigger condition | Device write-off settlement completes: deposit applied toward liability, residual recorded. Emitted after DEVICE_WRITE_OFF_CONFIRMED processing when asset liability is resolved. |
| Idempotency key | cspId + netboxId |
| Emit timing | TRANSACTIONAL — replayAwareOutbox.schedule() called inside @Transactional, atomic with liability resolution. |
| Routing targets (assertion) | projection layer (non-required). Per Routing Registry v1.10: no required downstream consumers. |

**Payload fields (Java record fields — camelCase):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by this service at publication time |
| aggregateType | String | Yes | "CSP" |
| cspId | UUID | Yes | CSP whose asset liability was settled |
| netboxId | UUID | Yes | Device whose liability was settled |
| settlementType | Enum: WRITE_OFF | Yes | Type of settlement |
| depositApplied | Integer (paise) | Yes | Deposit amount applied toward settlement. Must be >= 0. |
| residualDue | Integer (paise) | Yes | Residual amount still due after deposit application. Must be >= 0. |
| settledAt | Instant | Yes | Timestamp when liability was settled |
| actor | String | Yes | From MDC — who/what triggered this |
| correlationId | String | Yes | From MDC — MDC.get("correlationId") per CEF v2.0 §9. NOT traceId. |
| causationId | String | No | eventId of DEVICE_WRITE_OFF_CONFIRMED that caused this |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures — publication must be rejected if:**
- depositApplied < 0 -> reject with ERR_INVALID_PAYLOAD
- residualDue < 0 -> reject
- netboxId is null -> reject
- settlementType not in enum -> reject
- Duplicate: cspId + netboxId already emitted -> silently skip, LOG_DUPLICATE_PUBLICATION_SUPPRESSED

**Routing prohibition:** ASSET_LIABILITY_SETTLED has only projection layer (non-required) as consumer per Routing Registry v1.10. No required downstream service depends on it.

---

## §4.6 — Cross-Ledger Transfer Logic

> **Purpose:** Enables CSPs to transfer funds from wallet balance to security deposit balance. This supports the use case where a CSP wants to top up their security deposit from available earnings.

**Transfer direction:** Wallet → Security Deposit only. Reverse direction (deposit → wallet) is not permitted outside of exit settlement.

**Gate conditions (all must be true):**
1. wallet_state = ACTIVE (INV-PS-20). Transfer blocked in HOLD, FROZEN, SETTLING, CLOSED.
2. Transfer amount > 0.
3. Transfer amount <= AVAILABLE_BALANCE (WALLET_BALANCE - RESERVED_FOR_SETTLEMENT).
4. CSP has an active deposit ledger (deposit_ledger entries exist for this csp_id).

**Atomicity requirement (INV-PS-20):** Both the wallet debit and the deposit credit must execute within the same @Transactional boundary. No intermediate commit is permitted. If either write fails, both roll back.

**Ledger entries produced:**
- **Wallet side:** Debit of transfer amount from wallet_balance. Entry type = NETBOX_SECURITY_DEDUCTION. Source signal = CROSS_LEDGER_TRANSFER command.
- **Deposit side:** New deposit_ledger entry with entry_type = SECURITY_FROM_WALLET. Amount = transfer amount. cash_status = PENDING_SETTLEMENT (follows standard deposit cash status rules).

**Events emitted:**
- DEPOSIT_BALANCE_UPDATED with entry_type = SECURITY_FROM_WALLET (per INV-PS-08 — every deposit mutation emits this event).

**OS-defined entry type names (no invented names permitted):** SECURITY_PAID, SECURITY_FROM_WALLET, NETBOX_SECURITY_DEDUCTION, FPV_DEDUCTION, FPV_RELEASED. For cross-ledger transfer: deposit credit = SECURITY_FROM_WALLET, wallet debit = NETBOX_SECURITY_DEDUCTION.

**Updated deposit_ledger entry_type enum:** INITIAL_DEPOSIT / DEVICE_ISSUED / DEVICE_RETURN_CREDIT / DAMAGE_CLAIM / LOSS_RECOVERY / SETTLEMENT_RELEASE / SECURITY_FROM_WALLET / SECURITY_PAID.

**Command endpoint:** POST /payment/cross-ledger-transfer (CSP App via API Gateway). Input: csp_id (UUID), amount (Integer, paise). Returns 200 + transfer confirmation with updated wallet_balance and deposit_ledger_balance.

**Idempotency:** csp_id + amount + date + sequence_number. Prevents duplicate transfers.

**Failure handling:**
- wallet_state != ACTIVE -> 422 + LOG_CROSS_LEDGER_TRANSFER_STATE_INVALID
- Insufficient available balance -> 422 + LOG_INSUFFICIENT_AVAILABLE_BALANCE
- No deposit ledger -> 422 + LOG_NO_DEPOSIT_LEDGER
- DB failure -> 500 + full rollback (atomicity guarantee)

---

## §5 — Event Consumption Rules

> **All handlers in this section execute under the §2D lifecycle pipeline. This section defines only business logic — guards, state mutations, events emitted. Execution flow (ordering, idempotency, auth, replay, outbox, dispatch) is governed by §2D and CEF v2.0. Do not re-implement execution mechanics in handler code — they are provided by the shared infrastructure (CorrelationFilter, EventOrderingBuffer, PrecedenceResolver, ReplayAwareOutbox, WiomOutboxContextProvider).**

> **State derivation principle:** For SEQUENCE-DEPENDENT handlers, the entity must be in the expected state before processing. Out-of-order -> reject (422). For TRUTH-DERIVED handlers, current state must be recomputed from store and external signals; event arrival order must not be assumed.

> **AGENT RULE:** Implement an HTTP endpoint for every event listed. For HTTP calls received that do not map to a listed endpoint: return 404. Log UNLISTED_EVENT_RECEIVED.

> **OPTIMISTIC LOCKING PROTOCOL (PS-B9):** ALL handlers in §5 that mutate `wallet_states` must follow this protocol. Every handler reads wallet_states with the current `version`. On UPDATE, include `WHERE version = :readVersion`. If 0 rows updated, throw `OptimisticLockingFailureException` and retry: re-read fresh state, recompute, re-attempt. Max 3 retries. On retry exhaustion, return 503 + LOG_PS_OPTIMISTIC_LOCK_EXHAUSTED. No cached intermediates during retry — every retry cycle re-reads the full current state and recomputes the mutation from scratch.
>
> **TRANSACTION BOUNDARY:** Every handler executes within a single `@Transactional` boundary. The idempotency check (processed_events INSERT), state mutation (wallet_states UPDATE with version check), ledger entry (INSERT), and event scheduling (outbox_records INSERT via replayAwareOutbox.schedule()) all commit or roll back atomically. No partial commits. On optimistic lock retry, the entire transaction is re-executed from scratch — processed_events row from the failed attempt is rolled back, so the retry is not blocked by a stale idempotency entry. namastack-outbox dispatches events AFTER commit via @OutboxEventHandler — dispatch is eventual but guaranteed.
>
> **LATE EVENT HTTP 200 RULE (CEF v2.0 §1.3):** When the ordering buffer rejects a late event (event_timestamp < last_processed_timestamp), the handler MUST return HTTP 200 for routed events. namastack-outbox interprets non-200 as delivery failure and retries indefinitely. A late event is intentionally rejected, not a delivery failure. Returning 4xx would cause infinite retry of a permanently stale event.

### Consumed event: SETTLEMENT_LOCKED

| Field | Value |
|---|---|
| Published by | CS (compensation-svc) |
| HTTP endpoint | POST /payment/settlement-locked |
| State derivation | SEQUENCE-DEPENDENT (requires non-SETTLING, non-CLOSED state; must not already have this cycleId locked) |
| Authorization | ServiceAuthorizationFilter verifies caller is compensation-svc via Permit.io. Unauthorized caller -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must exist in wallet_states. cycleId must not already exist in settlement_records (no duplicate cycle). locked_amount must be >= 0. entitlement_breakdown must be non-null with all components present. enforcement_posture_at_lock must be non-null. |
| Action on receipt | (1) Create settlement_records entry with status LOCKED. (2) Atomically set reserved_for_settlement = locked_amount on wallet_states (INV-PS-12). (3) Credit wallet_balance with net settlement amount. (4) Execute liability auto-adjustment: if liability_balance > 0, debit wallet against liability until liability = 0 or wallet = 0 (INV-PAY-02). (5) Update current_cycle_id. |
| Guard condition | wallet_state NOT in (CLOSED). cycleId not already processed. |
| Guard failure behavior | If CLOSED -> return 200 (idempotent — settlement after exit). If cycleId already processed -> return 200 (idempotent). If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. |
| Idempotency check | processed_events check using (event_id, partition_key) where partition_key = csp_id. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in CS retries per configured policy if non-2xx. PS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("SETTLEMENT_LOCKED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("compensation-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| csp_id | UUID | Yes |
| cycleId | String | Yes |
| locked_amount | Integer (paise) | Yes |
| locked_at | ISO-8601 UTC | Yes |
| entitlement_breakdown | Object | Yes |
| enforcement_posture_at_lock | String | Yes |

---

### Consumed event: COMP_INTERVENTION_SUPPORT_CREATED

| Field | Value |
|---|---|
| Published by | CS (compensation-svc) |
| HTTP endpoint | POST /payment/intervention-support-created |
| State derivation | TRUTH-DERIVED (credit applies regardless of wallet state — credits flow in all states per OS §4.1) |
| Authorization | ServiceAuthorizationFilter verifies caller is compensation-svc via Permit.io. Unauthorized caller -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must exist in wallet_states. intervention_id must be non-null. amount must be > 0. type must be "INTERVENTION_SUPPORT". |
| Action on receipt | (1) Credit wallet_balance by amount. (2) Execute liability auto-adjustment: if liability_balance > 0, apply incoming credit against liability first (100% until liability = 0 per OS §5.1). (3) No wallet state transition — this is a wallet credit only. |
| Guard condition | csp_id exists in wallet_states. wallet_state NOT in (CLOSED). |
| Guard failure behavior | If CLOSED -> return 200 (no-op, LOG_CREDIT_AFTER_EXIT_DISCARDED). If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. |
| Idempotency check | processed_events check using (event_id, partition_key) where partition_key = csp_id. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in CS retries per configured policy. PS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("COMP_INTERVENTION_SUPPORT_CREATED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("compensation-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| intervention_id | UUID | Yes |
| csp_id | UUID | Yes |
| amount | Integer (paise) | Yes |
| type | String ("INTERVENTION_SUPPORT") | Yes |
| created_at | ISO-8601 UTC | Yes |

---

### Consumed event: EXIT_TRIGGER_SETTLEMENT

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /payment/exit-trigger-settlement |
| State derivation | SEQUENCE-DEPENDENT (requires non-terminal state) |
| Authorization | ServiceAuthorizationFilter verifies caller is exit-svc via Permit.io. Unauthorized caller -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must exist in wallet_states. exit_state must be S5. settlement_type must be TRANCHE_1 or TRANCHE_2. trigger_reference_id must be valid UUID. |
| Action on receipt | **TRANCHE_1:** (1) Transition wallet_state to SETTLING (WT-6/7/8). (2) Execute final liability auto-adjustment against wallet_balance. (3) Record exit_reference_id and exit_settlement_type. (4) Calculate Tranche 1 = wallet_balance post final auto-adjust. (5) Set tranche_1_completed = true. (6) **Do NOT emit SETTLEMENT_EXECUTION_COMPLETE at Tranche 1.** PS may emit PS_TRANCHE_1_COMPLETE as INTERNAL event for audit trail. This is NOT routed externally — it is not an ESR-registered event and must NOT be dispatched via HttpRoutingPublisher. **TRANCHE_2:** (1) Verify Tranche 1 already completed. (2) Process deposit settlement. (3) Net deposit balance = credited_balance - claimed_balance. (4) Set tranche_2_completed = true. (5) Both tranches now complete: transition SETTLING -> CLOSED (WT-9). Emit DEPOSIT_BALANCE_UPDATED(SETTLEMENT_RELEASE). Emit exactly one SETTLEMENT_EXECUTION_COMPLETE with final exitFinancialStatus (CLEAN / RESIDUAL_DUE / WRITTEN_OFF). **Forced S6 (P36):** If settlement not fully complete, record post_exit_recoverable_due. Transition to CLOSED. Emit exactly one SETTLEMENT_EXECUTION_COMPLETE with exitFinancialStatus = RESIDUAL_DUE (PS-B8: P36 forced closure MUST still emit the Fact — XS and CS depend on it per ESR consumer contract). **SETTLEMENT_EXECUTION_COMPLETE terminal-only rule:** This event emits ONLY when (a) ALL tranches complete (both tranche_1 + tranche_2 done), OR (b) forced closure (P36 timeout). Never at Tranche 1 alone. Never mid-process. |
| Guard condition | wallet_state NOT in (CLOSED). For TRANCHE_2: tranche_1_completed must be true. **(PS-B10) For TRANCHE_2: tranche_2_gate_satisfied must be true.** |
| Guard failure behavior | If CLOSED -> return 200 (idempotent). If TRANCHE_2 but tranche_1 not complete -> return 422 + LOG_TRANCHE_ORDER_VIOLATION. **(PS-B10) If TRANCHE_2 but tranche_2_gate_satisfied == false -> return 422 + LOG_TRANCHE2_CUSTODY_GATE_NOT_SATISFIED.** If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. |
| Idempotency check | processed_events check using (event_id, partition_key) where partition_key = csp_id. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. Additional business guard: settlementType not already processed for this csp_id. |
| Retry behavior | namastack-outbox in XS retries per configured policy. PS must be idempotent. COMMAND class: per EC-05, discard on replay if settlement Fact already exists. **EC-05 "Fact exists" definition (PS-B8):** A SETTLEMENT_EXECUTION_COMPLETE record exists in outbox_records (or has been dispatched) for this csp_id. Concretely: if settlement_records contains an entry for this csp_id with status IN (TRANCHE_1_COMPLETE, TRANCHE_2_COMPLETE, FORCED_CLOSED), the Fact has been emitted and replay must discard. |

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

---

### Consumed event: DEVICE_WRITE_OFF_CONFIRMED

| Field | Value |
|---|---|
| Published by | ACS (custody-svc) |
| HTTP endpoint | POST /payment/device-write-off-confirmed |
| State derivation | TRUTH-DERIVED (write-off can arrive during any non-terminal state; PS records deposit impact and liability regardless of wallet state) |
| Authorization | ServiceAuthorizationFilter verifies caller is custody-svc via Permit.io. Unauthorized caller -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must exist in wallet_states. netbox_id must be non-null. total_liability must be >= 0. deposit_forfeited must be >= 0 and <= total_liability. confirmed_at must be non-null. |
| Action on receipt | (1) Reduce deposit ledger balance by deposit_forfeited. Emit DEPOSIT_BALANCE_UPDATED with entry_type context based on write-off. (2) If residual > 0: record residual as liability (liability_type = ASSET_WRITE_OFF_RESIDUAL). (3) **(PS-B3) Custody gate from payload:** If `satisfies_custody_gate == true` AND wallet is SETTLING: set tranche_2_gate_satisfied for this device. PS does not infer gate satisfaction — it consumes the explicit boolean from ACS event payload. If `satisfies_custody_gate == false`: no custody gate action regardless of wallet state. (4) Carry fee accrual stops — ACS has already stopped at write-off (informational). |
| Guard condition | csp_id exists. wallet_state NOT in (CLOSED). |
| Guard failure behavior | If CLOSED -> return 200 (idempotent — write-off after exit). If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. |
| Idempotency check | processed_events check using (event_id, partition_key) where partition_key = csp_id. Note: ESR defines entity_scope = "asset" and partition_key = netbox_id for this event at the producer side. PS re-keys to csp_id on the consumer side because PS ordering and state are per-CSP, not per-device. This is a deliberate consumer-side partition normalization. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in ACS retries per configured policy. PS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("DEVICE_WRITE_OFF_CONFIRMED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("custody-svc") | Yes |
| entity_scope | String ("asset") | Yes |
| entity_id | UUID (netbox_id) | Yes |
| partition_key | String (netbox_id) | Yes |
| netbox_id | UUID | Yes |
| csp_id | UUID | Yes |
| accrued_carry_fee | Integer (paise) | Yes |
| carry_fee_cap | Integer (paise) | Yes |
| device_value | Integer (paise) | Yes |
| total_liability | Integer (paise) | Yes |
| deposit_forfeited | Integer (paise) | Yes |
| residual | Integer (paise) | Yes |
| satisfies_custody_gate | Boolean | Yes |
| confirmed_at | ISO-8601 UTC | Yes |

---

### Consumed event: CUSTODY_CARRY_FEE_ACCRUED

| Field | Value |
|---|---|
| Published by | ACS (custody-svc) |
| HTTP endpoint | POST /payment/custody-carry-fee |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies custody-svc via Permit.io. |
| Semantic validation | csp_id must exist in wallet store. total_accrual_units >= 0. cycle_start < cycle_end. |
| Action on receipt | Record carry fee debit line item in wallet ledger. Amount = total_accrual_units × RC-03 rate. Deduct from WALLET_BALANCE. **Locked cycle guard (PS-B7):** If csp_id has a settlement_records entry with status = LOCKED for a cycle overlapping [cycle_start, cycle_end], reject carry fee for the locked portion — forward to next cycle per ESR late-arrival rule. |
| Guard condition | Wallet state != CLOSED. |
| Guard failure behavior | If CLOSED: return 200 (no-op, settlement complete). Log LOG_CARRY_FEE_POST_CLOSE. |
| Idempotency check | processed_events: (event_id, partition_key) where partition_key = csp_id. Duplicate → return 200 + DUPLICATE_EVENT_DISCARDED. |

**Inbound payload fields (from ESR):**

| Field | Type | Required |
|---|---|---|
| csp_id | UUID | Yes |
| total_accrual_units | Integer | Yes |
| idle_device_count | Integer | Yes |
| cycle_start | ISO-8601 UTC | Yes |
| cycle_end | ISO-8601 UTC | Yes |
| drill_down_ref | String | Yes |

---

### Consumed event: CUSTODY_STATE_CHANGED

| Field | Value |
|---|---|
| Published by | ACS (custody-svc) |
| HTTP endpoint | POST /payment/custody-state-changed |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies custody-svc via Permit.io. |
| Semantic validation | netboxId must be non-null. cspId must exist. newState must be valid enum. |
| Action on receipt | PS acts only on transitions with deposit impact. Valid (newState, transitionReason) pairs: (1) RETURNED + HANDOVER_CONFIRMED → create DEVICE_RETURN_CREDIT deposit ledger entry per RC-04 (FUNCTIONAL return factor). (2) All other (newState, transitionReason) pairs → return 200 (no-op). Per ESR, transitionReason enum: INSTALLATION_CONFIRMED, CUSTOMER_DEACTIVATED, RETRIEVAL_INITIATED, HANDOVER_CONFIRMED, LOSS_DECLARED, RETRIEVAL_TIMEOUT, DAMAGE_CONFIRMED, WRITEOFF_CONFIRMED, REASSIGNMENT_RECORDED. PS only processes HANDOVER_CONFIRMED; DAMAGE_CONFIRMED and LOSS_DECLARED are handled via CUSTODY_CONDITION_CLASSIFIED; WRITEOFF_CONFIRMED via DEVICE_WRITE_OFF_CONFIRMED. **Locked cycle guard (PS-B7):** If settlement for this csp_id is LOCKED, return credit is applied to next cycle. |
| Guard condition | Wallet state != CLOSED. newState = RETURNED AND transitionReason = HANDOVER_CONFIRMED. |
| Guard failure behavior | If CLOSED: return 200 (no-op). Log LOG_CUSTODY_STATE_POST_CLOSE. If newState/transitionReason not in valid deposit-impact pairs: return 200 (no-op). Log LOG_CUSTODY_STATE_NO_ACTION. |
| Idempotency check | processed_events: (event_id, partition_key) where partition_key = csp_id. Duplicate → return 200 + DUPLICATE_EVENT_DISCARDED. |

**Inbound payload fields (from ESR):**

| Field | Type | Required |
|---|---|---|
| netboxId | UUID | Yes |
| cspId | UUID | Yes |
| previousState | Enum | Yes |
| newState | Enum | Yes |
| transitionReason | Enum | Yes |
| idleDays | Integer | Conditional |
| transitionedAt | ISO-8601 UTC | Yes |

---

### Consumed event: CUSTODY_CONDITION_CLASSIFIED

| Field | Value |
|---|---|
| Published by | ACS (custody-svc) |
| HTTP endpoint | POST /payment/custody-condition-classified |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies custody-svc via Permit.io. |
| Semantic validation | netboxId must be non-null. cspId must exist. conditionClassification must be valid enum. |
| Action on receipt | If DAMAGED → create DAMAGE_CLAIM deposit ledger entry per RC-05 factor (per INV-ACO-07: classification is field-inspection only, PS applies rate card mechanically — no severity inference). If LOST → create LOSS_RECOVERY entry per RC-06 factor (0.0 = full forfeit). Update deposit pool balance. If FUNCTIONAL → return 200 (no deposit action — device is in good condition). **Locked cycle guard (PS-B7):** If settlement for this csp_id is LOCKED, damage/loss claim is applied to next cycle per ESR late-arrival rule. |
| Guard condition | Wallet state != CLOSED. conditionClassification in (DAMAGED, LOST) — FUNCTIONAL is no-op for deposit. |
| Guard failure behavior | If CLOSED: return 200 (no-op). Log LOG_CONDITION_POST_CLOSE. |
| Idempotency check | processed_events: (event_id, partition_key) where partition_key = csp_id. Duplicate → return 200 + DUPLICATE_EVENT_DISCARDED. |

**Inbound payload fields (from ESR):**

| Field | Type | Required |
|---|---|---|
| netboxId | UUID | Yes |
| cspId | UUID | Yes |
| conditionClassification | Enum: FUNCTIONAL/DAMAGED/LOST | Yes |
| conditionDetail | String | Yes |
| classifiedAt | ISO-8601 UTC | Yes |

---

### Consumed event: CUSTODY_CONFIRMED

| Field | Value |
|---|---|
| Published by | ACS (custody-svc) |
| HTTP endpoint | POST /payment/custody-confirmed |
| State derivation | **TRUTH-DERIVED** (custody confirmation can arrive during any non-terminal wallet state) |
| Authorization | ServiceAuthorizationFilter verifies caller is custody-svc via Permit.io. Unauthorized caller -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must exist in wallet_states. total_devices_resolved must be >= 1. resolution_summary must sum to total_devices_resolved. confirmed_at must be non-null. |
| Action on receipt | (1) Record custody confirmation for this CSP. (2) If wallet_state = SETTLING and tranche_1_completed = true: set tranche_2_gate_satisfied = true (all devices resolved → custody gate satisfied for Tranche 2). (3) Emit DEPOSIT_BALANCE_UPDATED if deposit ledger balance changes due to final resolution summary (e.g., remaining return credits). (4) If wallet_state != SETTLING: record custody confirmation for future reference — when exit triggers, custody gate is already satisfied. |
| Guard condition | csp_id exists. wallet_state NOT in (CLOSED). |
| Guard failure behavior | If CLOSED -> return 200 (idempotent — custody confirmation after exit). If csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. |
| Idempotency check | processed_events check using (event_id, partition_key) where partition_key = csp_id. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in ACS retries per configured policy. PS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("CUSTODY_CONFIRMED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("custody-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| csp_id | UUID | Yes |
| total_devices_resolved | Integer | Yes |
| resolution_summary | Object ({returned: N, damaged: N, lost: N, written_off: N}) | Yes |
| confirmed_at | ISO-8601 UTC | Yes |

---

### Consumed event: COMP_POSTURE_CHANGED

| Field | Value |
|---|---|
| Published by | CS (compensation-svc) |
| HTTP endpoint | POST /payment/comp-posture-changed |
| State derivation | TRUTH-DERIVED (posture is authoritative — PS wallet state must always reflect current posture regardless of arrival order) |
| Authorization | ServiceAuthorizationFilter verifies caller is compensation-svc via Permit.io. Unauthorized caller -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | cspId must exist in wallet_states. newPosture must be one of: FULL, BONUS_SUSPENDED, FINANCIAL_HOLD, PAYOUT_FROZEN. effectiveAt must be non-null. |
| Action on receipt | **Authoritative overwrite (PS-B1).** PS overwrites wallet_state to match newPosture mapping. No merge with previous state. If newPosture has same or lower precedence than current wallet_state, still overwrite — CS is authoritative, PS does not second-guess. Mapping: FULL -> ACTIVE (WT-2, WT-5), BONUS_SUSPENDED -> ACTIVE (no wallet impact — bonus is CS concern), FINANCIAL_HOLD -> HOLD (WT-1), PAYOUT_FROZEN -> FROZEN (WT-3, WT-4). Update posture_state field on wallet_states. Log posture transition in wallet_audit_log. |
| Guard condition | cspId must exist in wallet_states. wallet_state NOT in (SETTLING, CLOSED) — once exit is triggered, posture changes are irrelevant. |
| Guard failure behavior | If SETTLING or CLOSED -> return 200 (no-op, LOG_POSTURE_CHANGE_AFTER_EXIT_DISCARDED). If cspId not found -> return 404 + LOG_CSP_NOT_FOUND. |
| Idempotency check | cspId + newPosture + effectiveAt. If effectiveAt < last processed effectiveAt for this cspId -> return 200 + LOG_STALE_POSTURE_DISCARDED (reject stale). Otherwise processed_events check using (event_id, partition_key) where partition_key = csp_id. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in CS retries per configured policy. PS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("COMP_POSTURE_CHANGED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("compensation-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| cspId | UUID | Yes |
| previousPosture | String (Enum) | Yes |
| newPosture | String (Enum) | Yes |
| postureReason | String | Yes |
| effectiveAt | ISO-8601 UTC | Yes |

---

### Consumed event: SETTLEMENT_CORRECTION_ISSUED

| Field | Value |
|---|---|
| Published by | CS (compensation-svc) |
| HTTP endpoint | POST /payment/settlement-correction-issued |
| State derivation | TRUTH-DERIVED |
| Authorization | ServiceAuthorizationFilter verifies caller is compensation-svc via Permit.io. Unauthorized caller -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | original_settlement_ref must match a SETTLED record in settlement_records (settlement_status = COMPLETED). correction_amount must be non-zero (positive = additional credit, negative = debit). correction_source and correction_reason_code must be present and non-null. correction_event_id must be non-null UUID. correction_intent must be PAYABLE or RECOVERY_REQUIRED. |
| Action on receipt | **Resolution logic based on correction_intent:** (1) On `correction_intent = PAYABLE` → credit wallet_balance immediately by correction_amount. Create immutable ledger entry linked to original settlement (via original_settlement_ref) + correction event (via correction_event_id). Execute liability auto-adjustment if liability_balance > 0 (per standard auto-adjustment rules). (2) On `correction_intent = RECOVERY_REQUIRED` → check wallet_balance. If wallet_balance >= abs(correction_amount) → deduct from wallet_balance (resolution = RECOVERABLE). If wallet_balance < abs(correction_amount) → queue for future recovery (resolution = RECOVERY_DEFERRED), create recovery_queue entry with correction_event_id, log LOG_PS_RECOVERY_DEFERRED. In both cases, create immutable ledger entry. SETTLED status does NOT change — correction is a new adjustment alongside the closed settlement, not a reversal. |
| Guard condition | original_settlement_ref must exist in settlement_records with settlement_status = COMPLETED. For PAYABLE: no guard on balance (credit always succeeds). For RECOVERY_REQUIRED: wallet must not go negative — if insufficient, defer recovery instead of rejecting (INV-PAY-02). **Corrections ARE permitted on CLOSED wallets.** A correction against a CLOSED wallet must not transition wallet_state away from CLOSED and must not mutate the original settlement record. CLOSED corrections create adjustment ledger entries only — wallet_state remains CLOSED, settlement remains terminal. For RECOVERY_REQUIRED on CLOSED wallet: defer (RECOVERY_DEFERRED) — recovery tracked but wallet not debited until future resolution. |
| Guard failure | Non-existent settlement → 422 + LOG_PS_CORRECTION_REF_NOT_FOUND. csp_id not found → 404 + LOG_CSP_NOT_FOUND. |
| Idempotency check | processed_events: (event_id, partition_key) where partition_key = csp_id. Duplicate → return 200 + LOG_DUPLICATE_EVENT_DISCARDED. Additional business guard: correction_event_id unique in recovery_queue. |
| Retry behavior | namastack-outbox in CS retries per configured policy. PS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("SETTLEMENT_CORRECTION_ISSUED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("compensation-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| correction_event_id | UUID | Yes |
| csp_id | UUID | Yes |
| original_settlement_ref | UUID | Yes |
| correction_amount | Integer (paise) | Yes |
| correction_intent | Enum: PAYABLE / RECOVERY_REQUIRED | Yes |
| correction_source | String | Yes |
| correction_reason_code | String | Yes |
| approval_reference | String | Yes |
| corrected_at | ISO-8601 UTC | Yes |

---

## §6 — Command Interface

> **AGENT RULE:** Implement only the commands listed. No additional endpoints. If a caller needs something not listed, flag it — do not build it.

| Command name | HTTP method + path | Caller | Input fields + types | Validation rules | Output / events published |
|---|---|---|---|---|---|
| Request Withdrawal | POST /payment/withdraw | CSP App (API Gateway) | csp_id: UUID, amount: Integer (paise), bank_account_reference: String, idempotency_token: String (required, client-supplied) | (1) csp_id exists. (2) wallet_state = ACTIVE (INV-PAY-03). (3) Today is a withdrawal day per P175 (INV-PS-16). (4) withdrawal_count_today < P176 (per-day cap). (5) amount > 0. (6) amount <= AVAILABLE_BALANCE (WALLET_BALANCE - RESERVED_FOR_SETTLEMENT). (7) Settlement batch completed if today is also settlement day (settlement ordering rule). | withdrawal_requests entry created with request_status = REQUESTED. Returns 202 + withdrawal_request_id. Command creates a request only — does NOT create an execution, does NOT debit wallet, does NOT return execution status. Withdrawal evaluated at batch time, not click time. **Execution lifecycle (INV-PS-17):** At batch time, withdrawal_executions record created with execution_status = INITIATED, wallet debited, WITHDRAWAL_INITIATED emitted. Bank callback → execution_status = COMPLETED (WITHDRAWAL_COMPLETED emitted) or FAILED (WITHDRAWAL_FAILED emitted, wallet_balance restored). Timeout at P192 on execution INITIATED only → auto-FAILED. |
| Register Bank Account | POST /payment/{csp_id}/register-bank-account | onboarding-svc (internal) | csp_id: UUID (path), account_holder_name: String, bank_name: String, account_number_encrypted: String, ifsc_code: String, is_primary: Boolean | (1) csp_id exists in wallet_states. (2) account_holder_name non-empty. (3) ifsc_code matches valid format. (4) If is_primary = true, any existing primary account for this csp_id is demoted to non-primary. (5) Duplicate check: account_number + ifsc_code + csp_id must be unique. | csp_bank_accounts record created with status = ACTIVE. account_number stored masked (last 4 digits). Returns 201 + bank_account_id. No events emitted — bank account registration is not an event-producing operation. |

**Two-entity withdrawal lifecycle:**

*Request entity (withdrawal_requests) — internal orchestration, no canonical events:*
1. **REQUESTED** — CSP clicks withdraw. Command validation passes. withdrawal_requests record created. No bank interaction, no wallet mutation, no event emission.
2. **QUEUED** — Batch processor picks up request and assigns batch_id. Still no wallet mutation.
3. **REJECTED** — Request rejected pre-execution (e.g., insufficient balance at batch evaluation time). rejection_reason recorded. No execution created.
4. **DELAYED** — Withdrawal delayed by settlement ordering (delay_reason = SETTLEMENT_IN_PROGRESS). Does not consume daily count.

*Execution entity (withdrawal_executions) — OS-governed money state, canonical events:*
1. **INITIATED** — Batch processor creates withdrawal_executions record. Wallet debited atomically. WITHDRAWAL_INITIATED emitted (INV-PS-18). Bank transfer dispatched. This is the ONLY point where wallet mutation occurs.
2. **COMPLETED** — Bank callback confirms success. WITHDRAWAL_COMPLETED emitted. Terminal state (INV-PS-21). Notification Service notifies CSP.
3. **FAILED** — Bank callback reports failure OR P192 timeout on execution INITIATED. WITHDRAWAL_FAILED emitted. Wallet balance restored (reserved_amount credited back). Terminal state (INV-PS-21). Notification Service notifies CSP.

**Withdrawal command dedup:** Dedup key: idempotency_token (client-supplied, required). If idempotency_token already exists in withdrawal_requests -> return 200 + existing withdrawal_request_id. LOG_DUPLICATE_WITHDRAWAL_SUPPRESSED. Prevents double-tap from CSP App. The idempotency_token has a UNIQUE constraint on withdrawal_requests.

**Settlement ordering enforcement:** If withdrawal day coincides with settlement processing day and SETTLEMENT_LOCKED has not yet been processed for this cycle:
1. Return 422 + WITHDRAWAL_DELAYED_BY_SETTLEMENT.
2. Withdrawal is queued (status = DELAYED, delay_reason = SETTLEMENT_IN_PROGRESS).
3. Does NOT consume daily withdrawal count (per OS FM-PAY-08).
4. LOG_WITHDRAWAL_DELAYED_BY_SETTLEMENT.

---

## §6B — Read Interface

> **AGENT RULE:** Read endpoints are query-only. They must NEVER mutate state, publish events, or trigger side effects. They read from the service's own PostgreSQL — no cross-service reads.

| Endpoint | HTTP method + path | Caller | Response payload | Notes |
|---|---|---|---|---|
| Wallet Summary | GET /payment/{csp_id}/wallet-summary | CSP App (API Gateway, JWT/OAuth) | wallet_state, wallet_balance, available_balance (wallet_balance - reserved_for_settlement), reserved_for_settlement, liability_balance, deposit_summary (current_ledger_balance, devices_issued, devices_returned, devices_pending), posture_state, last_withdrawal_date, withdrawal_count_today | Single-read summary for CSP dashboard. Returns current snapshot. No mutation. |
| Earnings | GET /payment/{csp_id}/earnings | CSP App (API Gateway, JWT/OAuth) | Array of settlement_records: settlement_id, cycle_id, locked_amount, entitlement_breakdown, settlement_status, locked_at, executed_at. Paginated (offset + limit, default limit 20). | Historical settlement/earnings view. Read from settlement_records table. No mutation. |
| Deposits | GET /payment/{csp_id}/deposits | CSP App (API Gateway, JWT/OAuth) | Array of deposit_ledger entries: ledger_entry_id, entry_type, amount, netbox_id, current_ledger_balance, cash_status, entry_sequence, created_at. Paginated (offset + limit, default limit 20). | Deposit ledger history. Read from deposit_ledger table. No mutation. |

**Authorization:** All read endpoints require valid JWT/OAuth token from API Gateway. csp_id in path must match the authenticated CSP's identity. Mismatch → 403.

**Entity ownership (MANDATORY — per endpoint):**

| Endpoint | Auth | Ownership rule |
|---|---|---|
| GET /payment/{csp_id}/wallet-summary | JWT/OAuth | CSP reads own csp_id only. Ops/Admin reads any entity. 403 ENTITY_OWNERSHIP_VIOLATION if JWT csp_id claim ≠ path csp_id AND role ≠ OPS/ADMIN. |
| GET /payment/{csp_id}/earnings | JWT/OAuth | CSP reads own csp_id only. Ops/Admin reads any entity. 403 ENTITY_OWNERSHIP_VIOLATION if JWT csp_id claim ≠ path csp_id AND role ≠ OPS/ADMIN. |
| GET /payment/{csp_id}/deposits | JWT/OAuth | CSP reads own csp_id only. Ops/Admin reads any entity. 403 ENTITY_OWNERSHIP_VIOLATION if JWT csp_id claim ≠ path csp_id AND role ≠ OPS/ADMIN. |

> **AGENT RULE:** Entity ownership is a system-wide invariant. Even if this table were missing, the agent must enforce ownership per CLAUDE.md v2.0 read endpoint rules. This table makes it explicit so the agent cannot miss it.

**Error handling:**
- csp_id not found → 404 + LOG_CSP_NOT_FOUND.
- Invalid pagination params → 400 + LOG_INVALID_PAGINATION.

---

## §7 — Idempotency Rules

> **AGENT RULE:** Idempotency must protect state writes, event publications, and external side effects.

| Operation | Idempotency key | Dedup mechanism | On duplicate |
|---|---|---|---|
| Handle SETTLEMENT_LOCKED | (event_id, partition_key=csp_id) | processed_events table | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. No state change. No event. |
| Handle COMP_INTERVENTION_SUPPORT_CREATED | (event_id, partition_key=csp_id) | processed_events table | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. No state change. No event. |
| Handle EXIT_TRIGGER_SETTLEMENT | (event_id, partition_key=csp_id) | processed_events table | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. No state change. No event. |
| Handle DEVICE_WRITE_OFF_CONFIRMED | (event_id, partition_key=csp_id) | processed_events table | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. No state change. No event. |
| Handle COMP_POSTURE_CHANGED | cspId + newPosture + effectiveAt | processed_events table. Additionally: reject if effectiveAt < last processed effectiveAt for this cspId. | Return 200. LOG_DUPLICATE_EVENT_DISCARDED or LOG_STALE_POSTURE_DISCARDED. No state change. |
| Handle SETTLEMENT_CORRECTION_ISSUED | correction_event_id | processed_events table | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. No state change. No duplicate ledger entry. |
| Publish DEPOSIT_BALANCE_UPDATED | cspId + entrySequence | Check entry_sequence monotonicity before INSERT | Silently skip publication. LOG_DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish SETTLEMENT_EXECUTION_COMPLETE | cspId + settlementId | Check settlement_records for existing COMPLETED emission | Silently skip publication. LOG_DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish WITHDRAWAL_INITIATED | cspId + withdrawalId | Check withdrawal_executions for existing INITIATED record with this withdrawal_id | Silently skip publication. LOG_DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish WITHDRAWAL_COMPLETED | cspId + withdrawalId | Check withdrawal_executions for existing COMPLETED execution_status | Silently skip publication. LOG_DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish WITHDRAWAL_FAILED | cspId + withdrawalId | Check withdrawal_executions for existing FAILED execution_status | Silently skip publication. LOG_DUPLICATE_PUBLICATION_SUPPRESSED. |
| Handle WITHDRAW_REQUEST (external command) | idempotency_token | withdrawal_requests table (UNIQUE constraint on idempotency_token) | Return 200 + existing withdrawal_request_id. LOG_DUPLICATE_WITHDRAWAL_SUPPRESSED. |

**Optimistic lock retry and idempotency (PS-B9):** Optimistic lock retry re-reads state and recomputes — no cached intermediates. The retry loop is orthogonal to idempotency: idempotency check (processed_events) happens BEFORE any state read/write. If the event passes idempotency but fails on optimistic lock, the retry re-reads the latest wallet_states row (including version) and recomputes the mutation. The processed_events INSERT is part of the same @Transactional — if the optimistic lock fails, the transaction rolls back including the processed_events row, so the retry sees the event as unprocessed.

**Processed events table schema (per CEF v2.0 §4.2):**

| Field | Type | Purpose |
|---|---|---|
| event_id | UUID | Primary dedup key — eventId from inbound event |
| partition_key | VARCHAR(255) | Entity scope key (csp_id for PS). PK = (event_id, partition_key). |
| processing_status | VARCHAR(20) | PROCESSED / DUPLICATE / SUPERSEDED / FAILED / REPLAY_SKIPPED |
| processed_at | TIMESTAMP | When processing completed |
| superseded_by | UUID | Winning event_id when this event lost precedence |
| failure_context | JSONB | Structured failure detail (e.g., LATE_EVENT_REJECTED) |

---

## §8 — Failure Handling

> **AGENT RULE:** Every failure path below must be implemented explicitly. Every failure produces either a state change + event publication, an HTTP error response, or an ops alert — as specified per row.

| Failure scenario | Failure type | State after failure | Event published | HTTP response code | Structured log code | Recovery path |
|---|---|---|---|---|---|---|
| Guard condition fails (wrong wallet state for transition) | Domain | State unchanged | NONE | 422 | LOG_GUARD_VIOLATION | Caller investigates. May be late arrival. |
| Duplicate inbound event (same idempotency key) | Validation | State unchanged | NONE | 200 (idempotent) | DUPLICATE_EVENT_DISCARDED | None needed. |
| Invalid payload — required field missing | Validation | State unchanged | NONE | 400 | LOG_PAYLOAD_INVALID | Caller corrects payload. |
| Unrecognized event type at unmapped endpoint | Validation | State unchanged | NONE | 404 | LOG_UNLISTED_EVENT_RECEIVED | Caller investigates. |
| Unauthorized inbound call | Infrastructure | State unchanged | NONE | 403 | LOG_UNAUTHORIZED_INBOUND | Ops alert — routing registry misconfiguration. |
| CSP not found (csp_id not in wallet_states) | Validation | N/A | NONE | 404 | LOG_CSP_NOT_FOUND | Caller verifies csp_id. |
| Outbound dispatch fails (downstream unreachable) | Infrastructure | State written. Event persisted in outbox_records. | Event published and persisted. | N/A | LOG_DISPATCH_INCOMPLETE | Automatic: namastack-outbox retries per configured policy (exponential backoff). |
| State write fails (DB error) | Infrastructure | State unchanged (tx rolled back) | NONE (rolled back) | 500 | LOG_STATE_WRITE_FAILED | Caller retries. No orphaned events. |
| Wallet balance would go negative on debit | Domain | State unchanged. Overflow routed to liability. | NONE | 200 | LOG_DEBIT_OVERFLOW_TO_LIABILITY | Automatic — liability auto-creates. |
| Ledger reconciliation fails (INV-PAY-01 violation) | Domain | State written (optimistic). | LEDGER_RECONCILIATION_FAILURE (ops alert event) | 500 | LOG_LEDGER_RECONCILIATION_FAILURE | Halt settlements for this CSP. Diagnostic reconciliation. Forward-effective correction. |
| Withdrawal on non-withdrawal day (FM-PAY-06) | Domain | State unchanged | NONE | 422 | LOG_WITHDRAWAL_WINDOW_CLOSED | CSP waits for next withdrawal day. Response includes next_withdrawal_day. |
| Withdrawal daily limit exceeded (FM-PAY-07) | Domain | State unchanged | NONE | 422 | LOG_WITHDRAWAL_DAILY_LIMIT_REACHED | CSP waits for next withdrawal day. Response includes remaining_count = 0. |
| Settlement batch not completed when withdrawal window opens (FM-PAY-08) | Domain | Withdrawal DELAYED (not rejected) | NONE | 422 | LOG_WITHDRAWAL_DELAYED_BY_SETTLEMENT | Withdrawal queued. Processed after settlement completes. Does not consume daily count. |
| Withdrawal amount exceeds AVAILABLE_BALANCE | Domain | State unchanged | NONE | 422 | LOG_INSUFFICIENT_AVAILABLE_BALANCE | CSP adjusts amount. Response includes available_balance. |
| TRANCHE_2 before TRANCHE_1 complete | Domain | State unchanged | NONE | 422 | LOG_TRANCHE_ORDER_VIOLATION | XS must trigger TRANCHE_1 first. |
| TRANCHE_2 with custody gate not satisfied (PS-B10) | Domain | State unchanged | NONE | 422 | LOG_TRANCHE2_CUSTODY_GATE_NOT_SATISFIED | ACS must deliver DEVICE_WRITE_OFF_CONFIRMED with satisfies_custody_gate=true before TRANCHE_2. |
| EXIT_TRIGGER_SETTLEMENT exit_state != S5 | Validation | State unchanged | NONE | 400 | LOG_INVALID_EXIT_STATE | Source corrects. |
| settlement_type not in TRANCHE_1/TRANCHE_2 | Validation | State unchanged | NONE | 400 | LOG_INVALID_SETTLEMENT_TYPE | Source corrects. |
| COMP_POSTURE_CHANGED on SETTLING/CLOSED wallet | Domain | State unchanged | NONE | 200 (no-op) | LOG_POSTURE_CHANGE_AFTER_EXIT_DISCARDED | None needed. Posture irrelevant after exit. |
| COMP_POSTURE_CHANGED with stale effectiveAt | Domain | State unchanged | NONE | 200 (idempotent) | LOG_STALE_POSTURE_DISCARDED | None needed. Newer posture already applied. |
| Banking rail failure (withdrawal execution) | Infrastructure | execution_status = FAILED. wallet_balance restored. | WITHDRAWAL_FAILED (with failureReason = NETWORK_ERROR or BANK_REJECTED) | N/A | LOG_BANKING_RAIL_FAILURE | Wallet balance restored. CSP notified via Notification Service. CSP may retry. |
| Withdrawal execution timeout (P192 exceeded) | Infrastructure | execution_status = FAILED. wallet_balance restored. | WITHDRAWAL_FAILED (with failureReason = TIMEOUT) | N/A | LOG_WITHDRAWAL_TIMEOUT | Automatic: execution auto-transitions to FAILED after P192 on INITIATED only (INV-PS-19). Wallet balance restored. CSP notified. Request rejections are separate from execution timeouts. |
| Withdrawal execution invalid lifecycle transition (INV-PS-17) | Domain | State unchanged | NONE | 422 | LOG_INVALID_WITHDRAWAL_TRANSITION | Source corrects. Only execution INITIATED → COMPLETED or INITIATED → FAILED permitted. |
| Mutation on terminal execution (INV-PS-21) | Domain | State unchanged | NONE | 422 | LOG_WITHDRAWAL_TERMINAL_IMMUTABLE | No further changes. Execution is in COMPLETED or FAILED. |
| Cross-ledger transfer on non-ACTIVE wallet (INV-PS-20) | Domain | State unchanged | NONE | 422 | LOG_CROSS_LEDGER_TRANSFER_STATE_INVALID | CSP waits for wallet to return to ACTIVE. |
| Entitlement desync (INV-PAY-01 breach) | Domain | Halt settlements for CSP | NONE | 500 | LOG_ENTITLEMENT_DESYNC | Diagnostic reconciliation. Forward-effective correction (OS FM-PAY-02). |
| Settlement correction — non-existent settlement ref | Domain | State unchanged | NONE | 422 | LOG_PS_CORRECTION_REF_NOT_FOUND | Caller corrects original_settlement_ref. Settlement must exist with status = COMPLETED. |
| Settlement correction — RECOVERY_REQUIRED with insufficient balance | Domain | Recovery deferred. recovery_queue entry created. | NONE | 200 | LOG_PS_RECOVERY_DEFERRED | Recovery queued for future processing. Wallet not mutated. When future credits arrive and balance is sufficient, deferred recovery is executed. |
| Settlement correction — CLOSED wallet (PAYABLE) | Domain | Wallet credited. wallet_state remains CLOSED. | DEPOSIT_BALANCE_UPDATED | 200 | LOG_CORRECTION_ON_CLOSED_WALLET | Correction applied as adjustment entry. Wallet state NOT changed. Settlement NOT reopened. |
| Settlement correction — CLOSED wallet (RECOVERY_REQUIRED) | Domain | Recovery deferred. wallet_state remains CLOSED. | NONE | 200 | LOG_CORRECTION_ON_CLOSED_RECOVERY_DEFERRED | Recovery queued. Wallet not debited. Wallet state NOT changed. |
| Optimistic lock exhaustion (PS-B9) | Infrastructure | State unchanged (all 3 retries failed) | NONE | 503 | LOG_PS_OPTIMISTIC_LOCK_EXHAUSTED | Upstream namastack-outbox retries delivery per configured policy. High contention on this csp_id — investigate concurrent event flood. |

---

## §9 — Persistence Model

> **AGENT RULE:** This service owns three distinct storage concerns. Never merge them.

### 9.1 — State Store (mutable — owned by this service)

**Table: `wallet_states`** — see §3.3 for full schema.

**Row-level audit trigger:** Yes — `wallet_states` is the state machine root entity.

### 9.2 — Audit Log

**Table: `wallet_audit_log`**

| Field name | Type | Description |
|---|---|---|
| audit_id | UUID | Primary key |
| csp_id | UUID | FK to wallet_states |
| from_state | VARCHAR | Wallet state before change (null on creation) |
| to_state | VARCHAR | Wallet state after change |
| trigger_event_id | UUID | event_id of the inbound event that caused this change |
| trigger_event_type | VARCHAR | Event type |
| source_service | VARCHAR | Service that emitted the trigger event |
| wallet_balance_before | BIGINT | Wallet balance before mutation |
| wallet_balance_after | BIGINT | Wallet balance after mutation |
| reserved_before | BIGINT | Reserved amount before |
| reserved_after | BIGINT | Reserved amount after |
| liability_balance_before | BIGINT | Liability before |
| liability_balance_after | BIGINT | Liability after |
| changed_at | TIMESTAMP WITH TIME ZONE | When change occurred |
| metadata | JSONB | Additional context (settlement breakdown, withdrawal details, etc.) |

**Table constraints:** No UPDATE or DELETE grants for the application database user. INSERT only.

### 9.3 — Event Publication (namastack-outbox managed)

| Table | Purpose | Managed by |
|---|---|---|
| `outbox_records` | Transactional outbox. Rows INSERT on replayAwareOutbox.schedule(), dispatched by @OutboxEventHandler after commit. Incomplete rows (processed_at = NULL) retried per configured policy. | namastack-outbox — schema managed via Flyway migration (included in service migration set). Do NOT create manually. Do NOT read/write directly from business code. |

**Archive retention:** outbox_records rows with processed_at IS NOT NULL are purged after configurable retention (default 7 days) ONLY after confirming Fivetran has synced them to Snowflake.

**Event payload envelope — all domain events carry these six fields (enforced by DomainEvent interface):**

| Field | Type | Required | Description |
|---|---|---|---|
| eventId | String (UUID) | Yes | Unique event identifier. Idempotency anchor. |
| aggregateType | String | Yes | "CSP" |
| actor | String | Yes | Who/what triggered. Propagation rule: if publishing caused by an inbound event (causationId non-null), propagate actor from causation event unless PS is itself the primary actor. |
| correlationId | String | Yes | MDC.get("correlationId") per CEF v2.0 §9. Propagated via OutboxContextProvider across async outbox boundary. NOT traceId. |
| causationId | String | No | eventId of inbound event that caused publication. Null for root events. |
| occurredAt | Instant | Yes | Publication timestamp. |

### 9.4 — Idempotency Store

Table: `processed_events` — per §7. Key: event_id + csp_id (PS uses composite keys). Created via Flyway migration.

### 9.5 — Flyway Migration Sequence

| Migration | Purpose | File |
|---|---|---|
| V1 | Audit trigger function (shared) | V1__create_audit_function.sql |
| V2 | Domain tables: wallet_states, deposit_ledger, liability_ledger, settlement_records, withdrawal_requests, withdrawal_executions | V2__create_domain_tables.sql |
| V3 | Audit tables: wallet_audit_log + trigger on wallet_states | V3__create_audit_tables.sql |
| V4 | processed_events table + indexes | V4__create_processed_events.sql |
| V5 | Indexes on domain tables: wallet_states(wallet_state), deposit_ledger(csp_id, entry_sequence), liability_ledger(csp_id), settlement_records(csp_id, cycle_id), withdrawal_requests(csp_id, request_status), withdrawal_requests(idempotency_token UNIQUE), withdrawal_executions(csp_id, execution_status) | V5__create_indexes.sql |
| V6 | Enum types: wallet_state_enum, entry_type_enum (includes SECURITY_FROM_WALLET), cash_status_enum, settlement_status_enum, withdrawal_request_status_enum (REQUESTED/QUEUED/REJECTED/DELAYED), withdrawal_execution_status_enum (INITIATED/COMPLETED/FAILED), liability_type_enum | V6__create_enum_types.sql |
| V7 | Two-entity withdrawal model: create withdrawal_requests table (request_status, idempotency_token UNIQUE), create withdrawal_executions table (execution_status, reserved_amount, version). Replace single withdrawal_records. Add SECURITY_FROM_WALLET and NETBOX_SECURITY_DEDUCTION to entry_type_enum. | V7__withdrawal_two_entity_model.sql |
| V8 | Add csp_bank_accounts table (bank account registration). Add SECURITY_PAID to entry_type_enum. | V8__bank_accounts_and_security_paid.sql |
| V9 | Add recovery_queue table (deferred recovery from settlement corrections). recovery_status_enum (PENDING/RECOVERED/CANCELLED). | V9__create_recovery_queue.sql |
| V10 | namastack-outbox outbox_records table. Schema managed by namastack Flyway migration included in service migration set. | V10__namastack_outbox_records.sql |

---

## §10 — Recovery Behavior

### 10.1 — Automatic Recovery (No Human Intervention)

| Scenario | What happens | Agent action required |
|---|---|---|
| This service's outbound dispatch fails (downstream unreachable) | namastack-outbox keeps outbox_records row as incomplete (processed_at = NULL). Retries per configured policy (exponential backoff, max 5 retries). | **None.** namastack-outbox handles automatically. |
| This service crashes mid-transaction | PostgreSQL rolls back. Both the state write and the outbox_records row are atomically undone. No orphaned events. | **None.** |
| This service restarts with pending dispatches | namastack-outbox polls outbox_records for incomplete rows (processed_at = NULL) and retries them. Continuous polling, not just on restart. | **None.** |
| This service receives a duplicate HTTP dispatch (namastack retry from upstream) | processed_events idempotency check prevents duplicate state write. Returns 200. namastack-outbox on producer side marks event as completed. | **§7 idempotency implementation required.** |

### 10.2 — State Reconstruction

| Scenario | Recovery path |
|---|---|
| State store corruption or data loss | **Primary:** PostgreSQL PITR — restore RDS instance to point-in-time before corruption. |
| Beyond PITR window | **Secondary:** Re-dispatch events from Snowflake. All events this service ever received exist in Snowflake (synced from publishing services' outbox_records via Fivetran CDC). Ops script re-dispatches as HTTP calls. |

> **AGENT RULE:** Do not build a custom replay engine. processed_events check in §7 and idempotency behavior in §5 are sufficient for safe re-dispatch. For in-process replay, use ReplayModeContext per CEF v2.0 §3.

### 10.3 — Partition Key

| Field | Value |
|---|---|
| Partition key | csp_id — the entity whose state must never have concurrent conflicting writes |
| Ordering key within partition | occurredAt — events for the same csp_id are ordered by this field in Snowflake |

---

## §11 — Conformance Test Specification

### 11.1 — State transition tests

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-01 | ACTIVE -> HOLD on posture change | SETTLEMENT_LOCKED or posture change event with posture = FINANCIAL_HOLD on ACTIVE wallet | wallet_state = HOLD. Withdrawals blocked. Credits continue. | INV-PAY-03, INV-PAY-11 |
| T-02 | HOLD -> ACTIVE on posture change | Posture change to FULL on HOLD wallet | wallet_state = ACTIVE. Withdrawals re-enabled. | INV-PAY-11 |
| T-03 | ACTIVE -> FROZEN on PAYOUT_FROZEN | Posture change to PAYOUT_FROZEN on ACTIVE wallet | wallet_state = FROZEN. Withdrawals blocked. Credits continue. | INV-PAY-03, INV-PAY-11 |
| T-04 | FROZEN -> ACTIVE on posture return to FULL | Posture change to FULL on FROZEN wallet | wallet_state = ACTIVE. | INV-PAY-11 |
| T-05 | Any state -> SETTLING on EXIT_TRIGGER_SETTLEMENT (TRANCHE_1) | EXIT_TRIGGER_SETTLEMENT with settlement_type = TRANCHE_1 on ACTIVE wallet | wallet_state = SETTLING. tranche_1_completed = true. Final liability auto-adjust executed. exit_reference_id set. | WT-6 |
| T-06 | SETTLING -> CLOSED on TRANCHE_2 completion | EXIT_TRIGGER_SETTLEMENT with settlement_type = TRANCHE_2 on SETTLING wallet (tranche_1 complete) | wallet_state = CLOSED (terminal). tranche_2_completed = true. DEPOSIT_BALANCE_UPDATED(SETTLEMENT_RELEASE) emitted. | WT-9 |
| T-07 | Forced S6 closure | EXIT_TRIGGER_SETTLEMENT forcing S6 on SETTLING wallet with incomplete settlement | wallet_state = CLOSED. post_exit_recoverable_due set to unresolved amount. | INV-PS-15 |
| T-08 | SETTLEMENT_LOCKED on ACTIVE wallet | SETTLEMENT_LOCKED from CS | settlement_records entry created. reserved_for_settlement set atomically. wallet_balance credited. Liability auto-adjusted. | INV-PS-12, INV-PS-14 |
| T-09 | SETTLEMENT_LOCKED — liability auto-adjustment | SETTLEMENT_LOCKED on wallet with liability_balance > 0 | wallet_balance credited, then auto-adjusted: liability reduced, wallet debited. wallet_balance >= 0. | INV-PAY-02, INV-PAY-01 |
| T-10 | COMP_INTERVENTION_SUPPORT_CREATED credit | COMP_INTERVENTION_SUPPORT_CREATED on ACTIVE wallet | wallet_balance increased by amount. No state change. | INV-PAY-05 |
| T-11 | COMP_INTERVENTION_SUPPORT_CREATED with liability | COMP_INTERVENTION_SUPPORT_CREATED on wallet with liability_balance > 0 | Credit applied, then auto-adjusted against liability. | INV-PAY-02 |
| T-12 | DEVICE_WRITE_OFF_CONFIRMED — deposit forfeiture | DEVICE_WRITE_OFF_CONFIRMED on ACTIVE wallet | Deposit ledger reduced by deposit_forfeited. Residual -> liability. DEPOSIT_BALANCE_UPDATED emitted. | INV-PS-08 |
| T-13 | DEVICE_WRITE_OFF_CONFIRMED during SETTLING (custody gate) | DEVICE_WRITE_OFF_CONFIRMED on SETTLING wallet | Deposit forfeited. Residual -> liability. Tranche 2 custody gate satisfied for this device. | OS §4.5 |
| T-14 | Withdrawal request on ACTIVE + withdrawal day | WITHDRAW_REQUEST with idempotency_token on ACTIVE wallet, today is withdrawal day, count < P176 | withdrawal_requests record created with request_status = REQUESTED. 202 + withdrawal_request_id returned. No execution created. No wallet debit. No canonical event emitted. | INV-PS-16 |
| T-15 | Withdrawal on non-withdrawal day | WITHDRAW_REQUEST on any day not in P175 | 422 returned. WITHDRAWAL_WINDOW_CLOSED. next_withdrawal_day in response. | INV-PS-16, FM-PAY-06 |
| T-16 | Withdrawal on HOLD wallet | WITHDRAW_REQUEST on HOLD wallet | 422 returned. LOG_WITHDRAWAL_BLOCKED_BY_FREEZE. | INV-PAY-03 |
| T-17 | Withdrawal on FROZEN wallet | WITHDRAW_REQUEST on FROZEN wallet | 422 returned. LOG_WITHDRAWAL_BLOCKED_BY_FREEZE. | INV-PAY-03 |
| T-18 | Withdrawal exceeds AVAILABLE_BALANCE | WITHDRAW_REQUEST with amount > (wallet_balance - reserved_for_settlement) | 422 returned. LOG_INSUFFICIENT_AVAILABLE_BALANCE. | OS §4.4 withdrawal gate |
| T-19 | Withdrawal daily limit exceeded | WITHDRAW_REQUEST when withdrawal_count_today >= P176 | 422 returned. LOG_WITHDRAWAL_DAILY_LIMIT_REACHED. remaining_count = 0. | FM-PAY-07 |
| T-20 | Withdrawal on CLOSED wallet | WITHDRAW_REQUEST on CLOSED wallet | 422 returned. LOG_GUARD_VIOLATION. Terminal state. | INV-PAY-03 |
| T-21 | Settlement ordering — withdrawal delayed by settlement | WITHDRAW_REQUEST on settlement day before SETTLEMENT_LOCKED processed | 422 returned. LOG_WITHDRAWAL_DELAYED_BY_SETTLEMENT. Withdrawal DELAYED, not rejected. Does not consume daily count. | FM-PAY-08, OS §4.4 |
| T-22 | Event on CLOSED wallet (terminal) | Any event for CLOSED wallet | 200 returned (idempotent). No state change. | Terminal state rule |
| T-23 | Precedence — EXIT_TRIGGER_SETTLEMENT vs SETTLEMENT_LOCKED | Both arrive for same csp_id | EXIT_TRIGGER_SETTLEMENT processed first. SETTLEMENT_LOCKED rejected or applied to exit context. | §3.2 precedence |
| T-24 | COMP_POSTURE_CHANGED — FULL -> FINANCIAL_HOLD transitions wallet to HOLD | COMP_POSTURE_CHANGED with newPosture = FINANCIAL_HOLD on ACTIVE wallet | wallet_state = HOLD. posture_state = FINANCIAL_HOLD. Withdrawals blocked. Credits continue. | WT-1, INV-PAY-11 |
| T-25 | COMP_POSTURE_CHANGED — FINANCIAL_HOLD -> FULL transitions wallet to ACTIVE | COMP_POSTURE_CHANGED with newPosture = FULL on HOLD wallet | wallet_state = ACTIVE. posture_state = FULL. Withdrawals re-enabled. | WT-2, INV-PAY-11 |
| T-26 | COMP_POSTURE_CHANGED — FULL -> PAYOUT_FROZEN transitions wallet to FROZEN | COMP_POSTURE_CHANGED with newPosture = PAYOUT_FROZEN on ACTIVE wallet | wallet_state = FROZEN. posture_state = PAYOUT_FROZEN. Withdrawals blocked. Credits continue. | WT-3, INV-PAY-11 |
| T-27 | COMP_POSTURE_CHANGED — HOLD -> PAYOUT_FROZEN transitions wallet to FROZEN | COMP_POSTURE_CHANGED with newPosture = PAYOUT_FROZEN on HOLD wallet | wallet_state = FROZEN. posture_state = PAYOUT_FROZEN. | WT-4, INV-PAY-11 |
| T-28 | COMP_POSTURE_CHANGED — PAYOUT_FROZEN -> FULL transitions wallet to ACTIVE | COMP_POSTURE_CHANGED with newPosture = FULL on FROZEN wallet | wallet_state = ACTIVE. posture_state = FULL. | WT-5, INV-PAY-11 |
| T-29 | COMP_POSTURE_CHANGED on SETTLING wallet — no-op | COMP_POSTURE_CHANGED on SETTLING wallet | 200 returned. No state change. LOG_POSTURE_CHANGE_AFTER_EXIT_DISCARDED. | Guard: SETTLING/CLOSED immune |
| T-30 | COMP_POSTURE_CHANGED on CLOSED wallet — no-op | COMP_POSTURE_CHANGED on CLOSED wallet | 200 returned. No state change. LOG_POSTURE_CHANGE_AFTER_EXIT_DISCARDED. | Terminal state rule |
| T-31 | COMP_POSTURE_CHANGED with stale effectiveAt — rejected | COMP_POSTURE_CHANGED with effectiveAt older than last processed for this cspId | 200 returned. No state change. LOG_STALE_POSTURE_DISCARDED. | Stale posture guard |
| T-32 | COMP_POSTURE_CHANGED — BONUS_SUSPENDED has no wallet impact | COMP_POSTURE_CHANGED with newPosture = BONUS_SUSPENDED on ACTIVE wallet | wallet_state remains ACTIVE. posture_state = BONUS_SUSPENDED. | BONUS_SUSPENDED is CS concern only |
| T-33 | SETTLEMENT_EXECUTION_COMPLETE emitted on natural close | Both tranches complete on SETTLING wallet | wallet_state = CLOSED. SETTLEMENT_EXECUTION_COMPLETE emitted with exitFinancialStatus = CLEAN, residualAmount = 0. | WT-9 |
| T-34 | SETTLEMENT_EXECUTION_COMPLETE emitted on P36 forced closure | P36 forced closure with unresolved amount | wallet_state = CLOSED. SETTLEMENT_EXECUTION_COMPLETE emitted with exitFinancialStatus = RESIDUAL_DUE, residualAmount > 0. | INV-PS-15 |
| T-35 | Two posture events in reversed timestamp order — authoritative overwrite (PS-B1) | Send COMP_POSTURE_CHANGED(PAYOUT_FROZEN, effectiveAt=T2) then COMP_POSTURE_CHANGED(FINANCIAL_HOLD, effectiveAt=T1) where T1 < T2. | Second event discarded (stale effectiveAt). Final wallet_state = FROZEN (last-processed wins, CS guarantees correctness). LOG_STALE_POSTURE_DISCARDED. | INV-PAY-11, PS-B1 |
| T-36 | Tranche 2 attempted with custody gate false — rejected (PS-B10) | EXIT_TRIGGER_SETTLEMENT with settlement_type = TRANCHE_2 on SETTLING wallet where tranche_1_completed = true but tranche_2_gate_satisfied = false. | 422 returned. LOG_TRANCHE2_CUSTODY_GATE_NOT_SATISFIED. No state change. No deposit settlement executed. | PS-B10 |
| T-37 | Auto-adjustment produces LIABILITY_AUTO_ADJUSTED audit event with correct before/after amounts (PS-B11) | SETTLEMENT_LOCKED on wallet with liability_balance = 5000 paise, settlement credit = 8000 paise. | LIABILITY_AUTO_ADJUSTED emitted with adjustedAmount = 5000, liabilityBefore = 5000, liabilityAfter = 0. wallet_balance = 3000. INTERNAL event — not routed via HttpRoutingPublisher. | PS-B11, INV-PAY-02 |
| T-38 | Withdrawal request creates request only — no execution, no wallet debit | WITHDRAW_REQUEST on ACTIVE wallet | withdrawal_requests record with request_status = REQUESTED. No withdrawal_executions record. wallet_balance unchanged. No WITHDRAWAL_INITIATED emitted. | Two-entity model |
| T-39 | Batch creates execution from request — wallet debited at INITIATED | Batch processor picks up REQUESTED withdrawal_request | withdrawal_executions record created with execution_status = INITIATED. withdrawal_requests.withdrawal_id set. wallet_balance debited by amount. WITHDRAWAL_INITIATED emitted atomically. | INV-PS-18, two-entity model |
| T-40 | Request rejection does not create execution | Batch rejects request (e.g., insufficient balance at batch time) | withdrawal_requests.request_status = REJECTED. No withdrawal_executions record. No wallet debit. No canonical event. | Two-entity model |
| T-41 | P192 timeout applies to execution INITIATED only | withdrawal_executions with execution_status = INITIATED past P192 threshold | execution_status = FAILED. wallet_balance restored. WITHDRAWAL_FAILED emitted with failureReason = TIMEOUT. | INV-PS-19 |
| T-42 | Idempotency token dedup on withdrawal request | Two WITHDRAW_REQUESTs with same idempotency_token | Second returns 200 + existing withdrawal_request_id. No duplicate request created. | §7 idempotency |
| T-43 | Execution dedup — same withdrawal_id cannot have two executions | Attempt to create second execution for same withdrawal_id | Rejected. withdrawal_id is PK on withdrawal_executions. | Two-entity model |
| T-44 | Tranche 1 complete — no SETTLEMENT_EXECUTION_COMPLETE emitted | EXIT_TRIGGER_SETTLEMENT TRANCHE_1 completes | wallet_state = SETTLING. tranche_1_completed = true. No SETTLEMENT_EXECUTION_COMPLETE emitted. PS may emit PS_TRANCHE_1_COMPLETE as INTERNAL event for audit only. | Blocker 3 — terminal-only rule |
| T-45 | All tranches complete — exactly one SETTLEMENT_EXECUTION_COMPLETE | Both TRANCHE_1 and TRANCHE_2 complete | wallet_state = CLOSED. Exactly one SETTLEMENT_EXECUTION_COMPLETE emitted with final exitFinancialStatus. | Blocker 3 — terminal-only rule |
| T-46 | Forced closure (P36) — exactly one SETTLEMENT_EXECUTION_COMPLETE | P36 forced closure on SETTLING wallet | wallet_state = CLOSED. Exactly one SETTLEMENT_EXECUTION_COMPLETE emitted with exitFinancialStatus = RESIDUAL_DUE. | Blocker 3 — terminal-only rule, INV-PS-15 |
| T-47 | SETTLEMENT_CORRECTION_ISSUED — PAYABLE correction credit | SETTLEMENT_CORRECTION_ISSUED with correction_intent = PAYABLE, positive correction_amount for existing SETTLED record | Wallet credited immediately. Immutable ledger entry created linked to original settlement + correction event. SETTLED status unchanged. | Blocker 5 |
| T-48 | SETTLEMENT_CORRECTION_ISSUED — idempotent replay | Same SETTLEMENT_CORRECTION_ISSUED sent twice (same correction_event_id) | Second returns 200. No duplicate ledger entry. No duplicate wallet credit. | Blocker 5, §7 |
| T-49 | SETTLEMENT_CORRECTION_ISSUED — non-existent settlement rejected | SETTLEMENT_CORRECTION_ISSUED with original_settlement_ref that does not exist | 422 returned. LOG_PS_CORRECTION_REF_NOT_FOUND. No wallet mutation. | Blocker 5 |
| T-50 | SETTLEMENT_CORRECTION_ISSUED — RECOVERY_REQUIRED with sufficient balance (RECOVERABLE) | SETTLEMENT_CORRECTION_ISSUED with correction_intent = RECOVERY_REQUIRED, wallet_balance >= abs(correction_amount) | Wallet debited. Immutable ledger entry created with resolution = RECOVERABLE. SETTLED status unchanged. | Blocker 5, INV-PAY-02 |
| T-51 | SETTLEMENT_CORRECTION_ISSUED — RECOVERY_REQUIRED with insufficient balance (RECOVERY_DEFERRED) | SETTLEMENT_CORRECTION_ISSUED with correction_intent = RECOVERY_REQUIRED, wallet_balance < abs(correction_amount) | Wallet NOT debited. recovery_queue entry created with correction_event_id. Immutable ledger entry with resolution = RECOVERY_DEFERRED. LOG_PS_RECOVERY_DEFERRED logged. | Blocker 5, INV-PAY-02 |
| T-52 | SETTLEMENT_CORRECTION_ISSUED — CLOSED wallet PAYABLE accepted | SETTLEMENT_CORRECTION_ISSUED with correction_intent = PAYABLE on CLOSED wallet | 200 returned. Wallet credited. wallet_state remains CLOSED. Settlement NOT reopened. Adjustment ledger entry created. | Correction-on-CLOSED rule |
| T-53 | SETTLEMENT_CORRECTION_ISSUED — CLOSED wallet RECOVERY_REQUIRED deferred | SETTLEMENT_CORRECTION_ISSUED with correction_intent = RECOVERY_REQUIRED on CLOSED wallet | 200 returned. Recovery deferred (RECOVERY_DEFERRED). wallet_state remains CLOSED. No wallet debit. | Correction-on-CLOSED rule |

### 11.2 — Event emission tests

| # | Test description | Input | Expected result | Rule tested |
|---|---|---|---|---|
| E-01 | Duplicate inbound event — same eventId sent twice | POST to any endpoint with same event payload twice | Second call: 200 returned, no state change, no event published, DUPLICATE_EVENT_DISCARDED logged | §7 idempotency |
| E-02 | Published DEPOSIT_BALANCE_UPDATED payload matches ESR schema | Trigger any deposit ledger entry | Event payload in outbox_records contains exactly the fields in §4. No extra fields. No missing required fields. | §4 emission rules |
| E-03 | replayAwareOutbox.schedule() called inside @Transactional | Trigger deposit ledger entry | outbox_records row and deposit_ledger row have same transaction ID | §4 emit timing |
| E-04 | DEPOSIT_BALANCE_UPDATED emitted for every deposit mutation | Process DEVICE_WRITE_OFF_CONFIRMED that creates deposit entry | DEPOSIT_BALANCE_UPDATED in outbox_records. One event per entry. | INV-PS-08 |
| E-05 | entrySequence monotonically increasing | Two consecutive deposit entries for same csp_id | Second entry has entrySequence > first entry | §4 validation |
| E-06 | cashStatus = PENDING_SETTLEMENT for DEVICE_RETURN_CREDIT during active tenure | Process device return credit | cashStatus = PENDING_SETTLEMENT in emitted event | INV-PS-09 |
| E-07 | cashStatus = SETTLED only on SETTLEMENT_RELEASE | Process exit settlement release | cashStatus = SETTLED in SETTLEMENT_RELEASE event. All other entry types have PENDING_SETTLEMENT. | INV-PS-09 |
| E-08 | SETTLEMENT_EXECUTION_COMPLETE payload matches ESR schema | Complete both tranches | Event payload in outbox_records contains exactly the fields in §4. No extra fields. No missing required fields. exitFinancialStatus, settledAmount, residualAmount all present. | §4 emission rules |
| E-09 | SETTLEMENT_EXECUTION_COMPLETE emitted exactly once per settlementId | Complete settlement, then replay EXIT_TRIGGER_SETTLEMENT | First: event emitted. Second: idempotent skip. LOG_DUPLICATE_PUBLICATION_SUPPRESSED. | §4 exactly-once |
| E-10 | SETTLEMENT_EXECUTION_COMPLETE is SIDE-EFFECT-SENSITIVE — replay check | Replay event log | SETTLEMENT_EXECUTION_COMPLETE flagged as SIDE-EFFECT-SENSITIVE. Re-dispatch must verify downstream state before re-emitting. | §4 replay safety |
| E-11 | SETTLEMENT_EXECUTION_COMPLETE routed to XS and CS | Emit SETTLEMENT_EXECUTION_COMPLETE | HttpRoutingPublisher dispatches to exit-svc (required) and compensation-svc (required). | §4 routing targets |
| E-12 | LIABILITY_AUTO_ADJUSTED emitted on every auto-adjustment (PS-B11) | Trigger SETTLEMENT_LOCKED on wallet with liability > 0 | LIABILITY_AUTO_ADJUSTED emitted via @EventListener (INTERNAL — NOT in outbox_records, NOT dispatched). Payload: cspId, sourceCreditEventId, adjustedAmount, liabilityBefore, liabilityAfter, adjustedAt. Logged in wallet_audit_log. | PS-B11, §4, CEF v2.0 §7 |
| E-13 | LIABILITY_AUTO_ADJUSTED is INTERNAL — not routed via HttpRoutingPublisher (PS-B11) | Trigger auto-adjustment | LIABILITY_AUTO_ADJUSTED NOT dispatched to any external service. No HttpRoutingPublisher invocation for this event type. | PS-B11, §4 routing prohibition |

### 11.3 — Idempotency tests

Per template. Every endpoint receives duplicate dispatch. Second: 200, no change, DUPLICATE_EVENT_DISCARDED logged.

Additional: WITHDRAW_REQUEST dedup — same idempotency_token -> 200 + existing withdrawal_request_id. Execution dedup — withdrawal_id + execution_status uniqueness on withdrawal_executions.

### 11.4 — Boundary violation tests

| # | Test description | Expected result | Prohibition tested (§2) |
|---|---|---|---|
| B-01 | Attempt direct JDBC connection to another service's DB | Connection fails — RDS security groups block | §2 — no cross-DB |
| B-02 | Attempt RestClient call bypassing HttpRoutingPublisher | 403 from receiving service | §2 — no direct HTTP |
| B-03 | Attempt to publish event not owned by PS | Event Authority guard rejects | §2 — event authority |
| B-04 | Attempt outbox.schedule() outside @Transactional | namastack-outbox throws exception or event not persisted atomically | §2 — transactional scheduling |
| B-05 | Attempt to write back to Compensation OS | No endpoint exists. HttpRoutingPublisher has no route. | §2 — write-back prohibition |
| B-06 | Attempt to merge wallet ledger and deposit ledger | Schema diff shows two separate tables | §2 — INV-PS-11 |

### 11.5 — Schema invention tests

| # | Test description | Expected result |
|---|---|---|
| S-01 | State store contains no fields beyond §9.1 | Schema diff = zero unlisted fields. wallet_states and deposit_ledger separate tables. |
| S-02 | Service publishes no events beyond DEPOSIT_BALANCE_UPDATED, SETTLEMENT_EXECUTION_COMPLETE, WITHDRAWAL_INITIATED, WITHDRAWAL_COMPLETED, and WITHDRAWAL_FAILED | Event registry diff = zero unlisted events |
| S-03 | Service exposes no endpoints beyond §5, §6, and §6B | API surface diff = zero unlisted endpoints |
| S-04 | State machine contains exactly 5 wallet states | State enum = exactly 5 values: ACTIVE, HOLD, FROZEN, SETTLING, CLOSED |
| S-05 | No unlisted inbound event handlers | Endpoint mapping = exactly 9 consumed events + 3 commands + 3 read endpoints |
| S-06 | No unlisted dependencies | Dependency diff = zero. No DAS, QS, CCS, or ES dependencies. |
| S-07 | Event authority validation: DEPOSIT_BALANCE_UPDATED owned by PS per ESR | Emitter match = 100%. |
| S-08 | Replay safety classification: DEPOSIT_BALANCE_UPDATED = REPLAY-SAFE | Classification coverage = 100%. |
| S-09 | Exactly 1 INTERNAL event exists: LIABILITY_AUTO_ADJUSTED (PS-B11). 5 CANONICAL events: DEPOSIT_BALANCE_UPDATED, SETTLEMENT_EXECUTION_COMPLETE, WITHDRAWAL_INITIATED, WITHDRAWAL_COMPLETED, WITHDRAWAL_FAILED. | Internal event count = 1. CANONICAL event count = 5. LIABILITY_AUTO_ADJUSTED must NOT route via HttpRoutingPublisher. |
| S-10 | Parameter access: service reads only P158, P175, P176, P192. No other SPR params. | Config access diff = zero unlisted parameters. |

### 11.6 — Authorization tests

| # | Test description | Expected result |
|---|---|---|
| A-01 | Unauthorized service call to POST /payment/settlement-locked | ServiceAuthorizationFilter returns 403. LOG_UNAUTHORIZED_INBOUND. |
| A-02 | Missing X-Source-Service header | 403 returned. |
| A-03 | compensation-svc to POST /payment/settlement-locked | Passes. Handler executes. |
| A-04 | Authorized service to unmapped endpoint | 404. LOG_UNLISTED_EVENT_RECEIVED. |
| A-05 | compensation-svc to POST /payment/intervention-support-created | Passes. Handler executes. |
| A-06 | exit-svc to POST /payment/exit-trigger-settlement | Passes. Handler executes. |
| A-07 | custody-svc to POST /payment/device-write-off-confirmed | Passes. Handler executes. |
| A-08 | CSP App JWT to POST /payment/withdraw | Passes. Handler executes. |
| A-09 | compensation-svc to POST /payment/comp-posture-changed | Passes. Handler executes. |
| A-10 | Unauthorized service to POST /payment/comp-posture-changed | 403 returned. LOG_UNAUTHORIZED_INBOUND. |

### 11.7 — Cross-Service Chain Integration Tests

| Chain # | Chain Name | Test Cases | This Service's Role |
|---|---|---|---|
| Chain 4 | Economic Spine Settlement | 4.1: QS -> ES -> CS -> SETTLEMENT_LOCKED -> PS credits wallet. 4.2: SETTLEMENT_LOCKED -> reserve atomicity -> withdrawal gate recalculates. 4.3: COMP_INTERVENTION_SUPPORT_CREATED -> PS credits wallet. | Consumes SETTLEMENT_LOCKED and COMP_INTERVENTION_SUPPORT_CREATED from CS. Credits wallet. Reserves settlement. |
| Chain 9 | Exit Settlement | 9.1: EXIT_TRIGGER_SETTLEMENT(TRANCHE_1) -> PS transitions SETTLING, executes T1 settlement. 9.2: DEVICE_WRITE_OFF_CONFIRMED -> PS processes deposit impact. 9.3: EXIT_TRIGGER_SETTLEMENT(TRANCHE_2) -> PS executes deposit settlement. 9.4: SETTLING -> CLOSED. | Consumes EXIT_TRIGGER_SETTLEMENT from XS and DEVICE_WRITE_OFF_CONFIRMED from ACS. Executes exit tranches. Transitions to CLOSED. |

**Reference document:** Chain Integration Test Spec v2.0

### 11.8 — Adversarial Scenarios (Step 1.5 Part G)

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|----------|-------------|-------------------------------|-------------------|
| ADV-PS-01 | SETTLEMENT_LOCKED and COMP_INTERVENTION_SUPPORT_CREATED arrive simultaneously for same CSP — concurrent wallet mutation risk | Both handlers attempt to credit wallet_balance and execute liability auto-adjustment for the same csp_id. Without protection, a race condition could produce a double-credit or corrupt the liability ledger reconciliation. With optimistic locking (PS-B9): Two events arrive for same wallet. First reads version=1, computes credit + liability adjustment, writes version=2. Second reads version=1, computes its own credit + liability adjustment, attempts write → version mismatch → retry → re-reads version=2 → recomputes from fresh state (updated wallet_balance and liability_balance) → writes version=3. Both credits applied correctly. Ledger reconciliation (entitlement - wallet - liability = 0) holds after both complete. No cached intermediates during retry — every retry re-reads full current state. | INV-PAY-01 (ledger reconciliation = zero at every checkpoint) + INV-PS-12 (reservation atomicity) + PS-B9 (optimistic locking protocol — version column on wallet_states, WHERE version = :readVersion on UPDATE, max 3 retries). Per-CSP optimistic lock serializes concurrent mutations without blocking. No cross-CSP contention. | Send SETTLEMENT_LOCKED and COMP_INTERVENTION_SUPPORT_CREATED concurrently (parallel threads) for same csp_id with liability_balance > 0. Assert: (1) both return 200, (2) wallet_balance = pre-balance + settlement_net + intervention_amount - liability_adjustment, (3) liability_balance correctly reduced, (4) INV-PAY-01 reconciliation passes, (5) two separate settlement/credit records created, (6) no duplicate events emitted, (7) version incremented exactly twice (version=0 → version=2). |
| ADV-PS-02 | EXIT_TRIGGER_SETTLEMENT TRANCHE_2 arrives before TRANCHE_1 — out-of-order tranche | TRANCHE_2 handler checks wallet_state and tranche_1_completed flag. Wallet is ACTIVE (not SETTLING) and tranche_1_completed = false. State guard rejects: TRANCHE_2 requires wallet_state = SETTLING and tranche_1_completed = true. Return 422 + LOG_TRANCHE_ORDER_VIOLATION. No state change. No deposit settlement executed. TRANCHE_2 event remains in event log for retry after TRANCHE_1 completes. | INV-PAY-04 (settlement immutability — completed settlements cannot be reversed) + §3.2 WT-6/WT-9 state machine guards (TRANCHE_1 must precede TRANCHE_2). The two-phase tranche model enforces ordering: S5 (TRANCHE_1) transitions ACTIVE->SETTLING; S6 (TRANCHE_2) transitions SETTLING->CLOSED. No shortcut path exists. | Send EXIT_TRIGGER_SETTLEMENT with settlement_type = TRANCHE_2 to ACTIVE wallet (tranche_1_completed = false). Assert: (1) 422 returned, (2) wallet_state remains ACTIVE, (3) LOG_TRANCHE_ORDER_VIOLATION logged, (4) no deposit settlement records created, (5) no SETTLEMENT_EXECUTION_COMPLETE emitted. Then send TRANCHE_1 followed by TRANCHE_2 in order — assert both succeed. |
| ADV-PS-03 | CUSTODY_CARRY_FEE_ACCRUED arrives after SETTLEMENT_LOCKED for same cycle — late arrival for locked cycle | Carry fee handler reads settlement_records for csp_id. Finds entry with status = LOCKED for a cycle overlapping the carry fee's [cycle_start, cycle_end]. Locked cycle guard (PS-B7) activates: carry fee for the locked portion is rejected and forwarded to the next cycle per ESR late-arrival rule. Only the unlocked portion (if any) is applied to current wallet_balance. Return 200 + LOG_CARRY_FEE_LOCKED_CYCLE_FORWARD. No mutation to the locked settlement record. Settlement decomposability preserved — locked line items remain immutable. | INV-PAY-04 (completed settlements cannot be modified) + INV-PS-14 (settlement decomposability — locked line items are immutable, post-lock changes produce new adjustment line items). The locked cycle guard ensures late-arriving debits cannot retroactively alter a settlement that PS has already reserved and credited. | (1) Process SETTLEMENT_LOCKED for csp_id with cycle_id = C1. Assert settlement_records status = LOCKED. (2) Send CUSTODY_CARRY_FEE_ACCRUED with cycle overlapping C1. Assert: (a) 200 returned, (b) LOG_CARRY_FEE_LOCKED_CYCLE_FORWARD logged, (c) settlement_records for C1 unchanged (locked_amount, line items identical), (d) carry fee forwarded as adjustment line item for next cycle, (e) INV-PAY-01 reconciliation still passes. |

### §11.8 — Execution-Layer Tests (namastack-outbox + CEF v2.0)

> These tests verify distributed execution behavior specific to the v2.1 architecture. They are separate from business correctness tests above.

| Test ID | Test Name | Setup | Expected | CEF Reference |
|---|---|---|---|---|
| EX-01 | **namastack retry duplication** — same event dispatched twice by producer | Send SETTLEMENT_LOCKED to PS. While processing, send exact same event (same event_id, same payload) again. | Second delivery: processed_events finds existing row → HTTP 200 returned, LOG_DUPLICATE_EVENT_DISCARDED. No double credit. No double reservation. wallet_balance unchanged after second delivery. | CEF v2.0 §4, §2D.2 |
| EX-02 | **outbox_records row created for CANONICAL event** | Process SETTLEMENT_LOCKED that triggers SETTLEMENT_EXECUTION_COMPLETE. | After handler commit: outbox_records contains exactly one row for SETTLEMENT_EXECUTION_COMPLETE with this csp_id. processed_at = NULL (not yet dispatched). Payload contains real settlementId (not UUID.randomUUID()). | CEF v2.0 §4.1, CLAUDE.md Rule 10 |
| EX-03 | **outbox_records NOT created for INTERNAL event** | Process SETTLEMENT_LOCKED on wallet with liability > 0 (triggers LIABILITY_AUTO_ADJUSTED). | LIABILITY_AUTO_ADJUSTED event logged in wallet_audit_log. NO row in outbox_records for LIABILITY_AUTO_ADJUSTED. | CEF v2.0 §7 |
| EX-04 | **ReplayAwareOutbox suppresses emission during replay** | Set ReplayModeContext.isReplay() = true. Process SETTLEMENT_LOCKED. | State mutation executes (wallet_balance updated). NO row in outbox_records. LOG_REPLAY_EMISSION_SUPPRESSED logged. After clearing replay mode, next event emits normally (outbox_records row created). | CEF v2.0 §3.3, §2D.4 |
| EX-05 | **Command event skipped during replay** | Set replay = true. Send EXIT_TRIGGER_SETTLEMENT (COMMAND class). | processed_events row with status = REPLAY_SKIPPED. No state mutation. No outbox_records row. HTTP 200 returned. | CEF v2.0 §3.3, §2D.4 |
| EX-06 | **Late routed event returns HTTP 200** | Process two events for same csp_id. First event timestamp = T2, second = T1 (T1 < T2). First arrives and processes. Second arrives after watermark. | Second event: processed_events status = FAILED, failure_context = LATE_EVENT_REJECTED. HTTP response = 200 (NOT 4xx). LOG_LATE_EVENT_REJECTED logged. namastack would mark delivery as complete (not retry). | CEF v2.0 §1.3, §2D.5 |
| EX-07 | **CorrelationFilter populates MDC** | Send event with headers: X-Correlation-Id = "corr-123", X-Causation-Event-Id = "cause-456", X-Source-Service = "compensation-svc". | After CorrelationFilter: MDC.get("correlationId") = "corr-123", MDC.get("causationEventId") = "cause-456", MDC.get("actor") = "compensation-svc". Emitted event in outbox_records payload contains correlationId = "corr-123". | CEF v2.0 §9, §2D.1 |
| EX-08 | **OutboxContextProvider bridges async boundary** | Process event that emits CANONICAL event. Verify outbox_records payload after commit. | outbox_records payload JSON contains correlationId (non-null), causationEventId (non-null), actor (non-null). These were propagated from MDC at schedule() time to handler fire time via WiomOutboxContextProvider. | CEF v2.0 §9, §2D.3 |
| EX-09 | **Permit.io denies unauthorized caller** | Send event to EventController with X-Source-Service = "unknown-svc". Permit.io PDP configured to deny this caller. | ServiceAuthorizationFilter returns HTTP 403. No state change. No processed_events row. No outbox_records row. | CEF v2.0 §5.1, §2D.2 |
| EX-10 | **Data captured at schedule time (settlementId threading)** | Process SETTLEMENT_LOCKED that creates settlement_records row. Then trigger exit settlement that emits SETTLEMENT_EXECUTION_COMPLETE. | outbox_records payload for SETTLEMENT_EXECUTION_COMPLETE contains settlementId = the real PK from settlement_records (not UUID.randomUUID()). settlementId exists in settlement_records table. | CLAUDE.md Rule 10, §2D.3 |
| EX-11 | **Ordering buffer holds and reorders** | Send two events for same csp_id: first event_timestamp = T2, then event_timestamp = T1 (T1 < T2). Both within 30s buffer window. | Both held in buffer. On flush: T1 processed first, T2 processed second. Both in processed_events with status = PROCESSED. | CEF v2.0 §1.2, §2D.2 |
| EX-12 | **Ingress canonical emission** | Send WITHDRAW_REQUEST via IngressController. | On success: wallet_balance debited AND outbox_records contains WITHDRAWAL_INITIATED row. If state changed but no outbox row → test FAILS. | CEF v2.0 §5.4, §2D.6 |
| EX-13 | **JacksonConfig global snake_case** | Serialize any event record without @JsonProperty annotations via ObjectMapper. | All JSON keys are snake_case. No camelCase keys in wire format. | CEF v2.0 §8, CLAUDE.md Rule 2 |
| EX-14 | **No direct Outbox injection** | Scan all @Service/@Component classes in PS codebase. | No field of type `Outbox` injected directly. Only `ReplayAwareOutbox` allowed. | CLAUDE.md Rule 9 |

---

## §12 — Open Issues

| Issue ID | Section | Description | Blocking? | Temporary assumption (if approved) | Resolution |
|---|---|---|---|---|---|
| OI-PS-01 | §3.2 (WT-1/WT-2/WT-3/WT-4/WT-5) | Wallet state transitions for HOLD and FROZEN are driven by upstream posture state changes. The Scaffold v2.12 does not show PS consuming any posture change event (COMP_SETTLEMENT_STATUS_UPDATED, ENFORCEMENT_POSTURE_UPDATED, or dedicated posture signal). The OS doc (§4.2) says "wallet state follows Compensation posture state" but no event carries this signal to PS. How does PS learn of posture changes? | ~~Yes~~ | ~~PS currently has no mechanism to learn of HOLD/FROZEN transitions.~~ | **RESOLVED** — COMP_POSTURE_CHANGED event now delivered from compensation-svc to PS at POST /payment/comp-posture-changed. Posture-to-wallet mapping: FULL->ACTIVE, FINANCIAL_HOLD->HOLD, PAYOUT_FROZEN->FROZEN. Added to §5, §2C, §7. |
| OI-PS-02 | §5 | OS doc §7.1 lists several signals PS "reads from" (carry fee debit from ACS, damage/loss debit from ACS, custody confirmation from ACS, posture state from CS, integrity freeze from Enforcement) but these are NOT in the Scaffold v2.12 or Routing Registry v1.10 as PS consumers. The Scaffold lists exactly 4 consumed events. Either (a) these signals are intended to flow through SETTLEMENT_LOCKED (CS aggregates them), or (b) the Scaffold/Routing Registry needs amendment. | ~~Yes~~ | ~~Build spec implements only the 4 events from Scaffold.~~ | **RESOLVED** — All 8 OS §7.1 sources now routed. Analysis: (1) carry fee debit — via SETTLEMENT_LOCKED line items from CS; (2) damage/loss debit — via DEVICE_WRITE_OFF_CONFIRMED from ACS; (3) custody confirmation — via DEVICE_WRITE_OFF_CONFIRMED from ACS; (4) posture state — via COMP_POSTURE_CHANGED from CS (new); (5) SETTLEMENT_LOCKED from CS; (6) COMP_INTERVENTION_SUPPORT_CREATED from CS; (7) EXIT_TRIGGER_SETTLEMENT from XS; (8) integrity freeze — subsumed by COMP_POSTURE_CHANGED (PAYOUT_FROZEN posture). PS now consumes 5 events + 1 command. |
| OI-PS-03 | §3.3 | Scaffold v2.12 lists PaymentStateStore primary key as `obligation_id`, but the OS doc uses csp_id as the primary entity. This spec uses csp_id as primary key for wallet_states (one wallet per CSP per ASM-PAY-03). The obligation_id may refer to individual settlement obligations. | No | csp_id used as primary key. obligation_id may be used as settlement_records primary key. | OPEN |
| OI-PS-04 | §6 | Withdrawal execution model: OS says "evaluated at batch time, not click time" with T+1 banking. This spec creates withdrawal_requests on command but actual bank execution (withdrawal_executions) happens at batch time. The batch execution mechanism (scheduled job vs external trigger) is not specified in the Scaffold. | No | Withdrawal command creates a request. Batch creates execution. Deferred to ops/infra. | OPEN |
| OI-PS-05 | §5 | OS doc §7.1 lists deposit ledger entries for DEVICE_RETURN_CREDIT (from CUSTODY_STATE_CHANGED), DAMAGE_CLAIM and LOSS_RECOVERY (from CUSTODY_CONDITION_CLASSIFIED). These ACS events are NOT routed to PS per Routing Registry v1.10. Only DEVICE_WRITE_OFF_CONFIRMED is routed to PS. How does PS learn of device returns, damage claims, and loss recovery? Either (a) these flow through SETTLEMENT_LOCKED from CS, (b) they flow through a different event, or (c) Routing Registry needs amendment. | ~~Yes~~ | ~~Currently only DEVICE_WRITE_OFF_CONFIRMED handled.~~ | **RESOLVED** — 3 ACS events (CUSTODY_STATE_CHANGED, CUSTODY_CONDITION_CLASSIFIED, DEVICE_WRITE_OFF_CONFIRMED) are now routed to PS. CUSTODY_STATE_CHANGED delivers DEVICE_RETURN_CREDIT entries. CUSTODY_CONDITION_CLASSIFIED delivers DAMAGE_CLAIM and LOSS_RECOVERY entries. DEVICE_WRITE_OFF_CONFIRMED delivers write-off and deposit forfeiture. All 3 already present in spec as consumed events. |

**Section status:**
- [x] All blocking issues resolved (OI-PS-01, OI-PS-02, OI-PS-05 RESOLVED)
- [ ] All temporary assumptions approved by Satyam
- [ ] Section marked CLEAR — approved for build

---

## §13 — Template Gate Condition Verification

All 14 gate conditions verified:

- [x] §12 has open issues documented (0 blocking — OI-PS-01, OI-PS-02, OI-PS-05 RESOLVED; 2 non-blocking remain)
- [x] No placeholder text remains anywhere in the document
- [x] No bracketed fill markers `[ ]` remain in any section
- [x] Every §8 failure row has structured log code
- [x] Every §1 invariant has enforcement mechanism and violation pattern
- [x] §2C Approved Inputs complete — all input types listed (7 events + 3 reads + 3 commands + namastack-outbox retry)
- [x] §2C Timer Detail complete — P192 withdrawal execution timeout sweep (internal scheduled job, not external dependency)
- [x] §3.4 Parameter Bindings lists all 4 SPR parameters (P158, P175, P176, P192). No external reads.
- [x] Every §4 event has Classification (CANONICAL) and Replay safety (DEPOSIT_BALANCE_UPDATED=REPLAY-SAFE, SETTLEMENT_EXECUTION_COMPLETE=SIDE-EFFECT-SENSITIVE, WITHDRAWAL_INITIATED=SIDE-EFFECT-SENSITIVE, WITHDRAWAL_COMPLETED=REPLAY-SAFE, WITHDRAWAL_FAILED=REPLAY-SAFE)
- [x] Every §5 consumed event has State derivation and Semantic validation
- [x] Every §5 endpoint has authorization check
- [x] Every §5 endpoint has idempotency check
- [x] §6B Read Interface endpoints listed (wallet-summary, earnings, deposits)
- [x] §9.5 Flyway migrations listed with file names (V1–V8)
- [x] §11.7 Chain test coverage declared

**NOTE:** All 3 previously blocking issues (OI-PS-01, OI-PS-02, OI-PS-05) are now RESOLVED. 2 non-blocking issues remain (OI-PS-03, OI-PS-04).

---

## §14 — Version History

| Version | Date | Changes |
|---|---|---|
| v1.5 | March 27, 2026 | **Execution-layer update for Backend Architecture v2.1.** No business behavior changes. All handlers, guards, state transitions, events, payloads identical to v1.4. Changes: (1) Spring Modulith → namastack-outbox throughout. publishEvent() → replayAwareOutbox.schedule(). (2) event_publication / event_publication_archive → outbox_records (namastack-managed). V10 migration added. (3) Auth: ServiceAuthorizationFilter now backed by Permit.io PDP (mTLS identity). X-Source-Service = logging only, not authorization. (4) §9.3 rewritten for namastack outbox_records. (5) §10 recovery updated for namastack continuous polling (not restart-only). (6) processed_events schema aligned to CEF v2.0 §4.2 (6 fields, PK = event_id + partition_key, 5 status values). (7) Cover page: Backend Architecture v2.1, CEF v2.0 added. (8) §5 all handler retry behavior: "Modulith retries" → "namastack-outbox retries per configured policy." (9) §8 failure handling: dispatch failure and lock exhaustion recovery updated for namastack. (10) Agent rule updated to reference CEF v2.0 + CLAUDE.md v2.0. |
| v1.0 | March 21, 2026 | Initial build spec. Payment OS v1.7 LOCKED. Template v2.4. ESR v2.18. SPR v1.17. Scaffold v2.9. 5 wallet states, 9 transitions, 1 event emitted, 4 events consumed, 1 command, 3 SPR params, 0 timers. 5 open issues identified (3 blocking: posture signal delivery, OS §7.1 signal coverage gap, deposit entry event routing). |
| v1.0.1 | March 22, 2026 | OI resolution patch. SPR v1.17. ESR v2.18 (116 events). Added COMP_POSTURE_CHANGED consumed event (resolves OI-PS-01). Added SETTLEMENT_EXECUTION_COMPLETE emitted event. Resolved OI-PS-01 (posture delivery), OI-PS-02 (all 8 sources routed), OI-PS-05 (4 ACS events routed: CUSTODY_CARRY_FEE_ACCRUED, CUSTODY_STATE_CHANGED, CUSTODY_CONDITION_CLASSIFIED, DEVICE_WRITE_OFF_CONFIRMED). 5 consumed events + 1 command. 2 emitted events. 0 blocking OIs remain. |
| v1.0.2 | March 22, 2026 | Step 1.5 mechanical fixes (PS-B2/B4/B5/B7/B8). PS-B2: CUSTODY_STATE_CHANGED valid (state, reason) pairs enumerated. PS-B4: COMP_POSTURE_CHANGED enum values added to ESR. PS-B5: CUSTODY_CARRY_FEE_ACCRUED payload field names normalized to ESR snake_case. PS-B7: Locked cycle guard added to CUSTODY_CARRY_FEE_ACCRUED, CUSTODY_STATE_CHANGED, CUSTODY_CONDITION_CLASSIFIED — late arrivals forwarded to next cycle per ESR governance. PS-B8: EC-05 "Fact exists" formally defined; P36 forced closure SETTLEMENT_EXECUTION_COMPLETE emission clarified. |
| v1.1 | March 22, 2026 | 5 PS design decisions executed (PS-B1/B3/B9/B10/B11). **PS-B1:** COMP_POSTURE_CHANGED handler rewritten as authoritative overwrite — PS never second-guesses CS posture; same/lower precedence still overwrites. Test T-35 added (reversed timestamp order). **PS-B3:** DEVICE_WRITE_OFF_CONFIRMED custody gate logic replaced — PS now consumes explicit `satisfies_custody_gate` boolean from ACS payload instead of inferring gate satisfaction. Field added to inbound payload schema. **PS-B9:** Optimistic locking added to wallet_states (`version` column, default 0). All §5 handlers must use WHERE version = :readVersion on UPDATE. Max 3 retries. Exhaustion = 503 + LOG_PS_OPTIMISTIC_LOCK_EXHAUSTED. §7 idempotency and §8 failure handling updated. **PS-B10:** Mandatory tranche_2_gate_satisfied guard added to EXIT_TRIGGER_SETTLEMENT TRANCHE_2. Gate false = 422 + LOG_TRANCHE2_CUSTODY_GATE_NOT_SATISFIED. `tranche_2_gate_satisfied` field added to wallet_states. Test T-36 added. **PS-B11:** LIABILITY_AUTO_ADJUSTED added as INTERNAL event (no routing). Emitted on every liability auto-adjustment. Payload per ESR v2.19. Tests T-37, E-12, E-13 added. S-09 updated. |
| v1.2 | March 23, 2026 | **Payment OS v1.8 amendment — withdrawal lifecycle + cross-ledger transfer.** (1) §4: +3 CANONICAL emitted events: WITHDRAWAL_INITIATED (SIDE-EFFECT-SENSITIVE), WITHDRAWAL_COMPLETED (REPLAY-SAFE), WITHDRAWAL_FAILED (REPLAY-SAFE). Full payload tables per ESR. PS emits 5 canonical + 1 internal. (2) §3.3: withdrawal_records table expanded — added bank_account_masked, bank_reference, failure_reason, initiated_at, completed_at, failed_at, version columns. INITIATED/COMPLETED/FAILED added to withdrawal_status enum. (3) §1: +5 invariants INV-PS-17 (3-state lifecycle), INV-PS-18 (INITIATED atomicity), INV-PS-19 (P192 timeout), INV-PS-20 (cross-ledger ACTIVE gate + atomicity), INV-PS-21 (terminal immutability). (4) §3.4: P192 (PA_WITHDRAWAL_TIMEOUT) added. (5) §6: WITHDRAW_REQUEST updated with 3-state lifecycle (INITIATED on bank transfer, COMPLETED/FAILED on callback). (6) §4.6: Cross-ledger transfer logic added (wallet → security deposit, ACTIVE gate, atomic). CROSS_LEDGER_TRANSFER_IN entry_type added to deposit_ledger. (7) §9.5: V7 migration for withdrawal lifecycle expansion. (8) Scaffold v2.9, Routing Registry v1.10 aligned. |
| v1.4 | March 24, 2026 | **PS v1.4 addendum — read endpoints, bank account registration, SECURITY_PAID enum.** (1) §2C: +4 approved inputs — 3 read endpoints (WALLET_SUMMARY_READ, EARNINGS_READ, DEPOSITS_READ via API Gateway) + 1 command (REGISTER_BANK_ACCOUNT from onboarding-svc). Total approved inputs: 7 events + 3 reads + 3 commands + namastack-outbox retry. (2) §3.3: +csp_bank_accounts table (bank account registration for withdrawal). deposit_ledger entry_type enum +SECURITY_PAID (7→8 values), aligns with ESR v2.19. (3) §6: +register-bank-account command (onboarding-svc, ServiceAuthorizationFilter). (4) §6B: New read interface section — wallet-summary, earnings, deposits (all read-only, JWT/OAuth, paginated). (5) §9.5: V8 migration (csp_bank_accounts + SECURITY_PAID enum). Scaffold v2.15→v2.16. No OS/ESR/SPR/RA changes. |
| v1.3 | March 23, 2026 | **5 blockers + 2 minor fixes.** **(Blocker 1) Withdrawal lifecycle separation:** Single `withdrawal_records` table replaced with two entities — `withdrawal_requests` (internal orchestration: REQUESTED/QUEUED/REJECTED/DELAYED, no canonical events, no wallet mutations, no state machine) and `withdrawal_executions` (OS-governed money state: INITIATED/COMPLETED/FAILED, exactly 3 states, wallet debit at INITIATED only). §4 WITHDRAWAL_INITIATED emits at execution INITIATED, not request REQUESTED. §6 command creates request, returns request_id. §7 request dedup = idempotency_token; execution dedup = withdrawal_id + execution_status. §8 P192 timeout on execution INITIATED only. §11 tests T-38 through T-46 added. **(Blocker 2) Cross-ledger entry types:** CROSS_LEDGER_TRANSFER_IN replaced with OS-defined names — deposit credit = SECURITY_FROM_WALLET, wallet debit = NETBOX_SECURITY_DEDUCTION. Permitted entry types: SECURITY_PAID, SECURITY_FROM_WALLET, NETBOX_SECURITY_DEDUCTION, FPV_DEDUCTION, FPV_RELEASED. **(Blocker 3) SETTLEMENT_EXECUTION_COMPLETE terminal only:** Removed Tranche 1 emission. Event emits ONLY when all tranches complete OR forced closure (P36). PS_TRANCHE_1_COMPLETE as INTERNAL audit event noted. Tests T-44/T-45/T-46 added. **(Blocker 4) Pessimistic locking purged:** ADV-PS-01 rewritten in optimistic locking terms. All SELECT FOR UPDATE and pessimistic references deleted. PS uses optimistic locking only (PS-B9). **(Blocker 5) SETTLEMENT_CORRECTION_ISSUED handler:** Full consumed event handler added to §5. §7 idempotency added (correction_event_id). §8 failure rows added (non-existent ref, negative balance, CLOSED wallet). §11 tests T-47/T-48/T-49/T-50 added. Consumed event count: 9 events + 2 commands. **(Minor 1) Withdrawal dedup key:** csp_id + amount + date replaced with idempotency_token (client-supplied, UNIQUE). **(Minor 2) Scheduler dependency:** §2B updated — internal periodic timer for P192 sweep documented as internal scheduled job, not external dependency. |

---

## Sign-Off

| Role | Name | Date | Status |
|---|---|---|---|
| System Designer (SD1) | Mukul | 2026-03-24 | APPROVED |
| System Designer (cross-review) | Adit | — | Pending |
| Architecture gate | Satyam | — | Pending |

**Gate conditions — all must be true before sign-off is valid:**
- [x] §12 is CLEAR — no blocking open issues remain (OI-PS-01, OI-PS-02, OI-PS-05 RESOLVED)
- [x] No placeholder text remains anywhere in the document
- [x] No bracketed fill markers `[ ]` remain in any section
- [x] Every §8 failure row has a structured log code specified
- [x] Every §1 invariant has an enforcement mechanism and violation pattern specified
- [x] §2C Approved Inputs is complete — no unlisted input types (7 events + 3 reads + 3 commands)
- [x] §2C Timer Detail is complete — P192 withdrawal execution timeout sweep (internal scheduled job, not external dependency)
- [x] §3.4 Parameter Bindings lists every SPR parameter (P158, P175, P176, P192)
- [x] Every §4 event has Classification and Replay safety specified (5 events: CANONICAL)
- [x] Every §5 consumed event has State derivation and Semantic validation specified
- [x] Every §5 endpoint has an authorization check specified
- [x] Every §5 endpoint has an idempotency check specified
- [x] §6B Read Interface endpoints listed (wallet-summary, earnings, deposits)
- [x] §9.5 Flyway migrations listed with exact file names (V1–V8)
- [x] §11.7 Chain test coverage declared
- [x] No Invention Declaration — signed by SD1, OS→Spec trace table complete, all rows TRACED

**Spec status on sign-off:** APPROVED v1.4 — 0 BLOCKING ISSUES. v1.4 addendum: +3 read endpoints, +1 command, +1 table, +1 enum value. Ready for cross-review pending Satyam approval of non-blocking OI-PS-03, OI-PS-04.

---

## No Invention Declaration (MANDATORY — Hard Gate)

> I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every state, event, transition, guard, and parameter in this spec has direct authority in Payment & Settlement OS v1.8 (LOCKED). If any behaviour was unclear in the OS, I have flagged it as an open item — I have not filled the gap with spec-layer invention.

**Signed:** Mukul (SD1) | **Date:** 2026-03-24
**Cross-reviewed:** _______________ (Adit, SD2) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

## OS → Spec Trace Table (MANDATORY — Template v2.5)

> Every state, event, transition, and parameter in this spec traces to Payment & Settlement OS v1.8 (LOCKED).

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| State: ACTIVE | §3.1 | Payment OS v1.8 §4.1 | TRACED |
| State: HOLD | §3.1 | Payment OS v1.8 §4.1 | TRACED |
| State: FROZEN | §3.1 | Payment OS v1.8 §4.1 | TRACED |
| State: SETTLING | §3.1 | Payment OS v1.8 §4.1 | TRACED |
| State: CLOSED (terminal) | §3.1 | Payment OS v1.8 §4.1 | TRACED |
| Transition: WT-1 (ACTIVE → HOLD) | §3.2 | Payment OS v1.8 §4.2 | TRACED |
| Transition: WT-2 (HOLD → ACTIVE) | §3.2 | Payment OS v1.8 §4.2 | TRACED |
| Transition: WT-3 (ACTIVE → FROZEN) | §3.2 | Payment OS v1.8 §4.2 | TRACED |
| Transition: WT-4 (HOLD → FROZEN) | §3.2 | Payment OS v1.8 §4.2 | TRACED |
| Transition: WT-5 (FROZEN → ACTIVE) | §3.2 | Payment OS v1.8 §4.2 | TRACED |
| Transition: WT-6 (ACTIVE → SETTLING) | §3.2 | Payment OS v1.8 §4.2 | TRACED |
| Transition: WT-7 (HOLD → SETTLING) | §3.2 | Payment OS v1.8 §4.2 | TRACED |
| Transition: WT-8 (FROZEN → SETTLING) | §3.2 | Payment OS v1.8 §4.2 | TRACED |
| Transition: WT-9 (SETTLING → CLOSED) | §3.2 | Payment OS v1.8 §4.2 | TRACED |
| Emitted: DEPOSIT_BALANCE_UPDATED | §4 | Payment OS v1.8 §7.2 | TRACED |
| Emitted: SETTLEMENT_EXECUTION_COMPLETE | §4 | Payment OS v1.8 §7.2 | TRACED |
| Emitted: ASSET_LIABILITY_SETTLED | §4 | Payment OS v1.8 §7.2 | TRACED |
| Emitted: WITHDRAWAL_INITIATED | §4 | Payment OS v1.8 §7.2 | TRACED |
| Emitted: WITHDRAWAL_COMPLETED | §4 | Payment OS v1.8 §7.2 | TRACED |
| Emitted: WITHDRAWAL_FAILED | §4 | Payment OS v1.8 §7.2 | TRACED |
| Inbound: SETTLEMENT_LOCKED | §5 | Payment OS v1.8 §7.1 | TRACED |
| Inbound: COMP_INTERVENTION_SUPPORT_CREATED | §5 | Payment OS v1.8 §7.1 | TRACED |
| Inbound: EXIT_TRIGGER_SETTLEMENT | §5 | Payment OS v1.8 §7.1 (COMMAND) | TRACED |
| Inbound: DEVICE_WRITE_OFF_CONFIRMED | §5 | Payment OS v1.8 §7.1 | TRACED |
| Inbound: CUSTODY_CARRY_FEE_ACCRUED | §5 | Payment OS v1.8 §7.1 | TRACED |
| Inbound: CUSTODY_STATE_CHANGED | §5 | Payment OS v1.8 §7.1 | TRACED |
| Inbound: CUSTODY_CONDITION_CLASSIFIED | §5 | Payment OS v1.8 §7.1 | TRACED |
| Inbound: CUSTODY_CONFIRMED | §5 | Payment OS v1.8 §7.1 | TRACED |
| Inbound: COMP_POSTURE_CHANGED | §5 | Payment OS v1.8 §7.1 | TRACED |
| Inbound: SETTLEMENT_CORRECTION_ISSUED | §5 | Payment OS v1.8 §7.1 | TRACED |
| Param: P158 (PA_MIN_WITHDRAWAL) | §3.4 | Payment OS v1.8 §5 | TRACED |
| Param: P175 (PA_WITHDRAWAL_DAYS) | §3.4 | Payment OS v1.8 §5 | TRACED |
| Param: P176 (PA_SETTLEMENT_TRANCHE_SIZE) | §3.4 | Payment OS v1.8 §5 | TRACED |
| Param: P192 (PA_WITHDRAWAL_TIMEOUT) | §3.4 | Payment OS v1.8 §5 | TRACED |

---

**Spec status:** APPROVED FOR BUILD — v1.5 execution-layer update (v2.1 architecture alignment). Business behavior unchanged from v1.4. Pending Satyam sign-off.

---
*PS Build Spec v1.5 | Payment Service | March 27, 2026 | Template v2.5 | SPR v1.17 | ESR v2.19 | Scaffold v2.16 | CEF v2.0 | Payment OS v1.8 | Backend Architecture v2.1*
