# CSP App — Testing Operating Model v1.3

**Date:** March 25, 2026
**For:** Engineering, product, founder
**Principle:** Testing validates truth, not implementation. If modules are interfaces to state machines, then test cases must be interfaces to truth.
**Companion:** Module Test Strategy Template v1.0 (LOCKED) — the per-module standard. This operating model defines how to run what that template defines.

---

## How These Documents Work Together

```
Module Design Template v1.2         → defines what the module IS
Module Test Strategy Template v1.0  → defines what TRUTH to test per module
Testing Operating Model v1.2 (this) → defines WHO runs WHEN and what BLOCKS
Go-Live Operating Plan v1.0         → defines how to SHIP
Frontend Performance Rules v1.1     → defines how to keep it FAST
```

**Test Strategy Template = thinking tool (per module).** Filled before writing test cases.
**Testing Operating Model = execution system (across all modules).** Followed during and after testing.

---

## §0. Before Testing Any Module

Before writing a single test case, answer (from Test Strategy Template §0):

> **A. What module truth must never be wrong?**
>
> **B. What frontend behavior must never be invented locally?**
>
> **C. What user outcome must always be possible?**

If you cannot answer all three → testing is not ready. Fill the Module Test Strategy Template first.

---

## §1. What To Test (4 Truth Layers)

Every module is tested across 4 layers. Each layer validates a different truth. Layers are NOT optional.

| Layer | Question | Source |
|---|---|---|
| **L1. Truth Conformance** | Does implementation match OS / module design? | Module Design, OS docs |
| **L2. Architecture Compliance** | Is frontend rendering server truth, not inventing logic? | Frontend Performance Rules, Architecture |
| **L3. Integration & Contract** | Do service, gateway, and app agree on payloads, actions, consequences? | API Contract, Build Specs |
| **L4. User Scenario** | Can a real CSP complete the task without confusion or surprise? | Module Design §1 (user need) |

---

### L1. Truth Conformance

**Question:** Does the implemented behavior match the OS and module design?

**These are NOT API tests. They are truth tests.** They verify the system behaves according to locked OS documents.

**Test case format** (from Test Strategy Template §4.2):

| Field | Description |
|---|---|
| Test ID | L1-{module}-{nn} |
| Scenario name | Descriptive |
| Source truth | OS doc + section (e.g., "ACS OS v1.5 §4.2, INV-ACO-02") |
| Input state / fixture | What system state exists |
| Expected rendered truth | What CSP must see |
| Expected allowed action | What CSP can do |
| Expected consequence visibility | What consequence must be visible |
| **Forbidden behavior** | What must NOT happen — write as binary anti-cases |
| Evidence | Screenshot, API response, or observation |

**Forbidden behavior must be binary, not descriptive.**

```
❌ WRONG (descriptive):  "should not show wrong state"
✅ RIGHT (binary):       "must not show action CTA when allowed_actions = []"
                         "must not show ₹0 when carry_fee field is null"
                         "must not render countdown from local timestamp math"
                         "must not show ADMIN withdraw CTA"
```

Each forbidden behavior is a single testable assertion that is either violated or not.

**Required coverage per module:**

| Must cover | Why |
|---|---|
| Every visible state | No state renders incorrectly |
| Every allowed action per state | No invalid action shown |
| Every consequence type | No invisible consequence |
| Every terminal / blocked state | Terminal states show no actions |
| Missing data handling | "—" shown, not ₹0, not blank |
| Role differences (OWNER vs ADMIN) | Correct suppression |
| One "nothing to do" case | No action needed renders correctly |

**Typical count:** 15-30 scenarios per module.

---

### L2. Architecture Compliance

**Question:** Is frontend obeying the architecture?

**This is the anti-drift layer.** Without it, frontend slowly starts computing locally. Nobody catches it.

**Standard checklist (apply to every frontend PR, every module):**

| # | Rule | Pass condition |
|---|---|---|
| 1 | No local business-rule computation | App never computes state, money, eligibility, countdowns, or consequences |
| 2 | No derived actions | App renders only server-sent `allowed_actions` |
| 3 | Gateway-only reads | App does not call multiple backend services directly |
| 4 | Summary vs detail discipline | List uses summary payload, detail uses detail payload |
| 5 | Cached-first read behavior | Screen shows cached state first, then refreshes in background |
| 6 | Command-authoritative writes | App waits for server confirmation on state-changing actions |
| 7 | Missing data handling | App shows "—" or hidden block per spec, never invents defaults |
| 8 | Server order preserved | No local sort/filter/group unless spec explicitly allows |
| 9 | No hidden interaction dependency | No long-press / hidden gestures unless spec says so |
| 10 | Role enforcement from server | Owner/admin surfaces differ per server response, not local role check |
| 11 | No new UI block without server field | Every rendered element maps to a server-sent field |
| 12 | No hardcoded Hindi strings | All from copy keys |
| 13 | Offline: non-queueable actions blocked | Per Frontend Performance Rules §7 matrix |
| 14 | No local countdown/timer computation | Days/deadlines from server only |
| 15 | No cross-item aggregation unless server provides | No "total exposure" computed from individual devices |

**How enforced:** Code review on every PR. Any violation → PR rejected. Rules 1-4, 8, 14, 15 can be partially automated via lint rules.

**Test case format** (from Test Strategy Template §5.3):

| Field | Description |
|---|---|
| Test ID | L2-{module}-{nn} |
| Rule under test | Which of the 15 rules |
| Trigger | What frontend action/render triggers the check |
| Expected architecture behavior | Correct behavior |
| **Forbidden behavior** | What must NOT happen |
| Evidence | Code review finding, runtime inspection |

**Typical count:** 8-12 scenarios per module (beyond the PR checklist).

---

### L3. Integration & Contract

**Question:** Do ACS/PS/CS/Gateway/App all agree on the same truth?

**Must-cover integration paths** (from Test Strategy Template §6.2):

| Path | What must be proven |
|---|---|
| Service → Gateway | All required fields exist and map correctly |
| Gateway → App | App renders payload without reinterpretation |
| Command → Service | Action succeeds/rejects per contract |
| Post-command refresh | Affected surfaces refresh/invalidate correctly |
| Role/permission path | Gateway/service enforce same permission model |
| Cross-module effect | Downstream consequence appears where expected |

**Test case format** (from Test Strategy Template §6.3):

| Field | Description |
|---|---|
| Test ID | L3-{module}-{nn} |
| Integration path | Service → Gateway → App (which chain) |
| Input payload / action | What is sent |
| Expected API behavior | What gateway/service returns |
| Expected app behavior | What app renders |
| **Forbidden mismatch** | What disagreement must not exist |
| Evidence | Request/response fixture, rendered snapshot |

**Typical count:** 15-25 scenarios per module.

---

### L4. User Scenario

**Question:** Can a real CSP complete the intended task quickly and correctly?

**These are NOT open-ended interviews.** Scenario-based, constrained by module objective, with pass/fail.

**Test case format** (from Test Strategy Template §7.2):

| Field | Description |
|---|---|
| Scenario ID | L4-{module}-{nn} |
| User reality | Task in CSP's Hindi |
| Starting condition | What state the system is in |
| Task user tries to complete | What CSP should do |
| Expected time-to-understand | Glance time (2-5 seconds) |
| Expected time-to-complete | Action time (10-30 seconds) |
| Surprise risk to watch | What might confuse CSP |
| Success criteria | What constitutes pass |
| Failure signal | What constitutes fail |

**Required coverage** (from Test Strategy Template §7.3):

| Must include | Why |
|---|---|
| One glance-only scenario | "Is everything okay?" — 2-second test |
| One single-item action scenario | CSP completes one action end-to-end |
| One blocked / no-action-needed scenario | CSP correctly understands nothing to do |
| One error / failed action scenario | CSP sees failure and knows what happened |
| One role-restricted scenario | Admin sees different surface than owner |
| One stale / delayed-data trust scenario | CSP trusts number even with "2 min ago" |

**Typical count:** 5-10 scenarios per module.

---

## §2. Scenario Matrix (9 Dimensions)

Every module's test scenarios must cover these dimensions. Use this matrix to generate exhaustive cases. Agents can expand. Humans define which cells matter.

| Dimension | Cases |
|---|---|
| **Normal** | Happy path — everything works |
| **Edge** | Boundary states, near-threshold, terminal states |
| **Missing data** | Null / absent fields — "—" rendering |
| **Stale data** | Cached-first, refresh-later, stale indicator |
| **Permissions** | OWNER vs ADMIN role differences |
| **Multi-item** | Batch operations (if module supports) |
| **Network** | Slow 3G / offline / reconnect |
| **Partial failure** | Some succeed, some fail (batch return) |
| **Cross-module** | Consequence visible in dependent module (ACS → Wallet) |

---

## §2A. Test Data Strategy

Tests are only reproducible if fixtures are deterministic. No ad-hoc data.

### Per-module fixture requirements

| Requirement | Detail |
|---|---|
| **One canonical fixture per state** | IDLE device fixture, DEPLOYED device fixture, HOLD wallet fixture, etc. |
| **One fixture per edge case** | Zero balance, cap reached, pre-threshold, terminal state |
| **Versioned to API contract** | Fixtures tied to contract version. Contract bumps → fixtures update. |
| **Deterministic CSP IDs** | Fixed test UUIDs reused across all test runs. Not random. |
| **Fixture file per module** | `fixtures/wallet_v1_2.json`, `fixtures/netbox_v1_0.json` |

### Fixture types

| Type | Purpose | Example |
|---|---|---|
| **API response fixture** | What gateway returns for a given state | `wallet_summary_active.json`, `device_list_with_idle.json` |
| **Event fixture** | What event payload looks like | `settlement_locked.json`, `custody_state_changed.json` |
| **Render fixture** | What app should render (golden snapshot) | Screenshot or component snapshot per state |

### Rules

- Agents generate fixtures from contract JSON examples. Humans verify.
- Every integration test references a fixture file, not inline data.
- Fixture changes require PR review (same as code changes).
- Fixtures live in version control alongside test suites.

---

## §2B. Performance Validation

Slow = broken, even if correct. Performance is a truth layer, not a separate concern.

### Per-module performance checks (run during E2 and E3)

| Check | Target | How to verify | Fail = |
|---|---|---|---|
| First paint (cached) | <200ms | Timer from screen open to first render | Block |
| First paint (no cache, 3G) | <3s | Network throttle + cold start | Block |
| Navigation to detail | Instant (no blank screen) | Tap item → observe transition | Block if blank >500ms |
| No duplicate request bursts | 1 in-flight per endpoint | Network inspector | Warn |
| Background refresh completes | <5s on 3G | Timer from fetch start to cache update | Warn |
| List scroll (20+ items) | 60fps, no jank | Android Studio profiler | Warn |
| Offline shows cached + indicator | Immediate | Toggle airplane mode | Block |
| Post-command cache invalidation | Affected screens refresh | Perform write → check dependent screens | Block |

### Integration with test layers

| Where it runs | What it checks |
|---|---|
| **E1 (developer)** | No blocking navigation. Cached-first behavior. |
| **E2 (integration)** | No duplicate requests. Payload size within targets. |
| **E3 (manual QA)** | Real device performance. Scroll jank. Network throttle. |

Performance failures at Block level prevent E3 sign-off, same as truth failures.

---

## §3. How To Run (5 Execution Stages)

Truth layers define WHAT to test. Execution stages define WHO runs WHEN.

```
E1: Developer         → before merge     → L1 (subset) + L2 + L3 (unit)
E2: Integration Agent → after merge      → L3 (full suite)
E3: Manual QA         → after E2 passes  → L1 (on device) + L4 (internal)
E4: Field Test        → after E3 passes  → L4 (real CSPs)
E5: Production        → after each ship  → dashboards + alerts
```

---

### E1. Developer (Before Merge)

**Who:** Engineer who wrote the code
**Runs:** L1 subset + L2 checklist + L3 unit-level

| Backend engineer | Frontend engineer |
|---|---|
| Unit tests: invariant guards, state transitions | Render tests: every screen in every state |
| Contract tests: endpoint shape matches API contract | L2 checklist: all 15 rules pass |
| Event tests: correct event name + payload | State mapping: visual spec table verified |
| | Offline behavior verified |

**Merge blocked until:**

```
✅ All invariant guard tests pass
✅ All endpoint contract tests pass
✅ All event emission tests pass
✅ L2 architecture checklist — all 15 rules pass
✅ All screens render in all states without crash
✅ No [COPY_AGENT:*] placeholder visible
```

---

### E2. Integration Agent (After Merge)

**Who:** Devender runs manually (v1). CI pipeline (v2).
**Runs:** L3 full integration suite

```
Step 1: All services running
Step 2: Test personas created
Step 3: Run integration suite (curl/Postman)
Step 4: Record pass/fail per scenario
Step 5: ALL pass → proceed to E3
```

**Gate:** 100% pass. No partial. All or block.

---

### E3. Manual QA (Real Device, Fresh Eyes)

**Who:** Product person or anyone EXCEPT the builder
**Runs:** L1 on real device + L4 internal pre-field
**Device:** Real budget Android, Hindi locale, 3G/4G SIM

**What automation cannot catch:**

| Check | How |
|---|---|
| Hindi rendering (truncation, overflow) | Visual inspection |
| Touch targets (tappable on 5-inch) | Tap every CTA with thumb |
| 2-second test (visual hierarchy) | Open, look 2 seconds, state understanding |
| Scroll behavior | 20+ items, check for jank |
| Network conditions | Toggle airplane mode, slow 3G |
| State transitions (visual feedback) | Perform action, watch change |
| Cross-module flow | Walk full flow across modules |

**QA sign-off:**

```
Module: ___________     Date: ___________
QA by: ___________      Device: ___________

L1 Truth Conformance (on device):  ___ / ___ pass
L4 User Scenarios (internal):      ___ / ___ pass
Hindi rendering:     ☐ Clean  / ☐ Issues
Offline flows:       ☐ Working / ☐ Issues

Failed:
  [ID]: [description + screenshot]

Sign-off: ☐ PASS → E4  /  ☐ FAIL → fix + re-test
```

---

### E4. Field Test (Real CSPs, No Training)

**Who:** 3-5 real CSPs
**Runs:** L4 full user scenario tests in field conditions
**Duration:** 3-5 days

**CSP selection:**

| # | Profile | Why |
|---|---|---|
| 1 | Active, tech-comfortable, Hindi-primary | Baseline |
| 2 | Active, low-tech, Hindi-only | Worst-case comprehension |
| 3 | New CSP, just onboarded | First-time experience |
| 4 | High-volume CSP (5+ devices) | Volume test |
| 5 | Admin user | Role-specific |

**Protocol:** Give task in Hindi. Watch. Don't help. Record.

**Per CSP output:**

```
CSP: ___________     Device: ___________

Task 1: ☐ Completed / ☐ Struggled / ☐ Failed
  Time: ___s    Notes: ___________

[per task]

Issues: Comprehension / Navigation / Copy / Performance / Trust

Verdict: ☐ Ship  /  ☐ Fix specific items  /  ☐ Major rework
```

**Severity:**

| Level | Criteria | Action |
|---|---|---|
| Blocker | Can't complete core task | Fix + full re-test |
| Major | Struggles but completes | Fix before rollout, re-test task |
| Minor | Cosmetic, slow but works | Fix next iteration |
| Enhancement | CSP suggests improvement | Log. Don't fix now. |

---

### E5. Production Monitor (After Ship)

**Who:** Engineering + you
**Runs:** Continuous after each rollout stage

**Rollout stages:**

```
Stage 1: Internal (5-10 staff) → 3-5 days → clean → Stage 2
Stage 2: Cohort (20-50 CSPs) → 1-2 weeks → clean → Stage 3
Stage 3: Broader → gradual
```

**Key metrics:**

| Metric | Healthy | Alert | Block |
|---|---|---|---|
| Core endpoint success rate | >99% | <99% | <95% |
| Core action completion rate | >90% | <90% | <80% |
| Balance/data mismatch | 0 | >0 | Any |
| App crash rate | <1% | >1% | >3% |
| API latency p95 | <3s | >3s | >10s |

**Alert protocol:**

| P0 | Balance mismatch, data loss | Immediate — pause writes |
| P1 | Success <95%, crash >3% | 1 hour — fix or rollback |
| P2 | Latency >3s, minor UI | 24 hours — fix next deploy |

**Rollback triggers:**

- Any balance mismatch → pause all writes
- Crash >3% → rollback app
- 3+ CSPs report same issue → block + investigate

---

## §3A. Regression Protection

**Problem:** Module 3 ships. Module 4 build accidentally breaks Module 3. Nobody notices until production.

**Rule:** Every module must maintain a regression pack. Every build must re-run it.

### What each module maintains

| Artifact | Purpose | Updated when |
|---|---|---|
| **Fixed fixture set** | Canonical API responses per state | API contract changes |
| **Golden snapshots** | Expected rendered output per fixture | Visual spec changes |
| **Core L1 scenarios** (5-10 most critical) | Truth conformance regression | Never removed, only added |
| **L2 checklist** | Architecture compliance | Standard — doesn't change per module |
| **Key L3 flows** (3-5 critical paths) | Integration chain regression | API contract changes |

### When regression runs

| Trigger | What runs | Blocks |
|---|---|---|
| Any PR to main | Regression pack for ALL shipped modules | Merge |
| New module ships | Full regression for all prior modules | Next module build |
| API contract change | Regression for affected module + dependents | Deploy |

### What regression catches

| Risk | How regression prevents it |
|---|---|
| New gateway route breaks existing route | Prior module's L3 flows re-run |
| Frontend refactor changes shared component | Prior module's golden snapshots compared |
| Event schema change breaks downstream | Prior module's event fixtures re-verified |
| Performance degrades for earlier module | Prior module's performance checks re-run |

### Regression is NOT full re-test

Full test suite: 40-55 scenarios per module. Too heavy for every PR.
Regression pack: 10-15 critical scenarios per module. Fast enough for every PR.

```
Wallet regression:     ~12 scenarios (summary, withdraw, role, idempotency, cross-ledger)
NetBox regression:     ~10 scenarios (device list, return, carry fee, batch, deep-link)
Strip regression:      ~6 scenarios (4 chips render, degraded, stale)
```

---

## §4. Test Readiness Gate

Before any rollout, module must pass all 4 gates (from Test Strategy Template §10):

### G1. Truth Gate

- [ ] All key states represented correctly
- [ ] All allowed actions correct per state
- [ ] All consequences visible where required
- [ ] Non-scope violations absent (no advisory, no derived logic)
- [ ] Forbidden behaviors confirmed absent

### G2. Architecture Gate

- [ ] No local derived logic found
- [ ] No invalid client orchestration
- [ ] Correct cache/refresh behavior
- [ ] Correct role handling from server
- [ ] L2 checklist passes on all 15 rules

### G3. Integration Gate

- [ ] Contract fields complete (no missing, no extra)
- [ ] Commands and reads agree on truth
- [ ] Cross-module effects visible where expected
- [ ] Post-command invalidation works
- [ ] Idempotency verified

### G4. User Gate

- [ ] 2-second question answered correctly by CSP
- [ ] Core task completed without confusion
- [ ] No hidden surprise consequence
- [ ] CSP knows next step (or that no action needed)
- [ ] No trust issue ("I don't believe this number")

**Plus production readiness:**

- [ ] Dashboards configured
- [ ] Rollback procedure documented
- [ ] Staging personas created
- [ ] War game completed

**All gates pass → ship. Any gate fails → fix and re-test that gate.**

---

## §5. Ownership (No QA Team)

| Role | Owns | Layers |
|---|---|---|
| **Backend engineer** | Service tests, contract fixtures, integration runner | L1 (service), L3 |
| **Frontend engineer** | Render tests, L2 checklist on every PR | L1 (render), L2 |
| **Product / you** | Truth cases, user scenarios, manual QA, field test | L1 (device), L4 |
| **Ops / support** | Field test logistics (find CSPs, schedule) | L4 |
| **PGS owner** | Payment-specific integration tests | L3 (payment) |
| **Agents** | Scenario matrix expansion, fixture generation, edge cases | Expand L1, L3 |
| **Everyone** | Watch dashboards | E5 |

**Rules:**
- Builder never QAs their own work (E3)
- Agents expand truth, they don't define it
- Product owns L4 (user scenarios), not engineering
- L2 checklist is a hard gate on every frontend PR

---

## §6. Per-Module Process

For every module, the sequence is:

```
1.  Fill Module Design Template v1.2           → what the module IS
2.  Fill Module Test Strategy Template v1.0     → what TRUTH to test
3.  Create canonical fixtures (§2A)             → deterministic test data
4.  Build the module                            → code
5.  E1: Developer tests (L1+L2+L3 unit)        → before merge
6.  E2: Integration tests (L3 full + perf §2B) → after merge
7.  E3: Manual QA (L1 device + L4 internal)     → real phone
8.  E4: Field test (L4 real CSPs)               → no training
9.  G1-G4: All gates pass                       → readiness
10. Create regression pack (§3A)                → protect this module going forward
11. E5: Staged rollout + monitor                → ship
```

**Fixtures created BEFORE build (step 3).** Engineers build against fixtures, not invented data.
**Regression pack created AFTER gates pass (step 10).** Protects this module from future breakage.

---

## §7. Test Suites Registry

| # | Suite | Module | Layer | Scenarios | Status |
|---|---|---|---|---|---|
| 1 | Wallet Integration Tests | Wallet | L3 | 55 | ✅ Written |
| 2 | Wallet QA Pack | Wallet | L1+L4 | 38 | ✅ Written |
| 3 | Payment Integration Tests | Wallet | L3 | 18 | ✅ Written |
| 4 | Frontend Architecture Checklist | All | L2 | 15 rules | ✅ In this doc |
| 5 | NetBox Truth Conformance | NetBox | L1 | ~25 | ❌ To write |
| 6 | NetBox Integration Tests | NetBox | L3 | ~40 | ❌ To write |
| 7 | NetBox User Scenarios | NetBox | L4 | ~8 | ❌ To write |
| 8 | Strip Truth Conformance | Strip | L1 | ~15 | ❌ To write |
| 9 | Strip Integration Tests | Strip | L3 | ~20 | ❌ To write |
| 10 | Task Feed Tests | Task Feed | L1+L3 | ~40 | ❌ After TAS |
| 11 | End-to-End Smoke | All | L3+L4 | ~15 | ❌ To write |
| 12 | Field Test Protocol | All | L4 | Per module | ✅ In this doc |

---

## §8. Important Distinction

Do not collapse these. They are different validations.

| Type | Purpose | Run by |
|---|---|---|
| **Test cases** (L1, L2, L3) | Verify truth and behavior against OS/contract | Engineer + agent |
| **QA checklist** (E3) | Verify completeness, polish, render quality on real device | Product person |
| **User research** (L4, E4) | Verify CSP understands and trusts the surface | Real CSPs in field |

Collapsing them produces vague testing.

---

## One-Line Summary

```
L1: Does it obey the OS?
L2: Does frontend obey the architecture?
L3: Do all services agree?
L4: Can the CSP actually use it?

E1→E5: Who runs, when, what blocks.
G1→G4: All pass or don't ship.
```

> **Truth first. Architecture second. Integration third. User trust last — but mandatory.**

---

*CSP App Testing Operating Model v1.3 | March 25, 2026 | Consultant framework + regression + fixtures + performance integrated*
