# Connection Lifecycle OS — Appendix A: Event Payload Specifications

**Parent Document:** Connection Lifecycle OS v1.1 (LOCKED)
**Status:** LOCKED
**Date:** March 6, 2026

---

## Purpose

This appendix defines the exact payload schema for every inbound event and outbound signal in CL OS. These are the structural contracts that adjacent OSes and execution surfaces must conform to. No ad hoc field invention is permitted after lock.

**Rules:**
- All fields marked **required** must be present. Missing required fields → event rejected (FM-CLO-07).
- All fields marked **conditional** must be present when their condition applies.
- `event_id` is the global idempotency key for all inbound events (INV-CLO-10).
- `signal_id` is the global unique identifier for all outbound signals.
- All timestamps are ISO-8601 UTC.
- All IDs are system-generated UUIDs (INV-CLO-05 for `connection_id`).
- Event history is append-only and immutable (INV-CLO-13).
- **Timestamp tie-breaking:** When multiple events share identical timestamps for the same connection, the precedence order from §7.5 applies. If both `event_type` and `timestamp` are identical (true duplicate type), `event_id` lexicographic order determines processing order as a deterministic tie-breaker.

---

## Part 1: Inbound Event Payloads

### Base Schema (All Inbound Events)

Every inbound event MUST include these fields:

| Field | Type | Required | Description |
|---|---|---|---|
| `event_id` | string (UUID) | Required | Unique idempotency key. Idempotency is enforced per `connection_id + event_id` — duplicate events with the same `event_id` for the same connection are logged and discarded without altering state. |
| `event_type` | enum | Required | One of the 17 event types defined in §7.3. |
| `connection_id` | string (UUID) | Required (except E-01) | Target connection object. Must match an existing connection. **Exception:** For `CONNECTION_REQUEST` (E-01), this field must be absent — CL OS generates a new `connection_id` on receipt. |
| `timestamp` | string (ISO-8601 UTC) | Required | Event origination time. Used for ordering and precedence. |
| `source_os` | string | Required | Originating OS identifier or `"EXECUTION_SURFACE"`. |
| `source_surface` | string | Conditional | Required when `source_os = "EXECUTION_SURFACE"`. One of: `CUSTOMER_APP`, `CSP_APP`, `OPS_SYSTEM`. |
| `event_version` | string | Required | Schema version for this event type, using semantic versioning (e.g., `"1.0"`, `"1.1"`, `"2.0"`). Consumers must reject events with unsupported major versions and may accept higher minor versions if unknown fields are safely ignored. Field additions must be backward compatible and must not change existing field semantics. This enables event schema evolution without breaking existing consumers. |

### Source Authority Matrix

This matrix defines the only permitted emitters for each event type. Any event received from a source not listed for that event type is rejected, logged, and alerts Dashboard OS.

Not all sources may emit all event types. This matrix enforces governance boundaries — execution surfaces cannot spoof OS-layer events.

| Event Type | Execution Surfaces (CUSTOMER_APP, CSP_APP, OPS_SYSTEM) | D&A OS | RECHARGE_VALIDATOR (system surface) | Exit OS | Custody OS | System (timeout engine) |
|---|---|---|---|---|---|---|
| `CONNECTION_REQUEST` | ✅ CUSTOMER_APP | — | — | — | — | — |
| `ALLOCATION_ACCEPTED` | — | ✅ | — | — | — | — |
| `INSTALLATION_COMPLETE` | ✅ CSP_APP | — | — | — | — | — |
| `INSTALLATION_FAILED` | ✅ CSP_APP (except TIMEOUT_P74) | — | — | — | — | ✅ (TIMEOUT_P74 only) |
| `USER_DEACTIVATION_REQUEST` | ✅ CUSTOMER_APP | — | — | — | — | — |
| `USER_CANCELLATION` | ✅ CUSTOMER_APP | — | — | — | — | — |
| `RECHARGE_EXPIRED` | ❌ Rejected | — | ✅ (ONLY) | — | — | — |
| `RECHARGE_CONFIRMED` | ❌ Rejected | — | ✅ (ONLY) | — | — | — |
| `SYSTEM_DEACTIVATION` | ❌ Rejected | — | — | ✅ | — | ✅ |
| `DEACTIVATION_COMPLETE` | — | — | — | — | — | ✅ |
| `REQUEST_EXPIRED` | — | — | — | — | — | ✅ |
| `REASSIGNMENT_COMPLETE` | — | ✅ | — | — | — | — |
| `PAUSE_DURATION_EXCEEDED` | — | — | — | — | — | ✅ |

**Removed from v1.0:** `SYSTEM_HOLD` and `ENFORCEMENT_HOLD_LIFTED` (SYSTEM_HOLD reserved for future minor bump once Connection Risk Hold Authority exists). Payment OS and Enforcement OS removed as emitter columns (Payment OS is CSP settlement; Enforcement OS is CSP-level posture — neither emits per-connection events into CL OS).

**Enforcement rule:** CL OS must validate `source_os` and `source_surface` against this matrix for every inbound event. An event from an unauthorized source is rejected, logged, and alerts Dashboard OS. This is a hard governance boundary — no exception path.

---

### E-01: CONNECTION_REQUEST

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
- `zone_id` must exist in Capacity OS ZONE_DEFINITION. If invalid → event rejected.
- CL OS trusts execution-layer validation for `customer_id`; an invalid `customer_id` is a contract violation by the source, not a CL OS validation failure.
- No duplicate `CONNECTION_REQUEST` for same `customer_id` + `service_address` + `plan_id` within a configurable dedup window (implementation-defined, not OS-governed).

**Emits:** `CL_CONNECTION_REQUESTED`

---

### E-02: ALLOCATION_ACCEPTED

D&A OS confirms CSP has accepted the assignment.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `csp_id` | string (UUID) | Required | Assigned CSP. |
| `allocation_id` | string (UUID) | Required | D&A OS allocation reference for traceability. |
| `zone_id` | string | Required | Confirmed service zone. |
| `acceptance_timestamp` | string (ISO-8601 UTC) | Required | When CSP accepted. Must be ≤ `timestamp`. |

**Validation rules:**
- `connection_id` must be in REQUESTED state. Otherwise → rejected (FM-CLO-06).
- `connection_id` must not be DEACTIVATED (hard gate per T9 — REQUEST_EXPIRED may have fired).
- `csp_id` must be a valid, non-suspended CSP in Capacity OS zone eligibility.

**Emits:** `CL_STATE_CHANGED(REQUESTED → PENDING_INSTALL)`

---

### E-03: INSTALLATION_COMPLETE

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
- `connection_id` must be in PENDING_INSTALL state. Otherwise → rejected.
- `csp_id` must match the CSP assigned in ALLOCATION_ACCEPTED. Mismatch → rejected.
- `install_timestamp` must be within P74 (`T_install_window`) of PENDING_INSTALL entry. Otherwise → rejected (treated as timeout).
- `verification_evidence.verified` must be `true`. If `false` or missing → treated as INSTALLATION_FAILED.
- `verification_evidence.method` must correspond to the declared `verification_type`. Mismatched combinations (e.g., `verification_type = DEVICE_HANDSHAKE` with `verification_evidence.method = "customer_sms"`) are rejected as malformed payloads.
- State-scoped precedence (§7.5): if `INSTALLATION_COMPLETE` and `INSTALLATION_FAILED` share timestamp, COMPLETE wins iff verification passes (i.e., `verification_evidence.verified == true`); otherwise INSTALLATION_FAILED applies.

**Emits:** `CL_CONNECTION_ACTIVATED`

**Note on DEVICE_DEPLOYED:** Custody OS `DEVICE_DEPLOYED` events are supporting evidence only and must not emit any CL state transition or stock signal. `DEVICE_DEPLOYED` is never sufficient alone to trigger PENDING_INSTALL → ACTIVE. It may serve as one component of `verification_evidence` within an `INSTALLATION_COMPLETE` event.

---

### E-04: INSTALLATION_FAILED

Installation could not be completed. Connection returns to REQUESTED for retry.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `csp_id` | string (UUID) | Required | CSP who attempted installation. |
| `failure_reason` | enum | Required | `CSP_REPORTED_FAILURE`, `TIMEOUT_P74`, `VERIFICATION_FAILED`, `CUSTOMER_REFUSED`, `ACCESS_DENIED`. **`TIMEOUT_P74` is system-generated only** — execution surfaces may not emit this reason. If received from an execution surface with `failure_reason = TIMEOUT_P74` → rejected. |
| `failure_detail` | string | Optional | Free-text detail for audit. Not consumed structurally. |
| `retry_count` | integer | Required | Current count of PENDING_INSTALL → REQUESTED cycles for this `connection_id`. |

**Validation rules:**
- `connection_id` must be in PENDING_INSTALL state. Otherwise → rejected.
- If `retry_count` ≥ P78 (`N_install_retry_max`): event is accepted for this transition, but connection enters REQUESTED with a `retry_exhausted = true` flag. Further `INSTALLATION_FAILED` events for this connection are rejected (no silent retry loop per FM-CLO-02). New attempt requires new `CONNECTION_REQUEST`.

**Emits:** `CL_STATE_CHANGED(PENDING_INSTALL → REQUESTED)` with `entry_reason = RETRY`, `retry_count`.

---

### E-05: USER_PAUSE_REQUEST — REMOVED FROM v1.1

**Removed.** No customer-facing "pause feature" exists in v1.1. PAUSED is a structural lifecycle state entered only via `RECHARGE_EXPIRED`. If customer-initiated pause is introduced in the future, this event will be re-added via amendment.

---

### E-06: RECHARGE_EXPIRED

RECHARGE_VALIDATOR signals that the recharge period has expired without renewal for this connection.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | `source_os` = `"RECHARGE_VALIDATOR"` |
| `recharge_reference_id` | string (UUID) | Required | Reference to the expired recharge period for traceability. |
| `expiry_timestamp` | string (ISO-8601 UTC) | Required | When the recharge period ended. |

**Validation rules:**
- `connection_id` must be in ACTIVE state. If already PAUSED → drop + log (idempotent no-op). If DEACTIVATED/REQUESTED/PENDING_INSTALL → rejected.
- Must be a per-connection event (INV-CLO-06).
- `source_os` must be `RECHARGE_VALIDATOR` — execution surfaces and other OSes rejected.

**On ACTIVE → PAUSED transition:**
- Sets `pause_reason = RECHARGE_EXPIRED`.
- Starts P76 timer.

**Emits:** `CL_CONNECTION_PAUSED(connection_id, csp_id, pause_reason=RECHARGE_EXPIRED, timestamp)`

---

### E-07: SYSTEM_HOLD — REMOVED FROM v1.0

**Reserved for future minor version bump.** SYSTEM_HOLD will be re-introduced when a Connection Risk Hold Authority is defined (customer fraud, device investigation, safety incidents). Adding SYSTEM_HOLD must be backward-compatible per INV-CLO-14.

---

### E-08: USER_RESUME_REQUEST — REMOVED FROM v1.1

**Removed.** No customer-facing "pause feature" or explicit resume action exists in v1.1. Resume is triggered by `RECHARGE_CONFIRMED` — the customer recharges, and service resumes. If customer-initiated resume is introduced in the future, this event will be re-added via amendment.

---

### E-09: RECHARGE_CONFIRMED

RECHARGE_VALIDATOR signals a valid recharge received for this connection.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | `source_os` = `"RECHARGE_VALIDATOR"` |
| `recharge_reference_id` | string (UUID) | Required | Reference to the new recharge for traceability. |
| `confirmation_timestamp` | string (ISO-8601 UTC) | Required | When the recharge was confirmed valid. |
| `recharge_period_days` | integer | Required | Duration of the recharge period (e.g., 28 days). |

**Validation rules:**
- `connection_id` must be in PAUSED state. If already ACTIVE → drop + log (idempotent no-op). If DEACTIVATED → rejected.
- `source_os` must be `RECHARGE_VALIDATOR`.

**On PAUSED → ACTIVE transition:**
- Clears `pause_reason`.
- Cancels P76 timer.

**Emits:** `CL_CONNECTION_ACTIVATED(connection_id, csp_id, zone_id, timestamp, activation_source=RESUME)`

---

### E-10: ENFORCEMENT_HOLD_LIFTED — REMOVED FROM v1.0

**Removed.** Enforcement OS does not emit per-connection holds. Enforcement affects connections via D&A OS (Chain A: reassignment) and Exit OS (Chain B: system deactivation). Will be re-introduced with SYSTEM_HOLD if a Connection Risk Hold Authority is defined in a future version.

---

### E-11: USER_DEACTIVATION_REQUEST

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

### E-12: SYSTEM_DEACTIVATION

System-triggered permanent termination (automated only — see §7.3 "System" source definition).

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `trigger_os` | string | Required | Which OS triggered: `EXIT_OS`, `ENFORCEMENT_OS`. |
| `trigger_reference_id` | string (UUID) | Required | Reference to the triggering event in the source OS. |
| `deactivation_reason` | enum | Required | `EXIT_REALLOCATION_FAILURE`, `ENFORCEMENT_TERMINAL_ACTION`, `SYSTEM_TIMEOUT`. |

**Validation rules:**
- `connection_id` must be in any non-terminal state: REQUESTED, PENDING_INSTALL, ACTIVE, or PAUSED. If DEACTIVATED or PENDING_DEACTIVATION → rejected.
- `trigger_os` must be a recognized OS identifier. **Source restriction (hard):** `SYSTEM_DEACTIVATION` may only be emitted by Exit OS or the internal timeout engine. Enforcement OS does not emit directly into CL OS (acts through Exit OS chain). If `source_os = "EXECUTION_SURFACE"` → rejected. If `source_os = "ENFORCEMENT_OS"` → rejected. Ops tooling may not emit this event directly — ops must request through Exit OS.
- **Mandatory traceability (hard):** `trigger_reference_id` is required and must point to a real upstream record in the source OS. Missing or invalid reference → rejected.
- `deactivation_reason` must be one of the enumerated structural reasons. No free text. No custom reasons.

**Emits:** `CL_DEACTIVATION_INITIATED`

---

### E-13: DEACTIVATION_COMPLETE

All downstream processes confirmed (or timeout P77 reached).

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `completion_type` | enum | Required | `ALL_CONFIRMED` (all downstream processes confirmed) or `TIMEOUT_P77` (deactivation timeout reached). |
| `custody_confirmed` | boolean | Required | Whether Custody OS confirmed asset recovery. |
| `compensation_confirmed` | boolean | Required | Whether Compensation OS confirmed settlement. |
| `completion_timestamp` | string (ISO-8601 UTC) | Required | When deactivation finalized. |

**Validation rules:**
- `connection_id` must be in PENDING_DEACTIVATION state.
- If `completion_type = TIMEOUT_P77`: CL OS transitions to DEACTIVATED regardless of `custody_confirmed` / `compensation_confirmed` values. Downstream OSes continue their own processes independently (per T8 note).

**Emits:** `CL_CONNECTION_DEACTIVATED`

---

### E-14: REQUEST_EXPIRED

System timeout — no allocation within P75 window.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `expiry_reason` | enum | Required | `TIMEOUT_P75` (standard expiry) or `NO_ELIGIBLE_CSP` (Capacity OS confirmed no capacity). |
| `elapsed_duration` | string (ISO-8601 duration) | Required | Time elapsed since CONNECTION_REQUEST. |

**Validation rules:**
- `connection_id` must be in REQUESTED state.
- Precedence: REQUEST_EXPIRED outranks concurrent ALLOCATION_ACCEPTED at same timestamp (§7.5).

**Emits:** `CL_CONNECTION_DEACTIVATED` with `completion_type = PRE_INSTALL`. D&A OS must release any pending allocation holds and reject late accepts (T9). Downstream consumers must interpret `PRE_INSTALL` to mean no active service was ever delivered — no settlement, no custody recovery, only potential booking fee refund (Payment OS).

---

### E-15: USER_CANCELLATION

Customer cancels before installation.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `customer_id` | string (UUID) | Required | Must match the `customer_id` on the connection object. |
| `cancellation_reason` | enum | Required | `CUSTOMER_CHOICE`, `CHANGED_MIND`, `FOUND_ALTERNATIVE`, `OTHER`. |

**Validation rules:**
- `connection_id` must be in REQUESTED state. If in PENDING_INSTALL or later → rejected (must use USER_DEACTIVATION_REQUEST instead).

**Emits:** `CL_CONNECTION_DEACTIVATED` with `completion_type = PRE_INSTALL`.

---

### E-16: REASSIGNMENT_COMPLETE

D&A OS confirms connection reassigned to new CSP.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `old_csp_id` | string (UUID) | Required | Previous CSP. |
| `new_csp_id` | string (UUID) | Required | Newly assigned CSP. |
| `reassignment_reason` | enum | Required | `EXIT_TRIGGERED`, `ENFORCEMENT_TRIGGERED`, `CAPACITY_TRIGGERED`, `QUALITY_TRIGGERED`. |
| `allocation_id` | string (UUID) | Required | D&A OS allocation reference for new assignment. |

**Validation rules:**
- `connection_id` must be in ACTIVE or PAUSED state (state persists through reassignment per §4.4).
- `old_csp_id` must match current `csp_id` on connection object. Mismatch → rejected + alert.
- This is an attribute update, NOT a state transition. `csp_id` updates; `current_state` does not change.
- Reassignment does not alter `pause_reason`. If connection is PAUSED, the pause persists through reassignment unchanged.

**Emits:** `CL_CSP_CHANGED`

---

### E-17: PAUSE_DURATION_EXCEEDED

System timeout — pause exceeded P76 maximum.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `pause_start_timestamp` | string (ISO-8601 UTC) | Required | When ACTIVE → PAUSED first occurred (P76 timer start). |
| `elapsed_duration` | string (ISO-8601 duration) | Required | Time elapsed since pause start. |
| `pause_reason` | string | Required | Reason for pause at time of expiry (in v1.1: `RECHARGE_EXPIRED`). |

**Validation rules:**
- `connection_id` must be in PAUSED state.
- Precedence: clearance events outrank PAUSE_DURATION_EXCEEDED at same timestamp (§7.5 rule — clearance at priority #3, pause timeout at priority #4). If `USER_DEACTIVATION_REQUEST` and `PAUSE_DURATION_EXCEEDED` share identical timestamps, `USER_DEACTIVATION_REQUEST` takes precedence (deactivation events at priority #1).
- P76 timer is anchored to first ACTIVE → PAUSED transition, not reset on hold addition (§5 P76 rule).

**Emits:** `CL_DEACTIVATION_INITIATED`

---

## Part 2: Outbound Signal Payloads

### Base Schema (All Outbound Signals)

Every outbound signal MUST include these fields:

| Field | Type | Required | Description |
|---|---|---|---|
| `signal_id` | string (UUID) | Required | Unique signal identifier. |
| `signal_type` | enum | Required | One of the signal types defined in §7.4. |
| `connection_id` | string (UUID) | Required | Connection this signal pertains to. |
| `timestamp` | string (ISO-8601 UTC) | Required | When signal was emitted (= transition timestamp). |
| `previous_state` | enum | Conditional | Connection state before transition. Required for state transitions. Not present for attribute updates. |
| `new_state` | enum | Conditional | Connection state after transition. Required for state transitions. Not present for attribute updates. |
| `csp_id` | string (UUID) | Required | Currently assigned CSP (`null` if REQUESTED and not yet allocated). |
| `zone_id` | string | Required | Connection's zone. |
| `triggered_by_event_id` | string (UUID) | Required | The `event_id` of the inbound event that caused this signal. Full traceability. |

---

### S-01: CL_CONNECTION_REQUESTED

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `customer_id` | string (UUID) | Required | Customer who requested. |
| `service_address` | object | Required | Physical address (passthrough from CONNECTION_REQUEST). |
| `plan_id` | string | Required | Requested plan. |
| `entry_reason` | enum | Required | `NEW`. Always NEW for this signal. |

**Consumed by:** D&A OS (enters routing as new demand).

---

### S-02: CL_STATE_CHANGED

Generic state transition signal. Subscribed by all OSes.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `transition_type` | string | Required | Human-readable transition identifier: `T1` through `T9` per §4.3. |
| `entry_reason` | enum | Conditional | Required when `new_state = REQUESTED`: `NEW` or `RETRY`. |
| `retry_count` | integer | Conditional | Required when `entry_reason = RETRY`. Current retry count. |
| `metadata` | object | Optional | Transition-specific context. Not structurally consumed — for audit and Dashboard OS. |

**Consumed by:** All subscribed OSes. D&A OS MUST read `entry_reason` field when `new_state = REQUESTED` — must not infer from `previous_state`.

---

### S-03: CL_CONNECTION_ACTIVATED

Emitted on any transition INTO ACTIVE state (from PENDING_INSTALL or from PAUSED).

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `activation_source` | enum | Required | `FIRST_ACTIVATION` (PENDING_INSTALL → ACTIVE) or `RESUME` (PAUSED → ACTIVE). |
| `device_id` | string (UUID) | Conditional | Required on `FIRST_ACTIVATION`. Device attached to connection. |

**Consumed by:**
- Compensation OS: stock +1. MUST process only once per signal (idempotency on `signal_id`).
- Quality OS: measurement begins (or resumes).
- Capacity OS: active count +1 per zone.

---

### S-04: CL_CONNECTION_PAUSED

Emitted on ACTIVE → PAUSED transition.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `pause_reason` | string | Required | Reason for pause. In v1.1: `RECHARGE_EXPIRED`. |

**Consumed by:**
- Capacity OS: active count −1 per zone.
- Quality OS: measurement pauses.
- Dashboard OS: stock visibility.

---

### S-05: CL_HOLD_ADDED — REMOVED FROM v1.1

**Removed.** No composable hold_flags in v1.1. Single pause trigger means no hold additions to already-PAUSED connections.

---

### S-06: CL_HOLD_REMOVED — REMOVED FROM v1.1

**Removed.** No composable hold_flags in v1.1. Resume is a single event (RECHARGE_CONFIRMED), not a hold clearance.

---

### S-07: CL_DEACTIVATION_INITIATED

Emitted on any transition INTO PENDING_DEACTIVATION.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `deactivation_reason` | enum | Required | Passthrough from triggering event: `CUSTOMER_CHOICE`, `EXIT_REALLOCATION_FAILURE`, `ENFORCEMENT_TERMINAL_ACTION`, `PAUSE_DURATION_EXCEEDED`, etc. |
| `deactivation_source` | enum | Required | `USER_INITIATED` or `SYSTEM_INITIATED`. |
| `hold_flags_at_deactivation` | array of strings | Conditional | Required if transitioning from PAUSED. Snapshot of hold flags. |

**Consumed by:**
- Compensation OS: stock −1 (if from ACTIVE) + settlement triggered. If from PAUSED, stock already decremented — no additional decrement.
- Custody OS: asset recovery initiated.
- D&A OS: allocation released.
- Capacity OS: active count −1 (if from ACTIVE). If from PAUSED, already decremented.

**Critical rule:** This signal includes a `from_state` indicator (via `previous_state` in base schema) so consumers know whether to process stock/capacity decrements. ACTIVE → PENDING_DEACTIVATION = decrement. PAUSED → PENDING_DEACTIVATION = no additional decrement.

---

### S-08: CL_CONNECTION_DEACTIVATED

Terminal signal. Connection lifecycle ended.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema)* | | | |
| `deactivation_reason` | enum | Required | Final reason: `CUSTOMER_CHOICE`, `REQUEST_EXPIRED`, `USER_CANCELLATION`, `SYSTEM_DEACTIVATION`, `PAUSE_DURATION_EXCEEDED`, etc. |
| `completion_type` | enum | Required | `ALL_CONFIRMED` or `TIMEOUT_P77` or `PRE_INSTALL` (for REQUESTED → DEACTIVATED paths). |
| `total_active_duration` | string (ISO-8601 duration) | Required | Total time connection spent in ACTIVE state across its entire lifecycle, cumulative across all ACTIVE episodes (including resumes after pause). |
| `total_pause_duration` | string (ISO-8601 duration) | Required | Total time connection spent in PAUSED state, cumulative across all pause episodes. |

**Consumed by:** All OSes (archive confirmation). CL OS reaching DEACTIVATED does not imply downstream processes succeeded — it only finalizes lifecycle state (per T8 note).

---

### S-09: CL_CSP_CHANGED

Emitted on reassignment. Attribute update, not state transition.

| Field | Type | Required | Description |
|---|---|---|---|
| *(base schema, `previous_state` and `new_state` both = current state, unchanged)* | | | |
| `old_csp_id` | string (UUID) | Required | Previous CSP. |
| `new_csp_id` | string (UUID) | Required | Newly assigned CSP. |
| `reassignment_reason` | enum | Required | Passthrough from REASSIGNMENT_COMPLETE event. |

**Consumed by:**
- Compensation OS: recalculate CSP stock (old CSP stock −1, new CSP stock +1, but connection was already ACTIVE — net system stock unchanged). Consumers must treat this signal as a stock transfer event, not a lifecycle state change. It must not trigger activation/deactivation logic, settlement, or quality measurement reset.
- Quality OS: measurement attribution shifts to new CSP.

---

## Part 3: Connection Object Schema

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
| `pause_reason` | string (nullable) | Null unless PAUSED. In v1.1: `RECHARGE_EXPIRED` is the only valid value. Future pause causes added via amendment. |
| `p76_timer_start` | string (ISO-8601 UTC) / null | Set on first ACTIVE → PAUSED transition. Not reset on hold addition. Null when not PAUSED. |
| `retry_count` | integer | Count of PENDING_INSTALL → REQUESTED cycles. Resets to 0 on new connection. |
| `retry_exhausted` | boolean | True if `retry_count` ≥ P78. |
| `created_at` | string (ISO-8601 UTC) | When connection object was created (CONNECTION_REQUEST timestamp). |
| `deactivated_at` | string (ISO-8601 UTC) / null | When connection reached DEACTIVATED. Null until terminal. |
| `event_history` | array of event objects | Append-only, immutable (INV-CLO-13). Complete record of every event received. |

---

## Part 4: Enum Definitions

### Connection States
`REQUESTED`, `PENDING_INSTALL`, `ACTIVE`, `PAUSED`, `PENDING_DEACTIVATION`, `DEACTIVATED`

### Pause Reason
`RECHARGE_EXPIRED` (v1.1 only implemented value)
Future values (via amendment): `USER_PAUSE`, `SYSTEM_HOLD`, `ISP_OUTAGE`

### Entry Reason
`NEW`, `RETRY`

### Activation Source
`FIRST_ACTIVATION`, `RESUME`

### Deactivation Reason
`CUSTOMER_CHOICE`, `RELOCATION`, `COST`, `SERVICE_DISSATISFACTION`, `REQUEST_EXPIRED`, `NO_ELIGIBLE_CSP`, `USER_CANCELLATION`, `CHANGED_MIND`, `FOUND_ALTERNATIVE`, `EXIT_REALLOCATION_FAILURE`, `ENFORCEMENT_TERMINAL_ACTION`, `SYSTEM_TIMEOUT`, `PAUSE_DURATION_EXCEEDED`, `OTHER`

### Verification Type
`DEVICE_HANDSHAKE`, `CUSTOMER_CONFIRMATION`, `NETWORK_CHECK`, `MULTI_FACTOR`

### Completion Type
`ALL_CONFIRMED`, `TIMEOUT_P77`, `PRE_INSTALL`

### Suspension Reason — REMOVED FROM v1.1
Replaced by `RECHARGE_EXPIRED` / `RECHARGE_CONFIRMED` event pair. No suspension reason enum needed — recharge expiry is the only pause cause in v1.1.

### Hold Reason (Enforcement) — REMOVED FROM v1.0
Reserved for future SYSTEM_HOLD re-introduction.

### Hold Lift Reason — REMOVED FROM v1.0
Reserved for future SYSTEM_HOLD re-introduction.

### Installation Failure Reason
`CSP_REPORTED_FAILURE`, `TIMEOUT_P74`, `VERIFICATION_FAILED`, `CUSTOMER_REFUSED`, `ACCESS_DENIED`

### Reassignment Reason
`EXIT_TRIGGERED`, `ENFORCEMENT_TRIGGERED`, `CAPACITY_TRIGGERED`, `QUALITY_TRIGGERED`

### Cancellation Reason
`CUSTOMER_CHOICE`, `CHANGED_MIND`, `FOUND_ALTERNATIVE`, `OTHER`

### Expiry Reason
`TIMEOUT_P75`, `NO_ELIGIBLE_CSP`

---

## Version History

| Version | Date | Change |
|---|---|---|
| v0.1 | 2026-03-04 | Initial draft. 17 inbound event payloads, 9 outbound signal payloads, connection object schema, enum definitions. |
| v0.2 | 2026-03-04 | 9 structural fixes: (1) `connection_id` absent on CONNECTION_REQUEST, CL OS generates it. (2) SYSTEM_DEACTIVATION expanded to all non-terminal states with source restriction and traceability guardrails. (3) USER_DEACTIVATION_REQUEST precedence repeated in E-17. (4) Reassignment does not alter hold_flags. (5) DEVICE_DEPLOYED non-structural rule. (6) Cumulative duration definitions. (7) Lexicographic event_id tie-breaker. (8) TIMEOUT_P74 system-generated only. (9) customer_id validation responsibility. |
| v0.3 | 2026-03-05 | (1) Added `event_version` field to base schema for forward-compatible event evolution. (2) Added Source Authority Matrix — defines which sources may emit which event types. Hard governance boundary. |
| v0.4 | 2026-03-05 | 7 final precision fixes: event version compatibility, idempotency scope, PRE_INSTALL completion type, verification correspondence, stock transfer semantics, source authority matrix header. |
| v0.5 | 2026-03-05 | Binding Decision Note applied. Source Authority Matrix rebuilt. Payment/Enforcement removed. RECHARGE_VALIDATOR added. |
| **v1.0** | **2026-03-06** | **LOCKED** with parent CL OS v1.0. |
| **v1.1** | **2026-03-06** | **Amendment: Prepaid recharge model.** Replaced PAYMENT_SUSPENSION/CLEARED (E-06/E-09) with RECHARGE_EXPIRED/RECHARGE_CONFIRMED. Removed USER_PAUSE_REQUEST/USER_RESUME_REQUEST (E-05/E-08). Removed CL_HOLD_ADDED/CL_HOLD_REMOVED (S-05/S-06). Source Authority Matrix: USER_PAUSE/USER_RESUME rows removed, PAYMENT_* rows renamed to RECHARGE_*. Connection object: hold_flags → pause_reason. Enums updated. Per Amendment Scope Note. |

**✅ This appendix is LOCKED (v1.1).** Changes require CL OS amendment process.
