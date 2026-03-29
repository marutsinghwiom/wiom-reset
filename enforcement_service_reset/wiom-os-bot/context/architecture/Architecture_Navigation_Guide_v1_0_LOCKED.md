# Wiom Architecture Navigation Guide

**Purpose:** When you have a question, this guide tells you which document to open.
**Scope:** 13 OSes, 3 flow specs, 7 authority-layer documents, 6 engineering documents, 4 business clusters
**Audience:** Satyam (founder/architecture governor), SDs (build spec authors), Tech head, Engineers, Consultant, Ops team

---

## Part 1 — The Document Universe (what exists)

### Layer 1: Governance — What the system must do

| Document | Version | What it governs | When you open it |
|----------|---------|----------------|-----------------|
| **CL OS** | v1.3 | Connection lifecycle — REQUESTED through DEACTIVATED | A connection changes state |
| **D&A OS** | v1.4 | Demand routing — which CSP gets which connection | An allocation decision is made |
| **Quality OS** | v1.10 | SLA measurement — 7 domains, evaluation cycles, chronic thresholds | A CSP's quality is assessed |
| **Enforcement OS** | v1.6 | Enforcement actions — posture states, pattern detection, consequences | A CSP faces consequences for SLA failure |
| **Compensation OS** | v1.9 | Earnings calculation — base entitlement, bonus tiers, settlement lock | CSP money is calculated |
| **Payment OS** | v1.8 | Settlement execution — payment obligation, disbursement, reconciliation | CSP money is paid |
| **Exit OS** | v1.7 | Exit lifecycle — voluntary, system-initiated, forced | A CSP leaves the network |
| **Asset Custody OS** | v1.5 | Device management — custody chain, ordering, retrieval, damage | A physical device changes hands |
| **Capacity OS** | v1.4 | Zone topology — coverage areas, caps, calibration | A zone's capacity changes |
| **Visibility OS** | v1.3 | What each role sees — suppression rules, signal visibility matrix | Deciding what data a CSP can see |
| **SR OS** | v1.2 | Complaint lifecycle — intake, classification, routing, resolution | A complaint is filed or resolved |
| **CI OS** | v1.3 | Capability intervention — reset response, support, recovery | A CSP is helped after enforcement action |
| **CAEO** | v1.0 | CSP application, evaluation, onboarding lifecycle | A new CSP applies or is onboarded |

### Layer 2: Authority — The registries that govern everything

| Document | Version | What it governs | When you open it |
|----------|---------|----------------|-----------------|
| **ESR** | v2.19 | 122 events (119 canonical + 3 internal) — names, schemas, payloads, emitters, classes | Adding/changing/checking any event |
| **SPR** | v1.17 | 203 parameters — P-numbers, values, tiers, ranges | Adding/changing/checking any threshold, timeout, limit, cap |
| **RA** | v2.13 | 13 services + 5 named surfaces, 122 event authority entries, EC-06 trigger rules | Checking who can emit what, service boundaries |
| **Architecture Reference** | v1.1.4 | Two-axis model, §8A backbone requirements, overlay model | System-wide architectural questions |

### Layer 3: Engineering Translation — How to build it

| Document | Version | What it governs | When you open it |
|----------|---------|----------------|-----------------|
| **Scaffold** | v2.16 | 13 services + 5 named surfaces, 5 guards, 7 conformance checks, Appendix A (economic spine) | Engineering boundaries, what's allowed and forbidden |
| **Backend Architecture** | v2.0 | Spring Modulith, HTTP routing, Permit.io, Glue, Snowflake | Technology stack, integration patterns |
| **Build Spec Template** | v2.3 | 11-section per-service build specification | Writing a build spec for any service |
| **Conformance Review** | v2.16 | 7 checks + meta-check, dry-run vs production mode | Verifying scaffold implementation |
| **Conformance Test Guide** | v1.1 | 27 compilable assertions, code examples per CR | Writing conformance tests |
| **Build Instructions** | v1.0 | Tech head deliverable — compile, run, prove violations caught | Getting conformance tests built |

### Layer 4: Flow Specs — Cross-OS orchestration

| Document | Version | What it governs | When you open it |
|----------|---------|----------------|-----------------|
| **INC-SPEC-01** | v1.0 | Incident flow — complaint-to-resolution across SR OS + Quality + CLS | A service incident is reported |
| **RH-SPEC-01** | v1.0 | Recharge handling — recharge validation, expiry, confirmation | A recharge event occurs |
| **RH-SPEC-02** | v1.0 | Recharge health — trust line monitoring, health signals | Monitoring recharge pattern health |

### Layer 5: Business & Strategy

| Document | What it governs | When you open it |
|----------|----------------|-----------------|
| **Business Cluster Brief** v2.0 | 4 clusters grouping OSes by business question | Quarterly strategic priorities |
| **Primitive Coverage Note** | 11 primitives → OS coverage mapping | Checking if a primitive is governed |
| **CSP App Master Plan** v1.1 | Dependency graph, 5 gates, critical path | Build sequencing and timeline |
| **CSP App Architecture Build Plan** (pptx) | Visual build plan | Presenting to team |

---

## Part 2 — Question-Based Navigation

### "I need to understand what happens when..."

| When this happens... | Open this OS | Also check |
|---------------------|-------------|------------|
| A customer requests a new connection | CL OS v1.3 (§4: REQUESTED state) | D&A OS v1.4 (allocation), RH-SPEC-01 (recharge) |
| A connection is activated | CL OS v1.3 (§4: T2 REQUESTED→ACTIVE) | ESR v2.19 (CONNECTION_ACTIVATED payload) |
| A recharge expires | CL OS v1.3 (§4: T4 ACTIVE→PAUSED) | RH-SPEC-01, RH-SPEC-02 (trust line) |
| A recharge is confirmed | CL OS v1.3 (§4: T5 PAUSED→ACTIVE) | RH-SPEC-01 |
| A connection is deactivated | CL OS v1.3 (§4: T7/T8→DEACTIVATED) | Exit OS v1.7 (if CSP exit), ACS v1.5 (device retrieval) |
| Demand is allocated to a CSP | D&A OS v1.4 | Capacity OS v1.4 (zone caps), Quality OS v1.10 (standing) |
| A CSP's SLA is evaluated | Quality OS v1.10 (§4: evaluation cycle) | SPR v1.17 (threshold params), Appendix A (cycle checkpoint) |
| A quality evaluation cycle completes | Quality OS v1.10 (EVALUATION_CYCLE_CLOSED) | Enforcement OS v1.6 (receives as blocking trigger) |
| Enforcement action is taken against a CSP | Enforcement OS v1.6 (§4: posture changes) | Quality OS v1.10 (input), CI OS v1.3 (if reset triggered) |
| A CSP's posture changes | Enforcement OS v1.6 (ENFORCEMENT_POSTURE_CHANGED) | Compensation OS v1.9 (receives as blocking input) |
| CSP earnings are calculated | Compensation OS v1.9 (§4: entitlement calculation) | Enforcement OS v1.6 (posture input), Appendix A (checkpoint rules) |
| Settlement is locked | Compensation OS v1.9 (SETTLEMENT_LOCKED) | Payment OS v1.8 (receives locked amount), Appendix A §A.3 |
| CSP payment is executed | Payment OS v1.8 (§4: settlement execution) | Compensation OS v1.9 (locked amount source) |
| A CSP wants to exit voluntarily | Exit OS v1.7 (§4: S0→S1 voluntary) | CL OS v1.3 (connection deactivation), ACS v1.5 (device retrieval) |
| System initiates a CSP exit | Exit OS v1.7 (§4: B1/B2 triggers) | Enforcement OS v1.6 (trigger source), Quality OS v1.10 (data source) |
| A device changes custody | Asset Custody OS v1.5 (§4: custody chain) | Exit OS v1.7 (if exit-related), CL OS v1.3 (if activation-related) |
| A device is ordered | Asset Custody OS v1.5 (§4: ordering flow) | SPR v1.17 (ordering params P113+) |
| A zone's capacity changes | Capacity OS v1.4 (§4: zone states) | D&A OS v1.4 (allocation impact) |
| A CSP files a complaint | SR OS v1.2 (§4: complaint intake) | INC-SPEC-01 (incident flow), Quality OS v1.10 (resolution signal) |
| A complaint is resolved | SR OS v1.2 (§4: resolution states) | Quality OS v1.10 (COMPLAINT_RESOLUTION_SIGNAL) |
| A CSP is offered capability intervention | CI OS v1.3 (§4: intervention lifecycle) | Enforcement OS v1.6 (CAPABILITY_RESET_TRIGGERED trigger) |
| A CSP completes recovery | CI OS v1.3 (§4: recovery confirmed) | Enforcement OS v1.6 (RESET_CLEARED emission) |
| Deciding what a CSP can see on their app | Visibility OS v1.3 (signal_visibility_matrix) | Scaffold v2.16 PL-02/PL-04 (suppression rules) |

### "I need to change..."

| What you want to change | Start here | Amendment process |
|------------------------|-----------|-------------------|
| A threshold value (e.g., SLA score cutoff) | SPR v1.17 — find the P-number | If Operational tier: parameter change, no OS amendment. If Calibration: parameter change + OS review. If Constitutional: full amendment cycle. |
| A timeout duration | SPR v1.17 — find the P-number | Same tier-based process as above |
| An event payload (add/remove a field) | ESR v2.19 — find the event schema | Non-breaking addition (new optional field): BACKWARD compatibility in Glue. Breaking change: new event type (e.g., ConnectionActivatedV2), requires ESR amendment + RA amendment. |
| A new event entirely | ESR v2.19 + RA v2.13 | Full 7-step process: ESR amendment → RA amendment → wiom-event-schemas → Glue registration → AuthorisedEmitterRegistry → routing rules → Permit.io policies |
| A state machine (add/remove/rename a state) | The owning OS | Structural amendment: OS amendment + consultant review + founder decision. Cascade: check ESR for affected events, SPR for affected params, Scaffold for affected guards. |
| What a CSP sees | Visibility OS v1.3 | Visibility amendment. Cascade to: RMS suppression implementation, Scaffold PL-02, CR-04 test update. |
| A service boundary (move a domain between services) | Scaffold v2.16 §10 item #3 | Governance amendment. This is the hardest change — it affects RA, ESR emitter assignments, Permit.io policies, RDS instances, and potentially multiple OSes. |
| An economic spine rule (blocking/advisory, finality, late arrivals) | Scaffold v2.16 Appendix A | Governance amendment. Requires consultant review. Cascades to Compensation OS, Quality OS, and potentially Payment OS. |
| The engineering stack (technology choice) | Backend Architecture v2.0 | Tech head's domain. Only constraint: must not violate Scaffold v2.16 §6 guards or §7 conformance checks. |

### "I'm writing a build spec for..."

| Service | Primary OS | Also read | Key cross-OS interfaces |
|---------|-----------|-----------|------------------------|
| CLS | CL OS v1.3 | RH-SPEC-01, RH-SPEC-02 | D&A (allocation), Exit (deactivation), ACS (device), Recharge Validator |
| DAS | D&A OS v1.4 | — | CLS (connection events), Capacity (zone caps), Quality (standing) |
| QS | Quality OS v1.10 | Appendix A §A.1 | SR OS (complaint signal), CLS (connection events), Enforcement (cycle output) |
| ES | Enforcement OS v1.6 | Appendix A §A.1 | Quality (evaluation input), CI OS (reset/recovery), Exit (B2 trigger) |
| CS | Compensation OS v1.9 | Appendix A §A.1–A.5 | Enforcement (posture input), Payment (settlement output), CI OS (intervention support) |
| PS | Payment OS v1.8 | Appendix A §A.3–A.4 | Compensation (SETTLEMENT_LOCKED input) |
| XS | Exit OS v1.7 | — | CLS, ACS, Compensation, Payment, Capacity, D&A (writes to all) |
| ACS | Asset Custody OS v1.5 | — | CLS (activation/deactivation), Exit (retrieval trigger), Capacity (cap check) |
| CCS | Capacity OS v1.4 | — | D&A (allocation impact), ACS (cap check) |
| RMS | Visibility OS v1.3 | Scaffold PL-01 to PL-04 | Reads from all services (projection layer) — never writes to domain services |
| SRS | SR OS v1.2 | INC-SPEC-01 | Quality (resolution signal), CLS (connection context) |
| CIS | CI OS v1.3 | — | Enforcement (trigger + recovery signal), Compensation (intervention support) |
| RV | CL OS v1.3 (SB-04) | RH-SPEC-01 | CLS only (shares database, publishes under CLS authority) |

### "I'm an engineer and I want to know if I can..."

| Question | Answer | Document |
|----------|--------|----------|
| Add a new event | No — requires ESR amendment (7-step process) | Scaffold v2.16 §10 item #1 |
| Change an event payload | Non-breaking: yes (BACKWARD compatibility). Breaking: new event type required. | ESR v2.19, Scaffold §3.2 EA-02 |
| Read another service's database | No — prohibited at network level (RDS security groups) | Scaffold v2.16 SB-03, Guard 2 |
| Use RestClient directly | No — build will fail (static analysis ban) | Scaffold v2.16 SB-05, CR-07 |
| Add a new API endpoint to my service | Yes — API design is engineering-owned | Scaffold v2.16 §9 |
| Choose my own database schema | Yes — table design is engineering-owned | Scaffold v2.16 §9 |
| Skip the idempotency guard | No — every inbound handler must check processed_events | Scaffold v2.16 Guard 3, CR-06 |
| Add a projection to RMS | No — requires RMS Spec amendment | Scaffold v2.16 §10 item #5 |
| Call an external API (Razorpay, Firebase) | Yes — use io.wiom.platform.adapters package (whitelisted) | Conformance Test Guide v1.1, CR-07 |
| Change the required/optional classification of a routing target | No — governed by OSTF §7 contracts | Scaffold v2.16 RR-02, §10 item #10 |

---

## Part 3 — Role-Based Entry Points

### Satyam (Architecture Governor)

**Your daily entry points:**

| Situation | Start here |
|-----------|-----------|
| Making a governance decision | The relevant OS → check invariants and constraints → then SPR for parameter impact |
| Reviewing a build spec | Build Spec Template v2.3 → then the governing OS → then ESR/SPR for completeness |
| Reviewing a conformance submission | Scaffold Conformance Review v2.16 → check evidence against CR-01 to CR-07 |
| Resolving an open item | OS Execution Tracker → find the OI → go to the owning OS |
| Approving a parameter change | SPR v1.17 → check tier → if Calibration/Constitutional, go to the owning OS for impact |
| Approving a new event | ESR v2.19 → RA v2.13 → then run the 7-step EA-02 process |
| Understanding a cross-OS issue | Scaffold v2.16 Appendix A (if economic spine) → or the two OS interface contracts (§7 in each) |
| Quarterly strategy | Business Cluster Brief v2.0 → identifies which cluster to focus on → maps to specific OSes |

### SD1 / SD2 (Build Spec Authors)

**Your workflow per service:**

```
1. Open the governing OS (consolidated version from audit)
2. Open ESR v2.19 — find all events this service emits and consumes
3. Open SPR v1.17 — find all parameters this OS references
4. Open Scaffold v2.16 — check service boundary rules and guards
5. Open Build Spec Template v2.3 — fill all 11 sections
6. Cross-reference: for each reads-from interface, verify the source OS's writes-to
7. If on economic spine: read Appendix A for ordering/finality rules
8. Produce the build spec → submit for review
```

### Tech Head / Engineering Lead

**Your entry points:**

| Situation | Start here |
|-----------|-----------|
| Understanding what your team must build | Scaffold v2.16 (the entire document — this is your primary reference) |
| Setting up infrastructure | Backend Architecture v2.0 §10 (deployment architecture) |
| Configuring service-to-service auth | Backend Architecture v2.0 §6 (Permit.io) + Scaffold v2.16 PA-01 |
| Writing conformance tests | Conformance Test Implementation Guide v1.1 |
| Adding a new service (when new OS locks) | Scaffold v2.16 §11 (extension path — 7 steps) |
| Checking if an engineering decision is allowed | Scaffold v2.16 §9 (allowed) vs §10 (forbidden) |

### Engineers

**Your entry points:**

| Situation | Start here |
|-----------|-----------|
| Building a service | The build spec for your service (produced by SD) |
| Understanding the domain | The governing OS for your service |
| Understanding the event contract | ESR v2.19 — your service's events (payloads, schemas) |
| Understanding what you can't do | Scaffold v2.16 §10 (9 forbidden actions) |
| Understanding what you own | Scaffold v2.16 §9 (engineering-owned decisions) |
| Running conformance tests | Conformance Test Guide v1.1 |

### Consultant

**Your entry points:**

| Situation | Start here |
|-----------|-----------|
| Reviewing an OS amendment | The OS document → check against primitives → check cross-OS impact |
| Reviewing a cross-OS decision | The two OS interface contracts (§7 each) → Scaffold Appendix A if economic spine |
| Reviewing the scaffold | Scaffold v2.16 → check 5 guards → check 7 CRs → check Appendix A |
| Reviewing build spec readiness | OS Pristine Audit Report → Pass 4 readiness table |

---

## Part 4 — OS-to-Business-Question Mapping

### The 4 Business Clusters

When you ask a strategic question, the cluster tells you which OSes to examine:

**Cluster 1: Growth & Capacity — "Can we grow? How fast?"**

| OS | What it answers |
|----|----------------|
| Capacity OS v1.4 | Are there capacity-constrained zones? Room to expand? |
| D&A OS v1.4 | Is demand allocation fair? Are CSPs getting proportional volume? |
| (CSP Onboarding Flow Spec) | Do we need new CSPs? How fast can we onboard? |

**Cluster 2: Execution Quality — "Are connections being served well?"**

| OS | What it answers |
|----|----------------|
| CL OS v1.3 | Are connections moving through lifecycle correctly? Pull ratio? |
| Quality OS v1.10 | SLA compliance rate? Which domains are failing? |
| SR OS v1.2 | Complaints resolved on time? Complaint patterns? |
| (INC-SPEC-01, RH-SPEC-01) | Incident and recharge flows working? |

**Cluster 3: Economic Engine — "Is the money working?"**

| OS | What it answers |
|----|----------------|
| Enforcement OS v1.6 | Is enforcement changing CSP behavior? |
| Compensation OS v1.9 | Are earnings aligned with performance? Settlement cycle clean? |
| Payment OS v1.8 | Payments on time? Reconciliation clean? |
| CI OS v1.3 | Are enforced CSPs recovering? Is intervention working? |
| (Appendix A) | Economic spine ordering correct? Finality respected? |

**Cluster 4: Partner Sustainability — "Is the CSP base healthy?"**

| OS | What it answers |
|----|----------------|
| Asset Custody OS v1.5 | Device fleet health? Custody chain clean? |
| Exit OS v1.7 | CSP retention rate? Exit flows without conflict? |
| Visibility OS v1.3 | CSP trust? Are they seeing what they need to self-correct? |
| (RH-SPEC-02) | Recharge health signals? Trust line patterns? |

**Cascade rule:** C1 gates all others. If growth is capacity-constrained, fixing execution quality or economics doesn't matter. C4 degradation (exits) feeds back to C1 (less capacity).

---

## Part 5 — The Primitive-to-OS Map

When thinking about whether a fundamental principle is covered:

| # | Primitive | Primary OS | Supporting OSes |
|---|-----------|-----------|-----------------|
| P1 | Screening — "Right partners enter" | CSP Onboarding Flow Spec | Capacity OS (cap check), D&A OS (first allocation) |
| P2 | Accountability — "Partners answer for execution" | Quality OS | Enforcement OS, SR OS |
| P3 | Pricing Authority — "Platform sets all prices" | SPR (Constitutional tier) | Compensation OS (economic consequence) |
| P4 | Risk Allocation — "Risk sits where control sits" | Distributed | D&A (demand risk), Payment (payment risk), CL OS (churn risk) |
| P5 | Value Accrual — "Partner compounds capability & calm" | CI OS (reactive) | Quality → D&A → Capacity → Compensation (proactive loop) |
| P6 | Behavioral Governance — "Only patterns matter" | Enforcement OS | Quality OS (measurement), Compensation OS (consequence) |
| P7 | No Territory Entitlement — "Participation gradient" | D&A OS | Quality OS, Compensation OS, Capacity OS |
| P8 | Asset Custody — "Devices are platform property" | Asset Custody OS | Exit OS (retrieval trigger) |
| P9 | Feedback & Voice — "Partner can be heard" | SR OS + trust line | INC-SPEC-01, RH-SPEC-02 |
| P10 | Structural Leverage — "System levers, not human levers" | All OSes (system-led model) | Architecture Reference §8A |
| P11 | Exit Right — "Clean exit path exists" | Exit OS | CL OS, ACS, Payment OS, Compensation OS |

---

## Part 6 — Quick Reference Card

Print this. Pin it.

```
CONNECTION CHANGES STATE     → CL OS v1.3
ALLOCATION DECISION          → D&A OS v1.4
QUALITY EVALUATED            → Quality OS v1.10
ENFORCEMENT ACTION           → Enforcement OS v1.6
CSP MONEY CALCULATED         → Compensation OS v1.9
CSP MONEY PAID               → Payment OS v1.8
CSP EXITS                    → Exit OS v1.7
DEVICE CHANGES HANDS         → Asset Custody OS v1.5
ZONE CAPACITY CHANGES        → Capacity OS v1.4
CSP SEES SOMETHING           → Visibility OS v1.3
COMPLAINT FILED              → SR OS v1.2
CSP GETS INTERVENTION HELP   → CI OS v1.3

EVENT QUESTION               → ESR v2.19
PARAMETER QUESTION           → SPR v1.17
WHO CAN EMIT WHAT            → RA v2.13
ENGINEERING BOUNDARY         → Scaffold v2.16
ECONOMIC SPINE RULES         → Scaffold Appendix A
TECHNOLOGY STACK             → Backend Architecture v2.0
BUILD SPEC STRUCTURE         → Build Spec Template v2.3
CONFORMANCE TESTING          → Test Implementation Guide v1.1

WHAT CHANGED / WHAT'S OPEN   → OS Execution Tracker
STRATEGIC PRIORITY           → Business Cluster Brief v2.0
```

---

## Version History

| Version | Date | Change |
|---------|------|--------|
| v1.0 | 2026-03-17 | Initial. 6-part structure: document universe, question-based navigation, role-based entry points, business cluster mapping, primitive-to-OS map, quick reference card. Covers 12 OSes, 3 flow specs, 7 authority docs, 6 engineering docs. |
