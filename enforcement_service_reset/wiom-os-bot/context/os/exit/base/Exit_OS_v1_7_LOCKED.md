# EXIT OS v1.7 — LOCKED

**Status:** LOCKED — March 19, 2026
**Wave:** Wave 2 (Levers + Lifecycle coordination)
**Upstream inputs:** Quality OS v1.6, Enforcement OS v1.4, Compensation OS v1.5, Asset Custody OS v1.3, Demand & Allocation OS v1.2, Capacity & Coverage OS v1.1
**Downstream consumers:** Payment OS v1.4, Asset Custody OS v1.3, Demand & Allocation OS v1.2, Compensation OS v1.5, Capacity & Coverage OS v1.1, Data Access & Dashboard OS, Connection Lifecycle OS v1.1

---

## §1 — OBJECTIVE

Exit OS exists to deterministically govern the lifecycle of a CSP exit as a bounded, per-CSP state machine, ensuring controlled relationship closure without discretion while preserving customer access and system fairness.

It produces a monotonic Exit State progression and emits the required cross-OS signals to complete closure.

**One-line lock:** Exit OS closes a CSP relationship deterministically and within bounded time.

---

## §2 — SCOPE & BOUNDARY

### 2.1 What This OS Does

1. Accepts exit triggers (voluntary CSP declaration, B1 system viability signals, B2 integrity verification)
2. Classifies exit type (Voluntary / B1 System Viability / B2 Integrity Termination)
3. Tracks risk posture (R0 / R1 / R2) as an orthogonal overlay
4. Manages per-CSP exit state progression (S0 -> S1 -> S2 -> S3 -> S4 -> S5 -> S6)
5. Supports B1 abort before S4 (EXIT_ABORTED)
6. Activates system levers across five classes per risk-state compatibility rules
7. Emits deterministic cross-OS triggers to 8 downstream OSes
8. Manages exit timers with SPR-governed durations and extension rules
9. Drives exit to terminal closure (S6) within bounded time (P36 absolute cap)
10. Manages re-entry governance post-S6
11. Manages U2 bounded handling with ZONE_SUPPLY_EXHAUSTED auto-deactivation
12. Maintains per-exit audit trail with timestamps, triggers, and state transitions

### 2.2 What This OS Does NOT Do

- Compute entitlement or bonus (Compensation OS)
- Move money or execute wallet mutations (Payment OS)
- Determine custody truth or classify device condition (Asset Custody OS)
- Interpret SLA state or compute quality scores (Quality OS)
- Determine enforcement posture or classify FPV (Enforcement OS)
- Execute re-routing math or demand allocation (Demand & Allocation OS)
- Compose or send user/partner messages (PCA / Connection Lifecycle OS v1.1)
- Perform customer persuasion, retention, or win-back
- Rely on partner cooperation for state progression
- Make discretionary decisions at any point

### 2.3 Design Principles

**Priority ordering in exit scenarios:**
1. Preserve user access to internet service
2. Preserve fairness of choice and prevent coercion, deception, or capture
3. Speed of continuity — only where (1) and (2) are not compromised

**Platform protection scope:** Prevents coercive capture, premature capture, deceptive capture. Allows clean off-platform continuation after exit.

**System design principles:**
- Assume adversarial partner behavior as valid scenario
- Use only system-verifiable signals
- Produce deterministic actions that teams execute, not decide
- Exit is a valid system outcome, not a failure or punishment

### 2.4 Boundary Invariants

- Exit OS starts when an exit trigger fires. No pre-exit observation role.
- Exit OS ends when S6 is reached and post-exit monitoring initiates.
- May only mutate Exit State Records and emit cross-OS triggers.
- Partner obstruction never blocks state progression.
- Humans cannot initiate, delay, or block exits except via formal system declaration events (voluntary exit only). Once declared, no human can delay, block, or reverse.

---

## §3 — PRIMITIVES IMPLEMENTED

| Primitive | How This OS Implements It |
|---|---|
| P4 — Risk Centralization | Exit risk is system-owned. Partner cannot extend/pause/override timers. |
| P6 — Pattern-Based Enforcement | R0 -> R1 requires pattern. R2 requires single verified proof. |
| P8 — Role-Appropriate Visibility | CSP sees state declarations and timeline. Cannot see risk classification or internal thresholds. |
| E1 — No Retroactive Changes | Forward-only, irreversible transitions. |
| E2 — No Discretionary Deductions | Base earnings continue through S5. No manual clawback. |
| E3 — No Invisible Starvation | User always informed when experience may change. |
| F1 — Income Predictability | Base earnings protected throughout exit. Settlement at defined cycle boundary. |
| F4 — Transparency | Full audit trail. No free-text justifications. |

---

## §4 — EXIT TAXONOMY, RISK MODEL & STATE MACHINE

### 4.1 Exit Classes

| Exit Type | Trigger | Notice Eligible | Notes |
|---|---|---|---|
| **Voluntary** | Partner declaration via system | Yes (default) | Abortable before S4 (BDN-EX-01). Subject to risk override. |
| **B1 — System Viability** | System-measured viability failure | Yes (default) | Abortable before S4. Does not imply wrongdoing. |
| **B2 — Integrity Termination** | Verified adversarial behavior | No | Immediate. Non-progressive. Not abortable. |

Exit type classification is irreversible once set.

### 4.2 Risk States (Orthogonal Overlay)

| Risk State | Meaning | Escalation Trigger |
|---|---|---|
| **R0 — Cooperative** | No adverse signals | Default entry state |
| **R1 — Uncertain** | Early warning patterns detected | Pattern: >=N in T window, or cross-domain (>=2 domains) |
| **R2 — Hostile** | Verified adversarial behavior | Single verified artifact. Immediate. |

**Risk escalation rules:** One-way within exit cycle. Resets only after S6. R2 can trigger at any state after S1. Outcome signals cannot independently trigger R1. R1 grace runs concurrently with notice timer.

### 4.3 Risk Signal Domains

**R0 -> R1 (behavioral, pattern-based):**

| Domain | Signals | Threshold | Grace |
|---|---|---|---|
| Responsiveness Degradation | Repeated non-acknowledgement | P25: N in T window | P28: T_grace |
| Task Non-Completion | Repeated failure to complete tasks | P26: N in T window | P29: T_grace |
| Workflow Evasion | View-without-execute events | P27: N in T window | P30: T_grace |

Cross-domain: signals from >=2 domains in overlapping windows -> immediate R1.

**R1 -> R2 (integrity, proof-based):** Coercive capture, premature capture/V5 violation, deceptive capture, operational obstruction, fraud/abuse. Single verified event -> immediate R2.

### 4.4 Exit Type x Risk State Matrix

| Exit Type | Risk | Notice | Path |
|---|---|---|---|
| Voluntary | R0 | Allowed | S0->S1->S2->S3->S4->S5->S6 |
| Voluntary | R1 | Allowed, monitored | S0->S1->S2->S3->S4->S5->S6 |
| Voluntary | R2 | Bypassed | S0->S1->S3->S4->S5->S6 |
| B1 | R0 | Allowed | S0->S1->S2->S3->S4->S5->S6 |
| B1 | R1 | Allowed, monitored | S0->S1->S2->S3->S4->S5->S6 |
| B1 | R2 | Bypassed | S0->S1->S3->S4->S5->S6 |
| B2 | Any | No | S0->S1->S3->S4->S5->S6 |

Mid-exit escalation: S2 --[R2 detected]--> S3 (remaining notice forfeited).

### 4.5 Canonical Exit States

| State | Name | Description |
|---|---|---|
| **S0** | ACTIVE | Normal operation. No exit in progress. |
| **S1** | EXIT_DECLARED | Exit intent or trigger recorded. Irreversible (except B1 abort before S4). |
| **S2** | NOTICE_PERIOD | Advance notice window. Routing/visibility unchanged. Exists only if type allows AND risk != R2. |
| **S3** | ROUTING_RESTRICTED | Exit-mode isolation begins. Routing controls, visibility restrictions, upside pause activate. S3 timeout (P_EX_S3_TIMEOUT) ensures progression. |
| **S4** | EXECUTION | Re-routing and migration executed. System-only execution in R2. S4 is the point of no return — no abort past this point. |
| **S5** | OFFBOARDING | Final disengagement. All routing stopped. Settlements and asset reconciliation. S5 has absolute cap at P36 — forced closure to S6. |
| **S6** | EXIT_COMPLETE | Terminal. Partner removed from system graph. Risk state reset. Post-exit monitoring initiated. |

### 4.6 State Transition Rules

```
S0 -> S1 : Voluntary declaration, OR B1 threshold breached, OR B2 verified
S1 -> S2 : Exit type allows notice AND risk != R2
S1 -> S3 : B2 exit (no notice), OR risk = R2 at S1
S1 -> S0 : B1 abort (EXIT_ABORTED) — before S4 only, if no irreversible actions taken
S2 -> S3 : T_notice expires, OR R2 detected during S2
S2 -> S0 : B1 abort (EXIT_ABORTED) — before S4 only
S3 -> S4 : T_restrict expires OR P_EX_S3_TIMEOUT reached (forced progression)
S3 -> S0 : B1 abort (EXIT_ABORTED) — before S4 only
S4 -> S5 : All users processed, OR T_execute expires, OR no viable transitions remain
S5 -> S6 : time_in_S5 >= P36 (forced closure), OR custody resolved AND settlement complete (whichever first)
```

### 4.7 B1 Abort Window

Voluntary exit (B1) is abortable before S4 (reallocation start). Once S4 begins, exit is irreversible.

**Rules:**
- S0-S3: CSP may request abort. System evaluates. If no irreversible actions taken -> EXIT_ABORTED. CSP returns to previous operational state.
- S4+: exit is irreversible. Connections being reallocated. Abort would create split-state.
- T_COOLOFF_ABORT: mandatory waiting period before new B1 can be initiated after an abort. Prevents gaming.

### 4.8 S3 Reallocation Timeout

P_EX_S3_TIMEOUT: maximum time allowed for S3 (reallocation preparation) before automatic progression to S4.

At timeout: emit REALLOCATION_TIMEOUT_REACHED. System proceeds to S4 regardless. If D&A has not completed reallocation plan -> system allocates based on available options (may include U2 path).

### 4.9 S4 Completion Gate

S4 -> S5 occurs when ANY of:
1. All users in transition queue processed
2. T_execute timer expires (hard cutoff, no extensions)
3. No further viable transitions exist (system-signal-only: Coverage OS alternate = false AND all users at terminal status)

No human may declare "no viable transitions remain." If system signals unavailable, condition (3) disabled.

### 4.10 S5 Completion Gate and Forced Closure

S5 -> S6 occurs when:

**Primary path:** Custody confirmation received (all devices terminal) AND settlement complete (Tranche 1 + 2).

**Forced closure path (BDN-EX-05):** After P36, S6 fires regardless of settlement completion.

**Forced closure rules:**
1. S5 has absolute cap: time_in_S5 >= P36 -> S6 fires. No extension.
2. Pre-closure snapshot: custody_status (resolved | written_off per BDN-ACS-01), settlement_status (complete | partial | pending), final_liability, residual_due.
3. Unresolved settlement does not block S6: settled = whatever completed within P36. Unpaid = POST_EXIT_RECOVERABLE_DUE. Unrecoverable -> write-off candidate.
4. S6 is terminal for participation, not accounting. Accounting items persist in Payment OS.
5. EXIT_COMPLETED event carries exit_financial_status in {CLEAN, RESIDUAL_DUE, WRITTEN_OFF}.
6. S5_ESCALATED + P36 reached -> forced S6.

**Custody gate:** Write-off (DEVICE_WRITE_OFF_CONFIRMED per BDN-ACS-01) satisfies custody gate. Alternative to RETURNED for Tranche 2 deposit settlement.

### 4.11 U2 Bounded Handling

Connections in U2 (temporarily unavailable — no serving CSP) are time-bounded.

**Rules:**
1. P_U2_MAX_DAYS: after expiry, connections auto-deactivate. CL OS deactivation_reason = ZONE_SUPPLY_EXHAUSTED.
2. Downstream distinction: Compensation: no CSP penalty (system-caused). Visibility: "Service unavailable — no provider in your area." Analytics: zone-churn, separate from voluntary churn.
3. Customer re-entry priority: Customers deactivated with ZONE_SUPPLY_EXHAUSTED get reentry_priority = HIGH in D&A ZONE_REACTIVATION_POOL. When zone recovers, reconnected first.

**ZONE_INACTIVE:** Terminal zone state in Capacity OS. Entry requires zero CSPs >= P_ZONE_INACTIVE_PERSISTENCE, no pipeline, no candidates. If conditions change -> reversed -> ZONE_REACTIVATION_POOL activated.

### 4.12 Re-Entry After S6

S6 is terminal for the exit lifecycle. Re-entry is a fresh onboarding — not reinstatement.

**Rules:**
1. Fresh onboarding through standard CSP Onboarding Flow Spec.
2. Eligibility is deterministic: prior exit conditions, outstanding liabilities (POST_EXIT_RECOVERABLE_DUE), exclusion status.
3. Integrity-exited CSPs (B2/FPV) -> excluded. No re-entry. No appeal.
4. Voluntary-exited CSPs -> eligible after T_COOLOFF_REENTRY + onboarding gates.
5. Performance-exited CSPs (B1 forced) -> eligible with additional scrutiny. Prior CI history visible.
6. No prior allocation, quality score, zone assignment carries over. Clean start.

### 4.13 Key Principles

**Single canonical state machine.** No forks by exit type, risk state, zone type, or partner size.

**Monotonic forward-only progression.** No reversals. No discretionary pauses (except B1 abort before S4).

**Risk does not change state order.** Risk determines S2 existence, execution mode, lever availability.

**Irreversibility rule.** Once S4 begins, no withdrawal. Re-entry requires fresh onboarding.

---

## §5 — PARAMETERS & THRESHOLDS

### 5.1 State Timers

| Parameter | SPR ID | Description | Value |
|---|---|---|---|
| Notice period | P23 | S2 duration | 14 days (shortenable at CSP request) |
| Routing restriction | P31 | S3 duration | 3 days |
| S3 reallocation timeout | P_EX_S3_TIMEOUT | Max S3 duration before forced S4 | TBD |
| Execution window | P32 | S4 maximum duration (hard cutoff) | 21 days |
| Offboarding window | P33 | S5 base duration | 7 days |
| Offboarding extension cap | P36 | Maximum total S5 duration (absolute cap — forced S6) | SPR-governed |
| Post-exit monitoring | P34 | T_monitor from S6 | 90 days (max 180) |
| Abort cooloff | T_COOLOFF_ABORT | Wait period after abort before new B1 | TBD |
| Re-entry cooloff | T_COOLOFF_REENTRY | Wait period after S6 before re-entry application | TBD |
| U2 max duration | P_U2_MAX_DAYS | Max days in U2 before auto-deactivation | TBD |

### 5.2 B1 Viability Thresholds

| Trigger | SPR ID | Parameters | Value |
|---|---|---|---|
| Routing viability failure | P37 | N consecutive routing failures in T days | N=5, T=7 |
| Capability viability failure | P38 | M ignored system alerts in T days | M=3, T=14 |
| Economic viability failure | P39 | Contribution margin < 0% for T_econ days | T_econ=60 |

### 5.3 R1 Pattern Thresholds

| Domain | SPR ID | N | T | T_grace |
|---|---|---|---|---|
| Responsiveness Degradation | P25 | 3 | 7 days | 48 hours |
| Task Non-Completion | P26 | 2 | 5 days | 24 hours |
| Workflow Evasion | P27 | 4 | 10 days | 72 hours |

### 5.4 R2 Threshold

Single verified artifact. Immediate escalation. No batch delay.

---

## §6 — WAVE ASSIGNMENT & DEPENDENCIES

### 6.1 Wave Position

Wave 2 (Levers + Lifecycle). Can operate in degraded mode with pre-defined fallback playbooks until Allocation and Coverage lock.

### 6.2 Upstream Dependencies

| Source | Signal | Status |
|---|---|---|
| Quality OS v1.6 | SLA state | Locked |
| Enforcement & FPV OS v1.4 | FPV verified signal (B2) | Locked |
| Compensation OS v1.5 | Contribution margin (B1) | Locked |
| Asset Custody OS v1.3 | Custody confirmation (S5 gate) | Locked |
| Payment OS v1.4 | Settlement complete (S5 gate) | Locked |
| Demand & Allocation OS | Routing failure count, zone supply | Pending |
| Capacity & Coverage OS | Alternate partner availability | Pending |
| Capacity & Coverage OS | ZONE_INACTIVE_DECLARED, ZONE_INACTIVE_REVERSED | Pending |

### 6.3 Downstream Dependencies

| Consumer | What They Read |
|---|---|
| Demand & Allocation OS | Routing reduce/freeze/reroute triggers |
| Compensation OS v1.5 | Upside pause + settlement trigger |
| Asset Custody OS v1.3 | Exit-triggered retrieval |
| Payment OS v1.4 | Tranche 1/2 settlement triggers, T_offboard extension |
| Capacity & Coverage OS | Supply graph removal |
| Data Access & Dashboard OS | Visibility restrictions |
| Connection Lifecycle OS v1.1 | User state changes (U0/U1/U2), SYSTEM_DEACTIVATION |

---

## §7 — INTERFACE CONTRACT

### 7.1 Reads-From

| Source OS | Signal ID | Purpose | Type |
|---|---|---|---|
| Quality OS v1.6 | QUAL_STATE_NON_COMPLIANT (sustained) | B1 capability trigger | Trigger |
| Quality OS v1.6 | QUAL_STATE_AT_RISK (sustained) | B1 early warning | Input |
| Enforcement & FPV OS v1.4 | ENFORCE_STATE_FPV_VERIFIED | B2 trigger | Trigger |
| Compensation OS v1.5 | COMP_STATE_CONTRIBUTION_MARGIN | B1 economic trigger | Input |
| Demand & Allocation OS | ALLOC_STATE_ROUTING_FAILURE | B1 routing trigger | Trigger |
| Demand & Allocation OS | ALLOC_STATE_ZONE_SUPPLY | Zone routing assessment | Condition |
| Capacity & Coverage OS | COVERAGE_STATE_ALTERNATE_AVAILABLE | Re-routing eligibility at S4 | Condition |
| Asset Custody OS v1.3 | Custody confirmation signal | S5 gate | Gate |
| Payment OS v1.4 | Settlement complete signal | S5 gate | Gate |
| Capacity & Coverage OS | ZONE_INACTIVE_DECLARED, ZONE_INACTIVE_REVERSED | U2/zone state | Input |

### 7.2 Writes-To

| Target OS | Trigger ID | Triggered By | Effect |
|---|---|---|---|
| D&A OS | EXIT_TRIGGER_ROUTING_REDUCE | S3 entry | Routing tapered/frozen per risk |
| D&A OS | EXIT_TRIGGER_ROUTING_FREEZE | R2 or B2 | Immediate freeze |
| D&A OS | EXIT_TRIGGER_REROUTE | S4 entry | Re-routing executed |
| Compensation OS | EXIT_TRIGGER_UPSIDE_PAUSE | R2 immediately; S3 entry for non-R2 | Upside paused. Base continues. |
| Compensation OS | EXIT_TRIGGER_SETTLEMENT | S5 entry | Final settlement triggered |
| Asset Custody OS | EXIT_TRIGGER_ASSET_RECONCILE | S5 entry | Retrieval for all CSP devices |
| Payment OS | EXIT_TRIGGER_TRANCHE_1 | S5 entry | Tranche 1 settlement |
| Payment OS | EXIT_TRIGGER_TRANCHE_2 | Custody confirmation received (or write-off) | Tranche 2 deposit reconciliation |
| Payment OS | EXIT_TRIGGER_OFFBOARD_EXTEND | T_offboard expiry without gate | Extend by P35, up to P36 |
| Capacity & Coverage OS | EXIT_TRIGGER_SUPPLY_REMOVE | S6 entry | Partner removed from supply graph |
| Data Access & Dashboard OS | EXIT_TRIGGER_VISIBILITY_RESTRICT | S3 entry (R1: aggregate) or R2 (none) | Visibility adjusted |
| CL OS v1.1 | EXIT_TRIGGER_USER_STATE_CHANGE | S3 or S4 | U0/U1/U2 updates |
| CL OS v1.1 | SYSTEM_DEACTIVATION | S4 reroute failure or B2 immediate | Per-connection deactivation |
| D&A, Capacity, Visibility | EXIT_ABORTED | B1 abort before S4 | Restore routing, capacity, status |
| Onboarding Service | CSP_REENTRY_EVALUATED, CSP_REENTRY_APPROVED, CSP_REENTRY_DENIED | Re-entry evaluation | Re-entry governance |
| XS | REALLOCATION_TIMEOUT_REACHED | S3 timeout | Forced S4 progression |

**SYSTEM_DEACTIVATION emission contract:**

Exit OS is the sole OS-level emitter of SYSTEM_DEACTIVATION into CL OS.

Payload: event_id (UUID), event_type (SYSTEM_DEACTIVATION), event_version ("1.0"), source_os (EXIT_OS), trigger_os (EXIT_OS), connection_id, exit_csp_id, trigger_reference_id, exit_state, deactivation_reason (EXIT_REALLOCATION_FAILURE or ENFORCEMENT_TERMINAL_ACTION), timestamp.

Emission rules:
1. One event per connection_id. Batch prohibited.
2. Scenario A (reallocation failure): emitted after reroute attempt fails, at/after S4.
3. Scenario B (B2 termination): emitted immediately upon B2 trigger.
4. Valid for any non-terminal connection state.
5. CL OS transitions to PENDING_DEACTIVATION.

### 7.3 Write-Back Prohibition

Exit OS never writes to Quality OS or Enforcement OS.

### 7.4 Circularity Assessment

All circular dependencies have declared cycle-breaking mechanisms. No real-time circular triggers. Exit <-> CL OS is one-directional (no circularity).

---

## §8 — INVARIANTS

| ID | Statement |
|---|---|
| **INV-EXO-01** | Single Canonical State Machine. One machine for all exits. Risk overlays behavior. |
| **INV-EXO-02** | Monotonic Forward-Only Progression. No reversals. No discretionary pauses. Waiting on gates with timer-driven escalation is permitted. B1 abort before S4 is the sole exception. |
| **INV-EXO-03** | Risk Monotonicity. One-way within exit cycle. |
| **INV-EXO-04** | No Human Discretion in Transitions (except voluntary declaration via formal system event). |
| **INV-EXO-05** | Exit Type Immutability. Once classified, cannot change. |
| **INV-EXO-06** | Partner Obstruction Cannot Block Progression. |
| **INV-EXO-07** | Base Earnings Protection through S5. |
| **INV-EXO-08** | User Silence Prohibition during disruption. |
| **INV-EXO-09** | Timer Determinism. All timers SPR-governed. |
| **INV-EXO-10** | S5 Gate Completeness. S5->S6 requires custody + settlement OR P36 absolute cap (forced closure). |
| **INV-EXO-11** | No Retroactive Exit Actions. S6 cannot be reopened. |
| **INV-EXO-12** | System-Verifiable Signals Only. |
| **INV-EX-12** | S4 Is the Point of No Return. Once reallocation begins, no abort. No reversal. Structural boundary. |
| **INV-EX-13** | S5 Cannot Exceed P36. Custody and settlement resolved to maximum extent within window. Residual converts to POST_EXIT_RECOVERABLE_DUE. Exit must close. |
| **INV-EX-14** | Exit Financial Status Is Explicit. Every EXIT_COMPLETED carries exit_financial_status. CLEAN, RESIDUAL_DUE, or WRITTEN_OFF. |
| **INV-EXO-13** | Re-Entry Requires Fresh Onboarding. No expedited path. No legacy privilege. |

---

## §9 — TRADE-OFFS

| ID | What We Chose | What We Gave Up | Why Acceptable |
|---|---|---|---|
| TRD-EXO-01 | Single state machine | Less per-type control | S2 conditional existence + lever-risk matrix suffice. |
| TRD-EXO-02 | Risk as orthogonal overlay | Harder to reason about | Matrix is finite and deterministic. |
| TRD-EXO-03 | Hard T_execute cutoff | Some users may enter U2 | U2 has defined resolution paths. Bounded by P_U2_MAX_DAYS. |
| TRD-EXO-04 | T_offboard with P36 absolute cap and forced closure | Exit can extend, then forced close | Protects CSP financial rights while ensuring exit finality. |
| TRD-EXO-05 | R2 single-event threshold | Higher false-positive risk | Verification standard mitigates. |
| TRD-EXO-06 | 90-day post-exit monitoring | Monitoring cost | Uses only system-verifiable signals. Expires automatically. |

---

## §10 — STRUCTURAL ASSUMPTIONS

| ID | Assumption | Mitigation |
|---|---|---|
| ASM-EXO-01 | Exit triggers exist upstream | Quality, Enforcement, Compensation locked. D&A pending — stub interface. |
| ASM-EXO-02 | Re-routing/migration infrastructure exists | S4 completion gate backstop. |
| ASM-EXO-03 | Single exit per CSP at any time | Higher-severity trigger absorbed as risk escalation. |
| ASM-EXO-04 | Field ops capacity for retrieval | T_offboard extensions provide buffer. P36 forced closure is ultimate backstop. |
| ASM-EXO-05 | PCA infrastructure for communications | State progression not blocked by PCA failure. |
| ASM-EXO-06 | D&A and Capacity OSes will lock | Degraded mode with pre-registered fallback playbooks. |

---

## §11 — FEEDBACK LOOPS

| Loop | Exit OS Role |
|---|---|
| LOOP-SYS-04 | Terminal stage. Enforcement/viability -> Exit. Drives to closure. Custody confirmation feeds Payment Tranche 2. |
| LOOP-FPV-01 | B2 integrity -> immediate exit. Resolution mechanism for verified FPV. |

**Self-Correction Signal:** R1 detection during S2 tightens monitoring. R2 triggers fast-path. Risk overlay is itself a self-correction mechanism.

### Does NOT Participate In

LOOP-SYS-01 (quality self-correction), LOOP-SYS-02 (enforcement recovery), LOOP-SYS-03 (carry-fee).

---

## §12 — FAILURE MODES & ROLLBACK

| ID | Failure | Response |
|---|---|---|
| FM-EXO-01 | Custody confirmation never arrives | T_offboard extends. At P36: forced S6. Unresolved becomes POST_EXIT_RECOVERABLE_DUE. |
| FM-EXO-02 | Settlement fails | Payment retries. At P36: forced S6. Unresolved amounts tracked as POST_EXIT_RECOVERABLE_DUE. |
| FM-EXO-03 | R2 during S2 | S2->S3 immediate. Notice forfeited. |
| FM-EXO-04 | B1 trigger during active voluntary exit | Absorbed. Risk may escalate. Type unchanged. |
| FM-EXO-05 | No alternate supply in zone (S4) | Users classified U2. Bounded by P_U2_MAX_DAYS -> ZONE_SUPPLY_EXHAUSTED auto-deactivation. |
| FM-EXO-06 | Evidence dispute for R2 | Irreversible within exit. Dispute affects re-entry treatment only. |
| FM-EXO-07 | PCA failure | State progression continues. Communication gap logged. Retry via alternate channel. |

### Rollback Protocol

- No exit state transition reversed (except B1 abort before S4).
- No risk escalation downgraded within exit.
- S5 has absolute cap P36 -> forced S6. POST_EXIT_RECOVERABLE_DUE for unresolved amounts.
- Timer extensions are the only variable. All corrections carry audit provenance.

---

## §13 — VERSION HISTORY & CHANGE LOG

| Version | Date | Change | Author |
|---|---|---|---|
| Steps 1-7 | Jan-Feb 2026 | Exit framework built incrementally. | Satyam |
| Interface Stub | Feb 2026 | Pre-Wave 1 interface declaration. | Satyam / Claude |
| v1.0 | Mar 2026 | Full OSTF conversion. All locked OS wiring. | Satyam / Claude |
| v1.1 | Mar 2026 | S5 force-close fix. S5_ESCALATED flag. Upside pause clarified. INV-EXO-04 clarified. | Satyam / Claude / Consultant |
| v1.2 | Mar 2026 | INV-EXO-02 refined. Base earnings timing tightened. | Satyam / Consultant |
| v1.3 | Mar 2026 | S5_ESCALATED = diagnostic only. R2 upside pause unambiguous. Degraded mode constrained. | Satyam / Consultant |
| v1.4 | Mar 2026 | Degraded mode playbooks pre-registered. R1 grace + notice interaction clarified. | Satyam / Consultant |
| v1.5 | Mar 2026 | S4 gate tightened. "Technical constraints" removed. System-signal-only for condition (3). | Satyam / Consultant |
| v1.6 | 2026-03-07 | AMT-07 closure. SYSTEM_DEACTIVATION emission contract to CL OS. Downstream count 7->8. | Claude + Consultant |
| v1.7 | 2026-03-19 | Amendment: (1) B1 abort window per BDN-EX-01 — abortable before S4, T_COOLOFF_ABORT, EXIT_ABORTED, INV-EX-12. (2) Re-entry governance per BDN-EX-02 — fresh onboarding, deterministic eligibility, integrity exclusion, T_COOLOFF_REENTRY. (3) S3 reallocation timeout per BDN-EX-03 — P_EX_S3_TIMEOUT, REALLOCATION_TIMEOUT_REACHED. (4) U2 bounded per BDN-EX-04 — P_U2_MAX_DAYS, ZONE_SUPPLY_EXHAUSTED, ZONE_INACTIVE reference. (5) S5 forced closure per BDN-EX-05 — P36 absolute cap, POST_EXIT_RECOVERABLE_DUE, exit_financial_status, INV-EX-13/14. Write-off satisfies custody gate per BDN-ACS-01. | Satyam + Claude |

### Cross-OS Version Dependencies

| Relationship |
|---|
| Quality OS v1.6: reads SLA states for B1 |
| Enforcement OS v1.4: reads FPV for B2 |
| Compensation OS v1.5: reads margin for B1; receives upside pause + settlement |
| Payment OS v1.4: receives Tranche 1/2; provides settlement as S5 gate |
| Asset Custody OS v1.3: receives retrieval; provides custody confirmation. Write-off satisfies gate. |
| SPR v1.1: all timers (P23-P39+) |
| D&A OS v1.2: reads routing failures; writes routing controls |
| Capacity & Coverage OS v1.1: reads alternate availability; writes supply removal |
| CL OS v1.1: writes user state changes + SYSTEM_DEACTIVATION |

### Appendices (Not Embedded)

- Appendix A: Exit Playbooks v1.2
- Appendix B: Partner-Facing Exit Policies v1.1
- Appendix C: User Continuity Protocols v1.2
- Appendix D: Post-Exit Monitoring v1.1
- Appendix E: System Lever Inventory v1.1

---

*End of Exit OS v1.7 — LOCKED*
