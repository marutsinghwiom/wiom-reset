# Support & Resolution OS v1.2

**Wave:** 3
**Status:** LOCKED
**Lock Date:** March 23, 2026
**Draft Date:** March 15, 2026
**Depends On:** Connection Lifecycle OS v1.3, Quality OS v1.10, Demand & Allocation OS v1.4, Enforcement OS v1.6, CAEO v1.0
**Depended On By:** Quality OS v1.7 (Service Resolution domain — consumes COMPLAINT_RESOLUTION_SIGNAL)
**Architecture Reference:** Wiom System Architecture Reference v1.1.4 — this OS sits in the Authority Stack (L2), governs the complaint lifecycle from intake to resolution signal.

---

## §1 Objective

### What problem does this OS solve?

Service issues reported by customers or detected by system telemetry today enter multiple operational channels — customer app, call center, telemetry alerts, field escalation, and social escalation. Intake, classification, task creation, routing, and closure are not governed by a single deterministic system.

This fragmentation produces three structural failures:

1. **Incomplete service truth.** Complaints that enter through unmonitored channels (social, field escalation) are not captured in the system. Quality OS measures an incomplete picture.
2. **Inconsistent classification.** Human triage discretion produces different outcomes for identical complaints. The measurement baseline is distorted.
3. **Corrupted downstream signals.** Quality OS Service Resolution domain depends on complaint resolution signals. Without governed intake, the SLA measurement baseline is false — and every downstream calculation (Compensation OS bonus, D&A OS routing exposure) inherits that falseness.

This OS resolves this by creating a single governed lifecycle for service issues from intake to resolution signal.

### What output does it produce?

1. **Complaint Record** — the canonical governed record of every service issue that enters the system
2. **Classification Output** — primary class + secondary subtype for every complaint
3. **Task or Informational Resolution** — deterministic execution output per complaint
4. **Resolution Tracking State** — the lifecycle state of every complaint from intake to closure
5. **COMPLAINT_RESOLUTION_SIGNAL** — the terminal output emitted to Quality OS for every complaint that generates service-resolution truth

### What principle governs it?

**Engineering may configure within an OS-allowed response family. Engineering may not change the response family itself without OS amendment.**

Service truth completeness is non-negotiable. Every service degradation or outage — whether reported by the customer or detected by the system — must enter the governed complaint pipeline. A system built on incomplete truth cannot be recalibrated.

### What it does NOT do:

- Govern customer requests (plan change, name update, shifting, upgrade) — handled by Request Handling flow spec
- Govern informational queries — handled by Request Handling flow spec
- Govern CSP behaviour complaints — Enforcement OS territory (v1 exclusion)
- Calculate SLA state — Quality OS computes SLA from COMPLAINT_RESOLUTION_SIGNAL + telemetry
- Govern the connection state lifecycle — CL OS authority
- Govern CSP compensation — Compensation OS authority
- Define what constitutes a quality failure — Quality OS authority

### One-line definition:

*"Support & Resolution OS exists to convert service problems into governed resolution outcomes and reliable service-truth signals."*

---

## §2 Scope & Boundary

### 2.1 In Scope — Complaint Lifecycle Authority

This OS is the sole structural authority for the service complaint lifecycle. It governs:

- **Multi-channel intake** — every source channel that can produce a complaint enters the classification pipeline
- **Three-layer classification engine** — raw input -> primary class -> secondary subtype
- **Complaint-to-task translation** — deterministic mapping from classification to execution path
- **Task routing** — which executor receives the task (CSP or platform)
- **Resolution lifecycle** — timer governance, escalation, customer communication states
- **Resolution signal emission** — COMPLAINT_RESOLUTION_SIGNAL to Quality OS on closure

### 2.2 Complaint Types in Scope (v1)

| Primary Class | Description | Quality OS Signal? |
|---|---|---|
| **SERVICE_ISSUE** | Customer-reported connectivity loss, degraded performance, intermittent connectivity | Yes |
| **INSTALLATION_DEFECT** | Customer-reported complaint about installation quality or incomplete installation | Yes |
| **SYSTEM_ANOMALY** | System-detected network anomaly or outage detected via telemetry — no customer report required | Yes |

### 2.3 Complaint Types Out of Scope (v1)

| Type | Reason | Governed By |
|---|---|---|
| Customer requests (plan change, shifting, name update) | Not a complaint — no service-resolution truth produced | Request Handling flow spec |
| Informational queries (billing questions, plan queries) | Not a complaint — no CSP task created, no SLA signal | Request Handling flow spec |
| CSP behaviour complaints | Integrity signal — Enforcement OS territory | Enforcement OS v1.5 |

### 2.4 Intake Channels in Scope (v1)

Multiple intake channels are permitted. What is unified is the classification pipeline, not the intake surface. Channel is preserved in the complaint payload for truth.

| Channel | Type | Intake mechanism |
|---|---|---|
| Customer app | Customer-reported | Direct API event |
| Call center | Customer-reported | Ops-logged entry via admin interface |
| System telemetry | System-detected | Automated event from telemetry pipeline |
| Social escalation | Customer-reported | Ops-logged entry via admin interface |
| Field escalation | Customer-reported | Ops-logged entry via admin interface |

**Invariant:** Every intake channel terminates in the classification pipeline. No channel bypasses classification. Ops-logged entries are subject to identical classification rules as automated entries. Ops may log — ops does not classify.

### 2.5 Out of Scope

This OS does NOT:

- **Define connection state** — CL OS authority. This OS reads connection state but does not write it. A RESTORE task created by this OS causes CL OS to receive a `RESTORATION_COMPLETE` event — CL OS processes that event, not this OS.
- **Route CSP allocation** — D&A OS authority. This OS creates a task and routes it to a named CSP — it does not make allocation decisions about which CSP should serve a connection going forward.
- **Calculate SLA scores** — Quality OS authority. This OS emits COMPLAINT_RESOLUTION_SIGNAL. Quality OS decides what that signal means for SLA state.
- **Determine compensation** — Compensation OS authority.
- **Trigger enforcement** — Enforcement OS authority. Complaint patterns are signals that Enforcement OS may act on; this OS does not trigger enforcement actions.
- **Govern request handling** — separate flow spec.

### 2.6 Executor Model

Resolution requires one of two executor types:

| Executor | When assigned | Examples |
|---|---|---|
| **CSP** | Physical intervention required — the issue is at the connection or device level | No internet, slow internet, intermittent drops, installation defect |
| **Platform** | System-side intervention required — the issue is in Wiom infrastructure | Software bug, billing platform anomaly, network configuration error |

Executor determination is deterministic — produced by the Complaint-to-Task Translation Engine based on primary class and secondary subtype. No human discretion in executor assignment.

**Invariant:** A complaint classified as SERVICE_ISSUE with subtype NO_INTERNET always routes to CSP unless the system detects a platform-wide outage (SYSTEM_ANOMALY overrides individual SERVICE_ISSUE routing). Routing exceptions are OS-defined, not ops-defined.

---

## §3 Primitives Implemented

### 3.1 Constitutional Primitives

| Primitive | How This OS Implements It |
|---|---|
| **P1 — System-Led Demand** | Complaint classification, task creation, and routing are system-defined. No human decides what kind of complaint this is or who handles it. |
| **P2 — Customer Ownership Centralized** | Customer complaint lifecycle is system-owned. Every complaint a customer raises is governed, tracked, and resolved through a single deterministic system. No complaint falls through an ungoverned channel. |
| **P4 — Risk Centralization** | The system absorbs complaint routing and escalation complexity. CSPs receive deterministic tasks — they do not negotiate what kind of issue they are handling or whether it is their responsibility. |
| **P6 — Pattern-Based Enforcement** | This OS emits resolution signals that Quality OS uses for pattern detection. Individual complaints are signals; patterns drive enforcement. This OS does not trigger enforcement — it supplies the truth that enforcement acts on. |
| **P8 — Role-Appropriate Visibility** | CSP sees task type, timer, and escalation state. CSP does not see complaint source channel, customer contact details, or internal classification taxonomy. Customer sees complaint status — not internal routing decisions. |
| **P9 — Feedback Without Bargaining** | COMPLAINT_RESOLUTION_SIGNAL is a system fact, not a negotiation. CSP cannot dispute whether a complaint was resolved — the system determines resolution state from objective signals. |

### 3.2 Economic Primitives

| Primitive | How This OS Implements It |
|---|---|
| **E3 — No Invisible Starvation** | Every complaint emits state change events. No complaint silently closes. Quality OS always receives a signal — resolved, escalated, or timed out. |

---

## §4 States & Transitions

### 4.1 Complaint Lifecycle States

Each complaint has exactly one canonical state at any time.

| State | Structural Meaning | Terminal? |
|---|---|---|
| **INTAKE** | Complaint received from channel. Not yet classified. | No |
| **CLASSIFIED** | Primary class and secondary subtype assigned. Awaiting translation to execution path. | No |
| **ASSIGNED** | Execution path determined. Task created, executor assigned and acknowledged. Resolution work underway. **First-response SLA:** A complaint in ASSIGNED state must receive a first response (accept/acknowledge/start work/contact customer) within P_SR_RESPONSE_WINDOW. First response is a liveness proof, not resolution. Separate from resolution SLA (P91/P92). | No |
| **ESCALATED** | Escalation intervention triggered — either timer threshold crossed or explicit escalation condition. | No |
| **PENDING_VERIFICATION** | Executor confirmed resolution. Awaiting system telemetry confirmation or customer verification. | No |
| **RESOLVED** | Resolution confirmed — by system telemetry, customer confirmation, or timeout auto-resolution. | No |
| **CLOSED** | COMPLAINT_RESOLUTION_SIGNAL emitted to Quality OS. Terminal state. | Yes |
| **UNRESOLVABLE** | Complaint cannot be resolved. COMPLAINT_RESOLUTION_SIGNAL emitted with resolution_outcome = UNRESOLVABLE + unresolvable_reason. | Yes |
| **REDIRECTED** | Complaint entered channel but classified as REQUEST. Redirected to Request Handling flow. No COMPLAINT_RESOLUTION_SIGNAL emitted. Complaint record retained in analytics. | Yes |
| **RECLASSIFIED_TO_PLATFORM** | New intermediate transfer state. CSP diagnoses router fault (Wiom-owned hardware), system confirms via device diagnostics, replacement confirmation, or system-verifiable signal. Immediately creates platform ownership and closes CSP ownership. Not a holding state. Complaint continues under platform executor. | No |

**State count: 10.**

**Dual clock model:** Every complaint carries two clocks:
- **Complaint resolution clock** — starts at INTAKE, runs continuously to CLOSED or UNRESOLVABLE. Never resets. This is the measurement clock used by Quality OS.
- **Escalation intervention timer** — starts fresh per escalation tier. Used for operational control only. Governed by P93.

### 4.2 Transition Map

```
INTAKE  [complaint resolution clock starts here]
  | [classification engine — deterministic]
CLASSIFIED --> REDIRECTED (primary_class = REQUEST — record retained for analytics)
  | [translation engine — deterministic]
ASSIGNED --> ESCALATED (complaint resolution clock >= P91 or P92, OR P_SR_RESPONSE_WINDOW elapsed without action)
  |                 |
  |     [Tier 0: first response missed — FIRST_RESPONSE_MISSED emitted]
  |     [Tier 1: CSP supervisor — escalation intervention timer P93 starts]
  |     [Tier 2: platform takes ownership — escalation intervention timer P93 resets]
  |     [Auto-handoff: if P_SR_RESPONSE_WINDOW + P_SR_ESCALATION_WINDOW elapsed without action]
  |                 |
  +-----------------+
        |
  PENDING_VERIFICATION
        | Step 1 — Telemetry check (P98 window)
        |   Query: ACTIVE_DATA_FLOW(connection_id)
        |   Confirmed -> RESOLVED (SYSTEM_VERIFIED). Customer prompt not sent.
        |   Inconclusive within P98 -> Step 2.
        | Step 2 — Customer verification prompt sent (P97 window)
            Confirms -> RESOLVED (CUSTOMER_CONFIRMED)
            Denies -> ESCALATED (complaint resolution clock continues)
            No response within P97 -> RESOLVED (TIMEOUT_AUTO_RESOLVED)

      RESOLVED --> CLOSED (COMPLAINT_RESOLUTION_SIGNAL emitted)

ASSIGNED/ESCALATED --> RECLASSIFIED_TO_PLATFORM (router fault confirmed within P_SR_RECLASS_WINDOW)
      RECLASSIFIED_TO_PLATFORM --> continues as platform-owned complaint

INTAKE --> UNRESOLVABLE (CONNECTION_INACTIVE)
ASSIGNED --> UNRESOLVABLE (explicit unresolvable condition)
ESCALATED --> UNRESOLVABLE (P95 escalation count exhausted)
PENDING_VERIFICATION --> UNRESOLVABLE (CONNECTION_INACTIVE during verification)
```

**Dual clock rule:** The complaint resolution clock starts at INTAKE and runs continuously to CLOSED or UNRESOLVABLE. It never resets — not on escalation, not on tier change. This is the measurement clock Quality OS reads. The escalation intervention timer (P93) is a separate per-tier operational clock. These two clocks must not be conflated in engineering implementation.

**Verification model:** Sequential. Step 1: telemetry check (P98 window). Step 2: customer verification prompt (P97 window) — only sent if Step 1 is inconclusive. This eliminates race conditions between verification paths.

### 4.3 Transition Rules

| Transition | Trigger | Guard | Output |
|---|---|---|---|
| INTAKE -> CLASSIFIED | Classification engine runs | primary_class maps to {SERVICE_ISSUE, INSTALLATION_DEFECT, SYSTEM_ANOMALY, REQUEST}. Note: REQUEST is not a complaint class — it is an intake routing label used only to redirect records. It does not create a task or emit a COMPLAINT_RESOLUTION_SIGNAL. | complaint record updated with primary_class, secondary_subtype, classification_timestamp |
| CLASSIFIED -> REDIRECTED | primary_class = REQUEST | complaint in CLASSIFIED state | Complaint record closed with outcome = REDIRECTED. Redirected to RH-SPEC-01. Record retained in analytics. No COMPLAINT_RESOLUTION_SIGNAL. |
| CLASSIFIED -> ASSIGNED | Translation engine runs | primary_class in {SERVICE_ISSUE, INSTALLATION_DEFECT, SYSTEM_ANOMALY}; allowed response family exists | Task created with executor_type, task_type, zone_id, complaint_id. Executor acknowledges. (Complaint resolution clock already running from INTAKE.) |
| ASSIGNED -> ESCALATED (Tier 0) | P_SR_RESPONSE_WINDOW elapsed without any logged action from assigned CSP | current_state = ASSIGNED; no first response within P_SR_RESPONSE_WINDOW | FIRST_RESPONSE_MISSED emitted. escalation_count += 1. State -> ESCALATED. |
| ASSIGNED -> ESCALATED (Tier 1) | Complaint resolution clock >= P91 or P92 | current_state = ASSIGNED; complaint_resolution_clock_elapsed >= P91 (SERVICE_ISSUE/SYSTEM_ANOMALY) or P92 (INSTALLATION_DEFECT) | Tier 1 escalation: CSP supervisor notified. Escalation intervention timer starts at P93. Complaint resolution clock continues uninterrupted. |
| ESCALATED -> ESCALATED (Tier 2) | Escalation intervention timer >= P93 after Tier 1 | escalation_tier = 1; escalation_intervention_timer_elapsed >= P93 | Platform executor takes ownership. CSP task explicitly closed (status = CLOSED_BY_ESCALATION). New platform task created and assigned to Platform executor. escalation_tier = 2. Escalation intervention timer resets. |
| Auto-handoff | P_SR_RESPONSE_WINDOW + P_SR_ESCALATION_WINDOW elapsed without action after escalation | No response from escalated CSP | If alternate CSP exists: TASK_AUTO_REASSIGNED (new CSP, fresh response SLA). If no alternate: PLATFORM_TAKEOVER_INITIATED. Original CSP keeps the miss. |
| ESCALATED -> PENDING_VERIFICATION | Executor confirms resolution | Resolution confirmation received through any escalation path | verification_started_at recorded. Sequential verification begins: telemetry check first (P98), customer prompt if inconclusive. |
| ASSIGNED -> PENDING_VERIFICATION | Executor confirms resolution | Resolution confirmation received from executor | verification_started_at recorded. Sequential verification begins: telemetry check first (P98), customer prompt if inconclusive. |
| PENDING_VERIFICATION -> RESOLVED | Telemetry confirms active data flow | Telemetry signal confirms within P98 window | resolution_outcome = RESOLVED, verification_method = SYSTEM_VERIFIED, resolved_at recorded. verification_latency = verified_at - verification_started_at. |
| PENDING_VERIFICATION -> RESOLVED | Customer confirms resolution | Customer confirmation received within P97 | resolution_outcome = RESOLVED, verification_method = CUSTOMER_CONFIRMED, resolved_at recorded. verification_latency recorded. |
| PENDING_VERIFICATION -> RESOLVED | P97 timeout, no customer response | No confirmation or denial within P97; telemetry inconclusive | resolution_outcome = RESOLVED, verification_method = TIMEOUT_AUTO_RESOLVED, customer_verification_outcome = CUSTOMER_UNVERIFIED. |
| PENDING_VERIFICATION -> ESCALATED | Customer denies resolution | Customer denial received within P97 | Re-enters ESCALATED. escalation_tier incremented. Complaint resolution clock continues. Escalation intervention timer starts. |
| RESOLVED -> CLOSED | COMPLAINT_RESOLUTION_SIGNAL emitted successfully | Signal confirmed delivered to Quality OS | closed_timestamp recorded |
| ASSIGNED/ESCALATED -> RECLASSIFIED_TO_PLATFORM | CSP diagnoses router fault (Wiom-owned hardware). System confirms via device diagnostics, replacement confirmation, or system-verifiable signal. | Reclassification within P_SR_RECLASS_WINDOW from original ASSIGNED timestamp. CSP self-declaration alone is insufficient. | (1) COMPLAINT_RECLASSIFIED_TO_PLATFORM emitted. (2) CSP task closes as DIAGNOSED_NOT_CSP. (3) Platform task opens for device replacement/repair. (4) Quality OS correction: same-window -> remove from CSP set; window closed -> credit in next window (forward-effective per DA-08). |
| ASSIGNED -> UNRESOLVABLE | Explicit unresolvable condition triggered | unresolvable_reason condition met | COMPLAINT_RESOLUTION_SIGNAL emitted with resolution_outcome = UNRESOLVABLE + unresolvable_reason |
| ESCALATED -> UNRESOLVABLE | Escalation count exhausted | escalation_count >= P95 | COMPLAINT_RESOLUTION_SIGNAL emitted, unresolvable_reason = MAX_ESCALATION_REACHED |
| PENDING_VERIFICATION -> UNRESOLVABLE | Connection deactivated during verification | CL_CONNECTION_DEACTIVATED received | COMPLAINT_RESOLUTION_SIGNAL emitted, unresolvable_reason = CONNECTION_INACTIVE |
| INTAKE -> UNRESOLVABLE | Connection deactivated before classification | CL_CONNECTION_DEACTIVATED received while in INTAKE | COMPLAINT_RESOLUTION_SIGNAL emitted, unresolvable_reason = CONNECTION_INACTIVE |

**Reopening rule:** When a customer reports the same issue after complaint closure:
- **Within P_SR_REOPEN_WINDOW** (from resolution timestamp) for same connection_id + same primary_class:
  - Attach to original complaint lineage. Same complaint_id (or linked via lineage_id).
  - No fresh SLA baseline. Resolution clock resumes from original intake.
  - Counts as failed/unstable resolution, not a new complaint.
  - is_reopen = true. reopen_count incremented.
  - **Similarity criteria (deterministic, not discretionary):** Same connection_id AND same primary_class AND (same secondary_subtype OR same CAEO access context at time of complaint). All three must match. If primary_class differs, it is a new complaint regardless of window.
- **Outside P_SR_REOPEN_WINDOW:**
  - New complaint. New SLA clock. Independent.

**Resolution vs escalation precedence:** When TASK_RESOLUTION_SUBMITTED and ESCALATION_TIMER_FIRED occur at the same timestamp (within P_SR_TIE_WINDOW) for the same complaint_id:
- Resolution processed BEFORE escalation. Resolution wins.
- Escalation suppressed if complaint_state is in {RESOLVED_PENDING_VERIFICATION, RESOLVED} at evaluation time.
- If escalation processed first due to delivery order, resolution must override. Provisional escalation side-effects reverted.
- Consistent with CL OS §7.5 precedence model.

---

## §5 Parameters & Thresholds (SPR-Registered)

All parameters must be registered in SPR before backend service build begins. No parameter is hardcoded.

**Threshold comparator policy (BDN-GLOBAL-01):** All SR OS thresholds default to inclusive at the compliance boundary. Resolution at exactly P91/P92 is within SLA (<=). Any exception must be explicitly declared. P_SR_TIE_WINDOW is evaluated as: timestamp difference <= P_SR_TIE_WINDOW.

| Parameter ID | Name | Description | Tier | Default |
|---|---|---|---|---|
| **P89** | classification_timeout | Maximum time allowed for classification engine to classify a complaint after intake | Operational | 5 minutes |
| **P90** | task_creation_timeout | Maximum time between CLASSIFIED and ASSIGNED | Operational | 10 minutes |
| **P91** | resolution_sla_window_standard | Time allowed for executor to resolve SERVICE_ISSUE or SYSTEM_ANOMALY from ASSIGNED before Tier 1 escalation | Calibration | 4 hours |
| **P92** | resolution_sla_window_installation | Time allowed for executor to resolve INSTALLATION_DEFECT from ASSIGNED before Tier 1 escalation | Calibration | 24 hours |
| **P93** | escalation_intervention_window | Time allowed per escalation tier before next tier triggers | Calibration | 2 hours |
| **P94** | intake_dedup_window | Time window within which duplicate complaint submissions from same customer on same connection_id AND same primary_class AND same secondary_subtype are collapsed | Operational | 15 minutes |
| **P95** | max_escalation_count | Maximum escalation tiers before UNRESOLVABLE | Calibration | 2 |
| **P96** | customer_communication_delay | Minimum delay between system-triggered customer status communications | Operational | 30 minutes |
| **P97** | customer_verification_timeout | Time window within which customer must confirm or deny resolution before auto-RESOLVED with CUSTOMER_UNVERIFIED flag | Calibration | 2 hours |
| **P98** | telemetry_confirmation_window | Time window within which system telemetry must confirm active data flow on connection_id after executor resolution confirmation. If telemetry is inconclusive within this window, customer verification prompt is sent. | Operational | 15 minutes |
| **P99** | max_contact_attempts | Maximum attempts to contact customer for verification before UNRESOLVABLE with unresolvable_reason = CUSTOMER_UNREACHABLE | Calibration | 3 |
| **P100** | max_routing_retry_attempts | Maximum routing retry attempts before escalating a routing failure to ESCALATED state | Operational | 3 |
| **P_SR_TIE_WINDOW** | tie_break_window | Maximum timestamp difference treated as simultaneous for resolution vs escalation | Operational | <= 1 second |
| **P_SR_RECLASS_WINDOW** | reclassification_window | Maximum time from ASSIGNED for reclassification from SERVICE_ISSUE to SYSTEM_ANOMALY (router fault). After expiry, attribution is final. | Operational | 24-48 hours |
| **P_SR_REOPEN_WINDOW** | reopen_lineage_window | Time from resolution timestamp within which a repeat report on same connection + same primary class is treated as a reopen (not new complaint) | Operational | 24 hours (max 48h) |
| **P_SR_RESPONSE_WINDOW** | first_response_sla | Time from ASSIGNED for CSP to perform any logged action (accept/ack/start/contact). Not resolution — liveness. | Operational | 20-30 minutes |
| **P_SR_ESCALATION_WINDOW** | escalation_handoff_window | Time after FIRST_RESPONSE_MISSED before auto-reassignment or platform takeover | Operational | 20-30 minutes |
| **P_SR_MAX_HANDOFF_COUNT** | max_auto_reassignment_attempts | Maximum auto-reassignment attempts before platform takeover is mandatory | Operational | 2 |

**Note on P91/P92:** Resolution SLA window differs by primary class. SERVICE_ISSUE and SYSTEM_ANOMALY share the same window. INSTALLATION_DEFECT has a longer window reflecting physical site visit scheduling. Both are Calibration-tier.

**Note on P94:** Dedup applies only to identical primary_class + secondary_subtype + connection_id. Different primary_class or different secondary_subtype on the same connection always creates a new record — preserving complaint intensity signal. "Slow internet" and "intermittent drops" on the same connection are two separate complaints.

**Note on verification sequence:** Verification is sequential. P98 governs the telemetry check window (Step 1). P97 governs the customer verification window (Step 2). Step 2 only begins if Step 1 is inconclusive. Both P98 and P97 run to completion within their own windows — they do not overlap.

---

## §6 Wave Assignment & Dependencies

### 6.1 Wave Assignment

**Wave 3.** This OS depends on CL OS, D&A OS, Quality OS, and Enforcement OS — all Wave 1/2 locked OSes. It cannot be fully built until those services are operational. However, drafting and consultant review run in parallel with Wave 1/2 build (Tier 1 in the master plan). Backend service build begins after Gate 1 (backbone operational) and after this OS is locked.

### 6.2 Upstream Dependencies & Context

| Dependency | What this OS needs from it |
|---|---|
| **CL OS v1.1** | connection_id, connection state (ACTIVE/PAUSED/DEACTIVATED) for routing decisions and UNRESOLVABLE trigger |
| **D&A OS v1.2** | Indirect context only. SRS reads csp_id from CLS connection record (populated after D&A OS emits ALLOCATION_ACCEPTED). SRS does not query D&A OS directly. OI-SR-02 closed on this basis. |
| **Quality OS v1.7** | Service Resolution domain — consumes COMPLAINT_RESOLUTION_SIGNAL |
| **Enforcement OS v1.5** | This OS does not depend on Enforcement OS directly — but resolution signals feed Enforcement pattern detection |
| **CAEO v1.0** | CAEO_ACCESS_STATE_CHANGED — resolved customer access state (ENABLED/BLOCKED/BLOCKED_BY_SUPPLY). Mandatory classification input — informs complaint context. SR OS classification engine retains sole authority over final categorization. |

### 6.3 Downstream Consumers

| Consumer | What it receives |
|---|---|
| **Quality OS v1.7** | COMPLAINT_RESOLUTION_SIGNAL per closed complaint |
| **CL OS v1.1** | RESTORATION_TASK_CREATED (signals that a restore task exists for this connection) |
| **D&A OS v1.2** | COMPLAINT_TASK_ASSIGNED (signals that a CSP has a complaint task — affects routing load) |

### 6.4 Non-Dependencies (explicit)

- This OS does NOT depend on Compensation OS — resolution does not affect CSP compensation directly. Quality OS mediates.
- This OS does NOT depend on Payment OS.
- This OS does NOT depend on Exit OS — but receives CL_CONNECTION_DEACTIVATED as an UNRESOLVABLE trigger.

---

## §7 Interface Contract

### 7.1 Inbound Events (what this OS consumes)

| Event | Source | Purpose |
|---|---|---|
| `COMPLAINT_SUBMITTED` | Customer App | Customer-reported complaint intake |
| `COMPLAINT_LOGGED_BY_OPS` | Admin interface | Call center / social / field escalation intake |
| `TELEMETRY_ANOMALY_DETECTED` | System telemetry pipeline | System-detected anomaly intake |
| `RESTORATION_CONFIRMED` | CSP App | Executor confirmation that service is restored |
| `CL_CONNECTION_DEACTIVATED` | CL OS | Triggers UNRESOLVABLE for open complaints on that connection |
| `ALLOCATION_UPDATED` | D&A OS | CSP reassignment — used to update task routing if CSP changes |
| `CAEO_ACCESS_STATE_CHANGED` | CAES | Resolved customer access state for the connection. Consumed as mandatory classification context — not sole classifier. |

### 7.2 Outbound Events (what this OS emits)

All outbound events are canonical Facts emitted to the event bus per ESR. New events to be registered in ESR v2.4.

| Event | Consumer | Trigger | Payload (key fields) |
|---|---|---|---|
| `COMPLAINT_RECEIVED` | RMS, Ops dashboard | INTAKE state entered | complaint_id, connection_id, zone_id, channel, received_at, customer_id. partition_key = connection_id |
| `COMPLAINT_CLASSIFIED` | RMS | CLASSIFIED state entered | complaint_id, connection_id, primary_class, secondary_subtype, classified_at. partition_key = connection_id. Note: Enforcement OS is NOT a direct consumer of this event. Enforcement acts only on patterns via Quality OS — not on individual classification events. |
| `COMPLAINT_TASK_CREATED` | projection layer (non-required) — v1 only. **AMD-SR-03:** CL OS and D&A OS are NOT v1 consumers — neither OS has a defined v1 inbound contract for this event. Semantic split into RESTORATION_TASK_CREATED (for CL OS) + COMPLAINT_TASK_ASSIGNED (for D&A OS) deferred to v2. **Event name COMPLAINT_TASK_CREATED is preserved for ESR compatibility. It corresponds to the ASSIGNED state transition. No event rename required.** partition_key = connection_id | complaint_id, task_id, task_type, executor_type, executor_id, created_at |
| `COMPLAINT_ESCALATED` | RMS, Ops | ESCALATED state entered | complaint_id, connection_id, task_id, escalation_tier, escalated_at, reason. partition_key = connection_id |
| `COMPLAINT_RESOLVED` | RMS | RESOLVED state entered | complaint_id, connection_id, task_id, resolved_at, verification_method. partition_key = connection_id |
| `COMPLAINT_RESOLUTION_SIGNAL` | Quality OS | CLOSED or UNRESOLVABLE state entered. partition_key = connection_id | complaint_id, connection_id, csp_id, primary_class, secondary_subtype, resolution_outcome, unresolvable_reason, verification_method, complaint_resolution_minutes, verification_latency_minutes, escalation_count, intake_channel, executor_type, classified_at, resolved_at, closed_at, lineage_id, is_reopen, reopen_count |
| `COMPLAINT_RECLASSIFIED_TO_PLATFORM` | Quality OS | Complaint reclassified from CSP-attributed to platform-owned after router fault diagnosis | complaint_id, previous_class, new_class=SYSTEM_ANOMALY, executor_type=PLATFORM, reason=ROUTER_FAULT_CONFIRMED |
| `FIRST_RESPONSE_MISSED` | Quality OS only (advisory pattern signal). **AMD-SR-01:** Enforcement OS is NOT a consumer of this event per INV-SR-18. The only valid path from SRS to Enforcement OS is: COMPLAINT_RESOLUTION_SIGNAL → Quality OS pattern detection → Enforcement OS. A single FIRST_RESPONSE_MISSED is not an enforcement trigger — repeated misses build a non-response pattern evaluated by Quality OS. | CSP did not respond within P_SR_RESPONSE_WINDOW | complaint_id, csp_id, elapsed_time |
| `TASK_AUTO_REASSIGNED` | RMS, Ops | Complaint task reassigned from non-responsive CSP to next eligible CSP or platform | complaint_id, original_csp_id, new_executor_id, reason=NON_RESPONSIVE |
| `PLATFORM_TAKEOVER_INITIATED` | RMS, Ops | No alternate CSP available. Platform executor takes ownership. | complaint_id, original_csp_id |
| `SRS_HEALTHY_WINDOW_CONFIRMED` | Quality OS (SR domain pipeline health gate). **AMD-SR-02:** Health confirmation event emitted by SRS at the close of each evaluation window. entity_scope = system; partition_key = event_id. | SRS pipeline health evaluation window closes. | window_start (ISO-8601 UTC), window_end (ISO-8601 UTC), healthy (Boolean), confirmation_method (String) |
| `RESTORATION_TASK_CREATED` | **(v2 — not in scope for v1 build)** CL OS. Deferred — CL OS has not defined v1 inbound contract. Will replace the CL OS consumer path for COMPLAINT_TASK_CREATED in v2. | — | — |
| `COMPLAINT_TASK_ASSIGNED` | **(v2 — not in scope for v1 build)** D&A OS. Deferred — D&A OS has not defined v1 inbound contract. Will replace the D&A OS consumer path for COMPLAINT_TASK_CREATED in v2. | — | — |

**Partition key rule:** All complaint events use partition_key = connection_id. This ensures lifecycle ordering — all events for a given complaint are ordered within the same partition. Consistent with Architecture Reference v1.1.4 EC-06 and the Trigger Ownership Rule.

**Service name:** The Support & Resolution Service is abbreviated **SRS** to avoid naming collision with CLS (Connection Lifecycle Service).

**Event naming:** Canonical complaint events are emitted by SRS. Event names retain the COMPLAINT_* prefix for ESR continuity. Engineers must not infer service ownership from the COMPLAINT_* prefix alone — SRS is the sole authoritative emitter of all events in §7.2.

**Entity key clarification:** complaint_id uniquely identifies a complaint. connection_id is the event ordering key (partition key). These are distinct identifiers serving different purposes — complaint_id for record identity, connection_id for lifecycle ordering on the event bus.

### 7.3 COMPLAINT_RESOLUTION_SIGNAL — Authoritative Schema

This is the terminal output of this OS and the primary input to Quality OS Service Resolution domain. Schema is locked — no field may be added or removed without an OS amendment.

**Emitter:** SRS (Support & Resolution Service) — sole authoritative emitter.
**partition_key:** connection_id — event ordering is per connection lifecycle.
**entity_scope:** complaint (complaint_id is the record identifier; connection_id is the ordering key).

```
COMPLAINT_RESOLUTION_SIGNAL {
  complaint_id:                UUID    // canonical complaint identifier
  connection_id:               UUID    // connection the complaint pertains to
  zone_id:                     UUID    // zone of the connection — required for SYSTEM_ANOMALY override audit
  csp_id:                      UUID    // CSP assigned at time of resolution (null if platform-resolved)
  primary_class:               ENUM    // SERVICE_ISSUE | INSTALLATION_DEFECT | SYSTEM_ANOMALY
  secondary_subtype:           STRING  // from governed registry
  resolution_outcome:          ENUM    // RESOLVED | UNRESOLVABLE
  unresolvable_reason:         ENUM    // CUSTOMER_UNREACHABLE | CONNECTION_INACTIVE | INFRASTRUCTURE_UNAVAILABLE | MAX_ESCALATION_REACHED | null if RESOLVED
  verification_method:         ENUM    // SYSTEM_VERIFIED | CUSTOMER_CONFIRMED | TIMEOUT_AUTO_RESOLVED | null if UNRESOLVABLE
  customer_verification_outcome: ENUM  // CUSTOMER_CONFIRMED | CUSTOMER_DENIED | CUSTOMER_UNVERIFIED | NOT_REQUIRED | null if UNRESOLVABLE
  complaint_resolution_minutes: INTEGER // INTAKE timestamp to RESOLVED timestamp — continuous clock, never reset
  escalation_count:            INTEGER // number of escalation tiers triggered
  verification_latency_minutes: INTEGER // verification_started_at to verified_at — for Quality OS analytics
  intake_channel:              ENUM    // CUSTOMER_APP | CALL_CENTER | TELEMETRY | SOCIAL | FIELD
  executor_type:               ENUM    // CSP | PLATFORM
  classified_at:               ISO8601
  resolved_at:                 ISO8601 // null if UNRESOLVABLE and never resolved
  closed_at:                   ISO8601
  lineage_id:                  STRING  // root complaint_id if this is a reopened complaint (nullable)
  is_reopen:                   BOOLEAN // true if complaint was reopened within P_SR_REOPEN_WINDOW
  reopen_count:                INTEGER // number of reopens in this lineage
}
```

**Quality OS policy note (v1):** All RESOLVED outcomes are treated equally by Quality OS in v1 regardless of verification_method. verification_method is preserved in the signal for analytics and future policy evolution. Quality OS may differentiate SYSTEM_VERIFIED vs TIMEOUT_AUTO_RESOLVED in a future amendment — that is Quality OS policy, not defined here.

Quality OS consumes reopen_count as repeat failure signal in SERVICE_RESOLUTION domain.

### 7.4 Classification Engine — Governed Rules

**Three-layer classification model:** The classification engine operates across three layers: raw input (customer-reported or system-detected problem), primary classification (OS taxonomy — determines which OS path applies), and secondary subtype (diagnostic registry — determines how the complaint is handled within that path).

#### Layer 1 — Problem Type (Intake Layer)

The first layer respects the customer mental model. Problem type is what the customer reports or what telemetry detects — expressed in plain language.

| Problem Type (intake) | Primary Class | Notes |
|---|---|---|
| No internet | SERVICE_ISSUE | |
| Slow internet | SERVICE_ISSUE | |
| Intermittent drops | SERVICE_ISSUE | |
| Frequent disconnection | SERVICE_ISSUE | |
| Incomplete installation | INSTALLATION_DEFECT | |
| Poor signal after installation | INSTALLATION_DEFECT | |
| Telemetry threshold breach | SYSTEM_ANOMALY | System-detected — no customer report required |
| Network outage detected | SYSTEM_ANOMALY | System-detected — no customer report required |
| Plan change request | REQUEST | -> REDIRECTED to Request Handling flow |
| Shifting request | REQUEST | -> REDIRECTED to Request Handling flow |
| Name / account update | REQUEST | -> REDIRECTED to Request Handling flow |

#### Layer 2 — Primary Classification (OS Invariant)

Raw input -> Primary class mapping is OS-defined. No engineering discretion.

| Primary Class | Allowed Response Families |
|---|---|
| SERVICE_ISSUE | RESTORE, DIAGNOSTIC_CHECK |
| INSTALLATION_DEFECT | INSTALLATION_REVIEW |
| SYSTEM_ANOMALY | RESTORE, DIAGNOSTIC_CHECK |
| REQUEST | REDIRECTED — no task created. REQUEST is not a complaint class; it is an intake routing label used only to redirect records to Request Handling flow. |

**Invariant:** No primary class may produce a response family not listed above without an OS amendment.

#### Layer 3 — Secondary Subtype Registry (Governed Registry — Extensible)

Secondary subtypes are maintained in a governed registry. Adding a new subtype requires registry update + product sign-off. It does not require an OS amendment.

| Primary Class | Secondary Subtypes (v0.3) |
|---|---|
| SERVICE_ISSUE | NO_INTERNET, SLOW_INTERNET, INTERMITTENT_DROPS, FREQUENT_DISCONNECTION, DROPS_IN_SPECIFIC_AREA |
| INSTALLATION_DEFECT | INCOMPLETE_INSTALLATION, POOR_SIGNAL_QUALITY, DEVICE_NOT_CONFIGURED, CABLE_ISSUE |
| SYSTEM_ANOMALY | NETWORK_OUTAGE, TELEMETRY_THRESHOLD_BREACH, PLATFORM_DEGRADATION |

**CAEO access state as classification context:** SR OS receives CAEO_ACCESS_STATE_CHANGED for every connection with an active complaint or new intake. CAEO state informs classification but does not solely determine it:
- CAEO = BLOCKED: complaint context shifts to recharge-domain. "No internet" from a BLOCKED customer is likely a recharge issue, not a service issue. Classification engine may route to REDIRECTED (recharge prompt) instead of SERVICE_ISSUE.
- CAEO = BLOCKED_BY_SUPPLY: complaint context shifts to supply-domain. "No internet" is expected (supply down). Classification engine may suppress CSP task creation.
- CAEO = ENABLED: normal service-domain classification. Complaint is about service quality on a working connection.

**Authority preserved:** SR OS classification engine retains sole authority over final complaint category. CAEO state is one input among several (complaint content, customer-reported symptoms, telemetry signals). CAEO does not override classification.

**Post-diagnosis reclassification:** Classification is deterministic at intake (INV-SR-02). However, ground truth discovered at diagnosis may require reclassification. Reclassification is allowed ONLY for:
- Router fault (Wiom-owned hardware) confirmed by device diagnostics, replacement confirmation, or system-verifiable signal.
- Within P_SR_RECLASS_WINDOW.
- CSP cannot self-declare without evidence.

Reclassification does not violate INV-SR-02 — deterministic classification applies at intake time with available information. Reclassification is a correction when new information (diagnosis) becomes available, not discretionary re-classification.

**Reclassification pattern tracking:**
- High reclassification rate per zone: device quality signal to ops (potential hardware batch issue).
- High reclassification rate per CSP: potential gaming signal to Enforcement (CSP blaming router for own failures).

### 7.5 Complaint-to-Task Translation Rules (OS Invariant)

Translation determines what the system does with a classified complaint. Classification determines what the complaint is. These are separate operations.

#### Default Executor Assignment

| Primary Class | Default Executor |
|---|---|
| SERVICE_ISSUE | CSP |
| INSTALLATION_DEFECT | CSP — always. No override. |
| SYSTEM_ANOMALY | Platform — always. No override. |

#### Zone-Level Override Rule (Translation Layer)

If a SYSTEM_ANOMALY is active on the same zone_id as a SERVICE_ISSUE complaint, the Translation Engine routes the SERVICE_ISSUE to Platform executor, not CSP.

```
SERVICE_ISSUE + active SYSTEM_ANOMALY on same zone_id -> PLATFORM executor
```

**Rationale:** CSP cannot resolve a platform-side outage. Routing a SERVICE_ISSUE to CSP when a zone-wide SYSTEM_ANOMALY is active would create a task CSP cannot complete — corrupting Quality OS measurement and penalising CSP for a platform failure.

**This is translation logic, not classification logic.** Classification identifies the complaint as SERVICE_ISSUE. Translation decides the executor based on current zone state.

#### Request Redirect Rule (OS Invariant)

If a complaint enters any intake channel and is classified as REQUEST at Layer 2, the Translation Engine does not create a task. The complaint record is closed with outcome = REDIRECTED and handed to the Request Handling flow (RH-SPEC-01). No COMPLAINT_RESOLUTION_SIGNAL is emitted for REDIRECTED complaints.

```
primary_class = REQUEST
-> complaint record closed with outcome = REDIRECTED
-> redirect payload sent to Request Handling flow
-> no task created
-> no COMPLAINT_RESOLUTION_SIGNAL emitted
```

**Rationale:** Without this explicit rule, REQUEST-classified complaints stall in CLASSIFIED state indefinitely — no allowed response family exists, no task can be created, and the complaint record remains open.

**Platform executor = Wiom Network Operations Layer.**

In v0.5, the Platform executor is the Wiom Network Operations Layer. This maps to: Network Operations Centre (NOC), router management system, or Wiom infrastructure team — as determined by OI-SR-05. The OS defines the executor type; the operational routing within the Platform executor domain is an implementation decision.

**Platform executor is not a CSP.** Platform executor tasks do not enter the CSP App. They enter the Wiom internal operations interface.

### 7.6 Escalation Rules (OS Invariant)

Escalation is system-triggered. No human may trigger escalation manually. No human may suppress escalation.

**Escalation model:** A complaint is tied to a specific connection_id with a serving CSP assigned by D&A OS. Escalation does not reassign the complaint to a different CSP — another CSP cannot repair infrastructure owned by the first CSP, and reassignment would violate P7 (No Territory Entitlement) and CSP service ownership boundaries. Escalation escalates within the serving CSP's accountability chain first, then to platform.

| Escalation tier | Trigger | Action |
|---|---|---|
| Tier 0 (first response) | P_SR_RESPONSE_WINDOW elapsed without any logged action from assigned CSP | Emit FIRST_RESPONSE_MISSED. escalation_count += 1. State -> ESCALATED. |
| Tier 1 | P91/P92 elapsed without RESOLVED | Supervisor intervention within same CSP. CSP supervisor notified via system alert. Task remains assigned to same CSP. Timer resets per P93. |
| Tier 2 | P93 elapsed after Tier 1 without RESOLVED | Platform executor (Wiom Network Operations Layer) takes ownership. CSP task explicitly closed (status = CLOSED_BY_ESCALATION). New platform task created and assigned to Platform executor (Wiom NOL). |
| Auto-handoff | P_SR_RESPONSE_WINDOW + P_SR_ESCALATION_WINDOW elapsed without action after escalation | If alternate CSP exists: TASK_AUTO_REASSIGNED (new CSP, fresh response SLA). If no alternate: PLATFORM_TAKEOVER_INITIATED. Original CSP keeps the miss. |
| UNRESOLVABLE | P95 escalation count reached, or explicit UNRESOLVABLE condition triggered | COMPLAINT_RESOLUTION_SIGNAL emitted with resolution_outcome = UNRESOLVABLE + unresolvable_reason. No further escalation. |

**Reassignment rules:**
- Reassignment resets response SLA for the new CSP. New CSP gets fresh P_SR_RESPONSE_WINDOW.
- Original CSP keeps the FIRST_RESPONSE_MISSED. It feeds Quality OS permanently.
- Single owner at a time. Clean transfer on reassignment — no parallel ownership.
- **Reassignment loop cap:** Auto-reassignment attempts are bounded by P_SR_MAX_HANDOFF_COUNT (default: 2) or availability exhaustion, whichever comes first. After max handoffs without response, PLATFORM_TAKEOVER_INITIATED is mandatory. No infinite ping-pong between weak CSPs.
- **FIRST_RESPONSE_MISSED is a pattern signal, not a single-event punishment.** Quality OS evaluates repeated misses as a non-response pattern and feeds that pattern to Enforcement OS. Enforcement OS does NOT subscribe to FIRST_RESPONSE_MISSED directly — per INV-SR-18 (AMD-SR-01). A single miss does not trigger enforcement consequences.
- Notification cadence (nudges, push, SMS before escalation) is execution-layer UX (BSN-12), not OS governance.

#### UNRESOLVABLE Categories (OS Invariant)

UNRESOLVABLE is not a catch-all. Each UNRESOLVABLE complaint must carry an explicit reason. This preserves truth for Quality OS downstream analysis.

| unresolvable_reason | Condition |
|---|---|
| `CUSTOMER_UNREACHABLE` | Executor cannot reach customer for access or confirmation after P99 attempts (SR_max_contact_attempts) |
| `CONNECTION_INACTIVE` | CL_CONNECTION_DEACTIVATED received for connection_id before resolution |
| `INFRASTRUCTURE_UNAVAILABLE` | Physical infrastructure destroyed or inaccessible — confirmed by platform executor |
| `MAX_ESCALATION_REACHED` | P95 escalation count exhausted with no resolution |

### 7.7 Customer Verification Model

Resolution verification is sequential. Telemetry check runs first. Customer verification prompt is only sent if telemetry is inconclusive. This design eliminates race conditions between verification paths.

```
Executor confirms resolution -> PENDING_VERIFICATION

Step 1 — Telemetry check (P98 window):
  System queries telemetry for ACTIVE_DATA_FLOW(connection_id).
  Signal: ACTIVE_DATA_FLOW(connection_id) — confirms active data flow on the connection.
  If confirmed within P98 -> RESOLVED (SYSTEM_VERIFIED). Stop. Customer prompt not sent.
  If inconclusive within P98 -> proceed to Step 2.

Step 2 — Customer verification prompt sent (P97 window):
  Customer confirms -> RESOLVED (CUSTOMER_CONFIRMED).
  Customer denies -> re-escalates to ESCALATED. Complaint resolution clock continues.
  No response within P97 -> RESOLVED (TIMEOUT_AUTO_RESOLVED, CUSTOMER_UNVERIFIED).
```

**Key principles:**
- Sequential, not parallel. Step 2 only begins if Step 1 is inconclusive.
- TIMEOUT_AUTO_RESOLVED is a valid RESOLVED outcome — flagged for analytics, treated equally by Quality OS in v1.
- No race conditions — only one verification path is active at any time.

**Dependency:** Step 1 requires telemetry queryable per connection_id (SA-SR-06). If unavailable in v1, Step 1 always returns inconclusive — Step 2 governs entirely.

### 7.8 Customer Communication States

Customer communication is system-triggered at defined state transitions. No human triggers customer communication.

| Trigger | Customer communication |
|---|---|
| INTAKE -> CLASSIFIED | "We've received your complaint and are working on it." |
| CLASSIFIED -> ASSIGNED | "A technician has been assigned and will resolve your issue." |
| ASSIGNED -> ESCALATED | "We're giving your case priority attention." |
| -> PENDING_VERIFICATION (telemetry inconclusive) | "Your technician has marked this resolved. Did that fix the issue? [Yes / No]" |
| PENDING_VERIFICATION -> RESOLVED (any method) | "Your service issue has been resolved. Contact us if the problem persists." |
| -> UNRESOLVABLE | "We were unable to resolve your issue. A Wiom team member will contact you." |
| -> REDIRECTED | "Your request has been received and is being processed separately." |

Communication content is configurable by product. Trigger events are OS-defined.

---

## §8 Invariants

### Core Invariants

| ID | Invariant | Rationale |
|---|---|---|
| **INV-SR-01** | Every complaint that enters any intake channel must enter the classification pipeline. No channel bypasses classification. | Service truth completeness — if a channel bypasses classification, complaints disappear from the measurement baseline. |
| **INV-SR-02** | Classification is deterministic. Identical raw input always produces identical primary class. No human triage discretion. | Consistency of measurement baseline — human discretion produces inconsistent classification and corrupts Quality OS signals. |
| **INV-SR-03** | Every classified complaint produces exactly one output — a task (for CSP or platform) or an informational resolution. No complaint is silently dropped. | Completeness — silent drops are invisible failures. Every complaint must have a governed outcome. |
| **INV-SR-04** | Every closed or unresolvable complaint emits exactly one COMPLAINT_RESOLUTION_SIGNAL to Quality OS. No complaint closes without emitting a signal. | Quality OS depends on signal completeness. A missing signal is equivalent to a resolved complaint — it distorts Service Resolution domain measurement. |
| **INV-SR-05** | Engineering may configure within an OS-allowed response family. Engineering may not change the response family itself without OS amendment. | Prevents discretion leaks at the engineering layer. The allowed response family is the OS boundary — engineering operates inside it. |
| **INV-SR-06** | Escalation is system-triggered only. No human may trigger or suppress escalation. | Pattern-Based Enforcement (P6) requires that escalation triggers are objective. Human-triggered escalation introduces subjectivity. |
| **INV-SR-07** | Executor assignment is deterministic. Identical primary class + secondary subtype + zone state always produces identical executor type. No human assignment discretion. | Consistency — human assignment produces CSP disputes about responsibility and corrupts Quality OS executor-level measurement. |
| **INV-SR-08** | A SYSTEM_ANOMALY active on a zone overrides SERVICE_ISSUE executor assignment to Platform for all complaints on connections in that zone. This override is applied in the Translation Engine — not in classification. Zone_id must be present on every complaint record and resolution signal. | Protects CSP Quality OS score from events outside CSP control. Zone_id in signal enables Quality OS to verify the override applied correctly. |
| **INV-SR-09** | Every complaint record preserves its intake channel. Classification normalises complaints — it does not erase channel truth. | Channel truth is needed for root-cause analysis and intake channel quality measurement. |
| **INV-SR-10** | Complaint records are independent. Multiple complaints on the same connection are separate records. Complaint intensity (count) is preserved in the record set. | Option B — intensity preservation. Collapsing complaints hides pattern severity from Quality OS. |
| **INV-SR-11** | Within the dedup window (P94), duplicate submissions from the same customer on the same connection_id AND same primary_class AND same secondary_subtype are collapsed into a single record with submission_count incremented. Different primary_class or different secondary_subtype always creates a new record. After P94 elapses, a new record is created regardless. | Tighter dedup preserves intensity signal — "slow internet" and "intermittent drops" are structurally different complaints even on the same connection and must not be collapsed. |
| **INV-SR-12** | COMPLAINT_RESOLUTION_SIGNAL schema is locked. No field may be added or removed from the terminal signal without an OS amendment. | Quality OS contract integrity — Quality OS parses this signal. Silent schema changes break downstream measurement. |
| **INV-SR-13** | Complaints resolved by Platform executor must not affect CSP SLA score in Quality OS Service Resolution domain. executor_type = PLATFORM in the COMPLAINT_RESOLUTION_SIGNAL is the authoritative flag. Quality OS must exclude PLATFORM-resolved complaints from CSP-level SLA calculation. | Protects CSP economics from platform failures. A CSP cannot resolve a platform-side outage — penalising their SLA score for it violates P4 (Risk Centralization). |
| **INV-SR-14** | Problem type determines path. Executor domain determines owner. These are two separate classification layers and must never be conflated. | Prevents architectural drift — future engineers must not merge classification logic with executor assignment logic. |
| **INV-SR-15** | TIMEOUT_AUTO_RESOLVED resolutions are structurally valid RESOLVED outcomes. They are flagged with customer_verification_outcome = CUSTOMER_UNVERIFIED in the signal. Quality OS policy determines how to weight them in v1 — all RESOLVED outcomes are treated equally. This OS governs facts, not interpretations. | Keeps resolution policy in Quality OS where it belongs. |
| **INV-SR-16** | The complaint resolution clock starts at INTAKE and runs continuously to CLOSED or UNRESOLVABLE. It never resets on escalation or tier change. The escalation intervention timer (P93) is a separate per-tier operational clock. Engineering must implement these as two distinct timers. | A single resettable clock creates gaming risk — CSP supervisors could trigger escalation to reset SLA clock before window closes. Two clocks eliminate this. |
| **INV-SR-17** | REDIRECTED complaint records are retained in analytics. No COMPLAINT_RESOLUTION_SIGNAL is emitted. REDIRECTED records must not appear in Quality OS Service Resolution domain calculations. They are available for intake quality, request volume, and customer intent analysis only. | REDIRECTED records have analytical value without affecting service quality measurement. Discarding them loses intake truth. |
| **INV-SR-18** | Enforcement OS must not subscribe directly to any event emitted by this OS. Enforcement OS acts only on patterns detected by Quality OS. The only valid path from this OS to Enforcement OS is: COMPLAINT_RESOLUTION_SIGNAL -> Quality OS pattern detection -> Enforcement OS. Any direct subscription from Enforcement OS to complaint events bypasses pattern detection and violates P6 (Pattern-Based Enforcement). | UNRESOLVABLE outcomes, high escalation counts, and repeated complaints are signals — not enforcement triggers. Pattern detection belongs in Quality OS. |
| **INV-SR-19** | At the SLA boundary, resolution preempts escalation for the same complaint. Scheduling race conditions do not determine SLA outcome. Resolution at or before the deadline is within SLA (per BDN-GLOBAL-01: threshold comparators inclusive at compliance boundary). | Prevents false escalations caused by timing races. |
| **INV-SR-20** | Complaint reclassification from CSP-attributed to platform-owned requires system-verifiable evidence. CSP self-declaration alone is insufficient. Reclassification is time-bounded by P_SR_RECLASS_WINDOW — after expiry, attribution is final and immutable. | Prevents gaming of reclassification while protecting CSPs from genuine router faults. |
| **INV-SR-21** | Reopened complaints within P_SR_REOPEN_WINDOW are the same issue. No new SLA clock. After the window, they are new complaints. Reopens strengthen Quality/Enforcement signals as repeat failure patterns, not duplicate SLA counts. | Prevents SLA gaming through premature closure and re-intake. |
| **INV-SR-22** | Non-response to an assigned task triggers automated escalation within P_SR_RESPONSE_WINDOW. No manual calling. No indefinite ASSIGNED state. Every stage has a timer. System owns escalation. | Eliminates ghost assignments where CSP never acknowledges a task. |

---

## §9 Trade-offs

### 9.1 Independent Complaints vs. Complaint Collapsing

**Decision:** Independent complaints (Option B). Every complaint is a separate record.

**Trade-off accepted:** Noisier dataset. Multiple complaints on the same connection in the same period require Quality OS to reason about count, not just binary presence.

**Rationale:** The economic feedback loop requires intensity signal. A connection that generated five complaints in one week is a different quality signal than one that generated one. Collapsing them hides the difference. The dataset noise is manageable — the signal loss is not recoverable.

### 9.2 Multiple Intake Channels vs. Single Intake Surface

**Decision:** Multiple intake channels, unified classification pipeline.

**Trade-off accepted:** Intake channel quality varies. Call center logged entries may be less accurate than customer app entries. Channel is preserved in payload — Quality OS and analytics can reason about source quality.

**Rationale:** Channel consolidation is a product decision, not an OS invariant. Forcing all complaints through a single surface would block complaints that arise through legitimate channels (telemetry, field escalation). What must be unified is the classification pipeline — not the channel.

### 9.3 CSP Behaviour Complaints Excluded (v1)

**Decision:** CSP behaviour complaints excluded from v1 scope.

**Trade-off accepted:** CSP behaviour issues that present as customer-reported service complaints (e.g., CSP never showed up for installation) may be initially classified as INSTALLATION_DEFECT and routed to CSP — who is the subject of the complaint.

**Mitigation:** Escalation chain will surface these — a CSP who is the subject of a complaint is unlikely to resolve it. Platform ops receives the escalation. Enforcement OS acts on patterns. Full CSP behaviour complaint classification is a v2 item.

### 9.4 Resolution SLA Window Differentiation

**Decision:** Resolution SLA window (P91/P92) differs by primary class — SERVICE_ISSUE is shorter than INSTALLATION_DEFECT.

**Trade-off accepted:** Operational complexity — different timer logic per complaint type.

**Rationale:** Physical installation defects require scheduling a site visit, which takes longer than service restoration. Applying the same SLA window to both would produce false escalations on INSTALLATION_DEFECT cases.

### 9.5 Subtype Collapse Within Dedup Window

**Decision:** Within the dedup window (P94), subtypes under the same primary class collapse by design. Subtype detail is retained as metadata but does not create separate complaint records.

**What we choose:** Single-threaded complaint per (connection_id, primary_class) within P94 window.
**What we give up:** Subtype-level granularity within the dedup window.
**Why acceptable:** Avoids inflated ticket volume, fragmented ownership, and double-counting in Quality/Enforcement. SLA measurement operates on primary_class, not subtype.
**Guardrails:**
- Subtype change does NOT create new ticket within P94.
- Subtype update on existing ticket IS allowed (append-only metadata).
- Quality/Enforcement count one complaint per window, not multiple.
- Subtype distribution monitored via analytics outside SR SLA accounting.
**Flip trigger:** If >20% of complaints show subtype change within P94 window, dedup key may need refinement.

---

## §10 Structural Assumptions

| ID | Assumption | Risk if wrong | Mitigation |
|---|---|---|---|
| **SA-SR-01** | CSP App can receive complaint tasks and confirm resolution through the same task interface as installation tasks | If task interface is incompatible, CSP task routing breaks | Validate against CSP App design system before build spec lock |
| **SA-SR-02** | System telemetry pipeline can emit TELEMETRY_ANOMALY_DETECTED events in a format consumable by this OS's intake layer | If telemetry format is incompatible, SYSTEM_ANOMALY intake breaks | Engineering to validate telemetry event format against §7.1 before build |
| **SA-SR-03** | Quality OS Service Resolution domain is designed to consume COMPLAINT_RESOLUTION_SIGNAL as specified in §7.3 | If Quality OS expects a different signal format, measurement breaks | Quality OS v1.7 interface contract to be validated against §7.3 before lock |
| **SA-SR-04** | D&A OS can provide current CSP assignment for a connection_id at time of task creation | If CSP assignment is not queryable, task routing cannot identify the correct executor | D&A OS §7 interface contract to be checked before build spec |
| **SA-SR-05** | Platform-detected SYSTEM_ANOMALY events are reliable enough to use as executor override triggers | If telemetry produces false positives, SERVICE_ISSUE complaints are incorrectly routed to Platform executor | False positive rate to be monitored in beta. P94 dedup window reduces noise. |
| **SA-SR-06** | System telemetry is queryable per connection_id at resolution time — able to confirm active data flow within the P98 verification window | If telemetry cannot confirm at connection level, Step 1 always returns inconclusive — Step 2 (customer verification) governs entirely. SYSTEM_VERIFIED resolutions will be zero until telemetry capability is confirmed. | Engineering to validate telemetry query capability per connection_id before build spec lock. |
| **SA-SR-07** | SYSTEM_ANOMALY scope is zone-level in v1. Connection-level and city-level anomaly detection are out of scope. | If anomalies are detected at connection or city level in production, the zone-level override rule (§7.5) will not trigger for those cases. | Anomaly scope hierarchy (connection / zone / city) is a v2 item. Zone-level is sufficient for v1 given current telemetry infrastructure. |

---

## §11 Feedback Loops

### 11.1 Primary Feedback Loop — Service Resolution Truth

```
Customer reports service issue (or telemetry detects anomaly)
|
Support & Resolution OS classifies + creates task
|
CSP or Platform resolves
|
COMPLAINT_RESOLUTION_SIGNAL -> Quality OS
|
Quality OS updates Service Resolution domain score
|
Compensation OS adjusts bonus eligibility
|
D&A OS adjusts routing exposure
|
CSP economics reflect service resolution quality
```

**What this loop enables:** CSP earnings become a direct function of complaint resolution quality. The system can reward CSPs who resolve quickly and consistently — and reduce exposure for those who do not.

**What breaks the loop:** Any complaint that does not enter the classification pipeline, or that closes without emitting COMPLAINT_RESOLUTION_SIGNAL, produces a false baseline. Downstream compensation and routing decisions are calculated on incomplete truth.

### 11.2 Escalation Feedback Loop

```
Complaint not resolved within P91/P92
|
ESCALATED — escalation intervention triggered
  Tier 0: first response missed — FIRST_RESPONSE_MISSED emitted
  Tier 1: supervisor within same CSP
  Tier 2: platform takes ownership (if Tier 1 window exhausted)
  Auto-handoff: reassignment or platform takeover if non-responsive after escalation
|
If resolved after escalation ->
  PENDING_VERIFICATION -> RESOLVED
  COMPLAINT_RESOLUTION_SIGNAL with escalation_count > 0
|
Quality OS sees resolution_time and escalation_count
|
Enforcement OS pattern detection receives signal
|
Repeated high escalation_count is a pattern signal for capability intervention
```

**What this loop enables:** CSPs who consistently fail to resolve before escalation are identified through pattern detection, not through human judgment.

### 11.3 System Anomaly Detection Loop

```
Telemetry detects anomaly on zone
|
SYSTEM_ANOMALY complaint created automatically
|
Platform executor assigned
|
SERVICE_ISSUE complaints on same zone routed to Platform (INV-SR-08)
|
CSP Quality OS score protected from platform-caused issues
|
Platform resolves
|
COMPLAINT_RESOLUTION_SIGNAL with executor_type = PLATFORM
|
Quality OS excludes from CSP Service Resolution score
```

**What this loop enables:** CSP Quality OS scores are protected from events outside CSP control. Platform-caused outages do not penalise CSPs.

---

## §12 Failure Modes & Rollback

### 12.1 Classification Engine Failure

**Mode:** Classification engine fails to classify a complaint — times out or produces an invalid primary class.

**Detection:** complaint in INTAKE state for > P89 without transitioning to CLASSIFIED.

**Response:**
1. System alert to ops dashboard.
2. Complaint remains in INTAKE — does not silently close.
3. Ops may re-submit via admin interface. Classification rules apply — ops does not manually assign primary class.
4. If re-submission fails after 3 attempts, complaint is flagged as CLASSIFICATION_FAILED and queued for engineering investigation.

**Invariant preserved:** INV-SR-01 — complaint does not disappear. INV-SR-02 — ops cannot manually classify (classification engine must be repaired).

### 12.2 Task Routing Failure

**Mode:** Complaint is classified but no eligible executor is available — no CSP assigned to connection, or platform executor unreachable.

**Detection:** complaint in CLASSIFIED state for > P90 without transitioning to ASSIGNED.

**Response:**
1. System alert to ops dashboard.
2. For CSP routing failure: check D&A OS for current CSP assignment on connection_id. If unassigned, D&A OS must assign before task can be created.
3. For platform routing failure: retry with P100 max attempts (SR_max_routing_retry_attempts).
4. If routing fails after max attempts, complaint escalates directly to ESCALATED state with escalation_reason = ROUTING_FAILURE.

### 12.3 Resolution Signal Emission Failure

**Mode:** COMPLAINT_RESOLUTION_SIGNAL fails to emit to Quality OS — event bus unavailable or Quality OS consumer down.

**Detection:** Complaint in RESOLVED state with signal_emitted = false.

**Response:**
1. COMPLAINT_RESOLUTION_SIGNAL is queued in dead letter queue.
2. Retry on event bus recovery.
3. Signal is never dropped — Quality OS must receive signal for every CLOSED complaint.
4. complaint remains in RESOLVED state until signal confirmed delivered.

**Invariant preserved:** INV-SR-04 — every closed complaint emits exactly one signal.

### 12.4 Rollback

This OS manages complaint records. Rollback means:

- **Rollback is not permitted on CLOSED or UNRESOLVABLE complaints.** Signal has been emitted to Quality OS. Reversing the signal would corrupt Quality OS measurement baseline.
- **Rollback is permitted on ASSIGNED** if executor assignment was incorrect (wrong CSP assigned). Complaint returns to CLASSIFIED state. Translation engine re-runs. New task created.
- **Rollback reason must be logged** with ops_id, timestamp, and reason code. Rollback is an exception path — frequency is monitored. High rollback frequency is a signal that the translation engine rules need recalibration.

---

## §13 Version History & Change Log

| Version | Date | Status | Changes |
|---|---|---|---|
| v1.0 | March 15, 2026 | LOCKED | Initial locked release. 9 states, 18 invariants, 12 SPR parameters (P89-P100). Full 13-section OSTF. Three-layer classification model. Sequential verification (telemetry then customer). Dual clock model. 6 consultant review rounds. PENDING_VERIFICATION state. REQUEST redirect. SRS abbreviation. |
| v1.1 | March 19, 2026 | LOCKED | (1) Resolution precedence at SLA boundary per BDN-SR-01 -- INV-SR-19, P_SR_TIE_WINDOW added. (2) Subtype collapse documented as accepted trade-off per BDN-SR-02 -- §9.5 added. (3) Router fault reclassification per BDN-SR-03 -- T_RECLASS transition, RECLASSIFIED_TO_PLATFORM state, COMPLAINT_RECLASSIFIED_TO_PLATFORM event, P_SR_RECLASS_WINDOW, INV-SR-20. (4) Ticket reopening lineage per BDN-SR-04 -- reopen rule, P_SR_REOPEN_WINDOW, lineage fields on COMPLAINT_RESOLUTION_SIGNAL, INV-SR-21. (5) Auto-escalation per BDN-SR-05 -- Tier 0 first-response SLA, auto-handoff, FIRST_RESPONSE_MISSED / TASK_AUTO_REASSIGNED / PLATFORM_TAKEOVER_INITIATED events, P_SR_RESPONSE_WINDOW, P_SR_ESCALATION_WINDOW, P_SR_MAX_HANDOFF_COUNT, INV-SR-22. (6) CAEO classification input per OI-CAEO-02 -- CAEO_ACCESS_STATE_CHANGED as mandatory context, classification authority preserved. (7) Global threshold policy per BDN-GLOBAL-01. |
| v1.2 | March 23, 2026 | LOCKED | **(AMD-SR-01)** §7.2 FIRST_RESPONSE_MISSED: consumer corrected from "Quality OS, Enforcement" to "Quality OS only (advisory pattern signal)". Enforcement OS is NOT a direct consumer per INV-SR-18 — the only valid path from SRS to ES is COMPLAINT_RESOLUTION_SIGNAL → QS pattern detection → ES. §8.4 escalation reassignment note updated to remove direct Enforcement language. **(AMD-SR-02)** §7.2: SRS_HEALTHY_WINDOW_CONFIRMED added as v1 event — emitted at the close of each health evaluation window, consumer = Quality OS SR domain pipeline health gate, entity_scope = system, partition_key = event_id. RESTORATION_TASK_CREATED and COMPLAINT_TASK_ASSIGNED documented as v2-deferred events (CL OS and D&A OS inbound contracts not yet defined). **(AMD-SR-03)** §7.2 COMPLAINT_TASK_CREATED: consumers corrected from "CL OS, D&A OS, RMS" to "projection layer (non-required)". CL OS and D&A OS are not v1 consumers — their paths are replaced by v2-deferred events RESTORATION_TASK_CREATED and COMPLAINT_TASK_ASSIGNED respectively. |

---

### Open Items (v1.1)

**Lock blockers:**

| OI | Description | Owner |
|---|---|---|
| OI-SR-01 | **RESOLVED (March 23, 2026).** SD1 (Mukul) verified QS build spec §5 field-by-field. 3 missing fields (lineage_id, is_reopen, reopen_count) added to QS §5. All 8 COMPLAINT_RESOLUTION_SIGNAL fields confirmed. | CLOSED |
| OI-SR-10 | **RESOLVED (March 23, 2026).** All SRS events (including v1.2 events) registered in ESR v2.17 (LOCKED). AMD-SR-01 + AMD-SR-03 consumer corrections applied to ESR. | CLOSED |

**Build blockers:**

| OI | Description | Owner |
|---|---|---|
| OI-SR-03 | Validate CSP App task interface — complaint tasks receivable and confirmable through same interface as installation tasks | SD1 + App design lead |
| OI-SR-04 | Validate telemetry pipeline — TELEMETRY_ANOMALY_DETECTED format against §7.1 intake contract | Engineering + infra team |
| OI-SR-05 | Define platform executor operationally — Wiom Network Operations Layer: exact system, interface, receiver | Product lead |
| OI-SR-08 | Confirm telemetry queryable per connection_id (SA-SR-06). If unavailable in v1, Step 1 deferred — fallback must be explicit in build spec. | Engineering + infra team |
| OI-SR-09 | Confirm dual clock implementation — complaint_resolution_clock and escalation_intervention_timer as two distinct timer objects | SD1 |
| OI-SR-11 | Add SRS (Support & Resolution Service) as service 12 in engineering scaffold. Owns ComplaintStateStore. | SD1 |

**Post-lock tracked items:**

| OI | Description | Owner |
|---|---|---|
| OI-SR-02 | CLOSED — SRS reads csp_id from CLS connection record. D&A OS not required. | CLOSED |
| OI-SR-06 | CLOSED — SRS subscribes to existing RESTORATION_CONFIRMED event from bus. No new event. | CLOSED |
| OI-SR-07 | Define exact REQUEST redirect payload to Request Handling flow (RH-SPEC-01). RH-SPEC-01 confirmed in tracker. | Product lead |
| OI-SR-12 | Confirm CUSTOMER_COMPLAINT_VIEW and OPS_COMPLAINT_VIEW scope for v1 RMS. Required if customer app or ops dashboard surfaces complaint data. Decide before RMS build begins. | Product lead |
| OI-SR-13 | Confirm SRS abbreviation accepted across all engineering docs and scaffold. | SD1 |

---

*Support & Resolution OS v1.2 — LOCKED — March 23, 2026 — Wiom Internal*
