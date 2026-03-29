# Demand & Allocation OS v1.4 (LOCKED)

**Wave:** 2
**Status:** LOCKED — March 19, 2026
**Depends On:** Quality OS v1.10, Enforcement & FPV OS v1.6, Exit OS v1.7, Asset Custody OS v1.5, Compensation OS v1.9, SPR v1.17, CI OS v1.3
**Depended On By:** Exit OS, Compensation OS, Capacity & Coverage OS, Data Access & Dashboard OS, Connection Lifecycle OS v1.1

---

## §1 Objective

**What problem does this OS solve?**

Every "who serves this connection now?" decision must have a single structural authority. Without a unified allocation domain, new assignments and re-assignments fragment across separate logic paths, creating audit gaps, fairness drift, entitlement creep, and cross-OS ambiguity.

**What output does it produce?**

1. **Allocation State** — the authoritative CSP responsible for each connection.
2. **Exposure State** — each CSP's routing eligibility and intensity per zone.
3. **Routing Signals** — downstream signals consumable by Exit, Enforcement, Compensation, Capacity, and Dashboard OSes.

**What principle governs it?**

All allocation decisions are system-led (P1), quality-gated (P5), non-territorial (P7), replaceability-preserving (P11), and allocation-fair (F2). Adjacent OSes emit signals; this OS alone resolves service responsibility. There is never more than one routing authority.

**One-line lock:**
*"There is exactly one place in the system that decides who serves a connection — and it decides for every case."*

**Allocation principle (DEC-DA-02 CONFIRMED):**
Routing maximizes customer experience. No distribution fairness is enforced. Quality-maximizing allocation is Constitutional (P1 + P7). Fairness enforced via rules (caps, eligibility, patterns), not distribution.

---

## §2 Scope & Boundary

### 2.1 In Scope — Allocation Event Types

This OS is the sole authority for the "who serves" decision across ALL connection lifecycle events that require a CSP assignment or reassignment:

| Event Type | Trigger Source | Description |
|---|---|---|
| **New Assignment** | Connection Lifecycle OS v1.1 | First-time connection request enters routing engine |
| **Retry** | System (failed install) | Prior assignment failed; connection re-enters routing |
| **Reschedule** | Customer action | Customer changes timing — see §2.3 for persistence rules |
| **Slot Change** | System / Customer | Service window change requiring allocation revalidation |
| **Exit-Triggered Reassignment** | Exit OS | Serving CSP enters exit; connection must be rerouted |
| **Enforcement-Triggered Reassignment** | Enforcement OS | CSP suspended or routing-restricted; affected connections reroute |
| **Capacity-Triggered Reassignment** | Capacity & Coverage OS | Zone supply change makes current CSP ineligible |
| **Custody-Triggered Reassignment** | Asset Custody OS | Device-related constraint requires different CSP |

Every event type enters the same routing engine. No allocation decision exists outside this OS.

### 2.2 Out of Scope

This OS does NOT:

- Schedule technicians or manage appointment calendars (execution layer)
- Execute physical migration or installation (CSP operational domain)
- Communicate allocation decisions to users or CSPs (Communication Architecture / PCA)
- Determine compensation, bonuses, or payouts (Compensation OS)
- Perform enforcement actions (Enforcement OS)
- Define quality thresholds or SLA states (Quality OS)
- Own connection lifecycle states (Connection Lifecycle OS v1.1)
- Manage zone definitions or coverage mapping (Capacity & Coverage OS)

**Boundary rule:** This OS produces allocation truth. Other OSes consume it and orchestrate downstream actions.

### 2.3 Allocation Persistence vs. Re-entry (Critical Design Decision)

Not every connection event triggers re-allocation. The system distinguishes between:

**Scheduling events** (do NOT re-enter routing engine):
- Customer reschedules appointment time
- Customer changes preferred day
- Any timing change where the serving CSP remains eligible

**Allocation events** (MUST re-enter routing engine):
- Serving CSP enters exit state (any stage)
- Serving CSP becomes NON_COMPLIANT
- Serving CSP loses zone eligibility
- Serving CSP is suspended by Enforcement OS
- Prior install attempt failed (retry)
- System detects capacity constraint making current assignment unviable

**Rule:** Allocation State is sticky post-acceptance. Re-allocation requires a system-structural trigger, not a customer or scheduling event. A customer rescheduling does not penalize or dispossess the assigned CSP.

### 2.4 Zone as Allocation Unit

Allocation operates at the zone level. A zone is the atomic geographic unit defined by Capacity & Coverage OS. This OS does not define zones — it consumes zone definitions and routes within them.

---

## §3 Primitives Implemented

### 3.1 Constitutional Primitives

| Primitive | How This OS Implements It |
|---|---|
| **P1 — System-Led Demand** | Every allocation decision is produced by the routing engine. No human, CSP, or adjacent OS independently assigns a connection. |
| **P5 — Quality-Gated Growth** | Exposure intensity increases only for CSPs in sustained COMPLIANT state. NON_COMPLIANT CSPs receive zero new allocation. AT_RISK CSPs receive reduced allocation. |
| **P7 — No Territory Entitlement** | Zone presence does not create ownership. A CSP's allocation share is a function of eligibility and system state, not tenure or historical volume. |
| **P8 — Role-Appropriate Visibility** | CSPs see their Exposure State (eligibility band + relative intensity). They do not see routing algorithm internals, other CSPs' states, or allocation queue details. |
| **P11 — Replaceability** | No CSP assignment is permanent. Every connection can be rerouted if system conditions require it. No CSP accumulates structural irreplaceability through allocation volume alone. |

### 3.2 Economic Primitives

| Primitive | How This OS Implements It |
|---|---|
| **E1 — No Retroactive Changes** | Allocation changes are forward-effective only. A CSP already serving a connection is not retroactively penalized for past allocation decisions. |
| **E3 — No Invisible Starvation** | If a CSP's exposure is reduced, the Exposure State signal must reflect this. No silent demand suppression. |

### 3.3 Fairness Primitives

| Primitive | How This OS Implements It |
|---|---|
| **F2 — Allocation Fairness** | Among equally eligible CSPs in the same zone, allocation distribution must not be arbitrary or political. Allocation logic is deterministic and auditable. |
| **F4 — Transparency** | Every allocation decision is logged with: event type, eligible CSP set, selected CSP, selection rationale (parameter-derived), timestamp. Full audit trail. |

### 3.4 Stability Primitives

| Primitive | How This OS Implements It |
|---|---|
| **S2 — No Territory Entitlement** | Mirrors P7 at constraint level. Exposure is earned and reversible. |
| **S3 — Exit Is Valid** | Allocation must remain functional when any CSP exits. No single-CSP dependency that blocks exit processing. |

### 3.5 Allocation Philosophy (Locked)

**Allocation optimization objective is customer-experience maximizing.**

CSP ecosystem stability is enforced through structural constraints (exposure bands, capacity caps, ramp periods, recovery windows, no-starvation signals), not through routing preference smoothing or distribution balancing.

Allocation is not a fairness distribution mechanism. It does not ensure equal share, proportional share, or rotation-based share. It ensures that the most capable eligible CSP serves each connection, subject to structural constraints that prevent overload and preserve ecosystem viability.

If allocation optimization and CSP distribution conflict, allocation optimization prevails — within constraint gates.

**Allocation OS never optimizes for distribution symmetry.** Equal share, proportional share, and rotation-based share are not design goals. They are distributor-network patterns. Wiom is a capacity-governed network.

**Allocation OS never redistributes existing connections to achieve distribution symmetry.** Reallocation occurs only for system-structural triggers (exit, enforcement, capacity). A connection is never moved from CSP-A to CSP-B because CSP-B has fewer connections. The stock of active connections is the result of cumulative allocation decisions, not a target to be balanced. Concentration correction occurs only via growth throttle, not stock rebalancing.

---

## §4 States & Transitions

### 4.1 Allocation State (Per Connection)

Each connection has exactly one Allocation State at any time:

```
                                    ┌─ ACCEPTED → ACTIVE → [REALLOCATION_PENDING] → REASSIGNED
                                    │                                                    ↓
UNASSIGNED → ASSIGNED ──────────────┤                                                  ACTIVE
                                    │
                                    ├─ DECLINED → UNASSIGNED (immediate re-entry)
                                    │
                                    └─ [timeout] → UNASSIGNED (re-entry after P41)
```

| State | Definition | Entry Condition |
|---|---|---|
| **UNASSIGNED** | Connection request exists but no CSP assigned | New request enters system; or prior assignment voided via decline, timeout, or reallocation |
| **ASSIGNED** | System has selected a CSP; awaiting CSP response | Routing engine produces assignment |
| **DECLINED** | CSP has actively declined the assignment | CSP declines via system action. Transient state — immediately transitions to UNASSIGNED for re-routing. |
| **ACCEPTED** | CSP has confirmed acceptance; may have begun investment (wiring, site visit) | CSP confirms via system action |
| **ACTIVE** | Connection is live and being served by assigned CSP | Install complete, service activated |
| **REALLOCATION_PENDING** | Current assignment is being withdrawn due to system-structural trigger; connection queued for re-routing | Exit/Enforcement/Capacity signal received |
| **REASSIGNED** | New CSP assigned after reallocation; transitions to ACTIVE upon install | Routing engine produces new assignment |

**State rules:**
- A connection has exactly ONE Allocation State and exactly ONE assigned CSP at any time (INV-DAO-01)
- ASSIGNED → ACCEPTED is CSP-initiated (acceptance)
- ASSIGNED → DECLINED is CSP-initiated (active refusal). Connection immediately re-enters routing. No wait period.
- ASSIGNED → UNASSIGNED on timeout (P41 expiry). Connection re-enters routing.
- ACCEPTED → REALLOCATION_PENDING requires a system-structural trigger (INV-DAO-03)
- UNASSIGNED connections have a maximum dwell time (P40) before escalation
- ASSIGNED connections have a maximum acceptance window (P41) before timeout and re-entry
- Declined CSP is subject to P51 cooldown for that specific connection (cannot be re-assigned the same connection within cooldown)
- **Decline does not affect Exposure Band or routing eligibility in this OS.** Decline pattern signal is emitted to Quality OS and Enforcement OS for their evaluation (P6 — pattern-based enforcement). See INV-DAO-15.

### 4.2 Exposure State (Per CSP per Zone)

Each CSP has an Exposure State per zone that governs routing eligibility:

| Exposure Band | Meaning | Entry Condition | Allocation Effect |
|---|---|---|---|
| **ELIGIBLE_FULL** | Full routing intensity | COMPLIANT in Quality OS for ≥ P42 consecutive cycles | Receives proportional share of zone allocation |
| **ELIGIBLE_REDUCED** | Reduced routing intensity | AT_RISK in Quality OS; or recovery from NON_COMPLIANT within P43 window | Receives reduced share (P44 multiplier applied) |
| **ELIGIBLE_BASELINE** | Minimum viable allocation | Newly onboarded CSP within ramp period (P45 cycles) | Receives baseline allocation for evaluation |
| **INELIGIBLE_QUALITY** | Zero new allocation | NON_COMPLIANT in Quality OS | No new assignments; existing ACTIVE connections unaffected unless reassignment triggered |
| **INELIGIBLE_EXIT** | Zero new allocation | Exit OS state ≥ S1 | No new assignments; existing connections subject to exit reassignment protocol |
| **INELIGIBLE_ENFORCEMENT** | Zero new allocation | Suspended by Enforcement OS | No new assignments; existing connections subject to enforcement reassignment protocol |
| **INELIGIBLE_CAPACITY** | Zero new allocation | Zone eligibility revoked by Capacity & Coverage OS | No new assignments in this zone |
| **ELIGIBLE_CAPPED** | Zero new allocation in this zone (existing connections unaffected) | Capacity OS signals zone-level concentration throttle, OR INV-DAO-16 Tier 3 triggered | `ELIGIBLE_CAPPED` acts as an **additional gate on top of P46**, not a substitute. A CSP may be below their P46 cap but still ELIGIBLE_CAPPED due to zone concentration. P46 governs individual capacity. ELIGIBLE_CAPPED governs zone-level dominance. Both must pass for new allocation. CSP continues serving existing connections. Zone-specific — same CSP may be ELIGIBLE_FULL in other zones. **Applies regardless of SLA state** — a COMPLIANT CSP can be ELIGIBLE_CAPPED (redundancy is orthogonal to quality). **Recovery:** Throttle lifts only when BOTH: (1) ≥2 eligible CSPs exist in zone (counted pre-ELIGIBLE_CAPPED), AND (2) dominant CSP's zone share < P56. Both evaluated at cycle boundary. |

**Exposure rules:**
- Exposure State is re-evaluated at each allocation cycle (batch) or at event trigger (event-driven), not continuously
- Quality-based exposure changes follow pattern logic (P6), not single-event triggers
- Exposure band changes are forward-effective only (E1)
- CSP sees their Exposure Band but not the numeric intensity value or algorithm

**Key definitions for concentration and redundancy logic:**
- **Cycle boundary** = End of Quality OS evaluation cycle. This is the shared clock governing exposure recalculation, concentration measurement, and redundancy evaluation. All cycle-dependent calculations in this OS (zone share, exposure band re-evaluation, redundancy tier assessment) execute at this boundary. Keeping clocks aligned across OSes prevents drift between quality evaluation and allocation response. Allocation events occurring intra-cycle use last finalized exposure state until next cycle boundary — no mid-cycle recalculation.
- **Zone Share** = Active connections served by CSP / Total active connections in zone. Calculated at cycle boundary as instantaneous stock (not rolling average). Used by INV-DAO-16 and P56.
- **Eligible CSP count** (for redundancy evaluation) = CSPs whose Exposure Band ∉ {INELIGIBLE_*}, evaluated BEFORE applying ELIGIBLE_CAPPED status. This prevents the paradox where a Tier 3 throttle on CSP-A makes CSP-B appear as sole eligible, re-triggering the invariant against CSP-B.
- **Load Ratio** (for routing) = Active connections / P46 capacity cap. Used in §4.3 Stage 5 utilization ranking. Distinct from zone share.
- **Zone Classification** (Capacity OS owned, consumed by Allocation OS): Each zone is classified by Capacity & Coverage OS as:
  - **ZC-A** — Redundancy structurally viable (urban, high-density, multiple potential CSPs)
  - **ZC-B** — Redundancy feasible but constrained (peri-urban, moderate density)
  - **ZC-C** — Redundancy structurally limited due to density/economics (rural, low-density)
  Classification governs escalation timing of Tier 3 throttle under INV-DAO-16 via P59 multiplier, but does NOT alter allocation hierarchy, quality precedence, or routing logic. Zone classification is a maturity layer — not an escape hatch. Tier 3 must exist for all classifications.

### 4.3 Allocation Decision Flow (7-Stage Routing Pipeline)

Every allocation event enters a single routing pipeline. The pipeline has 7 stages executed in strict order. No stage may be skipped. No stage may be reordered.

```
EVENT ENTERS
    ↓
STAGE 0: Queue Priority (reallocation vs new demand)
    ↓
STAGE 1: Zone Resolution
    ↓
STAGE 2: Mode Detection (normal vs continuity vs emergency)
    ↓
STAGE 3: Eligibility Gate (binary pass/fail per CSP)
    ↓
STAGE 4: Quality Rank (categorical, not weighted)
    ↓
STAGE 5: Utilization Rank (within same quality band)
    ↓
STAGE 6: Deterministic Tiebreak
    ↓
SELECT → EMIT → LOG
```

#### Stage 0 — Queue Priority

Two queues exist. Reallocation drains first.

```
IF reallocation_queue is non-empty:
    process next reallocation event
ELSE:
    process next new_demand event
```

**Rate limits:**
- Per receiving CSP: max P_DA_REALLOC_BATCH_PER_CSP connections per cycle
- Per zone: max P_DA_REALLOC_BATCH_PER_ZONE connections per cycle
- Whichever limit hits first governs
- Overflow persists to next cycle

**Anti-starvation:** If reallocation queue persists beyond P_DA_REALLOC_STARVATION_CYCLES (build-spec value), new demand gets a minimum allocation floor. This floor must not violate continuity safety rules or P46 caps. Reallocation remains prioritized but not absolute blockade.

**Reallocation sources:** Exit-triggered (R2 immediate), enforcement-triggered, capacity-triggered, custody-triggered. All enter reallocation queue with trigger_source logged.

#### Stage 1 — Zone Resolution

```
zone_id = connection.zone_id  // immutable per CL OS v1.1 §2.2
zone_classification = Capacity_OS.get_effective_classification(zone_id)  // ZC-A, ZC-B, or ZC-C
zone_version = Capacity_OS.get_zone_version(zone_id)
```

Zone is fixed per connection. Zone classification determines P59 multiplier for Tier 3 timing but does NOT alter routing logic.

#### Stage 2 — Mode Detection

Three mutually exclusive modes. Check in order:

```
IF emergency_override_active(zone_id):
    mode = EMERGENCY
    apply override rules (Emergency Override Mode)
    SKIP to Stage 3 with override constraints

ELSE IF single_provider_zone(zone_id):
    mode = CONTINUITY
    apply continuity rules (Continuity Mode)
    CONTINUE to Stage 3 with continuity cap

ELSE:
    mode = NORMAL
    CONTINUE to Stage 3
```

**Emergency Override Mode:**
Active only when EMERGENCY_OVERRIDE_ACTIVATED is live and not expired. No routine manual override exists. A strictly governed emergency override (EO) path is available:

- **Allowed scopes (explicit, exhaustive):** Disaster/safety, regulatory/legal orders, platform-wide incident. No VIP. No partner requests. No commercial preference.
- **Powers:** Temporarily pin routing, suspend/force-enable zone routing, override caps within bounds. **Cannot:** change payouts, bypass FPV/integrity, create persistent entitlements.
- **Control:** Dual approval (Founder + Ops head). Emit EMERGENCY_OVERRIDE_ACTIVATED (scope, reason, expires_at). Visible in RMS. No silent use.
- **Time-bound:** P_EO_MAX_DURATION (default 6-24h). Auto-expire. Automatic reversion to quality-max routing.
- **Analytics:** All EO actions tagged for exclusion/inspection.
- Override auto-expires at P_EO_MAX_DURATION. All allocation decisions during override tagged `override_id` for analytics exclusion.

**Single-Provider Continuity Mode:**
Active when eligible_csp_count <= 1 in zone AND Tier 3 (INV-DAO-16) would drive allocation to zero.

```
effective_cap = P46 × P_DA_CONTINUITY_CAP_RATIO

// Safety floor check
IF csp.enforcement_posture IN {SUSPENDED, FPV_FLAGGED}:
    KILL continuity → allocation = ZERO
    emit ZONE_SUPPLY_DEFICIT_SIGNAL
    RETURN routing_failure

IF csp.enforcement_posture = RESTRICTED:
    continuity continues at reduced cap (effective_cap)

IF csp.enforcement_posture = PATTERN_WATCH:
    continuity continues at effective_cap (normal continuity)
```

On entry: emit SINGLE_PROVIDER_CONTINUITY_ACTIVE (zone_id, csp_id, cap_ratio, reason, started_at). Visible on dashboard.
On entry: emit ZONE_SUPPLY_DEFICIT_SIGNAL to Capacity OS. **This is a state transition trigger in Capacity OS, not a notification.** D&A detects. Capacity OS owns resolution.

**Exit conditions:** eligible_csp_count ≥ 2 OR CSP recovers above Tier 3 trigger. New CSP gets routing preference.
**No growth beyond cap:** No P46 increase or zone expansion during continuity mode.
**Ownership rule:** D&A must not hold persistent "deficit state" or drive supply strategy. D&A detects the condition and emits. Capacity OS owns the supply problem.

#### Stage 3 — Eligibility Gate

Binary pass/fail per CSP. ALL conditions must pass. Order of evaluation is optimization-only (fail-fast); all are checked.

```
FOR each csp IN zone.authorized_csps:

    // Gate 3a: Exposure band
    IF csp.exposure_band IN {INELIGIBLE_NON_COMPLIANT, INELIGIBLE_SUSPENDED,
                              INELIGIBLE_EXITING, INELIGIBLE_CAPPED}:
        FAIL("ineligible_band")

    // Gate 3b: Exit freeze
    IF csp.exit_state >= S1:
        FAIL("exit_freeze")

    // Gate 3c: Enforcement suspension
    IF csp.enforcement_posture = SUSPENDED:
        FAIL("suspended")

    // Gate 3d: FPV flag
    IF csp.enforcement_posture = FPV_FLAGGED:
        FAIL("fpv_flagged")

    // Gate 3e: Capacity cap (normal mode)
    IF mode = NORMAL AND csp.active_connections >= P46(csp, zone):
        FAIL("at_cap")

    // Gate 3e': Capacity cap (continuity mode)
    IF mode = CONTINUITY AND csp.active_connections >= effective_cap:
        FAIL("at_continuity_cap")

    // Gate 3f: CI routing taper (zone-scoped)
    IF csp.ci_taper_active AND zone_id IN csp.ci_taper_zone_ids:
        IF allocation_type = NEW_DEMAND:
            apply taper: eligible only for (P102 ratio) of normal assignment rate
            // Existing connections unaffected
            // Track taper_applied = true for this CSP

    // Gate 3g: Abort cooloff
    IF csp.last_exit_aborted_at + P_EX_COOLOFF_ABORT > now:
        IF allocation_type = ENFORCEMENT_REASSIGNMENT:
            FAIL("abort_cooloff")

    // Gate 3h: Parallel install warning
    IF event.parallel_install_warning = true:
        FAIL("parallel_install_active") // block until prior install resolves

    PASS → add to eligible_set
```

**If eligible_set is empty:**
- emit ALLOC_STATE_ROUTING_FAILURE (zone_id)
- connection enters retry queue (up to P50 attempts)
- after P50: escalation

**P46 continuity exception:** P46 is a hard cap for new demand assignments. However, for enforcement- or exit-triggered reassignment:
- D&A may assign above P46 ONLY for: CSP suspended, CSP exited, system deactivated source CSP.
- On breach: emit P46_BREACH_BY_CONTINUITY (csp_id, zone_id, breach_amount, breach_reason=ENFORCEMENT_REALLOCATION, source_csp_id).
- During breach: no new demand assignments to that CSP/zone. Only continuity-preserving reassignments if unavoidable.
- Prioritize future diversion away from breached CSP/zone.
- **Forced stop at breach timeout:** If over-cap persists beyond P_CAP_BREACH_MAX_DURATION → D&A must stop ALL allocation to the over-cap CSP in that zone (including continuity). Existing connections enter U2 path. Zone remains SUPPLY_CONSTRAINED in Capacity OS. Recovery path active throughout.

#### Stage 4 — Quality Rank

Categorical ranking. Higher band always wins. No weighting. No blending.

```
RANK eligible_set BY quality_band:

    Tier 1: COMPLIANT (QUAL_STATE = COMPLIANT across all domains)
    Tier 2: AT_RISK (QUAL_STATE = AT_RISK in any domain, none NON_COMPLIANT)
    Tier 3: ELIGIBLE_BASELINE (ramp period, < P45 cycles)
    Tier 4: ELIGIBLE_REDUCED (recovering from NON_COMPLIANT, P43 window)

// CSPs in Tier 1 ALWAYS rank above Tier 2, etc.
// No circumstance allows a Tier 2 CSP to outrank a Tier 1 CSP.
```

**NOT_EVALUABLE_ZERO_BASE:** CSPs with zero active connections and NOT_EVALUABLE_ZERO_BASE quality state are ranked at Tier 3 (ELIGIBLE_BASELINE equivalent). They are not penalized for having no measurement data, but they don't get COMPLIANT ranking either.

**INSUFFICIENT_DATA:** CSPs with INSUFFICIENT_DATA carry forward their prior quality state for routing purposes. If no prior state exists, ranked at Tier 3.

#### Stage 5 — Utilization Rank (within same quality band only)

```
FOR each quality_tier IN ranked_tiers:
    SORT csps_in_tier BY load_ratio ASC

    load_ratio = csp.active_connections / P46(csp, zone)

    // Lower load ratio = more headroom = preferred
```

This stage differentiates WITHIN a quality band. It never overrides quality ranking.

**Existing CSP preference:** If event carries `existing_csp_id` (same customer, same zone, active connection):
- Apply same-CSP routing preference within the same quality tier
- If existing_csp is eligible AND in highest available tier: assign to existing_csp regardless of load_ratio
- If existing_csp is ineligible or in lower tier: normal ranking applies
- Not a hard constraint — a preference hint

#### Stage 6 — Deterministic Tiebreaker (within same band + same load ratio)

```
SORT tied_csps BY onboarding_date ASC  // earlier onboarded wins

// Never random. Never round-robin. Deterministic and auditable.
```

#### Select, Emit, Log

```
selected_csp = highest_ranking CSP after all stages

// Emit
emit ALLOCATION_ACCEPTED(connection_id, csp_id=selected_csp, zone_id, allocation_id)
update csp.active_connections += 1

// If P46 breach (continuity mode)
IF csp.active_connections > P46(csp, zone):
    emit P46_BREACH_BY_CONTINUITY(csp_id, zone_id, breach_amount, reason)

// Log (immutable audit trail)
log {
    event_type,
    zone_id,
    zone_classification,
    mode (NORMAL/CONTINUITY/EMERGENCY),
    eligible_set (all CSPs that passed Stage 3),
    eligible_set_size,
    quality_ranking (per CSP),
    utilization_ranking (per CSP),
    tiebreak_applied (boolean),
    selected_csp,
    taper_applied (boolean, which CSPs),
    override_id (if emergency),
    timestamp
}
```

**Why hierarchical, not weighted:**
Weighted scoring (e.g., 0.7 quality + 0.3 utilization) creates a negotiation surface. Someone will eventually argue "adjust the weights to protect smaller CSPs." That is how ecosystem-stability optimization creeps into routing and erodes customer-experience optimization. Hierarchical ranking eliminates this surface: quality doesn't *outweigh* utilization — quality *categorically precedes* utilization. No blend. No negotiation. No drift.

### 4.4 Offer Conversion Tracking (Post-Allocation)

Runs asynchronously at eval window close. Not part of real-time routing.

```
FOR each (csp_id, zone_id) IN active_allocations:
    offers_claimed = count(ALLOCATION_ACCEPTED events in window)
    installs_confirmed = count(CL_CONNECTION_ACTIVATED events in window)
    conversion_rate = installs_confirmed / offers_claimed

    IF offers_claimed >= P_DA_MIN_SAMPLE
       AND conversion_rate < P_DA_MIN_CONVERSION:
        emit LOW_CONVERSION_PATTERN_DETECTED(
            csp_id, zone_id, window_id,
            offers_claimed, installs_confirmed, conversion_rate
        )
        // Consumed by Enforcement OS pattern engine
        // NOT a routing change — Enforcement decides consequence
```

This is an aggregate pattern signal, not a per-offer mechanism. Individual install timeouts already governed by CL OS P74/P75. D&A adds the aggregate view.

### 4.5 Reallocation Protocol

When a system-structural trigger fires on an ACCEPTED or ACTIVE connection:

```
1. Current Allocation State → REALLOCATION_PENDING
2. Trigger source logged (Exit/Enforcement/Capacity/Custody)
3. Connection enters routing engine as reallocation event
4. Standard allocation decision flow applies (§4.3)
5. If eligible CSP found → REASSIGNED → proceeds to install
6. If no eligible CSP in zone → ALLOC_STATE_ROUTING_FAILURE signal emitted
7. Prior CSP's connection count decremented; Compensation OS notified
```

**Reallocation priority:** Reallocation queue drains before new demand queue. Existing customers losing service > new customers waiting.

**Two-level throttle:**
- P_DA_REALLOC_BATCH_PER_CSP: max connections reallocated to any single receiving CSP per cycle.
- P_DA_REALLOC_BATCH_PER_ZONE: max total connections reallocated within a zone per cycle.
- Whichever limit hits first governs.

**Overflow:** Remainder stays in reallocation queue (persists to next cycle). New demand remains deprioritized until reallocation queue drains. If queue persists beyond P_U2_MAX_DAYS, unallocated connections enter ZONE_SUPPLY_EXHAUSTED path.

**No silent starvation:** If reallocation queue persists beyond P_DA_REALLOC_STARVATION_CYCLES (build-spec value), new demand gets a minimum allocation floor. This floor is build-spec-only logic and must not violate continuity safety rules or override P46 caps. Reallocation still prioritized but not absolute blockade.

**Reallocation does NOT:**
- Penalize the outgoing CSP for connections lost to exit (that CSP's exit is already being processed)
- Penalize the incoming CSP with reduced acceptance window
- Skip any routing step (full decision flow applies, no fast-track)

**R2 (Hostile Exit) Override:**

Standard reallocation assumes cooperative exit — service continuity maintained during REALLOCATION_PENDING, grace period P49 applies. Under R2, this assumption breaks.

When `EXIT_RISK_{CSP_ID}` = R2:
- Grace period P49 is **bypassed**. Reallocation attempt is immediate.
- **No assumption of service continuity** during REALLOCATION_PENDING. Connection Lifecycle OS v1.1 must be notified for user communication.
- Batch rate limit P55 is **bypassed** for R2-triggered reallocations. All affected connections enter routing immediately. But connection migration from exited CSP is rate-limited per P_DA_REALLOC_BATCH_PER_CSP and P_DA_REALLOC_BATCH_PER_ZONE.
- If no eligible CSP found, `ALLOC_STATE_ROUTING_FAILURE` emitted with `R2_URGENT` flag. Capacity OS receives elevated priority signal.
- Standard routing hierarchy still applies (no fast-track CSP selection — quality gates are not bypassed even in urgency).

### 4.6 Routing Decision Matrix (Quick Reference)

| Scenario | Mode | Stage 3 result | Allocation |
|----------|------|----------------|------------|
| Normal zone, eligible CSPs exist | NORMAL | Pass | Highest-quality, lowest-load CSP |
| Normal zone, no eligible CSPs | NORMAL | All fail | ROUTING_FAILURE → retry queue |
| Single-CSP zone, CSP is COMPLIANT/AT_RISK | CONTINUITY | Pass at reduced cap | CSP at continuity_cap rate |
| Single-CSP zone, CSP is SUSPENDED/FPV | CONTINUITY killed | Fail | ZERO allocation, service vacuum accepted |
| Single-CSP zone, CSP is RESTRICTED | CONTINUITY | Pass at reduced cap | Continues, taper may apply |
| CSP at P46 cap, new demand | NORMAL | Fail (at_cap) | Skip this CSP |
| CSP at P46 cap, enforcement reassignment | CONTINUITY | Pass (exception) | Breach allowed, P46_BREACH emitted |
| Emergency override active | EMERGENCY | Override rules | Per override scope |
| CI taper active for zone | NORMAL | Pass with taper | Reduced new-assignment rate for tapered CSP |

---

## §5 Parameters & Thresholds (SPR-Registered)

All parameters below are SPR-governed. IDs are provisional (P40–P60 range, pending SPR v1.2 registration).

| Param ID | Key | Description | Proposed Value | Scope | Owner OS | Tier |
|---|---|---|---|---|---|---|
| P40 | `T_unassigned_max` | Max dwell time in UNASSIGNED before escalation | 4 hours | Global | Demand & Allocation | Tier 2 |
| P41 | `T_acceptance_window` | Max time for CSP to accept ASSIGNED connection | 2 hours | Global | Demand & Allocation | Tier 2 |
| P42 | `N_compliant_cycles_full` | Consecutive compliant cycles for ELIGIBLE_FULL | 3 cycles | Global | Demand & Allocation | Tier 2 |
| P43 | `T_recovery_window` | Window after NON_COMPLIANT recovery for reduced exposure | 2 cycles | Global | Demand & Allocation | Tier 2 |
| P44 | `M_reduced_exposure` | Allocation multiplier for ELIGIBLE_REDUCED | 0.5 | Global | Demand & Allocation | Tier 2 |
| P45 | `N_ramp_cycles` | Ramp period for newly onboarded CSP | 2 cycles | Global | Demand & Allocation | Tier 2 |
| P46 | `N_max_active_connections` | Max active connections per CSP (capacity cap). Hard gate — CSP at cap becomes temporarily ineligible. | Zone-specific | Per-zone | Demand & Allocation | Tier 2 |
| ~~P47~~ | ~~`W_quality_state`~~ | **RETIRED in v0.5.** Replaced by hierarchical ranking (quality band categorically precedes utilization). No weighted scoring. | — | — | — | — |
| ~~P48~~ | ~~`W_utilization`~~ | **RETIRED in v0.5.** Replaced by hierarchical ranking. Utilization differentiates within same quality band only. | — | — | — | — |
| P49 | `T_reallocation_grace` | Grace period before REALLOCATION_PENDING connections re-enter routing | 1 hour | Global | Demand & Allocation | Tier 2 |
| P50 | `N_retry_max` | Maximum retry attempts before connection flagged | 3 | Global | Demand & Allocation | Tier 2 |
| P51 | `T_assignment_cooldown` | Minimum time before same CSP can be re-assigned a connection they previously failed | 24 hours | Global | Demand & Allocation | Tier 3 |
| P52 | `N_min_eligible_csps` | Minimum eligible CSPs per zone before ALLOC_STATE_ZONE_SUPPLY alert | 1 | Per-zone | Demand & Allocation | Tier 1 |
| P53 | `M_baseline_exposure` | Allocation multiplier for ELIGIBLE_BASELINE (ramp) | 0.3 | Global | Demand & Allocation | Tier 2 |
| P54 | `T_acceptance_timeout_action` | Action on acceptance timeout: RE-ENTER (re-route) | RE-ENTER | Global | Demand & Allocation | Tier 1 |
| P55 | `M_reallocation_batch_pct` | Maximum percentage of exiting CSP's connection base reallocated per cycle. Prevents zone shock and cascading SLA failure in absorbing CSPs. | 15% | Global | Demand & Allocation | Tier 2 |
| P56 | `M_zone_concentration_alert` | Concentration threshold. If any single CSP holds more than this percentage of zone connections: (a) **Diagnostic alert** emitted to Dashboard OS (immediate, informational), AND (b) INV-DAO-16 escalation clock starts if eligible CSP count = 1 (constitutional, tiered consequences). P56 alert is diagnostic; INV-DAO-16 Tier 1+ is constitutional. Same threshold, different response paths. | 60% | Per-zone | Demand & Allocation | Tier 2 |
| P57 | `N_max_same_connection_reassign_per_csp` | Maximum number of times the same connection can be assigned to the same CSP across its lifecycle (includes retries and reallocations). Prevents infinite ping-pong when limited CSPs repeatedly decline or fail the same connection. | 2 | Global | Demand & Allocation | Tier 2 |
| P58 | `N_sustained_concentration_cycles` | Number of consecutive cycles a zone must exceed single-CSP concentration threshold (P56) with only 1 eligible CSP before `ZONE_REDUNDANCY_PRESSURE` signal is emitted. Prevents false alarms from transient states. | 3 cycles | Global | Demand & Allocation | Tier 2 |
| P59 | `ZONE_CLASSIFICATION_MULTIPLIER` | Multiplier applied to P58 for Tier escalation timing based on Zone Classification. ZC-A = 1× (urban, redundancy viable — fastest escalation). ZC-B = 1.5× (peri-urban, constrained). ZC-C = 2× (rural, structurally limited — slower escalation, more time for Capacity OS to act). Multiplier affects timing only. Tier 3 existence is non-negotiable for all classifications. | Per-zone (ZC-A=1, ZC-B=1.5, ZC-C=2) | Per-zone | Capacity & Coverage OS sets classification; Allocation OS consumes | Tier 2 |
| P_DA_MIN_SAMPLE | `min_conversion_sample` | Minimum offers in window before conversion rate is evaluated. Prevents noise on small samples. | Calibration TBD | Per-zone | Demand & Allocation | Tier 2 |
| P_DA_MIN_CONVERSION | `min_conversion_rate` | Floor conversion rate. Below this for ≥ P_DA_MIN_SAMPLE offers → pattern detected. | Calibration TBD | Per-zone | Demand & Allocation | Tier 2 |
| P_DA_CONTINUITY_CAP_RATIO | `continuity_cap_multiplier` | Reduced cap multiplier for single-CSP zone under Tier 3. | 0.3–0.5 | Per-zone | Demand & Allocation | Tier 2 |
| P_DA_REALLOC_BATCH_PER_CSP | `realloc_batch_per_csp` | Max connections reallocated to a single receiving CSP per cycle. Prevents individual CSP flooding. | Calibration TBD | Global | Demand & Allocation | Tier 2 |
| P_DA_REALLOC_BATCH_PER_ZONE | `realloc_batch_per_zone` | Max total connections reallocated within a zone per cycle. Prevents zone-level surge. | Calibration TBD | Per-zone | Demand & Allocation | Tier 2 |
| P_EO_MAX_DURATION | `emergency_override_max_duration` | Maximum duration for emergency override. Auto-expires. | 6–24 hours | Operational | Demand & Allocation | Tier 1 |

**Parameter binding model:** Event-driven. Parameters bind at event timestamp, consistent with SPR v1.2 binding rules for event-driven OSes. P47/P48 retired — routing uses hierarchical ranking, not weighted scoring.

---

## §6 Wave Assignment & Dependencies

### 6.1 Wave Assignment

**Wave 2** — Levers & Lifecycle

This OS was deferred from Wave 1 because it depends on the governance spine (Quality, Enforcement, Compensation, Payment, Asset Custody) being locked first. Those OSes define the signals this OS consumes.

### 6.2 Upstream Dependencies (Reads From)

| Source OS | Signal Consumed | Purpose |
|---|---|---|
| Quality OS v1.6 | SLA State (COMPLIANT / AT_RISK / NON_COMPLIANT) per CSP | Determines Exposure Band |
| Enforcement & FPV OS v1.4 | Suspension state, routing restriction signals | Sets INELIGIBLE_ENFORCEMENT |
| Exit OS v1.6 | Exit state (S0–S6), Risk overlay (R0–R2) | Sets INELIGIBLE_EXIT; triggers reallocation |
| Asset Custody OS v1.3 | Device availability, custody state | Capacity constraint input |
| Capacity & Coverage OS (pending) | Zone definitions, CSP zone eligibility, coverage state, Zone Classification (ZC-A/B/C) | Zone-level routing scope + redundancy escalation timing (P59) |
| Connection Lifecycle OS v1.1 | Connection request events, reschedule events | Allocation event triggers |
| CI OS v1.0 | CI_ROUTING_TAPER_ACTIVE, CI_ROUTING_TAPER_LIFTED | Zone-scoped routing taper for capability intervention |
| SPR v1.2 | All P40–P59 parameters (excluding retired P47/P48) | Parameter governance |

### 6.3 Downstream Dependencies (Writes To)

| Target OS | Signal Emitted | Purpose |
|---|---|---|
| Exit OS v1.6 | `ALLOC_STATE_ROUTING_FAILURE` | No eligible CSP found for reallocation (S4 gate input) |
| Exit OS v1.6 | `ALLOC_STATE_ZONE_SUPPLY` | Zone supply critically low (S4 condition input) |
| Compensation OS v1.5 | Connection count changes per CSP | Stock change → income recalculation |
| Compensation OS v1.5 | Reallocation events (CSP gained/lost connection) | Settlement trigger for outgoing CSP |
| Quality OS v1.6 | `DECLINE_PATTERN_{CSP_ID}` | Decline/timeout event signal for pattern evaluation |
| Enforcement OS v1.4 | `DECLINE_PATTERN_{CSP_ID}` | Decline/timeout event signal for participation pattern evaluation under P6 |
| Enforcement OS v1.4 | `LOW_CONVERSION_PATTERN_DETECTED` | CSP conversion rate below threshold for sustained sample |
| Data Access & Dashboard OS (pending) | Exposure State per CSP | CSP-facing visibility |
| Data Access & Dashboard OS (pending) | Zone allocation metrics + concentration alerts | Internal analytics + diagnostic |
| Capacity & Coverage OS (pending) | Zone demand pressure signals | Capacity planning input |
| Capacity & Coverage OS (pending) | `ZONE_REDUNDANCY_PRESSURE_{ZONE_ID}` | Tier 1 (1×P58): Advisory sustained signal. Tier 2 (2×P58): Escalated to `ZONE_REDUNDANCY_CRITICAL` — binding, requires Capacity OS remediation plan. Tier 3 (3×P58): Allocation OS auto-applies ELIGIBLE_CAPPED to dominant CSP. |
| Capacity & Coverage OS (pending) | `ZONE_SUPPLY_DEFICIT_SIGNAL` | Zone supply deficit detected — requires Capacity OS action. State transition trigger (not notification). |
| Capacity & Coverage OS (pending) | `P46_BREACH_BY_CONTINUITY` | P46 cap exceeded for continuity. Carries: csp_id, zone_id, breach_amount, breach_reason, source_csp_id, timestamp. |

### 6.4 Stub Interfaces (Pending OS Development)

The following signals are defined in interface contract but source OS is not yet drafted:

- `COVERAGE_STATE_ALTERNATE_AVAILABLE` from Capacity & Coverage OS — consumed by Exit OS S4 gate via this OS
- Zone eligibility updates from Capacity & Coverage OS
- Connection lifecycle events from Connection Lifecycle OS v1.1

**Until these OSes are drafted, degraded mode rules apply (see §12).**

---

## §7 Interface Contract

### 7.1 Reads-From

| Source | Signal / Data | Binding | Frequency |
|---|---|---|---|
| Quality OS v1.6 | `SLA_STATE_{CSP_ID}` | At allocation event | Per event |
| Quality OS v1.6 | `SLA_PATTERN_{CSP_ID}` (rolling cycle history) | At exposure recalculation | Per cycle |
| Enforcement OS v1.4 | `ENFORCEMENT_STATE_{CSP_ID}` (active/suspended/restricted) | At allocation event | Per event |
| Exit OS v1.6 | `EXIT_STATE_{CSP_ID}` (S0–S6) | At allocation event | Per event |
| Exit OS v1.6 | `EXIT_RISK_{CSP_ID}` (R0/R1/R2) | At allocation event | Per event |
| Exit OS v1.6 | Reallocation trigger (connection IDs requiring reroute) | Event-driven push | On exit state change |
| Capacity & Coverage OS | `ZONE_DEFINITION_{ZONE_ID}` | At allocation event | Per event |
| Capacity & Coverage OS | `CSP_ZONE_ELIGIBILITY_{CSP_ID}_{ZONE_ID}` | At allocation event | Per event |
| Capacity & Coverage OS | `ZONE_CLASSIFICATION_{ZONE_ID}` (ZC-A/B/C) | At cycle boundary | Per cycle (governs P59 multiplier for INV-DAO-16 escalation) |
| Asset Custody OS v1.3 | `DEVICE_AVAILABILITY_{CSP_ID}` | At allocation event | Per event |
| Connection Lifecycle OS v1.1 | Connection request event | Event-driven push | On demand |
| CI OS v1.0 | `CI_ROUTING_TAPER_ACTIVE` | Event-driven push | On capability intervention start |
| CI OS v1.0 | `CI_ROUTING_TAPER_LIFTED` | Event-driven push | On capability intervention end |
| SPR v1.2 | Parameters P40–P59 (excluding retired P47/P48) | At event timestamp | Per event |

**CI_ROUTING_TAPER_ACTIVE consumption:**
D&A applies routing taper only to zone_ids[] specified in the event payload.
- scope_type = ZONE (default): reduce assignment eligibility for csp_id only in listed zone_ids[].
- scope_type = PLATFORM: reduce assignment eligibility for csp_id across all zones.
- D&A must NOT apply zone-level taper to zones not in zone_ids[].

When D&A OS receives CI_ROUTING_TAPER_ACTIVE for a csp_id:
- Store taper record: csp_id, intervention_id, taper_cap_ratio = routing_exposure_cap_ratio (P102 value directly), scope = NEW_ASSIGNMENTS_ONLY, effective_at.
- Apply routing taper: new_assignment_offer_rate[csp_id] = normal_rate × taper_cap_ratio. Existing active connections: UNAFFECTED. In-flight accepted offers: UNAFFECTED. Future new offers: capped at taper_cap_ratio of normal.
- **Scope clarification:** Taper applies exclusively to new connection assignment offers. The CSP's existing active connection base continues operating normally. Customers already served by this CSP are not disrupted.
- **Idempotency:** intervention_id is the idempotency key. Duplicate CI_ROUTING_TAPER_ACTIVE for same intervention_id must not stack multiple tapers.
- **Conflict rule:** If a CSP already has a routing taper active from D&A OS enforcement posture, the more restrictive taper applies. CI OS taper does not override Enforcement OS taper — they apply additively with the lower value winning.

**CI_ROUTING_TAPER_LIFTED consumption:** Match zone_ids[] from original taper. Restore eligibility only for listed zones.
When D&A OS receives CI_ROUTING_TAPER_LIFTED for a csp_id:
- Remove CI OS taper record for intervention_id.
- Restore normal assignment offer rate for csp_id (if Enforcement OS taper still active, that taper remains).
- **Restoration scope:** Only the CI OS taper is lifted. If Enforcement OS has an independent routing restriction on this CSP, that restriction is unaffected by CI_ROUTING_TAPER_LIFTED. D&A OS must track taper sources independently.

**Taper State Tracking:**

D&A OS must maintain a taper record per CSP that distinguishes:

| Taper source | Governed by | Lifted by |
|---|---|---|
| CI OS capability intervention | CI_ROUTING_TAPER_ACTIVE | CI_ROUTING_TAPER_LIFTED |
| Enforcement OS posture | ENFORCEMENT_POSTURE_UPDATED | ENFORCEMENT_POSTURE_UPDATED (lifted state) |

Both tapers may be active simultaneously. Effective rate = min(CI_taper_cap, Enforcement_taper_cap). If only one is active, that cap applies.

### 7.2 Writes-To

| Target | Signal / Data | Trigger | Contract |
|---|---|---|---|
| Exit OS v1.6 | `ALLOC_STATE_ROUTING_FAILURE` | No eligible CSP found after N_retry_max attempts | Boolean per connection + zone context |
| Exit OS v1.6 | `ALLOC_STATE_ZONE_SUPPLY` | Eligible CSPs in zone < P52 | Boolean per zone + CSP count |
| Compensation OS v1.5 | `ALLOC_STOCK_CHANGE_{CSP_ID}` | Any connection gained or lost by CSP | +1/-1 delta + connection ID + reason code. **Note: D&A OS must NOT emit `ALLOC_STOCK_CHANGE` for reassignment events handled by CL OS. CL OS is the sole stock authority for reassignment; it emits `CL_CSP_CHANGED`. D&A OS emits only for initial allocation and de-allocation.** |
| Quality OS v1.6 | `DECLINE_PATTERN_{CSP_ID}` | On each decline or timeout event | Event type (decline/timeout) + connection ID + timestamp. Quality OS evaluates pattern. |
| Enforcement OS v1.4 | `DECLINE_PATTERN_{CSP_ID}` | On each decline or timeout event | Same signal as Quality OS. Enforcement OS evaluates under P6 for participation pattern. |
| Enforcement OS v1.4 | `LOW_CONVERSION_PATTERN_DETECTED` | On eval window close when conversion rate below threshold | csp_id, zone_id, window_id, offers_claimed, installs_confirmed, conversion_rate. Consumed by Enforcement OS pattern engine. |
| Data Access & Dashboard OS | `EXPOSURE_STATE_{CSP_ID}_{ZONE_ID}` | On exposure recalculation | Exposure band (no numeric score) |
| Data Access & Dashboard OS | `ZONE_CONCENTRATION_ALERT_{ZONE_ID}` | When any CSP exceeds P56 threshold | Diagnostic only — CSP ID + percentage |
| Capacity & Coverage OS | `ZONE_DEMAND_PRESSURE_{ZONE_ID}` | Per cycle | Demand/supply ratio per zone |
| Capacity & Coverage OS | `ZONE_REDUNDANCY_PRESSURE_{ZONE_ID}` | Tier 1: zone has single eligible CSP above P56 for 1×P58 cycles. Tier 2: escalated to `ZONE_REDUNDANCY_CRITICAL` at 2×P58 (binding). | Tiered signal: Tier 1 = sustained advisory (zone ID + CSP ID + cycle count + concentration %). Tier 2 = binding escalation (Capacity OS must acknowledge + submit remediation plan). Tier 3 = Allocation OS self-applies ELIGIBLE_CAPPED (no Capacity OS signal needed). |
| Capacity & Coverage OS | `ZONE_SUPPLY_DEFICIT_SIGNAL` | On single-provider continuity mode entry | State transition trigger (not notification). Consumed by Capacity OS only. |
| Capacity & Coverage OS | `P46_BREACH_BY_CONTINUITY` | On P46 cap exceeded for continuity | csp_id, zone_id, breach_amount, breach_reason, source_csp_id, timestamp. Consumed by Capacity OS (tracking), Visibility (zone alert). |
| Data Access & Dashboard OS | `SINGLE_PROVIDER_CONTINUITY_ACTIVE` | On single-CSP zone entering continuity mode | zone_id, csp_id, cap_ratio, reason, started_at. |
| Data Access & Dashboard OS | `EMERGENCY_OVERRIDE_ACTIVATED` | On emergency override activation | scope, reason, expires_at, approved_by. |
| Data Access & Dashboard OS | `EMERGENCY_OVERRIDE_EXPIRED` | On emergency override auto-expiration | Normal routing resumed. |

**Stock transfer authority:**
D&A OS must not emit `ALLOC_STOCK_CHANGE` signals for reassignment events. CL OS is the sole authority for connection stock ownership change. Upon processing `REASSIGNMENT_COMPLETE`, CL OS emits `CL_CSP_CHANGED` — this is the authoritative stock transfer signal consumed by Capacity OS and Dashboard OS. D&A OS emitting a parallel stock-change signal for the same event would create duplicate processing. Suppression is an engineering implementation constraint, not a schema change.

### 7.3 Contract Rules

- All signals are system-verifiable. No narrative, no intent.
- Signal consumers must treat signals as authoritative (no local re-derivation).
- If a signal source is unavailable, degraded mode applies (§12), not estimation.
- This OS writes to Quality OS and Enforcement OS only for `DECLINE_PATTERN` and `LOW_CONVERSION_PATTERN_DETECTED` signals (event data for their pattern evaluation). It never writes SLA states, enforcement actions, or payment data. Those domains retain full authority over their own logic.
- **There is no routine manual override path for allocation.** All routine allocation flows through the routing engine described in §4.3. If the system cannot allocate, it emits failure signals (§12). Manual review (FM-DAO-06) may trigger Capacity OS or Connection Lifecycle OS v1.1 actions — never allocation decisions directly. Emergency override is bounded, time-limited, dual-approved, and auto-expiring (see INV-DAO-18).
- **Stock authority for reassignment belongs to CL OS.** When a connection is reassigned between CSPs, CL OS emits `CL_CSP_CHANGED` as the stock truth event. D&A OS must NOT emit `ALLOC_STOCK_CHANGE` for the same reassignment event. D&A OS `ALLOC_STOCK_CHANGE` is reserved for initial allocation and de-allocation only. Dual-emission would produce double-counting in Compensation OS.
- **CL OS is the sole stock transfer authority.** D&A OS does not emit stock-change signals for reassignment events. See stock transfer authority note above.

---

## §8 Invariants

| ID | Invariant | Rationale |
|---|---|---|
| **INV-DAO-01** | Every connection has exactly ONE Allocation State and exactly ONE assigned CSP at any time. No dual assignment. No orphan connections. | Single source of truth for "who serves." |
| **INV-DAO-02** | Every allocation decision — regardless of event type — passes through the same routing engine. No bypass path. No fast-track. No manual assignment. | Determinism and auditability. |
| **INV-DAO-03** | Allocation State is sticky post-acceptance. Re-allocation requires a system-structural trigger (exit, enforcement, capacity, quality). Customer scheduling changes do not trigger re-allocation. | Protects CSP investment post-acceptance (F1, P4). |
| **INV-DAO-04** | Exposure State changes are forward-effective only. No retroactive exposure adjustment. | E1 — No Retroactive Changes. |
| **INV-DAO-05** | No CSP receives new allocation while in INELIGIBLE state (any variant). No exception. No override. | Quality-gated growth (P5) + system-led demand (P1). |
| **INV-DAO-06** | Routing is deterministic and hierarchical: Eligibility Gate → Quality Band → Utilization → Tiebreaker. Identical system state + identical event = identical CSP selection. No randomization. No weighted blending across ranking stages. | Auditability. F2. Eliminates negotiation surface on weights. |
| **INV-DAO-07** | No human actor may directly assign, reassign, or override an allocation decision in routine operations. | P1 — System-Led Demand. INV-EXO-04 consistency. |
| **INV-DAO-08** | Zone presence does not create allocation entitlement. A CSP's share is always a function of current eligibility, not historical allocation volume or tenure. | P7 — No Territory Entitlement. S2. |
| **INV-DAO-09** | If zero eligible CSPs exist in a zone, the system emits `ALLOC_STATE_ROUTING_FAILURE`. It does not estimate, approximate, or cross-zone route without explicit Capacity OS signal. | No estimation. Clean failure. |
| **INV-DAO-10** | Every allocation decision is logged with: event type, eligible CSP set, selected CSP, routing score inputs, timestamp. Audit trail is immutable. | F4 — Transparency. |
| **INV-DAO-11** | Allocation OS never determines or modifies economic outcomes. It produces allocation truth; Compensation OS consumes it. | Boundary clarity. No domain crossing. |
| **INV-DAO-12** | When a CSP enters exit, all UNASSIGNED and ASSIGNED (not yet ACCEPTED) connections for that CSP are immediately re-entered into routing. ACCEPTED and ACTIVE connections follow reallocation protocol with grace period (P49). | Exit compatibility. Protects CSP investment for accepted work. |
| **INV-DAO-13** | A connection that has failed allocation N_retry_max (P50) times emits `ALLOC_STATE_ROUTING_FAILURE` and does NOT silently drop. | No invisible failure. E3. |
| **INV-DAO-14** | A CSP in a higher quality band ALWAYS ranks above a CSP in a lower quality band, regardless of utilization difference. Utilization only differentiates within the same quality band. Allocation is not a fairness distribution mechanism. | Prevents "fairness smoothing" creep. Enforces categorical precedence of P5 over load balancing. Eliminates political manipulation of routing. |
| **INV-DAO-15** | Allocation OS does not penalize, throttle, or change Exposure Band based on decline events. Decline is a valid CSP action. On decline: connection re-routes immediately, declining CSP subject to P51 cooldown for that connection only, and decline pattern signal is emitted to Quality OS and Enforcement OS. Consequence for sustained decline patterns — if any — is determined by those OSes, not this one. | P6 — Pattern-based enforcement belongs in Enforcement OS. Allocation OS routes; it does not judge. Penalizing declines within Allocation would create forced-acceptance behavior, which degrades customer experience. |
| **INV-DAO-16** | Zone Replaceability Floor (Tiered Escalation). Allocation must never assume permanent single-CSP dependency in a zone. Definitions for eligible CSP count, zone share, and cycle boundary are in §4.2. **Escalation tiers:** If eligible CSP count = 1 AND that CSP's zone share exceeds P56, escalation timing is parameterized by Zone Classification via P59 multiplier: **Tier 1 (1 × P58 × P59 cycles):** `ZONE_REDUNDANCY_PRESSURE` signal emitted to Capacity OS. Sustained, re-emitted each cycle. Advisory. **Tier 2 (2 × P58 × P59 cycles):** Signal escalated to `ZONE_REDUNDANCY_CRITICAL`. Capacity OS must submit remediation plan. Binding escalation — must acknowledge and respond. **Tier 3 (3 × P58 × P59 cycles):** Dominant CSP's Exposure Band set to `ELIGIBLE_CAPPED` in that zone. Growth throttle activates. **Tier 3 must exist for ALL zone classifications.** ZC-C zones get more time (higher P59), not exemption. Permanent single-CSP dependency is not allowed without explicit Capacity OS risk acknowledgment logged in audit trail — and even then, Tier 3 throttle persists. **Tier 3 applies regardless of CSP's SLA state.** Redundancy is orthogonal to quality. **Recovery:** Throttle lifts only when BOTH conditions are met simultaneously at cycle boundary: (1) ≥2 eligible CSPs exist (pre-ELIGIBLE_CAPPED count), AND (2) dominant CSP's zone share < P56. Mere presence of new entrant does NOT lift throttle — new CSP must organically gain stock until dominant CSP's share actually drops below P56. This creates structural space for competitor to grow. If either condition fails, throttle persists. No oscillation. | P11 — Replaceability. P4 — Risk Centralization. Zone classification provides geographic realism without escape hatch. Tier 3 is non-negotiable across all classifications. Quality orthogonality prevents "but they're COMPLIANT" arguments. Deterministic recovery prevents oscillation. |
| **INV-DAO-17** | Taper Scope Fidelity. D&A must not reduce CSP routing exposure outside the scope declared by CI OS. Zone-level taper applies only to the degraded zones. CSP performance in other zones is unaffected. | CI routing taper may not reduce assignment exposure outside the degraded scope. |
| **INV-DAO-18** | No Routine Manual Override. Allocation decisions are system-computed. No manual override path exists for routine operations. Emergency override is bounded, time-limited, dual-approved, and auto-expiring. Emergency does not create precedent or persistent entitlement. | P1 (system-led demand), P7 (no territory entitlement). |

---

## §9 Trade-offs

| ID | Trade-off | What We Chose | What We Gave Up | Why |
|---|---|---|---|---|
| **TRD-DAO-01** | Sticky allocation vs. continuous optimization | Allocation is sticky post-acceptance | System cannot reassign to a "better" CSP once current CSP has accepted | Protects CSP investment, maintains income predictability (F1), prevents churn-like behavior within allocation. Continuous optimization would destabilize CSP operations. |
| **TRD-DAO-02** | Single routing engine vs. event-specific fast paths | All events use same engine | Potentially slower reallocation in urgent cases (e.g., exit-triggered) | Determinism and auditability outweigh speed. Fast paths create audit gaps and fairness drift. Priority can be handled via queue ordering, not engine bypass. |
| **TRD-DAO-03** | Hierarchical ranking vs. weighted scoring | Hierarchical: Eligibility → Quality Band → Utilization → Tiebreaker | Cannot fine-tune relative importance of quality vs. utilization via weight adjustment | Weighted scoring creates a negotiation surface ("let's adjust to 0.55/0.45"). Hierarchical ranking eliminates this: quality categorically precedes utilization. Political manipulation is structurally impossible. Harder to tune, but harder to corrupt. |
| **TRD-DAO-04** | Zone-contained routing vs. cross-zone overflow | Zone-contained by default | Cannot serve a connection from a neighboring zone CSP when local supply is exhausted | Prevents zone entitlement creep and maintains Capacity OS authority over zone boundaries. Cross-zone routing requires an explicit Coverage signal from Capacity OS — Allocation OS cannot infer adjacency, proximity, or overlap. If no signal exists, routing stays zone-contained. |
| **TRD-DAO-05** | CSP sees exposure band vs. numeric score | Band only (ELIGIBLE_FULL, REDUCED, etc.) | CSP cannot precisely predict or optimize for allocation share | P8 — visibility without gameability. Numeric scores would create gaming incentive and reverse-engineering of routing logic. |
| **TRD-DAO-06** | Acceptance timeout → re-entry vs. penalty | Connection re-enters routing; no CSP penalty | Slower first assignment if CSP doesn't respond | P4 — Risk Centralization. System absorbs delay risk. Penalizing non-acceptance would create forced-acceptance behavior. Non-acceptance pattern feeds into Quality/Enforcement OS, not Allocation OS. |
| **TRD-DAO-07** | Ramp period for new CSPs vs. immediate full allocation | Baseline allocation during ramp (P45 cycles) | New CSPs get fewer connections initially | Protects customer experience by validating CSP capability before full exposure. Ramp is a quality gate, not a punishment. |
| **TRD-DAO-08** | System-assigned allocation vs. race-based (first-mover) allocation | System-assigned: routing engine selects ONE CSP per event | CSPs cannot "hustle" for more connections through speed of acceptance | Race-based allocation (broadcast opportunity, fastest tap wins) violates P1 (system-led demand — CSP decides through reaction time), INV-DAO-06 (non-deterministic — outcome depends on phone speed/latency), F2 (rewards attention, not quality), and P5 (growth goes to fastest, not most reliable). Every mature platform (Uber, Swiggy, Urban Company) has abandoned race-based for system-assigned. Retired in this OS. |
| **TRD-DAO-09** | Allow explicit decline vs. accept-or-timeout only | Explicit decline allowed; immediate re-routing | CSP can refuse work the system assigned; system cannot force acceptance | Allowing decline serves customer experience — immediate re-route saves up to 2 hours vs. waiting for timeout. Forcing acceptance (no decline option) creates forced-acceptance behavior: CSP accepts to avoid penalty, then performs poorly. That degrades customer experience, which is the optimization objective. Decline consequence — if pattern emerges — lives in Quality/Enforcement OS under P6, not here. |

---

## §10 Structural Assumptions

| ID | Assumption | Risk if Wrong | Mitigation |
|---|---|---|---|
| **ASM-DAO-01** | Exit OS actively emits reallocation triggers with specific connection IDs. Allocation OS does not poll Exit OS state. | If Exit OS doesn't push, connections may remain assigned to exiting CSPs. | Exit OS v1.6 §7 already defines writes-to for reallocation. Verify signal contract during integration. |
| **ASM-DAO-02** | Quality OS SLA State is current and queryable at event time. No stale-state risk. | Stale quality data → routing to NON_COMPLIANT CSP. | Quality OS publishes at cycle boundary; Allocation OS binds at event time. Latency ≤ 1 cycle acceptable. |
| **ASM-DAO-03** | Capacity & Coverage OS will provide zone definitions and CSP zone eligibility before Allocation OS goes live. | Without zone data, Allocation OS cannot route. | Degraded mode defined in FM-DAO-03. Interim: single default zone per city. |
| **ASM-DAO-04** | Connection Lifecycle OS v1.1 will emit connection request events in a standard format consumable by this OS. | Without lifecycle events, no demand enters routing engine. | Define event schema in §7 contract. Interim: manual event injection for testing. |
| **ASM-DAO-05** | P46 (max active connections per CSP) is zone-specific, NOT static, and NOT CSP-declared. Must be derived by Capacity OS from: (a) sustained SLA compliance under load, (b) historical install throughput, (c) mean resolution time. Allocation OS consumes; Capacity OS calibrates. **Dynamic capacity growth philosophy:** Capacity cap must increase only after N cycles of COMPLIANT performance at ≥80% of current cap. This ensures growth follows demonstrated operational maturity, not declaration or negotiation. Cap contraction follows pattern-based evaluation (consistent with P6) — not single-event SLA drop. A single bad cycle does not contract the cap; sustained degradation under load does. This keeps the capacity growth/contraction philosophy aligned with the same pattern-based logic governing quality evaluation and enforcement. Investment incentive is preserved: improve operations → cap expands → more connections → more income. If cap is static, investment incentive dies at the ceiling. Algorithm lives in Capacity OS; this principle is binding. | Self-declared capacity → gaming, artificial throttling, bargaining behavior. Static caps → stagnation at 800, investment disincentive, operational ceiling treated as permanent. | Capacity OS must publish calibration methodology before Allocation OS goes live. If methodology unavailable, interim conservative cap applies (SPR Tier 3, auto-expire 72h). |
| **ASM-DAO-06** | Every allocation event can be processed within T_unassigned_max (P40). System has sufficient compute/throughput. | Backlog → SLA breach for customer wait time. | Monitor queue depth. Alert if approaching P40. |
| **ASM-DAO-07** | All downstream OSes (Exit, Compensation, Dashboard) check allocation state on ALL events — not just new connections. Rescheduling, slot change, retry must all validate current Allocation State. | Downstream OS acts on stale assignment → inconsistency. | This was identified as open item in context doc. Allocation OS emits stock change signals on every change; downstream OSes must subscribe. |
| **ASM-DAO-08** | Capacity & Coverage OS provides Zone Classification (ZC-A/B/C) for every zone before Allocation OS goes live. Classification determines P59 multiplier for INV-DAO-16 escalation timing. If classification unavailable, zone defaults to ZC-A (fastest escalation — most conservative assumption). Classification may change over time as zone economics evolve, but changes follow Capacity OS's own governance process. | Unclassified zone → ambiguous escalation timing. Defaulting to ZC-A ensures no zone gets slower escalation by accident. | Capacity OS must define classification methodology and update cadence. |

---

## §11 Feedback Loops

### LOOP-DAO-01: Quality → Exposure → Allocation → Quality (Virtuous Cycle)

```
CSP maintains COMPLIANT state
  → Exposure Band = ELIGIBLE_FULL
    → Receives proportional allocation
      → More connections → more measurement surface
        → Sustained quality → maintained exposure
```

**Design intent:** Reliable CSPs get more connections, which reinforces their quality track record. This is the primary growth mechanism.

**Risk:** Could create winner-take-all dynamics. Mitigated by P46 (capacity cap) and utilization ranking within quality band.

### LOOP-DAO-02: Quality Failure → Reduced Exposure → Recovery Path

```
CSP quality drops → AT_RISK
  → Exposure Band = ELIGIBLE_REDUCED
    → Fewer new connections (reduced load)
      → CSP has capacity to fix quality issues
        → Recovery → restored exposure
```

**Design intent:** Reduced allocation is a breathing room mechanism, not punishment. Fewer connections during quality issues gives CSP space to recover.

**Tension with:** Compensation OS — fewer connections = lower stock = lower income. This is a necessary consequence, not a stacking violation (TRD-DAO-01 in Compensation OS should address).

### LOOP-DAO-03: Exit → Reallocation → Zone Supply Signal

```
CSP enters exit
  → Connections reallocated to remaining CSPs
    → If zone supply critically low → ALLOC_STATE_ZONE_SUPPLY emitted
      → Capacity & Coverage OS receives signal
        → May trigger new CSP onboarding or zone restructuring
```

**Design intent:** Exit doesn't create silent service gaps. System signals capacity pressure immediately.

### LOOP-DAO-04: Allocation Failure → Escalation → Resolution

```
Connection fails allocation (no eligible CSP)
  → Retry up to P50 times
    → If still failed → ALLOC_STATE_ROUTING_FAILURE
      → Exit OS S4 gate consumes signal
      → Dashboard OS surfaces for ops visibility
        → Capacity OS receives demand pressure signal
```

**Design intent:** Failed allocations are never silent. They create visible system pressure.

### LOOP-DAO-05: Load Compounding → Oscillation Risk (Anti-Pattern — Must Be Dampened)

```
CSP stays consistently COMPLIANT while others oscillate
  → System routes more connections to stable CSP (correct)
    → Load increases steadily
      → At some point, overload degrades SLA
        → Quality drops → AT_RISK → exposure reduced abruptly
          → Load shifts suddenly to other CSPs
            → Those CSPs may also degrade under sudden load
              → System oscillates between CSPs
```

**This is not a fairness problem. It is a stability-of-optimization-loop problem.**

Dampening mechanisms (all already present, but their interaction matters here):
- **P46 (Capacity cap):** Prevents any CSP from absorbing beyond structural limit — primary dampener
- **Gradual exposure reduction:** Quality OS uses rolling window and pattern-based evaluation (P6), not single-event triggers — prevents abrupt shifts
- **Gradual recovery:** ELIGIBLE_REDUCED band provides intermediate state between full and ineligible — prevents binary on/off oscillation
- **Utilization as within-band differentiator:** As CSP fills, others in same quality band naturally start receiving more — creates soft load distribution without violating quality precedence

**Monitoring requirement:** Dashboard OS must surface load concentration metrics per zone. If any single CSP holds > P56 (concentration threshold, e.g., 60%) of zone connections, alert is emitted. This is diagnostic only — it does not trigger allocation changes. Capacity OS may respond with zone restructuring or new CSP onboarding.

---

## §12 Failure Modes & Rollback

| ID | Failure Mode | Trigger | System Behavior | Rollback / Recovery |
|---|---|---|---|---|
| **FM-DAO-01** | **No eligible CSP in zone** | All CSPs in zone are INELIGIBLE (quality/exit/enforcement/capacity) | Emit `ALLOC_STATE_ROUTING_FAILURE`. Connection remains UNASSIGNED. Retry per P50. Alert to Dashboard OS. | No estimation. No cross-zone routing without Capacity OS directive. Connection waits. Connection Lifecycle OS v1.1 manages customer communication. |
| **FM-DAO-02** | **CSP acceptance timeout** | ASSIGNED CSP does not respond within P41 | Connection re-enters routing engine. Timed-out CSP is NOT penalized in this OS. P51 cooldown applies for that connection. Timeout pattern signal emitted to Quality/Enforcement OS. | Standard re-routing. If same CSP is still highest-ranking (and not in cooldown), they may be re-assigned. |
| **FM-DAO-03** | **Capacity & Coverage OS unavailable (degraded mode)** | Zone definitions or eligibility signals not available | Degraded mode: use last-known zone definitions. If no zone data exists, use single default zone per city. Log degraded state. | Resume normal routing when Capacity OS signals restore. No permanent state change during degraded mode. All degraded-mode decisions flagged in audit log. |
| **FM-DAO-04** | **Quality OS signal unavailable (degraded mode)** | SLA State not queryable at event time | Degraded mode: use last-known SLA State for CSP. If no prior state exists, treat as ELIGIBLE_BASELINE. Log degraded state. | Resume normal routing when Quality OS signals restore. |
| **FM-DAO-05** | **Exit OS reallocation trigger for connection with no alternate CSP** | Exit-triggered reallocation but no eligible CSP in zone | Emit `ALLOC_STATE_ROUTING_FAILURE`. Connection remains in REALLOCATION_PENDING. Exit OS receives signal for S4 gate evaluation. | Does NOT force-close or estimate. Connection stays in pending state until eligible CSP becomes available or Capacity OS intervenes. Mirrors FM-PAY-05 principle: no timeout-based assumption. |
| **FM-DAO-06** | **Retry exhaustion** | Connection has been retried P50 times without successful assignment | Emit `ALLOC_STATE_ROUTING_FAILURE` with `RETRY_EXHAUSTED` flag. Connection flagged for manual review pipeline (not manual allocation — review only). **Manual review may not assign, override, or influence allocation decisions. It may only trigger Capacity OS actions (new CSP onboarding, zone restructuring) or Connection Lifecycle OS v1.1 actions (user communication).** | Ops team acts on system levers, not on allocation directly. Connection does NOT silently disappear. No ops creep into routing authority. |
| **FM-DAO-07** | **Duplicate allocation event** | Same connection event processed twice (system error) | Idempotency check: if connection already has valid Allocation State ≠ UNASSIGNED, duplicate event is logged and discarded. | No state change. Audit log captures duplicate. |
| **FM-DAO-08** | **CSP exits between ASSIGNED and ACCEPTED** | CSP enters exit after being assigned but before accepting | Connection immediately re-enters routing. No grace period (CSP has not yet invested). | Standard re-routing. |
| **FM-DAO-09** | **Routing rank tie** | Two or more CSPs in same quality band with identical utilization ratio | Deterministic tiebreaker: CSP with earlier onboarding date. Never random. | Tiebreaker is logged in audit trail with full ranking context. |
| **FM-DAO-10** | **Mass reallocation (CSP with large base exits)** | Large CSP exits, triggering reallocation of many connections simultaneously | Reallocation is batched, not simultaneous. Connections enter routing queue in deterministic priority order: **(1) ACTIVE connections with SLA at risk** (customer currently receiving degraded or interrupted service — highest urgency), **(2) ACTIVE connections with stable SLA** (service uninterrupted but CSP exiting), **(3) ACCEPTED but not yet ACTIVE** (install pending — CSP investment started but customer not yet served), **(4) ASSIGNED but not yet ACCEPTED** (no investment, no service — lowest urgency, re-enters routing directly). Rate-limited to P55 (max percentage of exiting CSP base per cycle) and further governed by P_DA_REALLOC_BATCH_PER_CSP and P_DA_REALLOC_BATCH_PER_ZONE to prevent zone overload. **Exception: R2 (hostile exit) bypasses P55 batch limit — all connections enter routing immediately, but migration is rate-limited per P_DA_REALLOC_BATCH_PER_CSP and P_DA_REALLOC_BATCH_PER_ZONE.** | Reallocation may take multiple cycles under normal exit. R2 reallocation entry is immediate but migration is rate-limited. REALLOCATION_PENDING connections maintain service continuity during cooperative exit transition (no continuity assumption under R2). Priority order is customer-impact-weighted, not economic-weighted. |
| **FM-DAO-11** | **CSP active decline** | ASSIGNED CSP explicitly declines assignment | Connection immediately re-enters routing (no P41 wait — this is the advantage of explicit decline over silent timeout, saves up to 2 hours of customer wait). Declining CSP is NOT penalized in this OS (INV-DAO-15). P51 cooldown applies for that specific connection. Decline event logged with reason code (if provided). `DECLINE_PATTERN_{CSP_ID}` signal emitted to Quality OS and Enforcement OS. | Occasional decline is legitimate (overloaded, technician unavailable, temporary issue). Sustained decline pattern is a behavioral signal — but consequence determination belongs to Enforcement OS under P6 (pattern-based enforcement), not to Allocation OS. This OS routes; it does not judge. |
| **FM-DAO-12** | **Same-connection ping-pong** | Same connection has been assigned to the same CSP P57 times (across retries, declines, reallocations) | That CSP becomes ineligible for THIS connection only (not globally). Connection re-enters routing with reduced eligible set. If all zone CSPs have exhausted P57 limit for this connection, emit `ALLOC_STATE_ROUTING_FAILURE` with `LOOP_EXHAUSTED` flag. | Prevents infinite reassignment loop between limited CSPs in a zone. P57 is per-connection-per-CSP, not global. Does not affect CSP's eligibility for other connections. |

### Degraded Mode Principles (Cross-cutting)

1. **Last-known-good state** is used when upstream signal is unavailable. Never estimate.
2. **All degraded-mode decisions are flagged** in audit log with degraded reason.
3. **No permanent state changes** (Exposure Band changes, INELIGIBLE transitions) occur during degraded mode.
4. **Degraded mode auto-resolves** when upstream signal restores. No manual intervention required.
5. **Pre-registered fallback playbooks** govern degraded behavior. No freeform decisions.
6. **Redundancy floor logic (INV-DAO-16) continues operating in degraded mode** as long as zone eligibility data is locally available (eligible CSP count and connection distribution are Allocation OS's own data, not upstream signals). Redundancy pressure signals continue emitting. This prevents silent single-CSP dependency collapse during upstream outages.

---

## Appendix A — Event Payload Schemas

**Status:** LOCKED with D&A OS v1.2
**Purpose:** Formal field-level schemas for D&A OS signals consumed by CL OS. Required for engineering implementation.

---

### A.1 ALLOCATION_ACCEPTED

**Meaning:** CSP accepted assignment of a connection.
**CL OS inbound event:** E-02
**CL OS transition triggered:** REQUESTED → PENDING_INSTALL (T1)

| Field | Type | Required | Description |
|---|---|---|---|
| `event_id` | UUID | Required | Unique event identifier. Idempotency key — CL OS discards duplicates. |
| `event_type` | string | Required | Fixed: `ALLOCATION_ACCEPTED` |
| `event_version` | string | Required | Fixed: `"1.0"` |
| `source_os` | string | Required | Fixed: `DEMAND_ALLOCATION_OS` |
| `connection_id` | UUID | Required | Target connection. CL OS routing key. |
| `csp_id` | UUID | Required | CSP accepting the allocation. |
| `allocation_id` | UUID | Required | D&A OS internal allocation record reference. Required for traceability — must be emitted. |
| `zone_id` | string | Required | Zone where connection will be served. Used for zone eligibility validation at T1. |
| `acceptance_timestamp` | ISO-8601 UTC | Required | When CSP accepted the assignment. Must be ≤ event `timestamp`. Separate field from event timestamp. |
| `timestamp` | ISO-8601 UTC | Required | Event emission time. |

**Hard gates:**
- CL OS rejects `ALLOCATION_ACCEPTED` if connection is not in REQUESTED state (FM-CLO-06).
- CL OS rejects if `source_os ≠ DEMAND_ALLOCATION_OS` (source authority check).
- D&A OS must handle late accepts gracefully — connection may have expired or been deactivated between assignment and CSP acceptance. D&A OS must not retry acceptance for DEACTIVATED connections.

---

### A.2 REASSIGNMENT_COMPLETE

**Meaning:** Connection reassigned to a different CSP.
**CL OS inbound event:** E-16
**CL OS effect:** `csp_id` attribute updated. Connection state unchanged (CL OS INV-CLO-03 — state persists through reassignment).

| Field | Type | Required | Description |
|---|---|---|---|
| `event_id` | UUID | Required | Unique event identifier. Idempotency key. |
| `event_type` | string | Required | Fixed: `REASSIGNMENT_COMPLETE` |
| `event_version` | string | Required | Fixed: `"1.0"` |
| `source_os` | string | Required | Fixed: `DEMAND_ALLOCATION_OS` |
| `connection_id` | UUID | Required | Target connection being reassigned. |
| `csp_id` | UUID | Required | New CSP after reassignment. |
| `previous_csp_id` | UUID | Required | CSP before reassignment. For audit trail and Capacity OS adjustment. |
| `allocation_id` | UUID | Required | New D&A OS allocation record reference. |
| `zone_id` | string | Required | Zone where connection is served. Should not change on reassignment — include for audit traceability. |
| `reassignment_reason` | enum | Required | Reason code — see A.2.1. |
| `timestamp` | ISO-8601 UTC | Required | Event emission time. |

**Hard gates:**
- CL OS rejects if connection is in DEACTIVATED or PENDING_DEACTIVATION state.
- CL OS rejects if `source_os ≠ DEMAND_ALLOCATION_OS`.
- CL OS processes this as an attribute update only — no state transition fires.

D&A OS must NOT emit `ALLOC_STOCK_CHANGE` for the same reassignment. See §7.3 stock authority rule.

#### A.2.1 Reassignment Reason Codes

| Code | Meaning |
|---|---|
| `EXIT_TRIGGERED` | Partner exit — Exit OS chain A (Enforcement → Exit → D&A → CL) |
| `ENFORCEMENT_TRIGGERED` | Enforcement OS restriction/suspension triggering reroute via D&A |
| `CAPACITY_TRIGGERED` | Capacity management decision — cap breach or zone rebalancing |
| `QUALITY_TRIGGERED` | Quality OS sustained non-compliance triggering reroute |

These exact values must be used. No synonyms or alternate forms.

---

### A.3 Full Allocation Event Taxonomy (TBD)

**Approach: Test-case driven.**
Must define:
- Example JSON payload per event type (new, retry, reschedule, slot change, exit-triggered, enforcement-triggered, capacity-triggered, custody-triggered)
- State transitions for each event type (which Allocation State transitions are valid)
- Which events trigger routing re-entry vs. scheduling-only handling (per §2.3 persistence rules)
- Idempotency rules per event type
- Event priority resolution logic (what happens when two events arrive simultaneously for same connection)
- Conflict resolution rules (e.g., exit event arrives while connection is ASSIGNED but not yet ACCEPTED)

---

## Appendix B — Routing Algorithm Specification v1.0

**Status:** LOCKED
**Date:** March 19, 2026
**Base:** D&A OS v1.2 §4.3 (Allocation Decision Flow) + D&A OS v1.4 amendments
**Purpose:** Deterministic routing algorithm for build spec implementation. Every decision path is explicit. No inference required.
**Consumed by:** DAS build spec (§4 Core Logic)

### B.1 Invariants Enforced by This Algorithm

| Invariant | Where enforced |
|-----------|----------------|
| INV-DAO-07: No manual allocation override (routine) | Stage 2 — no NORMAL mode override path |
| INV-DAO-16: Tier 3 universal | Stage 3 — INELIGIBLE_NON_COMPLIANT always fails |
| INV-DAO-17: Taper scope fidelity | Stage 3 Gate 3f — zone_ids[] checked |
| INV-DAO-18: No routine manual override | Stage 2 — emergency only, bounded |
| INV-DAO-01: Single routing authority | Entire pipeline — one path, one decision |
| CDR-05: System-assigned, not race-based | Stages 4-6 — deterministic ranking |
| CDR-12: P46 hard cap with continuity exception | Stage 3 Gate 3e/3e' + Select/Emit breach emit |

---

## Appendix C — Reallocation Playbooks (TBD)

**Approach: Deterministic. Each playbook follows: Trigger → State Change → Signals Emitted → Customer Lifecycle Expectation.**
Structured by trigger type:
- **Cooperative exit:** Standard batching (P55 rate limit), service continuity assumed, grace period P49 applies
- **Hostile exit (R2):** Immediate reallocation, P49 bypassed, P55 bypassed, no service continuity assumption, R2_URGENT flag
- **Enforcement suspension:** Enforcement-triggered reassignment, immediate for active suspensions
- **Capacity revocation:** Zone eligibility change from Capacity OS
- **Custody constraint:** Device-related reassignment (device recalled, damaged, unavailable)
Each playbook must define: trigger signal, state transitions, signals emitted, Connection Lifecycle OS v1.1 notification (referenced to PCA primitives), Compensation OS settlement notification, expected timeline.

---

## Appendix D — Degraded Mode Playbooks (TBD)

**Approach: This is where systems die in reality. Explicit fallback logic, no improvisation.**
Must explicitly define behavior for each scenario:
- **Quality OS unavailable:** Last-known SLA State used, ELIGIBLE_BASELINE fallback if no prior state, no exposure band changes
- **Exit OS unavailable:** No reallocation triggers received — connections maintain current state, no exit-triggered reassignment until restored
- **Capacity OS unavailable:** Last-known zone definitions used, default zone per city if no zone data exists, P46 uses last-known values
- **Partial signal failure:** Some upstream signals available, others not — define which combinations trigger full vs. partial degraded mode
- **Redundancy pressure during degraded mode:** INV-DAO-16 continues operating (per Degraded Mode Principle 6), redundancy signals keep emitting
- **Concurrent degraded mode + R2 exit:** Highest-risk scenario — define behavior when hostile exit occurs during upstream outage
Each scenario: trigger condition, fallback behavior, audit log requirements, auto-recovery criteria, maximum degraded duration before escalation.

---

## Appendix E — Zone Definition Interface Specification (TBD, shared with Capacity & Coverage OS)

**Critical dependency: If zone definitions are ambiguous, everything collapses.**
Must define:
- Zone ID structure and naming convention
- Polygon boundary representation (geographic coordinates, format specification)
- CSP-zone eligibility mapping structure
- Update frequency and propagation rules (how zone changes reach Allocation OS)
- Conflict resolution rules (overlapping zones, boundary disputes, CSP at zone edge)
- Cross-zone routing directive format (for explicit Capacity OS directives per TRD-DAO-04)
- Zone versioning (how to handle mid-cycle zone boundary changes without disrupting active allocations)

---

## Version History

| Version | Date | Change | Author |
|---|---|---|---|
| v0.1 | 2026-03-01 | Initial §1 draft | Claude |
| v0.2 | 2026-03-01 | §1 refined per consultant feedback — 5-point objective, explicit outputs, non-goals | Claude + Consultant |
| v0.3 | 2026-03-01 | Full OSTF draft — all 13 sections | Claude |
| v0.4 | 2026-03-01 | Consultant review: TRD-DAO-04 anti-inference, P47/P48 locked, FM-DAO-10 impact-weighted, P55 batch rate, INV-DAO-14 anti-smoothing, ASM-DAO-05 strengthened | Claude + Consultant |
| v0.5 | 2026-03-01 | Major: replaced weighted scoring with hierarchical ranking. P47/P48 retired. §3.5 allocation philosophy locked. TRD-DAO-03/08 added. LOOP-DAO-05 oscillation. P56 concentration alert. | Claude + Consultant |
| v0.6 | 2026-03-01 | DECLINED state, FM-DAO-11, INV-DAO-15, TRD-DAO-09, decline pattern signals | Claude + Consultant |
| v0.7 | 2026-03-01 | Pre-lock hardening: INV-DAO-16, R2 override, load ratio definition, P57/P58, FM-DAO-12, FM-DAO-06 no-override, §7.3 corrected | Claude + Consultant |
| v0.8 | 2026-03-01 | Lock candidate: INV-DAO-16 tiered escalation, ELIGIBLE_CAPPED additive gate, degraded mode principle 6, ASM-DAO-05 dynamic capacity philosophy, distribution symmetry doctrine, appendix scopes | Claude + Consultant |
| v0.9 | 2026-03-01 | Lock candidate: INV-DAO-16 precision — quality orthogonality, recovery determinism, eligible count paradox fix, zone share definition | Claude + Consultant |
| v1.0 | 2026-03-01 | Lock candidate FINAL: Tier 3 recovery + new entrant clarity, cycle boundary defined, never-redistribute doctrine, cap contraction pattern-based, mass reallocation priority deterministic | Claude + Consultant |
| v1.1 | 2026-03-01 | **LOCK.** Zone Classification layer (ZC-A/B/C) — parameterized escalation via P59 multiplier. Tier 3 non-negotiable across all classifications; rural zones get more time, not exemption. P56 dual-path (diagnostic + constitutional). Intra-cycle exposure freeze. No emergency override clause (§7.3). ASM-DAO-08 (Zone Classification dependency). Concentration correction doctrine. | Claude + Consultant |
| v1.2 | 2026-03-07 | AMT-03/04 closure. Appendix A §A.1/A.2: formal payload schemas for ALLOCATION_ACCEPTED and REASSIGNMENT_COMPLETE (including full field tables, reason codes, hard gates). §7.2: stock suppression note on ALLOC_STOCK_CHANGE for reassignment. §7.3: stock authority rule — CL OS owns reassignment stock truth, D&A OS must not double-emit. Upstream/downstream references updated to Exit OS v1.6. Routing engine, state machine, parameters (P40–P59), invariants unchanged. | Claude + Consultant |
| v1.3 | 2026-03-15 | CI_ROUTING_TAPER_ACTIVE and CI_ROUTING_TAPER_LIFTED consumption rules added to §7.1. Taper source tracking (CI OS vs Enforcement OS). Conflict rule: CI + Enforcement taper coexistence, lower value wins. CI OS v1.0 dependency added. No changes to allocation logic, routing bands, exposure tiers, or state machine. | Claude + Consultant |
| v1.4 | 2026-03-19 | (1) Zone-scoped taper consumption per BDN-CI-01 — INV-DAO-17 added. (2) P46 continuity exception + forced stop per BDN-CA-02 — P46_BREACH_BY_CONTINUITY event. (3) Conversion tracking per BDN-DA-01 — LOW_CONVERSION_PATTERN_DETECTED signal, P_DA_MIN_SAMPLE, P_DA_MIN_CONVERSION params. (4) Single-provider continuity mode per BDN-DA-02 — SINGLE_PROVIDER_CONTINUITY_ACTIVE, ZONE_SUPPLY_DEFICIT_SIGNAL, detection + safety floor + supply trigger, P_DA_CONTINUITY_CAP_RATIO param. (5) Reallocation priority + two-level throttle per BDN-DA-03 — P_DA_REALLOC_BATCH_PER_CSP, P_DA_REALLOC_BATCH_PER_ZONE params. (6) Allocation principle confirmed + emergency override per BDN-DA-04 — EMERGENCY_OVERRIDE_ACTIVATED/EXPIRED events, P_EO_MAX_DURATION param, INV-DAO-18. (7) Appendix B (Routing Algorithm Specification v1.0) integrated — 7-stage deterministic pipeline. | Satyam + Claude |

### Lock Status

**This document is LOCKED as of v1.4.**

Changes to invariants, trade-offs, or allocation philosophy require formal amendment process with consultant review. Parameter values (SPR Tier 2/3) may be tuned within defined ranges without unlocking the OS.

### Pending Post-Lock Items (Execution)

Priority order:
1. [ ] **P46 calibration methodology** — Capacity OS must define dynamic expansion/contraction algorithm
2. [ ] **Redundancy escalation contract** — Capacity OS must acknowledge Tier 2 binding nature, define remediation SLA, define Zone Classification methodology
3. [ ] **DECLINE_PATTERN schema** — Quality + Enforcement OS agree on payload (event_type, connection_id, timestamp, zone_id, reason_code)
4. [ ] **Connection Lifecycle OS v1.1 event schema** — Allocation is event-driven; event contract must be precise
5. [ ] **SPR v1.2 registration** of P40–P59 (excluding retired P47/P48) with validation ranges
6. [x] **Appendix A** — Event taxonomy (locked with v1.2)
7. [x] **Appendix B** — Routing specification (locked with v1.4 — 7-stage deterministic algorithm)
8. [ ] **Appendix C** — Reallocation playbooks (per trigger type, deterministic)
9. [ ] **Appendix D** — Degraded mode playbooks (per upstream failure, explicit fallback)
10. [ ] **Appendix E** — Zone definition interface (shared with Capacity OS)

---

*Demand & Allocation OS v1.4 LOCKED | March 19, 2026 | Wiom Internal*
