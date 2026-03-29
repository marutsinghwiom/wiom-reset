# Build Spec & Execution Handoff Register v1.0

**Date:** March 19, 2026
**Purpose:** Consolidated register of everything that must be implemented but is not an OS amendment. These items emerge from BDN decisions, team audit, and ops reality check. They feed into build specs, product specs, and ops tooling.
**Audience:** Engineering, Product, Design, Ops
**Lifecycle:** When a BSN or EX item is consumed into a build spec, mark it with the build spec reference and date. Add to the "Consumed?" column. This document is done when every row has a build spec reference.

**Tracking column:** Each table below includes a "Consumed?" column. Mark Y + build spec reference when consumed. Mark N until then. This turns the register into a live tracking tool.

**Rule:** No item in this register requires a governance decision. All decisions are locked in BDN v2.4. This is pure execution.

---

## Section 1: Build Spec Notes (BSN)

Engineering implements these. No design decision needed. Each is a specific implementation requirement that emerged from audit or BDN decisions.

| BSN | Service | What to Implement | Source | Blocking? | Consumed? |
|---|---|---|---|---|---|
| BSN-01 | PS | Payment idempotency — every transaction needs unique ID, no duplicate execution | Team audit | Yes — PS build spec | N |
| BSN-02 | ACS | Device swap flow — partner reports malfunction → system authorizes → swap → custody update | Team audit | No | N |
| BSN-03 | ACS | Inspection documentation — photo/timestamp at inspection, no disputes | Team audit | No | N |
| BSN-04 | XS | Communication retry sequence — PCA retry → alternate channel → 72hr CX escalation | Team audit | No | N |
| BSN-05 | CIS | Lock intervention params at start — compensation changes mid-intervention don't double-hit | Team audit | Yes — CIS build spec | N |
| BSN-06 | CCS | Seasonal buffer in capacity thresholds — accommodate mild seasonal demand variation | Team audit | No | N |
| BSN-07 | PS | Wallet balance at exit — FnF handles both positive (pay out) and negative (recover) | Team audit | Yes — PS build spec | N |
| BSN-08 | DAS | Zone backfill after exit — customer migration priority, not zone filling | Team audit | No | N |
| BSN-09 | DAS/CLS | CL OS rejection-ack flow for REASSIGNMENT_COMPLETE | Team audit | No | N |
| BSN-10 | QS | Audit router as quality telemetry source — hardware dependency, build spec must account for this | Team audit | Yes — QS build spec | N |
| BSN-11 | SRS | Internet ping as ticket resolution verification — objective confirmation, not just ticket closure | Team audit | No | N |
| BSN-12 | SRS | SR escalation notification cadence — nudge timing, push/SMS, retry sequence. UX design, not OS governance. Must implement alongside BDN-SR-05 timers. | BDN-SR-05 | Yes — SRS build spec | N |
| BSN-13 | Product/CRM | Pre-request REQUEST_INTENT_ID (or BOOKING_ID) — lightweight funnel identity outside CL OS. Links to CONNECTION_ID on CONNECTION_REQUEST. Solves funnel visibility, drop-off tracking, campaign attribution. | DEC-CL-16 | No — product layer | N |
| BSN-14 | QS/CSP App | Intra-cycle health signals (IN_CYCLE_QUALITY_DRIFT) — visibility only. **Must NOT feed Enforcement or Compensation.** Read-only CSP app warnings/guidance. | DEC-QS-03 | No | N |
| BSN-15 | CSP App | Explainable outcome cards for every state change — what changed, why (category-level), since when. No formula exposure. | DEC-VIS-06 | No | N |

---

## Section 2: Execution-Layer Items (EX)

Product/design/ops owns these. Each is a UX, tooling, or operational process requirement that an OS decision depends on or references.

### CSP App

| EX | What to Build | Source BDN | Blocking? | Consumed? |
|---|---|---|---|---|
| EX-01 | Structured failure reporting — code selection UI for install failure sub-reasons (CSP_NO_SHOW, COVERAGE_NOT_FEASIBLE, etc.). No free text in OS path. | BDN-CL-02 | Yes — D&A + Capacity consume sub-reasons | N |
| EX-03 | Router fault reporting with evidence — diagnostics upload, geotagged photos tied to device/connection ID | BDN-SR-03 | Yes — reclassification requires evidence | N |
| EX-04 | Change notice UI — in-app banner + inbox for SYSTEM_CHANGE_NOTICE. Acknowledgment capture. Last 30 days visible. | BDN-VIS-01 | Yes — change protocol requires delivery surface | N |
| EX-05 | Customer rating UX — post-resolution or periodic rating. Feeds CUSTOMER_RATING_SUBMITTED event for COMPLAINT_EXPERIENCE domain. | BDN-QU-04 | **Yes — blocking.** No signal source for 4th Quality domain without this. | N |

### Customer App

| EX | What to Build | Source BDN | Blocking? | Consumed? |
|---|---|---|---|---|
| EX-06 | Captive portal content/UX — Hindi-primary, budget Android. Recharge prompt when BLOCKED. "Jitne din recharge, utne din Net" comprehension standard. | OI-CAEO-04/05 | **Yes — blocking.** CAEO core lever requires captive portal. | N |
| EX-07 | Status rendering — ENABLED ("service active"), BLOCKED ("recharge needed"), BLOCKED_BY_SUPPLY ("service interrupted"). Clear, distinct messaging. | OI-CAEO-05 | Yes — customer app must consume CAEO state | N |
| EX-08 | Updated plan end date display on entitlement extension (CUSTOMER_ENTITLEMENT_EXTENDED) | CAEO T7 | No | N |

### RMS / Visibility Dashboards

| EX | What to Build | Source BDN | Blocking? | Consumed? |
|---|---|---|---|---|
| EX-12 | Provisional badge on credits until SETTLEMENT_LOCKED — "Earnings updating..." badge, remove after lock | BDN-CO-03 | No | N |
| EX-13 | Three-balance display — wallet_balance, reserved_for_settlement, available_balance. Provisional/Committed badges. | BDN-PA-01 | No | N |
| EX-14 | Continuity mode flag on zone dashboard — "single provider zone," "continuity mode active," capacity risk | BDN-DA-02 | No | N |
| EX-15 | Over-cap zone rendering — temporary above cap, reason (continuity reassignment), not displayed as healthy | BDN-CA-02 | No | N |
| EX-16 | Declared vs effective coverage per CSP — show shrink reasons, no silent shrink | BDN-CA-04 | No | N |
| EX-17 | "Measurement incomplete" for INSUFFICIENT_DATA and NOT_EVALUABLE_ZERO_BASE windows | BDN-QU-01, BDN-QU-05 | No | N |
| EX-18 | Settlement line-item expandable breakdown — per connection, per component, with source event references | BDN-PA-02 | No | N |

### Ops Tooling

| EX | What to Build | Source BDN | Blocking? | Consumed? |
|---|---|---|---|---|
| EX-09 | Emergency override dual-approval workflow — Founder + Ops head. Scope validation. Auto-expiry enforcement. | BDN-DA-04 | Yes — EO mechanism requires approval tooling | N |

### Product Decisions

| EX | What to Define | Source BDN | Blocking? | Consumed? |
|---|---|---|---|---|
| EX-11 | Subzone/cluster geographic primitive — **RESOLVED: existing infra.** Cold start uses CSP-declared coverage polygon. Post-install uses system-derived clusters from actual install addresses. BDN-CA-04 dual model maps directly. No new definition needed. | BDN-CA-04 | ~~**Yes — blocking.**~~ **Resolved — not blocking.** | N |

---

## Section 3: Blocking Dependencies (Critical Path)

These execution items block OS features. Must be resolved before or during build spec production.

| Priority | Item | Blocks | Owner |
|---|---|---|---|
| **P0** | EX-06: Captive portal UX | CAEO core lever — no captive portal, no CAEO enforcement | Product + Tech |
| **P0** | EX-05: Customer rating UX | BDN-QU-04 COMPLAINT_EXPERIENCE domain — no signal source | Product |
| ~~**P0**~~ | ~~EX-11: Subzone primitive definition~~ | ~~BDN-CA-04 coverage scoring~~ | **RESOLVED — existing infra (coverage polygon + install clustering)** |
| **P1** | EX-01: Structured failure reporting | BDN-CL-02 + BDN-DA-01 + BDN-CA-04 — sub-reason signals | Product + Design |
| **P1** | EX-03: Router fault evidence reporting | BDN-SR-03 reclassification — no evidence, no reclassification | Product + Design |
| **P1** | EX-04: Change notice UI | BDN-VIS-01 — no delivery surface for change protocol | Product + Design |
| **P1** | EX-09: Emergency override approval workflow | BDN-DA-04 — no approval mechanism | Ops + Engineering |
| **P2** | BSN-01: Payment idempotency | PS build spec integrity | Engineering |
| **P2** | BSN-10: Audit router as telemetry source | QS build spec — hardware dependency | Engineering + Infra |
| **P2** | BSN-12: SR escalation notification cadence | BDN-SR-05 implementation | Product + Engineering |

---

## Section 4: V2 Deferred Items

Principles locked in v1. Implementation deferred. Each has an explicit trigger. Reviewed quarterly.

| ID | Item | Timeline Trigger | Source |
|---|---|---|---|
| V2-01 | Complaint suppression detection + calibration | **Sep 2026** (6 months baseline) | BDN-QU-03 |
| V2-02 | Zone-level SRS health proof | **Zone count > 50** | BDN-QU-03 |
| V2-03 | ML zone reclassification | **CSP count > 500** | BDN-CA-01 |
| V2-04 | Self-acquired connection model | **Business model change only** | BDN-CO-02 |
| V2-05 | STRICT settlement reserve mode | **Monthly withdrawal > ₹10L** | BDN-PA-01 |
| V2-07 | SR misclassification feedback | **Dec 2026** (analytics pipeline) | LF-B4-02 |
| V2-08 | Exogenous downtime classification | **Cross-CSP correlation infra ready** | BDN-QU-06 |
| V2-09 | Direct-to-partner complaint capture | **After V2-07 analytics pipeline** | SC-OPS-04 |
| V2-10 | Mid-cycle risk gating (temporary routing taper) | **When P01 cycle proves too long** | DEC-QS-03 |

**Tracking rule:** Reviewed quarterly or when trigger fires. No silent drops — explicitly promote to roadmap or retire with documented reason.

---

## Section 5: Committed Documents Not Yet Produced

| Document | Owner | Blocks | Status |
|---|---|---|---|
| EVS v1.0 (Enforcement Verification Standard) | Satyam (rules), Product (implementation) | ES build spec (FPV path), XS build spec (B2 path) | ✅ Produced — pending final lock |
| CSP Onboarding Flow Spec (re-entry gate) | Product | Onboarding service build spec | Not started |
| Exclusion policy (integrity ban rules) | Satyam | BDN-EX-02 re-entry governance | ✅ Produced — pending final lock |
| Captive portal enforcement mechanism spec | SD / Tech | OI-CAEO-04 — CAEO core lever | Not started |

---

## How to Use This Document

**Engineering:** Start with Section 1 (BSN). Each note maps to a specific service build spec. Check the "Blocking?" column — resolve blockers first.

**Product/Design:** Start with Section 2 (EX). Focus on Section 3 (blocking dependencies) — P0 items must be defined before build specs can lock for those services.

**Ops:** EX-09 (emergency override workflow) is your item. Also review Section 5 — EVS and exclusion policy need your input.

**Everyone:** Section 4 (V2) is not your problem now. It's tracked for future. Don't build for it. Don't design for it. Just don't block it.

**Lifecycle:** When a BSN or EX item is consumed into a build spec, mark it with the build spec reference and date. This document is done when every row has a build spec reference.

---

*Build Spec & Execution Handoff Register v1.0 | March 19, 2026*
