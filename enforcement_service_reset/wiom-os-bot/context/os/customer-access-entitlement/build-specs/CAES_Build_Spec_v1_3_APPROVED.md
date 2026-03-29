# Service Build Spec — Customer Access Entitlement Service (CAES)
**Version:** v1.3
**Status:** APPROVED
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | Customer Access Entitlement Service (CAES) |
| OS document + version | CAEO v1.0 (LOCKED) |
| Backend Architecture version | Backend Architecture v2.0 |
| Scaffold version | Scaffold v2.16 (LOCKED) |
| ESR version | ESR v2.19 (LOCKED) |
| SPR version | SPR v1.17 (LOCKED) |
| Wave | Wave 2 |
| Kubernetes name | `access-entitlement-svc` |
| System designer | SD2 (Adit) |
| Open issue IDs referenced | EX-06 (captive portal UX — BLOCKING for enforcement lever) |
| Approved by (architecture gate) | Satyam — pending |

> **BUILD SEQUENCING:** CAES consumes events from CRV (CUSTOMER_RECHARGE_CONFIRMED, CUSTOMER_RECHARGE_EXPIRED, CUSTOMER_PAYMENT_REVERSED) and CL OS supply state signals (CL_CONNECTION_ACTIVATED, CL_CONNECTION_PAUSED). All source specs are locked. State machine and event logic can be built immediately. Captive portal integration section blocked until EX-06 resolved.

> **AGENT RULE:** This spec is the sole input to code generation for this service. The agent must not read OS documents, ESR, or architecture documents directly. If this spec is incomplete, the agent must stop and flag — not invent behavior to fill the gap.

---

## §0 — Single Responsibility Statement

**This service is responsible for:**

Resolving the customer-facing access state for active connections by combining two independent inputs: (1) customer payment entitlement validity (from CRV) and (2) connection supply availability (from CL OS). CAES owns the authoritative answer to "does this customer have internet right now?" — the single resolved access truth consumed by all downstream surfaces. CAES manages a 3-state machine (ENABLED, BLOCKED, BLOCKED_BY_SUPPLY) with 7 transitions plus T1-edge, handles entitlement extension based on cumulative supply disruption, emits access-block/enable intents for the captive portal enforcement layer, and publishes CAEO_ACCESS_STATE_CHANGED for downstream consumption by SRS (req), RMS (req — pending Visibility OS v1.2 amendment), and projection layer.

**This service is NOT responsible for:**

- Connection lifecycle or supply state (CLS — Connection Lifecycle Service)
- CSP recharge validation (RV — Recharge Validator, completely separate domain)
- Customer payment processing or plan pricing (CRV / payment gateway)
- CSP economics, compensation, or payout (CS — Compensation Service)
- SLA measurement or quality scoring (QS — Quality Service)
- Complaint classification logic (SRS — Support & Resolution Service). CAES provides resolved access state as mandatory classification input; SRS retains sole authority over final categorization.
- Device management or captive portal rendering (ACS / device enforcement layer). CAES emits access intent; enforcement layer executes on device.
- Pre-activation entitlement truth (payment domain — CAES has no record and no local entitlement data before CL_CONNECTION_ACTIVATED. Entitlement validity at T1 is determined by synchronous CRV query.)

> **AGENT RULE:** The paragraph above is the bounding box for this service. The agent must not implement behavior outside this description. If a scenario requires behavior outside this description, flag it — do not expand scope.

---

## §1 — Invariant Checklist

> **AGENT RULE:** Every invariant below must be implemented as a named guard function. Invariants are not comments. Each one is a runtime check.

| Invariant ID | Rule | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| INV-CAEO-01 | CAES is the sole authority for resolved customer access state. No other service may independently compute customer access eligibility. | Structural — CAES is the canonical emitter of CAEO_ACCESS_STATE_CHANGED. | Code review gate. | Flag during review. |
| INV-CAEO-02 | CAES never writes to CL OS. Dependency is strictly unidirectional: CL OS → CAES. Customer recharge events have zero effect on connection lifecycle. | Structural — no CLS endpoints called from CAES. | Code review gate + ServiceAuthorizationFilter. | Flag during review. |
| INV-CAEO-03 | Terminological separation. All customer recharge events use CUSTOMER_RECHARGE_ or CUSTOMER_PAYMENT_ prefix. No consumption of unprefixed RECHARGE_CONFIRMED/RECHARGE_EXPIRED (those are CSP domain). | `guardRechargeScope()` | No endpoint registered for CSP recharge events. ServiceAuthorizationFilter rejects. | (A) reject — return 403. |
| INV-CAEO-04 | No CSP SLA contamination. A BLOCKED customer on an ACTIVE connection does not affect CSP SLA, quality score, or enforcement posture. CAES does not write to Quality OS. | Structural — no QS endpoints called from CAES. | Code review gate. | Flag during review. |
| INV-CAEO-05 | No CSP compensation impact. Customer recharge events do not affect CSP entitlement, bonus, or settlement. | Structural — no CS endpoints called from CAES. | Code review gate. | Flag during review. |
| INV-CAEO-06 | Entitlement preserved through supply interruption. During BLOCKED_BY_SUPPLY, entitlement end_timestamp is not erased. On supply restoration, preserved entitlement determines resolved state. | `guardEntitlementPreservation()` | T4 handler: never nullifies entitlement_end. T5a/T5b handler: reads preserved entitlement. | (A) reject if code path would erase entitlement during supply loss. |
| INV-CAEO-07 | Extension from verified disruption only. Extension computed exclusively from system-verified BLOCKED_BY_SUPPLY duration. No manual extension. No ops override. | `guardExtensionSource()` | Extension computation uses only cumulative_supply_disruption from BLOCKED_BY_SUPPLY intervals. No admin extension endpoint. | (A) reject manual extension attempt — return 403. |
| INV-CAEO-08 | Dual truth, single experience. Customer access requires BOTH supply active AND entitlement valid. Supply-level cut dominates when CL OS = PAUSED (no captive portal — full cut). Captive portal only when supply active but entitlement missing. | `guardDualTruth()` | State resolution always checks both CL OS supply state AND entitlement validity. | (A) reject if resolved state does not match dual-truth rule. |
| INV-CAEO-09 | Post-extension disruption reset. After extension applied (T7), cumulative_supply_disruption resets to 0. New disruptions accrue fresh. Same reset on new recharge (T3). | `guardDisruptionReset()` | After T7 execution: cumulative_supply_disruption = 0. After T3: cumulative_supply_disruption = 0. | (A) reject if disruption counter not reset after extension or new recharge. |
| INV-CAEO-10 | Extension is access fairness, not billing. No money moves. No invoice changes. CUSTOMER_ENTITLEMENT_EXTENDED is not a financial event. | Structural — no financial fields in extension event. No CS/PS interaction. | Code review gate. | Flag during review. |
| INV-CAEO-11 | Concurrency resolution. When simultaneous events arrive, CAES resolves final state using current CL OS supply truth after applying the full concurrent event set — not raw event arrival order. When CL OS = PAUSED, resolved state is BLOCKED_BY_SUPPLY regardless of entitlement status. | `guardConcurrencyResolution()` | State resolution reads authoritative CL OS state at resolution time, not just from triggering event. | (B) log CONCURRENCY_RESOLUTION_APPLIED + resolve correctly. |
| INV-CAEO-12 | Idempotency and replay safety. CAES state recomputable from two authoritative inputs: current entitlement validity and current CL OS supply state. Duplicate events producing no input change produce no state transition. | `guardIdempotency()` | processed_events dedup + state resolution from current truth. | Return 200, log, discard if no material change. |

---

## §2 — Boundary Prohibitions

> **AGENT RULE:** Every item below is a hard constraint. If generating code that would violate any prohibition, stop and flag.

| This service must NEVER: | Architectural reason |
|---|---|
| Read directly from another service's database | RDS security group isolation. |
| Make direct RestClient / HTTP calls bypassing HttpRoutingPublisher — except the CRV entitlement query at T1 (see §2B) | All cross-service event dispatch via HttpRoutingPublisher. The CRV sync query at T1 is a read-only entitlement check, not event dispatch — uses RestClient directly. |
| Emit an event it does not own per ESR Event Authority Registry | CAES emits only: CAEO_ACCESS_STATE_CHANGED, CUSTOMER_ENTITLEMENT_EXTENDED. |
| Call publishEvent() outside of a @Transactional method | Spring Modulith atomicity guarantee. |
| Write to another service's state store | Domain ownership is absolute. |
| Consume RECHARGE_CONFIRMED or RECHARGE_EXPIRED (unprefixed — CSP recharge) | Customer recharge uses CUSTOMER_RECHARGE_ prefix (INV-CAEO-03, BDN-SYSTEM-01). |
| Write to CL OS, Quality OS, Compensation OS, or Enforcement OS | Unidirectional dependency. CAES reads supply state; never influences it. |
| Compute plan pricing, duration, or billing adjustments | Payment gateway / commercial authority. CAES receives entitlement timestamps. |
| Create manual extension endpoints | Extension is deterministic from verified disruption only (INV-CAEO-07). |
| Issue device commands directly | CAES emits access intent. Device/network enforcement layer executes. |

---

## §2B — Dependency Declaration

**This service is allowed to depend on:**

| Dependency | Type | Purpose |
|---|---|---|
| Spring ApplicationEventPublisher | Infrastructure | Publish domain events within @Transactional. |
| HttpRoutingPublisher (shared library) | Infrastructure | Cross-service event dispatch after commit. |
| ServiceAuthorizationFilter (shared library) | Infrastructure | Inbound request authorization via Permit.io. |
| Own PostgreSQL instance | Infrastructure | State store (`customer_access_states`, `entitlement_records`, `processed_events` tables). |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. |
| AWS Glue Schema Registry | Infrastructure | Payload validation at dispatch. |
| Permit.io PDP (local sidecar) | Infrastructure | Authorization checks. |
| Spring @Scheduled | Infrastructure | Timer-based jobs: entitlement expiry check, grace window evaluation. |
| CRV query endpoint | Runtime (sync HTTP via RestClient) | GET /customer-recharge/connection/{connectionId}/current-entitlement. Entitlement validity check at T1/T1-edge only. Synchronous read — not event dispatch. Uses RestClient directly, not HttpRoutingPublisher. Exempt from §2 prohibition (query, not command/event). |

**This service must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Other service PostgreSQL instances | RDS security group prohibition. |
| RestClient / WebClient directly | Must go via HttpRoutingPublisher. |
| Kafka / EventBridge / any message bus | Architecture eliminated. Spring Modulith outbox + HTTP. |
| RECHARGE_VALIDATOR (CSP recharge surface) | CAES consumes only CUSTOMER_RECHARGE_VALIDATOR events. Separate domains. |
| Quality OS, Enforcement OS, Compensation OS | CAES has no interaction with CSP governance stack. |

> **AGENT RULE:** If the generated code introduces a dependency not in the allowed list above, stop and flag.

---

## §2C — Approved Inputs

> **AGENT RULE:** This service may ONLY be triggered by inputs listed below.

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP event dispatch (internal) | CUSTOMER_RECHARGE_CONFIRMED | CRV -> POST /access/customer-recharge-confirmed | ServiceAuthorizationFilter: caller = customer-recharge-validator-svc. Creates entitlement or enables access (T3). |
| HTTP event dispatch (internal) | CUSTOMER_RECHARGE_EXPIRED | CRV -> POST /access/customer-recharge-expired | ServiceAuthorizationFilter: caller = customer-recharge-validator-svc. Triggers T2 (with extension/grace check). |
| HTTP event dispatch (internal) | CUSTOMER_PAYMENT_REVERSED | CRV -> POST /access/customer-payment-reversed | ServiceAuthorizationFilter: caller = customer-recharge-validator-svc. Triggers T6. |
| HTTP event dispatch (internal) | CL_CONNECTION_ACTIVATED | CLS -> POST /access/connection-activated | ServiceAuthorizationFilter: caller = connection-svc. Instantiates CAES record (T1/T1-edge) or restores supply (T5a/T5b). |
| HTTP event dispatch (internal) | CL_CONNECTION_PAUSED | CLS -> POST /access/connection-paused | ServiceAuthorizationFilter: caller = connection-svc. Supply loss (T4). |
| Timer | entitlement_expiry_check | Internal scheduler | Periodic: evaluates approaching entitlement expiries for T2 with extension/grace pre-check. |
| Timer | grace_expiry_check | Internal scheduler | P165 grace window expiry. When grace_window_end is reached and no new CUSTOMER_RECHARGE_CONFIRMED has arrived, fires deferred T2. |
| HTTP read (external) | CONNECTION_ACCESS_STATUS_READ | Customer App / Ops -> GET /entitlement/connection/{connection_id}/status | JWT/OAuth. Read-only. Current access state for a connection. Caller-scoped field suppression. No state mutation. |
| Spring Modulith retry | Re-dispatches incomplete events | Modulith automatic | Idempotency via processed_events. |

---

## §3 — State Model

### 3.1 — States

> **AGENT RULE:** These are the ONLY valid states. The enum must contain exactly these values. No additional states.

| State | Name | Description |
|---|---|---|
| CAEO_STATE_ENABLED | Enabled | Customer holds valid entitlement AND connection supply is active. Both inputs satisfied. Internet works. |
| CAEO_STATE_BLOCKED | Blocked | Customer entitlement invalid. If CL OS = ACTIVE: captive portal enforced. If CL OS = PAUSED: full cut (supply dominates). |
| CAEO_STATE_BLOCKED_BY_SUPPLY | Blocked by Supply | Connection supply is down (CL OS = PAUSED). Entitlement preserved. Cumulative disruption counter incrementing. |

**State count: 3.**

**Resolution rule:** CAES resolves from two authoritative inputs — (1) entitlement validity (entitlement_end > now) and (2) CL OS supply state (ACTIVE/PAUSED). When CL OS = PAUSED, resolved state is BLOCKED_BY_SUPPLY regardless of entitlement status. This is the dual-truth model (INV-CAEO-08).

### 3.2 — Allowed Transitions

| # | From | To | Trigger Event | Action | OS Reference |
|---|---|---|---|---|---|
| T1 | [Entry] | ENABLED | CL_CONNECTION_ACTIVATED AND valid customer recharge exists | Create CAES record. Set state = ENABLED. Record entitlement timestamps. Emit CAEO_ACCESS_STATE_CHANGED. | OS §6 T1 |
| T1-edge | [Entry] | BLOCKED | CL_CONNECTION_ACTIVATED AND no valid customer recharge | Create CAES record. Set state = BLOCKED. Emit CAEO_ACCESS_STATE_CHANGED. Emit access-block intent (captive portal). | OS §6 T1 (edge case) |
| T2 | ENABLED | BLOCKED | CUSTOMER_RECHARGE_EXPIRED (after extension check + grace window) | **Evaluation order (locked):** (1) Extension check: if cumulative_supply_disruption >= P_CAEO_EXTENSION_THRESHOLD, fire T7, defer T2. (2) Grace window: if P165 (P_CAEO_GRACE_WINDOW) > 0 and not elapsed → do NOT execute T2 immediately. Set `grace_window_end = entitlement_end + P165`. Schedule `grace_expiry_check` timer for `grace_window_end`. Connection remains ENABLED during grace period. When `grace_expiry_check` timer fires: if no new CUSTOMER_RECHARGE_CONFIRMED received since grace started → execute deferred T2 (ENABLED → BLOCKED), emit CAEO_ACCESS_STATE_CHANGED, emit access-block intent. If new CUSTOMER_RECHARGE_CONFIRMED arrived during grace → timer is cancelled (T3 executed instead), connection stays ENABLED. Timer-driven — not implicit re-evaluation. (3) If no extension and grace exhausted (or P165 = 0), execute T2 immediately. Emit CAEO_ACCESS_STATE_CHANGED. Emit access-block intent. | OS §6 T2 |
| T3 | BLOCKED | ENABLED | CUSTOMER_RECHARGE_CONFIRMED AND CL OS = ACTIVE | New entitlement period. Reset cumulative_supply_disruption = 0. Emit CAEO_ACCESS_STATE_CHANGED. Emit access-enable intent. | OS §6 T3 |
| T4 | ENABLED or BLOCKED | BLOCKED_BY_SUPPLY | CL_CONNECTION_PAUSED | Record prior_access_state. Record supply_disruption_start. Entitlement clock continues. Emit CAEO_ACCESS_STATE_CHANGED. | OS §6 T4 |
| T5a | BLOCKED_BY_SUPPLY | ENABLED | CL_CONNECTION_ACTIVATED AND entitlement still valid | Accumulate disruption: cumulative_supply_disruption += (now - supply_disruption_start). Emit CAEO_ACCESS_STATE_CHANGED. Emit access-enable intent. | OS §6 T5a. **NOTE:** OS references activation_source = RECHARGE_CONFIRMED which is not in ESR-locked enum (INITIAL/RESUME). Build spec uses RESUME per ESR. OS amendment needed. |
| T5b | BLOCKED_BY_SUPPLY | BLOCKED | CL_CONNECTION_ACTIVATED AND entitlement expired | Accumulate disruption first. Extension check: if cumulative_supply_disruption >= P_CAEO_EXTENSION_THRESHOLD, fire T7 and re-evaluate — if extended end > now, resolve to ENABLED instead. Otherwise, resolve to BLOCKED. Emit CAEO_ACCESS_STATE_CHANGED. | OS §6 T5b |
| T6 | ENABLED | BLOCKED | CUSTOMER_PAYMENT_REVERSED AND CL OS = ACTIVE | Invalidate current entitlement. Emit CAEO_ACCESS_STATE_CHANGED. Emit access-block intent. | OS §6 T6 |
| T7 | [Not a state transition] | [Same state] | Extension check at T2 or T5b | If cumulative_supply_disruption >= P_CAEO_EXTENSION_THRESHOLD: new_end = current_end + cumulative_supply_disruption. Reset cumulative_supply_disruption = 0. Emit CUSTOMER_ENTITLEMENT_EXTENDED. | OS §6 T7 |

### 3.3 — State Store Schema

```sql
CREATE TABLE customer_access_states (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    connection_id UUID NOT NULL,
    customer_id UUID NOT NULL,
    access_state VARCHAR(30) NOT NULL DEFAULT 'CAEO_STATE_BLOCKED',
    prior_access_state VARCHAR(30),
    entitlement_start TIMESTAMP WITH TIME ZONE,
    entitlement_end TIMESTAMP WITH TIME ZONE,
    original_entitlement_end TIMESTAMP WITH TIME ZONE,
    payment_reference_id VARCHAR(100),
    plan_id VARCHAR(50),
    supply_state VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    supply_disruption_start TIMESTAMP WITH TIME ZONE,
    cumulative_supply_disruption_sec BIGINT NOT NULL DEFAULT 0,
    extension_count INTEGER NOT NULL DEFAULT 0,
    grace_window_end TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    UNIQUE(connection_id)
);

CREATE INDEX idx_access_states_connection ON customer_access_states(connection_id);
CREATE INDEX idx_access_states_customer ON customer_access_states(customer_id);
CREATE INDEX idx_access_states_entitlement_end ON customer_access_states(entitlement_end) WHERE access_state = 'CAEO_STATE_ENABLED';
```

```sql
CREATE TABLE entitlement_records (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    connection_id UUID NOT NULL,
    customer_id UUID NOT NULL,
    entitlement_start TIMESTAMP WITH TIME ZONE NOT NULL,
    entitlement_end TIMESTAMP WITH TIME ZONE NOT NULL,
    original_entitlement_end TIMESTAMP WITH TIME ZONE NOT NULL,
    payment_reference_id VARCHAR(100) NOT NULL,
    plan_id VARCHAR(50),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    closed_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_entitlement_records_connection ON entitlement_records(connection_id);
CREATE INDEX idx_entitlement_records_active ON entitlement_records(connection_id) WHERE status = 'ACTIVE';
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

> **AGENT RULE:** Every parameter below must be loaded from configuration. Never hardcode SPR-governed values.

| SPR ID | Config name | Type | Default | Source | Used in | Description |
|---|---|---|---|---|---|---|
| P165 | `CAEO_GRACE_WINDOW` | Integer (seconds) | 0 | CAEO v1.0 §6 T2 | T2 evaluation, grace_expiry_check timer | Duration after entitlement expiry before captive portal activates. 0 = immediate (no grace window in v1). When > 0, CAES schedules a `grace_expiry_check` timer at `entitlement_end + P165` instead of executing T2 immediately. Default = 0 (no grace window in v1). |
| P166 | `CAEO_EXTENSION_THRESHOLD` | Integer (seconds) | 1800 | CAEO v1.0 §6 T7 | Extension check at T2 and T5b | Min cumulative supply disruption to trigger extension. 1800s = 30 min. |

---

## §4 — Event Emission Rules

### §4.0 — Emitted Event Parity Table

| Event | ESR Emitter | ESR Consumers | Scaffold Consumers | Build Spec Consumers | Status |
|---|---|---|---|---|---|
| CAEO_ACCESS_STATE_CHANGED | CAES | SRS (req), projection layer | SRS (req), projection layer | SRS (req), RMS (req — ⚠ PENDING AMENDMENT OI-CAEO-03), projection layer (non-required) | RMS: PENDING AMENDMENT — Visibility OS v1.2. SRS + projection: buildable. |
| CUSTOMER_ENTITLEMENT_EXTENDED | CAES | projection layer | projection layer | RMS (req — ⚠ PENDING AMENDMENT OI-CAEO-03), projection layer (non-required) | RMS: PENDING AMENDMENT — Visibility OS v1.2. Projection: buildable. |

### Event: CAEO_ACCESS_STATE_CHANGED

| Field | Value |
|---|---|
| Event name | `CAEO_ACCESS_STATE_CHANGED` |
| Event class | FACT |
| Authoritative emitter | CAES |
| Entity scope | connection |
| Partition key | connection_id |
| Consumers | SRS (req), RMS (req — ⚠ PENDING AMENDMENT: Visibility OS v1.2 amendment OI-CAEO-03), projection layer (non-required) |

**When emitted:** Every CAES state transition (T1, T1-edge, T2, T3, T4, T5a, T5b, T6).

**Payload:**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Connection whose access state changed |
| `customer_id` | UUID | Yes | Customer |
| `previous_state` | Enum: ENABLED / BLOCKED / BLOCKED_BY_SUPPLY | Yes | State before transition |
| `new_state` | Enum: ENABLED / BLOCKED / BLOCKED_BY_SUPPLY | Yes | State after transition |
| `transition_id` | String | Yes | T1, T1-edge, T2, T3, T4, T5a, T5b, T6 |
| `trigger_event` | String | Yes | Upstream event that caused this transition |
| `entitlement_end` | ISO-8601 UTC | No | Null if no active entitlement |
| `supply_state` | Enum: ACTIVE / PAUSED | Yes | CL OS state at time of transition. ⚠ PENDING AMENDMENT — ESR-SUPPLY-STATE. supply_state field on CAEO_ACCESS_STATE_CHANGED is beyond ESR v2.19 minimum payload. ESR amendment pending. Consumers tolerate unknown fields per EV-03. No build-stop — additive and backward-compatible. |
| `timestamp` | ISO-8601 UTC | Yes | When transition occurred |

> **ESR field mapping note:** CAES stores `transition_id` and `trigger_event` as separate fields internally. ESR v2.19 uses `transition_reason` as a single field. When emitting CAEO_ACCESS_STATE_CHANGED, serialize as compound string: `transition_reason = transition_id + ':' + trigger_event` (e.g., `'T2:CUSTOMER_RECHARGE_EXPIRED'`). Consumers parse on ':' if they need the components.

> **ESR Parity Attestation (CAEO_ACCESS_STATE_CHANGED):**
> - `connection_id` — ESR required. Build spec required. MATCH.
> - `customer_id` — ESR required. Build spec required. MATCH.
> - `previous_state` — ESR required. Build spec required. MATCH.
> - `new_state` — ESR required. Build spec required. MATCH.
> - `transition_id` — ESR uses `transition_reason` (compound). Build spec maps via compound serialization. MATCH (with mapping).
> - `trigger_event` — ESR uses `transition_reason` (compound). Build spec maps via compound serialization. MATCH (with mapping).
> - `entitlement_end` — ESR optional. Build spec optional. MATCH.
> - `supply_state` — **BEYOND ESR MINIMUM.** Not in ESR v2.19 minimum payload. Additive field. ESR amendment pending. Consumers tolerate unknown fields per EV-03. No build-stop.
> - `timestamp` — ESR required. Build spec required. MATCH.
> - `source_service` — auto-injected by HttpRoutingPublisher at dispatch time. Not in application payload. Not emitted by handler code.

**SRS integration:** SRS receives CAEO state as mandatory classification input. CAES state informs but does not solely determine complaint classification. SRS classification engine retains authority over final category.

**Replay:** FACT — replay-safe. Latest per connection_id is authoritative.

---

### Event: CUSTOMER_ENTITLEMENT_EXTENDED

| Field | Value |
|---|---|
| Event name | `CUSTOMER_ENTITLEMENT_EXTENDED` |
| Event class | FACT |
| Authoritative emitter | CAES |
| Entity scope | connection |
| Partition key | connection_id |
| Consumers | RMS (req — ⚠ PENDING AMENDMENT: Visibility OS v1.2 amendment OI-CAEO-03), projection layer (non-required) |

**When emitted:** T7 — entitlement extension applied.

**Payload:**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Connection |
| `customer_id` | UUID | Yes | Customer |
| `original_entitlement_end` | ISO-8601 UTC | Yes | End before extension |
| `extended_entitlement_end` | ISO-8601 UTC | Yes | End after extension |
| `cumulative_supply_disruption_sec` | Integer | Yes | Total disruption seconds that triggered extension |
| `extension_threshold_sec` | Integer | Yes | P_CAEO_EXTENSION_THRESHOLD value at time of extension |
| `timestamp` | ISO-8601 UTC | Yes | When extension applied |

**Commercial boundary:** This is NOT a financial event. No money moves. No billing adjustment. Access window extends only (INV-CAEO-10).

> **ESR Parity Attestation (CUSTOMER_ENTITLEMENT_EXTENDED):**
> - `connection_id` — ESR required. Build spec required. MATCH.
> - `customer_id` — ESR required. Build spec required. MATCH.
> - `original_entitlement_end` — ESR required. Build spec required. MATCH.
> - `extended_entitlement_end` — ESR required. Build spec required. MATCH.
> - `cumulative_supply_disruption_sec` — ESR required. Build spec required. MATCH.
> - `extension_threshold_sec` — ESR required. Build spec required. MATCH.
> - `timestamp` — ESR required. Build spec required. MATCH.
> - `source_service` — auto-injected by HttpRoutingPublisher at dispatch time. Not in application payload. Not emitted by handler code.

**Replay:** FACT — replay-safe.

---

## §5 — Event Consumption Rules

### §5.0 — OS Signal → ESR Event → Handler Mapping Table

| OS Signal (§8 Reads-From) | ESR Event Name | Source Service | CAES Endpoint | Transitions Triggered |
|---|---|---|---|---|
| Customer recharge confirmed | CUSTOMER_RECHARGE_CONFIRMED | CRV | POST /access/customer-recharge-confirmed | T1 (with CL_CONNECTION_ACTIVATED), T3, or entitlement update in BLOCKED_BY_SUPPLY |
| Customer recharge expired | CUSTOMER_RECHARGE_EXPIRED | CRV | POST /access/customer-recharge-expired | T2 (with extension/grace evaluation), or entitlement update in BLOCKED_BY_SUPPLY |
| Customer payment reversed | CUSTOMER_PAYMENT_REVERSED | CRV | POST /access/customer-payment-reversed | T6, or entitlement invalidation in BLOCKED_BY_SUPPLY |
| Connection activated (supply restored) | CL_CONNECTION_ACTIVATED | CLS | POST /access/connection-activated | T1, T1-edge, T5a, T5b |
| Connection paused (supply lost) | CL_CONNECTION_PAUSED | CLS | POST /access/connection-paused | T4 |

### Consumed event: CUSTOMER_RECHARGE_CONFIRMED

| Field | Value |
|---|---|
| Source service | CRV (customer-recharge-validator-svc) |
| Endpoint | POST /access/customer-recharge-confirmed |
| Required fields | connection_id, customer_id, plan_id, amount_paise, entitlement_start, entitlement_end, gateway_transaction_id, confirmed_at |

**Inbound ESR payload (ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Connection receiving recharge |
| `customer_id` | UUID | Yes | Customer who recharged |
| `plan_id` | String | Yes | Plan identifier |
| `amount_paise` | Integer | Yes | Amount in paise |
| `entitlement_start` | ISO-8601 UTC | Yes | Entitlement period start |
| `entitlement_end` | ISO-8601 UTC | Yes | Entitlement period end |
| `gateway_transaction_id` | String | Yes | Payment gateway reference |
| `confirmed_at` | ISO-8601 UTC | Yes | Confirmation timestamp |

> **ESR Field Name Attestation (CUSTOMER_RECHARGE_CONFIRMED):** All field names verified against ESR v2.19: connection_id, customer_id, plan_id, amount_paise, entitlement_start, entitlement_end, gateway_transaction_id, confirmed_at. MATCH — no stale names.

| Processing | (1) If no CAES record exists for connection_id: discard. CAES record does not exist before CL_CONNECTION_ACTIVATED. Log RECHARGE_BEFORE_ACTIVATION. Return 200. (2) If CAES record exists and state = BLOCKED and supply_state = ACTIVE: execute T3 — set state = ENABLED, reset cumulative_supply_disruption = 0, emit CAEO_ACCESS_STATE_CHANGED, emit access-enable intent. (2b) If CAES record exists and state = ENABLED and grace_window_end IS NOT NULL and grace_window_end > now: Cancel grace_expiry_check timer. Clear grace_window_end. Update entitlement fields (entitlement_start, entitlement_end, payment_reference_id, plan_id from new recharge). Reset cumulative_supply_disruption = 0. State remains ENABLED. No CAEO_ACCESS_STATE_CHANGED emitted (no state change). Log GRACE_WINDOW_CANCELLED_BY_RECHARGE. (3) If state = BLOCKED_BY_SUPPLY: update entitlement data, remain in BLOCKED_BY_SUPPLY (supply dominates). Entitlement will be evaluated at supply restoration (T5a). |
| State impact | May trigger T3 (BLOCKED → ENABLED). |
| Idempotency key | event_id + connection_id |

### Consumed event: CUSTOMER_RECHARGE_EXPIRED

| Field | Value |
|---|---|
| Source service | CRV (customer-recharge-validator-svc) |
| Endpoint | POST /access/customer-recharge-expired |
| Required fields | connection_id, customer_id, expired_entitlement_end, detected_at |

**Inbound ESR payload (ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Connection whose entitlement expired |
| `customer_id` | UUID | Yes | Customer |
| `expired_entitlement_end` | ISO-8601 UTC | Yes | The entitlement end time that has passed |
| `detected_at` | ISO-8601 UTC | Yes | When expiry was detected |

> **ESR Field Name Attestation (CUSTOMER_RECHARGE_EXPIRED):** All field names verified against ESR v2.19: connection_id, customer_id, expired_entitlement_end, detected_at. MATCH — no stale names.

| Processing | (1) If state = ENABLED and supply_state = ACTIVE: evaluate T2 with locked evaluation order — extension check first, grace window second, access block last. (2) If state = BLOCKED_BY_SUPPLY: entitlement_end has passed but supply dominates — update entitlement_end, remain in BLOCKED_BY_SUPPLY. (3) If already BLOCKED: discard. |
| State impact | May trigger T2 (ENABLED → BLOCKED) or T7 (extension). |
| Idempotency key | event_id + connection_id |

### Consumed event: CUSTOMER_PAYMENT_REVERSED

| Field | Value |
|---|---|
| Source service | CRV (customer-recharge-validator-svc) |
| Endpoint | POST /access/customer-payment-reversed |
| Required fields | connection_id, customer_id, original_transaction_id, reversal_reason, reversed_at |

**Inbound ESR payload (ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Connection affected |
| `customer_id` | UUID | Yes | Customer |
| `original_transaction_id` | String | Yes | Original payment gateway transaction |
| `reversal_reason` | Enum: CHARGEBACK / FRAUD / GATEWAY_ERROR | Yes | Reason for reversal. **Verified against ESR v2.19.** OS Appendix A references stale names (e.g., BANK_REVERSAL). Build spec uses ESR-canonical enum. |
| `reversed_at` | ISO-8601 UTC | Yes | When reversal occurred |

> **ESR Field Name Attestation (CUSTOMER_PAYMENT_REVERSED):** All field names verified against ESR v2.19: connection_id, customer_id, original_transaction_id, reversal_reason (CHARGEBACK/FRAUD/GATEWAY_ERROR), reversed_at. MATCH — no stale names.

| Processing | (1) Match reversal to active entitlement: WHERE customer_access_states.connection_id = event.connection_id AND customer_access_states.payment_reference_id = event.original_transaction_id AND access_state IN (ENABLED, BLOCKED_BY_SUPPLY). If no match: reversed payment does not correspond to active entitlement (already superseded). Log REVERSAL_NO_MATCH. Discard. **Field mapping:** event.original_transaction_id maps to customer_access_states.payment_reference_id. Same semantic identifier under different names. (2) If state = ENABLED and supply_state = ACTIVE: execute T6 — set state = BLOCKED, emit CAEO_ACCESS_STATE_CHANGED, emit access-block intent. (3) If state = BLOCKED_BY_SUPPLY: invalidate entitlement, remain in BLOCKED_BY_SUPPLY. Will resolve to BLOCKED on supply restoration. |
| State impact | May trigger T6 (ENABLED → BLOCKED). |
| Idempotency key | event_id + connection_id |

### Consumed event: CL_CONNECTION_ACTIVATED

| Field | Value |
|---|---|
| Source service | CLS (connection-svc) |
| Endpoint | POST /access/connection-activated |
| Required fields | connection_id, customer_id, csp_id, zone_id, activation_source, activated_at |

**Inbound ESR payload (ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Activated connection |
| `customer_id` | UUID | Yes | Connection's customer |
| `csp_id` | UUID | Yes | Assigned CSP at activation |
| `zone_id` | String | Yes | Connection's zone |
| `activation_source` | Enum: INITIAL / RESUME | Yes | Whether from install (INITIAL) or recharge resume (RESUME). Per CLS-B4 canonical enum. |
| `activated_at` | ISO-8601 UTC | Yes | Timestamp of ACTIVE state entry |

> **ESR Field Name Attestation (CL_CONNECTION_ACTIVATED):** All field names verified against ESR v2.19: connection_id, customer_id, csp_id, zone_id, activation_source (INITIAL/RESUME), activated_at. MATCH — no stale names.

**CRV Entitlement Query Contract (T1/T1-edge only):**

Request: `GET /customer-recharge/connection/{connectionId}/current-entitlement`
Authorization: ServiceAuthorizationFilter (caller = access-entitlement-svc)

Response 200 (valid entitlement exists):

| CRV Response Field | Type | Maps to (customer_access_states) |
|---|---|---|
| entitlement_start | ISO-8601 UTC | entitlement_start |
| entitlement_end | ISO-8601 UTC | entitlement_end AND original_entitlement_end (both set to same value at T1) |
| gateway_transaction_id | String | payment_reference_id |
| plan_id | String | plan_id |

Field mapping note: CRV uses gateway_transaction_id. CAES stores as payment_reference_id. Same semantic field.

Response 404 (no valid entitlement): Empty body. T1-edge fires — state = BLOCKED.
Response 503 / timeout (CRV unavailable): CAES returns 503. No CAES record created. Modulith retries. See §8.

| Processing | **Two paths:** (A) No CAES record exists — initial activation. 1. Query CRV: GET /customer-recharge/connection/{connectionId}/current-entitlement. 2. If CRV returns 200 with valid entitlement (entitlement_end > now): T1 — create CAES record, state = ENABLED. Populate entitlement fields per CRV response contract above: entitlement_start, entitlement_end, original_entitlement_end (= entitlement_end), payment_reference_id (= gateway_transaction_id), plan_id. 3. If CRV returns 404 (no valid entitlement): T1-edge — create CAES record, state = BLOCKED. entitlement_start, entitlement_end, original_entitlement_end, payment_reference_id, plan_id all NULL. 4. If CRV is unreachable: return 503. Spring Modulith retries CL_CONNECTION_ACTIVATED. Do NOT create CAES record on CRV failure. Do NOT default to BLOCKED. (B) CAES record exists in BLOCKED_BY_SUPPLY — supply restoration. Accumulate disruption. Check entitlement: if valid, T5a (→ ENABLED); if expired, T5b (→ BLOCKED, with extension check). |
| State impact | T1, T1-edge, T5a, or T5b. |
| Idempotency key | event_id + connection_id |

### Consumed event: CL_CONNECTION_PAUSED

| Field | Value |
|---|---|
| Source service | CLS (connection-svc) |
| Endpoint | POST /access/connection-paused |
| Required fields | connection_id, csp_id, zone_id, pause_trigger, paused_at, pause_episode_count |

**Inbound ESR payload (ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Paused connection |
| `csp_id` | UUID | Yes | Assigned CSP |
| `zone_id` | String | Yes | Connection's zone |
| `pause_trigger` | Enum: RECHARGE_EXPIRED | Yes | Pause reason |
| `paused_at` | ISO-8601 UTC | Yes | Timestamp of PAUSED state entry |
| `pause_episode_count` | Integer | Yes | Count of PAUSED episodes including this one |

> **ESR Field Name Attestation (CL_CONNECTION_PAUSED):** All field names verified against ESR v2.19: connection_id, csp_id, zone_id, pause_trigger, paused_at, pause_episode_count. MATCH — no stale names.

| Processing | Execute T4. Record prior_access_state. Record supply_disruption_start. Set state = BLOCKED_BY_SUPPLY. Emit CAEO_ACCESS_STATE_CHANGED. Entitlement clock continues running. |
| State impact | T4 (any → BLOCKED_BY_SUPPLY). |
| Idempotency key | event_id + connection_id |

---

## §6 — Command Interface

> **AGENT RULE:** CAES has no external command endpoints for state manipulation. All inputs are inbound events. No admin override for access state or entitlement extension.

| Command | Available? | Notes |
|---|---|---|
| Manual access grant | NO | All access via events only. |
| Manual access block | NO | All blocks via events only. |
| Manual entitlement extension | NO | Extension is deterministic from verified disruption only (INV-CAEO-07). |
| Force state transition | NO | State resolved from authoritative inputs. |

**Query interface (read-only):**

| Endpoint | Purpose | Consumer |
|---|---|---|
| GET /access/connection/{connectionId}/state | Current resolved access state | Projection layer, customer app, SRS |
| GET /access/connection/{connectionId}/entitlement | Current entitlement details | Projection layer |

---

## §6B — Read Interface

> **AGENT RULE:** Read endpoints are query-only. They must NEVER mutate state, publish events, or trigger side effects. They read from the service's own PostgreSQL — no cross-service reads.

| Endpoint | HTTP method + path | Caller | Response payload | Notes |
|---|---|---|---|---|
| Connection Access Status | GET /entitlement/connection/{connection_id}/status | Customer App (API Gateway, JWT/OAuth), Ops | data: { connection_id, access_state, last_recharge_at, recharge_expiry_at, plan_name }. metadata: { data_freshness: last entitlement event timestamp for this connection, last_updated_at: ISO-8601, service: "access-entitlement-svc", version: "v1" } | Current access state for a connection. **Suppression (Customer App):** Internal blocking reasons suppressed. Customer sees "active" (ENABLED) or "recharge needed" (BLOCKED) — BLOCKED_BY_SUPPLY is never exposed to Customer App; customer sees "recharge needed" or a supply-related message, not the internal state name. Ops callers receive full payload including raw access_state. |

**Standard response envelope:** All read endpoints return `{ data: {...}, metadata: { data_freshness, last_updated_at, service, version } }`. `data_freshness` is the timestamp of the last entitlement event affecting the returned connection. `last_updated_at` is the query execution timestamp.

**Authorization:** All read endpoints require valid JWT/OAuth token from API Gateway. connection_id in path must belong to the authenticated caller's scope. Customer App callers can only read their own connections. Mismatch → 403.

**Freshness:** Data freshness is derived from the last entitlement event for the queried connection_id.

**Error handling:**
- connection_id not found → 404 + LOG_CONNECTION_NOT_FOUND.
- Unauthorized scope mismatch → 403 + LOG_UNAUTHORIZED_SCOPE.

---

## §7 — Idempotency Rules

| Key | Scope | Table | Behavior on duplicate |
|---|---|---|---|
| event_id + entity_id | All inbound events | processed_events | Return 200, log, discard. No state change. |
| connection_id | CAES record creation | customer_access_states (unique) | T1/T1-edge: reject if record exists. Supply restoration handled via T5a/T5b path. |
| payment_reference_id | Entitlement record | entitlement_records | Reject duplicate payment for same connection. |

---

## §8 — Failure Handling

| Failure | Detection | Response | Recovery |
|---|---|---|---|
| Inbound event payload invalid | Semantic validation per §5 | Return 400. Log. Do not process. | Sender retries with valid payload. |
| DB write failure | JPA exception | Transaction rolls back. No event emitted. Return 500. | Spring Modulith retry. |
| Event emission failure | HttpRoutingPublisher timeout | Spring Modulith outbox retry. | Automatic retry by Modulith. |
| Concurrent events (recharge + pause) | Multiple events in same processing window | Resolve from current CL OS supply truth after applying full event set (INV-CAEO-11). | Deterministic — no manual intervention. |
| Entitlement expiry timer drift | Timer fires slightly before/after exact expiry | Grace window parameter absorbs drift. If P_CAEO_GRACE_WINDOW = 0, slight early check is acceptable — re-check on next tick. | Timer granularity tuning. |
| CRV unavailable | No customer recharge events arriving | CAES state unchanged. Entitlement expiry timer handles access block. | CRV recovery restores event flow. |
| CRV query failure at T1 | HTTP timeout or 5xx from CRV | Return 503. Do not create CAES record. Log LOG_CRV_QUERY_FAILURE. | Spring Modulith retries CL_CONNECTION_ACTIVATED. CRV recovery unblocks. |

---

## §9 — Persistence Model

### 9.1 — State Store (mutable — owned by this service)

| Table | Purpose | Primary key | Audit? |
|---|---|---|---|
| customer_access_states | Per-connection resolved access state | connection_id (unique) | Yes |
| entitlement_records | Entitlement period tracking (archive of current + past) | id (UUID) | Yes |

### 9.2 — Event Publication (Spring Modulith managed)

| Table | Purpose |
|---|---|
| event_publication | Outbox for published events. |
| event_publication_archive | Completed events archived. |

### 9.3 — Idempotency Store

| Table | Purpose | Primary key |
|---|---|---|
| processed_events | Deduplication of inbound events | (event_id, entity_id) |

### 9.4 — Flyway Migration Sequence

| Version | Migration | Description |
|---|---|---|
| V1__create_customer_access_states | DDL | Create customer_access_states table with indexes |
| V2__create_entitlement_records | DDL | Create entitlement_records table with indexes |
| V3__create_processed_events | DDL | Create processed_events table |
| V4__create_audit_trigger | DDL | Audit trigger on customer_access_states, entitlement_records |

---

## §10 — Recovery Behavior

### 10.1 — Automatic Recovery (No Human Intervention)

| Scenario | Recovery mechanism |
|---|---|
| Service restart mid-transaction | Spring Modulith replays. processed_events prevents duplicate processing. |
| Failed outbound event dispatch | Modulith retries from event_publication. |
| State drift from missed events | State recomputable from two authoritative inputs: current entitlement validity and current CL OS supply state (INV-CAEO-12). |

### 10.2 — State Reconstruction (Ops Runbook)

| Scenario | Procedure |
|---|---|
| Access state corruption | Reconstruct from current entitlement_end vs now + current CL OS supply state. CAES state is always derivable from these two inputs. |
| Entitlement record mismatch | Reconstruct from CUSTOMER_RECHARGE_CONFIRMED events on Event Bus. |

### 10.3 — Partition Key

**Partition key:** `connection_id` — all CAES events partition by connection. CAES is connection-level governance, not CSP-level.

---

## §11 — Conformance Test Specification

### 11.1 — State machine tests

| Test ID | Description | Input | Expected |
|---|---|---|---|
| SM-CAES-01 | T1: activation with valid recharge → ENABLED | CL_CONNECTION_ACTIVATED + valid entitlement | State = ENABLED |
| SM-CAES-02 | T1-edge: activation without recharge → BLOCKED | CL_CONNECTION_ACTIVATED, no entitlement | State = BLOCKED, captive portal intent emitted |
| SM-CAES-03 | T2: recharge expiry → BLOCKED | CUSTOMER_RECHARGE_EXPIRED, no extension qualification | State = BLOCKED |
| SM-CAES-04 | T3: recharge on blocked → ENABLED | CUSTOMER_RECHARGE_CONFIRMED on BLOCKED state | State = ENABLED, disruption counter reset |
| SM-CAES-05 | T4: supply loss → BLOCKED_BY_SUPPLY | CL_CONNECTION_PAUSED | State = BLOCKED_BY_SUPPLY, prior_access_state saved |
| SM-CAES-06 | T5a: supply restored, entitlement valid → ENABLED | CL_CONNECTION_ACTIVATED, entitlement valid | State = ENABLED, disruption accumulated |
| SM-CAES-07 | T5b: supply restored, entitlement expired → BLOCKED | CL_CONNECTION_ACTIVATED, entitlement expired | State = BLOCKED (with extension check) |
| SM-CAES-08 | T6: payment reversal → BLOCKED | CUSTOMER_PAYMENT_REVERSED | State = BLOCKED |
| SM-CAES-09 | T7: extension applies at T2 | Expiry with cumulative >= threshold | Entitlement extended, T2 deferred |
| SM-CAES-10 | T7: extension applies at T5b | Supply restored, expired, disruption >= threshold | Extended, resolves to ENABLED |
| SM-CAES-11 | Supply dominates — PAUSED overrides BLOCKED | CUSTOMER_RECHARGE_EXPIRED during BLOCKED_BY_SUPPLY | State remains BLOCKED_BY_SUPPLY |
| SM-CAES-12 | T4 from BLOCKED state | CL_CONNECTION_PAUSED when state = BLOCKED | State = BLOCKED_BY_SUPPLY, prior_access_state = BLOCKED |
| SM-CAES-13 | T6 reversal for superseded payment → discard | Recharge A (active), then Recharge B (supersedes A — new active entitlement), then CUSTOMER_PAYMENT_REVERSED for A. | Reversal for A does not match active entitlement B (payment_reference_id mismatch). Log REVERSAL_NO_MATCH. Discard. No T6 — reversal doesn't match active entitlement B. State unchanged. |

### 11.2 — Event emission tests

| Test ID | Description | Expected |
|---|---|---|
| EE-CAES-01 | Every state transition emits CAEO_ACCESS_STATE_CHANGED | Event with previous_state, new_state, transition_id |
| EE-CAES-02 | Extension emits CUSTOMER_ENTITLEMENT_EXTENDED | Event with original and extended end dates |
| EE-CAES-03 | No financial fields in extension event | Schema validation — no amount fields |

### 11.3 — Idempotency tests

| Test ID | Description | Expected |
|---|---|---|
| ID-CAES-01 | Duplicate event_id discarded | Return 200, no state change |
| ID-CAES-02 | Duplicate CL_CONNECTION_ACTIVATED (same connection) | No duplicate CAES record |
| ID-CAES-03 | Replayed events produce same state | State recomputable from truth |

### 11.4 — Boundary violation tests

| Test ID | Description | Expected |
|---|---|---|
| BV-CAES-01 | CSP RECHARGE_CONFIRMED sent to CAES | Rejected (403 or no endpoint) |
| BV-CAES-02 | Manual extension attempt | Rejected (no endpoint exists) |
| BV-CAES-03 | Write to CL OS attempted | Rejected (no outbound endpoint) |

### 11.5 — Schema invention tests

| Test ID | Description | Expected |
|---|---|---|
| SI-CAES-01 | No fields beyond ESR contract | Schema validation pass |
| SI-CAES-02 | Only 2 authorized events dispatched externally | Event authority check pass |

### 11.6 — Authorization tests

| Test ID | Description | Expected |
|---|---|---|
| AU-CAES-01 | Only authorized callers per endpoint | ServiceAuthorizationFilter rejects unauthorized |
| AU-CAES-02 | CAES emits only its 2 authorized events | Event authority check pass |

### 11.7 — Cross-Service Chain Integration Tests

| Chain | Tests | CAES Role |
|---|---|---|
| Chain 2 (Customer Access) | 2.1–2.10 | CAES consumes CRV events, emits access state to SRS + projection layer |

### 11.8 — Adversarial Scenarios

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|---|---|---|---|
| ADV-CAES-01 | CUSTOMER_RECHARGE_CONFIRMED and CL_CONNECTION_PAUSED arrive simultaneously — entitlement valid but supply down. | Both events enter the processing pipeline in the same window. Recharge would trigger T3 (BLOCKED → ENABLED), but pause would trigger T4 (→ BLOCKED_BY_SUPPLY). If T3 executes first and T4 second, customer flickers to ENABLED then immediately to BLOCKED_BY_SUPPLY. If T4 executes first, customer stays in BLOCKED_BY_SUPPLY with updated entitlement. | **INV-CAEO-11 (Concurrency Resolution):** `guardConcurrencyResolution()` reads authoritative CL OS supply state at resolution time, not from triggering event. After applying the full concurrent event set, CL OS = PAUSED → resolved state is BLOCKED_BY_SUPPLY regardless of entitlement. **INV-CAEO-08 (Dual Truth):** Supply-level cut dominates. Entitlement is preserved but supply down = BLOCKED_BY_SUPPLY. | (1) Send CUSTOMER_RECHARGE_CONFIRMED and CL_CONNECTION_PAUSED within <10ms for same connection. (2) Assert final state = BLOCKED_BY_SUPPLY. (3) Assert entitlement_end is populated (entitlement preserved, not erased — INV-CAEO-06). (4) Assert exactly one CAEO_ACCESS_STATE_CHANGED with new_state = BLOCKED_BY_SUPPLY (no phantom ENABLED flicker emitted to consumers). |
| ADV-CAES-02 | CUSTOMER_PAYMENT_REVERSED arrives after CL_CONNECTION_PAUSED — double block (entitlement revoked + supply down). | Connection is in BLOCKED_BY_SUPPLY (from T4). Payment reversal arrives. T6 requires state = ENABLED + supply = ACTIVE, but current state is BLOCKED_BY_SUPPLY. If T6 were to fire, it would invalidate entitlement. On supply restoration, T5b would find expired entitlement and resolve to BLOCKED — correct. But if T6 is incorrectly skipped because state != ENABLED, entitlement survives supply restoration and customer gets free access. | **INV-CAEO-08 (Dual Truth):** Resolved state depends on BOTH supply AND entitlement. **§5 CUSTOMER_PAYMENT_REVERSED processing rule (3):** "If state = BLOCKED_BY_SUPPLY: invalidate entitlement, remain in BLOCKED_BY_SUPPLY. Will resolve to BLOCKED on supply restoration." Entitlement invalidation executes regardless of supply state. | (1) Set up connection in ENABLED state. (2) Send CL_CONNECTION_PAUSED → assert BLOCKED_BY_SUPPLY. (3) Send CUSTOMER_PAYMENT_REVERSED → assert state remains BLOCKED_BY_SUPPLY, but entitlement_end is nullified / entitlement record status = REVERSED. (4) Send CL_CONNECTION_ACTIVATED → assert T5b resolves to BLOCKED (not ENABLED). (5) Assert no access-enable intent emitted at step 4. |
| ADV-CAES-03 | CL_CONNECTION_ACTIVATED arrives for connection with no CAES record — activation before CAEO instantiation. CRV returns no entitlement. | CLS activates a connection and dispatches CL_CONNECTION_ACTIVATED. CAES has no record for this connection_id. CAES queries CRV: GET /customer-recharge/connection/{connectionId}/current-entitlement. CRV returns no valid entitlement (customer has not recharged yet). | **§5 CL_CONNECTION_ACTIVATED processing path (A):** "No CAES record exists — initial activation. Query CRV. CRV returns no valid entitlement → T1-edge fires, state = BLOCKED." **INV-CAEO-12 (Idempotency):** State recomputable from two inputs — no entitlement + ACTIVE supply = BLOCKED. Record is always created. | (1) Send CL_CONNECTION_ACTIVATED for connection_id with no CAES record. CRV returns no entitlement. (2) Assert T1-edge fires, CAES record created with state = BLOCKED. (3) Assert CAEO_ACCESS_STATE_CHANGED emitted with new_state = BLOCKED, transition_id = T1-edge. (4) Assert access-block intent emitted (captive portal). (5) Subsequently send CUSTOMER_RECHARGE_CONFIRMED → assert T3 fires and state transitions to ENABLED. |

### 11.8b — Cross-Verifier Adversarial Scenarios

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|---|---|---|---|
| XV-CAES-01 | CUSTOMER_RECHARGE_CONFIRMED arrives for connection in BLOCKED_BY_SUPPLY — recharge during supply outage. | Connection is in BLOCKED_BY_SUPPLY (supply is down, CL OS = PAUSED). CRV emits CUSTOMER_RECHARGE_CONFIRMED with valid entitlement timestamps. CAES receives the event. A naive implementation might execute T3 (BLOCKED → ENABLED) because a valid recharge arrived. But T3's precondition requires CL OS = ACTIVE. Since supply is PAUSED, T3 cannot fire. The handler updates the entitlement data (entitlement_start, entitlement_end, payment_reference_id) on the CAES record but does NOT transition state — connection remains BLOCKED_BY_SUPPLY. The entitlement is preserved (INV-CAEO-06) and will be evaluated when supply restores (CL_CONNECTION_ACTIVATED triggers T5a: BLOCKED_BY_SUPPLY → ENABLED if entitlement is still valid). | **INV-CAEO-08 (Dual Truth):** Customer access requires BOTH supply active AND entitlement valid. Supply-level cut dominates. BLOCKED_BY_SUPPLY persists regardless of entitlement changes while CL OS = PAUSED. **INV-CAEO-06 (Entitlement Preservation):** Entitlement is preserved through supply interruption — entitlement_end is updated, not erased. **§5 CUSTOMER_RECHARGE_CONFIRMED processing rule (3):** "If state = BLOCKED_BY_SUPPLY: update entitlement data, remain in BLOCKED_BY_SUPPLY (supply dominates). Entitlement will be evaluated at supply restoration (T5a)." | (1) Set up connection in ENABLED state with valid entitlement. (2) Send CL_CONNECTION_PAUSED → assert state = BLOCKED_BY_SUPPLY. (3) Send CUSTOMER_RECHARGE_CONFIRMED with new entitlement (new plan, extended entitlement_end). (4) Assert state remains BLOCKED_BY_SUPPLY (no transition to ENABLED). (5) Assert entitlement_end updated to new value from the recharge (entitlement preserved). (6) Assert NO CAEO_ACCESS_STATE_CHANGED emitted at step 4 (no state change). (7) Send CL_CONNECTION_ACTIVATED → assert T5a fires, state transitions to ENABLED (new entitlement is valid). (8) Assert CAEO_ACCESS_STATE_CHANGED emitted with new_state = ENABLED. |
| XV-CAES-02 | Grace window timer fires but P165 was updated to 0 between scheduling and firing — config change during grace. | Connection is ENABLED. P165 = 300 (5 minutes grace). CUSTOMER_RECHARGE_EXPIRED arrives. T2 evaluation: extension check fails (not enough disruption), grace window check: P165 > 0, so grace_window_end = entitlement_end + 300s is set. Timer grace_expiry_check is scheduled. Before the timer fires, ops updates P165 to 0 via config (e.g., disabling grace windows system-wide). Timer fires at grace_window_end. The timer handler checks: has a new CUSTOMER_RECHARGE_CONFIRMED arrived during the grace window? No. The timer executes deferred T2: ENABLED → BLOCKED. The question is whether the timer should honor the original P165 = 300 (under which it was scheduled) or the new P165 = 0 (which would mean no grace should have been offered). | **§3.2 T2 evaluation order (locked):** Grace window is SCHEDULED, not re-evaluated. Once grace_window_end is set and the timer is registered, the grace period is committed. The timer fires at the scheduled time and checks one condition: "if no new CUSTOMER_RECHARGE_CONFIRMED received since grace started." It does NOT re-read P165. The grace was legitimately granted under the config that was active when CUSTOMER_RECHARGE_EXPIRED arrived. **§3.3 Schema:** grace_window_end is persisted on the customer_access_states record. The timer references this persisted value, not the live P165 parameter. **INV-CAEO-07 (Extension from verified disruption only):** This invariant governs extensions, not grace windows — but the same principle applies: once a timer is scheduled, its firing is deterministic. | (1) Set P165 = 300 (5 min grace). (2) Set up connection in ENABLED with entitlement approaching expiry. (3) Send CUSTOMER_RECHARGE_EXPIRED → assert grace_window_end set, connection remains ENABLED. (4) Update P165 to 0 via config. (5) Allow grace_expiry_check timer to fire at original grace_window_end. (6) Assert deferred T2 executes: state transitions ENABLED → BLOCKED. (7) Assert CAEO_ACCESS_STATE_CHANGED emitted with transition_id = T2. (8) Assert access-block intent emitted. (9) Assert the grace period honored was 300s (original P165), not 0 (updated P165). |
| XV-CAES-03 | Two CL_CONNECTION_PAUSED events arrive for same connection — duplicate pause. | CLS emits CL_CONNECTION_PAUSED for connection-3. CAES processes it: T4 fires (ENABLED → BLOCKED_BY_SUPPLY), supply_disruption_start recorded, prior_access_state = ENABLED, CAEO_ACCESS_STATE_CHANGED emitted. Due to CLS retry (Spring Modulith outbox replay), or a network duplicate, a second CL_CONNECTION_PAUSED arrives for the same connection_id with the same event_id. Alternatively, CLS sends two pause events with different event_ids (e.g., pause trigger re-evaluated). If processed, the second pause would re-execute T4. Since current state is already BLOCKED_BY_SUPPLY, T4 from BLOCKED_BY_SUPPLY → BLOCKED_BY_SUPPLY is a same-state transition. A naive implementation might reset supply_disruption_start to the second event's timestamp, erasing accrued disruption time and reducing the customer's eventual entitlement extension. | **INV-CAEO-12 (Idempotency):** `guardIdempotency()` — processed_events dedup (event_id + connection_id). If event_id matches, return 200, log, discard. **§11.9 Concurrency Correctness (Pair 10):** CLS cannot emit ACTIVATED and PAUSED simultaneously for the same connection (sequential state machine). But duplicate PAUSED events can arrive via retry. **§3.2 T4:** T4 is defined as "ENABLED or BLOCKED → BLOCKED_BY_SUPPLY." BLOCKED_BY_SUPPLY → BLOCKED_BY_SUPPLY is not a defined transition. State resolution: current state is already BLOCKED_BY_SUPPLY and supply_state = PAUSED — no material change. Handler detects no state change, returns 200, no CAEO_ACCESS_STATE_CHANGED emitted. supply_disruption_start is NOT reset. | (1) Set up connection in ENABLED state. (2) Send CL_CONNECTION_PAUSED (event_id = E1). Assert T4 fires: BLOCKED_BY_SUPPLY, supply_disruption_start = T0, CAEO_ACCESS_STATE_CHANGED emitted. (3) Send duplicate CL_CONNECTION_PAUSED (event_id = E1). Assert processed_events dedup: return 200, no processing, no state change. (4) Send second CL_CONNECTION_PAUSED with different event_id = E2 (CLS retry with new ID). Assert state already BLOCKED_BY_SUPPLY — no defined transition. Return 200, no CAEO_ACCESS_STATE_CHANGED. (5) Assert supply_disruption_start still = T0 (NOT reset to E2's timestamp). (6) Assert cumulative_supply_disruption_sec unchanged. (7) Send CL_CONNECTION_ACTIVATED → assert T5a fires, disruption calculated from T0 (original), not from E2's timestamp. |

### 11.9 — Concurrency Correctness Proof (CAES-1.4A)

**Conclusion:** NOT order-independent. SERIALIZABLE isolation required (SELECT FOR UPDATE per connection_id).

**Proof method:** Enumerate all realistic concurrent event pairs for same connection. Test both processing orders. Compare final states.

**Cross-dimension pairs (entitlement event + supply event) — ALL PASS:**

| # | Event X | Event Y | X→Y Final State | Y→X Final State | Order-Independent? |
|---|---------|---------|-----------------|-----------------|-------------------|
| 1 | CUSTOMER_RECHARGE_CONFIRMED | CL_CONNECTION_PAUSED | BLOCKED_BY_SUPPLY | BLOCKED_BY_SUPPLY | YES |
| 2 | CUSTOMER_RECHARGE_EXPIRED | CL_CONNECTION_ACTIVATED | BLOCKED | BLOCKED | YES |
| 3 | CUSTOMER_RECHARGE_CONFIRMED | CL_CONNECTION_ACTIVATED | ENABLED | ENABLED | YES |
| 4 | CUSTOMER_RECHARGE_EXPIRED | CL_CONNECTION_PAUSED | BLOCKED_BY_SUPPLY | BLOCKED_BY_SUPPLY | YES |
| 5 | CUSTOMER_PAYMENT_REVERSED | CL_CONNECTION_PAUSED | BLOCKED_BY_SUPPLY | BLOCKED_BY_SUPPLY | YES |
| 6 | CUSTOMER_PAYMENT_REVERSED | CL_CONNECTION_ACTIVATED | BLOCKED | BLOCKED | YES |

**Why cross-dimension pairs are safe:** Each event updates one dimension only (entitlement OR supply). Final resolved state depends on latest truth of BOTH dimensions. Processing order doesn't affect which truth is "latest" — both get applied.

**Same-dimension pairs — 2 FAIL:**

| # | Event X | Event Y | X→Y Final (supply=ACTIVE) | Y→X Final (supply=ACTIVE) | Order-Independent? | Realistic? |
|---|---------|---------|---------------------------|---------------------------|-------------------|------------|
| 7 | RECHARGE_CONFIRMED | RECHARGE_EXPIRED | BLOCKED | ENABLED | **NO** | YES — customer recharges at expiry boundary |
| 8 | RECHARGE_CONFIRMED | PAYMENT_REVERSED | BLOCKED | ENABLED | **NO** | YES — gateway confirms then reverses (fraud) |
| 9 | RECHARGE_EXPIRED | PAYMENT_REVERSED | BLOCKED | BLOCKED | YES | YES |
| 10 | CONNECTION_ACTIVATED | CONNECTION_PAUSED | BLOCKED_BY_SUPPLY | ENABLED | **NO** | NO — CLS sequential state machine prevents simultaneous emission for same connection |

**Why same-dimension pairs fail:** Both events update the SAME dimension. "Last write wins" — but which is "last" depends on processing order. Pair 7: if CONFIRMED processes last → ENABLED; if EXPIRED processes last → BLOCKED. Opposite outcomes.

**Pair 10 excluded:** CLS cannot emit ACTIVATED and PAUSED simultaneously for the same connection_id (CLS has sequential state machine with single-writer guarantee). Not a realistic concurrent scenario.

**Decision: Option A — SERIALIZABLE.**

Every CAES event handler acquires `SELECT FOR UPDATE` on `customer_access_states WHERE connection_id = :connectionId` at transaction start. This serializes all concurrent events per connection, making processing order deterministic (first to acquire lock wins, second blocks until first commits). Cost: minor contention under high concurrent recharge activity for same connection — acceptable given per-connection event rate is low.

### 11.10 — Grace Window Tests (CAES-5.17A)

| Test ID | Description | Input | Expected |
|---|---|---|---|
| GW-CAES-01 | Grace expires with no recharge → BLOCKED | CUSTOMER_RECHARGE_EXPIRED arrives, P165 > 0, grace_expiry_check timer fires with no intervening CUSTOMER_RECHARGE_CONFIRMED | grace_window_end set to entitlement_end + P165. Connection remains ENABLED during grace. On timer fire: deferred T2 executes → state = BLOCKED, CAEO_ACCESS_STATE_CHANGED emitted with transition_id = T2, access-block intent emitted. |
| GW-CAES-02 | Recharge during grace → path (2b): timer cancelled, remains ENABLED | CUSTOMER_RECHARGE_EXPIRED arrives, P165 > 0, grace window starts (state = ENABLED, grace_window_end set). CUSTOMER_RECHARGE_CONFIRMED arrives before grace_window_end. | Path (2b) fires: grace_expiry_check timer is cancelled. grace_window_end cleared to NULL. Entitlement fields updated from new recharge. cumulative_supply_disruption reset to 0. State remains ENABLED (no state change — no CAEO_ACCESS_STATE_CHANGED emitted). Log GRACE_WINDOW_CANCELLED_BY_RECHARGE. No T2 fires. No access-block intent. |

### 11.11 — Pre-Code Translation Validation Checklist

> **AGENT RULE:** Before generating any implementation code from this spec, the agent must verify all 8 items below. If any item fails, stop and flag — do not generate code.

| # | Check | How to verify | Status |
|---|---|---|---|
| 1 | Every §3.2 transition has a corresponding handler in §5 | Map each trigger event to its §5 consumed event processing block | Required |
| 2 | Every §4 emitted event has ESR Parity Attestation | Check field-by-field attestation exists after each §4 payload table | Required |
| 3 | Every §5 consumed event field list matches ESR v2.19 | Cross-ref §5 required fields against ESR event registry | Required |
| 4 | All PENDING AMENDMENT markers are documented in §12 | Search for "PENDING AMENDMENT" — each must have a §12 entry | Required |
| 5 | §4.0 Emitted Event Parity Table has no UNRESOLVED gaps | All events accounted for; PENDING items have §12 tracking | Required |
| 6 | §5.0 OS Signal Mapping covers all OS §8 Reads-From entries | Each OS input signal has a corresponding ESR event and handler | Required |
| 7 | All invariants (§1) have test coverage in §11 | Map INV-CAEO-* to at least one test in §11.1–§11.9 | Required |
| 8 | §3.3 schema supports every field referenced in §5 processing rules | Every column written by a handler exists in customer_access_states or entitlement_records | Required |

---

## §12 — Open Issues

| ID | Description | Status |
|---|---|---|
| EX-06 | Captive portal content/UX — BLOCKING. CAES emits access-block/enable intent but captive portal rendering is product decision. Build spec describes state machine and events. Portal integration section blocked until EX-06 resolved. | Blocked — Product owns. |
| SCAFFOLD-GAP-01 | RESOLVED — Scaffold v2.12 S13 now includes CL_CONNECTION_ACTIVATED and CL_CONNECTION_PAUSED (5 consumed events). | RESOLVED. |
| OI-CAEO-03-IMPL | RMS routing for both events (CAEO_ACCESS_STATE_CHANGED and CUSTOMER_ENTITLEMENT_EXTENDED) — BLOCKED until Visibility OS v1.2 amendment locked. SRS routing immediately buildable. | Blocked — Satyam owns amendment. |
| OS-ENUM-01 | OS §6 T5a references activation_source = RECHARGE_CONFIRMED which is not in ESR-locked enum (INITIAL/RESUME). Build spec uses RESUME per ESR. OS amendment needed to align with ESR canonical enum. | Flag for Satyam. |
| CAES-1.4A | Concurrency model: **SERIALIZABLE (Option A)**. Order-independence proof attempted per SD instruction. Cross-dimension pairs (entitlement × supply) are order-independent (6/6 pass). Same-dimension pairs fail: (1) RECHARGE_CONFIRMED + RECHARGE_EXPIRED → order determines ENABLED vs BLOCKED, (2) RECHARGE_CONFIRMED + PAYMENT_REVERSED → same failure. These are realistic concurrent scenarios (customer recharges at expiry boundary, or gateway confirms then reverses). **Resolution:** All CAES event handlers must acquire per-connection_id pessimistic lock (SELECT FOR UPDATE on customer_access_states) at transaction start. Sequential consistency guaranteed. See §11.9 for full truth table. | RESOLVED — Option A (SERIALIZABLE). |

---

## §13 — Version History

| Version | Date | Summary |
|---|---|---|
| v1.0 | March 21, 2026 | Initial build spec from CAEO v1.0. 3 states (ENABLED, BLOCKED, BLOCKED_BY_SUPPLY), 7 transitions + T1-edge, 2 emitted events, 5 consumed events (3 from CRV, 2 from CLS), 2 parameters. Full invariant checklist (12 invariants), boundary prohibitions, state model with dual-truth resolution, entitlement extension mechanism, concurrency resolution rule, idempotency, failure handling, persistence model, recovery, conformance tests. EX-06 captive portal UX blocks enforcement lever integration. |
| v1.0.1 | March 22, 2026 | Mechanical fixes: (1) CAEO_ACCESS_STATE_CHANGED payload — added ESR field mapping note: transition_reason = transition_id + ':' + trigger_event (compound string serialization for ESR compliance, e.g., 'T2:CUSTOMER_RECHARGE_EXPIRED'). (2) supply_state field — formalized as: ⚠ PENDING AMENDMENT — ESR-SUPPLY-STATE. supply_state field on CAEO_ACCESS_STATE_CHANGED is beyond ESR v2.19 minimum payload. ESR amendment pending. Consumers tolerate unknown fields per EV-03. No build-stop — additive and backward-compatible. |
| v1.1 | March 22, 2026 | **CAES-1.4A (Concurrency — SERIALIZABLE)** + **CAES-5.17A (Grace Window Timer).** CAES-1.4A: Order-independence proof completed — cross-dimension pairs (6/6) pass, same-dimension pairs 7+8 fail. Resolution: SELECT FOR UPDATE per connection_id on customer_access_states at every handler's transaction start. Full truth table in §11.9 (10 CONC test cases). §12 CAES-1.4A resolved. CAES-5.17A: §3.2 T2 grace window — timer-driven deferred T2 when P165 > 0. §2C grace_expiry_check timer. §3.4 P165 updated. §11.10 2 grace window tests. |
| v1.2.1 | March 23, 2026 | **FIX-01 (Option A): CRV query at T1.** Eliminated pre-activation local entitlement storage. CAES now queries CRV synchronously at T1/T1-edge (GET /customer-recharge/connection/{connectionId}/current-entitlement) to determine entitlement validity on initial activation. CRV query endpoint added to §2B dependency declaration. §5 CUSTOMER_RECHARGE_CONFIRMED processing rule (1) changed: no CAES record → discard (was: store locally). §5 CL_CONNECTION_ACTIVATED path (A) rewritten: query CRV, T1 on valid, T1-edge on invalid, 503+retry on CRV failure. §8 CRV query failure row added. §0 updated: no local entitlement data before activation. ADV-CAES-03 updated to reflect CRV query path. **FIX-03: SCAFFOLD-GAP-01 resolved** — Scaffold v2.12 S13 already includes 5 consumed events. §12 SCAFFOLD-GAP-01 marked RESOLVED. |
| v1.3 | March 23, 2026 | **3-fix NF hardening pass.** FIX-NF-01: CRV synchronous query carve-out in §2 — §2 prohibition row updated to exempt T1 CRV entitlement query (read-only, not event dispatch). §2B CRV query endpoint updated: explicit RestClient usage, exempt from HttpRoutingPublisher prohibition. FIX-NF-02: CRV query response contract added to §5 CL_CONNECTION_ACTIVATED handler — full request/response spec (200/404/503), field mapping table (CRV response → customer_access_states columns), gateway_transaction_id → payment_reference_id semantic mapping note. Path (A) steps 2–3 updated with explicit field population from contract. FIX-NF-03: ESR version on cover page updated from v2.13 to v2.16 to match attestation references throughout spec. |
| v1.2 | March 23, 2026 | **9-fix structural hardening pass.** FIX-02: RMS added as consumer of both emitted events (PENDING AMENDMENT — Visibility OS v1.2 OI-CAEO-03). FIX-04: CUSTOMER_PAYMENT_REVERSED reversal matching rewritten with explicit field mapping (event.original_transaction_id → customer_access_states.payment_reference_id), REVERSAL_NO_MATCH discard path, SM-CAES-13 test added. FIX-05: 6 structural patterns — OS Reference column on §3.2, §4.0 Emitted Event Parity Table, ESR Parity Attestations on both emitted events, §5.0 OS Signal→ESR Event→Handler Mapping Table, §11.11 Pre-Code Translation Validation Checklist, formalized PENDING AMENDMENT markers. FIX-07: Grace window recharge handler path (2b) — cancel grace timer on mid-grace recharge, GW-CAES-02 updated. FIX-08: source_service annotation (HttpRoutingPublisher auto-inject) on both emitted events. FIX-09: supply_state PENDING AMENDMENT formalized with standard marker format (ESR-SUPPLY-STATE). OS-AMEND-01: T5a activation_source enum stale in OS, build spec correct per ESR, §12 OS-ENUM-01 added. VH-01: reversal_reason enum verified against ESR v2.19, OS Appendix A stale names noted. VH-02: All consumed event field names attested against ESR v2.19 — 5/5 events MATCH. |

---

## Sign-Off

| Role | Name | Date | Status |
|---|---|---|---|
| System Designer (SD2) | Adit | 2026-03-24 | APPROVED |
| Cross-review (SD1) | Mukul | — | Pending |
| Architecture gate | Satyam | — | Pending |

---

## No Invention Declaration (MANDATORY — Hard Gate)

> I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every state, event, transition, guard, and parameter in this spec has direct authority in CAEO v1.0 (LOCKED). If any behaviour was unclear in the OS, I have flagged it as an open item — I have not filled the gap with spec-layer invention.

**Signed:** Adit (SD2) | **Date:** 2026-03-24
**Cross-reviewed:** _______________ (Mukul, SD1) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

## OS → Spec Trace Table (MANDATORY — Template v2.5)

> Every state, event, transition, and parameter in this spec traces to CAEO v1.0 (LOCKED).

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| State: ENABLED | §3.1 | CAEO v1.0 §4.1 | TRACED |
| State: BLOCKED | §3.1 | CAEO v1.0 §4.1 | TRACED |
| State: BLOCKED_BY_SUPPLY | §3.1 | CAEO v1.0 §4.1 | TRACED |
| Emitted: CAEO_ACCESS_STATE_CHANGED | §4 | CAEO v1.0 §7.2 | TRACED |
| Emitted: CUSTOMER_ENTITLEMENT_EXTENDED | §4 | CAEO v1.0 §7.2 | TRACED |
| Inbound: CL_CONNECTION_ACTIVATED | §5 | CAEO v1.0 §7.1 | TRACED |
| Inbound: CUSTOMER_RECHARGE_CONFIRMED | §5 | CAEO v1.0 §7.1 | TRACED |
| Inbound: CUSTOMER_RECHARGE_EXPIRED | §5 | CAEO v1.0 §7.1 | TRACED |
| Inbound: CUSTOMER_PAYMENT_REVERSED | §5 | CAEO v1.0 §7.1 | TRACED |
| Inbound: CL_CONNECTION_PAUSED | §5 | CAEO v1.0 §7.1 | TRACED |
| Transition T1: [none] → ENABLED (activation with valid entitlement) | §3.2 | CAEO v1.0 §4.2 | TRACED |
| Transition T1-edge: [none] → BLOCKED (activation without valid entitlement) | §3.2 | CAEO v1.0 §4.2 | TRACED |
| Transition T2: ENABLED → BLOCKED (entitlement expired) | §3.2 | CAEO v1.0 §4.2 | TRACED |
| Transition T3: BLOCKED → ENABLED (entitlement recharged) | §3.2 | CAEO v1.0 §4.2 | TRACED |
| Transition T4: ENABLED → BLOCKED_BY_SUPPLY (connection paused) | §3.2 | CAEO v1.0 §4.2 | TRACED |
| Transition T5a: BLOCKED_BY_SUPPLY → ENABLED (connection resumed, valid entitlement) | §3.2 | CAEO v1.0 §4.2 | TRACED |
| Transition T5b: BLOCKED_BY_SUPPLY → BLOCKED (connection resumed, no entitlement) | §3.2 | CAEO v1.0 §4.2 | TRACED |
| Transition T6: ENABLED → BLOCKED (payment reversed) | §3.2 | CAEO v1.0 §4.2 | TRACED |
| Grace window behavior (T2 deferred when P165 > 0) | §3.2 | CAEO v1.0 §4.3 | TRACED |
| SERIALIZABLE concurrency model (SELECT FOR UPDATE) | §3 | CAEO v1.0 §4.4 | TRACED |
| CRV synchronous query at T1 (entitlement validation on activation) | §5 | CAEO v1.0 §4.2 (Option A locked) | TRACED |
| Param: P163 (CAEO_ENTITLEMENT_VALIDITY_WINDOW) | §3.4 | CAEO v1.0 §5 | TRACED |
| Param: P164 (CAEO_ENTITLEMENT_EXTENSION_DURATION) | §3.4 | CAEO v1.0 §5 | TRACED |
| Param: P165 (CAEO_GRACE_WINDOW_DURATION) | §3.4 | CAEO v1.0 §5 | TRACED |
| OS-ENUM-01: T5a activation_source enum stale in OS | §12 | CAEO v1.0 §Appendix A | GAP — OI-CAEO-OS-ENUM-01 (flag for Satyam; build spec uses ESR canonical enum) |

---

**Gate conditions — all must be true before sign-off is valid:**
- [x] §12 is CLEAR of build-blocking issues (OI-CAEO-03-IMPL blocked by Visibility OS v1.4 — not a build blocker)
- [x] No placeholder text remains anywhere in the document
- [x] No bracketed fill markers remain in any section
- [x] Every §8 failure row has a structured log code specified
- [x] Every §1 invariant has an enforcement mechanism and violation pattern specified
- [x] §2C Approved Inputs is complete — no unlisted input types
- [x] §2C Timer Detail is complete (grace_expiry_check timer documented)
- [x] §3.4 Parameter Bindings lists every SPR parameter this service reads
- [x] Every §4 event has Classification (CANONICAL/INTERNAL) and Replay safety specified
- [x] Every §5 consumed event has State derivation and Semantic validation specified
- [x] Every §5 endpoint has an authorization check specified
- [x] Every §5 endpoint has an idempotency check specified
- [x] §9.4 Flyway migrations listed with exact file names
- [x] §11.7 Chain test coverage declared (Chain 7 — Customer Access)
- [x] No Invention Declaration — signed by SD2, OS→Spec trace table complete (1 GAP flagged, non-blocking for build)

**Spec status:** APPROVED FOR BUILD — pending Satyam architecture gate sign-off and Mukul cross-review. OS-ENUM-01 gap flagged for Satyam.
