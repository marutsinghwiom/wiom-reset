# Service Build Spec — Quality Service (QS)
**Version:** v1.3.3
**Status:** APPROVED
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | Quality Service (QS) |
| OS document + version | Quality OS v1.10 (LOCKED) |
| Backend Architecture version | Backend Architecture v2.0 |
| Scaffold version | Scaffold v2.16 (LOCKED) |
| ESR version | ESR v2.19 (LOCKED) |
| SPR version | SPR v1.17 (LOCKED) |
| Wave | Wave 1 |
| Kubernetes name | `quality-svc` |
| System designer | SD1 (Mukul) |
| Open issue IDs referenced | OI-QS-01 through OI-QS-11 (7 RESOLVED: OI-QS-01-04, 06, 08, 09. 4 OPEN non-blocking: OI-QS-05, OI-QS-07, OI-QS-10, OI-QS-11) |
| Approved by (architecture gate) | Satyam — pending |

> **BUILD SEQUENCING:** QS consumes events from CLS (connection-svc), DAS (allocation-svc), SRS (resolution-svc), and telemetry-pipeline-svc (named surface). CLS, DAS, and SRS have locked ESR contracts. QS can begin build once CLS and SRS build specs are approved (event payloads confirmed). QS emits events consumed by ES (enforcement-svc) and CS (compensation-svc) — both downstream. QS is Tier 3 per Build Spec Creation Plan.

> **AGENT RULE:** This spec is the sole input to code generation for this service. The agent must not read OS documents, ESR, or architecture documents directly. If this spec is incomplete, the agent must stop and flag — not invent behavior to fill the gap.

> **AGENT RULE — PENDING AMENDMENT STOP RULE:** Any section, event, consumed input, or payload field marked "PENDING ESR AMENDMENT" or "PENDING OS AMENDMENT" is NON-EXECUTABLE. The codegen agent MUST stop and flag these sections rather than infer, stub, or partially implement. Do not generate code for non-executable sections. This is a hard build-stop, not a soft warning.

---

## §0 — Single Responsibility Statement

**This service is responsible for:**

Producing deterministic, pattern-based SLA truth for every CSP across four independent quality domains (INSTALLATION_INTEGRITY, SERVICE_STABILITY, SERVICE_RESOLUTION, COMPLAINT_EXPERIENCE). QS owns the SLA state machine: 4 composite states (COMPLIANT, AT_RISK, NON_COMPLIANT, RECOVERY) and 3 per-domain states (COMPLIANT, AT_RISK, NON_COMPLIANT), plus 3 evaluation outcomes (INSUFFICIENT_DATA, SUSPENDED, NOT_EVALUABLE_ZERO_BASE). QS executes batch evaluation cycles over rolling windows (P01), detects chronic degradation patterns (P17 family), manages telemetry reliability gating (P122-P124), enforces installation sample minimums (P18), and emits 8 authoritative quality signals. EVALUATION_CYCLE_CLOSED is the sole economically authoritative quality signal — ES and CS wait for it before proceeding with consequence and compensation logic. QS is the single highest-centrality node in the system: if QS misfires, enforcement, routing, compensation, and exit all misfire.

**This service is NOT responsible for:**

- Enforcing consequences on CSPs (ES — Enforcement Service)
- Compensating or deducting from CSP earnings (CS — Compensation Service)
- Detecting or classifying complaints (SRS — Support & Resolution Service)
- Routing or allocating connections (DAS — Demand & Allocation Service)
- Defining exit triggers or viability thresholds (XS — Exit Service)
- Managing connection lifecycle state (CLS)
- Device custody or asset management (ACS)
- Customer-facing entitlement management (CAES)
- Zone capacity management (CCS)
- Capability intervention plan execution (CIS)
- Publishing consequence timing, evaluation window math, or comparative CSP data to dashboards (INV-QUAL-03, Quality OS v1.9 §6.3)
- Defining enforcement actions, suspension triggers, or FPV classification (Enforcement OS)
- Defining communication copy or message templates (PCA + Message Blocks)
- Diagnosing causes of quality degradation (Capability Development OS)

> **AGENT RULE:** The paragraph above is the bounding box for this service. The agent must not implement behavior outside this description. If a scenario requires behavior outside this description, flag it — do not expand scope.

---

## §1 — Invariant Checklist

> **SPEC CORRECTION RULE:** If during spec correction the team believes the OS should be improved, log it as a separate OS amendment candidate. Do not implement it in the build spec.

> **AGENT RULE:** Every invariant below must be implemented as a named guard function. Invariants are not comments. Each one is a runtime check. Violation handling is not uniform — follow the exact pattern specified per invariant row.

| Invariant ID | Rule | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| INV-QUAL-01 | No event-level punishment. Quality is assessed over patterns within evaluation windows, never on single incidents. | `guardPatternBased()` | Domain scoring aggregates over P01 window. No single-event threshold check produces a state transition. Verified at evaluation time: scoring method reads windowed aggregates, not individual event payloads. | (A) reject locally — throw `SingleEventEvaluationException`. Log QS_SINGLE_EVENT_EVALUATION_REJECTED. No event emitted. |
| INV-QUAL-02 | No moral judgment. States are structural labels (COMPLIANT, AT_RISK, NON_COMPLIANT), not character assessments. | Structural — no language beyond state enum labels in code or events. No string constants containing judgment language. | Code review gate (§11.5 S-01 through S-06). | Flag during review. No runtime enforcement — structural design prevents violation. |
| INV-QUAL-03 | No CSP comparison. Quality OS evaluates each CSP against absolute thresholds, never relative to other CSPs. | `guardNoCspComparison()` | Domain scoring reads only one CSP's data per evaluation. No cross-CSP queries exist in repository layer. No ranking, no percentile, no comparative aggregation. | (A) reject locally — if query spans multiple CSPs, throw `CrossCspQueryException`. Log QS_CSP_COMPARISON_REJECTED. No event emitted. |
| INV-QUAL-04 | No human-triggered state transitions. All transitions are system-computed from telemetry and workflow signals. | `guardSystemTriggered()` | No external command endpoint triggers state transitions. All transitions driven by evaluation_cycle_scanner + consumed events. §6 command interface has no state-mutation commands. | (A) reject locally — return 403 if manual override attempted on any endpoint. Log QS_MANUAL_OVERRIDE_REJECTED. |
| INV-QUAL-05 | No domain blending. Each domain produces independent state. Domains do not average, weight-mix, or net against each other. Enforcement collapses to single posture downstream. | `guardDomainIndependence()` | Each domain scored independently in isolation. Composite derivation reads domain states (enum values) — never domain scores (numeric values). Domain scoring methods accept single-domain data only. | (A) reject locally — throw `DomainBlendingException`. Log QS_DOMAIN_BLENDING_REJECTED. No event emitted. |
| INV-QUAL-06 | No retroactive state changes. Evaluation applies to the current window. Past states are immutable. | `guardNoRetroactive()` | State writes use current cycle reference only. No UPDATE to past cycle records in sla_assessment_history. Assessment history is append-only (INSERT only, no UPDATE/DELETE). | (A) reject locally — throw `RetroactiveStateException`. Log QS_RETROACTIVE_CHANGE_REJECTED. No event emitted. |
| INV-QUAL-07 | Quality OS does not act. It produces truth. Routing, compensation, enforcement, and exit consequences are owned by their respective OSes. | Structural — no routing, compensation, enforcement, or exit logic exists in domain layer. No imports from those domains. | Code review gate (§11.5 S-01 through S-06). | Flag during review. No runtime enforcement — structural design prevents violation. |
| INV-QUAL-08 | Visibility before consequence. For non-integrity state changes, truth must be visible to the CSP for P15 before downstream consequences activate. Self-correction is the primary path. | Structural — QS records `assessedAt` timestamp on every state change event. P15 delay enforcement is owned by ES (consuming service), not QS. QS does not enforce P15 delay. | QS emits state change events immediately upon evaluation. ES computes P15 delay from assessedAt. QS has no knowledge of or dependency on P15. | Structural — no violation possible in QS. P15 is external to QS. |
| INV-QUAL-09 | Chronic AT_RISK cannot persist indefinitely. The system must resolve to either COMPLIANT recovery or NON_COMPLIANT chronic escalation within domain-specific P17 windows. No CSP remains in limbo. | `guardChronicEscalation()` | P17 counter per domain incremented each cycle where composite = AT_RISK. When min(P17_x) among degraded domains is reached, composite transitions to NON_COMPLIANT. Evaluated after domain scoring, before composite derivation (§3.2 precedence rule #3). | (A) reject locally — if P17 counter exceeds maximum without escalation, throw `ChronicEscalationMissedException`. Log QS_CHRONIC_ESCALATION_MISSED. Ops alert. |
| INV-QUAL-10 | Installation Quality domain evaluation is suspended when installation sample count falls below P18 in an evaluation window. Suspended windows do not count toward P17_IQ. | `guardInstallSampleMinimum()` | Before IQ domain scoring: check install count in window against P18. If < P18, mark IQ as SUSPENDED for this cycle. P17_IQ counter does not increment for SUSPENDED cycles. | (A) reject locally — if IQ scored with insufficient sample, throw `InsufficientSampleException`. Log QS_IQ_SAMPLE_BELOW_MINIMUM. |
| INV-QUAL-11 (INV-QU-18) | Telemetry Is Prerequisite. No domain score may be computed from incomplete telemetry. INSUFFICIENT_DATA windows produce no quality signal. | `guardTelemetryCoverage()` | Before domain scoring: check telemetry coverage >= P122 AND no contiguous gap > P123. If either fails, window = INSUFFICIENT_DATA. No domain scores computed. No enforcement or compensation consequence. | (A) reject locally — if scoring attempted on INSUFFICIENT_DATA window, throw `InsufficientTelemetryException`. Log QS_TELEMETRY_INSUFFICIENT. |
| INV-QUAL-12 | Complaint Experience domain (CE) is evaluated using CUSTOMER_RATING_SUBMITTED and complaint volume signals. CE domain is independent per INV-QUAL-05. | `guardCeDomainInputs()` | CE domain scoring reads only customer_rating_data and complaint volume data. No blending with SS, SR, or IQ domain data. | (A) reject locally — throw `InvalidCeDomainInputException`. Log QS_CE_DOMAIN_INPUT_INVALID. |
| INV-QUAL-13 | NOT_EVALUABLE_ZERO_BASE is distinct from INSUFFICIENT_DATA. ZERO_BASE = no active connections (no population). INSUFFICIENT_DATA = population exists but signal failed. P17 counters must not increment during ZERO_BASE windows. | `guardZeroBaseDistinction()` | Separate code paths: if active_connections = 0, output = NOT_EVALUABLE_ZERO_BASE (no domain evaluation attempted). If active_connections > 0 but telemetry insufficient, output = INSUFFICIENT_DATA. Distinct enum values, distinct log codes, distinct downstream handling. | (A) reject locally — if ZERO_BASE and INSUFFICIENT_DATA conflated in logic, throw `ZeroBaseConflatedException`. Log QS_ZERO_BASE_CONFLATED. |
| INV-QUAL-14 | Simultaneous domain breaches: each domain event is emitted independently. QS does NOT merge or blend simultaneous breaches. Enforcement collapses to single posture downstream. | `guardSimultaneousBreach()` | When multiple domains breach in same cycle, each domain event is emitted as a separate `publishEvent()` call within the same @Transactional method. No merged/combined event exists. | (A) reject locally — if combined domain event attempted, throw `DomainMergeException`. Log QS_SIMULTANEOUS_BREACH_MERGE_REJECTED. |
| INV-QUAL-19 (INV-QU-19) | Anomaly Flag Is Visibility Only. COMPLAINT_VOLUME_ANOMALY_FLAG must not influence Enforcement posture, Compensation economics, or Quality domain scores. It is a monitoring signal only. | `guardAnomalyFlagBoundary()` | COMPLAINT_VOLUME_ANOMALY_FLAG is emitted to projection layer only (required: false). No routing entry to enforcement-svc or compensation-svc. Anomaly flag data is never referenced in domain scoring logic. | Structural — no routing to ES/CS for this event. Code review verifies anomaly data not used in scoring. |

---

## §2 — Boundary Prohibitions

> **AGENT RULE:** Every item below is a hard constraint. If generating code that would violate any prohibition, stop and flag. Do not find a workaround.

| This service must NEVER: | Architectural reason |
|---|---|
| Read directly from another service's database | RDS security group isolation. Each service owns dedicated PostgreSQL instance. Cross-database reads are architecturally prohibited. |
| Make direct RestClient / HTTP calls bypassing HttpRoutingPublisher | All cross-service dispatch via HttpRoutingPublisher for routing registry + Permit.io enforcement. Direct HTTP calls bypass authorization and create hidden coupling. |
| Emit an event it does not own per ESR Event Authority Registry | Event authority is fixed per ESR v2.19. QS may only emit the 8 events listed in §4 (7 CANONICAL + 1 INTERNAL). |
| Call publishEvent() outside of a @Transactional method | Spring Modulith atomicity guarantee. State write + event_publication must commit or roll back together. |
| Write to another service's state store | Domain ownership is absolute. Each service's database is exclusively accessible to that service. |
| Taper routing, pause bonus, trigger enforcement, or initiate exit | INV-QUAL-07. QS produces truth. Other OSes act on that truth. No routing, compensation, enforcement, or exit logic in QS. |
| Rank, compare, or percentile CSPs against each other | INV-QUAL-03. No cross-CSP evaluation. Absolute thresholds only. No cross-CSP queries in repository layer. |
| Publish consequence timing, evaluation window math, or comparative data | Quality OS v1.9 §6.3. These are explicitly excluded from CSP visibility. |
| Consume COMPLAINT_VOLUME_ANOMALY_FLAG in domain scoring, enforcement, or compensation logic | INV-QUAL-19 / INV-QU-19. Visibility only. Anomaly data never referenced in scoring. |
| Route COMPLAINT_VOLUME_ANOMALY_FLAG to enforcement-svc or compensation-svc | Routing Registry v1.10 entry #30 confirms: projection layer only (required: false). INV-QU-19. |
| Mutate past evaluation cycle records | INV-QUAL-06. Assessment history (sla_assessment_history) is append-only. No UPDATE/DELETE on historical records. |
| Score a domain from incomplete telemetry | INV-QUAL-11 / INV-QU-18. INSUFFICIENT_DATA windows produce no quality signal. |
| Create a sla_states record except via CL_CONNECTION_ACTIVATED processing | CL_CONNECTION_ACTIVATED is the sole CSP initialization path into the quality state store. No other consumed event, timer, command, or failure handler may create a sla_states record. If a CSP has no sla_states record, it has never had a connection activated in QS. Events for unknown CSPs are logged (QS_CSP_NOT_FOUND) and discarded — not used to initialize state. Prevents phantom CSP records from misrouted events. See FIX-24. |

---

## §2B — Dependency Declaration

**This service is allowed to depend on:**

| Dependency | Type | Purpose |
|---|---|---|
| Spring ApplicationEventPublisher | Infrastructure | Publish domain events within @Transactional method. Spring Modulith intercepts and persists to event_publication in same transaction. |
| HttpRoutingPublisher (shared library) | Infrastructure | Cross-service event dispatch. Reads routing rules from Redis registry. Checks Permit.io authorization. Makes HTTP calls to target services. Business code does not call this directly — triggered by Spring Modulith after commit. |
| ServiceAuthorizationFilter (shared library) | Infrastructure | Inbound request authorization. Every incoming HTTP request is verified against Permit.io PDP before the controller handles it. |
| Own PostgreSQL instance (own only) | Infrastructure | Read/write own state store (sla_states, sla_assessment_history, complaint_resolution_data, customer_rating_data, connection_tracking), event_publication table, event_publication_archive table, processed_events table. No other service's database. |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. This service does not write to Redis. |
| AWS Glue Schema Registry | Infrastructure | HttpRoutingPublisher validates event payloads at runtime before dispatch. Validation is automatic — business code does not call Glue directly. |
| Permit.io PDP (local sidecar) | Infrastructure | ServiceAuthorizationFilter makes sub-millisecond authorization checks against local PDP. No external network call on hot path. |
| Spring `@Scheduled` scheduler | Infrastructure | Evaluation cycle scanner fires at 30-minute intervals, scanning for CSPs whose evaluation window (P01) has closed. See §2C Timer Detail. |
| Clock (java.time.Clock) | Infrastructure | Injected for testability. All timestamp generation uses Clock bean, not System.currentTimeMillis(). |

**Kubernetes service name:** `quality-svc`

**This service must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Other service PostgreSQL instances (direct connection) | Architectural prohibition — enforced by RDS security groups. |
| RestClient / WebClient called directly (bypassing HttpRoutingPublisher) | Must go via HttpRoutingPublisher for routing registry + Permit.io enforcement. |
| Kafka / EventBridge / any message bus | Architecture has eliminated the message bus. Spring Modulith outbox + HTTP replaces it entirely. |
| Enforcement Service state store or API | QS emits signals to ES. QS never reads ES state. One-directional dependency. |
| Compensation Service state store or API | QS emits EVALUATION_CYCLE_CLOSED to CS. QS never reads CS state. One-directional dependency. |

> **AGENT RULE:** If the generated code introduces a dependency not in the allowed list above, stop and flag. Do not resolve missing data by reaching outside the allowed dependency boundary.

---

## §2C — Approved Inputs

> **AGENT RULE:** This service may ONLY be triggered by inputs listed below. No background jobs, no polling loops, no timers, no internal schedulers unless explicitly listed. If a scenario seems to require an unlisted input type, flag it.

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP event dispatch (internal) | CL_CONNECTION_ACTIVATED | CLS via HttpRoutingPublisher | POST /quality/connection-activated |
| HTTP event dispatch (internal) | CL_CONNECTION_REQUESTED | CLS via HttpRoutingPublisher | POST /quality/connection-requested. IQ domain derivation: entryReason=RETRY signals rework (OI-QS-09). |
| HTTP event dispatch (internal) | CL_CONNECTION_PAUSED | CLS via HttpRoutingPublisher | POST /quality/connection-paused |
| HTTP event dispatch (internal) | CL_CSP_CHANGED | CLS via HttpRoutingPublisher | POST /quality/csp-changed |
| HTTP event dispatch (internal) | COMPLAINT_RESOLUTION_SIGNAL | SRS via HttpRoutingPublisher | POST /quality/complaint-resolution-signal |
| HTTP event dispatch (internal) | DECLINE_PATTERN | DAS via HttpRoutingPublisher | POST /quality/decline-pattern |
| HTTP event dispatch (internal) | SRS_HEALTHY_WINDOW_CONFIRMED | SRS via HttpRoutingPublisher | POST /quality/srs-healthy-window-confirmed |
| HTTP event dispatch (internal) | COMPLAINT_RECLASSIFIED_TO_PLATFORM | SRS via HttpRoutingPublisher | POST /quality/complaint-reclassified-to-platform |
| HTTP event dispatch (internal) | TELEMETRY_SNAPSHOT_AVAILABLE | telemetry-pipeline-svc via HttpRoutingPublisher | POST /quality/telemetry-snapshot-available |
| HTTP command (external) | CUSTOMER_RATING_SUBMITTED | Customer App via API Gateway | POST /quality/customer-rating-submitted. Authenticated via JWT/OAuth. API Gateway enforces customer role access. |
| Scheduled job | evaluation_cycle_scanner | Spring @Scheduled | Fires every 30 minutes. See Timer Detail below. |
| Self-consumed event (internal) | CUSTOMER_RATING_SUBMITTED | QS self-consumption via @EventListener | QS publishes CUSTOMER_RATING_SUBMITTED as domain event; self-consumed for COMPLAINT_EXPERIENCE domain data accumulation. |
| HTTP read (external) | CSP_QUALITY_SUMMARY_READ | CSP App / Ops via API Gateway -> GET /quality/csp/{csp_id}/summary | JWT/OAuth. Read-only. No state mutation. |
| HTTP read (external) | CSP_QUALITY_HISTORY_READ | Ops via API Gateway -> GET /quality/csp/{csp_id}/history?cycles={n} | JWT/OAuth. Read-only. No state mutation. |
| HTTP read (external) | CSP_DOMAIN_BREAKDOWN_READ | CSP App / Ops via API Gateway -> GET /quality/csp/{csp_id}/domains | JWT/OAuth. Read-only. No state mutation. |
| Spring Modulith retry | Re-dispatches previously emitted events not successfully delivered | Modulith automatic | Not a new input type. `republish-outstanding-events-on-restart: true`. Handlers must be idempotent. |

**Timer / Scheduler Detail:**

| Timer name | Trigger condition | Interval / schedule | Event emitted on fire | Idempotency key | Guard (skip if) |
|---|---|---|---|---|---|
| evaluation_cycle_scanner | P01 evaluation window has closed for one or more CSPs (window_end <= now). CSPs eligible for cycle evaluation. | Every 30 minutes — scans sla_states table for CSPs whose current cycle window_end <= now AND cycle_status = OPEN. Long timer (>7 days evaluation window) so 30 min interval per Build Spec Creation Plan lesson #6. | Produces EVALUATION_CYCLE_CLOSED (after domain scoring completes) + per-domain QUAL_STATE_* events as applicable + TELEMETRY_RELIABILITY_BREACH if P124 tolerance exceeded + COMPLAINT_VOLUME_ANOMALY_FLAG if zero complaints with historical non-zero. | csp_id + cycle_id | Skip if cycle_status = CLOSED for this csp_id + cycle_id (already evaluated). Skip if active_connections = 0 AND cycle already marked NOT_EVALUABLE_ZERO_BASE. Guard checks current entity state before emitting — if CSP has already been evaluated for this cycle, timer is a no-op (log QS_CYCLE_ALREADY_CLOSED, no event emitted). |
| telemetry_gap_scanner | Scans for CSPs with telemetry gaps exceeding P123 or cumulative gaps exceeding P124 tolerance. | Every 30 minutes — runs as part of evaluation_cycle_scanner when cycle closes. Not a separate timer. | TELEMETRY_RELIABILITY_BREACH (when P124 tolerance exceeded across rolling cycles). | csp_id + cycle_id + "TELEMETRY_BREACH" | Skip if TELEMETRY_RELIABILITY_BREACH already emitted for this csp_id + cycle_id. |

---

## §3 — State Model

> **AGENT RULE:** Implement exactly these states with exactly these names. No states may be added, merged, renamed, or implied. If a scenario does not fit these states, flag it.

### 3.1 — Domain-Level States

Each of the 4 SLA domains produces one of these states per CSP per evaluation cycle:

| State name (exact) | Meaning | Terminal state? |
|---|---|---|
| COMPLIANT | Domain metrics are within threshold for the current evaluation window P01. No downstream consequence from this domain. | No |
| AT_RISK | Domain metrics have crossed the AT_RISK threshold and sustained for the evaluation window P01. Signal sent to composite SLA. | No |
| NON_COMPLIANT | Domain metrics have crossed the NON_COMPLIANT threshold and sustained for the evaluation window P01. Signal sent to composite SLA. | No |

**Special domain-level evaluation outputs (not states — evaluation outcomes):**

| Output name (exact) | Meaning |
|---|---|
| INSUFFICIENT_DATA | Telemetry coverage < P122 OR contiguous gap > P123. No domain score computed. Excluded from enforcement and compensation. Not a state — a measurement outcome. |
| SUSPENDED | IQ domain only: install sample < P18. P17_IQ counter does not increment. State carries forward from previous cycle. |
| NOT_EVALUABLE_ZERO_BASE | Active connections = 0 for this CSP. Distinct from INSUFFICIENT_DATA per INV-QUAL-13. P17 counters must not increment. Enforcement and Compensation must ignore. |

### 3.1b — Composite SLA States

| State name (exact) | Meaning | Terminal state? |
|---|---|---|
| COMPLIANT | All 4 domains = COMPLIANT. | No |
| AT_RISK | P184 or more domains = AT_RISK AND zero domains = NON_COMPLIANT. | No |
| NON_COMPLIANT | Any 1 domain = NON_COMPLIANT OR P185 domains = AT_RISK simultaneously OR chronic AT_RISK persisted beyond min(P17_x) consecutive windows among degraded domains. | No |
| RECOVERY | CSP was previously AT_RISK or NON_COMPLIANT and all domains improved to COMPLIANT thresholds. Recovery window (P10/P11) counting. Entry from AT_RISK or NON_COMPLIANT. | No |

### 3.1c — SLA Domains

| Domain ID | Domain name (exact) | Signal source | Key parameters |
|---|---|---|---|
| INSTALLATION_INTEGRITY | Installation Integrity | CL OS install events: on-time rate (P125), first-install success (P04), verification pass rate. Derived from CL_CONNECTION_ACTIVATED (activationSource=INITIAL) as first-install success signal + CL_CONNECTION_REQUESTED (entryReason=RETRY) as rework signal (OI-QS-09 RESOLVED). | P04, P125, P18 (sample min), P179 (rework AT_RISK), P180 (rework NON_COMPLIANT) |
| SERVICE_STABILITY | Service Stability | System telemetry: uptime (P02/P05), speed (P126), latency (P127). Telemetry delivered via TELEMETRY_SNAPSHOT_AVAILABLE from telemetry-pipeline-svc (OI-QS-08 RESOLVED). | P02, P05, P126, P127 |
| SERVICE_RESOLUTION | Service Resolution | COMPLAINT_RESOLUTION_SIGNAL from SRS per SR-M-01 through SR-M-07. SRS_HEALTHY_WINDOW_CONFIRMED as pipeline health gate. | P03, P177 (breach count AT_RISK), P178 (breach count NON_COMPLIANT), P128, P129 |
| COMPLAINT_EXPERIENCE | Complaint Experience | CUSTOMER_RATING_SUBMITTED + complaint volume signals (from COMPLAINT_RESOLUTION_SIGNAL complaint counts). | P130, P131 |

### 3.2 — Allowed Transitions

**Domain-Level Transitions:**

| From state | To state | Trigger | Guard condition | Guard failure behavior | OS Reference |
|---|---|---|---|---|---|
| COMPLIANT | AT_RISK | Domain metric crosses AT_RISK threshold during evaluation cycle closure. | SS: uptime < P05. SR: resolution breaches >= P177. IQ: rework/failure rate >= P179. CE: rating < P130 OR complaint ratio > P131. Metric sustained over P01 window. | No transition — domain remains COMPLIANT. Log QS_THRESHOLD_NOT_MET. | Quality OS v1.9 §7.1 rows 1-4 (per-domain AT_RISK thresholds) |
| COMPLIANT | NON_COMPLIANT | Domain metric crosses NON_COMPLIANT threshold directly (severe degradation — skips AT_RISK). | SS: uptime < P04 (NON_COMPLIANT threshold below P05). SR: breaches >= P178. IQ: rework/failure rate >= P180. CE: severe breach of P130/P131. | No transition — domain remains COMPLIANT. Log QS_THRESHOLD_NOT_MET. | Quality OS v1.9 §7.1 rows 5-8 (per-domain NON_COMPLIANT thresholds) |
| AT_RISK | NON_COMPLIANT | Domain metric crosses NON_COMPLIANT threshold. | SS: uptime < P04. SR: breaches >= P178. IQ: rework rate >= P180. CE: severe breach. | No transition — domain remains AT_RISK. Log QS_THRESHOLD_NOT_MET. | Quality OS v1.9 §7.1 rows 5-8 |
| AT_RISK | COMPLIANT | Domain metric returns above COMPLIANT threshold and sustains for P181 consecutive windows. | Domain metric >= COMPLIANT threshold for P181 consecutive windows. | No transition — domain remains AT_RISK. Recovery window counter resets if metric regresses. Log QS_RECOVERY_INCOMPLETE. | Quality OS v1.9 §7.2 recovery rules |
| NON_COMPLIANT | AT_RISK | Domain metric improves above NON_COMPLIANT threshold but remains below COMPLIANT. | Domain metric > NON_COMPLIANT threshold for P182 consecutive windows. Still < COMPLIANT threshold. | No transition — domain remains NON_COMPLIANT. Log QS_RECOVERY_INCOMPLETE. | Quality OS v1.9 §7.2 recovery rules |
| NON_COMPLIANT | COMPLIANT | Domain metric returns above COMPLIANT threshold and sustains. | Must pass through RECOVERY at composite level. Domain metric >= COMPLIANT threshold for (P182 + P181) consecutive windows. | No transition — domain remains NON_COMPLIANT. Log QS_RECOVERY_INCOMPLETE. | Quality OS v1.9 §7.2 recovery rules |

**Composite SLA Transitions:**

| From state | To state | Trigger | Guard condition | Guard failure behavior | OS Reference |
|---|---|---|---|---|---|
| COMPLIANT | AT_RISK | Domain state(s) degrade. | P184 or more domains = AT_RISK AND zero domains = NON_COMPLIANT. | No transition. Log QS_COMPOSITE_THRESHOLD_NOT_MET. | Quality OS v1.9 §7.1 composite derivation |
| COMPLIANT | NON_COMPLIANT | Domain state(s) degrade severely. | Any 1 domain = NON_COMPLIANT OR P185 domains = AT_RISK simultaneously. | No transition. Log QS_COMPOSITE_THRESHOLD_NOT_MET. | Quality OS v1.9 §7.1 composite derivation |
| AT_RISK | NON_COMPLIANT | Domain state(s) degrade further OR chronic AT_RISK window exceeded. | Any 1 domain = NON_COMPLIANT OR P185 domains = AT_RISK OR chronic: composite AT_RISK sustained >= min(P17_x) among degraded domains (P17_SS, P17_SR, P17_IQ, P186). Combining rule: use minimum P17 among active degraded domains. P18 guard: IQ evaluation windows where installs < P18 are suspended and do not count toward P17_IQ. | No transition. Log QS_COMPOSITE_THRESHOLD_NOT_MET. | Quality OS v1.10 §7.1 chronic escalation |
| AT_RISK | RECOVERY | All domains improve to COMPLIANT thresholds. | All 4 domains = COMPLIANT thresholds. Recovery window begins counting. | No transition — AT_RISK persists. Log QS_RECOVERY_CONDITIONS_NOT_MET. | Quality OS v1.9 §7.2 recovery entry |
| NON_COMPLIANT | RECOVERY | All domains improve to COMPLIANT thresholds. | All 4 domains = COMPLIANT thresholds. Recovery window begins counting. | No transition — NON_COMPLIANT persists. Log QS_RECOVERY_CONDITIONS_NOT_MET. | Quality OS v1.9 §7.2 recovery entry |
| RECOVERY | COMPLIANT | P10 (P181) consecutive COMPLIANT evaluation cycles sustained during recovery. | P10 (P181) consecutive COMPLIANT cycles sustained. No domain regresses during window. If recoverySourceState = NON_COMPLIANT, P11 (P182) + P10 (P181) windows required. | No transition — RECOVERY persists. Log QS_RECOVERY_INCOMPLETE. | Quality OS v1.9 §7.2 recovery completion |
| RECOVERY | AT_RISK | AT_RISK signal received during recovery. | Any domain drops below COMPLIANT threshold during recovery (AT_RISK signal). Recovery counter resets. | No transition — should not happen (regression always triggers). | Quality OS v1.9 §7.2 recovery regression |
| RECOVERY | NON_COMPLIANT | NON_COMPLIANT signal received during recovery. | Any domain reaches NON_COMPLIANT during recovery. Recovery counter resets. | No transition — should not happen (severe regression always triggers). | Quality OS v1.9 §7.2 recovery regression |

**Precedence Rules (centralized):**

1. **Domain evaluation order:** Domains are evaluated independently. No ordering dependency between domains. All 4 domains are scored in the same cycle, then composite is derived.
2. **Composite derivation priority:** NON_COMPLIANT > AT_RISK > RECOVERY > COMPLIANT. If a CSP has 1 domain NON_COMPLIANT and 3 domains COMPLIANT, composite = NON_COMPLIANT.
3. **P17 chronic escalation:** Evaluated after domain scoring, before composite derivation. If P17 threshold met for any degraded domain, that domain transitions to NON_COMPLIANT first, then composite is derived.
4. **Simultaneous domain breaches:** Each domain event emitted independently per INV-QUAL-14. No merging. Most severe composite state wins per precedence rule #2.
5. **ZERO_BASE overrides all:** If active_connections = 0, output = NOT_EVALUABLE_ZERO_BASE. No domain scoring, no composite derivation, no P17 increment.
6. **INSUFFICIENT_DATA overrides domain scoring:** If telemetry fails gate per INV-QUAL-11, domain = INSUFFICIENT_DATA. INSUFFICIENT_DATA domains do not count toward composite AT_RISK/NON_COMPLIANT thresholds.
7. **P17 counter rules (chronic escalation only):** P17 counters increment only when composite = AT_RISK. P17 is for chronic AT_RISK escalation ONLY — increment when composite = AT_RISK, reset on COMPLIANT. P17 has no recovery context. RECOVERY windows do not count toward P17 chronic escalation (counter pauses). COMPLIANT resets P17 counter to zero. ZERO_BASE windows do not increment. Counters are per-domain independent. **Recovery windows are independent of P17:** RECOVERY → COMPLIANT uses P10 (registered as P181) consecutive compliant windows when recovering from AT_RISK. RECOVERY → COMPLIANT uses P11 (registered as P182) + P10 (P181) consecutive compliant windows when recovering from NON_COMPLIANT. These recovery parameters are independent of the P17 chronic escalation family.

### 3.3 — State Store Schema

> **AGENT RULE:** These are the exact fields in the state store. Do not add fields. If additional data is needed, flag it — adding fields is an architecture decision.

**Primary table: `sla_states`**

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| id | UUID | Yes | No | Primary key (generated) |
| cspId | UUID | Yes | No | CSP identifier — partition key for quality state |
| zoneId | String | Yes | Yes | Primary zone of CSP's connections |
| compositeState | Enum: COMPLIANT / AT_RISK / NON_COMPLIANT / RECOVERY | Yes | Yes | Current composite SLA state |
| previousCompositeState | Enum: COMPLIANT / AT_RISK / NON_COMPLIANT / RECOVERY | No | Yes | Composite state before last transition |
| iiDomainState | Enum: COMPLIANT / AT_RISK / NON_COMPLIANT | Yes | Yes | Installation Integrity domain state |
| ssDomainState | Enum: COMPLIANT / AT_RISK / NON_COMPLIANT | Yes | Yes | Service Stability domain state |
| srDomainState | Enum: COMPLIANT / AT_RISK / NON_COMPLIANT | Yes | Yes | Service Resolution domain state |
| ceDomainState | Enum: COMPLIANT / AT_RISK / NON_COMPLIANT | Yes | Yes | Complaint Experience domain state |
| currentCycleId | String | Yes | Yes | Current evaluation cycle identifier (format: CSP-{cspId}-{windowStart}-{windowEnd}) |
| cycleStatus | Enum: OPEN / CLOSED / NOT_EVALUABLE_ZERO_BASE / INSUFFICIENT_DATA | Yes | Yes | Status of current evaluation cycle |
| cycleWindowStart | Instant | Yes | Yes | Start of current evaluation window |
| cycleWindowEnd | Instant | Yes | Yes | End of current evaluation window (cycleWindowStart + P01 days) |
| activeConnectionCount | Integer | Yes | Yes | Count of active connections for this CSP (maintained by CL_CONNECTION_ACTIVATED / CL_CONNECTION_DEACTIVATED / CL_CSP_CHANGED events) |
| p17CounterSs | Integer | Yes | Yes | Chronic AT_RISK counter for Service Stability domain (resets on COMPLIANT) |
| p17CounterSr | Integer | Yes | Yes | Chronic AT_RISK counter for Service Resolution domain |
| p17CounterIq | Integer | Yes | Yes | Chronic AT_RISK counter for Installation Quality domain (P18 guard: suspended windows do not increment) |
| p17CounterCe | Integer | Yes | Yes | Chronic AT_RISK counter for Complaint Experience domain |
| recoveryWindowCounter | Integer | Yes | Yes | Consecutive compliant windows during recovery (resets on domain regression) |
| recoverySourceState | Enum: AT_RISK / NON_COMPLIANT | No | Yes | State from which recovery started. If recoverySourceState = AT_RISK → use P10 (P181) consecutive compliant windows. If recoverySourceState = NON_COMPLIANT → use P11 (P182) then P10 (P181) consecutive compliant windows. |
| srsHealthyWindowConfirmed | Boolean | Yes | Yes | Whether SRS confirmed healthy pipeline for current cycle |
| telemetryCoveragePercent | Decimal | No | Yes | Telemetry coverage percentage for current cycle |
| lastAssessedAt | Instant | Yes | Yes | Timestamp of last evaluation |
| parameterVersionId | String | Yes | Yes | SPR parameter version bound at cycle start (batch binding per SPR rules) |
| createdAt | Instant | Yes | No | Record creation timestamp |
| updatedAt | Instant | Yes | Yes | Last modification timestamp |

**Additional domain tables:**

**sla_assessment_history** (append-only audit — one row per cycle per CSP):

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| id | UUID | Yes | No | Primary key |
| cspId | UUID | Yes | No | CSP identifier |
| cycleId | String | Yes | No | Evaluation cycle identifier |
| windowStart | Instant | Yes | No | Evaluation window start |
| windowEnd | Instant | Yes | No | Evaluation window end |
| iiDomainResult | Enum: COMPLIANT / AT_RISK / NON_COMPLIANT / INSUFFICIENT_DATA / SUSPENDED / NOT_EVALUABLE_ZERO_BASE | Yes | No | Installation Integrity result |
| ssDomainResult | Enum (same as above) | Yes | No | Service Stability result |
| srDomainResult | Enum (same as above) | Yes | No | Service Resolution result |
| ceDomainResult | Enum (same as above) | Yes | No | Complaint Experience result |
| compositeResult | Enum: COMPLIANT / AT_RISK / NON_COMPLIANT / RECOVERY / NOT_EVALUABLE_ZERO_BASE / INSUFFICIENT_DATA | Yes | No | Composite SLA result for this cycle |
| previousCompositeState | Enum (same as compositeResult) | No | No | Composite state before this cycle |
| pullRatio | Decimal | No | No | Pull Ratio metric for this cycle (P16_local diagnostic) |
| telemetryCoveragePercent | Decimal | No | No | Telemetry coverage for this window |
| activeConnectionCount | Integer | Yes | No | Active connections at cycle close |
| parameterVersionId | String | Yes | No | SPR version bound for this cycle |
| assessedAt | Instant | Yes | No | Timestamp of assessment |

**complaint_resolution_data** (per-complaint signal data within eval windows):

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| id | UUID | Yes | No | Primary key |
| cspId | UUID | Yes | No | Attributed CSP (from COMPLAINT_RESOLUTION_SIGNAL) |
| connectionId | UUID | Yes | No | Connection ID |
| complaintId | UUID | Yes | No | Complaint identifier |
| cycleId | String | Yes | No | Evaluation cycle this complaint falls within |
| resolutionOutcome | Enum: RESOLVED / UNRESOLVABLE | Yes | No | Terminal outcome |
| resolutionMinutes | Integer | Yes | No | Resolution time (INTAKE to CLOSED/UNRESOLVABLE) |
| escalationCount | Integer | Yes | No | Escalation tier count |
| executorType | Enum: CSP / PLATFORM | Yes | No | Who resolved — per SR-M-01, only CSP signals count toward CSP SLA |
| reclassifiedToPlatform | Boolean | Yes | Yes | Set true if COMPLAINT_RECLASSIFIED_TO_PLATFORM received. Excludes from CSP SR domain count. |
| receivedAt | Instant | Yes | No | When QS received the signal |

**customer_rating_data** (per-connection rating data within eval windows):

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| id | UUID | Yes | No | Primary key |
| connectionId | UUID | Yes | No | Connection ID |
| cspId | UUID | Yes | No | CSP at time of rating |
| rating | Integer | Yes | No | Customer rating 1-5 |
| cycleId | String | Yes | No | Evaluation cycle |
| submittedAt | Instant | Yes | No | Rating submission timestamp |

**connection_tracking** (QS internal view of connection lifecycle):

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| id | UUID | Yes | No | Primary key |
| connectionId | UUID | Yes | No | Connection identifier |
| cspId | UUID | Yes | Yes | Currently attributed CSP (updated on CL_CSP_CHANGED) |
| zoneId | String | Yes | Yes | Connection zone |
| connectionState | Enum: ACTIVE / PAUSED / DEACTIVATED | Yes | Yes | Current CL state as tracked by QS |
| activatedAt | Instant | No | No | First activation timestamp |
| deactivatedAt | Instant | No | Yes | Deactivation timestamp (set on DEACTIVATED) |
| updatedAt | Instant | Yes | Yes | Last update |

### 3.4 — Parameter Bindings

> **Binding model:** Batch — parameters bind at cycle start per SPR binding rules. All parameters below are loaded from configuration at the start of each evaluation cycle and remain fixed for the duration of that cycle.

**Owned parameters (Quality OS defines these — registered in SPR v1.17):**

| P-number | Name | Type | Default | Owner (OS) | Used in (spec section) | Description |
|---|---|---|---|---|---|---|
| P01 | QO_EVALUATION_WINDOW_DAYS | Integer | TBD (conservative: 14 days) | Quality OS | §3.2 all transitions, §2C timer | Rolling evaluation window (days). Tier 1 — Constitutional. |
| P02 | QO_SS_UPTIME_THRESHOLD | Decimal (%) | TBD (conservative: 90%) | Quality OS | §3.2 SS COMPLIANT threshold | Minimum uptime % for SS domain COMPLIANT. |
| P03 | QO_SR_RESOLUTION_RATE | Decimal (%) | TBD (conservative: 80%) | Quality OS | §3.2 SR domain transitions | Minimum resolution rate for SR domain COMPLIANT. |
| P04 | QO_IQ_INSTALL_SUCCESS_RATE | Decimal (%) | TBD (conservative: 80%) | Quality OS | §3.2 IQ domain, SS NON_COMPLIANT | Minimum installation success rate for IQ domain COMPLIANT. Also used as SS NON_COMPLIANT threshold (uptime below this = NON_COMPLIANT). |
| P05 | QO_SS_AT_RISK_THRESHOLD | Decimal (%) | TBD (conservative: 85%) | Quality OS | §3.2 SS domain AT_RISK | Uptime % below COMPLIANT but above NON_COMPLIANT. |
| P17_SS | QO_CHRONIC_WINDOW_SS | Integer (windows) | TBD (conservative: 6 windows) | Quality OS | §3.2 chronic escalation | Chronic AT_RISK window for SS. Must be > P01 x 2. |
| P17_SR | QO_CHRONIC_WINDOW_SR | Integer (windows) | TBD (conservative: 6 windows) | Quality OS | §3.2 chronic escalation | Chronic AT_RISK window for SR. |
| P17_IQ | QO_CHRONIC_WINDOW_IQ | Integer (windows) | TBD (conservative: 8 windows) | Quality OS | §3.2 chronic escalation | Chronic AT_RISK window for IQ. Longer due to lower signal density. |
| P18 | QO_INSTALL_SAMPLE_MIN | Integer | TBD (conservative: 3 installs) | Quality OS | §3.2 IQ domain guard, INV-QUAL-10 | Minimum installation sample for IQ evaluation. |
| P122 | QU_TELEMETRY_MIN_COVERAGE | Decimal (%) | 80% | Quality OS | §3.2 telemetry gate, INV-QUAL-11 | Minimum telemetry coverage. Below triggers INSUFFICIENT_DATA. |
| P123 | QU_MAX_CONTIGUOUS_GAP | Integer (hours) | 2 hours | Quality OS | §3.2 telemetry gate | Maximum contiguous telemetry gap before INSUFFICIENT_DATA. |
| P124 | QU_TELEMETRY_GAP_TOLERANCE | String | "3 in 6 cycles" | Quality OS | §4 TELEMETRY_RELIABILITY_BREACH | Max gap occurrences before breach event emitted to ES. |
| P125 | QU_IQ_ONTIME_RATE | Decimal (%) | TBD (conservative: 80%) | Quality OS | §3.2 IQ domain | Minimum on-time installation rate for IQ domain. |
| P126 | QU_SS_SPEED_THRESHOLD | Decimal (Mbps) | TBD (conservative: 5 Mbps) | Quality OS | §3.2 SS domain | Minimum speed for SS domain compliance. |
| P127 | QU_SS_LATENCY_THRESHOLD | Integer (ms) | TBD (conservative: 200 ms) | Quality OS | §3.2 SS domain | Maximum latency for SS domain compliance. |
| P128 | QU_SR_MAX_UNSERVICED | Integer (hours) | TBD (conservative: 48 hours) | Quality OS | §3.2 SR domain | Maximum unserviced complaint duration ceiling. |
| P129 | QU_SR_REPEAT_WINDOW | Integer (days) | TBD (conservative: 14 days) | Quality OS | §3.2 SR domain | Window for repeat complaint detection. |
| P130 | QU_CE_RATING_THRESHOLD | Decimal | TBD (conservative: 3.0) | Quality OS | §3.2 CE domain | Minimum average customer rating for CE COMPLIANT. |
| P131 | QU_CE_COMPLAINT_RATIO | Decimal | TBD (conservative: 0.5) | Quality OS | §3.2 CE domain | Maximum complaint-to-connection ratio for CE COMPLIANT. |

> **Zone-class threshold selection (Quality OS v1.9):** SS parameters P02, P05, P126, P127 are zone-class-differentiated. ZC-A (urban/dense): standard. ZC-B (semi-urban): relaxed. ZC-C (rural/Bharat): adjusted baselines. Zone classification to threshold mapping configured in SPR. evaluation_cycle_scanner loads zone-appropriate parameter set at cycle start.

**Additional QS-owned parameters (registered in SPR v1.17 — formerly unregistered local constants):**

| P-number | Name | Type | Default | Owner (OS) | Used in (spec section) | Description |
|---|---|---|---|---|---|---|
| P177 | QS_SR_BREACH_COUNT_AT_RISK | Integer | 3 breaches | Quality OS | §3.2 SR domain AT_RISK threshold | SR breach count threshold for AT_RISK transition. |
| P178 | QS_SR_BREACH_COUNT_NON_COMPLIANT | Integer | 5 breaches | Quality OS | §3.2 SR domain NON_COMPLIANT threshold | SR breach count threshold for NON_COMPLIANT transition. |
| P179 | QS_IQ_BREACH_THRESHOLD | Decimal (%) | 15% | Quality OS | §3.2 IQ domain AT_RISK threshold | IQ rework/failure rate threshold for AT_RISK transition. |
| P180 | QS_IQ_REWORK_RATE_THRESHOLD | Decimal (%) | 25% | Quality OS | §3.2 IQ domain NON_COMPLIANT threshold | IQ rework/failure rate threshold for NON_COMPLIANT transition. |
| P181 | QS_RECOVERY_WINDOW_CE | Integer (windows) | 3 windows | Quality OS | §3.2 recovery AT_RISK -> COMPLIANT | Consecutive compliant windows required for AT_RISK -> COMPLIANT recovery. |
| P182 | QS_RECOVERY_WINDOW_II | Integer (windows) | 3 windows | Quality OS | §3.2 recovery NON_COMPLIANT -> AT_RISK | Consecutive improved windows required for NON_COMPLIANT -> AT_RISK recovery. |
| P183 | QS_PATTERN_MINIMUM | Integer | 5 connections | Quality OS | §3.2 evaluation guard | Minimum active connections for evaluation eligibility. |
| P184 | QS_COMPOSITE_AT_RISK_TRIGGER | Integer (domains) | 2 domains | Quality OS | §3.2 composite AT_RISK derivation | Number of AT_RISK domains to trigger composite AT_RISK. |
| P185 | QS_COMPOSITE_NON_COMPLIANT_TRIGGER | Integer (domains) | 3 domains | Quality OS | §3.2 composite NON_COMPLIANT derivation | Number of simultaneous AT_RISK domains to trigger composite NON_COMPLIANT. |
| P186 | QS_CE_CHRONIC_WINDOW | Integer (windows) | 6 windows | Quality OS | §3.2 chronic escalation (CE domain) | Chronic AT_RISK window for Complaint Experience domain. Registered as P17_CE equivalent. |

**OS doc parameter still unregistered in SPR (Quality OS v1.9 internal reference — see §12 OI-QS-05):**

> **Temporary assumption (pending Satyam approval):** Until SPR amendment registers a new P-number for P16, implement as named application.yml constant with WARN at startup per template TBD rule. Conservative default (most permissive safe value — no irreversible consequences):

| Local constant | Concept | Default | Open Issue |
|---|---|---|---|
| P16_local | Pull Ratio Review Threshold | 50% | OI-QS-05 |

**External reads (parameters owned by other OSes but consumed by this service):**

| P-number | Name | Owner (OS) | Used in (spec section) | How consumed |
|---|---|---|---|---|
| P15 | EO_VISIBILITY_DELAY_DAYS | Enforcement OS | §1 INV-QUAL-08 (reference only) | QS does NOT consume P15 directly. QS records assessedAt timestamp. ES owns P15 enforcement. Documented here for traceability only — QS has zero runtime dependency on P15. |

#### OS Parameter Traceability

> **Purpose:** Maps every Quality OS v1.9 conceptual parameter (P01-P18) to its SPR-registered equivalent. OS P-numbers are authoring-time references; SPR P-numbers are the runtime-authoritative identifiers.

| OS Conceptual ID | OS Description | SPR Registered ID | SPR Name | Notes |
|---|---|---|---|---|
| OS P01 | Evaluation window (days) | P01 | QO_EVALUATION_WINDOW_DAYS | Direct 1:1 mapping. |
| OS P02 | SS uptime COMPLIANT threshold | P02 | QO_SS_UPTIME_THRESHOLD | Direct 1:1 mapping. |
| OS P03 | SS Uptime At Risk | P05 | QO_SS_AT_RISK_THRESHOLD | **WARNING: OS P03 (SS Uptime At Risk) maps to SPR P05 (QO_SS_AT_RISK_THRESHOLD). The numeric IDs differ because SPR registration occurred independently from OS numbering. The SEMANTIC MEANING is unchanged — this is an SS At Risk threshold in both contexts. Do not confuse SPR P03 with OS P03.** |
| OS P04 | IQ install success rate / SS NON_COMPLIANT threshold | P04 | QO_IQ_INSTALL_SUCCESS_RATE | Direct 1:1 mapping. |
| OS P05 | SR Resolution Window | P03 | QO_SR_RESOLUTION_RATE | **WARNING: OS P05 (SR Resolution Window) maps to SPR P03 (QO_SR_RESOLUTION_RATE). Same caveat — numeric ID swap, semantic meaning unchanged.** |
| OS P06 | SR breach count AT_RISK | P177 | QS_SR_BREACH_COUNT_AT_RISK | OS P06 collided with EO param in SPR; reassigned to P177. |
| OS P07 | SR breach count NON_COMPLIANT | P178 | QS_SR_BREACH_COUNT_NON_COMPLIANT | OS P07 collided with EO param in SPR; reassigned to P178. |
| OS P08 | IQ breach threshold (AT_RISK) | P179 | QS_IQ_BREACH_THRESHOLD | OS P08 collided with EO param in SPR; reassigned to P179. |
| OS P09 | IQ rework rate threshold (NON_COMPLIANT) | P180 | QS_IQ_REWORK_RATE_THRESHOLD | OS P09 collided with CO param in SPR; reassigned to P180. |
| OS P10 | Recovery window AT_RISK -> COMPLIANT | P181 | QS_RECOVERY_WINDOW_CE | OS P10 collided with CO param in SPR; reassigned to P181. Note: Despite the name suffix (_CE), this parameter applies to ALL domains. It is the cross-domain equivalent of OS P10, not a domain-specific parameter. SPR rename filed. **IMPLEMENTATION NOTE:** When implementing, use the OS semantic name (RECOVERY_WINDOW_FROM_AT_RISK) in code comments and variable names. The SPR key (QS_RECOVERY_WINDOW_CE) is the config lookup key only. SPR rename to QS_RECOVERY_WINDOW_FROM_AT_RISK has been filed. |
| OS P11 | Recovery window NON_COMPLIANT -> AT_RISK | P182 | QS_RECOVERY_WINDOW_II | OS P11 collided with CO param in SPR; reassigned to P182. Note: Despite the name suffix (_II), this parameter applies to ALL domains. It is the cross-domain equivalent of OS P11, not a domain-specific parameter. SPR rename filed. **IMPLEMENTATION NOTE:** When implementing, use the OS semantic name (RECOVERY_WINDOW_FROM_NON_COMPLIANT) in code comments and variable names. The SPR key (QS_RECOVERY_WINDOW_II) is the config lookup key only. SPR rename to QS_RECOVERY_WINDOW_FROM_NON_COMPLIANT has been filed. |
| OS P12 | Pattern minimum connections | P183 | QS_PATTERN_MINIMUM | OS P12 collided with CO param in SPR; reassigned to P183. |
| OS P13 | Composite AT_RISK trigger (domain count) | P184 | QS_COMPOSITE_AT_RISK_TRIGGER | OS P13 collided with CO param in SPR; reassigned to P184. |
| OS P14 | Composite NON_COMPLIANT trigger (domain count) | P185 | QS_COMPOSITE_NON_COMPLIANT_TRIGGER | OS P14 collided with CO param in SPR; reassigned to P185. |
| OS P17-CE | Chronic AT_RISK window (CE domain) | P186 | QS_CE_CHRONIC_WINDOW | New domain from BDN-QU-04. Registered as P17_CE equivalent. |
| OS P18 | Install sample minimum | P18 | QO_INSTALL_SAMPLE_MIN | Direct 1:1 mapping. |

---

## §4 — Event Emission Rules

> **AGENT RULE:** Publish exactly these domain events with exactly these fields via Spring ApplicationEventPublisher inside a @Transactional method. No additional events. No additional fields. New events require ESR registration — flag, do not create.

> **CANONICAL vs INTERNAL:** Events classified as CANONICAL are ESR-registered, cross-service, dispatched via HttpRoutingPublisher. Events classified as INTERNAL are service-only, consumed within QS's own process, never dispatched externally. Internal events must NOT be published via HttpRoutingPublisher.

**How emission works:** Business code calls `events.publishEvent(new SomeEvent(...))` inside `@Transactional`. Spring Modulith persists the event in `event_publication` in the same DB transaction. After commit, Modulith triggers HttpRoutingPublisher for CANONICAL events. Business code has zero awareness of dispatch.

---

### Event: QUAL_STATE_AT_RISK

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** (re-processing produces same state, no external side effects) |
| OS Source | Quality OS v1.9 §8.1 (emitted events) |
| Authorised emitter | Quality Service (QS) — confirmed against ESR v2.19 Event Authority Registry |
| Java record name | `QualStateAtRisk` |
| Trigger condition | Domain-level transition to AT_RISK during evaluation cycle closure. Emitted per-domain — one event per degraded domain. |
| Idempotency key | cspId + cycleId + slaDomain + "AT_RISK" |
| Emit timing | **TRANSACTIONAL** — publishEvent() called inside @Transactional, guaranteed atomic with state write, dispatched after commit by Modulith. |
| Routing targets (assertion) | enforcement-svc (req), allocation-svc (req), CIS (intervention-svc, req per ESR), exit-svc, projection layer |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by QS at publication time |
| aggregateType | String | Yes | "CspQuality" |
| cspId | String (UUID) | Yes | CSP whose quality state is AT_RISK |
| zoneId | String | Yes | Zone in which quality assessment applies |
| slaDomain | Enum: INSTALLATION_INTEGRITY / SERVICE_STABILITY / SERVICE_RESOLUTION / COMPLAINT_EXPERIENCE | Yes | SLA domain triggering AT_RISK state |
| measurementCycle | String | Yes | Cycle reference for this assessment |
| assessedAt | Instant | Yes | Timestamp of quality assessment |
| actor | String | Yes | "quality-svc" (system-triggered evaluation) |
| correlationId | String | Yes | From MDC — Micrometer traceId |
| causationId | String | No | From MDC — X-Causation-Event-Id header (null for timer-triggered evaluations) |
| occurredAt | Instant | Yes | Publication timestamp |

**Event ordering rule:** Downstream handlers must enforce ordering per cspId partition key. Events for the same cspId must be processed in commit order.

**Validation failures — publication must be rejected if:**
- cspId absent -> reject with ERR_QS_INVALID_PAYLOAD
- slaDomain not in enum -> reject with ERR_QS_INVALID_DOMAIN
- measurementCycle absent -> reject with ERR_QS_INVALID_CYCLE

---

### Event: QUAL_STATE_NON_COMPLIANT

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| OS Source | Quality OS v1.9 §8.1 (emitted events) |
| Authorised emitter | Quality Service (QS) — confirmed against ESR v2.19 |
| Java record name | `QualStateNonCompliant` |
| Trigger condition | Domain-level transition to NON_COMPLIANT during evaluation cycle closure (threshold breach OR chronic P17 escalation). Emitted per-domain. |
| Idempotency key | cspId + cycleId + slaDomain + "NON_COMPLIANT" |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | enforcement-svc (req), allocation-svc (req), CIS (intervention-svc, req per ESR), capacity-svc, projection layer |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by QS at publication time |
| aggregateType | String | Yes | "CspQuality" |
| cspId | String (UUID) | Yes | CSP in NON_COMPLIANT state |
| zoneId | String | Yes | Zone of assessment |
| slaDomain | Enum: INSTALLATION_INTEGRITY / SERVICE_STABILITY / SERVICE_RESOLUTION / COMPLAINT_EXPERIENCE | Yes | SLA domain triggering NON_COMPLIANT |
| priorState | Enum: AT_RISK / COMPLIANT | Yes | Domain state immediately before NON_COMPLIANT (WHY: distinguishes threshold breach from chronic escalation) |
| measurementCycle | String | Yes | Cycle reference |
| assessedAt | Instant | Yes | Timestamp of assessment |
| actor | String | Yes | "quality-svc" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures — publication must be rejected if:**
- priorState = NON_COMPLIANT -> reject (not a new state change) with ERR_QS_NO_TRANSITION
- slaDomain not in enum -> reject with ERR_QS_INVALID_DOMAIN

---

### Event: QUAL_STATE_COMPLIANT

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| OS Source | Quality OS v1.9 §8.1 (emitted events) |
| Authorised emitter | Quality Service (QS) — confirmed against ESR v2.19 |
| Java record name | `QualStateCompliant` |
| Trigger condition | Domain-level transition from AT_RISK or NON_COMPLIANT to COMPLIANT during evaluation cycle closure. NOT emitted for domains already COMPLIANT (COMPLIANT -> COMPLIANT = no event). |
| Idempotency key | cspId + cycleId + slaDomain + "COMPLIANT" |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | enforcement-svc (req), CIS (intervention-svc, req per ESR), projection layer |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by QS |
| aggregateType | String | Yes | "CspQuality" |
| cspId | String (UUID) | Yes | CSP returning to compliant state |
| zoneId | String | Yes | Zone of assessment |
| slaDomain | Enum: INSTALLATION_INTEGRITY / SERVICE_STABILITY / SERVICE_RESOLUTION / COMPLAINT_EXPERIENCE | Yes | SLA domain for which COMPLIANT is asserted |
| measurementCycle | String | Yes | Cycle in which COMPLIANT assessed |
| priorState | Enum: AT_RISK / NON_COMPLIANT | Yes | Quality state in immediately prior cycle (WHY: ES needs this for posture recalculation) |
| compliantSince | Instant | Yes | Timestamp of COMPLIANT assessment for this cycle |
| assessedAt | Instant | Yes | Timestamp of event emission |
| actor | String | Yes | "quality-svc" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures — publication must be rejected if:**
- priorState = COMPLIANT -> reject (not a transition) with ERR_QS_NO_TRANSITION

---

### Event: EVALUATION_CYCLE_CLOSED

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| OS Source | Quality OS v1.9 §8.1 (emitted events) |
| Authorised emitter | Quality Service (QS) — confirmed against ESR v2.19 |
| Java record name | `EvaluationCycleClosed` |
| Trigger condition | Evaluation cycle completes for a CSP — all domains scored, composite derived, assessment history written. This is the sole economically authoritative quality signal. ES and CS wait for it. |
| Idempotency key | cspId + cycleId |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | enforcement-svc (req), compensation-svc (req), projection layer |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by QS |
| aggregateType | String | Yes | "CspQuality" |
| cspId | String (UUID) | Yes | CSP whose evaluation cycle is complete |
| cycleId | String | Yes | Canonical cycle identifier |
| domainResults | List[DomainResult] | Yes | Per-domain evaluation: exactly 4 entries. |
| overallQualityState | Enum: COMPLIANT / AT_RISK / NON_COMPLIANT / RECOVERY / NOT_EVALUABLE_ZERO_BASE / INSUFFICIENT_DATA | Yes | Composite quality state for the cycle |

| pullRatio | Decimal | Yes | Pull Ratio system health metric for this cycle |
| closedAt | Instant | Yes | Timestamp of cycle closure |
| actor | String | Yes | "quality-svc" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

**DomainResult nested record:**

| Field name | Type | Required | Description |
|---|---|---|---|
| domain | Enum: INSTALLATION_INTEGRITY / SERVICE_STABILITY / SERVICE_RESOLUTION / COMPLAINT_EXPERIENCE | Yes | SLA domain |
| state | Enum: COMPLIANT / AT_RISK / NON_COMPLIANT / INSUFFICIENT_DATA / SUSPENDED / NOT_EVALUABLE_ZERO_BASE | Yes | Domain result for this cycle |
| score | Decimal | No | Domain metric score (null if INSUFFICIENT_DATA, SUSPENDED, or ZERO_BASE) |
| measurementWindowStart | Instant | Yes | Window start |
| measurementWindowEnd | Instant | Yes | Window end |

**Economic authority:** EVALUATION_CYCLE_CLOSED is the sole economically authoritative quality signal. ES consequence logic waits for this event. CS bonus evaluation uses this event.

**Validation failures — publication must be rejected if:**
- cspId absent -> reject with ERR_QS_INVALID_PAYLOAD
- domainResults does not contain exactly 4 entries -> reject with ERR_QS_INCOMPLETE_DOMAIN_RESULTS
- cycleId absent -> reject with ERR_QS_INVALID_CYCLE

---

### Event: TELEMETRY_RELIABILITY_BREACH

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| OS Source | Quality OS v1.9 §8.1 (emitted events — telemetry reliability) |
| Authorised emitter | Quality Service (QS) — confirmed against ESR v2.19 |
| Java record name | `TelemetryReliabilityBreach` |
| Trigger condition | Telemetry gap occurrences for a CSP exceed P124 tolerance threshold across rolling cycles. Distinct from per-cycle INSUFFICIENT_DATA — this is a pattern-based signal to Enforcement. |
| Idempotency key | cspId + cycleId + "TELEMETRY_BREACH" |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | enforcement-svc (req), projection layer |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by QS |
| aggregateType | String | Yes | "CspQuality" |
| cspId | String (UUID) | Yes | CSP with telemetry reliability issue |
| gapCount | Integer | Yes | Number of telemetry gaps in measurement window |
| gapTolerance | String | Yes | P124 value applied (e.g., "3 in 6 cycles") |
| evaluationWindow | String | Yes | Window in which gaps occurred |
| breachedAt | Instant | Yes | Timestamp of breach detection |
| actor | String | Yes | "quality-svc" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures — publication must be rejected if:**
- gapCount < 1 -> reject with ERR_QS_INVALID_GAP_COUNT

---

### Event: COMPLAINT_VOLUME_ANOMALY_FLAG

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, but projection layer only — NOT cross-service enforcement/compensation) |
| Replay safety | **REPLAY-SAFE** |
| OS Source | Quality OS v1.9 §8.1 (emitted events — anomaly visibility) |
| Authorised emitter | Quality Service (QS) — confirmed against ESR v2.19 |
| Java record name | `ComplaintVolumeAnomalyFlag` |
| Trigger condition | complaint_count = 0 AND zone/CSP historically non-zero during evaluation cycle. Visibility only per INV-QUAL-19. |
| Idempotency key | cspId + cycleId + "ANOMALY_FLAG" |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | projection layer ONLY (required: false). **EXPLICIT PROHIBITION: Must NOT route to enforcement-svc or compensation-svc per INV-QUAL-19, Routing Registry v1.10 entry #30.** |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by QS |
| aggregateType | String | Yes | "CspQuality" |
| cspId | String (UUID) | Yes | CSP with anomaly |
| zoneId | String | Yes | Zone of anomaly |
| currentVolume | Integer | Yes | Current complaint count (0) |
| historicalBaseline | Decimal | Yes | Historical average complaint volume |
| anomalyDetectedAt | Instant | Yes | Timestamp of detection |
| actor | String | Yes | "quality-svc" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

> **ROUTING PROHIBITION:** This event has `required: false` in Routing Registry v1.10 (entry #30). There is NO routing entry to enforcement-svc or compensation-svc. If any routing configuration routes this event to ES or CS, that is a deployment error per INV-QUAL-19, RR-06, and BDN-QU-03. Verified by §11.5 S-09.

---

### Event: CUSTOMER_RATING_SUBMITTED

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, but self-consumed via @EventListener — no external routing to required consumers) |
| Replay safety | **REPLAY-SAFE** |
| OS Source | Quality OS v1.9 §8.1 (emitted events — customer rating) |
| Authorised emitter | Quality Service (QS — via Customer App surface) — confirmed against ESR v2.19 |
| Java record name | `CustomerRatingSubmitted` |
| Trigger condition | Customer submits a rating via Customer App. QS receives the submission via external command endpoint (§6) and publishes as a domain event for self-consumption (COMPLAINT_EXPERIENCE domain scoring). |
| Idempotency key | connectionId + submittedAt |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | QS (self-consumed via @EventListener), projection layer (non-required) |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by QS |
| aggregateType | String | Yes | "ConnectionQuality" |
| connectionId | String (UUID) | Yes | Connection being rated |
| customerId | String (UUID) | Yes | Customer submitting rating |
| cspId | String (UUID) | Yes | CSP at time of rating |
| zoneId | String | Yes | Connection zone |
| rating | Integer | Yes | 1-5 inclusive. Reject if outside range. |
| submittedAt | Instant | Yes | Rating submission timestamp |
| actor | String | Yes | customerId (customer-initiated action) |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures — publication must be rejected if:**
- rating < 1 or rating > 5 -> reject with ERR_QS_INVALID_RATING

---

### Event: QUAL_STATE_RECOVERY

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| OS Source | Quality OS v1.9 §8.1 (emitted events — recovery signal) |
| Authorised emitter | Quality Service (QS) — confirmed against ESR v2.19 |
| Java record name | `QualStateRecovery` |
| Trigger condition | CSP composite state transitions to RECOVERY (all domains improved to COMPLIANT thresholds, recovery window begins counting). Advisory to ES — pauses enforcement consequence progression. |
| Idempotency key | cspId + cycleId + "RECOVERY" |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | enforcement-svc (req), projection layer |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by QS |
| aggregateType | String | Yes | "CspQuality" |
| cspId | String (UUID) | Yes | CSP entering recovery |
| recoveringFrom | Enum: NON_COMPLIANT / AT_RISK | Yes | State from which recovery began (WHY: ES uses this to determine hold posture) |
| recoveryCycleCount | Integer | Yes | Number of recovery cycles required |
| recoveryStartedAt | Instant | Yes | Timestamp when recovery state entered |
| actor | String | Yes | "quality-svc" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

**Governance:** ES pauses consequence progression while QUAL_STATE_RECOVERY is active.

---

### Event: EVALUATION_CYCLE_STATE_CHANGED (INTERNAL)

| Field | Value |
|---|---|
| Event class | **N/A — INTERNAL** |
| Classification | **INTERNAL** (service-only, no HttpRoutingPublisher dispatch) |
| Replay safety | **REPLAY-SAFE** |
| OS Source | N/A — internal implementation detail, not derived from OS event list |
| Authorised emitter | Quality Service (QS) — internal only |
| Java record name | `EvaluationCycleStateChanged` |
| Trigger condition | Any composite state change during evaluation — used for internal audit trail and @EventListener decoupling within QS process. |
| Idempotency key | cspId + cycleId + previousState + newState |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | NONE — internal only. Must NOT be dispatched via HttpRoutingPublisher. |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by QS |
| aggregateType | String | Yes | "CspQuality" |
| cspId | String (UUID) | Yes | CSP whose state changed |
| previousState | Enum: COMPLIANT / AT_RISK / NON_COMPLIANT / RECOVERY | Yes | Composite state before change |
| newState | Enum: COMPLIANT / AT_RISK / NON_COMPLIANT / RECOVERY | Yes | Composite state after change |
| cycleId | String | Yes | Evaluation cycle |
| changedAt | Instant | Yes | Timestamp of state change |
| actor | String | Yes | "quality-svc" |
| correlationId | String | Yes | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

> **ROUTING PROHIBITION:** This is an INTERNAL event. It must NEVER be dispatched via HttpRoutingPublisher. It must NOT appear in routing registry configuration. It is used for in-process decoupling and audit only. Verified by §11.5 S-09.

---

> **OS §9.2 Signal Coverage:** QUAL_TRIGGER_METRIC_PUBLISH (continuous domain metrics to Data Access & Dashboard OS) is delivered via the projection layer CDC pipeline (event_publication_archive → Fivetran → Snowflake → dashboard views), not as a discrete domain event. This satisfies the OS Writes-To obligation through architectural mechanism rather than explicit event emission.

---

## §5 — Event Consumption Rules

> **AGENT RULE:** Implement an HTTP endpoint for every event listed. ServiceAuthorizationFilter handles authorization automatically. For HTTP calls received that do not map to a listed endpoint: return 404. Log UNLISTED_EVENT_RECEIVED with caller, endpoint, and payload summary. Silent acceptance of unlisted events is not acceptable.

---

### Consumed event: CL_CONNECTION_ACTIVATED

| Field | Value |
|---|---|
| OS Source | Quality OS v1.9 §9.1 Reads-From (CL connection lifecycle signals) |
| Published by | Connection Lifecycle Service (CLS — connection-svc) |
| HTTP endpoint | POST /quality/connection-activated |
| State derivation | **TRUTH-DERIVED** — QS recomputes active connection count from current store + incoming event. Not sequence-dependent. |
| Authorization | ServiceAuthorizationFilter verifies caller is connection-svc via Permit.io. Unauthorized caller -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | connectionId must be non-null. cspId must be non-null. zoneId must be non-null. activatedAt must be non-null. **IQ derivation (OI-QS-09):** When activationSource = INITIAL, this event counts as a successful first-install signal for INSTALLATION_INTEGRITY domain scoring. Track in connection_tracking with installOutcome = SUCCESS. Combined with CL_CONNECTION_REQUESTED (entryReason = RETRY) signals to compute first-install success rate and rework rate for IQ domain evaluation. |
| Action on receipt | If cspId does not exist in sla_states: Create new sla_states record with compositeState=COMPLIANT, all 4 domain states=COMPLIANT, activeConnectionCount=1, all P17 counters=0, recoveryWindowCounter=0, cycleStatus=OPEN. Log QS_CSP_INITIALIZED. If cspId already exists: Increment activeConnectionCount (existing behavior). Create or update connection_tracking record with connectionState = ACTIVE. If activationSource = INITIAL, record as successful first-install for IQ domain scoring. If this is the first active connection (ZERO_BASE -> has-connections), mark CSP as eligible for evaluation in next cycle. |
| Guard condition | connectionId must not already be tracked as ACTIVE in connection_tracking. |
| Guard failure behavior | If connectionId already ACTIVE: return 200 (idempotent). Log QS_CONNECTION_ALREADY_ACTIVE. No state change. |
| Idempotency check | processed_events check using eventId before any state write. Duplicate -> return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in CLS retries this dispatch automatically on restart if non-2xx. |

**Inbound payload fields (from ESR v2.19 — CL_CONNECTION_ACTIVATED):**

| Field name | Type | Required | Description |
|---|---|---|---|
| connectionId | UUID | Yes | Activated connection |
| customerId | UUID | Yes | Connection's customer |
| cspId | UUID | Yes | Assigned CSP at activation |
| zoneId | String | Yes | Connection's zone |
| activationSource | Enum: INITIAL / RESUME | Yes | INITIAL = first activation from install (first-install signal for IQ domain per OI-QS-09). RESUME = recharge resume. Per CLS-B4 canonical enum. |
| activatedAt | Instant | Yes | Timestamp of ACTIVE state entry |

> **activationSource semantics:** INITIAL = first install (counts as first-install signal for IQ domain per OI-QS-09). RESUME = recharge resume after pause (increment activeConnectionCount, do NOT count as first-install signal for IQ domain).

---

### Consumed event: CL_CONNECTION_REQUESTED

| Field | Value |
|---|---|
| OS Source | Quality OS v1.9 §9.1 Reads-From (CL connection lifecycle signals) |
| Published by | Connection Lifecycle Service (CLS — connection-svc) |
| HTTP endpoint | POST /quality/connection-requested |
| State derivation | **TRUTH-DERIVED** — QS records retry signal for IQ domain scoring. Not sequence-dependent. |
| Authorization | ServiceAuthorizationFilter verifies caller is connection-svc via Permit.io. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | connectionId must be non-null. cspId must be non-null. zoneId must be non-null. **IQ derivation (OI-QS-09):** When entryReason = RETRY, this event counts as a rework/retry signal for INSTALLATION_INTEGRITY domain scoring. QS tracks retry counts per CSP per evaluation window to compute IQ rework rate against P179/P180 thresholds. |
| Action on receipt | If entryReason = RETRY: record retry signal for IQ domain rework rate calculation in current evaluation window for this CSP. Increment retry count for the CSP+zoneId in the current cycle. If entryReason is not RETRY: return 200, no QS action (other entry reasons are not relevant to IQ domain). |
| Guard condition | connectionId must be non-null. entryReason must be valid enum. |
| Guard failure behavior | If connectionId null or entryReason invalid: return 400. Log QS_INVALID_CONNECTION_REQUESTED. |
| Idempotency check | processed_events check using eventId. Duplicate -> return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in CLS retries on restart. |

**Inbound payload fields (from ESR v2.19 — CL_CONNECTION_REQUESTED):**

| Field name | Type | Required | Description |
|---|---|---|---|
| connectionId | UUID | Yes | Requested connection |
| customerId | UUID | Yes | Customer requesting |
| cspId | UUID | Yes | Target CSP |
| zoneId | String | Yes | Connection zone |
| entryReason | Enum: INITIAL / RETRY / REACTIVATION | Yes | Reason for connection request. RETRY = rework signal for IQ domain. |
| requestedAt | Instant | Yes | Timestamp of request |

---

### Consumed event: CL_CONNECTION_PAUSED

| Field | Value |
|---|---|
| OS Source | Quality OS v1.9 §9.1 Reads-From (CL connection lifecycle signals) |
| Published by | Connection Lifecycle Service (CLS — connection-svc) |
| HTTP endpoint | POST /quality/connection-paused |
| State derivation | **TRUTH-DERIVED** — QS recomputes from current store. |
| Authorization | ServiceAuthorizationFilter verifies caller is connection-svc via Permit.io. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | connectionId must be non-null. cspId must be non-null. |
| Action on receipt | Update connection_tracking: set connectionState = PAUSED. Connection continues to count proportionally for current evaluation window (mid-window participation per BDN-QU-02, Quality OS v1.9 §5.3). Do NOT decrement activeConnectionCount on PAUSED — only on DEACTIVATED. |
| Guard condition | connectionId must exist in connection_tracking. |
| Guard failure behavior | If connectionId not found: return 200 (tolerant — connection may predate QS). Log QS_CONNECTION_NOT_TRACKED. No state change. |
| Idempotency check | processed_events check using eventId. Duplicate -> return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in CLS retries on restart. |

**Inbound payload fields (from ESR v2.19 — CL_CONNECTION_PAUSED):**

| Field name | Type | Required | Description |
|---|---|---|---|
| connectionId | UUID | Yes | Paused connection |
| cspId | UUID | Yes | Assigned CSP |
| zoneId | String | Yes | Connection's zone |
| pauseTrigger | Enum: RECHARGE_EXPIRED | Yes | Pause trigger reason |
| pausedAt | Instant | Yes | Timestamp of PAUSED state entry |
| pauseEpisodeCount | Integer | Yes | Count of PAUSED episodes |

---

### ~~Consumed event: CL_STATE_CHANGED~~ — REMOVED (CLS-B1)

> **CLS-B1:** CL_STATE_CHANGED reclassified from FACT to INTERNAL in ESR v2.9. No external routing. QS connection lifecycle tracking (active count, pause, deactivation) is covered by specific typed events: CL_CONNECTION_ACTIVATED, CL_CONNECTION_PAUSED, CL_CSP_CHANGED, CL_CONNECTION_REQUESTED. **Deactivation detection** (previously newState=DEACTIVATED) is migrated to the new CL_CONNECTION_DEACTIVATED consumed event below. Endpoint POST /quality/connection-state-changed is retired.

### Consumed event: CL_CONNECTION_DEACTIVATED (NEW — migrated from CL_STATE_CHANGED deactivation logic)

| Field | Value |
|---|---|
| OS Source | Quality OS v1.9 §9.1 Reads-From (CL connection lifecycle signals — deactivation) |
| Published by | Connection Lifecycle Service (CLS — connection-svc) |
| HTTP endpoint | POST /quality/connection-deactivated |
| State derivation | **TRUTH-DERIVED** — QS uses this for mid-window deactivation logic per Quality OS v1.9 §5.3 (BDN-QU-02). |
| Authorization | ServiceAuthorizationFilter verifies caller is connection-svc via Permit.io. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | connectionId must be non-null. cspId must be non-null. |
| Action on receipt | Decrement activeConnectionCount for CSP, set connection_tracking.connectionState = DEACTIVATED, set deactivatedAt. Apply proportional window participation (active days / window days). If remaining active_connections = 0 for CSP -> mark cycle as NOT_EVALUABLE_ZERO_BASE. |
| Guard condition | connectionId must be non-null. |
| Guard failure behavior | If connectionId not tracked in connection_tracking: return 200. Log QS_CONNECTION_NOT_TRACKED. No state change to sla_states. |
| Idempotency check | processed_events check using eventId. Duplicate -> return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in CLS retries on restart. |

**Inbound payload fields (from ESR v2.19 — CL_CONNECTION_DEACTIVATED):**

| Field name | Type | Required | Description |
|---|---|---|---|
| connectionId | UUID | Yes | Deactivated connection |
| cspId | UUID | Yes | CSP at time of deactivation |
| zoneId | String | Yes | Connection's zone |
| deactivationReason | String | Yes | WHY (USER_REQUEST / SYSTEM_DEACTIVATION / etc.) |
| completionType | String | Yes | HOW (TIMEOUT_P77 / NO_SETTLEMENT_REQUIRED) |
| deactivatedAt | ISO-8601 UTC | Yes | Timestamp of DEACTIVATED state entry |

---

### Consumed event: CL_CSP_CHANGED

| Field | Value |
|---|---|
| OS Source | Quality OS v1.9 §9.1 Reads-From (CL connection lifecycle signals — CSP reassignment) |
| Published by | Connection Lifecycle Service (CLS — connection-svc) |
| HTTP endpoint | POST /quality/csp-changed |
| State derivation | **TRUTH-DERIVED** — QS updates CSP attribution for connection. |
| Authorization | ServiceAuthorizationFilter verifies caller is connection-svc via Permit.io. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | connectionId must be non-null. previousCspId and newCspId must be non-null and different. |
| Action on receipt | Update connection_tracking.cspId to newCspId. Decrement activeConnectionCount for previousCspId, increment for newCspId. Quality data collected before reassignment remains attributed to previousCspId for that cycle (no retroactive reattribution per INV-QUAL-06). New data from changedAt onward attributed to newCspId. If previousCspId active_connections drops to 0, check for NOT_EVALUABLE_ZERO_BASE. |
| Guard condition | previousCspId must not equal newCspId (no-op check). |
| Guard failure behavior | If previousCspId = newCspId: return 200. Log QS_CSP_CHANGE_NOOP. No state change. |
| Idempotency check | processed_events check using eventId. Duplicate -> return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in CLS retries on restart. |

**Inbound payload fields (from ESR v2.19 — CL_CSP_CHANGED):**

| Field name | Type | Required | Description |
|---|---|---|---|
| connectionId | UUID | Yes | Connection whose CSP changed |
| previousCspId | UUID | Yes | CSP prior to reassignment |
| newCspId | UUID | Yes | CSP after reassignment |
| zoneId | String | Yes | Connection's zone |
| changedAt | Instant | Yes | Timestamp of change |
| reassignmentReason | Enum: EXIT_TRIGGERED / ENFORCEMENT_TRIGGERED / CAPACITY_TRIGGERED / QUALITY_TRIGGERED | Yes | Reason for reassignment |

---

### Consumed event: COMPLAINT_RESOLUTION_SIGNAL

| Field | Value |
|---|---|
| OS Source | Quality OS v1.9 §9.1 Reads-From (SRS complaint resolution signals) |
| Published by | Support & Resolution Service (SRS — resolution-svc) |
| HTTP endpoint | POST /quality/complaint-resolution-signal |
| State derivation | **TRUTH-DERIVED** — QS accumulates complaint resolution data for batch evaluation. Not sequence-dependent. |
| Authorization | ServiceAuthorizationFilter verifies caller is resolution-svc via Permit.io. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | complaintId must be non-null. connectionId must be non-null. resolutionOutcome must be valid enum (RESOLVED / UNRESOLVABLE). complaintResolutionMinutes must be >= 0. Per SR-M-01: only executorType = CSP signals contribute to CSP SLA. executorType = PLATFORM signals are recorded but excluded from CSP quality scoring. |
| Action on receipt | Store complaint resolution data in complaint_resolution_data table attributed to current evaluation cycle. Per SR-M-01 through SR-M-07: (1) If executorType = PLATFORM, record but exclude from CSP SLA scoring. (2) If executorType = CSP, include in SERVICE_RESOLUTION domain scoring. (3) Track escalationCount for pattern detection per SR-M-04. (4) Record resolutionMinutes as primary SLA metric per SR-M-03. (5) All outcomes weighted equally regardless of verificationMethod per SR-M-05. |
| Guard condition | complaintId must not already exist in complaint_resolution_data for same cycleId (per SR-M-06: exactly one signal per complaint). |
| Guard failure behavior | If complaintId already recorded for same cycle: return 200. Log QS_DUPLICATE_COMPLAINT_SIGNAL. No state change. |
| Idempotency check | processed_events check using eventId. Duplicate -> return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in SRS retries on restart. |

**Inbound payload fields (from ESR v2.19 — COMPLAINT_RESOLUTION_SIGNAL):**

| Field name | Type | Required | Description |
|---|---|---|---|
| complaintId | UUID | Yes | Canonical complaint identifier |
| connectionId | UUID | Yes | Connection |
| zoneId | UUID | Yes | Zone of connection |
| cspId | UUID | Conditional | CSP assigned at resolution. Null if executorType = PLATFORM. |
| primaryClass | Enum: SERVICE_ISSUE / INSTALLATION_DEFECT / SYSTEM_ANOMALY | Yes | Primary classification |
| secondarySubtype | String | Yes | Secondary subtype |
| resolutionOutcome | Enum: RESOLVED / UNRESOLVABLE | Yes | Terminal outcome |
| unresolvableReason | Enum | Conditional | Required when UNRESOLVABLE |
| verificationMethod | Enum: SYSTEM_VERIFIED / CUSTOMER_CONFIRMED / TIMEOUT_AUTO_RESOLVED | Conditional | Required when RESOLVED |
| customerVerificationOutcome | Enum: CUSTOMER_CONFIRMED / CUSTOMER_DENIED / CUSTOMER_UNVERIFIED / NOT_REQUIRED | Conditional | Required when RESOLVED |
| complaintResolutionMinutes | Integer | Yes | INTAKE to RESOLVED/UNRESOLVABLE clock |
| escalationCount | Integer | Yes | Escalation tiers triggered |
| verificationLatencyMinutes | Integer | Conditional | Null if UNRESOLVABLE |
| intakeChannel | Enum: CUSTOMER_APP / CALL_CENTER / TELEMETRY / SOCIAL / FIELD | Yes | Original intake channel |
| executorType | Enum: CSP / PLATFORM | Yes | Executor who resolved |
| lineageId | UUID | Yes | Complaint lineage identifier — groups related complaints across reopens |
| isReopen | Boolean | Yes | True if this complaint is a reopen of a prior complaint |
| reopenCount | Integer | Yes | Number of times this complaint lineage has been reopened (0 for original) |
| classifiedAt | Instant | Yes | Classification timestamp |
| resolvedAt | Instant | Conditional | Null if UNRESOLVABLE |
| closedAt | Instant | Yes | CLOSED/UNRESOLVABLE timestamp |

---

### Consumed event: DECLINE_PATTERN

| Field | Value |
|---|---|
| OS Source | Quality OS v1.10 §9.1 Reads-From (DAS decline pattern signals) |
| Published by | Demand & Allocation Service (DAS — allocation-svc) |
| HTTP endpoint | POST /quality/decline-pattern |
| State derivation | **TRUTH-DERIVED** — QS records pattern data for domain evaluation. |
| Authorization | ServiceAuthorizationFilter verifies caller is allocation-svc via Permit.io. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | cspId must be non-null. declineCount must be >= 1. zoneId must be non-null. |
| Action on receipt | Record decline pattern data for SERVICE_RESOLUTION and INSTALLATION_INTEGRITY domain evaluation. Decline patterns may signal systemic avoidance affecting quality scores. QS does not act on this directly — stored as measurement input for next evaluation cycle. |
| Guard condition | declineCount >= 1. |
| Guard failure behavior | If declineCount < 1: return 400. Log QS_INVALID_DECLINE_PATTERN. |
| Idempotency check | processed_events check using eventId. Duplicate -> return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in DAS retries on restart. |

**Inbound payload fields (from ESR v2.19 — DECLINE_PATTERN):**

| Field name | Type | Required | Description |
|---|---|---|---|
| cspId | String | Yes | CSP exhibiting decline pattern |
| zoneId | String | Yes | Zone of pattern detection |
| patternType | Enum | Yes | Type of decline pattern |
| declineCount | Integer | Yes | Count of declines in measurement window |
| measurementWindow | String | Yes | Period of measurement |
| detectedAt | Instant | Yes | Timestamp of detection |

---

### Consumed event: SRS_HEALTHY_WINDOW_CONFIRMED

| Field | Value |
|---|---|
| OS Source | Quality OS v1.9 §9.1 Reads-From (SRS pipeline health confirmation) |
| Published by | Support & Resolution Service (SRS — resolution-svc) |
| HTTP endpoint | POST /quality/srs-healthy-window-confirmed |
| State derivation | **TRUTH-DERIVED** — QS records SRS pipeline health status for evaluation cycle. |
| Authorization | ServiceAuthorizationFilter verifies caller is resolution-svc via Permit.io. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | windowStart and windowEnd must be non-null. healthy must be Boolean. Window must overlap with QS's current or recent evaluation cycle. |
| Action on receipt | Set srsHealthyWindowConfirmed = healthy on all CSP sla_states records whose current cycle overlaps with the confirmed window. If healthy = false: SERVICE_RESOLUTION domain score may be flagged as degraded (not INSUFFICIENT_DATA — partial measurement possible from available signals per Quality OS v1.9 §5.5). |
| Guard condition | Window period must be valid (windowStart < windowEnd). |
| Guard failure behavior | If invalid window: return 400. Log QS_INVALID_SRS_WINDOW. |
| Idempotency check | processed_events check using eventId. Duplicate -> return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in SRS retries on restart. |

**Inbound payload fields (from ESR v2.19 — SRS_HEALTHY_WINDOW_CONFIRMED):**

| Field name | Type | Required | Description |
|---|---|---|---|
| windowStart | Instant | Yes | Confirmed window start |
| windowEnd | Instant | Yes | Confirmed window end |
| healthy | Boolean | Yes | Whether SRS pipeline is healthy |
| confirmationMethod | String | Yes | Method of confirmation |

---

### Consumed event: COMPLAINT_RECLASSIFIED_TO_PLATFORM

| Field | Value |
|---|---|
| OS Source | Quality OS v1.9 §9.1 Reads-From (SRS complaint reclassification) |
| Published by | Support & Resolution Service (SRS — resolution-svc) |
| HTTP endpoint | POST /quality/complaint-reclassified-to-platform |
| State derivation | **TRUTH-DERIVED** — QS adjusts complaint attribution. Forward-effective only per INV-QUAL-06. |
| Authorization | ServiceAuthorizationFilter verifies caller is resolution-svc via Permit.io. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | complaintId must be non-null. connectionId must be non-null. cspId must be non-null (originally attributed CSP). |
| Action on receipt | Per BDN-SR-03 and Quality OS v1.9 §9.1: If complaint is in current (OPEN) evaluation window, set reclassifiedToPlatform = true in complaint_resolution_data — removes it from CSP SERVICE_RESOLUTION domain count. If evaluation window already CLOSED, credit the correction in the next open window (forward-effective only per INV-QUAL-06 — no retroactive score mutation). |
| Guard condition | complaintId should exist in complaint_resolution_data. |
| Guard failure behavior | If complaintId not found: return 200 (tolerant). Log QS_RECLASSIFIED_COMPLAINT_NOT_FOUND. Store for forward credit in next cycle. |
| Idempotency check | processed_events check using eventId. Duplicate -> return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in SRS retries on restart. |

**Inbound payload fields (from ESR v2.19 — COMPLAINT_RECLASSIFIED_TO_PLATFORM):**

| Field name | Type | Required | Description |
|---|---|---|---|
| complaintId | UUID | Yes | Reclassified complaint |
| connectionId | UUID | Yes | Connection |
| cspId | UUID | Yes | Originally attributed CSP |
| originalClass | Enum: SERVICE_ISSUE | Yes | Original classification |
| reclassifiedTo | Enum: PLATFORM_DEVICE_FAULT | Yes | New classification |
| evidenceMethod | String | Yes | Evidence method for reclassification |
| reclassifiedAt | Instant | Yes | Timestamp of reclassification |

---

### Consumed event: TELEMETRY_SNAPSHOT_AVAILABLE

| Field | Value |
|---|---|
| OS Source | Quality OS v1.9 §9.1 Reads-From (System Telemetry — formalized via OI-QS-08) |
| Published by | Telemetry Pipeline Service (telemetry-pipeline-svc — named surface) |
| HTTP endpoint | POST /quality/telemetry-snapshot-available |
| State derivation | **TRUTH-DERIVED** — QS ingests telemetry batch data for SERVICE_STABILITY domain scoring. Not sequence-dependent. |
| Authorization | ServiceAuthorizationFilter verifies caller is telemetry-pipeline-svc via Permit.io. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | cspId must exist in sla_states. evaluationWindowStart and evaluationWindowEnd must match the current open evaluation cycle for this cspId+zoneId. connections array max 100 entries (telemetry-pipeline-svc chunks by zone). Each connection entry must contain connectionId, uptimePct, avgSpeedMbps, avgLatencyMs, measurementCount. |
| Action on receipt | Ingest telemetry data for SERVICE_STABILITY domain scoring. For each connection in the connections array: store uptimePct, avgSpeedMbps, avgLatencyMs as measurement inputs for the current evaluation cycle. Update telemetryCoveragePercent on sla_states based on measurementCount coverage. These measurements feed SS domain scoring during evaluation_cycle_scanner execution. |
| Guard condition | Evaluation cycle must be OPEN for this cspId + zoneId. cycleStatus must not be CLOSED, NOT_EVALUABLE_ZERO_BASE, or INSUFFICIENT_DATA. |
| Guard failure behavior | If cycle not open: return 200 (idempotent — snapshot may arrive after cycle closed). Log QS_TELEMETRY_SNAPSHOT_CYCLE_NOT_OPEN. No state change. |
| Idempotency check | processed_events check using eventId (primary). Secondary business-key check: (cspId + zoneId + evaluationWindowStart) ensures no duplicate measurement data per window. Duplicate on either key -> return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Telemetry-pipeline-svc retries on non-2xx response. |

**Inbound payload fields (from telemetry-pipeline-svc):**

| Field name | Type | Required | Description |
|---|---|---|---|
| cspId | UUID | Yes | CSP whose telemetry is reported |
| zoneId | String | Yes | Zone of telemetry measurement |
| evaluationWindowStart | Instant (ISO-8601) | Yes | Start of the evaluation window this snapshot covers |
| evaluationWindowEnd | Instant (ISO-8601) | Yes | End of the evaluation window this snapshot covers |
| connections | Array (max 100) | Yes | Per-connection telemetry measurements, chunked by zone |

**connections array entry:**

| Field name | Type | Required | Description |
|---|---|---|---|
| connectionId | UUID | Yes | Connection measured |
| uptimePct | Decimal (%) | Yes | Uptime percentage for this connection in the evaluation window |
| avgSpeedMbps | Decimal | Yes | Average speed in Mbps for this connection in the evaluation window |
| avgLatencyMs | Decimal | Yes | Average latency in milliseconds for this connection in the evaluation window |
| measurementCount | Integer | Yes | Number of telemetry measurements taken for this connection in the window |

---

### Consumed event: CUSTOMER_RATING_SUBMITTED (external submission)

| Field | Value |
|---|---|
| OS Source | Quality OS v1.9 §9.1 Reads-From (Customer App rating signals) |
| Published by | Customer App surface (external HTTP via API Gateway) |
| HTTP endpoint | POST /quality/customer-rating-submitted |
| State derivation | **TRUTH-DERIVED** — QS stores rating data for batch evaluation. |
| Authorization | API Gateway authenticates customer via JWT/OAuth. ServiceAuthorizationFilter verifies source at API Gateway level. |
| Semantic validation | connectionId must be non-null. rating must be Integer 1-5 inclusive. cspId must be non-null. customerId must be non-null. |
| Action on receipt | Store rating in customer_rating_data table for current evaluation cycle. Publish CUSTOMER_RATING_SUBMITTED domain event (self-consumed via @EventListener for COMPLAINT_EXPERIENCE domain data accumulation). |
| Guard condition | rating must be 1-5 inclusive. connectionId must be associated with a known CSP (tracked in connection_tracking). |
| Guard failure behavior | If rating out of range: return 400. Log QS_INVALID_RATING. If connectionId unknown in connection_tracking: return 200. Log QS_CONNECTION_NOT_TRACKED_FOR_RATING (tolerant). |
| Idempotency check | processed_events check using connectionId + submittedAt (business key, not eventId — external command). Duplicate -> return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Not applicable for external HTTP — customer app retries at app layer. |

**Inbound payload fields:**

| Field name | Type | Required | Description |
|---|---|---|---|
| connectionId | UUID | Yes | Connection being rated |
| customerId | UUID | Yes | Customer submitting rating |
| cspId | UUID | Yes | CSP at time of rating |
| zoneId | String | Yes | Connection zone |
| rating | Integer | Yes | Customer rating 1-5 |
| submittedAt | Instant | Yes | Rating timestamp |

---

## §6 — Command Interface

> **AGENT RULE:** Implement only the commands listed. No additional endpoints. If a caller needs something not listed, flag it — do not build it.

| Command name | HTTP method + path | Caller | Input fields + types | Validation rules | Output / events published |
|---|---|---|---|---|---|
| Submit customer rating | POST /quality/customer-rating-submitted | Customer App via API Gateway (authenticated customer) | connectionId (UUID), customerId (UUID), cspId (UUID), zoneId (String), rating (Integer), submittedAt (Instant) | rating 1-5 inclusive. All fields required. connectionId + submittedAt used as business-key dedup. | Publishes CUSTOMER_RATING_SUBMITTED. Returns 201 + ratingId. Duplicate: returns 200 + existing ratingId. |
| Get CSP quality state (read-only projection) | GET /quality/csp/{cspId}/state | CSP App via API Gateway (authenticated CSP) | cspId (path param) | cspId must be valid UUID. | Returns current composite state + per-domain states + metric values + thresholds + trend directions. No methodology details (INV-QUAL-03, Quality OS v1.9 §6.3 visibility abstraction). No consequence timing, no evaluation window math, no comparative data. Returns 404 if cspId not found. |

---

## §6B — Read Interface

> **AGENT RULE:** Read endpoints are query-only. They must NEVER mutate state, publish events, or trigger side effects. They read from the service's own PostgreSQL — no cross-service reads.

| Endpoint | HTTP method + path | Caller | Response payload | Notes |
|---|---|---|---|---|
| CSP Quality Summary | GET /quality/csp/{csp_id}/summary | CSP App, Ops (API Gateway, JWT/OAuth) | quality_state (composite), domain_scores (array: domain_name, state, trend_direction), bonus_impact (eligible, bonus_tier_effect), evaluation_cycle_id, cycle_start, cycle_end, next_evaluation_at. | Current quality posture and domain-level summary for a CSP. |
| CSP Quality History | GET /quality/csp/{csp_id}/history?cycles={n} | Ops (API Gateway, JWT/OAuth) | Array of evaluation cycles: cycle_id, cycle_start, cycle_end, composite_state, domain_scores, consequence_applied, evaluated_at. Paginated (page + size, default size 20). cycles param limits to last n cycles. | Evaluation cycle history. Ops-only. |
| CSP Domain Breakdown | GET /quality/csp/{csp_id}/domains | CSP App, Ops (API Gateway, JWT/OAuth) | Array of domains: domain_name, domain_state, metric_values (array: metric_name, value, threshold, trend_direction), last_evaluated_at. | Per-domain detail with metric-level breakdown. |

**Standard response envelope (all endpoints):**
```json
{
  "data": { ... },
  "metadata": {
    "data_freshness": "BATCH_CYCLE",
    "last_updated_at": "ISO-8601",
    "service": "quality-svc",
    "version": "v1"
  }
}
```

**Authorization:** All read endpoints require valid JWT/OAuth token from API Gateway. csp_id in path must match authenticated identity. Mismatch → 403. Quality History restricted to Ops role.

**Suppression rules:**
- CSP App: raw scores, weights, enforcement posture suppressed. CSP sees domain states, trend directions, and bonus impact — not underlying methodology or consequence mechanics.
- Ops: full visibility including raw scores, weights, and enforcement posture.
- Gateway applies suppression per actor role. Service returns all fields it owns.

**Freshness:** Batch-cycle based. `data_freshness` = `BATCH_CYCLE`. Data updates once per evaluation cycle (not real-time). `last_updated_at` = timestamp of last completed evaluation cycle for this CSP.

**Error handling:**
- csp_id not found → 404 + LOG_CSP_NOT_FOUND.
- Invalid cycles param or pagination params → 400 + LOG_INVALID_PAGINATION.

---

## §7 — Idempotency Rules

> **AGENT RULE:** Idempotency must protect state writes, event publications, and external side effects. Every endpoint must be idempotent.

| Operation | Idempotency key | Deduplication mechanism | Behavior on duplicate |
|---|---|---|---|
| Handle CL_CONNECTION_ACTIVATED | eventId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle CL_CONNECTION_REQUESTED | eventId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle CL_CONNECTION_PAUSED | eventId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle CL_CSP_CHANGED | eventId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle COMPLAINT_RESOLUTION_SIGNAL | eventId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle DECLINE_PATTERN | eventId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle SRS_HEALTHY_WINDOW_CONFIRMED | eventId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle COMPLAINT_RECLASSIFIED_TO_PLATFORM | eventId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle TELEMETRY_SNAPSHOT_AVAILABLE | cspId + zoneId + evaluationWindowStart | Check processed_events table (composite business-key dedup) | Return 200. Log DUPLICATE_EVENT_DISCARDED. No telemetry data ingested. |
| Handle CUSTOMER_RATING_SUBMITTED (external command) | connectionId + submittedAt | Check processed_events table (business-key dedup) | Return 200 + existing ratingId. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Publish QUAL_STATE_AT_RISK | cspId + cycleId + slaDomain + "AT_RISK" | Check processed_events table before publishEvent() | Skip publication. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish QUAL_STATE_NON_COMPLIANT | cspId + cycleId + slaDomain + "NON_COMPLIANT" | Check processed_events table before publishEvent() | Skip publication. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish QUAL_STATE_COMPLIANT | cspId + cycleId + slaDomain + "COMPLIANT" | Check processed_events table before publishEvent() | Skip publication. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish EVALUATION_CYCLE_CLOSED | cspId + cycleId | Check processed_events table before publishEvent() | Skip publication. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish TELEMETRY_RELIABILITY_BREACH | cspId + cycleId + "TELEMETRY_BREACH" | Check processed_events table before publishEvent() | Skip publication. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish COMPLAINT_VOLUME_ANOMALY_FLAG | cspId + cycleId + "ANOMALY_FLAG" | Check processed_events table before publishEvent() | Skip publication. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish QUAL_STATE_RECOVERY | cspId + cycleId + "RECOVERY" | Check processed_events table before publishEvent() | Skip publication. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Evaluation cycle execution | cspId + cycleId | Check cycle_status = CLOSED before evaluation | Skip evaluation. Log QS_CYCLE_ALREADY_CLOSED. No events emitted. |

### Dual Idempotency Precedence Rule

For events that use both eventId and a business-key for deduplication (currently: TELEMETRY_SNAPSHOT_AVAILABLE, CUSTOMER_RATING_SUBMITTED), the following precedence applies:

1. Check eventId in processed_events → if exists, discard. Return 200. Log DUPLICATE_EVENT_DISCARDED.
2. Check business-key (idempotency_key) in processed_events → if exists, discard. Return 200. Log DUPLICATE_EVENT_DISCARDED.
3. If neither exists → process the event. Store BOTH eventId and business-key in processed_events in the same transaction as the state write.

Storage: Each dual-key event produces TWO rows in processed_events — one keyed by eventId, one keyed by the composite business-key. Both rows share the same handler_name and processed_at.

This ensures deduplication works regardless of whether the retry arrives with the same eventId (Modulith retry) or a new eventId but the same business payload (upstream re-emission).

**Processed events table schema:**

| Field | Type | Purpose |
|---|---|---|
| event_id | UUID | Primary dedup key — Spring Modulith eventId or generated UUID for external commands |
| idempotency_key | String | Business-level dedup key (composite where needed) |
| handler_name | String | Which handler processed this event |
| processed_at | ISO-8601 UTC | Audit trail |

Note: For dual-key idempotency events, two rows are inserted per processed event — one with idempotency_key = eventId, one with idempotency_key = composite business-key.

---

## §8 — Failure Handling

> **AGENT RULE:** Every failure path below must be implemented explicitly. "Log and continue" is not valid. Every failure produces either a state change + event publication, an HTTP error response, or an ops alert — as specified per row.

| Failure scenario | Failure type | State after failure | Event published (or NONE) | HTTP response code | Structured log code | Recovery path |
|---|---|---|---|---|---|---|
| Guard condition fails on domain evaluation (metrics don't meet threshold) | Domain | State unchanged — domain remains in current state | NONE | N/A (internal evaluation) | QS_THRESHOLD_NOT_MET | Normal — no transition needed. Metric below threshold not a failure. |
| Duplicate inbound event (same idempotency key) | Validation | State unchanged | NONE | 200 (idempotent) | DUPLICATE_EVENT_DISCARDED | None needed |
| Invalid payload — required field missing | Validation | State unchanged | NONE | 400 | QS_PAYLOAD_INVALID | Caller corrects payload |
| Invalid rating value (outside 1-5) | Validation | State unchanged | NONE | 400 | QS_INVALID_RATING | Caller corrects rating |
| Connection not found in QS tracking | Validation | State unchanged | NONE | 200 (tolerant) | QS_CONNECTION_NOT_TRACKED | None — QS is tolerant of connections it hasn't seen (predate QS startup) |
| CSP not found in sla_states | Validation | State unchanged. No auto-creation. | NONE | 200 (tolerant) | QS_CSP_NOT_FOUND | None — CSP must enter QS via CL_CONNECTION_ACTIVATED. Events for unknown CSPs are logged and discarded. |
| Entity already in target state (e.g., QUAL_STATE_AT_RISK for domain already AT_RISK) | Domain | State unchanged | NONE | N/A (internal) | QS_NO_TRANSITION | Normal — no event emitted for non-transitions |
| Unauthorized inbound call | Infrastructure | State unchanged | NONE | 403 | LOG_UNAUTHORIZED_INBOUND | Ops alert — routing registry misconfiguration |
| Outbound dispatch to downstream service fails | Infrastructure | State written. Event published. event_publication row incomplete. | Event published and persisted. | N/A — Modulith retries automatically | LOG_DISPATCH_INCOMPLETE | Automatic: Modulith retries on restart. Alert if stuck beyond threshold. |
| State write fails (DB error) | Infrastructure | State unchanged. Transaction rolls back. event_publication row also rolled back. | NONE — transaction rolled back atomically | 500 | QS_STATE_WRITE_FAILED | Caller retries. No orphaned events. |
| Evaluation cycle scanner finds no eligible CSPs | Domain | No change | NONE | N/A (scheduler) | QS_NO_ELIGIBLE_CSPS | Normal — no evaluation needed this scan cycle |
| Telemetry gate fails (coverage < P122 or gap > P123) | Domain | Window marked INSUFFICIENT_DATA. No domain scores computed. | NONE (unless P124 tolerance exceeded -> TELEMETRY_RELIABILITY_BREACH) | N/A (internal) | QS_TELEMETRY_INSUFFICIENT | Normal — window excluded from scoring |
| ZERO_BASE detected (no active connections) | Domain | Window marked NOT_EVALUABLE_ZERO_BASE | EVALUATION_CYCLE_CLOSED with overallQualityState = NOT_EVALUABLE_ZERO_BASE | N/A (internal) | QS_ZERO_BASE_DETECTED | Normal — no quality scoring possible. P17 counters frozen. |
| SRS healthy window not confirmed | Domain | SR domain may be flagged as degraded | NONE — partial measurement proceeds with available signals | N/A (internal) | QS_SRS_HEALTH_UNCONFIRMED | SR domain uses available signals with degraded flag |
| P17 chronic counter exceeds maximum without escalation | Domain | Should not happen — guard catches before this | NONE | N/A | QS_CHRONIC_ESCALATION_MISSED | Ops alert — logic error in P17 evaluation |
| Single event evaluation attempted | Domain | State unchanged | NONE | N/A | QS_SINGLE_EVENT_EVALUATION_REJECTED | Normal — INV-QUAL-01 enforced correctly |
| Complaint reclassified but not found in current cycle | Domain | Store for forward credit in next cycle | NONE | 200 (tolerant) | QS_RECLASSIFIED_COMPLAINT_NOT_FOUND | Forward credit applied next cycle per INV-QUAL-06 |
| Telemetry snapshot arrives for closed/non-open cycle | Validation | State unchanged | NONE | 200 (idempotent) | QS_TELEMETRY_SNAPSHOT_CYCLE_NOT_OPEN | None — snapshot may arrive after cycle closes. Tolerant. |
| CL_CONNECTION_REQUESTED with invalid entryReason | Validation | State unchanged | NONE | 400 | QS_INVALID_CONNECTION_REQUESTED | Caller corrects payload |

---

## §9 — Persistence Model

### 9.1 — State Store (mutable — owned by this service)

**Primary table: `sla_states`** — per-CSP quality state. Schema as per §3.3.

**Row-level audit trigger:** Yes — `sla_states` has a standard row-level audit trigger writing to `sla_states_audit` (Flyway V3). Additionally, `sla_assessment_history` serves as the domain-specific audit trail (one row per cycle per CSP, append-only). The history table IS the audit — no separate trigger needed for it.

**Secondary tables:**
- `sla_assessment_history` — append-only cycle results. Schema per §3.3.
- `complaint_resolution_data` — per-complaint signal data within eval windows. Schema per §3.3.
- `customer_rating_data` — per-connection customer rating data within eval windows. Schema per §3.3.
- `connection_tracking` — QS's internal view of connection lifecycle states. Schema per §3.3.

### 9.2 — Event Publication (Spring Modulith managed)

| Table | Purpose | Managed by |
|---|---|---|
| `event_publication` | Active outbox. INSERT on publishEvent(), marked complete after HttpRoutingPublisher dispatches successfully. Incomplete rows retried on restart. | Spring Modulith — auto-created |
| `event_publication_archive` | Completed events preserved for Fivetran CDC sync to Snowflake. Purged after retention (default 7 days) once sync confirmed. | Spring Modulith + scheduled cleanup job |

**Event payload envelope — all domain events carry these six fields (enforced by DomainEvent interface):**

| Field | Type | Required | Description |
|---|---|---|---|
| eventId | String (UUID) | Yes | Unique event identifier. Idempotency anchor for downstream services. |
| aggregateType | String | Yes | Domain aggregate category ("CspQuality" for CSP-level events, "ConnectionQuality" for connection-level events). |
| actor | String | Yes | "quality-svc" for system-triggered evaluations. customerId for customer ratings. Propagation rule: QS is always the primary actor for quality truth computation — actor = "quality-svc" for all evaluation-driven events. For CUSTOMER_RATING_SUBMITTED, actor = customerId (customer-initiated). |
| correlationId | String | Yes | Micrometer traceId — propagated automatically via MDC. Links all events in same workflow. |
| causationId | String | No | eventId of the inbound event that caused this publication. Null for timer-triggered evaluations (evaluation_cycle_scanner). Propagated from X-Causation-Event-Id HTTP header for event-triggered publications. |
| occurredAt | Instant | Yes | Publication timestamp. |

### 9.3 — Idempotency Store

`processed_events` table — see §7. Created via Flyway migration V4.

### 9.4 — Flyway Migration Sequence

| Migration | Purpose | SQL file name |
|---|---|---|
| V1 | Audit trigger function (shared) | V1__create_audit_function.sql |
| V2 | Domain tables: sla_states, connection_tracking | V2__create_domain_tables.sql |
| V3 | Audit tables + triggers for sla_states -> sla_states_audit | V3__create_audit_tables.sql |
| V4 | processed_events table + indexes | V4__create_processed_events.sql |
| V5 | Indexes on domain tables (cspId, cycleId, compositeState, connectionId) | V5__create_indexes.sql |
| V6 | sla_assessment_history table (append-only audit) | V6__create_assessment_history.sql |
| V7 | complaint_resolution_data table | V7__create_complaint_resolution_data.sql |
| V8 | customer_rating_data table | V8__create_customer_rating_data.sql |
| V9 | Domain state enum types (composite_state, domain_state, cycle_status, sla_domain, domain_result) | V9__create_enum_types.sql |

**Modulith-managed tables (no Flyway — auto-created by Spring Modulith):**
- `event_publication`
- `event_publication_archive`

---

## §10 — Recovery Behavior

### 10.1 — Automatic Recovery (No Human Intervention)

| Scenario | What happens | Agent action required |
|---|---|---|
| This service's outbound dispatch fails (downstream unreachable) | Spring Modulith marks event_publication row incomplete. On next service restart (or scheduled resubmission), Modulith re-triggers HttpRoutingPublisher for all incomplete rows. | **None.** `spring.modulith.events.republish-outstanding-events-on-restart: true` in application config. |
| This service crashes mid-transaction | PostgreSQL rolls back. Both the state write and the event_publication row are atomically undone. No orphaned events. | **None.** |
| This service restarts with pending dispatches | Modulith scans event_publication on startup for incomplete rows and retries them. | **None.** |
| This service receives a duplicate HTTP dispatch (Modulith retry from upstream) | processed_events idempotency check prevents duplicate state write. Returns 200. | **§7 idempotency implementation required.** |

### 10.2 — State Reconstruction (Ops Runbook — Not Automated Code)

| Scenario | Recovery path |
|---|---|
| State store corruption or data loss | **Primary:** PostgreSQL PITR — restore RDS instance to point-in-time before corruption. Standard path. |
| Beyond PITR window | **Secondary:** Re-dispatch events from Snowflake. All events this service ever received exist in Snowflake (synced from publishing services' event_publication_archive). Ops script reads and re-dispatches as HTTP calls to QS endpoints. |

> **AGENT RULE:** Do not build a custom replay engine. Do not build event log reconstruction logic. The processed_events check in §7 and the idempotency behavior in §5 are sufficient for safe re-dispatch. Recovery beyond that is an ops concern.

### 10.3 — Partition Key (for Snowflake ordering and ops replay)

| Field | Value |
|---|---|
| Partition key | csp_id — the entity whose quality state must never have concurrent conflicting writes |
| Ordering key within partition | occurredAt — events for the same CSP are ordered by this field in Snowflake |

---

## §11 — Conformance Test Specification

### 11.1 — State machine tests

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-01 | Domain COMPLIANT -> AT_RISK on metric degradation | Evaluation cycle with SS uptime < P05 (AT_RISK threshold) | SS domain transitions to AT_RISK. QUAL_STATE_AT_RISK emitted for SS domain with slaDomain = SERVICE_STABILITY. | INV-QUAL-01, INV-QUAL-05 |
| T-02 | Domain AT_RISK -> NON_COMPLIANT on severe degradation | Evaluation cycle with SS uptime < P04 (while SS = AT_RISK) | SS domain transitions to NON_COMPLIANT. QUAL_STATE_NON_COMPLIANT emitted with priorState = AT_RISK. | INV-QUAL-05 |
| T-03 | Domain COMPLIANT -> NON_COMPLIANT (skip AT_RISK) | Evaluation cycle with severe SS metric breach (uptime < P04 from COMPLIANT) | SS domain transitions directly to NON_COMPLIANT. QUAL_STATE_NON_COMPLIANT emitted with priorState = COMPLIANT. | INV-QUAL-05 |
| T-04 | Domain AT_RISK -> COMPLIANT after P181 recovery windows | P181 consecutive cycles with SS uptime >= P02 (COMPLIANT threshold) | SS domain transitions to COMPLIANT. QUAL_STATE_COMPLIANT emitted with priorState = AT_RISK. | INV-QUAL-05 |
| T-05 | Domain NON_COMPLIANT -> AT_RISK after P182 windows | P182 consecutive cycles with SS uptime improved above P04 but below P02 | SS domain transitions to AT_RISK. | INV-QUAL-05 |
| T-06 | Composite COMPLIANT -> AT_RISK | P184 domains reach AT_RISK, zero NON_COMPLIANT | Composite transitions to AT_RISK. | INV-QUAL-05, §3.2 composite |
| T-07 | Composite AT_RISK -> NON_COMPLIANT (domain breach) | Any 1 domain reaches NON_COMPLIANT | Composite transitions to NON_COMPLIANT. | INV-QUAL-05, §3.2 composite |
| T-08 | Composite AT_RISK -> NON_COMPLIANT (chronic P17) | Composite AT_RISK sustained >= min(P17_x) consecutive windows among degraded domains | Composite transitions to NON_COMPLIANT via chronic escalation. | INV-QUAL-09 |
| T-09 | Composite -> RECOVERY | All domains improve to COMPLIANT thresholds from NON_COMPLIANT | Composite transitions to RECOVERY. QUAL_STATE_RECOVERY emitted with recoveringFrom = NON_COMPLIANT. | §3.2 composite |
| T-10 | RECOVERY -> COMPLIANT | P181 consecutive compliant windows during recovery | Composite transitions to COMPLIANT. QUAL_STATE_COMPLIANT emitted. | §3.2 composite |
| T-11 | RECOVERY -> AT_RISK (regression) | Domain drops below COMPLIANT threshold during recovery | Composite transitions to AT_RISK. Recovery counter resets. | §3.2 composite |
| T-12 | RECOVERY -> NON_COMPLIANT (severe regression) | Domain reaches NON_COMPLIANT during recovery | Composite transitions to NON_COMPLIANT. | §3.2 composite |
| T-13 | ZERO_BASE — no active connections | All connections deactivated for CSP | NOT_EVALUABLE_ZERO_BASE. No domain scoring. P17 counters frozen. EVALUATION_CYCLE_CLOSED with overallQualityState = NOT_EVALUABLE_ZERO_BASE. | INV-QUAL-13 |
| T-14 | INSUFFICIENT_DATA — telemetry fails | Telemetry coverage < P122 | INSUFFICIENT_DATA. No domain scores. TELEMETRY_RELIABILITY_BREACH emitted if P124 tolerance exceeded. | INV-QUAL-11 |
| T-15 | IQ SUSPENDED — install sample < P18 | Fewer than P18 installs in window | IQ domain = SUSPENDED. P17_IQ does not increment. Other domains evaluated normally. | INV-QUAL-10 |
| T-16 | Mid-window deactivation | CL_CONNECTION_DEACTIVATED received mid-cycle. | Connection contributes proportionally (active days / window days). Score from available data. | BDN-QU-02 |
| T-17 | Simultaneous domain breaches | SS and SR both breach NON_COMPLIANT in same cycle | Two separate QUAL_STATE_NON_COMPLIANT events emitted (one per domain). Composite = NON_COMPLIANT. | INV-QUAL-14 |
| T-18 | P17 counter does not increment during RECOVERY | CSP in RECOVERY for 3 cycles | P17 counters unchanged across recovery cycles. | §3.2 precedence rule #7 |
| T-19 | P17 counter resets on COMPLIANT | CSP reaches COMPLIANT after recovery | All P17 counters reset to 0. | §3.2 precedence rule #7 |
| T-20 | Complaint reclassified to PLATFORM (same window) | COMPLAINT_RECLASSIFIED_TO_PLATFORM for open window complaint | Complaint excluded from CSP SR domain score (reclassifiedToPlatform = true). | BDN-SR-03, INV-QUAL-06 |
| T-21 | Complaint reclassified to PLATFORM (closed window) | COMPLAINT_RECLASSIFIED_TO_PLATFORM for closed window complaint | Credit applied in next open window. No retroactive mutation of closed cycle. | BDN-SR-03, INV-QUAL-06 |
| T-22 | SR domain with SRS healthy = false | SRS_HEALTHY_WINDOW_CONFIRMED with healthy = false | SR domain flagged as degraded. Partial measurement proceeds with available signals. | BDN-QU-03, Quality OS v1.9 §5.5 |
| T-23 | CSP reassignment (CL_CSP_CHANGED) | CL_CSP_CHANGED received mid-cycle | activeConnectionCount decremented for old CSP, incremented for new CSP. Quality data before change stays with old CSP. | INV-QUAL-06 |
| T-24 | ZERO_BASE -> first connection activated | CL_CONNECTION_ACTIVATED for CSP with activeConnectionCount = 0 | CSP becomes eligible for evaluation. activeConnectionCount = 1. | INV-QUAL-13 |
| T-25 | Contiguous gap check | Single telemetry gap > P123 hours despite overall coverage >= P122 | Window = INSUFFICIENT_DATA (contiguous gap overrides coverage). | INV-QUAL-11 |
| T-26 | TELEMETRY_SNAPSHOT_AVAILABLE consumed for SS domain | POST /quality/telemetry-snapshot-available with valid cspId, zoneId, evaluationWindowStart/End matching open cycle, connections array with 3 entries | Telemetry data ingested. uptimePct, avgSpeedMbps, avgLatencyMs stored for each connection. telemetryCoveragePercent updated on sla_states. SS domain uses ingested data during next evaluation_cycle_scanner run. | OI-QS-08, §5 TELEMETRY_SNAPSHOT_AVAILABLE |
| T-27 | TELEMETRY_SNAPSHOT_AVAILABLE rejected for closed cycle | POST /quality/telemetry-snapshot-available with evaluationWindowStart/End matching a CLOSED cycle | Return 200 (idempotent). Log QS_TELEMETRY_SNAPSHOT_CYCLE_NOT_OPEN. No telemetry data ingested. | §5 TELEMETRY_SNAPSHOT_AVAILABLE guard |
| T-28 | TELEMETRY_SNAPSHOT_AVAILABLE duplicate (same cspId+zoneId+windowStart) | POST same TELEMETRY_SNAPSHOT_AVAILABLE payload twice | Second call: return 200. Log DUPLICATE_EVENT_DISCARDED. No duplicate telemetry ingestion. | §7 idempotency |
| T-29 | CL_CONNECTION_REQUESTED with entryReason=RETRY records IQ rework signal | POST /quality/connection-requested with entryReason=RETRY | Retry count incremented for CSP+zoneId in current cycle. IQ rework rate calculation uses this count. | OI-QS-09, §5 CL_CONNECTION_REQUESTED |
| T-30 | CL_CONNECTION_ACTIVATED with activationSource=INITIAL records first-install success | POST /quality/connection-activated with activationSource=INITIAL | Connection tracked with installOutcome=SUCCESS. IQ first-install success rate uses this signal. | OI-QS-09, §5 CL_CONNECTION_ACTIVATED |
| T-31 | RECOVERY entry from NON_COMPLIANT succeeds. recoverySourceState = NON_COMPLIANT. Recovery window = P11 (P182) + P10 (P181). | CSP in NON_COMPLIANT, all 4 domains improve to COMPLIANT thresholds | Composite transitions to RECOVERY. recoverySourceState = NON_COMPLIANT. recoveryWindowCounter = 0. QUAL_STATE_RECOVERY emitted with recoveringFrom = NON_COMPLIANT. Recovery window = P11 (P182) + P10 (P181). | §3.2 composite |
| T-32 | RECOVERY entry from AT_RISK succeeds. recoverySourceState = AT_RISK. Recovery window = P10 (P181). QUAL_STATE_RECOVERY emitted with recoveringFrom = AT_RISK. | CSP in AT_RISK, all 4 domains improve to COMPLIANT thresholds | Composite transitions to RECOVERY. recoverySourceState = AT_RISK. recoveryWindowCounter = 0. QUAL_STATE_RECOVERY emitted with recoveringFrom = AT_RISK. Recovery window = P10 (P181). | §3.2 composite |
| T-33 | RECOVERY -> COMPLIANT after P10 (P181) consecutive COMPLIANT evaluation cycles (when from AT_RISK) or P11 (P182) + P10 (P181) (when from NON_COMPLIANT). | CSP in RECOVERY, required consecutive evaluation cycles with all domains COMPLIANT per recoverySourceState | Composite transitions to COMPLIANT. recoveryWindowCounter reset. QUAL_STATE_COMPLIANT emitted. P17 chronic counters reset to 0. | §3.2 composite |
| T-34 | RECOVERY -> AT_RISK on AT_RISK signal during recovery | CSP in RECOVERY, any domain drops below COMPLIANT threshold (AT_RISK signal) | Composite transitions to AT_RISK. Recovery counter resets. QUAL_STATE_AT_RISK emitted. | §3.2 composite |
| T-35 | RECOVERY -> NON_COMPLIANT on NON_COMPLIANT signal during recovery | CSP in RECOVERY, any domain reaches NON_COMPLIANT during recovery | Composite transitions to NON_COMPLIANT. Recovery counter resets. QUAL_STATE_NON_COMPLIANT emitted. | §3.2 composite |
| T-36 | Unknown CSP event (non-activation) does not auto-create sla_states | POST /quality/complaint-resolution-signal with unknown cspId | Return 200. Log QS_CSP_NOT_FOUND. No sla_states record created. | FIX-24 |

### 11.2 — Event emission tests

| # | Test description | Input | Expected result | Rule tested |
|---|---|---|---|---|
| E-01 | Duplicate inbound event — same eventId sent twice | POST to any §5 endpoint with same event payload twice | Second call: 200 returned, no state change, no event published, DUPLICATE_EVENT_DISCARDED logged | §7 idempotency |
| E-02 | Published event payload matches ESR schema exactly | Trigger evaluation cycle that produces QUAL_STATE_AT_RISK | Event payload in event_publication contains exactly the fields in §4. No extra fields. No missing required fields. | §4 emission rules |
| E-03 | publishEvent() called inside @Transactional | Trigger evaluation producing state change | event_publication row and state row have same transaction ID in PostgreSQL | §4 emit timing |
| E-04 | EVALUATION_CYCLE_CLOSED contains all 4 domain results | Complete evaluation cycle | domainResults array has exactly 4 entries (one per domain) | §4 EVALUATION_CYCLE_CLOSED |
| E-05 | QUAL_STATE_COMPLIANT NOT emitted for already-COMPLIANT domain | Cycle where SS was already COMPLIANT and remains COMPLIANT | No QUAL_STATE_COMPLIANT event for SS domain. | §4 QUAL_STATE_COMPLIANT trigger condition |
| E-06 | COMPLAINT_VOLUME_ANOMALY_FLAG not routed to ES or CS | Emit COMPLAINT_VOLUME_ANOMALY_FLAG | No routing entry dispatches to enforcement-svc or compensation-svc. Event goes to projection layer only. | INV-QUAL-19, §4 routing prohibition |
| E-07 | CUSTOMER_RATING_SUBMITTED self-consumed correctly | Submit rating via POST /quality/customer-rating-submitted | Event published, self-consumed via @EventListener, stored in customer_rating_data | §4 CUSTOMER_RATING_SUBMITTED |
| E-08 | EVALUATION_CYCLE_STATE_CHANGED (INTERNAL) not dispatched externally | Composite state changes during evaluation | INTERNAL event published via publishEvent() for in-process consumption. NOT dispatched via HttpRoutingPublisher. | §4 INTERNAL classification |

### 11.3 — Idempotency test

| Field | Value |
|---|---|
| Test | Re-dispatch the same inbound event twice to each endpoint in §5 |
| Assertion | Second dispatch: HTTP 200 returned. State unchanged from first dispatch. No additional event published. DUPLICATE_EVENT_DISCARDED logged. |
| Why | Spring Modulith retries dispatches automatically on restart. Every endpoint will receive duplicate calls in production. Idempotency is not optional. |

### 11.4 — Boundary violation tests

| # | Test description | Expected result | Prohibition tested (§2) |
|---|---|---|---|
| B-01 | Attempt direct JDBC connection to another service's database | Fails — RDS security groups block the connection | §2 — no cross-DB access |
| B-02 | Attempt RestClient call directly bypassing HttpRoutingPublisher | 403 from receiving service — ServiceAuthorizationFilter rejects | §2 — no direct HTTP calls |
| B-03 | Attempt to publish an event not owned by QS | EVENT_AUTHORITY_VIOLATION rejection from HttpRoutingPublisher | §2 — event authority |
| B-04 | Attempt publishEvent() outside @Transactional | ApplicationEventPublicationException — event_publication row not created | §2 — transactional publication |
| B-05 | Attempt to route COMPLAINT_VOLUME_ANOMALY_FLAG to enforcement-svc | Routing registry has no entry for this event to enforcement-svc. Dispatch not attempted. | §2 — anomaly flag visibility only, INV-QUAL-19 |
| B-06 | Attempt domain blending (cross-domain score reference in scoring) | guardDomainIndependence() rejects with DomainBlendingException | INV-QUAL-05 |
| B-07 | Attempt retroactive state change (UPDATE on sla_assessment_history) | guardNoRetroactive() rejects with RetroactiveStateException | INV-QUAL-06 |
| B-08 | Attempt manual state transition via command endpoint | No state-mutation command endpoint exists. Returns 404. | INV-QUAL-04 |

### 11.5 — Schema invention tests

| # | Test description | Expected result |
|---|---|---|
| S-01 | State store contains no fields beyond §9.1 | Schema diff = zero unlisted fields |
| S-02 | Service publishes no events beyond §4 (7 CANONICAL + 1 INTERNAL) | Event registry diff = zero unlisted events |
| S-03 | Service exposes no endpoints beyond §5 and §6 | API surface diff = zero unlisted endpoints |
| S-04 | State machine contains no states beyond §3.1/§3.1b | State enum diff = zero unlisted states |
| S-05 | Service handles no inbound events beyond §5 and §2C | Endpoint mapping diff = zero unlisted handlers |
| S-06 | Dependency graph contains no dependencies beyond §2B | Dependency diff = zero unlisted dependencies |
| S-07 | Event authority validation: every emitted CANONICAL event verified against ESR v2.19 | Emitter match = 100%. Zero authority violations. |
| S-08 | Replay safety classification enforced: all events are REPLAY-SAFE per §4 | Classification coverage = 100%. No unclassified events. |
| S-09 | Internal event isolation: EVALUATION_CYCLE_STATE_CHANGED not in routing registry or HttpRoutingPublisher config. COMPLAINT_VOLUME_ANOMALY_FLAG not routed to ES/CS. | Internal event leak = zero. Anomaly flag routing violation = zero. |
| S-10 | Parameter access validation: service reads no SPR parameters beyond §3.4 | Config access diff = zero unlisted parameters. |

### 11.6 — Authorization tests

| # | Test description | Expected result |
|---|---|---|
| A-01 | Inbound HTTP call from unauthorized service (not in routing registry for this event) | ServiceAuthorizationFilter returns 403. LOG_UNAUTHORIZED_INBOUND written. |
| A-02 | Inbound HTTP call with missing X-Source-Service header | ServiceAuthorizationFilter returns 403. |
| A-03 | Inbound HTTP call from authorized service for correct endpoint | ServiceAuthorizationFilter passes. Handler executes. |
| A-04 | Authorized service sends event type not mapped to this endpoint (routing registry misconfiguration) | ServiceAuthorizationFilter passes (caller is legitimate), but handler returns 404. LOG_UNLISTED_EVENT_RECEIVED written with caller, endpoint, and event type. |

### 11.7 — Cross-Service Chain Integration Tests

> **AGENT RULE:** Per-service tests (§11.1-§11.6) must pass before chain tests are attempted. Chain tests verify cross-service behavior.

| Chain # | Chain Name | Test Cases | This Service's Role |
|---|---|---|---|
| Chain 4 | Quality -> Enforcement -> Compensation Economic Spine | 4.1-4.3 | QS evaluates cycle, emits QUAL_STATE_* and EVALUATION_CYCLE_CLOSED. ES consumes quality signals for posture update. CS consumes EVALUATION_CYCLE_CLOSED for bonus evaluation. |
| Chain 3 | Connection Lifecycle -> Quality Tracking | 3.4-3.6 | QS consumes CL_CONNECTION_ACTIVATED, CL_CONNECTION_PAUSED, CL_CONNECTION_DEACTIVATED, CL_CSP_CHANGED to maintain accurate active connection count and connection tracking per CSP. |
| Chain 5 | Complaint Resolution -> Quality SR Domain | 5.1-5.3 | QS consumes COMPLAINT_RESOLUTION_SIGNAL from SRS to score SERVICE_RESOLUTION domain. QS consumes SRS_HEALTHY_WINDOW_CONFIRMED for SR pipeline health. QS consumes COMPLAINT_RECLASSIFIED_TO_PLATFORM for forward-effective correction. |

**Reference document:** Chain Integration Test Spec v2.0 (Comprehensive)

### 11.8 — Adversarial Scenarios (Step 1.5 Part G)

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|----------|-------------|-------------------------------|-------------------|
| ADV-QS-01 | EVALUATION_CYCLE_CLOSED arrives with domainResults containing unknown domain enum — forward compatibility | Downstream consumers (ES, CS) receive EVALUATION_CYCLE_CLOSED with a domainResults entry where domain = an enum value not in the known set {SERVICE_STABILITY, INSTALLATION_INTEGRITY, SERVICE_RESOLUTION, COMPLAINT_EXPERIENCE}. QS emitter side: this cannot happen — QS evaluates exactly 4 domains per INV-QUAL-05 (domain independence) and the domain enum is controlled by §4 schema. The guard is on the consumer side. QS must never emit a domain value outside the 4 registered domains. If code attempts to add a domain, guardDomainIndependence() and S-04 (state machine contains no states beyond §3.1/§3.1b) catch it. On the emission path: §4 schema validation rejects any domainResults entry with an unregistered domain enum before publication. | INV-QUAL-05 (domain independence — exactly 4 domains, no blending) + §4 schema validation (emitted event payload must match ESR contract exactly — no extra fields, no unregistered enum values). S-02 (no events beyond §4) ensures no rogue emission path. | (1) Attempt to construct EVALUATION_CYCLE_CLOSED with domainResults containing domain = "NETWORK_HEALTH" (unknown). Assert: schema validation rejects before publishEvent(). (2) Verify E-04 test: EVALUATION_CYCLE_CLOSED always contains exactly 4 domain results. (3) Run S-04: state enum diff = zero unlisted states. (4) Run S-02: event registry diff = zero unlisted events. No unknown domain can escape QS. |
| ADV-QS-02 | CL_CONNECTION_DEACTIVATED arrives before CL_CONNECTION_ACTIVATED for same connection — out-of-order lifecycle | CL_CONNECTION_DEACTIVATED handler looks up connection_id in connection_tracking. Connection not found (never activated in QS). Handler applies tolerant processing: return 200 (no-op) + LOG_DEACTIVATION_WITHOUT_ACTIVATION. activeConnectionCount is NOT decremented (cannot go below zero — connection was never counted). No domain scoring impact. No quality state change. The connection is logged as an orphan for diagnostic review. When CL_CONNECTION_ACTIVATED eventually arrives (if it does), it processes normally — connection added to tracking, activeConnectionCount incremented. | INV-QUAL-06 (no retroactive state changes — QS does not fabricate a synthetic activation to make the deactivation make sense) + INV-QUAL-13 (ZERO_BASE guard — activeConnectionCount cannot go negative; decrement only if connection exists in tracking). Tolerant receipt pattern: accept, log, no-op. | (1) Send CL_CONNECTION_DEACTIVATED for connection_id = X where no CL_CONNECTION_ACTIVATED was received. Assert: (a) 200 returned, (b) LOG_DEACTIVATION_WITHOUT_ACTIVATION logged with connection_id, (c) activeConnectionCount unchanged, (d) no QUAL_STATE_* event emitted. (2) Then send CL_CONNECTION_ACTIVATED for same connection_id. Assert: (a) connection tracked normally, (b) activeConnectionCount incremented by 1. |
| ADV-QS-03 | TELEMETRY_SNAPSHOT_AVAILABLE arrives twice with same business key but different eventIds — duplicate measurement window | Two TELEMETRY_SNAPSHOT_AVAILABLE events arrive with different eventId values but identical business key (csp_id + zoneId + evaluationWindowStart). First event processes normally — telemetry data ingested for SS domain scoring. Second event: idempotency check uses business key (csp_id + zoneId + evaluationWindowStart) as deduplication key, NOT eventId alone. Second event is discarded: return 200 + LOG_DUPLICATE_TELEMETRY_SNAPSHOT_DISCARDED. Telemetry data from first event remains untouched. SS domain scoring uses original data only. No double-counting of uptime, speed, or latency metrics. | §7 idempotency (business-key deduplication for TELEMETRY_SNAPSHOT_AVAILABLE — processed_events keyed on csp_id + zoneId + evaluationWindowStart) + INV-QUAL-01 (pattern-based evaluation — even if duplicate data leaked through, aggregation over window would produce same result, but dedup prevents it entirely). T-28 existing test covers same-eventId dedup; this scenario covers different-eventId, same-business-key. | (1) Send TELEMETRY_SNAPSHOT_AVAILABLE with eventId = A, cspId = C1, zoneId = Z1, evaluationWindowStart = W1, connections = [{uptimePct: 95}]. Assert: 200, telemetry ingested. (2) Send TELEMETRY_SNAPSHOT_AVAILABLE with eventId = B (different), same cspId + zoneId + evaluationWindowStart. Assert: (a) 200 returned, (b) LOG_DUPLICATE_TELEMETRY_SNAPSHOT_DISCARDED logged, (c) telemetry data for C1/Z1/W1 unchanged from first event, (d) no double-counting in SS domain scoring. |

### 11.8b — Cross-Verifier Adversarial Scenarios

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|----------|-------------|-------------------------------|-------------------|
| ADV-QS-CV-01 | EVALUATION_CYCLE_CLOSED emitted with domainResults containing only 3 domain results instead of 4 — missing domain handling | QS evaluation cycle scanner completes but due to a code path defect (e.g., CE domain scoring throws an exception that is caught and swallowed), EVALUATION_CYCLE_CLOSED is constructed with only 3 domainResults entries (SS, SR, IQ — CE missing). If emitted, downstream ES processes a partial quality signal: ES sees 3 domain states but no CE state. ES may derive an incorrect composite posture because it assumes all 4 domains are always present. CS may compute incorrect compensation adjustments based on incomplete quality truth. The missing domain silently degrades the entire enforcement and compensation pipeline. | **INV-QUAL-05 (Domain Independence — exactly 4 domains, no blending):** `guardDomainIndependence()` enforces that all 4 domains are evaluated independently and completely. **§4 schema validation:** EVALUATION_CYCLE_CLOSED payload requires exactly 4 domainResults entries — one per registered domain. AWS Glue Schema Registry validates the emitted payload before dispatch. If domainResults.length != 4, schema validation rejects the event before it leaves QS. **INV-QUAL-14 (Simultaneous domain breaches):** Each domain is emitted independently; the composite derivation reads all 4 domain states. If any domain is absent, composite derivation cannot proceed. | (1) Construct EVALUATION_CYCLE_CLOSED with domainResults containing only 3 entries (omit CE). Assert: schema validation rejects before publishEvent() completes. (2) Verify EVALUATION_CYCLE_CLOSED is never dispatched via HttpRoutingPublisher. (3) Verify LOG_QS_SCHEMA_VALIDATION_FAILURE logged with missing domain identified. (4) Verify sla_assessment_history row is NOT written for this cycle (transaction rolls back). (5) Verify downstream ES and CS receive no partial signal. (6) Run E-04 conformance test: every EVALUATION_CYCLE_CLOSED contains exactly 4 domain results. |
| ADV-QS-CV-02 | CL_CONNECTION_ACTIVATED(INITIAL) arrives for a CSP that already has 500 active connections — scale boundary stress | CSP-X has activeConnectionCount = 500 (well above P183 pattern minimum of 5). CL_CONNECTION_ACTIVATED with activationSource = INITIAL arrives. QS increments activeConnectionCount to 501 and counts this as a first-install signal for IQ domain. At this scale, IQ domain scoring processes 501 connections in the evaluation window. The risk: domain scoring aggregation with large datasets may timeout, or numeric overflow in percentage calculations (e.g., rework_rate = rework_count / total_installs). If scoring fails mid-evaluation, the cycle may produce INSUFFICIENT_DATA for one domain while other domains complete normally, violating the all-or-nothing evaluation principle. | **INV-QUAL-13 (ZERO_BASE distinction):** `guardZeroBaseDistinction()` ensures that a CSP with 501 connections is clearly not ZERO_BASE — evaluation proceeds. **INV-QUAL-11 (Telemetry Is Prerequisite):** `guardTelemetryCoverage()` gates on telemetry completeness, not connection count. Connection count does not bypass telemetry gating. **INV-QUAL-01 (Pattern-based evaluation):** Scoring aggregates over the P01 window using ratios and percentages, not raw counts. Percentage calculations are bounded [0.0, 1.0] regardless of connection count. **§8 Failure Handling (Classification engine timeout):** If domain scoring fails (timeout or exception), the entire evaluation cycle fails atomically — no partial domain results are emitted. Transaction rolls back. Spring Modulith retries. | (1) Seed CSP-X with activeConnectionCount = 500. (2) Send CL_CONNECTION_ACTIVATED with activationSource = INITIAL. Assert: activeConnectionCount = 501, IQ first-install signal recorded. (3) Trigger evaluation cycle closure for CSP-X. Assert: all 4 domains scored, EVALUATION_CYCLE_CLOSED emitted with 4 domainResults, no numeric overflow in rework_rate or resolution_rate calculations. (4) Verify sla_assessment_history row written with activeConnectionCount = 501. (5) Simulate domain scoring timeout for IQ domain during evaluation. Assert: entire evaluation cycle rolls back (no partial EVALUATION_CYCLE_CLOSED emitted), LOG_QS_CLASSIFICATION_TIMEOUT logged, retry scheduled. |
| ADV-QS-CV-03 | RECOVERY state entered but P10 (P181) / P11 (P182) parameter missing from config — config failure during recovery | CSP-Y is in composite NON_COMPLIANT. All 4 domains improve to COMPLIANT thresholds. QS transitions composite to RECOVERY. The RECOVERY → COMPLIANT transition requires P11 (P182) + P10 (P181) consecutive COMPLIANT evaluation cycles (§3.2 precedence rule #7). However, the SPR config source is temporarily unavailable during the next evaluation cycle. QS attempts to load P181 and P182 at cycle start (batch binding model). If either parameter fails to load and QS uses a null/zero default, recoveryWindowCounter may be compared against 0 — auto-completing RECOVERY instantly without the required sustained performance proof. CSP exits RECOVERY to COMPLIANT without earning it. | **§3.4 Parameter Bindings (Batch binding model):** All parameters are loaded at cycle start. If any parameter fails to load, the conservative default from application.yml is used (P181 = 3, P182 = 3). The system never proceeds with null parameter values. **INV-EXO-09 (Timer Determinism — referenced pattern):** All thresholds are SPR-governed with startup WARN for TBD values. No hardcoded zero defaults exist. | (1) Place CSP-Y in RECOVERY state with recoveryWindowCounter = 0, recoverySourceState = NON_COMPLIANT. (2) Remove P181 from config source (simulate SPR unavailability). (3) Trigger evaluation cycle. Assert: QS loads conservative default P181 = 3 from application.yml, WARN logged at startup. (4) Assert: recoveryWindowCounter increments to 1 (not compared against 0/null). (5) Assert: composite remains RECOVERY (counter 1 < threshold P182 + P181). (6) Verify no QUAL_STATE_COMPLIANT emitted prematurely. (7) Simulate both P181 and P182 missing. Assert: all conservative defaults loaded, evaluation proceeds safely, no instant RECOVERY → COMPLIANT transition. |

### 11.9 — Pre-Code Translation Validation Checklist

> **PURPOSE:** Before any code generation agent begins implementation from this spec, every item below must pass. Failure on any item means the spec has a translation gap that will propagate into code.

- [ ] **State machine fidelity:** Every transition row in §3.2 (domain-level and composite) maps 1:1 to a Quality OS v1.9 §7.1 or §7.2 rule. No transitions added. No transitions omitted. OS Reference column populated for every row.
- [ ] **Parameter fidelity:** Every parameter in §3.4 traces to a SPR-registered P-number. OS Parameter Traceability table complete. No unregistered parameters used in guard conditions or scoring logic. Zone-class differentiation noted where applicable.
- [ ] **Event contract fidelity:** Every emitted event in §4 has Event class, Classification, Replay safety, OS Source, and Routing targets populated. Every payload field matches ESR v2.19 contract exactly. PENDING ESR AMENDMENT annotations present where spec extends beyond current ESR.
- [ ] **Input surface fidelity:** Every consumed event in §5 has OS Source populated. Every consumed event traces to Quality OS v1.10 §9.1 Reads-From or has a PENDING OS AMENDMENT annotation explaining the gap.
- [ ] **Determinism:** No scoring logic, threshold comparison, or state transition depends on runtime values not explicitly bound in §3.4. No floating-point comparison without epsilon. No time-dependent logic without Clock injection.
- [ ] **Internal consistency:** §3.2 transition guards reference only parameters listed in §3.4. §4 routing targets are consistent with ESR consumer lists (or annotated with PENDING ESR AMENDMENT). §5 consumed events match §2C Approved Inputs exactly. §6 command endpoints do not duplicate §5 event endpoints. §11 tests cover every transition in §3.2, every event in §4, and every consumed event in §5.
- [ ] **No section marked PENDING AMENDMENT has been implemented.** All flagged sections produce a build-stop, not a stub.

---

## §12 — Open Issues

| Issue ID | Section | Description | Blocking? | Temporary assumption (if approved) | Resolution |
|---|---|---|---|---|---|
| OI-QS-01 | §3.4 | Quality OS v1.9 parameter table references P06-P09 for SR breach counts and IQ rework rates. SPR v1.17 assigns P06 = EO_PATTERN_FREQ_THRESHOLD (Enforcement OS), P07 = EO_PATTERN_EVAL_WINDOW (Enforcement OS), P08 = EO_FPV_INVESTIGATION_WINDOW_DAYS (Enforcement OS), P09 = CO_BASE_PAYOUT_PER_RECHARGE (Compensation OS). Quality OS internal threshold concepts need new SPR P-numbers. | No | N/A — resolved. | **RESOLVED** — SPR v1.17 assigns P177 (QS_SR_BREACH_COUNT_AT_RISK), P178 (QS_SR_BREACH_COUNT_NON_COMPLIANT), P179 (QS_IQ_BREACH_THRESHOLD), P180 (QS_IQ_REWORK_RATE_THRESHOLD). All local constants replaced with registered P-numbers in §3.4. |
| OI-QS-02 | §3.4 | Quality OS v1.9 references P10 (recovery window AT_RISK -> COMPLIANT) and P11 (recovery window NON_COMPLIANT -> AT_RISK). SPR v1.17 assigns P10 = CO_BONUS_EVAL_WINDOW (Compensation OS), P11 = CO_BONUS_RATE_GOOD (Compensation OS). Need new P-numbers. | No | N/A — resolved. | **RESOLVED** — SPR v1.17 assigns P181 (QS_RECOVERY_WINDOW_CE) and P182 (QS_RECOVERY_WINDOW_II). All local constants replaced with registered P-numbers in §3.4. |
| OI-QS-03 | §3.4 | Quality OS v1.9 references P12 (pattern minimum connections for evaluation). SPR v1.17 assigns P12 = CO_BONUS_RATE_VERY_GOOD (Compensation OS). Need new P-number. | No | N/A — resolved. | **RESOLVED** — SPR v1.17 assigns P183 (QS_PATTERN_MINIMUM). Local constant replaced with registered P-number in §3.4. |
| OI-QS-04 | §3.4 | Quality OS v1.9 references P13 (composite AT_RISK trigger — domain count) and P14 (composite NON_COMPLIANT trigger). SPR v1.17 assigns P13 = CO_BONUS_RATE_EXCELLENT, P14 = CO_CARRY_FEE_RATE_PER_DAY. Need new P-numbers. | No | N/A — resolved. | **RESOLVED** — SPR v1.17 assigns P184 (QS_COMPOSITE_AT_RISK_TRIGGER) and P185 (QS_COMPOSITE_NON_COMPLIANT_TRIGGER). Local constants replaced with registered P-numbers in §3.4. |
| OI-QS-05 | §3.4 | Quality OS v1.9 references P16 (Pull Ratio review threshold). SPR v1.17 assigns P16 = CO_CARRY_FEE_IDLE_THRESHOLD. Need new P-number. | No | Temporary: P16_local=50% with WARN at startup. Pull Ratio is diagnostic, not operational — does not trigger enforcement or compensation actions. | OPEN — awaiting SPR amendment. Non-blocking because P16 is monitoring-only. |
| OI-QS-06 | §3.4 | P17_CE (Chronic AT_RISK window for Complaint Experience domain) is not registered in SPR v1.17. SPR lists P17_SS, P17_SR, P17_IQ but not P17_CE. CE is a new domain from BDN-QU-04 (Quality OS v1.9). | No | N/A — resolved. | **RESOLVED** — SPR v1.17 assigns P186 (QS_CE_CHRONIC_WINDOW) as the P17_CE equivalent. Local constant replaced with registered P-number in §3.4. |
| OI-QS-07 | §5, §6 | CUSTOMER_RATING_SUBMITTED emitter is listed as "QS (via Customer App surface)" in ESR v2.19. Exact ingestion pathway (Customer App -> API Gateway -> QS endpoint) needs architectural confirmation. Current assumption: POST /quality/customer-rating-submitted serves as both external command (§6) and domain event publication (§4). Duplicate POST /quality/customer-rating removed (v1.2 Groups B-E) — single endpoint POST /quality/customer-rating-submitted retained (aligns with ESR event name). Architectural confirmation should validate the chosen endpoint. | No | Temporary: implement as external command endpoint per §6. Customer App POSTs to QS, QS stores and publishes domain event. | OPEN — awaiting architecture confirmation of Customer App -> QS pathway. Non-blocking for build. |
| OI-QS-08 | §3.1c, §3.2, §5 | Telemetry data source for Service Stability domain (uptime, speed, latency from NetBox pings) is not yet formalized as an OS or ESR event source. Quality OS v1.9 §9.1 notes: "Some input sources (System Telemetry) are not yet fully formalized." QS needs telemetry data to score SS domain but no ESR event delivers it. | No | N/A — resolved. | **RESOLVED** — TELEMETRY_SNAPSHOT_AVAILABLE consumed event added to §5 and §2C. Published by telemetry-pipeline-svc (named surface). POST /quality/telemetry-snapshot-available. Delivers per-connection uptimePct, avgSpeedMbps, avgLatencyMs for SS domain scoring. Chunked by zone (max 100 connections per event). |
| OI-QS-09 | §3.1c, §5 | Installation event source for Installation Integrity domain (INSTALL_EVENT_COMPLETE, INSTALL_EVENT_REWORK referenced in Quality OS v1.9 §9.1) is not formalized in ESR v2.19. These events do not exist as canonical ESR events. | No | N/A — resolved. | **RESOLVED** — Derive installation quality data from existing CLS events: (1) CL_CONNECTION_ACTIVATED with activationSource = INITIAL counts as successful first-install signal. (2) CL_CONNECTION_REQUESTED with entryReason = RETRY counts as rework/retry signal for IQ rework rate calculation. Derivation notes added to §5 semantic validation for CL_CONNECTION_ACTIVATED. See §5 CL_CONNECTION_ACTIVATED derivation note. |
| OI-QS-11 | §9, §12 | Scaffold v2.12 S04 does not yet include QS database tables (sla_states, sla_assessment_history, complaint_resolution_data, customer_rating_data, connection_tracking). Scaffold amendment required to register QS database schema. | No | Tables defined in §3.3 and §9. Flyway migrations listed in §9.4. Non-blocking for build — tables are QS-internal and Flyway-managed. | OPEN — pending Scaffold update. |
| OI-QS-10 | §6, §3.1c | Domain 4 (Complaint Experience) UX semantics remain blocked on EX-05 from Product. QS accepts customer ratings via POST /quality/customer-rating-submitted (single endpoint after FIX-17 dedup removal), but full IQ domain scoring from customer ratings is deferred until EX-05 is resolved. QS persists ratings and publishes CUSTOMER_RATING_SUBMITTED; CE domain scoring uses available data. | No | QS accepts and persists ratings. CE domain scores using available rating data. Full IQ domain scoring integration deferred. | OPEN — awaiting EX-05 resolution from Product. Non-blocking for build. |

**Section status:**
- [ ] All blocking issues resolved (remaining blocking: none. Remaining open non-blocking: OI-QS-05, OI-QS-07, OI-QS-10, OI-QS-11)
- [ ] All temporary assumptions approved by Satyam (remaining: OI-QS-05 P16_local, OI-QS-07 Customer App pathway, OI-QS-10 EX-05 pending, OI-QS-11 Scaffold table registration)
- [ ] Section marked CLEAR — approved for build

---

## §13 — Version History

| Version | Date | Changes |
|---|---|---|
| v1.0 | March 21, 2026 | Fresh build following Build Spec Creation Plan (Phase 1-3). Quality OS v1.9 (LOCKED). ESR v2.19, SPR v1.17, Scaffold v2.9, Routing Registry v1.10. 8 emitted events (7 CANONICAL + 1 INTERNAL), 8 consumed events + 1 external command endpoint (CUSTOMER_RATING_SUBMITTED). 4 SLA domains (INSTALLATION_INTEGRITY, SERVICE_STABILITY, SERVICE_RESOLUTION, COMPLAINT_EXPERIENCE). Batch evaluation via 30-min scanner. Telemetry gating (P122-P124), chronic P17 detection, ZERO_BASE handling (INV-QUAL-13), simultaneous breach handling (INV-QUAL-14), complaint reclassification (BDN-SR-03). 15 invariants. 25 state machine tests. 9 open issues (6 blocking: SPR registration gaps OI-QS-01 through OI-QS-04 + OI-QS-06, telemetry source OI-QS-08, install event source OI-QS-09). |
| v1.0.1 | March 22, 2026 | OI resolution patch. SPR v1.17 integration: P177-P186 registered, replacing all P06-P14 local constants (OI-QS-01 through OI-QS-04 RESOLVED). P186 (QS_CE_CHRONIC_WINDOW) registered for P17_CE (OI-QS-06 RESOLVED). TELEMETRY_SNAPSHOT_AVAILABLE consumed event added to §5 and §2C from telemetry-pipeline-svc (OI-QS-08 RESOLVED). IQ domain derivation: CL_CONNECTION_ACTIVATED (activationSource=INITIAL) + CL_CONNECTION_REQUESTED (entryReason=RETRY) for install quality signals (OI-QS-09 RESOLVED). 10 consumed events + 1 external command (up from 8+1). 30 state machine tests (up from 25). 7 OIs resolved, 2 non-blocking remain (OI-QS-05, OI-QS-07). 0 blocking issues. |
| v1.0.2 | March 22, 2026 | Mechanical fixes: (1) CL_CONNECTION_ACTIVATED §5 — added explicit activationSource semantics note: INITIAL counts as first-install signal for IQ domain, RESUME increments activeConnectionCount only (no IQ first-install signal). (2) TELEMETRY_SNAPSHOT_AVAILABLE §5 — clarified dual idempotency: primary key = processed_events(eventId), secondary business-key check = (cspId + zoneId + evaluationWindowStart) to prevent duplicate measurement data per window. |
| v1.1 | March 22, 2026 | Part B decisions QS-1.2 and QS-4.2. **QS-1.2:** Added POST /quality/customer-rating endpoint to §6 (Customer App source, validated connection_id + customer_id + rating 1-5, publishes CUSTOMER_RATING_SUBMITTED). OI-QS-10 added: Domain 4 (Complaint Experience) full IQ domain scoring from customer ratings deferred pending EX-05. **QS-4.2:** RECOVERY state entry restricted to NON_COMPLIANT only (AT_RISK recovers directly to COMPLIANT via P181). RECOVERY → COMPLIANT requires P17 consecutive COMPLIANT evaluation cycles. AT_RISK → RECOVERY transition removed. Composite transition table updated. 5 new conformance tests (T-31 through T-35) for RECOVERY state behavior. Precedence rule #7 updated for P17 dual application. 35 state machine tests (up from 30). |
| v1.2 | March 23, 2026 | QS-4.2 reverted per architecture review. RECOVERY state restored to OS-compliant model: entry from both AT_RISK and NON_COMPLIANT. Recovery windows use P10 (P181) / P11 (P182), not P17. P17 restored to chronic escalation only. Tests T-31 through T-35 updated. Added SPEC CORRECTION RULE to §1. **Groups B-E (QS audit fixes FIX-07 through FIX-21):** (B) ESR payload alignment: PENDING ESR AMENDMENT on overall_quality_state 6-enum gap (FIX-07), CS consumer stale in ESR (FIX-08), Event class (FACT/INTERNAL) added to all 8 events (FIX-09). (C) OS translation gaps: OS Parameter Traceability table added to §3.4 mapping OS P01-P18 to SPR (FIX-10), P181/P182 cross-domain rename notes (FIX-11), PENDING OS AMENDMENT on P186 missing from OS chronic rule (FIX-12), PENDING OS AMENDMENT on DECLINE_PATTERN missing from OS Reads-From (FIX-13), zone-class threshold selection note for SS params (FIX-15). (D) Mechanical: T-16 and Chain 3 migrated from CL_STATE_CHANGED to CL_CONNECTION_DEACTIVATED (FIX-16), duplicate POST /quality/customer-rating endpoint removed (FIX-17), CIS added to AT_RISK/NON_COMPLIANT/COMPLIANT routing targets (FIX-18), OI-QS-11 added for Scaffold database table registration (FIX-19). (E) Structural prevention: OS Reference column added to all §3.2 transition rows, OS Source rows added to all §4 emitted and §5 consumed events (FIX-20), §11.9 Pre-Code Translation Validation Checklist added (FIX-21). 4 open non-blocking issues (OI-QS-05, OI-QS-07, OI-QS-10, OI-QS-11). |
| v1.3 | March 23, 2026 | Consultant conditional pass response — codegen stop rule added, P03/P05 traceability warnings strengthened, P181/P182 implementation naming guidance added. Remaining OS/ESR amendments tracked in §12 with hard stop rule. |
| v1.3.1 | March 23, 2026 | Final codegen-safety fixes (FIX-22 through FIX-25). **FIX-22:** PENDING AMENDMENT sections made visually non-executable — hard BLOCKED barrier added to §5 DECLINE_PATTERN (full codegen stop), payload validation blocked annotation added to §4 EVALUATION_CYCLE_CLOSED for overallQualityState and domainResults[].state extended enums, §2C DECLINE_PATTERN row annotated non-executable. **FIX-23:** Dual idempotency precedence rule added to §7 — defines check order (eventId first, then business-key) and two-row storage for TELEMETRY_SNAPSHOT_AVAILABLE and CUSTOMER_RATING_SUBMITTED. Note added to processed_events schema. **FIX-24:** CSP auto-initialization removed from §8 failure handling — unknown CSPs no longer auto-created on arbitrary events. First-time CSP initialization moved to §5 CL_CONNECTION_ACTIVATED (only valid entry point). Test T-36 added to §11.1. **FIX-25:** §3.3 activeConnectionCount description corrected from CL_STATE_CHANGED to CL_CONNECTION_DEACTIVATED / CL_CSP_CHANGED (aligns with CLS-B1 migration). 36 state machine tests (up from 35). |
| v1.3.2 | March 23, 2026 | **FIX-26:** DECLINE_PATTERN full handler specification moved from §5 to Appendix D (Deferred / Non-Executable Inputs). §5 stub replaced with minimal BLOCKED table pointing to Appendix D. §2C notes simplified to reference Appendix D. Appendix D created with full handler table, inbound payload fields, and reinstatement instructions — preserved for architecture review, excluded from codegen. **FIX-27:** CSP initialization boundary prohibition added to §2 — sla_states record creation restricted exclusively to CL_CONNECTION_ACTIVATED processing path (see FIX-24). Prevents phantom CSP records from misrouted events. |
| v1.3.3 | March 23, 2026 | **QS-RE-01 + unblock patch.** (1) QUAL_TRIGGER_METRIC_PUBLISH annotation added to §4 — OS §9.2 signal coverage satisfied via projection layer CDC pipeline, not discrete event. (2) DECLINE_PATTERN unblocked: Quality OS v1.10 §9.1 now authorizes this input. Full handler reinstated from Appendix D to §5. §2C BLOCKED marker removed. Appendix D removed (content moved back). (3) EVALUATION_CYCLE_CLOSED unblocked: ESR v2.19+ extended enum authorized. PENDING ESR AMENDMENT and PAYLOAD VALIDATION BLOCKED annotations removed from §4. CS consumer ESR amendment landed. (4) P17-CE PENDING OS AMENDMENT removed — Quality OS v1.10 §7.1 now includes P186 in combining rule. (5) Cover page refs updated: Quality OS v1.10, ESR v2.19, Scaffold v2.12. |

---

## Sign-Off

| Role | Name | Date | Status |
|---|---|---|---|
| System Designer (SD1) | Mukul | 2026-03-24 | APPROVED |
| Cross-review (SD2) | Adit | — | Pending |
| Architecture gate | Satyam | — | Pending |

**Gate conditions — all must be true before sign-off is valid:**
- [ ] §12 is CLEAR — no blocking open issues remain
- [ ] No placeholder text remains anywhere in the document
- [ ] No bracketed fill markers `[ ]` remain in any section
- [ ] Every §8 failure row has a structured log code specified
- [ ] Every §1 invariant has an enforcement mechanism and violation pattern specified
- [ ] §2C Approved Inputs is complete — no unlisted input types
- [ ] §2C Timer Detail is complete for every timer listed
- [ ] §3.4 Parameter Bindings lists every SPR parameter this service reads — no unlisted params
- [ ] Every §4 event has Classification (CANONICAL/INTERNAL) and Replay safety (REPLAY-SAFE/SIDE-EFFECT-SENSITIVE) specified
- [ ] Every §5 consumed event has State derivation (SEQUENCE-DEPENDENT/TRUTH-DERIVED) and Semantic validation specified
- [ ] Every §5 endpoint has an authorization check specified
- [ ] Every §5 endpoint has an idempotency check specified
- [ ] §9.4 Flyway migrations listed with exact file names
- [ ] §11.7 Chain test coverage declared — chains and test case IDs listed
- [ ] No Invention Declaration — signed by SD1, OS→Spec trace table complete, all rows TRACED

**Spec status on sign-off:** DRAFT — 0 blocking open issues remaining (OI-QS-01 through OI-QS-04, OI-QS-06, OI-QS-08, OI-QS-09 resolved). 4 non-blocking open issues remain (OI-QS-05, OI-QS-07, OI-QS-10, OI-QS-11).

---

## No Invention Declaration (MANDATORY — Hard Gate)

> I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every state, event, transition, guard, and parameter in this spec has direct authority in Quality OS v1.10 (LOCKED). If any behaviour was unclear in the OS, I have flagged it as an open item — I have not filled the gap with spec-layer invention.

**Signed:** Mukul (SD1) | **Date:** 2026-03-24
**Cross-reviewed:** _______________ (Adit, SD2) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

## OS → Spec Trace Table (MANDATORY — Template v2.5)

> Every state, event, transition, and parameter in this spec traces to Quality OS v1.10 (LOCKED).

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| State: COMPLIANT | §3.1 | Quality OS v1.10 §4.1 | TRACED |
| State: AT_RISK | §3.1 | Quality OS v1.10 §4.1 | TRACED |
| State: NON_COMPLIANT | §3.1 | Quality OS v1.10 §4.1 | TRACED |
| State: RECOVERY | §3.1 | Quality OS v1.10 §4.1 | TRACED |
| Emitted: QUAL_STATE_AT_RISK | §4 | Quality OS v1.10 §7.2 | TRACED |
| Emitted: QUAL_STATE_NON_COMPLIANT | §4 | Quality OS v1.10 §7.2 | TRACED |
| Emitted: QUAL_STATE_COMPLIANT | §4 | Quality OS v1.10 §7.2 | TRACED |
| Emitted: QUAL_STATE_RECOVERY | §4 | Quality OS v1.10 §7.2 | TRACED |
| Emitted: EVALUATION_CYCLE_CLOSED | §4 | Quality OS v1.10 §7.2 | TRACED |
| Emitted: TELEMETRY_RELIABILITY_BREACH | §4 | Quality OS v1.10 §7.2 | TRACED |
| Emitted: COMPLAINT_VOLUME_ANOMALY_FLAG | §4 | Quality OS v1.10 §7.2 | TRACED |
| Emitted: CUSTOMER_RATING_SUBMITTED | §4 | Quality OS v1.10 §7.2 | TRACED |
| Internal: EVALUATION_CYCLE_STATE_CHANGED | §4 | Quality OS v1.10 §7.2 (INTERNAL) | TRACED |
| Inbound: CL_CONNECTION_ACTIVATED | §5 | Quality OS v1.10 §7.1 | TRACED |
| Inbound: CL_CONNECTION_REQUESTED | §5 | Quality OS v1.10 §7.1 | TRACED |
| Inbound: CL_CONNECTION_PAUSED | §5 | Quality OS v1.10 §7.1 | TRACED |
| Inbound: CL_CONNECTION_DEACTIVATED | §5 | Quality OS v1.10 §7.1 | TRACED |
| Inbound: CL_CSP_CHANGED | §5 | Quality OS v1.10 §7.1 | TRACED |
| Inbound: COMPLAINT_RESOLUTION_SIGNAL | §5 | Quality OS v1.10 §7.1 | TRACED |
| Inbound: DECLINE_PATTERN | §5 | Quality OS v1.10 §9.1 | TRACED |
| Inbound: SRS_HEALTHY_WINDOW_CONFIRMED | §5 | Quality OS v1.10 §7.1 | TRACED |
| Inbound: COMPLAINT_RECLASSIFIED_TO_PLATFORM | §5 | Quality OS v1.10 §7.1 | TRACED |
| Inbound: TELEMETRY_SNAPSHOT_AVAILABLE | §5 | Quality OS v1.10 §7.1 | TRACED |
| Inbound: CUSTOMER_RATING_SUBMITTED (external) | §5 | Quality OS v1.10 §7.1 | TRACED |
| Params: P01, P02, P03, P04, P05 (core thresholds) | §3.4 | Quality OS v1.10 §5 | TRACED |
| Params: P17_SS, P17_SR, P17_IQ, P186 (chronic windows) | §3.4 | Quality OS v1.10 §5 | TRACED |
| Params: P18, P122, P123, P124, P125 (telemetry + sample) | §3.4 | Quality OS v1.10 §5 | TRACED |
| Params: P126, P127, P128, P129 (SS/SR thresholds) | §3.4 | Quality OS v1.10 §5 | TRACED |
| Params: P130, P131 (CE thresholds) | §3.4 | Quality OS v1.10 §5 | TRACED |
| Params: P177, P178, P179, P180 (breach thresholds) | §3.4 | Quality OS v1.10 §5 | TRACED |
| Params: P181, P182, P183, P184, P185 (recovery + composite) | §3.4 | Quality OS v1.10 §5 | TRACED |
| Domain model (SS, SR, IQ, CE — 4 domains) | §3.1 | Quality OS v1.10 §3 | TRACED |
| Composite SLA derivation logic | §3.2 | Quality OS v1.10 §4.3 | TRACED |
| Chronic AT_RISK escalation (min P17_x consecutive windows) | §3.2 | Quality OS v1.10 §4.2 | TRACED |

---

**Spec status:** APPROVED FOR BUILD — pending Satyam architecture gate sign-off and Adit cross-review.

---
*Wiom Quality Service Build Spec v1.3.3 | Template v2.5 | Spring Modulith + HTTP Routing Registry Edition | March 2026 | DRAFT*
