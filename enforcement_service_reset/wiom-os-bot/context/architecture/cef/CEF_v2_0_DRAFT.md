# Common Engineering Framework (CEF) v2.0

**Date:** March 27, 2026
**Status:** DRAFT — pending consultant review
**Supersedes:** CEF v1.0 (LOCKED March 24, 2026)
**Owner:** Devender (embedded engineer)
**Reviewers:** Mukul (SD1), Adit (SD2), Consultant (external), Satyam (sign-off)
**Nature:** Binding engineering contract — no service may invent a local implementation for any pattern covered by this document.

**Migration note:** CEF v2.0 changes ONLY execution patterns. All business behavior is identical to v1.0. Every scenario that produced outcome X under v1.0 must produce outcome X under v2.0. If any section changes what the system does (not just how), it is a bug in this document.

**Architecture alignment:** Backend Architecture v2.1 (namastack-outbox, HTTP Routing Registry, Permit.io, App Mesh, Glue Schema Registry, Java 21)

**Decision inputs:**
- D-01: `processed_events` and `outbox_records` coexist. processed_events = consumer-side dedup/ordering/precedence. outbox_records = producer-side dispatch tracking.
- D-04: Java 21. Java records for domain events.

**Authority chain:**

This document governs cross-service implementation patterns within the existing authority chain:

```
OS → RA → SPR → ESR → RR → Scaffold → Build Spec + CEF → CLAUDE.md → Code
```

CEF does not replace RA, ESR, RR, SPR, or Scaffold. It defines how services implement the patterns those documents require. If CEF conflicts with RA or any registry document, the registry document wins.

**CEF is executable authority. Architecture doc is descriptive. If conflict → CEF wins.**

---

## Two-Sided Event Model

Before reading the sections below, understand the two sides of every event:

```
PRODUCER SIDE (emitting service):
  domain handler
    → outbox.schedule(event)                    [same transaction as state mutation]
    → [transaction commits]
    → namastack-outbox polls outbox_records
    → @OutboxEventHandler triggers HttpRoutingPublisher
    → Glue Schema validation (pre-dispatch)
    → Permit.io authorization check (outbound)
    → HTTP dispatch to consumer(s) per routing registry

CONSUMER SIDE (receiving service):
  HTTP arrives at EventController
    → Permit.io authorization check (inbound — ServiceAuthorizationFilter)
    → OrderedDispatchCoordinator
    → EventOrderingBuffer (§1)
    → PrecedenceResolver (§2)
    → Idempotency check via processed_events (§4)
    → domain handler
    → [if handler emits events, this service becomes a producer — producer side runs]
```

`outbox_records` is producer-side. `processed_events` is consumer-side. They live in different databases (each service has its own dedicated RDS instance). They serve different purposes. They never interact directly.

---

## §1 — Event Ordering Enforcement

### 1.1 Standard Mechanism (Consumer Side)

All inbound events (routed events + ingress) flow through the consumer-side ordering pipeline:

```
EventController / IngressController
  → OrderedDispatchCoordinator
    → EventOrderingBuffer
      → domain handler
```

**What changed from v1.0:** Consumer-side ordering semantics are unchanged. Events still arrive as HTTP requests to the EventController. The ordering buffer, partition key, sort order, and timeout rules are identical. However, the consumer now interacts with namastack-outbox's HTTP retry semantics on the producer side — specifically, the late-event HTTP 200 rule (§1.3) is new.

**What changed on the producer side:** Events are now emitted via `outbox.schedule()` instead of `ApplicationEventPublisher.publish()`. namastack-outbox handles transactional capture, persistence to `outbox_records`, polling, and retry. The `HttpRoutingPublisher` is now triggered by namastack-outbox's `@OutboxEventHandler` instead of Spring Modulith's `@ApplicationModuleListener`. The dispatch mechanics changed; the ordering guarantee on the consumer side did not.

### 1.2 Buffer Rules

| Element | Rule |
|---|---|
| Partition key | entity_scope key (connection_id / csp_id / zone_id) |
| Sort order | event_timestamp ASC → tie-break via precedence resolver (§2) |
| Buffer timeout | 30 seconds |
| Max buffer size | 100 events per partition_key |
| Timeout rationale | 30s is intentionally above expected HTTP dispatch jitter. If operational data shows normal jitter exceeds 30s, this threshold is recalibrated via SPR parameter. |

### 1.3 Out-of-Order Handling

If `event_timestamp < last_processed_timestamp` (strictly less than — event arrives after the watermark):

| Action | Detail |
|---|---|
| State mutation | NONE — event is not processed |
| processed_events | Insert with `processing_status = FAILED`, `failure_context = LATE_EVENT_REJECTED` |
| Log | `LOG_LATE_EVENT_REJECTED` with event_id, partition_key, event_timestamp, last_processed_timestamp |
| HTTP response (routed event) | 200 (do not block emitter — namastack-outbox interprets non-200 as failure and retries) |
| HTTP response (ingress) | 409 Conflict (inform client the action is stale) |

Events arriving within the 30s buffer window are held and reordered. Events arriving after the watermark (post-flush) are treated as stale and rejected. This is a deterministic policy — no human judgment.

**Critical: HTTP 200 for late routed events.** Under namastack-outbox, the producer's outbox handler interprets non-200 responses as dispatch failures and retries. A late event is not a failure — it is intentionally rejected. Returning 200 tells namastack-outbox "delivery succeeded" (which it did — the consumer received and correctly rejected it). Returning 4xx/5xx would cause infinite retry of an event that will always be late.

**Implementation note:** The ordering buffer has three distinct cases that must be implemented as separate code paths, not one merged handler:

1. **Timeout flush** — buffer window expires, all held events flushed in timestamp order
2. **Overflow flush** — 101st event arrives, oldest buffered event force-flushed to make room
3. **Stale-after-watermark rejection** — event arrives with timestamp below the already-processed watermark, rejected as FAILED

These interact but must not be collapsed into a single handler. Each has different log codes, different processed_events statuses, and different HTTP responses.

### 1.4 Tests Required

| Test | What to assert |
|---|---|
| ORD-01 | Two events for same partition_key, second arrives first → held until first arrives, then both processed in order |
| ORD-02 | Event arrives with timestamp < last_processed_timestamp → FAILED in processed_events, LOG_LATE_EVENT_REJECTED, HTTP 200 returned |
| ORD-03 | Buffer timeout fires → held events processed in best-effort order with degraded confidence flag |
| ORD-04 | 101st event for same partition_key → oldest buffered event force-flushed before new event buffered |
| **ORD-05** | **Late routed event returns HTTP 200 (not 4xx). Verify namastack-outbox marks event as completed (not retried).** |

---

## §2 — Precedence Resolution

### 2.1 Execution Order

```
Ordering buffer flush
  → Precedence resolver (this section)
    → Idempotency check (§4)
      → Domain handler
```

Precedence runs AFTER ordering buffer flush. When buffer flushes, if two events share a timestamp, precedence resolver runs. Precedence runs BEFORE idempotency check.

**No change from v1.0.** Precedence is consumer-side logic. The producer-side execution model does not affect it.

### 2.2 Same-Timestamp Resolution

1. Higher precedence level wins → lower is SUPERSEDED
2. Lower-precedence event is NOT processed — written to processed_events as SUPERSEDED

### 2.3 Same-Precedence Tie-Break (BINDING)

When two events have the same timestamp AND the same precedence level:

1. Lexical ordering by `event_type` string (ascending)
2. If `event_type` is also identical, ordering by `event_id` UUID string (ascending)

**This rule is non-negotiable.** No service may define its own tie-break mechanism. One system, one rule.

### 2.4 Superseded Write Contract

Exact fields written to processed_events:

```sql
INSERT INTO processed_events (
    event_id,
    partition_key,
    processing_status,
    superseded_by,
    processed_at
) VALUES (
    :losing_event_id,
    :partition_key,
    'SUPERSEDED',
    :winning_event_id,
    NOW()
);
```

This is the standard — no service may deviate.

### 2.5 Per-Service Precedence Tables

Each service defines its own precedence table in its build spec. CEF provides the resolution mechanism; the service provides the ordering rules.

**CLS precedence table (reference — from RA §7.2):**

```
1. SYSTEM_DEACTIVATION (highest — enforcement chain)
2. USER_DEACTIVATION (customer-initiated)
3. RECHARGE events (payment domain)
4. ALLOCATION events (routing domain)
5. Timeout events (lowest — timer-based)
```

### 2.6 Tests Required

| Test | What to assert |
|---|---|
| PREC-01 | Two events, same timestamp, same partition_key, different precedence → higher-precedence event processed, lower logged as SUPERSEDED |
| PREC-02 | SUPERSEDED event appears in processed_events with correct status and superseded_by_event_id |
| PREC-03 | Two events, same timestamp, same partition_key, SAME precedence → tie-break by event_type lexical order. Both processed, lower-lexical first. |

---

## §3 — Replay Isolation

### 3.1 Two Levels of Replay

| Level | What it is | When used | Defined by |
|---|---|---|---|
| **In-process replay** | Service reprocesses events with emission suppressed. State rebuilds. No downstream effects. | State reconstruction, data correction, testing | CEF (this section) |
| **Disaster recovery re-dispatch** | Events re-sent from Snowflake or sending service archives to consumer's EventController via HTTP | Database corruption, data loss beyond PITR | Architecture v2.1 §12 (ops runbook) |

CEF governs in-process replay (Level 1). Architecture v2.1 governs disaster recovery (Level 2). When Level 2 re-dispatches events, they arrive at EventController and enter Level 1 with replay mode active.

### 3.2 Replay Mode

Controlled via `ReplayModeContext` (request-scoped flag, set in EventController when `X-Replay-Mode: true` header is present or via admin trigger).

### 3.3 Behavior During Replay

| Action | Allowed during replay? | Implementation |
|---|---|---|
| State mutation | **YES** — replay rebuilds state | Domain handler executes normally |
| Event emission via `outbox.schedule()` | **NO** — suppressed | `ReplayAwareOutbox` wrapper checks `ReplayModeContext.isReplay()`. If true, logs event but does NOT call `outbox.schedule()`. No row written to `outbox_records`. |
| External side-effects (notification, SMS, ops alerts) | **NO** — all side-effect triggers check ReplayModeContext | Same as v1.0 |
| Command events (SYSTEM_DEACTIVATION, EXIT_TRIGGER_*) | **SKIP** — log as REPLAY_SKIPPED in processed_events | Same as v1.0 |

**Critical change from v1.0:** In v1.0, emission suppression was at the HttpRoutingPublisher level (suppress dispatch). In v2.0, emission suppression is at the `outbox.schedule()` level (don't write to outbox at all). This is necessary because namastack-outbox would otherwise persist the event in `outbox_records` and attempt dispatch after transaction commit — there is no way to suppress dispatch after the outbox row is written.

**Implementation pattern:**

```java
@Component
@RequiredArgsConstructor
public class ReplayAwareOutbox {
    
    private final Outbox outbox;

    public void schedule(DomainEvent event) {
        if (ReplayModeContext.isReplay()) {
            log.info("REPLAY_EMISSION_SUPPRESSED: event_type={}, event_id={}", 
                event.getEventType(), event.getEventId());
            return; // No outbox write. No dispatch. State already mutated.
        }
        outbox.schedule(event);
    }
}
```

**All services use `ReplayAwareOutbox`, never `Outbox` directly.** This is enforced by CLAUDE.md. Direct `outbox.schedule()` calls bypass replay suppression.

### 3.4 Special Case

SYSTEM_DEACTIVATION during replay: If this is the only way to reach a terminal state for a given entity, do NOT replay the command. Instead: log `REPLAY_REQUIRES_MANUAL_REVIEW`, flag entity for ops review.

### 3.5 Tests Required

| Test | What to assert |
|---|---|
| REPLAY-01 | In replay mode, state mutation executes, no row written to outbox_records, no downstream event dispatched |
| REPLAY-02 | In replay mode, no external side-effect triggered |
| REPLAY-03 | Command event encountered during replay → skipped, logged as REPLAY_SKIPPED in processed_events |
| REPLAY-04 | After replay completes and mode returns to live, next event emits normally (outbox.schedule() calls go through) |
| REPLAY-05 | SYSTEM_DEACTIVATION during replay → REPLAY_REQUIRES_MANUAL_REVIEW logged, entity flagged |
| **REPLAY-06** | **Verify ReplayAwareOutbox suppresses outbox.schedule(). Direct Outbox injection = test failure (enforced by CLAUDE.md rule).** |

---

## §4 — Duplicate Handling & Status Tracking

### 4.1 Two Tables, Two Purposes (BINDING)

| Table | Side | Purpose | Managed by |
|---|---|---|---|
| `processed_events` | **Consumer** | Tracks whether this service has already processed an inbound event. Used for dedup, ordering watermark, precedence tracking, replay skip logging. | CEF (this section) |
| `outbox_records` | **Producer** | Tracks outbound events scheduled for dispatch. Managed entirely by namastack-outbox. Used for transactional capture, retry, completion tracking. | namastack-outbox library |

**These tables live in different databases** (each service has its own dedicated RDS). A service's `processed_events` tracks events it received. The same service's `outbox_records` tracks events it emitted. They never reference each other.

**Rule:** No service code reads or writes `outbox_records` directly. That table is owned by namastack-outbox. Services interact with the outbox exclusively via `ReplayAwareOutbox.schedule()`.

### 4.2 processed_events Schema (Consumer Side — Unchanged)

```sql
CREATE TABLE processed_events (
    event_id          UUID NOT NULL,
    partition_key     VARCHAR(255) NOT NULL,
    processing_status VARCHAR(20) NOT NULL DEFAULT 'PROCESSED',
    processed_at      TIMESTAMP NOT NULL DEFAULT NOW(),
    superseded_by     UUID,
    failure_context   JSONB,
    PRIMARY KEY (event_id, partition_key)
);
```

**PK rationale:** `(event_id, partition_key)` — not `event_id` alone. Dedup and ordering are enforced per consumer-side partition_key. Therefore processed_events identity is `(event_id, partition_key)`, not event_id alone. `partition_key` is always present (never nullable). CLS exception: CLS uses `(event_id, connection_id)` per RA IC-01 — compatible because for CLS, `partition_key = connection_id`.

### 4.3 Status Values (Unchanged)

| Status | When written | Detail |
|---|---|---|
| PROCESSED | Event successfully processed | Normal path |
| DUPLICATE | Same event_id + partition_key already in table | Return 200, log `LOG_DUPLICATE_EVENT_DISCARDED` |
| SUPERSEDED | Lost precedence resolution | Include `superseded_by` = winning event_id |
| FAILED | Processing failed after retries exhausted, or late-event rejected | Include `failure_context` JSONB |
| REPLAY_SKIPPED | Command event encountered during replay mode | Log `REPLAY_SKIPPED` |

**Duplicate response under namastack-outbox:** When a duplicate routed event arrives (namastack-outbox retry delivered same event twice), the consumer inserts DUPLICATE in processed_events and returns HTTP 200. The 200 tells namastack-outbox on the producer side that delivery succeeded. The consumer's idempotency gate prevents double-processing. This is the correct interaction between the two tables.

### 4.4 Tests Required

| Test | What to assert |
|---|---|
| DUP-01 | Duplicate event → row inserted in processed_events with status = DUPLICATE, HTTP 200 returned, original event_id logged |
| DUP-02 | Failed event → row inserted with status = FAILED, failure_context present |
| DUP-03 | Superseded event → row inserted with status = SUPERSEDED, superseded_by populated |
| DUP-04 | Replay-skipped command → row inserted with status = REPLAY_SKIPPED |
| **DUP-05** | **Duplicate routed event (namastack retry) → HTTP 200 returned. Verify producer-side outbox_records marks event as completed (not retried again).** |

---

## §5 — Execution-Surface Ingress Pattern

### 5.1 Two Controller Pattern (BINDING)

| Controller | Source | Auth | Purpose |
|---|---|---|---|
| **EventController** | Service-to-service via HttpRoutingPublisher | **Permit.io PDP** (see auth chain below) | Routed events from OS services |
| **IngressController** | App-to-service via API Gateway | API Gateway JWT token (customer/CSP identity) | Actions from CSP App, Customer App, field ops |

Two controllers, same service, different auth, different validation. Never mixed.

**EventController auth chain (BINDING):**

1. **App Mesh (mTLS)** establishes caller identity — cryptographically verified, not header-based.
2. **ServiceAuthorizationFilter** passes caller service + target service + endpoint to Permit.io PDP (localhost).
3. **Permit.io PDP** returns allow/deny based on centralized policy.
4. **`X-Source-Service` header is logging and MDC metadata only** — it is NOT the authorization mechanism. Authorization is decided by Permit.io based on mTLS-verified identity.

**Change from v1.0:** EventController auth upgraded from trusting `X-Source-Service` header to Permit.io PDP verification backed by mTLS identity. The header still exists for logging and actor tracking in MDC, but it no longer decides authorization. IngressController auth is unchanged (API Gateway JWT).

### 5.2 Endpoint Convention (BINDING)

```
Routed events: POST /{domain}/{event-name-kebab-case}
Ingress:       POST /{domain}/ingress/{action-kebab-case}
```

The `/ingress/` path segment makes the distinction visible in routing config, Permit.io policies, and logs.

### 5.3 Ingress Rules (All BINDING)

| Rule | Detail |
|---|---|
| Authentication | API Gateway validates customer/CSP identity. IngressController verifies token claims (csp_id, customer_id, role). Permit.io ServiceAuthorizationFilter is NOT used for ingress — ingress comes from API Gateway, not another service. |
| Idempotency | Header required: `X-Idempotency-Token`. Key: `(idempotency_token, entity_id)`. Token format: UUID v4. No token = reject with 400. Duplicate token = return 200 with original response (reconstructed from processed_events + current state). |
| Ordering | Ingress events enter the SAME ordering buffer as routed events. IngressController converts request into domain command that enters OrderedDispatchCoordinator. |
| Validation | Strict — untrusted input. Required fields, type checks, enum validation, length bounds, no injection. Reject invalid with 400 + structured error. Routed events have lighter validation (semantic only, trusted source — Permit.io verified). |
| Rate limiting | Per-CSP or per-customer, configurable. Routed events NOT rate-limited. Exceeded = 429 + Retry-After header. |

### 5.4 Canonical Emission Rule (BINDING — Most Important Ingress Rule)

**Every ingress event must produce a canonical event before leaving the service boundary. No exceptions.**

| Pattern | Allowed? |
|---|---|
| Ingress → state mutation → `ReplayAwareOutbox.schedule(canonicalEvent)` → downstream consumes | **YES** — required pattern |
| Ingress → state mutation → no canonical event → downstream doesn't know | **PROHIBITED** |

The canonical event is emitted via `ReplayAwareOutbox.schedule()` within the same `@Transactional` method as the state mutation. namastack-outbox persists it in `outbox_records` atomically with the state change. After commit, `HttpRoutingPublisher` dispatches to consumers.

**Example:** CSP App sends INSTALLATION_COMPLETE via ingress → CLS processes → CLS emits CL_CONNECTION_ACTIVATED via `ReplayAwareOutbox.schedule()` → namastack-outbox persists in outbox_records → HttpRoutingPublisher dispatches to DAS, QS, CS, CAES. None of them know or care that the trigger was an ingress request.

### 5.5 Tests Required

| Test | What to assert |
|---|---|
| INGRESS-01 | Ingress event with valid API Gateway JWT → processed, canonical event in outbox_records |
| INGRESS-02 | Ingress event with invalid/missing JWT → 401, no state change, no outbox_records row |
| INGRESS-03 | Duplicate ingress event (same idempotency token) → 200, no second processing, no second outbox_records row |
| INGRESS-04 | Ingress event with invalid payload → 400, no state change, no outbox_records row |
| INGRESS-05 | Rate limit exceeded → 429, no state change, no outbox_records row |
| **INGRESS-06** | **Ingress event that succeeds state transition → assert exactly one canonical event in outbox_records. Fail if state changed but no outbox row.** |
| **INGRESS-07** | **Routed event with valid Permit.io authorization → processed. Routed event from unauthorized service → 403, no state change.** |

---

## §6 — Audit Record Completeness

### 6.1 Two-Layer Audit Architecture

| Layer | Purpose | Technology | Latency | Retention |
|---|---|---|---|---|
| **PostgreSQL audit** (real-time) | Row-level state mutation tracking. Same transaction. Operational debugging. | Database trigger → `{service}_audit_log` table | Zero (same transaction) | Configurable per service (default 90 days) |
| **Snowflake audit** (analytical) | Centralized event trail across all services. Analytics, AI agent, long-term compliance. | namastack outbox_records → Fivetran CDC → Snowflake | 1-5 minutes | Permanent |

**Rule:** No operational decision may depend on Snowflake. All operational event consumption is via routed HTTP (HttpRoutingPublisher). Snowflake is for analytics, audit, and disaster-recovery replay source only.

### 6.2 PostgreSQL Audit (Real-Time — Unchanged)

Database trigger creates audit records on INSERT/UPDATE/DELETE. Append-only.

```sql
CREATE TABLE {service}_audit_log (
    audit_id           BIGSERIAL PRIMARY KEY,
    table_name         VARCHAR(100) NOT NULL,
    operation          VARCHAR(10) NOT NULL,  -- INSERT / UPDATE / DELETE
    old_row            JSONB,
    new_row            JSONB,
    changed_at         TIMESTAMP NOT NULL DEFAULT NOW(),
    trigger_event_id   UUID,
    trigger_event_type VARCHAR(100)
);
```

### 6.3 Relationship-Context Rule (BINDING — Unchanged)

Every domain-specific audit log must include the owning entity's current relationship context at the time of the transition:

| Service | Required relationship context | Why |
|---|---|---|
| **CLS** | `csp_id` in connection_audit_log | Connection's CSP can change via reassignment. Must capture CSP at time of each transition. |
| **PS** | `csp_id` in wallet_audit_log | Wallet owner context at time of mutation |
| **CS** | `csp_id` in compensation_audit_log | CSP at time of posture/settlement change |
| **SRS** | `csp_id` in complaint_audit_log | Assigned CSP at time of complaint transition |
| **DAS** | `zone_id` in allocation_audit_log | Zone context at time of allocation change |
| Other stateful services | Owning entity context as applicable | Capture relationship at transition time, not lookup time |

### 6.4 Atomicity Rule (BINDING — Unchanged)

PostgreSQL audit log write is part of the atomic transaction for state transitions. Both trigger-based (generic) and domain-specific audit writes must be within the same transaction as the state mutation. No separate async audit writes.

**Snowflake audit is NOT atomic with the transaction.** It is 1-5 minutes behind (Fivetran CDC latency). This is acceptable — Snowflake is analytical, not operational. The PostgreSQL audit provides the real-time guarantee.

---

## §7 — Event Class Enum (Unchanged)

Canonical event_class enum:

```
FACT | COMMAND | PROJECTION | INTERNAL
```

**INTERNAL semantics:**
- Self-consumed only — no external routing
- `@EventListener` within the same service
- processed_events dedup still applies
- No outbox.schedule() call — INTERNAL events do not enter outbox_records
- Still logged in service-local audit

**Schema validation must include INTERNAL.** Rejecting INTERNAL-classed events is a bug.

**Glue Schema Registry:** INTERNAL events are NOT registered in Glue. Only FACT, COMMAND, and PROJECTION events that cross service boundaries are registered. INTERNAL events are service-local and do not require cross-service contract governance.

---

## §8 — Field Naming Convention (MANDATORY — System-Wide Contract — Unchanged)

**All payload fields across all services use snake_case. No exceptions. No grandfathering.**

**camelCase in any payload field = BLOCKER.**

This applies to:
- Java record field names (use `@JsonProperty("snake_case")` if Java naming conventions conflict)
- outbox_records payload JSON
- HTTP request/response bodies
- processed_events failure_context JSONB
- Glue Schema Registry JSON schemas

ESR fields already amended:

| Old (wrong) | Correct |
|---|---|
| `detectionSource` | `detection_source` |
| `failureSubreasonCode` | `failure_subreason_code` |
| `failureSubreasonSource` | `failure_subreason_source` |
| `failureSubreasonConfidence` | `failure_subreason_confidence` |

No ESR version may be locked with camelCase fields remaining.

---

## §9 — Correlation ID vs Trace ID (MANDATORY — No Conflation)

| Concept | Header | MDC Key | Purpose | Set by |
|---|---|---|---|---|
| Domain correlation | X-Correlation-Id | `correlationId` | Links events in a multi-event workflow chain | Emitting service (via OutboxContextProvider) |
| Causation link | X-Causation-Event-Id | `causationEventId` | The event_id that caused this event. Null for root events. | HttpRoutingPublisher (from emitted event's eventId) |
| Observability trace | (OpenTelemetry standard) | `traceId` | Distributed tracing across service calls | Micrometer Tracing bridge (auto) |

**These must not be conflated.** Overwriting `traceId` with `correlationId` disrupts trace continuity and is prohibited.

**EventController mapping (consumer side):**
```
X-Correlation-Id       → MDC.put("correlationId", ...)   // NOT traceId
X-Causation-Event-Id   → MDC.put("causationEventId", ...)
X-Source-Service        → MDC.put("actor", ...)
X-Schema-Version        → used for Glue compatibility check
```

**OutboxContextProvider (producer side):**

namastack-outbox's `OutboxContextProvider` propagates correlation metadata across the async outbox boundary (from `@Transactional` method to `@OutboxEventHandler`):

```java
@Component
public class WiomOutboxContextProvider implements OutboxContextProvider {

    @Override
    public Map<String, String> captureContext() {
        return Map.of(
            "correlationId", Objects.requireNonNullElse(MDC.get("correlationId"), ""),
            "causationEventId", Objects.requireNonNullElse(MDC.get("causationEventId"), ""),
            "actor", Objects.requireNonNullElse(MDC.get("actor"), "system")
        );
    }

    @Override
    public void restoreContext(Map<String, String> context) {
        context.forEach(MDC::put);
    }
}
```

This ensures that when namastack-outbox triggers the `HttpRoutingPublisher` (potentially on a different thread, after transaction commit), the correlation/causation/actor context is available in MDC for the HTTP headers.

**⚠️ Architecture v2.1 §4.4 bug:** v2.1 shows `.header("X-Correlation-Id", MDC.get("traceId"))`. This conflates traceId with correlationId. The correct implementation is `.header("X-Correlation-Id", MDC.get("correlationId"))`. CEF takes precedence.

**Per-event classification (mandatory per service build spec):**

| Classification | correlation_id | Example |
|---|---|---|
| Standalone | Omit | CL_CONNECTION_REQUESTED |
| Workflow chain | Include | EXIT_STAGE_CHANGED → EXIT_COMPLETED |

---

## §10 — System-Wide Event Log

```
Per-service outbox_records (producer-side, operational, namastack-managed)
  → Fivetran CDC (async, 1-5 min)
    → Snowflake (analytical, retained permanently)

Per-service processed_events (consumer-side, operational, CEF-managed)
  → Fivetran CDC (async, 1-5 min)
    → Snowflake (queryable for cross-service dedup analysis)
```

**Rule:** No service may depend on Snowflake for operational decisions. All operational event consumption is via routed HTTP (HttpRoutingPublisher). Snowflake is for analytics, audit, and disaster-recovery replay source only.

**Archive retention:** outbox_records rows with `processed_at IS NOT NULL` are purged after a configurable retention period (default 7 days) ONLY after confirming Fivetran has synced them to Snowflake. processed_events rows follow the same retention policy.

---

## §11 — Applicability Matrix (Fully Resolved — Unchanged)

Every cell is YES or NO. Zero [RESOLVE] markers.

| Service | §1 Ordering | §2 Precedence | §3 Replay | §4 Dup Handling | §5 Ingress | §6 Audit | §7 Enum | §8 Naming | §9 Correlation |
|---|---|---|---|---|---|---|---|---|---|
| **CLS** | YES | YES | YES | YES | YES | YES (add csp_id) | YES | YES | YES |
| **DAS** | YES | YES | YES | YES | NO | YES (add zone_id) | YES | YES | YES |
| **QS** | NO (batch-implicit) | YES | YES | YES | YES (CUSTOMER_RATING_SUBMITTED) | YES | YES | YES | YES |
| **ES** | YES | YES | YES | YES | NO | YES | YES | YES | YES |
| **CS** | YES | YES | YES | YES | NO | YES (add csp_id) | YES | YES | YES |
| **PS** | YES | YES | YES | YES | NO | YES (add csp_id) | YES | YES | YES |
| **ACS** | YES | YES | YES | YES | NO | YES | YES | YES | YES |
| **XS** | YES | YES | YES | YES | NO | YES | YES | YES | YES |
| **CIS** | YES | YES | YES | YES | NO | YES | YES | YES | YES |
| **SRS** | YES | YES | YES | YES | YES (COMPLAINT_SUBMITTED, OPS_COMPLAINT_SUBMITTED) | YES (add csp_id) | YES | YES | YES |
| **CCS** | YES | YES | YES | YES | NO | YES | YES | YES | YES |
| **CAES** | YES | YES | YES | YES | NO | YES | YES | YES | YES |
| **ONB** | YES | YES | YES | YES | NO | YES | YES | YES | YES |
| **RV** | NO | NO | NO | NO | NO | NO | YES | YES | NO |
| **CRV** | NO | NO | NO | NO | NO | NO | YES | YES | NO |

**Notes:**
- §7 (Enum), §8 (Naming) apply to ALL services — system-wide contracts
- §3 (Replay), §4 (Dup Handling) apply to all services that consume events — RV/CRV exempt (stateless validators)
- §5 (Ingress) applies only to CLS, QS, SRS (services receiving actions from CSP App / Customer App / Ops Dashboard)
- §6 (Audit) applies to all services with state stores — specific relationship-context requirements noted per service
- §9 (Correlation) applies to all services that emit events — RV/CRV exempt

**⚠️ Reconfirm before lock:**
- QS = YES for ingress (CUSTOMER_RATING_SUBMITTED): confirm QS truly owns the ingress controller for customer ratings, or whether this is gateway-mediated and routed as an event from another surface.
- ONB = NO for ingress: confirm onboarding actions come via routed events, not direct app-to-service calls.
- CAES = NO for ingress: confirm customer access actions are triggered by system events, not direct ingress.

---

## How Services Reference CEF

Every service build spec must include in §2:

> "This service implements the Common Engineering Framework v2.0 for: [list applicable sections from §11 matrix]. For standard implementation patterns, see CEF v2.0. Service-specific deviations from CEF patterns are documented in §12 open items with rationale."

**No service may invent a local implementation for any pattern covered by CEF.** If CEF doesn't cover a needed pattern, flag it — don't invent locally. This is a binding constraint, not advisory guidance.

---

## Verification Checklist

| # | Check | Status |
|---|---|---|
| 1 | Consumer-side ordering buffer concrete (OrderedDispatchCoordinator → EventOrderingBuffer) | ✓ (unchanged from v1.0) |
| 2 | Precedence resolver concrete (tie-break rule, superseded write contract) | ✓ (unchanged from v1.0) |
| 3 | Replay isolation concrete (ReplayModeContext + ReplayAwareOutbox wrapper) | ✓ (updated for namastack) |
| 4 | processed_events with `(event_id, partition_key)` PK and 5 status values | ✓ (unchanged from v1.0) |
| 5 | outbox_records coexistence documented (producer-side, namastack-managed) | ✓ (new in v2.0) |
| 6 | Ingress pattern concrete (IngressController, Permit.io for routed events, JWT for ingress) | ✓ (updated for Permit.io) |
| 7 | Two-layer audit (PostgreSQL real-time + Snowflake analytical) | ✓ (updated for v2.1) |
| 8 | INTERNAL event class: no outbox.schedule(), no Glue registration | ✓ (updated for namastack) |
| 9 | snake_case mandatory, camelCase = BLOCKER | ✓ (unchanged from v1.0) |
| 10 | Correlation vs Trace vs Causation separated, OutboxContextProvider defined | ✓ (updated for namastack) |
| 11 | v2.1 correlationId bug flagged (MDC.get("traceId") → must be MDC.get("correlationId")) | ✓ (new in v2.0) |
| 12 | Event Log: per-service outbox_records + processed_events operational, Snowflake analytical only | ✓ (updated for namastack) |
| 13 | Applicability matrix: zero [RESOLVE] markers, all 15 services × 9 sections resolved | ✓ (unchanged from v1.0) |
| 14 | Late routed event → HTTP 200 rule documented (prevents namastack infinite retry) | ✓ (new in v2.0) |
| 15 | ReplayAwareOutbox wrapper mandatory, direct Outbox injection prohibited | ✓ (new in v2.0) |
| 16 | Glue Schema Registry scope: FACT + COMMAND + PROJECTION only (not INTERNAL) | ✓ (new in v2.0) |

---

## Change Log (v1.0 → v2.0)

| Section | What changed | What stayed | Why |
|---|---|---|---|
| §1 | Producer-side: outbox.schedule() replaces ApplicationEventPublisher. Late event → HTTP 200 (namastack retry safety). ORD-05 test added. | Consumer-side ordering buffer, partition key, timeout, watermark — all identical. | namastack-outbox interprets non-200 as failure. Late events must return 200 to prevent infinite retry. |
| §2 | Nothing | Everything | Precedence is consumer-side. Producer changes don't affect it. |
| §3 | ReplayAwareOutbox wraps outbox.schedule(). Emission suppression moves from HttpRoutingPublisher to outbox write. REPLAY-06 test added. Two replay levels defined. | ReplayModeContext, all behavior rules, SYSTEM_DEACTIVATION special case. | namastack-outbox would persist + dispatch if outbox.schedule() is called during replay. Suppression must happen before the outbox write, not after. |
| §4 | Two-table model documented (processed_events + outbox_records). DUP-05 test added. | processed_events schema, PK, 5 status values — all identical. | Tables serve different sides (consumer vs producer). Both needed. |
| §5 | Permit.io replaces header auth for routed events. INGRESS-07 test added. ReplayAwareOutbox.schedule() for canonical emission. | Two-controller pattern, endpoint convention, idempotency, ordering, validation, rate limiting, canonical emission rule. | mTLS + Permit.io is cryptographically verified. Header was spoofable. |
| §6 | Two-layer audit (PostgreSQL + Snowflake). Atomicity rule clarified for Snowflake (NOT atomic). | PostgreSQL audit schema, relationship-context rule, atomicity for PostgreSQL. | Snowflake is 1-5 min behind. PostgreSQL audit is the real-time guarantee. |
| §7 | INTERNAL events: no outbox.schedule(), no Glue registration. | Enum values, INTERNAL semantics (self-consumed, dedup applies). | INTERNAL doesn't cross service boundaries. No outbox or Glue needed. |
| §8 | Added: applies to outbox_records payload JSON, Glue schemas. | snake_case rule, camelCase = BLOCKER. | New surfaces (outbox, Glue) must also comply. |
| §9 | OutboxContextProvider for async context propagation. Causation header added to table. v2.1 bug flagged. | Correlation vs Trace separation, MDC keys, conflation prohibition. | namastack-outbox handler runs asynchronously after commit. Context must be explicitly propagated. |
| §10 | outbox_records replaces "Modulith archive". Archive retention policy added. | Snowflake as analytical. Operational-only rule. | namastack-outbox manages its own outbox_records lifecycle. |
| §11 | Nothing | Everything | Applicability is behavior, not execution. |

---

**No new behavior introduced.** All changes are execution-layer translations from CEF v1.0 patterns to namastack-outbox + Permit.io + Glue patterns. Every business scenario produces the same outcome as v1.0.

---

*Common Engineering Framework v2.0 — DRAFT — March 27, 2026 — Wiom Internal*
*Devender (author) | Mukul (cross-review) | Adit (cross-review) | Consultant (external review) | Satyam (sign-off)*
