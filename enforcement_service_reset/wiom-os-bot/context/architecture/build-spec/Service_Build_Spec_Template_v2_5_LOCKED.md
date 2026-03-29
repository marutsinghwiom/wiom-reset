# Service Build Spec
**Version:** [ v0.1 draft → v1.0 when approved ]
**Status:** [ DRAFT / REVIEWED / APPROVED FOR BUILD ]
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | [ e.g. Connection Lifecycle Service (CLS) ] |
| OS document + version | [ e.g. Connection Lifecycle OS v1.1 ] |
| Backend Architecture version | [ Backend Architecture v2.0 ] |
| ESR version | [ e.g. ESR v2.5 ] |
| SPR version | [ e.g. SPR v1.6 ] |
| Wave | [ Wave 1 / Wave 2 ] |
| System designer | [ SD1 / SD2 ] |
| Open issue IDs referenced | [ e.g. OI-ENG-01 — or NONE ] |
| Approved by (architecture gate) | [ Satyam — sign-off date ] |

> **BUILD SEQUENCING:** Services must be implemented in dependency order defined in Per-Service Build Spec Input Checklists and SD-Led Build Execution Model. A service's build spec may only be approved for build when all services it consumes events from either (a) have an approved build spec, or (b) have a locked OS + ESR contract that defines the event payload. This prevents building against assumed payloads.

> **AGENT RULE:** This spec is the sole input to code generation for this service. The agent must not read OS documents, ESR, or architecture documents directly. If this spec is incomplete, the agent must stop and flag — not invent behavior to fill the gap.

---

## §0 — Single Responsibility Statement

> **SD NOTE:** Write this first, before opening the OS doc. If you cannot state the responsibility in one paragraph without caveats, stop. Discuss scope at the architecture gate before continuing.

**This service is responsible for:**
[ One paragraph. State the single domain this service owns, the state it manages, and the events it produces. ]

**This service is NOT responsible for:**
[ Explicitly state what adjacent domains this service does not own. ]

> **AGENT RULE:** The paragraph above is the bounding box for this service. The agent must not implement behavior outside this description. If a scenario requires behavior outside this description, flag it — do not expand scope.

---

## §1 — Invariant Checklist

> **SD NOTE:** Copy every INV-XX rule from the OS document that this service must uphold. For each one: specify enforcement mechanism AND violation handling. An invariant without an enforcement mechanism is not enforced.

> **AGENT RULE:** Every invariant below must be implemented as a named guard function. Invariants are not comments. Each one is a runtime check. Violation handling is not uniform — follow the exact pattern specified per invariant row.

| Invariant ID | Rule (exact from OS doc) | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| [ e.g. INV-CLS-01 ] | [ Copy exact invariant text ] | [ e.g. guardValidStateTransition() ] | [ e.g. Called before every state write. Throws typed error if condition not met. ] | [ Choose one: (A) reject locally — no event emitted, typed error returned. (B) publish domain failure event + reject. (C) ops alert + reject. Specify which. ] |
| | | | | |

> **NOTE on violation patterns:** Not every invariant violation publishes a domain event. Some reject locally with a typed error. Some publish an explicit failure event. Some trigger an ops alert. The agent must follow the exact pattern in the Violation handling column — never default to a single universal pattern.

---

## §2 — Boundary Prohibitions

> **SD NOTE:** Hard list of what this service must never do. Derive from OS boundary rules, three-layer separation, and Backend Architecture v2.0.

> **AGENT RULE:** Every item below is a hard constraint. If generating code that would violate any prohibition, stop and flag. Do not find a workaround.

| This service must NEVER: | Architectural reason |
|---|---|
| Read directly from another service's database | Each service owns a dedicated PostgreSQL instance. RDS security groups enforce network-level isolation. Cross-database reads are architecturally prohibited. |
| Make direct RestClient / HTTP calls to adjacent services bypassing HttpRoutingPublisher | All cross-service event dispatch goes through HttpRoutingPublisher. Direct HTTP calls bypass Permit.io authorization, bypass the routing registry, and create hidden coupling. |
| Emit an event it does not own per ESR Event Authority Registry | Event authority is fixed — every event has exactly one authoritative emitter. |
| Call publishEvent() outside of a @Transactional method | Spring Modulith guarantees atomicity of state write + event_publication row only when inside a @Transactional boundary. Publishing outside breaks the outbox guarantee. |
| Write to another service's state store | Domain ownership is absolute. Each service's database is exclusively accessible to that service. |
| [ Add service-specific prohibition ] | |

---

## §2B — Dependency Declaration

> **SD NOTE:** List the exact and complete set of allowed dependencies. The agent must not introduce any dependency not listed here.

**This service is allowed to depend on:**

| Dependency | Type | Purpose |
|---|---|---|
| Spring ApplicationEventPublisher | Infrastructure | Publish domain events within @Transactional method. Spring Modulith intercepts and persists to event_publication in same transaction. |
| HttpRoutingPublisher (shared library) | Infrastructure | Cross-service event dispatch. Reads routing rules from Redis registry. Checks Permit.io authorization. Makes HTTP calls to target services. Business code does not call this directly — it is triggered by Spring Modulith after commit. |
| ServiceAuthorizationFilter (shared library) | Infrastructure | Inbound request authorization. Every incoming HTTP request is verified against Permit.io PDP before the controller handles it. |
| Own PostgreSQL instance (own only) | Infrastructure | Read/write own state store, event_publication table, event_publication_archive table, processed_events table. No other service's database. |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. This service does not write to Redis. |
| AWS Glue Schema Registry | Infrastructure | HttpRoutingPublisher validates event payloads at runtime before dispatch. Validation is automatic — business code does not call Glue directly. |
| Permit.io PDP (local sidecar) | Infrastructure | ServiceAuthorizationFilter makes sub-millisecond authorization checks against local PDP. No external network call on hot path. |
| [ Clock / scheduler ] | Infrastructure | Only if explicitly required for timeout triggers — specify use. |
| [ Any other ] | | |

**This service must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Other service PostgreSQL instances (direct connection) | Architectural prohibition — enforced by RDS security groups |
| RestClient / WebClient called directly (bypassing HttpRoutingPublisher) | Must go via HttpRoutingPublisher for routing registry + Permit.io enforcement |
| Kafka / EventBridge / any message bus | Architecture has eliminated the message bus. Spring Modulith outbox + HTTP replaces it entirely. |
| [ Any service-specific prohibition ] | |

> **AGENT RULE:** If the generated code introduces a dependency not in the allowed list above, stop and flag. Do not resolve missing data by reaching outside the allowed dependency boundary.

---

## §2C — Approved Inputs

> **SD NOTE:** Explicit complete list of everything that is allowed to trigger this service. Anything not listed is forbidden.

> **AGENT RULE:** This service may ONLY be triggered by inputs listed below. No background jobs, no polling loops, no timers, no internal schedulers unless explicitly listed. If a scenario seems to require an unlisted input type, flag it.

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP command (external) | [ e.g. POST /connections ] | [ External caller via API Gateway ] | Authenticated via JWT/OAuth. API Gateway enforces role-based access. |
| HTTP event dispatch (internal) | [ e.g. POST /[endpoint] — e.g. /connections/recharge-confirmed ] | [ Source service via HttpRoutingPublisher + routing registry ] | Caller verified by ServiceAuthorizationFilter via Permit.io. |
| HTTP event dispatch (internal) | [ e.g. POST /[endpoint] ] | [ Source service ] | |
| Scheduled job | [ NONE / specify if any ] | | Must be explicitly approved. |
| Timer / timeout | [ NONE / specify if any ] | | Timer fires → service publishes timeout domain event via ApplicationEventPublisher within @Transactional. Must be explicitly approved. |
| Internal background process | [ NONE / specify if any ] | | Must be explicitly approved. |

**Timer / Scheduler Detail (complete only if timers listed above):**

> **SD NOTE:** If this service has timers or scheduled jobs, specify each one completely. Timers are a common source of duplicate events and race conditions. Each timer must have: what triggers it, how often it fires, what event it emits, and how idempotency is enforced.

> **AGENT RULE:** Timers must be implemented using Spring's `@Scheduled` annotation or a dedicated scheduler bean. Timer-fired events follow the same publication path as all other events: `publishEvent()` inside `@Transactional`. Timer handlers must be idempotent — the same timer may fire multiple times for the same entity (e.g., after service restart). Use the processed_events table with a composite idempotency key: `entity_id + timer_type + expected_fire_window`. Timer handlers must be safe against both **duplicate firing** (same timer fires twice) and **late firing** (timer fires after state already changed by another event). Guard conditions must check current entity state before emitting events — if the entity has already transitioned out of the timer-relevant state, the timer is a no-op (log TIMER_STALE_SKIP, no event emitted). This is not a failure — it is normal concurrent behavior.

| Timer name | Trigger condition | Interval / schedule | Event emitted on fire | Idempotency key | Guard (skip if) |
|---|---|---|---|---|---|
| [ e.g. request_expiry_check ] | [ e.g. Connection in REQUESTED state beyond P74 hours ] | [ e.g. Every 5 minutes, scan eligible entities ] | [ e.g. REQUEST_EXPIRED ] | [ e.g. connection_id + REQUEST_EXPIRY + date ] | [ e.g. Skip if connection no longer in REQUESTED state ] |
| | | | | | |
| Spring Modulith retry | Re-dispatches previously emitted events that were not successfully delivered (event_publication rows with completion_date = NULL) | Modulith automatic | Not a new input type — Modulith re-delivers existing events on service restart. No new event is created. Handlers must be idempotent because any prior event may be re-delivered. Handled by `republish-outstanding-events-on-restart: true`. |

---

## §3 — State Model

> **AGENT RULE:** Implement exactly these states with exactly these names. No states may be added, merged, renamed, or implied. If a scenario does not fit these states, flag it.

### 3.1 — States

| State name (exact) | Meaning in plain English | Terminal state? |
|---|---|---|
| [ e.g. REQUESTED ] | [ Plain English ] | [ Yes / No ] |
| | | |

### 3.2 — Allowed Transitions

> **SD NOTE:** Every valid transition is listed. Anything not listed is implicitly forbidden. The agent must reject unlisted transitions — not silently ignore them.

| From state | To state | Trigger event / command | Guard condition | Guard failure behavior |
|---|---|---|---|---|
| | | | | |

### 3.3 — State Store Schema

> **AGENT RULE:** These are the exact fields in the state store. Do not add fields. If additional data is needed, flag it — adding fields is an architecture decision.

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| | | | | |

### 3.4 — Parameter Bindings

> **SD NOTE:** List every SPR parameter this service reads. For each: which section uses it, what type, what default. Parameters govern guard conditions, thresholds, timers, and behavioral tuning. The agent must not hardcode any value that is governed by SPR.

> **AGENT RULE:** Every parameter below must be loaded from configuration (application.yml / config service). Never hardcode SPR-governed values. If a parameter has default = TBD, implement as a named constant with a clear name (e.g., `CL_REQUEST_EXPIRY_HOURS`) and log a WARN at startup: `"Parameter {name} using placeholder value — calibration required before production."` The service must start and function with TBD defaults (use a safe conservative value as placeholder), but the warning ensures calibration is not forgotten. **Conservative default rule:** All TBD parameters must use fallback values that do not create irreversible consequences. Specifically: do not trigger exits, do not trigger penalties, do not block service, do not trigger financial actions. When in doubt, the fallback should be the most permissive safe value (e.g., longest timeout, highest threshold, widest window).

| P-number | Name | Type | Default | Owner (OS) | Used in (spec section) | Description |
|---|---|---|---|---|---|---|
| [ e.g. P74 ] | [ e.g. CL_REQUEST_EXPIRY_HOURS ] | [ Integer ] | [ TBD ] | [ CL OS ] | [ §3.2 T9 guard ] | [ What this parameter controls ] |
| | | | | | | |

**External reads (parameters owned by other OSes but consumed by this service):**

| P-number | Name | Owner (OS) | Used in (spec section) | How consumed |
|---|---|---|---|---|
| [ e.g. P135 ] | [ e.g. EX_ZONE_INACTIVE_PERSISTENCE ] | [ Capacity OS ] | [ §5 event guard ] | [ Read from event payload / config lookup ] |
| | | | | |

> **SD NOTE:** Distinguish owned vs external-read parameters. Owned parameters: this service's OS defines them, this service loads them from config. External-read parameters: another OS owns them, this service receives them via event payloads or config service. The service must not write to or override external parameters.

---

## §4 — Event Emission Rules

> **AGENT RULE:** Publish exactly these domain events with exactly these fields via Spring ApplicationEventPublisher inside a @Transactional method. No additional events. No additional fields. New events require ESR registration — flag, do not create.

> **CANONICAL vs INTERNAL:** Events are classified as **CANONICAL** (ESR-registered, cross-service, dispatched via HttpRoutingPublisher) or **INTERNAL** (service-only, consumed within this service's own process, never dispatched externally). Internal events must NOT be published via HttpRoutingPublisher. Internal events do NOT appear in ESR. If an event needs to cross a service boundary, it must be CANONICAL. INTERNAL events may still use `publishEvent()` for in-process decoupling, but must never be routed through HttpRoutingPublisher or appear in routing-registry configuration. Each event below is marked with its classification.

**How emission works in this architecture:**

> HTTP dispatch replaces the message bus transport but remains event-driven and asynchronous relative to the originating transaction. The originating service does not wait for downstream services to process the event before returning. HttpRoutingPublisher dispatches after the transaction commits — the caller's @Transactional method is already complete.

1. Business code calls `events.publishEvent(new SomeEventHappened(...))` inside `@Transactional`.
2. Spring Modulith persists the event in `event_publication` in the **same database transaction** as the state write. They commit or roll back together.
3. After the transaction commits, Spring Modulith triggers HttpRoutingPublisher automatically.
4. HttpRoutingPublisher validates the payload against AWS Glue Schema Registry, checks Permit.io authorization, and dispatches HTTP calls to target services per the routing registry.
5. Business code has zero awareness of steps 3–4.

*Repeat this block for every event this service publishes.*

---

### Event: [ EVENT_NAME ]

| Field | Value |
|---|---|
| Classification | [ **CANONICAL** (ESR-registered, cross-service) / **INTERNAL** (service-only, no HttpRoutingPublisher dispatch) ] |
| Replay safety | [ **REPLAY-SAFE** (re-processing produces same state, no external side effects) / **SIDE-EFFECT-SENSITIVE** (triggers external calls — payment, notification, device command). Side-effect-sensitive events must guard external calls with idempotency keys in the external system. ] |
| Authorised emitter | This service — confirmed against ESR Event Authority Registry |
| Java record name | [ e.g. ConnectionActivated ] |
| Trigger condition | [ Exact state transition that causes publication ] |
| Idempotency key | [ Must be specified explicitly — e.g. connection_id + occurred_at ] |
| Emit timing | [ **Choose exactly one:** TRANSACTIONAL (publishEvent() called inside @Transactional — guaranteed atomic with state write, dispatched after commit by Modulith) or COMPENSATING (published to reverse a prior fact — also transactional, but note in §8 which failure scenario triggers it). If left blank this spec is incomplete. ] |
| Routing targets (assertion) | [ List expected consumer services — e.g. "earnings-svc, notification-svc". These are architectural assertions. The routing registry implements them. A mismatch between this list and the actual routing registry configuration must be treated as a deployment error, not an acceptable divergence. The routing registry determines dispatch targets only — event schemas and authoritative emitters remain governed by the ESR Event Authority Registry. ] |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by this service at publication time |
| aggregateType | String | Yes | [ e.g. "Connection" — the domain aggregate category ] |
| [ domain field ] | | | |
| actor | String | Yes | From MDC — who/what triggered this (user ID, system name, scheduler) |
| correlationId | String | Yes | From MDC — Micrometer traceId propagated automatically |
| causationId | String | No | From MDC — X-Causation-Event-Id header if this is a downstream reaction |
| occurredAt | Instant | Yes | Publication timestamp |

**Event ordering rule:**

> Downstream handlers must enforce ordering per the partition key defined in §10.3. Events for the same partition key must be processed in commit order. If an event arrives out of order relative to the handler's current known state — for example, a RECHARGE_CONFIRMED arriving for a connection that is not in PAUSED state — the handler must reject with UNEXPECTED_STATE_EVENT and return 422. Do not assume perfect ordering from the routing layer. HTTP dispatch plus Modulith retries mean the same event may arrive multiple times and out-of-sequence deliveries are possible across partition boundaries.

**State derivation rule:**

> **SD NOTE:** Some services derive state from current truth (store + external signals) rather than strict event sequence. Mark which pattern this service uses per consumed event.
>
> - **SEQUENCE-DEPENDENT:** Handler requires the entity to be in a specific state before processing. Out-of-order → reject (422). Example: CLS requires PAUSED before processing RECHARGE_CONFIRMED.
> - **TRUTH-DERIVED:** Handler recomputes state from current store + incoming event, regardless of arrival order. Out-of-order is not a failure — the handler resolves from current truth. Example: CAEO resolves access state from current CL truth + current entitlement truth, not from event sequence.
>
> **AGENT RULE:** For TRUTH-DERIVED events, do NOT reject on unexpected current state. Instead, recompute the resolved state from current truth and apply. Guard failure for TRUTH-DERIVED events applies only when semantic validation fails (e.g., entity not found, field value out of valid range), not when current state differs from the event's implied predecessor state. For SEQUENCE-DEPENDENT events, reject with 422 + UNEXPECTED_STATE_EVENT if current state doesn't match guard.

**Validation failures — publication must be rejected if:**
- [ e.g. connection_id absent → reject with ERR_INVALID_PAYLOAD ]
- [ e.g. amount ≤ 0 → reject ]

---

## §5 — Event Consumption Rules

> **SD NOTE:** In this architecture, "consuming an event" means: another service's HttpRoutingPublisher dispatches an HTTP POST to this service's endpoint. The ServiceAuthorizationFilter verifies the caller before the controller handles it.

> **AGENT RULE:** Implement an HTTP endpoint for every event listed. ServiceAuthorizationFilter handles authorization automatically. For HTTP calls received that do not map to a listed endpoint: return 404. Do not silently process unlisted inbound events. Log UNLISTED_EVENT_RECEIVED with caller, endpoint, and payload summary. Silent acceptance of unlisted events is not acceptable — architectural drift must remain visible.

*Repeat this block for every event this service handles.*

---

### Consumed event: [ EVENT_NAME ]

| Field | Value |
|---|---|
| Published by | [ Which service ] |
| HTTP endpoint | [ e.g. POST /connections/recharge-confirmed ] |
| State derivation | [ **SEQUENCE-DEPENDENT** (requires specific current state) / **TRUTH-DERIVED** (recomputes from current truth) — per §4 state derivation rule ] |
| Authorization | ServiceAuthorizationFilter verifies caller is [ source service ] via Permit.io. Unauthorized caller → 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | [ Beyond schema: what domain-level checks must pass before acting? e.g., "connection_id must exist in state store", "zone_id must match connection's zone", "amount must be > 0 and ≤ MAX_SETTLEMENT". Schema validation catches structural errors; semantic validation catches business-logic errors. ] |
| Action on receipt | [ Exact state transition or action ] |
| Guard condition | [ Condition that must be true for action to proceed ] |
| Guard failure behavior | [ Exact behavior — e.g. return 400 + log UNEXPECTED_STATE_EVENT. Do NOT invent a resolution. ] |
| Idempotency check | processed_events check using [ idempotency key ] before any state write. Duplicate → return 200 (idempotent success) + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in the publishing service retries this dispatch automatically on restart if this endpoint returns a non-2xx response or is unreachable. This service must be idempotent because the same event may arrive more than once. |

---

## §6 — Command Interface

> **AGENT RULE:** Implement only the commands listed. No additional endpoints. If a caller needs something not listed, flag it — do not build it.

| Command name | HTTP method + path | Caller | Input fields + types | Validation rules | Output / events published |
|---|---|---|---|---|---|
| | | | | | |

---

## §7 — Idempotency Rules

> **AGENT RULE:** Idempotency must protect all three of the following — not just state writes:
> 1. **State writes** — no duplicate state transitions
> 2. **Event publications** — no duplicate domain events published
> 3. **External side effects** — no duplicate notifications, payments, or external API calls
>
> This service will receive duplicate HTTP dispatch calls. Spring Modulith in the publishing service retries incomplete events on restart. Every endpoint must be idempotent.
>
> **Composite keys:** For operations that affect multiple domain aggregates (e.g., connection_id + billing_cycle), the idempotency key must be a composite key including all identifiers that make the operation unique. Using only event_id is insufficient when the same event can legitimately trigger multiple distinct operations on different aggregates.

| Operation | Idempotency key | Deduplication mechanism | Behavior on duplicate |
|---|---|---|---|
| [ e.g. Handle ConnectionActivated ] | [ e.g. event.eventId ] | Check processed_events table before state write | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. No event published. |
| [ e.g. Publish EarningsCalculated ] | [ e.g. connection_id + calculation_cycle ] | Check processed_events table before publishEvent() | Silently skip publication. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| | | | |

**Processed events table schema:**

| Field | Type | Purpose |
|---|---|---|
| event_id | UUID | Primary dedup key — Spring Modulith eventId |
| idempotency_key | String | Business-level dedup key (composite where needed) |
| handler_name | String | Which handler processed this event |
| processed_at | ISO-8601 UTC | Audit trail |

---

## §8 — Failure Handling

> **SD NOTE:** Classify every failure before filling in the row. Three failure types:
> - **Domain failure** — business rule violation. May publish a domain event if architecture specifies one.
> - **Validation failure** — invalid input or payload. Return typed error code. Do NOT publish a domain event.
> - **Infrastructure failure** — Spring Modulith handles retry automatically for dispatch failures. Log and alert for persistent failures.

> **AGENT RULE:** Every failure path below must be implemented explicitly. "Log and continue" is not valid. Every failure produces either a state change + event publication, an HTTP error response, or an ops alert — as specified per row.

> **NOTE on dispatch failures:** If this service's HttpRoutingPublisher cannot reach a downstream service, Spring Modulith automatically marks the event as incomplete and retries on next restart. This service does not need to implement retry logic for outbound dispatch. The infrastructure handles it.

| Failure scenario | Failure type | State after failure | Event published (or NONE) | HTTP response code | Structured log code | Recovery path |
|---|---|---|---|---|---|---|
| [ e.g. Guard condition fails on state transition ] | Domain | State unchanged | [ NONE / or domain failure event ] | 422 | [ e.g. LOG_GUARD_VIOLATION ] | Caller must correct and retry |
| [ e.g. Duplicate inbound event (same idempotency key) ] | Validation | State unchanged | NONE | 200 (idempotent) | DUPLICATE_EVENT_DISCARDED | None needed |
| [ e.g. Invalid payload — required field missing ] | Validation | State unchanged | NONE | 400 | LOG_PAYLOAD_INVALID | Caller corrects payload |
| [ e.g. Unauthorized inbound call ] | Infrastructure | State unchanged | NONE | 403 | LOG_UNAUTHORIZED_INBOUND | Ops alert — routing registry misconfiguration |
| [ e.g. Outbound dispatch to downstream service fails ] | Infrastructure | State written. Event published. event_publication row incomplete. | Event published and persisted. | N/A — Modulith retries automatically | LOG_DISPATCH_INCOMPLETE | Automatic: Modulith retries on restart. Alert fires if stuck beyond threshold. |
| [ e.g. State write fails (DB error) ] | Infrastructure | State unchanged. Transaction rolls back. event_publication row also rolled back (same @Transactional). | NONE — transaction rolled back atomically | 500 | LOG_STATE_WRITE_FAILED | Caller retries. No orphaned events. |
| | | | | | | |

---

## §9 — Persistence Model

> **AGENT RULE:** This service owns three distinct storage concerns. Never merge them. Each has a different mutability guarantee.

### 9.1 — State Store (mutable — owned by this service)

The domain state table. Written by this service only. Read by this service's own projections and API layer.

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| | | | | |

**Row-level audit trigger:** [ Yes / No — per audit classification in Backend Architecture v2.0 §4.2. State machine root entities require audit triggers. ]

### 9.2 — Event Publication (Spring Modulith managed)

Spring Modulith automatically creates and manages two tables. Do not create custom DDL for these.

| Table | Purpose | Managed by |
|---|---|---|
| `event_publication` | Active outbox. Rows are INSERT on publishEvent(), marked complete after HttpRoutingPublisher dispatches successfully. Incomplete rows retried on restart. | Spring Modulith — auto-created |
| `event_publication_archive` | Completed events preserved for Fivetran CDC sync to Snowflake. Rows purged after configurable retention (default 7 days) once Snowflake sync confirmed. | Spring Modulith + scheduled cleanup job |

**Event payload envelope — all domain events carry these six fields (enforced by DomainEvent interface):**

| Field | Type | Required | Description |
|---|---|---|---|
| eventId | String (UUID) | Yes | Unique event identifier. Idempotency anchor for downstream services. |
| aggregateType | String | Yes | Domain aggregate category (e.g. "Connection", "CSP"). |
| actor | String | Yes | Who/what triggered this change — user ID, service name, or "scheduler". **Propagation rule:** If this service is publishing an event *caused by* an inbound event (i.e. causationId is non-null), the actor field must be propagated unchanged from the causation event unless this service is itself the primary actor. Example: if Quality Service triggers an earnings recalculation, the actor on the EarningsAdjusted event should be "quality-svc" (propagated), not "earnings-svc". This preserves the audit chain back to the originating human or system action. If this service initiates an action independently (e.g. a scheduled job), it sets actor to its own service name or "scheduler". |
| correlationId | String | Yes | Micrometer traceId — propagated automatically via MDC. Links all events in the same workflow. |
| causationId | String | No | eventId of the inbound event that caused this publication. Null if this is a root event. Propagated from X-Causation-Event-Id HTTP header. |
| occurredAt | Instant | Yes | Publication timestamp. |

### 9.3 — Idempotency Store

`processed_events` table — see §7. Created via Flyway migration. Managed by this service.

### 9.4 — Flyway Migration Sequence

> **SD NOTE:** Every service follows the canonical migration sequence from Scaffold Appendix A. Service-specific tables are added in V6+. List the exact migrations for this service.

> **AGENT RULE:** Migrations must be numbered sequentially. V1–V5 follow the canonical pattern (audit function, domain tables, audit tables, processed_events, indexes). V6+ are service-specific. Do not skip numbers. Do not reorder. Flyway enforces migration order — out-of-order will fail deployment.

| Migration | Purpose | SQL file name |
|---|---|---|
| V1 | Audit trigger function (shared) | V1__create_audit_function.sql |
| V2 | Domain tables (from §9.1 state store schema) | V2__create_domain_tables.sql |
| V3 | Audit tables + triggers (for audited tables in §9.1) | V3__create_audit_tables.sql |
| V4 | processed_events table + indexes | V4__create_processed_events.sql |
| V5 | Indexes on domain tables | V5__create_indexes.sql |
| [ V6+ ] | [ Service-specific — e.g. enum types, lookup tables, seed data ] | [ V6__description.sql ] |

**Modulith-managed tables (no Flyway — auto-created by Spring Modulith):**
- `event_publication`
- `event_publication_archive`

---

## §10 — Recovery Behavior

> **Note:** This architecture does not require a custom replay engine per service. Spring Modulith handles automatic retry. Full state reconstruction uses PostgreSQL PITR (primary) or Snowflake event replay (secondary, ops runbook). The agent does not need to build a replay engine.

### 10.1 — Automatic Recovery (No Human Intervention)

| Scenario | What happens | Agent action required |
|---|---|---|
| This service's outbound dispatch fails (downstream unreachable) | Spring Modulith marks event_publication row incomplete. On next service restart (or scheduled resubmission), Modulith re-triggers HttpRoutingPublisher for all incomplete rows. | **None.** `spring.modulith.events.republish-outstanding-events-on-restart: true` in application config. |
| This service crashes mid-transaction | PostgreSQL rolls back. Both the state write and the event_publication row are atomically undone. No orphaned events. | **None.** |
| This service restarts with pending dispatches | Modulith scans event_publication on startup for incomplete rows and retries them. | **None.** |
| This service receives a duplicate HTTP dispatch (Modulith retry from upstream) | processed_events idempotency check prevents duplicate state write. Returns 200. | **§7 idempotency implementation required.** |

### 10.2 — State Reconstruction (Ops Runbook — Not Automated Code)

| Scenario | Recovery path |
|---|---|
| State store corruption or data loss | **Primary:** PostgreSQL PITR — restore RDS instance to point-in-time before corruption. This is the standard path. |
| Beyond PITR window | **Secondary:** Re-dispatch events from Snowflake. All events this service ever received exist in Snowflake (synced from publishing services' event_publication_archive). Ops script reads and re-dispatches as HTTP calls to this service's endpoints. |

> **AGENT RULE:** Do not build a custom replay engine. Do not build event log reconstruction logic. The processed_events check in §7 and the idempotency behavior in §5 are sufficient for safe re-dispatch. Recovery beyond that is an ops concern.

### 10.3 — Partition Key (for Snowflake ordering and ops replay)

| Field | Value |
|---|---|
| Partition key | [ e.g. connection_id — the entity whose state must never have concurrent conflicting writes ] |
| Ordering key within partition | [ e.g. occurredAt — events for the same partition key are ordered by this field in Snowflake ] |

> **SD NOTE:** The partition key defines which entity's events must be processed in order. This is used by the Snowflake audit view and by any manual replay runbook. It does not require code in this service — state is already ordered by database transaction sequence.

---

## §11 — Conformance Test Specification

> **SD NOTE:** These tests are written by the system designer, not by engineering. Engineering runs them. If engineering writes the tests, they test the implementation — not the architectural intent. These tests must be complete before this spec is handed to engineering.

> **AGENT RULE:** All tests below must pass before this spec is considered implemented. A failing test is a spec violation — flag to system designer, not engineering.

### 11.1 — State machine tests

One test per transition row in §3.2. Each test: set up initial state, send triggering HTTP call or event, assert exact expected state + exact events published + no extra events published.

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-01 | [ e.g. POST /connections/recharge-confirmed while connection is ACTIVE ] | [ exact HTTP request ] | [ e.g. State unchanged. UNEXPECTED_STATE_EVENT logged. 422 returned. ] | [ e.g. INV-CLS-01 ] |
| T-02 | | | | |

### 11.2 — Event emission tests

| # | Test description | Input | Expected result | Rule tested |
|---|---|---|---|---|
| E-01 | Duplicate inbound event — same eventId sent twice | POST to endpoint with same event payload twice | Second call: 200 returned, no state change, no event published, DUPLICATE_EVENT_DISCARDED logged | §7 idempotency |
| E-02 | Published event payload matches ESR schema exactly | Trigger a state transition | Event payload in event_publication contains exactly the fields in §4. No extra fields. No missing required fields. | §4 emission rules |
| E-03 | publishEvent() called inside @Transactional — event_publication row exists atomically with state write | Trigger a state transition | event_publication row and state row have the same transaction ID in Postgres | §4 emit timing |
| | | | | |

### 11.3 — Idempotency test (replaces custom replay test)

| Field | Value |
|---|---|
| Test | Re-dispatch the same inbound event twice to each endpoint in §5 |
| Assertion | Second dispatch: HTTP 200 returned. State unchanged from first dispatch. No additional event published. DUPLICATE_EVENT_DISCARDED logged. |
| Why | Spring Modulith retries dispatches automatically on restart. Every endpoint will receive duplicate calls in production. Idempotency is not optional. |

### 11.4 — Boundary violation tests

| # | Test description | Expected result | Prohibition tested (§2) |
|---|---|---|---|
| B-01 | Attempt direct JDBC / JPA connection to another service's database | Fails at connection — RDS security groups block the connection | §2 — no cross-DB access |
| B-02 | Attempt to make RestClient call directly to another service bypassing HttpRoutingPublisher | ServiceAuthorizationFilter on the receiving service returns 403 if X-Source-Service header is absent or caller is not in routing registry | §2 — no direct HTTP calls bypassing registry |
| B-03 | Attempt to publish an event not owned by this service (per ESR Event Authority Registry) | Event Authority guard in HttpRoutingPublisher rejects + logs EVENT_AUTHORITY_VIOLATION | §2 — event authority |
| B-04 | Attempt to call publishEvent() outside a @Transactional method | Spring Modulith throws ApplicationEventPublicationException — event_publication row not created | §2 — transactional publication only |
| B-05 | | | |

### 11.5 — Schema invention tests

> These tests verify the agent has not invented structure. Run against the generated codebase — not against runtime behavior.

| # | Test description | Expected result |
|---|---|---|
| S-01 | State store contains no fields beyond those listed in §9.1 | Schema diff = zero unlisted fields |
| S-02 | Service publishes no events beyond those listed in §4 | Event registry diff = zero unlisted events |
| S-03 | Service exposes no endpoints / commands beyond those listed in §5 and §6 | API surface diff = zero unlisted endpoints |
| S-04 | State machine contains no states beyond those listed in §3.1 | State enum diff = zero unlisted states |
| S-05 | Service handles no inbound events beyond those listed in §5 and §2C | Endpoint mapping diff = zero unlisted handlers |
| S-06 | Dependency graph contains no dependencies beyond those listed in §2B | Dependency diff = zero unlisted dependencies |
| S-07 | **Event authority validation:** For every emitted CANONICAL event, verify this service is the authoritative emitter per ESR Event Authority Registry. Build must fail if any emitted event is owned by another service. | Emitter match = 100%. Zero authority violations. |
| S-08 | **Replay safety classification enforced:** Every SIDE-EFFECT-SENSITIVE event (per §4 classification) has an idempotency guard on the external call path. Every REPLAY-SAFE event produces identical state on re-processing. | Classification coverage = 100%. No unclassified events. |
| S-09 | **Internal event isolation:** No INTERNAL event (per §4 classification) appears in HttpRoutingPublisher dispatch configuration or routing registry entries for this service. | Internal event leak = zero. |
| S-10 | **Parameter access validation:** Service reads no SPR parameters beyond those listed in §3.4. No unlisted config keys matching SPR naming patterns. | Config access diff = zero unlisted parameters. |

### 11.6 — Authorization tests

> New section for this architecture. Verifies Permit.io enforcement is active.

| # | Test description | Expected result |
|---|---|---|
| A-01 | Inbound HTTP call from unauthorized service (not in routing registry for this event) | ServiceAuthorizationFilter returns 403. LOG_UNAUTHORIZED_INBOUND written. |
| A-02 | Inbound HTTP call with missing X-Source-Service header | ServiceAuthorizationFilter returns 403. |
| A-03 | Inbound HTTP call from authorized service for correct endpoint | ServiceAuthorizationFilter passes. Handler executes. |
| A-04 | Authorized service sends an event type not mapped to this endpoint (routing registry misconfiguration) | ServiceAuthorizationFilter passes (caller is legitimate), but handler returns 404. LOG_UNLISTED_EVENT_RECEIVED written with caller, endpoint, and event type. |

### 11.7 — Cross-Service Chain Integration Tests

> **SD NOTE:** This service participates in one or more cross-service chains defined in Chain Integration Test Spec v2.0. List which chains and which test cases involve this service. These tests are NOT run per-service — they run in the full docker-compose environment with all services. This section exists so the build spec explicitly declares the service's chain obligations.

> **AGENT RULE:** Per-service tests (§11.1–§11.6) must pass before chain tests are attempted. Chain tests verify cross-service behavior. If a chain test fails, the root cause may be in this service or in an adjacent service — debug using the chain spec's expected-outcome assertions per step.

| Chain # | Chain Name | Test Cases | This Service's Role |
|---|---|---|---|
| [ e.g. Chain 1 ] | [ e.g. CSP Recharge Lifecycle ] | [ e.g. 1.1–1.8 ] | [ e.g. Consumes RECHARGE_CONFIRMED/EXPIRED, emits CL_CONNECTION_ACTIVATED/PAUSED ] |
| | | | |

**Reference document:** Chain Integration Test Spec v2.0 (Comprehensive)

---

## §12 — Open Issues

> **SD NOTE:** Every unresolved item must appear here. A blank cell in any earlier section is not acceptable — convert it to an open issue here. Blocking issues must be resolved at the architecture gate before this spec is approved for build.

> **AGENT RULE:** If this section contains blocking open issues, this spec is NOT approved for build. Do not begin code generation until all blocking issues are resolved and this section is marked CLEAR.

| Issue ID | Section | Description | Blocking? | Temporary assumption (if approved) | Resolution |
|---|---|---|---|---|---|
| [ e.g. OI-SVC-01 ] | §5 | [ e.g. Which endpoint path does the routing registry dispatch to for EVENT_X? ] | Yes | NONE until resolved | OPEN |
| | | | | | |

**Section status:**
- [ ] All blocking issues resolved
- [ ] All temporary assumptions approved by Satyam
- [ ] Section marked CLEAR — approved for build

---

## §13 — Version History

| Version | Date | Changes |
|---|---|---|
| v2.4 | March 2026 | Eight additions from consultant review + four structural additions: (1) §3.4 Parameter Bindings — explicit SPR parameter table with owned/external-read, TBD conservative default rule (no irreversible consequences). (2) §2C Timer Detail — structured timer spec with late-firing + state-race safety. (3) §9.4 Flyway Migrations. (4) §11.7 Chain Integration Tests. (5) §4 Canonical vs Internal event classification — INTERNAL must not dispatch via HttpRoutingPublisher. (6) §4 Replay safety classification per event (REPLAY-SAFE / SIDE-EFFECT-SENSITIVE). (7) §4 State derivation rule (SEQUENCE-DEPENDENT / TRUTH-DERIVED) — prevents over-rejection in recomputation services. (8) §5 Semantic validation field per consumed event. (9) §11.5 S-07 event authority validation test, S-08 replay safety test, S-09 internal event isolation test. (10) Cover: build sequencing rule. **LOCKED.** |
| v2.5 | March 2026 | Anti-invention enforcement. (1) No Invention Declaration — mandatory hard gate section added after Sign-Off. SD must sign declaration confirming no OS-level behaviour invention. Missing declaration = automatic reject, not eligible for cross-review/consultant review/codegen. (2) OS → Spec Trace Table — mandatory section requiring every state, event, transition, and parameter to trace to a specific OS clause. Untraced elements = GAP → must resolve in §12 before build approval. (3) Gate checklist #22 added: No Invention Declaration signed + OS→Spec trace table complete. **LOCKED.** |
| v2.3 | March 2026 | Architecture change: event bus (Kafka/EventBridge) replaced by Spring Modulith + HTTP Routing Registry. Sections updated: §2/§2B (dependency model), §4 (emit timing + routing targets as assertions + event-driven clarification + event ordering rule added), §5 (consumption model — HTTP endpoints), §8 (infrastructure failure pattern), §9 (persistence model — Modulith tables, actor propagation rule added), §10 (replay engine removed — Modulith retry + PITR runbook), §11 (boundary and idempotency tests updated, §11.6 authorization tests added including A-04). §7 composite key guidance added. §2C Spring Modulith retry wording clarified. State machine, guard conditions, invariants, SPR parameters, and ESR event schemas unchanged. Four consultant amendments + three founder amendments applied. **LOCKED.** |
| v2.2 | March 2026 | Six consultant amendments: §5 UNLISTED_EVENT_DISCARDED logging, §4 emit timing explicit choice, §9.2 ESR/storage separation, §10 partition/ordering key definitions, §7 idempotency 3-way protection, §8 structured log codes per failure row. |
| v2.1 | March 2026 | Three consultant amendments: §5 UNLISTED_EVENT_DISCARDED logging, §4 emit timing explicit choice, §9.2 ESR/storage separation. |

---

## Sign-Off

| Role | Name | Date |
|---|---|---|
| System Designer (author) | | |
| System Designer (cross-review) | | |
| Architecture Governor (Satyam) | | |

---

## No Invention Declaration (MANDATORY — Hard Gate)

> I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every state, event, transition, guard, and parameter in this spec has direct authority in [OS NAME] v[VERSION] (LOCKED). If any behaviour was unclear in the OS, I have flagged it as an open item — I have not filled the gap with spec-layer invention.

**Signed:** _______________ (SD) | **Date:** _______________
**Cross-reviewed:** _______________ (Cross-reviewer) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

## OS → Spec Trace Table (MANDATORY)

> Every state, event, transition, and parameter in the spec must be traced to a specific OS clause. If it cannot be traced, it is either unauthorized or the OS has a gap that must be resolved first.

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| [ e.g. State: REQUESTED ] | [ §3.1 ] | [ CL OS v1.2 §4.1 ] | [ TRACED / GAP — OI-xxx ] |
| | | | |

> **AGENT RULE:** If any row has Trace Status = GAP, this spec is NOT approved for build. The gap must be resolved as an open item in §12 and the corresponding OS must be amended before proceeding.

---

**Gate conditions — all must be true before sign-off is valid:**
- [ ] §12 is CLEAR — no blocking open issues remain
- [ ] No placeholder text remains anywhere in the document
- [ ] No bracketed fill markers `[ ]` remain in any section — agents will build from incomplete placeholders
- [ ] Every §8 failure row has a structured log code specified
- [ ] Every §1 invariant has an enforcement mechanism and violation pattern specified
- [ ] §2C Approved Inputs is complete — no unlisted input types
- [ ] §2C Timer Detail is complete for every timer listed (or NONE confirmed)
- [ ] §3.4 Parameter Bindings lists every SPR parameter this service reads — no unlisted params
- [ ] Every §4 event has Classification (CANONICAL/INTERNAL) and Replay safety (REPLAY-SAFE/SIDE-EFFECT-SENSITIVE) specified
- [ ] Every §5 consumed event has State derivation (SEQUENCE-DEPENDENT/TRUTH-DERIVED) and Semantic validation specified
- [ ] Every §5 endpoint has an authorization check specified
- [ ] Every §5 endpoint has an idempotency check specified
- [ ] §9.4 Flyway migrations listed with exact file names
- [ ] §11.7 Chain test coverage declared — chains and test case IDs listed
- [ ] No Invention Declaration — signed declaration present + OS→Spec trace table complete with all rows TRACED (no unresolved GAPs)

**Spec status on sign-off:** [ APPROVED FOR BUILD ]

> This spec is approved for agent-generated code build when all gate conditions above are checked and spec status = APPROVED FOR BUILD.

---
*Wiom Platform Service Build Spec Template v2.5 | Spring Modulith + HTTP Routing Registry Edition | March 2026 | LOCKED*
