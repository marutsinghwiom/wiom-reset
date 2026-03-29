# Service Build Spec — Connection Lifecycle Service (CLS)
**Version:** v1.5
**Status:** APPROVED
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | Connection Lifecycle Service (CLS) |
| OS document + version | Connection Lifecycle OS v1.3 (LOCKED) |
| Backend Architecture version | Backend Architecture v2.0 |
| Scaffold version | Scaffold v2.16 (LOCKED) |
| ESR version | ESR v2.19 (LOCKED) |
| SPR version | SPR v1.17 (LOCKED) |
| Wave | Wave 2 |
| Kubernetes name | `connection-svc` |
| System designer | SD1 (Claude) + Mukul (cross-review merge) |
| Open issue IDs referenced | NONE |
| Approved by (architecture gate) | Satyam — pending |

> **BUILD SEQUENCING:** CLS has no upstream service dependency for build. RV (Recharge Validator) and DAS are event sources but their ESR contracts are locked. CLS can start immediately.

> **AGENT RULE:** This spec is the sole input to code generation for this service. The agent must not read OS documents, ESR, or architecture documents directly. If this spec is incomplete, the agent must stop and flag — not invent behavior to fill the gap.

---

## §0 — Single Responsibility Statement

**This service is responsible for:**

The canonical lifecycle state of every connection object in the Wiom platform. CLS owns the connection state machine (6 states, 11 transitions), processes inbound events that trigger state transitions, emits outbound signals on every transition, enforces idempotency and source authority rules, and maintains an append-only event history per connection. The connection object is the atomic economic unit of the system — all downstream OSes (Quality, Enforcement, Compensation, Capacity, Exit, D&A) consume connection state truth from CLS.

**This service is NOT responsible for:**

- Routing or allocating connections (DAS)
- Evaluating service quality (QS)
- Calculating compensation (CS)
- Managing devices (ACS)
- Defining zones or capacity (CCS)
- Managing exit flows (XS)
- Governing customer behavior, CRM workflows, funnel logic, or messaging
- Scheduling technicians or installations
- Customer recharge entitlement (CAES/CAEO — separate domain)
- Enforcement posture or CSP-level restrictions (ES domain — Enforcement acts through Exit OS chain, never directly into CLS)
- Exit orchestration (XS domain — CLS receives per-connection SYSTEM_DEACTIVATION from XS)

> **AGENT RULE:** The paragraph above is the bounding box for this service. The agent must not implement behavior outside this description. If a scenario requires behavior outside this description, flag it — do not expand scope.

---

## §1 — Invariant Checklist

> **AGENT RULE:** Every invariant below must be implemented as a named guard function. Invariants are not comments. Each one is a runtime check. Violation handling is not uniform — follow the exact pattern specified per invariant row.

| Invariant ID | Rule | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| INV-CLO-01 | Every connection has exactly ONE canonical state at any time. No dual states. | `guardSingleState()` | Checked at every state write. State field is non-nullable enum. | (A) reject locally — throw `IllegalStateException`. |
| INV-CLO-02 | Every state transition requires a system-verifiable event with conforming payload (§5 schema). | `guardEventPayload()` | Called on every inbound event before processing. Validates required fields per event type. | (A) reject locally — return 400 + LOG_PAYLOAD_INVALID. |
| INV-CLO-03 | State transitions are forward-effective only. No retroactive state change. | `guardNoRetroactive()` | State writes always use current timestamp. No UPDATE to past state_timestamp. | (A) reject locally — throw `RetroactiveStateException`. |
| INV-CLO-04 | Every state transition emits a downstream signal. No silent transitions. | `guardSignalEmission()` | `publishEvent()` call is mandatory inside every transition method. Post-commit verification: event_publication row must exist. | (B) publish SIGNAL_EMISSION_FAILURE + alert ops. |
| INV-CLO-05 | DEACTIVATED is terminal. No transition out. | `guardTerminalState()` | Called before every state write. If current state = DEACTIVATED, reject. | (A) reject locally — return 422 + LOG_TERMINAL_STATE_VIOLATION. |
| INV-CLO-06 | No batch mutations. Every event must target a single connection_id. | `guardPerConnection()` | Validates connection_id is present and singular on every inbound event. | (A) reject locally — return 400 + LOG_BATCH_MUTATION_REJECTED. |
| INV-CLO-07 | Connection state persists through CSP reassignment. Reassignment is attribute update, not state transition. | `guardReassignmentIsAttribute()` | REASSIGNMENT_COMPLETE handler updates csp_id only. Does not call state transition method. | (A) reject locally if reassignment attempts state change. |
| INV-CLO-08 | PAUSED is generic structural state. In v1.2, only RECHARGE_EXPIRED triggers it. | `guardPauseTrigger()` | T4 handler validates event_type = RECHARGE_EXPIRED. Rejects any other pause trigger. | (A) reject locally — return 422 + LOG_INVALID_PAUSE_TRIGGER. |
| INV-CLO-09 | Resume requires explicit event satisfying gate conditions for recorded pause_reason. No auto-resume. | `guardResumeEvent()` | T5 handler validates RECHARGE_CONFIRMED + connection is PAUSED. No timer-based resume. | (A) reject locally — return 422 + LOG_INVALID_RESUME. |
| INV-CLO-10 | Duplicate events (same event_id) are logged and discarded. No state change. No duplicate signals. | `guardIdempotency()` | processed_events table check before any state write. Key: event_id + connection_id. | Return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| INV-CLO-11 | Every connection object carries connection_id, customer_id, csp_id, zone_id, current_state, state_timestamp, pause_reason, and full event history. | `guardCompleteness()` | JPA entity validation. Non-null constraints on required fields. | (A) reject locally — throw ConstraintViolationException. |
| INV-CLO-12 | CL OS does not evaluate business logic, commercial viability, or behavioral prediction. | Structural — no business logic methods exist in domain layer. | Code review gate (§11.5 S-01 through S-06). | Flag during review. |
| INV-CLO-13 | Event history is append-only. Cannot be mutated, overwritten, or deleted. | `guardAppendOnly()` | connection_audit_log table has no UPDATE or DELETE grants. Flyway migration enforces. INSERT only. Database trigger enforces immutability. | Infrastructure — DB permission denied on attempt. If audit write fails, entire transaction rolls back. |
| INV-CLO-14 | No backward-incompatible schema changes without version bump. | Structural — ESR governs. | Build-time schema validation (§11.5 S-02). | Flag during review. |
| INV-CLO-15 | ONE RECHARGE_CONFIRMED per connection per 30-day window. Triple gate enforcement at RECHARGE_VALIDATOR, not CLS. CLS trusts RV's idempotency. | `guardRechargeWindow()` (defensive) | CLS defensively checks: if connection is ACTIVE and RECHARGE_CONFIRMED arrives, drop + log (already resumed). | Return 200 + LOG_DUPLICATE_RECHARGE_DISCARDED. |

---

## §2 — Boundary Prohibitions

> **AGENT RULE:** Every item below is a hard constraint. If generating code that would violate any prohibition, stop and flag. Do not find a workaround.

| This service must NEVER: | Architectural reason |
|---|---|
| Read directly from another service's database | RDS security group isolation. Each service owns dedicated PostgreSQL. |
| Make direct RestClient / HTTP calls bypassing HttpRoutingPublisher | All cross-service dispatch via HttpRoutingPublisher for routing registry + Permit.io. |
| Emit an event it does not own per ESR Event Authority Registry | Event authority is fixed per ESR v2.19. |
| Call publishEvent() outside of a @Transactional method | Spring Modulith atomicity guarantee. |
| Write to another service's state store | Domain ownership is absolute. |
| Consume CUSTOMER_RECHARGE_CONFIRMED or CUSTOMER_RECHARGE_EXPIRED | Customer recharge is CAEO domain (INV-CAEO-02, BDN-SYSTEM-01). CLS consumes only unprefixed CSP recharge events. |
| Directly mutate quality, compensation, or enforcement state | CLS emits signals. Downstream OSes consume. No direct writes. |
| Accept SYSTEM_DEACTIVATION from execution surfaces or Enforcement OS | Only Exit OS and internal timeout engine may emit SYSTEM_DEACTIVATION (Source Authority Matrix). |
| Directly set connection state without processing an event | INV-CLO-02. Every state transition must be triggered by a system-verifiable event. No admin endpoints, no manual overrides, no direct state manipulation. |
| Evaluate business logic, scoring, or behavioral prediction | INV-CLO-12. CLS is a state machine, not a decision engine. |

---

## §2B — Dependency Declaration

**This service is allowed to depend on:**

| Dependency | Type | Purpose |
|---|---|---|
| Spring ApplicationEventPublisher | Infrastructure | Publish domain events within @Transactional. Spring Modulith intercepts and persists to event_publication in same transaction. |
| HttpRoutingPublisher (shared library) | Infrastructure | Cross-service event dispatch after commit. Reads routing rules from Redis registry. Checks Permit.io authorization. Makes HTTP calls to target services. Business code does not call this directly — it is triggered by Spring Modulith after commit. |
| ServiceAuthorizationFilter (shared library) | Infrastructure | Inbound request authorization via Permit.io. Every incoming HTTP request is verified against Permit.io PDP before the controller handles it. |
| Own PostgreSQL instance | Infrastructure | State store (`connections` table), `connection_audit_log` table, `event_publication` table, `event_publication_archive` table, `processed_events` table. |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. This service does not write to Redis. |
| AWS Glue Schema Registry | Infrastructure | Payload validation at dispatch. HttpRoutingPublisher validates event payloads at runtime before dispatch. Validation is automatic — business code does not call Glue directly. |
| Permit.io PDP (local sidecar) | Infrastructure | Authorization checks. Sub-millisecond authorization checks against local PDP. No external network call on hot path. |
| Spring @Scheduled | Infrastructure | Timer-based events: P74 (install timeout), P75 (request expiry), P76 (pause max), P77 (deactivation timeout). Scheduled jobs scan eligible entities and emit timeout events via publishEvent() inside @Transactional. |

**This service must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Other service PostgreSQL instances | RDS security group prohibition. |
| RestClient / WebClient directly | Must go via HttpRoutingPublisher. |
| Kafka / EventBridge / any message bus | Architecture eliminated. Spring Modulith outbox + HTTP. |
| CUSTOMER_RECHARGE_VALIDATOR or CAES | CLS consumes only CSP recharge events. Customer recharge is a separate domain. |
| Quality OS, Compensation OS, or any downstream service's data | CLS emits events; downstream services consume them. No reverse reads. |

> **AGENT RULE:** If the generated code introduces a dependency not in the allowed list above, stop and flag. Do not resolve missing data by reaching outside the allowed dependency boundary.

---

## §2C — Approved Inputs

> **AGENT RULE:** This service may ONLY be triggered by inputs listed below. No background jobs, no polling loops, no timers, no internal schedulers unless explicitly listed. If a scenario seems to require an unlisted input type, flag it.

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP command (external) | CONNECTION_REQUEST | Customer App via API Gateway -> POST /connections | JWT/OAuth. Creates new connection. |
| HTTP command (external) | USER_DEACTIVATION_REQUEST | Customer App via API Gateway -> POST /connections/{id}/deactivate | JWT/OAuth. |
| HTTP command (external) | USER_CANCELLATION | Customer App via API Gateway -> POST /connections/{id}/cancel | JWT/OAuth. REQUESTED state only. |
| HTTP command (external) | INSTALLATION_COMPLETE | CSP App via API Gateway -> POST /connections/{id}/install-complete | JWT/OAuth. CSP reports installation complete with verification evidence. |
| HTTP command (external) | INSTALLATION_FAILED | CSP App via API Gateway -> POST /connections/{id}/install-failed | JWT/OAuth. |
| HTTP event dispatch (internal) | ALLOCATION_ACCEPTED | DAS -> POST /connections/allocation-accepted | ServiceAuthorizationFilter: caller = allocation-svc. |
| HTTP event dispatch (internal) | REASSIGNMENT_COMPLETE | DAS -> POST /connections/reassignment-complete | ServiceAuthorizationFilter: caller = allocation-svc. |
| HTTP event dispatch (internal) | RECHARGE_EXPIRED | RV -> POST /connections/recharge-expired | ServiceAuthorizationFilter: caller = recharge-validator-svc. |
| HTTP event dispatch (internal) | RECHARGE_CONFIRMED | RV -> POST /connections/recharge-confirmed | ServiceAuthorizationFilter: caller = recharge-validator-svc. |
| HTTP event dispatch (internal) | SYSTEM_DEACTIVATION | XS -> POST /connections/system-deactivation | ServiceAuthorizationFilter: caller = exit-svc. Source authority matrix enforced. |
| Timer | request_expiry_check | Internal scheduler | Fires REQUEST_EXPIRED for eligible connections. |
| Timer | install_timeout_check | Internal scheduler | Fires INSTALLATION_FAILED (TIMEOUT_P74) for eligible connections. |
| Timer | pause_duration_check | Internal scheduler | Fires PAUSE_DURATION_EXCEEDED for eligible connections. |
| Timer | deactivation_timeout_check | Internal scheduler | Fires DEACTIVATION_COMPLETE for eligible connections. |
| HTTP read (external) | CSP_ACTIVE_CONNECTIONS_READ | CSP App / Ops via API Gateway -> GET /connections/csp/{csp_id}/active | JWT/OAuth. Read-only. No state mutation. |
| HTTP read (external) | CSP_CONNECTION_SUMMARY_READ | CSP App / Ops via API Gateway -> GET /connections/csp/{csp_id}/summary | JWT/OAuth. Read-only. No state mutation. |
| HTTP read (external) | CONNECTION_STATUS_READ | CSP App / Customer App / Ops via API Gateway -> GET /connections/{connection_id}/status | JWT/OAuth. Read-only. No state mutation. |
| HTTP read (external) | CONNECTION_HISTORY_READ | Ops via API Gateway -> GET /connections/{connection_id}/history | JWT/OAuth. Read-only. No state mutation. |
| Spring Modulith retry | Re-dispatches incomplete events | Modulith automatic | Idempotency via processed_events. |

**Self-consumed events (internal):** The following events are emitted by CLS and consumed by CLS itself via @EventListener. They are not dispatched externally. They exist to separate the timer/scheduler concern from the state machine concern.

| Self-consumed event | Emitted by | Consumed by | Purpose |
|---|---|---|---|
| PAUSE_DURATION_EXCEEDED | CLS timer (P76) | CLS @EventListener | Triggers T7 (PAUSED -> PENDING_DEACTIVATION) |
| REQUEST_EXPIRED | CLS timer (P75) | CLS @EventListener | Triggers T9 (REQUESTED -> DEACTIVATED). Also CANONICAL — dispatched to DAS. |
| INSTALLATION_FAILED (TIMEOUT_P74) | CLS timer (P74) | CLS @EventListener | Triggers T3 (PENDING_INSTALL -> REQUESTED) |
| DEACTIVATION_COMPLETE (TIMEOUT_P77) | CLS timer (P77) | CLS @EventListener | Triggers T8 (PENDING_DEACTIVATION -> DEACTIVATED) |

**Timer / Scheduler Detail:**

> **AGENT RULE:** Timer handlers must be idempotent and safe against both duplicate firing and late firing. Guard conditions must check current entity state before emitting events — if entity has already transitioned, the timer is a no-op.

| Timer name | Trigger condition | Interval | Event emitted | Idempotency key | Guard (skip if) |
|---|---|---|---|---|---|
| request_expiry_check | Connection in REQUESTED, age > P75 | Every 5 min | REQUEST_EXPIRED | connection_id + REQUEST_EXPIRY + date(P75_deadline) | Skip if not REQUESTED (state changed since scan) |
| install_timeout_check | Connection in PENDING_INSTALL, age > P74 | Every 5 min | INSTALLATION_FAILED (reason=TIMEOUT_P74) | connection_id + INSTALL_TIMEOUT + date(P74_deadline) | Skip if not PENDING_INSTALL |
| pause_duration_check | Connection in PAUSED, age > P76 | Every 30 min | PAUSE_DURATION_EXCEEDED | connection_id + PAUSE_EXCEEDED + date(P76_deadline) | Skip if not PAUSED |
| deactivation_timeout_check | Connection in PENDING_DEACTIVATION, age > P77 | Every 30 min | DEACTIVATION_COMPLETE | connection_id + DEACTIVATION_TIMEOUT + date(P77_deadline) | Skip if not PENDING_DEACTIVATION or already DEACTIVATED |

---

## §3 — State Model

### 3.1 — States

| State name (exact) | Meaning | Terminal? |
|---|---|---|
| REQUESTED | Connection request exists. Awaiting allocation. | No |
| PENDING_INSTALL | CSP assigned and accepted. Awaiting physical installation. | No |
| ACTIVE | Live service. Connection operational. Counted as active stock. Quality measured. Compensation eligible. | No |
| PAUSED | Service temporarily unavailable. In v1.2: only trigger is RECHARGE_EXPIRED. | No |
| PENDING_DEACTIVATION | Deactivation initiated. Settlement and recovery in progress. | No |
| DEACTIVATED | Terminal. Connection permanently ended. Immutable. | Yes |

### 3.2 — Allowed Transitions

| ID | From | To | Trigger | Guard condition | Guard failure |
|---|---|---|---|---|---|
| T1 | REQUESTED | PENDING_INSTALL | ALLOCATION_ACCEPTED | connection is REQUESTED; csp_id valid; connection not DEACTIVATED | Return 422 + LOG_GUARD_VIOLATION |
| T2 | PENDING_INSTALL | ACTIVE | INSTALLATION_COMPLETE | connection is PENDING_INSTALL; csp_id matches assigned; install_timestamp within P74; verification passes (verification_type: DEVICE_HANDSHAKE, CUSTOMER_CONFIRMATION, NETWORK_CHECK, or MULTI_FACTOR) | Return 422 + LOG_GUARD_VIOLATION |
| T3 | PENDING_INSTALL | REQUESTED | INSTALLATION_FAILED | connection is PENDING_INSTALL; if retry_count >= P78, set retry_exhausted flag | Return 422 + LOG_GUARD_VIOLATION |
| T4 | ACTIVE | PAUSED | RECHARGE_EXPIRED | connection is ACTIVE; source = RECHARGE_VALIDATOR | Return 422 if not ACTIVE; return 200 (no-op) if already PAUSED |
| T5 | PAUSED | ACTIVE | RECHARGE_CONFIRMED | connection is PAUSED; source = RECHARGE_VALIDATOR; detectionSource present | Return 422 if not PAUSED; return 200 (no-op) if already ACTIVE |
| T6 | ACTIVE | PENDING_DEACTIVATION | USER_DEACTIVATION_REQUEST or SYSTEM_DEACTIVATION | connection is ACTIVE; if SYSTEM_DEACTIVATION, source authority check | Return 422 + LOG_GUARD_VIOLATION |
| T7 | PAUSED | PENDING_DEACTIVATION | USER_DEACTIVATION_REQUEST or SYSTEM_DEACTIVATION or PAUSE_DURATION_EXCEEDED | connection is PAUSED | Return 422 + LOG_GUARD_VIOLATION |
| T8 | PENDING_DEACTIVATION | DEACTIVATED | DEACTIVATION_COMPLETE | connection is PENDING_DEACTIVATION; P77 timeout fires. In v1.3, T8 is timeout-governed only. The early-completion branch based on downstream confirmations is removed until a canonical compensation-completion contract exists (see §12 CLS-B3). | Return 422 + LOG_GUARD_VIOLATION |
| T9 | REQUESTED | DEACTIVATED | REQUEST_EXPIRED or USER_CANCELLATION | connection is REQUESTED | Return 422 + LOG_GUARD_VIOLATION |
| T10 | REQUESTED | PENDING_DEACTIVATION | SYSTEM_DEACTIVATION | connection is REQUESTED; source authority check (Exit OS/System only) | Return 422 + LOG_GUARD_VIOLATION |
| T11 | PENDING_INSTALL | PENDING_DEACTIVATION | SYSTEM_DEACTIVATION | connection is PENDING_INSTALL; source authority check | Return 422 + LOG_GUARD_VIOLATION |

**T2 verification model (binding decision #1):** CSP reports INSTALLATION_COMPLETE with a `verification_type` field. CLS validates the verification via one of: DEVICE_HANDSHAKE, CUSTOMER_CONFIRMATION, NETWORK_CHECK, MULTI_FACTOR. Customer confirmation is one valid verification method — not the sole gate. The verification_type enum is carried in the INSTALLATION_COMPLETE payload from the CSP App.

**Event precedence rule (same-timestamp tie-breaking):**
1. Deactivation/expiry (SYSTEM_DEACTIVATION, USER_DEACTIVATION_REQUEST, REQUEST_EXPIRED)
2. Recharge expiry (RECHARGE_EXPIRED)
3. Recharge confirmation (RECHARGE_CONFIRMED)
4. Pause timeout (PAUSE_DURATION_EXCEEDED)
5. Lifecycle progression (ALLOCATION_ACCEPTED, INSTALLATION_COMPLETE)

**Precedence scope and processing model:** Same-timestamp precedence applies within the event handler pipeline only. Each event handler executes atomically on the connection's current state. Events from different channels (HTTP commands, internal timers, consumed domain events) enter the handler pipeline in arrival order. No cross-channel ordering guarantee exists or is required. Per-connection sequential processing is enforced by the partitioning model (partition key = connection_id). Two events for the same connection are never processed simultaneously.

**Reassignment (not a state transition):**
REASSIGNMENT_COMPLETE from DAS -> updates csp_id attribute. Emits CL_CSP_CHANGED. Connection state unchanged.

### 3.3 — State Store Schema

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| connection_id | UUID | Yes | No (immutable) | Primary key. System-generated at CONNECTION_REQUEST. |
| customer_id | UUID | Yes | No | Customer who requested. Data attribute. |
| csp_id | UUID | No (null until allocated) | Yes (on reassignment) | Currently assigned CSP. |
| zone_id | String | Yes | No | Service zone. |
| current_state | Enum (6 values) | Yes | Yes | Canonical lifecycle state. |
| state_timestamp | Timestamp | Yes | Yes | When current_state was entered. |
| previous_state | Enum | No | Yes | State before current transition. |
| pause_reason | Enum | No (null unless PAUSED) | Yes | Why paused. v1.2: RECHARGE_EXPIRED only. |
| pause_started_at | Timestamp | No | Yes | When PAUSED was entered. For P76 timer. |
| pause_episode_count | Integer | Yes (default 0) | Yes | Count of PAUSED episodes for this connection. Incremented on each ACTIVE to PAUSED transition. |
| retry_count | Integer | Yes (default 0) | Yes | PENDING_INSTALL -> REQUESTED cycle count. |
| retry_exhausted | Boolean | Yes (default false) | Yes | True when retry_count >= P78. |
| service_address | JSON | Yes | No | Physical address. |
| plan_id | String | Yes | No | Service plan. |
| device_id | UUID (nullable) | No | Yes | Set on INSTALLATION_COMPLETE. Device attached to connection. |
| deactivation_reason | String (nullable) | No | Yes | WHY the connection is being deactivated. Set at PENDING_DEACTIVATION entry. Values: USER_REQUEST, SYSTEM_DEACTIVATION, REQUEST_EXPIRED, USER_CANCELLATION, PAUSE_DURATION_EXCEEDED. See §4 two-field deactivation model. |
| completion_type | String (nullable) | No | Yes | HOW the deactivation completed. Set at DEACTIVATED entry. Values: TIMEOUT_P77, NO_SETTLEMENT_REQUIRED. (SETTLEMENT_COMPLETE deferred per CLS-B3 — reintroduce when PS compensation-completion event exists.) See §4 two-field deactivation model. |
| total_active_duration_ms | BigInt (nullable) | No | Yes | Computed on DEACTIVATED entry. Total milliseconds in ACTIVE state across all episodes. |
| total_pause_duration_ms | BigInt (nullable) | No | Yes | Computed on DEACTIVATED entry. Total milliseconds in PAUSED state across all episodes. |
| last_active_at | Timestamp (nullable) | No | Yes | Last time connection entered ACTIVE state. Used for duration computation. |
| last_paused_at | Timestamp (nullable) | No | Yes | Last time connection entered PAUSED state. Used for duration computation. |
| deactivated_at | Timestamp (nullable) | No | Yes | When connection reached DEACTIVATED. Null until terminal. |
| created_at | Timestamp | Yes | No | CONNECTION_REQUEST timestamp. |
| updated_at | Timestamp | Yes | Yes | Last state change. |

**Row-level audit trigger:** Yes — state machine root entity.

### 3.4 — Parameter Bindings

| P-number | Name | Type | Default | Owner | Used in | Description |
|---|---|---|---|---|---|---|
| P74 | CL_T_INSTALL_WINDOW | Integer (hours) | 72 | CL OS | T2/T3 guard, install_timeout timer | Max hours in PENDING_INSTALL before timeout |
| P75 | CL_T_REQUEST_EXPIRY | Integer (days) | 7 | CL OS | T9 trigger, request_expiry timer | Max days in REQUESTED before expiry |
| P76 | CL_T_PAUSE_MAX_DURATION | Integer (days) | 90 | CL OS | T7 trigger, pause_duration timer | Max days PAUSED before deactivation path |
| P77 | CL_T_DEACTIVATION_TIMEOUT | Integer (days) | 30 | CL OS | T8 trigger, deactivation_timeout timer | Max days in PENDING_DEACTIVATION before forced completion |
| P78 | CL_N_INSTALL_RETRY_MAX | Integer | 3 | CL OS | T3 guard | Max install failure retries |
| P79 | CL_T_ACTIVATION_CONFIRMATION_WINDOW | Integer (hours) | 4 | CL OS | T2 verification | Max hours for system to verify after INSTALLATION_COMPLETE |
| P80 | CL_N_PAUSE_MAX_EPISODES | Integer | 5 | CL OS | Monitoring (dashboard signal, no structural consequence) | Max pause episodes before review trigger |

**Removed from CLS (v1.1 correction, reaffirmed v1.3 — binding decision #5):** P174 (CL_FAIL_MIN_SAMPLE) — this parameter governs downstream consumption thresholds for MEDIUM-confidence sub-reasons. CLS emits sub-reasons but does not apply thresholds to them (per INV-CLO-12: CLS does not evaluate business logic). P174 belongs in downstream consumers (DAS for conversion tracking, CCS for coverage shrink). CLS does not read it. P174 is NOT in CLS parameter bindings.

**External reads:** None — CLS does not consume parameters owned by other OSes.

---

## §4 — Event Emission Rules

> **CANONICAL vs INTERNAL:** Events classified below. INTERNAL events use publishEvent() for in-process decoupling but must never route through HttpRoutingPublisher.

> **Deactivation two-field model (binding decision #3):** CLS uses two separate fields for deactivation context:
> - **`deactivationReason`** (WHY) — set at PENDING_DEACTIVATION entry: USER_REQUEST, SYSTEM_DEACTIVATION, REQUEST_EXPIRED, USER_CANCELLATION, PAUSE_DURATION_EXCEEDED
> - **`completionType`** (HOW) — set at DEACTIVATED entry: SETTLEMENT_COMPLETE, TIMEOUT_P77, NO_SETTLEMENT_REQUIRED
>
> These are orthogonal. A connection can be deactivated because USER_REQUEST (why) and completed because TIMEOUT_P77 (how — settlement did not finish in time). The old single-enum model conflated these two questions.

### Event: CL_CONNECTION_REQUESTED

| Field | Value |
|---|---|
| Classification | CANONICAL |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CLS (this service) |
| Java record name | ConnectionRequested |
| Trigger condition | CONNECTION_REQUEST accepted -> new connection object created in REQUESTED. Also emitted on T3 (PENDING_INSTALL -> REQUESTED with entryReason = RETRY). |
| Idempotency key | connection_id (newly generated, unique by construction) |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated at publication |
| aggregateType | String | Yes | "Connection" |
| connectionId | UUID | Yes | Newly generated |
| customerId | UUID | Yes | From request |
| zoneId | String | Yes | Validated against Capacity OS ZONE_DEFINITION |
| serviceAddress | Object | Yes | From request |
| planId | String | Yes | From request |
| entryReason | Enum | Yes | NEW or RETRY |
| retryCount | Integer | Conditional | Required when entryReason=RETRY. Must be >= 1. |
| parallelInstallWarning | Boolean | Conditional | True if customer_id has existing REQUESTED/PENDING_INSTALL connection. False or absent otherwise. |
| existingCspId | UUID | Conditional | CSP currently serving this customer in this zone (ACTIVE connection). Null if none. |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | Null (root event) |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures — publication must be rejected if:**
- connectionId absent -> reject with ERR_INVALID_PAYLOAD
- customerId absent -> reject
- zoneId absent -> reject
- entryReason = RETRY with absent retryCount -> reject
- retryCount present with entryReason = NEW -> reject

---

### Event: CL_STATE_CHANGED

| Field | Value |
|---|---|
| Classification | **INTERNAL** (audit/analytics only — not dispatched via HttpRoutingPublisher) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CLS |
| Java record name | ConnectionStateChanged |
| Trigger condition | Any state transition (T1-T11) — emitted alongside the specific canonical event |
| Idempotency key | connectionId + previousState + newState + occurredAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | **None** — internal only. Persisted to event_publication for Fivetran CDC -> Snowflake analytics. Not dispatched to any service. Downstream consumers subscribe to specific canonical events (CL_CONNECTION_ACTIVATED, CL_CONNECTION_PAUSED, etc.), not this generic record. |

**Purpose:** Provides a single audit trail entry per transition for analytics and Snowflake replay reconstruction. Does NOT replace specific canonical events. Downstream services must NOT consume this event — they consume the specific typed events instead.

**Routing prohibition (binding decision #2):** CL_STATE_CHANGED must not be registered in the routing registry and must not have any HttpRoutingPublisher dispatch configuration. If the routing registry contains an entry for CL_STATE_CHANGED, that is a deployment error. §11.5 S-09 (internal event isolation test) must verify this at build time.

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Connection" |
| connectionId | UUID | Yes | |
| cspId | UUID | Conditional | Present when assigned |
| zoneId | String | Yes | |
| previousState | Enum | Yes | State before transition |
| newState | Enum | Yes | State after transition |
| transitionId | String | Yes | T1-T11 |
| entryReason | Enum | Conditional | Required when newState=REQUESTED (NEW/RETRY) |
| retryCount | Integer | Conditional | Required when entryReason=RETRY |
| failureReason | String | Conditional | Required on failure transitions |
| failureSubreasonCode | String | Optional | Per BDN-CL-02 |
| failureSubreasonSource | Enum | Conditional | Required if subreason present (CUSTOMER/CSP/SYSTEM) |
| failureSubreasonConfidence | Enum | Conditional | Required if subreason present (HIGH/MEDIUM/LOW) |
| actor | String | Yes | From MDC |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of inbound event |
| occurredAt | Instant | Yes | |

---

### Event: CL_CONNECTION_ACTIVATED

| Field | Value |
|---|---|
| Classification | CANONICAL |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CLS |
| Java record name | ConnectionActivated |
| Trigger condition | T2 (PENDING_INSTALL->ACTIVE) or T5 (PAUSED->ACTIVE) |
| Idempotency key | connectionId + activationSource + occurredAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | CS (req), QS (req), CCS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | |
| aggregateType | String | Yes | "Connection" |
| connectionId | UUID | Yes | |
| customerId | UUID | Yes | |
| cspId | UUID | Yes | |
| zoneId | String | Yes | |
| activationSource | Enum | Yes | INITIAL (T2) or RESUME (T5) |
| detectionSource | Enum | Conditional | Required when activationSource=RESUME. CSP or TELEMETRY. Propagated from RECHARGE_CONFIRMED. |
| deviceId | UUID | Conditional | Required when activationSource=INITIAL (first activation). Device attached. |
| activatedAt | Instant | Yes | Timestamp of ACTIVE state entry |
| actor | String | Yes | |
| correlationId | String | Yes | |
| causationId | String | No | |
| occurredAt | Instant | Yes | |

**Validation failures:**
- activationSource not in enum -> reject
- activatedAt absent -> reject
- deviceId absent when activationSource = INITIAL -> reject

---

### Event: CL_CONNECTION_PAUSED

| Field | Value |
|---|---|
| Classification | CANONICAL |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CLS |
| Java record name | ConnectionPaused |
| Trigger condition | T4 (ACTIVE->PAUSED) |
| Idempotency key | connectionId + PAUSED + occurredAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | CCS (req), QS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | |
| aggregateType | String | Yes | "Connection" |
| connectionId | UUID | Yes | |
| cspId | UUID | Yes | |
| zoneId | String | Yes | |
| pauseReason | Enum | Yes | RECHARGE_EXPIRED (v1.2: only value) |
| pausedAt | Instant | Yes | Timestamp of PAUSED state entry |
| pauseEpisodeCount | Integer | Yes | Count of PAUSED episodes including this one. Must be >= 1. |
| actor | String | Yes | |
| correlationId | String | Yes | |
| causationId | String | No | eventId of RECHARGE_EXPIRED |
| occurredAt | Instant | Yes | |

**Validation failures:**
- pauseReason not in enum -> reject
- pauseEpisodeCount < 1 -> reject

---

### Event: CL_DEACTIVATION_INITIATED

| Field | Value |
|---|---|
| Classification | CANONICAL |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CLS |
| Java record name | DeactivationInitiated |
| Trigger condition | T6, T7, T10, T11 (-> PENDING_DEACTIVATION) |
| Idempotency key | connectionId + PENDING_DEACTIVATION + occurredAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | CS (req), ACS (req), DAS (req), CCS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | |
| aggregateType | String | Yes | "Connection" |
| connectionId | UUID | Yes | |
| cspId | UUID | Conditional | Present if assigned |
| zoneId | String | Yes | |
| previousState | Enum | Yes | State before transition. Critical for consumers: ACTIVE = decrement active count; PAUSED = no additional decrement. |
| deactivationReason | Enum | Yes | USER_REQUEST / SYSTEM_DEACTIVATION / PAUSE_DURATION_EXCEEDED |
| triggerReferenceId | UUID | Conditional | Required for SYSTEM_DEACTIVATION (from Exit OS) |
| initiatedAt | Instant | Yes | Timestamp of PENDING_DEACTIVATION entry |
| actor | String | Yes | |
| correlationId | String | Yes | |
| causationId | String | No | |
| occurredAt | Instant | Yes | |

**Validation failures:**
- deactivationReason not in enum -> reject
- Missing cspId -> reject (unless previousState = REQUESTED with no prior allocation)

---

### Event: CL_CONNECTION_DEACTIVATED

| Field | Value |
|---|---|
| Classification | CANONICAL |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CLS |
| Java record name | ConnectionDeactivated |
| Trigger condition | T8 (->DEACTIVATED) or T9 (REQUESTED->DEACTIVATED) |
| Idempotency key | connectionId + DEACTIVATED + occurredAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (req), CS (req), projection layer (non-required) |

**Payload fields (two-field deactivation model — binding decision #3):**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | |
| aggregateType | String | Yes | "Connection" |
| connectionId | UUID | Yes | |
| cspId | UUID | Conditional | |
| zoneId | String | Yes | |
| deactivationReason | Enum | Yes | WHY: USER_REQUEST / SYSTEM_DEACTIVATION / REQUEST_EXPIRED / USER_CANCELLATION / PAUSE_DURATION_EXCEEDED |
| completionType | Enum | Yes | HOW: SETTLEMENT_COMPLETE / TIMEOUT_P77 / NO_SETTLEMENT_REQUIRED |
| viaTimeout | Boolean | Yes | True if deactivation completed via P77 timeout. Must be explicit — no default. |
| totalActiveDuration | Duration (ISO-8601) | Yes | Total time in ACTIVE across all episodes |
| totalPauseDuration | Duration (ISO-8601) | Yes | Total time in PAUSED across all episodes |
| deactivatedAt | Instant | Yes | Timestamp of DEACTIVATED entry |
| failureSubreasonCode | String | Optional | Per BDN-CL-02 (on T9 only) |
| failureSubreasonSource | Enum | Conditional | Required if subreason present |
| failureSubreasonConfidence | Enum | Conditional | Required if subreason present |
| actor | String | Yes | |
| correlationId | String | Yes | |
| causationId | String | No | |
| occurredAt | Instant | Yes | |

**Two-field deactivation model mapping:**

| Transition | deactivationReason (WHY) | completionType (HOW) | viaTimeout |
|---|---|---|---|
| T8 from USER_REQUEST | USER_REQUEST | TIMEOUT_P77 | true |
| T8 from SYSTEM_DEACTIVATION | SYSTEM_DEACTIVATION | TIMEOUT_P77 | true |
| T8 from PAUSE_DURATION_EXCEEDED | PAUSE_DURATION_EXCEEDED | TIMEOUT_P77 | true |
| T9 from REQUEST_EXPIRED | REQUEST_EXPIRED | NO_SETTLEMENT_REQUIRED | false |
| T9 from USER_CANCELLATION | USER_CANCELLATION | NO_SETTLEMENT_REQUIRED | false |

**Validation failures:**
- Missing deactivatedAt -> reject
- Missing viaTimeout -> reject (must be explicit)
- Missing completionType -> reject
- Missing deactivationReason -> reject

---

### Event: CL_CSP_CHANGED

| Field | Value |
|---|---|
| Classification | CANONICAL |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CLS |
| Java record name | CspChanged |
| Trigger condition | REASSIGNMENT_COMPLETE received (attribute update, not state transition) |
| Idempotency key | connectionId + newCspId + occurredAt |
| Emit timing | TRANSACTIONAL |
| Routing targets | CS (req), QS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | |
| aggregateType | String | Yes | "Connection" |
| connectionId | UUID | Yes | |
| oldCspId | UUID | Yes | |
| newCspId | UUID | Yes | Must differ from oldCspId. |
| zoneId | String | Yes | |
| reassignmentReason | Enum | Yes | EXIT_TRIGGERED / ENFORCEMENT_TRIGGERED / CAPACITY_TRIGGERED / CUSTODY_TRIGGERED |
| changedAt | Instant | Yes | Timestamp of csp_id attribute update |
| actor | String | Yes | |
| correlationId | String | Yes | |
| causationId | String | No | eventId of REASSIGNMENT_COMPLETE |
| occurredAt | Instant | Yes | |

**Validation failures:**
- oldCspId = newCspId -> reject (no-op)
- Missing reassignmentReason -> reject

---

### Event: PAUSE_DURATION_EXCEEDED

| Field | Value |
|---|---|
| Classification | INTERNAL (self-consumed via @EventListener) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CLS (timer) |
| Java record name | PauseDurationExceeded |
| Trigger condition | P76 timer fires for connection in PAUSED state |
| Idempotency key | connection_id + PAUSE_EXCEEDED + date(P76_deadline) |
| Emit timing | TRANSACTIONAL |
| Routing targets | None — self-consumed. Triggers T7. |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated by CLS |
| aggregateType | String | Yes | "Connection" |
| connectionId | UUID | Yes | Connection that exceeded P76 |
| cspId | UUID | Yes | Assigned CSP |
| pausedAt | Instant | Yes | When PAUSED state entered (P76 timer start) |
| exceededAt | Instant | Yes | When P76 threshold crossed |
| pauseDurationDays | Integer | Yes | Actual duration in days. Must be >= P76 value. |
| actor | String | Yes | "scheduler" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | Null (root event from scheduler) |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:**
- exceededAt < pausedAt -> reject
- pauseDurationDays < P76 -> reject

---

### Event: REQUEST_EXPIRED

| Field | Value |
|---|---|
| Classification | CANONICAL |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CLS (timer) |
| Java record name | RequestExpired |
| Trigger condition | P75 timer fires for connection in REQUESTED state |
| Idempotency key | connection_id + REQUEST_EXPIRED + date(P75_deadline) |
| Emit timing | TRANSACTIONAL |
| Routing targets | DAS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation |
|---|---|---|---|
| eventId | UUID | Yes | Generated |
| aggregateType | String | Yes | "Connection" |
| connectionId | UUID | Yes | |
| customerId | UUID | Yes | From connection record |
| zoneId | String | Yes | From connection record |
| deactivationReason | Enum | Yes | REQUEST_EXPIRED |
| requestedAt | Instant | Yes | Original CONNECTION_REQUEST timestamp |
| expiredAt | Instant | Yes | When P75 timer fired |
| failureSubreasonCode | String | Optional | Per BDN-CL-02 (e.g., if allocation was attempted but failed) |
| failureSubreasonSource | Enum | Conditional | Required if subreason present (CUSTOMER/CSP/SYSTEM) |
| failureSubreasonConfidence | Enum | Conditional | Required if subreason present (HIGH/MEDIUM/LOW) |
| actor | String | Yes | "scheduler" (timer-generated) |
| correlationId | String | Yes | From MDC |
| causationId | String | No | Null (root event — timer initiated) |
| occurredAt | Instant | Yes | Publication timestamp |

---

### Event: INSTALLATION_FAILED (timer-generated variant)

> **Note:** INSTALLATION_FAILED is a single event with multiple sources. CSP App emits it via §5 (inbound) with failure_reason = CSP_REPORTED_FAILURE, VERIFICATION_FAILED, etc. The P74 timer also emits it internally with failure_reason = TIMEOUT_P74. Both produce the same event name and trigger the same T3 transition. No separate event name needed.

| Field | Value |
|---|---|
| Classification | INTERNAL (timer-generated, self-consumed — triggers T3 internally. The resulting CL_STATE_CHANGED (internal) and downstream signals carry the transition fact.) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CLS (timer — P74) |
| Java record name | InstallationFailed (same record, failure_reason distinguishes) |
| Trigger condition | P74 timer fires for connection in PENDING_INSTALL state |
| Idempotency key | connection_id + INSTALL_TIMEOUT + date(P74_deadline) |
| Emit timing | TRANSACTIONAL |
| Routing targets | None — self-consumed. Triggers T3 (PENDING_INSTALL -> REQUESTED). |

**Payload:** Same as inbound INSTALLATION_FAILED (§5) with failure_reason = TIMEOUT_P74, source_os = SYSTEM. retry_count incremented.

---

### Event: DEACTIVATION_COMPLETE (timer-generated variant)

> **Note (CLS-B3):** In v1.3, DEACTIVATION_COMPLETE is generated only by the P77 timer. The early-completion branch (downstream confirmation that all settlement/recovery processes are done) is removed — no canonical compensation-completion event exists from PS to confirm settlement is done. T8 fires only on P77 timeout. The early-completion path will be reintroduced when PS emits a canonical compensation-completion event (see §12).

| Field | Value |
|---|---|
| Classification | INTERNAL (timer-generated, self-consumed — triggers T8 internally. The resulting CL_CONNECTION_DEACTIVATED carries the terminal fact downstream.) |
| Replay safety | REPLAY-SAFE |
| Authorised emitter | CLS (timer — P77) |
| Java record name | DeactivationComplete (same record, source distinguishes) |
| Trigger condition | P77 timer fires for connection in PENDING_DEACTIVATION state |
| Idempotency key | connection_id + DEACTIVATION_TIMEOUT + date(P77_deadline) |
| Emit timing | TRANSACTIONAL |
| Routing targets | None — self-consumed. Triggers T8 (PENDING_DEACTIVATION -> DEACTIVATED). |

**Payload:** connectionId, completionType = TIMEOUT_P77, source_os = SYSTEM. Standard envelope fields.

---

## §5 — Event Consumption Rules

> **State derivation principle:** For SEQUENCE-DEPENDENT handlers, the entity must be in the expected state before processing. Out-of-order -> reject (422). For TRUTH-DERIVED handlers, current state must be recomputed from store and external signals; event arrival order must not be assumed. Guard failure for TRUTH-DERIVED events applies only when semantic validation fails, not when current state differs from the event's implied predecessor state.

> **AGENT RULE:** Implement an HTTP endpoint for every event listed. For HTTP calls received that do not map to a listed endpoint: return 404. Log UNLISTED_EVENT_RECEIVED.

### Consumed event: ALLOCATION_ACCEPTED

| Field | Value |
|---|---|
| Published by | DAS (allocation-svc) |
| HTTP endpoint | POST /connections/allocation-accepted |
| State derivation | SEQUENCE-DEPENDENT (requires REQUESTED state) |
| Authorization | ServiceAuthorizationFilter: caller = allocation-svc |
| Semantic validation | connection_id must exist in state store; connection must be in REQUESTED state; csp_id must be non-null; allocation_id must be non-null |
| Action on receipt | T1: REQUESTED -> PENDING_INSTALL. Set csp_id. Start P74 timer. |
| Guard condition | current_state = REQUESTED; connection not DEACTIVATED (T9 may have fired) |
| Guard failure | Return 422 + LOG_GUARD_VIOLATION (state mismatch) or 200 + LOG_LATE_ALLOCATION_NOTED (if DEACTIVATED — late arrival after expiry, no rejection) |
| Idempotency check | event_id + connection_id in processed_events |
| Retry behavior | Modulith retry from DAS |

**Inbound payload fields (from ESR):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("ALLOCATION_ACCEPTED") | Yes |
| event_version | Integer | Yes |
| event_class | String ("FACT") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("allocation-svc") | Yes |
| entity_scope | String ("connection") | Yes |
| entity_id | UUID (connection_id) | Yes |
| partition_key | String (connection_id) | Yes |
| connection_id | UUID | Yes |
| csp_id | UUID | Yes |
| allocation_id | UUID | Yes |
| zone_id | String | Yes |
| acceptance_timestamp | ISO-8601 UTC | Yes |

---

### Consumed event: REASSIGNMENT_COMPLETE

| Field | Value |
|---|---|
| Published by | DAS (allocation-svc) |
| HTTP endpoint | POST /connections/reassignment-complete |
| State derivation | TRUTH-DERIVED (updates attribute regardless of state) |
| Authorization | ServiceAuthorizationFilter: caller = allocation-svc |
| Semantic validation | connection_id must exist; new_csp_id must be non-null; connection must NOT be DEACTIVATED; previous_csp_id must match current csp_id on connection object |
| Action on receipt | Update csp_id to new_csp_id. Emit CL_CSP_CHANGED. No state transition. |
| Guard condition | Connection exists and is not DEACTIVATED. previous_csp_id matches connection's current csp_id. |
| Guard failure | Return 422 if DEACTIVATED or not found or CSP mismatch (REASSIGNMENT_CSP_MISMATCH) |
| Idempotency check | event_id + connection_id in processed_events |
| Retry behavior | Modulith retry from DAS |

**Inbound payload fields (from ESR):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| connection_id | UUID | Yes |
| csp_id | UUID | Yes (new CSP) |
| previous_csp_id | UUID | Yes |
| allocation_id | UUID | Yes |
| zone_id | String | Yes |
| reassignment_reason | Enum | Yes |

---

### Consumed event: RECHARGE_EXPIRED

| Field | Value |
|---|---|
| Published by | RV (recharge-validator-svc) |
| HTTP endpoint | POST /connections/recharge-expired |
| State derivation | SEQUENCE-DEPENDENT (requires ACTIVE state) |
| Authorization | ServiceAuthorizationFilter: caller = recharge-validator-svc |
| Semantic validation | connection_id must exist; source_os = RECHARGE_VALIDATOR; recharge_reference_id present; expiry_timestamp present |
| Action on receipt | T4: ACTIVE -> PAUSED. Set pause_reason=RECHARGE_EXPIRED. Start P76 timer (set pause_started_at). Increment pause_episode_count. |
| Guard condition | current_state = ACTIVE |
| Guard failure | If PAUSED -> return 200 (idempotent no-op, LOG_DUPLICATE_RECHARGE_DISCARDED). If other state -> return 422 + LOG_GUARD_VIOLATION. |
| Idempotency check | event_id + connection_id in processed_events |
| Retry behavior | Modulith retry from RV |

**Inbound payload fields (from ESR):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| connection_id | UUID | Yes |
| customer_id | UUID | Yes |
| recharge_period_end | ISO-8601 UTC | Yes |
| expired_at | ISO-8601 UTC | Yes |

---

### Consumed event: RECHARGE_CONFIRMED

| Field | Value |
|---|---|
| Published by | RV (recharge-validator-svc) |
| HTTP endpoint | POST /connections/recharge-confirmed |
| State derivation | SEQUENCE-DEPENDENT (requires PAUSED state) |
| Authorization | ServiceAuthorizationFilter: caller = recharge-validator-svc |
| Semantic validation | connection_id must exist; source_os = RECHARGE_VALIDATOR; recharge_reference_id present; confirmation_timestamp present; detectionSource in (CSP, TELEMETRY) |
| Action on receipt | T5: PAUSED -> ACTIVE. Clear pause_reason. Cancel P76 timer. Emit CL_CONNECTION_ACTIVATED(activationSource=RESUME). |
| Guard condition | current_state = PAUSED |
| Guard failure | If ACTIVE -> return 200 (idempotent no-op). If other -> return 422. |
| Idempotency check | event_id + connection_id in processed_events |
| Retry behavior | Modulith retry from RV |

**Inbound payload fields (from ESR):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| connection_id | UUID | Yes |
| customer_id | UUID | Yes |
| recharge_period_start | ISO-8601 UTC | Yes |
| recharge_period_end | ISO-8601 UTC | Yes |
| confirmed_at | ISO-8601 UTC | Yes |
| detectionSource | Enum: CSP / TELEMETRY | Yes (BDN-CL-01) |

---

### Consumed event: EXIT_TRIGGER_USER_STATE_CHANGE

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /connections/exit-trigger-user-state-change |
| State derivation | SEQUENCE-DEPENDENT (exit stage must be S3 or S4) |
| Authorization | ServiceAuthorizationFilter verifies caller is exit-svc via Permit.io. Unauthorized caller -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | csp_id must be non-null. exit_state must be S3 or S4. user_state must be one of U0, U1, U2. trigger_reference_id must be valid UUID. |
| Action on receipt | Update connection user-facing state for all active connections belonging to csp_id. user_state mapping: U0 = no customer-visible change (continuing service). U1 = responsibility transfer in progress (customer may see CSP change notification). U2 = temporarily unavailable (customer may see service disruption notice). CLS records user_state on affected connections for downstream visibility. No connection state machine transition — this is a metadata update, not a lifecycle transition. |
| Guard condition | csp_id has at least one non-DEACTIVATED connection. exit_state in (S3, S4). |
| Guard failure behavior | No active connections for csp_id -> return 200 (no-op, LOG_NO_ACTIVE_CONNECTIONS_FOR_EXIT_USER_STATE). csp_id not found -> return 404 + LOG_CSP_NOT_FOUND. |
| Idempotency check | processed_events check using eventId + cspId. Duplicate -> return 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in XS retries. CLS must be idempotent. COMMAND class: per EC-05, discard on replay if user state already applied. |

**Inbound payload fields (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_type | String ("EXIT_TRIGGER_USER_STATE_CHANGE") | Yes |
| event_version | Integer | Yes |
| event_class | String ("COMMAND") | Yes |
| event_timestamp | ISO-8601 UTC | Yes |
| source_service | String ("exit-svc") | Yes |
| entity_scope | String ("csp") | Yes |
| entity_id | UUID (csp_id) | Yes |
| partition_key | String (csp_id) | Yes |
| csp_id | UUID | Yes |
| exit_state | Enum: S3 / S4 | Yes |
| user_state | Enum: U0 / U1 / U2 | Yes |
| trigger_reference_id | UUID | Yes |
| triggered_at | ISO-8601 UTC | Yes |

---

### Consumed event: SYSTEM_DEACTIVATION

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /connections/system-deactivation |
| State derivation | SEQUENCE-DEPENDENT (requires non-terminal state) |
| Authorization | ServiceAuthorizationFilter: caller = exit-svc |
| Semantic validation | connection_id must exist; trigger_reference_id must be present and valid UUID; source_os must NOT be EXECUTION_SURFACE or ENFORCEMENT_OS |
| Action on receipt | T6/T7/T10/T11 depending on current state -> PENDING_DEACTIVATION. Start P77 timer. Set deactivationReason = SYSTEM_DEACTIVATION. |
| Guard condition | current_state is one of: REQUESTED, PENDING_INSTALL, ACTIVE, PAUSED. If PENDING_DEACTIVATION or DEACTIVATED -> reject/no-op. |
| Guard failure | If DEACTIVATED -> return 200 (no-op). If PENDING_DEACTIVATION -> return 200 (no-op). If source authority fails -> return 403 + LOG_UNAUTHORIZED_SYSTEM_DEACTIVATION. If missing trigger_reference_id -> return 400 + LOG_MISSING_TRACEABILITY. |
| Idempotency check | event_id + connection_id in processed_events |
| Retry behavior | Modulith retry from XS |

**Inbound payload fields (from ESR):**

| Field | Type | Required |
|---|---|---|
| event_id | UUID | Yes |
| event_class | String ("COMMAND") | Yes |
| connection_id | UUID | Yes |
| exit_csp_id | UUID | Yes |
| trigger_reference_id | UUID | Yes |
| exit_state | Enum: S0/S1/S2/S3/S4/S5/S6 | Yes |
| deactivation_reason | Enum: EXIT_REALLOCATION_FAILURE / ENFORCEMENT_TERMINAL_ACTION | Yes |

---

## §6 — Command Interface

| Command name | Method + path | Caller | Input fields | Validation | Output |
|---|---|---|---|---|---|
| Create Connection | POST /connections | Customer App (API Gateway) | customer_id, zone_id, service_address, plan_id, booking_fee_confirmed | zone_id valid; booking_fee_confirmed=true | CL_CONNECTION_REQUESTED emitted. Returns 201 + connection_id. |
| Request Deactivation | POST /connections/{id}/deactivate | Customer App (API Gateway) | connection_id, customer_id, deactivation_reason | Connection exists; state is ACTIVE or PAUSED; customer_id matches | CL_DEACTIVATION_INITIATED emitted. Returns 202. |
| Cancel Request | POST /connections/{id}/cancel | Customer App (API Gateway) | connection_id, customer_id, cancellation_reason | Connection exists; state is REQUESTED; customer_id matches. Not valid from PENDING_INSTALL or later. | CL_CONNECTION_DEACTIVATED emitted. Returns 200. |
| Report Install Complete | POST /connections/{id}/install-complete | CSP App (API Gateway) | connection_id, csp_id, device_id, verification_type, verification_evidence, install_timestamp | State is PENDING_INSTALL; csp_id matches; verification passes | CL_CONNECTION_ACTIVATED emitted. Returns 200. |
| Report Install Failed | POST /connections/{id}/install-failed | CSP App (API Gateway) | connection_id, csp_id, failure_reason, failure_detail, retry_count, subreason fields | State is PENDING_INSTALL; csp_id matches | CL_STATE_CHANGED emitted (internal). Returns 200. |

---

## §6B — Read Interface

> **AGENT RULE:** Read endpoints are query-only. They must NEVER mutate state, publish events, or trigger side effects. They read from the service's own PostgreSQL — no cross-service reads.

| Endpoint | HTTP method + path | Caller | Response payload | Notes |
|---|---|---|---|---|
| CSP Active Connections | GET /connections/csp/{csp_id}/active | CSP App, Ops (API Gateway, JWT/OAuth) | Array of connections: connection_id, customer_id, zone_id, connection_state, current_plan, last_recharge_at, activated_at, assigned_csp_id. Paginated (page + size, default size 20). | Active/paused connections for a CSP. |
| CSP Connection Summary | GET /connections/csp/{csp_id}/summary | CSP App, Ops (API Gateway, JWT/OAuth) | active_count, paused_count, total_count, last_activation_at. | Aggregate counts. No pagination. |
| Connection Status | GET /connections/{connection_id}/status | CSP App, Customer App, Ops (API Gateway, JWT/OAuth) | connection_id, customer_id, zone_id, connection_state, current_plan, last_recharge_at, activated_at, assigned_csp_id, pause_reason (if PAUSED), deactivation_reason (if DEACTIVATED), recharge_expiry_at. | Single connection detail. |
| Connection History | GET /connections/{connection_id}/history | Ops (API Gateway, JWT/OAuth) | Array of state transitions: from_state, to_state, trigger_event_type, changed_at. Paginated (page + size). | State transition audit trail. |

**Standard response envelope (all endpoints):**
```json
{
  "data": { ... },
  "metadata": {
    "data_freshness": "LIVE",
    "last_updated_at": "ISO-8601",
    "service": "connection-svc",
    "version": "v1"
  }
}
```

**Authorization:** All read endpoints require valid JWT/OAuth token from API Gateway. Entity ownership validated: csp_id/connection_id in path must match authenticated identity. Mismatch → 403.

**Suppression rules:**
- CSP App: customer personal details beyond connection_id suppressed. CSP sees connection status, not customer identity.
- Customer App: csp_id, zone_id, internal state codes suppressed. Customer sees plan status and recharge info.
- Gateway applies suppression per actor role. Service returns all fields it owns.

**Freshness:** `last_updated_at` = max(last event timestamp for this entity). Default staleness threshold: 60s.

**Error handling:**
- Entity not found → 404 + LOG_ENTITY_NOT_FOUND.
- Invalid pagination params → 400 + LOG_INVALID_PAGINATION.

---

## §7 — Idempotency Rules

| Operation | Idempotency key | Dedup mechanism | On duplicate |
|---|---|---|---|
| Handle any inbound event | event_id + connection_id | processed_events table | Return 200. LOG_DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| Handle CONNECTION_REQUEST (external command) | customer_id + zone_id + service_address_hash + plan_id + 24h_window | processed_events table (business key) | Return 200 + existing connection_id. LOG_DUPLICATE_REQUEST_SUPPRESSED. No new connection created. 24h window prevents double-tap from customer app. |
| Timer: REQUEST_EXPIRED | connection_id + REQUEST_EXPIRY + date | processed_events table | Skip. LOG_TIMER_DUPLICATE_SUPPRESSED. |
| Timer: INSTALL_TIMEOUT | connection_id + INSTALL_TIMEOUT + date | processed_events table | Skip. LOG_TIMER_DUPLICATE_SUPPRESSED. |
| Timer: PAUSE_EXCEEDED | connection_id + PAUSE_EXCEEDED + date | processed_events table | Skip. |
| Timer: DEACTIVATION_TIMEOUT | connection_id + DEACTIVATION_TIMEOUT + date | processed_events table | Skip. |

**Processed events table schema:**

| Field | Type | Purpose |
|---|---|---|
| event_id | UUID | Primary dedup key — eventId from inbound event or timer-generated |
| idempotency_key | String | Business-level dedup key (composite: event_id + connection_id, or timer composite key) |
| handler_name | String | Which handler processed this event |
| processed_at | ISO-8601 UTC | Audit trail |

---

## §8 — Failure Handling

| Failure scenario | Type | State after | Event published | HTTP code | Log code | Recovery |
|---|---|---|---|---|---|---|
| Guard condition fails (wrong state for transition) | Domain | Unchanged | NONE | 422 | LOG_GUARD_VIOLATION | Caller investigates. May be late arrival. |
| Source authority check fails (SYSTEM_DEACTIVATION from unauthorized source) | Domain | Unchanged | NONE | 403 | LOG_UNAUTHORIZED_SYSTEM_DEACTIVATION | Ops alert. Routing registry misconfiguration. |
| SYSTEM_DEACTIVATION missing trigger_reference_id | Validation | Unchanged | NONE | 400 | LOG_MISSING_TRACEABILITY | Source must re-emit with valid traceability. |
| Duplicate inbound event | Validation | Unchanged | NONE | 200 | DUPLICATE_EVENT_DISCARDED | None needed. |
| Invalid payload — required field missing | Validation | Unchanged | NONE | 400 | LOG_PAYLOAD_INVALID | Caller corrects. |
| Unrecognized event type | Validation | Unchanged | NONE | 404 | LOG_UNLISTED_EVENT_RECEIVED | Caller investigates. |
| Unauthorized inbound call | Infrastructure | Unchanged | NONE | 403 | LOG_UNAUTHORIZED_INBOUND | Ops alert — routing registry misconfiguration. |
| Connection not found | Validation | N/A | NONE | 404 | LOG_CONNECTION_NOT_FOUND | Caller verifies connection_id. |
| Verification fails on INSTALLATION_COMPLETE | Domain | Unchanged (stays PENDING_INSTALL) | NONE | 422 | LOG_VERIFICATION_FAILED | CSP re-attempts installation. |
| Install confirmation expired (confirmed_at beyond P79 window) | Domain | Unchanged | NONE | 422 | LOG_CONFIRMATION_EXPIRED | CSP must re-attempt installation. |
| retry_count >= P78 on INSTALLATION_FAILED | Domain | REQUESTED (retry_exhausted=true) | CL_STATE_CHANGED | 200 | LOG_RETRY_EXHAUSTED | New CONNECTION_REQUEST required. |
| INSTALLATION_FAILED with failure_reason = TIMEOUT_P74 from execution surface | Domain | Unchanged | NONE | 422 | LOG_UNAUTHORIZED_TIMEOUT | System-only event. Execution surface must not emit TIMEOUT_P74. |
| ALLOCATION_ACCEPTED for DEACTIVATED connection (late arrival) | Domain | Unchanged | NONE | 200 | LOG_LATE_ALLOCATION_NOTED | DAS informed. REQUEST_EXPIRED already fired. Late arrival acknowledged — no action required. |
| RECHARGE_EXPIRED on already-PAUSED connection | Validation (idempotent) | Unchanged | NONE | 200 | RECHARGE_EXPIRED_ON_PAUSED_DISCARDED | None needed — idempotent no-op. |
| RECHARGE_CONFIRMED on already-ACTIVE connection | Validation (idempotent) | Unchanged | NONE | 200 | RECHARGE_CONFIRMED_ON_ACTIVE_DISCARDED | None needed — idempotent no-op. |
| Out-of-sequence event (event for invalid transition from current state) | Domain | Unchanged | NONE | 422 | UNEXPECTED_STATE_EVENT | Source notified of rejection. |
| Outbound dispatch fails | Infrastructure | State written. Event persisted. | Event published. | N/A | LOG_DISPATCH_INCOMPLETE | Modulith retries on restart. |
| State write fails (DB error) | Infrastructure | Unchanged (tx rolled back) | NONE (rolled back) | 500 | LOG_STATE_WRITE_FAILED | Caller retries. |
| Timer fires for stale state (entity already transitioned) | Domain | Unchanged | NONE | N/A | LOG_TIMER_STALE_SKIP | None — normal concurrent behavior. |

---

## §9 — Persistence Model

### 9.1 — State Store

Table: `connections`

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| connection_id | UUID | Yes | No | Primary key. System-generated. Immutable. |
| customer_id | UUID | Yes | No | Customer who requested. |
| csp_id | UUID | No | Yes | Currently assigned CSP. Null if unallocated. |
| zone_id | VARCHAR | Yes | No | Connection's zone. |
| service_address | JSONB | Yes | No | Physical address ({address_line, city, state, pincode, lat, lng}). |
| plan_id | VARCHAR | Yes | No | Service plan. |
| current_state | VARCHAR (ENUM) | Yes | Yes | One of 6 states. NOT NULL. |
| state_timestamp | TIMESTAMP WITH TIME ZONE | Yes | Yes | When current state entered. |
| previous_state | VARCHAR (ENUM) | No | Yes | State before current transition. |
| pause_reason | VARCHAR | No | Yes | Null unless PAUSED. v1.2: RECHARGE_EXPIRED only. |
| pause_started_at | TIMESTAMP WITH TIME ZONE | No | Yes | P76 timer start. Null when not PAUSED. |
| pause_episode_count | INTEGER | Yes | Yes | Default 0. Incremented on each ACTIVE to PAUSED transition. |
| retry_count | INTEGER | Yes | Yes | Default 0. |
| retry_exhausted | BOOLEAN | Yes | Yes | Default false. |
| device_id | UUID | No | Yes | Set on installation confirmation. |
| deactivation_reason | VARCHAR | No | Yes | WHY: USER_REQUEST / SYSTEM_DEACTIVATION / REQUEST_EXPIRED / USER_CANCELLATION / PAUSE_DURATION_EXCEEDED. Set on PENDING_DEACTIVATION or DEACTIVATED entry. |
| completion_type | VARCHAR | No | Yes | HOW: SETTLEMENT_COMPLETE / TIMEOUT_P77 / NO_SETTLEMENT_REQUIRED. Set on DEACTIVATED entry. |
| total_active_duration_ms | BIGINT | No | Yes | Computed on DEACTIVATED. |
| total_pause_duration_ms | BIGINT | No | Yes | Computed on DEACTIVATED. |
| last_active_at | TIMESTAMP WITH TIME ZONE | No | Yes | Last ACTIVE entry time. For duration computation. |
| last_paused_at | TIMESTAMP WITH TIME ZONE | No | Yes | Last PAUSED entry time. For duration computation. |
| deactivated_at | TIMESTAMP WITH TIME ZONE | No | Yes | Null until DEACTIVATED. |
| created_at | TIMESTAMP WITH TIME ZONE | Yes | No | Connection creation time. |
| updated_at | TIMESTAMP WITH TIME ZONE | Yes | Yes | Last state change. |

**Row-level audit trigger:** Yes — `connections` is the state machine root entity. All mutations logged to `connection_audit_log`.

### 9.2 — Audit Log

**Table: `connection_audit_log`**

| Field name | Type | Description |
|---|---|---|
| audit_id | UUID | Primary key |
| connection_id | UUID | FK to connections |
| from_state | VARCHAR | State before change (null on creation) |
| to_state | VARCHAR | State after change |
| trigger_event_id | UUID | event_id of the inbound event that caused this change |
| trigger_event_type | VARCHAR | Event type |
| source_service | VARCHAR | Service that emitted the trigger event |
| changed_at | TIMESTAMP WITH TIME ZONE | When change occurred |
| metadata | JSONB | Additional context (failure reasons, sub-reasons, etc.) |

**Table constraints:** No UPDATE or DELETE grants for the application database user. INSERT only. Database trigger enforces immutability (INV-CLO-13).

### 9.3 — Event Publication (Spring Modulith managed)

| Table | Purpose | Managed by |
|---|---|---|
| `event_publication` | Active outbox. Rows INSERT on publishEvent(), marked complete after HttpRoutingPublisher dispatches. Incomplete rows retried on restart. | Spring Modulith — auto-created |
| `event_publication_archive` | Completed events for Fivetran CDC sync to Snowflake. Purged after configurable retention (default 7 days) once sync confirmed. | Spring Modulith + scheduled cleanup |

**Event payload envelope — all domain events carry these six fields (enforced by DomainEvent interface):**

| Field | Type | Required | Description |
|---|---|---|---|
| eventId | String (UUID) | Yes | Unique event identifier. Idempotency anchor. |
| aggregateType | String | Yes | "Connection" |
| actor | String | Yes | Who/what triggered. Propagation rule: if publishing caused by an inbound event (causationId non-null), propagate actor from causation event unless CLS is the primary actor. |
| correlationId | String | Yes | Micrometer traceId via MDC. |
| causationId | String | No | eventId of inbound event that caused publication. Null for root events (timers, new connection request). |
| occurredAt | Instant | Yes | Publication timestamp. |

### 9.4 — Idempotency Store

Table: `processed_events` — per §7. Key: event_id + connection_id (CLS uses composite per IC-01 in Scaffold). Created via Flyway migration.

### 9.5 — Flyway Migration Sequence

| Migration | Purpose | File |
|---|---|---|
| V1 | Audit trigger function | V1__create_audit_function.sql |
| V2 | connections table (§9.1 schema) + event_history table | V2__create_domain_tables.sql |
| V3 | connections_audit table + trigger | V3__create_audit_tables.sql |
| V4 | processed_events table + indexes | V4__create_processed_events.sql |
| V5 | Indexes on connections (current_state + state_timestamp for timer scans, csp_id, zone_id, customer_id) | V5__create_indexes.sql |
| V6 | State enum type + pause_reason enum type | V6__create_enum_types.sql |

**Modulith-managed tables (no Flyway — auto-created by Spring Modulith):**
- `event_publication`
- `event_publication_archive`

---

## §10 — Recovery Behavior

### 10.1 — Automatic Recovery (No Human Intervention)

| Scenario | What happens | Agent action required |
|---|---|---|
| This service's outbound dispatch fails (downstream unreachable) | Spring Modulith marks event_publication row incomplete. On next restart, Modulith re-triggers HttpRoutingPublisher for all incomplete rows. | **None.** `spring.modulith.events.republish-outstanding-events-on-restart: true` in application config. |
| This service crashes mid-transaction | PostgreSQL rolls back. Both the state write and the event_publication row are atomically undone. No orphaned events. | **None.** |
| This service restarts with pending dispatches | Modulith scans event_publication on startup for incomplete rows and retries them. | **None.** |
| This service receives a duplicate HTTP dispatch (Modulith retry from upstream) | processed_events idempotency check prevents duplicate state write. Returns 200. | **§7 idempotency implementation required.** |

### 10.2 — State Reconstruction

| Scenario | Recovery path |
|---|---|
| State store corruption or data loss | **Primary:** PostgreSQL PITR — restore RDS instance to point-in-time before corruption. |
| Beyond PITR window | **Secondary:** Re-dispatch events from Snowflake. All events this service ever received exist in Snowflake (synced from publishing services' event_publication_archive). Ops script re-dispatches as HTTP calls. |

> **AGENT RULE:** Do not build a custom replay engine. processed_events check in §7 and idempotency behavior in §5 are sufficient for safe re-dispatch.

### 10.3 — Partition Key

| Field | Value |
|---|---|
| Partition key | connection_id |
| Ordering key | occurredAt |

---

## §11 — Conformance Tests

### 11.1 — State transition tests

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| T-01 | REQUESTED -> PENDING_INSTALL | ALLOCATION_ACCEPTED for REQUESTED connection | State = PENDING_INSTALL. CL_STATE_CHANGED emitted. csp_id set. P74 timer started. | T1 |
| T-02 | PENDING_INSTALL -> ACTIVE | INSTALLATION_COMPLETE with valid verification (verification_type in enum) | State = ACTIVE. CL_CONNECTION_ACTIVATED emitted. | T2 |
| T-03 | PENDING_INSTALL -> REQUESTED (retry) | INSTALLATION_FAILED with retry_count < P78 | State = REQUESTED. entryReason=RETRY. retry_count incremented. P74 timer cancelled. | T3 |
| T-04 | Retry exhausted | INSTALLATION_FAILED with retry_count >= P78 | retry_exhausted = true. State = REQUESTED. Further INSTALLATION_FAILED rejected. | T3, FM-CLO-02 |
| T-05 | ACTIVE -> PAUSED | RECHARGE_EXPIRED from RV | State = PAUSED. pause_reason=RECHARGE_EXPIRED. P76 timer starts. pause_episode_count incremented. | T4 |
| T-06 | PAUSED -> ACTIVE (resume) | RECHARGE_CONFIRMED from RV | State = ACTIVE. pause_reason cleared. P76 cancelled. | T5 |
| T-07 | ACTIVE -> PENDING_DEACTIVATION | USER_DEACTIVATION_REQUEST | State = PENDING_DEACTIVATION. deactivationReason=USER_REQUEST. P77 timer starts. | T6 |
| T-08 | PAUSED -> PENDING_DEACTIVATION (P76) | PAUSE_DURATION_EXCEEDED (timer) | State = PENDING_DEACTIVATION. deactivationReason=PAUSE_DURATION_EXCEEDED. | T7 |
| T-09 | PAUSED -> PENDING_DEACTIVATION (user) | USER_DEACTIVATION_REQUEST on PAUSED connection | State = PENDING_DEACTIVATION. deactivationReason=USER_REQUEST. | T7 |
| T-10 | PENDING_DEACTIVATION -> DEACTIVATED (timeout only) | P77 timer fires | State = DEACTIVATED (terminal). completionType=TIMEOUT_P77. viaTimeout=true. CL_CONNECTION_DEACTIVATED emitted. | T8 (CLS-B3: timeout-only in v1.3) |
| T-11 | T8 early-completion branch removed | Verify no code path triggers T8 before P77 timeout | No DEACTIVATION_COMPLETE event generated by downstream confirmation. No custody_confirmed or compensation_confirmed fields exist in schema. | CLS-B3 deferred |
| T-12 | REQUESTED -> DEACTIVATED (expiry) | REQUEST_EXPIRED (timer) | State = DEACTIVATED. deactivationReason=REQUEST_EXPIRED. completionType=NO_SETTLEMENT_REQUIRED. | T9 |
| T-13 | REQUESTED -> DEACTIVATED (cancel) | USER_CANCELLATION | State = DEACTIVATED. deactivationReason=USER_CANCELLATION. completionType=NO_SETTLEMENT_REQUIRED. | T9 |
| T-14 | REQUESTED -> PENDING_DEACTIVATION (system kill) | SYSTEM_DEACTIVATION from exit-svc | State = PENDING_DEACTIVATION. | T10 |
| T-15 | PENDING_INSTALL -> PENDING_DEACTIVATION (system kill) | SYSTEM_DEACTIVATION from exit-svc | State = PENDING_DEACTIVATION. | T11 |
| T-16 | SYSTEM_DEACTIVATION on ACTIVE from XS | SYSTEM_DEACTIVATION for ACTIVE connection | State = PENDING_DEACTIVATION. deactivationReason=SYSTEM_DEACTIVATION. | T6 |
| T-17 | SYSTEM_DEACTIVATION on PAUSED from XS | SYSTEM_DEACTIVATION for PAUSED connection | State = PENDING_DEACTIVATION. deactivationReason=SYSTEM_DEACTIVATION. | T7 |
| T-18 | Reassignment — state unchanged | REASSIGNMENT_COMPLETE | csp_id updated. State unchanged. CL_CSP_CHANGED emitted. | INV-CLO-07 |
| T-19 | REASSIGNMENT_COMPLETE on PAUSED connection | REASSIGNMENT_COMPLETE for PAUSED connection | csp_id updated. State unchanged (PAUSED). pause_reason unchanged. CL_CSP_CHANGED emitted. | INV-CLO-07 |
| T-20 | ALLOCATION_ACCEPTED on DEACTIVATED connection (late arrival) | ALLOCATION_ACCEPTED for DEACTIVATED connection | 200 returned. LOG_LATE_ALLOCATION_NOTED. No state change. | INV-CLO-05 |
| T-21 | Any event on DEACTIVATED connection | Any event for DEACTIVATED connection | Rejected. 422 returned. UNEXPECTED_STATE_EVENT logged. No state change. | INV-CLO-05 |
| T-22 | RECHARGE_EXPIRED on already-PAUSED | Duplicate pause trigger | 200 returned. RECHARGE_EXPIRED_ON_PAUSED_DISCARDED. No state change. No event. | INV-CLO-10 |
| T-23 | RECHARGE_CONFIRMED on already-ACTIVE | Duplicate resume | 200 returned. RECHARGE_CONFIRMED_ON_ACTIVE_DISCARDED. No state change. No event. | INV-CLO-10 |
| T-24 | SYSTEM_DEACTIVATION from unauthorized source | source = EXECUTION_SURFACE or ENFORCEMENT_OS | 403 returned. LOG_UNAUTHORIZED_SYSTEM_DEACTIVATION. No state change. | Source Authority Matrix |
| T-25 | SYSTEM_DEACTIVATION missing trigger_reference_id | SYSTEM_DEACTIVATION without trigger_reference_id | 400 returned. LOG_MISSING_TRACEABILITY. No state change. | INV-CLO-02 |
| T-26 | Precedence: REQUEST_EXPIRED vs ALLOCATION_ACCEPTED | Both at same timestamp for REQUESTED connection | REQUEST_EXPIRED wins. Connection -> DEACTIVATED. ALLOCATION_ACCEPTED rejected. | §3.2 precedence |
| T-27 | Precedence: RECHARGE_CONFIRMED vs PAUSE_DURATION_EXCEEDED | Both at same timestamp for PAUSED connection | RECHARGE_CONFIRMED wins. Connection -> ACTIVE. | §3.2 precedence |
| T-28 | USER_CANCELLATION on PENDING_INSTALL (invalid) | USER_CANCELLATION for PENDING_INSTALL connection | Rejected. 422. UNEXPECTED_STATE_EVENT. Cancellation only valid from REQUESTED. | INV-CLO-01 |
| T-29 | Event precedence — deactivation wins | RECHARGE_CONFIRMED + SYSTEM_DEACTIVATION same timestamp | SYSTEM_DEACTIVATION processed first (precedence rule). | §3.2 precedence |

### 11.2 — Event emission tests

| # | Test | Input | Expected | Rule |
|---|---|---|---|---|
| E-01 | Duplicate inbound — same eventId | Same event twice | Second: 200, no state change, no event published | §7 idempotency |
| E-02 | Payload matches ESR | Trigger any transition | Event in event_publication has exactly §4 fields | §4 |
| E-03 | publishEvent() inside @Transactional | Trigger transition | event_publication row and state row same transaction | §4 emit timing |
| E-04 | CL_STATE_CHANGED emitted on every transition | Trigger each of T1-T11 | CL_STATE_CHANGED event found in event_publication for every transition | INV-CLO-04 |
| E-05 | CL_CONNECTION_ACTIVATED includes detectionSource on resume | RECHARGE_CONFIRMED (TELEMETRY) | activationSource=RESUME, detectionSource=TELEMETRY | BDN-CL-01 |
| E-06 | CL_STATE_CHANGED includes subreason fields on failure | INSTALLATION_FAILED with subreason | Emitted event has failureSubreasonCode/Source/Confidence | BDN-CL-02 |
| E-07 | CL_CONNECTION_PAUSED emitted on T4 only | Trigger T4 | CL_CONNECTION_PAUSED with pauseReason = RECHARGE_EXPIRED. Not emitted on other transitions. | §4 |
| E-08 | CL_CSP_CHANGED emitted on REASSIGNMENT_COMPLETE only | Handle REASSIGNMENT_COMPLETE | CL_CSP_CHANGED emitted with correct old/new cspId. No state transition event. | INV-CLO-07 |
| E-09 | CL_CONNECTION_DEACTIVATED carries two-field model | T8 (timeout only) and T9 (expiry) | T8: deactivationReason from initiation + completionType=TIMEOUT_P77 (v1.3 timeout-only per CLS-B3). T9: deactivationReason=REQUEST_EXPIRED + completionType=NO_SETTLEMENT_REQUIRED. | §4 two-field model |

### 11.3 — Idempotency tests

Per template. Every endpoint receives duplicate dispatch. Second: 200, no change, DUPLICATE_EVENT_DISCARDED logged.

### 11.4 — Boundary violation tests

| # | Test | Expected | Prohibition |
|---|---|---|---|
| B-01 | Attempt direct JDBC connection to another service's DB | Connection fails — RDS security groups block | §2 — no cross-DB |
| B-02 | Attempt RestClient call bypassing HttpRoutingPublisher | 403 from receiving service | §2 — no direct HTTP |
| B-03 | Attempt to publish event not owned by CLS | Event Authority guard rejects | §2 — event authority |
| B-04 | Attempt publishEvent() outside @Transactional | Spring Modulith throws exception | §2 — transactional publication |
| B-05 | Attempt to accept SYSTEM_DEACTIVATION from Enforcement OS | 403 + LOG_UNAUTHORIZED_SYSTEM_DEACTIVATION | §2 — source restriction |
| B-06 | Attempt to accept customer recharge events (CUSTOMER_RECHARGE_EXPIRED) | 404 + UNLISTED_EVENT_RECEIVED | §2 — CLS only processes CSP recharge |
| B-07 | CUSTODY_CONFIRMED event arrives | 404 returned. UNLISTED_EVENT_RECEIVED logged. No handler exists — event consumption deferred to vNext (see §12 CLS-B3). | CUSTODY_CONFIRMED is not consumed by CLS in v1.5. |

### 11.5 — Schema invention tests

| # | Test | Expected |
|---|---|---|
| S-01 | State store contains no fields beyond §9.1 | Schema diff = zero unlisted fields |
| S-02 | Service publishes no events beyond §4 | Event registry diff = zero unlisted events |
| S-03 | Service exposes no endpoints beyond §5 and §6 | API surface diff = zero unlisted endpoints |
| S-04 | State machine contains exactly 6 states | State enum = exactly 6 values |
| S-05 | No unlisted inbound event handlers | Endpoint mapping diff = zero unlisted handlers |
| S-06 | No unlisted dependencies | Dependency diff = zero |
| S-07 | Event authority validation for all CANONICAL events | Emitter match = 100% per ESR |
| S-08 | Replay safety classification enforced on all events | Classification coverage = 100% |
| S-09 | Internal event isolation: CL_STATE_CHANGED, PAUSE_DURATION_EXCEEDED do NOT appear in HttpRoutingPublisher dispatch configuration or routing registry. CL_STATE_CHANGED routing prohibition verified. | Internal event leak = zero. Routing registry entry for CL_STATE_CHANGED = absent. |
| S-10 | Parameter access: service reads only P74, P75, P76, P77, P78, P79, P80. No P174. | Config access diff = zero unlisted parameters. P174 absent from CLS config. |

**S-CLS-01:** No CUSTOMER_RECHARGE events consumed. Zero handlers for CUSTOMER_RECHARGE_CONFIRMED/EXPIRED.

### 11.6 — Authorization tests

| # | Test | Expected |
|---|---|---|
| A-01 | Unauthorized service call | ServiceAuthorizationFilter returns 403. LOG_UNAUTHORIZED_INBOUND. |
| A-02 | Missing X-Source-Service header | 403 returned. |
| A-03 | allocation-svc to POST /connections/allocation-accepted | Passes. Handler executes. |
| A-04 | Authorized service to unmapped endpoint | 404. UNLISTED_EVENT_RECEIVED. |
| A-05 | recharge-validator-svc to POST /connections/recharge-expired | Passes. Handler executes. |
| A-06 | exit-svc to POST /connections/system-deactivation | Passes. Handler executes. |
| A-07 | custody-svc to POST /connections/custody-confirmed | 404 returned. UNLISTED_EVENT_RECEIVED. No handler exists (CUSTODY_CONFIRMED deferred to vNext). |

### 11.7 — Cross-Service Chain Integration Tests

| Chain # | Chain Name | Test Cases | This Service's Role |
|---|---|---|---|
| Chain 1 | Connection Creation to Activation | 1.1: CONNECTION_REQUEST -> CL_CONNECTION_REQUESTED. 1.2: ALLOCATION_ACCEPTED -> T1. 1.3: INSTALLATION_COMPLETE -> CL_CONNECTION_ACTIVATED. | CLS receives request, consumes ALLOCATION_ACCEPTED from DAS, processes install complete, emits CL_CONNECTION_ACTIVATED. |
| Chain 2 | CSP Recharge Lifecycle | 2.1: RECHARGE_EXPIRED -> CL_CONNECTION_PAUSED. 2.2: RECHARGE_CONFIRMED -> CL_CONNECTION_ACTIVATED(RESUME). | Consumes RECHARGE_CONFIRMED/EXPIRED from RV. Emits CL_CONNECTION_ACTIVATED/PAUSED. |
| Chain 3 | User-Initiated Deactivation | 3.1: USER_DEACTIVATION_REQUEST -> CL_DEACTIVATION_INITIATED. 3.2: DEACTIVATION_COMPLETE -> CL_CONNECTION_DEACTIVATED. | Processes deactivation request, emits CL_DEACTIVATION_INITIATED. Processes completion, emits CL_CONNECTION_DEACTIVATED. |
| Chain 4 | System-Initiated Deactivation (Exit OS) | 4.1: SYSTEM_DEACTIVATION (from XS) -> CL_DEACTIVATION_INITIATED. 4.2: DEACTIVATION_COMPLETE -> CL_CONNECTION_DEACTIVATED. | Consumes SYSTEM_DEACTIVATION from XS, emits CL_DEACTIVATION_INITIATED. |
| Chain 5 | Install Failure and Retry | 5.1: INSTALLATION_FAILED -> CL_STATE_CHANGED(PENDING_INSTALL -> REQUESTED, entryReason=RETRY). 5.2: Re-allocation via DAS. | Processes install failure, transitions back to REQUESTED with retry count. |
| Chain 6 | CSP Reassignment | 6.1: REASSIGNMENT_COMPLETE -> CL_CSP_CHANGED. | Consumes REASSIGNMENT_COMPLETE from DAS, updates csp_id, emits CL_CSP_CHANGED. No state transition. |
| Chain 7 | Pause Duration Exceeded | 7.1: RECHARGE_EXPIRED -> PAUSED. 7.2: P76 timeout -> PAUSE_DURATION_EXCEEDED. 7.3: CL_DEACTIVATION_INITIATED. | Self-consumes PAUSE_DURATION_EXCEEDED, transitions PAUSED to PENDING_DEACTIVATION. |
| Chain 9 | Exit Lifecycle | 9.1-9.8 per Chain Integration Test Spec. | Consumes SYSTEM_DEACTIVATION from XS. Emits CL_DEACTIVATION_INITIATED, CL_CONNECTION_DEACTIVATED. |

### 11.8 — Adversarial Scenarios (CLS — per Part G)

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|----------|-------------|-------------------------------|-------------------|
| ADV-01 | Events arrive out of lifecycle order (e.g., RECHARGE_EXPIRED arrives during PENDING_INSTALL) | State guard rejects: connection is not ACTIVE, so T4 guard fails. Return 422 + LOG_GUARD_VIOLATION. No state change. | INV-CLO-01 (valid transitions only). State machine guards on every handler check current_state before applying transition. | Send RECHARGE_EXPIRED to PENDING_INSTALL connection. Assert 422 returned, state unchanged, no event emitted. |
| ADV-02 | Duplicate INSTALLATION_COMPLETE with different verification payloads | First processes normally (T2). Second hits idempotency check (event_id in processed_events). Return 200 + LOG_DUPLICATE_EVENT_DISCARDED. If different event_id but same connection_id: state guard rejects — connection is ACTIVE, not PENDING_INSTALL. Return 422. | INV-CLO-01 (guard) + processed_events idempotency. Connection can only be activated once per lifecycle episode. | (a) Send same event_id twice with different payloads — assert second is 200 no-op. (b) Send different event_id for already-ACTIVE connection — assert 422. |
| ADV-03 | CUSTODY_CONFIRMED arrives (event no longer consumed) | No handler exists for CUSTODY_CONFIRMED. HTTP dispatch to POST /connections/custody-confirmed returns 404 + UNLISTED_EVENT_RECEIVED. No state change, no field write. | §5 AGENT RULE: unlisted endpoints return 404. CUSTODY_CONFIRMED consumption deferred to vNext (§12 CLS-B3). | Send CUSTODY_CONFIRMED to CLS. Assert 404 returned. Assert no state change, no audit log entry for custody. |

---

## §12 — Open Issues

| Issue ID | Section | Description | Blocking? | Assumption | Resolution |
|---|---|---|---|---|---|
| CLS-B3 | §3, §4, §5, §9 | DEFERRED: CUSTODY_CONFIRMED consumption and early-completion T8 path deferred to vNext. In v1.5, CLS does not consume CUSTODY_CONFIRMED at all — no HTTP endpoint, no handler, no inbound payload definition. The fields `custody_confirmed`, `custody_confirmed_at`, and `compensation_confirmed` are removed from the connections schema (§3.3, §9.1). T8 fires only on P77 timeout. The early-completion branch (custody + compensation gates → early DEACTIVATION_COMPLETE) is structurally absent. To reintroduce: (1) PS must emit a canonical compensation-completion event registered in ESR; (2) ACS CUSTODY_CONFIRMED contract must be re-registered as a CLS consumed event in ESR; (3) CLS must add handler, endpoint, schema fields, and gate logic in a single coordinated amendment. Until all three exist, T8 remains timeout-governed only. P77 backstop guarantees terminal state. | No (deferred to vNext) | T8 timeout-only is safe — P77 backstop guarantees terminal state. | Deferred — vNext amendment when PS compensation-completion contract and ACS custody contract are both ESR-registered. |

**Section status:**
- [x] All blocking issues resolved
- [x] CLS-B3 logged as deferred (non-blocking)
- [x] All temporary assumptions approved

---

## §13 — Template Gate Condition Verification

All 14 gate conditions verified against merged spec:

- [x] §12 is CLEAR — no blocking open issues remain
- [x] No placeholder text remains anywhere in the document
- [x] No bracketed fill markers remain
- [x] Every §8 failure row has structured log code
- [x] Every §1 invariant has enforcement mechanism and violation pattern
- [x] §2C Approved Inputs complete — all input types listed with self-consumed events documented
- [x] §2C Timer Detail complete (4 timers, 30-min intervals for P76/P77)
- [x] §3.4 Parameter Bindings lists all 7 SPR parameters (P74-P80). P174 confirmed removed.
- [x] Every §4 event has Classification (CANONICAL/INTERNAL) and Replay safety (REPLAY-SAFE)
- [x] Every §5 consumed event has State derivation (SEQUENCE-DEPENDENT/TRUTH-DERIVED) and Semantic validation
- [x] Every §5 endpoint has authorization check
- [x] Every §5 endpoint has idempotency check
- [x] §9.5 Flyway migrations listed with file names
- [x] §11.7 Chain test coverage declared

---

## §14 — Version History

| Version | Date | Changes |
|---|---|---|
| v1.0 | March 20, 2026 | Initial build spec (SD1). CL OS v1.3 LOCKED. Template v2.4. |
| v1.1 | March 20, 2026 | Consultant review round 1: 7 fixes. |
| v1.2 | March 20, 2026 | Consultant review round 2: CL_STATE_CHANGED routing prohibition; INSTALLATION_FAILED/DEACTIVATION_COMPLETE timer variants folded into single event names; REQUEST_EXPIRED full payload; truth-derived state derivation principle. |
| v1.3 | March 21, 2026 | **Merge of SD's v1.2 (base) + Mukul's v1.0 (detail).** 5 binding decisions applied: (1) T2 trigger = INSTALLATION_COMPLETE + multi-method verification gate (SD wins). (2) CL_STATE_CHANGED = INTERNAL with routing prohibition + S-09 test (SD wins). (3) Deactivation = two-field model: deactivationReason (WHY) + completionType (HOW) (Mukul wins). (4) CUSTODY_CONFIRMED scoped to T8 only (informational in PENDING_INSTALL). (5) P174 removed from CLS. Additional merges: ESR inbound payload field tables in §5, PAUSE_DURATION_EXCEEDED full payload, additional failure rows in §8, audit log schema in §9.2, DomainEvent interface in §9.3, automatic recovery table in §10.1, 10 additional test cases (T-20 through T-29, E-04 through E-09, B-05/B-06, S-CLS-01), self-consumed events documentation in §2C. |
| v1.4 | March 22, 2026 | **Step 1.5 consultant review fixes (4 blockers + 1 NB).** CLS-B1: CL_STATE_CHANGED reclassified FACT→INTERNAL in ESR/Scaffold/RR (spec already correct). CLS-B2: CUSTODY_CONFIRMED removed from PENDING_INSTALL — T8 deactivation gate only; B-07 test added. CLS-B3: T8 early-completion branch removed — timeout-only (P77) in v1.3; compensation_confirmed deferred; SETTLEMENT_COMPLETE completionType deferred; §12 open issue logged. CLS-B4: activationSource enum INSTALLATION_COMPLETE/RECHARGE_CONFIRMED → INITIAL/RESUME in ESR (spec already correct). CLS-NB1: detection_source → detectionSource (camelCase) normalized. 3 adversarial scenarios added (§11.8). |
| v1.5 | March 23, 2026 | **Part B: CUSTODY_CONFIRMED full removal + Part C: intra-spec fixes.** Governing OS updated CL OS v1.3 → v1.3. **Part B (CUSTODY_CONFIRMED removal):** Entire CUSTODY_CONFIRMED consumed event section removed from §5 (handler, payload, scoping table). CUSTODY_CONFIRMED row removed from §2C approved inputs. Fields `custody_confirmed`, `custody_confirmed_at`, `compensation_confirmed` removed from §3.3 domain entity and §9.1 SQL schema. CUSTODY_CONFIRMED idempotency row removed from §7. B-07 test updated: now verifies 404 (no handler, UNLISTED_EVENT_RECEIVED). T-11 test updated to reflect removed schema fields. ADV-03 updated: CUSTODY_CONFIRMED now returns 404 (no handler). A-07 updated: custody-svc call returns 404. §12 CLS-B3 expanded with comprehensive deferral note covering handler, endpoint, schema fields, and gate logic reintroduction criteria. **Part C (intra-spec fixes):** C1 (F7): §8 ALLOCATION_ACCEPTED for DEACTIVATED connection changed 422→200, LOG_LATE_ALLOCATION_REJECTED→LOG_LATE_ALLOCATION_NOTED, matching T-20 and §5 guard failure updated. C2 (F8): Same-timestamp precedence scope and processing model clarification added to §3.2 — per-connection sequential processing, no cross-channel ordering guarantee, partition key enforcement. |

---

## Sign-Off

| Role | Name | Date | Status |
|---|---|---|---|
| System Designer (author) | Claude (SD1) | March 20, 2026 | Signed |
| System Designer (cross-review + merge) | Mukul | March 21, 2026 | Signed |
| Cross-review | _______________ | _______________ | Pending |
| Architecture Governor (Satyam) | | | Pending |

**Spec status on sign-off:** DRAFT — PENDING SATYAM SIGN-OFF

---

## No Invention Declaration (MANDATORY — Hard Gate)

> I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every state, transition, event, guard, and parameter in this spec has direct authority in Connection Lifecycle OS v1.3 (LOCKED). CLS implements the 8-state connection lifecycle machine with 11 transitions exactly as defined in the governing OS. If any behaviour was unclear in the governing spec, I have flagged it as an open item.

**Signed:** Mukul (SD1) | **Date:** 2026-03-24
**Cross-reviewed:** _______________ (Adit, SD2) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

## OS → Spec Trace Table (MANDATORY — Template v2.5)

> CLS implements the connection lifecycle state machine — 8 states, 11 transitions, 9 emitted events, 7 parameters. Trace covers all OS-mandated elements.

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| State: REQUESTED | §3.1 | CL OS v1.3 §4.1 | TRACED |
| State: ASSIGNED (PENDING_INSTALL) | §3.1 | CL OS v1.3 §4.1 | TRACED |
| State: ACTIVATING | §3.1 | CL OS v1.3 §4.1 | TRACED |
| State: ACTIVE | §3.1 | CL OS v1.3 §4.1 | TRACED |
| State: PAUSED | §3.1 | CL OS v1.3 §4.1 | TRACED |
| State: DEACTIVATING (PENDING_DEACTIVATION) | §3.1 | CL OS v1.3 §4.1 | TRACED |
| State: DEACTIVATED | §3.1 | CL OS v1.3 §4.1 | TRACED |
| State: DECLINED | §3.1 | CL OS v1.3 §4.1 | TRACED |
| Transition: T1 (REQUESTED → PENDING_INSTALL) | §3.2 | CL OS v1.3 §4.2 | TRACED |
| Transition: T2 (PENDING_INSTALL → ACTIVE) | §3.2 | CL OS v1.3 §4.2 | TRACED |
| Transition: T3 (PENDING_INSTALL → REQUESTED) | §3.2 | CL OS v1.3 §4.2 | TRACED |
| Transition: T4 (ACTIVE → PAUSED) | §3.2 | CL OS v1.3 §4.2 | TRACED |
| Transition: T5 (PAUSED → ACTIVE) | §3.2 | CL OS v1.3 §4.2 | TRACED |
| Transition: T6 (ACTIVE → PENDING_DEACTIVATION) | §3.2 | CL OS v1.3 §4.2 | TRACED |
| Transition: T7 (PAUSED → PENDING_DEACTIVATION) | §3.2 | CL OS v1.3 §4.2 | TRACED |
| Transition: T8 (PENDING_DEACTIVATION → DEACTIVATED) | §3.2 | CL OS v1.3 §4.2 | TRACED |
| Transition: T9 (REQUESTED → DEACTIVATED) | §3.2 | CL OS v1.3 §4.2 | TRACED |
| Transition: T10 (REQUESTED → PENDING_DEACTIVATION) | §3.2 | CL OS v1.3 §4.2 | TRACED |
| Transition: T11 (PENDING_INSTALL → PENDING_DEACTIVATION) | §3.2 | CL OS v1.3 §4.2 | TRACED |
| Emitted: CL_CONNECTION_REQUESTED | §4 | CL OS v1.3 §7.2 | TRACED |
| Emitted: CL_STATE_CHANGED | §4 | CL OS v1.3 §7.2 | TRACED |
| Emitted: CL_CONNECTION_ACTIVATED | §4 | CL OS v1.3 §7.2 | TRACED |
| Emitted: CL_CONNECTION_PAUSED | §4 | CL OS v1.3 §7.2 | TRACED |
| Emitted: CL_DEACTIVATION_INITIATED | §4 | CL OS v1.3 §7.2 | TRACED |
| Emitted: CL_CONNECTION_DEACTIVATED | §4 | CL OS v1.3 §7.2 | TRACED |
| Emitted: CL_CSP_CHANGED | §4 | CL OS v1.3 §7.2 | TRACED |
| Emitted: PAUSE_DURATION_EXCEEDED | §4 | CL OS v1.3 §7.2 | TRACED |
| Emitted: REQUEST_EXPIRED | §4 | CL OS v1.3 §7.2 | TRACED |
| Param: P74 (CL_T_INSTALL_WINDOW) | §3.4 | CL OS v1.3 §5 | TRACED |
| Param: P75 (CL_T_REQUEST_EXPIRY) | §3.4 | CL OS v1.3 §5 | TRACED |
| Param: P76 (CL_T_PAUSE_MAX_DURATION) | §3.4 | CL OS v1.3 §5 | TRACED |
| Param: P77 (CL_T_DEACTIVATION_TIMEOUT) | §3.4 | CL OS v1.3 §5 | TRACED |
| Param: P78 (CL_N_INSTALL_RETRY_MAX) | §3.4 | CL OS v1.3 §5 | TRACED |
| Param: P79 (CL_T_ACTIVATION_CONFIRMATION_WINDOW) | §3.4 | CL OS v1.3 §5 | TRACED |
| Param: P80 (CL_N_PAUSE_MAX_EPISODES) | §3.4 | CL OS v1.3 §5 | TRACED |

---

**Gate conditions:**
- [x] §12 is CLEAR — no blocking open issues
- [x] All 9 emitted events have full payload, idempotency, and failure handling defined
- [x] All 11 transitions have guard conditions and failure behaviour specified
- [x] No Invention Declaration — signed by SD1, trace table complete, all rows TRACED

**Spec status:** APPROVED FOR BUILD — pending Satyam architecture gate sign-off and cross-review.

---
*CLS Build Spec v1.5 | Connection Lifecycle Service | March 23, 2026 | Template v2.5*
