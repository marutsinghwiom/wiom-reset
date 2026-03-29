# Chain Integration Test Spec v2.0 (Comprehensive)

**Date:** March 20, 2026
**Supersedes:** Chain Integration Test Spec v1.0
**Purpose:** Exhaustive cross-service integration test cases. Every chain. Every edge case. Every boundary. Every invariant that spans services. Zero gaps.
**Environment:** Docker-compose with all 14 services + 2 surfaces. Testcontainers for databases. Real HTTP routing.
**Pass criteria:** Every test case must produce the exact expected outcome. Any single failure blocks release.

---

## Test Infrastructure

```
docker-compose:
  - PostgreSQL (per-service databases)
  - Redis (routing registry + routing entries for 118 events)
  - 14 services + 2 named surfaces
  - Test harness (injects events, queries state, asserts outcomes)
```

**Rules:**
- Each test case is independent. Full database reset between tests.
- Deterministic. Run 100 times → same result 100 times.
- Timeout = 30 seconds per chain propagation unless stated otherwise.
- Every chain test is run twice with same inputs — second run must produce no additional state changes (idempotency).
- Tests across chains can run in parallel. Tests within a chain run in declared order.

---

## Chain Index (12 chains, 87 test cases)

| # | Chain | Services | Test Cases |
|---|---|---|---|
| 1 | CSP Recharge Lifecycle | RV → CLS → CCS + QS + CS | 8 |
| 2 | Customer Access Lifecycle | CRV → CAES → SRS + Visibility | 10 |
| 3 | Connection Allocation | CLS → DAS → CCS | 9 |
| 4 | Economic Spine | QS → ES → CS → PS | 10 |
| 5 | Complaint Resolution | SRS → QS → (feeds Chain 4) | 9 |
| 6 | Enforcement → CI → Exit | ES → CIS → XS | 9 |
| 7 | FPV / Integrity Exit | Detection → EVS → B2 Exit | 7 |
| 8 | Device Lifecycle | XS → ACS → PS | 7 |
| 9 | Exit Lifecycle (Full) | XS → CLS + DAS + CS + ACS + CCS + ONB | 8 |
| 10 | Re-Entry / Onboarding | EXIT_COMPLETED → ONB → Exclusion Policy | 5 |
| 11 | Emergency Override | Ops → DAS → auto-expiry | 3 |
| 12 | Change Communication + Coverage Correction | SPR → Visibility + CCS → DAS | 2 |

---

## Chain 1: CSP Recharge Lifecycle

**Path:** ISP → RECHARGE_VALIDATOR → CLS (PAUSED ↔ ACTIVE) → CCS + QS + CS
**Why critical:** Everything starts here. No CSP recharge → connection pauses → quality stops → no earnings.

### Test 1.1: Happy Path — CSP Recharges, Connection Activates

| Step | Expected |
|---|---|
| ISP confirms 30-day recharge → RV validates | RV emits RECHARGE_CONFIRMED |
| CLS consumes | CLS: PAUSED → ACTIVE (T5). Emits CL_CONNECTION_ACTIVATED (activation_source=RESUME) |
| CCS consumes | Active count +1 for zone |
| QS consumes | Quality measurement resumes for this connection |
| CS consumes | Recharge eligibility restored, base payout eligible |

**Assert:** Full chain completes. Connection is ACTIVE. Quality measuring. Compensation counting.

### Test 1.2: CSP Recharge Expires

| Precondition | Connection ACTIVE with valid recharge |
|---|---|
| Trigger | RV emits RECHARGE_EXPIRED |
| **Assert** | CLS: ACTIVE → PAUSED (T4). CCS active count -1. QS measurement stops. CS: recharge eligibility suspended. CAEO: if customer entitlement still valid → ENABLED → BLOCKED_BY_SUPPLY (supply loss). |

### Test 1.3: Dual-Channel Detection — Telemetry

| Precondition | Connection PAUSED. Audit router detects active traffic (ISP reactivated but CSP didn't confirm via app). |
|---|---|
| Trigger | Telemetry channel fires → RV validates with ISP → RECHARGE_CONFIRMED (detection_source=TELEMETRY) |
| **Assert** | Same as 1.1. detection_source=TELEMETRY on payload. Connection resumes. |

### Test 1.4: Triple Gate Idempotency — Duplicate Recharge in Same Window

| Precondition | Connection just activated via RECHARGE_CONFIRMED. 30-day window open. |
|---|---|
| Trigger | Second RECHARGE_CONFIRMED arrives (same window) |
| **Assert** | Rejected by RV triple gate. Gate (b) fails: previous recharge hasn't expired. No state change. No double credit. (BDN-CL-01, INV-CLO-15) |

### Test 1.5: Mid-Period ISP Glitch on PAUSED Connection

| Precondition | Connection PAUSED. Recharge expired. ISP has momentary connectivity. |
|---|---|
| Trigger | Telemetry detects brief traffic |
| **Assert** | RV gate (b) fails: recharge_expiry_timestamp < now is false (no new recharge). No RECHARGE_CONFIRMED emitted. No false resume. |

### Test 1.6: Duplicate RECHARGE_EXPIRED

| Precondition | Connection already PAUSED from previous RECHARGE_EXPIRED |
|---|---|
| Trigger | Duplicate RECHARGE_EXPIRED arrives |
| **Assert** | CLS: idempotent no-op. Already PAUSED. Logged and discarded. No double decrement in CCS. |

### Test 1.7: Recharge Confirmed on ACTIVE Connection (Not PAUSED)

| Precondition | Connection ACTIVE. Recharge not yet expired. New recharge arrives early. |
|---|---|
| Trigger | RECHARGE_CONFIRMED |
| **Assert** | RV triple gate: gate (a) fails — connection is not PAUSED. Depending on implementation: either rejected (strict) or logged as renewal (if within allowed overlap). Build spec must define behavior. |

### Test 1.8: CSP Recharge Does NOT Affect Customer Access

| Precondition | Connection ACTIVE. CAEO = BLOCKED (customer hasn't recharged). |
|---|---|
| Trigger | RECHARGE_CONFIRMED (CSP recharge) |
| **Assert** | CLS resumes (PAUSED → ACTIVE if was paused). But CAEO remains BLOCKED — CSP recharge does not change customer access state. CUSTOMER_RECHARGE_CONFIRMED is a separate event from a separate surface. (BDN-SYSTEM-01, INV-CAEO-02) |

---

## Chain 2: Customer Access Lifecycle

**Path:** Payment Gateway → CRV → CAES → SRS + Visibility

### Test 2.1: Customer Recharges on Active Connection

| Precondition | Connection ACTIVE. CAEO = BLOCKED. |
|---|---|
| Trigger | CUSTOMER_RECHARGE_CONFIRMED from CRV |
| **Assert** | CAEO: BLOCKED → ENABLED. CAEO_ACCESS_STATE_CHANGED emitted (transition_id=T3). Captive portal release intent. |

### Test 2.2: Customer Recharge Expires

| Precondition | Connection ACTIVE. CAEO = ENABLED. |
|---|---|
| Trigger | CUSTOMER_RECHARGE_EXPIRED from CRV |
| **Assert** | CAEO: ENABLED → BLOCKED. Grace window (P_CAEO_GRACE_WINDOW, default 0) applied. Captive portal block intent. |

### Test 2.3: Grace Window — Customer Recharges During Grace

| Precondition | P_CAEO_GRACE_WINDOW = 300 seconds. Entitlement just expired. |
|---|---|
| Trigger | CUSTOMER_RECHARGE_CONFIRMED arrives within 300s of expiry |
| **Assert** | T2 never completes. T3 fires. CAEO stays/returns to ENABLED. No captive portal flash. |

### Test 2.4: Supply Loss While Entitled

| Precondition | CAEO = ENABLED. |
|---|---|
| Trigger | CL_CONNECTION_PAUSED (CSP recharge expired) |
| **Assert** | CAEO: ENABLED → BLOCKED_BY_SUPPLY (T4). Customer sees "service interrupted" NOT "recharge needed." Entitlement clock continues. Supply disruption counter starts. prior_access_state = ENABLED recorded. |

### Test 2.5: Supply Loss While NOT Entitled

| Precondition | CAEO = BLOCKED (customer hasn't recharged). |
|---|---|
| Trigger | CL_CONNECTION_PAUSED |
| **Assert** | CAEO: BLOCKED → BLOCKED_BY_SUPPLY (T4). prior_access_state = BLOCKED. On supply restore → resolves back to BLOCKED (not ENABLED). |

### Test 2.6: Supply Restores — Entitlement Valid → ENABLED

| Precondition | CAEO = BLOCKED_BY_SUPPLY. Customer entitlement still valid. |
|---|---|
| Trigger | CL_CONNECTION_ACTIVATED (supply restored) |
| **Assert** | CAEO: BLOCKED_BY_SUPPLY → ENABLED (T5a). Disruption duration accumulated. Captive portal released. |

### Test 2.7: Supply Restores — Entitlement Expired + Extension Threshold Met

| Precondition | CAEO = BLOCKED_BY_SUPPLY. Entitlement expired during outage. cumulative_supply_disruption ≥ P_CAEO_EXTENSION_THRESHOLD. |
|---|---|
| Trigger | CL_CONNECTION_ACTIVATED |
| **Assert** | T7 fires first. Extension applied. new_entitlement_end = old + disruption. CUSTOMER_ENTITLEMENT_EXTENDED emitted. Cumulative resets to 0. CAEO resolves to ENABLED (not BLOCKED). |

### Test 2.8: Supply Restores — Entitlement Expired + Extension Threshold NOT Met

| Precondition | Same as 2.7 but cumulative < threshold |
|---|---|
| **Assert** | No extension. CAEO: BLOCKED_BY_SUPPLY → BLOCKED (T5b). Captive portal activates. |

### Test 2.9: Payment Reversal

| Precondition | CAEO = ENABLED. |
|---|---|
| Trigger | CUSTOMER_PAYMENT_REVERSED from CRV |
| **Assert** | CAEO: ENABLED → BLOCKED (T6). Immediate. Captive portal activates. |

### Test 2.10: Concurrent Events — Supply Loss + Recharge Expiry Simultaneous

| Trigger | CL_CONNECTION_PAUSED and CUSTOMER_RECHARGE_EXPIRED arrive in same processing window |
|---|---|
| **Assert** | CAEO resolves to BLOCKED_BY_SUPPLY (supply dominates per INV-CAEO-08/11). Resolved from current CL truth after applying full event set. Not arrival-order dependent. Run 10 times → same result. |

---

## Chain 3: Connection Allocation

**Path:** Customer request → DAS allocates → CLS activates → CCS tracks

### Test 3.1: Normal Allocation + Install

| Step | Expected |
|---|---|
| CONNECTION_REQUESTED | DAS routes, selects CSP based on quality-max (BDN-DA-04) |
| ALLOCATION_ACCEPTED | CLS: REQUESTED → PENDING_INSTALL |
| INSTALLATION_CONFIRMED | CLS: PENDING_INSTALL → ACTIVE |
| CL_CONNECTION_ACTIVATED | CCS zone active count +1 |

### Test 3.2: CSP at P46 Cap

| Precondition | CSP at P46 cap in zone Z1. Other eligible CSPs exist. |
|---|---|
| **Assert** | DAS skips capped CSP. Routes to next eligible. |

### Test 3.3: All CSPs at Cap in Zone

| Precondition | All CSPs at P46 in zone. |
|---|---|
| **Assert** | No allocation. ZONE_SUPPLY_DEFICIT_SIGNAL emitted. Connection enters queue. |

### Test 3.4: Single-CSP Zone — Continuity Mode

| Precondition | Zone has 1 CSP. CSP enters RESTRICTED. |
|---|---|
| **Assert** | SINGLE_PROVIDER_CONTINUITY_ACTIVE emitted. Allocation at reduced cap (P_DA_CONTINUITY_CAP_RATIO). ZONE_SUPPLY_DEFICIT_SIGNAL to CCS. |

### Test 3.5: Continuity Mode — Safety Kill (SUSPENDED/FPV)

| Precondition | Continuity mode active. CSP escalates to SUSPENDED. |
|---|---|
| **Assert** | Continuity terminated. Allocation = zero. Service vacuum accepted. |

### Test 3.6: Reallocation with Two-Level Throttle

| Precondition | CSP exits. 100 connections need reallocation. P_DA_REALLOC_BATCH_PER_CSP=10, P_DA_REALLOC_BATCH_PER_ZONE=15. 2 receiving CSPs. |
|---|---|
| **Assert** | Cycle 1: max 15 reallocated (zone cap governs). Remainder queued. New demand deprioritized. |

### Test 3.7: Reallocation Priority Over New Demand

| Precondition | Reallocation queue has 20 connections. New demand queue has 10 connections. |
|---|---|
| **Assert** | Reallocation drains first. New demand waits. After reallocation complete → new demand processes. |

### Test 3.8: Concurrent Exits — Coverage Blindspot

| Precondition | Zone: 3 CSPs. CSP-A and CSP-B both enter exit (S1-S5). |
|---|---|
| **Assert** | COVERAGE_STATE excludes both. Only CSP-C counted as available. Neither A nor B counts as alternate for the other. (BDN-CA-03) |

### Test 3.9: U2 Max Duration → Zone Supply Exhausted → Customer Re-Entry

| Step | Expected |
|---|---|
| All CSPs exit zone. Connections enter U2. | Connections in limbo |
| P_U2_MAX_DAYS elapses | CLS auto-deactivates with reason=ZONE_SUPPLY_EXHAUSTED |
| New CSP onboards in zone later | ZONE_INACTIVE_REVERSED |
| D&A routes new demand | Previously-deactivated customers get HIGH reentry_priority. Reconnected before new demand. (BDN-EX-04) |

**Assert:** Full U2 → deactivation → recovery → re-entry priority chain works end-to-end.

---

## Chain 4: Economic Spine

**Path:** QS → ES → CS → PS

### Test 4.1: Happy Path — COMPLIANT CSP, Full Bonus

| Step | Expected |
|---|---|
| QS emits EVALUATION_CYCLE_CLOSED (all 4 domains COMPLIANT) | ES computes posture = FULL |
| ES emits ENFORCEMENT_POSTURE_UPDATED | CS computes base + bonus |
| CS emits SETTLEMENT_LOCKED | PS settles |

**Assert:** settlement_amount = (recharge_count × base) + (recharge_count × tier_bonus). Line-item breakdown in SETTLEMENT_LOCKED payload. All line items FINAL.

### Test 4.2: NON_COMPLIANT in One Domain — Bonus Paused

| Precondition | NON_COMPLIANT in Service Stability. COMPLIANT in other 3. |
|---|---|
| **Assert** | ES posture = COMP_STATE_BONUS_PAUSED. CS: base computed, bonus = 0. PS: settlement = base only. |

### Test 4.3: Simultaneous Domain Breaches — Deterministic Collapse

| Precondition | NON_COMPLIANT in Service Stability + AT_RISK in Installation Integrity. Same cycle. |
|---|---|
| **Assert** | ES collapses to single posture. Most severe wins (NON_COMPLIANT > AT_RISK). No order-of-arrival dependence. Run 10 times → same result. (BDN-QU-07) |

### Test 4.4: RESTRICTED Posture — Payout Frozen

| Precondition | CSP in RESTRICTED enforcement posture. |
|---|---|
| **Assert** | CS: COMP_STATE_PAYOUT_FROZEN. Entitlement records exist (base + bonus computed) but payout = 0. Records archived. PS: no settlement. |

### Test 4.5: ES Down During Cycle — POSTURE_UNVERIFIED

| Precondition | ES service stopped. |
|---|---|
| Trigger | QS emits EVALUATION_CYCLE_CLOSED |
| **Assert** | CS does not receive posture update. CS flags POSTURE_UNVERIFIED. SETTLEMENT_LOCKED proceeds with flag (does not wait — per Comp OS v1.9 micro-fix). posture_verification_status = UNVERIFIED on settlement. When ES restarts → forward correction next cycle. |

### Test 4.6: Duplicate EVALUATION_CYCLE_CLOSED

| Trigger | Same event delivered twice (same event_id) |
|---|---|
| **Assert** | ES: idempotent no-op. No double posture update. No double entitlement. No double settlement. |

### Test 4.7: NOT_EVALUABLE_ZERO_BASE

| Precondition | CSP has 0 active connections. QS emits with quality_output = NOT_EVALUABLE_ZERO_BASE. |
|---|---|
| **Assert** | ES: ignores. No posture change. No pattern progression. CS: ignores. No bonus impact. P17 counters do NOT increment. (BDN-QU-05) |

### Test 4.8: INSUFFICIENT_DATA (Telemetry Gap)

| Precondition | Telemetry coverage < P_QU_TELEMETRY_MIN_COVERAGE. QS emits TELEMETRY_RELIABILITY_BREACH + window output = INSUFFICIENT_DATA. |
|---|---|
| **Assert** | ES: ignores window. No posture change. CS: ignores window. Same as 4.7 but different root cause. |

### Test 4.9: ES Health Proof — ES_HEALTHY_CYCLE_CONFIRMED

| Precondition | ES is healthy. Cycle processes normally. |
|---|---|
| **Assert** | ES emits ES_HEALTHY_CYCLE_CONFIRMED. CS consumes → applies posture-dependent economics normally. No POSTURE_UNVERIFIED flag. |

### Test 4.10: Settlement Line-Item Decomposability

| Precondition | Normal cycle with base + bonus + carry fee deduction + deposit offset. |
|---|---|
| **Assert** | SETTLEMENT_LOCKED payload contains line-item array. Each item: line_item_id, component_type, amount, connection_id, source_event ref. Sum of line items = settlement total. All items marked FINAL. (BDN-PA-02) |

---

## Chain 5: Complaint Resolution

**Path:** Customer complaint → SRS → QS → (feeds Chain 4)

### Test 5.1: Normal — Resolved Within SLA

| Step | Expected |
|---|---|
| COMPLAINT_RECEIVED → CLASSIFIED (SERVICE_ISSUE) → ASSIGNED to CSP | Normal flow |
| CSP resolves → telemetry confirms (SYSTEM_VERIFIED) | RESOLVED |
| COMPLAINT_RESOLUTION_SIGNAL → QS | resolution_outcome=RESOLVED, within_sla=true |

### Test 5.2: CSP Non-Responsive → Auto-Reassign

| Step | Expected |
|---|---|
| ASSIGNED to CSP. Timer starts. | P_SR_RESPONSE_WINDOW = 20 min |
| No logged action from CSP within 20 min | FIRST_RESPONSE_MISSED emitted |
| P_SR_ESCALATION_WINDOW elapses (20 min more) | TASK_AUTO_REASSIGNED to next CSP |
| Next CSP resolves | Normal resolution flow |

**Assert:** Original CSP keeps FIRST_RESPONSE_MISSED permanently. New CSP gets fresh response SLA. Original miss feeds Quality + Enforcement as pattern signal (not single-event punishment).

### Test 5.3: Max Handoff Reached → Platform Takeover

| Precondition | P_SR_MAX_HANDOFF_COUNT = 2. Three CSPs in zone. |
|---|---|
| Trigger | CSP-1 non-responsive → reassign to CSP-2 → non-responsive → reassign limit hit |
| **Assert** | PLATFORM_TAKEOVER_INITIATED. No further CSP reassignment. Platform executor handles. |

### Test 5.4: Router Fault → Reclassification

| Step | Expected |
|---|---|
| Complaint classified SERVICE_ISSUE, assigned to CSP | Normal flow |
| CSP diagnoses router fault, submits evidence | System confirms |
| Within P_SR_RECLASS_WINDOW | COMPLAINT_RECLASSIFIED_TO_PLATFORM |

**Assert:** CSP task closes as DIAGNOSED_NOT_CSP. Platform task opens. QS: same-window → remove from CSP count; window closed → credit next window (forward-effective). Reclassification rate per CSP tracked (gaming signal).

### Test 5.5: Reclassification Outside Window — Rejected

| Same as 5.4 but P_SR_RECLASS_WINDOW has expired |
|---|
| **Assert** | Reclassification rejected. Attribution final and immutable. (INV-SR-20) |

### Test 5.6: Reopen Within Window — Same Lineage

| Step | Expected |
|---|---|
| Complaint resolved. COMPLAINT_RESOLUTION_SIGNAL emitted. | Normal |
| Customer reports same issue within P_SR_REOPEN_WINDOW (24h). Same connection_id + same primary_class. | Reopen detected |

**Assert:** lineage_id populated. is_reopen = true. reopen_count incremented. No new SLA clock. Quality receives reopen as repeat failure signal.

### Test 5.7: Reopen Outside Window — New Complaint

| Same as 5.6 but after P_SR_REOPEN_WINDOW |
|---|
| **Assert** | New complaint. New SLA clock. lineage_id = null. Independent record. |

### Test 5.8: CAEO Context — BLOCKED Customer Complains

| Precondition | CAEO = BLOCKED. Customer reports "no internet." |
|---|---|
| **Assert** | SRS receives CAEO_ACCESS_STATE_CHANGED = BLOCKED. Classification context = recharge-domain. CSP NOT penalized. (INV-CAEO-04) |

### Test 5.9: COMPLAINT_VOLUME_ANOMALY_FLAG Firewall

| Precondition | CSP has 0 complaints where historically > 0. QS emits COMPLAINT_VOLUME_ANOMALY_FLAG. |
|---|---|
| **Assert** | Flag reaches Visibility/RMS only. Does NOT reach ES. Does NOT affect enforcement posture. Does NOT affect compensation. (INV-QU-19, INV-ENF-18). Verify: ES processed_events table has zero entries for this event type. |

---

## Chain 6: Enforcement → CI → Exit

**Path:** ES → CIS → recovery or exit → XS

### Test 6.1: CI Recovery — Happy Path

| Step | Expected |
|---|---|
| ES: CAPABILITY_RESET_TRIGGERED | CIS starts intervention |
| CIS: CI_RESET_STARTED | DAS informed |
| CIS: CI_ROUTING_TAPER_ACTIVE (zone_ids=[Z1]) | DAS reduces allocation in Z1 ONLY |
| CSP recovers | CIS detects |
| CIS: CI_RECOVERY_CONFIRMED | ES clears. Taper lifted. |

**Assert:** Taper applied ONLY to Z1. Other zones unaffected (BDN-CI-01). After recovery: full allocation restored everywhere.

### Test 6.2: Zone-Scoped Taper — Other Zones Unaffected

| Precondition | CSP serves Z1, Z2, Z3. Degraded in Z1 only. |
|---|---|
| Trigger | CI_ROUTING_TAPER_ACTIVE (zone_ids=[Z1]) |
| **Assert** | DAS allocation in Z2, Z3 unchanged. Only Z1 reduced. Verify by injecting demand in Z2 → CSP still receives allocation. |

### Test 6.3: Relapse → Max Relapse → Exit Recommended

| Step | Expected |
|---|---|
| CI cycle 1: degrade → intervene → recover → relapse | relapse_count = 1 |
| CI cycle 2: intervene → recover → relapse | relapse_count = 2 = P_CI_MAX_RELAPSES |
| CIS: CI_EXIT_RECOMMENDED | ES receives |
| ES transitions to PRE_EXIT | Requires CI_EXIT_RECOMMENDED (BDN-ENF-01) |

**Assert:** Exit recommended after exactly P_CI_MAX_RELAPSES. Not before. PRE_EXIT gate satisfied.

### Test 6.4: Relapse Memory Window Expiry → Counter Reset

| Precondition | CSP had 1 relapse. P_CI_RELAPSE_MEMORY_WINDOW elapses without another relapse. |
|---|---|
| **Assert** | relapse_count resets to 0. CSP gets clean slate. Next degradation starts fresh CI cycle. |

### Test 6.5: Voluntary Exit During CI

| Precondition | CI intervention active. Taper applied. Support disbursed. |
|---|---|
| Trigger | CSP initiates B1 exit |
| **Assert** | CI_TERMINATED_BY_EXIT emitted. Taper lifted immediately. No clawback. Exit proceeds through B1. CI_TERMINATED_BY_EXIT counts as neither recovery nor relapse (BDN-CI-03). |

### Test 6.6: B2 Integrity Exit Bypasses CI Entirely

| Precondition | CSP has active CI intervention. |
|---|---|
| Trigger | FPV_CONFIRMED via EVS |
| **Assert** | B2 exit triggered directly. CI NOT consulted. CI_EXIT_RECOMMENDED NOT required. PRE_EXIT CI gate applies to performance track only (BDN-ENF-01 scope). CI intervention terminated as side effect. |

### Test 6.7: P101 ≤ E02 Invariant — CI Must Trigger Before Exit

| Precondition | CSP is degrading. P101 (CI threshold) = 3 cycles. E02 (exit threshold) = 5 cycles. |
|---|---|
| **Assert** | CI triggers at cycle 3. Exit becomes possible only at cycle 5 (after CI has had 2 cycles to intervene). CI_EXIT_RECOMMENDED must exist before PRE_EXIT. If P101 > E02 → system rejects configuration. |

### Test 6.8: PRE_EXIT Without CI_EXIT_RECOMMENDED — Rejected

| Precondition | CSP degraded enough for PRE_EXIT. But CI never triggered (no CI_EXIT_RECOMMENDED exists). |
|---|---|
| **Assert** | PRE_EXIT transition rejected. System enforces BDN-ENF-01 gate. No bypass. |

### Test 6.9: CI Support Disbursement → Compensation Integration

| Precondition | CI active. CIS approves support disbursement. |
|---|---|
| Trigger | CI_SUPPORT_DISBURSEMENT_APPROVED |
| **Assert** | CS consumes. COMP_INTERVENTION_SUPPORT_CREATED emitted. Support amount appears in CSP entitlement. If CSP exits during CI → no clawback of already-disbursed support. |

---

## Chain 7: FPV / Integrity Exit

**Path:** Detection → EVS evaluation → FPV_CONFIRMED → B2 → Exit

### Test 7.1: FPV Confirmed — Full B2 Exit

| Step | Expected |
|---|---|
| ES integrity track detects VIO-01 pattern | Evidence collection begins |
| 2 independent Tier A signals confirmed within P_FPV_EVIDENCE_WINDOW | EVS threshold met |
| FPV_CONFIRMED emitted | B2 exit triggered |
| XS: EXIT_INITIATED (exit_type=B2_INTEGRITY) | Full exit cascade |

**Assert:** Immediate B2. No CI consultation. FPV_AUDIT_PACKAGE produced with all evidence items, threshold applied, determination timestamp.

### Test 7.2: Evidence Insufficient — FPV_NOT_CONFIRMED

| Precondition | Only 1 Tier A signal found. P_FPV_EVIDENCE_WINDOW elapses. |
|---|---|
| **Assert** | FPV_NOT_CONFIRMED. No exit. No consequence. Evidence archived for future pattern reference. CSP continues normally. |

### Test 7.3: FPV_INCONCLUSIVE → Auto-Resolves

| Precondition | Partial evidence. P_FPV_EVIDENCE_WINDOW still open. |
|---|---|
| **Assert** | FPV_INCONCLUSIVE. No consequence yet. On window expiry → auto-resolves to FPV_NOT_CONFIRMED. No indefinite investigation. |

### Test 7.4: Single-Signal Prohibition

| Precondition | 1 extremely strong Tier A signal. No corroboration. |
|---|---|
| **Assert** | FPV_NOT_CONFIRMED. Single signal never sufficient (except VIO-09). Even if signal is "100% conclusive" by human judgment — system requires 2 independent signals. |

### Test 7.5: VIO-09 Exception — Single Signal Sufficient

| Precondition | CSP has zero system-logged actions for 24h. System self-check passes (ping delivered, app reachable, no system outage). |
|---|---|
| **Assert** | FPV_CONFIRMED for VIO-09. Single Tier A (verified absence) is sufficient. This is the only VIO type where single-signal prohibition is excepted. |

### Test 7.6: VIO-09 — System Self-Check Fails → NOT_CONFIRMED

| Precondition | CSP has zero actions for 24h. BUT system self-check fails (push delivery not confirmed OR system outage in CSP's zone). |
|---|---|
| **Assert** | FPV_NOT_CONFIRMED. Benefit of doubt to CSP. System must prove its own liveness before blaming CSP. |

### Test 7.7: Appeal Reversal → Downstream Rollback

| Step | Expected |
|---|---|
| FPV_CONFIRMED → B2 exit initiated (currently in S2) | Exit in progress |
| CSP submits new evidence within P_FPV_APPEAL_WINDOW | Re-evaluation |
| New evidence invalidates original — threshold no longer met | FPV_REVERSED |

**Assert:** FPV_CONFIRMED → FPV_NOT_CONFIRMED. Exit OS: EXIT_ABORTED (before S4 point-of-no-return). Routing restored. Integrity flag removed from CSP profile. If past S4 → reversal cannot undo exit, CSP may re-enter with priority flag.

---

## Chain 8: Device Lifecycle

**Path:** Exit → ACS retrieval → (return or write-off) → Payment settlement

### Test 8.1: Normal — Device Returned

| Step | Expected |
|---|---|
| EXIT_INITIATED | ACS: RETRIEVAL_PENDING |
| CSP returns device | CUSTODY_CONFIRMED (RETURNED) |
| Exit S5 Tranche 2 | Deposit refunded |

### Test 8.2: Device Not Returned — Write-Off

| Step | Expected |
|---|---|
| EXIT_INITIATED | ACS: RETRIEVAL_PENDING. Timer starts. |
| P_ACO_WRITE_OFF_WINDOW elapses | DEVICE_WRITE_OFF_TRIGGERED (informational) |
| System confirms | DEVICE_WRITE_OFF_CONFIRMED → WRITTEN_OFF (terminal) |
| ASSET_LIABILITY_SETTLED → PS | Deposit forfeited. Residual recorded as POST_EXIT_RECOVERABLE_DUE. |

**Assert:** Carry fee stops. Total liability = min(accrued, P_ACO_MAX_CARRY_CAP) + P_ACO_DEVICE_VALUE. Custody gate satisfied by write-off. Exit S5 unblocked.

### Test 8.3: Carry Fee Hits Cap Before Write-Off Window

| Precondition | Carry fee > P_ACO_MAX_CARRY_CAP. P_ACO_WRITE_OFF_WINDOW not elapsed. |
|---|---|
| **Assert** | Carry fee stops at cap. No further accrual. Write-off still fires at window. Liability uses capped amount. |

### Test 8.4: Write-Off Pattern → Enforcement Signal

| Precondition | CSP has 3 devices written off across multiple exit cycles. |
|---|---|
| **Assert** | CUSTODY_PATTERN_UPDATED emitted each time. Enforcement consumes pattern. Repeated write-offs contribute to behavioral pattern. (INV-ACO-17) |

### Test 8.5: Device Returned After Write-Off Triggered But Before Confirmed

| Precondition | DEVICE_WRITE_OFF_TRIGGERED emitted. Device arrives during confirmation window. |
|---|---|
| **Assert** | Build spec must define: does late return cancel write-off? Recommended: if DEVICE_WRITE_OFF_CONFIRMED has NOT fired → cancel write-off, process as RETURNED. If already CONFIRMED → WRITTEN_OFF is terminal, device is surplus. |

### Test 8.6: Multiple Devices Per CSP — Independent Lifecycle

| Precondition | CSP has 3 devices. Device-1 returned. Device-2 written off. Device-3 in RETRIEVAL_PENDING. |
|---|---|
| **Assert** | Each device lifecycle is independent. Device-1 returned doesn't affect Device-2/3. Device-2 write-off doesn't affect Device-3 timeline. Exit custody gate evaluates ALL devices. |

### Test 8.7: Write-Off Deposit Math — Deposit Exceeds Liability

| Precondition | deposit_held = ₹5000. total_liability (carry + device) = ₹3000. |
|---|---|
| **Assert** | deposit_forfeited = ₹3000. Excess ₹2000 refunded to CSP wallet. Residual = 0. exit_financial_status = CLEAN. |

---

## Chain 9: Exit Lifecycle (Full Cascade)

**Path:** XS → CLS + DAS + CS + ACS + CCS + ONB

### Test 9.1: B1 Voluntary Exit — Full Happy Path

| Step | Expected |
|---|---|
| CSP initiates exit | EXIT_INITIATED |
| S1-S3: preparation | DAS holds routing. CS settlement prep. |
| S4: reallocation | Connections migrate to alternate CSPs |
| S5: offboarding | ACS retrieval. Settlement tranches. |
| S6: terminal | EXIT_COMPLETED. All downstream notified. |

**Assert:** Every stage emits EXIT_STAGE_CHANGED. CCS recomputes coverage. DAS releases holds. ONB receives exit metadata for future re-entry.

### Test 9.2: B1 Abort Before S4

| Precondition | B1 exit in S2. |
|---|---|
| Trigger | CSP requests abort |
| **Assert** | EXIT_ABORTED. CSP restored. DAS routing restored. T_COOLOFF_ABORT starts. New B1 blocked until expiry. |

### Test 9.3: B1 Abort After S4 — Rejected

| Precondition | B1 exit in S4 (reallocation started). |
|---|---|
| **Assert** | Abort rejected. S4 = point of no return (INV-EX-12). Connections already moving. |

### Test 9.4: S3 Reallocation Timeout

| Precondition | Exit in S3. DAS hasn't completed reallocation plan. P_EX_S3_TIMEOUT elapses. |
|---|---|
| **Assert** | REALLOCATION_TIMEOUT_REACHED. Forced progression to S4. Unplanned connections enter best-effort allocation or U2 path. |

### Test 9.5: S5 Forced Closure at P36

| Precondition | Exit in S5. Settlement not complete. P36 cap reached. |
|---|---|
| **Assert** | S6 fires regardless. EXIT_COMPLETED with exit_financial_status = RESIDUAL_DUE. Unpaid = POST_EXIT_RECOVERABLE_DUE. Exit closed. Accounting persists separately in PS. |

### Test 9.6: Exit with POSTURE_UNVERIFIED Settlement

| Precondition | Exit during cycle where ES was down. Settlement has POSTURE_UNVERIFIED flag. |
|---|---|
| **Assert** | Settlement proceeds with flag. Not blocked by ES health. Forward correction in next cycle (but CSP is exiting — correction becomes POST_EXIT adjustment if material). |

### Test 9.7: Exit Cascade — CCS Coverage Recompute

| Precondition | CSP exits zone. Was only alternate for CSP-B. |
|---|---|
| **Assert** | CCS recomputes COVERAGE_STATE. Zone may become single-provider. If so → D&A enters continuity mode for remaining CSP. Chained correctly. |

### Test 9.8: EXIT_COMPLETED Consumers — All Receive

| Trigger | EXIT_COMPLETED |
|---|---|
| **Assert** | All required consumers receive: DAS (release holds), CS (final settlement), ACS (custody finalization), CCS (eligibility cleanup), ONB (re-entry metadata). Verify each service's state is updated. |

---

## Chain 10: Re-Entry / Onboarding

**Path:** EXIT_COMPLETED → ONB → Exclusion Policy check → Identity linkage

### Test 10.1: Voluntary Exit → Re-Entry Approved

| Precondition | CSP exited via B1. T_COOLOFF_REENTRY elapsed. No outstanding liability. |
|---|---|
| Trigger | CSP applies for re-entry |
| **Assert** | ONB checks Exclusion Policy → not banned. Identity linkage → CLEAR. Liability → NONE. CSP_REENTRY_APPROVED. Fresh onboarding begins. No prior allocation/score carries over. |

### Test 10.2: VIO-04 Exit → Permanent Ban

| Precondition | CSP exited via B2 with FPV_CONFIRMED for VIO-04 (data/asset tampering). |
|---|---|
| Trigger | CSP applies for re-entry |
| **Assert** | ONB checks Exclusion Policy → PERMANENT_BAN. CSP_REENTRY_DENIED (reason: PERMANENT_BAN). No exception. No time limit. |

### Test 10.3: VIO-08 Exit → Permanent Ban

| Same as 10.2 but VIO-08 (service data fabrication) |
|---|
| **Assert** | Same: PERMANENT_BAN. CSP_REENTRY_DENIED. |

### Test 10.4: Identity Linkage — Banned Entity Re-Registers

| Precondition | CSP-A permanently banned (VIO-04). Person registers as CSP-B with same PAN. |
|---|---|
| Trigger | CSP-B applies for onboarding |
| **Assert** | Identity linkage detects: same PAN (strong identifier, 1 match sufficient). CSP_REENTRY_DENIED (reason: IDENTITY_LINKED_TO_BANNED_ENTITY). |

### Test 10.5: Identity Linkage — Weak Match Only (Single)

| Precondition | Banned CSP-A. New CSP-B has same business address but different PAN/GST/Aadhaar. |
|---|---|
| **Assert** | Single weak match insufficient. Logged for review but NOT denied. CSP-B proceeds to onboarding. (Exclusion Policy §3.2: ≥2 weak matches required) |

---

## Chain 11: Emergency Override

**Path:** Disaster → EMERGENCY_OVERRIDE_ACTIVATED → D&A routing change → auto-expiry

### Test 11.1: Override Activated → Routing Changed → Auto-Expired

| Step | Expected |
|---|---|
| Dual approval (founder + ops head) | EMERGENCY_OVERRIDE_ACTIVATED (scope, reason, expires_at) |
| DAS routing temporarily pinned | Override active. Quality-max suspended for scope. |
| P_EO_MAX_DURATION elapses | EMERGENCY_OVERRIDE_EXPIRED. Auto-revert. |

**Assert:** Normal quality-max routing resumes immediately on expiry. No manual deactivation needed. All EO actions tagged in analytics (excludable). Visible to affected CSPs in RMS.

### Test 11.2: Override Cannot Bypass Integrity

| Precondition | Emergency override active. FPV_CONFIRMED fires for a CSP in override scope. |
|---|---|
| **Assert** | B2 exit proceeds regardless of override. Override cannot suppress FPV or protect a CSP from integrity consequences. (BDN-DA-04: "cannot bypass FPV/integrity") |

### Test 11.3: Override Cannot Create Persistent Entitlement

| Precondition | Override expired. CSP that was favored during override. |
|---|---|
| **Assert** | CSP's routing reverts to pre-override quality-max position. No lasting benefit from override. No "territory" created. Override does not modify P46, zone assignments, or quality scores. |

---

## Chain 12: Change Communication + Coverage Correction

### Test 12.1: Parameter Change → Notice → Acknowledgment

| Step | Expected |
|---|---|
| SPR parameter changed (e.g., P91 resolution SLA window) | SYSTEM_CHANGE_NOTICE emitted |
| CSP app receives notice | In-app banner + inbox item. Shows: what changed, old→new, effective_at |
| CSP acknowledges in app | CHANGE_ACKNOWLEDGED logged |

**Assert:** effective_at = announced_at + timing buffer (24-72h). Not silent. Not immediate. Acknowledgment captured. Audit trail complete. Emergency path still emits notice with documented reason (just shorter buffer).

### Test 12.2: Coverage Correction — Persistent Install Failures → Shrink → Recovery

| Step | Expected |
|---|---|
| CSP gets leads in subzone X. Install failures with subreason COVERAGE_NOT_FEASIBLE (HIGH confidence). | Failures accumulate |
| coverage_success_rate < P_CAP_MIN_SUCCESS_RATE for P_CAP_SHRINK_PERSISTENCE windows | COVERAGE_SHRUNK emitted |
| DAS stops routing to CSP in subzone X | effective_coverage reduced |
| CSP fixes infra. Success rate recovers for P_CAP_RESTORE_PERSISTENCE windows | COVERAGE_RESTORED emitted |
| DAS resumes routing | effective_coverage restored |

**Assert:** Full shrink → stop → recovery → restore cycle works. D&A uses effective_coverage (not declared). Only HIGH-confidence or MEDIUM-with-persistence sub-reasons drive shrink. LOW excluded. Declared vs effective visible to CSP in app (no silent shrink). (BDN-CA-04)

---

## Cross-Cutting Tests (Apply to All Chains)

These tests apply across every chain and must be verified for each.

### CC-01: Idempotency — Every Event Delivered Twice

For each chain's trigger event: deliver it twice with same event_id.

**Assert:** Second delivery is no-op across ALL services in the chain. No double state change. No double settlement. No double escalation. processed_events table catches duplicate.

### CC-02: Service Crash Recovery

For each service in each chain: kill the service after state write but before event publication.

**Assert:** On restart, Spring Modulith republishes outstanding events (republish-outstanding-events-on-restart: true). Downstream receives event. Chain completes. No data loss.

### CC-03: Out-of-Order Event Rejection

For each service: send an event that doesn't match the current entity state (e.g., COMPLAINT_RESOLVED when complaint is in INTAKE state).

**Assert:** Service rejects with UNEXPECTED_STATE_EVENT. No state change. Error logged. Upstream notified.

### CC-04: Auth Enforcement

For each service's EventController endpoint: send event without valid service auth header.

**Assert:** 403 Forbidden. Event not processed. No state change. Permit.io PDP check enforced.

### CC-05: Required vs Non-Required Routing

For each event with required: true consumer: stop the consumer service.

**Assert:** Emitter blocks/retries. Event eventually delivered when consumer restarts.

For each event with required: false consumer (projections): stop the consumer.

**Assert:** Emitter proceeds. Event logged as undelivered to projection. No blocking.

---

## Summary

| Category | Chains | Test Cases |
|---|---|---|
| Domain chains (1-10) | 10 | 82 |
| Operational chains (11-12) | 2 | 5 |
| Cross-cutting (CC-01 to CC-05) | 5 patterns × 14 services | ~70 executions |
| **Total** | **12 chains + 5 cross-cutting** | **~157 verifiable assertions** |

---

## Execution Order

```
Phase 1: Cross-cutting tests per service (CC-01 to CC-05)
         Can run in parallel. Verifies each service independently.

Phase 2: Domain chains 1-3 (foundation — recharge, access, allocation)
         Must pass before chains 4-6 (they depend on connections existing)

Phase 3: Domain chains 4-5 (economic spine + complaints)
         Must pass before chain 6 (enforcement depends on quality)

Phase 4: Domain chains 6-7 (enforcement + integrity)
         Must pass before chains 8-9 (exit depends on enforcement)

Phase 5: Domain chains 8-10 (exit + devices + re-entry)

Phase 6: Operational chains 11-12 (override + change communication)
         Can run any time after Phase 1.
```

---

*Chain Integration Test Spec v2.0 (Comprehensive) | March 20, 2026 | Wiom Internal*
