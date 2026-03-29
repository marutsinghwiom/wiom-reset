# System Parameter Registry — Consolidated v1.17
## Wiom OS Universe — P1–P196 + RC-01–RC-07

**Status:** LOCKED
**Date:** March 23, 2026
**Total parameters:** P1–P196 (P169 unused, P107 retired) + RC-01–RC-07 = 203 IDs
**Supersedes:** SPR v1.16 (March 23, 2026)
**Amendment:** CI OS v1.1 → v1.2 architectural upgrade. P107 retired. P188/P189 semantics corrected (days → cycles). P188/P189 defaults set.

---

## Tier Distribution

| Tier | Definition | Change Process | Approx Count |
|---|---|---|---|
| Tier 1 — Constitutional | Define structural identity. Changes alter how the platform fundamentally operates. | Founder approval + OS amendment + minimum stability period. Emergency override NOT permitted. | ~15 |
| Tier 2 — Calibration | Tune system behavior within established structure. SLA thresholds, bonus rates, escalation windows. | OS owner review + SPR version update + forward-effective. Emergency override: one governance sign-off + 24hr ratification. | ~107 |
| Tier 3 — Operational | Execution mechanics. No impact on economic or governance outcomes. | Engineering owner + logged change. Emergency override: auto-expire 72hrs. | ~63 |

**Constitutional parameters (Tier 1) flagged explicitly throughout this document.**
**Two parameters are Constitutional by name: P15 (visibility delay) and P104 (CI financial support ceiling).**

---

## Binding Models

- **Batch-based OSes** (Quality, Compensation, Payment): bind to parameter version at cycle start. Version is fixed for the entire evaluation window or settlement batch.
- **Event-driven OSes** (Asset Custody, Enforcement, CLS): bind to the version effective at event timestamp (`effective_from ≤ event_timestamp`). Not "latest" — the version valid at the moment of the event.

---

## Architectural Constraints (SPR Guards)

### CONSTRAINT: P101 ≤ P06

**Source:** BDN-ENF-01
**Type:** Cross-OS architectural invariant (not tunable, not a parameter)
**Statement:** CI intervention must trigger at or before Enforcement RESTRICTED state. P101 (CI_AT_RISK_TRIGGER_CYCLES) must be ≤ P06 (EO_PATTERN_FREQ_THRESHOLD). This is structural, not parametric.
**Enforcement:** SPR change validation must reject any P101 or P06 change that violates this constraint.
**Registered in:** Enforcement OS, CI OS (as cross-OS invariant).

---

## §1 Quality OS v1.9 — P01–P05, P17–P18, P122–P131

*Govern SLA evaluation windows, domain thresholds, chronic monitoring periods, minimum sample requirements, telemetry coverage, and domain-specific measurement parameters.*

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P01 | `QO_EVALUATION_WINDOW_DAYS` | Quality OS | Rolling evaluation window (days) for SLA computation across all domains | Symbolic | Global | **Tier 1** | Batch: cycle start |
| P02 | `QO_SS_UPTIME_THRESHOLD` | Quality OS | Minimum uptime % for Service Stability domain COMPLIANT | Symbolic | Global | Tier 2 | Batch |
| P03 | `QO_SR_RESOLUTION_RATE` | Quality OS | Minimum resolution rate for Service Resolution domain COMPLIANT | Symbolic | Global | Tier 2 | Batch |
| P04 | `QO_IQ_INSTALL_SUCCESS_RATE` | Quality OS | Minimum installation success rate for Installation Quality domain COMPLIANT | Symbolic | Global | Tier 2 | Batch |
| P05 | `QO_SS_AT_RISK_THRESHOLD` | Quality OS | Uptime % below COMPLIANT but above NON_COMPLIANT — triggers AT_RISK for SS domain | Symbolic | Global | Tier 2 | Batch |
| P17_SS | `QO_CHRONIC_WINDOW_SS` | Quality OS | Chronic AT_RISK window — Service Stability domain. Must be > P01×2. | Symbolic | Global | Tier 2 | Batch |
| P17_SR | `QO_CHRONIC_WINDOW_SR` | Quality OS | Chronic AT_RISK window — Service Resolution domain | Symbolic | Global | Tier 2 | Batch |
| P17_IQ | `QO_CHRONIC_WINDOW_IQ` | Quality OS | Chronic AT_RISK window — Installation Quality domain | Symbolic | Global | Tier 2 | Batch |
| P18 | `QO_INSTALL_SAMPLE_MIN` | Quality OS | Minimum installation sample for quality evaluation to be statistically valid | Symbolic | Global | Tier 2 | Batch |
| P122 | `QU_TELEMETRY_MIN_COVERAGE` | Quality OS | Minimum telemetry coverage (%) within evaluation window. Below → INSUFFICIENT_DATA. | 80% | Global | Calibration | Batch: cycle start |
| P123 | `QU_MAX_CONTIGUOUS_GAP` | Quality OS | Maximum contiguous telemetry gap (hours) before measurement suspended for that window. | 2 hours | Global | Calibration | Event-driven |
| P124 | `QU_TELEMETRY_GAP_TOLERANCE` | Quality OS | Max telemetry gap occurrences (count in N cycles) before TELEMETRY_RELIABILITY_BREACH to Enforcement. Format: "3 in 6 cycles." | 3 in 6 cycles | Global | Calibration | Batch |
| P125 | `QU_IQ_ONTIME_RATE` | Quality OS | Minimum on-time installation rate for INSTALLATION_INTEGRITY domain COMPLIANT. | TBD | Global | Calibration | Batch |
| P126 | `QU_SS_SPEED_THRESHOLD` | Quality OS | Minimum speed threshold for SERVICE_STABILITY domain measurement. | TBD | Global | Calibration | Batch |
| P127 | `QU_SS_LATENCY_THRESHOLD` | Quality OS | Maximum latency threshold for SERVICE_STABILITY domain measurement. | TBD | Global | Calibration | Batch |
| P128 | `QU_SR_MAX_UNSERVICED` | Quality OS | Maximum unserviced complaint duration (hours) — worst-case ceiling for SERVICE_RESOLUTION domain. | TBD (e.g., 24 hrs) | Global | Calibration | Batch |
| P129 | `QU_SR_REPEAT_WINDOW` | Quality OS | Window (days) within which same-issue recurrence counts as repeat complaint for SERVICE_RESOLUTION. | TBD (e.g., 7 days) | Global | Calibration | Batch |
| P130 | `QU_CE_RATING_THRESHOLD` | Quality OS | Minimum average customer rating for COMPLAINT_EXPERIENCE domain COMPLIANT. | TBD | Global | Calibration | Batch |
| P131 | `QU_CE_COMPLAINT_RATIO` | Quality OS | Maximum CSP-attributed complaints per active connection per eval window for COMPLAINT_EXPERIENCE domain. | TBD | Global | Calibration | Batch |

---

## §2 Enforcement OS v1.6 — P06–P08, P15, P162–P163

*P15 is Constitutional-tier. Govern visibility delay, enforcement escalation windows, and FPV evidence/appeal windows.*

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P06 | `EO_PATTERN_FREQ_THRESHOLD` | Enforcement OS | Pattern frequency threshold for performance track escalation (consecutive NON_COMPLIANT windows for RESTRICTED → PRE_EXIT). Maps to E02/E03. | Symbolic | Global | Tier 2 | Event-driven |
| P07 | `EO_PATTERN_EVAL_WINDOW` | Enforcement OS | Rolling window (cycle count) for pattern evaluation — E02/E03 counter basis | Symbolic | Global | Tier 2 | Event-driven |
| P08 | `EO_FPV_INVESTIGATION_WINDOW_DAYS` | Enforcement OS | Maximum FPV investigation duration (days) before auto-suspension if E05=true. Maps to E04. | Symbolic | Global | Tier 2 | Event-driven |
| **P15** | `EO_VISIBILITY_DELAY_DAYS` | Enforcement OS | **CONSTITUTIONAL.** Delay (days) between QS state visibility and enforcement consequence (Visibility-Before-Consequence). FPV track bypasses P15. Emergency override NOT permitted. | Symbolic | Global | **Tier 1** | Event-driven: binds at event timestamp |
| P162 | `ENF_FPV_EVIDENCE_WINDOW` | Enforcement OS | Maximum time (hours) for FPV evidence collection before auto-resolution to NOT_CONFIRMED. Per EVS v1.0. | 48–72 hours | Global | Tier 3 | Event-driven |
| P163 | `ENF_FPV_APPEAL_WINDOW` | Enforcement OS | Maximum time (hours) for FPV appeal submission after NOT_CONFIRMED or CONFIRMED. One appeal only. | TBD | Global | Tier 3 | Event-driven |

---

## §3 Compensation OS v1.9 — P09–P14, P16, P16b–P16c

*Govern base payout, bonus evaluation window, bonus tier rates, carry fee rate, SBP width class, and retrieval cap.*

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P09 | `CO_BASE_PAYOUT_PER_RECHARGE` | Compensation OS | Base payout per valid 30-day ISP recharge event. Equal across all CSPs. No SLA dependency. Maps to C01. | ₹300 (Rate Card v1.0) | Global | **Tier 1** | Batch: settlement cycle start |
| P10 | `CO_BONUS_EVAL_WINDOW` | Compensation OS | Calendar period over which bonus is computed (monthly). Maps to C02. | Monthly (calendar month) | Global | **Tier 1** | Batch |
| P11 | `CO_BONUS_RATE_GOOD` | Compensation OS | Per-recharge bonus amount — Good tier. Maps to C03-GOOD. | Symbolic (Rate Card v1.0) | Global | **Tier 1** | Batch |
| P12 | `CO_BONUS_RATE_VERY_GOOD` | Compensation OS | Per-recharge bonus amount — Very Good tier. Maps to C03-VG. | Symbolic (Rate Card v1.0) | Global | **Tier 1** | Batch |
| P13 | `CO_BONUS_RATE_EXCELLENT` | Compensation OS | Per-recharge bonus amount — Excellent tier. Maps to C03-EXC. | Symbolic (Rate Card v1.0) | Global | **Tier 1** | Batch |
| P14 | `CO_CARRY_FEE_RATE_PER_DAY` | Compensation OS | Daily carry fee per idle NetBox exceeding idle threshold. Maps to C04. | Symbolic (Rate Card v1.0) | Global | **Tier 1** | Event-driven |
| P16 | `CO_CARRY_FEE_IDLE_THRESHOLD` | Compensation OS | Days a NetBox must be idle before carry fee begins (C05). | 15 days | Global | Tier 2 | Event-driven |
| P16b | `CO_SBP_WIDTH_CLASS` | Compensation OS | Stability Band Parameter — dispersion width between bonus tier thresholds. Band tightening requires Quality OS Autonomous milestone. Maps to C06. | Wide (Wave 1 calibration) | Global | **Tier 1** | Batch |
| P16c | `CO_RETRIEVAL_PENDING_CAP_DAYS` | Compensation OS | Max days RETRIEVAL_PENDING clock pause is allowed before carry fee counter resumes (C08). | Symbolic | Global | Tier 2 | Event-driven |

---

## §4 Asset Custody OS v1.5 — P19–P22, P113, P159–P161

*Govern idle thresholds, retrieval windows, custody pattern detection signals, dispatch confirmation, write-off, and carry cap.*

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P19 | `AC_IDLE_THRESHOLD_DAYS` | Asset Custody OS | Days before carry-fee accrual begins. Triggers idle-days counter consumed by Compensation OS. | Symbolic | Global | **Tier 1** | Event-driven: binds at event timestamp |
| P20 | `AC_MAX_RETRIEVAL_WINDOW_DAYS` | Asset Custody OS | Max days in RETRIEVAL_PENDING before auto-LOST classification. | Symbolic | Global | **Tier 1** | Event-driven |
| P21 | `AC_CUSTODY_PATTERN_FAIL_COUNT` | Asset Custody OS | Number of custody failures triggering custody pattern signal. | Symbolic | Global | Tier 2 | Event-driven |
| P22 | `AC_CUSTODY_PATTERN_WINDOW_DAYS` | Asset Custody OS | Rolling window (days) for custody pattern evaluation. | Symbolic | Global | Tier 2 | Event-driven |
| P113 | `ACS_DEVICE_DISPATCH_CONFIRMATION_WINDOW` | Asset Custody OS | Max time (hours) between device dispatch event and ACS dispatch confirmation. If unconfirmed: dispatch exception raised. Source: AC v1.4 §G. | Symbolic | Global | Tier 3 | Event-driven |
| P159 | `ACO_WRITE_OFF_WINDOW` | Asset Custody OS | Days from RETURN_INITIATED before automatic write-off. Timer fires automatically. | 30–60 days | Global | Calibration | Event-driven |
| P160 | `ACO_MAX_CARRY_CAP` | Asset Custody OS | **MANDATORY.** Hard cap on total carry fee accrual per device regardless of write-off timing. Total liability always bounded. | TBD | Global | Calibration | Event-driven |
| P161 | `ACO_DEVICE_VALUE` | Asset Custody OS | Device replacement value for write-off liability calculation. | TBD | Global | Calibration | Static |

---

## §5 Exit OS v1.7 — P23–P39, P132–P135, P170–P172

*Govern S2–S6 stage timers, R1/R2 pattern thresholds, B1 viability assessment triggers, cooloff periods, and displaced R1 grace windows.*

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P23 | `EX_S2_NOTICE_PERIOD_DAYS` | Exit OS | S2 notice period. | 14 days | Global | Calibration | Event-driven: binds at exit trigger |
| P24 | `EX_RETRIEVAL_DEADLINE_DAYS` | Exit OS | Retrieval deadline for exit-triggered devices. Cannot exceed P20. | Symbolic | Global | **Tier 1** | Event-driven |
| P25 | `EX_R1_RESPONSIVENESS_N` | Exit OS | R1 pattern — responsiveness degradation: N missed events in T days triggers grace window | 3 | Global | Tier 2 | Event-driven |
| P26 | `EX_R1_TASK_NON_COMPLETION_N` | Exit OS | R1 pattern — task non-completion: N failed tasks in T days | 2 | Global | Tier 2 | Event-driven |
| P27 | `EX_R1_WORKFLOW_EVASION_N` | Exit OS | R1 pattern — workflow evasion: N view-without-execute events in T days | 4 | Global | Tier 2 | Event-driven |
| P28 | `EX_R1_RESPONSIVENESS_T_DAYS` | Exit OS | Rolling window (days) for responsiveness degradation pattern | 7 days | Global | Tier 2 | Event-driven |
| P29 | `EX_R1_TASK_NON_COMPLETION_T_DAYS` | Exit OS | Rolling window (days) for task non-completion pattern | 5 days | Global | Tier 2 | Event-driven |
| P30 | `EX_R1_WORKFLOW_EVASION_T_DAYS` | Exit OS | Rolling window (days) for workflow evasion pattern | 10 days | Global | Tier 2 | Event-driven |
| P31 | `EX_S3_ROUTING_RESTRICTION_DAYS` | Exit OS | S3 routing restriction / stabilization duration. | 3 days | Global | Calibration | Event-driven |
| P32 | `EX_S4_EXECUTION_WINDOW_DAYS` | Exit OS | S4 maximum execution window. | 21 days | Global | Calibration | Event-driven |
| P33 | `EX_S5_BASE_DURATION_DAYS` | Exit OS | S5 base offboarding duration — final settlements + custody reconciliation | 7 days | Global | **Tier 1** | Event-driven |
| P34 | `EX_POST_EXIT_MONITORING_DAYS` | Exit OS | T_monitor from S6. Cannot exceed 180 days. Cannot vary by exit type or risk. | 90 days | Global | Tier 2 | Static: set at exit completion |
| P35 | `EX_OFFBOARDING_EXTENSION_DAYS` | Exit OS | Extension unit (days) when S5 gate is unresolved | Symbolic | Global | Tier 2 | Event-driven |
| P36 | `EX_OFFBOARDING_EXTENSION_CAP_DAYS` | Exit OS | Maximum total S5 duration including all extensions. Hard ceiling. | Symbolic | Global | **Tier 1** | Event-driven |
| P37 | `EX_B1_ROUTING_VIABILITY_N` | Exit OS | B1 viability — routing: N consecutive routing failures in T days → EXIT_DECLARED | 5 failures | Global | Tier 2 | Event-driven |
| P38 | `EX_B1_CAPABILITY_VIABILITY_M` | Exit OS | B1 viability — capability: M ignored system alerts in T days | 3 alerts | Global | Tier 2 | Event-driven |
| P39 | `EX_B1_ECONOMIC_VIABILITY_T_DAYS` | Exit OS | B1 viability — economic: contribution margin < 0% for T days (rolling, recalculated weekly) | 60 days | Global | Tier 2 | Event-driven |
| P132 | `EX_S3_TIMEOUT` | Exit OS | Maximum S3 (reallocation) duration before forced S4 entry. D&A is best-effort, not blocking. | TBD | Global | Calibration | Event-driven |
| P133 | `EX_COOLOFF_DAYS` | Exit OS / Onboarding | Cooling-off period (days) from S6 before re-entry application permitted. Non-integrity exits only. | TBD | Global | Calibration | Static: set at S6 |
| P134 | `EX_U2_MAX_DAYS` | Exit OS | Maximum U2 (unserviced) duration before auto-deactivation with ZONE_SUPPLY_EXHAUSTED. | TBD | Global | Calibration | Event-driven |
| P135 | `EX_ZONE_INACTIVE_PERSISTENCE` | Capacity OS | Minimum consecutive cycles of zero-CSP-zero-pipeline before ZONE_INACTIVE_DECLARED. | TBD | Global | Calibration | Batch |
| P170 | `EX_R1_RESPONSIVENESS_GRACE_HRS` | Exit OS | Grace window (hours) after R1 responsiveness degradation trigger before consequence. | 48 hours | Global | Calibration | Event-driven |
| P171 | `EX_R1_TASK_GRACE_HRS` | Exit OS | Grace window (hours) after R1 task non-completion trigger before consequence. | 24 hours | Global | Calibration | Event-driven |
| P172 | `EX_COOLOFF_ABORT` | Exit OS | Mandatory waiting period after EXIT_ABORTED before a new B1 exit can be initiated for the same CSP. Prevents abort-gaming. | TBD | Global | Calibration | Event-driven: binds at EXIT_ABORTED timestamp |

---

## §6 D&A OS v1.4 — P40–P54, P138–P143

*Govern allocation routing, CSP eligibility windows, capacity caps, routing score weights, retry limits, conversion patterns, and emergency overrides.*

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P40 | `DAO_T_UNASSIGNED_MAX` | Demand & Allocation OS | Max dwell time in UNASSIGNED before escalation to alternative routing | 4 hours | Global | Tier 2 | Event-driven: binds at event timestamp |
| P41 | `DAO_T_ACCEPTANCE_WINDOW` | Demand & Allocation OS | Max time for CSP to accept ASSIGNED connection before re-routing | 2 hours | Global | Tier 2 | Event-driven |
| P42 | `DAO_N_COMPLIANT_CYCLES_FULL` | Demand & Allocation OS | Consecutive compliant cycles required for ELIGIBLE_FULL restoration | 3 cycles | Global | Tier 2 | Batch: cycle boundary |
| P43 | `DAO_T_RECOVERY_WINDOW` | Demand & Allocation OS | Cycles after NON_COMPLIANT recovery before full exposure restored (ELIGIBLE_REDUCED window) | 2 cycles | Global | Tier 2 | Batch |
| P44 | `DAO_M_REDUCED_EXPOSURE` | Demand & Allocation OS | Allocation multiplier for ELIGIBLE_REDUCED state | 0.5 | Global | Tier 2 | Batch |
| P45 | `DAO_N_RAMP_CYCLES` | Demand & Allocation OS | Ramp period (cycles) for newly onboarded CSP before standard routing | 2 cycles | Global | Tier 2 | Batch |
| P46 | `DAO_N_MAX_ACTIVE_CONNECTIONS` | Demand & Allocation OS | Maximum active connections per CSP (capacity cap). Zone-specific. Dynamic expansion/contraction governed by Capacity OS. | Zone-specific | Per-zone | Tier 2 | Batch |
| P47 | `DAO_W_QUALITY_STATE` | Demand & Allocation OS | Weight of quality state in routing score. **RETIRED — DAS uses hierarchical ranking, not weighted scoring, per D&A OS v1.4. Retained for backward compatibility but not consumed by any active service.** | Symbolic | Global | Tier 2 | Batch |
| P48 | `DAO_W_UTILIZATION` | Demand & Allocation OS | Weight of current utilization in routing score. **RETIRED — DAS uses hierarchical ranking, not weighted scoring, per D&A OS v1.4. Retained for backward compatibility but not consumed by any active service.** | Symbolic | Global | Tier 2 | Batch |
| P49 | `DAO_T_REALLOCATION_GRACE` | Demand & Allocation OS | Grace period before REALLOCATION_PENDING connections re-enter routing queue | 1 hour | Global | Tier 2 | Event-driven |
| P50 | `DAO_N_RETRY_MAX` | Demand & Allocation OS | Maximum routing retry attempts before connection flagged for escalation | 3 | Global | Tier 2 | Event-driven |
| P51 | `DAO_T_ASSIGNMENT_COOLDOWN` | Demand & Allocation OS | Minimum time before same CSP can be re-assigned a connection they previously failed on | 24 hours | Global | Tier 3 | Event-driven |
| P52 | `DAO_N_MIN_ELIGIBLE_CSPS` | Demand & Allocation OS | Minimum eligible CSPs per zone before ALLOC_STATE_ZONE_SUPPLY alert emitted | 1 | Per-zone | **Tier 1** | Batch |
| P53 | `DAO_M_BASELINE_EXPOSURE` | Demand & Allocation OS | Allocation multiplier for ELIGIBLE_BASELINE (ramp state) | 0.3 | Global | Tier 2 | Batch |
| P54 | `DAO_T_ACCEPTANCE_TIMEOUT_ACTION` | Demand & Allocation OS | Action on acceptance timeout — RE-ENTER (re-route to next eligible CSP). Constitutional because changing this changes the acceptance model. | RE-ENTER | Global | **Tier 1** | Event-driven |
| P138 | `DA_MIN_SAMPLE` | D&A OS | Minimum offers_claimed count per (csp_id, zone_id, eval_window) before conversion pattern evaluated. | TBD | Per-zone | Calibration | Batch |
| P139 | `DA_MIN_CONVERSION` | D&A OS | Minimum conversion rate (installs/offers). Below → LOW_CONVERSION_PATTERN_DETECTED. | TBD | Global | Calibration | Batch |
| P140 | `DA_CONTINUITY_CAP_RATIO` | D&A OS | Cap multiplier for single-provider continuity mode. effective_cap = P46 × P140. | 0.3–0.5 | Per-zone | Calibration | Batch |
| P141 | `DA_REALLOC_BATCH_PER_CSP` | D&A OS | Maximum connections reallocated FROM a single CSP per cycle. Rate limiter. | TBD | Global | Calibration | Batch |
| P142 | `DA_REALLOC_BATCH_PER_ZONE` | D&A OS | Maximum connections reallocated within a single zone per cycle. Zone-level rate limiter. | TBD | Per-zone | Calibration | Batch |
| P143 | `DA_EO_MAX_DURATION` | D&A OS | Maximum emergency override duration (hours). Auto-expire. Dual-approved. | 6–24 hours | Global | Calibration | Event-driven |

---

## §7 Capacity & Coverage OS v1.2 — P55–P73, P144–P152

*Govern CSP cap expansion/contraction, redundancy thresholds, zone classification cadence, eligibility recovery, coverage persistence, and continuity mode.*

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P55 | `CCO_N_ZONE_REDUNDANCY_CRITICAL` | Capacity & Coverage OS | CSP share % above which zone enters CRITICAL redundancy state | Symbolic | Per-zone | Tier 2 | Batch: cycle boundary |
| P56 | `CCO_N_ZONE_REDUNDANCY_PRESSURE` | Capacity & Coverage OS | CSP share % above which ZONE_REDUNDANCY_PRESSURE advisory emitted to DAS | Symbolic | Per-zone | Tier 2 | Batch |
| P57 | `CCO_N_ZONE_SUPPLY_PRESSURE` | Capacity & Coverage OS | Utilization % above which ZONE_SUPPLY_PRESSURE advisory emitted | Symbolic | Per-zone | Tier 2 | Batch |
| P58 | `CCO_N_ZONE_MIN_CSP_COVERAGE` | Capacity & Coverage OS | Minimum CSPs required in zone for coverage to be adequate | Symbolic | Per-zone | **Tier 1** | Batch |
| P59 | `CCO_ZONE_CLASSIFICATION_MULTIPLIER` | Capacity & Coverage OS | Multiplier applied to remediation timeline by zone classification (ZC-A/B/C). | Symbolic | Per-zone | Tier 2 | Batch |
| P60 | `CCO_N_EXPANSION_QUALIFYING_CYCLES` | Capacity & Coverage OS | Consecutive COMPLIANT cycles at ≥80% cap before expansion evaluation | 3 cycles | Per-zone | Tier 2 | Batch |
| P61 | `CCO_N_EXPANSION_INCREMENT` | Capacity & Coverage OS | Connections added on cap expansion | 50 connections | Per-zone | Tier 2 | Batch |
| P62 | `CCO_N_CONTRACTION_QUALIFYING_CYCLES` | Capacity & Coverage OS | Consecutive cycles of SLA degradation under load before contraction evaluation | 4 cycles | Per-zone | Tier 2 | Batch |
| P63 | `CCO_M_CONTRACTION_LOAD_THRESHOLD` | Capacity & Coverage OS | Minimum load ratio (%) for contraction to apply | 60% | Per-zone | Tier 2 | Batch |
| P64 | `CCO_N_CONTRACTION_DECREMENT` | Capacity & Coverage OS | Connections removed on cap contraction | 25 connections | Per-zone | Tier 2 | Batch |
| P65 | `CCO_N_INITIAL_CAP` | Capacity & Coverage OS | Starting capacity cap for newly authorized CSP in zone | 50 connections | Per-zone | Tier 2 | Batch |
| P66 | `CCO_N_REMEDIATION_PLAN_DEADLINE` | Capacity & Coverage OS | **CONSTITUTIONAL.** Max cycles after Tier 2 signal before remediation plan must be submitted. | 2 cycles | Global | **Tier 1** | Event-driven |
| P67 | `CCO_M_ALTERNATE_COVERAGE_THRESHOLD` | Capacity & Coverage OS | Minimum alternate CSP headroom (% of exiting CSP connections) for COVERAGE_STATE = TRUE | 30% | Global | Tier 2 | Event-driven |
| P68 | `CCO_N_ELIGIBILITY_RECOVERY_CYCLES` | Capacity & Coverage OS | Consecutive COMPLIANT cycles to restore SUSPENDED zone eligibility | 2 cycles | Per-zone | Tier 2 | Batch |
| P69 | `CCO_N_ZONE_VERSION_PROPAGATION_DELAY` | Capacity & Coverage OS | Cycles between zone version change and D&A OS adoption | 1 cycle | Global | Tier 2 | Batch |
| P70 | `CCO_T_CROSS_ZONE_DIRECTIVE_MAX_VALIDITY` | Capacity & Coverage OS | Max validity (days) for cross-zone routing directives | 30 days | Global | Tier 2 | Event-driven |
| P71 | `CCO_N_ZONE_CLASSIFICATION_REVIEW_CADENCE` | Capacity & Coverage OS | Cycles between scheduled Zone Classification reviews | 12 cycles | Global | Tier 2 | Batch |
| P72 | `CCO_N_MIN_ZONE_CONNECTIONS` | Capacity & Coverage OS | Minimum active connections in zone before classification is statistically meaningful | 20 connections | Per-zone | Tier 3 | Batch |
| P73 | `CCO_N_CSP_ELIGIBILITY_SUSPENSION_THRESHOLD` | Capacity & Coverage OS | Consecutive cycles of capacity violation before CSP zone eligibility suspended | Symbolic | Per-zone | Tier 2 | Batch |
| P144 | `CAP_ZONE_RECLASS_PERSISTENCE` | Capacity OS | Minimum consecutive cycles a zone must hold candidate classification before promotion. Anti-oscillation. | TBD | Global | Calibration | Batch |
| P145 | `CAP_BREACH_MAX_DURATION` | Capacity OS | Maximum days P46 over-cap before forced allocation stop. Hard timeout. | TBD (30–60 days) | Per-zone | Calibration | Event-driven |
| P146 | `CAP_ZONE_RETIRING_MAX` | Capacity OS | Maximum duration (cycles) in RETIRING state before forced recomputation. | TBD | Global | Calibration | Batch |
| P147 | `CAP_MIN_SAMPLE` | Capacity OS | Minimum install sample per subzone for coverage_success_rate to be statistically meaningful. | TBD | Per-zone | Calibration | Batch |
| P148 | `CAP_MIN_SUCCESS_RATE` | Capacity OS | Minimum install success rate for effective coverage to hold. Below → COVERAGE_SHRUNK. | TBD | Per-zone | Calibration | Batch |
| P149 | `CAP_SHRINK_PERSISTENCE` | Capacity OS | Consecutive eval windows below P148 before coverage shrinks. | TBD | Per-zone | Calibration | Batch |
| P150 | `CAP_RESTORE_PERSISTENCE` | Capacity OS | Consecutive eval windows above P148 before shrunk coverage restores. | TBD | Per-zone | Calibration | Batch |
| P151 | `CAP_SECOND_CSP_TARGET` | Capacity OS | Visibility SLO: target time to onboard second CSP in single-provider zone. Dashboard metric only. | TBD | Per-zone | Tier 3 | Static |
| P152 | `CAP_CONTINUITY_MAX_DURATION` | Capacity OS | Maximum duration of single-provider continuity mode before escalation. | TBD | Per-zone | Calibration | Event-driven |

---

## §8 CL OS v1.2 — P74–P80, P174

*Govern installation windows, request expiry, pause duration, deactivation timeout, install retry limits, episode tracking, and failure sample thresholds.*

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P74 | `CL_T_INSTALL_WINDOW` | Connection Lifecycle OS | Max time in PENDING_INSTALL before INSTALLATION_FAILED (timeout). | 72 hours | Global | Tier 2 | Event-driven: binds at PENDING_INSTALL entry |
| P75 | `CL_T_REQUEST_EXPIRY` | Connection Lifecycle OS | Max time in REQUESTED before REQUEST_EXPIRED → DEACTIVATED. | 7 days | Global | Tier 2 | Event-driven: binds at CONNECTION_REQUEST timestamp |
| P76 | `CL_T_PAUSE_MAX_DURATION` | Connection Lifecycle OS | Max time in PAUSED before deactivation path triggers. Timer starts at ACTIVE→PAUSED. | 90 days | Global | Tier 2 | Event-driven: binds at first ACTIVE→PAUSED |
| P77 | `CL_T_DEACTIVATION_TIMEOUT` | Connection Lifecycle OS | Max time in PENDING_DEACTIVATION before deactivation completes regardless of downstream confirmation. | 30 days | Global | Tier 2 | Event-driven: binds at PENDING_DEACTIVATION entry |
| P78 | `CL_N_INSTALL_RETRY_MAX` | Connection Lifecycle OS | Max install failure cycles before retry exhaustion. | 3 | Global | Tier 2 | Event-driven: counter per INSTALLATION_FAILED |
| P79 | `CL_T_ACTIVATION_CONFIRMATION_WINDOW` | Connection Lifecycle OS | Max time after INSTALLATION_COMPLETE for system to verify and confirm activation. | 4 hours | Global | Tier 3 | Event-driven: binds at INSTALLATION_COMPLETE |
| P80 | `CL_N_PAUSE_MAX_EPISODES` | Connection Lifecycle OS | Max pause episodes per connection before review signal to Visibility OS (informational only). | 5 | Global | Tier 3 | Event-driven: counter per ACTIVE→PAUSED |
| P174 | `CL_FAIL_MIN_SAMPLE` | CL OS | Minimum failure count for MEDIUM-confidence sub-reasons before downstream OS acts on the signal. | TBD | Per-zone | Calibration | Batch |

---

## §9 Visibility OS v1.3 — P81–P88, P112, P164

*Govern projection latency thresholds, staleness/unavailability declarations, alert triggers, audit retention, RMS chip duration, and change notice buffer.*

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P81 | `VIS_T_LATENCY_L1_MAX` | Visibility OS | Max event lag for L1 projections. STALE when lag > P81. | 60 seconds | Global | Tier 2 | Event-driven |
| P82 | `VIS_T_LATENCY_L2_MAX` | Visibility OS | Max event lag for L2 projections. STALE when lag > P82. | 5 minutes | Global | Tier 2 | Event-driven |
| P83 | `VIS_T_LATENCY_L3_MAX` | Visibility OS | Max event lag for L3 projections. STALE when lag > P83. | 1 hour | Global | Tier 3 | Event-driven |
| P84 | `VIS_T_STALE_MAX_DURATION` | Visibility OS | Universal UNAVAILABLE threshold: STALE→UNAVAILABLE when lag > P84 (= 3 × tier max). | 3 × tier max | Global | Tier 2 | Event-driven: binds at STALE declaration |
| P85 | `VIS_T_AUDIT_RETENTION_DAYS` | Visibility OS | **CONSTITUTIONAL.** Minimum retention period for AUDIT_TRAIL_VIEW records. | 365 days | Global | **Tier 1** | Static: system initialisation |
| P86 | `VIS_N_ALERT_ROUTING_FAILURE` | Visibility OS | Count of ALLOC_STATE_ROUTING_FAILURE events per zone per cycle triggering OPERATIONAL_ALERTS_VIEW escalation. | 3 | Per-zone | Tier 2 | Event-driven |
| P87 | `VIS_T_EXPOSURE_DIRECTION_WINDOW` | Visibility OS | Rolling window (cycles) for computing CSP exposure band direction indicator. | 2 cycles | Per-CSP | Tier 3 | Event-driven |
| P88 | `VIS_N_R3_ZONE_IDENTITY_MIN_CSP` | Visibility OS / RMS | Minimum CSP count in zone before CSP-identifiable metrics appear in R3 outputs. | Operator-configurable (recommended 2–3) | Per-zone | Tier 3 | Event-driven |
| P112 | `RMS_MAX_UPDATING_CHIP_DURATION` | RMS / Visibility OS | Maximum duration (seconds) a projection chip may display UPDATING before transitioning to STALE. | Symbolic | Global | Tier 2 | Event-driven |
| P164 | `VIS_CHANGE_NOTICE_BUFFER` | Visibility OS | Minimum advance notice (hours) for partner-impacting system changes via SYSTEM_CHANGE_NOTICE. | 24–72 hours | Global | Tier 3 | Static |

---

## §10 SR OS v1.1 — P89–P100, P153–P157, P173

*Govern complaint classification timeouts, SLA windows, escalation limits, verification paths, contact/retry limits, tie-breaks, reclassification, reopen windows, and handoff caps.*

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P89 | `SR_CLASSIFICATION_TIMEOUT` | Support & Resolution OS | Max time for classification engine to process intake. | 5 minutes | Global | Tier 3 | Event-driven |
| P90 | `SR_TASK_CREATION_TIMEOUT` | Support & Resolution OS | Max time between CLASSIFIED and ASSIGNED state. | 10 minutes | Global | Tier 3 | Event-driven |
| P91 | `SR_RESOLUTION_SLA_WINDOW_STANDARD` | Support & Resolution OS | Resolution SLA window for SERVICE_ISSUE and SYSTEM_ANOMALY complaint types. | 4 hours | Global | Tier 2 | Event-driven: binds at CLASSIFIED timestamp |
| P92 | `SR_RESOLUTION_SLA_WINDOW_INSTALLATION` | Support & Resolution OS | Resolution SLA window for INSTALLATION_DEFECT complaint type. | 24 hours | Global | Tier 2 | Event-driven |
| P93 | `SR_ESCALATION_INTERVENTION_WINDOW` | Support & Resolution OS | Max time between escalation trigger and platform executor acknowledgement. | 2 hours | Global | Tier 2 | Event-driven |
| P94 | `SR_INTAKE_DEDUP_WINDOW` | Support & Resolution OS | Time window for deduplication of repeat complaints. | 15 minutes | Global | Tier 3 | Event-driven |
| P95 | `SR_MAX_ESCALATION_COUNT` | Support & Resolution OS | Maximum escalations per complaint before UNRESOLVABLE state triggered. | 2 | Global | Tier 2 | Event-driven |
| P96 | `SR_CUSTOMER_COMMUNICATION_DELAY` | Support & Resolution OS | Minimum delay between complaint state change and customer-facing communication. | 30 minutes | Global | Tier 3 | Event-driven |
| P97 | `SR_CUSTOMER_VERIFICATION_TIMEOUT` | Support & Resolution OS | Timeout for customer confirmation in PENDING_VERIFICATION state before system fallback. | 2 hours | Global | Tier 2 | Event-driven |
| P98 | `SR_TELEMETRY_CONFIRMATION_WINDOW` | Support & Resolution OS | Window for telemetry-based resolution verification after CSP marks resolved. | 15 minutes | Global | Tier 3 | Event-driven |
| P99 | `SR_MAX_CONTACT_ATTEMPTS` | Support & Resolution OS | Maximum contact attempts to customer for verification before complaint auto-closes as UNRESOLVABLE. | 3 | Global | Tier 2 | Event-driven |
| P100 | `SR_MAX_ROUTING_RETRY_ATTEMPTS` | Support & Resolution OS | Maximum task routing retry attempts before complaint escalation triggered. | 2 | Global | Tier 3 | Event-driven |
| P153 | `SR_TIE_WINDOW` | SR OS | Maximum window (seconds) for resolution-vs-escalation tie-break. | ≤ 1 second | Global | Tier 3 | Event-driven |
| P154 | `SR_RECLASS_WINDOW` | SR OS | Window (hours) after intake within which reclassification to PLATFORM is permitted. | 24–48 hours | Global | Tier 3 | Event-driven |
| P155 | `SR_REOPEN_WINDOW` | SR OS | Window (hours) after resolution within which reopen = same issue. | 24 hours | Global | Tier 3 | Event-driven |
| P156 | `SR_RESPONSE_WINDOW` | SR OS | Maximum time (minutes) for CSP first response before automated escalation. | 20–30 min | Global | Calibration | Event-driven |
| P157 | `SR_ESCALATION_WINDOW` | SR OS | Maximum time (minutes) after escalation before auto-reassign or platform takeover. | 20–30 min | Global | Calibration | Event-driven |
| P173 | `SR_MAX_HANDOFF_COUNT` | SR OS | Maximum auto-reassignment attempts before platform takeover is mandatory. | 2 | Global | Calibration | Event-driven |

---

## §11 CI OS v1.2 — P101–P109 (P107 RETIRED), P136–P137

**Amendment note (v1.17):** Updated from CI OS v1.1 → v1.2. P107 (CI_EXTENSION_WINDOW_CYCLES) retired — PROLONGED_INTERVENTION state eliminated in v1.2 architectural upgrade. P105 description corrected. P136/P137 descriptions tightened. See §13d for P188/P189 corrections.

*Govern intervention trigger threshold, routing exposure, financial support caps, intervention windows, recovery cycles, relapse detection, fast-track thresholds, and relapse caps. P104 is Constitutional-tier.*

**Relationship constraints (CI OS v1.2 §5):**
- **P188 ≥ 2 × P106** — absolute duration must allow at least P106 cycles to achieve recovery before the timer fires. At defaults: 12 ≥ 2 × 2 = 4. ✓
- **P189 ≥ P105** — AT_RISK persistence threshold should give a CSP at least one full standard window before exit.
- **P103 ∈ [0, P104]** — P103 is operator-configurable within this range. P104 is the Constitutional hard ceiling.

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P101 | `CI_AT_RISK_TRIGGER_CYCLES` | Capability Intervention OS | Consecutive AT_RISK cycles before Enforcement OS emits CAPABILITY_RESET_TRIGGERED. Subject to constraint P101 ≤ P06. | 2 | Global | Calibration | Event-driven |
| P102 | `CI_ROUTING_EXPOSURE_CAP_RATIO` | Capability Intervention OS | Max ratio of normal routing exposure during INTERVENTION_ACTIVE. Zone-scoped by default. Applies to new connection assignments only — existing active base unaffected. | 0.30 | Global | Calibration | Event-driven |
| P103 | `CI_FINANCIAL_SUPPORT_CAP_RATIO` | Capability Intervention OS | Max financial support as ratio of compliant bonus ceiling. Operator-configurable within [0, P104]. | 0.6 | Global | Calibration | Batch |
| **P104** | `CI_FINANCIAL_SUPPORT_MAX_RATIO` | Capability Intervention OS | **CONSTITUTIONAL.** Hard ceiling on financial support cap ratio. P103 cannot exceed this value. Cannot be changed without OS amendment. Emergency override NOT permitted. | 0.7 | Global | **Tier 1** | Event-driven: binds at intervention record creation |
| P105 | `CI_INTERVENTION_WINDOW_CYCLES` | Capability Intervention OS | Standard intervention window duration in Quality OS evaluation cycles. P109 overrides this for relapse (fast-track) cases. | 3 cycles | Global | Calibration | Batch: intervention start |
| P106 | `CI_RECOVERY_COMPLIANT_CYCLES` | Capability Intervention OS | Consecutive QUAL_STATE_COMPLIANT cycles required before RECOVERY_CONFIRMED. Constraint: P188 ≥ 2 × P106. | 2 cycles | Global | Tier 2 | Batch |
| ~~P107~~ | ~~`CI_EXTENSION_WINDOW_CYCLES`~~ | ~~Capability Intervention OS~~ | **RETIRED in CI OS v1.2.** PROLONGED_INTERVENTION state eliminated in v1.2 architectural upgrade. P188 absolute duration cap and P189 AT_RISK persistence threshold replace its function. ID preserved for audit replay only. Not consumed by any active service. | ~~2 cycles~~ | — | **RETIRED** | — |
| P108 | `CI_RELAPSE_DETECTION_CYCLES` | Capability Intervention OS | Cycles after RECOVERY_CONFIRMED within which a new CAPABILITY_RESET_TRIGGERED (is_relapse=true) triggers fast-track intervention. | 3 cycles | Global | Tier 2 | Batch |
| P109 | `CI_FAST_TRACK_WINDOW_CYCLES` | Capability Intervention OS | Shortened intervention window for fast-track relapse records (is_relapse = true). Deliberately short. | 1 cycle | Global | Tier 2 | Batch |
| P136 | `CI_MAX_RELAPSES` | CI OS | Maximum cumulative relapse count per CSP. At threshold → CI_EXIT_RECOMMENDED (exit_reason = REPEATED_RELAPSE). Hard cap — no exception. OS alias: P_CI_MAX_RELAPSES. | 2 | Global | Calibration | Event-driven |
| P137 | `CI_RELAPSE_MEMORY_WINDOW` | CI OS | Cycles for counting relapses. After expiry without relapse, relapse_count resets to 0. CSP gets clean slate. OS alias: P_CI_RELAPSE_MEMORY_WINDOW. | TBD | Global | Calibration | Event-driven |

---

## §12 Authority-Layer Sync — P110–P121

*P110–P112 from Scaffold v2.1 Appendix A. P113 moved to §4 (Asset Custody). P114–P116 from INC-SPEC-01. P117–P118 from RH-SPEC-01. P119–P121 from RH-SPEC-02.*

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P110 | `ES_EVALUATION_CYCLE_CLOSURE_TIMEOUT` | Enforcement OS / Quality OS | Max time after expected evaluation cycle closure for EVALUATION_CYCLE_CLOSED to arrive. | 4 hours | Global | Tier 2 | Event-driven |
| P111 | `CS_POST_FINALITY_EXCEPTION_MATERIALITY_THRESHOLD` | Compensation OS | Minimum INR amount for post-finality exception to be escalated for governance review. | Symbolic | Global | Tier 2 | Event-driven |
| P114 | `INC_ACKNOWLEDGEMENT_SLA` | Incident management | Max time (minutes) for platform to acknowledge a flagged incident (P1/P2 severity). | Symbolic | Global | Tier 3 | Event-driven |
| P115 | `INC_RESOLUTION_SLA_HIGH` | Incident management | Max time (hours) for HIGH severity incident resolution. | Symbolic | Global | Tier 2 | Event-driven |
| P116 | `INC_RESOLUTION_SLA_MEDIUM` | Incident management | Max time (hours) for MEDIUM severity incident resolution. | Symbolic | Global | Tier 2 | Event-driven |
| P117 | `RH1_OTP_VALIDITY_WINDOW` | Request Handling (RH-SPEC-01) | Validity window (minutes) for OTP during CSP authentication/request flows. | Symbolic | Global | Tier 3 | Event-driven |
| P118 | `RH1_REQUEST_PENDING_TIMEOUT` | Request Handling (RH-SPEC-01) | Timeout (minutes) for request in PENDING state before system auto-cancels. | Symbolic | Global | Tier 3 | Event-driven |
| P119 | `RH2_QUERY_RESPONSE_SLA` | Request Handling (RH-SPEC-02) | Max time (hours) for platform to respond to a CSP query. | Symbolic | Global | Tier 3 | Event-driven |
| P120 | `RH2_TRUST_LINE_ACKNOWLEDGEMENT_SLA` | Request Handling (RH-SPEC-02) | Max time (hours) for platform to acknowledge a CSP trust-line communication. | Symbolic | Global | Tier 3 | Event-driven |
| P121 | `RH2_APPEAL_REVIEW_SLA` | Request Handling (RH-SPEC-02) | Max time (hours) for CSP appeal review. | Symbolic | Global | Tier 2 | Event-driven |

---

## §13 Payment OS — P158, P175–P176, P192

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P158 | `PA_SETTLEMENT_RESERVE_MODE` | Payment OS | Settlement reserve mode: PROVISIONAL (v1) or STRICT (v2). | PROVISIONAL | Global | Tier 3 | Static |
| P175 | `PA_WITHDRAWAL_DAYS` | Payment OS | Fixed days of the week when CSP withdrawals are permitted. | [TUESDAY, FRIDAY] | Global | Tier 2 (Calibration) | Static |
| P176 | `PA_MAX_WITHDRAWALS_PER_DAY` | Payment OS | Maximum withdrawal transactions per CSP per withdrawal day. | 1 | Global | Tier 2 (Calibration) | Static |
| P192 | `PA_WITHDRAWAL_TIMEOUT` | Payment OS | Max duration (hours) a withdrawal can remain in INITIATED state before forced to FAILED. | 24 | Global | Tier 2 (Calibration) | Event-driven |

---

## §13e DAS Reassigned Params — P193–P196

> **Note:** P55-P58 were originally assigned to CCS. DAS build spec incorrectly reused these IDs. Collision detected during P0 verification. DAS params reassigned to P193-P196. P55-P58 remain CCS-owned.

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P193 | `DAO_M_REALLOCATION_BATCH_PCT` | D&A OS | Max % of exiting CSP connection base reallocated per cycle. | 0.15 (15%) | Per-zone | Tier 2 (Calibration) | Batch |
| P194 | `DAO_M_ZONE_CONCENTRATION_ALERT` | D&A OS | CSP zone share % threshold for zone replaceability tiered escalation (INV-DAO-16). | 0.60 (60%) | Per-zone | Tier 2 (Calibration) | Batch |
| P195 | `DAO_N_MAX_SAME_CONNECTION_REASSIGN` | D&A OS | Max times the same connection can be assigned to the same CSP. Prevents routing loops. | 2 | Per-connection | Tier 2 (Calibration) | Event-driven |
| P196 | `DAO_N_SUSTAINED_CONCENTRATION_CYCLES` | D&A OS | Consecutive cycles a zone must exceed P194 before tier escalation. | 3 | Per-zone | Tier 2 (Calibration) | Batch |

---

## §13b Quality OS Domain Thresholds — P177–P186

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P177 | `QS_SR_BREACH_COUNT_AT_RISK` | Quality OS | Service Resolution domain: breach count threshold for AT_RISK. | TBD | Global | Calibration | Batch |
| P178 | `QS_SR_BREACH_COUNT_NON_COMPLIANT` | Quality OS | Service Resolution domain: breach count threshold for NON_COMPLIANT. | TBD | Global | Calibration | Batch |
| P179 | `QS_IQ_BREACH_THRESHOLD` | Quality OS | Installation Integrity domain: combined rework/on-time breach threshold. | TBD | Global | Calibration | Batch |
| P180 | `QS_IQ_REWORK_RATE_THRESHOLD` | Quality OS | Installation Integrity domain: max rework rate for COMPLIANT. | TBD | Global | Calibration | Batch |
| P181 | `QS_RECOVERY_WINDOW_CE` | Quality OS | Recovery window (cycles) for COMPLAINT_EXPERIENCE domain. | TBD | Global | Calibration | Batch |
| P182 | `QS_RECOVERY_WINDOW_II` | Quality OS | Recovery window (cycles) for INSTALLATION_INTEGRITY domain. | TBD | Global | Calibration | Batch |
| P183 | `QS_PATTERN_MINIMUM` | Quality OS | Minimum consecutive breaches before composite state triggers. | TBD | Global | Calibration | Batch |
| P184 | `QS_COMPOSITE_AT_RISK_TRIGGER` | Quality OS | Number of domains in AT_RISK before composite = AT_RISK. | TBD | Global | Calibration | Batch |
| P185 | `QS_COMPOSITE_NON_COMPLIANT_TRIGGER` | Quality OS | Number of domains in NON_COMPLIANT before composite = NON_COMPLIANT. | TBD | Global | Calibration | Batch |
| P186 | `QS_CE_CHRONIC_WINDOW` | Quality OS | Chronic AT_RISK window for COMPLAINT_EXPERIENCE domain. Must be > P01×2. | TBD | Global | Calibration | Batch |

---

## §13c D&A OS — P187

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P187 | `DA_REALLOC_STARVATION_CYCLES` | D&A OS | Cycles of persistent reallocation queue before new demand gets minimum allocation floor. | TBD | Global | Calibration | Batch |

---

## §13d CI OS v1.2 Execution Params + ONB + DAS — P188–P191

**Amendment note (v1.17):** P188 and P189 corrected for CI OS v1.2.
- P188 was `CIS_MAX_INTERVENTION_DURATION_DAYS` (calendar days) — **corrected to `CI_MAX_INTERVENTION_DURATION_CYCLES` (Quality OS evaluation cycles)**. CI OS v1.2 §5 defines this as cycles, not days. Default set: TBD → 12. Scope corrected: Per-CSP → Global.
- P189 was `CIS_MAX_CONSECUTIVE_AT_RISK` — **corrected to `CI_AT_RISK_PERSISTENCE_THRESHOLD`**. Default set: TBD → 6.

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| **P188** | `CI_MAX_INTERVENTION_DURATION_CYCLES` | CI OS | **Absolute maximum Quality OS evaluation cycles from INTERVENTION_ACTIVE entry. Does NOT reset on compliant cycles.** When intervention_duration_cycles > P188, CI_EXIT_RECOMMENDED emitted (exit_reason = INTERVENTION_DURATION_EXCEEDED). Constraint: P188 ≥ 2 × P106. | **12** | **Global** | Calibration | Event-driven: evaluated on each QUAL_ event receipt |
| **P189** | `CI_AT_RISK_PERSISTENCE_THRESHOLD` | CI OS | **Consecutive QUAL_STATE_AT_RISK cycles during INTERVENTION_ACTIVE before CI_EXIT_RECOMMENDED** (exit_reason = AT_RISK_PERSISTENCE_EXCEEDED). **Resets to 0 on any QUAL_STATE_COMPLIANT cycle.** Evaluated after T5 (P188) check. | **6** | **Global** | Calibration | Event-driven |
| P190 | `ONB_IDENTITY_LINKAGE_RETRY_COOLING_INTERVAL` | Onboarding OS | Minimum time (hours) between re-evaluation attempts for same CSP identity linkage. | TBD | Global | Tier 3 | Event-driven |
| P191 | `DAS_HELD_ALLOCATION_SWEEP_INTERVAL` | D&A OS | Timer fallback (minutes) for held allocation re-evaluation. | TBD | Global | Tier 3 | Static |

---

## §14 CAEO v1.0 — P165–P166

| ID | Key | Owner OS | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P165 | `CAEO_GRACE_WINDOW` | CAEO | Grace period (seconds) after entitlement expiry before BLOCKED transition. | 0 seconds | Global | Tier 3 | Event-driven |
| P166 | `CAEO_EXTENSION_THRESHOLD` | CAEO | Cumulative supply disruption (seconds) required before entitlement extension triggered. | 1800 seconds | Global | Tier 3 | Event-driven |

---

## §15 CRV-SPEC-01 — P167–P168

| ID | Key | Owner Spec | Description | Default | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| P167 | `CRV_EXPIRY_CHECK_INTERVAL` | CRV-SPEC-01 | Polling interval (seconds) for scheduled expiry detection. | 60 seconds | Global | Tier 3 | Static |
| P168 | `CRV_CLOCK_SKEW_TOLERANCE` | CRV-SPEC-01 | Maximum acceptable clock skew (seconds) between gateway and validator timestamps. | 30 seconds | Global | Tier 3 | Static |

---

## §16 Rate Card Parameters — RC-01–RC-07

*Rate Card folds into SPR as Tier 1 group. Owned by Commercial Governance. All Tier 1 — changes require founder decision.*

| ID | Key | Owner | Description | Current Value | Scope | Tier | Binding |
|---|---|---|---|---|---|---|---|
| RC-01 | `RC_BASE_PAYOUT_PER_RECHARGE` | Commercial Governance | Base payout per customer recharge. Equal across all CSPs. No SLA dependency. | ₹300 (v1.0) | Global | **Tier 1** | Batch: settlement cycle start |
| RC-02 | `RC_BONUS_TIER_RATES` | Commercial Governance | Bonus rates by tier (Good / Very Good / Excellent). Rate table. Versioned separately. | Symbolic (tier-dependent) | Global | **Tier 1** | Batch |
| RC-03 | `RC_CARRY_FEE_RATE_PER_DAY` | Commercial Governance | Carry fee per idle device per day (₹/day). | Symbolic | Global | **Tier 1** | Event-driven |
| RC-04 | `RC_DEPOSIT_CLAIM_FACTOR_FUNCTIONAL` | Commercial Governance | Deposit claim factor for FUNCTIONAL device return | 1.0 | Global | **Tier 1** | Event-driven |
| RC-05 | `RC_DEPOSIT_CLAIM_FACTOR_DAMAGED` | Commercial Governance | Deposit claim factor for DAMAGED device return | Symbolic | Global | **Tier 1** | Event-driven |
| RC-06 | `RC_DEPOSIT_CLAIM_FACTOR_LOST` | Commercial Governance | Deposit claim factor for LOST declaration. Fixed: no deposit returned. | 0.0 (fixed) | Global | **Tier 1** | Event-driven |
| RC-07 | `RC_DEPOSIT_AMOUNT_PER_NETBOX` | Commercial Governance | Security deposit amount per NetBox device | Symbolic | Global | **Tier 1** | Static: set at onboarding |

---

## Governance Rules

1. **SPR governs numbers. OS govern logic.** SPR stores constants. OS apply consequences.
2. **All parameter changes are forward-effective only.** No retroactive mutation.
3. **Parameter IDs are never reused.** Retired parameters remain for audit replay.
4. **Tier 1 — no emergency override.** Full change protocol with accelerated timeline only.
5. **Cross-parameter impact analysis is mandatory** before any Tier 1 or Tier 2 change.
6. **Any code that hardcodes a value covered by an SPR parameter is a violation.**
7. **Rate Card values are SPR parameters.** No separate Rate Card document.
8. **Parameter version ID must be stored in all OS output records** for deterministic replay.

---

## Cross-Parameter Dependencies (Key)

| Parameter | Interacts With | Impact |
|---|---|---|
| P01 (Evaluation Window) | P15, P17 chronic windows, settlement cadence | Window length determines how many settlement cycles fall within one evaluation |
| P15 (Visibility Delay) | P01, settlement cadence | Delay must be shorter than evaluation window to allow self-correction |
| P17 (Chronic Windows) | P01 | Must be > P01×2 for multi-window pattern detection |
| P19 (Idle Threshold) | P16, RC-03, settlement cadence | Short P19 + infrequent settlement = small accrual units. Must be tuned together. |
| P20 (Max Retrieval Window) | P19, field ops capacity | P20 sets gaming window for idle counter pause |
| P46 (Max Active Connections) | P60–P64 (expansion/contraction), P67 (alternate coverage) | Cap value determines redundancy exposure |
| P66 (Remediation Deadline) | P55 (redundancy critical threshold) | Tier 2 signal → P66 deadline clock starts |
| P84 (Stale Max Duration) | P81, P82, P83 (tier thresholds) | P84 = 3 × tier max; must be recalculated if tier thresholds change |
| P101 (CI AT_RISK Trigger) | P06 (Enforcement pattern threshold) | Architectural constraint: P101 ≤ P06 |
| P104 (CI Financial Support ceiling) | P103 (operator-configurable cap ratio) | P104 is Constitutional hard ceiling. P103 ∈ [0, P104]. Recovery support must always be < compliant bonus. |
| P106 (Recovery compliant cycles) | P188 (absolute duration cap) | Constraint: P188 ≥ 2 × P106. P106 determines minimum recovery time; P188 must exceed it. |
| P188 (Absolute duration cap) | P106, P189 | P188 ≥ 2 × P106. P188 is absolute — does not reset on compliant cycles. Guards against indefinite intervention. |
| RC-01 (Base Payout) | RC-02 (bonus rates), RC-03 (carry fee) | Base payout is the unconditional floor; carry fee must not exceed base for active CSPs |
| P160 (Max Carry Cap) | P159 (Write-off window), P161 (Device value) | Total liability always bounded regardless of write-off timing |

---

## Version History

| Version | Date | Status | Summary |
|---|---|---|---|
| v1.0 | Feb 2026 | LOCKED | Original Wave 1 OSes. P01–P22 + RC-01–RC-07. |
| v1.1 | Mar 2026 | LOCKED | Rate Card absorbed, event-driven binding rule, P01–P73. |
| v1.2 | Mar 2026 | LOCKED | CL OS v1.1 — 7 params (P74–P80). |
| v1.3 | Mar 2026 | LOCKED | Visibility OS v1.1 — 7 params (P81–P87). |
| v1.4 | Mar 2026 | LOCKED | P88 — N_r3_zone_identity_min_csp. |
| v1.5 | Mar 15, 2026 | LOCKED | SR OS v1.0 — 12 params (P89–P100). |
| v1.6 | Mar 15, 2026 | LOCKED | CI OS v1.0 — 9 params (P101–P109, P104 Constitutional-tier). |
| v1.7 | Mar 16, 2026 | LOCKED | Authority-layer sync: P110–P121. |
| v1.8 | Mar 19, 2026 | LOCKED | BDN v2.4 resolution. +47 params (P122–P168). P101 ≤ P06 constraint registered. |
| v1.9 | Mar 19, 2026 | LOCKED | +2 params (P170–P171). |
| v1.10 | Mar 19, 2026 | LOCKED | +3 params (P172–P174). Total: P1–P174 + RC-01–RC-07. |
| v1.11 | Mar 20, 2026 | LOCKED | Section header OS version alignment. No parameter changes. |
| v1.12 | Mar 21, 2026 | LOCKED | +2 params (P175–P176). Payment OS v1.7 withdrawal window. |
| v1.13 | Mar 22, 2026 | LOCKED | +11 params (P177–P187). QS domain thresholds + DAS starvation cycles. |
| v1.14 | Mar 22, 2026 | LOCKED | +4 params (P188–P191). CIS/ONB/DAS execution params. |
| v1.15 | Mar 23, 2026 | LOCKED | +1 param (P192 PA_WITHDRAWAL_TIMEOUT). |
| v1.16 | Mar 23, 2026 | LOCKED | +4 params (P193–P196). DAS P55-P58 collision resolved. Total: P1–P196 + RC-01–RC-07 (203 IDs, P169 unused). |
| **v1.17** | **March 23, 2026** | **LOCKED** | **CI OS v1.1 → v1.2 upgrade. §11: P107 (CI_EXTENSION_WINDOW_CYCLES) RETIRED — PROLONGED_INTERVENTION eliminated. P105 description corrected (removed PROLONGED_INTERVENTION reference). P136/P137 descriptions tightened. §13d: P188 key renamed CIS_MAX_INTERVENTION_DURATION_DAYS → CI_MAX_INTERVENTION_DURATION_CYCLES (days→cycles semantic correction), default TBD→12, scope Per-CSP→Global. P189 key renamed CIS_MAX_CONSECUTIVE_AT_RISK → CI_AT_RISK_PERSISTENCE_THRESHOLD, default TBD→6. Cross-parameter dependency table updated. Total: P1–P196 (P107 retired, P169 unused) + RC-01–RC-07 = 203 IDs.** |

---

*End of SPR Consolidated v1.17 — LOCKED — March 23, 2026*
