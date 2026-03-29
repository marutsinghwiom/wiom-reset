# Per-Service Build Spec Input Checklists

**Date:** March 20, 2026
**Purpose:** For each service, everything the build spec writer needs. One checklist per service. If an item is missing, the build spec cannot be written correctly.
**Source of truth:** Scaffold v2.16 (structure), merged OS docs (governance), ESR v2.19 (payloads), SPR v1.17 (parameters), Handoff Register v1.0 (BSN/EX items), BDN v2.4 (decisions), Chain Integration Test Spec v2.0 (test expectations).

---

## S01 — Connection Lifecycle Service (CLS)

**Governing OS:** CL OS v1.2 LOCKED
**Kubernetes name:** `connection-svc`
**Wave:** 2

### Events Emitted (10)
CL_CONNECTION_REQUESTED, CL_STATE_CHANGED, CL_CONNECTION_ACTIVATED, CL_CONNECTION_PAUSED, CL_DEACTIVATION_INITIATED, CL_CONNECTION_DEACTIVATED, CL_CSP_CHANGED, CUSTOMER_INSTALLATION_CONFIRMED, PAUSE_DURATION_EXCEEDED, REQUEST_EXPIRED

### Events Consumed (7)
| Event | Source | Required |
|---|---|---|
| RECHARGE_CONFIRMED | RV | Yes |
| RECHARGE_EXPIRED | RV | Yes |
| ALLOCATION_ACCEPTED | DAS | Yes |
| REASSIGNMENT_COMPLETE | DAS | Yes |
| SYSTEM_DEACTIVATION | XS | Yes |
| DEACTIVATION_CONFIRMED | XS | Yes |
| DEVICE_DEPLOYED | ACS | Yes |

### Parameters
P74–P80, P174 (CL_FAIL_MIN_SAMPLE)

### State Machine
6 states (REQUESTED, PENDING_INSTALL, ACTIVE, PAUSED, PENDING_DEACTIVATION, DEACTIVATED), 11 transitions (T1–T11)

### BDNs
- BDN-SYSTEM-01: CSP recharge qualifier — all RECHARGE events scoped as CSP recharge
- BDN-CL-01: Dual-channel detection + triple gate (INV-CLO-15)
- BDN-CL-02: Failure taxonomy — subreason fields on INSTALLATION_FAILED/REQUEST_EXPIRED

### BSN Items
- BSN-09: CL OS rejection-ack flow for REASSIGNMENT_COMPLETE

### EX Items (Product/UX)
- EX-01: Structured failure reporting UI for sub-reasons

### Key Invariants
- INV-CLO-10: event_id is global idempotency key
- INV-CLO-15: One RECHARGE_CONFIRMED per 30-day window per connection (triple gate)
- MEDIUM confidence sub-reasons require corroboration OR threshold (P174)

### Appendices (included in merged doc)
- Appendix A: Event Payload Specifications (KEEP — build spec §3 source)
- Appendix B: State Transition Verification Rules (KEEP — build spec §11 source)

### Chain Test Coverage
Chain 1 (CSP Recharge): tests 1.1–1.8
Chain 3 (Allocation): tests 3.1–3.9

### Blocking Dependencies
None — can start immediately.

---

## S02 — Recharge Validator (RV) — Named Surface

**Governing OS:** CL OS v1.2 (named surface, not a service)
**Kubernetes name:** `recharge-validator-svc`

### Events Emitted (2)
RECHARGE_CONFIRMED (with detection_source field), RECHARGE_EXPIRED

### Events Consumed
None (receives from ISP/telco recharge gateway)

### Parameters
None owned. Consumes CL OS parameters for triple gate validation.

### BDNs
- BDN-CL-01: Dual-channel (CSP app + telemetry), triple gate idempotency
- BDN-SYSTEM-01: These are CSP recharge events (INV-CAEO-03)

### Key Constraints
- Canonicalization only. No business logic.
- detection_source = CSP | TELEMETRY on RECHARGE_CONFIRMED
- Triple gate: (a) connection is PAUSED, (b) no active recharge, (c) ISP confirms

### Chain Test Coverage
Chain 1 (CSP Recharge): tests 1.1–1.8

### Blocking Dependencies
None — can start immediately.

---

## S03 — Demand & Allocation Service (DAS)

**Governing OS:** D&A OS v1.4 LOCKED
**Kubernetes name:** `allocation-svc`
**Wave:** 2

### Events Emitted (11)
ALLOCATION_ACCEPTED, REASSIGNMENT_COMPLETE, OFFER_CREATED (internal only — not in ESR), ALLOC_STATE_ROUTING_FAILURE, ALLOC_STATE_ZONE_SUPPLY, DECLINE_PATTERN, LOW_CONVERSION_PATTERN_DETECTED, SINGLE_PROVIDER_CONTINUITY_ACTIVE, ZONE_SUPPLY_DEFICIT_SIGNAL, EMERGENCY_OVERRIDE_ACTIVATED, EMERGENCY_OVERRIDE_EXPIRED

### Events Consumed (29 — heaviest consumer)
Consumes from: CLS (6), QS (4), ES (3), CCS (10), XS (3), CIS (3)

### Parameters
P40–P54, P138–P143 (including P141 REALLOC_BATCH_PER_CSP, P142 REALLOC_BATCH_PER_ZONE, P_DA_REALLOC_STARVATION_CYCLES)

### State Machine
Allocation state per connection (UNASSIGNED → OFFERED → ASSIGNED → REASSIGNED). Zone routing state.

### BDNs
- BDN-CI-01: Zone-scoped taper consumption (INV-DAO-17)
- BDN-CA-02: P46 continuity exception
- BDN-DA-01: Conversion tracking (LOW_CONVERSION_PATTERN_DETECTED)
- BDN-DA-02: Single-provider continuity mode + safety floor kill
- BDN-DA-03: Reallocation two-level throttle + starvation floor bounded by continuity safety
- BDN-DA-04: Emergency override (auto-expire, dual-approval, INV-DAO-18)

### BSN Items
- BSN-08: Zone backfill after exit — customer migration priority
- BSN-09: CL OS rejection-ack flow for REASSIGNMENT_COMPLETE

### EX Items
- EX-09: Emergency override dual-approval workflow
- EX-14: Continuity mode flag on zone dashboard
- EX-15: Over-cap zone rendering

### Key Invariants
- INV-DAO-15: Allocation does not penalize declines
- INV-DAO-17: Taper is zone-scoped, not CSP-scoped
- INV-DAO-18: Override cannot bypass FPV or create persistent entitlement
- Quality-max allocation is Constitutional (P1 + P7)

### Appendices (included in merged doc)
- Appendix A: Event taxonomy (LOCKED)
- Appendix B: Routing specification — 7-stage deterministic algorithm (LOCKED)
- Appendix C: Reallocation playbooks (pending)
- Appendix D: Degraded mode playbooks (pending)

### Chain Test Coverage
Chain 1 (CSP Recharge): tests 1.1–1.8 (DAS consumes CL events)
Chain 3 (Allocation): tests 3.1–3.9
Chain 6 (CI): test 6.1–6.2 (taper consumption)
Chain 11 (Emergency Override): tests 11.1–11.3

### Blocking Dependencies
None — can start immediately. Appendix C/D are pending but non-blocking for build spec start.

---

## S04 — Quality Service (QS)

**Governing OS:** Quality OS v1.9 LOCKED
**Kubernetes name:** `quality-svc`
**Wave:** 1

### Events Emitted (8)
EVALUATION_CYCLE_CLOSED, QUAL_STATE_COMPLIANT, QUAL_DOMAIN_STATE_CHANGED, TELEMETRY_RELIABILITY_BREACH, COMPLAINT_VOLUME_ANOMALY_FLAG, IN_CYCLE_QUALITY_DRIFT (visibility only), SRS_HEALTHY_WINDOW_CONSUMED (internal), EVALUATION_WINDOW_NOT_EVALUABLE

### Events Consumed (8)
From: CLS (3), SRS (3 — COMPLAINT_RESOLUTION_SIGNAL, SRS_HEALTHY_WINDOW_CONFIRMED, COMPLAINT_RECLASSIFIED_TO_PLATFORM), DAS (1 — DECLINE_PATTERN), CAES (1 — CAEO_ACCESS_STATE_CHANGED for context)

### Parameters
P01–P05, P17–P18 (P17-SS, P17-SR, P17-IQ, P17-CE per domain), P122–P131

### State Machine
4 composite states (COMPLIANT, AT_RISK, NON_COMPLIANT, RECOVERY). 4 independent domain states (COMPLIANT, AT_RISK, NON_COMPLIANT) × 4 domains.

### BDNs
- BDN-QU-01: Telemetry gap → INSUFFICIENT_DATA (3 params, TELEMETRY_RELIABILITY_BREACH, INV-QU-18)
- BDN-QU-02: Mid-window deactivation — participation count, no retroactive invalidation
- BDN-QU-03: SRS_HEALTHY prerequisite + COMPLAINT_VOLUME_ANOMALY_FLAG (visibility only, INV-QU-19)
- BDN-QU-04: 4-domain definition (Installation Integrity, Service Stability, Service Resolution, Complaint Experience)
- BDN-QU-05: NOT_EVALUABLE_ZERO_BASE — Enforcement/Compensation must ignore, P17 must not increment
- BDN-QU-06: Zone-calibrated thresholds (ZC-A/B/C differentiation)
- BDN-QU-07: Simultaneous breach → deterministic collapse, most severe wins
- BDN-SR-03: COMPLAINT_RECLASSIFIED_TO_PLATFORM → forward-effective correction

### BSN Items
- BSN-10: Audit router as telemetry source — hardware dependency
- BSN-14: IN_CYCLE_QUALITY_DRIFT — visibility only, must NOT feed Enforcement or Compensation

### EX Items
- EX-05: **BLOCKING** — Customer rating UX (feeds Complaint Experience domain). No signal source without this.
- EX-17: "Measurement incomplete" for INSUFFICIENT_DATA/ZERO_BASE windows

### Key Invariants
- INV-QUAL-05: No domain blending
- INV-QUAL-06: No retroactive state changes
- INV-QUAL-07: Quality does not act — produces truth only
- INV-QUAL-08: Visibility before consequence (P15)
- INV-QU-19: COMPLAINT_VOLUME_ANOMALY_FLAG must NOT reach Enforcement

### Chain Test Coverage
Chain 4 (Economic Spine): tests 4.1–4.10 (QS emits cycle)
Chain 5 (Complaint): tests 5.1–5.9 (QS consumes SRS signals)

### Blocking Dependencies
**EX-05 (Customer rating UX)** blocks Complaint Experience domain. Build spec can start for 3 of 4 domains. Domain 4 build spec section blocked until EX-05 resolved.

---

## S05 — Enforcement Service (ES)

**Governing OS:** Enforcement OS v1.6 LOCKED
**Kubernetes name:** `enforcement-svc`
**Wave:** 1

### Events Emitted (4)
ENFORCEMENT_POSTURE_UPDATED, CAPABILITY_RESET_TRIGGERED, ES_HEALTHY_CYCLE_CONFIRMED, ENFORCE_TRIGGER_TERMINATION

### Events Consumed (10)
From: QS (4 — EVALUATION_CYCLE_CLOSED, QUAL_DOMAIN_STATE_CHANGED, TELEMETRY_RELIABILITY_BREACH, QUAL_STATE_COMPLIANT), DAS (2 — LOW_CONVERSION_PATTERN_DETECTED, DECLINE_PATTERN), CIS (2 — CI_RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED), ACS (1 — CUSTODY_PATTERN_UPDATED), XS (1 — EXIT_COMPLETED)

### Parameters
P06–P08, P15 (Constitutional — visibility delay), P110, P162–P163

### State Machine
5 postures (ACTIVE, RESTRICTED, SUSPENDED, PRE_EXIT, TERMINATED). Performance track + integrity track.

### BDNs
- BDN-ENF-01: PRE_EXIT requires CI_EXIT_RECOMMENDED (performance track only). B2 integrity bypasses CI. INV-ENF-15.
- BDN-ENF-02: ES_HEALTHY_CYCLE_CONFIRMED — self-proof of health. INV-ENF-16.
- BDN-ENF-03: FPV via EVS — deterministic, no discretion. INV-ENF-17.
- BDN-DA-01: LOW_CONVERSION_PATTERN_DETECTED consumption (pattern signal)
- BDN-QU-03: COMPLAINT_VOLUME_ANOMALY_FLAG explicitly EXCLUDED (INV-ENF-18)

### Reference Documents
- EVS v1.0 (LOCKED) — evidence tiers, threshold rules, FPV determination
- Exclusion Policy v1.0 (LOCKED) — permanent ban rules for VIO-04/VIO-08

### Chain Test Coverage
Chain 4 (Economic Spine): tests 4.1–4.10 (ES consumes QS, emits to CS)
Chain 6 (Enforcement → CI): tests 6.1–6.9
Chain 7 (FPV/Integrity): tests 7.1–7.7

### Blocking Dependencies
None — can start immediately. EVS v1.0 is locked.

---

## S06 — Compensation Service (CS)

**Governing OS:** Compensation OS v1.9 LOCKED
**Kubernetes name:** `compensation-svc`
**Wave:** 2

### Events Emitted (5)
COMP_ENTITLEMENT_UPDATED, COMP_STATE_CHANGED, SETTLEMENT_LOCKED, COMP_INTERVENTION_SUPPORT_CREATED, COMP_STATE_RECOVERY

### Events Consumed (15)
From: CLS (5), ES (2 — ENFORCEMENT_POSTURE_UPDATED, ES_HEALTHY_CYCLE_CONFIRMED), CIS (1 — CI_SUPPORT_DISBURSEMENT_APPROVED), ACS (3 — CUSTODY_CARRY_FEE_ACCRUED, CUSTODY_CONFIRMED, ASSET_LIABILITY_SETTLED), XS (3 — EXIT_INITIATED, EXIT_STAGE_CHANGED, EXIT_COMPLETED), DAS (1)

### Parameters
P09–P14, P16, P16b–P16c, P111, RC-01–RC-07 (Rate Card)

### BDNs
- BDN-SYSTEM-01: CSP recharge scoping — never reads CUSTOMER_RECHARGE events (INV-CS-12)
- BDN-ENF-02: ES health gate — POSTURE_UNVERIFIED does not block settlement (INV-CS-13, consultant fix)

### BSN Items
None specific. But build spec must implement line-item ledger per BDN-PA-02 (CS produces, PS consumes).

### EX Items
- EX-12: Provisional badge on credits until SETTLEMENT_LOCKED

### Chain Test Coverage
Chain 4 (Economic Spine): tests 4.1–4.10 (CS consumes ES, emits to PS)
Chain 6 (CI): test 6.9 (support disbursement)

### Blocking Dependencies
None — can start immediately.

---

## S07 — Payment Service (PS)

**Governing OS:** Payment OS v1.6 LOCKED
**Kubernetes name:** `payments-svc`
**Wave:** 1

### Events Emitted (1)
PAYMENT_EXECUTED

### Events Consumed (4)
From: CS (2 — SETTLEMENT_LOCKED, COMP_ENTITLEMENT_UPDATED), ACS (1 — ASSET_LIABILITY_SETTLED), XS (1 — EXIT_STAGE_CHANGED for S5 tranche)

### Parameters
P158 (PA_SETTLEMENT_RESERVE_MODE — PROVISIONAL in v1)

### State Machine
Three-balance model: WALLET_BALANCE, RESERVED_FOR_SETTLEMENT, AVAILABLE_BALANCE.

### BDNs
- BDN-PA-01: Three-balance model (INV-PS-12/13). Withdrawal gate.
- BDN-PA-02: Line-item ledger — decomposable, immutable (INV-PS-14)
- BDN-ACS-01: ASSET_LIABILITY_SETTLED consumption — write-off satisfies custody gate
- BDN-EX-05: POST_EXIT_RECOVERABLE_DUE — forced S6 at P36 (INV-PS-15)

### BSN Items
- BSN-01: **Blocking** — Payment idempotency. Every transaction needs unique ID.
- BSN-07: Wallet balance at exit — FnF handles positive and negative

### EX Items
- EX-13: Three-balance display
- EX-18: Settlement line-item expandable breakdown

### Chain Test Coverage
Chain 4 (Economic Spine): tests 4.1–4.10 (PS executes settlement)
Chain 8 (Device Lifecycle): tests 8.1–8.7 (PS consumes ACS liability)

### Blocking Dependencies
None — can start immediately.

---

## S08 — Exit Service (XS)

**Governing OS:** Exit OS v1.7 LOCKED
**Kubernetes name:** `exit-svc`
**Wave:** 2

### Events Emitted (9)
EXIT_INITIATED, EXIT_ABORTED, EXIT_STAGE_CHANGED (stage-scoped), EXIT_COMPLETED, REALLOCATION_TIMEOUT_REACHED, CSP_REENTRY_EVALUATED, CSP_REENTRY_APPROVED, CSP_REENTRY_DENIED, SYSTEM_DEACTIVATION

### Events Consumed (9)
From: ES (2 — ENFORCE_TRIGGER_TERMINATION, ENFORCEMENT_POSTURE_UPDATED), CIS (2 — CI_EXIT_RECOMMENDED, CI_TERMINATED_BY_EXIT), ACS (2 — CUSTODY_CONFIRMED, DEVICE_WRITE_OFF_CONFIRMED), DAS (1 — ALLOC_STATE_ROUTING_FAILURE), CCS (2 — ZONE_VIABILITY, COVERAGE_STATE_ALTERNATE_AVAILABLE)

### Parameters
P23–P39, P132–P134, P135 (external read — Capacity OS owned), P170–P172

### State Machine
S0–S6 stages. B1 (voluntary) + B2 (integrity) + B3 (system-initiated) paths. R0/R1/R2 risk overlay.

### BDNs
- BDN-EX-01: B1 abort before S4 (EXIT_ABORTED, T_COOLOFF_ABORT, INV-EX-12)
- BDN-EX-02: Re-entry after S6 (re-entry events, Exclusion Policy, T_COOLOFF_REENTRY)
- BDN-EX-03: Reallocation timeout (P_EX_S3_TIMEOUT, REALLOCATION_TIMEOUT_REACHED)
- BDN-EX-04: U2 max duration (P_U2_MAX_DAYS, ZONE_SUPPLY_EXHAUSTED, reentry_priority)
- BDN-EX-05: S5 forced closure at P36 (POST_EXIT_RECOVERABLE_DUE, exit_financial_status)

### Reference Documents
- EVS v1.0 (B2 integrity path)
- Exclusion Policy v1.0 (re-entry eligibility)

### BSN Items
- BSN-04: Communication retry sequence — PCA retry → alternate channel → 72hr CX escalation

### Chain Test Coverage
Chain 6 (CI→Exit): tests 6.3–6.6
Chain 7 (FPV/Integrity): tests 7.1–7.7
Chain 8 (Device): tests 8.1–8.7
Chain 9 (Exit Full): tests 9.1–9.8
Chain 10 (Re-Entry): tests 10.1–10.5

### Blocking Dependencies
None — can start immediately.

---

## S09 — Asset Custody Service (ACS)

**Governing OS:** Asset Custody OS v1.5 LOCKED
**Kubernetes name:** `custody-svc`
**Wave:** 1

### Events Emitted (13)
CUSTODY_STATE_CHANGED, CUSTODY_CARRY_FEE_ACCRUED, CUSTODY_CONDITION_CLASSIFIED, CUSTODY_CONFIRMED, CUSTODY_PATTERN_UPDATED, DEVICE_ORDER_REQUESTED, DEVICE_ORDER_APPROVED, DEVICE_ORDER_REJECTED, DEVICE_ORDER_DISPATCHED, DEVICE_ORDER_TIMEOUT, DEVICE_WRITE_OFF_TRIGGERED, DEVICE_WRITE_OFF_CONFIRMED, ASSET_LIABILITY_SETTLED

### Events Consumed (4)
From: CLS (1 — CL_DEACTIVATION_INITIATED), XS (3 — EXIT_INITIATED, EXIT_STAGE_CHANGED, EXIT_COMPLETED)

### Parameters
P19–P22, P113, P159 (P_ACO_WRITE_OFF_WINDOW), P160 (P_ACO_MAX_CARRY_CAP), P161 (P_ACO_DEVICE_VALUE)

### State Machine
Device custody lifecycle. Terminal states: RETURNED, LOST, WRITTEN_OFF.

### BDNs
- BDN-ACS-01: Write-off path (WRITTEN_OFF terminal, carry fee cap mandatory, INV-ACO-15/16/17)

### BSN Items
- BSN-02: Device swap flow
- BSN-03: Inspection documentation

### Chain Test Coverage
Chain 8 (Device Lifecycle): tests 8.1–8.7

### Blocking Dependencies
None — can start immediately.

---

## S10 — Capability Intervention Service (CIS)

**Governing OS:** CI OS v1.1 LOCKED
**Kubernetes name:** `intervention-svc`
**Wave:** 2

### Events Emitted (9)
CI_RESET_STARTED, CI_INTERVENTION_PLAN_ASSIGNED, CI_ROUTING_TAPER_ACTIVE, CI_ROUTING_TAPER_LIFTED, CI_SUPPORT_DISBURSEMENT_APPROVED, CI_INTERVENTION_EXTENDED, CI_RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED, CI_TERMINATED_BY_EXIT

### Events Consumed (1)
From: ES (1 — CAPABILITY_RESET_TRIGGERED)

### Parameters
P101–P109 (corrected per SPR v1.8), P136–P137 (relapse memory)

### State Machine
Intervention lifecycle. Terminal states: CI_RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED, CI_TERMINATED_BY_EXIT.

### BDNs
- BDN-CI-01: Zone-scoped taper (zone_ids[], scope_type, INV-CI-07)
- BDN-CI-02: Max relapse (P_CI_MAX_RELAPSES, P_CI_RELAPSE_MEMORY_WINDOW, INV-CI-08)
- BDN-CI-03: Voluntary exit supersedes (CI_TERMINATED_BY_EXIT = neither recovery nor relapse, INV-CI-09)

### BSN Items
- BSN-05: **Blocking** — Lock intervention params at start. Compensation changes mid-intervention don't double-hit.

### Key Invariants
- P101 ≤ P06 (bilateral with Enforcement OS)
- Zone-scoped taper, not CSP-scoped
- CI_TERMINATED_BY_EXIT is clean termination — neither recovery nor relapse

### Chain Test Coverage
Chain 6 (Enforcement → CI): tests 6.1–6.9

### Blocking Dependencies
None — can start immediately.

---

## S11 — Support & Resolution Service (SRS)

**Governing OS:** SR OS v1.1 LOCKED
**Kubernetes name:** `resolution-svc`
**Wave:** 2

### Events Emitted (11)
COMPLAINT_RECEIVED, COMPLAINT_CLASSIFIED, COMPLAINT_TASK_CREATED, COMPLAINT_ESCALATED, COMPLAINT_RESOLVED, COMPLAINT_RESOLUTION_SIGNAL, SRS_HEALTHY_WINDOW_CONFIRMED, COMPLAINT_RECLASSIFIED_TO_PLATFORM, FIRST_RESPONSE_MISSED, TASK_AUTO_REASSIGNED, PLATFORM_TAKEOVER_INITIATED

### Events Consumed (1)
From: CAES (1 — CAEO_ACCESS_STATE_CHANGED)

### Parameters
P89–P100, P153–P157, P155 (P_SR_REOPEN_WINDOW), P173 (P_SR_MAX_HANDOFF_COUNT)

### State Machine
INTAKE → CLASSIFIED → ASSIGNED → (ESCALATED) → RESOLVED → CLOSED / UNRESOLVABLE

### BDNs
- BDN-SR-01: Resolution precedence (P_SR_TIE_WINDOW, INV-SR-19)
- BDN-SR-02: Subtype collapse trade-off (§9.5)
- BDN-SR-03: Router fault reclassification (RECLASSIFIED_TO_PLATFORM, P_SR_RECLASS_WINDOW, INV-SR-20)
- BDN-SR-04: Ticket reopening (lineage_id, is_reopen, reopen_count, P_SR_REOPEN_WINDOW, INV-SR-21)
- BDN-SR-05: Auto-escalation (3 events, 3 timers, P_SR_MAX_HANDOFF_COUNT, INV-SR-22)
- OI-CAEO-02: CAEO_ACCESS_STATE_CHANGED as classification context
- BDN-GLOBAL-01: Inclusive threshold policy

### BSN Items
- BSN-11: Internet ping as resolution verification
- BSN-12: **Blocking** — SR escalation notification cadence (nudge timing, push/SMS)

### EX Items
- EX-03: Router fault reporting with evidence upload

### Key Invariants
- SRS-ESR-01: Enforcement must NOT subscribe to any SRS event. Only path: SRS → QS → ES.
- FIRST_RESPONSE_MISSED = pattern signal, not single-event punishment
- Entity partitioning: partition_key = connection_id (not complaint_id)

### Chain Test Coverage
Chain 5 (Complaint): tests 5.1–5.9

### Blocking Dependencies
None — can start immediately.

---

## S12 — Capacity & Coverage Service (CCS)

**Governing OS:** Capacity & Coverage OS v1.2 LOCKED
**Kubernetes name:** `capacity-svc`
**Wave:** 2

### Events Emitted (20)
ZONE_SUPPLY_PRESSURE, ZONE_REDUNDANCY_PRESSURE, ZONE_REDUNDANCY_CRITICAL, CSP_ZONE_ELIGIBILITY, ZONE_DEFINITION, ZONE_CLASSIFICATION, COVERAGE_STATE_ALTERNATE_AVAILABLE, ZONE_INACTIVE_DECLARED, ZONE_INACTIVE_REVERSED, CAPACITY_BREACH_CRITICAL, ZONE_CAPACITY_DEFICIT_CONFIRMED, ZONE_SUPPLY_RECOVERY_DETECTED, COVERAGE_SHRUNK, COVERAGE_RESTORED, ZONE_SUPPLY_DEFICIT_PERSISTING, CROSS_ZONE_DIRECTIVE, ZONE_VIABILITY, ZONE_CAPACITY_SATURATION, STRUCTURAL_NON_COMPLIANCE, ELIGIBILITY_INCONSISTENCY

### Events Consumed (12)
From: CLS (4), DAS (3 — SINGLE_PROVIDER_CONTINUITY_ACTIVE, ZONE_SUPPLY_DEFICIT_SIGNAL, ALLOC_STATE_ZONE_SUPPLY), XS (3 — EXIT_INITIATED, EXIT_STAGE_CHANGED, EXIT_COMPLETED), ACS (1 — CUSTODY_STATE_CHANGED), ES (1 — ENFORCEMENT_POSTURE_UPDATED)

### Parameters
P55–P73, P135 (CCS owns — ZONE_INACTIVE_PERSISTENCE), P144–P152

### State Machine
Zone states: ACTIVE, SUPPLY_CONSTRAINED, RETIRING, ZONE_INACTIVE, SUSPENDED. CSP-zone eligibility states.

### BDNs
- BDN-CA-01: Zone reclassification — three-layer model (predicted → candidate → effective)
- BDN-CA-02: Over-cap forced stop (P_CAP_BREACH_MAX_DURATION, CAPACITY_BREACH_CRITICAL)
- BDN-CA-03: Concurrent exit coverage (INV-CCO-17), RETIRING bounded (INV-CCO-18)
- BDN-CA-04: Coverage from outcomes — declared vs effective, COVERAGE_SHRUNK/RESTORED (INV-CCO-19)
- BDN-DA-02: ZONE_SUPPLY_DEFICIT consumption from DAS
- BDN-QU-06: Zone calibration (ZC-A/B/C differentiated thresholds)
- DEC-CAP-05: Tier 3 universal guardrails (P_SECOND_CSP_TARGET, P_CONTINUITY_MAX_DURATION)

### BSN Items
- BSN-06: Seasonal buffer in capacity thresholds

### EX Items
- EX-15: Over-cap zone rendering
- EX-16: Declared vs effective coverage display

### Key Invariants
- ZONE_INACTIVE supersedes SUPPLY_CONSTRAINED (precedence rule)
- Confidence gate: HIGH immediate, MEDIUM needs persistence
- P135 owned by CCS, read by Exit OS

### Chain Test Coverage
Chain 3 (Allocation): tests 3.1–3.9
Chain 9 (Exit): test 9.7 (coverage recompute)
Chain 12 (Coverage Correction): test 12.2

### Blocking Dependencies
None — can start immediately.

---

## S13 — Customer Access Entitlement Service (CAES)

**Governing OS:** CAEO v1.0 LOCKED
**Kubernetes name:** `access-entitlement-svc`
**Wave:** 2

### Events Emitted (2)
CAEO_ACCESS_STATE_CHANGED, CUSTOMER_ENTITLEMENT_EXTENDED

### Events Consumed (3)
From: CRV (3 — CUSTOMER_RECHARGE_CONFIRMED, CUSTOMER_RECHARGE_EXPIRED, CUSTOMER_PAYMENT_REVERSED)

### Parameters
P165 (CAEO_GRACE_WINDOW), P166 (CAEO_EXTENSION_THRESHOLD)

### State Machine
3 states: ENABLED, BLOCKED, BLOCKED_BY_SUPPLY. 7 transitions (T1–T7) + T1-edge.

### BDNs
- BDN-SYSTEM-01: Customer recharge governs access entitlement (separate from CSP recharge)
- All 12 CAEO invariants (INV-CAEO-01 through INV-CAEO-12)

### Reference Documents
- CRV-SPEC-01 v1.0 (upstream surface)
- CL OS v1.2 (supply state source — CL_CONNECTION_PAUSED/ACTIVATED)

### EX Items
- EX-06: **BLOCKING** — Captive portal content/UX
- EX-07: Customer app status rendering
- EX-08: Plan end date display on extension

### Key Invariants
- INV-CAEO-02: CSP recharge and customer recharge are separate domains
- INV-CAEO-04: BLOCKED customer on ACTIVE connection does not affect CSP SLA
- INV-CAEO-08/11: Supply-level cut dominates customer-level (concurrent event resolution)
- prior_access_state recorded for BLOCKED_BY_SUPPLY resolution

### Chain Test Coverage
Chain 2 (Customer Access): tests 2.1–2.10

### Blocking Dependencies
**EX-06 (Captive portal UX)** blocks the enforcement lever. Build spec can describe state machine and events. Captive portal integration section blocked until EX-06 resolved.

---

## S14 — Onboarding Service (ONB)

**Governing Spec:** Onboarding Flow Spec (BDN-EX-02) — NOT YET PRODUCED
**Kubernetes name:** `onboarding-svc`
**Wave:** 2

### Events Emitted (3)
CSP_REENTRY_EVALUATED, CSP_REENTRY_APPROVED, CSP_REENTRY_DENIED

### Events Consumed (1)
From: XS (1 — EXIT_COMPLETED)

### Parameters
P133 (EX_COOLOFF_DAYS — consumed from exit metadata)

### BDNs
- BDN-EX-02: Re-entry rules (Exclusion Policy check, identity linkage, liability clearance)

### Reference Documents
- Exclusion Policy v1.0 (permanent bans, identity linkage)
- Exit OS v1.7 (exit metadata for re-entry evaluation)

### Chain Test Coverage
Chain 10 (Re-Entry/Onboarding): tests 10.1–10.5

### Blocking Dependencies
**Onboarding Flow Spec not yet produced (Product owns).** Build spec cannot start until flow spec defines onboarding stages, gates, and UX. Re-entry evaluation logic (Exclusion Policy + identity linkage) is locked and can be specced now. Fresh onboarding flow is the gap.

---

## NS2 — Customer Recharge Validator (CRV) — Named Surface

**Governing Spec:** CRV-SPEC-01 v1.0 LOCKED
**Kubernetes name:** `customer-recharge-validator-svc`

### Events Emitted (3)
CUSTOMER_RECHARGE_CONFIRMED, CUSTOMER_RECHARGE_EXPIRED, CUSTOMER_PAYMENT_REVERSED

### Events Consumed
None (receives from payment gateway)

### Parameters
P167 (CRV_EXPIRY_CHECK_INTERVAL), P168 (CRV_CLOCK_SKEW_TOLERANCE)

### Key Constraints
- Canonicalization only. No business logic. (INV-CRV-01)
- Mutation guard: if business logic ever needed → retire surface, create formal Customer Billing Service
- Mirrors RECHARGE_VALIDATOR architecture

### Chain Test Coverage
Chain 2 (Customer Access): tests 2.1–2.10 (CRV is entry point)

### Blocking Dependencies
None — can start immediately.

---

## Summary: Build Spec Start Readiness

| Service | Can Start? | Blocker |
|---|---|---|
| S01 CLS | ✅ Yes | — |
| S02 RV | ✅ Yes | — |
| S03 DAS | ✅ Yes | Appendix C/D pending but non-blocking |
| S04 QS | ⚠️ Partial | Domain 4 (Complaint Experience) blocked by EX-05 (customer rating UX) |
| S05 ES | ✅ Yes | — |
| S06 CS | ✅ Yes | — |
| S07 PS | ✅ Yes | — |
| S08 XS | ✅ Yes | — |
| S09 ACS | ✅ Yes | — |
| S10 CIS | ✅ Yes | — |
| S11 SRS | ✅ Yes | BSN-12 (notification cadence) needed for build spec but non-blocking for start |
| S12 CCS | ✅ Yes | — |
| S13 CAES | ⚠️ Partial | Captive portal section blocked by EX-06 |
| S14 ONB | ❌ No | Onboarding Flow Spec not produced |
| NS2 CRV | ✅ Yes | — |

**12 of 14 services can start immediately. 2 partially blocked. 1 fully blocked (ONB).**

---

*Per-Service Build Spec Input Checklists | March 20, 2026 | Wiom Internal*
