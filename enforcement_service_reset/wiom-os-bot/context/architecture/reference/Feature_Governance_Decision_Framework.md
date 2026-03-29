# Feature Governance Decision Framework

**Purpose:** When a PM or engineer is building a feature in the CSP app or admin portal, this document tells them: is this decision governed by an OS, or is it yours to make?
**Audience:** Product managers, frontend engineers, backend engineers, designers
**Applies to:** Every screen, component, interaction, and data display in the CSP app and admin portal
**Date:** March 2026

---

## The Core Principle

The CSP app is a **renderer of governed state**. It does not create truth. It does not compute truth. It does not decide what truth to show. It receives state from the backend (which is governed by OSes) and renders it according to rules (which are governed by Visibility OS and the Scaffold).

This means:

**The app never decides what data means.** If the backend says the CSP's posture is BONUS_SUSPENDED, the app shows BONUS_SUSPENDED. The app does not interpret that as "warning" or "danger" on its own — the interpretation rules are in Visibility OS.

**The app never decides what data to hide.** If the backend omits a field from the API response (because Visibility OS suppression removed it), the app renders without it. The app does not have its own suppression logic.

**The app never computes derived state.** If the app needs to show "earnings this cycle," it receives that number from Compensation Service. It does not sum up individual transaction amounts locally. The app is not an economic calculator.

---

## The Three Zones

Every product/engineering decision during app build falls into exactly one of three zones:

### Zone 1: OS-Governed (you cannot change this)

These decisions are locked in an OS, the ESR, the SPR, or the Scaffold. Changing them requires a formal amendment process. You do not have the authority to override them during build.

**How to recognize Zone 1:**
- The decision involves what data exists (states, events, transitions)
- The decision involves what a CSP is allowed to see or not see
- The decision involves how money is calculated, locked, or settled
- The decision involves when an enforcement action triggers
- The decision involves a threshold, timeout, limit, or cap
- The decision involves which service owns which data

**Examples:**

| Decision | Governed by | Why you can't change it |
|----------|-----------|----------------------|
| What states a connection can be in | CL OS v1.1 §4 | State machine is locked. You can't invent a new state. |
| Whether a CSP sees their raw quality score | Visibility OS v1.2 signal_visibility_matrix | Suppression rules are locked. If the field is suppressed, it doesn't reach the app. |
| What the SLA score threshold is for "degraded" | SPR v1.17 (Quality OS params) | Parameter is registered. Change requires SPR amendment. |
| When SETTLEMENT_LOCKED fires | Scaffold Appendix A §A.3 | Finality boundary is governance-locked. |
| Whether the earnings chip shows "updating" when enforcement posture is pending | Scaffold v2.2 PL-04 | Economic chip propagation rule is locked. |
| What fields are in the CONNECTION_ACTIVATED event | ESR v2.6 | Event schema is locked. Adding a field requires ESR amendment. |
| Whether a CSP can see another CSP's data | Visibility OS v1.2 (RLS) | Row-level security is locked. |
| How long a recharge-expired pause lasts before deactivation | SPR v1.17 P76 | Timeout parameter is registered. |

**What to do when you're in Zone 1:**
Read the governing document. Implement exactly what it says. If you think it's wrong, raise it as a governance question — don't silently reinterpret.

---

### Zone 2: Product-Governed (you decide, but within constraints)

These decisions are yours to make, but they must not contradict any OS rule. They are product and design decisions that affect how governed state is presented, not what the state is.

**How to recognize Zone 2:**
- The decision involves how to display governed data (layout, color, typography, animation)
- The decision involves interaction patterns (tap targets, swipe gestures, navigation flow)
- The decision involves information hierarchy (what's prominent vs secondary on a screen)
- The decision involves copy and language (how to express a state in Hindi/English)
- The decision involves progressive disclosure (how much detail to show before drill-down)
- The decision involves empty states (what to show when no data exists yet)

**But with these constraints:**

| Constraint | Source | What it means |
|-----------|--------|--------------|
| No inference from absence | Scaffold PL-01 / RM-06 | If no data exists for a field, show "no data" or nothing. Do not compute or infer a value. |
| Suppressed = absent | Scaffold PL-02 | If the backend omits a field, the UI must not have a placeholder for it. Not "hidden" — the component doesn't render. |
| Stale = declared | Scaffold PL-03 | If data is stale, the UI must show a staleness indicator. Do not show stale data as if it's current. |
| Updating = explicit | Scaffold PL-04 | If an economically coupled chip's upstream data is pending, show "updating" — not previous cycle's value. |
| Advisory push only | Scaffold FP-03 | Push notifications tell the device to sync. They do not carry authoritative data. The app renders from the synced cache, not from push payload. |
| State-driven rendering | CSP App Design Framework | The app renders from a state object (SQLite cache). It does not maintain its own parallel state. Screen = f(state). |

**Examples:**

| Decision | Zone 2 (your call) | Constraint (from Zone 1) |
|----------|-------------------|------------------------|
| Color of the SLA chip when score is below threshold | Your design choice — red, orange, whatever communicates urgency | The threshold itself is SPR-governed. You don't pick the threshold. |
| Whether to show a progress bar or a percentage for settlement | Your UX choice | The settlement amount and status come from Payment OS. You render, not compute. |
| How many task cards to show before "load more" | Your UX choice | The task prioritization logic is from the task engine (CL OS + D&A OS). You control pagination, not ordering. |
| Hindi copy for "Your recharge has expired" | Your copy choice | The state (PAUSED due to RECHARGE_EXPIRED) is from CL OS. You choose words, not meaning. |
| Animation when a chip transitions from "updating" to a value | Your design choice | The transition from "updating" to a value is triggered by the backend event arriving. You animate it. |
| Whether wallet shows a graph or just numbers | Your design choice | The numbers come from Compensation OS. You choose presentation format. |
| Screen layout for the assurance strip | Your design choice | Which chips exist and what they show is governed. Where they sit on screen is yours. |
| Empty state for "no active connections" | Your design/copy choice | Whether a CSP has active connections is CL OS truth. What the empty screen looks like is yours. |

**What to do when you're in Zone 2:**
Make the product decision. Document it in the feature spec. No governance review needed — but it must not contradict any Zone 1 rule. If you're unsure whether your decision touches Zone 1, use the decision test below.

---

### Zone 3: Engineering-Governed (you decide, no constraints from OS)

These decisions are pure implementation. No OS, parameter, or governance rule applies. They are internal engineering choices that don't affect what the user sees or what the system means.

**How to recognize Zone 3:**
- Internal code structure (class names, patterns, module organization)
- Performance optimization (caching strategy, lazy loading, prefetch)
- Network handling (retry logic, offline queue, sync frequency)
- Build tooling (CI/CD, testing framework, linting rules)
- Device compatibility (Android API level, screen density handling)
- Local storage schema (SQLite table structure for the cache)

**Examples:**

| Decision | Why it's Zone 3 |
|----------|----------------|
| Whether to use Room or raw SQLite for the cache | Internal implementation — doesn't affect governed data |
| Retry strategy for failed API calls | Network reliability — doesn't change what data means |
| Whether to use Jetpack Compose or XML layouts | UI framework — doesn't affect governed behavior |
| Image compression for CSP profile photos | Performance — no governance implication |
| How often to poll for updates (between push notifications) | Network optimization — FP-05 says missed push just delays awareness |
| Which testing framework to use | Build tooling — engineering-owned per Scaffold §9 |

**What to do when you're in Zone 3:**
Make the engineering decision. No documentation needed beyond normal engineering practices.

---

## The Decision Test

When you're unsure which zone a decision belongs to, run this 4-question test. Go in order. Stop at the first "yes."

```
Q1: Does this decision change what data exists or what it means?
    YES → Zone 1. Stop. Read the governing OS.
    NO  → Continue.

Q2: Does this decision change what a CSP can see or not see?
    YES → Zone 1. Stop. Read Visibility OS.
    NO  → Continue.

Q3: Does this decision change how governed data is displayed,
    worded, laid out, or interacted with?
    YES → Zone 2. Your call, but check constraints table above.
    NO  → Continue.

Q4: Does this decision affect only internal implementation
    with no user-visible or data-meaning impact?
    YES → Zone 3. Your call, no constraints.
    NO  → You've likely missed something. Ask the architecture governor.
```

### Worked examples

**"Can we show a CSP's rank compared to other CSPs in their zone?"**

Q1: Does this change what data exists? → It creates NEW data (a rank). The rank doesn't come from any OS. → Who computes it? If the backend computes it, which OS owns it? Rank is not a state in any OS. It's not an event. It's not a parameter. → **This is a new data point that no OS governs.** It cannot be added without a governance decision. Either: (a) it becomes a Visibility OS projection with explicit rules about who sees it, or (b) it's rejected as outside the governed architecture. → **Zone 1 — escalate to architecture governor.**

**"Can we show a countdown timer on the recharge expiry warning?"**

Q1: Does this change what data exists? → No. The expiry time comes from CL OS (RECHARGE_EXPIRED event has a timestamp). The timer just counts down to a known time.
Q2: Does this change what a CSP sees? → No. They already see the expiry. The timer is a rendering choice.
Q3: Does it change how governed data is displayed? → Yes. It's a rendering of the expiry timestamp as a countdown.
→ **Zone 2.** Your design choice. The expiry time is governed. The countdown display is yours. Constraint: if the expiry time changes (recharge confirmed), the timer must reflect the new state immediately (state-driven rendering).

**"Can we show pending deductions in red on the wallet screen?"**

Q1: Does this change what data exists? → No. Pending deductions come from Compensation OS.
Q2: Does this change what a CSP sees? → No. They see deductions regardless of color.
Q3: Does it change how governed data is displayed? → Yes. Color is a display choice.
→ **Zone 2.** Your design choice. Constraint: the deduction amount is Compensation OS truth. You choose the color. You don't choose the number.

**"Can we let a CSP snooze an enforcement notification for 24 hours?"**

Q1: Does this change what data exists? → Does "snooze" change the enforcement posture? No — the posture is still BONUS_SUSPENDED regardless of whether the CSP has seen the notification.
Q2: Does this change what a CSP sees? → It delays when they see it. → Does Visibility OS have a rule about notification timing? → If enforcement notifications have a mandatory delivery SLA in the OS, snoozing could violate it.
→ **Borderline Zone 1/Zone 2.** Check Enforcement OS and Visibility OS for notification delivery requirements. If no mandatory timing rule exists, this is Zone 2 (your UX choice). If a timing rule exists, this is Zone 1 (you can't override it).

**"Can we add a 'refer a friend' feature for CSPs?"**

Q1: Does this change what data exists? → It creates new data (referral records, rewards). No OS governs referrals.
Q2: Does this change what a CSP sees? → Yes — new screen, new data.
→ **This is a new feature with no governing OS.** It doesn't violate any existing OS, but it's also not governed. → **Decision needed: does this need an OS?** If referrals affect compensation (bonus for referral), it touches Compensation OS and needs a governance amendment. If it's purely a marketing feature with no economic consequence, it can live outside the OS architecture as a standalone product feature — but it must not write to any governed service's state.

---

## Rules That Can Live Outside OSes

Not everything needs an OS. Here's what can legitimately exist outside the OS architecture:

### What can live outside

| Category | Examples | Why it's okay |
|----------|---------|--------------|
| Pure presentation logic | Screen layouts, animations, color schemes, typography, navigation patterns | No domain truth involved |
| Marketing features | Referral programs, gamification, badges, streaks | As long as they don't affect governed economics (Compensation OS) or governed visibility (Visibility OS) |
| Communication templates | SMS copy, push notification wording, email formatting | The trigger is governed (which event fires the notification). The words are product-owned. |
| Analytics and tracking | Screen view tracking, funnel analytics, engagement metrics | Read-only observation of user behavior. No domain state change. |
| Onboarding UX | Tutorial screens, tooltips, first-time-user flows | How the CSP learns the app. Doesn't change what the app does. |
| Accessibility features | Font scaling, screen reader support, high contrast mode | How governed data is rendered for accessibility. Doesn't change data. |
| Device-specific behavior | Camera for QR scanning, GPS for location verification, biometric for login | Device capabilities used by the app. Not domain logic. |

### What CANNOT live outside (common traps)

| Trap | Why it seems okay | Why it's actually governed |
|------|-------------------|--------------------------|
| "Let's add a grace period before showing enforcement" | Feels like UX polish | Changes when the CSP sees enforcement — touches Visibility OS timing rules |
| "Let's round earnings to the nearest ₹10 for simplicity" | Feels like display formatting | Changes the number the CSP sees — the governed number comes from Compensation OS. Rounding is a new computation. |
| "Let's show 'Good standing' instead of the actual SLA score" | Feels like better UX | Replaces governed data (score) with an interpretation. If Visibility OS says show the score, show the score. If it says show a label, show the label it defines. |
| "Let's cache the last known earnings and show them while loading" | Feels like performance optimization | Shows stale economic data without a staleness indicator — violates PL-03 and PL-04 |
| "Let's let the CSP mark a complaint as resolved from the app" | Feels like a useful feature | State transition (complaint → resolved) is governed by SR OS. The app can't drive state transitions that aren't in the OS state machine. |
| "Let's compute estimated next settlement from the pattern" | Feels like helpful prediction | App is computing derived financial data locally. Compensation OS is the economic calculator. The app is not. |
| "Let's show a quality score trend chart from historical data" | Feels like useful analytics | If historical quality scores are suppressed for the CSP's role (Visibility OS), the trend chart circumvents suppression. |
| "Let's add a 'dispute' button on enforcement actions" | Feels like natural UX | Creates a new workflow. Does SR OS handle disputes? Does Enforcement OS have a dispute state? If not, this needs a governance decision before building. |

### The test for "can this live outside?"

```
Does this feature:
  1. Create, modify, or derive domain state?         → NO, it can't live outside
  2. Affect what a CSP sees of governed data?         → NO, it can't live outside
  3. Affect when a CSP sees governed data?             → NO, it can't live outside
  4. Touch money (calculation, display, settlement)?  → NO, it can't live outside
  5. Create a new workflow not in any OS state machine? → MAYBE — escalate

If all five are NO → it can live outside. Build it as a product feature.
If any are YES → it's governed. Find the OS. Follow the rules.
```

---

## The Practical Mechanism: Feature Classification Gate

During the build phase, every feature (screen, component, interaction, API endpoint) should be classified before work begins. This takes 5 minutes per feature and prevents weeks of rework.

### Feature classification card

For every feature in the sprint backlog:

```
Feature: [name]
Description: [one line]

Zone classification:
  □ Zone 1 (OS-governed) — governing OS: ___________
  □ Zone 2 (product-governed) — constraints checked: ___________
  □ Zone 3 (engineering-governed) — no constraints apply

If Zone 1:
  - Governing OS section: §___
  - Events involved: ___________
  - Parameters involved: P___
  - Visibility rules: ___________

If Zone 2:
  - Constraints checked against: PL-01 / PL-02 / PL-03 / PL-04 / FP-03 / state-driven-rendering
  - Any constraint applies? □ Yes (which: ___) □ No

Decision test run: □ Yes
Classified by: ___________
Reviewed by: ___________ (architecture governor review required only for Zone 1)
```

### Who reviews what

| Zone | Who classifies | Who reviews | Approval needed? |
|------|---------------|------------|-----------------|
| Zone 1 | PM or engineer | Architecture governor (Satyam) | Yes — before build begins |
| Zone 2 | PM or engineer | Product lead | No formal approval — constraint check is self-service |
| Zone 3 | Engineer | No review needed | No |

### When classification happens

**Before sprint planning.** Not during. Not after. Every feature in the upcoming sprint is classified in the grooming session. Any Zone 1 feature that hasn't been verified against the governing OS does not enter the sprint.

This is one additional column in the backlog:

```
| Feature | Zone | Governing doc | Constraint check | Sprint-ready? |
|---------|------|--------------|-----------------|---------------|
| Wallet balance display | Z2 | Compensation OS (data) | PL-03 staleness ✓ | ✅ |
| Dispute button on enforcement | Z1 | Enforcement OS / SR OS | Not in state machine | ❌ BLOCKED |
| Earnings trend chart | Z1 | Visibility OS | Suppression check needed | ❌ PENDING |
| Task card animation | Z3 | None | None | ✅ |
| Countdown timer on recharge | Z2 | CL OS (data), none (display) | State-driven rendering ✓ | ✅ |
```

---

## Summary: The Hierarchy

```
OS says WHAT IS TRUE (states, events, invariants, parameters)
    ↓
Visibility OS says WHAT CAN BE SEEN (suppression, role visibility)
    ↓
Scaffold says HOW TRUTH IS PROTECTED (guards, conformance, boundaries)
    ↓
Product decides HOW TRUTH IS PRESENTED (layout, copy, interaction, UX)
    ↓
Engineering decides HOW IT'S BUILT (code, performance, tooling)
```

No layer may override the layer above it. Product cannot override Visibility OS. Engineering cannot override the Scaffold. The app cannot override any OS.

The app's job is to make governed truth **clear, accessible, and actionable** for the CSP — not to reinterpret, approximate, or editorialize it.

When in doubt: the OS is right. If the OS seems wrong, amend the OS — don't build around it.

---

## Version History

| Version | Date | Change |
|---------|------|--------|
| v1.0 | 2026-03-17 | Initial. Three-zone model (OS-governed, product-governed, engineering-governed). Decision test (4 questions). Feature classification gate. "Can it live outside" test (5 questions). Common traps table. Worked examples. Sprint integration mechanism. |
