# CS Build Spec v1.2 — Completeness Uplift Instructions

**Date:** March 24, 2026
**From:** Satyam (SD)
**To:** Mukul (SD1, primary), Adit (SD2, cross-review)
**Purpose:** Bring CS v1.2 to codegen-ready completeness. The architecture is consultant-approved and sound. The implementation contract is under-specified. This is a documentation uplift, not a redesign.

---

## Why This Is Needed

CS v1.2 passed consultant review for money-system correctness — terminal state safety, correction path integrity, authority boundaries. All sound. But the spec is written at architecture-summary level, not codegen-contract level.

Comparison:

| Element | PS v1.3 (codegen-ready) | CS v1.2 (not codegen-ready) |
|---|---|---|
| Handler fields | 10 fields + full payload table (15 fields with types) | 6 fields, no payload table |
| State derivation | Explicit per handler (SEQUENCE-DEPENDENT / TRUTH-DERIVED) | Not stated |
| Authorization | ServiceAuthorizationFilter per handler, caller verified | Not stated |
| Semantic validation | Every field validated, every failure mapped to response | "Required fields" listed, no failure behavior |
| Guard conditions | Every edge case covered (CLOSED wallet, duplicate cycleId, missing CSP) | Not stated |
| Guard failure behavior | Specific HTTP code + log code per failure path | Not stated |
| Inbound payload | Full ESR envelope + business fields, types, required flags | Business fields only, no envelope |
| Emitted event envelope | DomainEvent interface fields on every event | Business fields only, no envelope |
| Idempotency/retry | Explicit key, duplicate behavior, retry expectation per handler | Not stated |
| Ordering/precedence | Explicit per handler — ordering dependency, precedence level, out-of-order behavior | Not stated |

**A developer building from PS hits zero ambiguity. A developer building from CS hits ambiguity on every handler.**

---

## What To Do

For **every consumed event handler in CS §5**, add 10 elements to match PS-level completeness. Use PS v1.3 as the reference template — every handler in PS has this depth.

### Element 1: State Derivation

For each handler, state explicitly:

| Value | Meaning | Example |
|---|---|---|
| TRUTH-DERIVED | Event carries the truth. CS stores it as-is. No ordering dependency. | CUSTODY_CARRY_FEE_ACCRUED (ACS says the amount, CS trusts it) |
| SEQUENCE-DEPENDENT | Processing depends on order relative to other events. Out-of-order arrival requires handling. | CL_CONNECTION_ACTIVATED (stock count depends on activation sequence) |

**Add this as the first field in every handler table.**

### Element 2: Authorization

For each handler, add:

```
| Authorization | ServiceAuthorizationFilter verifies caller is {source-service-name} via Permit.io. Unauthorized → 403. |
```

Replace `{source-service-name}` with the actual source: connection-svc, enforcement-svc, custody-svc, exit-svc, etc. This must match the "Published by" field.

### Element 3: Semantic Validation

For each handler, list every validation rule and what happens when it fails:

**Example (from PS pattern):**

```
| Semantic validation | csp_id must exist in compensation_state. zone_id must be present. 
|                     | activated_at must be valid ISO-8601 timestamp.
|                     | csp_id not found → 404 + LOG_CSP_NOT_FOUND.
|                     | zone_id missing → 400 + LOG_INVALID_PAYLOAD.
|                     | activated_at invalid → 400 + LOG_INVALID_TIMESTAMP. |
```

**Every required field must have a failure path. No field may be listed as "required" without stating what happens when it's missing or invalid.**

**Validation independence rule:** Validation must not depend on downstream service availability. Do not validate by calling another service synchronously unless explicitly allowed in the handler. Validate against local state store only. This prevents hidden sync dependencies and inconsistent latency patterns.

### Element 4: Guard Condition

For each handler, define what states or conditions block processing:

**Example:**

```
| Guard condition | csp_id must have compensation_state NOT in (SETTLED). 
|                 | connection_id must not already be counted as active in stock tracking.
|                 | If CSP posture is FULL and no active triggers exist, stock update proceeds normally. |
```

**Every terminal state, every duplicate scenario, every edge case must have an explicit guard.**

**Exhaustiveness rule:** All guards must be mutually exhaustive and collectively complete. Every possible state combination must map to exactly one of: proceed (process normally), no-op (200 + log skip), or error (4xx + log code). No undefined path may exist. If a developer can construct a state combination that doesn't match any guard → the spec is incomplete.

### Element 5: Guard Failure Behavior

For each guard condition, map the failure to a specific HTTP response and log code:

**Example:**

```
| Guard failure behavior | csp_id in SETTLED state → 200 + LOG_SETTLED_CSP_SKIP (no-op, not an error).
|                        | connection_id already active → 200 + LOG_DUPLICATE_ACTIVATION_SKIP.
|                        | csp_id not found → 404 + LOG_CSP_NOT_FOUND. |
```

**PS maps every failure to a specific response. CS must do the same. No handler may leave failure behavior to developer judgment.**

### Element 6: Inbound Payload Table

For each consumed event, provide a full payload table with ESR envelope fields + business fields:

**Example (CL_CONNECTION_ACTIVATED):**

| Field | Type | Required | Description |
|---|---|---|---|
| event_id | UUID | Yes | Unique event identifier |
| event_type | String | Yes | CL_CONNECTION_ACTIVATED |
| event_version | Integer | Yes | Schema version |
| event_class | String | Yes | FACT |
| event_timestamp | ISO-8601 | Yes | When event was produced |
| source_service | String | Yes | connection-svc |
| entity_scope | String | Yes | connection |
| entity_id | String | Yes | connection_id value |
| partition_key | String | Yes | connection_id value |
| correlation_id | UUID | No | Workflow chain only |
| connection_id | UUID | Yes | Connection being activated |
| csp_id | UUID | Yes | CSP who owns this connection |
| zone_id | UUID | Yes | Zone of this connection |
| activated_at | ISO-8601 | Yes | Activation timestamp |

**Every handler must have this table. Copy the ESR envelope fields (first 10 rows) for every handler — they're always the same. Add business fields per event from ESR payload definition.**

### Element 7: Emitted Event DomainEvent Envelope

For every emitted event in CS §4, add the DomainEvent interface fields alongside business fields:

| Field | Type | Required | Description |
|---|---|---|---|
| eventId | UUID | Yes | System-generated unique ID |
| eventType | String | Yes | COMP_POSTURE_CHANGED (or relevant event name) |
| eventVersion | Integer | Yes | Schema version (1 for initial) |
| eventClass | String | Yes | FACT |
| eventTimestamp | Instant | Yes | When event was produced |
| sourceService | String | Yes | compensation-svc |
| entityScope | String | Yes | csp |
| entityId | String | Yes | csp_id value |
| partitionKey | String | Yes | csp_id value |
| correlationId | UUID | No | If part of workflow chain |
| aggregateType | String | Yes | CompensationPosture (or relevant aggregate) |
| actor | String | Yes | SYSTEM |
| causationId | UUID | No | event_id of the trigger event |
| occurredAt | Instant | Yes | Business timestamp |
| previousPosture | String | Yes | Business field |
| newPosture | String | Yes | Business field |
| postureReason | String | Yes | Business field |
| effectiveAt | ISO-8601 | Yes | Business field |

**Every emitted event must include the full envelope. No event may list only business fields.**

### Element 8: T7/T9 Revert Logic Pseudocode

The current spec says "Revert to highest remaining active trigger state." This requires developer interpretation.

**Replace with explicit resolution algorithm:**

```
FUNCTION resolvePostureFromActiveTriggers(active_triggers: JSONB[]):
    IF active_triggers contains 'RESTRICTED':
        RETURN 'FINANCIAL_HOLD'
    ELSE IF active_triggers contains 'FPV_FLAGGED':
        RETURN 'PAYOUT_FROZEN'
    ELSE IF active_triggers contains 'CAPABILITY_RESET':
        RETURN 'SUPPORT_MODIFIED'
    ELSE IF active_triggers is empty:
        RETURN 'FULL'
    ELSE:
        LOG_UNEXPECTED_TRIGGER_STATE(active_triggers)
        RETURN 'FULL'  -- safe fallback, alert ops
```

**This pseudocode must be in the spec.** Every trigger value that can appear in active_triggers must be listed. The resolution order must be explicit. The fallback for unexpected values must be defined.

**Total coverage rule:** Every possible value of active_triggers that the system can produce (from Enforcement OS, Quality OS, CIS) must appear explicitly in the pseudocode or be caught by the ELSE fallback with an ops alert. If a new trigger value is added to any upstream OS in the future, this function must be amended — the fallback catches it safely but alerts that the pseudocode is incomplete.

**Add to §3.2 transition table for T7 and T9:** Reference this function. "Revert posture = resolvePostureFromActiveTriggers(active_triggers)."

### Element 9: Idempotency and Retry Behavior

For each consumed event handler, add:

```
| Idempotency check | processed_events using event_id + csp_id. Duplicate → 200 + LOG_DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith retries. CS must be idempotent — same event processed twice produces identical state. |
| Replay safety | Side effects (posture change events) are emission-safe on replay per CEF §3. Replay mode suppresses HttpRoutingPublisher. |
```

**Every handler must state:**
- What the idempotency key is (event_id + csp_id for most CS handlers)
- What happens on duplicate (200 + specific log code)
- Whether retries are safe (always yes if idempotent, state why)
- Whether side effects are replay-safe (reference CEF §3)

**Key consistency rule:** Idempotency key must match the ESR entity_scope + partition_key rule for the event being consumed. For CS (csp-scoped service), this means event_id + csp_id for csp-scoped events, event_id + connection_id for connection-scoped events. Do not invent a key that diverges from the ESR entity scope.

### Element 10: Ordering / Precedence Reference

For each consumed event handler, state:

```
| Ordering dependency | YES / NO — references CEF §1. If YES, this handler requires events 
|                     | to arrive in timestamp order for correct processing. |
| Precedence applies  | YES / NO — references CEF §2. If YES, this event participates in 
|                     | same-timestamp precedence resolution. State precedence level. |
| Out-of-order behavior | What happens if this event arrives after a later-timestamped event 
|                       | for the same partition_key has already been processed. 
|                       | Options: reject + log, accept with recompute, accept as no-op. |
```

**Without this, CS lags behind CEF integration.** Every handler must explicitly state its relationship to ordering and precedence — even if the answer is "NO, this handler is order-independent."

---

## What NOT To Do

- **Do not change the domain logic.** Consultant approved the architecture. Don't touch terminal state model, correction path, authority boundaries, posture state machine.
- **Do not change emitted event names or payloads.** ESR is locked. Add envelope fields that are already mandatory — don't invent new business fields.
- **Do not add new states or transitions.** The state machine is correct. You're adding implementation contract detail, not governance behavior.
- **Do not re-derive anything from OS.** CS correctly implements Compensation OS v1.9. This uplift is spec-to-codegen depth, not spec-to-OS alignment.

---

## How To Execute

### Step 1: Open PS v1.3 side by side

PS is the reference standard. Every handler in PS has the depth CS needs. When in doubt about format, look at PS.

### Step 2: Process each CS §5 handler one at a time

For each consumed event handler in CS §5:
1. Add state derivation (Element 1)
2. Add authorization line (Element 2)
3. Add semantic validation with failure paths (Element 3)
4. Add guard conditions (Element 4)
5. Add guard failure behavior with HTTP codes and log codes (Element 5)
6. Add full inbound payload table from ESR (Element 6)
7. Add idempotency/retry/replay behavior (Element 9)
8. Add ordering/precedence reference (Element 10)

### Step 3: Process each CS §4 emitted event

For each emitted event in CS §4:
1. Add full DomainEvent envelope fields (Element 7)

### Step 4: Fix T7/T9 revert logic

1. Add resolvePostureFromActiveTriggers pseudocode (Element 8)
2. Reference from T7 and T9 transition rows in §3.2

### Step 5: Bump version

- CS Build Spec v1.2 → v1.3
- Version history: "Completeness uplift. All §5 handlers brought to codegen-contract depth: state derivation, authorization, semantic validation, guard conditions, guard failure behavior, full inbound payload tables, idempotency/retry behavior, ordering/precedence reference added per handler. Emitted events updated with full DomainEvent envelope. T7/T9 revert logic pseudocoded. No domain logic changes — consultant-approved architecture unchanged."

---

## Verification (Adit Cross-Review)

After Mukul completes, Adit verifies:

| # | Check | Method |
|---|---|---|
| 1 | Every §5 handler has state derivation | Read each handler — TRUTH-DERIVED or SEQUENCE-DEPENDENT present |
| 2 | Every §5 handler has authorization | ServiceAuthorizationFilter + source service named |
| 3 | Every §5 handler has semantic validation with failure paths | Every required field has a "what if missing/invalid" response. No validation depends on downstream service availability. |
| 4 | Every §5 handler has guard conditions | Terminal states, duplicates, edge cases all covered. Guards are mutually exhaustive — every state combination maps to proceed, no-op, or error. |
| 5 | Every §5 handler has guard failure behavior | Specific HTTP code + log code for every guard failure |
| 6 | Every §5 handler has full inbound payload table | ESR envelope (10 fields) + business fields, all with types and required flags |
| 7 | Every §4 emitted event has DomainEvent envelope | eventId, eventType, eventVersion, eventClass, sourceService, entityScope, entityId, partitionKey, aggregateType, actor, causationId, occurredAt all present |
| 8 | T7/T9 revert pseudocode present | resolvePostureFromActiveTriggers with every trigger value, explicit resolution order, and total coverage (every possible trigger value listed or caught by fallback) |
| 9 | Every §5 handler has idempotency/retry | Key matches ESR entity_scope + partition_key rule. Duplicate behavior, retry safety, replay safety all stated. |
| 10 | Every §5 handler has ordering/precedence reference | YES/NO for ordering dependency (CEF §1), YES/NO for precedence (CEF §2), out-of-order behavior explicitly stated |
| 11 | No domain logic changed | State machine, correction path, authority boundaries unchanged from v1.2 |

**All 11 pass → CS v1.3 is codegen-ready. Any fail → fix and re-check.**

---

## Also: Completeness Check on CLS and DAS

After CS uplift is done, run the same 10-element check against CLS v1.5 and DAS v1.2 (30 minutes each). They likely pass — 3 and 2 rounds of consultant review respectively. But "likely" is not "verified." Confirm before Devender gets deep into those builds.

| Spec | Expected result | Owner |
|---|---|---|
| CLS v1.5 | Likely PASS (3 consultant rounds) | Adit checks |
| DAS v1.2 | Likely PASS (2 consultant rounds) | Adit checks |

If either fails any element → same uplift pass as CS. Flag to Satyam.

---

## Timeline

| Action | Owner | Effort |
|---|---|---|
| CS §5 handler uplift (10 elements × ~16 handlers) | Mukul | ~1 day |
| CS §4 emitted event envelope addition | Mukul | ~2 hours |
| T7/T9 pseudocode | Mukul | ~30 min |
| Version bump + history | Mukul | ~15 min |
| Adit cross-review (11-check verification) | Adit | ~2 hours |
| CLS + DAS completeness check (10 elements each) | Adit | ~1 hour total |

**Total: ~1.5 days. CS v1.3 enters codegen queue after Adit signs off.**

---

*CS Completeness Uplift Instructions | March 24, 2026 | Wiom Internal*
