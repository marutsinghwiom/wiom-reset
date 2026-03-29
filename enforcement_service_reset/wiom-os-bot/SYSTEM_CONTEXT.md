# Wiom CSP System — Complete Agent Context

> **Purpose:** This file gives a Claude agent everything needed to understand the Wiom CSP system architecture, governance, and current state. Read this BEFORE exploring the repo.

---

## What This Repo Is

This repo (`wiom-os-bot`) serves dual purpose but **only one matters for system work**:

- `context/` — **THE SYSTEM ARCHITECTURE.** This is the complete governance + architecture document set that defines every service in the CSP platform. This is what you care about.
- `bot.js`, `handlers/`, etc. — A Slack bot. **Ignore this entirely** for any architecture, spec, or governance work.

```
wiom-os-bot/
├── context/                          ← THE SYSTEM (read this)
│   ├── os/                           ← 13 OS docs + 13 build specs
│   │   ├── connection-lifecycle/     ← CL OS + CLS/RV build specs
│   │   ├── payments/                 ← Payment OS + PS build spec
│   │   ├── compensation/             ← Compensation OS + CS build spec
│   │   ├── quality/                  ← Quality OS + QS build spec
│   │   ├── enforcement/              ← Enforcement OS + ES build spec
│   │   ├── exit/                     ← Exit OS + XS build spec
│   │   ├── asset-custody/            ← Asset Custody OS + ACS build spec
│   │   ├── capability-intervention/  ← CI OS + CIS build spec
│   │   ├── support-resolution/       ← SR OS + SRS build spec
│   │   ├── capacity-coverage/        ← CC OS + CCS build spec
│   │   ├── customer-access/          ← CAE OS + CAES build spec
│   │   ├── demand-allocation/        ← D&A OS + DAS build spec
│   │   └── visibility/               ← Visibility OS
│   ├── architecture/                 ← RA, ESR, RR, SPR, Scaffold, CEF
│   │   ├── cef/                     ← CEF v2.0 + CLAUDE.md v2.0 (codegen rules)
│   │   ├── flow-specs/build-specs/  ← ONB build spec
│   │   └── surface-specs/build-specs/ ← CRV build spec
│   ├── audit/                        ← 5-stage audit framework
│   └── learnings/                    ← Governance bible, status notes
├── .claude/commands/                 ← /amendmenttocode governance skill
├── CLAUDE.md                         ← Architecture rules + commit gates
└── [bot files]                       ← IGNORE for system work
```

---

## What Wiom Is

Wiom is a **marketplace platform** (Uber/Airbnb model) that democratises internet access for middle India at Rs.10 at a time.

- **Wiom owns:** Customer relationship, pricing, plans, payments, demand generation
- **CSP (Connection Service Provider):** Local partner who installs and services internet connections. Owns infrastructure and manpower. Does NOT sell, collect money, set pricing, or own customers.
- **Vision:** 50 crore Indians by 2030, Rs.10 at a time.

**Key terminology (strictly enforced):**
| Use this | NOT this |
|---|---|
| Connection | Lead, customer, account |
| CSP / Connection Service Provider | Agent, vendor, freelancer, cable service provider, community service partner |
| Stock (active connections) | Customer base |
| Routing | Distribution, allocation targets |
| Exposure | Guaranteed installs |
| System consequence | Penalty, punishment, fine |
| Income (Stock × Rate + bonus) | Commission |

---

## The Building Methodology (5 Layers)

### Layer 1: Operating Systems (Governance Truth)

**Location:** `context/os/*/base/*_LOCKED.md`

13 locked OS documents define **what the system must do** — business rules, states, transitions, invariants. These are the source of truth. No code exists at this layer.

| OS | Version | What it governs |
|---|---|---|
| Connection Lifecycle | v1.3 | REQUESTED → ACTIVE → DEACTIVATED |
| Demand & Allocation | v1.4 | Routes connections to CSPs |
| Quality | v1.10 | SLA evaluation, quality scoring |
| Enforcement & FPV | v1.6 | Enforcement posture, integrity violations |
| Compensation | v1.9 | Earnings, bonuses, settlement |
| Payment & Settlement | v1.8 | Wallet states, deposits, withdrawals |
| Exit | v1.7 | CSP exit lifecycle (S0→S6) |
| Asset Custody | v1.5 | Device tracking, carry fees, write-offs |
| Capability Intervention | v1.3 | Support for struggling CSPs |
| Support & Resolution | v1.2 | Customer complaints |
| Capacity & Coverage | v1.4 | Zone capacity, CSP eligibility |
| Customer Access Entitlement | v1.0 | Customer internet access state |
| Visibility | v1.3 | Role-scoped read models |

### Layer 2: Architecture Registry (5 Authority Documents)

**Location:** `context/architecture/`

These translate OS intent into engineering contracts:

| Document | Version | What it defines |
|---|---|---|
| **Runtime Architecture (RA)** | v2.13 | Master registry. 13 services + 5 named surfaces. Event authority, state ownership. The gateway — nothing downstream is valid unless RA reflects it. |
| **Event Schema Registry (ESR)** | v2.19 | 122 events (119 canonical + 3 internal). Full payload schemas with field-level traceability to OS clauses. |
| **Routing Registry (RR)** | v1.10 | Every event → consumer endpoint mapping. The routing truth. |
| **System Parameter Registry (SPR)** | v1.17 | 203 parameters. Tier 1 (constitutional) through Tier 3 (operational). |
| **Engineering Scaffold** | v2.16 | Per-service technical blueprint. Package structure, events, DB schemas. |

**Authority chain (strict, never violated):**
```
OS → RA → ESR / RR / SPR → Scaffold → Build Specs
```

**Amendment sequence (ALWAYS this order):**
1. Amend OS
2. Amend RA (§1.1 version, §3 consumers, §5 EA-01)
3. Amend ESR
4. Amend RR
5. Amend SPR (if parameters changed)
6. Amend Scaffold
7. Update build specs

**Never jump to step 3+ without completing step 2.** This was violated during March 22-24 and caused a full governance reset.

### Layer 3: Build Specifications (Per-Service Codegen Contracts)

**Location:** `context/os/*/build-specs/*_APPROVED.md`

13 build specs currently in repo — one per service. Each has 12 sections:

| § | Section | What it defines |
|---|---|---|
| §0 | Single Responsibility | Service scope bounding box |
| §1 | Invariant Checklist | Runtime guard functions |
| §2 | Boundary Prohibitions + Approved Inputs | Hard constraints + triggers |
| §3 | State Model + Schema | States, transitions, entity table |
| §4 | Event Emission | Canonical events produced (full payloads) |
| §5 | Event Consumption | 10-field handler contracts for consumed events |
| §6 | Commands + §6B Read Endpoints | Write commands + read API |
| §7-§11 | Implementation detail | Idempotency, failure, persistence, recovery, tests |
| §12 | Open Issues | Unresolved gaps with fallbacks |

**Current build specs (13):**

| Service | Code | Spec Version |
|---|---|---|
| Connection Lifecycle | CLS | v1.5 |
| Demand & Allocation | DAS | v1.4 |
| Payment | PS | v1.4 |
| Compensation | CS | v1.3 |
| Quality | QS | v1.3 |
| Enforcement | ES | v1.1 |
| Exit | XS | v1.2 |
| Asset Custody | ACS | v1.1 |
| Capability Intervention | CIS | v1.2 |
| Support & Resolution | SRS | v1.6 |
| Capacity & Coverage | CCS | v1.4 |
| Customer Access Entitlement | CAES | v1.3 |
| Recharge Validator | RV | v1.0 |

**Rule:** Build specs translate OS. They do not invent. A "No Invention Declaration" is signed on every spec.

### Layer 4: Common Engineering Framework (CEF)

**Location:** `context/architecture/cef/CEF_v2_0_DRAFT.md`

11 cross-service patterns. Binding — no service may invent a local alternative:

| § | Pattern | Why it exists |
|---|---|---|
| §1 | Event Ordering Buffer | Per-partition-key sequencing |
| §2 | Precedence Resolution | Same-timestamp conflict resolution |
| §3 | Replay Isolation | Prevent replay re-firing side effects |
| §4 | Duplicate Handling | processed_events with status tracking |
| §5 | Ingress Pattern | Separate app inputs from bus events |
| §6 | Audit Record Completeness | csp_id at transition time |
| §7 | Event Class Enum | INTERNAL added to class taxonomy |
| §8 | Field Naming (snake_case) | BLOCKER if violated |
| §9 | Correlation vs Trace ID | Domain ≠ observability |
| §10 | System-Wide Event Log | Per-service → Snowflake (analytical only) |
| §11 | Applicability Matrix | Which patterns apply to which services |

**Status:** CEF v2.0 DRAFT — pending consultant review + Satyam sign-off. Supersedes CEF v1.0.
**v2.1 execution model:** namastack-outbox, Permit.io PDP, Glue Schema Registry, App Mesh, Java 21.
**Codegen rules:** `context/architecture/cef/CLAUDE_v2_0.md` — 10 absolute rules deriving from CEF v2.0.

### Layer 5: Governance Framework

**Location:** `context/audit/`, `context/learnings/`, `.claude/commands/`

**5-Stage Master Audit (`context/audit/`):**
1. Governance Chain Verification (12-step /amendmenttocode)
2. Template v2.5 Compliance (7 checks per spec)
3. Handler Completeness (SD's 8-question check)
4. CEF Conformance (11 patterns × 13 services)
5. Stale Reference Sweep

**Governance Learnings Bible (`context/learnings/Governance_Learnings_Bible.md`):**
7 permanent rules from 3 root causes:
- RC-1: Spec-layer invention (specs must never innovate — translate only)
- RC-2: Authority chain skipping (RA is the gateway, never skip)
- RC-3: Consistency without completeness (3-gate model mandatory)

**3-Gate Build-Ready Model (ALL must pass):**

| Gate | Question | Tool |
|---|---|---|
| Document Consistency | Do all 5 docs agree? | /amendmenttocode (automated) |
| Completeness | Can a dev build from the spec alone? | Manual 8-question review |
| Framework Fit | Does the service use CEF patterns? | Manual CEF cross-review |

---

## The 13 Services + 5 Named Surfaces

| # | Service | Code | What it does | OS |
|---|---|---|---|---|
| 1 | Connection Lifecycle | CLS | Connection state machine | CL OS v1.3 |
| 2 | Demand & Allocation | DAS | Routes connections to CSPs | D&A OS v1.4 |
| 3 | Quality | QS | SLA evaluation, quality scoring | Quality OS v1.10 |
| 4 | Enforcement | ES | Enforcement posture | Enforcement OS v1.6 |
| 5 | Compensation | CS | Earnings, bonuses, settlement | Compensation OS v1.9 |
| 6 | Payment | PS | Wallet, deposits, withdrawals | Payment OS v1.8 |
| 7 | Exit | XS | CSP exit lifecycle | Exit OS v1.7 |
| 8 | Asset Custody | ACS | Device tracking, carry fees | Asset Custody OS v1.5 |
| 9 | Capability Intervention | CIS | Support for struggling CSPs | CI OS v1.3 |
| 10 | Support & Resolution | SRS | Customer complaints | SR OS v1.2 |
| 11 | Capacity & Coverage | CCS | Zone capacity, CSP eligibility | CC OS v1.4 |
| 12 | Customer Access Entitlement | CAES | Customer internet access state | CAE OS v1.0 |
| 13 | Onboarding | ONB | CSP onboarding + re-entry | (Flow Spec) |
| NS1 | Recharge Validator | RV | CSP recharge validation | (Named Surface) |
| NS2 | Customer Recharge Validator | CRV | Customer recharge validation | (Named Surface) |

---

## 11 Primitives (Constitutional — Override Everything)

Located in Layer 3 context docs. These ALWAYS override OS documents.

| ID | Primitive | Rule |
|---|---|---|
| P1 | Demand Origin | System-led. Partner never sells. |
| P2 | Customer Ownership | System-owned. No partner-customer relationship. |
| P3 | Pricing Authority | System-controlled. No commissions/% of price. |
| P4 | Risk Allocation | System bears system risk; partner bears execution only. |
| P5 | Value Accrual | System compounds leverage; partner compounds capability. |
| P6 | Enforcement | Pattern-based weekly; FPVs immediate. No discretion. |
| P7 | Participation Gradient | Increasing advantage, non-coercive. |
| P8 | Information Asymmetry | Role-based visibility. No customer data. |
| P9 | Feedback & Voice | Consultative signal, not veto. |
| P10 | Exit & Failure | Explicit exit; recoverable if non-malicious. |
| P11 | Replaceability | Medium, contextual. |

---

## Key Governance Rules

1. **RA-first:** Never amend ESR/RR/Scaffold without verifying RA is current.
2. **RR is routing authority:** If ESR consumers ≠ RR consumers, ESR is wrong.
3. **Rule 15:** Spec never leads OS. If divergence needed, OS amended first.
4. **No invention:** Build specs translate locked OS only.
5. **Consistency ≠ buildability:** /amendmenttocode PASS means docs agree. Completeness and CEF conformance are separate gates.
6. **Fix stale refs in touched files:** Zero marginal cost rule.
7. **CEF patterns are binding:** No local inventions.
8. **Fixes flow top-down:** OS → RA → ESR/RR/SPR → Scaffold → Spec → Code. Never patch code for a spec-level problem.

---

## Current State (March 27, 2026)

**v2.1 Architecture Migration — IN PROGRESS**
- Codegen PAUSED. Execution layer migrating from Spring Modulith to namastack-outbox.
- Phase 0 decisions confirmed: D-01 (both tables coexist), D-04 (Java 21)
- Phase 1 starting: CEF v2.0 + CLAUDE.md v2.0 + RA v2.14 + Testing docs
- Source plan: `/Users/wiom/Downloads/v2_1_Final_Execution_Plan_v2 (1).md`

**Architecture:**
- All 5 authority docs updated (RA v2.14 DRAFT, ESR v2.20 DRAFT, RR v1.11 DRAFT, SPR v1.17 LOCKED, Scaffold v2.17 DRAFT)
- 122 canonical events (119 + 3 internal)
- 203 parameters
- CEF v2.0 DRAFT in repo (`context/architecture/cef/CEF_v2_0_DRAFT.md`)
- CLAUDE.md v2.0 (codegen rules) in repo (`context/architecture/cef/CLAUDE_v2_0.md`)

**Build Specs:**
- 15 of 15 build specs in repo (13 in os/, ONB in flow-specs/, CRV in surface-specs/)
- All specs Template v2.5 compliant
- ALL specs need execution-layer review for v2.1 migration (Phase 2)
- 0 of 15 are codegen-ready (blocked on CEF v2.0 lock + spec execution-layer updates)
- CLS, DAS, PS, CS are furthest along (Gates 1+2 passed, consultant-reviewed)

**Team:**
- SD (Satyam) — Founder. Vision, OS authorship, final gating authority.
- Marut — Tech Lead. Architecture decisions, namastack capabilities, infra choices.
- Mukul — COS, Founder's Office. Architecture sanity, spec generation, cross-validation.
- Adit — Founder's Office. Cross-reviews, parity checks.
- Devender — Code agent operator. PS canary, codegen lead.

---

## Go-Live Tracker

Tracked at: https://aditgoel-ship-it.github.io/sd-build-tracker/

6 app modules × 7 phases (P0+P1 → P7 Go Live):
- **Wallet** — Furthest along (P2 in progress, P3 gateway done, P4 app integration in progress)
- **NetBox, Assurance Strip, Task Feed, Task Drilldown, Nav+Menu** — Not started

Each module maps to multiple backend services. Phase P2 (Backend) follows a 6-step Testing Standard:
A. Test plan written → B. Code gen with CLAUDE.md → C. Adit conformance check → D. QA run → E. Fix loop → F. Exit criteria sign-off

---

## How to Read Documents

**OS docs:** Define WHAT the system does. States, transitions, invariants, business rules. Start here for governance questions.

**Architecture docs:** Define the engineering contracts. Events, routing, parameters, service boundaries. Start here for "how do services talk to each other?" questions.

**Build specs:** Define per-service implementation contracts. The document an engineer reads to build. Start here for "how do I build service X?" questions. Each section (§0-§12) has a specific purpose.

**CEF:** Defines cross-cutting HOW patterns. Start here for "how should ordering/replay/idempotency work?" questions.

**Learnings:** Governance failures and permanent rules. Read `Governance_Learnings_Bible.md` to understand WHY certain rules exist.

---

## System Guide (Evolved Bot)

The Wiom System Guide is an AI-powered assistant deployed at `165.22.223.223:8100` that serves as a reference point for the entire CSP platform. It replaces the earlier OS-only Slack bot with full system coverage.

**Key design principles:**
- Question governs depth (no role field — the question's language determines response depth)
- Progressive disclosure (surface answer first, details on demand)
- Build specs are primary source for build team, OS for governance questions
- Never guides code changes — always guides requests through the governance chain
- Cost-optimised: lean system prompt (~20K) + on-demand document lookup ($0.01-0.04/question)
- Self-evolving: daily cron pre-computes frequent answers to reduce API calls

**Source code:** `/Users/wiom/wiom-system-guide/` (separate from this repo)

---

## What NOT to Touch Without Governance

Any file in these paths requires running `/amendmenttocode` before committing:
- `context/os/*/base/*`
- `context/architecture/runtime-architecture/*`
- `context/architecture/esr/*`
- `context/architecture/Routing_Registry*`
- `context/architecture/spr/*`
- `context/architecture/scaffold/*`
- `context/os/*/build-specs/*`

Amendment sequence is mandatory. A pre-commit hook blocks commits without `.governance-verified`.
