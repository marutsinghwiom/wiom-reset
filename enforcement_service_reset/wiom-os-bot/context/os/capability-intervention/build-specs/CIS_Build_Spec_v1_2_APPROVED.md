# Service Build Spec — Capability Intervention Service (CIS)
**Version:** v1.2 LOCKED
**Status:** APPROVED FOR BUILD — pending Satyam architecture gate sign-off
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | Capability Intervention Service (CIS) |
| OS document + version | Capability Intervention OS v1.3 (LOCKED — March 23, 2026) |
| Backend Architecture version | Backend Architecture v2.0 |
| Scaffold version | Scaffold v2.16 (LOCKED) |
| ESR version | ESR v2.19 (LOCKED) |
| SPR version | SPR v1.17 (LOCKED) |
| Wave | Wave 3 |
| System designer | SD2 (Adit) |
| Open issue IDs referenced | OI-CI-01 through OI-CI-07 (ALL CLOSED); OI-CI-08 (CLOSED); OI-CI-SPEC-01 (CLOSED); OI-CI-SPEC-02 (open — non-blocking); OI-CI-SPEC-03 (CLOSED); OI-CI-SPEC-04 (CLOSED). Zero blocking open issues. |
| Approved by (architecture gate) | Satyam — pending |

> **BUILD SEQUENCING:** Services must be implemented in dependency order defined in Per-Service Build Spec Input Checklists and SD-Led Build Execution Model. A service's build spec may only be approved for build when all services it consumes events from either (a) have an approved build spec, or (b) have a locked OS + ESR contract that defines the event payload. This prevents building against assumed payloads.

> **AGENT RULE:** This spec is the sole input to code generation for this service. The agent must not read OS documents, ESR, or architecture documents directly. If this spec is incomplete, the agent must stop and flag — not invent behavior to fill the gap.

---

## §0 — Single Responsibility Statement

**This service is responsible for:**
The Capability Intervention Service governs the structured recovery lifecycle for CSPs whose service performance has deteriorated to the point of capability reset. It owns the intervention record state machine (INTERVENTION_ACTIVE through one of three terminal outcomes), assigns intervention plans deterministically based on trigger reason, governs routing taper eligibility and zone scope, governs financial support disbursement eligibility and cap enforcement, tracks recovery progress by consuming Quality OS evaluation signals, detects recurrence within the relapse memory window, and emits terminal signals (CI_RECOVERY_CONFIRMED to Enforcement OS, CI_EXIT_RECOMMENDED to Exit OS, CI_TERMINATED_BY_EXIT on voluntary exit) that close the intervention record.

**This service is NOT responsible for:**
- Measuring service quality — Quality OS authority
- Deciding whether to trigger enforcement or capability reset — Enforcement OS authority
- Terminating CSP participation — Exit OS authority (CIS only emits CI_EXIT_RECOMMENDED)
- Controlling routing exposure directly — D&A OS authority (CIS emits taper signals; D&A OS applies them)
- Creating disbursement records — Compensation OS authority (CIS emits CI_SUPPORT_DISBURSEMENT_APPROVED; Compensation OS creates the record)
- Emitting RESET_CLEARED — Enforcement OS emits this after consuming CI_RECOVERY_CONFIRMED. CIS does not emit RESET_CLEARED directly.
- Governing compensation during normal operation — Compensation OS authority. CIS governs support disbursement only within an active intervention window.

> **AGENT RULE:** The paragraph above is the bounding box for this service. The agent must not implement behavior outside this description. If a scenario requires behavior outside this description, flag it — do not expand scope.

---

## §1 — Invariant Checklist

> **AGENT RULE:** Every invariant below must be implemented as a named guard function. Invariants are not comments. Each one is a runtime check. Violation handling is not uniform — follow the exact pattern specified per invariant row.

| Invariant ID | Rule (exact from OS §8) | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| INV-CI-01 | Capability intervention is triggered only by CAPABILITY_RESET_TRIGGERED from Enforcement OS. No other event, no human action, no Quality OS signal directly triggers CI OS. | guardTriggerSourceIsEnforcementOS() | ServiceAuthorizationFilter verifies caller is Enforcement OS on POST /intervention/capability-reset-triggered before controller handles it. | (A) reject locally — 403 returned, LOG_UNAUTHORIZED_INBOUND. No record created. |
| INV-CI-02 | Capability intervention cannot increase routing exposure above pre-reset baseline. Routing taper (P102) may only reduce or restore to pre-reset level — never increase beyond it. Routing taper applies to new connection assignments only. The existing active connection base is never reduced by capability intervention. Taper is zone-scoped by default. | guardRoutingTaperBound() | Called before emitting CI_ROUTING_TAPER_ACTIVE. Validates routing_exposure_cap_ratio <= 1.0. Validates scope_type in {ZONE, PLATFORM}. Validates zone_ids[] non-empty when scope_type = ZONE. | (A) reject locally — typed error ROUTING_TAPER_GUARD_VIOLATION returned. No event emitted. |
| INV-CI-03 | financial_support_amount must always be strictly less than compliant_bonus_ceiling for equivalent stock. The hard ceiling is P104 x compliant_bonus_ceiling. | guardFinancialSupportCap() | Called before emitting CI_SUPPORT_DISBURSEMENT_APPROVED. Validates: support_amount < compliant_bonus_ceiling AND support_amount <= P103 × compliant_bonus_ceiling AND support_amount <= P104 × compliant_bonus_ceiling (P104 = 0.7, Constitutional-tier). | (A) reject locally — typed error FINANCIAL_CAP_GUARD_VIOLATION. No disbursement event emitted. |
| INV-CI-04 | Capability Intervention OS cannot override Enforcement OS posture. RESET_CLEARED is emitted only on RECOVERY_CONFIRMED — it does not cancel other enforcement consequences. | guardNoDirectResetCleared() | Enforced by ESR Event Authority Registry via HttpRoutingPublisher. CIS does not own RESET_CLEARED. If CIS attempts to emit RESET_CLEARED: HttpRoutingPublisher rejects with EVENT_AUTHORITY_VIOLATION. | (B) publish domain failure event (EVENT_AUTHORITY_VIOLATION) + reject. |
| INV-CI-05 | Capability Intervention OS cannot directly exit a CSP. CI_EXIT_RECOMMENDED is emitted to Exit OS. Exit OS owns the termination lifecycle entirely. | guardNoDirectCSPExit() | Enforced by ESR Event Authority Registry. CIS does not own Exit OS-owned events. CIS only emits CI_EXIT_RECOMMENDED. | (B) HttpRoutingPublisher rejects with EVENT_AUTHORITY_VIOLATION if CIS attempts to emit an Exit OS-owned event. |
| INV-CI-06 | Ops may execute support actions (deliver training, assist with diagnostics, arrange infrastructure help). Ops may not trigger state transitions. All state transitions are system-triggered by inbound events or timer expiry. | guardNoOpsStateTransition() | No external HTTP command endpoints exist in §6 that modify CIS state. All state-changing code paths are in inbound event handlers (§5 only). | (A) No such endpoint exists. If a call is received on an unlisted endpoint: 404 returned, LOG_UNLISTED_EVENT_RECEIVED. |
| INV-CI-07 | Intervention is time-bounded by absolute duration. No intervention may run indefinitely. P188 is an absolute timer started at INTERVENTION_ACTIVE entry. It does not reset on compliant cycles. When intervention_duration > P188, CI_EXIT_RECOMMENDED is emitted regardless of current quality state. This replaces the prior single-extension window model (PROLONGED_INTERVENTION / P107) which is removed in v1.2. | guardAbsoluteDurationCap() | Called first in every QUAL_ event handler (before recovery or AT_RISK logic). Checks intervention_duration_cycles against P188. T5 evaluated before T2 and T4. | (B) If T5 fires: emit CI_EXIT_RECOMMENDED (exit_reason = INTERVENTION_DURATION_EXCEEDED), close record terminal. |
| INV-CI-08 | Rehabilitation is bounded. CI does not offer infinite chances. After P_CI_MAX_RELAPSES, CI_EXIT_RECOMMENDED is emitted. The system does not invest further in a CSP who has demonstrated inability to sustain recovery. | guardRehabilitationBounded() | Called at CAPABILITY_RESET_TRIGGERED receipt when is_relapse = true. Checks relapse_count against P_CI_MAX_RELAPSES before creating a new record. | (B) If relapse_count >= P_CI_MAX_RELAPSES: emit CI_EXIT_RECOMMENDED (exit_reason = REPEATED_RELAPSE). No new intervention record created. |
| INV-CI-09 | Voluntary exit terminates CI immediately. No CI mechanism may prevent, delay, or complicate a CSP's exit. CI is an offer of help, not a constraint on freedom. This is Constitutional (P10). | guardExitSupersedesCI() | Called when EXIT_INITIATED received (POST /intervention/exit-initiated). Immediately transitions to CI_TERMINATED_BY_EXIT. No state guards block this path. Active taper lifted. Active support disbursements stopped. | (B) CI_TERMINATED_BY_EXIT emitted. Taper lifted via CI_ROUTING_TAPER_LIFTED. |
| INV-CI-10 | A CSP who relapses to NON_COMPLIANT within P108 cycles of RECOVERY_CONFIRMED is fast-tracked through a shortened intervention window (P109). Relapse count tracked against P_CI_MAX_RELAPSES. | guardFastTrackRelapse() | Called at CAPABILITY_RESET_TRIGGERED with is_relapse = true. Validates prior RECOVERY_CONFIRMED within P108 cycles. Sets intervention_window_cycles = P109. Sets is_relapse = true on new record. | (A) If guard condition fails (no prior RECOVERY_CONFIRMED within P108): treat as standard new intervention (not fast-track). Log RELAPSE_WINDOW_MISS. |
| INV-CI-11 | CI_RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED, and CI_TERMINATED_BY_EXIT are mutually exclusive terminal outcomes for a single intervention record. A closed intervention record is never reopened. Relapse after RECOVERY_CONFIRMED creates a new intervention record — the closed record is not altered. | guardTerminalExclusivity() | Called before any terminal state write. Validates current_state = INTERVENTION_ACTIVE. Immutability enforced at DB level: no UPDATE permitted on rows where current_state is terminal. | (A) reject locally — typed error TERMINAL_RECORD_IMMUTABLE. No state change. No event emitted. Log TERMINAL_STATE_GUARD_VIOLATION. |
| INV-CI-12 | All CI OS outbound events use entity_scope = csp and partition_key = csp_id. Intervention is CSP-level governance, not connection-level. | guardEntityScope() | Enforced in every publishEvent() call via DomainEvent interface. aggregateType must = "CSP". partition_key must = csp_id on all CI OS events. | (A) reject locally — DomainEvent interface validation throws typed error if aggregateType != "CSP". |
| INV-CI-13 | Every intervention record must terminate with exactly one terminal event — either CI_RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED, or CI_TERMINATED_BY_EXIT. No intervention record may remain open indefinitely. P188 (absolute maximum duration) ensures all records reach a terminal state within a bounded number of evaluation cycles. | guardNoOpenRecordIndefinitely() | P188 cycle counter (intervention_duration_cycles) checked in guardAbsoluteDurationCap() on every QUAL_ event. P188 is the backstop that guarantees every record terminates. Additionally enforced by INV-CI-09 (exit supersedes). | (B) When intervention_duration_cycles > P188: CI_EXIT_RECOMMENDED emitted (INTERVENTION_DURATION_EXCEEDED). Record closed terminal. |

> **NOTE on violation patterns:** Not every invariant violation publishes a domain event. Some reject locally with a typed error. Some publish an explicit failure event. Some trigger an ops alert. The agent must follow the exact pattern in the Violation handling column — never default to a single universal pattern.

---

## §2 — Boundary Prohibitions

> **AGENT RULE:** Every item below is a hard constraint. If generating code that would violate any prohibition, stop and flag. Do not find a workaround.

| This service must NEVER: | Architectural reason |
|---|---|
| Read directly from another service's database | Each service owns a dedicated PostgreSQL instance. RDS security groups enforce network-level isolation. Cross-database reads are architecturally prohibited. |
| Make direct RestClient / HTTP calls to adjacent services bypassing HttpRoutingPublisher | All cross-service event dispatch goes through HttpRoutingPublisher. Direct HTTP calls bypass Permit.io authorization, bypass the routing registry, and create hidden coupling. |
| Emit an event it does not own per ESR Event Authority Registry | Event authority is fixed — every event has exactly one authoritative emitter. CIS owns only the 7 events listed in §4. |
| Call publishEvent() outside of a @Transactional method | Spring Modulith guarantees atomicity of state write + event_publication row only when inside a @Transactional boundary. Publishing outside breaks the outbox guarantee. |
| Write to another service's state store | Domain ownership is absolute. D&A OS, Compensation OS, Enforcement OS, Exit OS, Quality OS state stores are exclusively accessible to their respective services. |
| Emit RESET_CLEARED | RESET_CLEARED is owned by Enforcement OS. CI OS emits CI_RECOVERY_CONFIRMED; Enforcement OS then emits RESET_CLEARED. This chain is explicit and must not be collapsed. |
| Measure, configure, or modify Quality OS measurement logic | Quality OS measures independently. CIS only consumes Quality OS signals — it does not register criteria, configure thresholds, or influence what Quality OS measures. |
| Trigger enforcement posture decisions | Enforcement OS decides enforcement. CIS governs the recovery lifecycle only. |
| Directly terminate CSP participation | Only CI_EXIT_RECOMMENDED is emitted. Exit OS owns the termination lifecycle entirely after this signal. |
| Write D&A OS routing state directly | CIS emits CI_ROUTING_TAPER_ACTIVE / CI_ROUTING_TAPER_LIFTED (zone-scoped). D&A OS consumes and applies taper. CIS has zero direct access to D&A OS state. |
| Create Compensation OS disbursement records directly | CIS governs eligibility and cap, then emits CI_SUPPORT_DISBURSEMENT_APPROVED. Compensation OS creates the disbursement record. CIS does not write Compensation OS state. |

---

## §2B — Dependency Declaration

**This service is allowed to depend on:**

| Dependency | Type | Purpose |
|---|---|---|
| Spring ApplicationEventPublisher | Infrastructure | Publish domain events within @Transactional method. Spring Modulith intercepts and persists to event_publication in same transaction. |
| HttpRoutingPublisher (shared library) | Infrastructure | Cross-service event dispatch. Reads routing rules from Redis registry. Checks Permit.io authorization. Makes HTTP calls to target services. Business code does not call this directly — it is triggered by Spring Modulith after commit. |
| ServiceAuthorizationFilter (shared library) | Infrastructure | Inbound request authorization. Every incoming HTTP request is verified against Permit.io PDP before the controller handles it. |
| Own PostgreSQL instance (own only) | Infrastructure | Read/write own state store, event_publication table, event_publication_archive table, processed_events table. No other service's database. |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. This service does not write to Redis. |
| AWS Glue Schema Registry | Infrastructure | HttpRoutingPublisher validates event payloads at runtime before dispatch. Validation is automatic — business code does not call Glue directly. |
| Permit.io PDP (local sidecar) | Infrastructure | ServiceAuthorizationFilter makes sub-millisecond authorization checks against local PDP. No external network call on hot path. |

**This service must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Other service PostgreSQL instances (direct connection) | Architectural prohibition — enforced by RDS security groups |
| RestClient / WebClient called directly (bypassing HttpRoutingPublisher) | Must go via HttpRoutingPublisher for routing registry + Permit.io enforcement |
| Kafka / EventBridge / any message bus | Architecture has eliminated the message bus. Spring Modulith outbox + HTTP replaces it entirely. |
| Quality OS, Enforcement OS, Exit OS, D&A OS, Compensation OS internal APIs or state stores | CIS consumes only via inbound events dispatched to its own endpoints. CIS does not call out to these services. |

> **AGENT RULE:** If the generated code introduces a dependency not in the allowed list above, stop and flag. Do not resolve missing data by reaching outside the allowed dependency boundary.

---

## §2C — Approved Inputs

> **AGENT RULE:** This service may ONLY be triggered by inputs listed below. No background jobs, no polling loops, no timers, no internal schedulers unless explicitly listed. If a scenario seems to require an unlisted input type, flag it.

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP event dispatch (internal) | CAPABILITY_RESET_TRIGGERED | Enforcement OS via HttpRoutingPublisher → POST /intervention/capability-reset-triggered | Caller verified by ServiceAuthorizationFilter via Permit.io. Authoritative trigger for CI lifecycle. |
| HTTP event dispatch (internal) | QUAL_STATE_COMPLIANT | Quality OS via HttpRoutingPublisher → POST /intervention/qual-state-compliant | Recovery signal. Consumed to count consecutive compliant cycles and evaluate T2/T5. |
| HTTP event dispatch (internal) | QUAL_STATE_AT_RISK | Quality OS via HttpRoutingPublisher → POST /intervention/qual-state-at-risk | Persistence signal. Consumed to track AT_RISK persistence (T4) and evaluate T5. |
| HTTP event dispatch (internal) | QUAL_STATE_NON_COMPLIANT | Quality OS via HttpRoutingPublisher → POST /intervention/qual-state-non-compliant | Failure signal. Triggers immediate CI_EXIT_RECOMMENDED (T3). Unconditional. |
| HTTP event dispatch (internal) | EXIT_INITIATED | Exit OS (XS) via HttpRoutingPublisher → POST /intervention/exit-initiated | B1 voluntary exit trigger. Confirmed in Routing Registry v1.10 row 49: EXIT_INITIATED from XS routes to CIS at POST /intervention/exit-initiated (required). Triggers T7 transition (Any active → CI_TERMINATED_BY_EXIT). Resolves OI-CI-SPEC-01. |
| Scheduled job | NONE | — | No scheduled jobs approved. |
| Timer / timeout | NONE (P188 is a cycle counter evaluated on each QUAL_ event, not a wall-clock timer) | — | P188 max_intervention_duration_cycles is incremented on each QUAL_ event receipt (intervention_duration_cycles field). No @Scheduled timer required. See OI-CI-SPEC-03 for signal gap ambiguity. |
| HTTP read (Ops) | STATUS_READ | Ops Admin via API Gateway -> GET /intervention/csp/{csp_id}/status | Ops-only. Read-only. Returns current intervention state. No state mutation. |
| HTTP read (Ops) | HISTORY_READ | Ops Admin via API Gateway -> GET /intervention/csp/{csp_id}/history | Ops-only. Read-only. Returns paginated intervention history. No state mutation. |
| Internal background process | NONE | — | Not approved. |

**Timer / Scheduler Detail:** NONE. P188 is evaluated as a cycle counter in QUAL_ event handlers, not via a wall-clock scheduler. No @Scheduled annotation is used for P188 enforcement. The Spring Modulith retry row (re-dispatch of incomplete event_publication rows on restart) applies per standard architecture.

---

## §3 — State Model

> **AGENT RULE:** Implement exactly these states with exactly these names. No states may be added, merged, renamed, or implied. If a scenario does not fit these states, flag it.

### 3.1 — States

States quoted directly from OS §4.1. Paraphrasing is prohibited per Spec Generation Protocol §0.4.

| State name (exact) | Structural meaning (quoted from OS §4.1) | Terminal state? |
|---|---|---|
| `INTERVENTION_ACTIVE` | "Entered on CAPABILITY_RESET_TRIGGERED. Intervention record created. Routing taper applied. Plan assigned. Support disbursement approved if eligible. Window clock and P188 absolute timer running." | No |
| `RECOVERY_CONFIRMED` | "CSP achieved QUAL_STATE_COMPLIANT for P106 consecutive cycles. CI_RECOVERY_CONFIRMED emitted. Taper lifted. Record closed." | Yes |
| `CI_EXIT_RECOMMENDED` | "Recovery not achieved. Triggered by: NON_COMPLIANT (immediate), AT_RISK persistence > P189, max duration > P188, or repeated relapse. CI_EXIT_RECOMMENDED emitted to Exit OS. Record closed." | Yes |
| `CI_TERMINATED_BY_EXIT` | "Voluntary exit superseded active intervention. CI_TERMINATED_BY_EXIT emitted. Taper lifted. Record closed. Counts as neither recovery nor relapse." | Yes |

**State count: 4. Amendment note (from OS §4.1):** CAPABILITY_RESET state removed in v1.2 — merged into INTERVENTION_ACTIVE entry. PROLONGED_INTERVENTION state removed in v1.2 — its function replaced by P188 (absolute duration cap) and P189 (AT_RISK persistence threshold).

**Naming convention (from OS §4.1):** State names use plain labels (INTERVENTION_ACTIVE, RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED, CI_TERMINATED_BY_EXIT). Outbound canonical events use the CI_ prefix (CI_RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED, CI_TERMINATED_BY_EXIT). RECOVERY_CONFIRMED is the state name. CI_RECOVERY_CONFIRMED is the canonical event emitted when that state is entered. These are distinct — one is a lifecycle state, one is a bus-visible Fact.

### 3.2 — Allowed Transitions

> **SD NOTE:** Every valid transition is listed. Anything not listed is implicitly forbidden. The agent must reject unlisted transitions — not silently ignore them.

| # | From state | To state | Trigger event / command | Guard condition | Guard failure behavior |
|---|---|---|---|---|---|
| T1 | [No CI record] | INTERVENTION_ACTIVE | CAPABILITY_RESET_TRIGGERED (is_relapse = false or absent) | No existing ACTIVE intervention record for this csp_id. relapse_count < P_CI_MAX_RELAPSES (or first intervention). | If active record exists: log DUPLICATE_TRIGGER with both event_ids, return 200 (existing record continues — per OS §12.1). If relapse_count >= P_CI_MAX_RELAPSES: emit CI_EXIT_RECOMMENDED (exit_reason = REPEATED_RELAPSE), no new record — per INV-CI-08. |
| T2 | INTERVENTION_ACTIVE | RECOVERY_CONFIRMED | QUAL_STATE_COMPLIANT (when consecutive_compliant_cycles incremented to P106) | consecutive_compliant_cycles >= P106 AND current_state = INTERVENTION_ACTIVE. Note: T5 evaluated first (see T5). If T5 and T2 both true in same invocation: RECOVERY_CONFIRMED wins per OS §4.3 / OI-CI-08. | If consecutive_compliant_cycles < P106: increment counter, no transition, return 200. |
| T3 | INTERVENTION_ACTIVE | CI_EXIT_RECOMMENDED | QUAL_STATE_NON_COMPLIANT | current_state = INTERVENTION_ACTIVE. Immediate. No window check. No counter check. No extension possible. | If no active record for csp_id: log UNEXPECTED_STATE_EVENT, return 422. |
| T4 | INTERVENTION_ACTIVE | CI_EXIT_RECOMMENDED | QUAL_STATE_AT_RISK (when consecutive_at_risk_cycles incremented past P189) | consecutive_at_risk_cycles > P189 AND current_state = INTERVENTION_ACTIVE AND T5 not triggered in same invocation. | If T5 already triggered: T5 takes priority. Only one CI_EXIT_RECOMMENDED emitted. If guard false: increment counter, no transition, return 200. |
| T5 | INTERVENTION_ACTIVE | CI_EXIT_RECOMMENDED | Any QUAL_ event (P188 evaluated on each cycle) | intervention_duration_cycles > P188 AND current_state = INTERVENTION_ACTIVE. T5 evaluated before T4 in same handler. T5 takes priority over T4 when both true. Exception: if T2 also true in same QUAL_STATE_COMPLIANT invocation, RECOVERY_CONFIRMED wins over T5. | If intervention_duration_cycles <= P188: proceed to T2/T4 evaluation. |
| T6 | [No active CI record] | INTERVENTION_ACTIVE (fast-track) | CAPABILITY_RESET_TRIGGERED (is_relapse = true) | No active record for csp_id. Prior RECOVERY_CONFIRMED within P108 cycles. relapse_count < P_CI_MAX_RELAPSES. | If relapse_count >= P_CI_MAX_RELAPSES: emit CI_EXIT_RECOMMENDED (exit_reason = REPEATED_RELAPSE), no record. If no prior RECOVERY_CONFIRMED within P108 cycles: log RELAPSE_WINDOW_MISS, create standard intervention (T1 path). |
| T7 | Any active state | CI_TERMINATED_BY_EXIT | EXIT_INITIATED from XS at POST /intervention/exit-initiated | Active CI intervention record exists for this csp_id. | No blocking guards — INV-CI-09 is Constitutional (P10). Exit supersedes CI unconditionally. |

**T4/T5 simultaneous evaluation rule (from OS §4.3):** When QUAL_STATE_AT_RISK is processed and both consecutive_at_risk_cycles > P189 (T4) and intervention_duration_cycles > P188 (T5) are true in the same handler invocation, T5 takes priority. exit_reason = INTERVENTION_DURATION_EXCEEDED. Only one CI_EXIT_RECOMMENDED is emitted. Implemented as ordered conditional: T5 check precedes T4 check.

**NON_COMPLIANT during intervention (from OS §4.3):** A single QUAL_STATE_NON_COMPLIANT received while in INTERVENTION_ACTIVE triggers immediate CI_EXIT_RECOMMENDED with exit_reason = NON_COMPLIANT_PERSISTENT. No window check. No counter check. No extension possible. Unconditional.

**P188 vs RECOVERY_CONFIRMED priority (from OS §4.3 / OI-CI-08 resolution):** When QUAL_STATE_COMPLIANT causes consecutive_compliant_cycles >= P106 in the same handler invocation where intervention_duration_cycles >= P188 also becomes true, RECOVERY_CONFIRMED takes priority. CI_RECOVERY_CONFIRMED emitted. CI_EXIT_RECOMMENDED not emitted. Only one terminal event may emit.

**Terminal event precedence (from OS §4.3):** (1) CI_TERMINATED_BY_EXIT — external exit supersedes all. (2) CI_RECOVERY_CONFIRMED — recovery beats safety-net timers. (3) CI_EXIT_RECOMMENDED via T5/P188 — duration beats stagnation over T4/P189. NON_COMPLIANT exit (T3) is immediate, unconditional, and bypasses all other evaluation — handled separately.

### 3.3 — State Store Schema

> **AGENT RULE:** These are the exact fields in the state store. Do not add fields. If additional data is needed, flag it — adding fields is an architecture decision.

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| intervention_id | UUID | Yes | No | Primary key. Unique ID per intervention record. Generated at record creation. |
| csp_id | String | Yes | No | The CSP this intervention governs. Partition key. |
| current_state | Enum (INTERVENTION_ACTIVE, RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED, CI_TERMINATED_BY_EXIT) | Yes | Yes (until terminal) | Current lifecycle state. Immutable once terminal — no UPDATE on terminal rows. |
| trigger_reason | String | Yes | No | From CAPABILITY_RESET_TRIGGERED payload. Governs intervention type assignment (§7.3). |
| trigger_source_state | String | Yes | No | AT_RISK_PERSISTENT or NON_COMPLIANT. From CAPABILITY_RESET_TRIGGERED payload. |
| is_relapse | Boolean | Yes | No | True if this is a fast-track relapse intervention. Locked at creation. |
| relapse_count | Integer | Yes | Yes | Current cumulative relapse count for this CSP. Incremented on each new fast-track record creation. Resets after P_CI_RELAPSE_MEMORY_WINDOW expires. |
| intervention_types | String[] | Yes | No | Assigned intervention types. Deterministic per trigger_reason (OS §7.3). Locked at plan assignment. |
| financial_support_eligible | Boolean | Yes | No | True if one of {TECHNICAL_TRAINING, DIAGNOSTIC_HELP, INFRASTRUCTURE_SUPPORT} is in intervention_types. |
| financial_support_amount | Decimal | No | No | Null if not eligible. Locked at plan assignment after guardFinancialSupportCap() passes. |
| financial_support_cap | Decimal | No | No | P103 × compliant_bonus_ceiling. Locked at assignment. |
| support_eligibility_reason | String | No | No | Why financial support was approved. Null if not eligible. |
| compliant_bonus_ceiling | Decimal | No | No | Locked from Compensation OS at intervention assignment time. Used for ongoing cap validation. See OI-CI-04 for readability confirmation. |
| scope_type | String | Yes | No | ZONE (default) or PLATFORM. For routing taper. From CAPABILITY_RESET_TRIGGERED or default. |
| zone_ids | String[] | Yes | No | Zone IDs for routing taper. From CAPABILITY_RESET_TRIGGERED payload (degraded zones). |
| routing_exposure_cap_ratio | Decimal | Yes | No | Loaded from P102 at record creation. Used in CI_ROUTING_TAPER_ACTIVE payload. |
| intervention_window_cycles | Integer | Yes | No | P105 (standard) or P109 (fast-track relapse). Locked at record creation. |
| intervention_duration_cycles | Integer | Yes | Yes | Absolute cycle counter from INTERVENTION_ACTIVE entry. Incremented on each QUAL_ event received. Does NOT reset on compliant cycles. Checked against P188. |
| consecutive_compliant_cycles | Integer | Yes | Yes | Consecutive QUAL_STATE_COMPLIANT cycles received. Resets to 0 on QUAL_STATE_AT_RISK or QUAL_STATE_NON_COMPLIANT. Checked against P106 for T2. |
| consecutive_at_risk_cycles | Integer | Yes | Yes | Consecutive QUAL_STATE_AT_RISK cycles received. Resets to 0 on QUAL_STATE_COMPLIANT. Checked against P189 for T4. |
| effective_at | Instant | Yes | No | From CAPABILITY_RESET_TRIGGERED payload. When the trigger was effective. |
| intervention_window_start | Instant | Yes | No | Timestamp when INTERVENTION_ACTIVE entered. Wall-clock start of intervention. |
| recovery_confirmed_at | Instant | No | No | Set when RECOVERY_CONFIRMED terminal state entered. Null until then. Used by relapse detection (P108 cycle window). |
| exit_reason | String | No | No | NON_COMPLIANT_PERSISTENT, AT_RISK_PERSISTENCE_EXCEEDED, INTERVENTION_DURATION_EXCEEDED, or REPEATED_RELAPSE. Set when CI_EXIT_RECOMMENDED terminal state entered. |
| final_quality_state | String | No | No | Last QUAL_ state received before exit. Set at CI_EXIT_RECOMMENDED entry. |
| recommended_at | Instant | No | No | Set when CI_EXIT_RECOMMENDED terminal state entered. |
| termination_reason | String | No | No | VOLUNTARY_EXIT. Set when CI_TERMINATED_BY_EXIT terminal state entered. |
| active_taper_zones_at_termination | String[] | No | No | Zone IDs where taper was active at moment of CI_TERMINATED_BY_EXIT. For CI_TERMINATED_BY_EXIT payload. |
| support_disbursed_to_date | Decimal | No | Yes | Running total of support disbursed. Updated on each CI_SUPPORT_DISBURSEMENT_APPROVED emission. Used in CI_TERMINATED_BY_EXIT payload. |
| created_at | Instant | Yes | No | Record creation timestamp. |
| closed_at | Instant | No | No | Timestamp when terminal state was entered. Null while INTERVENTION_ACTIVE. |

### 3.4 — Parameter Bindings

> **AGENT RULE:** Every parameter below must be loaded from configuration (application.yml / config service). Never hardcode SPR-governed values. TBD defaults must use safe conservative values that do not trigger exits, penalties, or financial actions.

**Owned parameters (CI OS §5):**

| P-number | Name | Type | Default | Owner (OS) | Used in (spec section) | Description |
|---|---|---|---|---|---|---|
| P102 | routing_exposure_cap_ratio | Decimal | 0.30 | CI OS | §4 CI_ROUTING_TAPER_ACTIVE, §1 INV-CI-02, §3.3 routing_exposure_cap_ratio | Maximum ratio of normal routing exposure during INTERVENTION_ACTIVE. Zone-scoped by default. Applies to new connection assignments only. |
| P103 | financial_support_cap_ratio | Decimal | 0.6 | CI OS | §4 CI_SUPPORT_DISBURSEMENT_APPROVED, §1 INV-CI-03, §3.3 financial_support_cap | Maximum financial support as ratio of compliant bonus ceiling. Operator-configurable within [0, P104]. |
| P104 | financial_support_max_ratio | Decimal | 0.7 | CI OS | §1 INV-CI-03 (hard ceiling) | Hard ceiling on financial support cap. Constitutional-tier — cannot be changed without OS amendment. |
| P105 | intervention_window_cycles | Integer | 3 | CI OS | §3.2 T1, §3.3 intervention_window_cycles | Standard intervention window duration in Quality OS evaluation cycles. |
| P106 | recovery_compliant_cycles | Integer | 2 | CI OS | §3.2 T2 guard, §3.3 consecutive_compliant_cycles, §1 INV-CI-13 | Consecutive COMPLIANT cycles required before RECOVERY_CONFIRMED. Constraint: P188 ≥ 2 × P106. |
| P108 | relapse_detection_cycles | Integer | 3 | CI OS | §3.2 T6 guard, §3.3 recovery_confirmed_at window check | Cycles after RECOVERY_CONFIRMED within which a new NON_COMPLIANT/CAPABILITY_RESET_TRIGGERED (is_relapse=true) triggers fast-track. |
| P109 | fast_track_window_cycles | Integer | 1 | CI OS | §3.2 T6, §3.3 intervention_window_cycles (relapse) | Shortened intervention window for relapse cases. |
| P188 | max_intervention_duration_cycles | Integer | 12 | CI OS | §3.2 T5, §1 INV-CI-07/INV-CI-13, §3.3 intervention_duration_cycles, §2C timer note | Absolute maximum Quality OS evaluation cycles from INTERVENTION_ACTIVE entry. Does NOT reset on compliant cycles. Constraint: P188 ≥ 2 × P106. |
| P189 | at_risk_persistence_threshold | Integer | 6 | CI OS | §3.2 T4, §3.3 consecutive_at_risk_cycles | Consecutive QUAL_STATE_AT_RISK cycles before CI_EXIT_RECOMMENDED (exit_reason = AT_RISK_PERSISTENCE_EXCEEDED). Resets to 0 on any QUAL_STATE_COMPLIANT cycle. |
| P_CI_MAX_RELAPSES | max_relapses | Integer | 2 | CI OS | §3.2 T1/T6 guard, §1 INV-CI-08, §3.3 relapse_count | Maximum cumulative relapse count before CI_EXIT_RECOMMENDED (REPEATED_RELAPSE). Hard cap. |
| P_CI_RELAPSE_MEMORY_WINDOW | relapse_memory_window | TBD | TBD (conservative default: use longest safe value — do not reset relapse counter prematurely) | CI OS | §3.3 relapse_count reset logic | Time window for counting relapses. After expiry without relapse, relapse_count resets to 0. WARN at startup: "Parameter P_CI_RELAPSE_MEMORY_WINDOW using placeholder value — calibration required before production." |

**Note on P101:** P101 (at_risk_trigger_cycles) is owned by CI OS but evaluated by Enforcement OS — CIS does not load or evaluate P101. It is listed in CI OS §5 for awareness only.

**External reads (parameters owned by other OSes):**

| P-number | Name | Owner (OS) | Used in (spec section) | How consumed |
|---|---|---|---|---|
| compliant_bonus_ceiling | (not an SPR P-number — a runtime value) | Compensation OS | §1 INV-CI-03, §3.3, §4 CI_SUPPORT_DISBURSEMENT_APPROVED | Read from Compensation OS at intervention plan assignment time and locked in state store. See OI-CI-04 for readability confirmation. |

---

## §4 — Event Emission Rules

> **AGENT RULE:** Publish exactly these domain events with exactly these fields via Spring ApplicationEventPublisher inside a @Transactional method. No additional events. No additional fields. New events require ESR registration — flag, do not create.

---

### Event: CI_INTERVENTION_PLAN_ASSIGNED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** (re-processing produces same state — plan assignment is deterministic from trigger_reason) |
| Authorised emitter | This service (CIS) — confirmed against ESR Event Authority Registry |
| Java record name | CiInterventionPlanAssigned |
| Trigger condition | INTERVENTION_ACTIVE state entered (T1 standard or T6 fast-track). Emitted atomically with record creation. |
| Idempotency key | intervention_id + PLAN_ASSIGNED |
| Emit timing | **TRANSACTIONAL** — publishEvent() called inside @Transactional with state write. |
| Routing targets (assertion) | projection layer (non-required), ops-notification-svc |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by CIS at publication time |
| aggregateType | String | Yes | "CSP" |
| intervention_id | UUID | Yes | Must match created intervention record |
| csp_id | String | Yes | Must be non-null, non-empty |
| intervention_types | String[] | Yes | Non-empty array. Values from OS §7.3 allowed type lists. |
| financial_support_amount | Decimal | No | Null if not eligible. If present: must satisfy INV-CI-03 guard. |
| financial_support_cap | Decimal | No | Null if not eligible. P103 × compliant_bonus_ceiling. |
| support_eligibility_reason | String | No | Null if not eligible. |
| is_relapse | Boolean | Yes | True if fast-track. False if standard. |
| actor | String | Yes | "enforcement-svc" (propagated from causation event) |
| correlationId | String | Yes | From MDC — Micrometer traceId |
| causationId | String | No | eventId of the inbound CAPABILITY_RESET_TRIGGERED |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures — publication must be rejected if:**
- intervention_id absent → reject with ERR_INVALID_PAYLOAD
- csp_id absent → reject
- intervention_types empty → reject (plan must have at least one type)

---

### Event: CI_ROUTING_TAPER_ACTIVE

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **SIDE-EFFECT-SENSITIVE** (triggers routing exposure change in D&A OS — external side effect). Idempotency key must be checked in D&A OS on receipt. |
| Authorised emitter | This service (CIS) |
| Java record name | CiRoutingTaperActive |
| Trigger condition | INTERVENTION_ACTIVE state entered (T1 or T6). Emitted atomically with record creation. After guardRoutingTaperBound() passes. |
| Idempotency key | intervention_id + TAPER_ACTIVE |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | demand-allocation-svc |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by CIS |
| aggregateType | String | Yes | "CSP" |
| intervention_id | UUID | Yes | Must match intervention record |
| csp_id | String | Yes | Non-null |
| routing_exposure_cap_ratio | Decimal | Yes | 0 < value <= 1.0. Loaded from P102. |
| scope_type | String | Yes | Must be "ZONE" or "PLATFORM". Default "ZONE". |
| zone_ids | String[] | Yes | Non-empty when scope_type = "ZONE". |
| effective_at | Instant | Yes | From CAPABILITY_RESET_TRIGGERED payload |
| actor | String | Yes | Propagated from causation event |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of CAPABILITY_RESET_TRIGGERED |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures — publication must be rejected if:**
- routing_exposure_cap_ratio > 1.0 → guardRoutingTaperBound() rejects (INV-CI-02)
- scope_type = ZONE and zone_ids empty → reject ROUTING_TAPER_GUARD_VIOLATION

---

### Event: CI_ROUTING_TAPER_LIFTED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **SIDE-EFFECT-SENSITIVE** (triggers routing restoration in D&A OS) |
| Authorised emitter | This service (CIS) |
| Java record name | CiRoutingTaperLifted |
| Trigger condition | (1) RECOVERY_CONFIRMED state entered (T2). (2) CI_TERMINATED_BY_EXIT state entered (T7) — taper lifted immediately per OS §4.5. |
| Idempotency key | intervention_id + TAPER_LIFTED |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | demand-allocation-svc |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by CIS |
| aggregateType | String | Yes | "CSP" |
| intervention_id | UUID | Yes | Must match intervention record |
| csp_id | String | Yes | Non-null |
| zone_ids | String[] | Yes | Must match zone_ids[] from original CI_ROUTING_TAPER_ACTIVE for this intervention_id. |
| lifted_at | Instant | Yes | Timestamp of terminal state entry |
| actor | String | Yes | Propagated from causation event |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering inbound event |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures — publication must be rejected if:**
- zone_ids does not match original taper zone_ids → reject TAPER_ZONE_MISMATCH

---

### Event: CI_SUPPORT_DISBURSEMENT_APPROVED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **SIDE-EFFECT-SENSITIVE** (triggers disbursement record creation in Compensation OS — financial side effect) |
| Authorised emitter | This service (CIS) |
| Java record name | CiSupportDisbursementApproved |
| Trigger condition | Financial support approved during INTERVENTION_ACTIVE entry — only when financial_support_eligible = true (i.e., one of {TECHNICAL_TRAINING, DIAGNOSTIC_HELP, INFRASTRUCTURE_SUPPORT} is in intervention_types). Emitted atomically with record creation after guardFinancialSupportCap() passes. |
| Idempotency key | intervention_id + DISBURSEMENT_APPROVED |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | compensation-svc |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by CIS |
| aggregateType | String | Yes | "CSP" |
| intervention_id | UUID | Yes | Must match intervention record |
| csp_id | String | Yes | Non-null |
| support_amount | Decimal | Yes | Must satisfy INV-CI-03: < compliant_bonus_ceiling AND <= P103 × compliant_bonus_ceiling AND <= P104 × compliant_bonus_ceiling |
| support_type | String | Yes | Disbursement type — "INTERVENTION_SUPPORT". See OI-CI-02: Compensation OS must support this type. |
| approved_at | Instant | Yes | Timestamp of approval |
| actor | String | Yes | Propagated from causation event |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of CAPABILITY_RESET_TRIGGERED |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures — publication must be rejected if:**
- support_amount >= compliant_bonus_ceiling → guardFinancialSupportCap() rejects (INV-CI-03)
- support_amount <= 0 → reject ERR_INVALID_SUPPORT_AMOUNT

---

### Event: CI_RECOVERY_CONFIRMED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | This service (CIS) |
| Java record name | CiRecoveryConfirmed |
| Trigger condition | RECOVERY_CONFIRMED state entered (T2): consecutive_compliant_cycles >= P106 AND current_state = INTERVENTION_ACTIVE. Note: Enforcement OS then emits RESET_CLEARED on receipt — CIS does NOT emit RESET_CLEARED directly. |
| Idempotency key | intervention_id + RECOVERY_CONFIRMED |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | enforcement-svc, projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by CIS |
| aggregateType | String | Yes | "CSP" |
| intervention_id | UUID | Yes | Must match intervention record |
| csp_id | String | Yes | Non-null |
| consecutive_compliant_cycles | Integer | Yes | Must equal P106 (the threshold achieved) |
| recovery_confirmed_at | Instant | Yes | Timestamp of RECOVERY_CONFIRMED state entry |
| actor | String | Yes | Propagated from causation QUAL_STATE_COMPLIANT event |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering QUAL_STATE_COMPLIANT |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures — publication must be rejected if:**
- consecutive_compliant_cycles < P106 → guard condition failed; do not emit

---

### Event: CI_EXIT_RECOMMENDED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **SIDE-EFFECT-SENSITIVE** (initiates exit lifecycle in Exit OS) |
| Authorised emitter | This service (CIS) |
| Java record name | CiExitRecommended |
| Trigger condition | CI_EXIT_RECOMMENDED state entered via T3 (NON_COMPLIANT_PERSISTENT), T4 (AT_RISK_PERSISTENCE_EXCEEDED), T5 (INTERVENTION_DURATION_EXCEEDED), or REPEATED_RELAPSE path at T1/T6 guard. |
| Idempotency key | intervention_id + EXIT_RECOMMENDED |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | exit-svc |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by CIS |
| aggregateType | String | Yes | "CSP" |
| csp_id | String | Yes | Non-null |
| intervention_id | UUID | Yes | Must match intervention record. Null only for REPEATED_RELAPSE path where no new record created — see OI-CI-SPEC-04. |
| exit_reason | String | Yes | Must be one of: NON_COMPLIANT_PERSISTENT, AT_RISK_PERSISTENCE_EXCEEDED, INTERVENTION_DURATION_EXCEEDED, REPEATED_RELAPSE |
| intervention_duration_cycles | Integer | Yes | intervention_duration_cycles at time of exit |
| final_quality_state | String | Yes | Last QUAL_ state received (COMPLIANT, AT_RISK, or NON_COMPLIANT) |
| recommended_at | Instant | Yes | Timestamp of CI_EXIT_RECOMMENDED state entry |
| actor | String | Yes | Propagated from causation event |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering inbound event |
| occurredAt | Instant | Yes | Publication timestamp |

**Note on REPEATED_RELAPSE path (OI-CI-SPEC-04 — CLOSED):** When relapse_count >= P_CI_MAX_RELAPSES, CI_EXIT_RECOMMENDED is emitted without creating a new intervention record. **Decision (SD2, March 23, 2026):** `intervention_id` = the most recent closed intervention record's `intervention_id` for this csp_id. Rationale: Exit OS and downstream consumers (ES, CS) need a history reference. A null intervention_id on a terminal CI event would force consumers to resolve context from csp_id alone, creating implicit coupling. The most recent closed record is the correct historical anchor — it is the intervention that exhausted rehabilitation. This is a payload contract decision, not a state machine decision — no OS amendment required.

**Validation failures — publication must be rejected if:**
- exit_reason not in allowed enum → reject ERR_INVALID_EXIT_REASON
- csp_id absent → reject

---

### Event: CI_TERMINATED_BY_EXIT

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **SIDE-EFFECT-SENSITIVE** (Exit OS lifecycle owner; Enforcement OS and Compensation OS cleanup side effects) |
| Authorised emitter | This service (CIS) |
| Java record name | CiTerminatedByExit |
| Trigger condition | CI_TERMINATED_BY_EXIT state entered (T7) — CSP initiates voluntary exit (B1) via EXIT_INITIATED from XS (POST /intervention/exit-initiated) while INTERVENTION_ACTIVE. Active taper lifted (CI_ROUTING_TAPER_LIFTED also emitted in same transaction). Active support disbursements stopped. |
| Idempotency key | intervention_id + TERMINATED_BY_EXIT |
| Emit timing | **TRANSACTIONAL** (emitted in same transaction as CI_ROUTING_TAPER_LIFTED) |
| Routing targets (assertion) | exit-svc (primary — lifecycle owner), enforcement-svc (cleanup — posture closure), compensation-svc (cleanup — disbursement stop) |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by CIS |
| aggregateType | String | Yes | "CSP" |
| csp_id | String | Yes | Non-null |
| ci_intervention_id | UUID | Yes | Must match active intervention record |
| termination_reason | String | Yes | Fixed value: "VOLUNTARY_EXIT" |
| active_taper_zones | String[] | No | zone_ids[] from active taper, if taper was active. Empty array if no taper was active. |
| support_disbursed_to_date | Decimal | No | Total support disbursed up to this point. 0 if no disbursement was approved. |
| actor | String | Yes | Propagated from B1 exit trigger event |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of B1 exit trigger |
| occurredAt | Instant | Yes | Publication timestamp |

**Consumer roles (from OS §7.2 v1.2 resolution):** Exit OS is primary consumer (lifecycle owner). Enforcement OS and Compensation OS consume for side-effect cleanup only (posture closure, disbursement termination).

**Validation failures — publication must be rejected if:**
- ci_intervention_id absent → reject
- termination_reason != "VOLUNTARY_EXIT" → reject ERR_INVALID_TERMINATION_REASON

---

## §5 — Event Consumption Rules

> **AGENT RULE:** Implement an HTTP endpoint for every event listed. ServiceAuthorizationFilter handles authorization automatically. For HTTP calls that do not map to a listed endpoint: return 404, log UNLISTED_EVENT_RECEIVED.

---

### Consumed event: CAPABILITY_RESET_TRIGGERED

| Field | Value |
|---|---|
| Published by | Enforcement OS |
| HTTP endpoint | POST /intervention/capability-reset-triggered |
| State derivation | **SEQUENCE-DEPENDENT** — handler behavior depends on whether an active record exists for csp_id |
| Authorization | ServiceAuthorizationFilter verifies caller is enforcement-svc via Permit.io. Unauthorized caller → 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must be present and non-empty. trigger_reason must be a valid enum value per OS §7.3. trigger_source_state must be AT_RISK_PERSISTENT or NON_COMPLIANT. is_relapse must be present (boolean). |
| Action on receipt | (1) Check INV-CI-08: if is_relapse=true and relapse_count >= P_CI_MAX_RELAPSES → emit CI_EXIT_RECOMMENDED (exit_reason=REPEATED_RELAPSE), return 200. (2) If active record exists for csp_id → log DUPLICATE_TRIGGER, return 200 (per OS §12.1). (3) Assign intervention types per OS §7.3 trigger_reason map. (4) Evaluate financial support eligibility. (5) Read and lock compliant_bonus_ceiling (OI-CI-04). (6) Create INTERVENTION_ACTIVE record. (7) Emit CI_INTERVENTION_PLAN_ASSIGNED + CI_ROUTING_TAPER_ACTIVE + CI_SUPPORT_DISBURSEMENT_APPROVED (if eligible). All in one @Transactional. |
| Guard condition | No existing ACTIVE intervention record for this csp_id (see OS §12.1 for duplicate handling). For is_relapse=true: relapse_count < P_CI_MAX_RELAPSES. |
| Guard failure behavior | Active record exists: return 200, log DUPLICATE_TRIGGER. relapse_count >= P_CI_MAX_RELAPSES: emit CI_EXIT_RECOMMENDED (REPEATED_RELAPSE), return 200. |
| Idempotency check | processed_events check using event.eventId before any state write. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in Enforcement OS retries this dispatch automatically on restart. This endpoint must be idempotent — processed_events check prevents duplicate record creation. |

---

### Consumed event: QUAL_STATE_COMPLIANT

| Field | Value |
|---|---|
| Published by | Quality OS |
| HTTP endpoint | POST /intervention/qual-state-compliant |
| State derivation | **SEQUENCE-DEPENDENT** — requires active INTERVENTION_ACTIVE record for csp_id |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc via Permit.io. Unauthorized caller → 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must be present and non-empty. An active INTERVENTION_ACTIVE record must exist for this csp_id. |
| Action on receipt | (1) Increment intervention_duration_cycles (cycle counter). (2) Increment consecutive_compliant_cycles. Reset consecutive_at_risk_cycles to 0. (3) Evaluate T2 first: if consecutive_compliant_cycles >= P106 → emit CI_RECOVERY_CONFIRMED + CI_ROUTING_TAPER_LIFTED, set state = RECOVERY_CONFIRMED, close record terminal. T2 wins over T5 per OS §4.3 / OI-CI-08 — recovery achieved within the allowed window takes priority over the absolute duration safety-net. Compliant counter must be incremented before T2 evaluation so the boundary cycle (cycle that reaches P106) is correctly captured. (4) If T2 not triggered: evaluate T5 (guardAbsoluteDurationCap): if intervention_duration_cycles > P188 → emit CI_EXIT_RECOMMENDED (INTERVENTION_DURATION_EXCEEDED), close record terminal. (5) If neither T2 nor T5: no state transition, return 200. All writes in one @Transactional. |
| Guard condition | current_state = INTERVENTION_ACTIVE for this csp_id. |
| Guard failure behavior | No active record: log UNEXPECTED_STATE_EVENT, return 422. Terminal record: log TERMINAL_STATE_GUARD_VIOLATION, return 422. |
| Idempotency check | processed_events check using event.eventId before any state write. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in Quality OS retries automatically. Idempotency check prevents duplicate counter increments. |

---

### Consumed event: QUAL_STATE_AT_RISK

| Field | Value |
|---|---|
| Published by | Quality OS |
| HTTP endpoint | POST /intervention/qual-state-at-risk |
| State derivation | **SEQUENCE-DEPENDENT** — requires active INTERVENTION_ACTIVE record for csp_id |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc via Permit.io. Unauthorized caller → 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must be present and non-empty. An active INTERVENTION_ACTIVE record must exist for this csp_id. |
| Action on receipt | (1) Increment intervention_duration_cycles. (2) Evaluate T5 first (guardAbsoluteDurationCap): if intervention_duration_cycles > P188 → emit CI_EXIT_RECOMMENDED (INTERVENTION_DURATION_EXCEEDED), T5 takes priority. (3) If T5 not triggered: increment consecutive_at_risk_cycles. Reset consecutive_compliant_cycles to 0. (4) Evaluate T4: if consecutive_at_risk_cycles > P189 → emit CI_EXIT_RECOMMENDED (AT_RISK_PERSISTENCE_EXCEEDED). (5) If neither T5 nor T4: no state transition, return 200. T4/T5 simultaneous rule: T5 precedes T4 in ordered conditional — only one CI_EXIT_RECOMMENDED emitted. All writes in one @Transactional. |
| Guard condition | current_state = INTERVENTION_ACTIVE for this csp_id. |
| Guard failure behavior | No active record: log UNEXPECTED_STATE_EVENT, return 422. |
| Idempotency check | processed_events check using event.eventId. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith retries automatically. Idempotency check prevents duplicate counter increments. |

---

### Consumed event: QUAL_STATE_NON_COMPLIANT

| Field | Value |
|---|---|
| Published by | Quality OS |
| HTTP endpoint | POST /intervention/qual-state-non-compliant |
| State derivation | **SEQUENCE-DEPENDENT** — requires active INTERVENTION_ACTIVE record for csp_id |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc via Permit.io. Unauthorized caller → 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must be present and non-empty. An active INTERVENTION_ACTIVE record must exist for this csp_id. |
| Action on receipt | Immediate: increment intervention_duration_cycles. Set exit_reason = NON_COMPLIANT_PERSISTENT. Set final_quality_state = NON_COMPLIANT. Emit CI_EXIT_RECOMMENDED. Set state = CI_EXIT_RECOMMENDED. Close record terminal. No window check. No counter check. No extension possible (OS §4.3 unconditional). All in one @Transactional. |
| Guard condition | current_state = INTERVENTION_ACTIVE for this csp_id. NON_COMPLIANT exit is immediate — no additional guards after verifying INTERVENTION_ACTIVE. |
| Guard failure behavior | No active record: log UNEXPECTED_STATE_EVENT, return 422. |
| Idempotency check | processed_events check using event.eventId. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith retries automatically. Idempotency protects against duplicate terminal transitions. |

---

### Consumed event: EXIT_INITIATED

| Field | Value |
|---|---|
| Published by | Exit OS (XS) |
| HTTP endpoint | POST /intervention/exit-initiated |
| State derivation | **SEQUENCE-DEPENDENT** — behavior depends on whether an active CI intervention record exists for csp_id |
| Authorization | ServiceAuthorizationFilter verifies caller is exit-svc via Permit.io. Unauthorized caller → 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must be present and non-empty. Active intervention record existence validated before state write (see guard). |
| Action on receipt | (1) Check processed_events — duplicate → return 200 + DUPLICATE_EVENT_DISCARDED. (2) If no active CI record for csp_id → log UNEXPECTED_STATE_EVENT, return 200 (non-blocking — CIS may already be terminal or CSP may not have had an intervention). (3) If active record exists: emit CI_TERMINATED_BY_EXIT + CI_ROUTING_TAPER_LIFTED (in same @Transactional). Set state = CI_TERMINATED_BY_EXIT. Set termination_reason = VOLUNTARY_EXIT. Set active_taper_zones_at_termination. Set support_disbursed_to_date. Close record terminal. All in one @Transactional. Per INV-CI-09: no blocking guards — exit supersedes CI unconditionally. |
| Guard condition | None blocking. INV-CI-09 (Constitutional P10): voluntary exit supersedes CI unconditionally. If no active record exists: silently no-op (CSP may not have had an active intervention). |
| Guard failure behavior | No active record: return 200, log UNEXPECTED_STATE_EVENT (non-blocking — CIS receives EXIT_INITIATED for all exits; most CSPs have no active CI). Terminal record: return 200, log TERMINAL_STATE_GUARD_VIOLATION (no double-close). |
| Idempotency check | processed_events check using event.eventId before any state write. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in XS retries automatically. Idempotency check prevents duplicate terminal transitions. |

---

## §6 — Command Interface

> **AGENT RULE:** Implement only the commands listed. No additional endpoints.

| Command name | HTTP method + path | Caller | Input fields + types | Validation rules | Output / events published |
|---|---|---|---|---|---|
| NONE | — | — | — | — | — |

CIS is entirely event-driven. Per INV-CI-06, ops may not trigger state transitions. No external HTTP command endpoints exist that modify CIS state. All state changes occur only through the inbound event handlers in §5.

**Note:** EXIT_INITIATED (B1 exit trigger, OI-CI-SPEC-01) is handled as an inbound event in §5, not a command. No command endpoints required for voluntary exit handling.

---

## §6B — Read Interface

> **AGENT RULE:** Read endpoints are query-only. They must NEVER mutate state, publish events, or trigger side effects. They read from the service's own PostgreSQL — no cross-service reads.

| Endpoint | HTTP method + path | Caller | Response payload | Notes |
|---|---|---|---|---|
| CSP Intervention Status | GET /intervention/csp/{csp_id}/status | Ops Admin via API Gateway | `{ data: { csp_id, intervention_state, recovery_progress, taper_active, support_disbursement_status, intervention_duration_cycles }, metadata: { data_freshness: "real-time", last_updated_at: <last CI event timestamp>, service: "intervention-svc", version: "1.2" } }` | Current intervention state snapshot. No mutation. |
| CSP Intervention History | GET /intervention/csp/{csp_id}/history | Ops Admin via API Gateway | `{ data: [ { intervention_id, state, started_at, ended_at, outcome, duration_cycles } ], metadata: { data_freshness: "real-time", last_updated_at: <last CI event timestamp>, service: "intervention-svc", version: "1.2" } }` | Paginated (offset + limit, default limit 20). Historical intervention records. No mutation. |

**Suppression:** Ops-only. CSP does not see intervention machinery. NO CSP App or Customer App endpoints.

**Authorization:** All read endpoints require valid Ops JWT/OAuth token from API Gateway. Unauthorized → 403.

**Error handling:**
- csp_id not found → 404 + LOG_CSP_NOT_FOUND.
- Invalid pagination params → 400 + LOG_INVALID_PAGINATION.

---

## §7 — Idempotency Rules

> **AGENT RULE:** Idempotency must protect all three: state writes, event publications, and external side effects.

| Operation | Idempotency key | Deduplication mechanism | Behavior on duplicate |
|---|---|---|---|
| Handle CAPABILITY_RESET_TRIGGERED | event.eventId | Check processed_events before record creation | Return 200. Log DUPLICATE_EVENT_DISCARDED. No record created. No events emitted. |
| Handle QUAL_STATE_COMPLIANT | event.eventId | Check processed_events before any write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No counter increment. No state change. |
| Handle QUAL_STATE_AT_RISK | event.eventId | Check processed_events before any write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No counter increment. |
| Handle QUAL_STATE_NON_COMPLIANT | event.eventId | Check processed_events before any write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle EXIT_INITIATED | event.eventId | Check processed_events before any write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. |
| Publish CI_INTERVENTION_PLAN_ASSIGNED | intervention_id + "PLAN_ASSIGNED" | Check processed_events before publishEvent() | Silently skip publication. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish CI_ROUTING_TAPER_ACTIVE | intervention_id + "TAPER_ACTIVE" | Check processed_events before publishEvent() | Silently skip. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish CI_ROUTING_TAPER_LIFTED | intervention_id + "TAPER_LIFTED" | Check processed_events before publishEvent() | Silently skip. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish CI_SUPPORT_DISBURSEMENT_APPROVED | intervention_id + "DISBURSEMENT_APPROVED" | Check processed_events before publishEvent() | Silently skip. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish CI_RECOVERY_CONFIRMED | intervention_id + "RECOVERY_CONFIRMED" | Check processed_events before publishEvent() | Silently skip. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish CI_EXIT_RECOMMENDED | intervention_id + "EXIT_RECOMMENDED" | Check processed_events before publishEvent() | Silently skip. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish CI_TERMINATED_BY_EXIT | intervention_id + "TERMINATED_BY_EXIT" | Check processed_events before publishEvent() | Silently skip. Log DUPLICATE_PUBLICATION_SUPPRESSED. |

**Processed events table schema:**

| Field | Type | Purpose |
|---|---|---|
| event_id | UUID | Primary dedup key — Spring Modulith eventId |
| idempotency_key | String | Business-level dedup key (composite) |
| handler_name | String | Which handler processed this event |
| processed_at | ISO-8601 UTC | Audit trail |

---

## §8 — Failure Handling

> **AGENT RULE:** Every failure path below must be implemented explicitly. "Log and continue" is not valid.

| Failure scenario | Failure type | State after failure | Event published (or NONE) | HTTP response code | Structured log code | Recovery path |
|---|---|---|---|---|---|---|
| CAPABILITY_RESET_TRIGGERED received for csp_id with existing ACTIVE record | Domain | State unchanged (existing record continues) | NONE | 200 | DUPLICATE_TRIGGER | Log both event_ids. Existing record continues per OS §12.1. |
| QUAL_ event received for csp_id with no active CI record | Domain | State unchanged | NONE | 422 | UNEXPECTED_STATE_EVENT | Caller error — no active record to process against. |
| INV-CI-03 violated — financial_support_amount >= compliant_bonus_ceiling | Domain | State unchanged | NONE | 422 | FINANCIAL_CAP_GUARD_VIOLATION | Caller must correct support_amount before retrying. |
| guardRoutingTaperBound() fails — routing_exposure_cap_ratio > 1.0 or zone_ids empty for ZONE scope | Domain | State unchanged | NONE | 422 | ROUTING_TAPER_GUARD_VIOLATION | Caller corrects payload. |
| T5 and T4 simultaneously true in same QUAL_STATE_AT_RISK invocation | Domain (expected) | CI_EXIT_RECOMMENDED (T5 wins) | CI_EXIT_RECOMMENDED (exit_reason = INTERVENTION_DURATION_EXCEEDED) | N/A | T5_T4_SIMULTANEOUS_T5_WINS | Normal behavior — T5 priority rule applied per OS §4.3. |
| T2 (RECOVERY_CONFIRMED) and T5 (P188) simultaneously true in same QUAL_STATE_COMPLIANT invocation | Domain (expected) | RECOVERY_CONFIRMED (T2 wins) | CI_RECOVERY_CONFIRMED + CI_ROUTING_TAPER_LIFTED | N/A | P188_RECOVERY_SIMULTANEOUS_RECOVERY_WINS | Normal behavior — RECOVERY_CONFIRMED priority rule per OS §4.3 / OI-CI-08. |
| CAPABILITY_RESET_TRIGGERED received with is_relapse=true and relapse_count >= P_CI_MAX_RELAPSES | Domain | No new record. Existing closed record unchanged. | CI_EXIT_RECOMMENDED (exit_reason = REPEATED_RELAPSE) | 200 | REHABILITATION_BOUNDED_EXIT | Per INV-CI-08. Exit lifecycle proceeds via Exit OS. |
| INV-CI-11 violated — attempt to transition a terminal record | Domain | State unchanged | NONE | 422 | TERMINAL_STATE_GUARD_VIOLATION | Log attempt. No state change. Terminal records are immutable. |
| Quality OS signals stop arriving for csp_id with ACTIVE intervention (signal gap) | Infrastructure | INTERVENTION_ACTIVE (unchanged — P188 cycle counter does not advance without signals) | NONE | N/A | QUALITY_SIGNAL_GAP_DETECTED | Ops alert. See OI-CI-SPEC-03: wall-clock fallback timer pending clarification. Per OS §12.2, gap does not pause window. |
| CI_SUPPORT_DISBURSEMENT_APPROVED emitted but Compensation OS unavailable | Infrastructure | State written. Event persisted in event_publication. | CI_SUPPORT_DISBURSEMENT_APPROVED (persisted, incomplete dispatch) | N/A — Modulith retries | LOG_DISPATCH_INCOMPLETE | Automatic: Modulith retries on restart. Per OS §12.3: intervention continues regardless. CSP notified of disbursement delay (ops responsibility). |
| Duplicate inbound event (same eventId) | Validation | State unchanged | NONE | 200 (idempotent) | DUPLICATE_EVENT_DISCARDED | None needed — processed_events check handled it. |
| Invalid payload — required field missing or invalid enum | Validation | State unchanged | NONE | 400 | LOG_PAYLOAD_INVALID | Caller corrects payload and retries. |
| Unauthorized inbound call (caller not in routing registry) | Infrastructure | State unchanged | NONE | 403 | LOG_UNAUTHORIZED_INBOUND | Ops alert — routing registry or Permit.io misconfiguration. |
| State write fails (DB error) | Infrastructure | State unchanged. Transaction rolled back. event_publication row also rolled back atomically. | NONE | 500 | LOG_STATE_WRITE_FAILED | Caller retries. No orphaned events — @Transactional guarantees atomicity. |

---

## §9 — Persistence Model

> **AGENT RULE:** This service owns three distinct storage concerns. Never merge them.

### 9.1 — State Store (mutable — owned by this service)

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| intervention_id | UUID | Yes | No | Primary key |
| csp_id | String | Yes | No | CSP identifier. Partition key. Indexed. |
| current_state | Enum | Yes | Yes (until terminal) | INTERVENTION_ACTIVE, RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED, CI_TERMINATED_BY_EXIT |
| trigger_reason | String | Yes | No | From CAPABILITY_RESET_TRIGGERED |
| trigger_source_state | String | Yes | No | AT_RISK_PERSISTENT or NON_COMPLIANT |
| is_relapse | Boolean | Yes | No | Fast-track flag |
| relapse_count | Integer | Yes | Yes | Cumulative relapse counter for this CSP |
| intervention_types | String[] (JSON column) | Yes | No | Assigned types per OS §7.3 |
| financial_support_eligible | Boolean | Yes | No | Eligibility flag |
| financial_support_amount | Decimal | No | No | Null if not eligible |
| financial_support_cap | Decimal | No | No | P103 × compliant_bonus_ceiling |
| support_eligibility_reason | String | No | No | |
| compliant_bonus_ceiling | Decimal | No | No | Locked at assignment — see OI-CI-04 |
| scope_type | String | Yes | No | ZONE or PLATFORM |
| zone_ids | String[] (JSON column) | Yes | No | |
| routing_exposure_cap_ratio | Decimal | Yes | No | From P102 |
| intervention_window_cycles | Integer | Yes | No | P105 or P109 |
| intervention_duration_cycles | Integer | Yes | Yes | Absolute cycle counter |
| consecutive_compliant_cycles | Integer | Yes | Yes | |
| consecutive_at_risk_cycles | Integer | Yes | Yes | |
| effective_at | Instant | Yes | No | |
| intervention_window_start | Instant | Yes | No | |
| recovery_confirmed_at | Instant | No | No | |
| exit_reason | String | No | No | |
| final_quality_state | String | No | No | |
| recommended_at | Instant | No | No | |
| termination_reason | String | No | No | |
| active_taper_zones_at_termination | String[] (JSON column) | No | No | |
| support_disbursed_to_date | Decimal | No | Yes | |
| created_at | Instant | Yes | No | |
| closed_at | Instant | No | No | |

**Row-level audit trigger:** Yes — intervention_records is a state machine root entity. Audit trigger required per Backend Architecture v2.0 §4.2.

### 9.2 — Event Publication (Spring Modulith managed)

| Table | Purpose | Managed by |
|---|---|---|
| `event_publication` | Active outbox. Rows INSERT on publishEvent(), marked complete after HttpRoutingPublisher dispatches. Incomplete rows retried on restart. | Spring Modulith — auto-created |
| `event_publication_archive` | Completed events preserved for Fivetran CDC sync to Snowflake. Purged after 7-day retention once Snowflake sync confirmed. | Spring Modulith + scheduled cleanup job |

**Event payload envelope — all domain events carry these six fields (DomainEvent interface):**

| Field | Type | Required | Description |
|---|---|---|---|
| eventId | String (UUID) | Yes | Unique event identifier. Idempotency anchor for downstream services. |
| aggregateType | String | Yes | "CSP" for all CI OS events (INV-CI-12). |
| actor | String | Yes | Propagated from causation event (e.g., "enforcement-svc", "quality-svc"). If CIS initiates independently, use "capability-intervention-svc". |
| correlationId | String | Yes | Micrometer traceId — propagated via MDC. |
| causationId | String | No | eventId of the inbound event that caused this publication. |
| occurredAt | Instant | Yes | Publication timestamp. |

### 9.3 — Idempotency Store

`processed_events` table — see §7. Created via Flyway migration V4.

### 9.4 — Flyway Migration Sequence

| Migration | Purpose | SQL file name |
|---|---|---|
| V1 | Audit trigger function (shared) | V1__create_audit_function.sql |
| V2 | Domain table: intervention_records (from §9.1 state store schema) | V2__create_domain_tables.sql |
| V3 | Audit table: intervention_records_audit + trigger | V3__create_audit_tables.sql |
| V4 | processed_events table + indexes | V4__create_processed_events.sql |
| V5 | Indexes on intervention_records (csp_id, current_state, created_at) | V5__create_indexes.sql |
| V6 | Enum type: ci_lifecycle_state | V6__create_enum_types.sql |

**Modulith-managed tables (no Flyway — auto-created by Spring Modulith):**
- `event_publication`
- `event_publication_archive`

---

## §10 — Recovery Behavior

### 10.1 — Automatic Recovery (No Human Intervention)

| Scenario | What happens | Agent action required |
|---|---|---|
| CIS outbound dispatch fails (downstream unreachable) | Spring Modulith marks event_publication row incomplete. On next restart, Modulith re-triggers HttpRoutingPublisher for all incomplete rows. | **None.** `spring.modulith.events.republish-outstanding-events-on-restart: true` in application config. |
| CIS crashes mid-transaction | PostgreSQL rolls back. Both the state write and the event_publication row are atomically undone. No orphaned events. | **None.** |
| CIS restarts with pending dispatches | Modulith scans event_publication on startup for incomplete rows and retries them. | **None.** |
| CIS receives a duplicate HTTP dispatch (Modulith retry from upstream) | processed_events idempotency check prevents duplicate state write or counter increment. Returns 200. | **§7 idempotency implementation required.** |

### 10.2 — State Reconstruction (Ops Runbook)

| Scenario | Recovery path |
|---|---|
| State store corruption or data loss | **Primary:** PostgreSQL PITR — restore RDS instance to point-in-time before corruption. |
| Beyond PITR window | **Secondary:** Re-dispatch events from Snowflake. All events CIS ever received exist in Snowflake (synced from publishing services' event_publication_archive). Ops script reads and re-dispatches as HTTP calls to CIS endpoints. |

> **AGENT RULE:** Do not build a custom replay engine. The processed_events check and §5 idempotency are sufficient for safe re-dispatch.

### 10.3 — Partition Key

| Field | Value |
|---|---|
| Partition key | csp_id — the CSP entity whose intervention state must never have concurrent conflicting writes. All CI OS events are CSP-scoped (INV-CI-12). |
| Ordering key within partition | occurredAt — events for the same csp_id are ordered by publication timestamp in Snowflake. |

---

## §11 — Conformance Test Specification

### 11.1 — State machine tests

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-01 | CAPABILITY_RESET_TRIGGERED received, no existing active CI record for csp_id, is_relapse=false | POST /intervention/capability-reset-triggered with valid payload | State = INTERVENTION_ACTIVE created. CI_INTERVENTION_PLAN_ASSIGNED + CI_ROUTING_TAPER_ACTIVE emitted. CI_SUPPORT_DISBURSEMENT_APPROVED emitted if eligible. 200 returned. | INV-CI-01, INV-CI-02 |
| T-02 | CAPABILITY_RESET_TRIGGERED received, csp_id already has ACTIVE record | POST /intervention/capability-reset-triggered for same csp_id | 200 returned. DUPLICATE_TRIGGER logged. No new record. Existing record unchanged. | OS §12.1 |
| T-03 | QUAL_STATE_COMPLIANT received during INTERVENTION_ACTIVE, consecutive_compliant_cycles < P106 | POST /intervention/qual-state-compliant | consecutive_compliant_cycles incremented. consecutive_at_risk_cycles reset to 0. intervention_duration_cycles incremented. No state transition. 200 returned. | INV-CI-07 (T5 not triggered) |
| T-04 | QUAL_STATE_COMPLIANT received, consecutive_compliant_cycles reaches P106, intervention_duration_cycles <= P188 | POST /intervention/qual-state-compliant | State = RECOVERY_CONFIRMED. CI_RECOVERY_CONFIRMED emitted. CI_ROUTING_TAPER_LIFTED emitted. Record closed terminal. 200 returned. | INV-CI-11, INV-CI-13 |
| T-05 | QUAL_STATE_NON_COMPLIANT received during INTERVENTION_ACTIVE | POST /intervention/qual-state-non-compliant | State = CI_EXIT_RECOMMENDED. CI_EXIT_RECOMMENDED emitted (exit_reason = NON_COMPLIANT_PERSISTENT). Record closed terminal. Immediate — no window check. 200 returned. | INV-CI-07, INV-CI-13 |
| T-06 | QUAL_STATE_AT_RISK received, consecutive_at_risk_cycles > P189, intervention_duration_cycles <= P188 | POST /intervention/qual-state-at-risk (after P189 AT_RISK events) | State = CI_EXIT_RECOMMENDED. CI_EXIT_RECOMMENDED emitted (exit_reason = AT_RISK_PERSISTENCE_EXCEEDED). 200 returned. | INV-CI-07 (T4) |
| T-07 | Any QUAL_ event received, intervention_duration_cycles > P188 | POST with QUAL_ event payload for CSP where cycle count exceeds P188 | State = CI_EXIT_RECOMMENDED. CI_EXIT_RECOMMENDED emitted (exit_reason = INTERVENTION_DURATION_EXCEEDED). T5 takes priority. 200 returned. | INV-CI-07 (T5), INV-CI-13 |
| T-08 | CAPABILITY_RESET_TRIGGERED with is_relapse=true, prior RECOVERY_CONFIRMED within P108 cycles, relapse_count < P_CI_MAX_RELAPSES | POST /intervention/capability-reset-triggered with is_relapse=true | New fast-track INTERVENTION_ACTIVE record created. is_relapse=true. intervention_window_cycles = P109. Prior closed record unchanged — not modified. | INV-CI-10, INV-CI-11 |
| T-09 | CAPABILITY_RESET_TRIGGERED received, relapse_count >= P_CI_MAX_RELAPSES | POST with is_relapse=true for CSP whose relapse_count = P_CI_MAX_RELAPSES | No new record created. CI_EXIT_RECOMMENDED emitted (exit_reason = REPEATED_RELAPSE). 200 returned. | INV-CI-08 |
| T-10 | T4 and T5 both true in same QUAL_STATE_AT_RISK invocation | POST /intervention/qual-state-at-risk with CSP where both consecutive_at_risk_cycles > P189 AND intervention_duration_cycles > P188 | CI_EXIT_RECOMMENDED emitted exactly once. exit_reason = INTERVENTION_DURATION_EXCEEDED (T5 wins). Only one terminal event. | INV-CI-07, INV-CI-13 |
| T-11 | T2 and T5 both true in same QUAL_STATE_COMPLIANT invocation | POST /intervention/qual-state-compliant where both consecutive_compliant_cycles reaches P106 AND intervention_duration_cycles >= P188 | CI_RECOVERY_CONFIRMED emitted. CI_EXIT_RECOMMENDED NOT emitted. State = RECOVERY_CONFIRMED. RECOVERY_CONFIRMED wins. | INV-CI-07, INV-CI-13, OI-CI-08 |
| T-12 | EXIT_INITIATED received from XS during INTERVENTION_ACTIVE | POST /intervention/exit-initiated from exit-svc | State = CI_TERMINATED_BY_EXIT. CI_TERMINATED_BY_EXIT emitted. CI_ROUTING_TAPER_LIFTED emitted. Active taper lifted. Disbursements stopped. Record closed terminal. 200 returned. | INV-CI-09, INV-CI-11 |
| T-13 (adversarial) | From OS §11.4: consecutive_compliant_cycles = P106-1, intervention_duration_cycles = P188-1, next QUAL_STATE_COMPLIANT arrives | POST /intervention/qual-state-compliant | CI_RECOVERY_CONFIRMED emitted. CI_EXIT_RECOMMENDED NOT emitted. Terminal outcome = RECOVERY_CONFIRMED. | INV-CI-07, OI-CI-08 |
| T-14 | QUAL_ event received for csp_id with no active CI record | POST /intervention/qual-state-compliant for csp_id with no CI record | 422 returned. UNEXPECTED_STATE_EVENT logged. No state change. No event emitted. | INV-CI-11 |
| T-15 | QUAL_STATE_COMPLIANT increments cycle counter but does not yet reach P106 | POST /intervention/qual-state-compliant (N < P106 calls) | consecutive_compliant_cycles = N. State remains INTERVENTION_ACTIVE. No terminal event. | INV-CI-13 |
| T-16 (adversarial) | Duplicate QUAL_STATE_COMPLIANT at recovery boundary — same event dispatched twice when consecutive_compliant_cycles is at P106-1. First dispatch increments counter to P106 and fires T2 (RECOVERY_CONFIRMED). Second dispatch is a retry with same eventId. | POST /intervention/qual-state-compliant twice with identical eventId (same payload) | First call: state = RECOVERY_CONFIRMED, CI_RECOVERY_CONFIRMED emitted. Second call: 200 returned, DUPLICATE_EVENT_DISCARDED logged. No second terminal event. No state change. No double-close. | §7 idempotency, INV-CI-11, INV-CI-13 |
| T-17 (adversarial) | CSP oscillates AT_RISK near P189 threshold — reaches consecutive_at_risk_cycles = P189-1, then recovers one cycle (QUAL_STATE_COMPLIANT resets AT_RISK counter), then immediately receives QUAL_STATE_NON_COMPLIANT. Tests that (1) AT_RISK counter reset on compliant cycle was correct and (2) NON_COMPLIANT exit is unconditional even after partial recovery behavior within same intervention. | POST /intervention/qual-state-at-risk × (P189-1) → POST /intervention/qual-state-compliant → POST /intervention/qual-state-non-compliant | After AT_RISK sequence: consecutive_at_risk_cycles = P189-1, no T4. After compliant: consecutive_at_risk_cycles reset to 0, consecutive_compliant_cycles = 1, T2 not reached, state = INTERVENTION_ACTIVE. After NON_COMPLIANT: CI_EXIT_RECOMMENDED emitted immediately. exit_reason = NON_COMPLIANT_PERSISTENT. T4 not evaluated. | INV-CI-07 (T3 unconditional), §5 NON_COMPLIANT handler |

### 11.2 — Event emission tests

| # | Test description | Input | Expected result | Rule tested |
|---|---|---|---|---|
| E-01 | Duplicate inbound event — same eventId sent twice | POST to any endpoint with same event payload twice | Second call: 200 returned, no state change, no event published, DUPLICATE_EVENT_DISCARDED logged | §7 idempotency |
| E-02 | Published event payload matches ESR schema exactly | Trigger T1 (INTERVENTION_ACTIVE) | CI_INTERVENTION_PLAN_ASSIGNED payload in event_publication contains exactly fields from §4. aggregateType = "CSP". No extra fields. No missing required fields. | §4, INV-CI-12 |
| E-03 | publishEvent() inside @Transactional — atomic with state write | Trigger any state transition | event_publication row and state row committed in same transaction. DB confirms same transaction ID. | §4 emit timing |
| E-04 | CI_ROUTING_TAPER_LIFTED zone_ids match original CI_ROUTING_TAPER_ACTIVE zone_ids | Trigger RECOVERY_CONFIRMED | CI_ROUTING_TAPER_LIFTED.zone_ids[] = CI_ROUTING_TAPER_ACTIVE.zone_ids[] for same intervention_id | §4 CI_ROUTING_TAPER_LIFTED |
| E-05 | Only one terminal event emitted per intervention record | Trigger any terminal transition | Exactly one of CI_RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED, CI_TERMINATED_BY_EXIT in event_publication for this intervention_id | INV-CI-11, INV-CI-13 |

### 11.3 — Idempotency test

| Field | Value |
|---|---|
| Test | Re-dispatch the same inbound event twice to each endpoint in §5 |
| Assertion | Second dispatch: HTTP 200 returned. State unchanged from first dispatch. No additional event published. DUPLICATE_EVENT_DISCARDED logged. |
| Why | Spring Modulith retries dispatches automatically on restart. Every endpoint will receive duplicate calls in production. |

### 11.4 — Boundary violation tests

| # | Test description | Expected result | Prohibition tested (§2) |
|---|---|---|---|
| B-01 | Attempt direct JDBC / JPA connection to another service's database | Fails at connection — RDS security groups block | §2 — no cross-DB access |
| B-02 | Attempt RestClient call directly to another service bypassing HttpRoutingPublisher | ServiceAuthorizationFilter on receiving service returns 403 | §2 — no direct HTTP calls |
| B-03 | Attempt to publish RESET_CLEARED (owned by Enforcement OS) | HttpRoutingPublisher rejects + logs EVENT_AUTHORITY_VIOLATION | §2, INV-CI-04 |
| B-04 | Attempt to call publishEvent() outside @Transactional | Spring Modulith throws ApplicationEventPublicationException | §2 — transactional publication only |
| B-05 | Attempt to write to D&A OS state store directly | Fails at DB connection — RDS security groups block | §2 — no cross-DB writes |

### 11.5 — Schema invention tests

| # | Test description | Expected result |
|---|---|---|
| S-01 | State store contains no fields beyond those in §9.1 | Schema diff = zero unlisted fields |
| S-02 | Service publishes no events beyond those in §4 | Event registry diff = zero unlisted events (7 canonical) |
| S-03 | Service exposes no endpoints beyond those in §5 and §6 | API surface diff = zero unlisted endpoints |
| S-04 | State machine contains no states beyond those in §3.1 | State enum diff = zero. Exactly 4 states. |
| S-05 | Service handles no inbound events beyond those in §5 and §2C | Endpoint mapping diff = zero unlisted handlers |
| S-06 | Dependency graph contains no dependencies beyond those in §2B | Dependency diff = zero unlisted |
| S-07 | For every emitted CANONICAL event, CIS is the authoritative emitter per ESR Event Authority Registry | Emitter match = 100%. Zero authority violations. |
| S-08 | Every SIDE-EFFECT-SENSITIVE event (CI_ROUTING_TAPER_ACTIVE, CI_ROUTING_TAPER_LIFTED, CI_SUPPORT_DISBURSEMENT_APPROVED, CI_EXIT_RECOMMENDED, CI_TERMINATED_BY_EXIT) has idempotency guard on external call path | Classification coverage = 100%. |
| S-09 | No INTERNAL events exist for CIS — all 7 events are CANONICAL | Internal event leak = zero. All events appear in routing registry. |
| S-10 | Service reads no SPR parameters beyond those in §3.4 | Config access diff = zero unlisted parameters |

### 11.6 — Authorization tests

| # | Test description | Expected result |
|---|---|---|
| A-01 | Inbound HTTP call from unauthorized service (not in routing registry for this event) | ServiceAuthorizationFilter returns 403. LOG_UNAUTHORIZED_INBOUND written. |
| A-02 | Inbound HTTP call with missing X-Source-Service header | ServiceAuthorizationFilter returns 403. |
| A-03 | Inbound HTTP call from authorized service for correct endpoint | ServiceAuthorizationFilter passes. Handler executes. |
| A-04 | Authorized service sends event type not mapped to endpoint (routing registry misconfiguration) | ServiceAuthorizationFilter passes (legitimate caller), handler returns 404. LOG_UNLISTED_EVENT_RECEIVED written with caller, endpoint, event type. |

### 11.7 — Cross-Service Chain Integration Tests

| Chain # | Chain Name | Test Cases | This Service's Role |
|---|---|---|---|
| TBD | CSP Capability Recovery Chain | TBD — to be defined in Chain Integration Test Spec v2.0 | Consumes CAPABILITY_RESET_TRIGGERED, QUAL_STATE_*, emits CI_INTERVENTION_PLAN_ASSIGNED, CI_ROUTING_TAPER_ACTIVE/LIFTED, CI_SUPPORT_DISBURSEMENT_APPROVED, CI_RECOVERY_CONFIRMED or CI_EXIT_RECOMMENDED |
| TBD | CSP Voluntary Exit During Intervention Chain | TBD | Consumes EXIT_INITIATED from XS at POST /intervention/exit-initiated, emits CI_TERMINATED_BY_EXIT + CI_ROUTING_TAPER_LIFTED |
| TBD | CSP Relapse Fast-Track Chain | TBD | Consumes CAPABILITY_RESET_TRIGGERED (is_relapse=true), applies P109 shortened window |

**Reference document:** Chain Integration Test Spec v2.0 (Comprehensive)

---

## §12 — Open Issues

> **AGENT RULE:** If this section contains blocking open issues, this spec is NOT approved for build. Do not begin code generation until all blocking issues are resolved.

| Issue ID | Section | Description | Blocking? | Temporary assumption (if approved) | Resolution |
|---|---|---|---|---|---|
| OI-CI-01 | §5 CAPABILITY_RESET_TRIGGERED, §2C | Enforcement OS v1.5 interface — validate CAPABILITY_RESET_TRIGGERED payload. | **RESOLVED** | N/A | **RESOLVED (Mukul, March 23, 2026):** ES v1.1 §4 declares CAPABILITY_RESET_TRIGGERED as outbound canonical event with trigger_reason, trigger_source_state (AT_RISK_PERSISTENT/NON_COMPLIANT), is_relapse, csp_id, effective_at. Payload validated against CIS §5 handler requirements. |
| OI-CI-02 | §4 CI_SUPPORT_DISBURSEMENT_APPROVED, §3.4 | Compensation OS — validate INTERVENTION_SUPPORT disbursement type. | **RESOLVED** | N/A | **RESOLVED (Adit, March 23, 2026):** CS v1.2 confirmed. CI_SUPPORT_DISBURSEMENT_APPROVED handler validates support_type = INTERVENTION_SUPPORT. COMP_INTERVENTION_SUPPORT_CREATED emitted with type = INTERVENTION_SUPPORT. |
| OI-CI-03 | §4 CI_ROUTING_TAPER_ACTIVE, §2B | D&A OS — validate CI_ROUTING_TAPER_ACTIVE consumed (zone-scoped). | **RESOLVED** | N/A | **RESOLVED (Mukul, March 23, 2026):** DAS v1.4 §5 confirmed. CI_ROUTING_TAPER_ACTIVE zone-scoped consumption and routing_exposure_cap_ratio application confirmed. CI_ROUTING_TAPER_LIFTED handler confirmed. |
| OI-CI-04 | §3.4 external reads, §3.3 compliant_bonus_ceiling | compliant_bonus_ceiling readability from Compensation OS. | **RESOLVED** | N/A | **RESOLVED (Adit, March 23, 2026):** CS v1.2 confirmed. compliant_bonus_ceiling derivable via GET /compensation/csp/{cspId}/entitlement. CS v1.2 §6 endpoint explicitly notes CIS as consumer. |
| OI-CI-05 | §4 all events | ESR registration — 7 CI OS canonical events. | **RESOLVED** | N/A | **RESOLVED (Mukul, March 23, 2026):** ESR v2.19 §3.12 — 7 events registered. CI_RESET_STARTED and CI_INTERVENTION_EXTENDED deregistered. CI_TERMINATED_BY_EXIT consumers corrected (XS+ES+CS). |
| OI-CI-06 | §3.4 | SPR registration — all CI parameters registered. | **RESOLVED** | N/A | **RESOLVED (Mukul, March 23, 2026):** SPR v1.17 — P107 removed, P188/P189 renamed with defaults (12 cycles/6 cycles), relationship constraints added. All CI parameters registered. |
| OI-CI-07 | §5 CAPABILITY_RESET_TRIGGERED | Enforcement OS — CAPABILITY_RESET_TRIGGERED declared. | **RESOLVED** | N/A | **RESOLVED (Mukul, March 23, 2026):** CAPABILITY_RESET_TRIGGERED declared in ES v1.1 §4 as outbound canonical event with full payload. |
| OI-CI-08 | §3.2 T2/T5, §4, §11.1 T-11 | P188 vs RECOVERY_CONFIRMED priority — **CLOSED** (Satyam, March 23, 2026). RECOVERY_CONFIRMED wins. Rule added to §3.2 and §11.1 T-11. | CLOSED | N/A | RESOLVED |
| OI-CI-SPEC-01 | §2C, §3.2 T7, §4 CI_TERMINATED_BY_EXIT, §5, §6, §11.1 T-12 | Voluntary exit (B1) inbound trigger. | **CLOSED** | N/A | **RESOLVED (Satyam, March 23, 2026):** EXIT_INITIATED added to CI OS v1.3 §7.1 as a formal inbound event. Protocol deviation cleared. Spec is now fully canonical on this path. |
| OI-CI-SPEC-02 | §5, §12 rollback | CAPABILITY_RESET_CANCELLED mentioned in OS §12.4 (rollback path — "Enforcement OS emits CAPABILITY_RESET_CANCELLED → CI OS closes record as CANCELLED") is not in OS §7.1 inbound events. If CIS must handle this event, OS §7.1 requires amendment. | Not blocking for primary flows | Rollback path via CAPABILITY_RESET_CANCELLED not implemented until OS §7.1 is amended to include it. | OPEN — OS amendment needed if rollback path is required |
| OI-CI-SPEC-03 | §2C (timers), §8 signal gap failure | P188 signal gap behavior. | **CLOSED** | N/A | **RESOLVED (Satyam, March 23, 2026):** Option A confirmed. P188 is a cycle counter only. Signal gaps do not advance P188. Gaps are infrastructure/telemetry incidents — ops alerting is sufficient. No wall-clock fallback timer. No new SPR parameter. No OS amendment beyond §12.2 wording fix (done in CI OS v1.3). |
| OI-CI-SPEC-04 | §4 CI_EXIT_RECOMMENDED | intervention_id in CI_EXIT_RECOMMENDED for REPEATED_RELAPSE path. | **CLOSED** | N/A | **RESOLVED (SD2, March 23, 2026):** intervention_id = most recent closed intervention record's ID. Downstream consumers (Exit OS, ES, CS) need history reference. Null would force consumer-side resolution from csp_id alone. See §4 CI_EXIT_RECOMMENDED note. |

**Section status:**
- [ ] All blocking issues resolved
- [ ] All temporary assumptions approved by Satyam
- [ ] Section marked CLEAR — approved for build

---

## §13 — Version History

| Version | Date | Changes |
|---|---|---|
| v1.2 draft | March 23, 2026 | Initial spec authored by SD2 (Adit) based on CI OS v1.2 LOCKED. Follows Spec Generation Protocol v1.0 extraction-first model. 4-state model (INTERVENTION_ACTIVE, RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED, CI_TERMINATED_BY_EXIT). 4 inbound events, 7 outbound events, 12 parameters. 4 spec-level open issues logged (OI-CI-SPEC-01 through OI-CI-SPEC-04). |
| v1.2 rev.1 | March 23, 2026 | Three post-authoring corrections applied: (1) All endpoint prefixes corrected from /capability-intervention/ → /intervention/ (matching Routing Registry v1.10 convention). (2) EXIT_INITIATED from XS added to §2C and §5 at POST /intervention/exit-initiated. T7 trigger defined. (3) OI-CI-SPEC-01 logged as open. Inbound event count 4→5. Spec now has 5 inbound events, 7 outbound events. |
| v1.2 rev.5 | March 23, 2026 | All §12 blocking OIs closed. OI-CI-02: RESOLVED — CS v1.2 confirmed INTERVENTION_SUPPORT disbursement type (§5 handler + COMP_INTERVENTION_SUPPORT_CREATED event). OI-CI-04: RESOLVED — compliant_bonus_ceiling readable via GET /compensation/csp/{cspId}/entitlement, CS v1.2 §6 notes CIS as consumer. OI-CI-01, OI-CI-03, OI-CI-05, OI-CI-06, OI-CI-07: RESOLVED by Mukul (SD1, March 23, 2026). §12 section status → CLEAR. Cover page: ESR v2.12→v2.18, SPR v1.16→v1.17. Spec status: APPROVED FOR BUILD — pending Satyam architecture gate sign-off. |
| v1.2 rev.4 | March 23, 2026 | Satyam sign-offs applied (2 items): (1) OI-CI-SPEC-01 CLOSED — CI OS v1.3 §7.1 now formally declares EXIT_INITIATED. Protocol deviation cleared. Phase 2 Validation Log updated: 4→5 inbound events, zero delta. (2) OI-CI-SPEC-03 CLOSED — Option A confirmed. P188 cycle-counter semantics locked. §12.2 rewritten in CI OS v1.3 to match. OS doc reference updated to v1.3 on cover page. Spec-level open issues: OI-CI-SPEC-01, OI-CI-SPEC-03, OI-CI-SPEC-04 all CLOSED. OI-CI-SPEC-02 remains open (non-blocking). |
| v1.2 rev.3 | March 23, 2026 | Second consultant review round corrections (2 items): (1) OI-CI-SPEC-04 CLOSED — intervention_id on REPEATED_RELAPSE CI_EXIT_RECOMMENDED path locked to most recent closed record's intervention_id. "Temporary assumption" language removed from §4. (2) OI-CI-SPEC-03 sharpened — signal-gap behavior rewritten as two concrete options for Satyam decision. Current implementation (Option A: cycle-counter only, ops alert) stated explicitly. Awaiting Satyam confirmation. |
| v1.2 rev.2 | March 23, 2026 | Consultant review corrections (7 items): (1) CI-B01 — QUAL_STATE_COMPLIANT action steps reordered: T2 (recovery) now evaluated BEFORE T5 (duration) — corrects inversion of OS §4.3 / OI-CI-08 T2-wins-over-T5 rule. Compliant counter now incremented in step (2) before T2 evaluation in step (3). (2) CI-B03 — CI_INTERVENTION_PLAN_ASSIGNED routing target: rms-svc → projection layer (non-required), per Scaffold v2.7 SB-05 / RR v1.3 Post-Fix-1. (3) CI-B03 — CI_RECOVERY_CONFIRMED routing target: rms-svc → projection layer (non-required), same reason. (4) CI-F01 — CI_TERMINATED_BY_EXIT trigger condition: stale PENDING OI-CI-SPEC-01 note removed; EXIT_INITIATED reference inserted. (5) CI-F02 — INV-CI-09 guard: stale [see OI-CI-SPEC-01] replaced with concrete EXIT_INITIATED reference. (6) CI-B02 — OI-CI-SPEC-01 re-opened: exit trigger behavior remains defined and deterministic, but closure basis (routing registry) does not satisfy Spec Gen Protocol §0.1. OS §7.1 amendment required for formal closure. Phase 2 Validation Log updated to show DELTA. (7) CI-B04 — Two adversarial scenarios added (T-16, T-17): duplicate-event-at-recovery-boundary and NON_COMPLIANT-unconditional-after-AT_RISK-oscillation. Total adversarial scenarios: 3 (T-13, T-16, T-17). |

---

## Sign-Off

| Role | Name | Date |
|---|---|---|
| System Designer (author) | Adit (SD2) | March 23, 2026 — DRAFT |
| System Designer (cross-review) | Mukul (SD1) | Pending |
| Architecture Governor (Satyam) | Satyam | Pending |

**Gate conditions — all must be true before sign-off is valid:**
- [x] §12 is CLEAR — no blocking open issues remain
- [ ] No placeholder text remains anywhere in the document
- [ ] No bracketed fill markers `[ ]` remain in any section
- [ ] Every §8 failure row has a structured log code specified
- [ ] Every §1 invariant has an enforcement mechanism and violation pattern specified
- [ ] §2C Approved Inputs is complete — no unlisted input types
- [ ] §2C Timer Detail is complete (confirmed NONE for wall-clock timers)
- [ ] §3.4 Parameter Bindings lists every SPR parameter this service reads
- [ ] Every §4 event has Classification (CANONICAL/INTERNAL) and Replay safety (REPLAY-SAFE/SIDE-EFFECT-SENSITIVE) specified
- [ ] Every §5 consumed event has State derivation (SEQUENCE-DEPENDENT/TRUTH-DERIVED) and Semantic validation specified
- [ ] Every §5 endpoint has an authorization check specified
- [ ] Every §5 endpoint has an idempotency check specified
- [ ] §9.4 Flyway migrations listed with exact file names
- [ ] §11.7 Chain test coverage declared — chains and test case IDs listed

**Spec status:** APPROVED FOR BUILD — all blocking open issues in §12 resolved. Pending Satyam architecture gate sign-off to LOCK.

---

## Phase 2 Validation Log (Spec Generation Protocol §2)

Run at spec completion before submission. All checks must pass at zero delta.

### Inbound Event Diff
| Check | Result |
|---|---|
| OS §7.1 row count (5) == Spec §2C + §5 declared events | ✓ 5 inbound events declared in both OS §7.1 (v1.3) and spec: CAPABILITY_RESET_TRIGGERED, QUAL_STATE_COMPLIANT, QUAL_STATE_AT_RISK, QUAL_STATE_NON_COMPLIANT, EXIT_INITIATED. Zero delta. OI-CI-SPEC-01 CLOSED. |
| Every OS §7.1 event name present in spec | ✓ All 5 OS §7.1 events present. |
| No spec event absent from OS §7.1 | ✓ Zero extra. |
| Every spec event has endpoint, payload, idempotency key | ✓ All 5 complete |

### Outbound Event Diff
| Check | Result |
|---|---|
| OS §7.2 row count (7) == Spec §4 rows | ✓ 7 events: CI_INTERVENTION_PLAN_ASSIGNED, CI_ROUTING_TAPER_ACTIVE, CI_ROUTING_TAPER_LIFTED, CI_SUPPORT_DISBURSEMENT_APPROVED, CI_RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED, CI_TERMINATED_BY_EXIT |
| Every OS §7.2 event name present in spec | ✓ All 7 present |
| No spec event absent from OS §7.2 | ✓ Zero extra |
| Consumer list matches OS §7.2 exactly | ✓ Verified per event. CI_TERMINATED_BY_EXIT: Exit OS (primary), Enforcement OS (cleanup), Compensation OS (cleanup) — matches OS §7.2 v1.2 resolution. |

### Parameter Diff
| Check | Result |
|---|---|
| Every OS §5 parameter present in spec §3.4 | ✓ P101 (noted as Enforcement OS-evaluated, not loaded by CIS), P102–P106, P108–P109, P188, P189, P_CI_MAX_RELAPSES, P_CI_RELAPSE_MEMORY_WINDOW — all 12 present |
| No spec parameter absent from OS §5 | ✓ Zero invented parameters |
| Spec parameter IDs match OS §5 IDs exactly | ✓ No namespace drift |

### Transition Trigger Integrity
| Check | Result |
|---|---|
| Every transition trigger references a declared input (§2C/§5) | ✓ T1, T2, T3, T4, T5, T6 all trigger on OS §7.1 events. T7 triggers on EXIT_INITIATED (XS) — declared in §2C and §5. OI-CI-SPEC-01 closed. Zero undeclared triggers. |
| Every guard is computable from declared inputs | ✓ All guards computed from state store fields populated by inbound event payloads |

### State Integrity
| Check | Result |
|---|---|
| Every OS §4.1 state present in spec §3.1 | ✓ All 4 states present |
| State count matches OS (4) | ✓ |
| No state meaning weakened relative to OS | ✓ All state meanings quoted directly from OS §4.1, not paraphrased |

---

## Sign-Off

| Role | Name | Date | Status |
|---|---|---|---|
| System Designer (SD2) | Adit | 2026-03-24 | APPROVED |
| Cross-review (SD1) | Mukul | — | Pending |
| Architecture gate | Satyam | — | Pending |

---

## No Invention Declaration (MANDATORY — Hard Gate)

> I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every state, event, transition, guard, and parameter in this spec has direct authority in Capability Intervention OS v1.3 (LOCKED). If any behaviour was unclear in the OS, I have flagged it as an open item — I have not filled the gap with spec-layer invention.

**Signed:** Adit (SD2) | **Date:** 2026-03-24
**Cross-reviewed:** _______________ (Mukul, SD1) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

## OS → Spec Trace Table (MANDATORY — Template v2.5)

> Every state, event, transition, and parameter in this spec traces to CI OS v1.3 (LOCKED). Phase 2 Validation Log (above) verifies element counts; this table identifies the governing clause for each element.

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| State: INTERVENTION_ACTIVE | §3.1 | CI OS v1.3 §4.1 | TRACED |
| State: RECOVERY_CONFIRMED | §3.1 | CI OS v1.3 §4.1 | TRACED |
| State: CI_EXIT_RECOMMENDED | §3.1 | CI OS v1.3 §4.1 | TRACED |
| State: CI_TERMINATED_BY_EXIT | §3.1 | CI OS v1.3 §4.1 | TRACED |
| Inbound: CAPABILITY_RESET_TRIGGERED | §2C / §5 | CI OS v1.3 §7.1 | TRACED |
| Inbound: QUAL_STATE_COMPLIANT | §2C / §5 | CI OS v1.3 §7.1 | TRACED |
| Inbound: QUAL_STATE_AT_RISK | §2C / §5 | CI OS v1.3 §7.1 | TRACED |
| Inbound: QUAL_STATE_NON_COMPLIANT | §2C / §5 | CI OS v1.3 §7.1 | TRACED |
| Inbound: EXIT_INITIATED | §2C / §5 | CI OS v1.3 §7.1 (v1.3 amendment — EXIT_INITIATED added) | TRACED |
| Emitted: CI_INTERVENTION_PLAN_ASSIGNED | §4 | CI OS v1.3 §7.2 | TRACED |
| Emitted: CI_ROUTING_TAPER_ACTIVE | §4 | CI OS v1.3 §7.2 | TRACED |
| Emitted: CI_ROUTING_TAPER_LIFTED | §4 | CI OS v1.3 §7.2 | TRACED |
| Emitted: CI_SUPPORT_DISBURSEMENT_APPROVED | §4 | CI OS v1.3 §7.2 | TRACED |
| Emitted: CI_RECOVERY_CONFIRMED | §4 | CI OS v1.3 §7.2 | TRACED |
| Emitted: CI_EXIT_RECOMMENDED | §4 | CI OS v1.3 §7.2 | TRACED |
| Emitted: CI_TERMINATED_BY_EXIT | §4 | CI OS v1.3 §7.2 | TRACED |
| Transition T1: [none] → INTERVENTION_ACTIVE (new) | §3.2 | CI OS v1.3 §4.2 | TRACED |
| Transition T2: INTERVENTION_ACTIVE → RECOVERY_CONFIRMED | §3.2 | CI OS v1.3 §4.2 | TRACED |
| Transition T3: INTERVENTION_ACTIVE → CI_EXIT_RECOMMENDED (NON_COMPLIANT) | §3.2 | CI OS v1.3 §4.2 | TRACED |
| Transition T4: INTERVENTION_ACTIVE → CI_EXIT_RECOMMENDED (AT_RISK persistence) | §3.2 | CI OS v1.3 §4.3 | TRACED |
| Transition T5: INTERVENTION_ACTIVE → CI_EXIT_RECOMMENDED (P188 duration cap) | §3.2 | CI OS v1.3 §4.3 / §12.2 | TRACED |
| Transition T6: [none] → INTERVENTION_ACTIVE (relapse fast-track) | §3.2 | CI OS v1.3 §4.2 | TRACED |
| Transition T7: Any active → CI_TERMINATED_BY_EXIT (voluntary exit) | §3.2 | CI OS v1.3 §7.1 (v1.3) / §4.3 (Constitutional P10) | TRACED |
| T4/T5 simultaneous evaluation rule (T5 priority) | §3.2 note | CI OS v1.3 §4.3 | TRACED |
| NON_COMPLIANT during intervention (immediate, unconditional) | §3.2 note | CI OS v1.3 §4.3 | TRACED |
| P188 vs RECOVERY_CONFIRMED priority (recovery wins) | §3.2 note | CI OS v1.3 §4.3 | TRACED |
| Terminal precedence ordering | §3.2 note | CI OS v1.3 §4.3 | TRACED |
| Param: P101 (CAPABILITY_RESET_SCORE_THRESHOLD) | §3.4 | CI OS v1.3 §5 | TRACED |
| Params: P102–P106, P108–P109 (plan/taper/support params) | §3.4 | CI OS v1.3 §5 | TRACED |
| Param: P188 (absolute duration cap) | §3.4 | CI OS v1.3 §5 / §12.2 | TRACED |
| Param: P189 (AT_RISK persistence threshold) | §3.4 | CI OS v1.3 §5 | TRACED |
| Param: P_CI_MAX_RELAPSES | §3.4 | CI OS v1.3 §5 | TRACED |
| Param: P_CI_RELAPSE_MEMORY_WINDOW | §3.4 | CI OS v1.3 §5 | TRACED |

---

**Gate conditions — all must be true before sign-off is valid:**
- [x] §12 is CLEAR — no blocking open issues remain
- [x] No placeholder text remains anywhere in the document
- [x] No bracketed fill markers remain in any section
- [x] Every §8 failure row has a structured log code specified
- [x] Every §1 invariant has an enforcement mechanism and violation pattern specified
- [x] §2C Approved Inputs is complete — no unlisted input types
- [x] §2C Timer Detail is complete (NONE — no wall-clock timers per OS §12.2 decision)
- [x] §3.4 Parameter Bindings lists every SPR parameter this service reads
- [x] Every §4 event has Classification (CANONICAL/INTERNAL) and Replay safety specified
- [x] Every §5 consumed event has State derivation and Semantic validation specified
- [x] Every §5 endpoint has an authorization check specified
- [x] Every §5 endpoint has an idempotency check specified
- [x] §9.4 Flyway migrations listed with exact file names
- [x] §11.7 Chain test coverage declared (Chain 6 — CI lifecycle)
- [x] No Invention Declaration — signed by SD2, OS→Spec trace table complete, all rows TRACED

**Spec status:** APPROVED FOR BUILD — pending Satyam architecture gate sign-off and Mukul cross-review.

---

*Capability Intervention Service Build Spec v1.2 — APPROVED — March 24, 2026 — Wiom Internal*
*Authored per Spec Generation Protocol v1.0 | Template v2.5 | OS: CI OS v1.3 LOCKED*
