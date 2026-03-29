# SD-Led Build Execution Model

**Date:** March 20, 2026
**From:** Satyam (Founder)
**Audience:** SD Team, Engineering, Embedded Engineers
**Purpose:** How we build 14 services from locked architecture to PR-ready code, and how engineering takes ownership.

---

## The Problem We're Solving

We have 13 locked OSes, 12 amendments, 122 events, 203 parameters, 6 locked reference documents, and a complete chain integration test spec. This is the most specified system Wiom has ever produced.

The question is: who converts this into running code?

**Option A (traditional):** Hand build specs to engineering. They spend 2-3 months understanding the system, writing code, discovering edge cases we already resolved, and asking questions we already answered.

**Option B (what we're doing):** SD team — which has the deepest system context — produces build specs AND generated code, using Claude Code as an agent and 2-3 embedded engineers as the human bridge. Engineering receives PR-ready code with full test results and a human who can explain it.

We're doing Option B. This document defines how.

---

## The Model

```
┌─────────────────────────────────────────────┐
│  SD BUILD CELL                               │
│                                              │
│  Satyam          — architecture authority     │
│  Mukul           — registry + scaffold owner  │
│  Claude Code     — agent (spec → code)        │
│  Engineer A      — infra + CI                 │
│  Engineer B      — domain + review            │
│  Engineer C      — QA + integration tests     │
│                                              │
│  OUTPUT: PRs with conformance + test results  │
└─────────────────────────┬───────────────────┘
                          │
                    PR HANDOFF
                          │
┌─────────────────────────▼───────────────────┐
│  ENGINEERING TEAM                             │
│                                              │
│  Reviews PRs (against build spec contract)    │
│  Merges → owns                               │
│  Staging deploy + integration tests           │
│  Production rollout                           │
│                                              │
│  Engineer B stays as domain lead              │
│  Engineer A stays as platform engineer        │
│  Engineer C stays as quality gate owner       │
└─────────────────────────────────────────────┘
```

---

## Roles During SD Build Phase

### Satyam (Founder)

| Responsibility | Detail |
|---|---|
| Architecture authority | Final call on any ambiguity in OS, BDN, or build spec |
| Calibration values | Sets actual parameter values in SPR before staging |
| Build spec review | Reviews every build spec before code generation |
| Does NOT write code | Context stays at system level, not implementation level |

### Mukul (SD Lead)

| Responsibility | Detail |
|---|---|
| Registry owner | SPR v1.17, ESR v2.19, RA v2.13, Routing Registry v1.3 — all authoritative |
| Scaffold owner | Scaffold v2.16 — structural truth for all services |
| Build spec co-author | Produces build specs alongside Claude, using template + input checklists |
| Coordination | Manages sequence: which service gets built when, dependency order |

### Claude Code (Agent)

| Responsibility | Detail |
|---|---|
| Build spec drafting | Drafts build specs from OS + amendments + registries + handoff register |
| Code generation | Generates service code from locked build spec + scaffold + ESR + SPR |
| Test generation | Writes conformance tests (CR-00 to CR-08) + domain tests (§11) + chain integration tests |
| PR creation | Creates feature branch per service, runs tests, creates PR with results |
| Does NOT decide | Agent follows specs. Any ambiguity → flags and asks. Never guesses. |

### Engineer A (Embedded — Infrastructure)

| Responsibility | Detail |
|---|---|
| CI pipeline | Sets up GitHub Actions / CI for conformance + domain + integration tests |
| Docker-compose | Multi-service test environment for chain integration tests |
| Testcontainers | Per-service database setup for integration tests |
| Staging environment | Kubernetes staging namespace, deployment configs, health checks |
| Scaffold conformance | Runs CR-00 to CR-08. Debugs structural failures. |

**After handoff:** Becomes **platform engineer**. Owns deployment, monitoring, infrastructure. Knows exactly how services are wired because they built the test infra.

### Engineer B (Embedded — Domain)

| Responsibility | Detail |
|---|---|
| Build spec review | Sits in every build spec review. Understands state machines, event flows, invariants. |
| Code review | Reviews agent-generated code against build spec — not "does this look right" but "does this match §2-§8." |
| Edge case tests | Identifies scenarios the spec doesn't cover. Adds test cases. |
| Knowledge bridge | The person who can explain to engineering: "this is why the state machine works this way." |

**After handoff:** Becomes **domain lead**. First reviewer on all service PRs. The human institutional memory of the architecture.

### Engineer C (Embedded — QA / Optional)

| Responsibility | Detail |
|---|---|
| Chain integration tests | Runs the 6-chain, 35-case test suite. Debugs cross-service failures. |
| Test coverage analysis | Verifies every state × event cell is tested. Identifies gaps. |
| Regression suite | Builds the regression test suite that runs on every future PR. |

**After handoff:** Becomes **quality gate owner**. Owns CI test pipeline. Decides if a PR passes. Maintains the test suite going forward.

---

## What Embedded Engineers Are NOT

- They are NOT extra hands to speed up coding.
- They are NOT observers watching an agent work.
- They are NOT temporary contractors who leave after build.

They are **future owners learning the system by building it.** The build phase is their training. The handoff is their graduation. After that, they're the most knowledgeable engineers on the team.

---

## Execution Sequence

### Week 1: Build Spec Production (14 services)

```
Day 1-2: Per-service input checklists produced (Claude)
Day 2-5: Build specs written (Claude drafts, Mukul + Satyam review)
         Engineer B sits in all reviews — learning the system
Day 5:   All 14 build specs reviewed and locked
         Engineer A sets up CI pipeline + docker-compose
```

**Dependency order for build spec production:**

```
Tier 1: CLS, RV (foundation — no upstream dependencies)
Tier 2: DAS, CCS (allocation + capacity — depend on CLS)
Tier 3: QS, ES, CIS (quality + enforcement + intervention — depend on DAS)
Tier 4: CS, PS (economics — depend on QS + ES)
Tier 5: SRS (support — depends on QS, consumes CAEO)
Tier 6: XS, ACS (exit + custody — depend on ES, CIS)
Tier 7: CAES, CRV (customer access — depend on CLS)
Tier 8: ONB (onboarding — depends on XS)
```

### Week 2: Code Generation (service by service)

```
Per service (agent executes, engineers verify):

1. Claude Code receives: build spec + scaffold + ESR + SPR + routing registry
2. Agent generates code on feature branch
3. Agent runs conformance suite (CR-00 to CR-08)
4. Agent runs domain tests (§11)
5. Engineer A verifies CI pipeline catches failures
6. Engineer B reviews generated code against build spec
7. PR created with: conformance report + test results + build spec reference

Target: 2-3 services per day (simple ones faster, complex ones slower)
```

### Week 3: Integration + PR Finalization

```
Day 1-2: All 14 service PRs exist with green conformance + domain tests
Day 2-3: Engineer C runs chain integration tests (6 chains, 35 cases)
         Debug cross-service failures (most likely: routing misconfig, 
         event payload mismatches, timing issues)
Day 3-5: Fix integration failures. Re-run. All green.
         Engineer B adds edge-case tests discovered during integration.
         Final PR updates.
```

### Week 4: Handoff + Staging

```
Day 1-2: Engineering team reviews PRs
         Engineer B guides each review: "here's what this service does and why"
         Engineering merges into main
Day 3-4: Staging deploy (Engineer A leads)
         Satyam sets calibration values
         Smoke tests on staging
Day 5:   Staging green. Release candidate tagged.
```

### Week 5+: Production Rollout

```
Wave-by-wave deployment (see Build-to-Production Pipeline)
Engineer A owns deployment
Engineer B is first responder for domain issues
Engineer C monitors test suite in CI
Engineering team owns everything
SD team steps back to architecture governance
```

---

## The Handoff Moment

The handoff is NOT a meeting. It is a PR review.

| What engineering receives per service | Detail |
|---|---|
| PR with generated code | Complete Spring Modulith module |
| Conformance report | CR-00 to CR-08 all green |
| Domain test results | §11.1 to §11.6 all green |
| Chain integration test results | Relevant chain tests green |
| Build spec reference | Exact spec version the code was generated from |
| Engineer B | A human who was in every review and can answer "why" |

**What engineering does NOT receive:**
- A black box from an AI
- Code without tests
- Code without a spec to review against
- Code without a human who understands it

**Ownership transfer rule:** Once an engineer merges a PR, they own that service. Their name is on the merge commit. They are responsible for production behavior. The agent does not touch merged code unless explicitly asked via a new PR.

---

## What SD Team Does After Handoff

| Activity | Frequency |
|---|---|
| OS amendments (if needed) | As triggered by production data |
| Parameter calibration tuning | Monthly for first 3 months |
| Architecture governance | Ongoing — any structural change goes through BDN process |
| V2 feature design | Per V2 deferred item triggers |
| Build spec updates (for new features) | As needed |

SD does NOT:
- Debug production code (engineering owns)
- Manage deployment (DevOps/platform engineer owns)
- Approve PRs (engineering owns merge authority)

---

## Selecting Embedded Engineers

### Must-have criteria:

| Criteria | Why |
|---|---|
| Can read Java/Spring | They need to understand generated code. Don't need to be experts. |
| Curious about architecture | They'll sit in build spec reviews for 2 weeks. If they're bored by systems, they'll check out. |
| Will stay through production | They become institutional knowledge. Losing them = losing the bridge. |
| Comfortable with agent-generated code | They need to review code they didn't write. Some engineers resist this. Select for pragmatism. |

### Nice-to-have:

| Criteria | Helps with |
|---|---|
| Spring Modulith experience | Faster ramp on event publication, module boundaries |
| PostgreSQL proficiency | Faster on Flyway migrations, audit triggers |
| Prior Wiom codebase exposure | Knows existing app services, can spot conflicts |

### Anti-patterns (do NOT select):

| Pattern | Why |
|---|---|
| "I need to understand everything before I start" | Build phase is learning-by-doing. Analysis paralysis kills velocity. |
| "I don't trust AI code" | They'll block every PR. Select for "I'll verify against spec" not "I'll rewrite from scratch." |
| "I work alone" | This is a cell model. Communication is constant. Lone wolves slow the cell. |

---

## Metrics

| Metric | Target | Measured when |
|---|---|---|
| Build specs produced per week | 14 in week 1 | End of week 1 |
| Services with green conformance | 14 by end of week 2 | Daily |
| Chain integration tests green | 35/35 by end of week 3 | Daily |
| PRs merged by engineering | 14 by end of week 4 | End of week 4 |
| Staging green | All services by day 4 of week 4 | End of week 4 |
| Production rollout complete | All waves by end of week 6 | Weekly |

---

## Risks and Mitigations

| Risk | Likelihood | Mitigation |
|---|---|---|
| Agent generates incorrect code for edge cases | Medium | Engineer B reviews every PR against build spec. Chain tests catch cross-service issues. |
| Embedded engineers slow down because they're learning | Medium | Expected and acceptable. Week 1 is slow. Week 2 accelerates. By week 3 they're productive. |
| Engineering team resists agent-generated PRs | Low-Medium | Engineer B is the bridge. They were in the room. They can explain. Also: conformance + tests provide objective evidence. |
| Integration tests reveal architectural gaps | Low | 6 months of OS design + consultant review + 43 BDNs. Gaps are unlikely but possible. If found → fix architecture first, regenerate code. |
| Calibration values wrong | Medium | Calibration is iterative. Start conservative. Tune from production data. Parameters are hot-reloadable. |

---

*SD-Led Build Execution Model | March 20, 2026 | Wiom Internal*
