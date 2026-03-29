# WIOM CSP SYSTEM
# ASSET CUSTODY LIFECYCLE OS
## Version 1.5 — LOCKED

---

## §1 — OBJECTIVE

The Asset Custody Lifecycle OS is the authoritative system that governs and publishes the custody state of every Wiom-owned NetBox from the point of device request through assignment to a CSP, deployment, return to Wiom inventory, reassignment, write-off, or formal decommissioning. Reassignment between CSPs is recorded as a custody state transition only after a separate Allocation OS decision.

It maintains a deterministic, per-device custody state machine and emits factual custody signals to downstream systems. It produces:

- Per-NetBox Custody State Records (assignment, deployment, idle status, retrieval status, condition classification, resolution state), including idle-days counters and carry-fee accrual units.
- Aggregate Custody Pattern Signals (threshold-based frequency metrics) for Enforcement OS classification.
- Device Ordering Records (request, approval, dispatch, rejection) with cap enforcement at ordering time.

All custody thresholds and pattern parameters are deterministic and versioned.

It contains zero monetary constants and executes zero financial mutations. It does not determine governance consequences or influence routing. Other OSes decide and execute from its signals.

**One-line lock:** Asset Custody OS is the single source of custody truth. It observes and emits. It does not punish, pay, or route.

---

## §2 — SCOPE & BOUNDARY

### 2.1 What This OS Does

1. Manages device ordering workflow (REQUESTED → APPROVED → DISPATCHED → CUSTODIED) with Capacity OS cap enforcement at approval time
2. Maintains per-NetBox custody state machine (CUSTODIED → deployment → idle → retrieval → return/write-off/decommission)
3. Tracks current custodian (which CSP holds which NetBox)
4. Monitors idle duration per device (days since last active deployment)
5. Emits carry-fee accrual units per CSP per settlement cycle
6. Enforces carry fee hard cap (P_ACO_MAX_CARRY_CAP) per device — mandatory, non-removable
7. Classifies condition on return or damage event (FUNCTIONAL / DAMAGED / LOST)
8. Emits deposit eligibility signal (classification + detail — Rate Card maps to claim factor)
9. Emits finalized custody confirmation signal to Payment OS and Exit OS
10. Emits aggregate custody pattern signal to Enforcement OS
11. Records reassignment as custody state transition (after Allocation OS decision)
12. Manages device write-off terminal path with bounded liability
13. Maintains immutable custody audit trail per device

### 2.2 What This OS Does NOT Do

- Compute entitlement (Compensation OS)
- Move money or execute wallet mutations (Payment OS)
- Define carry fee rate in ₹ (Rate Card)
- Interpret SLA state (Quality OS)
- Apply governance consequences or posture changes (Enforcement OS)
- Decide routing or demand allocation (Demand & Allocation OS)
- Decide which CSP gets a NetBox (Allocation / Supply Formation OS)
- Conduct customer communication (PCA)
- Manage Wiom warehouse inventory or procurement (Supply Formation OS)
- Freeze wallets or block withdrawals (Payment OS)

---

## §3 — PRIMITIVES IMPLEMENTED

| Primitive | How This OS Implements It |
|---|---|
| **P4 — Risk Centralization** | NetBox is Wiom-owned. CSP is custodian, not owner. Custody risk clearly assigned. |
| **P5 — Quality-Gated Growth** | Device allocation follows cap governance (P60) — CSP device count checked at ordering time. |
| **P6 — Pattern-Based Enforcement** | Emits aggregate pattern signals (not events). Single incident = economic. Pattern = integrity input. Write-offs feed pattern detection. |
| **P8 — Role-Appropriate Visibility** | Per-device state, idle counter, accrual units visible. Non-gameable. |
| **E1 — No Retroactive Changes** | State transitions forward-only. RETURNED cannot become LOST retroactively. |
| **E2 — No Discretionary Deductions** | Emits no deductions. Accrual units are factual. Rate from Rate Card. |
| **E3 — No Invisible Starvation** | Idle counters and accrual units visible in real time. CSP can act. |
| **F1 — Income Predictability** | Idle thresholds published, versioned, deterministic. Carry fee cap ensures bounded exposure. |
| **F4 — Transparency** | Per-device records. Every transition has timestamp, source, audit trail. |

---

## §4 — STATES & TRANSITIONS

### 4.1 Pre-Custody Ordering States

| State | Structural Meaning | Counted in CSP Device Stock? |
|---|---|---|
| **REQUESTED** | CSP has submitted a device request. System is evaluating against Capacity OS cap. | No |
| **APPROVED** | Cap check passed. Device allocated. Awaiting physical dispatch. | No |
| **DISPATCHED** | Device dispatched to CSP. Awaiting physical receipt and custody confirmation. | No |
| **REJECTED** | Terminal. Cap exceeded, CSP ineligible, or duplicate request. | No |

### 4.2 Custody Lifecycle States

| State | Description | Idle Counter | Carry-Fee Accrual |
|---|---|---|---|
| **CUSTODIED** | Allocated to CSP. Entry point from DISPATCHED. Idle-by-definition when never deployed. | From custody confirmation date | Active (after P19 threshold flag) |
| **DEPLOYED** | Actively serving a customer. | Reset to 0 | Paused |
| **IDLE** | Previously deployed, now undeployed (post-churn). | From deactivation date | Active (after P19 threshold) |
| **RETRIEVAL_PENDING** | Return initiated. Awaiting physical handover. | Paused | Paused |
| **RETURNED** | Received by Wiom. Inspection pending/complete. | N/A | Stopped |
| **DAMAGED** | Returned, classified as damaged. | N/A | Stopped |
| **LOST** | Declared lost (CSP report or unresolved retrieval beyond P20). | N/A | Stopped |
| **WRITTEN_OFF** | Device unreturned beyond write-off window. Terminal. Carry fee stopped. Liability settled. | N/A | Stopped |
| **REASSIGNED** | Atomic transient. Must not persist across eval cycles. | Reset | Reset |

### 4.3 Ordering State Transitions

```
[No record]
  ↓ CSP submits device request via RH-SPEC-02 R-01
REQUESTED
  ↓ Capacity OS cap check passes
APPROVED
  ↓ Wiom Ops dispatches device
DISPATCHED
  ↓ CSP confirms physical receipt
CUSTODIED          ← existing custody entry point
  ↓ (custody lifecycle)
```

**Rejection path:**

```
REQUESTED
  ↓ Capacity OS cap exceeded
REJECTED [terminal — no device dispatched]
  rejection_reason: CAP_EXCEEDED / ELIGIBILITY_FAILED / DUPLICATE_REQUEST
```

| Transition | Trigger | Guard | Output |
|---|---|---|---|
| [None] → REQUESTED | CSP submits R-01 request via RH-SPEC-02 | No existing active request for same csp_id in REQUESTED/APPROVED/DISPATCHED state (INV-ACO-13) | Request record created. request_id assigned. Capacity OS cap check initiated. |
| REQUESTED → APPROVED | Capacity OS cap check passes | current_device_count + requested_quantity ≤ P60 (cap for this CSP) | DEVICE_ORDER_APPROVED emitted. Wiom Ops notified for dispatch. |
| REQUESTED → REJECTED | Capacity OS cap check fails OR CSP ineligible | current_device_count + requested_quantity > P60 OR CSP enforcement state blocks eligibility | DEVICE_ORDER_REJECTED emitted with rejection_reason. Record closed. |
| APPROVED → DISPATCHED | Wiom Ops confirms dispatch | request_id exists in APPROVED state | DEVICE_ORDER_DISPATCHED emitted. Dispatch timestamp recorded. |
| DISPATCHED → CUSTODIED | CSP confirms physical receipt | request_id exists in DISPATCHED state | Existing CUSTODIED entry logic applies. CUSTODY_STATE_CHANGED emitted. |
| DISPATCHED → REJECTED (timeout) | P-ACO-01 dispatch confirmation window expires | No CSP receipt confirmation within window | DEVICE_ORDER_TIMEOUT emitted. Record closed. Capacity cap released. |

### 4.4 Custody Lifecycle Transitions

| From | To | Trigger |
|---|---|---|
| CUSTODIED | DEPLOYED | Customer installation confirmed |
| CUSTODIED | RETRIEVAL_PENDING | CSP/system initiates return |
| CUSTODIED | LOST | CSP loss declaration (auditable event: timestamp, circumstances, confirmation) |
| DEPLOYED | IDLE | Customer deactivation/churn confirmed |
| DEPLOYED | RETRIEVAL_PENDING | Exit-triggered or system-initiated retrieval |
| IDLE | DEPLOYED | New customer installation on same device |
| IDLE | RETRIEVAL_PENDING | CSP/system initiates return |
| IDLE | LOST | CSP loss declaration (same auditable requirements) |
| RETRIEVAL_PENDING | RETURNED | Physical handover confirmed |
| RETRIEVAL_PENDING | LOST | Unresolved beyond P20 (deterministic) |
| RETRIEVAL_PENDING | DAMAGED | Damage confirmed during inspection |
| RETRIEVAL_PENDING | WRITTEN_OFF | P_ACO_WRITE_OFF_WINDOW elapsed since entry into RETRIEVAL_PENDING. System-triggered. No CSP action required. |
| LOST | WRITTEN_OFF | Loss confirmed + deposit claim applied + write-off confirmation (not automatic) |
| REASSIGNED | CUSTODIED | Immediate under new custodian |

**T_WRITEOFF: RETRIEVAL_PENDING → WRITTEN_OFF**

| Attribute | Value |
|---|---|
| **From state** | RETRIEVAL_PENDING |
| **To state** | WRITTEN_OFF |
| **Trigger** | P_ACO_WRITE_OFF_WINDOW elapsed since entry into RETRIEVAL_PENDING. System-triggered. No CSP action required. |
| **Pre-trigger** | DEVICE_WRITE_OFF_TRIGGERED emitted when timer fires (informational — signals impending write-off). |
| **Actions on entry** | (1) CARRY_FEE_ACCRUAL stops immediately. (2) Liability computed: total_liability = min(accrued_carry_fee, P_ACO_MAX_CARRY_CAP) + P_ACO_DEVICE_VALUE. (3) Deposit applied: deposit_forfeited = min(deposit_held, total_liability). Residual = total_liability - deposit_forfeited. (4) DEVICE_WRITE_OFF_CONFIRMED emitted. (5) ASSET_LIABILITY_SETTLED emitted to Payment OS. (6) CUSTODY_PATTERN_UPDATED emitted (write-off feeds pattern detection per INV-ACO-06). |
| **Gate** | None — automatic at timer expiry. No CSP or ops approval required. |

### 4.5 Key Principles

CUSTODIED is idle-by-definition. No separate state transition. Carry-fee triggers when idle counter crosses P19 threshold — this is a flag, not a state change. IDLE exists only for post-churn devices.

Idle counter pauses during RETRIEVAL_PENDING. CSP initiated return. Wiom's collection latency should not penalize CSP.

LOST can only be triggered by:
- Explicit CSP report from CUSTODIED or IDLE (auditable declaration)
- Unresolved RETRIEVAL_PENDING beyond P20 (system-inferred, deterministic)

No device may enter CUSTODIED state without passing through REQUESTED → APPROVED → DISPATCHED. Emergency exceptions require explicit Ops override event logged to audit (INV-ACO-12).

---

## §5 — PARAMETERS & THRESHOLDS

### 5.1 Idle Parameters

| Parameter | Value | Rationale |
|---|---|---|
| Idle threshold | P19 days from state entry | Threshold flag within state, not state transition. Versioned. |
| Idle counter unit | 1 per calendar day per NetBox | Aggregated per CSP per cycle for Payment OS. |
| Idle counter pause | RETRIEVAL_PENDING state | CSP acted. Wiom's latency ≠ CSP penalty. |
| Accrual emission | Per settlement cycle (twice-weekly) | {csp_id, total_accrual_units, cycle_start, cycle_end, drill_down_ref} |
| Accrual format | Units only. No ₹. | Rate Card owns rate. Payment computes: units x rate. |

**Carry fee cap (BDN-ACS-01, MANDATORY):** Carry fee accrual is hard-capped at P_ACO_MAX_CARRY_CAP per device regardless of whether write-off has fired. If cap is reached before P_ACO_WRITE_OFF_WINDOW expires, carry fee stops at cap. Liability remains bounded. This cap is mandatory — no configuration may remove it.

### 5.2 Retrieval Parameters

| Parameter | Value | Rationale |
|---|---|---|
| Max retrieval window | P20 days from RETRIEVAL_PENDING | Unresolved beyond P20 → LOST. Deterministic. |
| Confirmation method | Field verification signal | System records, does not self-confirm. |

### 5.3 Write-Off Parameters

| Parameter | Key | Description | Tier | Default |
|---|---|---|---|---|
| **P_ACO_WRITE_OFF_WINDOW** | device_writeoff_window | Days from RETRIEVAL_PENDING entry before auto-write-off. System-triggered, no CSP action. | Calibration | 30-60 days |
| **P_ACO_MAX_CARRY_CAP** | carry_fee_hard_cap | Maximum total carry fee that can accrue on a single device regardless of time. MANDATORY — ensures total liability always bounded. | Calibration | TBD |
| **P_ACO_DEVICE_VALUE** | standard_device_value | Standard device value used in write-off liability calculation. From Rate Card. | Calibration | TBD |

### 5.4 Custody Pattern Parameters

| Parameter | Value | Rationale |
|---|---|---|
| Pattern threshold | P21 failures in P22 rolling window | Deterministic. Versioned. Not discretionary. |
| Signal format | {csp_id, failure_count, types[], window, threshold_ref} | Factual. Enforcement decides classification. |
| Emission trigger | On threshold breach only | No continuous reporting. Fires once per breach. |

### 5.5 Condition Classification

| Parameter | Value | Rationale |
|---|---|---|
| Categories | FUNCTIONAL / DAMAGED / LOST | Exhaustive for v1. New categories = version bump. |
| Input source | Field inspection report (ops team) | Records classification, doesn't perform. |
| Damage tiers | Deferred to future version | Binary for v1. Add tiers when field data shows need. |
| Deposit eligibility | Classification + condition_detail only | No factor, no ₹. Rate Card maps classification → factor. |

### 5.6 Ordering Parameters

| Parameter ID | Name | Description | Tier | Default |
|---|---|---|---|---|
| **P-ACO-01** | device_dispatch_confirmation_window | Hours after DISPATCHED within which CSP must confirm receipt. After expiry → DEVICE_ORDER_TIMEOUT. | Operational | 72 hours |

### 5.7 Parameter Naming

P19, P20, P21, P22 — symbolic names governed via Parameter Dependency Map. Consistent with all locked OSes. Explicit key mapping (AC_IDLE_THRESHOLD_DAYS etc.) deferred to Engineering Translation Protocol.

---

## §6 — WAVE ASSIGNMENT & DEPENDENCIES

Must lock before Exit OS. Payment OS v1.4 and Enforcement OS v1.4 consume signals from this OS. This OS depends only on operational signals and assignment feed. Dependency direction: Asset Custody → Payment, Enforcement, Exit.

### 6.2 Upstream Dependencies

| Dependency | Source | Status |
|---|---|---|
| NetBox assignment signal | Onboarding / Allocation OS | Pending (manual exists) |
| Customer installation | Operational system | Exists |
| Customer deactivation | Operational system | Exists |
| Field inspection report | Ops team | Exists (manual) |
| Physical handover confirmation | Ops team / field | Exists (manual) |
| Capacity OS cap (P60) | Capacity & Coverage OS | Required for ordering workflow |

### 6.3 Downstream Consumers

| Consumer | What They Read |
|---|---|
| Payment OS v1.4 | Carry-fee accrual units, deposit eligibility, custody confirmation (Tranche 2), ASSET_LIABILITY_SETTLED (write-off) |
| Enforcement OS v1.4 | Aggregate custody pattern signal + pattern-clear signal |
| Exit OS | Per-NetBox custody resolution status. Write-off satisfies custody gate for Tranche 2. |
| CSP Dashboard | Per-device state, idle counter, accrual units, classification |

### 6.5 Hard Contract Fulfillment

Fulfills Payment OS v1.4 §6.5 upstream obligation: custody confirmation signal is the binding input for Tranche 2. No estimation. No timeout-based assumption. Write-off (DEVICE_WRITE_OFF_CONFIRMED) is an alternative terminal resolution that satisfies the custody gate.

---

## §7 — INTERFACE CONTRACT

### 7.1 Reads-From

| Source | Signal | Frequency |
|---|---|---|
| Onboarding / Allocation | NetBox assignment | On assignment |
| Operational system | Customer installation | On install |
| Operational system | Customer deactivation | On churn |
| Ops team (field) | Physical handover confirmation | On retrieval |
| Ops team (field) | Condition inspection report | On inspection |
| CSP (self-report) | Loss declaration (auditable) | On report |
| Allocation OS (future) | Reassignment decision | On decision |
| Exit OS (future) | Exit-triggered retrieval | On exit |
| Capacity OS | P60 cap for ordering approval | On cap check |

### 7.2 Writes-To

| Target | Signal | Frequency |
|---|---|---|
| Payment OS v1.4 | Carry-fee accrual units (aggregated per CSP per cycle) | Twice-weekly |
| Payment OS v1.4 | Deposit eligibility (classification + condition_detail) | On state entry |
| Payment OS v1.4 | Custody confirmation (exit) | On all-resolved |
| Payment OS v1.4 | ASSET_LIABILITY_SETTLED (write-off settlement) | On write-off |
| Enforcement OS v1.4 | Custody pattern breach signal | On threshold breach |
| Enforcement OS v1.4 | Custody pattern clear signal | On correction below threshold |
| CSP Dashboard | Per-device custody state | Real-time |
| Audit Trail | Immutable custody log | On every mutation |

**Ordering Events (all Facts, entity_scope = csp, partition_key = csp_id):**

| Event | Emitter | Trigger | Key Payload Fields |
|---|---|---|---|
| `DEVICE_ORDER_REQUESTED` | ACS | REQUESTED state entered | request_id, csp_id, quantity_requested, requested_at |
| `DEVICE_ORDER_APPROVED` | ACS | APPROVED state entered | request_id, csp_id, quantity_approved, cap_at_approval, approved_at |
| `DEVICE_ORDER_REJECTED` | ACS | REJECTED terminal entered | request_id, csp_id, rejection_reason, rejected_at |
| `DEVICE_ORDER_DISPATCHED` | ACS | DISPATCHED state entered | request_id, csp_id, dispatch_ref, dispatched_at |
| `DEVICE_ORDER_TIMEOUT` | ACS | Dispatch confirmation window timeout | request_id, csp_id, expired_at |

**Write-Off Events (all Facts, entity_scope = csp, partition_key = csp_id):**

| Event | Emitter | Trigger | Key Payload Fields |
|---|---|---|---|
| `DEVICE_WRITE_OFF_TRIGGERED` | ACS | Timer fired — write-off imminent | Informational pre-signal only. No downstream state consequence. May be removed at build spec if deemed unnecessary. |
| `DEVICE_WRITE_OFF_CONFIRMED` | ACS | Device entered WRITTEN_OFF terminal state | Carry fee stopped. Liability computed. Consumers: Payment OS (ASSET_LIABILITY_SETTLED), Exit OS (custody gate satisfied), Enforcement (pattern via CUSTODY_PATTERN_UPDATED). |
| `ASSET_LIABILITY_SETTLED` | ACS | Economic settlement of written-off device | device_id, csp_id, total_liability, deposit_applied, residual. Consumed by Payment OS for deposit offset and residual tracking. Residual is recorded immediately as recoverable liability on write-off confirmation, even if later written off per policy. No silent leakage. |

**Exit OS custody gate:** Exit OS Tranche 2 (deposit settlement) does NOT require RETURNED status if DEVICE_WRITE_OFF_CONFIRMED exists for the device. Write-off is an alternative terminal resolution. Exit S5 proceeds to S6 on write-off. This unblocks exit completion for hostile exits with non-returning CSPs.

### 7.3 Write-Back Prohibition

- Compensation OS (no entitlement influence)
- Quality OS (no SLA state influence)
- Wallet ledger (no financial mutation)
- Routing state (no demand/allocation influence)
- Enforcement posture (emits pattern signal only, Enforcement decides)

---

## §8 — INVARIANTS

| Code | Name | Rule |
|---|---|---|
| **INV-ACO-01** | Single Source of Custody Truth | Only authoritative source for NetBox custody. No other OS may override or cache. |
| **INV-ACO-02** | Forward-Only State Machine | Transitions irreversible. Errors via forward-effective entries. |
| **INV-ACO-03** | Zero Monetary Constants | No ₹ values. Emits units and classifications only. |
| **INV-ACO-04** | No Governance Consequence | Never applies posture, routing, bonus, or wallet actions. |
| **INV-ACO-05** | Idle Counter Integrity | Increments in CUSTODIED/IDLE. Pauses in RETRIEVAL_PENDING/DEPLOYED/terminal. P19 threshold = flag, not state change. |
| **INV-ACO-05a** | Idle Counter Reset | Resets to 0 on DEPLOYED or REASSIGNED. No residual carry. |
| **INV-ACO-06** | Pattern Signal Determinism | Fires only on P21-in-P22 breach. No discretionary signals. |
| **INV-ACO-06a** | Pattern Signal Symmetry | Breach emitted once per window. Clear emitted once per correction. Interface contract. |
| **INV-ACO-07** | Classification Factuality | From field inspection only. No inference. No auto-classification. |
| **INV-ACO-08** | Retrieval Window Determinism | RETRIEVAL_PENDING → LOST only after P20 days. No manual override. |
| **INV-ACO-09** | Accrual Emission Completeness | Every cycle must account for every idle NetBox. No partial emission. |
| **INV-ACO-10** | Deposit Eligibility Factuality | Emits classification + detail only. No ₹, no factor. Rate Card maps. |
| **INV-ACO-11** | Custody Confirmation Completeness | Fires only when ALL devices in terminal state. No partial confirmation. Write-off satisfies this for written-off devices. |
| **INV-ACO-12** | Ordering Gate | No device may enter CUSTODIED state without passing through REQUESTED → APPROVED → DISPATCHED. Emergency exceptions require explicit Ops override event logged to audit. |
| **INV-ACO-13** | Single Active Order | At most one active ordering record (REQUESTED/APPROVED/DISPATCHED) may exist per csp_id at any time. Prevents double-ordering and cap evasion. |
| **INV-ACO-14** | Cap Enforcement at Ordering | Capacity OS cap (P60) is evaluated at REQUESTED → APPROVED transition. If cap is exceeded, transition to REJECTED is mandatory — no override path. |
| **INV-ACO-15** | Carry Fee Bounded | Carry fee accrual on any single device is hard-capped at P_ACO_MAX_CARRY_CAP. This cap is mandatory. No parameter configuration may remove or circumvent it. Total device liability (carry + device value) is always finite and computable. |
| **INV-ACO-16** | Write-Off Is Deterministic | Device write-off fires automatically at P_ACO_WRITE_OFF_WINDOW. No CSP action, no ops approval, no manual intervention can delay or prevent it. The system closes device state. |
| **INV-ACO-17** | Write-Off Feeds Pattern Detection | Every DEVICE_WRITE_OFF_CONFIRMED updates CUSTODY_PATTERN_UPDATED. Repeated write-offs across a CSP's device history are a pattern signal to Enforcement OS (reliability/integrity). |

---

## §9 — TRADE-OFFS

| Code | Trade-Off | Chosen | Why Acceptable |
|---|---|---|---|
| **TRD-ACO-01** | Daily per-device vs aggregated-only | Daily internal, aggregated per-CSP emission | Storage cheap. Trust expensive. CSP needs per-device drill-down. |
| **TRD-ACO-02** | Idle pause during RETRIEVAL_PENDING | Pause counter + accrual | Fairness (P4). P20 caps gaming window. |
| **TRD-ACO-03** | Binary vs tiered damage classification | Binary (FUNCTIONAL/DAMAGED/LOST) for v1 | Simpler. Add tiers when field data justifies. |
| **TRD-ACO-04** | Pattern on breach only vs continuous | Breach-only signal | No gradient governance. Dashboard for early warning. |
| **TRD-ACO-05** | Accrual units vs pre-computed ₹ | Units only. Payment multiplies. | Zero monetary constants. Rate Card single source. |
| **TRD-ACO-06** | Pre-FPV signal vs new FPV category | Signal to existing classification engine | Custody ambiguous (environmental vs intentional). Enforcement classifies. |
| **TRD-ACO-07** | Write-Off vs Recovery Effort | Auto-write-off after fixed window. Bounded exposure. Deterministic terminal state. | At 70-90% non-return rate (ops reality), prolonged recovery is not cost-effective. Write-off with deposit forfeiture creates the correct incentive. Flip trigger: if return rate improves to >50% after write-off window, consider increasing P_ACO_WRITE_OFF_WINDOW. |

---

## §10 — STRUCTURAL ASSUMPTIONS

| Code | Assumption | Detail |
|---|---|---|
| **ASM-ACO-01** | Unique NetBox ID | System-wide unique ID persists across custody transfers. |
| **ASM-ACO-02** | Field Ops Capacity | Ops can inspect/retrieve within reasonable timelines. P20 backstop. |
| **ASM-ACO-03** | Single Custodian | One CSP per device at any time. No shared custody. |
| **ASM-ACO-04** | Assignment Signal Exists | Some system emits assignment signal. Manual until Allocation OS. |
| **ASM-ACO-05** | Deployment Signal Exists | Operational system emits install/deactivation linked to NetBox ID. |
| **ASM-ACO-06** | Deposit + Factor External | Deposit value and claim factor live in Rate Card / Payment. This OS emits classification only. |

---

## §11 — FEEDBACK LOOPS

### Self-Correction Loop

Carry-fee as behavioral signal: CSP sees idle devices costing money → deploys or returns. Not punishment — makes custody cost visible, enabling self-correction. Carry fee cap ensures the cost is bounded — prevents indefinite accumulation.

| Loop | Asset Custody OS Role |
|---|---|
| LOOP-SYS-03 | Provides carry-fee accrual signal. Economic arm of recovery loop. Self-correcting. |
| LOOP-SYS-04 | Provides custody confirmation for exit. Exit + Payment Tranche 2 depend on this. Write-off is an alternative terminal resolution. |
| LOOP-FPV-01 | Emits custody pattern to Enforcement. Write-offs feed pattern detection. Enforcement classifies capability vs integrity. |

### Does NOT Participate In

| Loop | Why Not |
|---|---|
| LOOP-SYS-01 | No quality signal interface. Custody independent of service quality. |
| LOOP-SYS-02 | No routing interface. Custody does not influence demand allocation. |

---

## §12 — FAILURE MODES & ROLLBACK

| Code | Failure | Response |
|---|---|---|
| **FM-ACO-01** | Accrual Emission Failure | Roll to next cycle. No partial emission. No double-charge. |
| **FM-ACO-02** | Missing Inspection Report | Stuck in RETRIEVAL_PENDING. Ops escalation. Idle paused. Exit extends. |
| **FM-ACO-03** | Duplicate Assignment | Reject second. First-in-time holds. Audit trail. |
| **FM-ACO-04** | Unlinked Customer Signal | Queue for reconciliation. No state inference from unlinked signals. |
| **FM-ACO-05** | Pattern Signal Desync | Re-evaluate on correction. Emit pattern-clear per INV-ACO-06a. |
| **FM-ACO-06** | Mass Retrieval (CSP Exit) | Queue all in RETRIEVAL_PENDING. Each resolves independently. INV-ACO-11. Write-off path applies after P_ACO_WRITE_OFF_WINDOW. |

### Rollback Protocol

- No custody state transition ever reversed
- Errors via forward-effective entries with audit trail
- Pattern-clear signal emitted if correction drops below threshold
- All corrections carry full provenance

---

## §13 — VERSION HISTORY & CHANGE LOG

| Version | Date | Key Changes |
|---|---|---|
| v1.0 | Feb 2026 | Initial draft. Per-device state machine, accrual units, dual interfaces, binary classification. |
| v1.1 | Feb 2026 | Fixed dependency direction. Removed ASSIGNED→IDLE. Factor to Rate Card. IDLE→LOST tightened. Pattern-clear promoted. |
| v1.2 | Feb 2026 | Loss declaration as auditable event. REASSIGNED as atomic transient. |
| v1.3 | Feb 2026 | Idle counter reset on DEPLOYED/REASSIGNED. LOST→WRITTEN_OFF non-automatic. LOCKED. |
| v1.4 | March 15, 2026 | Device ordering pre-states: REQUESTED, APPROVED, DISPATCHED, REJECTED. INV-ACO-12/13/14. 5 new outbound events. P-ACO-01 (dispatch confirmation window). Entity scope explicit. LOCKED. |
| v1.5 | March 19, 2026 | Device write-off terminal path per BDN-ACS-01. WRITTEN_OFF state added (terminal, alongside RETURNED and LOST). T_WRITEOFF transition (RETRIEVAL_PENDING → WRITTEN_OFF at P_ACO_WRITE_OFF_WINDOW). Carry fee hard cap (P_ACO_MAX_CARRY_CAP, mandatory). 3 new events (DEVICE_WRITE_OFF_TRIGGERED, DEVICE_WRITE_OFF_CONFIRMED, ASSET_LIABILITY_SETTLED). 3 new parameters. 3 new invariants (INV-ACO-15/16/17). Exit OS custody gate amended — write-off satisfies Tranche 2. TRD-ACO-07 trade-off added. |

### Cross-OS Dependencies

| This OS | Relationship |
|---|---|
| Asset Custody v1.5 | Payment OS v1.4 consumes: accrual units, deposit eligibility, custody confirmation, ASSET_LIABILITY_SETTLED |
| Asset Custody v1.5 | Enforcement OS v1.4 consumes: pattern signal + pattern-clear |
| Asset Custody v1.5 | Rate Card: carry-fee rate + deposit claim factor by classification |
| Asset Custody v1.5 | Exit OS: custody confirmation for closure, write-off satisfies custody gate |
| Asset Custody v1.5 | Capacity OS: P60 cap consumed at ordering approval |

---

## APPENDIX A — CSP Dashboard: Custody View

### Level 1 — Overview

| Field | Display |
|---|---|
| Total Devices Assigned | Count under CSP custody |
| Deployed | Count serving customers |
| Idle | Count not deployed (with idle days range) |
| Retrieval Pending | Count awaiting return |

### Level 2 — Per-Device Drill-Down

| Field | Detail |
|---|---|
| NetBox ID | Unique identifier |
| Current State | CUSTODIED / DEPLOYED / IDLE / RETRIEVAL_PENDING / WRITTEN_OFF |
| Idle Days | Counter (if applicable) |
| Carry-Fee Accrual | Units accrued this cycle (capped at P_ACO_MAX_CARRY_CAP) |
| Customer | ID / location (if DEPLOYED) |
| Last State Change | Date + trigger |

---

*End of Asset Custody Lifecycle OS v1.5 — LOCKED*
*Custody truth. Not punishment. Not payment. Not routing.*

| Field | Value |
|---|---|
| Status | LOCKED |
| Wave | Must lock before Exit OS. Payment/Enforcement/Exit consume signals. |
| Upstream Inputs | Operational signals (install/churn/inspection), Assignment feed, Capacity OS cap |
| Downstream Consumers | Payment OS v1.4, Enforcement OS v1.4, Exit OS |
| Date | March 2026 |
