# Wiom Routing Registry Spec v1.0

**Status:** DRAFT — consultant review round 1 complete, amendments applied
**Date:** March 2026
**Owner:** Infrastructure Team + SD1/SD2 (joint)
**Governed by:** ESR v2.6, Backend Architecture v2.0
**Prerequisite for:** All 14 service build specs — no service can dispatch events until this registry is populated in Redis

---

## §1 — Purpose and Scope

### 1.1 What this document governs

The Routing Registry is the single runtime source of truth for event dispatch routing. It answers one question for every outbound event in the system:

> "When service X emits event Y, which services receive it, and at which HTTP endpoint?"

HttpRoutingPublisher reads this registry on every event dispatch. If an event is not registered, it is not dispatched. If a consumer is missing from the registry, it silently receives nothing — no error is thrown by the emitting service.

This document specifies:
- The YAML source file (`routing-registry.yaml`) that is the authoritative config-as-code definition
- The Redis key structure that the registry is populated into
- The governance rules for amendments
- The CI validation rule that cross-checks every build spec §4 routing target assertion against this file

### 1.2 What this document does NOT govern

- Event payload schemas → governed by ESR v2.6
- Which service is the authoritative emitter of each event → governed by ESR v2.6 Event Authority Registry (EA-01)
- Business logic inside consumer services → governed by OS documents and build specs
- Authorization between services → governed by Permit.io policy, not this registry

### 1.3 Relationship to build specs

Every service build spec §4 (Event Emission Rules) lists routing targets as "architectural assertions":

> "Routing targets (assertion): D&A Service, RMS Service. A mismatch between this list and the actual routing registry configuration must be treated as a deployment error."

This document is the implementation of those assertions. The CI validation rule (§5) enforces that no event is deployed without a matching entry here.

---

## §2 — Redis Key Structure

### 2.1 Key format

```
routing:{event_name}
```

**Examples:**
```
routing:CL_CONNECTION_REQUESTED
routing:ALLOCATION_ACCEPTED
routing:COMPLAINT_RESOLUTION_SIGNAL
```

Rules:
- All uppercase, matching the canonical event name in ESR v2.6 exactly
- No dynamic suffixes — events formerly named `ZONE_REDUNDANCY_PRESSURE_{ZONE_ID}` are registered as `routing:ZONE_REDUNDANCY_PRESSURE`
- No version suffix — the registry governs the current deployed version only

### 2.2 Value format

Each key stores a JSON array of routing targets:

```json
[
  {
    "service": "allocation-svc",
    "endpoint": "POST /allocations/connection-requested",
    "required": true
  },
  {
    "service": "rms-svc",
    "endpoint": "POST /projections/connection-requested",
    "required": false
  }
]
```

**Fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `service` | string | Yes | Service name as registered in Kubernetes — must match exactly |
| `endpoint` | string | Yes | HTTP method + path. Format: `METHOD /path`. Must match the §5 endpoint in the consumer's build spec. |
| `required` | boolean | Yes | `true` = dispatch failure to this consumer blocks the event from being marked complete in event_publication. `false` = dispatch failure is logged but event is marked complete (advisory consumers). |

### 2.3 Required vs optional consumers

**Required:** The event cannot be considered successfully dispatched until this consumer acknowledges (2xx). If the consumer is unreachable, Modulith retries indefinitely. Used for consumers that drive state machine transitions (e.g. CLS must receive ALLOCATION_ACCEPTED before it can transition to PENDING_INSTALL).

**Optional:** Dispatch is attempted but failure does not block the emitting service's event completion. Used for RMS projections and analytics consumers. If RMS is down, domain operations continue; visibility degrades gracefully.

> **AGENT RULE:** The `required` flag in this registry is the system-wide definition of "blocking consumer." Build specs §4 routing targets that are economic spine consumers (D&A, Compensation, Quality, Enforcement, CLS) must be `required: true`. RMS entries are always `required: false`.

### 2.4 Population mechanism

The registry is populated from `routing-registry.yaml` (§4) via a Terraform/Helm deploy-time script. The script runs before any service pod starts. If the script fails, deployment halts.

```bash
# Deploy-time population (pseudocode)
for event in routing-registry.yaml.events:
    redis.set(
        key=f"routing:{event.name}",
        value=json(event.consumers),
        nx=False   # overwrite on each deploy
    )
```

---

## §3 — Governance Rules

### 3.1 Amendment trigger

A routing registry amendment is required whenever:
- A new canonical event is added to ESR
- A new consumer service is added to an existing event
- A consumer service endpoint path changes
- A consumer's `required` status changes
- A service is retired and removed from consumer lists

### 3.2 Amendment process

1. Amend `routing-registry.yaml` — add/modify the affected event entry
2. Bump the registry version in the file header
3. Update this spec document with the change in §6 version history
4. CI validation re-runs against all build specs — confirms no §4 assertion is now orphaned
5. Deploy — script re-populates Redis from the updated file

### 3.3 Authority

The routing registry is jointly owned by SD1 and SD2. No routing entry may be added or changed without both signing off. Rationale: a routing change affects the emitting service (SD1 or SD2) AND the consuming service (SD1 or SD2). Both must confirm the endpoint contract is correct.

### 3.4 Drift detection

On every service startup, the service reads its own §5 inbound endpoint list and verifies that at least one routing entry in Redis points to each of its endpoints. If an endpoint is not referenced by any routing entry, it logs `LOG_ENDPOINT_UNREACHABLE_FROM_REGISTRY` and continues — the endpoint may be intentionally dormant. If a routing entry points to an endpoint this service does not expose, it logs `LOG_ROUTING_REGISTRY_MISMATCH` and ops alert fires.

---

## §4 — Routing Registry (routing-registry.yaml)

**Registry version:** 1.1
**ESR version:** v2.6 (64 canonical events — 56 populated, 8 pending ORI-02 and ORI-04)
**Service name registry:** per Backend Architecture v2.0 §1

**Service name → Kubernetes service mapping:**

| OS / Source | Service name | Abbreviation |
|---|---|---|
| Connection Lifecycle OS | `connection-svc` | CLS |
| Recharge Validator | `recharge-validator-svc` | RV |
| Demand & Allocation OS | `allocation-svc` | DAS |
| Quality OS | `quality-svc` | QS |
| Enforcement OS | `enforcement-svc` | ES |
| Compensation OS | `compensation-svc` | CS |
| Payment OS | `payment-svc` | PS |
| Exit OS | `exit-svc` | XS |
| Asset Custody OS | `custody-svc` | ACS |
| Capability Intervention OS | `intervention-svc` | CIS |
| Support & Resolution OS | `resolution-svc` | SRS |
| Capacity & Coverage OS | `capacity-svc` | CCS |
| Visibility OS / RMS | `rms-svc` | RMS |
| Recharge Validator (subsurface) | `recharge-validator-svc` | RV |

---

```yaml
# routing-registry.yaml
# Version: 1.0
# ESR: v2.6 (64 events)
# Last updated: March 2026

events:

  # ─────────────────────────────────────────────
  # CONNECTION LIFECYCLE SERVICE (CLS)
  # 10 events: 10 Facts
  # ─────────────────────────────────────────────

  - event: CL_CONNECTION_REQUESTED
    emitter: connection-svc
    consumers:
      - service: allocation-svc
        endpoint: POST /allocations/connection-requested
        required: true
      - service: rms-svc
        endpoint: POST /projections/connection-requested
        required: false

  - event: CL_STATE_CHANGED
    emitter: connection-svc
    consumers:
      - service: allocation-svc
        endpoint: POST /allocations/connection-state-changed
        required: true
      - service: quality-svc
        endpoint: POST /quality/connection-state-changed
        required: true
      - service: compensation-svc
        endpoint: POST /compensation/connection-state-changed
        required: true
      - service: rms-svc
        endpoint: POST /projections/connection-state-changed
        required: false

  - event: CL_CONNECTION_ACTIVATED
    emitter: connection-svc
    consumers:
      - service: compensation-svc
        endpoint: POST /compensation/connection-activated
        required: true
      - service: quality-svc
        endpoint: POST /quality/connection-activated
        required: true
      - service: capacity-svc
        endpoint: POST /capacity/connection-activated
        required: true
      - service: rms-svc
        endpoint: POST /projections/connection-activated
        required: false

  - event: CL_CONNECTION_PAUSED
    emitter: connection-svc
    consumers:
      - service: capacity-svc
        endpoint: POST /capacity/connection-paused
        required: true
      - service: quality-svc
        endpoint: POST /quality/connection-paused
        required: true
      - service: rms-svc
        endpoint: POST /projections/connection-paused
        required: false

  - event: CL_DEACTIVATION_INITIATED
    emitter: connection-svc
    consumers:
      - service: compensation-svc
        endpoint: POST /compensation/deactivation-initiated
        required: true
      - service: custody-svc
        endpoint: POST /custody/deactivation-initiated
        required: true
      - service: allocation-svc
        endpoint: POST /allocations/deactivation-initiated
        required: true
      - service: capacity-svc
        endpoint: POST /capacity/deactivation-initiated
        required: true
      - service: rms-svc
        endpoint: POST /projections/deactivation-initiated
        required: false

  - event: CL_CONNECTION_DEACTIVATED
    emitter: connection-svc
    consumers:
      - service: allocation-svc
        endpoint: POST /allocations/connection-deactivated
        required: true
      - service: compensation-svc
        endpoint: POST /compensation/connection-deactivated
        required: true
      - service: rms-svc
        endpoint: POST /projections/connection-deactivated
        required: false

  - event: CL_CSP_CHANGED
    emitter: connection-svc
    consumers:
      - service: compensation-svc
        endpoint: POST /compensation/csp-changed
        required: true
      - service: quality-svc
        endpoint: POST /quality/csp-changed
        required: true
      - service: rms-svc
        endpoint: POST /projections/csp-changed
        required: false

  - event: CUSTOMER_INSTALLATION_CONFIRMED
    emitter: connection-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/installation-confirmed
        required: false
    note: "Self-consumption resolved as @EventListener (ORI-05 closed). CLS triggers T2 internally via @EventListener with processed_events dedup — no Redis entry needed for self-dispatch."

  - event: PAUSE_DURATION_EXCEEDED
    emitter: connection-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/pause-duration-exceeded
        required: false
    note: "Self-consumption resolved as @EventListener (ORI-05 closed). CLS triggers T7 internally."

  - event: REQUEST_EXPIRED
    emitter: connection-svc
    consumers:
      - service: allocation-svc
        endpoint: POST /allocations/request-expired
        required: true
      - service: rms-svc
        endpoint: POST /projections/request-expired
        required: false
    note: "Self-consumption resolved as @EventListener (ORI-05 closed). CLS triggers T9 internally."

  # ─────────────────────────────────────────────
  # RECHARGE VALIDATOR (subsurface of CLS)
  # 2 events: 2 Facts
  # ─────────────────────────────────────────────

  - event: RECHARGE_EXPIRED
    emitter: recharge-validator-svc
    consumers:
      - service: connection-svc
        endpoint: POST /connections/recharge-expired
        required: true

  - event: RECHARGE_CONFIRMED
    emitter: recharge-validator-svc
    consumers:
      - service: connection-svc
        endpoint: POST /connections/recharge-confirmed
        required: true

  # ─────────────────────────────────────────────
  # DEMAND & ALLOCATION SERVICE (DAS)
  # 6 events: 5 Facts, 1 Projection
  # ─────────────────────────────────────────────

  - event: ALLOCATION_ACCEPTED
    emitter: allocation-svc
    consumers:
      - service: connection-svc
        endpoint: POST /connections/allocation-accepted
        required: true

  - event: REASSIGNMENT_COMPLETE
    emitter: allocation-svc
    consumers:
      - service: connection-svc
        endpoint: POST /connections/reassignment-complete
        required: true

  - event: OFFER_CREATED
    emitter: allocation-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/offer-created
        required: false
      # NOTE: Endpoint path to be confirmed during DAS build spec dry run

  - event: ALLOC_STATE_ROUTING_FAILURE
    emitter: allocation-svc
    consumers:
      - service: exit-svc
        endpoint: POST /exit/routing-failure
        required: false
        note: "Exit OS evaluates routing failure patterns over time, not individual events. required:false — if Exit Service is down, individual routing failures queue without causing backpressure on DAS."
      - service: capacity-svc
        endpoint: POST /capacity/routing-failure
        required: true
      - service: rms-svc
        endpoint: POST /projections/routing-failure
        required: false

  - event: ALLOC_STATE_ZONE_SUPPLY
    emitter: allocation-svc
    consumers:
      - service: exit-svc
        endpoint: POST /exit/zone-supply
        required: false
      - service: capacity-svc
        endpoint: POST /capacity/zone-supply
        required: true
      - service: rms-svc
        endpoint: POST /projections/zone-supply
        required: false

  # NOTE: ZONE_SUPPLY_PRESSURE moved to Capacity & Coverage section — emitter is capacity-svc, not allocation-svc.

  # ─────────────────────────────────────────────
  # QUALITY SERVICE (QS)
  # 4 events: 4 Facts (3 quality state + 1 economic spine)
  # ─────────────────────────────────────────────

  - event: EVALUATION_CYCLE_CLOSED
    # ESR v2.6 event. Emitter confirmed as quality-svc per economic spine design (QS closes cycles).
    emitter: quality-svc
    consumers:
      - service: enforcement-svc
        endpoint: POST /enforcement/evaluation-cycle-closed
        required: true
      - service: compensation-svc
        endpoint: POST /compensation/evaluation-cycle-closed
        required: true
    note: "⚠️ ORI-01: Confirm emitter against ESR v2.6 §EA-01 before QS build spec locks. Consumers are correct per Appendix A §A.1 economic spine sequence."

  - event: QUAL_STATE_AT_RISK
    emitter: quality-svc
    consumers:
      - service: enforcement-svc
        endpoint: POST /enforcement/quality-at-risk
        required: true
      - service: allocation-svc
        endpoint: POST /allocations/quality-at-risk
        required: true
      - service: exit-svc
        endpoint: POST /exit/quality-at-risk
        required: false
      - service: rms-svc
        endpoint: POST /projections/quality-at-risk
        required: false

  - event: QUAL_STATE_NON_COMPLIANT
    emitter: quality-svc
    consumers:
      - service: enforcement-svc
        endpoint: POST /enforcement/quality-non-compliant
        required: true
      - service: allocation-svc
        endpoint: POST /allocations/quality-non-compliant
        required: true
      - service: capacity-svc
        endpoint: POST /capacity/quality-non-compliant
        required: false
      - service: rms-svc
        endpoint: POST /projections/quality-non-compliant
        required: false

  - event: QUAL_STATE_COMPLIANT
    emitter: quality-svc
    consumers:
      - service: enforcement-svc
        endpoint: POST /enforcement/quality-compliant
        required: true
      - service: rms-svc
        endpoint: POST /projections/quality-compliant
        required: false

  # ─────────────────────────────────────────────
  # ENFORCEMENT SERVICE (ES)
  # 3 events: 3 Facts
  # ─────────────────────────────────────────────

  - event: ENFORCEMENT_POSTURE_UPDATED
    emitter: enforcement-svc
    consumers:
      - service: compensation-svc
        endpoint: POST /compensation/enforcement-posture-updated
        required: true
        note: "Economic spine gate per Appendix A §A.1 — Compensation must receive posture change before calculating entitlement. Missing this entry breaks the spine: compensation calculates against stale enforcement data."
      - service: allocation-svc
        endpoint: POST /allocations/enforcement-posture-updated
        required: true
        note: "D&A throttles routing to enforced CSPs. Without this entry, D&A continues allocating to CSPs under enforcement."
      - service: rms-svc
        endpoint: POST /projections/enforcement-posture-updated
        required: false

  - event: CAPABILITY_RESET_TRIGGERED
    emitter: enforcement-svc
    consumers:
      - service: intervention-svc
        endpoint: POST /intervention/capability-reset-triggered
        required: true
      - service: rms-svc
        endpoint: POST /projections/capability-reset-triggered
        required: false
        note: "CSP app must show intervention started. Without this entry, intervention status is invisible until CI_RESET_STARTED arrives from CIS — which may be delayed."

  # NOTE: EVALUATION_CYCLE_CLOSED moved to Quality Service section — emitter is quality-svc, not enforcement-svc.

  # ─────────────────────────────────────────────
  # COMPENSATION SERVICE (CS)
  # 5 events: 5 Facts
  # ─────────────────────────────────────────────

  - event: COMP_ENTITLEMENT_UPDATED
    emitter: compensation-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/comp-entitlement-updated
        required: false

  - event: COMP_SETTLEMENT_STATUS_UPDATED
    emitter: compensation-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/comp-settlement-status-updated
        required: false

  - event: COMP_CONNECTION_CREDIT_ISSUED
    emitter: compensation-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/comp-credit-issued
        required: false

  - event: COMP_INTERVENTION_SUPPORT_CREATED
    emitter: compensation-svc
    consumers:
      - service: payment-svc
        endpoint: POST /payment/intervention-support-created
        required: true
      - service: rms-svc
        endpoint: POST /projections/intervention-support-created
        required: false
    note: "ESR v2.6 event."

  - event: SETTLEMENT_LOCKED
    emitter: compensation-svc
    consumers:
      - service: payment-svc
        endpoint: POST /payment/settlement-locked
        required: true
      - service: rms-svc
        endpoint: POST /projections/settlement-locked
        required: false
        note: "CSP earnings view shows 'settlement locked, pending payment' state. Without this entry, earnings view cannot reflect locked state until DEPOSIT_BALANCE_UPDATED arrives post-payment."
    note: "ESR v2.6 event. Economic finality boundary — required:true enforces no payment without locked settlement."

  # ─────────────────────────────────────────────
  # PAYMENT SERVICE (PS)
  # 1 event: 1 Fact
  # ─────────────────────────────────────────────

  - event: DEPOSIT_BALANCE_UPDATED
    emitter: payment-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/deposit-balance-updated
        required: false

  # ─────────────────────────────────────────────
  # EXIT SERVICE (XS)
  # 4 events: 1 Fact (SYSTEM_DEACTIVATION), 3 Commands
  # ─────────────────────────────────────────────

  - event: SYSTEM_DEACTIVATION
    emitter: exit-svc
    consumers:
      - service: connection-svc
        endpoint: POST /connections/system-deactivation
        required: true
    note: "Command class. CLS is sole consumer. AMT-07 contract must be confirmed before integration test."

  - event: EXIT_TRIGGER_USER_STATE_CHANGE
    emitter: exit-svc
    consumers:
      - service: connection-svc
        endpoint: POST /connections/exit-trigger-user-state-change
        required: true

  - event: EXIT_TRIGGER_UPSIDE_PAUSE
    emitter: exit-svc
    consumers:
      - service: compensation-svc
        endpoint: POST /compensation/exit-trigger-upside-pause
        required: true

  - event: EXIT_TRIGGER_SETTLEMENT
    emitter: exit-svc
    consumers:
      - service: compensation-svc
        endpoint: POST /compensation/exit-trigger-settlement
        required: true
      - service: payment-svc
        endpoint: POST /payment/exit-trigger-settlement
        required: true

  # ─────────────────────────────────────────────
  # ASSET CUSTODY SERVICE (ACS)
  # 5 events: 5 Facts
  # ─────────────────────────────────────────────

  - event: CUSTODY_STATE_CHANGED
    emitter: custody-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/custody-state-changed
        required: false

  - event: CUSTODY_CARRY_FEE_ACCRUED
    emitter: custody-svc
    consumers:
      - service: compensation-svc
        endpoint: POST /compensation/custody-carry-fee-accrued
        required: true
      - service: rms-svc
        endpoint: POST /projections/custody-carry-fee-accrued
        required: false

  - event: CUSTODY_CONDITION_CLASSIFIED
    emitter: custody-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/custody-condition-classified
        required: false

  - event: CUSTODY_CONFIRMED
    emitter: custody-svc
    consumers:
      - service: connection-svc
        endpoint: POST /connections/custody-confirmed
        required: true
      - service: rms-svc
        endpoint: POST /projections/custody-confirmed
        required: false

  - event: CUSTODY_PATTERN_UPDATED
    emitter: custody-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/custody-pattern-updated
        required: false

  # ─────────────────────────────────────────────
  # CAPABILITY INTERVENTION SERVICE (CIS)
  # 8 events: 8 Facts
  # ─────────────────────────────────────────────

  - event: CI_RESET_STARTED
    emitter: intervention-svc
    consumers:
      - service: allocation-svc
        endpoint: POST /allocations/ci-reset-started
        required: true
      - service: rms-svc
        endpoint: POST /projections/ci-reset-started
        required: false

  - event: CI_INTERVENTION_PLAN_ASSIGNED
    emitter: intervention-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/ci-intervention-plan-assigned
        required: false

  - event: CI_ROUTING_TAPER_ACTIVE
    emitter: intervention-svc
    consumers:
      - service: allocation-svc
        endpoint: POST /allocations/ci-routing-taper-active
        required: true
      - service: rms-svc
        endpoint: POST /projections/ci-routing-taper-active
        required: false

  - event: CI_ROUTING_TAPER_LIFTED
    emitter: intervention-svc
    consumers:
      - service: allocation-svc
        endpoint: POST /allocations/ci-routing-taper-lifted
        required: true
      - service: rms-svc
        endpoint: POST /projections/ci-routing-taper-lifted
        required: false

  - event: CI_SUPPORT_DISBURSEMENT_APPROVED
    emitter: intervention-svc
    consumers:
      - service: compensation-svc
        endpoint: POST /compensation/ci-support-disbursement-approved
        required: true

  - event: CI_INTERVENTION_EXTENDED
    emitter: intervention-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/ci-intervention-extended
        required: false

  - event: CI_RECOVERY_CONFIRMED
    emitter: intervention-svc
    consumers:
      - service: enforcement-svc
        endpoint: POST /enforcement/ci-recovery-confirmed
        required: true
      - service: rms-svc
        endpoint: POST /projections/ci-recovery-confirmed
        required: false

  - event: CI_EXIT_RECOMMENDED
    emitter: intervention-svc
    consumers:
      - service: exit-svc
        endpoint: POST /exit/ci-exit-recommended
        required: true
      - service: rms-svc
        endpoint: POST /projections/ci-exit-recommended
        required: false

  # ─────────────────────────────────────────────
  # SUPPORT & RESOLUTION SERVICE (SRS)
  # 6 events: 6 Facts
  # ─────────────────────────────────────────────

  - event: COMPLAINT_RECEIVED
    emitter: resolution-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/complaint-received
        required: false

  - event: COMPLAINT_CLASSIFIED
    emitter: resolution-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/complaint-classified
        required: false
    note: "Per INV-SR-18: Enforcement OS must NOT subscribe to this event."

  - event: COMPLAINT_TASK_CREATED
    emitter: resolution-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/complaint-task-created
        required: false

  - event: COMPLAINT_ESCALATED
    emitter: resolution-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/complaint-escalated
        required: false

  - event: COMPLAINT_RESOLVED
    emitter: resolution-svc
    consumers:
      - service: rms-svc
        endpoint: POST /projections/complaint-resolved
        required: false

  - event: COMPLAINT_RESOLUTION_SIGNAL
    emitter: resolution-svc
    consumers:
      - service: quality-svc
        endpoint: POST /quality/complaint-resolution-signal
        required: true
      - service: rms-svc
        endpoint: POST /projections/complaint-resolution-signal
        required: false
    note: "Per INV-SR-18: must route to quality-svc only. Must NOT route to enforcement-svc."

  # ─────────────────────────────────────────────
  # CAPACITY & COVERAGE SERVICE (CCS)
  # 6 events: 5 Facts, 1 Projection
  # ─────────────────────────────────────────────

  - event: ZONE_SUPPLY_PRESSURE
    emitter: capacity-svc
    consumers:
      - service: allocation-svc
        endpoint: POST /allocations/zone-supply-pressure
        required: false
      - service: rms-svc
        endpoint: POST /projections/zone-supply-pressure
        required: false
    note: "Projection class — advisory only. required:false for all consumers."

  - event: ZONE_REDUNDANCY_PRESSURE
    emitter: capacity-svc
    consumers:
      - service: allocation-svc
        endpoint: POST /allocations/zone-redundancy-pressure
        required: false
      - service: rms-svc
        endpoint: POST /projections/zone-redundancy-pressure
        required: false
    note: "Projection class — advisory only."

  - event: ZONE_REDUNDANCY_CRITICAL
    emitter: capacity-svc
    consumers:
      - service: allocation-svc
        endpoint: POST /allocations/zone-redundancy-critical
        required: true
      - service: rms-svc
        endpoint: POST /projections/zone-redundancy-critical
        required: false
    note: "Fact class — triggers binding remediation obligation INV-CCO-08."

  - event: CSP_ZONE_ELIGIBILITY
    emitter: capacity-svc
    consumers:
      - service: allocation-svc
        endpoint: POST /allocations/csp-zone-eligibility
        required: true
      - service: rms-svc
        endpoint: POST /projections/csp-zone-eligibility
        required: false

  - event: ZONE_DEFINITION
    emitter: capacity-svc
    consumers:
      - service: allocation-svc
        endpoint: POST /allocations/zone-definition
        required: true
      - service: exit-svc
        endpoint: POST /exit/zone-definition
        required: false
      - service: rms-svc
        endpoint: POST /projections/zone-definition
        required: false

  - event: ZONE_CLASSIFICATION
    emitter: capacity-svc
    consumers:
      - service: allocation-svc
        endpoint: POST /allocations/zone-classification
        required: true
      - service: rms-svc
        endpoint: POST /projections/zone-classification
        required: false
```

---

## §4A — Open Items

The following entries require confirmation during the relevant service build spec dry runs before this registry locks:

| OI | Event | Gap | Owner | Blocking? |
|---|---|---|---|---|
| ORI-01 | EVALUATION_CYCLE_CLOSED | Emitter must be confirmed against ESR v2.6 §EA-01 — quality-svc vs enforcement-svc | SD1/SD2 | Yes — blocks QS/ES build spec |
| ORI-02 | OFFER_CREATED + DAS events | Full DAS event list (offer lifecycle: OFFER_CREATED, OFFER_CLAIMED, OFFER_EXPIRED, ALLOCATION_UPDATED) — pending DAS build spec dry run | SD2 | Yes — blocks DAS build spec |
| ORI-03 | All §5 endpoint paths | Consumer endpoint paths are provisional (e.g. `POST /allocations/connection-requested`). Exact paths must be confirmed by each consuming service's build spec §5 before registry locks | SD1/SD2 per service | Yes — blocks integration test |
| ORI-04 | ESR v2.6 — 5 AC ordering events | 5 events added in ESR v2.6 for AC v1.4 (ordering events) not yet identified — pending ESR v2.6 recovery | SD1 | Yes — blocks ACS build spec |
| ORI-05 | Self-consumption entries | **RESOLVED** — @EventListener pattern confirmed. Three self-consumption entries (CUSTOMER_INSTALLATION_CONFIRMED, PAUSE_DURATION_EXCEEDED, REQUEST_EXPIRED) removed from registry. CLS handles these internally via @EventListener with processed_events dedup. OI-CLS-10 closed. | SD1 | Closed |
| ORI-06 | Payment OS events | PS canonical events beyond DEPOSIT_BALANCE_UPDATED — pending PS build spec dry run | SD2 | Blocks PS build spec |

---

## §5 — CI Validation Rule

A CI gate runs on every build spec submission and every routing registry amendment. It fails the build if either of these conditions is violated:

**Rule V-01 — No orphaned routing targets**

For every `Routing targets (assertion)` entry in every service build spec §4, there must be a matching entry in `routing-registry.yaml` with the correct `service` name and a non-null `endpoint`. If a build spec asserts a routing target that is not registered, CI fails with:

```
ERROR: Build spec routing target not registered
  Service: connection-svc
  Event: CL_CONNECTION_REQUESTED
  Asserted target: allocation-svc
  Status: NOT FOUND in routing-registry.yaml
```

**Rule V-02 — No orphaned registry entries**

For every entry in `routing-registry.yaml`, there must be a corresponding §5 endpoint definition in the consuming service's build spec. If the registry points to an endpoint that no build spec defines, CI fails with:

```
ERROR: Routing registry entry has no matching build spec endpoint
  Event: COMPLAINT_RESOLUTION_SIGNAL
  Consumer: quality-svc
  Registered endpoint: POST /quality/complaint-resolution-signal
  Status: NOT FOUND in quality-svc build spec §5
```

**Rule V-03 — Required flag consistency**

For every `required: true` entry, the consuming service's build spec §5 must list the event with a `required` classification. Optional consumers must not be marked required in the registry.

**Rule V-04 — Event name validation against ESR v2.6**

Every `event:` entry in `routing-registry.yaml` must exactly match a canonical event name in ESR v2.6 §EA-01. A typo (`CL_CONNECTION_REQUEST` instead of `CL_CONNECTION_REQUESTED`) produces an event that dispatches to nobody — HttpRoutingPublisher finds no routing entry and marks the event complete with zero consumers notified. This failure is invisible at runtime.

```
ERROR: Routing registry event name not found in ESR v2.6
  Registered event: CL_CONNECTION_REQUEST
  Status: NOT FOUND in ESR v2.6 canonical event list
  Likely typo of: CL_CONNECTION_REQUESTED
```

**Rule V-05 — Emitter validation against ESR v2.6 EA-01**

Every `emitter:` field in `routing-registry.yaml` must match the authoritative emitter registered in ESR v2.6 §EA-01 for that event. A registry entry listing the wrong emitter does not affect runtime routing (HttpRoutingPublisher uses the routing targets only, not the emitter field) but corrupts audit trails and misleads engineers debugging dispatch failures.

```
ERROR: Routing registry emitter does not match ESR v2.6 EA-01
  Event: EVALUATION_CYCLE_CLOSED
  Registry emitter: enforcement-svc
  ESR v2.6 authoritative emitter: quality-svc
```

**Implementation:** CI validation script reads all build spec §4 tables, `routing-registry.yaml`, and ESR v2.6 canonical event list + EA-01 emitter table. Produces a reconciliation diff. Fails on any mismatch. Script owned by SD1. Output format is the error messages above.

---

## §6 — Version History

| Version | Date | Changes |
|---|---|---|
| v1.1 | March 2026 | 10 consultant amendments applied. **(1) Critical: ENFORCEMENT_POSTURE_UPDATED** — added compensation-svc `required:true` (economic spine gate per Appendix A §A.1) and allocation-svc `required:true` (D&A routing restriction). Missing these broke the entire economic spine. **(2) ALLOC_STATE_ROUTING_FAILURE** — exit-svc changed from `required:true` to `required:false`. Exit OS evaluates routing failure patterns, not individual events — making it required caused unnecessary backpressure on DAS when Exit Service is down. **(3) SETTLEMENT_LOCKED** — added rms-svc `required:false`. CSP earnings view needs locked state before payment executes. **(4) CAPABILITY_RESET_TRIGGERED** — added rms-svc `required:false`. CSP app visibility of intervention start. **(5) ORI-05 resolved** — three CLS self-consumption entries removed (CUSTOMER_INSTALLATION_CONFIRMED, PAUSE_DURATION_EXCEEDED, REQUEST_EXPIRED). @EventListener pattern confirmed. OI-CLS-10 closed. **(6) ZONE_SUPPLY_PRESSURE** — moved from DAS section to Capacity section. Emitter is capacity-svc. **(7) EVALUATION_CYCLE_CLOSED** — moved from Enforcement section to Quality section. Emitter is quality-svc. **(8) Header event count** — corrected to "56 populated, 8 pending" not "64 events." **(9) V-04 added** — CI rule validating every event name against ESR v2.6 canonical list. Catches typos that produce silent no-consumer dispatch. **(10) V-05 added** — CI rule validating every emitter field against ESR v2.6 EA-01. Catches registry emitter mismatches that corrupt audit trails. |
| v1.0 | March 2026 | Initial draft. Config-as-code approach. YAML schema defined. Redis key structure defined. 56 events registered (ESR v2.0–v2.5). 6 open items. CI V-01 through V-03. |

---

*Wiom Routing Registry Spec v1.0 | March 2026 | Infrastructure Team + SD1/SD2 | DRAFT for consultant review*
