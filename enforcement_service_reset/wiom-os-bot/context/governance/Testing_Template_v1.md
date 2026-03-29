# Backend Testing Template v1.0

**Date:** March 25, 2026
**Governed by:** Wiom Backend Testing Standard v1.0
**Usage:** Copy this template for each service. Fill in service-specific sections from build spec.

---

## How to Use

1. Copy this file as `{ServiceName}_Test_Plan.md`
2. Fill §0 with service context
3. Fill §1 with testability surfaces (must exist before QA starts)
4. Fill §2-§5 by reading build spec §5, §6, §6B section by section
5. Fill §6-§8 from CEF applicability matrix and risk assessment
6. Fill §9 with environment setup
7. Verify §10 exit criteria before declaring test-complete

**Rule:** If a category doesn't apply (e.g., service has no ingress endpoints), mark it N/A with reason. Do not silently skip.

---

## §0 — Test Objective

| Field | Value |
|---|---|
| Service name | [e.g., Payment Service (PS)] |
| Kubernetes name | [e.g., payment-svc] |
| Build spec version | [e.g., PS v1.4] |
| CEF §11 ordering | [YES / NO] |
| CEF §11 precedence | [YES / NO] |
| CEF §11 replay | [YES / NO] |
| CEF §11 ingress | [YES / NO] |
| State store tables | [list all §3.3 tables] |
| Consumed events (§5) | [count] |
| Commands / ingress (§6) | [count] |
| Read endpoints (§6B) | [count] |
| Estimated total tests | [calculate from counts below] |

**Primary risk this test plan controls:**

[One sentence. e.g., "PS handles real money. Primary risk is incorrect wallet balance, double-withdrawal, or settlement corruption. Tests must prove money-safety under concurrent operations."]

---

## §0.5 — Spec-to-Test Coverage Map (Mandatory)

**This section proves nothing was skipped.** Every spec clause must trace to at least one test ID. If a clause has no test, it is either untested (gap) or untestable (document why).

### Build Spec §5 Handlers → Test IDs

| Handler (consumed event) | Test IDs | Coverage |
|---|---|---|
| [e.g., SETTLEMENT_LOCKED] | [e.g., H-01-01 through H-01-09] | [e.g., happy + 3 guards + dedup + auth + payload + audit + processed_events] |
| [next handler] | | |

### Build Spec §6 Commands → Test IDs

| Command / Ingress | Test IDs | Coverage |
|---|---|---|
| [e.g., POST /ingress/withdraw] | [e.g., I-01-01 through I-01-13] | [e.g., happy + dedup + auth × 4 + validation × 3 + canonical emission + guards] |
| [next command] | | |

### Build Spec §6B Read Endpoints → Test IDs

| Read Endpoint | Test IDs | Coverage |
|---|---|---|
| [e.g., GET /payment/{csp_id}/wallet-summary] | [e.g., R-01-01 through R-01-13] | [e.g., fields + envelope + auth × 3 + empty state + pagination + snake_case + no side effects] |
| [next endpoint] | | |

### CEF Rules Applied → Test IDs

| CEF Section | Applies? | Test IDs |
|---|---|---|
| §1 Ordering | [YES/NO] | [e.g., O-01 through O-04] |
| §2 Precedence | [YES/NO] | [e.g., O-03, O-04] |
| §3 Replay | [YES/NO] | [e.g., RP-01 through RP-04] |
| §4 Duplicate handling | YES (all services) | [e.g., H-xx-02 for each handler] |
| §5 Ingress | [YES/NO] | [e.g., I-xx-01 through I-xx-13] |
| §8 Naming | YES (all services) | [e.g., H-CI-01 (automated)] |
| §9 Correlation | [YES/NO] | [e.g., J-05] |

### ESR Events → Test IDs

| Event | Direction | Test IDs |
|---|---|---|
| [e.g., SETTLEMENT_LOCKED] | Consumed | [e.g., H-01-01 through H-01-09] |
| [e.g., WITHDRAWAL_COMPLETED] | Emitted | [e.g., I-01-11 (canonical emission)] |

**Completeness rule:** If any row has an empty "Test IDs" column at exit, the test plan is incomplete. Flag why: untested (gap), deferred (with justification), or unreachable (with rationale).

**Enforcement rule:** Coverage map must be reviewed before code review begins. Missing mapping blocks PR merge. This is not documentation — it is a gate.

**Unreachable path rule:** If a spec clause cannot be tested (e.g., requires infrastructure not yet available, or represents a theoretical path with no triggerable input), it must be explicitly marked as "UNREACHABLE" with justification. Silent omission is not allowed. Every spec clause must appear in the coverage map — either mapped to test IDs, deferred with justification, or marked unreachable with rationale.

---

## §1 — Testability Surfaces

**All must exist before QA starts. Missing surface = QA blocked.**

| Surface | Endpoint / Mechanism | Status |
|---|---|---|
| Admin state lookup | `GET /admin/{entity_id}/state` | [ ] Implemented |
| Async job trigger | `POST /admin/trigger-batch/{job-name}` | [ ] Implemented |
| Clock override | `OverridableClock` bean (`@Profile("test", "qa")`) | [ ] Implemented |
| Fixture reset | [Idempotent seed script path] | [ ] Tested |
| Test data isolation | [Dedicated entity per scenario — list entities] | [ ] Verified |

**Admin endpoint safety:**
- [ ] All admin endpoints have `@Profile("test", "qa")`
- [ ] All admin endpoints have `@PreAuthorize("hasRole('ADMIN')")`
- [ ] Admin endpoints excluded from production gateway routes
- [ ] Verified not reachable in production profile

---

## §2 — Unit Test Matrix

Pure logic tests. No DB, no network, no Spring context. Fast and deterministic.

| # | Function / Logic | Input | Expected Output | Source |
|---|---|---|---|---|
| U-01 | [e.g., resolvePostureFromActiveTriggers] | [e.g., ["RESTRICTED"]] | [e.g., FINANCIAL_HOLD] | [e.g., CS §3.2 T7/T9] |
| U-02 | [e.g., computeAvailableBalance] | [e.g., balance=1000, reserved=300] | [e.g., 700] | [e.g., PS §6B wallet-summary] |
| U-03 | [e.g., validateIfscFormat] | [e.g., "SBIN0001234"] | [e.g., true] | [e.g., PS §6 register-bank] |

**How to populate:** Read every computation, validation function, and guard logic in the build spec. Each becomes a unit test row.

---

## §3 — Handler Test Matrix

**One section per consumed event handler in §5. Copy this block for each handler.**

### Handler: [EVENT_NAME] (from [source-service])

**Spec reference:** §5 handler table for [EVENT_NAME]

**Contract behavior tests** (API contract, auth, payload shape):

| # | Test | Input State | Event Payload | Expected | HTTP | Log Code |
|---|---|---|---|---|---|---|
| H-[nn]-01 | Happy path — correct HTTP response | [normal state] | [valid payload] | 200 OK | 200 | — |
| H-[nn]-02 | Idempotency — duplicate returns no-op | [after happy path] | [same event_id + partition_key] | No-op | 200 | LOG_DUPLICATE_EVENT_DISCARDED |
| H-[nn]-03 | Wrong source service | [any] | [valid payload, wrong X-Source-Service] | Rejected | 403 | LOG_UNAUTHORIZED_CALLER |
| H-[nn]-04 | Missing source service header | [any] | [no X-Source-Service] | Rejected | 403 | — |
| H-[nn]-05 | Missing required field: [field] | [normal state] | [field X removed] | Rejected | 400 | LOG_INVALID_PAYLOAD |
| H-[nn]-06 | Invalid field type | [normal state] | [string where number expected] | Rejected | 400 | LOG_INVALID_PAYLOAD |

**Domain logic tests** (state mutation, guards, persistence):

| # | Test | Input State | Event Payload | Expected | Verify |
|---|---|---|---|---|---|
| H-[nn]-07 | State mutated correctly | [normal state] | [valid payload] | [exact state change from spec] | DB read |
| H-[nn]-08 | Entity not found | [entity doesn't exist] | [valid payload] | Not found | 404 + [log code from spec] |
| H-[nn]-09 | Terminal state guard | [entity in terminal state] | [valid payload] | No-op | 200 + [log code from spec] |
| H-[nn]-10 | [Guard from spec] | [guard condition met] | [valid payload] | [guard behavior from spec] | [HTTP + log code from spec] |
| H-[nn]-11 | Downstream event emitted | [after happy path] | [valid payload] | Canonical event on bus with correct payload | Event capture |
| H-[nn]-12 | Audit log written | [after happy path] | [valid payload] | audit_log row with trigger_event_id | DB read |
| H-[nn]-13 | processed_events written | [after happy path] | [valid payload] | Row with status=PROCESSED | DB read |

**When failures occur, this separation tells you:** Contract test failure = API wiring problem. Domain logic test failure = business logic or persistence problem. Different root cause, different fix.

**Add one row per guard failure path from the spec's handler table.** The spec gives you the HTTP code and log code — assert both.

---

## §4 — Ingress Test Matrix

**One section per command/ingress endpoint in §6. Copy this block for each.**

### Endpoint: [POST /{domain}/ingress/{action}]

**Spec reference:** §6 command table for [COMMAND_NAME]

| # | Test | Setup | Request | Expected | HTTP |
|---|---|---|---|---|---|
| I-[nn]-01 | Happy path | [valid state] | [valid payload + JWT + idempotency token] | Success, state mutated, canonical event emitted | 200/202 |
| I-[nn]-02 | Same idempotency token | [after happy path] | [same token] | Same response reconstructed from state, no second processing | 200 |
| I-[nn]-03 | Missing idempotency token | [valid state] | [no X-Idempotency-Token header] | Rejected | 400 |
| I-[nn]-04 | Invalid idempotency token | [valid state] | [non-UUID token] | Rejected | 400 |
| I-[nn]-05 | Correct CSP auth | [valid state] | [CSP's own JWT] | Success | 200/202 |
| I-[nn]-06 | Wrong CSP auth | [valid state] | [CSP A's JWT on CSP B's endpoint] | Rejected | 403 |
| I-[nn]-07 | Expired JWT | [valid state] | [expired token] | Rejected | 401 |
| I-[nn]-08 | No JWT | [valid state] | [no auth header] | Rejected | 401 |
| I-[nn]-09 | Missing required field: [field] | [valid state] | [field omitted] | Field-specific error | 400 |
| I-[nn]-10 | Boundary: [value] | [valid state] | [negative/zero/max amount] | Appropriate error | 422 |
| I-[nn]-11 | Canonical event emitted | [after happy path] | — | Assert exactly 1 canonical event on bus | — |
| I-[nn]-12 | No state change on failure | [after any failure] | — | State unchanged, no event emitted | — |
| I-[nn]-13 | [Guard from spec] | [guard condition] | [valid payload] | [guard behavior from spec] | [from spec] |

---

## §5 — Read Contract Test Matrix

**One section per §6B GET endpoint. Copy this block for each.**

### Endpoint: [GET /{domain}/{entity_id}/{view}]

**Spec reference:** §6B for [view name]

| # | Test | Setup | Expected | Automated? |
|---|---|---|---|---|
| R-[nn]-01 | All §6B fields present | [entity with data] | Every field listed in §6B is in response | Yes — CI/CD |
| R-[nn]-02 | No extra fields | [entity with data] | Zero fields not listed in §6B | Yes — CI/CD |
| R-[nn]-03 | Response envelope | [entity with data] | data_freshness + last_updated_at + service + version present | Yes — CI/CD |
| R-[nn]-04 | Entity not found | [non-existent ID] | 404 | Automate |
| R-[nn]-05 | Empty state | [entity exists, no data] | 200 with empty/zero values, not 404 | Automate |
| R-[nn]-06 | Owner auth | [CSP reads own data] | Success | Automate |
| R-[nn]-07 | Cross-entity auth | [CSP A reads CSP B] | 403, ENTITY_OWNERSHIP_VIOLATION | Automate |
| R-[nn]-08 | No auth | [no JWT] | 401 | Automate |
| R-[nn]-09 | All fields snake_case | [any response] | Every JSON key is snake_case | Yes — CI/CD |
| R-[nn]-10 | Pagination: page 0 | [>20 records] | Correct page size, has_more=true | Automate |
| R-[nn]-11 | Pagination: no duplicates | [>20 records] | Page 0 ∩ Page 1 = empty set | Automate |
| R-[nn]-12 | No side effects | [before and after GET] | State unchanged, no events emitted, no audit rows | Automate |
| R-[nn]-13 | Freshness source correct | [known last event time] | last_updated_at matches last event timestamp | Automate |

**R-[nn]-01, R-[nn]-02, R-[nn]-03, R-[nn]-09 must be automated and run on every build.**

**Canonical response fixtures (mandatory):**

For every §6B endpoint, create a `{endpoint}_expected.json` fixture per representative scenario (e.g., active CSP with data, empty CSP, edge state). The contract test compares the actual response against this fixture. Field presence alone does not catch wrong derived values — the fixture catches them.

```
test/fixtures/
  wallet-summary/
    active_with_bank.json        # CSP with balance + bank + withdraw enabled
    active_no_bank.json          # CSP without bank → NO_BANK_REGISTERED
    hold_state.json              # CSP in HOLD → STATE_HOLD reason
    zero_balance.json            # CSP with zero → ZERO_BALANCE reason
  earnings/
    with_withdrawals.json        # Cycle with settlement + withdrawal entries
    empty.json                   # New CSP → empty items array
```

These fixtures are derived from §6B response field tables + §3.3 state store values. If the spec changes, the fixture changes. The fixture is not test-specific — it is spec-derived. **Fixtures must be derived from Build Spec §6B. Test code may not define fixture structure independently.** If a fixture field does not trace to §6B, it is either wrong or §6B has a gap.

---

## §6 — Integration / Workflow Test Suite

Multi-step flows that exercise the service's lifecycle end to end.

| # | Workflow | Steps | Expected Outcome | Dependencies |
|---|---|---|---|---|
| W-01 | [e.g., Full withdrawal lifecycle] | [1. POST withdraw → 2. Batch trigger → 3. Bank callback success] | [Balance reduced, execution COMPLETED, visible in earnings] | [Batch trigger endpoint, mock bank] |
| W-02 | [e.g., Settlement + correction chain] | [1. Settlement locked → 2. Settlement completed → 3. Correction issued] | [Original settlement immutable, correction as side-car] | [Event injection] |

**How to populate:** Read §5 and §6 for multi-event chains. Read §11 adversarial scenarios. Each becomes a workflow test.

---

## §7 — Concurrency / Ordering Suite

**Mandatory for every stateful service.** Do not skip.

### Concurrency (CEF §11 = any state mutation)

| # | Test | Setup | Expected |
|---|---|---|---|
| C-01 | Same entity, same idempotency token, 2 concurrent threads | Both threads POST simultaneously | Exactly one processes, other gets dedup response |
| C-02 | Same entity, different tokens, 2 concurrent threads | Both threads POST simultaneously | Optimistic lock fires, one retries, both succeed or one fails gracefully |
| C-03 | Read during write | GET while POST is processing | Consistent data returned (not partial state) |
| C-04 | Optimistic lock retry exhaustion | Force 4+ concurrent mutations | After 3 retries, handler returns error, no corrupt state |
| C-05 | Duplicate event delivery under concurrent arrival | Same event_id + partition_key sent by 2 threads simultaneously | Exactly one processes, other gets DUPLICATE in processed_events. No double state mutation. |

### Ordering (only if CEF §11 ordering = YES)

| # | Test | Setup | Expected |
|---|---|---|---|
| O-01 | Out-of-order arrival | Event B (t=10) sent before Event A (t=5) | Both processed in timestamp order |
| O-02 | Late event after watermark | Event with timestamp < last_processed | FAILED in processed_events, LOG_LATE_EVENT_REJECTED |
| O-03 | Equal timestamp, different precedence | Two events same timestamp | Higher precedence processed, lower SUPERSEDED |
| O-04 | Equal timestamp, equal precedence | Two events same timestamp + same precedence | Tie-break: event_type ASC, then event_id ASC |

### Replay (only if CEF §11 replay = YES)

| # | Test | Setup | Expected |
|---|---|---|---|
| RP-01 | State mutation in replay | ReplayMode = true, send event | State mutates, no event emitted |
| RP-02 | No emission in replay | ReplayMode = true, send event | HttpRoutingPublisher not called |
| RP-03 | Command skipped in replay | ReplayMode = true, send COMMAND event | REPLAY_SKIPPED in processed_events |
| RP-04 | Normal emission after replay | ReplayMode = false after replay | Next event emits normally |

---

## §8 — Negative / Resilience Suite

| # | Test | Setup | Expected |
|---|---|---|---|
| N-01 | Unknown enum value in non-critical field | Event with unexpected enum value | No 500 — handled gracefully (log + ignore or reject) |
| N-02 | Extra JSON fields in event payload | Event with undocumented extra fields | Ignored, not rejected (forward compatibility) |
| N-03 | Missing optional fields | Event with optional fields null/absent | Processed normally — optional means optional |
| N-04 | Entity referenced but not yet created | Event arrives for entity not in state store | Clean rejection (404 + log), not NPE |
| N-05 | Stale event after entity terminal | Event for entity already in terminal state | No-op (200 + log), not error |
| N-06 | Downstream dependency failure | External dependency rejects/times out (e.g., bank reject, PGS timeout, dependency service unavailable) | Service handles gracefully — retry, revert, or fail with correct status. No corrupt state. |
| N-07 | Downstream dependency slow response | External call takes longer than timeout threshold | Timeout handled, state consistent, appropriate failure event emitted if applicable |

---

## §9 — Environment & Fixture Rules

| Rule | Implementation | Status |
|---|---|---|
| Seed script is idempotent | [path to seed SQL] — safe to re-run | [ ] Verified |
| Event script is idempotent | [path to events script] — static event IDs, handlers dedup | [ ] Verified |
| Each test scenario has dedicated entity | [list entity UUIDs per scenario] | [ ] Verified |
| No shared mutable accounts | No test modifies an entity used by another test | [ ] Verified |
| Clock overridable | OverridableClock used for all time-dependent logic | [ ] Verified |
| Async jobs triggerable | Admin trigger endpoints exist for all batch jobs | [ ] Verified |
| Tests pass in any order | Execution order does not affect results | [ ] Verified |
| All tests are deterministic | No reliance on wall clock, scheduler timing, or shared mutable state. Intermittent failure = broken test. | [ ] Verified |
| QA-only config flagged | [list any QA-specific config changes] — must be reverted before production | [ ] Reviewed |
| Reset procedure documented | [exact steps to return to clean state] | [ ] Tested |

---

## §10 — Exit Criteria

**All must be true before declaring this service test-complete.**

| # | Criterion | Status |
|---|---|---|
| 1 | Every §5 handler has ≥3 tests (happy + guard failure + dedup) | [ ] |
| 2 | Every §6 command/ingress has auth + validation + idempotency + canonical emission tests | [ ] |
| 3 | Every §6B read endpoint has automated contract conformance tests (run on every build) | [ ] |
| 4 | 3 mandatory automated checks pass: snake_case, §6B fields, DomainEvent envelope | [ ] |
| 5 | Testability surfaces verified: admin state, batch trigger, clock, isolated data | [ ] |
| 6 | Concurrency tests exist: same-token dedup, optimistic lock, duplicate delivery | [ ] |
| 7 | All tests pass | [ ] |
| 8 | Tests pass in any execution order | [ ] |
| 9 | No QA-only config changes remain unflagged | [ ] |
| 10 | Test plan document complete (this file — all sections filled) | [ ] |

**Signature:**

| Role | Name | Date | Sign |
|---|---|---|---|
| Test plan author | | | |
| Cross-reviewer | | | |
| SD sign-off | | | |

---

*Backend Testing Template v1.0 | March 25, 2026 | Wiom Internal*
*Governed by: Wiom Backend Testing Standard v1.0*
