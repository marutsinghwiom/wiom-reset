# Visibility OS v1.3

**Wave:** 2
**Status:** LOCKED
**Lock Date:** March 19, 2026
**Previously called:** Data Access & Dashboard OS (renamed for architectural precision)
**Depends On:** Connection Lifecycle OS v1.3, Demand & Allocation OS v1.4, Quality OS v1.10, Enforcement & FPV OS v1.6, Compensation OS v1.9, Payment & Settlement OS v1.8, Exit OS v1.7, Capacity & Coverage OS v1.4, SPR v1.17, CAEO v1.0
**Depended On By:** CSP App (execution surface), Ops Dashboard (execution surface), Read Model Service (Runtime Architecture v1.2 RMS)
**Architecture Reference:** Wiom System Architecture Reference v1.1.4 — this OS sits in the Authority Stack (Level 3 — OS Universe), governs the read-model layer across all execution pathways.

---

## §1 Objective

### What problem does this OS solve?

The Wiom system produces authoritative state through multiple locked operating systems. However, without a governing visibility layer, those signals can be inconsistently exposed through dashboards, reports, or tools. This creates five concrete risks:

1. **Conflicting interpretations of system state** — different actors see different projections of the same underlying truth, producing inconsistent operational decisions.
2. **Leakage of internal system mechanics** — routing logic, allocation scoring, enforcement thresholds, or zone strategy may become visible to actors who can game them.
3. **Gaming of allocation or enforcement logic** — if CSPs can infer routing rules or enforcement thresholds from visible data, they will optimize behavior to exploit those rules rather than serve customers.
4. **Operational decisions based on stale or derived projections** — read models that are not governed for latency become unreliable inputs for decisions that require current state.
5. **Authority drift in the read layer** — without a structural authority over visibility, any team can create projections that implicitly claim to represent system truth.

Visibility OS establishes a single structural authority for visibility. It defines what system truth becomes visible, to whom, at what level of abstraction, and through which projections.

### What output does this OS produce?

Visibility OS produces **role-scoped read models** derived exclusively from authoritative events emitted by locked OSes. These read models expose:

1. **Operational State Views** — current structural state of connections, CSPs, zones, and lifecycle processes, scoped to the requesting role.
2. **Diagnostic Signals** — system-level pressure indicators (redundancy pressure, routing failure signals) for internal operational monitoring.
3. **Role-Appropriate Metrics** — aggregated metrics appropriate to each actor's function in the system, at the abstraction level that role requires.

Visibility OS does **not** emit events that mutate state. It is a read-only layer. It consumes events from the OS universe and produces read model projections. It has no write authority in the system.

### What principle governs it?

**Visibility must reveal truth without revealing system strategy.**

Actors receive sufficient information to operate within the system — but never enough to reverse-engineer system mechanics, infer routing logic, or observe other actors' data.

**Visibility latency is a governance decision, not an engineering default.** Visibility OS defines acceptable latency tiers for each read model — not because of performance requirements, but because latency controls what actors can infer and act on. Near-real-time visibility of some signals would enable gaming; delayed or abstracted visibility of others would impair legitimate operations. The latency tier assigned to each read model is binding.

**Governing primitives:**
- **P8 — Role-Appropriate Visibility:** Information is visible but non-gameable. Each role receives what it needs to operate, not what it could exploit.
- **P1 — System-Led Demand:** Routing logic, allocation decisions, and demand mechanics are internal system operations. No actor sees the engine — only the outcome.
- **P5 — Quality-Gated Growth:** Exposure band progression is visible to CSPs in outcome form (current band, threshold to next band) but not in formula form (how the calculation works).

### What it does NOT do

- Create system truth — truth lives in OS state stores and the Event Log
- Emit state-mutating events — Visibility OS is read-only
- Own any actor identity or access control system — role authentication is execution-layer
- Define UI design, screen layout, or product experience
- Store a second copy of OS state — projections derive from events, not duplicated state stores
- Govern customer-facing visibility in the Customer App — that is execution-layer

### One-line lock

*"Visibility OS governs what system truth becomes visible, to whom, and at what abstraction level — without creating a second source of truth."*

---

## §2 Scope & Boundary

### 2.1 In Scope — Visibility Authority

This OS is the sole structural authority for the read model layer. It governs:

- **Visibility principals** — the defined roles that may receive read model projections
- **Signal exposure rules** — which OS signals become visible, at what abstraction level, to which role
- **Latency tier assignments** — the maximum acceptable lag for each read model category
- **Information asymmetry rules** — what must never be exposed, regardless of role
- **Read model state definitions** — LIVE, STALE, UNAVAILABLE, and their governance consequences
- **Suppression rules** — signals that must be permanently suppressed from specific roles

### 2.2 Visibility Principals

Four defined roles in the Wiom system that receive read model projections:

| Role | Code | Who | Structural Function |
|---|---|---|---|
| Connection Service Provider | R1 | CSP partner | Execution agent. Receives assignment, installs service, manages active connections. |
| Operations | R2 | Internal Wiom ops team | Monitors system health, manages escalations, reviews structural alerts. |
| Strategy | R3 | Founders, leadership | Reviews system-level health, zone viability, growth trajectory. |
| Engineering | R4 | Engineering team | Monitors runtime health, event bus throughput, service failure signals. |

**Visibility principal rules:**
- Each role receives a role-scoped read model. No role receives the universal unfiltered OS event stream.
- R1 (CSP) receives only data scoped to connections and zones assigned to them. A CSP never sees another CSP's data, even in aggregate form that could reveal a peer's position.
- R2 (Ops) receives system-wide operational visibility, but certain internal mechanics remain suppressed (routing algorithm parameters, enforcement threshold values).
- R3 (Strategy) receives aggregated metrics and structural health signals. Raw connection-level data is not accessible.
- R4 (Engineering) receives infrastructure and runtime health signals. Economic data (compensation, payments) is not engineering-visible by default.

### 2.3 Out of Scope

Visibility OS does NOT govern:

- **Customer-facing visibility** — what customers see in the Customer App is execution-layer (governed by product and PCA). Customer-facing information derives from connection state but is not a Visibility OS read model.
- **Access control and authentication** — which user accounts map to which role is identity management (execution-layer). Visibility OS defines what each role may see; it does not manage login, sessions, or permissions infrastructure.
- **UI/UX design** — screen layout, visual design, interaction patterns are product layer.
- **Analytics and business intelligence** — exploratory queries, cohort analysis, growth analytics are not governed here. Visibility OS governs operational visibility; analytics is execution-layer.
- **Alerting and notification triggers** — whether to send a push notification when a connection pauses is PCA/execution-layer. Visibility OS governs the read model; action triggered by that model is elsewhere.

**Boundary rule:** If a change defines what a role is allowed to see and at what abstraction level, it belongs here. If it changes how that information is displayed, delivered, or acted upon, it belongs in execution.

---

## §3 Primitives Implemented

| Primitive | How This OS Implements It |
|---|---|
| **P1 — System-Led Demand** | Routing logic, allocation decisions, and zone scoring are internal-only. Visibility OS suppresses all signals that would reveal allocation mechanics to CSPs. |
| **P5 — Quality-Gated Growth** | CSPs see their current exposure band and threshold indicator. They do not see the calibration formula, scoring weights, or other CSPs' relative position. |
| **P7 — No Territory Entitlement** | Zone-level data visible to CSPs is scoped to zones they are active in. Zone topology, capacity parameters, and redundancy analysis are internal-only. |
| **P8 — Role-Appropriate Visibility** | Core implementing primitive. Each role receives a purpose-built projection — not a filtered subset of a universal view. What is visible, abstracted, or suppressed is defined per role per signal class. |
| **P9 — Feedback Without Bargaining** | CSPs receive outcome-level feedback (SLA state, quality indicators). They do not receive the underlying measurement methodology or threshold parameters, which would enable negotiation over measurement rules. |
| **P11 — Replaceability** | No CSP visibility into zone redundancy analysis, competitor CSP eligibility, or allocation pool composition. Information asymmetry protects the system's ability to replace any CSP without that CSP anticipating or obstructing the process. |
| **E1 — No Retroactive Changes** | Read model projections are timestamped. Historical projections are not retroactively altered when underlying state changes. Audit views are append-only. |
| **E3 — No Invisible Starvation** | When a read model enters STALE or UNAVAILABLE state, the actor receiving it is notified of the degraded visibility status. Actors are never silently served outdated projections without indication. |

---

## §4 States, Projections & Access Rules

### 4.1 Read Model Projection States

Every read model projection has a state that reflects the currency of its underlying event source.

| State | Definition | Actor Experience | Governance Rule |
|---|---|---|---|
| **LIVE** | Projection is within its assigned latency tier. All source events are current. | Normal visibility. | Standard operation. |
| **STALE** | Projection has exceeded its latency tier threshold. Source events are delayed but not absent. | Projection served with STALE flag. Actor sees last-known state plus staleness indicator. | Actor must not make structural decisions based solely on a STALE projection. |
| **UNAVAILABLE** | Source events unavailable. Projection cannot be computed or confidently served. | Projection shows UNAVAILABLE. No cached state served for governance-critical views. | Degraded mode applies per §12. |

**Latency tier thresholds (binding):**

| Tier | Parameter | STALE trigger |
|---|---|---|
| L1 | P81 | lag > P81 |
| L2 | P82 | lag > P82 |
| L3 | P83 | lag > P83 |

**Unavailability threshold:** P84 is a universal threshold across all tiers. When lag > P84, the projection transitions to UNAVAILABLE regardless of tier.

**Projection state transitions:**

```
LIVE -> STALE         when source event lag > tier threshold (P81 / P82 / P83 per tier)
STALE -> LIVE         when source events resume and projection is rebuilt within tier threshold
STALE -> UNAVAILABLE  when lag > P84 (universal unavailability threshold)
UNAVAILABLE -> LIVE   when source fully restored and projection rebuilt within tier threshold
LIVE -> UNAVAILABLE   on catastrophic source failure (no transition through STALE)
```

### 4.2 Visibility Access Levels

Every signal has one of three access levels per role:

| Access Level | Definition |
|---|---|
| **EXPOSED** | Signal value is visible to the role at its actual system value. |
| **ABSTRACTED** | Signal is visible in a derived or aggregated form that conveys operational meaning without revealing the underlying mechanics. Example: "Quality state = AT_RISK" not "Quality score = 73/100." |
| **SUPPRESSED** | Signal is not visible to this role through any interface. Suppression is absolute — no query, report, or API exposes it. |

### 4.3 Signal Visibility Matrix

The complete access rules for each signal class by role.

| Signal Class | Source OS | R1 (CSP) | R2 (Ops) | R3 (Strategy) | R4 (Engineering) | Latency Tier |
|---|---|---|---|---|---|---|
| **Own connection states** | CL OS | EXPOSED | EXPOSED | ABSTRACTED (counts) | SUPPRESSED | L1 |
| **Other CSP connection states** | CL OS | SUPPRESSED | EXPOSED | ABSTRACTED (counts) | SUPPRESSED | L1 |
| **Own SLA state** | Quality OS | EXPOSED | EXPOSED | ABSTRACTED | SUPPRESSED | L2 |
| **SLA measurement methodology** | Quality OS | SUPPRESSED | EXPOSED | SUPPRESSED | SUPPRESSED | — |
| **Own enforcement posture** | Enforcement OS | EXPOSED (outcome only) | EXPOSED | SUPPRESSED | SUPPRESSED | L1 |
| **Enforcement thresholds / rules** | Enforcement OS | SUPPRESSED | EXPOSED | SUPPRESSED | SUPPRESSED | — |
| **Own exit state** | Exit OS | EXPOSED (own state) | EXPOSED | SUPPRESSED | SUPPRESSED | L1 |
| **Other CSP exit state** | Exit OS | SUPPRESSED | EXPOSED | SUPPRESSED | SUPPRESSED | L1 |
| **Own compensation summary** | Compensation OS | EXPOSED | EXPOSED | ABSTRACTED (aggregate) | SUPPRESSED | L2 |
| **Compensation calculation formula** | Compensation OS | SUPPRESSED | EXPOSED | SUPPRESSED | SUPPRESSED | — |
| **Own payment status** | Payment OS | EXPOSED | EXPOSED | SUPPRESSED | SUPPRESSED | L2 |
| **Zone eligibility (own zones)** | Capacity OS | EXPOSED | EXPOSED | ABSTRACTED | SUPPRESSED | L2 |
| **Zone eligibility (other CSPs)** | Capacity OS | SUPPRESSED | EXPOSED | SUPPRESSED | SUPPRESSED | L2 |
| **Zone topology / boundaries** | Capacity OS | SUPPRESSED | EXPOSED | ABSTRACTED | SUPPRESSED | L3 |
| **P46 cap values (own)** | Capacity OS | EXPOSED (own cap) | EXPOSED | SUPPRESSED | SUPPRESSED | L2 |
| **P46 cap values (others)** | Capacity OS | SUPPRESSED | EXPOSED | SUPPRESSED | SUPPRESSED | L2 |
| **Routing failure signals** | D&A OS | SUPPRESSED | EXPOSED | ABSTRACTED | SUPPRESSED | L1 |
| **Allocation routing logic** | D&A OS | SUPPRESSED | SUPPRESSED | SUPPRESSED | SUPPRESSED | — |
| **Zone redundancy pressure** | Capacity OS | SUPPRESSED | EXPOSED | EXPOSED | SUPPRESSED | L2 |
| **Own device custody state** | Asset Custody OS | EXPOSED | EXPOSED | SUPPRESSED | SUPPRESSED | L2 |
| **System health / runtime signals** | Runtime Architecture | SUPPRESSED | EXPOSED | ABSTRACTED | EXPOSED | L1 |
| **Event bus throughput / errors** | Runtime Architecture | SUPPRESSED | SUPPRESSED | SUPPRESSED | EXPOSED | L1 |
| **Payment pipeline status** | Payment OS | SUPPRESSED | EXPOSED | SUPPRESSED | EXPOSED (aggregated health only) | L1 |
| **Settlement failure rate** | Payment OS | SUPPRESSED | EXPOSED | SUPPRESSED | EXPOSED (aggregated rate only) | L1 |
| **Exposure band (own)** | Capacity OS | EXPOSED | EXPOSED | SUPPRESSED | SUPPRESSED | L2 |
| **Exposure band threshold indicator** | Capacity OS | EXPOSED (direction only: improving / stable / declining) | EXPOSED | SUPPRESSED | SUPPRESSED | L2 |
| **Allocation pool composition** | D&A OS | SUPPRESSED | SUPPRESSED | SUPPRESSED | SUPPRESSED | — |

**Permanent suppression rule (INV-VIS-01):** Allocation routing logic and allocation pool composition are permanently suppressed for all roles. No exception path. These are the signals most susceptible to gaming — knowing how routing works or how many eligible CSPs exist in a zone would enable strategic behavior that undermines P1, P7, and P11.

**R4 economic signal boundary rule:** Engineering (R4) may see aggregated pipeline health signals — `PAYMENT_PIPELINE_STATUS` and `SETTLEMENT_FAILURE_RATE` — for the purpose of debugging settlement flows. R4 must not see: individual settlement amounts, CSP identifiers associated with settlements, or individual settlement records. The boundary is: **pipeline health state and aggregate failure rate are visible; financial data and CSP-identified records are not.** This boundary is enforced at the projection layer (VM-07). R4 economic visibility is strictly limited to what is needed to determine whether a pipeline is healthy, degraded, or failing — not to understand its economic content.

### 4.4 Read Model Catalogue

The defined read models this OS governs. Each is a named projection with an assigned role, latency tier, and source events.

| Read Model | Role(s) | Latency Tier | Source Events | Description |
|---|---|---|---|---|
| `CSP_CONNECTION_VIEW` | R1, R2 | L1 | `CL_*` events | Current state of all connections assigned to this CSP. State, zone, install status. |
| `CSP_QUALITY_VIEW` | R1, R2 | L2 | `QUAL_*` events | Current SLA state. AT_RISK / NON_COMPLIANT flags. No measurement details for R1. |
| `CSP_EARNINGS_VIEW` | R1, R2 | L2 | Compensation OS outbound | Earnings summary: base payout, bonus tier, settlement status. No formula for R1. |
| `CSP_EXPOSURE_VIEW` | R1, R2 | L2 | Capacity OS outbound | Current exposure band, direction indicator (improving / stable / declining). |
| `CSP_ENFORCEMENT_VIEW` | R1, R2 | L1 | Enforcement OS outbound | Own enforcement posture: ACTIVE / RESTRICTED / SUSPENDED / TERMINATED. Reason code. No threshold values for R1. |
| `ZONE_HEALTH_VIEW` | R2, R3 | L2 | CCS events | Zone supply state, redundancy tier, routing failure counts. Not CSP-identified for R3. |
| `SYSTEM_HEALTH_VIEW` | R2, R4 | L1 | Runtime Architecture signals | Service status, event bus health, routing failure rate, STALE projection count. |
| `OPERATIONAL_ALERTS_VIEW` | R2 | L1 | All OS outbound | Aggregated operational alerts: ZONE_REDUNDANCY_CRITICAL, ALLOC_STATE_ROUTING_FAILURE, P76 near-expiry connections. |
| `STRATEGY_AGGREGATE_VIEW` | R3 | L3 | All OS outbound (aggregated) | System-level metrics: total active connections, zone viability summary, exit rate, quality distribution. |
| `AUDIT_TRAIL_VIEW` | R2 | L3 | Audit Log | Connection lifecycle history. Full transition record for a given connection_id. |
| `CHANGE_NOTICE_VIEW` | R1, R2 | L1 | SYSTEM_CHANGE_NOTICE, CHANGE_ACKNOWLEDGED | Change history: what changed, old to new values, effective_at, reason category. Acknowledgment status per CSP. Last 30 days visible. R1 sees changes affecting their zones/economics/routing. R2 sees all changes system-wide. Internal-only changes (no CSP impact) are not surfaced to R1. |
| `CUSTOMER_ACCESS_VIEW` | R3 (Customer) | L1 | CAEO_ACCESS_STATE_CHANGED, CUSTOMER_ENTITLEMENT_EXTENDED | Resolved customer access state (semantic labels): ENABLED maps to "service active", BLOCKED maps to "recharge needed", BLOCKED_BY_SUPPLY maps to "service interrupted". Plan end date (updated on extension). Final customer-facing copy is a product decision governed by customer communication standards, not this OS. Customer does not see CSP recharge state, supply internals, disruption computation, or extension threshold logic. R1 (CSP) does not see individual customer access states. |

### 4.5 R1 Visibility Rules for Compensation and Deposit Events

**Rule VIS-CS-R1: COMP_CONNECTION_CREDIT_ISSUED — R1 visibility:**

| Field | R1 Visibility |
|---|---|
| `credit_type` | EXPOSED |
| `amount` | EXPOSED |
| `connection_id` | EXPOSED (when credit_type = CONNECTION_ENTITLEMENT) |
| `issued_at` | EXPOSED |
| `earning_period_id` | EXPOSED |
| `credit_sequence` | EXPOSED (for ordering) |
| `recharge_event_ref` | SUPPRESSED — internal system reference |
| `program_ref` | EXPOSED (label only — no formula or rule detail) |

**Rationale:** Per-connection credit amounts are the CSP's own earning entries. Suppressing amounts from the CSP's own wallet ledger defeats the purpose of the ledger — it would generate distrust and WhatsApp escalation. Amount is exposed; formula derivation (Rate Card logic, tier calculation) remains suppressed.

**Rule VIS-PS-R1: DEPOSIT_BALANCE_UPDATED — R1 visibility:**

| Field | R1 Visibility |
|---|---|
| `entry_type` | EXPOSED |
| `amount` | EXPOSED |
| `netbox_id` | EXPOSED |
| `current_ledger_balance` | EXPOSED |
| `credited_balance` | EXPOSED |
| `claimed_balance` | EXPOSED |
| `cash_status` | EXPOSED |
| `devices_issued` | EXPOSED |
| `devices_returned` | EXPOSED |
| `devices_pending` | EXPOSED |
| `updated_at` | EXPOSED |
| `condition_ref` | SUPPRESSED — internal system reference |
| `entry_sequence` | SUPPRESSED — internal ordering only |

**Rationale:** Deposit balance is the CSP's own collateral. Full visibility is required for trust. The condition_ref is an internal event reference — not needed in display. Rate Card factors that determined damage claim amounts are not exposed (PS applies them internally before emitting the amount).

**R1 Suppression Rules Unchanged:**
- `base_payout_amount` computation formula — SUPPRESSED (R1 sees amount, not formula)
- `sla_measurement_methodology` — SUPPRESSED
- Enforcement threshold values — SUPPRESSED
- Zone-level aggregates — SUPPRESSED for R1
- Other-CSP data — SUPPRESSED

---

## §5 Parameters & Thresholds (SPR-Registered)

All parameters are SPR-governed. IDs are provisional (P81-P90 range, pending SPR v1.2+ registration).

| ID | Key | Description | Default | Scope | Tier |
|---|---|---|---|---|---|
| P81 | `T_latency_L1_max` | Maximum acceptable lag for L1 (near-real-time) read models | 60 seconds | Global | Tier 2 |
| P82 | `T_latency_L2_max` | Maximum acceptable lag for L2 (short refresh) read models | 5 minutes | Global | Tier 2 |
| P83 | `T_latency_L3_max` | Maximum acceptable lag for L3 (periodic) read models | 1 hour | Global | Tier 3 |
| P84 | `T_stale_max_duration` | Maximum time a projection may remain STALE before transitioning to UNAVAILABLE | 3x latency tier max | Global | Tier 2 |
| P85 | `T_visibility_audit_retention` | Minimum retention period for Audit Trail View records | 365 days | Global | Tier 1 |
| P86 | `N_alert_routing_failure_threshold` | Count of ALLOC_STATE_ROUTING_FAILURE events in a zone within a cycle that triggers OPERATIONAL_ALERTS_VIEW escalation | 3 | Per-zone | Tier 2 |
| P87 | `T_exposure_direction_window` | Rolling window for computing exposure band direction indicator (improving / stable / declining) | 2 cycles | Per-CSP | Tier 3 |

**Parameter binding model:** Event-driven. Parameters bind at projection computation time, consistent with SPR v1.2 binding rules. Visibility OS parameters govern latency thresholds and alert triggers — not OS state machines. Changes to these parameters do not alter what is visible; they alter when a projection transitions to STALE or triggers an alert.

---

## §6 Wave Assignment & Dependencies

**Wave:** 2 (structural prerequisite for engineering build of Read Model Service)

### 6.1 Wave Rationale

Visibility OS must be locked before engineering builds the Read Model Service (RMS). Per Runtime Architecture v1.2 §9 RM-03: "Dashboard OS (pending) consumes all `CL_*`, `QUAL_*`, zone, and cap events to maintain a real-time operational view." Without this OS locked, the RMS has no governance contract to build against — engineering would make implicit visibility decisions that violate P8 and P1.

### 6.2 Upstream Dependencies (Reads From)

| Source OS | Signal Consumed | Purpose |
|---|---|---|
| Connection Lifecycle OS v1.1 | All `CL_*` events | `CSP_CONNECTION_VIEW`, connection counts for strategy aggregates |
| Quality OS v1.6 | `QUAL_STATE_*` events | `CSP_QUALITY_VIEW` |
| Enforcement & FPV OS v1.4 | Enforcement posture events | `CSP_ENFORCEMENT_VIEW` |
| Compensation OS v1.5 | Compensation outbound events | `CSP_EARNINGS_VIEW` |
| Payment & Settlement OS v1.4 | Settlement state events | `CSP_EARNINGS_VIEW` (payment status) |
| Exit OS v1.6 | Exit state events (S0-S6) | `CSP_CONNECTION_VIEW` (exit-flagged connections), `OPERATIONAL_ALERTS_VIEW` |
| Capacity & Coverage OS v1.1 | Zone topology, eligibility, cap, redundancy signals | `ZONE_HEALTH_VIEW`, `CSP_EXPOSURE_VIEW`, `STRATEGY_AGGREGATE_VIEW` |
| Demand & Allocation OS v1.2 | `ALLOC_STATE_ROUTING_FAILURE`, `ALLOC_STATE_ZONE_SUPPLY` | `OPERATIONAL_ALERTS_VIEW`, `ZONE_HEALTH_VIEW` |
| Asset Custody OS v1.3 | Device custody state | `CSP_CONNECTION_VIEW` (device status) |
| Runtime Architecture v1.2 | Service health, event bus signals | `SYSTEM_HEALTH_VIEW` |
| SPR v1.2 | Parameters P81-P90 | Latency tier thresholds, alert triggers |
| CAEO v1.0 | CAEO_ACCESS_STATE_CHANGED, CUSTOMER_ENTITLEMENT_EXTENDED | Resolved customer access state for customer app rendering |

### 6.3 Downstream Dependencies (Writes To)

Visibility OS does **not** write to any OS. It produces read model projections for execution surfaces only.

| Consumer | Projection Consumed | Notes |
|---|---|---|
| CSP App | `CSP_CONNECTION_VIEW`, `CSP_QUALITY_VIEW`, `CSP_EARNINGS_VIEW`, `CSP_EXPOSURE_VIEW`, `CSP_ENFORCEMENT_VIEW`, `CHANGE_NOTICE_VIEW` | Execution surface. Product layer governs UI. |
| Ops Dashboard | All read models | Execution surface. |
| Strategy reporting | `STRATEGY_AGGREGATE_VIEW`, `ZONE_HEALTH_VIEW` | Execution surface. |
| Engineering monitoring | `SYSTEM_HEALTH_VIEW` | Execution surface. |
| Customer App | `CUSTOMER_ACCESS_VIEW` | Execution surface. Product layer governs customer-facing copy. |

### 6.4 Stub Interfaces (Pending)

- Compensation OS detailed settlement breakdown — currently abstracted for R1; detailed partner settlement view deferred to future amendment.

---

## §7 Interface Contract

### 7.1 Reads From (Event Consumption)

Visibility OS consumes events via the Event Bus (Runtime Architecture v1.2). It does not query OS state stores directly (per Runtime Architecture §1.3 SB-03).

All consumed events are Fact events (per Event Authority Registry §5). Visibility OS consumes no Command events and produces no Command events.

**Additional inbound events (v1.2+):**

| Event | Source | Purpose |
|---|---|---|
| COMP_CONNECTION_CREDIT_ISSUED | Compensation OS | Per-credit amounts for CSP wallet ledger (R1 visibility per VIS-CS-R1) |
| DEPOSIT_BALANCE_UPDATED | Payment OS | Deposit ledger balances for CSP (R1 visibility per VIS-PS-R1) |
| SYSTEM_CHANGE_NOTICE | SPR/Config layer | Partner-impacting parameter or rule change notification |
| CHANGE_ACKNOWLEDGED | CSP App | CSP acknowledgment of a change notice |
| CAEO_ACCESS_STATE_CHANGED | CAES | Resolved customer access state for the connection. Renders customer app service status. |
| CUSTOMER_ENTITLEMENT_EXTENDED | CAES | Entitlement extended due to supply disruption. Updates displayed plan end date. |

### 7.2 Writes To

Visibility OS does not emit events into the OS event bus. It produces read model projections served via the Read Model Service (RMS).

### 7.3 Read Model Contract Rules

**VM-01:** Read model projections are derived exclusively from Event Bus events. No projection may be computed from a direct query to an OS state store.

**VM-02:** Each read model projection carries a `projection_timestamp` and a `projection_state` (LIVE / STALE / UNAVAILABLE). Consumers must check `projection_state` before using the projection for any operational decision.

**VM-03:** A read model projection served in STALE state must include: the timestamp of the last successfully computed projection, the staleness duration, and the source signal that is delayed.

**VM-04:** Visibility OS must not serve a projection that exposes a SUPPRESSED signal to a role, regardless of the request method. Suppression is enforced at the read model layer — not at the UI layer. A suppressed signal cannot be exposed through any interface, API, or query, for any role.

**VM-05:** Read model projections are not authoritative system state. They are derived views. Any operational decision that requires authoritative state must trace back to the owning OS's event log.

**VM-06 — Projection state authority:** Projection state (LIVE / STALE / UNAVAILABLE) is determined exclusively by the Read Model Service, according to the latency parameters defined in this OS (P81-P84). No execution surface — including the CSP App, Ops Dashboard, or any API consumer — may override, suppress, or alter projection state flags. A UI team may not hide a STALE warning. A product decision may not suppress an UNAVAILABLE flag. Projection state is a system-produced governance signal, not a UX element.

**VM-07 — Suppression enforcement location:** Suppression rules (§4.3) must be enforced in the projection layer before data reaches any execution surface API. Suppression must not rely on client-side filtering, frontend logic, or UI-layer access control. A SUPPRESSED signal must not exist in the API response payload for an unauthorized role — it must be absent at source, not hidden at display. If a developer can extract a SUPPRESSED field by inspecting a raw API response, the suppression contract is violated. Enforcement is server-side, at projection construction time, before any data leaves the Read Model Service.

### 7.4 Source Authority

Visibility OS inherits source authority from upstream OS event contracts. It does not independently validate event correctness — if an event passed the Event Bus source validation (Architecture Reference §8A), Visibility OS treats it as valid input for projection construction.

---

## §8 Invariants

| ID | Invariant | Rationale |
|---|---|---|
| **INV-VIS-01** | Allocation routing logic and allocation pool composition are permanently suppressed for all roles. No exception, no override, no administrative bypass. | P1 — System-Led Demand. Routing is the core strategic function. Visibility into its mechanics enables gaming that directly undermines system integrity. |
| **INV-VIS-02** | No role may see another CSP's connection-level data. Role R1 (CSP) is scoped strictly to connections and zones assigned to them. | P8 — Role-Appropriate Visibility. P11 — Replaceability. CSPs must not be able to infer peer position or anticipate reassignment. |
| **INV-VIS-03** | Visibility OS emits no state-mutating events. It is read-only. Any future proposed change that requires Visibility OS to emit a state-changing event represents a scope violation — a new OS is needed, not an amendment to this one. | Structural boundary. Read models must not become a backdoor write path into OS state. |
| **INV-VIS-04** | Latency tier assignments are binding governance rules, not SLAs. Engineering may not change a read model's latency tier without a Visibility OS amendment. | Latency controls what actors can infer. An engineering-owned latency change is a de facto visibility policy change. |
| **INV-VIS-05** | A STALE projection must never be silently served. The actor must always be informed of the projection state. | E3 — No Invisible Starvation. Actors making operational decisions on silently stale data are being misled by the system. |
| **INV-VIS-06** | Enforcement threshold values (P-series parameters governing enforcement triggers) are suppressed for R1 and R3. They are visible to R2 only. | P6 — Pattern-Based Enforcement. Threshold visibility enables optimization of behavior to stay just below trigger points — defeating the pattern-based enforcement model. |
| **INV-VIS-07** | Compensation calculation formula (rate card logic, tier progression rules, bonus computation methodology) is suppressed for R1. CSPs see outcome (earnings amount, tier), not formula. | P9 — Feedback Without Bargaining. Formula visibility converts feedback into a negotiation input. |
| **INV-VIS-08** | Every partner-impacting parameter or rule change must emit SYSTEM_CHANGE_NOTICE and be delivered to affected CSPs via in-app change notice view. Timing buffer: effective_at = announced_at + 24-72h default. Emergency-path change notices with shorter buffer must still emit SYSTEM_CHANGE_NOTICE with documented reason and post-facto visibility — "emergency" does not exempt auditability. Acknowledgment captured. "I wasn't informed" eliminated by audit trail. | BDN-VIS-01. Partners' #1 ask is clarity on changes. |
| **INV-VIS-09** | Exposure band direction indicator (improving / stable / declining) for R1 must be computed over at least P87 cycles. Single-cycle fluctuations must not change the direction indicator. | Prevents gaming through short-term behavior modification timed to the measurement window. |
| **INV-VIS-10** | The Audit Trail View is append-only and immutable. Historical projections may not be altered retroactively when underlying state changes. | E1 — No Retroactive Changes. Audit integrity. |
| **INV-VIS-11** | Visibility OS may not introduce derived metrics that imply system decisions not present in OS state. A derived metric is invalid if computing it requires knowledge of a SUPPRESSED signal. Test: "Does producing this metric require access to a signal that is SUPPRESSED for the receiving role?" If yes, the metric must not be exposed to that role. Example of a violating metric: "Estimated routing priority" — this implies allocation mechanics that are permanently suppressed (INV-VIS-01). This invariant prevents analytic drift where legitimate-seeming metrics become indirect windows into suppressed system mechanics. | Prevents reverse-engineering of suppressed signals through derived outputs. Closes the analytic drift risk that INV-VIS-01 alone does not cover — a signal can be suppressed directly but reconstructable from a derived metric if this invariant is absent. |
| **INV-VIS-12** | RMS must expose per-credit amounts from `COMP_CONNECTION_CREDIT_ISSUED` to R1. Suppressing a CSP's own per-connection earning entries from their wallet display violates the trust principle of the governed platform — CSPs must be able to verify their own earnings. This invariant cannot be overridden by product or engineering configuration. | Trust principle — CSPs must see their own earning entries. |
| **INV-VIS-13** | RMS must expose deposit ledger balances from `DEPOSIT_BALANCE_UPDATED` to R1 in full, including `current_ledger_balance`, `credited_balance`, and `claimed_balance`. The `cash_status` field must always be displayed — CSP must clearly understand that ledger credits are not yet cash. | Trust principle — CSPs must see their own deposit collateral state. |

---

## §9 Trade-offs

| ID | Trade-off | Decision | Rationale |
|---|---|---|---|
| **TRD-VIS-01** | CSP visibility vs. gaming prevention | CSPs receive outcome-level signals, not the mechanics that produce them. This reduces CSP transparency relative to a fully open system. | P8 and P1 together require this. Full transparency would enable routing optimization, enforcement gaming, and territory behavior. The system's integrity depends on information asymmetry being structural, not accidental. |
| **TRD-VIS-02** | Latency freshness vs. gaming risk | L1 read models are near-real-time (<=60s). This is sufficient for operational decisions. Sub-second visibility of enforcement or allocation changes would enable real-time gaming. | Latency tiers are calibrated to operational need, not to maximum technical capability. |
| **TRD-VIS-03** | Ops visibility breadth vs. information security | R2 (Ops) has broad system visibility including other CSPs' data. This is necessary for operational management but creates insider risk. | Operational effectiveness requires Ops to see the full system state. Access control (who is credentialed as R2) is execution-layer identity management. Visibility OS defines what R2 may see; the organization governs who is R2. |
| **TRD-VIS-04** | Read model richness vs. engineering complexity | The read model catalogue defines 12 named projections. Each adds implementation complexity. | 12 projections covers the complete operational surface including change notices and customer access state. Additional projections (detailed analytics) are deferred to future amendments. |
| **TRD-VIS-05** | STALE notification vs. actor anxiety | Surfacing STALE state to actors may cause unnecessary concern. Suppressing it silently protects user experience. | INV-VIS-05 is non-negotiable. Silent staleness is a governance failure, not a UX optimization. The actor communication layer (PCA, execution surface) handles how STALE state is communicated to minimize anxiety — that is execution layer. |

---

## §10 Structural Assumptions

| ID | Assumption | Risk if Wrong | Mitigation |
|---|---|---|---|
| **ASM-VIS-01** | All upstream OSes emit complete, well-formed events through the Event Bus. Visibility OS assumes it can reconstruct read models from events alone without needing direct state store access. | If upstream events are incomplete or malformed, read models will be incorrect or stale. | Event Bus source validation (Architecture Reference §8A) is the first gate. Visibility OS monitors for event gaps per read model and transitions to STALE when gaps exceed P84. |
| **ASM-VIS-02** | Role assignment (which user is R1 / R2 / R3 / R4) is managed correctly by the execution-layer identity system. Visibility OS trusts role assertions from the authenticated session. | If role assignment is wrong (e.g., a CSP is credentialed as R2), they would receive Ops-level visibility. | Identity management is execution-layer governance. This OS defines what each role sees; the organization defines who holds each role. Role assignment errors are an organizational risk, not a Visibility OS design risk. |
| **ASM-VIS-03** | Latency tier defaults (P81-P83) are appropriate for Wave 2 launch conditions. The system can sustain L1 (60s) refresh rates at launch scale. | At higher scale, L1 projections may not be sustainable within budget, requiring tier relaxation. | Parameters P81-P83 are Tier 2 — adjustable by SPR amendment without Visibility OS unlock. Tier values can be relaxed as needed. |
| **ASM-VIS-04** | The Read Model Service (RMS) is a single downstream consumer of Visibility OS projections. Multiple competing RMS implementations do not exist simultaneously. | Multiple RMS instances with different projection logic would create inconsistent visibility across surfaces. | Runtime Architecture v1.2 defines RMS as a single service. Engineering owns the implementation. |

---

## §11 Feedback Loops

| Loop | Mechanism | Effect | Bounded By |
|---|---|---|---|
| **FL-VIS-01 — Quality visibility -> CSP effort** | CSP sees their own SLA state approaching AT_RISK or NON_COMPLIANT. This visibility motivates corrective effort. | Positive: CSP takes action before enforcement triggers. | P9 — visibility is outcome-level (state), not methodology. CSP cannot see exactly where they are relative to threshold. |
| **FL-VIS-02 — Exposure direction -> CSP behavior** | CSP sees exposure band direction indicator trending "declining." This creates incentive to improve performance. | Positive: behavioral signal without revealing the exact calculation. | INV-VIS-09 — direction indicator is computed over P87 cycles, preventing short-term gaming. |
| **FL-VIS-03 — Operational alerts -> Ops response** | Ops sees routing failure alerts in `OPERATIONAL_ALERTS_VIEW`. This triggers operational response (capacity intervention, zone restructuring). | Positive: system pressure signals reach the team that can act on them. | Alerts are threshold-based (P86). Not every routing failure triggers an alert — only sustained patterns. |
| **FL-VIS-04 — STALE projections -> engineering action** | Engineering sees STALE count rising in `SYSTEM_HEALTH_VIEW`. This triggers investigation of event bus or upstream service issues. | Positive: system health visibility drives proactive infrastructure response. | R4 sees infrastructure signals only — not economic or enforcement data. |

---

## §12 Failure Modes & Recovery

| ID | Failure Mode | Trigger | System Response | Recovery |
|---|---|---|---|---|
| **FM-VIS-01** | **Upstream OS event stream unavailable** | Source OS or Event Bus fails to deliver events for a read model's source signals | Projection transitions LIVE -> STALE. Actor notified. Last-known projection served with STALE flag and staleness timestamp. | When source restores: projection rebuilt from resumed event stream. If gap exists in event log, projection rebuilt from Event Log replay. |
| **FM-VIS-02** | **Projection exceeds P84 stale duration** | Source unavailability persists beyond P84 threshold | Projection transitions STALE -> UNAVAILABLE. Actor notified. No projection served for governance-critical views. | Full source restoration required before UNAVAILABLE -> LIVE transition. |
| **FM-VIS-03** | **Role boundary violation attempt** | Request for SUPPRESSED signal by unauthorized role | Request rejected at read model layer. Audit log entry created. No signal data returned. No error message that reveals the suppressed signal exists. | No recovery needed — this is a design-time enforcement rule, not a runtime failure. |
| **FM-VIS-04** | **Projection inconsistency with OS state** | A read model projection disagrees with OS state (e.g., connection shown as ACTIVE in projection, PAUSED in CL OS) | Projection is stale or lagging. INV-VIS-08 applies — OS state is authoritative. Visibility OS must not serve the inconsistent projection as authoritative. | Projection rebuild from Event Log. STALE state declared until rebuilt projection matches OS state. |
| **FM-VIS-05** | **Read Model Service failure** | RMS is unavailable | All projections become UNAVAILABLE for consumers of that RMS instance. Upstream OS operations are unaffected — Visibility OS failure does not cascade to OS state management. | RMS recovery. Projections rebuilt from Event Log. OS state was never at risk. |
| **FM-VIS-06** | **Latency tier breach without degraded state** | A read model lag exceeds its tier but the system does not declare STALE | Silent staleness — INV-VIS-05 violation | P81-P83 monitoring must detect tier breaches and trigger STALE declaration automatically. Engineering must implement breach detection before production. |

**Degraded mode principle:** Visibility OS failure is isolated from OS state management. The system continues to produce correct state (CLS, DAS, QS, etc.) regardless of Visibility OS health. Degraded visibility is an operational inconvenience; it is not a structural integrity failure.

---

## §13 Version History & Change Log

| Version | Date | Change | Author |
|---|---|---|---|
| v1.0 | 2026-03-07 | Initial draft. Full OSTF structure. 4 visibility principals (R1-R4). Signal Visibility Matrix: 25 signal classes x 4 roles x access level. 10 named read models. Latency tier governance (P81-P87). 10 invariants. Permanent suppression of allocation routing logic (INV-VIS-01). Latency as governance decision (INV-VIS-04). Read-only OS. Replaces "Data Access & Dashboard OS" naming. | Satyam + Claude |
| v1.1 | 2026-03-07 | Four structural fixes from consultant review. (1) VM-06: Projection state authority. (2) VM-07: Suppression enforcement at projection layer. (3) Latency parameter mapping corrected. (4) R4 economic signal boundary added. INV-VIS-11 added. LOCKED. | Satyam + Claude |
| v1.2 | 2026-03 | VIS-CS-R1 rule added: COMP_CONNECTION_CREDIT_ISSUED R1 visibility -- credit_type, amount, connection_id, issued_at, earning_period_id EXPOSED; recharge_event_ref SUPPRESSED. VIS-PS-R1 rule added: DEPOSIT_BALANCE_UPDATED R1 visibility -- all balance fields EXPOSED; condition_ref and entry_sequence SUPPRESSED. INV-VIS-12 and INV-VIS-13 added. LOCKED. | Satyam + Claude |
| v1.3 | 2026-03-19 | (1) Change communication protocol per BDN-VIS-01 -- CHANGE_NOTICE_VIEW (RM-VIS-11) added for SYSTEM_CHANGE_NOTICE + CHANGE_ACKNOWLEDGED consumption. INV-VIS-08 replaced (no silent partner-impacting changes). (2) CAEO event consumption per OI-CAEO-03 -- CUSTOMER_ACCESS_VIEW (RM-VIS-12) added for customer access state rendering. Two new inbound events (CAEO_ACCESS_STATE_CHANGED, CUSTOMER_ENTITLEMENT_EXTENDED). CAEO v1.0 added as upstream dependency. Read model count: 10 to 12. Invariant count: 11 to 13. | Satyam + Claude |

---

### Lock Status

**LOCKED.** March 19, 2026. Read Model Service specification may now be built against this locked version.

---

*Visibility OS v1.3 — LOCKED — March 19, 2026 — Wiom Internal*
