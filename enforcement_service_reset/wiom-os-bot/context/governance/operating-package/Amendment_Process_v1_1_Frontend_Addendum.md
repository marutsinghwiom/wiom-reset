# Wiom Amendment Process — v1.1 Frontend Addendum

**Date:** March 25, 2026
**Applies to:** Wiom System Amendment Process v1.0
**Purpose:** Extends the 5 change types to cover frontend-specific changes. Same authority chain. Same process. Different spec references.

---

## Why This Addendum Exists

Amendment Process v1.0 defines 5 change types. All 5 apply to both backend and frontend — but the spec reference and fix path differ.

| Change type | Backend: spec reference | Frontend: spec reference |
|---|---|---|
| CODE_BUG | Build Spec | Visual Spec + API Contract |
| SPEC_GAP | Build Spec doesn't cover | Visual Spec doesn't cover |
| DESIGN_GAP | OS needs amendment | Module Design needs amendment |
| PARAMETER_CHANGE | Backend config / SPR | Design tokens / copy keys |
| HOTFIX | Backend emergency | Frontend emergency |

**One process. Two spec references. No separate amendment process for frontend.**

---

## Frontend-Specific Sub-Types

Within the existing 5 types, frontend has specific sub-types for clarity:

### Under Type 1 (CODE_BUG)

**RENDER_BUG**

| Field | Value |
|---|---|
| Definition | Visual Spec defines render X. App shows Y. App is wrong. |
| Example | Spec says IDLE badge = `state.warning` (#E65100). App shows `state.negative` (#C62828). |
| Who identifies | QA (Product), Adit (code review), field test observer |
| Who fixes | Frontend engineer |
| Documents changed | None. Visual Spec is already correct. |
| Process | Point to exact Visual Spec section → fix code → Adit re-reviews → Product re-tests |

**COPY_BUG**

| Field | Value |
|---|---|
| Definition | Hindi copy key is wrong, missing, truncated, or shows placeholder. |
| Example | `device.state.idle` renders as "[COPY_AGENT:device.state.idle]" instead of "खाली" |
| Who identifies | QA (Product), field test CSP |
| Who fixes | Frontend engineer (if key exists but not integrated) or Copy Agent (if key is wrong) |
| Documents changed | String resources only. No spec change. |
| Process | Identify wrong key → fix string resource or request Copy Agent correction → re-test copy section |

**ARCHITECTURE_DRIFT**

| Field | Value |
|---|---|
| Definition | Frontend violates L2 architecture rules (computes locally, derives actions, sorts lists). |
| Example | Frontend computes `carry_fee.accumulated` from `daily_rate × idle_days` instead of reading server value. |
| Who identifies | Adit (code review), L2 checklist during QA |
| Who fixes | Frontend engineer — revert the violation |
| Documents changed | None. Architecture rules haven't changed. Code violated them. |
| Process | Identify L2 violation → revert code → Adit re-reviews → must pass all 15 L2 rules |
| **Severity** | **ARCHITECTURE_DRIFT is always a PR rejection.** Not "fix in next sprint." Fix now. |

**PERFORMANCE_REGRESSION**

| Field | Value |
|---|---|
| Definition | Frontend fails G5 performance gate (first paint >2s, blocking navigation, duplicate requests, jank). |
| Example | Device List takes 4 seconds to render on 3G because cache-first pattern was removed. |
| Who identifies | QA (Product) during Phase D performance checks |
| Who fixes | Frontend engineer |
| Documents changed | None. Performance Rules haven't changed. Code violated them. |
| Process | Identify G5 failure → fix → re-run performance checks → must pass all targets |

### Under Type 2 (SPEC_GAP)

**VISUAL_SPEC_GAP**

| Field | Value |
|---|---|
| Definition | Visual Spec doesn't define what to render for a specific state or scenario. |
| Example | Device in REASSIGNED state (transient) — spec doesn't define a badge for it. |
| Who identifies | Frontend engineer (during build), QA (during testing) |
| Who fixes | STOP. Do not invent rendering. Escalate. |
| Documents changed | Visual Spec must be amended. Then code follows. |
| Process | Flag gap → Product/Satyam decides → UX Agent or direct spec amendment → spec re-locked → then code |

**CONTRACT_MISMATCH**

| Field | Value |
|---|---|
| Definition | Gateway returns data that doesn't match API Contract. App renders correctly per contract but shows wrong data because gateway is wrong. |
| Example | Contract says `carry_fee.is_active` is boolean. Gateway returns string "true". App renders "—" because it's not a boolean. |
| Who identifies | Frontend engineer (during integration), QA (during testing) |
| Who fixes | Backend (Devender) fixes gateway to match contract. Frontend does NOT work around it. |
| Documents changed | None if contract is correct. Gateway code fixed. |
| Process | Frontend flags mismatch with exact field + expected vs actual → Devender fixes → re-test |

---

## Updated Process Summary (v1.0 §2 Extension)

| Step | RENDER_BUG | COPY_BUG | ARCH_DRIFT | PERF_REGRESSION | VISUAL_SPEC_GAP | CONTRACT_MISMATCH |
|---|---|---|---|---|---|---|
| Satyam decision | — | — | — | — | Required | — |
| Visual Spec change | — | — | — | — | Yes | — |
| API Contract change | — | — | — | — | — | — (gateway code fixed) |
| Code change | Frontend fix | Frontend fix | Frontend revert | Frontend fix | After spec amended | Backend fix |
| Adit conformance | Yes | — | Yes (must pass L2) | — | Yes | Yes |
| QA re-test | Failed items | Copy section | L2 checklist | G5 performance | Affected surface | Affected endpoint |

---

## Who Can Do What (Frontend Extension of v1.0 §3)

| Action | Satyam | Product | Adit | Frontend Engineer |
|---|---|---|---|---|
| Identify RENDER_BUG | — | ✅ (QA) | ✅ (review) | ✅ (self-check) |
| Fix RENDER_BUG | — | — | Reviews | ✅ Implements |
| Identify ARCH_DRIFT | — | — | ✅ (L2 check) | — |
| Fix ARCH_DRIFT | — | — | Reviews | ✅ Reverts |
| Amend Visual Spec | ✅ Approves | Drafts | Reviews | — |
| Change copy keys | — | Coordinates | — | ✅ Integrates |
| Change design tokens | ✅ Approves | Drafts | Reviews | ✅ Implements |
| Deploy frontend | ✅ Approves | Coordinates | — | ✅ Executes |

---

## Frontend Invariants (Extension of v1.0 §6)

| # | Invariant | Consequence if violated |
|---|---|---|
| 11 | No frontend code introduces rendering not in the Visual Spec | Code reverted. PR rejected. |
| 12 | No frontend code computes business logic locally | Code reverted. PR rejected. ARCHITECTURE_DRIFT. |
| 13 | No Visual Spec amendment without Satyam approval | Amendment void. |
| 14 | No frontend deploy without Adit conformance check | Deploy blocked. |
| 15 | No free-form mocks — all fixtures derived from API Contract | Fixtures deleted. Rebuild from contract. |
| 16 | No copy key change without Copy Agent or Product approval | Change reverted. |
| 17 | Frontend fixes follow Visual Spec, not QA expectation | If test expects something spec doesn't say, test is wrong. |

---

## How This Integrates with v1.0

```
Amendment Process v1.0 (backend-focused, 5 types, §1-§7)
  + This addendum (frontend sub-types under same 5 types)
  = One complete amendment process for both backend and frontend

Authority chain (same for both):
  OS → Architecture → Module Design → Spec (Build Spec OR Visual Spec) → Code → Tests
  Upstream always wins a contradiction.
```

**Do NOT create a separate frontend amendment process.** This addendum extends v1.0, not replaces it.

---

*Wiom Amendment Process v1.1 Frontend Addendum | March 25, 2026*
