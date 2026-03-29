# Rule Placement Guide v1.1

**What this is:** The one document every PM and engineer reads before building anything.
**What this replaces:** Reading 12 OS documents to figure out if your feature is governed.
**Core sentence:** If the rule changes what the company would say is true, it belongs in OS. If it only changes how the user reaches or sees that truth, it belongs outside OS.
**Reviewed by:** Consultant (March 17, 2026) — 6 refinements incorporated in v1.1

---

## The 4 Buckets

Every rule in the system is one of these. No exceptions.

| Bucket | What it is | Who owns it | Example |
|--------|-----------|------------|---------|
| **Governing** | Changes system truth — states, money, eligibility, enforcement, events | OS + ESR + SPR | "Settlement locks after cycle closes" |
| **Boundary** | Routes input to the correct OS entry point — no truth created, no meaning transformed | Flow spec / intake spec | "Device pickup request routes to ACS" |
| **Rendering** | Changes how truth is displayed, suppressed, cached, sequenced — mix of governed and free | Visibility OS / RMS / renderer contract / PM | "Earnings chip shows 'updating' until cycle settles" |
| **Ergonomic** | Pure UX convenience — no truth, no routing, no rendering rules | PM / design / frontend | "Save draft button on complaint form" |

**Bucket rules:**

Only Bucket 1 (Governing) lives in an OS. Buckets 2–4 live outside.

**Rendering has two sub-types:**
- **Governed rendering** — rules mandated by Visibility OS or the Scaffold (e.g., "show 'updating' when upstream data is pending" — PL-04). You must implement these. They are not optional.
- **Product rendering** — free UX decisions about how to present governed data (e.g., "progress bar vs number," "chart vs table," "red vs orange"). These are yours. No governance review needed.

Both live in Bucket 3, but governed rendering rules are non-negotiable while product rendering choices are free.

**Boundary guard:**
Boundary can classify and route. Boundary **cannot** change the meaning of input or create derived state. If a boundary rule transforms what the user submitted before it reaches the OS entry point — that's not routing, that's truth creation, and it belongs in Bucket 1.

---

## The 7-Question Placement Test

Run in order. Stop at the first YES.

```
1. Does this rule determine authoritative business state?
   YES → Governing (OS)
   "CSP becomes ineligible after X" — OS
   "Request times out after 24h and status becomes REJECTED" — OS

2. Does this rule affect money, bonus, penalty, payout, fee, or eligibility?
   YES → Governing (OS + SPR parameter if variable)
   "Base entitlement is ₹X per connection" — OS + SPR
   "Carry fee accrues at Y% per day" — OS + SPR

3. Does this rule decide whether a canonical event fires, or what its payload carries?
   YES → Governing (OS / ESR / RA)
   "EVALUATION_CYCLE_CLOSED fires when all 7 SLA domains are assessed" — OS
   "CONNECTION_ACTIVATED payload must include zone_id" — ESR

4. Does this rule need to be consistent across app, portal, support tool, and audit?
   YES → Governing or Rendering contract (not frontend-only)
   "Enforcement posture labels" — must be same everywhere → Rendering contract
   "Settlement finality boundary" — must be same everywhere → OS

5. Is this only about how the user reaches an already-defined state machine entry point?
   YES → Boundary (flow spec / intake / app logic)
   "Complaint form routes to SRS intake" — Boundary
   "Recharge button opens RH-SPEC-01 flow" — Boundary

6. Is this only about how existing truth is displayed?
   YES → Rendering (Visibility / RMS / frontend contract)
   "Show SLA score as a progress bar" — Rendering
   "Show settlement date in DD-MMM format" — Rendering

7. If this code disappeared tomorrow, would business truth change?
   YES → Governing (OS). You missed something above. Re-run questions 1-3.
   NO → Ergonomic (PM/design/frontend). Build it freely.
```

**When in doubt, the answer to question 7 resolves it.** If the code can vanish and nothing the company considers true changes — it's not governed.

---

## 10 Examples Per Bucket

### Bucket 1 — Governing (OS-owned)

| Rule | Why it's governing | Governing document |
|------|-------------------|-------------------|
| Connection status changes from ACTIVE to PAUSED on recharge expiry | State transition = system truth | CL OS v1.1 |
| CSP loses bonus eligibility after 2 consecutive NON_COMPLIANT cycles | Eligibility change = system truth | Enforcement OS v1.6 + Quality OS v1.8 |
| Settlement amount locks and becomes immutable | Finality boundary = system truth | Compensation OS v1.8 / Appendix A |
| Device custody transfers from Wiom to CSP on activation | Custody change = system truth | Asset Custody OS v1.4 |
| SLA evaluation cycle completes after all 7 domains assessed | Event emission trigger = system truth | Quality OS v1.8 |
| CSP exit initiated after sustained B1 viability failure | Exit trigger = system truth | Exit OS v1.6 |
| Zone capacity cap adjusts based on utilization | Allocation authority change = system truth | Capacity OS v1.0 |
| Complaint escalates to L2 after SLA breach | State transition in complaint lifecycle = system truth | SR OS v1.0 |
| Intervention support disbursement created after capability reset | Money movement = system truth | CI OS v1.0 + Compensation OS v1.8 |
| Recharge expiry timeout is 24 hours | Parameterized threshold = system truth | SPR v1.17 (P76) |

### Bucket 2 — Boundary (flow spec / intake)

| Rule | Why it's boundary |
|------|------------------|
| "Report issue" button routes complaint to SRS intake endpoint | Routing to OS entry point — no truth created |
| QR scan on device routes to ACS custody confirmation flow | Routing to OS entry point |
| Recharge button initiates RH-SPEC-01 flow | Routing to flow spec |
| "Request new connection" routes to CLS REQUESTED state via API | Routing to OS entry point |
| Trust line classification determines INC-SPEC vs RH-SPEC route | Boundary classification — no truth created |
| Admin portal "initiate exit" routes to Exit OS voluntary trigger | Routing to OS entry point |
| CSP app "view SLA" routes to RMS quality-view endpoint | Routing to rendering layer |
| Complaint form determines complaint_type before submission | Pre-routing classification — OS receives the classified input |
| Device return request routes to ACS retrieval flow | Routing to OS entry point |
| "Pay now" button routes to Payment OS settlement execution | Routing to OS entry point |

### Bucket 3 — Rendering (Visibility / RMS / frontend contract)

| Rule | Why it's rendering | Constraint from governance |
|------|-------------------|--------------------------|
| SLA chip color changes at score thresholds | How truth is displayed | Threshold value is SPR-governed. Color choice is yours. |
| Earnings chip shows "updating" when enforcement posture is pending | How propagation delay is displayed | PL-04 mandates this. You implement the rule, you don't choose whether to show it. |
| Suppressed fields don't render for CSP role | What truth is hidden | Visibility OS defines suppression. App removes the component entirely — not "hidden." |
| Settlement date shown in DD-MMM-YYYY format | How truth is formatted | The date is Compensation OS truth. The format is yours. |
| Stale data shows a staleness badge | How data freshness is communicated | PL-03 mandates staleness declaration. Badge design is yours. |
| Wallet shows line-item breakdown vs summary | How financial truth is structured on screen | Amounts are Compensation OS truth. Grouping/layout is yours. |
| Assurance strip chip order on home screen | How truth is spatially arranged | Which chips exist is governed. Where they sit is yours. |
| Historical quality scores shown as chart vs table | How historical truth is presented | Whether CSP can see historical scores at all — Visibility OS. Chart vs table — yours. |
| Push notification wording for enforcement action | How truth is communicated in natural language | The enforcement state is OS truth. The words you use are yours. FP-03: push is advisory. |
| Task card priority ordering in the queue | How tasks are sequenced visually | Task existence and type come from OS. Visual ordering is yours. |

### Bucket 4 — Ergonomic (PM/design/frontend)

| Rule | Why it's ergonomic |
|------|-------------------|
| Save draft on complaint form before submission | Pure convenience — no truth until form is submitted |
| Pull-to-refresh gesture on home screen | Interaction pattern — triggers a sync, doesn't create truth |
| Skeleton loading screen while data loads | Visual placeholder — no data involved |
| Onboarding tutorial for first-time CSP login | Education UX — doesn't change system state |
| Biometric authentication for app login | Device security — doesn't change domain truth |
| Search/filter on connection list | Client-side data manipulation on already-fetched truth |
| Dark mode / font scaling / accessibility | Presentation preference — no truth impact |
| Bottom navigation tab order | App ergonomics — no governance implication |
| "Are you sure?" confirmation dialog on exit request | UX safety net — the exit trigger is OS-governed, the dialog is yours |
| Animation when chip transitions from "updating" to value | Visual polish — the state change is OS truth, the animation is yours |

---

## Common Traps — Rules That Look Ergonomic But Are Governing

These are the dangerous ones. They feel like product decisions. They're actually OS territory.

| What someone proposes | Why it feels safe | Why it's actually governing |
|----------------------|-------------------|---------------------------|
| "Round earnings to nearest ₹10 for cleaner display" | Feels like formatting | Creates a new number. Compensation OS is the economic calculator. The app is not. Rounding is computation, not rendering. |
| "Show 'Good standing' instead of the SLA score" | Feels like better UX | Replaces governed data with an interpretation. If Visibility OS says show the score, show the score. |
| "Cache last-known earnings while new data loads" | Feels like performance optimization | Shows stale economic data without staleness indicator. Violates PL-03 and PL-04. |
| "Add a grace period before showing enforcement notification" | Feels like UX polish | Changes when CSP sees enforcement — may violate Visibility OS timing rules. |
| "Let CSP mark a complaint as resolved from the app" | Feels like natural UX | State transition (complaint → resolved) is SR OS governed. App can't drive ungoverned state transitions. |
| "Compute estimated next settlement from payment history" | Feels like helpful prediction | App is computing derived financial data locally. Only Compensation OS calculates economics. |
| "Show quality score trend from cached historical data" | Feels like useful analytics | If historical scores are role-suppressed (Visibility OS), the trend chart circumvents suppression. |
| "Add a dispute button on enforcement actions" | Feels like natural feature | Creates a new workflow not in any OS state machine. Needs governance decision first. |
| "Let CSP snooze a recharge expiry warning for 2 hours" | Feels like notification management | If snooze delays awareness of a governed state change (PAUSED), it may violate visibility timing. Check Visibility OS. |
| "Show CSP's rank compared to others in their zone" | Feels like motivation feature | **Conditional.** Rank is observational analytics — not authoritative truth. If rank never feeds back into allocation, enforcement, compensation, or any OS decision → safe outside OS (Ergonomic/Rendering). If rank influences system behavior (e.g., higher rank = more allocations) → Governing, needs OS amendment. Ask: does this data feed back into any system decision? |

**When you catch yourself reframing a governed rule as a UX improvement — that's the signal to stop and classify.**

---

## Derived Analytics and Frontend Computation

Two clarifications that prevent over-governance:

### Derived analytics can live outside OS

Observational data like rankings, trends, averages, and insights can live outside the OS architecture — IF they do not feed back into any system decision.

| Derived analytic | Safe outside OS? | Why |
|-----------------|:----------------:|-----|
| CSP rank by quality score in zone | ✅ Yes (if display-only) | Observational. Not feeding allocation or enforcement. |
| Average settlement time trend | ✅ Yes | Historical observation. Not changing settlement logic. |
| "You're in the top 20% of CSPs" badge | ✅ Yes (if display-only) | Motivational display. Not affecting system behavior. |
| Quality score used to auto-adjust allocation weight | ❌ No | Feeds back into D&A OS routing. This is governing. |
| CSP rank used to determine bonus tier | ❌ No | Feeds back into Compensation OS. This is governing. |

**The test:** Does this derived data feed back into any OS decision (allocation, enforcement, compensation, eligibility, exit)? YES → governing, needs OS. NO → safe outside.

### Frontend may compute display-only values

The app may compute values from received data for display purposes. It must NOT compute authoritative or economic truth.

| Frontend computation | Allowed? | Why |
|---------------------|:--------:|-----|
| Countdown timer to recharge expiry | ✅ Yes | Display computation from a received timestamp |
| Grouping connections by zone | ✅ Yes | Client-side reorganization of received data |
| Sorting tasks by date | ✅ Yes | Client-side ordering of received data |
| Formatting ₹565 as "₹565.00" | ✅ Yes | Display formatting of received value |
| Calculating percentage from two received numbers | ✅ Yes | Display math from received data |
| Summing individual settlements to show "total earned" | ❌ No | Economic computation. Compensation OS owns totals. |
| Rounding ₹547.32 to ₹550 | ❌ No | Creates a new number. The governed number is ₹547.32. |
| Estimating next settlement from historical pattern | ❌ No | Economic prediction. Only Compensation OS calculates economics. |
| Computing days until enforcement clears based on pattern | ❌ No | Enforcement timeline is OS-governed, not app-predicted. |

**The line:** Transform for display → allowed. Create new authoritative or economic values → forbidden.

---

## Ticket Classification

Every ticket in the sprint backlog gets this before entering sprint planning:

| Field | What to fill |
|-------|-------------|
| **Rule type** | Governing / Boundary / Rendering / Ergonomic |
| **Owner artifact** | Which OS, flow spec, visibility contract, or "UI spec" |
| **Implementation layer** | OS + backend / flow spec + gateway / RMS + frontend / frontend only |
| **Source-of-truth tag** | OS-owned / Flow-owned / RMS-owned / UI-owned |

### Example backlog

| Ticket | Rule type | Owner artifact | Layer | SOT tag |
|--------|-----------|---------------|-------|---------|
| Earnings chip shows "updating" until current cycle settles | Rendering | Scaffold PL-04 / Visibility OS | RMS + frontend | RMS-owned |
| CSP request expires after 24h → REJECTED | Governing | CL OS v1.1 / SPR P76 | OS + backend | OS-owned |
| "Device pickup" request routes to ACS intake | Boundary | RH-SPEC-02 | App + gateway | Flow-owned |
| Field label says "Pending review" | Ergonomic | UI spec | Frontend only | UI-owned |
| Wallet shows line-item breakdown | Rendering | Compensation OS (data) / UI spec (layout) | RMS + frontend | RMS-owned (data), UI-owned (layout) |
| Pull-to-refresh on home screen | Ergonomic | None | Frontend only | UI-owned |
| Settlement amount display | Rendering | Compensation OS (amount) / UI spec (format) | RMS + frontend | OS-owned (amount), UI-owned (format) |
| Dispute button on enforcement | ❌ BLOCKED | No OS state machine for disputes | Cannot enter sprint | Escalate |

**Gate rule:** If a ticket cannot be classified, it does not enter the sprint. If it's classified as Governing and the OS rule doesn't exist yet, it's BLOCKED until a governance decision is made.

---

## The No-Silent-Creation Policy

This is the enforcement mechanism. One rule:

**If you are about to code something that affects what the company would say is true — and you cannot point to the specific OS rule, ESR event, or SPR parameter that authorizes it — STOP.**

You must either:
1. Map it to an existing OS rule (find the section, cite it), or
2. Raise a governance question to the architecture governor

You may NOT:
- Implement it and "document it later"
- Implement it as a "temporary workaround"
- Implement it in the frontend assuming "backend will govern it eventually"
- Implement it and call it a "product decision"

### When to escalate (precise triggers)

Do NOT escalate every uncertainty. Escalate ONLY if:

| Trigger | Why it needs governance |
|---------|----------------------|
| New state is being created that no OS defines | State creation is OS territory |
| Money, eligibility, or entitlement changes | Economic rules are OS territory |
| A new canonical event is needed | ESR amendment required |
| A workflow is being built that isn't in any OS state machine | New state machine = new OS scope |

Everything else — proceed. If it's clearly Rendering or Ergonomic, build it. Don't escalate display formatting, navigation choices, or client-side sort order. The escalation path exists for truth creation, not for UX decisions.

### The Shadow OS Test

This catches the most dangerous pattern: logic that lives only in the frontend, creating a parallel governance system the backend doesn't know about.

```
SHADOW OS TEST:

If this logic exists only in the frontend,
and the backend is completely unaware of it,
would system behavior change if a different
frontend (web, admin portal, API client) was used?

YES → This is a shadow OS. Move the rule to the backend / OS.
NO  → Safe. The logic is truly display-only.
```

**Examples:**

| Logic | Shadow OS? | Why |
|-------|:----------:|-----|
| Frontend hides the "request connection" button after 5pm | ✅ Yes | A different client (API, admin portal) wouldn't have this restriction. Business rule living only in app. |
| Frontend shows earnings rounded to ₹10 | ✅ Yes | A different client would show the real number. The app is creating a parallel version of truth. |
| Frontend blocks complaint submission if CSP has an open complaint | ✅ Yes | Backend doesn't enforce this. A different client could submit. This is eligibility logic in the wrong layer. |
| Frontend shows a countdown timer to recharge expiry | ❌ No | Backend knows the expiry time. Timer is display computation. Any client could compute the same countdown. |
| Frontend sorts tasks by urgency | ❌ No | Backend provides all tasks. Sorting is client-side display. Different clients sort differently — that's fine. |
| Frontend shows "Good standing" label for scores above 80 | ⚠️ Depends | If the label is defined in Visibility OS → No (governed rendering). If the frontend invented the threshold → Yes (shadow OS creating a new classification). |

**The shadow OS test should run on every Rendering and Boundary rule.** If the answer is YES, the rule must move to the backend. If YES and no OS covers it, escalate to the architecture governor.

**Default when in doubt:** Do not place the rule in the app. It is safer to under-implement and escalate than to create shadow governance that will need to be unwound later.

---

## Source-of-Truth Tags in Code and Schema

Every field in the API schema contract and every component in the frontend should carry a tag:

```
// Schema contract example
{
  "connection_status": {
    "value": "ACTIVE",
    "sot": "OS",           // OS-owned truth — CL OS v1.1
    "source_service": "CLS"
  },
  "sla_score": {
    "value": 82,
    "sot": "OS",           // OS-owned truth — Quality OS v1.8
    "source_service": "QS",
    "suppression": "R1:hidden, R2:visible"  // Visibility OS rule
  },
  "chip_status": {
    "value": "updating",
    "sot": "RMS",          // RMS rendering rule — Scaffold PL-04
    "source_service": "RMS"
  },
  "display_format": {
    "value": "DD-MMM-YYYY",
    "sot": "UI",           // UI-owned — no governance
    "source_service": null
  }
}
```

```
// Frontend component example
<EarningsChip
  sot="RMS"               // rendering rule — PL-04 governs the "updating" behavior
  value={earnings}         // OS-owned — Compensation OS v1.8
  status={chipStatus}      // RMS-owned — derived from upstream event freshness
  displayFormat="currency" // UI-owned — product decision
/>
```

When an engineer sees `sot="OS"` on a field, they know: I render this exactly as received. I do not transform, round, interpret, or cache without staleness handling. When they see `sot="UI"`, they know: this is mine to decide.

---

## The Hierarchy

```
OS decides WHAT IS TRUE
    ↓
Visibility OS decides WHAT CAN BE SEEN
    ↓
Flow specs decide HOW INPUT REACHES TRUTH
    ↓
RMS / renderer decides HOW TRUTH IS PRESENTED
    ↓
Product decides ERGONOMICS AND CONVENIENCE
    ↓
Engineering decides INTERNAL IMPLEMENTATION
```

No layer overrides the layer above it. Ever.

---

## Quick Reference — Pin This

```
BEFORE BUILDING ANY FEATURE, ASK:

  "If this code disappeared tomorrow,
   would business truth change?"

  YES → It's governed. Find the OS. Don't invent rules.
  NO  → Build it. It's yours.

WHEN CLASSIFYING A TICKET:

  Truth rule      → Governing  → OS owns it
  Routing rule    → Boundary   → Flow spec owns it
  Display rule    → Rendering  → Visibility/RMS owns it
  Convenience     → Ergonomic  → You own it

WHEN IN DOUBT:

  Don't put the rule in the app.
  Escalate to architecture governor.
  Safer to under-build than to create shadow governance.
```

---

## Version History

| Version | Date | Change |
|---------|------|--------|
| v1.0 | 2026-03-17 | Initial. Merged framework: consultant's 4-bucket taxonomy + 7-question placement test + architecture governance's common traps table, worked examples, and sprint integration. Source-of-truth tags, no-silent-creation policy, ticket classification format. |
| v1.1 | 2026-03-17 | Consultant review — 6 refinements: (1) Rendering split into governed rendering (non-negotiable) and product rendering (free). (2) Boundary guard added — boundary cannot transform meaning or create derived state. (3) Derived analytics rule — observational data (ranks, trends) safe outside OS if they don't feed back into system decisions. (4) Frontend computation clarified — display-only computation allowed, authoritative/economic computation forbidden. (5) Escalation triggers tightened — escalate only for new state, money/eligibility, new events, or ungoverned workflows. (6) Shadow OS Test added — catches logic living only in frontend that creates parallel governance. |
