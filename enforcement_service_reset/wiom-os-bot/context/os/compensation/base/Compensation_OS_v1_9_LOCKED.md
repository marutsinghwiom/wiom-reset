WIOM
COMPENSATION OS
Economic Entitlement Engine
v1.9
Parallel lock with: Quality OS v1.6, Enforcement & FPV OS v1.4

| Field | Value |
|---|---|
| OS Name | Compensation OS |
| Version | 1.9 |
| Mode | Calibration. Transitions to Autonomous when BOTH conditions are met: (1) Compensation OS completes minimum 6 evaluation cycles (per OSTF §5.1 High-Centrality Exception) (2) Quality OS has entered Autonomous Mode. Rationale: Every Compensation parameter consumes or is calibrated against Quality OS outputs. Locking Compensation parameters while Quality is still calibrating is premature. Quality Autonomous is a prerequisite, not a courtesy. |
| Authority | Founder |
| Boundary | Computes economic entitlement. Does NOT execute cash movement (Payment & Settlement OS). Does NOT govern asset custody or deposit lifecycle (Asset Recovery OS). |
| Design Philosophy | Compensation is the calmest layer in the system. Money is structural, not motivational. If money is exciting, you have built a casino. If money is confusing, you have built resentment. If money is volatile, you have built fear. |

---

## §1. Objective

The Compensation OS deterministically computes economic entitlement from system-recognized inputs — connection stock, valid recharge events, SLA eligibility state, and Enforcement-triggered financial impact signals.

It produces versioned, forward-effective, auditable entitlement records for base payout, bonus uplift, and financial impact states (including carry fee application and FPV-linked holds).

It does not execute cash movement, settlement, or withdrawal (Payment & Settlement OS). It does not govern asset custody state or deposit lifecycle (Asset Recovery OS).

Constitutional test: If a CSP cannot explain their payout logic in one sentence, the objective is violated. If bonus fluctuates weekly due to minor SLA noise, the objective is violated. If money is used as behavioral punishment, the objective is violated. If two CSPs in the same SLA state earn differently for the same recharge count, the objective is violated.

**Terminological rule (BDN-SYSTEM-01, INV-CAEO-05):** Throughout this OS, "valid recharge event" and "ISP recharge" refer exclusively to CSP 30-day ISP recharge validated by RECHARGE_VALIDATOR. Customer recharge events (CUSTOMER_RECHARGE_CONFIRMED/EXPIRED/REVERSED, emitted by CUSTOMER_RECHARGE_VALIDATOR, governed by CAEO v1.0) have zero effect on CSP entitlement, CONNECTION_ENTITLEMENT credit, bonus tiers, or settlement amounts. CSP money and customer money are structurally separate.

---

## §2. Primitive Mapping

Per OSTF §2, each OS must map to locked PCA primitives and CSP-derived system constraints.

| ID | Name | Compensation Application |
|---|---|---|
| P3 | System Pricing Integrity | Base payout and bonus rates are governed by versioned rate card. Non-negotiable. Equal across all CSPs. No geography, tenure, relationship, or rating influence. Price is structural, not conversational. |
| P4 | Risk Centralization | System absorbs demand and churn volatility. CSP bears execution quality risk only. Customer recharge timing does not affect bonus. Bonus is based on CSP-underwritten recharge events, not customer payment status. Per BDN-SYSTEM-01: CSP recharge governs connection lifecycle and CSP economics. Customer recharge governs customer access entitlement (CAEO v1.0). Compensation OS consumes only CSP recharge truth from RECHARGE_VALIDATOR. It never reads from or reacts to CUSTOMER_RECHARGE_VALIDATOR events. |
| P5 | Quality-Gated Growth | Bonus eligibility is binary-gated on Quality composite state = COMPLIANT and Service Stability domain = COMPLIANT. No partial eligibility. No override. |
| P7 | No Territory Entitlement | No geography-based rate differentiation. No tenure-based modifier. No volume-based bonus tiers. No relationship leverage affecting payout. Rate card is universal (P3 + P7 together). Scale emerges from quality, not negotiated territory economics. |
| P8 | Role-Appropriate Visibility | CSP sees: current bonus tier, their metric values, published band ranges (Good: ≥X% uptime, VG: ≥Y%, EXC: ≥Z%), trend direction, entitlement calculation, and evaluation window. CSP does not see: SBP dispersion mechanics, internal stabilization logic, or how band widths are set. Band ranges enable self-correction. SBP mechanics prevent edge-gaming. |
| F1 | Income Predictability (Functional Constraint) | CSP must be able to model income without ambiguity. Base = recharge count × rate. Bonus = recharge count × tier rate. One-sentence explainable. |
| E1 | No Retroactive Changes (Economic Constraint) | Money already earned is never clawed back as punishment. Entitlement records are immutable once computed. Rate card changes are forward-effective only and require version increment. No historical recomputation. Non-retroactive enforcement is absolute. |
| E2 | No Discretionary Deductions (Economic Constraint) | No manual, case-by-case financial penalties. All deductions are deterministic, trigger-based, and auditable. FPV holds require Enforcement trigger, not human judgment. |
| S1 | No Multi-Lever Punishment (Stability Constraint) | SLA state already affects routing (Allocation OS). Compensation must not amplify unpredictably. Bonus pause is the only economic consequence of RESTRICTED state. Does not stack with additional economic penalties. |
| OSTF §4.9 | System-Wide Invariant: Visibility Before Consequence | Not a PCA primitive. Visibility Before Consequence is implemented by Quality OS publishing states, not by Compensation. Compensation respects VBC by applying bonus eligibility only after visible SLA state publication. Bonus state changes reflect Quality states that are already visible on CSP dashboard. Compensation never creates a consequence before the underlying state is visible. |

---

## §3. State Definitions

Compensation OS maintains a single economic posture per CSP. The effective posture is determined by the highest-severity active trigger from Enforcement OS. States are ordered by severity.

**Enforcement Health Gate (BDN-ENF-02):** Compensation OS applies posture-dependent economics (COMP_STATE_BONUS_PAUSED, COMP_STATE_PAYOUT_FROZEN, or restoration to COMP_STATE_FULL) only when Enforcement OS health is verified for the current evaluation cycle via ES_HEALTHY_CYCLE_CONFIRMED. If ES health is not proven:
- Settlement is flagged as POSTURE_UNVERIFIED for that cycle.
- Posture-dependent bonus pause or restoration is NOT applied based on stale posture.
- Base payout continues unconditionally (base is posture-independent per INV-CS-02).
- Log for ops review.

| State | Name | Description | Entry Condition |
|---|---|---|---|
| COMP_STATE_FULL | Full Entitlement | CSP earns base payout per recharge event. Bonus eligibility active (subject to SLA gate). No holds, no freezes. Default state. | No active Enforcement triggers affecting Compensation. |
| COMP_STATE_BONUS_SUSPENDED | Bonus Suspended | Base payout continues per recharge event. Bonus eligibility paused. No bonus accrual during this state. Carry fee and other computations unaffected. | ENFORCE_TRIGGER_RESTRICTION received. Performance track: CSP is ENF_STATE_RESTRICTED. |
| COMP_STATE_FINANCIAL_HOLD | Financial Hold | Base payout continues. Bonus suspended (if not already). Wallet balance held per FPV damage classification. Hold amount computed from recovery_source in FPV trigger payload. | ENFORCE_TRIGGER_FPV received. Integrity track: CSP is ENF_STATE_FPV_FLAGGED. |
| COMP_STATE_PAYOUT_FROZEN | Payout Frozen | All entitlement computation continues (records generated) but payouts are frozen. No withdrawal possible. This is the most severe economic posture short of settlement. | ENFORCE_TRIGGER_SUSPENSION received. Integrity track: CSP is ENF_STATE_SUSPENDED. |
| COMP_STATE_SETTLED | Settled | Terminal state. Exit settlement snapshot computed: earned unpaid base + bonus, carry fee netting, FPV hold resolution. Entitlement ledger closed. Irreversible. | Exit OS trigger (B1 concluded not viable, or B2 immediate exit). ENFORCE_TRIGGER_TERMINATION received. |

**POSTURE_UNVERIFIED (transient, not a posture state):**
Not a new economic posture. It is a processing flag indicating that the current cycle's posture truth could not be verified from Enforcement OS. **POSTURE_UNVERIFIED does not block settlement.** SETTLEMENT_LOCKED must not wait for ES health — unverified cycles lock and resolve forward. Behavior during POSTURE_UNVERIFIED:
- Base entitlement: computed normally (unconditional per INV-CS-02).
- Bonus entitlement: computed using last verified posture. Flagged as provisional.
- Settlement: if SETTLEMENT_LOCKED fires during POSTURE_UNVERIFIED, settlement carries `posture_verification_status = UNVERIFIED`.

**Resolution path (BDN-ENF-02 Rules 4-6):**
- When ES health restores: ES emits current posture via ENFORCEMENT_POSTURE_UPDATED.
- If SETTLEMENT_LOCKED has NOT yet fired for the affected cycle: Compensation recomputes using verified posture before locking. No adjustment needed.
- If SETTLEMENT_LOCKED already fired: adjustment credit/debit applies to the NEXT cycle as a forward-effective correction. Locked settlement is not mutated (consistent with DA-08, BDN-CO-03, BDN-PA-02).

Downstream Precedence (from Enforcement OS §7.1): PAYOUT_FROZEN supersedes FINANCIAL_HOLD supersedes BONUS_SUSPENDED. If integrity posture is active, performance consequences are not double-applied. Compensation applies the most severe active posture only.

State Ordering: FULL < BONUS_SUSPENDED < FINANCIAL_HOLD < PAYOUT_FROZEN < SETTLED. When multiple triggers are active, Compensation resolves to the highest-severity state. When a higher-severity trigger lifts, Compensation reverts to the next-highest active trigger state, not to FULL.

---

## §4. Parameters

Calibration duration: per OSTF §5.1 High-Centrality Exception — Compensation OS runs minimum 6 evaluation cycles before Autonomous Mode. Parameter tuning occurs throughout calibration. Rate card values are versioned separately from OS parameters.

| Parameter | Name | Definition | Wave 1 Value |
|---|---|---|---|
| C01 | Base Payout Rate | Fixed amount credited per valid 30-day ISP recharge event. From versioned rate card. Equal across all CSPs. Independent of SLA state, rating, geography, tenure, or relationship. | ₹300 (Rate Card v1.0) |
| C02 | Bonus Evaluation Window | Calendar period over which bonus is computed. Recharge events within this window are counted for bonus base. | Monthly (calendar month) |
| C03-GOOD | Bonus Rate — Good Tier | Per-recharge bonus amount for Good quality band. Applied to count of recharge events in C02 window. | ₹[___] per recharge (Rate Card v1.0) |
| C03-VG | Bonus Rate — Very Good Tier | Per-recharge bonus amount for Very Good quality band. | ₹[___] per recharge (Rate Card v1.0) |
| C03-EXC | Bonus Rate — Excellent Tier | Per-recharge bonus amount for Excellent quality band. | ₹[___] per recharge (Rate Card v1.0) |
| C04 | Carry Fee Rate | Daily debit amount per idle NetBox exceeding idle threshold (C05). Accrued daily. Computed by Compensation OS. Idle state determined by Asset Recovery OS. | ₹[___] per day (Rate Card v1.0) |
| C05 | Carry Fee Idle Threshold | Number of days a NetBox must be idle before carry fee begins accruing. Prevents penalizing normal operational gaps. | [15] days |
| C06 | SBP — Stability Band Parameter | Defines the dispersion width between bonus tier thresholds. Version-controlled. Changes require rate card version increment + Quality OS calibration milestone approval. See Stability Band Doctrine below. | Wide (Wave 1 calibration) |
| C07 | Rate Card Version | Active rate card version. All entitlement computations reference this version. Version changes are forward-effective only. | v1.0 |
| C08 | Retrieval Window Cap | Maximum number of days RETRIEVAL_PENDING clock pause is allowed before carry fee counter resumes. Prevents indefinite avoidance of carry fee by marking retrieval pending without completing return. | [___] days |

Parameter Lock: Calibration Mode ends when BOTH gates are met: (1) minimum 6 evaluation cycles complete, AND (2) Quality OS has entered Autonomous Mode. After both gates clear, Compensation enters Autonomous Mode. Changes then require Override Protocol (OSTF §5.3). Rate card changes always require version increment regardless of mode.

### 4.1 Stability Band Doctrine (Wave 1)

During initial system calibration, bonus tier thresholds shall be configured as wide stability bands to absorb SLA variance and minimize oscillation risk. This is a structural parameter, not a discretionary adjustment.

| Principle | Rule |
|---|---|
| Purpose | Wide bands dampen SLA calibration noise. Quality OS is still tuning thresholds during Wave 1. Narrow bonus bands would create double volatility — SLA oscillation amplified by economic oscillation. |
| SBP is version-controlled | Stability Band Parameter (C06) is part of the rate card. Changes require rate card version increment. No silent tightening. |
| Forward-effective only | Band tightening applies only to future evaluation windows. No retroactive reclassification of historical bonus tiers. |
| Calibration milestone required | Band tightening is permissible only after Quality OS calibration stabilizes. Stabilization = Quality OS exits calibration mode and enters Autonomous. |
| Communication discipline | Band tightening is positioned as 'precision upgrade after calibration,' not 'raising the quality bar.' Language matters. Economic tightening is the most sensitive structural move. |
| Wave 1 design bias | Wide bands + sustained pattern requirement. Tier movement requires sustained quality across multiple evaluation windows (inherited from Quality OS state stability). No independent dampening layer inside Compensation — Compensation trusts Quality OS state stability. |

Why no secondary stabilization: Quality OS already produces states via sustained pattern evaluation (P01 rolling windows, P10/P11 recovery windows). Bonus eligibility gates on Quality composite state. If Quality state does not oscillate, bonus tier will not oscillate. If bonus still oscillates despite Quality OS stability, fix Quality OS — do not patch Compensation.

Quality State Stability Dependency: If Quality OS produces oscillating composite states beyond tolerance (e.g., >X% of CSPs experience state flip within a single evaluation window), Compensation OS does not patch the instability. No smoothing layer, no dampening logic, no hidden stabilizers. Calibration must occur in Quality OS. This clause prevents future teams from embedding compensatory hacks inside the economic layer.

---

## §5. Event Universe

Complete inventory of events that Compensation OS processes. No event outside this list may affect entitlement computation.

| Event | Type | Trigger Source | Compensation OS Action | Cycle |
|---|---|---|---|---|
| Valid 30-day ISP recharge | Credit | Recharge validation system (RECHARGE_VALIDATOR) | Compute base payout: C01 per event. Record in entitlement ledger. Tag with rate card version. | Per event (real-time) |
| Bonus computation | Credit | Monthly evaluation cycle (C02) | Count valid recharge events in window. Apply SLA eligibility gate. Determine tier from Internet Quality metrics. Compute: recharge count × tier bonus rate (C03-x). Record in entitlement ledger. | Monthly |
| Carry fee accrual | Debit | Asset Recovery OS (idle NetBox signal) | If NetBox idle > C05 days, accrue C04 per day. Record in entitlement ledger. | Daily |
| FPV financial hold | Freeze | ENFORCE_TRIGGER_FPV | Compute hold amount from trigger payload (recovery_source, estimated_amount). Apply hold to NETBOX_DEPOSIT (DEVICE_DAMAGE) or WALLET (all others). Record hold in entitlement ledger. | Per event (immediate) |
| FPV deduction | Debit | ENFORCE_TRIGGER_REINSTATEMENT or ENFORCE_TRIGGER_TERMINATION | Compute confirmed deduction from investigation outcome. Apply against held instrument. Release remaining hold. Record deduction in entitlement ledger. | Per event |
| FPV cleared | Release | ENFORCE_TRIGGER_FPV_CLEARED | Release all holds for this FPV event. No deduction. Record release in entitlement ledger. | Per event |
| Recharge reversal | Adjustment | Recharge validation system (failed/reversed) | Reverse base payout for the specific event. Adjustment recorded with original event reference. Does not affect other entitlements. | Per event |
| Rate card version transition | Structural | Rate Card governance (version increment) | Apply new C01, C03-x, C04 rates to all events occurring after effective date. Events before effective date remain at prior version. No retroactive recomputation. | Per version change |
| Exit settlement | Terminal | Exit OS trigger (B1 not viable / B2 immediate) | Compute terminal entitlement snapshot: earned unpaid base, earned unpaid bonus (pro-rata for partial month), carry fee netting, FPV hold resolution. Close entitlement ledger. Emit settlement record to Payment & Settlement OS. | Once (terminal) |
| CI intervention support | Credit | CI_SUPPORT_DISBURSEMENT_APPROVED from CIS | Validate support_type = INTERVENTION_SUPPORT. Validate support_amount ≤ P103 × compliant_bonus_ceiling for csp_id. Create INTERVENTION_SUPPORT disbursement record. Emit COMP_INTERVENTION_SUPPORT_CREATED. | Per event |

Event Closure: No event outside this table may affect entitlement. If a new economic event is proposed, it must be added to this table via OS version increment. No silent economic events.

---

## §6. Entitlement Computation Logic

### 6.1 Base Payout

| Attribute | Rule |
|---|---|
| Formula | Base Payout = C01 per valid 30-day ISP recharge event |
| Trigger | Valid recharge event confirmed by recharge validation system (RECHARGE_VALIDATOR) |
| Timing | Credited to entitlement ledger on event confirmation |
| SLA dependency | None. Base payout is unconditional. SLA state does not affect base. A NON_COMPLIANT CSP earns base on every valid recharge. |
| Enforcement dependency | None for computation. Payout execution may be frozen (COMP_STATE_PAYOUT_FROZEN) but entitlement is still recorded. |
| Rate card dependency | C01 value from active rate card version at time of event |
| CSP variation | None. All CSPs earn identical base per recharge. No geography, tenure, volume, or relationship modifier. |

Base payout is the economic spine. It is unconditionally computed on every valid recharge event regardless of SLA state, Enforcement posture, or any other system condition. The entitlement record exists even if payout is frozen. This ensures no earned income disappears — only its release timing changes.

### 6.2 Bonus Computation

| Attribute | Rule |
|---|---|
| Formula | Bonus = (Count of valid recharge events in C02 window) × (Tier bonus rate C03-x) |
| Evaluation window | C02 (monthly, calendar month) |
| Bonus base | Count of valid ISP recharge events occurring within the evaluation window. Each recharge is counted once, in the window it occurred. No double-counting across windows. Definition lock: For Compensation OS, 'Active' for bonus purposes is defined as 'a valid ISP recharge event recognized in the evaluation window.' Bonus base is NOT customer-paid activity. NOT 'active on last day.' NOT stock snapshot. It is CSP-underwritten recharge commitment counted as events. |
| Eligibility gate (binary) | Evaluated at window close (end of C02 evaluation window). Quality composite state = COMPLIANT AND Service Stability domain = COMPLIANT. If either condition fails at window close → no bonus for this window. No partial eligibility. This is end-of-window evaluation. If CSP was non-compliant mid-month but recovered before window close, they are eligible. |
| Tier determination | Internet Quality metrics (% Uptime, Speed/Latency compliance band) evaluated at window close. Good = meets minimum compliant quality band. Very Good = above defined quality band. Excellent = top defined quality band. Thresholds governed by SBP (C06). Band ranges are published to CSP. |
| Enforcement dependency | If COMP_STATE_BONUS_SUSPENDED or higher severity is active at window close → no bonus for this window. If restriction lifts before window close, eligibility is restored for this window. See T-COMP-03 for end-of-window vs full-window trade-off. |
| Bonus pause mechanics | On ENFORCE_TRIGGER_RESTRICTION: bonus eligibility suspended immediately (state change). On ENFORCE_TRIGGER_RESTRICTION_LIFTED: bonus eligibility resumes immediately. Final determination at window close: if BONUS_SUSPENDED at close, no bonus. If lifted before close, eligible. Explicit rule: Temporary suspension during the evaluation window does not affect eligibility if state is COMP_STATE_FULL at window close. Engineers must not apply mid-window suspension to the entire month. |
| Telemetry failure rule | If Wiom telemetry fails (NMS outage, data ingestion failure, monitoring disruption): bonus tier defaults to last confirmed tier. No downgrade during blind period. No upgrade. No retroactive reclassification after recovery. Measurement risk belongs to Wiom, not CSP. |
| First month rule | Bonus eligibility begins only after completion of the first full evaluation window (C02). No partial-first-month bonus. CSP onboarded mid-month does not earn bonus for the onboarding month. First eligible window = first full calendar month of operation. This prevents onboarding timing confusion and ensures tier determination has a complete data window. |

One-sentence test: 'I did 95 recharges this month. I am in Very Good tier. I earn ₹300 per recharge plus ₹X bonus per recharge.' If the CSP cannot say this, computation logic is too complex.

### 6.3 Carry Fee

| Attribute | Rule |
|---|---|
| Formula | Carry Fee = C04 per day per idle NetBox, after C05 idle threshold |
| Interface contract | Asset Recovery OS owns idle state determination and produces an idle-days counter per NetBox. Compensation OS consumes the idle-days counter as input and computes the carry fee debit as entitlement impact. Same pattern as Quality-to-Compensation: source OS produces state, Compensation consumes and computes economic impact. |
| Trigger | Asset Recovery OS signals NetBox idle status with idle-days counter. Compensation OS computes daily accrual when counter > C05. |
| Idle definition | NetBox is idle if not deployed on an active connection. Idle state and substates are determined by Asset Recovery OS, not Compensation OS. |
| Accrual start | Day C05 + 1 after NetBox becomes idle (per Asset Recovery OS counter) |
| Accrual end | Asset Recovery OS counter resets or pauses: NetBox deployed on active connection, NetBox returned to Wiom, or CSP exits |
| RETRIEVAL_PENDING rule | If Asset Recovery OS signals RETRIEVAL_PENDING substate (retrieval requested but not yet collected), the idle-days counter pauses. Carry fee does not accrue during retrieval window. CSP should not bear cost for Wiom-side collection delay. Counter resumes only if retrieval fails and NetBox returns to IDLE_AVAILABLE. Control loop guard: RETRIEVAL_PENDING clock pause is capped at C08 days. After cap expires, carry fee counter resumes regardless of retrieval status, unless device is physically returned. Prevents indefinite carry fee avoidance by marking retrieval pending without completing return. |
| Purpose | Operational friction to prevent NetBox hoarding. Not a penalty. Not tied to SLA. Not tied to Enforcement. |

### 6.4 FPV Financial Impact

| Attribute | Rule |
|---|---|
| Trigger | ENFORCE_TRIGGER_FPV with payload: fpv_type, recovery_source, severity, estimated_amount |
| Instrument selection (not deposit governance) | Compensation OS selects the recovery instrument based on FPV type. This is instrument selection, not custody governance. recovery_source = NETBOX_DEPOSIT → hold against NetBox security deposit (DEVICE_DAMAGE only). recovery_source = WALLET → hold against wallet balance (DISINTERMEDIATION, FRAUD, SAFETY, DATA_MISUSE). Asset Recovery OS owns deposit instrument state (custody, balance, eligibility). Compensation OS places a hold state against the selected instrument but does not decide deposit eligibility or return. |
| Hold amount | estimated_amount from trigger payload. If NETBOX_DEPOSIT selected but deposit insufficient for DEVICE_DAMAGE: overflow to wallet. |
| Deduction on resolution | If FPV confirmed: deduct confirmed amount from held instrument. Release remaining hold. If FPV cleared: release entire hold. No deduction. |
| Computation only | Compensation OS computes hold/deduction amounts and records them in entitlement ledger. Payment & Settlement OS executes actual fund movement against wallet. Asset Recovery OS governs any deposit instrument claim execution. |

### 6.5 Exit Settlement

| Attribute | Rule |
|---|---|
| Trigger | Exit OS trigger (B1 concluded not viable, or B2 immediate exit, or ENFORCE_TRIGGER_TERMINATION) |
| Snapshot contents | Earned unpaid base payout (recharges confirmed but not yet settled). Earned unpaid bonus (pro-rata for partial month): Bonus base = count of valid recharge events in current window up to exit date. Bonus tier = last confirmed tier (defined as: tier determined at the most recent completed bonus evaluation cycle prior to exit trigger). Not recomputed at exit. No ad-hoc evaluation on exit-day metrics. Pro-rata bonus = recharge count × last confirmed tier rate. If no confirmed tier exists (first month, never eligible): no bonus. Carry fee netting (outstanding carry fee balance). FPV hold resolution (confirmed deductions applied, remaining holds released or converted). Net settlement amount. |
| Ledger closure | Entitlement ledger closed after snapshot. No further entitlements accrue. State = COMP_STATE_SETTLED (irreversible). |
| Output | Settlement record emitted to Payment & Settlement OS for cash execution. |

### 6.6 Intervention Support Disbursement

| Attribute | Rule |
|---|---|
| Trigger | CI_SUPPORT_DISBURSEMENT_APPROVED event from CIS |
| Cap rule | amount ≤ P103 × compliant_bonus_ceiling (enforced by CI OS before emitting approval) |
| Analytics treatment | Displayed separately in CSP wallet — not aggregated into bonus line |
| Bonus eligibility effect | None — INTERVENTION_SUPPORT does not affect Quality OS measurement or bonus eligibility |
| Settlement | Follows standard settlement cadence per Payment OS |
| Idempotency | intervention_id is the idempotency key. Duplicate CI_SUPPORT_DISBURSEMENT_APPROVED for same intervention_id must not create duplicate disbursement records. |

compliant_bonus_ceiling is derivable from existing Compensation OS parameters:
```
compliant_bonus_ceiling = stock_count × base_rate + max_excellence_bonus
```
CI OS reads this value via a Compensation OS query interface at INTERVENTION_ACTIVE state entry. This is a read — CI OS does not write Compensation OS state.

---

## §7. State Transition Table

All transitions are trigger-driven from Enforcement OS or Exit OS. Compensation OS does not independently detect or evaluate CSP behavior. It receives signals and computes entitlement impact.

| From | To | Trigger | Compensation Action | Revert Condition |
|---|---|---|---|---|
| FULL | BONUS_SUSPENDED | ENFORCE_TRIGGER_RESTRICTION | Pause bonus eligibility. Base payout continues. Record state change. | ENFORCE_TRIGGER_RESTRICTION_LIFTED → revert to FULL |
| FULL | FINANCIAL_HOLD | ENFORCE_TRIGGER_FPV | Compute hold amount per recovery_source. Apply hold. Bonus suspended implicitly (integrity supersedes). | ENFORCE_TRIGGER_FPV_CLEARED → revert to FULL OR ENFORCE_TRIGGER_REINSTATEMENT → apply deduction, revert to FULL or BONUS_SUSPENDED if restriction still active |
| FULL | PAYOUT_FROZEN | ENFORCE_TRIGGER_SUSPENSION | Freeze all payouts. Entitlement computation continues (records generated). No withdrawal. | ENFORCE_TRIGGER_REINSTATEMENT → revert to prior state |
| BONUS_SUSPENDED | FINANCIAL_HOLD | ENFORCE_TRIGGER_FPV | Compute hold. Bonus already suspended. Hold applies additionally. | ENFORCE_TRIGGER_FPV_CLEARED → revert to BONUS_SUSPENDED (restriction still active) |
| BONUS_SUSPENDED | PAYOUT_FROZEN | ENFORCE_TRIGGER_SUSPENSION | Freeze all payouts. Supersedes bonus suspension. | ENFORCE_TRIGGER_REINSTATEMENT → revert to BONUS_SUSPENDED (restriction still active) |
| BONUS_SUSPENDED | FULL | ENFORCE_TRIGGER_RESTRICTION_LIFTED | Resume bonus eligibility. Full entitlement restored. | N/A (this IS the revert) |
| FINANCIAL_HOLD | PAYOUT_FROZEN | ENFORCE_TRIGGER_SUSPENSION | Freeze all payouts. Hold remains. Supersedes hold-only state. | ENFORCE_TRIGGER_REINSTATEMENT → revert to FINANCIAL_HOLD or BONUS_SUSPENDED |
| FINANCIAL_HOLD | FULL or BONUS_SUSPENDED | ENFORCE_TRIGGER_FPV_CLEARED | Release hold. Revert to underlying performance state (FULL if no restriction; BONUS_SUSPENDED if restriction active). | N/A (this IS the revert) |
| PAYOUT_FROZEN | Prior active state | ENFORCE_TRIGGER_REINSTATEMENT | Unfreeze payouts. Apply confirmed deductions. Revert to the highest remaining active trigger state. | N/A (this IS the revert) |
| ANY | SETTLED | Exit OS trigger OR ENFORCE_TRIGGER_TERMINATION | Compute exit settlement snapshot. Close entitlement ledger. Irreversible. | None — SETTLED is terminal |

Revert logic: When a higher-severity trigger lifts, Compensation does NOT revert to FULL. It reverts to the highest remaining active trigger state. Example: CSP is PAYOUT_FROZEN (suspension) + BONUS_SUSPENDED (restriction). Suspension lifts → revert to BONUS_SUSPENDED, not FULL. Restriction must also lift to reach FULL.

Enforcement Precedence Rule: Compensation never double-applies consequences. PAYOUT_FROZEN includes all lesser restrictions implicitly. When frozen, bonus suspension and financial hold are not separately tracked as active consequences — only as state memory for revert.

---

## §8. Cross-OS Interfaces

### 8.1 Reads-From (Inputs)

| Source OS | Data Consumed | Interface | Timing |
|---|---|---|---|
| Quality OS | Composite SLA state (COMPLIANT / AT_RISK / NON_COMPLIANT / RECOVERY). Service Stability domain state. Internet Quality metrics (for bonus tier). | State subscription | Per evaluation window (P01) |
| Enforcement OS | ENFORCE_TRIGGER_RESTRICTION. ENFORCE_TRIGGER_RESTRICTION_LIFTED. ENFORCE_TRIGGER_FPV (with damage classification payload). ENFORCE_TRIGGER_FPV_CLEARED. ENFORCE_TRIGGER_SUSPENSION. ENFORCE_TRIGGER_REINSTATEMENT. ENFORCE_TRIGGER_TERMINATION. | Event bus (trigger subscription) | Per event (immediate for integrity; delayed by P15 for performance) |
| Enforcement OS | ES_HEALTHY_CYCLE_CONFIRMED | Event bus | Per evaluation cycle. Presence = Enforcement posture is verified for this cycle. Apply posture-dependent economics normally. Absence = Enforcement health not proven. Flag POSTURE_UNVERIFIED. Do not apply posture changes from stale data. |
| Asset Recovery OS | NetBox idle status per device with idle-days counter. Custody substates: IDLE_AVAILABLE, RETRIEVAL_PENDING, RETURNED. Deposit instrument balance (for FPV instrument selection). Asset Recovery OS owns custody state. Compensation consumes idle counter and deposit instrument view. | State subscription + instrument view | Daily (idle counter). Per event (custody substate changes). |
| Exit OS | Exit settlement trigger (B1 not viable / B2 immediate) | Event bus | Per event (terminal) |
| Recharge Validation System | Valid recharge events. Recharge reversals. | Event stream | Per event (real-time) |
| Rate Card Governance | Active rate card version. Effective date. C01, C03-x, C04 values. | Version subscription | Per version change |
| CI OS (CIS) | CI_SUPPORT_DISBURSEMENT_APPROVED | Event bus | Per event |

### 8.2 Writes-To (Outputs)

| Destination OS | Data Emitted | Interface | Timing |
|---|---|---|---|
| Payment & Settlement OS | Entitlement ledger records: Base payout entitlement records. Bonus entitlement records. Carry fee accrual records. FPV hold/deduction records. Intervention support disbursement records. Exit settlement snapshot. Compensation OS emits entitlement ledger records only. Payment & Settlement OS is the only OS permitted to mutate wallet balance or execute transfers. Entitlement ledger (Compensation) and wallet ledger (Payment) are distinct instruments. | Entitlement ledger (read access for Payment OS) | Per event / per cycle |
| Data Access OS | CSP economic dashboard data: Current bonus tier. Published band ranges (Good/VG/EXC thresholds). Recharge count in window. Bonus eligibility status. Entitlement summary. Hold status (if any). | Dashboard data feed | Near-real-time |

### 8.3 Canonical Outbound Events

#### EVENT: COMP_ENTITLEMENT_UPDATED

**Class:** FACT
**Emitter:** CS (Compensation Service)
**Entity scope:** csp
**Partition key:** csp_id

**When emitted:** Whenever Compensation OS produces or revises the authoritative earnings outcome for a CSP for a specific earning period. Covers:
- End of C02 evaluation window (monthly bonus computation)
- Rate card version transition (base payout revision)
- SLA eligibility state change affecting bonus tier
- Upside pause or resume via EXIT_TRIGGER_UPSIDE_PAUSE

**Payload:**

| Field | Type | Required | Source |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose entitlement changed |
| `earning_period_id` | String | Yes | Period identifier (e.g. `2026-02` for calendar month) |
| `earning_period_start` | ISO-8601 UTC | Yes | Start of earning period |
| `earning_period_end` | ISO-8601 UTC | Yes | End of earning period |
| `base_payout_amount` | Decimal (INR) | Yes | Authoritative earned base payout for period |
| `bonus_tier` | Enum: NONE / GOOD / VERY_GOOD / EXCELLENT | Yes | Current bonus tier outcome |
| `upside_status` | Enum: ACTIVE / PAUSED / INELIGIBLE / EARNED | Yes | Current upside outcome state |
| `entitlement_status` | Enum: PROVISIONAL / FINAL | Yes | PROVISIONAL = in-period live view; FINAL = window-close computation |
| `computed_at` | ISO-8601 UTC | Yes | When CS computed this entitlement |
| `reason_code` | String | No | Machine-readable reason if status changed materially (e.g. RESTRICTION_LIFTED, WINDOW_CLOSE, RATE_CARD_UPDATE) |
| `rate_card_version` | String | Yes | Rate card version used for computation |

**Suppression (R1):** `base_payout_amount` computation formula, rate card logic, tier progression rules, and bonus band thresholds are SUPPRESSED for R1. R1 sees: earning_period_id, bonus_tier, upside_status, entitlement_status only.

**Replay:** FACT — replay-safe. Reconstructs compensation entitlement state per csp_id per earning period.

**Consumers:** RMS (CSP_EARNINGS_VIEW)

#### EVENT: COMP_SETTLEMENT_STATUS_UPDATED

**Class:** FACT
**Emitter:** CS (Compensation Service)
**Entity scope:** csp
**Partition key:** csp_id

**When emitted:** Whenever settlement state changes for an earning period — including payout cycle execution, freeze application/release, and terminal settlement on exit.

**Payload:**

| Field | Type | Required | Source |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose settlement state changed |
| `earning_period_id` | String | Yes | Links to COMP_ENTITLEMENT_UPDATED |
| `settlement_status` | Enum: PENDING / IN_PROGRESS / SETTLED / FROZEN / FAILED | Yes | Current settlement state |
| `settlement_reference_id` | String | No | Payment obligation reference if available |
| `status_changed_at` | ISO-8601 UTC | Yes | Timestamp of state change |
| `failure_reason_code` | String | No | Present only when status = FAILED |

**Suppression:** No suppression required — settlement status is visible to R1.

**Replay:** FACT — replay-safe. Reconstructs settlement state per csp_id per earning_period_id.

**Consumers:** RMS (CSP_EARNINGS_VIEW)

#### EVENT: COMP_CONNECTION_CREDIT_ISSUED

**Class:** FACT
**Emitter:** CS (Compensation Service)
**Entity scope:** csp
**Partition key:** csp_id

**Trigger conditions by credit_type:**

| credit_type | Trigger | Amount | Condition |
|---|---|---|---|
| `CONNECTION_ENTITLEMENT` | `RECHARGE_CONFIRMED` on a Wiom-assigned connection | ₹300 (fixed, Rate Card governed) | Only for Wiom-demand-assigned connections. Not for self-acquired connections. |
| `BONUS_CREDIT` | Bonus program rule evaluation by CS | Variable — program-defined | Fires when CS evaluates bonus entitlement at cycle close |
| `PROGRAM_CREDIT` | Temporary program rule met | Variable — program-defined | Fires when CS applies any active operator-configured program credit |
| `CAPABILITY_RESET_SUPPORT` | Ops-initiated capability reset event | Variable — operator-defined | Fires when CS applies one-time operational support credit |

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP receiving the credit |
| `credit_type` | Enum: CONNECTION_ENTITLEMENT / BONUS_CREDIT / PROGRAM_CREDIT / CAPABILITY_RESET_SUPPORT | Yes | Type of credit being issued |
| `amount` | Integer (paise) | Yes | Credit amount in paise. No decimals. |
| `connection_id` | UUID | Conditional | Required when credit_type = CONNECTION_ENTITLEMENT. Absent for all other types. |
| `recharge_event_ref` | String | Conditional | Required when credit_type = CONNECTION_ENTITLEMENT. References the RECHARGE_CONFIRMED event that triggered this credit. |
| `program_ref` | String | Conditional | Required when credit_type = BONUS_CREDIT or PROGRAM_CREDIT. References the program or bonus rule applied. |
| `earning_period_id` | String | Yes | Settlement cycle this credit belongs to. |
| `credit_sequence` | Integer | Yes | Globally monotonically increasing per csp_id (not per period). Enables unambiguous cross-period ledger reconstruction and ordered replay. |
| `issued_at` | ISO-8601 UTC | Yes | Timestamp of credit issuance |

**Validation rules:**
- `amount` must be > 0 — zero or negative credit is a validation failure, rejected at CS before emission
- `connection_id` absent when credit_type = CONNECTION_ENTITLEMENT → reject
- `connection_id` present when credit_type ≠ CONNECTION_ENTITLEMENT → reject
- `program_ref` absent when credit_type = BONUS_CREDIT or PROGRAM_CREDIT → reject
- `credit_sequence` must be globally monotonically increasing per csp_id — not scoped to earning_period_id. Cross-period ordering must be unambiguous.

**Replay:** FACT. Reconstruct CS earnings ledger per csp_id per earning_period_id from ordered replay by credit_sequence. Forward-only — no credit reversal. Corrections produce new forward-effective adjustment credits with credit_type = PROGRAM_CREDIT and program_ref = CORRECTION.

**Consumers:** RMS (CSP_EARNINGS_VIEW — per-credit ledger entries for R1 wallet display)

**Relationship to period events:** COMP_CONNECTION_CREDIT_ISSUED is additive — it does not replace COMP_ENTITLEMENT_UPDATED or COMP_SETTLEMENT_STATUS_UPDATED. Those events continue to carry period-level summary state. This event adds per-credit granularity on top.

**Event flow:**
```
RECHARGE_CONFIRMED (CL/RV)
  → CS evaluates entitlement
  → CS emits COMP_CONNECTION_CREDIT_ISSUED (credit_type = CONNECTION_ENTITLEMENT)
  → CS updates internal period ledger
  → At cycle close: CS emits COMP_ENTITLEMENT_UPDATED (period summary)
```

**SPR dependency:** The ₹300 CONNECTION_ENTITLEMENT amount is Rate Card governed, not hardcoded. Rate Card is operator-configured. CS must read the current rate from the Rate Card at time of credit evaluation — not store a hardcoded value.

#### EVENT: COMP_INTERVENTION_SUPPORT_CREATED

| Field | Value |
|---|---|
| Event name | COMP_INTERVENTION_SUPPORT_CREATED |
| Emitter | Compensation OS |
| Class | FACT |
| entity_scope | csp |
| Consumers | RMS (CSP earnings view), Payment OS (settlement) |
| Payload | intervention_id, csp_id, amount, type = INTERVENTION_SUPPORT, created_at |

No Cross-Write Rule: Bonus pause is an economic lever (Compensation OS). Routing taper is an allocation lever (Demand & Allocation OS). Both may be triggered by the same Enforcement state, but Compensation OS does not read or reference routing state, and Allocation OS does not read or reference compensation state. No cross-write. No cross-read. Lever isolation is structural.

Interface Discipline: Compensation OS writes to exactly 2 downstream OSes. It never writes to Quality OS, Enforcement OS, Allocation OS, or Asset Recovery OS. Information flows one direction: truth in, entitlement out. Entitlement ledger (Compensation) and wallet ledger (Payment) must never be conflated. CS is the sole canonical emitter of compensation-state events consumed by RMS. PS (Payment Service) executes wallet mutation and cash movement but does not emit canonical events asserting compensation entitlement or settlement status.

---

## §9. Invariants

| ID | Invariant | Verification |
|---|---|---|
| INV-COMP-01 | Base payout is unconditional. SLA state, Enforcement posture, bonus tier, and CSP conduct do not affect base payout computation. Every valid recharge event generates a base entitlement record. | Test: CSP in NON_COMPLIANT + ENF_RESTRICTED → valid recharge → assert base payout recorded. |
| INV-COMP-02 | No retroactive change. Once an entitlement record is computed, it is immutable. Rate card changes apply to future events only. No historical recomputation. | Test: Rate card version increment → assert events before effective date retain prior rate. |
| INV-COMP-03 | No discretionary deduction. All debits (carry fee, FPV deduction) are trigger-based and deterministic. No manual financial penalty path exists. | Test: attempt manual deduction → assert system rejects. |
| INV-COMP-04 | Bonus eligibility is binary. COMPLIANT + Service Stability COMPLIANT = eligible. Anything else = not eligible. No partial eligibility. No override. | Test: composite = AT_RISK, Service Stability = COMPLIANT → assert no bonus. |
| INV-COMP-05 | No multi-lever stacking. Bonus pause is the only economic consequence of RESTRICTED state. Compensation does not add routing taper, enablement mandate, or any other consequence. Routing is Allocation's domain. | Test: ENFORCE_TRIGGER_RESTRICTION received → assert only bonus suspension applied. No other economic impact. |
| INV-COMP-06 | Downstream precedence. PAYOUT_FROZEN supersedes FINANCIAL_HOLD supersedes BONUS_SUSPENDED. Only the most severe posture is active. No redundant consequence application. | Test: CSP in BONUS_SUSPENDED + ENFORCE_TRIGGER_SUSPENSION → assert state = PAYOUT_FROZEN, not both. |
| INV-COMP-07 | Entitlement computation continues during freeze. Even when PAYOUT_FROZEN, Compensation records base and bonus entitlements. Only release is frozen. Entitlement exists; cash movement is deferred. | Test: CSP in PAYOUT_FROZEN → valid recharge → assert entitlement record exists. |
| INV-COMP-08 | CSP parity. Two CSPs with identical recharge count, same SLA state, same bonus tier, same rate card version earn identical entitlement. No hidden differentiator. | Test: construct two identical CSPs → assert identical entitlement records. |
| INV-COMP-09 | SETTLED is terminal and irreversible. Once exit settlement is computed, no further entitlement accrues. Ledger is closed. | Test: CSP in SETTLED → valid recharge event → assert rejected. |
| INV-COMP-10 | Compensation does not execute cash. It computes entitlement and emits records. Actual fund movement is Payment & Settlement OS. Compensation never touches bank accounts, UPI, or withdrawal mechanics. | Test: verify no payment API calls from Compensation OS. |
| INV-COMP-11 | FPV instrument overflow is deterministic. If recovery_source = NETBOX_DEPOSIT and deposit instrument balance is insufficient, overflow to WALLET automatically. No discretionary recovery routing. No manual selection of instrument. The overflow rule is: NETBOX_DEPOSIT first, WALLET for remainder. This sequence is not overridable. | Test: FPV DEVICE_DAMAGE with deposit < estimated_amount → assert deposit fully claimed + wallet hold for remainder. |
| INV-COMP-12 | CS is the sole canonical emitter of compensation-state events consumed by RMS. PS (Payment Service) executes wallet mutation and cash movement. PS does not emit canonical events asserting compensation entitlement or settlement status — that surface is owned by CS. Any RMS projection requiring compensation-related state must consume CS events only. | Test: verify RMS compensation projections consume only CS-emitted events. |
| INV-CS-07 | CS must emit COMP_CONNECTION_CREDIT_ISSUED for every credit applied to a CSP earning record, regardless of credit_type. No credit may be applied to a CSP ledger without a corresponding canonical event on the Event Bus. | Test: apply credit to CSP ledger → assert COMP_CONNECTION_CREDIT_ISSUED emitted on Event Bus. |
| INV-CS-08 (Idempotency) | `recharge_event_ref` is the idempotency key for CONNECTION_ENTITLEMENT credits. CS must not emit a second COMP_CONNECTION_CREDIT_ISSUED for the same `recharge_event_ref`. If a RECHARGE_CONFIRMED event is replayed or delivered more than once, CS must deduplicate using recharge_event_ref before emitting. Duplicate emission is a validation failure at CS — it must not reach the Event Bus. | Test: replay RECHARGE_CONFIRMED with same recharge_event_ref → assert no duplicate credit emitted. |
| INV-CS-12 | CSP-Customer Recharge Separation. Compensation OS does not consume, reference, or react to any event with the CUSTOMER_RECHARGE_ or CUSTOMER_PAYMENT_ prefix. CSP economic entitlement is determined solely by CSP recharge events (RECHARGE_CONFIRMED from RECHARGE_VALIDATOR). This invariant is Constitutional — it cannot be relaxed by parameter tuning. Anchor: BDN-SYSTEM-01, INV-CAEO-05, BDN-CO-01. | Test: emit CUSTOMER_RECHARGE_CONFIRMED → assert Compensation OS does not process or react. |
| INV-CS-13 | Enforcement Health Prerequisite. Compensation OS must not apply posture-dependent economic changes (bonus pause, bonus restoration, payout freeze, payout unfreeze) based on stale Enforcement posture. Posture-dependent computation requires ES_HEALTHY_CYCLE_CONFIRMED for the current cycle. Base payout is exempt — it is unconditional and posture-independent. Anchor: BDN-ENF-02, INV-CS-02 (base payout unconditional). | Test: ES_HEALTHY_CYCLE_CONFIRMED absent for current cycle → assert posture-dependent changes not applied, base payout continues. |

Each invariant is testable and maps to a primitive, constraint, or OSTF rule. Per OSTF §4.9 Invariant Validation Gate.

---

## §10. Trade-offs

| ID | Trade-off | Wave 1 Choice | Flip Trigger |
|---|---|---|---|
| T-COMP-01 | Wide bands vs narrow bands for bonus tiers | Wide bands (SBP). Absorb SLA calibration noise. Reduce oscillation risk. Lower economic sensitivity to Quality OS tuning. | Flip to narrower bands after Quality OS calibration stabilizes AND oscillation rate < 5%. Oscillation rate defined as: % of CSPs whose composite SLA state flips between COMPLIANT and non-COMPLIANT within two consecutive evaluation windows. Bonus oscillation is derivative of SLA oscillation — measure at SLA level, not bonus level. Position tightening as 'precision upgrade,' not 'bar raised.' |
| T-COMP-02 | Bonus on recharge count vs active stock snapshot | Recharge event count in window. Avoids calendar edge double-counting. Aligns with P4 (CSP controls recharge, not customer timing). | Flip to stock-based if recharge-count approach creates unintended volatility for high-frequency short-cycle products. |
| T-COMP-03 | End-of-window evaluation vs full-window suspension vs pro-rata | End-of-window evaluation. Eligibility determined by state at window close. If restriction lifts before close, CSP is eligible. Rewards recovery. Simple. Deterministic. | Flip to full-window suspension (any restriction in window = no bonus) if gaming emerges (CSPs timing restriction-lift). Flip to pro-rata if >20% of CSPs lose full-month bonus for restriction that lasted <1 week. |
| T-COMP-04 | Single bonus lever vs multi-lever economic consequence | Single lever (bonus pause only). Routing is Allocation. Exit is Exit. Compensation does not amplify. | Flip only if bonus pause has zero behavioral effect (LOOP-SYS-03 recovery rate = 0%). Would need system-wide architectural review. |
| T-COMP-05 | Bonus tier derived from Service Stability only vs all domains | Service Stability domain only (uptime, speed/latency). Installation Quality and Service Resolution affect routing and enablement, not money. | Flip to include other domains only if Service Stability alone fails to differentiate quality levels meaningfully. |
| T-COMP-06 | Exit settlement includes pro-rata bonus vs no partial bonus | Include pro-rata bonus for partial month (earned recharges × tier rate at time of exit). Prevents 'exit on 29th, lose entire month bonus' unfairness. | Flip to no partial bonus only if gaming emerges (CSPs timing exit to capture partial bonus). |

### 10.1 Structural Assumptions

**SA-COMP-01:** ISP recharge cycle length assumed fixed at 30 days. Event-based bonus stability depends on this assumption. If ISP recharge frequency changes (e.g., shorter cycles, variable-length plans), bonus volatility increases because more events per window means more variance. This is a known drift risk from Identity Layer ('Income = Stock × Rate') — event-count bonus shifts slightly from 'stock' to 'flow.' Acceptable in Wave 1 where 30-day cycle is standard. Must be revisited if product introduces variable-cycle recharge.

**SA-COMP-02:** Compensation OS in Wave 1 is not a strong behavioral lever. Wide SBP bands + end-of-window evaluation = soft incentive. Routing (Allocation OS) remains the dominant behavioral lever. Leadership must understand this trade-off: economic calm is purchased at the cost of bonus-driven correction speed. LOOP-SYS-03 recovery rate will reflect this.

**SA-COMP-03:** PCA language discipline. Band ranges are published to CSPs. SBP mechanics are not. Field teams must never reference SBP calibration in CSP-facing communication. If field teams say 'SBP tightened due to calibration,' they create interpretive drift between structure and meaning. Communication training must enforce: 'Your bonus tiers are [Good/VG/EXC] at published thresholds' — never reference internal calibration mechanics.

---

## §11. CSP-Facing Communication

### 11.1 Message Blocks

| Event | Block ID | Channel | Tone |
|---|---|---|---|
| Bonus tier confirmed (monthly) | MB-COMP-001 | Dashboard + 1 push | Factual: 'Your bonus tier for [month]: [tier]. Based on [X] recharges at [tier] rate.' |
| Bonus suspended (restriction) | MB-COMP-002 | Dashboard banner | Factual: 'Bonus eligibility paused. Your base payout is unaffected. Bonus resumes when quality state returns to Compliant.' |
| Bonus resumed | MB-COMP-003 | Dashboard + 1 push | Factual: 'Bonus eligibility restored. Applies from next evaluation window.' |
| Financial hold applied (FPV) | MB-COMP-004 | Dashboard banner | Factual: 'A financial hold has been applied pending investigation. Your base payout is unaffected. Details in wallet ledger.' |
| Financial hold released | MB-COMP-005 | Dashboard + 1 push | Factual: 'Financial hold released. No deduction applied.' |
| Payout frozen (suspension) | MB-COMP-006 | Dashboard banner | Factual: 'Payouts temporarily frozen pending investigation. Entitlements continue to accrue.' |
| Rate card version change | MB-COMP-007 | Dashboard + push + advance notice | Factual: 'Rate card updated to v[X]. New rates apply to events from [effective date]. No retroactive changes.' |
| Carry fee initiated | MB-COMP-008 | Dashboard notification | Factual: 'NetBox [ID] has been idle for [C05] days. Daily carry fee of ₹[C04] will apply from tomorrow.' |

### 11.2 Hidden Elements (CSP Must Not See)

| Element | Reason |
|---|---|
| SBP value, band width dispersion, and stabilization mechanics | CSP sees published band ranges (Good/VG/EXC thresholds) for self-correction. CSP does not see how band widths are set, or SBP calibration logic. Prevents edge-gaming while preserving visibility. |
| Internal band-setting methodology | CSP sees the thresholds. CSP does not see why thresholds are set where they are. Calibration logic is system-internal. |
| FPV hold amount before investigation concludes | Prevents CSP from inferring investigation outcome or damage estimate. |
| Settlement computation logic during active exit review | Exit OS owns communication. Compensation computes silently. |
| Other CSPs' entitlements | No comparison data. CSP parity is structural (INV-COMP-08), not visible. |

---

## §12. Non-Goals

| Non-Goal | Reason | Owner |
|---|---|---|
| Execute cash movement or withdrawal | Banking, not physics. Payment & Settlement OS. | Payment & Settlement OS |
| Manage settlement timing or payout schedule | Execution layer, not entitlement layer. | Payment & Settlement OS |
| Govern NetBox deposit collection or return | Custody logic, not compensation. | Asset Recovery OS |
| Determine routing allocation or taper | Exposure control, not economics. | Demand & Allocation OS |
| Detect quality degradation or produce SLA states | Truth production, not entitlement. | Quality OS |
| Evaluate CSP behavior or determine enforcement posture | Posture determination, not economics. | Enforcement & FPV OS |
| Decide exit viability or initiate exit | Exit logic, not economics. | Exit OS |
| Negotiate or customize economic terms per CSP | System pricing integrity (P3). All CSPs get same rate card. | N/A — forbidden |
| Use money as behavioral enforcement tool | S1 violation. Money is structural, not motivational. | N/A — forbidden |
| Provide financial advice or income guarantees | CSP bears execution quality risk (P4). System guarantees mechanics, not outcomes. | N/A — forbidden |
| Compute or manage bonus on Installation Quality or Service Resolution | Bonus rewards sustained Internet Quality only (Service Stability domain). Other domains affect routing and enablement. | Quality OS + Allocation OS |
| Apply geography, tenure, or volume-based rate differentiation | P3 violation. Rate card is universal. | N/A — forbidden |

---

## §13. Document Certification

Compensation OS v1.9.

OSTF §13 compliance checklist:

| Check | Status |
|---|---|
| Objective defined (OSTF §1) | Done |
| Primitive mapping to PCA + constraints (OSTF §2) | Done (P3, P4, P5, P7, P8, F1, E1, E2, S1, OSTF §4.9) |
| States defined with entry conditions | Done (5 states: FULL, BONUS_SUSPENDED, FINANCIAL_HOLD, PAYOUT_FROZEN, SETTLED + POSTURE_UNVERIFIED transient flag) |
| Parameters symbolic (pending calibration) | Done (C01 locked at ₹300; C02-C08 symbolic or Rate Card governed) |
| Event universe closed | Done (10 events, no event outside table permitted) |
| Computation logic defined per event | Done (Base, Bonus, Carry Fee, FPV, Exit Settlement, Intervention Support) |
| Transition table with revert logic | Done (trigger-driven, severity-ordered, revert to highest remaining) |
| Cross-OS interfaces declared | Done (reads from 8 sources; writes to 2 destinations; 4 canonical outbound events) |
| Invariants defined and testable | Done (15 invariants: INV-COMP-01 through INV-COMP-12, INV-CS-07, INV-CS-08, INV-CS-12, INV-CS-13) |
| Trade-offs declared with flip triggers | Done (6 trade-offs: T-COMP-01 through T-COMP-06) |
| Message Blocks assigned | Done (8 blocks: MB-COMP-001 through MB-COMP-008) |
| Hidden elements declared | Done (5 elements) |
| Non-Goals defined | Done (12 non-goals) |
| Stability Band Doctrine encoded | Done (SBP version-controlled, forward-effective, calibration-milestone gated) |
| Downstream precedence implemented | Done (from Enforcement OS §7.1) |
| No secondary stabilization layer | Done (trusts Quality OS state stability) |
| Visibility conflict resolved | Done (band ranges visible, SBP mechanics hidden) |
| Active connection definition locked | Done (valid ISP recharge event in window) |
| Bonus eligibility rule locked | Done (end-of-window evaluation) |
| Carry fee interface contract defined | Done (Asset Recovery OS produces counter, Compensation consumes) |
| No cross-write rule | Done (Compensation <> Allocation lever isolation) |
| FPV instrument selection framing | Done (not deposit governance) |
| Entitlement vs wallet ledger distinction | Done (Compensation = entitlement ledger; Payment = wallet ledger) |
| OSTF §4.9 VBC framing corrected | Done (Compensation respects VBC, does not implement it) |
| Mid-window suspension clarified | Done (does not affect eligibility if FULL at close) |
| RETRIEVAL_PENDING cap added | Done (C08 parameter) |
| INV-COMP-11 instrument overflow | Done (deterministic overflow: deposit first, wallet remainder) |
| Exit pro-rata formula explicit | Done (tier = last confirmed at exit moment) |
| Structural assumptions documented | Done (SA-COMP-01 through SA-COMP-03) |
| Quality State Stability Dependency | Done (no compensation-side stabilizers permitted) |
| Last confirmed tier defined | Done (most recent completed evaluation cycle prior to exit) |
| Oscillation rate defined | Done (SLA state flip rate across consecutive windows) |
| First month bonus rule | Done (eligibility after first full C02 window) |
| Autonomous Mode dual-gated | Done (own 6 cycles + Quality OS Autonomous) |
| Canonical outbound events (v1.6) | Done (COMP_ENTITLEMENT_UPDATED, COMP_SETTLEMENT_STATUS_UPDATED) |
| CS sole canonical emitter (INV-COMP-12) | Done |
| Per-credit canonical event (v1.7) | Done (COMP_CONNECTION_CREDIT_ISSUED with credit_type discriminator) |
| Credit idempotency (INV-CS-08) | Done (recharge_event_ref dedup) |
| INTERVENTION_SUPPORT disbursement (v1.8) | Done (CI_SUPPORT_DISBURSEMENT_APPROVED consumption, COMP_INTERVENTION_SUPPORT_CREATED emission) |
| compliant_bonus_ceiling query interface (v1.8) | Done |
| CSP recharge qualifier (v1.9, BDN-SYSTEM-01) | Done (terminological rule, INV-CS-12) |
| Enforcement health gate (v1.9, BDN-ENF-02) | Done (ES_HEALTHY_CYCLE_CONFIRMED, POSTURE_UNVERIFIED, INV-CS-13) |

Structural dependencies:

| Dependency | Status |
|---|---|
| Quality OS v1.6 (SLA states, bonus eligibility, Internet Quality metrics) | Locked |
| Enforcement & FPV OS v1.4 (triggers, downstream precedence) | Locked |
| CI OS v1.0 (intervention support disbursement) | Locked |
| CAEO v1.0 (customer access — boundary separation) | Locked |
| Asset Recovery OS (idle NetBox status for carry fee) | Pending — interface defined, OS not yet drafted |
| Payment & Settlement OS (cash execution) | Pending — interface defined, OS not yet drafted |
| Exit OS (settlement trigger) | Pending — interface defined, OS not yet drafted |
| Rate Card v1.0 (C01, C03-x, C04 values) | Pending calibration |

Compensation OS v1.9 is structurally complete. All amendments through v1.9 applied. Autonomous Mode dual-gated on own maturity + Quality OS stabilization. Bonus tier numeric thresholds and rate card values pending calibration. Downstream OS interfaces defined; target OSes pending. Feedback Loop Register LOOP-SYS-03 wiring: Done.

Signed: ___________________________
Date:   ___________________________
Mode:   Calibration (dual-gated: own 6 cycles + Quality OS Autonomous)

---

## Version History

| Version | Date | Summary |
|---|---|---|
| v1.5 | March 2026 | Base document. Autonomous Mode dual-gated (own 6 cycles + Quality OS Autonomous). 5 economic posture states, 8 parameters (C01-C08), 9 events, 11 invariants, 6 trade-offs, Stability Band Doctrine, carry fee interface contract, FPV instrument overflow rule, exit settlement pro-rata formula. All consultant review items resolved across v1.0-v1.5. |
| v1.6 | March 7, 2026 | Outbound event surface added: COMP_ENTITLEMENT_UPDATED and COMP_SETTLEMENT_STATUS_UPDATED canonical Fact events. CS confirmed as sole authoritative emitter for RMS. R1 suppression rule applied. INV-COMP-12 added. Resolves OI-RMS-01. |
| v1.7 | March 2026 | Per-credit canonical event added: COMP_CONNECTION_CREDIT_ISSUED with credit_type discriminator (CONNECTION_ENTITLEMENT, BONUS_CREDIT, PROGRAM_CREDIT, CAPABILITY_RESET_SUPPORT). INV-CS-07 (every credit must emit canonical event) and INV-CS-08 (recharge_event_ref idempotency) added. credit_sequence globally monotonic per csp_id. |
| v1.8 | March 15, 2026 | INTERVENTION_SUPPORT disbursement type added for CI OS financial support. CI_SUPPORT_DISBURSEMENT_APPROVED inbound consumption rule. COMP_INTERVENTION_SUPPORT_CREATED outbound event. compliant_bonus_ceiling query interface exposed. Lock dependency on CI OS v1.0. |
| v1.9 | March 19, 2026 | CSP recharge qualifier added per BDN-SYSTEM-01 — all recharge references explicitly scoped as CSP 30-day ISP recharge. INV-CS-12 added (CSP-Customer Recharge Separation). Enforcement health gate added per BDN-ENF-02 — ES_HEALTHY_CYCLE_CONFIRMED consumed per cycle, POSTURE_UNVERIFIED transient flag for unverified cycles, resolution path (recompute before lock or forward-effective adjustment after lock). INV-CS-13 added. No computation logic changes. No new economic states. |
