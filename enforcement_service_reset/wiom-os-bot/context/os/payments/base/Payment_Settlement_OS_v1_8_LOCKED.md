# WIOM CSP SYSTEM
# PAYMENT & SETTLEMENT OS
## Version 1.8 — LOCKED

---

## §1 — OBJECTIVE

The Payment & Settlement OS executes wallet mutation, settlement, and withdrawal strictly from Compensation OS entitlement records and posture state.
It enforces release gating (freeze), executes deterministic settlement cycles, and reconciles asset and enforcement impacts as finalized upstream signals.
It does not compute entitlement, interpret SLA state, or determine eligibility.
Settlement may occur in multiple deterministic tranches when upstream asset or enforcement signals are unresolved.

**One-line lock:** Payment OS moves money. It does not decide money.

---

## §2 — SCOPE & BOUNDARY

### 2.1 What This OS Does

1. Executes wallet credit from Compensation OS entitlement ledger
2. Executes wallet debit from authorized asset/carry fee signals
3. Maintains liability ledger for deductions exceeding wallet balance
4. Auto-adjusts liability against incoming wallet credits (non-negative wallet enforced)
5. Enforces settlement timing (twice-weekly, fixed days)
6. Executes withdrawal to CSP bank account with three-balance model and withdrawal gate
7. Enforces freeze/hold from Compensation posture state and Enforcement signals
8. Reconciles entitlement ledger <-> wallet ledger (zero-divergence)
9. Executes exit settlement in deterministic tranches
10. Manages deposit ledger (initial deposit, device issuance, return credits, damage/loss claims)
11. Processes asset write-off liability (ASSET_LIABILITY_SETTLED from ACS)
12. Manages POST_EXIT_RECOVERABLE_DUE for forced S6 closures
13. Maintains immutable audit trail

### 2.2 What This OS Does NOT Do

- Compute entitlement (Compensation OS)
- Interpret SLA state (Quality OS)
- Determine bonus eligibility or tier (Compensation OS)
- Alter rate card values (Compensation OS)
- Decide routing state (Demand & Allocation OS)
- Execute collections against CSP (not a collections engine)
- Apply discretionary corrections, rounding, or adjustments
- Write back to Compensation OS

### 2.3 Boundary Invariants

- May only mutate wallet ledger, liability ledger, and deposit ledger
- May not delay entitlement computation upstream
- May freeze wallet only when posture state requires it
- Must reconcile exactly to entitlement ledger — no rounding discretion

---

## §3 — PRIMITIVES IMPLEMENTED

| Primitive | How This OS Implements It |
|---|---|
| P4 — Risk Centralization | CSP bears no payment timing risk. Settlement cadence is system-guaranteed. |
| P6 — Pattern-Based Enforcement | Freeze responds to posture state (pattern-derived), not single events. No manual wallet freeze. |
| P8 — Role-Appropriate Visibility | Wallet, liability, deposit, settlement schedule visible in real time. Non-gameable. |
| E1 — No Retroactive Changes | Settled transactions are immutable. No clawback. No retroactive recovery of withdrawn funds. |
| E2 — No Discretionary Deductions | All deductions system-defined, versioned, deterministic. |
| E3 — No Invisible Starvation | Liability auto-adjustment visible in real time. Deposit ledger visible. |
| F1 — Income Predictability | Fixed settlement days. Deterministic rules. CSP can model cash flow. |
| F4 — Transparency | Every mutation has line-item traceability. Zero divergence. Settlement is decomposable. |

---

## §4 — STATES & TRANSITIONS

### 4.1 Wallet States

| Wallet State | Compensation Posture | Wallet Behavior |
|---|---|---|
| ACTIVE | FULL or BONUS_SUSPENDED | Credits flow. Withdrawals open. Liability auto-adjusts. |
| HOLD | FINANCIAL_HOLD | Credits flow. Withdrawals blocked. Liability auto-adjusts. |
| FROZEN | PAYOUT_FROZEN | Credits flow (accrual continues). Withdrawals blocked. |
| SETTLING | SETTLED (exit triggered) | Final settlement sequence. Tranche logic applies. |
| CLOSED | SETTLED (exit complete) | All balances resolved. Ledger archived. |

### 4.2 State Transition Rules

- Wallet state follows Compensation posture state — Payment OS never independently changes wallet state
- ACTIVE -> HOLD: Immediate on posture state change
- HOLD -> ACTIVE: Immediate on posture state change (no delay)
- ACTIVE/HOLD -> FROZEN: Immediate on PAYOUT_FROZEN signal
- FROZEN -> ACTIVE: Requires posture state return to FULL
- Any state -> SETTLING: On exit trigger from Exit OS
- SETTLING -> CLOSED: On final tranche completion + reconciliation verification, OR P36 forced closure

### 4.3 Key Principle

Freeze blocks withdrawal, not accrual. When wallet is FROZEN: Compensation OS continues writing entitlement entries. Payment OS continues crediting wallet. Wallet balance accumulates. Withdrawal is blocked. Liability auto-adjustment continues. When freeze lifts, CSP has accumulated balance available immediately.

### 4.4 Balance Model

Payment OS maintains three computed balances per CSP wallet:

| Balance | Definition | Mutability |
|---|---|---|
| **WALLET_BALANCE** | Total ledger balance (all credits minus all debits historically) | Updated on every wallet mutation |
| **RESERVED_FOR_SETTLEMENT** | Amount earmarked for current cycle settlement | Updated on SETTLEMENT_LOCKED (atomic reservation) |
| **AVAILABLE_BALANCE** | WALLET_BALANCE - RESERVED_FOR_SETTLEMENT | Derived (computed, not stored independently) |

**Reservation rules:**
1. On SETTLEMENT_LOCKED: reserve exact locked amount immediately. Atomic with lock event. Non-withdrawable from that moment.
2. Reservation mode: P_SETTLEMENT_RESERVE_MODE (SPR, Operational).
   - PROVISIONAL (v1 default): reserve only on SETTLEMENT_LOCKED. Higher CSP liquidity.
   - STRICT (v2): continuous reservation from projected amount.
   - v1 implements PROVISIONAL only.

**Withdrawal gate:**
- withdrawal_amount <= AVAILABLE_BALANCE. If not -> REJECT.

### Withdrawal Window (v1.7)

**Rule:** Withdrawals are permitted only on days listed in P_PA_WITHDRAWAL_DAYS (P175). On all other days, the withdraw command returns WITHDRAWAL_WINDOW_CLOSED.

**Window behavior:**

| Condition | System response |
|---|---|
| Today is a withdrawal day AND wallet state = ACTIVE | Withdrawal allowed (subject to AVAILABLE_BALANCE gate) |
| Today is NOT a withdrawal day | WITHDRAWAL_WINDOW_CLOSED. Return 422 + reason. |
| Today is a withdrawal day AND wallet state = HOLD/FROZEN/EXIT_FNF | Withdrawal blocked by wallet state (existing rules apply). |

**Per-day cap:** Maximum P_PA_MAX_WITHDRAWALS_PER_DAY (P176) withdrawals per CSP per withdrawal day.

**Settlement ordering rule (MANDATORY):**

If a withdrawal day coincides with a settlement processing day:

1. SETTLEMENT_LOCKED fires first (batch start)
2. RESERVED_FOR_SETTLEMENT updates
3. AVAILABLE_BALANCE recomputes (WALLET_BALANCE - RESERVED_FOR_SETTLEMENT)
4. Withdrawal window opens with correct AVAILABLE_BALANCE

Settlement always locks before withdrawal opens. No race condition. If settlement batch has not completed by withdrawal window open time, withdrawal is delayed until settlement completes. Delay is logged (LOG_WITHDRAWAL_DELAYED_BY_SETTLEMENT) but does not consume the CSP's withdrawal count.

**CSP visibility:** CSP App must show: which days are withdrawal days, whether today is a withdrawal day, remaining withdrawals today, next withdrawal day if today is not one.
- No race condition: reservation must be atomic with SETTLEMENT_LOCKED.
- No retroactive clawback: once withdrawn, funds are gone. System prevents over-withdrawal upfront.

**Wallet state exposure (to Visibility/RMS):**
- wallet_balance — total
- reserved_for_settlement — earmarked (with Provisional / Committed badge)
- available_balance — withdrawable

### 4.5 Withdrawal Lifecycle (v1.8)

**States:** A withdrawal request follows a three-state lifecycle:

| State | Description |
|---|---|
| **INITIATED** | CSP submitted withdrawal request. Amount reserved from AVAILABLE_BALANCE. Clock starts. |
| **COMPLETED** | Banking rail confirmed. Funds transferred. Terminal state. |
| **FAILED** | Banking failure, timeout (P192), or freeze intervened. Reserved amount released back to AVAILABLE_BALANCE. Terminal state. |

**Amount reservation:** On INITIATED, the requested amount is immediately reserved (deducted from AVAILABLE_BALANCE). This prevents double-spend across concurrent withdrawal attempts. Reservation is atomic with WITHDRAWAL_INITIATED event emission.

**Events emitted:**
- `WITHDRAWAL_INITIATED` — on request acceptance. Payload: csp_id, amount, withdrawal_id, wallet_balance_before, available_balance_after, initiated_at.
- `WITHDRAWAL_COMPLETED` — on banking confirmation. Payload: csp_id, amount, withdrawal_id, wallet_balance_after, completed_at.
- `WITHDRAWAL_FAILED` — on failure or timeout. Payload: csp_id, amount, withdrawal_id, failure_reason, wallet_balance_after, failed_at.

**Timeout:** If a withdrawal remains INITIATED for longer than P192 (PA_WITHDRAWAL_TIMEOUT, default 24 hours), the system forces it to FAILED. Reserved amount is released. WITHDRAWAL_FAILED emitted with failure_reason = TIMEOUT.

**Notification routing:** Withdrawal state changes (INITIATED, COMPLETED, FAILED) are CSP-visible events. RMS/projection layer must surface these in the CSP App payment view.

### 4.6 Cross-Ledger Transfer (v1.8)

**Purpose:** Enables transfer from wallet balance to security deposit pool. Used when CSP needs to top up deposit (e.g., for additional device issuance beyond initial allocation).

**Gate:** Wallet state must be ACTIVE. Transfer blocked in HOLD, FROZEN, SETTLING, CLOSED states.

**Execution:** Atomic. Wallet debit + deposit credit in a single transaction. No intermediate state where funds exist in neither ledger.

**Entry types produced:**
- Wallet ledger: `NETBOX_SECURITY_DEDUCTION` (debit)
- Deposit ledger: `SECURITY_FROM_WALLET` (credit)

Additionally, the deposit ledger gains entry type `SECURITY_PAID` for direct security deposit payments (not from wallet).

**FPV-related entries:**
- Wallet ledger: `FPV_DEDUCTION` (debit — integrity penalty applied to wallet)
- Wallet ledger: `FPV_RELEASED` (credit — penalty reversed on exoneration)

**Invariant:** Transfer amount must be positive. Transfer must not cause wallet balance to go below zero (INV-PAY-02 still applies). Both ledger entries carry the same correlation_id for audit linkage.

### 4.7 Exit Settlement Logic

**Write-off satisfies custody gate:** Exit OS Tranche 2 (deposit settlement) does NOT require RETURNED status if DEVICE_WRITE_OFF_CONFIRMED exists for the device. Write-off is an alternative terminal resolution. Payment OS processes ASSET_LIABILITY_SETTLED as the Tranche 2 input in lieu of normal custody confirmation.

**POST_EXIT_RECOVERABLE_DUE:** When Exit OS forces S6 (P36 cap reached) and settlement is not fully complete:
- Settled amount = whatever completed within P36 window.
- Unpaid amount = POST_EXIT_RECOVERABLE_DUE.
- Residual is always recorded immediately as POST_EXIT_RECOVERABLE_DUE, even if later written off. No silent leakage.
- This is an accounting state, not a wallet state. CSP has exited. Wallet is closed.
- Resolution options: offset against re-entry deposit, write-off per policy, or external recovery.
- EXIT_COMPLETED event carries exit_financial_status in {CLEAN, RESIDUAL_DUE, WRITTEN_OFF}.

---

## §5 — PARAMETERS & THRESHOLDS

### 5.1 Settlement Parameters

| Parameter | Value | Rationale |
|---|---|---|
| Settlement cadence | Twice-weekly, fixed days | Builds trust. #1 friction is payment delay. |
| Execution model | Auto-credit to wallet. Manual-trigger withdrawal. | CSP agency preserved. |
| Batch time | System-defined (e.g., 11:00 PM IST) | Deterministic. Non-configurable per CSP. |
| Withdrawal minimum | Rs.0 (no minimum) | Any positive balance is withdrawable. |
| Withdrawal execution | Evaluated at batch time, not click time. Freeze at execution = rejection. | Click is not commitment. |
| Request persistence | Invalidated if freeze active at batch. No queued intent survives freeze. No balance reservation at click. | Clean: request -> evaluate -> execute or expire. |
| Processing | T+1 banking day | Standard UPI/bank transfer SLA. |
| Liability auto-adjust | 100% of incoming credit until liability = 0 | Drains liability fully before wallet available. |
| P_SETTLEMENT_RESERVE_MODE | PROVISIONAL (v1 default) | Reserve on SETTLEMENT_LOCKED only. STRICT mode for v2. |

### 5.2 Liability Parameters

| Parameter | Value | Rationale |
|---|---|---|
| Negative wallet | Disallowed. Floor = Rs.0. | Wiom is not a lender. |
| Liability ledger | Separate from wallet. Visible to CSP. | Clean separation. |
| Interest | None. Zero. | Not a lending relationship. |
| Penalty multiplier | None. 1:1 only. | No compounding. |
| Liability types | Carry fee overflow, NetBox damage/loss excess | Exhaustive. New types = version increment. |
| Adjustment sequence | Credit -> auto-adjust -> balance -> withdrawal eligibility | Prevents race conditions. |
| Exit settlement | Deducted from deposit. If liability > deposit, write-off or POST_EXIT_RECOVERABLE_DUE. | Write-off is Wiom risk decision. |
| Ledger isolation | Cannot influence routing, bonus, or posture state. | No stacking. Pure accounting. |

### 5.3 Exit Settlement Parameters

| Parameter | Value | Rationale |
|---|---|---|
| Tranche 1 | Wallet balance (post final liability auto-adjust) | Immediate on exit. No double-netting. |
| Exit snapshot rule | After final liability auto-adjust cycle | Prevents double-deduction. |
| Tranche 2 | Deposit refund minus asset recovery liabilities. Write-off satisfies custody gate. | After custody confirmation or write-off. |
| Reconciliation | System-verified. No manual sign-off. | Deterministic. Auditable. |
| Max settlement window | P36 (absolute cap). Forced S6 at expiry. | Exit closes. Unresolved = POST_EXIT_RECOVERABLE_DUE. |

---

## §6 — WAVE ASSIGNMENT & DEPENDENCIES

### 6.2 Upstream Dependencies

| Dependency | OS | Status |
|---|---|---|
| Entitlement ledger writes | Compensation OS v1.5 | Locked |
| Posture state signals | Compensation OS v1.5 | Locked |
| Freeze/unfreeze triggers | Enforcement & FPV OS v1.4 | Locked |
| Exit settlement trigger | Exit OS | Pending |
| Custody confirmation / write-off | Asset Custody OS v1.3 | Locked |
| ASSET_LIABILITY_SETTLED | Asset Custody OS | On write-off |

### 6.5 Upstream Obligation

Asset Custody OS must guarantee finalized custody confirmation (or write-off per BDN-ACS-01) before Payment OS can execute Tranche 2. This is a hard interface contract. Payment OS will not estimate, impute, or assume liability in absence of this signal.

---

## §7 — INTERFACE CONTRACT

### 7.1 Reads-From

| Source OS | Signal | Frequency |
|---|---|---|
| Compensation OS v1.5 | Entitlement credit (base payout per recharge) | Per recharge event |
| Compensation OS v1.5 | Bonus credit (tier rate x event count) | Per settlement cycle |
| Compensation OS v1.5 | Posture state | On state change |
| Enforcement & FPV OS v1.4 | Integrity freeze signal | On integrity event |
| Asset Custody OS | Carry fee debit | Daily accrual |
| Asset Custody OS | NetBox loss/damage debit | On event |
| Asset Custody OS | Deposit release signal / ASSET_LIABILITY_SETTLED | On exit / write-off |
| Exit OS | Exit settlement trigger | On exit initiation |

### 7.2 Writes-To

**DEPOSIT_BALANCE_UPDATED:**
- Authoritative emitter: Payment Service (PS). Event class: FACT. Entity scope: csp. Partition key: csp_id.
- Emitted for every deposit ledger entry — credit or debit — within one processing cycle.

| entry_type | Trigger | Amount Direction | Cash Moves? |
|---|---|---|---|
| INITIAL_DEPOSIT | CSP onboarding (Rs.20,000) | Establishes pool | Already collected |
| DEVICE_ISSUED | NetBox issued beyond initial 75 | +Rs.200 added | Already collected |
| DEVICE_RETURN_CREDIT | CUSTODY_STATE_CHANGED -> RETURNED + FUNCTIONAL | +Rs.200 credit | PENDING_SETTLEMENT — paid in next settlement cycle. During exit: Final Settlement. |
| DAMAGE_CLAIM | CUSTODY_CONDITION_CLASSIFIED -> DAMAGED | -claim amount | PENDING_SETTLEMENT — deducted in Final Settlement |
| LOSS_RECOVERY | CUSTODY_CONDITION_CLASSIFIED -> LOST | -full recovery | PENDING_SETTLEMENT — deducted in Final Settlement |
| SECURITY_PAID | Direct security deposit payment (not from wallet) | +deposit amount added | Already collected |
| SECURITY_FROM_WALLET | Cross-ledger transfer from wallet (§4.6) | +deposit amount added | Internal transfer — no external cash |
| SETTLEMENT_RELEASE | EXIT_TRIGGER_SETTLEMENT (Tranche 2) | Net balance released | Cash moves — F&F only |

**Payload fields:** csp_id, entry_type, amount (paise), netbox_id (conditional), condition_ref (conditional), current_ledger_balance, credited_balance, claimed_balance, cash_status (PENDING_SETTLEMENT / SETTLED), devices_issued, devices_returned, devices_pending, entry_sequence (monotonic), correction_ref (conditional), updated_at.

**ASSET_LIABILITY_SETTLED consumption:**
- Consumed when device is written off. Payload: device_id, csp_id, total_liability, deposit_applied, residual.
- Deposit forfeiture: reduce deposit balance. Emit DEPOSIT_BALANCE_UPDATED.
- If residual > 0: record as recoverable liability or write-off per policy.
- Carry fee accrual stops — ACS already stopped at write-off.

**Architectural principle (three-layer separation):**
- Asset Custody OS: device state (RETURNED, DAMAGED, LOST, WRITTEN_OFF)
- Compensation OS: earning credits ledger
- Payment OS: deposit ledger + cash movement at settlement

NetBox settlement is never triggered by Asset Custody OS. ACS informs PS of device state. PS decides when and how cash moves.

### 7.3 Write-Back Prohibition

Payment OS never writes to:
- Compensation OS (no entitlement modification)
- Quality OS (no SLA state influence)
- Enforcement OS (no enforcement trigger)
- Demand & Allocation OS (no routing influence)

---

## §8 — INVARIANTS

| Code | Name | Rule |
|---|---|---|
| **INV-PAY-01** | Ledger Reconciliation | Entitlement total - wallet total - liability total = zero at every checkpoint. |
| **INV-PAY-02** | Non-Negative Wallet | Wallet balance >= 0 at all times. |
| **INV-PAY-03** | Freeze Blocks Withdrawal Only | Does not block credit accrual or liability auto-adjustment. |
| **INV-PAY-04** | Settlement Immutability | Completed settlements cannot be reversed, modified, or clawed back. |
| **INV-PAY-05** | No Discretionary Mutation | Every mutation references a source signal. No manual entries. |
| **INV-PAY-06** | Liability Transparency | CSP sees liability balance, type breakdown, and auto-adjustment in real time. |
| **INV-PAY-07** | No Interest or Penalty Multiplier | Liability at face value only. |
| **INV-PAY-08** | No Routing Dependency | Wallet state, settlement, withdrawal have zero routing dependency. |
| **INV-PAY-09** | Forward-Effective Only | All parameter changes apply to future periods only. |
| **INV-PAY-10** | Exit Settlement Atomicity | Per-CSP atomicity. Each CSP independent. |
| **INV-PAY-11** | Posture State Authority | Wallet state follows Compensation posture. Never independently overridden. |
| **INV-PS-08** | Deposit Event Completeness | PS must emit DEPOSIT_BALANCE_UPDATED for every deposit ledger entry within one processing cycle. No deposit mutation without canonical event. |
| **INV-PS-09** | Deposit Cash Status | cash_status = PENDING_SETTLEMENT on DEVICE_RETURN_CREDIT during active tenure. SETTLED only when payout executed. PS must not release deposit cash outside settlement cycle mechanism. |
| **INV-PS-10** | Initial Deposit Recording | Initial deposit (Rs.20,000) recorded as INITIAL_DEPOSIT. Subsequent devices as DEVICE_ISSUED. These establish the pool — no cash movement triggered. |
| **INV-PS-11** | No Combined Wallet State | CS earnings ledger and PS deposit ledger are two distinct ledgers. Engineering must not create any aggregated store merging them. RMS renders both independently. |
| **INV-PS-12** | Settlement Reservation Atomicity | Reservation of settlement amount must be atomic with SETTLEMENT_LOCKED consumption. No window between lock and reservation where withdrawal could drain reserved funds. |
| **INV-PS-13** | No Retroactive Clawback | Payment OS never recovers previously withdrawn funds. Adjustments apply as forward-effective liability. |
| **INV-PS-14** | Settlement Decomposability | Every settlement amount must be fully explainable as sum of immutable, event-linked line items. SETTLEMENT_LOCKED must carry structured line-item array. Post-lock changes produce new adjustment line items. Settlement is reconstructible from Event Log. |
| **INV-PS-15** | Exit Does Not Block On Accounting | S6 fires at P36 regardless of settlement completion. Unresolved amounts become POST_EXIT_RECOVERABLE_DUE. |
| **INV-PS-16** | Fixed Withdrawal Days | Withdrawals are allowed only on system-defined fixed days per week (P_PA_WITHDRAWAL_DAYS / P175). Outside these days, withdrawal requests are rejected. No exceptions. No override path. Aligns with cycle-bound system philosophy. Predictable payout cycles. Clean reconciliation. |
| **INV-PS-17** | Withdrawal Three-State Lifecycle | Every withdrawal passes through exactly three states: INITIATED → COMPLETED or FAILED. No other terminal states. No state skipping. Amount reserved on INITIATED, released on FAILED, settled on COMPLETED. |
| **INV-PS-18** | Withdrawal Timeout Enforcement | Any withdrawal remaining in INITIATED state beyond P192 (PA_WITHDRAWAL_TIMEOUT) must be forced to FAILED. System emits WITHDRAWAL_FAILED with failure_reason = TIMEOUT. Reserved amount released. No indefinite INITIATED state permitted. |
| **INV-PS-19** | Cross-Ledger Transfer Atomicity | Wallet-to-deposit transfer (§4.6) must execute as a single atomic transaction. No intermediate state where funds exist in neither ledger or both ledgers simultaneously. Both entries share correlation_id. |
| **INV-PS-20** | Cross-Ledger Transfer Gate | Cross-ledger transfer is permitted only when wallet state = ACTIVE. Blocked in HOLD, FROZEN, SETTLING, CLOSED. No override path. |
| **INV-PS-21** | Withdrawal Event Completeness | Every withdrawal state transition must emit its corresponding canonical event (WITHDRAWAL_INITIATED, WITHDRAWAL_COMPLETED, WITHDRAWAL_FAILED). No silent state changes. Event emission is atomic with state transition. |

---

## §9 — TRADE-OFFS

| Code | Trade-Off | Chosen | Why Acceptable |
|---|---|---|---|
| TRD-PAY-01 | Twice-Weekly vs Real-Time Settlement | Twice-weekly fixed days | Predictability > speed. Transformative vs industry 30-45 day standard. |
| TRD-PAY-02 | Non-Negative Wallet vs Payable Ledger | Non-negative wallet + liability ledger | No credit risk. Not a lender. |
| TRD-PAY-03 | Full Visibility vs Summarized View | Full real-time line-item visibility | Anxiety comes from surprise, not truth. |
| TRD-PAY-04 | Auto-Adjust vs Terminal-Only Liability | Auto-adjust against incoming credits | Transparent drain is trust. Surprise dump is betrayal. |
| TRD-PAY-05 | Freeze Withdrawal Only vs Freeze All | Freeze blocks withdrawal, not accrual | Entitlement is earned. Freezing accrual = keeping earned money. |
| TRD-PAY-06 | Auto-Credit + Manual-Withdraw vs Full Auto | Auto-credit wallet, manual bank withdrawal | CSP agency. Familiar UX. |
| TRD-PAY-07 | Fixed withdrawal days vs anytime withdrawal | Fixed days (P_PA_WITHDRAWAL_DAYS / P175) | System predictability > CSP flexibility. Aligns with cycle-bound philosophy. Reduces reconciliation complexity, prevents race conditions with settlement, enables batch payout processing. Days configurable — can add more later via parameter change. |
| TRD-PAY-08 | Per-day cap vs unlimited on open days | Per-day cap (P_PA_MAX_WITHDRAWALS_PER_DAY / P176 = 1) | Reduces transaction volume. Simplifies reconciliation. Forces CSP to decide withdrawal amount upfront. Can be relaxed later (increase cap) — loosening is a gift. |

---

## §10 — STRUCTURAL ASSUMPTIONS

| Code | Assumption | Detail |
|---|---|---|
| ASM-PAY-01 | Banking Infrastructure | UPI/NEFT/IMPS available for T+1. Failures queue, never cancel. |
| ASM-PAY-02 | Entitlement Completeness | Compensation OS writes all entries before batch. Delayed entries roll to next cycle. |
| ASM-PAY-03 | Single Wallet Per CSP | One wallet per entity. No sub-wallets. |
| ASM-PAY-04 | INR Only | All transactions in Indian Rupees. |
| ASM-PAY-05 | Deposit Is Collateral | Outside wallet. Not withdrawable. Used only for exit settlement or asset recovery. |

---

## §11 — FEEDBACK LOOPS

### Payment OS Participates In

| Loop | Payment OS Role |
|---|---|
| LOOP-SYS-03 | Executes cash consequence of posture changes. Blocks/releases withdrawal. |
| LOOP-SYS-04 | Executes exit settlement tranches. Signals financial closure to Exit OS. Forced closure at P36 with POST_EXIT_RECOVERABLE_DUE. |
| LOOP-FPV-01 | Executes integrity freeze. Financial recovery routes through liability ledger. |

### Does NOT Participate In

| Loop | Why Not |
|---|---|
| LOOP-SYS-01 | No quality signal interface. |
| LOOP-SYS-02 | No routing interface. |

---

## §12 — FAILURE MODES & ROLLBACK

| Code | Failure | Response |
|---|---|---|
| FM-PAY-01 | Settlement Batch Failure | Idempotent retry. Unique reference IDs. Failed CSPs queue. |
| FM-PAY-02 | Entitlement Desync | Halt settlements for affected CSP. Diagnostic reconciliation. Forward-effective correction. |
| FM-PAY-03 | Banking Rail Failure | Queue withdrawals. Freeze re-validated before retry. |
| FM-PAY-04 | Incorrect Freeze | On unfreeze, withdrawal immediate. Priority settlement if window missed. |
| FM-PAY-05 | Exit — Asset Unresolved | Tranche 1 executes. Tranche 2 waits for custody or write-off. No estimation. At P36: forced S6, unresolved = POST_EXIT_RECOVERABLE_DUE. |
| FM-PAY-06 | Withdrawal on non-withdrawal day | WITHDRAWAL_WINDOW_CLOSED. Return 422 with next_withdrawal_day in response payload. No state change. CSP waits for next withdrawal day. |
| FM-PAY-07 | Withdrawal daily limit exceeded | WITHDRAWAL_DAILY_LIMIT_REACHED. Return 422 with remaining_count = 0. No state change. CSP waits for next withdrawal day. |
| FM-PAY-08 | Settlement batch not completed when withdrawal window opens | WITHDRAWAL_DELAYED_BY_SETTLEMENT. Withdrawal queued (not rejected). Processed after settlement completes. Does not consume daily withdrawal count until executed. LOG_WITHDRAWAL_DELAYED_BY_SETTLEMENT. |

### Rollback Protocol

- No settlement transaction is ever reversed
- Errors corrected via forward-effective entries
- Rollback = new forward entry, not deletion
- All corrections carry audit trail referencing the error
- Correction entries must include correction_ref referencing original entry_sequence

---

## §13 — VERSION HISTORY & CHANGE LOG

| Version | Date | Key Changes |
|---|---|---|
| v1.0 | Feb 2026 | Initial draft. Twice-weekly, non-negative wallet, liability auto-adjust, full visibility. |
| v1.1 | Feb 2026 | Removed estimation in FM-PAY-05. Settlement execution model. Asset Recovery upstream obligation. |
| v1.2 | Feb 2026 | Withdrawal at batch time. Liability sequence locked. Exit snapshot order. Freeze re-validation. Atomicity clarified. |
| v1.3 | Feb 2026 | Request persistence: invalidated on freeze. Liability ledger isolation. |
| v1.4 | Feb 2026 | No balance reservation at click. LOCKED. |
| v1.5 | March 2026 | DEPOSIT_BALANCE_UPDATED event added. INV-PS-08/09/10 (deposit lifecycle). INV-PS-11 (no combined wallet). correction_ref field. PENDING_SETTLEMENT replaces LEDGER_ONLY. Settlement cycle pays DEVICE_RETURN_CREDIT. Three-layer separation confirmed (ACS/CS/PS). |
| v1.6 | March 19, 2026 | Amendment: (1) Three-balance model per BDN-PA-01 — WALLET_BALANCE, RESERVED_FOR_SETTLEMENT, AVAILABLE_BALANCE. Withdrawal gate. P_SETTLEMENT_RESERVE_MODE. INV-PS-12/13. (2) Line-item ledger invariant per BDN-PA-02 — INV-PS-14. (3) ASSET_LIABILITY_SETTLED consumption per BDN-ACS-01 — write-off satisfies custody gate. (4) POST_EXIT_RECOVERABLE_DUE per BDN-EX-05 — forced S6 at P36, exit does not block on accounting. INV-PS-15. |
| v1.7 | March 21, 2026 | Amendment: Fixed withdrawal days (INV-PS-16). Withdrawal window rules + settlement ordering. 2 new parameters (P175 P_PA_WITHDRAWAL_DAYS, P176 P_PA_MAX_WITHDRAWALS_PER_DAY). 3 new failure modes (FM-PAY-06/07/08). 2 new trade-offs (TRD-PAY-07/08). |
| v1.8 | March 23, 2026 | Amendment: (1) Withdrawal lifecycle §4.5 — three-state model (INITIATED/COMPLETED/FAILED), amount reservation, P192 timeout, 3 new events (WITHDRAWAL_INITIATED, WITHDRAWAL_COMPLETED, WITHDRAWAL_FAILED). (2) Cross-ledger transfer §4.6 — wallet-to-deposit atomic transfer, ACTIVE gate, new entry types (deposit: SECURITY_PAID, SECURITY_FROM_WALLET; wallet: NETBOX_SECURITY_DEDUCTION, FPV_DEDUCTION, FPV_RELEASED). (3) INV-PS-17 through INV-PS-21. +1 parameter (P192 PA_WITHDRAWAL_TIMEOUT). |

### Cross-OS Version Dependencies

| This OS Version | Requires |
|---|---|
| Payment & Settlement OS v1.6 | Compensation OS >= v1.5 |
| Payment & Settlement OS v1.6 | Enforcement & FPV OS >= v1.4 |
| Payment & Settlement OS v1.6 | Exit OS (for SETTLING state, P36 forced closure) |
| Payment & Settlement OS v1.6 | Asset Custody OS >= v1.3 (custody signal, ASSET_LIABILITY_SETTLED for write-off) |

---

## APPENDIX A — CSP Dashboard: Payment View

### Level 1 — Overview (Always Visible)

| Field | Display |
|---|---|
| Wallet Balance | Current total balance |
| Available Balance | Withdrawable amount |
| Reserved for Settlement | Earmarked amount (with badge) |
| Pending Liability | Total outstanding liability |
| Deposit Pool Balance | Current deposit ledger balance |
| Next Settlement Date | Day + time |
| Last Settlement Amount | Amount with date |

### Level 2 — Drill-Down (On Tap)

| Field | Detail |
|---|---|
| Liability Line Items | Carry fee, NetBox damage, etc. with dates |
| Auto-Adjustment History | Per-cycle adjustments |
| Settlement History | Last N settlements with amounts and bank status |
| Entitlement Credits | Per-recharge and bonus credits with timestamps |
| Deposit Ledger | Initial deposit, device issuances, return credits, claims, running balance |

---

## APPENDIX B — Economic Application Matrix

| Event | Source | Wallet | Liability | Deposit |
|---|---|---|---|---|
| Recharge base payout | Compensation OS | Credit | — | — |
| Bonus credit | Compensation OS | Credit | — | — |
| Carry fee (idle NetBox) | Asset Custody OS | Debit (floor Rs.0) | Overflow -> Liability | — |
| NetBox loss | Asset Custody OS | — | — | Deposit first; excess -> Liability |
| NetBox damage | Asset Custody OS | — | — | Deposit first; excess -> Liability |
| Device write-off | Asset Custody OS (ASSET_LIABILITY_SETTLED) | — | Residual -> Liability | Deposit forfeited toward liability |
| Integrity freeze | Enforcement OS | Hold | — | — |
| Exit — Tranche 1 | Exit OS | Full withdrawal (post auto-adjust) | — | — |
| Exit — Tranche 2 | Exit OS + Asset Custody | — | Deducted from deposit | Refund remainder |
| Forced S6 — unresolved | Exit OS (P36 cap) | — | POST_EXIT_RECOVERABLE_DUE | — |
| Liability auto-adjust | Payment OS (internal) | Debit (from credits) | Reduce | — |

---

*End of Payment & Settlement OS v1.8 — LOCKED*
*Money is structural, not motivational.*
