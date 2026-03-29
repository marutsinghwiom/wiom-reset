# Service Build Spec — Recharge Validator (RV) — Named Surface
**Version:** v1.0
**Status:** APPROVED
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | Recharge Validator (RV) — Named Surface |
| Governing OS + version | CL OS v1.3 (LOCKED) — named surface, not a service |
| Backend Architecture version | Backend Architecture v2.0 |
| Scaffold version | Scaffold v2.16 (LOCKED) |
| ESR version | ESR v2.19 (LOCKED) |
| SPR version | SPR v1.17 (LOCKED) |
| Wave | Wave 1 |
| Kubernetes name | `recharge-validator-svc` |
| System designer | SD2 (Adit) |
| Open issue IDs referenced | NONE |
| Approved by (architecture gate) | Satyam — pending |

> **BUILD SEQUENCING:** RV is a named system surface governed by CL OS v1.3. It validates CSP recharges from dual channels (CSP app and telemetry) using triple gate idempotency. RV emits RECHARGE_CONFIRMED and RECHARGE_EXPIRED — consumed by CLS (Connection Lifecycle Service). RV can start immediately — no blocking dependencies.

> **AGENT RULE:** This spec is the sole input to code generation for this surface. The agent must not read OS documents, ESR, or architecture documents directly. If this spec is incomplete, the agent must stop and flag — not invent behavior to fill the gap.

---

## §0 — Single Responsibility Statement

**This surface is responsible for:**

Validating CSP recharges from ISP/telco recharge gateways via dual channels (CSP app submission and telemetry detection), applying triple gate idempotency to ensure exactly one RECHARGE_CONFIRMED per 30-day window per connection, and emitting canonical RECHARGE_CONFIRMED (with detectionSource field) and RECHARGE_EXPIRED events to the event bus. RV is canonicalization-only — it validates recharge data format, applies the triple gate, and publishes. No business logic beyond validation and gate enforcement.

**This surface is NOT responsible for:**

- Connection lifecycle management (CLS — consumes RV events)
- Customer recharge validation (CRV — completely separate domain, BDN-SYSTEM-01)
- Customer access entitlement (CAES)
- CSP economics or compensation (CS)
- Quality measurement (QS)
- Any business logic beyond recharge validation and triple gate enforcement

> **AGENT RULE:** RV is canonicalization + triple gate only. No domain logic beyond what is specified here.

---

## §1 — Invariant Checklist

| Invariant ID | Rule | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| INV-RV-01 | Canonicalization only. RV validates recharge format, applies triple gate, and emits events. No downstream business logic. | `guardCanonOnly()` | Code review gate. | Flag during review. |
| INV-RV-02 | Triple gate idempotency. One RECHARGE_CONFIRMED per 30-day window per connection. Three conditions must all be true: (a) connection is PAUSED (recharge is meaningful only when paused), (b) no active recharge exists for this connection within current window, (c) ISP/telco confirms the recharge. | `guardTripleGate()` | All three gates checked in sequence before RECHARGE_CONFIRMED emission. | (A) reject — return 200 + LOG_GATE_FAILED with which gate(s) failed. |
| INV-RV-03 | Dual-channel detection. RV accepts recharge signals from two channels: CSP app (manual submission) and telemetry (automatic detection). detectionSource field on RECHARGE_CONFIRMED distinguishes them (CSP / TELEMETRY). Both channels use the same triple gate. | `guardDetectionSource()` | detectionSource must be present and valid on every RECHARGE_CONFIRMED. | (A) reject if detectionSource missing or invalid. |
| INV-RV-04 | Terminological separation. RV emits RECHARGE_CONFIRMED and RECHARGE_EXPIRED (unprefixed — CSP recharge domain). RV never emits CUSTOMER_RECHARGE_ events (customer domain via CRV). | `guardEventPrefix()` | Event emission check: no CUSTOMER_ prefix events from RV. | (A) reject if customer-prefixed event attempted. |
| INV-RV-05 | RV has no persistent business state beyond gate tracking. No CSP records, no connection lifecycle records. | Structural — no entity tables beyond gate tracking. | Code review gate. | Flag during review. |
| INV-RV-06 | RV emits exactly 2 event types: RECHARGE_CONFIRMED and RECHARGE_EXPIRED. | `guardEventAuthority()` | Event emission whitelist. | (A) reject unauthorized event emission. |
| INV-CLO-15 | One RECHARGE_CONFIRMED per 30-day window per connection. This is the triple gate invariant at the CL OS level — RV is the enforcement point. | `guardTripleGate()` | Same as INV-RV-02. | (A) reject duplicate. |

---

## §2 — Boundary Prohibitions

| This surface must NEVER: | Architectural reason |
|---|---|
| Read directly from another service's database | RDS security group isolation. |
| Make direct RestClient / HTTP calls bypassing HttpRoutingPublisher | All cross-service dispatch via HttpRoutingPublisher. |
| Emit CUSTOMER_RECHARGE_CONFIRMED, CUSTOMER_RECHARGE_EXPIRED, or CUSTOMER_PAYMENT_REVERSED | Customer recharge is CRV domain. Separate from CSP recharge (BDN-SYSTEM-01). |
| Maintain connection lifecycle state | CLS owns connection state. RV checks PAUSED status via CLS query. |
| Call publishEvent() outside of a @Transactional method | Spring Modulith atomicity guarantee. |
| Bypass the triple gate for any channel | Both CSP app and telemetry channels must pass all three gates. |
| Apply business logic to recharge data | Canonicalization + triple gate only. |

---

## §2B — Dependency Declaration

**This surface is allowed to depend on:**

| Dependency | Type | Purpose |
|---|---|---|
| Spring ApplicationEventPublisher | Infrastructure | Publish domain events within @Transactional. |
| HttpRoutingPublisher (shared library) | Infrastructure | Cross-service event dispatch after commit. |
| ServiceAuthorizationFilter (shared library) | Infrastructure | Inbound request authorization. |
| Own PostgreSQL instance (minimal) | Infrastructure | Gate tracking (`recharge_gates`, `processed_events` tables). |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. |
| AWS Glue Schema Registry | Infrastructure | Payload validation at dispatch. |
| Permit.io PDP (local sidecar) | Infrastructure | Authorization checks. |
| CLS query endpoint (read-only) | Service query — synchronous HTTP read | GET connection state to check PAUSED gate. **Architectural exception:** This is a synchronous read to another service, not event-driven. Justified because Gate 1 requires real-time connection state that cannot be reliably cached from CLS events (state could change between event receipt and gate check). Bounded scope: single field read (connection_state), no write, no side effect. |

**This surface must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Other service databases | RDS security group prohibition. |
| CUSTOMER_RECHARGE_VALIDATOR (CRV) | Separate domain. No shared logic. |
| CAES, CS, QS, ES | No interaction with customer or governance stack. |

---

## §2C — Approved Inputs

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP webhook | CSP app recharge submission | ISP/telco gateway -> POST /recharge/csp-app-confirmed | ServiceAuthorizationFilter: caller = recharge-gateway. detectionSource = CSP. |
| HTTP webhook | Telemetry recharge detection | ISP/telco gateway -> POST /recharge/telemetry-detected | ServiceAuthorizationFilter: caller = recharge-gateway. detectionSource = TELEMETRY. |
| HTTP webhook | Recharge expiry notification | ISP/telco gateway -> POST /recharge/expired | ServiceAuthorizationFilter: caller = recharge-gateway. |
| Timer | expiry_check | Internal scheduler | Periodic: checks for recharges approaching expiry. Emits RECHARGE_EXPIRED. |
| Spring Modulith retry | Re-dispatches incomplete events | Modulith automatic | Idempotency via processed_events. |

---

## §3 — State Model

### 3.1 — States

**RV has no state machine.** It is a stateless validation surface with gate tracking. Each inbound recharge signal is validated against the triple gate. If all gates pass, RECHARGE_CONFIRMED is emitted. If any gate fails, the signal is rejected.

### 3.2 — Triple Gate Logic

```
Gate 1 (Connection State): Connection must be PAUSED.
  -> Query CLS: GET /connection/{connectionId}/state
  -> If state != PAUSED, reject. Recharge on non-paused connection is meaningless.

Gate 2 (Window Uniqueness): No active RECHARGE_CONFIRMED in current 30-day window.
  -> Check recharge_gates table for connection_id with confirmed_at within 30 days.
  -> If found, reject. One recharge per window.

Gate 3 (ISP Confirmation): ISP/telco gateway confirms recharge validity.
  -> Inbound webhook itself is the ISP confirmation (caller = recharge-gateway).
  -> Format validation ensures required fields present.
```

### 3.3 — State Store Schema

```sql
-- Gate tracking — records confirmed recharges for window uniqueness check
CREATE TABLE recharge_gates (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    connection_id UUID NOT NULL,
    csp_id UUID NOT NULL,
    detectionSource VARCHAR(20) NOT NULL,
    recharge_reference_id VARCHAR(100) NOT NULL,
    confirmed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    window_start TIMESTAMP WITH TIME ZONE NOT NULL,
    window_end TIMESTAMP WITH TIME ZONE NOT NULL,
    expired_emitted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    UNIQUE(connection_id, recharge_reference_id)
);

CREATE INDEX idx_recharge_gates_connection ON recharge_gates(connection_id);
CREATE INDEX idx_recharge_gates_window ON recharge_gates(connection_id, window_end) WHERE expired_emitted = FALSE;
```

```sql
CREATE TABLE processed_events (
    event_id VARCHAR(100) NOT NULL,
    entity_id VARCHAR(100) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (event_id, entity_id)
);
```

### 3.4 — Parameter Bindings

**RV owns no parameters.** It consumes CL OS parameters for triple gate validation:

| Config name | Type | Default | Source | Used in | Description |
|---|---|---|---|---|---|
| `RV_RECHARGE_WINDOW_DAYS` | Integer (days) | 30 | CL OS v1.3 | Gate 2 window check | Recharge window duration for uniqueness gate. |

---

## §4 — Event Emission Rules

### Event: RECHARGE_CONFIRMED

| Field | Value |
|---|---|
| Event name | `RECHARGE_CONFIRMED` |
| Event class | FACT |
| Authoritative emitter | RV |
| Entity scope | connection |
| Partition key | connection_id |
| Consumers | CLS (required) |

**When emitted:** All three gates pass for an inbound recharge signal.

**Payload:**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Connection whose recharge is confirmed |
| `csp_id` | UUID | Yes | CSP who manages this connection |
| `detectionSource` | Enum: CSP / TELEMETRY | Yes | Which channel detected the recharge (BDN-CL-01) |
| `recharge_reference_id` | String | Yes | Unique recharge reference from ISP/telco |
| `confirmed_at` | ISO-8601 UTC | Yes | When RV confirmed this recharge |
| `window_start` | ISO-8601 UTC | Yes | Start of the 30-day recharge window |
| `window_end` | ISO-8601 UTC | Yes | End of the 30-day recharge window |

**Validation rules:**
- connection_id: valid UUID
- csp_id: valid UUID
- detectionSource: must be CSP or TELEMETRY
- recharge_reference_id: non-empty string
- window_start < window_end

**Triple gate enforcement:** This event is emitted ONLY after all three gates pass. No partial gate passage emits an event.

**Replay:** FACT — replay-safe.

---

### Event: RECHARGE_EXPIRED

| Field | Value |
|---|---|
| Event name | `RECHARGE_EXPIRED` |
| Event class | FACT |
| Authoritative emitter | RV |
| Entity scope | connection |
| Partition key | connection_id |
| Consumers | CLS (required) |

**When emitted:** Recharge window expires without renewal. Either from ISP/telco notification or internal expiry timer.

**Payload:**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Connection |
| `csp_id` | UUID | Yes | CSP |
| `window_end` | ISO-8601 UTC | Yes | The expired window's end timestamp |
| `expired_at` | ISO-8601 UTC | Yes | When RV determined expiry |

**Replay:** FACT — replay-safe.

---

## §5 — Event Consumption Rules

**RV does not consume events from any Wiom service.** It receives from ISP/telco recharge gateways only.

**CLS query dependency:** RV queries CLS (GET /connection/{connectionId}/state) to check Gate 1 (PAUSED status). This is a synchronous read, not event consumption.

---

## §6 — Command Interface

| Command | Available? | Notes |
|---|---|---|
| Manual recharge confirmation | NO | All recharges from gateway webhooks only. |
| Manual gate bypass | NO | Triple gate is absolute. |

---

## §6B — Read Interface

> **AGENT RULE:** Read endpoints are query-only. They must NEVER mutate state, publish events, or trigger side effects. They read from the service's own PostgreSQL — no cross-service reads.

| Endpoint | HTTP method + path | Caller | Response payload | Notes |
|---|---|---|---|---|
| Current Recharge Window | GET /recharge/connection/{connectionId}/current | Projection layer, CLS (synchronous query at T1) | connection_id, has_active_window (boolean), window_start, window_end, recharge_status. metadata: { data_freshness, last_updated_at, service: "recharge-validator-svc", version: "v1" } | Current recharge window status for a connection. Used by CLS at T1 for gate validation. |
| Health Check | GET /recharge/health | Infrastructure | status: UP/DOWN. | Standard Spring Actuator health. |

**Authorization:** Projection layer and CLS query via internal service call (ServiceAuthorizationFilter). No CSP App / Customer App endpoints — RV is infrastructure.

**Freshness:** `last_updated_at` = last recharge event for this connection.

**Error handling:**
- connection_id not found → 404 + LOG_CONNECTION_NOT_FOUND.

---

## §7 — Idempotency Rules

| Key | Scope | Table | Behavior on duplicate |
|---|---|---|---|
| recharge_reference_id + connection_id | RECHARGE_CONFIRMED | recharge_gates (unique) | Return 200, log, discard. No duplicate event. |
| event_id + entity_id | All inbound signals | processed_events | Return 200, log, discard. |
| connection_id + window (30-day) | Gate 2 window check | recharge_gates | Reject if active recharge exists in window. |

---

## §8 — Failure Handling

| Failure | Detection | Response | Log Code | Recovery |
|---|---|---|---|---|
| Invalid payload from gateway | Format validation | Return 400. No event emitted. | LOG_RV_PAYLOAD_INVALID | Gateway retries with valid data. |
| CLS query unavailable (Gate 1) | HTTP timeout to CLS | Return 503. Do not emit. | LOG_RV_CLS_QUERY_UNAVAILABLE | Retry on next gateway attempt. Cannot skip Gate 1. |
| DB write failure | JPA exception | Transaction rolls back. Return 500. | LOG_RV_DB_WRITE_FAILURE | Spring Modulith retry / gateway retry. |
| Event emission failure | HttpRoutingPublisher timeout | Spring Modulith outbox retry. | LOG_RV_EVENT_EMISSION_FAILURE | Automatic retry by Modulith. |
| Clock skew | Recharge timestamps inconsistent | Accept within tolerance. Reject outliers. | LOG_RV_CLOCK_SKEW_EXCEEDED | Ops tunes gateway clock sync. |
| Gate 1 failed — connection not PAUSED | CLS returns non-PAUSED state | Return 200. No event. | LOG_RV_GATE1_NOT_PAUSED | No action — recharge on active connection is ignored. |
| Gate 2 failed — active window exists | recharge_gates lookup | Return 200. No event. | LOG_RV_GATE2_DUPLICATE_WINDOW | No action — one recharge per window. |
| Unauthorized caller | ServiceAuthorizationFilter | Return 403. | LOG_RV_UNAUTHORIZED_CALLER | Caller must be recharge-gateway. |

---

## §9 — Persistence Model

### 9.1 — Tables

| Table | Purpose | Primary key | Mutable? |
|---|---|---|---|
| recharge_gates | Gate tracking — confirmed recharges per window | id (UUID) | YES — expired_emitted flag updated. |
| processed_events | Idempotency tracking | (event_id, entity_id) | NO — append only. |

### 9.2 — Flyway Migration Sequence

| Version | Migration | Description |
|---|---|---|
| V1__create_recharge_gates | DDL | Create recharge_gates table with indexes |
| V2__create_processed_events | DDL | Create processed_events table |

---

## §10 — Recovery Behavior

### 10.1 — Automatic Recovery

| Scenario | Recovery mechanism |
|---|---|
| Service restart | Spring Modulith replays. processed_events prevents dupes. |
| Failed event dispatch | Modulith retries from event_publication. |
| Missed expiry | Timer catches up on next check interval. |

### 10.2 — Partition Key

**Partition key:** `connection_id` — all RV events partition by connection.

---

## §11 — Conformance Test Specification

### 11.1 — Triple gate tests

| Test ID | Description | Input | Expected |
|---|---|---|---|
| TG-RV-01 | All three gates pass → RECHARGE_CONFIRMED | Valid recharge, connection PAUSED, no active window | RECHARGE_CONFIRMED emitted with detectionSource |
| TG-RV-02 | Gate 1 fails — connection not PAUSED | Valid recharge, connection ACTIVE | Rejected, no event |
| TG-RV-03 | Gate 2 fails — active recharge in window | Valid recharge, existing RECHARGE_CONFIRMED in 30-day window | Rejected, no event |
| TG-RV-04 | Gate 3 fails — invalid format | Missing recharge_reference_id | Rejected (400), no event |
| TG-RV-05 | CSP app channel → detectionSource = CSP | CSP app webhook | RECHARGE_CONFIRMED with detectionSource = CSP |
| TG-RV-06 | Telemetry channel → detectionSource = TELEMETRY | Telemetry webhook | RECHARGE_CONFIRMED with detectionSource = TELEMETRY |
| TG-RV-07 | Both channels for same recharge — second rejected | CSP app confirmed, then telemetry for same connection/window | Second rejected by Gate 2 |

### 11.2 — Expiry tests

| Test ID | Description | Expected |
|---|---|---|
| EX-RV-01 | Window expires → RECHARGE_EXPIRED | Event emitted on timer check |
| EX-RV-02 | Duplicate expiry emission prevented | expired_emitted = true, no duplicate |

### 11.3 — Idempotency tests

| Test ID | Description | Expected |
|---|---|---|
| ID-RV-01 | Duplicate recharge_reference_id | Return 200, no duplicate event |
| ID-RV-02 | Duplicate event_id | Return 200, no processing |

### 11.4 — Boundary violation tests

| Test ID | Description | Expected |
|---|---|---|
| BV-RV-01 | Attempt to emit CUSTOMER_RECHARGE_CONFIRMED | Rejected |
| BV-RV-02 | Manual gate bypass attempt | Rejected (no endpoint) |
| BV-RV-03 | Unauthorized caller | Rejected (403) |

### 11.5 — Cross-Service Chain Integration Tests

| Chain | Tests | RV Role |
|---|---|---|
| Chain 1 (CSP Recharge) | 1.1–1.8 | RV is entry point — emits to CLS |

### 11.6 — Authorization tests

| Test ID | Description | Expected |
|---|---|---|
| AU-RV-01 | Only recharge-gateway caller authorized | ServiceAuthorizationFilter rejects all other callers (403) |

### 11.7 — Reserved

### 11.8 — Adversarial Scenarios

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|---|---|---|---|
| ADV-RV-01 | CSP recharge webhook and telemetry recharge detection arrive simultaneously for same connection — duplicate recharge from different sources. | ISP/telco gateway sends two webhooks within milliseconds: one from CSP app channel (POST /recharge/csp-app-confirmed) and one from telemetry channel (POST /recharge/telemetry-detected), both for the same connection_id in the same 30-day window. Both pass Gate 1 (connection PAUSED) and Gate 3 (format valid). If both check Gate 2 concurrently before either commits, both find no active recharge in the window and both attempt to insert into recharge_gates — emitting two RECHARGE_CONFIRMED events. CLS receives two activations for the same connection. | **INV-RV-02 / INV-CLO-15 (Triple Gate):** Gate 2 enforces one RECHARGE_CONFIRMED per 30-day window per connection. **§3.3 recharge_gates schema:** UNIQUE(connection_id, recharge_reference_id) prevents duplicate inserts at the DB level. Even if both threads pass the application-level Gate 2 check, the second INSERT hits a unique constraint violation and rolls back. **§7 Idempotency:** connection_id + window (30-day) gate check is the application-level guard; DB uniqueness is the last-resort guard. | (1) Send CSP app webhook and telemetry webhook concurrently (<5ms apart) for the same connection_id, both with valid but different recharge_reference_ids. (2) Assert exactly one RECHARGE_CONFIRMED emitted. (3) Assert second request returns 200 (gate failed — active window exists). (4) Assert recharge_gates contains exactly one row for this connection_id in the current window. (5) Assert the emitted RECHARGE_CONFIRMED has the detectionSource of whichever channel won the race. |
| ADV-RV-02 | Gate 1 CLS query returns PAUSED but connection transitions to ACTIVE between query and event emission — race condition on state check. | RV receives recharge webhook. Gate 1 queries CLS: GET /connection/{connectionId}/state → returns PAUSED. Gates 2 and 3 pass. Before RV commits and emits RECHARGE_CONFIRMED, CLS independently transitions the connection to ACTIVE (e.g., from a different trigger). RV emits RECHARGE_CONFIRMED for a connection that is now ACTIVE. CLS receives RECHARGE_CONFIRMED and attempts T_RESUME, but connection is already ACTIVE — the recharge activation is meaningless or causes a state machine violation. | **§2B Dependency Declaration (CLS query):** "Justified because Gate 1 requires real-time connection state that cannot be reliably cached." The architectural exception acknowledges this is a point-in-time read. **Downstream safety (CLS):** CLS owns the connection state machine. If CLS receives RECHARGE_CONFIRMED for an ACTIVE connection, CLS applies its own idempotency — a recharge on a non-PAUSED connection is a no-op (CLS mirrors RV's Gate 1 logic on the consumer side). The recharge_gates record persists, preventing a second recharge in the window. | (1) Mock CLS query endpoint to return PAUSED. (2) Send recharge webhook — RV queries CLS (PAUSED), passes Gate 1. (3) Before RV commits, update CLS mock to return ACTIVE. (4) Allow RV to commit and emit RECHARGE_CONFIRMED. (5) Assert RECHARGE_CONFIRMED emitted (RV is correct based on its point-in-time read). (6) Assert CLS handles the event safely for an already-ACTIVE connection (no crash, no duplicate activation, logged as stale). (7) Assert recharge_gates records the confirmed recharge (Gate 2 window consumed — no duplicate possible). |
| ADV-RV-03 | Recharge webhook arrives for connection that was just deactivated — recharge for dead connection. | CSP submits recharge via app. Gateway sends webhook to RV. Between gateway dispatch and RV receipt, the connection is fully deactivated (removed from CLS). Gate 1 queries CLS for connection state — CLS returns NOT_FOUND or a terminal state (DEACTIVATED). A naive implementation might crash on unexpected CLS response or skip Gate 1 entirely. | **INV-RV-02 (Triple Gate):** Gate 1 requires connection state = PAUSED. Any state other than PAUSED — including NOT_FOUND, DEACTIVATED, or ACTIVE — fails Gate 1. `guardTripleGate()` rejects. **§8 Failure Handling (Gate 1 failed):** "Return 200. No event. LOG_RV_GATE1_NOT_PAUSED." The surface handles non-PAUSED gracefully without crashing. | (1) Mock CLS query to return 404 (connection not found) or DEACTIVATED state. (2) Send recharge webhook for that connection_id. (3) Assert Gate 1 fails — no RECHARGE_CONFIRMED emitted. (4) Assert response = 200 (not 500 — graceful rejection, not crash). (5) Assert LOG_RV_GATE1_NOT_PAUSED logged. (6) Assert no row inserted into recharge_gates (no phantom window consumption). |

### 11.8b — Cross-Verifier Adversarial Scenarios

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|---|---|---|---|
| XV-RV-01 | CSP recharge webhook and telemetry detection produce different recharge_reference_ids for same connection — conflicting references. | ISP/telco sends CSP app webhook (POST /recharge/csp-app-confirmed) with recharge_reference_id = REF-A for connection-1, and separately sends telemetry webhook (POST /recharge/telemetry-detected) with recharge_reference_id = REF-B for the same connection-1 in the same 30-day window. The two webhooks carry different ISP reference numbers for what may be the same underlying recharge event. First webhook (REF-A) passes all three gates: Gate 1 (PAUSED), Gate 2 (no active window), Gate 3 (format valid). RV inserts into recharge_gates (connection_id = connection-1, recharge_reference_id = REF-A) and emits RECHARGE_CONFIRMED. Second webhook (REF-B) passes Gate 1 (PAUSED — CLS not yet updated) and Gate 3 (format valid). Gate 2 checks recharge_gates for connection_id = connection-1 with confirmed_at within 30-day window — finds REF-A's record. Gate 2 fails: active recharge already exists in window. Second webhook rejected. | **INV-RV-02 / INV-CLO-15 (Triple Gate — Window Uniqueness):** Gate 2 enforces one RECHARGE_CONFIRMED per 30-day window per connection. The gate checks by connection_id + window, NOT by recharge_reference_id. Different reference IDs do not bypass Gate 2 — the window uniqueness is connection-scoped. **§7 Idempotency (connection_id + window):** "Reject if active recharge exists in window." The recharge_reference_id uniqueness constraint (UNIQUE(connection_id, recharge_reference_id)) prevents duplicate refs but Gate 2's window check is the primary defense against double-confirmation. | (1) Mock CLS to return PAUSED for connection-1. (2) Send CSP app webhook with recharge_reference_id = REF-A for connection-1. (3) Assert RECHARGE_CONFIRMED emitted with detectionSource = CSP, recharge_reference_id = REF-A. (4) Send telemetry webhook with recharge_reference_id = REF-B for same connection-1. (5) Assert Gate 2 fails — return 200, no event. (6) Assert LOG_RV_GATE2_DUPLICATE_WINDOW logged. (7) Assert recharge_gates contains exactly one row for connection-1 in current window (REF-A only). (8) Assert no second RECHARGE_CONFIRMED emitted. |
| XV-RV-02 | Gate 1 CLS query times out — CLS unavailable during recharge validation. | ISP/telco sends valid recharge webhook to RV. RV attempts Gate 1: GET /connection/{connectionId}/state to CLS. CLS is down (pod restart, network partition, or overloaded). HTTP call times out. A naive implementation might: (a) skip Gate 1 and proceed to Gate 2/3, emitting RECHARGE_CONFIRMED for a potentially non-PAUSED connection, or (b) crash with an unhandled timeout exception, returning 500 and leaving ambiguous state. | **INV-RV-02 (Triple Gate):** All three gates must pass. Gate 1 cannot be skipped. `guardTripleGate()` evaluates gates in sequence — if Gate 1 returns error/timeout, the gate is treated as FAILED, not SKIPPED. **§8 Failure Handling (CLS query unavailable):** "Return 503. Do not emit. LOG_RV_CLS_QUERY_UNAVAILABLE. Retry on next gateway attempt. Cannot skip Gate 1." The 503 response signals to the gateway that the request should be retried. No event is emitted. No recharge_gates row is created (no phantom window consumption). The connection's recharge opportunity is preserved for the retry. **§2B Dependency Declaration:** CLS query is an acknowledged synchronous dependency with explicit failure handling. | (1) Mock CLS query endpoint to return timeout (simulate unavailability). (2) Send valid recharge webhook for connection-1. (3) Assert response = 503 (not 200, not 500). (4) Assert LOG_RV_CLS_QUERY_UNAVAILABLE logged. (5) Assert NO RECHARGE_CONFIRMED emitted. (6) Assert NO row inserted into recharge_gates (no window consumed). (7) Assert NO row in processed_events (event not processed — retryable). (8) Restore CLS mock to return PAUSED. (9) Resend same webhook (gateway retry). (10) Assert all three gates pass, RECHARGE_CONFIRMED emitted. (11) Assert recharge_gates now has exactly one row. |
| XV-RV-03 | Two valid recharges for same connection arrive within 30-day window from different channels — window uniqueness enforcement. | Connection-2 is PAUSED. CSP submits recharge via app at Day 0 — RECHARGE_CONFIRMED emitted, connection resumes, window_end = Day 30. Connection is later paused again at Day 15 (recharge expired, or CSP stopped paying). At Day 20, CSP submits a second recharge via app for connection-2 (new recharge_reference_id = REF-C). Gate 1: CLS returns PAUSED (connection is paused again). Gate 2: RV checks recharge_gates for connection-2 with confirmed_at within 30 days. The Day 0 record has window_end = Day 30, and Day 20 is within that window. Gate 2 fails — active recharge window exists. The second recharge is rejected even though the first recharge's entitlement may have expired. The 30-day window is a hard fence per INV-CLO-15. | **INV-RV-02 / INV-CLO-15 (Triple Gate — One Recharge Per 30-Day Window):** The window check uses window_end from the recharge_gates record. If current time < window_end of the most recent confirmed recharge for this connection, Gate 2 rejects. The gate does NOT check whether the previous recharge's entitlement is still active — it enforces a strict 30-day uniqueness window. **§3.2 Gate 2 Logic:** "Check recharge_gates table for connection_id with confirmed_at within 30 days. If found, reject. One recharge per window." | (1) Mock CLS to return PAUSED for connection-2. (2) Send recharge webhook at Day 0 with REF-A. Assert RECHARGE_CONFIRMED emitted, window_end = Day 30. (3) Mock time advance to Day 15. Mock CLS to return PAUSED (connection paused again). (4) Send second recharge webhook at Day 20 with REF-C. (5) Assert Gate 2 fails — return 200, no event. (6) Assert LOG_RV_GATE2_DUPLICATE_WINDOW logged. (7) Assert no second RECHARGE_CONFIRMED emitted. (8) Mock time advance to Day 31 (past window_end). (9) Send third recharge webhook with REF-D. (10) Assert all three gates pass — RECHARGE_CONFIRMED emitted. (11) Assert recharge_gates now has two rows for connection-2 (non-overlapping windows). |

---

## §12 — Open Issues

| ID | Description | Status |
|---|---|---|
| — | None | All issues resolved |

---

## §13 — Version History

| Version | Date | Summary |
|---|---|---|
| v1.0 | March 21, 2026 | Initial build spec for RV named surface. Dual-channel (CSP app + telemetry) with triple gate idempotency (connection PAUSED + no active window recharge + ISP confirms). 2 emitted events (RECHARGE_CONFIRMED with detectionSource, RECHARGE_EXPIRED). 0 consumed events (receives from ISP/telco gateway only). 1 CLS query dependency (Gate 1). 7 invariants including triple gate enforcement. |

---

## Sign-Off

| Role | Name | Date | Status |
|---|---|---|---|
| System Designer (SD2) | Adit | 2026-03-24 | APPROVED |
| Cross-review (SD1) | Mukul | — | Pending |
| Architecture gate | Satyam | — | Pending |

---

## No Invention Declaration (MANDATORY — Hard Gate)

> I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every event, guard, and parameter in this spec has direct authority in CL OS v1.3 (LOCKED — named surface). RV is a stateless triple-gate validator — it has no state machine. All gate logic (PAUSED check, 30-day window, ISP confirmation) is directly governed by CL OS invariants. If any behaviour was unclear, I have flagged it as an open item.

**Signed:** Adit (SD2) | **Date:** 2026-03-24
**Cross-reviewed:** _______________ (Mukul, SD1) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

## OS → Spec Trace Table (MANDATORY — Template v2.5)

> RV is stateless — no state machine. Trace covers emitted events, gates, and parameters.

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| Emitted: RECHARGE_CONFIRMED | §4 | CL OS v1.3 §7.2 (named surface emission) | TRACED |
| Emitted: RECHARGE_EXPIRED | §4 | CL OS v1.3 §7.2 (named surface emission) | TRACED |
| Gate 1: Connection must be PAUSED (CLS query) | §3.2 | CL OS v1.3 §4.1 / INV-CLO-15 | TRACED |
| Gate 2: No active 30-day recharge window per connection | §3.2 | CL OS v1.3 INV-CLO-15 | TRACED |
| Gate 3: ISP/telco gateway confirmation | §3.2 | CL OS v1.3 §7.1 (named surface ingress) | TRACED |
| Triple-gate all-must-pass enforcement | §1 / INV-RV-02 | CL OS v1.3 INV-CLO-15 | TRACED |
| detectionSource field (CSP_APP / TELEMETRY) | §4 | CL OS v1.3 §7.2 payload | TRACED |
| 30-day recharge window uniqueness (one RECHARGE_CONFIRMED per window) | §3.2 / §7 | CL OS v1.3 INV-CLO-15 | TRACED |
| RV owns no parameters (uses CL OS params for gate validation) | §3.4 | CL OS v1.3 §5 | TRACED |

---

**Gate conditions:**
- [x] §12 is CLEAR — no blocking open issues
- [x] All 2 emitted events have full payload, idempotency, and failure handling defined
- [x] Triple-gate logic fully specified with all failure paths
- [x] No Invention Declaration — signed by SD2, trace table complete, all rows TRACED

**Spec status:** APPROVED FOR BUILD — pending Satyam architecture gate sign-off and Mukul cross-review.
