# Service Build Spec — Support & Resolution Service (SRS)
**Version:** v1.6
**Status:** APPROVED
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | Support & Resolution Service (SRS) |
| OS document + version | Support & Resolution OS v1.2 (LOCKED) |
| Backend Architecture version | Backend Architecture v2.0 |
| Scaffold version | Scaffold v2.16 (LOCKED) |
| ESR version | ESR v2.19 (LOCKED) |
| SPR version | SPR v1.17 (LOCKED) |
| Wave | Wave 3 |
| Kubernetes name | `resolution-svc` |
| System designer | SD2 (Adit) |
| Open issue IDs referenced | OI-SR-04, OI-SR-05, OI-SR-07, OI-SR-08, OI-SR-12, OI-SR-13 (all non-blocking or approved fallback) |
| Approved by (architecture gate) | Satyam — pending |

> **BUILD SEQUENCING:** SRS is Wave 3. Depends on CL OS v1.3, D&A OS v1.4, Quality OS v1.7 (Service Resolution domain), Enforcement OS v1.5, and CAEO v1.0. Backend build begins only after Gate 1 (backbone operational) and after all upstream services have approved build specs or locked OS + ESR contracts. Per OS §6.1 — do not begin build until gate conditions are met.

> **AGENT RULE:** This spec is the sole input to code generation for this service. The agent must not read OS documents, ESR, or architecture documents directly. If this spec is incomplete, the agent must stop and flag — not invent behavior to fill the gap.

---

## §0 — Single Responsibility Statement

**This service is responsible for:**

The canonical lifecycle of every service complaint in the Wiom platform. SRS owns the complaint state machine (10 states), processes multi-channel intake (customer app, call center, system telemetry, social escalation, field escalation), runs a deterministic three-layer classification engine (raw input → primary class → secondary subtype), creates and routes resolution tasks deterministically to CSP or platform executors, manages escalation tiers (Tier 0 first-response, Tier 1 supervisor, Tier 2 platform takeover) with dual-clock governance (complaint resolution clock + escalation intervention timer), governs sequential resolution verification (telemetry-first then customer), emits COMPLAINT_RESOLUTION_SIGNAL to Quality OS on every closed or unresolvable complaint, and emits SRS_HEALTHY_WINDOW_CONFIRMED to Quality OS at the close of each pipeline health evaluation window (AMD-SR-02). SRS maintains an append-only complaint record per complaint_id, partitioned by connection_id for event ordering.

**This service is NOT responsible for:**

- Defining connection state — CLS authority. SRS reads connection state but does not write it.
- Routing CSP allocation — DAS authority. SRS routes to the assigned CSP but does not make allocation decisions.
- Calculating SLA scores — QS authority. SRS emits COMPLAINT_RESOLUTION_SIGNAL; Quality OS computes SLA from it.
- Determining CSP compensation — CS authority.
- Triggering enforcement — ES authority. SRS feeds pattern signals to QS; QS feeds pattern detection to ES. No direct SRS → ES path.
- Governing customer requests (plan change, shifting, name update) — RH-SPEC-01 flow.
- Customer recharge entitlement — CAES/CAEO authority.
- Managing exit lifecycle — XS authority.

> **CRITICAL INVARIANT (SRS-ESR-01):** Enforcement OS must NOT subscribe to any SRS event directly. The only valid path from SRS to ES is: SRS → QS → ES. Individual complaints are signals; patterns drive enforcement via Quality OS. Any direct ES subscription to SRS events violates INV-SR-18 and is architecturally prohibited.

> **AGENT RULE:** The paragraphs above are the bounding box for this service. The agent must not implement behavior outside this description. If a scenario requires behavior outside this description, flag it — do not expand scope.

---

## §1 — Invariant Checklist

> **AGENT RULE:** Every invariant below must be implemented as a named guard function. Invariants are not comments. Each one is a runtime check. Violation handling is not uniform — follow the exact pattern specified per invariant row.

| Invariant ID | Rule (exact from SR OS v1.2) | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| INV-SR-01 | Every complaint has exactly ONE canonical state at any time. No dual states. No ambiguous state. | `guardSingleState()` | complaint_state field is non-nullable enum. Checked before every state write. | (A) Reject locally — return 422 + LOG_GUARD_VIOLATION. No event emitted. |
| INV-SR-02 | Classification is deterministic. Identical raw input always produces identical primary class. No human triage discretion. | `guardDeterministicClassification()` | Classification engine uses rules table only. No manual override endpoint exposed. | (A) Reject if manual classification attempted — return 403 + LOG_CLASSIFICATION_OVERRIDE_REJECTED. |
| INV-SR-03 | Every classified complaint produces exactly one output — a task (for CSP or platform) or an informational resolution. No complaint is silently dropped. | `guardNoSilentDrop()` | Translation engine must produce exactly one output per classified complaint. Validated after every CLASSIFIED → ASSIGNED or CLASSIFIED → REDIRECTED transition. | (B) Publish SIGNAL_EMISSION_FAILURE + alert ops if output cannot be determined. |
| INV-SR-04 | Every closed or unresolvable complaint emits exactly one COMPLAINT_RESOLUTION_SIGNAL to Quality OS. No complaint closes without emitting a signal. | `guardSignalEmission()` | publishEvent(ComplaintResolutionSignal) is mandatory in RESOLVED → CLOSED and all → UNRESOLVABLE transitions. Validated atomically in @Transactional. | (B) Publish SIGNAL_EMISSION_FAILURE + ops alert. Complaint remains in RESOLVED — does not close silently. |
| INV-SR-05 | CLOSED, UNRESOLVABLE, and REDIRECTED are terminal. No transition out. | `guardTerminalState()` | Checked before every state write. Terminal states have no outbound transitions in the state machine. | (A) Reject — return 422 + LOG_TERMINAL_STATE_VIOLATION. |
| INV-SR-06 | Within the dedup window (P94), duplicate submissions from the same customer on the same connection_id AND same primary_class AND same secondary_subtype are collapsed into a single record with submission_count incremented. Different primary_class or different secondary_subtype always creates a new record. | `guardDedup()` | Dedup check on (connection_id, primary_class, secondary_subtype) within P94 window before creating new complaint record. | Return 200, link to existing complaint_id. Log DUPLICATE_COLLAPSED. |
| INV-SR-07 | No event outside §4 may be emitted by SRS. | Structural — ESR authority. | Code review gate + S-02 schema invention test. HttpRoutingPublisher rejects events not in routing registry. | Flag during code review. EVENT_AUTHORITY_VIOLATION logged by HttpRoutingPublisher. |
| INV-SR-08 | Partition key for all complaint-scope SRS events is connection_id, not complaint_id. **Exception:** system-scope events (SRS_HEALTHY_WINDOW_CONFIRMED) use event_id as partition key per ESR authority — these events have no connection_id. | `guardPartitionKey()` | Event builder sets partition_key = connection_id on every complaint-scope event. SRS_HEALTHY_WINDOW_CONFIRMED uses event_id. Validated before publishEvent(). | (A) Reject complaint-scope event publication if partition_key ≠ connection_id. LOG_PARTITION_KEY_VIOLATION. |
| INV-SR-09 | Every complaint record preserves its intake channel. Classification normalises complaints — it does not erase channel truth. | `guardChannelPreservation()` | intake_channel field is set at INTAKE and is immutable thereafter. No UPDATE permitted on intake_channel. | (A) Reject any update to intake_channel. LOG_IMMUTABLE_FIELD_VIOLATION. |
| INV-SR-10 | Complaint records are independent. Multiple complaints on the same connection are separate records. Complaint intensity (count) is preserved. | Structural — no collapsing logic outside P94 dedup window. | No complaint-collapsing logic outside guardDedup(). Each complaint_id is independent. | (A) Reject any attempt to merge active complaints outside P94 window. |
| INV-SR-11 | Within the dedup window (P94), duplicate submissions collapse by (connection_id, primary_class, secondary_subtype). Different primary_class or different secondary_subtype always creates a new record. | `guardDedup()` | See INV-SR-06. Same guard — tighter dedup key preserves intensity signal. | Return 200 + link to existing. New record for different subtype. |
| INV-SR-12 | COMPLAINT_RESOLUTION_SIGNAL schema is locked. No field may be added or removed without OS amendment. | `guardSignalSchema()` | Signal Java record is locked. Field additions require SR OS v1.2 amendment. AWS Glue Schema Registry validates at runtime. | (A) Build fails if schema deviates from §4 definition. Glue validation failure → LOG_SCHEMA_VIOLATION. |
| INV-SR-13 | Complaints resolved by Platform executor must not affect CSP SLA score in Quality OS Service Resolution domain. executor_type = PLATFORM in COMPLAINT_RESOLUTION_SIGNAL is the authoritative flag. | `guardExecutorTypeInSignal()` | executor_type field is mandatory in COMPLAINT_RESOLUTION_SIGNAL. Set from active task executor_type at resolution. Never null. | (A) Reject signal emission if executor_type is null. LOG_MISSING_EXECUTOR_TYPE. |
| INV-SR-14 | Problem type determines path. Executor domain determines owner. These are two separate classification layers and must never be conflated. | Structural — classification engine and translation engine are separate components. | Classification engine (INTAKE → CLASSIFIED) and translation engine (CLASSIFIED → ASSIGNED) are separate code paths. No shared logic. | Code review gate — flag any merge of classification + translation logic. |
| INV-SR-15 | TIMEOUT_AUTO_RESOLVED resolutions are structurally valid RESOLVED outcomes. Flagged with customer_verification_outcome = CUSTOMER_UNVERIFIED in the signal. | `guardTimeoutAutoResolved()` | TIMEOUT_AUTO_RESOLVED is a valid value in the resolution_outcome enum. No special-case rejection. customer_verification_outcome = CUSTOMER_UNVERIFIED is set automatically on P97 timeout path. | No rejection — this is a valid path. Ensure CUSTOMER_UNVERIFIED is set correctly. |
| INV-SR-16 | The complaint resolution clock starts at INTAKE and runs continuously to CLOSED or UNRESOLVABLE. It NEVER resets on escalation or tier change. The escalation intervention timer (P93) is a separate per-tier operational clock. Engineering must implement these as two distinct timer objects. | `guardResolutionClock()` | resolution_clock_start is set at INTAKE and is immutable. No UPDATE to this field ever. Escalation timer is a separate object. | (A) Reject any attempt to reset resolution_clock_start. LOG_IMMUTABLE_CLOCK_VIOLATION. |
| INV-SR-17 | REDIRECTED complaint records are retained in analytics. No COMPLAINT_RESOLUTION_SIGNAL is emitted for REDIRECTED complaints. REDIRECTED records must not appear in Quality OS Service Resolution domain calculations. | `guardRedirectedNoSignal()` | CLASSIFIED → REDIRECTED transition explicitly skips publishEvent(ComplaintResolutionSignal). Record is closed with outcome = REDIRECTED. | (A) Reject any attempt to emit COMPLAINT_RESOLUTION_SIGNAL for REDIRECTED complaints. LOG_INVALID_SIGNAL_ATTEMPT. |
| INV-SR-18 | Enforcement OS must not subscribe directly to any event emitted by SRS. The only valid path from SRS to Enforcement OS is: COMPLAINT_RESOLUTION_SIGNAL → Quality OS pattern detection → Enforcement OS. | Structural — routing registry must not include ES as a consumer of any SRS event. | Routing registry configuration excludes ES from all SRS event consumers. Code review gate. | FLAG at routing registry configuration time. LOG_ENFORCEMENT_DIRECT_SUBSCRIPTION if detected. |
| INV-SR-19 | At the SLA boundary, resolution preempts escalation for the same complaint. Resolution at or before the deadline is within SLA (threshold inclusive per BDN-GLOBAL-01). | `guardResolutionPrecedence()` | If RESTORATION_CONFIRMED and escalation timer fire within P_SR_TIE_WINDOW, resolution is processed first. Escalation suppressed if complaint already in RESOLVED or PENDING_VERIFICATION at evaluation time. @Transactional row-level lock on complaint record prevents concurrent writes. | Escalation suppressed with LOG_TIMER_STALE_SKIP. No COMPLAINT_ESCALATED emitted if already resolved. |
| INV-SR-20 | Reclassification from CSP-attributed to platform-owned requires system-verifiable evidence. CSP self-declaration alone is insufficient. Reclassification is time-bounded by P_SR_RECLASS_WINDOW — after expiry, attribution is final. | `guardReclassification()` | T12 guard requires: source state = ASSIGNED or ESCALATED, evidence field present and system-verifiable, within P_SR_RECLASS_WINDOW from assigned_at. | (A) Reject without evidence or outside window. LOG_RECLASSIFICATION_REJECTED. |
| INV-SR-21 | Reopened complaints within P_SR_REOPEN_WINDOW on same connection_id + same primary_class + (same secondary_subtype OR same CAEO access context) are the same issue. No new SLA clock. Outside window = new complaint. | `guardReopenWindow()` | On new COMPLAINT_SUBMITTED: check for closed complaint within P_SR_REOPEN_WINDOW matching similarity criteria. If match: attach to lineage, is_reopen = true, reopen_count++, resolution_clock resumes from original intake. | Attach to lineage or create new per window rule. LOG_REOPEN_LINKED or LOG_NEW_COMPLAINT_CREATED. |
| INV-SR-22 | Non-response to an assigned task triggers automated escalation within P_SR_RESPONSE_WINDOW. No manual calling. No indefinite ASSIGNED state. | `guardMaxHandoff()` + first_response_check timer | @Scheduled first_response_check fires at P_SR_RESPONSE_WINDOW. Checks first_response_at IS NULL. If null → T5 fires. | FIRST_RESPONSE_MISSED emitted. State → ESCALATED Tier 0. LOG_FIRST_RESPONSE_MISSED. |

---

## §2 — Boundary Prohibitions

> **AGENT RULE:** Every item below is a hard constraint. If generating code that would violate any prohibition, stop and flag. Do not find a workaround.

| This service must NEVER: | Architectural reason |
|---|---|
| Read directly from another service's database | RDS security group isolation — cross-DB reads are architecturally prohibited. |
| Make direct HTTP calls to adjacent services bypassing HttpRoutingPublisher | All cross-service dispatch goes through HttpRoutingPublisher for routing registry + Permit.io enforcement. |
| Emit an event it does not own per ESR Event Authority Registry | SRS emits exactly the 11 events in §4. No others. |
| Call publishEvent() outside a @Transactional method | Spring Modulith atomicity requires state write + event_publication in same transaction. |
| Write to another service's state store | Domain ownership is absolute. |
| Allow Enforcement OS to subscribe to SRS events directly | INV-SR-18 + SRS-ESR-01. The only path SRS → ES is via QS pattern detection. |
| Allow manual classification override | INV-SR-02. Classification engine uses rules table only. No admin override endpoint. |
| Create tasks for REQUEST-classified complaints | REQUEST → REDIRECTED. No task created. No COMPLAINT_RESOLUTION_SIGNAL emitted. |
| Reset the complaint resolution clock | INV-SR-16. resolution_clock_start is set at INTAKE and is immutable. |
| Emit COMPLAINT_RESOLUTION_SIGNAL for REDIRECTED complaints | INV-SR-17. REDIRECTED = no signal. Record retained for analytics only. |
| Introduce split events (RESTORATION_TASK_CREATED, COMPLAINT_TASK_ASSIGNED) | Satyam rule March 23, 2026: no split event may be introduced until receiving OS defines inbound contract. These are v2 items. |

---

## §2B — Dependency Declaration

**This service is allowed to depend on:**

| Dependency | Type | Purpose |
|---|---|---|
| Spring ApplicationEventPublisher | Infrastructure | Domain event publication within @Transactional. Spring Modulith intercepts and persists to event_publication in same transaction. |
| HttpRoutingPublisher (shared library) | Infrastructure | Cross-service event dispatch. Reads routing rules from Redis registry. Checks Permit.io authorization. Dispatches after commit. |
| ServiceAuthorizationFilter (shared library) | Infrastructure | Inbound request authorization. Every incoming HTTP request verified against Permit.io PDP before controller handles it. |
| Own PostgreSQL instance | Infrastructure | complaints, tasks, escalations, processed_events tables. No other service's database. |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. This service does not write to Redis. |
| AWS Glue Schema Registry | Infrastructure | HttpRoutingPublisher validates event payloads at runtime. Business code does not call Glue directly. |
| Permit.io PDP (local sidecar) | Infrastructure | ServiceAuthorizationFilter makes sub-millisecond authorization checks. No external network call on hot path. |
| Spring @Scheduled | Infrastructure | Timer-based: P91/P92 resolution SLA check, P93 escalation intervention, P97 customer verification timeout, P98 telemetry confirmation window, P_SR_RESPONSE_WINDOW first-response check, P_SR_ESCALATION_WINDOW handoff window. |

**This service must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Other service PostgreSQL instances | RDS isolation. |
| Enforcement OS directly | INV-SR-18 + SRS-ESR-01. |
| Compensation OS | Resolution does not affect CSP compensation directly. Quality OS mediates. |
| Payment OS | No financial interaction. |
| Kafka / EventBridge / any message bus | Architecture uses Spring Modulith + HTTP. Message bus eliminated. |
| RestClient / WebClient called directly (bypassing HttpRoutingPublisher) | Must go via HttpRoutingPublisher. |

---

## §2C — Approved Inputs

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP command (external) | COMPLAINT_SUBMITTED | Customer App → POST /resolution/complaints | JWT/OAuth. Customer-reported complaint intake. |
| HTTP command (external) | COMPLAINT_LOGGED_BY_OPS | Admin interface → POST /resolution/complaints/ops | JWT/OAuth. Call center / social / field escalation intake. |
| HTTP command (external) | RESTORATION_CONFIRMED | CSP App → POST /resolution/complaints/{id}/resolve | JWT/OAuth. Executor resolution confirmation. |
| HTTP command (external) | CUSTOMER_VERIFICATION_RESPONSE | Customer App → POST /resolution/complaints/{id}/verify | JWT/OAuth. Customer confirms or denies resolution. |
| HTTP event dispatch (internal) | TELEMETRY_ANOMALY_DETECTED | Telemetry pipeline → POST /resolution/anomaly | ServiceAuthorizationFilter. System-detected anomaly intake. OI-SR-04: telemetry format must be validated before build. |
| HTTP event dispatch (internal) | CL_CONNECTION_DEACTIVATED | CLS → POST /resolution/connection-deactivated | ServiceAuthorizationFilter. Triggers UNRESOLVABLE for open complaints on that connection. |
| HTTP event dispatch (internal) | ALLOCATION_UPDATED | DAS → POST /resolution/allocation-updated | ServiceAuthorizationFilter. CSP reassignment — updates task routing if CSP changes mid-complaint. |
| HTTP event dispatch (internal) | CAEO_ACCESS_STATE_CHANGED | CAES → POST /resolution/access-state-changed | ServiceAuthorizationFilter. Classification context input. Not sole classifier. |
| Timer | resolution_sla_check | Internal @Scheduled | Fires per P91/P92. Checks complaints in ASSIGNED state beyond SLA window. Triggers T6. |
| Timer | escalation_timer | Internal @Scheduled | Fires per P93. Checks ESCALATED complaints beyond escalation intervention window. Triggers T7. |
| Timer | first_response_check | Internal @Scheduled | Fires per P_SR_RESPONSE_WINDOW. Checks ASSIGNED complaints with first_response_at IS NULL. Triggers T5. |
| Timer | escalation_handoff_check | Internal @Scheduled | Fires per P_SR_ESCALATION_WINDOW. Checks non-responsive escalated complaints. Triggers auto-handoff or platform takeover. |
| Timer | verification_telemetry_check | Internal @Scheduled | Fires per P98. Checks PENDING_VERIFICATION complaints for telemetry confirmation within window. |
| Timer | verification_customer_timeout | Internal @Scheduled | Fires per P97. Checks PENDING_VERIFICATION complaints with no customer response. Triggers TIMEOUT_AUTO_RESOLVED. |
| Timer | health_window_check | Internal @Scheduled | Fires every 60 minutes (implementation-defined interval — not OS-governed, no P-number). Closes the current health evaluation window, evaluates pipeline health, emits SRS_HEALTHY_WINDOW_CONFIRMED. |
| HTTP read (external) | CSP_TASKS_READ | CSP App via API Gateway -> GET /resolution/csp/{csp_id}/tasks | JWT/OAuth. Read-only. Pending/recent complaint tasks for CSP dashboard. Paginated. No state mutation. |
| HTTP read (external) | COMPLAINT_STATUS_READ | CSP App / Customer App / Ops -> GET /resolution/complaint/{complaint_id}/status | JWT/OAuth. Read-only. Single complaint detail. Caller-scoped field suppression. No state mutation. |
| HTTP read (external) | CONNECTION_COMPLAINTS_READ | Customer App / Ops -> GET /resolution/connection/{connection_id}/complaints | JWT/OAuth. Read-only. Complaint history for a connection. Paginated. No state mutation. |
| HTTP read (external) | SLA_SUMMARY_READ | Ops -> GET /resolution/csp/{csp_id}/sla-summary | JWT/OAuth. Read-only. SLA performance summary for a CSP. Ops only. No state mutation. |
| Spring Modulith retry | Re-dispatches incomplete events | Automatic | Modulith re-delivers on restart. Idempotency via processed_events prevents duplicate state changes. |

**Timer / Scheduler Detail:**

| Timer name | Trigger condition | Interval / schedule | Event emitted on fire | Idempotency key | Guard (skip if) |
|---|---|---|---|---|---|
| resolution_sla_check | Complaint in ASSIGNED state with complaint_resolution_clock >= P91 (SERVICE_ISSUE/SYSTEM_ANOMALY) or P92 (INSTALLATION_DEFECT) | Every 5 minutes, scan eligible complaints | COMPLAINT_ESCALATED (Tier 1) | complaint_id + RESOLUTION_SLA_BREACH + sla_window_id | Skip if complaint not in ASSIGNED state (LOG_TIMER_STALE_SKIP) |
| escalation_timer | Complaint in ESCALATED state with escalation_intervention_timer >= P93 | Every 5 minutes, scan eligible complaints | COMPLAINT_ESCALATED (next tier) or PLATFORM_TAKEOVER_INITIATED | complaint_id + ESCALATION_TIER_ADVANCE + tier | Skip if complaint not in ESCALATED state (LOG_TIMER_STALE_SKIP) |
| first_response_check | Complaint in ASSIGNED state with first_response_at IS NULL and time since assigned_at >= P_SR_RESPONSE_WINDOW | Every 2 minutes, scan eligible complaints | FIRST_RESPONSE_MISSED | complaint_id + FIRST_RESPONSE_CHECK + response_window_id | Skip if first_response_at IS NOT NULL or complaint not in ASSIGNED state (LOG_TIMER_STALE_SKIP) |
| escalation_handoff_check | Complaint in ESCALATED (Tier 0) state beyond P_SR_RESPONSE_WINDOW + P_SR_ESCALATION_WINDOW with no action | Every 2 minutes | TASK_AUTO_REASSIGNED or PLATFORM_TAKEOVER_INITIATED | complaint_id + HANDOFF_CHECK + handoff_window_id | Skip if complaint not in ESCALATED state or handoff_count >= P_SR_MAX_HANDOFF_COUNT already processed |
| verification_telemetry_check | Complaint in PENDING_VERIFICATION with verification_started_at set and Step 1 not yet resolved within P98 | Every 1 minute, scan eligible complaints | None — triggers Step 2 (customer prompt) if inconclusive | complaint_id + TELEMETRY_CHECK + verification_window_id | Skip if complaint not in PENDING_VERIFICATION or telemetry already confirmed |
| verification_customer_timeout | Complaint in PENDING_VERIFICATION in Step 2 (customer prompt sent) with no response within P97 | Every 5 minutes | Internal: triggers TIMEOUT_AUTO_RESOLVED path | complaint_id + CUSTOMER_TIMEOUT + verification_window_id | Skip if complaint not in PENDING_VERIFICATION or customer already responded |
| health_window_check | End of each pipeline health evaluation window | Every 60 minutes (implementation-defined — no OS P-number governs this timer) | SRS_HEALTHY_WINDOW_CONFIRMED (emitted for every window closure with healthy=true or healthy=false) | window_start + window_end | Skip if window already emitted for this window_start/window_end pair (LOG_TIMER_STALE_SKIP) |
| Spring Modulith retry | Re-dispatches incomplete event_publication rows | Modulith automatic on restart | Not a new event — re-delivers existing | N/A | Idempotency via processed_events |

---

## §3 — State Model

### 3.1 — States

> **Extracted verbatim from SR OS v1.2 §4.1. State meanings are quoted — not paraphrased.**

| State name (exact) | Meaning — quoted from SR OS v1.2 §4.1 | Terminal? |
|---|---|---|
| INTAKE | Complaint received from channel. Not yet classified. Complaint resolution clock starts here. | No |
| CLASSIFIED | Primary class and secondary subtype assigned. Awaiting translation to execution path. | No |
| ASSIGNED | Execution path determined. Task created, executor assigned **and acknowledged**. Resolution work underway. First-response SLA: a complaint in ASSIGNED state must receive a first response (accept/acknowledge/start work/contact customer) within P_SR_RESPONSE_WINDOW. First response is a liveness proof, not resolution. Separate from resolution SLA (P91/P92). | No |
| ESCALATED | Escalation intervention triggered — either timer threshold crossed or explicit escalation condition. | No |
| PENDING_VERIFICATION | Executor confirmed resolution. Awaiting system telemetry confirmation (Step 1: P98 window) or customer verification (Step 2: P97 window — only if Step 1 inconclusive). | No |
| RESOLVED | Resolution confirmed — by system telemetry, customer confirmation, or timeout auto-resolution. COMPLAINT_RESOLUTION_SIGNAL emission pending. | No |
| CLOSED | COMPLAINT_RESOLUTION_SIGNAL emitted to Quality OS. Terminal state. | Yes |
| UNRESOLVABLE | Complaint cannot be resolved. COMPLAINT_RESOLUTION_SIGNAL emitted with resolution_outcome = UNRESOLVABLE + unresolvable_reason. | Yes |
| REDIRECTED | Complaint entered channel but classified as REQUEST. Redirected to Request Handling flow (RH-SPEC-01). No COMPLAINT_RESOLUTION_SIGNAL emitted. Complaint record retained in analytics. | Yes |
| RECLASSIFIED_TO_PLATFORM | Intermediate transfer state. CSP diagnoses router fault (Wiom-owned hardware), system confirms via device diagnostics, replacement confirmation, or system-verifiable signal. Immediately creates platform ownership and closes CSP ownership. Not a holding state — complaint continues under platform executor. Transitions immediately to ASSIGNED with executor_type = PLATFORM. | No |

**State count: 10. Dual clock model:**
- **Complaint resolution clock** — starts at INTAKE. Immutable start. Runs continuously to CLOSED or UNRESOLVABLE. Never resets. Quality OS measurement clock.
- **Escalation intervention timer** — starts fresh per escalation tier. Resets on tier change. Used for operational control only. Governed by P93.

**Dual-timer implementation rule (INV-SR-16 enforcement — OI-SR-09 resolved, Satyam approved March 23, 2026):**

Every complaint record maintains two distinct timer objects:

1. `complaint_resolution_clock` — starts at INTAKE (resolution_clock_start = NOW()). Never resets. Never pauses. Stops only at CLOSED or UNRESOLVABLE terminal state. Measures total complaint lifetime for SLA. Implemented as an immutable timestamp field — not a running timer object. complaint_resolution_minutes is computed at terminal state as: NOW() - resolution_clock_start.

2. `escalation_intervention_timer` — starts when an escalation tier begins (ASSIGNED → ESCALATED via T5, or tier transition within ESCALATED). Resets on tier transition. Stops when complaint leaves ESCALATED state. Measures response time within each escalation tier. Implemented as a separate @Scheduled bean with its own start timestamp per escalation record.

These timers are independent. No escalation action may pause, reset, or alter the complaint resolution clock. No resolution-SLA evaluation may reuse the escalation timer. Implementation must use two distinct @Scheduled beans or timer objects — not a single shared timer with mode flags.

### 3.2 — Allowed Transitions

| # | From | To | Trigger | Guard condition | Guard failure behavior |
|---|---|---|---|---|---|
| T1 | INTAKE | CLASSIFIED | Classification engine runs | primary_class maps to {SERVICE_ISSUE, INSTALLATION_DEFECT, SYSTEM_ANOMALY, REQUEST} — deterministic rules table only | Complaint stays in INTAKE. LOG_CLASSIFICATION_TIMEOUT if P89 exceeded. Ops alert. |
| T2 | INTAKE | UNRESOLVABLE | CL_CONNECTION_DEACTIVATED received | Complaint in INTAKE state; connection_id matches | COMPLAINT_RESOLUTION_SIGNAL emitted with unresolvable_reason = CONNECTION_INACTIVE |
| T3 | CLASSIFIED | ASSIGNED | Translation engine runs | primary_class in {SERVICE_ISSUE, INSTALLATION_DEFECT, SYSTEM_ANOMALY}; allowed response family exists; eligible executor available | If no executor: complaint in CLASSIFIED > P90 → routing failure path (§8). LOG_TASK_ROUTING_FAILURE. |
| T4 | CLASSIFIED | REDIRECTED | primary_class = REQUEST | Complaint in CLASSIFIED state | Record closed with outcome = REDIRECTED. Redirect payload sent to RH-SPEC-01. No signal. No task. |
| T5 | ASSIGNED | ESCALATED (Tier 0) | first_response_check timer fires | first_response_at IS NULL at evaluation time; P_SR_RESPONSE_WINDOW elapsed since assigned_at; guardResolutionPrecedence() — not already resolved within P_SR_TIE_WINDOW | FIRST_RESPONSE_MISSED emitted. escalation_count += 1. escalation_tier = 0. LOG_FIRST_RESPONSE_MISSED. |
| T6 | ASSIGNED | ESCALATED (Tier 1) | resolution_sla_check timer fires | complaint_resolution_clock_elapsed >= P91 (SERVICE_ISSUE/SYSTEM_ANOMALY) or P92 (INSTALLATION_DEFECT); current_state = ASSIGNED; guardResolutionPrecedence() — not already resolved within P_SR_TIE_WINDOW | COMPLAINT_ESCALATED emitted with reason = SLA_BREACH. escalation_tier = 1. Escalation intervention timer starts at P93. |
| T7 | ESCALATED | ESCALATED (next tier) | escalation_timer fires | escalation_intervention_timer_elapsed >= P93; escalation_tier < P95; current_state = ESCALATED | If Tier 1 → Tier 2: platform executor takes ownership. CSP task closed as CLOSED_BY_ESCALATION. New platform task created. escalation_tier = 2. Escalation intervention timer resets. |
| T7a | ESCALATED | ESCALATED (auto-handoff) | escalation_handoff_check timer fires | P_SR_RESPONSE_WINDOW + P_SR_ESCALATION_WINDOW elapsed without action after escalation; handoff_count < P_SR_MAX_HANDOFF_COUNT; alternate CSP available | TASK_AUTO_REASSIGNED emitted. New CSP gets fresh P_SR_RESPONSE_WINDOW. Original CSP keeps the miss. |
| T7b | ESCALATED | ESCALATED (platform takeover) | escalation_handoff_check timer fires | handoff_count >= P_SR_MAX_HANDOFF_COUNT OR no alternate CSP available | PLATFORM_TAKEOVER_INITIATED emitted. Platform executor takes ownership. |
| T8 | ASSIGNED | PENDING_VERIFICATION | RESTORATION_CONFIRMED received from executor | current_state = ASSIGNED; task_id matches active task | verification_started_at recorded. Sequential verification begins: telemetry check (Step 1, P98 window). |
| T8b | ESCALATED | PENDING_VERIFICATION | RESTORATION_CONFIRMED received from executor | current_state = ESCALATED; task_id matches active task | verification_started_at recorded. Sequential verification begins: telemetry check (Step 1, P98 window). |
| T9a | PENDING_VERIFICATION | RESOLVED | verification_telemetry_check: telemetry confirms active data flow | ACTIVE_DATA_FLOW(connection_id) confirmed within P98 window | COMPLAINT_RESOLVED emitted. resolution_outcome = RESOLVED. verification_method = SYSTEM_VERIFIED. Customer prompt NOT sent. |
| T9b | PENDING_VERIFICATION | RESOLVED | Customer confirms via POST /resolution/complaints/{id}/verify | Customer confirmation received within P97 window; current_state = PENDING_VERIFICATION | COMPLAINT_RESOLVED emitted. verification_method = CUSTOMER_CONFIRMED. |
| T9c | PENDING_VERIFICATION | RESOLVED | verification_customer_timeout fires | No customer response within P97; telemetry was inconclusive in Step 1; current_state = PENDING_VERIFICATION | COMPLAINT_RESOLVED emitted. verification_method = TIMEOUT_AUTO_RESOLVED. customer_verification_outcome = CUSTOMER_UNVERIFIED. |
| T10 | PENDING_VERIFICATION | ESCALATED | Customer denies via POST /resolution/complaints/{id}/verify | Customer denial received within P97; current_state = PENDING_VERIFICATION | Re-enters ESCALATED. escalation_tier incremented. Complaint resolution clock continues. Escalation intervention timer starts. |
| T11 | RESOLVED | CLOSED | COMPLAINT_RESOLUTION_SIGNAL successfully delivered to QS | signal_emitted = true; current_state = RESOLVED | COMPLAINT_RESOLUTION_SIGNAL emitted. closed_at recorded. Terminal state. |
| T12 | ASSIGNED | RECLASSIFIED_TO_PLATFORM | System-verifiable router fault evidence received | current_state = ASSIGNED; within P_SR_RECLASS_WINDOW from assigned_at; evidence = system-verifiable (device diagnostics / replacement confirmation / system signal — NOT CSP self-declaration alone) | COMPLAINT_RECLASSIFIED_TO_PLATFORM emitted. CSP task marked SUPERSEDED. New platform task created under same complaint_id. lineage_id preserved. complaint transitions immediately to ASSIGNED with executor_type = PLATFORM. |
| T12b | ESCALATED | RECLASSIFIED_TO_PLATFORM | System-verifiable router fault evidence received | current_state = ESCALATED; within P_SR_RECLASS_WINDOW from original assigned_at; evidence system-verifiable | Same as T12. |
| T13 | ASSIGNED | UNRESOLVABLE | Explicit unresolvable condition | unresolvable_reason condition met (CUSTOMER_UNREACHABLE / CONNECTION_INACTIVE / INFRASTRUCTURE_UNAVAILABLE) | COMPLAINT_RESOLUTION_SIGNAL emitted with resolution_outcome = UNRESOLVABLE + unresolvable_reason. |
| T13b | ESCALATED | UNRESOLVABLE | escalation_count >= P95 OR explicit condition | escalation_count >= P95 OR explicit unresolvable condition | COMPLAINT_RESOLUTION_SIGNAL emitted. unresolvable_reason = MAX_ESCALATION_REACHED or explicit reason. |
| T14 | PENDING_VERIFICATION | UNRESOLVABLE | CL_CONNECTION_DEACTIVATED received | current_state = PENDING_VERIFICATION; connection_id matches | Sequential verification abandoned. COMPLAINT_RESOLUTION_SIGNAL emitted with unresolvable_reason = CONNECTION_INACTIVE. |
| T15 | *(not a separate transition)* | — | — | **RECLASSIFIED_TO_PLATFORM is never persisted to complaint_state.** T12/T12b execute as a single atomic write: complaint moves ASSIGNED → ASSIGNED(PLATFORM) in one transaction. COMPLAINT_RECLASSIFIED_TO_PLATFORM is emitted within that same transaction. No intermediate state is written to the DB. No inbound event handler needs to handle a complaint in RECLASSIFIED_TO_PLATFORM state. | — |

**Resolution vs escalation precedence (INV-SR-19):** When RESTORATION_CONFIRMED and escalation timer fire within P_SR_TIE_WINDOW for the same complaint_id, resolution is processed first. @Transactional row-level lock on complaint record ensures sequential processing. If escalation fires first and complaint is already in PENDING_VERIFICATION or RESOLVED: LOG_TIMER_STALE_SKIP — no re-escalation.

**Reopening rule:** When COMPLAINT_SUBMITTED arrives for same connection_id + same primary_class + (same secondary_subtype OR same CAEO access context) within P_SR_REOPEN_WINDOW from resolution_timestamp: attach to original lineage. is_reopen = true. reopen_count++. Resolution clock resumes from original INTAKE timestamp — no new SLA baseline. Outside window: new complaint, independent SLA clock.

### 3.3 — State Store Schema

```sql
CREATE TABLE complaints (
    complaint_id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    connection_id             UUID NOT NULL,
    customer_id               UUID NOT NULL,
    csp_id                    UUID,
    zone_id                   UUID NOT NULL,
    complaint_state           VARCHAR(40) NOT NULL DEFAULT 'INTAKE',
    primary_class             VARCHAR(40),
    secondary_subtype         VARCHAR(60),
    intake_channel            VARCHAR(20) NOT NULL,
    executor_type             VARCHAR(10),
    executor_id               UUID,
    resolution_clock_start    TIMESTAMP WITH TIME ZONE NOT NULL,
    escalation_tier           INTEGER NOT NULL DEFAULT 0,
    escalation_count          INTEGER NOT NULL DEFAULT 0,
    handoff_count             INTEGER NOT NULL DEFAULT 0,
    first_response_at         TIMESTAMP WITH TIME ZONE,
    verification_method       VARCHAR(30),
    verification_started_at   TIMESTAMP WITH TIME ZONE,
    resolution_outcome        VARCHAR(20),
    unresolvable_reason       VARCHAR(40),
    customer_verification_outcome VARCHAR(20),
    caeo_access_state         VARCHAR(30),
    lineage_id                UUID,
    is_reopen                 BOOLEAN NOT NULL DEFAULT FALSE,
    reopen_count              INTEGER NOT NULL DEFAULT 0,
    submission_count          INTEGER NOT NULL DEFAULT 1,
    signal_emitted            BOOLEAN NOT NULL DEFAULT FALSE,
    classified_at             TIMESTAMP WITH TIME ZONE,
    assigned_at               TIMESTAMP WITH TIME ZONE,
    resolved_at               TIMESTAMP WITH TIME ZONE,
    closed_at                 TIMESTAMP WITH TIME ZONE,
    previous_state            VARCHAR(40),
    created_at                TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at                TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE tasks (
    task_id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    complaint_id              UUID NOT NULL REFERENCES complaints(complaint_id),
    task_type                 VARCHAR(40) NOT NULL,
    executor_type             VARCHAR(10) NOT NULL,
    executor_id               UUID NOT NULL,
    task_status               VARCHAR(30) NOT NULL DEFAULT 'CREATED',
    first_response_at         TIMESTAMP WITH TIME ZONE,
    resolution_submitted_at   TIMESTAMP WITH TIME ZONE,
    closed_reason             VARCHAR(40),
    created_at                TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at                TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE escalations (
    escalation_id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    complaint_id              UUID NOT NULL REFERENCES complaints(complaint_id),
    escalation_tier           INTEGER NOT NULL,
    escalation_reason         VARCHAR(40) NOT NULL,
    escalated_at              TIMESTAMP WITH TIME ZONE NOT NULL,
    intervention_timer_start  TIMESTAMP WITH TIME ZONE NOT NULL,
    resolved_at               TIMESTAMP WITH TIME ZONE,
    created_at                TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE processed_events (
    event_id                  VARCHAR(100) NOT NULL,
    idempotency_key           VARCHAR(200) NOT NULL,
    handler_name              VARCHAR(100) NOT NULL,
    processed_at              TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (event_id, idempotency_key)
);

-- Indexes
CREATE INDEX idx_complaints_connection   ON complaints(connection_id);
CREATE INDEX idx_complaints_csp          ON complaints(csp_id);
CREATE INDEX idx_complaints_state        ON complaints(complaint_state);
CREATE INDEX idx_complaints_zone         ON complaints(zone_id);
CREATE INDEX idx_complaints_lineage      ON complaints(lineage_id) WHERE lineage_id IS NOT NULL;
CREATE INDEX idx_complaints_dedup        ON complaints(connection_id, primary_class, secondary_subtype, complaint_state);
CREATE INDEX idx_tasks_complaint         ON tasks(complaint_id);
CREATE INDEX idx_tasks_executor          ON tasks(executor_id);
CREATE INDEX idx_escalations_complaint   ON escalations(complaint_id);
```

**Row-level audit trigger:** Yes — complaints and tasks tables are state machine root entities. Audit triggers required per Backend Architecture v2.0 §4.2.

### 3.4 — Parameter Bindings

> **Extracted verbatim from SR OS v1.2 §5. OS parameter IDs used exactly — no local numeric aliases.**

| P-number (OS exact) | Config name | Type | Default | Owner OS | Used in | Description |
|---|---|---|---|---|---|---|
| P89 | `SR_CLASSIFICATION_TIMEOUT` | Integer (seconds) | 300 | SR OS | §3.2 T1 guard, §8 failure | Max time for classification engine after intake. Complaint stays in INTAKE if exceeded. |
| P90 | `SR_TASK_CREATION_TIMEOUT` | Integer (seconds) | 600 | SR OS | §3.2 T3 guard, §8 failure | Max time between CLASSIFIED and ASSIGNED. Routing failure if exceeded. |
| P91 | `SR_RESOLUTION_SLA_STANDARD` | Integer (minutes) | 240 | SR OS | §3.2 T6 guard, resolution_sla_check timer | Resolution SLA for SERVICE_ISSUE and SYSTEM_ANOMALY from ASSIGNED. |
| P92 | `SR_RESOLUTION_SLA_INSTALLATION` | Integer (minutes) | 1440 | SR OS | §3.2 T6 guard, resolution_sla_check timer | Resolution SLA for INSTALLATION_DEFECT from ASSIGNED. |
| P93 | `SR_ESCALATION_INTERVENTION_WINDOW` | Integer (minutes) | 120 | SR OS | §3.2 T7 guard, escalation_timer | Time per escalation tier before next tier triggers. Resets per tier. |
| P94 | `SR_INTAKE_DEDUP_WINDOW` | Integer (minutes) | 15 | SR OS | §3.2 guardDedup(), §7 | Duplicate collapse window. Dedup key: (connection_id, primary_class, secondary_subtype). |
| P95 | `SR_MAX_ESCALATION_COUNT` | Integer | 2 | SR OS | §3.2 T13b guard | Max escalation tiers before UNRESOLVABLE with MAX_ESCALATION_REACHED. |
| P96 | `SR_CUSTOMER_COMM_DELAY` | Integer (minutes) | 30 | SR OS | §7.8 customer communication | Min delay between system-triggered customer status communications. |
| P97 | `SR_CUSTOMER_VERIFICATION_TIMEOUT` | Integer (minutes) | 120 | SR OS | §3.2 T9c guard, verification_customer_timeout timer | Customer verification window (Step 2). Timeout → TIMEOUT_AUTO_RESOLVED. |
| P98 | `SR_TELEMETRY_CONFIRMATION_WINDOW` | Integer (minutes) | 15 | SR OS | §3.2 T9a guard, verification_telemetry_check timer | Telemetry check window (Step 1). Inconclusive within window → Step 2. |
| P99 | `SR_MAX_CONTACT_ATTEMPTS` | Integer | 3 | SR OS | §3.2 T13 guard | Max customer contact attempts before UNRESOLVABLE with CUSTOMER_UNREACHABLE. |
| P100 | `SR_MAX_ROUTING_RETRY` | Integer | 3 | SR OS | §3.2 T3 failure path, §8 | Max routing retry attempts before escalating routing failure to ESCALATED. |
| P_SR_TIE_WINDOW | `SR_TIE_WINDOW_MS` | Integer (ms) | 1000 | SR OS | §3.2 guardResolutionPrecedence(), INV-SR-19 | Max timestamp difference treated as simultaneous for resolution vs escalation. |
| P_SR_RECLASS_WINDOW | `SR_RECLASS_WINDOW_HOURS` | Integer (hours) | 24 | SR OS | §3.2 T12 guard, INV-SR-20 | Max time from ASSIGNED for reclassification from CSP to platform. After expiry: attribution final. |
| P_SR_REOPEN_WINDOW | `SR_REOPEN_WINDOW_HOURS` | Integer (hours) | 24 | SR OS | §3.2 guardReopenWindow(), INV-SR-21 | Time from resolution within which repeat report = reopen, not new complaint. |
| P_SR_RESPONSE_WINDOW | `SR_RESPONSE_WINDOW_MINUTES` | Integer (minutes) | 25 | SR OS | §3.2 T5 guard, first_response_check timer, INV-SR-22 | Time from ASSIGNED for CSP to perform any logged action (liveness, not resolution). |
| P_SR_ESCALATION_WINDOW | `SR_ESCALATION_HANDOFF_WINDOW_MINUTES` | Integer (minutes) | 25 | SR OS | §3.2 T7a guard, escalation_handoff_check timer | Time after FIRST_RESPONSE_MISSED before auto-reassignment or platform takeover. |
| P_SR_MAX_HANDOFF_COUNT | `SR_MAX_HANDOFF_COUNT` | Integer | 2 | SR OS | §3.2 T7b guard, INV-SR-22 | Max auto-reassignment attempts before platform takeover is mandatory. |

**External reads:** None. SRS does not consume parameters owned by other OSes via config lookup. All contextual state (CAEO access state, connection state) arrives via inbound events.

---

## §4 — Event Emission Rules

> **AGENT RULE:** Publish exactly these domain events with exactly these fields via Spring ApplicationEventPublisher inside a @Transactional method. No additional events. No additional fields.

---

### Event: COMPLAINT_RECEIVED

| Field | Value |
|---|---|
| Classification | **CANONICAL** |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | SRS — confirmed against ESR Event Authority Registry |
| Java record name | `ComplaintReceived` |
| Trigger condition | INTAKE state entered |
| Idempotency key | complaint_id + COMPLAINT_RECEIVED |
| Emit timing | TRANSACTIONAL |
| Routing targets (assertion) | projection-svc only. Per RR v1.10. |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by SRS at publication time |
| aggregateType | String | Yes | "Complaint" |
| complaint_id | UUID | Yes | Generated complaint identifier |
| connection_id | UUID | Yes | Must exist in CLS state store |
| zone_id | UUID | Yes | Must be non-null |
| channel | Enum: CUSTOMER_APP / CALL_CENTER / TELEMETRY / SOCIAL / FIELD | Yes | Must match intake channel |
| received_at | ISO-8601 UTC | Yes | INTAKE timestamp |
| customer_id | UUID | Yes | Must be non-null |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: COMPLAINT_CLASSIFIED

| Field | Value |
|---|---|
| Classification | **CANONICAL** |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | SRS |
| Java record name | `ComplaintClassified` |
| Trigger condition | CLASSIFIED state entered |
| Idempotency key | complaint_id + COMPLAINT_CLASSIFIED |
| Emit timing | TRANSACTIONAL |
| Routing targets (assertion) | projection-svc |

**Note:** Enforcement OS is NOT a consumer of this event. Enforcement acts only on patterns via Quality OS — not on individual classification events (INV-SR-18).

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by SRS |
| aggregateType | String | Yes | "Complaint" |
| complaint_id | UUID | Yes | Must exist in complaints table |
| connection_id | UUID | Yes | Must be non-null |
| primary_class | Enum: SERVICE_ISSUE / INSTALLATION_DEFECT / SYSTEM_ANOMALY | Yes | Must map from classification engine. **REQUEST is NOT a valid primary_class value — it is an intake routing label only. If classification engine determines REQUEST, the complaint transitions to REDIRECTED before COMPLAINT_CLASSIFIED is emitted. COMPLAINT_CLASSIFIED is never emitted for REQUEST-classified complaints.** |
| secondary_subtype | String | Yes | From governed registry |
| caeo_access_state | Enum: ENABLED / BLOCKED / BLOCKED_BY_SUPPLY | No | CAEO state at classification time — context only |
| classified_at | ISO-8601 UTC | Yes | Classification timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: COMPLAINT_TASK_CREATED

| Field | Value |
|---|---|
| Classification | **CANONICAL** |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | SRS |
| Java record name | `ComplaintTaskCreated` |
| Trigger condition | ASSIGNED state entered |
| Idempotency key | complaint_id + COMPLAINT_TASK_CREATED |
| Emit timing | TRANSACTIONAL |
| Routing targets (assertion) | projection-svc only. rms-svc eliminated per Scaffold v2.7 SB-05. Per RR v1.10 row 76. |

**Note (AMD-SR-03):** v1 consumer is projection layer only. RMS removed per Scaffold v2.7 SB-05. CL OS and D&A OS are not v1 consumers. Semantic split into RESTORATION_TASK_CREATED + COMPLAINT_TASK_ASSIGNED deferred to v2 per Satyam decision March 23, 2026.

**Note (OI-SR-03 v1 fallback):** In v1, task delivery to CSP executors is via ops notification channel (SMS/WhatsApp push with task details: complaint_id, connection_id, task_type, customer_problem_summary). CSP confirms receipt and resolution through existing complaint response channel. RESTORATION_CONFIRMED is triggered by ops verification, not structured CSP App confirmation. v2 will replace this with structured in-app task interface and acknowledgement endpoint.

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by SRS |
| aggregateType | String | Yes | "Complaint" |
| complaint_id | UUID | Yes | Must exist |
| connection_id | UUID | Yes | Must be non-null |
| task_id | UUID | Yes | Generated task identifier |
| task_type | Enum: RESTORE / DIAGNOSTIC_CHECK / INSTALLATION_REVIEW | Yes | From translation engine |
| executor_type | Enum: CSP / PLATFORM | Yes | From translation engine |
| executor_id | UUID | Yes | Assigned executor identifier |
| created_at | ISO-8601 UTC | Yes | Task creation timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: COMPLAINT_ESCALATED

| Field | Value |
|---|---|
| Classification | **CANONICAL** |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | SRS |
| Java record name | `ComplaintEscalated` |
| Trigger condition | ESCALATED state entered or tier advanced |
| Idempotency key | complaint_id + COMPLAINT_ESCALATED + escalation_tier |
| Emit timing | TRANSACTIONAL |
| Routing targets (assertion) | projection-svc only. Per RR v1.10. |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by SRS |
| aggregateType | String | Yes | "Complaint" |
| complaint_id | UUID | Yes | Must exist |
| connection_id | UUID | Yes | Must be non-null |
| task_id | UUID | Yes | Active task identifier |
| escalation_tier | Integer | Yes | Current tier (0, 1, 2) |
| escalated_at | ISO-8601 UTC | Yes | Escalation timestamp |
| escalation_reason | Enum: SLA_BREACH / ROUTING_FAILURE / CUSTOMER_DENIAL | Yes | Escalation trigger type — exact ESR v2.19 enum |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: COMPLAINT_RESOLVED

| Field | Value |
|---|---|
| Classification | **CANONICAL** |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | SRS |
| Java record name | `ComplaintResolved` |
| Trigger condition | RESOLVED state entered |
| Idempotency key | complaint_id + COMPLAINT_RESOLVED |
| Emit timing | TRANSACTIONAL |
| Routing targets (assertion) | projection-svc |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by SRS |
| aggregateType | String | Yes | "Complaint" |
| complaint_id | UUID | Yes | Must exist |
| connection_id | UUID | Yes | Must be non-null |
| task_id | UUID | Yes | Active task identifier |
| resolved_at | ISO-8601 UTC | Yes | Resolution timestamp |
| verification_method | Enum: SYSTEM_VERIFIED / CUSTOMER_CONFIRMED / TIMEOUT_AUTO_RESOLVED | Yes | How resolution was confirmed |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: COMPLAINT_RESOLUTION_SIGNAL

| Field | Value |
|---|---|
| Classification | **CANONICAL** |
| Replay safety | **SIDE-EFFECT-SENSITIVE** — triggers Quality OS SLA computation. Guard with complaint_id idempotency key in Quality OS. |
| Authorised emitter | SRS — sole authoritative emitter |
| Java record name | `ComplaintResolutionSignal` |
| Trigger condition | RESOLVED → CLOSED or any → UNRESOLVABLE |
| Idempotency key | complaint_id + COMPLAINT_RESOLUTION_SIGNAL |
| Emit timing | TRANSACTIONAL |
| Routing targets (assertion) | quality-svc (required) |

**Schema locked — SR OS v1.2 §7.3. No field may be added or removed without OS amendment.**

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by SRS |
| aggregateType | String | Yes | "Complaint" |
| complaint_id | UUID | Yes | Canonical complaint identifier |
| connection_id | UUID | Yes | Connection the complaint pertains to |
| zone_id | UUID | Yes | Zone of connection — required for SYSTEM_ANOMALY override audit |
| csp_id | UUID | Conditional | CSP at time of resolution. Null if platform-resolved (executor_type = PLATFORM). |
| primary_class | Enum: SERVICE_ISSUE / INSTALLATION_DEFECT / SYSTEM_ANOMALY | Yes | Must not be REQUEST |
| secondary_subtype | String | Yes | From governed registry |
| resolution_outcome | Enum: RESOLVED / UNRESOLVABLE | Yes | |
| unresolvable_reason | Enum: CUSTOMER_UNREACHABLE / CONNECTION_INACTIVE / INFRASTRUCTURE_UNAVAILABLE / MAX_ESCALATION_REACHED | Conditional | Present only when resolution_outcome = UNRESOLVABLE. Null if RESOLVED. |
| verification_method | Enum: SYSTEM_VERIFIED / CUSTOMER_CONFIRMED / TIMEOUT_AUTO_RESOLVED | Conditional | Present when RESOLVED. Null if UNRESOLVABLE. |
| customer_verification_outcome | Enum: CUSTOMER_CONFIRMED / CUSTOMER_DENIED / CUSTOMER_UNVERIFIED / NOT_REQUIRED | No | NOT_REQUIRED if SYSTEM_VERIFIED or UNRESOLVABLE. |
| complaint_resolution_minutes | Integer | Yes | INTAKE timestamp to RESOLVED timestamp. Continuous clock — never reset. |
| escalation_count | Integer | Yes | Number of escalation tiers triggered. |
| verification_latency_minutes | Integer | No | verification_started_at to verified_at. For Quality OS analytics. |
| intake_channel | Enum: CUSTOMER_APP / CALL_CENTER / TELEMETRY / SOCIAL / FIELD | Yes | |
| executor_type | Enum: CSP / PLATFORM | Yes | Authoritative flag for Quality OS CSP exclusion logic. Must never be null. |
| classified_at | ISO-8601 UTC | Yes | |
| resolved_at | ISO-8601 UTC | Conditional | Null if UNRESOLVABLE and never resolved. |
| closed_at | ISO-8601 UTC | Yes | |
| lineage_id | String | No | Root complaint_id if this is a reopened complaint. Null if original. |
| is_reopen | Boolean | Yes | True if complaint was reopened within P_SR_REOPEN_WINDOW. |
| reopen_count | Integer | Yes | Number of reopens in this lineage. 0 if original. |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: COMPLAINT_RECLASSIFIED_TO_PLATFORM

| Field | Value |
|---|---|
| Classification | **CANONICAL** |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | SRS |
| Java record name | `ComplaintReclassifiedToPlatform` |
| Trigger condition | T12 / T12b — router fault confirmed, complaint transferred to platform executor |
| Idempotency key | complaint_id + COMPLAINT_RECLASSIFIED_TO_PLATFORM |
| Emit timing | TRANSACTIONAL |
| Routing targets (assertion) | quality-svc (required), projection-svc |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by SRS |
| aggregateType | String | Yes | "Complaint" |
| complaint_id | UUID | Yes | Must exist |
| connection_id | UUID | Yes | Must be non-null |
| previous_executor_type | Enum: CSP | Yes | Always CSP on reclassification |
| new_executor_type | Enum: PLATFORM | Yes | Always PLATFORM on reclassification |
| previous_class | String | Yes | Classification before reclassification |
| reclassified_to | Enum: SYSTEM_ANOMALY | Yes | Always SYSTEM_ANOMALY on router fault. Wire name per ESR v2.19. OS authority: SR OS v1.2 §7.3. ESR v2.19 enum corrected by SD1 (Mukul, March 23, 2026). |
| reason | Enum: ROUTER_FAULT_CONFIRMED | Yes | |
| reclassified_at | ISO-8601 UTC | Yes | Reclassification timestamp |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: FIRST_RESPONSE_MISSED

| Field | Value |
|---|---|
| Classification | **CANONICAL** |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | SRS |
| Java record name | `FirstResponseMissed` |
| Trigger condition | T5 — P_SR_RESPONSE_WINDOW elapsed, first_response_at IS NULL |
| Idempotency key | complaint_id + FIRST_RESPONSE_MISSED |
| Emit timing | TRANSACTIONAL |
| Routing targets (assertion) | quality-svc (required — advisory pattern signal for Service Resolution domain). No projection-svc. Per AMD-SR-01 + RR v1.10 row 82. |

**Note (AMD-SR-01 — OS v1.2):** Enforcement OS is NOT a consumer of this event. Enforcement receives first-response signals via SRS → QS pattern detection → ES per INV-SR-18. Direct ES subscription is prohibited. A single FIRST_RESPONSE_MISSED is not an enforcement trigger — repeated misses build a non-response pattern evaluated by Quality OS.

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by SRS |
| aggregateType | String | Yes | "Complaint" |
| complaint_id | UUID | Yes | Must exist |
| connection_id | UUID | Yes | Must be non-null |
| csp_id | UUID | Yes | CSP who failed to respond |
| elapsed_time_minutes | Integer | Yes | Time elapsed since ASSIGNED without first response |
| actor | String | Yes | "scheduler" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: TASK_AUTO_REASSIGNED

| Field | Value |
|---|---|
| Classification | **CANONICAL** |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | SRS |
| Java record name | `TaskAutoReassigned` |
| Trigger condition | T7a — auto-handoff triggered, alternate CSP available |
| Idempotency key | complaint_id + TASK_AUTO_REASSIGNED + handoff_count |
| Emit timing | TRANSACTIONAL |
| Routing targets (assertion) | projection-svc only. Per RR v1.10. |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by SRS |
| aggregateType | String | Yes | "Complaint" |
| complaint_id | UUID | Yes | Must exist |
| connection_id | UUID | Yes | Must be non-null |
| task_id | UUID | Yes | Task being reassigned |
| original_executor_id | UUID | Yes | CSP who failed to respond |
| new_executor_id | UUID | Yes | Newly assigned executor |
| reassignment_reason | Enum: NON_RESPONSIVE / SLA_BREACH | Yes | Why reassignment triggered |
| handoff_count | Integer | Yes | Current handoff count for this complaint |
| reassigned_at | ISO-8601 UTC | Yes | Reassignment timestamp |
| actor | String | Yes | "scheduler" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: PLATFORM_TAKEOVER_INITIATED

| Field | Value |
|---|---|
| Classification | **CANONICAL** |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | SRS |
| Java record name | `PlatformTakeoverInitiated` |
| Trigger condition | T7b — handoff_count >= P_SR_MAX_HANDOFF_COUNT OR no alternate CSP |
| Idempotency key | complaint_id + PLATFORM_TAKEOVER_INITIATED |
| Emit timing | TRANSACTIONAL |
| Routing targets (assertion) | projection-svc only. Per RR v1.10. |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by SRS |
| aggregateType | String | Yes | "Complaint" |
| complaint_id | UUID | Yes | Must exist |
| connection_id | UUID | Yes | Must be non-null |
| original_csp_id | UUID | Yes | CSP who failed to resolve |
| handoff_count | Integer | Yes | Number of failed handoff attempts |
| takeover_reason | Enum: MAX_HANDOFF_EXCEEDED / ESCALATION_EXHAUSTED | Yes | Why platform took over |
| initiated_at | ISO-8601 UTC | Yes | Takeover timestamp |
| actor | String | Yes | "scheduler" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: SRS_HEALTHY_WINDOW_CONFIRMED

| Field | Value |
|---|---|
| Classification | **CANONICAL** |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | SRS — confirmed against ESR Event Authority Registry |
| Java record name | `SrsHealthyWindowConfirmed` |
| Trigger condition | health_window_check timer fires at the end of each evaluation window. The event is emitted for **every** window closure regardless of outcome — the `healthy` field carries the result. QS uses the Boolean to distinguish confirmed-healthy windows from unhealthy ones. |
| Idempotency key | window_start + window_end (not event_id — ensures exactly one emission per window even on retry) |
| Entity scope | system |
| Partition key | event_id (system-scope event — no connection_id applies. Per ESR v2.19 §3.16. Carve-out from INV-SR-08.) |
| Emit timing | TRANSACTIONAL |
| Routing targets (assertion) | quality-svc (required), POST /quality/srs-healthy-window-confirmed. Per RR v1.10 row 80. |

**Consumers:** QS (SR domain pipeline health gate). Per ESR v2.19 §3.16.

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by SRS at publication time |
| aggregateType | String | Yes | "System" |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | From MDC |
| occurredAt | Instant | Yes | Publication timestamp |
| window_start | ISO-8601 UTC | Yes | Start of the health evaluation window |
| window_end | ISO-8601 UTC | Yes | End of the health evaluation window |
| healthy | Boolean | Yes | Whether the SRS pipeline was healthy during the window |
| confirmation_method | String | Yes | Method used to confirm health status |

---

### Event: RESTORATION_TASK_CREATED *(v2 — do not build)*

> **NOT IN v1.** Deferred per Satyam decision March 23, 2026. CL OS has not defined inbound contract. Do not implement.

---

### Event: COMPLAINT_TASK_ASSIGNED *(v2 — do not build)*

> **NOT IN v1.** Deferred per Satyam decision March 23, 2026. D&A OS has not defined inbound contract. Do not implement.

---

## §5 — Event Consumption Rules

---

### Consumed event: COMPLAINT_SUBMITTED

| Field | Value |
|---|---|
| Published by | Customer App (external) |
| HTTP endpoint | POST /resolution/complaints |
| State derivation | **TRUTH-DERIVED** — creates new complaint record regardless of prior state for connection |
| Authorization | JWT/OAuth via API Gateway. ServiceAuthorizationFilter verifies caller. Unauthorized → 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | connection_id must be resolvable. customer_id must be non-null. intake_channel must be CUSTOMER_APP. primary complaint fields present. |
| Action on receipt | **Pre-classification ordering rule:** At intake, a transient pre-classification is computed in-memory for dedup/reopen key matching only. This transient result is used solely for guardDedup() and guardReopenWindow() checks. The canonical primary_class is not persisted until T1 commits. If transient pre-classification differs from T1 canonical result (edge case — e.g., classification engine rule change between intake and T1 commit), the persisted canonical result governs all downstream behavior. The transient pre-classification is not stored, not emitted, and not visible outside the intake handler. Run guardDedup(). If duplicate within P94: return 200, link to existing. Else: create INTAKE record, set resolution_clock_start = NOW(), emit COMPLAINT_RECEIVED, run classification engine. For reopen check: if a closed complaint exists within P_SR_REOPEN_WINDOW for same connection_id AND same primary_class AND (same secondary_subtype OR same CAEO access context at time of complaint) — all three conditions must match — attach to original lineage: is_reopen = true, reopen_count++, resolution clock resumes from original intake timestamp. If primary_class differs: new complaint regardless of window. |
| Guard condition | guardDedup() — (connection_id, primary_class, secondary_subtype) within P94 window |
| Guard failure behavior | Return 200 (idempotent). Link to existing complaint. LOG_DUPLICATE_COLLAPSED. |
| Idempotency check | processed_events check on event_id + connection_id before state write. Duplicate → 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith retries. Idempotency prevents duplicate complaints. |

---

### Consumed event: COMPLAINT_LOGGED_BY_OPS

| Field | Value |
|---|---|
| Published by | Admin interface (ops) |
| HTTP endpoint | POST /resolution/complaints/ops |
| State derivation | **TRUTH-DERIVED** — same pipeline as COMPLAINT_SUBMITTED |
| Authorization | JWT/OAuth. Ops role required. ServiceAuthorizationFilter verifies. Unauthorized → 403. |
| Semantic validation | connection_id resolvable. intake_channel must be CALL_CENTER, SOCIAL, or FIELD. Primary fields present. Ops may log — ops does not classify (INV-SR-02). |
| Action on receipt | Same pipeline as COMPLAINT_SUBMITTED. Classification engine runs identically. Ops cannot manually assign primary_class. |
| Guard condition | guardDedup() + guardDeterministicClassification() |
| Guard failure behavior | Duplicate: 200 + link. Manual class attempt: 403 + LOG_CLASSIFICATION_OVERRIDE_REJECTED. |
| Idempotency check | processed_events on event_id + connection_id. |
| Retry behavior | Spring Modulith retries. Idempotent. |

---

### Consumed event: TELEMETRY_ANOMALY_DETECTED

| Field | Value |
|---|---|
| Published by | System telemetry pipeline |
| HTTP endpoint | POST /resolution/anomaly |
| State derivation | **TRUTH-DERIVED** — creates SYSTEM_ANOMALY complaint automatically. No customer report required. |
| Authorization | ServiceAuthorizationFilter verifies telemetry pipeline as authorized caller. Unauthorized → 403. |
| Semantic validation | zone_id must be present. anomaly_type must map to SYSTEM_ANOMALY primary class. OI-SR-04: telemetry format must be validated against §7.1 before build. |
| Action on receipt | Create INTAKE with primary_class = SYSTEM_ANOMALY. intake_channel = TELEMETRY. Route to Platform executor (§3.2 T3 + translation engine). |
| Guard condition | zone_id present; anomaly_type maps to SYSTEM_ANOMALY |
| Guard failure behavior | 400 + LOG_PAYLOAD_INVALID if zone_id absent or anomaly_type unmapped. |
| Idempotency check | processed_events on event_id + zone_id. |
| Retry behavior | Spring Modulith retries. Idempotent. |

---

### Consumed event: RESTORATION_CONFIRMED

| Field | Value |
|---|---|
| Published by | CSP App / Platform executor |
| HTTP endpoint | POST /resolution/complaints/{id}/resolve |
| State derivation | **SEQUENCE-DEPENDENT** — requires complaint in ASSIGNED or ESCALATED state |
| Authorization | ServiceAuthorizationFilter verifies caller is CSP App or platform executor. Unauthorized → 403. |
| Semantic validation | complaint_id must exist. task_id must match active task (not SUPERSEDED). executor_id must match active executor. |
| Action on receipt | guardResolutionPrecedence(). If within P_SR_TIE_WINDOW of escalation timer: resolution wins. Transition to PENDING_VERIFICATION. Set verification_started_at. Start telemetry check (Step 1, P98). |
| Guard condition | current_state in {ASSIGNED, ESCALATED}; task_id matches active (non-SUPERSEDED) task; executor_id matches |
| Guard failure behavior | State wrong: 422 + LOG_UNEXPECTED_STATE. Task SUPERSEDED: 422 + LOG_SUPERSEDED_TASK_RESOLUTION. Executor mismatch: 403 + LOG_EXECUTOR_MISMATCH. |
| Idempotency check | processed_events on event_id + complaint_id. |
| Retry behavior | Spring Modulith retries. Idempotent — duplicate confirmation returns 200, no state change if already in PENDING_VERIFICATION. |

---

### Consumed event: CUSTOMER_VERIFICATION_RESPONSE

| Field | Value |
|---|---|
| Published by | Customer App (external) |
| HTTP endpoint | POST /resolution/complaints/{id}/verify |
| State derivation | **SEQUENCE-DEPENDENT** — requires complaint in PENDING_VERIFICATION (Step 2 active) |
| Authorization | JWT/OAuth. Customer role. ServiceAuthorizationFilter. Unauthorized → 403. |
| Semantic validation | complaint_id must exist. complaint must be in PENDING_VERIFICATION with Step 2 active (customer prompt sent). response must be CONFIRMED or DENIED. |
| Action on receipt | CONFIRMED → T9b (RESOLVED, CUSTOMER_CONFIRMED). DENIED → T10 (re-ESCALATED). |
| Guard condition | current_state = PENDING_VERIFICATION; customer prompt sent (Step 2 active) |
| Guard failure behavior | 422 + LOG_UNEXPECTED_STATE if not in PENDING_VERIFICATION. |
| Idempotency check | processed_events on event_id + complaint_id. |
| Retry behavior | Spring Modulith retries. Idempotent. |

---

### Consumed event: CL_CONNECTION_DEACTIVATED

| Field | Value |
|---|---|
| Published by | CLS (Connection Lifecycle Service) |
| HTTP endpoint | POST /resolution/connection-deactivated |
| State derivation | **TRUTH-DERIVED** — triggers UNRESOLVABLE for any open complaint on the connection regardless of current state |
| Authorization | ServiceAuthorizationFilter verifies caller is CLS. Unauthorized → 403. |
| Semantic validation | connection_id must be present. Must find open complaint(s) on connection — if no open complaints, event is a no-op (log + 200). |
| Action on receipt | For each open complaint on connection_id: transition to UNRESOLVABLE with unresolvable_reason = CONNECTION_INACTIVE. Emit COMPLAINT_RESOLUTION_SIGNAL per complaint. |
| Guard condition | complaint_state NOT IN {CLOSED, UNRESOLVABLE, REDIRECTED} |
| Guard failure behavior | No open complaints: 200 + LOG_NO_OPEN_COMPLAINTS (no-op). Terminal complaint found: skip that complaint, process others. |
| Idempotency check | processed_events on event_id + connection_id. |
| Retry behavior | Spring Modulith retries. Idempotent — second delivery finds complaints already UNRESOLVABLE, no-op. |

---

### Consumed event: ALLOCATION_UPDATED

| Field | Value |
|---|---|
| Published by | DAS (Demand & Allocation Service) |
| HTTP endpoint | POST /resolution/allocation-updated |
| State derivation | **TRUTH-DERIVED** — updates task routing context if CSP changes mid-complaint |
| Authorization | ServiceAuthorizationFilter verifies caller is DAS. Unauthorized → 403. |
| Semantic validation | connection_id must be present. new_csp_id must be non-null. old_csp_id must be present. zone_id must be present and match connection's zone. reassignment_reason must be present. Must find active complaint with open task on connection. Full expected payload from DAS: connection_id (UUID, required), old_csp_id (UUID, required), new_csp_id (UUID, required), zone_id (UUID, required), reassignment_reason (String, required). |
| Action on receipt | If complaint in ASSIGNED or ESCALATED with active CSP task: update csp_id on complaint and task records. Do not change complaint state. Task remains active with updated executor. |
| Guard condition | Open complaint exists on connection_id in {ASSIGNED, ESCALATED} state |
| Guard failure behavior | No open complaint: 200 + LOG_NO_ACTIVE_COMPLAINT (no-op). Complaint in terminal state: 200 + LOG_TERMINAL_COMPLAINT_SKIP. |
| Idempotency check | processed_events on event_id + connection_id. |
| Retry behavior | Spring Modulith retries. Idempotent. |

---

### Consumed event: CAEO_ACCESS_STATE_CHANGED

| Field | Value |
|---|---|
| Published by | CAES (access-entitlement-svc) |
| HTTP endpoint | POST /resolution/access-state-changed |
| State derivation | **TRUTH-DERIVED** — updates CAEO context cache, no complaint state change |
| Authorization | ServiceAuthorizationFilter verifies caller is CAES. Unauthorized → 403. |
| Semantic validation | connection_id must be present. new_state must be in {ENABLED, BLOCKED, BLOCKED_BY_SUPPLY}. |
| Action on receipt | Update caeo_access_state on complaint record (if open complaint exists for connection) and on classification context cache. Used by classification engine at intake — not sole classifier. CAEO state is ONE input among several. |
| Guard condition | None — TRUTH-DERIVED. Updates context regardless of current complaint state. |
| Guard failure behavior | connection_id not found: 200 + LOG_NO_ACTIVE_COMPLAINT (no-op). |
| Idempotency check | processed_events on event_id + connection_id. |
| Retry behavior | Spring Modulith retries. Idempotent. |

---

## §6 — Command Interface

| Command name | HTTP method + path | Caller | Input fields + types | Validation rules | Output / events published |
|---|---|---|---|---|---|
| Submit complaint | POST /resolution/complaints | Customer App | complaint_text: String, problem_type: String, connection_id: UUID, customer_id: UUID | connection_id non-null; problem_type maps to classification layer | COMPLAINT_RECEIVED emitted |
| Log complaint (ops) | POST /resolution/complaints/ops | Admin interface | Same as above + intake_channel: Enum {CALL_CENTER, SOCIAL, FIELD} | Ops role required; intake_channel must be ops channel | COMPLAINT_RECEIVED emitted |
| Submit resolution | POST /resolution/complaints/{id}/resolve | CSP App / Platform | task_id: UUID, executor_id: UUID, resolution_notes: String | task_id must match active task; executor_id must match | Triggers PENDING_VERIFICATION path |
| Customer verification | POST /resolution/complaints/{id}/verify | Customer App | response: Enum {CONFIRMED, DENIED}, complaint_id: UUID | Complaint must be in PENDING_VERIFICATION (Step 2 active) | RESOLVED or re-ESCALATED |
| Get complaint | GET /resolution/complaints/{id} | Any authorized | complaint_id: UUID | Must exist | Complaint record (read-only) |
| Get complaints by connection | GET /resolution/complaints?connection_id={id} | Any authorized | connection_id: UUID | Must be non-null | List of complaint records |
| Get CSP tasks | GET /resolution/csp/{cspId}/tasks | CSP App | csp_id: UUID | Must be non-null | Active tasks for CSP |

---

## §6B — Read Interface

> **AGENT RULE:** Read endpoints are query-only. They must NEVER mutate state, publish events, or trigger side effects. They read from the service's own PostgreSQL — no cross-service reads.

| Endpoint | HTTP method + path | Caller | Response payload | Notes |
|---|---|---|---|---|
| CSP Tasks | GET /resolution/csp/{csp_id}/tasks | CSP App (API Gateway, JWT/OAuth), Ops | data: Array of task objects: complaint_id, connection_id, task_type, customer_problem_summary, assigned_at, sla_remaining_minutes, escalation_tier. Paginated (offset + limit, default limit 20). metadata: { data_freshness: last complaint event timestamp, last_updated_at: ISO-8601, service: "resolution-svc", version: "v1" } | Pending/recent complaint tasks for CSP dashboard. SLA-sensitive — cache TTL 30s or less. **Suppression (CSP App):** customer personal details, internal classification, escalation tier internals suppressed. Ops callers receive full payload. |
| Complaint Status | GET /resolution/complaint/{complaint_id}/status | CSP App (own tasks), Customer App (own complaints), Ops | data: { complaint_id, complaint_state, primary_class, assigned_executor, resolution_summary, created_at, resolved_at }. metadata: { data_freshness: last complaint event timestamp, last_updated_at: ISO-8601, service: "resolution-svc", version: "v1" } | Single complaint detail. **Suppression (CSP App):** customer personal details, internal classification suppressed. **Suppression (Customer App):** CSP identity, internal routing, SLA metrics suppressed. Ops callers receive full payload. |
| Connection Complaints | GET /resolution/connection/{connection_id}/complaints | Customer App (own connection), Ops | data: Array of complaint summaries: complaint_id, complaint_state, primary_class, created_at, resolved_at. Paginated (offset + limit, default limit 20). metadata: { data_freshness: last complaint event timestamp, last_updated_at: ISO-8601, service: "resolution-svc", version: "v1" } | Complaint history for a connection. **Suppression (Customer App):** CSP identity, internal routing, SLA metrics suppressed. Ops callers receive full payload. |
| SLA Summary | GET /resolution/csp/{csp_id}/sla-summary | Ops only | data: { csp_id, total_complaints, resolved_within_sla, sla_compliance_pct, avg_resolution_minutes, open_complaints, escalated_complaints }. metadata: { data_freshness: last complaint event timestamp, last_updated_at: ISO-8601, service: "resolution-svc", version: "v1" } | SLA performance summary. Ops only — not exposed to CSP App or Customer App. |

**Standard response envelope:** All read endpoints return `{ data: {...}, metadata: { data_freshness, last_updated_at, service, version } }`. `data_freshness` is the timestamp of the last complaint event affecting the returned data. `last_updated_at` is the query execution timestamp.

**Authorization:** All read endpoints require valid JWT/OAuth token from API Gateway. Path parameters (csp_id, complaint_id, connection_id) must match the authenticated caller's scope. CSP App callers can only read their own tasks/complaints. Customer App callers can only read their own complaints/connections. Mismatch → 403.

**Freshness:** Data freshness is derived from the last complaint event for the queried entity. SLA-sensitive endpoints (CSP Tasks) must use cache TTL of 30 seconds or less.

**Error handling:**
- Entity not found → 404 + LOG_ENTITY_NOT_FOUND.
- Invalid pagination params → 400 + LOG_INVALID_PAGINATION.
- Unauthorized scope mismatch → 403 + LOG_UNAUTHORIZED_SCOPE.

---

## §7 — Idempotency Rules

| Operation | Idempotency key | Deduplication mechanism | Behavior on duplicate |
|---|---|---|---|
| Handle COMPLAINT_SUBMITTED | event_id + connection_id | processed_events check before state write | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle COMPLAINT_LOGGED_BY_OPS | event_id + connection_id | processed_events check | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. |
| Handle TELEMETRY_ANOMALY_DETECTED | event_id + zone_id | processed_events check | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. |
| Handle RESTORATION_CONFIRMED | event_id + complaint_id | processed_events check | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. No state change if already PENDING_VERIFICATION. |
| Handle CUSTOMER_VERIFICATION_RESPONSE | event_id + complaint_id | processed_events check | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. |
| Handle CL_CONNECTION_DEACTIVATED | event_id + connection_id | processed_events check | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. Complaints already UNRESOLVABLE are skipped. |
| Handle ALLOCATION_UPDATED | event_id + connection_id | processed_events check | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. |
| Handle CAEO_ACCESS_STATE_CHANGED | event_id + connection_id | processed_events check | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. |
| Publish COMPLAINT_RESOLUTION_SIGNAL | complaint_id + COMPLAINT_RESOLUTION_SIGNAL | processed_events check before publishEvent() | Silently skip. LOG_DUPLICATE_PUBLICATION_SUPPRESSED. Exactly one signal per terminal complaint. |
| Dedup complaint creation | connection_id + primary_class + secondary_subtype (within P94) | guardDedup() check | Return 200. Link to existing complaint_id. LOG_DUPLICATE_COLLAPSED. |
| Timer fire | complaint_id + timer_type + expected_fire_window | processed_events check | LOG_TIMER_STALE_SKIP. No event emitted if complaint already transitioned. |

---

## §8 — Failure Handling

| Failure scenario | Failure type | State after failure | Event published | HTTP response | Structured log code | Recovery path |
|---|---|---|---|---|---|---|
| Classification engine timeout (P89 exceeded) | Domain | INTAKE — complaint stays in INTAKE | NONE | N/A (timer-driven) | LOG_SRS_CLASSIFICATION_TIMEOUT | Ops alert. Complaint stays in INTAKE — does not silently close. Ops may re-submit via admin interface. After 3 failed re-submissions: CLASSIFICATION_FAILED flag set, queued for engineering. INV-SR-01 preserved. |
| Task routing failure (P100 retries exhausted) | Domain | CLASSIFIED — stays in CLASSIFIED > P90 | NONE | N/A | LOG_SRS_TASK_ROUTING_FAILURE | Ops alert. For CSP routing failure: check DAS for current CSP on connection_id. For platform routing failure: retry P100. If still fails → ESCALATED with escalation_reason = ROUTING_FAILURE. |
| Inbound event payload invalid | Validation | Unchanged | NONE | 400 | LOG_SRS_PAYLOAD_INVALID | Caller corrects and retries. |
| Unauthorized inbound caller | Infrastructure | Unchanged | NONE | 403 | LOG_UNAUTHORIZED_INBOUND | Ops alert — routing registry misconfiguration. |
| Duplicate inbound event | Validation | Unchanged | NONE | 200 | DUPLICATE_EVENT_DISCARDED | None needed. |
| Signal emission failure (QS unreachable) | Infrastructure | RESOLVED — complaint stays in RESOLVED (signal_emitted = false) | COMPLAINT_RESOLUTION_SIGNAL queued in dead letter | N/A | LOG_SRS_SIGNAL_EMISSION_FAILURE | Spring Modulith outbox retry on event bus recovery. Complaint stays in RESOLVED until signal confirmed delivered. Signal is never dropped — INV-SR-04. |
| DB write failure | Infrastructure | Unchanged — transaction rolled back | NONE | 500 | LOG_SRS_DB_WRITE_FAILURE | Caller retries. No orphaned events — atomic rollback. |
| Timer missed during restart | Infrastructure | Unchanged | NONE | N/A | LOG_SRS_TIMER_RECOVERY | @Scheduled startup scan rescans eligible complaints on restart. |
| Connection not found | Validation | Unchanged | NONE | 404 | LOG_SRS_CONNECTION_NOT_FOUND | Caller verifies connection_id. |
| Task SUPERSEDED — resolution submitted for old task | Validation | Unchanged | NONE | 422 | LOG_SUPERSEDED_TASK_RESOLUTION | Executor must submit against active task. |
| Reclassification rejected — no evidence or outside window | Domain | Unchanged | NONE | 422 | LOG_RECLASSIFICATION_REJECTED | CSP must provide system-verifiable evidence within P_SR_RECLASS_WINDOW. |
| Terminal state transition attempt | Domain | Unchanged — terminal | NONE | 422 | LOG_TERMINAL_STATE_VIOLATION | Caller corrects. Terminal states have no outbound transitions. |
| Outbound dispatch failure (downstream unreachable) | Infrastructure | State written. event_publication incomplete. | Event persisted, not yet dispatched | N/A | LOG_DISPATCH_INCOMPLETE | Modulith auto-retries on restart. Alert if stuck beyond threshold. |

---

## §9 — Persistence Model

### 9.1 — State Store

| Table | Purpose | Primary key | Audit? |
|---|---|---|---|
| complaints | Complaint lifecycle state — one row per complaint | complaint_id | Yes |
| tasks | Task records per complaint — one row per task (multiple tasks per complaint possible on reclassification) | task_id | Yes |
| escalations | Escalation tier history per complaint | escalation_id | Yes |
| processed_events | Idempotency store | (event_id, idempotency_key) | No |

**Row-level audit trigger:** Yes on complaints and tasks. State machine root entities per Backend Architecture v2.0 §4.2.

### 9.2 — Event Publication (Spring Modulith managed)

| Table | Purpose | Managed by |
|---|---|---|
| `event_publication` | Active outbox. Rows INSERT on publishEvent(). Marked complete after HttpRoutingPublisher dispatches successfully. Incomplete rows retried on restart. | Spring Modulith — auto-created |
| `event_publication_archive` | Completed events preserved for Fivetran CDC sync to Snowflake. Purged after 7 days once Snowflake sync confirmed. | Spring Modulith + scheduled cleanup |

### 9.3 — Idempotency Store

`processed_events` table — see §7. Created via Flyway migration. Managed by SRS.

### 9.4 — Flyway Migration Sequence

| Migration | Purpose | SQL file name |
|---|---|---|
| V1 | Audit trigger function (shared) | V1__create_audit_function.sql |
| V2 | Domain tables — complaints, tasks, escalations | V2__create_domain_tables.sql |
| V3 | Audit tables + triggers for complaints and tasks | V3__create_audit_tables.sql |
| V4 | processed_events table + indexes | V4__create_processed_events.sql |
| V5 | Indexes on domain tables | V5__create_indexes.sql |
| V6 | Enum types for complaint_state, primary_class, executor_type, intake_channel, resolution_outcome, unresolvable_reason, verification_method | V6__create_enums.sql |

**Modulith-managed tables (no Flyway):** `event_publication`, `event_publication_archive`

---

## §10 — Recovery Behavior

### 10.1 — Automatic Recovery

| Scenario | What happens | Agent action required |
|---|---|---|
| Outbound dispatch fails (QS unreachable) | Spring Modulith marks event_publication row incomplete. Retries on next restart. | None. `republish-outstanding-events-on-restart: true` |
| Service crashes mid-transaction | PostgreSQL rolls back. State write + event_publication row atomically undone. No orphaned events. | None. |
| Service restarts with pending dispatches | Modulith scans event_publication on startup. Retries incomplete rows. | None. |
| Duplicate HTTP dispatch (Modulith retry from upstream) | processed_events idempotency check prevents duplicate state write. Returns 200. | §7 idempotency implementation required. |
| Timer missed during restart | @Scheduled startup scan rescans eligible complaints. | Startup scan implementation required. |

### 10.2 — State Reconstruction

| Scenario | Recovery path |
|---|---|
| State store corruption | **Primary:** PostgreSQL PITR — restore RDS instance to point-in-time before corruption. |
| Beyond PITR window | **Secondary:** Re-dispatch events from Snowflake. Events in Snowflake (synced from publishing services' event_publication_archive). Ops script re-dispatches as HTTP calls to SRS endpoints. |

### 10.3 — Partition Key

| Field | Value |
|---|---|
| Partition key | connection_id — all SRS events partition by connection. Guarantees per-connection lifecycle ordering. |
| Ordering key within partition | occurredAt — events for same connection_id ordered by occurredAt in Snowflake. |

---

## §11 — Conformance Test Specification

### 11.1 — State Machine Tests

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-01 | INTAKE → CLASSIFIED deterministic | POST /resolution/complaints with problem_type = NO_INTERNET | primary_class = SERVICE_ISSUE, COMPLAINT_CLASSIFIED emitted, state = CLASSIFIED | INV-SR-02 |
| T-02 | CLASSIFIED → REDIRECTED for REQUEST | Complaint with primary_class = REQUEST | State = REDIRECTED. No task. No COMPLAINT_RESOLUTION_SIGNAL. Record retained in DB. | INV-SR-17 |
| T-03 | CLASSIFIED → ASSIGNED with CSP executor | SERVICE_ISSUE complaint, active CSP assigned on connection | Task created, executor_type = CSP, COMPLAINT_TASK_CREATED emitted, state = ASSIGNED | INV-SR-07 |
| T-04 | CLASSIFIED → ASSIGNED with PLATFORM executor — SYSTEM_ANOMALY override | SERVICE_ISSUE complaint, active SYSTEM_ANOMALY on same zone_id | executor_type = PLATFORM (zone override). COMPLAINT_TASK_CREATED emitted. CSP not assigned. | INV-SR-08 (zone override) |
| T-05 | ASSIGNED → ESCALATED (Tier 0) on P_SR_RESPONSE_WINDOW | No first_response_at within P_SR_RESPONSE_WINDOW | FIRST_RESPONSE_MISSED emitted. state = ESCALATED. escalation_tier = 0. escalation_count = 1. | INV-SR-22 |
| T-06 | ASSIGNED → ESCALATED (Tier 1) on P91 timeout | No RESTORATION_CONFIRMED within P91 | COMPLAINT_ESCALATED emitted, reason = SLA_BREACH. escalation_tier = 1. Escalation intervention timer starts. | INV-SR-16 — resolution clock NOT reset |
| T-07 | ESCALATED Tier 1 → Tier 2 on P93 timeout | P93 elapsed after Tier 1 | Platform takes ownership. CSP task = CLOSED_BY_ESCALATION. New platform task. escalation_tier = 2. | INV-SR-22 |
| T-08 | Auto-handoff within P_SR_MAX_HANDOFF_COUNT | FIRST_RESPONSE_MISSED + alternate CSP available | TASK_AUTO_REASSIGNED emitted. New CSP gets fresh P_SR_RESPONSE_WINDOW. Original CSP keeps miss. | INV-SR-22 |
| T-09 | Platform takeover after P_SR_MAX_HANDOFF_COUNT | handoff_count >= P_SR_MAX_HANDOFF_COUNT | PLATFORM_TAKEOVER_INITIATED emitted. Platform executor takes ownership. | INV-SR-22 |
| T-10 | PENDING_VERIFICATION → RESOLVED via telemetry (Step 1) | RESTORATION_CONFIRMED → telemetry confirms ACTIVE_DATA_FLOW within P98 | state = RESOLVED. verification_method = SYSTEM_VERIFIED. Customer prompt NOT sent. COMPLAINT_RESOLVED emitted. | INV-SR-16 |
| T-11 | PENDING_VERIFICATION — Step 1 inconclusive → customer prompt | Telemetry inconclusive within P98 | Customer verification prompt sent. Step 2 active. No state change yet. | §3.2 sequential verification |
| T-12 | PENDING_VERIFICATION → RESOLVED via customer confirmation (Step 2) | Customer confirms within P97 | state = RESOLVED. verification_method = CUSTOMER_CONFIRMED. COMPLAINT_RESOLVED emitted. | INV-SR-15 |
| T-13 | PENDING_VERIFICATION → RESOLVED via P97 timeout (TIMEOUT_AUTO_RESOLVED) | No customer response within P97 | state = RESOLVED. verification_method = TIMEOUT_AUTO_RESOLVED. customer_verification_outcome = CUSTOMER_UNVERIFIED. | INV-SR-15 |
| T-14 | PENDING_VERIFICATION → ESCALATED on customer denial | Customer denies within P97 | state = ESCALATED. escalation_tier incremented. Resolution clock continues. | INV-SR-16 |
| T-15 | RESOLVED → CLOSED | COMPLAINT_RESOLUTION_SIGNAL successfully delivered to QS | state = CLOSED. closed_at recorded. Terminal. | INV-SR-04 |
| T-16 | INTAKE → UNRESOLVABLE on CL_CONNECTION_DEACTIVATED | CL_CONNECTION_DEACTIVATED received while complaint in INTAKE | state = UNRESOLVABLE. unresolvable_reason = CONNECTION_INACTIVE. COMPLAINT_RESOLUTION_SIGNAL emitted. | INV-SR-04 |
| T-17 | ASSIGNED/ESCALATED → UNRESOLVABLE on escalation exhaustion | escalation_count >= P95 | state = UNRESOLVABLE. unresolvable_reason = MAX_ESCALATION_REACHED. Signal emitted. | INV-SR-04 |
| T-18 | PENDING_VERIFICATION → UNRESOLVABLE on connection deactivation | CL_CONNECTION_DEACTIVATED during verification | state = UNRESOLVABLE. unresolvable_reason = CONNECTION_INACTIVE. Verification timers cancelled. Signal emitted. | INV-SR-04 |
| T-19 | ASSIGNED/ESCALATED → RECLASSIFIED_TO_PLATFORM | Router fault confirmed with system evidence within P_SR_RECLASS_WINDOW | COMPLAINT_RECLASSIFIED_TO_PLATFORM emitted. CSP task = SUPERSEDED. New platform task. complaint → ASSIGNED(PLATFORM). | INV-SR-20 |
| T-20 | Reclassification rejected — CSP self-declaration only | Reclassification attempt without system-verifiable evidence | 422 + LOG_RECLASSIFICATION_REJECTED. State unchanged. | INV-SR-20 |
| T-21 | Reclassification rejected — outside P_SR_RECLASS_WINDOW | Reclassification attempt after P_SR_RECLASS_WINDOW | 422 + LOG_RECLASSIFICATION_REJECTED. Attribution final. | INV-SR-20 |
| T-22 | Terminal states reject further transitions | POST to any endpoint for CLOSED complaint | 422 + LOG_TERMINAL_STATE_VIOLATION. No state change. | INV-SR-05 |
| T-23 | Dual clock model — resolution clock never resets on escalation | Escalation triggered. Verify resolution_clock_start unchanged. | resolution_clock_start = original INTAKE timestamp. Escalation intervention timer = separate object. | INV-SR-16 |
| T-24 | Resolution clock preserved through reclassification | Complaint reclassified to platform. Verify resolution_clock_start. | resolution_clock_start = original INTAKE timestamp. Unchanged. | INV-SR-16 |
| T-25 | Reopen within P_SR_REOPEN_WINDOW | COMPLAINT_SUBMITTED for same connection + same primary_class within window | is_reopen = true. reopen_count++. lineage_id = original complaint_id. Resolution clock resumes from original intake. | INV-SR-21 |
| T-26 | Reopen outside P_SR_REOPEN_WINDOW | COMPLAINT_SUBMITTED after window | New complaint. New complaint_id. Independent SLA clock. is_reopen = false. | INV-SR-21 |
| TIMER-ADV-01 | Dual clock independence — escalation does not reset resolution clock | Complaint enters ESCALATED after 4 hours in ASSIGNED. Tier 0 escalation timer starts. | complaint_resolution_clock reads 4+ hours (not reset to 0). escalation_intervention_timer reads 0 (just started). resolution_clock_start is unchanged from original INTAKE timestamp. | INV-SR-16 |
| TIMER-ADV-02 | Dual clock independence — tier transition resets escalation timer only | Tier 0 expires. Tier 1 starts (auto-handoff). Complaint has been alive for 6 hours total. | escalation_intervention_timer resets to 0 for Tier 1. complaint_resolution_clock reads 6+ hours (uninterrupted from original INTAKE). Two distinct values confirmed. | INV-SR-16 |

### 11.2 — Event Emission Tests

| # | Test description | Input | Expected result | Rule tested |
|---|---|---|---|---|
| E-01 | Duplicate inbound event — same eventId sent twice | POST to any endpoint with same payload twice | Second: 200, no state change, no event published, DUPLICATE_EVENT_DISCARDED logged. | §7 idempotency |
| E-02 | Published event payload matches SR OS v1.2 §4 schema exactly | Trigger any state transition | Event in event_publication has exactly the fields in §4. No extras. No missing required fields. | §4 emission rules |
| E-03 | publishEvent() inside @Transactional — atomic with state write | Trigger any state transition | event_publication row and complaints row share same transaction ID. | §4 emit timing |
| E-04 | Every terminal complaint emits exactly one COMPLAINT_RESOLUTION_SIGNAL | Trigger CLOSED and UNRESOLVABLE | Exactly one signal per complaint. Second emission attempt: LOG_DUPLICATE_PUBLICATION_SUPPRESSED. | INV-SR-04 |
| E-05 | REDIRECTED complaint emits NO signal | Primary_class = REQUEST | No COMPLAINT_RESOLUTION_SIGNAL in event_publication for this complaint_id. | INV-SR-17 |
| E-06 | All complaint-scope events use partition_key = connection_id | Any complaint-scope event emission | Every complaint-scope event_publication row has connection_id as partition key. Zero with complaint_id as partition key. Exception: SRS_HEALTHY_WINDOW_CONFIRMED uses event_id as partition key (system-scope — per INV-SR-08 carve-out). | INV-SR-08 |
| E-07 | FIRST_RESPONSE_MISSED routes to QS only — not ES | First_response_check timer fires | HttpRoutingPublisher routing targets = quality-svc only. ES not in routing targets. | INV-SR-18 + AMD-SR-01 |
| E-08 | COMPLAINT_TASK_CREATED routes to projection-svc only | CLASSIFIED → ASSIGNED | HttpRoutingPublisher routing targets = projection-svc only. rms-svc, CLS, and DAS not in routing targets. Per AMD-SR-03 + Scaffold v2.7 SB-05. | AMD-SR-03 |

### 11.3 — Idempotency Tests

| Field | Value |
|---|---|
| Test | Re-dispatch the same inbound event twice to each endpoint in §5 |
| Assertion | Second dispatch: HTTP 200 returned. State unchanged from first dispatch. No additional event published. DUPLICATE_EVENT_DISCARDED logged. |
| Why | Spring Modulith retries dispatches automatically on restart. Every endpoint will receive duplicate calls in production. |

### 11.4 — Boundary Violation Tests

| # | Test description | Expected result | Prohibition tested |
|---|---|---|---|
| B-01 | Direct JDBC connection to another service's DB | Fails at connection — RDS security groups block | §2 — no cross-DB access |
| B-02 | Direct HTTP call bypassing HttpRoutingPublisher | ServiceAuthorizationFilter returns 403 on receiving service | §2 — no direct HTTP |
| B-03 | Publish event not owned by SRS | EVENT_AUTHORITY_VIOLATION logged by HttpRoutingPublisher | §2 — event authority |
| B-04 | publishEvent() outside @Transactional | Spring Modulith throws ApplicationEventPublicationException | §2 — transactional publication |
| B-05 | Manual primary_class override attempt | 403 + LOG_CLASSIFICATION_OVERRIDE_REJECTED | INV-SR-02 |
| B-06 | Reset resolution_clock_start | 422 + LOG_IMMUTABLE_CLOCK_VIOLATION | INV-SR-16 |
| B-07 | Emit COMPLAINT_RESOLUTION_SIGNAL for REDIRECTED complaint | 422 + LOG_INVALID_SIGNAL_ATTEMPT | INV-SR-17 |
| B-08 | RESTORATION_TASK_CREATED or COMPLAINT_TASK_ASSIGNED emitted | Build fails — events not in routing registry, not in ESR for v1 | Satyam v2 deferral rule |

### 11.5 — Schema Invention Tests

| # | Test description | Expected result |
|---|---|---|
| S-01 | State store contains no fields beyond those in §9.1 | Schema diff = zero unlisted fields |
| S-02 | Service publishes no events beyond those in §4 | Event registry diff = zero unlisted events. RESTORATION_TASK_CREATED and COMPLAINT_TASK_ASSIGNED must be absent. |
| S-03 | Service exposes no endpoints beyond §5 and §6 | API surface diff = zero unlisted endpoints |
| S-04 | State machine contains no states beyond §3.1 | State enum diff = zero. Exactly 10 states. |
| S-05 | Service handles no inbound events beyond §5 and §2C | Endpoint mapping diff = zero unlisted handlers. Exactly 7 inbound events. |
| S-06 | No unlisted dependencies | Dependency diff = zero unlisted |
| S-07 | Event authority validation — all emitted events owned by SRS per ESR | Emitter match = 100%. Zero authority violations. |
| S-08 | Replay safety classification enforced — COMPLAINT_RESOLUTION_SIGNAL is SIDE-EFFECT-SENSITIVE | External call (QS) guarded with complaint_id idempotency key. 100% classification coverage. |
| S-09 | No INTERNAL events in HttpRoutingPublisher dispatch config | Internal event leak = zero. All 11 SRS events are CANONICAL. |
| S-10 | Service reads no SPR parameters beyond §3.4 | Config access diff = zero. P-numbers match SR OS v1.2 §5 exactly. No P153/P154 aliases. |

### 11.6 — Authorization Tests

| # | Test description | Expected result |
|---|---|---|
| A-01 | Inbound HTTP from unauthorized service | ServiceAuthorizationFilter returns 403. LOG_UNAUTHORIZED_INBOUND written. |
| A-02 | Inbound HTTP with missing X-Source-Service header | ServiceAuthorizationFilter returns 403. |
| A-03 | Authorized service, correct endpoint | ServiceAuthorizationFilter passes. Handler executes. |
| A-04 | Authorized service sends event type not mapped to endpoint | 404. LOG_UNLISTED_EVENT_RECEIVED with caller, endpoint, event type. |

### 11.7 — Cross-Service Chain Integration Tests

| Chain # | Chain name | Test cases | SRS role |
|---|---|---|---|
| Chain 5 | Complaint Lifecycle | 5.1–5.9 | SRS drives complaint lifecycle from intake to COMPLAINT_RESOLUTION_SIGNAL. Emits to QS. |
| Chain 5a | Complaint — System Anomaly override | 5.10–5.12 | SRS receives TELEMETRY_ANOMALY_DETECTED, routes SERVICE_ISSUE on same zone to Platform. |
| Chain 5b | Complaint — Reclassification | 5.13–5.15 | SRS processes T12 reclassification. COMPLAINT_RECLASSIFIED_TO_PLATFORM to QS. |
| Chain 5c | Complaint — Connection deactivation mid-lifecycle | 5.16–5.18 | SRS receives CL_CONNECTION_DEACTIVATED, transitions open complaints to UNRESOLVABLE. |

> **OBS-3 note:** Chain test IDs 5.10–5.18 (sub-chains 5a, 5b, 5c) are not yet registered in Chain Integration Test Spec v2.0. These must be formally registered before build begins. Chain test registration is a pre-build gate item, coordinated with SD1.

**Reference document:** Chain Integration Test Spec v2.0

---

## §12 — Open Issues

| Issue ID | Section | Description | Blocking? | Temporary assumption (if approved) | Resolution |
|---|---|---|---|---|---|
| OI-SR-01 | §4 | Validate Quality OS v1.7 Service Resolution domain consumes COMPLAINT_RESOLUTION_SIGNAL per §4. Confirm complaint_resolution_minutes, verification_latency_minutes, lineage_id, is_reopen, reopen_count fields accepted. | Yes — lock blocker | None | **RESOLVED** — SD1 (Mukul) verified QS build spec §5 field-by-field. 3 missing fields (lineage_id, is_reopen, reopen_count) added to QS §5. All 8 fields now match. March 23, 2026. |
| OI-SR-03 | §5 | Validate CSP App task interface — complaint tasks receivable and confirmable through same interface as installation tasks. | Yes — build blocker | **OI-SR-03 — RESOLVED (fallback locked, Satyam approved March 23, 2026).** v1 fallback: Complaint tasks assigned to CSP executors are delivered via ops notification channel (SMS/WhatsApp push with task details: complaint_id, connection_id, task_type, customer_problem_summary). CSP confirms task receipt and resolution through existing complaint response channel. RESTORATION_CONFIRMED is triggered by ops verification, not CSP App structured confirmation. v2: Structured CSP App task interface with in-app task view, structured confirmation endpoint, and acknowledgement tracking. Requires product + app design lead input. | RESOLVED — fallback locked. |
| OI-SR-04 | §5 | Validate telemetry pipeline — TELEMETRY_ANOMALY_DETECTED format against §5 intake contract. | Yes — build blocker | **Explicit fallback (Satyam approved March 23, 2026):** If telemetry format unconfirmed at build start, TELEMETRY_ANOMALY_DETECTED endpoint returns 400 with LOG_TELEMETRY_FORMAT_UNCONFIRMED. No SYSTEM_ANOMALY complaints created until format is validated and endpoint activated. | OPEN — Engineering + infra team. |
| OI-SR-05 | §5 / §6 | Define platform executor operationally — Wiom Network Operations Layer: exact system, interface, receiver. | Yes — build blocker | **Explicit fallback (Satyam approved March 23, 2026):** Platform executor tasks queued in PLATFORM_TASK_QUEUE table with status = PENDING_EXECUTOR_DEFINITION. No dispatch until OI-SR-05 resolved. COMPLAINT_RESOLUTION_SIGNAL emitted with executor_type = PLATFORM regardless — CSP quality score protected. | OPEN — Product lead. |
| OI-SR-07 | §6 | Define exact REQUEST redirect payload to Request Handling flow (RH-SPEC-01). | No | **Explicit fallback (approved):** Redirect sends complaint_id, connection_id, customer_id, intake_channel, original_problem_text to RH-SPEC-01 endpoint. | OPEN — Product lead. |
| OI-SR-08 | §5 | Confirm telemetry queryable per connection_id (SA-SR-06). | Yes — build blocker | **Explicit fallback (Satyam approved March 23, 2026):** If SA-SR-06 unavailable in v1 — Step 1 (telemetry check) always returns INCONCLUSIVE. verification_telemetry_check timer fires and immediately proceeds to Step 2 (customer verification). verification_method = SYSTEM_VERIFIED will never appear in v1 signals until confirmed. This fallback is hardcoded in build until OI-SR-08 is resolved. | OPEN — Engineering + infra team. |
| OI-SR-09 | §3 | Confirm dual clock implementation — complaint_resolution_clock and escalation_intervention_timer as two distinct timer objects. INV-SR-16 mandates this. | Yes — build blocker | **OI-SR-09 — RESOLVED (implementation rules locked in spec, Satyam approved March 23, 2026).** Dual-timer behavior defined as hard build requirement in §3. Two distinct timer objects mandatory. Adversarial tests TIMER-ADV-01 and TIMER-ADV-02 enforce independence. No further upstream confirmation needed. | RESOLVED. |
| OI-SR-10 | §4 | ESR v2.4 — register all SRS events (including new v1.1/v1.2/v1.3 events) in RA v2.4 EA-01. Lock sequence: SR OS v1.2 locks → RA v2.4 locks → ESR v2.4 locks. | Yes — lock blocker | None | **RESOLVED** — All 10 SRS events registered in ESR v2.17 (LOCKED), subsequently updated to ESR v2.19 (enum correction AMD-B2). Consumer corrections AMD-SR-01 and AMD-SR-03 applied. SD1 (Mukul) confirmed March 23, 2026. |
| OI-SR-11 | Cover | Add SRS (Support & Resolution Service) as service 12 in engineering scaffold. Owns ComplaintStateStore. | Yes — build blocker | None | **RESOLVED** — SRS registered as S11 in Engineering Scaffold v2.13. OS reference updated v1.1→v1.2. FIRST_RESPONSE_MISSED routing updated to QS (req). SD1 (Mukul) confirmed March 23, 2026. |
| OI-SR-12 | §6 | Confirm CUSTOMER_COMPLAINT_VIEW and OPS_COMPLAINT_VIEW scope for v1 RMS. | No | Complaint status read endpoints in §6 serve as v1 data surface until RMS view is defined. | OPEN — Product lead. |
| OI-SR-13 | Cover | Confirm SRS abbreviation accepted across all engineering docs and scaffold. | No | SRS used throughout this spec. | OPEN — SD1. |

**Section status:**
- [x] All blocking issues resolved (OI-SR-01, OI-SR-03, OI-SR-09, OI-SR-10, OI-SR-11 closed. OI-SR-04, 05, 08 have Satyam-approved fallbacks locked in spec.)
- [x] All temporary assumptions approved by Satyam
- [x] Section marked CLEAR — approved for build

---

## §13 — Version History

| Version | Date | Changes |
|---|---|---|
| v1.0 | March 23, 2026 | Initial build spec from SR OS v1.2 (LOCKED). Generated via extraction-first protocol per Spec Generation Protocol v1.0. Phase 0 extraction complete: 7 inbound events (OS §7.1), 11 outbound events (OS §7.2 — excluding 2 v2-deferred events), 18 parameters (OS §5 exact IDs), 10 states (OS §4.1 quoted verbatim), 14 transitions (OS §4.2/§4.3). Phase 2 diff check: zero delta on all surfaces. All 22 OS invariants mapped with named guard functions. All OS §12 open items surfaced in §12 — "NONE" not used. Wave 3 per OS §6.1. AMD-SR-01, AMD-SR-02, AMD-SR-03 incorporated from OS v1.2. |
| v1.1 | March 23, 2026 | Fix pass from dual-consultant audit (SRS Build Spec v1.0 Consultant Findings Brief). (SRS2-B1) §4 COMPLAINT_CLASSIFIED — REQUEST removed from primary_class enum. REQUEST is an intake routing label, not a complaint class. Inline note added: COMPLAINT_CLASSIFIED never emitted for REQUEST-classified complaints. (SRS2-B2) §12 — explicit fallback behavior locked for OI-SR-04, OI-SR-05, OI-SR-07, OI-SR-08 (all Satyam-approved March 23, 2026). OI-SR-10 updated to reference SR OS v1.2. (SRS2-G1) OS reference updated from v1.2 → v1.3 (errata: AMD-SR-03 wording canonicalized). (OBS-1) §5 COMPLAINT_SUBMITTED — reopen similarity criteria added inline: same connection_id AND same primary_class AND (same secondary_subtype OR same CAEO access context). (OBS-2) §5 ALLOCATION_UPDATED — full expected payload from DAS declared: connection_id, old_csp_id, new_csp_id, zone_id, reassignment_reason. (OBS-3) §11.7 — chain test registration note added for sub-chains 5a/5b/5c. |
| v1.2 | March 23, 2026 | Final fix pass from SRS Final Fix Instructions (Satyam, March 23, 2026). (Part A) OI-SR-03 fallback locked: v1 task delivery via ops notification channel, RESTORATION_CONFIRMED triggered by ops verification. OI-SR-09 resolved: dual-timer implementation rules locked in §3 — two distinct timer objects mandatory; adversarial tests TIMER-ADV-01 and TIMER-ADV-02 added to §11. OI-SR-01, OI-SR-10, OI-SR-11 pending Mukul closure — §12 entries updated after Mukul reports back. (Part B) §5 COMPLAINT_SUBMITTED: transient pre-classification ordering rule added for dedup/reopen determinism. (Part C) Cover traceability — ESR and Scaffold version numbers pending Mukul completion of OI-SR-10 and OI-SR-11. (Part D) No Invention Declaration added to sign-off section. |
| v1.3 | March 23, 2026 | OI closure and cover update after Mukul cross-check (March 23, 2026). (OI-SR-01 CLOSED) QS §5 verified field-by-field — 3 missing fields (lineage_id, is_reopen, reopen_count) added to QS build spec by SD1. All 8 COMPLAINT_RESOLUTION_SIGNAL fields confirmed. (OI-SR-10 CLOSED) All 10 SRS events confirmed registered in ESR v2.17. AMD-SR-01 + AMD-SR-03 consumer corrections applied. (OI-SR-11 CLOSED) SRS confirmed as S11 in Scaffold v2.13 — OS ref updated v1.1→v1.2 by SD1. Cover traceability updated: ESR v2.13→v2.17, Scaffold v2.10→v2.13, stale OI notes removed. Open issues list trimmed to 6 non-blocking/approved-fallback items. §12 marked CLEAR. Part F verification passed — all 9 checks green. |
| v1.4 | March 23, 2026 | Consultant review fix pass (Round 2 findings). (G1) §1 INV-SR-19 — phantom alias `(P89_TIE)` removed. P_SR_TIE_WINDOW is the canonical ID; no alias exists in SPR v1.16. (B1) §4 COMPLAINT_ESCALATED — field `reason` renamed to `escalation_reason` to match ESR v2.17 schema; enum corrected from NON_RESPONSE/CUSTOMER_ESCALATION to ROUTING_FAILURE/CUSTOMER_DENIAL per ESR v2.17. (B3) §4 SRS_HEALTHY_WINDOW_CONFIRMED event definition added — entity scope=system, partition_key=event_id, consumer=QS, payload: window_start/window_end/healthy/confirmation_method, routing to quality-svc (required) POST /quality/srs-healthy-window-confirmed per RR v1.9 row 80. (B4) §4 COMPLAINT_RECEIVED, COMPLAINT_ESCALATED, TASK_AUTO_REASSIGNED, PLATFORM_TAKEOVER_INITIATED — ops-dashboard-svc removed from routing targets (was never an RR-registered consumer); all now read `projection-svc only. Per RR v1.10.` (B5) §3.2 T15 clarified — RECLASSIFIED_TO_PLATFORM is an in-memory transition intermediary never persisted to complaint_state; T12 and T12b execute as a single atomic write. (B6) §4 FIRST_RESPONSE_MISSED routing corrected to quality-svc (required) only per AMD-SR-01 + RR v1.9 row 82; projection-svc removed. §4 COMPLAINT_TASK_CREATED routing corrected to projection-svc only per AMD-SR-03 + RR v1.9 row 76; rms-svc removed. (B2 CLOSED) COMPLAINT_RECLASSIFIED_TO_PLATFORM payload: field renamed `new_class`→`reclassified_to` (ESR wire name); enum value confirmed `SYSTEM_ANOMALY` per SR OS v1.2 §7.3 (OS wins). ESR v2.19 enum `PLATFORM_DEVICE_FAULT`→`SYSTEM_ANOMALY` corrected by SD1 (Mukul) March 23, 2026. |
| v1.5 | March 23, 2026 | B2 closed — COMPLAINT_RECLASSIFIED_TO_PLATFORM payload field renamed new_class→reclassified_to (ESR wire name); enum value SYSTEM_ANOMALY per SR OS v1.2 §7.3. ESR v2.19 amended by SD1. All 7 consultant review findings now resolved. Spec ready for cross-review. |
| v1.6 | March 24, 2026 | Round 3 consultant review fix pass (8 items). (B3-NEW-1) §2C: health_window_check timer added — fires per 60-minute fixed interval (implementation-defined — no OS P-number governs this timer), emits SRS_HEALTHY_WINDOW_CONFIRMED on every window closure, idempotency key = window_start + window_end. (B3-NEW-2) INV-SR-08 + E-06: system-scope carve-out added — SRS_HEALTHY_WINDOW_CONFIRMED uses event_id as partition key per ESR v2.19 §3.16; INV-SR-08 and E-06 amended to reflect. (B3-NEW-3) §4 SRS_HEALTHY_WINDOW_CONFIRMED: trigger condition corrected — fires on every window closure regardless of outcome; healthy Boolean carries result; idempotency key corrected to window_start + window_end; RR v1.9→v1.10. (B6-RESIDUE) §4 COMPLAINT_TASK_CREATED: AMD-SR-03 note corrected — "v1 consumer is projection layer only. RMS removed per Scaffold v2.7 SB-05." (NB-1) Cover ESR v2.17→v2.18; all §4 routing assertions RR v1.9→v1.10; COMPLAINT_ESCALATED ESR ref v2.17→v2.18; health event ESR ref v2.17→v2.18. (NB-2) §1, §3.1, §3.2, §3.4, §4, §11 internal OS version refs: OS v1.2→v1.3. (NB-3) E-08 test corrected to projection-svc only (rms-svc removed). (NB-4) §0: SRS_HEALTHY_WINDOW_CONFIRMED health gate responsibility declared. |

---

## Sign-Off

| Role | Name | Date | Status |
|---|---|---|---|
| System Designer (SD2) | Adit | 2026-03-23 | DRAFT |
| Cross-review (SD1) | Mukul | — | Pending |
| Architecture gate | Satyam | — | Pending |

---

**No Invention Declaration**

I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every state, event, transition, guard, and parameter in this spec has direct authority in Support & Resolution OS v1.2 (LOCKED). If any behaviour was unclear in the OS, I have flagged it as an open item — I have not filled the gap with spec-layer invention.

**Signed:** Adit (SD2) | **Date:** 2026-03-24
**Cross-reviewed:** _______________ (Mukul, SD1) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

**Gate conditions — all must be true before sign-off is valid:**
- [ ] §12 is CLEAR — no blocking open issues remain
- [ ] No placeholder text remains anywhere in the document
- [ ] No bracketed fill markers `[ ]` remain in any section
- [ ] Every §8 failure row has a structured log code specified
- [ ] Every §1 invariant has an enforcement mechanism and violation pattern specified
- [ ] §2C Approved Inputs is complete — no unlisted input types
- [ ] §2C Timer Detail is complete for every timer listed
- [ ] §3.4 Parameter Bindings lists every SPR parameter — no unlisted params
- [ ] Every §4 event has Classification (CANONICAL/INTERNAL) and Replay safety specified
- [ ] Every §5 consumed event has State derivation and Semantic validation specified
- [ ] Every §5 endpoint has authorization check specified
- [ ] Every §5 endpoint has idempotency check specified
- [ ] §9.4 Flyway migrations listed with exact file names
- [ ] §11.7 Chain test coverage declared
- [x] No Invention Declaration — signed by SD2. OS→Spec trace table complete with all rows TRACED.

**Spec status:** APPROVED FOR BUILD — pending Satyam architecture gate sign-off and Mukul counter-sign.

---

## OS → Spec Trace Table (MANDATORY — Template v2.5)

> Every state, event, transition, and parameter in this spec traces to SR OS v1.2 (LOCKED).

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| State: INTAKE | §3.1 | SR OS v1.2 §4.1 | TRACED |
| State: CLASSIFIED | §3.1 | SR OS v1.2 §4.1 | TRACED |
| State: TASK_ASSIGNED | §3.1 | SR OS v1.2 §4.1 | TRACED |
| State: ESCALATED | §3.1 | SR OS v1.2 §4.1 | TRACED |
| State: RESOLVED | §3.1 | SR OS v1.2 §4.1 | TRACED |
| State: REDIRECTED | §3.1 | SR OS v1.2 §4.1 | TRACED |
| Inbound: COMPLAINT_SUBMITTED | §2C / §5 | SR OS v1.2 §7.1 | TRACED |
| Inbound: OPS_COMPLAINT_SUBMITTED | §2C / §5 | SR OS v1.2 §7.1 | TRACED |
| Inbound: TELEMETRY_ANOMALY_DETECTED | §2C / §5 | SR OS v1.2 §7.1 | TRACED |
| Emitted: COMPLAINT_CLASSIFIED | §4 | SR OS v1.2 §7.2 | TRACED |
| Emitted: COMPLAINT_TASK_CREATED | §4 | SR OS v1.2 §7.2 | TRACED |
| Emitted: FIRST_RESPONSE_MISSED | §4 | SR OS v1.2 §7.2 | TRACED |
| Emitted: COMPLAINT_ESCALATED | §4 | SR OS v1.2 §7.2 | TRACED |
| Emitted: COMPLAINT_RESOLVED | §4 | SR OS v1.2 §7.2 | TRACED |
| Emitted: COMPLAINT_RESOLUTION_SIGNAL | §4 | SR OS v1.2 §7.2 | TRACED |
| Transition T1: INTAKE → CLASSIFIED | §3.2 | SR OS v1.2 §4.2 | TRACED |
| Transition T2: CLASSIFIED → TASK_ASSIGNED (SERVICE_ISSUE / INSTALLATION_DEFECT) | §3.2 | SR OS v1.2 §4.2 | TRACED |
| Transition T3: CLASSIFIED → ESCALATED (SYSTEM_ANOMALY) | §3.2 | SR OS v1.2 §4.2 | TRACED |
| Transition T4: CLASSIFIED → REDIRECTED (REQUEST) | §3.2 | SR OS v1.2 §4.2 | TRACED |
| Transition T5: TASK_ASSIGNED → RESOLVED | §3.2 | SR OS v1.2 §4.2 | TRACED |
| Transition T6: TASK_ASSIGNED → ESCALATED (SLA miss) | §3.2 | SR OS v1.2 §4.2 | TRACED |
| Transition T7: ESCALATED → RESOLVED | §3.2 | SR OS v1.2 §4.2 | TRACED |
| Dual-timer rule (complaint_resolution_clock + escalation_intervention_timer) | §3 | SR OS v1.2 INV-SR-16 | TRACED |
| REQUEST routing rule (no COMPLAINT_CLASSIFIED, no task, REDIRECTED) | §5 | SR OS v1.2 §4.2 / INV-SR-17 | TRACED |
| primary_class enum restriction (REQUEST not a valid primary_class) | §5 / §9 | SR OS v1.2 §4.2 | TRACED |
| Params: P85–P95 (SLA windows, escalation thresholds) | §3.4 | SR OS v1.2 §5 | TRACED |

---

*Support & Resolution Service (SRS) Build Spec v1.6 — APPROVED — March 24, 2026 — Wiom Internal*
*Generated from SR OS v1.2 (LOCKED) via Spec Generation Protocol v1.0 | Template v2.5*
*SD2: Adit*
