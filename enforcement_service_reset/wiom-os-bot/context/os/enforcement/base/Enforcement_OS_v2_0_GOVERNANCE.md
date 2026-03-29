# ENFORCEMENT & FPV OPERATING SYSTEM v2.0
## GOVERNANCE LAYER — Pure Business Authority

**Wave:** 2
**Status:** GOVERNANCE LOCKED
**Lock Date:** [pending]
**Parallel lock with:** Quality OS v1.4
**Derived from:** Enforcement OS v1.6 LOCKED (March 19, 2026) — governance-pure extraction, zero content loss
**Technical companion:** `ES_Build_Spec_v2_0.md` (all implementation contracts moved there)

---

## §1 Objective

The Enforcement & FPV OS determines a CSP's eligibility posture based on sustained quality states (performance track) and integrity events (FPV track). It converts Quality truth into participation consequences.

| Dimension | Specification |
|---|---|
| Single failure prevented | CSPs with sustained quality degradation or integrity violations continue operating without consequences. |
| System role | Eligibility posture determination. Enforcement does NOT compute SLA, routing, bonuses, or exit decisions. It signals downstream OSes which execute consequences. |
| Architecture position | Directly downstream of Quality OS. Reads Quality composite states. Signals Compensation OS, Demand & Allocation OS, Exit OS. Also signals CI OS for capability intervention. |

**Design Principle:** Quality produces truth. Enforcement decides eligibility posture. CI OS governs recovery. Allocation decides exposure. Compensation decides payout. Exit decides participation end. Each OS owns one dimension.

---

## §2 Primitive Mapping

| Primitive ID | Primitive Name | Enforcement Application |
|---|---|---|
| P5 | Deterministic Governance | All transitions are deterministic: same Quality state sequence + same parameters = same outcome. No human discretion. |
| P6 | Pattern-Based Enforcement | Core primitive. Evaluates sustained Quality states, not individual events. Escalation is purely pattern-based. |
| P8 | Role-Appropriate Visibility | PATTERN_WATCH is internal. RESTRICTED is visible. PRE_EXIT is internal to Enforcement; Exit OS owns communication. |
| P10 | Exit Easier Than Violation | Pre-exit signal logic is non-punitive. PRE_EXIT triggers B1 viability assessment via Exit OS. PRE_EXIT requires CI_EXIT_RECOMMENDED — CSP must have gone through capability intervention first. |
| P11 | Replaceability | Termination path (FPV) and pre-exit path (performance) implement replaceability. System can remove any CSP through deterministic process. |
| OSTF §4.9 | Visibility Before Consequence | Not a PCA primitive. VBC is an OSTF system-wide invariant. Performance consequences delayed by Quality P15. FPV bypasses P15. |

---

## §3 State Definitions

Enforcement operates two parallel state machines. They never merge. A CSP can be in one state per track simultaneously.

### 3.1 Performance Track

Reactive to Quality OS composite states. Enforcement never independently detects performance degradation.

| State ID | Label | Meaning | Entry Condition | Visible to CSP? |
|---|---|---|---|---|
| ENF_STATE_CLEAR | Clear | No enforcement posture. Good standing. | Default. OR Quality composite = COMPLIANT (auto-reset from any performance state). | No (default) |
| ENF_STATE_PATTERN_WATCH | Pattern Watch | Monitoring mode. No consequences. Internal only. | Quality composite = AT_RISK (immediate, E01 = 1). | **No** — internal only |
| ENF_STATE_RESTRICTED | Restricted | Active consequence posture. Routing taper, bonus pause. | Quality composite = NON_COMPLIANT for >= E02 consecutive evaluation windows. | **Yes** |
| ENF_STATE_PRE_EXIT | Pre-Exit | Exit OS B1 viability assessment triggered. | Quality composite = NON_COMPLIANT sustained for >= E03 windows beyond RESTRICTED entry **AND** CI_EXIT_RECOMMENDED received from CI OS. | **No** — internal. Exit OS owns communication. |

**PRE_EXIT entry gate (constitutional):** PRE_EXIT requires CI_EXIT_RECOMMENDED. No bypass. Every CSP that reaches PRE_EXIT has been through capability intervention. If CI was never triggered, CSP cannot be at PRE_EXIT — the degradation path must pass through CI first. This applies to performance-track only. B2 integrity exit bypasses CI entirely.

**Bilateral invariant:** P101 (CI intervention threshold) <= E02 (Enforcement restriction threshold). CI always fires before restriction is possible. This is an architectural invariant, not a calibration parameter.

### 3.2 Integrity Track (FPV)

Independent detection path. Does NOT consume Quality states. Triggered by fraud, asset damage, safety violations, and other integrity events. Bypasses P15. Bypasses performance ladder entirely.

FPV determination uses the Enforcement Verification Standard (EVS v1.0). FPV is deterministic. EVS defines what constitutes a verified integrity violation. No case-by-case discretion. Evidence must be collected within P_FPV_EVIDENCE_WINDOW. One appeal allowed with new evidence within P_FPV_APPEAL_WINDOW — deterministic re-evaluation only, not negotiation.

| State ID | Label | Meaning | Entry Condition | Visible to CSP? |
|---|---|---|---|---|
| ENF_STATE_FPV_CLEAR | FPV Clear | No active integrity investigation. Default. | Default. OR investigation resolved with no action. | No (default) |
| ENF_STATE_FPV_FLAGGED | FPV Flagged | Integrity event detected. Investigation active. Immediate (bypasses P15). | FPV event detected via telemetry, audit, field report, or customer complaint AND meets EVS criteria. | **Yes** — investigation initiated |
| ENF_STATE_SUSPENDED | Suspended | Full operational suspension. CSP cannot receive new connections. Existing maintained. | FPV investigation confirms violation per EVS. OR E04 expires without resolution (if E05 = true). | **Yes** |
| ENF_STATE_TERMINATED | Terminated | Permanent exit from network. Irreversible. Triggers B2 exit. | FPV confirmed: severity = CRITICAL. OR suspension exceeds E04 x 2 without resolution. | **Yes** — direct contact, not dashboard |

**Architectural Rule:** Integrity consequences supersede performance consequences per §7 precedence rules. No redundant stacking.

---

## §4 State Transition Logic

### 4.1 Performance Track Transitions

| From | To | Condition | Evaluation Window | Consequences Signaled |
|---|---|---|---|---|
| CLEAR | PATTERN_WATCH | Quality composite = AT_RISK. Immediate (E01 = 1). | 1 x Quality P01 cycle | None — internal state only |
| PATTERN_WATCH | RESTRICTED | Quality composite = NON_COMPLIANT for >= E02 consecutive windows. | E02 x Quality P01 | **Compensation:** bonus pause. **Allocation:** routing taper. |
| PATTERN_WATCH | CLEAR | Quality composite = COMPLIANT. Auto-clear. | Immediate | None — internal auto-clear |
| RESTRICTED | PRE_EXIT | Quality composite = NON_COMPLIANT for >= E03 additional consecutive windows beyond RESTRICTED entry AND CI_EXIT_RECOMMENDED received. | E03 x Quality P01 | **Exit OS:** B1 viability assessment triggered. |
| RESTRICTED | CLEAR | Quality composite = COMPLIANT. Auto-clear. Full reset. | Immediate | **Compensation:** bonus resumes. **Allocation:** routing restored. |
| PRE_EXIT | CLEAR | Quality composite = COMPLIANT. Auto-clear. Full reset. | Immediate | **Compensation:** bonus resumes. **Allocation:** routing restored. **Exit OS:** B1 closed as viable. |
| ANY perf state | HOLD (no transition) | Quality composite = RECOVERY. Holds posture. No escalation, no rollback. PRE_EXIT persists through RECOVERY; B1 assessment continues. | Duration of RECOVERY | None — freeze |

**Enforcement Never Rule:** Enforcement never independently measures time. It counts Quality evaluation windows only.

**Counter Reset Rule:** Consecutive window counters (E02, E03) reset to zero on COMPLIANT only. RECOVERY freezes the count — does not increment or reset. Pre-recovery window counts do not carry across a RECOVERY → AT_RISK cycle.

**CI Trigger Rule:** When Quality composite meets CI trigger conditions (AT_RISK for P101 consecutive cycles OR NON_COMPLIANT), Enforcement signals CI OS to begin capability intervention, providing the trigger source state and trigger reason.

### 4.2 Integrity Track (FPV) Transitions

| From | To | Condition | Consequences Signaled |
|---|---|---|---|
| FPV_CLEAR | FPV_FLAGGED | FPV event detected per EVS. | **Compensation:** financial hold per damage type (immediate, P15 bypass). |
| FPV_FLAGGED | SUSPENDED | Investigation confirms violation per EVS. OR E04 expires (if E05 = true). | **Allocation:** routing = 0. **Compensation:** payout freeze. |
| FPV_FLAGGED | FPV_CLEAR | Investigation resolves. No violation confirmed. | **Compensation:** hold released. |
| SUSPENDED | TERMINATED | Severity = CRITICAL. OR suspension > E04 x 2. Irreversible. | **Exit OS:** B2 exit. **Compensation:** settlement. **Asset Recovery OS:** device recovery. |
| SUSPENDED | FPV_CLEAR | Suspension reviewed. Violation downgraded. Reinstated. | **Allocation:** routing restored. **Compensation:** freeze released. |

**FPV Bypass Rule:** Every FPV consequence is immediate. No P15 delay. No performance ladder.

### 4.3 Recovery Coordination

When Enforcement receives CI recovery confirmation:
- Enforcement clears the posture change that CI was addressing.
- Idempotency: duplicate recovery confirmations for the same intervention are ignored.

**Domain ownership:** The posture clearance signal is Enforcement OS domain — it is a posture change. CI OS emits the recovery fact; Enforcement translates it into a posture consequence. CI does not directly alter enforcement posture.

---

## §5 Parameters (Calibration Mode)

All parameters use symbolic IDs. Numeric values are set during calibration. Enforcement evaluation cadence is derived from Quality OS parameters, not independently set.

| Param ID | Name | Description | Value |
|---|---|---|---|
| E01 | Pattern Watch Entry | PATTERN_WATCH enters immediately on first AT_RISK window. Structural, not tunable. | 1 (fixed) |
| E02 | Restriction Entry | Consecutive NON_COMPLIANT windows before PATTERN_WATCH → RESTRICTED. | [___] windows |
| E03 | Pre-Exit Entry | Consecutive NON_COMPLIANT windows beyond RESTRICTED before PRE_EXIT. | [___] windows |
| E04 | FPV Investigation Window | Maximum duration for FPV investigation before resolution required. | [___] days |
| E05 | FPV Suspension Auto-Trigger | Whether FPV_FLAGGED auto-escalates to SUSPENDED after E04 expires without resolution. | true / false |
| E06 | Recovery Freeze Behavior | On RECOVERY: hold current posture. No escalation. No rollback. Structural. | HOLD |
| E07 | Recovery Clear Behavior | On COMPLIANT: auto-clear to ENF_STATE_CLEAR. No manual reset. No probation. Structural. | AUTO_CLEAR |
| P_FPV_EVIDENCE_WINDOW | FPV Evidence Window | Time window for collecting evidence per EVS before FPV determination. | TBD |
| P_FPV_APPEAL_WINDOW | FPV Appeal Window | Time window for CSP to submit new evidence for re-evaluation. | TBD |

**Parameter Constraint:** Enforcement evaluation cadence is NOT independent. Enforcement consumes Quality evaluation cycles. When Quality updates state per Quality P01, Enforcement reads the new state. Enforcement never evaluates faster than Quality.

---

## §6 Consequence Mapping

Enforcement determines posture. Downstream OSes execute consequences. Enforcement executes zero consequences.

| Posture Change | Downstream System | Expected Action | Timing |
|---|---|---|---|
| PATTERN_WATCH → RESTRICTED | Compensation OS | Bonus pause | Per P15 (delayed) |
| PATTERN_WATCH → RESTRICTED | D&A OS | Routing taper | Per P15 (delayed) |
| RESTRICTED/PRE_EXIT → CLEAR | Compensation OS | Bonus resume | Immediate |
| RESTRICTED/PRE_EXIT → CLEAR | D&A OS | Routing restore | Immediate |
| RESTRICTED → PRE_EXIT | Exit OS | B1 viability assessment | Per P15 (delayed) |
| PRE_EXIT → CLEAR | Exit OS | Close B1 as viable | Immediate |
| FPV_CLEAR → FPV_FLAGGED | Compensation OS | Financial hold per damage type | Immediate (P15 bypass) |
| FPV_FLAGGED → SUSPENDED | D&A OS | Routing = 0 | Immediate |
| FPV_FLAGGED → SUSPENDED | Compensation OS | Payout freeze | Immediate |
| FPV_FLAGGED → FPV_CLEAR | Compensation OS | Release hold | Immediate |
| SUSPENDED → FPV_CLEAR | D&A OS | Routing restore | Immediate |
| SUSPENDED → FPV_CLEAR | Compensation OS | Release freeze | Immediate |
| SUSPENDED → TERMINATED | Exit OS | B2 exit | Immediate |
| SUSPENDED → TERMINATED | Compensation OS | Terminal settlement | Immediate |
| SUSPENDED → TERMINATED | Asset Recovery OS | Device recovery | Immediate |
| Quality meets CI trigger rule | CI OS | Begin capability intervention | On rule met |

**Consequence Separation:** Enforcement signals posture changes. It never executes routing, bonus, payout, exit, or recovery actions.

### 6.2 Data Requirements Per Consequence

Every consequence signal must carry the business data listed below. These are business requirements, not schema specifications — the build spec translates them into typed fields.

**Performance Restriction (PATTERN_WATCH → RESTRICTED):**
- Which CSP is affected
- The posture state being entered
- The quality pattern basis (how many consecutive windows triggered this)
- The Quality composite state at trigger time
- When the posture changed

**Performance Restriction Lifted (RESTRICTED/PRE_EXIT → CLEAR):**
- Which CSP is affected
- What posture they were in before clearance
- The clearance reason (COMPLIANT achieved)
- When cleared

**Pre-Exit Signal (RESTRICTED → PRE_EXIT):**
- Which CSP is affected
- Reference to the CI_EXIT_RECOMMENDED signal that satisfied the gate
- How many additional NON_COMPLIANT windows beyond RESTRICTED (E03 count)
- When the pre-exit posture was entered

**FPV Investigation (FPV_CLEAR → FPV_FLAGGED):**
- Which CSP is affected
- The FPV violation type (from §10 damage classification: DEVICE_DAMAGE, DISINTERMEDIATION, FRAUD, SAFETY, DATA_MISUSE)
- The recovery source (NETBOX_DEPOSIT or WALLET)
- The severity (WARNING, SERIOUS, CRITICAL)
- Whether the financial damage is quantifiable (yes/no)
- The estimated financial amount if quantifiable
- A reference to the evidence (document, photo, telemetry) for audit trail
- Confirmation that P15 is bypassed (integrity = immediate)
- When the event occurred

**FPV Suspension (FPV_FLAGGED → SUSPENDED):**
- Which CSP is affected
- Reference to the originating FPV event
- The suspension reason (investigation confirmed violation OR investigation timed out per E04)
- When suspended

**FPV Termination (SUSPENDED → TERMINATED):**
- Which CSP is affected
- Reference to the originating FPV event
- The termination reason (severity = CRITICAL OR suspension timeout exceeded)
- When terminated

**FPV Cleared / Reinstatement:**
- Which CSP is affected
- Reference to the investigation that was resolved
- When cleared/reinstated

**Posture Update (for downstream visibility on any posture change):**
- Which CSP is affected
- The resolved posture after precedence (single answer, not both tracks)
- Which track is dominant (for traceability, not for downstream logic)
- The reason for the posture
- When the posture changed
- What the previous posture was
- Partner-facing suppression rule: threshold values and window counts must NOT be visible to the CSP. The CSP sees posture state, reason, and timestamp only.

**CI Trigger (Quality meets CI trigger rule):**
- Which CSP is affected
- The Quality composite state that triggered CI
- The trigger reason (AT_RISK sustained for P101 cycles OR NON_COMPLIANT)
- The current enforcement posture at time of trigger
- When triggered

**Recovery Clearance (on CI_RECOVERY_CONFIRMED receipt):**
- Which CSP is affected
- Reference to the CI intervention that completed
- When the clearance occurred
- How many cycles CI observed recovery

**Health Proof (each evaluation cycle):**
- Which evaluation cycle this confirms
- How many Quality signals were consumed this cycle
- How many posture updates were emitted this cycle
- Consumer behavior on absence: downstream must flag posture as unverified and must not apply posture-dependent logic from stale data

---

## §7 Downstream Precedence

When both tracks are active simultaneously, downstream OSes must apply the more severe consequence. This is not optional.

| Downstream OS | If Active Simultaneously | Precedence Rule |
|---|---|---|
| D&A OS | RESTRICTION (taper) + SUSPENSION (routing = 0) | SUSPENSION overrides. |
| Compensation OS | RESTRICTION (bonus pause) + SUSPENSION (payout freeze) | PAYOUT FREEZE overrides. |
| Exit OS | PRE_EXIT (B1) + TERMINATION (B2) | TERMINATION overrides. |

**Single posture rule:** Downstream systems must see a single resolved posture, not competing signals from both tracks. Enforcement resolves precedence before signaling. The dominant track is provided for traceability only.

---

## §8 Dependencies

### 8.1 Reads-From (Inputs)

| Source | What Is Read | Purpose |
|---|---|---|
| Quality OS | Composite states: COMPLIANT, AT_RISK, NON_COMPLIANT, RECOVERY | Performance track posture determination |
| Telemetry / Audit | FPV events per EVS criteria | FPV track posture determination |
| Support OS | Verified complaints flagged as integrity violations | FPV track input |
| CI OS | CI_RECOVERY_CONFIRMED | Recovery coordination — posture clearance |
| CI OS | CI_EXIT_RECOMMENDED | PRE_EXIT gate satisfaction |
| D&A OS | LOW_CONVERSION_PATTERN_DETECTED | FPV/performance input (per BDN-DA-01) |

**Explicit exclusion:** COMPLAINT_VOLUME_ANOMALY_FLAG — EXCLUDED. Enforcement must NOT consume this signal. It is visibility-only per INV-ENF-18 / INV-QU-19. Full complaint suppression detection deferred to V2-01.

### 8.2 Writes-To (Outputs)

| Target OS | What Is Communicated | Timing |
|---|---|---|
| Compensation OS | Restriction, restriction lifted, FPV hold, FPV cleared, suspension, reinstatement, termination | Performance: per P15. Integrity: immediate. |
| D&A OS | Restriction, restriction lifted, suspension, reinstatement | Same |
| Exit OS | Pre-exit, pre-exit resolved viable, termination | Performance: delayed. Integrity: immediate. |
| Asset Recovery OS | Termination | Immediate |
| CI OS | Capability intervention trigger | On trigger rule met |
| Data Access OS | Current enforcement posture state | On posture change |
| RMS | Resolved enforcement posture (partner-facing, threshold values suppressed) | On posture change |

### 8.3 Health Obligation

Downstream OSes that depend on enforcement posture (especially Compensation OS) must be able to verify that Enforcement is functioning and current. If Enforcement cannot prove health, downstream systems must flag posture as unverified and not apply posture-dependent logic from stale data. On Enforcement restore: recompute posture, signal current state, resolution forward-effective.

---

## §9 Invariants

| ID | Statement | Rationale |
|---|---|---|
| INV-ENF-01 | Enforcement never independently detects performance degradation. Only reacts to Quality OS states. | No telemetry input for performance track. |
| INV-ENF-02 | Performance consequences delayed by Quality P15. FPV bypasses P15. | VBC for performance. Immediate for integrity. |
| INV-ENF-03 | Enforcement never executes routing, bonus, or exit actions. Only signals posture changes. Downstream OSes execute. | Consequence separation. |
| INV-ENF-04 | Performance and integrity tracks never merge. Independent state machines. | Track isolation. |
| INV-ENF-05 | On RECOVERY: freezes. No escalation. Existing consequences remain. PRE_EXIT persists through RECOVERY. | Recovery hold. |
| INV-ENF-06 | On COMPLIANT: auto-clears to CLEAR. No probation. Full counter reset. | Clean slate design. |
| INV-ENF-07 | Enforcement counts Quality evaluation windows, not independent time. | Cadence dependency. |
| INV-ENF-08 | FPV TERMINATED is irreversible. No transition out. | Structural finality. |
| INV-ENF-09 | Integrity consequences supersede performance consequences. No redundant stacking. | Precedence per §7. |
| INV-ENF-10 | Downstream systems see a single resolved posture after precedence resolution. Never competing signals from both tracks. Dominant track provided for traceability only. | Single posture rule. |
| INV-ENF-15 | CI Exhaustion Required for Exit. PRE_EXIT requires CI_EXIT_RECOMMENDED. No CSP enters performance exit path without CI having attempted rehabilitation. P101 <= E02 is an architectural invariant. | Constitutional gate. |
| INV-ENF-16 | Enforcement must prove it is functioning and current to downstream consumers. Absence of proof signals stale posture. Downstream must not apply posture-dependent logic from stale data. | Health obligation. |
| INV-ENF-17 | No FPV determination may occur outside EVS v1.0 rules. No discretionary FPV. If EVS doesn't cover the case, FPV cannot be issued — EVS must be amended first. | EVS is sole standard. |
| INV-ENF-18 | Enforcement must not consume signals marked visibility-only. COMPLAINT_VOLUME_ANOMALY_FLAG is the first such signal. | Firewall against enforcement creep. |

---

## §10 FPV Damage Classification

| Damage Type | Examples | Recovery Source | Financial Recovery Path | Receiving OS |
|---|---|---|---|---|
| DEVICE_DAMAGE | NetBox breakage, tampering, water damage, theft | NETBOX_DEPOSIT | Claim against deposit. Overflow to wallet. | Compensation OS, Exit OS |
| DISINTERMEDIATION | CSP bypassing Wiom, credential sharing | WALLET | Deduction from wallet. | Compensation OS, Exit OS |
| FRAUD | Billing manipulation, fake installations, credential misuse | WALLET | Wallet freeze + full audit + recovery. | Compensation OS, Exit OS |
| SAFETY | Unsafe installations, electrical hazards | WALLET | Remediation cost deduction. | Compensation OS |
| DATA_MISUSE | Customer data misuse, privacy violations | WALLET | Regulatory liability offset deduction. | Compensation OS, Exit OS |

**Separation Rule:** Enforcement classifies damage type. Enforcement does NOT execute financial recovery. Compensation OS applies deductions. Exit OS includes claims in settlement.

---

## §11 System Lever Inventory

| Lever ID | Name | Type | Track | Description |
|---|---|---|---|---|
| ENF_LEVER_PERF_EVAL | Performance Evaluation | Scheduled | Performance | Reads Quality state at each cycle. Updates enforcement state. |
| ENF_LEVER_PATTERN_ENTRY | Pattern Watch Entry | Automatic | Performance | Enters PATTERN_WATCH on AT_RISK. Structural (E01 = 1). |
| ENF_LEVER_RESTRICT | Restriction Activation | Automatic | Performance | Enters RESTRICTED. Signals downstream. |
| ENF_LEVER_PRE_EXIT | Pre-Exit Signal | Automatic | Performance | Enters PRE_EXIT. Signals Exit OS. Requires CI_EXIT_RECOMMENDED. |
| ENF_LEVER_RECOVERY_HOLD | Recovery Hold | Automatic | Performance | Freezes posture on RECOVERY. No escalation, no rollback. |
| ENF_LEVER_AUTO_CLEAR | Auto-Clear | Automatic | Performance | Resets to CLEAR on COMPLIANT. Full reset. No probation. |
| ENF_LEVER_FPV_FLAG | FPV Flag | Event-driven | Integrity | FPV event per EVS. Enters FPV_FLAGGED. Immediate (P15 bypass). |
| ENF_LEVER_SUSPEND | Suspension | Automatic | Integrity | Enters SUSPENDED. Evidence verification is input only; outcome is automatic. |
| ENF_LEVER_TERMINATE | Termination | Automatic | Integrity | Enters TERMINATED. Irreversible. Triggers B2 exit. |
| ENF_LEVER_FPV_CLEAR | FPV Resolution | Manual (Calibration) / Automatic (Autonomous) | Integrity | Investigation resolved. Returns to FPV_CLEAR if no action warranted. |

Lever count: 10.

---

## §12 Message Block Hooks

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

## §13 Partner-Facing Policy Surface

### 13.1 What the CSP Sees

Current enforcement posture (when RESTRICTED or worse), current integrity status (when FPV_FLAGGED or worse), restriction details, enablement resources, investigation status.

### 13.2 What the CSP Does NOT See

PATTERN_WATCH state, E02/E03 window counts, PRE_EXIT status, other CSPs' states, FPV trigger payload details, EVS threshold values, internal posture resolution logic.

---

## §14 Non-Goals

Enforcement OS explicitly does NOT:
- Compute SLA or quality scores
- Determine routing math or allocation assignments
- Calculate bonuses, payouts, or economic amounts
- Execute exit coordination or timing
- Recover assets
- Produce training or enablement content
- Detect performance degradation independently
- Provide warning stages beyond what Quality dashboard shows
- Implement probation or conditional resets
- Negotiate enforcement outcomes
- Compare CSPs or produce rankings
- Calculate financial recovery amounts

---

## §15 Trade-offs Accepted

| ID | We Choose | We Give Up | Guardrail | Flip Trigger |
|---|---|---|---|---|
| T-ENF-1 | Reactive to Quality (performance track) | Can't detect what Quality misses | Detection gap metric | If gap > 5% for 3+ cycles, fix Quality thresholds |
| T-ENF-2 | No warning stage | No enforcement-layer preview | CSP surprise rate | If > 10%, fix Quality dashboard |
| T-ENF-3 | Auto-clear, no probation | Recidivists get full reset | Recidivism rate | If > 15%, add Quality oscillation detection |
| T-ENF-4 | FPV binary (flag/investigate/resolve) | No second chance on integrity | FPV false positive rate | If > 20%, review detection criteria |
| T-ENF-5 | Posture signaling, never execution | No guarantee downstream acts | Signal-to-action latency | If > 1 window consistently, fix interface |
| T-ENF-6 | Recovery freeze (hold posture) | Consequences persist during recovery | Recovery completion rate | If < 50%, review Allocation routing mechanism |

---

## §16 Version History

| Version | Date | Status | Changes |
|---|---|---|---|
| v1.0-v1.3 | Feb 2026 | SUPERSEDED | Initial drafts through calibration. |
| v1.4 | Feb 2026 | LOCKED | P3 VBC corrected. Counter Reset Rule. B1 assessment continues during RECOVERY. |
| v1.5 | March 7, 2026 | LOCKED | Posture update canonical signal added. INV-ENF-10 (single posture after precedence). Resolves OI-RMS-02. |
| v1.6 | March 15-19, 2026 | LOCKED | CI trigger added. BDN amendments: CI gate (BDN-ENF-01), health proof (BDN-ENF-02), EVS (BDN-ENF-03), low conversion (BDN-DA-01), complaint exclusion (BDN-QU-03). |
| v2.0 | [pending] | GOVERNANCE LOCKED | Governance-pure extraction from v1.6. All implementation contracts (signal specs, payload schemas, source authority, idempotency, health mechanism) moved to Build Spec. Zero governance content lost. Signal language replaces event language. |

---

## Document Certification

| Check | Status |
|---|---|
| OSTF §1-13 structure preserved | Yes |
| <= 7 states per track | Yes (4 performance + 4 integrity) |
| <= 10 levers | Yes (10) |
| Downstream consequence targets declared | Yes (7 target OSes, founder exception approved) |
| Invariants defined and testable | Yes (14 invariants) |
| Message Blocks assigned | Yes (7 active blocks) |
| Trade-offs with flip triggers | Yes (6 trade-offs) |
| Parameters symbolic | Yes |
| VBC enforced | Yes |
| Separation of concerns | Yes |
| FPV via EVS | Yes |
| CI gate on PRE_EXIT | Yes |
| Health obligation stated | Yes |
| Zero technical coupling | Yes — no event names, payload schemas, or transport mechanisms in this document |

---

## Governance ↔ Build Spec Boundary Rule

This governance document specifies WHAT posture changes occur, WHEN they are triggered, and WHAT consequences must be signaled to which downstream OSes.

The Build Spec specifies HOW those signals are transported, WHAT payload schemas they carry, HOW idempotency is enforced, HOW health is proven, and HOW source authority is validated.

**Boundary test:** If changing it changes WHAT the system does → amend this governance document. If changing it changes HOW the system does it → amend the Build Spec.

---

*End of Enforcement & FPV OS v2.0 — GOVERNANCE LAYER*
