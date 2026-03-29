# Capacity & Coverage OS v1.4 (LOCKED)

**Wave:** 2
**Status:** LOCKED — March 24, 2026
**Depends On:** Quality OS v1.10, Enforcement & FPV OS v1.6, Exit OS v1.7, Demand & Allocation OS v1.4, Asset Custody OS v1.5, SPR v1.17, Connection Lifecycle OS v1.3
**Depended On By:** Demand & Allocation OS v1.2, Exit OS v1.6, Compensation OS v1.5, Data Access & Dashboard OS, Connection Lifecycle OS, Strategy Layer

---

## §1 Objective

**What problem does this OS solve?**

Every question of: where service is structurally possible, which CSPs are authorized to serve within each geographic unit, how much load each CSP can safely absorb, and whether structural redundancy is present or absent under defined system metrics — must have a single, system-defined authority.

Without a unified capacity domain: geographic boundaries fragment across teams, CSP zone presence becomes negotiable, capacity caps become static or self-declared, redundancy risk remains invisible, and Allocation OS operates on unreliable supply topology.

This OS centralizes authoritative supply topology across two structural domains:

1. **Topology Domain** — zone definitions, boundaries, classification (slow-changing, versioned).
2. **Calibration Domain** — capacity caps, eligibility recalibration, coverage verification, and redundancy evaluation (cycle-bound, performance-driven).

**What output does it produce?**

1. **Zone Topology** — versioned geographic structure (zone definitions, boundaries, Zone Classification ZC-A/B/C).
2. **CSP-Zone Eligibility Map** — which CSPs are structurally authorized to operate in which zones (including multi-zone eligibility).
3. **Dynamic Capacity Calibration** — performance-derived P46 capacity caps per CSP per zone.
4. **Effective Coverage** — outcome-derived coverage truth per CSP per subzone (declared vs effective).
5. **Coverage Truth Signals** — structural alternate-availability and cross-zone routing directives.
6. **Structural Supply Pressure Signals** — redundancy risk, capacity saturation, supply deficit, and zone viability signals emitted to Allocation OS, Exit OS, Dashboard OS, and Strategy layer.

**What principle governs it?**

Supply topology is system-defined (P1), not negotiated. Zone eligibility is earned through operational qualification, not commercial agreement. Capacity caps are performance-derived and pattern-evaluated (P5, P6), not self-declared. Redundancy obligations are constitutional (P11) — structural dependency must be surfaced and escalated under defined tiers, not silently tolerated. No CSP acquires or retains zone presence through tenure, negotiation, or territory claim (P7). This OS governs structural supply truth. It does not make commercial growth decisions and does not alter allocation outcomes to achieve growth objectives. When structural redundancy risk is escalated by Allocation OS, this OS has a constitutional obligation to respond with structural action. Escalation signals require binding remediation, not acknowledgment alone.

**One-line lock:**

*"There is exactly one place in the system that defines where we serve, who is eligible to serve there, and how much they can safely handle — and every answer is system-derived, not negotiated."*

**Boundary:**

This OS does NOT decide whether to enter a new market, recruit new CSPs, prioritize commercial expansion, override allocation decisions, or redistribute demand. It governs structural supply topology of authorized geographies. It surfaces structural gaps. Strategy decides how to fill them.

---

## §2 Scope & Boundary

### 2.1 Two Structural Domains

This OS operates as one authority with two explicitly separated structural domains:

**Domain A — Topology (Supply Constitution)**

Governs *where* and *who*. Changes slowly. Structural decisions with downstream cascade.

- Zone creation, modification, retirement
- Zone boundary definitions (polygon, naming, versioning)
- Zone Classification (ZC-A/B/C) assignment and reclassification
- CSP-zone eligibility authorization and revocation
- Multi-zone authorization governance
- Cross-zone routing directive issuance
- Zone conflict resolution (overlapping boundaries, edge cases)

**Change tempo:** Event-driven (new zone, CSP onboarding) or periodic review. Not cycle-bound. Changes require versioning and propagation protocol. D&A OS consumes at allocation event time using last-finalized topology version.

**Domain B — Calibration (Supply Regulator)**

Governs *how much* and *what condition*. Changes at cycle boundaries. Operational calibration with direct routing impact.

- P46 dynamic capacity cap — expansion and contraction per CSP per zone
- Capacity saturation measurement per zone
- Redundancy feasibility assessment per zone
- COVERAGE_STATE_ALTERNATE_AVAILABLE computation
- Redundancy pressure response (Tier 2 remediation obligation from D&A OS)
- Zone viability signals (demand/supply ratio, structural health)
- Effective coverage computation (declared vs outcome-derived)
- Over-cap breach tracking and forced stop
- Zone reclassification governance (three-layer model)
- Zone-level threshold calibration for external conditions

**Change tempo:** Cycle-boundary-aligned with D&A OS evaluation cycle. Same shared clock (per D&A OS §4.2 cycle boundary definition). Calibration outputs take effect at next cycle boundary.

**Why one OS, not two:** The atomic unit of supply truth is *a CSP's authorized capacity within a zone*. Topology defines the container. Calibration defines the capacity within it. Splitting them fragments the unit. Combining them without domain separation blurs the governance tempo.

### 2.2 In Scope — Signal & Decision Authority

This OS is the sole authority for the following:

| Domain | Decision / Signal | Consumers |
|---|---|---|
| **Zone definition** | `ZONE_DEFINITION_{ZONE_ID}` | D&A OS, Exit OS, Dashboard OS |
| **Zone classification** | `ZONE_CLASSIFICATION_{ZONE_ID}` (ZC-A/B/C) | D&A OS (P59 multiplier for INV-DAO-16) |
| **CSP-zone eligibility** | `CSP_ZONE_ELIGIBILITY_{CSP_ID}_{ZONE_ID}` | D&A OS (routing gate) |
| **Cross-zone routing** | `CROSS_ZONE_DIRECTIVE_{ZONE_ID}` | D&A OS (TRD-DAO-04 override) |
| **Capacity cap** | P46 per CSP per zone (dynamic) | D&A OS (Stage 1 gate + Stage 3 load ratio) |
| **Alternate availability** | `COVERAGE_STATE_ALTERNATE_AVAILABLE` | Exit OS (S4 gate condition 3) |
| **Capacity saturation** | `ZONE_CAPACITY_SATURATION_{ZONE_ID}` | Dashboard OS, Strategy layer |
| **Redundancy response** | Tier 2 remediation plan (binding) | D&A OS (INV-DAO-16 acknowledgment) |
| **Growth pressure** | `ZONE_SUPPLY_PRESSURE_{ZONE_ID}` | Strategy layer, Dashboard OS |
| **Zone viability** | `ZONE_VIABILITY_{ZONE_ID}` | Strategy layer (B1 economic viability input) |
| **Effective coverage** | `COVERAGE_SHRUNK` / `COVERAGE_RESTORED` per subzone | D&A OS (routing), Visibility |
| **Supply deficit** | `ZONE_CAPACITY_DEFICIT_CONFIRMED` / `ZONE_SUPPLY_RECOVERY_DETECTED` | D&A OS (continuity mode) |
| **Over-cap breach** | `CAPACITY_BREACH_CRITICAL` | D&A OS (forced stop) |

**Signal distinction (critical — different structural problems):**
- **ZONE_REDUNDANCY_PRESSURE** (consumed from D&A OS): Dominance risk. Multiple or single CSP, but one CSP holds disproportionate zone share. The zone has *enough capacity* but concentrated in one actor. Problem: replaceability.
- **ZONE_SUPPLY_PRESSURE** (emitted by this OS): Insufficient capacity. The zone does not have *enough total supply* to meet demand or maintain service viability. Problem: scarcity. **Severity levels:**
  - **ADVISORY** — Zone supply is thinning (e.g., single CSP but with headroom, or demand growing faster than cap expansion). Informational. Strategy layer monitors.
  - **CRITICAL** — Zone has zero eligible CSPs (NO_SUPPLY), or all CSPs at cap with unmet demand. Requires Strategy layer action.
  - **Severity is determined solely by structural capacity metrics; not by commercial urgency, growth targets, or strategic priority.**

### 2.3 Out of Scope

This OS does NOT:

- Decide whether to enter a new market (Strategy layer)
- Recruit new CSPs (Strategy / Market Expansion)
- Prioritize commercial expansion (Strategy layer)
- Override or influence allocation decisions (D&A OS sole authority)
- Redistribute demand across CSPs (D&A OS sole authority)
- Define quality thresholds or evaluate SLA (Quality OS)
- Execute enforcement actions (Enforcement OS)
- Determine compensation (Compensation OS)
- Own connection lifecycle states (Connection Lifecycle OS v1.1)
- Determine exit state or risk overlay (Exit OS)

**Boundary rule:** This OS governs structural supply topology of authorized geographies. It surfaces structural gaps. Strategy decides how to fill them. CCS signals supply need. CCS does not execute supply response.

### 2.4 Zone as Atomic Geographic Unit

A zone is the smallest geographic boundary within which allocation operates. This OS defines zones; D&A OS routes within them.

**Zone properties (owned by this OS):**

- Unique zone ID and version number
- Geographic boundary (polygon representation — coordinate set)
- Zone Classification (ZC-A / ZC-B / ZC-C)
- Eligible CSP set (with per-CSP P46 cap)
- Aggregate capacity profile (total P46 across eligible CSPs)
- Redundancy state (single-CSP / multi-CSP / redundancy-at-risk)
- Zone status (ACTIVE / RESTRUCTURING / RETIRING / SUPPLY_CONSTRAINED / ZONE_INACTIVE)

**Zone rules:**

- Every serviceable address maps to exactly one active zone. No overlap. No orphan addresses.
- Zone boundaries are versioned. Version changes propagate to D&A OS at next cycle boundary. Active allocations are not disrupted mid-cycle. Active allocations continue under the prior zone version until propagation completes at next cycle boundary. No connection is re-evaluated against new zone boundaries until the new version is adopted.
- Zone retirement requires all active connections to be reassigned or migrated before deactivation. No silent connection orphaning.
- Zone creation does not require CSP assignment — a zone may exist as ACTIVE with zero eligible CSPs (demand captured, supply pending). This surfaces demand pressure without forcing premature CSP authorization.

### 2.5 P46 Dynamic Capacity Calibration

P46 is zone-specific, dynamic, and performance-derived. Not static. Not self-declared. Not negotiated.

**Calibration inputs (this OS derives from):**

- **Load Ratio** = Active connections / Current P46 cap, computed at cycle boundary. This is the same definition used by D&A OS §4.3 Stage 3. All references to "operating at >=80% of current cap" (expansion) and "above P63 load threshold" (contraction) use this ratio. Engineering must compute load ratio identically across both OSes. Load ratio for expansion and contraction qualification is computed against the P46 cap in effect during that cycle (pre-change), not the upcoming recalibrated cap.
- Sustained SLA compliance under load (from Quality OS)
- Historical install throughput (measured, not declared)
- Mean resolution time under load
- Zone-specific operational conditions (density, travel complexity)
- Active connection stock relative to current cap

**Active connection count — source declaration:** Active connection count = connections in ACTIVE state only, as defined by CL OS v1.1. Included: ACTIVE state only. Excluded: REQUESTED, PENDING_INSTALL, PAUSED, PENDING_DEACTIVATION, DEACTIVATED. Decrement rules: CL_CONNECTION_PAUSED -> decrement; CL_DEACTIVATION_INITIATED with previous_state = ACTIVE -> decrement; CL_DEACTIVATION_INITIATED with previous_state = PAUSED -> no decrement (already decremented on pause). Resume rule: CL_CONNECTION_ACTIVATED with activation_source = RESUME -> increment. Capacity OS does not maintain an independent connection counter. CL OS is the single source of truth.

**Expansion logic:**

Cap increases only after N consecutive cycles of COMPLIANT performance at >=80% of current cap (P60). Growth follows demonstrated operational maturity, not declaration or aspiration.

- CSP must be COMPLIANT (not AT_RISK, not NON_COMPLIANT) for the expansion evaluation window
- CSP must have been operating at >=80% of current cap for the evaluation window — this proves the CSP is genuinely near their ceiling, not underutilized
- Expansion increment is proportional to current cap (P61, e.g., +10%), not a fixed number. This preserves scale realism. Rounded up, with minimum increment of 5 connections.
- Expansion takes effect at next cycle boundary

**Contraction logic:**

Cap decreases follow pattern-based evaluation, consistent with P6. A single bad cycle does not contract the cap. Sustained degradation under load does.

- Contraction triggers only after N consecutive cycles (P62) where CSP's SLA degrades below AT_RISK threshold while operating above P63 (contraction load threshold, e.g., 60% of current cap)
- The load qualifier matters: SLA degradation while underutilized is a Quality OS concern, not a capacity concern. Contraction fires only when quality degrades *because of load*
- Contraction decrement is proportional to current cap (P64, e.g., -5%), harmonized with expansion logic (P61). Both directions scale with CSP size. Rounded up, minimum decrement of 5 connections. At small caps where expansion and contraction increments converge (e.g., cap 50: +5 expansion, -5 contraction), the symmetry is acceptable — contraction at small caps is already near the P65 floor.
- **Contraction floor:** Cap cannot contract below initial cap (P65). If contraction would push cap to P65 or below, cap is set to P65. Reaching the floor once is logged but does not automatically trigger review. If cap hits P65 floor twice within P73 rolling window (e.g., 6 cycles), mandatory eligibility review is initiated. Rolling — the window slides forward from each floor-hit event. P73 rolling window is evaluated independently per CSP per zone. Eligibility review outcome must be explicit: AUTHORIZED (cap reset to P65), SUSPENDED, or REVOKED. No indefinite review state. Review must conclude within P68 cycles of initiation.
- Contraction takes effect at next cycle boundary
- Contraction does not trigger reallocation of existing connections — it reduces future routing eligibility at Stage 1 gate

**Cap freeze:** When CSP is in AT_RISK or NON_COMPLIANT: no expansion, no contraction. Both evaluation paths suspended. Freeze pauses both expansion and contraction evaluation counters; qualifying cycles are preserved, not reset. Freeze does not increment P60 or P62 counters; only non-degraded, non-frozen cycles count toward qualification.

**Investment incentive preserved:** Improve operations -> cap expands -> more connections -> more income. If cap is static, investment incentive dies at the ceiling.

**Initial cap for new CSPs:** Newly authorized CSPs in a zone receive an initial conservative cap (P65) derived from zone-specific baseline. Aligns with D&A OS ELIGIBLE_BASELINE ramp period (P45).

### 2.6 Zone Classification (ZC-A/B/C)

Each zone is classified based on structural redundancy feasibility:

| Classification | Meaning | Characteristics | P59 Multiplier |
|---|---|---|---|
| **ZC-A** | Redundancy structurally viable | Urban, high-density, multiple potential CSPs | 1x (fastest escalation) |
| **ZC-B** | Redundancy feasible but constrained | Peri-urban, moderate density, limited but possible multi-CSP | 1.5x |
| **ZC-C** | Redundancy structurally limited | Rural, low-density, economics may not support multiple CSPs sustainably | 2x (slowest escalation) |

**Classification rules:**

- Classification is this OS's determination, not CSP-declared
- Classification governs INV-DAO-16 escalation timing (via P59 multiplier) — it does NOT alter allocation hierarchy, quality precedence, or routing logic
- Classification is a maturity layer, not an escape hatch. Tier 3 (growth throttle) must exist for ALL classifications. ZC-C zones get more time, not exemption.
- ZC cannot change more frequently than P71 cycles. Every ZC change must be logged with a metrics snapshot. ZC changes take effect at next cycle boundary with P69 propagation delay.
- If zone active connections < P72, classification defaults to prior state and cannot be reclassified.
- Classification must be provided for every zone before D&A OS goes live. Default: ZC-A.

**Zone reclassification governance (three-layer model):**

- **predicted_zone_class** — detection output (rule-based in v1, ML-augmentable in v2).
- **candidate_zone_class** — system proposal after persistence check.
- **effective_zone_class** — governed truth. The ONLY value D&A reads.

**Asymmetric application:**
- Restrictive moves (e.g., ZC-A -> ZC-B): auto-apply after T_ZONE_RECLASS_PERSISTENCE.
- Expansion moves (e.g., ZC-B -> ZC-A): requires explicit approval.

Persistence required: no immediate flips. Candidate must be stable for T_ZONE_RECLASS_PERSISTENCE before application. Prevents oscillation. Detection mechanism is swappable; governance gate is not.

**Zone-level threshold calibration:** Quality OS uptime thresholds (P02-P04) should be calibrated per zone classification (ZC-A/B/C). Bharat zones (typically ZC-C) with known infrastructure limitations get adjusted baselines — not lower standards, but realistic measurement floors that account for external conditions not within CSP control. This is Calibration-tier, not Constitutional.

### 2.7 CSP-Zone Eligibility

CSP authorization to serve in a zone is a structural decision governed by this OS. Not a commercial agreement, not a territory allocation, not permanent.

**Authorization criteria (all must pass):**

- CSP has completed Wiom onboarding (Asset Custody OS confirms device custody)
- CSP has demonstrated operational capability (Quality OS confirms COMPLIANT or ELIGIBLE_BASELINE for ramp)
- CSP has geographic operational reach (can physically serve addresses in the zone)
- Zone is ACTIVE (not RESTRUCTURING or RETIRING)

**Authorization rules:**

- A CSP may be authorized for multiple zones (multi-zone eligibility)
- Authorization is per-zone, with independent P46 cap per zone
- Authorization can be revoked if CSP no longer meets structural criteria — revocation follows pattern-based evaluation (P6)
- Revocation emits `CSP_ZONE_ELIGIBILITY_{CSP_ID}_{ZONE_ID} = REVOKED` -> D&A OS sets INELIGIBLE_CAPACITY
- Revocation does not trigger immediate reallocation of existing connections

**No territory entitlement:** Being authorized does not guarantee allocation volume. Allocation is governed by D&A OS.

### 2.8 Redundancy Obligation

This OS has a constitutional obligation to respond to redundancy pressure escalated by D&A OS:

**Tier 1 — ZONE_REDUNDANCY_PRESSURE (Advisory):**
- D&A OS emits when zone has single eligible CSP above P56 for 1 x P58 x P59 cycles
- This OS monitors. No binding response required. Dashboard OS surfaces for visibility.

**Tier 2 — ZONE_REDUNDANCY_CRITICAL (Binding):**
- D&A OS escalates at 2 x P58 x P59 cycles
- This OS MUST acknowledge AND submit a structural remediation plan
- Remediation options (exhaustive): Authorize additional CSP, restructure zone boundaries, issue cross-zone routing directive, log structural infeasibility acknowledgment (emit ZONE_SUPPLY_PRESSURE).
- Remediation plan must be submitted within P66 cycles
- Plan must include: action type, execution timeline with milestone, and expected structural outcome. Intent without milestone is not a compliant plan.
- Acknowledgment without plan is NOT compliant.

**Tier 3 — ELIGIBLE_CAPPED (Automatic):**
- D&A OS auto-applies at 3 x P58 x P59 cycles. Growth throttle activates on dominant CSP.

**INV-CCO-16 CONFIRMED:** Tier 3 applies to all zone classifications including rural (ZC-C). Continuity Mode is the safety net. Rural softness handled by calibrated P59 multiplier, not by changing the rule.

### 2.9 Cross-Zone Routing Directives

D&A OS routes within zones by default. Cross-zone routing requires an explicit directive from this OS.

**Directive structure:** Source zone, target zone, eligible CSP set, directive reason, validity period (not exceeding P70), directive version.

**Directive rules:**
- This OS issues directives; D&A OS consumes them
- Directives are auditable and versioned
- No standing cross-zone directives. Each must have explicit validity period not exceeding P70.
- Directives cannot be auto-renewed. Renewal requires fresh structural review with new structural assessment ID.

### 2.10 Alternate Availability (COVERAGE_STATE_ALTERNATE_AVAILABLE)

Exit OS S4 gate condition (3) depends on this signal.

**Computation:**
- For a given zone where a CSP is exiting: count eligible CSPs (excluding exiting CSP) with remaining P46 headroom
- CSPs in exit-active states S1-S5 are excluded from effective supply count. No mutual alternate counting.
- Aggregate headroom = Sum(P46 cap - active connections) across all eligible CSPs in zone, excluding exiting CSP and CSPs in S1-S5.
- If aggregate headroom >= P67 x exiting CSP's active connections, signal = TRUE
- Otherwise, signal = FALSE
- COVERAGE_STATE is evaluated against the current effective cap at time of Exit OS query, not pending recalibrations.
- Signal is zone-specific and CSP-specific

**Signal contract:**
- Consumed by Exit OS for S4 completion gate (condition 3)
- If COVERAGE_STATE = FALSE, Exit OS relies on T_execute hard cutoff
- If this OS is unavailable, Exit OS S4 condition (3) is disabled

### 2.11 Effective Coverage Model

**Dual model:**
- declared_coverage(csp, subzone) — CSP claim (input). Initial truth.
- effective_coverage(csp, subzone) — system truth. D&A uses this ONLY.

**Signals:** Per (csp_id, subzone_id, window): install_attempts, install_successes, install_failures, failure_reason_code (must distinguish coverage_unavailable per BDN-CL-02).

**Shrink rule:** IF install_attempts >= P_CAP_MIN_SAMPLE AND coverage_success_rate < P_CAP_MIN_SUCCESS_RATE AND persists for P_CAP_SHRINK_PERSISTENCE windows -> shrink effective_coverage. Emit COVERAGE_SHRUNK.

**Restore rule:** Success rate recovers for P_CAP_RESTORE_PERSISTENCE windows -> expand effective_coverage back. Emit COVERAGE_RESTORED.

**Reason filtering (critical):** Only coverage-related failures count (COVERAGE_NOT_FEASIBLE, NOT_FEASIBLE per BDN-CL-02 sub-reason). Exclude: customer no-show, reschedule, pricing confusion.

**Confidence gate:** Only HIGH-confidence sub-reasons drive immediate shrink/restore. MEDIUM-confidence requires persistence threshold. LOW-confidence excluded entirely.

**Granularity:** Subzone/cluster level, not whole zone.

**No CSP self-override. No manual ops-driven shrink. System-verified only.**

### 2.12 Over-Cap Tracking

When D&A emits P46_BREACH_BY_CONTINUITY, Capacity OS:
1. Tracks breach: CSP, zone, breach amount, duration, reason.
2. Surfaces overage to Visibility/RMS (not displayed as healthy capacity).
3. Monitors P_CAP_BREACH_MAX_DURATION timer.

**Forced stop at timeout:** If over-cap persists beyond P_CAP_BREACH_MAX_DURATION -> emit CAPACITY_BREACH_CRITICAL. D&A must stop all allocation. This is a forced reduction, not a notification.

**Post-forced-stop zone state:** Zone remains SUPPLY_CONSTRAINED with zero allocation flowing. Existing connections enter U2 path. If P_U2_MAX_DAYS expires -> ZONE_SUPPLY_EXHAUSTED. If ZONE_INACTIVE entry criteria met -> ZONE_INACTIVE. Precedence rule: ZONE_INACTIVE supersedes SUPPLY_CONSTRAINED once entry criteria are met. A zone cannot be both. ZONE_INACTIVE is terminal until reversed.

### 2.13 SUPPLY_CONSTRAINED Zone State

Entry: on receipt of ZONE_SUPPLY_DEFICIT_SIGNAL from D&A. This is a state transition trigger.

**On entry, Capacity OS must:**
1. Update zone state to SUPPLY_CONSTRAINED.
2. Emit ZONE_SUPPLY_ACTION_REQUIRED with zone details and constraint severity. Execution of supply actions (partner onboarding, acquisition, incentives, infra enablement) is owned by the Strategy & Operations layer (NS5), not CCS. CCS's responsibility ends at signal emission. CCS does not execute, schedule, or track supply actions.
3. Emit ZONE_CAPACITY_DEFICIT_CONFIRMED (state change acknowledgment).

**On recovery:** When new CSP onboarded or condition resolves -> emit ZONE_SUPPLY_RECOVERY_DETECTED. D&A exits continuity mode.

### 2.14 RETIRING Bounded

P_ZONE_RETIRING_MAX (hard cap on RETIRING duration). At expiry, Capacity OS recomputes to correct effective coverage state based on then-current supply. Not a simple "revert" — full recomputation. RETIRING cannot be permanent. Timer is mandatory.

---

## §3 Primitives Implemented

### 3.1 Constitutional Primitives

| Primitive | How This OS Implements It |
|---|---|
| **P1 — System-Led Demand** | Zone definitions, eligibility, and capacity caps are system-determined. No CSP self-declares capacity or zone presence. |
| **P4 — Risk Centralization** | Wiom owns supply topology risk. CSP cannot negotiate zone boundaries, capacity caps, or eligibility criteria. Redundancy risk is surfaced and escalated. |
| **P5 — Quality-Gated Growth** | Capacity expansion requires sustained COMPLIANT performance under load. Quality is a precondition for growth. |
| **P6 — Pattern-Based Enforcement** | Cap contraction and eligibility revocation follow pattern evaluation, not single-event triggers. |
| **P7 — No Territory Entitlement** | Zone authorization does not create ownership. Eligibility is structural and revocable. |
| **P8 — Role-Appropriate Visibility** | CSPs see their zone authorization status and current P46 cap. They do not see classification methodology, calibration algorithm, other CSPs' caps, or redundancy assessment internals. |
| **P11 — Replaceability** | Redundancy assessment and escalation ensure no zone silently becomes dependent on a single CSP. |

### 3.2 Economic Primitives

| Primitive | How This OS Implements It |
|---|---|
| **E1 — No Retroactive Changes** | Cap changes are forward-effective only. Active connections never retroactively invalidated. |
| **E3 — No Invisible Starvation** | Cap contraction is never silent. Always visible in Dashboard. |

### 3.3 Fairness Primitives

| Primitive | How This OS Implements It |
|---|---|
| **F2 — Allocation Fairness** | Inputs to allocation (caps, eligibility) are system-derived and auditable. |
| **F4 — Transparency** | Every zone change, eligibility change, and cap adjustment is logged with full audit trail. |

### 3.4 Stability Primitives

| Primitive | How This OS Implements It |
|---|---|
| **S2 — No Territory Entitlement** | Zone eligibility is earned and revocable. |
| **S3 — Exit Is Valid** | Zone topology remains functional when any CSP exits. COVERAGE_STATE signal enables Exit OS to assess impact. |

---

## §4 States & Transitions

### 4.1 Zone State (Per Zone)

```
PROPOSED -> ACTIVE -> [RESTRUCTURING] -> ACTIVE (new version)
                   -> RETIRING -> RETIRED
                   -> SUPPLY_CONSTRAINED -> ACTIVE (on recovery) or ZONE_INACTIVE
```

| State | Definition | Entry Condition |
|---|---|---|
| **PROPOSED** | Zone defined but not yet serviceable. No routing. | New zone created by this OS |
| **ACTIVE** | Zone is live. D&A OS routes within it. | At least one eligible CSP authorized, or zone created to capture demand |
| **RESTRUCTURING** | Zone boundaries or classification being modified. Existing allocations maintained under prior version. | This OS initiates boundary change |
| **RETIRING** | Zone being deactivated. No new allocations. Existing connections being migrated. Bounded by P_ZONE_RETIRING_MAX. | This OS initiates retirement |
| **RETIRED** | Zone deactivated. No connections. No routing. | All connections migrated or terminated. Archive only. |
| **SUPPLY_CONSTRAINED** | Zone has supply deficit. ZONE_SUPPLY_ACTION_REQUIRED emitted to NS5. | ZONE_SUPPLY_DEFICIT_SIGNAL received from D&A |
| **ZONE_INACTIVE** | Terminal no-supply state. Zero CSPs for sustained period. | All of: (a) zero active connections in zone (CCS-derived from allocation state), AND (b) pipeline_present = false (consumed from ZONE_PIPELINE_STATUS emitted by Strategy/Onboarding layer NS5), AND (c) zero CSPs >= P_ZONE_INACTIVE_PERSISTENCE, AND (d) Capacity confirms. Hard to enter. Fallback: if ZONE_PIPELINE_STATUS has never been received for a zone, CCS defaults to pipeline_present = false — conservative fallback, zones without pipeline data trend toward INACTIVE. |

**State rules:**
- Zone state is this OS's authority. No other OS modifies zone state.
- RESTRUCTURING -> ACTIVE requires all existing connections mapped to new zone version.
- RETIRING requires ACTIVE_CONNECTION_COUNT = 0 before RETIRED. Stays RETIRING until count reaches zero. Bounded by P_ZONE_RETIRING_MAX — at expiry, state is recomputed from current supply reality.
- ZONE_INACTIVE supersedes SUPPLY_CONSTRAINED once entry criteria are met. ZONE_INACTIVE is terminal until reversed.
- If ZONE_INACTIVE conditions change -> reversed -> ZONE_REACTIVATION_POOL activated.

### 4.2 CSP-Zone Eligibility State (Per CSP per Zone)

| State | Definition | Entry Condition |
|---|---|---|
| **AUTHORIZED** | CSP eligible to receive allocations in this zone | This OS authorizes based on structural criteria |
| **SUSPENDED** | CSP temporarily ineligible. Existing connections unaffected. | Pattern-based evaluation triggers suspension |
| **REVOKED** | CSP permanently removed from zone eligibility. | Structural criteria no longer met, or zone retiring |
| **PENDING** | CSP application under evaluation. Not yet eligible. | CSP expresses geographic capability; this OS evaluates |

**Transition rules:**
- AUTHORIZED -> SUSPENDED follows pattern-based evaluation (P6).
- SUSPENDED -> AUTHORIZED requires demonstrated recovery over P68 cycles.
- REVOKED is terminal for current authorization cycle. Re-authorization requires fresh evaluation.

### 4.3 Capacity Cap State (Per CSP per Zone)

| Event | Trigger | Effect |
|---|---|---|
| **Initial cap set** | CSP authorized for zone | P65 (initial conservative cap) applied |
| **Cap expansion** | N cycles COMPLIANT at >=80% cap (P60) | Cap increases by P61 proportional increment. Forward-effective. |
| **Cap contraction** | N cycles degraded under load (P62, P63) | Cap decreases by P64 proportional decrement. Forward-effective. Existing connections unaffected. |
| **Cap freeze** | CSP in AT_RISK or NON_COMPLIANT | No expansion. No contraction. Both evaluation paths suspended. Qualifying cycles preserved, not reset. |
| **Cap reset** | CSP re-authorized after revocation | Returns to P65 initial cap. |

**Cap rules:**
- Cap is per-CSP per-zone. Cap changes take effect at cycle boundary. No mid-cycle changes.
- Minimum cap = P65 during normal operation. Cap = 1 only as absolute system minimum.
- Capacity expansion may continue even if D&A OS has applied Tier 3 growth throttle; throttle affects allocation eligibility, not P46 calibration.
- All cap changes logged with full audit trail.

### 4.4 Redundancy State (Per Zone)

| State | Definition | Criteria |
|---|---|---|
| **REDUNDANT** | Multiple eligible CSPs with meaningful capacity | >=2 eligible CSPs AND no single CSP holds >P56 of zone connections |
| **CONCENTRATED** | Multiple CSPs exist but one dominates | >=2 eligible CSPs BUT one CSP holds >P56 of zone connections |
| **SINGLE_CSP** | Only one eligible CSP in zone | Eligible CSP count = 1 |
| **NO_SUPPLY** | Zero eligible CSPs | Eligible CSP count = 0. ZONE_SUPPLY_PRESSURE emitted. |

**P55 (CCO_N_ZONE_REDUNDANCY_CRITICAL)** = Tier 2 CRITICAL threshold. When zone redundancy drops below P55, ZONE_REDUNDANCY_CRITICAL is emitted with remediation obligation. P55 is stricter than P56 (PRESSURE advisory threshold). P55 < P56. PRESSURE fires first (advisory at P56 boundary). CRITICAL fires second (binding action at P55 boundary).

Redundancy state is computed at cycle boundary. Diagnostic — does not directly trigger allocation changes.

---

## §5 Parameters & Thresholds (SPR-Registered)

| Param ID | Key | Description | Proposed Value | Scope | Tier |
|---|---|---|---|---|---|
| P55 | CCO_N_ZONE_REDUNDANCY_CRITICAL | Zone redundancy threshold for Tier 2 CRITICAL emission. Binding action trigger. When redundancy drops below P55, ZONE_REDUNDANCY_CRITICAL is emitted to DAS with remediation obligation. | TBD — Satyam sets before codegen | Global | Calibration |
| P56 | CCO_N_ZONE_REDUNDANCY_PRESSURE | Zone redundancy threshold for Tier 1 PRESSURE advisory. P55 < P56. PRESSURE (P56) is advisory. CRITICAL (P55) is binding. | TBD — Satyam sets before codegen | Global | Calibration |
| P60 | N_expansion_qualifying_cycles | Consecutive COMPLIANT cycles at >=80% cap for expansion | 3 cycles | Per-zone | Tier 2 |
| P61 | M_expansion_increment | Expansion increment as % of current cap | 10% (rounded up, min +5) | Per-zone | Tier 2 |
| P62 | N_contraction_qualifying_cycles | Consecutive degradation cycles under load before contraction | 4 cycles | Per-zone | Tier 2 |
| P63 | M_contraction_load_threshold | Minimum load ratio for contraction to apply | 60% of cap | Per-zone | Tier 2 |
| P64 | M_contraction_decrement | Contraction decrement as % of current cap | 5% (rounded up, min -5) | Per-zone | Tier 2 |
| P65 | N_initial_cap | Starting capacity cap for newly authorized CSP | 50 connections | Per-zone | Tier 2 |
| P66 | N_remediation_plan_deadline | Max cycles after Tier 2 signal to submit remediation plan | 2 cycles | Global | Tier 1 |
| P67 | M_alternate_coverage_threshold | Minimum alternate headroom for COVERAGE_STATE = TRUE | 30% | Global | Tier 2 |
| P68 | N_eligibility_recovery_cycles | Consecutive COMPLIANT cycles to restore SUSPENDED eligibility | 2 cycles | Per-zone | Tier 2 |
| P69 | N_zone_version_propagation_delay | Cycles between zone version change and D&A adoption | 1 cycle | Global | Tier 2 |
| P70 | T_cross_zone_directive_max_validity | Maximum validity period for cross-zone directives | 30 days | Global | Tier 2 |
| P71 | N_zone_classification_review_cadence | Cycles between scheduled ZC reviews | 12 cycles | Global | Tier 2 |
| P72 | N_min_zone_connections_for_classification | Minimum connections before classification is meaningful | 20 connections | Per-zone | Tier 3 |
| P73 | N_contraction_floor_review_window | Rolling window for two floor-hits triggering eligibility review | 6 cycles | Per-zone | Tier 2 |
| T_ZONE_RECLASS_PERSISTENCE | zone_reclass_persistence | Min duration candidate zone class must remain stable | TBD | Global | Calibration |
| P_CAP_BREACH_MAX_DURATION | breach_max_duration | Max time a CSP may remain above P46 before forced stop | TBD (30-60 days) | Per-zone | Calibration |
| P_ZONE_RETIRING_MAX | zone_retiring_max_duration | Max time a zone may remain in RETIRING | TBD | Global | Calibration |
| P_CAP_MIN_SAMPLE | coverage_min_sample | Min install attempts before coverage success rate evaluated | TBD | Per-subzone | Calibration |
| P_CAP_MIN_SUCCESS_RATE | coverage_min_success_rate | Floor coverage success rate; below -> shrink candidate | TBD (70-80%) | Per-subzone | Calibration |
| P_CAP_SHRINK_PERSISTENCE | coverage_shrink_persistence | Consecutive windows below threshold before shrink | TBD | Per-subzone | Calibration |
| P_CAP_RESTORE_PERSISTENCE | coverage_restore_persistence | Consecutive windows above threshold before restore | TBD (2-3) | Per-subzone | Calibration |
| P_CAP_SECOND_CSP_TARGET | time_to_second_csp_slo | Target time to onboard second CSP in single-provider zone. Visibility SLO. | TBD (2-4 weeks urban) | Per-zone | Calibration |
| P_CONTINUITY_MAX_DURATION | continuity_max_duration | Max time zone may remain in continuity mode before escalation | TBD | Global | Calibration |

---

## §6 Wave Assignment & Dependencies

### 6.1 Wave Assignment

**Wave 2** — Levers & Lifecycle. This OS is drafted after D&A OS v1.1 (locked) because D&A OS defines the interface contracts this OS must satisfy.

### 6.2 Upstream Dependencies (Reads From)

| Source OS | Signal Consumed | Purpose |
|---|---|---|
| Quality OS v1.6 | SLA State per CSP | P46 expansion/contraction evaluation, eligibility assessment |
| Quality OS v1.6 | SLA pattern history | Pattern-based contraction |
| Enforcement & FPV OS v1.4 | Suspension state | Eligibility suspension input |
| Exit OS v1.6 | Exit state (S0-S6), exiting CSP connection count | COVERAGE_STATE computation, zone restructuring triggers |
| D&A OS v1.2 | ZONE_REDUNDANCY_PRESSURE (Tier 1) | Monitoring signal |
| D&A OS v1.2 | ZONE_REDUNDANCY_CRITICAL (Tier 2) | Binding remediation obligation |
| D&A OS v1.2 | ZONE_DEMAND_PRESSURE | Demand/supply ratio input |
| D&A OS v1.2 | Zone share and connection stock per CSP per zone | Cap calibration and redundancy assessment |
| D&A OS v1.2 | P46_BREACH_BY_CONTINUITY | Over-cap breach tracking |
| D&A OS v1.2 | ZONE_SUPPLY_DEFICIT_SIGNAL | Supply deficit state trigger |
| Asset Custody OS v1.3 | Device custody confirmation per CSP | Authorization prerequisite |
| Connection Lifecycle OS v1.1 | CL_CONNECTION_ACTIVATED, CL_CONNECTION_PAUSED, CL_DEACTIVATION_INITIATED | Active connection count for P46 load ratio |
| Strategy/Onboarding layer (NS5) | ZONE_PIPELINE_STATUS | ZONE_INACTIVE guard — pipeline_present boolean per zone |
| SPR v1.2 | Parameters P60-P73+ | Parameter governance |

### 6.3 Downstream Dependencies (Writes To)

| Target OS | Signal Emitted | Trigger |
|---|---|---|
| D&A OS v1.2 | ZONE_DEFINITION, ZONE_CLASSIFICATION | Zone state change |
| D&A OS v1.2 | CSP_ZONE_ELIGIBILITY | Authorization/suspension/revocation |
| D&A OS v1.2 | P46 per CSP per zone | Cap calibration |
| D&A OS v1.2 | CROSS_ZONE_DIRECTIVE | Cross-zone routing needed |
| Exit OS v1.6 | COVERAGE_STATE_ALTERNATE_AVAILABLE | S4 gate evaluation |
| Dashboard OS | Zone topology, eligibility maps, cap history, redundancy state | Continuous |
| Strategy layer | ZONE_SUPPLY_PRESSURE, ZONE_VIABILITY | Structural gaps |
| Strategy & Operations layer (NS5) | ZONE_SUPPLY_ACTION_REQUIRED | Zone entered SUPPLY_CONSTRAINED — supply action execution owned by NS5 |
| Strategy layer + Dashboard OS | STRUCTURAL_NON_COMPLIANCE | Tier 2 deadline exceeded |
| D&A OS | CAPACITY_BREACH_CRITICAL | Breach timeout |
| D&A OS | ZONE_CAPACITY_DEFICIT_CONFIRMED, ZONE_SUPPLY_RECOVERY_DETECTED | Supply deficit lifecycle |
| D&A OS, Visibility | COVERAGE_SHRUNK, COVERAGE_RESTORED | Coverage shrink/restore |
| Visibility | ZONE_SUPPLY_DEFICIT_PERSISTING | Second CSP target missed |

---

## §7 Interface Contract

### 7.1 Reads-From

| Source | Signal / Data | Binding | Frequency |
|---|---|---|---|
| Quality OS v1.6 | SLA_STATE per CSP | At cycle boundary | Per cycle |
| Quality OS v1.6 | SLA_PATTERN per CSP (rolling) | At cycle boundary | Per cycle |
| Enforcement OS v1.4 | ENFORCEMENT_STATE per CSP | At event | On enforcement action |
| Exit OS v1.6 | EXIT_STATE per CSP, connection count | At event | On exit state change |
| D&A OS v1.2 | ZONE_REDUNDANCY_PRESSURE | At cycle boundary | Tier 1 advisory |
| D&A OS v1.2 | ZONE_REDUNDANCY_CRITICAL | At event (binding) | Tier 2 escalation |
| D&A OS v1.2 | ZONE_DEMAND_PRESSURE | At cycle boundary | Per cycle |
| D&A OS v1.2 | Zone share per CSP, connection stock per zone | At cycle boundary | Per cycle |
| D&A OS v1.2 | P46_BREACH_BY_CONTINUITY | At event | On breach |
| D&A OS v1.2 | ZONE_SUPPLY_DEFICIT_SIGNAL | At event | On deficit |
| Asset Custody OS v1.3 | CUSTODY_STATE per CSP | At event | On custody change |
| CL OS v1.1 | CL_CONNECTION_ACTIVATED, CL_CONNECTION_PAUSED, CL_DEACTIVATION_INITIATED | At event | On connection state change |
| Strategy/Onboarding layer (NS5) | ZONE_PIPELINE_STATUS (pipeline_present boolean per zone) | At event | On pipeline status change |
| SPR v1.2 | Parameters | At cycle boundary / event | Per applicable tempo |

### 7.2 Writes-To

| Target | Signal / Data | Trigger |
|---|---|---|
| D&A OS v1.2 | ZONE_DEFINITION | Zone state change |
| D&A OS v1.2 | ZONE_CLASSIFICATION | Classification change |
| D&A OS v1.2 | CSP_ZONE_ELIGIBILITY | Eligibility change |
| D&A OS v1.2 | CAPACITY_CAP (P46) | Cap calibration |
| D&A OS v1.2 | CROSS_ZONE_DIRECTIVE | Cross-zone routing required |
| Exit OS v1.6 | COVERAGE_STATE_ALTERNATE_AVAILABLE | Exit OS S4 gate query |
| Dashboard OS | Zone topology, redundancy state, cap history | Continuous |
| Strategy layer | ZONE_SUPPLY_PRESSURE (ADVISORY/CRITICAL) | Structural gap unremediated |
| Strategy & Operations layer (NS5) | ZONE_SUPPLY_ACTION_REQUIRED | Zone entered SUPPLY_CONSTRAINED — supply action execution owned by NS5 |
| D&A OS | CAPACITY_BREACH_CRITICAL | Breach timeout |
| D&A OS | ZONE_CAPACITY_DEFICIT_CONFIRMED | Zone entered SUPPLY_CONSTRAINED |
| D&A OS | ZONE_SUPPLY_RECOVERY_DETECTED | Zone supply recovered |
| D&A OS, Visibility | COVERAGE_SHRUNK | Effective coverage reduced for CSP in subzone |
| D&A OS, Visibility | COVERAGE_RESTORED | Effective coverage restored for CSP in subzone |
| Visibility | ZONE_SUPPLY_DEFICIT_PERSISTING | P_CAP_SECOND_CSP_TARGET missed |

### 7.3 Contract Rules

- All signals are system-verifiable. No narrative.
- Topology Domain signals propagate with version and effective date.
- Calibration Domain signals take effect at next cycle boundary.
- COVERAGE_STATE is computed on demand, not pre-cached.
- Remediation plans must be structured: action type + timeline + expected outcome.
- This OS does not emit allocation recommendations.
- There is no emergency override for zone definitions, eligibility, or capacity caps.

---

## §8 Invariants

| ID | Invariant | Rationale |
|---|---|---|
| **INV-CCO-01** | Every serviceable address maps to exactly one active zone. No overlap. No orphan addresses. | Single geographic truth. |
| **INV-CCO-02** | Zone definitions are versioned. Every version change logged. | Audit trail. Prevents silent drift. |
| **INV-CCO-03** | P46 capacity cap is performance-derived and system-set. No self-declaration. No negotiation. No manual override. | P1, P4. |
| **INV-CCO-04** | Cap expansion requires sustained COMPLIANT performance at >=80% of current cap. No exceptions. | P5. |
| **INV-CCO-05** | Cap contraction follows pattern-based evaluation (P6). Single bad cycle does not contract. | P6 consistency. |
| **INV-CCO-06** | Zone Classification governs escalation timing only. Does NOT alter allocation hierarchy, quality precedence, or routing logic. | Prevents classification as escape hatch. |
| **INV-CCO-07** | Tier 3 (growth throttle) must exist for ALL zone classifications. ZC-C zones get more time, not exemption. | P11. Constitutional replaceability. |
| **INV-CCO-08** | Tier 2 requires structural remediation plan within P66 cycles. Acknowledgment without action is non-compliant. STRUCTURAL_NON_COMPLIANCE emitted if deadline exceeded. A valid REMEDIATION_PLAN_SUBMITTED event constitutes plan acceptance. Submission = acceptance. No separate admin approval workflow exists. remediation_plan_accepted is set to true on first valid submission receipt. Invalid submissions (missing required fields, referencing non-existent zone) do not constitute acceptance. | Constitutional obligation. |
| **INV-CCO-09** | CSP-zone eligibility is structural and revocable. No entitlement through tenure. | P7, S2. |
| **INV-CCO-10** | Zone retirement requires ACTIVE_CONNECTION_COUNT = 0 before RETIRED. | Customer protection. |
| **INV-CCO-11** | Cross-zone directives have explicit validity not exceeding P70. No auto-renewal. Renewal requires new structural assessment ID. | Prevents topology drift. |
| **INV-CCO-12** | Cap contraction does not trigger reallocation of existing connections. Forward-effective only. | E1. |
| **INV-CCO-13** | This OS does not determine, influence, or optimize allocation decisions. D&A OS is sole allocation authority. | Boundary clarity. |
| **INV-CCO-14** | COVERAGE_STATE_ALTERNATE_AVAILABLE is computed from system-verifiable data. No estimation. | Clean signal for Exit OS. |
| **INV-CCO-15** | All cap, eligibility, and zone changes logged with full audit trail. | F4. |
| **INV-CCO-16** | Cap contraction cannot push below P65. Two floor-hits in P73 cycles triggers eligibility review. Single hit logged, not actioned. | Pattern-consistent. |
| **INV-CCO-17** | No Mutual Alternate Counting. CSPs in exit-active states (S1-S5) must not be counted as alternate supply for each other or for any zone coverage computation. | COVERAGE_STATE reflects only operationally available CSPs. |
| **INV-CCO-18** | RETIRING Is Bounded. No zone may remain in RETIRING beyond P_ZONE_RETIRING_MAX. At expiry, state is recomputed. | Prevents permanent RETIRING limbo. |
| **INV-CCO-19** | Effective Coverage Is Outcome-Derived. D&A must route using effective_coverage, not declared_coverage. Install outcomes are the correction. Persistent coverage-attributed failures shrink routable area automatically. | System truth over CSP claims. |

---

## §9 Trade-offs

| ID | Trade-off | What We Chose | What We Gave Up | Why |
|---|---|---|---|---|
| **TRD-CCO-01** | Performance-derived caps vs CSP-declared | Performance-derived (P46 is system-set) | CSPs cannot self-declare capacity | System-derived caps are verifiable and non-negotiable. |
| **TRD-CCO-02** | Conservative initial cap vs generous | Conservative (P65) | New CSPs grow slowly | Customer experience protection. Prove capability before scale. |
| **TRD-CCO-03** | Pattern-based contraction vs immediate | Pattern-based (P62 cycles) | Slower response to genuinely degraded CSPs | P6 consistency. Investment predictability. |
| **TRD-CCO-04** | Contraction only under load vs anytime | Only under load (P63) | Underutilized CSP with poor quality keeps cap | Quality-while-underutilized is Quality OS's concern. |
| **TRD-CCO-05** | ZC as timing modifier vs routing exception | Timing modifier (P59 multiplier) | Rural zones cannot escape redundancy | Classification is maturity layer, not escape hatch. |
| **TRD-CCO-06** | Structural remediation vs commercial recruitment | Structural only | Cannot recruit new CSPs | Boundary clarity. Recruitment is Strategy layer. |
| **TRD-CCO-07** | On-demand COVERAGE_STATE vs pre-cached | On-demand computation | Slightly slower S4 gate | Accuracy > speed. |
| **TRD-CCO-08** | Versioned zone changes with delay vs immediate | Versioned with P69 delay | 1-cycle delay | Prevents mid-cycle disruption. |
| **TRD-CCO-09** | No standing cross-zone directives | Expiring only | Administrative overhead | Prevents topology drift. |
| **TRD-CCO-10** | Expansion regardless of concentration | Expansion regardless — concentration is D&A domain | Deepens concentration in SINGLE_CSP zones | By design. Capacity governs quality-under-load truth. D&A handles concentration via Tier 3. |

---

## §10 Structural Assumptions

| ID | Assumption | Risk if Wrong | Mitigation |
|---|---|---|---|
| **ASM-CCO-01** | Quality OS SLA State is current at cycle boundary | Stale data -> wrong calibration | Degraded mode: cap calibration pauses. |
| **ASM-CCO-02** | D&A OS data accurate at cycle boundary | Inaccurate stock -> wrong assessment | D&A OS data is authoritative. |
| **ASM-CCO-03** | Geographic polygons sufficient for address mapping | Routing failure for unmapped addresses | Unmapped defaults to nearest zone with audit flag. |
| **ASM-CCO-04** | Strategy layer exists for supply pressure signals | Signals go unread | Interim: Dashboard OS surfaces for visibility. |
| **ASM-CCO-05** | CSP operational reach is verifiable | CSP authorized but can't serve | Asset Custody + Quality OS confirm. |
| **ASM-CCO-06** | Cap calibration is tunable via SPR | Algorithm changes require OS unlock | Logic parameterized (P60-P65). |
| **ASM-CCO-07** | Zone Classification stable (P71 cadence) | Oscillating P59 multiplier | Min P71 cadence, audit trail. |
| **ASM-CCO-08** | Exit OS pushes connection count for COVERAGE_STATE | Cannot compute if not pushed | Degraded mode: S4 condition (3) disabled. |

---

## §11 Feedback Loops

### LOOP-CCO-01: Quality -> Cap Expansion -> More Connections -> Sustained Quality

CSP maintains COMPLIANT at >=80% cap -> cap expands -> D&A routes more connections -> larger measurement surface -> sustained quality -> continued expansion. Primary growth mechanism.

### LOOP-CCO-02: Load Degradation -> Cap Contraction -> Reduced Routing -> Recovery

Quality degrades under load -> cap contracts -> fewer new connections -> recovery space. Contraction is breathing room, not punishment.

### LOOP-CCO-03: Redundancy Pressure -> Remediation -> Zone Health

D&A emits Tier 1 -> this OS monitors -> Tier 2 -> remediation plan -> authorize additional CSP or restructure zone -> redundancy restored. Pressure creates binding structural response.

### LOOP-CCO-04: Exit -> Coverage Gap -> Supply Pressure -> Strategy

CSP exits -> COVERAGE_STATE evaluated -> supply gap -> ZONE_SUPPLY_PRESSURE -> Strategy layer. Supply gaps are never silent.

### LOOP-CCO-05: Zone Classification -> Escalation Timing -> Remediation Pacing

ZC-C -> P59 = 2x -> slower escalation -> more time. Zone evolves -> reclassify -> tighter discipline.

---

## §12 Failure Modes & Rollback

| ID | Failure Mode | System Behavior | Recovery |
|---|---|---|---|
| **FM-CCO-01** | Quality OS unavailable | Cap calibration pauses. No expansion/contraction. Paused cycles don't count. | Resume when restored. No retroactive adjustments. |
| **FM-CCO-02** | D&A OS data unavailable | Redundancy assessment pauses. Use last-known data. | Resume when restored. |
| **FM-CCO-03** | Tier 2 deadline exceeded | STRUCTURAL_NON_COMPLIANCE emitted. Tier 3 continues. | Late remediation accepted but flagged. |
| **FM-CCO-04** | Zone boundary conflict | Default to lower zone ID. Must resolve before next cycle. | Flag conflict. |
| **FM-CCO-05** | CSP authorized, no device custody | ELIGIBILITY_INCONSISTENCY flag. Initiate eligibility review. | D&A sees zero capability. |
| **FM-CCO-06** | All CSPs exit zone | NO_SUPPLY. ZONE_SUPPLY_PRESSURE CRITICAL. | Connections enter REALLOCATION_PENDING. |
| **FM-CCO-07** | Cap expansion creates concentration | Normal — D&A handles via INV-DAO-16. This OS does not self-throttle. | By design (TRD-CCO-10). |
| **FM-CCO-08** | Cross-zone directive expires with active connections | Reverts to zone-contained. Existing connections stay (sticky). | Renew or restructure. |
| **FM-CCO-09** | Zone retirement with active connections | RETIRING blocks new allocations. Cannot reach RETIRED. | Stays RETIRING until count=0. Bounded by P_ZONE_RETIRING_MAX. |
| **FM-CCO-10** | Duplicate zone definition | Reject. Existing zone takes precedence. | Log attempt. |
| **FM-CCO-11** | Exit OS unavailable for COVERAGE_STATE | COVERAGE_STATE = UNKNOWN. S4 condition (3) disabled. | T_execute cutoff applies. |

### Degraded Mode Principles

1. Last-known-good state used. Never estimate.
2. Cap calibration pauses. Paused cycles do not increment P60/P62 counters.
3. All degraded-mode decisions flagged.
4. Topology Domain continues (this OS's own data).
5. Calibration Domain pauses if upstream unavailable.
6. Redundancy assessment continues with local data.
7. Auto-resolves when upstream restores.

---

## §13 Version History & Change Log

| Version | Date | Change | Author |
|---|---|---|---|
| v0.1-v0.7 | 2026-03-02 | Iterative drafting through 7 consultant rounds. Two-domain structure, 16 invariants, 10 trade-offs, 11 failure modes, 14 parameters, 5 feedback loops. | Claude + Satyam + Consultant |
| v1.0 | 2026-03-02 | LOCKED. 9th locked OS. All consultant rounds incorporated. Resolves DA-EX-01, DA-EX-02, DA-EX-10, EX-EX-03. | Satyam + Claude + Consultant |
| v1.1 | 2026-03-07 | AMT-06 closure. CL OS v1.1 declared as active-count source. ACTIVE-only inclusion rule. Increment/decrement on CL events. Capacity OS does not maintain independent counter. Version references updated. LOCKED. | Claude + Consultant |
| v1.2 | 2026-03-19 | Amendment: (1) Zone reclassification three-layer model per BDN-CA-01 — T_ZONE_RECLASS_PERSISTENCE, asymmetric application. (2) Over-cap tracking + forced stop per BDN-CA-02 — CAPACITY_BREACH_CRITICAL, P_CAP_BREACH_MAX_DURATION. (3) Concurrent exit fix per BDN-CA-03 — S1-S5 excluded from coverage, INV-CCO-17. RETIRING bounded per P_ZONE_RETIRING_MAX, INV-CCO-18. (4) Coverage from outcomes per BDN-CA-04 — dual model, shrink/restore, 4 params, COVERAGE_SHRUNK/RESTORED, INV-CCO-19. (5) SUPPLY_CONSTRAINED state per BDN-DA-02. (6) Zone calibration per BDN-QU-06. (7) Tier 3 universal confirmed per DEC-CAP-05 — P_CAP_SECOND_CSP_TARGET, P_CONTINUITY_MAX_DURATION. | Satyam + Claude |
| v1.3 | 2026-03-23 | Amendment: (1) SUPPLY_CONSTRAINED action model — CCS emits ZONE_SUPPLY_ACTION_REQUIRED; supply action execution owned by NS5 Strategy & Operations layer, not CCS. Boundary rule updated. §7.2 signal added. (2) ZONE_INACTIVE pipeline guard — entry requires pipeline_present = false consumed from ZONE_PIPELINE_STATUS (NS5). Conservative fallback: absent signal defaults to false. §7.1 inbound signal added. (3) Remediation acceptance — valid REMEDIATION_PLAN_SUBMITTED = acceptance. No separate admin approval. INV-CCO-08 updated. Residue check: all "initiate supply actions", "no pipeline/no candidates" without data contract, "pending acceptance" resolved. | Satyam + Claude |
| v1.4 | 2026-03-24 | Amendment (SD Final Batch): (1) P55 (CCO_N_ZONE_REDUNDANCY_CRITICAL) authorized in §4.4 and §5 — Tier 2 CRITICAL threshold, binding action trigger. Previously existed in SPR v1.17 but was not authorized in CC OS, making CCS spec implementation ungoverned. P55 < P56 relationship defined: PRESSURE (P56) is advisory, CRITICAL (P55) is binding. (2) P56 (CCO_N_ZONE_REDUNDANCY_PRESSURE) added to §5 parameter table — was referenced in §4.4 redundancy state criteria but missing from formal parameter table. (3) ZONE_INACTIVE reversal (TZ-09): candidateCount > 0 guard removed at OS level. Reversal triggers on pipeline_present = true alone. candidateCount-based reversal guard deferred to v2 evaluation — add to CC OS if operational experience shows pipeline_present alone is insufficient. | Satyam + Claude |

### Lock Status

This document is LOCKED (v1.4). Any amendments require formal unlock procedure with version bump and consultant review.

---

## Appendix References (Not Embedded)

- **Appendix A** — Zone Definition Interface Specification (shared with D&A OS)
- **Appendix B** — P46 Calibration Specification
- **Appendix C** — Zone Classification Methodology
- **Appendix D** — Redundancy Remediation Playbooks
- **Appendix E** — Cross-Zone Routing Directive Specification

---

*End of Capacity & Coverage OS v1.4 — LOCKED*
