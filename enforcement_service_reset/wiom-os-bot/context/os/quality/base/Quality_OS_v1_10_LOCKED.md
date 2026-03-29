WIOM
Quality OS
v1.10
Cluster 2: Integrity & Enforcement  |  OSTF Compliant
Status: LOCKED  |  Mode: Calibration  |  Effective: March 23, 2026
Parallel lock with: Enforcement & FPV OS

Parameter Table (Calibration Mode)
Calibration duration: per OSTF §5.1 High-Centrality Exception — Quality OS runs minimum 6 evaluation cycles before Autonomous Mode. Parameter tuning occurs throughout calibration. The state machine, domains, transitions, and cross-OS interfaces are architectural and do not change during calibration. Only the numbers in this table are adjustable.
Parameters highlighted in yellow throughout the document reference this table by ID.

| Param ID | Parameter | Description | Initial Value |
|---|---|---|---|
| P01 | Evaluation Window | Rolling time period over which patterns are assessed | [___] days |
| P02 | Service Stability — Uptime Threshold (Compliant) | Minimum uptime % to remain Compliant in this domain | [___] % |
| P03 | Service Stability — Uptime Threshold (At Risk) | Uptime % below which domain enters At Risk | [___] % |
| P04 | Service Stability — Uptime Threshold (Non-Compliant) | Uptime % below which domain enters Non-Compliant | [___] % |
| P05 | Service Resolution — Resolution Window | Max hours to resolve a system-flagged issue | [___] hours |
| P06 | Service Resolution — Breach Count (At Risk) | Number of resolution breaches in evaluation window to trigger At Risk | [___] breaches |
| P07 | Service Resolution — Breach Count (Non-Compliant) | Number of resolution breaches in evaluation window to trigger Non-Compliant | [___] breaches |
| P08 | Installation Quality — Rework Rate (At Risk) | % of installations requiring rework to trigger At Risk | [___] % |
| P09 | Installation Quality — Rework Rate (Non-Compliant) | % of installations requiring rework to trigger Non-Compliant | [___] % |
| P10 | Recovery Window | Consecutive compliant evaluation windows required to return to Compliant from At Risk | [___] windows |
| P11 | Recovery Window (from Non-Compliant) | Consecutive compliant evaluation windows required to return to At Risk from Non-Compliant | [___] windows |
| P12 | Pattern Minimum | Minimum number of connections a CSP must have for domain evaluation to activate | [___] connections |
| P13 | Composite SLA — At Risk Trigger | Number of domains simultaneously At Risk to trigger composite At Risk | [___] domains |
| P14 | Composite SLA — Non-Compliant Trigger | Any single domain Non-Compliant, OR N domains At Risk simultaneously | [___] domains |
| P15 | Visibility Delay Window | Time between state change appearing on CSP dashboard and downstream consequences activating (non-integrity only). Constraint: P15 < P01. Must be ≥ one CSP action cycle. | [___] hours |
| P16 | Pull Ratio Review Threshold | If Pull Ratio drops below this % for 2 consecutive cycles, visibility design is declared broken. Triggers dashboard/enablement review, not enforcement tightening. | [___] % |
| P17-SS | Chronic At Risk Window — Service Stability | If Service Stability domain remains AT_RISK for ≥ P17-SS consecutive evaluation windows, contributes to chronic escalation. High signal density: continuous telemetry justifies shorter window. | [___] windows |
| P17-SR | Chronic At Risk Window — Service Resolution | If Service Resolution domain remains AT_RISK for ≥ P17-SR consecutive evaluation windows, contributes to chronic escalation. Event-driven but frequent enough for moderate window. | [___] windows |
| P17-IQ | Chronic At Risk Window — Installation Quality | If Installation Quality domain remains AT_RISK for ≥ P17-IQ consecutive evaluation windows, contributes to chronic escalation. Discrete signal, lower density — longer window to distinguish bad luck from bad practice. Subject to P18 sample minimum. | [___] windows |
| P17-CE | Chronic At Risk Window — Complaint Experience | If Complaint Experience domain remains AT_RISK for ≥ P17-CE consecutive evaluation windows, contributes to chronic escalation. Customer-facing signal, moderate density. | [___] windows |
| P18 | Installation Sample Minimum | Minimum number of installations in an evaluation window required to evaluate Installation Quality domain. If installs < P18, IQ domain evaluation is suspended for that window (state carries forward, window does not count toward P17-IQ). Prevents '1 bad install out of 3' statistical unfairness. | [___] installs |
| P_QU_TELEMETRY_MIN_COVERAGE | Telemetry Minimum Coverage | Minimum % of telemetry samples required for valid evaluation | 80% |
| P_QU_MAX_CONTIGUOUS_GAP | Maximum Contiguous Gap | Maximum single contiguous gap before window is invalid regardless of coverage | 2 hours |
| P_QU_TELEMETRY_GAP_TOLERANCE | Telemetry Gap Tolerance | Max gap occurrences tolerated within window (e.g., 3 in 6 cycles) | 3 in 6 |
| P_IQ_ONTIME_RATE | Installation On-Time Rate | Threshold for on-time installation (Installation Integrity domain) | TBD |
| P_SS_SPEED_THRESHOLD | Speed Threshold | Minimum speed for Service Stability compliance | TBD |
| P_SS_LATENCY_THRESHOLD | Latency Threshold | Maximum latency for Service Stability compliance | TBD |
| P_SR_MAX_UNSERVICED | Max Unserviced Complaints | Threshold for unserviced complaints (Service Resolution domain) | TBD |
| P_SR_REPEAT_WINDOW | Repeat Complaint Window | Window for detecting repeat complaints on same connection | TBD |
| P_CE_RATING_THRESHOLD | Customer Rating Threshold | Minimum customer rating (Complaint Experience domain) | TBD |
| P_CE_COMPLAINT_RATIO | Complaint Ratio Threshold | Complaint-to-connection ratio threshold | TBD |

Parameter Lock: After Calibration Mode expires (minimum 6 evaluation cycles per OSTF §5.1 High-Centrality Exception), these values enter Autonomous Mode. Changes require Override Protocol (OSTF §5.3).

Zone-differentiated thresholds: Service Stability thresholds (P02-P04, P_SS_SPEED_THRESHOLD, P_SS_LATENCY_THRESHOLD) should be calibrated per zone classification:
- ZC-A (urban/dense): standard thresholds.
- ZC-B (semi-urban): relaxed within reason.
- ZC-C (rural/Bharat): adjusted baselines accounting for infrastructure limitations (power, backbone).

This is Calibration-tier. Zone classification drives threshold selection. Full exogenous downtime classification deferred to V2-08.

---

## Section 1: Objective

Prevent discretionary, event-level interpretation of service performance by producing a deterministic, pattern-based execution truth for every connection.

---

## Section 2: Primitive Mapping

| Primitive | What Quality OS Implements |
|---|---|
| P4: Risk Allocation | Quality OS produces the execution truth that determines whether risk allocation to a CSP is justified. SLA states signal whether the system's trust in a CSP's execution capability is validated or degraded. |
| P6: Enforcement & Governance | Quality OS produces the input signal that Enforcement OS consumes. Without deterministic SLA states, enforcement becomes discretionary. Quality OS ensures enforcement has pattern-based, system-verifiable evidence — not opinion. |

Quality OS does not enforce. It does not allocate. It does not compensate. It produces truth. Other OSes act on that truth.

---

## Section 3: State Definitions

### 3.1 Quality Domains

Quality OS evaluates execution across four independent domains. Each domain produces its own domain-level state. The composite SLA state is derived from domain states.

| Domain ID | Domain | What It Measures | Signal Source |
|---|---|---|---|
| QUAL_DOMAIN_II | Installation Integrity | On-time installation rate, first-install success, verification pass rate. Is the connection set up properly? | CL OS install events: on-time installation rate (P_IQ_ONTIME_RATE), first-install success, verification pass rate. |
| QUAL_DOMAIN_SS | Service Stability | Uptime, speed, and latency consistency for active connections. Is the internet working? | System telemetry: NetBox uptime pings (P02-P04), speed threshold (P_SS_SPEED_THRESHOLD), latency (P_SS_LATENCY_THRESHOLD). |
| QUAL_DOMAIN_SR | Service Resolution | Speed and completion of issue resolution when system flags a problem. When something breaks, does the CSP fix it? | SR OS COMPLAINT_RESOLUTION_SIGNAL: resolution time within SLA, unserviced complaints (P_SR_MAX_UNSERVICED), repeat complaints (P_SR_REPEAT_WINDOW), FIRST_RESPONSE_MISSED, reclassification corrections. |
| QUAL_DOMAIN_CE | Complaint Experience | Customer satisfaction and complaint ratio. How does the customer experience the service? | Customer app rating events (P_CE_RATING_THRESHOLD via CUSTOMER_RATING_SUBMITTED) + complaint volume signals (P_CE_COMPLAINT_RATIO). |

**Note:** The Complaint Experience domain is "Complaint Experience" everywhere. Not "Complaint & Customer Experience." Standardized per BDN-QU-04.

Domain Rule: Each domain is evaluated independently. A CSP can be Compliant in Service Stability and Non-Compliant in Service Resolution simultaneously. Domains do not average or blend. Domain independence (INV-QUAL-05): Each domain produces an independent score. No domain blending. Enforcement collapses to single posture downstream.

### 3.2 Domain-Level States

Each domain produces one of three states per CSP:

| State ID | Label | Definition | Structural Properties |
|---|---|---|---|
| QUAL_DOMAIN_STATE_COMPLIANT | Compliant | Domain metrics are within threshold for the current evaluation window [P01]. | No downstream consequence. CSP operates normally in this domain. |
| QUAL_DOMAIN_STATE_AT_RISK | At Risk | Domain metrics have crossed the At Risk threshold and sustained for the evaluation window [P01]. | Signal sent to composite SLA. Enablement available. No enforcement yet from this domain alone. |
| QUAL_DOMAIN_STATE_NON_COMPLIANT | Non-Compliant | Domain metrics have crossed the Non-Compliant threshold and sustained for the evaluation window [P01]. | Signal sent to composite SLA. Enablement mandatory. Domain-level truth feeds enforcement. |

### 3.3 Composite SLA States

The composite SLA state is derived from domain states. It is the single truth that downstream OSes consume.

| State ID | Label | Definition | Entry Condition |
|---|---|---|---|
| QUAL_STATE_COMPLIANT | Compliant | All domains are Compliant. | All 4 domains = QUAL_DOMAIN_STATE_COMPLIANT |
| QUAL_STATE_AT_RISK | At Risk | One or more domains have degraded but no domain has reached Non-Compliant. | [P13] or more domains = QUAL_DOMAIN_STATE_AT_RISK AND zero domains = NON_COMPLIANT |
| QUAL_STATE_NON_COMPLIANT | Non-Compliant | At least one domain is Non-Compliant, multiple domains are At Risk beyond threshold, or chronic At Risk has persisted beyond the applicable domain-specific window. | Any 1 domain = QUAL_DOMAIN_STATE_NON_COMPLIANT OR [P14] domains = AT_RISK simultaneously OR chronic AT_RISK: composite AT_RISK sustained for ≥ min(P17-x) consecutive windows, where P17-x is evaluated per degraded domain. Combining rule: use the minimum P17 among active degraded domains. |
| QUAL_STATE_RECOVERY | Recovery | CSP was previously At Risk or Non-Compliant and is returning toward Compliant. Domains improving but recovery window not yet complete. | All domains improved to Compliant thresholds. Recovery window [P10]/[P11] counting. |

State Count: 3 domain-level states × 4 domains + 4 composite states. Total primary states = 4 (composite). Within OSTF §4.3 cap of 7.

---

## Section 4: Risk / Overlay Dimensions

N/A — Quality OS has no orthogonal behavioral dimensions. All behavior is governed by domain states and composite SLA state. There is no separate risk overlay.

Note: Data confidence (e.g., insufficient telemetry) is not an overlay. If signal data is insufficient, the domain evaluation does not activate until minimum connection count [P12] is met. This is a precondition, not an overlay.

---

## Section 5: Evaluation Logic

### 5.1 Standard Evaluation

Quality OS evaluates domain metrics against thresholds at the end of each evaluation window [P01], per CSP, per domain.

### 5.2 Telemetry Reliability Gate

Before computing any domain score for a CSP in a window:
1. Check telemetry coverage: % of expected telemetry samples actually received.
2. IF telemetry_coverage < P_QU_TELEMETRY_MIN_COVERAGE → EMIT TELEMETRY_RELIABILITY_BREACH.
3. Window output = INSUFFICIENT_DATA. No domain score computed. No enforcement consequence.

**Contiguous gap check:** IF any single gap > P_QU_MAX_CONTIGUOUS_GAP → also triggers INSUFFICIENT_DATA regardless of overall coverage.

**Tolerance:** P_QU_TELEMETRY_GAP_TOLERANCE — max tolerated gap occurrences within window (e.g., 3 in 6 cycles).

**Downstream:** INSUFFICIENT_DATA windows are excluded from Enforcement posture computation and Compensation bonus eligibility. They do not count as COMPLIANT or NON_COMPLIANT — they are measurement failures.

### 5.3 Mid-Window Deactivation

When a connection is deactivated mid-window (CL_CONNECTION_DEACTIVATED received):
- Window participation count: connection contributes to window proportionally. Active days / window days.
- No retroactive invalidation: data already collected is valid. Scores computed from available data.
- EVALUATION_CYCLE_CLOSED for this CSP uses the window with reduced sample, not a voided window.
- If remaining active connections = 0 → transitions to NOT_EVALUABLE_ZERO_BASE.

### 5.4 Zero Active Base

IF active_connections = 0 for a CSP in an evaluation window → output NOT_EVALUABLE_ZERO_BASE.

**Distinct from INSUFFICIENT_DATA:** INSUFFICIENT_DATA = base exists, signal failed (can become reliability signal). ZERO_BASE = no population (cannot become integrity signal).

**Explicit downstream rules:**
- **Enforcement OS must ignore** NOT_EVALUABLE_ZERO_BASE windows. No posture change. No pattern progression.
- **Compensation OS must ignore** NOT_EVALUABLE_ZERO_BASE windows. No bonus impact. No deduction.
- **P17 counters must not increment** for any domain during ZERO_BASE windows.
- Pre-activation failure governed by D&A (BDN-DA-01), CL (P74/P75). Not Quality.

### 5.5 SR Pipeline Health

Quality OS Service Resolution domain requires healthy SR pipeline.
- **Emitter:** SRS (SR OS service). SRS emits SRS_HEALTHY_WINDOW_CONFIRMED per evaluation window.
- **Consumer:** QS (Quality OS service). QS consumes it as a prerequisite for Service Resolution domain scoring.
- Conditions for emission: complaint intake operational, resolution signals received, no systemic SRS outage detected.

If SRS health cannot be confirmed → Service Resolution domain score may be flagged as degraded (not INSUFFICIENT_DATA — partial measurement possible from available signals).

**Complaint volume anomaly:**
IF complaint_count = 0 AND zone/CSP historically non-zero → emit COMPLAINT_VOLUME_ANOMALY_FLAG.
Feeds Visibility/RMS ONLY. **Must NOT influence Enforcement.** **Must NOT influence Compensation.** Dashboard alert for ops review.

Full enforcement-grade suppression detection deferred to V2-01 (Sep 2026).

### 5.6 Simultaneous Domain Breaches

Quality OS emits per-domain signals independently (INV-QUAL-05). When multiple domains breach threshold in the same cycle, Quality OS does NOT merge or blend them. Each domain event is emitted separately.

**Build spec guardrail:** Enforcement OS must deterministically collapse simultaneous domain signals to a single posture. Within performance track, most severe domain state wins. No order-of-arrival dependence. Severity order: NON_COMPLIANT > AT_RISK > COMPLIANT.

### 5.7 SERVICE_RESOLUTION Domain — Measurement Rules

SERVICE_RESOLUTION domain measures CSP-attributed complaint resolution quality using COMPLAINT_RESOLUTION_SIGNAL as the authoritative input.

| Rule | Definition |
|---|---|
| **SR-M-01: Attribution** | A signal contributes to a CSP's SERVICE_RESOLUTION score only if: executor_type = CSP AND csp_id is non-null. executor_type = PLATFORM complaints are excluded from CSP SLA — they are system failures, not CSP execution failures. |
| **SR-M-02: Outcome scoring** | RESOLVED = positive outcome. UNRESOLVABLE = negative outcome. Both enter the measurement window. |
| **SR-M-03: Resolution time** | complaint_resolution_minutes is the primary SLA metric. SLA window defined by SPR parameter — Quality OS SLA thresholds govern what constitutes AT_RISK vs NON_COMPLIANT. |
| **SR-M-04: Pattern detection** | escalation_count > 0 is a pattern signal. Quality OS tracks escalation rate per CSP over rolling window. Repeated high escalation_count contributes to CAPABILITY_INTERVENTION pattern detection. |
| **SR-M-05: Verification parity** | In v1, all RESOLVED outcomes are weighted equally regardless of verification_method (SYSTEM_VERIFIED / CUSTOMER_CONFIRMED / TIMEOUT_AUTO_RESOLVED). This policy may evolve in a future Quality OS amendment. |
| **SR-M-06: Signal completeness** | Quality OS must receive exactly one COMPLAINT_RESOLUTION_SIGNAL per complaint. Missing signals are a data integrity failure — Quality OS should alert on gaps in signal sequence (complaint_id gaps within a connection_id partition). |
| **SR-M-07: REDIRECTED exclusion** | REDIRECTED complaints do not emit COMPLAINT_RESOLUTION_SIGNAL. Quality OS must not treat their absence as a negative signal. |

---

## Section 6: System Lever Inventory

Quality OS has a deliberately narrow lever set. Its primary job is truth production, not action. Most consequences are triggered in downstream OSes via cross-OS writes.

| Lever ID | Description | Trigger | Scope | Reversibility |
|---|---|---|---|---|
| QUAL_LEVER_DOMAIN_EVAL | Evaluate domain metrics against thresholds and produce domain state. | Automatic: end of each evaluation window [P01]. | Per CSP, per domain, per connection base. | N/A — evaluation is continuous. States update each window. |
| QUAL_LEVER_COMPOSITE_CALC | Derive composite SLA state from domain states. | Automatic: after any domain state change. | Per CSP. | N/A — composite recalculates on every domain change. |
| QUAL_LEVER_RECOVERY_TRACK | Track consecutive compliant windows during recovery. | Automatic: when CSP enters Recovery state. | Per CSP. | Recovery counter resets if any domain degrades during recovery window. |
| QUAL_LEVER_ENABLEMENT_FLAG | Flag CSP for enablement availability (At Risk) or mandatory enablement (Non-Compliant). | Domain state = AT_RISK or NON_COMPLIANT. | Per CSP, per domain. | Flag clears when domain returns to Compliant. |
| QUAL_LEVER_EVAL_SUSPEND | Suspend domain evaluation when connection count is below minimum [P12]. | Automatic: connection count < [P12]. | Per CSP, per domain. | Evaluation resumes when connection count ≥ [P12]. |
| QUAL_LEVER_METRIC_PUBLISH | Publish role-appropriate domain metrics to Data Access & Dashboard OS continuously. Payload per domain: (1) current metric value, (2) applicable threshold, (3) trend direction (↑/↓/→). NOT raw telemetry internals, routing math, rank, comparative CSP data, or consequence timing. | Continuous: updates at system-defined cadence (near-real-time or daily). | Per CSP, per domain. Dashboard is primary surface. | N/A — continuous. Visibility is always on. |
| QUAL_LEVER_VISIBILITY_DELAY | Enforce a delay window [P15] between state change appearing on CSP dashboard and downstream consequence triggers (routing, compensation, enforcement) activating. Creates the self-correction window. | Automatic: on any non-integrity state change. | Per CSP. | N/A. FPV/integrity events bypass this delay. |

7 levers. Within OSTF §4.5 cap of 10.

Lever Boundary: Quality OS does not taper routing, pause bonus, trigger enforcement, or initiate exit. It produces states and makes truth visible. Other OSes act.

### 6.2 Enablement Design (Visibility-Before-Consequence)

Enablement is not a consequence. It is a self-correction resource.

| SLA State | Enablement Status | Design Rationale |
|---|---|---|
| Compliant | Always accessible. CSP can browse enablement resources proactively. | Pull: CSPs who want to improve can do so without waiting for a problem. |
| At Risk | Available + highlighted on dashboard. No mandatory flag. No push notification about enablement. | Self-correction: CSP sees degraded domain + enablement link. System does not push. CSP pulls. |
| Non-Compliant | Mandatory. System requires completion of domain-specific enablement before recovery window begins counting. | Consequence: at this severity, the system requires action. This is the only state where enablement is system-mandated. |
| Recovery | Recovery progress visible: 'N of [P10]/[P11] compliant windows completed.' Enablement remains accessible. | Trajectory: CSP sees self-correction working. System confirms progress without congratulation. |

Enablement Rule: 'Help as punishment' trains avoidance. Enablement must be accessible by default and mandatory only at Non-Compliant.

### 6.3 Visibility Abstraction: What CSPs See

The dashboard publishes three facts per domain. No interpretation, no prediction, no consequence timeline.

| Published | Example | Why This, Not More |
|---|---|---|
| Current metric value | Service Stability: 94.2% | Factual. CSP can connect to their operational reality. |
| Applicable threshold | Threshold: 95% | CSP knows the standard. No mystery about what 'good' means. |
| Trend direction | ↓ (declining) | CSP sees trajectory without the system predicting outcomes. |

What is explicitly NOT published:

| Excluded | Why |
|---|---|
| Days-to-breach projection | Creates false precision. Invites 'I have 3 days to fix this' complacency and edge-riding. |
| Consequence countdown | Publishing when consequences fire turns visibility into a threat timer. Breaks pull. |
| Evaluation window math | Pattern-based logic is not for CSP optimization. CSP should improve quality, not game window boundaries. |
| Comparative rank or percentile | P8 / INV-QUAL-03. No CSP comparison. |
| Routing or payout impact | These belong to Allocation and Compensation OSes. Quality publishes truth, not consequences. |

Visibility Test: If a CSP can see enough to self-correct but not enough to game evaluation windows or consequence timing, the abstraction is correct.

### 6.4 Pull Ratio — Structural Health Metric

Pull Ratio is defined canonically in OSTF §7.6. This section declares Quality OS-specific application only.

| Quality OS Application | Detail |
|---|---|
| Scope | Measured per quality domain, per evaluation cycle. Aggregated monthly. |
| Review Threshold [P16] | If Pull Ratio < [P16] for 2 consecutive cycles, visibility design review is triggered. P16 is a Quality OS calibration parameter. |
| Review Action | Fix dashboard visibility and enablement actionability. Do not tighten enforcement thresholds. |
| Reporting | Monthly to Founder alongside SCL compliance summary. |

Pull Ratio is diagnostic, not punitive. If it drops, the system is failing the CSP, not the other way around.

---

## Section 7: State Transition Logic

### 7.1 Domain-Level Transitions

| From | To | Trigger | Condition | Window | Human Role |
|---|---|---|---|---|---|
| COMPLIANT | AT_RISK | Domain metric crosses At Risk threshold. | Service Stability: uptime < [P03]. Service Resolution: breaches ≥ [P06]. Installation Quality: rework rate ≥ [P08]. | [P01] rolling | None |
| AT_RISK | NON_COMPLIANT | Domain metric crosses Non-Compliant threshold. | Service Stability: uptime < [P04]. Service Resolution: breaches ≥ [P07]. Installation Quality: rework rate ≥ [P09]. | [P01] rolling | None |
| AT_RISK (chronic) | NON_COMPLIANT | Composite AT_RISK has persisted beyond the domain-specific chronic window. No domain crossed NON_COMPLIANT threshold, but sustained degradation warrants escalation. | Composite state = AT_RISK for ≥ min(P17-SS, P17-SR, P17-IQ, P17-CE) consecutive evaluation windows, evaluated against degraded domains only. Combining rule: if multiple domains degraded, use minimum P17 among them (multi-domain mediocrity gets shortest tolerance). Counter evaluation: P17 counters are tracked per domain independently. The combining rule references each domain's active counter value, not theoretical window count. If P18 suspended IQ evaluation for several windows, IQ counter will be behind SS counter. P18 guard: IQ evaluation windows where installs < P18 are suspended and do not count toward P17-IQ. | min(P17-x) × [P01] | None — P17 family solved at truth layer to prevent permanent mediocrity plateau |

P17 Counter Rule: P17 chronic counters increment only in evaluation windows where composite state is AT_RISK. RECOVERY windows do not count toward P17. If a CSP alternates between AT_RISK and RECOVERY without reaching COMPLIANT, the P17 counter pauses during RECOVERY and resumes on AT_RISK re-entry. Only COMPLIANT resets the counter to zero. Per-domain counter independence: P17 counters are evaluated per domain independently (P17-SS, P17-SR, P17-IQ, P17-CE). The combining rule min(P17-x) references each domain's active counter value, not theoretical window count. If P18 suspends IQ evaluation for several windows, the IQ counter will be behind other domains — this is correct behavior. P17 counters must not increment for any domain during ZERO_BASE windows.

Enforcement Interaction: P17-triggered NON_COMPLIANT produces the same QUAL_STATE_NON_COMPLIANT as threshold-breach NON_COMPLIANT. Enforcement OS consumes it identically — E02 consecutive window counter starts on the NON_COMPLIANT state, regardless of cause. No special handling for chronic vs threshold-breach. Same state, same downstream consumption. Enforcement counter reset rule applies: counters reset on COMPLIANT only; RECOVERY freezes count.

| From | To | Condition | Metric Threshold | Window | Triggers Emitted |
|---|---|---|---|---|---|
| COMPLIANT | NON_COMPLIANT | Domain metric crosses Non-Compliant threshold directly. | Same conditions as AT_RISK → NON_COMPLIANT. Severe degradation can skip At Risk. | [P01] rolling | None |
| AT_RISK | COMPLIANT | Domain metric returns above Compliant threshold and sustains. | Domain metric ≥ Compliant threshold for [P10] consecutive windows. | [P10] × [P01] | None |
| NON_COMPLIANT | AT_RISK | Domain metric improves above Non-Compliant threshold but remains below Compliant. | Domain metric > Non-Compliant threshold for [P11] consecutive windows. Domain metric still < Compliant threshold. | [P11] × [P01] | None |
| NON_COMPLIANT | COMPLIANT | Domain metric returns above Compliant threshold and sustains. | Must pass through Recovery state at composite level. Domain metric ≥ Compliant threshold for [P11] + [P10] consecutive windows. | ([P11] + [P10]) × [P01] | None |

### 7.2 Composite SLA Transitions

| From | To | Trigger | Condition | Human Role |
|---|---|---|---|---|
| COMPLIANT | AT_RISK | Domain state(s) degrade. | [P13] or more domains = AT_RISK AND zero domains = NON_COMPLIANT | None |
| COMPLIANT | NON_COMPLIANT | Domain state(s) degrade severely. | Any 1 domain = NON_COMPLIANT OR [P14] domains = AT_RISK | None |
| AT_RISK | NON_COMPLIANT | Domain state(s) degrade further. | Any 1 domain = NON_COMPLIANT OR [P14] domains = AT_RISK | None |
| AT_RISK (chronic) | NON_COMPLIANT | Composite AT_RISK persists beyond domain-specific chronic window. | AT_RISK sustained for ≥ min(P17-SS, P17-SR, P17-IQ, P17-CE) among degraded domains. P18 guard applies to IQ windows. | None |
| AT_RISK | RECOVERY | All domains improve to Compliant thresholds. | All domains = COMPLIANT thresholds. Recovery window begins counting. | None |
| NON_COMPLIANT | RECOVERY | All domains improve to Compliant thresholds. | All domains = COMPLIANT thresholds. Recovery window begins counting. | None |
| RECOVERY | COMPLIANT | Recovery window completes without regression. | [P10] consecutive compliant windows sustained. No domain regresses during window. | None |
| RECOVERY | AT_RISK | Domain regresses during recovery window. | Any domain drops below Compliant threshold during recovery. | None |
| RECOVERY | NON_COMPLIANT | Domain drops to Non-Compliant during recovery. | Any domain reaches NON_COMPLIANT during recovery. | None |

Transition Test: Every transition is system-triggered. No transition has a human decision gate. If the founder is unavailable for 30 days, every transition still fires correctly.

---

## Section 8: Consequence Mapping

When composite SLA state changes, Quality OS writes triggers to downstream OSes. Quality OS does not execute consequences — it declares state changes that other OSes consume.

| State Change | Writes To | Trigger ID | Effect |
|---|---|---|---|
| COMPLIANT → AT_RISK | Enforcement & FPV OS | QUAL_TRIGGER_PATTERN_WATCH | Enforcement begins pattern monitoring for this CSP. No action yet. |
| COMPLIANT → AT_RISK | Compensation OS | QUAL_TRIGGER_BONUS_REVIEW | Bonus eligibility flagged for review at next cycle boundary. |
| ANY → NON_COMPLIANT | Enforcement & FPV OS | QUAL_TRIGGER_ENFORCE_EVAL | Enforcement evaluates whether pattern thresholds are met for system consequence. |
| ANY → NON_COMPLIANT | Demand & Allocation OS | QUAL_TRIGGER_ROUTING_SIGNAL | Routing exposure moves to TAPERED. (Symbolic — math defined in Allocation OS.) |
| ANY → NON_COMPLIANT | Compensation OS | QUAL_TRIGGER_BONUS_PAUSE | Bonus eligibility paused. Resumes when state returns to Compliant. |
| ANY → NON_COMPLIANT | Capability Development OS | QUAL_TRIGGER_ENABLEMENT_MANDATORY | Mandatory enablement activated for degraded domains. |
| NON_COMPLIANT → RECOVERY | Enforcement & FPV OS | QUAL_TRIGGER_PATTERN_HOLD | Enforcement holds — no new consequences during recovery window. |
| NON_COMPLIANT → RECOVERY | Demand & Allocation OS | QUAL_TRIGGER_ROUTING_HOLD | Routing exposure held at current level during recovery. No further taper, no expansion. |
| RECOVERY → COMPLIANT | Demand & Allocation OS | QUAL_TRIGGER_ROUTING_RESTORE | Routing exposure eligible to return to FULL. (Timing per Allocation OS logic.) |
| RECOVERY → COMPLIANT | Compensation OS | QUAL_TRIGGER_BONUS_RESUME | Bonus eligibility resumes. |
| RECOVERY → COMPLIANT | Enforcement & FPV OS | QUAL_TRIGGER_PATTERN_CLEAR | Enforcement pattern watch cleared for this CSP. |
| No change (sustained NON_COMPLIANT) | Exit OS | QUAL_TRIGGER_B1_SIGNAL | Sustained Non-Compliant state feeds B1 viability assessment. (Threshold per Exit OS.) |
| (Continuous — no state change required) | Data Access & Dashboard OS | QUAL_TRIGGER_METRIC_PUBLISH | Continuous metric visibility: domain values, trend, distance-to-threshold. Role-appropriate per P8. Dashboard is the primary self-correction surface. |

Quality OS writes to 6 OSes: Enforcement, Compensation, Demand & Allocation, Capability Development, Exit, Data Access. Exceeds OSTF §7.5 cap of 4. Justified: Quality OS is the truth-production layer — every OS that acts on execution quality depends on it. Data Access is the visibility surface that enables pull.

OSTF §7.5 Compliance: Founder review invoked; exception approved for Quality OS as upstream truth layer. 6 write dependencies are structurally necessary and cannot be reduced without distributing truth production (which creates worse fragility).

### 8.1 High-Centrality Node Declaration

Quality OS is the single highest-centrality node in the system graph. If Quality misfires, Enforcement misfires, routing misfires, compensation misfires, and exit misfires. This is accepted as structurally necessary — centralizing truth production is less fragile than distributing it. But it carries a non-negotiable consequence:

Calibration Discipline (per OSTF §5.1 High-Centrality Exception): Quality OS calibration mode must run for a minimum of 6 evaluation cycles (3x the 2-cycle default) before transitioning to Autonomous. During calibration, Founder approves thresholds, not individual cases.

Parameter Stability Rule: If any Quality OS parameter change causes >15% shift in downstream trigger volume across Enforcement, Compensation, or Allocation sustained for 2 consecutive evaluation windows, the parameter reverts and Quality OS re-enters calibration for that parameter. Single-cycle spikes during calibration are expected and do not trigger revert — only sustained shifts indicate unintended cascade.

### 8.2 Visibility-Before-Consequence (VBC) Implementation

Per OSTF system-wide invariant, non-integrity consequences are delayed by [P15] after the state change becomes visible on the CSP dashboard. During this window:

| What Happens | What Does NOT Happen |
|---|---|
| CSP sees new SLA state on dashboard immediately. | Enforcement does not evaluate the state change yet. |
| CSP sees domain metric + trend + threshold distance. | Routing exposure does not change yet. |
| CSP can access enablement resources. | Bonus eligibility does not pause yet. |
| Self-correction is possible. | No push notification about consequences. |

After [P15] expires, all downstream triggers fire per Section 8. The delay window is the pull mechanism — it gives truth time to produce self-correction before the system acts.

Exception: FPV / integrity events bypass the visibility delay. QUAL_TRIGGER_B1_SIGNAL (sustained Non-Compliant feeding Exit OS) is not delayed — it is a slow signal that accumulates over multiple evaluation windows, not a single-event trigger.

P15 Bounding Constraint: P15 must be strictly less than P01 (evaluation window). If P15 ≥ P01, the delay overlaps the evaluation window and consequences can never fire within the same cycle — the system becomes toothless. P15 must also be ≥ one CSP action cycle (time to check dashboard + take one corrective action, e.g. dispatch technician, restart equipment, complete enablement). Design range: P15 = 20–40% of P01.

Consequence Boundary: Quality OS declares state changes and makes truth visible. It does not decide what routing taper means, what bonus pause means, or what enforcement action applies. Those decisions belong to the consuming OSes.

---

## Section 9: Cross-OS Interfaces

### 9.1 Reads-From

| Source OS | State / Event ID | What Quality OS Uses It For | Dependency Type |
|---|---|---|---|
| (System Telemetry) | NetBox uptime pings, Speed/latency measurements | Service Stability domain: raw signal for uptime and connectivity assessment. | Input |
| Support & Resolution Service (SRS) | COMPLAINT_RESOLUTION_SIGNAL | Service Resolution domain: CSP-attributed complaint resolution quality measurement. Primary input per SR-M-01 through SR-M-07. | Input |
| Support & Resolution Service (SRS) | SRS_HEALTHY_WINDOW_CONFIRMED | SR pipeline health confirmed for eval window. QS uses as prerequisite for Service Resolution domain scoring. | Condition |
| Support & Resolution Service (SRS) | COMPLAINT_RECLASSIFIED_TO_PLATFORM | Forward-effective SLA correction: if same eval window, remove complaint from CSP Service Resolution domain count. If eval window already closed, credit in next window. No retroactive score mutation. | Input |
| (Installation Workflow / CL OS) | INSTALL_EVENT_COMPLETE, INSTALL_EVENT_REWORK | Installation Integrity domain: first-time-right rate, on-time installation, and rework detection. | Input |
| (Customer App) | CUSTOMER_RATING_SUBMITTED | Complaint Experience domain: customer rating signal. | Input |
| Demand & Allocation OS | DECLINE_PATTERN | SR and IQ domain: decline pattern signals as quality measurement input | Input |
| Demand & Allocation OS | ALLOC_STATE_CONNECTION_COUNT | Evaluation precondition: minimum connection count [P12] must be met before domain evaluation activates. | Condition |
| Customer Lifecycle OS | CL_CONNECTION_DEACTIVATED | Mid-window deactivation: triggers proportional participation count adjustment. | Input |

Note: Some input sources (System Telemetry, Installation Workflow, Customer App) are not yet fully formalized as OSes. Quality OS reads their signals directly from system infrastructure. When these are formalized, interface contracts will be updated.

### 9.2 Writes-To

See Section 8 (Consequence Mapping) for complete writes-to declarations. Summary:

| Target OS | Trigger Count | Nature |
|---|---|---|
| Enforcement & FPV OS | 4 triggers | Pattern watch, enforce eval, pattern hold, pattern clear |
| Compensation OS | 3 triggers | Bonus review, bonus pause, bonus resume |
| Demand & Allocation OS | 3 triggers | Routing signal (taper), routing hold, routing restore |
| Capability Development OS | 1 trigger | Mandatory enablement |
| Exit OS | 1 trigger | B1 viability signal (sustained Non-Compliant) |
| Data Access & Dashboard OS | 1 continuous | QUAL_TRIGGER_METRIC_PUBLISH: domain metrics, trend, distance-to-threshold. Visibility surface for pull. |

Additional outbound events:

| Event | Class | Emitter | Description |
|---|---|---|---|
| QUAL_STATE_COMPLIANT | Fact | QS | Explicit assertion of return to compliant quality state per SLA domain. Emitted once per domain per cycle when transitioning from AT_RISK or NON_COMPLIANT back to COMPLIANT. Not emitted for domains already COMPLIANT. Required by RMS Spec v1.0 read-layer assertion boundary rule (RM-06). |
| QUAL_STATE_AT_RISK | Fact | QS | CSP quality state transitioned to AT_RISK for an SLA domain. |
| QUAL_STATE_NON_COMPLIANT | Fact | QS | CSP quality state transitioned to NON_COMPLIANT for an SLA domain. |
| TELEMETRY_RELIABILITY_BREACH | Fact | QS | Telemetry coverage below threshold. Window = INSUFFICIENT_DATA. Consumed by Enforcement (excluded), Compensation (excluded), Visibility ("measurement incomplete"). |
| COMPLAINT_VOLUME_ANOMALY_FLAG | Fact | QS | Zero complaints where historically non-zero. **Visibility only — must NOT feed Enforcement or Compensation.** |

**QUAL_STATE_COMPLIANT Payload Contract:**

| Field | Type | Required | Source | Notes |
|---|---|---|---|---|
| csp_id | String | Yes | Quality OS SLAStateStore | CSP returning to compliant state |
| zone_id | String | Yes | Quality OS SLAStateStore | Zone of assessment |
| sla_domain | Enum: INSTALLATION_INTEGRITY / SERVICE_RESOLUTION / SERVICE_STABILITY / COMPLAINT_EXPERIENCE | Yes | Quality OS §3 | SLA domain for which COMPLIANT is asserted |
| measurement_cycle | String | Yes | Quality OS cycle clock | Cycle in which COMPLIANT state is assessed |
| prior_state | Enum: AT_RISK / NON_COMPLIANT | Yes | Quality OS SLAStateStore | Quality state in the immediately prior cycle |
| compliant_since | ISO-8601 UTC | Yes | Quality OS assessment timestamp | Timestamp at which QS assessed COMPLIANT for this cycle |
| assessed_at | ISO-8601 UTC | Yes | Quality OS assessment timestamp | Timestamp of the assessment event emission |

**QUAL_STATE_COMPLIANT Consumers:**
- **RMS** — `CSP_QUALITY_VIEW`: updates projection to COMPLIANT for (csp_id, sla_domain) upon receipt.
- **ES (Enforcement Service)** — advisory input: if enforcement posture was elevated due to quality non-compliance, ES may consume this event to evaluate posture recalculation. ES remains authoritative for enforcement posture decisions.

**Replay behavior:** FACT. Reconstruct COMPLIANT state by replaying all `QUAL_STATE_*` events in cycle order for a given (csp_id, sla_domain). The final state for any domain is determined by the most recent QUAL_STATE_* event in the replay sequence.

**State transition semantics for event emission:**
```
COMPLIANT → AT_RISK         → emit QUAL_STATE_AT_RISK
AT_RISK   → NON_COMPLIANT   → emit QUAL_STATE_NON_COMPLIANT
NON_COMPLIANT → COMPLIANT   → emit QUAL_STATE_COMPLIANT
AT_RISK   → COMPLIANT       → emit QUAL_STATE_COMPLIANT
```
COMPLIANT → COMPLIANT (no transition): no event emitted.

### 9.3 Circularity Assessment

| Pair | Direction | Circular? | Mechanism |
|---|---|---|---|
| Quality ↔ Enforcement | Quality writes SLA states → Enforcement. Enforcement does NOT write back to Quality. | No | One-directional. Enforcement consumes Quality truth but does not modify it. |
| Quality ↔ Allocation | Quality writes routing signal → Allocation. Allocation writes connection count → Quality. | Yes | Cycle-breaking: Quality reads connection count as a precondition (P12), not as a state trigger. Allocation reads Quality signals as routing inputs. Different evaluation windows. No same-cycle feedback. |
| Quality ↔ Compensation | Quality writes bonus triggers → Compensation. Compensation does NOT write back to Quality. | No | One-directional. |

One circular dependency (with Allocation OS). Cycle-breaking mechanism declared: different evaluation purposes, different windows, no real-time feedback.

---

## Section 10: Invariants

| ID | Invariant | Protects |
|---|---|---|
| INV-QUAL-01 | No event-level punishment. Quality is assessed over patterns within evaluation windows, never on single incidents. | P6: Enforcement must be pattern-based, not reactive. |
| INV-QUAL-02 | No moral judgment. States are structural labels (Compliant, At Risk, Non-Compliant), not character assessments. | PCA §2 Principle 7: Dignity Without Indulgence. |
| INV-QUAL-03 | No CSP comparison. Quality OS evaluates each CSP against absolute thresholds, never relative to other CSPs. | P8: Information Asymmetry. No ranking, no percentile. |
| INV-QUAL-04 | No human-triggered state transitions. All transitions are system-computed from telemetry and workflow signals. | OSTF §5: Automation framework. |
| INV-QUAL-05 | No domain blending. Each domain produces independent state. Domains do not average, weight-mix, or net against each other. Enforcement collapses to single posture downstream. | Structural clarity: downstream OSes must know which domain is degraded. |
| INV-QUAL-06 | No retroactive state changes. Evaluation applies to the current window. Past states are immutable. | P6: Governance must be forward-effective. |
| INV-QUAL-07 | Quality OS does not act. It produces truth. Routing, compensation, enforcement, and exit consequences are owned by their respective OSes. | OSTF §12: Non-Goals. |
| INV-QUAL-08 | Visibility before consequence. For non-integrity state changes, truth must be visible to the CSP (dashboard metric + trend + threshold distance) for [P15] before downstream consequences activate. Self-correction is the primary path. | OSTF VBC System-Wide Invariant. |
| INV-QUAL-09 | Chronic AT_RISK cannot persist indefinitely. The system must resolve to either COMPLIANT recovery or NON_COMPLIANT chronic escalation within domain-specific P17 windows. No CSP remains in limbo. | P17 family (P17-SS, P17-SR, P17-IQ, P17-CE). Combining rule: minimum among degraded domains. |
| INV-QUAL-10 | Installation Quality domain evaluation is suspended when installation sample count falls below P18 in an evaluation window. Suspended windows do not count toward P17-IQ. Prevents statistical unfairness from low-volume signal. | P18 Installation Sample Minimum. Analogous to P12 connection minimum but domain-specific for IQ. |
| INV-QU-18 | Telemetry Is Prerequisite. No domain score may be computed from incomplete telemetry. INSUFFICIENT_DATA windows produce no quality signal. This is a measurement safeguard, not a CSP protection — it prevents false signals in both directions. | Telemetry reliability gate (P_QU_TELEMETRY_MIN_COVERAGE, P_QU_MAX_CONTIGUOUS_GAP). |
| INV-QU-19 | Anomaly Flag Is Visibility Only. COMPLAINT_VOLUME_ANOMALY_FLAG must not influence Enforcement posture, Compensation economics, or Quality domain scores. It is a monitoring signal. Any system that consumes this flag for governance decisions violates this invariant. Full suppression detection is V2-01. | BDN-QU-03. Monitoring signal boundary. |

Each invariant anchors to a primitive, PCA principle, or OSTF constraint. Per OSTF §4.9 Invariant Validation Gate.

---

## Section 11: Message Block Hooks

State IDs that require PCA-compliant Message Blocks before Quality OS can communicate them to CSPs.

| State ID | Communication Required | PCA §9 Guardrails |
|---|---|---|
| QUAL_STATE_COMPLIANT | Dashboard only. No push. | May publish domain state. May NOT praise or congratulate. |
| QUAL_STATE_AT_RISK | Dashboard + push (once per window). | May state domain below threshold. May NOT warn, threaten, or compare. |
| QUAL_STATE_NON_COMPLIANT | Dashboard + push (once). Enablement link. | May state domain crossed severe threshold. May NOT blame, grade, or use moral language. |
| QUAL_STATE_RECOVERY | Dashboard + push (once). | May state SLA returned to [state] after [N] compliant windows. May NOT congratulate or use 'promoted back.' |
| QUAL_DOMAIN_STATE_AT_RISK | Dashboard per-domain detail. | May state specific domain and threshold. May NOT interpret cause. |
| QUAL_DOMAIN_STATE_NON_COMPLIANT | Dashboard per-domain detail + mandatory enablement flag. | May state specific domain. May NOT suggest negotiation or soften. |

Hook Rule: No Quality OS state may be communicated to a CSP without a registered Message Block per MBTF (Addendum 1).

---

## Section 12: Partner-Facing Policy Surface

### 12.1 What Partners See

Partners see their SLA state (composite and per-domain) on the dashboard. They see which domain is degraded. They see the threshold definition (what 'Compliant' means). They see enablement availability. They see recovery status and window progress.

### 12.2 What Partners Do Not See

Partners do not see: other CSPs' states or comparative data. Exact telemetry algorithms. Downstream consequences (routing, bonus, enforcement) — those are communicated by their respective OSes, not by Quality OS. Pattern detection logic internals. Recovery window countdown in specific days (only 'N consecutive compliant windows').

### 12.3 PCA Compliance

All partner-facing Quality OS text must pass PCA §8 anti-contamination tests. Vocabulary per PCA §3: 'SLA state' not 'rating', 'score', or 'grade.' Tone per PCA §4: Neutral-Professional. No warmth, no encouragement, no disappointment.

---

## Section 13: Non-Goals

Quality OS explicitly does not:

| Exclusion | Owned By |
|---|---|
| Define routing allocation math or exposure bands | Demand & Allocation OS |
| Define payout amounts, bonus eligibility tiers, or carry fees | Compensation OS |
| Define enforcement actions, suspension triggers, or FPV classification | Enforcement & FPV OS |
| Define exit triggers or viability thresholds | Exit OS |
| Define communication copy or message templates | PCA + Message Blocks |
| Rank, compare, or percentile CSPs against each other | Not owned by any OS. Explicitly prohibited (INV-QUAL-03). |
| Diagnose causes of quality degradation | Capability Development OS |
| Set service-level promises to customers | Customer Lifecycle OS |

Non-Goal Test: Quality OS produces execution truth. If it's not truth production, it's not Quality OS's job.

---

## Section 14: Trade-offs Accepted

Quality OS makes the following explicit trade-offs. These are design decisions, not compromises. Each has a guardrail metric and a flip trigger.

| Trade-off | We Choose | We Give Up | Why Acceptable | Guardrail Metric | Flip Trigger |
|---|---|---|---|---|---|
| Stability vs Responsiveness | Pattern-based evaluation over multi-day windows. | Fast detection of single-event failures. | Single events create noise and false positives. Patterns reveal structural quality. Integrity events (FPV) bypass this via Enforcement OS. | False positive rate; oscillation rate (CSPs bouncing between states). | If >20% of state changes reverse within 1 evaluation window, windows are too short or thresholds are wrong. |
| Visibility vs Gaming Risk | Publish metric value + threshold + trend. No consequence timing, no evaluation window math. | Full transparency of system internals. | CSPs need enough to self-correct. Publishing consequence timing creates edge-riding. Evaluation logic is for the system, not for optimization. | Gaming indicators: % CSPs hovering within 1% of threshold for >2 consecutive windows. | If gaming indicator >15%, the abstraction layer is leaking. Revisit what is published. |
| Pull vs Control | Visibility-first self-correction path with [P15] delay before consequences. | Immediate management response to degradation. | Pull produces sustainable behavior change. Reactive control produces compliance-then-reversion. Pull Ratio measures effectiveness. | Pull Ratio [P16]. | If Pull Ratio < [P16] for 3+ cycles, visibility or actionability is fundamentally broken. Redesign dashboard, not enforcement. |
| Longer Windows vs Faster Consequences | Evaluation windows long enough to produce pattern signal. | Consequences firing within days of degradation. | Short windows create noise. VBC delay [P15] provides agency. Sustained degradation is caught within 2 windows. | Time-to-detection for genuine quality failures. | If genuine degradation persists undetected for >3 evaluation windows, windows are too long or thresholds too generous. |
| No Comparison vs Competitive Pressure | Each CSP evaluated against absolute thresholds. No ranking. | Peer pressure as a motivational tool. | Ranking creates gaming, politics, and information asymmetry violations (P8). Absolute thresholds create clarity. | CSP comprehension test: can a CSP predict their state without calling support? | If >30% of CSPs cannot explain their own SLA state, the threshold design is too opaque. |
| Centralized Truth vs Distributed Resilience | Quality OS as single truth-production layer writing to 6 OSes. | Distributed quality signals per consuming OS. | Centralized truth prevents inconsistency. Distributed signals create contradictions. Fragility mitigated by extended calibration (6 cycles) and parameter stability rule. | Downstream trigger volume shift after parameter changes. | If >15% downstream trigger shift sustained for 2 consecutive cycles from any single parameter change, the centralization risk has materialized. Re-calibrate. |

Trade-off Discipline: These are not aspirations. They are documented consequences of architectural choices. If a guardrail metric breaches, the trade-off is reviewed. If a flip trigger fires, the trade-off is reconsidered structurally.

---

## Determinism Certification

DETERMINISM CERTIFICATION
This OS has no discretionary transitions and no manual decision
gates in Autonomous Mode. All state changes are system-triggered.
Humans verify inputs only. Humans do not decide outcomes.

Signed: ____________________
Date:   ____________________
Mode:   Calibration (transitions to Autonomous after minimum 6 evaluation cycles per OSTF §5.1 High-Centrality Exception)

---

## Version History

| Version | Date | Status | Changes | Author |
|---|---|---|---|---|
| v1.6 | — | LOCKED | Base document. P17 Counter Rule clarified: counters are per-domain independent. Combining rule min(P17-x) references each domain's active counter, not theoretical window count. P18 suspension of IQ counter is correct behavior. | — |
| v1.7 | 2026-03-07 | LOCKED | Additive amendment. Added `QUAL_STATE_COMPLIANT` Fact event — explicit assertion of return to compliant quality state per SLA domain. Required by RMS Spec v1.0 read-layer assertion boundary rule (Runtime Architecture v1.9 RM-06). No other changes to Quality OS v1.6. | Satyam + Claude |
| v1.8 | 2026-03-15 | LOCKED | COMPLAINT_RESOLUTION_SIGNAL registered as SERVICE_RESOLUTION domain input. SR-M-01 through SR-M-07 measurement rules defined. PLATFORM executor exclusion from CSP SLA locked. Verification parity rule for v1 locked. | Satyam + Claude |
| v1.9 | 2026-03-19 | LOCKED | Amendment: (1) Telemetry gap → INSUFFICIENT_DATA per BDN-QU-01 — 3 params, TELEMETRY_RELIABILITY_BREACH event, INV-QU-18. (2) Mid-window deactivation per BDN-QU-02 — participation count, no retroactive invalidation. (3) SR pipeline health + anomaly flag per BDN-QU-03 — SRS_HEALTHY_WINDOW_CONFIRMED, COMPLAINT_VOLUME_ANOMALY_FLAG (visibility only, INV-QU-19). (4) 4-domain definition per BDN-QU-04 — Installation Integrity, Service Stability, Service Resolution, Complaint Experience. 7 domain params. (5) Zero base per BDN-QU-05 — NOT_EVALUABLE_ZERO_BASE, explicit downstream ignore rules. (6) Zone calibration per BDN-QU-06 — ZC-differentiated thresholds. (7) Simultaneous breach guardrail per BDN-QU-07. (8) Reclassification consumption per BDN-SR-03 — forward-effective correction. | Satyam + Claude |
| v1.10 | 2026-03-23 | LOCKED | Two amendments: (1) DECLINE_PATTERN — D&A OS DECLINE_PATTERN registered as §9.1 Reads-From input for SR and IQ domain decline pattern signals as quality measurement input. (2) P17-CE — Complaint Experience chronic escalation window added. P17-CE parameter added to parameter table. Chronic escalation combining rule updated from min(P17-SS, P17-SR, P17-IQ) to min(P17-SS, P17-SR, P17-IQ, P17-CE) in §7.1, §7.2, INV-QUAL-09, and P17 Counter Rule. All 4 domains now have independent chronic windows. ESR v2.15 aligned (EVALUATION_CYCLE_CLOSED enum extension). | Satyam + Claude |

---

*Quality OS v1.10 — LOCKED — March 23, 2026 — Wiom Internal*
