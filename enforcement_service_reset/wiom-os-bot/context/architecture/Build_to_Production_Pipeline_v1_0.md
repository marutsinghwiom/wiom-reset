# Build-to-Production Pipeline

**Date:** March 20, 2026
**Audience:** Engineering, Product, Ops
**Purpose:** End-to-end sequence from locked architecture to production services. Every step, every gate, every owner.

---

## Pipeline Overview

```
ARCHITECTURE (locked)
  → Build Spec Input Checklist (per service)
    → Build Spec Writing (per service, from template)
      → Agent Code Generation (per service)
        → Automated Verification (3 layers)
          → Engineer PR Review + Merge
            → Cross-Service Integration Tests
              → Calibration
                → Staging
                  → Production
```

---

## Phase A: Build Spec Production

### A1. Build Spec Input Checklist (Phase 7 output)

**What:** Per-service sheet listing everything the spec writer needs.
**Owner:** SD (Claude produces from OS amendments + registries)
**Gate:** Every service has a complete input sheet before spec writing starts.

Per service, the checklist contains:
- Governing OS (merged final version)
- Events emitted (from ESR v2.19 — names, payloads, routing targets)
- Events consumed (from ESR v2.19 — names, source services, endpoint paths)
- Parameters owned (from SPR v1.17 — P-numbers, defaults, tiers)
- State stores (entities, primary keys, audit requirements)
- BDNs that constrain this service
- BSN items from Handoff Register (engineering notes)
- EX items from Handoff Register (UX/product dependencies)
- Cross-service invariants (bilateral contracts)

### A2. Build Spec Writing

**What:** One build spec per service, following Build Spec Template v2.3.
**Owner:** Agent (Claude) drafts. SD reviews. Consultant reviews.
**Template sections:**

| Section | Content |
|---|---|
| §1 Objective | What this service does (from OS §1) |
| §2 State Machine | States, transitions, triggers, guards (from OS §4 + amendments) |
| §3 Events | Consumed + emitted, full payload schemas (from ESR v2.19) |
| §4 Parameters | All P-numbers, defaults, tiers (from SPR v1.17) |
| §5 API Contracts | HTTP endpoints — inbound events + API Gateway routes |
| §6 Storage | Database schema, Flyway migrations, audit tables |
| §7 Error Handling | Failure modes, retry logic, dead letter handling |
| §8 Authorization | Permit.io guards per endpoint |
| §9 Deployment | Kubernetes config, resource limits, health checks |
| §10 Monitoring | Key metrics, alerts, SLOs |
| §11 Conformance Tests | Test specifications for CR + domain + integration |

**Gate:** Build spec passes consultant review before code generation starts.

---

## Phase B: Agent Code Generation

### B1. Agent Input Package (per service)

Agent receives:
- Build spec (from Phase A)
- Scaffold v2.16 (package structure, shared libs, common patterns)
- ESR v2.19 (event payload schemas)
- SPR v1.17 (parameter definitions)
- Routing Registry v1.3 (event → consumer endpoint mapping)
- Chain Integration Test Spec (cross-service expectations)

### B2. Agent Produces

| Output | Description |
|---|---|
| Domain entities | JPA entities with state machine fields (from §2) |
| State machine | Transition logic with guards (from §2) |
| Event consumers | EventController with inbound HTTP endpoints (from §3 + §5) |
| Event emitters | HttpRoutingPublisher dispatch (from §3 + Routing Registry) |
| Flyway migrations | V1-V6+ SQL scripts (from §6) |
| Auth guards | Permit.io checks per endpoint (from §8) |
| Config | application.yml with parameter references (from §4) |
| Unit tests | State machine transitions, domain logic (from §11) |
| Integration tests | @SpringBootTest with Testcontainers (from §11) |
| Contract tests | Event schema validation (from §11) |

### B3. Agent Output Location

Agent generates on a **feature branch per service**:
```
feature/{service-name}-build-spec-v1
```

PR is auto-created with:
- Conformance report (CR-00 through CR-08 results)
- Test results (unit + integration + contract)
- Build spec reference (which version was used)
- Diff summary (what was generated)

---

## Phase C: Automated Verification (3 Layers)

### C1. Structural Verification (Conformance Review)

**What:** CR-00 through CR-08 automated checks.
**Runner:** CI pipeline (triggered on PR creation).
**Checks:**

| CR | What |
|---|---|
| CR-00 | Meta — all files present, naming correct |
| CR-01 | Package structure matches §1.1 canonical |
| CR-02 | Modulith boundaries correct |
| CR-03 | Event count matches ESR v2.19 (122 events) |
| CR-04 | Routing entries exist for all emitted events |
| CR-05 | Idempotency table + processed events present |
| CR-06 | Service count matches RA v2.13 (14 services) |
| CR-07 | Auth guards on every endpoint |
| CR-08 | Compiles + Spring context loads + Modulith structure valid |

**Gate:** All CR checks green. Any red = PR blocked.

### C2. Behavioral Verification (Domain Tests)

**What:** Build spec §11 tests — state machine, event handling, idempotency, auth.
**Runner:** CI pipeline.
**Categories:**

| Category | What it tests |
|---|---|
| §11.1 State machine | Every transition, every guard, every reject. State × event matrix — no empty cells. |
| §11.2 Event handling | Inbound events processed correctly. Outbound events emitted with correct payload. Atomicity: state write + event_publication in same transaction. |
| §11.3 Idempotency | Every inbound event delivered twice → no state change on second delivery. |
| §11.4 Routing | Emitted events reach correct endpoints per Routing Registry. |
| §11.5 Boundary conditions | Every parameter tested at: value = threshold, threshold-1, threshold+1. |
| §11.6 Authorization | Every endpoint: no auth → 403, wrong service → 403, correct service → 200. |

**Gate:** All §11 tests green. Any red = PR blocked.

### C3. Cross-Service Integration Verification

**What:** Chain Integration Test Spec — 6 chains, ~30 test cases.
**Runner:** CI pipeline with docker-compose (all services up).
**Detail:** See Chain Integration Test Spec (separate document).

**Gate:** All chain tests green. Any red = release blocked.

---

## Phase D: Engineer PR Review + Merge

### D1. What the Engineer Reviews

The engineer is NOT reviewing "does this code look right." They are reviewing against a contract:

| Check | Question | Source of truth |
|---|---|---|
| Build spec compliance | Does the code do what §2-§8 say? | Build spec |
| Test coverage | Are all §11 categories covered? | Build spec §11 |
| Concurrency safety | Can two events hit the same entity simultaneously? Is it handled? | State × event matrix |
| Edge cases | Are boundary conditions tested? | Parameter list × threshold tests |
| Recovery | Does the service recover correctly after crash? | Spring Modulith republish behavior |

### D2. Engineer Actions

| Action | When |
|---|---|
| **Approve and merge** | All automated gates green + review checklist passes |
| **Request changes** | Specific issue found — agent fixes and resubmits PR |
| **Add manual test cases** | Engineer spots a scenario not in the spec — adds test, agent (or engineer) implements |
| **Refactor** | Engineer improves code quality without changing behavior — allowed post-merge |

### D3. Ownership Transfer

Once merged → engineer owns the code. Specifically:
- Engineer's name on the merge commit
- Engineer responsible for production behavior
- Agent does not modify merged code unless explicitly asked
- Future changes follow normal PR process (engineer or agent can propose)

The agent is the writer. The engineer is the owner. PR review is the handoff.

---

## Phase E: Calibration

**What:** Set actual parameter values in SPR.
**Owner:** Satyam.
**When:** After code is merged, before staging deploy.

| Type | Examples | Decision basis |
|---|---|---|
| Business values | P_ACO_WRITE_OFF_WINDOW (30 or 60 days), P_EO_MAX_DURATION (6 or 24 hrs) | Founder judgment |
| Threshold values | P_QU_TELEMETRY_MIN_COVERAGE (80%), P_DA_MIN_CONVERSION | Data from early operations |
| Timer values | P_SR_RESPONSE_WINDOW (20 or 30 min), T_COOLOFF_ABORT | Ops experience |

Parameters are loaded from SPR via config service. No hardcoding. Change a value → restart picks it up (or hot-reload if implemented).

---

## Phase F: Staging

**What:** Deploy all services to staging environment. Run full test suite.
**Owner:** DevOps + Engineering.

| Step | What |
|---|---|
| Deploy all 14 services + 2 surfaces | docker-compose or k8s staging namespace |
| Run chain integration tests against staging | Same specs as Phase C3 but on real infra |
| Smoke tests | Happy path for each chain end-to-end |
| Load test (optional v1) | Simulate 100 CSPs, 1.5L connections at target throughput |
| Monitoring verification | Alerts fire correctly on injected failures |

**Gate:** All staging tests green. Monitoring confirmed. Release candidate tagged.

---

## Phase G: Production

**What:** Gradual rollout.
**Owner:** Engineering + Ops.

| Step | What |
|---|---|
| Canary deploy | 1-2 services, subset of traffic |
| Monitor | Event delivery latency, error rates, state machine violations |
| Expand | Service by service, following dependency order (CLS first, then DAS, then QS...) |
| Full rollout | All services live |
| Calibration tuning | Adjust parameters based on real production data |

**Dependency order for rollout:**

```
Wave 1: CLS, RV (connection + recharge foundation)
Wave 2: DAS, CCS (allocation + capacity)
Wave 3: QS, ES, CIS (quality + enforcement + intervention)
Wave 4: CS, PS (economics)
Wave 5: SRS (support resolution)
Wave 6: XS, ACS (exit + custody)
Wave 7: CAES, CRV (customer access)
Wave 8: ONB (onboarding — last, needs all others)
```

---

## Summary: Who Does What

| Phase | Owner | Agent? | Gate |
|---|---|---|---|
| A1: Input checklist | SD (Claude) | Yes | Complete inputs per service |
| A2: Build spec | Agent drafts, SD + consultant review | Yes | Consultant approval |
| B: Code generation | Agent | Yes | PR created with reports |
| C1: Structural verification | CI (automated) | Yes | All CR green |
| C2: Domain tests | CI (automated) | Yes | All §11 green |
| C3: Integration tests | CI (automated) | Yes | All chain tests green |
| D: PR review + merge | Engineer | No — human gate | Engineer approves |
| E: Calibration | Satyam | No | Values set in SPR |
| F: Staging | DevOps + Engineering | Partially (deploy automated, review manual) | Staging green |
| G: Production | Engineering + Ops | Partially | Monitored rollout |

---

*Build-to-Production Pipeline | March 20, 2026 | Wiom Internal*
