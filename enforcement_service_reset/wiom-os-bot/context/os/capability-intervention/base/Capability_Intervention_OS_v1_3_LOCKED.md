# Capability Intervention OS v1.3 (LOCKED)

**Wave:** 3
**Status:** LOCKED — March 23, 2026 (base: v1.2 LOCKED March 23, 2026)
**Depends On:** Enforcement OS v1.6, Quality OS v1.10, Compensation OS v1.9, Demand & Allocation OS v1.4, Exit OS v1.7
**Depended On By:** Exit OS v1.6 (CI_EXIT_RECOMMENDED signal), D&A OS v1.2 (routing taper events), Quality OS v1.8 (verification criteria), Enforcement OS v1.5 (RESET_CLEARED event)
**Architecture Reference:** Wiom System Architecture Reference v1.1.4 — this OS sits in the Authority Stack (L2), governs the CSP recovery lifecycle between enforcement trigger and exit recommendation.

---

## Amendment Cover

### Architectural Decision Record — v1.2

> *"We are moving Capability Intervention OS from a 6-state window-based model to a 4-state absolute-duration model. This is an intentional architectural upgrade. The 4-state model provides harder guarantees, simpler auditability, and removes extension ambiguity. This is not a simplification shortcut — it is a deliberate governance upgrade formalised at the OS layer."*

**Signed by:** Adit (SD2) | **Date:** March 23, 2026
**Approved by:** Satyam | **Date:** March 23, 2026

---

## §1 Objective

### What problem does this OS solve?

Wiom's governance stack measures partner service quality through Quality OS and enforces consequences through Enforcement OS and Exit OS. It currently lacks a governed mechanism to correct capability failures before termination.

This creates three structural risks:

**1. Binary enforcement outcomes.** Without a recovery mechanism, CSPs move directly from performance deterioration to enforcement or exit. The system has no controlled path to restore capability.

**2. Human-driven recovery attempts.** Operational teams attempt ad-hoc interventions — training, diagnostic help, infrastructure support. These are inconsistent, undocumented, and not governed by system rules. If humans must act repeatedly, the system is incomplete.

**3. Incentive distortion.** If recovery support is provided informally, it risks creating perverse incentives where underperformance becomes financially safer than compliance.

### What output does it produce?

1. **Intervention Plan** — a governed, system-assigned recovery program for a CSP in capability reset
2. **Recovery Lifecycle State** — canonical state of each active capability intervention
3. **Routing Taper Signal** — state event consumed by D&A OS to reduce new load during recovery, zone-scoped by default
4. **CI_RECOVERY_CONFIRMED** — terminal success signal emitted to Enforcement OS. Enforcement OS consumes and emits RESET_CLEARED. CI OS does not emit RESET_CLEARED directly.
5. **CI_EXIT_RECOMMENDED** — terminal failure signal emitted to Exit OS when recovery is not achieved
6. **CI_TERMINATED_BY_EXIT** — terminal signal when voluntary exit supersedes active intervention

### What principle governs it?

**No discretionary decisions. Every state transition is rule-triggered. Ops may execute support actions; ops does not decide state transitions.**

Quality OS measures performance. Enforcement OS decides corrective posture. Capability Intervention OS governs the recovery lifecycle. Exit OS executes termination if recommended. These responsibilities are separate and must not be conflated.

### What it does NOT do:

- Measure service quality — Quality OS authority
- Decide enforcement posture — Enforcement OS authority
- Terminate CSP participation — Exit OS authority
- Control routing exposure directly — D&A OS authority. CI OS emits state events that D&A OS consumes for routing taper. CI OS does not call D&A OS directly.
- Override Enforcement OS decisions — CI OS cannot lift enforcement consequences other than capability reset
- Exit a CSP directly — only CI_EXIT_RECOMMENDED is emitted; Exit OS owns the termination lifecycle

### Trigger chain:

```
Quality OS
-> pattern detection (AT_RISK persistence / NON_COMPLIANT)

Enforcement OS
-> evaluates two-stage trigger rule
-> emits CAPABILITY_RESET_TRIGGERED

Capability Intervention OS
-> INTERVENTION_ACTIVE (entered directly on CAPABILITY_RESET_TRIGGERED)

Outcome
-> RECOVERY_CONFIRMED (CI_RECOVERY_CONFIRMED emitted -> Enforcement OS emits RESET_CLEARED)
-> CI_EXIT_RECOMMENDED (emitted to Exit OS — via NON_COMPLIANT immediate, AT_RISK persistence > P189, duration > P188, or repeated relapse)
-> CI_TERMINATED_BY_EXIT (voluntary exit supersedes intervention)
```

### One-line definition:

*"Capability Intervention OS governs the structured recovery lifecycle for CSPs whose service performance deteriorates, bridging the gap between performance measurement and exit decisions."*

---

## §2 Scope & Boundary

### 2.1 In Scope

This OS governs:

- **Capability reset lifecycle** — from CAPABILITY_RESET_TRIGGERED through all recovery states to terminal outcome
- **Intervention plan assignment** — deterministic mapping from trigger reason to allowed intervention types
- **Routing taper governance** — zone-scoped state signals that D&A OS consumes to reduce new load during recovery
- **Recovery measurement** — consuming Quality OS signals to determine improvement or failure
- **Support disbursement** — governing financial and non-financial support types, caps, and eligibility rules
- **Recurrence detection** — tracking relapse within M cycles of RECOVERY_CONFIRMED and fast-tracking to CI_EXIT_RECOMMENDED, with bounded rehabilitation (max P_CI_MAX_RELAPSES)
- **Terminal signal emission** — `CI_RECOVERY_CONFIRMED` to Enforcement OS (Enforcement OS then emits `RESET_CLEARED`), `CI_EXIT_RECOMMENDED` to Exit OS, and `CI_TERMINATED_BY_EXIT` when voluntary exit supersedes intervention

### 2.2 Trigger Rule — Two-Stage Logic (OS Invariant)

Enforcement OS evaluates this rule and emits CAPABILITY_RESET_TRIGGERED when either condition is met:

| Condition | Action |
|---|---|
| AT_RISK for N consecutive evaluation cycles (default N = 2) | Enforcement OS emits CAPABILITY_RESET_TRIGGERED with trigger_source_state = AT_RISK_PERSISTENT |
| NON_COMPLIANT for 1 evaluation cycle | Enforcement OS emits CAPABILITY_RESET_TRIGGERED with trigger_source_state = NON_COMPLIANT |

**Watch state (Quality OS territory, not CI OS):** AT_RISK for fewer than N cycles is monitoring only. No CI OS record exists. Intervention is not triggered. AT_RISK often resolves in one cycle from temporary factors (outage spike, single bad week). Immediate intervention creates unnecessary system noise.

### 2.3 Out of Scope

This OS does NOT govern:

- **What constitutes AT_RISK or NON_COMPLIANT** — Quality OS §2 SLA domain definitions
- **Whether to trigger enforcement** — Enforcement OS authority. CI OS consumes CAPABILITY_RESET_TRIGGERED; it does not decide when enforcement acts.
- **CSP exit execution** — Exit OS owns the termination lifecycle. CI OS only emits CI_EXIT_RECOMMENDED.
- **Routing band assignment** — D&A OS owns routing exposure bands. CI OS emits taper signals; D&A OS applies them.
- **Compensation during normal operation** — Compensation OS authority. CI OS governs support disbursement only within the active intervention window.

### 2.4 Boundary Rules

**Routing taper:** CI OS -> emits CI_ROUTING_TAPER_ACTIVE / CI_ROUTING_TAPER_LIFTED -> D&A OS consumes and applies. CI OS does not write D&A OS state. Taper is zone-scoped by default (see §4 taper scoping).

**Financial support:** CI OS -> governs eligibility and cap -> emits CI_SUPPORT_DISBURSEMENT_APPROVED -> Compensation OS creates special disbursement -> Payment OS disburses. CI OS does not write Compensation OS state directly.

**Recovery verification:** Quality OS continues normal measurement cycles independently. CI OS consumes QUAL_STATE_COMPLIANT, QUAL_STATE_AT_RISK, and QUAL_STATE_NON_COMPLIANT events and interprets them against recovery criteria (P106 consecutive COMPLIANT cycles). CI OS does not configure or modify Quality OS measurement logic.

**Exit chain:** CI OS -> emits CI_EXIT_RECOMMENDED -> Exit OS owns everything after.

**Voluntary exit during intervention:** Exit supersedes CI. CI terminates immediately with CI_TERMINATED_BY_EXIT.

---

## §3 Primitives Implemented

### 3.1 Constitutional Primitives

| Primitive | How This OS Implements It |
|---|---|
| **P5 — Quality-Gated Growth** | CSPs can only return to normal routing exposure through demonstrated improvement. RECOVERY_CONFIRMED requires sustained COMPLIANT cycles — not time elapsed, not ops approval. Growth is gated on evidence. |
| **P6 — Pattern-Based Enforcement** | Capability reset is triggered only by Quality OS patterns evaluated by Enforcement OS. Individual AT_RISK events do not trigger intervention. CI OS itself acts only on patterns — sustained COMPLIANT cycles for recovery, sustained non-improvement for exit. |
| **P9 — Feedback Without Bargaining** | The intervention plan is system-assigned based on trigger reason. The CSP may execute the plan; the CSP may not negotiate what the plan contains. Outcome is determined by Quality OS data, not by CSP appeal. |
| **P10 — Exit Easier Than Violation** | CI OS creates a governed recovery path, ensuring exit is a choice not a forced consequence. A CSP who cannot recover is recommended for exit through a dignified structured process — not punished into leaving. Without CI OS, the only path out of enforcement is exit. Voluntary exit during intervention terminates CI immediately — CI cannot hold a CSP against their will. |

### 3.2 Economic Primitives

| Primitive | How This OS Implements It |
|---|---|
| **E2 — Incentive Integrity** | Financial support is capped below compliant bonus value. Recovery support must always be less profitable than genuine compliance. CI OS enforces this cap as an invariant, not a guideline. |

---

## §4 States & Transitions

### 4.1 Capability Intervention Lifecycle States

Each active intervention has exactly one canonical state. A CSP with no active intervention has no CI OS record.

| State | Structural Meaning | Terminal? |
|---|---|---|
| `INTERVENTION_ACTIVE` | Entered on CAPABILITY_RESET_TRIGGERED. Intervention record created. Routing taper applied. Plan assigned. Support disbursement approved if eligible. Window clock and P188 absolute timer running. | No |
| `RECOVERY_CONFIRMED` | CSP achieved QUAL_STATE_COMPLIANT for P106 consecutive cycles. CI_RECOVERY_CONFIRMED emitted. Taper lifted. Record closed. | Yes |
| `CI_EXIT_RECOMMENDED` | Recovery not achieved. Triggered by: NON_COMPLIANT (immediate), AT_RISK persistence > P189, max duration > P188, or repeated relapse. CI_EXIT_RECOMMENDED emitted to Exit OS. Record closed. | Yes |
| `CI_TERMINATED_BY_EXIT` | Voluntary exit superseded active intervention. CI_TERMINATED_BY_EXIT emitted. Taper lifted. Record closed. Counts as neither recovery nor relapse. | Yes |

**State count: 4.**

**Amendment note (v1.2):** CAPABILITY_RESET state removed — merged into INTERVENTION_ACTIVE entry. PROLONGED_INTERVENTION state removed — its function is replaced by P188 (absolute duration cap) and P189 (AT_RISK persistence threshold).

**Naming convention:** State names use plain labels (INTERVENTION_ACTIVE, RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED, CI_TERMINATED_BY_EXIT). Outbound canonical events use the CI_ prefix (CI_RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED, CI_TERMINATED_BY_EXIT). RECOVERY_CONFIRMED is the state name. CI_RECOVERY_CONFIRMED is the canonical event emitted when that state is entered. These are distinct — one is a lifecycle state, one is a bus-visible Fact.

### 4.2 Transition Map

```
[No CI OS record]
  | CAPABILITY_RESET_TRIGGERED received from Enforcement OS
INTERVENTION_ACTIVE
  | Intervention record created. Routing taper applied (zone-scoped).
  | Plan assigned. Support disbursement approved if eligible.
  | P188 absolute timer started. Window clock started.
  | evaluation cycle completes

  |-- COMPLIANT for P106 consecutive cycles -> RECOVERY_CONFIRMED
  |          CI_RECOVERY_CONFIRMED emitted by CI OS
  |          -> Enforcement OS emits RESET_CLEARED
  |          -> CI_ROUTING_TAPER_LIFTED emitted -> record closed
  |
  |-- NON_COMPLIANT received -> CI_EXIT_RECOMMENDED (immediate, unconditional)
  |     exit_reason = NON_COMPLIANT_PERSISTENT
  |     CI_EXIT_RECOMMENDED emitted to Exit OS -> record closed
  |
  |-- consecutive_at_risk_cycles > P189 (T4) -> CI_EXIT_RECOMMENDED
  |     exit_reason = AT_RISK_PERSISTENCE_EXCEEDED
  |     CI_EXIT_RECOMMENDED emitted to Exit OS -> record closed
  |     (evaluated only when T5 not triggered in same invocation)
  |
  |-- intervention_duration > P188 (T5) -> CI_EXIT_RECOMMENDED
  |     exit_reason = INTERVENTION_DURATION_EXCEEDED
  |     CI_EXIT_RECOMMENDED emitted to Exit OS -> record closed
  |     (T5 takes priority over T4 when both true in same invocation)
  |
  |-- Voluntary exit initiated by CSP -> CI_TERMINATED_BY_EXIT
        CI_TERMINATED_BY_EXIT emitted -> record closed

RECOVERY_CONFIRMED [record closed]
  | relapse: QUAL_STATE_NON_COMPLIANT within P108 cycles
  Enforcement OS emits CAPABILITY_RESET_TRIGGERED (is_relapse = true)
  |
[No active record] -> new INTERVENTION_ACTIVE record (is_relapse = true)
  Prior closed record is never modified or reopened.

After P_CI_MAX_RELAPSES (2):
  -> CI_EXIT_RECOMMENDED immediately. No further intervention.
```

### 4.3 Transition Rules

**Note:** The second-relapse policy (repeated relapse -> immediate CI_EXIT_RECOMMENDED without new record) is evaluated at record-creation time, not as a state machine transition. It is defined in §7.5 Recurrence Rule.

| Transition | Trigger | Guard | Output |
|---|---|---|---|
| [None] -> INTERVENTION_ACTIVE | CAPABILITY_RESET_TRIGGERED received from Enforcement OS | No existing active intervention record for this csp_id | New intervention record created. trigger_reason, trigger_source_state, effective_at recorded. Routing taper signal emitted (zone-scoped). Intervention plan locked. CI_INTERVENTION_PLAN_ASSIGNED emitted. CI_SUPPORT_DISBURSEMENT_APPROVED emitted if financial support applicable. CI_ROUTING_TAPER_ACTIVE emitted to bus with scope_type and zone_ids[]. intervention_window_start recorded. P188 absolute timer started. |
| INTERVENTION_ACTIVE -> RECOVERY_CONFIRMED | QUAL_STATE_COMPLIANT received for P106 consecutive cycles | consecutive_compliant_cycles >= P106; current_state = INTERVENTION_ACTIVE | CI_RECOVERY_CONFIRMED emitted (Enforcement OS then emits RESET_CLEARED). CI_ROUTING_TAPER_LIFTED emitted. recovery_confirmed_at recorded. Record closed — terminal. |
| INTERVENTION_ACTIVE -> CI_EXIT_RECOMMENDED (T3) | QUAL_STATE_NON_COMPLIANT received | current_state = INTERVENTION_ACTIVE | Immediate. No window check. No counter check. No extension possible. CI_EXIT_RECOMMENDED emitted to Exit OS with exit_reason = NON_COMPLIANT_PERSISTENT. Record closed — terminal. |
| INTERVENTION_ACTIVE -> CI_EXIT_RECOMMENDED (T4) | QUAL_STATE_AT_RISK received | consecutive_at_risk_cycles > P189; current_state = INTERVENTION_ACTIVE; T5 not triggered in same invocation | CI_EXIT_RECOMMENDED emitted to Exit OS with exit_reason = AT_RISK_PERSISTENCE_EXCEEDED. Record closed — terminal. |
| INTERVENTION_ACTIVE -> CI_EXIT_RECOMMENDED (T5) | Any QUAL_ event received (P188 absolute timer evaluated on each Quality OS cycle) | intervention_duration > P188; current_state = INTERVENTION_ACTIVE | CI_EXIT_RECOMMENDED emitted to Exit OS with exit_reason = INTERVENTION_DURATION_EXCEEDED. Record closed — terminal. T5 takes priority over T4 when both true in same invocation. |
| [No active record] — new fast-track INTERVENTION_ACTIVE record created | CAPABILITY_RESET_TRIGGERED from Enforcement OS with is_relapse = true | No active record; prior RECOVERY_CONFIRMED within P108 cycles | New fast-track INTERVENTION_ACTIVE record created. is_relapse = true. intervention_window = P109 (shortened). Prior closed record unchanged — never modified. |
| Any active state -> CI_TERMINATED_BY_EXIT | CSP initiates voluntary exit (B1) | Active CI intervention exists for this csp_id | CI state -> CI_TERMINATED_BY_EXIT. CI_TERMINATED_BY_EXIT event emitted. Active taper lifted immediately. Active support disbursements stop. CI records archived. Record closed — terminal. |

---

> **T4/T5 simultaneous evaluation rule:** When a QUAL_STATE_AT_RISK event is processed and both `consecutive_at_risk_cycles > P189` (T4) and `intervention_duration > P188` (T5) are true in the same handler invocation, T5 takes priority. `exit_reason = INTERVENTION_DURATION_EXCEEDED`. Only one CI_EXIT_RECOMMENDED is emitted. This rule must be implemented as an ordered conditional — T5 check precedes T4 check.

> **NON_COMPLIANT during intervention:** A single QUAL_STATE_NON_COMPLIANT received while in INTERVENTION_ACTIVE triggers immediate CI_EXIT_RECOMMENDED with `exit_reason = NON_COMPLIANT_PERSISTENT`. No window check. No counter check. No extension possible. This is unconditional.

> **P188 vs RECOVERY_CONFIRMED priority:** When a QUAL_STATE_COMPLIANT event causes `consecutive_compliant_cycles >= P106` in the same handler invocation where `intervention_duration >= P188` also becomes true, RECOVERY_CONFIRMED takes priority. CI_RECOVERY_CONFIRMED is emitted and no CI_EXIT_RECOMMENDED is emitted. Rationale: P188 prevents indefinite intervention, not successful recovery achieved within the allowed evaluation cycle. Only one terminal event may emit.

> **Terminal event precedence:** NON_COMPLIANT exit is immediate, unconditional, and bypasses all other evaluation. When evaluating QUAL_STATE_COMPLIANT or QUAL_STATE_AT_RISK cycles, the following precedence applies: (1) CI_TERMINATED_BY_EXIT — external exit supersedes all, (2) CI_RECOVERY_CONFIRMED — recovery beats safety-net timers, (3) CI_EXIT_RECOMMENDED via T5/P188 — duration beats stagnation over T4/P189.

---

### 4.4 Routing Taper Scoping

CI_ROUTING_TAPER_ACTIVE payload must include:
- `scope_type` in {ZONE, PLATFORM} — default ZONE.
- `zone_ids[]` — list of degraded zones (required when scope_type = ZONE).

**Rules:**
- Taper applies only to zone_ids[] in payload. CSP routing in other zones unaffected.
- P102 (taper percentage) is zone-scoped by default. Only escalated to PLATFORM scope on CI_ESCALATED (if degradation is systemic, not zone-local).
- CI_ROUTING_TAPER_LIFTED must match zone_ids[] from original taper.

**Rationale:** A CSP performing poorly in one zone but well in others should not lose allocation everywhere. Zone-scoped taper preserves customer experience in healthy zones.

### 4.5 Voluntary Exit During Intervention

If a CSP initiates voluntary exit (B1) while CI intervention is active:
- Exit supersedes CI. CI terminates immediately.
- CI state -> CI_TERMINATED_BY_EXIT. Emit CI_TERMINATED_BY_EXIT event.
- **CI_TERMINATED_BY_EXIT is terminal for the current CI instance and counts as neither recovery nor relapse.** Re-entry and historical analytics must not treat it as either outcome. It is a clean termination by external cause.
- No clawback of CI support (interventions already executed are sunk cost).
- No forced continuation of CI because intervention is "in progress."
- Exit OS proceeds through normal B1 path from current CSP state.

**Deterministic unwind:**
- Active CI taper -> lifted immediately on exit trigger.
- Active CI support disbursements -> stop. No future disbursements.
- CI records archived. Available for re-entry eligibility check.

**Rationale:** Exit is a CSP right (P10). CI cannot hold a CSP against their will. The system respects the exit decision and unwinds cleanly.

### 4.6 Bounded Rehabilitation

P_CI_MAX_RELAPSES = 2 (hard cap). After second relapse:
- CI emits CI_EXIT_RECOMMENDED. Intervention is exhausted.
- Enforcement OS proceeds to PRE_EXIT.
- No third attempt. No exception. No override.

**Relapse definition:** CSP completes a CI cycle (metrics recover) -> intervention lifted -> metrics degrade again within P_CI_RELAPSE_MEMORY_WINDOW -> relapse counted.

**Memory window:** P_CI_RELAPSE_MEMORY_WINDOW — how far back to count relapses. After memory window expires without relapse, counter resets. CSP gets clean slate for future degradation.

---

## §5 Parameters & Thresholds (SPR-Registered)

All parameters must be registered in SPR before backend service build begins. No parameter is hardcoded.

| Parameter ID | Name | Description | Tier | Default |
|---|---|---|---|---|
| **P101** | at_risk_trigger_cycles | Consecutive AT_RISK cycles before Enforcement OS emits CAPABILITY_RESET_TRIGGERED | Calibration | 2 |
| **P102** | routing_exposure_cap_ratio | Maximum ratio of normal routing exposure permitted during INTERVENTION_ACTIVE. Zone-scoped by default. Applies to new connection assignments only — existing active connection base is unaffected. Example: 0.30 = 30% of normal new assignment rate. | Calibration | 0.30 |
| **P103** | financial_support_cap_ratio | Maximum financial support as ratio of compliant bonus ceiling. financial_support <= P103 x compliant_bonus_ceiling | Calibration | 0.6 |
| **P104** | financial_support_max_ratio | Maximum allowed value of P103 — hard ceiling on financial support cap | Constitutional | 0.7 |
| **P105** | intervention_window_cycles | Number of Quality OS evaluation cycles in the standard intervention window | Calibration | 3 |
| **P106** | recovery_compliant_cycles | Consecutive COMPLIANT cycles required before RECOVERY_CONFIRMED | Calibration | 2 |
| **P108** | relapse_detection_cycles | Number of cycles after RECOVERY_CONFIRMED within which a new NON_COMPLIANT triggers fast-track | Calibration | 3 |
| **P109** | fast_track_window_cycles | Shortened intervention window for relapse cases | Calibration | 1 |
| **P188** | max_intervention_duration_cycles | Absolute maximum number of Quality OS evaluation cycles from INTERVENTION_ACTIVE entry. Does NOT reset on compliant cycles. When `intervention_duration > P188`, CI_EXIT_RECOMMENDED is emitted with `exit_reason = INTERVENTION_DURATION_EXCEEDED`. | Calibration | 12 |
| **P189** | at_risk_persistence_threshold | Number of consecutive QUAL_STATE_AT_RISK cycles during INTERVENTION_ACTIVE before CI_EXIT_RECOMMENDED is emitted with `exit_reason = AT_RISK_PERSISTENCE_EXCEEDED`. Reset to 0 on any QUAL_STATE_COMPLIANT cycle. | Calibration | 6 |
| **P_CI_MAX_RELAPSES** | max_relapses | Maximum relapse count before CI_EXIT_RECOMMENDED | Calibration | 2 |
| **P_CI_RELAPSE_MEMORY_WINDOW** | relapse_memory_window | Time window for counting relapses. After expiry, counter resets. | Calibration | TBD |

**Relationship constraints:**
- P188 ≥ 2 × P106. A CSP must have at least P106 cycles to achieve recovery before the absolute timer can fire. At defaults: P188 = 12 ≥ 2 × 2 = 4. ✓
- P189 should be ≥ P105 to give the CSP a full standard window of AT_RISK before exit is triggered.
- P103 is operator-configurable within [0, P104]. P104 is Constitutional-tier — it cannot be changed without OS amendment. This two-tier structure ensures the incentive integrity constraint (financial support always below compliant bonus) is enforced architecturally, not by convention.

**Amendment note (v1.2):** P107 (extension_window_cycles) removed. This parameter governed the PROLONGED_INTERVENTION extension mechanism which no longer exists in the 4-state model. P188 and P189 replace its function with absolute-duration and AT_RISK-persistence exit conditions respectively.

---

## §6 Wave Assignment & Dependencies

### 6.1 Wave Assignment

**Wave 3.** This OS depends on Enforcement OS, Quality OS, Compensation OS, D&A OS, and Exit OS — all Wave 1/2 locked OSes. Payment OS is not a direct dependency — CI OS interacts only with Compensation OS; Payment OS is downstream of Compensation OS. Not on the critical path — only blocks its own backend service (B5). The economic spine can be built while this OS is in consultant review.

### 6.2 Upstream Dependencies

| Dependency | What this OS needs from it |
|---|---|
| **Enforcement OS v1.5** | CAPABILITY_RESET_TRIGGERED event — authoritative trigger. CI OS emits CI_RECOVERY_CONFIRMED -> Enforcement OS consumes and emits RESET_CLEARED. CI OS does not emit RESET_CLEARED directly. |
| **Quality OS v1.8** | QUAL_STATE_AT_RISK, QUAL_STATE_NON_COMPLIANT, QUAL_STATE_COMPLIANT — consumed to interpret recovery progress. Quality OS measures independently. CI OS does not register criteria with or modify Quality OS. |
| **Compensation OS v1.7** | Special disbursement creation — CI OS governs eligibility and cap, emits approval signal, Compensation OS creates the disbursement record. |
| **D&A OS v1.2** | Routing taper — CI OS emits CI_ROUTING_TAPER_ACTIVE / CI_ROUTING_TAPER_LIFTED (zone-scoped). D&A OS consumes and applies taper to routing exposure. CI OS does not write D&A state directly. |
| **Exit OS v1.6** | CI_EXIT_RECOMMENDED consumed by Exit OS — initiates exit lifecycle. CI OS does not interact with Exit OS beyond this signal. Voluntary exit triggers CI_TERMINATED_BY_EXIT. |

### 6.3 Downstream Consumers

| Consumer | What it receives |
|---|---|
| **Enforcement OS v1.5** | CI_RECOVERY_CONFIRMED — Enforcement OS consumes and emits RESET_CLEARED to close capability reset posture |
| **D&A OS v1.2** | CI_ROUTING_TAPER_ACTIVE (zone-scoped), CI_ROUTING_TAPER_LIFTED — routing exposure governance during intervention |
| **Exit OS v1.6** | CI_EXIT_RECOMMENDED — initiates exit lifecycle |
| **Compensation OS v1.7** | CI_SUPPORT_DISBURSEMENT_APPROVED — triggers special disbursement record. CI_TERMINATED_BY_EXIT — stop disbursements. |
| **RMS** | All CI OS events — CSP capability recovery visibility |

### 6.4 Non-Dependencies (explicit)

- CI OS does NOT depend on Connection Lifecycle OS — connections continue to operate independently during CSP intervention
- CI OS does NOT depend on Asset Custody OS — device custody is unaffected by capability intervention
- CI OS does NOT depend on Visibility OS directly — Visibility OS governs what is shown; CI OS emits facts

---

## §7 Interface Contract

### 7.1 Inbound Events

| Event | Source | Purpose |
|---|---|---|
| `CAPABILITY_RESET_TRIGGERED` | Enforcement OS | Authoritative trigger. Starts CI OS lifecycle. |
| `QUAL_STATE_COMPLIANT` | Quality OS | Recovery signal. Consumed to count consecutive compliant cycles. |
| `QUAL_STATE_AT_RISK` | Quality OS | Persistence signal. Consumed during INTERVENTION_ACTIVE to determine AT_RISK persistence vs recovery. |
| `QUAL_STATE_NON_COMPLIANT` | Quality OS | Failure signal. Consumed during intervention — triggers immediate CI_EXIT_RECOMMENDED. |
| `EXIT_INITIATED` | Exit OS | Voluntary exit trigger. Received while INTERVENTION_ACTIVE. Triggers T7 → CI_TERMINATED_BY_EXIT immediately. Constitutional (P10) — no blocking guards. |

### 7.2 Outbound Events

All outbound events are canonical Facts emitted to the event bus. New events to be registered in ESR v2.5.

| Event | Consumer | Trigger | Key Payload Fields |
|---|---|---|---|
| `CI_INTERVENTION_PLAN_ASSIGNED` | RMS, Ops | INTERVENTION_ACTIVE state entered | intervention_id, csp_id, intervention_types[], financial_support_amount, financial_support_cap, support_eligibility_reason. partition_key = csp_id |
| `CI_ROUTING_TAPER_ACTIVE` | D&A OS | INTERVENTION_ACTIVE state entered | intervention_id, csp_id, routing_exposure_cap_ratio, scope_type, zone_ids[], effective_at. Note: taper applies to new connection assignments only — existing active connection base is unaffected. partition_key = csp_id |
| `CI_ROUTING_TAPER_LIFTED` | D&A OS | RECOVERY_CONFIRMED state entered | intervention_id, csp_id, zone_ids[], lifted_at. partition_key = csp_id |
| `CI_SUPPORT_DISBURSEMENT_APPROVED` | Compensation OS | Financial support approved during INTERVENTION_ACTIVE | intervention_id, csp_id, support_amount, support_type, approved_at. partition_key = csp_id |
| `CI_RECOVERY_CONFIRMED` | Enforcement OS, RMS | RECOVERY_CONFIRMED state entered. Enforcement OS consumes and emits RESET_CLEARED — CI OS does not emit RESET_CLEARED directly. | intervention_id, csp_id, consecutive_compliant_cycles, recovery_confirmed_at. partition_key = csp_id |
| `CI_EXIT_RECOMMENDED` | Exit OS | CI_EXIT_RECOMMENDED state entered | csp_id, intervention_id, exit_reason, intervention_duration_cycles, final_quality_state, recommended_at. partition_key = csp_id |
| `CI_TERMINATED_BY_EXIT` | Exit OS (primary), Enforcement OS (cleanup), Compensation OS (cleanup) | CI intervention terminated because CSP initiated exit | csp_id, ci_intervention_id, termination_reason=VOLUNTARY_EXIT, active_taper_zones (if any), support_disbursed_to_date. partition_key = csp_id |

**CI_TERMINATED_BY_EXIT consumer roles (resolved v1.2):**
Exit OS is the primary consumer (lifecycle owner). Enforcement OS and Compensation OS consume for side-effect cleanup only (posture closure, disbursement termination).

**Amendment note (v1.2):** CI_INTERVENTION_EXTENDED removed from outbound events — no anchor state in 4-state model. Deregistered from ESR (see OI-CI-05). CI_RESET_STARTED removed from outbound events — CI_INTERVENTION_PLAN_ASSIGNED is the single INTERVENTION_ACTIVE entry event. Any downstream system that consumed CI_RESET_STARTED must redirect to CI_INTERVENTION_PLAN_ASSIGNED. Deregistered from ESR (see OI-CI-05).

**Entity scope:** All CI OS events use entity_scope = csp. partition_key = csp_id. All intervention events are scoped to the CSP, not to individual connections.

### 7.3 Intervention Type Assignment Rules (OS Invariant)

Intervention types are assigned deterministically based on trigger_reason from CAPABILITY_RESET_TRIGGERED. No human assignment discretion.

| trigger_reason | Allowed intervention types |
|---|---|
| INSTALLATION_DEFECT_PATTERN | TECHNICAL_TRAINING, SUPERVISED_RECOVERY |
| SERVICE_RESOLUTION_PATTERN | DIAGNOSTIC_HELP, SUPERVISED_RECOVERY |
| INFRASTRUCTURE_FAILURE_PATTERN | INFRASTRUCTURE_SUPPORT, DIAGNOSTIC_HELP |
| MULTIPLE_DOMAIN_FAILURE | All types allowed |
| AT_RISK_PERSISTENT (no specific domain) | DIAGNOSTIC_HELP, TECHNICAL_TRAINING, SUPERVISED_RECOVERY, ROUTING_TAPER |

**Financial support eligibility:** Allowed only when one of {TECHNICAL_TRAINING, DIAGNOSTIC_HELP, INFRASTRUCTURE_SUPPORT} is an active intervention type AND intervention plan is INTERVENTION_ACTIVE. Financial support is not unconditional relief — it is linked to an approved intervention type.

### 7.4 Financial Support Cap Rule (OS Invariant)

```
financial_support_amount <= P103 x compliant_bonus_ceiling
                         <= P104 x compliant_bonus_ceiling (hard ceiling)
```

Where compliant_bonus_ceiling is the maximum bonus a fully compliant CSP of equivalent stock size can earn in the same period. This value is read from Compensation OS at intervention plan assignment time and locked for the duration of the intervention.

**Additional cap:** support_total <= compliant_bonus_earnable_during_intervention_window. A CSP may not receive more total support than they could realistically earn as a compliant CSP during the same window duration.

**Rationale:** Recovery support must always be less profitable than genuine compliance. If intervention support approached or exceeded compliant earnings, underperformance would become financially rational.

### 7.5 Recurrence Rule (OS Invariant)

```
If RECOVERY_CONFIRMED and then NON_COMPLIANT within P108 cycles:
  -> CI OS creates a new fast-track INTERVENTION_ACTIVE record
  -> intervention_window = P109 (shortened)
  -> is_relapse = true
  -> relapse_count incremented

If relapse_count >= P_CI_MAX_RELAPSES:
  -> CI_EXIT_RECOMMENDED immediately
  -> exit_reason = REPEATED_RELAPSE
  -> No new intervention record. Intervention is exhausted.

After P_CI_RELAPSE_MEMORY_WINDOW expires without relapse:
  -> relapse_count resets. CSP gets clean slate.
```

**Rationale:** Without recurrence detection, a CSP can oscillate between recovery and deterioration indefinitely, satisfying the two-cycle COMPLIANT rule without genuine improvement. The recurrence rule closes this gaming vector. Bounded rehabilitation ensures the system does not invest indefinitely in CSPs who cannot sustain recovery.

### 7.6 Cross-OS Invariant (bilateral with Enforcement OS)

**P101 <= E02:** CI intervention threshold (P101) must be set at or below the Enforcement exit trigger threshold (E02). This ensures CI always fires before exit is possible. This constraint exists in both CI OS and Enforcement OS. Neither OS may independently change their threshold without verifying the bilateral constraint holds.

---

## §8 Invariants

| ID | Invariant | Rationale |
|---|---|---|
| **INV-CI-01** | Capability intervention is triggered only by CAPABILITY_RESET_TRIGGERED from Enforcement OS. No other event, no human action, no Quality OS signal directly triggers CI OS. | Architectural separation — Quality OS measures, Enforcement OS decides, CI OS governs recovery. Collapsing these creates ambiguity and gaming vectors. |
| **INV-CI-02** | Capability intervention cannot increase routing exposure above pre-reset baseline. Routing taper (P102) may only reduce or restore to pre-reset level — never increase beyond it. Routing taper applies to new connection assignments only. The existing active connection base is never reduced by capability intervention. Taper is zone-scoped by default. | P5 (Quality-Gated Growth) — routing exposure growth requires sustained compliant performance, not intervention participation. Existing connections must not be disrupted by CSP-level governance actions. |
| **INV-CI-03** | financial_support_amount must always be strictly less than compliant_bonus_ceiling for equivalent stock. The hard ceiling is P104 x compliant_bonus_ceiling. | E2 (Incentive Integrity) — underperformance must never be more profitable than compliance. |
| **INV-CI-04** | Capability Intervention OS cannot override Enforcement OS posture. RESET_CLEARED is emitted only on RECOVERY_CONFIRMED — it does not cancel other enforcement consequences. | Enforcement OS owns posture. CI OS governs the recovery lifecycle only. |
| **INV-CI-05** | Capability Intervention OS cannot directly exit a CSP. CI_EXIT_RECOMMENDED is emitted to Exit OS. Exit OS owns the termination lifecycle entirely. | P10 (Exit Easier Than Violation) — dignified exit requires Exit OS governance, not a unilateral CI OS action. |
| **INV-CI-06** | Ops may execute support actions (deliver training, assist with diagnostics, arrange infrastructure help). Ops may not trigger state transitions. All state transitions are system-triggered by inbound events or timer expiry. | Pattern-Based Enforcement (P6) — human discretion in state transitions creates inconsistency and challenge risk. |
| **INV-CI-07** | Intervention is time-bounded by absolute duration. No intervention may run indefinitely. P188 is an absolute timer started at INTERVENTION_ACTIVE entry. It does not reset on compliant cycles. When `intervention_duration > P188`, CI_EXIT_RECOMMENDED is emitted regardless of current quality state. This replaces the prior single-extension window model (PROLONGED_INTERVENTION / P107) which is removed in v1.2. | Prevents indefinite intervention. A bounded absolute window is essential for incentive integrity — an unbounded window makes exit avoidable. The absolute-duration model provides harder guarantees and simpler auditability than the prior extension model. |
| **INV-CI-08** | Rehabilitation is bounded. CI does not offer infinite chances. After P_CI_MAX_RELAPSES, CI_EXIT_RECOMMENDED is emitted. The system does not invest further in a CSP who has demonstrated inability to sustain recovery. This is not punishment — it is resource allocation. | BDN-CI-02. "The system invests in recovery, not in permanent life support." Also prevents financial support from becoming a subsidy for sustained underperformance. |
| **INV-CI-09** | Voluntary exit terminates CI immediately. No CI mechanism may prevent, delay, or complicate a CSP's exit. CI is an offer of help, not a constraint on freedom. This is Constitutional (P10). | Exit is a CSP right. The system respects the exit decision and unwinds cleanly. |
| **INV-CI-10** | A CSP who relapses to NON_COMPLIANT within P108 cycles of RECOVERY_CONFIRMED is fast-tracked through a shortened intervention window (P109). Relapse count tracked against P_CI_MAX_RELAPSES. | Prevents oscillation gaming — a CSP cannot cycle through intervention and recovery indefinitely without genuine improvement. |
| **INV-CI-11** | CI_RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED, and CI_TERMINATED_BY_EXIT are mutually exclusive terminal outcomes for a single intervention record. A closed intervention record is never reopened. Relapse after RECOVERY_CONFIRMED creates a new intervention record — the closed record is not altered. | Governance integrity — immutable records are essential for replay integrity and audit. |
| **INV-CI-12** | All CI OS outbound events use entity_scope = csp and partition_key = csp_id. Intervention is CSP-level governance, not connection-level. | Connections continue to operate independently during CSP intervention. The intervention record is on the CSP, not on individual connections. |
| **INV-CI-13** | Every intervention record must terminate with exactly one terminal event — either `CI_RECOVERY_CONFIRMED`, `CI_EXIT_RECOMMENDED`, or `CI_TERMINATED_BY_EXIT`. No intervention record may remain open indefinitely. P188 (absolute maximum duration) ensures all records reach a terminal state within a bounded number of evaluation cycles. | Prevents dangling intervention records that cannot be replayed or audited. An open record with no terminal outcome is a governance failure. |

---

## §9 Trade-offs

### 9.1 Immediate vs Sustained Trigger

**Decision:** Two-stage trigger (AT_RISK for N cycles OR NON_COMPLIANT) rather than immediate trigger on AT_RISK.

**Trade-off accepted:** A CSP who deteriorates quickly (AT_RISK -> NON_COMPLIANT in one cycle) enters intervention faster than one who lingers in AT_RISK. This asymmetry is intentional — NON_COMPLIANT is a more severe signal and warrants immediate response.

**Rationale:** Immediate trigger on AT_RISK would create noise — temporary dips from outages, single bad weeks, or measurement cycle artefacts would initiate intervention unnecessarily. The two-stage logic distinguishes sustained patterns from noise.

### 9.2 Absolute Duration Cap and AT_RISK Persistence Threshold

**Decision (v1.2):** Replace single window extension (PROLONGED_INTERVENTION / P107) with two independent absolute exit conditions: P188 (absolute duration timer, does not reset on compliant cycles) and P189 (consecutive AT_RISK cycles counter, resets on compliant cycles). No extension mechanism exists.

**Trade-off accepted:** A CSP who is genuinely improving but slowly may be recommended for exit when P188 fires even if recent cycles show COMPLIANT behaviour. P188 does not reset on compliant cycles — a long intervention record incurs an absolute time cost regardless of quality trajectory.

**Rationale:** The prior extension model (PROLONGED_INTERVENTION) created a single ambiguous boundary: the system had to decide whether to extend, and the extension state added complexity and a second non-terminal state that complicated auditability. The absolute duration model provides harder guarantees — every intervention has a maximum duration (P188 cycles) that cannot be avoided regardless of quality signal sequencing. P189 adds an independent exit path for sustained AT_RISK without recovery, separate from the absolute timer. Both are Calibration-tier — the thresholds can be adjusted if defaults create false positives in practice. The P188 ≥ 2 × P106 constraint ensures a CSP always has sufficient time to demonstrate P106 consecutive compliant cycles before the absolute timer can fire.

### 9.3 Financial Support Cap Below Compliant Bonus

**Decision:** financial_support <= 60% of compliant bonus ceiling (P103 = 0.6, hard ceiling P104 = 0.7).

**Trade-off accepted:** A CSP in genuine financial difficulty during recovery may receive less support than needed for full recovery.

**Rationale:** The incentive structure must remain intact. If recovery support approached compliant earnings, the marginal value of compliance would collapse. The 60% cap preserves meaningful economic distance between compliant and recovering states.

### 9.4 Recurrence Fast-Track

**Decision:** Relapse within P108 cycles triggers shortened intervention (P109 = 1 cycle), with hard cap at P_CI_MAX_RELAPSES (2). After second relapse, immediate CI_EXIT_RECOMMENDED. After P_CI_RELAPSE_MEMORY_WINDOW expires, counter resets.

**Trade-off accepted:** A CSP who genuinely recovered but suffered an unavoidable second deterioration within the recurrence window may be fast-tracked unfairly.

**Rationale:** Without recurrence detection, oscillation gaming is possible. The recurrence window (P108 = 3 cycles) is calibration-tier — it can be widened if the default creates false positives in practice. The memory window provides an eventual clean slate. The hard cap on relapses is non-negotiable for incentive integrity.

---

## §10 Structural Assumptions

| ID | Assumption | Risk if wrong | Mitigation |
|---|---|---|---|
| **SA-CI-01** | Enforcement OS v1.5 can emit CAPABILITY_RESET_TRIGGERED with trigger_reason and trigger_source_state as specified in §7.1 | If Enforcement OS cannot emit this event, CI OS never activates | Validate Enforcement OS v1.5 interface contract before build spec lock. May require Enforcement OS amendment note. |
| **SA-CI-02** | Quality OS v1.8 emits QUAL_STATE_COMPLIANT, QUAL_STATE_AT_RISK, QUAL_STATE_NON_COMPLIANT with csp_id and sla_domain consistently | If Quality OS signals are inconsistent or missing csp_id, recovery measurement breaks | Quality OS v1.8 already locked with COMPLAINT_RESOLUTION_SIGNAL integration. Signal reliability is established. |
| **SA-CI-03** | Compensation OS v1.7 can create a special disbursement record of type INTERVENTION_SUPPORT, distinct from normal bonus computation and carry-fee records. This type must be identifiable separately so it does not distort CSP earnings analytics. | If Compensation OS cannot model INTERVENTION_SUPPORT type, financial support cannot be implemented without distorting bonus measurement | Validate Compensation OS v1.7 §7 interface before build spec. May require minor Compensation OS amendment to add INTERVENTION_SUPPORT disbursement type. |
| **SA-CI-04** | D&A OS v1.2 can consume CI_ROUTING_TAPER_ACTIVE (zone-scoped) and apply routing_exposure_cap_ratio to new CSP connection assignment flow per zone | If D&A OS cannot honour the taper signal, routing reduction during intervention cannot be enforced | Validate D&A OS v1.3 amendment before build spec. Routing taper is the most critical operational constraint during intervention. |
| **SA-CI-05** | compliant_bonus_ceiling is a readable value from Compensation OS at intervention plan assignment time | If this value is not accessible, the financial support cap cannot be computed | Compensation OS v1.7 governs bonus entitlement — the ceiling should be derivable from SPR parameters. Confirm with SD2 before build spec. |

---

## §11 Feedback Loops

### 11.1 Primary Recovery Loop

```
Quality OS detects pattern deterioration
-> Enforcement OS evaluates trigger rule -> CAPABILITY_RESET_TRIGGERED
-> CI OS: INTERVENTION_ACTIVE (entered on CAPABILITY_RESET_TRIGGERED)
-> Quality OS measures CSP during intervention window
-> QUAL_STATE_COMPLIANT x 2 consecutive cycles -> RECOVERY_CONFIRMED
-> CI_RECOVERY_CONFIRMED -> Enforcement OS emits RESET_CLEARED -> closes capability reset posture
-> CI_ROUTING_TAPER_LIFTED -> D&A OS restores normal routing exposure (zone-scoped)
-> CSP re-enters normal Quality OS measurement cycle
-> Normal incentive structure resumes
```

**What this loop enables:** CSPs have a deterministic path back to normal standing. Improvement is possible and measurable. The system is not purely punitive.

### 11.2 Incentive Integrity Loop

```
CSP in INTERVENTION_ACTIVE
-> Financial support = P103 x compliant_bonus_ceiling (e.g., Rs.40-60 if compliant earns Rs.100)
-> Routing taper = P102% of normal (e.g., 30% of normal exposure), zone-scoped
-> Recovery earnings < compliant earnings at all times
-> Genuine compliance is always more profitable than sustained recovery
-> CSP has economic incentive to recover, not to remain in intervention
```

**What this loop enables:** The financial structure of intervention makes compliance economically preferable. Recovery support is real but insufficient as a substitute for compliant earnings.

### 11.3 Recurrence Detection Loop

```
RECOVERY_CONFIRMED [record closed]
-> CI OS records recovery_confirmed_at
-> Quality OS continues normal measurement
-> QUAL_STATE_NON_COMPLIANT within P108 cycles
   -> Enforcement OS emits new CAPABILITY_RESET_TRIGGERED (is_relapse = true)
   -> CI OS creates new fast-track INTERVENTION_ACTIVE record (prior record unchanged)
-> Shortened intervention window P109
-> If relapse_count >= P_CI_MAX_RELAPSES -> immediate CI_EXIT_RECOMMENDED
-> Exit OS initiates exit lifecycle
```

**What this loop enables:** Oscillation gaming is closed. A CSP cannot cycle through intervention and recovery indefinitely by satisfying the minimum recovery criteria and then immediately deteriorating again. Bounded rehabilitation ensures the system's recovery investment is finite.

### 11.4 Adversarial Test — P188 vs RECOVERY_CONFIRMED Simultaneous Trigger

**Setup:** CSP in INTERVENTION_ACTIVE. `consecutive_compliant_cycles = P106 - 1`. `intervention_duration = P188 - 1`. Next QUAL_STATE_COMPLIANT arrives, incrementing both counters past their thresholds simultaneously (`consecutive_compliant_cycles` reaches P106; `intervention_duration` reaches P188).

**Assert:** CI_RECOVERY_CONFIRMED emitted.
**Assert:** CI_EXIT_RECOMMENDED NOT emitted.
**Assert:** Intervention record closed with terminal outcome = RECOVERY_CONFIRMED, not EXIT_RECOMMENDED.

**Rationale:** Verifies the P188 vs RECOVERY_CONFIRMED priority rule — successful recovery achieved within the allowed window beats the absolute duration safety-net. Only one terminal event may emit.

---

## §12 Failure Modes & Rollback

### 12.1 CAPABILITY_RESET_TRIGGERED Without Active Record

**Mode:** CAPABILITY_RESET_TRIGGERED received for a csp_id that already has an active CI OS record.

**Response:** Log as DUPLICATE_TRIGGER with both event_ids. Do not create a second intervention record. The existing record continues. If trigger_source_state = NON_COMPLIANT and existing record is in AT_RISK_PERSISTENT path, escalate existing record to NON_COMPLIANT track without resetting window.

### 12.2 Quality OS Signal Gap

**Mode:** CI OS is in INTERVENTION_ACTIVE state but Quality OS signals stop arriving for a csp_id (service disruption, telemetry failure).

**Response:** P188 (max_intervention_duration_cycles) advances only on QUAL_ event receipt — it is a cycle counter, not a wall-clock timer. During a signal gap, P188 does not advance. Signal gaps are treated as telemetry or infrastructure incidents; ops alerting is the governance mechanism. No separate grace rule, no reset, no wall-clock fallback timer. When signals resume, P188 evaluation continues from where it left off. Ops notified of signal gap via system alert (LOG_QUALITY_SIGNAL_GAP).

### 12.3 Compensation OS Unavailable for Disbursement

**Mode:** CI_SUPPORT_DISBURSEMENT_APPROVED emitted but Compensation OS is unavailable to process it.

**Response:** Event queued in dead letter queue. Retry on Compensation OS recovery. Intervention continues regardless — disbursement failure does not pause the intervention lifecycle. CSP notified of disbursement delay.

### 12.4 Rollback

Terminal states (RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED, CI_TERMINATED_BY_EXIT) cannot be rolled back. CI_RECOVERY_CONFIRMED has been emitted to Enforcement OS (which has emitted RESET_CLEARED); CI_EXIT_RECOMMENDED has been emitted to Exit OS; CI_TERMINATED_BY_EXIT has been consumed by Exit OS. All are canonical Facts — they cannot be retracted.

Non-terminal state rollback (INTERVENTION_ACTIVE -> no record): permitted only if CAPABILITY_RESET_TRIGGERED was emitted in error by Enforcement OS. Requires Enforcement OS amendment to emit a CAPABILITY_RESET_CANCELLED event. CI OS consumes CAPABILITY_RESET_CANCELLED and closes the record with outcome = CANCELLED. Not a state transition — a record cancellation.

---

## §13 Version History & Change Log

| Version | Date | Status | Changes |
|---|---|---|---|
| v0.1 | March 15, 2026 | SUPERSEDED | Initial OSTF draft. Full 13-section document. |
| v0.2 | March 15, 2026 | SUPERSEDED | Consultant round 1. Parameters renamed P101-P109. Event ownership corrected. Recurrence uses new records. INV-CI-13 added. |
| v0.3 | March 15, 2026 | SUPERSEDED | Consultant round 2. RECOVERY_MONITORING removed (5-state model). CI_EXIT_RECOMMENDED. intervention_id on all events. AT_RISK_PERSISTENT + DIAGNOSTIC_HELP. INV-CI-14 added. |
| v0.4 | March 15, 2026 | SUPERSEDED | Consultant round 3. routing_exposure_cap_ratio. TECHNICAL_TRAINING in AT_RISK_PERSISTENT. INTERVENTION_SUPPORT type. INV-CI-02 taper scope. SA-CI-03 clarified. |
| v0.5 | March 15, 2026 | SUPERSEDED | Consultant round 4. §2.1 terminal output corrected. Special recurrence rule moved from §4.3. INV-CI-13 cleaned. §6.1 Payment OS removed. INV-CI-14 reformatted. |
| v0.6 | March 15, 2026 | SUPERSEDED | Consultant round 5. State vs event naming. Special recurrence rule in §7.5. INV-CI-13 cleaned. Full version history. |
| v1.0 | March 15, 2026 | LOCKED | Final governance cleanup. Transition map RESET_CLEARED emitter corrected (CI OS -> Enforcement OS chain explicit). INV-CI-13 trailing text removed. Recurrence diagram shows new-record model explicitly. taper_cap_percentage -> routing_exposure_cap_ratio. |
| v1.1 | March 19, 2026 | LOCKED | Amendment: (1) Zone-scoped taper per BDN-CI-01 — scope_type + zone_ids[] on taper events, P102 zone-scoped by default. (2) Bounded rehabilitation per BDN-CI-02 — P_CI_MAX_RELAPSES=2, P_CI_RELAPSE_MEMORY_WINDOW, INV-CI-08 updated. (3) Voluntary exit supersedes CI per BDN-CI-03 — CI_TERMINATED_BY_EXIT state and event, deterministic unwind, INV-CI-09 added. (4) P101<=E02 bilateral invariant confirmed. |
| v1.3 | March 23, 2026 | LOCKED | Amendment (Satyam, March 23, 2026): (1) EXIT_INITIATED added to §7.1 inbound events — voluntary exit trigger from Exit OS. Triggers T7 → CI_TERMINATED_BY_EXIT immediately. Constitutional (P10). Closes OI-CI-SPEC-01 in CIS build spec. (2) §12.2 rewritten — P188 cycle-counter semantics clarified. Signal gaps do not advance P188 (cycle counter advances on QUAL_ receipt only). Ops alerting is the gap-governance mechanism. No wall-clock fallback. Option A confirmed. Closes OI-CI-SPEC-03 in CIS build spec. |
| v1.2 | March 23, 2026 | LOCKED | Architectural upgrade: 6-state window model → 4-state absolute-duration model. Changes: (1) CAPABILITY_RESET state removed — merged into INTERVENTION_ACTIVE entry (§4.1, §4.2, §4.3, §11.1, §12.4). (2) PROLONGED_INTERVENTION state removed — P188/P189 replace its function (§4.1, §4.2, §4.3, §9.2). (3) CAPABILITY_RESET→INTERVENTION_ACTIVE transition removed — entry to INTERVENTION_ACTIVE is now direct on CAPABILITY_RESET_TRIGGERED (§4.2, §4.3). (4) INTERVENTION_ACTIVE→PROLONGED_INTERVENTION transition removed (§4.2, §4.3). (5) PROLONGED_INTERVENTION→CI_EXIT_RECOMMENDED transition removed (§4.2, §4.3). (6) P107 (extension_window_cycles) removed from §5 parameter table. (7) INV-CI-07 replaced — now governs absolute duration via P188, replaces prior extension-window invariant (§8). (8) CI_INTERVENTION_EXTENDED event removed from §7.2 outbound events and deregistered from ESR (OI-CI-05 updated). (9) P188 (max_intervention_duration_cycles, default=12, constraint P188≥2×P106) added to §5. (10) P189 (at_risk_persistence_threshold, default=6) added to §5. (11) T4/T5 simultaneous evaluation rule added to §4.3. (12) NON_COMPLIANT immediate exit semantics added to §4.3. (13) State table replaced with 4-state table in §4.1. (14) INV-CI-07 replaced with absolute-duration invariant in §8. (15) CI_TERMINATED_BY_EXIT consumer list resolved with rationale in §7.2. (16) CI_ROUTING_TAPER_ACTIVE trigger updated from CAPABILITY_RESET state to INTERVENTION_ACTIVE state in §7.2. (17) CI_RESET_STARTED removed from §7.2 outbound events entirely — superseded by item (27). (18) INV-CI-02 updated — CAPABILITY_RESET state reference removed, INTERVENTION_ACTIVE only (§8). (19) INV-CI-13 updated — P107/extension reference replaced with P188 (§8). (20) §9.2 updated to reflect absolute-duration trade-off. (21) OI-CI-05 updated — CI_INTERVENTION_EXTENDED removed from ESR scope. (22) OI-CI-06 updated — P188 and P189 added to SPR scope, P107 removed. (23) OI-CI-08 resolved — P188 vs RECOVERY_CONFIRMED priority: RECOVERY_CONFIRMED wins (Satyam, March 23, 2026). (24) P188 vs RECOVERY_CONFIRMED priority rule added to §4.3. (25) Terminal event precedence ordering (5-level) added to §4.3. (26) Adversarial test §11.4 added — simultaneous P188 and RECOVERY_CONFIRMED trigger, asserts RECOVERY_CONFIRMED wins. (27) CI_RESET_STARTED removed from §7.2 outbound events and deregistered from ESR — CI_INTERVENTION_PLAN_ASSIGNED is the single INTERVENTION_ACTIVE entry event; prior consumers redirected. (28) Terminal event precedence rewritten in §4.3 — NON_COMPLIANT bypass stated separately; 3-level precedence for COMPLIANT/AT_RISK cycles only. (29) CI_TERMINATED_BY_EXIT consumer roles clarified in §7.2 — Exit OS primary (lifecycle owner); Enforcement OS and Compensation OS for side-effect cleanup only. |

### Open Items

| OI | Description | Blocking? | Owner |
|---|---|---|---|
| OI-CI-01 | Enforcement OS v1.5 interface — validate CAPABILITY_RESET_TRIGGERED can be emitted with trigger_reason and trigger_source_state as specified. May require Enforcement OS amendment note. | Yes — blocks lock | SD2 + Enforcement OS owner |
| OI-CI-02 | Compensation OS v1.7 — validate special disbursement record type exists or can be added via amendment. | Yes — blocks lock | SD2 + Compensation OS owner |
| OI-CI-03 | D&A OS v1.3 amendment — validate CI_ROUTING_TAPER_ACTIVE consumed (zone-scoped) and routing_exposure_cap_ratio applied. | Yes — blocks lock | SD2 |
| OI-CI-04 | compliant_bonus_ceiling readability — confirm derivable from Compensation OS. | Yes — blocks lock | SD2 |
| OI-CI-05 | ESR registration — register all CI OS canonical events. CI_INTERVENTION_EXTENDED removed (deregistered — no anchor state in 4-state model). CI_RESET_STARTED removed (deregistered — CI_INTERVENTION_PLAN_ASSIGNED is the single INTERVENTION_ACTIVE entry event; any prior consumers must redirect). CI_TERMINATED_BY_EXIT confirmed registered. Emitter = CIS. All partition_key = csp_id. | Yes — blocks lock | ESR owner + SD2 |
| OI-CI-06 | SPR registration — P101 through P106, P108, P109 (P107 removed in v1.2), plus P_CI_MAX_RELAPSES, P_CI_RELAPSE_MEMORY_WINDOW, P188, and P189 must be registered before build spec. | Yes — blocks build spec | SD2 |
| OI-CI-07 | Enforcement OS amendment — CAPABILITY_RESET_TRIGGERED is a new canonical event. Must be added to Enforcement OS v1.5 interface contract. | Yes — blocks lock | SD2 + Enforcement OS owner |
| OI-CI-08 | P188 vs RECOVERY_CONFIRMED priority — RESOLVED (Satyam, March 23, 2026). RECOVERY_CONFIRMED wins. When QUAL_STATE_COMPLIANT causes consecutive_compliant_cycles >= P106 in the same handler invocation where intervention_duration >= P188 also becomes true, RECOVERY_CONFIRMED takes priority. CI_RECOVERY_CONFIRMED emitted; CI_EXIT_RECOMMENDED not emitted. P188 prevents indefinite intervention, not successful recovery achieved within the allowed window. Rule added to §4.3. Adversarial test added to §11.4. | CLOSED | Satyam + SD2 |

---

## Residue Check — v1.2 Amendment (§2.4)

The following strings were searched across the full document before finalising this draft. Each occurrence is accounted for below.

**`PROLONGED_INTERVENTION`**
- §4.1 Amendment note: "PROLONGED_INTERVENTION state removed" — intentional documentation of removal. ✓ Resolved.
- §5 Amendment note: "P107 … governed the PROLONGED_INTERVENTION extension mechanism" — intentional documentation of removal. ✓ Resolved.
- §7.2 Amendment note: "CI_INTERVENTION_EXTENDED … PROLONGED_INTERVENTION state entry … no longer exists" — intentional documentation of removal. ✓ Resolved.
- §8 INV-CI-07: "replaces the prior single-extension window model (PROLONGED_INTERVENTION / P107)" — intentional historical reference in replacement invariant. ✓ Resolved.
- §9.2: "Replace single window extension (PROLONGED_INTERVENTION / P107)" — intentional historical reference in trade-off rationale. ✓ Resolved.
- §13 v1.2 change log: multiple references documenting removal. ✓ Resolved.
- **Zero unresolved hits.**

**`CAPABILITY_RESET` (as a state name — not as event CAPABILITY_RESET_TRIGGERED or CAPABILITY_RESET_CANCELLED)**
- §4.1 Amendment note: "CAPABILITY_RESET state removed" — intentional documentation of removal. ✓ Resolved.
- §4.2 Amendment note in transition map: "CAPABILITY_RESET_TRIGGERED received from Enforcement OS" — this is the event name (suffix _TRIGGERED), not the state name. ✓ Permitted.
- All remaining occurrences of "CAPABILITY_RESET" in the document are either the event CAPABILITY_RESET_TRIGGERED or the event CAPABILITY_RESET_CANCELLED (§12.4) — both are event names, not the state name. ✓ Permitted per §2.4 carve-out.
- §13 v1.2 change log: references to removal of state. ✓ Resolved.
- **Zero unresolved hits of CAPABILITY_RESET as a state name.**

**`P107`**
- §5 Amendment note: "P107 (extension_window_cycles) removed" — intentional documentation of removal. ✓ Resolved.
- §8 INV-CI-07: "PROLONGED_INTERVENTION / P107" — intentional historical reference in replacement invariant. ✓ Resolved.
- §9.2: "(PROLONGED_INTERVENTION / P107)" — intentional historical reference in trade-off rationale. ✓ Resolved.
- §13 v1.2 change log: "P107 removed". ✓ Resolved.
- **Zero unresolved hits.**

**`extension_count`**
- Not found anywhere in this document. ✓ Zero hits.

**`extension_window`**
- Not found anywhere in this document. ✓ Zero hits.

**`CI_INTERVENTION_EXTENDED`**
- §7.2 Amendment note: "CI_INTERVENTION_EXTENDED removed from outbound events … deregistered from ESR" — intentional documentation of removal. ✓ Resolved.
- OI-CI-05: "CI_INTERVENTION_EXTENDED removed (deregistered)" — intentional documentation of removal. ✓ Resolved.
- §13 v1.2 change log: "CI_INTERVENTION_EXTENDED event removed". ✓ Resolved.
- **Zero unresolved hits.**

**`window extended`**
- Not found anywhere in this document. ✓ Zero hits.

**Residue check result: PASS. Zero unresolved hits across all seven search strings.**

---

*Capability Intervention OS v1.3 — LOCKED — March 23, 2026 — Wiom Internal*
