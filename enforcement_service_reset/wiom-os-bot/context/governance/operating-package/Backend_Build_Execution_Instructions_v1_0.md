# Backend Build Execution — Team Instructions

**Date:** March 25, 2026
**From:** Satyam (SD)
**To:** Devender (code agent operator), Mukul (SD1, QA + spec authority), Adit (SD2, cross-review)
**Status:** All 15 specs are codegen-ready. Phase 2 begins now.

---

## Roles

| Person | Role | Owns |
|---|---|---|
| **Devender** | Code agent operator | Runs Claude Code agent. Produces code + generated tests. Does NOT decide what to build — the spec decides. |
| **Mukul** | QA + spec authority | Writes test plans per Testing Template. Runs QA. Reviews code against spec. Owns §6B additions. Owns test plan sign-off. |
| **Adit** | Cross-reviewer | Cross-reviews code against spec. Cross-reviews test plans. Flags spec gaps. Does NOT write code or run QA. |
| **Satyam** | Gates | Signs off test plan completeness. Signs off production readiness. Resolves spec conflicts. |

**One hard rule:** Devender does not test his own code. Mukul does not write code. The person who builds is never the person who verifies.

---

## Workflow Per Service

```
Phase A: Mukul prepares (before Devender touches the service)
Phase B: Devender generates code (agent + spec)
Phase C: Adit reviews code (against spec)
Phase D: Mukul runs QA (against test plan)
Phase E: Fix loop (if failures found)
Phase F: Sign-off
```

---

## Phase A — Mukul Prepares (Before Codegen)

**Time:** ~2-3 hours per service

### A1. Write §6B (if not already done)

Check: does this service's build spec have §6B? If not, write it per the §6B Batch Instructions already issued. PS v1.4 is the reference pattern.

### A2. Write Test Plan

Copy Testing Template v1.0. Fill sections §0 through §10 for this service:

| Section | What to do | Input |
|---|---|---|
| §0 | Service context, risk statement | Build spec cover page |
| §0.5 | Spec-to-Test Coverage Map — map every §5 handler, §6 command, §6B endpoint, CEF rule to test IDs | Build spec + CEF §11 matrix |
| §1 | List testability surfaces required | CLAUDE.md testability section |
| §2 | Unit tests for pure logic (guards, computations, validations) | Build spec §3.2 (transitions), §5 (guards), §6B (derived fields) |
| §3 | Handler tests — one section per §5 consumed event | Build spec §5 handler table, row by row |
| §4 | Ingress tests — one section per §6 command/ingress endpoint | Build spec §6 command table |
| §5 | Read contract tests — one section per §6B GET endpoint | Build spec §6B |
| §6 | Integration workflows — multi-step chains | Build spec §11 adversarial scenarios |
| §7 | Concurrency/ordering/replay tests | CEF §11 matrix for this service |
| §8 | Negative/resilience tests | Standard list + service-specific risks |
| §9 | Environment rules — seed data, fixture strategy, clock needs | Service-specific |
| §10 | Exit criteria checklist | Copy from Testing Standard v1.0 |

### A3. Create Response Fixtures

For every §6B endpoint, create `{endpoint}_expected.json` fixture files derived from §6B response field tables + §3.3 state store values. One fixture per representative scenario.

### A4. Adit Cross-Reviews Test Plan

Adit reviews: is every §5 handler covered? Every §6 command? Every §6B endpoint? Is the coverage map complete? Any gaps or unreachable paths marked?

**Gate:** Test plan approved by Adit before Devender starts codegen for this service.

---

## Phase B — Devender Generates Code (Agent)

**Time:** ~4-8 hours per service depending on complexity

### B1. Load Context into Agent

For every service, the Claude Code agent must have these documents in context:

```
1. CLAUDE.md                              (repo root — always loaded)
2. {Service}_Build_Spec_v{X}.md           (the specific service spec)
3. ESR payloads for this service           (consumed + emitted events)
4. Testing Template for this service       (Mukul's test plan — so agent generates matching tests)
```

**Do NOT load:** Other services' specs, OS documents, architecture documents. The build spec is the sole input.

### B2. Generate Code

Agent generates in this order:

```
Step 1: Domain entities (§3.3 state store → JPA entities)
Step 2: Event DTOs (ESR payloads → Kotlin data classes with @JsonProperty)
Step 3: Event handlers (§5 handler table → one handler per consumed event)
Step 4: Commands / ingress controllers (§6 → controllers)
Step 5: Read controllers (§6B → ReadController)
Step 6: Database migrations (§9 → Flyway scripts)
Step 7: Testability surfaces (admin state lookup, batch trigger, clock override)
Step 8: Generated tests (from test plan — agent generates test stubs matching Mukul's test IDs)
```

### B3. Agent Self-Check (Before Committing)

Agent runs these checks before producing output:

| Check | How |
|---|---|
| Every @JsonProperty is snake_case | Grep all DTOs |
| Every §6B response field is present | Compare ReadController returns against §6B field list |
| Every consumed event DTO matches ESR | Compare field names and types |
| Every emitted event has full DomainEvent envelope | Check interface implementation |
| Every handler has idempotency check | Grep for processedEventsRepository at handler entry |
| Every handler has auth check | Grep for X-Source-Service validation |
| Every ingress has X-Idempotency-Token | Grep for header requirement |
| Admin endpoints have @Profile("test", "qa") | Grep all /admin/ endpoints |

**If any check fails, agent fixes before outputting code.**

### B4. Commit and PR

Devender commits the agent output. Opens PR. PR description includes:

```
Service: {name}
Build Spec Version: v{X}
CEF Version: v1.0
CLAUDE.md Version: {date}
Agent Self-Check: PASS (all 8 checks)
Test Plan Reference: {link to Mukul's test plan}
```

---

## Phase C — Adit Reviews Code (Against Spec)

**Time:** ~1-2 hours per service

### C1. Spec-to-Code Conformance Check

Adit opens the build spec alongside the code. Checks:

| # | Check | How |
|---|---|---|
| 1 | Every §5 handler exists in code | Count handlers in spec vs code |
| 2 | Every §5 guard exists in code | Read each handler's guard conditions in spec → verify in code |
| 3 | Every §6 command exists with correct path | Compare §6 table vs controller routes |
| 4 | Every §6B read endpoint returns exactly the right fields | Compare §6B field table vs ReadController |
| 5 | Every consumed event DTO has correct field names | Compare ESR payload vs DTO @JsonProperty |
| 6 | Every emitted event has full DomainEvent envelope | Check interface implementation |
| 7 | Idempotency present on every handler and ingress | Grep for dedup checks |
| 8 | Auth present on every handler and ingress | Grep for source service and JWT checks |
| 9 | Audit log written in same @Transactional | Check handler methods |
| 10 | processed_events written in same @Transactional | Check handler methods |

### C2. Report

Adit produces a short report:

```
Service: {name}
Spec version checked against: v{X}
Conformance result: PASS / FAIL
Issues found: {list, if any}
```

**If FAIL:** Devender re-runs agent with specific fix instructions. Adit re-reviews only the failed items.

**Gate:** Adit conformance PASS before Mukul starts QA.

---

## Phase D — Mukul Runs QA (Against Test Plan)

**Time:** ~1-2 days per service depending on complexity

### D1. Verify Testability Surfaces

Before running any tests, confirm:

| Surface | Check | Pass? |
|---|---|---|
| Admin state lookup | `GET /admin/{entity_id}/state` returns internal state | [ ] |
| Batch trigger | `POST /admin/trigger-batch/{job}` triggers async jobs | [ ] |
| Clock override | `OverridableClock` works in QA profile | [ ] |
| Test data isolation | Each scenario has dedicated entity | [ ] |
| Seed script idempotent | Re-run seed SQL — no errors, state reset | [ ] |

**If any surface is missing → STOP. Send back to Devender. Do not work around it.**

### D2. Run Automated Contract Tests First

Before manual QA:

```
1. Run snake_case scanner → all DTOs pass
2. Run §6B field conformance tests → all read endpoints pass
3. Run DomainEvent envelope check → all emitted events pass
4. Run response fixture tests → actual JSON matches expected fixtures
```

**If any automated test fails → STOP. Send back to Devender. Do not proceed to manual QA with known contract violations.**

### D3. Run Test Plan §2-§8

Execute tests in this order:

```
1. §2 Unit tests (fastest feedback)
2. §3 Handler tests (core business logic)
3. §4 Ingress tests (user-facing commands)
4. §5 Read contract tests (CSP App screens)
5. §6 Integration workflows (multi-step chains)
6. §7 Concurrency tests (production-risk)
7. §8 Negative/resilience tests (hardening)
```

### D4. Record Results

For each test:

| Test ID | Result | Notes |
|---|---|---|
| H-01-01 | PASS / FAIL | If FAIL: exact error, expected vs actual |

### D5. Update Coverage Map

After all tests run, update §0.5 coverage map with actual results. Every row should now have test IDs with PASS/FAIL status.

---

## Phase E — Fix Loop (If Failures Found)

```
Mukul finds failure
  → Mukul opens build spec to the relevant section
  → Mukul writes: "Test {ID} failed. Spec says {X}. Code does {Y}."
  → Devender opens spec section
    → If spec covers it: Devender fixes code to match spec exactly
    → If spec doesn't cover it: Devender STOPS. Flags to Mukul → Mukul flags to Satyam → spec gap resolution
  → Adit re-reviews the specific fix (not full re-review)
  → Mukul re-runs the specific failed tests + regression on related tests
```

**Critical rule:** Fixes follow the spec, not the test expectation. If the test expects something the spec doesn't say, the test is wrong — not the code.

---

## Phase F — Sign-Off

### F1. Mukul Signs Test Plan Exit Criteria

Go through Testing Standard v1.0 exit criteria one by one:

| # | Criterion | Status |
|---|---|---|
| 1 | Every §5 handler has ≥3 tests | [ ] |
| 2 | Every §6 command/ingress has auth + validation + idempotency + canonical emission | [ ] |
| 3 | Every §6B read endpoint has automated contract conformance tests | [ ] |
| 4 | 3 mandatory CI checks pass (snake_case, §6B fields, envelope) | [ ] |
| 5 | Testability surfaces verified | [ ] |
| 6 | Concurrency tests exist and pass | [ ] |
| 7 | All tests pass | [ ] |
| 8 | Tests pass in any order | [ ] |
| 9 | No QA-only config unflagged | [ ] |
| 10 | Test plan complete | [ ] |

### F2. Adit Cross-Reviews Test Results

Adit reviews Mukul's test report. Checks: are all coverage map rows filled? Any suspiciously skipped areas? Any failures marked "deferred" without justification?

### F3. Satyam Signs Off

Satyam reviews: exit criteria met, coverage map complete, no open blockers.

**After sign-off:** Service is production-ready.

---

## Service Sequencing

All 15 specs are codegen-ready. Recommended execution order:

### Wave 1 — Economic Spine (highest business value, PS already done)

| # | Service | Why first | Owner |
|---|---|---|---|
| 1 | PS | Already built + tested. Fix remaining gaps (concurrency, conformance). | Devender (fixes) / Mukul (QA) |
| 2 | CS | Compensation — CSP earnings. Directly visible to CSPs. | Devender / Mukul |
| 3 | CLS | Connection lifecycle — core business entity. | Devender / Mukul |

### Wave 2 — Core Operations

| # | Service | Why | Owner |
|---|---|---|---|
| 4 | DAS | Allocation — routes connections to CSPs. | Devender / Mukul |
| 5 | QS | Quality — drives compensation + enforcement. | Devender / Mukul |
| 6 | ES | Enforcement — drives posture changes consumed by CS, PS, DAS. | Devender / Mukul |
| 7 | CAES | Customer access — customer-facing entitlement. | Devender / Mukul |
| 8 | CRV | Recharge validator — lightweight, stateless. | Devender / Mukul |
| 9 | RV | Request validator — lightweight, stateless. | Devender / Mukul |

### Wave 3 — Support + Governance

| # | Service | Why | Owner |
|---|---|---|---|
| 10 | SRS | Complaints — complex state machine, dual clock. | Devender / Mukul |
| 11 | ACS | Asset custody — device lifecycle. | Devender / Mukul |
| 12 | CCS | Capacity — zone management. | Devender / Mukul |

### Wave 4 — Lifecycle + Intervention

| # | Service | Why last | Owner |
|---|---|---|---|
| 13 | XS | Exit — depends on most other services. | Devender / Mukul |
| 14 | CIS | Capability intervention — depends on QS, ES, CS, XS. | Devender / Mukul |
| 15 | ONB | Onboarding — partially product-blocked. | Devender / Mukul |

### Parallel Work

While Devender builds Wave 1 services:
- **Mukul** writes test plans for Wave 2 services (Phase A can run ahead)
- **Adit** cross-reviews test plans as Mukul completes them

While Devender builds Wave 2:
- **Mukul** runs QA on Wave 1 services (Phase D)
- **Mukul** writes test plans for Wave 3

This means Devender is never waiting for test plans, and Mukul is never waiting for code.

---

## Files Each Person Needs

### Devender (code generation)

| File | Purpose | Location |
|---|---|---|
| CLAUDE.md | Agent discipline rules — always loaded | Repo root |
| {Service}_Build_Spec.md | What to build | /specs/ |
| ESR payloads for this service | Event wire format | ESR sections |
| {Service}_Test_Plan.md | Test IDs to generate stubs for | /test-plans/ |

### Mukul (QA + test plans)

| File | Purpose | Location |
|---|---|---|
| Testing Standard v1.0 | Non-negotiable bar | /governance/ |
| Testing Template v1.0 | Test plan format | /governance/ |
| {Service}_Build_Spec.md | What to verify against | /specs/ |
| §6B Batch Instructions | Reference for read endpoints | /governance/ |
| Backend Test Template (PS appendix) | Reference for PS-specific missing tests | /governance/ |

### Adit (cross-review)

| File | Purpose | Location |
|---|---|---|
| {Service}_Build_Spec.md | Conformance check source | /specs/ |
| CEF v1.0 | Runtime pattern verification | /governance/ |
| {Service}_Test_Plan.md | Test plan review | /test-plans/ |
| ESR payloads | Payload conformance | ESR sections |

---

## Daily Rhythm

```
Morning standup (15 min):
  - Devender: "Building {service}. Agent on Step {N}. Blocked on {X} or nothing."
  - Mukul: "QA on {service} — {N} tests run, {M} passed, {K} failed. Test plan for {next service} at {%}."
  - Adit: "Code review for {service} — conformance {PASS/FAIL}. Test plan review for {service} — {PASS/FAIL}."

End-of-day commit:
  - Devender: PR with agent self-check results
  - Mukul: Test results updated in test plan
  - Adit: Conformance report posted on PR
```

---

## What NOT to Do

| Rule | Why |
|---|---|
| Devender does not test his own code | Builder ≠ verifier |
| Mukul does not write code | Verifier ≠ builder |
| Nobody fixes code "to make the test pass" without checking spec | Spec is truth, not the test |
| Nobody skips testability surfaces | "I'll add it later" = never |
| Nobody shares mutable test entities across scenarios | State drift kills test reliability |
| Nobody hacks business rules for QA (e.g., adding Wednesday) | Use overridable clock instead |
| Nobody proceeds to manual QA with contract test failures | Fix automated failures first |
| Nobody merges without Adit conformance check | Conformance before merge, not after |

---

*Backend Build Execution Instructions | March 25, 2026 | Wiom Internal*
