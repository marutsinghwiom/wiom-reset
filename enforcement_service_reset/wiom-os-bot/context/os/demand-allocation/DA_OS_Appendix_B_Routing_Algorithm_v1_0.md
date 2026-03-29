# D&A OS — Appendix B: Routing Algorithm Specification v1.0

**Status:** LOCKED
**Date:** March 19, 2026
**Base:** D&A OS v1.2 §4.3 (Allocation Decision Flow) + D&A OS v1.4 Amendment (BDN-DA-01/02/03/04, BDN-CI-01, BDN-CA-02)
**Purpose:** Deterministic routing algorithm for build spec implementation. Every decision path is explicit. No inference required.
**Consumed by:** DAS build spec (§4 Core Logic)

---

## §1 Algorithm Overview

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

---

## §2 Stage 0 — Queue Priority

Two queues exist. Reallocation drains first.

```
IF reallocation_queue is non-empty:
    process next reallocation event
ELSE:
    process next new_demand event
```

**Rate limits (BDN-DA-03):**
- Per receiving CSP: max P_DA_REALLOC_BATCH_PER_CSP (P141) connections per cycle
- Per zone: max P_DA_REALLOC_BATCH_PER_ZONE (P142) connections per cycle
- Whichever limit hits first governs
- Overflow persists to next cycle

**Anti-starvation:** If reallocation queue persists beyond P_DA_REALLOC_STARVATION_CYCLES (build-spec value), new demand gets a minimum allocation floor. This floor must not violate continuity safety rules or P46 caps. Reallocation remains prioritized but not absolute blockade.

**Reallocation sources:** Exit-triggered (R2 immediate), enforcement-triggered, capacity-triggered, custody-triggered. All enter reallocation queue with trigger_source logged.

---

## §3 Stage 1 — Zone Resolution

```
zone_id = connection.zone_id  // immutable per CL OS v1.1 §2.2
zone_classification = Capacity_OS.get_effective_classification(zone_id)  // ZC-A, ZC-B, or ZC-C
zone_version = Capacity_OS.get_zone_version(zone_id)
```

Zone is fixed per connection. Zone classification determines P59 multiplier for Tier 3 timing but does NOT alter routing logic.

---

## §4 Stage 2 — Mode Detection

Three mutually exclusive modes. Check in order:

```
IF emergency_override_active(zone_id):
    mode = EMERGENCY
    apply override rules (§4.1)
    SKIP to Stage 3 with override constraints

ELSE IF single_provider_zone(zone_id):
    mode = CONTINUITY
    apply continuity rules (§4.2)
    CONTINUE to Stage 3 with continuity cap

ELSE:
    mode = NORMAL
    CONTINUE to Stage 3
```

### §4.1 Emergency Override Mode (BDN-DA-04)

Active only when EMERGENCY_OVERRIDE_ACTIVATED is live and not expired.

- Override rules applied per the override scope (zone pin, cap override, force-enable)
- Override CANNOT: bypass FPV/integrity, create persistent entitlements, change payouts
- Override auto-expires at P_EO_MAX_DURATION (P143)
- All allocation decisions during override tagged `override_id` for analytics exclusion

### §4.2 Continuity Mode (BDN-DA-02)

Active when eligible_csp_count <= 1 in zone AND Tier 3 would drive allocation to zero.

```
effective_cap = P46 × P_DA_CONTINUITY_CAP_RATIO (P140)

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

On entry: emit SINGLE_PROVIDER_CONTINUITY_ACTIVE
On entry: emit ZONE_SUPPLY_DEFICIT_SIGNAL to Capacity OS (state transition trigger)
No P46 increase or zone expansion during continuity mode.
Exit when: eligible_csp_count >= 2 OR CSP recovers above Tier 3.

---

## §5 Stage 3 — Eligibility Gate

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

    // Gate 3f: CI routing taper (BDN-CI-01)
    IF csp.ci_taper_active AND zone_id IN csp.ci_taper_zone_ids:
        IF allocation_type = NEW_DEMAND:
            apply taper: eligible only for (P102 ratio) of normal assignment rate
            // Existing connections unaffected
            // Track taper_applied = true for this CSP

    // Gate 3g: Abort cooloff (BDN-EX-01)
    IF csp.last_exit_aborted_at + P_EX_COOLOFF_ABORT (P172) > now:
        // CSP recently had exit aborted — check if this is a new B1 trigger
        IF allocation_type = ENFORCEMENT_REASSIGNMENT:
            FAIL("abort_cooloff")

    // Gate 3h: Parallel install warning (ESR v2.3)
    IF event.parallel_install_warning = true:
        FAIL("parallel_install_active") // block until prior install resolves

    PASS → add to eligible_set
```

**If eligible_set is empty:**
- emit ALLOC_STATE_ROUTING_FAILURE (zone_id)
- connection enters retry queue (up to P50 attempts)
- after P50: escalation

---

## §6 Stage 4 — Quality Rank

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

**NOT_EVALUABLE_ZERO_BASE (BDN-QU-05):** CSPs with zero active connections and NOT_EVALUABLE_ZERO_BASE quality state are ranked at Tier 3 (ELIGIBLE_BASELINE equivalent). They are not penalized for having no measurement data, but they don't get COMPLIANT ranking either.

**INSUFFICIENT_DATA (BDN-QU-01):** CSPs with INSUFFICIENT_DATA carry forward their prior quality state for routing purposes. If no prior state exists, ranked at Tier 3.

---

## §7 Stage 5 — Utilization Rank

Within the same quality tier only:

```
FOR each quality_tier IN ranked_tiers:
    SORT csps_in_tier BY load_ratio ASC

    load_ratio = csp.active_connections / P46(csp, zone)

    // Lower load ratio = more headroom = preferred
```

This stage differentiates WITHIN a quality band. It never overrides quality ranking.

**Existing CSP preference (ESR v2.3):** If event carries `existing_csp_id` (same customer, same zone, active connection):
- Apply same-CSP routing preference within the same quality tier
- If existing_csp is eligible AND in highest available tier: assign to existing_csp regardless of load_ratio
- If existing_csp is ineligible or in lower tier: normal ranking applies
- Not a hard constraint — a preference hint

---

## §8 Stage 6 — Deterministic Tiebreak

If still tied after quality rank + utilization rank:

```
SORT tied_csps BY onboarding_date ASC  // earlier onboarded wins

// Never random. Never round-robin. Deterministic and auditable.
```

---

## §9 Select, Emit, Log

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

---

## §10 Conversion Monitoring (Post-Allocation, BDN-DA-01)

Runs asynchronously at eval window close. Not part of real-time routing.

```
FOR each (csp_id, zone_id) IN active_allocations:
    offers_claimed = count(ALLOCATION_ACCEPTED events in window)
    installs_confirmed = count(CL_CONNECTION_ACTIVATED events in window)
    conversion_rate = installs_confirmed / offers_claimed

    IF offers_claimed >= P_DA_MIN_SAMPLE (P138)
       AND conversion_rate < P_DA_MIN_CONVERSION (P139):
        emit LOW_CONVERSION_PATTERN_DETECTED(
            csp_id, zone_id, window_id,
            offers_claimed, installs_confirmed, conversion_rate
        )
        // Consumed by Enforcement OS pattern engine
        // NOT a routing change — Enforcement decides consequence
```

---

## §11 Decision Matrix (Quick Reference)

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

## §12 Invariants Enforced by This Algorithm

| Invariant | Where enforced |
|-----------|----------------|
| INV-DAO-07: No manual allocation override (routine) | Stage 2 — no NORMAL mode override path |
| INV-DAO-16: Tier 3 universal | Stage 3 — INELIGIBLE_NON_COMPLIANT always fails |
| INV-DAO-17: Taper scope fidelity | Stage 3 Gate 3f — zone_ids[] checked |
| INV-DAO-18: No routine manual override | Stage 2 §4.1 — emergency only, bounded |
| INV-DAO-01: Single routing authority | Entire pipeline — one path, one decision |
| CDR-05: System-assigned, not race-based | Stages 4-6 — deterministic ranking |
| CDR-12: P46 hard cap with continuity exception | Stage 3 Gate 3e/3e' + §9 breach emit |

---

## §13 Version History

| Version | Date | Change | Author |
|---------|------|--------|--------|
| v1.0 | March 19, 2026 | Initial. 7-stage pipeline from D&A OS v1.2 §4.3 + v1.4 BDN amendments. Integrates: reallocation priority (DA-03), continuity mode (DA-02), conversion tracking (DA-01), emergency override (DA-04), zone-scoped taper (CI-01), P46 continuity exception (CA-02). | Mukul + Claude |

---

*D&A OS Appendix B — Routing Algorithm Specification v1.0 | March 19, 2026 | Wiom Internal*
