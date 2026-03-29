# Connection Lifecycle OS — Appendix C: Signal Compatibility Matrix

**Parent Document:** Connection Lifecycle OS v1.1 (LOCKED)
**Status:** LOCKED — March 7, 2026
**Date:** March 6, 2026

---

## Purpose

This appendix validates bilateral signal compatibility between CL OS v1.1 (LOCKED) and all locked OSes plus the RECHARGE_VALIDATOR system surface. Verified against locked OS docs (D&A OS v1.2, Compensation OS v1.5, Exit OS v1.6, Capacity & Coverage OS v1.1) on March 7, 2026. For each OS, it documents: what signals flow in each direction, required fields, state assumptions each OS makes about connections, and compatibility status.

**Lock gate rule:** CL OS may be locked when all items in this matrix are PASS or AMENDMENT-FLAGGED with a committed owner, resolution path, and execution-tracker entry. No unresolved FAIL items may remain.

**Source note:** This matrix is constructed from OS documents built across sessions. Items marked ⚠️ VERIFY require confirmation against the actual locked OS document by the consultant or engineering lead. Items marked ✅ PASS are structurally compatible based on available information.

---

## Summary

| OS / Authority | Signals TO CL OS | Signals FROM CL OS | Status |
|---|---|---|---|
| D&A OS v1.2 | 2 | 4 | ✅ AMT-03/04 CLOSED |
| Compensation OS v1.5 | 0 | 0 (for economics) | ✅ PASS — Compensation is recharge-event-driven, not stock-signal-driven. CL OS signals serve Capacity/Dashboard, not Compensation economics. |
| Quality OS v1.6 | 0 | 2 | ✅ PASS |
| Capacity & Coverage OS v1.1 | 0 | 2 | ✅ AMT-06 CLOSED |
| RECHARGE_VALIDATOR (system surface) | 2 | 0 | ✅ New binding (interim authority) |
| Enforcement & FPV OS v1.4 | 0 | 0 | ✅ REMOVED — acts through D&A + Exit chains |
| Exit OS v1.6 | 1 | 0 (indirect via Capacity) | ✅ AMT-07 CLOSED |
| Asset Custody OS v1.3 | 1 (evidence only) | 1 | ⚠️ VERIFY device-level vs connection-level |

**Post-Binding Decision Note:** Payment & Settlement OS removed (CSP settlement, not recharge). Enforcement OS removed (CSP posture, not connection holds). RECHARGE_VALIDATOR added as interim payment authority.

---

## 1. Demand & Allocation OS v1.2

### 1.1 Signals FROM D&A OS → TO CL OS

#### ALLOCATION_ACCEPTED

| Attribute | D&A OS Emits | CL OS Expects (E-02) | Compatible? |
|---|---|---|---|
| Event trigger | CSP accepts allocated connection | `ALLOCATION_ACCEPTED` event | ✅ |
| `connection_id` | UUID of the connection being allocated | Required, must match REQUESTED connection | ✅ |
| `csp_id` | Assigned CSP identifier | Required | ✅ |
| `allocation_id` | D&A internal reference | Required for traceability | ⚠️ VERIFY: Confirm D&A OS emits an `allocation_id` field. If not present in D&A OS signal schema, either add to D&A OS (amendment) or make conditional in CL OS. |
| `zone_id` | Zone where connection is allocated | Required | ✅ |
| `acceptance_timestamp` | When CSP accepted | Required, must be ≤ event timestamp | ⚠️ VERIFY: Confirm D&A OS captures and emits acceptance timestamp as separate field from event timestamp. |
| State assumption | D&A assumes connection exists and is awaiting allocation | CL OS requires connection in REQUESTED state | ✅ Compatible — CL OS rejects if not REQUESTED. |

#### REASSIGNMENT_COMPLETE

| Attribute | D&A OS Emits | CL OS Expects (E-16) | Compatible? |
|---|---|---|---|
| Event trigger | Connection reassigned to new CSP | `REASSIGNMENT_COMPLETE` event | ✅ |
| `connection_id` | UUID of reassigned connection | Required | ✅ |
| `old_csp_id` | Previous CSP | Required, must match current `csp_id` on connection | ✅ |
| `new_csp_id` | Newly assigned CSP | Required | ✅ |
| `reassignment_reason` | Why reassignment occurred | Required enum: EXIT_TRIGGERED, ENFORCEMENT_TRIGGERED, CAPACITY_TRIGGERED, QUALITY_TRIGGERED | ⚠️ VERIFY: Confirm D&A OS emits a reason field. If D&A OS uses different reason taxonomy, map to CL OS enum. |
| `allocation_id` | D&A reference for new assignment | Required for traceability | ⚠️ VERIFY: Same as above — confirm field exists. |
| State assumption | D&A assumes connection is active/assigned | CL OS requires ACTIVE or PAUSED state | ✅ Compatible — state persists through reassignment. |

### 1.2 Signals FROM CL OS → TO D&A OS

#### CL_CONNECTION_REQUESTED

| Attribute | CL OS Emits (S-01) | D&A OS Expects | Compatible? |
|---|---|---|---|
| Signal trigger | New connection object created in REQUESTED | D&A OS treats as new demand entering routing | ✅ |
| `connection_id` | New UUID | D&A OS uses as routing key | ✅ |
| `zone_id` | Requested zone | D&A OS uses for zone-eligible CSP selection | ✅ |
| `entry_reason` | `NEW` | ⚠️ VERIFY: D&A OS may not currently expect an `entry_reason` field on new requests. If not, D&A OS can safely ignore (additive field, not breaking). | ⚠️ Non-breaking |
| `service_address` | Physical address | D&A OS may use for routing proximity | ✅ |

#### CL_STATE_CHANGED (PENDING_INSTALL → REQUESTED, retry)

| Attribute | CL OS Emits (S-02) | D&A OS Expects | Compatible? |
|---|---|---|---|
| Signal trigger | Install failed, connection re-enters routing | D&A OS treats as retry demand | ✅ |
| `entry_reason` | `RETRY` | ⚠️ VERIFY: D&A OS may not currently distinguish NEW vs RETRY. CL OS requires D&A to read this field (not infer from state). If D&A OS doesn't consume it yet, this is an amendment item — D&A OS must add `entry_reason` consumption. | ⚠️ Likely amendment |
| `retry_count` | Current retry count | D&A OS P50 retry logic may reference this | ⚠️ VERIFY: Confirm D&A OS retry counter reads from CL OS signal vs maintains its own. Per parameter ownership rules, P78 (CL) and P50 (D&A) are orthogonal — D&A maintains its own counter. This field is informational for D&A, not authoritative. |

#### CL_DEACTIVATION_INITIATED / CL_CONNECTION_DEACTIVATED

| Attribute | CL OS Emits (S-07, S-08) | D&A OS Expects | Compatible? |
|---|---|---|---|
| Signal trigger | Connection entering deactivation or terminated | D&A OS must release allocation holds, reject late accepts | ✅ |
| `connection_id` | UUID | D&A OS uses to release allocation | ✅ |
| Hard gate | CL_CONNECTION_DEACTIVATED is a hard gate — D&A must reject any late ALLOCATION_ACCEPTED | ⚠️ VERIFY: Confirm D&A OS implements or can implement hard gate on DEACTIVATED connections. If D&A OS doesn't currently check connection state before emitting ALLOCATION_ACCEPTED, this is an integration requirement. | ⚠️ Integration item |

---

## 2. Compensation OS v1.5

### Verified Finding (March 6, 2026)

**Compensation OS is recharge-event-driven, not stock-signal-driven.**

Compensation OS v1.5 computes economics from valid recharge events, not from connection lifecycle transitions:
- Base Payout = C01 per valid 30-day ISP recharge event
- Bonus = recharge count in window × tier rate
- Compensation explicitly locked: *"'Active' for bonus purposes is defined as 'a valid ISP recharge event recognized in the evaluation window.' NOT stock snapshot."* (T-COMP-02)

Compensation's reads-from (§8.1): Quality OS, Enforcement OS, Asset Recovery OS, Exit OS, Recharge Validation System, Rate Card Governance. **D&A OS and CL OS are not listed as reads-from sources for economic computation.**

### 2.1 Signals FROM Compensation OS → TO CL OS

None.

### 2.2 Signals FROM CL OS → TO Compensation OS (Economic Computation)

**None required for v1.1.** Compensation does not consume CL OS signals for payout or bonus calculation. CL OS stock signals (ACTIVATED, PAUSED, DEACTIVATED) are not economic inputs to Compensation.

### 2.3 Indirect Economic Relationship

CL OS gates Compensation economics **indirectly** through the recharge validation chain:
```
CL OS → determines ACTIVE state
RECHARGE_VALIDATOR → validates recharge events only for ACTIVE connections
Compensation OS → computes entitlement from validated recharge events
```

CL OS signals are **economic eligibility gates**, not economic inputs. RECHARGE_VALIDATOR must not validate recharges for non-ACTIVE connections — that is the actual economic control point.

### 2.4 CL OS Signals Consumed by Compensation (Non-Economic)

CL OS signals may be consumed by Compensation for **visibility/operational purposes** (e.g., Dashboard display of connection stock), but not for payout computation.

If Compensation OS ever moves to stock-based economics (T-COMP-02 flip condition), CL OS signals become economically relevant. That would be a future Compensation OS amendment.

**Status: ✅ PASS — no CL OS signal contract needed for Compensation economic computation.**

---

## 3. Quality OS v1.6

### 3.1 Signals FROM Quality OS → TO CL OS

None. Quality OS measures SLA on ACTIVE connections but does not emit events that trigger CL OS transitions directly. Quality degradation may trigger Enforcement OS actions, which then emit holds to CL OS.

### 3.2 Signals FROM CL OS → TO Quality OS

#### CL_CONNECTION_ACTIVATED (measurement begins/resumes)

| Attribute | CL OS Emits (S-03) | Quality OS Expects | Compatible? |
|---|---|---|---|
| Signal trigger | Connection enters ACTIVE | Quality OS begins or resumes SLA measurement | ✅ |
| `connection_id` | UUID | Quality OS measures at connection level | ✅ |
| `csp_id` | Assigned CSP | Quality OS attributes SLA to this CSP | ✅ |
| `activation_source` | FIRST_ACTIVATION or RESUME | Quality OS may differentiate (fresh baseline vs resumed measurement) | ✅ Additive |

#### CL_CONNECTION_PAUSED (measurement pauses)

| Attribute | CL OS Emits (S-04) | Quality OS Expects | Compatible? |
|---|---|---|---|
| Signal trigger | Connection enters PAUSED | Quality OS pauses measurement — no SLA impact during pause | ✅ |
| `connection_id` | UUID | Quality OS stops measuring this connection | ✅ |

**Compatibility: ✅ PASS.** Quality OS reads connection state to decide measurement scope. CL OS signals provide exactly what Quality OS needs. No amendments required.

---

## 4. Capacity & Coverage OS v1.0

### 4.1 Signals FROM Capacity OS → TO CL OS

None directly. Capacity OS defines zones and caps but does not emit events that trigger CL OS transitions. Zone eligibility is consumed by D&A OS for routing, not by CL OS.

### 4.2 Signals FROM CL OS → TO Capacity OS

#### CL_CONNECTION_ACTIVATED / CL_CONNECTION_PAUSED / CL_DEACTIVATION_INITIATED

| Attribute | CL OS Emits | Capacity OS Expects | Compatible? |
|---|---|---|---|
| Signal trigger | Any transition affecting active count | Capacity OS adjusts active connection count per zone for P46 cap calibration | ✅ |
| `zone_id` | Provided on all signals | Capacity OS aggregates by zone | ✅ |
| "Active for capacity" definition | ACTIVE state only (per §4.1 canonical definition) | ✅ CONFIRMED — Capacity OS v1.1 §6.2 explicitly declares CL OS as active-count source, ACTIVE state only. | ✅ |

---

## 5. RECHARGE_VALIDATOR (System Surface Authority — Interim)

**Replaces:** Payment & Settlement OS v1.3 (which is CSP payout settlement, not customer recharge validity).

### 5.1 Signals FROM RECHARGE_VALIDATOR → TO CL OS

#### RECHARGE_EXPIRED

| Attribute | RECHARGE_VALIDATOR Emits | CL OS Expects (E-06) | Compatible? |
|---|---|---|---|
| Event trigger | Recharge period expired without renewal | `RECHARGE_EXPIRED` event with `source_os = RECHARGE_VALIDATOR` | ✅ New binding |
| `connection_id` | Per-connection event | Required — CL OS rejects non-per-connection events (INV-CLO-06) | ✅ By design |
| `recharge_reference_id` | Reference to expired recharge period | Required for traceability | ✅ By design |
| `expiry_timestamp` | When recharge period ended | Required | ✅ By design |

#### RECHARGE_CONFIRMED

| Attribute | RECHARGE_VALIDATOR Emits | CL OS Expects (E-09) | Compatible? |
|---|---|---|---|
| Event trigger | Valid recharge received | `RECHARGE_CONFIRMED` event with `source_os = RECHARGE_VALIDATOR` | ✅ New binding |
| `connection_id` | Per-connection event | Required | ✅ By design |
| `recharge_reference_id` | Reference to new recharge | Required | ✅ By design |
| `confirmation_timestamp` | When recharge confirmed valid | Required | ✅ By design |

### 5.2 Signals FROM CL OS → TO RECHARGE_VALIDATOR

None. RECHARGE_VALIDATOR does not consume CL OS signals.

### 5.3 Integration Requirements

- RECHARGE_VALIDATOR must be a deterministic machine emitter (payment gateway / recharge validation subsystem), not a human-operated surface.
- Must emit per-connection events with traceability fields.
- Interim authority: roadmap to Customer Recharge Authority OS (L1).
- Booking fee refund on REQUEST_EXPIRED: execution-layer logic consuming `CL_CONNECTION_DEACTIVATED`, not a RECHARGE_VALIDATOR responsibility.

**Status: ✅ PASS (new binding — no locked OS compatibility issue).**

---

## 6. Enforcement & FPV OS v1.4 — REMOVED AS CL OS EMITTER

**Per Binding Decision Note:** Enforcement OS does not emit per-connection events into CL OS. Enforcement OS operates at CSP posture level (restriction/suspension/FPV termination).

**How Enforcement affects connections (two chains):**

**Chain A (non-terminal — reassignment):**
Enforcement OS restricts/suspends CSP → D&A OS stops routing / reassigns connections → CL OS receives `REASSIGNMENT_COMPLETE` (attribute update, not state change).

**Chain B (terminal — deactivation):**
Enforcement OS issues FPV termination → Exit OS initiates exit flow (B2) → Exit OS emits `SYSTEM_DEACTIVATION` into CL OS → connection transitions to PENDING_DEACTIVATION.

**No direct CL OS inbound events from Enforcement OS in v1.1.**

SYSTEM_HOLD and ENFORCEMENT_HOLD_LIFTED removed from v1.0 and remain removed in v1.1. Reserved for future Connection Risk Hold Authority.

**Status: ✅ RESOLVED (removed).**

---

## 7. Exit OS v1.6

### 7.1 Signals FROM Exit OS → TO CL OS

**✅ AMT-07 CLOSED.** Exit OS v1.6 §7.2 defines the per-connection `SYSTEM_DEACTIVATION` emission contract.

#### EXIT_DEACTIVATION_TRIGGER (SYSTEM_DEACTIVATION)

| Attribute | Exit OS v1.6 Emits | CL OS Expects (E-12) | Compatible? |
|---|---|---|---|
| Event trigger | CSP exit requires connection deactivation (reallocation failed or B2 termination) | `SYSTEM_DEACTIVATION` with `trigger_os = EXIT_OS` | ✅ |
| `connection_id` | Per-connection UUID | Required | ✅ |
| `trigger_reference_id` | UUID pointing to Exit OS exit event record | Required for traceability | ✅ CONFIRMED — UUID type, no format concatenation |
| `exit_state` | Enum — exit state at which deactivation decision occurred | Additive metadata. CL OS may store for audit; lifecycle validation does not depend on it. Not a CL OS E-12 structural requirement. | ✅ Additive — no CL OS Appendix A amendment needed |
| State scope | ACTIVE, PAUSED, REQUESTED, PENDING_INSTALL | CL OS accepts from any non-terminal state (T6/T7/T10/T11) | ✅ Compatible |

### 7.1.1 Exit → CL Emission Contract (AMT-07 CLOSED)

**Payload (authoritative version in Exit OS v1.6 §7.2):**

| Field | Type | Required by CL OS | Description |
|---|---|---|---|
| `event_id` | UUID | Yes (E-12) | Unique idempotency key |
| `event_type` | string | Yes (E-12) | Fixed: `SYSTEM_DEACTIVATION` |
| `event_version` | string | Yes (E-12) | `"1.0"` |
| `source_os` | string | Yes (E-12) | `EXIT_OS` |
| `trigger_os` | string | Yes (E-12) | `EXIT_OS` |
| `connection_id` | UUID | Yes (E-12) | Target connection |
| `exit_csp_id` | UUID | Yes (E-12) | CSP whose exit caused this deactivation |
| `trigger_reference_id` | UUID | Yes (E-12) | Points to Exit OS exit event record. Traces to S0–S6 state machine. |
| `deactivation_reason` | enum | Yes (E-12) | `EXIT_REALLOCATION_FAILURE` or `ENFORCEMENT_TERMINAL_ACTION` |
| `exit_state` | enum | No — additive metadata | Exit state at deactivation decision. Exit OS emits for audit. CL OS stores but does not validate against it. Not in CL OS Appendix A E-12. |
| `timestamp` | ISO-8601 UTC | Yes (E-12) | Event emission time |

**Emission rules (summary):**
- One event per `connection_id`. No batches (INV-CLO-06).
- Scenario A (reallocation failure): emitted after D&A OS reroute failure, at/after S4 completion.
- Scenario B (B2 termination): emitted immediately — no minimum state restriction.
- CL OS transitions to PENDING_DEACTIVATION. Exit OS does not set DEACTIVATED directly.

#### EXIT_DEACTIVATION_TRIGGER (SYSTEM_DEACTIVATION)

### 7.2 Signals FROM CL OS → TO Exit OS

#### CL_DEACTIVATION_INITIATED / CL_CONNECTION_DEACTIVATED

| Attribute | CL OS Emits | Exit OS Expects | Compatible? |
|---|---|---|---|
| Signal trigger | Connection deactivated, coverage evaluation may change | Exit OS uses COVERAGE_STATE which depends on active connection count | ✅ Indirect — via Capacity OS |
| Note | Exit OS consumes COVERAGE_STATE from Capacity OS, which consumes active count from CL OS. The chain is CL OS → Capacity OS → Exit OS. No direct signal. | ✅ CONFIRMED — Exit OS v1.6 reads COVERAGE_STATE from Capacity OS v1.1. Exit OS does not directly consume CL OS signals. | ✅ Chain verified |

---

## 8. Asset Custody OS v1.3

### 8.1 Signals FROM Custody OS → TO CL OS

#### DEVICE_DEPLOYED

| Attribute | Custody OS Emits | CL OS Expects | Compatible? |
|---|---|---|---|
| Event trigger | Device physically installed at location | Supporting evidence only — NOT a state transition trigger | ✅ |
| `connection_id` | Per-connection / per-device | CL OS may use as verification component within INSTALLATION_COMPLETE | ✅ |
| CL OS rule | DEVICE_DEPLOYED is never sufficient alone to trigger PENDING_INSTALL → ACTIVE (§6.2, Appendix A E-03) | ✅ Clear boundary |

### 8.2 Signals FROM CL OS → TO Custody OS

#### CL_STATE_CHANGED (REQUESTED → PENDING_INSTALL)

| Attribute | CL OS Emits | Custody OS Expects | Compatible? |
|---|---|---|---|
| Signal trigger | CSP assigned, install phase begins | Custody OS: device deployment can begin | ✅ |
| `csp_id` | Assigned CSP | Custody OS associates device with CSP | ✅ |

#### CL_DEACTIVATION_INITIATED

| Attribute | CL OS Emits (S-07) | Custody OS Expects | Compatible? |
|---|---|---|---|
| Signal trigger | Connection entering deactivation | Custody OS initiates asset recovery | ✅ |
| `connection_id` | UUID | Custody OS identifies device by connection | ✅ |
| Note | CL OS reaching DEACTIVATED does not imply custody recovery succeeded. Custody OS continues its own process. | ⚠️ VERIFY: Confirm Custody OS can handle the case where CL OS reaches DEACTIVATED (via P77 timeout) before Custody OS completes recovery. Custody OS must not interpret DEACTIVATED as "recovery complete." | ⚠️ Semantic verify |

---

## Compatibility Summary

### ✅ PASS (no action needed)

| Item | OS Pair | Signal |
|---|---|---|
| Quality OS measurement | CL → Quality | CL_CONNECTION_ACTIVATED, CL_CONNECTION_PAUSED |
| Exit deactivation scope | Exit → CL | SYSTEM_DEACTIVATION now valid from all non-terminal states |
| Custody device evidence | Custody → CL | DEVICE_DEPLOYED as supporting evidence only |
| Custody deactivation trigger | CL → Custody | CL_DEACTIVATION_INITIATED |
| RECHARGE_VALIDATOR binding | RECHARGE_VALIDATOR → CL | RECHARGE_EXPIRED, RECHARGE_CONFIRMED (new binding, no locked OS conflict) |
| Enforcement removed | N/A | Enforcement OS removed as CL emitter; acts through D&A + Exit chains |

### ⚠️ VERIFY (compatible in principle, confirm field-level match against locked docs)

| Item | OS | What to Check | Risk if Wrong |
|---|---|---|---|
| `allocation_id` field | D&A OS | Does D&A emit an allocation reference ID? | Low — add field or make conditional |
| `acceptance_timestamp` field | D&A OS | Does D&A capture CSP acceptance time separately? | Low — use event timestamp as fallback |
| `entry_reason` consumption | D&A OS | Can D&A read NEW/RETRY field? | Medium — D&A amendment needed if it currently infers from state |
| Deactivation hard gate | D&A OS | Does D&A check connection state before late accepts? | Medium — integration item |
| "Active for capacity" definition | Capacity OS | Does Capacity OS count only ACTIVE against P46? | Medium — cap miscalculation if wrong |
| Exit OS reference traceability | Exit OS | Does Exit OS emit reference to S0–S6 state? | Low — traceability only |
| Signal chain CL → Capacity → Exit | Exit OS | Does Exit OS read from Capacity OS (indirect) or CL OS (direct)? | Low — chain documentation |
| Timeout recovery semantics | Custody OS | Does Custody OS handle CL DEACTIVATED before recovery complete? | Medium — semantic confusion |

### 🔴 CRITICAL (must resolve before production integration)

| Item | OS / Authority | Issue | Resolution |
|---|---|---|---|
| **Payment authority rebound** | RECHARGE_VALIDATOR | Payment & Settlement OS v1.4 cannot emit per-connection recharge events (it is CSP settlement). | **RESOLVED** — Rebound to RECHARGE_VALIDATOR (named system surface, interim). No locked OS amendment needed for CL OS lock. |
| **Enforcement removed** | Enforcement OS v1.4 | Enforcement OS operates at CSP posture level, not per-connection holds. | **RESOLVED** — SYSTEM_HOLD removed from v1.0. Enforcement acts through D&A (Chain A) and Exit OS (Chain B). |
| **Compensation double-decrement risk** | Compensation OS v1.5 | ~~CL OS emits CL_DEACTIVATION_INITIATED with `previous_state`.~~ | **✅ RESOLVED.** Verified: Compensation OS is recharge-event-driven, not stock-signal-driven. Double-decrement cannot occur because Compensation doesn't process stock +1/-1 signals. AMT-02 collapsed. |
| **ALLOC_STOCK_CHANGE ownership** | D&A OS / Compensation OS | **RESOLVED — Option A.** CL OS sole source of reassignment stock signals. | AMT-04. D&A amendment needed. Compensation does not consume stock signals for economics, but D&A must still stop emitting to prevent topology confusion in Capacity/Dashboard. |
| **Exit → CL emission contract** | Exit OS v1.6 | Exit OS is the sole OS-level SYSTEM_DEACTIVATION emitter into CL. | **✅ AMT-07 CLOSED.** Exit OS v1.6 §7.2 defines per-connection contract. `trigger_reference_id` is UUID. `exit_state` is additive metadata — not a CL OS validation requirement. |

---

## Amendment Items (Required for Lock Package)

These items require decisions or amendments to locked OSes. They do not block CL OS design lock but must be resolved before production integration. Per lock gate rule: each must have committed owner, resolution path, and execution-tracker entry.

| ID | OS Affected | Amendment | Priority | Blocks Integration? |
|---|---|---|---|---|
| **AMT-01** | ~~Payment OS v1.3~~ | **RESOLVED** — Payment OS removed as CL emitter. Rebound to RECHARGE_VALIDATOR per Binding Decision Note. | ~~Critical~~ Resolved | No |
| **AMT-02** | ~~Compensation OS v1.5~~ | **✅ RESOLVED.** Compensation is recharge-event-driven. Does not consume CL OS stock signals for economic computation. No `previous_state` check needed. RECHARGE_VALIDATOR is the economic control point — must not validate recharges for non-ACTIVE connections. | ~~Critical~~ Resolved | No |
| **AMT-03** | D&A OS v1.2 | ✅ CLOSED. Payload schemas formalized in D&A OS v1.2 Appendix A §A.1/A.2. | ~~High~~ Closed | No |
| **AMT-04** | D&A OS v1.2 | ✅ CLOSED. Stock suppression rule added to D&A OS v1.2 §7.2–7.3. CL OS emits `CL_CSP_CHANGED` for reassignment stock truth. | ~~High~~ Closed | No |
| **AMT-05** | ~~Compensation OS v1.5~~ | **✅ RESOLVED.** Compensation does not need CL OS stock signals. Economics are recharge-event-driven. No signal consumption contract needed between CL OS and Compensation OS. | ~~High~~ Resolved | No |
| **AMT-06** | Capacity OS v1.1 | ✅ CLOSED. CL OS declared as active-count source in Capacity OS v1.1 §6.2. Active = ACTIVE state only. | ~~Medium~~ Closed | No |
| **AMT-07** | Exit OS v1.6 | ✅ CLOSED. Per-connection `SYSTEM_DEACTIVATION` contract defined in Exit OS v1.6 §7.2. `trigger_reference_id` is UUID. `exit_state` is additive metadata, not a CL OS E-12 requirement. | ~~Critical~~ Closed | No |

---

## Version History

| Version | Date | Change |
|---|---|---|
| v0.1 | 2026-03-05 | Initial bilateral compatibility matrix. 8 locked OSes evaluated. 3 critical items flagged. 6 amendment items documented. |
| v0.2 | 2026-03-05 | Resolved AMT-03 (now AMT-04): Option A — CL OS sole source of reassignment stock signals. Strengthened AMT-02. |
| v0.3 | 2026-03-05 | Strengthened lock gate rule. |
| v0.4 | 2026-03-05 | Binding Decision Note applied. Payment → RECHARGE_VALIDATOR. Enforcement removed. AMT-07 elevated. |
| **v1.0** | **2026-03-06** | **LOCKED** with parent CL OS v1.0. Verified against 4 locked OS docs. Compensation recharge-event-driven finding. |
| **v1.1** | **2026-03-06** | **Amendment: Prepaid recharge model.** PAYMENT_SUSPENSION → RECHARGE_EXPIRED, PAYMENT_CLEARED → RECHARGE_CONFIRMED throughout. RECHARGE_VALIDATOR section updated. Per Amendment Scope Note. |
| **v1.2** | **2026-03-07** | **AMT-03/04/06/07 all closed.** §7.1 AMT-07 critical flag removed; formal emission contract table added. Old stub removed. `exit_state` correctly classified as additive traceability metadata — not a CL OS E-12 requirement. `trigger_reference_id` confirmed UUID type. §7.2 VERIFY flag on indirect Exit→Capacity→CL chain resolved ✅. Capacity OS active-count VERIFY resolved ✅. All OS version references updated (D&A v1.2, Exit v1.6, Capacity v1.1). |

**✅ This appendix is LOCKED (v1.1).** Changes require CL OS amendment process.
