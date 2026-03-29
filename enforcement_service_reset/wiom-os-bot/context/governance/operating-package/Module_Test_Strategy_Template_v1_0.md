# MODULE TEST STRATEGY TEMPLATE v1.0

**Status:** LOCKED
**Rule:** Every module must have a test strategy before build is considered complete.
**Principle:** Test truth first. Then architecture discipline. Then integration. Then user operation.

---

## §0. Start Here

Before writing test cases, answer:

### A. What module truth must never be wrong?

> "________________________"

### B. What frontend behavior must never be invented locally?

> "________________________"

### C. What user outcome must always be possible?

> "________________________"

If you cannot answer these 3, testing is not ready.

---

## §1. Test Objective

### 1.1 One-line objective

> Ensure **[module]** faithfully renders system truth, allows only valid actions, integrates correctly across services, and works for real CSP behavior without hidden surprises.

### 1.2 What this test strategy must prove

- The module matches OS / module design truth
- Frontend follows architecture rules
- Gateway/service/app stay contract-aligned
- CSP can actually use the surface correctly

---

## §2. Test Layers

Every module test pack must contain these 4 layers.

| Layer | Question it answers |
|---|---|
| **L1. Truth Conformance** | Does implementation match OS/module truth? |
| **L2. Frontend Architecture Compliance** | Is frontend rendering server truth instead of inventing logic? |
| **L3. Integration & Contract** | Do service, gateway, and app agree on payloads, actions, and consequences? |
| **L4. User Scenario Validation** | Can a CSP complete the real task without confusion or surprise? |

---

## §3. Module Truth Reference

### 3.1 Source artifacts

List only the binding sources:

| Artifact | Version |
|---|---|
| Module design | |
| Visual spec | |
| API contract | |
| Primary OS | |
| Secondary OS (if any) | |

### 3.2 Truth under test

| Type | What |
|---|---|
| States | |
| Actions | |
| Consequences | |
| Role rules | |
| Non-scope rules | |

---

## §4. Layer 1 — Truth Conformance Tests

### 4.1 Purpose

Verify the module reflects the correct state, action, and consequence model.

### 4.2 Test case template

| Field | Value |
|---|---|
| Test ID | L1-{module}-{nn} |
| Scenario name | |
| Source truth | OS doc + section reference |
| Input state / fixture | |
| Expected rendered truth | |
| Expected allowed action | |
| Expected consequence visibility | |
| **Forbidden behavior** | Binary anti-cases (see §4.4) |
| Evidence | |

### 4.3 Required truth coverage

You must cover at least:

- Every visible state
- Every allowed action
- Every consequence type
- Every terminal / blocked state
- Missing-data handling
- Role differences
- One "nothing to do" case

### 4.4 Forbidden behavior rules

Forbidden behavior must be binary, not descriptive.

```
❌ WRONG (descriptive):  "should not show wrong state"

✅ RIGHT (binary):
  "must not show action CTA when allowed_actions = []"
  "must not show ₹0 when carry_fee field is null"
  "must not render countdown from local timestamp math"
  "must not show ADMIN withdraw CTA"
  "must not display advisory text ('return this to save money')"
```

Each forbidden behavior is a single testable assertion that is either violated or not.

---

## §5. Layer 2 — Frontend Architecture Compliance Tests

### 5.1 Purpose

Verify frontend obeys architecture discipline.

### 5.2 Standard architecture rules

For every module, explicitly test:

| # | Rule | Pass condition |
|---|---|---|
| 1 | No local business-rule computation | App never computes state, money, eligibility, countdowns, or consequences |
| 2 | No derived actions | App renders only server-sent `allowed_actions` |
| 3 | Gateway-only reads | App does not orchestrate multiple backend services directly |
| 4 | Summary vs detail discipline | List uses summary payload, detail uses detail payload |
| 5 | Cached-first read behavior | Screen shows cached state first when available, then refreshes |
| 6 | Command-authoritative writes | App waits for server confirmation on state-changing actions |
| 7 | Missing data handling | App shows "—" or hidden block per spec, never invents defaults |
| 8 | Server order preserved | No local sort/filter/group unless spec explicitly allows |
| 9 | No hidden interaction dependency | No long-press / hidden gestures unless explicitly specified |
| 10 | Role enforcement visible | Owner/admin surfaces behave as spec says, from server response |
| 11 | No new UI block without server field | Every rendered element maps to a server-sent field |
| 12 | No hardcoded Hindi strings | All from copy keys |
| 13 | Offline non-queueable actions blocked | Per offline policy matrix |
| 14 | No local countdown/timer computation | Days/deadlines from server only |
| 15 | No cross-item aggregation | Unless server provides the aggregate |

### 5.3 Architecture test case template

| Field | Value |
|---|---|
| Test ID | L2-{module}-{nn} |
| Rule under test | Which of the 15 rules |
| Trigger | What frontend action/render triggers the check |
| Expected architecture behavior | |
| **Forbidden behavior** | Binary anti-case |
| Evidence | |

---

## §6. Layer 3 — Integration & Contract Tests

### 6.1 Purpose

Verify the service, gateway, and app all agree on the same truth.

### 6.2 Must-cover integration paths

| Path | What must be proven |
|---|---|
| Service → Gateway | All required fields exist and map correctly |
| Gateway → App | App renders payload without reinterpretation |
| Command → Service | Action succeeds/rejects per contract |
| Post-command refresh | Affected surfaces refresh/invalidate correctly |
| Role/permission path | Gateway/service enforce same permission model |
| Cross-module effect | Downstream consequence appears where expected |

### 6.3 Contract test case template

| Field | Value |
|---|---|
| Test ID | L3-{module}-{nn} |
| Integration path | Which chain (service → gateway → app) |
| Input payload / action | |
| Expected API behavior | |
| Expected app behavior | |
| **Forbidden mismatch** | Binary anti-case |
| Evidence | |

---

## §7. Layer 4 — User Scenario Validation

### 7.1 Purpose

Verify a real CSP can answer the core question and complete the intended task.

### 7.2 User scenario template

| Field | Value |
|---|---|
| Scenario ID | L4-{module}-{nn} |
| User reality | Task in CSP's Hindi |
| Starting condition | What system state exists |
| Task user tries to complete | |
| Expected time-to-understand | Glance time (2-5 seconds) |
| Expected time-to-complete | Action time (10-30 seconds) |
| Surprise risk to watch | What might confuse CSP |
| Success criteria | What constitutes pass |
| Failure signal | What constitutes fail |

### 7.3 Required scenario coverage

At minimum include:

- One glance-only scenario (2-second comprehension test)
- One single-item action scenario (complete one task)
- One blocked / no-action-needed scenario (correctly understands nothing to do)
- One error / failed action scenario (sees failure, knows what happened)
- One role-restricted scenario (admin sees different surface)
- One stale / delayed-data trust scenario (trusts data with freshness indicator)

---

## §8. Scenario Matrix

Every module must test across these dimensions:

| Dimension | Cases |
|---|---|
| **Normal** | Happy path — everything works |
| **Edge** | Boundary states, near-threshold, terminal states |
| **Missing data** | Null / absent fields — "—" rendering |
| **Stale data** | Cached-first, refresh-later, stale indicator |
| **Permissions** | OWNER vs ADMIN role differences |
| **Multi-item** | Batch operations (if module supports) |
| **Network** | Slow 3G / offline / reconnect |
| **Partial failure** | Some succeed, some fail |
| **Cross-module** | Consequence visible in dependent module |

Agents can expand this matrix. Humans define which cells matter.

---

## §9. Test Ownership

| Role | Owns |
|---|---|
| Product / system designer | Truth conformance cases, user scenarios, pass criteria |
| Backend engineer | Service logic tests, contract fixtures, integration correctness |
| Frontend engineer | Architecture compliance, rendering correctness, cache/loading behavior |
| QA / test agents | Scenario expansion, regression coverage, edge-case execution |

### Rule

Agents may expand and execute cases.
Agents do **not** define truth.

---

## §10. Test Readiness Gate

A module is not ready unless all 4 pass.

### G1. Truth Gate

- [ ] All key states represented correctly
- [ ] All allowed actions correct per state
- [ ] All consequences visible where required
- [ ] Non-scope violations absent
- [ ] Forbidden behaviors confirmed absent

### G2. Architecture Gate

- [ ] No local derived logic found
- [ ] No invalid client orchestration
- [ ] Correct cache/refresh behavior
- [ ] Correct role handling from server
- [ ] All 15 architecture rules pass

### G3. Integration Gate

- [ ] Contract fields complete (no missing, no extra)
- [ ] Commands and reads agree on truth
- [ ] Cross-module effects visible where expected
- [ ] Post-command invalidation works
- [ ] Idempotency verified

### G4. User Gate

- [ ] 2-second question answered correctly
- [ ] Core task completed without confusion
- [ ] No hidden surprise consequence
- [ ] CSP knows next step (or that no action needed)
- [ ] No trust issue raised

---

## §11. Outputs Required

Every module test pack must produce:

1. **Truth Cases** (L1) — 15-30 scenarios
2. **Architecture Compliance Cases** (L2) — 8-12 scenarios + 15-rule checklist
3. **Integration Cases** (L3) — 15-25 scenarios
4. **User Scenarios** (L4) — 5-10 scenarios
5. **Canonical Fixture Set** — one per state, versioned to API contract
6. **Regression Pack** — 10-15 critical scenarios for ongoing protection
7. **Readiness Gate Result** — G1-G4 pass/fail

---

## §12. Critical Rule

> **If modules are interfaces to state machines, test cases are interfaces to truth.**

Do not test screens as pictures. Test:

- State
- Action
- Consequence
- Ownership
- User outcome

---

## Appendix A — Frontend Guardrail Checklist (Per PR)

Apply on every frontend PR. Any violation → PR rejected.

- [ ] No new local state machine introduced
- [ ] No local money computation
- [ ] No derived actions (only renders `allowed_actions`)
- [ ] No countdown/date logic unless server-sent
- [ ] No direct multi-service orchestration from app
- [ ] Summary endpoint used for list surface
- [ ] Detail endpoint used for drilldown
- [ ] Missing data handled explicitly ("—")
- [ ] Cached-first / refresh behavior preserved
- [ ] Role restrictions visible and enforced from server
- [ ] No hardcoded Hindi strings
- [ ] Server order preserved (no local sort)
- [ ] Offline: non-queueable actions blocked with message

---

## Appendix B — Standard Evidence Types

Use consistent evidence for all test cases:

| Evidence type | When to use |
|---|---|
| Screenshot / screen recording | L1 truth conformance, L4 user scenarios |
| Request/response fixture | L3 integration, contract verification |
| Rendered JSON snapshot | L2 architecture (verify app renders server data as-is) |
| Regression test output | Regression runs |
| User scenario observation note | L4 field tests |
| Code review finding | L2 architecture compliance |

---

**One-line anchor:**

> **"Truth first. Architecture second. Integration third. User trust last — but mandatory."**

---

*Module Test Strategy Template v1.0 | March 25, 2026 | LOCKED*
