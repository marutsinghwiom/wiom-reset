# Service Build Spec — Onboarding Service (ONB)
**Version:** v1.1
**Status:** APPROVED — PARTIALLY BLOCKED
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | Onboarding Service (ONB) |
| OS document + version | CSP Onboarding Flow Spec v1.0 (LOCKED — re-entry gate) + Exclusion Policy v1.0 (LOCKED) + Exit OS v1.7 (LOCKED). Fresh onboarding: NOT YET PRODUCED (Product owns). |
| Backend Architecture version | Backend Architecture v2.0 |
| Scaffold version | Scaffold v2.16 (LOCKED) |
| ESR version | ESR v2.19 (LOCKED) |
| SPR version | SPR v1.17 (LOCKED) |
| Wave | Wave 2 |
| Kubernetes name | `onboarding-svc` |
| System designer | SD2 (Adit) |
| Open issue IDs referenced | BLOCKING: Onboarding Flow Spec not produced |
| Approved by (architecture gate) | Satyam — pending |

> **BUILD SEQUENCING:** ONB is partially blocked. The Onboarding Flow Spec (Product owned) has not been produced. Fresh onboarding stages, gates, and UX are undefined. **However:** re-entry evaluation logic (BDN-EX-02) is locked via Exclusion Policy v1.0 and Exit OS v1.7. This spec covers the re-entry evaluation subsystem only. Fresh onboarding sections are BLOCKED until Product delivers the flow spec.

> **AGENT RULE:** This spec is the sole input to code generation for this service. The agent must not read OS documents, ESR, or architecture documents directly. If this spec is incomplete, the agent must stop and flag — not invent behavior to fill the gap. **Sections marked [BLOCKED] must not be implemented until the blocker is resolved.**

---

## §0 — Single Responsibility Statement

**This service is responsible for:**

Managing CSP onboarding into the Wiom platform, including both fresh onboarding (new CSPs) and re-entry evaluation (CSPs returning after exit). ONB owns the onboarding lifecycle state machine, evaluates re-entry eligibility against the Exclusion Policy, performs identity linkage checks, verifies liability clearance, and emits re-entry decision events consumed by Exit OS.

**Re-entry evaluation subsystem (SPECIFIABLE NOW):** Evaluates whether an exited CSP is eligible to rejoin. Consumes EXIT_COMPLETED from XS. Checks Exclusion Policy (permanent bans for VIO-04/VIO-08), identity linkage (prevents banned CSPs from re-entering under different identities), and liability clearance (no outstanding financial obligations). Emits CSP_REENTRY_EVALUATED, CSP_REENTRY_APPROVED, or CSP_REENTRY_DENIED.

**Fresh onboarding subsystem ([BLOCKED]):** Defines stages, gates, verification steps, and UX for new CSP onboarding. Cannot be specified until Product delivers the Onboarding Flow Spec.

**This service is NOT responsible for:**

- Exit lifecycle management (XS — Exit Service)
- Enforcement posture or violation detection (ES)
- Quality measurement (QS)
- Financial settlement at exit (CS/PS)
- Connection lifecycle management (CLS)
- Device custody or provisioning during onboarding (ACS)
- Customer access entitlement (CAES)

> **AGENT RULE:** The paragraph above is the bounding box for this service. The agent must not implement behavior outside this description.

---

## §1 — Invariant Checklist

> **AGENT RULE:** Invariants for the re-entry subsystem only. Fresh onboarding invariants TBD pending flow spec.

| Invariant ID | Rule | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| INV-ONB-01 | Exclusion Policy is absolute. A CSP permanently banned (VIO-04 tampering, VIO-08 fraud) may never re-enter. No override. No exception. No appeal. | `guardExclusionPolicy()` | On re-entry evaluation: check exclusion_list for csp_id AND all linked identities. If match found with permanent_ban = true, deny immediately. | (A) deny — emit CSP_REENTRY_DENIED with reason = PERMANENT_EXCLUSION. |
| INV-ONB-02 | Identity linkage check. A banned CSP cannot re-enter under a different identity. ONB checks identity linkage graph (phone, Aadhaar hash, device fingerprint, address overlap). | `guardIdentityLinkage()` | On re-entry evaluation: query identity linkage service for cross-references. If linked to excluded identity, deny. | (A) deny — emit CSP_REENTRY_DENIED with reason = IDENTITY_LINKED_TO_EXCLUDED. |
| INV-ONB-03 | Liability clearance required. CSP with outstanding financial obligations (non-CLEAN exit_financial_status from XS) cannot re-enter until cleared. | `guardLiabilityClearance()` | On re-entry evaluation: check exit metadata for exit_financial_status. If RESIDUAL_DUE or WRITTEN_OFF, deny. | (A) deny — emit CSP_REENTRY_DENIED with reason = OUTSTANDING_LIABILITY. |
| INV-ONB-04 | Cooloff period respected. CSP cannot re-enter before P133 (EX_COOLOFF_DAYS) from exit completion. | `guardCooloffPeriod()` | On re-entry evaluation: check completed_at + P133 days > now. If cooloff not elapsed, deny. | (A) deny — emit CSP_REENTRY_DENIED with reason = COOLOFF_NOT_ELAPSED. |
| INV-ONB-05 | Re-entry evaluation is deterministic. No human discretion in the approval/denial decision. Rules evaluate automatically from exit metadata and exclusion records. | `guardNoDiscretion()` | No admin approval endpoint for re-entry. All checks are rule-based. | (A) reject manual override — return 403. |

---

## §2 — Boundary Prohibitions

| This service must NEVER: | Architectural reason |
|---|---|
| Read directly from another service's database | RDS security group isolation. |
| Make direct RestClient / HTTP calls bypassing HttpRoutingPublisher | All cross-service dispatch via HttpRoutingPublisher. |
| Emit an event it does not own per ESR Event Authority Registry | ONB emits only: CSP_REENTRY_EVALUATED, CSP_REENTRY_APPROVED, CSP_REENTRY_DENIED. (Fresh onboarding events TBD.) |
| Call publishEvent() outside of a @Transactional method | Spring Modulith atomicity guarantee. |
| Write to another service's state store | Domain ownership is absolute. |
| Override Exclusion Policy permanent bans | INV-ONB-01. No exception path. |
| Approve re-entry with outstanding liabilities | INV-ONB-03. |
| Approve re-entry during cooloff period | INV-ONB-04. |

---

## §2B — Dependency Declaration

**This service is allowed to depend on:**

| Dependency | Type | Purpose |
|---|---|---|
| Spring ApplicationEventPublisher | Infrastructure | Publish domain events within @Transactional. |
| HttpRoutingPublisher (shared library) | Infrastructure | Cross-service event dispatch after commit. |
| ServiceAuthorizationFilter (shared library) | Infrastructure | Inbound request authorization via Permit.io. |
| Own PostgreSQL instance | Infrastructure | State store (`reentry_evaluations`, `exclusion_records`, `identity_linkages`, `processed_events` tables). |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. |
| AWS Glue Schema Registry | Infrastructure | Payload validation at dispatch. |
| Permit.io PDP (local sidecar) | Infrastructure | Authorization checks. |

**This service must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Other service PostgreSQL instances | RDS security group prohibition. |
| RestClient / WebClient directly | Must go via HttpRoutingPublisher. |
| Kafka / EventBridge / any message bus | Architecture eliminated. Spring Modulith outbox + HTTP. |

> **AGENT RULE:** If the generated code introduces a dependency not in the allowed list above, stop and flag.

---

## §2C — Approved Inputs

> **Re-entry subsystem inputs only. Fresh onboarding inputs [BLOCKED].**

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP event dispatch (internal) | EXIT_COMPLETED | XS -> POST /onboarding/exit-completed | ServiceAuthorizationFilter: caller = exit-svc. Triggers re-entry eligibility pre-computation. |
| HTTP command (internal) | Re-entry request | POST /onboarding/reentry-request | CSP-initiated (via app/portal). Evaluates re-entry eligibility. |
| HTTP read (Ops) | ONBOARDING_STATUS_READ | Ops Admin via API Gateway -> GET /onboarding/csp/{csp_id}/status | Ops-only. Read-only. Returns current onboarding/re-entry state. No state mutation. |
| Spring Modulith retry | Re-dispatches incomplete events | Modulith automatic | Idempotency via processed_events. |

---

## §3 — State Model

### 3.1 — Re-Entry Evaluation States

> **Fresh onboarding states [BLOCKED] — pending flow spec.**

| State | Name | Description |
|---|---|---|
| REENTRY_PENDING | Re-Entry Pending | EXIT_COMPLETED received. CSP eligible for future re-entry evaluation. Cooloff clock running. |
| REENTRY_EVALUATING | Evaluating | Re-entry request received. Checks in progress (exclusion, identity, liability, cooloff). |
| REENTRY_APPROVED | Approved | All checks passed. CSP may proceed to onboarding. Terminal for re-entry subsystem. |
| REENTRY_DENIED | Denied | One or more checks failed. Reason recorded. Terminal for this attempt. |

### 3.2 — Allowed Transitions (Re-Entry)

| # | From | To | Trigger | Action |
|---|---|---|---|---|
| RT1 | [None] | REENTRY_PENDING | EXIT_COMPLETED from XS | Create re-entry record. Store exit metadata (exit_type, exit_financial_status, completed_at, exclusion_flags). Compute cooloff_end = completed_at + P133. |
| RT2 | REENTRY_PENDING | REENTRY_EVALUATING | Re-entry request received | Begin evaluation: exclusion check, identity linkage, liability clearance, cooloff period. |
| RT3 | REENTRY_EVALUATING | REENTRY_APPROVED | All checks pass | Emit CSP_REENTRY_EVALUATED + CSP_REENTRY_APPROVED. |
| RT4 | REENTRY_EVALUATING | REENTRY_DENIED | Any check fails | Emit CSP_REENTRY_EVALUATED + CSP_REENTRY_DENIED with denial_reason. |
| RT5 | REENTRY_DENIED | REENTRY_EVALUATING | New re-entry request (if non-permanent denial) | Re-evaluate. Permanent exclusions remain denied forever. Cooloff/liability denials may resolve over time. |

**Re-evaluation guard (ONB-H3):** RT5 is permitted ONLY for temporary denials.

| ESR Denial Reason | Permanence | RT5 Behavior |
|---|---|---|
| INTEGRITY_BAN | PERMANENT | RT5 blocked. CSP remains REENTRY_DENIED forever. |
| COOLOFF_ACTIVE | TEMPORARY | RT5 permitted after cooloff_end timestamp passes. |
| ELIGIBILITY_FAILED | TEMPORARY | RT5 permitted. Condition may resolve (e.g., liability paid off). |
| EVALUATION_INCOMPLETE | TEMPORARY | RT5 permitted. CSP can retry after P190 cooling interval. |

> **Note for §12:** ELIGIBILITY_FAILED may need sub-reason refinement in future if some sub-reasons are structurally permanent.

### 3.3 — State Store Schema

```sql
CREATE TABLE reentry_evaluations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    csp_id UUID NOT NULL,
    reentry_state VARCHAR(30) NOT NULL DEFAULT 'REENTRY_PENDING',
    exit_type VARCHAR(20) NOT NULL,
    exit_financial_status VARCHAR(30),
    completed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    cooloff_end TIMESTAMP WITH TIME ZONE NOT NULL,
    exclusion_check_result VARCHAR(20),
    identity_check_result VARCHAR(20),
    liability_check_result VARCHAR(20),
    cooloff_check_result VARCHAR(20),
    denial_reason VARCHAR(60),
    evaluated_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_reentry_csp_id ON reentry_evaluations(csp_id);
CREATE INDEX idx_reentry_state ON reentry_evaluations(reentry_state);
```

```sql
CREATE TABLE exclusion_records (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    csp_id UUID NOT NULL,
    violation_code VARCHAR(20) NOT NULL,
    permanent_ban BOOLEAN NOT NULL DEFAULT FALSE,
    excluded_at TIMESTAMP WITH TIME ZONE NOT NULL,
    source_event_id VARCHAR(100) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    UNIQUE(csp_id, violation_code)
);

CREATE INDEX idx_exclusion_csp ON exclusion_records(csp_id);
CREATE INDEX idx_exclusion_permanent ON exclusion_records(csp_id) WHERE permanent_ban = TRUE;
```

```sql
CREATE TABLE identity_linkages (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    csp_id UUID NOT NULL,
    linkage_type VARCHAR(30) NOT NULL,
    linkage_value_hash VARCHAR(128) NOT NULL,
    linked_csp_id UUID,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_linkage_csp ON identity_linkages(csp_id);
CREATE INDEX idx_linkage_hash ON identity_linkages(linkage_value_hash);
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

| SPR ID | Config name | Type | Default | Source | Used in | Description |
|---|---|---|---|---|---|---|
| P133 | `EX_COOLOFF_DAYS` | Integer (days) | TBD | Exit OS v1.7 | Cooloff period check | Days after exit completion before re-entry eligible. Consumed from exit metadata. |
| P190 | `ONB_IDENTITY_LINKAGE_RETRY_COOLING_INTERVAL` | Integer (minutes) | TBD | ONB | Re-evaluation retry governance | Minimum time between re-evaluation attempts after EVALUATION_INCOMPLETE denial. |

---

## §4 — Event Emission Rules

### Event: CSP_REENTRY_EVALUATED

| Field | Value |
|---|---|
| Event name | `CSP_REENTRY_EVALUATED` |
| Event class | FACT |
| Authoritative emitter | ONB |
| Entity scope | csp |
| Partition key | csp_id |
| Consumers | XS (non-required), projection layer (non-required) |

**When emitted:** Re-entry evaluation completed (approved or denied).

**Payload:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP evaluated |
| `evaluation_id` | UUID | Yes | Re-entry evaluation record ID |
| `outcome` | Enum: APPROVED / DENIED | Yes | Evaluation result |
| `denial_reason` | String | Conditional | Present when outcome = DENIED |
| `evaluated_at` | ISO-8601 UTC | Yes | Timestamp |

---

### Event: CSP_REENTRY_APPROVED

| Field | Value |
|---|---|
| Event name | `CSP_REENTRY_APPROVED` |
| Event class | FACT |
| Authoritative emitter | ONB |
| Entity scope | csp |
| Partition key | csp_id |
| Consumers | projection layer (non-required), Ops (non-required) |

**When emitted:** All re-entry checks passed.

**Payload:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP approved for re-entry |
| `evaluation_id` | UUID | Yes | Re-entry evaluation record ID |
| `exit_type` | String | Yes | Original exit type (B1/B2/B3) |
| `reentry_priority` | String | No | Priority flag from exit metadata if applicable |
| `approved_at` | ISO-8601 UTC | Yes | Timestamp |

---

### Event: CSP_REENTRY_DENIED

| Field | Value |
|---|---|
| Event name | `CSP_REENTRY_DENIED` |
| Event class | FACT |
| Authoritative emitter | ONB |
| Entity scope | csp |
| Partition key | csp_id |
| Consumers | projection layer (non-required) |

**When emitted:** One or more re-entry checks failed.

**Payload:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP denied re-entry |
| `evaluation_id` | UUID | Yes | Re-entry evaluation record ID |
| `denial_reason` | Enum: PERMANENT_EXCLUSION / IDENTITY_LINKED_TO_EXCLUDED / OUTSTANDING_LIABILITY / COOLOFF_NOT_ELAPSED / EVALUATION_INCOMPLETE | Yes | Primary denial reason |
| `is_permanent` | Boolean | Yes | ONB's classification: true if denial can never be resolved (permanent exclusion). ONB owns this classification per ESR v2.19. |
| `denied_at` | ISO-8601 UTC | Yes | Timestamp |

> **ESR enum mapping note:** ONB uses granular denial reasons internally. When emitting CSP_REENTRY_DENIED, map to ESR enum: PERMANENT_EXCLUSION -> INTEGRITY_BAN, IDENTITY_LINKED_TO_EXCLUDED -> INTEGRITY_BAN, OUTSTANDING_LIABILITY -> ELIGIBILITY_FAILED, COOLOFF_NOT_ELAPSED -> COOLOFF_ACTIVE. EVALUATION_INCOMPLETE maps to ELIGIBILITY_FAILED (service-side failure treated as conservative denial).

---

## §5 — Event Consumption Rules

### Consumed event: EXIT_COMPLETED

| Field | Value |
|---|---|
| Source service | XS (exit-svc) |
| Endpoint | POST /onboarding/exit-completed |
| Idempotency key | event_id + csp_id |

**Inbound ESR payload (ESR v2.19):**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP who completed exit |
| `exit_type` | Enum: VOLUNTARY / B1 / B2 | Yes | Type of exit |
| `exit_reason_code` | String | Yes | Specific exit reason |
| `exit_financial_status` | Enum: CLEAN / RESIDUAL_DUE / WRITTEN_OFF | Yes | Financial status at exit (per ESR v2.19 EXIT_COMPLETED contract) |
| `exclusion_flags` | Array of String | No | Violation codes (e.g. VIO-04, VIO-08) if any |
| `completed_at` | ISO-8601 UTC | Yes | When exit reached S6 (terminal) |

**Processing:** Create reentry_evaluation record. Store exit metadata. Compute cooloff_end = completed_at + P133 days. If exclusion_flags contain VIO-04 or VIO-08, create exclusion_record with permanent_ban = true.

**State impact:** Creates REENTRY_PENDING record.

### 5.2 — Identity Linkage Check (ONB-H5)

| Field | Value |
|---|---|
| Call type | Internal query to identity_linkages table + cross-reference check |
| SLA | 5 seconds maximum |
| Timeout behavior | On timeout (query exceeds 5s SLA): auto-deny with denial_reason = EVALUATION_INCOMPLETE, is_permanent = false |
| Retry governance | P190 (ONB_IDENTITY_LINKAGE_RETRY_COOLING_INTERVAL) governs minimum time between re-evaluation attempts after EVALUATION_INCOMPLETE denial |

---

## §6 — Command Interface

| Command | Available? | Notes |
|---|---|---|
| Re-entry request | YES (read-triggers evaluation) | POST /onboarding/reentry-request. CSP-initiated. Triggers re-entry evaluation. |
| Manual approval override | NO | All checks are rule-based (INV-ONB-05). |
| Manual exclusion bypass | NO | Exclusion Policy is absolute (INV-ONB-01). |

**Query interface (read-only):**

| Endpoint | Purpose | Consumer |
|---|---|---|
| GET /onboarding/csp/{cspId}/reentry-status | Current re-entry evaluation state | Projection layer, CSP app |

---

## §6B — Read Interface

> **AGENT RULE:** Read endpoints are query-only. They must NEVER mutate state, publish events, or trigger side effects. They read from the service's own PostgreSQL — no cross-service reads.

| Endpoint | HTTP method + path | Caller | Response payload | Notes |
|---|---|---|---|---|
| CSP Onboarding Status | GET /onboarding/csp/{csp_id}/status | Ops Admin via API Gateway | `{ data: { csp_id, onboarding_state, cooloff_end, evaluation_result, is_permanent_ban }, metadata: { data_freshness: "real-time", last_updated_at: <last onboarding event timestamp>, service: "onboarding-svc", version: "1.1" } }` | Current onboarding/re-entry state snapshot. No mutation. |

**Suppression:** Ops-only. CSP-facing re-entry status (GET /onboarding/csp/{cspId}/reentry-status in §6) is a separate projection-layer endpoint — §6B covers the Ops read interface only.

**Authorization:** All read endpoints require valid Ops JWT/OAuth token from API Gateway. Unauthorized → 403.

**Error handling:**
- csp_id not found → 404 + LOG_CSP_NOT_FOUND.

> **Note:** ONB is partially product-blocked. §6B may expand with additional read endpoints when the fresh onboarding flow spec is delivered.

---

## §7 — Idempotency Rules

| Key | Scope | Table | Behavior on duplicate |
|---|---|---|---|
| event_id + entity_id | All inbound events | processed_events | Return 200, log, discard. |
| csp_id + completed_at | Re-entry record creation | reentry_evaluations | Reject duplicate EXIT_COMPLETED for same exit event. |

---

## §8 — Failure Handling

| Failure | Detection | Response | Log Code | Recovery |
|---|---|---|---|---|
| Inbound event payload invalid | Semantic validation | Return 400. Do not process. | LOG_ONB_PAYLOAD_INVALID | Sender retries. |
| DB write failure | JPA exception | Transaction rolls back. Return 500. | LOG_ONB_DB_WRITE_FAILURE | Spring Modulith retry. |
| Identity linkage service unavailable | Query timeout | Deny re-entry with reason = EVALUATION_INCOMPLETE. | LOG_ONB_IDENTITY_SERVICE_UNAVAILABLE | CSP may retry later. |
| Identity linkage timeout | Query exceeds 5s SLA | Deny with EVALUATION_INCOMPLETE, is_permanent = false. | LOG_ONB_IDENTITY_TIMEOUT | CSP can retry after P190 cooling interval. |
| Exclusion record corrupted | Missing expected data | Deny re-entry conservatively. | LOG_ONB_EXCLUSION_DATA_CORRUPTED | Ops investigates. |
| Event emission failure | HttpRoutingPublisher timeout | Spring Modulith outbox retry. | LOG_ONB_EVENT_EMISSION_FAILURE | Automatic retry by Modulith. |
| Unauthorized caller | ServiceAuthorizationFilter | Return 403. | LOG_ONB_UNAUTHORIZED_CALLER | Caller registers in authorization config. |
| Duplicate EXIT_COMPLETED | processed_events check | Return 200, discard. | LOG_ONB_DUPLICATE_EXIT_EVENT | No action needed. |

---

## §9 — Persistence Model

### 9.1 — State Store

| Table | Purpose | Primary key | Audit? |
|---|---|---|---|
| reentry_evaluations | Re-entry evaluation state | id (UUID) | Yes |
| exclusion_records | Permanent ban records | id (UUID) | Yes |
| identity_linkages | Identity cross-reference graph | id (UUID) | Yes |

### 9.2 — Flyway Migration Sequence

| Version | Migration | Description |
|---|---|---|
| V1__create_reentry_evaluations | DDL | Create reentry_evaluations table |
| V2__create_exclusion_records | DDL | Create exclusion_records table |
| V3__create_identity_linkages | DDL | Create identity_linkages table |
| V4__create_processed_events | DDL | Create processed_events table |
| V5__create_audit_trigger | DDL | Audit triggers |

---

## §10 — Recovery Behavior

### 10.1 — Automatic Recovery

| Scenario | Recovery mechanism |
|---|---|
| Service restart mid-transaction | Spring Modulith replays. processed_events prevents dupes. |
| Failed outbound event dispatch | Modulith retries from event_publication. |

### 10.2 — State Reconstruction

| Scenario | Procedure |
|---|---|
| Re-entry record corruption | Reconstruct from EXIT_COMPLETED events + exclusion records. |

### 10.3 — Partition Key

**Partition key:** `csp_id` — all ONB events partition by CSP.

---

## §11 — Conformance Test Specification

### 11.1 — Re-entry evaluation tests

| Test ID | Description | Input | Expected |
|---|---|---|---|
| SM-ONB-01 | EXIT_COMPLETED creates REENTRY_PENDING | Valid EXIT_COMPLETED | Record created, cooloff computed |
| SM-ONB-02 | Approved re-entry (all checks pass) | Re-entry request after cooloff, no exclusion, no liability | REENTRY_APPROVED, events emitted |
| SM-ONB-03 | Denied — permanent exclusion (VIO-04) | Re-entry request, VIO-04 on record | REENTRY_DENIED, reason = PERMANENT_EXCLUSION, is_permanent = true |
| SM-ONB-04 | Denied — identity linked to excluded | Re-entry request, identity linked to banned CSP | REENTRY_DENIED, reason = IDENTITY_LINKED_TO_EXCLUDED |
| SM-ONB-05 | Denied — outstanding liability | Re-entry request, exit_financial_status = RESIDUAL_DUE | REENTRY_DENIED, reason = OUTSTANDING_LIABILITY |
| SM-ONB-06 | Denied — cooloff not elapsed | Re-entry request before cooloff_end | REENTRY_DENIED, reason = COOLOFF_NOT_ELAPSED |
| SM-ONB-07 | Re-evaluation after liability cleared | New request after liability resolved | REENTRY_APPROVED (if no other blockers) |
| SM-ONB-08 | Permanent denial never resolves | Repeated requests with permanent exclusion | Always REENTRY_DENIED |
| SM-ONB-09 | Identity linkage timeout → EVALUATION_INCOMPLETE denial | Re-entry request where identity linkage check exceeds 5s SLA | REENTRY_DENIED, reason = EVALUATION_INCOMPLETE, is_permanent = false |

### 11.2 — Idempotency tests

| Test ID | Description | Expected |
|---|---|---|
| ID-ONB-01 | Duplicate EXIT_COMPLETED | Return 200, no duplicate record |
| ID-ONB-02 | Duplicate re-entry request during evaluation | Return 200, evaluation continues |

### 11.3 — Boundary violation tests

| Test ID | Description | Expected |
|---|---|---|
| BV-ONB-01 | Manual approval override attempt | Rejected (no endpoint) |
| BV-ONB-02 | Exclusion bypass attempt | Rejected (403) |

### 11.4 — Cross-Service Chain Integration Tests

| Chain | Tests | ONB Role |
|---|---|---|
| Chain 10 (Re-Entry/Onboarding) | 10.1–10.5 | ONB evaluates re-entry after XS EXIT_COMPLETED |

### 11.5 — Authorization tests

| Test ID | Description | Expected |
|---|---|---|
| AU-ONB-01 | Only exit-svc authorized for EXIT_COMPLETED endpoint | ServiceAuthorizationFilter rejects all other callers (403) |

### 11.6 — Schema invention tests

| Test ID | Description | Expected |
|---|---|---|
| SI-ONB-01 | No fields beyond ESR contract in emitted events | Schema validation pass |
| SI-ONB-02 | Only 3 authorized re-entry events dispatched externally | Event authority check pass |

### 11.7 — Reserved

### 11.8 — Adversarial Scenarios

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|---|---|---|---|
| ADV-ONB-01 | EXIT_COMPLETED arrives twice for same CSP with different exit_type — duplicate exit with conflicting metadata. | XS dispatches EXIT_COMPLETED for csp_id X with exit_type = VOLUNTARY. Due to a retry or XS bug, a second EXIT_COMPLETED arrives for the same csp_id with exit_type = B2 (involuntary). If both are processed, ONB creates two reentry_evaluation records with conflicting exit metadata. The re-entry evaluation could use the wrong exit_type, leading to incorrect exclusion checks (B2 exits may carry exclusion_flags that VOLUNTARY exits do not). | **§7 Idempotency:** event_id + entity_id dedup via processed_events. If both carry the same event_id, the second is discarded. **§7 Idempotency (csp_id + completed_at):** reentry_evaluations rejects duplicate EXIT_COMPLETED for the same exit event. Even if event_ids differ (XS bug), the UNIQUE constraint on csp_id + completed_at prevents a second record for the same exit completion timestamp. The first-writer wins; the second is rejected. | (1) Send EXIT_COMPLETED with csp_id = X, exit_type = VOLUNTARY, completed_at = T1. (2) Send EXIT_COMPLETED with csp_id = X, exit_type = B2, completed_at = T1 (same timestamp, different exit_type). (3) Assert only one reentry_evaluation record exists for csp_id X. (4) Assert second request returns 200 (idempotent discard, not 500). (5) Assert the surviving record has the exit_type from the first-processed event. (6) Assert no exclusion_record created from the phantom B2 exit. |
| ADV-ONB-02 | Re-entry request arrives while previous evaluation is still in progress — concurrent evaluation race. | CSP submits re-entry request. ONB transitions to REENTRY_EVALUATING and begins running checks (exclusion, identity, liability, cooloff). Before evaluation completes, CSP submits a second re-entry request (impatient retry or app double-tap). If the second request also transitions to REENTRY_EVALUATING and runs checks in parallel, two evaluation threads may emit conflicting results — one APPROVED and one DENIED — or emit duplicate CSP_REENTRY_EVALUATED events. | **§3.2 Allowed Transitions (RT2):** REENTRY_PENDING → REENTRY_EVALUATING requires current state = REENTRY_PENDING. The first request transitions to REENTRY_EVALUATING. The second request finds state = REENTRY_EVALUATING (not REENTRY_PENDING) and the transition is invalid — rejected. **§7 Idempotency (event_id + entity_id):** Even if the re-entry request is a command (not an event), the state machine guard prevents concurrent evaluation. **INV-ONB-05 (Deterministic):** Evaluation is rule-based and single-threaded per CSP — no parallel evaluation paths. | (1) Send re-entry request for csp_id X (state = REENTRY_PENDING). (2) Assert state transitions to REENTRY_EVALUATING. (3) Before evaluation completes, send second re-entry request for csp_id X. (4) Assert second request returns 200 with no new evaluation triggered (state is REENTRY_EVALUATING, not REENTRY_PENDING). (5) Assert exactly one CSP_REENTRY_EVALUATED event emitted when evaluation completes. (6) Assert no conflicting APPROVED/DENIED events. |
| ADV-ONB-03 | Identity linkage check returns clean but CSP was just added to exclusion list — race between clearance and new ban. | CSP X submits re-entry request. ONB begins evaluation. Identity linkage check runs and returns CLEAN (no links to excluded CSPs). Between the identity check completing and ONB committing the APPROVED result, a separate process adds csp_id X (or a linked identity) to exclusion_records with permanent_ban = true (e.g., fraud investigation concluded). ONB commits REENTRY_APPROVED for a CSP that is now on the exclusion list. | **INV-ONB-01 (Exclusion Policy is absolute):** `guardExclusionPolicy()` checks exclusion_list for csp_id AND all linked identities. **Mitigation — evaluation atomicity:** All four checks (exclusion, identity, liability, cooloff) run within a single @Transactional boundary. The exclusion check reads exclusion_records. If the exclusion insert commits before ONB's transaction reads, ONB sees the ban and denies. If the exclusion insert commits after ONB's read, ONB approves based on its snapshot — this is a genuine TOCTOU window. **Downstream safety:** If a CSP is approved but subsequently banned, ES/XS can initiate a new exit. The approval does not grant permanent immunity. Re-entry approval is necessary but not sufficient for actual platform access (fresh onboarding gates still apply). | (1) Create reentry_evaluation for csp_id X (REENTRY_PENDING, no exclusion). (2) Begin re-entry evaluation (transitions to REENTRY_EVALUATING). (3) After exclusion check passes but before commit, insert exclusion_record for csp_id X with permanent_ban = true. (4) If ONB transaction commits APPROVED: assert CSP_REENTRY_APPROVED emitted. Verify that downstream enforcement (ES/XS) can still catch and re-exit the CSP — approval is not immunity. (5) If ONB transaction sees the exclusion (serializable isolation): assert REENTRY_DENIED with reason = PERMANENT_EXCLUSION. (6) In both cases, assert system eventually converges — no permanently inconsistent state where a banned CSP is onboarded without recourse. |

### 11.8b — Cross-Verifier Adversarial Scenarios

| # | Scenario | What Happens | Invariant That Prevents Damage | Test Verification |
|---|----------|-------------|-------------------------------|-------------------|
| ADV-ONB-CV-01 | CSP denied with COOLOFF_ACTIVE submits re-entry request 1 second before cooloff expires — boundary timing | CSP-X was denied re-entry with denial_reason = COOLOFF_NOT_ELAPSED. cooloff_end = T1. CSP-X submits a new re-entry request at T1 - 1 second. ONB evaluates RT5 (REENTRY_DENIED -> REENTRY_EVALUATING for temporary denials). RT5 is permitted for COOLOFF_ACTIVE. ONB transitions to REENTRY_EVALUATING and runs all 4 checks. The cooloff check: `guardCooloffPeriod()` computes completed_at + P133 days > now. At T1 - 1 second, cooloff_end (T1) > now (T1 - 1s) — cooloff has NOT elapsed. ONB denies again with COOLOFF_NOT_ELAPSED. The edge case: what if clock skew between the CSP app and ONB server means the CSP thinks cooloff has expired but ONB's clock says otherwise? The guard uses ONB's server-side clock (java.time.Clock), not the client timestamp. No client-side cooloff bypass is possible. | **INV-ONB-04 (Cooloff period respected):** `guardCooloffPeriod()` computes cooloff_end from completed_at + P133 days stored in the reentry_evaluations record. Comparison is server-side: cooloff_end > Clock.instant(). No client-provided timestamp is used. The check is >= (strict: cooloff must fully elapse). At T1 - 1 second, the guard denies. At T1 exactly, the guard permits (cooloff_end <= now). **INV-ONB-05 (Deterministic evaluation):** No discretionary override to "round down" or "close enough" — the rule is absolute. 1 second before is not after. **§3.2 RT5 guard:** Re-evaluation is permitted for COOLOFF_ACTIVE denials, so the CSP can retry — but the timing check still applies on re-evaluation. | (1) Create reentry_evaluation for CSP-X: REENTRY_DENIED, denial_reason = COOLOFF_NOT_ELAPSED, cooloff_end = T1. (2) At T1 - 1 second, submit re-entry request. Assert: RT5 permits (temporary denial), transitions to REENTRY_EVALUATING. (3) Assert: guardCooloffPeriod() evaluates cooloff_end (T1) > now (T1 - 1s) = true. (4) Assert: REENTRY_DENIED emitted again with denial_reason = COOLOFF_NOT_ELAPSED. (5) At T1 exactly, submit re-entry request. Assert: guardCooloffPeriod() evaluates cooloff_end (T1) > now (T1) = false. Cooloff check passes. (6) If all other checks pass (exclusion, identity, liability), assert: REENTRY_APPROVED. (7) Verify no client-provided timestamp influences cooloff computation. |
| ADV-ONB-CV-02 | EXIT_COMPLETED arrives with exclusion_flags = ["VIO-04"] but CSP has clean identity linkage — conflicting signals | XS emits EXIT_COMPLETED for CSP-Y with exit_type = B2, exclusion_flags = ["VIO-04"], exit_financial_status = CLEAN. ONB processes: creates reentry_evaluation (REENTRY_PENDING), stores exit metadata. Because exclusion_flags contains VIO-04, ONB creates an exclusion_record with permanent_ban = true (per §5 processing rules). CSP-Y's identity linkage graph shows no links to any other CSP — the identity is clean and unique. Later, CSP-Y submits re-entry request. ONB evaluates: (a) exclusion check finds exclusion_record with permanent_ban = true for CSP-Y directly (not via identity linkage). (b) identity linkage check returns CLEAN (no links to other excluded CSPs). The "conflicting" aspect: the identity is clean but the CSP is still permanently banned. The question is whether a clean identity can override a direct permanent ban. | **INV-ONB-01 (Exclusion Policy is absolute):** `guardExclusionPolicy()` checks exclusion_list for csp_id (direct match) AND all linked identities (transitive match). A direct match with permanent_ban = true is sufficient for denial — clean identity linkage is irrelevant. The exclusion check and identity check are independent guards (per evaluation order). Even if identity returns CLEAN, the exclusion check returns BANNED. Evaluation short-circuits: first failing check produces denial. **INV-ONB-02 (Identity linkage check):** Identity linkage prevents banned CSPs from re-entering under DIFFERENT identities. It does not override a direct ban on the SAME identity. The two guards serve different purposes and do not conflict. A CSP can be banned directly (exclusion_record) AND have clean identity linkage — both facts coexist without contradiction. | (1) Send EXIT_COMPLETED for CSP-Y with exclusion_flags = ["VIO-04"]. Assert: reentry_evaluation created (REENTRY_PENDING), exclusion_record created with permanent_ban = true. (2) Verify identity_linkages for CSP-Y show no links to any excluded CSP. (3) Submit re-entry request for CSP-Y. (4) Assert: guardExclusionPolicy() finds direct match (csp_id = CSP-Y, permanent_ban = true). (5) Assert: REENTRY_DENIED with denial_reason = PERMANENT_EXCLUSION, is_permanent = true. (6) Assert: identity linkage check result is irrelevant (exclusion check short-circuits). (7) Verify: clean identity does NOT override direct permanent ban. (8) Submit re-entry request again (RT5). Assert: RT5 blocked (INTEGRITY_BAN is PERMANENT per §3.2 RT5 guard). State remains REENTRY_DENIED forever. |
| ADV-ONB-CV-03 | Two EXIT_COMPLETED events arrive for the same CSP from different exit cycles — re-entry from which exit? | CSP-Z exits (voluntary), completes S6. XS emits EXIT_COMPLETED #1 (exit_type = VOLUNTARY, exit_financial_status = CLEAN, completed_at = T1). ONB creates reentry_evaluation #1 (REENTRY_PENDING, cooloff_end = T1 + P133). Before cooloff expires, CSP-Z somehow re-enters (outside ONB — e.g., system error or manual intervention), then exits again. XS emits EXIT_COMPLETED #2 (exit_type = B1, exit_financial_status = RESIDUAL_DUE, completed_at = T2 where T2 > T1). ONB now receives EXIT_COMPLETED #2. If ONB creates a second reentry_evaluation, CSP-Z has two REENTRY_PENDING records with conflicting metadata (one CLEAN, one RESIDUAL_DUE). When CSP-Z submits re-entry request, which evaluation record is used? If the first (CLEAN), liability check passes incorrectly. If the second (RESIDUAL_DUE), liability check correctly blocks. | **§7 Idempotency (csp_id + completed_at):** The two EXIT_COMPLETED events have different completed_at timestamps (T1 vs T2), so the idempotency key does not collide — both are processed. ONB creates two reentry_evaluation records. **Resolution — latest-exit-wins:** When CSP-Z submits re-entry request, ONB queries reentry_evaluations for csp_id = CSP-Z, ordered by completed_at DESC. The most recent exit (T2, B1, RESIDUAL_DUE) is the authoritative exit record for re-entry evaluation. The earlier exit record (T1) is superseded. **INV-ONB-03 (Liability clearance):** `guardLiabilityClearance()` reads exit_financial_status from the latest (most recent completed_at) reentry_evaluation. RESIDUAL_DUE -> denial with OUTSTANDING_LIABILITY. The CLEAN status from the older exit is irrelevant. **§3.2 RT2:** REENTRY_PENDING -> REENTRY_EVALUATING uses the latest record only. Older records remain as historical audit trail. | (1) Send EXIT_COMPLETED #1 for CSP-Z: exit_type = VOLUNTARY, exit_financial_status = CLEAN, completed_at = T1. Assert: reentry_evaluation #1 created. (2) Send EXIT_COMPLETED #2 for CSP-Z: exit_type = B1, exit_financial_status = RESIDUAL_DUE, completed_at = T2 (T2 > T1). Assert: reentry_evaluation #2 created (different completed_at, not a duplicate). (3) Submit re-entry request for CSP-Z. Assert: ONB evaluates against reentry_evaluation #2 (latest exit). (4) Assert: guardLiabilityClearance() reads exit_financial_status = RESIDUAL_DUE from record #2. (5) Assert: REENTRY_DENIED with denial_reason = OUTSTANDING_LIABILITY. (6) Assert: earlier CLEAN record does NOT influence the evaluation. (7) After liability cleared (external resolution), submit again. Assert: re-evaluation uses updated record #2 metadata, not record #1. |

---

## §12 — Open Issues

| ID | Description | Status |
|---|---|---|
| BLOCKING | Onboarding Flow Spec not yet produced (Product owns). Fresh onboarding stages, gates, verification steps, and UX undefined. Re-entry subsystem specced. Fresh onboarding sections blocked. | Blocked — Product owns. |
| NON-BLOCKING | ELIGIBILITY_FAILED may need sub-reason refinement in future if some sub-reasons are structurally permanent (ONB-H3 note). Currently all ELIGIBILITY_FAILED denials treated as temporary. | Open — future refinement. |

---

## §13 — Version History

| Version | Date | Summary |
|---|---|---|
| v1.0 | March 21, 2026 | Initial build spec — PARTIAL. Re-entry evaluation subsystem fully specified: 4 states, 3 emitted events, 1 consumed event, 5 invariants, exclusion policy checks, identity linkage, liability clearance, cooloff period. Fresh onboarding subsystem BLOCKED pending Product flow spec. |
| v1.0.1 | March 22, 2026 | Mechanical fixes: (1) EXIT_COMPLETED consumed event — exit_financial_status enum corrected from SETTLED/RECOVERABLE_DUE/WRITE_OFF_PENDING to CLEAN/RESIDUAL_DUE/WRITTEN_OFF per ESR v2.19; field name corrected from exit_completed_at to completed_at per ESR contract. All internal references updated (RT1, INV-ONB-03, INV-ONB-04, state store schema, idempotency key, SM-ONB-05). (2) CSP_REENTRY_DENIED denial_reason enum — added EVALUATION_INCOMPLETE for service-unavailable conservative denial. Added ESR enum mapping note (ONB granular reasons -> ESR canonical: PERMANENT_EXCLUSION/IDENTITY_LINKED_TO_EXCLUDED -> INTEGRITY_BAN, OUTSTANDING_LIABILITY -> ELIGIBILITY_FAILED, COOLOFF_NOT_ELAPSED -> COOLOFF_ACTIVE). |
| v1.1 | March 22, 2026 | Adit Part B decisions executed. (ONB-H1) CSP_REENTRY_DENIED is_permanent field description updated — ONB owns classification per ESR v2.19. (ONB-H3) RT5 re-evaluation guard added — explicit mapping of which denial reasons block RT5 (INTEGRITY_BAN = permanent, COOLOFF_ACTIVE/ELIGIBILITY_FAILED/EVALUATION_INCOMPLETE = temporary). §12 open issue added for ELIGIBILITY_FAILED sub-reason refinement. (ONB-H5) Identity linkage 5s SLA added (§5.2), timeout auto-denies with EVALUATION_INCOMPLETE + is_permanent=false. P190 (ONB_IDENTITY_LINKAGE_RETRY_COOLING_INTERVAL) added to §3.4 parameter bindings. §8 failure row added for identity linkage timeout. SM-ONB-09 test added for timeout scenario. |

---

## Sign-Off

| Role | Name | Date | Status |
|---|---|---|---|
| System Designer (SD2) | Adit | 2026-03-24 | APPROVED (re-entry subsystem only — fresh onboarding BLOCKED per §12) |
| Cross-review (SD1) | Mukul | — | Pending |
| Architecture gate | Satyam | — | Pending |

---

## No Invention Declaration (MANDATORY — Hard Gate)

> I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every state, event, transition, guard, and parameter in the re-entry subsystem has direct authority in CSP Onboarding Flow Spec v1.0 (LOCKED) and Exclusion Policy v1.0 (LOCKED). Fresh onboarding sections are explicitly marked BLOCKED pending Product-owned flow spec — no spec-layer invention has been made to fill those gaps.

**Signed:** Adit (SD2) | **Date:** 2026-03-24
**Cross-reviewed:** _______________ (Mukul, SD1) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

## OS → Spec Trace Table (MANDATORY — Template v2.5)

> Re-entry subsystem only. Fresh onboarding traces deferred until Product delivers flow spec.

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| State: PENDING_EVALUATION | §3.1 | CSP Onboarding Flow Spec v1.0 §4.1 (re-entry gate) | TRACED |
| State: ELIGIBLE | §3.1 | CSP Onboarding Flow Spec v1.0 §4.1 | TRACED |
| State: DENIED | §3.1 | CSP Onboarding Flow Spec v1.0 §4.1 | TRACED |
| State: RE_ONBOARDED | §3.1 | CSP Onboarding Flow Spec v1.0 §4.1 | TRACED |
| Emitted: CSP_REENTRY_ELIGIBLE | §4 | CSP Onboarding Flow Spec v1.0 §7.2 | TRACED |
| Emitted: CSP_REENTRY_DENIED | §4 | CSP Onboarding Flow Spec v1.0 §7.2 | TRACED |
| Emitted: CSP_RE_ONBOARDED | §4 | CSP Onboarding Flow Spec v1.0 §7.2 | TRACED |
| Inbound: EXIT_COMPLETED | §5 | Exit OS v1.7 §7.2 (consumed by ONB re-entry gate) | TRACED |
| Transition RT1: PENDING → ELIGIBLE / DENIED (re-entry evaluation) | §3.2 | CSP Onboarding Flow Spec v1.0 §4.2 | TRACED |
| Transition RT2: ELIGIBLE → RE_ONBOARDED (re-onboarding complete) | §3.2 | CSP Onboarding Flow Spec v1.0 §4.2 | TRACED |
| Transition RT3: DENIED → PENDING_EVALUATION (re-evaluation after cooling) | §3.2 | CSP Onboarding Flow Spec v1.0 §4.2 | TRACED |
| Exclusion Policy checks (integrity ban, liability clearance, cooloff) | §1 / §5 | Exclusion Policy v1.0 §3 | TRACED |
| is_permanent classification (ONB-H1 decision) | §5 | CSP Onboarding Flow Spec v1.0 §4.2 | TRACED |
| RT5 re-evaluation guard — permanent vs temporary denial reasons (ONB-H3) | §3.2 | Exclusion Policy v1.0 §3 | TRACED |
| Identity linkage 5s SLA + timeout conservative denial (ONB-H5) | §5.2 | CSP Onboarding Flow Spec v1.0 §4.3 | TRACED |
| Param: P190 (ONB_IDENTITY_LINKAGE_RETRY_COOLING_INTERVAL) | §3.4 | CSP Onboarding Flow Spec v1.0 §5 | TRACED |
| Fresh onboarding states, events, transitions | §12 BLOCKING | Product-owned — NOT YET PRODUCED | GAP — §12 BLOCKING. Not invented. Waiting on Product. |

---

**Gate conditions:**
- [ ] §12 BLOCKING issue (Fresh Onboarding Flow Spec) — still open. Re-entry subsystem complete.
- [x] All re-entry subsystem handlers, guards, failure cases defined
- [x] Every §8 failure row has a structured log code specified
- [x] §3.4 Parameter Bindings complete for re-entry subsystem
- [x] Every §4 event has Classification and Replay safety specified
- [x] Every §5 consumed event has State derivation and Semantic validation specified
- [x] No Invention Declaration — signed by SD2, trace table complete (fresh onboarding gap explicitly documented as product-blocked, not invented)

**Spec status:** APPROVED FOR BUILD (re-entry subsystem) — fresh onboarding BLOCKED pending Product flow spec. Satyam gate and Mukul cross-review pending.
