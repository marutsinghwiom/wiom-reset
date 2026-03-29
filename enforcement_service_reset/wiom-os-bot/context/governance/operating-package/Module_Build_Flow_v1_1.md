# Module Build Flow — One Page

**Rule:** Every module follows this exact flow. No steps skipped. No order changed.
**Principle:** Build flow enforces correctness. It does not discover correctness. Correctness comes from Module Design — not from testing.

---

## STEP 1: DEFINE

**Fill Module Design Template v1.2**

| Do | Output |
|---|---|
| §0: User reality → System truth → Breakage | Problem defined |
| §1: User need → System objective → Connection test | Objective locked |
| §3: State → Action → Consequence | Core model |
| §5: Shows vs Owns | Ownership clear |
| §7: Non-scope (aggressive) | Boundaries set |

**Consultant reviews → Founder locks.**

---

## STEP 2: DESIGN (Two parallel tracks)

```
TRACK A: UX → Frontend                    TRACK B: Backend
(per Frontend Build Execution v1.0)        (per Backend Build Execution v1.0)

Send UX Agent Brief                        Write Build Spec
  (from Module Design                        (from OS doc +
   + Constitution v2.1                        Build Spec Template v2.4)
   + Home Spec v2.3 §1 tokens)                     ↓
        ↓                                  Devender builds service
UX Agent delivers Visual Spec                     ↓
        ↓                                  Service running + §6B reads
Send to Copy Agent                                ↓
  "Fill all keys.                                 ↓
   Do not modify structure.                       ↓
   Do not add new keys."                          ↓
        ↓                                         ↓
Copy keys delivered                               ↓
        ↓                                         ↓
        └────── GATEWAY API CONTRACT ─────────────┘
                (merges what spec needs 
                 + what service provides)
                        ↓
                Devender builds gateway routes
                        ↓
                Frontend builds from 3 docs:
                  1. Visual Spec (what to render)
                  2. API Contract (what data comes)
                  3. Frontend Perf Rules v1.1 (how to keep fast)
                  + Copy keys (Hindi strings)
```

**Frontend builds from contract-driven mock fixtures** (derived from API Contract JSON examples). No free-form mocks. Mock shapes must match contract exactly. When gateway is live → swap URL. Zero shape changes.

---

## STEP 3: TEST STRATEGY (Parallel with Step 2)

**Fill Module Test Strategy Template v1.0**

| Do | Output |
|---|---|
| §0: What truth must never be wrong? | Test anchor |
| §4: L1 Truth Conformance cases (15-30) | State/action/consequence verified |
| §5: L2 Architecture Compliance (15-rule checklist) | Frontend discipline verified |
| §6: L3 Integration & Contract cases (15-25) | Service → gateway → app chain verified |
| §7: L4 User Scenarios (5-10) | CSP can use it verified |

**Create canonical fixtures** (mandatory — tests and frontend depend on these):

```
- One fixture per state (from API Contract JSON examples)
- One fixture per edge case (missing data, zero, terminal, cap reached)
- Versioned with API Contract (contract bumps → fixtures update)
- Stored centrally in version control (fixtures/{module}_v{X}.json)
- Frontend mock shapes derived from these fixtures — not invented separately
```

**Seed test personas** in backend.

---

## STEP 4: EXECUTE TESTS (Sequential — each blocks next)

```
E1: DEVELOPER (before merge)
    Backend: unit tests, contract shape, event emission
    Frontend: render all states, L2 checklist (15 rules), offline
    ↓ all pass → merge

E2: INTEGRATION (after merge)  
    Devender runs L3 suite against live services (manual in v1 → automated CI in v2)
    + Performance checks (§2B: first paint, no duplicate requests)
    ↓ 100% pass → proceed

E3: MANUAL QA (real phone, NOT the builder)
    L1 truth on device (Hindi, touch targets, 2-second test)
    L4 user scenarios (internal, pre-field)
    Network: 3G, offline, reconnect
    ↓ sign-off → proceed

E4: FIELD TEST (3-5 real CSPs, no training)
    Give task in Hindi. Watch. Don't help.
    Record: time, hesitation, wrong taps, questions
    ↓ no blockers → proceed
```

---

## STEP 5: GATES (All 4 must pass)

```
G1 TRUTH:         All states correct. All actions valid. Forbidden behaviors absent.
G2 ARCHITECTURE:   No local logic. No derived actions. Cache/refresh works. 15 rules pass.
G3 INTEGRATION:    Contract fields complete. Cross-module effects visible. Idempotency works.
G4 USER:           2-second test passes. CSP completes task. No surprise. No trust issue.
G5 PERFORMANCE:    First paint <2s on 3G. No blocking navigation. No duplicate requests. 
                   Cached-first verified. Offline indicator works. Scroll 60fps.
```

**Plus production readiness:**

```
☐ Dashboards configured
☐ Rollback procedure documented  
☐ Staging personas created
☐ War game completed (7 scenarios)
☐ Regression pack created (10-15 critical scenarios)
```

---

## STEP 6: SHIP (Staged — per Go-Live Operating Plan v1.0)

```
Stage 1: Internal (5-10 staff)        → 3-5 days  → metrics clean →
Stage 2: Controlled cohort (20-50 CSPs) → 1-2 weeks → metrics clean →
Stage 3: Broader rollout              → gradual

BLOCK between stages if:
  - Any balance/data mismatch
  - Crash rate >3%
  - Success rate <85%
  - 3+ CSPs report same issue
```

**After ship: regression pack protects this module from future builds.**

---

## STEP 7: REGRESSION (Mandatory — connects to next module)

```
After module ships:

1. Create regression pack: 10-15 critical scenarios from L1 + L3
2. Add to central regression suite
3. Before EVERY future module release:
   - Run regression for ALL shipped modules
   - Any regression failure → BLOCK release
4. Regression runs on every PR to main (lightweight subset)
```

**This is what prevents Module 4 from silently breaking Module 3.**

```
Module 1 ships → regression pack created (12 scenarios)
Module 2 ships → regression pack created (10 scenarios)
Module 3 build → runs Module 1 + 2 regression (22 scenarios) before merge
Module 3 ships → regression pack created (8 scenarios)
Module 4 build → runs Module 1 + 2 + 3 regression (30 scenarios) before merge
```

**Regression is not optional. It is the bridge between modules.**

---

## WHO DOES WHAT

| Person | Steps |
|---|---|
| **Satyam** | Step 1 (design), Step 3 (test strategy), E3 (manual QA), E4 (field test observer) |
| **Consultant** | Step 1 (review), Step 3 (review) |
| **UX Agent** | Step 2 Track A (visual spec) |
| **Copy Agent** | Step 2 Track A (Hindi keys) |
| **Devender** | Step 2 Track B (service + gateway), E2 (integration runner) |
| **Frontend Engineer** | Step 2 Track A (build from spec + contract + perf rules), E1 (frontend tests) |
| **PGS Owner** | Step 2 Track B (payment adapter if needed) |
| **Ops/Support** | E4 (find CSPs, schedule field tests) |

---

## 6 GOVERNANCE DOCUMENTS

| # | Document | Version | What it does |
|---|---|---|---|
| 0 | Document System & Governance | v1.0 | Master index, versions, ownership, change protocol |
| 1 | Module Design Template | v1.2 | Step 1: defines what module IS |
| 2 | Module Test Strategy Template | v1.0 | Step 3: defines what TRUTH to test |
| 3 | Testing Operating Model | v1.3 | Step 4-5: defines WHO runs WHEN, what BLOCKS |
| 4 | Go-Live Operating Plan | v1.0 | Step 6: defines how to SHIP |
| 5 | Frontend Performance Rules | v1.1 | Step 2: defines how to keep it FAST |

---

## ANTI-PATTERNS (What Goes Wrong Without This)

| Skip this step | What breaks |
|---|---|
| Skip Module Design | Build features, not state interfaces. Scope creep. Wrong module. |
| Skip Build Spec | Service built from assumptions, not OS truth. Invariant violations. |
| Skip API Contract | Frontend invents mock shapes. Real data doesn't match. Rework. |
| Skip Copy Agent | Hindi placeholders visible on screen. QA fails. |
| Skip L2 Architecture tests | Frontend slowly starts computing locally. Nobody catches it. |
| Skip fixtures | Tests not reproducible. Different results every run. |
| Skip field test | App works on your phone, not on Annu Bhaiya's phone. |
| Skip regression | Module 4 silently breaks Module 3. |
| Ship without gates | Bugs reach production. CSP trust destroyed. |

---

## ONE-LINE SUMMARY

> **Design the truth → build both tracks → test the truth → prove with real CSPs → ship in stages → protect with regression → next module.**

---

*Module Build Flow v1.1 | March 25, 2026 | Consultant reviewed*
