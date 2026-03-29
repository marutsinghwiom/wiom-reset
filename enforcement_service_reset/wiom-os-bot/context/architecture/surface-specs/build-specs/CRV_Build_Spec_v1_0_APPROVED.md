# Service Build Spec — Customer Recharge Validator (CRV) — Named Surface
**Version:** v1.0
**Status:** APPROVED
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | Customer Recharge Validator (CRV) — Named Surface |
| Governing spec + version | CRV-SPEC-01 v1.0 (LOCKED) |
| Backend Architecture version | Backend Architecture v2.0 |
| Scaffold version | Scaffold v2.16 (LOCKED) |
| ESR version | ESR v2.19 (LOCKED) |
| SPR version | SPR v1.17 (LOCKED) |
| Wave | Wave 2 |
| Kubernetes name | `customer-recharge-validator-svc` |
| System designer | SD2 (Adit) |
| Open issue IDs referenced | NONE |
| Approved by (architecture gate) | Satyam — pending |

> **BUILD SEQUENCING:** CRV is a named system surface — not a full service. It bridges the payment gateway into the canonical event bus. No state store. No business logic. Canonicalization only. CRV can start immediately — no blocking dependencies.

> **AGENT RULE:** This spec is the sole input to code generation for this surface. The agent must not read OS documents, ESR, or architecture documents directly. If this spec is incomplete, the agent must stop and flag — not invent behavior to fill the gap.

> **MUTATION GUARD:** If business logic beyond canonicalization is ever needed, this surface must be retired and a formal Customer Billing Service must be created. CRV must NOT absorb business logic incrementally.

---

## §0 — Single Responsibility Statement

**This surface is responsible for:**

Receiving raw customer payment events from the payment gateway, performing format validation, and emitting canonical Fact events to the event bus. CRV is the sole authority for three customer recharge events: CUSTOMER_RECHARGE_CONFIRMED, CUSTOMER_RECHARGE_EXPIRED, and CUSTOMER_PAYMENT_REVERSED. CRV performs canonicalization only — it validates payment data format, normalizes timestamps, assigns event IDs, and publishes to the bus. It does NOT compute entitlement timestamps, plan durations, reversal eligibility, or any business logic.

**This surface is NOT responsible for:**

- Computing entitlement timestamps or plan durations (payment gateway provides these)
- Determining reversal eligibility (payment gateway decides)
- Managing customer access state (CAES — Customer Access Entitlement Service)
- CSP recharge validation (RV — Recharge Validator, separate domain entirely)
- Any business logic beyond format validation and canonical event emission
- Managing a persistent state store (CRV is stateless except for idempotency tracking)
- Connection lifecycle (CLS)
- CSP economics (CS/PS)

> **AGENT RULE:** CRV is canonicalization-only. If any handler contains business logic (if/else branching on domain rules, computation of derived fields, conditional event suppression based on business state), stop and flag.

---

## §1 — Invariant Checklist

| Invariant ID | Rule | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| INV-CRV-01 | Canonicalization only. No business logic. CRV validates format and emits events. No computation of entitlement timestamps, plan durations, or reversal eligibility. | `guardCanonOnly()` | Code review gate: no if/else on business rules. No derived field computation. | Flag during review. |
| INV-CRV-02 | Terminological separation. All CRV events use CUSTOMER_RECHARGE_ or CUSTOMER_PAYMENT_ prefix. CRV never emits unprefixed RECHARGE_CONFIRMED or RECHARGE_EXPIRED (those are CSP domain via RV). | `guardEventPrefix()` | Event emission check: all event names must start with CUSTOMER_RECHARGE_ or CUSTOMER_PAYMENT_. | (A) reject if unprefixed event attempted. |
| INV-CRV-03 | CRV has no business entity state store. Only idempotency tracking (processed_events) and pending expiry tracking (pending_expiries) are persisted. No customer records, no entitlement records, no plan records. | Structural — no entity tables in schema. | Code review gate. | Flag during review. |
| INV-CRV-04 | CRV emits exactly 3 event types. Any expansion of event authority requires formal amendment. | `guardEventAuthority()` | Event emission whitelist: CUSTOMER_RECHARGE_CONFIRMED, CUSTOMER_RECHARGE_EXPIRED, CUSTOMER_PAYMENT_REVERSED only. | (A) reject unauthorized event emission. |
| INV-CRV-05 | CRV does not consume events from any other Wiom service. It receives from the payment gateway only. | Structural — no event consumption endpoints for internal services. | ServiceAuthorizationFilter: caller = payment-gateway only. | (A) reject — return 403. |
| INV-CRV-06 | Mutation guard. If business logic is ever needed, retire CRV and create a formal Customer Billing Service. CRV must not absorb logic incrementally. | Architectural — documented in this spec. | Architecture review gate. | Stop and escalate. |

---

## §2 — Boundary Prohibitions

| This surface must NEVER: | Architectural reason |
|---|---|
| Read from any Wiom service database | CRV has no cross-service dependencies. |
| Make outbound HTTP calls to other Wiom services (except event dispatch) | CRV emits events only. No queries, no reads. |
| Emit RECHARGE_CONFIRMED or RECHARGE_EXPIRED (unprefixed) | Those are CSP recharge events emitted by RV. Separate domain (BDN-SYSTEM-01, INV-CAEO-03). |
| Compute entitlement timestamps | Payment gateway provides these. CRV passes through. |
| Compute plan durations | Payment gateway provides these. CRV passes through. |
| Evaluate reversal eligibility | Payment gateway decides reversals. CRV canonicalizes. |
| Maintain a state store beyond idempotency | CRV is stateless (INV-CRV-03). |
| Suppress events based on business state | No conditional emission based on domain logic. |
| Call publishEvent() outside of a @Transactional method | Spring Modulith atomicity guarantee. |

---

## §2B — Dependency Declaration

**This surface is allowed to depend on:**

| Dependency | Type | Purpose |
|---|---|---|
| Spring ApplicationEventPublisher | Infrastructure | Publish domain events within @Transactional. |
| HttpRoutingPublisher (shared library) | Infrastructure | Cross-service event dispatch after commit. |
| ServiceAuthorizationFilter (shared library) | Infrastructure | Inbound request authorization — payment gateway caller only. |
| Own PostgreSQL instance (minimal) | Infrastructure | processed_events table only. No entity tables. |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. |
| AWS Glue Schema Registry | Infrastructure | Payload validation at dispatch. |
| Permit.io PDP (local sidecar) | Infrastructure | Authorization checks. |

**This surface must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Any Wiom service database | CRV is a gateway bridge, not a domain service. |
| CAES, CLS, CS, QS, ES, or any other service | No cross-service reads or queries. |
| RECHARGE_VALIDATOR (RV) | Separate domain. No shared logic. |

---

## §2C — Approved Inputs

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP webhook | Customer recharge confirmation | Payment gateway -> POST /customer-recharge/confirmed | ServiceAuthorizationFilter: caller = payment-gateway. Raw payment data. |
| HTTP webhook | Customer recharge expiry | Payment gateway -> POST /customer-recharge/expired | ServiceAuthorizationFilter: caller = payment-gateway. Expiry notification. |
| HTTP webhook | Customer payment reversal | Payment gateway -> POST /customer-recharge/reversed | ServiceAuthorizationFilter: caller = payment-gateway. Reversal notification. |
| Timer | expiry_check | Internal scheduler | Periodic: checks for recharges approaching expiry based on entitlement_end from confirmed events. Emits CUSTOMER_RECHARGE_EXPIRED at configured interval (P167). |
| Spring Modulith retry | Re-dispatches incomplete events | Modulith automatic | Idempotency via processed_events. |

---

## §3 — State Model

### 3.1 — States

**CRV has no state machine.** It is a stateless canonicalization surface. Each inbound payment gateway message is validated, canonicalized, and emitted as a Fact event. No entity state is maintained.

### 3.2 — State Store Schema

```sql
-- CRV has NO entity tables. Only idempotency tracking.
CREATE TABLE processed_events (
    event_id VARCHAR(100) NOT NULL,
    entity_id VARCHAR(100) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (event_id, entity_id)
);
```

```sql
-- Minimal tracking for expiry timer (which recharges are pending expiry)
CREATE TABLE pending_expiries (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    connection_id UUID NOT NULL,
    customer_id UUID NOT NULL,
    entitlement_end TIMESTAMP WITH TIME ZONE NOT NULL,
    gateway_transaction_id VARCHAR(100) NOT NULL,
    expired_emitted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    UNIQUE(gateway_transaction_id)
);

CREATE INDEX idx_pending_expiry_end ON pending_expiries(entitlement_end) WHERE expired_emitted = FALSE;
```

### 3.3 — Parameter Bindings

| SPR ID | Config name | Type | Default | Source | Used in | Description |
|---|---|---|---|---|---|---|
| P167 | `CRV_EXPIRY_CHECK_INTERVAL` | Integer (seconds) | TBD | SPR v1.17 | Expiry timer | How often to check for approaching expiries. |
| P168 | `CRV_CLOCK_SKEW_TOLERANCE` | Integer (seconds) | TBD | SPR v1.17 | Expiry evaluation | Tolerance for clock skew between payment gateway and CRV. |

---

## §4 — Event Emission Rules

### Event: CUSTOMER_RECHARGE_CONFIRMED

| Field | Value |
|---|---|
| Event name | `CUSTOMER_RECHARGE_CONFIRMED` |
| Event class | FACT |
| Authoritative emitter | CRV |
| Entity scope | connection |
| Partition key | connection_id |
| Consumers | CAES (required) |

**When emitted:** Valid customer recharge confirmation received from payment gateway.

**Payload:**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Connection this recharge applies to |
| `customer_id` | UUID | Yes | Customer who recharged |
| `plan_id` | String | Yes | Plan identifier |
| `amount_paise` | Integer | Yes | Amount paid in paise |
| `entitlement_start` | ISO-8601 UTC | Yes | Start of entitlement period (from payment gateway) |
| `entitlement_end` | ISO-8601 UTC | Yes | End of entitlement period (from payment gateway) |
| `gateway_transaction_id` | String | Yes | Unique payment gateway transaction reference |
| `confirmed_at` | ISO-8601 UTC | Yes | When CRV processed this |

**Validation rules (format only):**
- connection_id: valid UUID format
- customer_id: valid UUID format
- amount_paise: > 0 (Integer)
- entitlement_start < entitlement_end
- gateway_transaction_id: non-empty string

**Replay:** FACT — replay-safe.

---

### Event: CUSTOMER_RECHARGE_EXPIRED

| Field | Value |
|---|---|
| Event name | `CUSTOMER_RECHARGE_EXPIRED` |
| Event class | FACT |
| Authoritative emitter | CRV |
| Entity scope | connection |
| Partition key | connection_id |
| Consumers | CAES (required) |

**When emitted:** Customer entitlement period expired without renewal. Either from payment gateway notification or internal expiry timer.

**Payload:**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Connection |
| `customer_id` | UUID | Yes | Customer |
| `expired_entitlement_end` | ISO-8601 UTC | Yes | The expired entitlement's original end |
| `detected_at` | ISO-8601 UTC | Yes | When CRV detected/emitted this |

**Replay:** FACT — replay-safe.

---

### Event: CUSTOMER_PAYMENT_REVERSED

| Field | Value |
|---|---|
| Event name | `CUSTOMER_PAYMENT_REVERSED` |
| Event class | FACT |
| Authoritative emitter | CRV |
| Entity scope | connection |
| Partition key | connection_id |
| Consumers | CAES (required) |

**When emitted:** Payment reversal received from payment gateway.

**Payload:**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Connection |
| `customer_id` | UUID | Yes | Customer |
| `gateway_transaction_id` | String | Yes | The reversed payment gateway transaction reference |
| `reversal_reason` | Enum: GATEWAY_ERROR / FRAUD / CHARGEBACK | Yes | Reason for reversal |

**Replay:** FACT — replay-safe.

---

## §5 — Event Consumption Rules

**CRV does not consume events from any Wiom service.** It receives only from the payment gateway via HTTP webhooks.

---

## §6 — Command Interface

| Command | Available? | Notes |
|---|---|---|
| Manual event emission | NO | All events from payment gateway webhooks or expiry timer only. |
| Manual expiry trigger | NO | Expiry is timer-based. |

---

## §6B — Read Interface

> **AGENT RULE:** Read endpoints are query-only. They must NEVER mutate state, publish events, or trigger side effects. They read from the service's own PostgreSQL — no cross-service reads.

| Endpoint | HTTP method + path | Caller | Response payload | Notes |
|---|---|---|---|---|
| Health Check | GET /customer-recharge/health | Infrastructure | status: UP/DOWN. | Standard Spring Actuator health. |

**Authorization:** Infrastructure-only. No CSP App / Customer App / Ops endpoints — CRV is a stateless canonicalization surface.

**Note:** CRV has no domain read endpoints. CAES queries CRV synchronously at T1 via a dedicated query contract (documented in CAES §5 CL_CONNECTION_ACTIVATED handler), not via §6B.

---

## §7 — Idempotency Rules

| Key | Scope | Table | Behavior on duplicate |
|---|---|---|---|
| gateway_transaction_id | CUSTOMER_RECHARGE_CONFIRMED | processed_events | Return 200, log, discard. No duplicate event emission. |
| gateway_transaction_id | CUSTOMER_RECHARGE_EXPIRED | pending_expiries (expired_emitted flag) | Skip if already emitted. |
| gateway_transaction_id | CUSTOMER_PAYMENT_REVERSED | processed_events | Return 200, log, discard. |

---

## §8 — Failure Handling

| Failure | Detection | Response | Log Code | Recovery |
|---|---|---|---|---|
| Invalid payload from payment gateway | Format validation | Return 400. Do not emit. | LOG_CRV_PAYLOAD_INVALID | Payment gateway retries with valid data. |
| DB write failure | JPA exception | Transaction rolls back. Return 500. | LOG_CRV_DB_WRITE_FAILURE | Spring Modulith retry / payment gateway retry. |
| Event emission failure | HttpRoutingPublisher timeout | Spring Modulith outbox retry. | LOG_CRV_EVENT_EMISSION_FAILURE | Automatic retry by Modulith. |
| Payment gateway unreachable (for expiry timer) | Timer runs independently | CRV emits expiry from pending_expiries table. | LOG_CRV_GATEWAY_UNREACHABLE | Timer continues on schedule. |
| Clock skew between gateway and CRV | P168 tolerance | Accept within tolerance. Reject outside with WARN. | LOG_CRV_CLOCK_SKEW_EXCEEDED | Ops tunes tolerance parameter. |
| Unauthorized caller | ServiceAuthorizationFilter | Return 403. | LOG_CRV_UNAUTHORIZED_CALLER | Caller must be payment-gateway. |

---

## §9 — Persistence Model

### 9.1 — Tables

| Table | Purpose | Primary key | Mutable? |
|---|---|---|---|
| processed_events | Idempotency tracking | (event_id, entity_id) | NO — append only. |
| pending_expiries | Expiry timer tracking | id (UUID) | YES — expired_emitted flag updated. |

### 9.2 — Flyway Migration Sequence

| Version | Migration | Description |
|---|---|---|
| V1__create_processed_events | DDL | Create processed_events table |
| V2__create_pending_expiries | DDL | Create pending_expiries table with indexes |

---

## §10 — Recovery Behavior

### 10.1 — Automatic Recovery

| Scenario | Recovery mechanism |
|---|---|
| Service restart | Spring Modulith replays uncommitted events. processed_events prevents dupes. |
| Failed event dispatch | Modulith retries from event_publication. |
| Missed expiry | Expiry timer catches up on next check interval (P167). |

### 10.2 — Partition Key

**Partition key:** `connection_id` — all CRV events partition by connection.

---

## §11 — Conformance Test Specification

### 11.1 — Canonicalization tests

| Test ID | Description | Input | Expected |
|---|---|---|---|
| CN-CRV-01 | Valid recharge confirmation → event emitted | Valid payment gateway webhook | CUSTOMER_RECHARGE_CONFIRMED emitted with all fields |
| CN-CRV-02 | Valid expiry → event emitted | Expiry notification or timer trigger | CUSTOMER_RECHARGE_EXPIRED emitted |
| CN-CRV-03 | Valid reversal → event emitted | Reversal webhook | CUSTOMER_PAYMENT_REVERSED emitted |
| CN-CRV-04 | Invalid payload rejected | Missing connection_id | Return 400, no event |
| CN-CRV-05 | Amount <= 0 rejected | amount_paise = -100 | Return 400, no event |
| CN-CRV-06 | entitlement_start >= entitlement_end rejected | Invalid date range | Return 400, no event |

### 11.2 — Idempotency tests

| Test ID | Description | Expected |
|---|---|---|
| ID-CRV-01 | Duplicate gateway_transaction_id | Return 200, no duplicate event |
| ID-CRV-02 | Duplicate expiry emission | Skip, expired_emitted = true |

### 11.3 — Boundary violation tests

| Test ID | Description | Expected |
|---|---|---|
| BV-CRV-01 | Attempt to emit unprefixed RECHARGE_CONFIRMED | Rejected |
| BV-CRV-02 | Business logic in handler (conditional suppression) | Code review flag |
| BV-CRV-03 | Entity table creation attempt | Schema review flag |

### 11.4 — Cross-Service Chain Integration Tests

| Chain | Tests | CRV Role |
|---|---|---|
| Chain 2 (Customer Access) | 2.1–2.10 | CRV is entry point — emits to CAES |

### 11.5 — Authorization tests

| Test ID | Description | Expected |
|---|---|---|
| AU-CRV-01 | Only payment-gateway caller authorized | ServiceAuthorizationFilter rejects all other callers (403) |

### 11.6 — Schema invention tests

| Test ID | Description | Expected |
|---|---|---|
| SI-CRV-01 | No fields beyond ESR contract in emitted events | Schema validation pass |
| SI-CRV-02 | Only 3 authorized events dispatched externally | Event authority check pass |

### 11.7 — Reserved

### 11.8 — Adversarial Scenarios

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|---|---|---|---|
| ADV-CRV-01 | Two payment gateway webhooks arrive for same recharge within milliseconds — duplicate confirmation race. | Two HTTP requests from the gateway carry the same gateway_transaction_id. Both pass format validation. If both insert into processed_events and emit CUSTOMER_RECHARGE_CONFIRMED before either commits, CAES receives two identical confirmation events and may create duplicate entitlement records or double-apply T3. | **INV-CRV-04 (Event Authority):** CRV emits exactly 3 event types — but the guard is per-type, not per-instance. **§7 Idempotency (gateway_transaction_id):** processed_events table with PRIMARY KEY (event_id, entity_id) + UNIQUE on gateway_transaction_id in pending_expiries. The first webhook inserts into processed_events within @Transactional; the second webhook finds the existing row and returns 200 with no event emission. DB-level uniqueness constraint is the last-resort guard. | (1) Send two identical payment gateway webhooks (same gateway_transaction_id, same connection_id) concurrently (<5ms apart). (2) Assert exactly one CUSTOMER_RECHARGE_CONFIRMED emitted (not two). (3) Assert second request returns 200 (not 400 or 500). (4) Assert processed_events contains exactly one row for this gateway_transaction_id. (5) Assert pending_expiries contains exactly one row for this gateway_transaction_id. |
| ADV-CRV-02 | CUSTOMER_PAYMENT_REVERSED arrives before CUSTOMER_RECHARGE_CONFIRMED is fully processed — reversal before confirmation. | Payment gateway sends confirmation webhook. Before CRV finishes processing (event not yet committed to outbox), gateway sends reversal for the same gateway_transaction_id. If reversal processes first, CRV emits CUSTOMER_PAYMENT_REVERSED for a recharge that CAES has never seen. CAES receives a reversal with no matching entitlement — payment_reference_id lookup fails. | **INV-CRV-01 (Canonicalization Only):** CRV does not evaluate business ordering — it canonicalizes and emits. **§7 Idempotency:** Each event type has independent idempotency. The reversal's gateway_transaction_id is checked against processed_events for CUSTOMER_PAYMENT_REVERSED scope — not against CUSTOMER_RECHARGE_CONFIRMED scope. Both events emit independently. **Downstream safety (CAES §5):** CAES validates reversal against currently active entitlement (payment_reference_id match). If no match, reversal is a no-op — no state change, logged as orphan reversal. | (1) Send reversal webhook for gateway_transaction_id X before confirmation webhook for X arrives. (2) Assert CUSTOMER_PAYMENT_REVERSED emitted. (3) Confirm downstream CAES receives reversal, finds no matching entitlement, logs orphan, and makes no state change. (4) Subsequently send confirmation webhook for X → assert CUSTOMER_RECHARGE_CONFIRMED emitted normally. (5) Assert CAES processes the late confirmation and creates entitlement (reversal already consumed as no-op, does not retroactively block). |
| ADV-CRV-03 | Expiry timer fires for recharge that was just renewed (new CUSTOMER_RECHARGE_CONFIRMED in flight) — expiry races renewal. | pending_expiries has a row with entitlement_end = T. Customer renews at T-1 second. Gateway sends new confirmation webhook (new gateway_transaction_id, new entitlement_end = T+30d). CRV processes confirmation and inserts new pending_expiry row. Meanwhile, the expiry timer fires for the old row (entitlement_end = T, expired_emitted = false), emitting CUSTOMER_RECHARGE_EXPIRED for the old entitlement. CAES receives expiry for old entitlement while new entitlement is already active — could trigger T2 (ENABLED → BLOCKED) incorrectly. | **§3.2 pending_expiries:** expired_emitted flag + UNIQUE(gateway_transaction_id). The old pending_expiry row belongs to the old gateway_transaction_id. The new confirmation creates a separate row with a new gateway_transaction_id and new entitlement_end. **Downstream safety (CAES §5 CUSTOMER_RECHARGE_EXPIRED processing):** CAES receives expired_entitlement_end = T. CAES checks if its current entitlement_end matches the expired value. Since new recharge updated entitlement_end to T+30d, the expired_entitlement_end = T does not match — CAES discards the stale expiry as no-op. | (1) Create confirmed recharge with entitlement_end = T, pending_expiry row. (2) At T-1s, send new confirmation webhook (new gateway_transaction_id, entitlement_end = T+30d). (3) Allow expiry timer to fire for old entitlement_end = T. (4) Assert CUSTOMER_RECHARGE_EXPIRED emitted for old entitlement (CRV canonicalizes — it does not suppress). (5) Assert CUSTOMER_RECHARGE_CONFIRMED emitted for new entitlement. (6) Confirm CAES ignores the stale expiry (expired_entitlement_end != current entitlement_end) and remains ENABLED. |

### 11.8b — Cross-Verifier Adversarial Scenarios

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|---|---|---|---|
| XV-CRV-01 | Payment gateway sends confirmation webhook twice with same gateway_transaction_id but different amounts — amount mismatch on duplicate. | Gateway sends POST /customer-recharge/confirmed with gateway_transaction_id = TXN-1, amount_paise = 29900. CRV validates, inserts into processed_events, creates pending_expiry row, emits CUSTOMER_RECHARGE_CONFIRMED. Gateway retransmits with gateway_transaction_id = TXN-1 but amount_paise = 39900 (different amount — possible gateway bug or tampering). CRV checks processed_events for TXN-1: found. §7 idempotency rule applies: "Return 200, log, discard. No duplicate event emission." The second webhook is discarded entirely — CRV does not compare payload fields, it short-circuits on the idempotency key. The original amount (29900) stands as canonical. CAES received the first event and holds the correct entitlement. No conflicting second event reaches downstream. | **§7 Idempotency (gateway_transaction_id for CUSTOMER_RECHARGE_CONFIRMED):** processed_events lookup by gateway_transaction_id is the first check in the handler — before any payload validation. Duplicate key = immediate discard. **INV-CRV-01 (Canonicalization Only):** CRV does not evaluate whether amounts match across retransmissions — it is not a business reconciliation surface. It canonicalizes the first valid webhook and discards duplicates. | (1) Send valid confirmation webhook with gateway_transaction_id = TXN-1, amount_paise = 29900. (2) Assert CUSTOMER_RECHARGE_CONFIRMED emitted with amount_paise = 29900. (3) Send second webhook with gateway_transaction_id = TXN-1, amount_paise = 39900. (4) Assert response = 200 (not 400 or 500). (5) Assert NO second CUSTOMER_RECHARGE_CONFIRMED emitted. (6) Assert processed_events contains exactly one row for TXN-1. (7) Assert pending_expiries contains exactly one row for TXN-1 with original entitlement_end. (8) Assert CAES received exactly one CUSTOMER_RECHARGE_CONFIRMED with amount_paise = 29900. |
| XV-CRV-02 | CUSTOMER_PAYMENT_REVERSED arrives for a recharge that already expired naturally — reversal after expiry. | Customer's recharge with gateway_transaction_id = TXN-2 expired naturally. CRV already emitted CUSTOMER_RECHARGE_EXPIRED. CAES transitioned connection to BLOCKED. Days later, the payment gateway sends a reversal webhook (POST /customer-recharge/reversed) for TXN-2 (e.g., late chargeback). CRV checks processed_events for reversal scope: TXN-2 not found in CUSTOMER_PAYMENT_REVERSED scope (only previously processed for CUSTOMER_RECHARGE_CONFIRMED scope — each event type has independent idempotency). CRV validates format, inserts into processed_events under CUSTOMER_PAYMENT_REVERSED scope, and emits CUSTOMER_PAYMENT_REVERSED. CAES receives the reversal. CAES checks if the reversed transaction matches the currently active entitlement (payment_reference_id match). The entitlement already expired — payment_reference_id lookup finds no active entitlement. Reversal is a no-op downstream. | **INV-CRV-01 (Canonicalization Only):** CRV does not evaluate whether a reversal is meaningful against current entitlement state — it canonicalizes and emits. Business ordering is not CRV's concern. **INV-CRV-04 (Event Authority):** CRV emits exactly 3 event types — CUSTOMER_PAYMENT_REVERSED is within authority. **§7 Idempotency:** Each event type has independent scope in processed_events. Reversal for a previously-confirmed transaction is not a duplicate — it is a distinct event type. **Downstream safety (CAES §5 CUSTOMER_PAYMENT_REVERSED processing):** CAES validates payment_reference_id match against active entitlement. Expired/inactive entitlement = no match = no state change. | (1) Send confirmation webhook for TXN-2. Assert CUSTOMER_RECHARGE_CONFIRMED emitted. (2) Allow expiry timer to fire. Assert CUSTOMER_RECHARGE_EXPIRED emitted. (3) Confirm CAES is in BLOCKED state (entitlement expired). (4) Send reversal webhook for TXN-2 with reversal_reason = CHARGEBACK. (5) Assert CUSTOMER_PAYMENT_REVERSED emitted (CRV canonicalizes). (6) Assert CAES remains BLOCKED — reversal finds no active entitlement to invalidate (already expired). (7) Assert no CAEO_ACCESS_STATE_CHANGED emitted at step 6 (no state change). (8) Assert processed_events has TXN-2 under both CUSTOMER_RECHARGE_CONFIRMED and CUSTOMER_PAYMENT_REVERSED scopes. |
| XV-CRV-03 | Gateway webhook arrives during CRV service restart — delivery during initialization. | CRV pod restarts (e.g., Kubernetes rolling update, OOM restart). During startup, Spring context is initializing — ApplicationEventPublisher, processed_events DB connection, and pending_expiries table may not be ready. Payment gateway sends a confirmation webhook to CRV's endpoint. If CRV accepts the webhook before initialization completes, the @Transactional handler may fail on DB access (connection pool not ready), or publishEvent() may fail (Modulith not initialized). The webhook would receive a 500 error. If CRV's readiness probe is correctly configured, Kubernetes does not route traffic until readiness succeeds — the webhook never reaches CRV during initialization. Gateway receives connection refused or 503 and retries per its retry policy. | **§10.1 Automatic Recovery:** "Service restart: Spring Modulith replays uncommitted events. processed_events prevents dupes." Modulith handles incomplete events from before the restart. **§8 Failure Handling (DB write failure):** "Transaction rolls back. Return 500. Spring Modulith retry / payment gateway retry." If a webhook does arrive during partial initialization, the transaction fails atomically — no partial state written, no partial event emitted. **Kubernetes readiness probe (infrastructure):** GET /customer-recharge/health must pass before pod receives traffic. During initialization, health endpoint returns 503, Kubernetes withholds traffic. **Payment gateway retry:** Gateway retries on 5xx/connection errors. When CRV is fully ready, the retry succeeds and is processed normally. Idempotency via processed_events prevents double-emission if a pre-restart event was partially committed. | (1) Configure CRV with readiness probe on /customer-recharge/health. (2) Trigger pod restart (kill -SIGTERM). (3) During restart, send confirmation webhook to CRV endpoint. (4) Assert webhook receives 503 or connection refused (not routed by Kubernetes). (5) Wait for CRV readiness probe to pass. (6) Send same webhook again (gateway retry). (7) Assert CUSTOMER_RECHARGE_CONFIRMED emitted exactly once. (8) Assert processed_events contains one entry. (9) Verify Modulith replayed any incomplete events from pre-restart outbox — assert no duplicates. |

---

## §12 — Open Issues

| ID | Description | Status |
|---|---|---|
| — | None | All issues resolved in CRV-SPEC-01 v1.0 |

---

## §13 — Version History

| Version | Date | Summary |
|---|---|---|
| v1.0 | March 21, 2026 | Initial build spec for CRV named surface. Canonicalization-only. 3 emitted events (CUSTOMER_RECHARGE_CONFIRMED, CUSTOMER_RECHARGE_EXPIRED, CUSTOMER_PAYMENT_REVERSED). 0 consumed events (receives from payment gateway only). 2 parameters. 6 invariants including mutation guard. Stateless except idempotency + pending expiry tracking. |
| v1.0.1 | March 22, 2026 | Step 1.5 ESR alignment: CUSTOMER_RECHARGE_CONFIRMED field names (amount_paise, gateway_transaction_id, confirmed_at), CUSTOMER_RECHARGE_EXPIRED field names (expired_entitlement_end, detected_at), CUSTOMER_PAYMENT_REVERSED enum (GATEWAY_ERROR, FRAUD). |

---

## Sign-Off

| Role | Name | Date | Status |
|---|---|---|---|
| System Designer (SD2) | Adit | 2026-03-24 | APPROVED |
| Cross-review (SD1) | Mukul | — | Pending |
| Architecture gate | Satyam | — | Pending |

---

## No Invention Declaration (MANDATORY — Hard Gate)

> I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every event, guard, and parameter in this spec has direct authority in CRV-SPEC-01 v1.0 (LOCKED). CRV is a stateless canonicalization surface — it has no state machine and no OS-level behaviour beyond event emission. If any behaviour was unclear in the governing spec, I have flagged it as an open item.

**Signed:** Adit (SD2) | **Date:** 2026-03-24
**Cross-reviewed:** _______________ (Mukul, SD1) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

## OS → Spec Trace Table (MANDATORY — Template v2.5)

> CRV is stateless — no state machine. Trace covers emitted events and parameters only.

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| Emitted: CUSTOMER_RECHARGE_CONFIRMED | §4 | CRV-SPEC-01 v1.0 §7.2 | TRACED |
| Emitted: CUSTOMER_RECHARGE_EXPIRED | §4 | CRV-SPEC-01 v1.0 §7.2 | TRACED |
| Emitted: CUSTOMER_PAYMENT_REVERSED | §4 | CRV-SPEC-01 v1.0 §7.2 | TRACED |
| Mutation guard (no modification after emission) | §1 / INV-CRV-01 | CRV-SPEC-01 v1.0 §3 | TRACED |
| Idempotency (gateway_transaction_id PK) | §7 | CRV-SPEC-01 v1.0 §3 | TRACED |
| Pending expiry tracking (pending_expiries table) | §3.2 | CRV-SPEC-01 v1.0 §4 | TRACED |
| Param: P167 (CRV_EXPIRY_CHECK_INTERVAL) | §3.4 | CRV-SPEC-01 v1.0 §5 | TRACED |
| Param: P168 (CRV_CLOCK_SKEW_TOLERANCE) | §3.4 | CRV-SPEC-01 v1.0 §5 | TRACED |

---

**Gate conditions:**
- [x] §12 is CLEAR — no blocking open issues
- [x] All 3 emitted events have full payload, idempotency, and failure handling defined
- [x] No Invention Declaration — signed by SD2, trace table complete, all rows TRACED

**Spec status:** APPROVED FOR BUILD — pending Satyam architecture gate sign-off and Mukul cross-review.
