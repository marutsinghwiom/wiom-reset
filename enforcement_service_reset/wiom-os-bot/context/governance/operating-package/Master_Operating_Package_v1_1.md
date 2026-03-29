# Wiom CSP App — Master Operating Package v1.0

**Date:** March 25, 2026
**Owner:** Satyam (Founder/CEO)
**Purpose:** Single entry point to every process, template, and document in the Wiom CSP App build system.

---

## What This Is

This is the complete operating system for building, testing, and shipping the CSP App. It contains 4 layers:

```
LAYER A: HOW TO THINK       → Templates that force correct structure
LAYER B: HOW TO BUILD       → Execution instructions for backend + frontend
LAYER C: HOW TO VERIFY      → Testing strategy, operating model, fixtures, regression
LAYER D: HOW TO SHIP        → Go-live plan, staging, monitoring, incident response
```

Every module passes through all 4 layers. No shortcuts. No skipping.

**One principle governs everything:**

> Build flow enforces correctness. It does not discover correctness. Correctness comes from Module Design — not from testing.

---

## The 7-Step Module Flow

Every module follows this sequence:

```
Step 1: DEFINE       → Module Design Template
Step 2: DESIGN       → Track A (UX→Spec→Copy→Frontend) ‖ Track B (BuildSpec→Service→Gateway)
Step 3: TEST PLAN    → Test Strategy Template + canonical fixtures
Step 4: EXECUTE      → E1 developer → E2 integration → E3 manual QA → E4 field test
Step 5: GATES        → G1 truth + G2 architecture + G3 integration + G4 user + G5 performance
Step 6: SHIP         → Internal → cohort → broader
Step 7: REGRESSION   → Protect this module. Run all prior regression on every future build.
```

**Full details:** Module Build Flow v1.1

---

## Complete Document Registry

### LAYER A: HOW TO THINK (Templates)

These are filled per module. They force the right structure before any build work begins.

| # | Document | Version | Purpose | When to use |
|---|---|---|---|---|
| **A1** | **Module Design Template** | **v1.2 LOCKED** | Define what a module IS: user reality → system truth → state → action → consequence | Step 1: before any design |
| **A2** | **Module Test Strategy Template** | **v1.0 LOCKED** | Define what TRUTH to test: L1 truth, L2 architecture, L3 integration, L4 user | Step 3: before writing test cases |

**Relationship:** A1 produces the module design. A2 uses that design to define what to test. A1 must be filled and locked before A2 starts.

---

### LAYER B: HOW TO BUILD (Execution)

These define who does what, in what order, with what authority.

| # | Document | Version | Purpose | Who follows it |
|---|---|---|---|---|
| **B1** | **Module Build Flow** | **v1.1** | The glue — complete 7-step flow connecting all documents | Everyone — the master sequence |
| **B2** | **Backend Build Execution** | **v1.0** | Phase A-F for backend: Devender builds, Mukul tests, Adit reviews | Devender, Mukul, Adit |
| **B3** | **Frontend Build Execution** | **v1.0** | Phase A-F for frontend: Engineer builds, Product tests, Adit reviews | Frontend engineer, Product, Adit |
| **B4** | **Frontend Performance Rules** | **v1.1** | Cache→Show→Refresh, freshness, payloads, offline, memory, budget Android | Frontend engineer, Devender (gateway payload rules) |
| **B5** | **Payment Integration Instructions** | **v1.0** | Juspay (pay-in) + RazorpayX (pay-out) — specific API calls, SDK setup, test matrix | PGS owner, Devender, Frontend engineer |

**Relationships:**
- B1 references B2 (Track B) and B3 (Track A) for execution detail
- B3 references B4 for performance discipline
- B2 and B3 both reference the Amendment Process for change governance

---

### LAYER C: HOW TO VERIFY (Testing + Governance)

| # | Document | Version | Purpose | Who follows it |
|---|---|---|---|---|
| **C1** | **Testing Operating Model** | **v1.3** | WHO runs WHEN, what BLOCKS: 4 truth layers (L1-L4), 5 execution stages (E1-E5), 5 gates (G1-G5), fixtures, regression | Everyone during testing |
| **C2** | **Amendment Process** | **v1.0 + v1.1 addendum** | How changes enter the system: 5 types (CODE_BUG, SPEC_GAP, DESIGN_GAP, PARAMETER_CHANGE, HOTFIX) + frontend sub-types | Everyone when anything changes |
| **C3** | **Document System & Governance** | **v1.0** | Master index, active versions, superseded list, version control rules, change protocol, ownership | Reference — the map of all maps |

**Relationships:**
- C1 uses templates from A2 for per-module test strategy
- C2 governs all changes across both B2 and B3
- C3 is the single source of truth for which version of every document is active

---

### LAYER D: HOW TO SHIP

| # | Document | Version | Purpose | Who follows it |
|---|---|---|---|---|
| **D1** | **Go-Live Operating Plan** | **v1.0** | Module order, 4-layer build chain, staged rollout, war game, blocking metrics | Satyam + engineering |

**Pending (needed before Stage 2 rollout):**

| Document | Owner | Status |
|---|---|---|
| Deployment SOP | Tech head drafts → Satyam approves | ❌ Not yet written |
| Incident Response SOP | Satyam defines process → Engineering executes → Product head owns post-incident review | ❌ Not yet written |

---

## Document Map (How They Connect)

```
                    ┌─────────────────────────────┐
                    │  OS Docs (9 locked)          │  ← Tier 0: System truth
                    │  Architecture (ESR, RA, etc) │
                    │  Constitution v2.1            │
                    └──────────┬──────────────────┘
                               │ governs
                    ┌──────────▼──────────────────┐
                    │  A1: Module Design Template  │  ← Step 1: DEFINE
                    │       v1.2 LOCKED            │
                    └──────────┬──────────────────┘
                               │ derives
          ┌────────────────────┼────────────────────┐
          │                    │                     │
   ┌──────▼───────┐    ┌──────▼───────┐     ┌──────▼───────┐
   │ Visual Spec   │    │ Build Spec   │     │ A2: Test     │
   │ (UX Agent)    │    │ (from OS)    │     │ Strategy     │
   │               │    │              │     │ Template     │
   └──────┬───────┘    └──────┬───────┘     └──────┬───────┘
          │                    │                     │
          │              ┌─────▼──────┐              │
          │              │  Service   │              │
          │              │  (Devender)│              │
          │              └─────┬──────┘              │
          │                    │                     │
          └─────────┬──────────┘                     │
                    │                                │
            ┌───────▼────────┐                       │
            │ Gateway API    │                       │
            │ Contract       │                       │
            └───────┬────────┘                       │
                    │                                │
            ┌───────▼────────┐               ┌───────▼────────┐
            │ Frontend Build │               │ Test Cases     │
            │ (B3: Phase A-F)│               │ + Fixtures     │
            └───────┬────────┘               │ (C1: L1-L4)   │
                    │                        └───────┬────────┘
                    │                                │
                    └─────────────┬──────────────────┘
                                  │
                          ┌───────▼────────┐
                          │ Gates G1-G5    │
                          │ (C1: Testing   │
                          │  Operating     │
                          │  Model)        │
                          └───────┬────────┘
                                  │
                          ┌───────▼────────┐
                          │ Ship           │
                          │ (D1: Go-Live   │
                          │  Plan)         │
                          └───────┬────────┘
                                  │
                          ┌───────▼────────┐
                          │ Regression     │
                          │ (C1: §3A)      │
                          └────────────────┘
```

---

## Quick Reference: "I Need To..."

| I need to... | Read this | Document ID |
|---|---|---|
| **Define a new module** | Module Design Template v1.2 | A1 |
| **Know what a module should look like** | Filled module design (e.g., NetBox Design v1.1) | Tier 2 |
| **Know what screens look like** | Visual Spec for that module | Tier 2 |
| **Know what API returns** | Gateway API Contract for that module | Tier 2 |
| **Know the full build sequence** | Module Build Flow v1.1 | B1 |
| **Know backend build workflow** | Backend Build Execution v1.0 | B2 |
| **Know frontend build workflow** | Frontend Build Execution v1.0 | B3 |
| **Keep the app fast** | Frontend Performance Rules v1.1 | B4 |
| **Integrate Juspay/RazorpayX** | Payment Integration Instructions v1.0 | B5 |
| **Define what to test** | Module Test Strategy Template v1.0 | A2 |
| **Know who tests when** | Testing Operating Model v1.3 | C1 |
| **Make a change to the system** | Amendment Process v1.0 + v1.1 addendum | C2 |
| **Find the active version of any doc** | Document System & Governance v1.0 | C3 |
| **Ship a module** | Go-Live Operating Plan v1.0 | D1 |
| **Know which OS governs what** | Module Design §2 (lists primary/secondary OS) | A1 filled |
| **Know what's superseded** | Document System & Governance §3 | C3 |

---

## Role-Based Reading Guide

### Satyam (Founder)

**Must read:** All documents. You own the system.

**Daily reference:** B1 (build flow), C3 (active versions), D1 (go-live status)

### Devender (Backend Engineer)

| Must read | Reference when needed |
|---|---|
| B2: Backend Build Execution | B1: Module Build Flow |
| Build Spec for current service | C2: Amendment Process (when changes arise) |
| CLAUDE.md (agent discipline) | B5: Payment Integration (when building PGS) |

### Frontend Engineer

| Must read | Reference when needed |
|---|---|
| B3: Frontend Build Execution | B1: Module Build Flow |
| B4: Frontend Performance Rules | C2: Amendment Process (when changes arise) |
| Visual Spec for current module | B5: Payment Integration (when building Juspay SDK) |
| API Contract for current module | |

### Mukul (QA + Spec Authority)

| Must read | Reference when needed |
|---|---|
| B2: Backend Build Execution (Phase A + D) | A2: Test Strategy Template |
| C1: Testing Operating Model | C2: Amendment Process |
| Build Spec for current service | |

### Adit (Cross-Reviewer)

| Must read | Reference when needed |
|---|---|
| B2: Backend Build Execution (Phase C) | C1: Testing Operating Model (L2 checklist) |
| B3: Frontend Build Execution (Phase C) | C2: Amendment Process |
| Visual Spec + API Contract for current module | |

### Product Person

| Must read | Reference when needed |
|---|---|
| A1: Module Design Template | B1: Module Build Flow |
| C1: Testing Operating Model (L4, E3, E4) | D1: Go-Live Plan |
| B3: Frontend Build Execution (Phase D — QA) | |

### UX Agent

| Must read | Reference when needed |
|---|---|
| UX Agent Brief (module-specific) | A1: Module Design Template (for context) |
| Home Screen Visual Spec v2.3 §1 (tokens) | CSP App Constitution v2.1 |
| Visual Spec of prior modules (pattern reference) | |

### Copy Agent

| Must read | Only this |
|---|---|
| Visual Spec §10 (Hindi keys for the module) | "Fill all keys. Do not modify structure. Do not add new keys." |

---

## Current Module Status

| Module | Step 1 Design | Step 2 Spec | Step 2 API Contract | Step 2 Service | Step 3 Tests | Step 4-5 QA | Step 6 Ship | Step 7 Regression |
|---|---|---|---|---|---|---|---|---|
| **Wallet** | ✅ | ✅ v1.3 | ✅ v1.2 | ✅ Running | ✅ 55+38 | ⏳ E1-E2 | — | — |
| **NetBox** | ✅ v1.1 | ✅ v1.2 | ✅ v1.0 | ✅ ACS running | ❌ | — | — | — |
| **Strip** | ⏳ v1.1 | ❌ | ❌ | ❌ QS+DAS needed | ❌ | — | — | — |
| **Task Feed** | ❌ | ❌ | ❌ | ❌ TAS needed | ❌ | — | — | — |
| **Payment** | N/A | N/A | N/A | ⏳ Juspay+RazorpayX | ✅ 18 tests | — | — | — |

---

## Pending Items (Not Yet Written)

### Needed before Stage 2 rollout

| Document | Owner | Status |
|---|---|---|
| **Deployment SOP** | Tech head drafts → Satyam approves | ❌ |
| **Incident Response SOP** | Satyam defines → Engineering executes → Product head owns post-incident review | ❌ |
| **Kill-switch strategy per module** | Tech head + Satyam | ❌ |
| **Founder system health dashboard** | Satyam defines metrics → Engineering builds | ❌ |

### Needed when team grows

| Document | Owner | Status |
|---|---|---|
| **Automated spec drift detection** | Tech head | ❌ (manual L2 checklist sufficient for now) |

### Module-specific pending

| Document | Owner | Needed by | Status |
|---|---|---|---|
| QS Build Spec | Satyam + Claude (from Quality OS v1.9) | Assurance Strip SLA chip | ❌ |
| DAS Build Spec | Satyam + Claude (from D&A OS v1.4) | Assurance Strip Exposure chip | ❌ |
| TAS Service Definition | Satyam + Claude + tech head | Task Feed module | ❌ |
| NetBox Test Pack | Product (L1+L4) + Devender (L3) | NetBox QA | ❌ |
| Assurance Strip Visual Spec | UX Agent | After Strip design locked | ❌ |

---

## 10 Non-Negotiable Rules

| # | Rule | Consequence if violated |
|---|---|---|
| 1 | **Higher tier governs lower tier.** OS wins over module design. Module design wins over visual spec. | Lower-tier doc corrected. |
| 2 | **LOCKED means amendment only.** Never rewrite. Publish amendment separately. | Amendment void if rewritten. |
| 3 | **Superseded means dead.** Never build from superseded doc. | PR rejected. |
| 4 | **Version bump on every edit.** No silent changes. | Change not recognized. |
| 5 | **Builder never verifies their own work.** | QA invalidated. |
| 6 | **Spec is truth, not the test.** If test expects something spec doesn't say, test is wrong. | Test corrected, not code. |
| 7 | **Frontend never computes business logic.** Server decides. App renders. | PR rejected. ARCHITECTURE_DRIFT. |
| 8 | **Contract-driven fixtures only.** No free-form mocks. | Fixtures deleted. Rebuild from contract. |
| 9 | **All 5 gates pass or module doesn't ship.** G1 truth + G2 architecture + G3 integration + G4 user + G5 performance. | Ship blocked. |
| 10 | **Regression runs before every future module release.** Prior modules protected. | Release blocked. |

---

## Light Mode for Low-Risk Changes

**The system is intentionally strict. But not every change needs the full chain.**

The Amendment Process defines 5 change types. Types 1 (CODE_BUG) and 5 (HOTFIX) already skip most of the chain. But even within those, some changes are trivial.

**Light mode applies when ALL of these are true:**

| Condition | Check |
|---|---|
| Change is cosmetic or copy-only | No state, action, or consequence logic affected |
| No API contract affected | Response shapes unchanged |
| No OS behavior affected | No invariant, no transition, no event |
| No cross-module impact | Only this module's rendering affected |
| Change is self-evident | No judgment call needed — spec clearly defines the correct behavior |

**If all 5 conditions met → light mode:**

```
Light mode process:
  1. Engineer fixes
  2. Adit spot-reviews (not full conformance)
  3. Regression runs (automated subset)
  4. Deploy
  
  No amendment. No Satyam approval. No full test plan re-run.
```

**Examples of light mode:**

| Change | Light mode? | Why |
|---|---|---|
| Hindi copy key has typo | ✅ | Cosmetic. No logic. |
| Padding 12dp should be 16dp per spec | ✅ | Spec is clear. No judgment. |
| Badge color wrong (spec says green, code shows grey) | ✅ | RENDER_BUG with clear spec reference. |
| New state added to device lifecycle | ❌ Full chain | OS change. Design gap. |
| Carry fee computation moved to frontend | ❌ Full chain | ARCHITECTURE_DRIFT. |
| Withdrawal CTA shows for Admin | ❌ Full chain | Role suppression bug with security impact. |

**One rule:** When in doubt, use full chain. Light mode is for obvious fixes, not judgment calls.

---

## Cross-Module Dependency Map

Every module's blast radius — what breaks if this module changes.

```
WALLET
  ├── NetBox depends on: Wallet Add Money deep-link (deposit payment)
  ├── Assurance Strip depends on: CS earnings chip reads from CS (same service Wallet uses)
  └── All future modules: Wallet regression must pass before any release

NETBOX
  ├── Wallet depends on: ACS events → PS carry fee/damage → Wallet earnings/security
  └── Task Feed (future) depends on: ACS events → TAS NetBox task cards

ASSURANCE STRIP
  ├── No module depends on strip (read-only, no downstream)
  └── Strip depends on: CLS, CS, QS, DAS (4 services)

TASK FEED (future)
  ├── Drilldown depends on: TAS task detail
  └── Task Feed depends on: events from 10 OSes
```

**Use this for:**

| Purpose | How |
|---|---|
| Regression prioritization | Wallet changes → run NetBox regression too (carry fee chain) |
| Rollout sequencing | NetBox can't ship until Wallet deep-link is stable |
| Blast radius on incidents | PS down → Wallet AND NetBox affected |

---

## Decision Log

**Every non-obvious design decision must be logged.** Otherwise future team re-opens settled decisions.

**Decision Log lives as a running appendix to each module design. Format:**

| # | Decision | Options considered | Chosen | Why | Date | Decided by |
|---|---|---|---|---|---|---|
| | | | | | | |

**Decisions already made (to be backfilled):**

| Module | Key decisions to log |
|---|---|
| **Template** | Counter chips vs state chips for Connections/Earnings (chose counter — no OS governs health judgment) |
| **Template** | User reality anchor before system truth (v1.2 — validate relevance, then design correctly) |
| **NetBox** | Rate Card lives in gateway, not ACS (INV-ACO-03 — ACS emits zero ₹) |
| **NetBox** | Recovery payout deferred to v2 (CS mapping not defined) |
| **NetBox** | Ordering states separate from custody states in UI (orders ≠ devices) |
| **NetBox** | Priority ordering: money bleeding → about to bleed → blockers (not by state name or idle days) |
| **NetBox** | Wallet deep-link for deposit (NetBox initiates, Wallet executes — one payment path) |
| **NetBox** | Admin can view + operational actions, cannot request new devices (commits money) |
| **Strip** | Two chip types: State (SLA/Exposure) vs Counter (Connections/Earnings) |
| **Strip** | Strip = "normal or attention needed." Drilldown = "why." Separate responsibilities. |
| **Strip** | Gateway owns strip projection as one atomic response |
| **Strip** | No advisory language anywhere ("return this to save money" — prohibited) |
| **Wallet** | UPI hidden in v1. Wallet deduction only. UPI gate at gateway (422). |
| **Wallet** | Gateway thin layer — security (role suppression, CSP isolation), not business logic |
| **Wallet** | Juspay for pay-in, RazorpayX for pay-out |
| **Architecture** | App never computes business logic. Server decides. App renders. |
| **Architecture** | Consequence rendering fully server-driven. App may render server-sent countdowns but never computes them. |
| **Architecture** | Cache → Show → Refresh pattern. CSP never sees blank screen after first use. |
| **Testing** | Forbidden behavior in every test case (binary anti-cases, not descriptive) |
| **Testing** | Builder never verifies their own work |
| **Process** | One amendment process for backend + frontend (same authority chain, different spec references) |
| **Process** | Post-incident review owned by Product head, not tech head |

**Rule:** When making a new decision, log it immediately. Don't backfill later. The log is cheap. Re-opening decisions is expensive.

---

## File Listing (Active Versions Only)

### Layer A: Templates

```
A1  Module_Design_Template_v1_2.md                    LOCKED
A2  Module_Test_Strategy_Template_v1_0.md              LOCKED
```

### Layer B: Execution

```
B1  Module_Build_Flow_v1_1.md                          ACTIVE
B2  Build_Execution_Instructions_v1_0.md               ACTIVE (backend)
B3  Frontend_Build_Execution_Instructions_v1_0.md      ACTIVE
B4  Frontend_Performance_Rules_v1_1.md                 ACTIVE
B5  Payment_Integration_Instructions_v1_0.md           ACTIVE
```

### Layer C: Verification + Governance

```
C1  Testing_Operating_Model_v1_3.md                    ACTIVE
C2  Wiom_Amendment_Process_v1_0.md                     ACTIVE
    Amendment_Process_v1_1_Frontend_Addendum.md         ACTIVE (extends C2)
C3  Document_System_Governance_v1_0.md                 ACTIVE
```

### Layer D: Ship

```
D1  CSP_App_Go_Live_Operating_Plan_v1_0.md             ACTIVE
```

### Module Artifacts (Tier 2 — Active)

```
WALLET:
    CSP_Wallet_Visual_Spec_v1_3_LOCKED.md
    Wallet_Gateway_API_Contract_v1_2.md
    Wallet_Integration_Test_Suite_v1_0.md
    Wallet_Gateway_Build_Instruction.md
    PS_Build_Spec_v1_4_Addendum.md

NETBOX:
    Module_2_NetBox_Design_v1_1.md
    CSP_NetBox_Visual_Spec_v1_2_LOCKED.md              (uploaded)
    NetBox_Gateway_API_Contract_v1_0.md
    UX_Agent_Brief_NetBox.md

ASSURANCE STRIP:
    Module_3_Assurance_Strip_Design_v1_1.md

HOME:
    CSP_Home_Screen_Visual_Spec_v2_3_LOCKED.md
    Home_Screen_UX_Addendum_v1_1.md
```

---

## One-Line Summary

> **Templates force correct thinking. Execution docs force correct building. Testing docs force correct verification. Go-Live forces correct shipping. Governance keeps it all from drifting.**

---

*Wiom CSP App — Master Operating Package v1.1 | March 25, 2026 | Consultant gaps addressed*
