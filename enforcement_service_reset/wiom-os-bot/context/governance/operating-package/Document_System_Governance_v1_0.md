# Wiom CSP App — Document System & Governance v1.0

**Date:** March 25, 2026
**Owner:** Satyam (Founder/CEO)
**Purpose:** Single source of truth for what documents exist, which versions are active, who can change what, and how documents relate to each other.

---

## §1. Document System Architecture

```
Tier 0: CONSTITUTIONAL (never changes without founder + consultant sign-off)
  └── Operating System docs (9 locked OSes)
  └── Architecture docs (ESR, RA, Engineering Scaffold)
  └── Platform Truths

Tier 1: SYSTEM DESIGN (changes with founder approval)
  └── Templates (Module Design, Test Strategy, Build Spec)
  └── Operating Models (Go-Live, Testing, Frontend Performance)
  └── Standards (Read API, PGS Contract)

Tier 2: MODULE ARTIFACTS (changes with module-level review)
  └── Module Designs (Wallet, NetBox, Strip, Task Feed)
  └── Visual Specs
  └── Gateway API Contracts
  └── Build Instructions
  └── Test Suites

Tier 3: EXECUTION (changes with engineering review)
  └── Copy keys
  └── Fixtures
  └── Integration test results
  └── QA sign-offs
```

**Rule:** Higher tier documents govern lower tiers. A Tier 2 artifact cannot contradict a Tier 0 OS doc. If they conflict, the OS doc wins and the artifact must be corrected.

---

## §2. Active Document Registry

### Tier 0: Constitutional (LOCKED — amendment only)

#### 9 Locked Operating Systems

| # | Document | Version | Status | Governs |
|---|---|---|---|---|
| 1 | Connection Lifecycle OS | v1.2 | LOCKED | CLS service, connection states, recharge model |
| 2 | Compensation OS | v1.9 | LOCKED | CS service, entitlement, settlement, posture |
| 3 | Quality OS | v1.9 | LOCKED | QS service, SLA, 4 domain evaluation |
| 4 | Demand & Allocation OS | v1.4 | LOCKED | DAS service, routing, exposure bands |
| 5 | Enforcement OS | v1.6 | LOCKED | ES service, posture escalation |
| 6 | Exit OS | v1.7 | LOCKED | XS service, exit lifecycle |
| 7 | Payment & Settlement OS | v1.6 | LOCKED | PS service, wallet, withdrawal, settlement |
| 8 | Asset Custody OS | v1.5 | LOCKED | ACS service, device custody, carry fee |
| 9 | Capability Intervention OS | v1.1 | LOCKED | CIS service, capability tasks |
| 10 | Customer Access Entitlement OS | v1.0 | LOCKED | CAEO, renewal, entitlement |
| 11 | Support & Resolution OS | v1.1 | LOCKED | SRS service, complaints |
| 12 | Capacity & Coverage OS | v1.2 | LOCKED | CCS, topology, calibration |

#### Architecture Documents

| Document | Version | Status |
|---|---|---|
| Event Schema Registry (ESR) | v2.7 | LOCKED |
| Route Architecture (RA) | v2.7 | LOCKED |
| Engineering Scaffold | v2.7 | LOCKED |
| Platform Truths | v1.0 | LOCKED (11 behavioral guarantees) |
| Binding Decisions Document | v2.4 | FINAL |

#### App Constitutional

| Document | Version | Status |
|---|---|---|
| CSP App Constitution | v2.1 | LOCKED |

---

### Tier 1: System Design (Active — versioned)

#### Templates

| Document | Active version | Status | Supersedes |
|---|---|---|---|
| **Module Design Template** | **v1.2** | LOCKED | v1.0, v1.1 |
| **Module Test Strategy Template** | **v1.0** | LOCKED | — |
| **Service Build Spec Template** | **v2.4** | LOCKED | v2.3 |

#### Operating Models

| Document | Active version | Status | Supersedes |
|---|---|---|---|
| **Go-Live Operating Plan** | **v1.0** | ACTIVE | CSP_App_Go_Live_Plan_v1_0 (earlier draft) |
| **Testing Operating Model** | **v1.3** | ACTIVE | v1.0, v1.1, v1.2 |
| **Frontend Performance Rules** | **v1.1** | ACTIVE | v1.0 |

#### Standards

| Document | Active version | Status |
|---|---|---|
| **Read API Standard** | **v1.0** | APPROVED (tech head) |
| **PGS API Contract** | **v1.0** | ACTIVE |
| **Payment Integration Instructions** | **v1.0** | ACTIVE (Juspay + RazorpayX) |

---

### Tier 2: Module Artifacts (Active per module)

#### Module 1: Wallet

| Document | Active version | Status | Supersedes |
|---|---|---|---|
| Wallet Visual Spec | **v1.3** | LOCKED | v1.0, v1.1, v1.2 |
| Wallet Gateway API Contract | **v1.2** | LOCKED | v1.0, v1.1 |
| PS Build Spec | **v1.3 + v1.4 addendum** | ACTIVE | — |
| CS Build Spec | **v1.2** | ACTIVE | — |
| CLS Build Spec | **v1.2** | ACTIVE | — |
| Wallet Integration Test Suite | **v1.0** | ACTIVE (55 tests) | — |
| Wallet QA Pack | **v1.0** | In Go-Live Plan (38 scenarios) | — |
| Wallet Gateway Build Instruction | **v1.0** | SENT to Devender | — |
| Home Screen Visual Spec | **v2.3** | LOCKED | v2.0, v2.1, v2.2 |
| Home Screen UX Addendum | **v1.1** | APPROVED | v1.0 |

#### Module 2: NetBox

| Document | Active version | Status | Supersedes |
|---|---|---|---|
| NetBox Module Design | **v1.1** | LOCKED (template v1.2) | v1.0 |
| NetBox Visual Spec | **v1.2** | LOCKED (from UX agent) | — |
| NetBox Gateway API Contract | **v1.0** | ACTIVE | — |
| UX Agent Brief (NetBox) | **v1.0** | SENT (patched for v1.2) | — |
| ACS Build Spec | Built | ACS service running | — |
| NetBox Integration Tests | — | ❌ Not written | — |

#### Module 3: Assurance Strip

| Document | Active version | Status | Supersedes |
|---|---|---|---|
| Assurance Strip Module Design | **v1.1** | FOR REVIEW (5 fixes applied) | v1.0 |
| Strip Visual Spec | — | ❌ Not started | — |
| Strip API Contract | — | ❌ Not started | — |
| QS Build Spec | — | ❌ Not written (from QS OS v1.9) | — |
| DAS Build Spec | — | ❌ Not written (from DAS OS v1.4) | — |

#### Module 4: Task Feed — NOT STARTED

#### Module 5: Navigation — NOT STARTED (may not be a module per template §0 test)

#### Module 6: Production Hardening — NOT STARTED

---

### Tier 3: Execution Artifacts

| Document | Type | Module | Status |
|---|---|---|---|
| Copy Agent Instruction (Wallet) | Copy keys | Wallet | SENT (76 keys) |
| Copy Agent Instruction (NetBox) | Copy keys | NetBox | PENDING (73 keys — spec delivered) |
| Staging Personas | Test data | All | ❌ Not created |
| Canonical Fixtures | Test data | All | ❌ Not created |
| Regression Packs | Test data | All | ❌ After modules ship |

---

## §3. Superseded Documents (DO NOT BUILD FROM)

**These documents are archived. Engineers must not reference them.**

| Document | Replaced by | Why superseded |
|---|---|---|
| Module Design Template v1.0 | v1.2 | Missing user reality anchor, behavior lens, connection test |
| Module Design Template v1.1 | v1.2 | Missing user reality anchor |
| Testing Operating Model v1.0 | v1.3 | Missing truth layers, regression, fixtures, performance |
| Testing Operating Model v1.1 | v1.3 | Missing consultant framework |
| Testing Operating Model v1.2 | v1.3 | Missing regression, fixtures, performance |
| Frontend Performance Rules v1.0 | v1.1 | Missing freshness classes, request dedup, cache invalidation |
| Wallet Gateway API Contract v1.0 | v1.2 | Pre-read-API-standard, missing PS §6B endpoints |
| Wallet Gateway API Contract v1.1 | v1.2 | Intermediate — UPI gate not finalized |
| Wallet Visual Spec v1.0 | v1.3 | UPI visible, missing states |
| Wallet Visual Spec v1.1 | v1.3 | Missing no-bank, wallet-insufficient |
| Wallet Visual Spec v1.2 | v1.3 | UPI hidden but copy keys incomplete |
| CSP App Constitution v2.0 | v2.1 | Minor update |
| Home Screen Visual Spec v2.0, v2.1, v2.2 | v2.3 | Iterative consultant corrections |
| Assurance Strip Design v1.0 | v1.1 | Missing: tightened objective, chip types, projection owner, drilldown bounds |
| NetBox Module Design v1.0 | v1.1 | Missing: §0A/B/C user reality, ordering separation, recovery payout deferred |
| Wallet Build Sequence v1.1 | Go-Live Operating Plan v1.0 | Build sequence absorbed into plan |
| CSP App Go-Live Plan v1.0 | Go-Live Operating Plan v1.0 | Earlier draft, replaced by consultant-reviewed plan |
| Service Build Spec Template v2.3 | v2.4 | Updated |
| Engineering Scaffold v2.6 | v2.7 | Updated |

**Rule:** If an engineer references a superseded document in a PR, the PR is rejected.

---

## §4. Version Control Rules

### 4.1 Version numbering

```
v{major}.{minor}

major bump:  structural change (new sections, removed sections, changed model)
minor bump:  precision edits (tightened wording, fixed fields, added examples)
```

### 4.2 Lock status

| Status | Meaning | Who can change |
|---|---|---|
| **LOCKED** | Canonical. Amendment only. No rewrites. | Founder + consultant approval required |
| **ACTIVE** | Current working version. Can be updated. | Owner + reviewer approval |
| **FOR REVIEW** | Draft awaiting consultant/founder sign-off | Author (no external use until approved) |
| **SENT** | Delivered to agent/engineer. Execution in progress. | Author (corrections via patch, not rewrite) |
| **SUPERSEDED** | Replaced by newer version. Do not use. | Nobody — archived |

### 4.3 Amendment rules (for LOCKED documents)

LOCKED documents (OS docs, Architecture, Constitution) cannot be rewritten. They can only be amended.

| Rule | Detail |
|---|---|
| Amendment = additive | New section, new invariant, new parameter. Never delete existing. |
| Amendment requires founder approval | Consultant reviews before lock |
| Amendment document | Separate file: `{DocName}_v{X}_Amendment.md` |
| Cross-references | All dependent documents must be updated when amendment applies |
| Version bump | OS amendments bump minor version. Structural changes bump major. |

### 4.4 Cross-reference rules

When any document changes:

```
1. Identify all documents that reference the changed document
2. Verify cross-references still hold
3. Update dependent documents if affected
4. Log the change in the amendment or version notes
```

**Example:** PS Build Spec v1.4 addendum added §6B read endpoints → Wallet Gateway API Contract v1.2 updated to reference PS §6B → Integration Test Suite verified against new endpoints.

### 4.5 Binding artifact rule

Every frontend PR must declare the exact versions of binding artifacts it builds from:

| Artifact type | Example |
|---|---|
| Gateway API Contract | NetBox Gateway API Contract v1.0 |
| Visual Spec | NetBox Visual Spec v1.2 |
| Copy Key Registry | 73 keys from Visual Spec v1.2 §10 |
| Design Tokens | Home Screen Visual Spec v2.3 §1 |

If a binding artifact version doesn't match the PR's declared version → PR is rejected.

---

## §5. Document Relationships (How They Connect)

```
OS (Tier 0)
  ↓ governs
Module Design Template (Tier 1)
  ↓ filled per module as
Module Design (Tier 2)
  ↓ derives
Visual Spec + API Contract + Build Spec (Tier 2)
  ↓ tested by
Test Strategy Template (Tier 1) → filled as Module Test Pack (Tier 2)
  ↓ executed per
Testing Operating Model (Tier 1)
  ↓ shipped per
Go-Live Operating Plan (Tier 1)
```

### Per-module document chain

```
For each module:

OS doc(s) [Tier 0]
  → Module Design (filled template v1.2) [Tier 2]
    → UX Agent Brief [Tier 2]
      → Visual Spec [Tier 2]
    → Build Spec (from Service Build Spec Template v2.4) [Tier 2]
      → Service built
    → Gateway API Contract [Tier 2]
      → Gateway built
    → Module Test Pack (from Test Strategy Template v1.0) [Tier 2]
      → Canonical Fixtures [Tier 3]
      → Integration Tests [Tier 3]
      → QA Sign-off [Tier 3]
      → Field Test Results [Tier 3]
    → Copy Keys [Tier 3]
    → Regression Pack [Tier 3]
```

### Cross-module dependencies

| Module | Depends on (artifacts from other modules) |
|---|---|
| Wallet | None (first module) |
| NetBox | Wallet (deep-link for deposit payment — Wallet v1.1 enhancement) |
| Assurance Strip | CLS §6B (Wallet/NetBox pattern), CS §6B, QS service, DAS service |
| Task Feed | TAS service (new), events from all OSes |
| Production Hardening | Real PGS (Juspay/RazorpayX), Notification Service, ES, ACS, SRS, CIS, XS |

---

## §6. Document Ownership

| Tier | Owner | Reviewer | Approver |
|---|---|---|---|
| **Tier 0: OS docs** | Satyam | Consultant | Satyam + Consultant joint |
| **Tier 0: Architecture** | Satyam + Tech head | Consultant | Satyam |
| **Tier 1: Templates** | Satyam | Consultant | Satyam |
| **Tier 1: Operating models** | Satyam | Consultant | Satyam |
| **Tier 2: Module designs** | Satyam | Consultant | Satyam |
| **Tier 2: Visual specs** | UX Agent | Consultant + Satyam | Satyam |
| **Tier 2: API contracts** | Satyam + Claude | Consultant | Satyam |
| **Tier 2: Build specs** | Satyam + Claude | Tech head | Satyam |
| **Tier 2: Test suites** | Product (scenarios) + Devender (integration) | Satyam | Satyam |
| **Tier 3: Execution** | Engineering | PR review | Engineering lead |

---

## §7. Change Protocol

### For Tier 0 (OS / Architecture / Constitution)

```
1. Identify what needs to change and why
2. Draft amendment (never rewrite original)
3. Consultant reviews amendment
4. Founder approves
5. Amendment published as separate file
6. All dependent documents updated
7. Superseded references removed from active use
```

### For Tier 1 (Templates / Operating Models / Standards)

```
1. Identify what needs to change
2. Draft new version (bump minor or major)
3. Consultant reviews
4. Founder approves
5. New version replaces old in registry
6. Old version added to §3 superseded list
7. Dependent Tier 2 docs reviewed for impact
```

### For Tier 2 (Module Artifacts)

```
1. Identify change (usually from consultant review or integration finding)
2. Apply edits to existing file (minor) or create new version (major)
3. Module-level review (founder or tech head)
4. Update binding artifact versions in dependent docs
5. If API contract changes → fixtures must update → integration tests re-run
```

### For Tier 3 (Execution)

```
1. Engineering makes change
2. PR review
3. Merge
4. Regression runs
```

---

## §8. Module Lifecycle Checklist

For every module, track these artifacts:

```
MODULE: ___________

TIER 2 ARTIFACTS:
  ☐ Module Design (Template v1.2 filled)        Version: ___
  ☐ UX Agent Brief                              Version: ___
  ☐ Visual Spec                                  Version: ___
  ☐ Gateway API Contract                         Version: ___
  ☐ Build Spec (service)                         Version: ___
  ☐ Module Test Pack (Template v1.0 filled)      Version: ___

TIER 3 ARTIFACTS:
  ☐ Copy Keys delivered                          Count: ___
  ☐ Canonical Fixtures created                   Count: ___
  ☐ Integration Test Suite                       Scenarios: ___
  ☐ QA Sign-off                                  Date: ___
  ☐ Field Test Results                           Date: ___
  ☐ Regression Pack created                      Scenarios: ___

GATES:
  ☐ G1 Truth Gate passed
  ☐ G2 Architecture Gate passed
  ☐ G3 Integration Gate passed
  ☐ G4 User Gate passed
  ☐ Production dashboards configured
  ☐ Rollback procedure documented
  ☐ War game completed
  
STATUS: ☐ Design / ☐ Build / ☐ Testing / ☐ Field Test / ☐ Staged Rollout / ☐ LIVE
```

### Current module status

| Module | Design | Visual Spec | API Contract | Build Spec | Service | Test Pack | Status |
|---|---|---|---|---|---|---|---|
| **Wallet** | ✅ (implicit) | ✅ v1.3 | ✅ v1.2 | ✅ PS v1.3+v1.4, CS v1.2 | ✅ Running | ✅ 55+38 | Testing |
| **NetBox** | ✅ v1.1 | ✅ v1.2 | ✅ v1.0 | ✅ ACS built | ✅ Running | ❌ | Build |
| **Strip** | ⏳ v1.1 (for review) | ❌ | ❌ | ❌ QS+DAS needed | ❌ | ❌ | Design |
| **Task Feed** | ❌ | ❌ | ❌ | ❌ TAS needed | ❌ | ❌ | Not started |
| **Nav/Menu** | ❌ | ❌ | ❌ | N/A | N/A | ❌ | Not started |
| **Prod Hardening** | ❌ | N/A | N/A | ❌ 6 specs needed | ❌ | ❌ | Not started |

---

## §9. The Five Governance Documents

These five documents together form the complete operating system for building and shipping the CSP app. They are the only Tier 1 documents that govern execution.

| # | Document | Active version | Purpose | Used when |
|---|---|---|---|---|
| 1 | **Module Design Template** | **v1.2** | Defines what a module IS (state + action + consequence) | Before any design work |
| 2 | **Module Test Strategy Template** | **v1.0** | Defines what TRUTH to test per module | Before writing test cases |
| 3 | **Testing Operating Model** | **v1.3** | Defines WHO runs WHEN, what BLOCKS, fixtures, regression | During and after testing |
| 4 | **Go-Live Operating Plan** | **v1.0** | Defines how to SHIP (4 layers, staged rollout, gates) | When module is ready to ship |
| 5 | **Frontend Performance Rules** | **v1.1** | Defines how to keep it FAST (cache, refresh, payloads) | During frontend build |

**Relationship:**

```
Template v1.2  →  defines the module
Test Strategy  →  defines what to prove
Testing Model  →  defines how to prove it
Go-Live Plan   →  defines how to ship
Perf Rules     →  defines how to keep it fast
```

**Every module passes through all five.** No shortcuts. No skipping.

---

## §10. Quick Reference — "Which Document Do I Read?"

| I need to... | Read this |
|---|---|
| Understand what a module should be | Module Design Template v1.2 |
| See a module's locked design | Module Design for that module (Tier 2) |
| Know what screens look like | Visual Spec for that module (Tier 2) |
| Know what API returns | Gateway API Contract for that module (Tier 2) |
| Know how to build a service | Service Build Spec Template v2.4 + specific build spec |
| Know how to test | Module Test Strategy Template v1.0 + Testing Operating Model v1.3 |
| Know how to ship | Go-Live Operating Plan v1.0 |
| Know how to keep app fast | Frontend Performance Rules v1.1 |
| Know what OS governs a module | Module Design §2 (lists primary/secondary OS) |
| Know what's superseded | This document §3 |
| Know current module status | This document §8 |
| Know what Hindi keys exist | Visual Spec §10 (Hindi Label Keys) |
| Know what events a service emits | OS doc §7 (Interface Contract) or ESR v2.7 |
| Know Razorpay/Juspay integration | Payment Integration Instructions v1.0 |

---

## §11. Rules (Non-Negotiable)

| # | Rule |
|---|---|
| 1 | **Higher tier governs lower tier.** OS doc wins over module design. Module design wins over visual spec. Always. |
| 2 | **LOCKED means amendment only.** Never rewrite a locked document. Publish amendment separately. |
| 3 | **Superseded means dead.** Never build from a superseded document. If referenced in a PR → reject PR. |
| 4 | **Version bump on every edit.** Every change bumps the version. No silent edits. |
| 5 | **Cross-references updated on change.** When a document changes, all documents referencing it must be verified. |
| 6 | **Binding artifacts declared per PR.** Frontend PRs declare exact versions of API contract, visual spec, copy keys, design tokens. |
| 7 | **One active version per document.** There is never ambiguity about which version is current. This registry is the source of truth. |
| 8 | **Templates are filled, not modified.** Module Design Template is filled for each module. The template itself doesn't change per module. |
| 9 | **Agents expand, they don't define.** Agents generate scenarios, fixtures, edge cases from human-defined truth. Agents never define OS truth, module objectives, or test pass criteria. |
| 10 | **Testing validates truth, not implementation.** Test cases verify system behavior matches OS truth. Not that code runs. |

---

*Wiom CSP App — Document System & Governance v1.0 | March 25, 2026*
