# CRV-SPEC-01 — Customer Recharge Validator Surface Spec v1.0

**Status:** LOCKED
**Lock Date:** March 19, 2026
**Type:** Surface spec — named system surface, not a service, not an OS, not a flow spec.
**Surface:** CUSTOMER_RECHARGE_VALIDATOR
**Upstream:** Payment gateway (customer-facing payment processor)
**Downstream:** CAES (Customer Access Entitlement Service — CAEO v1.0)
**Governing OS:** CAEO v1.0 (consumer of events emitted by this surface)

---

## §1 Purpose

Customer recharge payments arrive from a payment gateway. The gateway speaks its own protocol, uses its own field names, and has its own confirmation/failure semantics. No Wiom service should consume gateway-native events directly — that creates coupling to a specific gateway vendor and embeds translation logic in every consumer.

CUSTOMER_RECHARGE_VALIDATOR exists to solve one problem: **translate payment gateway truths into canonical Wiom events so that CAEO (and only CAEO) can consume them without knowing anything about the payment gateway.**

### §1.1 Architectural Rationale

CUSTOMER_RECHARGE_VALIDATOR exists because Payment & Settlement OS v1.4 (PS) governs CSP-side settlement money only. PS does not own customer recharge receipt truth, customer entitlement timestamps, or customer-side payment reversals. No existing service in the RA (v2.6) has authority over customer payment events. This surface is the minimum viable upstream for CAEO without creating a full Customer Billing Service prematurely.

### §1.2 Parallel to RECHARGE_VALIDATOR

This surface mirrors RECHARGE_VALIDATOR (CSP recharge) in architectural role:

| | RECHARGE_VALIDATOR | CUSTOMER_RECHARGE_VALIDATOR |
|---|---|---|
| **Domain** | CSP 30-day recharge cycle | Customer prepaid recharge (₹23/1-day, ₹565/28-day, ₹690/35-day) |
| **Consumer** | CLS (Connection Lifecycle Service) | CAES (Customer Access Entitlement Service) |
| **Events** | RECHARGE_EXPIRED, RECHARGE_CONFIRMED | CUSTOMER_RECHARGE_CONFIRMED, CUSTOMER_RECHARGE_EXPIRED, CUSTOMER_PAYMENT_REVERSED |
| **State store** | None | None |
| **Business logic** | None — canonicalization only | None — canonicalization only |

Both are canonicalization bridges. Neither is a service. Neither owns state.

---

## §2 Authority Boundary

### What this surface MAY do

1. **Ingest** upstream payment gateway webhooks/callbacks for customer recharge events
2. **Validate** format and structural integrity of incoming payment data
3. **Map** gateway-native fields to canonical Wiom event schema fields
4. **Emit** exactly three canonical Fact events onto the event bus:
   - `CUSTOMER_RECHARGE_CONFIRMED`
   - `CUSTOMER_RECHARGE_EXPIRED`
   - `CUSTOMER_PAYMENT_REVERSED`
5. **Reject** malformed, duplicate, or unverifiable gateway inputs (with structured rejection logging)

### What this surface may NOT do

1. **Compute** entitlement timestamps — `entitlement_start` and `entitlement_end` are payment gateway truths, passed through. The validator does not calculate plan duration from plan_id.
2. **Compute** plan pricing, plan duration, or plan eligibility — product/commercial authority.
3. **Decide** reversal eligibility — gateway determines whether a reversal is valid. Validator passes through the reversal fact.
4. **Apply** grace periods — CAEO authority (P_CAEO_GRACE_WINDOW).
5. **Apply** entitlement extensions — CAEO authority (CAEO_LEVER_EXTEND_ENTITLEMENT).
6. **Store** canonical state — this surface has no canonical state store per RA §1.2. It may maintain operational scheduling state (expiry schedule table, §6) which is reconstructible from the event log.
7. **Emit** events beyond the three listed above — any expansion requires a formal RA amendment.
8. **Consume** events from other services — this surface is a producer only. It does not subscribe to the event bus.

**Mutation guard:** If this surface ever needs business logic beyond canonicalization (e.g., plan rules, eligibility checks, refund computation), it must be retired and replaced by a formal Customer Billing Service with its own OS, state store, and RA entry. Do not let this surface absorb business logic incrementally.

---

## §3 Upstream Contract (Payment Gateway → Validator)

### §3.1 Ingest Mechanism

The payment gateway delivers events to the validator via webhook callback (HTTPS POST). The validator exposes a single ingest endpoint per event type.

| Gateway Event Type | Validator Endpoint | Description |
|---|---|---|
| Payment success | `/ingest/recharge-confirmed` | Customer payment received and confirmed by gateway |
| Entitlement expiry | `/ingest/recharge-expired` | Customer entitlement period ended without renewal |
| Payment reversal | `/ingest/payment-reversed` | Gateway-initiated reversal (chargeback, fraud, gateway error) |

### §3.2 Required Gateway Payload Fields

The gateway must supply the following fields. Field names are gateway-specific — the validator maps them to canonical schema.

**For payment success (→ CUSTOMER_RECHARGE_CONFIRMED):**

| Gateway Field | Type | Required | Description |
|---|---|---|---|
| gateway_transaction_id | string | Yes | Gateway's unique transaction reference |
| connection_identifier | string | Yes | Wiom connection_id or mapping key |
| customer_identifier | string | Yes | Wiom customer_id or mapping key |
| plan_code | string | Yes | Plan identifier (maps to Wiom plan_id) |
| amount | decimal | Yes | Amount paid in INR |
| currency | string | Yes | Must be "INR" |
| entitlement_start_utc | ISO 8601 | Yes | When access entitlement begins |
| entitlement_end_utc | ISO 8601 | Yes | When access entitlement expires |
| payment_status | string | Yes | Must be "SUCCESS" or equivalent |
| gateway_timestamp | ISO 8601 | Yes | Gateway-side event timestamp |

**For entitlement expiry (→ CUSTOMER_RECHARGE_EXPIRED):**

| Gateway Field | Type | Required | Description |
|---|---|---|---|
| connection_identifier | string | Yes | Wiom connection_id or mapping key |
| customer_identifier | string | Yes | Wiom customer_id or mapping key |
| entitlement_end_utc | ISO 8601 | Yes | The expired entitlement's original end timestamp |
| gateway_timestamp | ISO 8601 | Yes | Gateway-side event timestamp |

**Note on expiry source:** Entitlement expiry is NOT received from the gateway. CRV owns expiry detection via scheduled check (§6.1). The gateway webhook endpoint for expiry (`/ingest/recharge-expired`) exists only as a discard sink — any gateway-push expiry events are logged and discarded to prevent duplicate emissions. The entitlement_end timestamp used for expiry detection was received at CUSTOMER_RECHARGE_CONFIRMED time.

**For payment reversal (→ CUSTOMER_PAYMENT_REVERSED):**

| Gateway Field | Type | Required | Description |
|---|---|---|---|
| gateway_transaction_id | string | Yes | The original transaction being reversed |
| connection_identifier | string | Yes | Wiom connection_id or mapping key |
| customer_identifier | string | Yes | Wiom customer_id or mapping key |
| reversal_reason_code | string | Yes | Gateway reason (mapped to Wiom reversal_reason enum) |
| gateway_timestamp | ISO 8601 | Yes | Gateway-side event timestamp |

### §3.3 Gateway Abstraction

The validator abstracts the specific gateway vendor. If Wiom switches payment gateways, only the validator's ingest mapping changes — no downstream service (CAES, RMS, SR OS) is affected. This is the primary value of the canonicalization layer.

**Gateway vendor is not named in this spec.** The ingest mapping (gateway field names → canonical field names) is a configuration artifact maintained by engineering, not a governance document.

---

## §4 Validation Rules

The validator applies structural validation before emitting canonical events. Validation is format/integrity checking, not business logic.

### §4.1 Common Validation (all event types)

| Rule | Check | On Failure |
|---|---|---|
| V-01 | connection_identifier resolves to a valid Wiom connection_id | Reject — log `INVALID_CONNECTION` |
| V-02 | customer_identifier resolves to a valid Wiom customer_id | Reject — log `INVALID_CUSTOMER` |
| V-03 | connection_id and customer_id are associated (customer owns this connection) | Reject — log `CONNECTION_CUSTOMER_MISMATCH` |
| V-04 | gateway_timestamp is valid ISO 8601 and not in the future (beyond clock skew tolerance) | Reject — log `INVALID_TIMESTAMP` |
| V-05 | Payload is structurally complete (all required fields present, correct types) | Reject — log `MALFORMED_PAYLOAD` |

### §4.2 CUSTOMER_RECHARGE_CONFIRMED Validation

| Rule | Check | On Failure |
|---|---|---|
| V-10 | amount > 0 and currency = "INR" | Reject — log `INVALID_AMOUNT` |
| V-11 | plan_code maps to a known Wiom plan_id | Reject — log `UNKNOWN_PLAN` |
| V-12 | entitlement_start_utc < entitlement_end_utc | Reject — log `INVALID_ENTITLEMENT_WINDOW` |
| V-13 | gateway_transaction_id is not already processed (idempotency check) | Discard silently — log `DUPLICATE_TRANSACTION` |
| V-14 | payment_status = "SUCCESS" or gateway equivalent | Reject — log `NON_SUCCESS_STATUS` |

### §4.3 CUSTOMER_RECHARGE_EXPIRED Validation

| Rule | Check | On Failure |
|---|---|---|
| V-20 | entitlement_end_utc is in the past or within clock skew tolerance | Reject — log `PREMATURE_EXPIRY` |

### §4.4 CUSTOMER_PAYMENT_REVERSED Validation

| Rule | Check | On Failure |
|---|---|---|
| V-30 | gateway_transaction_id references a previously confirmed transaction | Reject — log `UNKNOWN_TRANSACTION` |
| V-31 | reversal_reason_code maps to Wiom reversal_reason enum (GATEWAY_REVERSAL, FRAUD_DETECTED, CHARGEBACK) | Reject — log `UNKNOWN_REVERSAL_REASON` |

### §4.5 Rejection Handling

All rejections are logged to the append-only audit trail (Snowflake via Fivetran CDC) with:
- Rejection timestamp
- Gateway event type
- Rejection reason code
- Full gateway payload (for debugging)
- connection_id / customer_id if resolvable

Rejections do not produce canonical events. No downstream service is notified of a rejected gateway input. Rejection patterns are monitored via ops alerting (not governed by this spec — ops responsibility).

---

## §5 Canonical Event Emission

### §5.1 Field Mapping

After validation passes, the validator maps gateway fields to canonical event schema and emits onto the event bus.

**CUSTOMER_RECHARGE_CONFIRMED**

| Canonical Field | Source | Notes |
|---|---|---|
| connection_id | Resolved from connection_identifier | UUID |
| customer_id | Resolved from customer_identifier | UUID |
| plan_id | Mapped from plan_code | Wiom plan identifier |
| amount_paid | gateway amount field | Decimal, INR |
| entitlement_start | entitlement_start_utc | Passed through, not computed |
| entitlement_end | entitlement_end_utc | Passed through, not computed |
| payment_reference_id | gateway_transaction_id | String — gateway's reference |
| source_service | "CUSTOMER_RECHARGE_VALIDATOR" | Hardcoded |
| timestamp | ISO 8601 | Validator emission time |

**CUSTOMER_RECHARGE_EXPIRED**

| Canonical Field | Source | Notes |
|---|---|---|
| connection_id | Resolved from connection_identifier | UUID |
| customer_id | Resolved from customer_identifier | UUID |
| entitlement_end | entitlement_end_utc | The expired entitlement's original end |
| source_service | "CUSTOMER_RECHARGE_VALIDATOR" | Hardcoded |
| timestamp | ISO 8601 | Validator emission time |

**CUSTOMER_PAYMENT_REVERSED**

| Canonical Field | Source | Notes |
|---|---|---|
| connection_id | Resolved from connection_identifier | UUID |
| customer_id | Resolved from customer_identifier | UUID |
| payment_reference_id | gateway_transaction_id | The reversed transaction |
| reversal_reason | Mapped from reversal_reason_code | Enum: GATEWAY_REVERSAL, FRAUD_DETECTED, CHARGEBACK |
| source_service | "CUSTOMER_RECHARGE_VALIDATOR" | Hardcoded |
| timestamp | ISO 8601 | Validator emission time |

### §5.2 Event Class

All three events are **Fact** class (ESR EC-01). They record completed reality. Safe to replay for state reconstruction. Consumers (CAES) may use them to reconstruct access state without side effects.

### §5.3 Event Bus Emission

Events are published through Spring ApplicationEventPublisher, routed via HTTP Routing Registry (Backend Architecture v2.0). Each event carries the base envelope schema per ESR §1.

Partition key: `connection_id` — ensures all events for a given connection are ordered within the same partition, consistent with CL OS event ordering.

### §5.4 Idempotency

The validator is the idempotency boundary for payment events. If the gateway sends the same transaction twice (same gateway_transaction_id), the validator discards the duplicate (V-13). Downstream services (CAES) do not need to independently deduplicate — the validator guarantees at-most-once canonical emission per gateway transaction.

**Exception:** CUSTOMER_RECHARGE_EXPIRED has no gateway_transaction_id. Idempotency for expiry is based on (connection_id + entitlement_end) tuple — if an expiry event for the same connection and same entitlement end has already been emitted, discard.

---

## §6 Expiry Mechanism

Entitlement expiry is not a gateway-push event. CRV owns expiry detection and emission.

### §6.1 Expiry Ownership (Locked)

**CRV owns expiry emission via scheduled check.** The payment gateway is not relied upon to push expiry notifications.

| Responsibility | Owner | Rationale |
|---|---|---|
| Confirm payment | Gateway | Gateway is authoritative for "money received" |
| Confirm reversal | Gateway | Gateway is authoritative for "money reversed" |
| Detect entitlement expiry | CRV | CRV is authoritative for "entitlement period ended" — using the entitlement_end timestamp the gateway provided at confirmation time |

**Why CRV, not gateway:**
- **Reliability:** If the gateway fails to push an expiry callback, the customer retains internet access past plan end. That is a silent failure with no system-side detection. CRV scheduled check means Wiom controls the expiry trigger.
- **Vendor portability:** Not all gateways support proactive expiry webhooks. Owning the schedule internally makes the gateway contract simpler — gateway only needs to confirm payments and reversals.
- **Consistency:** RECHARGE_VALIDATOR (CSP-side) already owns expiry detection internally. Same pattern.

**Locked rule:** Gateway expiry webhooks, if received, are discarded. CRV does not process gateway-push expiry events. Only CRV's scheduled check emits CUSTOMER_RECHARGE_EXPIRED. This prevents duplicate expiry events and timing inconsistencies.

### §6.2 Scheduled Check Rules

- The schedule scans at a frequency of at most P_CRV_EXPIRY_CHECK_INTERVAL (default: 60 seconds)
- The scan compares current time against entitlement_end timestamps received in prior CUSTOMER_RECHARGE_CONFIRMED events
- This is a **time comparison only** — the entitlement_end value was set by the payment gateway at confirmation time, not computed by the validator
- The validator maintains an **expiry schedule table** (connection_id, entitlement_end) — this is operational scheduling state, not canonical state (INV-CRV-03). Entries are added on CUSTOMER_RECHARGE_CONFIRMED emission and removed on CUSTOMER_RECHARGE_EXPIRED emission or CUSTOMER_PAYMENT_REVERSED emission.
- If the schedule table is lost, it is rebuilt from the latest CUSTOMER_RECHARGE_CONFIRMED event per connection_id in the event log.

### §6.3 Idempotency for Expiry

Expiry idempotency is based on the (connection_id, entitlement_end) tuple. If an expiry event for the same connection and same entitlement end has already been emitted, the scheduled check skips it. This prevents duplicate emission on overlapping scan cycles.

---

## §7 Invariants

| ID | Invariant |
|---|---|
| **INV-CRV-01** | Canonicalization only. This surface performs format validation and canonical event emission. It does not compute entitlement timestamps, plan durations, reversal eligibility, grace periods, or extensions. If any of these are ever needed at this layer, the surface must be retired and replaced by a formal Customer Billing Service. |
| **INV-CRV-02** | Three events maximum. This surface may emit only CUSTOMER_RECHARGE_CONFIRMED, CUSTOMER_RECHARGE_EXPIRED, and CUSTOMER_PAYMENT_REVERSED. Any expansion requires a formal RA amendment. |
| **INV-CRV-03** | No canonical state. This surface does not own canonical state per RA §1.2. It may maintain operational scheduling state (the expiry schedule table, §6) which is reconstructible from the event log (latest CUSTOMER_RECHARGE_CONFIRMED per connection_id). Operational scheduling state is not governed by any OS and is not part of the canonical state domain. |
| **INV-CRV-04** | Idempotent emission. Each gateway transaction produces at most one canonical event. Duplicate gateway inputs are discarded, not re-emitted. |
| **INV-CRV-05** | Gateway abstraction. No downstream service (CAES, RMS, SRS) is exposed to gateway-native field names, protocols, or vendor-specific semantics. If the gateway vendor changes, only this surface's ingest mapping changes. |
| **INV-CRV-06** | Rejection is silent downstream. Rejected gateway inputs are logged but do not produce canonical events. No downstream service is notified of validation failures. Rejection monitoring is ops responsibility. |
| **INV-CRV-07** | Terminological separation. Events emitted by this surface use the `CUSTOMER_RECHARGE_` or `CUSTOMER_PAYMENT_` prefix. These are distinct from RECHARGE_VALIDATOR events (RECHARGE_EXPIRED, RECHARGE_CONFIRMED) which are CSP recharge events. No ambiguous terminology. |
| **INV-CRV-08** | CRV owns expiry. Entitlement expiry is detected and emitted by CRV's scheduled check, not by the payment gateway. Gateway-push expiry events, if received, are discarded. This prevents duplicate expiry emissions and removes dependency on gateway vendor expiry capability. |

---

## §8 Non-Goals

This surface does NOT:

- **Govern customer access state** — CAEO v1.0 (CAES) authority
- **Govern connection lifecycle** — CL OS v1.1 (CLS) authority
- **Govern CSP recharge** — RECHARGE_VALIDATOR authority
- **Process refunds or credits** — no refund mechanism exists at this layer. Refunds are a future billing concern.
- **Enforce payment collection** — gateway responsibility. Validator does not retry failed payments.
- **Determine plan eligibility or plan rules** — product/commercial authority
- **Communicate with customers** — CAEO owns access state communication; product owns payment receipt communication
- **Communicate with CSPs** — customer recharge is invisible to CSPs (CAEO INV-CAEO-05)

---

## §9 Parameters

| ID | Parameter | Default | Range | Description |
|---|---|---|---|---|
| P-CRV-01 | P_CRV_EXPIRY_CHECK_INTERVAL | 60 seconds | 10–300 seconds | Frequency of scheduled expiry scan (§6.2). Lower = faster captive portal activation on expiry. Higher = less compute load. Only applies if gateway does not push expiry webhooks. |
| P-CRV-02 | P_CRV_CLOCK_SKEW_TOLERANCE | 30 seconds | 0–120 seconds | Maximum allowed future timestamp from gateway before rejection (V-04). Accounts for clock drift between gateway and Wiom infrastructure. |

**SPR registration:** These parameters should be registered in SPR at lock time. P-numbers TBD.

---

## §10 Operational Monitoring (Non-Governed)

This section is advisory, not governed. Ops owns alerting thresholds and escalation.

| Signal | What to Watch | Concern |
|---|---|---|
| Rejection rate | % of gateway inputs rejected per hour | High rate → gateway integration issue or fraud pattern |
| Duplicate rate | % of gateway inputs discarded as duplicates | High rate → gateway retry storm or misconfiguration |
| Emission latency | Time from gateway webhook receipt to canonical event emission | High latency → validator processing bottleneck |
| Expiry scan lag | Delay between entitlement_end and CUSTOMER_RECHARGE_EXPIRED emission | High lag → customer retains access past plan end |
| Gateway downtime | Gap in gateway webhook delivery | No events → customers paying but validator doesn't know |

---

## §11 Open Items

| ID | Description | Owner | Blocking? |
|---|---|---|---|
| OI-CRV-01 | Gateway vendor selection and webhook contract — define the specific gateway integration (field names, authentication, retry policy, webhook signing). This spec is gateway-agnostic; the integration config is engineering-owned. | Tech / Engineering | Yes — blocks implementation |
| OI-CRV-02 | ~~Expiry source decision~~ **RESOLVED in v1.0r1:** CRV owns expiry via scheduled check. Gateway expiry webhooks discarded. See §6.1. | — | Resolved |
| OI-CRV-03 | SPR registration — P-CRV-01 and P-CRV-02. Assign P-numbers at lock time. | Founder | No — non-blocking for spec lock |
| OI-CRV-04 | RA amendment — add CUSTOMER_RECHARGE_VALIDATOR to RA §1.1 Service Registry as named system surface, with the 3 authorized events. Coordinated with CAEO RA amendment (CAEO Appendix C). | Founder | Yes — blocks formal registry entry |
| OI-CRV-05 | Resolver implementation — connection_identifier and customer_identifier resolution from gateway-native identifiers to Wiom UUIDs (V-01, V-02). Define the lookup mechanism. | Engineering | Yes — blocks validation rules |

---

## §12 Version History

| Version | Date | Status | Changes | Author |
|---|---|---|---|---|
| v1.0 | 2026-03-19 | DRAFT | Initial surface spec. Canonicalization-only constraint locked. 3 events, 7 invariants, 2 parameters, 5 open items. Expiry mechanism defined (dual-source: gateway push or scheduled scan). Gateway abstraction as core value proposition. | Satyam / Claude |
| v1.0r1 | 2026-03-19 | DRAFT | Consultant review — 2 fixes. (1) Stateless wording corrected: "no canonical state; may maintain operational scheduling state reconstructible from event log." INV-CRV-03 and §2 authority boundary updated. (2) Expiry ownership locked: CRV owns expiry via scheduled check. Gateway expiry webhooks discarded. §6 rewritten. INV-CRV-08 added. OI-CRV-02 resolved. Invariant count 7 → 8. | Satyam / Claude / Consultant |
| **v1.0** | **2026-03-19** | **LOCKED** | **12 sections. 3 events, 8 invariants, 2 parameters, 14 validation rules. Canonicalization-only constraint locked. CRV owns expiry emission. Gateway abstraction as core value. Locked concurrently with CAEO v1.0.** | **Satyam (Founder Lock)** |

---

*CRV-SPEC-01 — Customer Recharge Validator Surface Spec v1.0 — LOCKED — March 19, 2026 — Wiom Internal*
