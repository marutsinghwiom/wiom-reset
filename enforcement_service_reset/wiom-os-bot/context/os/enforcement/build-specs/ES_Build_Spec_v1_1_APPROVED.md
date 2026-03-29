# Service Build Spec — Enforcement Service (ES)
**Version:** v1.1
**Status:** APPROVED
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | Enforcement Service (ES) |
| OS document + version | Enforcement & FPV OS v1.6 (LOCKED) |
| Backend Architecture version | Backend Architecture v2.0 |
| Scaffold version | Scaffold v2.16 (LOCKED) |
| ESR version | ESR v2.19 (LOCKED) |
| SPR version | SPR v1.17 (LOCKED) |
| EVS version | EVS v1.0 (LOCKED) |
| Routing Registry version | Routing Registry v1.10 (LOCKED) |
| Wave | Wave 1 |
| Kubernetes name | `enforcement-svc` |
| System designer | SD1 (Claude) + Mukul (cross-review) |
| Open issue IDs referenced | OI-ES-01 (OPEN), OI-ES-03 (RESOLVED in v1.1) |
| Approved by (architecture gate) | Satyam — pending |

> **BUILD SEQUENCING:** ES consumes events from QS (quality-svc), DAS (allocation-svc), CIS (intervention-svc), and ACS (custody-svc). All upstream ESR contracts are locked. ES can start immediately. ES is Tier 3 (consumes DAS events). Review priority follows DAS/CCS completion.

> **AGENT RULE:** This spec is the sole input to code generation for this service. The agent must not read OS documents, ESR, or architecture documents directly. If this spec is incomplete, the agent must stop and flag — not invent behavior to fill the gap.

---

## §0 — Single Responsibility Statement

**This service is responsible for:**

Determining and maintaining the enforcement posture for each CSP in the Wiom platform. ES operates two parallel, independent state machines: a **performance track** (CLEAR -> PATTERN_WATCH -> RESTRICTED -> PRE_EXIT) driven by Quality OS composite states over consecutive evaluation windows, and an **integrity track** (FPV_CLEAR -> FPV_FLAGGED -> FPV_SUSPENDED -> FPV_TERMINATED) driven by integrity violation events evaluated against EVS v1.0. ES resolves these two tracks into a single authoritative outward posture (ACTIVE / RESTRICTED / SUSPENDED / TERMINATED) using a precedence rule where integrity consequences supersede performance consequences. ES emits four canonical events: ENFORCEMENT_POSTURE_UPDATED (the sole outward posture signal consumed by CS and DAS), CAPABILITY_RESET_TRIGGERED (to CIS for intervention lifecycle), RESET_CLEARED (on CI recovery completion), and ES_HEALTHY_CYCLE_CONFIRMED (per-cycle health proof consumed by CS). ES also stores integrity evidence patterns from inbound signals and evaluates them against EVS v1.0 threshold rules for FPV determination. All ENFORCE_TRIGGER_* events are INTERNAL to ES and must never be dispatched externally.

**This service is NOT responsible for:**

- Measuring or computing quality metrics (QS owns quality state truth)
- Calculating compensation, bonuses, or payouts (CS)
- Executing routing changes, allocation decisions, or demand management (DAS)
- Executing exit flows, settlement, or asset recovery (XS, ACS)
- Governing capability intervention lifecycles (CIS owns CI state machine)
- Detecting performance degradation independently — ES reacts only to Quality OS states (INV-ENF-01)
- Executing any consequence — ES emits posture signals; downstream OSes execute consequences (INV-ENF-03)
- Defining the FPV violation taxonomy (Partner System Fundamentals v1.3 owns VIO-01 through VIO-09)
- Implementing EVS as a standalone proof engine — ES applies EVS rules deterministically but EVS is the governing standard
- Managing visibility or messaging to CSPs (Visibility OS, Message Block system)
- Managing customer access or entitlements (CAES)
- Computing SLA, determining routing math, calculating bonuses, executing exit, recovering assets, producing training content, providing warning stages, implementing probation, negotiating enforcement outcomes, comparing CSPs, or calculating financial recovery amounts (OS §12 Non-Goals)

> **AGENT RULE:** The paragraph above is the bounding box for this service. The agent must not implement behavior outside this description. If a scenario requires behavior outside this description, flag it — do not expand scope.

---

## §1 — Invariant Checklist

> **AGENT RULE:** Every invariant below must be implemented as a named guard function. Invariants are not comments. Each one is a runtime check. Violation handling is not uniform — follow the exact pattern specified per invariant row.

| Invariant ID | Rule (exact from OS doc) | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| INV-ENF-01 | Enforcement never independently detects performance degradation. Only reacts to Quality OS states. | `guardNoIndependentDetection()` | Structural — performance track transitions only fire on QS event handlers. No telemetry input for performance track. No scheduled jobs that evaluate performance independently. | (A) reject locally — flag as SPEC_NOT_TRACEABLE if any code path evaluates performance without a QS event trigger. |
| INV-ENF-02 | Performance consequences delayed by Quality P15. FPV bypasses P15. | `guardVisibilityDelay()` | Downstream consumers compute delay from postureChangedAt + P15. ES emits postureChangedAt and dominantTrack; downstream consumers (CS, DAS) apply P15 delay for PERFORMANCE-track changes and immediate processing for INTEGRITY-track changes. ES does not carry or enforce delay — it provides the inputs for downstream computation. | (A) reject locally — if performance posture update emitted without postureChangedAt, throw `MissingPostureTimestampException` (error code: ERR_ENF_MISSING_TIMESTAMP). |
| INV-ENF-03 | Enforcement never executes routing, bonus, or exit actions. Only emits triggers. | `guardNoDirectExecution()` | Structural — no write access to routing, compensation, or exit state. No HTTP calls to downstream services. All consequences flow through ENFORCEMENT_POSTURE_UPDATED. | Structural — code review gate (§11.5 S-01 through S-06). |
| INV-ENF-04 | Performance and integrity tracks never merge. Independent state machines. | `guardTrackSeparation()` | Separate database columns for performance_state and integrity_state. No transition method crosses tracks. Resolved posture is a derived field computed at emission time. | (A) reject locally — if any transition attempts to write both track states in one operation, throw `TrackMergeViolationException` (error code: ERR_ENF_TRACK_MERGE). |
| INV-ENF-05 | On RECOVERY: freezes. No escalation. Existing consequences remain. | `guardRecoveryFreeze()` | Called before any performance escalation transition. If recovery_hold = true, reject escalation. Counter freeze: consecutive_non_compliant_windows is not incremented during RECOVERY. | (A) reject locally — return 200 (no-op, event acknowledged) + LOG_RECOVERY_HOLD_ACTIVE. |
| INV-ENF-06 | On COMPLIANT: auto-clears to CLEAR. No probation. | `guardAutoClear()` | QUAL_STATE_COMPLIANT handler always transitions performance_state to CLEAR. Counter resets to zero. No probation period, no minimum-clear-window. | (A) reject locally if auto-clear logic is bypassed — throw `AutoClearBypassException` (error code: ERR_ENF_AUTO_CLEAR_BYPASS). |
| INV-ENF-07 | Counts Quality evaluation windows, not independent time. | `guardWindowCounter()` | consecutive_non_compliant_windows increments only inside QUAL_STATE_NON_COMPLIANT handler and EVALUATION_CYCLE_CLOSED handler. No @Scheduled timer increments the counter. | (A) reject locally — if counter increment occurs outside QS event handler, throw `IndependentTimeViolationException` (error code: ERR_ENF_INDEPENDENT_TIME). |
| INV-ENF-08 | FPV TERMINATED is irreversible. | `guardTerminalIntegrity()` | Called before every integrity_state write. If current integrity_state = FPV_TERMINATED, reject all transitions. | (A) reject locally — return 200 (idempotent no-op for terminal CSP) + LOG_TERMINAL_INTEGRITY_VIOLATION. |
| INV-ENF-09 | Integrity consequences supersede performance consequences. No redundant stacking. | `guardPrecedenceResolution()` | Called at posture emission time. If integrity_state is FPV_SUSPENDED or FPV_TERMINATED, outward posture_state = SUSPENDED or TERMINATED regardless of performance_state. dominant_track = INTEGRITY. | (A) reject locally — if competing postures emitted, throw `PrecedenceViolationException` (error code: ERR_ENF_PRECEDENCE). |
| INV-ENF-10 | ENFORCEMENT_POSTURE_UPDATED carries single posture_state after precedence resolution. ES never emits competing states. | `guardSinglePosture()` | One ENFORCEMENT_POSTURE_UPDATED event per posture change per CSP. Dual-track structure not exported. dominant_track provides traceability only. | (A) reject locally — if multiple posture events emitted for same cspId in same transaction, throw `DuplicatePostureEmissionException` (error code: ERR_ENF_DUPLICATE_POSTURE). |
| INV-ENF-15 | CI Exhaustion Required for Exit. PRE_EXIT requires CI_EXIT_RECOMMENDED. No CSP enters exit path without CI having attempted rehabilitation. P101 <= P06 is an architectural invariant. | `guardCiExhaustionGate()` | Called before RESTRICTED -> PRE_EXIT transition. Checks ci_exit_recommended = true for this csp_id. If false, transition is blocked (stays RESTRICTED). No bypass. | (A) reject locally — return 200 (no-op, stays RESTRICTED) + LOG_CI_GATE_BLOCKED. |
| INV-ENF-16 | Health Self-Proof. ES must emit ES_HEALTHY_CYCLE_CONFIRMED each cycle. Absence signals stale posture to downstream. | `guardHealthEmission()` | After processing EVALUATION_CYCLE_CLOSED, ES emits ES_HEALTHY_CYCLE_CONFIRMED. If emission fails, log LOG_HEALTH_EMISSION_FAILED + ops alert. | (B) publish ops alert + LOG_HEALTH_EMISSION_FAILED. Downstream CS flags POSTURE_UNVERIFIED. |
| INV-ENF-17 | FPV Is EVS-Governed. No FPV determination may occur outside EVS v1.0 rules. No discretionary FPV. If EVS doesn't cover the case, FPV cannot be issued — EVS must be amended first. | `guardEvsCompliance()` | Every FPV_FLAGGED -> FPV_SUSPENDED transition must carry a determination_id referencing an EVS audit package. Every FPV trigger must map to a VIO type (VIO-01 through VIO-09). | (A) reject locally — if FPV transition lacks EVS reference, throw `EvsComplianceViolationException` (error code: ERR_ENF_EVS_MISSING). |
| INV-ENF-18 | No Enforcement From Visibility-Only Signals. Enforcement must not consume signals marked visibility-only. COMPLAINT_VOLUME_ANOMALY_FLAG is the first such signal. | `guardVisibilityOnlyFirewall()` | Structural — no HTTP endpoint registered for COMPLAINT_VOLUME_ANOMALY_FLAG. No event handler exists. Routing Registry v1.10 does not route it to enforcement-svc (event #30 routes to projection layer only, required: false). | Structural — §11.4 B-05 boundary test. |

---

## §2 — Boundary Prohibitions

> **AGENT RULE:** Every item below is a hard constraint. If generating code that would violate any prohibition, stop and flag. Do not find a workaround.

| This service must NEVER: | Architectural reason |
|---|---|
| Read directly from another service's database | RDS security group isolation. Each service owns dedicated PostgreSQL. |
| Make direct RestClient / HTTP calls bypassing HttpRoutingPublisher | All cross-service dispatch via HttpRoutingPublisher for routing registry + Permit.io enforcement. |
| Emit an event it does not own per ESR Event Authority Registry | Event authority is fixed per ESR v2.19. ES owns exactly: ENFORCEMENT_POSTURE_UPDATED, CAPABILITY_RESET_TRIGGERED, RESET_CLEARED, ES_HEALTHY_CYCLE_CONFIRMED. |
| Call publishEvent() outside of a @Transactional method | Spring Modulith atomicity guarantee — state write + event_publication row commit or roll back together. |
| Write to another service's state store | Domain ownership is absolute. Each service's database is exclusively accessible to that service. |
| Dispatch ENFORCE_TRIGGER_* events via HttpRoutingPublisher | ENFORCE_TRIGGER_* events are INTERNAL. They exist for in-process state machine decoupling and audit only. They must never appear in routing registry or cross service boundaries. |
| Consume COMPLAINT_VOLUME_ANOMALY_FLAG | Visibility-only signal per INV-ENF-18, INV-QU-19. No endpoint, no handler, no routing entry. Routing Registry v1.10 event #30 routes this to projection layer only. |
| Consume any SRS event directly | RR-06 firewall per Routing Registry v1.10. Only valid path from SRS to ES is SRS -> QS -> ES. No routing entry may route an SRS event to enforcement-svc. |
| Execute routing changes, bonus modifications, or exit actions | INV-ENF-03. ES emits posture signals. Downstream OSes execute consequences. |
| Independently detect performance degradation | INV-ENF-01. Performance track reacts only to Quality OS states. No telemetry reads for performance. |
| Emit SYSTEM_DEACTIVATION | WA-03 per Scaffold v2.16 S05. ES acts on connection state indirectly via XS (B2 path). ES never emits SYSTEM_DEACTIVATION directly. |

---

## §2B — Dependency Declaration

**This service is allowed to depend on:**

| Dependency | Type | Purpose |
|---|---|---|
| Spring ApplicationEventPublisher | Infrastructure | Publish domain events within @Transactional. Spring Modulith intercepts and persists to event_publication in same transaction. |
| HttpRoutingPublisher (shared library) | Infrastructure | Cross-service event dispatch after commit. Reads routing rules from Redis registry. Checks Permit.io authorization. Business code does not call this directly — triggered by Spring Modulith after commit. |
| ServiceAuthorizationFilter (shared library) | Infrastructure | Inbound request authorization via Permit.io PDP. Every incoming HTTP request verified before controller handles it. |
| Own PostgreSQL instance | Infrastructure | State store (`enforcement_postures` table), `enforcement_tracks` table, `event_publication` table, `event_publication_archive` table, `processed_events` table, `enforcement_audit` table. |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. This service does not write to Redis. |
| AWS Glue Schema Registry | Infrastructure | Payload validation at dispatch. HttpRoutingPublisher validates event payloads at runtime before dispatch. Automatic — business code does not call Glue directly. |
| Permit.io PDP (local sidecar) | Infrastructure | Authorization checks. Sub-millisecond against local PDP. No external network call on hot path. |
| Spring @Scheduled | Infrastructure | Timer-based checks: FPV investigation window timeout (P08/E04), FPV evidence window timeout (P162), FPV appeal window timeout (P163), evaluation cycle closure timeout (P110). |
| Clock (java.time.Clock) | Infrastructure | Injected for testability. All timestamp generation and duration calculations use Clock, not System.currentTimeMillis(). |

**Kubernetes service name:** `enforcement-svc`

**This service must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Other service PostgreSQL instances | RDS security group prohibition — network-level isolation. |
| RestClient / WebClient directly | Must go via HttpRoutingPublisher for routing registry + Permit.io enforcement. |
| Kafka / EventBridge / any message bus | Architecture eliminated message bus. Spring Modulith outbox + HTTP replaces it. |
| Quality OS, D&A, CIS, or any upstream service's database | ES consumes events only. No reverse reads. |
| Any SRS service endpoint | RR-06 firewall. SRS -> QS -> ES is the only valid path. |

> **AGENT RULE:** If the generated code introduces a dependency not in the allowed list above, stop and flag. Do not resolve missing data by reaching outside the allowed dependency boundary.

---

## §2C — Approved Inputs

> **AGENT RULE:** This service may ONLY be triggered by inputs listed below. No background jobs, no polling loops, no timers, no internal schedulers unless explicitly listed. If a scenario seems to require an unlisted input type, flag it.

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP event dispatch (internal) | EVALUATION_CYCLE_CLOSED | QS -> POST /enforcement/evaluation-cycle-closed | ServiceAuthorizationFilter: caller = quality-svc. Primary evaluation cadence driver. |
| HTTP event dispatch (internal) | QUAL_STATE_AT_RISK | QS -> POST /enforcement/quality-at-risk | ServiceAuthorizationFilter: caller = quality-svc. Triggers PATTERN_WATCH entry. |
| HTTP event dispatch (internal) | QUAL_STATE_NON_COMPLIANT | QS -> POST /enforcement/quality-non-compliant | ServiceAuthorizationFilter: caller = quality-svc. Drives escalation counters. |
| HTTP event dispatch (internal) | QUAL_STATE_COMPLIANT | QS -> POST /enforcement/quality-compliant | ServiceAuthorizationFilter: caller = quality-svc. Triggers auto-clear. |
| HTTP event dispatch (internal) | QUAL_STATE_RECOVERY | QS -> POST /enforcement/qual-state-recovery | ServiceAuthorizationFilter: caller = quality-svc. Activates recovery hold. |
| HTTP event dispatch (internal) | CI_RECOVERY_CONFIRMED | CIS -> POST /enforcement/ci-recovery-confirmed | ServiceAuthorizationFilter: caller = intervention-svc. Triggers RESET_CLEARED emission. |
| HTTP event dispatch (internal) | CI_EXIT_RECOMMENDED | CIS -> POST /enforcement/ci-exit-recommended | ServiceAuthorizationFilter: caller = intervention-svc. Advisory flag for PRE_EXIT eligibility gate (INV-ENF-15). Sets ciExitRecommended = true. Does not change posture. |
| HTTP event dispatch (internal) | TELEMETRY_RELIABILITY_BREACH | QS -> POST /enforcement/telemetry-reliability-breach | ServiceAuthorizationFilter: caller = quality-svc. Integrity pattern input (VIO-04, VIO-08 evidence). |
| HTTP event dispatch (internal) | LOW_CONVERSION_PATTERN_DETECTED | DAS -> POST /enforcement/low-conversion-pattern-detected | ServiceAuthorizationFilter: caller = allocation-svc. Pattern input per BDN-DA-01 (VIO-03 evidence). |
| HTTP event dispatch (internal) | DECLINE_PATTERN | DAS -> POST /enforcement/decline-pattern | ServiceAuthorizationFilter: caller = allocation-svc. Pattern input (VIO-03 evidence). |
| HTTP event dispatch (internal) | DEVICE_WRITE_OFF_CONFIRMED | ACS -> POST /enforcement/device-write-off-confirmed | ServiceAuthorizationFilter: caller = custody-svc. Integrity pattern signal (VIO-04 evidence). |
| Timer | fpv_investigation_timeout_check | Internal scheduler | Checks FPV_FLAGGED CSPs whose investigation window (P08/E04) has expired. |
| Timer | fpv_evidence_window_check | Internal scheduler | Checks FPV_FLAGGED CSPs whose evidence collection window (P162) has expired. |
| Timer | fpv_appeal_window_check | Internal scheduler | Checks FPV appeal submissions whose appeal window (P163) has expired. |
| Timer | evaluation_cycle_closure_timeout_check | Internal scheduler | Checks if EVALUATION_CYCLE_CLOSED is overdue by P110. Ops alert only — no state change. |
| HTTP read (Ops) | POSTURE_READ | Ops Admin via API Gateway -> GET /enforcement/csp/{csp_id}/posture | Ops-only. Read-only. Returns current enforcement posture. No state mutation. |
| HTTP read (Ops) | HISTORY_READ | Ops Admin via API Gateway -> GET /enforcement/csp/{csp_id}/history | Ops-only. Read-only. Returns paginated enforcement history. No state mutation. |
| Spring Modulith retry | Re-dispatches incomplete events | Modulith automatic | Not a new input type. Modulith re-delivers existing events on restart. Handlers must be idempotent via processed_events. |

**Self-consumed events (internal):** The following ENFORCE_TRIGGER_* events are emitted by ES and consumed by ES itself via @EventListener. They are not dispatched externally. They exist to separate the timer/scheduler concern from the state machine concern and provide internal audit.

| Self-consumed event | Purpose |
|---|---|
| ENFORCE_TRIGGER_RESTRICTION | Internal record of PATTERN_WATCH -> RESTRICTED transition |
| ENFORCE_TRIGGER_RESTRICTION_LIFTED | Internal record of restriction clearance (RESTRICTED/PRE_EXIT -> CLEAR) |
| ENFORCE_TRIGGER_PRE_EXIT | Internal record of RESTRICTED -> PRE_EXIT transition |
| ENFORCE_TRIGGER_PRE_EXIT_RESOLVED_VIABLE | Internal record of PRE_EXIT -> CLEAR |
| ENFORCE_TRIGGER_FPV | Internal record of FPV_CLEAR -> FPV_FLAGGED |
| ENFORCE_TRIGGER_SUSPENSION | Internal record of FPV_FLAGGED -> FPV_SUSPENDED |
| ENFORCE_TRIGGER_FPV_CLEARED | Internal record of investigation cleared |
| ENFORCE_TRIGGER_REINSTATEMENT | Internal record of SUSPENDED -> FPV_CLEAR |
| ENFORCE_TRIGGER_TERMINATION | Internal record of SUSPENDED -> FPV_TERMINATED |

> **INTERNAL event routing prohibition:** None of the ENFORCE_TRIGGER_* events listed above may appear in HttpRoutingPublisher dispatch configuration, routing registry entries, or any cross-service communication. They are strictly in-process. ENFORCEMENT_POSTURE_UPDATED is the sole canonical outbound event that carries posture information to downstream services.

> **ARCHITECTURE NOTE (CI_EXIT_RECOMMENDED):** CI_EXIT_RECOMMENDED is emitted by CIS (intervention-svc) when CI exhaustion criteria are met. It flows CIS → ES as an advisory eligibility signal. ES does not change posture on receipt — it only sets the ciExitRecommended flag, which is a guard input for the RESTRICTED → PRE_EXIT transition (PT-4). This is a consumed event, not a command. ES does not emit ENFORCEMENT_POSTURE_UPDATED in response to CI_EXIT_RECOMMENDED alone.

> **SCAFFOLD-OVER-OS RULE:** Where this build spec and the source OS document conflict, this build spec governs for code generation. The OS document is the upstream authority for business intent, but this spec is the sole machine-readable contract. If a discrepancy is found, the agent must flag it (do not silently resolve) and follow this spec pending amendment. Per Scaffold v2.16 S07: build specs are the code-generation contract; OS documents are the design-intent authority.

> **ASSET RECOVERY OS → ACS MAPPING:** The OS document references "Asset Recovery OS" as the governing OS for device custody and recovery. In the service architecture, "Asset Recovery OS" maps to ACS (custody-svc / Asset Custody Service). All references to "Asset Recovery OS" in upstream OS documents correspond to ACS events and ACS service endpoints in this build spec. DEVICE_WRITE_OFF_CONFIRMED is published by ACS (custody-svc).

**Timer / Scheduler Detail:**

> **AGENT RULE:** Timer handlers must be idempotent and safe against both duplicate firing and late firing. Guard conditions must check current entity state before emitting events — if the entity has already transitioned out of the timer-relevant state, the timer is a no-op (log TIMER_STALE_SKIP, no event emitted).

| Timer name | Trigger condition | Interval | Event emitted | Idempotency key | Guard (skip if) |
|---|---|---|---|---|---|
| fpv_investigation_timeout_check | CSP in FPV_FLAGGED state AND investigation age (now - fpv_flagged_at) > P08 days AND E05 = true | Every 30 min, scan eligible entities | Triggers FPV_FLAGGED -> FPV_SUSPENDED transition (auto-escalation via timer) | csp_id + FPV_INVESTIGATION_TIMEOUT + date(P08_deadline) | Skip if integrity_state != FPV_FLAGGED (already resolved or escalated). Log TIMER_STALE_SKIP. |
| fpv_evidence_window_check | CSP in FPV_FLAGGED state AND evidence collection age (now - fpv_flagged_at) > P162 hours AND evidence not sufficient per EVS | Every 30 min, scan eligible entities | EVS auto-resolves to FPV_NOT_CONFIRMED -> triggers FPV_FLAGGED -> FPV_CLEAR transition | csp_id + FPV_EVIDENCE_TIMEOUT + date(P162_deadline) | Skip if integrity_state != FPV_FLAGGED or if evidence already meets EVS threshold. Log TIMER_STALE_SKIP. |
| fpv_appeal_window_check | FPV determination with fpv_appeal_status = PENDING AND appeal age (now - fpv_appeal_submitted_at) > P163 hours | Every 30 min, scan eligible entities | Appeal auto-expires. fpv_appeal_status set to UPHELD (original determination stands). No state transition. | csp_id + FPV_APPEAL_TIMEOUT + determination_id | Skip if fpv_appeal_status != PENDING (appeal already resolved or no pending appeal). Log TIMER_STALE_SKIP. |
| evaluation_cycle_closure_timeout_check | Expected EVALUATION_CYCLE_CLOSED not received within P110 hours of expected cycle time | Every 30 min | No event emitted — ops alert only (LOG_EVALUATION_CYCLE_OVERDUE). No state change. | cycle_ref + EVAL_CLOSURE_TIMEOUT + date | Skip if EVALUATION_CYCLE_CLOSED already received for this expected cycle. Log TIMER_STALE_SKIP. |

---

## §2D — Structural Patterns

> **AGENT RULE:** The following 7 structural patterns are mandatory for all build spec implementations. They ensure deterministic cross-referencing between OS documents, ESR, and this build spec. Violation of any pattern is a build gate failure.

### Pattern 1: OS Reference Column on All Transitions

Every transition row in §3.2 (PT-1 through PT-7, IT-1 through IT-5) carries an implicit OS reference. The mapping is:

| Transition ID | OS Reference |
|---|---|
| PT-1 | Enforcement & FPV OS v1.6 §6.1 (AT_RISK → PATTERN_WATCH, E01=1) |
| PT-2 | Enforcement & FPV OS v1.6 §6.1 (NON_COMPLIANT escalation, E02 threshold) |
| PT-3 | Enforcement & FPV OS v1.6 §6.1 (COMPLIANT auto-clear, E07) |
| PT-4 | Enforcement & FPV OS v1.6 §6.1 (RESTRICTED → PRE_EXIT, E03 + CI gate) |
| PT-5 | Enforcement & FPV OS v1.6 §6.1 (RESTRICTED auto-clear, E07) |
| PT-6 | Enforcement & FPV OS v1.6 §6.1 (PRE_EXIT auto-clear, E07) |
| PT-7 | Enforcement & FPV OS v1.6 §6.1 (RECOVERY hold, E06) |
| IT-1 | Enforcement & FPV OS v1.6 §4.1 + EVS v1.0 §6 (FPV flag threshold) |
| IT-2 | Enforcement & FPV OS v1.6 §4.1 + EVS v1.0 §6 (FPV confirmation / P08 auto-escalation) |
| IT-3 | Enforcement & FPV OS v1.6 §4.1 + EVS v1.0 §8 (P162 evidence window expiry) |
| IT-4 | Enforcement & FPV OS v1.6 §4.1 + EVS v1.0 §4 (CRITICAL severity termination) |
| IT-5 | Enforcement & FPV OS v1.6 §4.1 + EVS v1.0 §7.2 (appeal reversal) |

### Pattern 2: Emitted-Event Parity Table

Every event ES emits must have a 1:1 mapping to an ESR-registered event. No orphan emissions.

| ES Emitted Event | ESR Registration | Routing Registry Entry | Payload Schema Parity | Emitter Authority Parity | Consumer/Routing Parity |
|---|---|---|---|---|---|
| ENFORCEMENT_POSTURE_UPDATED | ESR v2.19 (registered) | RR v1.10 event #33 | CONFIRMED | CONFIRMED | ⚠ PENDING ESR AMENDMENT — ESR lists projection only; Scaffold/RR require CS (req) + DAS (req) |
| CAPABILITY_RESET_TRIGGERED | ESR v2.19 (registered) | RR v1.10 event #34 | CONFIRMED | CONFIRMED | CONFIRMED |
| RESET_CLEARED | ESR v2.19 (registered) | RR v1.10 event #36 | CONFIRMED | CONFIRMED | CONFIRMED |
| ES_HEALTHY_CYCLE_CONFIRMED | ESR v2.19 (registered) | RR v1.10 event #35 | CONFIRMED | CONFIRMED | CONFIRMED |

### Pattern 3: ESR Parity Attestation

> **ATTESTATION:** All 4 CANONICAL events emitted by ES are registered in ESR v2.19. **Payload schema parity:** CONFIRMED for all 4 events — field names, types, enums match ESR. **Emitter authority parity:** CONFIRMED — ES is the sole authoritative emitter for all 4. **Consumer/routing parity:** CONFIRMED for 3 of 4 events. ENFORCEMENT_POSTURE_UPDATED has a PENDING ESR AMENDMENT — ESR consumer list is stale (projection only), Scaffold/RR require CS (req) and DAS (req). CI_EXIT_RECOMMENDED consumption by ES also PENDING ESR AMENDMENT. Parity verified as of spec v1.1.

### Pattern 4: Serialization Convention

All event payloads follow platform serialization convention:
- Field names: camelCase in Java records, snake_case in JSON wire format (Jackson default with `@JsonNaming(SnakeCaseStrategy.class)` or global ObjectMapper config).
- Enums: serialized as UPPER_SNAKE_CASE strings.
- Timestamps: ISO-8601 UTC (Instant serialized as string).
- UUIDs: serialized as hyphenated lowercase strings (e.g., "550e8400-e29b-41d4-a716-446655440000").
- Null fields: omitted from JSON payload (Jackson `NON_NULL` inclusion).

### Pattern 5: PENDING AMENDMENT STOP RULE

When this spec contains a PENDING AMENDMENT annotation (e.g., PENDING ESR AMENDMENT, PENDING SCAFFOLD AMENDMENT), the agent must:
1. Implement the handler/feature structurally (code exists, compiles, tests pass).
2. NOT assume the feature is reachable in production until the amendment is confirmed.
3. Add a feature flag or routing guard that defaults to DISABLED for pending amendments.
4. Log PENDING_AMENDMENT_FEATURE_INACTIVE on startup for each pending amendment.

Current pending amendments in this spec:
- CI_EXIT_RECOMMENDED consumed event (PENDING ESR/SCAFFOLD AMENDMENT) — handler exists, routing not yet active.
- ENFORCEMENT_POSTURE_UPDATED consumer list (PENDING ESR AMENDMENT) — XS consumer verification pending.

### Pattern 6: Pre-Code Translation Validation Checklist

Before generating code from this spec, the agent must verify:
- [ ] All §1 invariants have corresponding guard functions
- [ ] All §3.2 transitions have corresponding handler logic in §5
- [ ] All §4 emitted events have ESR registration (Pattern 2)
- [ ] All §5 consumed events have idempotency rows in §7
- [ ] All §5 consumed events have failure rows in §8
- [ ] All §3.3 fields have corresponding §9.1 columns
- [ ] All §3.4 parameters are referenced in at least one §3.2 transition or §5 handler
- [ ] No ENFORCE_TRIGGER_* appears in any external dispatch configuration
- [ ] All PENDING AMENDMENT annotations are cataloged (Pattern 5)

### Pattern 7: OS Signal → ESR Event → Handler Mapping Table

Complete mapping of OS-level signals to ESR events to ES handlers (12 rows):

| # | OS Signal (source OS) | ESR Event Name | ES HTTP Endpoint | ES Handler Action | Emits |
|---|---|---|---|---|---|
| 1 | Quality AT_RISK (Quality OS) | QUAL_STATE_AT_RISK | POST /enforcement/quality-at-risk | PT-1: CLEAR→PATTERN_WATCH | None (posture unchanged) |
| 2 | Quality NON_COMPLIANT (Quality OS) | QUAL_STATE_NON_COMPLIANT | POST /enforcement/quality-non-compliant | PT-2/PT-4: escalation | ENFORCEMENT_POSTURE_UPDATED (if posture changes), CAPABILITY_RESET_TRIGGERED (if CI trigger met) |
| 3 | Quality COMPLIANT (Quality OS) | QUAL_STATE_COMPLIANT | POST /enforcement/quality-compliant | PT-3/PT-5/PT-6: auto-clear | ENFORCEMENT_POSTURE_UPDATED (if posture changes) |
| 4 | Quality RECOVERY (Quality OS) | QUAL_STATE_RECOVERY | POST /enforcement/qual-state-recovery | PT-7: recovery hold | None (posture unchanged) |
| 5 | Evaluation cycle closed (Quality OS) | EVALUATION_CYCLE_CLOSED | POST /enforcement/evaluation-cycle-closed | Update cycle, health proof | ES_HEALTHY_CYCLE_CONFIRMED |
| 6 | CI recovery (CI OS) | CI_RECOVERY_CONFIRMED | POST /enforcement/ci-recovery-confirmed | Clear CI flags, emit reset | RESET_CLEARED |
| 7 | CI exit recommendation (CI OS) | CI_EXIT_RECOMMENDED | POST /enforcement/ci-exit-recommended | Set ciExitRecommended flag | None (flag only) |
| 8 | Telemetry breach (Quality OS) | TELEMETRY_RELIABILITY_BREACH | POST /enforcement/telemetry-reliability-breach | Store evidence, evaluate EVS | ENFORCEMENT_POSTURE_UPDATED (if FPV flag triggers posture change) |
| 9 | Low conversion (D&A OS) | LOW_CONVERSION_PATTERN_DETECTED | POST /enforcement/low-conversion-pattern-detected | Store evidence, evaluate EVS | ENFORCEMENT_POSTURE_UPDATED (if FPV flag triggers posture change) |
| 10 | Decline pattern (D&A OS) | DECLINE_PATTERN | POST /enforcement/decline-pattern | Store evidence, evaluate EVS | ENFORCEMENT_POSTURE_UPDATED (if FPV flag triggers posture change) |
| 11 | Device write-off (Asset Recovery OS / ACS) | DEVICE_WRITE_OFF_CONFIRMED | POST /enforcement/device-write-off-confirmed | Store evidence, evaluate EVS | ENFORCEMENT_POSTURE_UPDATED (if FPV flag triggers posture change) |
| 12 | FPV investigation timeout (internal) | fpv_investigation_timeout_check (timer) | Internal scheduler | IT-2: auto-escalation | ENFORCEMENT_POSTURE_UPDATED (if FPV_SUSPENDED) |

---

## §3 — State Model

> **AGENT RULE:** Implement exactly these states with exactly these names. No states may be added, merged, renamed, or implied. If a scenario does not fit these states, flag it.

### 3.1 — States

**Performance Track States (4):**

| State name (exact) | Meaning | Terminal? |
|---|---|---|
| CLEAR | No enforcement posture. Good standing. Default state. | No |
| PATTERN_WATCH | Monitoring mode. No consequences. Internal only — not visible to CSP (P8 role-appropriate visibility). | No |
| RESTRICTED | Active consequence posture. Triggers routing taper and bonus pause downstream. Visible to CSP. | No |
| PRE_EXIT | Exit OS B1 viability assessment. Requires CI_EXIT_RECOMMENDED (INV-ENF-15). Internal to Enforcement — Exit OS owns communication to CSP. | No |

**Integrity Track States (4, FPV):**

| State name (exact) | Meaning | Terminal? |
|---|---|---|
| FPV_CLEAR | No active integrity investigation. Default state. | No |
| FPV_FLAGGED | Integrity event detected per EVS. Investigation active. Immediate trigger (bypasses P15). | No |
| FPV_SUSPENDED | Full operational suspension. CSP cannot receive new connections. Existing maintained. | No |
| FPV_TERMINATED | Permanent exit from network. Irreversible (INV-ENF-08). Triggers B2 exit. | Yes |

**Resolved Posture (outward-facing, derived at emission time):**

| Resolved posture | Derivation rule | Maps to postureState in ENFORCEMENT_POSTURE_UPDATED |
|---|---|---|
| ACTIVE | performance_state = CLEAR or PATTERN_WATCH AND integrity_state = FPV_CLEAR | ACTIVE |
| RESTRICTED | integrity_state = FPV_FLAGGED (any performance state) OR performance_state = RESTRICTED or PRE_EXIT AND integrity_state = FPV_CLEAR | RESTRICTED |
| SUSPENDED | integrity_state = FPV_SUSPENDED (overrides any performance state per INV-ENF-09) | SUSPENDED |
| TERMINATED | integrity_state = FPV_TERMINATED (overrides any performance state per INV-ENF-09) | TERMINATED |

### 3.2 — Allowed Transitions

**Performance Track Transitions:**

| ID | From | To | Trigger | Guard condition | Guard failure behavior |
|---|---|---|---|---|---|
| PT-1 | CLEAR | PATTERN_WATCH | QUAL_STATE_AT_RISK received | performance_state = CLEAR; recovery_hold = false | Return 200 (no-op) + LOG_UNEXPECTED_PERF_STATE if not CLEAR. If recovery_hold = true: return 200 + LOG_RECOVERY_HOLD_ACTIVE. |
| PT-2 | PATTERN_WATCH | RESTRICTED | QUAL_STATE_NON_COMPLIANT received | performance_state = PATTERN_WATCH; consecutive_non_compliant_windows >= P06 (maps to E02); recovery_hold = false | Return 200 (no-op, stays PATTERN_WATCH — counter not yet at P06 threshold). Counter incremented but transition not triggered. |
| PT-3 | PATTERN_WATCH | CLEAR | QUAL_STATE_COMPLIANT received | performance_state = PATTERN_WATCH | Return 200 (no-op) + LOG_UNEXPECTED_PERF_STATE if not PATTERN_WATCH |
| PT-4 | RESTRICTED | PRE_EXIT | QUAL_STATE_NON_COMPLIANT received | performance_state = RESTRICTED; ciExitRecommended = true (INV-ENF-15) AND consecutiveNonCompliantWindows >= (restrictedEntryWindow + P07) where P07 maps to E03 additional windows beyond RESTRICTED entry; recovery_hold = false. **Determinism note:** Both conditions (ciExitRecommended AND counter threshold) must be true simultaneously. ciExitRecommended is set by CI_EXIT_RECOMMENDED event (FIX-01). Counter threshold uses P07 (not P38 — P38 does not exist in this OS). | If counter not met: return 200 (no-op, stays RESTRICTED). If ciExitRecommended = false: return 200 + LOG_CI_GATE_BLOCKED. |
| PT-5 | RESTRICTED | CLEAR | QUAL_STATE_COMPLIANT received | performance_state = RESTRICTED | Return 200 (no-op) + LOG_UNEXPECTED_PERF_STATE if not RESTRICTED |
| PT-6 | PRE_EXIT | CLEAR | QUAL_STATE_COMPLIANT received | performance_state = PRE_EXIT | Return 200 (no-op) + LOG_UNEXPECTED_PERF_STATE if not PRE_EXIT |
| PT-7 | ANY performance state | HOLD (no transition) | QUAL_STATE_RECOVERY received | recovery_hold set to true. Counter frozen. No escalation. No rollback. PRE_EXIT persists through RECOVERY. | Always succeeds — RECOVERY is always accepted. |

**Recovery Hold Rules (from OS §6.1):**
- QUAL_STATE_RECOVERY sets `recovery_hold = true`. No performance counter increments. No escalation transitions.
- Next QUAL_STATE_AT_RISK or QUAL_STATE_NON_COMPLIANT after RECOVERY clears `recovery_hold = false` and resumes normal processing. Pre-recovery window counts do NOT carry across a RECOVERY -> AT_RISK cycle — counter resets to zero on recovery exit.
- PRE_EXIT persists through RECOVERY. B1 assessment continues in Exit OS.

**Counter Reset Rules (from OS §6.1):**
- QUAL_STATE_COMPLIANT resets `consecutive_non_compliant_windows` to zero and transitions to CLEAR. Full reset. No probation.
- QUAL_STATE_RECOVERY freezes `consecutive_non_compliant_windows` — does not increment or reset.
- Counter resumes incrementing on next QUAL_STATE_NON_COMPLIANT after recovery ends.
- E02/E03 counters reset to zero on COMPLIANT only. Recovery freezes count.

**CAPABILITY_RESET_TRIGGERED Emission Rule (from OS §6.1):**
- When a CSP transitions to NON_COMPLIANT, ES evaluates whether to emit CAPABILITY_RESET_TRIGGERED to CIS.
- Condition: NON_COMPLIANT state reached.
- If CIS already has an active intervention for this CSP (tracked via `ci_intervention_active` flag on enforcement_postures row), do not emit duplicate. Log LOG_CI_ALREADY_ACTIVE.
- Payload includes triggerSourceState and triggerReason derived from the quality signals that caused the trigger.

> **v1 INACTIVE — AT_RISK_PERSISTENT CI trigger:** The OS permits CI trigger on AT_RISK persistent for >= P101 consecutive cycles. In v1, this trigger path is INACTIVE. CI trigger fires on NON_COMPLIANT only. AT_RISK_PERSISTENT as a CI trigger source is deferred to v2. Rationale: AT_RISK is an early-warning state; triggering CI intervention at AT_RISK adds complexity without clear v1 benefit. The NON_COMPLIANT path is sufficient for v1 enforcement-to-intervention flow. triggerSourceState enum retains AT_RISK_PERSISTENT for forward compatibility but ES v1 never emits it.

**Integrity Track Transitions:**

| ID | From | To | Trigger | Guard condition | Guard failure behavior |
|---|---|---|---|---|---|
| IT-1 | FPV_CLEAR | FPV_FLAGGED | FPV event detected per EVS (via accumulated evidence from TELEMETRY_RELIABILITY_BREACH, LOW_CONVERSION_PATTERN_DETECTED, DECLINE_PATTERN, DEVICE_WRITE_OFF_CONFIRMED meeting EVS threshold) | integrity_state = FPV_CLEAR; accumulated evidence meets EVS §6 threshold (>= 2 independent Tier A signals OR 1 Tier A + 1 Tier B); event maps to VIO type (VIO-01 through VIO-09) | Return 422 + LOG_INVALID_FPV_TRIGGER if VIO type not recognized. If evidence insufficient: store in enforcement_tracks, no transition, return 200 + LOG_EVIDENCE_ACCUMULATED. |
| IT-2 | FPV_FLAGGED | FPV_SUSPENDED | EVS determination = FPV_CONFIRMED (evidence meets threshold per §6) OR P08 (E04) investigation timer expires with E05 = true | integrity_state = FPV_FLAGGED; determination_id present for EVS path (INV-ENF-17) or timer deadline passed for auto-escalation | Return 422 + LOG_FPV_GUARD_VIOLATION if not FPV_FLAGGED or missing determination reference. |
| IT-3 | FPV_FLAGGED | FPV_CLEAR | EVS determination = FPV_NOT_CONFIRMED (evidence insufficient and P162 evidence window expired) | integrity_state = FPV_FLAGGED | Return 422 + LOG_FPV_GUARD_VIOLATION if not FPV_FLAGGED |
| IT-4 | FPV_SUSPENDED | FPV_TERMINATED | EVS severity = CRITICAL (VIO-04 or VIO-08 per EVS §4) OR suspension duration > P08 (E04) x 2 without resolution | integrity_state = FPV_SUSPENDED; severity condition or duration condition met; INV-ENF-08 checked (not already TERMINATED) | Return 422 + LOG_TERMINAL_INTEGRITY_VIOLATION if already TERMINATED. |
| IT-5 | FPV_SUSPENDED | FPV_CLEAR | Appeal with new evidence per EVS §7.2 reverses FPV_CONFIRMED determination. Re-evaluation against same threshold rules produces FPV_NOT_CONFIRMED. | integrity_state = FPV_SUSPENDED; fpv_appeal_status = REVERSED; appeal determination reverses original | Return 422 + LOG_FPV_GUARD_VIOLATION if preconditions not met. |

**Precedence Resolution Rule (computed at emission time, implements INV-ENF-09 and INV-ENF-10):**

When either track changes state, ES resolves the outward posture using the following precedence:
1. If integrity_state = FPV_TERMINATED -> posture = TERMINATED, dominant_track = INTEGRITY
2. If integrity_state = FPV_SUSPENDED -> posture = SUSPENDED, dominant_track = INTEGRITY
3. If integrity_state = FPV_FLAGGED -> posture = RESTRICTED, dominant_track = INTEGRITY *(FIX-03: FPV_FLAGGED independently produces RESTRICTED regardless of performance state — integrity investigation is an active restriction)*
4. If performance_state = RESTRICTED or PRE_EXIT and integrity_state = FPV_CLEAR -> posture = RESTRICTED, dominant_track = PERFORMANCE
5. Otherwise -> posture = ACTIVE, dominant_track = PERFORMANCE

Only emit ENFORCEMENT_POSTURE_UPDATED if the resolved posture differs from the previously emitted posture (stored in previous_resolved_posture field).

### 3.3 — State Store Schema

> **AGENT RULE:** These are the exact fields in the state store. Do not add fields. If additional data is needed, flag it — adding fields is an architecture decision.

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| cspId | UUID | Yes | No | Primary key. One row per CSP. |
| performanceState | Enum: CLEAR / PATTERN_WATCH / RESTRICTED / PRE_EXIT | Yes | Yes | Current performance track state. Default: CLEAR. |
| integrityState | Enum: FPV_CLEAR / FPV_FLAGGED / FPV_SUSPENDED / FPV_TERMINATED | Yes | Yes | Current integrity track state. Default: FPV_CLEAR. |
| resolvedPosture | Enum: ACTIVE / RESTRICTED / SUSPENDED / TERMINATED | Yes | Yes | Derived outward posture after precedence resolution. Default: ACTIVE. |
| dominantTrack | Enum: PERFORMANCE / INTEGRITY | Yes | Yes | Which track is driving the resolved posture. Default: PERFORMANCE. |
| consecutiveNonCompliantWindows | Integer | Yes | Yes | Counter for E02/E03 thresholds. Resets on COMPLIANT. Freezes on RECOVERY. Default: 0. |
| restrictedEntryWindow | Integer | No | Yes | The window count at which RESTRICTED was entered. Used to calculate E03 additional windows for PT-4. |
| recoveryHold | Boolean | Yes | Yes | True when QUAL_STATE_RECOVERY is active. Blocks escalation. Default: false. |
| ciExitRecommended | Boolean | Yes | Yes | Advisory eligibility flag for PRE_EXIT. Set to true by CI_EXIT_RECOMMENDED. Set to false on CI_RECOVERY_CONFIRMED and COMPLIANT paths. Default: false. Gate for RESTRICTED → PRE_EXIT transition (INV-ENF-15). |
| ciInterventionActive | Boolean | Yes | Yes | True when CAPABILITY_RESET_TRIGGERED emitted and CI lifecycle not yet completed. Prevents duplicate triggers. Default: false. |
| lastEvaluationCycleId | String | No | Yes | Most recent EVALUATION_CYCLE_CLOSED cycle_id processed. For idempotency. |
| fpvEventId | UUID | No | Yes | Current FPV investigation reference (set when FPV_FLAGGED entered). |
| fpvType | Enum: DEVICE_DAMAGE / DISINTERMEDIATION / FRAUD / SAFETY / DATA_MISUSE | No | Yes | FPV damage classification per OS §4.1. |
| fpvSeverity | Enum: WARNING / SERIOUS / CRITICAL | No | Yes | FPV severity level. |
| fpvFlaggedAt | Instant | No | Yes | Timestamp when FPV_FLAGGED entered. For P08/P162 timer calculations. |
| fpvDeterminationId | UUID | No | Yes | EVS audit package reference for confirmed violations. |
| fpvAppealStatus | Enum: NONE / PENDING / UPHELD / REVERSED | No | Yes | Appeal lifecycle state. Default: NONE. |
| fpvAppealSubmittedAt | Instant | No | Yes | When appeal was submitted. For P163 timer calculation. |
| previousPerformanceState | Enum: CLEAR / PATTERN_WATCH / RESTRICTED / PRE_EXIT | No | Yes | Previous performance state for audit trail. |
| previousIntegrityState | Enum: FPV_CLEAR / FPV_FLAGGED / FPV_SUSPENDED / FPV_TERMINATED | No | Yes | Previous integrity state for audit trail. |
| previousResolvedPosture | Enum: ACTIVE / RESTRICTED / SUSPENDED / TERMINATED | No | Yes | Previous resolved posture for delta detection at emission time. |
| reasonCode | String | No | Yes | Machine-readable reason for current posture (e.g., "NON_COMPLIANT_E02_THRESHOLD", "FPV_CONFIRMED_VIO_04", "COMPLIANT_AUTO_CLEAR"). |
| postureChangedAt | Instant | No | Yes | When resolved posture last changed. Used in ENFORCEMENT_POSTURE_UPDATED payload. |
| createdAt | Instant | Yes | No | Row creation timestamp. |
| updatedAt | Instant | Yes | Yes | Last modification timestamp. |

### 3.4 — Parameter Bindings

**Owned parameters (Enforcement OS defines, ES loads from config):**

| P-number | Name | Type | Default | Tier | Used in (spec section) | Description |
|---|---|---|---|---|---|---|
| P06 | `EO_PATTERN_FREQ_THRESHOLD` | Integer | TBD (conservative: 5) | Tier 2 | §3.2 PT-2 (E02 threshold for PATTERN_WATCH -> RESTRICTED) | Consecutive NON_COMPLIANT windows before escalation from PATTERN_WATCH to RESTRICTED. Maps to OS parameter E02. |
| P07 | `EO_PATTERN_EVAL_WINDOW` | Integer | TBD (conservative: 5) | Tier 2 | §3.2 PT-4 (E03 additional windows for RESTRICTED -> PRE_EXIT) | Additional consecutive NON_COMPLIANT windows beyond RESTRICTED entry before PRE_EXIT. Maps to OS parameter E03. |
| P08 | `EO_FPV_INVESTIGATION_WINDOW_DAYS` | Integer | TBD (conservative: 14) | Tier 2 | §2C timer (fpv_investigation_timeout_check), §3.2 IT-2, IT-4 | Maximum FPV investigation duration (days) before auto-suspension if E05=true. Maps to OS parameter E04. |
| **P15** | `EO_VISIBILITY_DELAY_DAYS` | Integer | TBD (conservative: 7) | **Tier 1 (Constitutional)** | §1 INV-ENF-02 (downstream consumers compute delay from postureChangedAt + P15) | Delay (days) between QS state visibility and enforcement consequence. Downstream consumers (CS, DAS) compute delay from postureChangedAt + P15. ES does not carry delayUntil — it provides postureChangedAt and dominantTrack. FPV bypasses P15 entirely. Emergency override NOT permitted. |
| P162 | `ENF_FPV_EVIDENCE_WINDOW` | Integer (hours) | TBD (conservative: 72) | Tier 3 | §2C timer (fpv_evidence_window_check), §3.2 IT-3 | Maximum time for FPV evidence collection before auto-resolution to NOT_CONFIRMED. Per EVS v1.0 §8. |
| P163 | `ENF_FPV_APPEAL_WINDOW` | Integer (hours) | TBD (conservative: 168) | Tier 3 | §2C timer (fpv_appeal_window_check), §3.2 IT-5 | Maximum time for FPV appeal submission after determination. One appeal only per EVS §7.2. |

**External-read parameters (other OSes own, ES reads from config or event payload):**

| P-number | Name | Owner (OS) | Used in (spec section) | How consumed |
|---|---|---|---|---|
| P101 | `CI_AT_RISK_TRIGGER_CYCLES` | Capability Intervention OS v1.1 | §3.2 CAPABILITY_RESET_TRIGGERED emission rule | Read from config. Default = 2. ES evaluates whether AT_RISK persistence >= P101 cycles to trigger CI intervention. Architectural constraint: P101 <= P06. |
| P108 | `CI_RELAPSE_DETECTION_CYCLES` | Capability Intervention OS v1.1 | §4 CAPABILITY_RESET_TRIGGERED payload (is_relapse calculation) | Read from config. Default = 3. ES checks if trigger is within P108 cycles of prior RECOVERY_CONFIRMED to set isRelapse flag. |
| P110 | `ES_EVALUATION_CYCLE_CLOSURE_TIMEOUT` | Enforcement OS / Quality OS | §2C timer (evaluation_cycle_closure_timeout_check) | Read from config. Default = 4 hours. Ops alert threshold for overdue EVALUATION_CYCLE_CLOSED. |

**Architectural constants (NOT SPR parameters — structural, not tunable):**

| Constant | Value | Description |
|---|---|---|
| E01 | 1 (fixed) | PATTERN_WATCH enters immediately on first QUAL_STATE_AT_RISK. Structural, not tunable. |
| E05 | Boolean (config) | Whether FPV_FLAGGED auto-escalates to SUSPENDED after E04/P08 expires without resolution. |
| E06 | HOLD | Recovery freeze behavior. On QUAL_STATE_RECOVERY: hold posture. Structural. |
| E07 | AUTO_CLEAR | Recovery clear behavior. On QUAL_STATE_COMPLIANT: auto-clear to CLEAR. Structural. |

> **Conservative default rule:** All TBD parameters use fallback values that do not create irreversible consequences. P06 defaults high (5) to avoid premature escalation. P07 defaults high (5) to maximize window before PRE_EXIT. P08 defaults high (14 days) to allow investigation time. P15 defaults high (7 days) to maximize visibility window. P162 defaults high (72 hours) to avoid premature FPV dismissal. P163 defaults high (168 hours / 7 days) to allow appeal time. At startup, service logs WARN: `"Parameter {name} using placeholder value — calibration required before production."`

---

## §4 — Event Emission Rules

> **AGENT RULE:** Publish exactly these domain events with exactly these fields via Spring ApplicationEventPublisher inside a @Transactional method. No additional events. No additional fields. New events require ESR registration — flag, do not create.

---

### Event: ENFORCEMENT_POSTURE_UPDATED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** (re-processing produces same posture state; no external side effects from ES) |
| Authorised emitter | ES (enforcement-svc) — confirmed against ESR v2.19 |
| Java record name | `EnforcementPostureUpdated` |
| Trigger condition | Resolved posture changes (precedence-resolved posture differs from previously emitted posture). Emitted on any track state change that alters the outward posture. Not emitted if resolved posture is unchanged (e.g., CLEAR -> PATTERN_WATCH does not change resolved posture from ACTIVE). |
| Idempotency key | cspId + postureChangedAt |
| Emit timing | **TRANSACTIONAL** — publishEvent() inside @Transactional, atomic with state write, dispatched after commit by Modulith. |
| Routing targets (assertion) | CS (compensation-svc, required), DAS (allocation-svc, required), projection layer (non-required). Per Routing Registry v1.10 event #33. |

> **PENDING ESR AMENDMENT (FIX-05):** ESR v2.19 consumer list for ENFORCEMENT_POSTURE_UPDATED is stale — lists only projection layer (non-required). Runtime-required consumers are CS (req) and DAS (req) per Scaffold v2.16 S05 and Routing Registry v1.10. This build spec follows Scaffold/Routing Registry. ESR must be amended to add CS and DAS formally.

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by ES at publication time |
| aggregateType | String | Yes | "CSP" |
| cspId | String (UUID) | Yes | CSP whose posture changed |
| postureState | Enum: ACTIVE / RESTRICTED / SUSPENDED / TERMINATED | Yes | Must be valid enum. Precedence-resolved per §3.2. |
| dominantTrack | Enum: PERFORMANCE / INTEGRITY | Yes | Which track drives current posture |
| reasonCode | String | Yes | Machine-readable reason (e.g., "NON_COMPLIANT_E02_THRESHOLD", "FPV_CONFIRMED_VIO_04", "COMPLIANT_AUTO_CLEAR", "FPV_NOT_CONFIRMED_CLEARED") |
| postureChangedAt | Instant | Yes | Timestamp of posture change |
| priorPostureState | Enum: ACTIVE / RESTRICTED / SUSPENDED / TERMINATED | No | Previous posture for diffing and audit |
| actor | String | Yes | From MDC — propagated from causation event source service or "scheduler" for timer-triggered posture changes |
| correlationId | String | Yes | From MDC — Micrometer traceId |
| causationId | String | No | From MDC — eventId of inbound event that caused this posture change |
| occurredAt | Instant | Yes | Publication timestamp |

**ESR payload cross-check (ESR v2.19):** ESR defines csp_id, posture_state, dominant_track, reason_code, posture_changed_at, prior_posture_state. Build spec adds standard envelope fields (eventId, aggregateType, actor, correlationId, causationId, occurredAt). Downstream consumers compute delay from postureChangedAt + P15 (INV-ENF-02) — ES does not carry delayUntil. All ESR required fields present. All ESR optional fields present.

**Suppression (R1 visibility):** Enforcement threshold values SUPPRESSED for R1 per OS §8.2. R1 sees: postureState, reasonCode, postureChangedAt only. dominantTrack and priorPostureState are system-internal.

**Event ordering rule:** Downstream handlers enforce ordering per cspId partition key. Events for the same cspId must be processed in commit order. If out-of-order posture arrives, downstream must reject with UNEXPECTED_STATE_EVENT and return 422.

**Validation failures — publication must be rejected if:**
- cspId absent -> reject with ERR_INVALID_PAYLOAD
- postureState not in enum -> reject with ERR_INVALID_POSTURE_STATE
- reasonCode absent -> reject with ERR_MISSING_REASON_CODE
- dominantTrack not in enum -> reject with ERR_INVALID_DOMINANT_TRACK

---

### Event: CAPABILITY_RESET_TRIGGERED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** (CIS idempotently handles duplicate triggers via intervention_id) |
| Authorised emitter | ES (enforcement-svc) — confirmed against ESR v2.19 |
| Java record name | `CapabilityResetTriggered` |
| Trigger condition | CSP quality state meets CI trigger rule: AT_RISK for >= P101 consecutive cycles OR NON_COMPLIANT reached. No active CI intervention for this CSP (ci_intervention_active = false). |
| Idempotency key | cspId + triggerSourceState + evaluationWindow |
| Emit timing | **TRANSACTIONAL** — publishEvent() inside @Transactional, atomic with state write (ci_intervention_active = true). |
| Routing targets (assertion) | CIS (intervention-svc, required), projection layer (non-required). Per Routing Registry v1.10 event #34. |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by ES at publication time |
| aggregateType | String | Yes | "CSP" |
| cspId | String (UUID) | Yes | CSP for whom capability reset is triggered |
| triggerReason | Enum: INSTALLATION_DEFECT_PATTERN / SERVICE_RESOLUTION_PATTERN / INFRASTRUCTURE_FAILURE_PATTERN / MULTIPLE_DOMAIN_FAILURE / AT_RISK_PERSISTENT | Yes | Domain-specific reason derived from quality domain results. Per ESR v2.19. |
| triggerSourceState | Enum: AT_RISK_PERSISTENT / NON_COMPLIANT | Yes | Quality OS state that caused trigger. Per ESR v2.19. |
| isRelapse | Boolean | Yes | True if trigger occurs within P108 cycles of prior RECOVERY_CONFIRMED for this CSP |
| evaluationWindow | Integer | Yes | Number of Quality OS cycles evaluated before trigger. From quality event context. |
| effectiveAt | Instant | Yes | Timestamp of trigger emission |
| actor | String | Yes | From MDC — "quality-svc" propagated from causing QS event |
| correlationId | String | Yes | From MDC — Micrometer traceId |
| causationId | String | No | From MDC — eventId of QS event that caused this trigger |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:**
- triggerReason not in enum -> reject with ERR_INVALID_TRIGGER_REASON
- triggerSourceState not in enum -> reject with ERR_INVALID_TRIGGER_SOURCE
- cspId absent -> reject with ERR_INVALID_PAYLOAD

---

### Event: RESET_CLEARED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service — projection layer consumer) |
| Replay safety | **REPLAY-SAFE** (posture state is idempotently recomputed) |
| Authorised emitter | ES (enforcement-svc) — confirmed against ESR v2.19. CIS-ESR-01: CIS does not emit RESET_CLEARED. |
| Java record name | `ResetCleared` |
| Trigger condition | CI_RECOVERY_CONFIRMED consumed for a CSP. ES translates CI recovery fact into posture domain event. Per OS §8.1 CI_RECOVERY_CONFIRMED -> RESET_CLEARED rule. |
| Idempotency key | cspId + interventionId |
| Emit timing | **TRANSACTIONAL** — publishEvent() inside @Transactional, atomic with ci_intervention_active = false write. |
| Routing targets (assertion) | projection layer (non-required). Per Routing Registry v1.10 event #36. |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by ES at publication time |
| aggregateType | String | Yes | "CSP" |
| cspId | String (UUID) | Yes | CSP whose reset is cleared |
| interventionId | String (UUID) | Yes | CI intervention that recovered. From CI_RECOVERY_CONFIRMED payload. |
| previousPosture | Enum: ACTIVE / RESTRICTED / SUSPENDED / TERMINATED | Yes | Posture before clearing |
| newPosture | Enum: ACTIVE / RESTRICTED / SUSPENDED / TERMINATED | Yes | Posture after clearing |
| clearedAt | Instant | Yes | Timestamp of clearing |
| recoveryEvidenceCycles | Integer | Yes | P106 compliant cycles achieved (from CI_RECOVERY_CONFIRMED payload consecutiveCompliantCycles) |
| actor | String | Yes | From MDC — "intervention-svc" propagated from CI_RECOVERY_CONFIRMED |
| correlationId | String | Yes | From MDC — Micrometer traceId |
| causationId | String | No | From MDC — eventId of CI_RECOVERY_CONFIRMED |
| occurredAt | Instant | Yes | Publication timestamp |

**Idempotency rule:** Duplicate CI_RECOVERY_CONFIRMED for same interventionId -> no duplicate RESET_CLEARED. Check processed_events with key cspId + interventionId.

**Validation failures:**
- cspId absent -> reject with ERR_INVALID_PAYLOAD
- interventionId absent -> reject with ERR_MISSING_INTERVENTION_ID

---

### Event: ES_HEALTHY_CYCLE_CONFIRMED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** (health proof is idempotent — same cycle always produces same confirmation) |
| Authorised emitter | ES (enforcement-svc) — confirmed against ESR v2.19 |
| Java record name | `EsHealthyCycleConfirmed` |
| Trigger condition | Emitted after processing EVALUATION_CYCLE_CLOSED successfully. Proves ES consumed QS signals, computed posture, and emitted updates for this cycle. Per INV-ENF-16. |
| Idempotency key | cycleId |
| Emit timing | **TRANSACTIONAL** — publishEvent() inside @Transactional, atomic with cycle processing completion (lastEvaluationCycleId write). |
| Routing targets (assertion) | CS (compensation-svc, required), projection layer (non-required). Per Routing Registry v1.10 event #35. |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by ES at publication time |
| aggregateType | String | Yes | "System" |
| cycleId | UUID | Yes | Canonical cycle identifier matching EVALUATION_CYCLE_CLOSED payload cycleId. Type: UUID (FIX-08 — corrected from String to UUID for consistency with platform UUID convention). |
| evaluationWindowStart | Instant | Yes | Start of the evaluation window. From EVALUATION_CYCLE_CLOSED domain_results. |
| evaluationWindowEnd | Instant | Yes | End of the evaluation window. From EVALUATION_CYCLE_CLOSED domain_results. |
| postureComputationsCompleted | Integer | Yes | Number of CSP postures computed in this cycle. Must be >= 0. |
| confirmedAt | Instant | Yes | Timestamp of health confirmation |
| actor | String | Yes | "enforcement-svc" |
| correlationId | String | Yes | From MDC — Micrometer traceId |
| causationId | String | No | From MDC — eventId of EVALUATION_CYCLE_CLOSED that triggered this |
| occurredAt | Instant | Yes | Publication timestamp |

**CS consumption rule (per OS §8.1):** CS checks for this event per evaluation cycle. Missing -> CS flags POSTURE_UNVERIFIED for settlement. On ES failure: missing event triggers downstream posture gate. On ES restore: recompute posture, emit current posture, resolution forward-effective.

**Validation failures:**
- cycleId absent -> reject with ERR_MISSING_CYCLE_ID
- postureComputationsCompleted < 0 -> reject with ERR_INVALID_COMPUTATION_COUNT

---

### INTERNAL Events: ENFORCE_TRIGGER_*

| Field | Value |
|---|---|
| Classification | **INTERNAL** (service-only, no HttpRoutingPublisher dispatch) |
| Replay safety | **REPLAY-SAFE** (internal state machine audit) |

> **Routing prohibition:** ENFORCE_TRIGGER_* events must NOT be published via HttpRoutingPublisher. They must NOT appear in routing registry configuration. They must NOT cross service boundaries. They are published via `publishEvent()` for in-process decoupling and audit logging only. Spring Modulith's HttpRoutingPublisher dispatcher must be configured to EXCLUDE events matching the `EnforceTrigger*` Java record name pattern from external dispatch.

The following ENFORCE_TRIGGER_* events are defined as internal Java records for audit/traceability within ES. Each carries: eventId, cspId, triggerType, track (PERFORMANCE/INTEGRITY), occurredAt, and trigger-specific fields matching the OS §7 Consequence Mapping table. They are consumed by ES's own @EventListener for logging and internal state bookkeeping. They are not documented with full §4 payload tables because they are not ESR-registered and have no external consumers.

| Internal event | OS §7 trigger ID | Track |
|---|---|---|
| ENFORCE_TRIGGER_RESTRICTION | ENFORCE_TRIGGER_RESTRICTION | PERFORMANCE |
| ENFORCE_TRIGGER_RESTRICTION_LIFTED | ENFORCE_TRIGGER_RESTRICTION_LIFTED | PERFORMANCE |
| ENFORCE_TRIGGER_PRE_EXIT | ENFORCE_TRIGGER_PRE_EXIT | PERFORMANCE |
| ENFORCE_TRIGGER_PRE_EXIT_RESOLVED_VIABLE | ENFORCE_TRIGGER_PRE_EXIT_RESOLVED_VIABLE | PERFORMANCE |

> **XS B1 VIABILITY ANNOTATION (FIX-07):** When ENFORCEMENT_POSTURE_UPDATED is emitted due to RESTRICTED→ACTIVE transition caused by PRE_EXIT→CLEAR (COMPLIANT auto-clear), this signals B1 viability resolution for XS. The internal ENFORCE_TRIGGER_PRE_EXIT_RESOLVED_VIABLE records the internal fact; the outward ENFORCEMENT_POSTURE_UPDATED (RESTRICTED→ACTIVE) is what XS consumes to resolve the B1 viability assessment. XS interprets a posture change from RESTRICTED to ACTIVE with priorPostureState indicating the CSP was previously in the exit assessment path as a B1-viable resolution — the CSP recovered before exit was executed.
| ENFORCE_TRIGGER_FPV | ENFORCE_TRIGGER_FPV | INTEGRITY |
| ENFORCE_TRIGGER_SUSPENSION | ENFORCE_TRIGGER_SUSPENSION | INTEGRITY |
| ENFORCE_TRIGGER_FPV_CLEARED | ENFORCE_TRIGGER_FPV_CLEARED | INTEGRITY |
| ENFORCE_TRIGGER_REINSTATEMENT | ENFORCE_TRIGGER_REINSTATEMENT | INTEGRITY |
| ENFORCE_TRIGGER_TERMINATION | ENFORCE_TRIGGER_TERMINATION | INTEGRITY |

---

## §5 — Event Consumption Rules

> **AGENT RULE:** Implement an HTTP endpoint for every event listed. ServiceAuthorizationFilter handles authorization automatically. For HTTP calls received that do not map to a listed endpoint: return 404. Do not silently process unlisted inbound events. Log UNLISTED_EVENT_RECEIVED with caller, endpoint, and payload summary. Silent acceptance of unlisted events is not acceptable — architectural drift must remain visible.

> **CONCURRENCY MODEL (Checklist #21):** ES has 7 HTTP event inputs (6 original + CI_EXIT_RECOMMENDED) + 4 internal timers that may mutate the same CSP enforcement entity. Per-CSP sequential processing is enforced by the partitioning model (partition key = csp_id). All handlers execute within @Transactional. State guards (INV-ENF-07, INV-ENF-10) reject concurrent mutations that would violate single-posture-per-CSP invariant. Two events for the same CSP are never processed simultaneously.

---

### Consumed event: EVALUATION_CYCLE_CLOSED

| Field | Value |
|---|---|
| Published by | QS (quality-svc) |
| HTTP endpoint | POST /enforcement/evaluation-cycle-closed |
| State derivation | **TRUTH-DERIVED** — ES recomputes posture from current state + incoming cycle data. Out-of-order is not a reject condition; ES resolves from current truth. |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc via Permit.io. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | cspId must exist in enforcement_postures (or be created with defaults CLEAR/FPV_CLEAR). cycleId must not match lastEvaluationCycleId (duplicate cycle detection). domainResults array must be non-empty. overallQualityState must be valid enum (COMPLIANT / AT_RISK / NON_COMPLIANT). |
| Action on receipt | (1) Update lastEvaluationCycleId. (2) Process overallQualityState — this event is the evaluation checkpoint; individual QUAL_STATE_* events drive state transitions but this event confirms the cycle is closed. (3) Emit ES_HEALTHY_CYCLE_CONFIRMED to prove ES health per INV-ENF-16. |
| Guard condition | cycleId is new (not previously processed). |
| Guard failure behavior | If cycleId already processed: return 200 (idempotent) + LOG_DUPLICATE_CYCLE_DISCARDED. |
| Idempotency check | processed_events: eventId. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith in QS retries on non-2xx. ES must be idempotent. |

**Inbound payload (from ESR v2.19):**

| Field name | Type | Required | Description |
|---|---|---|---|
| cspId | UUID | Yes | CSP whose evaluation cycle is complete |
| cycleId | String | Yes | Canonical cycle identifier |
| domainResults | Array[Object] | Yes | Per-domain: `[{ domain, state, score, measurementWindowStart, measurementWindowEnd }]` |
| overallQualityState | Enum: COMPLIANT / AT_RISK / NON_COMPLIANT | Yes | Composite quality state |
| pullRatio | Decimal | Yes | System health metric |
| closedAt | Instant | Yes | Timestamp of cycle closure |

---

### Consumed event: QUAL_STATE_AT_RISK

| Field | Value |
|---|---|
| Published by | QS (quality-svc) |
| HTTP endpoint | POST /enforcement/quality-at-risk |
| State derivation | **TRUTH-DERIVED** — ES evaluates from current performance state. If already in PATTERN_WATCH or higher, this is a no-op (state already escalated beyond AT_RISK trigger). |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | cspId must exist or be auto-created with default posture (CLEAR/FPV_CLEAR). slaDomain must be valid enum. measurementCycle must be non-empty. |
| Action on receipt | (1) If performance_state = CLEAR: transition to PATTERN_WATCH (PT-1, immediate per E01=1). (2) If performance_state is already PATTERN_WATCH or higher: no transition, log LOG_AT_RISK_ALREADY_ESCALATED. (3) Clear recovery_hold if set (AT_RISK after RECOVERY resumes normal processing — counter resets to 0 per Counter Reset Rules). (4) **v1: No CI trigger evaluation on AT_RISK.** AT_RISK_PERSISTENT CI trigger is v1 INACTIVE (deferred to v2). CI trigger fires on NON_COMPLIANT only per §3.2 CAPABILITY_RESET_TRIGGERED Emission Rule. |
| Guard condition | recovery_hold handling: if recovery_hold = true, clear it (RECOVERY ends when next quality state arrives per Recovery Hold Rules) and reset counter to 0. Then evaluate. |
| Guard failure behavior | If cspId not found: create default row, then process. Return 200. |
| Idempotency check | processed_events: eventId. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith in QS retries on non-2xx. ES must be idempotent. |

**Inbound payload (from ESR v2.19):**

| Field name | Type | Required | Description |
|---|---|---|---|
| cspId | String | Yes | CSP in AT_RISK state |
| zoneId | String | Yes | Zone of assessment |
| slaDomain | Enum: INSTALLATION_INTEGRITY / SERVICE_RESOLUTION / SERVICE_STABILITY / COMPLAINT_EXPERIENCE | Yes | SLA domain triggering AT_RISK |
| measurementCycle | String | Yes | Cycle reference |
| assessedAt | Instant | Yes | Timestamp of assessment |

---

### Consumed event: QUAL_STATE_NON_COMPLIANT

| Field | Value |
|---|---|
| Published by | QS (quality-svc) |
| HTTP endpoint | POST /enforcement/quality-non-compliant |
| State derivation | **TRUTH-DERIVED** — ES evaluates from current performance state + counter. |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | cspId must exist in enforcement_postures (or auto-create with defaults). slaDomain must be valid enum. priorState must be valid enum (AT_RISK or COMPLIANT). measurementCycle must be non-empty. |
| Action on receipt | (1) Clear recovery_hold if set (NON_COMPLIANT after RECOVERY resumes processing, counter resets to 0). (2) If performance_state = CLEAR, first transition to PATTERN_WATCH (NON_COMPLIANT implies AT_RISK was missed or both arrived — defensive). (3) Increment consecutive_non_compliant_windows (unless was just reset from recovery). (4) Evaluate PT-2 (PATTERN_WATCH -> RESTRICTED if counter >= P06). (5) If RESTRICTED: evaluate PT-4 (RESTRICTED -> PRE_EXIT if consecutive_non_compliant_windows >= restricted_entry_window + P07 AND ci_exit_recommended = true). (6) Evaluate CI trigger: if conditions met and ci_intervention_active = false, emit CAPABILITY_RESET_TRIGGERED. (7) Resolve posture. If posture changed, emit ENFORCEMENT_POSTURE_UPDATED. |
| Guard condition | recovery_hold handling: if true, clear it and reset counter to 0 first. Then process. |
| Guard failure behavior | If cspId not found: create default row, then process. Return 200. |
| Idempotency check | processed_events: eventId. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith in QS retries on non-2xx. ES must be idempotent. |

**Inbound payload (from ESR v2.19):**

| Field name | Type | Required | Description |
|---|---|---|---|
| cspId | String | Yes | CSP in NON_COMPLIANT state |
| zoneId | String | Yes | Zone of assessment |
| slaDomain | Enum: INSTALLATION_INTEGRITY / SERVICE_RESOLUTION / SERVICE_STABILITY / COMPLAINT_EXPERIENCE | Yes | SLA domain |
| priorState | Enum: AT_RISK / COMPLIANT | Yes | Quality state before NON_COMPLIANT |
| measurementCycle | String | Yes | Cycle reference |
| assessedAt | Instant | Yes | Timestamp |

---

### Consumed event: QUAL_STATE_COMPLIANT

| Field | Value |
|---|---|
| Published by | QS (quality-svc) |
| HTTP endpoint | POST /enforcement/quality-compliant |
| State derivation | **TRUTH-DERIVED** — ES auto-clears regardless of current performance state (per E07 = AUTO_CLEAR, INV-ENF-06). |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | cspId must exist in enforcement_postures (or auto-create with defaults). slaDomain must be valid enum. priorState must be valid enum (AT_RISK or NON_COMPLIANT — COMPLIANT not emitted for already-compliant per ESR). |
| Action on receipt | (1) Transition performance_state to CLEAR (PT-3, PT-5, or PT-6 depending on current state). (2) Reset consecutive_non_compliant_windows to zero. (3) Clear recovery_hold to false. (4) Clear restrictedEntryWindow to null. (5) If performance_state was RESTRICTED or PRE_EXIT: emit ENFORCE_TRIGGER_RESTRICTION_LIFTED (internal). If PRE_EXIT: also emit ENFORCE_TRIGGER_PRE_EXIT_RESOLVED_VIABLE (internal). (6) Resolve posture. If posture changed, emit ENFORCEMENT_POSTURE_UPDATED. (7) If ci_intervention_active: note the flag but do not clear it here (CI lifecycle is CIS domain — ES tracks the flag for duplicate prevention; CI_RECOVERY_CONFIRMED clears it). |
| Guard condition | None — COMPLIANT always triggers auto-clear. Even from PRE_EXIT. Full reset. No probation. Per INV-ENF-06. |
| Guard failure behavior | If cspId not found: create default row (CLEAR/FPV_CLEAR), return 200 + LOG_CSP_INITIALIZED. |
| Idempotency check | processed_events: eventId. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith in QS retries on non-2xx. ES must be idempotent. |

**Inbound payload (from ESR v2.19):**

| Field name | Type | Required | Description |
|---|---|---|---|
| cspId | String | Yes | CSP returning to COMPLIANT |
| zoneId | String | Yes | Zone of assessment |
| slaDomain | Enum: INSTALLATION_INTEGRITY / SERVICE_RESOLUTION / SERVICE_STABILITY / COMPLAINT_EXPERIENCE | Yes | SLA domain |
| measurementCycle | String | Yes | Cycle reference |
| priorState | Enum: AT_RISK / NON_COMPLIANT | Yes | State before COMPLIANT |
| compliantSince | Instant | Yes | Timestamp of COMPLIANT assessment |
| assessedAt | Instant | Yes | Event emission timestamp |

---

### Consumed event: QUAL_STATE_RECOVERY

| Field | Value |
|---|---|
| Published by | QS (quality-svc) |
| HTTP endpoint | POST /enforcement/qual-state-recovery |
| State derivation | **TRUTH-DERIVED** — ES sets recovery_hold regardless of current performance state. |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | cspId must exist in enforcement_postures (or auto-create with recovery_hold = true). recoveringFrom must be valid enum (NON_COMPLIANT). |
| Action on receipt | (1) Set recovery_hold = true. (2) No state transition. Current performance_state and posture persist. (3) Counter frozen — consecutive_non_compliant_windows neither increments nor resets (per E06 = HOLD, INV-ENF-05). (4) PRE_EXIT persists through RECOVERY — B1 assessment continues in Exit OS. (5) No ENFORCEMENT_POSTURE_UPDATED emitted (posture unchanged). |
| Guard condition | None — RECOVERY is always accepted regardless of current state. |
| Guard failure behavior | If cspId not found: create default row with recovery_hold = true, return 200 + LOG_CSP_INITIALIZED. |
| Idempotency check | processed_events: eventId. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith in QS retries on non-2xx. ES must be idempotent. |

**Inbound payload (from ESR v2.19):**

| Field name | Type | Required | Description |
|---|---|---|---|
| cspId | String (UUID) | Yes | CSP entering recovery |
| recoveringFrom | Enum: NON_COMPLIANT | Yes | State being recovered from |
| recoveryCycleCount | Integer | Yes | Number of recovery cycles |
| recoveryStartedAt | Instant | Yes | When recovery began |

---

### Consumed event: CI_RECOVERY_CONFIRMED

| Field | Value |
|---|---|
| Published by | CIS (intervention-svc) |
| HTTP endpoint | POST /enforcement/ci-recovery-confirmed |
| State derivation | **TRUTH-DERIVED** — ES processes CI recovery regardless of current performance state. |
| Authorization | ServiceAuthorizationFilter verifies caller is intervention-svc via Permit.io. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | cspId must exist in enforcement_postures. interventionId must be non-empty UUID. |
| Action on receipt | (1) Set ci_intervention_active = false. (2) Set ci_exit_recommended = false (CI recovery means exit path no longer recommended). (3) Emit RESET_CLEARED with previous and new posture. (4) Note: performance_state is NOT directly changed by this event — QUAL_STATE_COMPLIANT drives performance auto-clear per INV-ENF-06. This event records CI lifecycle completion and clears the intervention tracking flag. |
| Guard condition | ci_intervention_active = true for this cspId (or defensive first-time: process anyway). |
| Guard failure behavior | If ci_intervention_active already false: return 200 (idempotent, already cleared) + LOG_CI_ALREADY_CLEARED. |
| Idempotency check | processed_events: cspId + interventionId (composite key). Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith in CIS retries on non-2xx. ES must be idempotent. |

**Inbound payload (from ESR v2.19):**

| Field name | Type | Required | Description |
|---|---|---|---|
| interventionId | UUID | Yes | CI intervention record |
| cspId | UUID | Yes | CSP recovering |
| consecutiveCompliantCycles | Integer | Yes | P106 compliant cycles achieved |
| recoveryConfirmedAt | Instant | Yes | When recovery was confirmed |

---

### Consumed event: TELEMETRY_RELIABILITY_BREACH

| Field | Value |
|---|---|
| Published by | QS (quality-svc) |
| HTTP endpoint | POST /enforcement/telemetry-reliability-breach |
| State derivation | **TRUTH-DERIVED** — ES evaluates this as integrity pattern input. Does not require specific prior state. |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | cspId must exist in enforcement_postures (or auto-create with defaults). gapCount must be > 0. |
| Action on receipt | (1) Record telemetry breach pattern in enforcement_tracks table: track_type = TELEMETRY_BREACH, evidence_tier = A (primary system evidence per EVS §5.1), evidence_source = "quality-svc/telemetry", vio_type_candidates = "VIO-04,VIO-08". (2) Evaluate accumulated evidence for this CSP against EVS §6 threshold rules — if breach pattern constitutes evidence for VIO-08 (Service Data Fabrication) or VIO-04 (System Data/Asset Tampering), and combined with other Tier A/B evidence from different subsystems meets threshold (>= 2 independent Tier A OR 1A+1B), trigger FPV flag (IT-1). (3) If insufficient for FPV flag on its own: store as pattern signal for future correlation. Per EVS §6.1 single-signal prohibition: no single signal confirms FPV. |
| Guard condition | integrity_state != FPV_TERMINATED (terminal — no further integrity processing per INV-ENF-08). |
| Guard failure behavior | If FPV_TERMINATED: return 200 (acknowledged, no action) + LOG_TERMINAL_CSP_EVENT_DISCARDED. |
| Idempotency check | processed_events: eventId. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith in QS retries on non-2xx. ES must be idempotent. |

**Inbound payload (from ESR v2.19):**

| Field name | Type | Required | Description |
|---|---|---|---|
| cspId | UUID | Yes | CSP with telemetry issue |
| gapCount | Integer | Yes | Number of telemetry gaps |
| gapTolerance | String | Yes | P124 value applied |
| evaluationWindow | String | Yes | Window of gaps |
| breachedAt | Instant | Yes | When breach detected |

---

### Consumed event: LOW_CONVERSION_PATTERN_DETECTED

| Field | Value |
|---|---|
| Published by | DAS (allocation-svc) |
| HTTP endpoint | POST /enforcement/low-conversion-pattern-detected |
| State derivation | **TRUTH-DERIVED** — ES stores pattern signal. Does not require specific prior state. |
| Authorization | ServiceAuthorizationFilter verifies caller is allocation-svc. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | cspId must exist in enforcement_postures (or auto-create with defaults). conversionRate must be >= 0. offersClaimed and installsConfirmed must be >= 0. |
| Action on receipt | (1) Record low conversion pattern in enforcement_tracks: track_type = LOW_CONVERSION, evidence_tier = A (primary system evidence — allocation records per EVS §5.1), evidence_source = "allocation-svc/conversion", vio_type_candidates = "VIO-03". (2) Evaluate: low conversion is distinct from lead manipulation (VIO-03 per EVS §6.2). This signal may contribute to VIO-03 evidence if combined with allocation record anomalies. (3) On its own: informational pattern input. Does not independently trigger FPV (single-signal prohibition per EVS §6.1). |
| Guard condition | integrity_state != FPV_TERMINATED. |
| Guard failure behavior | If FPV_TERMINATED: return 200 + LOG_TERMINAL_CSP_EVENT_DISCARDED. |
| Idempotency check | processed_events: eventId. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith in DAS retries on non-2xx. ES must be idempotent. |

**Inbound payload (from ESR v2.19):**

| Field name | Type | Required | Description |
|---|---|---|---|
| cspId | String (UUID) | Yes | CSP with low conversion |
| zoneId | String | Yes | Zone |
| evalWindow | String | Yes | Evaluation window |
| offersClaimed | Integer | Yes | Offers claimed in window |
| installsConfirmed | Integer | Yes | Installs confirmed |
| conversionRate | Decimal | Yes | Calculated rate |
| minSample | Integer | Yes | P138 value |
| minConversion | Decimal | Yes | P139 value |
| detectedAt | Instant | Yes | Detection timestamp |

---

### Consumed event: DECLINE_PATTERN

| Field | Value |
|---|---|
| Published by | DAS (allocation-svc) |
| HTTP endpoint | POST /enforcement/decline-pattern |
| State derivation | **TRUTH-DERIVED** — ES stores pattern signal. Does not require specific prior state. |
| Authorization | ServiceAuthorizationFilter verifies caller is allocation-svc. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | cspId must exist in enforcement_postures (or auto-create with defaults). declineCount must be >= 1. zoneId must be non-empty. |
| Action on receipt | (1) Record decline pattern in enforcement_tracks: track_type = DECLINE_PATTERN, evidence_tier = A (primary system evidence — allocation records per EVS §5.1), evidence_source = "allocation-svc/decline", vio_type_candidates = "VIO-03". (2) Evaluate: pattern of lead declines may contribute to VIO-03 (Lead Manipulation) evidence per EVS §6.2 if combined with allocation record anomalies. (3) On its own: pattern input for enforcement evaluation. Does not independently trigger FPV per EVS single-signal prohibition. |
| Guard condition | integrity_state != FPV_TERMINATED. |
| Guard failure behavior | If FPV_TERMINATED: return 200 + LOG_TERMINAL_CSP_EVENT_DISCARDED. |
| Idempotency check | processed_events: eventId. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith in DAS retries on non-2xx. ES must be idempotent. |

**Inbound payload (from ESR v2.19):**

| Field name | Type | Required | Description |
|---|---|---|---|
| cspId | String | Yes | CSP with decline pattern |
| zoneId | String | Yes | Zone |
| patternType | Enum | Yes | Type of decline pattern |
| declineCount | Integer | Yes | Count of declines in window |
| measurementWindow | String | Yes | Measurement period |
| detectedAt | Instant | Yes | Detection timestamp |

---

### Consumed event: DEVICE_WRITE_OFF_CONFIRMED

| Field | Value |
|---|---|
| Published by | ACS (custody-svc) |
| HTTP endpoint | POST /enforcement/device-write-off-confirmed |
| State derivation | **TRUTH-DERIVED** — ES evaluates write-off as integrity pattern signal. |
| Authorization | ServiceAuthorizationFilter verifies caller is custody-svc. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | cspId must exist in enforcement_postures (or auto-create with defaults). netboxId must be non-empty UUID. |
| Action on receipt | (1) Record device write-off in enforcement_tracks: track_type = DEVICE_WRITE_OFF, evidence_tier = A (primary system evidence — device diagnostic per EVS §5.1), evidence_source = "custody-svc/write-off", vio_type_candidates = "VIO-04". (2) Evaluate: device write-off may constitute evidence for VIO-04 (System Data/Asset Tampering) if pattern of write-offs or damage. Combined with other Tier A evidence per EVS §6.2 VIO-04, may trigger FPV flag. (3) Single write-off on its own: insufficient for FPV per EVS single-signal prohibition. |
| Guard condition | integrity_state != FPV_TERMINATED. |
| Guard failure behavior | If FPV_TERMINATED: return 200 + LOG_TERMINAL_CSP_EVENT_DISCARDED. |
| Idempotency check | processed_events: eventId. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith in ACS retries on non-2xx. ES must be idempotent. |

**Inbound payload (from ESR v2.19):**

| Field name | Type | Required | Description |
|---|---|---|---|
| netboxId | UUID | Yes | Device written off |
| cspId | UUID | Yes | CSP custodian |
| accruedCarryFee | Decimal | Yes | Total carry fee accrued |
| carryFeeCap | Decimal | Yes | P160 value |
| deviceValue | Decimal | Yes | P161 value |
| totalLiability | Decimal | Yes | Total financial liability |
| depositForfeited | Decimal | Yes | Deposit applied |
| residual | Decimal | Yes | Remaining liability |
| confirmedAt | Instant | Yes | Write-off confirmation timestamp |

> **SUPPORT OS v1 INACTIVE (FIX-09):** The OS architecture includes a Support OS that may produce complaint-related signals as enforcement inputs. In v1, Support OS complaint input to ES is INACTIVE. No endpoint exists for Support OS events. If Support OS produces enforcement-relevant signals in v2+, a new consumed event handler must be added to this spec with full §5 treatment (endpoint, authorization, semantic validation, action, guard, idempotency). The COMPLAINT_VOLUME_ANOMALY_FLAG firewall (INV-ENF-18) remains in effect — visibility-only signals from any source are prohibited from enforcement consumption.

---

### Consumed event: CI_EXIT_RECOMMENDED

| Field | Value |
|---|---|
| Published by | CIS (intervention-svc) |
| HTTP endpoint | POST /enforcement/ci-exit-recommended |
| State derivation | **TRUTH-DERIVED** — ES sets advisory flag regardless of current performance state. |
| Authorization | ServiceAuthorizationFilter verifies caller is intervention-svc via Permit.io. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | cspId must exist in enforcement_postures (or auto-create with defaults). |
| Action on receipt | (1) Set ciExitRecommended = true for this cspId. (2) No posture change. (3) No ENFORCEMENT_POSTURE_UPDATED emitted. ciExitRecommended is an advisory eligibility flag only — it gates the RESTRICTED → PRE_EXIT transition (PT-4) but does not independently trigger any transition. |
| Guard condition | None — CI_EXIT_RECOMMENDED is always accepted. Idempotent: setting true when already true is a no-op. |
| Guard failure behavior | If cspId not found: create default row with ciExitRecommended = true, return 200 + LOG_CSP_INITIALIZED. |
| Idempotency check | processed_events: eventId. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Modulith in CIS retries on non-2xx. ES must be idempotent. |

> **PENDING ESR/SCAFFOLD AMENDMENT:** CI_EXIT_RECOMMENDED is consumed by ES but is not yet registered in ESR v2.19 as a routed event to enforcement-svc. ESR and Routing Registry amendments are required before this handler is reachable in production. Until amended, this handler exists structurally but will not receive events. Agent must implement the handler; routing activation is a registry concern, not a code concern.

**Inbound payload (from ESR — pending registration):**

| Field name | Type | Required | Description |
|---|---|---|---|
| eventId | String (UUID) | Yes | Unique event identifier |
| cspId | String (UUID) | Yes | CSP for whom CI exit is recommended |
| interventionId | String (UUID) | Yes | CI intervention that led to exit recommendation |
| recommendedAt | Instant | Yes | Timestamp of recommendation |

**OS Signal → ESR Event → Handler mapping (CI_EXIT_RECOMMENDED):**

| OS Signal | ESR Event | ES Handler | State Effect |
|---|---|---|---|
| CI exhaustion criteria met (CIS) | CI_EXIT_RECOMMENDED | POST /enforcement/ci-exit-recommended | ciExitRecommended = true (flag only, no posture change) |

---

## §6 — Command Interface

> **AGENT RULE:** Implement only the commands listed. No additional endpoints. If a caller needs something not listed, flag it — do not build it.

| Command name | HTTP method + path | Caller | Input fields + types | Validation rules | Output / events published |
|---|---|---|---|---|---|
| NONE | — | — | — | — | ES has no external-facing commands. All inputs are internal event dispatches from other services. No API Gateway routes to enforcement-svc. |

> ES is a pure event-processing service. It consumes events from QS, DAS, CIS, and ACS. It emits events downstream to CS, DAS, and CIS. It has no direct CSP-facing or operator-facing command endpoints. All FPV triggers are system-originated, not externally commanded.

---

## §6B — Read Interface

> **AGENT RULE:** Read endpoints are query-only. They must NEVER mutate state, publish events, or trigger side effects. They read from the service's own PostgreSQL — no cross-service reads.

| Endpoint | HTTP method + path | Caller | Response payload | Notes |
|---|---|---|---|---|
| CSP Enforcement Posture | GET /enforcement/csp/{csp_id}/posture | Ops Admin via API Gateway | `{ data: { csp_id, enforcement_posture, active_violations: [], last_posture_change_at }, metadata: { data_freshness: "real-time", last_updated_at: <last ENFORCEMENT_POSTURE_UPDATED timestamp>, service: "enforcement-svc", version: "1.1" } }` | Current enforcement posture snapshot. No mutation. |
| CSP Enforcement History | GET /enforcement/csp/{csp_id}/history | Ops Admin via API Gateway | `{ data: [ { posture, changed_at, trigger_event_type, violation_code } ], metadata: { data_freshness: "real-time", last_updated_at: <last ENFORCEMENT_POSTURE_UPDATED timestamp>, service: "enforcement-svc", version: "1.1" } }` | Paginated (offset + limit, default limit 20). Historical posture transitions. No mutation. |

**Suppression:** Entire service is Ops-only. NO CSP App or Customer App endpoints. All read endpoints require Ops authorization via API Gateway.

**Authorization:** All read endpoints require valid Ops JWT/OAuth token from API Gateway. Unauthorized → 403.

**Error handling:**
- csp_id not found → 404 + LOG_CSP_NOT_FOUND.
- Invalid pagination params → 400 + LOG_INVALID_PAGINATION.

---

## §7 — Idempotency Rules

> **AGENT RULE:** Every endpoint must be idempotent. Spring Modulith retries incomplete events on restart. All three dimensions must be protected: state writes, event publications, external side effects.

| Operation | Idempotency key | Deduplication mechanism | Behavior on duplicate |
|---|---|---|---|
| Handle EVALUATION_CYCLE_CLOSED | eventId | processed_events table | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle QUAL_STATE_AT_RISK | eventId | processed_events table | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. |
| Handle QUAL_STATE_NON_COMPLIANT | eventId | processed_events table | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. |
| Handle QUAL_STATE_COMPLIANT | eventId | processed_events table | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. |
| Handle QUAL_STATE_RECOVERY | eventId | processed_events table | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. |
| Handle CI_RECOVERY_CONFIRMED | cspId + interventionId | processed_events table (composite key) | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. |
| Handle TELEMETRY_RELIABILITY_BREACH | eventId | processed_events table | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. |
| Handle LOW_CONVERSION_PATTERN_DETECTED | eventId | processed_events table | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. |
| Handle DECLINE_PATTERN | eventId | processed_events table | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. |
| Handle DEVICE_WRITE_OFF_CONFIRMED | eventId | processed_events table | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. |
| Handle CI_EXIT_RECOMMENDED | eventId | processed_events table | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. ciExitRecommended already true — no-op. |
| Publish ENFORCEMENT_POSTURE_UPDATED | cspId + postureChangedAt | processed_events before publishEvent() | Silently skip publication. LOG_DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish CAPABILITY_RESET_TRIGGERED | cspId + triggerSourceState + evaluationWindow | processed_events + ciInterventionActive flag | Skip if ciInterventionActive = true. LOG_DUPLICATE_CI_TRIGGER_SUPPRESSED. |
| Publish RESET_CLEARED | cspId + interventionId | processed_events before publishEvent() | Silently skip publication. LOG_DUPLICATE_RESET_CLEARED_SUPPRESSED. |
| Publish ES_HEALTHY_CYCLE_CONFIRMED | cycleId | processed_events before publishEvent() | Silently skip publication. LOG_DUPLICATE_HEALTH_SUPPRESSED. |

**Processed events table schema:**

| Field | Type | Purpose |
|---|---|---|
| event_id | UUID | Primary dedup key — Spring Modulith eventId |
| idempotency_key | String | Business-level dedup key (composite where needed) |
| handler_name | String | Which handler processed this event |
| processed_at | ISO-8601 UTC | Audit trail |

---

## §8 — Failure Handling

> **AGENT RULE:** Every failure path below must be implemented explicitly. "Log and continue" is not valid. Every failure produces either a state change + event publication, an HTTP error response, or an ops alert — as specified per row.

| Failure scenario | Failure type | State after failure | Event published (or NONE) | HTTP response code | Structured log code | Recovery path |
|---|---|---|---|---|---|---|
| Guard condition fails on performance state transition (wrong current state) | Domain | State unchanged | NONE | 200 (no-op acknowledged) | LOG_GUARD_VIOLATION_PERF | Event acknowledged. Current state persists. No retry needed — truth-derived. |
| Guard condition fails on integrity state transition (wrong current state) | Domain | State unchanged | NONE | 422 | LOG_GUARD_VIOLATION_INTEGRITY | Caller must correct. Log for investigation. |
| CI exhaustion gate blocks PRE_EXIT (ci_exit_recommended = false) | Domain | State unchanged (stays RESTRICTED) | NONE | 200 (acknowledged, gate blocked) | LOG_CI_GATE_BLOCKED | Normal — wait for CI_EXIT_RECOMMENDED from CIS via XS. |
| Recovery hold blocks escalation (recovery_hold = true) | Domain | State unchanged | NONE | 200 (acknowledged, held) | LOG_RECOVERY_HOLD_ACTIVE | Normal — wait for recovery to end (next quality state event). |
| FPV transition lacks EVS reference (missing determination_id) | Domain | State unchanged | NONE | 422 | LOG_EVS_COMPLIANCE_VIOLATION | Fix EVS integration. INV-ENF-17 requires determination_id. |
| Terminal integrity state (FPV_TERMINATED) receives new event | Domain | State unchanged | NONE | 200 (idempotent no-op) | LOG_TERMINAL_CSP_EVENT_DISCARDED | Normal — terminal CSPs receive no further integrity processing. |
| CSP not found in enforcement_postures | Domain | Auto-created with defaults (CLEAR/FPV_CLEAR) | NONE | 200 | LOG_CSP_INITIALIZED | Auto-create default row. Process event normally. |
| Evidence insufficient for FPV flag (single signal) | Domain | Evidence stored in enforcement_tracks. No state transition. | NONE | 200 | LOG_EVIDENCE_ACCUMULATED | Normal — evidence accumulates. EVS threshold check on each new signal. |
| Duplicate inbound event (same idempotency key) | Validation | State unchanged | NONE | 200 (idempotent) | LOG_DUPLICATE_EVENT_DISCARDED | None needed. |
| Invalid payload — required field missing | Validation | State unchanged | NONE | 400 | LOG_PAYLOAD_INVALID | Caller corrects payload. |
| Invalid enum value in payload | Validation | State unchanged | NONE | 400 | LOG_INVALID_ENUM_VALUE | Caller corrects payload. |
| FPV VIO type not recognized | Validation | State unchanged | NONE | 422 | LOG_INVALID_FPV_TRIGGER | VIO type must be VIO-01 through VIO-09 per EVS §4. |
| Unauthorized inbound call | Infrastructure | State unchanged | NONE | 403 | LOG_UNAUTHORIZED_INBOUND | Ops alert — routing registry misconfiguration or Permit.io issue. |
| Outbound dispatch to downstream fails | Infrastructure | State written. Event published. event_publication row incomplete. | Event published and persisted. | N/A — Modulith retries | LOG_DISPATCH_INCOMPLETE | Automatic: Modulith retries on restart. Alert fires if stuck beyond threshold. |
| State write fails (DB error) | Infrastructure | State unchanged. Transaction rolled back. event_publication row also rolled back. | NONE — rolled back atomically. | 500 | LOG_STATE_WRITE_FAILED | Caller retries. No orphaned events. |
| ES_HEALTHY_CYCLE_CONFIRMED emission fails | Infrastructure | State written (cycle processed). Health event missing. | Posture events published. Health event failed. | 200 (cycle processed) | LOG_HEALTH_EMISSION_FAILED | Ops alert (INV-ENF-16). CS flags POSTURE_UNVERIFIED. |
| P110 evaluation cycle closure timeout | Infrastructure | State unchanged | NONE — ops alert only | N/A (timer) | LOG_EVALUATION_CYCLE_OVERDUE | Ops investigates QS. No automatic action by ES. |
| CI_EXIT_RECOMMENDED for unknown CSP | Domain | Auto-created with defaults (CLEAR/FPV_CLEAR) + ciExitRecommended = true | NONE | 200 | LOG_CSP_INITIALIZED | Auto-create default row with ciExitRecommended = true. Normal — CIS may recommend exit before ES has seen quality events for this CSP. |
| PRE_EXIT guard not satisfied (ciExitRecommended = true but counter threshold not met) | Domain | State unchanged (stays RESTRICTED) | NONE | 200 (acknowledged, counter not yet met) | LOG_PRE_EXIT_COUNTER_NOT_MET | Normal — counter continues incrementing on subsequent NON_COMPLIANT events. PRE_EXIT transition will fire when both conditions are met simultaneously. |

---

## §9 — Persistence Model

> **AGENT RULE:** This service owns three distinct storage concerns. Never merge them. Each has a different mutability guarantee.

### 9.1 — State Store (mutable — owned by ES)

**Table: `enforcement_postures`** — one row per CSP

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| csp_id | UUID | Yes | No | Primary key |
| performance_state | VARCHAR(20) | Yes | Yes | CLEAR / PATTERN_WATCH / RESTRICTED / PRE_EXIT |
| integrity_state | VARCHAR(20) | Yes | Yes | FPV_CLEAR / FPV_FLAGGED / FPV_SUSPENDED / FPV_TERMINATED |
| resolved_posture | VARCHAR(20) | Yes | Yes | ACTIVE / RESTRICTED / SUSPENDED / TERMINATED |
| dominant_track | VARCHAR(15) | Yes | Yes | PERFORMANCE / INTEGRITY |
| consecutive_non_compliant_windows | INTEGER | Yes | Yes | E02/E03 counter. Default 0. |
| restricted_entry_window | INTEGER | No | Yes | Window count at RESTRICTED entry |
| recovery_hold | BOOLEAN | Yes | Yes | Recovery freeze flag. Default false. |
| ci_exit_recommended | BOOLEAN | Yes | Yes | CI gate for PRE_EXIT. Default false. |
| ci_intervention_active | BOOLEAN | Yes | Yes | Prevents duplicate CI triggers. Default false. |
| last_evaluation_cycle_id | VARCHAR(100) | No | Yes | Most recent cycle processed |
| fpv_event_id | UUID | No | Yes | Current FPV investigation reference |
| fpv_type | VARCHAR(30) | No | Yes | Damage classification enum |
| fpv_severity | VARCHAR(10) | No | Yes | WARNING / SERIOUS / CRITICAL |
| fpv_flagged_at | TIMESTAMP WITH TIME ZONE | No | Yes | FPV_FLAGGED entry time |
| fpv_determination_id | UUID | No | Yes | EVS audit package ref |
| fpv_appeal_status | VARCHAR(10) | No | Yes | NONE / PENDING / UPHELD / REVERSED |
| fpv_appeal_submitted_at | TIMESTAMP WITH TIME ZONE | No | Yes | Appeal submission time |
| previous_performance_state | VARCHAR(20) | No | Yes | Previous perf state for audit |
| previous_integrity_state | VARCHAR(20) | No | Yes | Previous integrity state for audit |
| previous_resolved_posture | VARCHAR(20) | No | Yes | Previous outward posture for delta detection |
| reason_code | VARCHAR(200) | No | Yes | Machine-readable reason |
| posture_changed_at | TIMESTAMP WITH TIME ZONE | No | Yes | Last posture change time |
| created_at | TIMESTAMP WITH TIME ZONE | Yes | No | Row creation |
| updated_at | TIMESTAMP WITH TIME ZONE | Yes | Yes | Last modification |

**Row-level audit trigger:** Yes — enforcement_postures is a state machine root entity per Backend Architecture v2.0 §4.2.

**Table: `enforcement_tracks`** — integrity evidence accumulation (append-only pattern log)

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| id | UUID | Yes | No | Primary key |
| csp_id | UUID | Yes | No | FK to enforcement_postures |
| track_type | VARCHAR(20) | Yes | No | TELEMETRY_BREACH / LOW_CONVERSION / DECLINE_PATTERN / DEVICE_WRITE_OFF |
| source_event_id | UUID | Yes | No | Original event that created this track entry |
| evidence_tier | VARCHAR(5) | No | No | A / B / C per EVS §5.1 |
| evidence_source | VARCHAR(100) | No | No | System subsystem that produced evidence (for EVS independence check) |
| pattern_data | JSONB | Yes | No | Event-specific pattern data (e.g., gap_count, conversion_rate, decline_count) |
| vio_type_candidates | VARCHAR(100) | No | No | Potential VIO types this evidence maps to (e.g., "VIO-03", "VIO-04,VIO-08") |
| recorded_at | TIMESTAMP WITH TIME ZONE | Yes | No | When recorded |
| evaluation_window | VARCHAR(100) | No | No | Window reference |

**Row-level audit trigger:** Yes — enforcement_tracks records integrity evidence per Scaffold v2.16 S05.

**Table: `enforcement_audit`** — explicit audit log for posture changes

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| id | UUID | Yes | No | Primary key |
| csp_id | UUID | Yes | No | CSP affected |
| track | VARCHAR(15) | Yes | No | PERFORMANCE / INTEGRITY |
| previous_state | VARCHAR(20) | Yes | No | State before change |
| new_state | VARCHAR(20) | Yes | No | State after change |
| trigger_event_id | UUID | Yes | No | eventId of the inbound event that caused this change |
| trigger_event_type | VARCHAR(100) | Yes | No | Event type name |
| reason_code | VARCHAR(200) | No | No | Machine-readable reason |
| changed_at | TIMESTAMP WITH TIME ZONE | Yes | No | When change occurred |

**Row-level audit trigger:** No — this table IS the audit log (append-only).

### 9.2 — Event Publication (Spring Modulith managed)

| Table | Purpose | Managed by |
|---|---|---|
| `event_publication` | Active outbox. Rows INSERT on publishEvent(), marked complete after HttpRoutingPublisher dispatches successfully. Incomplete rows retried on restart. | Spring Modulith — auto-created |
| `event_publication_archive` | Completed events preserved for Fivetran CDC sync to Snowflake. Rows purged after retention (default 7 days) once sync confirmed. | Spring Modulith + scheduled cleanup |

**Event payload envelope — all domain events carry these six fields (enforced by DomainEvent interface):**

| Field | Type | Required | Description |
|---|---|---|---|
| eventId | String (UUID) | Yes | Unique event identifier. Idempotency anchor for downstream. |
| aggregateType | String | Yes | "CSP" or "System" |
| actor | String | Yes | Who/what triggered — propagated from causation event source service or "enforcement-svc" / "scheduler". Actor propagation rule: if this event is caused by an inbound event (causationId non-null), propagate actor from causation event unless ES is the primary actor. |
| correlationId | String | Yes | Micrometer traceId via MDC |
| causationId | String | No | eventId of inbound event that caused this publication. Null if root event. |
| occurredAt | Instant | Yes | Publication timestamp |

### 9.3 — Idempotency Store

`processed_events` table — see §7. Created via Flyway migration.

### 9.4 — Flyway Migration Sequence

| Migration | Purpose | SQL file name |
|---|---|---|
| V1 | Audit trigger function (shared) | V1__create_audit_function.sql |
| V2 | Domain tables: enforcement_postures, enforcement_tracks, enforcement_audit | V2__create_domain_tables.sql |
| V3 | Audit tables + triggers for enforcement_postures, enforcement_tracks | V3__create_audit_tables.sql |
| V4 | processed_events table + indexes | V4__create_processed_events.sql |
| V5 | Indexes on domain tables: enforcement_postures(csp_id), enforcement_tracks(csp_id, track_type), enforcement_audit(csp_id, changed_at) | V5__create_indexes.sql |
| V6 | Enum types: performance_state_enum, integrity_state_enum, resolved_posture_enum, dominant_track_enum, fpv_type_enum, fpv_severity_enum, fpv_appeal_status_enum, track_type_enum | V6__create_enum_types.sql |

**Modulith-managed tables (no Flyway — auto-created by Spring Modulith):**
- `event_publication`
- `event_publication_archive`

---

## §10 — Recovery Behavior

### 10.1 — Automatic Recovery (No Human Intervention)

| Scenario | What happens | Agent action required |
|---|---|---|
| ES outbound dispatch fails (downstream unreachable) | Spring Modulith marks event_publication row incomplete. On restart, Modulith re-triggers HttpRoutingPublisher for incomplete rows. | **None.** `spring.modulith.events.republish-outstanding-events-on-restart: true`. |
| ES crashes mid-transaction | PostgreSQL rolls back. State write and event_publication row atomically undone. No orphaned events. | **None.** |
| ES restarts with pending dispatches | Modulith scans event_publication on startup for incomplete rows and retries. | **None.** |
| ES receives duplicate HTTP dispatch (Modulith retry from upstream) | processed_events idempotency check prevents duplicate state write. Returns 200. | **§7 idempotency implementation required.** |

### 10.2 — State Reconstruction (Ops Runbook — Not Automated Code)

| Scenario | Recovery path |
|---|---|
| State store corruption or data loss | **Primary:** PostgreSQL PITR — restore RDS instance to point-in-time before corruption. |
| Beyond PITR window | **Secondary:** Re-dispatch events from Snowflake. All events ES ever received exist in Snowflake (synced from publishing services' event_publication_archive). Ops script reads and re-dispatches as HTTP calls to ES endpoints. Idempotency in §7 ensures safe re-dispatch. |

> **AGENT RULE:** Do not build a custom replay engine. Do not build event log reconstruction logic. The processed_events check in §7 and the idempotency behavior in §5 are sufficient for safe re-dispatch. Recovery beyond that is an ops concern.

### 10.3 — Partition Key

| Field | Value |
|---|---|
| Partition key | csp_id — the entity whose posture must never have concurrent conflicting writes |
| Ordering key within partition | occurredAt — events for the same csp_id ordered by this field in Snowflake |

---

## §11 — Conformance Test Specification

### 11.1 — State machine tests

**Performance Track:**

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-01 | CLEAR -> PATTERN_WATCH on AT_RISK | POST /enforcement/quality-at-risk for CSP in CLEAR | performance_state = PATTERN_WATCH. No ENFORCEMENT_POSTURE_UPDATED (resolved posture still ACTIVE). | INV-ENF-01, E01=1 |
| T-02 | PATTERN_WATCH -> RESTRICTED after P06 NON_COMPLIANT windows | Send P06 consecutive QUAL_STATE_NON_COMPLIANT events to CSP in PATTERN_WATCH | performance_state = RESTRICTED. ENFORCEMENT_POSTURE_UPDATED emitted with postureState=RESTRICTED, dominantTrack=PERFORMANCE, postureChangedAt set. | INV-ENF-07, PT-2 |
| T-03 | PATTERN_WATCH -> CLEAR on COMPLIANT | POST /enforcement/quality-compliant for CSP in PATTERN_WATCH | performance_state = CLEAR. consecutiveNonCompliantWindows = 0. Resolved posture = ACTIVE. No ENFORCEMENT_POSTURE_UPDATED (posture was already ACTIVE). | INV-ENF-06, E07, PT-3 |
| T-04 | RESTRICTED -> PRE_EXIT after P07 additional windows + CI gate | Send P07 additional NON_COMPLIANT events after RESTRICTED entry + CI_EXIT_RECOMMENDED received | performance_state = PRE_EXIT. Posture remains RESTRICTED outward. | INV-ENF-15, PT-4 |
| T-05 | RESTRICTED -> PRE_EXIT blocked without CI_EXIT_RECOMMENDED | Send sufficient NON_COMPLIANT events, ci_exit_recommended=false | performance_state stays RESTRICTED. LOG_CI_GATE_BLOCKED. No PRE_EXIT. | INV-ENF-15 |
| T-06 | RESTRICTED -> CLEAR on COMPLIANT | POST /enforcement/quality-compliant for CSP in RESTRICTED | performance_state = CLEAR. Full reset. ENFORCEMENT_POSTURE_UPDATED with postureState=ACTIVE. | INV-ENF-06, PT-5 |
| T-07 | PRE_EXIT -> CLEAR on COMPLIANT | POST /enforcement/quality-compliant for CSP in PRE_EXIT | performance_state = CLEAR. Full reset. ENFORCEMENT_POSTURE_UPDATED with postureState=ACTIVE. ENFORCE_TRIGGER_RESTRICTION_LIFTED + ENFORCE_TRIGGER_PRE_EXIT_RESOLVED_VIABLE emitted internally. | INV-ENF-06, PT-6 |
| T-08 | Recovery hold blocks escalation | QUAL_STATE_RECOVERY then QUAL_STATE_NON_COMPLIANT | On RECOVERY: recovery_hold = true. On subsequent NON_COMPLIANT: recovery_hold cleared, counter resets to 0, then incremented to 1. No escalation from single window. | INV-ENF-05, E06 |
| T-09 | Counter resets on COMPLIANT | CSP in PATTERN_WATCH with counter=2, then COMPLIANT | consecutiveNonCompliantWindows = 0. performance_state = CLEAR. | INV-ENF-06, Counter Reset Rules |
| T-10 | Counter freezes on RECOVERY | CSP in PATTERN_WATCH with counter=2, then RECOVERY | Counter stays at 2 during RECOVERY (no increment). recovery_hold = true. | INV-ENF-05, Counter Reset Rules |
| T-11 | PRE_EXIT persists through RECOVERY | CSP in PRE_EXIT, then RECOVERY | performance_state stays PRE_EXIT. recovery_hold = true. B1 assessment continues. | INV-ENF-05, OS §6.1 |
| T-12 | NON_COMPLIANT for CLEAR CSP escalates through PATTERN_WATCH | CSP in CLEAR receives NON_COMPLIANT | First transitions to PATTERN_WATCH (defensive), then increments counter. | PT-2 defensive path |

**Integrity Track:**

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-13 | FPV_CLEAR -> FPV_FLAGGED on sufficient evidence | Multiple integrity signals meeting EVS threshold for a VIO type | integrity_state = FPV_FLAGGED. ENFORCEMENT_POSTURE_UPDATED if posture changes. dominantTrack = INTEGRITY (P15 bypassed by downstream). | INV-ENF-17, IT-1 |
| T-14 | FPV_FLAGGED -> FPV_SUSPENDED on EVS confirmation | EVS FPV_CONFIRMED determination with determination_id | integrity_state = FPV_SUSPENDED. ENFORCEMENT_POSTURE_UPDATED with SUSPENDED, dominantTrack=INTEGRITY. | INV-ENF-09, IT-2 |
| T-15 | FPV_FLAGGED -> FPV_CLEAR on NOT_CONFIRMED | P162 evidence window expires, evidence insufficient | integrity_state = FPV_CLEAR. Posture reverts per precedence. | INV-ENF-17, IT-3 |
| T-16 | FPV_SUSPENDED -> FPV_TERMINATED on CRITICAL severity | Severity = CRITICAL (VIO-04 or VIO-08) | integrity_state = FPV_TERMINATED. ENFORCEMENT_POSTURE_UPDATED with TERMINATED. | INV-ENF-08, IT-4 |
| T-17 | FPV_TERMINATED rejects all transitions | Any event for TERMINATED CSP (integrity track) | Return 200. integrity_state unchanged. LOG_TERMINAL_CSP_EVENT_DISCARDED or LOG_TERMINAL_INTEGRITY_VIOLATION. | INV-ENF-08 |
| T-18 | FPV_SUSPENDED -> FPV_CLEAR on appeal reversal | Appeal with new evidence reverses FPV_CONFIRMED | integrity_state = FPV_CLEAR. Posture reverts per precedence. fpv_appeal_status = REVERSED. | INV-ENF-17, IT-5 |
| T-19 | FPV_FLAGGED -> FPV_SUSPENDED on P08 timer expiry (E05=true) | Timer fires after P08 days with E05=true, CSP still FPV_FLAGGED | integrity_state = FPV_SUSPENDED. Auto-escalation. | IT-2 timer path |
| T-20 | Integrity supersedes performance | CSP in RESTRICTED (perf) + FPV_SUSPENDED (integrity) | Resolved posture = SUSPENDED. dominantTrack = INTEGRITY. Single ENFORCEMENT_POSTURE_UPDATED. | INV-ENF-09, INV-ENF-10 |

**Cross-track and CI:**

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-21 | CAPABILITY_RESET_TRIGGERED emitted on CI trigger condition | AT_RISK persistent for >= P101 cycles, ci_intervention_active = false | CAPABILITY_RESET_TRIGGERED published to CIS. ci_intervention_active = true. | §3.2 CI trigger rule |
| T-22 | Duplicate CAPABILITY_RESET_TRIGGERED suppressed | AT_RISK persistent again while ci_intervention_active = true | No duplicate CAPABILITY_RESET_TRIGGERED. LOG_CI_ALREADY_ACTIVE. | §3.2 CI trigger rule |
| T-23 | CI_RECOVERY_CONFIRMED -> RESET_CLEARED | CI_RECOVERY_CONFIRMED received with interventionId | RESET_CLEARED emitted. ci_intervention_active = false. ci_exit_recommended = false. | CIS-ESR-01 |
| T-24 | Duplicate CI_RECOVERY_CONFIRMED idempotent | Same interventionId twice | Second: return 200. No duplicate RESET_CLEARED. | §7 |
| T-25 | ES_HEALTHY_CYCLE_CONFIRMED emitted per cycle | EVALUATION_CYCLE_CLOSED received | ES_HEALTHY_CYCLE_CONFIRMED emitted with cycleId matching input. | INV-ENF-16 |

**CI_EXIT_RECOMMENDED state machine tests:**

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-31 | CI_EXIT_RECOMMENDED sets flag only — no posture change | POST /enforcement/ci-exit-recommended for CSP in RESTRICTED | ciExitRecommended = true. performance_state remains RESTRICTED. No ENFORCEMENT_POSTURE_UPDATED emitted. Resolved posture unchanged. | INV-ENF-15, FIX-01 |
| T-32 | CI_EXIT_RECOMMENDED + sufficient counter triggers PRE_EXIT | CSP in RESTRICTED with consecutiveNonCompliantWindows >= restrictedEntryWindow + P07, then CI_EXIT_RECOMMENDED received, then next QUAL_STATE_NON_COMPLIANT | On CI_EXIT_RECOMMENDED: ciExitRecommended = true, no transition. On next NON_COMPLIANT: PT-4 evaluates, both conditions met (ciExitRecommended AND counter), performance_state → PRE_EXIT. | INV-ENF-15, PT-4 |
| T-33 | CI_EXIT_RECOMMENDED cleared on CI_RECOVERY_CONFIRMED | CI_EXIT_RECOMMENDED sets flag, then CI_RECOVERY_CONFIRMED received | ciExitRecommended = false after CI_RECOVERY_CONFIRMED. PRE_EXIT gate re-locked. | §5 CI_RECOVERY_CONFIRMED action |

**CI_EXIT_RECOMMENDED event consumption tests:**

| # | Test description | Input | Expected result | Rule tested |
|---|---|---|---|---|
| E-08 | CI_EXIT_RECOMMENDED idempotent — duplicate eventId | POST /enforcement/ci-exit-recommended with same eventId twice | Second: 200, no state change, LOG_DUPLICATE_EVENT_DISCARDED. | §7 idempotency |
| E-09 | CI_EXIT_RECOMMENDED for unknown CSP auto-creates row | POST /enforcement/ci-exit-recommended for non-existent cspId | New enforcement_postures row created with defaults + ciExitRecommended = true. Return 200. LOG_CSP_INITIALIZED. | §8 failure handling |

**Precedence tests:**

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-26 | Performance escalation during FPV_FLAGGED | CSP in FPV_FLAGGED + PATTERN_WATCH -> RESTRICTED | ENFORCEMENT_POSTURE_UPDATED emitted with RESTRICTED (FPV_FLAGGED does not override performance escalation). | Precedence rule §3.2 |
| T-27 | FPV_SUSPENDED overrides any performance state | CSP in PRE_EXIT + FPV_SUSPENDED | posture = SUSPENDED, dominantTrack = INTEGRITY. | INV-ENF-09 |
| T-28 | FPV cleared while performance RESTRICTED | CSP in RESTRICTED + FPV_CLEAR (after suspension lifted) | posture = RESTRICTED, dominantTrack = PERFORMANCE. | Precedence rule §3.2 |

**Timer + event race tests:**

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-29 | FPV investigation timer fires after FPV already cleared | Timer fires for CSP no longer in FPV_FLAGGED (resolved to FPV_CLEAR) | Timer is no-op. LOG_TIMER_STALE_SKIP. No state change. | §2C timer guard |
| T-30 | FPV evidence timer fires after suspension | Timer fires for CSP already in FPV_SUSPENDED | Timer is no-op. LOG_TIMER_STALE_SKIP. No state change. | §2C timer guard |

### 11.2 — Event emission tests

| # | Test description | Input | Expected result | Rule tested |
|---|---|---|---|---|
| E-01 | Duplicate inbound event — same eventId | POST with same event payload twice | Second: 200, no state change, no event, LOG_DUPLICATE_EVENT_DISCARDED | §7 idempotency |
| E-02 | ENFORCEMENT_POSTURE_UPDATED payload matches ESR | Trigger posture change | Payload has exactly: eventId, aggregateType, cspId, postureState, dominantTrack, reasonCode, postureChangedAt, priorPostureState, actor, correlationId, causationId, occurredAt. No delayUntil field — downstream consumers compute delay from postureChangedAt + P15. No extra fields. | §4 emission rules |
| E-03 | publishEvent() inside @Transactional | Trigger posture change | event_publication row and state row in same transaction | §4 emit timing |
| E-04 | ENFORCE_TRIGGER_* not dispatched externally | Trigger RESTRICTED transition | ENFORCE_TRIGGER_RESTRICTION exists in audit. HttpRoutingPublisher dispatch log has NO ENFORCE_TRIGGER_* entries. | §4 INTERNAL classification |
| E-05 | No ENFORCEMENT_POSTURE_UPDATED when posture unchanged | QUAL_STATE_AT_RISK for CLEAR -> PATTERN_WATCH (resolved posture still ACTIVE) | No ENFORCEMENT_POSTURE_UPDATED emitted. Only internal state change. | §3.2 precedence |
| E-06 | Performance-track posture changes carry postureChangedAt + dominantTrack=PERFORMANCE | PATTERN_WATCH -> RESTRICTED triggers posture change | postureChangedAt is non-null. dominantTrack = PERFORMANCE. Downstream computes delay as postureChangedAt + P15. No delayUntil field in payload. | INV-ENF-02 |
| E-07 | Integrity-track posture changes carry dominantTrack=INTEGRITY (P15 bypassed) | FPV_FLAGGED -> FPV_SUSPENDED triggers posture change | dominantTrack = INTEGRITY. Downstream processes immediately (P15 bypass). No delayUntil field in payload. | INV-ENF-02 |

### 11.3 — Idempotency test

| Field | Value |
|---|---|
| Test | Re-dispatch the same inbound event twice to each of the 10 endpoints in §5 |
| Assertion | Second dispatch: HTTP 200 returned. State unchanged from first dispatch. No additional event published. LOG_DUPLICATE_EVENT_DISCARDED logged. |
| Why | Modulith retries automatically. Every endpoint receives duplicates in production. |

### 11.4 — Boundary violation tests

| # | Test description | Expected result | Prohibition tested (§2) |
|---|---|---|---|
| B-01 | Attempt direct JDBC to another service's database | Fails — RDS security groups block connection | §2 — no cross-DB access |
| B-02 | Attempt direct RestClient call bypassing HttpRoutingPublisher | ServiceAuthorizationFilter returns 403 on receiving service | §2 — no direct HTTP |
| B-03 | Attempt to publish QUAL_STATE_AT_RISK (not owned by ES) | Event Authority guard rejects + LOG_EVENT_AUTHORITY_VIOLATION | §2 — event authority |
| B-04 | Attempt publishEvent() outside @Transactional | Spring Modulith throws ApplicationEventPublicationException | §2 — transactional publication |
| B-05 | COMPLAINT_VOLUME_ANOMALY_FLAG routed to ES | No endpoint exists. 404 returned. LOG_UNLISTED_EVENT_RECEIVED. | INV-ENF-18 |
| B-06 | Any SRS event routed to ES | No endpoint exists. 404 returned. LOG_UNLISTED_EVENT_RECEIVED. | RR-06 firewall |
| B-07 | ES attempts to emit SYSTEM_DEACTIVATION | Event Authority guard rejects + LOG_EVENT_AUTHORITY_VIOLATION | WA-03 |

### 11.5 — Schema invention tests

| # | Test description | Expected result |
|---|---|---|
| S-01 | State store contains no fields beyond §9.1 (enforcement_postures: 24 fields, enforcement_tracks: 10 fields, enforcement_audit: 9 fields) | Schema diff = zero unlisted fields |
| S-02 | Service publishes no events beyond §4 (4 CANONICAL + 9 ENFORCE_TRIGGER_* INTERNAL) | Event registry diff = zero unlisted events |
| S-03 | Service exposes no endpoints beyond §5 (11 inbound) and §6 (NONE) | API surface diff = zero unlisted endpoints |
| S-04 | State machine contains no states beyond §3.1 (4 performance + 4 integrity + 4 resolved posture) | State enum diff = zero unlisted states |
| S-05 | Service handles no inbound events beyond §5 and §2C (11 HTTP events + 4 timers + 9 self-consumed) | Endpoint mapping diff = zero unlisted handlers |
| S-06 | Dependency graph contains no dependencies beyond §2B | Dependency diff = zero unlisted dependencies |
| S-07 | Event authority validation: ES emits only ENFORCEMENT_POSTURE_UPDATED, CAPABILITY_RESET_TRIGGERED, RESET_CLEARED, ES_HEALTHY_CYCLE_CONFIRMED per ESR v2.19 | Emitter match = 100%. Zero authority violations. |
| S-08 | Replay safety: all 4 CANONICAL events are REPLAY-SAFE. All 9 ENFORCE_TRIGGER_* are REPLAY-SAFE (INTERNAL). | Classification coverage = 100%. No unclassified events. |
| S-09 | Internal event isolation: no ENFORCE_TRIGGER_* appears in HttpRoutingPublisher config or routing registry | Internal event leak = zero. |
| S-10 | Parameter access: ES reads only P06, P07, P08, P15, P101 (ext), P108 (ext), P110 (ext), P162, P163, E01, E05, E06, E07 | Config access diff = zero unlisted parameters. |

### 11.6 — Authorization tests

| # | Test description | Expected result |
|---|---|---|
| A-01 | Inbound HTTP from unauthorized service (not quality-svc, allocation-svc, intervention-svc, or custody-svc as appropriate) | ServiceAuthorizationFilter returns 403. LOG_UNAUTHORIZED_INBOUND. |
| A-02 | Inbound HTTP with missing X-Source-Service header | 403. |
| A-03 | Inbound HTTP from authorized service for correct endpoint (e.g., quality-svc -> /enforcement/quality-at-risk) | Handler executes normally. |
| A-04 | Authorized service sends event not mapped to any ES endpoint | 404. LOG_UNLISTED_EVENT_RECEIVED with caller, endpoint, and event type. |

### 11.7 — Cross-Service Chain Integration Tests

| Chain # | Chain Name | Test Cases | This Service's Role |
|---|---|---|---|
| Chain 4 | Quality -> Enforcement -> Compensation -> Payment | 4.1-4.3 | Consumes QS quality state events (QUAL_STATE_AT_RISK, NON_COMPLIANT, COMPLIANT, RECOVERY, EVALUATION_CYCLE_CLOSED), computes posture, emits ENFORCEMENT_POSTURE_UPDATED + ES_HEALTHY_CYCLE_CONFIRMED to CS |
| Chain 5 | Enforcement -> CI -> Enforcement (CI lifecycle) | 5.1-5.3 | Emits CAPABILITY_RESET_TRIGGERED to CIS, consumes CI_RECOVERY_CONFIRMED, emits RESET_CLEARED |
| Chain 7 | Enforcement -> Exit (B2 integrity exit) | 7.1-7.2 | Emits ENFORCEMENT_POSTURE_UPDATED with postureState=TERMINATED (FPV_TERMINATED). XS consumes for B2 exit trigger. |

**Reference document:** Chain Integration Test Spec v2.0 (Comprehensive)

### 11.8 — Adversarial Scenario Tests

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|---|---|---|---|
| ADV-ES-01 | QUAL_STATE_AT_RISK and QUAL_STATE_NON_COMPLIANT arrive in rapid succession for same CSP — double posture escalation risk | First event (AT_RISK) transitions performance_state to PATTERN_WATCH and emits ENFORCEMENT_POSTURE_UPDATED. Second event (NON_COMPLIANT) arrives milliseconds later. Handler acquires row-level lock on csp_id, reads current state (now PATTERN_WATCH), evaluates transition PT-2 (PATTERN_WATCH -> RESTRICTED) based on consecutive_non_compliant_windows counter. Each event is processed serially per csp_id. No double-skip escalation. Counter increments exactly once per NON_COMPLIANT event (INV-ENF-07). | INV-ENF-07 (counts Quality evaluation windows, not independent time — counter increments only inside QS event handlers), INV-ENF-10 (single posture_state after precedence resolution — one ENFORCEMENT_POSTURE_UPDATED per posture change per CSP per transaction) | 1. Send QUAL_STATE_AT_RISK for CSP-X. Verify state = PATTERN_WATCH, one ENFORCEMENT_POSTURE_UPDATED emitted. 2. Send QUAL_STATE_NON_COMPLIANT for CSP-X within 50ms. Verify state = RESTRICTED (if counter threshold met) or stays PATTERN_WATCH (if counter below threshold). Verify exactly one additional ENFORCEMENT_POSTURE_UPDATED emitted (not two). 3. Verify consecutive_non_compliant_windows incremented by exactly 1 (not 2). 4. Verify no `ERR_ENF_DUPLICATE_POSTURE` logged. |
| ADV-ES-02 | DEVICE_WRITE_OFF_CONFIRMED arrives for CSP with no prior integrity pattern — evidence without context | Event is consumed by integrity track handler. ES stores evidence in enforcement_tracks with evidence_tier = Tier A, evidence_source = ASSET_CUSTODY per §5 mapping. EVS evaluation runs: single Tier A signal does not meet EVS §6 threshold (>= 2 independent Tier A OR 1A+1B required). No FPV flagging occurs. Evidence is persisted for future accumulation but no state transition fires. integrity_state remains FPV_CLEAR. | INV-ENF-17 (FPV determination must reference EVS evaluation — no flagging without threshold met), INV-ENF-04 (performance and integrity tracks never merge — write-off evidence cannot leak into performance track) | 1. Create CSP-Y with integrity_state = FPV_CLEAR and no prior entries in enforcement_tracks. 2. Send DEVICE_WRITE_OFF_CONFIRMED for CSP-Y. 3. Verify enforcement_tracks row created with evidence_tier = TIER_A, evidence_source = ASSET_CUSTODY. 4. Verify integrity_state remains FPV_CLEAR (no transition). 5. Verify no ENFORCEMENT_POSTURE_UPDATED emitted for integrity track. 6. Verify performance_state unchanged (track separation). 7. Send a second independent Tier A signal from different subsystem. Verify FPV_FLAGGED triggers only now. |
| ADV-ES-03 | CI_RECOVERY_CONFIRMED arrives but ES already transitioned posture to FPV_TERMINATED — stale recovery signal | CI_RECOVERY_CONFIRMED is consumed by the ci-recovery-confirmed handler. Handler reads current integrity_state for csp_id. Finds FPV_TERMINATED. INV-ENF-08 guard fires: FPV_TERMINATED is irreversible, all transitions rejected. Handler returns 200 (idempotent no-op for terminal CSP). Logs LOG_TERMINAL_INTEGRITY_VIOLATION. No RESET_CLEARED emitted. No posture change. No event published. | INV-ENF-08 (FPV TERMINATED is irreversible — called before every integrity_state write, rejects all transitions if current state = FPV_TERMINATED), INV-ENF-09 (integrity consequences supersede performance — TERMINATED posture cannot be overridden by any recovery signal) | 1. Set CSP-Z to integrity_state = FPV_TERMINATED. 2. Send CI_RECOVERY_CONFIRMED for CSP-Z. 3. Verify HTTP 200 returned (no error, event acknowledged). 4. Verify integrity_state remains FPV_TERMINATED. 5. Verify no RESET_CLEARED emitted. 6. Verify no ENFORCEMENT_POSTURE_UPDATED emitted. 7. Verify LOG_TERMINAL_INTEGRITY_VIOLATION logged with csp_id and event_id. 8. Verify enforcement_audit row records the rejected recovery attempt. |

### 11.8b — Cross-Verifier Adversarial Scenarios

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|----------|-------------|-------------------------------|-------------------|
| ADV-ES-CV-01 | QUAL_STATE_RECOVERY arrives but ES already issued CAPABILITY_RESET_TRIGGERED — recovery during active intervention | CSP-X is in performance_state = RESTRICTED (P06 threshold met). ES has emitted CAPABILITY_RESET_TRIGGERED to CIS (ci_intervention_active = true). CIS begins capability intervention. Before CIS completes, QS emits QUAL_STATE_RECOVERY for CSP-X (all domains return to COMPLIANT thresholds during the evaluation window). ES receives QUAL_STATE_RECOVERY. Per PT-7: recovery_hold = true, counter frozen, no escalation. But CAPABILITY_RESET_TRIGGERED is already in flight at CIS. CIS is executing an intervention plan for a CSP that is now recovering. If ES clears the posture (auto-clear on COMPLIANT), CIS is intervening on a CSP that no longer needs intervention. If CIS completes and sends CI_RECOVERY_CONFIRMED, ES clears to CLEAR — but was the intervention necessary? | **INV-ENF-05 (Recovery freeze):** `guardRecoveryFreeze()` sets recovery_hold = true. No escalation. No counter increment. Performance state remains RESTRICTED (no rollback — recovery hold freezes, does not reverse). CIS intervention continues independently — ES does not recall CAPABILITY_RESET_TRIGGERED. **INV-ENF-06 (Auto-clear on COMPLIANT):** If QS subsequently emits QUAL_STATE_COMPLIANT (after sustained recovery), `guardAutoClear()` transitions performance_state to CLEAR, resets counter to zero. ci_intervention_active is NOT cleared by COMPLIANT — only by CI_RECOVERY_CONFIRMED or CI_TERMINATED_BY_EXIT. CIS intervention lifecycle is independent of performance state changes. **INV-ENF-04 (Track separation):** Performance track recovery does not affect integrity track. CIS may be working on both tracks — independence preserved. | (1) Set CSP-X to performance_state = RESTRICTED, ci_intervention_active = true. (2) Send QUAL_STATE_RECOVERY. Assert: recovery_hold = true, performance_state remains RESTRICTED (not rolled back to CLEAR), counter frozen. (3) Assert: no new ENFORCEMENT_POSTURE_UPDATED emitted (resolved posture = RESTRICTED unchanged). (4) Assert: ci_intervention_active remains true (ES does not cancel CIS intervention). (5) Send QUAL_STATE_COMPLIANT. Assert: performance_state -> CLEAR, counter reset to 0, recovery_hold = false. (6) Assert: ENFORCEMENT_POSTURE_UPDATED emitted with posture = ACTIVE (RESTRICTED -> ACTIVE change). (7) Assert: ci_intervention_active STILL true (cleared only by CI_RECOVERY_CONFIRMED). (8) Send CI_RECOVERY_CONFIRMED. Assert: ci_intervention_active = false, RESET_CLEARED emitted. No state conflict. |
| ADV-ES-CV-02 | Two different integrity evidence types (TELEMETRY_RELIABILITY_BREACH + DEVICE_WRITE_OFF_CONFIRMED) arrive simultaneously for same CSP — dual evidence accumulation triggering FPV | CSP-Y has integrity_state = FPV_CLEAR with no prior evidence. TELEMETRY_RELIABILITY_BREACH arrives (evidence_tier = TIER_A, evidence_source = TELEMETRY per §5 mapping). Simultaneously, DEVICE_WRITE_OFF_CONFIRMED arrives (evidence_tier = TIER_A, evidence_source = ASSET_CUSTODY per §5 mapping). Both events partition on csp_id and are processed sequentially. First event: stores evidence in enforcement_tracks, evaluates EVS threshold (1 Tier A signal — insufficient, requires >= 2 independent Tier A from different subsystems). integrity_state remains FPV_CLEAR. Second event: stores evidence, evaluates EVS threshold again. Now 2 independent Tier A signals exist from different evidence_sources (TELEMETRY + ASSET_CUSTODY). EVS §6.1 independence rule: signals from different subsystems = independent. Threshold met. IT-1 fires: FPV_CLEAR -> FPV_FLAGGED. The risk: if both events process in the same transaction and only one evidence row is visible, the threshold check after the second event might see only 1 signal (its own) and miss the first. | **INV-ENF-17 (FPV Is EVS-Governed):** `guardEvsCompliance()` evaluates accumulated evidence per EVS §6 rules. Each evidence signal is persisted in enforcement_tracks in its own @Transactional boundary. The second event reads enforcement_tracks and sees the first event's evidence (committed before the second event's handler runs — sequential processing per csp_id partition key). **§5 action-on-receipt:** Each integrity signal handler follows the pattern: (1) store evidence, (2) evaluate EVS threshold against ALL accumulated evidence for csp_id, (3) transition if threshold met. The sequential guarantee from partition key ordering ensures the second handler sees the first handler's committed evidence. **INV-ENF-04 (Track separation):** Both signals affect integrity track only. Performance track is not touched. No cross-track pollution. | (1) Create CSP-Y with integrity_state = FPV_CLEAR, no entries in enforcement_tracks. (2) Send TELEMETRY_RELIABILITY_BREACH and DEVICE_WRITE_OFF_CONFIRMED concurrently for CSP-Y. (3) Assert: first event processes, enforcement_tracks row created (TIER_A, TELEMETRY), EVS threshold not met (1 signal), integrity_state remains FPV_CLEAR. (4) Assert: second event processes, enforcement_tracks row created (TIER_A, ASSET_CUSTODY), EVS threshold evaluated with 2 accumulated signals from different subsystems — threshold met (>= 2 independent Tier A). (5) Assert: IT-1 fires, integrity_state -> FPV_FLAGGED. (6) Assert: ENFORCEMENT_POSTURE_UPDATED emitted (posture change depends on performance_state — if CLEAR, resolved posture goes from ACTIVE to RESTRICTED per precedence rule #3 with FPV_FLAGGED). (7) Assert: fpvEventId set, fpvFlaggedAt recorded, determination pending. (8) Assert: performance_state unchanged (track separation). |
| ADV-ES-CV-03 | ENFORCEMENT_POSTURE_UPDATED(TERMINATED) already emitted but QUAL_STATE_COMPLIANT arrives — compliant quality signal after terminal enforcement | CSP-Z has integrity_state = FPV_TERMINATED, performance_state = PRE_EXIT, resolved posture = TERMINATED. ENFORCEMENT_POSTURE_UPDATED(TERMINATED) has been emitted. XS has received it and initiated B2 exit. QS, unaware of enforcement state (QS produces quality truth independently), evaluates CSP-Z's next evaluation window and finds all domains COMPLIANT. QS emits QUAL_STATE_COMPLIANT for CSP-Z. ES receives QUAL_STATE_COMPLIANT. Performance track handler fires PT-6 (PRE_EXIT -> CLEAR): performance_state transitions to CLEAR, counter resets. But the resolved posture remains TERMINATED because integrity_state = FPV_TERMINATED supersedes all performance states (precedence rule #1). If ES emits a new ENFORCEMENT_POSTURE_UPDATED, the resolved posture is still TERMINATED — delta detection finds no change, so no event is emitted. The CSP is quality-compliant but permanently terminated. | **INV-ENF-08 (FPV TERMINATED is irreversible):** `guardTerminalIntegrity()` prevents any integrity_state transition from FPV_TERMINATED. The performance track can still change (it is independent per INV-ENF-04), but the resolved posture is permanently TERMINATED per precedence rule #1. **INV-ENF-09 (Integrity supersedes performance):** Even though performance_state = CLEAR, resolved posture = TERMINATED because integrity_state = FPV_TERMINATED. The precedence resolution function always checks integrity first. **INV-ENF-10 (Single posture after precedence):** Only one ENFORCEMENT_POSTURE_UPDATED per posture CHANGE. Since resolved posture remains TERMINATED (no change), no new event is emitted. Delta detection (previousResolvedPosture == resolvedPosture) suppresses duplicate emission. The performance state change is recorded internally (audit trail) but produces no external signal. | (1) Set CSP-Z: integrity_state = FPV_TERMINATED, performance_state = PRE_EXIT, resolved posture = TERMINATED. (2) Send QUAL_STATE_COMPLIANT for CSP-Z. (3) Assert: PT-6 fires, performance_state -> CLEAR, counter reset to 0, recovery_hold = false. (4) Assert: resolved posture recomputed: integrity_state = FPV_TERMINATED -> posture = TERMINATED (precedence rule #1). (5) Assert: previousResolvedPosture = TERMINATED, resolvedPosture = TERMINATED — no delta. (6) Assert: NO ENFORCEMENT_POSTURE_UPDATED emitted (posture unchanged). (7) Assert: enforcement_audit row records the performance state change (CLEAR) with note that resolved posture remains TERMINATED. (8) Assert: integrity_state remains FPV_TERMINATED (INV-ENF-08 — irreversible, COMPLIANT signal cannot heal it). (9) Verify: downstream services (CS, DAS) receive no new signal — CSP remains TERMINATED. |

---

## §12 — Open Issues

| Issue ID | Section | Description | Blocking? | Temporary assumption (if approved) | Resolution |
|---|---|---|---|---|---|
| OI-ES-01 | §3.2, §5 | **FPV integrity track trigger mechanism:** The OS doc states FPV events are detected "via telemetry, audit, field report, or customer complaint AND meets EVS criteria." EVS v1.0 provides threshold formula (>= 2 independent Tier A OR 1A+1B) and per-VIO evidence rules (§6.2). ES stores evidence in enforcement_tracks and evaluates against EVS thresholds. However, the exact automated mapping from each inbound signal type (TELEMETRY_RELIABILITY_BREACH -> VIO-04/VIO-08 Tier A, LOW_CONVERSION_PATTERN_DETECTED -> VIO-03 Tier A, DECLINE_PATTERN -> VIO-03 Tier A, DEVICE_WRITE_OFF_CONFIRMED -> VIO-04 Tier A) to EVS evidence tiers and the cross-subsystem independence rule (EVS §6.1: signals from different subsystems = independent) needs implementation-level detail for the agent. The spec provides the mappings in §5 action-on-receipt sections, but the full evidence evaluation engine combining signals across multiple events into a determination is complex. | No (non-blocking) | ES stores all pattern signals in enforcement_tracks with evidence_tier and evidence_source. FPV flagging evaluates accumulated evidence per EVS §6 rules. The evaluation logic is deterministic: count independent Tier A signals from different evidence_source subsystems, check EVS threshold. Build can proceed. | OPEN |

**Previously raised OIs from v1.0 (first draft):**

| Previous OI | Status | Resolution |
|---|---|---|
| OI-ES-02 (P101 external-read) | **RESOLVED** | P101 (`CI_AT_RISK_TRIGGER_CYCLES`) is fully documented in SPR v1.17 §11 — owned by CI OS, default = 2, Tier Calibration, event-driven binding. Now included in §3.4 external-read parameters with complete details. Architectural constraint P101 <= P06 is registered in SPR v1.17 as an SPR Guard. |
| OI-ES-03 (CI_EXIT_RECOMMENDED consumption) | **RESOLVED** | CI_EXIT_RECOMMENDED consumed event handler added in v1.1 (FIX-01). Full handler at POST /enforcement/ci-exit-recommended. Sets ciExitRecommended = true (flag only, no posture change). Idempotency row added to §7. Failure handling rows added to §8. 5 conformance tests added (T-31 through T-33, E-08, E-09). ESR/Scaffold PENDING AMENDMENT annotation added — routing activation required before production. |

**Section status:**
- [x] All blocking issues resolved (none are blocking)
- [x] All temporary assumptions documented
- [ ] Section marked CLEAR — approved for build (pending cross-review)

---

## §13 — Version History

| Version | Date | Changes |
|---|---|---|
| v1.0 | March 21, 2026 | Fresh build following Build Spec Creation Plan (Phase 1-4). Dual-track state model (4 performance + 4 integrity states). 4 CANONICAL events (ENFORCEMENT_POSTURE_UPDATED, CAPABILITY_RESET_TRIGGERED, RESET_CLEARED, ES_HEALTHY_CYCLE_CONFIRMED) + 9 ENFORCE_TRIGGER_* INTERNAL events. 10 consumed events per Scaffold v2.16 S05 and Routing Registry v1.10. 14 invariants from OS v1.6 (INV-ENF-01 through INV-ENF-18). EVS v1.0 integration for FPV determination. CI exhaustion gate (BDN-ENF-01, INV-ENF-15). Health self-proof (BDN-ENF-02, INV-ENF-16). 6 owned SPR parameters (P06-P08, P15, P162-P163) + 3 external-read (P101, P108, P110) + 4 architectural constants (E01, E05, E06, E07). 30 state machine tests, 7 emission tests, 7 boundary tests, 10 schema invention tests, 4 authorization tests, 3 chain integration declarations. 3 persistence tables (enforcement_postures, enforcement_tracks, enforcement_audit). OI-ES-02 resolved (P101 in SPR v1.17). OI-ES-01 retained (non-blocking). Template v2.4 compliance verified. |
| v1.1 | March 23, 2026 | **12 fixes applied.** FIX-01: CI_EXIT_RECOMMENDED consumed event added (§2C input, §5 handler, §7 idempotency, §8 failure rows, 5 conformance tests T-31/T-32/T-33/E-08/E-09, OI-ES-03 resolved, architecture clarification note). FIX-02: delayUntil field removed from ENFORCEMENT_POSTURE_UPDATED payload — downstream consumers compute delay from postureChangedAt + P15 (INV-ENF-02 updated, §4 payload updated, §11 E-02/E-06/E-07 updated). FIX-03: FPV_FLAGGED → RESTRICTED(INTEGRITY) precedence rule added (precedence rule #3 inserted, §3.1 resolved posture table updated). FIX-04: AT_RISK_PERSISTENT CI trigger v1 INACTIVE (emission rule updated, QUAL_STATE_AT_RISK handler updated, v2 deferral annotation added). FIX-05: ESR consumer mismatch PENDING AMENDMENT annotation added to §4 ENFORCEMENT_POSTURE_UPDATED. FIX-06: Resolved by FIX-03 (no additional action). FIX-07: PRE_EXIT_RESOLVED_VIABLE XS B1 viability annotation added to §4. FIX-08: cycleId type corrected String→UUID in ES_HEALTHY_CYCLE_CONFIRMED. FIX-09: Support OS v1 INACTIVE annotation added after §5 mapping table. FIX-10: §2D Structural Patterns added (7 patterns: OS Reference column, emitted-event parity, ESR parity attestation, serialization convention, PENDING AMENDMENT STOP RULE, pre-code validation checklist, OS Signal→ESR Event→Handler mapping 12 rows). FIX-11: Scaffold-over-OS annotation added to §2C. FIX-12: Asset Recovery OS → ACS mapping annotation added to §2C. Version bumped v1.0→v1.1. 11 consumed events (was 10). |

---

## No Invention Declaration (MANDATORY — Hard Gate)

> I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every state, event, transition, guard, and parameter in this spec has direct authority in Enforcement & FPV OS v1.6 (LOCKED). If any behaviour was unclear in the OS, I have flagged it as an open item — I have not filled the gap with spec-layer invention.

**Signed:** Mukul (SD1) | **Date:** 2026-03-24
**Cross-reviewed:** _______________ (Adit, SD2) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

## OS → Spec Trace Table (MANDATORY — Template v2.5)

> Every state, event, transition, and parameter in this spec traces to Enforcement & FPV OS v1.6 (LOCKED).

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| State: CLEAR (performance) | §3.1 | Enforcement OS v1.6 §3.1 | TRACED |
| State: PATTERN_WATCH (performance) | §3.1 | Enforcement OS v1.6 §3.1 | TRACED |
| State: RESTRICTED (performance) | §3.1 | Enforcement OS v1.6 §3.1 | TRACED |
| State: PRE_EXIT (performance) | §3.1 | Enforcement OS v1.6 §3.1 | TRACED |
| State: FPV_CLEAR (integrity) | §3.1 | Enforcement OS v1.6 §4.1 | TRACED |
| State: FPV_FLAGGED (integrity) | §3.1 | Enforcement OS v1.6 §4.1 | TRACED |
| State: FPV_SUSPENDED (integrity) | §3.1 | Enforcement OS v1.6 §4.1 | TRACED |
| State: FPV_TERMINATED (integrity, terminal) | §3.1 | Enforcement OS v1.6 §4.1 | TRACED |
| Resolved posture: ACTIVE / RESTRICTED / SUSPENDED / TERMINATED | §3.1 | Enforcement OS v1.6 §3.2 | TRACED |
| Emitted: ENFORCEMENT_POSTURE_UPDATED | §4 | Enforcement OS v1.6 §7.2 | TRACED |
| Emitted: CAPABILITY_RESET_TRIGGERED | §4 | Enforcement OS v1.6 §7.2 | TRACED |
| Emitted: RESET_CLEARED | §4 | Enforcement OS v1.6 §7.2 | TRACED |
| Emitted: ES_HEALTHY_CYCLE_CONFIRMED | §4 | Enforcement OS v1.6 §7.2 | TRACED |
| Inbound: QUAL_STATE_AT_RISK | §5 | Enforcement OS v1.6 §7.1 | TRACED |
| Inbound: QUAL_STATE_NON_COMPLIANT | §5 | Enforcement OS v1.6 §7.1 | TRACED |
| Inbound: QUAL_STATE_COMPLIANT | §5 | Enforcement OS v1.6 §7.1 | TRACED |
| Inbound: QUAL_STATE_RECOVERY | §5 | Enforcement OS v1.6 §6.1 | TRACED |
| Inbound: EVALUATION_CYCLE_CLOSED | §5 | Enforcement OS v1.6 §7.1 | TRACED |
| Inbound: CI_RECOVERY_CONFIRMED | §5 | Enforcement OS v1.6 §7.1 | TRACED |
| Inbound: CI_EXIT_RECOMMENDED | §5 | Enforcement OS v1.6 §7.1 | TRACED |
| Inbound: TELEMETRY_RELIABILITY_BREACH | §5 | Enforcement OS v1.6 §4.1 (FPV evidence) | TRACED |
| Inbound: LOW_CONVERSION_PATTERN_DETECTED | §5 | Enforcement OS v1.6 §4.1 (FPV evidence) | TRACED |
| Inbound: DECLINE_PATTERN | §5 | Enforcement OS v1.6 §4.1 (FPV evidence) | TRACED |
| Inbound: DEVICE_WRITE_OFF_CONFIRMED | §5 | Enforcement OS v1.6 §4.1 (FPV evidence) | TRACED |
| Posture precedence ordering (TERMINATED > SUSPENDED > RESTRICTED > ACTIVE) | §3.1 | Enforcement OS v1.6 §3.2 | TRACED |
| Dual-track model (performance + integrity → resolved posture) | §3 | Enforcement OS v1.6 §3 | TRACED |
| FPV_TERMINATED terminal guard (no further mutations) | §3.2 / INV-ENF-08 | Enforcement OS v1.6 §4.1 | TRACED |
| Params: P06, P07, P08, P15 (owned) | §3.4 | Enforcement OS v1.6 §5 | TRACED |
| Params: P162, P163 (owned, FPV timers) | §3.4 | Enforcement OS v1.6 §5 | TRACED |
| Params: P101, P108, P110 (external-read) | §3.4 | Enforcement OS v1.6 §5 | TRACED |

---

## Sign-Off

| Role | Name | Date | Status |
|---|---|---|---|
| System Designer (author) | Mukul (SD1) | 2026-03-24 | SIGNED |
| System Designer (cross-review) | Adit | | Pending |
| Architecture Governor | Satyam | | Pending |

**Gate conditions — all must be true before sign-off is valid:**
- [x] §12 is CLEAR — no blocking open issues remain
- [x] No placeholder text remains anywhere in the document
- [x] No bracketed fill markers `[ ]` remain in any section
- [x] Every §8 failure row has a structured log code specified
- [x] Every §1 invariant has an enforcement mechanism and violation pattern specified
- [x] §2C Approved Inputs is complete — no unlisted input types
- [x] §2C Timer Detail is complete for every timer listed
- [x] §3.4 Parameter Bindings lists every SPR parameter this service reads (6 owned + 3 external-read)
- [x] Every §4 event has Classification (CANONICAL/INTERNAL) and Replay safety (REPLAY-SAFE/SIDE-EFFECT-SENSITIVE) specified
- [x] Every §5 consumed event has State derivation (SEQUENCE-DEPENDENT/TRUTH-DERIVED) and Semantic validation specified
- [x] Every §5 endpoint has an authorization check specified
- [x] Every §5 endpoint has an idempotency check specified
- [x] §9.4 Flyway migrations listed with exact file names
- [x] §11.7 Chain test coverage declared — chains and test case IDs listed
- [x] No Invention Declaration — signed by SD1, OS→Spec trace table complete, all rows TRACED

**Spec status on sign-off:** DRAFT — PENDING CROSS-REVIEW

> This spec is the sole input to code generation for the Enforcement Service. Agent must not read OS documents, ESR, or architecture documents directly. If this spec is incomplete, the agent must stop and flag.

---
*Wiom Platform — ES Build Spec v1.1 | Template v2.5 | March 2026 | DRAFT*
