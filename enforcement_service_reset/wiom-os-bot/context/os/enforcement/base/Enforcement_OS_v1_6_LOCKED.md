# WIOM
# ENFORCEMENT & FPV OPERATING SYSTEM
## v1.6 — LOCKED

Cluster 2: Integrity & Enforcement | OSTF Compliant (13 Sections)
Status: LOCKED | Effective: March 19, 2026
Parallel lock with: Quality OS v1.4

---

## Parameter Table (Calibration Mode)

All parameters use symbolic IDs. Numeric values are set during calibration. Enforcement evaluation cadence is derived from Quality OS parameters, not independently set.

| Param ID | Name | Description | Value |
|---|---|---|---|
| E01 | Pattern Watch Entry | PATTERN_WATCH enters immediately on first QUAL_STATE_AT_RISK evaluation window. Structural, not tunable. | 1 (fixed) |
| E02 | Restriction Entry | Number of consecutive evaluation windows at QUAL_STATE_NON_COMPLIANT before escalation from PATTERN_WATCH to RESTRICTED. | [___] windows |
| E03 | Pre-Exit Entry | Number of consecutive evaluation windows at QUAL_STATE_NON_COMPLIANT beyond RESTRICTED before PRE_EXIT signal. | [___] windows |
| E04 | FPV Investigation Window | Maximum duration for FPV investigation before resolution is required (days). | [___] days |
| E05 | FPV Suspension Auto-Trigger | Whether FPV_FLAGGED auto-escalates to SUSPENDED after E04 expires without resolution. Boolean. | true / false |
| E06 | Recovery Freeze Behavior | On QUAL_STATE_RECOVERY: Enforcement holds current posture. No further escalation. No rollback. Structural. | HOLD |
| E07 | Recovery Clear Behavior | On QUAL_STATE_COMPLIANT: Enforcement auto-clears to ENF_STATE_CLEAR. No manual reset. No probation. Structural. | AUTO_CLEAR |
| P_FPV_EVIDENCE_WINDOW | FPV Evidence Window | Time window for collecting evidence per EVS before FPV determination. | TBD |
| P_FPV_APPEAL_WINDOW | FPV Appeal Window | Time window for CSP to submit new evidence for re-evaluation. | TBD |

**Parameter Constraint:** Enforcement evaluation cadence is NOT independent. Enforcement consumes Quality evaluation cycles. When Quality updates state per QUAL P01, Enforcement reads the new state. Enforcement never evaluates faster than Quality.

---

## §1. Objective

The Enforcement & FPV OS determines a CSP's eligibility posture based on sustained quality states (performance track) and integrity events (FPV track). It converts Quality truth into participation consequences.

| Dimension | Specification |
|---|---|
| Single failure prevented | CSPs with sustained quality degradation or integrity violations continue operating without consequences. |
| System role | Eligibility posture determination. Enforcement does NOT compute SLA, routing, bonuses, or exit decisions. It emits triggers that downstream OSes consume. |
| Architecture position | Directly downstream of Quality OS. Reads Quality composite states. Emits triggers to Compensation OS, Demand & Allocation OS, Exit OS. Also emits CAPABILITY_RESET_TRIGGERED to CI OS. |

**Design Principle:** Quality produces truth. Enforcement decides eligibility posture. CI OS governs recovery. Allocation decides exposure. Compensation decides payout. Exit decides participation end. Each OS owns one dimension.

---

## §2. Primitive Mapping

| Primitive ID | Primitive Name | Enforcement Application |
|---|---|---|
| P6 | Pattern-Based Enforcement | Core primitive. Evaluates sustained Quality states, not individual events. Escalation is purely pattern-based. |
| P8 | Role-Appropriate Visibility | PATTERN_WATCH is internal. RESTRICTED is visible. PRE_EXIT is internal to Enforcement; Exit OS owns communication. |
| P10 | Exit Easier Than Violation | Pre-exit signal logic is non-punitive. PRE_EXIT triggers B1 viability assessment via Exit OS. PRE_EXIT requires CI_EXIT_RECOMMENDED — CSP must have gone through capability intervention first. |
| P11 | Replaceability | Termination path (FPV) and pre-exit path (performance) implement replaceability. System can remove any CSP through deterministic process. |
| OSTF §4.9 | System-Wide Invariant: Visibility Before Consequence | Not a PCA primitive. VBC is an OSTF system-wide invariant. Performance consequences delayed by Quality P15. FPV bypasses P15. |
| P5 | Deterministic Governance | All transitions are deterministic: same Quality state sequence + same parameters = same outcome. No human discretion. |

---

## §3. State Definitions

Enforcement operates two parallel state machines. They never merge. A CSP can be in one state per track simultaneously.

### 3.1 Performance Track

Reactive to Quality OS composite states. Enforcement never independently detects performance degradation.

| State ID | Label | Meaning | Entry Condition |
|---|---|---|---|
| ENF_STATE_CLEAR | Clear | No enforcement posture. Good standing. | Default. OR QUAL_STATE_COMPLIANT (auto-reset from any performance state). |
| ENF_STATE_PATTERN_WATCH | Pattern Watch | Monitoring mode. No consequences. Internal only. | QUAL_STATE_AT_RISK (immediate, E01 = 1). |
| ENF_STATE_RESTRICTED | Restricted | Active consequence posture. Routing taper, bonus pause. | QUAL_STATE_NON_COMPLIANT for >= [E02] consecutive windows. |
| ENF_STATE_PRE_EXIT | Pre-Exit | Exit OS B1 viability assessment. Requires CI_EXIT_RECOMMENDED. | QUAL_STATE_NON_COMPLIANT sustained for >= [E03] windows beyond RESTRICTED AND CI_EXIT_RECOMMENDED received. |

**PRE_EXIT entry gate:** PRE_EXIT requires CI_EXIT_RECOMMENDED. No bypass. Every CSP that reaches PRE_EXIT has been through CI. If CI was never triggered, CSP cannot be at PRE_EXIT — the degradation path must pass through CI first. This applies to performance-track only. B2 integrity exit bypasses CI entirely.

**Architectural invariant (cross-OS, bilateral):** P101 <= E02. CI intervention threshold (P101) must be set at or below the Enforcement exit trigger threshold (E02). This ensures CI always fires before exit is possible.

### 3.2 Integrity Track (FPV)

Independent detection path. Does NOT consume Quality states. Triggered by fraud, asset damage, safety violations, and other integrity events. Bypasses P15. Bypasses performance ladder entirely.

FPV determination uses the Enforcement Verification Standard (EVS v1.0). FPV is deterministic. EVS defines what constitutes a verified integrity violation. No case-by-case discretion. Evidence must be collected within P_FPV_EVIDENCE_WINDOW. One appeal allowed with new evidence within P_FPV_APPEAL_WINDOW — deterministic re-evaluation only, not negotiation.

| State ID | Label | Meaning | Entry Condition |
|---|---|---|---|
| ENF_STATE_FPV_CLEAR | FPV Clear | No active integrity investigation. Default. | Default. OR investigation resolved with no action. |
| ENF_STATE_FPV_FLAGGED | FPV Flagged | Integrity event detected. Investigation active. Immediate trigger (bypasses P15). | FPV event detected via telemetry, audit, field report, or customer complaint AND meets EVS criteria. |
| ENF_STATE_SUSPENDED | Suspended | Full operational suspension. CSP cannot receive new connections. Existing maintained. | FPV investigation confirms violation per EVS. OR E04 expires without resolution (if E05 = true). |
| ENF_STATE_TERMINATED | Terminated | Permanent exit from network. Irreversible. Triggers B2. | FPV confirmed: severity = CRITICAL. OR suspension exceeds [E04] x 2 without resolution. |

**Architectural Rule:** Performance and integrity consequences supersede per §7.1 precedence rules. Integrity consequences override performance consequences — no redundant stacking.

---

## §4. Risk / Overlay Dimensions

### 4.1 FPV Damage Classification Overlay

| Damage Type | Examples | Recovery Source | Financial Recovery Path | Receiving OS |
|---|---|---|---|---|
| DEVICE_DAMAGE | NetBox breakage, tampering, water damage, theft | NETBOX_DEPOSIT | Claim against deposit. Overflow to wallet. | Compensation OS, Exit OS |
| DISINTERMEDIATION | CSP bypassing Wiom, credential sharing | WALLET | Deduction from wallet. | Compensation OS, Exit OS |
| FRAUD | Billing manipulation, fake installations, credential misuse | WALLET | Wallet freeze + full audit + recovery. | Compensation OS, Exit OS |
| SAFETY | Unsafe installations, electrical hazards | WALLET | Remediation cost deduction. | Compensation OS |
| DATA_MISUSE | Customer data misuse, privacy violations | WALLET | Regulatory liability offset deduction. | Compensation OS, Exit OS |

**Separation Rule:** Enforcement classifies damage type. Enforcement does NOT execute financial recovery. Compensation OS applies deductions. Exit OS includes claims in settlement.

### 4.2 FPV Trigger Payload

| Field | Type | Purpose |
|---|---|---|
| fpv_event_id | Unique ID | Traceability |
| csp_id | CSP identifier | Target |
| fpv_type | DEVICE_DAMAGE / DISINTERMEDIATION / FRAUD / SAFETY / DATA_MISUSE | Damage classification |
| recovery_source | NETBOX_DEPOSIT / WALLET | Which financial instrument to claim against |
| severity | WARNING / SERIOUS / CRITICAL | Escalation speed |
| damage_quantifiable | Boolean | Whether financial amount can be estimated |
| estimated_amount | Number (INR) or null | Estimated loss if quantifiable |
| evidence_reference | Document/photo/telemetry ID | Audit trail |
| integrity_bypass | true (always) | Confirms P15 bypass |
| timestamp | ISO datetime | Event time |

---

## §5. System Lever Inventory

| Lever ID | Name | Type | Track | Description |
|---|---|---|---|---|
| ENF_LEVER_PERF_EVAL | Performance Evaluation | Scheduled | Performance | Reads Quality state at each cycle. Updates enforcement state. |
| ENF_LEVER_PATTERN_ENTRY | Pattern Watch Entry | Automatic | Performance | Enters PATTERN_WATCH on AT_RISK. Structural (E01=1). |
| ENF_LEVER_RESTRICT | Restriction Activation | Automatic | Performance | Enters RESTRICTED. Emits ENFORCE_TRIGGER_RESTRICTION. |
| ENF_LEVER_PRE_EXIT | Pre-Exit Signal | Automatic | Performance | Enters PRE_EXIT. Emits ENFORCE_TRIGGER_PRE_EXIT. Requires CI_EXIT_RECOMMENDED. |
| ENF_LEVER_RECOVERY_HOLD | Recovery Hold | Automatic | Performance | Freezes posture on RECOVERY. No escalation, no rollback. |
| ENF_LEVER_AUTO_CLEAR | Auto-Clear | Automatic | Performance | Resets to CLEAR on COMPLIANT. Full reset. No probation. |
| ENF_LEVER_FPV_FLAG | FPV Flag | Event-driven | Integrity | FPV event per EVS. Enters FPV_FLAGGED. Immediate (P15 bypass). |
| ENF_LEVER_SUSPEND | Suspension | Automatic | Integrity | Enters SUSPENDED. Evidence verification is input only; outcome is automatic. |
| ENF_LEVER_TERMINATE | Termination | Automatic | Integrity | Enters TERMINATED. Irreversible. Triggers B2 exit. |
| ENF_LEVER_FPV_CLEAR | FPV Resolution | Manual (Calibration) / Automatic (Autonomous) | Integrity | Investigation resolved. Returns to FPV_CLEAR if no action warranted. |

Lever count: 10.

---

## §6. State Transition Logic

### 6.1 Performance Track Transitions

| From | To | Condition | Window | Trigger Emitted |
|---|---|---|---|---|
| CLEAR | PATTERN_WATCH | QUAL_STATE_AT_RISK detected. Immediate (E01=1). | 1 x QUAL P01 | None — internal |
| PATTERN_WATCH | RESTRICTED | QUAL_STATE_NON_COMPLIANT for >= [E02] consecutive windows. | [E02] x QUAL P01 | ENFORCE_TRIGGER_RESTRICTION -> Compensation (bonus pause) + Allocation (routing taper) |
| PATTERN_WATCH | CLEAR | QUAL_STATE_COMPLIANT. Auto-clear. | Immediate | None — internal auto-clear |
| RESTRICTED | PRE_EXIT | QUAL_STATE_NON_COMPLIANT for >= [E03] additional consecutive windows beyond RESTRICTED AND CI_EXIT_RECOMMENDED received. | [E03] x QUAL P01 | ENFORCE_TRIGGER_PRE_EXIT -> Exit OS (B1 assessment) |
| RESTRICTED | CLEAR | QUAL_STATE_COMPLIANT. Auto-clear. Full reset. | Immediate | ENFORCE_TRIGGER_RESTRICTION_LIFTED |
| PRE_EXIT | CLEAR | QUAL_STATE_COMPLIANT. Auto-clear. Full reset. | Immediate | ENFORCE_TRIGGER_RESTRICTION_LIFTED + ENFORCE_TRIGGER_PRE_EXIT_RESOLVED_VIABLE |
| ANY perf state | HOLD (no transition) | QUAL_STATE_RECOVERY. Holds posture. No escalation, no rollback. PRE_EXIT persists through RECOVERY; B1 assessment continues. | Duration of RECOVERY | None |

**Enforcement Never Rule:** Enforcement never independently measures time. It counts Quality evaluation windows.

**Counter Reset Rule:** Consecutive window counters (E02, E03) reset to zero on COMPLIANT only. RECOVERY freezes the count — does not increment or reset. Pre-recovery window counts do not carry across a RECOVERY -> AT_RISK cycle.

**CAPABILITY_RESET_TRIGGERED emission:** When Quality state meets CI trigger rule (AT_RISK for P101 consecutive cycles OR NON_COMPLIANT), Enforcement OS emits CAPABILITY_RESET_TRIGGERED to CI OS with trigger_source_state and trigger_reason.

### 6.2 Integrity Track (FPV) Transitions

| From | To | Condition | Trigger Emitted |
|---|---|---|---|
| FPV_CLEAR | FPV_FLAGGED | FPV event detected per EVS. | ENFORCE_TRIGGER_FPV (immediate, P15 bypass, includes damage payload) |
| FPV_FLAGGED | SUSPENDED | Investigation confirms violation per EVS. OR E04 expires (if E05=true). | ENFORCE_TRIGGER_SUSPENSION -> Allocation (routing=0) + Compensation (payout freeze) |
| FPV_FLAGGED | FPV_CLEAR | Investigation resolves. No violation confirmed. | ENFORCE_TRIGGER_FPV_CLEARED |
| SUSPENDED | TERMINATED | Severity = CRITICAL. OR suspension > [E04] x 2. Irreversible. | ENFORCE_TRIGGER_TERMINATION -> Exit OS (B2), Compensation (settlement), Asset Recovery |
| SUSPENDED | FPV_CLEAR | Suspension reviewed. Violation downgraded. Reinstated. | ENFORCE_TRIGGER_REINSTATEMENT |

**FPV Bypass Rule:** Every FPV trigger carries integrity_bypass = true. Immediate emission. No P15 delay.

---

## §7. Consequence Mapping

Enforcement emits triggers. Downstream OSes execute consequences.

| Trigger ID | Emitted When | Target OS | Expected Action |
|---|---|---|---|
| ENFORCE_TRIGGER_RESTRICTION | PATTERN_WATCH -> RESTRICTED | Compensation + Allocation | Bonus pause. Routing taper. |
| ENFORCE_TRIGGER_RESTRICTION_LIFTED | RESTRICTED/PRE_EXIT -> CLEAR | Compensation + Allocation | Bonus resume. Routing restore. |
| ENFORCE_TRIGGER_PRE_EXIT | RESTRICTED -> PRE_EXIT | Exit OS | B1 viability assessment. |
| ENFORCE_TRIGGER_PRE_EXIT_RESOLVED_VIABLE | PRE_EXIT -> CLEAR | Exit OS | Close B1 as viable. |
| ENFORCE_TRIGGER_FPV | FPV_CLEAR -> FPV_FLAGGED | Compensation + Investigation | Financial hold per damage type. |
| ENFORCE_TRIGGER_SUSPENSION | FPV_FLAGGED -> SUSPENDED | Allocation + Compensation | Routing = 0. Payout freeze. |
| ENFORCE_TRIGGER_FPV_CLEARED | FPV_FLAGGED -> FPV_CLEAR | Compensation | Release hold. |
| ENFORCE_TRIGGER_REINSTATEMENT | SUSPENDED -> FPV_CLEAR | Allocation + Compensation | Routing restore. Release freeze. |
| ENFORCE_TRIGGER_TERMINATION | SUSPENDED -> TERMINATED | Exit + Compensation + Asset Recovery | B2 exit. Settlement. Device recovery. |
| CAPABILITY_RESET_TRIGGERED | Quality meets CI trigger rule | CI OS | Starts capability intervention lifecycle. |

**Consequence Separation:** Enforcement emits triggers. It executes zero consequences.

### 7.1 Downstream Precedence Requirements

| Downstream OS | If Active Simultaneously | Precedence Rule |
|---|---|---|
| Allocation OS | RESTRICTION (taper) + SUSPENSION (routing=0) | SUSPENSION overrides. |
| Compensation OS | RESTRICTION (bonus pause) + SUSPENSION (payout freeze) | PAYOUT FREEZE overrides. |
| Exit OS | PRE_EXIT (B1) + TERMINATION (B2) | TERMINATION overrides. |

This is not optional. Downstream OSes must implement this precedence logic as an invariant.

---

## §8. Cross-OS Interfaces

### 8.1 Reads-From (Inputs)

| Source OS | What Is Read | Interface Type | Frequency |
|---|---|---|---|
| Quality OS | QUAL_STATE_COMPLIANT, AT_RISK, NON_COMPLIANT, RECOVERY | State subscription | Per cycle |
| Telemetry / Audit | FPV events per EVS | Event-driven | As detected |
| Support OS | Verified complaints flagged as integrity violations | Event-driven | As flagged |
| CI OS | CI_RECOVERY_CONFIRMED | Event-driven | On CI recovery |
| D&A OS | LOW_CONVERSION_PATTERN_DETECTED | Event-driven | On detection |

**Explicit exclusion: COMPLAINT_VOLUME_ANOMALY_FLAG — EXCLUDED.** Enforcement OS must NOT consume this event. It is visibility-only per INV-QU-19. Full complaint suppression detection deferred to V2-01.

### 8.2 Writes-To (Outputs)

| Target OS | What Is Written | Delay |
|---|---|---|
| Compensation OS | ENFORCE_TRIGGER_RESTRICTION, RESTRICTION_LIFTED, FPV, FPV_CLEARED, SUSPENSION, REINSTATEMENT, TERMINATION | Performance: per P15. Integrity: immediate. |
| Allocation OS | ENFORCE_TRIGGER_RESTRICTION, RESTRICTION_LIFTED, SUSPENSION, REINSTATEMENT | Same |
| Exit OS | ENFORCE_TRIGGER_PRE_EXIT, PRE_EXIT_RESOLVED_VIABLE, TERMINATION | Performance: delayed. Integrity: immediate. |
| Asset Recovery OS | ENFORCE_TRIGGER_TERMINATION | Immediate |
| Data Access OS | Enforcement posture state | On state change |
| CI OS | CAPABILITY_RESET_TRIGGERED | On trigger rule met |
| RMS | ENFORCEMENT_POSTURE_UPDATED | On posture change |

**ENFORCEMENT_POSTURE_UPDATED:**
- Class: FACT. Emitter: ES. Entity scope: csp. Partition key: csp_id.
- Payload: csp_id, posture_state (ACTIVE/RESTRICTED/SUSPENDED/TERMINATED), dominant_track (PERFORMANCE/INTEGRITY), reason_code, posture_changed_at, prior_posture_state.
- ES resolves precedence internally before emission. RMS never sees competing signals.
- R1 suppression: threshold values suppressed. R1 sees posture_state, reason_code, timestamp only.

**CI_RECOVERY_CONFIRMED -> RESET_CLEARED:**
When Enforcement OS receives CI_RECOVERY_CONFIRMED from CIS:
- Emit RESET_CLEARED with csp_id, intervention_id, cleared_at, recovery_evidence_cycles.
- RESET_CLEARED is Enforcement OS domain — posture change. CIS emits recovery fact; Enforcement translates.
- Idempotency: duplicate CI_RECOVERY_CONFIRMED for same intervention_id -> no duplicate RESET_CLEARED.

**ES_HEALTHY_CYCLE_CONFIRMED:**
- Emitted each evaluation cycle. Proves ES successfully consumed Quality OS signals, computed posture, and emitted updates.
- Consumers: Compensation OS (posture gate), Visibility (health dashboard).
- On ES failure: missing event -> Compensation OS flags POSTURE_UNVERIFIED. On restore: recompute posture, emit current posture, resolution forward-effective.

---

## §9. Invariants

| ID | Statement | Enforcement Mechanism |
|---|---|---|
| INV-ENF-01 | Enforcement never independently detects performance degradation. Only reacts to Quality OS states. | No telemetry input for performance track. |
| INV-ENF-02 | Performance consequences delayed by Quality P15. FPV bypasses P15. | Trigger scheduler: delayed vs immediate. |
| INV-ENF-03 | Enforcement never executes routing, bonus, or exit actions. Only emits triggers. | No write access to routing, compensation, or exit state. |
| INV-ENF-04 | Performance and integrity tracks never merge. Independent state machines. | Separate state stores. |
| INV-ENF-05 | On RECOVERY: freezes. No escalation. Existing consequences remain. | Recovery hold blocks escalation transitions. |
| INV-ENF-06 | On COMPLIANT: auto-clears to CLEAR. No probation. | Auto-clear lever fires on COMPLIANT. |
| INV-ENF-07 | Counts Quality evaluation windows, not independent time. | Window counter increments only on Quality state publication. |
| INV-ENF-08 | FPV TERMINATED is irreversible. | State machine rejects all transitions from TERMINATED. |
| INV-ENF-09 | Integrity consequences supersede performance consequences. No redundant stacking. | Precedence rule per §7.1. |
| INV-ENF-10 | ENFORCEMENT_POSTURE_UPDATED carries single posture_state after precedence resolution. ES never emits competing states. | Dual-track structure not exported. dominant_track provides traceability only. |
| INV-ENF-15 | CI Exhaustion Required for Exit. PRE_EXIT requires CI_EXIT_RECOMMENDED. No CSP enters exit path without CI having attempted rehabilitation. P101 <= E02 is an architectural invariant. | Constitutional — not a calibration parameter. |
| INV-ENF-16 | Health Self-Proof. ES must emit ES_HEALTHY_CYCLE_CONFIRMED each cycle. Absence signals stale posture to downstream. | Downstream must not apply posture-dependent logic from stale data. |
| INV-ENF-17 | FPV Is EVS-Governed. No FPV determination may occur outside EVS v1.0 rules. No discretionary FPV. If EVS doesn't cover the case, FPV cannot be issued — EVS must be amended first. | EVS is the sole standard. |
| INV-ENF-18 | No Enforcement From Visibility-Only Signals. Enforcement must not consume signals marked visibility-only. COMPLAINT_VOLUME_ANOMALY_FLAG is the first such signal. | Firewall against enforcement consumption. |

---

## §10. Message Block Hooks

| State Change | Block ID | Channel | Content Principle |
|---|---|---|---|
| RESTRICTED entry | MB-ENF-001 | Dashboard banner + 1 push | Factual. What changed. What CSP can do. Enablement link. No threat. |
| PRE_EXIT entry | — | — | Internal to Enforcement. Exit OS owns communication. |
| RESTRICTED lifted | MB-ENF-003 | Dashboard banner | Factual. Restriction removed. |
| FPV_FLAGGED entry | MB-ENF-004 | Dashboard + direct contact | Factual. Investigation initiated. CSP rights. No accusation before confirmation. |
| SUSPENDED entry | MB-ENF-005 | Dashboard + direct contact | Factual. Operations suspended. Reason. Appeal process. |
| TERMINATED | MB-ENF-006 | Direct contact (not dashboard) | Factual. Participation ended. Settlement terms. |
| FPV_CLEARED | MB-ENF-007 | Dashboard + direct contact | Factual. Investigation resolved. Holds released. |
| REINSTATED | MB-ENF-008 | Dashboard + direct contact | Factual. Suspension lifted. Operations resumed. |

---

## §11. Partner-Facing Policy Surface

### 11.1 What the CSP Sees

Current enforcement posture, current integrity status, restriction details, enablement resources, investigation status.

### 11.2 What the CSP Does NOT See

PATTERN_WATCH state, E02/E03 window counts, PRE_EXIT status, other CSPs' states, FPV trigger payload details, EVS threshold values.

---

## §12. Non-Goals

Enforcement OS explicitly does NOT: compute SLA, determine routing math, calculate bonuses, execute exit, recover assets, produce training content, detect performance independently, provide warning stages, implement probation, negotiate enforcement outcomes, compare CSPs, calculate financial recovery amounts.

---

## §13. Trade-offs Accepted

| ID | We Choose | We Give Up | Guardrail | Flip Trigger |
|---|---|---|---|---|
| T-ENF-1 | Reactive to Quality (performance track) | Can't detect what Quality misses | Detection gap metric | If gap > 5% for 3+ cycles, fix Quality thresholds |
| T-ENF-2 | No warning stage | No enforcement-layer preview | CSP surprise rate | If > 10%, fix Quality dashboard |
| T-ENF-3 | Auto-clear, no probation | Recidivists get full reset | Recidivism rate | If > 15%, add Quality oscillation detection |
| T-ENF-4 | FPV binary (flag/investigate/resolve) | No second chance on integrity | FPV false positive rate | If > 20%, review detection criteria |
| T-ENF-5 | Trigger emission, never execution | No guarantee downstream acts | Trigger-to-action latency | If > 1 window consistently, fix interface |
| T-ENF-6 | Recovery freeze (hold posture) | Consequences persist during recovery | Recovery completion rate | If < 50%, review Allocation routing mechanism |

---

## Version History

| Version | Date | Status | Changes |
|---|---|---|---|
| v1.0-v1.3 | Feb 2026 | SUPERSEDED | Initial drafts through calibration. |
| v1.4 | Feb 2026 | LOCKED | P3 VBC corrected. Counter Reset Rule. B1 assessment continues during RECOVERY. PRE_EXIT persists through RECOVERY. |
| v1.5 | March 7, 2026 | LOCKED | ENFORCEMENT_POSTURE_UPDATED canonical event added. INV-ENF-10 (single posture after precedence). Resolves OI-RMS-02. |
| v1.6 | March 15, 2026 | LOCKED | CAPABILITY_RESET_TRIGGERED added as outbound event (CI OS trigger). CI_RECOVERY_CONFIRMED consumption rule added -> RESET_CLEARED gains new trigger path. |
| v1.6 | March 19, 2026 | LOCKED | BDN amendments: (1) PRE_EXIT gate strengthened per BDN-ENF-01 — CI_EXIT_RECOMMENDED required, CI_NOT_APPLICABLE removed, P101<=E02 bilateral invariant, INV-ENF-15. (2) ES health proof per BDN-ENF-02 — ES_HEALTHY_CYCLE_CONFIRMED, INV-ENF-16. (3) FPV via EVS per BDN-ENF-03 — deterministic, P_FPV_EVIDENCE_WINDOW, P_FPV_APPEAL_WINDOW, INV-ENF-17. (4) LOW_CONVERSION_PATTERN_DETECTED consumption per BDN-DA-01. (5) COMPLAINT_VOLUME_ANOMALY_FLAG explicitly excluded per BDN-QU-03, INV-ENF-18. |

---

## Document Certification

| Check | Status |
|---|---|
| OSTF §1-13 complete | Yes |
| <=7 states per track | Yes (4 performance + 4 integrity) |
| <=10 levers | Yes (10) |
| Cross-OS writes declared | Yes (7 target OSes, founder exception approved) |
| Invariants defined and testable | Yes (14 invariants) |
| Message Blocks assigned | Yes (7 active blocks) |
| Trade-offs with flip triggers | Yes (6 trade-offs) |
| Parameters symbolic | Yes |
| VBC enforced | Yes |
| Separation of concerns | Yes |
| FPV via EVS | Yes |
| CI gate on PRE_EXIT | Yes |
| Health self-proof | Yes |

---

*End of Enforcement & FPV OS v1.6 — LOCKED*
