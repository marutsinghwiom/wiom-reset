# CSP App — Go-Live Operating Plan v1.0

**Date:** March 25, 2026
**From:** Satyam
**Approved by:** Consultant
**Principle:** Go live one proven module at a time. Wallet creates the repeatable system.

---

## Operating Model

Every module follows the same 4-layer chain. No exceptions.

```
Layer 1: Backend Truth       → service state, events, invariants, command lifecycle
Layer 2: Contract            → read endpoints, gateway, error mapping, role suppression
Layer 3: App                 → mock first, then real data, copy, offline, role surfaces
Layer 4: Go-Live Gate        → QA pack, observability, rollback, staged rollout
```

**Rule:** Module N+1 build starts only after Module N passes all 4 gates.
**Exception:** Design work (specs, contracts, architecture sessions) for N+1 can start during N's QA phase. Design ≠ build.

---

## Module Order (LOCKED)

```
Module 1: Wallet                ← Reference module. Proves the full chain.
Module 2: Assurance Strip       ← 4 service reads + gateway composition
Module 3: Task Feed             ← TAS (hardest piece)
Module 4: Task Drilldown        ← TAS read + per-service detail
Module 5: Navigation + Menu     ← Shell completion
Module 6: Production Hardening  ← Real services replace mocks. Real money.
```

---

## MODULE 1: WALLET (Reference Module)

### Objective (one sentence)

CSP opens app, sees real wallet data, sees correct role-based state, can request withdrawal on valid day, can move wallet money to security deposit, and all states remain consistent across service, gateway, and app.

---

### Binding Artifacts (frozen versions)

| Artifact | Version | Status |
|---|---|---|
| Gateway API Contract | v1.2 | ✅ LOCKED |
| Wallet Visual Spec | v1.3 | ✅ LOCKED |
| PS Build Spec | v1.3 + v1.4 addendum | ✅ Ready |
| CS Build Spec | v1.2 | ✅ Ready |
| PGS Contract | v1.0 | ✅ Ready (stub) |
| Read API Standard | v1.0 | ✅ Approved |
| Copy Keys | 76 keys | ⏳ Awaiting Copy Agent delivery |
| Integration Test Suite | v1.0 (55 tests) | ✅ Ready |
| Wallet Gateway Build Instruction | v1.0 | ✅ Sent to Devender |

**Superseded artifacts (do not build from):**
- Gateway API Contract v1.0, v1.1
- Wallet Visual Spec v1.0, v1.1, v1.2
- Wallet Build Sequence v1.1 (use this plan instead)
- Any doc referencing 501 NOT_IMPLEMENTED, PS v1.3 for reads, or UPI visible in v1

---

### Phase 1.1: Backend Truth

**Owner:** Devender (PS + CS) + Mukul (PS v1.4 addendum)

| # | Task | Input | Gate criteria | Status |
|---|---|---|---|---|
| 1 | PS core: wallet state machine (5 states) | PS Build Spec v1.4 §3 | All state transitions correct per §3.2 | ✅ Running |
| 2 | PS core: 3-balance model | PS Build Spec v1.4 §3.3 | AVAILABLE = WALLET_BALANCE - RESERVED always | ✅ Running |
| 3 | PS core: liability_ledger (13 entry types) | PS Build Spec v1.4 §3.3 | All types append correctly | ✅ Running |
| 4 | PS core: deposit_ledger (8 entry types incl. SECURITY_PAID) | PS Build Spec v1.4 §3.3 + addendum | SECURITY_PAID in enum. All types work. | ⏳ SECURITY_PAID to verify |
| 5 | PS core: 9 consumed event handlers | PS Build Spec v1.4 §5 | Each event → correct ledger entry | ✅ Running |
| 6 | PS core: withdrawal request/execution lifecycle | PS Build Spec v1.4 §6 | Two-entity model. INITIATED/COMPLETED/FAILED. INV-PS-16 through INV-PS-21 pass. | ✅ Running |
| 7 | PS core: cross-ledger transfer | PS Build Spec v1.4 §4.6 | ACTIVE gate (INV-PS-20). Atomic dual-entry. | ✅ Running |
| 8 | PS v1.4 addendum: csp_bank_accounts table | PS v1.4 Addendum | Table exists. One row per CSP. | ⏳ Mukul applying |
| 9 | PS v1.4 addendum: register-bank-account command | PS v1.4 Addendum | POST works. Onboarding can call. Upsert on csp_id. | ⏳ Mukul applying |
| 10 | PS v1.4 addendum: §6B read endpoints (3) | PS v1.4 Addendum + Read API Standard | wallet-summary, earnings, deposits all return correct data | ⏳ Mukul applying |
| 11 | CS: entitlement computation + SETTLEMENT_LOCKED + COMP_POSTURE_CHANGED | CS Build Spec v1.2 | CS→PS event chain works end-to-end | ✅ Running |
| 12 | Test harness: mock event injectors for ES/ACS/XS/CIS | Build Sequence | Deliberate injectors publishing real events. Not ad hoc DB writes. | ⏳ Devender to build |
| 13 | PGS stub: scenario-configurable | PGS Contract v1.0 §8 | AUTO_SUCCESS, AUTO_FAIL, NO_CALLBACK modes work | ⏳ Devender to build |

**Backend exit gate — ALL must pass:**

| # | Gate | How to verify |
|---|---|---|
| G1 | PS unit tests pass | Automated |
| G2 | CS unit tests pass | Automated |
| G3 | PS→DB migration passes on fresh AND dirty DB | Run V8 migration both ways |
| G4 | CS→PS event-chain tests pass | Inject recharge → verify entitlement → SETTLEMENT_LOCKED → PS credits |
| G5 | Event replay/idempotency tests pass | Same event twice → single entry |
| G6 | Duplicate withdraw request returns existing ID | Same idempotency_token → 200 |
| G7 | Stale posture / stale settlement ordering tests pass | Settlement in progress → withdrawal delayed |
| G8 | All 21 invariants pass with guard functions | Each INV-PS-XX tested per §11 |

---

### Phase 1.2: Contract + Gateway

**Owner:** Devender

| # | Task | Input | Gate criteria |
|---|---|---|---|
| 14 | Gateway: 5 endpoints matching Contract v1.2 exactly | Gateway Build Instruction + Contract v1.2 | Response shapes match contract JSON examples |
| 15 | Gateway: role suppression (Admin: withdraw_cta absent, withdraw POST → 403) | Contract v1.2 §6 | OWNER and ADMIN responses differ as specified |
| 16 | Gateway: error code mapping (PS internal → gateway enum) | Contract v1.2 §4, §5 error tables | All error codes tested |
| 17 | Gateway: UPI defense gate (source=UPI → 422 UNSUPPORTED_SOURCE) | Contract v1.2 §5 | Blocked before reaching PS |
| 18 | Gateway: CSP isolation (csp_id in URL must match JWT) | Contract v1.2 §6 | Wrong-CSP token → 403 |
| 19 | Gateway: idempotency passthrough (X-Idempotency-Key as header) | Contract v1.2 §4, §5 | Duplicate → 200 + existing ID |
| 20 | RR: 4 new routes registered | PS v1.4 Addendum Step 1 | All routes resolve |
| 21 | PS §2C: 2 new approved callers added | PS v1.4 Addendum Step 2 | api-gateway and onboarding-svc accepted |

**4 verification items for Devender (send now):**

| # | Verify | How |
|---|---|---|
| V1 | Withdraw endpoint: X-Idempotency-Key as header + bank_account_reference in body | Compare curl against Contract v1.2 §4 |
| V2 | Deposit endpoint: source field required in body + X-Idempotency-Key header | Compare curl against Contract v1.2 §5 |
| V3 | UPI source → 422 UNSUPPORTED_SOURCE | `curl -d '{"amount":100,"source":"UPI"}' POST /deposit` |
| V4 | JWT auth + role suppression | Call summary with ADMIN token → verify withdraw_cta absent |

**Gateway exit gate — ALL must pass:**

| # | Gate |
|---|---|
| G9 | All 5 endpoints return expected shape |
| G10 | Role suppression works (Owner vs Admin) |
| G11 | All mapped error codes tested |
| G12 | Summary matches app needs without app-side decision logic |
| G13 | CSP isolation verified |

---

### Phase 1.3: App Integration

**Owner:** Frontend engineer

| # | Task | Input | Gate criteria |
|---|---|---|---|
| 22 | Swap mock data source → gateway URL | Gateway URL from Devender | All 6 screens render from real data |
| 23 | 5 smoke tests on phone | Real device on same WiFi | Summary, earnings, security, withdraw, deposit all work |
| 24 | Copy Agent delivers 76 Hindi keys | Copy Agent Instruction Step 3 + Visual Spec v1.3 | All 76 keys delivered with Hindi + English fallback |
| 25 | Frontend integrates Hindi keys | Copy key delivery | All placeholders replaced. Zero English fallback visible. |
| 26 | Verify Visual Spec v1.3 compliance (5 contradiction fixes) | Wallet Prototype Delta Check | UPI hidden, walletInsufficient, noBankRegistered, padding, chevron color |
| 27 | Verify offline withdrawal queue | Visual Spec v1.3 + Contract v1.2 §6 | 50% opacity + queued label. Same idempotency key on replay. |
| 28 | Verify date formatting | Contract v1.2 §6 | Hindi month names, Arabic numerals, cross-month ranges |
| 29 | Verify label rendering | Contract v1.2 §6 | entry_type → copy key. No hardcoded Hindi. No backend prose. |

**App exit gate — ALL must pass:**

| # | Gate |
|---|---|
| G14 | All 6 screens render correctly on real data |
| G15 | Hindi copy: no English fallbacks, no truncation on 280dp |
| G16 | Missing data → "—" (not blank, not ₹0) |
| G17 | Admin/Owner states render differently as specified |
| G18 | Offline queue replay works with same idempotency key |
| G19 | Manual refresh (pull + app-open) re-fetches summary |
| G20 | No hardcoded transaction labels outside string resources |

---

### Phase 1.4: QA Pack

**Owner:** Agent (API tests) + QA (manual) + Devender (event injection)

#### A. Core Happy Paths

| # | Scenario |
|---|---|
| QA-01 | Fresh CSP receives first earnings: recharge → CS → SETTLEMENT_LOCKED → PS → wallet shows balance |
| QA-02 | Owner sees wallet summary with positive available balance |
| QA-03 | Valid-day withdrawal request succeeds: 202 → request created → batch → COMPLETED |
| QA-04 | Wallet-to-security transfer succeeds → dual entries in both ledgers |
| QA-05 | Admin opens wallet → no withdraw CTA, balance visible |

#### B. Withdrawal Gate Tests

| # | Scenario |
|---|---|
| QA-06 | Non-P175 day → disabled CTA + 422 if forced |
| QA-07 | Daily cap exceeded |
| QA-08 | Zero balance |
| QA-09 | HOLD state |
| QA-10 | FROZEN state |
| QA-11 | SETTLING state |
| QA-12 | CLOSED state |
| QA-13 | Settlement in progress |
| QA-14 | No bank registered |
| QA-15 | Duplicate submit → 200 + existing request |

#### C. Settlement and Earnings Tests

| # | Scenario |
|---|---|
| QA-16 | SETTLEMENT_LOCKED credits wallet + badge = COMMITTED |
| QA-17 | Settlement correction appears in next cycle |
| QA-18 | FPV hold → posture changes through CS → PS → HOLD |
| QA-19 | FPV deduction appears in earnings |
| QA-20 | FPV release credit appears |
| QA-21 | Carry fee debit appears |
| QA-22 | Damage event → both ledgers debited |
| QA-23 | Device return credit in deposit ledger |

#### D. Add Money / Deposit Tests

| # | Scenario |
|---|---|
| QA-24 | Wallet deduction success → dual entries |
| QA-25 | UPI absent in UI |
| QA-26 | Forced UPI request → 422 UNSUPPORTED_SOURCE |
| QA-27 | HOLD blocks cross-ledger transfer |

#### E. Role and Security Tests

| # | Scenario |
|---|---|
| QA-28 | OWNER can see and use withdraw flow |
| QA-29 | ADMIN can view but not withdraw |
| QA-30 | Onboarding-svc can register bank |
| QA-31 | Unauthorized service cannot register bank |
| QA-32 | Wrong CSP token → 403 |

#### F. Failure / Resilience Tests

| # | Scenario |
|---|---|
| QA-33 | Bank rejection → balance restored |
| QA-34 | PGS timeout → auto-FAILED → balance restored |
| QA-35 | Duplicate event replay → no double credit |
| QA-36 | Out-of-order event → safely handled |
| QA-37 | Gateway down after app load → app shows stale gracefully |
| QA-38 | Manual refresh recovers stale data |

**Plus the full 55-test Integration Test Suite v1.0** (automated API tests covering all edge cases beyond QA pack).

**QA exit gate — ALL must pass:**

| # | Gate |
|---|---|
| G21 | All QA-01 through QA-38 pass |
| G22 | All 55 integration tests pass |
| G23 | No invariant violation observed |
| G24 | Logs and traces available for every request and event |
| G25 | Failure and replay paths tested at least once each |
| G26 | One full dry run: empty user → bank registration → first earnings → withdrawal request → completion |

---

### Phase 1.5: Pre-Production Readiness

**Owner:** Devender + You

#### Staging Personas

Create these before go-live:

| Persona | State | Bank | Balance | Purpose |
|---|---|---|---|---|
| `csp_happy_path` | ACTIVE | HDFC ****4521 | ₹10,000 | Normal owner |
| `csp_no_bank` | ACTIVE | None | ₹5,000 | NO_BANK_REGISTERED |
| `csp_zero` | ACTIVE | SBI ****1234 | ₹0 | ZERO_BALANCE |
| `csp_hold` | HOLD | Yes | ₹8,000 | Enforcement hold |
| `csp_frozen` | FROZEN | Yes | ₹8,000 | Quality freeze |
| `csp_settling` | SETTLING | Yes | ₹3,000 | Exit triggered |
| `csp_closed` | CLOSED | Yes | ₹0 | Fully settled |
| `csp_admin` | ACTIVE | Yes | ₹10,000 | Admin role |

#### Observability Dashboards

| Dashboard | Metrics |
|---|---|
| Summary endpoint | Success/failure rate, latency p50/p95/p99 |
| Withdraw | Request count, reject reasons breakdown, completion rate |
| Deposit | Transfer count, failure rate |
| Duplicate requests | Count per hour (should be near-zero) |
| Event ingestion | SETTLEMENT_LOCKED ingest count, COMP_POSTURE_CHANGED count |
| Bank registration | Success/failure count |
| Gateway | Role suppression events, error mapping counts, API error rates |
| App | Refresh rate, offline queue count, API errors |

#### Rollback Procedure

| Level | Action | When |
|---|---|---|
| **App rollback** | Revert to previous app version. Wallet screens still work with mock data. | App crash, render bugs |
| **Gateway rollback** | Disable wallet routes. App shows "service unavailable." | Gateway bugs, wrong role mapping |
| **Feature flag** | Hide wallet entry point in app navigation. Everything else works. | Any wallet-specific issue |
| **Withdraw kill switch** | Disable withdraw CTA globally (server returns reason_code = SERVICE_MAINTENANCE). | Reconciliation issue, bank integration problem |
| **Event consumer pause** | Pause PS event consumption. Wallet shows last-known state. | Event processing bug, duplicate credits |

#### War Game (Staging)

Run each scenario end-to-end on staging before live:

| # | Scenario | Duration |
|---|---|---|
| W1 | Full cycle: empty CSP → bank registration → first recharge → earnings → settlement → withdrawal → completion | 30 min |
| W2 | Failed withdrawal (PGS AUTO_FAIL mode) → balance restored | 10 min |
| W3 | HOLD/FREEZE posture change → CTA disabled → posture restored → CTA enabled | 10 min |
| W4 | Settlement correction after lock | 10 min |
| W5 | Wallet-to-security transfer | 5 min |
| W6 | No-bank case → CTA disabled | 5 min |
| W7 | Admin view → no withdraw CTA | 5 min |

**All 7 war game scenarios must pass before any live traffic.**

---

### Phase 1.6: Staged Rollout

| Stage | Scope | Duration | Exit criteria |
|---|---|---|---|
| **Stage 1: Internal** | Wiom staff only (5-10 users) | 3-5 days | Summary accurate. Role suppression works. Ledger correct. No crashes. No missing copy. |
| **Stage 2: Controlled cohort** | 20-50 selected CSPs with verified bank accounts | 1-2 weeks | Withdrawal success rate healthy. No balance mismatch. No duplicate credits. No role leakage. Daily QA sweep. Support channel open. |
| **Stage 3: Broader rollout** | All CSPs | Gradual | Only if Stage 2 metrics are clean for 7+ consecutive days. |

**Metrics that block Stage 2 → Stage 3:**
- Any unexplained balance mismatch
- Any duplicate settlement credit
- Any role leakage (Admin accessing withdraw)
- Withdrawal reject rate > 20% (excluding valid reasons)
- App crash rate > 1%

---

## MODULE 2: ASSURANCE STRIP

### Objective

CSP sees 4 chips at top of Home screen: Connections, Earnings, SLA, Exposure. Each shows one number from one service.

### Binding Artifacts (to produce)

| Artifact | Status |
|---|---|
| Assurance Strip API Contract | ❌ To produce (design session) |
| Home Visual Spec v2.3 §3 (strip layout) | ✅ LOCKED |
| CLS Build Spec v1.2 (needs §6B) | ✅ Spec ready, needs read endpoint |
| CS Build Spec v1.2 (needs §6B) | ✅ Spec ready, needs read endpoint |
| QS Build Spec | ❌ **Not written** (must write from Quality OS v1.9) |
| DAS Build Spec | ❌ **Not written** (must write from D&A OS v1.4) |

### Phased Delivery

| Phase | What ships | What's mocked |
|---|---|---|
| 2a | Connections chip (CLS) + Earnings chip (CS) | SLA + Exposure show "—" |
| 2b | SLA chip (QS) + Exposure chip (DAS) | Nothing mocked |

### Layer 1: Backend Truth

| # | Task | Pre-requisite |
|---|---|---|
| 1 | CLS: add §6B read endpoint | CLS Build Spec v1.2 (ready) |
| 2 | CS: add §6B read endpoint | CS Build Spec v1.2 (ready) |
| 3 | Write QS Build Spec from Quality OS v1.9 | Quality OS v1.9 LOCKED |
| 4 | Build QS service + §6B read endpoint | QS Build Spec |
| 5 | Write DAS Build Spec from D&A OS v1.4 | D&A OS v1.4 LOCKED |
| 6 | Build DAS service + §6B read endpoint | DAS Build Spec |

### Layer 2: Contract + Gateway

| # | Task |
|---|---|
| 7 | Design Assurance Strip API Contract (1 gateway endpoint, 4 service reads composed) |
| 8 | Gateway: add `GET /home/{csp_id}/assurance-strip` composition endpoint |
| 9 | Gateway: PL-04 cross-domain logic (degraded chip rendering when service unavailable) |

### Layer 3: App

| # | Task |
|---|---|
| 10 | Frontend: connect strip to gateway |
| 11 | Hindi copy for strip labels |

### Layer 4: Go-Live Gate

| # | Task |
|---|---|
| 12 | Integration tests: all 4 chips × 5 states (normal, zero, degraded, stale, error) = ~20 tests |
| 13 | Staging personas for strip |
| 14 | Observability: chip endpoint success/failure, degraded state counts |
| 15 | Staged rollout (same pattern as Wallet) |

### Estimated timeline: 3-4 weeks after Wallet ships

---

## MODULE 3: TASK FEED

### Objective

CSP opens Home → sees server-ordered task queue. Cards for installs, restores, renewals, NetBox, complaints. This is the core product surface.

### Binding Artifacts (to produce)

| Artifact | Status |
|---|---|
| TAS Service Definition | ❌ Needs design session |
| TAS Build Spec | ❌ After definition |
| Task Feed API Contract | ❌ After TAS definition |
| Home Visual Spec v2.3 §5-§6 (card + batch layout) | ✅ LOCKED |
| Home UX Addendum v1.1 (batch peek, completion animation, etc.) | ✅ Approved |

### Critical architectural decision first

TAS must be designed before anything can be built. This requires a dedicated session covering:
- What events TAS consumes (from 10 OSes)
- What TAS computes (queue ordering, priority levels L0-L6)
- What TAS serves (ordered card feed per CSP)
- TAS state model (does it store tasks or compute on read?)
- TAS event consumption map

### Phased delivery (recommended)

| Phase | Task types live | What's injected |
|---|---|---|
| 3a | Install tasks (from CLS events) | All other types injected |
| 3b | + Restore tasks (from QS/ES/CIS events) | Remaining injected |
| 3c | + Renewal + NetBox + Complaints (from CAEO/ACS/SRS) | Nothing injected |

### Upstream services TAS consumes from

| Source | Build spec ready? | Service running? |
|---|---|---|
| CLS | ✅ v1.2 | ❌ Not running standalone (separate from CS) |
| QS | ❌ Needs writing | ❌ Not built |
| ES | ❌ Needs writing | ❌ Not built |
| CIS | ❌ Needs writing | ❌ Not built |
| ACS | ❌ Needs writing | ❌ Not built |
| SRS | ❌ Needs writing | ❌ Not built |
| CAEO | ❌ Needs writing | ❌ Not built |
| CCS | ❌ Needs writing | ❌ Not built |
| DAS | ❌ Needs writing | ❌ Not built |

**TAS doesn't need all services running.** Same Wallet pattern — inject events, build TAS, upstream services come online later.

### Estimated timeline: 4-6 weeks after Assurance Strip ships

---

## MODULE 4: TASK DRILLDOWN

### Objective

CSP taps task card → drilldown opens → full detail → CSP acts. Two types: Task drilldown (actionable) and Chip drilldown (read-only).

### Binding Artifacts (to produce)

| Artifact | Status |
|---|---|
| Drilldown Visual Spec | ❌ UX Agent Step 2 instruction sent, awaiting delivery |
| Drilldown API Contract | ❌ After spec approved |
| UI Agent Instruction for Drilldown | ❌ After spec |
| Copy Agent Instruction for Drilldown | ❌ After spec |

### Depends on: Module 3 (TAS serves task detail)

### Estimated timeline: 2-3 weeks after Module 3 ships

---

## MODULE 5: NAVIGATION + MENU

### Objective

App shell complete: bottom nav, drawer/menu, routing between Home/Wallet/Menu. Basic profile and settings.

### Binding Artifacts (to produce)

| Artifact | Status |
|---|---|
| Menu Visual Spec | ❌ UX Agent Step 4 (after Step 2) |
| Action Sheet Spec | ❌ UX Agent Step 5 (after Step 4) |
| Profile API Contract | ❌ After menu spec |

### Can run parallel to Module 3/4 (frontend + UX work, low backend dependency)

### Estimated timeline: 2-3 weeks

---

## MODULE 6: PRODUCTION HARDENING

### Objective

Replace all mocks with real services. Real money moves. Real push notifications. Zero stubs.

### What gets replaced

| Mock / Stub | Replaced with | Priority | Effort |
|---|---|---|---|
| PGS stub (AUTO_SUCCESS) | Real PGS with Razorpay/bank adapter | **HIGH** | 3-4 weeks |
| Notification mock (no push) | Real Notification Service | **HIGH** | 2-3 weeks |
| ES events injected | Real ES service | **MEDIUM** | 2-3 weeks |
| ACS events injected | Real ACS service | **MEDIUM** | 2-3 weeks |
| SRS events injected | Real SRS service | **MEDIUM** | 2 weeks |
| CIS events injected | Real CIS service | **LOW** | 1-2 weeks |
| XS events injected | Real XS service | **LOW** | 1-2 weeks |
| UPI hidden | UPI live via PGS collection | **MEDIUM** | 1-2 weeks |

### Build specs needed (6)

| Service | Write from | Priority |
|---|---|---|
| ES | Enforcement OS v1.6 LOCKED | Medium |
| ACS | Asset Custody OS v1.5 LOCKED | Medium |
| SRS | Support & Resolution OS v1.1 LOCKED | Medium |
| CIS | Capability Intervention OS v1.1 LOCKED | Low |
| XS | Exit OS v1.7 LOCKED | Low |
| ONB | No OS (onboarding flow) | Medium |

### Estimated timeline: 6-8 weeks (parallel with Modules 3-5 where possible)

---

## Build Spec Gap Analysis

| Service | OS doc | Build spec | Needed for module |
|---|---|---|---|
| PS | Payment OS v1.6+ | ✅ v1.3 + v1.4 | Module 1 ✅ |
| CS | Compensation OS v1.9 | ✅ v1.2 | Module 1 ✅ |
| CLS | CL OS v1.2 | ✅ v1.2 | Module 2 |
| **QS** | Quality OS v1.9 | ❌ **Not written** | **Module 2** |
| **DAS** | D&A OS v1.4 | ❌ **Not written** | **Module 2** |
| **TAS** | No OS | ❌ **Not written** | **Module 3** |
| ES | Enforcement OS v1.6 | ❌ Not written | Module 6 |
| ACS | Asset Custody OS v1.5 | ❌ Not written | Module 6 |
| SRS | Support & Resolution OS v1.1 | ❌ Not written | Module 3 (or inject) |
| CIS | Capability Intervention OS v1.1 | ❌ Not written | Module 6 |
| XS | Exit OS v1.7 | ❌ Not written | Module 6 |
| CAEO | Customer Access Entitlement OS v1.0 | ❌ Not written | Module 3 (or inject) |
| CCS | Capacity & Coverage OS v1.2 | ❌ Not written | Module 3 (or inject) |
| ONB | No OS | ❌ Not written | Module 6 |
| PGS | No OS (infra) | ✅ Contract v1.0 | Stub running |
| Notification | No OS (infra) | ❌ Not written | Module 6 |

**Minimum specs needed before each module:**
- Module 2: QS + DAS build specs (or ship 2 chips first, write specs during)
- Module 3: TAS definition + TAS Build Spec (minimum). All others injectable.
- Module 6: ES, ACS, SRS, CIS, XS build specs

---

## API Contracts to Produce

| # | Contract | Module | Status |
|---|---|---|---|
| 1 | Wallet Gateway API Contract | Module 1 | ✅ v1.2 LOCKED |
| 2 | Assurance Strip API Contract | Module 2 | ❌ Design session |
| 3 | Task Feed API Contract | Module 3 | ❌ After TAS design |
| 4 | Drilldown API Contract | Module 4 | ❌ After drilldown spec |
| 5 | Menu / Profile API Contract | Module 5 | ❌ After menu spec |

---

## Test Suites to Produce

| # | Suite | Module | Tests (est.) | Status |
|---|---|---|---|---|
| 1 | Wallet Integration Suite | Module 1 | 55 (API) + 38 (QA pack) | ✅ Written |
| 2 | Assurance Strip Suite | Module 2 | ~20 | ❌ To write |
| 3 | Task Feed Suite | Module 3 | ~40 | ❌ To write |
| 4 | Drilldown Suite | Module 4 | ~25 | ❌ To write |
| 5 | End-to-End Smoke Suite | All modules | ~15 | ❌ To write |
| 6 | Production Readiness Suite | Module 6 | ~30 | ❌ To write |

---

## Module Template (Reuse for Every Module)

```
1. Freeze module objective (one sentence)
2. Freeze binding artifacts + versions
3. Build backend truth layer
   - Service(s) running
   - Events consumed/emitted
   - Invariants passing
   - Test harness for mocked dependencies
4. Build contract + gateway layer
   - Read endpoints
   - Gateway routes
   - Role suppression
   - Error mapping
5. Build app layer
   - Mock first
   - Real data integration
   - Copy integration
   - Offline handling
   - Role surfaces
6. Run QA pack
   - Happy paths
   - Error paths
   - Role/security tests
   - Resilience tests
7. Pre-production readiness
   - Staging personas
   - Observability dashboards
   - Rollback procedure
   - War game
8. Staged rollout
   - Internal → cohort → broader
   - Gate metrics between stages
```

---

## Mandatory Checklist (Every Module)

| # | Item |
|---|---|
| 1 | Service owner identified |
| 2 | Consumed events listed |
| 3 | Emitted events listed |
| 4 | Read endpoints per Read API Standard |
| 5 | Gateway routes registered in RR |
| 6 | Role suppression rules defined |
| 7 | App surfaces defined |
| 8 | Offline behavior defined |
| 9 | Copy keys delivered + integrated |
| 10 | Observability dashboards live |
| 11 | Rollback procedure documented |
| 12 | Staging personas created |
| 13 | QA scenario pack written + passed |
| 14 | War game completed |
| 15 | Go-live gate passed |

---

## Immediate Next 10 Actions

| # | Action | Owner | Deadline |
|---|---|---|---|
| 1 | Freeze Wallet as Module 1 reference module (this document) | You | Today |
| 2 | Send Devender 4 verification items (V1-V4) | You | Today |
| 3 | Mukul: merge PS v1.4 addendum (RR + §2C + §6B + bank table + SECURITY_PAID) | Mukul | This week |
| 4 | Devender: build deliberate mock event injectors (not ad hoc DB writes) | Devender | This week |
| 5 | Devender: build PGS stub (scenario-configurable, 5 modes) | Devender | This week |
| 6 | Copy Agent: deliver 76 Hindi keys | Copy Agent | This week |
| 7 | Frontend: run 5 wallet smoke tests on real device | Frontend | After V1-V4 confirmed |
| 8 | Run 55 integration tests + 38 QA pack scenarios | Agent + QA + Devender | Next week |
| 9 | Set up staging personas + observability dashboards | Devender | Next week |
| 10 | Run war game (7 scenarios) on staging | All | Before any live traffic |

**After action 10 passes → Wallet goes to Stage 1 (internal users). Module 1 is live. Module 2 design starts.**

---

## Master Timeline (gate-driven, not calendar-driven)

```
Wallet: NOW → testing → QA pack → pre-production → staged rollout → LIVE
  ↓ (design work starts during Wallet QA)
Assurance Strip: design → backend → gateway → app → QA → LIVE
  ↓
Task Feed: TAS design → TAS build → gateway → app → QA → LIVE
  ↓
Drilldown: spec → backend → gateway → app → QA → LIVE
  ↓
Navigation: spec → build → QA → LIVE
  ↓
Production Hardening: real services → real PGS → real push → FULL GO-LIVE
```

**Directional estimate: 12-16 weeks to full go-live.** But gates decide pace, not calendar.

---

*CSP App Go-Live Operating Plan v1.0 | March 25, 2026 | Consultant approved framework + implementation specifics*
