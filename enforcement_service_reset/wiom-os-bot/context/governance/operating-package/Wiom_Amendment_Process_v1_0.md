# Wiom System Amendment Process v1.0

**Date:** March 25, 2026
**From:** Satyam (SD)
**Status:** BINDING — applies to all changes to the Wiom system, pre-build and post-build.

---

## Purpose

This document defines how any change enters the Wiom system — from bug discovery to feature request to rule change — without breaking the governance chain. The authority chain is:

```
OS (behavior truth)
  → RA (architecture truth)
    → SPR (parameter truth)
    → ESR (event truth)
    → RR (routing truth)
      → Scaffold (deployment truth)
        → Build Spec + CEF (service contract)
          → CLAUDE.md (codegen discipline)
            → Code
              → Tests
```

**For Type 3 (Design Gap) changes, the full chain must be followed — no layer skipped.** For other change types, only the affected layers are updated as defined in §2. The chain above defines the authority order — upstream always wins a contradiction regardless of change type.

---

## Change Classification

Every change to the Wiom system falls into exactly one of these 5 types. The type determines the process.

### Type 1: CODE_BUG

**Definition:** Spec defines behavior X. Code does Y. Code is wrong.

**Example:** Spec says "balance must decrease on successful withdrawal." Code doesn't update balance because the mutation is outside the transaction boundary.

**Who can identify:** Engineer, QA, production monitoring, CSP report.

**Who fixes:** Engineer (Devender).

**Documents changed:** None. Spec is already correct.

**Process:**
```
Engineer identifies code ≠ spec
  → Points to exact spec section (§ and clause)
  → Fixes code to match spec
  → PR with spec reference in description
  → Adit conformance-checks fix against spec
  → Mukul runs relevant test cases
  → Deploy
```

**Gate:** Engineer must cite the spec section. If they cannot point to a spec clause that defines the correct behavior, it is NOT a code bug — reclassify as Type 2 or Type 3.

---

### Type 2: SPEC_GAP

**Definition:** OS defines behavior. Build spec missed translating it. Code is wrong because spec is incomplete.

**Example:** OS says "every handler must reject events for entities in terminal state with LOG_SETTLED_CSP_SKIP." Spec's handler table omitted the terminal state guard for one handler. Code has no terminal state check.

**Who can identify:** Engineer, QA, consultant review, conformance audit.

**Who fixes:** Mukul (SD1) fixes spec. Devender fixes code.

**Documents changed:** Build spec only. OS, SPR, ESR, RR, RA, Scaffold are already correct.

**Process:**
```
Gap identified: OS says X, spec doesn't translate it
  → Mukul verifies OS clause exists and is authoritative
  → Mukul amends build spec (add missing handler/guard/field)
  → Mukul bumps spec version
  → Adit cross-reviews spec change against OS
  → Devender fixes code to match updated spec
  → PR with spec reference
  → Adit conformance-checks code against updated spec
  → Mukul runs relevant test cases
  → Deploy
```

**Gate:** Mukul must cite the OS clause. If the behavior isn't in the OS either, it is NOT a spec gap — reclassify as Type 3.

---

### Type 3: DESIGN_GAP

**Definition:** Behavior not defined in any document. New rule, new payout, new event, new state, new parameter needed.

**Example:** ₹50 CSP pickup fee — promised to CSPs, not in any OS, not in any spec.

**Who can identify:** Anyone — product, engineering, QA, CSP feedback, business operations.

**Who fixes:** Satyam decides. Full amendment chain runs.

**Documents changed:** Potentially all — OS, SPR, ESR, RR, RA, Scaffold, Build Spec, Code, Tests.

**Process:** See §1 below (Full Amendment Chain).

**Gate:** Satyam must approve the behavior before any document changes. No engineer, SD, or consultant may define new OS-level behavior without SD sign-off.

---

### Type 4: PARAMETER_CHANGE

**Definition:** Existing parameterized behavior. Only the value changes. No new rule, no new logic.

**Example:** Carry fee rate changes from ₹2/day to ₹3/day. The rule exists (C04). Only the value changes.

**Who can identify:** Product, operations, business decision.

**Who fixes:** Depends on parameter tier.

**Documents changed:** SPR only (value update). No OS, no spec, no code change — the code already reads from parameter store.

**Process:**
```
Tier 1 (Constitutional): Satyam approves → OS amendment required to change the value
Tier 2 (Calibration):    Satyam approves → SPR value update → parameter store update → live
Tier 3 (Operational):    Mukul can update → SPR value update → parameter store update → live
```

**Gate:** Constitutional parameters (Tier 1) require OS amendment even for value changes. Calibration parameters require Satyam approval. Operational parameters can be tuned by SD1.

**Code impact:** Zero — if the code was built correctly per CLAUDE.md, it reads parameter values from the parameter store at runtime. No redeploy needed for value changes.

---

### Type 5: HOTFIX

**Definition:** Production-critical bug causing active harm — money loss, data corruption, service down. Cannot wait for normal process.

**Example:** Double-withdrawal bug in production — CSPs losing money right now.

**Who can identify:** Production monitoring, CSP emergency report.

**Who fixes:** Devender (immediate), Mukul (spec verification after).

**Documents changed:** Code first (emergency), then spec alignment retroactively.

**Process:**
```
Production harm identified
  → Devender writes immediate fix (minimum change to stop harm)
  → Satyam approves hotfix scope verbally (Slack/call)
  → Deploy to production (no full review cycle)
  → WITHIN 24 HOURS:
    → Mukul verifies: does the hotfix match the spec?
      → If yes: write post-incident note, add regression test, close
      → If no: full Type 1/2/3 process runs retroactively
    → Adit writes post-incident analysis
    → Root cause classified (code bug / spec gap / design gap)
    → Permanent fix follows normal process for that type
```

**Gate:** Hotfix is a temporary authority override. It expires in 24 hours. If retroactive verification fails, the hotfix must be replaced with a properly governed fix.

**Hard rule:** A hotfix may stop harm. It may NOT introduce new behavior, change business rules, or add features. A hotfix must be a subset of existing spec behavior OR a temporary suppression of behavior (e.g., disable a broken handler, revert a deployment). If the fix requires new behavior, it's not a hotfix — it's a design gap (Type 3) with an interim mitigation.

---

## §1 — Full Amendment Chain (Type 3: Design Gap)

This is the complete process for any change that requires new OS-level behavior. Every step must complete before the next begins.

### Step 1: Decision

**Owner:** Satyam

**Input:** Gap description — what was promised/needed, what's missing, where.

**Output:** Signed decision:
- What behavior is being added (one sentence)
- Which OS owns it
- Whether it's a new rule, new parameter, new event, or new state

**Gate:** No document changes begin until Satyam signs the decision.

---

### Step 2: OS Amendment

**Owner:** Mukul drafts, Satyam reviews and signs, re-locks.

**What changes:**
- New section, parameter, state, transition, event, or invariant added to the relevant OS
- Version bumped (e.g., Compensation OS v1.9 → v1.10)
- Version history entry documenting the change and rationale

**Verification before lock:**
- Residue check (no contradictory language from prior version)
- Cross-OS consistency (if amendment affects bilateral constraints like P101 ≤ P06)
- Adit cross-reviews

**Gate:** OS must be re-locked and signed by Satyam before Step 3.

**Deliverable:** OS v{X+1} LOCKED

---

### Step 3: RA Update

**Owner:** Mukul

**Why RA comes first (before SPR/ESR/RR):** RA is the binding architecture layer. ESR, RR, and Scaffold are derived from RA — not the other way around. If RA is updated after ESR/RR, the same authority chain inversion that caused 15+ consumer list mismatches in the conformance review will recur.

**What changes:**
- §1.1 service registry: OS version reference updated
- §3.3 per-service event tables: new event added, consumer list updated
- §5 parameter references updated (if new parameter)
- RA version bumped

**When to skip:** Almost never for Type 3 changes. RA should always reflect current architecture truth.

**Verification:**
- RA §1.1 OS versions match locked OS versions
- New events/consumers are architecturally consistent

**Gate:** RA updated before SPR/ESR/RR changes.

**Deliverable:** RA v{X+1}

---

### Step 4: SPR Registration (if new parameter)

**Owner:** Mukul

**What changes:**
- New parameter row: ID, key, description, tier, default value, owner OS, version reference
- SPR version bumped

**When to skip:** If the amendment doesn't introduce a new parameter. Not every OS amendment creates a new parameter.

**Gate:** SPR updated before ESR/RR changes.

**Deliverable:** SPR v{X+1}

---

### Step 5: ESR Update (if new event or payload change)

**Owner:** Mukul

**What changes:**
- New event registered with full payload table (field, type, required, description)
- OR existing event payload updated with new field
- ESR version bumped
- Emitter and consumer fields populated

**When to skip:** If the amendment doesn't create or modify events.

**Verification:**
- Every field has a type and required/optional flag
- Emitter is a single named service
- Consumer list matches RA §3.3

**Gate:** ESR updated before RR changes.

**Deliverable:** ESR v{X+1}

---

### Step 6: RR Update (if routing changes)

**Owner:** Mukul

**What changes:**
- New consumer added to existing event routing
- OR new event routing entry added
- required/non-required flag set per consumer
- RR version bumped

**When to skip:** If no new event and no new consumer for existing events.

**Verification:**
- Consumer list matches ESR and RA §3.3
- required flag is justified (missing delivery = wrong outcome → required)

**Gate:** RR updated before Scaffold changes.

**Deliverable:** RR v{X+1}

---

### Step 7: Scaffold Update

**Owner:** Mukul

**What changes:**
- Service section: new parameter binding added (from SPR)
- Service section: new consumed/emitted event added (from ESR)
- Appendix B: parameter counts updated
- Scaffold version bumped

**When to skip:** Never for Type 3 changes. Scaffold is deployment truth — every runtime change must be reflected.

**Verification:**
- Parameter count matches SPR for this service
- Consumed/emitted events match ESR for this service
- OS version reference matches locked OS

**Gate:** Scaffold updated before build spec changes.

**Deliverable:** Scaffold v{X+1}

---

### Step 8: Parity Check

**Owner:** Adit

**What changes:** Nothing — this is a verification step.

**Check:**
- RA §3 consumer lists = ESR consumer lists = RR routing targets = Scaffold consumed events
- Parameter counts: SPR = Scaffold Appendix B for affected service
- Event counts: ESR total = RA total = RR total = Scaffold total
- OS versions: all documents reference the correct locked version

**If mismatch found:** STOP. Fix the mismatched document. Re-run parity check.

**Gate:** Parity check must PASS before build spec changes.

**Deliverable:** Parity check report (PASS/FAIL + details)

---

### Step 9: Build Spec Amendment

**Owner:** Mukul (primary) or Adit, depending on service ownership.

**What changes:**
- New handler in §5 (if new consumed event)
- New command in §6 (if new ingress action)
- New read fields in §6B (if read surface changes)
- New parameter in §3.4 (from SPR)
- New test scenarios in §11
- Cover page: OS version, ESR version, Scaffold version updated
- Version bumped
- No Invention Declaration verified/re-signed

**Verification:**
- Every new element traces to OS clause (OS → Spec trace table updated)
- 22-point checklist + truth-layer alignment
- Adit cross-reviews

**Gate:** Build spec updated and cross-reviewed before code changes.

**Deliverable:** Build Spec v{X+1}

---

### Step 10: Code Change

**Owner:** Devender (agent)

**Input:** Updated build spec + CLAUDE.md + ESR payloads

**What changes:**
- New handler / modified handler per updated §5
- New DTO fields per updated ESR
- New parameter binding per updated §3.4
- Database migration if schema changes
- Generated tests per updated test plan

**Agent self-check:** All 8 checks from CLAUDE.md before committing.

**Gate:** Adit conformance-checks code against updated spec before merge.

**Deliverable:** PR with spec reference + agent self-check results

---

### Step 11: Test Plan Update + Testability Verification

**Owner:** Mukul

**What changes:**
- New test cases added to affected categories (handler tests, contract tests, integration tests)
- Coverage map (§0.5) updated with new test IDs
- Canonical response fixtures updated if §6B changed

**Testability verification (before QA starts):**
- Verify required testability surfaces exist for the new behavior:
  - Admin state lookup returns the new state/field
  - Batch trigger works for any new async job
  - Clock override works for any new time-dependent logic
  - Test fixtures include dedicated entities for the new scenario
- If any testability surface is missing → Devender adds it before QA proceeds

**Read-interface impact check:**
- If the change affects any data visible to CSP App, Customer App, or Ops:
  - §6B updated for the affected service (new field, changed field, new endpoint)
  - Visibility OS alignment confirmed (suppression rules still correct)
  - Canonical response fixtures updated
  - Frontend contract tests updated (if app already built)
- If the change is purely internal (no read surface impact), mark N/A with justification

**Gate:** Test plan updated AND testability verified before QA begins.

**Deliverable:** Updated test plan + testability verification report

---

### Step 12: QA + Deploy

**Owner:** Mukul (QA), Devender (deploy)

**Process:**
- Automated contract tests run first (snake_case, §6B fields, envelope)
- Manual test cases for new handler/feature
- Regression tests for affected areas
- All pass → deploy

**Deployment order (if multiple services change):**
```
Producer service first (emits event with new field)
  → Consumer service second (has new handler)
```
Additive field changes are non-breaking — producer can deploy before consumer is ready.

**Gate:** All tests pass. Satyam signs off if Type 3 (design gap).

---

## §2 — Process Summary by Change Type

| Step | Type 1: Code Bug | Type 2: Spec Gap | Type 3: Design Gap | Type 4: Param Change | Type 5: Hotfix |
|---|---|---|---|---|---|
| Satyam decision | — | — | **Required** | Tier 1/2: Required | Verbal (24h retroactive) |
| OS amendment | — | — | **Yes** | Tier 1 only | — |
| RA update | — | — | **Yes** | — | — |
| SPR update | — | — | If new param | Value update | — |
| ESR update | — | — | If new/changed event | — | — |
| RR update | — | — | If routing changes | — | — |
| Scaffold update | — | — | If param/event changes | — | — |
| Parity check | — | — | **Yes** | — | — |
| Build spec update | — | **Yes** | **Yes** | — | — (retroactive) |
| Code change | **Yes** | **Yes** | **Yes** | — (param store) | **Yes** (immediate) |
| Test plan + testability | Regression test | **Yes** | **Yes** | — | Regression test |
| Read-interface impact | — | If read surface affected | If read surface affected | — | — |
| Adit conformance | **Yes** | **Yes** | **Yes** | — | Within 24h |
| Deploy | **Yes** | **Yes** | **Yes** | Param store push | **Yes** (emergency) |

---

## §3 — Who Can Do What

| Action | Satyam | Mukul (SD1) | Adit (SD2) | Devender |
|---|---|---|---|---|
| Define new OS behavior | ✅ Approves | Drafts | Cross-reviews | — |
| Sign OS re-lock | ✅ Only Satyam | — | — | — |
| Amend build spec | Approves if Type 3 | ✅ Drafts | ✅ Cross-reviews | — |
| Change code | — | — | Reviews | ✅ Implements |
| Change parameter value (Tier 1) | ✅ Approves | Executes | — | — |
| Change parameter value (Tier 2) | ✅ Approves | Executes | — | — |
| Change parameter value (Tier 3) | — | ✅ Executes | — | — |
| Run parity check | — | — | ✅ Runs | — |
| Run QA | — | ✅ Runs | — | — |
| Deploy to production | ✅ Approves | Coordinates | — | ✅ Executes |
| Approve hotfix | ✅ Verbal | Retroactive verification | Post-incident analysis | ✅ Implements |

---

## §4 — Escalation Rules

### Engineer finds behavior not in spec during development

```
STOP. Do not implement.
→ Flag to Mukul: "§5 handler for [EVENT] has no guard for [SCENARIO]. OS says [X] but spec doesn't translate it."
→ Mukul classifies: Type 2 (spec gap) or Type 3 (design gap)
→ Appropriate process runs
```

### QA finds failure during testing

```
Check: does the spec define the expected behavior?
→ YES: Code bug (Type 1). File with spec reference.
→ NO: Spec gap (Type 2) or Design gap (Type 3). Escalate to Mukul.
```

### CSP reports issue in production

```
Engineer reads spec for the relevant handler/endpoint
→ Spec defines correct behavior, code is wrong: Type 1 (code bug)
→ Spec doesn't cover this scenario: Type 2 (spec gap) or Type 3 (design gap)
→ Active harm ongoing: Type 5 (hotfix) — stop harm first, classify after
```

### Consultant review finds gap

```
Consultant identifies: "OS says X but spec says Y" or "Neither OS nor spec covers Z"
→ Same classification: Type 2 or Type 3
→ Same process
```

### Two documents contradict each other

```
Upstream document wins. Always.
OS beats spec. Spec beats code. ESR beats code DTOs.
→ Fix the downstream document to match upstream
→ If upstream is wrong: amend upstream first, then downstream follows
→ Never fix upstream to match downstream
```

---

## §5 — Production Change Log

Every change to the live system must be logged:

```
| Date | Change Type | Description | Documents Changed | Code Changed | Deployed By | Approved By |
|---|---|---|---|---|---|---|
| [date] | [1-5] | [one sentence] | [list with versions] | [services + PR #] | [name] | [name] |
```

This log is the single audit trail for all system changes. It answers: "why does the system do X?" by tracing back to the document chain and approval.

---

## §6 — Invariants (Never Violated)

| # | Invariant | Consequence if violated |
|---|---|---|
| 1 | No code change introduces behavior not in the build spec | Code reverted. PR rejected. |
| 2 | No build spec introduces behavior not in the OS | Spec reverted. SD cited. |
| 3 | No OS amendment without Satyam sign-off | Amendment void. |
| 4 | No parameter value change (Tier 1/2) without Satyam approval | Change reverted. |
| 5 | No hotfix survives more than 24 hours without retroactive verification | Hotfix replaced with governed fix. |
| 6 | No deploy without Adit conformance check (except Type 5 hotfix) | Deploy blocked. |
| 7 | No QA without test plan (except Type 1 regression) | QA blocked. |
| 8 | Upstream document always wins a contradiction | Downstream fixed, not upstream. |
| 9 | Parity check must pass after any Type 3 registry change | Code changes blocked until parity passes. |
| 10 | Every production change appears in the change log | Missing entry = governance failure. |

---

## §7 — Amendment Process Checklist (Print and Use)

For every Type 3 (Design Gap) change, check off each step:

```
[ ] 1.  Satyam decision signed
[ ] 2.  OS amended + re-locked (v___ → v___)
[ ] 3.  RA updated (v___ → v___)
[ ] 4.  SPR updated (if new parameter) (v___ → v___)
[ ] 5.  ESR updated (if event change) (v___ → v___)
[ ] 6.  RR updated (if routing change) (v___ → v___)
[ ] 7.  Scaffold updated (v___ → v___)
[ ] 8.  Adit parity check: PASS
[ ] 9.  Build spec(s) amended (list: _______________)
[ ] 10. §6B / Visibility OS impact assessed: YES / N/A
[ ] 11. Code changed (PR #: ___)
[ ] 12. Adit conformance check: PASS
[ ] 13. Test plan updated + testability surfaces verified
[ ] 14. QA passed
[ ] 15. Deployed (date: ___)
[ ] 16. Change log entry added
```

**If any box is unchecked, the change is incomplete. Do not deploy.**

---

*Wiom System Amendment Process v1.0 | March 25, 2026 | Wiom Internal*
*This process is binding for all changes — pre-build and post-build.*
