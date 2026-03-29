# Service Build Spec — Asset Custody Service (ACS)
**Version:** v1.1.3
**Status:** APPROVED
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | Asset Custody Service (ACS) |
| OS document + version | Asset Custody Lifecycle OS v1.5 (LOCKED) |
| Backend Architecture version | Backend Architecture v2.0 |
| Scaffold version | Scaffold v2.16 (LOCKED) |
| ESR version | ESR v2.19 (LOCKED) |
| SPR version | SPR v1.17 (LOCKED) |
| Wave | Wave 1 |
| Kubernetes name | `custody-svc` |
| System designer | SD1 (Claude) + Mukul (author) |
| Open issue IDs referenced | OI-ACS-01, OI-ACS-02, OI-ACS-03, OI-ACS-04 |
| Approved by (architecture gate) | Satyam — pending |

> **BUILD SEQUENCING:** ACS is Tier 6 (consumes CLS events). CLS ESR contract is locked. ACS also consumes Exit OS events (EXIT_INITIATED, EXIT_STAGE_CHANGED, EXIT_COMPLETED) whose ESR contracts are locked. ACS can begin build once CLS and XS build specs are approved or their ESR contracts are confirmed locked.

> **AGENT RULE:** This spec is the sole input to code generation for this service. The agent must not read OS documents, ESR, or architecture documents directly. If this spec is incomplete, the agent must stop and flag — not invent behavior to fill the gap.

> **AGENT RULE — PENDING AMENDMENT STOP RULE:** Any section, event, consumed input, or payload field marked "PENDING ESR AMENDMENT" or "PENDING OS AMENDMENT" is NON-EXECUTABLE. The codegen agent MUST stop and flag these sections rather than infer, stub, or partially implement. Do not generate code for non-executable sections. This is a hard build-stop, not a soft warning.

---

## §0 — Single Responsibility Statement

**This service is responsible for:**

The canonical custody state of every Wiom-owned NetBox from the point of device request through assignment, deployment, idle tracking, retrieval, return, write-off, or decommissioning. ACS owns two state machines — an ordering state machine (REQUESTED -> APPROVED -> DISPATCHED -> CUSTODIED, with REJECTED terminal) and a custody lifecycle state machine (CUSTODIED -> DEPLOYED -> IDLE -> RETRIEVAL_PENDING -> RETURNED/DAMAGED/LOST/WRITTEN_OFF). It tracks per-device idle duration, emits carry-fee accrual units per CSP per settlement cycle (units only, no currency), classifies device condition on return (FUNCTIONAL/DAMAGED/LOST), emits deposit eligibility signals, emits custody confirmation when all CSP devices reach terminal state, emits aggregate custody pattern signals for Enforcement OS classification, and manages device write-off with bounded liability computation. ACS maintains an immutable per-device custody audit trail.

**This service is NOT responsible for:**

- Computing entitlement or carry fee rate in currency (Compensation OS / Rate Card)
- Moving money, executing wallet mutations, or managing deposits (Payment OS)
- Interpreting SLA state or evaluating service quality (Quality OS)
- Applying governance consequences or posture changes (Enforcement OS)
- Deciding routing or demand allocation (Demand & Allocation OS)
- Deciding which CSP gets a NetBox or managing warehouse inventory (Allocation / Supply Formation OS)
- Conducting customer communication (PCA)
- Freezing wallets or blocking withdrawals (Payment OS)
- Managing exit flows or stage transitions (Exit OS)
- Determining zone capacity or coverage state (Capacity & Coverage OS)

> **AGENT RULE:** The paragraph above is the bounding box for this service. The agent must not implement behavior outside this description. If a scenario requires behavior outside this description, flag it — do not expand scope.

---

## §1 — Invariant Checklist

> **AGENT RULE:** Every invariant below must be implemented as a named guard function. Invariants are not comments. Each one is a runtime check. Violation handling is not uniform — follow the exact pattern specified per invariant row.

| Invariant ID | Rule | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| INV-ACO-01 | Only authoritative source for NetBox custody. No other OS may override or cache. | `guardCustodyAuthority()` | Structural — ACS is the only service with write access to device_custody table. Enforced by RDS security groups. | Infrastructure — DB permission denied on attempt from any other service. |
| INV-ACO-02 | Transitions irreversible. Errors via forward-effective entries. No retroactive state changes. | `guardForwardOnlyTransition()` | Called before every state write. Validates new_state is a legal successor of current_state per §3.2 transition table. | (A) reject locally — return 422 + LOG_INVALID_TRANSITION. No event emitted. |
| INV-ACO-03 | Zero monetary constants. No currency values. Emits units and classifications only. | Structural — no currency fields in any domain table or event payload. | Code review gate (§11.5 S-01). No currency types in schema. | Flag during review. |
| INV-ACO-04 | Never applies posture, routing, bonus, or wallet actions. Emits pattern signal only. Enforcement decides. | Structural — no governance mutation methods in domain layer. | Code review gate (§11.5 S-03). | Flag during review. |
| INV-ACO-05 | Idle counter increments in CUSTODIED/IDLE. Pauses in RETRIEVAL_PENDING/DEPLOYED/terminal. P19 threshold = flag, not state change. | `guardIdleCounterIntegrity()` | Called on every state transition. Counter logic: increment only in CUSTODIED or IDLE states. Freeze in all other states. P19 threshold triggers carry-fee accrual flag without state change. | (A) reject locally — throw `IdleCounterViolationException`. LOG_IDLE_COUNTER_VIOLATION. |
| INV-ACO-05a | Idle counter resets to 0 on DEPLOYED or REASSIGNED. No residual carry. | `guardIdleCounterReset()` | Called on transition to DEPLOYED or REASSIGNED. Counter must be set to 0. | (A) reject locally — throw `IdleCounterResetViolation`. LOG_IDLE_RESET_VIOLATION. |
| INV-ACO-06 | Pattern signal fires only on P21-in-P22 breach. No discretionary signals. | `guardPatternSignalDeterminism()` | Called before CUSTODY_PATTERN_UPDATED emission. Validates failure_count >= P21 within P22 rolling window for BREACH. For CLEAR, validates correction below threshold. | (A) reject locally — LOG_PATTERN_SIGNAL_REJECTED. No event emitted. |
| INV-ACO-06a | Breach emitted once per window. Clear emitted once per correction. Interface contract. | `guardPatternSignalSymmetry()` | Check custody_patterns table for last emitted pattern_state per csp_id. BREACH only if current is not already BREACH. CLEAR only if current is BREACH. | (A) suppress emission — return 200 + LOG_DUPLICATE_PATTERN_SUPPRESSED. No event. |
| INV-ACO-07 | Classification from field inspection only. No inference. No auto-classification. | `guardClassificationSource()` | CUSTODY_CONDITION_CLASSIFIED may only be emitted from the classify-condition command handler (§6). Validate inspection_report_ref is present. | (A) reject locally — return 400 + LOG_CLASSIFICATION_WITHOUT_INSPECTION. |
| INV-ACO-08 | RETRIEVAL_PENDING -> LOST only after P20 days. No manual override. | `guardRetrievalWindowDeterminism()` | Retrieval timeout timer guard. Validates elapsed days >= P20 from RETRIEVAL_PENDING entry. | (A) reject locally — LOG_PREMATURE_LOST_TRANSITION. Timer is no-op if < P20. |
| INV-ACO-09 | Every cycle must account for every idle NetBox. No partial emission. | `guardAccrualCompleteness()` | Carry-fee scheduled job must scan ALL devices in CUSTODIED or IDLE state exceeding P19 threshold. Emit count must match idle device count. | (B) publish ACCRUAL_EMISSION_FAILURE + ops alert. LOG_PARTIAL_ACCRUAL_REJECTED. |
| INV-ACO-10 | Emits classification + detail only. No currency, no factor. Rate Card maps. | `guardDepositEligibilityFactuality()` | CUSTODY_CONDITION_CLASSIFIED payload validation: condition_classification and condition_detail only. No amount, no factor fields. | (A) reject locally — LOG_MONETARY_FIELD_REJECTED. |
| INV-ACO-11 | Custody confirmation fires only when ALL devices in terminal state. No partial confirmation. Write-off satisfies this for written-off devices. | `guardCustodyConfirmationCompleteness()` | Before CUSTODY_CONFIRMED emission: query all devices for csp_id, verify every device is in RETURNED, DAMAGED, LOST, or WRITTEN_OFF state. | (A) suppress emission — LOG_PARTIAL_CUSTODY_NOT_CONFIRMED. No event. |
| INV-ACO-11a | Custody confirmation requires EXIT_INITIATED to have been received for the CSP. CUSTODY_CONFIRMED must not be emitted without an active exit context. | `guardExitContext()` | Called before CUSTODY_CONFIRMED emission. Validates csp_exit_tracking.exit_in_progress = true for csp_id. | (A) suppress emission — LOG_CUSTODY_CONFIRMATION_NO_EXIT_CONTEXT. No event emitted. |
| INV-ACO-12 | No device may enter CUSTODIED without passing through REQUESTED -> APPROVED -> DISPATCHED. Emergency exceptions require explicit Ops override event logged to audit. | `guardOrderingGate()` | Called at DISPATCHED -> CUSTODIED transition. Validates ordering record exists in DISPATCHED state for this device. Emergency override requires ops_override_ref in command payload. | (A) reject locally — return 422 + LOG_ORDERING_GATE_VIOLATION. |
| INV-ACO-13 | At most one active ordering record (REQUESTED/APPROVED/DISPATCHED) per csp_id at any time. | `guardSingleActiveOrder()` | Called at order request creation. Query device_orders for active records (state in REQUESTED, APPROVED, DISPATCHED) for this csp_id. | (A) reject locally — return 409 + LOG_DUPLICATE_ORDER_REJECTED. DEVICE_ORDER_REJECTED emitted with rejection_reason = DUPLICATE_REQUEST. |
| INV-ACO-14 | Capacity OS cap (P46) is evaluated at REQUESTED -> APPROVED transition. If cap exceeded, transition to REJECTED is mandatory. | `guardCapEnforcement()` | Called at approval transition. HTTP GET to capacity-svc for current cap and device count. current_device_count + quantity_requested > cap -> REJECTED. | (A) reject transition to APPROVED — emit DEVICE_ORDER_REJECTED with rejection_reason = CAP_EXCEEDED. |
| INV-ACO-15 | Carry fee accrual on any single device is hard-capped at P_ACO_MAX_CARRY_CAP (P160). Mandatory. No parameter configuration may remove or circumvent it. | `guardCarryFeeCap()` | Called on every idle counter increment and carry-fee computation. If accrued_carry_fee >= P160, accrual stops for that device. | (A) cap accrual at P160 — LOG_CARRY_FEE_CAPPED. No further accrual units for this device. |
| INV-ACO-16 | Device write-off fires automatically at P_ACO_WRITE_OFF_WINDOW (P159). No CSP action, no ops approval, no manual intervention. | `guardWriteOffDeterminism()` | Write-off timer guard. Validates elapsed days >= P159 from RETRIEVAL_PENDING entry. Timer fires automatically. No approval gate. | Timer fires unconditionally at P159. If device already transitioned out of RETRIEVAL_PENDING, timer is no-op (LOG_TIMER_STALE_SKIP). |
| INV-ACO-17 | Every DEVICE_WRITE_OFF_CONFIRMED updates CUSTODY_PATTERN_UPDATED. Repeated write-offs are pattern signal to Enforcement OS. | `guardWriteOffPatternUpdate()` | Called in write-off confirmation handler. After DEVICE_WRITE_OFF_CONFIRMED, must re-evaluate custody pattern for csp_id and emit CUSTODY_PATTERN_UPDATED if threshold changed. | (B) publish PATTERN_UPDATE_FAILURE + ops alert if pattern evaluation fails. LOG_PATTERN_UPDATE_FAILED. |
| INV-ACO-18 | Terminal states (RETURNED, DAMAGED, LOST, WRITTEN_OFF) are immutable. No state mutation, field update, or event emission may originate from a device in a terminal state. | `guardTerminalImmutability()` | Called before any state write on device_custody. If current_state is terminal, reject unconditionally. Defense-in-depth alongside INV-ACO-02. | (A) reject locally — return 422 + LOG_TERMINAL_STATE_MUTATION_REJECTED. |

---

## §2 — Boundary Prohibitions

> **AGENT RULE:** Every item below is a hard constraint. If generating code that would violate any prohibition, stop and flag. Do not find a workaround.

| This service must NEVER: | Architectural reason |
|---|---|
| Read directly from another service's database | RDS security group isolation. Each service owns dedicated PostgreSQL. |
| Make direct RestClient / HTTP calls bypassing HttpRoutingPublisher | All cross-service dispatch via HttpRoutingPublisher for routing registry + Permit.io. Exception: HTTP GET to capacity-svc for P46 cap check (§2B dependency). |
| Emit an event it does not own per ESR Event Authority Registry | Event authority is fixed per ESR v2.19. ACS owns 12 events. |
| Call publishEvent() outside of a @Transactional method | Spring Modulith atomicity guarantee. |
| Write to another service's state store | Domain ownership is absolute. |
| Compute carry fee in currency (INV-ACO-03) | ACS emits accrual units only. Rate Card and Compensation OS own the rate. |
| Apply governance consequences or posture changes (INV-ACO-04) | ACS emits pattern signals. Enforcement OS decides and acts. |
| Auto-classify device condition without field inspection report (INV-ACO-07) | Classification is factual, from field inspection only. No inference. |
| Reverse a custody state transition (INV-ACO-02) | Forward-only state machine. Errors via forward-effective entries. |
| Override Capacity OS cap check result at ordering approval (INV-ACO-14) | Cap exceeded = REJECTED. No override path. |

---

## §2B — Dependency Declaration

**This service is allowed to depend on:**

| Dependency | Type | Purpose |
|---|---|---|
| Spring ApplicationEventPublisher | Infrastructure | Publish domain events within @Transactional. Spring Modulith intercepts and persists to event_publication in same transaction. |
| HttpRoutingPublisher (shared library) | Infrastructure | Cross-service event dispatch after commit. Reads routing rules from Redis registry. Checks Permit.io authorization. Makes HTTP calls to target services. Business code does not call this directly — triggered by Spring Modulith after commit. |
| ServiceAuthorizationFilter (shared library) | Infrastructure | Inbound request authorization via Permit.io. Every incoming HTTP request verified against Permit.io PDP before controller handles it. |
| Own PostgreSQL instance | Infrastructure | State store (device_custody, device_orders, custody_patterns, carry_fee_accruals, csp_exit_tracking tables), processed_events, device_custody_audit_log, event_publication, event_publication_archive. |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. ACS does not write to Redis. |
| AWS Glue Schema Registry | Infrastructure | Payload validation at dispatch. Automatic — business code does not call Glue directly. |
| Permit.io PDP (local sidecar) | Infrastructure | Sub-millisecond authorization checks against local PDP. No external network call on hot path. |
| Spring @Scheduled | Infrastructure | Timer-based events: retrieval timeout (P20), write-off timer (P159), dispatch confirmation timeout (P113), carry-fee accrual cycle. |
| HTTP GET to capacity-svc | Service (read-only) | Cap check for ordering approval (INV-ACO-14). Synchronous HTTP GET to `GET /capacity/csp/{cspId}/device-cap` returns current_device_count and cap value (P46). This is the single approved cross-service read. |

**Kubernetes name:** `custody-svc`

**This service must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Other service PostgreSQL instances | RDS security group prohibition. |
| RestClient / WebClient directly (except approved capacity-svc GET) | Must go via HttpRoutingPublisher for event dispatch. |
| Kafka / EventBridge / any message bus | Architecture eliminated. Spring Modulith outbox + HTTP. |
| Payment OS, Enforcement OS, or any downstream service's data | ACS emits events; downstream services consume them. No reverse reads except approved capacity-svc GET. |
| Rate Card service | ACS does not read carry fee rates. It emits units only. |

> **AGENT RULE:** If the generated code introduces a dependency not in the allowed list above, stop and flag. Do not resolve missing data by reaching outside the allowed dependency boundary.

---

## §2C — Approved Inputs

> **AGENT RULE:** This service may ONLY be triggered by inputs listed below. No background jobs, no polling loops, no timers, no internal schedulers unless explicitly listed. If a scenario seems to require an unlisted input type, flag it.

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP command (external) | DEVICE_ORDER_REQUEST | CSP App via API Gateway -> POST /custody/orders | JWT/OAuth. CSP requests new device. |
| HTTP command (external) | DISPATCH_CONFIRMATION | Wiom Ops via API Gateway -> POST /custody/orders/{requestId}/dispatch | JWT/OAuth. Ops confirms device dispatched. |
| HTTP command (external) | RECEIPT_CONFIRMATION | CSP App via API Gateway -> POST /custody/orders/{requestId}/receipt | JWT/OAuth. CSP confirms physical receipt. |
| HTTP command (external) | CUSTOMER_INSTALLATION_REPORT | Ops/System via API Gateway -> POST /custody/devices/{netboxId}/install | JWT/OAuth. Customer installation confirmed. |
| HTTP command (external) | CUSTOMER_DEACTIVATION_REPORT | Ops/System via API Gateway -> POST /custody/devices/{netboxId}/deactivate-customer | JWT/OAuth. Customer deactivation/churn confirmed. |
| HTTP command (external) | RETRIEVAL_INITIATION | CSP App or System via API Gateway -> POST /custody/devices/{netboxId}/initiate-retrieval | JWT/OAuth. Return initiated. |
| HTTP command (external) | HANDOVER_CONFIRMATION | Ops via API Gateway -> POST /custody/devices/{netboxId}/handover | JWT/OAuth. Physical handover confirmed. |
| HTTP command (external) | CONDITION_CLASSIFICATION | Ops via API Gateway -> POST /custody/devices/{netboxId}/classify | JWT/OAuth. Field inspection result. |
| HTTP command (external) | LOSS_DECLARATION | CSP App via API Gateway -> POST /custody/devices/{netboxId}/declare-loss | JWT/OAuth. CSP declares device lost. |
| HTTP command (external) | REDEPLOYMENT | Ops/System via API Gateway -> POST /custody/devices/{netboxId}/redeploy | JWT/OAuth. IDLE device redeployed to new customer. |
| HTTP event dispatch (internal) | CL_DEACTIVATION_INITIATED | CLS -> POST /custody/deactivation-initiated | ServiceAuthorizationFilter: caller = connection-svc. Signals device becoming idle. |
| HTTP event dispatch (internal) | EXIT_INITIATED | XS -> POST /custody/exit-initiated | ServiceAuthorizationFilter: caller = exit-svc. Triggers mass retrieval for CSP exit. |
| HTTP event dispatch (internal) | EXIT_STAGE_CHANGED | XS -> POST /custody/exit-stage-changed | ServiceAuthorizationFilter: caller = exit-svc. Stage-scoped consumption: S5 (offboarding) only. |
| HTTP event dispatch (internal) | EXIT_COMPLETED | XS -> POST /custody/exit-completed | ServiceAuthorizationFilter: caller = exit-svc. Terminal. Archive CSP custody records. |
| Timer | retrieval_timeout_check | Internal scheduler | Fires RETRIEVAL_PENDING -> LOST transition for devices exceeding P20. |
| Timer | write_off_check | Internal scheduler | Fires RETRIEVAL_PENDING -> WRITTEN_OFF transition for devices exceeding P159. |
| Timer | dispatch_confirmation_timeout_check | Internal scheduler | Fires DISPATCHED -> REJECTED (timeout) for orders exceeding P113. |
| Timer | carry_fee_accrual_cycle | Internal scheduler | Twice-weekly. Scans all idle devices, computes accrual units, emits CUSTODY_CARRY_FEE_ACCRUED per CSP. |
| Timer | custody_confirmation_check | Internal scheduler | Scans CSPs with all devices in terminal state. Emits CUSTODY_CONFIRMED. |
| HTTP read (Ops) | DEVICES_READ | Ops Admin via API Gateway -> GET /custody/csp/{csp_id}/devices | Ops-only. Read-only. Returns paginated devices under CSP custody. No state mutation. |
| HTTP read (Ops) | DEVICE_STATUS_READ | Ops Admin via API Gateway -> GET /custody/device/{netbox_id}/status | Ops-only. Read-only. Returns single device custody status. No state mutation. |
| HTTP read (Ops) | LIABILITY_READ | Ops Admin via API Gateway -> GET /custody/csp/{csp_id}/liability | Ops-only. Read-only. Returns custody liability summary. No state mutation. |
| Spring Modulith retry | Re-dispatches incomplete events | Modulith automatic | Idempotency via processed_events. |

**Self-consumed events (internal):** The following events are emitted by ACS and consumed by ACS itself via @EventListener. They are not dispatched externally. They separate timer/scheduler concern from state machine concern.

| Self-consumed event | Emitted by | Consumed by | Purpose |
|---|---|---|---|
| CUSTODY_STATE_CHANGED | ACS state machine | ACS @EventListener + HttpRoutingPublisher | Audit trail entry per transition. CANONICAL (FACT) per ESR v2.19. Routed to PS (required), projection layer (non-required). |

**Timer / Scheduler Detail:**

> **AGENT RULE:** Timer handlers must be idempotent and safe against both duplicate firing and late firing. Guard conditions must check current entity state before emitting events — if entity has already transitioned, the timer is a no-op.

**Timer state evaluation rule:** All timer handlers evaluate device/order state against the latest committed state at execution time (PostgreSQL READ COMMITTED isolation within the @Transactional boundary). If another transaction committed a state change between the timer scan and the timer handler execution, the handler sees the updated state and applies its guard accordingly. This prevents double-processing and ensures timer no-ops are correctly triggered when state has already advanced.

| Timer name | Trigger condition | Interval | Event emitted | Idempotency key | Guard (skip if) |
|---|---|---|---|---|---|
| retrieval_timeout_check | Device in RETRIEVAL_PENDING, age > P20 days | Every 30 min | CUSTODY_STATE_CHANGED (RETRIEVAL_PENDING -> LOST) | netbox_id + RETRIEVAL_TIMEOUT + date(P20_deadline) | Skip if not RETRIEVAL_PENDING (state changed since scan) |
| write_off_check | Device in RETRIEVAL_PENDING, age > P159 days | Every 30 min | DEVICE_WRITE_OFF_TRIGGERED then DEVICE_WRITE_OFF_CONFIRMED then CUSTODY_STATE_CHANGED (-> WRITTEN_OFF) | netbox_id + WRITE_OFF + date(P159_deadline) | Skip if not RETRIEVAL_PENDING (state changed since scan) |
| dispatch_confirmation_timeout_check | Order in DISPATCHED, age > P113 hours | Every 5 min | DEVICE_ORDER_TIMEOUT | request_id + DISPATCH_TIMEOUT + date(P113_deadline) | Skip if not DISPATCHED (state changed since scan) |
| carry_fee_accrual_cycle | Twice-weekly schedule (configurable cron) | Twice-weekly (e.g., Mon/Thu 00:00 UTC) | CUSTODY_CARRY_FEE_ACCRUED (one per CSP with idle devices) | csp_id + ACCRUAL + cycle_start + cycle_end | Skip CSP if zero idle devices exceeding P19 threshold |
| custody_confirmation_check | CSP has all devices in terminal state AND csp_exit_tracking.exit_in_progress = true (EXIT_INITIATED received) | Every 30 min | CUSTODY_CONFIRMED | csp_id + CUSTODY_CONFIRMED + date | Skip if any device not in terminal state |

**Timer precedence note:** P20 (retrieval timeout -> LOST) and P159 (write-off window) can both apply to the same RETRIEVAL_PENDING device. P159 > P20 by design (write-off window is longer). If P20 fires first, device transitions to LOST, and write-off timer is moot. If P159 fires first (which should not happen if P159 > P20), write-off takes precedence. Both timers guard on current state = RETRIEVAL_PENDING, so only the first to fire has effect.

---

## §3 — State Model

> **AGENT RULE:** Implement exactly these states with exactly these names. No states may be added, merged, renamed, or implied. If a scenario does not fit these states, flag it.

### 3.1 — States

**Ordering States (device_orders table):**

| State name (exact) | Meaning | Terminal? |
|---|---|---|
| REQUESTED | CSP has submitted a device request. System is evaluating against Capacity OS cap. | No |
| APPROVED | Cap check passed. Device allocated. Awaiting physical dispatch. | No |
| DISPATCHED | Device dispatched to CSP. Awaiting physical receipt and custody confirmation. | No |
| REJECTED | Terminal. Cap exceeded, CSP ineligible, or duplicate request. | Yes |

**Custody Lifecycle States (device_custody table):**

| State name (exact) | Meaning | Terminal? |
|---|---|---|
| CUSTODIED | Allocated to CSP. Entry point from DISPATCHED receipt confirmation. Idle-by-definition when never deployed. | No |
| DEPLOYED | Actively serving a customer. Idle counter reset to 0. | No |
| IDLE | Previously deployed, now undeployed (post-churn). Idle counter from deactivation date. | No |
| RETRIEVAL_PENDING | Return initiated. Awaiting physical handover. Idle counter paused. Carry-fee paused. | No |
| RETURNED | Received by Wiom. Inspection pending/complete. | Yes |
| DAMAGED | Returned, classified as damaged. | Yes |
| LOST | Declared lost (CSP report or unresolved retrieval beyond P20). | Yes |
| WRITTEN_OFF | Device unreturned beyond write-off window. Terminal. Carry fee stopped. Liability settled. | Yes |
| REASSIGNED | Atomic transient. Must not persist across eval cycles. Immediately transitions to CUSTODIED under new custodian. **v1: DISABLED — no active trigger. No inbound event wired. See OI-ACS-04.** | No (transient) |

**ESR state name reconciliation (v1.3 -> v1.5):** ESR v2.19 uses "ASSIGNED" in some CUSTODY_STATE_CHANGED enum values. The canonical state name per OS v1.5 is "CUSTODIED". The agent must use CUSTODIED in all state store fields and internal logic. When emitting CUSTODY_STATE_CHANGED events, map CUSTODIED to the ESR payload value per the ESR enum definition. If ESR says ASSIGNED, the agent emits ASSIGNED in the event payload but stores CUSTODIED internally.

### 3.2 — Allowed Transitions

**Ordering Transitions:**

| ID | From | To | Trigger | Guard condition | Guard failure | OS Reference |
|---|---|---|---|---|---|---|
| OT1 | (none) | REQUESTED | CSP submits DEVICE_ORDER_REQUEST | No existing active request for same csp_id in REQUESTED/APPROVED/DISPATCHED state (INV-ACO-13) | Return 409 + LOG_DUPLICATE_ORDER_REJECTED. Emit DEVICE_ORDER_REJECTED (DUPLICATE_REQUEST). | OS §4.3 (Ordering Flow F.1) |
| OT2 | REQUESTED | APPROVED | Capacity OS cap check passes | current_device_count + quantity_requested <= P46 cap (INV-ACO-14) | Emit DEVICE_ORDER_REJECTED (CAP_EXCEEDED). Record closed. | OS §4.3 (Ordering Flow F.2) |
| OT3 | REQUESTED | REJECTED | Capacity OS cap check fails OR CSP ineligible | current_device_count + quantity_requested > P46 OR CSP enforcement blocks | Return 200. DEVICE_ORDER_REJECTED emitted. Record closed. | OS §4.3 (Ordering Flow F.3) |
| OT4 | APPROVED | DISPATCHED | Wiom Ops confirms dispatch | request_id exists in APPROVED state | Return 422 + LOG_GUARD_VIOLATION | OS §4.3 (Ordering Flow F.4) |
| OT5 | DISPATCHED | (triggers custody CUSTODIED) | CSP confirms physical receipt | request_id exists in DISPATCHED state | Return 422 + LOG_GUARD_VIOLATION | OS §4.3 (Ordering Flow F.5) |
| OT6 | DISPATCHED | REJECTED (timeout) | P113 dispatch confirmation window expires | No CSP receipt confirmation within P113 hours | Timer-triggered. DEVICE_ORDER_TIMEOUT emitted. Record closed. Cap released. | OS §4.3 (Ordering Flow F.6) |

**Custody Lifecycle Transitions:**

| ID | From | To | Trigger | Guard condition | Guard failure | OS Reference |
|---|---|---|---|---|---|---|
| CT1 | CUSTODIED | DEPLOYED | CUSTOMER_INSTALLATION_REPORT received | Device in CUSTODIED state; customer_id and connection_id valid | Return 422 + LOG_GUARD_VIOLATION | OS §4.4 Rule 1 |
| CT2 | CUSTODIED | RETRIEVAL_PENDING | RETRIEVAL_INITIATION command received | Device in CUSTODIED state | Return 422 + LOG_GUARD_VIOLATION | OS §4.4 Rule 2 |
| CT3 | CUSTODIED | LOST | LOSS_DECLARATION from CSP | Device in CUSTODIED state; declaration includes timestamp, circumstances, confirmation (auditable) | Return 422 + LOG_GUARD_VIOLATION | OS §4.4 Rule 3 |
| CT4 | DEPLOYED | IDLE | CL_DEACTIVATION_INITIATED or CUSTOMER_DEACTIVATION_REPORT | Device in DEPLOYED state; connection deactivation confirmed | Return 422 + LOG_GUARD_VIOLATION | OS §4.4 Rule 4 |
| CT5 | DEPLOYED | RETRIEVAL_PENDING | Exit-triggered or system-initiated retrieval (EXIT_INITIATED) | Device in DEPLOYED state | Return 422 + LOG_GUARD_VIOLATION | OS §4.4 Rule 5 |
| CT6 | IDLE | DEPLOYED | REDEPLOYMENT command (new customer on same device) | Device in IDLE state; new customer_id and connection_id valid | Return 422 + LOG_GUARD_VIOLATION | OS §4.4 Rule 6 |
| CT7 | IDLE | RETRIEVAL_PENDING | RETRIEVAL_INITIATION command received | Device in IDLE state | Return 422 + LOG_GUARD_VIOLATION | OS §4.4 Rule 7 |
| CT8 | IDLE | LOST | LOSS_DECLARATION from CSP (same auditable requirements) | Device in IDLE state | Return 422 + LOG_GUARD_VIOLATION | OS §4.4 Rule 8 |
| CT9 | RETRIEVAL_PENDING | RETURNED | HANDOVER_CONFIRMATION (physical handover confirmed) | Device in RETRIEVAL_PENDING state | Return 422 + LOG_GUARD_VIOLATION | OS §4.4 Rule 9 |
| CT10 | RETRIEVAL_PENDING | LOST | Retrieval timeout: unresolved beyond P20 days (timer-triggered, deterministic) | Device in RETRIEVAL_PENDING state; elapsed >= P20 days (INV-ACO-08) | Timer no-op if not RETRIEVAL_PENDING. LOG_TIMER_STALE_SKIP. | OS §4.4 Rule 10 |
| CT11 | RETRIEVAL_PENDING | DAMAGED | CONDITION_CLASSIFICATION with classification = DAMAGED | Device in RETRIEVAL_PENDING state; inspection_report_ref present (INV-ACO-07) | Return 422 + LOG_GUARD_VIOLATION | OS §4.4 Rule 11 |
| CT12 | RETRIEVAL_PENDING | WRITTEN_OFF | Write-off timer: P159 elapsed since RETRIEVAL_PENDING entry (INV-ACO-16) | Device in RETRIEVAL_PENDING state; elapsed >= P159 days | Timer no-op if not RETRIEVAL_PENDING. LOG_TIMER_STALE_SKIP. | OS §4.4 Rule 12 |
| CT13 | LOST | WRITTEN_OFF | Loss confirmed + deposit claim applied + write-off confirmation (not automatic) | Device in LOST state; loss_confirmed = true | Return 422 + LOG_GUARD_VIOLATION | OS §4.4 Rule 13 |
| CT14 | REASSIGNED | CUSTODIED | Immediate under new custodian (Allocation OS decision) | Device in REASSIGNED state; new_csp_id valid | Return 422 + LOG_GUARD_VIOLATION | OS §4.4 Rule 14 |
| CT15 | RETURNED | (condition classified) | CONDITION_CLASSIFICATION command with classification = FUNCTIONAL | Device in RETURNED state; inspection_report_ref present | Return 422 + LOG_GUARD_VIOLATION | OS §4.4 Rule 15 |
| CT16 | (any non-terminal except RETRIEVAL_PENDING) | RETRIEVAL_PENDING | EXIT_INITIATED triggers mass retrieval | All CSP devices in CUSTODIED/DEPLOYED/IDLE transition to RETRIEVAL_PENDING | Return 422 if device already in RETRIEVAL_PENDING or terminal state | OS §4.4 Rule 16 |

**Event precedence rule (same-timestamp tie-breaking):**
1. Write-off timer (WRITTEN_OFF — terminal, highest precedence for RETRIEVAL_PENDING devices)
2. Retrieval timeout (LOST — terminal)
3. Loss declaration (LOST — explicit CSP report)
4. Exit-triggered retrieval (RETRIEVAL_PENDING)
5. Deactivation/churn (IDLE)
6. Lifecycle progression (DEPLOYED, REDEPLOYMENT)

### 3.3 — State Store Schema

**device_custody table:**

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| netbox_id | UUID | Yes | No (immutable) | Primary key. Device identifier per ASM-ACO-01. |
| csp_id | UUID | Yes | Yes (on reassignment) | Current custodian CSP. |
| current_state | Enum (9 custody values) | Yes | Yes | Canonical custody lifecycle state. |
| previous_state | Enum | No | Yes | State before current transition. |
| state_timestamp | Timestamp | Yes | Yes | When current_state was entered. |
| idle_days | Integer | Yes (default 0) | Yes | Days since last active deployment. Increments in CUSTODIED/IDLE. |
| idle_threshold_reached | Boolean | Yes (default false) | Yes | True when idle_days >= P19. Flag, not state change. |
| accrued_carry_fee_units | Integer | Yes (default 0) | Yes | Total carry-fee accrual units for this device. Hard-capped at P160. |
| carry_fee_capped | Boolean | Yes (default false) | Yes | True when accrued_carry_fee_units >= P160. No further accrual. |
| current_customer_id | UUID | No | Yes | Customer currently served (when DEPLOYED). Null otherwise. |
| current_connection_id | UUID | No | Yes | Connection currently served (when DEPLOYED). Null otherwise. |
| condition_classification | Enum (FUNCTIONAL/DAMAGED/LOST) | No | Yes | Set on condition classification. Null until classified. |
| condition_detail | String | No | Yes | Free-text condition detail from field inspection. |
| loss_declared | Boolean | Yes (default false) | Yes | True when CSP declared loss. |
| loss_declaration_ref | String | No | Yes | Auditable loss declaration reference. |
| retrieval_pending_since | Timestamp | No | Yes | When RETRIEVAL_PENDING was entered. For P20 and P159 timer calculation. |
| ordering_request_id | UUID | No | No | Reference to device_orders record that created this custody record. |
| ops_override_ref | String | No | Yes | Emergency override reference per INV-ACO-12. |
| deposit_held | Integer | No | Yes | Deposit amount held for this device (units). For write-off liability computation. |
| created_at | Timestamp | Yes | No | Custody record creation timestamp. |
| updated_at | Timestamp | Yes | Yes | Last state change. |

**device_orders table:**

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| request_id | UUID | Yes | No (immutable) | Primary key. Order identifier. |
| csp_id | UUID | Yes | No | CSP who requested. |
| quantity_requested | Integer | Yes | No | Number of devices requested. |
| quantity_approved | Integer | No | Yes | Devices approved (set on APPROVED). |
| current_state | Enum (REQUESTED/APPROVED/DISPATCHED/REJECTED) | Yes | Yes | Ordering state. |
| previous_state | Enum | No | Yes | State before current transition. |
| state_timestamp | Timestamp | Yes | Yes | When current_state was entered. |
| rejection_reason | Enum (CAP_EXCEEDED/ELIGIBILITY_FAILED/DUPLICATE_REQUEST) | No | Yes | Set on REJECTED. |
| cap_at_approval | Integer | No | Yes | Capacity cap value (P46) at time of approval. |
| current_device_count | Integer | No | Yes | CSP device count at time of cap check. |
| dispatch_ref | String | No | Yes | Logistics reference for dispatch tracking. |
| dispatched_at | Timestamp | No | Yes | When device was dispatched. |
| created_at | Timestamp | Yes | No | Order creation timestamp. |
| updated_at | Timestamp | Yes | Yes | Last state change. |

**custody_patterns table:**

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| pattern_id | UUID | Yes | No | Primary key. |
| csp_id | UUID | Yes | No | CSP being evaluated. |
| pattern_state | Enum (BREACH/CLEAR) | Yes | Yes | Current pattern state. |
| failure_count | Integer | Yes | Yes | Custody failures in current window. |
| pattern_types | Array of String | Yes | Yes | Types of failures detected. |
| window_start | Timestamp | Yes | Yes | Start of P22 rolling window. |
| threshold_ref | String | Yes | No | P21 parameter reference. |
| assessed_at | Timestamp | Yes | Yes | Last assessment timestamp. |
| created_at | Timestamp | Yes | No | Record creation. |
| updated_at | Timestamp | Yes | Yes | Last update. |

**carry_fee_accruals table (append-only):**

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| accrual_id | UUID | Yes | No | Primary key. |
| csp_id | UUID | Yes | No | CSP. |
| cycle_start | Timestamp | Yes | No | Settlement cycle start. |
| cycle_end | Timestamp | Yes | No | Settlement cycle end. |
| total_accrual_units | Integer | Yes | No | Total idle-device-days accrued. |
| idle_device_count | Integer | Yes | No | Count of idle devices in this cycle. |
| drill_down_ref | String | Yes | No | Reference for per-device breakdown. |
| created_at | Timestamp | Yes | No | Emission timestamp. |

**csp_exit_tracking table:**

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| csp_id | UUID | Yes | No (immutable) | Primary key. CSP identifier. |
| exit_in_progress | Boolean | Yes (default false) | Yes | True when EXIT_INITIATED received for this CSP. Used by custody_confirmation_check timer guard. |
| exit_complete | Boolean | Yes (default false) | Yes | True when EXIT_COMPLETED received for this CSP. |
| exit_initiated_at | Timestamp | No | Yes | When EXIT_INITIATED was received. |
| exit_completed_at | Timestamp | No | Yes | When EXIT_COMPLETED was received. |
| exit_type | Enum (VOLUNTARY/B1/B2) | No | Yes | Exit type from EXIT_INITIATED event. |
| created_at | Timestamp | Yes | No | Record creation timestamp. |
| updated_at | Timestamp | Yes | Yes | Last update timestamp. |

**Row-level audit trigger:** Yes — device_custody (state machine root entity) and device_orders (ordering state machine).

### 3.4 — Parameter Bindings

| P-number | Name | Type | Default | Owner (OS) | Used in (spec section) | Description |
|---|---|---|---|---|---|---|
| P19 | AC_IDLE_THRESHOLD_DAYS | Integer (days) | TBD (Symbolic) | Asset Custody OS | §2C carry_fee_accrual_cycle guard, §3.3 idle_threshold_reached | Days before carry-fee accrual begins. Threshold flag, not state change. |
| P20 | AC_MAX_RETRIEVAL_WINDOW_DAYS | Integer (days) | TBD (Symbolic) | Asset Custody OS | §2C retrieval_timeout_check timer, CT10 guard | Max days in RETRIEVAL_PENDING before auto-LOST. |
| P21 | AC_CUSTODY_PATTERN_FAIL_COUNT | Integer | TBD (Symbolic) | Asset Custody OS | §4 CUSTODY_PATTERN_UPDATED guard (INV-ACO-06) | Failure count triggering pattern signal. |
| P22 | AC_CUSTODY_PATTERN_WINDOW_DAYS | Integer (days) | TBD (Symbolic) | Asset Custody OS | §4 CUSTODY_PATTERN_UPDATED window (INV-ACO-06) | Rolling window for pattern evaluation. |
| P113 | ACS_DEVICE_DISPATCH_CONFIRMATION_WINDOW | Integer (hours) | TBD (Symbolic) | Asset Custody OS | §2C dispatch_confirmation_timeout_check timer, OT6 | Max time between dispatch and CSP confirmation. |
| P159 | ACO_WRITE_OFF_WINDOW | Integer (days) | 45 (placeholder; range 30-60) | Asset Custody OS | §2C write_off_check timer, CT12 guard (INV-ACO-16) | Days from RETRIEVAL_PENDING before auto-write-off. |
| P160 | ACO_MAX_CARRY_CAP | Integer (units) | 999999 (placeholder; TBD) | Asset Custody OS | §1 INV-ACO-15, §3.3 carry_fee_capped | MANDATORY hard cap on total carry fee per device. |
| P161 | ACO_DEVICE_VALUE | Integer (units) | 0 (placeholder; TBD) | Asset Custody OS | §4 DEVICE_WRITE_OFF_CONFIRMED liability computation | Device replacement value for write-off liability. |

**TBD parameter defaults:** Per Rule 8, all TBD parameters use conservative placeholders. P159 = 45 days (midpoint of 30-60 range). P160 = 999999 (most permissive — highest cap). P161 = 0 (most permissive — no device value penalty). P19, P20, P21, P22, P113 = Symbolic (must be calibrated before production). Service logs WARN at startup for each parameter using placeholder value.

**External reads (parameters owned by other OSes but consumed by this service):**

| P-number | Name | Owner (OS) | Used in (spec section) | How consumed |
|---|---|---|---|---|
| P46 | DAO_N_MAX_ACTIVE_CONNECTIONS | Demand & Allocation OS / Capacity OS | §3.2 OT2/OT3 guard (INV-ACO-14) | HTTP GET to capacity-svc at ordering approval time. Not a local config read. |

> **Note:** The OS doc refers to the capacity cap as "P60." In SPR v1.17, the max active connections parameter is P46. ACS reads the current cap value via HTTP from capacity-svc — it does not load P46 from local config.

#### OS Parameter Traceability

> **Purpose:** Maps every Asset Custody OS v1.5 conceptual parameter to its SPR-registered equivalent. OS P-numbers are authoring-time references; SPR P-numbers are the runtime-authoritative identifiers.

| OS Conceptual ID | OS Description | SPR Registered ID | SPR Name | Notes |
|---|---|---|---|---|
| OS P19 | Idle threshold (days) | P19 | AC_IDLE_THRESHOLD_DAYS | Direct 1:1 mapping. |
| OS P20 | Max retrieval window (days) | P20 | AC_MAX_RETRIEVAL_WINDOW_DAYS | Direct 1:1 mapping. |
| OS P21 | Custody pattern fail count | P21 | AC_CUSTODY_PATTERN_FAIL_COUNT | Direct 1:1 mapping. |
| OS P22 | Custody pattern window (days) | P22 | AC_CUSTODY_PATTERN_WINDOW_DAYS | Direct 1:1 mapping. |
| OS P46 (external) | Max active connections / device cap | P46 | DAO_N_MAX_ACTIVE_CONNECTIONS | External read via HTTP GET to capacity-svc. Not a local config read. OS doc refers to this as "P60" — SPR canonical ID is P46. |
| OS P113 | Dispatch confirmation window (hours) | P113 | ACS_DEVICE_DISPATCH_CONFIRMATION_WINDOW | Direct 1:1 mapping. |
| OS P159 | Write-off window (days) | P159 | ACO_WRITE_OFF_WINDOW | Direct 1:1 mapping. |
| OS P160 | Max carry fee cap (units) | P160 | ACO_MAX_CARRY_CAP | Direct 1:1 mapping. MANDATORY hard cap per INV-ACO-15. |
| OS P161 | Device value (units) | P161 | ACO_DEVICE_VALUE | Direct 1:1 mapping. Used for write-off liability computation. |

---

## §4 — Event Emission Rules

> **All ACS events are CANONICAL.** Every event below is ESR-registered and routed via HttpRoutingPublisher to declared consumers. CUSTODY_STATE_CHANGED was reclassified from INTERNAL to CANONICAL (FACT) per ESR v2.19 — PS is a required consumer.

> **SERIALIZATION RULE:** All fields in camelCase (Java). On wire, serialize as snake_case via Jackson SNAKE_CASE. Examples: netboxId -> netbox_id, cspId -> csp_id, satisfiesCustodyGate -> satisfies_custody_gate.

### §4.0 — Emitted Event Parity Table

| # | Event Name | ESR Emitter | ESR Consumers | Scaffold S09 Consumers | Build Spec Consumers | Status |
|---|---|---|---|---|---|---|
| 1 | CUSTODY_STATE_CHANGED | ACS | PS (req), projection layer (non-required) | PS (req), projection layer (non-required) | PS (req), projection layer (non-required) | MATCH |
| 2 | CUSTODY_CARRY_FEE_ACCRUED | ACS | PS (req) | CS (req), PS (req), projection layer (non-required) | CS (req), PS (req), projection layer (non-required) | ANNOTATED GAP — ESR lists PS only; Scaffold adds CS. Build spec follows Scaffold (runtime-correct). ESR-to-Scaffold consumer list reconciliation is an upstream doc gap, not a build spec error. |
| 3 | CUSTODY_CONDITION_CLASSIFIED | ACS | PS (req) | PS (req), projection layer (non-required) | PS (req), projection layer (non-required) | MATCH |
| 4 | CUSTODY_CONFIRMED | ACS | PS (Tranche 2 gate), XS (custody resolution gate) | PS (req), XS (req), projection layer (non-required) | PS (req), XS (req), projection layer (non-required) | MATCH |
| 5 | CUSTODY_PATTERN_UPDATED | ACS | ES (custody pattern input) | projection layer (non-required) | projection layer (non-required) | ANNOTATED GAP — ESR lists ES as consumer; Scaffold routes to projection only. Routing Registry amendment needed if ES requires direct routing. |
| 6 | DEVICE_ORDER_REQUESTED | ACS | projection layer (non-required) | projection layer (non-required) | projection layer (non-required) | MATCH |
| 7 | DEVICE_ORDER_APPROVED | ACS | projection layer (non-required), Wiom Ops | projection layer (non-required) | projection layer (non-required) | MATCH |
| 8 | DEVICE_ORDER_REJECTED | ACS | projection layer (non-required) | projection layer (non-required) | projection layer (non-required) | MATCH |
| 9 | DEVICE_ORDER_DISPATCHED | ACS | projection layer (non-required) | projection layer (non-required) | projection layer (non-required) | MATCH |
| 10 | DEVICE_ORDER_TIMEOUT | ACS | projection layer (non-required) | projection layer (non-required) | projection layer (non-required) | MATCH |
| 11 | DEVICE_WRITE_OFF_TRIGGERED | ACS | (not specified — projection implicit) | projection layer (non-required) | projection layer (non-required) | MATCH |
| 12 | DEVICE_WRITE_OFF_CONFIRMED | ACS | XS (custody gate), PS (liability settlement), ES (pattern signal) | XS (req), PS (req), ES, projection layer (non-required) | XS (req), PS (req), ES, projection layer (non-required) | MATCH |

> **Note:** ASSET_LIABILITY_SETTLED is NOT emitted by ACS. Per ESR v2.19, ASSET_LIABILITY_SETTLED is owned by PS (Payment Service). ACS emits DEVICE_WRITE_OFF_CONFIRMED; PS consumes it and emits ASSET_LIABILITY_SETTLED downstream.

---

### Event: CUSTODY_STATE_CHANGED

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL (FACT)** — ESR v2.19 classifies as FACT. PS is required consumer. Also persisted to event_publication for Fivetran CDC -> Snowflake. |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | ACS (this service) |
| Java record name | CustodyStateChanged |
| Trigger condition | Any custody lifecycle state transition (CT1-CT16) |
| Idempotency key | netboxId + previousState + newState + occurredAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | PS (required), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated at publication |
| aggregateType | String | Yes | "DeviceCustody" |
| netboxId | UUID | Yes | Device identifier |
| cspId | UUID | Yes | Current custodian |
| previousState | Enum | Yes | CUSTODIED / DEPLOYED / IDLE / RETRIEVAL_PENDING / RETURNED / DAMAGED / LOST / WRITTEN_OFF / REASSIGNED |
| newState | Enum | Yes | Same enum as previousState |
| transitionReason | Enum | Yes | INSTALLATION_CONFIRMED / CUSTOMER_DEACTIVATED / RETRIEVAL_INITIATED / HANDOVER_CONFIRMED / LOSS_DECLARED / RETRIEVAL_TIMEOUT / DAMAGE_CONFIRMED / WRITEOFF_CONFIRMED / REASSIGNMENT_RECORDED / EXIT_TRIGGERED |
| idleDays | Integer | Conditional | Required when newState = CUSTODIED or IDLE. Absent for DEPLOYED and terminal states. |
| transitionedAt | Instant | Yes | Timestamp of state transition |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of inbound event |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:**
- previousState = newState -> reject with ERR_INVALID_TRANSITION
- Invalid state enum -> reject
- idleDays absent when newState = CUSTODIED or IDLE -> reject

ESR parity: Verified against ESR v2.19 CUSTODY_STATE_CHANGED. Field count: 7/7. Zero missing required fields. Zero extra fields. (ESR fields: netbox_id, csp_id, previous_state, new_state, transition_reason, idle_days, transitioned_at + base envelope. Build spec maps all via camelCase.)

---

### Event: CUSTODY_CARRY_FEE_ACCRUED

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | ACS (this service) |
| Java record name | CustodyCarryFeeAccrued |
| Trigger condition | Carry-fee accrual cycle completes for a CSP with idle devices exceeding P19 threshold |

**Aggregation model:** Carry fee accrual is computed per device (idle_days increment per calendar day per device in CUSTODIED or IDLE exceeding P19 threshold, hard-capped at P160 per device) and aggregated per CSP per settlement cycle. The totalAccrualUnits field is the CSP-level aggregate. Per-device breakdown is available via drillDownRef.

| Idempotency key | cspId + cycleStart + cycleEnd |
| Emit timing | TRANSACTIONAL |
| Routing targets | CS (req), PS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "CspCustody" |
| cspId | UUID | Yes | CSP whose idle devices accrued |
| totalAccrualUnits | Integer | Yes | >= 0. Units only, no currency (INV-ACO-03). |
| idleDeviceCount | Integer | Yes | >= 0. Count of devices in CUSTODIED or IDLE exceeding P19. |
| cycleStart | Instant | Yes | Settlement cycle start |
| cycleEnd | Instant | Yes | Must be > cycleStart |
| drillDownRef | String | Yes | Reference ID for per-device breakdown |
| actor | String | Yes | "scheduler" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | Null (root event — scheduler-initiated) |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:**
- totalAccrualUnits < 0 -> reject
- cycleEnd <= cycleStart -> reject
- idleDeviceCount < 0 -> reject

ESR parity: Verified against ESR v2.19 CUSTODY_CARRY_FEE_ACCRUED. Field count: 6/6. Zero missing required fields. Zero extra fields. (ESR fields: csp_id, total_accrual_units, idle_device_count, cycle_start, cycle_end, drill_down_ref + base envelope. Build spec maps all via camelCase.)

---

### Event: CUSTODY_CONDITION_CLASSIFIED

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | ACS (this service) |
| Java record name | CustodyConditionClassified |
| Trigger condition | CONDITION_CLASSIFICATION command processed for a device in RETURNED or RETRIEVAL_PENDING state |
| Idempotency key | netboxId + conditionClassification + classifiedAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | PS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "DeviceCustody" |
| netboxId | UUID | Yes | Device being classified |
| cspId | UUID | Yes | CSP who held custody |
| conditionClassification | Enum | Yes | FUNCTIONAL / DAMAGED / LOST only (INV-ACO-07) |
| conditionDetail | String | Yes | Free-text from field inspection (INV-ACO-10) |
| classifiedAt | Instant | Yes | Classification timestamp |
| actor | String | Yes | Ops user who classified |
| correlationId | String | Yes | From MDC |
| causationId | String | No | Null (root event — command-initiated) |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:**
- conditionClassification not in enum -> reject
- conditionDetail absent -> reject (INV-ACO-10)
- No inspection_report_ref in command -> reject (INV-ACO-07)

ESR parity: Verified against ESR v2.19 CUSTODY_CONDITION_CLASSIFIED. Field count: 5/5. Zero missing required fields. Zero extra fields. (ESR fields: netbox_id, csp_id, condition_classification, condition_detail, classified_at + base envelope. Build spec maps all via camelCase.)

---

### Event: CUSTODY_CONFIRMED

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | ACS (this service) |
| Java record name | CustodyConfirmed |
| Trigger condition | All devices for a CSP reach terminal state (RETURNED, DAMAGED, LOST, or WRITTEN_OFF) during exit/deactivation — INV-ACO-11 |
| Idempotency key | cspId + confirmedAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | PS (req), XS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "CspCustody" |
| cspId | UUID | Yes | CSP whose custody is fully resolved |
| totalDevicesResolved | Integer | Yes | >= 1. Count of NetBoxes in terminal state. |
| resolutionSummary | Object | Yes | `{returned: N, damaged: N, lost: N, writtenOff: N}` — must sum to totalDevicesResolved |
| confirmedAt | Instant | Yes | When all devices reached terminal |
| actor | String | Yes | "scheduler" (custody_confirmation_check timer) |
| correlationId | String | Yes | From MDC |
| causationId | String | No | Null |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:**
- totalDevicesResolved < 1 -> reject
- resolutionSummary sum != totalDevicesResolved -> reject
- Any device for csp_id not in terminal state -> suppress (INV-ACO-11)

ESR parity: Verified against ESR v2.19 CUSTODY_CONFIRMED. Field count: 4/4. Zero missing required fields. Zero extra fields. (ESR fields: csp_id, total_devices_resolved, resolution_summary, confirmed_at + base envelope. Build spec maps all via camelCase.)

---

### Event: CUSTODY_PATTERN_UPDATED

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | ACS (this service) |
| Java record name | CustodyPatternUpdated |
| Trigger condition | Pattern breach: failure_count >= P21 in P22 rolling window. Pattern clear: correction below threshold. One event per state change (INV-ACO-06a). Write-off feeds pattern (INV-ACO-17). |
| Idempotency key | cspId + patternState + assessedAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | projection layer (non-required) |

> **ROUTING GAP (ESR vs Scaffold):** ESR lists ES as consumer. Scaffold S09 and Routing Registry route to projection only. OS §7.2 confirms ES is semantic consumer. Routing Registry amendment needed if ES requires direct routing.

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "CspCustody" |
| cspId | UUID | Yes | CSP whose pattern changed |
| patternState | Enum | Yes | BREACH / CLEAR |
| failureCount | Integer | Yes | >= 0 |
| patternTypes | Array of String | Yes | Types of custody failures. Non-empty when patternState = BREACH. |
| windowRef | String | Yes | P22 rolling window reference |
| thresholdRef | String | Yes | P21 parameter reference |
| assessedAt | Instant | Yes | Assessment timestamp |
| actor | String | Yes | "system" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering state change |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:**
- patternState not in {BREACH, CLEAR} -> reject
- failureCount < 0 -> reject
- patternTypes empty when patternState = BREACH -> reject

ESR parity: Verified against ESR v2.19 CUSTODY_PATTERN_UPDATED. Field count: 7/7. Zero missing required fields. Zero extra fields. (ESR fields: csp_id, pattern_state, failure_count, pattern_types, window_ref, threshold_ref, assessed_at + base envelope. Build spec maps all via camelCase.)

---

### Event: DEVICE_ORDER_REQUESTED

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | ACS (this service) |
| Java record name | DeviceOrderRequested |
| Trigger condition | OT1: CSP submits DEVICE_ORDER_REQUEST -> REQUESTED state entered |
| Idempotency key | requestId (newly generated, unique by construction) |
| Emit timing | TRANSACTIONAL |
| Partition key | csp_id |
| Routing targets | projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "DeviceOrder" |
| requestId | UUID | Yes | Newly generated order identifier |
| cspId | UUID | Yes | CSP requesting device |
| quantityRequested | Integer | Yes | >= 1 |
| requestedAt | Instant | Yes | Order creation timestamp |
| actor | String | Yes | From MDC (CSP user) |
| correlationId | String | Yes | From MDC |
| causationId | String | No | Null (root event) |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:**
- quantityRequested < 1 -> reject
- cspId absent -> reject

ESR parity: Verified against ESR v2.19 DEVICE_ORDER_REQUESTED. Field count: 4/4. Zero missing required fields. Zero extra fields. (ESR fields: request_id, csp_id, quantity_requested, requested_at + base envelope. Build spec maps all via camelCase.)

---

### Event: DEVICE_ORDER_APPROVED

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | ACS (this service) |
| Java record name | DeviceOrderApproved |
| Trigger condition | OT2: Capacity OS cap check passes -> APPROVED state entered |
| Idempotency key | requestId + APPROVED + approvedAt |
| Emit timing | TRANSACTIONAL |
| Partition key | csp_id |
| Routing targets | projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "DeviceOrder" |
| requestId | UUID | Yes | Order identifier |
| cspId | UUID | Yes | CSP |
| quantityApproved | Integer | Yes | >= 1 |
| capAtApproval | Integer | Yes | P46 cap value at time of approval |
| currentDeviceCount | Integer | Yes | CSP current device count |
| approvedAt | Instant | Yes | Approval timestamp |
| actor | String | Yes | "system" (cap check is automated) |
| correlationId | String | Yes | From MDC |
| causationId | String | No | Null |
| occurredAt | Instant | Yes | Publication timestamp |

ESR parity: Verified against ESR v2.19 DEVICE_ORDER_APPROVED. Field count: 6/6. Zero missing required fields. Zero extra fields. (ESR fields: request_id, csp_id, quantity_approved, cap_at_approval, current_device_count, approved_at + base envelope. Build spec maps all via camelCase.)

---

### Event: DEVICE_ORDER_REJECTED

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | ACS (this service) |
| Java record name | DeviceOrderRejected |
| Trigger condition | OT3: Cap check fails, CSP ineligible, or duplicate request -> REJECTED terminal entered |
| Idempotency key | requestId + REJECTED + rejectedAt |
| Emit timing | TRANSACTIONAL |
| Partition key | csp_id |
| Routing targets | projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "DeviceOrder" |
| requestId | UUID | Yes | Order identifier |
| cspId | UUID | Yes | CSP |
| rejectionReason | Enum | Yes | CAP_EXCEEDED / ELIGIBILITY_FAILED / DUPLICATE_REQUEST |
| rejectedAt | Instant | Yes | Rejection timestamp |
| actor | String | Yes | "system" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | Null |
| occurredAt | Instant | Yes | Publication timestamp |

ESR parity: Verified against ESR v2.19 DEVICE_ORDER_REJECTED. Field count: 4/4. Zero missing required fields. Zero extra fields. (ESR fields: request_id, csp_id, rejection_reason, rejected_at + base envelope. Build spec maps all via camelCase.)

---

### Event: DEVICE_ORDER_DISPATCHED

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | ACS (this service) |
| Java record name | DeviceOrderDispatched |
| Trigger condition | OT4: Wiom Ops confirms dispatch -> DISPATCHED state entered |
| Idempotency key | requestId + DISPATCHED + dispatchedAt |
| Emit timing | TRANSACTIONAL |
| Partition key | csp_id |
| Routing targets | projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "DeviceOrder" |
| requestId | UUID | Yes | Order identifier |
| cspId | UUID | Yes | CSP |
| dispatchRef | String | Yes | Logistics reference |
| dispatchedAt | Instant | Yes | Dispatch timestamp |
| actor | String | Yes | From MDC (Ops user) |
| correlationId | String | Yes | From MDC |
| causationId | String | No | Null |
| occurredAt | Instant | Yes | Publication timestamp |

ESR parity: Verified against ESR v2.19 DEVICE_ORDER_DISPATCHED. Field count: 4/4. Zero missing required fields. Zero extra fields. (ESR fields: request_id, csp_id, dispatch_ref, dispatched_at + base envelope. Build spec maps all via camelCase.)

---

### Event: DEVICE_ORDER_TIMEOUT

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | ACS (this service) |
| Java record name | DeviceOrderTimeout |
| Trigger condition | OT6: dispatch_confirmation_timeout_check fires -> P113 elapsed without receipt confirmation |
| Idempotency key | requestId + DISPATCH_TIMEOUT + expiredAt |
| Emit timing | TRANSACTIONAL |
| Partition key | csp_id |
| Routing targets | projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "DeviceOrder" |
| requestId | UUID | Yes | Order identifier |
| cspId | UUID | Yes | CSP |
| expiredAt | Instant | Yes | Timeout timestamp |
| dispatchConfirmationWindow | Integer | Yes | P113 value at time of timeout |
| actor | String | Yes | "scheduler" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | Null |
| occurredAt | Instant | Yes | Publication timestamp |

ESR parity: Verified against ESR v2.19 DEVICE_ORDER_TIMEOUT. Field count: 4/4. Zero missing required fields. Zero extra fields. (ESR fields: request_id, csp_id, expired_at, dispatch_confirmation_window + base envelope. Build spec maps all via camelCase.)

---

### Event: DEVICE_WRITE_OFF_TRIGGERED

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | ACS (this service) |
| Java record name | DeviceWriteOffTriggered |
| Trigger condition | write_off_check timer fires for device in RETRIEVAL_PENDING exceeding P159 — informational pre-signal before WRITTEN_OFF transition |
| Idempotency key | netboxId + WRITE_OFF_TRIGGERED + triggeredAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "DeviceCustody" |
| netboxId | UUID | Yes | Device approaching write-off |
| cspId | UUID | Yes | Custodian CSP |
| returnInitiatedAt | Instant | Yes | When RETRIEVAL_PENDING was entered |
| writeOffWindow | Integer | Yes | P159 value |
| triggeredAt | Instant | Yes | Timer fire timestamp |
| actor | String | Yes | "scheduler" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | Null |
| occurredAt | Instant | Yes | Publication timestamp |

ESR parity: Verified against ESR v2.19 DEVICE_WRITE_OFF_TRIGGERED. Field count: 5/5. Zero missing required fields. Zero extra fields. (ESR fields: netbox_id, csp_id, return_initiated_at, write_off_window, triggered_at + base envelope. Build spec maps all via camelCase.)

---

### Event: DEVICE_WRITE_OFF_CONFIRMED

| Field | Value |
|---|---|
| Event class | **FACT** |
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | SIDE-EFFECT-SENSITIVE (triggers liability settlement in Payment OS, custody gate in Exit OS) |
| Authorised emitter | ACS (this service) |
| Java record name | DeviceWriteOffConfirmed |
| Trigger condition | CT12: Device enters WRITTEN_OFF terminal state. Carry fee stopped. Liability computed. |
| Idempotency key | netboxId + WRITTEN_OFF + confirmedAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | XS (req), PS (req), ES, projection layer (non-required) |

> **CROSS-DOCUMENT CONFLICT (OS INV-ACO-03 vs ESR v2.19):** OS prohibits monetary constants. ESR defines fields as paise. This spec follows INV-ACO-03 — all fields emitted as Integer units. PS interprets using Rate Card. Agent: implement as Integer units. This is a temporary implementation assumption pending architecture resolution by Satyam. Do not treat as settled architecture truth. When Satyam resolves whether ESR or OS wins, this annotation will be updated or removed.

> **PS downstream note:** PS consumes this event and emits ASSET_LIABILITY_SETTLED. ACS does not emit ASSET_LIABILITY_SETTLED.

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "DeviceCustody" |
| netboxId | UUID | Yes | Device written off |
| cspId | UUID | Yes | Custodian CSP |
| accruedCarryFee | Integer | Yes | Total carry fee units accrued (capped at P160) |
| carryFeeCap | Integer | Yes | P160 value at time of write-off |
| deviceValue | Integer | Yes | P161 value |
| totalLiability | Integer | Yes | min(accruedCarryFee, carryFeeCap) + deviceValue |
| depositForfeited | Integer | Yes | min(depositHeld, totalLiability) |
| residual | Integer | Yes | totalLiability - depositForfeited. May be 0. |
| satisfiesCustodyGate | Boolean | Yes | Always true from write-off path. ACS's verdict per OS §6.5. |
| confirmedAt | Instant | Yes | Write-off confirmation timestamp |
| actor | String | Yes | "scheduler" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of DEVICE_WRITE_OFF_TRIGGERED |
| occurredAt | Instant | Yes | Publication timestamp |

ESR parity: Verified against ESR v2.19 DEVICE_WRITE_OFF_CONFIRMED. Field count: 12/12. Zero missing required fields. Zero extra fields. (ESR fields: netbox_id, csp_id, accrued_carry_fee, carry_fee_cap, device_value, total_liability, deposit_forfeited, residual, satisfies_custody_gate, confirmed_at + base envelope. Build spec maps all via camelCase.)

**Governance:** Terminal. Carry fee stops. Exit OS S5 custody gate satisfied for this device.

---

## §5 — Event Consumption Rules

> **AGENT RULE:** Implement an HTTP endpoint for every event listed. ServiceAuthorizationFilter handles authorization automatically. For HTTP calls received that do not map to a listed endpoint: return 404 + LOG_UNLISTED_EVENT_RECEIVED.

> **CONCURRENCY MODEL (Checklist #21):** ACS has 10+ HTTP event/command inputs + 3 event dispatches + 5 internal timers that may mutate the same device (netbox_id) entity. Per-device sequential processing is enforced by the partitioning model (partition key = netbox_id for device-scoped events, csp_id for CSP-scoped events). All handlers execute within @Transactional. Forward-only state guards (INV-ACO-02) reject out-of-order mutations. INV-ACO-13 (one active order per CSP) prevents concurrent ordering conflicts via row-level unique constraint.

### Consumed event: CL_DEACTIVATION_INITIATED

| Field | Value |
|---|---|
| Published by | Connection Lifecycle Service (CLS) via connection-svc |
| HTTP endpoint | POST /custody/deactivation-initiated |
| State derivation | **SEQUENCE-DEPENDENT** — requires device in DEPLOYED state to transition to IDLE |
| Authorization | ServiceAuthorizationFilter verifies caller is connection-svc via Permit.io. Unauthorized caller -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | connection_id must map to a netbox_id in device_custody (via current_connection_id lookup). csp_id must match device's current custodian. Device must be in DEPLOYED state. |
| Action on receipt | Transition device from DEPLOYED to IDLE (CT4). Set idle_days = 0. Set idle counter start = event timestamp. Clear current_customer_id and current_connection_id. Emit CUSTODY_STATE_CHANGED. |
| Guard condition | Device is in DEPLOYED state AND current_connection_id matches event's connection_id |
| Guard failure behavior | If device not found by connection_id: return 200 (no device linked to this connection — not an error for ACS). If device not in DEPLOYED: return 200 (idempotent — device may have already transitioned via another path). LOG_UNEXPECTED_STATE_EVENT. |
| Idempotency check | processed_events check using eventId before any state write. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in CLS retries automatically. ACS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| connectionId | UUID | Yes | Connection entering PENDING_DEACTIVATION |
| cspId | UUID | Yes | Assigned CSP |
| zoneId | String | Yes | Connection's zone |
| deactivationReason | Enum | Yes | USER_DEACTIVATION_REQUEST / SYSTEM_DEACTIVATION / PAUSE_DURATION_EXCEEDED |
| initiatedAt | Instant | Yes | Timestamp of PENDING_DEACTIVATION entry |

**Consumption scope:** ACS uses this event solely to identify the netbox that was serving this connection and transition it from DEPLOYED to IDLE. The deactivationReason and zoneId are logged but do not affect ACS state logic.

---

### Consumed event: EXIT_INITIATED

| Field | Value |
|---|---|
| Published by | Exit Service (XS) via exit-svc |
| HTTP endpoint | POST /custody/exit-initiated |
| State derivation | **TRUTH-DERIVED** — recomputes from current device states. All non-terminal devices for this CSP transition to RETRIEVAL_PENDING regardless of current state. |
| Authorization | ServiceAuthorizationFilter verifies caller is exit-svc via Permit.io. Unauthorized caller -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must exist in device_custody table. At least one device must be in a non-terminal state for this csp_id. |
| Action on receipt | For every device owned by this csp_id that is in CUSTODIED, DEPLOYED, or IDLE state: transition to RETRIEVAL_PENDING (CT2/CT5/CT7). Set retrieval_pending_since = now. Pause idle counter. For each device transitioned, emit CUSTODY_STATE_CHANGED. Create/update csp_exit_tracking record: exit_in_progress = true, exit_initiated_at = now, exit_type = event.exitType. |
| Guard condition | csp_id has at least one device in non-terminal state |
| Guard failure behavior | If no devices found for csp_id: return 200 + LOG_NO_DEVICES_FOR_CSP. If all devices already terminal: return 200 + LOG_ALL_DEVICES_TERMINAL. |
| Idempotency check | processed_events check using eventId. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in XS retries automatically. ACS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| cspId | UUID | Yes | Exiting CSP |
| exitType | Enum | Yes | VOLUNTARY / B1 / B2 |
| exitReasonCode | String | Yes | Exit reason |
| triggerSource | String | Yes | What initiated the exit |
| initiatedAt | Instant | Yes | Exit initiation timestamp |

---

### Consumed event: EXIT_STAGE_CHANGED

| Field | Value |
|---|---|
| Published by | Exit Service (XS) via exit-svc |
| HTTP endpoint | POST /custody/exit-stage-changed |
| State derivation | **SEQUENCE-DEPENDENT** — ACS only acts on S5 (offboarding) stage. Other stages are no-ops. |
| Authorization | ServiceAuthorizationFilter verifies caller is exit-svc via Permit.io. Unauthorized caller -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must exist in device_custody. new_stage must be a valid stage (S0-S6). |
| Action on receipt | If new_stage = S5: log S5 entry for CSP custody tracking. Custody confirmation check becomes more urgent. If new_stage is any other value: log receipt, no state action. |
| Guard condition | csp_id exists in device_custody |
| Guard failure behavior | If csp_id not found: return 200 + LOG_UNKNOWN_CSP_EXIT_STAGE. No action. |
| Idempotency check | processed_events check using eventId. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in XS retries automatically. ACS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| cspId | UUID | Yes | Exiting CSP |
| previousStage | Enum | Yes | S0-S6 |
| newStage | Enum | Yes | S0-S6 |
| stageReason | String | Yes | Reason for stage transition |
| transitionedAt | Instant | Yes | Stage transition timestamp |

---

### Consumed event: EXIT_COMPLETED

| Field | Value |
|---|---|
| Published by | Exit Service (XS) via exit-svc |
| HTTP endpoint | POST /custody/exit-completed |
| State derivation | **TRUTH-DERIVED** — terminal confirmation. ACS marks exit as complete for this CSP regardless of current device states (devices should already be terminal by this point). |
| Authorization | ServiceAuthorizationFilter verifies caller is exit-svc via Permit.io. Unauthorized caller -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must exist in device_custody. |
| Action on receipt | Update csp_exit_tracking: exit_complete = true, exit_completed_at = now. Archive custody records for this CSP. If any devices are still in non-terminal state (should not happen per INV-ACO-11), log LOG_DEVICES_NOT_TERMINAL_AT_EXIT_COMPLETE as ops alert. |
| Guard condition | csp_id exists in device_custody |
| Guard failure behavior | If csp_id not found: return 200 + LOG_UNKNOWN_CSP_EXIT_COMPLETE. No action. |
| Idempotency check | processed_events check using eventId. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in XS retries automatically. ACS must be idempotent. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| cspId | UUID | Yes | Exiting CSP |
| exitType | Enum | Yes | VOLUNTARY / B1 / B2 |
| exitReasonCode | String | Yes | Exit reason |
| riskStateAtExit | String | Yes | CSP risk state at exit |
| integrityFlag | Boolean | Yes | Integrity classification |
| fpvTypes | Array of String | Yes | FPV types associated |
| exitFinancialStatus | Enum | Yes | CLEAN / RESIDUAL_DUE / WRITTEN_OFF |
| completedAt | Instant | Yes | Exit completion timestamp |

---

## §6 — Command Interface

> **AGENT RULE:** Implement only the commands listed. No additional endpoints. If a caller needs something not listed, flag it — do not build it.

| Command name | HTTP method + path | Caller | Input fields + types | Validation rules | Output / events published |
|---|---|---|---|---|---|
| DEVICE_ORDER_REQUEST | POST /custody/orders | CSP App via API Gateway | cspId: UUID, quantityRequested: Integer | cspId required. quantityRequested >= 1. INV-ACO-13: no active order for this csp_id. | 202 Accepted. DEVICE_ORDER_REQUESTED emitted. Async cap check initiated. On approval: DEVICE_ORDER_APPROVED. On rejection: DEVICE_ORDER_REJECTED. |
| DISPATCH_CONFIRMATION | POST /custody/orders/{requestId}/dispatch | Wiom Ops via API Gateway | requestId: UUID (path), dispatchRef: String | requestId must exist in APPROVED state. dispatchRef required. | 200 OK. DEVICE_ORDER_DISPATCHED emitted. |
| RECEIPT_CONFIRMATION | POST /custody/orders/{requestId}/receipt | CSP App via API Gateway | requestId: UUID (path), netboxIds: Array of UUID | requestId must exist in DISPATCHED state. netboxIds count must match quantityApproved. Each netboxId must not already exist in device_custody. | 200 OK. For each netboxId: device_custody record created in CUSTODIED state. CUSTODY_STATE_CHANGED emitted per device. Order record updated. INV-ACO-12 satisfied. |
| CUSTOMER_INSTALLATION_REPORT | POST /custody/devices/{netboxId}/install | Ops/System via API Gateway | netboxId: UUID (path), customerId: UUID, connectionId: UUID | Device must be in CUSTODIED state. customerId and connectionId required. | 200 OK. CT1 transition. CUSTODY_STATE_CHANGED emitted. |
| CUSTOMER_DEACTIVATION_REPORT | POST /custody/devices/{netboxId}/deactivate-customer | Ops/System via API Gateway | netboxId: UUID (path), connectionId: UUID | Device must be in DEPLOYED state. connectionId must match current_connection_id. | 200 OK. CT4 transition. CUSTODY_STATE_CHANGED emitted. |
| RETRIEVAL_INITIATION | POST /custody/devices/{netboxId}/initiate-retrieval | CSP App or System via API Gateway | netboxId: UUID (path), reason: String | Device must be in CUSTODIED, DEPLOYED, or IDLE state. | 200 OK. CT2/CT5/CT7 transition to RETRIEVAL_PENDING. CUSTODY_STATE_CHANGED emitted. |
| HANDOVER_CONFIRMATION | POST /custody/devices/{netboxId}/handover | Ops via API Gateway | netboxId: UUID (path), receivedBy: String | Device must be in RETRIEVAL_PENDING state. | 200 OK. CT9 transition to RETURNED. CUSTODY_STATE_CHANGED emitted. |
| CONDITION_CLASSIFICATION | POST /custody/devices/{netboxId}/classify | Ops via API Gateway | netboxId: UUID (path), conditionClassification: Enum (FUNCTIONAL/DAMAGED/LOST), conditionDetail: String, inspectionReportRef: String | Device must be in RETURNED or RETRIEVAL_PENDING state. inspectionReportRef required (INV-ACO-07). conditionClassification must be valid enum. | 200 OK. CUSTODY_CONDITION_CLASSIFIED emitted. If DAMAGED: CT11 transition (RETRIEVAL_PENDING -> DAMAGED). State updated with classification. |
| LOSS_DECLARATION | POST /custody/devices/{netboxId}/declare-loss | CSP App via API Gateway | netboxId: UUID (path), circumstances: String, declarationTimestamp: Instant | Device must be in CUSTODIED or IDLE state (CT3/CT8). circumstances required (auditable). | 200 OK. CT3/CT8 transition to LOST. CUSTODY_STATE_CHANGED emitted. |
| REDEPLOYMENT | POST /custody/devices/{netboxId}/redeploy | Ops/System via API Gateway | netboxId: UUID (path), customerId: UUID, connectionId: UUID | Device must be in IDLE state (CT6). customerId and connectionId required. | 200 OK. CT6 transition to DEPLOYED. CUSTODY_STATE_CHANGED emitted. Idle counter reset (INV-ACO-05a). |

**Deduplication rule:** External commands with duplicate business keys return 200 + existing record. Business key for DEVICE_ORDER_REQUEST: csp_id + active order check (INV-ACO-13). Business key for RECEIPT_CONFIRMATION: requestId + netboxIds combination. Other commands: netboxId + current_state (if already in target state, return 200).

---

## §6B — Read Interface

> **AGENT RULE:** Read endpoints are query-only. They must NEVER mutate state, publish events, or trigger side effects. They read from the service's own PostgreSQL — no cross-service reads.

| Endpoint | HTTP method + path | Caller | Response payload | Notes |
|---|---|---|---|---|
| CSP Devices | GET /custody/csp/{csp_id}/devices | Ops Admin via API Gateway | `{ data: [ { netbox_id, custody_state, assigned_at, last_connection_id } ], metadata: { data_freshness: "real-time", last_updated_at: <last custody event timestamp>, service: "custody-svc", version: "1.1" } }` | Paginated (offset + limit, default limit 20). All devices under CSP custody. No mutation. |
| Device Status | GET /custody/device/{netbox_id}/status | Ops Admin via API Gateway | `{ data: { netbox_id, custody_state, csp_id, assigned_at, current_connection_id, condition_classification, last_state_change_at }, metadata: { data_freshness: "real-time", last_updated_at: <last custody event timestamp>, service: "custody-svc", version: "1.1" } }` | Single device custody snapshot. No mutation. |
| CSP Liability | GET /custody/csp/{csp_id}/liability | Ops Admin via API Gateway | `{ data: { csp_id, total_liability_units, deposit_held, net_exposure }, metadata: { data_freshness: "real-time", last_updated_at: <last custody event timestamp>, service: "custody-svc", version: "1.1" } }` | Computed custody liability summary. No mutation. |

**Suppression:** Ops-only. NO CSP App or Customer App endpoints for custody reads.

**Authorization:** All read endpoints require valid Ops JWT/OAuth token from API Gateway. Unauthorized → 403.

**Error handling:**
- csp_id / netbox_id not found → 404 + LOG_ENTITY_NOT_FOUND.
- Invalid pagination params → 400 + LOG_INVALID_PAGINATION.

---

## §7 — Idempotency Rules

> **AGENT RULE:** Idempotency must protect state writes, event publications, and external side effects.

| Operation | Idempotency key | Deduplication mechanism | Behavior on duplicate |
|---|---|---|---|
| Handle CL_DEACTIVATION_INITIATED | event.eventId | processed_events table check | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. No state change. No event. |
| Handle EXIT_INITIATED | event.eventId | processed_events table check | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. No state change. No event. |
| Handle EXIT_STAGE_CHANGED | event.eventId | processed_events table check | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. No state change. No event. |
| Handle EXIT_COMPLETED | event.eventId | processed_events table check | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. No state change. No event. |
| DEVICE_ORDER_REQUEST command | csp_id + active_order_check | Query device_orders for active records with same csp_id | Return 200 + existing request_id. LOG_DUPLICATE_ORDER_SUPPRESSED. |
| RECEIPT_CONFIRMATION command | requestId | processed_events check + order state check | Return 200 + existing netbox records. LOG_DUPLICATE_RECEIPT_SUPPRESSED. |
| Publish CUSTODY_STATE_CHANGED | netbox_id + previous_state + new_state + occurred_at | processed_events check before publishEvent() | Silently skip. LOG_DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish CUSTODY_CARRY_FEE_ACCRUED | csp_id + cycle_start + cycle_end | processed_events check before publishEvent() | Silently skip. LOG_DUPLICATE_ACCRUAL_SUPPRESSED. |
| Publish CUSTODY_CONFIRMED | csp_id + confirmed_at | processed_events check before publishEvent() | Silently skip. LOG_DUPLICATE_CONFIRMATION_SUPPRESSED. |
| Publish DEVICE_WRITE_OFF_CONFIRMED | netbox_id + WRITTEN_OFF + confirmed_at | processed_events check before publishEvent() | Silently skip. LOG_DUPLICATE_WRITEOFF_SUPPRESSED. |
| Timer: retrieval_timeout_check | netbox_id + RETRIEVAL_TIMEOUT + date(P20_deadline) | processed_events check | Timer no-op. LOG_TIMER_STALE_SKIP. |
| Timer: write_off_check | netbox_id + WRITE_OFF + date(P159_deadline) | processed_events check | Timer no-op. LOG_TIMER_STALE_SKIP. |
| Timer: dispatch_confirmation_timeout | request_id + DISPATCH_TIMEOUT + date(P113_deadline) | processed_events check | Timer no-op. LOG_TIMER_STALE_SKIP. |
| Timer: carry_fee_accrual_cycle | csp_id + ACCRUAL + cycle_start + cycle_end | processed_events check | Timer no-op. LOG_DUPLICATE_ACCRUAL_CYCLE_SKIP. |

**Processed events table schema:**

| Field | Type | Purpose |
|---|---|---|
| event_id | UUID | Primary dedup key — Spring Modulith eventId |
| idempotency_key | String | Business-level dedup key (composite where needed) |
| handler_name | String | Which handler processed this event |
| processed_at | ISO-8601 UTC | Audit trail |

---

## §8 — Failure Handling

> **AGENT RULE:** Every failure path below must be implemented explicitly. Every failure produces either a state change + event publication, an HTTP error response, or an ops alert.

| Failure scenario | Failure type | State after failure | Event published | HTTP response | Structured log code | Recovery path |
|---|---|---|---|---|---|---|
| Invalid state transition (§3.2 guard fails) | Domain | State unchanged | NONE | 422 | LOG_INVALID_TRANSITION | Caller must correct and retry |
| Duplicate inbound event (same eventId) | Validation | State unchanged | NONE | 200 (idempotent) | LOG_DUPLICATE_EVENT_DISCARDED | None needed |
| Invalid payload — required field missing | Validation | State unchanged | NONE | 400 | LOG_PAYLOAD_INVALID | Caller corrects payload |
| Unauthorized inbound call | Infrastructure | State unchanged | NONE | 403 | LOG_UNAUTHORIZED_INBOUND | Ops alert — routing registry misconfiguration |
| Outbound dispatch fails (downstream unreachable) | Infrastructure | State written. Event published. event_publication row incomplete. | Event published and persisted. | N/A — Modulith retries automatically | LOG_DISPATCH_INCOMPLETE | Automatic: Modulith retries on restart. |
| State write fails (DB error) | Infrastructure | State unchanged. Transaction rolls back. | NONE — rolled back atomically | 500 | LOG_STATE_WRITE_FAILED | Caller retries. No orphaned events. |
| Device not found (netbox_id not in state store) | Domain | State unchanged | NONE | 404 | LOG_DEVICE_NOT_FOUND | Caller verifies device exists. |
| Order not found (request_id not in orders table) | Domain | State unchanged | NONE | 404 | LOG_ORDER_NOT_FOUND | Caller verifies order exists. |
| Capacity OS cap check HTTP failure | Infrastructure | Order stays in REQUESTED (not auto-rejected) | NONE | N/A (async) | LOG_CAP_CHECK_FAILED | Retry cap check on next scheduler scan. Ops alert if persistent. |
| Duplicate device order (INV-ACO-13) | Domain | State unchanged | DEVICE_ORDER_REJECTED (DUPLICATE_REQUEST) | 409 | LOG_DUPLICATE_ORDER_REJECTED | CSP must wait for existing order to complete/expire. |
| Cap exceeded at ordering (INV-ACO-14) | Domain | Order transitions to REJECTED | DEVICE_ORDER_REJECTED (CAP_EXCEEDED) | 200 (order created then rejected) | LOG_CAP_EXCEEDED_REJECTION | CSP must reduce device count or wait for cap adjustment. |
| Carry-fee accrual partial emission (INV-ACO-09) | Domain | Accrual not emitted | NONE | N/A (scheduler) | LOG_PARTIAL_ACCRUAL_REJECTED | Ops alert. Roll to next cycle. |
| Write-off liability computation error | Infrastructure | State unchanged (no WRITTEN_OFF) | NONE | N/A (scheduler) | LOG_WRITEOFF_COMPUTATION_FAILED | Ops alert. Timer retries next cycle. |
| Connection not found for deactivation event | Domain | State unchanged | NONE | 200 (no device linked) | LOG_NO_DEVICE_FOR_CONNECTION | No action. Connection may not have been assigned a device. |
| Pattern evaluation failure | Infrastructure | Pattern state unchanged | NONE | N/A | LOG_PATTERN_EVALUATION_FAILED | Ops alert. Re-evaluate on next state change. |
| Ordering gate violation (INV-ACO-12) | Domain | State unchanged | NONE | 422 | LOG_ORDERING_GATE_VIOLATION | Device cannot enter CUSTODIED without valid ordering record. |

---

## §9 — Persistence Model

### 9.1 — State Store (mutable — owned by this service)

**device_custody table:** See §3.3 for full schema.

**device_orders table:** See §3.3 for full schema.

**custody_patterns table:** See §3.3 for full schema.

**carry_fee_accruals table (append-only):** See §3.3 for full schema.

**csp_exit_tracking table:** See §3.3 for full schema.

**Row-level audit trigger:** Yes for device_custody and device_orders (state machine root entities). No for carry_fee_accruals (append-only). No for custody_patterns (audit via CUSTODY_PATTERN_UPDATED events). No for csp_exit_tracking (audit via EXIT_INITIATED/EXIT_COMPLETED event consumption log).

**device_custody_audit_log table:**

| Field name | Type | Description |
|---|---|---|
| audit_id | UUID | Primary key |
| netbox_id | UUID | Device identifier |
| operation | Enum (INSERT/UPDATE) | DML operation |
| old_state | JSON | Pre-change row snapshot |
| new_state | JSON | Post-change row snapshot |
| changed_at | Timestamp | Audit timestamp |
| changed_by | String | Actor from MDC |

**device_orders_audit_log table:**

| Field name | Type | Description |
|---|---|---|
| audit_id | UUID | Primary key |
| request_id | UUID | Order identifier |
| operation | Enum (INSERT/UPDATE) | DML operation |
| old_state | JSON | Pre-change row snapshot |
| new_state | JSON | Post-change row snapshot |
| changed_at | Timestamp | Audit timestamp |
| changed_by | String | Actor from MDC |

### 9.2 — Event Publication (Spring Modulith managed)

| Table | Purpose | Managed by |
|---|---|---|
| `event_publication` | Active outbox. Rows INSERT on publishEvent(), marked complete after HttpRoutingPublisher dispatch. Incomplete rows retried on restart. | Spring Modulith — auto-created |
| `event_publication_archive` | Completed events preserved for Fivetran CDC sync to Snowflake. Purged after configurable retention (default 7 days) once Snowflake sync confirmed. | Spring Modulith + scheduled cleanup job |

**Event payload envelope — all domain events carry these six fields (enforced by DomainEvent interface):**

| Field | Type | Required | Description |
|---|---|---|---|
| eventId | String (UUID) | Yes | Unique event identifier. Idempotency anchor. |
| aggregateType | String | Yes | Domain aggregate category ("DeviceCustody", "DeviceOrder", "CspCustody"). |
| actor | String | Yes | Who/what triggered this change. Propagation rule: if caused by inbound event with non-null causationId, propagate actor from causation event. If self-initiated (scheduler), set to "scheduler". |
| correlationId | String | Yes | Micrometer traceId — propagated via MDC. |
| causationId | String | No | eventId of inbound event that caused this. Null for root events. |
| occurredAt | Instant | Yes | Publication timestamp. |

### 9.3 — Idempotency Store

`processed_events` table — see §7. Created via Flyway migration.

### 9.4 — Flyway Migration Sequence

| Migration | Purpose | SQL file name |
|---|---|---|
| V1 | Audit trigger function (shared) | V1__create_audit_function.sql |
| V2 | Domain tables: device_custody, device_orders, custody_patterns, carry_fee_accruals (4 original domain tables) | V2__create_domain_tables.sql |
| V3 | Audit tables: device_custody_audit_log, device_orders_audit_log + audit triggers on device_custody and device_orders | V3__create_audit_tables.sql |
| V4 | processed_events table + indexes | V4__create_processed_events.sql |
| V5 | Indexes: device_custody(csp_id), device_custody(current_state), device_custody(current_connection_id), device_orders(csp_id, current_state), carry_fee_accruals(csp_id, cycle_start), custody_patterns(csp_id) | V5__create_indexes.sql |
| V6 | Enum types: custody_state, ordering_state, condition_classification, rejection_reason, pattern_state | V6__create_enum_types.sql |
| V7 | CSP exit tracking table | V7__create_csp_exit_tracking.sql |

**Modulith-managed tables (no Flyway — auto-created by Spring Modulith):**
- `event_publication`
- `event_publication_archive`

---

## §10 — Recovery Behavior

### 10.1 — Automatic Recovery (No Human Intervention)

| Scenario | What happens | Agent action required |
|---|---|---|
| Outbound dispatch fails (downstream unreachable) | Spring Modulith marks event_publication row incomplete. On restart, Modulith re-triggers HttpRoutingPublisher for incomplete rows. | **None.** `spring.modulith.events.republish-outstanding-events-on-restart: true`. |
| Service crashes mid-transaction | PostgreSQL rolls back. State write and event_publication row undone atomically. No orphaned events. | **None.** |
| Service restarts with pending dispatches | Modulith scans event_publication on startup for incomplete rows and retries. | **None.** |
| Duplicate HTTP dispatch (Modulith retry from upstream) | processed_events idempotency check prevents duplicate state write. Returns 200. | **§7 idempotency implementation required.** |

### 10.2 — State Reconstruction (Ops Runbook — Not Automated Code)

| Scenario | Recovery path |
|---|---|
| State store corruption or data loss | **Primary:** PostgreSQL PITR — restore RDS to point-in-time before corruption. |
| Beyond PITR window | **Secondary:** Re-dispatch events from Snowflake. All events ACS received exist in Snowflake. Ops script re-dispatches as HTTP calls. |

### 10.3 — Partition Key

| Field | Value |
|---|---|
| Partition key (custody events) | netbox_id — device whose state must not have concurrent conflicting writes |
| Partition key (ordering events) | csp_id — ordering records partitioned by CSP |
| Partition key (aggregate events) | csp_id — carry-fee and pattern events partitioned by CSP |
| Ordering key within partition | occurredAt — events ordered by publication timestamp in Snowflake |

---

## §11 — Conformance Test Specification

### 11.1 — State machine tests

**Ordering state machine:**

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-OT1 | CSP submits device order | POST /custody/orders with valid cspId, quantity | Order created in REQUESTED. DEVICE_ORDER_REQUESTED emitted. 202 returned. | INV-ACO-13 |
| T-OT2 | Cap check passes -> APPROVED | Cap check returns current + requested <= P46 | Order transitions to APPROVED. DEVICE_ORDER_APPROVED emitted. | INV-ACO-14 |
| T-OT3 | Cap check fails -> REJECTED | Cap check returns current + requested > P46 | Order transitions to REJECTED. DEVICE_ORDER_REJECTED (CAP_EXCEEDED) emitted. | INV-ACO-14 |
| T-OT4 | Ops dispatches -> DISPATCHED | POST /custody/orders/{id}/dispatch with dispatchRef | Order transitions to DISPATCHED. DEVICE_ORDER_DISPATCHED emitted. | — |
| T-OT5 | CSP confirms receipt -> CUSTODIED | POST /custody/orders/{id}/receipt with netboxIds | Order complete. device_custody records created in CUSTODIED. CUSTODY_STATE_CHANGED emitted per device. | INV-ACO-12 |
| T-OT6 | Dispatch timeout -> REJECTED | Timer fires after P113 without receipt | Order transitions to REJECTED. DEVICE_ORDER_TIMEOUT emitted. | — |
| T-OT7 | Duplicate order for same CSP | POST /custody/orders while active order exists | 409 returned. DEVICE_ORDER_REJECTED (DUPLICATE_REQUEST) emitted. | INV-ACO-13 |
| T-OT8 | Order on REJECTED record | POST dispatch on REJECTED order | 422 returned. LOG_GUARD_VIOLATION. | INV-ACO-02 |

**Custody lifecycle state machine:**

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-CT1 | CUSTODIED -> DEPLOYED on install | POST /custody/devices/{id}/install | State = DEPLOYED. Idle counter reset. CUSTODY_STATE_CHANGED emitted. | INV-ACO-05a |
| T-CT2 | CUSTODIED -> RETRIEVAL_PENDING | POST /custody/devices/{id}/initiate-retrieval | State = RETRIEVAL_PENDING. Idle paused. CUSTODY_STATE_CHANGED emitted. | INV-ACO-05 |
| T-CT3 | CUSTODIED -> LOST on loss declaration | POST /custody/devices/{id}/declare-loss | State = LOST. CUSTODY_STATE_CHANGED emitted. | — |
| T-CT4 | DEPLOYED -> IDLE on deactivation | CL_DEACTIVATION_INITIATED received | State = IDLE. Idle counter starts. CUSTODY_STATE_CHANGED emitted. | INV-ACO-05 |
| T-CT5 | DEPLOYED -> RETRIEVAL_PENDING on exit | EXIT_INITIATED received | State = RETRIEVAL_PENDING. CUSTODY_STATE_CHANGED emitted. | — |
| T-CT6 | IDLE -> DEPLOYED on redeployment | POST /custody/devices/{id}/redeploy | State = DEPLOYED. Idle counter reset to 0. CUSTODY_STATE_CHANGED emitted. | INV-ACO-05a |
| T-CT7 | IDLE -> RETRIEVAL_PENDING | POST /custody/devices/{id}/initiate-retrieval | State = RETRIEVAL_PENDING. CUSTODY_STATE_CHANGED emitted. | — |
| T-CT8 | IDLE -> LOST on loss declaration | POST /custody/devices/{id}/declare-loss | State = LOST. CUSTODY_STATE_CHANGED emitted. | — |
| T-CT9 | RETRIEVAL_PENDING -> RETURNED on handover | POST /custody/devices/{id}/handover | State = RETURNED. CUSTODY_STATE_CHANGED emitted. | — |
| T-CT10 | RETRIEVAL_PENDING -> LOST on P20 timeout | Timer fires after P20 days | State = LOST. CUSTODY_STATE_CHANGED emitted. | INV-ACO-08 |
| T-CT11 | RETRIEVAL_PENDING -> DAMAGED on classification | POST /custody/devices/{id}/classify with DAMAGED | State = DAMAGED. CUSTODY_CONDITION_CLASSIFIED + CUSTODY_STATE_CHANGED emitted. | INV-ACO-07 |
| T-CT12 | RETRIEVAL_PENDING -> WRITTEN_OFF on P159 | Timer fires after P159 days | State = WRITTEN_OFF. DEVICE_WRITE_OFF_TRIGGERED, DEVICE_WRITE_OFF_CONFIRMED, CUSTODY_STATE_CHANGED emitted. | INV-ACO-16 |
| T-CT13 | LOST -> WRITTEN_OFF (non-automatic) | Write-off confirmation for lost device | State = WRITTEN_OFF. Same events as T-CT12. | — |
| T-CT14 | REASSIGNED -> CUSTODIED | Allocation decision triggers reassignment | State = CUSTODIED under new csp_id. Idle counter reset. | INV-ACO-05a |
| T-CT15 | Terminal state rejected | Any command on RETURNED/DAMAGED/LOST/WRITTEN_OFF device | 422 returned. State unchanged. LOG_TERMINAL_STATE_VIOLATION. | INV-ACO-02 |
| T-CT16 | EXIT_INITIATED mass retrieval | EXIT_INITIATED for CSP with 3 devices in CUSTODIED/DEPLOYED/IDLE | All 3 transition to RETRIEVAL_PENDING. 3 CUSTODY_STATE_CHANGED events. | — |

**Precedence tests:**

| # | Test description | Input | Expected result |
|---|---|---|---|
| T-P1 | Write-off timer and retrieval timeout race | P159 and P20 fire simultaneously for same device | Write-off takes precedence (higher priority). Device -> WRITTEN_OFF. |
| T-P2 | Loss declaration and retrieval timeout race | CSP declares loss while P20 timer fires | First to commit wins. Second returns 200 (idempotent). |
| T-P3 | Exit-initiated during ongoing deactivation | CL_DEACTIVATION_INITIATED and EXIT_INITIATED arrive close together for same device | Device reaches RETRIEVAL_PENDING via whichever processes first. Second is no-op. |

### 11.2 — Event emission tests

| # | Test description | Input | Expected result | Rule tested |
|---|---|---|---|---|
| E-01 | Duplicate inbound event — same eventId sent twice | POST to any endpoint with same event payload twice | Second call: 200 returned, no state change, no event published, LOG_DUPLICATE_EVENT_DISCARDED. | §7 idempotency |
| E-02 | Published event payload matches ESR schema | Trigger any state transition | Event payload in event_publication contains exactly the fields in §4. No extra fields. No missing required. | §4 emission rules |
| E-03 | publishEvent() inside @Transactional — atomic | Trigger a state transition | event_publication row and state row committed in same transaction. | §4 emit timing |
| E-04 | Write-off emits 3 events atomically | CT12 triggered | DEVICE_WRITE_OFF_TRIGGERED, DEVICE_WRITE_OFF_CONFIRMED, CUSTODY_STATE_CHANGED all in same transaction. | §4 write-off chain |
| E-05 | Carry-fee cap enforcement in accrual | Device with accrued_carry_fee_units = P160 | No additional units accrued. LOG_CARRY_FEE_CAPPED. | INV-ACO-15 |
| E-06 | CUSTODY_CONFIRMED only when ALL devices terminal | CSP with 3 devices: 2 terminal, 1 IDLE | CUSTODY_CONFIRMED NOT emitted. LOG_PARTIAL_CUSTODY_NOT_CONFIRMED. | INV-ACO-11 |

### 11.3 — Idempotency test

| Field | Value |
|---|---|
| Test | Re-dispatch the same inbound event twice to each endpoint in §5 |
| Assertion | Second dispatch: HTTP 200 returned. State unchanged. No additional event published. LOG_DUPLICATE_EVENT_DISCARDED. |
| Why | Spring Modulith retries dispatches automatically on restart. Every endpoint will receive duplicates in production. |

### 11.4 — Boundary violation tests

| # | Test description | Expected result | Prohibition tested (§2) |
|---|---|---|---|
| B-01 | Direct JDBC to another service's database | Fails — RDS security groups block | §2 — no cross-DB access |
| B-02 | Direct RestClient bypassing HttpRoutingPublisher | ServiceAuthorizationFilter returns 403 | §2 — no direct HTTP bypassing registry |
| B-03 | Publish event not owned by ACS per ESR | EventAuthority guard rejects + LOG_EVENT_AUTHORITY_VIOLATION | §2 — event authority |
| B-04 | publishEvent() outside @Transactional | Spring Modulith throws ApplicationEventPublicationException | §2 — transactional publication only |
| B-05 | Emit carry fee in currency (not units) | Code review: no currency types in event payloads | §2 — INV-ACO-03 |
| B-06 | Apply governance consequence | Code review: no posture/routing mutation methods | §2 — INV-ACO-04 |

### 11.5 — Schema invention tests

| # | Test description | Expected result |
|---|---|---|
| S-01 | State store fields match §9.1 exactly | Schema diff = zero unlisted fields |
| S-02 | Service publishes only events listed in §4 | Event registry diff = zero unlisted events |
| S-03 | Service exposes only endpoints in §5 and §6 | API surface diff = zero unlisted endpoints |
| S-04 | State machine contains only states in §3.1 | State enum diff = zero unlisted states |
| S-05 | Service handles only inbound events in §5 and §2C | Handler mapping diff = zero unlisted handlers |
| S-06 | Dependencies match §2B exactly | Dependency diff = zero unlisted dependencies |
| S-07 | Event authority: every CANONICAL event emitted by ACS matches ESR emitter | Emitter match = 100%. Zero authority violations. |
| S-08 | Replay safety: SIDE-EFFECT-SENSITIVE events (DEVICE_WRITE_OFF_CONFIRMED) have idempotency guards on external call paths | Classification coverage = 100%. |
| S-09 | CUSTODY_STATE_CHANGED (CANONICAL FACT) routed to PS (required) via HttpRoutingPublisher dispatch configuration | Routing target verified: PS receives CUSTODY_STATE_CHANGED. |
| S-10 | Service reads only SPR parameters in §3.4 | Config access diff = zero unlisted parameters. |
| S-11 | Routing registry parity: every emitted CANONICAL event has routing entry. Targets match Scaffold S09 for all required consumers. Any ESR-vs-Scaffold mismatch annotated in §4. | Routing parity = 100%. |

### 11.6 — Authorization tests

| # | Test description | Expected result |
|---|---|---|
| A-01 | Inbound HTTP from unauthorized service | ServiceAuthorizationFilter returns 403. LOG_UNAUTHORIZED_INBOUND. |
| A-02 | Inbound HTTP with missing X-Source-Service header | ServiceAuthorizationFilter returns 403. |
| A-03 | Inbound HTTP from authorized service for correct endpoint | ServiceAuthorizationFilter passes. Handler executes. |
| A-04 | Authorized service sends unmapped event type | ServiceAuthorizationFilter passes, but handler returns 404. LOG_UNLISTED_EVENT_RECEIVED. |

### 11.7 — Cross-Service Chain Integration Tests

| Chain # | Chain Name | Test Cases | This Service's Role |
|---|---|---|---|
| Chain 2 | CSP Exit Lifecycle | 2.1-2.3 | Consumes EXIT_INITIATED (mass retrieval), EXIT_STAGE_CHANGED (S5 tracking), EXIT_COMPLETED (archive). Emits CUSTODY_CONFIRMED (custody gate), DEVICE_WRITE_OFF_CONFIRMED (write-off path). |
| Chain 9 | Asset Custody Lifecycle | 9.1-9.2 | Primary service. Ordering flow (REQUESTED->APPROVED->DISPATCHED->CUSTODIED). Custody lifecycle (CUSTODIED->DEPLOYED->IDLE->RETRIEVAL_PENDING->terminal). Carry-fee accrual cycle. |
| Chain 3 | Connection Lifecycle + Downstream | 3.1-3.3 | Consumes CL_DEACTIVATION_INITIATED (device -> IDLE). Emits CUSTODY_CARRY_FEE_ACCRUED (carry-fee input to CS). |

**Reference document:** Chain Integration Test Spec v2.0 (Comprehensive)

### 11.8 — Adversarial Scenario Tests

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|---|---|---|---|
| ADV-ACS-01 | CUSTODY_CONFIRMED emitted but CLS is in ACTIVE state (not PENDING_DEACTIVATION) — premature custody confirmation | custody_confirmation_check timer fires and scans CSPs. Guard INV-ACO-11 requires ALL devices for csp_id to be in terminal state (RETURNED, DAMAGED, LOST, or WRITTEN_OFF). Additionally, the timer guard requires EXIT_INITIATED to have been received for this CSP (exit in progress). If CLS is ACTIVE, no EXIT_INITIATED has been consumed, so no exit is in progress. Timer guard fails: custody_confirmation_check skips this CSP. CUSTODY_CONFIRMED is NOT emitted. Logs LOG_PARTIAL_CUSTODY_NOT_CONFIRMED (exit gate not satisfied). Even if all devices happened to be in terminal states, the exit-in-progress precondition prevents premature emission. | INV-ACO-11 (custody confirmation fires only when ALL devices in terminal state — but also requires exit context), INV-ACO-02 (transitions irreversible, forward-only — CUSTODY_CONFIRMED is a terminal emission that cannot be retracted once sent) | 1. Create CSP-X with 2 devices both in RETURNED state but NO EXIT_INITIATED received. 2. Trigger custody_confirmation_check timer. 3. Verify CUSTODY_CONFIRMED NOT emitted. 4. Verify LOG_PARTIAL_CUSTODY_NOT_CONFIRMED logged (exit gate). 5. Send EXIT_INITIATED for CSP-X. 6. Trigger custody_confirmation_check timer again. 7. Verify CUSTODY_CONFIRMED now emitted (all devices terminal + exit in progress). 8. Verify XS receives CUSTODY_CONFIRMED and marks custody_resolved = true. |
| ADV-ACS-02 | Two DEVICE_ORDER_REQUESTED arrive for same CSP within milliseconds — duplicate order race | First request acquires row-level lock on csp_id in device_orders table. INV-ACO-13 guard fires: queries for active ordering records (state in REQUESTED/APPROVED/DISPATCHED) for this csp_id. Finds none. Creates ordering record in REQUESTED state. Emits DEVICE_ORDER_REQUESTED. Releases lock. Second request acquires lock. INV-ACO-13 guard fires again: now finds one active record in REQUESTED state. Guard rejects: returns 409 + LOG_DUPLICATE_ORDER_REJECTED. Emits DEVICE_ORDER_REJECTED with rejection_reason = DUPLICATE_REQUEST. No second ordering record created. | INV-ACO-13 (at most one active ordering record per csp_id at any time — serialized check under row lock), INV-ACO-12 (no device may enter CUSTODIED without passing through REQUESTED->APPROVED->DISPATCHED — ordering gate integrity preserved) | 1. Create CSP-Y with no active ordering records. 2. Send two DEVICE_ORDER_REQUESTED for CSP-Y concurrently (parallel HTTP calls). 3. Verify exactly one ordering record created in REQUESTED state. 4. Verify exactly one DEVICE_ORDER_REQUESTED emitted. 5. Verify second request returns 409. 6. Verify DEVICE_ORDER_REJECTED emitted with rejection_reason = DUPLICATE_REQUEST. 7. Verify LOG_DUPLICATE_ORDER_REJECTED logged with second request's correlation_id. 8. Verify device_orders table has exactly one active record for CSP-Y. |
| ADV-ACS-03 | EXIT_INITIATED arrives while device is in RETRIEVAL_PENDING — exit during active retrieval | EXIT_INITIATED handler processes mass retrieval for all devices of this CSP. Handler iterates all devices: for devices in CUSTODIED, DEPLOYED, or IDLE states, transitions them to RETRIEVAL_PENDING and emits CUSTODY_STATE_CHANGED. For the device already in RETRIEVAL_PENDING, the transition is a no-op — device is already in the correct retrieval state. No duplicate transition. No state regression. INV-ACO-02 forward-only guard validates: RETRIEVAL_PENDING -> RETRIEVAL_PENDING is not a valid transition (same state), so handler skips this device. Existing retrieval timers (P20, P159) continue running from original RETRIEVAL_PENDING entry — timers are NOT reset by EXIT_INITIATED. | INV-ACO-02 (transitions irreversible, forward-only — RETRIEVAL_PENDING -> RETRIEVAL_PENDING is not a legal transition, device is skipped), INV-ACO-08 (RETRIEVAL_PENDING -> LOST only after P20 days — timer continues from original entry, not reset by exit signal) | 1. Create CSP-Z with 3 devices: Device-A in DEPLOYED, Device-B in RETRIEVAL_PENDING (since 5 days ago), Device-C in IDLE. 2. Send EXIT_INITIATED for CSP-Z. 3. Verify Device-A transitions DEPLOYED -> RETRIEVAL_PENDING. CUSTODY_STATE_CHANGED emitted. 4. Verify Device-B remains RETRIEVAL_PENDING. No CUSTODY_STATE_CHANGED emitted for Device-B. No duplicate transition. 5. Verify Device-C transitions IDLE -> RETRIEVAL_PENDING. CUSTODY_STATE_CHANGED emitted. 6. Verify Device-B's retrieval timer still counts from original entry (5 days ago), not reset. 7. Verify P20 timer for Device-B fires at original P20 deadline (not P20 + 5 days from now). 8. Verify total CUSTODY_STATE_CHANGED events emitted = 2 (not 3). |

### 11.8b — Cross-Verifier Adversarial Scenarios

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|---|---|---|---|
| XV-ACS-01 | DEVICE_ORDER_DISPATCHED arrives but the original DEVICE_ORDER_APPROVED was never received — out-of-order ordering lifecycle. | Ops sends DISPATCH_CONFIRMATION (POST /custody/orders/{requestId}/dispatch) for a request_id whose ordering record is still in REQUESTED state (APPROVED was lost, delayed, or never emitted). The DISPATCH_CONFIRMATION handler attempts transition OT4: APPROVED -> DISPATCHED. The guard checks `current_state = APPROVED` for this request_id. State is REQUESTED, not APPROVED — guard fails. No transition occurs. Device is never dispatched. Ordering record remains in REQUESTED state, where it will eventually be cleaned up by dispatch_confirmation_timeout_check (P113) if the request_id was never approved, or by a retry of the approval flow. Meanwhile, no CUSTODIED record is created for a device that was never approved, preventing phantom custody. | **INV-ACO-12 (Ordering Gate):** No device may enter CUSTODIED without passing through REQUESTED -> APPROVED -> DISPATCHED. The ordering state machine enforces sequential progression. **INV-ACO-02 (Forward-Only Transitions):** `guardForwardOnlyTransition()` validates that OT4 requires `from = APPROVED`. REQUESTED -> DISPATCHED is not a legal transition per §3.2. **§8 Failure Handling:** Guard failure returns 422 + LOG_GUARD_VIOLATION. | (1) Create ordering record for CSP-A in REQUESTED state. (2) Skip OT2 (approval) — do NOT send approval. (3) Send DISPATCH_CONFIRMATION for request_id. (4) Assert response = 422 + LOG_GUARD_VIOLATION. (5) Assert ordering record remains in REQUESTED state. (6) Assert no device_custody record created for this request. (7) Assert no CUSTODY_STATE_CHANGED emitted. (8) Assert no DEVICE_ORDER_DISPATCHED emitted. (9) Subsequently process OT2 (approval) then OT4 (dispatch) in correct order — assert both succeed. |
| XV-ACS-02 | CL_DEACTIVATION_INITIATED arrives for a connection whose device is already WRITTEN_OFF — deactivation after write-off. | CLS emits CL_DEACTIVATION_INITIATED with a connection_id that was previously served by a NetBox now in WRITTEN_OFF terminal state. This can happen if the CLS deactivation pipeline is delayed relative to the ACS write-off timer (P159). The handler looks up device_custody by current_connection_id. Two outcomes: (a) current_connection_id was cleared when device left DEPLOYED state (CT4, CT5, or CT12), so lookup returns no device — handler returns 200 (no device linked). (b) If lookup somehow matches, guard checks device state = DEPLOYED per CT4. WRITTEN_OFF is terminal, not DEPLOYED — guard rejects. No state transition. No CUSTODY_STATE_CHANGED emitted. The written-off device remains in terminal state, and its carry fee remains stopped. | **INV-ACO-02 (Forward-Only Transitions):** WRITTEN_OFF is a terminal state. No transition out of WRITTEN_OFF is defined in §3.2. `guardForwardOnlyTransition()` rejects any mutation attempt on terminal-state devices. **§5 CL_DEACTIVATION_INITIATED Guard Failure:** "If device not in DEPLOYED: return 200 (idempotent). LOG_UNEXPECTED_STATE_EVENT." Graceful handling, no crash. **§3.3 Schema:** current_connection_id is cleared on exit from DEPLOYED, so lookup by connection_id would typically find no device at all. | (1) Create device in DEPLOYED state serving connection-X. (2) Advance device through RETRIEVAL_PENDING -> WRITTEN_OFF via P159 timer (bypassing the normal deactivation path). (3) Assert device in WRITTEN_OFF, current_connection_id = null. (4) Send CL_DEACTIVATION_INITIATED with connection_id = connection-X. (5) Assert response = 200 (no device found by connection_id, or unexpected state). (6) Assert device remains WRITTEN_OFF. (7) Assert no CUSTODY_STATE_CHANGED emitted. (8) Assert carry_fee_capped and accrued_carry_fee_units unchanged. |
| XV-ACS-03 | Carry fee accrual timer fires for a device that was RETURNED 1ms earlier — race between return and accrual. | The carry_fee_accrual_cycle timer (twice-weekly) scans all devices in CUSTODIED or IDLE state exceeding P19 threshold. Device-Q is in IDLE with idle_days > P19. At T=0ms, HANDOVER_CONFIRMATION arrives for Device-Q, transitioning it from RETRIEVAL_PENDING to RETURNED (CT9) — but Device-Q was in IDLE when the accrual scan began. If the scan reads Device-Q's state as IDLE before CT9 commits, it includes Device-Q in the accrual batch. After CT9 commits (T=1ms), Device-Q is RETURNED (terminal). The accrual cycle would emit CUSTODY_CARRY_FEE_ACCRUED including units for a device that is now RETURNED. | **INV-ACO-05 (Idle Counter Integrity):** `guardIdleCounterIntegrity()` freezes idle counter in RETRIEVAL_PENDING and terminal states. Device-Q transitioned from IDLE -> RETRIEVAL_PENDING (CT7) before RETURNED, so its idle counter was already frozen at RETRIEVAL_PENDING entry. **INV-ACO-09 (Accrual Completeness):** The accrual cycle scans devices in CUSTODIED or IDLE exceeding P19. Device-Q in RETRIEVAL_PENDING or RETURNED would NOT be selected by the scan query (`WHERE current_state IN ('CUSTODIED', 'IDLE') AND idle_days >= P19`). **@Transactional isolation:** The accrual cycle runs within a transaction. If CT9 commits first, the scan sees RETURNED. If the scan snapshot was taken before CT9, Device-Q would be in RETRIEVAL_PENDING (not IDLE) — still excluded from the accrual scan. The race window is between IDLE -> RETRIEVAL_PENDING (CT7), not between IDLE -> RETURNED directly. | (1) Create Device-Q in IDLE state with idle_days = P19 + 5. (2) Transition Device-Q to RETRIEVAL_PENDING (CT7). (3) Start carry_fee_accrual_cycle timer. (4) Concurrently send HANDOVER_CONFIRMATION for Device-Q (CT9: RETRIEVAL_PENDING -> RETURNED). (5) Assert carry_fee_accrual_cycle does NOT include Device-Q in accrual (state = RETRIEVAL_PENDING or RETURNED, not in CUSTODIED/IDLE scan). (6) Assert CUSTODY_CARRY_FEE_ACCRUED payload does not reference Device-Q. (7) Assert Device-Q's accrued_carry_fee_units is frozen at value from last valid accrual cycle. (8) Assert no idle_days increment after RETRIEVAL_PENDING entry. |

### 11.9 — Pre-Code Translation Validation Checklist

> **PURPOSE:** Before any code generation agent begins implementation from this spec, every item below must pass. Failure on any item means the spec has a translation gap that will propagate into code.

- [ ] **State machine fidelity:** Every transition row in §3.2 (ordering OT1-OT6 and custody CT1-CT16) maps 1:1 to an Asset Custody OS v1.5 §4.3/§4.4 rule. No transitions added. No transitions omitted. OS Reference column populated for every row.
- [ ] **Parameter fidelity:** Every parameter in §3.4 traces to a SPR-registered P-number. OS Parameter Traceability table complete. No unregistered parameters used in guard conditions or timer logic.
- [ ] **Event contract fidelity:** Every emitted event in §4 has Event class, Classification, Replay safety, and Routing targets populated. Every payload field matches ESR v2.19 contract exactly. PENDING ESR AMENDMENT annotations present where spec extends beyond current ESR.
- [ ] **Input surface fidelity:** Every consumed event in §5 has State derivation and Semantic validation populated. Every consumed event traces to Asset Custody OS v1.5 §7.1 Reads-From or has a PENDING OS AMENDMENT annotation explaining the gap.
- [ ] **Routing parity:** §4.0 Emitted Event Parity Table is populated. Build Spec Consumers match Scaffold S09 for all required consumers. ESR-vs-Scaffold mismatches are annotated with ROUTING GAP.
- [ ] **Event authority:** Every emitted event is ACS-owned per ESR v2.19 Event Authority Registry. No events emitted that are owned by another service. ASSET_LIABILITY_SETTLED confirmed as PS-owned and NOT emitted by ACS.
- [ ] **PENDING AMENDMENT enforcement:** No section marked PENDING AMENDMENT has been implemented. All flagged sections produce a build-stop, not a stub.
- [ ] **Determinism:** No threshold comparison, timer logic, or state transition depends on runtime values not explicitly bound in §3.4. No time-dependent logic without Clock injection.

---

## §12 — Open Issues

| Issue ID | Section | Description | Blocking? | Temporary assumption | Resolution |
|---|---|---|---|---|---|
| OI-ACS-01 | §3.4 | P19, P20, P21, P22, P113 default values are Symbolic in SPR. Placeholder safe values needed before production. | No (non-blocking for build) | Use most permissive safe values: P19 = 15 days, P20 = 90 days, P21 = 5 failures, P22 = 90 days, P113 = 72 hours. Service logs WARN at startup. | OPEN — Satyam to provide calibrated defaults. |
| OI-ACS-02 | §2B | ~~HTTP GET endpoint for capacity cap check not documented.~~ | ~~Yes~~ No | N/A | **RESOLVED** — GET /capacity/{zoneId}/csp/{cspId}/device-cap formally documented in CCS Build Spec §6 and Scaffold S12 Query Endpoints. Returns { cap, current, available, zoneClassification }. |
| OI-ACS-03 | §4 | ESR v2.19 CUSTODY_STATE_CHANGED uses "ASSIGNED" in state enum. OS v1.5 uses "CUSTODIED." ESR was authored against v1.3. Need ESR amendment to reconcile. | No (non-blocking) | Use CUSTODIED internally, emit per ESR enum in event payload. Document mapping. | OPEN — ESR v2.9 to reconcile. |
| OI-ACS-04 | §5 | OS doc §7.1 lists "Allocation OS (future) — Reassignment decision" as a reads-from. No consumed event for this exists in Scaffold or Routing Registry. REASSIGNED state (CT14) trigger mechanism undefined. | No (non-blocking for v1) | REASSIGNED transition deferred to future version. CT14 exists in spec for completeness but no inbound trigger is wired. | OPEN — Allocation OS spec will define. |

**Section status:**
- [x] All blocking issues resolved (OI-ACS-02 RESOLVED)
- [ ] All temporary assumptions approved by Satyam
- [ ] Section marked CLEAR — approved for build

---

## §13 — Version History

| Version | Date | Changes |
|---|---|---|
| v1.0 | March 2026 | Initial draft. Full ACS build spec covering: ordering state machine (4 states, 6 transitions), custody lifecycle state machine (9 states, 16 transitions), 13 emitted events (all CANONICAL), 4 consumed events, 10 external commands, 7 owned parameters + 1 external read (P46), 5 timers, 4 domain tables, 17 invariants. Based on Asset Custody OS v1.5 (LOCKED), ESR v2.19, SPR v1.17, Scaffold v2.9, Routing Registry v1.10. |
| v1.0.1 | March 22, 2026 | Mechanical fixes: (1) CUSTODY_STATE_CHANGED reclassified from INTERNAL to CANONICAL (FACT) per ESR v2.19 — PS added as required consumer, routing prohibition removed. (2) Partition key `csp_id` added to all 5 DEVICE_ORDER_* event definitions. |
| v1.1.2 | March 23, 2026 | 5 hardening patches. (HARDEN-01) INV-ACO-11a added — guardExitContext() requires EXIT_INITIATED received before CUSTODY_CONFIRMED emission. (HARDEN-02) INV-ACO-18 added — guardTerminalImmutability() defense-in-depth rejects any state mutation on devices in terminal states. (HARDEN-03) REASSIGNED state annotated as v1-DISABLED with OI-ACS-04 cross-ref — no inbound event wired. (HARDEN-04) Aggregation model annotation added to CUSTODY_CARRY_FEE_ACCRUED — per-device computation, CSP-level aggregation, drillDownRef for breakdown. (HARDEN-05) Timer state evaluation rule added to §2C — PostgreSQL READ COMMITTED isolation prevents double-processing on concurrent state changes. |
| v1.1.1 | March 23, 2026 | 5 hygiene patches. (PATCH-01) Sign-off status updated — OI-ACS-02 resolved, 0 blocking issues, 3 non-blocking remain. (PATCH-02) Bracketed fill marker gate check scoped to narrative sections — intentional checklists in §11.9 and §12 excluded. (PATCH-03) §12 gate check unchecked — temporary assumptions pending Satyam approval (OI-ACS-01, OI-ACS-03, OI-ACS-04). (PATCH-04) FIX-03 cross-document conflict annotation upgraded — marked as temporary assumption pending Satyam architecture resolution. (PATCH-05) §4.0 CUSTODY_CARRY_FEE_ACCRUED ANNOTATED GAP expanded — ESR-to-Scaffold consumer list mismatch classified as upstream doc gap, not build spec error. |
| v1.1.3 | March 23, 2026 | **ACS-RE-01: csp_exit_tracking table.** (1) §3.3: csp_exit_tracking table added (8 fields: csp_id PK, exit_in_progress, exit_complete, exit_initiated_at, exit_completed_at, exit_type, created_at, updated_at). (2) §1 INV-ACO-11a: enforcement updated to reference csp_exit_tracking.exit_in_progress. (3) §5 EXIT_INITIATED: action updated to create/update csp_exit_tracking record. (4) §5 EXIT_COMPLETED: action updated to set csp_exit_tracking.exit_complete = true, exit_completed_at = now. (5) §2C custody_confirmation_check: guard updated to reference csp_exit_tracking.exit_in_progress. (6) §9.1: csp_exit_tracking added to persistence model listing. (7) §9.4: V7__create_csp_exit_tracking.sql added to Flyway sequence. (8) §2B: PostgreSQL dependency updated to include csp_exit_tracking. Domain tables: 4 -> 5. |
| v1.1 | March 23, 2026 | 14-fix audit response (FIX-01 through FIX-14). **GROUP A — Event Authority & Payload:** (FIX-01) ASSET_LIABILITY_SETTLED removed — PS owns it per ESR v2.19 GAP-05. Event count 13->12 across §0/§2/§4/§11.5/§13/sign-off. (FIX-02) satisfiesCustodyGate field added to DEVICE_WRITE_OFF_CONFIRMED payload. (FIX-03) Cross-document conflict annotation added (INV-ACO-03 vs ESR paise). **GROUP B — Routing:** (FIX-04) CUSTODY_CONFIRMED routing CLS->PS+XS per ESR/Scaffold. (FIX-05) CUSTODY_CARRY_FEE_ACCRUED routing adds PS per Scaffold S09. (FIX-06) CUSTODY_CONDITION_CLASSIFIED routing adds PS per ESR. (FIX-07) CUSTODY_PATTERN_UPDATED routing gap annotation (ESR ES vs Scaffold projection). **GROUP C — Structural:** (FIX-08) OS Reference column added to all 22 transition rows. (FIX-09) §11.9 Pre-Code Translation Validation Checklist added. (FIX-10) PENDING AMENDMENT STOP RULE added to §0. OS Parameter Traceability added to §3.4. Event class: FACT added to all 12 §4 events. **GROUP D — Verification:** (FIX-11) §4.0 Emitted Event Parity Table added (12 rows). (FIX-12) ESR parity attestation added to all 12 events. (FIX-13) Serialization rule added to §4 header. (FIX-14) S-11 routing registry parity test added to §11.5. |

---

## Sign-Off

| Role | Name | Date | Status |
|---|---|---|---|
| System Designer (SD1) | Mukul | 2026-03-24 | APPROVED |
| System Designer (cross-review) | Adit — pending | — | Pending |
| Architecture Governor | Satyam — pending | — | Pending |

**Gate conditions — all must be true before sign-off is valid:**
- [ ] §12 is CLEAR — no blocking open issues remain. 0 blocking issues. Temporary assumptions pending Satyam approval (OI-ACS-01 defaults, OI-ACS-03 ESR reconciliation, OI-ACS-04 REASSIGNED trigger).
- [x] No placeholder text remains anywhere in the document
- [x] No bracketed fill markers `[ ]` remain in narrative sections (intentional checklists in §11.9 and §12 section status excluded)
- [x] Every §8 failure row has a structured log code specified
- [x] Every §1 invariant has an enforcement mechanism and violation pattern specified
- [x] Every §4 event has Classification (CANONICAL/INTERNAL) and Replay safety (REPLAY-SAFE/SIDE-EFFECT-SENSITIVE) specified
- [x] Every §5 consumed event has State derivation and Semantic validation specified
- [x] §2C Approved Inputs is complete — no unlisted input types
- [x] §2C Timer Detail is complete for every timer listed
- [x] §3.4 Parameter Bindings lists every SPR parameter this service reads — no unlisted params
- [x] Every §5 endpoint has an authorization check specified
- [x] Every §5 endpoint has an idempotency check specified
- [x] §9.4 Flyway migrations listed with exact file names
- [x] §11.7 Chain test coverage declared
- [x] No Invention Declaration — signed by SD1, OS→Spec trace table complete, all rows TRACED

**Spec status on sign-off:** DRAFT — 0 blocking open issues. 3 non-blocking open issues remain (OI-ACS-01, OI-ACS-03, OI-ACS-04). Pending cross-review.

---

## No Invention Declaration (MANDATORY — Hard Gate)

> I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every state, event, transition, guard, and parameter in this spec has direct authority in Asset Custody Lifecycle OS v1.5 (LOCKED). If any behaviour was unclear in the OS, I have flagged it as an open item — I have not filled the gap with spec-layer invention.

**Signed:** Mukul (SD1) | **Date:** 2026-03-24
**Cross-reviewed:** _______________ (Adit, SD2) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

## OS → Spec Trace Table (MANDATORY — Template v2.5)

> Every state, event, transition, and parameter in this spec traces to Asset Custody Lifecycle OS v1.5 (LOCKED).

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| State: ORDERED | §3.1 (Ordering) | ACS OS v1.5 §4.3 | TRACED |
| State: DISPATCHED | §3.1 (Ordering) | ACS OS v1.5 §4.3 | TRACED |
| State: CUSTODIED | §3.1 (Custody) | ACS OS v1.5 §4.4 | TRACED |
| State: RETURNED | §3.1 (Custody) | ACS OS v1.5 §4.4 | TRACED |
| State: DAMAGED | §3.1 (Custody) | ACS OS v1.5 §4.4 | TRACED |
| State: LOST | §3.1 (Custody) | ACS OS v1.5 §4.4 | TRACED |
| State: WRITTEN_OFF | §3.1 (Custody) | ACS OS v1.5 §4.4 | TRACED |
| Emitted: CUSTODY_STATE_CHANGED | §4 | ACS OS v1.5 §7.2 | TRACED |
| Emitted: CUSTODY_CARRY_FEE_ACCRUED | §4 | ACS OS v1.5 §7.2 | TRACED |
| Emitted: CUSTODY_CONDITION_CLASSIFIED | §4 | ACS OS v1.5 §7.2 | TRACED |
| Emitted: CUSTODY_CONFIRMED | §4 | ACS OS v1.5 §7.2 | TRACED |
| Emitted: CUSTODY_PATTERN_UPDATED | §4 | ACS OS v1.5 §7.2 | TRACED |
| Emitted: DEVICE_ORDER_REQUESTED | §4 | ACS OS v1.5 §7.2 | TRACED |
| Emitted: DEVICE_ORDER_APPROVED | §4 | ACS OS v1.5 §7.2 | TRACED |
| Emitted: DEVICE_ORDER_REJECTED | §4 | ACS OS v1.5 §7.2 | TRACED |
| Emitted: DEVICE_ORDER_DISPATCHED | §4 | ACS OS v1.5 §7.2 | TRACED |
| Emitted: DEVICE_ORDER_TIMEOUT | §4 | ACS OS v1.5 §7.2 | TRACED |
| Emitted: DEVICE_WRITE_OFF_TRIGGERED | §4 | ACS OS v1.5 §7.2 | TRACED |
| Emitted: DEVICE_WRITE_OFF_CONFIRMED | §4 | ACS OS v1.5 §7.2 | TRACED |
| Inbound: CL_DEACTIVATION_INITIATED | §5 | ACS OS v1.5 §7.1 | TRACED |
| Inbound: EXIT_INITIATED | §5 | ACS OS v1.5 §7.1 | TRACED |
| Inbound: EXIT_STAGE_CHANGED | §5 | ACS OS v1.5 §7.1 | TRACED |
| Inbound: EXIT_COMPLETED | §5 | ACS OS v1.5 §7.1 | TRACED |
| Ordering state machine (OT1-OT6: REQUESTED→APPROVED→DISPATCHED→CUSTODIED, REJECTED) | §3.2 | ACS OS v1.5 §4.3 | TRACED |
| Custody state machine (CT1-CT16: 9 states, 16 transitions, forward-only) | §3.2 | ACS OS v1.5 §4.4 | TRACED |
| Terminal state immutability (RETURNED, DAMAGED, LOST, WRITTEN_OFF) | §1 INV-ACO-18 | ACS OS v1.5 §4.4 | TRACED |
| Params: P19 (AC_CUSTODY_IDLE_THRESHOLD) | §3.4 | ACS OS v1.5 §5 | TRACED |
| Params: P20 (AC_CUSTODY_RETRIEVAL_TIMEOUT) | §3.4 | ACS OS v1.5 §5 | TRACED |
| Params: P21 (AC_CUSTODY_PATTERN_FAIL_COUNT) | §3.4 | ACS OS v1.5 §5 | TRACED |
| Params: P22 (AC_CUSTODY_PATTERN_WINDOW_DAYS) | §3.4 | ACS OS v1.5 §5 | TRACED |
| Params: P113 (ACO_DISPATCH_CONFIRMATION_WINDOW) | §3.4 | ACS OS v1.5 §5 | TRACED |
| Params: P159 (ACO_WRITE_OFF_THRESHOLD) | §3.4 | ACS OS v1.5 §5 | TRACED |
| Params: P160 (ACO_CARRY_FEE_CAP) | §3.4 | ACS OS v1.5 §5 | TRACED |
| Params: P161 (ACO_DEVICE_VALUE) | §3.4 | ACS OS v1.5 §5 | TRACED |

---

*Wiom Platform — ACS Build Spec v1.1.3 | Template v2.5 | March 2026 | DRAFT*
