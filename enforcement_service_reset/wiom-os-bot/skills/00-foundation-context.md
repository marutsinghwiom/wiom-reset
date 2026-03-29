# SKILL: Foundation Context Absorption

**Purpose:** Deterministic protocol for any AI agent to build correct base understanding of Wiom's system before working on OS domains, architecture, or code.

**When to use:** Start of ANY session that touches `wiom-os-bot/context/`. Load this BEFORE reading any OS, architecture, governance, or build-spec file.

**Context cost:** This skill replaces ~200KB of raw document reading with structured absorption + targeted verification.

---

## SKILL STRUCTURE

Every step follows X→Y→Z within the step. Steps are sequential — do not start Step N+1 until Step N's Z passes.

```
X = CONTEXT    → What to absorb (files, sections, scope)
Y = INSTRUCT   → How to absorb (processing rules, focus areas, skip rules)
Z = VERIFY     → Did absorption succeed? (expected output + checks)
```

**If context is tight:** Read Z sections directly as compressed truth. Skip raw file reads.
**If context is available:** Follow X→Y→Z fully. Y focuses your reading. Z confirms correctness.

---

## STEP 1: ROOT — Vision, Constitution, Execution Doctrine

### X — Context

Files (read in this order):
1. `context/root/L1.1 — ROOT — Vision to Strategy.txt`
2. `context/root/L1.2 — ROOT — Preamble.txt`
3. `context/root/L1.3 — ROOT — Doctrines.txt`

Scope: WHY Wiom exists, what must always be true, what the flywheel needs.

### Y — Instructions

**L1.1 (Vision):** Read for narrative only. Extract 5 things: the problem Wiom solves, what the product is today, the future direction, the scale target, and the core insight about product-market fit. Skip emotional/marketing language.

**L1.2 (Preamble):** This is the constitution — read carefully. Do three extractions:
1. Find §4 "Model Truths." There are exactly 5 categories (Platform, Product, Financial, Operational, Bharat). Extract every bullet under each category verbatim.
2. Find §5 "How We Decide." Extract the 3-question Rs10 Filter AND the 5-fold Wiom Test names.
3. Find §6 "Founder Sign-Off." Extract the governance rule about who can change model truths.

Skip: §1-3 (duplicates L1.1 narrative), §7-8 (innovation freedom — implied by model truths), closing thought.

**L1.3 (Doctrines):** Extract the flywheel structure. There are exactly 3 sections:
1. "For the Flywheel to Start" — count the conditions (should be 7). Extract each as one line.
2. "For Speed" — count (should be 6). Extract each as one line.
3. "For Direction" — count (should be 2). Extract each as one line.

Skip: Sub-explanations under each condition. Extract the condition headline only.

### Z — Verification

**Expected output from L1.1:**
- Problem: Information locked behind paywalls for most Indians — expensive data plans, daily limits, bundled OTTs
- Today: Unused internet capacity via local operators. Users pay only for what they need. No lock-ins.
- Future: Internet + Information + Curation. Sachetized content (Rs1/chapter, Rs5/movie, Rs10/skill)
- Scale: 50 crore Indians by 2030
- Core insight: "Infrastructure exists. Demand exists. What's broken is product-market fit with people's cash flow." Unbundling + sachetizing + democratizing.

**Expected output from L1.2:**
- Platform Truths: Platform-first (don't own infra), neutrality (no supplier bias), open protocols (no custom integrations)
- Product Truths: Pay-as-you-go core, unbundling as design principle, curation is future
- Financial Truths: Low ARPU x High Volume, routers are capex, ROCE matters
- Operational Truths: Automate everything (AI default), 90%+ self-service
- Bharat Truths: Build for middle India, not metros
- Rs10 Filter: (1) Helps someone with Rs10? (2) True to model truths? (3) Scales to 100+ towns?
- 5-fold Test: Dream, Scale, Platform, Bharat, Automation
- Governance: Model truths require FOUNDER SIGN-OFF to change. Pilots can stretch temporarily but don't alter them.

**Expected output from L1.3:**
- Start (7): Partners earn money, product fits cash flow, tech enables connectivity, routers generate ROCE, service exceeds expectations, QoS is consistent, personalization matches supply/demand
- Speed (6): Zero-touch self-serve, designed-for-scale, automated ops, compounding economics, talent efficiency, quality control
- Direction (2): Common purpose (50 crore dreams), user-centric + data-informed

**Verification questions (must answer correctly before proceeding to Step 2):**
- [ ] What does Wiom sell today? → Unlimited internet access via local operators, pay-as-you-go
- [ ] Who owns the infrastructure? → Partners/local operators. Wiom is platform, not infra owner
- [ ] What is the Rs10 filter? → 3 questions (recite them)
- [ ] Can a team change a Model Truth without founder approval? → NO
- [ ] What is the flywheel's starting condition? → Partners must make money

---

## STEP 2: RESET — Systems Thinking + Push-to-Pull Paradigm

### X — Context

Files (read in this order):
1. `context/reset/L2.1 — RESET — Systems Thinking Leverage Points.txt`
2. `context/reset/L2.2 — RESET — Push to Pull Context.txt`

Scope: The paradigm shift from push to pull. Theoretical framework (Meadows) + operational mandate.

### Y — Instructions

**L2.1 (Meadows):** This is the full Donella Meadows paper on leverage points — reference material only. Do NOT read deeply. Extract ONLY: the 12-level hierarchy list (find the numbered list near the beginning), then map each level to Wiom's old vs new operating position. The paper itself explains each level with examples — skip these unless a level is unclear.

**L2.2 (Push to Pull):** This is the operational mandate. Read carefully. Extract in this order:
1. Find §1 "The Problem" — extract the 3 structural distortions that push created.
2. Find the Push vs Pull comparison table — extract the full table.
3. Find §9 "Litmus Test" — extract the 3 questions verbatim.
4. Find the core principle about silence and data.
5. Find §11 on PayG — extract the one-line connection between PayG and pull.
6. Find §13 "Migration Protocol" — extract timeline and the 20% threshold rule.
7. Find §7 "Slope" — extract the definition and how to read slope (4 combinations of slope + height).

Skip: Role-specific translations (§15), operating boundaries (§16), circuit breaker details, common gray zone examples. These are operational, not foundational.

### Z — Verification

**Expected output — Meadows mapping:**
```
WEAK (where Wiom WAS):
  12-9: Parameters, buffers, structures, delays
  = Discounts, targets, CAC goals, install incentives

STRONG (where Wiom IS NOW):
  6: Information flows     = App truth, transparency, signal clarity
  5: Rules                 = No persuasion, no exceptions, OS governance
  4: Self-organization     = System evolves its own structure
  3: Goals                 = NUT (natural usage truth), not install counts
  2: Paradigm              = Pull, not push
```

**Expected output — Push to Pull:**

3 distortions:
1. Signal corruption — couldn't tell if users truly wanted the product
2. Partner dependency — income came from Wiom effort, not user behavior
3. False PMF confidence — growth was human-supported, not product-driven

Paradigm shift table:
| Dimension | Push (old) | Pull (new) |
|---|---|---|
| Demand source | Humans generate | Product generates |
| Weak signals | Sales rescues | Silence = valid signal |
| Success metric | Growth | Truth |
| Churn | Failure | Feedback |
| Partners | Protected by Wiom effort | Exposed to reality |
| Optimization | Height (numbers) | Slope (rate of improvement) |

Litmus test:
1. Would this be needed if the product were perfect? (No = push)
2. Does this generate signal or suppress it? (Suppresses = push)
3. If we stopped this, would behavior change? (Yes = push dependency)

Core principle: "Silence is data. We do not fill silence with push. We read it."

PayG link: Without pay-as-you-go, users are locked into plans that need "managing" — and management is push.

Migration: Jan 26 - Jun 30, 2026. 20% decline = migration cost, not failure. Never revert to push.

Slope reading:
- Flat slope + low height = Product problem
- Positive slope + low height = System working, give it time
- Negative slope + high height = Push residue burning off (expected)
- Negative slope + low height = Red flag, trigger circuit breaker

**Verification questions (must answer correctly before proceeding to Step 3):**
- [ ] Why did Wiom move from push to pull? → 3 distortions (name them)
- [ ] What Meadows levels was Wiom at before? → 12-9 (parameters, targets, incentives)
- [ ] What levels is Wiom at now? → 5-2 (rules, information flows, goals, paradigm)
- [ ] What does "slope over height" mean? → Optimize rate of improvement, not absolute numbers
- [ ] Apply litmus test: "Partner complains about low leads, so we give extra leads artificially." → PUSH (suppresses signal, creates dependency)

---

## STEP 3: PARTNER — JTBD, System Component, 11 Primitives

### X — Context

Files (read in this order — L3.4 MUST come before L3.5):
1. `context/partner/L3.1 — PARTNER — Partner 101 JTBD.txt`
2. `context/partner/L3.2 — PARTNER — Wiom Model Context.txt`
3. `context/partner/L3.3 — PARTNER — Partner as System Component.txt`
4. `context/partner/L3.4 — PARTNER — Primitives Framework.txt`
5. `context/partner/L3.5 — PARTNER — Primitives Locked.txt`

Scope: WHO partners are (LCOs), how the business model works, the partner-as-system-component framing, and all 11 locked primitives.

### Y — Instructions

**L3.1 (JTBD):** Two halves — interview learnings then JTBD framework. Extract in this order:
1. From §1 "Common Trends" — extract the one-line partner reality summary.
2. From §10 "Final Synthesis" — extract the 3-level JTBD in partner language (Hindi + English).
3. From the JTBD hierarchy section — extract the 4-level stack (consequence → JTBD → beliefs → system).
4. Find the "one last sanity line" — extract verbatim.

Skip: Individual interview verbatims, city-by-city breakdowns, April Dunford positioning discussion. These inform the JTBD but are not the JTBD.

**L3.2 (Model Context):** Extract the business model structure:
1. What partner provides vs what Wiom provides (find the two lists).
2. What partner does NOT do (find the explicit list with ❌ markers).
3. Economics: per-recharge payout, breakeven timeline.
4. Risk allocation table (who bears what).
5. The analogy conclusion: "Uber for [X] + Airbnb for [Y]."

Skip: The full 80-row Uber comparison table, the Airbnb detailed analysis, the "where analogy breaks" sections. The conclusion matters, not the derivation.

**L3.3 (System Component):** This is the philosophical cornerstone. Extract:
1. The core distinction: "Customer = whom the system serves. Partner = whom the system uses to serve."
2. The JTBD translation: Customer JTBD → objectives. Partner JTBD → constraints.
3. The friction rule: what kinds of friction are OK vs NEVER OK.
4. The engine/driver analogy.
5. The one-sentence lock.

Skip: Extended examples, scenario walkthroughs, the "Partner Operating Model (Principles Only)" section near the end (it repeats what L3.4 covers more precisely).

**L3.4 (Framework):** Extract the evaluation machinery:
1. The language lock ("connections" not "customers").
2. The 3-tier objective hierarchy (Tier 1, 2, 3 — what each maximizes/constrains).
3. All 10 binary constraints: F1-F4, E1-E3, S1-S3. Extract the constraint name AND the one-line rule.
4. From the Addendum — extract the 4 gap resolutions (outside option, time granularity, professional voice definition, failure posture).

Skip: Process instructions for "how to proceed in the new chat." That was conversation scaffolding, not foundational content.

**L3.5 (Primitives Locked):** THIS FILE IS 2300+ LINES. Do NOT read end-to-end.
1. Skip to approximately line 2082 — find the "11 PRIMITIVES CANON (FINAL)" section.
2. Extract the locked value + canonical definition for each of the 11 primitives.
3. Find the "Primitive Interaction Map" section — extract the core control loop and the failure drift map.
4. Extract the system lock statement.

Skip: All evaluation narratives (Values 1-4 analysis, constraint-by-constraint testing, tier comparison arguments, naming discussion). These explain WHY each value was chosen — important for deep understanding but not for working knowledge.

### Z — Verification

**Expected output from L3.1:**
- Partner reality: "Defeated survivors, not tired sellers." Businesses collapsed, stopped selling, surviving on retention + word of mouth.
- Functional JTBD: "Users aane chahiye aur tikne chahiye" — Get steady connections without selling/chasing
- Emotional JTBD: "Kaam predictable ho, roz ka tension na ho" — Peace, not crisis
- Social JTBD: "Log mujhe ek dhang ke business owner ki tarah dekhein" — Dignity, not contractor stigma
- Hierarchy: Final consequence (money) → JTBD (enough users) → Beliefs (system + pull) → System/experience/signals
- Sanity line: "If we talk about money, we're too low. If we talk about feelings, we're too vague. If we talk about users, we're at the right JTBD layer."

**Expected output from L3.2:**
- Partner provides: ISP backend, last-mile infra, manpower, service execution
- Wiom provides: brand, customers, demand, payment infra, router hardware
- Partner does NOT: find customers, sell, collect payments, set pricing, own customer
- Economics: Rs300 fixed per 30-day recharge + up to Rs120 variable. Breakeven ~2 months.
- Risk: Wiom absorbs demand, pricing, payment, churn risk. Partner bears service execution quality only.
- Analogy: "Uber for demand generation + Airbnb for service relationship"

**Expected output from L3.3:**
- Core: Customer = whom the system serves. Partner = whom the system uses to serve.
- Translation: Customer JTBD → Objectives (maximize). Partner JTBD → Constraints (must not violate).
- Friction: Economic friction OK. Cognitive friction NEVER. Dignity friction NEVER.
- Analogy: Partner = engine (car doesn't exist for engine). Customer = driver (car exists for driver).
- Lock: "Partners are not the beneficiaries of the system — they are participants whose incentives must make the system inevitable."

**Expected output from L3.4:**
- Language: "Connections" not "customers" in partner context. Language drift = model drift.
- Tier 1 (maximize): Customer Primacy
- Tier 2 (binary constraint): Partner Participation Viability
- Tier 3 (means): Design Objectives
- F1: No partner-led selling
- F2: No partner-led retention via leniency
- F3: Partner effort must not be the scaling unit
- F4: Adequate work volume (system obligation, not conditional)
- E1: No surprise rule changes
- E2: No panic states
- E3: Cognitive load must decrease over time
- S1: No public loss of status
- S2: No contractor treatment
- S3: Professional voice must exist
- Gap resolutions: Outside option = their existing ISP operation. Time granularity = daily-weekly, not monthly. Voice = signal, not authority. Failure = containment first, then replacement if needed.

**Expected output from L3.5:**

| # | Primitive | Locked Value | One-line meaning |
|---|---|---|---|
| 1 | Demand Origin | System-led | Partners never sell. F4 is system obligation. |
| 2 | Customer Ownership | System-owned | Partners service connections, not customers. |
| 3 | Pricing Authority | System-controlled | Zero partner discretion. 30-day notice for changes. |
| 4 | Risk Allocation | System bears system risk; partner bears execution risk only | Risk follows control. Weekly panic = violation. |
| 5 | Value Accrual | System strategic + partner capability-based | 3 axes: capability, predictability, fluency. No named tiers. |
| 6 | Enforcement | Pattern-based, system-enforced | Weekly for performance. Immediate for integrity breaches (FPVs). |
| 7 | Participation Gradient | Increasing advantage (non-coercive) | Stay because rational, not because trapped. |
| 8 | Information Asymmetry | Role-based visibility | See enough to self-correct, not enough to game. |
| 9 | Feedback & Voice | Consultative (signal, not veto) | We listen, we decide. |
| 10 | Exit & Failure | Explicit, dignified, recoverable | Non-punitive for performance. Decisive for integrity breaches. |
| 11 | Replaceability | Medium (contextual, capability-based) | Always replaceable in principle, never casually. |

- Core control loop (spine): P1→P2→P3→P4→P6→P5
- Stabilizers: P7, P8, P9, P10, P11
- System lock: "Wiom is a system where demand, customers, pricing, risk, and leverage are centralized; partners grow through reliability, predictability, and fluency; enforcement is calm, firm, and impersonal; and power never accumulates outside the system."
- Drift map:
  - Partners start selling → P1 or P3 weakened
  - Partners negotiate exceptions → P6 broken
  - Partners hoard customer info → P2 + P8 breached
  - Partners panic weekly → P4 or P6 mis-timed
  - Good partners feel stuck → P7 mis-designed
  - Exits turn hostile → P10 violated
  - System feels extractive → P5 psychological value missing

**Verification questions (must answer correctly before proceeding):**
- [ ] Are partners users or system components? → System components — agents, not beneficiaries
- [ ] What is the partner's Functional JTBD? → Steady connections without selling/chasing
- [ ] Is partner delight an objective or a constraint? → CONSTRAINT — binary threshold
- [ ] Can a partner set prices? → NO — Primitive 3, system-controlled
- [ ] Who bears demand risk? → System — Primitive 4
- [ ] Does Wiom use named partner tiers? → NO — capability gates only, "eligible for X"
- [ ] What happens if a partner collects cash off-platform? → FPV — immediate enforcement

---

## CROSS-LAYER VERIFICATION (run after all 3 steps pass)

These connections MUST hold. If any feels unclear, re-read the relevant source.

| Root says... | Reset operationalizes as... | Partner encodes as... |
|---|---|---|
| "Automate everything, AI default" | Pull = product generates demand, not humans | P1: System-led demand |
| "Platform-first, don't own infra" | Partners exposed to user behavior reality | P2: System-owned customers, P4: System bears system risk |
| "Pay-as-you-go core" | PayG enables pull (no lock-in = no management = no push) | P3: System-controlled pricing |
| "No process is sacred unless it scales" | Slope over height, silence = data | P6: Pattern-based enforcement, not event-by-event |
| "Build for middle India" | Rs10 at a time, sachetized | P4: Daily variance OK, weekly panic is not |

---

## SCOPE BOUNDARIES

This skill covers ONLY the foundation layer (Root + Reset + Partner).

Does NOT cover (each requires a separate skill):
- OS domains (13 governance domains in `context/os/`)
- Architecture (RA, ESR, RR, SPR, Scaffold, CEF)
- Build specs (per-service engineering contracts)
- Governance rules (`context/governance/`, `CLAUDE.md`)
- CSP App (Constitution, Visual Spec)

Each future skill assumes this foundation is already loaded.

---

## VERSION TRACKING

| Source | Key version/date | Last verified |
|---|---|---|
| L1.2 Preamble | Model Truths (foundational, no version) | 2026-03-28 |
| L2.2 Push to Pull | v2.0, effective Jan 26 2026 | 2026-03-28 |
| L3.5 Primitives | All 11 LOCKED (permanent) | 2026-03-28 |

If any source file is updated, re-verify this skill against it.
