# Connection Lifecycle OS — Appendix B: State Transition Verification Rules

**Parent Document:** Connection Lifecycle OS v1.1 (LOCKED)
**Status:** DRAFT v0.3 — Post-lock engineering artifact. Not governance-locked. Updated for OI-CLS-02 and OI-CLS-04 resolutions.
**Date:** March 6, 2026
**Purpose:** Provides engineering with the exact validation logic for each CL OS state transition. This is the bridge between governance (what must be true) and implementation (how to check it).

---

## How to Use This Document

For each transition (T1–T11), this appendix defines:
- **Pre-conditions:** what must be true before the transition can fire
- **Validation steps:** ordered checks the system must perform
- **Success path:** what happens if all checks pass
- **Rejection path:** what happens if any check fails
- **Test cases:** minimum set of tests to verify correctness

Governance rules are in CL OS v1.1. This appendix translates them into executable logic.

---

## T1: REQUESTED → PENDING_INSTALL

**Trigger event:** `ALLOCATION_ACCEPTED`

**Pre-conditions:**
1. Connection exists with `current_state = REQUESTED`
2. `connection_id` in event matches an existing connection
3. Connection is not DEACTIVATED (hard gate — REQUEST_EXPIRED may have fired)

**Validation steps:**
1. Check `event_id` not in processed events log → if duplicate, discard + log
2. Check `source_os = DEMAND_ALLOCATION_OS` → if wrong source, reject (FM-CLO-11)
3. Check `current_state = REQUESTED` → if wrong state, reject (FM-CLO-06)
4. Check `csp_id` is valid and eligible in Capacity OS zone
5. Check assignment is not expired (timestamp within acceptable window)

**Success path:**
- Set `current_state = PENDING_INSTALL`
- Set `csp_id` from event
- Set `state_timestamp` to event timestamp
- Start P74 timer (`T_install_window`)
- Emit `CL_STATE_CHANGED(REQUESTED → PENDING_INSTALL)`

**Rejection path:**
- Log rejection with: event_id, connection_id, current_state, rejection_reason
- Alert Dashboard OS if FM-CLO-06 or FM-CLO-11

**Minimum test cases:**
- ✅ Valid ALLOCATION_ACCEPTED for REQUESTED connection → transitions
- ❌ ALLOCATION_ACCEPTED for ACTIVE connection → rejected (wrong state)
- ❌ ALLOCATION_ACCEPTED for DEACTIVATED connection → rejected (hard gate)
- ❌ Duplicate event_id → discarded
- ❌ Wrong source_os → rejected

---

## T2: PENDING_INSTALL → ACTIVE

**Trigger event:** `CUSTOMER_INSTALLATION_CONFIRMED` (sole T2 gate — OI-CLS-02 founder decision, March 2026)

**Pre-conditions:**
1. Connection exists with `current_state = PENDING_INSTALL`
2. `csp_id` in event matches assigned CSP

**Validation steps:**
1. Check `event_id` not duplicate
2. Check `source = CUSTOMER_APP` → if wrong source, reject (FM-CLO-06)
3. Check `current_state = PENDING_INSTALL`
4. Check `confirmed_at` within P74 window from INSTALLATION_COMPLETE timestamp → if expired, reject + LOG_CONFIRMATION_EXPIRED
5. Check `connection_id` matches a connection in PENDING_INSTALL state

**Note (OI-CLS-02 — March 2026):** T2 gate changed from CSP-reported INSTALLATION_COMPLETE + device verification to customer app confirmation (CUSTOMER_INSTALLATION_CONFIRMED). INSTALLATION_COMPLETE from CSP App is no longer the trigger — it starts the P74 window. Customer confirmation within P74 is the sole activation gate.

**Success path:**
- Set `current_state = ACTIVE`
- Set `state_timestamp`
- Cancel P74 timer
- Emit `CL_CONNECTION_ACTIVATED(activation_source = INSTALLATION_COMPLETE)`
- Consumers: Compensation OS (indirect via recharge eligibility), Quality OS (measurement begins), Capacity OS (active count +1)

**State-scoped precedence:** If `INSTALLATION_COMPLETE` and `INSTALLATION_FAILED` arrive with identical timestamps, `INSTALLATION_COMPLETE` wins iff verification passes.

**Minimum test cases:**
- ✅ CUSTOMER_INSTALLATION_CONFIRMED within P74 window → ACTIVE, CL_CONNECTION_ACTIVATED emitted (activation_source=INSTALLATION_COMPLETE)
- ❌ CUSTOMER_INSTALLATION_CONFIRMED from wrong source (not CUSTOMER_APP) → rejected
- ❌ CUSTOMER_INSTALLATION_CONFIRMED after P74 window expires → rejected + LOG_CONFIRMATION_EXPIRED
- ❌ No CUSTOMER_INSTALLATION_CONFIRMED within P74 → P74 fires → INSTALLATION_FAILED → REQUESTED
- ❌ CUSTOMER_INSTALLATION_CONFIRMED on ACTIVE connection → discarded (duplicate)

---

## T3: PENDING_INSTALL → REQUESTED (Install Failure)

**Trigger event:** `INSTALLATION_FAILED`

**Pre-conditions:**
1. Connection in PENDING_INSTALL
2. If `failure_reason = TIMEOUT_P74`: source must be System (not execution surface)

**Validation steps:**
1. Check `event_id` not duplicate
2. Check `current_state = PENDING_INSTALL`
3. If `failure_reason = TIMEOUT_P74`: check `source_os ≠ EXECUTION_SURFACE`
4. Check `retry_count` < P78 → if exhausted, set `retry_exhausted = true`

**Success path:**
- Set `current_state = REQUESTED`
- Increment `retry_count`
- Cancel P74 timer
- Emit `CL_STATE_CHANGED(entry_reason = RETRY, retry_count = N)`
- If `retry_exhausted`: flag for ops review, reject further INSTALLATION_FAILED events

**Minimum test cases:**
- ✅ Valid install failure, retry count < P78 → REQUESTED with RETRY
- ✅ P74 timeout (system-generated) → REQUESTED
- ❌ TIMEOUT_P74 from execution surface → rejected
- ❌ retry_count ≥ P78 → retry_exhausted, further failures rejected

---

## T4: ACTIVE → PAUSED

**Trigger event:** `RECHARGE_EXPIRED` (only implemented trigger in v1.1)

**Pre-conditions:**
1. Connection in ACTIVE state

**Validation steps:**
1. Check `event_id` not duplicate
2. Check `source_os = RECHARGE_VALIDATOR` → if wrong source, reject
3. Check `current_state = ACTIVE` → if already PAUSED, drop + log (idempotent no-op)
4. If DEACTIVATED/REQUESTED/PENDING_INSTALL → reject

**Success path:**
- Set `current_state = PAUSED`
- Set `pause_reason = RECHARGE_EXPIRED`
- Start P76 timer
- Emit `CL_CONNECTION_PAUSED(pause_reason=RECHARGE_EXPIRED)`

**Minimum test cases:**
- ✅ RECHARGE_EXPIRED on ACTIVE → PAUSED
- ❌ RECHARGE_EXPIRED from CUSTOMER_APP → rejected (wrong source)
- ❌ RECHARGE_EXPIRED on already-PAUSED → idempotent no-op
- ❌ RECHARGE_EXPIRED on DEACTIVATED → rejected

---

## T5: PAUSED → ACTIVE (Resume)

**Trigger event:** `RECHARGE_CONFIRMED` (only implemented trigger in v1.1)

**Pre-conditions:**
1. Connection in PAUSED state

**Validation steps:**
1. Check `event_id` not duplicate
2. Check `source_os = RECHARGE_VALIDATOR`
3. Check `current_state = PAUSED` → if already ACTIVE, drop + log (idempotent no-op)

**Success path:**
- Set `current_state = ACTIVE`
- Clear `pause_reason`
- Cancel P76 timer
- Emit `CL_CONNECTION_ACTIVATED(activation_source = RECHARGE_CONFIRMED)`

**Minimum test cases:**
- ✅ RECHARGE_CONFIRMED on PAUSED → ACTIVE
- ❌ RECHARGE_CONFIRMED on already-ACTIVE → idempotent no-op
- ❌ RECHARGE_CONFIRMED from wrong source → rejected
- ❌ RECHARGE_CONFIRMED on DEACTIVATED → rejected

---

## T6: ACTIVE → PENDING_DEACTIVATION

**Trigger event:** `USER_DEACTIVATION_REQUEST` or `SYSTEM_DEACTIVATION`

**Validation steps:**
1. Standard checks (duplicate, source authority, state)
2. SYSTEM_DEACTIVATION: verify source is Exit OS or timeout engine (not Enforcement OS, not execution surface)
3. SYSTEM_DEACTIVATION: verify `trigger_reference_id` present and valid

**Success path:**
- Set `current_state = PENDING_DEACTIVATION`
- Start P77 timer
- Emit `CL_DEACTIVATION_INITIATED(previous_state = ACTIVE)`
- Stock-consuming systems (Capacity OS, Dashboard OS) must check `previous_state`: if ACTIVE → decrement active count; if PAUSED → no additional decrement (already decremented on pause). Compensation OS does not consume stock signals — it computes economics from recharge events.

**Minimum test cases:**
- ✅ USER_DEACTIVATION_REQUEST on ACTIVE → PENDING_DEACTIVATION
- ✅ SYSTEM_DEACTIVATION from Exit OS → PENDING_DEACTIVATION
- ❌ SYSTEM_DEACTIVATION from Enforcement OS → rejected
- ❌ SYSTEM_DEACTIVATION missing trigger_reference_id → rejected

---

## T7: PAUSED → PENDING_DEACTIVATION

**Same as T6 but:**
- Also triggered by `PAUSE_DURATION_EXCEEDED` (P76 timeout)
- `previous_state = PAUSED` → consumers note no additional stock decrement
- Clear `pause_reason` (no longer relevant in deactivation)

**Minimum test cases:**
- ✅ USER_DEACTIVATION on PAUSED → PENDING_DEACTIVATION
- ✅ P76 timeout → PENDING_DEACTIVATION
- ✅ RECHARGE_CONFIRMED at same timestamp as P76 → recharge wins (precedence rule)

---

## T8: PENDING_DEACTIVATION → DEACTIVATED

**Trigger event:** `DEACTIVATION_COMPLETE`

**Validation steps:**
1. Check `current_state = PENDING_DEACTIVATION`
2. Check `completion_type`: ALL_CONFIRMED or TIMEOUT_P77
3. If TIMEOUT_P77: deactivation proceeds regardless of downstream confirmation status

**Success path:**
- Set `current_state = DEACTIVATED` (terminal, immutable)
- Set `deactivated_at`
- Compute `total_active_duration` and `total_pause_duration`
- Cancel P77 timer
- Emit `CL_CONNECTION_DEACTIVATED`

**Critical:** DEACTIVATED does NOT mean downstream succeeded. Custody/Compensation continue independently.

**Minimum test cases:**
- ✅ ALL_CONFIRMED → DEACTIVATED
- ✅ TIMEOUT_P77 with partial confirmations → DEACTIVATED anyway
- ❌ DEACTIVATION_COMPLETE on ACTIVE → rejected (wrong state)

---

## T9: REQUESTED → DEACTIVATED

**Trigger event:** `REQUEST_EXPIRED` or `USER_CANCELLATION`

**Validation steps:**
1. Check `current_state = REQUESTED`
2. USER_CANCELLATION: only from CUSTOMER_APP, only in REQUESTED (not PENDING_INSTALL)

**Success path:**
- Set `current_state = DEACTIVATED`
- Emit `CL_CONNECTION_DEACTIVATED(completion_type = PRE_INSTALL)`
- D&A OS must release allocation holds and reject late accepts

**Minimum test cases:**
- ✅ P75 timeout → DEACTIVATED
- ✅ USER_CANCELLATION → DEACTIVATED
- ✅ REQUEST_EXPIRED vs concurrent ALLOCATION_ACCEPTED → REQUEST_EXPIRED wins (precedence)
- ❌ USER_CANCELLATION on PENDING_INSTALL → rejected

---

## T10: REQUESTED → PENDING_DEACTIVATION (System Kill)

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
- ✅ SYSTEM_DEACTIVATION from Exit OS on REQUESTED → PENDING_DEACTIVATION
- ❌ SYSTEM_DEACTIVATION from execution surface → rejected
- ❌ SYSTEM_DEACTIVATION from Enforcement OS → rejected

---

## T11: PENDING_INSTALL → PENDING_DEACTIVATION (System Kill)

**Same as T10 but:**
- `current_state = PENDING_INSTALL`
- Custody OS may need to initiate device recovery if deployment started

**Minimum test cases:**
- ✅ SYSTEM_DEACTIVATION from Exit OS on PENDING_INSTALL → PENDING_DEACTIVATION
- ❌ SYSTEM_DEACTIVATION missing trigger_reference_id → rejected

---

## Global Validation Rules

### Event Ordering
When multiple events arrive same cycle:
1. Deactivation + expiry events (highest priority)
2. Recharge expiry events (RECHARGE_EXPIRED)
3. Recharge confirmation events (RECHARGE_CONFIRMED)
4. Pause timeout (PAUSE_DURATION_EXCEEDED)
5. Lifecycle progression (ALLOCATION_ACCEPTED, INSTALLATION_COMPLETE)

Same type + same timestamp: lexicographic `event_id` tiebreak.

### Degraded Mode
- Upstream-verification-dependent transitions: queue (don't execute)
- Internal timeouts (P74–P77): always execute
- Queued events preserve original event_id + timestamp
- Re-evaluate in chronological order on recovery

### Source Authority Check (Every Event)
Every inbound event must pass Source Authority Matrix check (Appendix A). Unauthorized source → reject + log + alert.

---

## Version History

| Version | Date | Change |
|---|---|---|
| v0.1 | 2026-03-06 | Initial draft. All 11 transitions. |
| v0.2 | 2026-03-06 | v1.1 amendment: T4/T5 simplified for prepaid recharge model (RECHARGE_EXPIRED/CONFIRMED). Hold_flags removed. Event ordering updated. |
| v0.3 | 2026-03-12 | OI-CLS-04 fix: activation_source enum corrected throughout — FIRST_ACTIVATION → INSTALLATION_COMPLETE, RESUME → RECHARGE_CONFIRMED (ESR v2.3 authoritative). OI-CLS-02 fix: T2 trigger changed from INSTALLATION_COMPLETE (CSP-reported) to CUSTOMER_INSTALLATION_CONFIRMED (customer app). Validation steps updated. Test cases updated. |
