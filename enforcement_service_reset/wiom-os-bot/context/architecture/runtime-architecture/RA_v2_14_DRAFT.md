# Wiom Runtime Architecture v2.14

**Status:** DRAFT — pending Adit cross-review + Satyam sign-off
**Date:** March 27, 2026
**Supersedes:** v2.13 (March 24, 2026)
**Extends:** Wiom System Architecture Reference v1.1.5 §8A
**OS Universe:** 13 locked OSes (Wave 1 + Wave 2)
**Services:** 13 services + 5 named surfaces
**Canonical Events:** 119 canonical + 3 internal = 122 total
**Author:** Satyam + Claude
**v2.14 Migration:** v2.1 execution-layer alignment. No behavioral changes. Infrastructure additions + §3.3 consumer corrections per RR v1.11.

---

## Opening Clause

This document extends Architecture Reference v1.1.5 §8A. §8A remains the authoritative statement of signal transport requirements (delivery guarantees, source validation, idempotency, ordering, audit immutability, degraded-mode recovery). Runtime Architecture v2.8 defines the broader runtime contract: service ownership, state ownership, event taxonomy, canonical write boundaries, idempotency enforcement, event ordering and precedence, storage model, read model rules, replay and audit behavior, and failure recovery — as required to implement the locked OS universe without runtime-level authority drift.

**Amendment threshold asymmetry:**

| Document | Amendment Class | Process |
|---|---|---|
| Architecture Reference §8A | Constitutional | Same process as locked OS — founder decision, consultant review, version bump |
| Runtime Architecture | Binding implementation contract | Versioned amendment — founder decision + consultant review. Engineering may not change unilaterally. |
| Technology choices (implementation) | Engineering-owned | No Runtime Architecture amendment needed. Engineering selects technology, subject to §8A substrate requirements. |

**What this document does not do:**
- Does not select technology for any service
- Does not define API shapes or deployment topology
- Does not specify monitoring tooling or infrastructure configuration
- Does not replace individual OS interface contracts — those remain authoritative in their locked OS docs

**v2.1 Implementation Substrate (informational — engineering-owned):**

The v2.1 execution model implements §8A signal transport requirements using:
- **namastack-outbox** + **HttpRoutingPublisher** for transactional event dispatch (replaces in-process Spring Modulith event dispatch)
- **App Mesh** (AWS) with Envoy sidecars for mTLS service-to-service identity
- **Permit.io PDP** for service authorization (replaces X-Source-Service header trust)
- **AWS Glue Schema Registry** for pre-dispatch event schema validation
- **Fivetran → Snowflake** for analytical audit trail (supplements PostgreSQL real-time audit)

These are technology choices per the amendment threshold table above (engineering-owned). They do not alter service ownership, event authority, or domain boundaries. The §8A substrate requirements (delivery guarantees, source validation, idempotency, ordering, audit immutability, degraded-mode recovery) remain unchanged and are implemented by these components.

---

## §1 Service Ownership Model

Each locked OS maps to exactly one runtime service. A service is the sole implementation authority for its OS's state machine, signals, and invariants.

### §1.1 Service Registry

| # | Service | Abbreviation | Implements | State Domain | Wave | Registered in |
|---|---|---|---|---|---|---|
| 1 | Connection Lifecycle Service | CLS | CL OS v1.3 | Connection canonical state (6 states, 11 transitions) | 2 | RA v1.x |
| 2 | Demand & Allocation Service | DAS | D&A OS v1.4 | Allocation state per connection; zone routing; CSP eligibility | 2 | RA v1.x |
| 3 | Quality Service | QS | Quality OS v1.10 | SLA state per CSP | 1 | RA v1.x |
| 4 | Enforcement Service | ES | Enforcement OS v1.6 | Enforcement posture per CSP | 1 | RA v1.x |
| 5 | Compensation Service | CS | Compensation OS v1.9 | Compensation entitlement per CSP | 2 | RA v1.x |
| 6 | Payment Service | PS | Payment OS v1.8 | Payment obligation and settlement state | 1 | RA v1.x |
| 7 | Asset Custody Service | ACS | ACS v1.5 | Device custody state per asset (netbox_id). 10 canonical outbound events. | 1 | RA v1.x |
| 8 | Exit Service | XS | Exit OS v1.7 | CSP exit state machine (S0–S6, B-paths) | 2 | RA v1.x |
| 9 | Capacity & Coverage Service | CCS | CC OS v1.4 | Zone topology, CSP cap, eligibility | 2 | RA v1.x |
| 10 | Support & Resolution Service | SRS | SR OS v1.2 | Complaint lifecycle state; complaint audit records | 2 | RA v2.4 |
| 11 | Capability Intervention Service | CIS | CI OS v1.3 | Capability intervention lifecycle state per CSP; intervention audit records | 2 | RA v2.5 |
| 12 | Customer Access Entitlement Service | CAES | CAEO v1.0 | Resolved customer access state (ENABLED/BLOCKED/BLOCKED_BY_SUPPLY) per connection | 2 | RA v2.7 |
| 13 | Onboarding Service | ONB | Onboarding Flow Spec v1.0 | CSP re-entry evaluation state per csp_id | 2 | RA v2.7 |

**Named System Surfaces:**

| # | Surface | Governing Spec | Events | Registered in |
|---|---|---|---|---|
| 1 | RECHARGE_VALIDATOR | CL OS v1.3 SB-04 | RECHARGE_EXPIRED, RECHARGE_CONFIRMED | RA v1.x |
| 2 | CUSTOMER_RECHARGE_VALIDATOR | CRV-SPEC-01 v1.0 | CUSTOMER_RECHARGE_CONFIRMED, CUSTOMER_RECHARGE_EXPIRED, CUSTOMER_PAYMENT_REVERSED | RA v2.7 |
| NS3 | telemetry-pipeline-svc | Telemetry Pipeline | TELEMETRY_SNAPSHOT_AVAILABLE | RA v2.9 |
| NS4 | config-svc | Configuration & Parameter Propagation | SYSTEM_CHANGE_NOTICE, CHANGE_ACKNOWLEDGED | RA v2.9 |
| NS5 | strategy-ops-svc | Strategy & Operations Surface | ZONE_SUPPLY_ACTION_REQUIRED (consumed), ZONE_PIPELINE_STATUS (emitted) | RA v2.11 |

**Infrastructure:**

| Component | Role |
|---|---|
| Event Bus | Transport substrate (§8A) — event delivery, ordering, source validation. v2.1: implemented via namastack-outbox + HttpRoutingPublisher with Redis routing config. |
| Audit Log | Append-only filtered view of Event Log — state transition history (see §7.1). v2.1: PostgreSQL (real-time, same transaction) + Snowflake via Fivetran (analytical, 1-5 min). |
| Service Mesh | v2.1: App Mesh (AWS) with Envoy sidecars — mTLS for cryptographic service-to-service identity. |
| Authorization Layer | v2.1: Permit.io PDP (sidecar per pod) — centralized policy-based service authorization backed by mTLS identity. |
| Schema Registry | v2.1: AWS Glue Schema Registry — pre-dispatch JSON schema validation for all FACT, COMMAND, and PROJECTION events. |

**Note on RECHARGE_VALIDATOR:** RECHARGE_VALIDATOR is a named system surface, not a service. It has no state store. It may only emit `RECHARGE_EXPIRED` and `RECHARGE_CONFIRMED` — these are the only Fact events it is authorized to produce. Any expansion of its authority (new event types, new state ownership) requires a formal OS amendment. This constraint prevents it from evolving into a hidden service authority.

**Note on CUSTOMER_RECHARGE_VALIDATOR:** CUSTOMER_RECHARGE_VALIDATOR is a named system surface, not a service. It has no state store and no canonical state. Canonicalization only — no business logic. Mirrors RECHARGE_VALIDATOR architecture. Governed by CRV-SPEC-01 v1.0.

**Note on NS5 (Strategy & Operations Surface):** NS5 is a named system surface representing the strategy & operations interface. In v1, NS5 is not deployed as a service — consumption is via ops dashboard / manual process. NS5 may emit ZONE_PIPELINE_STATUS and consume ZONE_SUPPLY_ACTION_REQUIRED. It does not make allocation, routing, or quality decisions.

**Note on entity scope ownership:** ACS (Asset Custody Service) owns the `asset` entity scope. No other service may emit asset-scoped events without a Runtime Architecture amendment.

**Note on RMS removal (v2.8):** Read Model Service (RMS) was removed as a standalone service per Scaffold v2.7 SB-05. Projections are now per-service (`projection/` package) + Snowflake (Fivetran CDC). RMS parameters (P81-P88, P112, P164) are governed by Distributed Read Layer Rules (Scaffold v2.7 §4). All former "RMS" consumer references in event tables are replaced with "projection layer".

### §1.2 Canonical State Stores

Each service owns exactly one state store. No two services share a state store.

| Service | Canonical State Store | Primary Key | State Domain |
|---|---|---|---|
| CLS | `ConnectionStateStore` | `connection_id` | Connection lifecycle state (6 states) |
| DAS | `AllocationStateStore` | `connection_id` | Allocation state per connection; CSP assignment |
| QS | `SLAStateStore` | `csp_id` | SLA state per CSP |
| ES | `EnforcementStateStore` | `csp_id` | Enforcement posture per CSP |
| CS | `CompensationStateStore` | `csp_id` | Entitlement, payout records |
| PS | `PaymentStateStore` | `obligation_id` | Payment obligations and settlement |
| ACS | `AssetCustodyStateStore` | `asset_id` | Device custody state |
| XS | `ExitStateStore` | `csp_id` | Exit state machine (S0–S6) |
| CCS | `CapacityStateStore` | `zone_id` + `csp_id` | Zone topology, P46 cap, eligibility |
| SRS | `ComplaintStateStore` | `complaint_id` | Complaint lifecycle state |
| CIS | `InterventionStateStore` | `csp_id` | Capability intervention lifecycle state |
| CAES | `CustomerAccessStateStore` | `connection_id` | Customer access state (ENABLED/BLOCKED/BLOCKED_BY_SUPPLY) |
| ONB | `OnboardingStateStore` | `csp_id` | CSP re-entry evaluation state |

**SS-01:** State store schemas are implementation-defined. This table defines logical ownership — not physical schema, technology, or table structure.

**SS-02:** A service's state store is not accessible via API or query by any other service. The only inter-service data flow is the Event Bus.

**SS-03:** State store contents are always reconstructible from the Event Log via replay. If they diverge, Event Log is authoritative (SM-01).

### §1.3 Service Boundary Rules

**SB-01:** Each service owns exactly one OS's state domain. No service may own, write, or adjudicate state in another service's domain.

**SB-02:** Services communicate exclusively through the Event Bus. No service reads another service's state store directly. Read models (§7) are the only exception — they are derived, not authoritative.

**SB-03:** If a service needs information owned by another service, it consumes that service's outbound events. It does not query that service's database.

**SB-04:** A service may cache a read-only projection of upstream events for local computation (e.g., CLS caching last-known CSP exit state for T10/T11 gate evaluation). That cache is non-authoritative — the upstream service's state store is the truth.

---

## §2 State Ownership Rules

### §2.1 Ownership Table

| State Domain | Owning Service | Canonical Signal Source | No Other Service May... |
|---|---|---|---|
| Connection state (REQUESTED -> DEACTIVATED) | CLS | CL OS v1.3 §4 state machine | Transition a connection's lifecycle state |
| Allocation state (UNASSIGNED -> REASSIGNED) | DAS | D&A OS v1.4 §4 state machine | Assign or reassign a connection to a CSP |
| CSP quality state (COMPLIANT / AT_RISK / NON_COMPLIANT) | QS | Quality OS v1.10 §4 | Set or override SLA state |
| CSP enforcement posture (ACTIVE / RESTRICTED / SUSPENDED / TERMINATED) | ES | Enforcement OS v1.6 §4 | Declare a CSP restricted or suspended |
| Compensation entitlement | CS | Compensation OS v1.9 §4 | Compute or modify earnings |
| Payment obligation | PS | Payment OS v1.8 §4 | Mark an obligation paid or settled |
| Device custody state | ACS | ACS v1.5 §4 | Transfer custody or mark asset idle |
| CSP exit state (S0–S6) | XS | Exit OS v1.7 §4 | Progress or resolve a CSP exit |
| Zone topology / CSP cap | CCS | CC OS v1.4 §4 | Modify zone eligibility or P46 cap |
| Complaint lifecycle state | SRS | SR OS v1.2 §4 | Transition complaint state |
| Capability intervention lifecycle state | CIS | CI OS v1.3 §4 | Assign or modify intervention plans |
| Customer access state | CAES | CAEO v1.0 | Write resolved access state per connection |
| CSP re-entry evaluation | ONB | Onboarding Flow Spec v1.0 | Evaluate or approve CSP re-entry |

### §2.2 Write Authority Invariants

**WA-01:** State transitions are produced by the owning service only, in response to authorized inbound events. No other trigger path exists at runtime.

**WA-02:** No ops system, admin tool, or execution surface may directly mutate a service's state store. If ops must act, it emits an authorized event through the Event Bus — the service processes it and produces the state change.

**WA-03:** Enforcement OS acts on connection state indirectly: Enforcement -> Exit OS (B2 path) -> CLS receives `SYSTEM_DEACTIVATION`. Enforcement OS does not emit `SYSTEM_DEACTIVATION` directly. This chain is invariant.

**WA-04:** Connection state is the atomic economic unit. Any state transition of a connection must be traceable to an event_id in the Audit Log. No connection state change without a corresponding audit record.

---

## §3 Event Taxonomy

All canonical events in the locked OS universe. Organized by producing service.

### §3.1 Connection Lifecycle Service — Outbound

These events are emitted by CLS on state transitions. They are the authoritative signals for connection state changes.

| Event | Trigger Transition | Key Consumers |
|---|---|---|
| `CL_CONNECTION_REQUESTED` | T0: new connection object created in REQUESTED state | DAS (req), QS (req) |
| `CL_STATE_CHANGED` | T1 (REQUESTED->PENDING_INSTALL), T3 (PENDING_INSTALL->REQUESTED) | Internal (CLS self-consumed), projection layer |
| `CL_CONNECTION_ACTIVATED` | T2 (PENDING_INSTALL->ACTIVE), T5 resume (PAUSED->ACTIVE) | CS (req), QS (req), CCS (req), CAES (req), projection layer |
| `CL_CONNECTION_PAUSED` | T4 (ACTIVE->PAUSED) | CCS (req), QS (req), CAES (req), projection layer |
| `CL_DEACTIVATION_INITIATED` | T6 (ACTIVE->PENDING_DEACTIVATION), T7 (PAUSED->PENDING_DEACTIVATION), T10, T11 | CS (req), ACS (req), DAS (req), CCS (req), projection layer |
| `CL_CONNECTION_DEACTIVATED` | T8 (PENDING_DEACTIVATION->DEACTIVATED) | DAS (req), CS (req), QS (req), projection layer |
| `CL_CSP_CHANGED` | T1 on reassignment path (csp_id changes) | CS (req), QS (req), projection layer |

### §3.2 Connection Lifecycle Service — Inbound

These events are consumed by CLS. Source authority is enforced per CL OS Appendix A Source Authority Matrix.

| Event | Authorized Source | Triggers |
|---|---|---|
| `ALLOCATION_ACCEPTED` | DAS (D&A OS v1.4) | T1: REQUESTED -> PENDING_INSTALL |
| `INSTALLATION_COMPLETE` | Field/CSP App (execution surface) | T2: PENDING_INSTALL -> ACTIVE |
| `INSTALLATION_FAILED` | Field/CSP App (execution surface) | T3: PENDING_INSTALL -> REQUESTED |
| `RECHARGE_EXPIRED` | RECHARGE_VALIDATOR | T4: ACTIVE -> PAUSED |
| `RECHARGE_CONFIRMED` | RECHARGE_VALIDATOR | T5: PAUSED -> ACTIVE |
| `USER_DEACTIVATION_REQUEST` | Customer App (execution surface) | T6: ACTIVE -> PENDING_DEACTIVATION |
| `SYSTEM_DEACTIVATION` | Exit OS (XS) only | T6/T7/T10/T11: any non-terminal -> PENDING_DEACTIVATION |
| `PAUSE_DURATION_EXCEEDED` | CLS internal timeout engine (P76) | T7: PAUSED -> PENDING_DEACTIVATION |
| `DEACTIVATION_COMPLETE` | CS (Compensation settled) + ACS (Custody recovered) | T8: PENDING_DEACTIVATION -> DEACTIVATED |
| `REASSIGNMENT_COMPLETE` | DAS (D&A OS v1.4) | Attribute update: csp_id change, no state transition |
| `REQUEST_EXPIRED` | CLS internal timeout engine (P74) | T9: REQUESTED -> DEACTIVATED |

### §3.3 Other OS Services — Key Outbound Events

| Producing Service | Event | Primary Consumers |
|---|---|---|
| DAS | `ALLOC_STATE_ROUTING_FAILURE` | XS (S4 gate), CCS, projection layer |
| DAS | `ALLOC_STATE_ZONE_SUPPLY` | XS (S4 gate), CCS |
| DAS | `DECLINE_PATTERN_{CSP_ID}` | QS, ES |
| DAS | `LOW_CONVERSION_PATTERN_DETECTED` | ES |
| DAS | `SINGLE_PROVIDER_CONTINUITY_ACTIVE` | CCS |
| DAS | `ZONE_SUPPLY_DEFICIT_SIGNAL` | CCS |
| DAS | `P46_BREACH_BY_CONTINUITY` | CCS |
| DAS | `EMERGENCY_OVERRIDE_ACTIVATED` | projection layer |
| DAS | `EMERGENCY_OVERRIDE_EXPIRED` | projection layer |
| DAS | `REMEDIATION_PLAN_SUBMITTED` | CCS (req) |
| XS | `SYSTEM_DEACTIVATION` | CLS (per-connection) |
| XS | `EXIT_TRIGGER_USER_STATE_CHANGE` | CLS (user communication pathway) |
| XS | `EXIT_TRIGGER_UPSIDE_PAUSE` | CS |
| XS | `EXIT_TRIGGER_SETTLEMENT` | CS, PS |
| XS | `EXIT_ABORTED` | DAS, CCS, projection layer |
| XS | `REALLOCATION_TIMEOUT_REACHED` | DAS, projection layer |
| XS | `EXIT_INITIATED` | DAS, CS, ACS, CCS, CIS, projection layer |
| XS | `EXIT_STAGE_CHANGED` | CS, DAS, ACS, projection layer |
| XS | `EXIT_COMPLETED` | DAS, CS, ACS, CCS, ONB, projection layer |
| CCS | `CSP_ZONE_ELIGIBILITY_{CSP_ID}_{ZONE_ID}` | DAS |
| CCS | `ZONE_DEFINITION_{ZONE_ID}` | DAS (req), XS |
| CCS | `ZONE_CLASSIFICATION_{ZONE_ID}` | DAS (req) |
| CCS | `ZONE_REDUNDANCY_PRESSURE_{ZONE_ID}` | DAS (Tier 1 advisory) |
| CCS | `ZONE_REDUNDANCY_CRITICAL_{ZONE_ID}` | DAS (Tier 2 binding — Fact: triggers binding remediation obligation INV-CCO-08) |
| CCS | `ZONE_SUPPLY_PRESSURE_{ZONE_ID}` | DAS |
| CCS | `COVERAGE_STATE_ALTERNATE_AVAILABLE` | XS (S4 gate) |
| CCS | P46 per CSP per zone | DAS (cap input) |
| CCS | `ZONE_INACTIVE_DECLARED` | DAS, projection layer |
| CCS | `ZONE_INACTIVE_REVERSED` | DAS, projection layer |
| CCS | `CAPACITY_BREACH_CRITICAL` | DAS |
| CCS | `ZONE_CAPACITY_DEFICIT_CONFIRMED` | projection layer |
| CCS | `ZONE_SUPPLY_RECOVERY_DETECTED` | projection layer |
| CCS | `COVERAGE_SHRUNK` | projection layer |
| CCS | `COVERAGE_RESTORED` | projection layer |
| CCS | `ZONE_SUPPLY_DEFICIT_PERSISTING` | projection layer |
| CCS | `CROSS_ZONE_DIRECTIVE` | DAS |
| CCS | `ZONE_VIABILITY` | XS, projection layer |
| CCS | `ZONE_CAPACITY_SATURATION` | projection layer |
| CCS | `STRUCTURAL_NON_COMPLIANCE` | projection layer |
| CCS | `ELIGIBILITY_INCONSISTENCY` | DAS |
| CCS | `CAPACITY_CAP_UPDATED` | DAS |
| QS | `QUAL_STATE_NON_COMPLIANT` | ES, DAS, CIS, CCS |
| QS | `QUAL_STATE_AT_RISK` | ES, DAS, CIS, XS |
| QS | `QUAL_STATE_COMPLIANT` | ES, CIS, projection layer |
| QS | `EVALUATION_CYCLE_CLOSED` | ES, CS |
| QS | `TELEMETRY_RELIABILITY_BREACH` | ES |
| QS | `COMPLAINT_VOLUME_ANOMALY_FLAG` | projection layer |
| QS | `CUSTOMER_RATING_SUBMITTED` | projection layer |
| QS | `QUAL_STATE_RECOVERY` | ES, projection layer |
| ES | Enforcement triggers | XS (B2 path), DAS, CS |
| ES | `ENFORCEMENT_POSTURE_UPDATED` | CS (req), DAS (req), projection layer (CSP_ENFORCEMENT_VIEW) |
| ES | `CAPABILITY_RESET_TRIGGERED` | CIS |
| ES | `RESET_CLEARED` | projection layer |
| ES | `ES_HEALTHY_CYCLE_CONFIRMED` | CS, projection layer |
| CS | `COMP_ENTITLEMENT_UPDATED` | projection layer (CSP_EARNINGS_VIEW) |
| CS | `COMP_SETTLEMENT_STATUS_UPDATED` | projection layer (CSP_EARNINGS_VIEW) |
| CS | `COMP_CONNECTION_CREDIT_ISSUED` | projection layer |
| CS | `SETTLEMENT_LOCKED` | PS |
| CS | `COMP_INTERVENTION_SUPPORT_CREATED` | projection layer, PS |
| CS | `COMP_POSTURE_CHANGED` | PS, projection layer |
| CS | `SETTLEMENT_CORRECTION_ISSUED` | PS (req), projection layer |
| ACS | `CUSTODY_STATE_CHANGED` | PS, projection layer |
| ACS | `CUSTODY_CARRY_FEE_ACCRUED` | CS, PS, projection layer |
| ACS | `CUSTODY_CONDITION_CLASSIFIED` | PS, projection layer |
| ACS | `CUSTODY_CONFIRMED` | PS, projection layer |
| ACS | `CUSTODY_PATTERN_UPDATED` | ES, projection layer |
| ACS | `DEVICE_ORDER_REQUESTED` | projection layer |
| ACS | `DEVICE_ORDER_APPROVED` | projection layer |
| ACS | `DEVICE_ORDER_REJECTED` | projection layer |
| ACS | `DEVICE_ORDER_DISPATCHED` | projection layer |
| ACS | `DEVICE_ORDER_TIMEOUT` | projection layer |
| ACS | `DEVICE_WRITE_OFF_TRIGGERED` | projection layer |
| ACS | `DEVICE_WRITE_OFF_CONFIRMED` | XS, PS, ES, projection layer |
| PS | `ASSET_LIABILITY_SETTLED` | projection layer |
| PS | `SETTLEMENT_EXECUTION_COMPLETE` | XS (req), CS (req), projection layer |
| PS | `WITHDRAWAL_INITIATED` | projection layer |
| PS | `WITHDRAWAL_COMPLETED` | projection layer, Notification Service |
| PS | `WITHDRAWAL_FAILED` | projection layer, Notification Service |
| PS | `LIABILITY_AUTO_ADJUSTED` | None (audit only) |
| SRS | `COMPLAINT_RECEIVED` | projection layer, Ops dashboard |
| SRS | `COMPLAINT_CLASSIFIED` | projection layer |
| SRS | `COMPLAINT_TASK_CREATED` | projection layer |
| SRS | `COMPLAINT_ESCALATED` | projection layer, Ops dashboard |
| SRS | `COMPLAINT_RESOLVED` | projection layer |
| SRS | `COMPLAINT_RESOLUTION_SIGNAL` | QS (Service Resolution domain), projection layer |
| SRS | `SRS_HEALTHY_WINDOW_CONFIRMED` | QS, projection layer |
| SRS | `COMPLAINT_RECLASSIFIED_TO_PLATFORM` | QS, projection layer |
| SRS | `FIRST_RESPONSE_MISSED` | QS (req) |
| SRS | `TASK_AUTO_REASSIGNED` | projection layer |
| SRS | `PLATFORM_TAKEOVER_INITIATED` | projection layer |
| ~~CIS~~ | ~~`CI_RESET_STARTED`~~ | **DEREGISTERED** — CAPABILITY_RESET state eliminated in CI OS v1.3. |
| CIS | `CI_INTERVENTION_PLAN_ASSIGNED` | projection layer |
| CIS | `CI_ROUTING_TAPER_ACTIVE` | DAS |
| CIS | `CI_ROUTING_TAPER_LIFTED` | DAS |
| CIS | `CI_SUPPORT_DISBURSEMENT_APPROVED` | CS |
| ~~CIS~~ | ~~`CI_INTERVENTION_EXTENDED`~~ | **DEREGISTERED** — PROLONGED_INTERVENTION state eliminated in CI OS v1.3. |
| CIS | `CI_RECOVERY_CONFIRMED` | ES |
| CIS | `CI_EXIT_RECOMMENDED` | XS |
| CIS | `CI_TERMINATED_BY_EXIT` | XS, ES, CS, projection layer |
| CAES | `CAEO_ACCESS_STATE_CHANGED` | SRS, projection layer |
| CAES | `CUSTOMER_ENTITLEMENT_EXTENDED` | projection layer |
| ONB | `CSP_REENTRY_EVALUATED` | projection layer |
| ONB | `CSP_REENTRY_APPROVED` | projection layer |
| ONB | `CSP_REENTRY_DENIED` | projection layer |
| NS3 | `TELEMETRY_SNAPSHOT_AVAILABLE` | QS (req) |
| NS5 | `ZONE_PIPELINE_STATUS` | CCS |
| config/SPR layer | `SYSTEM_CHANGE_NOTICE` | CSP App |
| config/SPR layer | `CHANGE_ACKNOWLEDGED` | config/SPR layer (internal) |
| RECHARGE_VALIDATOR | `RECHARGE_EXPIRED` | CLS |
| RECHARGE_VALIDATOR | `RECHARGE_CONFIRMED` | CLS |
| CUSTOMER_RECHARGE_VALIDATOR | `CUSTOMER_RECHARGE_CONFIRMED` | CAES |
| CUSTOMER_RECHARGE_VALIDATOR | `CUSTOMER_RECHARGE_EXPIRED` | CAES |
| CUSTOMER_RECHARGE_VALIDATOR | `CUSTOMER_PAYMENT_REVERSED` | CAES |

**Enforcement OS firewall (SRS):** Enforcement OS must not subscribe directly to any SRS event. The only valid path from SRS to Enforcement OS is: COMPLAINT_RESOLUTION_SIGNAL -> Quality OS -> Enforcement OS. Per SR OS v1.2 INV-SR-18 and ESR v2.4 SRS-ESR-01.

### §3.4 Event Class Definitions

All events in the canonical taxonomy belong to exactly one of three classes. Class determines how a consuming service must treat the event — particularly during replay.

| Class | Definition | Replay Behavior | Examples |
|---|---|---|---|
| **Fact** | Something that happened. Records a state change or outcome that has already occurred. Immutable truth. | Safe to replay — reconstruct state without triggering side-effects | `CL_CONNECTION_ACTIVATED`, `CL_CONNECTION_PAUSED`, `CL_CONNECTION_DEACTIVATED`, `RECHARGE_EXPIRED`, `RECHARGE_CONFIRMED` |
| **Command** | Something being requested. Instructs a downstream service to take an action. Not a record of what happened — a trigger for what must happen. | Must NOT replay — re-processing a command re-triggers the action (double-payment, double-notification) | `EXIT_TRIGGER_SETTLEMENT`, `EXIT_TRIGGER_UPSIDE_PAUSE`, `SYSTEM_DEACTIVATION`, `EXIT_TRIGGER_USER_STATE_CHANGE` |
| **Projection** | A derived signal representing system-level pressure or advisory state. Not an event that happened to a specific entity — a system-level observation for downstream planning. | Safe to replay for state reconstruction; consumers must not treat as authoritative truth | `ZONE_REDUNDANCY_PRESSURE`, `ZONE_SUPPLY_PRESSURE` |

**EC-01:** A Fact event records completed reality. Consumers may use it to reconstruct state, update read models, and trigger downstream processing.

**EC-02:** A Command event must be processed exactly once. If a Command is replayed, the consuming service must check whether it was already processed (idempotency key) and discard if so — it must not re-execute the action.

**EC-02a — SYSTEM_DEACTIVATION replay rule:** `SYSTEM_DEACTIVATION` is classified as a Command at emission time (Exit OS emits it as an instruction to CLS). However, once CLS processes it, it produces Fact events: `CL_DEACTIVATION_INITIATED` and ultimately `CL_CONNECTION_DEACTIVATED`. During replay, state reconstruction must derive the connection's deactivated state from those downstream Fact events — not by re-executing `SYSTEM_DEACTIVATION`. If replay encounters `SYSTEM_DEACTIVATION` in the Event Log, it must check the idempotency key and discard if the corresponding Fact events already exist. Re-executing `SYSTEM_DEACTIVATION` during replay would re-trigger settlement and custody chains incorrectly.

**EC-03:** A Projection event is advisory. No OS may make a binding governance decision based solely on a Projection — it must be combined with authoritative state from the owning service.

**EC-04:** Event class is fixed at the time of emission. A service may not reclassify an event type at runtime.

**EC-05 — Command completion rule:** A Command is considered complete only when the corresponding Fact event(s) are emitted by the consuming service. Command emission alone does not constitute completion. Downstream services that depend on the outcome of a Command must wait for the resulting Fact, not the Command itself.

Example: `SYSTEM_DEACTIVATION` (Command) is complete only when CLS emits `CL_DEACTIVATION_INITIATED` (Fact). Compensation OS must not trigger settlement based on `SYSTEM_DEACTIVATION` — it must wait for `CL_DEACTIVATION_INITIATED` or `CL_CONNECTION_DEACTIVATED`. Triggering settlement on Command emission rather than Fact emission is a timing defect that will cause premature settlement before the connection state transition is confirmed.

**EC-06 — Trigger Ownership Rule (v1.0):**

Any event that deterministically causes a canonical state transition in a service's state machine must be recorded in the Event Log as a canonical Fact under the RA event taxonomy, and must be bus-visible. Such events must not be classified as Commands or Projections.

The service whose state machine depends on the transition owns the trigger definition and the emission of the canonical Fact. Shared timer infrastructure may schedule or execute the trigger, but does not become the semantic owner of the event and is not a valid entry in the Event Authority Registry under EA-01.

Technology choice for scheduling is engineering-owned. Semantic ownership of the resulting Fact is not.

**EC-06 Implications:**

| Scenario | Rule |
|---|---|
| Timeout triggers a state transition (e.g. PAUSE_DURATION_EXCEEDED -> T7) | Timeout event must be a canonical Fact on the bus. Owning service emits it. Timer infra fires the clock only. |
| Completion event triggers terminal transition (e.g. DEACTIVATION_COMPLETE -> T8) | Completion event must be a canonical Fact on the bus. CLS emits it after receiving downstream confirmation facts. |
| Internal signal never reaches the bus | Invalid if that signal deterministically causes a state transition — SS-03 and RA-01 require reconstructibility from Event Log. |
| Timer infra component listed as emitter in Event Authority Registry | Invalid under EA-01 — timer infra is not a domain service and has no state machine authority. |

**Why EC-06 exists:** SS-03 requires state stores to be reconstructible from the Event Log. RA-01 requires replay from the Event Log. If a timeout or completion trigger is internal-only and never enters the log, the resulting state transition cannot be replayed deterministically. This violates SS-03. EC-06 makes that implication explicit and binding.

**Resolved class of ambiguity (Wave 1 + Wave 2):**

| OS | Timeout/completion trigger | Resolution under EC-06 |
|---|---|---|
| CLS | PAUSE_DURATION_EXCEEDED | CLS-owned Fact, bus-visible |
| CLS | REQUEST_EXPIRED | CLS-owned Fact, bus-visible |
| CLS | DEACTIVATION_COMPLETE | CLS-owned Fact, bus-visible — emitted after CS + ACS confirmation facts received, or P77 backstop |
| Payment OS | Settlement cycle completion | Payment Service-owned Fact, bus-visible |
| Exit OS | Exit completion | Exit Service-owned Fact, bus-visible |
| Compensation OS | Settlement timing | Compensation Service-owned Fact, bus-visible |

---

### §3.5 Taxonomy Rules

**ET-01:** The events in §3.1–§3.3 and §5 are the complete canonical event set for the locked OS universe (119 canonical + 3 internal = 122 total events). No service may emit event types not listed here without a Runtime Architecture amendment.

### §3.6 Canonical Event Summary Table

Derived directly from §5 Event Authority Registry. All 122 events (119 canonical + 3 internal), source service, class, and entity_scope. Engineers may verify completeness here without cross-referencing §3.1–§3.3 and §5.

**Note on naming:** CCS and some DAS events appear with dynamic suffixes in §5 (e.g. `ZONE_DEFINITION_{ZONE_ID}`). ESR normalises these to static canonical names per ESR naming rules. Both refer to the same canonical event.

| # | Event | Source Service | Class | Entity Scope |
|---|---|---|---|---|
| 1 | `CL_CONNECTION_REQUESTED` | CLS | Fact | connection |
| 2 | `CL_STATE_CHANGED` | CLS | Internal | connection |
| 3 | `CL_CONNECTION_ACTIVATED` | CLS | Fact | connection |
| 4 | `CL_CONNECTION_PAUSED` | CLS | Fact | connection |
| 5 | `CL_DEACTIVATION_INITIATED` | CLS | Fact | connection |
| 6 | `CL_CONNECTION_DEACTIVATED` | CLS | Fact | connection |
| 7 | `CL_CSP_CHANGED` | CLS | Fact | connection |
| 8 | `PAUSE_DURATION_EXCEEDED` | CLS (internal timeout) | Internal | connection |
| 9 | `REQUEST_EXPIRED` | CLS (internal timeout) | Fact | connection |
| 10 | `RECHARGE_EXPIRED` | RECHARGE_VALIDATOR | Fact | connection |
| 11 | `RECHARGE_CONFIRMED` | RECHARGE_VALIDATOR | Fact | connection |
| 12 | `ALLOCATION_ACCEPTED` | DAS | Fact | connection |
| 13 | `REASSIGNMENT_COMPLETE` | DAS | Fact | connection |
| 14 | `ALLOC_STATE_ROUTING_FAILURE` | DAS | Fact | zone |
| 15 | `ALLOC_STATE_ZONE_SUPPLY` | DAS | Fact | zone |
| 16 | `DECLINE_PATTERN_{CSP_ID}` | DAS | Fact | csp |
| 17 | `QUAL_STATE_AT_RISK` | QS | Fact | csp |
| 18 | `QUAL_STATE_NON_COMPLIANT` | QS | Fact | csp |
| 19 | `QUAL_STATE_COMPLIANT` | QS | Fact | csp |
| 20 | `SYSTEM_DEACTIVATION` | XS | Command | connection |
| 21 | `EXIT_TRIGGER_USER_STATE_CHANGE` | XS | Command | csp |
| 22 | `EXIT_TRIGGER_UPSIDE_PAUSE` | XS | Command | csp |
| 23 | `EXIT_TRIGGER_SETTLEMENT` | XS | Command | csp |
| 24 | `COVERAGE_STATE_ALTERNATE_AVAILABLE` | CCS | Fact | zone |
| 25 | `ZONE_REDUNDANCY_PRESSURE_{ZONE_ID}` | CCS | Projection | zone |
| 26 | `ZONE_REDUNDANCY_CRITICAL_{ZONE_ID}` | CCS | Fact | zone |
| 27 | `CSP_ZONE_ELIGIBILITY_{CSP_ID}_{ZONE_ID}` | CCS | Fact | zone |
| 28 | `ZONE_DEFINITION_{ZONE_ID}` | CCS | Fact | zone |
| 29 | `ZONE_CLASSIFICATION_{ZONE_ID}` | CCS | Fact | zone |
| 30 | `ZONE_SUPPLY_PRESSURE_{ZONE_ID}` | CCS | Projection | zone |
| 31 | `COMP_ENTITLEMENT_UPDATED` | CS | Fact | csp |
| 32 | `COMP_SETTLEMENT_STATUS_UPDATED` | CS | Fact | csp |
| 33 | `ENFORCEMENT_POSTURE_UPDATED` | ES | Fact | csp |
| 34 | `CUSTODY_STATE_CHANGED` | ACS | Fact | asset |
| 35 | `CUSTODY_CARRY_FEE_ACCRUED` | ACS | Fact | csp |
| 36 | `CUSTODY_CONDITION_CLASSIFIED` | ACS | Fact | asset |
| 37 | `CUSTODY_CONFIRMED` | ACS | Fact | csp |
| 38 | `CUSTODY_PATTERN_UPDATED` | ACS | Fact | csp |
| 39 | `COMP_CONNECTION_CREDIT_ISSUED` | CS | Fact | csp |
| 40 | `DEPOSIT_BALANCE_UPDATED` | PS | Fact | csp |
| 41 | `COMPLAINT_RECEIVED` | SRS | Fact | connection |
| 42 | `COMPLAINT_CLASSIFIED` | SRS | Fact | connection |
| 43 | `COMPLAINT_TASK_CREATED` | SRS | Fact | connection |
| 44 | `COMPLAINT_ESCALATED` | SRS | Fact | connection |
| 45 | `COMPLAINT_RESOLVED` | SRS | Fact | connection |
| 46 | `COMPLAINT_RESOLUTION_SIGNAL` | SRS | Fact | connection |
| 47 | `CAPABILITY_RESET_TRIGGERED` | ES | Fact | csp |
| ~~48~~ | ~~`CI_RESET_STARTED`~~ | ~~CIS~~ | — | — | **DEREGISTERED** — CI OS v1.3. |
| 49 | `CI_INTERVENTION_PLAN_ASSIGNED` | CIS | Fact | csp |
| 50 | `CI_ROUTING_TAPER_ACTIVE` | CIS | Fact | csp |
| 51 | `CI_ROUTING_TAPER_LIFTED` | CIS | Fact | csp |
| 52 | `CI_SUPPORT_DISBURSEMENT_APPROVED` | CIS | Fact | csp |
| ~~53~~ | ~~`CI_INTERVENTION_EXTENDED`~~ | ~~CIS~~ | — | — | **DEREGISTERED** — CI OS v1.3. |
| 54 | `CI_RECOVERY_CONFIRMED` | CIS | Fact | csp |
| 55 | `CI_EXIT_RECOMMENDED` | CIS | Fact | csp |
| 56 | `SETTLEMENT_LOCKED` | CS | Fact | csp |
| 57 | `EVALUATION_CYCLE_CLOSED` | QS | Fact | csp |
| 58 | `COMP_INTERVENTION_SUPPORT_CREATED` | CS | Fact | csp |
| 59 | `DEVICE_ORDER_REQUESTED` | ACS | Fact | csp |
| 60 | `DEVICE_ORDER_APPROVED` | ACS | Fact | csp |
| 61 | `DEVICE_ORDER_REJECTED` | ACS | Fact | csp |
| 62 | `DEVICE_ORDER_DISPATCHED` | ACS | Fact | csp |
| 63 | `DEVICE_ORDER_TIMEOUT` | ACS | Fact | csp |
| 64 | `EXIT_ABORTED` | XS | Fact | csp |
| 65 | `REALLOCATION_TIMEOUT_REACHED` | XS | Fact | csp |
| 66 | `CSP_REENTRY_EVALUATED` | ONB | Fact | csp |
| 67 | `CSP_REENTRY_APPROVED` | ONB | Fact | csp |
| 68 | `CSP_REENTRY_DENIED` | ONB | Fact | csp |
| 69 | `ZONE_INACTIVE_DECLARED` | CCS | Fact | zone |
| 70 | `ZONE_INACTIVE_REVERSED` | CCS | Fact | zone |
| 71 | `TELEMETRY_RELIABILITY_BREACH` | QS | Fact | csp |
| 72 | `SRS_HEALTHY_WINDOW_CONFIRMED` | SRS | Fact | system |
| 73 | `COMPLAINT_VOLUME_ANOMALY_FLAG` | QS | Fact | csp |
| 74 | `CUSTOMER_RATING_SUBMITTED` | QS | Fact | connection |
| 75 | `LOW_CONVERSION_PATTERN_DETECTED` | DAS | Fact | csp |
| 76 | `SINGLE_PROVIDER_CONTINUITY_ACTIVE` | DAS | Fact | zone |
| 77 | `ZONE_SUPPLY_DEFICIT_SIGNAL` | DAS | Fact | zone |
| 78 | `P46_BREACH_BY_CONTINUITY` | DAS | Fact | zone |
| 79 | `EMERGENCY_OVERRIDE_ACTIVATED` | DAS | Fact | zone |
| 80 | `EMERGENCY_OVERRIDE_EXPIRED` | DAS | Fact | zone |
| 81 | `CAPACITY_BREACH_CRITICAL` | CCS | Fact | zone |
| 82 | `ZONE_CAPACITY_DEFICIT_CONFIRMED` | CCS | Fact | zone |
| 83 | `ZONE_SUPPLY_RECOVERY_DETECTED` | CCS | Fact | zone |
| 84 | `COVERAGE_SHRUNK` | CCS | Fact | zone |
| 85 | `COVERAGE_RESTORED` | CCS | Fact | zone |
| 86 | `ZONE_SUPPLY_DEFICIT_PERSISTING` | CCS | Fact | zone |
| 87 | `ES_HEALTHY_CYCLE_CONFIRMED` | ES | Fact | system |
| 88 | `CI_TERMINATED_BY_EXIT` | CIS | Fact | csp |
| 89 | `COMPLAINT_RECLASSIFIED_TO_PLATFORM` | SRS | Fact | connection |
| 90 | `FIRST_RESPONSE_MISSED` | SRS | Fact | connection |
| 91 | `TASK_AUTO_REASSIGNED` | SRS | Fact | connection |
| 92 | `PLATFORM_TAKEOVER_INITIATED` | SRS | Fact | connection |
| 93 | `DEVICE_WRITE_OFF_TRIGGERED` | ACS | Fact | asset |
| 94 | `DEVICE_WRITE_OFF_CONFIRMED` | ACS | Fact | asset |
| 95 | `ASSET_LIABILITY_SETTLED` | PS | Fact | csp |
| 96 | `SYSTEM_CHANGE_NOTICE` | config/SPR layer | Fact | system |
| 97 | `CHANGE_ACKNOWLEDGED` | config/SPR layer | Fact | csp |
| 98 | `CAEO_ACCESS_STATE_CHANGED` | CAES | Fact | connection |
| 99 | `CUSTOMER_ENTITLEMENT_EXTENDED` | CAES | Fact | connection |
| 100 | `CUSTOMER_RECHARGE_CONFIRMED` | CRV | Fact | connection |
| 101 | `CUSTOMER_RECHARGE_EXPIRED` | CRV | Fact | connection |
| 102 | `CUSTOMER_PAYMENT_REVERSED` | CRV | Fact | connection |
| 103 | `RESET_CLEARED` | ES | Fact | csp |
| 104 | `QUAL_STATE_RECOVERY` | QS | Fact | csp |
| 105 | `EXIT_INITIATED` | XS | Fact | csp |
| 106 | `EXIT_STAGE_CHANGED` | XS | Fact | csp |
| 107 | `EXIT_COMPLETED` | XS | Fact | csp |
| 108 | `CROSS_ZONE_DIRECTIVE` | CCS | Fact | zone |
| 109 | `ZONE_VIABILITY` | CCS | Fact | zone |
| 110 | `ZONE_CAPACITY_SATURATION` | CCS | Fact | zone |
| 111 | `STRUCTURAL_NON_COMPLIANCE` | CCS | Fact | zone |
| 112 | `ELIGIBILITY_INCONSISTENCY` | CCS | Fact | csp |
| 113 | `CAPACITY_CAP_UPDATED` | CCS | Fact | csp |
| 114 | `COMP_POSTURE_CHANGED` | CS | Fact | csp |
| 115 | `SETTLEMENT_EXECUTION_COMPLETE` | PS | Fact | csp |
| 116 | `TELEMETRY_SNAPSHOT_AVAILABLE` | telemetry-pipeline-svc | Fact | csp |
| 117 | `REMEDIATION_PLAN_SUBMITTED` | DAS | Fact | zone |
| 118 | `SETTLEMENT_CORRECTION_ISSUED` | CS | Fact | csp |
| 119 | `WITHDRAWAL_INITIATED` | PS | Fact | csp |
| 120 | `WITHDRAWAL_COMPLETED` | PS | Fact | csp |
| 121 | `WITHDRAWAL_FAILED` | PS | Fact | csp |
| 122 | `LIABILITY_AUTO_ADJUSTED` | PS | Internal | csp |
| 123 | `ZONE_SUPPLY_ACTION_REQUIRED` | CCS | Fact | zone |
| 124 | `ZONE_PIPELINE_STATUS` | NS5 (strategy-ops-svc) | Fact | zone |
**Event class distribution:** 113 Facts, 3 Internal, 4 Commands, 2 Projections = 122 total.

**ET-01a:** This table is derived from §5. Any discrepancy between this table and §5 Event Authority Registry is a registry defect — §5 governs.

---

## §4 Canonical Write Boundaries

Defines precisely what each service may write at runtime. Violations of write boundaries constitute authority drift — a structural defect.

| Service | May Write | May Not Write |
|---|---|---|
| CLS | Connection state transitions; `CL_*` outbound events; connection audit records | Allocation state; CSP quality state; compensation entitlement; any other OS domain |
| DAS | Allocation state per connection; `ALLOC_*` events; `REMEDIATION_PLAN_SUBMITTED`; zone routing decisions | Connection lifecycle state; CSP quality state; any other OS domain |
| QS | CSP SLA state; `QUAL_*` events; `EVALUATION_CYCLE_CLOSED`; `TELEMETRY_RELIABILITY_BREACH`; `COMPLAINT_VOLUME_ANOMALY_FLAG`; `CUSTOMER_RATING_SUBMITTED` | Any connection lifecycle state; allocation state |
| ES | CSP enforcement posture; enforcement trigger events; `CAPABILITY_RESET_TRIGGERED`; `RESET_CLEARED`; `ES_HEALTHY_CYCLE_CONFIRMED` | Connection lifecycle state directly; must route B2 through XS |
| CS | Compensation entitlement; payout records; `COMP_*` events; `SETTLEMENT_LOCKED`; `SETTLEMENT_CORRECTION_ISSUED` | Connection lifecycle state; payment obligations |
| PS | Payment obligations; settlement records; `DEPOSIT_BALANCE_UPDATED`; `ASSET_LIABILITY_SETTLED`; `SETTLEMENT_EXECUTION_COMPLETE`; `WITHDRAWAL_INITIATED`; `WITHDRAWAL_COMPLETED`; `WITHDRAWAL_FAILED`; `LIABILITY_AUTO_ADJUSTED` | Compensation entitlement; connection state |
| ACS | Device custody state; idle accrual records; `CUSTODY_*` events; `DEVICE_ORDER_*` events; `DEVICE_WRITE_OFF_*` events | Connection lifecycle state; compensation |
| XS | CSP exit state (S0-S6); `SYSTEM_DEACTIVATION` per connection; `EXIT_ABORTED`; `REALLOCATION_TIMEOUT_REACHED`; `EXIT_INITIATED`; `EXIT_STAGE_CHANGED`; `EXIT_COMPLETED` | Connection state directly — XS emits SYSTEM_DEACTIVATION; CLS owns the resulting state transition |
| CCS | Zone topology; CSP P46 cap; eligibility state; `ZONE_*` events; `COVERAGE_*` events; `CAPACITY_*` events; `CROSS_ZONE_DIRECTIVE`; `STRUCTURAL_NON_COMPLIANCE`; `ELIGIBILITY_INCONSISTENCY` | Allocation decisions; connection lifecycle state |
| SRS | Complaint lifecycle state; `COMPLAINT_*` events; `SRS_HEALTHY_WINDOW_CONFIRMED`; `FIRST_RESPONSE_MISSED`; `TASK_AUTO_REASSIGNED`; `PLATFORM_TAKEOVER_INITIATED` | Connection lifecycle state; CSP quality state; compensation entitlement; routing decisions; any other OS domain |
| CIS | Capability intervention lifecycle state; `CI_*` events | Connection lifecycle state; CSP quality measurement; enforcement posture; routing allocation; compensation calculation; exit execution |
| CAES | Resolved customer access state; `CAEO_ACCESS_STATE_CHANGED`; `CUSTOMER_ENTITLEMENT_EXTENDED` | Connection lifecycle state; compensation; routing |
| ONB | CSP re-entry evaluation; `CSP_REENTRY_*` events | Connection lifecycle state; exit state; enforcement posture |
| RECHARGE_VALIDATOR | `RECHARGE_EXPIRED`; `RECHARGE_CONFIRMED` events | Any state — RECHARGE_VALIDATOR emits events only; it does not own state |
| CUSTOMER_RECHARGE_VALIDATOR | `CUSTOMER_RECHARGE_CONFIRMED`; `CUSTOMER_RECHARGE_EXPIRED`; `CUSTOMER_PAYMENT_REVERSED` events | Any state — canonicalization only; it does not own state |

**CWB-01:** Write boundary violations are defects, not configuration choices. If a service writes outside its boundary during build, it must be caught in integration testing before production.

**CWB-02:** The enforcement chain for connection deactivation is invariant: ES -> XS -> `SYSTEM_DEACTIVATION` -> CLS. No shortcut path (ES -> CLS directly, or ops -> CLS directly) is valid.

**CWB-03:** Stock authority for reassignment belongs to CLS. When a connection moves between CSPs, CLS emits `CL_CSP_CHANGED`. DAS must not emit `ALLOC_STOCK_CHANGE` for the same event.

---

## §5 Event Authority Registry

Single binding reference for event emitter authority and event class. This table is the canonical answer to "who owns this event and how must it be handled."

**EA-01:** No service other than the authoritative emitter listed below may produce an event in this registry. A service that emits an event it does not own is committing a write boundary violation, regardless of whether the payload is valid.

| Event | Authoritative Emitter | Class | Replay Behavior |
|---|---|---|---|
| `CL_CONNECTION_REQUESTED` | CLS | Fact | Reconstruct connection object in REQUESTED state |
| `CL_STATE_CHANGED` | CLS | Internal | Audit-trail only — no external consumers, no state reconstruction |
| `CL_CONNECTION_ACTIVATED` | CLS | Fact | Reconstruct state |
| `CL_CONNECTION_PAUSED` | CLS | Fact | Reconstruct state |
| `CL_DEACTIVATION_INITIATED` | CLS | Fact | Reconstruct state |
| `CL_CONNECTION_DEACTIVATED` | CLS | Fact | Reconstruct state |
| `CL_CSP_CHANGED` | CLS | Fact | Reconstruct state |
| `ALLOCATION_ACCEPTED` | DAS | Fact | Reconstruct state |
| `REASSIGNMENT_COMPLETE` | DAS | Fact | Reconstruct state |
| `ALLOC_STATE_ROUTING_FAILURE` | DAS | Fact | Reconstruct state |
| `ALLOC_STATE_ZONE_SUPPLY` | DAS | Fact | Reconstruct state |
| `DECLINE_PATTERN_{CSP_ID}` | DAS | Fact | Reconstruct state |
| `QUAL_STATE_NON_COMPLIANT` | QS | Fact | Reconstruct state |
| `QUAL_STATE_AT_RISK` | QS | Fact | Reconstruct state |
| `QUAL_STATE_COMPLIANT` | QS | Fact | Reconstruct COMPLIANT state — transition from AT_RISK or NON_COMPLIANT |
| `SYSTEM_DEACTIVATION` | XS (Exit OS) | Command | Discard on replay if Fact events exist — see EC-02a |
| `EXIT_TRIGGER_USER_STATE_CHANGE` | XS (Exit OS) | Command | Discard on replay |
| `EXIT_TRIGGER_UPSIDE_PAUSE` | XS (Exit OS) | Command | Discard on replay |
| `EXIT_TRIGGER_SETTLEMENT` | XS (Exit OS) | Command | Discard on replay — wait for Fact |
| `COVERAGE_STATE_ALTERNATE_AVAILABLE` | CCS | Fact | Reconstruct state |
| `ZONE_REDUNDANCY_PRESSURE_{ZONE_ID}` | CCS | Projection | Reconstruct advisory state |
| `ZONE_REDUNDANCY_CRITICAL_{ZONE_ID}` | CCS | Fact | Replay reconstructs the redundancy-critical state that triggers remediation obligations |
| `CSP_ZONE_ELIGIBILITY_{CSP_ID}_{ZONE_ID}` | CCS | Fact | Reconstruct state |
| `ZONE_DEFINITION_{ZONE_ID}` | CCS | Fact | Reconstruct state |
| `ZONE_CLASSIFICATION_{ZONE_ID}` | CCS | Fact | Reconstruct state |
| `ZONE_SUPPLY_PRESSURE_{ZONE_ID}` | CCS | Projection | Advisory only |
| `RECHARGE_EXPIRED` | RECHARGE_VALIDATOR | Fact | Reconstruct state |
| `RECHARGE_CONFIRMED` | RECHARGE_VALIDATOR | Fact | Reconstruct state |
| `PAUSE_DURATION_EXCEEDED` | CLS (internal timeout engine) | Internal | Self-consumed timer event — no external routing |
| `REQUEST_EXPIRED` | CLS (internal timeout engine) | Fact | Reconstruct state |
| `COMP_ENTITLEMENT_UPDATED` | CS (Compensation Service) | Fact | Reconstruct compensation entitlement state per csp_id per earning period |
| `COMP_SETTLEMENT_STATUS_UPDATED` | CS (Compensation Service) | Fact | Reconstruct settlement state per csp_id per earning_period_id |
| `ENFORCEMENT_POSTURE_UPDATED` | ES (Enforcement Service) | Fact | Reconstruct enforcement posture state per csp_id — precedence-resolved before emission |
| `CUSTODY_STATE_CHANGED` | ACS (Asset Custody Service) | Fact | Reconstruct NetBox custody state per netbox_id — forward-only per INV-ACO-02 |
| `CUSTODY_CARRY_FEE_ACCRUED` | ACS (Asset Custody Service) | Fact | Reconstruct accrual history per csp_id per settlement cycle |
| `CUSTODY_CONDITION_CLASSIFIED` | ACS (Asset Custody Service) | Fact | Reconstruct condition classification per netbox_id |
| `CUSTODY_CONFIRMED` | ACS (Asset Custody Service) | Fact | Reconstruct final custody resolution per csp_id — fires only when all devices terminal (INV-ACO-11) |
| `CUSTODY_PATTERN_UPDATED` | ACS (Asset Custody Service) | Fact | Reconstruct custody pattern state per csp_id — pattern_state = BREACH or CLEAR |
| `COMP_CONNECTION_CREDIT_ISSUED` | CS (Compensation Service) | Fact | Reconstruct CS earnings credit ledger per csp_id per earning_period_id — ordered by credit_sequence |
| `DEPOSIT_BALANCE_UPDATED` | PS (Payment Service) | Fact | Reconstruct deposit pool ledger per csp_id — ordered by entry_sequence |
| `COMPLAINT_RECEIVED` | SRS | Fact | Reconstruct INTAKE state. complaint_id + received_at establishes complaint resolution clock origin. |
| `COMPLAINT_CLASSIFIED` | SRS | Fact | Reconstruct CLASSIFIED state. primary_class + secondary_subtype from this event. |
| `COMPLAINT_TASK_CREATED` | SRS | Fact | Reconstruct ASSIGNED state. Note: state = ASSIGNED; event name preserved for ESR continuity. |
| `COMPLAINT_ESCALATED` | SRS | Fact | Reconstruct ESCALATED state. complaint_resolution_elapsed_minutes reconstructed from COMPLAINT_RECEIVED.received_at — do not use stored field as clock origin. |
| `COMPLAINT_RESOLVED` | SRS | Fact | Reconstruct RESOLVED state. verification_method and customer_verification_outcome from this event. |
| `COMPLAINT_RESOLUTION_SIGNAL` | SRS | Fact | Terminal signal. Reconstruct CLOSED or UNRESOLVABLE state. complaint_resolution_minutes must be recomputed from COMPLAINT_RECEIVED.received_at — not from stored field. |
| `CAPABILITY_RESET_TRIGGERED` | ES (Enforcement Service) | Fact | Reconstruct enforcement trigger state. trigger_source_state and trigger_reason preserved for audit. |
| ~~`CI_RESET_STARTED`~~ | ~~CIS~~ | — | **DEREGISTERED** — CI OS v1.3. CAPABILITY_RESET state eliminated. |
| `CI_INTERVENTION_PLAN_ASSIGNED` | CIS | Fact | Reconstruct INTERVENTION_ACTIVE state. intervention_types and financial_support_amount from this event. |
| `CI_ROUTING_TAPER_ACTIVE` | CIS | Fact | Reconstruct routing taper activation. D&A OS applies taper_cap_percentage to new assignment flow. |
| `CI_ROUTING_TAPER_LIFTED` | CIS | Fact | Reconstruct routing restoration. D&A OS restores normal assignment rate. |
| `CI_SUPPORT_DISBURSEMENT_APPROVED` | CIS | Fact | Reconstruct financial support approval. Compensation OS creates INTERVENTION_SUPPORT disbursement record. |
| ~~`CI_INTERVENTION_EXTENDED`~~ | ~~CIS~~ | — | **DEREGISTERED** — CI OS v1.3. PROLONGED_INTERVENTION state eliminated. |
| `CI_RECOVERY_CONFIRMED` | CIS | Fact | Reconstruct RECOVERY_CONFIRMED state. Enforcement OS consumes and emits RESET_CLEARED. CIS does not emit RESET_CLEARED. |
| `CI_EXIT_RECOMMENDED` | CIS | Fact | Reconstruct CI_EXIT_RECOMMENDED state. Exit OS consumes and initiates exit lifecycle. |
| `SETTLEMENT_LOCKED` | CS (Compensation Service) | Fact | Finality boundary between open and immutable economics. Scaffold v2.1 Appendix A §A.3. |
| `EVALUATION_CYCLE_CLOSED` | QS (Quality Service) | Fact | Cycle-complete quality evaluation checkpoint — economically authoritative. Scaffold v2.1 Appendix A §A.1. |
| `COMP_INTERVENTION_SUPPORT_CREATED` | CS (Compensation Service) | Fact | Reconstruct INTERVENTION_SUPPORT disbursement record created in response to CI_SUPPORT_DISBURSEMENT_APPROVED from CIS. |
| `SETTLEMENT_CORRECTION_ISSUED` | CS (Compensation Service) | Fact | Reconstruct settlement correction ledger per csp_id. Issued when post-lock correction required. |
| `DEVICE_ORDER_REQUESTED` | ACS (Asset Custody Service) | Fact | CSP submits device request. ACS v1.5 §F. |
| `DEVICE_ORDER_APPROVED` | ACS (Asset Custody Service) | Fact | Capacity OS cap check passed. ACS v1.5 §F. |
| `DEVICE_ORDER_REJECTED` | ACS (Asset Custody Service) | Fact | Cap exceeded or eligibility failed. ACS v1.5 §F. |
| `DEVICE_ORDER_DISPATCHED` | ACS (Asset Custody Service) | Fact | Device dispatched to CSP. ACS v1.5 §F. |
| `DEVICE_ORDER_TIMEOUT` | ACS (Asset Custody Service) | Fact | Dispatch confirmation window (P110) expired. ACS v1.5 §F. |
| `EXIT_ABORTED` | XS (Exit Service) | Fact | Exit lifecycle aborted. BDN-EX-01. |
| `REALLOCATION_TIMEOUT_REACHED` | XS (Exit Service) | Fact | Reallocation timeout reached. BDN-EX-03. |
| `CSP_REENTRY_EVALUATED` | ONB (Onboarding Service) | Fact | Re-entry evaluation completed. BDN-EX-02. |
| `CSP_REENTRY_APPROVED` | ONB (Onboarding Service) | Fact | Re-entry approved. BDN-EX-02. |
| `CSP_REENTRY_DENIED` | ONB (Onboarding Service) | Fact | Re-entry denied. BDN-EX-02. |
| `ZONE_INACTIVE_DECLARED` | CCS | Fact | Zone declared inactive. BDN-EX-04. |
| `ZONE_INACTIVE_REVERSED` | CCS | Fact | Zone inactive status reversed. BDN-EX-04. |
| `TELEMETRY_RELIABILITY_BREACH` | QS (Quality Service) | Fact | Telemetry reliability breach detected. BDN-QU-01. |
| `SRS_HEALTHY_WINDOW_CONFIRMED` | SRS | Fact | SRS healthy window confirmed. BDN-QU-03. |
| `COMPLAINT_VOLUME_ANOMALY_FLAG` | QS (Quality Service) | Fact | Complaint volume anomaly flagged. BDN-QU-03. |
| `CUSTOMER_RATING_SUBMITTED` | QS (Quality Service) | Fact | Customer rating submitted. BDN-QU-04. |
| `LOW_CONVERSION_PATTERN_DETECTED` | DAS | Fact | Low conversion pattern detected for CSP. BDN-DA-01. |
| `SINGLE_PROVIDER_CONTINUITY_ACTIVE` | DAS | Fact | Single provider continuity mode active in zone. BDN-DA-02. |
| `ZONE_SUPPLY_DEFICIT_SIGNAL` | DAS | Fact | Zone supply deficit signaled. BDN-DA-02. |
| `P46_BREACH_BY_CONTINUITY` | DAS | Fact | P46 cap breached due to continuity override. BDN-CA-02. |
| `EMERGENCY_OVERRIDE_ACTIVATED` | DAS | Fact | Emergency override activated in zone. BDN-DA-04. |
| `EMERGENCY_OVERRIDE_EXPIRED` | DAS | Fact | Emergency override expired. BDN-DA-04. |
| `REMEDIATION_PLAN_SUBMITTED` | DAS | Fact | Reconstruct remediation plan submission state per zone. |
| `CAPACITY_BREACH_CRITICAL` | CCS | Fact | Critical capacity breach in zone. BDN-CA-02. |
| `ZONE_CAPACITY_DEFICIT_CONFIRMED` | CCS | Fact | Zone capacity deficit confirmed. BDN-DA-02. |
| `ZONE_SUPPLY_RECOVERY_DETECTED` | CCS | Fact | Zone supply recovery detected. BDN-DA-02. |
| `COVERAGE_SHRUNK` | CCS | Fact | Coverage area shrunk. BDN-CA-04. |
| `COVERAGE_RESTORED` | CCS | Fact | Coverage area restored. BDN-CA-04. |
| `ZONE_SUPPLY_DEFICIT_PERSISTING` | CCS | Fact | Zone supply deficit persisting. DEC-CAP-05. |
| `ES_HEALTHY_CYCLE_CONFIRMED` | ES (Enforcement Service) | Fact | Healthy enforcement cycle confirmed. BDN-ENF-02. |
| `CI_TERMINATED_BY_EXIT` | CIS | Fact | CI intervention terminated by exit. BDN-CI-03. |
| `COMPLAINT_RECLASSIFIED_TO_PLATFORM` | SRS | Fact | Complaint reclassified to platform responsibility. BDN-SR-03. |
| `FIRST_RESPONSE_MISSED` | SRS | Fact | First response SLA missed. BDN-SR-05. |
| `TASK_AUTO_REASSIGNED` | SRS | Fact | Task auto-reassigned. BDN-SR-05. |
| `PLATFORM_TAKEOVER_INITIATED` | SRS | Fact | Platform takeover initiated. BDN-SR-05. |
| `DEVICE_WRITE_OFF_TRIGGERED` | ACS (Asset Custody Service) | Fact | Device write-off triggered. BDN-ACS-01. |
| `DEVICE_WRITE_OFF_CONFIRMED` | ACS (Asset Custody Service) | Fact | Device write-off confirmed. BDN-ACS-01. |
| `ASSET_LIABILITY_SETTLED` | PS (Payment Service) | Fact | Asset liability settled. BDN-ACS-01. |
| `WITHDRAWAL_INITIATED` | PS (Payment Service) | Fact | Reconstruct withdrawal lifecycle — initiated state per csp_id. |
| `WITHDRAWAL_COMPLETED` | PS (Payment Service) | Fact | Reconstruct withdrawal lifecycle — completed state per csp_id. |
| `WITHDRAWAL_FAILED` | PS (Payment Service) | Fact | Reconstruct withdrawal lifecycle — failed state per csp_id. |
| `LIABILITY_AUTO_ADJUSTED` | PS (Payment Service) | Internal | Reconstruct liability auto-adjustment per csp_id. Audit-only — no downstream consumers. |
| `SYSTEM_CHANGE_NOTICE` | config/SPR layer | Fact | System change notice emitted. BDN-VIS-01. |
| `CHANGE_ACKNOWLEDGED` | config/SPR layer | Fact | Change acknowledged by CSP. BDN-VIS-01. |
| `CAEO_ACCESS_STATE_CHANGED` | CAES | Fact | Customer access state changed. CAEO v1.0. |
| `CUSTOMER_ENTITLEMENT_EXTENDED` | CAES | Fact | Customer entitlement extended. CAEO v1.0. |
| `CUSTOMER_RECHARGE_CONFIRMED` | CRV (CUSTOMER_RECHARGE_VALIDATOR) | Fact | Customer recharge confirmed. CRV-SPEC-01. |
| `CUSTOMER_RECHARGE_EXPIRED` | CRV (CUSTOMER_RECHARGE_VALIDATOR) | Fact | Customer recharge expired. CRV-SPEC-01. |
| `CUSTOMER_PAYMENT_REVERSED` | CRV (CUSTOMER_RECHARGE_VALIDATOR) | Fact | Customer payment reversed. CRV-SPEC-01. |
| `RESET_CLEARED` | ES (Enforcement Service) | Fact | Capability reset cleared. Pristine: ISS-ENF-03. |
| `QUAL_STATE_RECOVERY` | QS (Quality Service) | Fact | Quality state recovery. Pristine: ISS-QS-02. |
| `EXIT_INITIATED` | XS (Exit Service) | Fact | Exit lifecycle initiated. |
| `EXIT_STAGE_CHANGED` | XS (Exit Service) | Fact | Exit stage changed. |
| `EXIT_COMPLETED` | XS (Exit Service) | Fact | Exit lifecycle completed. |
| `CROSS_ZONE_DIRECTIVE` | CCS | Fact | Cross-zone directive issued. |
| `ZONE_VIABILITY` | CCS | Fact | Zone viability assessment. |
| `ZONE_CAPACITY_SATURATION` | CCS | Fact | Zone capacity saturation. |
| `STRUCTURAL_NON_COMPLIANCE` | CCS | Fact | Structural non-compliance detected. |
| `ELIGIBILITY_INCONSISTENCY` | CCS | Fact | Eligibility inconsistency detected. |
| `CAPACITY_CAP_UPDATED` | CCS | Fact | Capacity cap updated. |
| `COMP_POSTURE_CHANGED` | CS (Compensation Service) | Fact | Reconstruct compensation posture state per csp_id. Posture change triggers PS downstream processing. |
| `SETTLEMENT_EXECUTION_COMPLETE` | PS (Payment Service) | Fact | Reconstruct settlement execution state per csp_id. XS and CS are required consumers. |
| `TELEMETRY_SNAPSHOT_AVAILABLE` | telemetry-pipeline-svc (NS3) | Fact | Telemetry snapshot available for QS evaluation. QS is required consumer. |
| `ZONE_SUPPLY_ACTION_REQUIRED` | CCS | Fact | Supply action signal emitted to NS5. CCS-originated advisory/binding signal for strategy & operations. |
| `ZONE_PIPELINE_STATUS` | NS5 (strategy-ops-svc) | Fact | Pipeline status reported by NS5. Strategy & operations feedback to CCS. |

**EA-02:** This registry is updated only by Runtime Architecture amendment. Adding a new event type to the system requires adding it here with authoritative emitter and class assigned before engineering builds it.

### §5.1 Event Authority Governance Rules

**RA-AUTH-01 (Authority Rule):** RA is the authority for event existence, class, and emitter. No event may exist in ESR, Routing Registry, or Scaffold unless it is registered in RA Event Authority Registry.

**RA-AUTH-02 (Enforcement Rule — Build Gate):** No event may be added to ESR, RR, or Scaffold unless it already exists in RA Event Authority Registry. Any mismatch blocks codegen.

**RA-AUTH-03 (Sequencing Rule):** New event creation flow: RA amendment → ESR schema → RR routing → Scaffold binding. Never the reverse.

**RA-AUTH-04 (Scope Clarification):** RA holds event name, class, emitter, and key consumers (minimal). ESR holds payload and schema detail. RR holds routing configuration. Scaffold holds service-level binding.

---

## §6 Idempotency Contract

Extends §8A idempotency requirement. Defines enforcement responsibility and scope per service.

### §6.1 Idempotency Key

**IC-01:** The idempotency key for all CLS-consumed events is the combination of `event_id` + `connection_id`. A duplicate is any event where both values match a previously processed event.

**IC-02:** For OS-to-OS events (non-CLS), the idempotency key is `event_id` alone. `event_id` must be globally unique per emitting service.

**IC-03:** Duplicate detection is the consuming service's responsibility. The Event Bus may also deduplicate (transport-level), but services must not rely solely on transport-level deduplication.

### §6.2 Duplicate Handling Rules

**IC-04:** On duplicate detection: log the duplicate with original `event_id` and `timestamp`; discard without processing; do not change state; do not emit downstream events.

**IC-05:** A retry of a failed event (same `event_id`, resent because delivery was uncertain) is treated as a duplicate if the first delivery succeeded and state was changed. The deduplication check must happen before state mutation, not after.

**IC-06:** RECHARGE_VALIDATOR must enforce idempotency independently: duplicate `RECHARGE_EXPIRED` for an already-PAUSED connection is discarded. Duplicate `RECHARGE_CONFIRMED` for an already-ACTIVE connection is discarded.

---

## §7 Event Ordering and Precedence

Extends §8A ordering requirement. Defines what the ordering guarantee means at the service level.

### §7.1 Ordering Rules

**ORD-01:** For a given `connection_id`, events must be processed in ascending `timestamp` order. No service may process a later-timestamped event for a connection before an earlier one.

**ORD-01a:** `connection_id` is the mandatory partition key for all connection-scoped events on the Event Bus. Events for the same `connection_id` must land in the same partition to guarantee per-connection ordering. For non-connection-scoped events (e.g., zone-level capacity signals), the partition key is the relevant entity ID (`zone_id`, `csp_id`). Engineering must configure the Event Bus partition strategy accordingly — this is not optional.

**ORD-01b:** Event Bus partition ordering is the authoritative ordering mechanism. Timestamp ordering applies as a secondary tiebreaker only when two events originate from the same service within the same partition. In distributed systems, clock skew across services means `event_timestamp` alone cannot guarantee ordering correctness. When partition order and timestamp order conflict, partition order wins. When two same-partition, same-timestamp events are from different services, the precedence table in §7.2 applies.

**ORD-02:** The Event Bus must guarantee per-`connection_id` ordering. If the bus cannot guarantee this natively, the consuming service must implement a per-connection sequencing buffer before processing.

**ORD-02a:** Partition key assignment for all event types:

| Event Scope | Partition Key | Examples |
|---|---|---|
| Connection-scoped | `connection_id` | All `CL_*` events, `ALLOCATION_ACCEPTED`, `SYSTEM_DEACTIVATION` |
| CSP-scoped | `csp_id` | `QUAL_STATE_NON_COMPLIANT`, `EXIT_TRIGGER_SETTLEMENT`, `ENFORCEMENT_POSTURE_UPDATED` |
| Zone-scoped | `zone_id` | `ZONE_REDUNDANCY_PRESSURE`, `ZONE_REDUNDANCY_CRITICAL`, `CSP_ZONE_ELIGIBILITY_*` |
| Asset-scoped | `netbox_id` | `CUSTODY_STATE_CHANGED`, `CUSTODY_CONDITION_CLASSIFIED` |
| System-scoped (no entity) | `event_id` | System-level alerts, structural non-compliance signals |

This guarantees ordering consistency beyond the connection lifecycle across the full OS event universe.

**ORD-03:** Cross-connection events (e.g., zone-level capacity signals) do not require strict global ordering — they require consistent eventual delivery.

### §7.2 Precedence Rules (Same-Timestamp Conflicts)

When two events arrive for the same `connection_id` with identical timestamps, the following precedence applies (binding, per CL OS §7.5):

| Priority | Event Type | Rationale |
|---|---|---|
| 1 (highest) | `SYSTEM_DEACTIVATION` | Terminal authority — Exit OS kill signal overrides all concurrent events |
| 2 | `USER_DEACTIVATION_REQUEST` | User-initiated deactivation overrides lifecycle progress |
| 3 | `RECHARGE_EXPIRED` / `RECHARGE_CONFIRMED` | Recharge events override status-quo continuation |
| 4 | `ALLOCATION_ACCEPTED` / `REASSIGNMENT_COMPLETE` | Allocation changes take precedence over timers |
| 5 (lowest) | Timeout events (`PAUSE_DURATION_EXCEEDED`, `REQUEST_EXPIRED`) | Timers are lowest priority — any concurrent event supersedes |

**ORD-04:** Precedence is resolved by the consuming service (CLS for connection events), not by the Event Bus. The bus delivers all events; CLS applies precedence rules.

**ORD-05:** If CLS receives `SYSTEM_DEACTIVATION` and `RECHARGE_CONFIRMED` with the same timestamp for the same `connection_id`, `SYSTEM_DEACTIVATION` wins. `RECHARGE_CONFIRMED` is logged as superseded, not discarded.

---

## §8 Storage Model

### §8.1 Three Storage Layers

**Definitions (before the table):**

- **Event Log** — the full immutable stream of all events that have passed through the Event Bus, with complete payloads. This is the system's ground truth for replay and reconstruction.
- **Audit Log** — a filtered, persistent view of the Event Log containing only state transition events (processing_status = PROCESSED). The Audit Log is not a separate system — it is a query or projection over the Event Log. It exists as a named concept because governance and compliance requirements reference it explicitly. Treating it as a separate physical store is an implementation choice, not an architectural requirement.

These two terms are used precisely throughout this document. Any reference to "Audit Log" means the filtered transition subset. Any reference to "Event Log" means the full stream.

| Layer | What It Holds | Authority | Mutability |
|---|---|---|---|
| **Event Log** | All events emitted through the bus, with full payload | Source of truth for replay | Append-only, immutable |
| **State Store** | Current state per entity, per owning service | Derived from Event Log processing | Mutable (updated on each transition) |
| **Read Models** | Denormalized projections for dashboards, operational views, load ratio computation | Derived from outbound events | Eventually consistent, replaceable |

**SM-01:** The Event Log is the authoritative source of truth. If State Store and Event Log disagree, Event Log wins. State Store is reconstructible from Event Log replay.

**SM-02:** Each service owns exactly one State Store. No shared state stores between services.

**SM-03:** Read Models are not authoritative. No OS may make a governance decision based on a Read Model — it must consume authoritative events or emit a query event for a service response.

**SM-04:** Read Models may lag State Stores by the propagation delay of the Event Bus. This is acceptable for visibility; it is not acceptable for state-gated decisions.

### §8.2 What Must Be Stored

**Minimum Event Log record per event:**

| Field | Required | Notes |
|---|---|---|
| `event_id` | Yes | Primary key |
| `event_type` | Yes | Canonical name |
| `source_service` | Yes | Emitting service |
| `connection_id` | Yes when entity_scope = connection; null otherwise | Matches envelope entity_scope definition |
| `payload` | Yes | Full event payload at ingestion time |
| `ingestion_timestamp` | Yes | When the bus received the event (not event timestamp) |
| `event_timestamp` | Yes | When the producing service emitted the event |
| `processing_status` | Yes | RECEIVED / PROCESSED / DUPLICATE / SUPERSEDED / FAILED |
| `consumer_service` | Yes | Which service processed it |

**consumer_service note:** `consumer_service` records the runtime service that processed the event, not the OS name. Service names correspond to the Service Registry in §1.1. Writing an OS name here is incorrect — use the service abbreviation (e.g. DAS, CLS).

**SM-05:** Event Log records are never deleted, modified, or truncated. Retention policy is implementation-defined, but the Audit trail (subset of Event Log — all events with `processing_status = PROCESSED`) must be retained indefinitely.

---

## §9 Read Model Rules

**RM-01:** Read Models are built from outbound events of owning services. CLS publishes `CL_*` events; Read Models consume them to build connection state projections.

**RM-02:** Load ratio computation (Active connections / P46) used by DAS for routing decisions must derive `active_count` from `CL_CONNECTION_ACTIVATED` and `CL_CONNECTION_PAUSED` / `CL_DEACTIVATION_INITIATED` events, not from a direct query to CLS's state store.

**RM-02a:** DAS must derive active connection counts exclusively from `CL_*` events. DAS may maintain a derived counter in its `AllocationStateStore` for routing efficiency, but this counter is non-authoritative. If lost or inconsistent, DAS must rebuild it via Event Log replay of the relevant `CL_*` events. DAS must not maintain an independent count that diverges from CLS truth. A DAS counter that cannot be reconstructed from CLS events is a shadow count and constitutes a write boundary violation.

**RM-03:** Read model projections, governed by per-service projection packages (Scaffold v2.7 SB-05) and Snowflake (Fivetran CDC), consume all `CL_*`, `QUAL_*`, zone, and cap events to maintain operational views. Projection layers are read-only consumers — they do not emit state-changing events into the OS universe. `SYSTEM_CHANGE_NOTICE` and `CHANGE_ACKNOWLEDGED` are emitted by the config/SPR layer and are notification-class events, not governance events.

**RM-04:** Engineering may add new Read Models without a Runtime Architecture amendment. New Read Models must consume from the Event Bus only — they must not query State Stores directly.

**RM-05:** No governance decision may rely on a Read Model. Any decision that changes system state — allocation, deactivation, enforcement, cap adjustment — must be based on authoritative events from the owning service's State Store or Event Log, not a Read Model projection. Read Models may lag by the propagation delay of the Event Bus. That lag is acceptable for operational visibility; it is not acceptable for state-gated decisions. If a service needs current state for a gate check, it must derive that state from its own Event Log, not from a Read Model.

**RM-06 — Read-layer assertion boundary:** Read models may expose only: (1) state or facts explicitly asserted by the owning service through canonical events, or (2) clearly labeled non-authoritative freshness, availability, or projection-status markers. Read models may not infer authoritative business state from absence of events, timing gaps, or local computation. This rule is system-wide and applies to all read models, present and future. Example: a read model must not infer that a CSP is COMPLIANT because no QUAL_STATE_AT_RISK or QUAL_STATE_NON_COMPLIANT event has arrived — it must wait for an explicit QUAL_STATE_COMPLIANT Fact from QS.

**RM-07 — RMS parameters governance (v2.8):** Parameters P81-P88, P112, and P164 (formerly governed by RMS/Visibility OS) are now governed by Distributed Read Layer Rules (Scaffold v2.7 §4). These parameters apply to per-service projection packages and Snowflake CDC pipelines.

---

## §10 Replay and Audit

### §10.1 Replay Rules

**RA-01:** Any service may replay its own segment of the Event Log to reconstruct its State Store. This is the recovery mechanism for state corruption or data loss.

**RA-02:** During replay, a service must NOT emit downstream events. Replay is a read-only reconstruction operation on the bus. Emitting events during replay would cause double-processing downstream.

**RA-02a:** During replay, a service must NOT trigger external side-effects. External side-effects include: payment disbursements, SMS or push notifications, CSP App state changes, webhook calls to third-party systems, and any write operation outside the service's own state store. If a service cannot distinguish replay mode from live mode, it must implement a replay flag that suppresses all external calls. Failure to isolate replay from side-effects will cause double-payments, duplicate messages to CSPs, and partner-facing errors that cannot be easily reversed.

**RA-03:** Replay preserves original `event_id` and `event_timestamp`. The service must not generate new event IDs or timestamps during replay.

**RA-04:** Replay proceeds from the last confirmed checkpoint. A checkpoint is a point in the Event Log where the service's state is known to be consistent with all prior events.

**RA-05:** If two services need to re-sync after partial failure (e.g., CLS replayed but DAS did not), the canonical reconciliation source is the Event Log, not a peer service.

### §10.2 Audit Requirements

**RA-06:** Every connection state transition must produce an Audit Log record before the transition is considered complete. Audit log write is part of the atomic transaction for state transitions — not a post-processing step.

**RA-07:** Audit records must include: `connection_id`, `from_state`, `to_state`, `trigger_event_id`, `trigger_event_type`, `source_service`, `timestamp`, `csp_id` (at time of transition).

**RA-08:** The Audit Log is append-only. No service may modify or delete an Audit record. If a transition was applied incorrectly, the correction is a new transition with a new Audit record referencing the correcting event.

**RA-09:** The `trigger_reference_id` field in `SYSTEM_DEACTIVATION` events traces the connection deactivation back to the originating Exit OS state machine record. Engineering must preserve this traceability chain in the Audit Log.

---

## §11 Failure Recovery

### §11.1 Failure Isolation Principle

**FR-01:** Service failure is isolated. If DAS goes down, CLS continues to process inbound events for transitions that don't require DAS input (e.g., `RECHARGE_EXPIRED` -> PAUSED). No cascading shutdown.

**FR-02:** If the Event Bus experiences partial failure (per §8A degraded-mode recovery), services queue events locally. On recovery, queued events are submitted with original `event_id` and `event_timestamp`. Events are never re-timestamped.

**FR-03:** A service that cannot process an event due to upstream unavailability enters degraded mode per its OS §12 rules. It does not estimate, invent, or infer the missing state.

### §11.2 Specific Recovery Contracts

| Failure Scenario | Recovery Rule |
|---|---|
| CLS state store corruption | Replay CLS Event Log from last checkpoint. DAS load ratio computation re-syncs from `CL_CONNECTION_ACTIVATED` / `CL_CONNECTION_PAUSED` event replay. |
| DAS unavailable during exit | XS continues S0-S4 state progression. `SYSTEM_DEACTIVATION` emission is not blocked by DAS unavailability. CLS processes deactivations. DAS reconciles on recovery from its event log. |
| RECHARGE_VALIDATOR unavailable | CLS holds connections in their current state. No state transitions for recharge-dependent transitions. Connections do not auto-advance or auto-pause. P76 timer (max pause duration) continues running. |
| Exit OS unavailable | CLS continues processing all other inbound events. `SYSTEM_DEACTIVATION` events queue in the bus. On XS recovery, queued deactivations process in original timestamp order. |
| Partial delivery (event emitted but consumer not confirmed) | Emitting service retries with same `event_id`. Consumer deduplicates. State Store is not mutated twice. |
| Audit Log write failure | State transition must not be committed until Audit Log write succeeds. If Audit Log is permanently unavailable, the service must halt state transitions and raise a system alert. |

**FR-04:** Engineering must implement circuit breakers per service boundary. A degraded upstream should not cascade to service shutdown — it should trigger degraded mode per OS §12 rules.

---

## §12 Integration Risk Register Cross-Reference

Open IRs from Integration Risk Register v1.2 that this document governs:

| IR | Description | Runtime Architecture Section |
|---|---|---|
| IR-01 | RECHARGE_VALIDATOR must check CL OS state before validating recharge | §2.2 WA-02 + §3.2 ET-04 |
| IR-06 | Canonical identifiers (connection_id, event_id) must be consistent across services | §3.4 ET-03 + §5.1 IC-01 |
| IR-07 | Pause logic — T4/T5 single trigger pair | §3.2 + §6.2 ORD-05 |
| IR-08 | Exit race conditions — SYSTEM_DEACTIVATION vs concurrent events | §6.2 precedence table + FR-04 |
| IR-09 | Activation verification — no ACTIVE transition on trust alone | §3.2 INSTALLATION_COMPLETE |
| IR-11 | RECHARGE_VALIDATOR must be built as a named system surface | §3.4 ET-04 + §1.1 service registry |

---

## §13 What Engineering Owns (Explicitly Out of Scope)

To prevent scope creep in the wrong direction, the following are explicitly engineering-owned and require no Runtime Architecture amendment:

- Technology selection for Event Bus (Kafka, Kinesis, RabbitMQ, SQS, or other)
- Database technology for State Stores (Postgres, DynamoDB, MongoDB, or other)
- Service deployment topology (monolith-first, microservices, containers, serverless)
- API protocol choices (REST, gRPC, GraphQL)
- Observability and monitoring tooling
- CI/CD pipeline design
- Internal service retry logic (as long as §6 idempotency contract is honored)
- Read Model storage technology
- Checkpoint implementation strategy for replay

Engineering may change any of the above without a Runtime Architecture amendment, as long as the behavioral contracts in §1-§11 are preserved.

---

## §14 Version History

| Version | Date | Change | Author |
|---|---|---|---|
| v1.0 | 2026-03-07 | Initial draft. Extends Architecture Reference v1.1.5 §8A. Covers: service ownership, state ownership, event taxonomy (full locked OS universe), canonical write boundaries, idempotency contract, event ordering and precedence, storage model (3-layer), read model rules, replay and audit, failure recovery. Technology choices explicitly engineering-owned. | Satyam + Claude |
| v1.1 | 2026-03-07 | Five improvements from consultant review. (A) §3.4: Event class taxonomy added — Fact / Command / Projection with replay behavior rules. (B) §1.2: Canonical state store table added per service. (C) §9 RA-02a: Replay must not trigger external side-effects — explicit rule with examples. (D) §6.1 ORD-01a: connection_id declared as mandatory partition key for connection-scoped events. (E) §8 RM-05: Read model lag guard hardened — no governance decision may rely on a Read Model. | Satyam + Claude |
| v1.2 | 2026-03-07 | Ten fixes from second consultant review. (1) EC-02a: SYSTEM_DEACTIVATION replay rule. (2) RM-02a: DAS active count derivation rule — no shadow counts. (3) ORD-01b: Partition ordering authoritative; timestamp secondary tiebreaker. (4) §8.1: Event Log vs Audit Log distinction. (5) RECHARGE_VALIDATOR constraint. (6) §5 Event Authority Registry added. (7) EC-05: Command completion rule. (8) EV-01/02/03: Event versioning rules. (9) ORD-02a: Partition key rules extended. (10) Opening clause version reference corrected. | Satyam + Claude |
| v1.3 | 2026-03-07 | CL_CONNECTION_REQUESTED added to canonical event set. ET-01 count updated to 29. | Satyam + Claude |
| v1.4 | 2026-03-07 | Four fixes from consultant review. ZONE_REDUNDANCY_CRITICAL reclassified PROJECTION to FACT. RMS registry updated to Visibility OS v1.1. Architecture Reference cross-reference updated to v1.1.5. | Satyam + Claude |
| v1.5 | 2026-03-07 | Six small corrections. ET-03 base envelope reference corrected. source_os to source_service alignment. ZONE_REDUNDANCY_CRITICAL replay description tightened. Dashboard to RMS throughout. | Satyam + Claude |
| v1.6 | 2026-03-07 | ALLOC_STATE_ZONE_SUPPLY removed from Projection class examples — classified as Fact per §5 EA-01. | Satyam + Claude |
| v1.7 | 2026-03-07 | §8.2 consumer_service clarification: records runtime service name, not OS name. | Satyam + Claude |
| v1.8 | 2026-03-07 | §8.2 connection_id optionality clarified: "Yes when entity_scope = connection; null otherwise". | Satyam + Claude |
| v1.9 | 2026-03-07 | Five changes for RMS Spec v1.0. QUAL_STATE_COMPLIANT added (count 29 to 30). RM-06 read-layer assertion boundary added. §3.6 Canonical Event Summary Table added. QS updated v1.6 to v1.7. | Satyam + Claude |
| v2.0 | 2026-03-07 | OI-RMS-01 and OI-RMS-02 resolved. Three new canonical events: COMP_ENTITLEMENT_UPDATED, COMP_SETTLEMENT_STATUS_UPDATED, ENFORCEMENT_POSTURE_UPDATED. Count 30 to 33. | Satyam + Claude |
| v2.1 | 2026-03-07 | OI-RMS-03 upstream blocker resolved. (1) asset entity scope added to §7 ORD-02a partition key table. (2) ACS service registry updated — 5 canonical outbound events listed. (3) §5 Event Authority Registry: 5 ACS Fact events added. Count 33 to 38. | Satyam + Claude |
| v2.2 | March 2026 | §5 Event Authority Registry: COMP_CONNECTION_CREDIT_ISSUED (CS, Fact) and DEPOSIT_BALANCE_UPDATED (PS, Fact) added. §1.1 service registry updated for CS and PS. Count 38 to 40 (34 Facts, 4 Commands, 2 Projections). No envelope changes. | Satyam + Claude |
| v2.3 | March 2026 | EC-06 added: Trigger Ownership Rule v1.0. Formalises timeout/completion event ownership as cross-system governing constraint. Derived from SS-03 + RA-01 + EC-05. Resolves ambiguity class surfaced by CLS build spec dry run. | Satyam + Claude |
| v2.4 | March 15, 2026 | SRS registered as new service. 6 SRS events added to EA-01 (§5). Count 41 to 47. Lock dependency: SR OS v1.0. | Satyam + Claude |
| v2.5 | March 15, 2026 | CIS registered as new service. 8 CIS events + CAPABILITY_RESET_TRIGGERED (ES). Count 47 to 56. Lock dependency: CI OS v1.0. | Satyam + Claude |
| v2.6 | March 16, 2026 | Authority-layer sync. 8 events: 2 governance formalization (SETTLEMENT_LOCKED, EVALUATION_CYCLE_CLOSED), 1 cross-OS completion (COMP_INTERVENTION_SUPPORT_CREATED), 5 AC v1.4 ordering events. Count 56 to 64. No new services. | Satyam + Claude |
| v2.7 | March 19, 2026 | BDN v2.4 resolution. 45 new events (50 events #65-114 registered). 2 new services (CAES, ONB). 1 new named surface (CUSTOMER_RECHARGE_VALIDATOR). Count 64 to 118. Service count 13 to 15. 15 services + 2 named surfaces. | Satyam + Claude |
| v2.8 | March 20, 2026 | RMS removed as standalone service per Scaffold v2.7 SB-05. Service count 15 to 13 + 2 surfaces. Services renumbered (SRS S10, CIS S11, CAES S12, ONB S13). 11 OS version refs updated per current locked versions. All "RMS" consumer refs replaced with "projection layer". SYSTEM_CHANGE_NOTICE and CHANGE_ACKNOWLEDGED emitter changed from RMS to config/SPR layer. RMS parameters (P81-P88, P112, P164) governed by Distributed Read Layer Rules (Scaffold v2.7 §4). RM-07 added. Event count 116 (114 canonical + 2 internal). CL_STATE_CHANGED and PAUSE_DURATION_EXCEEDED reclassified from Fact to Internal per CLS-B1. | Satyam + Claude |
| v2.9 | March 23, 2026 | Gap analysis decisions GAP-02/03/04/05. (1) NS3 telemetry-pipeline-svc registered as named surface. (2) NS4 config-svc registered as named surface. Named surface count 2→4. (3) ASSET_LIABILITY_SETTLED emitter corrected from ACS/PS to PS — single emitter rule (EA-01). ACS write boundary updated. PS write boundary updated. (4) §1.1 header updated: 13 services + 4 named surfaces. | Satyam + Claude |
| v2.10 | March 23, 2026 | Architectural decision — 6 missing events + consumer list corrections + authority governance rules. (1) 6 events added: REMEDIATION_PLAN_SUBMITTED (DAS, Fact), SETTLEMENT_CORRECTION_ISSUED (CS, Fact), WITHDRAWAL_INITIATED (PS, Fact), WITHDRAWAL_COMPLETED (PS, Fact), WITHDRAWAL_FAILED (PS, Fact), LIABILITY_AUTO_ADJUSTED (PS, Internal). Count 116→122 (119 canonical + 3 internal). (2) PS consumer list corrected to 9 events per Routing Registry v1.6: COMP_INTERVENTION_SUPPORT_CREATED, SETTLEMENT_LOCKED, EXIT_TRIGGER_SETTLEMENT, DEVICE_WRITE_OFF_CONFIRMED, COMP_POSTURE_CHANGED, CUSTODY_CARRY_FEE_ACCRUED, CUSTODY_STATE_CHANGED, CUSTODY_CONDITION_CLASSIFIED, SETTLEMENT_CORRECTION_ISSUED. (3) COMP_POSTURE_CHANGED added to §3.3 outbound events. (4) §5.1 Event Authority Governance Rules added: RA-AUTH-01 (authority), RA-AUTH-02 (build gate), RA-AUTH-03 (sequencing), RA-AUTH-04 (scope). (5) Write boundaries updated for DAS, CS, PS. | Satyam + Claude |
| v2.11 | March 23, 2026 | CCS Step 1 — NS5 registration + 2 new events. (1) NS5 strategy-ops-svc registered as named surface. Named surface count 4→5. (2) +2 canonical events: ZONE_SUPPLY_ACTION_REQUIRED (CCS, Fact, zone), ZONE_PIPELINE_STATUS (NS5, Fact, zone). Canonical count 119→121. Internal unchanged (3). Total 122→124. (3) NS5 note added to §1.1. | Satyam + Claude |
| v2.12 | March 24, 2026 | CI OS v1.3 deregistrations and consumer correction. (1) CI_RESET_STARTED deregistered — CAPABILITY_RESET state eliminated in CI OS v1.3. (2) CI_INTERVENTION_EXTENDED deregistered — PROLONGED_INTERVENTION state eliminated in CI OS v1.3. (3) CI_TERMINATED_BY_EXIT consumers corrected: added XS, CS per CI OS v1.3 §7.2. (4) CI_INTERVENTION_PLAN_ASSIGNED consumers corrected: DAS, CS removed — projection layer only. (5) Header, ET-01, §3.6 summary table, §9 replay table all updated. Canonical count 121→119. Event class distribution 115→113 Facts. Total 124→122. Aligns RA with ESR v2.19, RR v1.10, Scaffold v2.15. | Satyam + Claude |
| v2.13 | March 24, 2026 | Synchronization release — OS version references brought to current locked truth. (1) §1.1 Service Registry: CLS updated CL OS v1.2→v1.3, QS updated Quality OS v1.9→v1.10, CCS updated Capacity OS v1.2→CC OS v1.4, SRS updated SR OS v1.1→v1.2, CIS updated CI OS v1.1→v1.3. (2) §1.1 Named Surfaces: RECHARGE_VALIDATOR updated CL OS v1.2→v1.3. (3) §2.1 Ownership Table: same 5 OS version refs updated to match §1.1. (4) §3.3 FIRST_RESPONSE_MISSED consumer corrected: "projection layer" → "QS (req)" per RR v1.10 row 82. No event count changes. No new services or events. | Satyam + Claude |
| v2.14 | March 27, 2026 | v2.1 execution-layer alignment + exhaustive §3.3 consumer correction. (1) Infrastructure table: added Service Mesh (App Mesh/Envoy), Authorization Layer (Permit.io PDP), Schema Registry (Glue). Event Bus and Audit Log descriptions updated for v2.1 substrate. (2) v2.1 Implementation Substrate note added to opening clause (namastack-outbox, HttpRoutingPublisher, App Mesh, Permit.io, Glue, Fivetran/Snowflake — all engineering-owned per amendment threshold). (3) §3.1 CLS outbound consumers corrected per RR v1.10: 7 events updated (CL_CONNECTION_REQUESTED added QS; CL_STATE_CHANGED corrected to internal; CL_CONNECTION_ACTIVATED/PAUSED/DEACTIVATED/DEACTIVATION_INITIATED/CSP_CHANGED all aligned to RR). (4) §3.3 consumer corrections per RR v1.10: 38 mismatches fixed — 28 stale consumers removed, 30 missing consumers added, 6 events added (ZONE_DEFINITION, ZONE_CLASSIFICATION, ZONE_SUPPLY_PRESSURE, SETTLEMENT_EXECUTION_COMPLETE, TELEMETRY_SNAPSHOT_AVAILABLE, ZONE_PIPELINE_STATUS). No event count changes. No new services. No behavioral changes. | Mukul + Claude |

---

*Wiom Runtime Architecture v2.14 — DRAFT — March 27, 2026 — Wiom Internal*
