# Wiom Backend Testing Standard v1.0

**Date:** March 25, 2026
**From:** Satyam (SD)
**Applies to:** All 15 services
**Status:** BINDING — verification doctrine derived from Build Spec + CEF

---

## Purpose

This standard defines the non-negotiable testing bar for every backend service. Build Spec and CEF are upstream authority — they define what to build and how. This standard defines how to verify those two were implemented correctly. It does not override or reinterpret Build Spec or CEF. If a conflict arises between this standard and Build Spec/CEF, the Build Spec and CEF win.

**Authority chain:**

```
Build Spec (what to build)
  + CEF (how to build)
    + CLAUDE.md (how to generate code)
      + Testing Standard (how to verify) ← THIS DOCUMENT
        + Testing Template (format for each service's test plan)
```

---

## 5 Non-Negotiable Requirements

### 1. Every build spec must have a matching test plan

No service enters QA without a test plan document that follows the Testing Template (§0-§10). The test plan is created alongside the build spec, not after code is written.

**Gate:** Missing test plan = not eligible for QA.

### 2. Every §5 handler must map to at least one positive + one negative test

For every consumed event handler in the build spec:
- At least one test that exercises the happy path
- At least one test per guard failure path listed in the handler table
- At least one idempotency test (same event twice → no-op)

**Minimum per handler:** 3 tests (happy + one guard failure + dedup). Most handlers will have 5-10.

**Gate:** Handler with zero tests = service not test-ready.

### 3. Every §6 command and ingress endpoint must have auth + validation + idempotency tests

For every command or ingress endpoint:
- Auth: correct caller succeeds, wrong caller fails, no auth fails
- Validation: each required field missing → specific error
- Idempotency: same token twice → same response, no double-processing
- Canonical emission: success → exactly one event emitted

**Gate:** Command/ingress endpoint with no auth or idempotency test = service not test-ready.

### 4. Every §6B read endpoint must have contract conformance tests

For every GET endpoint in §6B:
- Exact fields from §6B are returned (no extra, no missing)
- Standard response envelope (data_freshness, last_updated_at, service, version) present
- Entity ownership enforced (CSP can only read own data)

**These tests must be automated and run on every build.** They are not manual QA — they are CI/CD pipeline checks.

**Gate:** §6B endpoint with no contract test = service not test-ready.

### 5. Every stateful service must have concurrency tests

For every service that mutates state:
- Same entity, same idempotency token, concurrent requests → exactly one processes
- Same entity, different operations, concurrent → optimistic lock handles correctly
- Duplicate event delivery under concurrent arrival → no double mutation

**Gate:** Stateful service with no concurrency test = not production-ready (may pass QA but not production gate).

---

## 3 Mandatory Automated Checks (Run on Every Build)

These are not manual tests. They run in CI/CD pipeline on every commit.

| Check | What it validates | Catches |
|---|---|---|
| snake_case scanner | All @JsonProperty values are snake_case | cycleId class bugs |
| §6B field conformance | Every read endpoint returns exactly the fields in §6B | T-14 class bugs (missing fields) |
| DomainEvent envelope check | Every emitted event implements full envelope | Missing envelope fields |

**If any of these fail, the build fails.** No human override. Fix the code.

---

## Testability Requirements (Per Service)

Before QA starts on any service, these must exist:

| Surface | What it provides | Why |
|---|---|---|
| Admin state lookup | `GET /admin/{entity_id}/state` — returns internal lifecycle state | QA must not need DB access for internal IDs |
| Async job trigger | `POST /admin/trigger-batch/{job-name}` — triggers batch jobs on demand | QA must not depend on scheduler timing |
| Overridable clock | `OverridableClock` bean in test/qa profiles | QA must not hack business rules for calendar-dependent logic |
| Isolated test data | Dedicated entity per test scenario — no shared mutable accounts | Tests must be order-independent |

**All admin/test endpoints: `@Profile("test", "qa")` only. Never reachable in production.**

---

## Environment Rules

| Rule | Rationale |
|---|---|
| All tests must be deterministic | Any reliance on wall clock, scheduler timing, or shared mutable state is a test failure — not a flaky test. If a test fails intermittently, the test is broken, not unlucky. |
| No shared mutable test accounts across test scenarios | Prevents state drift between test runs |
| All calendar-dependent logic uses injectable clock | Prevents "add Wednesday to withdrawal days" hacks |
| Async jobs triggerable via admin endpoint | Prevents timing-dependent test failures |
| Tests must pass in any execution order | Proves isolation |
| Seed scripts must be idempotent | Safe to re-run without manual cleanup |
| QA-only config changes must be flagged before production promote | Prevents config leakage (e.g., WEDNESDAY in withdrawal days) |

---

## Test Plan Exit Criteria (Per Service)

A service's test plan is complete when ALL of the following are true:

| # | Criterion |
|---|---|
| 1 | Every §5 handler has ≥3 tests (happy + guard failure + dedup) |
| 2 | Every §6 command/ingress has auth + validation + idempotency + canonical emission tests |
| 3 | Every §6B read endpoint has automated contract conformance tests |
| 4 | 3 mandatory automated checks pass on every build (snake_case, §6B fields, envelope) |
| 5 | Testability surfaces exist and verified (admin state, batch trigger, clock, isolated data) |
| 6 | Concurrency tests exist for at least: same-token dedup, optimistic lock contention, duplicate delivery |
| 7 | Test plan document follows Testing Template §0-§10 |
| 8 | All tests pass |

**If any criterion fails → service is not test-complete → does not enter production.**

### Minimum Bar vs Service-Specific Additions

This standard defines the minimum required bar. Any service may require additional tests based on money movement, lifecycle criticality, or external integration risk. Specifically:

| Risk class | Services | Additional requirements |
|---|---|---|
| Money services | PS, CS | Correction path tests, settlement chain tests, balance reconciliation |
| Exit/lifecycle services | XS, CIS, SRS | Multi-stage lifecycle tests, timer tests, escalation chain tests |
| Customer-facing ingress | CLS, CAES, QS (rating), SRS (complaints) | Rate limiting, input fuzzing, auth matrix depth |
| Zone/topology services | DAS, CCS | Multi-entity concurrency (zone-level), supply signal chain tests |

Teams must not aim for the minimum and declare victory. The minimum gates production eligibility. Service-specific risk determines production readiness.

---

## Relationship to Other Documents

| Document | What it governs | Testing Standard uses it for |
|---|---|---|
| Build Spec §5 | Handler contracts | Test cases per handler (Category A/§3 in template) |
| Build Spec §6 | Commands / ingress | Test cases per command (Category B/§4 in template) |
| Build Spec §6B | Read endpoints | Contract conformance tests (Category C/§5 in template) |
| CEF v1.0 | Runtime patterns | Ordering, replay, dedup, ingress tests (§7 in template) |
| CLAUDE.md | Codegen rules | Wire format checks, testability surfaces |
| ESR | Event payloads | Payload conformance tests |

---

*Wiom Backend Testing Standard v1.0 | March 25, 2026 | Wiom Internal*
*This standard is binding. No service enters production without meeting it.*
