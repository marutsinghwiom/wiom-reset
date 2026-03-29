# Enforcement Service (ES) — Build Spec
**Version:** v2.0 DRAFT
**Status:** DRAFT — GENERATED FROM UPSTREAM SOURCES
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | Enforcement Service (ES) |
| OS document + version | Enforcement & FPV OS v2.0 (GOVERNANCE LOCKED) |
| Backend Architecture version | Backend Architecture v2.1 |
| ESR version | ESR v2.20 DRAFT |
| SPR version | SPR v1.17 LOCKED |
| Wave | Wave 1 |
| System designer | [GAP: Assign SD] |
| Open issue IDs referenced | OI-ES-01, OI-ES-02, OI-ES-03, OI-ES-04, OI-ES-05, OI-ES-06, OI-ES-07, OI-ES-08 |
| Approved by (architecture gate) | [Pending] |

<!-- Source: Scaffold v2.17 S05, Governance v2.0 cover -->

> **BUILD SEQUENCING:** ES consumes events from QS, CIS, DAS, ACS. QS must have an approved build spec or locked OS + ESR contract. CIS must have locked OS + ESR. DAS and ACS must have locked OS + ESR contracts for the events ES consumes.

> **AGENT RULE:** This spec is the sole input to code generation for this service. The agent must not read OS documents, ESR, or architecture documents directly. If this spec is incomplete, the agent must stop and flag — not invent behavior to fill the gap.

---

## §0 — Single Responsibility Statement

<!-- Source: Governance v2.0 §1, §14 -->

**This service is responsible for:**
Determining CSP eligibility posture based on two independent tracks: (1) a performance track that reacts to Quality OS composite states and escalates through CLEAR → PATTERN_WATCH → RESTRICTED → PRE_EXIT based on sustained quality degradation patterns, and (2) an integrity track (FPV) that independently processes fraud, asset damage, safety violations, and other integrity events through FPV_CLEAR → FPV_FLAGGED → SUSPENDED → TERMINATED based on EVS v1.0 verification rules. The service resolves precedence between both tracks into a single outward posture and signals downstream OSes (Compensation, D&A, Exit, CI, Asset Recovery) with posture change events. It also proves its own health to downstream consumers per evaluation cycle.

**This service is NOT responsible for:**
<!-- Source: Governance v2.0 §14 -->
- Computing SLA or quality scores (Quality OS)
- Determining routing math or allocation assignments (D&A OS)
- Calculating bonuses, payouts, or economic amounts (Compensation OS)
- Executing exit coordination or timing (Exit OS)
- Recovering assets (Asset Recovery / Custody OS)
- Producing training or enablement content (CI OS)
- Detecting performance degradation independently (Quality OS)
- Providing warning stages beyond what Quality dashboard shows
- Implementing probation or conditional resets
- Negotiating enforcement outcomes
- Comparing CSPs or producing rankings
- Calculating financial recovery amounts
- Executing routing, bonus, or exit actions — only signals posture changes

> **AGENT RULE:** The paragraph above is the bounding box for this service. The agent must not implement behavior outside this description. If a scenario requires behavior outside this description, flag it — do not expand scope.

---

## §1 — Invariant Checklist

<!-- Source: Governance v2.0 §9 — all 14 invariants -->

> **AGENT RULE:** Every invariant below must be implemented as a named guard function. Invariants are not comments. Each one is a runtime check. Violation handling is not uniform — follow the exact pattern specified per invariant row.

| Invariant ID | Rule (exact from OS doc) | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| INV-ENF-01 | Enforcement never independently detects performance degradation. Only reacts to Quality OS states. | `guardPerformanceTrackSourceAuthority()` | Called on every performance track state transition. Validates the trigger event is a Quality OS event (QUAL_STATE_AT_RISK, QUAL_STATE_NON_COMPLIANT, QUAL_STATE_COMPLIANT, QUAL_STATE_RECOVERY, EVALUATION_CYCLE_CLOSED). Rejects any performance transition triggered by non-Quality input. | (A) Reject locally — no event emitted, LOG_INV_ENF_01_VIOLATION, return 422. <!-- Source: Governance v2.0 §9 INV-ENF-01 --> |
| INV-ENF-02 | Performance consequences delayed by Quality P15. FPV bypasses P15. | `guardVisibilityDelay()` | On performance posture change events (RESTRICTED, PRE_EXIT), the `posture_changed_at` timestamp must be >= the triggering Quality state timestamp + P15 delay. FPV events carry `p15_bypass = true` and skip this check entirely. | (A) Reject locally — do not emit posture update if P15 delay not elapsed, LOG_INV_ENF_02_P15_NOT_ELAPSED. For FPV events: no check needed (P15 bypass). <!-- Source: Governance v2.0 §9 INV-ENF-02 --> |
| INV-ENF-03 | Enforcement never executes routing, bonus, or exit actions. Only signals posture changes. Downstream OSes execute. | `guardConsequenceSeparation()` | Code-level enforcement — no RestClient/WebClient calls to D&A, Compensation, or Exit services exist in ES codebase. All downstream communication is via event emission (ENFORCEMENT_POSTURE_UPDATED etc.) routed through HttpRoutingPublisher. | (B) Build-time verification — if any direct service call is detected during code review, reject build. LOG_INV_ENF_03_VIOLATION. <!-- Source: Governance v2.0 §9 INV-ENF-03 --> |
| INV-ENF-04 | Performance and integrity tracks never merge. Independent state machines. | `guardTrackIsolation()` | State store maintains separate `performance_track_state` and `integrity_track_state` columns. No transition in one track reads or writes the other track's state column. Precedence resolution (§7 downstream precedence) is a read-only computation that produces `resolved_posture` without modifying either track's state. | (A) Reject locally — if a handler attempts to transition both tracks in a single operation, throw IllegalStateException, LOG_INV_ENF_04_TRACK_MERGE_VIOLATION. <!-- Source: Governance v2.0 §9 INV-ENF-04 --> |
| INV-ENF-05 | On RECOVERY: freezes. No escalation. Existing consequences remain. PRE_EXIT persists through RECOVERY. | `guardRecoveryFreeze()` | Called on every performance track evaluation during RECOVERY state. If Quality composite = RECOVERY, consecutive window counters (E02, E03) are frozen — neither incremented nor reset. Current posture is held. If current posture = PRE_EXIT, B1 assessment continues. | (A) Reject locally — if any handler attempts to escalate posture during RECOVERY, LOG_INV_ENF_05_RECOVERY_FREEZE_VIOLATION, return 422. No event emitted. <!-- Source: Governance v2.0 §9 INV-ENF-05, §4.1 row "ANY perf state → HOLD" --> |
| INV-ENF-06 | On COMPLIANT: auto-clears to CLEAR. No probation. Full counter reset. | `guardAutoComplianceClear()` | When QUAL_STATE_COMPLIANT is received, performance track state is set to ENF_STATE_CLEAR regardless of current performance state. E02 and E03 counters reset to zero. No probation period. | (A) Reject locally — if auto-clear logic is bypassed or modified (e.g., conditional reset), LOG_INV_ENF_06_PROBATION_VIOLATION. <!-- Source: Governance v2.0 §9 INV-ENF-06, §4.1 rows with "→ CLEAR" --> |
| INV-ENF-07 | Enforcement counts Quality evaluation windows, not independent time. | `guardWindowCountBasis()` | All E02/E03 counter increments are keyed to incoming EVALUATION_CYCLE_CLOSED or QUAL_STATE_* events. No system clock-based escalation. No `@Scheduled` timer drives performance track transitions. | (A) Reject locally — if any timer-based performance escalation is attempted, LOG_INV_ENF_07_INDEPENDENT_TIME_VIOLATION. <!-- Source: Governance v2.0 §9 INV-ENF-07 --> |
| INV-ENF-08 | FPV TERMINATED is irreversible. No transition out. | `guardTerminatedIrreversible()` | Called before any integrity track state transition. If current integrity_track_state = ENF_STATE_TERMINATED, reject all transitions. | (A) Reject locally — return 422, LOG_INV_ENF_08_TERMINATED_IRREVERSIBLE. No event emitted. <!-- Source: Governance v2.0 §9 INV-ENF-08 --> |
| INV-ENF-09 | Integrity consequences supersede performance consequences. No redundant stacking. | `guardPrecedenceResolution()` | When computing resolved_posture for ENFORCEMENT_POSTURE_UPDATED emission, integrity track posture always wins if both tracks are active. SUSPENDED overrides RESTRICTED. TERMINATED overrides PRE_EXIT. PAYOUT_FREEZE overrides BONUS_PAUSE. | (A) Reject locally — if resolved_posture produces stacking (both tracks' consequences active simultaneously without resolution), LOG_INV_ENF_09_STACKING_VIOLATION. <!-- Source: Governance v2.0 §9 INV-ENF-09, §7 --> |
| INV-ENF-10 | Downstream systems see a single resolved posture after precedence resolution. Never competing signals from both tracks. Dominant track provided for traceability only. | `guardSinglePostureOutput()` | ENFORCEMENT_POSTURE_UPDATED event carries exactly one `posture_state` (precedence-resolved) and one `dominant_track` (for traceability). No event carries both track states as independent fields. | (A) Reject locally — if emitted event contains competing posture values, LOG_INV_ENF_10_COMPETING_POSTURE_VIOLATION. <!-- Source: Governance v2.0 §9 INV-ENF-10, ESR v2.20 ENFORCEMENT_POSTURE_UPDATED payload --> |
| INV-ENF-15 | CI Exhaustion Required for Exit. PRE_EXIT requires CI_EXIT_RECOMMENDED. No CSP enters performance exit path without CI having attempted rehabilitation. P101 <= E02 is an architectural invariant. | `guardCiExhaustionForPreExit()` | Called before RESTRICTED → PRE_EXIT transition. Checks that a CI_EXIT_RECOMMENDED signal has been received and stored for this csp_id. If CI_EXIT_RECOMMENDED not present, PRE_EXIT transition is blocked regardless of E03 counter satisfaction. | (A) Reject locally — LOG_INV_ENF_15_CI_GATE_NOT_SATISFIED. Do not emit ENFORCEMENT_POSTURE_UPDATED with PRE_EXIT. Hold in RESTRICTED state. <!-- Source: Governance v2.0 §9 INV-ENF-15, §3.1 PRE_EXIT entry condition, §4.1 RESTRICTED → PRE_EXIT --> |
| INV-ENF-16 | Enforcement must prove it is functioning and current to downstream consumers. Absence of proof signals stale posture. Downstream must not apply posture-dependent logic from stale data. | `guardHealthProofEmission()` | After processing each EVALUATION_CYCLE_CLOSED event, ES emits ES_HEALTHY_CYCLE_CONFIRMED. If EVALUATION_CYCLE_CLOSED is not received within P110 timeout, ES emits a health warning event. | (C) Ops alert — LOG_INV_ENF_16_HEALTH_PROOF_MISSING. If EVALUATION_CYCLE_CLOSED not received within P110, log ops alert. CS must treat posture as unverified. <!-- Source: Governance v2.0 §9 INV-ENF-16, §8.3, BDN-ENF-02 --> |
| INV-ENF-17 | No FPV determination may occur outside EVS v1.0 rules. No discretionary FPV. If EVS doesn't cover the case, FPV cannot be issued — EVS must be amended first. | `guardEvsDeterminism()` | All FPV_FLAGGED → SUSPENDED and SUSPENDED → TERMINATED transitions must reference a valid EVS determination (determination_id, violation_type from VIO-01 through VIO-09, evidence threshold met per EVS §6). | (A) Reject locally — LOG_INV_ENF_17_EVS_RULE_MISSING. No FPV state transition without valid EVS reference. <!-- Source: Governance v2.0 §9 INV-ENF-17, EVS v1.0 §7 --> |
| INV-ENF-18 | Enforcement must not consume signals marked visibility-only. COMPLAINT_VOLUME_ANOMALY_FLAG is the first such signal. | `guardVisibilityOnlyFirewall()` | No handler exists for COMPLAINT_VOLUME_ANOMALY_FLAG. If this event is received at any ES endpoint, return 404 (unlisted event). No routing entry exists for this event to ES. | (A) If somehow received, return 404, LOG_UNLISTED_EVENT_RECEIVED. <!-- Source: Governance v2.0 §9 INV-ENF-18, RR v1.11 event #30 (projection layer only) --> |

> **NOTE on violation patterns:** Not every invariant violation publishes a domain event. Some reject locally with a typed error. Some publish an explicit failure event. Some trigger an ops alert. The agent must follow the exact pattern in the Violation handling column — never default to a single universal pattern.

---

## §2 — Boundary Prohibitions

<!-- Source: Governance v2.0 §14, CEF v2.0, Template v2.5 §2 -->

> **AGENT RULE:** Every item below is a hard constraint. If generating code that would violate any prohibition, stop and flag. Do not find a workaround.

| This service must NEVER: | Architectural reason |
|---|---|
| Read directly from another service's database | Each service owns a dedicated PostgreSQL instance. RDS security groups enforce network-level isolation. Cross-database reads are architecturally prohibited. <!-- Source: CEF v2.0 §5, Template v2.5 §2 --> |
| Make direct RestClient / HTTP calls to adjacent services bypassing HttpRoutingPublisher | All cross-service event dispatch goes through HttpRoutingPublisher. Direct HTTP calls bypass Permit.io authorization, bypass the routing registry, and create hidden coupling. <!-- Source: CEF v2.0, Template v2.5 §2 --> |
| Emit an event it does not own per ESR Event Authority Registry | Event authority is fixed — every event has exactly one authoritative emitter. ES may only emit: ENFORCEMENT_POSTURE_UPDATED, CAPABILITY_RESET_TRIGGERED, ES_HEALTHY_CYCLE_CONFIRMED, RESET_CLEARED. <!-- Source: ESR v2.20, Scaffold v2.17 S05 --> |
| Call `outbox.schedule()` outside of a `@Transactional` method | namastack-outbox guarantees atomicity of state write + outbox_records row only when inside a @Transactional boundary. Publishing outside breaks the outbox guarantee. <!-- Source: CEF v2.0, Template v2.5 §2 --> |
| Write to another service's state store | Domain ownership is absolute. Each service's database is exclusively accessible to that service. <!-- Source: CEF v2.0, Template v2.5 §2 --> |
| Execute routing, bonus, payout, exit, or asset recovery actions | ES only signals posture changes. Consequence execution is the exclusive domain of Compensation, D&A, Exit, and Asset Custody OSes. <!-- Source: Governance v2.0 §1, §6, §14, INV-ENF-03 --> |
| Independently detect performance degradation | Performance track reacts only to Quality OS states. No telemetry input for performance track. <!-- Source: Governance v2.0 §9 INV-ENF-01, §3.1 --> |
| Consume COMPLAINT_VOLUME_ANOMALY_FLAG | This signal is visibility-only. Enforcement must NOT consume it per INV-ENF-18. <!-- Source: Governance v2.0 §9 INV-ENF-18, RR v1.11 rule RR-06 --> |
| Subscribe to any SRS event directly | The only valid path from SRS to ES is: SRS → QS → ES. No routing entry may route an SRS event to enforcement-svc. <!-- Source: RR v1.11 rule RR-06 --> |
| Use `Outbox` directly (bypass `ReplayAwareOutbox`) | All event emission must go through `ReplayAwareOutbox.schedule()` to ensure replay suppression works correctly. <!-- Source: CEF v2.0 §3.3, CLAUDE.md v2.0 Rule 9 --> |

---

## §2B — Dependency Declaration

<!-- Source: Scaffold v2.17 S05, CEF v2.0, Template v2.5 §2B -->

**This service is allowed to depend on:**

| Dependency | Type | Purpose |
|---|---|---|
| Spring ApplicationEventPublisher | Infrastructure | [SUPERSEDED by namastack-outbox — listed for reference only. Use `ReplayAwareOutbox.schedule()` instead.] <!-- Source: CEF v2.0, CLAUDE.md v2.0 Rule 9 --> |
| namastack-outbox (via `ReplayAwareOutbox`) | Infrastructure | Publish domain events within @Transactional method. namastack-outbox persists to outbox_records in same transaction. After commit, HttpRoutingPublisher dispatches. <!-- Source: CEF v2.0 §3.3, Scaffold v2.17 §1.2 --> |
| HttpRoutingPublisher (shared library) | Infrastructure | Cross-service event dispatch. Reads routing rules from Redis registry. Checks Permit.io authorization. Makes HTTP calls to target services. Triggered by namastack-outbox's @OutboxEventHandler after commit. <!-- Source: CEF v2.0, Template v2.5 §2B --> |
| ServiceAuthorizationFilter (shared library) | Infrastructure | Inbound request authorization. Every incoming HTTP request is verified against Permit.io PDP before the controller handles it. <!-- Source: CEF v2.0 §5.1, Template v2.5 §2B --> |
| Own PostgreSQL instance (own only) | Infrastructure | Read/write own state store (`enforcement_postures`, `enforcement_tracks`), outbox_records table (managed by namastack-outbox), processed_events table. No other service's database. <!-- Source: Scaffold v2.17 S05, Template v2.5 §2B --> |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. This service does not write to Redis. <!-- Source: Template v2.5 §2B --> |
| AWS Glue Schema Registry | Infrastructure | HttpRoutingPublisher validates event payloads at runtime before dispatch. Validation is automatic — business code does not call Glue directly. <!-- Source: CEF v2.0, Template v2.5 §2B --> |
| Permit.io PDP (local sidecar) | Infrastructure | ServiceAuthorizationFilter makes sub-millisecond authorization checks against local PDP. No external network call on hot path. <!-- Source: CEF v2.0 §5.1, Template v2.5 §2B --> |
| Clock / scheduler | Infrastructure | Timer for P110 (ES_EVALUATION_CYCLE_CLOSURE_TIMEOUT) — detects when EVALUATION_CYCLE_CLOSED has not arrived within expected window. Also timer for FPV evidence/appeal windows (P162, P163). <!-- Source: Governance v2.0 §5, SPR v1.17 P110, P162, P163 --> |

**This service must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Other service PostgreSQL instances (direct connection) | Architectural prohibition — enforced by RDS security groups <!-- Source: Template v2.5 §2B --> |
| RestClient / WebClient called directly (bypassing HttpRoutingPublisher) | Must go via HttpRoutingPublisher for routing registry + Permit.io enforcement <!-- Source: Template v2.5 §2B --> |
| Kafka / EventBridge / any message bus | Architecture has eliminated the message bus. namastack-outbox + HTTP replaces it entirely. <!-- Source: CEF v2.0, Template v2.5 §2B --> |
| ApplicationEventPublisher (directly) | Superseded by namastack-outbox. Use `ReplayAwareOutbox.schedule()`. <!-- Source: CEF v2.0 §3.3, CLAUDE.md v2.0 Rule 9 --> |
| Outbox (directly, bypassing ReplayAwareOutbox) | `ReplayAwareOutbox` wraps `Outbox` to enforce replay suppression. <!-- Source: CEF v2.0 §3.3 --> |

> **AGENT RULE:** If the generated code introduces a dependency not in the allowed list above, stop and flag. Do not resolve missing data by reaching outside the allowed dependency boundary.

---

## §2C — Approved Inputs

<!-- Source: RR v1.11 ES inbound (12 events), Scaffold v2.17 S05, Governance v2.0 §8.1 -->

> **AGENT RULE:** This service may ONLY be triggered by inputs listed below. No background jobs, no polling loops, no timers, no internal schedulers unless explicitly listed. If a scenario seems to require an unlisted input type, flag it.

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP event dispatch (internal) | EVALUATION_CYCLE_CLOSED | quality-svc via HttpRoutingPublisher → POST /enforcement/evaluation-cycle-closed | Required consumer. Triggers health proof emission. <!-- Source: RR v1.11 #28, Scaffold v2.17 S05 --> |
| HTTP event dispatch (internal) | QUAL_STATE_AT_RISK | quality-svc via HttpRoutingPublisher → POST /enforcement/quality-at-risk | Required consumer. Triggers performance track: CLEAR → PATTERN_WATCH. <!-- Source: RR v1.11 #25, Scaffold v2.17 S05 --> |
| HTTP event dispatch (internal) | QUAL_STATE_NON_COMPLIANT | quality-svc via HttpRoutingPublisher → POST /enforcement/quality-non-compliant | Required consumer. Increments E02/E03 counters. <!-- Source: RR v1.11 #26, Scaffold v2.17 S05 --> |
| HTTP event dispatch (internal) | QUAL_STATE_COMPLIANT | quality-svc via HttpRoutingPublisher → POST /enforcement/quality-compliant | Required consumer. Auto-clears performance track to CLEAR. <!-- Source: RR v1.11 #27, Scaffold v2.17 S05 --> |
| HTTP event dispatch (internal) | QUAL_STATE_RECOVERY | quality-svc via HttpRoutingPublisher → POST /enforcement/qual-state-recovery | Required consumer. Freezes performance track. <!-- Source: RR v1.11 #32, Scaffold v2.17 S05 --> |
| HTTP event dispatch (internal) | CI_RECOVERY_CONFIRMED | intervention-svc via HttpRoutingPublisher → POST /enforcement/ci-recovery-confirmed | Required consumer. Triggers RESET_CLEARED emission. <!-- Source: RR v1.11 #71, Scaffold v2.17 S05 --> |
| HTTP event dispatch (internal) | CI_TERMINATED_BY_EXIT | intervention-svc via HttpRoutingPublisher → POST /enforcement/ci-terminated-by-exit | Required consumer. Enforcement lifecycle cleanup. <!-- Source: RR v1.11 #73, Scaffold v2.17 S05 --> |
| HTTP event dispatch (internal) | TELEMETRY_RELIABILITY_BREACH | quality-svc via HttpRoutingPublisher → POST /enforcement/telemetry-reliability-breach | Required consumer. FPV / pattern input. <!-- Source: RR v1.11 #29, Scaffold v2.17 S05 --> |
| HTTP event dispatch (internal) | LOW_CONVERSION_PATTERN_DETECTED | allocation-svc via HttpRoutingPublisher → POST /enforcement/low-conversion-pattern-detected | Required consumer. FPV / performance input per BDN-DA-01. <!-- Source: RR v1.11 #19, Scaffold v2.17 S05 --> |
| HTTP event dispatch (internal) | DECLINE_PATTERN | allocation-svc via HttpRoutingPublisher → POST /enforcement/decline-pattern | Required consumer. Pattern-based enforcement input. <!-- Source: RR v1.11 #18, Scaffold v2.17 S05 --> |
| HTTP event dispatch (internal) | DEVICE_WRITE_OFF_CONFIRMED | custody-svc via HttpRoutingPublisher → POST /enforcement/device-write-off-confirmed | ES consumer (not marked required in RR). Pattern signal. <!-- Source: RR v1.11 #63, Scaffold v2.17 S05 --> |
| HTTP event dispatch (internal) | CUSTODY_PATTERN_UPDATED | custody-svc via HttpRoutingPublisher → POST /enforcement/custody-pattern-updated | Required consumer. Custody pattern input for posture evaluation. <!-- Source: RR v1.11 #56, Scaffold v2.17 S05 --> |
| Timer / timeout | FPV_EVIDENCE_WINDOW_TIMEOUT | Internal scheduler | Fires when P162 (ENF_FPV_EVIDENCE_WINDOW) elapses after FPV_FLAGGED entry without resolution. See Timer Detail below. <!-- Source: Governance v2.0 §5, EVS v1.0 §8 --> |
| Timer / timeout | FPV_APPEAL_WINDOW_TIMEOUT | Internal scheduler | Fires when P163 (ENF_FPV_APPEAL_WINDOW) elapses after FPV_CONFIRMED without appeal. See Timer Detail below. <!-- Source: Governance v2.0 §5, EVS v1.0 §8 --> |
| Timer / timeout | EVALUATION_CYCLE_CLOSURE_TIMEOUT | Internal scheduler | Fires when P110 elapses after expected EVALUATION_CYCLE_CLOSED without receipt. See Timer Detail below. <!-- Source: SPR v1.17 P110 --> |
| Spring Modulith retry (namastack-outbox retry) | Re-dispatches previously emitted events that were not successfully delivered (outbox_records rows not completed) | namastack-outbox automatic | Not a new input type — namastack-outbox re-delivers existing events on service restart. Handlers must be idempotent. |

**Timer / Scheduler Detail:**

| Timer name | Trigger condition | Interval / schedule | Event emitted on fire | Idempotency key | Guard (skip if) |
|---|---|---|---|---|---|
| `fpv_evidence_window_check` | CSP in ENF_STATE_FPV_FLAGGED state beyond P162 hours without FPV resolution | Every 5 minutes, scan eligible FPV_FLAGGED entities | FPV auto-resolves to FPV_NOT_CONFIRMED (if E05 = false) or auto-escalates to SUSPENDED (if E05 = true) per Governance §4.2 | `csp_id + FPV_EVIDENCE_WINDOW + flagged_date` | Skip if CSP no longer in FPV_FLAGGED state <!-- Source: Governance v2.0 §4.2, §5 E04/E05, EVS v1.0 §8 --> |
| `fpv_appeal_window_check` | CSP in FPV_CONFIRMED state (post-SUSPENDED) beyond P163 hours without appeal submission | Every 5 minutes, scan eligible entities | No new event — appeal window closes. FPV_CONFIRMED stands. | `csp_id + FPV_APPEAL_WINDOW + confirmed_date` | Skip if appeal already submitted or entity no longer in relevant state <!-- Source: Governance v2.0 §5, EVS v1.0 §7.2, §8 --> |
| `evaluation_cycle_closure_timeout` | Expected EVALUATION_CYCLE_CLOSED not received within P110 (4 hours) | Every 15 minutes, check last received EVALUATION_CYCLE_CLOSED timestamp | No domain event emitted — ops alert only: LOG_INV_ENF_16_HEALTH_PROOF_MISSING | `cycle_expected_id + EVAL_TIMEOUT + date` | Skip if EVALUATION_CYCLE_CLOSED already received for this expected cycle <!-- Source: SPR v1.17 P110, Governance v2.0 INV-ENF-16 --> |

---

## §3 — State Model

<!-- Source: Governance v2.0 §3, §4 -->

> **AGENT RULE:** Implement exactly these states with exactly these names. No states may be added, merged, renamed, or implied. If a scenario does not fit these states, flag it.

### 3.1 — States

**Performance Track States:**

| State name (exact) | Meaning in plain English | Terminal state? |
|---|---|---|
| ENF_STATE_CLEAR | No enforcement posture. Good standing. Default state. | No <!-- Source: Governance v2.0 §3.1 --> |
| ENF_STATE_PATTERN_WATCH | Monitoring mode. No consequences. Internal only. Not visible to CSP. | No <!-- Source: Governance v2.0 §3.1 --> |
| ENF_STATE_RESTRICTED | Active consequence posture. Routing taper, bonus pause signaled to downstream. Visible to CSP. | No <!-- Source: Governance v2.0 §3.1 --> |
| ENF_STATE_PRE_EXIT | Exit OS B1 viability assessment triggered. Internal to Enforcement. Exit OS owns communication. Not visible to CSP. | No <!-- Source: Governance v2.0 §3.1 --> |

**Integrity Track (FPV) States:**

| State name (exact) | Meaning in plain English | Terminal state? |
|---|---|---|
| ENF_STATE_FPV_CLEAR | No active integrity investigation. Default. | No <!-- Source: Governance v2.0 §3.2 --> |
| ENF_STATE_FPV_FLAGGED | Integrity event detected. Investigation active. Immediate (bypasses P15). | No <!-- Source: Governance v2.0 §3.2 --> |
| ENF_STATE_SUSPENDED | Full operational suspension. CSP cannot receive new connections. Existing maintained. | No <!-- Source: Governance v2.0 §3.2 --> |
| ENF_STATE_TERMINATED | Permanent exit from network. Irreversible. Triggers B2 exit. | **Yes** — irreversible <!-- Source: Governance v2.0 §3.2, INV-ENF-08 --> |

### 3.2 — Allowed Transitions

**Performance Track Transitions:**

| From state | To state | Trigger event / command | Guard condition | Guard failure behavior |
|---|---|---|---|---|
| ENF_STATE_CLEAR | ENF_STATE_PATTERN_WATCH | QUAL_STATE_AT_RISK received | Quality composite = AT_RISK. E01 = 1 (immediate, structural). | Return 422, LOG_GUARD_VIOLATION_CLEAR_TO_PATTERN_WATCH. If Quality state is not AT_RISK, reject. <!-- Source: Governance v2.0 §4.1 row 1 --> |
| ENF_STATE_PATTERN_WATCH | ENF_STATE_RESTRICTED | QUAL_STATE_NON_COMPLIANT received (consecutive count check) | Quality composite = NON_COMPLIANT for >= E02 consecutive windows. E02 counter >= E02 parameter. | If E02 counter not met, increment counter but do not transition. LOG_COUNTER_INCREMENT_E02. Return 200. <!-- Source: Governance v2.0 §4.1 row 2 --> |
| ENF_STATE_PATTERN_WATCH | ENF_STATE_CLEAR | QUAL_STATE_COMPLIANT received | Quality composite = COMPLIANT. Auto-clear. | None — auto-clear always succeeds if in PATTERN_WATCH. <!-- Source: Governance v2.0 §4.1 row 3 --> |
| ENF_STATE_RESTRICTED | ENF_STATE_PRE_EXIT | QUAL_STATE_NON_COMPLIANT received (consecutive count check) + CI_EXIT_RECOMMENDED received | Quality composite = NON_COMPLIANT for >= E03 additional consecutive windows beyond RESTRICTED entry AND CI_EXIT_RECOMMENDED received. | Two gates: (1) If E03 counter not met, increment counter but do not transition. (2) If CI_EXIT_RECOMMENDED not received, hold in RESTRICTED — LOG_INV_ENF_15_CI_GATE_NOT_SATISFIED. Return 200 (not error — gate not yet satisfied). <!-- Source: Governance v2.0 §4.1 row 4, INV-ENF-15 --> |
| ENF_STATE_RESTRICTED | ENF_STATE_CLEAR | QUAL_STATE_COMPLIANT received | Quality composite = COMPLIANT. Auto-clear. Full reset. E02/E03 counters reset to zero. | None — auto-clear always succeeds. <!-- Source: Governance v2.0 §4.1 row 5 --> |
| ENF_STATE_PRE_EXIT | ENF_STATE_CLEAR | QUAL_STATE_COMPLIANT received | Quality composite = COMPLIANT. Auto-clear. Full reset. | None — auto-clear always succeeds. <!-- Source: Governance v2.0 §4.1 row 6 --> |
| ANY performance state | HOLD (no transition) | QUAL_STATE_RECOVERY received | Quality composite = RECOVERY. Freeze posture. No escalation, no rollback. PRE_EXIT persists through RECOVERY; B1 assessment continues. | Counters frozen — not incremented, not reset. Return 200, LOG_RECOVERY_FREEZE_HOLD. <!-- Source: Governance v2.0 §4.1 row 7 --> |

**Counter Reset Rule:** Consecutive window counters (E02, E03) reset to zero on COMPLIANT only. RECOVERY freezes the count — does not increment or reset. Pre-recovery window counts do not carry across a RECOVERY → AT_RISK cycle.
<!-- Source: Governance v2.0 §4.1 Counter Reset Rule -->

**CI Trigger Rule:** When Quality composite meets CI trigger conditions (AT_RISK for P101 consecutive cycles OR NON_COMPLIANT), ES emits CAPABILITY_RESET_TRIGGERED to CIS, providing trigger_source_state and trigger_reason.
<!-- Source: Governance v2.0 §4.1 CI Trigger Rule, SPR v1.17 P101 -->

**Integrity Track (FPV) Transitions:**

| From state | To state | Trigger event / command | Guard condition | Guard failure behavior |
|---|---|---|---|---|
| ENF_STATE_FPV_CLEAR | ENF_STATE_FPV_FLAGGED | FPV event detected per EVS via TELEMETRY_RELIABILITY_BREACH, LOW_CONVERSION_PATTERN_DETECTED, DECLINE_PATTERN, CUSTODY_PATTERN_UPDATED, DEVICE_WRITE_OFF_CONFIRMED, or Support OS integrity signal | FPV event meets EVS §5 evidence criteria. Bypasses P15. | If event does not meet EVS criteria, do not transition. LOG_FPV_EVIDENCE_INSUFFICIENT. Return 200. <!-- Source: Governance v2.0 §4.2 row 1, EVS v1.0 --> |
| ENF_STATE_FPV_FLAGGED | ENF_STATE_SUSPENDED | Investigation confirms violation per EVS. OR E04 expires without resolution (if E05 = true). | FPV determination = FPV_CONFIRMED per EVS v1.0. OR fpv_evidence_window_check timer fires with E05 = true. | If investigation is still active (FPV_INCONCLUSIVE) and E04 not expired, do not transition. LOG_FPV_INVESTIGATION_ACTIVE. Return 200. <!-- Source: Governance v2.0 §4.2 row 2, EVS v1.0 §7 --> |
| ENF_STATE_FPV_FLAGGED | ENF_STATE_FPV_CLEAR | Investigation resolves. No violation confirmed. | FPV determination = FPV_NOT_CONFIRMED per EVS v1.0. | None — clear always succeeds. <!-- Source: Governance v2.0 §4.2 row 3 --> |
| ENF_STATE_SUSPENDED | ENF_STATE_TERMINATED | Severity = CRITICAL. OR suspension exceeds E04 x 2 without resolution. | EVS severity = CRITICAL (VIO-04, VIO-08) OR suspension duration > E04 x 2. Irreversible. | If severity is not CRITICAL and timeout not exceeded, do not transition. LOG_SUSPENSION_ACTIVE. Return 200. <!-- Source: Governance v2.0 §4.2 row 4 --> |
| ENF_STATE_SUSPENDED | ENF_STATE_FPV_CLEAR | Suspension reviewed. Violation downgraded. Reinstated. | FPV appeal successful: FPV_CONFIRMED reversed to FPV_NOT_CONFIRMED per EVS v1.0 §7.2. | If appeal not submitted or not successful, do not transition. LOG_REINSTATEMENT_NOT_AUTHORIZED. Return 422. <!-- Source: Governance v2.0 §4.2 row 5, EVS v1.0 §7.2 --> |

### 3.3 — State Store Schema

> **AGENT RULE:** These are the exact fields in the state store. Do not add fields. If additional data is needed, flag it — adding fields is an architecture decision.

**Table: `enforcement_postures`** (primary — one row per CSP)

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| csp_id | UUID | Yes | No (PK) | CSP identifier. Primary key. <!-- Source: Scaffold v2.17 S05 --> |
| performance_track_state | Enum (VARCHAR) | Yes | Yes | Current performance track state: ENF_STATE_CLEAR / ENF_STATE_PATTERN_WATCH / ENF_STATE_RESTRICTED / ENF_STATE_PRE_EXIT <!-- Source: Governance v2.0 §3.1 --> |
| integrity_track_state | Enum (VARCHAR) | Yes | Yes | Current integrity track state: ENF_STATE_FPV_CLEAR / ENF_STATE_FPV_FLAGGED / ENF_STATE_SUSPENDED / ENF_STATE_TERMINATED <!-- Source: Governance v2.0 §3.2 --> |
| resolved_posture | Enum (VARCHAR) | Yes | Yes | Precedence-resolved outward posture: ACTIVE / RESTRICTED / SUSPENDED / TERMINATED <!-- Source: ESR v2.20 ENFORCEMENT_POSTURE_UPDATED posture_state enum --> |
| dominant_track | Enum (VARCHAR) | Yes | Yes | PERFORMANCE / INTEGRITY — which track is driving resolved_posture <!-- Source: ESR v2.20 ENFORCEMENT_POSTURE_UPDATED dominant_track field --> |
| e02_consecutive_nc_windows | Integer | Yes | Yes | Counter: consecutive NON_COMPLIANT windows toward RESTRICTED (resets on COMPLIANT, freezes on RECOVERY) <!-- Source: Governance v2.0 §5 E02 --> |
| e03_consecutive_nc_windows_beyond_restricted | Integer | Yes | Yes | Counter: consecutive NON_COMPLIANT windows beyond RESTRICTED entry toward PRE_EXIT (resets on COMPLIANT, freezes on RECOVERY) <!-- Source: Governance v2.0 §5 E03 --> |
| ci_exit_recommended_received | Boolean | Yes | Yes | Whether CI_EXIT_RECOMMENDED has been received for this CSP. Required for PRE_EXIT gate. <!-- Source: Governance v2.0 §3.1 PRE_EXIT entry condition, INV-ENF-15 --> |
| ci_exit_recommended_event_id | UUID | No | Yes | Reference to the CI_EXIT_RECOMMENDED event that satisfied the gate. <!-- Source: Governance v2.0 §6.2 Pre-Exit Signal data requirements --> |
| performance_state_changed_at | ISO-8601 UTC | Yes | Yes | Timestamp of last performance track state change <!-- Source: Governance v2.0 §6.2 --> |
| integrity_state_changed_at | ISO-8601 UTC | No | Yes | Timestamp of last integrity track state change <!-- Source: Governance v2.0 §6.2 --> |
| last_quality_composite | Enum (VARCHAR) | No | Yes | Last received Quality composite state: COMPLIANT / AT_RISK / NON_COMPLIANT / RECOVERY <!-- Source: Governance v2.0 §8.1 --> |
| last_evaluation_cycle_id | String | No | Yes | Last processed evaluation cycle ID <!-- Source: ESR v2.20 EVALUATION_CYCLE_CLOSED cycle_id field --> |
| created_at | ISO-8601 UTC | Yes | No | Row creation timestamp |
| updated_at | ISO-8601 UTC | Yes | Yes | Last update timestamp |

**Table: `enforcement_tracks`** (FPV investigation tracking — one row per active FPV investigation)

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| investigation_id | UUID | Yes | No (PK) | Unique ID for this FPV investigation <!-- Source: EVS v1.0 §9 determination_id --> |
| csp_id | UUID | Yes | No | CSP under investigation <!-- Source: Governance v2.0 §3.2 --> |
| violation_type | Enum (VARCHAR) | Yes | No | VIO-01 through VIO-09 per EVS v1.0 §4 <!-- Source: EVS v1.0 §4 --> |
| damage_type | Enum (VARCHAR) | Yes | No | DEVICE_DAMAGE / DISINTERMEDIATION / FRAUD / SAFETY / DATA_MISUSE <!-- Source: Governance v2.0 §10 --> |
| severity | Enum (VARCHAR) | Yes | Yes | WARNING / SERIOUS / CRITICAL <!-- Source: Governance v2.0 §6.2 FPV Investigation data requirements --> |
| recovery_source | Enum (VARCHAR) | Yes | No | NETBOX_DEPOSIT / WALLET <!-- Source: Governance v2.0 §10, §6.2 --> |
| fpv_status | Enum (VARCHAR) | Yes | Yes | FPV_INCONCLUSIVE / FPV_CONFIRMED / FPV_NOT_CONFIRMED / FPV_REVERSED <!-- Source: EVS v1.0 §7 --> |
| evidence_window_start | ISO-8601 UTC | Yes | No | When evidence collection started <!-- Source: EVS v1.0 §8 --> |
| evidence_window_end | ISO-8601 UTC | Yes | No | evidence_window_start + P162 <!-- Source: SPR v1.17 P162 --> |
| appeal_status | Enum (VARCHAR) | No | Yes | NONE / PENDING / UPHELD / REVERSED <!-- Source: EVS v1.0 §9 --> |
| appeal_window_end | ISO-8601 UTC | No | Yes | Set when FPV_CONFIRMED. Window = confirmed_at + P163 <!-- Source: SPR v1.17 P163 --> |
| flagged_at | ISO-8601 UTC | Yes | No | When FPV_FLAGGED entered |
| suspended_at | ISO-8601 UTC | No | Yes | When SUSPENDED entered |
| terminated_at | ISO-8601 UTC | No | Yes | When TERMINATED entered |
| resolved_at | ISO-8601 UTC | No | Yes | When investigation resolved |
| trigger_event_id | UUID | Yes | No | Event ID that triggered this investigation |
| trigger_event_type | VARCHAR | Yes | No | Event type that triggered this investigation |
| financial_quantifiable | Boolean | No | No | Whether financial damage is quantifiable <!-- Source: Governance v2.0 §6.2 --> |
| estimated_financial_amount | Long | No | No | Estimated financial amount if quantifiable (paise) <!-- Source: Governance v2.0 §6.2 --> |
| created_at | ISO-8601 UTC | Yes | No | Row creation timestamp |
| updated_at | ISO-8601 UTC | Yes | Yes | Last update timestamp |

### 3.4 — Parameter Bindings

<!-- Source: SPR v1.17, Governance v2.0 §5 -->

> **AGENT RULE:** Every parameter below must be loaded from configuration (application.yml / config service). Never hardcode SPR-governed values. TBD defaults must use conservative placeholder values that do not create irreversible consequences.

**Owned parameters (Enforcement OS):**

| P-number | Name | Type | Default | Owner (OS) | Used in (spec section) | Description |
|---|---|---|---|---|---|---|
| P06 | `EO_PATTERN_FREQ_THRESHOLD` | Integer | [TBD — use 999 as conservative placeholder] | Enforcement OS | §3.2 PATTERN_WATCH → RESTRICTED guard (E02 counter check) | Consecutive NON_COMPLIANT windows for RESTRICTED entry. Maps to E02. <!-- Source: SPR v1.17 P06, Governance v2.0 §5 E02 --> |
| P07 | `EO_PATTERN_EVAL_WINDOW` | Integer | [TBD — use 999 as conservative placeholder] | Enforcement OS | §3.2 RESTRICTED → PRE_EXIT guard (E03 counter check) | Rolling window (cycle count) for pattern evaluation. Maps to E03 counter basis. <!-- Source: SPR v1.17 P07, Governance v2.0 §5 E03 --> |
| P08 | `EO_FPV_INVESTIGATION_WINDOW_DAYS` | Integer | [TBD — use 365 as conservative placeholder] | Enforcement OS | §3.2 FPV_FLAGGED → SUSPENDED timeout, §2C timer | Maximum FPV investigation duration (days) before auto-suspension if E05=true. Maps to E04. <!-- Source: SPR v1.17 P08, Governance v2.0 §5 E04 --> |
| P15 | `EO_VISIBILITY_DELAY_DAYS` | Integer | [TBD — use 999 as conservative placeholder] | Enforcement OS | §1 INV-ENF-02 guard | **CONSTITUTIONAL.** Delay (days) between QS state visibility and enforcement consequence. FPV track bypasses P15. <!-- Source: SPR v1.17 P15 (Constitutional) --> |
| P110 | `ES_EVALUATION_CYCLE_CLOSURE_TIMEOUT` | Integer | 4 hours | Enforcement OS / Quality OS | §2C timer, §1 INV-ENF-16 | Max time after expected evaluation cycle closure for EVALUATION_CYCLE_CLOSED to arrive. <!-- Source: SPR v1.17 P110 --> |
| P162 | `ENF_FPV_EVIDENCE_WINDOW` | Integer | [TBD — use 72 hours as conservative placeholder] | Enforcement OS | §2C timer, §3.3 enforcement_tracks.evidence_window_end | Maximum time (hours) for FPV evidence collection before auto-resolution to NOT_CONFIRMED. Per EVS v1.0. <!-- Source: SPR v1.17 P162 --> |
| P163 | `ENF_FPV_APPEAL_WINDOW` | Integer | [TBD — use 168 hours (7 days) as conservative placeholder] | Enforcement OS | §2C timer, §3.3 enforcement_tracks.appeal_window_end | Maximum time (hours) for FPV appeal submission after FPV_CONFIRMED. One appeal only. <!-- Source: SPR v1.17 P163 --> |

**External reads (parameters owned by other OSes but consumed by this service):**

| P-number | Name | Owner (OS) | Used in (spec section) | How consumed |
|---|---|---|---|---|
| P101 | `CI_AT_RISK_TRIGGER_CYCLES` | Capability Intervention OS | §3.2 CI Trigger Rule | Loaded from config. Used to determine when to emit CAPABILITY_RESET_TRIGGERED (AT_RISK for P101 consecutive cycles). Subject to constraint P101 <= P06. <!-- Source: SPR v1.17 P101, Governance v2.0 §4.1 CI Trigger Rule --> |

---

## §4 — Event Emission Rules

<!-- Source: ESR v2.20 events #33, #34, #35, #36; Governance v2.0 §6 -->

> **AGENT RULE:** Publish exactly these domain events with exactly these fields via `ReplayAwareOutbox.schedule()` inside a @Transactional method. No additional events. No additional fields. New events require ESR registration — flag, do not create.

**How emission works in this architecture:**

1. Business code calls `replayAwareOutbox.schedule(new SomeEventHappened(...))` inside `@Transactional`.
2. namastack-outbox persists the event in `outbox_records` in the **same database transaction** as the state write. They commit or roll back together.
3. After the transaction commits, namastack-outbox triggers HttpRoutingPublisher automatically.
4. HttpRoutingPublisher validates the payload against AWS Glue Schema Registry, checks Permit.io authorization, and dispatches HTTP calls to target services per the routing registry.
5. Business code has zero awareness of steps 3–4.

---

### Event: ENFORCEMENT_POSTURE_UPDATED

<!-- Source: ESR v2.20 event #33, Governance v2.0 §6, §7 -->

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** (re-processing produces same state from same Quality inputs, no external side effects beyond signals) |
| Authorised emitter | enforcement-svc — confirmed against ESR Event Authority Registry <!-- Source: ESR v2.20 event #33 --> |
| Java record name | `EnforcementPostureUpdated` |
| Trigger condition | Any posture change in either track that changes the resolved outward posture. Emitted on: CLEAR→RESTRICTED, RESTRICTED→PRE_EXIT, RESTRICTED/PRE_EXIT→CLEAR, FPV_CLEAR→FPV_FLAGGED, FPV_FLAGGED→SUSPENDED, SUSPENDED→TERMINATED, SUSPENDED→FPV_CLEAR, FPV_FLAGGED→FPV_CLEAR. Precedence-resolved to single posture. <!-- Source: Governance v2.0 §6, §7 --> |
| Idempotency key | `csp_id + posture_state + posture_changed_at` |
| Emit timing | **TRANSACTIONAL** — `replayAwareOutbox.schedule()` called inside @Transactional — guaranteed atomic with state write |
| Routing targets (assertion) | CS (required), DAS (required), projection layer (non-required) <!-- Source: RR v1.11 #33, ESR v2.20 event #33 --> |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by this service at publication time |
| aggregateType | String | Yes | "EnforcementPosture" |
| csp_id | UUID | Yes | CSP whose posture changed <!-- Source: ESR v2.20 --> |
| posture_state | Enum: ACTIVE / RESTRICTED / SUSPENDED / TERMINATED | Yes | Precedence-resolved posture. Must be in enum. <!-- Source: ESR v2.20 --> |
| dominant_track | Enum: PERFORMANCE / INTEGRITY | Yes | Which track is driving current posture. <!-- Source: ESR v2.20 --> |
| reason_code | String | Yes | Machine-readable reason code <!-- Source: ESR v2.20 --> |
| posture_changed_at | ISO-8601 UTC | Yes | When posture changed <!-- Source: ESR v2.20 --> |
| prior_posture_state | Enum: ACTIVE / RESTRICTED / SUSPENDED / TERMINATED | No | Previous posture — useful for diffing <!-- Source: ESR v2.20 --> |
| actor | String | Yes | From MDC — propagated from causation event if downstream reaction |
| correlationId | String | Yes | From MDC — Micrometer traceId propagated automatically |
| causationId | String | No | eventId of the inbound event that caused this publication |
| occurredAt | Instant | Yes | Publication timestamp |

**Suppression (Visibility OS):** For R1 (partner-facing), only posture_state, reason_code, posture_changed_at are visible. Enforcement threshold values and window counts SUPPRESSED.
<!-- Source: ESR v2.20 event #33 suppression rule, Governance v2.0 §13 -->

**Validation failures — publication must be rejected if:**
- csp_id absent → reject with ERR_INVALID_PAYLOAD
- posture_state not in enum → reject
- dominant_track not in enum → reject
- reason_code absent → reject

---

### Event: CAPABILITY_RESET_TRIGGERED

<!-- Source: ESR v2.20 event #34, Governance v2.0 §4.1 CI Trigger Rule -->

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** (re-processing from same Quality state produces same trigger) |
| Authorised emitter | enforcement-svc — confirmed against ESR Event Authority Registry <!-- Source: ESR v2.20 event #34 --> |
| Java record name | `CapabilityResetTriggered` |
| Trigger condition | Quality composite meets CI trigger conditions: AT_RISK for P101 consecutive cycles OR NON_COMPLIANT. <!-- Source: Governance v2.0 §4.1 CI Trigger Rule, SPR v1.17 P101 --> |
| Idempotency key | `csp_id + trigger_reason + evaluation_window` |
| Emit timing | **TRANSACTIONAL** — `replayAwareOutbox.schedule()` called inside @Transactional |
| Routing targets (assertion) | CIS (required), projection layer (non-required) <!-- Source: RR v1.11 #34, ESR v2.20 event #34 --> |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by this service |
| aggregateType | String | Yes | "EnforcementPosture" |
| csp_id | UUID | Yes | CSP for whom capability reset is triggered <!-- Source: ESR v2.20 --> |
| trigger_reason | Enum: INSTALLATION_DEFECT_PATTERN / SERVICE_RESOLUTION_PATTERN / INFRASTRUCTURE_FAILURE_PATTERN / MULTIPLE_DOMAIN_FAILURE / AT_RISK_PERSISTENT | Yes | Domain-specific reason for trigger <!-- Source: ESR v2.20 --> |
| trigger_source_state | Enum: AT_RISK_PERSISTENT / NON_COMPLIANT | Yes | Quality OS state that caused trigger <!-- Source: ESR v2.20 --> |
| is_relapse | Boolean | Yes | True if trigger within P108 cycles of prior RECOVERY_CONFIRMED <!-- Source: ESR v2.20 --> |
| evaluation_window | Integer | Yes | Number of Quality OS cycles evaluated before trigger <!-- Source: ESR v2.20 --> |
| effective_at | ISO-8601 UTC | Yes | Timestamp of trigger emission <!-- Source: ESR v2.20 --> |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of the inbound Quality event that caused this trigger |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:**
- trigger_reason not in enum → reject
- trigger_source_state not in enum → reject
- csp_id absent → reject

---

### Event: ES_HEALTHY_CYCLE_CONFIRMED

<!-- Source: ESR v2.20 event #35, Governance v2.0 §8.3, INV-ENF-16, BDN-ENF-02 -->

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** (health proof re-emission is idempotent) |
| Authorised emitter | enforcement-svc — confirmed against ESR Event Authority Registry <!-- Source: ESR v2.20 event #35 --> |
| Java record name | `EsHealthyCycleConfirmed` |
| Trigger condition | After successfully processing an EVALUATION_CYCLE_CLOSED event and completing all posture computations for the cycle. <!-- Source: Governance v2.0 INV-ENF-16, §8.3 --> |
| Idempotency key | `cycle_id + confirmed_at` |
| Emit timing | **TRANSACTIONAL** — `replayAwareOutbox.schedule()` called inside @Transactional |
| Routing targets (assertion) | CS (required), projection layer (non-required) <!-- Source: RR v1.11 #35, ESR v2.20 event #35 --> |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by this service |
| aggregateType | String | Yes | "System" |
| cycle_id | UUID | Yes | Unique identifier of the evaluation cycle <!-- Source: ESR v2.20 --> |
| evaluation_window_start | ISO-8601 UTC | Yes | Start of the evaluation window <!-- Source: ESR v2.20 --> |
| evaluation_window_end | ISO-8601 UTC | Yes | End of the evaluation window <!-- Source: ESR v2.20 --> |
| posture_computations_completed | Integer | Yes | Number of posture computations completed in this cycle <!-- Source: ESR v2.20 --> |
| confirmed_at | ISO-8601 UTC | Yes | Timestamp when the healthy cycle was confirmed <!-- Source: ESR v2.20 --> |
| actor | String | Yes | "enforcement-svc" (system-initiated) |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of the EVALUATION_CYCLE_CLOSED that triggered this |
| occurredAt | Instant | Yes | Publication timestamp |

**Governance:** CS checks for this event per eval cycle. Missing → POSTURE_UNVERIFIED settlement.
<!-- Source: ESR v2.20 event #35 governance rule -->

---

### Event: RESET_CLEARED

<!-- Source: ESR v2.20 event #36, Governance v2.0 §4.3 -->

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** (same CI_RECOVERY_CONFIRMED produces same clear) |
| Authorised emitter | enforcement-svc — confirmed against ESR Event Authority Registry <!-- Source: ESR v2.20 event #36 --> |
| Java record name | `ResetCleared` |
| Trigger condition | CI_RECOVERY_CONFIRMED received from CIS. ES translates CI recovery fact into posture clearance. <!-- Source: Governance v2.0 §4.3, ESR v2.20 event #36 governance note --> |
| Idempotency key | `csp_id + intervention_id` |
| Emit timing | **TRANSACTIONAL** — `replayAwareOutbox.schedule()` called inside @Transactional |
| Routing targets (assertion) | projection layer (non-required) <!-- Source: RR v1.11 #36, ESR v2.20 event #36 --> |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by this service |
| aggregateType | String | Yes | "EnforcementPosture" |
| csp_id | UUID | Yes | CSP whose enforcement reset was cleared <!-- Source: ESR v2.20 --> |
| intervention_id | UUID | Yes | Reference to the CI intervention that triggered recovery <!-- Source: ESR v2.20 --> |
| previous_posture | Enum: RESTRICTED | Yes | Enforcement posture before clearing (always RESTRICTED) <!-- Source: ESR v2.20 --> |
| new_posture | Enum: ACTIVE | Yes | Enforcement posture after clearing (always ACTIVE) <!-- Source: ESR v2.20 --> |
| cleared_at | ISO-8601 UTC | Yes | Timestamp when the reset was cleared <!-- Source: ESR v2.20 --> |
| actor | String | Yes | From MDC — propagated from CI_RECOVERY_CONFIRMED |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of the CI_RECOVERY_CONFIRMED that caused this |
| occurredAt | Instant | Yes | Publication timestamp |

**Governance:** Emitted by ES on consuming CI_RECOVERY_CONFIRMED. CIS does not emit RESET_CLEARED directly.
<!-- Source: ESR v2.20 CIS-ESR-01 -->

---

## §5 — Event Consumption Rules

<!-- Source: RR v1.11 ES inbound (12 events), ESR v2.20, Governance v2.0 §8.1 -->

> **AGENT RULE:** Implement an HTTP endpoint for every event listed. ServiceAuthorizationFilter handles authorization automatically. For HTTP calls received that do not map to a listed endpoint: return 404. Log UNLISTED_EVENT_RECEIVED.

---

### Consumed event: EVALUATION_CYCLE_CLOSED

<!-- Source: RR v1.11 #28, ESR v2.20 event EVALUATION_CYCLE_CLOSED -->

| Field | Value |
|---|---|
| Published by | quality-svc (QS) |
| HTTP endpoint | POST /enforcement/evaluation-cycle-closed <!-- Source: RR v1.11 #28 --> |
| State derivation | **TRUTH-DERIVED** — ES recomputes posture from current store + incoming cycle data. Does not require specific pre-state. |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc via Permit.io. Unauthorized caller → 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must exist in enforcement_postures (or create with defaults). cycle_id must be non-null. overall_quality_state must be in valid enum. |
| Action on receipt | (1) Update last_evaluation_cycle_id, last_quality_composite. (2) Based on overall_quality_state, execute performance track transition logic (§3.2). (3) Check CI trigger rule (P101). (4) Emit ES_HEALTHY_CYCLE_CONFIRMED. (5) Emit ENFORCEMENT_POSTURE_UPDATED if posture changed. |
| Guard condition | overall_quality_state must be a valid Quality composite enum value. |
| Guard failure behavior | Invalid overall_quality_state → return 400, LOG_PAYLOAD_INVALID. |
| Idempotency check | processed_events check using `event_id + csp_id` before any state write. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in QS retries on non-2xx. This endpoint must be idempotent. |

**Inbound payload fields (from ESR v2.20):**

| Field | Type | Required |
|---|---|---|
| csp_id | UUID | Yes |
| cycle_id | String | Yes |
| domain_results | Array[Object] | Yes |
| overall_quality_state | Enum | Yes |
| pull_ratio | Decimal | Yes |
| closed_at | ISO-8601 UTC | Yes |

---

### Consumed event: QUAL_STATE_AT_RISK

<!-- Source: RR v1.11 #25, ESR v2.20 event QUAL_STATE_AT_RISK -->

| Field | Value |
|---|---|
| Published by | quality-svc (QS) |
| HTTP endpoint | POST /enforcement/quality-at-risk <!-- Source: RR v1.11 #25 --> |
| State derivation | **SEQUENCE-DEPENDENT** — requires performance_track_state = ENF_STATE_CLEAR for CLEAR→PATTERN_WATCH. Other states: log and no-op (or increment CI trigger counter). |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc via Permit.io. |
| Semantic validation | csp_id must exist in enforcement_postures (or create with defaults). sla_domain must be in valid enum. |
| Action on receipt | (1) If performance_track_state = ENF_STATE_CLEAR, transition to ENF_STATE_PATTERN_WATCH (E01 = 1, immediate). (2) If already in PATTERN_WATCH or above, update AT_RISK tracking counter for CI trigger rule (P101 consecutive AT_RISK cycles). (3) Emit ENFORCEMENT_POSTURE_UPDATED if posture changed. (4) If P101 AT_RISK threshold met, emit CAPABILITY_RESET_TRIGGERED. |
| Guard condition | Quality composite = AT_RISK. |
| Guard failure behavior | If CSP in RECOVERY, apply RECOVERY freeze (no transition). LOG_RECOVERY_FREEZE_HOLD. Return 200. |
| Idempotency check | processed_events check using `event_id + csp_id`. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in QS retries on non-2xx. |

**Inbound payload fields (from ESR v2.20):**

| Field | Type | Required |
|---|---|---|
| csp_id | String | Yes |
| zone_id | String | Yes |
| sla_domain | Enum | Yes |
| measurement_cycle | String | Yes |
| assessed_at | ISO-8601 UTC | Yes |

---

### Consumed event: QUAL_STATE_NON_COMPLIANT

<!-- Source: RR v1.11 #26, ESR v2.20 event QUAL_STATE_NON_COMPLIANT -->

| Field | Value |
|---|---|
| Published by | quality-svc (QS) |
| HTTP endpoint | POST /enforcement/quality-non-compliant <!-- Source: RR v1.11 #26 --> |
| State derivation | **SEQUENCE-DEPENDENT** — requires performance_track_state in {PATTERN_WATCH, RESTRICTED} for escalation. |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc via Permit.io. |
| Semantic validation | csp_id must exist in enforcement_postures. sla_domain must be in valid enum. prior_state must not be NON_COMPLIANT (not a new state change). |
| Action on receipt | (1) If in PATTERN_WATCH: increment e02_consecutive_nc_windows. If e02_counter >= P06 (E02), transition to RESTRICTED. Signal downstream via ENFORCEMENT_POSTURE_UPDATED. (2) If in RESTRICTED: increment e03_consecutive_nc_windows_beyond_restricted. If e03_counter >= P07 (E03) AND ci_exit_recommended_received = true, transition to PRE_EXIT. Signal downstream. (3) If in CLEAR: first trigger CLEAR → PATTERN_WATCH (AT_RISK implied), then immediately evaluate NON_COMPLIANT counter logic. (4) If not already done for this CSP, check CI trigger rule and emit CAPABILITY_RESET_TRIGGERED if NON_COMPLIANT. |
| Guard condition | Quality composite = NON_COMPLIANT. Not in RECOVERY. |
| Guard failure behavior | If CSP in RECOVERY, apply RECOVERY freeze (no transition, no counter increment). LOG_RECOVERY_FREEZE_HOLD. Return 200. If CSP in ENF_STATE_TERMINATED (integrity), no performance transition — integrity supersedes. Return 200. |
| Idempotency check | processed_events check using `event_id + csp_id`. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in QS retries on non-2xx. |

**Inbound payload fields (from ESR v2.20):**

| Field | Type | Required |
|---|---|---|
| csp_id | String | Yes |
| zone_id | String | Yes |
| sla_domain | Enum | Yes |
| prior_state | Enum | Yes |
| measurement_cycle | String | Yes |
| assessed_at | ISO-8601 UTC | Yes |

---

### Consumed event: QUAL_STATE_COMPLIANT

<!-- Source: RR v1.11 #27, ESR v2.20 event QUAL_STATE_COMPLIANT -->

| Field | Value |
|---|---|
| Published by | quality-svc (QS) |
| HTTP endpoint | POST /enforcement/quality-compliant <!-- Source: RR v1.11 #27 --> |
| State derivation | **TRUTH-DERIVED** — auto-clears to CLEAR regardless of current performance state. |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc via Permit.io. |
| Semantic validation | csp_id must exist in enforcement_postures. |
| Action on receipt | (1) Set performance_track_state = ENF_STATE_CLEAR. (2) Reset e02_consecutive_nc_windows = 0. Reset e03_consecutive_nc_windows_beyond_restricted = 0. (3) If prior performance state was RESTRICTED or PRE_EXIT: emit ENFORCEMENT_POSTURE_UPDATED with posture = ACTIVE (if integrity track is also CLEAR) or resolved posture per precedence. Signal downstream: bonus resume, routing restore. (4) If prior state was PRE_EXIT: signal Exit OS that B1 closed as viable (via posture update). |
| Guard condition | None — auto-clear always applies per INV-ENF-06. |
| Guard failure behavior | None — COMPLIANT always clears. |
| Idempotency check | processed_events check using `event_id + csp_id`. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in QS retries on non-2xx. |

**Inbound payload fields (from ESR v2.20):**

| Field | Type | Required |
|---|---|---|
| csp_id | String | Yes |
| zone_id | String | Yes |
| sla_domain | Enum | Yes |
| measurement_cycle | String | Yes |
| prior_state | Enum | Yes |
| compliant_since | ISO-8601 UTC | Yes |
| assessed_at | ISO-8601 UTC | Yes |

---

### Consumed event: QUAL_STATE_RECOVERY

<!-- Source: RR v1.11 #32, ESR v2.20 event QUAL_STATE_RECOVERY -->

| Field | Value |
|---|---|
| Published by | quality-svc (QS) |
| HTTP endpoint | POST /enforcement/qual-state-recovery <!-- Source: RR v1.11 #32 --> |
| State derivation | **TRUTH-DERIVED** — sets RECOVERY flag regardless of current state. |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc via Permit.io. |
| Semantic validation | csp_id must exist in enforcement_postures. recovering_from must be in valid enum. |
| Action on receipt | (1) Set last_quality_composite = RECOVERY. (2) Freeze counters (do not increment or reset e02/e03). (3) Hold current posture. PRE_EXIT persists through RECOVERY; B1 assessment continues. (4) No posture change event emitted — posture is held, not changed. |
| Guard condition | None — RECOVERY always applies freeze. |
| Guard failure behavior | None. |
| Idempotency check | processed_events check using `event_id + csp_id`. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in QS retries on non-2xx. |

**Inbound payload fields (from ESR v2.20):**

| Field | Type | Required |
|---|---|---|
| csp_id | UUID | Yes |
| recovering_from | Enum: NON_COMPLIANT / AT_RISK | Yes |
| recovery_cycle_count | Integer | Yes |
| recovery_started_at | ISO-8601 UTC | Yes |

---

### Consumed event: CI_RECOVERY_CONFIRMED

<!-- Source: RR v1.11 #71, ESR v2.20 event CI_RECOVERY_CONFIRMED -->

| Field | Value |
|---|---|
| Published by | intervention-svc (CIS) |
| HTTP endpoint | POST /enforcement/ci-recovery-confirmed <!-- Source: RR v1.11 #71 --> |
| State derivation | **TRUTH-DERIVED** — clears posture if CSP was in CI-triggered restricted state. |
| Authorization | ServiceAuthorizationFilter verifies caller is intervention-svc via Permit.io. |
| Semantic validation | csp_id must exist in enforcement_postures. intervention_id must be non-null. |
| Action on receipt | (1) Clear performance posture to CLEAR (CI recovery completed). (2) Reset counters. (3) Emit RESET_CLEARED. (4) Emit ENFORCEMENT_POSTURE_UPDATED if resolved posture changed. (5) Idempotency: duplicate recovery confirmations for the same intervention_id are ignored. |
| Guard condition | CSP should be in a CI-triggered enforcement state. If CSP is already CLEAR, log and no-op (idempotent). |
| Guard failure behavior | If CSP already in CLEAR for performance track, return 200, LOG_CI_RECOVERY_ALREADY_CLEAR. No event emitted. |
| Idempotency check | processed_events check using `event_id + csp_id`. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in CIS retries on non-2xx. |

**Inbound payload fields (from ESR v2.20):**

| Field | Type | Required |
|---|---|---|
| intervention_id | UUID | Yes |
| csp_id | UUID | Yes |
| consecutive_compliant_cycles | Integer | Yes |
| recovery_confirmed_at | ISO-8601 UTC | Yes |

---

### Consumed event: CI_TERMINATED_BY_EXIT

<!-- Source: RR v1.11 #73, ESR v2.20 event CI_TERMINATED_BY_EXIT -->

| Field | Value |
|---|---|
| Published by | intervention-svc (CIS) |
| HTTP endpoint | POST /enforcement/ci-terminated-by-exit <!-- Source: RR v1.11 #73 --> |
| State derivation | **TRUTH-DERIVED** — updates CI tracking state regardless of current enforcement posture. |
| Authorization | ServiceAuthorizationFilter verifies caller is intervention-svc via Permit.io. |
| Semantic validation | csp_id must exist in enforcement_postures. intervention_id must be non-null. |
| Action on receipt | (1) Enforcement lifecycle cleanup: mark CI intervention as terminated for this CSP. Clear ci_exit_recommended_received if applicable. (2) No posture change — exit is already in progress via Exit OS. ES does not independently act on exit. |
| Guard condition | None — lifecycle cleanup always applies. |
| Guard failure behavior | None. |
| Idempotency check | processed_events check using `event_id + csp_id`. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in CIS retries on non-2xx. |

**Inbound payload fields (from ESR v2.20):**

| Field | Type | Required |
|---|---|---|
| intervention_id | UUID | Yes |
| csp_id | UUID | Yes |
| exit_type | Enum: VOLUNTARY | Yes |
| support_disbursed_total | Integer (paise) | Yes |
| taper_lifted | Boolean | Yes |
| terminated_at | ISO-8601 UTC | Yes |

---

### Consumed event: TELEMETRY_RELIABILITY_BREACH

<!-- Source: RR v1.11 #29, ESR v2.20 event TELEMETRY_RELIABILITY_BREACH -->

| Field | Value |
|---|---|
| Published by | quality-svc (QS) |
| HTTP endpoint | POST /enforcement/telemetry-reliability-breach <!-- Source: RR v1.11 #29 --> |
| State derivation | **TRUTH-DERIVED** — ES evaluates this as a potential FPV/integrity input signal. |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc via Permit.io. |
| Semantic validation | csp_id must exist (or create enforcement record with defaults). gap_count must be > 0. |
| Action on receipt | (1) Evaluate against EVS criteria for potential FPV_FLAGGED transition (integrity track). Telemetry reliability breach may constitute evidence for VIO-08 (Service Data Fabrication) or VIO-04 (System Data/Asset Tampering). (2) If EVS evidence threshold met AND integrity_track_state = FPV_CLEAR, transition to FPV_FLAGGED. Create enforcement_tracks investigation record. (3) If evidence insufficient for FPV, store as pattern input for future evaluation. |
| Guard condition | Integrity track must be in FPV_CLEAR or FPV_FLAGGED (adding evidence). If TERMINATED, no-op. |
| Guard failure behavior | If CSP is TERMINATED, return 200, LOG_TERMINATED_CSP_SKIP. |
| Idempotency check | processed_events check using `event_id + csp_id`. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in QS retries on non-2xx. |

**Inbound payload fields (from ESR v2.20):**

| Field | Type | Required |
|---|---|---|
| csp_id | UUID | Yes |
| gap_count | Integer | Yes |
| gap_tolerance | String | Yes |
| evaluation_window | String | Yes |
| breached_at | ISO-8601 UTC | Yes |

---

### Consumed event: LOW_CONVERSION_PATTERN_DETECTED

<!-- Source: RR v1.11 #19, ESR v2.20 event LOW_CONVERSION_PATTERN_DETECTED -->

| Field | Value |
|---|---|
| Published by | allocation-svc (DAS) |
| HTTP endpoint | POST /enforcement/low-conversion-pattern-detected <!-- Source: RR v1.11 #19 --> |
| State derivation | **TRUTH-DERIVED** — ES evaluates as potential FPV/performance input per BDN-DA-01. |
| Authorization | ServiceAuthorizationFilter verifies caller is allocation-svc via Permit.io. |
| Semantic validation | csp_id must exist (or create with defaults). conversion_rate must be >= 0. |
| Action on receipt | (1) Evaluate against EVS criteria for potential FPV input (VIO-03: Lead Manipulation or VIO-05: Unauthorized System Bypass). (2) If EVS evidence threshold met for integrity track: transition FPV_CLEAR → FPV_FLAGGED. (3) If not sufficient for FPV, store as pattern signal for future evaluation. |
| Guard condition | Integrity track must be in FPV_CLEAR or FPV_FLAGGED. If TERMINATED, no-op. |
| Guard failure behavior | If CSP is TERMINATED, return 200, LOG_TERMINATED_CSP_SKIP. |
| Idempotency check | processed_events check using `event_id + csp_id`. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in DAS retries on non-2xx. |

**Inbound payload fields (from ESR v2.20):**

| Field | Type | Required |
|---|---|---|
| csp_id | UUID | Yes |
| zone_id | String | Yes |
| eval_window | String | Yes |
| offers_claimed | Integer | Yes |
| installs_confirmed | Integer | Yes |
| conversion_rate | Decimal | Yes |
| min_sample | Integer | Yes |
| min_conversion | Decimal | Yes |
| detected_at | ISO-8601 UTC | Yes |

---

### Consumed event: DECLINE_PATTERN

<!-- Source: RR v1.11 #18, ESR v2.20 event DECLINE_PATTERN -->

| Field | Value |
|---|---|
| Published by | allocation-svc (DAS) |
| HTTP endpoint | POST /enforcement/decline-pattern <!-- Source: RR v1.11 #18 --> |
| State derivation | **TRUTH-DERIVED** — ES evaluates as pattern-based enforcement input. |
| Authorization | ServiceAuthorizationFilter verifies caller is allocation-svc via Permit.io. |
| Semantic validation | csp_id must exist (or create with defaults). decline_count must be >= 1. zone_id must be non-null. |
| Action on receipt | (1) Evaluate against EVS criteria for potential FPV input (VIO-03: Lead Manipulation if declines are systematic). (2) If EVS evidence threshold met: transition integrity track. (3) If not sufficient, store as pattern signal. |
| Guard condition | Integrity track not TERMINATED. |
| Guard failure behavior | If CSP is TERMINATED, return 200, LOG_TERMINATED_CSP_SKIP. |
| Idempotency check | processed_events check using `event_id + csp_id`. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in DAS retries on non-2xx. |

**Inbound payload fields (from ESR v2.20):**

| Field | Type | Required |
|---|---|---|
| csp_id | String | Yes |
| zone_id | String | Yes |
| pattern_type | Enum | Yes |
| decline_count | Integer | Yes |
| measurement_window | String | Yes |
| detected_at | ISO-8601 UTC | Yes |

---

### Consumed event: DEVICE_WRITE_OFF_CONFIRMED

<!-- Source: RR v1.11 #63, ESR v2.20 event DEVICE_WRITE_OFF_CONFIRMED -->

| Field | Value |
|---|---|
| Published by | custody-svc (ACS) |
| HTTP endpoint | POST /enforcement/device-write-off-confirmed <!-- Source: RR v1.11 #63 --> |
| State derivation | **TRUTH-DERIVED** — ES evaluates as potential FPV/integrity pattern signal. |
| Authorization | ServiceAuthorizationFilter verifies caller is custody-svc via Permit.io. |
| Semantic validation | csp_id must exist (or create with defaults). netbox_id must be non-null. |
| Action on receipt | (1) Evaluate as potential VIO-04 (System Data/Asset Tampering) evidence for FPV track. Device write-off may indicate damage. (2) If EVS evidence threshold met combined with other signals: transition integrity track. (3) Store as pattern input. |
| Guard condition | Integrity track not TERMINATED. |
| Guard failure behavior | If CSP is TERMINATED, return 200, LOG_TERMINATED_CSP_SKIP. |
| Idempotency check | processed_events check using `event_id + csp_id`. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in ACS retries on non-2xx. |

**Inbound payload fields (from ESR v2.20):**

| Field | Type | Required |
|---|---|---|
| netbox_id | UUID | Yes |
| csp_id | UUID | Yes |
| accrued_carry_fee | Integer (units) | Yes |
| carry_fee_cap | Integer (units) | Yes |
| device_value | Integer (units) | Yes |
| total_liability | Integer (units) | Yes |
| deposit_forfeited | Integer (units) | Yes |
| residual | Integer (units) | Yes |
| satisfies_custody_gate | Boolean | Yes |
| confirmed_at | ISO-8601 UTC | Yes |

---

### Consumed event: CUSTODY_PATTERN_UPDATED

<!-- Source: RR v1.11 #56, ESR v2.20 event CUSTODY_PATTERN_UPDATED -->

| Field | Value |
|---|---|
| Published by | custody-svc (ACS) |
| HTTP endpoint | POST /enforcement/custody-pattern-updated <!-- Source: RR v1.11 #56 --> |
| State derivation | **TRUTH-DERIVED** — ES evaluates as custody pattern input for posture evaluation. |
| Authorization | ServiceAuthorizationFilter verifies caller is custody-svc via Permit.io. |
| Semantic validation | csp_id must exist (or create with defaults). pattern_state must be in {BREACH, CLEAR}. failure_count >= 0. pattern_types must not be empty on BREACH. |
| Action on receipt | (1) If pattern_state = BREACH: evaluate as potential FPV evidence (VIO-04: System Data/Asset Tampering). May contribute to FPV_FLAGGED transition if EVS criteria met. (2) If pattern_state = CLEAR: update tracking, remove custody pattern signal for this CSP. |
| Guard condition | Integrity track not TERMINATED. |
| Guard failure behavior | If CSP is TERMINATED, return 200, LOG_TERMINATED_CSP_SKIP. |
| Idempotency check | processed_events check using `event_id + csp_id`. Duplicate → return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | namastack-outbox in ACS retries on non-2xx. |

**Inbound payload fields (from ESR v2.20):**

| Field | Type | Required |
|---|---|---|
| csp_id | UUID | Yes |
| pattern_state | Enum: BREACH / CLEAR | Yes |
| failure_count | Integer | Yes |
| pattern_types | Array of String | Yes |
| window_ref | String | Yes |
| threshold_ref | String | Yes |
| assessed_at | ISO-8601 UTC | Yes |

---

## §6 — Command Interface

<!-- Source: Governance v2.0 — no external commands for ES -->

> **AGENT RULE:** Implement only the commands listed. No additional endpoints.

ES has **no external command endpoints**. All inputs are consumed events from other services. ES does not accept commands from CSP App, Customer App, or any external caller.

| Command name | HTTP method + path | Caller | Input fields + types | Validation rules | Output / events published |
|---|---|---|---|---|---|
| NONE | — | — | — | — | — |

<!-- Source: Governance v2.0 §14 — ES explicitly does NOT accept external commands. All triggers are event-driven. -->

---

## §6B — Read Interface

<!-- Source: Governance v2.0 §13 -->

[GAP: The Governance document §13 defines what the CSP sees and doesn't see, but no explicit read endpoint specification exists in the upstream documents. The build spec needs a §6B section defining the exact GET endpoint(s) for CSP-facing enforcement posture visibility. The Governance doc states the CSP should see: current enforcement posture (when RESTRICTED or worse), current integrity status (when FPV_FLAGGED or worse), restriction details, enablement resources, investigation status. The CSP should NOT see: PATTERN_WATCH state, E02/E03 window counts, PRE_EXIT status, EVS threshold values, internal posture resolution logic. A Data Access OS or RMS read endpoint specification is needed to define the exact response fields. This is a GAP-CONTRACT that should be resolved before build approval.]

**Provisional read endpoint (derived from Governance §13, subject to Data Access OS specification):**

| Endpoint | Method | Caller | Description |
|---|---|---|---|
| GET /enforcement/{csp_id}/posture | GET | CSP App (via API Gateway), Ops | Returns current enforcement posture for a CSP |

**Provisional response fields (derived from Governance §13.1 + §13.2 suppression rules):**

| Field | Type | Visible to CSP? | Notes |
|---|---|---|---|
| csp_id | UUID | Yes | |
| posture_state | Enum: ACTIVE / RESTRICTED / SUSPENDED / TERMINATED | Yes (when RESTRICTED or worse) | ACTIVE is not surfaced (default) |
| integrity_status | Enum: CLEAR / FLAGGED / SUSPENDED / TERMINATED | Yes (when FLAGGED or worse) | CLEAR is not surfaced |
| reason_code | String | Yes | Machine-readable reason |
| posture_changed_at | ISO-8601 UTC | Yes | When posture changed |
| investigation_status | String | Yes (when FPV_FLAGGED) | Status of active investigation |
| — | — | **NOT visible** | PATTERN_WATCH state, E02/E03 counts, PRE_EXIT status, EVS thresholds, FPV trigger payload details |

<!-- Source: Governance v2.0 §13 — provisional, subject to Data Access OS spec -->

---

## §7 — Idempotency Rules

<!-- Source: CEF v2.0 §4, Template v2.5 §7 -->

> **AGENT RULE:** Idempotency must protect all three: state writes, event publications, external side effects.

| Operation | Idempotency key | Deduplication mechanism | Behavior on duplicate |
|---|---|---|---|
| Handle EVALUATION_CYCLE_CLOSED | `event_id + csp_id` | Check processed_events table before state write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle QUAL_STATE_AT_RISK | `event_id + csp_id` | Check processed_events table before state write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle QUAL_STATE_NON_COMPLIANT | `event_id + csp_id` | Check processed_events table before state write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle QUAL_STATE_COMPLIANT | `event_id + csp_id` | Check processed_events table before state write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle QUAL_STATE_RECOVERY | `event_id + csp_id` | Check processed_events table before state write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle CI_RECOVERY_CONFIRMED | `event_id + csp_id` | Check processed_events table before state write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle CI_TERMINATED_BY_EXIT | `event_id + csp_id` | Check processed_events table before state write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle TELEMETRY_RELIABILITY_BREACH | `event_id + csp_id` | Check processed_events table before state write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle LOW_CONVERSION_PATTERN_DETECTED | `event_id + csp_id` | Check processed_events table before state write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle DECLINE_PATTERN | `event_id + csp_id` | Check processed_events table before state write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle DEVICE_WRITE_OFF_CONFIRMED | `event_id + csp_id` | Check processed_events table before state write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle CUSTODY_PATTERN_UPDATED | `event_id + csp_id` | Check processed_events table before state write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Publish ENFORCEMENT_POSTURE_UPDATED | `csp_id + posture_state + posture_changed_at` | Check before replayAwareOutbox.schedule() | Silently skip publication. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish CAPABILITY_RESET_TRIGGERED | `csp_id + trigger_reason + evaluation_window` | Check before replayAwareOutbox.schedule() | Silently skip publication. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish ES_HEALTHY_CYCLE_CONFIRMED | `cycle_id + confirmed_at` | Check before replayAwareOutbox.schedule() | Silently skip publication. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish RESET_CLEARED | `csp_id + intervention_id` | Check before replayAwareOutbox.schedule() | Silently skip publication. Log DUPLICATE_PUBLICATION_SUPPRESSED. |

**Processed events table schema:**

<!-- Source: CEF v2.0 §4.2 -->

| Field | Type | Purpose |
|---|---|---|
| event_id | UUID | Primary dedup key (composite PK with partition_key) |
| partition_key | VARCHAR(255) | csp_id for this service (entity scope = csp) |
| processing_status | VARCHAR(20) | PROCESSED / DUPLICATE / SUPERSEDED / FAILED / REPLAY_SKIPPED |
| processed_at | ISO-8601 UTC | Audit trail |
| superseded_by | UUID | Winning event_id if this event was superseded |
| failure_context | JSONB | Error details if FAILED |

---

## §8 — Failure Handling

<!-- Source: Governance v2.0 invariants, CEF v2.0, Template v2.5 §8 -->

> **AGENT RULE:** Every failure path below must be implemented explicitly. "Log and continue" is not valid.

| Failure scenario | Failure type | State after failure | Event published (or NONE) | HTTP response code | Structured log code | Recovery path |
|---|---|---|---|---|---|---|
| Guard condition fails on performance track transition (e.g., E02 not met) | Domain | State unchanged (counter may increment) | NONE | 200 (not an error — gate not yet satisfied) | LOG_GUARD_COUNTER_INCREMENT | Caller continues sending Quality events. Counter increments naturally. <!-- Source: Governance v2.0 §4.1 --> |
| Guard condition fails — CI gate not satisfied for PRE_EXIT | Domain | State unchanged — held in RESTRICTED | NONE | 200 | LOG_INV_ENF_15_CI_GATE_NOT_SATISFIED | Wait for CI_EXIT_RECOMMENDED from CIS. <!-- Source: Governance v2.0 INV-ENF-15 --> |
| Guard condition fails — TERMINATED CSP receives event | Domain | State unchanged | NONE | 200 | LOG_TERMINATED_CSP_SKIP | No recovery needed — CSP is permanently exited. <!-- Source: Governance v2.0 INV-ENF-08 --> |
| Duplicate inbound event (same idempotency key) | Validation | State unchanged | NONE | 200 (idempotent) | DUPLICATE_EVENT_DISCARDED | None needed. <!-- Source: CEF v2.0 §4 --> |
| Invalid payload — required field missing | Validation | State unchanged | NONE | 400 | LOG_PAYLOAD_INVALID | Caller corrects payload. <!-- Source: Template v2.5 §8 --> |
| Invalid payload — enum value not in valid set | Validation | State unchanged | NONE | 400 | LOG_PAYLOAD_INVALID_ENUM | Caller corrects payload. <!-- Source: Template v2.5 §8 --> |
| Unauthorized inbound call | Infrastructure | State unchanged | NONE | 403 | LOG_UNAUTHORIZED_INBOUND | Ops alert — routing registry or Permit.io misconfiguration. <!-- Source: CEF v2.0 §5.1, Template v2.5 §8 --> |
| Unlisted event received at unknown endpoint | Infrastructure | State unchanged | NONE | 404 | LOG_UNLISTED_EVENT_RECEIVED | Ops alert — routing registry misconfiguration. <!-- Source: Template v2.5 §5 --> |
| Outbound dispatch to downstream service fails | Infrastructure | State written. Event published. outbox_records row incomplete. | Event published and persisted. | N/A — namastack-outbox retries automatically | LOG_DISPATCH_INCOMPLETE | Automatic: namastack-outbox retries. Alert fires if stuck beyond threshold. <!-- Source: CEF v2.0, Template v2.5 §8 --> |
| State write fails (DB error) | Infrastructure | State unchanged. Transaction rolls back. outbox_records row also rolled back (same @Transactional). | NONE — transaction rolled back atomically | 500 | LOG_STATE_WRITE_FAILED | Caller retries. No orphaned events. <!-- Source: Template v2.5 §8 --> |
| EVALUATION_CYCLE_CLOSED not received within P110 | Infrastructure | State unchanged | NONE (ops alert only) | N/A (timer-driven) | LOG_INV_ENF_16_HEALTH_PROOF_MISSING | Ops investigates Quality OS health. Downstream CS treats posture as unverified. <!-- Source: Governance v2.0 INV-ENF-16, SPR v1.17 P110 --> |
| EVS determination cannot be made — evidence type not covered by EVS | Domain | State unchanged — FPV not issued | NONE | 200 | LOG_INV_ENF_17_EVS_RULE_MISSING | EVS must be amended to cover the new case before FPV can be issued. <!-- Source: Governance v2.0 INV-ENF-17, EVS v1.0 --> |
| FPV evidence window (P162) expires with insufficient evidence | Domain | FPV_FLAGGED → FPV_CLEAR (auto-resolve to NOT_CONFIRMED) OR FPV_FLAGGED → SUSPENDED (if E05 = true) | ENFORCEMENT_POSTURE_UPDATED | N/A (timer-driven) | LOG_FPV_EVIDENCE_WINDOW_EXPIRED | Deterministic per E05 parameter. <!-- Source: Governance v2.0 §4.2, §5 E04/E05 --> |
| Late event rejected (timestamp < watermark) | Infrastructure | State unchanged | NONE | 200 (routed event) | LOG_LATE_EVENT_REJECTED | No recovery — event is stale. processed_events records FAILED with LATE_EVENT_REJECTED. <!-- Source: CEF v2.0 §1.3 --> |

---

## §9 — Persistence Model

<!-- Source: Scaffold v2.17 S05, CEF v2.0 §4, §6 -->

> **AGENT RULE:** This service owns three distinct storage concerns. Never merge them.

### 9.1 — State Store (mutable — owned by this service)

**Table: `enforcement_postures`** — see §3.3 for full schema.

**Row-level audit trigger:** Yes — enforcement_postures is a state machine root entity requiring audit triggers.
<!-- Source: CEF v2.0 §6.2 -->

**Table: `enforcement_tracks`** — see §3.3 for full schema.

**Row-level audit trigger:** Yes — enforcement_tracks records FPV investigation lifecycle and requires audit triggers.

### 9.2 — Event Publication (namastack-outbox managed)

namastack-outbox automatically creates and manages the outbox_records table. Do not create custom DDL for this.

| Table | Purpose | Managed by |
|---|---|---|
| `outbox_records` | Active outbox. Rows are INSERT on `replayAwareOutbox.schedule()`, polled and dispatched by namastack-outbox. | namastack-outbox — auto-created <!-- Source: CEF v2.0 §4.1 --> |

**Event payload envelope — all domain events carry the DomainEvent interface fields (enforced by DomainEvent interface):**
<!-- Source: CLAUDE.md v2.0 Rule 4 -->

| Field | Type | Required | Description |
|---|---|---|---|
| eventId | String (UUID) | Yes | Unique event identifier. |
| eventType | String | Yes | e.g., "ENFORCEMENT_POSTURE_UPDATED" |
| eventVersion | Integer | Yes | Default 1 |
| eventClass | String | Yes | FACT |
| eventTimestamp | Instant | Yes | Business timestamp |
| sourceService | String | Yes | "enforcement-svc" |
| entityScope | String | Yes | "csp" (or "system" for ES_HEALTHY_CYCLE_CONFIRMED) |
| entityId | String | Yes | csp_id |
| partitionKey | String | Yes | csp_id (or event_id for system-scoped events) |
| correlationId | String | Yes | From MDC |
| aggregateType | String | Yes | "EnforcementPosture" (or "System") |
| actor | String | Yes | From MDC |
| causationId | String | No | eventId of trigger event |
| occurredAt | Instant | Yes | Business timestamp |

### 9.3 — Idempotency Store

`processed_events` table — see §7. Created via Flyway migration. Managed by this service.
<!-- Source: CEF v2.0 §4.2 -->

### 9.4 — Flyway Migration Sequence

| Migration | Purpose | SQL file name |
|---|---|---|
| V1 | Audit trigger function (shared) | V1__create_audit_function.sql |
| V2 | Domain tables: enforcement_postures, enforcement_tracks | V2__create_domain_tables.sql |
| V3 | Audit tables + triggers for enforcement_postures and enforcement_tracks | V3__create_audit_tables.sql |
| V4 | processed_events table + indexes | V4__create_processed_events.sql |
| V5 | Indexes on domain tables (csp_id, performance_track_state, integrity_track_state, investigation_id) | V5__create_indexes.sql |
| V6 | Enum types: performance_track_state_enum, integrity_track_state_enum, resolved_posture_enum, fpv_status_enum, damage_type_enum, severity_enum, violation_type_enum | V6__create_enum_types.sql |

**namastack-outbox managed tables (no Flyway — auto-created):**
- `outbox_records`

---

## §10 — Recovery Behavior

<!-- Source: CEF v2.0 §3, Template v2.5 §10, Governance v2.0 §8.3 -->

### 10.1 — Automatic Recovery (No Human Intervention)

| Scenario | What happens | Agent action required |
|---|---|---|
| This service's outbound dispatch fails (downstream unreachable) | namastack-outbox marks outbox_records row incomplete. Polls and retries per service retry policy (default: exponential, max 5 retries). | **None.** namastack-outbox handles automatically. <!-- Source: CEF v2.0 --> |
| This service crashes mid-transaction | PostgreSQL rolls back. Both the state write and the outbox_records row are atomically undone. No orphaned events. | **None.** <!-- Source: Template v2.5 §10 --> |
| This service restarts with pending dispatches | namastack-outbox scans outbox_records on startup for incomplete rows and retries them. | **None.** <!-- Source: CEF v2.0 --> |
| This service receives a duplicate HTTP dispatch (namastack retry from upstream) | processed_events idempotency check prevents duplicate state write. Returns 200. | **§7 idempotency implementation required.** <!-- Source: CEF v2.0 §4 --> |

### 10.2 — State Reconstruction (Ops Runbook — Not Automated Code)

| Scenario | Recovery path |
|---|---|
| State store corruption or data loss | **Primary:** PostgreSQL PITR — restore RDS instance to point-in-time before corruption. |
| Beyond PITR window | **Secondary:** Re-dispatch events from Snowflake. All events ES ever received exist in Snowflake. Ops script reads and re-dispatches as HTTP calls to ES endpoints. |

**Enforcement-specific recovery (Governance §8.3):** On ES restore after downtime: recompute posture from current Quality state, signal current posture to downstream, resolution is forward-effective. Downstream CS must have flagged posture as unverified during outage (ES_HEALTHY_CYCLE_CONFIRMED was missing).
<!-- Source: Governance v2.0 §8.3 -->

### 10.3 — Partition Key

| Field | Value |
|---|---|
| Partition key | `csp_id` — the entity whose state must never have concurrent conflicting writes <!-- Source: ESR v2.20, Scaffold v2.17 S05 --> |
| Ordering key within partition | `occurredAt` — events for the same csp_id are ordered by this field in Snowflake |

---

## §11 — Conformance Test Specification

<!-- Source: Governance v2.0 invariants + §4 transitions, Template v2.5 §11 -->

### 11.1 — State machine tests

**Performance Track Tests:**

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-01 | CLEAR → PATTERN_WATCH on AT_RISK | POST /enforcement/quality-at-risk with csp in CLEAR state | performance_track_state = PATTERN_WATCH. No ENFORCEMENT_POSTURE_UPDATED emitted (PATTERN_WATCH is internal, resolved posture remains ACTIVE). | INV-ENF-01 <!-- Source: Governance v2.0 §4.1 row 1 --> |
| T-02 | PATTERN_WATCH → RESTRICTED after E02 consecutive NON_COMPLIANT | Send QUAL_STATE_NON_COMPLIANT E02 times with csp in PATTERN_WATCH | performance_track_state = RESTRICTED. ENFORCEMENT_POSTURE_UPDATED emitted with posture_state = RESTRICTED. | §3.2, P06 <!-- Source: Governance v2.0 §4.1 row 2 --> |
| T-03 | PATTERN_WATCH → RESTRICTED fails before E02 threshold | Send QUAL_STATE_NON_COMPLIANT (E02 - 1) times | performance_track_state = PATTERN_WATCH. e02_counter incremented. No ENFORCEMENT_POSTURE_UPDATED. | §3.2, P06 <!-- Source: Governance v2.0 §4.1 row 2 --> |
| T-04 | PATTERN_WATCH → CLEAR on COMPLIANT | POST /enforcement/quality-compliant with csp in PATTERN_WATCH | performance_track_state = CLEAR. e02_counter = 0. No ENFORCEMENT_POSTURE_UPDATED (was internal state). | INV-ENF-06 <!-- Source: Governance v2.0 §4.1 row 3 --> |
| T-05 | RESTRICTED → PRE_EXIT after E03 windows + CI_EXIT_RECOMMENDED | (1) Receive CI_EXIT_RECOMMENDED proxy signal. (2) Send QUAL_STATE_NON_COMPLIANT E03 times with csp in RESTRICTED | performance_track_state = PRE_EXIT. ENFORCEMENT_POSTURE_UPDATED emitted. | INV-ENF-15, §3.2 <!-- Source: Governance v2.0 §4.1 row 4 --> |
| T-06 | RESTRICTED → PRE_EXIT blocked without CI_EXIT_RECOMMENDED | Send QUAL_STATE_NON_COMPLIANT E03 times with csp in RESTRICTED but ci_exit_recommended_received = false | performance_track_state = RESTRICTED (held). LOG_INV_ENF_15_CI_GATE_NOT_SATISFIED. | INV-ENF-15 <!-- Source: Governance v2.0 §4.1 row 4, INV-ENF-15 --> |
| T-07 | RESTRICTED → CLEAR on COMPLIANT (full reset) | POST /enforcement/quality-compliant with csp in RESTRICTED | performance_track_state = CLEAR. e02_counter = 0. e03_counter = 0. ENFORCEMENT_POSTURE_UPDATED emitted with posture_state = ACTIVE. Bonus resume + routing restore signaled. | INV-ENF-06 <!-- Source: Governance v2.0 §4.1 row 5 --> |
| T-08 | PRE_EXIT → CLEAR on COMPLIANT (full reset) | POST /enforcement/quality-compliant with csp in PRE_EXIT | performance_track_state = CLEAR. All counters reset. ENFORCEMENT_POSTURE_UPDATED emitted. B1 closed as viable. | INV-ENF-06 <!-- Source: Governance v2.0 §4.1 row 6 --> |
| T-09 | RECOVERY freezes posture (any performance state) | POST /enforcement/qual-state-recovery with csp in RESTRICTED | performance_track_state = RESTRICTED (unchanged). e02/e03 counters frozen. No ENFORCEMENT_POSTURE_UPDATED. | INV-ENF-05 <!-- Source: Governance v2.0 §4.1 row 7 --> |
| T-10 | PRE_EXIT persists through RECOVERY | POST /enforcement/qual-state-recovery with csp in PRE_EXIT | performance_track_state = PRE_EXIT. B1 assessment continues. Counters frozen. | INV-ENF-05 <!-- Source: Governance v2.0 §4.1 "PRE_EXIT persists through RECOVERY" --> |
| T-11 | Counter reset rule: RECOVERY does not reset counters | (1) Set e02_counter = 2. (2) Receive RECOVERY. (3) Receive AT_RISK. | e02_counter = 2 (frozen during RECOVERY, not reset). Counter does not carry across RECOVERY → AT_RISK cycle per counter reset rule. | §4.1 Counter Reset Rule <!-- Source: Governance v2.0 §4.1 Counter Reset Rule --> |
| T-12 | CI trigger: AT_RISK persistent for P101 cycles | Send QUAL_STATE_AT_RISK P101 times consecutively | CAPABILITY_RESET_TRIGGERED emitted to CIS with trigger_source_state = AT_RISK_PERSISTENT. | §3.2 CI Trigger Rule <!-- Source: Governance v2.0 §4.1 CI Trigger Rule --> |
| T-13 | CI trigger: NON_COMPLIANT immediate | Send QUAL_STATE_NON_COMPLIANT once | CAPABILITY_RESET_TRIGGERED emitted to CIS with trigger_source_state = NON_COMPLIANT. | §3.2 CI Trigger Rule <!-- Source: Governance v2.0 §4.1 CI Trigger Rule --> |

**Integrity Track (FPV) Tests:**

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-14 | FPV_CLEAR → FPV_FLAGGED on EVS-qualifying event | Send integrity signal meeting EVS criteria with csp in FPV_CLEAR | integrity_track_state = FPV_FLAGGED. enforcement_tracks row created. ENFORCEMENT_POSTURE_UPDATED emitted (if resolved posture changed). P15 bypass confirmed. | INV-ENF-02 (FPV bypass), INV-ENF-17 <!-- Source: Governance v2.0 §4.2 row 1 --> |
| T-15 | FPV_FLAGGED → SUSPENDED on investigation confirmed | FPV determination = FPV_CONFIRMED per EVS | integrity_track_state = SUSPENDED. ENFORCEMENT_POSTURE_UPDATED emitted with posture_state = SUSPENDED. Routing = 0, payout freeze signaled. | §3.2, INV-ENF-17 <!-- Source: Governance v2.0 §4.2 row 2 --> |
| T-16 | FPV_FLAGGED → FPV_CLEAR on investigation not confirmed | FPV determination = FPV_NOT_CONFIRMED | integrity_track_state = FPV_CLEAR. ENFORCEMENT_POSTURE_UPDATED emitted. Hold released. | §3.2 <!-- Source: Governance v2.0 §4.2 row 3 --> |
| T-17 | SUSPENDED → TERMINATED on severity = CRITICAL | FPV_CONFIRMED with severity CRITICAL | integrity_track_state = TERMINATED. ENFORCEMENT_POSTURE_UPDATED emitted with posture_state = TERMINATED. B2 exit, settlement, asset recovery signaled. | INV-ENF-08 <!-- Source: Governance v2.0 §4.2 row 4 --> |
| T-18 | TERMINATED is irreversible | Any event received for TERMINATED CSP | integrity_track_state = TERMINATED (unchanged). LOG_TERMINATED_CSP_SKIP. Return 200. | INV-ENF-08 <!-- Source: Governance v2.0 INV-ENF-08 --> |
| T-19 | SUSPENDED → FPV_CLEAR on appeal success (reinstatement) | FPV appeal successful: FPV_CONFIRMED reversed | integrity_track_state = FPV_CLEAR. ENFORCEMENT_POSTURE_UPDATED emitted. Routing restored, freeze released. | §3.2, EVS v1.0 §7.2 <!-- Source: Governance v2.0 §4.2 row 5 --> |
| T-20 | FPV evidence window timeout (E05 = true) | CSP in FPV_FLAGGED, P162 hours pass without resolution, E05 = true | integrity_track_state = SUSPENDED. ENFORCEMENT_POSTURE_UPDATED emitted. | §2C timer, §3.2 <!-- Source: Governance v2.0 §4.2, §5 E04/E05 --> |
| T-21 | FPV evidence window timeout (E05 = false) | CSP in FPV_FLAGGED, P162 hours pass without resolution, E05 = false | integrity_track_state = FPV_CLEAR (auto-resolve to NOT_CONFIRMED). | §2C timer, §3.2 <!-- Source: Governance v2.0 §4.2, EVS v1.0 §7 --> |

**Precedence Tests:**

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-22 | Integrity supersedes performance: RESTRICTED + SUSPENDED | CSP in RESTRICTED (performance) and SUSPENDED (integrity) | resolved_posture = SUSPENDED. dominant_track = INTEGRITY. ENFORCEMENT_POSTURE_UPDATED carries single posture. | INV-ENF-09, INV-ENF-10 <!-- Source: Governance v2.0 §7 --> |
| T-23 | Integrity supersedes performance: PRE_EXIT + TERMINATED | CSP in PRE_EXIT (performance) and TERMINATED (integrity) | resolved_posture = TERMINATED. dominant_track = INTEGRITY. | INV-ENF-09, INV-ENF-10 <!-- Source: Governance v2.0 §7 --> |

**Health Proof Tests:**

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-24 | Health proof emitted on cycle completion | POST /enforcement/evaluation-cycle-closed processed successfully | ES_HEALTHY_CYCLE_CONFIRMED emitted with cycle_id matching input. | INV-ENF-16 <!-- Source: Governance v2.0 §8.3, INV-ENF-16 --> |
| T-25 | Health warning on missing EVALUATION_CYCLE_CLOSED | P110 (4 hours) pass without EVALUATION_CYCLE_CLOSED | LOG_INV_ENF_16_HEALTH_PROOF_MISSING ops alert fired. | INV-ENF-16 <!-- Source: SPR v1.17 P110 --> |

### 11.2 — Event emission tests

| # | Test description | Input | Expected result | Rule tested |
|---|---|---|---|---|
| E-01 | Duplicate inbound event — same eventId sent twice | POST to any endpoint with same event payload twice | Second call: 200 returned, no state change, no event published, DUPLICATE_EVENT_DISCARDED logged | §7 idempotency |
| E-02 | ENFORCEMENT_POSTURE_UPDATED payload matches ESR schema | Trigger RESTRICTED transition | Event payload in outbox_records contains exactly: csp_id, posture_state, dominant_track, reason_code, posture_changed_at (+ optional prior_posture_state). No extra fields. | §4, ESR v2.20 |
| E-03 | `replayAwareOutbox.schedule()` called inside @Transactional | Trigger any posture change | outbox_records row and state row written in same transaction | §4 emit timing |
| E-04 | CAPABILITY_RESET_TRIGGERED payload matches ESR schema | Trigger CI escalation | Event payload contains: csp_id, trigger_reason, trigger_source_state, is_relapse, evaluation_window, effective_at | §4, ESR v2.20 |
| E-05 | ES_HEALTHY_CYCLE_CONFIRMED payload matches ESR schema | Process EVALUATION_CYCLE_CLOSED | Event payload contains: cycle_id, evaluation_window_start, evaluation_window_end, posture_computations_completed, confirmed_at | §4, ESR v2.20 |
| E-06 | RESET_CLEARED payload matches ESR schema | Process CI_RECOVERY_CONFIRMED | Event payload contains: csp_id, intervention_id, previous_posture, new_posture, cleared_at | §4, ESR v2.20 |
| E-07 | No event emitted on RECOVERY (freeze) | POST /enforcement/qual-state-recovery | No outbox_records row written. Posture held. | INV-ENF-05 |

### 11.3 — Idempotency test

| Field | Value |
|---|---|
| Test | Re-dispatch the same inbound event twice to each endpoint in §5 |
| Assertion | Second dispatch: HTTP 200 returned. State unchanged from first dispatch. No additional event published. DUPLICATE_EVENT_DISCARDED logged. |
| Why | namastack-outbox retries dispatches automatically on restart. Every endpoint will receive duplicate calls in production. |

### 11.4 — Boundary violation tests

| # | Test description | Expected result | Prohibition tested (§2) |
|---|---|---|---|
| B-01 | Attempt direct JDBC / JPA connection to another service's database | Fails at connection — RDS security groups block | §2 — no cross-DB access |
| B-02 | Attempt to make RestClient call directly to another service bypassing HttpRoutingPublisher | ServiceAuthorizationFilter on receiving service returns 403 | §2 — no direct HTTP calls |
| B-03 | Attempt to publish an event not owned by ES (per ESR Event Authority Registry) | Event Authority guard in HttpRoutingPublisher rejects + logs EVENT_AUTHORITY_VIOLATION | §2 — event authority |
| B-04 | Attempt to call `outbox.schedule()` outside a @Transactional method | namastack-outbox throws — outbox_records row not created | §2 — transactional publication |
| B-05 | Attempt to consume COMPLAINT_VOLUME_ANOMALY_FLAG | 404 returned — no endpoint exists. LOG_UNLISTED_EVENT_RECEIVED. | §2, INV-ENF-18 |
| B-06 | Attempt to consume any SRS event directly | 404 returned — no endpoint exists. | §2 — RR-06 SRS firewall |

### 11.5 — Schema invention tests

| # | Test description | Expected result |
|---|---|---|
| S-01 | State store contains no fields beyond those listed in §9.1 | Schema diff = zero unlisted fields |
| S-02 | Service publishes no events beyond ENFORCEMENT_POSTURE_UPDATED, CAPABILITY_RESET_TRIGGERED, ES_HEALTHY_CYCLE_CONFIRMED, RESET_CLEARED | Event registry diff = zero unlisted events |
| S-03 | Service exposes no endpoints beyond those listed in §5 and §6B | API surface diff = zero unlisted endpoints |
| S-04 | State machine contains no states beyond 4 performance + 4 integrity states listed in §3.1 | State enum diff = zero unlisted states |
| S-05 | Service handles no inbound events beyond those 12 listed in §5 and §2C | Endpoint mapping diff = zero unlisted handlers |
| S-06 | Dependency graph contains no dependencies beyond those listed in §2B | Dependency diff = zero unlisted dependencies |
| S-07 | Event authority validation: For every emitted CANONICAL event, verify ES is the authoritative emitter per ESR | Emitter match = 100%. Zero authority violations. |
| S-08 | Replay safety classification enforced: All events are REPLAY-SAFE. No SIDE-EFFECT-SENSITIVE events. | Classification coverage = 100%. |
| S-09 | Internal event isolation: No INTERNAL events exist in this service (all 4 emitted events are CANONICAL) | Internal event leak = zero. |
| S-10 | Parameter access validation: Service reads no SPR parameters beyond P06, P07, P08, P15, P110, P162, P163, P101 | Config access diff = zero unlisted parameters. |

### 11.6 — Authorization tests

| # | Test description | Expected result |
|---|---|---|
| A-01 | Inbound HTTP call from unauthorized service (not in routing registry) | ServiceAuthorizationFilter returns 403. LOG_UNAUTHORIZED_INBOUND. |
| A-02 | Inbound HTTP call with no mTLS identity (App Mesh not established) | ServiceAuthorizationFilter returns 403. |
| A-03 | Inbound HTTP call from quality-svc for POST /enforcement/quality-at-risk | ServiceAuthorizationFilter passes. Handler executes. |
| A-04 | Authorized service sends event type not mapped to endpoint (routing registry misconfiguration) | Handler returns 404. LOG_UNLISTED_EVENT_RECEIVED. |

### 11.7 — Cross-Service Chain Integration Tests

| Chain # | Chain Name | Test Cases | This Service's Role |
|---|---|---|---|
| Chain 5 | Quality → Enforcement → Compensation/D&A | [GAP: Chain test spec not yet available — needs Chain Integration Test Spec v2.0] | Consumes Quality state events. Emits ENFORCEMENT_POSTURE_UPDATED to CS and DAS. Emits ES_HEALTHY_CYCLE_CONFIRMED to CS. |
| Chain 6 | Enforcement → CI → Enforcement | [GAP: Chain test spec not yet available] | Emits CAPABILITY_RESET_TRIGGERED to CIS. Consumes CI_RECOVERY_CONFIRMED and emits RESET_CLEARED. |

**Reference document:** Chain Integration Test Spec v2.0 (not yet available — [GAP: needs chain spec])

---

## §12 — Open Issues

| Issue ID | Section | Description | Blocking? | Temporary assumption (if approved) | Resolution |
|---|---|---|---|---|---|
| OI-ES-01 | §3.2, §1 INV-ENF-15 | **CI_EXIT_RECOMMENDED routing gap.** Governance v2.0 §3.1 and §8.1 state that ES requires CI_EXIT_RECOMMENDED as input for the PRE_EXIT gate. However, RR v1.11 (#72) routes CI_EXIT_RECOMMENDED only to XS (req), not to ES. ESR v2.20 also lists consumers as "Exit OS (primary), projection layer." ES cannot satisfy INV-ENF-15 (CI gate for PRE_EXIT) without receiving this event. **Either:** (a) RR/ESR must be amended to add ES as a consumer of CI_EXIT_RECOMMENDED, or (b) ES must receive CI_EXIT_RECOMMENDED through an alternative mechanism (e.g., XS forwards a signal). | **Yes** | Assume RR will be amended to route CI_EXIT_RECOMMENDED to ES. Spec is written with this assumption. | OPEN |
| OI-ES-02 | §6B | **Read endpoint specification missing.** No explicit §6B spec exists for ES read endpoints. Governance §13 defines what CSP sees vs doesn't see, but exact response fields, endpoint paths, and field types need formal specification. | Non-blocking | Use provisional spec in §6B. Finalize after Data Access OS specification. | OPEN |
| OI-ES-03 | §5 (multiple FPV handlers) | **FPV determination logic not fully specified.** The Governance doc defines EVS criteria at a high level, and EVS v1.0 defines evidence rules, but the exact mapping from inbound signals (TELEMETRY_RELIABILITY_BREACH, LOW_CONVERSION_PATTERN_DETECTED, DECLINE_PATTERN, CUSTODY_PATTERN_UPDATED, DEVICE_WRITE_OFF_CONFIRMED) to specific VIO types and EVS evidence accumulation is not mechanistically specified. The build spec needs explicit rules for: which events map to which VIO types, how evidence is accumulated across events, and when the EVS threshold is considered met. | **Yes** | FPV handlers store signals as evidence but require EVS determination engine implementation details. | OPEN |
| OI-ES-04 | §3.4 | **Parameter values TBD.** P06, P07, P08, P15, P162, P163 all have TBD values. Conservative placeholders are specified per template rule. Calibration required before production. | Non-blocking | Conservative placeholder values used. | OPEN |
| OI-ES-05 | §11.7 | **Chain Integration Test Spec v2.0 not yet available.** Cannot specify exact chain test case IDs for ES involvement. | Non-blocking | Chain test IDs to be added when Chain Spec is produced. | OPEN |
| OI-ES-06 | §5 | **FPV ingress source not defined.** Governance §8.1 lists "Telemetry / Audit" and "Support OS" as FPV inputs, but no specific event exists in ESR/RR for "Support OS verified integrity violation" signal or direct telemetry FPV trigger. How does a field report or customer complaint become an FPV trigger event that reaches ES? | **Yes** | FPV currently triggered only through events already routed to ES. Non-event FPV triggers (field reports, audit findings) need an ingress path definition. | OPEN |
| OI-ES-07 | §3.2 | **Counter reset across RECOVERY boundary.** Governance §4.1 states "Pre-recovery window counts do not carry across a RECOVERY → AT_RISK cycle." This implies counters should reset when transitioning from RECOVERY to a new AT_RISK cycle, but the Counter Reset Rule says only COMPLIANT resets counters. The interaction between RECOVERY ending (via a new AT_RISK signal) and counter state needs clarification. | Non-blocking | Assume RECOVERY exit that is not COMPLIANT resets counters to zero (conservative, per "do not carry" language). | OPEN |
| OI-ES-08 | §1 INV-ENF-02 | **P15 delay mechanism for performance track.** INV-ENF-02 requires performance consequences to be delayed by P15. However, ES signals posture changes and downstream OSes execute consequences. The P15 delay could be: (a) applied by ES before emitting posture update, or (b) applied by downstream consumers after receiving posture update. Governance §6 Consequence Mapping shows "Per P15 (delayed)" for some entries. The mechanism (hold event emission vs tag event for delayed application) needs explicit design. | **Yes** | Assume ES emits the posture change immediately but includes a `p15_applicable = true` field, and downstream CS/DAS applies the delay. This keeps ES as a signaler, not an executor. | OPEN |

**Section status:**
- [ ] All blocking issues resolved (OI-ES-01, OI-ES-03, OI-ES-06, OI-ES-08 are blocking)
- [ ] All temporary assumptions approved by Satyam
- [ ] Section marked CLEAR — approved for build

---

## §13 — Version History

| Version | Date | Changes |
|---|---|---|
| v2.0 | March 2026 | Generated from upstream sources: Governance v2.0, ESR v2.20, RR v1.11, SPR v1.17, Scaffold v2.17, CEF v2.0, CLAUDE.md v2.0, EVS v1.0. Fresh derivation (not based on ES_Build_Spec_v1.1). Template v2.5 structure. namastack-outbox execution model. 4 emitted events, 12 consumed events, 8 states (4+4), 14 invariants, 7 owned parameters + 1 external, 3 timers. 8 open issues identified. |

---

## Sign-Off

| Role | Name | Date |
|---|---|---|
| System Designer (author) | [Pending] | |
| System Designer (cross-review) | [Pending] | |
| Architecture Governor (Satyam) | [Pending] | |

---

## No Invention Declaration (MANDATORY — Hard Gate)

> I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every state, event, transition, guard, and parameter in this spec has direct authority in Enforcement & FPV OS v2.0 (GOVERNANCE LOCKED). If any behaviour was unclear in the OS, I have flagged it as an open item — I have not filled the gap with spec-layer invention.

**Signed:** _______________ (SD) | **Date:** _______________
**Cross-reviewed:** _______________ (Cross-reviewer) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

## OS → Spec Trace Table (MANDATORY)

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| State: ENF_STATE_CLEAR | §3.1 | Governance v2.0 §3.1 | TRACED |
| State: ENF_STATE_PATTERN_WATCH | §3.1 | Governance v2.0 §3.1 | TRACED |
| State: ENF_STATE_RESTRICTED | §3.1 | Governance v2.0 §3.1 | TRACED |
| State: ENF_STATE_PRE_EXIT | §3.1 | Governance v2.0 §3.1 | TRACED |
| State: ENF_STATE_FPV_CLEAR | §3.1 | Governance v2.0 §3.2 | TRACED |
| State: ENF_STATE_FPV_FLAGGED | §3.1 | Governance v2.0 §3.2 | TRACED |
| State: ENF_STATE_SUSPENDED | §3.1 | Governance v2.0 §3.2 | TRACED |
| State: ENF_STATE_TERMINATED | §3.1 | Governance v2.0 §3.2 | TRACED |
| Transition: CLEAR→PATTERN_WATCH | §3.2 | Governance v2.0 §4.1 row 1 | TRACED |
| Transition: PATTERN_WATCH→RESTRICTED | §3.2 | Governance v2.0 §4.1 row 2 | TRACED |
| Transition: PATTERN_WATCH→CLEAR | §3.2 | Governance v2.0 §4.1 row 3 | TRACED |
| Transition: RESTRICTED→PRE_EXIT | §3.2 | Governance v2.0 §4.1 row 4 | TRACED |
| Transition: RESTRICTED→CLEAR | §3.2 | Governance v2.0 §4.1 row 5 | TRACED |
| Transition: PRE_EXIT→CLEAR | §3.2 | Governance v2.0 §4.1 row 6 | TRACED |
| Transition: ANY→HOLD (RECOVERY) | §3.2 | Governance v2.0 §4.1 row 7 | TRACED |
| Transition: FPV_CLEAR→FPV_FLAGGED | §3.2 | Governance v2.0 §4.2 row 1 | TRACED |
| Transition: FPV_FLAGGED→SUSPENDED | §3.2 | Governance v2.0 §4.2 row 2 | TRACED |
| Transition: FPV_FLAGGED→FPV_CLEAR | §3.2 | Governance v2.0 §4.2 row 3 | TRACED |
| Transition: SUSPENDED→TERMINATED | §3.2 | Governance v2.0 §4.2 row 4 | TRACED |
| Transition: SUSPENDED→FPV_CLEAR | §3.2 | Governance v2.0 §4.2 row 5 | TRACED |
| Event: ENFORCEMENT_POSTURE_UPDATED | §4 | Governance v2.0 §6, ESR v2.20 #33 | TRACED |
| Event: CAPABILITY_RESET_TRIGGERED | §4 | Governance v2.0 §4.1 CI Trigger Rule, ESR v2.20 #34 | TRACED |
| Event: ES_HEALTHY_CYCLE_CONFIRMED | §4 | Governance v2.0 §8.3/INV-ENF-16, ESR v2.20 #35 | TRACED |
| Event: RESET_CLEARED | §4 | Governance v2.0 §4.3, ESR v2.20 #36 | TRACED |
| Invariant: INV-ENF-01 | §1 | Governance v2.0 §9 | TRACED |
| Invariant: INV-ENF-02 | §1 | Governance v2.0 §9 | TRACED |
| Invariant: INV-ENF-03 | §1 | Governance v2.0 §9 | TRACED |
| Invariant: INV-ENF-04 | §1 | Governance v2.0 §9 | TRACED |
| Invariant: INV-ENF-05 | §1 | Governance v2.0 §9 | TRACED |
| Invariant: INV-ENF-06 | §1 | Governance v2.0 §9 | TRACED |
| Invariant: INV-ENF-07 | §1 | Governance v2.0 §9 | TRACED |
| Invariant: INV-ENF-08 | §1 | Governance v2.0 §9 | TRACED |
| Invariant: INV-ENF-09 | §1 | Governance v2.0 §9 | TRACED |
| Invariant: INV-ENF-10 | §1 | Governance v2.0 §9 | TRACED |
| Invariant: INV-ENF-15 | §1 | Governance v2.0 §9 | TRACED |
| Invariant: INV-ENF-16 | §1 | Governance v2.0 §9 | TRACED |
| Invariant: INV-ENF-17 | §1 | Governance v2.0 §9 | TRACED |
| Invariant: INV-ENF-18 | §1 | Governance v2.0 §9 | TRACED |
| Param: E01 (fixed = 1) | §3.4 | Governance v2.0 §5 | TRACED |
| Param: E02 = P06 | §3.4 | Governance v2.0 §5, SPR v1.17 P06 | TRACED |
| Param: E03 = P07 | §3.4 | Governance v2.0 §5, SPR v1.17 P07 | TRACED |
| Param: E04 = P08 | §3.4 | Governance v2.0 §5, SPR v1.17 P08 | TRACED |
| Param: E05 | §3.4 | Governance v2.0 §5 | GAP — OI-ES-04 (value TBD, but traced to Governance) |
| Param: E06 (HOLD, structural) | §3.4 | Governance v2.0 §5 | TRACED |
| Param: E07 (AUTO_CLEAR, structural) | §3.4 | Governance v2.0 §5 | TRACED |
| Param: P15 | §3.4 | Governance v2.0 §5, SPR v1.17 P15 | TRACED |
| Param: P110 | §3.4 | SPR v1.17 P110 | TRACED |
| Param: P162 | §3.4 | Governance v2.0 §5, SPR v1.17 P162 | TRACED |
| Param: P163 | §3.4 | Governance v2.0 §5, SPR v1.17 P163 | TRACED |
| Param: P101 (external) | §3.4 | SPR v1.17 P101, Governance v2.0 §4.1 CI Trigger Rule | TRACED |
| CI_EXIT_RECOMMENDED input | §3.2, §1 INV-ENF-15 | Governance v2.0 §3.1, §8.1 | GAP — OI-ES-01 (not routed to ES in RR v1.11) |
| FPV evidence accumulation logic | §5 (FPV handlers) | EVS v1.0, Governance v2.0 §3.2 | GAP — OI-ES-03 (mechanistic rules not fully specified) |
| FPV ingress path (field reports) | §5 | Governance v2.0 §8.1 row "Support OS" | GAP — OI-ES-06 (no event defined) |
| P15 delay mechanism | §1 INV-ENF-02 | Governance v2.0 §9 INV-ENF-02, §6 "Per P15" | GAP — OI-ES-08 (mechanism not specified) |

---

**Gate conditions — all must be true before sign-off is valid:**
- [ ] §12 is CLEAR — no blocking open issues remain (**FAILS: OI-ES-01, OI-ES-03, OI-ES-06, OI-ES-08 are blocking**)
- [ ] No placeholder text remains anywhere in the document
- [ ] No bracketed fill markers `[ ]` remain in any section
- [ ] Every §8 failure row has a structured log code specified
- [x] Every §1 invariant has an enforcement mechanism and violation pattern specified
- [x] §2C Approved Inputs is complete — no unlisted input types
- [x] §2C Timer Detail is complete for every timer listed
- [x] §3.4 Parameter Bindings lists every SPR parameter this service reads
- [x] Every §4 event has Classification (CANONICAL/INTERNAL) and Replay safety (REPLAY-SAFE/SIDE-EFFECT-SENSITIVE) specified
- [x] Every §5 consumed event has State derivation and Semantic validation specified
- [x] Every §5 endpoint has an authorization check specified
- [x] Every §5 endpoint has an idempotency check specified
- [x] §9.4 Flyway migrations listed with exact file names
- [ ] §11.7 Chain test coverage declared (**PARTIAL: chain spec not yet available**)
- [ ] No Invention Declaration signed + OS→Spec trace table complete (**FAILS: 4 GAP rows**)

**Spec status on sign-off:** NOT APPROVED — 4 blocking open issues must be resolved first.

---

*ES Build Spec v2.0 DRAFT | Generated March 2026 | Template v2.5*
