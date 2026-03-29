# Connection Lifecycle OS v1.3 (LOCKED)

**Wave:** 2
**Status:** LOCKED
**Lock Date:** March 23, 2026
**Depends On:** Quality OS v1.10, Compensation OS v1.9, Asset Custody OS v1.5, Exit OS v1.7, Demand & Allocation OS v1.4, Capacity & Coverage OS v1.4, SPR v1.17, RECHARGE_VALIDATOR (system surface, interim — emits CSP recharge lifecycle events), CAEO v1.0 (customer recharge authority — separate domain, not consumed by CL OS)
**Removed (v0.7):** Payment & Settlement OS (CSP payout, not recharge validity), Enforcement & FPV OS (CSP-level posture, not connection-level holds)
**Depended On By:** D&A OS, Compensation OS, Capacity OS, Exit OS, Data Access & Dashboard OS
**Architecture Reference:** Wiom System Architecture Reference v1.1 — this OS sits in the Authority Stack (L1), governs the horizontal execution pathways at the connection-object level.
**BDNs Applied (v1.2):** BDN-SYSTEM-01, BDN-CL-01, BDN-CL-02
**BDNs Applied (v1.3):** Step 1.5 Round 2 amendments

---

## S1 Objective

**What problem does this OS solve?**

Multiple locked OSes operate on the connection object, but no single OS defines what a connection is structurally — what states it can be in, what events move it between states, and what signals those transitions emit.

Demand & Allocation OS assumes connection states for routing. Compensation OS assumes recharge events against active connections for earnings. Exit OS assumes connection states for COVERAGE_STATE evaluation. Capacity OS calibrates against "active connections."

Without a canonical lifecycle authority, connection state becomes fragmented and inconsistently interpreted across OSes.

This OS establishes a single structural authority for the connection object.

**Note:** RWGKN is a prepaid, recharge-based product. Service availability is governed by recharge validity. When a recharge period expires without renewal, the connection enters PAUSED state. When the customer recharges again, service resumes. RECHARGE_VALIDATOR (named system surface) emits `RECHARGE_EXPIRED` and `RECHARGE_CONFIRMED` events. No customer-facing "pause feature" exists — PAUSED is a structural lifecycle state, not a product affordance.

**Recharge authority chain:** CL OS determines service eligibility (ACTIVE = eligible). RECHARGE_VALIDATOR validates recharge events against that eligibility and emits lifecycle events. Compensation OS computes entitlement from validated recharge events. These three layers are decoupled — Compensation never reads CL OS state directly.

**Terminological rule (BDN-SYSTEM-01, INV-CAEO-03):** Throughout this OS, `RECHARGE_EXPIRED` and `RECHARGE_CONFIRMED` refer exclusively to CSP ISP recharge events emitted by RECHARGE_VALIDATOR. These are unprefixed by convention — no `CSP_` prefix is needed because the CL OS predates the dual-recharge model and the unprefixed form is locked. Customer recharge events use the `CUSTOMER_RECHARGE_` prefix and are governed by CAEO v1.0 / CUSTOMER_RECHARGE_VALIDATOR. CL OS does not consume customer recharge events. Customer recharge has zero effect on connection lifecycle state.

**What output does it produce?**

1. **Connection State** — the canonical structural lifecycle state of each connection at any time
2. **Lifecycle Events** — the system-verifiable events that trigger state transitions
3. **Event Payloads** — standardized schemas consumed by D&A OS, Compensation OS, Exit OS, Capacity OS, Custody OS
4. **Transition Signals** — downstream signals emitted on each state change for adjacent OS consumption

**What principle governs it?**

The connection is the atomic economic unit of the system (Identity Layer). All structural operations — allocation, quality measurement, compensation, capacity, exit — act on connections. This OS is the sole authority for connection lifecycle state. Adjacent OSes consume connection state; none define it. State transitions are deterministic and governed only by system-verifiable events. Customer-level behavior (awareness, intent, churn, retention) belongs to the execution layer and is not governed by this OS.

**What it does NOT do:**

- Define customer behavioral states (DISCOVERED, INTERESTED, DORMANT, CHURNED — execution layer)
- Govern CRM workflows, funnel logic, or messaging sequences (execution layer)
- Manage retention, growth optimization, or recharge UX (execution layer)
- Determine allocation decisions (D&A OS consumes connection events)
- Evaluate quality (Quality OS operates on active connections)
- Calculate compensation (Compensation OS computes entitlement from recharge events, not from CL OS stock signals directly)

**One-line lock:**

*"There is exactly one place that defines what a connection is, what states it can be in, and what events move it between them — and nothing else."*

---

## S2 Scope & Boundary

### 2.1 In Scope — Connection Object Authority

This OS is the sole structural authority for the connection object. It governs:

- **Canonical state machine** — every state a connection can be in
- **Valid transitions** — which state changes are permitted and under what conditions
- **Event taxonomy** — the events that trigger transitions, with standardized payload schemas
- **Idempotency rules** — how duplicate or conflicting events are handled
- **Versioning** — how connection state changes are tracked and auditable
- **Signal emission** — what downstream signals are produced on each transition

### 2.2 The Connection Object

A connection is:
- A service instance attached to a physical location
- The atomic economic unit of the system (Identity Layer)
- Independently governed — each connection has its own lifecycle regardless of other connections at the same customer or location
- Identified by a unique `connection_id`
- Carries `customer_id` as a data attribute (not a governance relationship)

A connection is NOT:
- A customer (a customer may have multiple independent connections)
- A device (a device is attached to a connection; governed by Custody OS)
- A lead or prospect (pre-connection demand is execution-layer)
- A territory or zone (geographic truth is Capacity OS domain)

**Pre-request boundary:** The connection object is created only on `CONNECTION_REQUEST` event, after all execution-layer gates have been satisfied (e.g., booking fee verification, address validation). No pre-request state exists in CL OS. Stages before `CONNECTION_REQUEST` — discovery, booking, payment collection — are execution-layer concerns and do not produce structural connection objects.

### 2.3 Multi-Connection Model

Connections are independent objects. A customer having multiple connections does not create a parent-child governance relationship. Each connection object:

- Has its own lifecycle state, independent of other connections for the same customer
- Transitions independently based on its own events
- Is counted independently for stock, compensation, capacity, and quality
- Can be in a different state from other connections belonging to the same customer

Customer-level grouping (e.g., "show all connections for customer X," "customer X has 3 active connections") is an execution-layer query against connection data. It is not a structural relationship governed by this OS.

### 2.4 Out of Scope

This OS does NOT:

- **Route or allocate connections** — D&A OS consumes connection events (REQUESTED, DEACTIVATED) and produces allocation truth. CL OS emits the event; D&A OS decides who serves.
- **Evaluate service quality** — Quality OS measures SLA on ACTIVE connections. CL OS tells Quality OS which connections are ACTIVE; Quality OS decides quality state.
- **Calculate compensation** — Compensation OS computes entitlement from recharge events, not from CL OS lifecycle transitions directly. CL OS determines ACTIVE state; recharge authority validates recharges only for ACTIVE connections; Compensation processes validated recharges. CL OS is an indirect economic eligibility gate, not a direct economic input.
- **Manage devices** — Custody OS governs device state. A connection has an attached device; CL OS emits signals that Custody OS consumes for device lifecycle.
- **Define zones or capacity** — Capacity OS governs geographic and capacity truth. CL OS carries `zone_id` as a data attribute on the connection; Capacity OS defines what that zone means.
- **Manage exit** — Exit OS orchestrates CSP exit (S0-S6). Exit triggers reallocation events that may cause connection reassignment. CL OS receives reassignment completion signals; it does not orchestrate exit.
- **Govern customer behavior** — Funnel stages, CRM workflows, messaging, retention, churn prediction, marketing — all execution layer. CL OS governs the connection object, not the customer relationship.
- **Schedule technicians or installations** — Scheduling is execution-layer operational logic. CL OS receives an INSTALLATION_COMPLETE event; it does not manage the installation process.

**Boundary rule:** This OS produces connection state truth. Other OSes and execution surfaces consume it. If a change alters what states a connection can be in or what events trigger transitions, it belongs here. If it changes how those states are acted upon, it belongs elsewhere.

### 2.5 Event Entry Points

Events enter CL OS from three source categories:

**From adjacent OSes (structural signals):**
- D&A OS: allocation completion, reassignment completion
- Exit OS: system deactivation (per-connection)
- Custody OS: device deployment confirmation (supporting evidence only — not a state transition trigger)

**From system surfaces (trusted machine emitters):**
- RECHARGE_VALIDATOR: CSP recharge lifecycle events (`RECHARGE_EXPIRED`, `RECHARGE_CONFIRMED`). Named trusted system surface. Validates CSP 30-day ISP recharge. Does NOT handle customer recharge — that is CUSTOMER_RECHARGE_VALIDATOR (CRV-SPEC-01), consumed by CAEO, not CL OS. Interim authority with roadmap to Customer Recharge Authority OS. CL OS does not own recharge validity timers — it consumes events from this external system.

**Detection channels (BDN-CL-01):** RECHARGE_VALIDATOR accepts two input channels:
- **Channel A (CSP-initiated):** CSP confirms recharge via app -> RECHARGE_VALIDATOR validates with ISP -> RECHARGE_CONFIRMED.
- **Channel B (Telemetry-initiated):** Audit router detects active traffic on a PAUSED connection -> RECHARGE_VALIDATOR validates with ISP -> RECHARGE_CONFIRMED. Applicable to PAUSED connections only (ISP pipe was down, now back).

Whichever channel fires first triggers ISP validation. Same gate. Same output. RECHARGE_CONFIRMED payload includes `detection_source` field (CSP | TELEMETRY).

**Idempotency gate (NON-NEGOTIABLE):** RECHARGE_VALIDATOR must enforce: ONE RECHARGE_CONFIRMED per connection per 30-day recharge window. Triple gate — all three must pass:
(a) Connection is PAUSED, AND
(b) Previous recharge has expired (recharge_expiry_timestamp < now), AND
(c) ISP confirms new 30-day activation.

Mid-period outage recovery does not trigger RECHARGE_CONFIRMED (connection is still ACTIVE — gate (a) fails). ISP glitch on PAUSED connection within unexpired window does not trigger (gate (b) fails).

**From execution surfaces (through defined interfaces):**
- Customer App: connection request, user-initiated pause, user-initiated resume request, user-initiated deactivation request, user-initiated cancellation
- CSP App: installation completion confirmation
- Ops systems: deactivation request (audit-logged, exception path only — ops may emit a `SYSTEM_DEACTIVATION` event request through Exit OS, not directly into CL OS; ops does not directly set connection state)

**Enforcement OS is NOT a direct CL event emitter.** Enforcement affects connections through two existing chains only:
- **Chain A (non-terminal):** Enforcement (CSP posture restriction/suspension) -> D&A OS (reassign/stop routing) -> CL OS receives `REASSIGNMENT_COMPLETE`
- **Chain B (terminal):** Enforcement (FPV termination) -> Exit OS (B2 exit flow) -> CL OS receives `SYSTEM_DEACTIVATION`

Per Architecture Reference v1.1 S6: "Signals from execution surfaces are events that must enter through a defined OS interface. Execution never directly mutates structural state." All events from execution surfaces and system surfaces enter CL OS through the event interface defined in S7. No surface writes connection state — it emits an event that CL OS processes.

---

## S3 Primitives Implemented

### 3.1 Constitutional Primitives

| Primitive | How This OS Implements It |
|---|---|
| **P1 — System-Led Demand** | Connection requests enter the system through CL OS. The connection object is system-created, system-governed, and system-owned. No CSP creates connections. |
| **P2 — Customer Ownership Centralized** | The connection lifecycle is system-owned. Customer relationship management is execution-layer. CL OS ensures no CSP or external actor can unilaterally alter connection state. |
| **P4 — Risk Centralization** | Connection state transitions absorb lifecycle complexity centrally. CSPs do not bear connection state risk — they respond to signals about connections assigned to them. |
| **P8 — Role-Appropriate Visibility** | Connection state is visible to relevant actors (customer sees their connection status, CSP sees connections assigned to them). Internal transition logic, event payloads, and gate conditions are not exposed. |
| **P10 — Exit Easier Than Violation** | Deactivation (customer-initiated exit from service) is a clean, always-available path. No connection can be trapped in an unresolvable state. |
| **P11 — Replaceability** | No connection creates structural dependency on a specific CSP. Connections can be reassigned without lifecycle state change (reassignment is D&A OS domain; CL OS connection state persists through reassignment). |

### 3.2 Economic Primitives

| Primitive | How This OS Implements It |
|---|---|
| **E1 — No Retroactive Changes** | State transitions are forward-effective only. A connection that was ACTIVE yesterday is counted as ACTIVE for that period regardless of today's transition. |
| **E3 — No Invisible Starvation** | Every state change emits a signal. No connection silently transitions. Adjacent OSes always receive notification of lifecycle changes. |

### 3.3 Stability Primitives

| Primitive | How This OS Implements It |
|---|---|
| **S3 — Exit Is Valid** | Connection deactivation is a structurally valid terminal state. The system does not prevent, delay, or penalize deactivation beyond defined settlement processes in other OSes. |

---

## S4 States & Transitions

### 4.1 Connection States

Each connection has exactly one canonical state at any time.

| State | Structural Meaning | Counted as Active Stock? | Quality Measured? | Compensation Eligible? |
|---|---|---|---|---|
| **REQUESTED** | Connection request exists. Awaiting allocation. | No | No | No |
| **PENDING_INSTALL** | CSP assigned and accepted. Awaiting physical installation. | No | No | No |
| **ACTIVE** | Live service. Connection is operational. | Yes | Yes | Yes |
| **PAUSED** | Service temporarily unavailable. In v1.2, the only implemented trigger is CSP recharge expiry (`RECHARGE_EXPIRED`). Customer recharge expiry does not trigger PAUSED. Future pause causes may be introduced via amendment. | No | No | No |
| **PENDING_DEACTIVATION** | Deactivation initiated. Settlement and asset recovery in progress. | No | No | No (settlement via Compensation OS) |
| **DEACTIVATED** | Terminal state. Connection permanently ended. | No | No | No |

**State count: 6.** Each state is structurally distinct — it changes what at least one adjacent OS does.

**Canonical definitions for consuming OSes:**
- **"Active for stock" (operational accounting):** ACTIVE state only. PAUSED, PENDING_INSTALL, REQUESTED, PENDING_DEACTIVATION, and DEACTIVATED do not count as active stock. Stock changes are triggered exclusively by transitions into and out of ACTIVE. Primary consumers: Capacity OS (P46 cap), D&A OS (load ratio), Dashboard OS (visibility). Note: Compensation OS computes economics from recharge events, not from stock signals — CL OS is an indirect economic gate via recharge eligibility, not a direct Compensation input.
- **"Active for capacity" (Capacity OS P46 cap):** ACTIVE state only. PENDING_INSTALL connections are not counted against the CSP's capacity cap — they are counted separately for planning visibility but do not consume cap allocation.
- **"Active for quality" (Quality OS SLA measurement):** ACTIVE state only. Measurement begins on ACTIVE entry, pauses on ACTIVE exit.

### 4.2 Transition Map

```
REQUESTED --> PENDING_INSTALL --> ACTIVE --> PAUSED --> ACTIVE (resume)
    |                |                |           |
    |                |                |           +---> PENDING_DEACTIVATION --> DEACTIVATED
    |                |                |
    |                |                +---> PENDING_DEACTIVATION --> DEACTIVATED
    |                |
    |                +---> REQUESTED (install failed -- re-enters allocation)
    |                |
    |                +---> PENDING_DEACTIVATION --> DEACTIVATED (system kill only)
    |
    +---> DEACTIVATED (request expired or cancelled)
    |
    +---> PENDING_DEACTIVATION --> DEACTIVATED (system kill only)
```

**Note:** REQUESTED -> PENDING_DEACTIVATION and PENDING_INSTALL -> PENDING_DEACTIVATION paths are restricted to `SYSTEM_DEACTIVATION` events only (Exit OS or internal timeout engine — Enforcement OS acts through Exit OS chain, not directly). User-initiated deactivation from these states uses T9 (REQUESTED -> DEACTIVATED directly) or is not valid (customer cannot deactivate during PENDING_INSTALL — must wait for install outcome).

### 4.3 Transition Definitions

Each transition has: a trigger event, gate conditions (all must be true), and emitted signals.

#### T1: REQUESTED -> PENDING_INSTALL

| Attribute | Value |
|---|---|
| **Trigger** | `ALLOCATION_ACCEPTED` event from D&A OS (CSP has accepted assignment) |
| **Gate** | Connection is in REQUESTED state. `connection_id` matches. Assignment is valid (not expired). |
| **Emitted signals** | `CL_STATE_CHANGED(connection_id, REQUESTED->PENDING_INSTALL, csp_id, zone_id, timestamp)` |
| **Consumers** | Custody OS (device deployment can begin), Capacity OS (pending install counted for planning) |

#### T2: PENDING_INSTALL -> ACTIVE

| Attribute | Value |
|---|---|
| **Trigger** | `INSTALLATION_COMPLETE` event (from CSP App via defined interface) |
| **Gate** | Connection is in PENDING_INSTALL state. Installation confirmation must include at least one system-verifiable confirmation (device telemetry handshake, customer confirmation, or automated network check). Self-reported completion without any system-verifiable confirmation is not accepted. Exact verification mechanism is implementation-defined, but the structural requirement is: no ACTIVE transition on trust alone. ACTIVE transition occurs only after verification succeeds; verification failure keeps connection in PENDING_INSTALL (no ghost ACTIVE state). Timestamp within install window (P74). |
| **Emitted signals** | `CL_CONNECTION_ACTIVATED(connection_id, csp_id, zone_id, timestamp)` |
| **Consumers** | Capacity OS (active count +1), Quality OS (measurement begins), D&A OS (allocation confirmed), Dashboard OS (stock visibility). Compensation OS: indirect — connection now eligible for recharge events that drive earnings. |
| **Note** | This is the most consequential transition in the system. It triggers stock count, compensation, quality measurement, and capacity accounting simultaneously. **State-scoped precedence:** If `INSTALLATION_COMPLETE` and `INSTALLATION_FAILED` share identical timestamps for the same connection, `INSTALLATION_COMPLETE` takes precedence if its verification gate succeeds; otherwise `INSTALLATION_FAILED` applies. |

#### T3: PENDING_INSTALL -> REQUESTED (Install Failure)

| Attribute | Value |
|---|---|
| **Trigger** | `INSTALLATION_FAILED` event (from CSP App or system timeout P74 exceeded) |
| **Gate** | Connection is in PENDING_INSTALL state. |
| **Emitted signals** | `CL_STATE_CHANGED(connection_id, PENDING_INSTALL->REQUESTED, failure_reason, failure_subreason_code, failure_subreason_source, failure_subreason_confidence, timestamp)` |
| **Consumers** | D&A OS (connection re-enters routing as retry event) |
| **Note** | Connection returns to REQUESTED, not a new request. D&A OS retry logic (P50) applies. |

#### T4: ACTIVE -> PAUSED

| Attribute | Value |
|---|---|
| **Trigger** | `RECHARGE_EXPIRED` (CSP ISP recharge expiry, from RECHARGE_VALIDATOR system surface). In v1.2 this is the only implemented inbound pause trigger. This is a CSP recharge event — customer recharge expiry (CUSTOMER_RECHARGE_EXPIRED) does not affect CL OS state. |
| **Gate** | Connection is in ACTIVE state. |
| **Payload** | `recharge_reference_id`, `expiry_timestamp`. No hold_flags in v1.2. |
| **Emitted signals** | `CL_CONNECTION_PAUSED(connection_id, csp_id, pause_reason=RECHARGE_EXPIRED, timestamp)` |
| **Consumers** | Capacity OS (active count -1), Quality OS (measurement stops), Dashboard OS (stock visibility). Compensation OS: indirect — RECHARGE_VALIDATOR should stop validating new recharges for this connection until resumed. |
| **Note** | No customer-facing "pause feature" exists in v1.2. PAUSED represents recharge lapse — the natural state when a prepaid recharge period expires without renewal. If connection is already PAUSED and a duplicate `RECHARGE_EXPIRED` arrives, it is logged and discarded (idempotent no-op). |

#### T5: PAUSED -> ACTIVE (Resume)

| Attribute | Value |
|---|---|
| **Trigger** | `RECHARGE_CONFIRMED` (CSP ISP recharge confirmation, from RECHARGE_VALIDATOR system surface). In v1.2 this is the only implemented resume trigger. This is a CSP recharge event — customer recharge confirmation (CUSTOMER_RECHARGE_CONFIRMED) does not affect CL OS state. |
| **Gate (event-based, no auto-resume)** | Connection is in PAUSED state. `RECHARGE_CONFIRMED` event received with valid `recharge_reference_id`. |
| **Emitted signals (on transition)** | `CL_CONNECTION_ACTIVATED(connection_id, csp_id, zone_id, timestamp, activation_source=RESUME)` |
| **Consumers** | Capacity OS (active count +1), Quality OS (measurement resumes), Dashboard OS (stock visibility). Compensation OS: indirect — recharge eligibility restored. |
| **Note** | Reactivation is event-based only. No auto-resume from time elapsed or heuristics. In v1.2, customer recharging is the resume gesture — consistent with RWGKN prepaid model ("recharge = internet"). RECHARGE_CONFIRMED payload includes `detection_source` field indicating whether detection was via CSP or TELEMETRY channel. |

#### T6: ACTIVE -> PENDING_DEACTIVATION

| Attribute | Value |
|---|---|
| **Trigger** | One of: `USER_DEACTIVATION_REQUEST` (from Customer App), `SYSTEM_DEACTIVATION` (from Exit OS or internal timeout engine only — Enforcement OS acts through Exit OS chain, not directly) |
| **Gate** | Connection is in ACTIVE state. |
| **Emitted signals** | `CL_DEACTIVATION_INITIATED(connection_id, csp_id, deactivation_reason, timestamp)` |
| **Consumers** | Capacity OS (active count -1), Custody OS (asset recovery initiated), D&A OS (allocation released), Dashboard OS (stock visibility). Compensation OS: indirect — connection no longer eligible for recharge events; Exit OS triggers settlement via its own signal to Compensation. |

#### T7: PAUSED -> PENDING_DEACTIVATION

| Attribute | Value |
|---|---|
| **Trigger** | One of: `USER_DEACTIVATION_REQUEST`, `SYSTEM_DEACTIVATION`, or `PAUSE_DURATION_EXCEEDED` (P76 max pause duration reached) |
| **Gate** | Connection is in PAUSED state. |
| **Emitted signals** | `CL_DEACTIVATION_INITIATED(connection_id, csp_id, deactivation_reason, timestamp)` |
| **Consumers** | Custody OS (asset recovery initiated), D&A OS (allocation released if still assigned), Capacity OS (confirms inactive) |

#### T8: PENDING_DEACTIVATION -> DEACTIVATED

| Attribute | Value |
|---|---|
| **Trigger** | `DEACTIVATION_COMPLETE` event (emitted on timeout P77 only) |
| **Gate** | Connection is in PENDING_DEACTIVATION state. timeout P77 exceeded. In v1.3, T8 terminal deactivation is timeout-governed only. The early-completion branch (custody + compensation confirmed) is removed. This branch is deferred until a canonical compensation-completion contract exists in the event registry. Timeout P77 guarantees deterministic closure with no hanging lifecycle. |
| **Emitted signals** | `CL_CONNECTION_DEACTIVATED(connection_id, deactivation_reason, timestamp)` |
| **Consumers** | All OSes (terminal confirmation). Connection object is archived. |
| **Note** | DEACTIVATED is terminal. No transition out. Connection object is immutable post-deactivation. If deactivation completed via P77 timeout (downstream processes did not confirm), Custody OS and Compensation OS must continue their own settlement and recovery processes independently — CL OS reaching DEACTIVATED does not cancel downstream obligations. CL OS reaching DEACTIVATED does not imply downstream processes succeeded; it only finalizes lifecycle state. Downstream OSes must not interpret DEACTIVATED as "all obligations resolved." |

#### T9: REQUESTED -> DEACTIVATED (Request Expiry/Cancellation)

| Attribute | Value |
|---|---|
| **Trigger** | `REQUEST_EXPIRED` (P75 time limit exceeded without allocation) or `USER_CANCELLATION` (customer cancels before install) |
| **Gate** | Connection is in REQUESTED state. |
| **Emitted signals** | `CL_CONNECTION_DEACTIVATED(connection_id, deactivation_reason, timestamp)`. Payload includes `failure_subreason_code`, `failure_subreason_source`, `failure_subreason_confidence` when available. |
| **Consumers** | D&A OS (MUST release any pending allocation holds or in-progress routing for this connection_id; `CL_CONNECTION_DEACTIVATED` is a hard gate — D&A OS must reject any late `ALLOCATION_ACCEPTED` for a DEACTIVATED connection. REQUEST_EXPIRED resets D&A retry counters for that connection object. A new request by the same customer creates a new `connection_id` — no retry-counter bleed across connection objects.) |

#### T10: REQUESTED -> PENDING_DEACTIVATION (System Kill)

| Attribute | Value |
|---|---|
| **Trigger** | `SYSTEM_DEACTIVATION` only. **Source restriction:** Exit OS or internal timeout engine only. Enforcement OS does not emit directly into CL OS (acts through Exit OS chain). Execution surfaces and ops tooling may not emit this event (see Appendix A E-12 guardrails). |
| **Gate** | Connection is in REQUESTED state. `source_os` is not `EXECUTION_SURFACE`. `trigger_reference_id` is present and valid. |
| **Emitted signals** | `CL_DEACTIVATION_INITIATED(connection_id, deactivation_reason, timestamp)` |
| **Consumers** | D&A OS (release any pending allocation holds, reject late accepts). |
| **Note** | This is the emergency structural kill path for pre-install connections. Normal pre-install exits use T9 (REQUEST_EXPIRED, USER_CANCELLATION). T10 exists for cases where the system must force-deactivate a connection that normal timeouts haven't resolved (e.g., degraded mode, Enforcement terminal action before allocation). |

#### T11: PENDING_INSTALL -> PENDING_DEACTIVATION (System Kill)

| Attribute | Value |
|---|---|
| **Trigger** | `SYSTEM_DEACTIVATION` only. Same source restriction as T10. |
| **Gate** | Connection is in PENDING_INSTALL state. `source_os` is not `EXECUTION_SURFACE`. `trigger_reference_id` is present and valid. |
| **Emitted signals** | `CL_DEACTIVATION_INITIATED(connection_id, csp_id, deactivation_reason, timestamp)` |
| **Consumers** | D&A OS (allocation released), Custody OS (if device deployment started, initiate recovery). |
| **Note** | Emergency kill for connections stuck in installation. Normal install failures use T3 (INSTALLATION_FAILED -> REQUESTED retry). T11 exists for cases where the system must force-deactivate (e.g., CSP enters terminal enforcement during installation, Exit OS triggers before install completes). |

### 4.4 State Persistence Through Reassignment

When D&A OS reassigns a connection from one CSP to another (exit-triggered, enforcement-triggered, capacity-triggered), the **connection lifecycle state does not change**. An ACTIVE connection remains ACTIVE through reassignment. ACTIVE remains uninterrupted during reassignment — no temporary PAUSED, no intermediate state, no gap in quality measurement or compensation eligibility is introduced by reassignment. The `csp_id` attribute updates when D&A OS emits `REASSIGNMENT_COMPLETE`, but this is an attribute change, not a state transition.

CL OS emits: `CL_CSP_CHANGED(connection_id, old_csp_id, new_csp_id, reassignment_reason, timestamp)`

This preserves the principle: allocation truth is D&A OS domain. Connection state truth is CL OS domain. Reassignment changes who serves; it does not change the connection's lifecycle state.

### 4.5 Pause Rules (v1.2 — Prepaid Recharge Model)

1. **PAUSED is a generic structural state** meaning "service temporarily unavailable while the connection remains alive." In v1.2, the only implemented inbound event for entering PAUSED is `RECHARGE_EXPIRED`. Other pause causes (system hold, customer-initiated pause, ISP outage response) are not implemented in v1.2 and require future amendment before they may emit into CL OS.

2. **Single pause trigger, single resume trigger.** In v1.2:
   - ACTIVE -> PAUSED: triggered by `RECHARGE_EXPIRED` (CSP recharge) only. Customer recharge expiry does not trigger PAUSED.
   - PAUSED -> ACTIVE: triggered by `RECHARGE_CONFIRMED` only
   - No composable hold_flags. No multi-reason pause. One cause, one resolution.

3. **No customer-facing "pause feature."** Customers do not see a "pause" button. When recharge expires, service stops — the system represents this as PAUSED internally. The customer experience is: "recharge expired, recharge again to resume."

4. **P76 backstop.** If a connection remains PAUSED for longer than P76 (`T_pause_max_duration`), `PAUSE_DURATION_EXCEEDED` triggers the deactivation path. This prevents indefinitely lapsed connections.

5. **Duplicate handling.** If `RECHARGE_EXPIRED` arrives for an already-PAUSED connection, it is logged and discarded (idempotent no-op). If `RECHARGE_CONFIRMED` arrives for an ACTIVE connection, it is logged and discarded.

6. **Future extensibility.** Additional pause triggers (USER_PAUSE, SYSTEM_HOLD) can be added via amendment. If multiple pause causes are needed in a future version, the composable hold_flags model (designed in v1.0, removed in v1.1) can be reintroduced per INV-CLO-14 (backward compatibility).

---

## S5 Parameters & Thresholds (SPR-Registered)

All parameters below are SPR-governed. IDs are provisional (P74-P80 range, pending SPR v1.2+ registration).

| Param ID | Key | Description | Proposed Value | Scope | Tier |
|---|---|---|---|---|---|
| P74 | `T_install_window` | Max time in PENDING_INSTALL before system-triggered INSTALLATION_FAILED | 72 hours | Global | Tier 2 |
| P75 | `T_request_expiry` | Max time in REQUESTED before request expires (REQUEST_EXPIRED) | 7 days | Global | Tier 2 |
| P76 | `T_pause_max_duration` | Max time a connection may remain in PAUSED before deactivation path triggers. In v1.2, PAUSED is entered via `RECHARGE_EXPIRED` only. Timer starts at ACTIVE -> PAUSED transition. | 90 days | Global | Tier 2 |
| P77 | `T_deactivation_timeout` | Max time in PENDING_DEACTIVATION before deactivation completes regardless of downstream confirmation | 30 days | Global | Tier 2 |
| P78 | `N_install_retry_max` | Max install failures (PENDING_INSTALL -> REQUESTED cycles) before escalation | 3 | Global | Tier 2 |
| P79 | `T_activation_confirmation_window` | Max time after INSTALLATION_COMPLETE for system to verify and confirm activation | 4 hours | Global | Tier 3 |
| P80 | `N_pause_max_episodes` | Max pause episodes per connection before review trigger (signal to Dashboard OS, not structural consequence) | 5 | Global | Tier 3 |

**Parameter binding model:** Event-driven. Parameters bind at event timestamp, consistent with SPR v1.1 binding rules.

**Parameter ownership boundaries:**
- P74 (`T_install_window`) is CL OS-owned. It governs time in PENDING_INSTALL state. D&A OS P41 (`T_acceptance_window`) governs time for CSP to accept ASSIGNED — different lifecycle segment, different OS authority.
- P75 (`T_request_expiry`) is CL OS-owned. It governs total time in REQUESTED state. D&A OS P40 (`T_unassigned_max`) governs escalation within D&A's allocation queue — D&A may escalate multiple times within P75's window before CL OS expires the request.
- P78 (`N_install_retry_max`) is CL OS-owned. It counts PENDING_INSTALL -> REQUESTED cycles (install failures). D&A OS P50 (`N_retry_max`) counts allocation routing attempts — different failure type, different OS. These counters are orthogonal: P78 exhaustion does not increment P50, and P50 exhaustion does not increment P78.

---

## S6 Wave Assignment & Dependencies

### 6.1 Wave Assignment

**Wave 2** — Levers & Lifecycle

This OS was deferred from Wave 1 because it depends on the governance spine being locked first. Quality, Enforcement, Compensation, Payment, Asset Custody, Exit, D&A, and Capacity OSes all interact with the connection object and define signals this OS must be compatible with.

### 6.2 Upstream Dependencies (Reads From)

| Source | Signal Consumed | Purpose |
|---|---|---|
| D&A OS v1.2 | `ALLOCATION_ACCEPTED` (CSP accepted assignment) | Triggers REQUESTED -> PENDING_INSTALL |
| D&A OS v1.2 | `REASSIGNMENT_COMPLETE` (connection reassigned to new CSP) | Updates csp_id attribute |
| RECHARGE_VALIDATOR (system surface, interim) | `RECHARGE_EXPIRED` (CSP recharge period ended without renewal) | Triggers ACTIVE -> PAUSED. CSP ISP recharge triggers pause/resume. Customer recharge is a separate domain (CAEO v1.0 / CUSTOMER_RECHARGE_VALIDATOR) and does not enter CL OS. |
| RECHARGE_VALIDATOR (system surface, interim) | `RECHARGE_CONFIRMED` (valid CSP recharge received) | Triggers PAUSED -> ACTIVE |
| Exit OS v1.6 | `SYSTEM_DEACTIVATION` (per-connection, from exit flow) | Triggers any non-terminal state -> PENDING_DEACTIVATION. |
| Custody OS v1.3 | `DEVICE_DEPLOYED` (device physically installed) | Supporting confirmation for INSTALLATION_COMPLETE only. CL OS does not accept `DEVICE_DEPLOYED` alone as a state transition trigger — it is supporting evidence, never sufficient by itself to trigger PENDING_INSTALL -> ACTIVE. |

**Removed from v0.7:**
- Payment & Settlement OS v1.4 — CSP payout settlement, not recharge validity. Cannot emit per-connection payment events.
- Enforcement & FPV OS v1.4 — CSP-level posture only. Does not emit per-connection holds. Enforcement affects connections via D&A (Chain A) and Exit OS (Chain B).

### 6.3 Downstream Dependencies (Writes To)

| Target OS | Signal Emitted | Purpose |
|---|---|---|
| D&A OS v1.2 | `CL_STATE_CHANGED` (REQUESTED state = new demand) | Connection enters routing. Payload includes `entry_reason = NEW`. |
| D&A OS v1.2 | `CL_STATE_CHANGED` (PENDING_INSTALL -> REQUESTED = retry) | Failed install re-enters routing. Payload includes `entry_reason = RETRY` and `retry_count`. D&A OS must not infer entry type from previous_state/new_state — it must read `entry_reason` field. |
| D&A OS v1.2 | `CL_DEACTIVATION_INITIATED` | Allocation released |
| Quality OS v1.6 | `CL_CONNECTION_ACTIVATED` | Quality measurement begins |
| Quality OS v1.6 | `CL_CONNECTION_PAUSED` | Quality measurement pauses |
| Capacity OS v1.1 | `CL_CONNECTION_ACTIVATED` | Active count +1 per zone |
| Capacity OS v1.1 | `CL_CONNECTION_PAUSED` / `CL_DEACTIVATION_INITIATED` | Active count -1 per zone |
| Custody OS v1.3 | `CL_DEACTIVATION_INITIATED` | Asset recovery process begins |
| Dashboard OS (pending) | All state change signals | Visibility for CSP, ops, management |

---

## S7 Interface Contract

### 7.1 Event Schema (Inbound)

All events entering CL OS must conform to this base schema:

```
{
  event_id:        string (unique, idempotency key)
  event_type:      enum (see S7.3)
  connection_id:   string
  timestamp:       ISO-8601
  source_os:       string (originating OS or "EXECUTION_SURFACE")
  source_surface:  string (if from execution surface: "CUSTOMER_APP", "CSP_APP", "OPS_SYSTEM")
  payload:         object (event-type-specific fields)
}
```

**Idempotency rule:** `event_id` is the primary idempotency key. If CL OS receives an event with a previously processed `event_id`, the event is logged and discarded. No state change. No duplicate signals emitted.

**Per-event-type idempotency keys and duplicate handling:**

| Event Type | Idempotency Key | Duplicate Handling | TTL Refresh? |
|---|---|---|---|
| `CONNECTION_REQUEST` | `event_id` | Drop + log. No new connection created. | No |
| `ALLOCATION_ACCEPTED` | `event_id` + `connection_id` | Drop + log. No second transition. | No |
| `INSTALLATION_COMPLETE` | `event_id` + `connection_id` | Drop + log. Already ACTIVE connections ignore. | No |
| `INSTALLATION_FAILED` | `event_id` + `connection_id` | Drop + log. Already-retried connections ignore. | No |
| `RECHARGE_EXPIRED` | `event_id` + `connection_id` | If already PAUSED: drop + log. | No |
| `RECHARGE_CONFIRMED` | `event_id` + `connection_id` | If already ACTIVE: drop + log. | No |
| `USER_DEACTIVATION_REQUEST` | `event_id` + `connection_id` | Drop + log if already PENDING_DEACTIVATION or DEACTIVATED. | No |
| `DEACTIVATION_COMPLETE` | `event_id` + `connection_id` | Drop + log if already DEACTIVATED. | No |

**RECHARGE_CONFIRMED — Add field (v1.2):**

| Field | Type | Required | Description |
|---|---|---|---|
| `detection_source` | enum | Required | `CSP` or `TELEMETRY`. Indicates which channel detected the recharge. If TELEMETRY, log as behavioral signal (CSP did not confirm directly). |

### 7.2 Signal Schema (Outbound)

All signals emitted by CL OS conform to this base schema:

```
{
  signal_id:       string (unique)
  signal_type:     enum (see S7.4)
  connection_id:   string
  timestamp:       ISO-8601
  previous_state:  enum (connection state before transition)
  new_state:       enum (connection state after transition)
  csp_id:          string (currently assigned CSP)
  zone_id:         string (connection's zone)
  metadata:        object (signal-type-specific fields)
}
```

**Sub-reason fields (v1.2, added to CL_STATE_CHANGED and CL_CONNECTION_DEACTIVATED):**

| Field | Type | Required | Description |
|---|---|---|---|
| `failure_subreason_code` | string | Optional | Extensible sub-reason under primary failure_reason. Examples: `CSP_NO_SHOW`, `COVERAGE_NOT_FEASIBLE`, `CUSTOMER_CANCELLED`, `PRICE_CONFUSION`, `SCHEDULE_CONFLICT`, `DEVICE_UNAVAILABLE`, `BACKHAUL_ISSUE`. |
| `failure_subreason_source` | enum | Optional (required if subreason present) | `CUSTOMER`, `CSP`, or `SYSTEM`. Who reported the sub-reason. |
| `failure_subreason_confidence` | enum | Optional (required if subreason present) | `HIGH`, `MEDIUM`, or `LOW`. |

### 7.3 Inbound Event Types

| Event Type | Source | Triggers Transition |
|---|---|---|
| `CONNECTION_REQUEST` | Execution surface (Customer App) | Creates connection object in REQUESTED state |
| `ALLOCATION_ACCEPTED` | D&A OS | REQUESTED -> PENDING_INSTALL |
| `INSTALLATION_COMPLETE` | Execution surface (CSP App) | PENDING_INSTALL -> ACTIVE |
| `INSTALLATION_FAILED` | Execution surface (CSP App) or system timeout | PENDING_INSTALL -> REQUESTED |
| `RECHARGE_EXPIRED` | RECHARGE_VALIDATOR (system surface) | ACTIVE -> PAUSED |
| `RECHARGE_CONFIRMED` | RECHARGE_VALIDATOR (system surface) | PAUSED -> ACTIVE |
| `USER_DEACTIVATION_REQUEST` | Execution surface (Customer App) | ACTIVE/PAUSED -> PENDING_DEACTIVATION |
| `SYSTEM_DEACTIVATION` | Exit OS / System (timeout engine) | Any non-terminal state (REQUESTED, PENDING_INSTALL, ACTIVE, PAUSED) -> PENDING_DEACTIVATION. Source-restricted: execution surfaces and Enforcement OS rejected (Enforcement acts through Exit OS chain). |
| `DEACTIVATION_COMPLETE` | System (timeout P77 only in v1.3) | PENDING_DEACTIVATION -> DEACTIVATED |
| `REQUEST_EXPIRED` | System (P75 timeout) | REQUESTED -> DEACTIVATED |
| `USER_CANCELLATION` | Execution surface (Customer App) | REQUESTED -> DEACTIVATED |
| `REASSIGNMENT_COMPLETE` | D&A OS | Attribute update (csp_id), not state transition |
| `PAUSE_DURATION_EXCEEDED` | System (P76 timeout) | PAUSED -> PENDING_DEACTIVATION |

**"System" source definition:** When an event lists "System" as its source, this refers exclusively to automated triggers: Exit OS exit-driven deactivation or timeout-driven deactivation logic (P74-P77). "System" does not include Enforcement OS (which acts through Exit OS chain), manual operator override, or execution surfaces. Ops may request deactivation through Exit OS, not directly into CL OS.

### 7.4 Outbound Signal Types

| Signal Type | Emitted On | Primary Consumers |
|---|---|---|
| `CL_CONNECTION_REQUESTED` | New connection object created in REQUESTED | D&A OS |
| `CL_STATE_CHANGED` | Any state transition | All subscribed OSes. When transition results in REQUESTED state, payload includes required `entry_reason` field (`NEW` or `RETRY`) and `retry_count` for D&A OS consumption. |
| `CL_CONNECTION_ACTIVATED` | Transition to ACTIVE (from PENDING_INSTALL or PAUSED) | Compensation OS, Quality OS, Capacity OS |
| `CL_CONNECTION_PAUSED` | Transition to PAUSED | Capacity OS, Quality OS, Dashboard OS |
| `CL_DEACTIVATION_INITIATED` | Transition to PENDING_DEACTIVATION | Compensation OS, Custody OS, D&A OS, Capacity OS |
| `CL_CONNECTION_DEACTIVATED` | Transition to DEACTIVATED (terminal) | All OSes (archive confirmation) |
| `CL_CSP_CHANGED` | Reassignment attribute update | Compensation OS, Quality OS |

**Removed in v1.1:** `CL_HOLD_ADDED` and `CL_HOLD_REMOVED` (hold_flags removed — single pause trigger in v1.1).

### 7.5 Contract Rules

- All signals are system-verifiable. No narrative, no intent.
- Signal consumers must treat signals as authoritative (no local re-derivation of connection state).
- If CL OS signal is unavailable, consuming OSes apply degraded mode per their own S12 rules — not estimation.
- CL OS never writes to Quality OS. Quality OS is upstream-only (measures ACTIVE connections based on CL signals). Payment & Settlement OS and Enforcement OS are not CL OS signal sources — Payment OS is CSP settlement (RECHARGE_VALIDATOR handles recharge lifecycle), Enforcement OS is CSP-level posture (acts through D&A and Exit chains).
- Events from execution surfaces and system surfaces enter through the defined interface only. No surface directly mutates connection state.

**Event ordering rule:** When multiple events arrive for the same connection within the same processing cycle, CL OS applies them in `timestamp` order. If timestamps are identical, the following precedence applies (highest priority first): (1) deactivation and expiry events (`SYSTEM_DEACTIVATION`, `USER_DEACTIVATION_REQUEST`, `REQUEST_EXPIRED`), (2) recharge expiry events (`RECHARGE_EXPIRED`), (3) recharge confirmation events (`RECHARGE_CONFIRMED`), (4) pause timeout (`PAUSE_DURATION_EXCEEDED`), (5) lifecycle progression events (`ALLOCATION_ACCEPTED`, `INSTALLATION_COMPLETE`). This ensures: deactivation always takes priority; recharge confirmation outranks pause timeout (if recharge arrives at same moment as P76 expiry, connection resumes rather than deactivating).

**Assignment vocabulary rule:** CL OS references `csp_id` as a read-only attribute populated by D&A OS. CL OS does not assign, reassign, or evaluate CSPs. When D&A OS emits `REASSIGNMENT_COMPLETE`, CL OS updates the `csp_id` attribute. This is an attribute update, not a state transition. CL OS owns `connection_state`; D&A OS owns `allocation_state` and CSP assignment.

**State-scoped precedence — PENDING_INSTALL:** If `INSTALLATION_COMPLETE` and `INSTALLATION_FAILED` share identical timestamps for the same connection, `INSTALLATION_COMPLETE` takes precedence if its verification gate (S4.3 T2) succeeds; otherwise `INSTALLATION_FAILED` applies. `INSTALLATION_COMPLETE` and `INSTALLATION_FAILED` are valid only in PENDING_INSTALL state; if received in any other state, they are rejected per FM-CLO-06.

**Sub-reason consumption rule (BDN-CL-02):** CL OS emits sub-reason fields but does not act on them. CL OS transitions are governed by primary failure_reason only. Sub-reasons are consumed by downstream OSes:
- `CSP_NO_SHOW` -> D&A OS (feeds LOW_CONVERSION_PATTERN_DETECTED per BDN-DA-01)
- `COVERAGE_NOT_FEASIBLE` -> Capacity OS (feeds coverage shrink per BDN-CA-04)
- All others -> analytics only. No OS governance action unless explicitly mapped.

Sub-reasons with `failure_subreason_confidence = LOW` must not drive any OS-level action. Sub-reasons with `failure_subreason_confidence = MEDIUM` require either corroboration from a second signal source OR accumulation past a sampling threshold (P_FAIL_MIN_SAMPLE) before triggering downstream OS actions. Only `HIGH` confidence sub-reasons drive immediate downstream action.

---

## S8 Invariants

| ID | Invariant | Rationale |
|---|---|---|
| **INV-CLO-01** | Every connection has exactly ONE canonical state at any time. No dual states. No ambiguous state. | Single source of truth for connection lifecycle. |
| **INV-CLO-02** | Every state transition is triggered by a system-verifiable event with a conforming payload (S7.1 schema). No transition occurs without an event. No transition occurs from narrative, intent, or inference. | Determinism. Auditability. |
| **INV-CLO-03** | State transitions are forward-effective only. A connection that was ACTIVE at time T is counted as ACTIVE at T regardless of subsequent transitions. No retroactive state change. | E1 — No Retroactive Changes. |
| **INV-CLO-04** | Every state transition emits a downstream signal. No silent transitions. Adjacent OSes always receive notification of lifecycle changes. | E3 — No Invisible Starvation. |
| **INV-CLO-05** | DEACTIVATED is terminal. No transition out. Connection object is immutable post-deactivation. | Structural finality. Prevents zombie connections. |
| **INV-CLO-06** | No transition may operate on "all connections of a customer" as a single event. Any customer-level action must emit per-connection events. | Connection is the atomic unit (Identity). Prevents batch mutations that bypass per-connection gate logic. |
| **INV-CLO-07** | Connection lifecycle state persists through CSP reassignment. Reassignment changes the `csp_id` attribute, not the lifecycle state. An ACTIVE connection remains ACTIVE during and after reassignment. | Separation of allocation truth (D&A OS) from lifecycle truth (CL OS). |
| **INV-CLO-08** | PAUSED is a generic structural state meaning "service temporarily unavailable." In v1.2, the only implemented pause trigger is `RECHARGE_EXPIRED` (CSP recharge) and the only resume trigger is `RECHARGE_CONFIRMED`. No composable hold_flags in v1.2. Future pause causes may be added via amendment per INV-CLO-14. | Single pause model matches RWGKN prepaid reality. Composable holds preserved as future design if multiple pause causes are introduced. |
| **INV-CLO-09** | Reactivation (PAUSED -> ACTIVE) requires an explicit event that satisfies gate conditions for the recorded pause reason. No auto-resume from elapsed time, heuristics, or inference. | Event-based determinism. No implicit state changes. |
| **INV-CLO-10** | Duplicate events (same `event_id`) are logged and discarded. No state change. No duplicate signals emitted. | Idempotency. |
| **INV-CLO-11** | Every connection object carries `connection_id`, `customer_id`, `csp_id`, `zone_id`, `current_state`, `state_timestamp`, `pause_reason` (set when PAUSED, null otherwise), and full event history. No connection exists without these attributes. | Completeness. Auditability. |
| **INV-CLO-12** | CL OS does not evaluate business logic, commercial viability, or behavioral prediction. It processes events and produces state transitions. If a valid event arrives and gate conditions are met, the transition occurs. | Scope discipline. CL OS is a state machine, not a decision engine. |
| **INV-CLO-13** | Event history is append-only and cannot be mutated, overwritten, or deleted. Every event that enters CL OS — whether it triggers a transition, is rejected, or is discarded as duplicate — is permanently recorded with its original `event_id`, `timestamp`, and payload. | Audit integrity. Immutable history ensures every state can be reconstructed and every decision can be traced. |
| **INV-CLO-14** | No backward-incompatible state name, signal name, or event schema change may occur without version bump and cross-OS contract validation against all consuming OSes. This OS goes live after 8 locked OSes that already consume assumed connection signals; breaking changes require bilateral compatibility check. | Integration safety. Protects locked OS contracts. |
| **INV-CLO-15** | Under no circumstance may RECHARGE_VALIDATOR emit more than one RECHARGE_CONFIRMED per connection per 30-day recharge window. Entitlement is once per validated recharge period. Enforcement is at RECHARGE_VALIDATOR level, not CL OS level. **Anchor:** BDN-CL-01, BDN-CO-01. | Recharge idempotency. Prevents double-resume and double-entitlement. |

---

## S9 Trade-offs

| ID | Trade-off | What We Chose | What We Gave Up | Why |
|---|---|---|---|---|
| **TRD-CLO-01** | Independent connections vs. parent-child hierarchy | Independent connection objects with `customer_id` as data attribute | Cannot structurally enforce "pause all connections for customer X" as a single OS operation | Identity says connection is atomic unit. Parent-child injects governance complexity into all 9+ locked OSes. Customer-level batch actions are execution-layer (emit per-connection events). |
| **TRD-CLO-02** | Single PAUSED state vs. sub-states per reason | Single PAUSED state. In v1.2, only one pause trigger exists (RECHARGE_EXPIRED). | Cannot structurally distinguish between pause types at state level (all are PAUSED) | Structural reality is identical: not active, not stock, not measured. In v1.2 with single trigger, sub-states are unnecessary. If multiple triggers are introduced later, composable hold_flags (designed in v1.0) can be reintroduced. |
| **TRD-CLO-03** | Composable holds (v1.0) vs. single-reason model (v1.1+) | Single-reason in v1.2 — only `RECHARGE_EXPIRED` triggers pause, only `RECHARGE_CONFIRMED` resumes. No hold_flags. | Cannot stack multiple pause causes in v1.2 | RWGKN v1.0 has only one pause cause (recharge lapse). No auto-debit, no customer pause feature, no system holds. Composable model was over-engineering. Preserved as documented future design for when multiple causes exist. |
| **TRD-CLO-04** | Event-based resume only vs. auto-resume | Explicit event required for all resume paths | Cannot auto-resume after fixed time or when conditions change | Prevents implicit state changes. System must affirmatively determine readiness, not assume it. Matches pattern: system is event-driven, not time-driven. |
| **TRD-CLO-05** | Deactivation timeout (P77) as sole completion trigger | PENDING_DEACTIVATION completes on timeout P77 only. In v1.3, the early-completion branch (all downstream confirmed) is removed — timeout is the only path to DEACTIVATED. | Downstream processes cannot accelerate deactivation by confirming early. | Guarantees deterministic closure. Prevents hanging lifecycle. Early-completion branch deferred until canonical compensation-completion contract exists in event registry. Downstream OSes handle their own processes independently of CL OS reaching DEACTIVATED. |
| **TRD-CLO-06** | Resume intent as execution-layer vs. structural state | Execution-layer metadata | No structural "PENDING_REACTIVATION" state visible to other OSes | No locked OS needs to know about intent to resume. Structural reality unchanged while paused. Product surface + CRM handle UX. |
| **TRD-CLO-07** | PENDING_INSTALL -> REQUESTED on failure vs. new FAILED state | Return to REQUESTED (same object, retry via D&A OS) | No distinct "failed" state for analytics | D&A OS retry logic (P50) already handles retry counting. A separate FAILED state would duplicate D&A retry tracking. Failed install is structurally "needs allocation again." |

---

## S10 Structural Assumptions

| ID | Assumption | Risk if Wrong | Mitigation |
|---|---|---|---|
| **ASM-CLO-01** | D&A OS emits `ALLOCATION_ACCEPTED` with `connection_id` that matches a REQUESTED connection in CL OS. | Allocation completes but CL OS doesn't transition — connection stuck in REQUESTED. | Validate signal contract during integration. CL OS logs unmatched events for review. |
| **ASM-CLO-02** | RECHARGE_VALIDATOR (system surface) emits `RECHARGE_EXPIRED` and `RECHARGE_CONFIRMED` as discrete CSP recharge events per connection, machine-verifiable, with traceability fields (`recharge_reference_id`, `expiry_timestamp` / `confirmation_timestamp`). RECHARGE_CONFIRMED includes `detection_source` field (CSP or TELEMETRY). | Non-per-connection events would violate INV-CLO-06. | RECHARGE_VALIDATOR is an interim authority. Roadmap: dedicated Customer Recharge Authority OS. Confirm validator emits per-connection events during integration. |
| **ASM-CLO-03** | Installation completion is system-verifiable (not purely self-reported by CSP). | Self-reported installs -> ghost activations -> inflated stock -> incorrect compensation. | Validation may include device telemetry confirmation from Custody OS, customer confirmation, or automated network check. Exact mechanism TBD per implementation. |
| **ASM-CLO-04** | All consuming OSes (Compensation, Quality, Capacity, D&A, Custody) subscribe to CL OS signals and process them. | Unsubscribed OS operates on stale connection data. | Each OS's interface contract (S7) must list CL OS signals as reads-from. Verify during integration. |
| **ASM-CLO-05** | `connection_id` is globally unique and immutable. No reuse after deactivation. | ID reuse -> ghost connections, incorrect audit trails. | System-generated UUID. No manual ID creation. No recycling. |
| **ASM-CLO-06** | Events from execution surfaces are reliably delivered (at-least-once). | Lost events -> connection stuck in wrong state. | Idempotency (INV-CLO-10) handles duplicates. Event queue must have at-least-once delivery guarantee. Lost events detectable via state-timeout monitoring (P74, P75 etc.). |
| **ASM-CLO-07** | RECHARGE_VALIDATOR emits `RECHARGE_EXPIRED` and `RECHARGE_CONFIRMED` as paired lifecycle signals per connection. Every `RECHARGE_EXPIRED` must eventually be followed by either `RECHARGE_CONFIRMED` or timeout P76. RECHARGE_VALIDATOR enforces one RECHARGE_CONFIRMED per connection per 30-day window (INV-CLO-15). | Orphaned lapse -> connection permanently paused. | Timeout P76 provides backstop. Dashboard OS monitors connections paused beyond expected duration. |

---

## S11 Feedback Loops

### LOOP-CLO-01: Connection Activation -> Recharge Eligibility -> Compensation -> CSP Behavior

```
Connection transitions REQUESTED -> PENDING_INSTALL -> ACTIVE
  -> RECHARGE_VALIDATOR: connection now eligible for recharge validation
    -> Valid recharges -> Compensation OS: earnings accrue
      -> CSP incentivized to complete installs promptly
        -> Faster activation -> higher quality measurement surface
          -> Quality OS: more data -> better SLA assessment
```

**Design intent:** Prompt activation is economically rational for CSPs — only ACTIVE connections generate recharge events that drive earnings. Natural incentive without system coercion.

**Risk:** CSPs may rush installations to activate faster. Mitigated by Quality OS SLA measurement beginning at activation — poor installs surface quickly.

### LOOP-CLO-02: Pause -> Recharge Ineligibility -> Economic Signal -> Resume Incentive

```
Connection transitions ACTIVE -> PAUSED
  -> RECHARGE_VALIDATOR: connection no longer eligible for recharge validation
    -> No new recharge events -> Compensation OS: no new earnings accrue for this connection
      -> CSP has incentive to resolve service issues (if pause was quality-related)
  -> Customer has incentive to resolve payment (if pause was payment-related)
    -> Resume event -> ACTIVE -> recharge eligibility restored
```

**Design intent:** Pause has natural economic consequences (no recharges = no earnings) that create resume incentive without system coercion or stacking penalties.

### LOOP-CLO-03: Deactivation -> Capacity Signal -> Strategy Response

```
Connections deactivate in a zone
  -> Capacity OS: active count drops
    -> ZONE_SUPPLY_PRESSURE signal changes
      -> Strategy layer: may decide to invest in retention (execution layer) or recruit capacity (strategy decision)
```

**Design intent:** Deactivation trends create visible system pressure. Response is strategy-layer, not CL OS. CL OS does not try to prevent deactivation.

### LOOP-CLO-04: Install Failure -> Retry -> Allocation Pressure

```
PENDING_INSTALL -> REQUESTED (install failed)
  -> D&A OS: retry allocation
    -> If repeated failures: D&A OS retry exhaustion (P50) -> ALLOC_STATE_ROUTING_FAILURE
      -> Capacity OS: supply pressure signal
        -> Strategy response
```

**Design intent:** Install failures don't silently vanish. They create allocation pressure that surfaces to strategy.

---

## S12 Failure Modes & Rollback

| ID | Failure Mode | Trigger | System Behavior | Rollback / Recovery |
|---|---|---|---|---|
| **FM-CLO-01** | **Connection stuck in REQUESTED** | No `ALLOCATION_ACCEPTED` received within P75 | System emits `REQUEST_EXPIRED` event. Connection transitions to DEACTIVATED. | Customer may submit new connection request. Original request is not recoverable. |
| **FM-CLO-02** | **Connection stuck in PENDING_INSTALL** | No `INSTALLATION_COMPLETE` within P74 | System emits `INSTALLATION_FAILED` (timeout). Connection returns to REQUESTED. D&A OS retry logic applies. | After P78 retries exhausted, connection flagged for ops review via Dashboard OS. Ops may investigate and emit a structural event request (e.g., `SYSTEM_DEACTIVATION`); ops does not directly set connection state. Connection remains REQUESTED until explicit event resolution. After P78 exhaustion, further `INSTALLATION_FAILED` events for this connection are rejected — no silent retry loop. A new service attempt requires a new `CONNECTION_REQUEST` creating a new `connection_id`. |
| **FM-CLO-03** | **Connection stuck in PAUSED** | No resume event received. Pause exceeds P76. | System emits `PAUSE_DURATION_EXCEEDED`. Connection transitions to PENDING_DEACTIVATION. | Customer can submit new connection request after deactivation completes. P76 is the backstop against indefinite pause. |
| **FM-CLO-04** | **Connection stuck in PENDING_DEACTIVATION** | Downstream processes (settlement, custody) do not confirm completion within P77 | Connection transitions to DEACTIVATED regardless. Downstream OSes handle their own incomplete process recovery. | P77 timeout prevents permanent limbo. Custody OS and Compensation OS have their own failure modes for unresolved processes. |
| **FM-CLO-05** | **Duplicate event received** | Same `event_id` arrives twice | Logged and discarded. No state change. No duplicate signal. | Idempotency by design (INV-CLO-10). |
| **FM-CLO-06** | **Out-of-sequence event** | Event arrives for a transition not valid from current state (e.g., `INSTALLATION_COMPLETE` for a PAUSED connection) | Event is rejected. Logged with current state and attempted transition. Alert to Dashboard OS. | No state change. Source system is notified of rejection via error signal. |
| **FM-CLO-07** | **Unrecognized event type** | Event arrives with event_type not in S7.3 taxonomy | Event is rejected and logged. Alert to Dashboard OS. | No state change. Source system notified. May indicate integration error. |
| **FM-CLO-08** | **Orphaned pause (recharge expired, no recharge ever arrives)** | RECHARGE_VALIDATOR emits `RECHARGE_EXPIRED` but customer never recharges | P76 backstop: pause duration exceeded -> PENDING_DEACTIVATION. Dashboard OS monitors long-paused connections for ops visibility. | This is the normal lapse-to-deactivation path for customers who abandon their connection. P76 prevents indefinitely paused connections. |
| **FM-CLO-09** | **Non-per-connection recharge event** | Any emitter sends recharge lifecycle events without valid per-connection `connection_id` | CL OS rejects: event missing valid `connection_id`. Logged. Alert to Dashboard OS. | Emitter must emit per-connection events per INV-CLO-06. Integration fix required. |
| **FM-CLO-10** | **Install validation fails** | CSP reports installation complete but system verification fails | CL OS does not transition PENDING_INSTALL -> ACTIVE. Verification failure logged. CSP notified via Dashboard. | Connection remains PENDING_INSTALL. CSP must re-attempt installation and submit new completion event. |
| **FM-CLO-11** | **SYSTEM_DEACTIVATION from unauthorized source** | Execution surface, ops tooling, or Enforcement OS emits SYSTEM_DEACTIVATION directly into CL OS | CL OS rejects: only Exit OS and internal timeout engine are permitted SYSTEM_DEACTIVATION emitters. Event logged with rejection reason. Alert to Dashboard OS. | Ops must route deactivation request through Exit OS. Enforcement OS must act through Exit OS chain (Chain B). No direct system kill from execution layer or Enforcement OS. |
| **FM-CLO-12** | **SYSTEM_DEACTIVATION with missing traceability** | SYSTEM_DEACTIVATION arrives without valid `trigger_reference_id` or `trigger_os` | CL OS rejects: mandatory traceability fields missing. Event logged. Alert to Dashboard OS. | Source OS must re-emit with valid traceability. Prevents untraceable system kills. |

### Degraded Mode Principles (Consistent with D&A OS)

1. **Last-known-good state** is used when upstream signal source is unavailable. Never estimate.
2. **All degraded-mode decisions are flagged** in audit log with degraded reason.
3. **No permanent state transitions** occur during degraded mode for transitions requiring upstream verification. If CL OS cannot verify a gate condition because upstream OS is unavailable, the transition is queued, not executed. Degraded mode blocks upstream-verification-dependent transitions only; internal timeout events (P74-P77) are deterministic and still execute because they do not depend on upstream signal availability. Queued events must preserve their original `event_id` and `timestamp`; on re-evaluation after degraded mode resolves, queued events are processed in original chronological order. This prevents ordering inversion after degraded periods.
4. **Degraded mode auto-resolves** when upstream signal restores. Queued events are re-evaluated.
5. **Timeout backstops** (P74-P77) are internal deterministic events, not upstream-dependent. They remain active during degraded mode.

---

## Appendix A: Event Payload Specifications

**Status:** LOCKED (v1.3)
**Date:** March 23, 2026

### Purpose

This appendix defines the exact payload schema for every inbound event and outbound signal in CL OS. These are the structural contracts that adjacent OSes and execution surfaces must conform to. No ad hoc field invention is permitted after lock.

**Rules:**
- All fields marked **required** must be present. Missing required fields -> event rejected (FM-CLO-07).
- All fields marked **conditional** must be present when their condition applies.
- `event_id` is the global idempotency key for all inbound events (INV-CLO-10).
- `signal_id` is the global unique identifier for all outbound signals.
- All timestamps are ISO-8601 UTC.
- All IDs are system-generated UUIDs (INV-CLO-05 for `connection_id`).
- Event history is append-only and immutable (INV-CLO-13).
- **Timestamp tie-breaking:** When multiple events share identical timestamps for the same connection, the precedence order from S7.5 applies. If both `event_type` and `timestamp` are identical (true duplicate type), `event_id` lexicographic order determines processing order as a deterministic tie-breaker.

### Part 1: Inbound Event Payloads

#### Base Schema (All Inbound Events)

Every inbound event MUST include these fields:

| Field | Type | Required | Description |
|---|---|---|---|
| `event_id` | string (UUID) | Required | Unique idempotency key. Idempotency is enforced per `connection_id + event_id` — duplicate events with the same `event_id` for the same connection are logged and discarded without altering state. |
| `event_type` | enum | Required | One of the 17 event types defined in S7.3. |
| `connection_id` | string (UUID) | Required (except E-01) | Target connection object. Must match an existing connection. **Exception:** For `CONNECTION_REQUEST` (E-01), this field must be absent — CL OS generates a new `connection_id` on receipt. |
| `timestamp` | string (ISO-8601 UTC) | Required | Event origination time. Used for ordering and precedence. |
| `source_os` | string | Required | Originating OS identifier or `"EXECUTION_SURFACE"`. |
| `source_surface` | string | Conditional | Required when `source_os = "EXECUTION_SURFACE"`. One of: `CUSTOMER_APP`, `CSP_APP`, `OPS_SYSTEM`. |
| `event_version` | string | Required | Schema version for this event type, using semantic versioning (e.g., `"1.0"`, `"1.1"`, `"2.0"`). Consumers must reject events with unsupported major versions and may accept higher minor versions if unknown fields are safely ignored. Field additions must be backward compatible and must not change existing field semantics. This enables event schema evolution without breaking existing consumers. |

#### Source Authority Matrix

This matrix defines the only permitted emitters for each event type. Any event received from a source not listed for that event type is rejected, logged, and alerts Dashboard OS.

Not all sources may emit all event types. This matrix enforces governance boundaries — execution surfaces cannot spoof OS-layer events.

| Event Type | Execution Surfaces (CUSTOMER_APP, CSP_APP, OPS_SYSTEM) | D&A OS | RECHARGE_VALIDATOR (system surface) | Exit OS | Custody OS | System (timeout engine) |
|---|---|---|---|---|---|---|
| `CONNECTION_REQUEST` | CUSTOMER_APP | — | — | — | — | — |
| `ALLOCATION_ACCEPTED` | — | Yes | — | — | — | — |
| `INSTALLATION_COMPLETE` | CSP_APP | — | — | — | — | — |
| `INSTALLATION_FAILED` | CSP_APP (except TIMEOUT_P74) | — | — | — | — | Yes (TIMEOUT_P74 only) |
| `USER_DEACTIVATION_REQUEST` | CUSTOMER_APP | — | — | — | — | — |
| `USER_CANCELLATION` | CUSTOMER_APP | — | — | — | — | — |
| `RECHARGE_EXPIRED` | Rejected | — | Yes (ONLY) | — | — | — |
| `RECHARGE_CONFIRMED` | Rejected | — | Yes (ONLY) | — | — | — |
| `SYSTEM_DEACTIVATION` | Rejected | — | — | Yes | — | Yes |
| `DEACTIVATION_COMPLETE` | — | — | — | — | — | Yes |
| `REQUEST_EXPIRED` | — | — | — | — | — | Yes |
| `REASSIGNMENT_COMPLETE` | — | Yes | — | — | — | — |
| `PAUSE_DURATION_EXCEEDED` | — | — | — | — | — | Yes |

**Removed from v1.0:** `SYSTEM_HOLD` and `ENFORCEMENT_HOLD_LIFTED` (SYSTEM_HOLD reserved for future minor bump once Connection Risk Hold Authority exists). Payment OS and Enforcement OS removed as emitter columns (Payment OS is CSP settlement; Enforcement OS is CSP-level posture — neither emits per-connection events into CL OS).

**Enforcement rule:** CL OS must validate `source_os` and `source_surface` against this matrix for every inbound event. An event from an unauthorized source is rejected, logged, and alerts Dashboard OS. This is a hard governance boundary — no exception path.

---

#### E-01: CONNECTION_REQUEST

Creates a new connection object in REQUESTED state.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `customer_id` | string (UUID) | Required | Customer requesting the connection. Data attribute, not governance relationship. |
| `zone_id` | string | Required | Requested service zone. Must match a valid ZONE_DEFINITION in Capacity OS. |
| `service_address` | object | Required | Physical address for connection. Fields: `address_line`, `city`, `state`, `pincode`, `lat`, `lng`. |
| `plan_id` | string | Required | Requested service plan. Must match a valid plan in pricing authority (L0 P3). |
| `booking_fee_confirmed` | boolean | Required | Must be `true`. CL OS does not accept requests without execution-layer pre-gate confirmation. CL OS does not verify payment — it trusts this flag from the execution surface. |

**Validation rules:**
- `connection_id` is system-generated on receipt (not provided by source).
- `zone_id` must exist in Capacity OS ZONE_DEFINITION. If invalid -> event rejected.
- CL OS trusts execution-layer validation for `customer_id`; an invalid `customer_id` is a contract violation by the source, not a CL OS validation failure.
- No duplicate `CONNECTION_REQUEST` for same `customer_id` + `service_address` + `plan_id` within a configurable dedup window (implementation-defined, not OS-governed).

**Emits:** `CL_CONNECTION_REQUESTED`

---

#### E-02: ALLOCATION_ACCEPTED

D&A OS confirms CSP has accepted the assignment.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `csp_id` | string (UUID) | Required | Assigned CSP. |
| `allocation_id` | string (UUID) | Required | D&A OS allocation reference for traceability. |
| `zone_id` | string | Required | Confirmed service zone. |
| `acceptance_timestamp` | string (ISO-8601 UTC) | Required | When CSP accepted. Must be <= `timestamp`. |

**Validation rules:**
- `connection_id` must be in REQUESTED state. Otherwise -> rejected (FM-CLO-06).
- `connection_id` must not be DEACTIVATED (hard gate per T9 — REQUEST_EXPIRED may have fired).
- `csp_id` must be a valid, non-suspended CSP in Capacity OS zone eligibility.

**Emits:** `CL_STATE_CHANGED(REQUESTED -> PENDING_INSTALL)`

---

#### E-03: INSTALLATION_COMPLETE

CSP reports installation complete. Requires system verification before ACTIVE transition.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `csp_id` | string (UUID) | Required | CSP who performed installation. Must match assigned `csp_id`. |
| `device_id` | string (UUID) | Required | Installed device identifier. Must match a device in Custody OS. |
| `verification_type` | enum | Required | Type of system verification: `DEVICE_HANDSHAKE`, `CUSTOMER_CONFIRMATION`, `NETWORK_CHECK`, `MULTI_FACTOR`. |
| `verification_evidence` | object | Required | Evidence payload. Structure depends on `verification_type`. Minimum: `{verified: true, method: string, verified_at: ISO-8601}`. |
| `install_timestamp` | string (ISO-8601 UTC) | Required | When physical installation was completed. |

**Validation rules:**
- `connection_id` must be in PENDING_INSTALL state. Otherwise -> rejected.
- `csp_id` must match the CSP assigned in ALLOCATION_ACCEPTED. Mismatch -> rejected.
- `install_timestamp` must be within P74 (`T_install_window`) of PENDING_INSTALL entry. Otherwise -> rejected (treated as timeout).
- `verification_evidence.verified` must be `true`. If `false` or missing -> treated as INSTALLATION_FAILED.
- `verification_evidence.method` must correspond to the declared `verification_type`. Mismatched combinations (e.g., `verification_type = DEVICE_HANDSHAKE` with `verification_evidence.method = "customer_sms"`) are rejected as malformed payloads.
- State-scoped precedence (S7.5): if `INSTALLATION_COMPLETE` and `INSTALLATION_FAILED` share timestamp, COMPLETE wins iff verification passes (i.e., `verification_evidence.verified == true`); otherwise INSTALLATION_FAILED applies.

**Emits:** `CL_CONNECTION_ACTIVATED`

**Note on DEVICE_DEPLOYED:** Custody OS `DEVICE_DEPLOYED` events are supporting evidence only and must not emit any CL state transition or stock signal. `DEVICE_DEPLOYED` is never sufficient alone to trigger PENDING_INSTALL -> ACTIVE. It may serve as one component of `verification_evidence` within an `INSTALLATION_COMPLETE` event.

---

#### E-04: INSTALLATION_FAILED

Installation could not be completed. Connection returns to REQUESTED for retry.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `csp_id` | string (UUID) | Required | CSP who attempted installation. |
| `failure_reason` | enum | Required | `CSP_REPORTED_FAILURE`, `TIMEOUT_P74`, `VERIFICATION_FAILED`, `CUSTOMER_REFUSED`, `ACCESS_DENIED`. **`TIMEOUT_P74` is system-generated only** — execution surfaces may not emit this reason. If received from an execution surface with `failure_reason = TIMEOUT_P74` -> rejected. |
| `failure_detail` | string | Optional | Free-text detail for audit. Not consumed structurally. |
| `retry_count` | integer | Required | Current count of PENDING_INSTALL -> REQUESTED cycles for this `connection_id`. |
| `failure_subreason_code` | string | Optional | Extensible sub-reason under primary failure_reason. Examples: `CSP_NO_SHOW`, `COVERAGE_NOT_FEASIBLE`, `CUSTOMER_CANCELLED`, `PRICE_CONFUSION`, `SCHEDULE_CONFLICT`, `DEVICE_UNAVAILABLE`, `BACKHAUL_ISSUE`. |
| `failure_subreason_source` | enum | Optional (required if subreason present) | `CUSTOMER`, `CSP`, or `SYSTEM`. Who reported the sub-reason. |
| `failure_subreason_confidence` | enum | Optional (required if subreason present) | `HIGH`, `MEDIUM`, or `LOW`. |

**Validation rules:**
- `connection_id` must be in PENDING_INSTALL state. Otherwise -> rejected.
- If `retry_count` >= P78 (`N_install_retry_max`): event is accepted for this transition, but connection enters REQUESTED with a `retry_exhausted = true` flag. Further `INSTALLATION_FAILED` events for this connection are rejected (no silent retry loop per FM-CLO-02). New attempt requires new `CONNECTION_REQUEST`.

**Emits:** `CL_STATE_CHANGED(PENDING_INSTALL -> REQUESTED)` with `entry_reason = RETRY`, `retry_count`.

---

#### E-05: USER_PAUSE_REQUEST — REMOVED FROM v1.1

**Removed.** No customer-facing "pause feature" exists in v1.2. PAUSED is a structural lifecycle state entered only via `RECHARGE_EXPIRED`. If customer-initiated pause is introduced in the future, this event will be re-added via amendment.

---

#### E-06: RECHARGE_EXPIRED

RECHARGE_VALIDATOR signals that the CSP ISP recharge period has expired without renewal for this connection.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | `source_os` = `"RECHARGE_VALIDATOR"` |
| `recharge_reference_id` | string (UUID) | Required | Reference to the expired recharge period for traceability. |
| `expiry_timestamp` | string (ISO-8601 UTC) | Required | When the recharge period ended. |

**Validation rules:**
- `connection_id` must be in ACTIVE state. If already PAUSED -> drop + log (idempotent no-op). If DEACTIVATED/REQUESTED/PENDING_INSTALL -> rejected.
- Must be a per-connection event (INV-CLO-06).
- `source_os` must be `RECHARGE_VALIDATOR` — execution surfaces and other OSes rejected.

**On ACTIVE -> PAUSED transition:**
- Sets `pause_reason = RECHARGE_EXPIRED`.
- Starts P76 timer.

**Emits:** `CL_CONNECTION_PAUSED(connection_id, csp_id, pause_reason=RECHARGE_EXPIRED, timestamp)`

---

#### E-07: SYSTEM_HOLD — REMOVED FROM v1.0

**Reserved for future minor version bump.** SYSTEM_HOLD will be re-introduced when a Connection Risk Hold Authority is defined (customer fraud, device investigation, safety incidents). Adding SYSTEM_HOLD must be backward-compatible per INV-CLO-14.

---

#### E-08: USER_RESUME_REQUEST — REMOVED FROM v1.1

**Removed.** No customer-facing "pause feature" or explicit resume action exists in v1.2. Resume is triggered by `RECHARGE_CONFIRMED` — the customer recharges, and service resumes. If customer-initiated resume is introduced in the future, this event will be re-added via amendment.

---

#### E-09: RECHARGE_CONFIRMED

RECHARGE_VALIDATOR signals a valid CSP ISP recharge received for this connection.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | `source_os` = `"RECHARGE_VALIDATOR"` |
| `recharge_reference_id` | string (UUID) | Required | Reference to the new recharge for traceability. |
| `confirmation_timestamp` | string (ISO-8601 UTC) | Required | When the recharge was confirmed valid. |
| `recharge_period_days` | integer | Required | Duration of the recharge period (e.g., 28 days). |
| `detection_source` | enum | Required | `CSP` or `TELEMETRY`. Indicates which channel detected the recharge. If TELEMETRY, log as behavioral signal (CSP did not confirm directly). |

**Validation rules:**
- `connection_id` must be in PAUSED state. If already ACTIVE -> drop + log (idempotent no-op). If DEACTIVATED -> rejected.
- `source_os` must be `RECHARGE_VALIDATOR`.

**On PAUSED -> ACTIVE transition:**
- Clears `pause_reason`.
- Cancels P76 timer.

**Emits:** `CL_CONNECTION_ACTIVATED(connection_id, csp_id, zone_id, timestamp, activation_source=RESUME)`

---

#### E-10: ENFORCEMENT_HOLD_LIFTED — REMOVED FROM v1.0

**Removed.** Enforcement OS does not emit per-connection holds. Enforcement affects connections via D&A OS (Chain A: reassignment) and Exit OS (Chain B: system deactivation). Will be re-introduced with SYSTEM_HOLD if a Connection Risk Hold Authority is defined in a future version.

---

#### E-11: USER_DEACTIVATION_REQUEST

Customer requests permanent service termination.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `customer_id` | string (UUID) | Required | Must match the `customer_id` on the connection object. |
| `deactivation_reason` | enum | Required | `CUSTOMER_CHOICE`, `RELOCATION`, `COST`, `SERVICE_DISSATISFACTION`, `OTHER`. |

**Validation rules:**
- `connection_id` must be in ACTIVE or PAUSED state.
- P10 — Exit Easier Than Violation: this request is always accepted from valid states. No blocking gate.

**Emits:** `CL_DEACTIVATION_INITIATED`

---

#### E-12: SYSTEM_DEACTIVATION

System-triggered permanent termination (automated only — see S7.3 "System" source definition).

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `trigger_os` | string | Required | Which OS triggered: `EXIT_OS`, `ENFORCEMENT_OS`. |
| `trigger_reference_id` | string (UUID) | Required | Reference to the triggering event in the source OS. |
| `deactivation_reason` | enum | Required | `EXIT_REALLOCATION_FAILURE`, `ENFORCEMENT_TERMINAL_ACTION`, `SYSTEM_TIMEOUT`. |

**Validation rules:**
- `connection_id` must be in any non-terminal state: REQUESTED, PENDING_INSTALL, ACTIVE, or PAUSED. If DEACTIVATED or PENDING_DEACTIVATION -> rejected.
- `trigger_os` must be a recognized OS identifier. **Source restriction (hard):** `SYSTEM_DEACTIVATION` may only be emitted by Exit OS or the internal timeout engine. Enforcement OS does not emit directly into CL OS (acts through Exit OS chain). If `source_os = "EXECUTION_SURFACE"` -> rejected. If `source_os = "ENFORCEMENT_OS"` -> rejected. Ops tooling may not emit this event directly — ops must request through Exit OS.
- **Mandatory traceability (hard):** `trigger_reference_id` is required and must point to a real upstream record in the source OS. Missing or invalid reference -> rejected.
- `deactivation_reason` must be one of the enumerated structural reasons. No free text. No custom reasons.

**Emits:** `CL_DEACTIVATION_INITIATED`

---

#### E-13: DEACTIVATION_COMPLETE

Timeout P77 reached. In v1.3, DEACTIVATION_COMPLETE is timer-generated only. Early-completion path deferred.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `completion_type` | enum | Required | `TIMEOUT_P77` (deactivation timeout reached). |
| `completion_timestamp` | string (ISO-8601 UTC) | Required | When deactivation finalized. |

**Validation rules:**
- `connection_id` must be in PENDING_DEACTIVATION state.
- `completion_type` is always `TIMEOUT_P77` in v1.3. CL OS transitions to DEACTIVATED on timeout. Downstream OSes continue their own processes independently (per T8 note).

**Emits:** `CL_CONNECTION_DEACTIVATED`

---

#### E-14: REQUEST_EXPIRED

System timeout — no allocation within P75 window.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `expiry_reason` | enum | Required | `TIMEOUT_P75` (standard expiry) or `NO_ELIGIBLE_CSP` (Capacity OS confirmed no capacity). |
| `elapsed_duration` | string (ISO-8601 duration) | Required | Time elapsed since CONNECTION_REQUEST. |
| `failure_subreason_code` | string | Optional | Extensible sub-reason. Examples: `CSP_NO_SHOW`, `COVERAGE_NOT_FEASIBLE`. |
| `failure_subreason_source` | enum | Optional (required if subreason present) | `CUSTOMER`, `CSP`, or `SYSTEM`. |
| `failure_subreason_confidence` | enum | Optional (required if subreason present) | `HIGH`, `MEDIUM`, or `LOW`. |

**Validation rules:**
- `connection_id` must be in REQUESTED state.
- Precedence: REQUEST_EXPIRED outranks concurrent ALLOCATION_ACCEPTED at same timestamp (S7.5).

**Emits:** `CL_CONNECTION_DEACTIVATED` with `completion_type = PRE_INSTALL`. D&A OS must release any pending allocation holds and reject late accepts (T9). Downstream consumers must interpret `PRE_INSTALL` to mean no active service was ever delivered — no settlement, no custody recovery, only potential booking fee refund (Payment OS).

---

#### E-15: USER_CANCELLATION

Customer cancels before installation.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `customer_id` | string (UUID) | Required | Must match the `customer_id` on the connection object. |
| `cancellation_reason` | enum | Required | `CUSTOMER_CHOICE`, `CHANGED_MIND`, `FOUND_ALTERNATIVE`, `OTHER`. |

**Validation rules:**
- `connection_id` must be in REQUESTED state. If in PENDING_INSTALL or later -> rejected (must use USER_DEACTIVATION_REQUEST instead).

**Emits:** `CL_CONNECTION_DEACTIVATED` with `completion_type = PRE_INSTALL`.

---

#### E-16: REASSIGNMENT_COMPLETE

D&A OS confirms connection reassigned to new CSP.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `old_csp_id` | string (UUID) | Required | Previous CSP. |
| `new_csp_id` | string (UUID) | Required | Newly assigned CSP. |
| `reassignment_reason` | enum | Required | `EXIT_TRIGGERED`, `ENFORCEMENT_TRIGGERED`, `CAPACITY_TRIGGERED`, `QUALITY_TRIGGERED`. |
| `allocation_id` | string (UUID) | Required | D&A OS allocation reference for new assignment. |

**Validation rules:**
- `connection_id` must be in ACTIVE or PAUSED state (state persists through reassignment per S4.4).
- `old_csp_id` must match current `csp_id` on connection object. Mismatch -> rejected + alert.
- This is an attribute update, NOT a state transition. `csp_id` updates; `current_state` does not change.
- Reassignment does not alter `pause_reason`. If connection is PAUSED, the pause persists through reassignment unchanged.

**Emits:** `CL_CSP_CHANGED`

---

#### E-17: PAUSE_DURATION_EXCEEDED

System timeout — pause exceeded P76 maximum.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `pause_start_timestamp` | string (ISO-8601 UTC) | Required | When ACTIVE -> PAUSED first occurred (P76 timer start). |
| `elapsed_duration` | string (ISO-8601 duration) | Required | Time elapsed since pause start. |
| `pause_reason` | string | Required | Reason for pause at time of expiry (in v1.2: `RECHARGE_EXPIRED`). |

**Validation rules:**
- `connection_id` must be in PAUSED state.
- Precedence: clearance events outrank PAUSE_DURATION_EXCEEDED at same timestamp (S7.5 rule — clearance at priority #3, pause timeout at priority #4). If `USER_DEACTIVATION_REQUEST` and `PAUSE_DURATION_EXCEEDED` share identical timestamps, `USER_DEACTIVATION_REQUEST` takes precedence (deactivation events at priority #1).
- P76 timer is anchored to first ACTIVE -> PAUSED transition, does not reset on hold addition (S5 P76 rule).

**Emits:** `CL_DEACTIVATION_INITIATED`

---

### Part 2: Outbound Signal Payloads

#### Base Schema (All Outbound Signals)

Every outbound signal MUST include these fields:

| Field | Type | Required | Description |
|---|---|---|---|
| `signal_id` | string (UUID) | Required | Unique signal identifier. |
| `signal_type` | enum | Required | One of the signal types defined in S7.4. |
| `connection_id` | string (UUID) | Required | Connection this signal pertains to. |
| `timestamp` | string (ISO-8601 UTC) | Required | When signal was emitted (= transition timestamp). |
| `previous_state` | enum | Conditional | Connection state before transition. Required for state transitions. Not present for attribute updates. |
| `new_state` | enum | Conditional | Connection state after transition. Required for state transitions. Not present for attribute updates. |
| `csp_id` | string (UUID) | Required | Currently assigned CSP (`null` if REQUESTED and not yet allocated). |
| `zone_id` | string | Required | Connection's zone. |
| `triggered_by_event_id` | string (UUID) | Required | The `event_id` of the inbound event that caused this signal. Full traceability. |

---

#### S-01: CL_CONNECTION_REQUESTED

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `customer_id` | string (UUID) | Required | Customer who requested. |
| `service_address` | object | Required | Physical address (passthrough from CONNECTION_REQUEST). |
| `plan_id` | string | Required | Requested plan. |
| `entry_reason` | enum | Required | `NEW`. Always NEW for this signal. |

**Consumed by:** D&A OS (enters routing as new demand).

---

#### S-02: CL_STATE_CHANGED

Generic state transition signal. Subscribed by all OSes.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `transition_type` | string | Required | Human-readable transition identifier: `T1` through `T9` per S4.3. |
| `entry_reason` | enum | Conditional | Required when `new_state = REQUESTED`: `NEW` or `RETRY`. |
| `retry_count` | integer | Conditional | Required when `entry_reason = RETRY`. Current retry count. |
| `failure_subreason_code` | string | Optional | Extensible sub-reason under primary failure_reason (v1.2). |
| `failure_subreason_source` | enum | Optional (required if subreason present) | `CUSTOMER`, `CSP`, or `SYSTEM` (v1.2). |
| `failure_subreason_confidence` | enum | Optional (required if subreason present) | `HIGH`, `MEDIUM`, or `LOW` (v1.2). |
| `metadata` | object | Optional | Transition-specific context. Not structurally consumed — for audit and Dashboard OS. |

**Consumed by:** All subscribed OSes. D&A OS MUST read `entry_reason` field when `new_state = REQUESTED` — must not infer from `previous_state`.

---

#### S-03: CL_CONNECTION_ACTIVATED

Emitted on any transition INTO ACTIVE state (from PENDING_INSTALL or from PAUSED).

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `activation_source` | enum | Required | `INITIAL` (PENDING_INSTALL -> ACTIVE) or `RESUME` (PAUSED -> ACTIVE). |
| `device_id` | string (UUID) | Conditional | Required on `INITIAL`. Device attached to connection. |

**Consumed by:**
- Compensation OS: stock +1. MUST process only once per signal (idempotency on `signal_id`).
- Quality OS: measurement begins (or resumes).
- Capacity OS: active count +1 per zone.

---

#### S-04: CL_CONNECTION_PAUSED

Emitted on ACTIVE -> PAUSED transition.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `pause_reason` | string | Required | Reason for pause. In v1.2: `RECHARGE_EXPIRED`. |

**Consumed by:**
- Capacity OS: active count -1 per zone.
- Quality OS: measurement pauses.
- Dashboard OS: stock visibility.

---

#### S-05: CL_HOLD_ADDED — REMOVED FROM v1.1

**Removed.** No composable hold_flags in v1.1+. Single pause trigger means no hold additions to already-PAUSED connections.

---

#### S-06: CL_HOLD_REMOVED — REMOVED FROM v1.1

**Removed.** No composable hold_flags in v1.1+. Resume is a single event (RECHARGE_CONFIRMED), not a hold clearance.

---

#### S-07: CL_DEACTIVATION_INITIATED

Emitted on any transition INTO PENDING_DEACTIVATION.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `deactivation_reason` | enum | Required | Passthrough from triggering event: `CUSTOMER_CHOICE`, `EXIT_REALLOCATION_FAILURE`, `ENFORCEMENT_TERMINAL_ACTION`, `PAUSE_DURATION_EXCEEDED`, etc. |
| `deactivation_source` | enum | Required | `USER_INITIATED` or `SYSTEM_INITIATED`. |
| `hold_flags_at_deactivation` | array of strings | Conditional | Required if transitioning from PAUSED. Snapshot of hold flags. |

**Consumed by:**
- Compensation OS: stock -1 (if from ACTIVE) + settlement triggered. If from PAUSED, stock already decremented — no additional decrement.
- Custody OS: asset recovery initiated.
- D&A OS: allocation released.
- Capacity OS: active count -1 (if from ACTIVE). If from PAUSED, already decremented.

**Critical rule:** This signal includes a `from_state` indicator (via `previous_state` in base schema) so consumers know whether to process stock/capacity decrements. ACTIVE -> PENDING_DEACTIVATION = decrement. PAUSED -> PENDING_DEACTIVATION = no additional decrement.

---

#### S-08: CL_CONNECTION_DEACTIVATED

Terminal signal. Connection lifecycle ended.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `deactivation_reason` | enum | Required | Final reason: `CUSTOMER_CHOICE`, `REQUEST_EXPIRED`, `USER_CANCELLATION`, `SYSTEM_DEACTIVATION`, `PAUSE_DURATION_EXCEEDED`, etc. |
| `completion_type` | enum | Required | `TIMEOUT_P77` or `PRE_INSTALL` (for REQUESTED -> DEACTIVATED paths). |
| `total_active_duration` | string (ISO-8601 duration) | Required | Total time connection spent in ACTIVE state across its entire lifecycle, cumulative across all ACTIVE episodes (including resumes after pause). |
| `total_pause_duration` | string (ISO-8601 duration) | Required | Total time connection spent in PAUSED state, cumulative across all pause episodes. |
| `failure_subreason_code` | string | Optional | Extensible sub-reason (v1.2). |
| `failure_subreason_source` | enum | Optional (required if subreason present) | `CUSTOMER`, `CSP`, or `SYSTEM` (v1.2). |
| `failure_subreason_confidence` | enum | Optional (required if subreason present) | `HIGH`, `MEDIUM`, or `LOW` (v1.2). |

**Consumed by:** All OSes (archive confirmation). CL OS reaching DEACTIVATED does not imply downstream processes succeeded — it only finalizes lifecycle state (per T8 note).

---

#### S-09: CL_CSP_CHANGED

Emitted on reassignment. Attribute update, not state transition.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema, `previous_state` and `new_state` both = current state, unchanged)* | | | |
| `old_csp_id` | string (UUID) | Required | Previous CSP. |
| `new_csp_id` | string (UUID) | Required | Newly assigned CSP. |
| `reassignment_reason` | enum | Required | Passthrough from REASSIGNMENT_COMPLETE event. |

**Consumed by:**
- Compensation OS: recalculate CSP stock (old CSP stock -1, new CSP stock +1, but connection was already ACTIVE — net system stock unchanged). Consumers must treat this signal as a stock transfer event, not a lifecycle state change. It must not trigger activation/deactivation logic, settlement, or quality measurement reset.
- Quality OS: measurement attribution shifts to new CSP.

---

### Part 3: Connection Object Schema

The connection object maintained by CL OS carries these attributes at all times (INV-CLO-11):

| Field | Type | Description |
|---|---|---|
| `connection_id` | string (UUID) | Globally unique, immutable, no reuse after deactivation (INV-CLO-05). |
| `customer_id` | string (UUID) | Data attribute, not governance relationship. |
| `csp_id` | string (UUID) / null | Currently assigned CSP. Null if REQUESTED and not yet allocated. Read-only from D&A OS. |
| `zone_id` | string | Connection's zone. Set on CONNECTION_REQUEST. |
| `service_address` | object | Physical address. |
| `plan_id` | string | Active service plan. |
| `current_state` | enum | One of: REQUESTED, PENDING_INSTALL, ACTIVE, PAUSED, PENDING_DEACTIVATION, DEACTIVATED. |
| `state_timestamp` | string (ISO-8601 UTC) | When current state was entered. |
| `pause_reason` | string (nullable) | Null unless PAUSED. In v1.2: `RECHARGE_EXPIRED` is the only valid value. Future pause causes added via amendment. |
| `p76_timer_start` | string (ISO-8601 UTC) / null | Set on first ACTIVE -> PAUSED transition. Not reset on hold addition. Null when not PAUSED. |
| `retry_count` | integer | Count of PENDING_INSTALL -> REQUESTED cycles. Resets to 0 on new connection. |
| `retry_exhausted` | boolean | True if `retry_count` >= P78. |
| `created_at` | string (ISO-8601 UTC) | When connection object was created (CONNECTION_REQUEST timestamp). |
| `deactivated_at` | string (ISO-8601 UTC) / null | When connection reached DEACTIVATED. Null until terminal. |
| `event_history` | array of event objects | Append-only, immutable (INV-CLO-13). Complete record of every event received. |

---

### Part 4: Enum Definitions

#### Connection States
`REQUESTED`, `PENDING_INSTALL`, `ACTIVE`, `PAUSED`, `PENDING_DEACTIVATION`, `DEACTIVATED`

#### Pause Reason
`RECHARGE_EXPIRED` (v1.2 only implemented value)
Future values (via amendment): `USER_PAUSE`, `SYSTEM_HOLD`, `ISP_OUTAGE`

#### Entry Reason
`NEW`, `RETRY`

#### Activation Source
`INITIAL`, `RESUME`

#### Detection Source (v1.2)
`CSP`, `TELEMETRY`

#### Deactivation Reason
`CUSTOMER_CHOICE`, `RELOCATION`, `COST`, `SERVICE_DISSATISFACTION`, `REQUEST_EXPIRED`, `NO_ELIGIBLE_CSP`, `USER_CANCELLATION`, `CHANGED_MIND`, `FOUND_ALTERNATIVE`, `EXIT_REALLOCATION_FAILURE`, `ENFORCEMENT_TERMINAL_ACTION`, `SYSTEM_TIMEOUT`, `PAUSE_DURATION_EXCEEDED`, `OTHER`

#### Verification Type
`DEVICE_HANDSHAKE`, `CUSTOMER_CONFIRMATION`, `NETWORK_CHECK`, `MULTI_FACTOR`

#### Completion Type
`TIMEOUT_P77`, `PRE_INSTALL`

#### Suspension Reason — REMOVED FROM v1.1
Replaced by `RECHARGE_EXPIRED` / `RECHARGE_CONFIRMED` event pair. No suspension reason enum needed — recharge expiry is the only pause cause in v1.2.

#### Hold Reason (Enforcement) — REMOVED FROM v1.0
Reserved for future SYSTEM_HOLD re-introduction.

#### Hold Lift Reason — REMOVED FROM v1.0
Reserved for future SYSTEM_HOLD re-introduction.

#### Installation Failure Reason
`CSP_REPORTED_FAILURE`, `TIMEOUT_P74`, `VERIFICATION_FAILED`, `CUSTOMER_REFUSED`, `ACCESS_DENIED`

#### Failure Sub-Reason Code (v1.2)
`CSP_NO_SHOW`, `COVERAGE_NOT_FEASIBLE`, `CUSTOMER_CANCELLED`, `PRICE_CONFUSION`, `SCHEDULE_CONFLICT`, `DEVICE_UNAVAILABLE`, `BACKHAUL_ISSUE` (extensible)

#### Failure Sub-Reason Source (v1.2)
`CUSTOMER`, `CSP`, `SYSTEM`

#### Failure Sub-Reason Confidence (v1.2)
`HIGH`, `MEDIUM`, `LOW`

#### Reassignment Reason
`EXIT_TRIGGERED`, `ENFORCEMENT_TRIGGERED`, `CAPACITY_TRIGGERED`, `QUALITY_TRIGGERED`

#### Cancellation Reason
`CUSTOMER_CHOICE`, `CHANGED_MIND`, `FOUND_ALTERNATIVE`, `OTHER`

#### Expiry Reason
`TIMEOUT_P75`, `NO_ELIGIBLE_CSP`

---

## Appendix B: State Transition Verification Rules

**Status:** DRAFT v0.3 — Post-lock engineering artifact. Not governance-locked. Updated for OI-CLS-02 and OI-CLS-04 resolutions.
**Date:** March 6, 2026
**Purpose:** Provides engineering with the exact validation logic for each CL OS state transition. This is the bridge between governance (what must be true) and implementation (how to check it).

**Note (v1.2):** This appendix requires update for v1.2 payload changes (detection_source on RECHARGE_CONFIRMED, failure_subreason_code/source/confidence on INSTALLATION_FAILED and REQUEST_EXPIRED). No structural changes to transitions — only payload field additions. Transition logic, gate conditions, and test cases remain valid.

---

### How to Use This Document

For each transition (T1-T11), this appendix defines:
- **Pre-conditions:** what must be true before the transition can fire
- **Validation steps:** ordered checks the system must perform
- **Success path:** what happens if all checks pass
- **Rejection path:** what happens if any check fails
- **Test cases:** minimum set of tests to verify correctness

Governance rules are in the base CL OS document. This appendix translates them into executable logic.

---

### T1: REQUESTED -> PENDING_INSTALL

**Trigger event:** `ALLOCATION_ACCEPTED`

**Pre-conditions:**
1. Connection exists with `current_state = REQUESTED`
2. `connection_id` in event matches an existing connection
3. Connection is not DEACTIVATED (hard gate — REQUEST_EXPIRED may have fired)

**Validation steps:**
1. Check `event_id` not in processed events log -> if duplicate, discard + log
2. Check `source_os = DEMAND_ALLOCATION_OS` -> if wrong source, reject (FM-CLO-11)
3. Check `current_state = REQUESTED` -> if wrong state, reject (FM-CLO-06)
4. Check `csp_id` is valid and eligible in Capacity OS zone
5. Check assignment is not expired (timestamp within acceptable window)

**Success path:**
- Set `current_state = PENDING_INSTALL`
- Set `csp_id` from event
- Set `state_timestamp` to event timestamp
- Start P74 timer (`T_install_window`)
- Emit `CL_STATE_CHANGED(REQUESTED -> PENDING_INSTALL)`

**Rejection path:**
- Log rejection with: event_id, connection_id, current_state, rejection_reason
- Alert Dashboard OS if FM-CLO-06 or FM-CLO-11

**Minimum test cases:**
- Valid ALLOCATION_ACCEPTED for REQUESTED connection -> transitions
- ALLOCATION_ACCEPTED for ACTIVE connection -> rejected (wrong state)
- ALLOCATION_ACCEPTED for DEACTIVATED connection -> rejected (hard gate)
- Duplicate event_id -> discarded
- Wrong source_os -> rejected

---

### T2: PENDING_INSTALL -> ACTIVE

**Trigger event:** `CUSTOMER_INSTALLATION_CONFIRMED` (sole T2 gate — OI-CLS-02 founder decision, March 2026)

**Pre-conditions:**
1. Connection exists with `current_state = PENDING_INSTALL`
2. `csp_id` in event matches assigned CSP

**Validation steps:**
1. Check `event_id` not duplicate
2. Check `source = CUSTOMER_APP` -> if wrong source, reject (FM-CLO-06)
3. Check `current_state = PENDING_INSTALL`
4. Check `confirmed_at` within P74 window from INSTALLATION_COMPLETE timestamp -> if expired, reject + LOG_CONFIRMATION_EXPIRED
5. Check `connection_id` matches a connection in PENDING_INSTALL state

**Note (OI-CLS-02 — March 2026):** T2 gate changed from CSP-reported INSTALLATION_COMPLETE + device verification to customer app confirmation (CUSTOMER_INSTALLATION_CONFIRMED). INSTALLATION_COMPLETE from CSP App is no longer the trigger — it starts the P74 window. Customer confirmation within P74 is the sole activation gate.

**Success path:**
- Set `current_state = ACTIVE`
- Set `state_timestamp`
- Cancel P74 timer
- Emit `CL_CONNECTION_ACTIVATED(activation_source = INITIAL)`
- Consumers: Compensation OS (indirect via recharge eligibility), Quality OS (measurement begins), Capacity OS (active count +1)

**State-scoped precedence:** If `INSTALLATION_COMPLETE` and `INSTALLATION_FAILED` arrive with identical timestamps, `INSTALLATION_COMPLETE` wins iff verification passes.

**Minimum test cases:**
- CUSTOMER_INSTALLATION_CONFIRMED within P74 window -> ACTIVE, CL_CONNECTION_ACTIVATED emitted (activation_source=INITIAL)
- CUSTOMER_INSTALLATION_CONFIRMED from wrong source (not CUSTOMER_APP) -> rejected
- CUSTOMER_INSTALLATION_CONFIRMED after P74 window expires -> rejected + LOG_CONFIRMATION_EXPIRED
- No CUSTOMER_INSTALLATION_CONFIRMED within P74 -> P74 fires -> INSTALLATION_FAILED -> REQUESTED
- CUSTOMER_INSTALLATION_CONFIRMED on ACTIVE connection -> discarded (duplicate)

---

### T3: PENDING_INSTALL -> REQUESTED (Install Failure)

**Trigger event:** `INSTALLATION_FAILED`

**Pre-conditions:**
1. Connection in PENDING_INSTALL
2. If `failure_reason = TIMEOUT_P74`: source must be System (not execution surface)

**Validation steps:**
1. Check `event_id` not duplicate
2. Check `current_state = PENDING_INSTALL`
3. If `failure_reason = TIMEOUT_P74`: check `source_os != EXECUTION_SURFACE`
4. Check `retry_count` < P78 -> if exhausted, set `retry_exhausted = true`

**Success path:**
- Set `current_state = REQUESTED`
- Increment `retry_count`
- Cancel P74 timer
- Emit `CL_STATE_CHANGED(entry_reason = RETRY, retry_count = N)`
- If `retry_exhausted`: flag for ops review, reject further INSTALLATION_FAILED events

**Minimum test cases:**
- Valid install failure, retry count < P78 -> REQUESTED with RETRY
- P74 timeout (system-generated) -> REQUESTED
- TIMEOUT_P74 from execution surface -> rejected
- retry_count >= P78 -> retry_exhausted, further failures rejected

---

### T4: ACTIVE -> PAUSED

**Trigger event:** `RECHARGE_EXPIRED` (only implemented trigger in v1.2)

**Pre-conditions:**
1. Connection in ACTIVE state

**Validation steps:**
1. Check `event_id` not duplicate
2. Check `source_os = RECHARGE_VALIDATOR` -> if wrong source, reject
3. Check `current_state = ACTIVE` -> if already PAUSED, drop + log (idempotent no-op)
4. If DEACTIVATED/REQUESTED/PENDING_INSTALL -> reject

**Success path:**
- Set `current_state = PAUSED`
- Set `pause_reason = RECHARGE_EXPIRED`
- Start P76 timer
- Emit `CL_CONNECTION_PAUSED(pause_reason=RECHARGE_EXPIRED)`

**Minimum test cases:**
- RECHARGE_EXPIRED on ACTIVE -> PAUSED
- RECHARGE_EXPIRED from CUSTOMER_APP -> rejected (wrong source)
- RECHARGE_EXPIRED on already-PAUSED -> idempotent no-op
- RECHARGE_EXPIRED on DEACTIVATED -> rejected

---

### T5: PAUSED -> ACTIVE (Resume)

**Trigger event:** `RECHARGE_CONFIRMED` (only implemented trigger in v1.2)

**Pre-conditions:**
1. Connection in PAUSED state

**Validation steps:**
1. Check `event_id` not duplicate
2. Check `source_os = RECHARGE_VALIDATOR`
3. Check `current_state = PAUSED` -> if already ACTIVE, drop + log (idempotent no-op)

**Success path:**
- Set `current_state = ACTIVE`
- Clear `pause_reason`
- Cancel P76 timer
- Emit `CL_CONNECTION_ACTIVATED(activation_source = RESUME)`

**Minimum test cases:**
- RECHARGE_CONFIRMED on PAUSED -> ACTIVE
- RECHARGE_CONFIRMED on already-ACTIVE -> idempotent no-op
- RECHARGE_CONFIRMED from wrong source -> rejected
- RECHARGE_CONFIRMED on DEACTIVATED -> rejected

---

### T6: ACTIVE -> PENDING_DEACTIVATION

**Trigger event:** `USER_DEACTIVATION_REQUEST` or `SYSTEM_DEACTIVATION`

**Validation steps:**
1. Standard checks (duplicate, source authority, state)
2. SYSTEM_DEACTIVATION: verify source is Exit OS or timeout engine (not Enforcement OS, not execution surface)
3. SYSTEM_DEACTIVATION: verify `trigger_reference_id` present and valid

**Success path:**
- Set `current_state = PENDING_DEACTIVATION`
- Start P77 timer
- Emit `CL_DEACTIVATION_INITIATED(previous_state = ACTIVE)`
- Stock-consuming systems (Capacity OS, Dashboard OS) must check `previous_state`: if ACTIVE -> decrement active count; if PAUSED -> no additional decrement (already decremented on pause). Compensation OS does not consume stock signals — it computes economics from recharge events.

**Minimum test cases:**
- USER_DEACTIVATION_REQUEST on ACTIVE -> PENDING_DEACTIVATION
- SYSTEM_DEACTIVATION from Exit OS -> PENDING_DEACTIVATION
- SYSTEM_DEACTIVATION from Enforcement OS -> rejected
- SYSTEM_DEACTIVATION missing trigger_reference_id -> rejected

---

### T7: PAUSED -> PENDING_DEACTIVATION

**Same as T6 but:**
- Also triggered by `PAUSE_DURATION_EXCEEDED` (P76 timeout)
- `previous_state = PAUSED` -> consumers note no additional stock decrement
- Clear `pause_reason` (no longer relevant in deactivation)

**Minimum test cases:**
- USER_DEACTIVATION on PAUSED -> PENDING_DEACTIVATION
- P76 timeout -> PENDING_DEACTIVATION
- RECHARGE_CONFIRMED at same timestamp as P76 -> recharge wins (precedence rule)

---

### T8: PENDING_DEACTIVATION -> DEACTIVATED

**Trigger event:** `DEACTIVATION_COMPLETE` (timeout P77 only in v1.3)

**Validation steps:**
1. Check `current_state = PENDING_DEACTIVATION`
2. Check `completion_type = TIMEOUT_P77` (only valid value in v1.3)

**Success path:**
- Set `current_state = DEACTIVATED` (terminal, immutable)
- Set `deactivated_at`
- Compute `total_active_duration` and `total_pause_duration`
- Cancel P77 timer
- Emit `CL_CONNECTION_DEACTIVATED`

**Critical:** DEACTIVATED does NOT mean downstream succeeded. Custody/Compensation continue independently. In v1.3, T8 is timeout-governed only. The early-completion branch (custody + compensation confirmed before P77) is deferred until a canonical compensation-completion contract exists in the event registry.

**Minimum test cases:**
- TIMEOUT_P77 -> DEACTIVATED
- DEACTIVATION_COMPLETE on ACTIVE -> rejected (wrong state)

---

### T9: REQUESTED -> DEACTIVATED

**Trigger event:** `REQUEST_EXPIRED` or `USER_CANCELLATION`

**Validation steps:**
1. Check `current_state = REQUESTED`
2. USER_CANCELLATION: only from CUSTOMER_APP, only in REQUESTED (not PENDING_INSTALL)

**Success path:**
- Set `current_state = DEACTIVATED`
- Emit `CL_CONNECTION_DEACTIVATED(completion_type = PRE_INSTALL)`
- D&A OS must release allocation holds and reject late accepts

**Minimum test cases:**
- P75 timeout -> DEACTIVATED
- USER_CANCELLATION -> DEACTIVATED
- REQUEST_EXPIRED vs concurrent ALLOCATION_ACCEPTED -> REQUEST_EXPIRED wins (precedence)
- USER_CANCELLATION on PENDING_INSTALL -> rejected

---

### T10: REQUESTED -> PENDING_DEACTIVATION (System Kill)

**Trigger event:** `SYSTEM_DEACTIVATION` only

**Validation steps:**
1. Source must be Exit OS or timeout engine (NOT Enforcement OS, NOT execution surface)
2. `trigger_reference_id` must be present and valid
3. `current_state = REQUESTED`

**Success path:**
- Set `current_state = PENDING_DEACTIVATION`
- Emit `CL_DEACTIVATION_INITIATED`

**Note:** Emergency path. Normal pre-install exits use T9.

**Minimum test cases:**
- SYSTEM_DEACTIVATION from Exit OS on REQUESTED -> PENDING_DEACTIVATION
- SYSTEM_DEACTIVATION from execution surface -> rejected
- SYSTEM_DEACTIVATION from Enforcement OS -> rejected

---

### T11: PENDING_INSTALL -> PENDING_DEACTIVATION (System Kill)

**Same as T10 but:**
- `current_state = PENDING_INSTALL`
- Custody OS may need to initiate device recovery if deployment started

**Minimum test cases:**
- SYSTEM_DEACTIVATION from Exit OS on PENDING_INSTALL -> PENDING_DEACTIVATION
- SYSTEM_DEACTIVATION missing trigger_reference_id -> rejected

---

### Global Validation Rules

#### Event Ordering
When multiple events arrive same cycle:
1. Deactivation + expiry events (highest priority)
2. Recharge expiry events (RECHARGE_EXPIRED)
3. Recharge confirmation events (RECHARGE_CONFIRMED)
4. Pause timeout (PAUSE_DURATION_EXCEEDED)
5. Lifecycle progression (ALLOCATION_ACCEPTED, INSTALLATION_COMPLETE)

Same type + same timestamp: lexicographic `event_id` tiebreak.

#### Degraded Mode
- Upstream-verification-dependent transitions: queue (don't execute)
- Internal timeouts (P74-P77): always execute
- Queued events preserve original event_id + timestamp
- Re-evaluate in chronological order on recovery

#### Source Authority Check (Every Event)
Every inbound event must pass Source Authority Matrix check (Appendix A). Unauthorized source -> reject + log + alert.

---

## Appendix C: Signal Compatibility Matrix — REMOVED

Bilateral signal compatibility is governed by RA v2.7, ESR v2.7, and Scaffold v2.7.

---

## Appendix References

- **Appendix A:** Event Payload Specifications — v1.3 LOCKED (amended for CSP recharge qualifier, detection_source, failure sub-reasons, T8 timeout-only, activationSource normalization)
- **Appendix B:** State Transition Verification Rules — v0.3 Draft (requires update for v1.2 payload field additions; transition logic unchanged)
- **Appendix C:** Signal Compatibility Matrix — REMOVED. Bilateral signal compatibility is governed by RA v2.7, ESR v2.7, and Scaffold v2.7.
- **Binding Decision Note:** LOCKED (March 5, 2026) — remains authoritative for SYSTEM_HOLD removal and Enforcement removal
- **Amendment Scope Note:** Approved (March 6, 2026) — supersedes payment-event semantics only
- **Engineering Integration Package:** v1.1 (updated for recharge events)

---

## Post-Lock Items (Tracked in Execution Tracker)

| Item | Status | Owner |
|---|---|---|
| SPR v1.2 — register P74-P80 (P76 description updated) | Mechanical | Engineering |
| Architecture Reference — update CL OS description | Minor | — |
| AMT-03: D&A OS payload appendix | CLOSED | Consultant + Engineering |
| AMT-04: D&A stop reassignment stock signal | CLOSED | Engineering |
| AMT-06: Capacity OS active-count source declaration | CLOSED | Consultant |
| AMT-07: Exit OS per-connection deactivation signal | CLOSED | Consultant + Engineering |
| Appendix B: State Transition Verification Rules — update for v1.2 payload fields | Pending | Engineering |

---

## Version History

| Version | Date | Change | Author |
|---|---|---|---|
| v0.1 | 2026-03-04 | Full OSTF draft — all 13 sections. Renamed from Customer Lifecycle OS to Connection Lifecycle OS per ontological alignment. Independent connection model, single PAUSED state + reason code, event-based resume gates, 6 states, 9 transitions, 12 invariants, 7 trade-offs, 7 parameters (P74-P80). | Satyam + Claude |
| v0.2 | 2026-03-04 | Consultant review round 1: (A) Composable hold_flags model. (B) Degraded mode timeout clarification. (3-9) Per-event idempotency, D&A release gates, active definitions, event ordering, assignment vocabulary, ops language, parameter ownership. Round 2: Install verification gate, retry counter reset, pause timeout precedence, HOLD_ADDED stock protection, DEACTIVATED semantics. | Satyam + Claude |
| v0.3 | 2026-03-04 | Consultant review round 3 — 8 edge-hardening fixes: (1) P78 exhaustion blocks further install retries. (2) HOLD_REMOVED does not emit stock increment unless transition fires. (3) REQUEST_EXPIRED explicitly outranks ALLOCATION_ACCEPTED. (4) DEVICE_DEPLOYED never sufficient alone. (5) ACTIVE uninterrupted during reassignment. (6) Degraded mode queued events preserve original event_id/timestamp. (7) P76 timer starts at first PAUSED entry. (8) INV-CLO-13: event history append-only and immutable. | Satyam + Claude |
| v0.4 | 2026-03-04 | Consultant review round 4 — 5 precision fixes: (1) INSTALLATION_COMPLETE vs INSTALLATION_FAILED same-timestamp state-scoped precedence. (2) P78/P50 counters explicitly orthogonal. (3) ACTIVE transition only after verification succeeds. (4) "System" source formally defined. (5) INV-CLO-14: backward compatibility rule. | Satyam + Claude |
| v0.5 | 2026-03-04 | Consultant review round 5 — 5 final precision fixes: (1) "System" source definition cosmetic fix. (2) State-scoped PENDING_INSTALL precedence in contract rules. (3) Pre-request boundary. (4) CL_STATE_CHANGED entry_reason field. (5) D&A write signals entry_reason semantics. | Satyam + Claude |
| v0.6 | 2026-03-05 | SYSTEM_DEACTIVATION scope expansion: T10/T11 emergency kill paths. Source-restricted. FM-CLO-11/12 added. | Satyam + Claude |
| v0.7 | 2026-03-05 | Binding Decision Note applied. Payment -> RECHARGE_VALIDATOR. SYSTEM_HOLD dropped. Enforcement removed as CL emitter. | Satyam + Claude |
| **v1.0** | **2026-03-06** | **LOCKED.** Verified against 4 locked OS docs. Compensation recharge-event-driven finding. AMT-02/05 collapsed. 10th locked OS. | **Satyam + Claude** |
| **v1.1** | **2026-03-06** | **Amendment: Prepaid recharge model.** Replaced PAYMENT_SUSPENSION/CLEARED with RECHARGE_EXPIRED/CONFIRMED. Removed USER_PAUSE_REQUEST/USER_RESUME_REQUEST. Removed composable hold_flags. PAUSED remains generic state — RECHARGE_EXPIRED is only implemented trigger. Canonical event pair locked. Updated: T4, T5, S4.5, S6.2, S7.3, S7.4, S7.5, INV-CLO-08, INV-CLO-11, ASM-CLO-02, ASM-CLO-07, FM-CLO-08/09, TRD-CLO-02/03, P76. Per Amendment Scope Note. | **Satyam + Claude** |
| **v1.2** | **2026-03-19** | **Amendment: (1) CSP recharge qualifier added per BDN-SYSTEM-01/INV-CAEO-03 — all RECHARGE_EXPIRED/CONFIRMED references explicitly scoped as CSP recharge. (2) Dual-channel detection + triple gate idempotency added per BDN-CL-01 — RECHARGE_VALIDATOR accepts telemetry as second input, one RECHARGE_CONFIRMED per 30-day window absolute. INV-CLO-15 added. (3) Failure taxonomy enriched per BDN-CL-02 — failure_subreason_code/source/confidence added to INSTALLATION_FAILED and REQUEST_EXPIRED payloads. Sub-reason consumption rule added. (4) Appendix C (Signal Compatibility Matrix) removed — bilateral compatibility governed by RA v2.7, ESR v2.7, Scaffold v2.7. No state machine changes. No new states or transitions.** | **Satyam + Claude** |
| **v1.3** | **2026-03-23** | **Amendment (Step 1.5 Round 2): (1) T8 timeout-only amendment — early-completion branch (ALL_CONFIRMED) deferred. DEACTIVATION_COMPLETE is timer-generated only (TIMEOUT_P77). custody_confirmed and compensation_confirmed fields removed from E-13 payload. ALL_CONFIRMED removed from Completion Type enum. TRD-CLO-05 updated. (2) activationSource enum normalized — FIRST_ACTIVATION renamed to INITIAL, INSTALLATION_COMPLETE renamed to INITIAL, RECHARGE_CONFIRMED renamed to RESUME. Reason: truth-layer drift from Round 1 spec fixes — OS amended to match confirmed decisions.** | **Satyam + Claude** |

### Lock Status

**This document is LOCKED (v1.3).** No state machine changes from v1.2. States (6), transitions (11), and architecture boundary unchanged. T8 completion path narrowed to timeout-only (early-completion deferred). Activation source enum values normalized. Changes to states, transitions, invariants, or signal contracts require formal amendment process with consultant review and founder decision.
