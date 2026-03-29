# Frontend Build Execution — Team Instructions

**Date:** March 25, 2026
**From:** Satyam (SD)
**To:** Frontend Engineer (Kotlin/Compose), Product (QA + spec authority), Adit (cross-review)
**Status:** BINDING — applies to every frontend module build.
**Mirrors:** Backend Build Execution Instructions (same Phase A-F pattern, adapted for frontend).

---

## Roles

| Person | Role | Owns |
|---|---|---|
| **Frontend Engineer** | Builder | Builds screens from Visual Spec + API Contract + Perf Rules. Does NOT decide what to render — the spec decides. Does NOT derive actions, compute ₹, or sort lists. |
| **Product / Satyam** | QA + spec authority | Runs manual QA on real device. Runs field tests with CSPs. Verifies Hindi copy. Verifies 2-second test. Owns L1 (truth) and L4 (user) sign-off. |
| **Adit** | Cross-reviewer | Reviews code against Visual Spec + L2 architecture checklist. Flags spec gaps. Does NOT write frontend code or run QA. |
| **Satyam** | Gates | Signs off test completeness. Signs off production readiness. Resolves spec conflicts. |

**One hard rule:** Frontend engineer does not QA their own screens. The person who builds is never the person who verifies.

---

## Workflow Per Module

```
Phase A: Product prepares (before frontend touches the module)
Phase B: Frontend engineer builds (from spec + contract + fixtures)
Phase C: Adit reviews code (against spec + L2 checklist)
Phase D: Product runs QA (real device, Hindi, offline, 2-second test)
Phase E: Fix loop (if failures found)
Phase F: Sign-off
```

---

## Phase A — Product Prepares (Before Frontend Build)

**Time:** ~1-2 days per module
**Owner:** Product / Satyam

### A1. Verify Binding Artifacts Exist

Before frontend touches a module, ALL of these must be ready:

| # | Artifact | Status check | Blocks build if missing |
|---|---|---|---|
| 1 | **Visual Spec** (LOCKED) | Surfaces, states, components, Hindi keys defined | ✅ Yes — nothing to build from |
| 2 | **Gateway API Contract** (LOCKED) | Endpoints, response shapes, error codes defined | ✅ Yes — no mock shapes |
| 3 | **Copy Keys** delivered by Copy Agent | All Hindi strings filled, no [COPY_AGENT:*] remaining | ✅ Yes — placeholders visible |
| 4 | **Frontend Performance Rules v1.1** | Already exists — same for all modules | Already available |
| 5 | **Design Tokens** (Home Spec v2.3 §1) | Colors, typography, spacing | Already available |

**If any of 1-3 are missing → do NOT start frontend build. Backend track is not ready.**

### A2. Create Contract-Driven Mock Fixtures

From the Gateway API Contract, create mock JSON files:

```
fixtures/{module}/
  ├── {endpoint}_happy_path.json         (normal state)
  ├── {endpoint}_empty_state.json        (zero items)
  ├── {endpoint}_error_{code}.json       (each error)
  ├── {endpoint}_admin_role.json         (admin view)
  └── {endpoint}_every_state.json        (one item per state)
```

**Rules:**
- Fixtures are copied directly from API Contract JSON examples
- No invented fields. No modified shapes. Contract is truth.
- Frontend builds against these fixtures. When gateway goes live → swap URL. Zero shape changes.
- Fixtures stored in version control: `fixtures/{module}_v{contract_version}/`

### A3. Create Render Checklist

From the Visual Spec, create a checklist of every screen × every state:

```
Module: NetBox

Surface 1 — Device List:
  ☐ IDLE device with carry fee — orange accent, fee visible
  ☐ DEPLOYED device — green badge, no fee, grey accent
  ☐ CUSTODIED pre-threshold — info badge, consequence text
  ☐ RETRIEVAL_PENDING — info badge, no action
  ☐ RETURNED — positive badge, terminal
  ☐ DAMAGED — negative badge, terminal
  ☐ LOST — negative badge, terminal
  ☐ WRITTEN_OFF — negative badge, terminal
  ☐ Primary focus card — brand.tint background
  ☐ Summary bar — total count + daily bleed
  ☐ Empty state — zero devices
  ☐ Active order banner — REQUESTED/APPROVED/DISPATCHED
  ☐ Admin view — no "request new" CTA
  ☐ Batch selection link — visible when 2+ returnable

Surface 2 — Device Detail:
  ☐ State block (every state)
  ☐ Cost block (carry fee active)
  ☐ Cost block hidden (DEPLOYED, terminal)
  ☐ Action block (allowed_actions non-empty)
  ☐ Action block hidden (no actions)
  ☐ Consequences block (device-scoped)
  ☐ Timeline (collapsed default)
  ☐ Condition block (if reported)
  ☐ Missing data — "—"

[... per surface]
```

This becomes the L1 truth checklist for Manual QA (Phase D).

### A4. Adit Reviews Render Checklist

Adit verifies: is every state from Visual Spec represented? Every role difference? Every missing-data case? Every consequence type?

**Gate:** Fixtures + render checklist approved before frontend engineer starts building.

---

## Phase B — Frontend Engineer Builds

**Time:** ~1-2 weeks per module depending on complexity
**Owner:** Frontend Engineer

### B1. Context (What to Build From)

For every module, frontend engineer must have these open:

| # | Document | What it tells you | Always reference |
|---|---|---|---|
| 1 | **Visual Spec** (module-specific) | What to render — layout, states, colors, components, invariants | Every screen |
| 2 | **Gateway API Contract** (module-specific) | What JSON comes, what to call, response shapes, error codes | Every API call |
| 3 | **Frontend Performance Rules v1.1** | Cache → show → refresh, freshness classes, offline, memory | Every screen |
| 4 | **Copy keys** (from Visual Spec §10 or Copy Agent) | Hindi strings for every label | Every text element |
| 5 | **Design tokens** (Home Spec v2.3 §1) | Colors, typography, spacing, elevation | Every UI element |
| 6 | **Mock fixtures** (from Phase A) | Contract-shaped JSON for local development | Until gateway live |

**Do NOT reference:** OS documents, build specs, other modules' specs (unless cross-module flow like Wallet deep-link). Visual Spec + API Contract are the sole inputs.

### B2. Build Order

Build in this order per module:

```
Step 1: Data layer
  - API client (endpoint URLs from contract)
  - Response models (Kotlin data classes from contract JSON)
  - Local cache (Room entities matching response models)
  - Cache → Show → Refresh pattern per Frontend Perf Rules §1

Step 2: State mapping
  - State → badge color mapping (from Visual Spec state table)
  - State → copy key mapping (from Visual Spec)
  - Consequence type → copy key mapping
  - allowed_actions → CTA rendering

Step 3: Screens (one surface at a time)
  - Render from mock fixtures first
  - Apply design tokens (colors, typography, spacing)
  - Apply interaction patterns from Visual Spec
  - Hindi copy keys integrated (no hardcoded strings)

Step 4: Flows (action sequences)
  - Return flow, condition report, request flow, etc.
  - Command → loading → server confirms → update state
  - Error handling → map error codes to Hindi copy keys

Step 5: Cross-module (if applicable)
  - Deep-links (e.g., NetBox → Wallet Add Money)
  - Cache invalidation after cross-module writes

Step 6: Offline + edge cases
  - Offline indicator
  - Non-queueable actions blocked (per Perf Rules §7)
  - Missing data → "—"
  - Stale indicator
```

### B3. Self-Check (Before Every PR)

Frontend engineer runs these checks before committing:

| # | Check | How | Pass? |
|---|---|---|---|
| 1 | No local business-rule computation | Grep for manual ₹ calculation, state derivation, countdown math | [ ] |
| 2 | No derived actions | Grep for if-state-then-show-button. Only `allowed_actions` rendering. | [ ] |
| 3 | No hardcoded Hindi strings | Grep for Devanagari outside of strings.xml / copy key files | [ ] |
| 4 | No direct service calls (gateway only) | Grep for URLs that aren't gateway base URL | [ ] |
| 5 | No local sort/filter/group | Grep for `.sortBy`, `.filter`, `.groupBy` on API response lists | [ ] |
| 6 | Cache-first pattern present | Every screen open reads cache first, then background fetch | [ ] |
| 7 | Missing data = "—" | No ₹0 for null amounts. No blank for missing fields. | [ ] |
| 8 | Command waits for server | Every POST → show loading → server response → then update state | [ ] |
| 9 | Offline blocks non-queueable actions | Toggle airplane → tap non-queueable CTA → message shown | [ ] |
| 10 | All states render without crash | Run app with every fixture → no crash, no blank screen | [ ] |
| 11 | Design tokens used (not raw values) | Grep for hardcoded hex colors, font sizes, dp values | [ ] |
| 12 | Server order preserved | No `.sortBy` on device/task/earnings lists | [ ] |

**If any check fails → fix before PR. Do not submit PR with known violations.**

### B4. Commit and PR

Frontend engineer opens PR. PR description includes:

```
Module: {name}
Visual Spec Version: v{X}
API Contract Version: v{X}
Performance Rules Version: v1.1
Copy Keys: {count} integrated
Fixture Source: fixtures/{module}_v{X}/
Self-Check: PASS (all 12 checks)
Screens built: {list}
```

**Binding artifact versions declared in every PR.** If version mismatch → PR rejected.

---

## Phase C — Adit Reviews Code (Against Spec + L2 Checklist)

**Time:** ~1-2 hours per module
**Owner:** Adit

### C1. Visual Spec Conformance

Adit opens the Visual Spec alongside the code. Checks:

| # | Check | How |
|---|---|---|
| 1 | Every surface in spec exists as a screen | Count surfaces in spec vs screens in code |
| 2 | Every state in state table renders with correct badge + color | Visual Spec state table vs Compose code |
| 3 | Every invariant in spec is followed | Visual Spec invariants list (21 for NetBox) vs code |
| 4 | Copy keys match spec §10 | String resources match spec key list exactly |
| 5 | Component reuse matches spec §11 | Spec says reuse SystemBanner → code reuses it |
| 6 | Action block renders only `allowed_actions` | No if-state-then-CTA in code |
| 7 | Consequence renders from server `consequence.type` | No local consequence derivation |
| 8 | Role differences match spec | Admin view vs owner view per spec |
| 9 | Empty states per spec | Empty state renders with correct text |
| 10 | Design tokens used (not raw values) | Colors/typography from token system |

### C2. L2 Architecture Compliance Check

Adit runs the 15-rule L2 checklist from Testing Operating Model v1.3:

| # | Rule | Pass? |
|---|---|---|
| 1 | No local business-rule computation | [ ] |
| 2 | No derived actions (only `allowed_actions`) | [ ] |
| 3 | Gateway-only reads | [ ] |
| 4 | Summary vs detail discipline | [ ] |
| 5 | Cached-first read behavior | [ ] |
| 6 | Command-authoritative writes | [ ] |
| 7 | Missing data = "—" | [ ] |
| 8 | Server order preserved | [ ] |
| 9 | No hidden interaction dependency | [ ] |
| 10 | Role enforcement from server | [ ] |
| 11 | No UI block without server field | [ ] |
| 12 | No hardcoded Hindi | [ ] |
| 13 | Offline non-queueable blocked | [ ] |
| 14 | No local countdown computation | [ ] |
| 15 | No cross-item aggregation | [ ] |

### C3. Report

```
Module: {name}
Visual Spec version checked: v{X}
API Contract version checked: v{X}

Visual Spec Conformance: PASS / FAIL
  Issues: {list, if any}

L2 Architecture Compliance: PASS / FAIL
  Violations: {list, if any}

Recommendation: ☐ Merge  /  ☐ Fix required
```

**If FAIL:** Frontend engineer fixes specific issues. Adit re-reviews only failed items.

**Gate:** Adit conformance PASS before manual QA starts.

---

## Phase D — Product Runs QA (Real Device)

**Time:** ~1-2 days per module
**Owner:** Product / Satyam
**Device:** Real budget Android (5-inch, 2-3GB RAM), Hindi locale, 3G/4G SIM

**Critical:** QA is done by someone who did NOT build the screens. Fresh eyes.

### D1. Environment Check

Before running any tests:

| Check | How | Pass? |
|---|---|---|
| App built and installed on real device | APK installed | [ ] |
| Hindi locale set | Device settings | [ ] |
| Gateway running (or mock server with contract fixtures) | Hit summary endpoint from device | [ ] |
| Test personas created in backend | Verify via admin endpoint | [ ] |
| Network throttle ready | Can toggle airplane mode, can simulate 3G | [ ] |

### D2. Run L1 Truth Conformance (Render Checklist)

Walk through the render checklist from Phase A3. For every item:

| Surface | State | Expected (from spec) | Actual | Pass? | Screenshot |
|---|---|---|---|---|---|
| Device List | IDLE + carry fee | Orange accent, fee visible, consequence text | | [ ] | |
| Device List | DEPLOYED | Green badge, no fee, grey accent | | [ ] | |
| ... | ... | ... | | [ ] | |

**Check specifically:**

| What | How |
|---|---|
| **Hindi rendering** | No truncation, no overflow, no English fallback, correct Devanagari |
| **Touch targets** | Every CTA tappable with thumb on 5-inch phone. No misfire. |
| **2-second test** | Open screen → 2 seconds → can you tell what needs attention? |
| **Color mapping** | State badges match spec color table exactly |
| **Missing data** | Force missing field → "—" shown (not ₹0, not blank, not crash) |
| **Scroll** | 20+ items → smooth, no jank, no misplacement |
| **Stale indicator** | Show cached data → background refresh → stale indicator shows then clears |

### D3. Run L4 User Scenarios (Internal Pre-Field)

Run user scenarios from the Module Test Pack:

| Scenario | Hindi task | Time | Result | Notes |
|---|---|---|---|---|
| "कौन सा device खाली है?" | Identify idle device | ___s | ☐ Pass / ☐ Fail | |
| "वापस करो" | Complete return | ___s | ☐ Pass / ☐ Fail | |
| ... | ... | | | |

### D4. Run Performance Checks

| Check | Target | Actual | Pass? |
|---|---|---|---|
| First paint (cached) | <200ms | | [ ] |
| First paint (no cache, 3G) | <3s | | [ ] |
| Navigation to detail | Instant (no blank) | | [ ] |
| Pull-to-refresh | <3s | | [ ] |
| Scroll 20+ items | 60fps | | [ ] |
| Offline indicator | Immediate on airplane mode | | [ ] |
| Post-write cache invalidation | Affected screen refreshes | | [ ] |

### D5. Run Offline + Edge Cases

| Scenario | Expected | Actual | Pass? |
|---|---|---|---|
| Airplane mode → open screen | Cached data + "ऑफ़लाइन" | | [ ] |
| Airplane mode → tap non-queueable action | Blocked + "इंटरनेट ज़रूरी है" | | [ ] |
| Airplane mode → tap queueable action (withdrawal only) | 50% opacity + queued | | [ ] |
| Kill app → reopen | Cached data shows immediately | | [ ] |
| Leave app 10 min → return | Background refresh triggers | | [ ] |
| Server returns 500 | Cached data + "अपडेट नहीं हो सका" | | [ ] |
| Rotate screen (if supported) | No crash, state preserved | | [ ] |

### D6. Run Cross-Module Flow (If Applicable)

| Flow | Steps | Pass? |
|---|---|---|
| NetBox → Wallet deep-link | Request device → approved → tap "सिक्योरिटी जमा करें" → Wallet opens with amount → pay → return to NetBox | [ ] |
| Return device → Wallet carry fee | Return device → carry fee stops → wallet earnings reflects | [ ] |

### D7. Record Results

```
Module: ___________
Date: ___________
QA by: ___________
Device: ___________ (model, RAM, screen size)
OS version: ___________
Network: ___________

L1 Truth (render checklist):    ___ / ___ pass
L4 User scenarios (internal):   ___ / ___ pass
Performance checks:             ___ / ___ pass
Offline/edge cases:             ___ / ___ pass
Cross-module flows:             ___ / ___ pass
Hindi rendering:    ☐ Clean / ☐ Issues
Touch targets:      ☐ Clean / ☐ Issues

Failed items:
  [{ID}]: {description} + screenshot attached

Sign-off: ☐ PASS → proceed to field test
          ☐ FAIL → fix and re-test
```

---

## Phase E — Fix Loop (If Failures Found)

```
Product finds failure
  → Product opens Visual Spec to the relevant section
  → Product writes: "Screen {X} in state {Y}: spec says {A}. App shows {B}."
  → Frontend engineer opens Visual Spec + API Contract
    → If spec covers it: fix code to match spec exactly
    → If spec doesn't cover it: STOP. Flag to Product → Product flags to Satyam → spec gap resolution
  → Adit re-reviews the specific fix (not full re-review)
  → Product re-runs the specific failed scenarios + related regression
```

**Critical rule:** Fixes follow the Visual Spec, not the QA expectation. If QA expects something the spec doesn't define, the expectation is wrong — not the code.

**Amendment process:** If the fix requires a spec change → follow Amendment Process v1.0. Frontend RENDER_BUG = fix code to match spec. Frontend SPEC_GAP = spec must be amended first.

| Change type | Process |
|---|---|
| **RENDER_BUG** | Spec defines X. Code shows Y. Fix code. No spec change. |
| **COPY_BUG** | Hindi key wrong or missing. Fix key. Re-run copy section. |
| **ARCHITECTURE_DRIFT** | L2 violation (e.g., local ₹ computation). Revert. PR rejected. |
| **PERFORMANCE_REGRESSION** | First paint >3s, or other G5 failure. Fix before merge. |
| **SPEC_GAP** | Spec doesn't cover this case. STOP. Amend spec first per Amendment Process. |

---

## Phase F — Sign-Off

### F1. Product Signs QA Exit Criteria

| # | Criterion | Pass? |
|---|---|---|
| 1 | Every state in Visual Spec renders correctly on real device | [ ] |
| 2 | Every action renders from `allowed_actions` only (no derived) | [ ] |
| 3 | Every consequence renders from server fields only (no computed) | [ ] |
| 4 | Hindi: no English fallback, no truncation, no placeholder visible | [ ] |
| 5 | Missing data = "—" everywhere | [ ] |
| 6 | Offline flows work per Performance Rules §7 | [ ] |
| 7 | Performance targets met (G5: <2s 3G, no jank, no blocking nav) | [ ] |
| 8 | Admin/Owner role differences correct | [ ] |
| 9 | 2-second test passes on every primary surface | [ ] |
| 10 | Cross-module flows complete (if applicable) | [ ] |
| 11 | L2 architecture checklist — all 15 rules pass | [ ] |
| 12 | All test scenarios pass | [ ] |

### F2. Adit Cross-Reviews QA Results

Adit reviews Product's QA report. Checks: are all render checklist items filled? Any skipped states? Any "deferred" items without justification? L2 violations addressed?

### F3. Satyam Signs Off

Satyam reviews: exit criteria met, render checklist complete, no open blockers, performance targets met.

**After sign-off:** Module frontend is QA-ready for field test (E4 in Testing Operating Model).

---

## Files Each Person Needs

### Frontend Engineer (build)

| File | Purpose |
|---|---|
| Visual Spec (module-specific) | What to render — sole design authority |
| Gateway API Contract (module-specific) | What JSON to expect — sole data authority |
| Frontend Performance Rules v1.1 | How to cache, refresh, offline, memory |
| Copy keys (from Visual Spec §10 or Copy Agent) | Hindi strings |
| Design tokens (Home Spec v2.3 §1) | Colors, typography, spacing |
| Mock fixtures (from Phase A) | Contract-shaped JSON for development |

### Product / Satyam (QA)

| File | Purpose |
|---|---|
| Visual Spec (module-specific) | Source of truth for every render check |
| Render checklist (from Phase A3) | Screen × state matrix to verify |
| Module Test Pack (L4 user scenarios) | User task verification |
| Real device (budget Android, Hindi locale) | Actual test surface |

### Adit (cross-review)

| File | Purpose |
|---|---|
| Visual Spec (module-specific) | Conformance check source |
| API Contract (module-specific) | Payload conformance |
| L2 Architecture Checklist (15 rules) | Architecture compliance |
| Frontend Performance Rules v1.1 | Performance conformance |

---

## Daily Rhythm (During Active Module Build)

```
Morning (15 min):
  - Frontend: "Building surface {N}. States {X/Y} done. Blocked on {Z} or nothing."
  - Product: "QA checklist for {module} at {%}. Fixtures ready for {next module}."
  - Adit: "Code review for {module} — conformance {status}."

End of day:
  - Frontend: PR with self-check results (12 checks)
  - Product: QA items completed today
  - Adit: Review findings posted on PR
```

---

## What NOT to Do

| Rule | Why |
|---|---|
| Frontend engineer does not QA their own screens | Builder ≠ verifier |
| Product does not write Compose code | Verifier ≠ builder |
| Nobody invents mock shapes that differ from API Contract | Contract is truth |
| Nobody derives actions from state locally | `allowed_actions` from server only |
| Nobody computes ₹ values locally | Gateway pre-computes everything |
| Nobody computes countdowns/timers locally | Server sends all time-based values |
| Nobody sorts/filters/groups API response lists locally | Server orders everything |
| Nobody adds UI elements without corresponding server field | Every rendered element = server field |
| Nobody hardcodes Hindi text in code | All from copy keys / string resources |
| Nobody proceeds to manual QA with L2 violations | Fix architecture first |
| Nobody merges without Adit conformance check | Conformance before merge, not after |
| Nobody fixes code "to make QA pass" without checking Visual Spec | Spec is truth, not QA expectation |
| Nobody uses raw hex colors / dp values instead of design tokens | Tokens are the design system |
| Nobody shows ₹0 or blank for missing data | "—" always |
| Nobody creates free-form mocks not derived from API Contract | Contract-driven fixtures only |

---

## Relationship to Other Documents

| This document says | Governed by |
|---|---|
| "Build from Visual Spec" | Module Design Template v1.2 → Visual Spec |
| "Build from API Contract" | Module Design Template v1.2 → API Contract |
| "Follow Performance Rules" | Frontend Performance Rules v1.1 |
| "L2 checklist on every PR" | Testing Operating Model v1.3 §L2 |
| "QA follows render checklist + user scenarios" | Module Test Strategy Template v1.0 |
| "Phases A-F per module" | Module Build Flow v1.1 Step 2 Track A |
| "Fixes follow Amendment Process" | Wiom Amendment Process v1.0 |

---

*Frontend Build Execution Instructions v1.0 | March 25, 2026 | Wiom Internal*
